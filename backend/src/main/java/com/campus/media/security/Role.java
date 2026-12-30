package com.campus.media.security;

/**
 * 身份（role）与权限（admin_flag）是两件事：
 * 身份只有 超级管理员 / 老师 / 学生 三种，能不能管理由 sys_user.admin_flag 决定，
 * 所以"老师不一定是管理员"，"学生也可以被授予管理员权限"。
 */
public enum Role {
    /** 超级管理员：系统内唯一，天然具备最高权限 */
    OWNER,
    /** 老师：默认没有管理权限，可被赋予 */
    TEACHER,
    /** 学生：默认没有管理权限，可被赋予 */
    STUDENT;

    public boolean isTeacher() {
        return this == OWNER || this == TEACHER;
    }

    public String authority() {
        return "ROLE_" + name();
    }

    public static Role of(String value) {
        if (value == null) {
            throw new IllegalArgumentException("角色不能为空");
        }
        try {
            return Role.valueOf(value.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("未知角色：" + value);
        }
    }
}
