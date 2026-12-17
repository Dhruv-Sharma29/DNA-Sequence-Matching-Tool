#!/usr/bin/env python3
"""Draw every benchmark figure from results/jmh-core.json and results/stats.json.

    python3 scripts/plots.py            # writes results/plots/*.png

Needs matplotlib. `make results` reruns the benchmarks first.
"""
import json
import sys
from collections import defaultdict
from pathlib import Path

import matplotlib

matplotlib.use("Agg")
import matplotlib.pyplot as plt

ROOT = Path(__file__).resolve().parent.parent
RESULTS = ROOT / "results"
OUT = RESULTS / "plots"
SECONDS = {"ns/op": 1e-9, "us/op": 1e-6, "ms/op": 1e-3, "s/op": 1.0}
COLORS = {"fm": "#1b7f5b", "fmCount": "#5fb98e", "bm": "#c2532b", "kmp": "#4b6cb7", "naive": "#8a8a8a"}

plt.rcParams.update({"figure.dpi": 130, "axes.spines.top": False, "axes.spines.right": False,
                     "axes.grid": True, "grid.alpha": 0.3, "font.size": 10})


def load_jmh():
    """(benchmark class, method) -> list of (params, seconds, error seconds)."""
    runs = defaultdict(list)
    for r in json.loads((RESULTS / "jmh-core.json").read_text()):
        cls, method = r["benchmark"].split(".")[-2:]
        m = r["primaryMetric"]
        scale = SECONDS[m["scoreUnit"]]
        err = m["scoreError"] if m["scoreError"] == m["scoreError"] else 0.0  # NaN when too few samples
        runs[(cls, method)].append((r.get("params", {}), m["score"] * scale, err * scale))
    return runs


def series(runs, cls, method, key):
    rows = sorted(((float(p[key]), s, e) for p, s, e in runs.get((cls, method), [])), key=lambda t: t[0])
    return [r[0] for r in rows], [r[1] for r in rows], [r[2] for r in rows]


def log_err(values, errors, scale=1.0):
    """Asymmetric error bars for log axes: a lower bar may not reach zero (clipped at 10% of the value)."""
    return [[min(e, 0.9 * v) * scale for v, e in zip(values, errors)], [e * scale for e in errors]]


def require(runs, *keys):
    missing = [k for k in keys if k not in runs]
    if missing:
        print(f"skipping figure: no results for {missing}", file=sys.stderr)
    return not missing


def crossover(runs):
    if not require(runs, ("ScalingBuildBenchmark", "build"), ("ScalingQueryBenchmark", "fmLocate")):
        return
    sizes, build, build_err = series(runs, "ScalingBuildBenchmark", "build", "size")
    _, fm, _ = series(runs, "ScalingQueryBenchmark", "fmLocate", "size")
    fig, ax = plt.subplots(figsize=(6.6, 4.4))
    for method, label, dy in (("boyerMoore", "vs Boyer-Moore", 8), ("kmp", "vs KMP", -14)):
        _, online, _ = series(runs, "ScalingQueryBenchmark", method, "size")
        breakeven = [b / (o - f) for b, o, f in zip(build, online, fm)]
        # uncertainty from the build time, which dominates (query intervals are much tighter)
        err = [y * e / b for y, e, b in zip(breakeven, build_err, build)]
        ax.errorbar(sizes, breakeven, yerr=[[min(e, y) for e, y in zip(err, breakeven)], err], fmt="o-",
                    capsize=2, color=COLORS["bm" if method == "boyerMoore" else "kmp"], label=label)
        for x, y in zip(sizes, breakeven):
            ax.annotate(f"{y:.0f}", (x, y), textcoords="offset points", xytext=(9, dy), fontsize=8)
    ax.set_xscale("log")
    ax.set_ylim(bottom=0)
    ax.set_xlabel("genome size (bases, random sequence)")
    ax.set_ylabel("queries until the index has paid for itself")
    ax.set_title("Index build cost ÷ time saved per query (exact 20-mer)")
    ax.text(0.42, 0.78, "Error bars: 99.9% CI of the build time. Below 1 Mb a\n"
            "build takes milliseconds, so single-shot timing\n(JIT, GC) dominates.",
            transform=ax.transAxes, fontsize=7, color="#555", va="top")
    ax.legend()
    save(fig, "crossover.png")


def scaling(runs):
    if not require(runs, ("ScalingQueryBenchmark", "fmLocate"), ("ScalingBuildBenchmark", "build")):
        return
    stats = json.loads((RESULTS / "stats.json").read_text())["scaling"]
    fig, (left, right) = plt.subplots(1, 2, figsize=(11, 4.2))
    for method, label, color in (("fmCount", "FM-index count", COLORS["fmCount"]),
                                 ("fmLocate", "FM-index locate", COLORS["fm"]),
                                 ("boyerMoore", "Boyer-Moore", COLORS["bm"]), ("kmp", "KMP", COLORS["kmp"])):
        x, y, e = series(runs, "ScalingQueryBenchmark", method, "size")
        left.errorbar(x, [v * 1e6 for v in y], yerr=log_err(y, e, 1e6), fmt="o-", color=color, label=label, capsize=2)
    left.set(xscale="log", yscale="log", xlabel="genome size (bases)", ylabel="µs per query",
             title="One exact 20-mer query")
    left.legend()
    left.text(0.98, 0.02, "99.9% CI, 3 iterations, 1 fork;\nlower bars clipped on log axis", transform=left.transAxes,
              ha="right", fontsize=7, color="#555")
    x, y, e = series(runs, "ScalingBuildBenchmark", "build", "size")
    right.errorbar(x, [v * 1e3 for v in y], yerr=log_err(y, e, 1e3), fmt="o-", color=COLORS["fm"], capsize=2)
    right.set(xscale="log", yscale="log", xlabel="genome size (bases)", ylabel="ms",
              title="FM-index build (SA-IS + BWT + Occ + SA samples)")
    per_base = sorted((s["size"], s["indexBytesPerBase"]) for s in stats)
    right.text(0.03, 0.97, "index size: " + ", ".join(f"{b:.2f}" for _, b in per_base[-3:]) + " bytes/base\n"
               "(largest three sizes)", transform=right.transAxes, va="top", fontsize=8)
    save(fig, "scaling.png")


