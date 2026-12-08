package com.smartspend.rag;

import com.smartspend.ai.LlmGateway;
import com.smartspend.ledger.ChunkRepository;
import com.smartspend.ledger.LedgerModels.RetrievedChunk;
import com.smartspend.pii.PiiRedactor;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class RetrievalService {

    /** Depth of each first-stage list. Published RRF practice, not swept on the eval set. */
    public static final int CANDIDATE_LIMIT = 20;

    private final ChunkRepository chunks;
    private final LlmGateway gateway;
    private final PiiRedactor redactor;
    private final QueryExpander expander;
    private final CrossEncoder crossEncoder;

    public RetrievalService(ChunkRepository chunks, LlmGateway gateway, PiiRedactor redactor,
                            QueryExpander expander, CrossEncoder crossEncoder) {
        this.chunks = chunks;
        this.gateway = gateway;
        this.redactor = redactor;
        this.expander = expander;
        this.crossEncoder = crossEncoder;
    }

    public String rerankerName() {
        return crossEncoder.name();
    }

    public List<RetrievedChunk> search(String query, int limit) {
        return search(query, limit, RetrievalStage.RERANK);
    }

    public List<RetrievedChunk> search(String query, int limit, RetrievalStage stage) {
        String clean = redactor.redact(query == null ? "" : query).text();
        if (clean == null || clean.isBlank() || chunks.count() == 0) {
            return List.of();
        }
        int k = Math.max(1, limit);
        float[] embedding = gateway.embed(clean);
        if (stage == RetrievalStage.VECTOR) {
            return chunks.nearest(embedding, k);
        }
        int pool = Math.max(k, CANDIDATE_LIMIT);
        List<RetrievedChunk> dense = chunks.nearest(embedding, pool);
        String lexemes = FullTextQuery.orLexemes(expander.expand(clean));
        List<RetrievedChunk> sparse = chunks.fullText(lexemes, pool);
        List<RetrievedChunk> fused = ReciprocalRankFusion.fuse(dense, sparse, pool);
        if (stage == RetrievalStage.HYBRID) {
            return fused.stream().limit(k).toList();
        }
        return crossEncoder.rerank(clean, fused, k);
    }
}
