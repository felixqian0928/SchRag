package com.campus.media.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.campus.media.common.BusinessException;
import com.campus.media.common.Vos;
import com.campus.media.domain.Notification;
import com.campus.media.domain.RoleChangeLog;
import com.campus.media.domain.SysUser;
import com.campus.media.mapper.RoleChangeLogMapper;
import com.campus.media.mapper.SysUserMapper;
import com.campus.media.security.AuthUser;
import com.campus.media.security.Role;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;

@Service
public class UserService {

    private final SysUserMapper userMapper;
    private final RoleChangeLogMapper roleChangeLogMapper;
    private final NotificationService notificationService;
    private final PermissionService permissionService;
    private final MemberService memberService;

    public UserService(SysUserMapper userMapper, RoleChangeLogMapper roleChangeLogMapper,
                       NotificationService notificationService, PermissionService permissionService,
                       MemberService memberService) {
        this.userMapper = userMapper;
        this.roleChangeLogMapper = roleChangeLogMapper;
        this.notificationService = notificationService;
        this.permissionService = permissionService;
        this.memberService = memberService;
    }

    public static Vos.UserVO toVo(SysUser user, boolean profileCompleted) {
        return new Vos.UserVO(user.getId(), user.getUsername(), user.getRealName(), user.getRole(),
                user.getStatus(), user.getGender(), user.getStudentNo(), user.getCollege(),
                user.getMajor(), user.getClassName(), user.adminGranted(), user.getAvatarPath(),
                user.getWorkStatus(), user.getJoinStatus(), profileCompleted,
                user.getCreatedAt());
    }

    public Vos.UserVO toVo(SysUser user) {
        return toVo(user, memberService.profileCompleted(user.getId()));
    }

    public List<Vos.UserVO> list(String role, String keyword) {
        LambdaQueryWrapper<SysUser> wrapper = new LambdaQueryWrapper<SysUser>().orderByAsc(SysUser::getId);
        if (StringUtils.hasText(role)) {
            wrapper.eq(SysUser::getRole, Role.of(role).name());
        }
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            wrapper.and(w -> w.like(SysUser::getUsername, kw).or().like(SysUser::getRealName, kw));
        }
        return userMapper.selectList(wrapper).stream().map(this::toVo).toList();
    }

    public SysUser require(Long userId) {
        return permissionService.requireUser(userId);
    }

    /**
     * 拥有者变更某个账号的身份（学生 ↔ 老师）。身份改完不代表有管理权限，权限另走 changeAdmin。
     * 角色变更只影响之后的操作，历史审批记录保持原样。
     */
    @Transactional
    public Vos.UserVO changeRole(Long targetUserId, String newRoleValue, AuthUser operator) {
        permissionService.requireOwner(operator, "变更用户身份");
        Role newRole = Role.of(newRoleValue);
        if (newRole == Role.OWNER) {
            throw new BusinessException("拥有者身份不可通过此接口授予，系统仅有一个拥有者");
        }
        SysUser target = require(targetUserId);
        Role oldRole = Role.of(target.getRole());
        if (oldRole == Role.OWNER) {
            throw new BusinessException("不能变更拥有者的身份");
        }
        if (oldRole == newRole) {
            return toVo(target);
        }
        target.setRole(newRole.name());
        if (newRole == Role.STUDENT) {
            target.setAdminFlag(0);
        }
        userMapper.updateById(target);

        RoleChangeLog log = new RoleChangeLog();
        log.setUserId(target.getId());
        log.setFromRole(oldRole.name());
        log.setToRole(newRole.name());
        log.setOperatorId(operator.id());
        roleChangeLogMapper.insert(log);

        String content = "你的身份已由 " + roleLabel(oldRole) + " 变更为 " + roleLabel(newRole);
        notificationService.notify(target.getId(), Notification.TYPE_ROLE_CHANGED, target.getId(), "USER",
                content, "VIEW_PROFILE");
        return toVo(target);
    }

    /**
     * 拥有者授予/撤销管理员权限。身份是学生还是老师都可以授予，撤销后回到没有管理权限的状态。
     */
    @Transactional
    public Vos.UserVO changeAdmin(Long targetUserId, boolean admin, AuthUser operator) {
        permissionService.requireOwner(operator, "变更管理员权限");
        SysUser target = require(targetUserId);
        Role role = Role.of(target.getRole());
        if (role == Role.OWNER) {
            throw new BusinessException("拥有者本身就是最高权限，无需授予或撤销");
        }
        if (target.adminGranted() == admin) {
            return toVo(target);
        }
        target.setAdminFlag(admin ? 1 : 0);
        userMapper.updateById(target);

        RoleChangeLog log = new RoleChangeLog();
        log.setUserId(target.getId());
        log.setFromRole(admin ? "MEMBER" : "ADMIN");
        log.setToRole(admin ? "ADMIN" : "MEMBER");
        log.setOperatorId(operator.id());
        roleChangeLogMapper.insert(log);

        String content = admin
                ? "你已被授予管理员权限，可以审批素材/稿件并管理成员"
                : "你的管理员权限已被撤销，恢复为普通成员";
        notificationService.notify(target.getId(), Notification.TYPE_ROLE_CHANGED, target.getId(), "USER",
                content, "VIEW_PROFILE");
        return toVo(target);
    }

    public String roleLabel(Role role) {
        return switch (role) {
            case OWNER -> "拥有者";
            case TEACHER -> "老师";
            case STUDENT -> "学生";
        };
    }
}
