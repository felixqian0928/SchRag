package com.campus.media.domain;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 工作队伍：一个节点可指派多人，主持有人仍记在 work_node.assignee_id。
 */
@Data
@TableName("node_worker")
public class NodeWorker {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long nodeId;

    private Long userId;

    private Long assignedBy;

    /** 1=已知该时间段有其他工作，仍确认指派 */
    private Integer forceAssigned;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime assignedAt;
}
