# 01 — Architecture

How GenomeScan's parts fit together and the decisions behind them. The diagram is in the
[README](../README.md#how-it-works); to run it, see the [quick start](../README.md#quick-start).

## Components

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
├── frontend/                 Plain HTML/JS, no build step; served by nginx or bundled into the API
│                             index.html + search.js (v3 search, igv.js), benchmarks.html and
│                             learn.html + script.js (Learn mode); v3.css for all three, learn.css
│                             for Learn mode's widgets; site.js (API status, shared)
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

## Coordinates

BED coordinates are 0-based with an exclusive end, as BED defines; TSV is 1-based.

## Configuration

- `GENOMESCAN_GENOMES_DIR`: directory with one subdirectory of `.fmi` files per genome.
- `GENOMESCAN_FASTA_DIR`: FASTA files with `.fai` indexes (made by `scripts/fetch-genomes.sh`),
  served at `/genomes/` for the search page's genome browser, which reads them in byte ranges.
  Under Docker, nginx serves them instead.
- `CORS_ALLOWED_ORIGINS`: exact comma-separated origins if the frontend is hosted
  elsewhere, for example `http://localhost:5500` (wildcards are rejected). Same-origin only by default.
- The H2 console is off by default; the `dev` Spring profile enables it for local debugging.
- Behind the bundled nginx, the rate limit uses the client address from `X-Forwarded-For`.
  nginx also sends `X-Forwarded-Port` (the port from the browser's `Host`); without it Tomcat
  assumes port 80, and same-origin requests from `localhost:3000` fail the CORS check (403).
  Docker binds the API port to localhost, so remote clients reach it only through nginx;
  processes on the host itself could still set that header.

## v2 request flow (Learn mode endpoints)

<!-- TODO: since v3 the six strategies live in core/ and AlgorithmConfig registers them as beans;
they are no longer Spring @Components. The diagram below predates that. -->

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

## Design patterns

<!-- TODO: the "Template Method" row is doubtful: Spring Data's derived queries are not the
Template Method pattern. Consider removing it. -->

| Pattern | Where | Purpose |
|---------|-------|---------|
| **Strategy** | `StringMatchingStrategy` interface | Pluggable algorithm dispatch without switch-case |
| **MVC** | Controller → Service → Algorithm | Separation of concerns |
| **Repository** | `SearchHistoryRepository` | Data access abstraction with Spring Data JPA |
| **DTO** | `MatchRequest`, `ApiResponse`, etc. | Type-safe request/response with validation |
| **Template Method** | JPA entity lifecycle | Auto-generated SQL from method names |
