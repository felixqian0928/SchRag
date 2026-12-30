package com.campus.media.controller;

import com.campus.media.common.ApiResponse;
import com.campus.media.common.BusinessException;
import com.campus.media.common.Vos;
import com.campus.media.security.SecurityUtils;
import com.campus.media.service.MemberService;
import com.campus.media.service.UserService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 个人档案与工作状态。学生本人维护档案；老师只能查看（用于指派时判断适配度）。
 */
@RestController
@RequestMapping("/api/profile")
public class ProfileController {

    public record SkillRequest(String name, Integer proficiency) {
    }

    public record ProfileRequest(String gender, String studentNo, String college, String major, String className,
                                 String specialties,
                                 List<String> workIntents, BigDecimal dailyHours,
                                 LocalDate availableFrom, LocalDate availableTo,
                                 String workExperience, List<SkillRequest> skills) {
    }

    public record WorkStatusRequest(String workStatus) {
    }

    private final MemberService memberService;
    private final UserService userService;

    public ProfileController(MemberService memberService, UserService userService) {
        this.memberService = memberService;
        this.userService = userService;
    }

    /**
     * 更换头像：任何在册账号都能改自己的头像。
     */
    @PostMapping(value = "/avatar", consumes = "multipart/form-data")
    public ApiResponse<Vos.UserVO> updateAvatar(@RequestPart("avatar") MultipartFile avatar) {
        return ApiResponse.ok(userService.updateAvatar(SecurityUtils.currentUserId(), avatar));
    }

    @GetMapping("/me")
    public ApiResponse<Vos.MemberProfileVO> me() {
        Long userId = SecurityUtils.currentUserId();
        return ApiResponse.ok(memberService.detail(userId, SecurityUtils.currentUser()));
    }

    @GetMapping("/members")
    public ApiResponse<List<Vos.MemberProfileVO>> members(@RequestParam(required = false) String keyword) {
        if (!SecurityUtils.canManage()) {
            throw BusinessException.forbidden("只有管理员或超级管理员可以查看成员档案");
        }
        return ApiResponse.ok(memberService.list(keyword));
    }

    @GetMapping("/{userId}")
    public ApiResponse<Vos.MemberProfileVO> detail(@PathVariable Long userId) {
        return ApiResponse.ok(memberService.detail(userId, SecurityUtils.currentUser()));
    }

    @PutMapping
    public ApiResponse<Vos.MemberProfileVO> save(@RequestBody ProfileRequest request) {
        List<MemberService.SkillInput> skills = request.skills() == null ? List.of()
                : request.skills().stream()
                .map(skill -> new MemberService.SkillInput(skill.name(), skill.proficiency()))
                .toList();
        MemberService.ProfileInput input = new MemberService.ProfileInput(request.gender(),
                request.studentNo(), request.college(), request.major(), request.className(),
                request.specialties(), request.workIntents(),
                request.dailyHours(), request.availableFrom(), request.availableTo(),
                request.workExperience(), skills);
        return ApiResponse.ok(memberService.save(SecurityUtils.currentUserId(), input, SecurityUtils.currentUser()));
    }

    @PatchMapping("/work-status")
    public ApiResponse<Vos.UserVO> updateWorkStatus(@RequestBody WorkStatusRequest request) {
        return ApiResponse.ok(memberService.updateWorkStatus(SecurityUtils.currentUserId(), request.workStatus()));
    }
}
