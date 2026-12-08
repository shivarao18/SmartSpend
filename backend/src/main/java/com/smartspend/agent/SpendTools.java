package com.smartspend.agent;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartspend.ledger.LedgerModels.PeriodTotal;
import com.smartspend.ledger.LedgerModels.Transaction;
import com.smartspend.ledger.TransactionRepository;
import com.smartspend.rag.RetrievalService;
import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class SpendTools {

    public record CompareSpendRequest(
            @JsonPropertyDescription("Inclusive ISO-8601 start of the first period") String startA,
            @JsonPropertyDescription("Inclusive ISO-8601 end of the first period") String endA,
            @JsonPropertyDescription("Inclusive ISO-8601 start of the second period") String startB,
            @JsonPropertyDescription("Inclusive ISO-8601 end of the second period") String endB,
            @JsonPropertyDescription("Canonical category, or null") String category,
            @JsonPropertyDescription("Merchant name, or null") String merchant) {
    }

    public record AggregateSpendRequest(
            @JsonPropertyDescription("Inclusive ISO-8601 start") String start,
            @JsonPropertyDescription("Inclusive ISO-8601 end") String end,
            @JsonPropertyDescription("Canonical category, or null") String category,
            @JsonPropertyDescription("Merchant name, or null") String merchant) {
    }

    public record TopMerchantsRequest(
            @JsonPropertyDescription("Inclusive ISO-8601 start") String start,
            @JsonPropertyDescription("Inclusive ISO-8601 end") String end,
            @JsonPropertyDescription("Canonical category, or null") String category,
            @JsonPropertyDescription("Maximum rows") Integer limit) {
    }

    public record TopTransactionsRequest(
            @JsonPropertyDescription("Inclusive ISO-8601 start") String start,
            @JsonPropertyDescription("Inclusive ISO-8601 end") String end,
            @JsonPropertyDescription("Canonical category, or null") String category,
            @JsonPropertyDescription("Maximum rows") Integer limit) {
    }

    public record SearchLedgerRequest(
            @JsonPropertyDescription("Natural language search") String query,
            @JsonPropertyDescription("Maximum chunks") Integer limit) {
    }

    public record CompareOutcome(PeriodTotal first, PeriodTotal second) {
    }

    private final TransactionRepository transactions;
    private final RetrievalService retrieval;
    private final ObjectMapper objectMapper;

    public SpendTools(TransactionRepository transactions, RetrievalService retrieval, ObjectMapper objectMapper) {
        this.transactions = transactions;
        this.retrieval = retrieval;
        this.objectMapper = objectMapper;
    }

    public CompareOutcome compare(LocalDate startA, LocalDate endA, LocalDate startB, LocalDate endB,
                                  String category, String merchant) {
        PeriodTotal first = transactions.totals(startA, endA, category, merchant);
        PeriodTotal second = transactions.totals(startB, endB, category, merchant);
        List<Transaction> citations = new java.util.ArrayList<>();
        citations.addAll(transactions.largestExpenses(startA, endA, category, merchant, 4));
        citations.addAll(transactions.largestExpenses(startB, endB, category, merchant, 4));
        ToolTrace.record("compareSpending", citations);
        return new CompareOutcome(first, second);
    }

    public PeriodTotal aggregate(LocalDate start, LocalDate end, String category, String merchant) {
        PeriodTotal total = transactions.totals(start, end, category, merchant);
        ToolTrace.record("aggregateSpending", transactions.largestExpenses(start, end, category, merchant, 8));
        return total;
    }

    public List<com.smartspend.ledger.LedgerModels.MerchantTotal> topMerchants(LocalDate start, LocalDate end,
                                                                               String category, int limit) {
        var rows = transactions.topMerchants(start, end, category, limit);
        ToolTrace.record("topMerchants", transactions.largestExpenses(start, end, category, null, 8));
        return rows;
    }

    public List<Transaction> topTransactions(LocalDate start, LocalDate end, String category, int limit) {
        List<Transaction> rows = transactions.largestExpenses(start, end, category, null, limit);
        ToolTrace.record("topTransactions", rows);
        return rows;
    }

    public String compareSpending(CompareSpendRequest request) {
        return guard(() -> objectMapper.writeValueAsString(compare(
                LocalDate.parse(request.startA()),
                LocalDate.parse(request.endA()),
                LocalDate.parse(request.startB()),
                LocalDate.parse(request.endB()),
                request.category(),
                request.merchant())));
    }

    public String aggregateSpending(AggregateSpendRequest request) {
        return guard(() -> objectMapper.writeValueAsString(aggregate(
                LocalDate.parse(request.start()),
                LocalDate.parse(request.end()),
                request.category(),
                request.merchant())));
    }

    public String topMerchantsTool(TopMerchantsRequest request) {
        int limit = request.limit() == null ? 5 : request.limit();
        return guard(() -> objectMapper.writeValueAsString(topMerchants(
                LocalDate.parse(request.start()),
                LocalDate.parse(request.end()),
                request.category(),
                limit)));
    }

    public String topTransactionsTool(TopTransactionsRequest request) {
        int limit = request.limit() == null ? 5 : request.limit();
        return guard(() -> objectMapper.writeValueAsString(topTransactions(
                LocalDate.parse(request.start()),
                LocalDate.parse(request.end()),
                request.category(),
                limit)));
    }

    public String searchLedger(SearchLedgerRequest request) {
        int limit = request.limit() == null ? 5 : request.limit();
        return guard(() -> {
            var chunks = retrieval.search(request.query(), limit);
            ToolTrace.record("searchLedger", List.of());
            return objectMapper.writeValueAsString(chunks.stream().map(chunk -> java.util.Map.of(
                    "category", chunk.category() == null ? "" : chunk.category(),
                    "periodStart", chunk.periodStart().toString(),
                    "periodEnd", chunk.periodEnd().toString(),
                    "merchants", chunk.merchants(),
                    "score", chunk.score(),
                    "excerpt", excerpt(chunk.text()))).toList());
        });
    }

    private String guard(JsonBody body) {
        try {
            return body.get();
        } catch (RuntimeException ex) {
            return "{\"error\":\"" + ex.getMessage().replace("\"", "'") + "\"}";
        } catch (Exception ex) {
            return "{\"error\":\"tool failed\"}";
        }
    }

    static String excerpt(String text) {
        String flat = text.replace('\n', ' ').replaceAll("\\s+", " ").trim();
        return flat.length() <= 320 ? flat : flat.substring(0, 320) + "...";
    }

    @FunctionalInterface
    private interface JsonBody {
        String get() throws Exception;
    }
}
