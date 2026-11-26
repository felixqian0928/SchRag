package com.campus.media.ai;

import com.campus.media.config.AppProperties;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 向量库路由：默认双写（MySQL embedding_chunk 保底 + Chroma 建检索索引），
 * 检索优先走 Chroma，服务不可用时自动回退数据库余弦检索。
 *
 * 这样做的目的：Chroma 服务没起也不影响演示；起了就是真正的向量库检索。
 */
@Primary
@Service
public class RoutingVectorStore implements VectorStore {

    private final DbVectorStore dbVectorStore;
    private final ChromaRagClient chromaRagClient;
    private final boolean chromaEnabled;

    public RoutingVectorStore(DbVectorStore dbVectorStore, ChromaRagClient chromaRagClient,
                              AppProperties properties) {
        this.dbVectorStore = dbVectorStore;
        this.chromaRagClient = chromaRagClient;
        this.chromaEnabled = "chroma".equalsIgnoreCase(properties.getAi().getRag().getProvider());
    }

    @Override
    public void upsert(String bizType, Long bizId, Long activityId, String content) {
        // 数据库向量表始终写入，作为 Chroma 不可用时的兜底
        dbVectorStore.upsert(bizType, bizId, activityId, content);
        if (chromaEnabled && chromaRagClient.available()) {
            chromaRagClient.upsert(bizType, bizId, activityId, content);
        }
    }

    @Override
    public void deleteByBiz(String bizType, Long bizId) {
        dbVectorStore.deleteByBiz(bizType, bizId);
        if (chromaEnabled && chromaRagClient.available()) {
            chromaRagClient.delete(bizType, bizId);
        }
    }

    @Override
    public List<Hit> search(String query, Long activityId, int topK) {
        if (chromaEnabled && chromaRagClient.available()) {
            List<Hit> hits = chromaRagClient.search(query, activityId, topK);
            if (!hits.isEmpty()) {
                return hits;
            }
        }
        return dbVectorStore.search(query, activityId, topK);
    }
}
