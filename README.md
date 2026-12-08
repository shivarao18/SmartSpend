# SmartSpend

SmartSpend is a personal-finance agent built as a portfolio project by Shiva Thummanapalli. It loads a fictional household ledger, chunks the transactions, and answers questions such as "how much did I spend on dining in March vs April?" Numeric answers come from SQL. The excerpts next to them come from a hybrid retriever: pgvector and Postgres full-text search, fused with reciprocal rank fusion, then reranked by a small cross-encoder.

The ledger is synthetic. The generator is seeded, and the sample CSV uses well-known test card numbers. Do not load real account data into it. There is no authentication.

![SmartSpend ledger and a dining comparison](docs/screenshot.png)

## Architecture

```mermaid
flowchart LR
  UI[React dashboard] --> API[Spring Boot API]
  API --> PII[AOP PII redaction]
  PII --> Agent[Finance agent]
  Agent --> Tools[SQL aggregate tools]
  Agent --> Hybrid[Hybrid retriever]
  Hybrid --> Vec[pgvector HNSW]
  Hybrid --> Fts[Postgres full-text search]
  Vec --> RRF[Reciprocal rank fusion]
  Fts --> RRF
  RRF --> Rerank[TinyBERT cross-encoder]
  Tools --> PG[(PostgreSQL)]
  Vec --> PG
  Fts --> PG
  API --> Cache[Redis summary cache]
  Cache --> Redis[(Redis)]
  Ingest[CSV and synthetic ingest] --> Chunker[Semantic chunker]
  Chunker --> Embed[Embedding model]
  Embed --> PG
  Ingest --> Cache
```

A question is redacted, then the agent either calls Spring AI tool-calling (when an OpenAI-compatible key is set) or the offline router. Both paths use the same tool methods: compare two periods, aggregate one period, rank merchants, list the largest transactions, and search chunks. The dashboard summary is computed in Postgres and stored in Redis with a 5-minute TTL. Imports write that cache through instead of only deleting it.

## Quickstart

```bash
docker compose up --build
```

Open http://localhost:4731. The backend listens on port 8090 and seeds the 2025 ledger on an empty database.

Postgres is published on `localhost:5433` and Redis on `localhost:6379` (`smartspend` / `smartspend`). Compose sends the app through those published ports so the stack still starts when the Docker bridge drops container-to-container traffic.

### Run the pieces yourself

```bash
docker compose up -d postgres redis
cd backend && mvn spring-boot:run
cd frontend && npm install && npm run dev
```

The Vite dev server is http://localhost:4731 and proxies `/api` to port 8090.

### OpenAI-compatible models

The default mode embeds locally and answers with the SQL tools, so tests and the demo need no key. To use an OpenAI-compatible chat and embedding API:

```bash
export SMARTSPEND_AI_MODE=openai
export OPENAI_API_KEY=sk-...
export OPENAI_BASE_URL=https://api.openai.com   # or another compatible host
export OPENAI_CHAT_MODEL=gpt-4o-mini
export OPENAI_EMBEDDING_MODEL=text-embedding-3-small
export OPENAI_EMBEDDING_DIMENSIONS=384
```

The vector column is 384 dimensions. `text-embedding-3-*` can return that width. Switching embedders requires a re-import, because old vectors would no longer match.

## What the ledger can answer

The offline agent parses the category, merchant, month, quarter, and whether the question is a comparison. It then runs the matching SQL tool and writes the sentence from those totals.

- "How much did I spend on dining in March vs April?"
- "What were my largest grocery trips?"
- "Show subscriptions I could cancel"
- "How much did I earn in 2025?"
- "Compare transport spending in Q1 and Q2"

Citations are the underlying transactions, not invented rows. A CSV upload uses the columns `date`, `merchant`, `category`, `amount`, `description`, and optional `account_number`. Amounts are signed. A full account number is reduced to the last four digits and is not stored.

## Design decisions

**Semantic chunks.** Transactions are walked in time order. A new chunk starts when the month changes, the category changes, the cosine similarity of consecutive transaction embeddings drops below 0.62, or the chunk reaches 12 transactions. Each chunk is embedded and stored in pgvector with its category, period, merchants, and transaction ids. The vector index is HNSW with cosine distance on L2-normalized 384-d vectors.

