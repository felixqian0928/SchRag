package com.campus.media.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.campus.media.common.BusinessException;
import com.campus.media.common.Vos;
import com.campus.media.domain.SysUser;
import com.campus.media.mapper.SysUserMapper;
import com.campus.media.security.AuthUser;
import com.campus.media.security.JwtService;
import com.campus.media.security.Role;
import com.campus.media.storage.FileStorageService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.util.Locale;
import java.util.Set;

@Service
public class AuthService {

    private static final Set<String> GENDERS = Set.of("MALE", "FEMALE", "OTHER", "UNKNOWN");
    private static final long AVATAR_MAX_BYTES = 5L * 1024 * 1024;

    public record LoginResult(String token, Vos.UserVO user) {
    }

    private final SysUserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final FileStorageService fileStorageService;
    private final UserService userService;

    public AuthService(SysUserMapper userMapper, PasswordEncoder passwordEncoder, JwtService jwtService,
                       FileStorageService fileStorageService, UserService userService) {
        this.userMapper = userMapper;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.fileStorageService = fileStorageService;
        this.userService = userService;
    }

    /**
     * 自助注册：可选身份（学生 / 老师），老师注册后并不自动拥有管理权限。
     * 注册后 joinStatus=PENDING，需要用组织邀请码申请加入，审批通过后才算正式成员。
     */
    @Transactional
    public Vos.UserVO register(String username, String rawPassword, String realName, String roleValue,
                               String gender, String studentNo, String college, String major, String className,
                               MultipartFile avatar) {
        String name = username == null ? "" : username.trim();
        if (name.length() < 3 || name.length() > 32) {
            throw new BusinessException("账号长度需在 3-32 个字符之间");
        }
        if (rawPassword == null || rawPassword.length() < 6) {
            throw new BusinessException("密码至少 6 位");
        }
        if (!StringUtils.hasText(realName)) {
            throw new BusinessException("请填写真实姓名");
        }
        Role role = StringUtils.hasText(roleValue) ? Role.of(roleValue) : Role.STUDENT;
        if (role == Role.OWNER) {
            throw new BusinessException("超级管理员身份不能自助注册");
        }
        String genderValue = StringUtils.hasText(gender) ? gender.trim().toUpperCase(Locale.ROOT) : "UNKNOWN";
        if (!GENDERS.contains(genderValue)) {
            throw new BusinessException("性别取值不合法");
        }
        if (role == Role.STUDENT) {
            if (!StringUtils.hasText(major) || !StringUtils.hasText(className)) {
                throw new BusinessException("学生注册需要填写专业与班级");
            }
        }
        Long exists = userMapper.selectCount(new LambdaQueryWrapper<SysUser>().eq(SysUser::getUsername, name));
        if (exists != null && exists > 0) {
            throw new BusinessException("该账号已被注册");
        }
        SysUser user = new SysUser();
        user.setUsername(name);
        user.setPassword(passwordEncoder.encode(rawPassword));
        user.setRealName(realName.trim());
        // 自助注册只有身份，没有管理权限；管理员权限由超级管理员授予
        user.setRole(role.name());
        user.setAdminFlag(0);
        user.setStatus(1);
        user.setGender(genderValue);
        user.setStudentNo(trimTo(studentNo, 40));
        user.setCollege(trimTo(college, 80));
        user.setMajor(trimTo(major, 80));
        user.setClassName(trimTo(className, 80));
        user.setWorkStatus(SysUser.WORK_STATUS_WORKING);
        user.setJoinStatus(SysUser.JOIN_PENDING);
        if (avatar != null && !avatar.isEmpty()) {
            if (avatar.getSize() > AVATAR_MAX_BYTES) {
                throw new BusinessException("头像不能超过 5MB");
            }
            String contentType = avatar.getContentType() == null ? "" : avatar.getContentType().toLowerCase(Locale.ROOT);
            if (!contentType.startsWith("image/")) {
                throw new BusinessException("头像只能是图片文件");
            }
            user.setAvatarPath(fileStorageService.store(avatar).relativePath());
        }
        userMapper.insert(user);
        return userService.toVo(user);
    }

    public LoginResult login(String username, String rawPassword) {
        SysUser user = userMapper.selectOne(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getUsername, username == null ? "" : username.trim()));
        if (user == null || !passwordEncoder.matches(rawPassword == null ? "" : rawPassword, user.getPassword())) {
            throw new BusinessException(401, "账号或密码错误");
        }
        if (!Integer.valueOf(1).equals(user.getStatus())) {
            throw new BusinessException(403, "账号已被停用，请联系管理员");
        }
        Role role = Role.of(user.getRole());
        AuthUser authUser = new AuthUser(user.getId(), user.getUsername(), user.getRealName(), role,
                user.adminGranted());
        return new LoginResult(jwtService.issue(authUser), userService.toVo(user));
    }

    private String trimTo(String value, int max) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.length() > max ? trimmed.substring(0, max) : trimmed;
    }
}
