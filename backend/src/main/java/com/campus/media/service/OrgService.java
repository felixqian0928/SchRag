package com.campus.media.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.campus.media.common.BusinessException;
import com.campus.media.common.Vos;
import com.campus.media.domain.JoinApplication;
import com.campus.media.domain.Notification;
import com.campus.media.domain.Organization;
import com.campus.media.domain.SysUser;
import com.campus.media.mapper.JoinApplicationMapper;
import com.campus.media.mapper.OrganizationMapper;
import com.campus.media.mapper.SysUserMapper;
import com.campus.media.security.AuthUser;
import com.campus.media.security.Role;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 组织与加入申请：邀请码只在超级管理员/管理员侧可见；学生提交申请后由老师审批。
 */
@Service
public class OrgService {

    private static final String DEFAULT_ORG_NAME = "校园媒体中心";
    private static final String DEFAULT_INVITE_CODE = "CAMPUS2025";
    private static final Set<String> RESULTS =
            Set.of(JoinApplication.STATUS_APPROVED, JoinApplication.STATUS_REJECTED);
    private static final Pattern CODE_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{4,40}$");

    private final OrganizationMapper organizationMapper;
    private final JoinApplicationMapper applicationMapper;
    private final SysUserMapper userMapper;
    private final PermissionService permissionService;
    private final NotificationService notificationService;

    public OrgService(OrganizationMapper organizationMapper, JoinApplicationMapper applicationMapper,
                      SysUserMapper userMapper, PermissionService permissionService,
                      NotificationService notificationService) {
        this.organizationMapper = organizationMapper;
        this.applicationMapper = applicationMapper;
        this.userMapper = userMapper;
        this.permissionService = permissionService;
        this.notificationService = notificationService;
    }

    public Organization requireOrg() {
        Organization org = organizationMapper.selectOne(new LambdaQueryWrapper<Organization>()
                .orderByAsc(Organization::getId).last("limit 1"));
        if (org == null) {
            org = new Organization();
            org.setName(DEFAULT_ORG_NAME);
            org.setInviteCode(DEFAULT_INVITE_CODE);
            organizationMapper.insert(org);
        }
        return org;
    }

    public Vos.InviteVO invite(AuthUser viewer) {
        permissionService.requireCanManage(viewer, "查看组织邀请码");
        Organization org = requireOrg();
        return new Vos.InviteVO(org.getName(), org.getInviteCode());
    }

    @Transactional
    public Vos.InviteVO rotateInvite(String newCode, AuthUser viewer) {
        permissionService.requireCanManage(viewer, "更换组织邀请码");
        Organization org = requireOrg();
        if (StringUtils.hasText(newCode)) {
            String code = newCode.trim();
            if (!CODE_PATTERN.matcher(code).matches()) {
                throw new BusinessException("邀请码需为 4-40 位字母、数字、下划线或短横线");
            }
            long exists = organizationMapper.selectCount(new LambdaQueryWrapper<Organization>()
                    .eq(Organization::getInviteCode, code)
                    .ne(Organization::getId, org.getId()));
            if (exists > 0) {
                throw new BusinessException("该邀请码已被占用");
            }
            org.setInviteCode(code);
        } else {
            org.setInviteCode(randomCode());
        }
        org.setUpdatedAt(LocalDateTime.now());
        organizationMapper.updateById(org);
        return new Vos.InviteVO(org.getName(), org.getInviteCode());
    }

    /**
     * 学生提交邀请码申请：邀请码校验通过后进入待审批，老师会在通知中心看到申请。
     */
    @Transactional
    public Vos.JoinApplicationVO apply(Long userId, String inviteCode, String remark) {
        SysUser user = permissionService.requireUser(userId);
        if (!Role.STUDENT.name().equals(user.getRole())) {
            throw new BusinessException("只有普通学生需要通过邀请码加入组织");
        }
        if (SysUser.JOIN_ACTIVE.equals(user.getJoinStatus())) {
            throw new BusinessException("你已经是组织成员，无需重复加入");
        }
        Organization org = requireOrg();
        if (!StringUtils.hasText(inviteCode) || !org.getInviteCode().equalsIgnoreCase(inviteCode.trim())) {
            throw new BusinessException("邀请码不正确，请向组织负责人确认");
        }
        Long pending = applicationMapper.selectCount(new LambdaQueryWrapper<JoinApplication>()
                .eq(JoinApplication::getUserId, userId)
                .eq(JoinApplication::getStatus, JoinApplication.STATUS_PENDING));
        if (pending != null && pending > 0) {
            throw new BusinessException("你的加入申请已提交，请等待老师审批");
        }
        JoinApplication application = new JoinApplication();
        application.setUserId(userId);
        application.setInviteCode(inviteCode.trim().toUpperCase(Locale.ROOT));
        application.setStatus(JoinApplication.STATUS_PENDING);
        application.setApplyRemark(StringUtils.hasText(remark) ? remark.trim() : null);
        applicationMapper.insert(application);

        user.setJoinStatus(SysUser.JOIN_APPLIED);
        userMapper.updateById(user);

        String content = user.getRealName() + " 申请加入" + org.getName() + "，请审批";
        for (SysUser reviewer : reviewers()) {
            notificationService.notify(reviewer.getId(), Notification.TYPE_JOIN_APPLIED,
                    application.getId(), "APPLICATION", content, "REVIEW_APPLICATION");
        }
        return toVo(application, user, null);
    }

