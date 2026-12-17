# GenomeScan — Documentation

GenomeScan builds an FM-index of a genome once and then answers exact, k-mismatch and
CRISPR off-target searches in microseconds. These docs explain how it is built, how the
results are checked and what was measured. The [README](../README.md) is the overview
and quick start.

## Reading order

| # | Doc | What it covers | Who it's for |
|---|---|---|---|
| 01 | [Architecture](01-architecture.md) | Components, project layout, design decisions, coordinates, configuration, the v2 request flow | Anyone asking "how does it work?" |
| 02 | [API](02-api.md) | v3 endpoints, the 200-or-job rule, limits; the v2 endpoints | Developers calling the API |
| 03 | [Correctness](03-correctness.md) | Every check, the test suites, the Cas-OFFinder comparison and how to repeat it | Anyone asking "why trust these results?" |
| 04 | [Benchmarks](04-benchmarks.md) | Every timing with its method, machine and caveats; the figures; how to regenerate them | Reviewers of the performance claims |
| 05 | [Learn mode](05-learn-mode.md) | The v2 teaching web app, the six online algorithms, screenshots | Students and teachers |
| 06 | [How the index works](06-algorithms.md) | Suffix array, BWT, backward search, the 0.69 bytes/base layout, mismatches and CRISPR, on a worked example | Anyone who wants the algorithms, not just the results |

First time: README → 01 → 03 → 04; 06 explains the algorithms. 02 and 05 are reference.

Outside `docs/`: [data/genomes.yaml](../data/genomes.yaml) (genome accessions and checksums),
[results/](../results/) (raw benchmark and comparison outputs),
[validation/](../validation/) (the Cas-OFFinder comparison script).

<!-- TODO: InvestEdge also has charter, roadmap, risks and implementation-notes docs. There is
no source text for them in this repo yet (the v3 upgrade plan is kept outside it). -->
