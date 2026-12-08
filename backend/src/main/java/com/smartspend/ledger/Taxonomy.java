package com.smartspend.ledger;

import java.time.Month;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Shared spending taxonomy. The embedder, the question parser, and CSV import all use these names.
 */
public final class Taxonomy {

    public static final List<String> CATEGORIES = List.of(
            "Dining",
            "Groceries",
            "Transport",
            "Rent",
            "Utilities",
            "Shopping",
            "Entertainment",
            "Healthcare",
            "Travel",
            "Subscriptions",
            "Income");

    private static final Map<String, List<String>> PHRASES = new LinkedHashMap<>();

    static {
        PHRASES.put("Dining", List.of("dining", "restaurant", "restaurants", "eating out", "takeout", "cafe", "coffee"));
        PHRASES.put("Groceries", List.of("groceries", "grocery", "supermarket"));
        PHRASES.put("Transport", List.of("transport", "transportation", "transit", "uber", "lyft", "rideshare", "commute", "gas", "fuel"));
        PHRASES.put("Rent", List.of("rent", "housing", "lease"));
        PHRASES.put("Utilities", List.of("utilities", "utility", "electric", "electricity", "power bill", "water bill", "internet"));
        PHRASES.put("Shopping", List.of("shopping", "retail"));
        PHRASES.put("Entertainment", List.of("entertainment", "movies", "streaming", "concert"));
        PHRASES.put("Healthcare", List.of("healthcare", "health care", "medical", "pharmacy", "doctor"));
        PHRASES.put("Travel", List.of("travel", "flight", "flights", "hotel", "airfare", "vacation"));
        PHRASES.put("Subscriptions", List.of("subscription", "subscriptions", "membership"));
        PHRASES.put("Income", List.of("income", "salary", "paycheck", "payroll", "wages", "earned", "earn"));
    }

    private static final Map<String, Pattern> PATTERNS = new LinkedHashMap<>();

    static {
        PHRASES.forEach((category, phrases) -> phrases.forEach(phrase ->
                PATTERNS.put(category + "|" + phrase, Pattern.compile(
                        "(?<![a-z0-9])" + Pattern.quote(phrase) + "(?![a-z0-9])", Pattern.CASE_INSENSITIVE))));
    }

    private Taxonomy() {
    }

    public static Optional<String> canonicalize(String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        String trimmed = raw.trim();
        for (String category : CATEGORIES) {
            if (category.equalsIgnoreCase(trimmed)) {
                return Optional.of(category);
            }
        }
        String lower = trimmed.toLowerCase(Locale.ROOT);
        for (var entry : PHRASES.entrySet()) {
            if (entry.getValue().stream().anyMatch(phrase -> phrase.equals(lower))) {
                return Optional.of(entry.getKey());
            }
        }
        return Optional.empty();
    }

    public static List<String> categoriesIn(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        List<String> hits = new ArrayList<>();
        for (String category : CATEGORIES) {
            boolean mentioned = PHRASES.get(category).stream()
                    .anyMatch(phrase -> PATTERNS.get(category + "|" + phrase).matcher(text).find());
            if (mentioned) {
                hits.add(category);
            }
        }
        return hits;
    }

    public static String matchCategory(String text) {
        List<String> hits = categoriesIn(text);
        return hits.isEmpty() ? null : hits.get(0);
    }

    public static List<Month> monthsIn(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        List<Month> months = new ArrayList<>();
        for (Month month : Month.values()) {
            if (monthMentioned(text, month)) {
                months.add(month);
            }
        }
        return months;
    }

    public static boolean monthMentioned(String text, Month month) {
        String full = month.name().toLowerCase(Locale.ROOT);
        String shortName = full.substring(0, 3);
        if (month == Month.MAY) {
            return containsToken(text, "May")
                    || Pattern.compile("(?i)(?<![a-z])may\\s+20\\d{2}\\b").matcher(text).find();
        }
        return containsPhrase(text, full) || containsPhrase(text, shortName);
    }

    private static boolean containsToken(String text, String token) {
        return Pattern.compile("(?<![A-Za-z])" + Pattern.quote(token) + "(?![A-Za-z])").matcher(text).find();
    }

    private static boolean containsPhrase(String text, String phrase) {
        return Pattern.compile("(?i)(?<![a-z])" + Pattern.quote(phrase) + "(?![a-z])").matcher(text).find();
    }

    public static int ordinal(String category) {
        int index = CATEGORIES.indexOf(category);
        return index < 0 ? CATEGORIES.size() : index;
    }
}
