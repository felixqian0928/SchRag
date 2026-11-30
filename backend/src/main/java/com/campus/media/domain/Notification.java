package com.campus.media.domain;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("notification")
public class Notification {

    public static final String TYPE_MATERIAL_SUBMITTED = "MATERIAL_SUBMITTED";
    public static final String TYPE_MATERIAL_APPROVED = "MATERIAL_APPROVED";
    public static final String TYPE_MATERIAL_REJECTED = "MATERIAL_REJECTED";
    public static final String TYPE_MATERIAL_DELETED = "MATERIAL_DELETED";
    public static final String TYPE_ARTICLE_SUBMITTED = "ARTICLE_SUBMITTED";
    public static final String TYPE_ARTICLE_APPROVED = "ARTICLE_APPROVED";
    public static final String TYPE_ARTICLE_REJECTED = "ARTICLE_REJECTED";
    public static final String TYPE_ROLE_CHANGED = "ROLE_CHANGED";
    public static final String TYPE_NODE_ASSIGNED = "NODE_ASSIGNED";
    public static final String TYPE_NODE_WORKER_ASSIGNED = "NODE_WORKER_ASSIGNED";
    public static final String TYPE_JOIN_APPLIED = "JOIN_APPLIED";
    public static final String TYPE_JOIN_APPROVED = "JOIN_APPROVED";
    public static final String TYPE_JOIN_REJECTED = "JOIN_REJECTED";

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long receiverId;

    private String type;

    private Long bizId;

    private String bizType;

    private String content;

    private Integer isRead;

    /** REVIEW_MATERIAL / EDIT_MATERIAL / REVIEW_ARTICLE / EDIT_ARTICLE / VIEW_ACTIVITY / VIEW_PROFILE */
    private String actionType;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}
