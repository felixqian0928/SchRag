package com.campus.media.ai;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.campus.media.common.BusinessException;
import com.campus.media.common.Vos;
import com.campus.media.config.AppProperties;
import com.campus.media.domain.Activity;
import com.campus.media.domain.AiTaskLog;
import com.campus.media.domain.Article;
import com.campus.media.domain.EmbeddingChunk;
import com.campus.media.domain.Material;
import com.campus.media.domain.MaterialTag;
import com.campus.media.domain.NodeWorker;
import com.campus.media.domain.WorkNode;
import com.campus.media.mapper.ActivityMapper;
import com.campus.media.mapper.AiTaskLogMapper;
import com.campus.media.mapper.ArticleMapper;
import com.campus.media.mapper.MaterialMapper;
import com.campus.media.mapper.MaterialTagMapper;
import com.campus.media.mapper.NodeWorkerMapper;
import com.campus.media.mapper.WorkNodeMapper;
import com.campus.media.security.AuthUser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * RAG：检索（向量库）→ 拼提示词 → 生成/润色。
 * 大模型不可用时用本地模板兜底，模板同样会把检索到的已入库素材组织进正文，
 * 保证"基于素材生成宣传稿"这条链路在任何环境都能演示。
 */
@Service
public class RagService {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final ObjectMapper MAPPER = new ObjectMapper();
    /** 带结构化过滤时放大召回量的上限，避免过滤后命中数不足 */
    private static final int MAX_CANDIDATES = 60;

    private final ActivityMapper activityMapper;
    private final MaterialMapper materialMapper;
    private final MaterialTagMapper tagMapper;
    private final ArticleMapper articleMapper;
    private final WorkNodeMapper workNodeMapper;
    private final NodeWorkerMapper nodeWorkerMapper;
    private final VectorStore vectorStore;
    private final TextLlmClient textLlmClient;
    private final AiTaskLogMapper taskLogMapper;
    private final int topK;

    public RagService(ActivityMapper activityMapper, MaterialMapper materialMapper, MaterialTagMapper tagMapper,
                      ArticleMapper articleMapper, WorkNodeMapper workNodeMapper,
                      NodeWorkerMapper nodeWorkerMapper, VectorStore vectorStore,
                      TextLlmClient textLlmClient, AiTaskLogMapper taskLogMapper, AppProperties properties) {
        this.activityMapper = activityMapper;
        this.materialMapper = materialMapper;
        this.tagMapper = tagMapper;
        this.articleMapper = articleMapper;
        this.workNodeMapper = workNodeMapper;
        this.nodeWorkerMapper = nodeWorkerMapper;
        this.vectorStore = vectorStore;
        this.textLlmClient = textLlmClient;
        this.taskLogMapper = taskLogMapper;
        this.topK = Math.max(1, properties.getAi().getRag().getTopK());
    }

    /**
     * 检索请求：query 走向量相似度，其余字段是结构化过滤条件（题设 H 要求支持活动/时间/类型/标签）。
     */
    public record SearchRequest(String query, Long activityId, String bizType, String fileType,
                                String tag, LocalDateTime from, LocalDateTime to, Integer limit) {
    }

    public List<Vos.AiSearchHit> search(SearchRequest request) {
        if (!StringUtils.hasText(request.query())) {
            throw new BusinessException("请先输入要检索的内容");
        }
        int size = request.limit() == null || request.limit() <= 0 ? topK : Math.min(request.limit(), 20);
        String bizType = normalizeBizType(request.bizType());
        Set<String> allowed = allowedKeys(request);
        if (allowed != null && allowed.isEmpty()) {
            return List.of();
        }
        int fetch = allowed == null ? size : Math.min(MAX_CANDIDATES, size * 5);
        List<VectorStore.Hit> hits = vectorStore.search(request.query().trim(),
                new VectorStore.Scope(request.activityId(), bizType), fetch);
        List<Vos.AiSearchHit> result = new ArrayList<>();
        for (VectorStore.Hit hit : hits) {
            if (allowed != null && !allowed.contains(entityKey(hit.bizType(), hit.bizId()))) {
                continue;
            }
            result.add(new Vos.AiSearchHit(hit.bizType(), hit.bizId(), titleOf(hit), hit.content(),
                    Math.round(hit.score() * 1000) / 1000d));
            if (result.size() >= size) {
                break;
            }
        }
        return result;
    }

