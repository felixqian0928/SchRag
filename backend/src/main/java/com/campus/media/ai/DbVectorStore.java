package com.campus.media.ai;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.campus.media.config.AppProperties;
import com.campus.media.domain.EmbeddingChunk;
import com.campus.media.mapper.EmbeddingChunkMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 向量库的数据库落地实现：向量以 JSON 文本存一张表，检索时在内存里算余弦相似度。
 * 校园媒体数据量（单校几千条素材）下完全够用，且答辩演示零额外部署；
 * 换 Chroma/Milvus/pgvector 时只需另写一个 VectorStore 实现。
 */
@Service
public class DbVectorStore implements VectorStore {

    private static final Logger log = LoggerFactory.getLogger(DbVectorStore.class);
    private static final int SCAN_LIMIT = 5000;

    private final EmbeddingChunkMapper chunkMapper;
    private final EmbeddingService embeddingService;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final int chunkSize;

    public DbVectorStore(EmbeddingChunkMapper chunkMapper, EmbeddingService embeddingService,
                         AppProperties properties) {
        this.chunkMapper = chunkMapper;
        this.embeddingService = embeddingService;
        this.chunkSize = Math.max(120, properties.getAi().getRag().getChunkSize());
    }

    @Override
    @Transactional
    public void upsert(String bizType, Long bizId, Long activityId, String content) {
        deleteByBiz(bizType, bizId);
        if (content == null || content.isBlank()) {
            return;
        }
        for (String chunk : split(content)) {
            float[] vector = embeddingService.embed(chunk);
            EmbeddingChunk entity = new EmbeddingChunk();
            entity.setBizType(bizType);
            entity.setBizId(bizId);
            entity.setActivityId(activityId);
            entity.setContent(chunk);
            entity.setVectorData(toJson(vector));
            entity.setDim(vector.length);
            chunkMapper.insert(entity);
        }
    }

    @Override
    public void deleteByBiz(String bizType, Long bizId) {
        chunkMapper.delete(new LambdaQueryWrapper<EmbeddingChunk>()
                .eq(EmbeddingChunk::getBizType, bizType)
                .eq(EmbeddingChunk::getBizId, bizId));
    }

    @Override
    public List<Hit> search(String query, Scope scope, int topK) {
        if (query == null || query.isBlank()) {
            return List.of();
        }
        float[] queryVector = embeddingService.embed(query);
        LambdaQueryWrapper<EmbeddingChunk> wrapper = new LambdaQueryWrapper<EmbeddingChunk>()
                .orderByDesc(EmbeddingChunk::getId);
        Long activityId = scope == null ? null : scope.activityId();
        String bizType = scope == null ? null : scope.bizType();
        if (activityId != null) {
            wrapper.eq(EmbeddingChunk::getActivityId, activityId);
        }
        if (bizType != null) {
            wrapper.eq(EmbeddingChunk::getBizType, bizType);
        }
        wrapper.last("limit " + SCAN_LIMIT);
        List<EmbeddingChunk> chunks = chunkMapper.selectList(wrapper);

        Map<String, Hit> best = new LinkedHashMap<>();
        for (EmbeddingChunk chunk : chunks) {
            float[] vector = fromJson(chunk.getVectorData());
            if (vector.length == 0) {
                continue;
            }
            double score = cosine(queryVector, vector);
            if (score <= 0.01) {
                continue;
            }
            String key = chunk.getBizType() + ":" + chunk.getBizId();
            Hit current = best.get(key);
            if (current == null || score > current.score()) {
                best.put(key, new Hit(chunk.getBizType(), chunk.getBizId(), chunk.getActivityId(),
                        chunk.getContent(), score));
            }
        }
        List<Hit> hits = new ArrayList<>(best.values());
        hits.sort(Comparator.comparingDouble(Hit::score).reversed());
        return hits.size() > topK ? hits.subList(0, topK) : hits;
    }

    private List<String> split(String content) {
        List<String> chunks = new ArrayList<>();
        String normalized = content.replace("\r", "").trim();
        int length = normalized.length();
        if (length <= chunkSize) {
            chunks.add(normalized);
            return chunks;
        }
        int step = Math.max(60, chunkSize - 80);
        for (int start = 0; start < length; start += step) {
            int end = Math.min(length, start + chunkSize);
            chunks.add(normalized.substring(start, end));
            if (end >= length) {
                break;
            }
        }
        return chunks;
    }

    private String toJson(float[] vector) {
        try {
            return objectMapper.writeValueAsString(vector);
        } catch (Exception ex) {
            log.warn("向量序列化失败", ex);
            return "[]";
        }
    }

    private float[] fromJson(String json) {
        if (json == null || json.isBlank()) {
            return new float[0];
        }
        try {
            return objectMapper.readValue(json, float[].class);
        } catch (Exception ex) {
            return new float[0];
        }
    }

    private double cosine(float[] a, float[] b) {
        int length = Math.min(a.length, b.length);
        double dot = 0;
        double normA = 0;
        double normB = 0;
        for (int i = 0; i < length; i++) {
            dot += a[i] * b[i];
            normA += a[i] * a[i];
            normB += b[i] * b[i];
        }
        if (normA == 0 || normB == 0) {
            return 0;
        }
        return dot / (Math.sqrt(normA) * Math.sqrt(normB));
    }
}
