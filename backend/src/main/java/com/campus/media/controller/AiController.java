package com.campus.media.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.campus.media.ai.AiRecognitionService;
import com.campus.media.ai.RagService;
import com.campus.media.common.ApiResponse;
import com.campus.media.common.BusinessException;
import com.campus.media.common.Vos;
import com.campus.media.domain.AiTaskLog;
import com.campus.media.domain.Material;
import com.campus.media.mapper.AiTaskLogMapper;
import com.campus.media.security.SecurityUtils;
import com.campus.media.service.MaterialService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/api/ai")
public class AiController {

    public record DraftRequest(Long activityId, String keywords, String tone) {
    }

    public record PolishRequest(String content, String instruction) {
    }

    private final MaterialService materialService;
    private final AiRecognitionService aiRecognitionService;
    private final RagService ragService;
    private final AiTaskLogMapper taskLogMapper;

    public AiController(MaterialService materialService, AiRecognitionService aiRecognitionService,
                        RagService ragService, AiTaskLogMapper taskLogMapper) {
        this.materialService = materialService;
        this.aiRecognitionService = aiRecognitionService;
        this.ragService = ragService;
        this.taskLogMapper = taskLogMapper;
    }

    /**
     * 素材内容识别 + 标签建议（结果只作为建议落库，需学生在提交前确认/修改）。
     */
    @PostMapping({"/materials/{id}/tags", "/materials/{id}/tags/suggest"})
    public ApiResponse<Vos.AiTagSuggestion> suggestTags(@PathVariable Long id) {
        Material material = materialService.require(id);
        Long userId = SecurityUtils.currentUserId();
        if (!material.getUploaderId().equals(userId) && !SecurityUtils.canManage()) {
            throw BusinessException.forbidden("只能对自己提交的素材做 AI 识别");
        }
        return ApiResponse.ok(aiRecognitionService.recognizeAndTag(material, userId));
    }

    /**
     * 语义检索（RAG 检索段）：只在已入库素材/已通过稿件/活动信息里检索，
     * 支持按活动、业务类型、素材类型、标签、时间范围过滤。
     */
    @GetMapping("/search")
    public ApiResponse<List<Vos.AiSearchHit>> search(@RequestParam String query,
                                                     @RequestParam(required = false) Long activityId,
                                                     @RequestParam(required = false) String bizType,
                                                     @RequestParam(required = false) String fileType,
                                                     @RequestParam(required = false) String tag,
                                                     @RequestParam(required = false)
                                                     @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
                                                     LocalDateTime from,
                                                     @RequestParam(required = false)
                                                     @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
                                                     LocalDateTime to,
                                                     @RequestParam(required = false) Integer topK) {
        return ApiResponse.ok(ragService.search(new RagService.SearchRequest(
                query, activityId, bizType, fileType, tag, from, to, topK)));
    }

    @PostMapping("/articles/draft")
    public ApiResponse<Vos.AiDraft> draft(@RequestBody DraftRequest request) {
        if (request.activityId() == null) {
            throw new BusinessException("请先选择活动");
        }
        return ApiResponse.ok(ragService.draft(request.activityId(), request.keywords(), request.tone(),
                SecurityUtils.currentUser()));
    }

    @PostMapping("/articles/polish")
    public ApiResponse<Vos.AiPolish> polish(@RequestBody PolishRequest request) {
        return ApiResponse.ok(ragService.polish(request.content(), request.instruction(),
                SecurityUtils.currentUser()));
    }

    /**
     * AI 调用留痕查询（答辩时说明"AI 可追溯"用）。
     */
    @GetMapping("/tasks")
    public ApiResponse<List<AiTaskLog>> tasks(@RequestParam(required = false) Long materialId,
                                              @RequestParam(defaultValue = "20") int limit) {
        LambdaQueryWrapper<AiTaskLog> wrapper = new LambdaQueryWrapper<AiTaskLog>()
                .orderByDesc(AiTaskLog::getId)
                .last("limit " + Math.min(Math.max(limit, 1), 100));
        if (materialId != null) {
            wrapper.eq(AiTaskLog::getMaterialId, materialId);
        }
        if (!SecurityUtils.canManage()) {
            wrapper.eq(AiTaskLog::getOperatorId, SecurityUtils.currentUserId());
        }
        return ApiResponse.ok(taskLogMapper.selectList(wrapper));
    }
}
