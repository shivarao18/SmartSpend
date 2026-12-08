package com.smartspend.ai;

import com.smartspend.config.SmartSpendProperties;
import java.util.List;
import org.springframework.ai.document.MetadataMode;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.openai.OpenAiEmbeddingModel;
import org.springframework.ai.openai.OpenAiEmbeddingOptions;
import org.springframework.ai.openai.api.OpenAiApi;

public class OpenAiTextEmbedder implements TextEmbedder {

    private final EmbeddingModel model;

    public OpenAiTextEmbedder(OpenAiApi api, SmartSpendProperties properties) {
        var openai = properties.getAi().getOpenai();
        OpenAiEmbeddingOptions.Builder options = OpenAiEmbeddingOptions.builder().model(openai.getEmbeddingModel());
        if (openai.getEmbeddingDimensions() != null && openai.getEmbeddingDimensions() > 0) {
            options.dimensions(openai.getEmbeddingDimensions());
        }
        this.model = new OpenAiEmbeddingModel(api, MetadataMode.EMBED, options.build());
    }

    @Override
    public int dimensions() {
        return HashingSemanticEmbedder.DIMENSIONS;
    }

    @Override
    public float[] embed(String text) {
        return check(model.embed(text));
    }

    @Override
    public List<float[]> embedAll(List<String> texts) {
        return model.embed(texts).stream().map(this::check).toList();
    }

    private float[] check(float[] vector) {
        if (vector.length != HashingSemanticEmbedder.DIMENSIONS) {
            throw new IllegalStateException("Expected " + HashingSemanticEmbedder.DIMENSIONS
                    + "-d embeddings but the provider returned " + vector.length
                    + ". Set OPENAI_EMBEDDING_DIMENSIONS=384 for text-embedding-3 models.");
        }
        return vector;
    }
}
