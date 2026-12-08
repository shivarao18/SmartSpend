package com.smartspend.agent;

import com.smartspend.agent.AnswerComposer.Figures;
import com.smartspend.ledger.LedgerModels.RetrievedChunk;
import com.smartspend.ledger.LedgerModels.Transaction;
import java.util.List;

public record AgentReply(
        String answer,
        List<Transaction> citations,
        List<String> toolsUsed,
        List<RetrievedChunk> chunks,
        Figures figures,
        int redactions) {
}
