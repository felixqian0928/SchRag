package com.campus.media.ai;

import com.campus.media.config.AppProperties;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 多模态识别客户端：把图片转成 base64 data URI 交给视觉模型，拿到画面描述。
 * 未配置视觉模型时返回 null，由上层退化为"文件名 + 说明 + 人工标签"。
 */
@Component
public class VisionLlmClient {

    private final LlmHttpGateway gateway;
    private final AppProperties properties;

    public VisionLlmClient(LlmHttpGateway gateway, AppProperties properties) {
        this.gateway = gateway;
        this.properties = properties;
    }

    public boolean available() {
        AppProperties.Ai.Vision vision = properties.getAi().getVision();
        return properties.getAi().isEnabled()
                && StringUtils.hasText(vision.getBaseUrl())
                && StringUtils.hasText(vision.getApiKey());
    }

    public String model() {
        return available() ? properties.getAi().getVision().getModel() : "local-heuristic";
    }

    /** 识别结果：成功时 text 有值，失败时 error 是给用户看的原因 */
    public record Description(String text, String error) {
    }

    public Description describe(byte[] bytes, String mimeType, String prompt) {
        if (!available()) {
            return new Description(null, "未配置视觉模型 API Key");
        }
        if (bytes == null || bytes.length == 0) {
            return new Description(null, "文件内容为空，读不到画面");
        }
        AppProperties.Ai.Vision vision = properties.getAi().getVision();
        String dataUri = "data:" + (StringUtils.hasText(mimeType) ? mimeType : "image/jpeg")
                + ";base64," + Base64.getEncoder().encodeToString(bytes);

        Map<String, Object> textPart = new LinkedHashMap<>();
        textPart.put("type", "text");
        textPart.put("text", prompt);
        Map<String, Object> imagePart = new LinkedHashMap<>();
        imagePart.put("type", "image_url");
        imagePart.put("image_url", Map.of("url", dataUri));

        List<Map<String, Object>> messages = List.of(
                Map.of("role", "system", "content", "你是校园媒体中心的素材标注助手，回答简洁、只用中文。"),
                Map.of("role", "user", "content", List.of(textPart, imagePart)));
        LlmHttpGateway.ChatResult result = gateway.chatForResult(
                vision.getBaseUrl(), vision.getApiKey(), vision.getModel(), messages);
        return new Description(result.content(), result.error());
    }
}