def sampling(runs):
    if not require(runs, ("SamplingTradeoffBenchmark", "fmLocate")):
        return
    sizes = {(s["occStep"], s["saStep"]): s["indexBytesPerBase"]
             for s in json.loads((RESULTS / "stats.json").read_text())["sampling"]}
    by_occ = defaultdict(list)
    for p, s, _ in runs[("SamplingTradeoffBenchmark", "fmLocate")]:
        occ, sa = int(p["occStep"]), int(p["saStep"])
        by_occ[occ].append((sizes[(occ, sa)], s * 1e6, sa))
    fig, ax = plt.subplots(figsize=(6.8, 4.4))
    cmap = plt.get_cmap("viridis")
    for i, occ in enumerate(sorted(by_occ)):
        pts = sorted(by_occ[occ])
        ax.plot([p[0] for p in pts], [p[1] for p in pts], "o-", color=cmap(i / max(1, len(by_occ) - 1)),
                label=f"Occ every {occ}")
        if occ == 128:
            for b, t, sa in pts:
                ax.annotate(f"SA/{sa}", (b, t), textcoords="offset points", xytext=(5, 3), fontsize=7)
    ax.set(xlabel="index size (bytes per base)", ylabel="µs per located 20-mer", yscale="log",
           title="Memory vs speed on E. coli (default: Occ 128, SA 32)")
    ax.legend(fontsize=8)
    save(fig, "sampling-tradeoff.png")


def mismatches(runs):
    if not require(runs, ("MismatchBenchmark", "crisprGuide")):
        return
    fig, ax = plt.subplots(figsize=(6.4, 4.2))
    for method, label, color in (("crisprGuide", "CRISPR guide (20 nt + NGG)", COLORS["fm"]),
                                 ("plain20mer", "plain 20-mer (no PAM)", COLORS["kmp"])):
        k, y, e = series(runs, "MismatchBenchmark", method, "k")
        ax.errorbar(k, [v * 1e6 for v in y], yerr=log_err(y, e, 1e6), fmt="o-", color=color, label=label, capsize=2)
    ax.set(yscale="log", xlabel="mismatches allowed (k)", ylabel="µs per query (both strands)",
           title="Approximate search on E. coli")
    ax.set_xticks(range(0, 5))
    ax.legend()
    save(fig, "mismatch-k.png")


def online(runs):
    stats = json.loads((RESULTS / "stats.json").read_text())["comparisons"]
    cases = ["random", "ecoli", "ATAT", "AAAA_naiveWorst", "AAAA_boyerMooreWorst"]
    algos = ["Naive", "KMP", "Boyer-Moore", "Z-Algorithm", "Aho-Corasick", "Rabin-Karp"]
    have_time = ("OnlineAdversarialBenchmark", "search") in runs
    fig, axes = plt.subplots(1, 2 if have_time else 1, figsize=(12 if have_time else 6.4, 4.4), squeeze=False)
    width = 0.8 / len(algos)
    cmp = {(s["textCase"], s["algorithm"]): s["comparisonsPerBase"] for s in stats}
    times = {}
    if have_time:
        times = {(p["textCase"], p["algorithm"]): s * 1e3 for p, s, _ in runs[("OnlineAdversarialBenchmark", "search")]}
    panels = [(axes[0][0], cmp, "character comparisons per text base")]
    if have_time:
        panels.append((axes[0][1], times, "ms per search (1 Mb text)"))
    cmap = plt.get_cmap("tab10")
    for ax, values, ylabel in panels:
        for j, algo in enumerate(algos):
            xs = [i + (j - len(algos) / 2 + 0.5) * width for i in range(len(cases))]
            ax.bar(xs, [values.get((c, algo), 0) for c in cases], width, color=cmap(j), label=algo,
                   hatch="//" if algo == "Rabin-Karp" and values is cmp else None)
        ax.set_xticks(range(len(cases)))
        ax.set_xticklabels([c.replace("AAAA_", "AAAA\n") for c in cases], fontsize=8)
        ax.set_ylabel(ylabel)
    axes[0][0].set_title("Work per base (Rabin-Karp: hashing not counted)")
    axes[0][0].legend(fontsize=7, ncol=2)
    if have_time:
        axes[0][1].set_title("Time")
    save(fig, "online-adversarial.png")


def save(fig, name):
    OUT.mkdir(parents=True, exist_ok=True)
    fig.tight_layout()
    fig.savefig(OUT / name)
    plt.close(fig)
    print("wrote", (OUT / name).relative_to(ROOT))


if __name__ == "__main__":
    runs = load_jmh()
    for figure in (crossover, scaling, sampling, mismatches, online):
        figure(runs)
