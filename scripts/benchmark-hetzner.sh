#!/bin/bash
#
# Run the JMH benchmarks on a throwaway Hetzner Cloud server with dedicated
# vCPUs, copy the results back and delete the server.
#
# Requirements:
#   - hcloud CLI with an active context (`hcloud context create ...`) or
#     HCLOUD_TOKEN set
#   - an SSH key uploaded to the Hetzner project; pass its name in HCLOUD_SSH_KEY
#
# Usage:
#   HCLOUD_SSH_KEY=my-key scripts/benchmark-hetzner.sh
#
# Optional environment:
#   SERVER_TYPE   default ccx23 (4 dedicated AMD vCPUs, 16 GB)
#   LOCATION      default hel1
#   IMAGE         default ubuntu-24.04
#   JDK_PACKAGE   apt package for the JDK, default openjdk-21-jdk-headless
#                 (the exact version installed is recorded in env.txt)
#   REF           git ref to benchmark, default HEAD (uploaded with git archive,
#                 so unpushed commits work; uncommitted changes are NOT included)
#   JMH_OPTS      default '{:file "benchmarks.edn", :type :quick, :format :table}'
#   MAX_WAIT_MIN  give up waiting after this many minutes, default 360
#   KEEP_SERVER   set to 1 to leave the server running after the run (it keeps
#                 costing money until you delete it)
#
# Results are written to bench-results/<timestamp>-<server type>/. Generate the
# charts with:
#   python3 docs/benchmark_charts.py bench-results/<dir>/results.txt

set -euo pipefail

: "${HCLOUD_SSH_KEY:?set HCLOUD_SSH_KEY to the name of an SSH key in your Hetzner project}"
SERVER_TYPE=${SERVER_TYPE:-ccx23}
LOCATION=${LOCATION:-hel1}
IMAGE=${IMAGE:-ubuntu-24.04}
JDK_PACKAGE=${JDK_PACKAGE:-openjdk-21-jdk-headless}
REF=${REF:-HEAD}
JMH_OPTS=${JMH_OPTS:-'{:file "benchmarks.edn", :type :quick, :format :table}'}
MAX_WAIT_MIN=${MAX_WAIT_MIN:-360}
KEEP_SERVER=${KEEP_SERVER:-0}
LEIN_VERSION=2.12.0

command -v hcloud >/dev/null || { echo "hcloud CLI not found" >&2; exit 1; }

cd "$(git rev-parse --show-toplevel)"
rev=$(git rev-parse --short "$REF")
if [[ $REF == HEAD && -n $(git status --porcelain) ]]; then
    echo "Note: uncommitted changes are not included; benchmarking commit $rev." >&2
fi

stamp=$(date +%Y%m%d-%H%M%S)
name="jsonista-bench-$stamp"
out="bench-results/$stamp-$SERVER_TYPE"
tmp=$(mktemp -d)
created=0

ssh_opts=(-o StrictHostKeyChecking=accept-new -o "UserKnownHostsFile=$tmp/known_hosts"
          -o ConnectTimeout=10 -o ServerAliveInterval=30 -o BatchMode=yes)

cleanup() {
    local status=$?
    # Make sure the delete runs: don't let a second Ctrl-C interrupt it, and don't
    # stop on a failing echo (after a hangup the terminal is gone).
    trap '' INT TERM HUP
    set +e
    if [[ $created == 1 ]] && hcloud server describe "$name" >/dev/null 2>&1; then
        if [[ $KEEP_SERVER == 1 ]]; then
            echo "KEEP_SERVER=1: server $name is still running and billing. Delete it with:"
            echo "  hcloud server delete $name"
        else
            echo "Deleting server $name..."
            hcloud server delete "$name" >/dev/null \
                || echo "WARNING: failed to delete $name, delete it manually: hcloud server delete $name" >&2
        fi
    fi
    rm -rf "$tmp"
    exit "$status"
}
trap cleanup EXIT
trap 'exit 130' INT TERM
trap 'exit 129' HUP

# SSH and the setup steps run as root (Hetzner installs the key for root), but the
# build and benchmarks run as an unprivileged "bench" user without sudo.
cat > "$tmp/cloud-init.yaml" <<EOF
#cloud-config
package_update: true
packages:
  - $JDK_PACKAGE
  - curl
users:
  - default
  - name: bench
    shell: /bin/bash
    lock_passwd: true
runcmd:
  - curl -fsSL -o /usr/local/bin/lein https://raw.githubusercontent.com/technomancy/leiningen/$LEIN_VERSION/bin/lein
  - chmod +x /usr/local/bin/lein
  - runuser -u bench -- env HOME=/home/bench /usr/local/bin/lein version
EOF

# Runs on the server as root, detached from SSH so a dropped connection doesn't kill it.
cat > "$tmp/run.sh" <<EOF
#!/bin/bash
as_bench() { runuser -u bench -- env HOME=/home/bench "\$@"; }
mkdir -p /root/results
cd /home/bench/jsonista
# Keep background package updates from disturbing the measurements.
systemctl stop unattended-upgrades.service apt-daily.timer apt-daily-upgrade.timer 2>/dev/null
{ echo "commit: $rev"; echo "server type: $SERVER_TYPE ($LOCATION)"; echo
  lscpu; echo; free -g; echo; java -version 2>&1; as_bench lein version; uname -a
  echo "benchmarks run as: \$(as_bench id)"; } > /root/results/env.txt
