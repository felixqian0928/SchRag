package com.campus.media.domain;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("material")
public class Material {

    public static final String STATUS_DRAFT = "DRAFT";
    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_APPROVED = "APPROVED";
    public static final String STATUS_REJECTED = "REJECTED";
    public static final String STATUS_ARCHIVED = "ARCHIVED";
    /** 软删除：行保留用于留痕，列表里显示「已被删除」，向量库切片同步清掉 */
    public static final String STATUS_DELETED = "DELETED";

    public static final String TYPE_IMAGE = "IMAGE";
    public static final String TYPE_VIDEO = "VIDEO";
    public static final String TYPE_DOC = "DOC";

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long activityId;

    private Long workNodeId;

    private Long uploaderId;

    private String title;

    private String fileType;

    private String filePath;

    private String fileName;

    private Long fileSize;

    private String mimeType;

    private String description;

    private Integer currentVersion;

    private String status;

    /** 文件内容指纹（SHA-256），用于「同一个文件不可重复提交」校验 */
    private String fileHash;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
