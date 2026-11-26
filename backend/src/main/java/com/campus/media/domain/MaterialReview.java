package com.campus.media.domain;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("material_review")
public class MaterialReview {

    public static final String RESULT_APPROVED = "APPROVED";
    public static final String RESULT_REJECTED = "REJECTED";

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long materialId;

    private Integer versionNo;

    private Long reviewerId;

    private String result;

    private String reason;

    private Integer isSelfReview;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime reviewedAt;
}
