CREATE EXTENSION IF NOT EXISTS vector;

CREATE TABLE transactions (
    id UUID PRIMARY KEY,
    posted_at DATE NOT NULL,
    merchant TEXT NOT NULL,
    category TEXT NOT NULL,
    amount NUMERIC(14, 2) NOT NULL,
    description TEXT NOT NULL,
    account_name TEXT NOT NULL,
    account_last4 TEXT,
    import_batch UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_txn_posted ON transactions (posted_at);
CREATE INDEX idx_txn_category_posted ON transactions (category, posted_at);
CREATE INDEX idx_txn_merchant ON transactions (merchant);

CREATE TABLE transaction_chunks (
    id UUID PRIMARY KEY,
    chunk_text TEXT NOT NULL,
    category TEXT,
    period_start DATE NOT NULL,
    period_end DATE NOT NULL,
    transaction_ids UUID[] NOT NULL,
    merchants TEXT[] NOT NULL,
    embedding vector(384) NOT NULL
);

CREATE INDEX idx_chunk_embedding ON transaction_chunks USING hnsw (embedding vector_cosine_ops);
CREATE INDEX idx_chunk_category_period ON transaction_chunks (category, period_start, period_end);

CREATE TABLE chat_messages (
    id UUID PRIMARY KEY,
    conversation_id UUID NOT NULL,
    role TEXT NOT NULL,
    content TEXT NOT NULL,
    payload JSONB NOT NULL DEFAULT '{}'::jsonb,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_chat_conv ON chat_messages (conversation_id, created_at);
