# 03 — Correctness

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

## Test suites

```bash
./gradlew test       # the suites below; E. coli and chr21 checks need scripts/fetch-genomes.sh
```

| Test Suite | Count | Framework | Coverage |
|-----------|-------|-----------|----------|
| `AlgorithmsTest` (core) | 62 | JUnit 5 Parameterized | All 6 algorithms, edge cases, cross-validation |
| `OnlineAlgorithmProperties` (core) | 5 × 1,000 cases | jqwik | Every algorithm vs a `String.indexOf` oracle on random, N-containing, low-entropy and periodic text; packed text = String text; multi-pattern Aho-Corasick |
| `PackedSequenceProperties` (core) | 6 | jqwik | 2-bit round trip, N mask, reverse complement, sub-sequences |
| `FastaReaderTest` (core) | 6 | jqwik | Round trip over line widths, CRLF, gzip; comments, limits, malformed input |
| `SuffixArrayProperties` (core) | 7 | jqwik | SA-IS and prefix doubling vs sorting every suffix directly and vs each other, incl. long repeats and no-sentinel input |
| `MismatchSearchProperties` (core) | 6 | jqwik | k-mismatch search vs scoring every window, both strands: plain patterns, periodic text, spacer + IUPAC PAM, k = 0 equals exact search |
| `CrisprSearchTest` / `EcoliCrisprValidationTest` (core) | 3 + 1 | JUnit 5 | Strand, coordinates, lower-case mismatches, BED/TSV; all 30 E. coli guides (NGG, ≤4 mismatches) identical to an independent brute-force scan |
| Cas-OFFinder 2.4.1 comparison | 30 guides | `validation/` | E. coli, NGG, ≤4 mismatches: 49/49 sites identical, 0 only in one tool ([below](#cas-offinder-comparison)) |
| `SearchApiTest` / `RequestLimitFilterTest` (api) | 5 + 2 | MockMvc | v3 search and CRISPR on a planted test genome: 200 vs 202 job, polling, paging, TSV/BED, SSE, validation errors; rate and body limits |
| `GenomeScanTest` (cli) | 2 | JUnit 5 | FASTA → index directory → search / crispr output, error messages |
| `FmIndexFileTest` (core) | 3 | jqwik | Save → memory-map → query equals the in-memory index; bad magic, version, truncation rejected |
| `FmIndexProperties` (core) | 7 | jqwik | Count and locate vs an `indexOf` oracle, across Occ/SA-sample boundaries; no hits across N runs; both strands vs online search |
| `EcoliValidationTest` (core) | 1 | JUnit 5 | FM-index vs Naive on the real E. coli K-12 genome (NC_000913.3), 204 patterns, both strands. Skipped unless `scripts/fetch-genomes.sh` has run |
| `Chr21ValidationTest` (core) | 1 | JUnit 5 | Human chr21 (46.7 Mb, 6.6 M N in 49 runs): exact search next to N-run edges vs `indexOf`, CRISPR k ≤ 4 vs brute force. Skipped unless the genome is fetched |
| `StrandedSearchProperties` (core) | 3 | jqwik | Both-strand hits vs brute force, palindromes, coordinates |
| `MatcherServiceTest` (api) | 23 | Mockito | Service dispatch, DNA utilities, history persistence |
| `ApiControllerIntegrationTest` (api) | 20 | MockMvc + SpringBootTest | All endpoints, validation, FASTA upload |

**Cross-validation.**
Every algorithm must return the **exact same set of match positions** as a brute-force oracle. Property tests generate thousands of inputs per run, including adversarial periodic text (`ATATAT…`, `AAAA…`).

## Cas-OFFinder comparison

GenomeScan's CRISPR mode is checked two ways:

1. **Brute force** (`EcoliCrisprValidationTest`, runs with the test suite once the genome is fetched).
2. **Cas-OFFinder**, an established off-target search tool, on the same genome and guides (below).

### Result (17 Dec 2026)

E. coli K-12 MG1655 (NC_000913.3), the 30 guides in `data/guides/ecoli-validation.tsv`,
PAM `NGG`, up to 4 spacer mismatches, both strands:

| | Sites |
|---|---|
| GenomeScan | 49 |
| Cas-OFFinder 2.4.1 | 49 |
| In both (same start, strand, mismatches, target sequence and mismatch marking) | **49** |
| Only in one tool | **0** |

Cas-OFFinder also printed 360 rows that are not real sites: for every guide, on both
strands, each of the last 6 start positions of the chromosome (4,641,646–4,641,651),
with 0 mismatches and a truncated, space-padded sequence. A 23-nt site cannot start
there (the genome is 4,641,652 bp), so these windows run off the end of the sequence.
The comparison script lists them separately. Whether this happens in other builds or
on other OpenCL devices was not tested.

Raw outputs and the report are in `results/casoffinder-ecoli/`.

### Reproducing

The Cas-OFFinder binary is not committed. This run used the bioconda build for Apple
Silicon, checked before use:

| | |
|---|---|
| Package | `https://conda.anaconda.org/bioconda/osx-arm64/cas-offinder-2.4.1-h39b84e0_0.tar.bz2` (52,160 bytes) |
| sha256 | `c1f22216b9b715cf1e181f7f471a7ecb5fd3c40e23cae9b228fcd1a4f0a386a8` (matches the channel's published value) |
| Built from | `github.com/snugel/cas-offinder` tag 2.4.1 (sha256-pinned in the bioconda recipe) |
| Links | Apple OpenCL.framework, `libomp`, `libc++`, `libSystem`; no network calls |
| Device | Apple M4 GPU via OpenCL (`G`); Apple Silicon exposes no OpenCL CPU device |

Steps (macOS, Apple Silicon; needs Homebrew's `libomp`):

```bash
scripts/fetch-genomes.sh
mkdir -p /tmp/casoff/genome && ln -s "$PWD/data/genomes/NC_000913.3.fasta" /tmp/casoff/genome/
# unpack the bioconda package into /tmp/casoff/x and check its sha256 first, then:
mkdir -p /tmp/casoff/x/lib && ln -s /opt/homebrew/opt/libomp/lib/libomp.dylib /tmp/casoff/x/lib/
python3 validation/compare_casoffinder.py make-input data/guides/ecoli-validation.tsv /tmp/casoff/genome 4 NGG > /tmp/casoff/input.txt
/tmp/casoff/x/bin/cas-offinder /tmp/casoff/input.txt G /tmp/casoff/casoffinder.txt

./gradlew :cli:installDist
cli/build/install/genomescan/bin/genomescan index data/genomes/NC_000913.3.fasta /tmp/casoff/idx
cli/build/install/genomescan/bin/genomescan crispr /tmp/casoff/idx --guides data/guides/ecoli-validation.tsv -k 4 -o /tmp/casoff/genomescan.tsv

python3 validation/compare_casoffinder.py compare data/guides/ecoli-validation.tsv /tmp/casoff/genomescan.tsv /tmp/casoff/casoffinder.txt
```

### Not covered

- DNA/RNA bulges (Cas-OFFinder 3 can search them; GenomeScan cannot yet).
- Cas-OFFinder on a genome with N runs. GenomeScan's own N handling is checked on human
  chr21 (6.6 M N in 49 runs) against brute force by `Chr21ValidationTest`, not against
  Cas-OFFinder.
- One genome and one PAM. Other PAMs (e.g. `NRG`) and larger genomes are not yet compared.
