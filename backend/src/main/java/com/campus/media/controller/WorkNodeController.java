package com.campus.media.controller;

import com.campus.media.ai.AiAssignmentService;
import com.campus.media.common.ApiResponse;
import com.campus.media.common.Vos;
import com.campus.media.security.SecurityUtils;
import com.campus.media.service.AssignmentService;
import com.campus.media.service.WorkNodeService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/api/nodes")
public class WorkNodeController {

    public record NodeUpdateRequest(String name, String type, Long assigneeId,
                                    LocalDateTime startTime, LocalDateTime endTime, String remark) {
    }

    public record NodeStatusRequest(String status) {
    }

    public record WorkerRequest(Long userId, boolean force, LocalDateTime startTime, LocalDateTime endTime) {
    }

    private final WorkNodeService workNodeService;
    private final AssignmentService assignmentService;
    private final AiAssignmentService aiAssignmentService;

    public WorkNodeController(WorkNodeService workNodeService, AssignmentService assignmentService,
                              AiAssignmentService aiAssignmentService) {
        this.workNodeService = workNodeService;
        this.assignmentService = assignmentService;
        this.aiAssignmentService = aiAssignmentService;
    }

    @GetMapping("/mine")
    public ApiResponse<List<Vos.NodeVO>> mine() {
        return ApiResponse.ok(workNodeService.listMine(SecurityUtils.currentUserId()));
    }

    @GetMapping("/{id}")
    public ApiResponse<Vos.NodeVO> detail(@PathVariable Long id) {
        return ApiResponse.ok(workNodeService.detail(id, SecurityUtils.currentUser()));
    }

    @PutMapping("/{id}")
    public ApiResponse<Vos.NodeVO> update(@PathVariable Long id, @RequestBody NodeUpdateRequest request) {
        return ApiResponse.ok(workNodeService.update(id, request.name(), request.type(), request.assigneeId(),
                request.startTime(), request.endTime(), request.remark(), SecurityUtils.currentUser()));
    }

    @PatchMapping("/{id}/status")
    public ApiResponse<Vos.NodeVO> updateStatus(@PathVariable Long id, @RequestBody NodeStatusRequest request) {
        return ApiResponse.ok(workNodeService.updateStatus(id, request.status(), SecurityUtils.currentUser()));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        workNodeService.delete(id, SecurityUtils.currentUser());
        return ApiResponse.ok();
    }

    /**
     * 指派弹窗：AI 活动/节点分析 + 候选人（含空闲/忙碌/不工作与档案标签）。
     * start/end 不传时用节点自身时间段。
     */
    @GetMapping("/{id}/candidates")
    public ApiResponse<Vos.AssignmentPlanVO> candidates(@PathVariable Long id,
                                                        @RequestParam(required = false)
                                                        @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
                                                        LocalDateTime start,
                                                        @RequestParam(required = false)
                                                        @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
                                                        LocalDateTime end) {
        return ApiResponse.ok(aiAssignmentService.plan(id, start, end, SecurityUtils.currentUser()));
    }

    @GetMapping("/{id}/workers")
    public ApiResponse<List<Vos.NodeWorkerVO>> workers(@PathVariable Long id) {
        workNodeService.detail(id, SecurityUtils.currentUser());
        return ApiResponse.ok(assignmentService.workersOf(workNodeService.require(id)));
    }

    @PostMapping("/{id}/workers")
    public ApiResponse<Vos.NodeWorkerVO> addWorker(@PathVariable Long id, @RequestBody WorkerRequest request) {
        return ApiResponse.ok(assignmentService.addWorker(id, request.userId(), request.force(),
                request.startTime(), request.endTime(), SecurityUtils.currentUser()));
    }

    @DeleteMapping("/{id}/workers/{userId}")
    public ApiResponse<Void> removeWorker(@PathVariable Long id, @PathVariable Long userId) {
        assignmentService.removeWorker(id, userId, SecurityUtils.currentUser());
        return ApiResponse.ok();
    }
}
