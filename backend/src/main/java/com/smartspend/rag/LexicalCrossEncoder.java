package com.smartspend.rag;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Joint query-document scorer used when the ONNX cross-encoder cannot load.
 * The weights are fixed (coverage 2.2, bigram overlap 1.4). They were not fit on the eval set.
 */
public final class LexicalCrossEncoder implements CrossEncoder {

    public static final String NAME = "lexical-cross-encoder";
    private static final Pattern TOKEN = Pattern.compile("[a-z0-9]+");

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public double score(String query, String document) {
        List<String> queryTokens = tokens(query);
        List<String> documentTokens = tokens(document);
        if (queryTokens.isEmpty() || documentTokens.isEmpty()) {
            return 0;
        }
        Set<String> querySet = new HashSet<>(queryTokens);
        Set<String> documentSet = new HashSet<>(documentTokens);
        long overlap = querySet.stream().filter(documentSet::contains).count();
        double coverage = overlap / (double) querySet.size();
        double bigrams = bigramOverlap(queryTokens, documentTokens) / (double) Math.max(1, querySet.size());
        return 2.2 * coverage + 1.4 * bigrams;
    }

    private static int bigramOverlap(List<String> query, List<String> document) {
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < document.size() - 1; i++) {
            seen.add(document.get(i) + " " + document.get(i + 1));
        }
        int hits = 0;
        for (int i = 0; i < query.size() - 1; i++) {
            if (seen.contains(query.get(i) + " " + query.get(i + 1))) {
                hits++;
            }
        }
        return hits;
    }

    private static List<String> tokens(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        Matcher matcher = TOKEN.matcher(text.toLowerCase(Locale.ROOT));
        List<String> tokens = new java.util.ArrayList<>();
        while (matcher.find()) {
            if (matcher.group().length() > 1) {
                tokens.add(matcher.group());
            }
        }
        return tokens;
    }
}
