package com.campus.media.domain;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 向量库落地表：向量以 JSON 数组文本存放，检索在内存里做余弦相似度。
 * 这样无需额外部署 Chroma/Milvus 也能跑通 RAG，接口层（VectorStore）可平替为外部向量库。
 */
@Data
@TableName("embedding_chunk")
public class EmbeddingChunk {

    public static final String BIZ_MATERIAL = "MATERIAL";
    public static final String BIZ_ACTIVITY = "ACTIVITY";
    public static final String BIZ_ARTICLE = "ARTICLE";

    @TableId(type = IdType.AUTO)
    private Long id;

    private String bizType;

    private Long bizId;

    private Long activityId;

    private String content;

    private String vectorData;

    private Integer dim;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}
