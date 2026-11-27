package com.campus.media.ai;

import java.util.List;

public interface VectorStore {

    record Hit(String bizType, Long bizId, Long activityId, String content, double score) {
    }

    /**
     * 向量库自己能理解的过滤条件：只有活动和业务类型两个维度，
     * 因为素材类型、标签、时间都只存在于业务表里，由 {@link RagService} 先解析成实体白名单再过滤。
     */
    record Scope(Long activityId, String bizType) {
    }

    void upsert(String bizType, Long bizId, Long activityId, String content);

    void deleteByBiz(String bizType, Long bizId);

    List<Hit> search(String query, Scope scope, int topK);
}
