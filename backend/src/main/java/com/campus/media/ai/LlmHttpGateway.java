package com.campus.media.ai;

import com.campus.media.config.AppProperties;
import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * OpenAI 兼容协议的最小客户端（DeepSeek / 通义千问 / Ollama 均适用）。
 * 任何异常都降级为返回 null，交由上层走本地规则/模板兜底，保证业务流程不被 AI 阻断。
 */
@Component
public class LlmHttpGateway {

    private static final Logger log = LoggerFactory.getLogger(LlmHttpGateway.class);

    private final AppProperties properties;

    public LlmHttpGateway(AppProperties properties) {
        this.properties = properties;
    }

    public String chat(String baseUrl, String apiKey, String model, List<Map<String, Object>> messages) {
        if (!properties.getAi().isEnabled() || !StringUtils.hasText(baseUrl) || !StringUtils.hasText(apiKey)) {
            return null;
        }
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(10));
        factory.setReadTimeout(Duration.ofSeconds(Math.max(15, properties.getAi().getTimeoutSeconds())));
        RestClient restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(factory)
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey)
                .build();

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", model);
        body.put("messages", messages);
        body.put("temperature", 0.5);
        body.put("stream", false);
        try {
            JsonNode node = restClient.post()
                    .uri("/chat/completions")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(JsonNode.class);
            if (node == null) {
                return null;
            }
            String content = node.path("choices").path(0).path("message").path("content").asText(null);
            return StringUtils.hasText(content) ? content.trim() : null;
        } catch (Exception ex) {
            log.warn("大模型调用失败（{}），已降级为本地规则/模板：{}", model, ex.getMessage());
            return null;
        }
    }

    public boolean enabled() {
        return properties.getAi().isEnabled();
    }
}
