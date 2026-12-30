package com.campus.media.controller;

import com.campus.media.common.ApiResponse;
import com.campus.media.common.BusinessException;
import com.campus.media.common.Vos;
import com.campus.media.security.SecurityUtils;
import com.campus.media.service.ArticleService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/articles")
public class ArticleController {

    public record ArticleCreateRequest(@NotNull(message = "请选择活动") Long activityId,
                                       @NotBlank(message = "请填写标题") String title, String content) {
    }

    public record ArticleSaveRequest(String title, String content, String changeNote) {
    }

    public record ArticleSubmitRequest(String title, String content, String changeNote) {
    }

    public record ReviewRequest(String result, String reason) {
    }

    private final ArticleService articleService;

    public ArticleController(ArticleService articleService) {
        this.articleService = articleService;
    }

    @GetMapping
    public ApiResponse<List<Vos.ArticleVO>> list(@RequestParam(required = false) Long activityId,
                                                 @RequestParam(required = false) String status,
                                                 @RequestParam(defaultValue = "false") boolean mine) {
        Long authorId = mine ? SecurityUtils.currentUserId() : null;
        return ApiResponse.ok(articleService.query(activityId, status, authorId, SecurityUtils.currentUser()));
    }

    @GetMapping("/pending")
    public ApiResponse<List<Vos.ArticleVO>> pending() {
        if (!SecurityUtils.canManage()) {
            throw BusinessException.forbidden("只有管理员或超级管理员可以查看待审核稿件");
        }
        return ApiResponse.ok(articleService.pending(SecurityUtils.currentUser()));
    }

    @GetMapping("/{id}")
    public ApiResponse<Vos.ArticleVO> detail(@PathVariable Long id) {
        return ApiResponse.ok(articleService.detail(id, SecurityUtils.currentUser()));
    }

    @GetMapping("/{id}/versions")
    public ApiResponse<List<Vos.ArticleVersionVO>> versions(@PathVariable Long id) {
        return ApiResponse.ok(articleService.versions(id, SecurityUtils.currentUser()));
    }

    @DeleteMapping("/{id}/versions/{versionNo}")
    public ApiResponse<Void> deleteVersion(@PathVariable Long id, @PathVariable Integer versionNo) {
        articleService.deleteVersion(id, versionNo, SecurityUtils.currentUser());
        return ApiResponse.ok(null);
    }

    @PostMapping
    public ApiResponse<Vos.ArticleVO> create(@Valid @RequestBody ArticleCreateRequest request) {
        return ApiResponse.ok(articleService.create(request.activityId(), request.title(), request.content(),
                SecurityUtils.currentUser()));
    }

    @PutMapping("/{id}")
    public ApiResponse<Vos.ArticleVO> save(@PathVariable Long id, @RequestBody ArticleSaveRequest request) {
        return ApiResponse.ok(articleService.save(id, request.title(), request.content(), request.changeNote(),
                SecurityUtils.currentUser()));
    }

    @PostMapping("/{id}/submit")
    public ApiResponse<Vos.ArticleVO> submit(@PathVariable Long id, @RequestBody ArticleSubmitRequest request) {
        return ApiResponse.ok(articleService.submit(id, request.title(), request.content(), request.changeNote(),
                SecurityUtils.currentUser()));
    }

    @PostMapping("/{id}/review")
    public ApiResponse<Vos.ArticleVO> review(@PathVariable Long id, @RequestBody ReviewRequest request) {
        return ApiResponse.ok(articleService.review(id, request.result(), request.reason(),
                SecurityUtils.currentUser()));
    }
}