# Fetch dependencies before measuring anything.
as_bench lein deps > /root/results/deps.log 2>&1
vmstat -t 30 > /root/results/vmstat.txt &
vmstat_pid=\$!
uptime > /root/results/uptime-before.txt
as_bench lein jmh $(printf '%q' "$JMH_OPTS") > /root/results/jmh-raw.txt 2> /root/results/jmh-err.txt
echo \$? > /root/results/exit-code.tmp
uptime > /root/results/uptime-after.txt
kill \$vmstat_pid
mv /root/results/exit-code.tmp /root/results/exit-code
EOF

echo "Creating $SERVER_TYPE server $name in $LOCATION."
echo "The server is deleted when this script exits. If the script dies without cleaning up,"
echo "find and delete leftover servers with:"
echo "  hcloud server list -l purpose=jsonista-bench"
echo "  hcloud server delete <name>"
created=1
hcloud server create --name "$name" --type "$SERVER_TYPE" --image "$IMAGE" \
    --location "$LOCATION" --ssh-key "$HCLOUD_SSH_KEY" \
    --user-data-from-file "$tmp/cloud-init.yaml" --label purpose=jsonista-bench >/dev/null
ip=$(hcloud server ip "$name")
host="root@$ip"
echo "Server is at $ip, waiting for SSH..."

for _ in $(seq 60); do
    ssh "${ssh_opts[@]}" "$host" true 2>/dev/null && break
    sleep 5
done
ssh "${ssh_opts[@]}" "$host" true

echo "Waiting for cloud-init (JDK and Leiningen install)..."
ssh "${ssh_opts[@]}" "$host" cloud-init status --wait >/dev/null \
    || { echo "cloud-init failed:" >&2
         ssh "${ssh_opts[@]}" "$host" tail -50 /var/log/cloud-init-output.log >&2; exit 1; }

echo "Uploading $rev..."
git archive --format=tar "$REF" | ssh "${ssh_opts[@]}" "$host" \
    'mkdir -p /home/bench/jsonista && tar -x -C /home/bench/jsonista && chown -R bench:bench /home/bench/jsonista'
scp -q "${ssh_opts[@]}" "$tmp/run.sh" "$host:/root/run.sh"
ssh "${ssh_opts[@]}" "$host" 'nohup bash /root/run.sh > /root/run.log 2>&1 < /dev/null &'

echo "Benchmarks started at $(date +%H:%M). Progress:"
deadline=$((SECONDS + MAX_WAIT_MIN * 60))
until ssh "${ssh_opts[@]}" "$host" test -f /root/results/exit-code 2>/dev/null; do
    if ((SECONDS > deadline)); then
        echo "Gave up after $MAX_WAIT_MIN minutes." >&2
        mkdir -p "$out"
        scp -q -r "${ssh_opts[@]}" "$host:/root/results/." "$out/" || true
        exit 1
    fi
    sleep 60
    progress=$(ssh "${ssh_opts[@]}" "$host" \
        "grep -o '{:% [^}]*}' /root/results/jmh-raw.txt 2>/dev/null | tail -1" 2>/dev/null || true)
    echo "  $(date +%H:%M) ${progress:-starting}"
done

mkdir -p "$out"
scp -q -r "${ssh_opts[@]}" "$host:/root/results/." "$out/"
scp -q "${ssh_opts[@]}" "$host:/root/run.log" "$out/"

exit_code=$(cat "$out/exit-code")
if [[ $exit_code != 0 ]]; then
    echo "lein jmh failed with exit code $exit_code, see $out/jmh-err.txt" >&2
    exit 1
fi

# JMH's progress output uses carriage returns; turn them into newlines before cleaning up.
tr '\r' '\n' < "$out/jmh-raw.txt" | sed 's/{:% [^}]*}//g; s/ *$//' | grep -v '^$' > "$out/results.txt"
rows=$(grep -c '^jsonista\.jmh/' "$out/results.txt" || true)

# vmstat's "st" column is CPU steal: anything above 0 means the host took CPU time away.
steal=$(awk '!c { for (i = 1; i <= NF; i++) if ($i == "st") c = i; next }
             $1 ~ /^[0-9]+$/ { n++; s += $c; if ($c > m) m = $c }
             END { if (n) printf "avg %.1f%%, max %d%% over %d samples", s/n, m, n }' "$out/vmstat.txt")

echo
echo "Done: $rows benchmark rows in $out/results.txt"
echo "Server:      $SERVER_TYPE ($LOCATION)"
echo "CPU:         $(sed -n 's/^Model name: *//p' "$out/env.txt" | head -1), $(sed -n 's/^CPU(s): *//p' "$out/env.txt" | head -1) vCPUs"
echo "JDK:         $(grep -m1 -E '^(openjdk|java) version' "$out/env.txt")"
echo "Load before: $(cat "$out/uptime-before.txt")"
echo "Load after:  $(cat "$out/uptime-after.txt")"
echo "CPU steal:   ${steal:-no vmstat samples}"
echo
echo "Generate charts with:"
echo "  python3 docs/benchmark_charts.py $out/results.txt"
