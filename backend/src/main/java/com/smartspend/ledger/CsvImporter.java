package com.smartspend.ledger;

import com.smartspend.ledger.LedgerModels.DraftTransaction;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.StringReader;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class CsvImporter {

    private static final List<DateTimeFormatter> DATES = List.of(
            DateTimeFormatter.ISO_LOCAL_DATE,
            DateTimeFormatter.ofPattern("M/d/uuuu"),
            DateTimeFormatter.ofPattern("M/d/uu"));

    public List<DraftTransaction> parse(String csv) {
        if (csv == null || csv.isBlank()) {
            throw new IllegalArgumentException("CSV file is empty");
        }
        String normalized = csv.charAt(0) == '\uFEFF' ? csv.substring(1) : csv;
        List<List<String>> rows = parseRows(normalized);
        if (rows.size() < 2) {
            throw new IllegalArgumentException("CSV needs a header row and at least one transaction");
        }
        Map<String, Integer> header = indexHeader(rows.get(0));
        require(header, "date");
        require(header, "merchant");
        require(header, "amount");
        List<DraftTransaction> drafts = new ArrayList<>();
        for (int i = 1; i < rows.size(); i++) {
            List<String> row = rows.get(i);
            if (row.stream().allMatch(String::isBlank)) {
                continue;
            }
            drafts.add(toDraft(row, header, i + 1));
        }
        if (drafts.isEmpty()) {
            throw new IllegalArgumentException("CSV does not contain any transactions");
        }
        if (drafts.size() > 50_000) {
            throw new IllegalArgumentException("CSV has more than 50,000 rows");
        }
        return drafts;
    }

    private DraftTransaction toDraft(List<String> row, Map<String, Integer> header, int line) {
        String dateRaw = cell(row, header, "date");
        String merchant = cell(row, header, "merchant");
        String amountRaw = cell(row, header, "amount");
        if (merchant.isBlank()) {
            throw new IllegalArgumentException("Line " + line + " is missing a merchant");
        }
        String categoryRaw = cell(row, header, "category");
        String category = Taxonomy.canonicalize(categoryRaw).orElseGet(() -> title(categoryRaw.isBlank() ? "Other" : categoryRaw));
        String description = cell(row, header, "description");
        if (description.isBlank()) {
            description = merchant;
        }
        String accountName = cell(row, header, "account_name");
        if (accountName.isBlank()) {
            accountName = cell(row, header, "account");
        }
        if (accountName.isBlank()) {
            accountName = "Imported account";
        }
        String accountNumber = firstPresent(row, header, "account_number", "card_number", "pan");
        return new DraftTransaction(
                parseDate(dateRaw, line),
                merchant.trim(),
                category,
                parseAmount(amountRaw, line),
                description.trim(),
                accountName.trim(),
                null,
                accountNumber == null || accountNumber.isBlank() ? null : accountNumber.trim());
    }

    private static LocalDate parseDate(String raw, int line) {
        String value = raw.trim();
        for (DateTimeFormatter formatter : DATES) {
            try {
                return LocalDate.parse(value, formatter);
            } catch (DateTimeParseException ignored) {
                // try the next pattern
            }
        }
        throw new IllegalArgumentException("Line " + line + " has an unreadable date: " + raw);
    }

    private static BigDecimal parseAmount(String raw, int line) {
        String value = raw.trim();
        if (value.isEmpty()) {
            throw new IllegalArgumentException("Line " + line + " is missing an amount");
        }
        boolean negative = value.startsWith("(") && value.endsWith(")");
        value = value.replace("(", "").replace(")", "").replace("$", "").replace(",", "").trim();
        try {
            BigDecimal amount = new BigDecimal(value);
            if (negative) {
                amount = amount.negate();
            }
            return Money.scale(amount);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Line " + line + " has an unreadable amount: " + raw);
        }
    }

    private static Map<String, Integer> indexHeader(List<String> header) {
        Map<String, Integer> index = new LinkedHashMap<>();
        for (int i = 0; i < header.size(); i++) {
            index.put(header.get(i).trim().toLowerCase(Locale.ROOT).replace(' ', '_'), i);
        }
        return index;
    }

    private static void require(Map<String, Integer> header, String name) {
        if (!header.containsKey(name)) {
            throw new IllegalArgumentException("CSV is missing a " + name + " column");
        }
    }

    private static String cell(List<String> row, Map<String, Integer> header, String name) {
        Integer index = header.get(name);
        if (index == null || index >= row.size()) {
            return "";
        }
        return row.get(index);
    }

    private static String firstPresent(List<String> row, Map<String, Integer> header, String... names) {
        for (String name : names) {
            String value = cell(row, header, name);
            if (!value.isBlank()) {
                return value;
            }
        }
        return null;
    }

    private static String title(String raw) {
        String lower = raw.trim().toLowerCase(Locale.ROOT);
        if (lower.isEmpty()) {
            return "Other";
        }
        return Character.toUpperCase(lower.charAt(0)) + lower.substring(1);
    }

    static List<List<String>> parseRows(String csv) {
        List<List<String>> rows = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new StringReader(csv))) {
            String line;
            StringBuilder current = new StringBuilder();
            while ((line = reader.readLine()) != null) {
                if (!current.isEmpty()) {
                    current.append('\n');
                }
                current.append(line);
                if (quotesBalanced(current)) {
                    rows.add(parseLine(current.toString()));
                    current.setLength(0);
                }
            }
            if (!current.isEmpty()) {
                rows.add(parseLine(current.toString()));
            }
        } catch (IOException ex) {
            throw new IllegalArgumentException("Could not read CSV");
        }
        return rows;
    }

    private static boolean quotesBalanced(CharSequence text) {
        boolean inQuotes = false;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '"') {
                if (inQuotes && i + 1 < text.length() && text.charAt(i + 1) == '"') {
                    i++;
                } else {
                    inQuotes = !inQuotes;
                }
            }
        }
        return !inQuotes;
    }

    private static List<String> parseLine(String line) {
        List<String> cells = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < line.length() && line.charAt(i + 1) == '"') {
                        cell.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    cell.append(c);
                }
            } else if (c == '"') {
                inQuotes = true;
            } else if (c == ',') {
                cells.add(cell.toString());
                cell.setLength(0);
            } else {
                cell.append(c);
            }
        }
        cells.add(cell.toString());
        return cells;
    }
}
