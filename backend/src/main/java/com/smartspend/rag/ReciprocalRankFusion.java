package com.smartspend.rag;

import com.smartspend.ledger.LedgerModels.RetrievedChunk;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Reciprocal rank fusion with the usual constant from Cormack, Clarke, and Buettcher (k = 60).
 * That constant is the published default, not a value swept on the SmartSpend eval set.
 */
public final class ReciprocalRankFusion {

    public static final int K = 60;

    private ReciprocalRankFusion() {
    }

    public static List<RetrievedChunk> fuse(List<RetrievedChunk> first, List<RetrievedChunk> second, int limit) {
        Map<UUID, RetrievedChunk> documents = new LinkedHashMap<>();
        Map<UUID, Double> scores = new LinkedHashMap<>();
        accumulate(first, documents, scores);
        accumulate(second, documents, scores);
        List<Map.Entry<UUID, Double>> ranked = new ArrayList<>(scores.entrySet());
        ranked.sort(Comparator.<Map.Entry<UUID, Double>>comparingDouble(Map.Entry::getValue).reversed()
                .thenComparing(entry -> entry.getKey().toString()));
        int keep = Math.max(0, Math.min(limit, ranked.size()));
        List<RetrievedChunk> fused = new ArrayList<>(keep);
        for (int i = 0; i < keep; i++) {
            Map.Entry<UUID, Double> entry = ranked.get(i);
            fused.add(documents.get(entry.getKey()).withScore(entry.getValue()));
        }
        return fused;
    }

    private static void accumulate(List<RetrievedChunk> ranking, Map<UUID, RetrievedChunk> documents,
                                   Map<UUID, Double> scores) {
        for (int i = 0; i < ranking.size(); i++) {
            RetrievedChunk chunk = ranking.get(i);
            documents.putIfAbsent(chunk.id(), chunk);
            double contribution = 1.0 / (K + i + 1);
            scores.merge(chunk.id(), contribution, Double::sum);
        }
    }
}
