# 06 — How the index works

How GenomeScan finds a pattern in a genome without reading the genome: the suffix array,
the Burrows-Wheeler transform (BWT), backward search, and how mismatches and CRISPR PAMs
fit on top. Every table below was computed from the example, not written by hand; the
code is in `core/src/main/java/com/example/dna/core/index/`.

## The problem with scanning

Boyer-Moore and KMP read the whole genome for every query: about 10 ms for one 20-base
pattern on E. coli (4.6 Mb), 123 ms on 46 Mb ([04 Benchmarks](04-benchmarks.md)). Checking
guides means asking many questions of the same genome, so GenomeScan does the reading once,
builds an index, and answers each question from the index instead: 0.61 µs for the same query.

```mermaid
flowchart LR
    FA["FASTA"] --> PS["PackedSequence<br/>2 bits per base, N runs kept"]
    PS -->|"SA-IS, linear time"| SA["suffix array"]
    SA --> FMI["FM-index<br/>BWT, Occ, sampled SA"]
    FMI -->|"save, then memory-map"| FILE[("index file (.fmi)")]
    Q["pattern"] -->|"backward search"| FMI
    FMI -->|"row range, then locate"| HITS["positions"]
```

## Running example

Genome `CAACAAG`, pattern `AAC`. A `$` marks the end of the text and sorts before every base.

## 1. Suffix array

List every suffix of `CAACAAG$` and sort them. The suffix array (SA) is the list of their
start positions in sorted order:

| Row | SA | Suffix | BWT (character before the suffix) |
|---|---|---|---|
| 0 | 7 | `$` | G |
| 1 | 1 | `AACAAG$` | C |
| 2 | 4 | `AAG$` | C |
| 3 | 2 | `ACAAG$` | A |
| 4 | 5 | `AG$` | A |
| 5 | 0 | `CAACAAG$` | $ |
| 6 | 3 | `CAAG$` | A |
| 7 | 6 | `G$` | A |

Every occurrence of a pattern is the start of some suffix, and suffixes that start with
the same pattern sit next to each other. So the occurrences of any pattern form one range
of rows: `AA` is rows 1–2, `C` is rows 5–6.

GenomeScan sorts the suffixes with **SA-IS** (Nong, Zhang and Chan, 2009), which takes linear
time: it classifies suffixes into two types, sorts a small subset of them, and induces the
order of the rest. A simpler prefix-doubling builder (O(n log n)) is kept as an independent
check, and the tests compare both with sorting every suffix directly.

## 2. Burrows-Wheeler transform

The last column, the character just before each suffix, is the BWT: `GCCAA$AA`. It holds the
same information as the text, and it is all the search needs, plus two small tables:

- **C[c]**: how many characters in the text sort before `c`. Here `$`=0, `A`=1, `C`=5, `G`=7.
  C[c] is the first row whose suffix starts with `c`.
- **Occ(c, r)**: how many times `c` appears in the BWT before row r.

## 3. Backward search

Find the rows of the pattern by reading it right to left, narrowing a range of rows
[lo, hi) one character at a time:

    lo = C[c] + Occ(c, lo)
    hi = C[c] + Occ(c, hi)

| Step | Range | Suffixes in the range |
|---|---|---|
| start | [0, 8) | all of them |
| prepend `C` | [5, 7) | `CAACAAG$`, `CAAG$` |
| prepend `A` | [3, 4) | `ACAAG$` |
| prepend `A` | [1, 2) | `AACAAG$` |

One row is left, so `AAC` occurs once; SA[1] = 1 gives its position. Each step costs two Occ
lookups, so counting the hits takes time proportional to the pattern, not the genome: that
is why the query time barely moves from 10 kb to 46 Mb.

## 4. Making it small: 0.69 bytes per base

A plain suffix array costs 4 bytes per base, more than the genome itself at 2 bits per base.
GenomeScan stores less and recomputes the rest:

| Part | What it stores | Bytes per base |
|---|---|---|
| BWT | 2 bits per row (A, C, G, T); the one `$` row and any N rows are listed separately | 0.25 |
| Occ checkpoints | counts of A, C, G, T every 128 rows; Occ in between is counted from the BWT words | 0.125 |
| Sampled SA | SA values only for text positions divisible by 32 | 0.125 |
| Sample bit vector | one bit per row: is this row sampled? | 0.125 |
| Its rank counts | samples before each 64-row word, to find a sample's index | 0.0625 |
| **Total** | | **0.6875** |

That total is what `results/stats.json` measures at every genome size. The index is written to
a file that the server memory-maps, so it is never copied into the Java heap.

**Locating a hit without the full SA.** If row r is not sampled, step to the row of the suffix
one position earlier in the text, the LF mapping `LF(r) = C[BWT[r]] + Occ(BWT[r], r)`, until a
sampled row appears, then add the number of steps. With samples every 4 positions in the example
(positions 0 and 4), row 1 is not sampled; its BWT character is `C`, so LF(1) = 5 + 0 = row 5,
whose SA value 0 is sampled. One step back, so the hit is at 0 + 1 = 1. With samples every 32,
each hit needs at most 31 steps.

[04 Benchmarks](04-benchmarks.md#memory-vs-speed-resultsplotssampling-tradeoffpng-e-coli) measures
the trade-off: sparser checkpoints and samples save memory and slow each lookup.

## 5. N, the unknown base

Genomes contain runs of `N` (human chr21 has 6.6 million in 49 runs). Replacing them with a
base would create matches that are not in the genome, so GenomeScan keeps N as a symbol of its own:
a pattern of A, C, G and T can never match across one, so the counts are exact with no
filtering afterwards. N rows are stored as sorted intervals beside the 2-bit BWT; they stay
few because suffixes inside an N run sort next to each other.

## 6. Mismatches

To allow up to k mismatches, the search branches: at each position it tries the pattern's base
for free and each other base for one mismatch, depth-first, right to left. Two rules keep the
tree small:

- **Empty range.** A branch stops as soon as its row range is empty: no suffix continues that way.
- **Lower bound.** Before searching, the pattern is cut from the left into pieces that occur
  nowhere in the genome; each piece needs at least one mismatch. A branch stops when the
  mismatches left cannot cover the pieces still ahead. This is the D array from BWA
  (Li and Durbin, 2009).

Even so, each extra mismatch costs about 5 to 10 times more, because every affordable position
branches three ways: 6.5 µs at k = 0 and 8.4 ms at k = 4 for one guide on E. coli.

## 7. CRISPR off-targets

SpCas9 cuts where a 20-base spacer matches the DNA and is followed directly by the PAM, `NGG`.
GenomeScan searches spacer + PAM as one pattern of 23 positions. Spacer positions allow
mismatches; PAM positions are IUPAC codes that must match (`N` = any base, `G` = only G) and
never spend one. The reverse strand is searched with the reverse complement of the whole
pattern, so the PAM sits on the left there (`CCN`). Hits are reported in forward-strand,
0-based coordinates, with the site written in the guide's orientation and mismatches in lower
case.

What it does not do: DNA or RNA bulges (insertions and deletions), and off-target scores such
as CFD. It only counts mismatches.

## How we know it is right

Every path above is compared with brute force on random, repetitive and N-rich inputs, on
E. coli and on human chr21, and the CRISPR results match Cas-OFFinder 2.4.1 site for site:
[03 Correctness](03-correctness.md).
