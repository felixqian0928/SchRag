package com.campus.media.ai;

import com.campus.media.common.BusinessException;
import com.campus.media.common.Vos;
import com.campus.media.domain.Activity;
import com.campus.media.domain.AiTaskLog;
import com.campus.media.domain.WorkNode;
import com.campus.media.mapper.ActivityMapper;
import com.campus.media.mapper.AiTaskLogMapper;
import com.campus.media.mapper.WorkNodeMapper;
import com.campus.media.security.AuthUser;
import com.campus.media.service.AssignmentService;
import com.campus.media.service.MemberService;
import com.campus.media.service.PermissionService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 指派前的 AI 辅助：理解活动/节点要求，再对"工作"状态的学生给出适配简述。
 * 与项目其他 AI 能力一致——只产出建议，不自动指派；模型不可用时退化为本地规则。
 */
@Service
public class AiAssignmentService {

    private static final Logger log = LoggerFactory.getLogger(AiAssignmentService.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final int MAX_AI_CANDIDATES = 20;
    private static final int MAX_RECOMMENDED = 3;

    private final WorkNodeMapper workNodeMapper;
    private final ActivityMapper activityMapper;
    private final AssignmentService assignmentService;
    private final MemberService memberService;
    private final PermissionService permissionService;
    private final TextLlmClient textLlmClient;
    private final AiTaskLogMapper taskLogMapper;

    public AiAssignmentService(WorkNodeMapper workNodeMapper, ActivityMapper activityMapper,
                               AssignmentService assignmentService, MemberService memberService,
                               PermissionService permissionService, TextLlmClient textLlmClient,
                               AiTaskLogMapper taskLogMapper) {
        this.workNodeMapper = workNodeMapper;
        this.activityMapper = activityMapper;
        this.assignmentService = assignmentService;
        this.memberService = memberService;
        this.permissionService = permissionService;
        this.textLlmClient = textLlmClient;
        this.taskLogMapper = taskLogMapper;
    }

    public Vos.AssignmentPlanVO plan(Long nodeId, LocalDateTime from, LocalDateTime to, AuthUser operator) {
        permissionService.requireCanManage(operator, "查看指派分析");
        WorkNode node = workNodeMapper.selectById(nodeId);
        if (node == null) {
            throw BusinessException.notFound("工作节点不存在");
        }
        Activity activity = activityMapper.selectById(node.getActivityId());
        LocalDateTime start = from != null ? from : node.getStartTime();
        LocalDateTime end = to != null ? to : node.getEndTime();

        List<Vos.CandidateVO> candidates = assignmentService.candidates(node, start, end);
        Analysis analysis = analyze(activity, node);
        boolean aiGenerated = false;
        String model = "local-rule";

        if (textLlmClient.available() && !candidates.isEmpty()) {
            AiResult result = enrichWithModel(activity, node, candidates);
            if (result != null) {
                candidates = result.candidates();
                aiGenerated = result.applied();
                if (aiGenerated) {
                    model = textLlmClient.model();
                }
            }
        }
        candidates = markRecommended(candidates);

        AiTaskLog taskLog = new AiTaskLog();
        taskLog.setTaskType(AiTaskLog.TASK_ASSIGN_ANALYZE);
        taskLog.setModelName(model);
        taskLog.setInputSummary(trim("节点 " + node.getId() + " / " + node.getName() + " / "
                + (activity == null ? "" : activity.getTitle()), 480));
        taskLog.setOutputSummary(trim(analysis.summary() + " | 候选人 " + candidates.size() + " 人", 980));
        taskLog.setOperatorId(operator.id());
        taskLogMapper.insert(taskLog);

        String notice = aiGenerated
                ? "AI 分析与推荐仅为辅助，最终指派由老师确认；忙碌学生仍可指派，但需要二次确认"
                : (textLlmClient.available()
                ? "大模型这次没有返回可用的分析结果，已改用本地规则（依据档案与可用时间）给出参考"
                : "未配置大模型 API Key，已用本地规则根据档案与可用时间给出参考，可在配置 AI_API_KEY 后再看 AI 分析");
        return new Vos.AssignmentPlanVO(node.getId(),
                activity == null ? "未知活动" : activity.getTitle(), node.getName(), start, end,
                analysis.summary(), analysis.keyPoints(), analysis.requiredSkills(),
                aiGenerated, model, notice, candidates);
    }

    private record Analysis(String summary, List<String> keyPoints, List<String> requiredSkills) {
    }

    private record AiResult(List<Vos.CandidateVO> candidates, boolean applied) {
    }

    private Analysis analyze(Activity activity, WorkNode node) {
        List<String> keywords = assignmentService.typeKeywords(node.getType());
        if (textLlmClient.available()) {
            String prompt = "活动名称：" + safe(activity == null ? "" : activity.getTitle())
                    + "\n活动简介：" + safe(activity == null ? "" : activity.getDescription())
                    + "\n工作节点：" + safe(node.getName())
                    + "\n交付要求/备注：" + safe(node.getRemark())
                    + "\n\n请分析这个校园媒体工作任务，只输出 JSON："
                    + "{\"summary\":\"不超过 80 字的任务理解\","
                    + "\"keyPoints\":[\"人选需要满足的 2-4 条要点\"],"
                    + "\"requiredSkills\":[\"2-5 个需要的技能标签\"]}";
            String response = textLlmClient.chat("你是校园媒体中心的派工助理，只输出 JSON，不要编造事实。", prompt);
            JsonNode json = parseJson(response);
            if (json != null && json.hasNonNull("summary")) {
                List<String> points = readStringArray(json.get("keyPoints"));
                List<String> skills = readStringArray(json.get("requiredSkills"));
                return new Analysis(json.get("summary").asText().trim(),
                        points.isEmpty() ? localPoints(node) : points,
                        skills.isEmpty() ? keywords : skills);
            }
        }
        String summary = (activity == null ? "" : activity.getTitle() + "：")
                + (StringUtils.hasText(node.getRemark()) ? node.getRemark()
                : "需要一名" + safe(node.getName()) + "的执行同学，按节点要求完成交付");
        return new Analysis(trim(summary, 120), localPoints(node), keywords);
    }

    private List<String> localPoints(WorkNode node) {
        return switch (node.getType()) {
            case "PRE_PROMOTION" -> List.of("有海报/文案/新媒体排版经验", "能在节点时间前完成预热物料");
            case "ON_SITE" -> List.of("自带或会用摄影摄像设备", "能按活动时间到场拍摄");
            case "WRITING" -> List.of("有新闻写作或采访经验", "能在活动后按时交稿");
            case "LAYOUT" -> List.of("熟悉公众号排版", "能配合稿件完成发布");
            default -> List.of("有相关技能或经历", "该时间段可到岗");
        };
    }

    /**
     * 让模型只做"打分 + 一句评语"，候选人必须是数据库里的真实学生，避免编造名单。
     */
    private AiResult enrichWithModel(Activity activity, WorkNode node, List<Vos.CandidateVO> candidates) {
        List<Vos.CandidateVO> limited = candidates.stream().limit(MAX_AI_CANDIDATES).toList();
        StringBuilder sb = new StringBuilder();
        sb.append("活动：").append(activity == null ? "" : safe(activity.getTitle())).append('\n');
        sb.append("节点：").append(safe(node.getName())).append("（").append(safe(node.getType())).append("）\n");
        sb.append("要求：").append(safe(node.getRemark())).append('\n');
        sb.append("候选人（只能从这些人里选，不得新增）：\n");
        for (Vos.CandidateVO candidate : limited) {
            sb.append("- id=").append(candidate.userId()).append("；")
                    .append(memberService.profileSummary(candidate.userId()))
                    .append("；状态：").append(candidate.availabilityText());
            if (!candidate.conflictNodes().isEmpty()) {
                sb.append("（该时间段已有：").append(String.join("、", candidate.conflictNodes())).append("）");
            }
            sb.append('\n');
        }
        String prompt = sb + "\n请为每位候选人给出 0-100 的适配分和不超过 30 字的适配简述，"
                + "必须结合其技能/意向与是否空闲；只输出 JSON 数组，"
                + "例如 [{\"userId\":1,\"score\":80,\"comment\":\"有摄影经验且空闲\"}]，不要解释。";
        String response = textLlmClient.chat("你是校园媒体中心的派工助理，只输出 JSON 数组。", prompt);
        JsonNode array = parseJsonArray(response);
        if (array == null) {
            return null;
        }
        Map<Long, AiScore> scores = new HashMap<>();
        for (JsonNode item : array) {
            long userId = item.path("userId").asLong(0);
            if (userId <= 0) {
                continue;
            }
            int score = Math.max(0, Math.min(100, item.path("score").asInt(0)));
            String comment = trim(item.path("comment").asText(""), 60);
            scores.put(userId, new AiScore(score, comment));
        }
        if (scores.isEmpty()) {
            return null;
        }
        List<Vos.CandidateVO> enriched = new ArrayList<>();
        for (Vos.CandidateVO candidate : candidates) {
            AiScore score = scores.get(candidate.userId());
            if (score == null) {
                enriched.add(candidate);
                continue;
            }
            boolean recommended = AssignmentService.AVAILABILITY_IDLE.equals(candidate.availability())
                    && score.score() >= 60;
            enriched.add(new Vos.CandidateVO(candidate.userId(), candidate.realName(), candidate.username(),
                    candidate.avatarPath(), candidate.workStatus(), candidate.availability(),
                    candidate.availabilityText(), candidate.tags(), candidate.conflictNodes(),
                    score.score(), StringUtils.hasText(score.comment()) ? score.comment() : candidate.aiComment(),
                    recommended, candidate.assigned()));
        }
        return new AiResult(assignmentService.sort(enriched), true);
    }

    private record AiScore(int score, String comment) {
    }

    /**
     * 无模型时的推荐标记：可工作组里分数最高的前 3 名。
     */
    private List<Vos.CandidateVO> markRecommended(List<Vos.CandidateVO> candidates) {
        List<Vos.CandidateVO> idle = candidates.stream()
                .filter(candidate -> AssignmentService.AVAILABILITY_IDLE.equals(candidate.availability()))
                .sorted(Comparator.comparingInt(Vos.CandidateVO::matchScore).reversed())
                .toList();
        Set<Long> recommended = new LinkedHashSet<>();
        for (Vos.CandidateVO candidate : idle) {
            if (candidate.matchScore() >= 20 && recommended.size() < MAX_RECOMMENDED) {
                recommended.add(candidate.userId());
            }
        }
        List<Vos.CandidateVO> marked = candidates.stream()
                .map(candidate -> new Vos.CandidateVO(candidate.userId(), candidate.realName(),
                        candidate.username(), candidate.avatarPath(), candidate.workStatus(),
                        candidate.availability(), candidate.availabilityText(), candidate.tags(),
                        candidate.conflictNodes(), candidate.matchScore(), candidate.aiComment(),
                        recommended.contains(candidate.userId()), candidate.assigned()))
                .toList();
        return assignmentService.sort(marked);
    }

    private JsonNode parseJson(String response) {
        if (!StringUtils.hasText(response)) {
            return null;
        }
        int start = response.indexOf('{');
        int end = response.lastIndexOf('}');
        if (start < 0 || end <= start) {
            return null;
        }
        try {
            return MAPPER.readTree(response.substring(start, end + 1));
        } catch (Exception ex) {
            log.warn("指派分析 JSON 解析失败：{}", ex.getMessage());
            return null;
        }
    }

    private JsonNode parseJsonArray(String response) {
        if (!StringUtils.hasText(response)) {
            return null;
        }
        int start = response.indexOf('[');
        int end = response.lastIndexOf(']');
        if (start < 0 || end <= start) {
            return null;
        }
        try {
            JsonNode node = MAPPER.readTree(response.substring(start, end + 1));
            return node.isArray() ? node : null;
        } catch (Exception ex) {
            log.warn("候选人评分 JSON 解析失败：{}", ex.getMessage());
            return null;
        }
    }

    private List<String> readStringArray(JsonNode node) {
        List<String> values = new ArrayList<>();
        if (node == null || !node.isArray()) {
            return values;
        }
        node.forEach(item -> {
            String value = item.asText("").trim();
            if (!value.isEmpty() && value.length() <= 30) {
                values.add(value);
            }
        });
        return values;
    }

    private String safe(String value) {
        return value == null ? "" : value;
    }

    private String trim(String value, int max) {
        if (value == null) {
            return "";
        }
        String normalized = value.replaceAll("\\s+", " ").trim();
        return normalized.length() > max ? normalized.substring(0, max) : normalized;
    }
}
