package com.smartspend.pii;

import java.util.Map;

public record RedactionResult(String text, Map<PiiType, Integer> counts) {

    public int total() {
        return counts.values().stream().mapToInt(Integer::intValue).sum();
    }

    public static RedactionResult unchanged(String text) {
        return new RedactionResult(text, Map.of());
    }
}
