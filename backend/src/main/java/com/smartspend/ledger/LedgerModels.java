package com.smartspend.ledger;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class LedgerModels {

    private LedgerModels() {
    }

    public record DraftTransaction(
            LocalDate postedAt,
            String merchant,
            String category,
            BigDecimal amount,
            String description,
            String accountName,
            String accountLast4,
            String rawAccountNumber) {
    }

    public record Transaction(
            UUID id,
            LocalDate postedAt,
            String merchant,
            String category,
            BigDecimal amount,
            String description,
            String accountName,
            String accountLast4) {
    }

    public record Chunk(
            UUID id,
            String text,
            String category,
            LocalDate periodStart,
            LocalDate periodEnd,
            List<UUID> transactionIds,
            List<String> merchants,
            float[] embedding) {
    }

    public record RetrievedChunk(
            UUID id,
            String text,
            String category,
            LocalDate periodStart,
            LocalDate periodEnd,
            List<UUID> transactionIds,
            List<String> merchants,
            double score) {

        public RetrievedChunk withScore(double newScore) {
            return new RetrievedChunk(id, text, category, periodStart, periodEnd, transactionIds, merchants, newScore);
        }
    }

    public record CategoryTotal(String category, BigDecimal spend, BigDecimal income, int count) {
    }

    public record MonthTotal(String month, BigDecimal spend, BigDecimal income) {
    }

    public record MerchantTotal(String merchant, String category, BigDecimal spend, int count) {
    }

    public record PeriodTotal(
            LocalDate from,
            LocalDate to,
            String category,
            String merchant,
            BigDecimal spend,
            BigDecimal income,
            int count) {
    }

    public record Summary(
            LocalDate from,
            LocalDate to,
            BigDecimal spend,
            BigDecimal income,
            BigDecimal net,
            int transactionCount,
            List<CategoryTotal> byCategory,
            List<MonthTotal> byMonth,
            List<MerchantTotal> topMerchants,
            List<Transaction> largestExpenses) {
    }

    public record ImportReport(
            int transactionsImported,
            int chunksCreated,
            int redactions,
            UUID batchId) {
    }
}