    /**
     * 素材类型、标签、时间只存在于业务表，向量表与 Chroma 都没有这些字段，
     * 所以先把符合条件的实体 id 查出来当白名单，再对召回结果过滤；
     * 过滤发生在召回之后，因此上面会放大召回量，避免过滤后不够数。
     *
     * @return null 表示不限（这时完全交给向量库）
     */
    private Set<String> allowedKeys(SearchRequest request) {
        String fileType = StringUtils.hasText(request.fileType())
                ? request.fileType().trim().toUpperCase() : null;
        String tag = StringUtils.hasText(request.tag()) ? request.tag().trim() : null;
        LocalDateTime from = request.from();
        LocalDateTime to = request.to();
        boolean materialOnly = fileType != null || tag != null;
        if (!materialOnly && from == null && to == null) {
            return null;
        }
        // 类型与标签是素材独有的维度，指定了就只剩素材
        if (materialOnly) {
            List<Long> taggedIds = null;
            if (tag != null) {
                taggedIds = tagMapper.selectList(new LambdaQueryWrapper<MaterialTag>()
                                .like(MaterialTag::getTagName, tag)).stream()
                        .map(MaterialTag::getMaterialId).distinct().toList();
                if (taggedIds.isEmpty()) {
                    return Set.of();
                }
            }
            LambdaQueryWrapper<Material> wrapper = new LambdaQueryWrapper<Material>()
                    .select(Material::getId)
                    .eq(Material::getStatus, Material.STATUS_APPROVED);
            if (fileType != null) {
                wrapper.eq(Material::getFileType, fileType);
            }
            if (taggedIds != null) {
                wrapper.in(Material::getId, taggedIds);
            }
            if (from != null) {
                wrapper.ge(Material::getCreatedAt, from);
            }
            if (to != null) {
                wrapper.le(Material::getCreatedAt, to);
            }
            Set<String> keys = new HashSet<>();
            materialMapper.selectList(wrapper)
                    .forEach(item -> keys.add(entityKey(EmbeddingChunk.BIZ_MATERIAL, item.getId())));
            return keys;
        }
        // 只给了时间范围：三类实体各按自己的时间字段过滤
        Set<String> keys = new HashSet<>();
        materialMapper.selectList(new LambdaQueryWrapper<Material>()
                        .select(Material::getId)
                        .eq(Material::getStatus, Material.STATUS_APPROVED)
                        .ge(from != null, Material::getCreatedAt, from)
                        .le(to != null, Material::getCreatedAt, to))
                .forEach(item -> keys.add(entityKey(EmbeddingChunk.BIZ_MATERIAL, item.getId())));
        articleMapper.selectList(new LambdaQueryWrapper<Article>()
                        .select(Article::getId)
                        .eq(Article::getStatus, Article.STATUS_APPROVED)
                        .ge(from != null, Article::getCreatedAt, from)
                        .le(to != null, Article::getCreatedAt, to))
                .forEach(item -> keys.add(entityKey(EmbeddingChunk.BIZ_ARTICLE, item.getId())));
        activityMapper.selectList(new LambdaQueryWrapper<Activity>()
                        .select(Activity::getId)
                        .ge(from != null, Activity::getStartTime, from)
                        .le(to != null, Activity::getStartTime, to))
                .forEach(item -> keys.add(entityKey(EmbeddingChunk.BIZ_ACTIVITY, item.getId())));
        return keys;
    }

