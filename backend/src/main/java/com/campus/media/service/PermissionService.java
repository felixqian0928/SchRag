package com.campus.media.service;

import com.campus.media.common.BusinessException;
import com.campus.media.domain.SysUser;
import com.campus.media.mapper.SysUserMapper;
import com.campus.media.security.AuthUser;
import com.campus.media.security.Role;
import org.springframework.stereotype.Service;

@Service
public class PermissionService {

    private final SysUserMapper userMapper;

    public PermissionService(SysUserMapper userMapper) {
        this.userMapper = userMapper;
    }

    public SysUser requireUser(Long userId) {
        SysUser user = userMapper.selectById(userId);
        if (user == null) {
            throw BusinessException.notFound("用户不存在");
        }
        return user;
    }

    public Role roleOf(Long userId) {
        return Role.of(requireUser(userId).getRole());
    }

    public boolean samePerson(Long a, Long b) {
        return a != null && a.equals(b);
    }

    /**
     * 审批硬规则：
     * 1) 只有超级管理员/管理员能审批；
     * 2) 管理员不能审批超级管理员提交的内容；
     * 3) 自己提交自己审批时必须在记录上标注"自审"。
     */
    public void assertCanReview(Long submitterId, AuthUser reviewer) {
        if (!reviewer.canManage()) {
            throw BusinessException.forbidden("普通学生没有审批权限");
        }
        Role submitterRole = roleOf(submitterId);
        if (submitterRole == Role.OWNER && !reviewer.isOwner()) {
            throw BusinessException.forbidden("管理员不能审批超级管理员提交的内容，需由超级管理员本人自审");
        }
    }

    public boolean isSelfReview(Long submitterId, Long reviewerId) {
        return samePerson(submitterId, reviewerId);
    }

    public void requireCanManage(AuthUser user, String action) {
        if (!user.canManage()) {
            throw BusinessException.forbidden("只有管理员或超级管理员可以" + action);
        }
    }

    public void requireOwner(AuthUser user, String action) {
        if (!user.isOwner()) {
            throw BusinessException.forbidden("只有超级管理员可以" + action);
        }
    }
}