**Hybrid retrieval.** A question is embedded and also turned into an English `tsquery`. Postgres ranks the full-text side with `ts_rank_cd` (its cover-density ranker) over a GIN index. The two lists, 20 deep, are fused with reciprocal rank fusion at k = 60. A quantized ONNX export of `cross-encoder/ms-marco-TinyBERT-L-2-v2` then reranks those candidates. The model and its WordPiece tokenizer are vendored under `backend/src/main/resources/reranker`, so CI does not download them. If the ONNX runtime fails to load, the app falls back to a small lexical cross-encoder with fixed weights. When the existing taxonomy recognizes a phrase such as "restaurants", the full-text query also ORs the canonical category. No synonyms were added for the eval set, and k and the candidate depth were not swept on it.

**Offline embeddings.** The default embedder is feature hashing plus a small finance taxonomy: category names and month names occupy reserved dimensions, and synonyms such as "restaurants" or "commute" map onto the same category feature. It is deterministic, which is what makes the retrieval eval repeatable without a network. It is not a transformer. The OpenAI path is a real Spring AI `EmbeddingModel` and `ChatClient` with the same tools registered as `FunctionToolCallback`s.

**PII stays out of the model.** `PiiRedactionAspect` advises `LlmGateway.embed`, `embedAll`, and `complete`. The redactor walks email, SSN, card, phone, routing, and account rules as a stream of regexes. Cards are confirmed with the Luhn check unless the text labels them as a card. Bare 9-digit routing numbers are confirmed with the ABA checksum. Ingest uses the same redactor before anything is written.

**Summaries.** `SummaryService` caches `smartspend:summary:v1:{from}:{to}` for 5 minutes. After an import it recomputes the full-range key and each touched month and writes them immediately. `GET /api/summary?bypassCache=true` skips Redis so the load test can compare the two paths. The response header `X-Cache` is `HIT`, `MISS`, or `BYPASS`.

## Tests

```bash
cd backend && mvn verify
cd frontend && npm run build
```

`mvn verify` runs the unit tests and the Testcontainers tests (pgvector and Redis). The unit suite includes 68 parameterized redaction cases, plus idempotency, batch, checksum, and the AOP test that a card number is gone before a fake model method sees the string. The integration tests check that March-versus-April dining totals match SQL, that a card number in a CSV never lands in the table, and that the summary key is present after import with a TTL of about 300 seconds.

Docker 29 rejects the old engine API that Testcontainers 1.21 negotiates by default. `src/test/resources/docker-java.properties` sets `api.version=1.44`, and the test base class sets the same system property. CI exports `API_VERSION=1.44` as well.

The retrieval benchmark is tagged `benchmark` and is not part of `mvn verify`. Run it with the command in [docs/benchmarks.md](docs/benchmarks.md).

## Measured results

On the unchanged 100-query set, one index build, the vector-only baseline scored **Hit@5 0.930** and **MRR 0.923**. Adding full-text search and reciprocal rank fusion left Hit@5 at 0.930 and raised the 10 hard paraphrases from Hit@5 0.300 to **0.500**. The TinyBERT reranker then reached **Hit@5 0.950** and **MRR 0.938** overall, and **Hit@5 0.700** on the hard paraphrases. Recall@5 dipped at the fusion stage (0.709 to 0.638) and came back to 0.701 after reranking. In-process p95 query latency went from 3.0 ms vector-only, to 4.9 ms with fusion, to 14.4 ms with the reranker. The table is in [docs/benchmarks.md](docs/benchmarks.md).

The summary endpoint, 20 virtual users for 20 seconds, measured **p95 of 25.9 ms with the cache bypassed and 3.5 ms with Redis**. Median went from 14.8 ms to 1.7 ms. Both runs had no failures. That is the effect of the 5-minute write-through cache on this 578-row ledger. It is a large relative drop and a small absolute one. The run does not show a 500 ms uncached latency, because the aggregation is not that expensive here.

## Layout

```
backend/     Spring Boot 3.5, Java 21, Spring AI 1.0
frontend/    React, TypeScript, Vite
benchmarks/  retrieval golden set and k6 summary script
docs/        this benchmark write-up and the UI screenshot
```

## Author

Shiva Thummanapalli  
[shiva.thummanapalli@gmail.com](mailto:shiva.thummanapalli@gmail.com) · [LinkedIn](https://www.linkedin.com/in/shivathummanapalli) · [Portfolio](https://shivarao18.github.io)

## License

MIT.
