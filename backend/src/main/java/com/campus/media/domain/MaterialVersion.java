package com.campus.media.domain;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("material_version")
public class MaterialVersion {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long materialId;

    private Integer versionNo;

    private String filePath;

    private String fileName;

    private Long fileSize;

    private String mimeType;

    private String description;

    private String changeNote;

    private Long submittedBy;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime submittedAt;
}
