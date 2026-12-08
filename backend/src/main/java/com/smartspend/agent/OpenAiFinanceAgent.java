package com.smartspend.agent;

import com.smartspend.ai.LlmGateway;
import com.smartspend.ledger.LedgerModels.RetrievedChunk;
import com.smartspend.ledger.LedgerModels.Transaction;
import com.smartspend.ledger.TransactionRepository;
import com.smartspend.pii.PiiRedactor;
import com.smartspend.pii.RedactionResult;
import com.smartspend.rag.RetrievalService;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;

public class OpenAiFinanceAgent implements FinanceAgent {

    static final String SYSTEM = """
            You are SmartSpend, a ledger analyst for one household.
            Use the tools for every numeric claim. Never invent amounts, merchants, or dates.
            Spending is stored as a negative amount and income as a positive amount. The tools already return spending as a positive total.
            Retrieved excerpts are hints, not a complete total. If a tool returns no rows, say the ledger does not show that.
            Do not repeat account numbers, card numbers, SSNs, emails, phone numbers, or routing numbers.
            Answer in plain prose. Mention the period and category you filtered on.
            """;

    private final LlmGateway gateway;
    private final RetrievalService retrieval;
    private final TransactionRepository transactions;
    private final PiiRedactor redactor;

    public OpenAiFinanceAgent(LlmGateway gateway, RetrievalService retrieval, TransactionRepository transactions,
                              PiiRedactor redactor) {
        this.gateway = gateway;
        this.retrieval = retrieval;
        this.transactions = transactions;
        this.redactor = redactor;
    }

    @Override
    public AgentReply answer(String question) {
        RedactionResult redacted = redactor.redact(question);
        ToolTrace.start();
        try {
            List<RetrievedChunk> chunks = retrieval.search(question, 5);
            String system = SYSTEM + "\nRetrieved excerpts:\n" + excerpts(chunks);
            String completion = gateway.complete(system, question);
            List<ToolTrace.Hit> hits = ToolTrace.snapshot();
            List<String> tools = hits.stream().map(ToolTrace.Hit::tool).distinct().toList();
            if (tools.isEmpty()) {
                tools = List.of("searchLedger");
            }
            return new AgentReply(completion == null ? "" : completion, citations(hits, chunks), tools, chunks, null, redacted.total());
        } finally {
            ToolTrace.clear();
        }
    }

    private static String excerpts(List<RetrievedChunk> chunks) {
        if (chunks.isEmpty()) {
            return "(none)";
        }
        StringBuilder builder = new StringBuilder();
        for (RetrievedChunk chunk : chunks) {
            builder.append("- ").append(SpendTools.excerpt(chunk.text())).append('\n');
        }
        return builder.toString();
    }

    private List<Transaction> citations(List<ToolTrace.Hit> hits, List<RetrievedChunk> chunks) {
        LinkedHashMap<UUID, Transaction> ordered = new LinkedHashMap<>();
        for (ToolTrace.Hit hit : hits) {
            for (Transaction transaction : hit.citations()) {
                ordered.putIfAbsent(transaction.id(), transaction);
            }
        }
        if (ordered.size() < 8) {
            List<UUID> ids = chunks.stream().flatMap(chunk -> chunk.transactionIds().stream()).distinct().limit(40).toList();
            for (Transaction transaction : transactions.findByIds(ids)) {
                ordered.putIfAbsent(transaction.id(), transaction);
                if (ordered.size() >= 8) {
                    break;
                }
            }
        }
        return new ArrayList<>(ordered.values()).stream().limit(8).toList();
    }
}
