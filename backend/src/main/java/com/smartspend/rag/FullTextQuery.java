package com.smartspend.rag;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class FullTextQuery {

    static final int MAX_LEXEMES = 32;

    private static final Pattern TOKEN = Pattern.compile("[a-z0-9]+");
    private static final Set<String> STOP = Set.of(
            "a", "an", "the", "and", "or", "of", "to", "in", "on", "for", "how", "much", "did",
            "do", "my", "me", "i", "was", "were", "what", "is", "are", "with", "from", "at", "it",
            "that", "this", "be", "have", "has", "had", "we", "our", "your");

    private FullTextQuery() {
    }

    public static String orLexemes(String text) {
        if (text == null || text.isBlank()) {
            return "";
        }
        Matcher matcher = TOKEN.matcher(text.toLowerCase(Locale.ROOT));
        LinkedHashSet<String> lexemes = new LinkedHashSet<>();
        while (matcher.find()) {
            String token = matcher.group();
            if (token.length() < 2 || STOP.contains(token)) {
                continue;
            }
            lexemes.add(token);
            if (lexemes.size() == MAX_LEXEMES) {
                break;
            }
        }
        return String.join(" | ", lexemes);
    }
}
