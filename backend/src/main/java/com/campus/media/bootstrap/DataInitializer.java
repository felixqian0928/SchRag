package com.campus.media.bootstrap;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.campus.media.config.AppProperties;
import com.campus.media.domain.Activity;
import com.campus.media.domain.MemberProfile;
import com.campus.media.domain.MemberSkill;
import com.campus.media.domain.Organization;
import com.campus.media.domain.SysUser;
import com.campus.media.domain.WorkNode;
import com.campus.media.mapper.ActivityMapper;
import com.campus.media.mapper.MemberProfileMapper;
import com.campus.media.mapper.MemberSkillMapper;
import com.campus.media.mapper.OrganizationMapper;
import com.campus.media.mapper.SysUserMapper;
import com.campus.media.mapper.WorkNodeMapper;
import com.campus.media.security.Role;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 首次启动初始化：组织与邀请码、三个初始账号（超级管理员 / 管理员 / 普通学生）、
 * 两个演示学生的档案与技能，以及一个演示活动与工作节点。
 * 生产环境请把 app.bootstrap.demo-data 关掉，并立即修改初始密码与邀请码。
 */
@Component
public class DataInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DataInitializer.class);
    private static final String DEFAULT_INVITE_CODE = "CAMPUS2025";

    private final AppProperties properties;
    private final SysUserMapper userMapper;
    private final ActivityMapper activityMapper;
    private final WorkNodeMapper workNodeMapper;
    private final OrganizationMapper organizationMapper;
    private final MemberProfileMapper profileMapper;
    private final MemberSkillMapper skillMapper;
    private final PasswordEncoder passwordEncoder;

    public DataInitializer(AppProperties properties, SysUserMapper userMapper, ActivityMapper activityMapper,
                           WorkNodeMapper workNodeMapper, OrganizationMapper organizationMapper,
                           MemberProfileMapper profileMapper, MemberSkillMapper skillMapper,
                           PasswordEncoder passwordEncoder) {
        this.properties = properties;
        this.userMapper = userMapper;
        this.activityMapper = activityMapper;
        this.workNodeMapper = workNodeMapper;
        this.organizationMapper = organizationMapper;
        this.profileMapper = profileMapper;
        this.skillMapper = skillMapper;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (!properties.getBootstrap().isEnabled()) {
            return;
        }
        ensureOrganization();
        Long userCount = userMapper.selectCount(null);
        if (userCount == null || userCount == 0) {
            SysUser owner = createUser("owner", "123456", "张老师（超级管理员）", Role.OWNER, "UNKNOWN", "T2001", "指导教师", true);
            createUser("admin", "123456", "李老师（管理员）", Role.TEACHER, "FEMALE", "T2002", "指导教师", true);
            SysUser student = createUser("student", "123456", "王同学", Role.STUDENT, "MALE", "20230001", "新闻传播学院", false);
            SysUser student2 = createUser("student2", "123456", "陈同学", Role.STUDENT, "FEMALE", "20230002", "数字媒体学院", false);
            log.info("已初始化初始账号：owner / admin / student / student2，统一初始密码 123456，邀请码 {}",
                    DEFAULT_INVITE_CODE);
            if (properties.getBootstrap().isDemoData()) {
                seedProfile(student, "摄影,海报设计", "摄影,平面设计", "校运会摄影、迎新晚会海报",
                        new String[][]{{"摄影", "5"}, {"新闻写作", "3"}, {"平面设计", "4"}});
                seedProfile(student2, "视频剪辑,公众号排版", "视频剪辑,排版,摄像", "毕业季短视频剪辑、公众号日常排版",
                        new String[][]{{"视频剪辑", "5"}, {"摄像", "4"}, {"排版", "4"}});
                createDemoActivity(owner, student, student2);
            }
        } else if (properties.getBootstrap().isDemoData()) {
            topUpDemoProfiles();
            if (activityMapper.selectCount(null) == null || activityMapper.selectCount(null) == 0) {
                SysUser owner = userMapper.selectOne(new LambdaQueryWrapper<SysUser>()
                        .eq(SysUser::getRole, Role.OWNER.name()).last("limit 1"));
                createDemoActivity(owner, null, null);
            }
        }
    }

    private void ensureOrganization() {
        Long count = organizationMapper.selectCount(null);
        if (count != null && count > 0) {
            return;
        }
        Organization organization = new Organization();
        organization.setName("校园媒体中心");
        organization.setInviteCode(DEFAULT_INVITE_CODE);
        organizationMapper.insert(organization);
        log.info("已创建组织「校园媒体中心」，默认邀请码 {}", DEFAULT_INVITE_CODE);
    }

    /** 老库升级：演示账号缺少档案时补一份，方便直接体验指派与 AI 推荐。 */
    private void topUpDemoProfiles() {
        SysUser student = userMapper.selectOne(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getUsername, "student").last("limit 1"));
        if (student != null && profileMapper.selectCount(new LambdaQueryWrapper<MemberProfile>()
                .eq(MemberProfile::getUserId, student.getId())) == 0) {
            seedProfile(student, "摄影,海报设计", "摄影,平面设计", "校运会摄影、迎新晚会海报",
                    new String[][]{{"摄影", "5"}, {"新闻写作", "3"}, {"平面设计", "4"}});
        }
        SysUser student2 = userMapper.selectOne(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getUsername, "student2").last("limit 1"));
        if (student2 != null && profileMapper.selectCount(new LambdaQueryWrapper<MemberProfile>()
                .eq(MemberProfile::getUserId, student2.getId())) == 0) {
            seedProfile(student2, "视频剪辑,公众号排版", "视频剪辑,排版,摄像", "毕业季短视频剪辑、公众号日常排版",
                    new String[][]{{"视频剪辑", "5"}, {"摄像", "4"}, {"排版", "4"}});
        }
    }

    private SysUser createUser(String username, String rawPassword, String realName, Role role,
                               String gender, String studentNo, String college, boolean admin) {
        SysUser user = new SysUser();
        user.setUsername(username);
        user.setPassword(passwordEncoder.encode(rawPassword));
        user.setRealName(realName);
        user.setRole(role.name());
        user.setAdminFlag(admin ? 1 : 0);
        user.setStatus(1);
        user.setGender(gender);
        user.setStudentNo(studentNo);
        user.setCollege(college);
        user.setWorkStatus(SysUser.WORK_STATUS_WORKING);
        user.setJoinStatus(SysUser.JOIN_ACTIVE);
        userMapper.insert(user);
        return user;
    }

    private void seedProfile(SysUser user, String specialties, String intents, String experience,
                             String[][] skills) {
        if (user == null) {
            return;
        }
        if (!SysUser.JOIN_ACTIVE.equals(user.getJoinStatus())) {
            user.setJoinStatus(SysUser.JOIN_ACTIVE);
            userMapper.updateById(user);
        }
        MemberProfile profile = new MemberProfile();
        profile.setUserId(user.getId());
        profile.setSpecialties(specialties);
        profile.setWorkIntents(intents);
        profile.setDailyHours(BigDecimal.valueOf(3));
        profile.setAvailableFrom(LocalDate.now());
        profile.setAvailableTo(LocalDate.now().plusMonths(6));
        profile.setWorkExperience(experience);
        profileMapper.insert(profile);
        for (String[] skill : skills) {
            MemberSkill entity = new MemberSkill();
            entity.setUserId(user.getId());
            entity.setSkillName(skill[0]);
            entity.setProficiency(Integer.parseInt(skill[1]));
            skillMapper.insert(entity);
        }
        log.info("已为 {} 初始化演示档案与技能", user.getRealName());
    }

    private void createDemoActivity(SysUser owner, SysUser student, SysUser student2) {
        LocalDateTime showTime = LocalDateTime.now().plusDays(7).withHour(19).withMinute(0).withSecond(0).withNano(0);
        Activity activity = new Activity();
        activity.setTitle("十佳歌手大赛");
        activity.setDescription("校园十佳歌手大赛决赛，含开场致辞、选手演唱、评委点评与颁奖环节，需要宣传、摄影、撰稿与排版协同。");
        activity.setStartTime(showTime);
        activity.setLocation("大学生活动中心");
        activity.setStatus(Activity.STATUS_ONGOING);
        activity.setCreatedBy(owner == null ? 1L : owner.getId());
        activityMapper.insert(activity);

        createNode(activity.getId(), "活动前宣传", "PRE_PROMOTION", student,
                showTime.minusDays(4), showTime.minusDays(2), "发布预热海报与推文");
        createNode(activity.getId(), "现场实拍", "ON_SITE", student2,
                showTime.minusHours(2), showTime.plusHours(3), "拍摄舞台、观众席与颁奖环节");
        createNode(activity.getId(), "宣传稿撰写", "WRITING", student,
                showTime.plusHours(1), showTime.plusHours(8), "决赛结束后 8 小时内交稿");
        createNode(activity.getId(), "排版发布", "LAYOUT", student2,
                showTime.plusDays(1), showTime.plusDays(2), "公众号排版与推送");
        log.info("已创建演示活动《{}》及 4 个工作节点", activity.getTitle());
    }

    private void createNode(Long activityId, String name, String type, SysUser assignee,
                            LocalDateTime start, LocalDateTime end, String remark) {
        SysUser target = assignee;
        if (target == null) {
            target = userMapper.selectOne(new LambdaQueryWrapper<SysUser>()
                    .eq(SysUser::getRole, Role.STUDENT.name()).last("limit 1"));
        }
        if (target == null) {
            log.warn("没有可指派的普通学生账号，跳过演示节点：{}", name);
            return;
        }
        WorkNode node = new WorkNode();
        node.setActivityId(activityId);
        node.setName(name);
        node.setType(type);
        node.setAssigneeId(target.getId());
        node.setStartTime(start);
        node.setEndTime(end);
        node.setStatus(WorkNode.STATUS_ASSIGNED);
        node.setRemark(remark);
        workNodeMapper.insert(node);
    }
}
