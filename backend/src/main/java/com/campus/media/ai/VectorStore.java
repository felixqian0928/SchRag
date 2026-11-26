package com.campus.media.ai;

import java.util.List;

public interface VectorStore {

    record Hit(String bizType, Long bizId, Long activityId, String content, double score) {
    }

    void upsert(String bizType, Long bizId, Long activityId, String content);

    void deleteByBiz(String bizType, Long bizId);

    List<Hit> search(String query, Long activityId, int topK);
}
