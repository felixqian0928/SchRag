package com.campus.media.controller;

import com.campus.media.common.ApiResponse;
import com.campus.media.common.Vos;
import com.campus.media.config.AppProperties;
import com.campus.media.domain.SysUser;
import com.campus.media.security.SecurityUtils;
import com.campus.media.service.AuthService;
import com.campus.media.service.CacheService;
import com.campus.media.service.NotificationService;
import com.campus.media.service.PermissionService;
import com.campus.media.service.UserService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    public record RegisterRequest(@NotBlank(message = "账号不能为空") String username,
                                  @NotBlank(message = "密码不能为空") @Size(min = 6, message = "密码至少 6 位") String password,
                                  @NotBlank(message = "姓名不能为空") String realName,
                                  String role, String major, String className) {
    }

    public record LoginRequest(@NotBlank(message = "账号不能为空") String username,
                               @NotBlank(message = "密码不能为空") String password) {
    }

    private final AuthService authService;
    private final PermissionService permissionService;
    private final NotificationService notificationService;
    private final CacheService cacheService;
    private final AppProperties properties;
    private final UserService userService;

    public AuthController(AuthService authService, PermissionService permissionService,
                          NotificationService notificationService, CacheService cacheService,
                          AppProperties properties, UserService userService) {
        this.authService = authService;
        this.permissionService = permissionService;
        this.notificationService = notificationService;
        this.cacheService = cacheService;
        this.properties = properties;
        this.userService = userService;
    }

    @PostMapping("/register")
    public ApiResponse<Vos.UserVO> register(@Valid @RequestBody RegisterRequest request) {
        return ApiResponse.ok(authService.register(request.username(), request.password(), request.realName(),
                request.role(), null, null, null, request.major(), request.className(), null));
    }

    /**
     * 注册：可选身份（学生 / 老师）+ 姓名、性别、学号/工号、学院，学生还要填专业与班级，可选上传头像。
     * 注册后为"待加入组织"状态，需用组织邀请码申请加入，审批通过才算正式成员。
     */
    @PostMapping(value = "/register", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<Vos.UserVO> registerWithProfile(
            @RequestParam String username,
            @RequestParam String password,
            @RequestParam String realName,
            @RequestParam(required = false) String role,
            @RequestParam(required = false) String gender,
            @RequestParam(required = false) String studentNo,
            @RequestParam(required = false) String college,
            @RequestParam(required = false) String major,
            @RequestParam(required = false) String className,
            @RequestPart(value = "avatar", required = false) MultipartFile avatar) {
        return ApiResponse.ok(authService.register(username, password, realName, role, gender, studentNo,
                college, major, className, avatar));
    }

    @PostMapping("/login")
    public ApiResponse<Map<String, Object>> login(@Valid @RequestBody LoginRequest request) {
        AuthService.LoginResult result = authService.login(request.username(), request.password());
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("token", result.token());
        payload.put("user", result.user());
        return ApiResponse.ok(payload);
    }

    @GetMapping("/me")
    public ApiResponse<Map<String, Object>> me() {
        SysUser user = permissionService.requireUser(SecurityUtils.currentUserId());
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("user", userService.toVo(user));
        payload.put("unread", notificationService.unreadCount(user.getId()));
        return ApiResponse.ok(payload);
    }

    /**
     * 注销：把当前 token 写入 Redis 黑名单，TTL 覆盖 token 剩余有效期。
     * Redis 不可用时黑名单失效，前端丢弃 token 即可，不影响其他功能。
     */
    @PostMapping("/logout")
    public ApiResponse<Map<String, Object>> logout(
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        String token = authorization != null && authorization.startsWith("Bearer ")
                ? authorization.substring(7).trim() : null;
        boolean blacklisted = false;
        if (token != null && !token.isEmpty()) {
            cacheService.blacklistToken(token, Duration.ofHours(properties.getJwt().getTtlHours()));
            blacklisted = cacheService.isTokenBlacklisted(token);
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("blacklisted", blacklisted);
        payload.put("message", blacklisted
                ? "已注销，token 已加入黑名单"
                : "已注销；Redis 不可用，token 将在过期后自动失效");
        return ApiResponse.ok(payload);
    }
}
