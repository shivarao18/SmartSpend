package com.smartspend.config;

import com.smartspend.agent.OpenAiFinanceAgent;
import com.smartspend.agent.SpendTools;
import com.smartspend.ai.HashingSemanticEmbedder;
import com.smartspend.ai.LlmGateway;
import com.smartspend.ai.OpenAiTextEmbedder;
import com.smartspend.ai.TextEmbedder;
import com.smartspend.ledger.TransactionRepository;
import com.smartspend.pii.PiiRedactor;
import com.smartspend.rag.RetrievalService;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.function.FunctionToolCallback;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

@Configuration
public class AiConfig {

    private static final Logger log = LoggerFactory.getLogger(AiConfig.class);

    @Bean
    @Conditional(OpenAiReadyCondition.class)
    OpenAiApi openAiApi(SmartSpendProperties properties) {
        var openai = properties.getAi().getOpenai();
        return OpenAiApi.builder()
                .baseUrl(openai.getBaseUrl())
                .apiKey(openai.getApiKey())
                .build();
    }

    @Bean
    @Conditional(OpenAiReadyCondition.class)
    ChatModel openAiChatModel(OpenAiApi openAiApi, SmartSpendProperties properties) {
        return OpenAiChatModel.builder()
                .openAiApi(openAiApi)
                .defaultOptions(OpenAiChatOptions.builder()
                        .model(properties.getAi().getOpenai().getChatModel())
                        .temperature(0.0)
                        .build())
                .build();
    }

    @Bean
    TextEmbedder textEmbedder(SmartSpendProperties properties, ObjectProvider<OpenAiApi> openAiApi) {
        if (properties.openaiReady()) {
            log.info("Embedding with OpenAI-compatible model {} at {}",
                    properties.getAi().getOpenai().getEmbeddingModel(),
                    properties.getAi().getOpenai().getBaseUrl());
            return new OpenAiTextEmbedder(openAiApi.getObject(), properties);
        }
        if ("openai".equalsIgnoreCase(properties.getAi().getMode())) {
            log.warn("SMARTSPEND_AI_MODE=openai but OPENAI_API_KEY is empty. Using the offline embedder.");
        } else {
            log.info("Embedding with the offline hashing semantic model ({} dimensions)", HashingSemanticEmbedder.DIMENSIONS);
        }
        return new HashingSemanticEmbedder();
    }

    @Bean
    List<ToolCallback> spendToolCallbacks(SpendTools tools) {
        return List.of(
                FunctionToolCallback.builder("compareSpending", tools::compareSpending)
                        .description("Compare spending or income between two inclusive date ranges. Optional category and merchant filters.")
                        .inputType(SpendTools.CompareSpendRequest.class)
                        .build(),
                FunctionToolCallback.builder("aggregateSpending", tools::aggregateSpending)
                        .description("Total spending and income for one inclusive date range. Optional category and merchant filters.")
                        .inputType(SpendTools.AggregateSpendRequest.class)
                        .build(),
                FunctionToolCallback.builder("topMerchants", tools::topMerchantsTool)
                        .description("Rank merchants by spend for an inclusive date range. Optional category filter.")
                        .inputType(SpendTools.TopMerchantsRequest.class)
                        .build(),
                FunctionToolCallback.builder("topTransactions", tools::topTransactionsTool)
                        .description("Largest individual expenses for an inclusive date range. Optional category filter.")
                        .inputType(SpendTools.TopTransactionsRequest.class)
                        .build(),
                FunctionToolCallback.builder("searchLedger", tools::searchLedger)
                        .description("Semantic search over chunked ledger records. Use this for qualitative questions.")
                        .inputType(SpendTools.SearchLedgerRequest.class)
                        .build());
    }

    @Bean
    @Primary
    @Conditional(OpenAiReadyCondition.class)
    OpenAiFinanceAgent openAiFinanceAgent(LlmGateway gateway, RetrievalService retrieval,
                                          TransactionRepository transactions, PiiRedactor redactor) {
        log.info("Answering questions with Spring AI tool calling");
        return new OpenAiFinanceAgent(gateway, retrieval, transactions, redactor);
    }
}
