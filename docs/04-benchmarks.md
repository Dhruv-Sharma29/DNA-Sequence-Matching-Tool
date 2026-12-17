# 04 — Benchmarks

Everything in `results/` comes from one command (about 25 minutes on the machine below):

```bash
scripts/fetch-genomes.sh      # once: E. coli from NCBI, checksum-verified
make results                  # JMH suite + stats + every figure (needs matplotlib)
make plots                    # figures only, from the committed JSON
```

- `results/jmh-core.json`: raw JMH output (all timings).
- `results/stats.json`: numbers that are not timings, from `./gradlew :core:benchStats`
  (index sizes, bytes allocated while building, comparison counts).
- `results/plots/*.png`: drawn by `scripts/plots.py` from those two files.

## Machine

| | |
|---|---|
| CPU | Apple M4 (10 cores) |
| RAM | 16 GB |
| OS | macOS 27.2.1 |
| JDK | Oracle Java 25.0.1 (HotSpot), bytecode targets Java 17 |
| JMH | 1.37, `-Xmx3g`; E. coli benchmarks 2 forks, parameter sweeps 1 fork (see each class) |

## Setup

- Genome: E. coli K-12 MG1655, NC_000913.3, 4,641,652 bp (see `data/genomes.yaml`).
- `ExactSearchBenchmark`: one forward-strand exact query per operation, average
  time. Patterns are 256 fixed random substrings of the genome (seed 2026), so
  each has at least one hit. The online algorithms search a `String`, their
  fastest input; the FM-index is the 2-bit heap index.
- `IndexBuildBenchmark`: single-shot time for one build of each structure,
  2 warm-up and 5 measured shots per fork.

## Week 7: scaling, trade-offs, worst cases (17 Dec 2026)

### Crossover: when does building the index pay off? (`results/plots/crossover.png`)

Queries needed before the build time is recovered = build time ÷ (online query − FM locate),
exact 20-mers on random genomes:

| Genome size | Build (ms) | FM locate (µs) | Boyer-Moore (ms) | Break-even vs BM | vs KMP |
|---|---|---|---|---|---|
| 1 Mb | 50 ± 17 | 0.61 | 2.37 | 21 | 18 |
| 4.6 Mb | 260 ± 9 | 0.63 | 11.1 | 23 | 20 |
| 10 Mb | 739 ± 21 | 0.74 | 24.6 | 30 | 26 |
| 46 Mb | 4,485 ± 454 | 0.75 | 123 | 36 | 35 |

From 1 to 46 Mb the index pays for itself after roughly **20–36 queries**. Both build
time and online query time grow about linearly, so the break-even point stays in the
tens; it creeps up because SA-IS gets slower per base as the working set outgrows
the CPU caches. Below 1 Mb a build takes milliseconds and single-shot timing is
dominated by JIT and GC noise (±86% at 100 kb), so those points are not reliable.

### Scaling (`results/plots/scaling.png`)

- FM-index query time barely moves with genome size: locate 0.44 → 0.75 µs and count
  0.23 → 0.37 µs from 10 kb to 46 Mb (4,600× more sequence).
- Boyer-Moore and KMP grow linearly: 22 µs → 123 ms.
- Index size is 0.69 bytes/base at every size. Building allocates ~22 bytes per base
  in total (all allocations summed, not peak heap).

### Memory vs speed (`results/plots/sampling-tradeoff.png`, E. coli)

| Occ every | SA every | Bytes/base | Locate (µs) |
|---|---|---|---|
| 32 | 4 | 1.94 | 0.33 |
| 128 | 16 | 0.81 | 0.49 |
| **128** | **32** | **0.69** | **0.64** (default) |
| 128 | 128 | 0.59 | 1.53 |
| 1024 | 128 | 0.48 | 3.96 |

SA sampling drives locate time (each hit walks up to SA − 1 steps); Occ spacing drives
the cost of every step. Beyond Occ 128 the extra memory saved is small and queries slow
quickly, which is why 128/32 is the default.

### Mismatches (`results/plots/mismatch-k.png`, E. coli, both strands)

