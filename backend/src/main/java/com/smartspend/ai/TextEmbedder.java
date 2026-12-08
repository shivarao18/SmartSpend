package com.smartspend.ai;

import java.util.List;

public interface TextEmbedder {

    int dimensions();

    float[] embed(String text);

    default List<float[]> embedAll(List<String> texts) {
        return texts.stream().map(this::embed).toList();
    }
}
