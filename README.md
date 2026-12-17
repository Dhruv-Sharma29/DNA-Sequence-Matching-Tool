# 🧬 GenomeScan v3

[![Java](https://img.shields.io/badge/Java-17+-ED8B00?style=flat-square&logo=openjdk&logoColor=white)](https://openjdk.org/)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.x-6DB33F?style=flat-square&logo=springboot&logoColor=white)](https://spring.io/projects/spring-boot)
[![Tests](https://github.com/Dhruv-Sharma29/DNA-Sequence-Matching-Tool/actions/workflows/ci.yml/badge.svg)](https://github.com/Dhruv-Sharma29/DNA-Sequence-Matching-Tool/actions)
[![License](https://img.shields.io/badge/License-MIT-blue?style=flat-square)](LICENSE)

**An FM-index genome search engine written from scratch in Java: exact, k-mismatch and
CRISPR off-target search on real genomes, with every result checked against brute force
and every speed claim measured with JMH.**

GenomeScan indexes a genome once (SA-IS suffix array → 2-bit BWT → FM-index, about
0.69 bytes per base) and then answers each query in microseconds, independent of genome
size. It searches both strands, never matches across N runs, and finds CRISPR off-target
sites with up to 4 mismatches. A command-line tool and a REST API with background jobs
share one core library; the original v2 web app stays on as a step-by-step "Learn mode".

![Queries until the index pays for itself](results/plots/crossover.png)

Building the index costs about as much as 20–36 Boyer-Moore searches (1–46 Mb genomes);
from then on each search is thousands of times faster. Details in [docs/04-benchmarks.md](docs/04-benchmarks.md).

---

## What this is, and what it isn't

**It is** a from-scratch implementation of the data structures behind read aligners such
as BWA and Bowtie, built to be measured and verified:

- **Suffix array** by SA-IS (linear time), cross-checked against an independent
  prefix-doubling builder and against sorting every suffix directly.
- **FM-index**: 2-bit packed BWT, occurrence checkpoints, sampled suffix array; saved as
  a versioned file that the server memory-maps instead of reading into its heap.
- **k-mismatch search** by backtracking over the index, pruned with a lower bound on the
  mismatches the rest of the pattern still needs (the D array from BWA's paper).
- **CRISPR mode**: spacer + 3′ PAM (e.g. SpCas9 `NGG`), ≤ k spacer mismatches, both strands.
- **Six online algorithms** (Naive, KMP, Boyer-Moore, Rabin-Karp, Z, Aho-Corasick) as
  baselines and teaching material.

**It isn't** a replacement for established tools. BWA, Bowtie and Cas-OFFinder are far
more optimized and feature-complete; GenomeScan was not benchmarked against BWA or Bowtie.
It was compared with **Cas-OFFinder 2.4.1** for correctness: on E. coli, 30 guides,
NGG, ≤ 4 mismatches, both tools report the same 49 sites
([docs/03-correctness.md](docs/03-correctness.md)). It does not yet handle DNA/RNA bulges or
compute off-target scores such as CFD.

---

## Results (JMH, Apple M4)

| E. coli K-12 (4.6 Mb) | FM-index | Boyer-Moore | KMP |
|---|---|---|---|
| One exact 20-mer search (locate) | **0.61 µs** | 10.3 ms | 12.9 ms |
| One-time index build | 277 ms | — | — |
| Memory | 0.69 bytes/base | text only | text only |

- FM-index search time stays under 1 µs from 10 kb to 46 Mb; online search grows linearly.
- Human chr21 (46.7 Mb): index built in 4.0 s (single run, under 1 GB of memory), 32 MB on disk.
- A CRISPR guide with up to 4 mismatches takes ~8.4 ms on E. coli; each extra mismatch costs 5–10×.
- The default sampling (Occ every 128 rows, SA every 32 positions) sits at the knee of the
  memory/speed curve.

All figures and tables regenerate with one command (`make results`); machine, method and
caveats are in [docs/04-benchmarks.md](docs/04-benchmarks.md).

| | |
|---|---|
| ![Scaling](results/plots/scaling.png) | ![Memory vs speed](results/plots/sampling-tradeoff.png) |
| ![Mismatches](results/plots/mismatch-k.png) | ![Online algorithms on adversarial text](results/plots/online-adversarial.png) |

---

## Correctness

Every search path is compared with a brute-force answer:

| Check | Data | Result |
|---|---|---|
| Online algorithms, FM-index, k-mismatch, both strands | jqwik property tests: thousands of random, N-containing, periodic and adversarial inputs per run | Identical hit sets |
| SA-IS vs prefix doubling vs sorting every suffix | Random and periodic text, with and without sentinel | Identical |
| FM-index vs Naive | E. coli K-12, 204 patterns, both strands | 160,642 hits identical |
| CRISPR vs brute-force scan | E. coli, 30 guides, NGG, ≤ 4 mismatches | 49/49 sites identical |
| CRISPR vs **Cas-OFFinder 2.4.1** | Same 30 guides | 49/49 identical, 0 found by one tool only |
| Exact and CRISPR around N runs | Human chr21 (6.6 M N in 49 runs) | Identical to `indexOf` / brute force |

Deliberately planted bugs (an Occ off-by-one, a missing N-row correction, wrong S/L
typing in SA-IS, over-pruning in the mismatch search) each made several tests fail.

---

## Quick start

Requires JDK 17+. Genomes are downloaded from NCBI and checked against the sha256 in
[data/genomes.yaml](data/genomes.yaml) (E. coli K-12 and human chr21); they are not committed.

```bash
git clone https://github.com/Dhruv-Sharma29/DNA-Sequence-Matching-Tool.git
cd DNA-Sequence-Matching-Tool
scripts/fetch-genomes.sh        # NC_000913.3 (E. coli) and NC_000021.9 (chr21), ~52 MB
make indexes                    # data/indexes/{ecoli,chr21}/*.fmi
```

### Command line

```bash
./gradlew :cli:installDist
alias genomescan=cli/build/install/genomescan/bin/genomescan

genomescan index data/genomes/NC_000913.3.fasta idx/      # one .fmi file per FASTA record
genomescan search idx/ GAATTC                             # exact, both strands
genomescan search idx/ GACGCATAAAGATGAGACGC -k 2          # up to 2 mismatches
genomescan crispr idx/ --guides data/guides/ecoli-validation.tsv --pam NGG -k 4 --format bed
```

CRISPR output lists every site where the spacer matches with at most k mismatches and is
directly followed by the PAM. The PAM must match; mismatches are counted only in the
spacer and shown in lower case in the TSV `target` column. N in the genome never matches.
BED coordinates are 0-based with an exclusive end, as BED defines; TSV is 1-based.

### REST API

```bash
GENOMESCAN_GENOMES_DIR=data/indexes ./gradlew :api:bootRun
# or: docker compose up --build      (nginx on :3000, API on localhost:8080, indexes mounted read-only)
# API docs: http://localhost:8080/swagger-ui.html
```

| Endpoint | What it does |
|---|---|
| `GET /api/genomes` | Indexed genomes, their sequences and index sizes |
| `POST /api/search` | `{genome, patterns[], maxMismatches 0-4, strands: both\|+\|-}` |
| `POST /api/crispr` | `{genome, guides: [{id, spacer}], pam: "NGG", maxMismatches 0-4}` |
| `GET /api/jobs/{id}` | Job status and progress |
| `GET /api/jobs/{id}/events` | Server-sent events: `progress` while running, then `done` |
| `GET /api/jobs/{id}/results` | `?page&size` (JSON, ≤ 1000 rows/page), or `?format=tsv\|bed` download |

Small requests (patterns × 10^k ≤ 100) run immediately and return **200** with the first
page of results. Larger ones return **202** with a job ID; follow the SSE stream or poll,
then fetch the results.

```bash
curl -s localhost:8080/api/crispr -H 'Content-Type: application/json' \
  -d '{"genome":"chr21","guides":[{"id":"g1","spacer":"GGCCCCACAGAGCTGGGGTC"}],"maxMismatches":2}'
```

Limits: 100 patterns (8–64 bases, k ≤ length / 5) or 100 guides per request, 100,000 rows
per job, 12 MB request bodies, 60 searches per minute per client. Jobs live in memory (the
latest 200) and are lost on restart.

### Benchmarks and tests

```bash
./gradlew test       # 170 tests; the E. coli and chr21 validations run once the genomes are fetched
make results         # JMH suite + stats + all plots (~25 min; needs matplotlib)
make plots           # plots only, from the committed results
```

---

## Learn mode: the v2 web app

The browser app from v2 is still served at `http://localhost:8080` (or `:3000` with Docker).
It is a teaching tool for the online algorithms on short sequences; it does not yet use the
v3 genome search.

| Tab | What it does |
|---|---|
| 🔬 Matcher | Run one of the six algorithms on your own text and pattern |
| 📊 Benchmark | Compare the six on one input (single-run timings; see `results/` for real benchmarks) |
| 🎬 Visualize | Step through an algorithm with play / pause / step controls |
| 🧬 DNA Utils | Complement, reverse complement, GC content, Hamming / edit distance, k-mers, mutations. Translation runs in the browser only, from the first ATG |
| 📁 FASTA Upload | Parse FASTA files (the API also accepts `.gz`; the browser picker does not) |
| 🕐 History | Recent searches, stored in an in-memory H2 database (cleared on restart; `DELETE /api/history` needs no login) |
| ⚡ KMP / LPS | The KMP failure function and Rabin-Karp rolling hash |
| 📚 Algorithms | Reference cards with complexity and use cases |

| | |
|---|---|
| ![Matcher](screenshots/matcher.png) | ![Visualization](screenshots/visualize.png) |
| ![KMP LPS](screenshots/kmp-lps.png) | ![DNA Utils](screenshots/dna-utils.png) |

The v2 endpoints (`/api/match`, `/api/benchmark`, `/api/dna/utils`, `/api/upload/fasta`,
`/api/history`) remain available. Their `comparisons` count means character comparisons in
the search phase (Rabin-Karp counts only checks after a hash match; Aho-Corasick counts one
automaton step per text base) and `timeNs` is a single wall-clock run.

### Online algorithms

| Algorithm | Worst case | Best case | Space |
|---|---|---|---|
| Naive | O(n·m) | O(n) | O(1) |
| KMP | O(n+m) | O(n+m) | O(m) |
| Boyer-Moore (bad-character rule only) | O(n·m) | O(n/m) | O(σ+m) |
| Rabin-Karp | O(n·m) | O(n+m) | O(1) |
| Z-Algorithm | O(n+m) | O(n+m) | O(n+m) |
| Aho-Corasick (several patterns at once) | O(n+m+z) | O(n+m+z) | O(m·σ) |

On text built to defeat them, Naive and Boyer-Moore each make 20 comparisons per base for
a 20-base pattern, while KMP never exceeds 2 (`results/plots/online-adversarial.png`).

---

## From v2 to v3

v2 was a course project: six textbook algorithms on short strings in a Spring Boot app.
An audit before v3 found bugs that its tests did not catch. Each now has a regression test:

| v2 bug | Effect | Fix |
|---|---|---|
| Input cleaning deleted `N` and other non-ACGT letters | Every position after an N was reported at the wrong coordinate | Non-ACGT symbols are kept in place as N; they never match |
| Commas were stripped before reaching Aho-Corasick | Multi-pattern search was unreachable through the API | `patterns: [...]` in the request |
| "Comparisons" meant different things per algorithm | The benchmark ranked algorithms by inconsistent numbers | One definition, documented |
| `ALL` saved search history twice | Duplicated history rows | Saved once |
| Edit distance built a full (n+1)×(m+1) table, no input cap | Two 50 kb inputs could exhaust memory | Two-row DP and request size caps |
| 500 errors returned exception messages | Internal details leaked to clients | Logged on the server only |

v3 then added the `core` library (no Spring), the FM-index, CRISPR mode, the CLI, the
genome API, the benchmark suite and the validations above.

---

## Project structure

```
├── core/                     Plain Java library, no Spring
│   ├── src/main/.../io/          PackedSequence (2 bits/base + N mask), FastaReader (FASTA / .gz)
│   ├── src/main/.../index/       SuffixArray (SA-IS, prefix doubling), FmIndex, MismatchSearch
│   ├── src/main/.../crispr/      CrisprSearch, OffTargetFormat (BED / TSV)
│   ├── src/main/.../online/      The six online algorithms
│   ├── src/main/.../search/      StrandedSearch (both strands, + strand coordinates)
│   └── src/jmh/                  JMH benchmarks and BenchStats
├── cli/                      `genomescan` command line (picocli): index, search, crispr
├── api/                      Spring Boot: v3 genome search (GenomeRegistry, JobService,
│                             SearchController, request limits) and the v2 endpoints
├── frontend/                 Learn mode (HTML, JS, CSS), served by the API
├── data/                     genomes.yaml (accessions + sha256), guides/ (validation guides)
├── scripts/                  fetch-genomes.sh, plots.py
├── results/                  JMH and stats JSON, plots, Cas-OFFinder comparison outputs
├── validation/               Cas-OFFinder comparison script and procedure
├── Makefile                  make indexes | results | plots
├── Dockerfile, docker-compose.yml, nginx.conf
└── settings.gradle           Modules: core, api, cli
```

Main design decisions: the core library is independent of Spring so the CLI, API and
benchmarks share it; indexes are built offline and memory-mapped by the server;
coordinates are 0-based with an exclusive end internally, 1-based only in TSV output.

---

## Configuration

- `GENOMESCAN_GENOMES_DIR`: directory with one subdirectory of `.fmi` files per genome.
- `CORS_ALLOWED_ORIGINS`: exact comma-separated origins if the frontend is hosted
  elsewhere (wildcards are rejected). Same-origin only by default.
- The H2 console is off by default; the `dev` Spring profile enables it for local debugging.
- Behind the bundled nginx, the rate limit uses the client address from `X-Forwarded-For`.
  Docker binds the API port to localhost, so remote clients reach it only through nginx;
  processes on the host itself could still set that header.

## Data sources

- *Escherichia coli* str. K-12 substr. MG1655, complete genome: NCBI RefSeq
  [NC_000913.3](https://www.ncbi.nlm.nih.gov/nuccore/NC_000913.3)
- *Homo sapiens* chromosome 21, GRCh38.p14: NCBI RefSeq
  [NC_000021.9](https://www.ncbi.nlm.nih.gov/nuccore/NC_000021.9)
- Cas-OFFinder 2.4.1, bioconda build, used only for validation:
  [github.com/snugel/cas-offinder](https://github.com/snugel/cas-offinder)

## Authors

[**Dhruv Sharma**](https://github.com/Dhruv-Sharma29) ·
[**Vansh Chowdhury**](https://github.com/itsvnsh) ·
[**Arnav Chauhan**](https://github.com/ArnavChauhan07)

## License

[MIT](LICENSE)
