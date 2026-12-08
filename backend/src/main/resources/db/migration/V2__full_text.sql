ALTER TABLE transaction_chunks
    ADD COLUMN search_vector tsvector
        GENERATED ALWAYS AS (to_tsvector('english', coalesce(chunk_text, ''))) STORED;

CREATE INDEX idx_chunk_search ON transaction_chunks USING gin (search_vector);
