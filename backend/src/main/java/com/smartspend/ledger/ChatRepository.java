package com.smartspend.ledger;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class ChatRepository {

    public record StoredMessage(UUID id, UUID conversationId, String role, String content, JsonNode payload) {
    }

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    public ChatRepository(JdbcTemplate jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    public void insert(UUID id, UUID conversationId, String role, String content, Object payload) {
        try {
            jdbc.update("""
                    INSERT INTO chat_messages (id, conversation_id, role, content, payload)
                    VALUES (?, ?, ?, ?, ?::jsonb)
                    """, id, conversationId, role, content, objectMapper.writeValueAsString(payload));
        } catch (Exception ex) {
            throw new IllegalStateException("Could not store chat message", ex);
        }
    }

    public void deleteAll() {
        jdbc.update("DELETE FROM chat_messages");
    }

    public List<StoredMessage> find(UUID conversationId) {
        return jdbc.query("""
                SELECT id, conversation_id, role, content, payload::text AS payload
                FROM chat_messages
                WHERE conversation_id = ?
                ORDER BY created_at, id
                """, (rs, row) -> {
            try {
                return new StoredMessage(
                        rs.getObject("id", UUID.class),
                        rs.getObject("conversation_id", UUID.class),
                        rs.getString("role"),
                        rs.getString("content"),
                        objectMapper.readTree(rs.getString("payload")));
            } catch (Exception ex) {
                throw new IllegalStateException("Could not read chat message", ex);
            }
        }, conversationId);
    }
}
