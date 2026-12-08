package com.smartspend.ledger;

import com.smartspend.ai.TextEmbedder;
import com.smartspend.ledger.LedgerModels.Chunk;
import com.smartspend.ledger.LedgerModels.Transaction;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Walks transactions in time order and opens a new chunk when the month or category changes,
 * when consecutive boundary embeddings fall below {@link #SIMILARITY_THRESHOLD}, or when the
 * chunk reaches {@link #MAX_TRANSACTIONS}.
 */
@Component
public class SemanticChunker {

    public static final double SIMILARITY_THRESHOLD = 0.62;
    public static final int MAX_TRANSACTIONS = 12;

    public List<Chunk> chunk(List<Transaction> transactions, TextEmbedder embedder) {
        if (transactions.isEmpty()) {
            return List.of();
        }
        List<Transaction> sorted = transactions.stream()
                .sorted(Comparator.comparing(Transaction::postedAt).thenComparing(tx -> tx.id().toString()))
                .toList();
        List<String> boundaryTexts = sorted.stream().map(SemanticChunker::boundaryText).toList();
        List<float[]> vectors = embedder.embedAll(boundaryTexts);

        List<Chunk> chunks = new ArrayList<>();
        List<Transaction> current = new ArrayList<>();
        current.add(sorted.get(0));
        for (int i = 1; i < sorted.size(); i++) {
            Transaction previous = sorted.get(i - 1);
            Transaction next = sorted.get(i);
            boolean monthChanged = !YearMonth.from(previous.postedAt()).equals(YearMonth.from(next.postedAt()));
            boolean categoryChanged = !previous.category().equals(next.category());
            double similarity = cosine(vectors.get(i - 1), vectors.get(i));
            boolean topicShift = similarity < SIMILARITY_THRESHOLD;
            if (monthChanged || categoryChanged || topicShift || current.size() >= MAX_TRANSACTIONS) {
                chunks.add(toChunk(current, embedder));
                current = new ArrayList<>();
            }
            current.add(next);
        }
        if (!current.isEmpty()) {
            chunks.add(toChunk(current, embedder));
        }
        return chunks;
    }

    static String boundaryText(Transaction transaction) {
        return transaction.merchant() + " | " + transaction.category() + " | " + transaction.description();
    }

    private Chunk toChunk(List<Transaction> transactions, TextEmbedder embedder) {
        String category = dominantCategory(transactions);
        LocalDate start = transactions.get(0).postedAt();
        LocalDate end = transactions.get(transactions.size() - 1).postedAt();
        List<String> merchants = transactions.stream().map(Transaction::merchant).distinct().toList();
        BigDecimal spend = BigDecimal.ZERO;
        BigDecimal income = BigDecimal.ZERO;
        for (Transaction transaction : transactions) {
            if (transaction.amount().signum() < 0) {
                spend = spend.add(transaction.amount().negate());
            } else {
                income = income.add(transaction.amount());
            }
        }
        String months = transactions.stream()
                .map(tx -> tx.postedAt().getMonth().getDisplayName(TextStyle.FULL, Locale.US) + " " + tx.postedAt().getYear())
                .distinct()
                .reduce((a, b) -> a + ", " + b)
                .orElse("");
        StringBuilder lines = new StringBuilder();
        for (Transaction transaction : transactions) {
            lines.append("- ")
                    .append(transaction.postedAt())
                    .append(" | ")
                    .append(transaction.merchant())
                    .append(" | ")
                    .append(transaction.category())
                    .append(" | ")
                    .append(transaction.amount().toPlainString())
                    .append(" | ")
                    .append(transaction.description())
                    .append('\n');
        }
        String text = """
                Household ledger chunk.
                Category: %s
                Months: %s
                Period: %s to %s
                Spent: %s
                Income: %s
                Transactions: %d
                Merchants: %s
                Lines:
                %s""".formatted(
                category,
                months,
                start,
                end,
                Money.format(spend),
                Money.format(income),
                transactions.size(),
                String.join(", ", merchants),
                lines.toString().stripTrailing());
        return new Chunk(
                UUID.randomUUID(),
                text,
                category,
                start,
                end,
                transactions.stream().map(Transaction::id).toList(),
                merchants,
                embedder.embed(text));
    }

    private static String dominantCategory(List<Transaction> transactions) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (Transaction transaction : transactions) {
            counts.merge(transaction.category(), 1, Integer::sum);
        }
        return counts.entrySet().stream()
                .max(Map.Entry.comparingByValue())
                .map(Map.Entry::getKey)
                .orElse("Other");
    }

    public static double cosine(float[] left, float[] right) {
        double dot = 0;
        double leftNorm = 0;
        double rightNorm = 0;
        int length = Math.min(left.length, right.length);
        for (int i = 0; i < length; i++) {
            dot += left[i] * (double) right[i];
            leftNorm += left[i] * (double) left[i];
            rightNorm += right[i] * (double) right[i];
        }
        if (leftNorm == 0 || rightNorm == 0) {
            return 0;
        }
        return dot / (Math.sqrt(leftNorm) * Math.sqrt(rightNorm));
    }
}
