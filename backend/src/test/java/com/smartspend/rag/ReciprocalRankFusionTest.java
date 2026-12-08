package com.smartspend.rag;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.smartspend.ledger.LedgerModels.RetrievedChunk;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ReciprocalRankFusionTest {

    @Test
    void documentInBothListsOutranksADocumentInOnlyOne() {
        RetrievedChunk shared = chunk("shared");
        RetrievedChunk onlyDense = chunk("dense");
        RetrievedChunk onlySparse = chunk("sparse");
        List<RetrievedChunk> fused = ReciprocalRankFusion.fuse(
                List.of(shared, onlyDense),
                List.of(shared, onlySparse),
                3);
        assertThat(fused).extracting(RetrievedChunk::id).containsExactly(shared.id(), onlyDense.id(), onlySparse.id());
        assertThat(fused.get(0).score()).isEqualTo(1.0 / 61 + 1.0 / 61, within(1e-9));
        assertThat(fused.get(1).score()).isEqualTo(1.0 / 62, within(1e-9));
    }

    @Test
    void usesThePublishedConstantAndRespectsLimit() {
        assertThat(ReciprocalRankFusion.K).isEqualTo(60);
        List<RetrievedChunk> fused = ReciprocalRankFusion.fuse(
                List.of(chunk("a"), chunk("b"), chunk("c")),
                List.of(),
                2);
        assertThat(fused).hasSize(2);
        assertThat(fused.get(0).score()).isEqualTo(1.0 / 61, within(1e-9));
    }

    @Test
    void emptyInputsStayEmpty() {
        assertThat(ReciprocalRankFusion.fuse(List.of(), List.of(), 5)).isEmpty();
    }

    private static RetrievedChunk chunk(String name) {
        return new RetrievedChunk(UUID.nameUUIDFromBytes(name.getBytes()), name, "Dining",
                LocalDate.of(2025, 3, 1), LocalDate.of(2025, 3, 31), List.of(), List.of(name), 0);
    }
}
