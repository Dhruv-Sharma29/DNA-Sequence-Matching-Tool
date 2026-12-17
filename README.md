# 🧬 GenomeScan v3

[![Java](https://img.shields.io/badge/Java-17+-ED8B00?style=flat-square&logo=openjdk&logoColor=white)](https://openjdk.org/)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.x-6DB33F?style=flat-square&logo=springboot&logoColor=white)](https://spring.io/projects/spring-boot)
[![Tests](https://github.com/Dhruv-Sharma29/DNA-Sequence-Matching-Tool/actions/workflows/ci.yml/badge.svg)](https://github.com/Dhruv-Sharma29/DNA-Sequence-Matching-Tool/actions)
[![License](https://img.shields.io/badge/License-MIT-blue?style=flat-square)](LICENSE)

**An FM-index genome search engine written from scratch in Java: exact, k-mismatch and
CRISPR off-target search on real genomes, with every result checked against brute force
and every speed claim measured with JMH.**

> **Status:** [v3.0.0 released](https://github.com/Dhruv-Sharma29/DNA-Sequence-Matching-Tool/releases/tag/v3.0.0):
> core library, `genomescan` CLI, REST API, web front end (genome search with an igv.js
> browser, Learn mode, Benchmarks) and a Docker image. 171 tests. Validated on E. coli K-12
> and human chr21. Not yet: a public deployment.

- **Index once, search in microseconds.** GenomeScan indexes a genome once (SA-IS suffix
  array → 2-bit BWT → FM-index, about 0.69 bytes per base) and then answers each query in
  microseconds, independent of genome size.
- **Exact, k-mismatch and CRISPR off-target search** on real genomes. It searches both
  strands, never matches across N runs, and finds CRISPR off-target sites with up to 4
  mismatches.
- **Checked, not just fast.** Every result is compared with brute force, CRISPR mode with
  Cas-OFFinder 2.4.1 (49/49 sites identical), and every speed claim is a JMH measurement
  that `make results` regenerates.

**Built with** Java 17 · Spring Boot 4 · picocli · JMH · jqwik · Docker · nginx · GitHub Actions

![The search page: a CRISPR guide against human chromosome 21](screenshots/v3-search.png)

One CRISPR guide against human chromosome 21, up to 4 mismatches: 8 sites, returned in about 0.1 s.
Each site is aligned to the guide with its mismatches in colour, placed on the chromosome,
and shown in an embedded igv.js genome browser.

<!-- TODO: demo link: there is no public deployment yet -->

---

## How it works

```mermaid
flowchart LR
    FA["FASTA from NCBI<br/>sha256-checked"] -->|"genomescan index"| FMI[("index files (.fmi)<br/>about 0.69 bytes/base")]
    FMI -->|"memory-mapped"| API["REST API<br/>Spring Boot 4"]
    FMI --> CLI["genomescan CLI"]
    U["Browser or curl"] -->|"port 3000"| NG["nginx<br/>web pages, FASTA for igv.js"]
    NG -->|"proxies /api"| API
    CORE["core library, no Spring<br/>SA-IS, FM-index,<br/>k-mismatch, CRISPR"] -.-> CLI
    CORE -.-> API
```

A command-line tool and a REST API with background jobs share one core library. The web
page runs CRISPR and pattern searches: it previews the guide as you type, aligns every hit
to the query, maps the hits along the chromosome and opens each one in an embedded genome
browser (igv.js). Searches are shareable links. The original v2 web app stays on as a
step-by-step "Learn mode". Components, project layout
and design decisions: [docs/01-architecture.md](docs/01-architecture.md).

---

## Results (JMH, Apple M4)

| E. coli K-12 (4.6 Mb) | FM-index | Boyer-Moore | KMP |
|---|---|---|---|
| One exact 20-mer search (locate) | **0.61 µs** | 10.3 ms | 12.9 ms |
| One-time index build | 277 ms | — | — |
| Memory | 0.69 bytes/base | text only | text only |

![Queries until the index pays for itself](results/plots/crossover.png)

Building the index costs about as much as 20–36 Boyer-Moore searches (1–46 Mb genomes);
from then on each search is thousands of times faster. All figures and tables regenerate
with one command (`make results`); machine, method and caveats are in
[docs/04-benchmarks.md](docs/04-benchmarks.md). The web app's Benchmarks page shows the same results.

---

## Quick start

**Just the web app, with Docker only.** The published image has E. coli and human chr21
built in:

```bash
docker run -p 8080:8080 ghcr.io/dhruv-sharma29/genomescan:v3.0.0   # then open http://localhost:8080
```

To build the same image from source instead (it downloads the genomes from NCBI, checks them
and indexes them, a few minutes the first time): `docker build -t genomescan . && docker run -p 8080:8080 genomescan`.

**Just the command line.** Download `genomescan-3.0.0.zip` from the
[v3.0.0 release](https://github.com/Dhruv-Sharma29/DNA-Sequence-Matching-Tool/releases/tag/v3.0.0),
unzip it and run `bin/genomescan` (Java 17 or later).

**Everything else** requires JDK 17+. Genomes are downloaded from NCBI and checked against the sha256 in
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
Coordinate conventions: [docs/01-architecture.md](docs/01-architecture.md#coordinates).

### REST API

```bash
GENOMESCAN_GENOMES_DIR=data/indexes GENOMESCAN_FASTA_DIR=data/genomes ./gradlew :api:bootRun
# web page: http://localhost:8080   API docs: http://localhost:8080/swagger-ui.html
# a search as a link: http://localhost:8080/?genome=chr21&k=4&q=g1+GGCCCCACAGAGCTGGGGTC
# or: docker compose up --build      (web page on http://localhost:3000; API on localhost:8080)
```

```bash
curl -s localhost:8080/api/crispr -H 'Content-Type: application/json' \
  -d '{"genome":"chr21","guides":[{"id":"g1","spacer":"GGCCCCACAGAGCTGGGGTC"}],"maxMismatches":2}'
```

Endpoints, the 200-or-job rule and limits: [docs/02-api.md](docs/02-api.md).

### Tests

```bash
./gradlew test       # every suite; the E. coli and chr21 validations run once the genomes are fetched
```

Benchmarks and plots: [docs/04-benchmarks.md](docs/04-benchmarks.md).

---

## Reproduce a result

After the quick start (`scripts/fetch-genomes.sh` and `make indexes`):

**One CRISPR result.** The 30 validation guides on E. coli with up to 4 mismatches give the
same 49 sites that Cas-OFFinder 2.4.1 reports ([docs/03-correctness.md](docs/03-correctness.md)):

```bash
./gradlew :cli:installDist
cli/build/install/genomescan/bin/genomescan crispr data/indexes/ecoli \
  --guides data/guides/ecoli-validation.tsv -k 4 -o sites.tsv
diff sites.tsv results/casoffinder-ecoli/genomescan.tsv && echo "identical: $(($(wc -l < sites.tsv) - 1)) sites"
```

**One plot.** `make plots` redraws every figure in `results/plots/` from the committed
measurements (needs matplotlib); `make results` reruns the measurements themselves, in about
25 minutes, before redrawing.

---

## Case study

**The problem.** v2 searched short strings by scanning them. Checking a CRISPR guide means
searching a whole genome, with mismatches, on both strands, many times over; scanning reads
every base for every question (123 ms for one exact 20-mer on 46 Mb).

**The approach.** Read the genome once into an FM-index, then answer each question from the
index in time that depends on the pattern, not the genome. [docs/06-algorithms.md](docs/06-algorithms.md)
explains it on a worked example.

| Decision | Choice | Why | Instead of |
|---|---|---|---|
| Core | Plain Java 17 library, no Spring | JMH is the standard way to benchmark Java; the CLI, API and benchmarks share one core | Rust: faster, but a new language and new algorithms at once |
| Index | FM-index, Occ every 128 rows, SA every 32 positions | A memory/speed trade-off that can be measured: 0.69 bytes per base | A plain suffix array: simpler, 4 bytes per base |
| Suffix sorting | SA-IS, with prefix doubling kept as an independent check | Linear time; two implementations test each other | A library |
| Mismatches | Backtracking with BWA's lower bound | Fits k ≤ 4 on 20-base guides | Seed-and-verify |
| Where indexes are built | Offline, then memory-mapped by the server | Building chr21 takes about 4 s and under 1 GB; serving both genomes fits in a 512 MB container | Building at startup |
| Coordinates | 0-based, half-open inside; 1-based only in TSV | One rule everywhere, converted only at the edges | — |

**How it was checked.** Every search path against brute force, CRISPR mode against
Cas-OFFinder, and deliberately planted bugs to prove the tests catch them
([docs/03-correctness.md](docs/03-correctness.md)).

**What's next.** DNA/RNA bulges and off-target scores such as CFD, then a public deployment.

<!-- TODO: in your own words: what was hardest, and what you would do differently. -->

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

## Limitations

- **It isn't** a replacement for established tools. BWA, Bowtie and Cas-OFFinder are far
  more optimized and feature-complete; GenomeScan was not benchmarked against BWA or Bowtie.
  It was compared with **Cas-OFFinder 2.4.1** for correctness: on E. coli, 30 guides,
  NGG, ≤ 4 mismatches, both tools report the same 49 sites
  ([docs/03-correctness.md](docs/03-correctness.md)). It does not yet handle DNA/RNA bulges or
  compute off-target scores such as CFD.
- The search page lists the first 1,000 rows of a result (TSV and BED downloads have all
  of them), and its genome browser shows one sequence per genome.
- API jobs are kept in memory only, and requests are capped and rate-limited
  ([docs/02-api.md](docs/02-api.md#limits)).
- What the validations do not cover: [docs/03-correctness.md](docs/03-correctness.md#not-covered).

---

## Where to go next

**[docs/01-architecture.md](docs/01-architecture.md)**: how the index, the searches, the CLI
and the API fit together, and why. It is the shortest complete answer to "how does it work?".
Then: [03 Correctness](docs/03-correctness.md) (why the results can be trusted) ·
[04 Benchmarks](docs/04-benchmarks.md) (every timing and how to reproduce it) ·
[all docs](docs/README.md).

---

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
