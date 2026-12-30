package com.campus.media.security;

/**
 * 当前登录人：role 是身份，admin 是"是否具备管理员权限"，两者独立。
 */
public record AuthUser(Long id, String username, String realName, Role role, boolean admin) {

    public boolean isOwner() {
        return role == Role.OWNER;
    }

    public boolean isTeacher() {
        return role.isTeacher();
    }

    public boolean isStudent() {
        return role == Role.STUDENT;
    }

    /** 是否有该学生的管理员权限（超级管理员始终有） */
    public boolean isAdmin() {
        return role == Role.OWNER || admin;
    }

    public boolean canManage() {
        return isAdmin();
    }
}
