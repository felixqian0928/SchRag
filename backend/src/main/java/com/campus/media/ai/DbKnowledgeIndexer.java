package com.campus.media.ai;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.campus.media.domain.Activity;
import com.campus.media.domain.Article;
import com.campus.media.domain.EmbeddingChunk;
import com.campus.media.domain.Material;
import com.campus.media.domain.MaterialTag;
import com.campus.media.mapper.MaterialTagMapper;
import org.springframework.stereotype.Service;

import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.stream.Collectors;

@Service
public class DbKnowledgeIndexer implements KnowledgeIndexer {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final VectorStore vectorStore;
    private final MaterialTagMapper tagMapper;

    public DbKnowledgeIndexer(VectorStore vectorStore, MaterialTagMapper tagMapper) {
        this.vectorStore = vectorStore;
        this.tagMapper = tagMapper;
    }

    @Override
    public void indexActivity(Activity activity) {
        StringBuilder content = new StringBuilder();
        content.append("活动《").append(activity.getTitle()).append("》");
        if (activity.getStartTime() != null) {
            content.append("，时间：").append(activity.getStartTime().format(TIME));
        }
        if (activity.getLocation() != null && !activity.getLocation().isBlank()) {
            content.append("，地点：").append(activity.getLocation());
        }
        if (activity.getDescription() != null && !activity.getDescription().isBlank()) {
            content.append("，简介：").append(activity.getDescription());
        }
        vectorStore.upsert(EmbeddingChunk.BIZ_ACTIVITY, activity.getId(), activity.getId(), content.toString());
    }

    @Override
    public void indexMaterial(Material material) {
        List<String> tags = tagMapper.selectList(new LambdaQueryWrapper<MaterialTag>()
                        .eq(MaterialTag::getMaterialId, material.getId()))
                .stream().map(MaterialTag::getTagName).toList();
        StringBuilder content = new StringBuilder();
        content.append("素材《").append(material.getTitle()).append("》，类型：")
                .append(typeLabel(material.getFileType()));
        if (!tags.isEmpty()) {
            content.append("，标签：").append(tags.stream().collect(Collectors.joining("、")));
        }
        if (material.getDescription() != null && !material.getDescription().isBlank()) {
            content.append("，说明：").append(material.getDescription());
        }
        content.append("，文件名：").append(material.getFileName());
        vectorStore.upsert(EmbeddingChunk.BIZ_MATERIAL, material.getId(), material.getActivityId(),
                content.toString());
    }

    @Override
    public void removeMaterial(Long materialId) {
        vectorStore.deleteByBiz(EmbeddingChunk.BIZ_MATERIAL, materialId);
    }

    @Override
    public void indexArticle(Article article, String content) {
        StringBuilder sb = new StringBuilder();
        sb.append("宣传稿《").append(article.getTitle()).append("》");
        if (content != null && !content.isBlank()) {
            sb.append("\n正文：").append(content);
        }
        vectorStore.upsert(EmbeddingChunk.BIZ_ARTICLE, article.getId(), article.getActivityId(), sb.toString());
    }

    private String typeLabel(String fileType) {
        return switch (fileType == null ? "" : fileType) {
            case Material.TYPE_IMAGE -> "图片";
            case Material.TYPE_VIDEO -> "视频";
            case Material.TYPE_DOC -> "文档";
            default -> "其他";
        };
    }
}
