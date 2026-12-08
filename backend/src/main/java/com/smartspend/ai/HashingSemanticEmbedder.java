package com.smartspend.ai;

import com.smartspend.ledger.Taxonomy;
import java.nio.charset.StandardCharsets;
import java.time.Month;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deterministic 384-d embedder for offline and CI runs.
 * Tokens are feature-hashed, and the spending taxonomy plus calendar months occupy reserved dimensions
 * so paraphrases that share a category still sit near the ledger chunks that describe it.
 */
public class HashingSemanticEmbedder implements TextEmbedder {

    public static final int DIMENSIONS = 384;
    static final int HASH_SPACE = 336;
    private static final float TOKEN_WEIGHT = 1.0f;
    private static final float BIGRAM_WEIGHT = 0.35f;
    private static final float CATEGORY_WEIGHT = 4.0f;
    private static final float MONTH_WEIGHT = 4.0f;
    private static final Pattern TOKEN = Pattern.compile("[a-z0-9]+");
    private static final Set<String> STOP = Set.of(
            "the", "a", "an", "of", "to", "and", "in", "on", "for", "my", "i", "did", "how",
            "much", "what", "was", "were", "from", "with", "at", "it", "that", "this", "is",
            "are", "be", "or", "do", "have", "has", "had", "me", "we", "our", "your");

    @Override
    public int dimensions() {
        return DIMENSIONS;
    }

    @Override
    public float[] embed(String text) {
        float[] vector = new float[DIMENSIONS];
        if (text == null || text.isBlank()) {
            vector[0] = 1f;
            return vector;
        }
        List<String> tokens = tokenize(text);
        for (String token : tokens) {
            accumulate(vector, "tok:" + token, TOKEN_WEIGHT);
        }
        for (int i = 0; i < tokens.size() - 1; i++) {
            accumulate(vector, "bi:" + tokens.get(i) + "_" + tokens.get(i + 1), BIGRAM_WEIGHT);
        }
        for (String category : Taxonomy.categoriesIn(text)) {
            int index = HASH_SPACE + Taxonomy.ordinal(category);
            if (index < 360) {
                vector[index] += CATEGORY_WEIGHT;
            }
        }
        for (Month month : Taxonomy.monthsIn(text)) {
            vector[360 + month.getValue() - 1] += MONTH_WEIGHT;
        }
        normalize(vector);
        return vector;
    }

    private static void accumulate(float[] vector, String feature, float weight) {
        int h1 = fnv(feature, 0x811c9dc5);
        int h2 = fnv(feature, 0x01000193);
        int i1 = Math.floorMod(h1, HASH_SPACE);
        int i2 = Math.floorMod(h2, HASH_SPACE);
        vector[i1] += (h1 & 1) == 0 ? weight : -weight;
        if (i2 != i1) {
            float half = weight * 0.5f;
            vector[i2] += (h2 & 1) == 0 ? half : -half;
        }
    }

    static List<String> tokenize(String text) {
        Matcher matcher = TOKEN.matcher(text.toLowerCase(Locale.ROOT));
        List<String> tokens = new ArrayList<>();
        while (matcher.find()) {
            String token = matcher.group();
            if (STOP.contains(token)) {
                continue;
            }
            if (token.chars().allMatch(Character::isDigit) && token.length() != 4) {
                continue;
            }
            tokens.add(token);
        }
        return tokens;
    }

    private static int fnv(String value, int seed) {
        int hash = seed;
        for (byte b : value.getBytes(StandardCharsets.UTF_8)) {
            hash ^= b & 0xff;
            hash *= 16777619;
        }
        return hash;
    }

    private static void normalize(float[] vector) {
        double norm = 0;
        for (float value : vector) {
            norm += (double) value * value;
        }
        if (norm == 0) {
            vector[0] = 1f;
            return;
        }
        float inverse = (float) (1.0 / Math.sqrt(norm));
        for (int i = 0; i < vector.length; i++) {
            vector[i] *= inverse;
        }
    }
}
