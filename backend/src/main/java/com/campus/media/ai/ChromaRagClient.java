package com.campus.media.ai;

import com.campus.media.config.AppProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Python RAG 微服务（FastAPI + LangChain + Chroma）的 HTTP 客户端。
 * 服务不可用时调用方会退回数据库向量表，这里只负责"说清楚能不能用"。
 */
@Service
public class ChromaRagClient {

    private static final Logger log = LoggerFactory.getLogger(ChromaRagClient.class);
    private static final long RETRY_MILLIS = 15_000L;
    private static final long HEALTHY_MILLIS = 15_000L;

    private final ObjectMapper mapper;
    private final HttpClient http;
    private final String baseUrl;
    private final Duration timeout;
    private final boolean enabled;
    private volatile long retryAfter = 0L;
    private volatile long healthyUntil = 0L;

    public ChromaRagClient(AppProperties properties, ObjectMapper mapper) {
        AppProperties.Ai.Rag rag = properties.getAi().getRag();
        this.mapper = mapper;
        this.baseUrl = rag.getBaseUrl() == null ? "http://127.0.0.1:8000" : rag.getBaseUrl().replaceAll("/+$", "");
        this.timeout = Duration.ofSeconds(Math.max(2, rag.getTimeoutSeconds()));
        this.enabled = "chroma".equalsIgnoreCase(rag.getProvider());
        // 显式使用 HTTP/1.1：默认的 h2c 升级会让 uvicorn 侧读不到请求体
        this.http = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(2))
                .build();
    }

    public boolean enabled() {
        return enabled;
    }

    public boolean available() {
        if (!enabled || System.currentTimeMillis() < retryAfter) {
            return false;
        }
        if (System.currentTimeMillis() < healthyUntil) {
            return true;
        }
        try {
            JsonNode health = get("/health");
            if (health != null && "ok".equals(health.path("status").asText())) {
                healthyUntil = System.currentTimeMillis() + HEALTHY_MILLIS;
                return true;
            }
            return false;
        } catch (Exception ex) {
            retryAfter = System.currentTimeMillis() + RETRY_MILLIS;
            log.debug("RAG 服务不可用，检索回退数据库向量表：{}", ex.getMessage());
            return false;
        }
    }

    public int upsert(String bizType, Long bizId, Long activityId, String content) {
        ObjectNode body = mapper.createObjectNode();
        body.put("bizType", bizType);
        body.put("bizId", bizId);
        if (activityId != null) {
            body.put("activityId", activityId);
        }
        body.put("content", content == null ? "" : content);
        JsonNode response = post("/index/upsert", body);
        return response == null ? 0 : response.path("chunks").asInt(0);
    }

    public void delete(String bizType, Long bizId) {
        ObjectNode body = mapper.createObjectNode();
        body.put("bizType", bizType);
        body.put("bizId", bizId);
        post("/index/delete", body);
    }

    public List<VectorStore.Hit> search(String query, VectorStore.Scope scope, int topK) {
        ObjectNode body = mapper.createObjectNode();
        body.put("query", query == null ? "" : query);
        Long activityId = scope == null ? null : scope.activityId();
        String bizType = scope == null ? null : scope.bizType();
        if (activityId != null) {
            body.put("activityId", activityId);
        }
        if (bizType != null) {
            body.put("bizType", bizType);
        }
        body.put("topK", topK);
        JsonNode response = post("/search", body);
        if (response == null) {
            return List.of();
        }
        List<VectorStore.Hit> hits = new ArrayList<>();
        for (JsonNode hit : response.path("hits")) {
            hits.add(new VectorStore.Hit(
                    hit.path("bizType").asText(),
                    hit.path("bizId").asLong(),
                    hit.hasNonNull("activityId") ? hit.path("activityId").asLong() : null,
                    hit.path("content").asText(),
                    hit.path("score").asDouble()));
        }
        return hits;
    }

    private JsonNode get(String path) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + path))
                .timeout(timeout)
                .GET()
                .build();
        return send(request);
    }

    private JsonNode post(String path, JsonNode body) {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + path))
                    .timeout(timeout)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body), StandardCharsets.UTF_8))
                    .build();
            return send(request);
        } catch (Exception ex) {
            log.warn("调用 RAG 服务失败 {}：{}", path, ex.getMessage());
            return null;
        }
    }

    private JsonNode send(HttpRequest request) {
        try {
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() / 100 != 2) {
                log.warn("RAG 服务返回 {}：{}", response.statusCode(), response.body());
                return null;
            }
            return mapper.readTree(response.body());
        } catch (Exception ex) {
            retryAfter = System.currentTimeMillis() + RETRY_MILLIS;
            log.warn("RAG 服务请求失败：{}", ex.getMessage());
            return null;
        }
    }
}
