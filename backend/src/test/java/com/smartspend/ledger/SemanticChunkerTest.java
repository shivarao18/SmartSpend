package com.smartspend.ledger;

import static org.assertj.core.api.Assertions.assertThat;

import com.smartspend.ai.HashingSemanticEmbedder;
import com.smartspend.ai.TextEmbedder;
import com.smartspend.ledger.LedgerModels.Chunk;
import com.smartspend.ledger.LedgerModels.Transaction;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SemanticChunkerTest {

    @Test
    void splitsOnMonthCategoryAndDissimilarEmbeddings() {
        TextEmbedder embedder = new TextEmbedder() {
            @Override
            public int dimensions() {
                return 4;
            }

            @Override
            public float[] embed(String text) {
                return boundary(text);
            }

            @Override
            public List<float[]> embedAll(List<String> texts) {
                return texts.stream().map(this::boundary).toList();
            }

            private float[] boundary(String text) {
                if (text.contains("Household ledger chunk")) {
                    return new float[] {1f, 0f, 0f, 0f};
                }
                if (text.contains("Starbucks")) {
                    return new float[] {1f, 0f, 0f, 0f};
                }
                if (text.contains("United")) {
                    return new float[] {0f, 1f, 0f, 0f};
                }
                return new float[] {0f, 0f, 1f, 0f};
            }
        };
        List<Transaction> transactions = List.of(
                tx("2025-03-02", "Starbucks", "Dining", "latte"),
                tx("2025-03-03", "Starbucks", "Dining", "coffee"),
                tx("2025-03-04", "United", "Travel", "flight"),
                tx("2025-04-01", "Starbucks", "Dining", "latte"));
        List<Chunk> chunks = new SemanticChunker().chunk(transactions, embedder);
        assertThat(chunks).hasSize(3);
        assertThat(chunks.get(0).transactionIds()).hasSize(2);
        assertThat(chunks.get(0).category()).isEqualTo("Dining");
        assertThat(chunks.get(1).category()).isEqualTo("Travel");
        assertThat(chunks.get(2).periodStart()).isEqualTo(LocalDate.of(2025, 4, 1));
    }

    @Test
    void capsChunkSize() {
        TextEmbedder embedder = new TextEmbedder() {
            @Override
            public int dimensions() {
                return 2;
            }

            @Override
            public float[] embed(String text) {
                return new float[] {1f, 0f};
            }
        };
        List<Transaction> transactions = java.util.stream.IntStream.range(0, 13)
                .mapToObj(i -> tx("2025-05-" + String.format("%02d", i + 1), "H-E-B", "Groceries", "groceries"))
                .toList();
        List<Chunk> chunks = new SemanticChunker().chunk(transactions, embedder);
        assertThat(chunks).hasSize(2);
        assertThat(chunks.get(0).transactionIds()).hasSize(SemanticChunker.MAX_TRANSACTIONS);
    }

    @Test
    void realEmbedderKeepsSimilarPurchasesCloserThanUnrelatedOnes() {
        HashingSemanticEmbedder embedder = new HashingSemanticEmbedder();
        Transaction coffee = tx("2025-03-02", "Starbucks", "Dining", "latte");
        Transaction coffeeAgain = tx("2025-03-03", "Starbucks", "Dining", "coffee");
        Transaction flight = tx("2025-03-04", "United Airlines", "Travel", "boarding pass to Denver");
        double similar = SemanticChunker.cosine(embedder.embed(SemanticChunker.boundaryText(coffee)),
                embedder.embed(SemanticChunker.boundaryText(coffeeAgain)));
        double different = SemanticChunker.cosine(embedder.embed(SemanticChunker.boundaryText(coffee)),
                embedder.embed(SemanticChunker.boundaryText(flight)));
        assertThat(similar).isGreaterThan(different);
    }

    private static Transaction tx(String date, String merchant, String category, String description) {
        return new Transaction(UUID.randomUUID(), LocalDate.parse(date), merchant, category,
                new BigDecimal("-12.00"), description, "Rewards Visa", "2290");
    }
}
