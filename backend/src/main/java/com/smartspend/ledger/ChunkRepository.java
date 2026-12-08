package com.smartspend.ledger;

import com.smartspend.ai.HashingSemanticEmbedder;
import com.smartspend.ledger.LedgerModels.Chunk;
import com.smartspend.ledger.LedgerModels.RetrievedChunk;
import java.sql.Array;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class ChunkRepository {

    private static final RowMapper<RetrievedChunk> RETRIEVED = (rs, row) -> new RetrievedChunk(
            rs.getObject("id", UUID.class),
            rs.getString("chunk_text"),
            rs.getString("category"),
            rs.getDate("period_start").toLocalDate(),
            rs.getDate("period_end").toLocalDate(),
            readUuids(rs.getArray("transaction_ids")),
            readStrings(rs.getArray("merchants")),
            rs.getDouble("score"));

    private final JdbcTemplate jdbc;

    public ChunkRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public int count() {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM transaction_chunks", Integer.class);
        return count == null ? 0 : count;
    }

    public void deleteAll() {
        jdbc.update("DELETE FROM transaction_chunks");
    }

    public void insertAll(List<Chunk> chunks) {
        jdbc.batchUpdate("""
                INSERT INTO transaction_chunks
                    (id, chunk_text, category, period_start, period_end, transaction_ids, merchants, embedding)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?::vector)
                """, chunks, 200, (PreparedStatement ps, Chunk chunk) -> bind(ps, chunk));
    }

    private static void bind(PreparedStatement ps, Chunk chunk) throws SQLException {
        Connection connection = ps.getConnection();
        UUID[] ids = chunk.transactionIds().toArray(UUID[]::new);
        String[] merchants = chunk.merchants().toArray(String[]::new);
        Array idArray = connection.createArrayOf("uuid", ids);
        Array merchantArray = connection.createArrayOf("text", merchants);
        ps.setObject(1, chunk.id());
        ps.setString(2, chunk.text());
        ps.setString(3, chunk.category());
        ps.setDate(4, Date.valueOf(chunk.periodStart()));
        ps.setDate(5, Date.valueOf(chunk.periodEnd()));
        ps.setArray(6, idArray);
        ps.setArray(7, merchantArray);
        ps.setString(8, vectorLiteral(chunk.embedding()));
    }

    public List<RetrievedChunk> nearest(float[] query, int limit) {
        if (query.length != HashingSemanticEmbedder.DIMENSIONS) {
            throw new IllegalArgumentException("Expected " + HashingSemanticEmbedder.DIMENSIONS + " dimensions");
        }
        return jdbc.query("""
                SELECT id, chunk_text, category, period_start, period_end, transaction_ids, merchants,
                       1 - (embedding <=> ?::vector) AS score
                FROM transaction_chunks
                ORDER BY embedding <=> ?::vector
                LIMIT ?
                """, RETRIEVED, vectorLiteral(query), vectorLiteral(query), limit);
    }

    /**
     * Postgres cover-density rank ({@code ts_rank_cd}) over the english tsvector.
     * {@code orLexemes} is a {@code lexeme | lexeme} string, not raw user text.
     */
    public List<RetrievedChunk> fullText(String orLexemes, int limit) {
        if (orLexemes == null || orLexemes.isBlank() || limit <= 0) {
            return List.of();
        }
        try {
            return jdbc.query("""
                    SELECT id, chunk_text, category, period_start, period_end, transaction_ids, merchants,
                           ts_rank_cd(search_vector, q) AS score
                    FROM transaction_chunks, to_tsquery('english', ?) q
                    WHERE search_vector @@ q
                    ORDER BY score DESC, id
                    LIMIT ?
                    """, RETRIEVED, orLexemes, limit);
        } catch (DataAccessException ex) {
            return List.of();
        }
    }

    public List<Chunk> findAll() {
        return jdbc.query("""
                SELECT id, chunk_text, category, period_start, period_end, transaction_ids, merchants, embedding::text AS embedding
                FROM transaction_chunks
                """, (rs, row) -> new Chunk(
                rs.getObject("id", UUID.class),
                rs.getString("chunk_text"),
                rs.getString("category"),
                rs.getDate("period_start").toLocalDate(),
                rs.getDate("period_end").toLocalDate(),
                readUuids(rs.getArray("transaction_ids")),
                readStrings(rs.getArray("merchants")),
                parseVector(rs.getString("embedding"))));
    }

    static String vectorLiteral(float[] vector) {
        StringBuilder builder = new StringBuilder(vector.length * 8);
        builder.append('[');
        for (int i = 0; i < vector.length; i++) {
            if (i > 0) {
                builder.append(',');
            }
            builder.append(vector[i]);
        }
        builder.append(']');
        return builder.toString();
    }

    private static float[] parseVector(String literal) {
        String body = literal.substring(1, literal.length() - 1);
        if (body.isBlank()) {
            return new float[0];
        }
        String[] parts = body.split(",");
        float[] vector = new float[parts.length];
        for (int i = 0; i < parts.length; i++) {
            vector[i] = Float.parseFloat(parts[i]);
        }
        return vector;
    }

    private static List<UUID> readUuids(Array array) throws SQLException {
        if (array == null) {
            return List.of();
        }
        Object raw = array.getArray();
        if (raw instanceof UUID[] uuids) {
            return List.of(uuids);
        }
        return Arrays.stream((Object[]) raw).map(value -> (UUID) value).toList();
    }

    private static List<String> readStrings(Array array) throws SQLException {
        if (array == null) {
            return List.of();
        }
        Object raw = array.getArray();
        if (raw instanceof String[] strings) {
            return List.of(strings);
        }
        List<String> values = new ArrayList<>();
        for (Object value : (Object[]) raw) {
            values.add(String.valueOf(value));
        }
        return values;
    }
}
