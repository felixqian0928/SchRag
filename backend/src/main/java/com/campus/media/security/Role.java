package com.campus.media.security;

public enum Role {
    /** 拥有者：最高权限老师 */
    OWNER,
    /** 管理员：老师 */
    ADMIN,
    /** 普通学生：志愿者 */
    STUDENT;

    public boolean isTeacher() {
        return this == OWNER || this == ADMIN;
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
