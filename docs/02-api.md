# 02 — API

How to start the API is in the [README](../README.md#rest-api). Once it runs, interactive
docs are at `http://localhost:8080/swagger-ui.html`.

## v3: indexed genomes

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

Example:

```bash
curl -s localhost:8080/api/crispr -H 'Content-Type: application/json' \
  -d '{"genome":"chr21","guides":[{"id":"g1","spacer":"GGCCCCACAGAGCTGGGGTC"}],"maxMismatches":2}'
```

## Limits

Limits: 100 patterns (8–64 bases, k ≤ length / 5) or 100 guides per request, 100,000 rows
per job, 12 MB request bodies, 60 searches per minute per client. Jobs live in memory (the
latest 200) and are lost on restart.

## v2 endpoints (Learn mode)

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

The v2 endpoints (`/api/match`, `/api/benchmark`, `/api/dna/utils`, `/api/upload/fasta`,
`/api/history`) remain available. Their `comparisons` count means character comparisons in
the search phase (Rabin-Karp counts only checks after a hash match; Aho-Corasick counts one
automaton step per text base) and `timeNs` is a single wall-clock run.

Reported `timeNs` includes allocation, pattern preprocessing, and scanning for every strategy, including Aho-Corasick automaton construction. Values are single-run wall-clock measurements subject to JVM warm-up and noise, rather than a rigorous statistical microbenchmark.
