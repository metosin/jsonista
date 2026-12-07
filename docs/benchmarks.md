# Benchmarks

jsonista is benchmarked against [data.json](https://github.com/clojure/data.json),
[Cheshire](https://github.com/dakrone/cheshire) and plain [Jackson](https://github.com/FasterXML/jackson-databind)
`ObjectMapper` using [lein-jmh](https://github.com/jgpc42/lein-jmh). The benchmarks are defined in
[test/jsonista/jmh.clj](/test/jsonista/jmh.clj) and [benchmarks.edn](/benchmarks.edn). Each library
encodes and decodes the documents in [dev-resources](/dev-resources), which range from 10 bytes to 100 kB.

The charts are in the [README](/README.md#performance).

## Environment

The current results are from December 2026:

| | |
|---|---|
| Server | Hetzner Cloud `ccx23`, 4 dedicated vCPUs (2 cores / 4 threads), 16 GB |
| CPU | AMD EPYC Milan, 32 MiB L3 |
| OS / JVM | Ubuntu 24.04, OpenJDK 21.0.13 |
| Libraries | Clojure 1.12.6, Jackson 2.23.0, cheshire 6.2.1, data.json 2.5.2 |
| JMH | `:type :quick`, 5 samples per benchmark |

CPU steal stayed at 0% for the whole run, so the dedicated vCPUs were not shared with other tenants.

## Findings

The other libraries have become considerably faster since jsonista was first released.
data.json 2.5 in particular is now close to jsonista on decoding, and slightly faster
for very small documents. jsonista remains clearly faster for encoding small and medium
documents, while Cheshire is on par with it for large (100k) documents.

Throughput relative to jsonista (higher is faster than jsonista):

| encode | 10b | 100b | 1k | 10k | 100k |
|---|---|---|---|---|---|
| data.json | 62% | 33% | 28% | 26% | 37% |
| Cheshire | 29% | 45% | 56% | 69% | 107% |
| Jackson | 108% | 104% | 105% | 96% | 102% |

| decode | 10b | 100b | 1k | 10k | 100k |
|---|---|---|---|---|---|
| data.json | 107% | 95% | 91% | 83% | 85% |
| Cheshire | 35% | 66% | 92% | 93% | 101% |
| Jackson | 104% | 113% | 126% | 129% | 124% |

Most results have an error margin of 2–8%, and the 100k results up to about 11%, so
differences of a few percent are within the noise. The charts show the error bars.

## Running the benchmarks

Locally:

```bash
lein jmh '{:file "benchmarks.edn", :type :quick, :format :table}'
```

The full run takes about 70 minutes. Background load affects the results, so use an
otherwise idle machine.

On a throwaway Hetzner Cloud server with dedicated vCPUs, which is how the current
results were produced:

```bash
HCLOUD_SSH_KEY=<ssh key name> scripts/benchmark-hetzner.sh
```

This needs the [`hcloud`](https://github.com/hetznercloud/cli) CLI with an API token, and an SSH key
uploaded to the Hetzner project. The script copies the results to `bench-results/`, reports
CPU steal, and deletes the server afterwards. See the comments at the top of
[the script](/scripts/benchmark-hetzner.sh) for options.

## Generating the charts

```bash
python3 docs/benchmark_charts.py <lein jmh table output>
```

[docs/benchmark_charts.py](/docs/benchmark_charts.py) needs matplotlib and writes the four
PNGs in `docs/`. Error bars show JMH's 99.9% confidence interval. In the relative charts, the
errors of both scores are combined.

## Results

```
:benchmark                     :name    :mode        :samples  :score              :score-error  :params
-----------------------------  -------  -----------  --------  ------------------  ------------  --------------
jsonista.jmh/encode-data-json  :encode  :throughput  5         4732932.079  ops/s  281373.359    {:size "10b"}
jsonista.jmh/encode-data-json  :encode  :throughput  5         921248.081   ops/s  40370.157     {:size "100b"}
jsonista.jmh/encode-data-json  :encode  :throughput  5         146616.028   ops/s  9669.830      {:size "1k"}
jsonista.jmh/encode-data-json  :encode  :throughput  5         11318.009    ops/s  229.015       {:size "10k"}
jsonista.jmh/encode-data-json  :encode  :throughput  5         1158.516     ops/s  42.508        {:size "100k"}
jsonista.jmh/encode-cheshire   :encode  :throughput  5         2205238.880  ops/s  51127.179     {:size "10b"}
jsonista.jmh/encode-cheshire   :encode  :throughput  5         1250454.879  ops/s  39302.989     {:size "100b"}
jsonista.jmh/encode-cheshire   :encode  :throughput  5         294211.409   ops/s  18816.259     {:size "1k"}
jsonista.jmh/encode-cheshire   :encode  :throughput  5         30212.348    ops/s  1802.508      {:size "10k"}
jsonista.jmh/encode-cheshire   :encode  :throughput  5         3317.613     ops/s  156.159       {:size "100k"}
jsonista.jmh/encode-jsonista   :encode  :throughput  5         7690641.989  ops/s  374861.168    {:size "10b"}
jsonista.jmh/encode-jsonista   :encode  :throughput  5         2759986.853  ops/s  216646.369    {:size "100b"}
jsonista.jmh/encode-jsonista   :encode  :throughput  5         521917.027   ops/s  20893.133     {:size "1k"}
jsonista.jmh/encode-jsonista   :encode  :throughput  5         43880.046    ops/s  1888.819      {:size "10k"}
jsonista.jmh/encode-jsonista   :encode  :throughput  5         3113.333     ops/s  312.223       {:size "100k"}
jsonista.jmh/encode-jackson    :encode  :throughput  5         8277846.000  ops/s  299233.005    {:size "10b"}
jsonista.jmh/encode-jackson    :encode  :throughput  5         2878665.719  ops/s  112603.609    {:size "100b"}
jsonista.jmh/encode-jackson    :encode  :throughput  5         547269.755   ops/s  28268.047     {:size "1k"}
jsonista.jmh/encode-jackson    :encode  :throughput  5         42339.689    ops/s  3211.533      {:size "10k"}
jsonista.jmh/encode-jackson    :encode  :throughput  5         3173.015     ops/s  125.788       {:size "100k"}
jsonista.jmh/decode-data-json  :decode  :throughput  5         6852585.837  ops/s  278640.475    {:size "10b"}
jsonista.jmh/decode-data-json  :decode  :throughput  5         1486095.910  ops/s  84862.078     {:size "100b"}
jsonista.jmh/decode-data-json  :decode  :throughput  5         265932.879   ops/s  7300.806      {:size "1k"}
jsonista.jmh/decode-data-json  :decode  :throughput  5         22429.263    ops/s  673.098       {:size "10k"}
jsonista.jmh/decode-data-json  :decode  :throughput  5         2281.382     ops/s  80.981        {:size "100k"}
jsonista.jmh/decode-cheshire   :decode  :throughput  5         2217986.337  ops/s  42935.520     {:size "10b"}
jsonista.jmh/decode-cheshire   :decode  :throughput  5         1031510.112  ops/s  47996.518     {:size "100b"}
jsonista.jmh/decode-cheshire   :decode  :throughput  5         268651.483   ops/s  15317.555     {:size "1k"}
jsonista.jmh/decode-cheshire   :decode  :throughput  5         25159.456    ops/s  1010.675      {:size "10k"}
jsonista.jmh/decode-cheshire   :decode  :throughput  5         2725.298     ops/s  111.732       {:size "100k"}
jsonista.jmh/decode-jsonista   :decode  :throughput  5         6389375.588  ops/s  127900.908    {:size "10b"}
jsonista.jmh/decode-jsonista   :decode  :throughput  5         1569414.535  ops/s  64092.853     {:size "100b"}
jsonista.jmh/decode-jsonista   :decode  :throughput  5         293241.575   ops/s  13386.725     {:size "1k"}
jsonista.jmh/decode-jsonista   :decode  :throughput  5         26917.827    ops/s  1830.735      {:size "10k"}
jsonista.jmh/decode-jsonista   :decode  :throughput  5         2690.972     ops/s  285.628       {:size "100k"}
jsonista.jmh/decode-jackson    :decode  :throughput  5         6628734.514  ops/s  501965.314    {:size "10b"}
jsonista.jmh/decode-jackson    :decode  :throughput  5         1780907.479  ops/s  98621.048     {:size "100b"}
jsonista.jmh/decode-jackson    :decode  :throughput  5         369321.694   ops/s  6088.920      {:size "1k"}
jsonista.jmh/decode-jackson    :decode  :throughput  5         34711.332    ops/s  2254.557      {:size "10k"}
jsonista.jmh/decode-jackson    :decode  :throughput  5         3346.898     ops/s  348.036       {:size "100k"}
```
