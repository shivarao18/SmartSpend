package com.smartspend.rag;

import com.smartspend.ledger.LedgerModels.RetrievedChunk;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public interface CrossEncoder {

    String name();

    double score(String query, String document);

    default List<RetrievedChunk> rerank(String query, List<RetrievedChunk> candidates, int limit) {
        if (candidates.isEmpty() || limit <= 0) {
            return List.of();
        }
        List<Scored> scored = new ArrayList<>(candidates.size());
        for (int i = 0; i < candidates.size(); i++) {
            RetrievedChunk candidate = candidates.get(i);
            scored.add(new Scored(i, score(query, candidate.text()), candidate));
        }
        scored.sort(Comparator.comparingDouble(Scored::score).reversed().thenComparingInt(Scored::index));
        int keep = Math.min(limit, scored.size());
        List<RetrievedChunk> ranked = new ArrayList<>(keep);
        for (int i = 0; i < keep; i++) {
            Scored row = scored.get(i);
            ranked.add(row.chunk().withScore(row.score()));
        }
        return ranked;
    }

    record Scored(int index, double score, RetrievedChunk chunk) {
    }
}
