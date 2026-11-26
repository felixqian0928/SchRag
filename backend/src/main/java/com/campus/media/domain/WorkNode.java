package com.campus.media.domain;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("work_node")
public class WorkNode {

    public static final String STATUS_ASSIGNED = "ASSIGNED";
    public static final String STATUS_IN_PROGRESS = "IN_PROGRESS";
    public static final String STATUS_DONE = "DONE";

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long activityId;

    private String name;

    /** PRE_PROMOTION 活动前宣传 / ON_SITE 现场实拍 / WRITING 宣传稿撰写 / LAYOUT 排版发布 / OTHER 其他 */
    private String type;

    private Long assigneeId;

    private LocalDateTime startTime;

    private LocalDateTime endTime;

    private String status;

    private String remark;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}
