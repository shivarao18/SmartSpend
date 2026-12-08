package com.smartspend.agent;

import com.smartspend.ledger.Taxonomy;
import java.time.LocalDate;
import java.time.Month;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

@Component
public class QuestionParser {

    public enum Kind {
        COMPARE, AGGREGATE, TOP_MERCHANTS, TOP_TRANSACTIONS, SEARCH
    }

    public record DateRange(LocalDate start, LocalDate end) {
    }

    public record ParsedQuestion(Kind kind, String category, String merchant, List<DateRange> ranges) {
    }

    private static final Pattern COMPARE = Pattern.compile("\\b(?:vs\\.?|versus|compare|compared to|compared with|against)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern QUARTER = Pattern.compile("\\bq([1-4])\\b|\\b(first|second|third|fourth)\\s+quarter\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern YEAR = Pattern.compile("\\b(20\\d{2})\\b");
    private static final Pattern MONTH = Pattern.compile(
            "\\b(January|February|March|April|June|July|August|September|October|November|December|january|february|march|april|june|july|august|september|october|november|december|jan|feb|mar|apr|jun|jul|aug|sep|sept|oct|nov|dec)\\b|\\bMay\\b|(?i)\\bmay\\s+(20\\d{2})\\b");

    public ParsedQuestion parse(String question, int defaultYear, List<String> merchants) {
        String text = question == null ? "" : question.trim();
        String lower = text.toLowerCase(Locale.ROOT);
        List<Integer> years = years(text);
        List<DateRange> ranges = ranges(text, years, defaultYear);
        String merchant = matchMerchant(lower, merchants);
        String category = categoryExcludingMerchant(text, merchant);
        boolean compare = COMPARE.matcher(lower).find() && ranges.size() >= 2;
        Kind kind = kind(lower, compare, category);
        if (kind != Kind.SEARCH && kind != Kind.COMPARE && ranges.isEmpty()) {
            int year = years.isEmpty() ? defaultYear : years.get(0);
            ranges = List.of(new DateRange(LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31)));
        }
        if ((lower.contains("subscription") || lower.contains("cancel")) && category == null) {
            category = "Subscriptions";
        }
        return new ParsedQuestion(kind, category, merchant, ranges);
    }

    private static Kind kind(String lower, boolean compare, String category) {
        if (compare) {
            return Kind.COMPARE;
        }
        if (lower.contains("could cancel") || lower.matches(".*\\b(show|list)\\b.*\\bsubscriptions?\\b.*")) {
            return Kind.TOP_MERCHANTS;
        }
        boolean largest = lower.matches(".*\\b(largest|biggest|top)\\b.*");
        if (largest && lower.contains("merchant")) {
            return Kind.TOP_MERCHANTS;
        }
        if (largest && lower.matches(".*\\b(trip|trips|purchase|purchases|transaction|transactions|charge|charges)\\b.*")) {
            return Kind.TOP_TRANSACTIONS;
        }
        if (lower.matches(".*\\b(how much|total|spent|spend|sum|average|earn|earned|income|paid)\\b.*")) {
            return Kind.AGGREGATE;
        }
        if (category != null && lower.matches(".*\\b(show|list)\\b.*")) {
            return Kind.TOP_MERCHANTS;
        }
        return Kind.SEARCH;
    }

    private static String categoryExcludingMerchant(String text, String merchant) {
        if (merchant == null) {
            return Taxonomy.matchCategory(text);
        }
        String stripped = text.replaceAll("(?i)" + Pattern.quote(merchant), " ");
        return Taxonomy.matchCategory(stripped);
    }

    private static String matchMerchant(String lower, List<String> merchants) {
        if (merchants == null) {
            return null;
        }
        return merchants.stream()
                .filter(name -> name.length() >= 3)
                .filter(name -> mentions(lower, name))
                .max((a, b) -> Integer.compare(a.length(), b.length()))
                .orElse(null);
    }

    private static boolean mentions(String lowerQuestion, String merchant) {
        String needle = merchant.toLowerCase(Locale.ROOT);
        return Pattern.compile("(?<![a-z0-9])" + Pattern.quote(needle) + "(?![a-z0-9])").matcher(lowerQuestion).find();
    }

