package com.campus.media.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.campus.media.common.BusinessException;
import com.campus.media.common.Vos;
import com.campus.media.domain.MemberProfile;
import com.campus.media.domain.MemberSkill;
import com.campus.media.domain.SysUser;
import com.campus.media.mapper.MemberProfileMapper;
import com.campus.media.mapper.MemberSkillMapper;
import com.campus.media.mapper.SysUserMapper;
import com.campus.media.security.AuthUser;
import com.campus.media.security.Role;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 成员档案：技能、意向、可投入时间与特长。
 * 档案不是权限数据，只是"可提炼成标签的画像"，供指派时筛选与 AI 推荐使用。
 */
@Service
public class MemberService {

    private static final Set<String> GENDERS = Set.of("MALE", "FEMALE", "OTHER", "UNKNOWN");
    private static final Set<String> WORK_STATUSES =
            Set.of(SysUser.WORK_STATUS_WORKING, SysUser.WORK_STATUS_OFF);
    private static final int MAX_SKILLS = 12;
    private static final int MAX_TAGS = 8;

    public record SkillInput(String name, Integer proficiency) {
    }

    public record ProfileInput(String gender, String studentNo, String college, String major, String className,
                               String specialties, List<String> workIntents, BigDecimal dailyHours,
                               LocalDate availableFrom, LocalDate availableTo,
                               String workExperience, List<SkillInput> skills) {
    }

    private final SysUserMapper userMapper;
    private final MemberProfileMapper profileMapper;
    private final MemberSkillMapper skillMapper;
    private final PermissionService permissionService;

    public MemberService(SysUserMapper userMapper, MemberProfileMapper profileMapper,
                         MemberSkillMapper skillMapper, PermissionService permissionService) {
        this.userMapper = userMapper;
        this.profileMapper = profileMapper;
        this.skillMapper = skillMapper;
        this.permissionService = permissionService;
    }

    public MemberProfile profileOf(Long userId) {
        return profileMapper.selectOne(new LambdaQueryWrapper<MemberProfile>()
                .eq(MemberProfile::getUserId, userId).last("limit 1"));
    }

    public List<MemberSkill> skillsOf(Long userId) {
        return skillMapper.selectList(new LambdaQueryWrapper<MemberSkill>()
                .eq(MemberSkill::getUserId, userId)
                .orderByDesc(MemberSkill::getProficiency)
                .orderByAsc(MemberSkill::getId));
    }

    /**
     * 档案是否完善：档案字段、技能、意向、可投入时间都填了才算完成。
     * 前端据此判断是否弹"完善个人档案"的窗。
     */
    public boolean profileCompleted(Long userId) {
        SysUser user = userMapper.selectById(userId);
        if (user == null) {
            return false;
        }
        MemberProfile profile = profileOf(userId);
        if (profile == null) {
            return false;
        }
        boolean basicInfo = StringUtils.hasText(user.getStudentNo()) && StringUtils.hasText(user.getCollege())
                && StringUtils.hasText(user.getGender()) && !"UNKNOWN".equals(user.getGender());
        boolean timeInfo = profile.getDailyHours() != null
                && profile.getAvailableFrom() != null && profile.getAvailableTo() != null;
        return basicInfo && timeInfo && !skillsOf(userId).isEmpty()
                && StringUtils.hasText(profile.getWorkIntents());
    }

    public Vos.MemberProfileVO detail(Long userId, AuthUser viewer) {
        if (!viewer.canManage() && !viewer.id().equals(userId)) {
            throw BusinessException.forbidden("只能查看自己的个人档案");
        }
        return toVo(permissionService.requireUser(userId));
    }

