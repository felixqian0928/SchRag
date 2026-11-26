package com.campus.media.security;

public record AuthUser(Long id, String username, String realName, Role role) {

    public boolean isOwner() {
        return role == Role.OWNER;
    }

    public boolean isAdmin() {
        return role == Role.ADMIN;
    }

    public boolean isStudent() {
        return role == Role.STUDENT;
    }

    public boolean canManage() {
        return role.isTeacher();
    }
}
