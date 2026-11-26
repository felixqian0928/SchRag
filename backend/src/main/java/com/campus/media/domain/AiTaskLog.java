package com.campus.media.domain;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * AI 调用留痕：题目要求 AI 只做建议、必须可追溯，因此每次模型调用都落一条记录。
 */
@Data
@TableName("ai_task_log")
public class AiTaskLog {

    public static final String TASK_RECOGNIZE = "RECOGNIZE";
    public static final String TASK_TAG_SUGGEST = "TAG_SUGGEST";
    public static final String TASK_ARTICLE_DRAFT = "ARTICLE_DRAFT";
    public static final String TASK_ARTICLE_POLISH = "ARTICLE_POLISH";
    public static final String TASK_EMBED = "EMBED";
    public static final String TASK_ASSIGN_ANALYZE = "ASSIGN_ANALYZE";

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long materialId;

    private String taskType;

    private String modelName;

    private String inputSummary;

    private String outputSummary;

    private Long operatorId;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}
