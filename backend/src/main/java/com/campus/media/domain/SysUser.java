package com.campus.media.domain;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("sys_user")
public class SysUser {

    public static final String WORK_STATUS_WORKING = "WORKING";
    public static final String WORK_STATUS_OFF = "OFF";

    public static final String JOIN_PENDING = "PENDING";
    public static final String JOIN_APPLIED = "APPLIED";
    public static final String JOIN_ACTIVE = "ACTIVE";
    public static final String JOIN_REJECTED = "REJECTED";

    @TableId(type = IdType.AUTO)
    private Long id;

    private String username;

    @JsonIgnore
    private String password;

    private String realName;

    private String role;

    private Integer status;

    /** MALE / FEMALE / OTHER / UNKNOWN */
    private String gender;

    private String studentNo;

    private String college;

    /** 专业（学生注册时填写） */
    private String major;

    /** 班级（学生注册时填写） */
    private String className;

    /** 1 具备管理员权限；身份与权限独立，学生也可以被授予 */
    private Integer adminFlag;

    private String avatarPath;

    /** WORKING 工作（默认空闲） / OFF 不工作 */
    private String workStatus;

    /** PENDING 待填邀请码 / APPLIED 待审批 / ACTIVE 已加入 / REJECTED 被拒绝 */
    private String joinStatus;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    public boolean adminGranted() {
        return Integer.valueOf(1).equals(adminFlag);
    }
}
