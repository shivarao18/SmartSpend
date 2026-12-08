package com.smartspend.agent;

import com.smartspend.agent.QuestionParser.DateRange;
import com.smartspend.ledger.LedgerModels.MerchantTotal;
import com.smartspend.ledger.LedgerModels.PeriodTotal;
import com.smartspend.ledger.LedgerModels.Transaction;
import com.smartspend.ledger.Money;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

public final class AnswerComposer {

    public record Figures(
            String kind,
            String labelA,
            String labelB,
            BigDecimal amountA,
            BigDecimal amountB,
            BigDecimal delta,
            String category,
            String merchant,
            BigDecimal total,
            Integer transactionCount) {
    }

    public record Composed(String answer, Figures figures, List<String> tools) {
    }

    private static final DateTimeFormatter LONG = DateTimeFormatter.ofPattern("MMMM d, uuuu", Locale.US);

    private AnswerComposer() {
    }

    public static Composed compare(String category, String merchant, PeriodTotal first, PeriodTotal second) {
        boolean income = "Income".equals(category);
        BigDecimal amountA = income ? first.income() : first.spend();
        BigDecimal amountB = income ? second.income() : second.spend();
        BigDecimal delta = amountB.subtract(amountA);
        String subject = subject(category, merchant);
        String verb = income ? "received" : "spent";
        String labelA = label(first.from(), first.to());
        String labelB = label(second.from(), second.to());
        String change = changeSentence(labelA, labelB, delta, amountA);
        String answer = "You %s %s on %s in %s (%d transactions) and %s in %s (%d transactions). %s"
                .formatted(verb, Money.format(amountA), subject, labelA, first.count(),
                        Money.format(amountB), labelB, second.count(), change);
        return new Composed(answer, new Figures("compare", labelA, labelB, amountA, amountB, delta, category, merchant, null, null),
                List.of("compareSpending", "searchLedger"));
    }

    public static Composed aggregate(String category, String merchant, PeriodTotal total) {
        boolean income = "Income".equals(category);
        BigDecimal amount = income ? total.income() : total.spend();
        String subject = subject(category, merchant);
        String range = label(total.from(), total.to());
        String answer = income
                ? "You received %s of %s in %s across %d transactions.".formatted(Money.format(amount), subject, range, total.count())
                : "You spent %s on %s in %s across %d transactions.".formatted(Money.format(amount), subject, range, total.count());
        return new Composed(answer, new Figures("aggregate", range, null, amount, null, null, category, merchant, amount, total.count()),
                List.of("aggregateSpending", "searchLedger"));
    }

    public static Composed merchants(String category, DateRange range, List<MerchantTotal> rows) {
        String subject = category == null ? "spending" : category;
        StringBuilder answer = new StringBuilder("Largest ").append(subject.toLowerCase(Locale.ROOT))
                .append(" merchants in ").append(label(range.start(), range.end())).append(":");
        if (rows.isEmpty()) {
            answer.append(" none posted in that window.");
        } else {
            for (MerchantTotal row : rows) {
                answer.append("\n- ").append(row.merchant()).append(" · ").append(Money.format(row.spend()))
                        .append(" · ").append(row.count()).append(row.count() == 1 ? " transaction" : " transactions");
            }
        }
        if ("Subscriptions".equals(category)) {
            answer.append("\nThese are the subscription merchants that posted. Canceling one is your call; the amounts are what the ledger actually shows.");
        }
        return new Composed(answer.toString(), new Figures("topMerchants", label(range.start(), range.end()), null, null, null, null, category, null, null, rows.size()),
                List.of("topMerchants", "searchLedger"));
    }

    public static Composed transactions(String category, DateRange range, List<Transaction> rows) {
        String subject = category == null ? "expenses" : category.toLowerCase(Locale.ROOT);
        StringBuilder answer = new StringBuilder("Largest ").append(subject).append(" in ")
                .append(label(range.start(), range.end())).append(":");
        if (rows.isEmpty()) {
            answer.append(" none posted in that window.");
        } else {
            for (Transaction row : rows) {
                answer.append("\n- ").append(row.postedAt()).append(" · ").append(row.merchant())
                        .append(" · ").append(Money.format(row.amount().abs())).append(" · ").append(row.description());
            }
        }
        return new Composed(answer.toString(), new Figures("topTransactions", label(range.start(), range.end()), null, null, null, null, category, null, null, rows.size()),
                List.of("topTransactions", "searchLedger"));
    }

    public static Composed search(List<Transaction> citations) {
        if (citations.isEmpty()) {
            return new Composed("I couldn't find ledger records that match that question.",
                    new Figures("search", null, null, null, null, null, null, null, null, 0),
                    List.of("searchLedger"));
        }
        StringBuilder answer = new StringBuilder("I didn't run a full-period total for that wording. These are the closest posted records:");
        for (Transaction citation : citations) {
            answer.append("\n- ").append(citation.postedAt()).append(" · ").append(citation.merchant())
                    .append(" · ").append(citation.category()).append(" · ").append(Money.format(citation.amount()));
        }
        return new Composed(answer.toString(), new Figures("search", null, null, null, null, null, null, null, null, citations.size()),
                List.of("searchLedger"));
    }

    public static String label(LocalDate start, LocalDate end) {
        if (start.getDayOfMonth() == 1 && end.equals(YearMonth.from(start).atEndOfMonth()) && start.getYear() == end.getYear()
                && start.getMonth() == end.getMonth()) {
            return start.getMonth().getDisplayName(java.time.format.TextStyle.FULL, Locale.US) + " " + start.getYear();
        }
        if (start.getDayOfMonth() == 1 && start.getMonthValue() == 1 && end.getMonthValue() == 12 && end.getDayOfMonth() == 31
                && start.getYear() == end.getYear()) {
            return Integer.toString(start.getYear());
        }
        return LONG.format(start) + " to " + LONG.format(end);
    }

    private static String subject(String category, String merchant) {
        if (merchant != null && category != null) {
            return merchant + " (" + category + ")";
        }
        if (merchant != null) {
            return merchant;
        }
        if (category != null) {
            return category;
        }
        return "all categories";
    }

    private static String changeSentence(String labelA, String labelB, BigDecimal delta, BigDecimal base) {
        if (delta.signum() == 0) {
            return labelB + " matched " + labelA + ".";
        }
        String direction = delta.signum() > 0 ? "higher" : "lower";
        String percent = "";
        if (base.signum() != 0) {
            BigDecimal pct = delta.abs().multiply(BigDecimal.valueOf(100)).divide(base.abs(), 1, RoundingMode.HALF_UP);
            percent = " (" + pct.toPlainString() + "% " + (delta.signum() > 0 ? "above" : "under") + " " + labelA + ")";
        }
        return labelB + " was " + Money.format(delta.abs()) + " " + direction + percent + ".";
    }
}
