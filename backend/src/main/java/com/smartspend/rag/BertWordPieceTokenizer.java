package com.smartspend.rag;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * BERT WordPiece pair encoding for the vendored TinyBERT cross-encoder.
 * Sequence layout is [CLS] query [SEP] document [SEP], truncated to {@code maxLength}.
 */
final class BertWordPieceTokenizer {

    private final Map<String, Integer> vocab;
    private final int clsId;
    private final int sepId;
    private final int unkId;
    private final int padId;

    BertWordPieceTokenizer(InputStream tokenizerJson) throws IOException {
        JsonNode root = new ObjectMapper().readTree(tokenizerJson);
        JsonNode vocabNode = root.path("model").path("vocab");
        Map<String, Integer> loaded = new HashMap<>(vocabNode.size() * 2);
        vocabNode.fields().forEachRemaining(entry -> loaded.put(entry.getKey(), entry.getValue().asInt()));
        this.vocab = loaded;
        this.clsId = id("[CLS]", 101);
        this.sepId = id("[SEP]", 102);
        this.unkId = id("[UNK]", 100);
        this.padId = id("[PAD]", 0);
    }

    int padId() {
        return padId;
    }

    Encoded encodePair(String query, String document, int maxLength) {
        List<String> queryTokens = wordPiece(normalize(query));
        List<String> documentTokens = wordPiece(normalize(document));
        int budget = Math.max(2, maxLength - 3);
        while (queryTokens.size() + documentTokens.size() > budget) {
            if (queryTokens.size() > documentTokens.size() && !queryTokens.isEmpty()) {
                queryTokens.remove(queryTokens.size() - 1);
            } else if (!documentTokens.isEmpty()) {
                documentTokens.remove(documentTokens.size() - 1);
            } else {
                queryTokens.remove(queryTokens.size() - 1);
            }
        }
        List<Integer> ids = new ArrayList<>(maxLength);
        List<Integer> types = new ArrayList<>(maxLength);
        ids.add(clsId);
        types.add(0);
        for (String token : queryTokens) {
            ids.add(vocab.getOrDefault(token, unkId));
            types.add(0);
        }
        ids.add(sepId);
        types.add(0);
        for (String token : documentTokens) {
            ids.add(vocab.getOrDefault(token, unkId));
            types.add(1);
        }
        ids.add(sepId);
        types.add(1);
        return new Encoded(ids, types);
    }

    private int id(String token, int fallback) {
        return vocab.getOrDefault(token, fallback);
    }

    private List<String> wordPiece(List<String> words) {
        List<String> pieces = new ArrayList<>();
        for (String word : words) {
            if (word.length() > 100) {
                pieces.add("[UNK]");
                continue;
            }
            int start = 0;
            boolean first = true;
            boolean unknown = false;
            List<String> current = new ArrayList<>();
            while (start < word.length()) {
                int end = word.length();
                String matched = null;
                while (start < end) {
                    String slice = word.substring(start, end);
                    String candidate = first ? slice : "##" + slice;
                    if (vocab.containsKey(candidate)) {
                        matched = candidate;
                        break;
                    }
                    end--;
                }
                if (matched == null) {
                    unknown = true;
                    break;
                }
                current.add(matched);
                start = end;
                first = false;
            }
            if (unknown) {
                pieces.add("[UNK]");
            } else {
                pieces.addAll(current);
            }
        }
        return pieces;
    }

    static List<String> normalize(String text) {
        if (text == null || text.isEmpty()) {
            return List.of();
        }
        StringBuilder cleaned = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == 0 || c == '\uFFFD' || isControl(c)) {
                continue;
            }
            if (isWhitespace(c)) {
                cleaned.append(' ');
            } else {
                cleaned.append(c);
            }
        }
        String lowered = stripAccents(cleaned.toString().toLowerCase(java.util.Locale.ROOT));
        List<String> words = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (int i = 0; i < lowered.length(); i++) {
            char c = lowered.charAt(i);
            if (Character.isWhitespace(c)) {
                if (!current.isEmpty()) {
                    words.add(current.toString());
                    current.setLength(0);
                }
            } else if (isPunctuation(c)) {
                if (!current.isEmpty()) {
                    words.add(current.toString());
                    current.setLength(0);
                }
                words.add(String.valueOf(c));
            } else {
                current.append(c);
            }
        }
        if (!current.isEmpty()) {
            words.add(current.toString());
        }
        return words;
    }

    private static String stripAccents(String text) {
        String decomposed = Normalizer.normalize(text, Normalizer.Form.NFD);
        StringBuilder builder = new StringBuilder(decomposed.length());
        for (int i = 0; i < decomposed.length(); i++) {
            if (Character.getType(decomposed.charAt(i)) != Character.NON_SPACING_MARK) {
                builder.append(decomposed.charAt(i));
            }
        }
        return builder.toString();
    }

    private static boolean isWhitespace(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r' || Character.getType(c) == Character.SPACE_SEPARATOR;
    }

    private static boolean isControl(char c) {
        if (isWhitespace(c)) {
            return false;
        }
        int type = Character.getType(c);
        return type == Character.CONTROL || type == Character.FORMAT;
    }

    private static boolean isPunctuation(char c) {
        int type = Character.getType(c);
        if (type == Character.CONNECTOR_PUNCTUATION
                || type == Character.DASH_PUNCTUATION
                || type == Character.START_PUNCTUATION
                || type == Character.END_PUNCTUATION
                || type == Character.INITIAL_QUOTE_PUNCTUATION
                || type == Character.FINAL_QUOTE_PUNCTUATION
                || type == Character.OTHER_PUNCTUATION) {
            return true;
        }
        return (c >= 33 && c <= 47) || (c >= 58 && c <= 64) || (c >= 91 && c <= 96) || (c >= 123 && c <= 126);
    }

    record Encoded(List<Integer> ids, List<Integer> typeIds) {
    }
}