    private String normalizeBizType(String bizType) {
        if (!StringUtils.hasText(bizType)) {
            return null;
        }
        String value = bizType.trim().toUpperCase();
        if (!EmbeddingChunk.BIZ_MATERIAL.equals(value) && !EmbeddingChunk.BIZ_ARTICLE.equals(value)
                && !EmbeddingChunk.BIZ_ACTIVITY.equals(value)) {
            throw new BusinessException("不支持的检索类型：" + bizType);
        }
        return value;
    }

    private String entityKey(String bizType, Long bizId) {
        return bizType + ":" + bizId;
    }

    /**
     * 生成宣传稿初稿：活动信息 + 已入库素材/历史稿件检索结果作为上下文。
     */
    public Vos.AiDraft draft(Long activityId, String keywords, String tone, AuthUser operator) {
        Activity activity = activityMapper.selectById(activityId);
        if (activity == null) {
            throw BusinessException.notFound("活动不存在");
        }
        if (!operator.canManage() && !isNodeAssignee(activityId, operator.id())) {
            throw BusinessException.forbidden("只有老师或该活动的节点负责人可以使用 AI 撰稿");
        }

        String query = buildQuery(activity, keywords);
        List<VectorStore.Hit> hits = vectorStore.search(query, new VectorStore.Scope(activityId, null), topK);
        List<Long> referenceIds = hits.stream()
                .filter(hit -> EmbeddingChunk.BIZ_MATERIAL.equals(hit.bizType()))
                .map(VectorStore.Hit::bizId).distinct().toList();
        String context = buildContext(activity, hits);

        String model = textLlmClient.model();
        boolean aiGenerated = false;
        String title = activity.getTitle() + " 活动宣传稿";
        String content = null;

        if (textLlmClient.available()) {
            String prompt = "活动信息：\n" + context
                    + "\n\n写作要求："
                    + (StringUtils.hasText(keywords) ? "突出这些要点：" + keywords + "；" : "")
                    + "文风：" + (StringUtils.hasText(tone) ? tone : "正式、简洁、有现场感") + "；"
                    + "体裁：校园媒体宣传稿，600-900 字，分小标题。"
                    + "\n只基于上面给出的素材信息写作，不确定的细节不要编造。"
                    + "\n只输出 JSON：{\"title\":\"标题\",\"content\":\"正文\"}";
            String response = textLlmClient.chat(
                    "你是校园媒体中心的宣传稿写作助手，写作克制、不夸大、不编造事实，只输出 JSON。", prompt);
            if (StringUtils.hasText(response)) {
                JsonNode node = parseJson(response);
                if (node != null && node.hasNonNull("content")) {
                    title = node.path("title").asText(title);
                    content = node.path("content").asText();
                    aiGenerated = true;
                } else {
                    content = response;
                    aiGenerated = true;
                }
            }
        }
        if (!StringUtils.hasText(content)) {
            content = templateDraft(activity, hits);
        }

        AiTaskLog log = new AiTaskLog();
        log.setTaskType(AiTaskLog.TASK_ARTICLE_DRAFT);
        log.setModelName(aiGenerated ? model : "local-template");
        log.setInputSummary(trim("活动：" + activity.getTitle() + "；要点：" + safe(keywords), 480));
        log.setOutputSummary(trim(content, 980));
        log.setOperatorId(operator.id());
        taskLogMapper.insert(log);

        String notice = aiGenerated
                ? "AI 生成初稿，仅供参考：请核对事实、补充细节后再提交审核"
                : (textLlmClient.available()
                ? "大模型这次没有返回可用的正文，已改用本地模板结合检索到的素材生成初稿"
                : "未配置大模型 API Key，已用本地模板结合检索到的素材生成初稿，可配置 AI_API_KEY 后获得大模型版本");
        return new Vos.AiDraft(title, content, referenceIds, aiGenerated,
                aiGenerated ? model : "local-template", notice);
    }

