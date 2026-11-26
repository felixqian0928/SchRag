package com.campus.media.ai;

import com.campus.media.config.AppProperties;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Map;

@Component
public class TextLlmClient {

    private final LlmHttpGateway gateway;
    private final AppProperties properties;

    public TextLlmClient(LlmHttpGateway gateway, AppProperties properties) {
        this.gateway = gateway;
        this.properties = properties;
    }

    public boolean available() {
        AppProperties.Ai ai = properties.getAi();
        return ai.isEnabled() && StringUtils.hasText(ai.getBaseUrl()) && StringUtils.hasText(ai.getApiKey());
    }

    public String model() {
        return available() ? properties.getAi().getChatModel() : "local-rule";
    }

    public String chat(String systemPrompt, String userPrompt) {
        if (!available()) {
            return null;
        }
        List<Map<String, Object>> messages = List.of(
                Map.of("role", "system", "content", systemPrompt),
                Map.of("role", "user", "content", userPrompt));
        return gateway.chat(properties.getAi().getBaseUrl(), properties.getAi().getApiKey(),
                properties.getAi().getChatModel(), messages);
    }
}
