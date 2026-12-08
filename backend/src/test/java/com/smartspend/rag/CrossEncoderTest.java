package com.smartspend.rag;

import static org.assertj.core.api.Assertions.assertThat;

import com.smartspend.ledger.LedgerModels.RetrievedChunk;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CrossEncoderTest {

    private final LexicalCrossEncoder lexical = new LexicalCrossEncoder();

    @Test
    void lexicalScorePrefersTokenOverlap() {
        double match = lexical.score(
                "dining march chipotle",
                "Category: Dining. Months: March 2025. Merchants: Chipotle. Chipotle bowl");
        double other = lexical.score(
                "dining march chipotle",
                "Category: Rent. Months: January 2025. Merchants: Oak Property. monthly lease");
        assertThat(match).isGreaterThan(other);
    }

    @Test
    void rerankPutsTheBetterDocumentFirstAndHonorsLimit() {
        RetrievedChunk weak = chunk("rent january lease apartment");
        RetrievedChunk strong = chunk("dining march chipotle bowl");
        List<RetrievedChunk> ranked = lexical.rerank("dining march chipotle", List.of(weak, strong), 1);
        assertThat(ranked).hasSize(1);
        assertThat(ranked.get(0).id()).isEqualTo(strong.id());
        assertThat(ranked.get(0).score()).isGreaterThan(0);
    }

    @Test
    void onnxCrossEncoderLoadsAndSeparatesADiningPassageFromRent() throws Exception {
        try (OnnxCrossEncoder encoder = OnnxCrossEncoder.fromClasspath()) {
            assertThat(encoder.name()).isEqualTo(OnnxCrossEncoder.NAME);
            double dining = encoder.score(
                    "how much did I spend on dining in March",
                    "Household ledger chunk. Category: Dining. Months: March 2025. Merchants: Chipotle. dinner bowl");
            double rent = encoder.score(
                    "how much did I spend on dining in March",
                    "Household ledger chunk. Category: Rent. Months: January 2025. Merchants: Oak Property. monthly lease");
            assertThat(dining).isGreaterThan(rent);
            List<RetrievedChunk> ranked = encoder.rerank(
                    "dining in March",
                    List.of(chunk("Category: Rent. January lease"), chunk("Category: Dining. March 2025 Chipotle")),
                    2);
            assertThat(ranked.get(0).text()).contains("Dining");
        }
    }

    private static RetrievedChunk chunk(String text) {
        return new RetrievedChunk(UUID.randomUUID(), text, "Other",
                LocalDate.of(2025, 1, 1), LocalDate.of(2025, 1, 31), List.of(), List.of(), 0);
    }
}
