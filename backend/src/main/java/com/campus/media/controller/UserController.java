package com.campus.media.controller;

import com.campus.media.common.ApiResponse;
import com.campus.media.common.BusinessException;
import com.campus.media.common.Vos;
import com.campus.media.security.SecurityUtils;
import com.campus.media.service.UserService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/users")
public class UserController {

    public record ChangeRoleRequest(@NotBlank(message = "角色不能为空") String role) {
    }

    public record ChangeAdminRequest(boolean admin) {
    }

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping
    public ApiResponse<List<Vos.UserVO>> list(@RequestParam(required = false) String role,
                                              @RequestParam(required = false) String keyword) {
        if (!SecurityUtils.canManage()) {
            throw BusinessException.forbidden("只有管理员或超级管理员可以查看用户列表");
        }
        return ApiResponse.ok(userService.list(role, keyword));
    }

    @PatchMapping("/{id}/role")
    public ApiResponse<Vos.UserVO> changeRole(@PathVariable Long id,
                                              @Valid @RequestBody ChangeRoleRequest request) {
        return ApiResponse.ok(userService.changeRole(id, request.role(), SecurityUtils.currentUser()));
    }

    /** 授予/撤销管理员权限：与身份独立，学生也可以被授予 */
    @PatchMapping("/{id}/admin")
    public ApiResponse<Vos.UserVO> changeAdmin(@PathVariable Long id,
                                               @RequestBody ChangeAdminRequest request) {
        return ApiResponse.ok(userService.changeAdmin(id, request.admin(), SecurityUtils.currentUser()));
    }
}
