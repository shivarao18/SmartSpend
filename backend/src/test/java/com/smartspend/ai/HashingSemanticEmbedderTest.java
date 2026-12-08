package com.smartspend.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.smartspend.ledger.SemanticChunker;
import org.junit.jupiter.api.Test;

class HashingSemanticEmbedderTest {

    private final HashingSemanticEmbedder embedder = new HashingSemanticEmbedder();

    @Test
    void vectorsAreDeterministicAndNormalized() {
        float[] first = embedder.embed("Dining in March at Chipotle");
        float[] second = embedder.embed("Dining in March at Chipotle");
        assertThat(first).hasSize(384);
        assertThat(first).containsExactly(second);
        double norm = 0;
        for (float value : first) {
            norm += value * value;
        }
        assertThat(Math.sqrt(norm)).isCloseTo(1.0, within(1e-5));
    }

    @Test
    void categoryParaphraseIsCloserThanAnUnrelatedCategory() {
        float[] query = embedder.embed("how much did I spend at restaurants in March 2025");
        float[] dining = embedder.embed("""
                Household ledger chunk.
                Category: Dining
                Months: March 2025
                Merchants: Chipotle, Torchy's Tacos
                """);
        float[] rent = embedder.embed("""
                Household ledger chunk.
                Category: Rent
                Months: January 2025
                Merchants: Oak & Elm Property
                """);
        assertThat(SemanticChunker.cosine(query, dining)).isGreaterThan(SemanticChunker.cosine(query, rent));
    }

    @Test
    void merchantQueryPrefersThatMerchant() {
        float[] query = embedder.embed("charges from Chipotle");
        float[] chipotle = embedder.embed("Category: Dining. Merchants: Chipotle. Chipotle bowl Chipotle lunch");
        float[] netflix = embedder.embed("Category: Subscriptions. Merchants: Netflix. Netflix streaming");
        assertThat(SemanticChunker.cosine(query, chipotle)).isGreaterThan(SemanticChunker.cosine(query, netflix));
    }
}
