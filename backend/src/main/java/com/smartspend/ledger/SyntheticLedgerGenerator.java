package com.smartspend.ledger;

import com.smartspend.ledger.LedgerModels.DraftTransaction;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.springframework.stereotype.Component;

/**
 * Builds a fictional Austin household ledger. The stream is seeded, so tests and the retrieval
 * benchmark see the same merchants and amounts for a given month count.
 */
@Component
public class SyntheticLedgerGenerator {

    public static final long SEED = 42L;
    public static final int YEAR = 2025;

    private static final String CHECKING = "Everyday Checking";
    private static final String CARD = "Rewards Visa";

    private record Purchase(String merchant, String category, double min, double max, int minCount, int maxCount, String memo) {
    }

    private static final List<Purchase> RECURRING = List.of(
            new Purchase("H-E-B", "Groceries", 42, 168, 4, 7, "groceries"),
            new Purchase("Whole Foods Market", "Groceries", 28, 96, 1, 3, "groceries"),
            new Purchase("Trader Joe's", "Groceries", 24, 78, 1, 2, "groceries"),
            new Purchase("Chipotle", "Dining", 11, 18, 2, 4, "bowl"),
            new Purchase("Torchy's Tacos", "Dining", 14, 32, 1, 3, "tacos"),
            new Purchase("Home Slice Pizza", "Dining", 18, 46, 1, 2, "pizza night"),
            new Purchase("Starbucks", "Dining", 5, 9, 3, 6, "coffee"),
            new Purchase("Sweetgreen", "Dining", 13, 22, 1, 2, "salad"),
            new Purchase("Uchi", "Dining", 68, 140, 0, 1, "dinner"),
            new Purchase("Uber", "Transport", 9, 34, 2, 5, "ride"),
            new Purchase("Lyft", "Transport", 11, 29, 1, 3, "ride"),
            new Purchase("Shell", "Transport", 38, 62, 1, 2, "fuel"),
            new Purchase("CapMetro", "Transport", 12, 24, 0, 2, "transit pass"),
            new Purchase("Amazon", "Shopping", 16, 86, 1, 3, "household order"),
            new Purchase("Target", "Shopping", 22, 74, 1, 2, "household run"),
            new Purchase("Uniqlo", "Shopping", 29, 90, 0, 1, "clothes"),
            new Purchase("Alamo Drafthouse", "Entertainment", 18, 42, 0, 2, "movie"),
            new Purchase("CVS Pharmacy", "Healthcare", 8, 36, 0, 1, "pharmacy"));

    private static final List<String> PII_FRAGMENTS = List.of(
            " card 4111 1111 1111 1111",
            " reach alex.chen@example.com",
            " phone (512) 555-0148",
            " ssn 219-09-1847",
            " routing 021000021",
            " acct 004281119034");

