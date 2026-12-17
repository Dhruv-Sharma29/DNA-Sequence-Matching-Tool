# Validation against Cas-OFFinder

GenomeScan's CRISPR mode is checked two ways:

1. **Brute force** (`EcoliCrisprValidationTest`, runs with the test suite once the genome is fetched).
2. **Cas-OFFinder**, an established off-target search tool, on the same genome and guides (below).

## Result (17 Dec 2026)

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

## Reproducing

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

## Not covered

- DNA/RNA bulges (Cas-OFFinder 3 can search them; GenomeScan cannot yet).
- Cas-OFFinder on a genome with N runs. GenomeScan's own N handling is checked on human
  chr21 (6.6 M N in 49 runs) against brute force by `Chr21ValidationTest`, not against
  Cas-OFFinder.
- One genome and one PAM. Other PAMs (e.g. `NRG`) and larger genomes are not yet compared.