| k | 0 | 1 | 2 | 3 | 4 |
|---|---|---|---|---|---|
| CRISPR guide, 20 nt + NGG (µs) | 6.5 | 22 | 220 | 1,741 | 8,424 |
| Plain 20-mer (µs) | 7.8 | 25 | 220 | 1,735 | 10,473 |

Each extra mismatch costs roughly 5–10× more, because the search tree branches three
ways at every position where a mismatch is still affordable. The NGG PAM barely helps:
it only fixes two of 23 positions, and `N` lets every base through. At k = 4 a guide
takes ~8.4 ms, still fast enough to screen many guides interactively on a bacterial
genome.

### Online algorithms on adversarial text (`results/plots/online-adversarial.png`, 1 Mb)

Comparisons per text base (from `results/stats.json`): Naive reaches 20 on `A…A` with pattern
`A×19 C`; Boyer-Moore (bad-character rule only) reaches 20 on `A…A` with `C A×19`;
KMP never exceeds 2. Time does not follow comparisons one to one: Naive's worst case
costs only 1.3× its random-text time (4.3 vs 3.3 ms) because its comparisons are cheap
and predictable, while Boyer-Moore's worst case takes 3–14× its time on E. coli or `ATAT` text. Rabin-Karp
counts no character comparisons when no hash matches, but its rolling hash makes it
the slowest on random text (9 ms).

### Noise and reruns

The suite was run twice. With 1 warm-up shot, the scaling builds had ±300% intervals
(SA-IS was not yet JIT-compiled), so builds now use 3 warm-up + 5 measured shots.
Across the two runs, the other 113 results changed by a median of 1.0% (max 11.8%).

### Human chr21 index (single run)

Human chr21 (46.7 Mb): index built in 4.0 s (single run, under 1 GB of memory), 32 MB on disk.

## Figures

| | |
|---|---|
| ![Scaling](../results/plots/scaling.png) | ![Memory vs speed](../results/plots/sampling-tradeoff.png) |
| ![Mismatches](../results/plots/mismatch-k.png) | ![Online algorithms on adversarial text](../results/plots/online-adversarial.png) |

---

## Week 4 results (historical)

<details>
<summary>Earlier run, kept for reference</summary>

These came from the Week 4 run; `results/jmh-core.json` now holds the Week 7 run, whose E. coli
numbers agree within a few percent except the FM-index build (322 ± 56 → 277 ± 27 ms).
That difference was not traced to a cause; single-shot build timings vary between runs.

Mean ± 99.9% confidence interval as reported by JMH (10 measurements: 2 forks × 5).

**One exact query on E. coli (µs per query, lower is better)**

| Method | 12-mer | 20-mer |
|---|---|---|
| FM-index `count` | 0.202 ± 0.005 | 0.356 ± 0.009 |
| FM-index `locate` | 0.693 ± 0.041 | 0.636 ± 0.033 |
| Boyer-Moore (bad character) | 11,169 ± 465 | 11,163 ± 908 |
| KMP | 13,627 ± 905 | 13,612 ± 299 |
| Naive | 19,299 ± 4,533 | 16,074 ± 670 |

**One-time build on E. coli (ms, single shot)**

| Structure | Time |
|---|---|
| Suffix array, SA-IS | 289 ± 16 |
| Suffix array, prefix doubling | 992 ± 165 |
| Full FM-index (SA-IS + BWT + Occ + SA samples) | 322 ± 56 |

**Reading these numbers**

- A located query costs ~0.65 µs on the index against ~11 ms for Boyer-Moore:
  about 17,000× faster per query once the index exists.
- Crossover: building the index (322 ms) costs as much as ~29 Boyer-Moore or
  ~24 KMP queries. From roughly the 30th query on, indexing has paid for itself.
  This is one genome size; the plan's headline plot repeats it across sizes.
- Online search time barely depends on pattern length here: with a 4-letter
  alphabet, Boyer-Moore's bad-character rule rarely skips far.
- Count time grows with pattern length (one backward-search step per base);
  locate is dominated by the LF walks to the nearest SA sample.
- The Naive 12-mer result has a wide interval (±23%): treat it as ~16–19 ms.
- Index size on E. coli: 0.69 bytes per base (measured by `EcoliValidationTest`),
  against 4 bytes per base for a plain `int[]` suffix array.

</details>
