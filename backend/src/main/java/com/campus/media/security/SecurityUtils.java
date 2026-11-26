package com.campus.media.security;

import com.campus.media.common.BusinessException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

public final class SecurityUtils {

    private SecurityUtils() {
    }

    public static AuthUser currentUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof AuthUser authUser) {
            return authUser;
        }
        throw new BusinessException(401, "未登录或登录状态已失效");
    }

    public static Long currentUserId() {
        return currentUser().id();
    }

    public static boolean isOwner() {
        return currentUser().isOwner();
    }

    public static boolean canManage() {
        return currentUser().canManage();
    }
}
