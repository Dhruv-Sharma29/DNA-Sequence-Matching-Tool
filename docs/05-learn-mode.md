# 05 — Learn mode: the v2 web app

The browser app from v2 is still served, now at `/learn.html` (`http://localhost:8080/learn.html`,
or `:3000` with Docker). It is a teaching tool for the online algorithms on short sequences;
searching whole genomes is the job of the v3 search page at `/`.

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
| ![Matcher](../screenshots/matcher.png) | ![Visualization](../screenshots/visualize.png) |
| ![KMP LPS](../screenshots/kmp-lps.png) | ![DNA Utils](../screenshots/dna-utils.png) |

<!-- TODO: screenshots/benchmark.png says "ALL 5 ALGORITHMS"; there are six. Retake it. -->

| | |
|---|---|
| ![Benchmark](../screenshots/benchmark.png) | ![Flow](../screenshots/flow.png) |
| ![Algorithms](../screenshots/algorithms.png) | |

The v2 endpoints this app calls are listed in [02 API](02-api.md#v2-endpoints-learn-mode).

## Online algorithms

<!-- TODO: the "Best for" column is restored from v2 as written. This Rabin-Karp searches one
pattern at a time, and "cache-friendly" for Z was never measured. -->

| Algorithm | Worst case | Best case | Space | Best for (v2) |
|---|---|---|---|---|
| Naive | O(n·m) | O(n) | O(1) | Small text, simple use |
| KMP | O(n+m) | O(n+m) | O(m) | Repetitive patterns, streaming |
| Boyer-Moore (bad-character rule only) | O(n·m) | O(n/m) | O(σ+m) | Long patterns, large text |
| Rabin-Karp | O(n·m) | O(n+m) | O(1) | Multi-pattern search |
| Z-Algorithm | O(n+m) | O(n+m) | O(n+m) | Clean code, cache-friendly |
| Aho-Corasick (several patterns at once) | O(n+m+z) | O(n+m+z) | O(m·σ) | Simultaneous multi-pattern search |

> ★ **Aho-Corasick** is a trie-based automaton with failure links (generalized KMP). It searches for multiple patterns in a single pass — used in gene motif discovery and intrusion detection systems.

How they behave on text built to defeat them (comparisons per base and time):
[04 Benchmarks](04-benchmarks.md#online-algorithms-on-adversarial-text-resultsplotsonline-adversarialpng-1-mb).

## Algorithm notes

**KMP Failure Function (LPS Array)**
The LPS (Longest Proper Prefix = Suffix) array lets KMP skip redundant comparisons. On mismatch at index `i`, jump to `lps[i-1]` instead of restarting from zero.

**Rabin-Karp Rolling Hash**
Polynomial hash with DNA alphabet (BASE=4):
`H = Σ (4^i × val(c)) mod 10⁹+7`
where A=1, T=2, C=3, G=4

**Aho-Corasick Automaton**
Builds a trie from all patterns, then constructs failure links (similar to KMP's LPS but on a trie). Searches text in a single pass, finding all pattern occurrences simultaneously. Time: O(n + m + z) where z = total matches.
