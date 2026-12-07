#!/usr/bin/env python3
"""Generate the README benchmark charts from `lein jmh` table output.

    lein jmh '{:file "benchmarks.edn", :type :quick, :format :table}' > results.txt
    python3 docs/benchmark_charts.py results.txt

Writes docs/json-{encode,decode}.png (relative to jsonista) and
docs/json-{encode,decode}-t.png (absolute throughput). Requires matplotlib.

Error bars show JMH's score error (99.9% confidence interval). For the
relative charts the errors of both scores are combined in quadrature.
"""

import math
import re
import sys
from collections import defaultdict
from pathlib import Path

import matplotlib

matplotlib.use("Agg")
import matplotlib.pyplot as plt  # noqa: E402
from matplotlib.ticker import FuncFormatter, PercentFormatter  # noqa: E402

SIZES = ["10b", "100b", "1k", "10k", "100k"]
LIBS = ["data-json", "cheshire", "jsonista", "jackson"]
COLORS = {"data-json": "#4285f4", "cheshire": "#db4437",
          "jsonista": "#f4b400", "jackson": "#0f9d58"}
ROW = re.compile(r'^jsonista\.jmh/(encode|decode)-(\S+)\s.*?([\d.]+)\s+ops/s\s+([\d.]+).*:size "(\w+)"')


def parse(path):
    scores = defaultdict(dict)  # (op, lib) -> size -> (ops/s, error)
    for line in Path(path).read_text().splitlines():
        m = ROW.match(line)
        if m:
            op, lib, score, error, size = m.groups()
            scores[(op, lib)][size] = (float(score), float(error))
    return scores


def style(ax, title):
    ax.set_title(title, loc="left", fontsize=16, color="#444")
    ax.spines[["top", "right", "left"]].set_visible(False)
    ax.grid(axis="y", color="#ddd")
    ax.set_axisbelow(True)
    ax.tick_params(which="both", left=False)


def human(v, _pos=None):
    for div, suffix in ((1e6, "M"), (1e3, "k")):
        if v >= div:
            return f"{v / div:g}{suffix}"
    return f"{v:g}"


def relative(scores, op, out):
    libs = ["data-json", "cheshire", "jsonista"]
    fig, ax = plt.subplots(figsize=(8, 4.5), dpi=150)
    width = 0.25
    for i, lib in enumerate(libs):
        vals, errs = [], []
        for s in SIZES:
            (a, ea), (b, eb) = scores[(op, lib)][s], scores[(op, "jsonista")][s]
            vals.append(a / b)
            errs.append(0 if lib == "jsonista" else a / b * math.hypot(ea / a, eb / b))
        xs = [x + (i - 1) * width for x in range(len(SIZES))]
        ax.bar(xs, vals, width * 0.9, label=lib, color=COLORS[lib],
               yerr=None if lib == "jsonista" else errs, error_kw={"ecolor": "#333", "capsize": 3, "elinewidth": 1})
    ax.set_xticks(range(len(SIZES)), SIZES)
    ax.yaxis.set_major_formatter(PercentFormatter(1.0))
    ax.set_ylim(0, max(1.0, ax.get_ylim()[1]))
    style(ax, f"Clojure JSON {op}, throughput relative to jsonista")
    ax.legend(ncols=len(libs), loc="upper center", bbox_to_anchor=(0.5, -0.08), frameon=False)
    fig.tight_layout()
    fig.savefig(out)
    plt.close(fig)


def absolute(scores, op, out):
    fig, ax = plt.subplots(figsize=(8, 4.5), dpi=150)
    for lib in LIBS:
        vals = [scores[(op, lib)][s] for s in SIZES]
        # jackson and jsonista often overlap: draw jackson on top, dashed with hollow
        # markers, so jsonista shows through the gaps.
        dashed = lib == "jackson"
        ax.errorbar(SIZES, [v for v, _ in vals], yerr=[e for _, e in vals], marker="o",
                    label=lib, color=COLORS[lib], linewidth=2, capsize=4, elinewidth=1.5,
                    linestyle="--" if dashed else "-",
                    markerfacecolor="white" if dashed else COLORS[lib],
                    zorder=3 if dashed else 2)
    ax.set_yscale("log")
    ax.yaxis.set_major_formatter(FuncFormatter(human))
    ax.set_ylabel("ops/s (log scale)", color="#666")
    style(ax, f"Throughput, JSON {op}")
    ax.legend(ncols=len(LIBS), loc="upper center", bbox_to_anchor=(0.5, -0.08), frameon=False)
    fig.tight_layout()
    fig.savefig(out)
    plt.close(fig)


def main():
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    scores = parse(sys.argv[1])
    docs = Path(__file__).parent
    for op in ("encode", "decode"):
        missing = [(lib, s) for lib in LIBS for s in SIZES if s not in scores[(op, lib)]]
        if missing:
            sys.exit(f"missing {op} results: {missing}")
        relative(scores, op, docs / f"json-{op}.png")
        absolute(scores, op, docs / f"json-{op}-t.png")


if __name__ == "__main__":
    main()
