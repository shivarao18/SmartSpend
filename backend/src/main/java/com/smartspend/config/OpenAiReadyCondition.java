package com.smartspend.config;

import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.core.type.AnnotatedTypeMetadata;
import org.springframework.util.StringUtils;

public class OpenAiReadyCondition implements Condition {

    @Override
    public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
        String mode = context.getEnvironment().getProperty("smartspend.ai.mode", "offline");
        String apiKey = context.getEnvironment().getProperty("smartspend.ai.openai.api-key", "");
        return "openai".equalsIgnoreCase(mode) && StringUtils.hasText(apiKey);
    }
}