    private static List<DateRange> ranges(String text, List<Integer> years, int defaultYear) {
        List<Integer> quarters = quarters(text);
        if (!quarters.isEmpty()) {
            List<DateRange> ranges = new ArrayList<>();
            for (int i = 0; i < quarters.size(); i++) {
                ranges.add(quarter(yearAt(years, i, defaultYear), quarters.get(i)));
            }
            return ranges;
        }
        List<Month> months = months(text);
        if (months.size() >= 2 && COMPARE.matcher(text).find()) {
            return List.of(
                    month(yearAt(years, 0, defaultYear), months.get(0)),
                    month(yearAt(years, 1, defaultYear), months.get(1)));
        }
        if (!months.isEmpty()) {
            int year = yearAt(years, 0, defaultYear);
            Month first = months.stream().min(Month::compareTo).orElseThrow();
            Month last = months.stream().max(Month::compareTo).orElseThrow();
            return List.of(new DateRange(YearMonth.of(year, first).atDay(1), YearMonth.of(year, last).atEndOfMonth()));
        }
        if (!years.isEmpty() || text.toLowerCase(Locale.ROOT).contains("this year")) {
            int year = years.isEmpty() ? defaultYear : years.get(0);
            return List.of(new DateRange(LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31)));
        }
        return List.of();
    }

    private static List<Month> months(String text) {
        Matcher matcher = MONTH.matcher(text);
        List<Month> months = new ArrayList<>();
        while (matcher.find()) {
            String token = matcher.group().toLowerCase(Locale.ROOT).split("\\s+")[0];
            months.add(monthToken(token));
        }
        return months;
    }

    private static Month monthToken(String token) {
        return switch (token) {
            case "january", "jan" -> Month.JANUARY;
            case "february", "feb" -> Month.FEBRUARY;
            case "march", "mar" -> Month.MARCH;
            case "april", "apr" -> Month.APRIL;
            case "may" -> Month.MAY;
            case "june", "jun" -> Month.JUNE;
            case "july", "jul" -> Month.JULY;
            case "august", "aug" -> Month.AUGUST;
            case "september", "sep", "sept" -> Month.SEPTEMBER;
            case "october", "oct" -> Month.OCTOBER;
            case "november", "nov" -> Month.NOVEMBER;
            case "december", "dec" -> Month.DECEMBER;
            default -> throw new IllegalArgumentException(token);
        };
    }

    private static List<Integer> quarters(String text) {
        Matcher matcher = QUARTER.matcher(text);
        List<Integer> quarters = new ArrayList<>();
        while (matcher.find()) {
            if (matcher.group(1) != null) {
                quarters.add(Integer.parseInt(matcher.group(1)));
            } else {
                quarters.add(switch (matcher.group(2).toLowerCase(Locale.ROOT)) {
                    case "first" -> 1;
                    case "second" -> 2;
                    case "third" -> 3;
                    default -> 4;
                });
            }
        }
        return quarters;
    }

    private static List<Integer> years(String text) {
        Matcher matcher = YEAR.matcher(text);
        List<Integer> years = new ArrayList<>();
        while (matcher.find()) {
            years.add(Integer.parseInt(matcher.group(1)));
        }
        return years;
    }

    private static int yearAt(List<Integer> years, int index, int fallback) {
        if (years.isEmpty()) {
            return fallback;
        }
        if (years.size() == 1) {
            return years.get(0);
        }
        return index < years.size() ? years.get(index) : years.get(years.size() - 1);
    }

    private static DateRange month(int year, Month month) {
        YearMonth yearMonth = YearMonth.of(year, month);
        return new DateRange(yearMonth.atDay(1), yearMonth.atEndOfMonth());
    }

    private static DateRange quarter(int year, int quarter) {
        int startMonth = (quarter - 1) * 3 + 1;
        LocalDate start = LocalDate.of(year, startMonth, 1);
        return new DateRange(start, start.plusMonths(3).minusDays(1));
    }
}
