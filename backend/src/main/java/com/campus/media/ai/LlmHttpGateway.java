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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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

    /**
     * 调用结果：成功时 content 有值，失败时 error 是给用户看的短原因（网络不通、Key 无效、图片不合规等）。
     */
    public record ChatResult(String content, String error) {
        public boolean ok() {
            return StringUtils.hasText(content);
        }
    }

    public String chat(String baseUrl, String apiKey, String model, List<Map<String, Object>> messages) {
        return chatForResult(baseUrl, apiKey, model, messages).content();
    }

    public ChatResult chatForResult(String baseUrl, String apiKey, String model,
                                    List<Map<String, Object>> messages) {
        if (!properties.getAi().isEnabled() || !StringUtils.hasText(baseUrl) || !StringUtils.hasText(apiKey)) {
            return new ChatResult(null, "未配置 API Key");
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
                return new ChatResult(null, "模型没有返回内容");
            }
            String content = node.path("choices").path(0).path("message").path("content").asText(null);
            return StringUtils.hasText(content)
                    ? new ChatResult(content.trim(), null)
                    : new ChatResult(null, "模型返回内容为空");
        } catch (Exception ex) {
            log.warn("大模型调用失败（{}），已降级为本地规则/模板：{}", model, ex.getMessage());
            return new ChatResult(null, readableError(ex.getMessage()));
        }
    }

    /**
     * 把一长串 HTTP 异常（带 JSON body）压缩成一句人能看懂的原因，直接显示在界面上。
     * 常见的几类：网络不通、Key 失效、模型下线、图片不合规，这里都给出中文说法。
     */
    static String readableError(String raw) {
        if (!StringUtils.hasText(raw)) {
            return "调用失败（无详细原因）";
        }
        String text = raw;
        Matcher matcher = Pattern.compile("\"message\"\\s*:\\s*\"([^\"]+)\"").matcher(raw);
        if (matcher.find()) {
            text = matcher.group(1);
        }
        text = text.replaceFirst("^<\\d+>\\s*", "")
                .replace("\\n", " ")
                .replace("\\\"", "\"")
                .trim();

        String lower = text.toLowerCase();
        if (lower.contains("timed out") || lower.contains("timeout")) {
            return "请求超时，连不上模型服务（检查本机网络或代理）";
        }
        if (lower.contains("handshake") || lower.contains("connection reset")) {
            return "网络握手失败，容器出不了网（检查防火墙/代理）";
        }
        if (lower.contains("invalid_api_key") || lower.contains("incorrect api key")
                || text.contains("401") || lower.contains("unauthorized")) {
            return "API Key 无效或已过期";
        }
        if (text.contains("403") || lower.contains("access denied")) {
            return "没有该模型的访问权限，或账号未开通";
        }
        if (lower.contains("model_not_found") || lower.contains("model not exist")
                || lower.contains("does not exist")) {
            return "模型不存在或已下线，请在 .env 里换模型名";
        }
        if (text.contains("429") || lower.contains("rate limit") || lower.contains("throttl")) {
            return "调用太频繁被限流，稍后再试";
        }
        if (lower.contains("length and width") || (lower.contains("width") && lower.contains("height"))) {
            return "图片宽高不满足模型要求（宽高都要大于 10 像素）";
        }
        if (lower.contains("unsupported image") || lower.contains("invalid image")
                || lower.contains("image format")) {
            return "图片格式不被模型接受（HEIC/损坏文件常见）";
        }
        return trimShort(text, 160);
    }

    private static String trimShort(String text, int max) {
        String value = text.replaceAll("\\s+", " ").trim();
        return value.length() <= max ? value : value.substring(0, max) + "…";
    }

    public boolean enabled() {
        return properties.getAi().isEnabled();
    }
}
