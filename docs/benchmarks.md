# Benchmarks

These numbers were measured on 20 November 2026. They are the run that is checked in. They are not fitted to a target.

Machine: 4 vCPU, Docker 29.1.3, Postgres 16 with pgvector, Redis 7. The ledger was the seeded 2025 household: 578 transactions and 484 chunks. The embedder was the offline 384-d hashing model.

## Retrieval

Command, from `backend/`:

```bash
mvn -B -Dgroups=benchmark -DexcludedGroups= -Dsurefire.failIfNoTests=false verify
```

`RetrievalBenchmarkIT` loads the seeded year and scores the same 100 natural-language queries as the first checked-in run. The query strings, including the 10 hard paraphrases, were not edited. Relevance is still metadata only:

- Category and paraphrase queries: the chunk's dominant category matches and its date range overlaps the month.
- Merchant queries: the chunk's merchant list contains that merchant.

The three stages below ran against one HNSW index, in order, after five untimed warmup calls per stage. Each stage returns 5 chunks. Hybrid and rerank first pull 20 vector neighbors and 20 full-text hits. Fusion uses reciprocal rank fusion with k = 60. The reranker is the vendored quantized ONNX export of `cross-encoder/ms-marco-TinyBERT-L-2-v2` (max length 128). None of those depths, the fusion constant, or the model were selected by sweeping this eval set. The full-text query ORs tokens from the question with a canonical category name only when the taxonomy that already existed recognizes a phrase.

Latency is in-process time for one retrieval call, not the HTTP summary benchmark further down. p95 is the 95th of the 100 scored calls.

| Stage | Hit@1 | Hit@5 | Recall@5 | MRR | Hard Hit@1 | Hard Hit@5 | Hard Recall@5 | Hard MRR | p95 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Vector only (pgvector HNSW) | 0.920 | 0.930 | 0.709 | 0.923 | 0.200 | 0.300 | 0.250 | 0.225 | 3.0 ms |
| + full-text and RRF | 0.910 | 0.930 | 0.638 | 0.920 | 0.400 | 0.500 | 0.283 | 0.450 | 4.9 ms |
| + TinyBERT reranker | 0.930 | 0.950 | 0.701 | 0.938 | 0.600 | 0.700 | 0.483 | 0.633 | 14.4 ms |

Fusion adds about 1.8 ms at p95 and lifts the hard slice from Hit@5 0.300 to 0.500. It also lowers overall Recall@5 from 0.709 to 0.638: some queries already had several relevant chunks in the vector top 5, and fusion moved a few of those out. The reranker adds about 9.6 ms at p95 over fusion, puts overall Hit@5 at 0.950, and puts the hard slice at 0.700. Recall@5 recovers to 0.701, still a hair under the vector-only recall.

An earlier vector-only run on a previous index build, same 100 queries, scored Hit@1 0.900, Hit@5 0.910, Recall@5 0.685, MRR 0.903, and hard Hit@5 0.300. HNSW is an approximate index, so a rebuild can move a couple of borderline queries. The table above is the controlled comparison. That earlier run's per-slice breakdown was:

| | Hit@1 | Hit@5 | Recall@5 | MRR | Queries |
| --- | ---: | ---: | ---: | ---: | ---: |
| All queries | 0.900 | 0.910 | 0.685 | 0.903 | 100 |
| Category + month | 1.000 | 1.000 | 0.808 | 1.000 | 42 |
| Synonym phrasing | 1.000 | 1.000 | 0.839 | 1.000 | 18 |
| Merchant | 0.900 | 0.900 | 0.348 | 0.900 | 20 |
| Hard paraphrases | 0.200 | 0.300 | 0.250 | 0.233 | 10 |
| Income | 1.000 | 1.000 | 1.000 | 1.000 | 10 |

Hit@5 is the share of queries whose top 5 chunks include at least one relevant chunk. Recall@5 stays lower on merchant queries because a merchant that posts all year has more than five relevant chunks. The hard phrases (`brunch and dinner out`, `produce and pantry restock`, `apps I pay for every month`, and the rest of that list) were not edited, and no new taxonomy entries were added to chase them.

Raw stage numbers and the reranked per-query rows: `benchmarks/retrieval/results.json`. The query list: `benchmarks/retrieval/golden-set.json`.

## Summary endpoint

Command, against the compose stack on port 8090, after startup had already written the summary through to Redis:

```bash
k6 run -e BYPASS=true benchmarks/load/summary.js
k6 run -e BYPASS=false benchmarks/load/summary.js
```

`benchmarks/load/summary.js` uses 4 VUs for 5 seconds of warmup, then 20 VUs for 20 seconds. The table is `http_req_duration` for the measure scenario only. `bypassCache=true` skips Redis on both read and write. Failure rate was 0 on both runs.

| | Median | Average | p95 | Requests in the run |
| --- | ---: | ---: | ---: | ---: |
| Postgres, cache bypassed | 14.8 ms | 15.0 ms | 25.9 ms | 27,758 |
| Redis write-through cache | 1.7 ms | 1.9 ms | 3.5 ms | 217,200 |

The cache TTL is 5 minutes. On this dataset the uncached query is already a small aggregation, so the absolute times are a few tens of milliseconds, not hundreds. The cache removes that aggregation from the hot path and cuts p95 from 25.9 ms to 3.5 ms. Summaries of the two k6 runs are in `benchmarks/load/uncached.json` and `benchmarks/load/cached.json`.