    public Vos.JoinApplicationVO latest(Long userId) {
        JoinApplication application = applicationMapper.selectOne(new LambdaQueryWrapper<JoinApplication>()
                .eq(JoinApplication::getUserId, userId)
                .orderByDesc(JoinApplication::getId).last("limit 1"));
        if (application == null) {
            return null;
        }
        return toVo(application, userMapper.selectById(userId), reviewerName(application.getReviewerId()));
    }

    public List<Vos.JoinApplicationVO> applications(String status, AuthUser viewer) {
        permissionService.requireCanManage(viewer, "查看加入申请");
        LambdaQueryWrapper<JoinApplication> wrapper = new LambdaQueryWrapper<JoinApplication>()
                .orderByDesc(JoinApplication::getId);
        if (StringUtils.hasText(status)) {
            wrapper.eq(JoinApplication::getStatus, status.trim().toUpperCase(Locale.ROOT));
        }
        List<JoinApplication> applications = applicationMapper.selectList(wrapper);
        Map<Long, SysUser> users = new HashMap<>();
        for (JoinApplication application : applications) {
            users.computeIfAbsent(application.getUserId(), userMapper::selectById);
        }
        Map<Long, String> reviewerNames = new HashMap<>();
        return applications.stream()
                .map(application -> toVo(application, users.get(application.getUserId()),
                        reviewerNames.computeIfAbsent(application.getReviewerId(),
                                id -> id == null ? null : reviewerName(id))))
                .toList();
    }

    @Transactional
    public Vos.JoinApplicationVO review(Long applicationId, String result, String reason, AuthUser viewer) {
        permissionService.requireCanManage(viewer, "审批加入申请");
        JoinApplication application = applicationMapper.selectById(applicationId);
        if (application == null) {
            throw BusinessException.notFound("申请不存在");
        }
        if (!JoinApplication.STATUS_PENDING.equals(application.getStatus())) {
            throw new BusinessException("该申请已处理，不能重复审批");
        }
        String next = result == null ? "" : result.trim().toUpperCase(Locale.ROOT);
        if (!RESULTS.contains(next)) {
            throw new BusinessException("审批结果只能是 APPROVED 或 REJECTED");
        }
        if (JoinApplication.STATUS_REJECTED.equals(next) && !StringUtils.hasText(reason)) {
            throw new BusinessException("拒绝加入必须填写理由");
        }
        SysUser applicant = permissionService.requireUser(application.getUserId());
        application.setStatus(next);
        application.setReviewReason(StringUtils.hasText(reason) ? reason.trim() : null);
        application.setReviewerId(viewer.id());
        application.setReviewedAt(LocalDateTime.now());
        applicationMapper.updateById(application);
        notificationService.markHandled(viewer.id(), Notification.TYPE_JOIN_APPLIED, application.getId());

        Organization org = requireOrg();
        if (JoinApplication.STATUS_APPROVED.equals(next)) {
            applicant.setJoinStatus(SysUser.JOIN_ACTIVE);
            userMapper.updateById(applicant);
            notificationService.notify(applicant.getId(), Notification.TYPE_JOIN_APPROVED,
                    application.getId(), "APPLICATION",
                    "你已加入" + org.getName() + "，请完善个人档案以便参与活动指派", "EDIT_PROFILE");
        } else {
            applicant.setJoinStatus(SysUser.JOIN_REJECTED);
            userMapper.updateById(applicant);
            notificationService.notify(applicant.getId(), Notification.TYPE_JOIN_REJECTED,
                    application.getId(), "APPLICATION",
                    "加入" + org.getName() + "的申请被拒绝：" + application.getReviewReason(), "JOIN_ORG");
        }
        return toVo(application, applicant, viewer.realName());
    }

    /** 加入申请要通知到"具备管理权限的人"：超级管理员 + 被授予管理员权限的账号（老师或学生都算） */
    private List<SysUser> reviewers() {
        return userMapper.selectList(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getStatus, 1)
                .and(w -> w.eq(SysUser::getAdminFlag, 1).or().eq(SysUser::getRole, Role.OWNER.name())));
    }

    private String reviewerName(Long reviewerId) {
        if (reviewerId == null) {
            return null;
        }
        SysUser reviewer = userMapper.selectById(reviewerId);
        return reviewer == null ? null : reviewer.getRealName();
    }

    private Vos.JoinApplicationVO toVo(JoinApplication application, SysUser user, String reviewerName) {
        return new Vos.JoinApplicationVO(application.getId(), application.getUserId(),
                user == null ? null : user.getUsername(),
                user == null ? null : user.getRealName(),
                user == null ? null : user.getRole(),
                user == null ? null : user.getGender(),
                user == null ? null : user.getStudentNo(),
                user == null ? null : user.getCollege(),
                user == null ? null : user.getMajor(),
                user == null ? null : user.getClassName(),
                user == null ? null : user.getAvatarPath(),
                application.getInviteCode(), application.getStatus(), application.getApplyRemark(),
                application.getReviewReason(), reviewerName, application.getReviewedAt(),
                application.getCreatedAt());
    }

    private String randomCode() {
        String alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
        StringBuilder sb = new StringBuilder("CM");
        for (int i = 0; i < 8; i++) {
            sb.append(alphabet.charAt((int) (Math.random() * alphabet.length())));
        }
        return sb.toString();
    }
}
