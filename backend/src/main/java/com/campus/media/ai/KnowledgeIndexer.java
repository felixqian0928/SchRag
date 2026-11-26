package com.campus.media.ai;

import com.campus.media.domain.Activity;
import com.campus.media.domain.Article;
import com.campus.media.domain.Material;

/**
 * 知识索引口子：素材/稿件/活动信息写入向量库，供语义检索与 RAG 生成使用。
 * 业务层只依赖该接口，向量库实现可平替（DB 落地 / Chroma / Milvus）。
 */
public interface KnowledgeIndexer {

    void indexActivity(Activity activity);

    void indexMaterial(Material material);

    void removeMaterial(Long materialId);

    void indexArticle(Article article, String content);
}
