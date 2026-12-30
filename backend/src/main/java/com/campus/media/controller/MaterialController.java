package com.campus.media.controller;

import com.campus.media.common.ApiResponse;
import com.campus.media.common.BusinessException;
import com.campus.media.common.Vos;
import com.campus.media.security.SecurityUtils;
import com.campus.media.service.MaterialService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.List;

@RestController
@RequestMapping("/api/materials")
public class MaterialController {

    public record ReviewRequest(String result, String reason) {
    }

    public record TagRequest(String tagName, String source) {
    }

    private final MaterialService materialService;

    public MaterialController(MaterialService materialService) {
        this.materialService = materialService;
    }

    /**
     * 正式素材库：只含审批通过的素材，支持按活动/节点/类型/标签/关键词检索。
     */
    @GetMapping("/library")
    public ApiResponse<List<Vos.MaterialVO>> library(@RequestParam(required = false) Long activityId,
                                                     @RequestParam(required = false) Long workNodeId,
                                                     @RequestParam(required = false) String fileType,
                                                     @RequestParam(required = false) String tag,
                                                     @RequestParam(required = false) String keyword) {
        return ApiResponse.ok(materialService.query(
                new MaterialService.MaterialQuery(activityId, workNodeId, null, "APPROVED", fileType, tag, keyword),
                SecurityUtils.currentUser()));
    }

    @GetMapping("/mine")
    public ApiResponse<List<Vos.MaterialVO>> mine(@RequestParam(required = false) String status) {
        Long userId = SecurityUtils.currentUserId();
        return ApiResponse.ok(materialService.query(
                new MaterialService.MaterialQuery(null, null, userId, status, null, null, null),
                SecurityUtils.currentUser()));
    }

    @GetMapping("/pending")
    public ApiResponse<List<Vos.MaterialVO>> pending() {
        if (!SecurityUtils.canManage()) {
            throw BusinessException.forbidden("只有管理员或超级管理员可以查看待审批列表");
        }
        return ApiResponse.ok(materialService.pending(SecurityUtils.currentUser()));
    }

    @GetMapping("/{id}")
    public ApiResponse<Vos.MaterialVO> detail(@PathVariable Long id) {
        return ApiResponse.ok(materialService.detail(id, SecurityUtils.currentUser()));
    }

    @GetMapping("/{id}/versions")
    public ApiResponse<List<Vos.VersionVO>> versions(@PathVariable Long id) {
        return ApiResponse.ok(materialService.versions(id, SecurityUtils.currentUser()));
    }

    @GetMapping("/{id}/reviews")
    public ApiResponse<List<Vos.ReviewVO>> reviews(@PathVariable Long id) {
        return ApiResponse.ok(materialService.reviews(id, SecurityUtils.currentUser()));
    }

    @PostMapping(consumes = "multipart/form-data")
    public ApiResponse<List<Vos.MaterialVO>> upload(@RequestParam Long workNodeId,
                                                    @RequestParam String title,
                                                    @RequestParam(required = false) String description,
                                                    @RequestPart(value = "files", required = false)
                                                    List<MultipartFile> files,
                                                    @RequestPart(value = "file", required = false) MultipartFile file) {
        List<MultipartFile> all = new ArrayList<>();
        if (files != null) {
            all.addAll(files);
        }
        if (file != null && !file.isEmpty()) {
            all.add(file);
        }
        return ApiResponse.ok(materialService.saveDrafts(workNodeId, title, description, all,
                SecurityUtils.currentUser()));
    }

    @PostMapping("/{id}/submit")
    public ApiResponse<Vos.MaterialVO> submit(@PathVariable Long id) {
        return ApiResponse.ok(materialService.submitForReview(id, SecurityUtils.currentUser()));
    }

    @PostMapping(value = "/{id}/resubmit", consumes = "multipart/form-data")
    public ApiResponse<Vos.MaterialVO> resubmit(@PathVariable Long id,
                                                @RequestParam(required = false) String description,
                                                @RequestParam(required = false) String changeNote,
                                                @RequestPart(value = "file", required = false) MultipartFile file) {
        return ApiResponse.ok(materialService.resubmit(id, description, changeNote, file,
                SecurityUtils.currentUser()));
    }

    @PostMapping("/{id}/review")
    public ApiResponse<Vos.MaterialVO> review(@PathVariable Long id, @RequestBody ReviewRequest request) {
        return ApiResponse.ok(materialService.review(id, request.result(), request.reason(),
                SecurityUtils.currentUser()));
    }

    @PostMapping("/{id}/tags")
    public ApiResponse<List<Vos.TagVO>> addTag(@PathVariable Long id, @RequestBody TagRequest request) {
        return ApiResponse.ok(materialService.addTag(id, request.tagName(), request.source(),
                SecurityUtils.currentUser()));
    }

    @DeleteMapping("/{id}/tags/{tagName}")
    public ApiResponse<List<Vos.TagVO>> removeTag(@PathVariable Long id, @PathVariable String tagName) {
        return ApiResponse.ok(materialService.removeTag(id, tagName, SecurityUtils.currentUser()));
    }

    /**
     * 删除已入库素材：软删除，行保留用于留痕，上传者会收到通知。
     */
    @DeleteMapping("/{id}")
    public ApiResponse<Vos.MaterialVO> delete(@PathVariable Long id) {
        return ApiResponse.ok(materialService.delete(id, SecurityUtils.currentUser()));
    }
}