    public Vos.AiPolish polish(String content, String instruction, AuthUser operator) {
        if (!StringUtils.hasText(content)) {
            throw new BusinessException("没有可润色的正文");
        }
        if (textLlmClient.available()) {
            String prompt = "请润色下面这篇校园宣传稿正文，保持事实不变、段落结构清晰，"
                    + (StringUtils.hasText(instruction) ? "额外要求：" + instruction + "；" : "")
                    + "只输出润色后的正文，不要解释。\n\n" + content;
            String polished = textLlmClient.chat("你是严谨的中文编辑，只输出润色后的正文。", prompt);
            if (StringUtils.hasText(polished)) {
                AiTaskLog log = new AiTaskLog();
                log.setTaskType(AiTaskLog.TASK_ARTICLE_POLISH);
                log.setModelName(textLlmClient.model());
                log.setInputSummary(trim(content, 480));
                log.setOutputSummary(trim(polished, 980));
                log.setOperatorId(operator.id());
                taskLogMapper.insert(log);
                return new Vos.AiPolish(polished, true, textLlmClient.model(),
                        "AI 润色结果，仅供参考，采纳前请人工确认");
            }
        }
        return new Vos.AiPolish(localPolish(content), false, "local-rule",
                textLlmClient.available()
                        ? "大模型这次没有返回可用的润色结果，仅做了本地格式整理（空白归一、段落分句）"
                        : "未配置大模型 API Key，仅做了本地格式整理（空白归一、段落分句），可配置 AI_API_KEY 后使用大模型润色");
    }

    private String buildContext(Activity activity, List<VectorStore.Hit> hits) {
        StringBuilder sb = new StringBuilder();
        sb.append("活动名称：").append(activity.getTitle()).append('\n');
        if (activity.getStartTime() != null) {
            sb.append("活动时间：").append(activity.getStartTime().format(TIME)).append('\n');
        }
        if (StringUtils.hasText(activity.getLocation())) {
            sb.append("活动地点：").append(activity.getLocation()).append('\n');
        }
        if (StringUtils.hasText(activity.getDescription())) {
            sb.append("活动简介：").append(activity.getDescription()).append('\n');
        }
        if (hits.isEmpty()) {
            sb.append("已入库素材：暂无\n");
        } else {
            sb.append("已入库素材与历史稿件线索（按相关度排序）：\n");
            int index = 1;
            for (VectorStore.Hit hit : hits) {
                sb.append(index++).append(". [").append(hit.bizType()).append("] ")
                        .append(hit.content()).append('\n');
            }
        }
        return sb.toString();
    }

    private String templateDraft(Activity activity, List<VectorStore.Hit> hits) {
        StringBuilder sb = new StringBuilder();
        sb.append("【导读】").append(activity.getTitle()).append("如期开展，校园媒体中心已收集到")
                .append(hits.size()).append(" 条入库素材线索，现将活动情况整理如下。\n\n");
        sb.append("一、活动概况\n");
        sb.append("活动名称：").append(activity.getTitle()).append('\n');
        if (activity.getStartTime() != null) {
            sb.append("活动时间：").append(activity.getStartTime().format(TIME)).append('\n');
        }
        if (StringUtils.hasText(activity.getLocation())) {
            sb.append("活动地点：").append(activity.getLocation()).append('\n');
        }
        if (StringUtils.hasText(activity.getDescription())) {
            sb.append("活动简介：").append(activity.getDescription()).append('\n');
        }
        sb.append("\n二、现场素材线索\n");
        if (hits.isEmpty()) {
            sb.append("（素材库暂无相关内容，请补充素材后重新生成。）\n");
        } else {
            int index = 1;
            for (VectorStore.Hit hit : hits) {
                sb.append(index++).append(". ").append(hit.content()).append('\n');
            }
        }
        sb.append("\n三、正文草稿（请在人工修改后定稿）\n");
        sb.append("活动现场气氛热烈，参与同学按工作节点分工完成了拍摄、记录与宣传准备。");
        sb.append("以上段落由系统依据素材库检索结果拼装，具体人物、数据与流程细节需由撰稿同学核对补充。\n\n");
        sb.append("四、结语\n");
        sb.append("本次活动素材已归入《").append(activity.getTitle()).append("》素材库，");
        sb.append("后续宣传报道可继续复用这些素材。");
        return sb.toString();
    }