    public List<Vos.MemberProfileVO> list(String keyword) {
        LambdaQueryWrapper<SysUser> wrapper = new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getJoinStatus, SysUser.JOIN_ACTIVE)
                .eq(SysUser::getStatus, 1)
                .orderByAsc(SysUser::getRole)
                .orderByAsc(SysUser::getId);
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            wrapper.and(w -> w.like(SysUser::getRealName, kw).or().like(SysUser::getUsername, kw)
                    .or().like(SysUser::getStudentNo, kw));
        }
        return userMapper.selectList(wrapper).stream().map(this::toVo).toList();
    }

    @Transactional
    public Vos.MemberProfileVO save(Long userId, ProfileInput input, AuthUser viewer) {
        if (!viewer.id().equals(userId)) {
            throw BusinessException.forbidden("只能修改自己的个人档案");
        }
        SysUser user = permissionService.requireUser(userId);

        if (StringUtils.hasText(input.gender())) {
            String gender = input.gender().trim().toUpperCase(Locale.ROOT);
            if (!GENDERS.contains(gender)) {
                throw new BusinessException("性别取值不合法");
            }
            user.setGender(gender);
        }
        if (input.studentNo() != null) {
            user.setStudentNo(trimTo(input.studentNo(), 40));
        }
        if (input.college() != null) {
            user.setCollege(trimTo(input.college(), 80));
        }
        if (input.major() != null) {
            user.setMajor(trimTo(input.major(), 80));
        }
        if (input.className() != null) {
            user.setClassName(trimTo(input.className(), 80));
        }
        userMapper.updateById(user);

        MemberProfile profile = profileOf(userId);
        boolean created = false;
        if (profile == null) {
            profile = new MemberProfile();
            profile.setUserId(userId);
            created = true;
        }
        profile.setSpecialties(trimTo(input.specialties(), 500));
        profile.setWorkIntents(joinTokens(input.workIntents(), 500));
        profile.setDailyHours(normalizeHours(input.dailyHours()));
        profile.setAvailableFrom(input.availableFrom());
        profile.setAvailableTo(input.availableTo());
        if (input.availableFrom() != null && input.availableTo() != null
                && input.availableTo().isBefore(input.availableFrom())) {
            throw new BusinessException("愿意参与的结束时间不能早于开始时间");
        }
        profile.setWorkExperience(trimTo(input.workExperience(), 4000));
        profile.setUpdatedAt(LocalDateTime.now());
        if (created) {
            profileMapper.insert(profile);
        } else {
            profileMapper.updateById(profile);
        }

        if (input.skills() != null) {
            saveSkills(userId, input.skills());
        }
        return toVo(user);
    }

    @Transactional
    public Vos.UserVO updateWorkStatus(Long userId, String workStatus) {
        String next = workStatus == null ? "" : workStatus.trim().toUpperCase(Locale.ROOT);
        if (!WORK_STATUSES.contains(next)) {
            throw new BusinessException("工作状态只能是 WORKING 或 OFF");
        }
        SysUser user = permissionService.requireUser(userId);
        user.setWorkStatus(next);
        userMapper.updateById(user);
        return UserService.toVo(user, profileCompleted(userId));
    }

    private void saveSkills(Long userId, List<SkillInput> skills) {
        skillMapper.delete(new LambdaQueryWrapper<MemberSkill>().eq(MemberSkill::getUserId, userId));
        Set<String> seen = new LinkedHashSet<>();
        int count = 0;
        for (SkillInput skill : skills) {
            if (skill == null || !StringUtils.hasText(skill.name())) {
                continue;
            }
            String name = skill.name().trim();
            if (name.length() > 20 || !seen.add(name.toLowerCase(Locale.ROOT))) {
                continue;
            }
            int proficiency = skill.proficiency() == null ? 3 : Math.max(1, Math.min(5, skill.proficiency()));
            MemberSkill entity = new MemberSkill();
            entity.setUserId(userId);
            entity.setSkillName(name);
            entity.setProficiency(proficiency);
            skillMapper.insert(entity);
            if (++count >= MAX_SKILLS) {
                break;
            }
        }
    }

    /**
     * 把档案提炼成可指派标签：技能（带熟练度）、工作意向、特长。
     */
    public List<String> tagsOf(Long userId) {
        List<String> tags = new ArrayList<>();
        for (MemberSkill skill : skillsOf(userId)) {
            tags.add(skill.getSkillName() + "·" + proficiencyLabel(skill.getProficiency()));
            if (tags.size() >= MAX_TAGS) {
                return tags.stream().distinct().toList();
            }
        }
        MemberProfile profile = profileOf(userId);
        if (profile != null) {
            for (String intent : splitTokens(profile.getWorkIntents())) {
                tags.add("意向·" + intent);
            }
            for (String speciality : splitTokens(profile.getSpecialties())) {
                tags.add("特长·" + speciality);
            }
        }
        return tags.stream().distinct().limit(MAX_TAGS).toList();
    }

    /** 给 AI 的候选人画像摘要，控制长度避免 prompt 过长。 */
    public String profileSummary(Long userId) {
        SysUser user = userMapper.selectById(userId);
        if (user == null) {
            return "";
        }
        MemberProfile profile = profileOf(userId);
        StringBuilder sb = new StringBuilder();
        sb.append(user.getRealName()).append("（id=").append(user.getId()).append("）");
        if (StringUtils.hasText(user.getCollege())) {
            sb.append("，").append(user.getCollege());
        }
        List<MemberSkill> skills = skillsOf(userId);
        if (!skills.isEmpty()) {
            sb.append("；技能：");
            sb.append(String.join("、", skills.stream()
                    .map(skill -> skill.getSkillName() + proficiencyLabel(skill.getProficiency())).toList()));
        }
        if (profile != null) {
            if (StringUtils.hasText(profile.getWorkIntents())) {
                sb.append("；意向：").append(profile.getWorkIntents());
            }
            if (StringUtils.hasText(profile.getSpecialties())) {
                sb.append("；特长：").append(profile.getSpecialties());
            }
            if (profile.getDailyHours() != null) {
                sb.append("；每天可投入：").append(profile.getDailyHours().stripTrailingZeros().toPlainString()).append(" 小时");
            }
            if (StringUtils.hasText(profile.getWorkExperience())) {
                sb.append("；经历：").append(trimTo(profile.getWorkExperience(), 120));
            }
        }
        return sb.toString();
    }

    public Vos.MemberProfileVO toVo(SysUser user) {
        MemberProfile profile = profileOf(user.getId());
        List<Vos.SkillVO> skills = skillsOf(user.getId()).stream()
                .map(skill -> new Vos.SkillVO(skill.getSkillName(), skill.getProficiency())).toList();
        return new Vos.MemberProfileVO(user.getId(), user.getUsername(), user.getRealName(), user.getRole(),
                user.adminGranted(), user.getGender(), user.getStudentNo(), user.getCollege(),
                user.getMajor(), user.getClassName(), user.getAvatarPath(),
                user.getWorkStatus(), user.getJoinStatus(),
                profile == null ? null : profile.getSpecialties(),
                profile == null ? List.of() : splitTokens(profile.getWorkIntents()),
                profile == null ? null : profile.getDailyHours(),
                profile == null ? null : profile.getAvailableFrom(),
                profile == null ? null : profile.getAvailableTo(),
                profile == null ? null : profile.getWorkExperience(),
                skills, tagsOf(user.getId()), profileCompleted(user.getId()));
    }

    public static String proficiencyLabel(Integer proficiency) {
        int value = proficiency == null ? 3 : proficiency;
        if (value <= 2) {
            return "入门";
        }
        if (value == 3) {
            return "熟练";
        }
        return "精通";
    }

    public static List<String> splitTokens(String value) {
        if (!StringUtils.hasText(value)) {
            return List.of();
        }
        List<String> tokens = new ArrayList<>();
        for (String token : value.split("[,，、;；]")) {
            String trimmed = token.trim();
            if (!trimmed.isEmpty()) {
                tokens.add(trimmed);
            }
        }
        return tokens;
    }

    private String joinTokens(List<String> values, int maxLength) {
        if (values == null) {
            return null;
        }
        String joined = String.join(",", values.stream()
                .filter(StringUtils::hasText)
                .map(String::trim)
                .distinct()
                .toList());
        return trimTo(joined, maxLength);
    }

    private BigDecimal normalizeHours(BigDecimal hours) {
        if (hours == null) {
            return null;
        }
        if (hours.compareTo(BigDecimal.ZERO) < 0 || hours.compareTo(BigDecimal.valueOf(24)) > 0) {
            throw new BusinessException("每天可投入时间需在 0-24 小时之间");
        }
        return hours;
    }

    private String trimTo(String value, int max) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        return trimmed.length() > max ? trimmed.substring(0, max) : trimmed;
    }
}
