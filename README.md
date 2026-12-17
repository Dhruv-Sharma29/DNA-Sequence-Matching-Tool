# 🧬 GenomeScan v2.0

<div align="center">

![GenomeScan Banner](https://img.shields.io/badge/GenomeScan-DNA%20Pattern%20Matching-008B8B?style=for-the-badge&logo=data:image/svg+xml;base64,PHN2ZyB4bWxucz0iaHR0cDovL3d3dy53My5vcmcvMjAwMC9zdmciIHZpZXdCb3g9IjAgMCAyNCAyNCI+PHBhdGggZmlsbD0iI2ZmZiIgZD0iTTEyIDJhMTAgMTAgMCAxIDAgMCAyMEExMCAxMCAwIDAgMCAxMiAyeiIvPjwvc3ZnPg==)

[![Java](https://img.shields.io/badge/Java-17+-ED8B00?style=flat-square&logo=openjdk&logoColor=white)](https://openjdk.org/)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.x-6DB33F?style=flat-square&logo=springboot&logoColor=white)](https://spring.io/projects/spring-boot)
[![Gradle](https://img.shields.io/badge/Gradle-Build-02303A?style=flat-square&logo=gradle&logoColor=white)](https://gradle.org/)
[![Tests](https://github.com/Dhruv-Sharma29/DNA-Sequence-Matching-Tool/actions/workflows/ci.yml/badge.svg)](https://github.com/Dhruv-Sharma29/DNA-Sequence-Matching-Tool/actions)
[![Docker](https://img.shields.io/badge/Docker-Ready-2496ED?style=flat-square&logo=docker&logoColor=white)](/)
[![License](https://img.shields.io/badge/License-MIT-blue?style=flat-square)](LICENSE)

</div>

---

## 📌 Overview

**GenomeScan** is a full-stack DNA sequence pattern matching application implementing **6 string-matching algorithms** with a Spring Boot REST API backend, H2 database persistence, and an interactive dark/light-themed frontend featuring step-by-step algorithm visualization, Chart.js benchmarks, and FASTA file upload.

---

## ✨ Features

| Tab | Description |
|-----|-------------|
| 🔬 **Matcher** | Run any of 6 algorithms on custom genome + pattern input |
| 📊 **Benchmark** | Compare all 6 algorithms with Chart.js bar charts + scaling analysis |
| 🎬 **Visualize** | Step-by-step algorithm visualization with play/pause/step controls |
| 🧬 **DNA Utils** | Bioinformatics tools: complement, reverse complement, GC content, translation, Hamming/Edit distance, k-mer frequency, mutation detection |
| 📁 **FASTA Upload** | Drag-and-drop FASTA file parsing for real bioinformatics workflows |
| 🕐 **History** | Persistent search history stored in H2 database |
| ⚡ **KMP / LPS** | Visualize the KMP Failure Function and Rabin-Karp rolling hash |
| 🗺️ **Flow** | Request flow diagram, design patterns, and architecture overview |
| 📚 **Algorithms** | Reference cards for all 6 algorithms with complexity and use cases |

---

## 🧠 Algorithms Implemented

| Algorithm | Time (worst) | Time (best) | Space | Best For |
|-----------|-------------|-------------|-------|----------|
| **Naive** | O(n·m) | O(n) | O(1) | Small text, simple use |
| **KMP** (Knuth-Morris-Pratt) | O(n+m) | O(n+m) | O(m) | Repetitive patterns, streaming |
| **Rabin-Karp** | O(n·m) | O(n+m) | O(1) | Multi-pattern search |
| **Boyer-Moore** | O(n·m) | O(n/m) | O(σ+m) | Long patterns, large text |
| **Z-Algorithm** | O(n+m) | O(n+m) | O(n+m) | Clean code, cache-friendly |
| **Aho-Corasick** ★ | O(n+m+z) | O(n+m+z) | O(m×σ) | Simultaneous multi-pattern search |

> ★ **Aho-Corasick** is a trie-based automaton with failure links (generalized KMP). It searches for multiple patterns in a single pass — used in gene motif discovery and intrusion detection systems.

---

## 🏗️ Project Structure

```
GenomeScan/
├── core/                         # Plain Java library, no Spring (jqwik property tests)
│   ├── src/jmh/                      # JMH benchmarks (./gradlew :core:jmh)
│   └── src/main/java/com/example/dna/core/
│       ├── crispr/
│       │   ├── CrisprSearch.java         # Spacer + PAM, ≤k spacer mismatches, both strands
│       │   └── OffTargetFormat.java      # BED6 (0-based) and TSV (1-based) output
│       ├── index/
│       │   ├── SuffixArray.java          # SA-IS (linear) + prefix doubling (reference)
│       │   ├── FmIndex.java              # 2-bit BWT + Occ + sampled SA; save/mmap load
│       │   └── MismatchSearch.java       # k-mismatch backtracking with lower-bound pruning
│       ├── io/
│       │   ├── PackedSequence.java       # 2 bits/base + N-run mask, exact coordinates
│       │   ├── FastaReader.java          # Streaming multi-record FASTA / FASTA.gz
│       │   └── FastaRecord.java
│       ├── online/
│       │   ├── StringMatchingStrategy.java   # Strategy Pattern interface
│       │   ├── NaiveStrategy.java · KmpStrategy.java · RabinKarpStrategy.java
│       │   ├── BoyerMooreStrategy.java · ZAlgorithmStrategy.java
│       │   ├── AhoCorasickStrategy.java      # ★ Trie + failure links
│       │   └── MatchResult.java              # positions, comparisons, time
│       └── search/
│           └── StrandedSearch.java       # Both strands, + strand coordinates
│
├── cli/                          # `genomescan` command line (picocli): index, search, crispr
├── api/                          # Spring Boot REST API, depends on core
│   └── src/main/java/com/example/dna/
│       ├── config/                       # AlgorithmConfig (core algorithms as beans), RequestLimitFilter
│       ├── genome/GenomeRegistry.java    # Loads data/indexes/<genome>/*.fmi (memory-mapped)
│       ├── job/JobService.java           # Sync/async search jobs, SSE progress
│       ├── controller/                   # SearchController (v3), ApiController + FileController (v2)
│       ├── dto/                          # Validated request DTOs + input limits
│       ├── exception/                    # GlobalExceptionHandler
│       ├── model/ · repository/          # SearchHistory (JPA, in-memory H2)
│       └── service/MatcherService.java   # Strategy dispatch
│
├── data/genomes.yaml             # Reference genome accessions + sha256 (FASTA not committed)
├── data/guides/                  # CRISPR guide sets used for validation
├── scripts/fetch-genomes.sh      # Download from NCBI and verify checksums
├── Makefile                      # make results: benchmarks + stats + every plot
├── scripts/plots.py              # Draws results/plots/*.png from the JSON results
├── results/                      # JMH + stats JSON, plots, machine specs; Cas-OFFinder outputs
├── validation/                   # Cas-OFFinder comparison script + procedure
├── frontend/                     # index.html, script.js, style.css (served by api)
├── Dockerfile                    # Multi-stage build of :api
├── docker-compose.yml            # Backend + nginx frontend
├── .github/workflows/ci.yml      # Build & test both modules
├── settings.gradle               # Multi-module: core, api
└── README.md
```

---

## 🎨 Design Patterns Used

| Pattern | Where | Purpose |
|---------|-------|---------|
| **Strategy** | `StringMatchingStrategy` interface | Pluggable algorithm dispatch without switch-case |
| **MVC** | Controller → Service → Algorithm | Separation of concerns |
| **Repository** | `SearchHistoryRepository` | Data access abstraction with Spring Data JPA |
| **DTO** | `MatchRequest`, `ApiResponse`, etc. | Type-safe request/response with validation |
| **Template Method** | JPA entity lifecycle | Auto-generated SQL from method names |

---

## 🔌 API Endpoints

| Method | Endpoint | Description |
|--------|----------|-------------|
| `POST` | `/api/match` | Run pattern matching with selected algorithm |
| `POST` | `/api/benchmark` | Benchmark all 6 algorithms |
| `POST` | `/api/dna/utils` | Bioinformatics utilities |
| `POST` | `/api/upload/fasta` | Upload and parse FASTA files |
| `GET` | `/api/history` | Get search history |
| `DELETE` | `/api/history` | Clear search history |
| `GET` | `/api/health` | Health check |
| `GET` | `/swagger-ui.html` | Interactive API documentation |

> All endpoints use typed DTOs with `@Valid` bean validation. Errors are handled by `@ControllerAdvice`.

---

## 🚀 Getting Started

### Prerequisites
- JDK 17+ (Gradle runs on the installed JDK; compilation targets Java 17)
- Gradle (or use the included `gradlew` wrapper)

### Run the Backend

```bash
# Clone the repo
git clone https://github.com/Dhruv-Sharma29/DNA-Sequence-Matching-Tool.git
cd DNA-Sequence-Matching-Tool

# Build and run Spring Boot
./gradlew :api:bootRun
# Server starts at http://localhost:8080
# Swagger UI at http://localhost:8080/swagger-ui.html
# H2 console is disabled by default. For local debugging only:
# SPRING_PROFILES_ACTIVE=dev ./gradlew :api:bootRun
```

### Open the Frontend

Open `http://localhost:8080` after starting the backend. Gradle bundles the frontend into the application, and its API requests use the same origin. The Docker frontend on port 3000 proxies `/api/` to the backend.
The UI auto-checks `GET /api/health` and shows the green **API Connected** dot when the backend is up.

### Run Tests

```bash
./gradlew test
# Algorithms, service, integration, and CORS tests; see generated reports for counts
```

### Docker

```bash
docker compose up --build
# Backend: http://localhost:8080
# Frontend: http://localhost:3000
```

---

## 🧬 Command line: index once, search many times

```bash
./gradlew :cli:installDist
alias genomescan=cli/build/install/genomescan/bin/genomescan

scripts/fetch-genomes.sh                                  # E. coli K-12 from NCBI, checksum-verified
genomescan index data/genomes/NC_000913.3.fasta idx/      # one .fmi file per FASTA record
genomescan search idx/ GAATTC                             # exact, both strands
genomescan search idx/ GACGCATAAAGATGAGACGC -k 2          # up to 2 mismatches
genomescan crispr idx/ --guides data/guides/ecoli-validation.tsv --pam NGG -k 4 --format bed
```

CRISPR mode reports every site where a spacer matches with at most k mismatches
and is directly followed by the PAM (3′ PAM, e.g. SpCas9 `NGG`), on both strands.
The PAM must match; mismatches are only counted in the spacer, and shown in lower
case in the TSV `target` column. N in the genome never matches. No off-target
score (such as CFD) is computed yet.

Coordinates: BED is 0-based with an exclusive end, as the BED format defines;
TSV is 1-based and inclusive, as genome browsers display positions.

---

## 🌐 REST API v3: indexed genomes

```bash
scripts/fetch-genomes.sh && make indexes          # data/indexes/{ecoli,chr21}/*.fmi
GENOMESCAN_GENOMES_DIR=data/indexes ./gradlew :api:bootRun
# or: docker compose up   (mounts data/indexes read-only; API docs at localhost:8080/swagger-ui.html)
```

| Endpoint | What it does |
|---|---|
| `GET /api/genomes` | Indexed genomes, their sequences and index sizes |
| `POST /api/search` | `{genome, patterns[], maxMismatches 0-4, strands: both\|+\|-}` |
| `POST /api/crispr` | `{genome, guides: [{id, spacer}], pam: "NGG", maxMismatches 0-4}` |
| `GET /api/jobs/{id}` | Job status and progress |
| `GET /api/jobs/{id}/events` | Server-sent events: `progress` while running, then `done` |
| `GET /api/jobs/{id}/results` | `?page&size` (JSON, ≤1000 rows/page), or `?format=tsv\|bed` download |

Small requests (patterns × 10^k ≤ 100) run immediately and return **200** with the
first page of results. Larger ones return **202** with a job ID and a `Location`
header; follow the SSE stream or poll, then fetch results.

```bash
curl -s localhost:8080/api/crispr -H 'Content-Type: application/json' \
  -d '{"genome":"ecoli","guides":[{"id":"g1","spacer":"GTTCAGGCTCGCGGGTAGCC"}],"maxMismatches":2}'
```

Limits: up to 100 patterns (8–64 bases, k ≤ length/5) or 100 guides per request,
100,000 result rows per job, POST bodies up to 12 MB, 60 searches per minute per
client. Jobs are kept in memory (the latest 200) and are lost on restart. JSON
coordinates are 0-based with an exclusive end; TSV is 1-based; BED is 0-based.

---

## ⚡ Index performance (JMH)

![Queries until the index pays for itself](results/plots/crossover.png)

| E. coli K-12 | FM-index | Boyer-Moore | KMP |
|---|---|---|---|
| One exact 20-mer query (locate) | **0.63 µs** | 10.3 ms | 12.9 ms |
| One-time build | 264 ms | — | — |
| Memory | 0.69 bytes/base | text only | text only |

- From 1 to 46 Mb, the index pays for itself after about **20–36 queries**.
- FM-index query time stays under 1 µs from 10 kb to 46 Mb; online search grows linearly.
- CRISPR guide with up to 4 mismatches on E. coli: ~8.5 ms (each extra mismatch costs 5–10×).

All figures (scaling, memory/speed trade-off, mismatches, worst cases of the online
algorithms) regenerate with `make results`; tables, machine and caveats are in
[results/README.md](results/README.md).

---

## 🧪 Testing

| Test Suite | Count | Framework | Coverage |
|-----------|-------|-----------|----------|
| `AlgorithmsTest` (core) | 62 | JUnit 5 Parameterized | All 6 algorithms, edge cases, cross-validation |
| `OnlineAlgorithmProperties` (core) | 5 × 1,000 cases | jqwik | Every algorithm vs a `String.indexOf` oracle on random, N-containing, low-entropy and periodic text; packed text = String text; multi-pattern Aho-Corasick |
| `PackedSequenceProperties` (core) | 6 | jqwik | 2-bit round trip, N mask, reverse complement, sub-sequences |
| `FastaReaderTest` (core) | 6 | jqwik | Round trip over line widths, CRLF, gzip; comments, limits, malformed input |
| `SuffixArrayProperties` (core) | 7 | jqwik | SA-IS and prefix doubling vs sorting every suffix directly and vs each other, incl. long repeats and no-sentinel input |
| `MismatchSearchProperties` (core) | 6 | jqwik | k-mismatch search vs scoring every window, both strands: plain patterns, periodic text, spacer + IUPAC PAM, k = 0 equals exact search |
| `CrisprSearchTest` / `EcoliCrisprValidationTest` (core) | 3 + 1 | JUnit 5 | Strand, coordinates, lower-case mismatches, BED/TSV; all 30 E. coli guides (NGG, ≤4 mismatches) identical to an independent brute-force scan |
| Cas-OFFinder 2.4.1 comparison | 30 guides | `validation/` | E. coli, NGG, ≤4 mismatches: 49/49 sites identical, 0 only in one tool ([validation/README.md](validation/README.md)) |
| `SearchApiTest` / `RequestLimitFilterTest` (api) | 5 + 2 | MockMvc | v3 search and CRISPR on a planted test genome: 200 vs 202 job, polling, paging, TSV/BED, SSE, validation errors; rate and body limits |
| `GenomeScanTest` (cli) | 2 | JUnit 5 | FASTA → index directory → search / crispr output, error messages |
| `FmIndexFileTest` (core) | 3 | jqwik | Save → memory-map → query equals the in-memory index; bad magic, version, truncation rejected |
| `FmIndexProperties` (core) | 7 | jqwik | Count and locate vs an `indexOf` oracle, across Occ/SA-sample boundaries; no hits across N runs; both strands vs online search |
| `EcoliValidationTest` (core) | 1 | JUnit 5 | FM-index vs Naive on the real E. coli K-12 genome (NC_000913.3), 204 patterns, both strands. Skipped unless `scripts/fetch-genomes.sh` has run |
| `Chr21ValidationTest` (core) | 1 | JUnit 5 | Human chr21 (46.7 Mb, 6.6 M N in 49 runs): exact search next to N-run edges vs `indexOf`, CRISPR k ≤ 4 vs brute force. Skipped unless the genome is fetched |
| `StrandedSearchProperties` (core) | 3 | jqwik | Both-strand hits vs brute force, palindromes, coordinates |
| `MatcherServiceTest` (api) | 23 | Mockito | Service dispatch, DNA utilities, history persistence |
| `ApiControllerIntegrationTest` (api) | 20 | MockMvc + SpringBootTest | All endpoints, validation, FASTA upload |

### Cross-Validation
Every algorithm must return the **exact same set of match positions** as a brute-force oracle. Property tests generate thousands of inputs per run, including adversarial periodic text (`ATATAT…`, `AAAA…`).

---

## 🏛️ Architecture

```
Browser (frontend/)
    │
    │  POST /api/match  →  MatchRequest DTO (@Valid)
    ▼
ApiController.java            ← HTTP layer, zero algo logic
    │
    ▼
MatcherService.java           ← Strategy Pattern dispatch
    │                           (Map<String, StringMatchingStrategy>)
    ▼
StringMatchingStrategy        ← 6 implementations (Spring @Component)
    │
    ├── NaiveStrategy
    ├── KmpStrategy
    ├── RabinKarpStrategy
    ├── BoyerMooreStrategy
    ├── ZAlgorithmStrategy
    └── AhoCorasickStrategy
    │
    ▼
MatchResult.java              ← { positions, comparisons, timeNs }
    │
    ├──→ SearchHistoryRepository  ← Save to H2 database
    │
    ▼
JSON Response → Frontend renders (Cards, charts, strand viewer)
```

---

## 📖 Algorithm Notes

**KMP Failure Function (LPS Array)**
The LPS (Longest Proper Prefix = Suffix) array lets KMP skip redundant comparisons. On mismatch at index `i`, jump to `lps[i-1]` instead of restarting from zero.

**Rabin-Karp Rolling Hash**
Polynomial hash with DNA alphabet (BASE=4):
`H = Σ (4^i × val(c)) mod 10⁹+7`
where A=1, T=2, C=3, G=4

**Aho-Corasick Automaton**
Builds a trie from all patterns, then constructs failure links (similar to KMP's LPS but on a trie). Searches text in a single pass, finding all pattern occurrences simultaneously. Time: O(n + m + z) where z = total matches.

---

## 📸 Screenshots

### 🔬 Matcher
![Matcher](screenshots/matcher.png)

### 📊 Benchmark
![Benchmark](screenshots/benchmark.png)

### 🎬 Visualization
![Visualization](screenshots/visualize.png)

### 🧬 DNA Utils
![DNA Utils](screenshots/dna-utils.png)

### ⚡ KMP / LPS
![KMP LPS](screenshots/kmp-lps.png)

### 🗺️ Flow
![Flow](screenshots/flow.png)

### 📚 Algorithms Reference
![Algorithms](screenshots/algorithms.png)

---

## 👨‍💻 Author

[**Dhruv Sharma** ](https://github.com/Dhruv-Sharma29)

[**Vansh Chowdhury** ](https://github.com/itsvnsh)

[**Arnav Chauhan** ](https://github.com/ArnavChauhan07)

---

## 📄 License

[MIT](LICENSE)

## Runtime configuration and benchmark scope

CORS defaults to same-origin use. To host the frontend on another origin, set `CORS_ALLOWED_ORIGINS` to exact comma-separated origins (for example `http://localhost:5500`). Wildcards are rejected. The H2 console is off by default; the explicit `dev` Spring profile enables it for local debugging.

Reported `timeNs` includes allocation, pattern preprocessing, and scanning for every strategy, including Aho-Corasick automaton construction. Values are single-run wall-clock measurements subject to JVM warm-up and noise, rather than a rigorous statistical microbenchmark.