    public List<DraftTransaction> generate(int months) {
        if (months < 1 || months > 12) {
            throw new IllegalArgumentException("months must be between 1 and 12");
        }
        Random random = new Random(SEED);
        List<DraftTransaction> drafts = new ArrayList<>();
        for (int i = 0; i < months; i++) {
            YearMonth month = YearMonth.of(YEAR, i + 1);
            drafts.add(fixed(month.atDay(1), "Oak & Elm Property", "Rent", -1850, "monthly lease", CHECKING, "4821"));
            drafts.add(fixed(month.atDay(3), "Austin Energy", "Utilities", -90 - random.nextInt(50), "electric bill", CHECKING, "4821"));
            drafts.add(fixed(month.atDay(5), "Bluebonnet Fiber", "Utilities", -70, "internet", CHECKING, "4821"));
            drafts.add(fixed(month.atDay(7), "Austin Water Utility", "Utilities", -32 - random.nextInt(18), "water bill", CHECKING, "4821"));
            drafts.add(fixed(month.atDay(1), "Northwind Labs", "Income", 3240.18, "paycheck", CHECKING, "4821"));
            drafts.add(fixed(month.atDay(15), "Northwind Labs", "Income", 3240.18, "paycheck", CHECKING, "4821"));
            drafts.add(fixed(month.atDay(2), "Netflix", "Subscriptions", -15.49, "streaming", CARD, "2290"));
            drafts.add(fixed(month.atDay(2), "Spotify", "Subscriptions", -11.99, "streaming", CARD, "2290"));
            drafts.add(fixed(month.atEndOfMonth(), "iCloud", "Subscriptions", -2.99, "storage", CARD, "2290"));
            drafts.add(fixed(month.atDay(9), "The New York Times", "Subscriptions", -17, "news subscription", CARD, "2290"));
            drafts.add(fixed(month.atDay(4), "Planet Fitness", "Subscriptions", -24.99, "membership", CHECKING, "4821"));
            for (Purchase purchase : RECURRING) {
                int count = purchase.minCount() + (purchase.maxCount() == purchase.minCount()
                        ? 0
                        : random.nextInt(purchase.maxCount() - purchase.minCount() + 1));
                for (int n = 0; n < count; n++) {
                    int day = 1 + random.nextInt(month.lengthOfMonth());
                    double amount = purchase.min() + random.nextDouble() * (purchase.max() - purchase.min());
                    drafts.add(fixed(month.atDay(day), purchase.merchant(), purchase.category(), -amount, purchase.memo(), CARD, "2290"));
                }
            }
            if (random.nextDouble() < 0.45) {
                drafts.add(fixed(month.atDay(8 + random.nextInt(18)), "REI", "Shopping", -(40 + random.nextInt(110)), "outdoor gear", CARD, "2290"));
            }
            if (i == 0) {
                drafts.add(fixed(month.atDay(20), "Bluebonnet Mutual", "Healthcare", -640, "annual physical copay plan", CHECKING, "4821"));
            }
        }
        if (months >= 3) {
            addTrip(drafts, LocalDate.of(YEAR, 3, 6), "United Airlines", "Travel", -428.60, "boarding pass to Denver");
            addTrip(drafts, LocalDate.of(YEAR, 3, 6), "Marriott", "Travel", -860.12, "hotel");
            addTrip(drafts, LocalDate.of(YEAR, 3, 8), "Denver Bistro", "Dining", -64.20, "dinner");
        }
        if (months >= 7) {
            addTrip(drafts, LocalDate.of(YEAR, 7, 16), "Delta", "Travel", -386.40, "flight to Seattle");
            addTrip(drafts, LocalDate.of(YEAR, 7, 16), "Airbnb", "Travel", -940.00, "lodging");
        }
        if (months >= 11) {
            addTrip(drafts, LocalDate.of(YEAR, 11, 20), "United Airlines", "Travel", -512.77, "flight to New York");
            addTrip(drafts, LocalDate.of(YEAR, 11, 21), "Marriott", "Travel", -704.33, "hotel");
        }
        if (months == 12) {
            drafts.add(fixed(LocalDate.of(YEAR, 12, 20), "Northwind Labs", "Income", 1500, "year-end bonus", CHECKING, "4821"));
        }
        List<DraftTransaction> sprinkled = new ArrayList<>(drafts.size());
        for (int i = 0; i < drafts.size(); i++) {
            DraftTransaction draft = drafts.get(i);
            if (i > 0 && i % 17 == 0) {
                String fragment = PII_FRAGMENTS.get((i / 17 - 1) % PII_FRAGMENTS.size());
                String accountNumber = fragment.contains("4111") ? "4111111111111111" : draft.rawAccountNumber();
                sprinkled.add(new DraftTransaction(
                        draft.postedAt(),
                        draft.merchant(),
                        draft.category(),
                        draft.amount(),
                        draft.description() + fragment,
                        draft.accountName(),
                        draft.accountLast4(),
                        accountNumber));
            } else {
                sprinkled.add(draft);
            }
        }
        return List.copyOf(sprinkled);
    }

    private static void addTrip(List<DraftTransaction> drafts, LocalDate date, String merchant, String category,
                                double amount, String memo) {
        drafts.add(fixed(date, merchant, category, amount, memo, CARD, "2290"));
    }

    private static DraftTransaction fixed(LocalDate date, String merchant, String category, double amount,
                                          String memo, String accountName, String last4) {
        return new DraftTransaction(date, merchant, category, Money.of(amount), memo, accountName, last4, null);
    }
}
