package com.campus.media.domain;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("member_skill")
public class MemberSkill {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private String skillName;

    /** 1-5，数字越大越熟练 */
    private Integer proficiency;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}