    private String localPolish(String content) {
        String normalized = content.replace("\r\n", "\n")
                .replaceAll("[ \\t]+", " ")
                .replaceAll("\\n{3,}", "\n\n")
                .trim();
        return normalized;
    }

    private String buildQuery(Activity activity, String keywords) {
        StringBuilder sb = new StringBuilder();
        sb.append(activity.getTitle()).append(' ');
        if (StringUtils.hasText(activity.getDescription())) {
            sb.append(activity.getDescription()).append(' ');
        }
        if (StringUtils.hasText(keywords)) {
            sb.append(keywords);
        }
        return sb.toString();
    }

    private boolean isNodeAssignee(Long activityId, Long userId) {
        Long count = workNodeMapper.selectCount(new LambdaQueryWrapper<WorkNode>()
                .eq(WorkNode::getActivityId, activityId)
                .eq(WorkNode::getAssigneeId, userId));
        if (count != null && count > 0) {
            return true;
        }
        List<Long> nodeIds = workNodeMapper.selectList(new LambdaQueryWrapper<WorkNode>()
                        .eq(WorkNode::getActivityId, activityId))
                .stream().map(WorkNode::getId).toList();
        if (nodeIds.isEmpty()) {
            return false;
        }
        Long workerCount = nodeWorkerMapper.selectCount(new LambdaQueryWrapper<NodeWorker>()
                .eq(NodeWorker::getUserId, userId)
                .in(NodeWorker::getNodeId, nodeIds));
        return workerCount != null && workerCount > 0;
    }

    private String titleOf(VectorStore.Hit hit) {
        return switch (hit.bizType()) {
            case EmbeddingChunk.BIZ_MATERIAL -> {
                Material material = materialMapper.selectById(hit.bizId());
                yield material == null ? "素材" : material.getTitle();
            }
            case EmbeddingChunk.BIZ_ACTIVITY -> {
                Activity activity = activityMapper.selectById(hit.bizId());
                yield activity == null ? "活动" : activity.getTitle();
            }
            case EmbeddingChunk.BIZ_ARTICLE -> {
                Article article = articleMapper.selectById(hit.bizId());
                yield article == null ? "宣传稿" : article.getTitle();
            }
            default -> "未知";
        };
    }

    /**
     * 供前端在撰稿页展示"可引用的已入库素材"。
     */
    public List<Map<String, Object>> referenceMaterials(Long activityId, int limit) {
        List<Material> materials = materialMapper.selectList(new LambdaQueryWrapper<Material>()
                .eq(Material::getActivityId, activityId)
                .eq(Material::getStatus, Material.STATUS_APPROVED)
                .orderByDesc(Material::getId)
                .last("limit " + Math.max(1, Math.min(limit, 50))));
        List<Map<String, Object>> result = new ArrayList<>();
        for (Material material : materials) {
            List<String> tags = tagMapper.selectList(new LambdaQueryWrapper<MaterialTag>()
                            .eq(MaterialTag::getMaterialId, material.getId()))
                    .stream().map(MaterialTag::getTagName).toList();
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", material.getId());
            item.put("title", material.getTitle());
            item.put("fileType", material.getFileType());
            item.put("description", material.getDescription());
            item.put("tags", tags);
            item.put("createdAt", material.getCreatedAt());
            result.add(item);
        }
        return result;
    }

    private JsonNode parseJson(String response) {
        int start = response.indexOf('{');
        int end = response.lastIndexOf('}');
        if (start < 0 || end <= start) {
            return null;
        }
        try {
            return MAPPER.readTree(response.substring(start, end + 1));
        } catch (Exception ex) {
            return null;
        }
    }

    private String safe(String value) {
        return value == null ? "" : value;
    }

    private String trim(String value, int max) {
        if (value == null) {
            return "";
        }
        return value.length() > max ? value.substring(0, max) : value;
    }
}
