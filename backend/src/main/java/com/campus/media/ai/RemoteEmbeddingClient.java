package com.campus.media.ai;

import com.campus.media.config.AppProperties;
import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * 远端 embedding（OpenAI 兼容 /embeddings 接口，如通义 text-embedding-v3、BGE-M3）。
 * 调用失败时退化为本地哈希向量，保证检索链路始终可用。
 */
public class RemoteEmbeddingClient implements EmbeddingClient {

    private static final Logger log = LoggerFactory.getLogger(RemoteEmbeddingClient.class);

    private final AppProperties properties;
    private final LocalHashingEmbeddingClient fallback;

    public RemoteEmbeddingClient(AppProperties properties, LocalHashingEmbeddingClient fallback) {
        this.properties = properties;
        this.fallback = fallback;
    }

    @Override
    public float[] embed(String text) {
        AppProperties.Ai.Embedding config = properties.getAi().getEmbedding();
        if (!StringUtils.hasText(config.getBaseUrl()) || !StringUtils.hasText(config.getApiKey())) {
            return fallback.embed(text);
        }
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(10));
        factory.setReadTimeout(Duration.ofSeconds(30));
        RestClient restClient = RestClient.builder()
                .baseUrl(config.getBaseUrl())
                .requestFactory(factory)
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + config.getApiKey())
                .build();
        try {
            JsonNode node = restClient.post()
                    .uri("/embeddings")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("model", config.getModel(), "input", List.of(text == null ? "" : text)))
                    .retrieve()
                    .body(JsonNode.class);
            JsonNode embedding = node == null ? null : node.path("data").path(0).path("embedding");
            if (embedding == null || !embedding.isArray() || embedding.isEmpty()) {
                return fallback.embed(text);
            }
            float[] vector = new float[embedding.size()];
            for (int i = 0; i < embedding.size(); i++) {
                vector[i] = (float) embedding.get(i).asDouble();
            }
            return vector;
        } catch (Exception ex) {
            log.warn("embedding 接口调用失败，退化为本地哈希向量：{}", ex.getMessage());
            return fallback.embed(text);
        }
    }

    @Override
    public int dim() {
        return properties.getAi().getEmbedding().getDim();
    }

    @Override
    public String model() {
        return properties.getAi().getEmbedding().getModel();
    }
}
