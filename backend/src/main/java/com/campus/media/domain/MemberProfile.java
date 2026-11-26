package com.campus.media.domain;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 成员档案：用于把个人资料提炼成标签，供指派时筛选。
 * 学号、学院、性别等基础信息仍记在 sys_user，避免两份数据打架。
 */
@Data
@TableName("member_profile")
public class MemberProfile {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    /** 个人特长，逗号分隔 */
    private String specialties;

    /** 工作意向，逗号分隔：摄影/摄像/写稿/视频剪辑/平面设计/采访/主持/排版 */
    private String workIntents;

    private BigDecimal dailyHours;

    private LocalDate availableFrom;

    private LocalDate availableTo;

    private String workExperience;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
