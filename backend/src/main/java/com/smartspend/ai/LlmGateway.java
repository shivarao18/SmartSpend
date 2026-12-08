package com.smartspend.ai;

import java.util.List;

/**
 * The only door to embedding and chat completion. {@code PiiRedactionAspect} advises this interface.
 */
public interface LlmGateway {

    float[] embed(String text);

    List<float[]> embedAll(List<String> texts);

    String complete(String systemPrompt, String userMessage);
}
