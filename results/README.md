# Benchmark results

`jmh-core.json` is the raw JMH output of `./gradlew :core:jmh`. It needs the
E. coli genome first:

```bash
scripts/fetch-genomes.sh
./gradlew :core:jmh
```

## Machine

| | |
|---|---|
| CPU | Apple M4 (10 cores) |
| RAM | 16 GB |
| OS | macOS 27.2.1 |
| JDK | Oracle Java 25.0.1 (HotSpot), bytecode targets Java 17 |
| JMH | 1.37, 2 forks, `-Xmx2g` |

## Setup

- Genome: E. coli K-12 MG1655, NC_000913.3, 4,641,652 bp (see `data/genomes.yaml`).
- `ExactSearchBenchmark`: one forward-strand exact query per operation, average
  time. Patterns are 256 fixed random substrings of the genome (seed 2026), so
  each has at least one hit. The online algorithms search a `String`, their
  fastest input; the FM-index is the 2-bit heap index.
- `IndexBuildBenchmark`: single-shot time for one build of each structure,
  2 warm-up and 5 measured shots per fork.

## Results (17 Dec 2026)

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
