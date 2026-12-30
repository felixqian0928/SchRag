package com.campus.media.controller;

import com.campus.media.common.ApiResponse;
import com.campus.media.common.BusinessException;
import com.campus.media.common.Vos;
import com.campus.media.security.SecurityUtils;
import com.campus.media.service.OrgService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 组织邀请码与学生加入申请。邀请码只对超级管理员/管理员可见，学生侧只传值不读取。
 */
@RestController
@RequestMapping("/api/org")
public class OrgController {

    public record ApplyRequest(String inviteCode, String remark) {
    }

    public record InviteRequest(String inviteCode) {
    }

    public record ReviewRequest(String result, String reason) {
    }

    private final OrgService orgService;

    public OrgController(OrgService orgService) {
        this.orgService = orgService;
    }

    @GetMapping("/invite")
    public ApiResponse<Vos.InviteVO> invite() {
        return ApiResponse.ok(orgService.invite(SecurityUtils.currentUser()));
    }

    @PutMapping("/invite")
    public ApiResponse<Vos.InviteVO> rotateInvite(@RequestBody(required = false) InviteRequest request) {
        return ApiResponse.ok(orgService.rotateInvite(request == null ? null : request.inviteCode(),
                SecurityUtils.currentUser()));
    }

    @PostMapping("/apply")
    public ApiResponse<Vos.JoinApplicationVO> apply(@RequestBody ApplyRequest request) {
        return ApiResponse.ok(orgService.apply(SecurityUtils.currentUserId(),
                request.inviteCode(), request.remark()));
    }

    @GetMapping("/application/mine")
    public ApiResponse<Vos.JoinApplicationVO> mine() {
        return ApiResponse.ok(orgService.latest(SecurityUtils.currentUserId()));
    }

    @GetMapping("/applications")
    public ApiResponse<List<Vos.JoinApplicationVO>> applications(@RequestParam(required = false) String status) {
        return ApiResponse.ok(orgService.applications(status, SecurityUtils.currentUser()));
    }

    @PostMapping("/applications/{id}/review")
    public ApiResponse<Vos.JoinApplicationVO> review(@PathVariable Long id, @RequestBody ReviewRequest request) {
        return ApiResponse.ok(orgService.review(id, request.result(), request.reason(),
                SecurityUtils.currentUser()));
    }
}
