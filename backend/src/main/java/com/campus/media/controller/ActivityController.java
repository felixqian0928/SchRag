package com.campus.media.controller;

import com.campus.media.ai.RagService;
import com.campus.media.common.ApiResponse;
import com.campus.media.common.Vos;
import com.campus.media.security.SecurityUtils;
import com.campus.media.service.ActivityService;
import com.campus.media.service.ArticleService;
import com.campus.media.service.MaterialService;
import com.campus.media.service.WorkNodeService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/activities")
public class ActivityController {

    public record ActivityRequest(@NotBlank(message = "活动名称不能为空") String title,
                                  String description, LocalDateTime startTime, String location) {
    }

    public record NodeRequest(@NotBlank(message = "节点名称不能为空") String name, String type,
                              Long assigneeId, LocalDateTime startTime, LocalDateTime endTime, String remark) {
    }

    private final ActivityService activityService;
    private final WorkNodeService workNodeService;
    private final MaterialService materialService;
    private final ArticleService articleService;
    private final RagService ragService;

    public ActivityController(ActivityService activityService, WorkNodeService workNodeService,
                              MaterialService materialService, ArticleService articleService,
                              RagService ragService) {
        this.activityService = activityService;
        this.workNodeService = workNodeService;
        this.materialService = materialService;
        this.articleService = articleService;
        this.ragService = ragService;
    }

    @GetMapping
    public ApiResponse<List<Vos.ActivityVO>> list(@RequestParam(required = false) String status,
                                                  @RequestParam(required = false) String keyword) {
        return ApiResponse.ok(activityService.list(status, keyword));
    }

    @GetMapping("/{id}")
    public ApiResponse<Vos.ActivityVO> detail(@PathVariable Long id) {
        return ApiResponse.ok(activityService.detail(id));
    }

    @PostMapping
    public ApiResponse<Vos.ActivityVO> create(@Valid @RequestBody ActivityRequest request) {
        return ApiResponse.ok(activityService.create(request.title(), request.description(),
                request.startTime(), request.location(), SecurityUtils.currentUser()));
    }

    @PutMapping("/{id}")
    public ApiResponse<Vos.ActivityVO> update(@PathVariable Long id, @Valid @RequestBody ActivityRequest request) {
        return ApiResponse.ok(activityService.update(id, request.title(), request.description(),
                request.startTime(), request.location(), SecurityUtils.currentUser()));
    }

    @PostMapping("/{id}/archive")
    public ApiResponse<Vos.ActivityVO> archive(@PathVariable Long id) {
        return ApiResponse.ok(activityService.archive(id, SecurityUtils.currentUser()));
    }

    @GetMapping("/{id}/nodes")
    public ApiResponse<List<Vos.NodeVO>> nodes(@PathVariable Long id) {
        activityService.require(id);
        return ApiResponse.ok(workNodeService.listByActivity(id));
    }

    @PostMapping("/{id}/nodes")
    public ApiResponse<Vos.NodeVO> createNode(@PathVariable Long id, @Valid @RequestBody NodeRequest request) {
        return ApiResponse.ok(workNodeService.create(id, request.name(), request.type(), request.assigneeId(),
                request.startTime(), request.endTime(), request.remark(), SecurityUtils.currentUser()));
    }

    @GetMapping("/{id}/materials")
    public ApiResponse<List<Vos.MaterialVO>> materials(@PathVariable Long id,
                                                       @RequestParam(required = false) Long workNodeId,
                                                       @RequestParam(required = false) String status,
                                                       @RequestParam(required = false) String fileType,
                                                       @RequestParam(required = false) String tag,
                                                       @RequestParam(required = false) String keyword) {
        activityService.require(id);
        return ApiResponse.ok(materialService.query(
                new MaterialService.MaterialQuery(id, workNodeId, null, status, fileType, tag, keyword),
                SecurityUtils.currentUser()));
    }

    @GetMapping("/{id}/articles")
    public ApiResponse<List<Vos.ArticleVO>> articles(@PathVariable Long id,
                                                     @RequestParam(required = false) String status) {
        activityService.require(id);
        return ApiResponse.ok(articleService.query(id, status, null, SecurityUtils.currentUser()));
    }

    /**
     * 撰稿页左侧"可引用的已入库素材"。
     */
    @GetMapping("/{id}/reference-materials")
    public ApiResponse<List<Map<String, Object>>> referenceMaterials(@PathVariable Long id,
                                                                     @RequestParam(defaultValue = "20") int limit) {
        activityService.require(id);
        return ApiResponse.ok(ragService.referenceMaterials(id, limit));
    }
}
