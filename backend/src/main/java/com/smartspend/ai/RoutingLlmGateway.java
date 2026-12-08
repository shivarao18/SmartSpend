package com.smartspend.ai;

import java.util.List;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

@Component
public class RoutingLlmGateway implements LlmGateway {

    private final TextEmbedder embedder;
    private final ObjectProvider<ChatModel> chatModels;
    private final ObjectProvider<List<ToolCallback>> toolCallbacks;

    public RoutingLlmGateway(TextEmbedder embedder, ObjectProvider<ChatModel> chatModels,
                             ObjectProvider<List<ToolCallback>> toolCallbacks) {
        this.embedder = embedder;
        this.chatModels = chatModels;
        this.toolCallbacks = toolCallbacks;
    }

    @Override
    public float[] embed(String text) {
        return embedder.embed(text);
    }

    @Override
    public List<float[]> embedAll(List<String> texts) {
        return embedder.embedAll(texts);
    }

    @Override
    public String complete(String systemPrompt, String userMessage) {
        ChatModel chatModel = chatModels.getIfAvailable();
        if (chatModel == null) {
            throw new IllegalStateException(
                    "Chat completion needs SMARTSPEND_AI_MODE=openai and OPENAI_API_KEY. Offline mode answers from SQL tools.");
        }
        ChatClient.ChatClientRequestSpec spec = ChatClient.create(chatModel)
                .prompt()
                .system(systemPrompt)
                .user(userMessage);
        List<ToolCallback> tools = toolCallbacks.getIfAvailable();
        if (tools != null && !tools.isEmpty()) {
            spec = spec.toolCallbacks(tools);
        }
        String content = spec.call().content();
        return content == null ? "" : content;
    }
}
