package com.campus.media.ai;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.campus.media.common.Vos;
import com.campus.media.domain.AiTaskLog;
import com.campus.media.domain.Material;
import com.campus.media.domain.MaterialTag;
import com.campus.media.mapper.AiTaskLogMapper;
import com.campus.media.mapper.MaterialTagMapper;
import com.campus.media.storage.FileStorageService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.io.InputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 多模态识别 + 标签建议。
 * 流程：图片走视觉模型，文档先抽文本再让大模型给标签；模型不可用时退化为关键词规则。
 * 无论哪条路径，产出都只是"建议"，必须由人工确认，审批仍由人操作。
 */
@Service
public class AiRecognitionService {

    private static final Logger log = LoggerFactory.getLogger(AiRecognitionService.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final int MAX_TAGS = 6;
    /** 视频最多抽几帧交给视觉模型；每帧一次调用，太多会拖慢提交体验 */
    private static final int MAX_VIDEO_FRAMES = 3;

    private static final Map<String, String> KEYWORD_TAGS = new LinkedHashMap<>();
    private static final Map<String, String> TYPE_DEFAULT_TAGS = Map.of(
            Material.TYPE_IMAGE, "现场实拍",
            Material.TYPE_VIDEO, "视频记录",
            Material.TYPE_DOC, "文档资料");

    static {
        KEYWORD_TAGS.put("舞台", "舞台表演");
        KEYWORD_TAGS.put("表演", "舞台表演");
        KEYWORD_TAGS.put("歌手", "舞台表演");
        KEYWORD_TAGS.put("演唱", "舞台表演");
        KEYWORD_TAGS.put("舞蹈", "舞台表演");
        KEYWORD_TAGS.put("观众", "观众席");
        KEYWORD_TAGS.put("颁奖", "颁奖仪式");
        KEYWORD_TAGS.put("获奖", "颁奖仪式");
        KEYWORD_TAGS.put("合影", "合影留念");
        KEYWORD_TAGS.put("合照", "合影留念");
        KEYWORD_TAGS.put("海报", "宣传海报");
        KEYWORD_TAGS.put("横幅", "横幅标语");
        KEYWORD_TAGS.put("签到", "签到登记");
        KEYWORD_TAGS.put("节目单", "节目单");
        KEYWORD_TAGS.put("志愿者", "志愿者服务");
        KEYWORD_TAGS.put("讲话", "领导讲话");
        KEYWORD_TAGS.put("致辞", "领导讲话");
        KEYWORD_TAGS.put("布置", "现场布置");
        KEYWORD_TAGS.put("设备", "设备调试");
        KEYWORD_TAGS.put("采访", "人物采访");
        KEYWORD_TAGS.put("排练", "排练花絮");
        KEYWORD_TAGS.put("花絮", "幕后花絮");
        KEYWORD_TAGS.put("比赛", "比赛现场");
        KEYWORD_TAGS.put("展览", "展览展示");
        KEYWORD_TAGS.put("通知", "通知公告");
        KEYWORD_TAGS.put("截图", "文档截图");
        KEYWORD_TAGS.put("宣传稿", "宣传稿");
        KEYWORD_TAGS.put("评审", "评审现场");
        KEYWORD_TAGS.put("评委", "评审现场");
    }

    public record Result(String recognition, List<String> tags, String model, boolean aiGenerated, String note) {
    }

    private final TextLlmClient textLlmClient;
    private final VisionLlmClient visionLlmClient;
    private final TextExtractor textExtractor;
    private final FileStorageService fileStorageService;
    private final VideoFrameExtractor videoFrameExtractor;
    private final MaterialTagMapper tagMapper;
    private final AiTaskLogMapper taskLogMapper;

    public AiRecognitionService(TextLlmClient textLlmClient, VisionLlmClient visionLlmClient,
                               TextExtractor textExtractor, FileStorageService fileStorageService,
                               VideoFrameExtractor videoFrameExtractor,
                               MaterialTagMapper tagMapper, AiTaskLogMapper taskLogMapper) {
        this.textLlmClient = textLlmClient;
        this.visionLlmClient = visionLlmClient;
        this.textExtractor = textExtractor;
        this.fileStorageService = fileStorageService;
        this.videoFrameExtractor = videoFrameExtractor;
        this.tagMapper = tagMapper;
        this.taskLogMapper = taskLogMapper;
    }

    /**
     * 对素材做识别并生成标签建议，写入 material_tag（source=AI）与 ai_task_log。
     */
    @Transactional
    public Vos.AiTagSuggestion recognizeAndTag(Material material, Long operatorId) {
        Set<String> manualTags = new LinkedHashSet<>(tagMapper.selectList(
                        new LambdaQueryWrapper<MaterialTag>().eq(MaterialTag::getMaterialId, material.getId()))
                .stream().filter(tag -> MaterialTag.SOURCE_MANUAL.equals(tag.getSource()))
                .map(MaterialTag::getTagName).toList());

        Result result = recognize(material);
        if (result == null) {
            return new Vos.AiTagSuggestion(material.getId(), List.of(), null, false,
                    "local-rule", "AI 未启用，请手动打标");
        }

        tagMapper.delete(new LambdaQueryWrapper<MaterialTag>()
                .eq(MaterialTag::getMaterialId, material.getId())
                .eq(MaterialTag::getSource, MaterialTag.SOURCE_AI));
        Set<String> finalTags = new LinkedHashSet<>(manualTags);
        for (String tag : result.tags()) {
            if (finalTags.size() >= MAX_TAGS) {
                break;
            }
            finalTags.add(tag);
        }
        for (String tag : finalTags) {
            MaterialTag entity = new MaterialTag();
            entity.setMaterialId(material.getId());
            entity.setTagName(tag);
            entity.setSource(manualTags.contains(tag) ? MaterialTag.SOURCE_MANUAL : MaterialTag.SOURCE_AI);
            tagMapper.insert(entity);
        }

        AiTaskLog taskLog = new AiTaskLog();
        taskLog.setMaterialId(material.getId());
        taskLog.setTaskType(AiTaskLog.TASK_TAG_SUGGEST);
        taskLog.setModelName(result.model());
        taskLog.setInputSummary(trim(material.getTitle() + " / " + safe(material.getDescription()), 480));
        taskLog.setOutputSummary(trim(result.recognition() + " | 标签：" + String.join("、", finalTags), 980));
        taskLog.setOperatorId(operatorId);
        taskLogMapper.insert(taskLog);

        List<Vos.TagVO> tagVos = finalTags.stream()
                .map(tag -> new Vos.TagVO(tag, manualTags.contains(tag) ? MaterialTag.SOURCE_MANUAL
                        : MaterialTag.SOURCE_AI))
                .toList();
        return new Vos.AiTagSuggestion(material.getId(), tagVos, result.recognition(), result.aiGenerated(),
                result.model(), result.note());
    }

    public Result recognize(Material material) {
        boolean image = Material.TYPE_IMAGE.equals(material.getFileType());
        boolean video = Material.TYPE_VIDEO.equals(material.getFileType());
        boolean visionKey = visionLlmClient.available();
        boolean textModel = textLlmClient.available();

        String recognition = null;
        List<String> modelTags = List.of();
        boolean visionUsed = false;
        int frameCount = 0;
        boolean frameFailed = false;
        String visionError = null;

        if (image && visionKey) {
            VisionLlmClient.Description described = describeImage(material);
            recognition = described.text();
            visionError = described.error();
            visionUsed = StringUtils.hasText(recognition);
        } else if (video && visionKey) {
            List<byte[]> frames = extractFrames(material);
            frameCount = frames.size();
            frameFailed = frames.isEmpty();
            VisionLlmClient.Description described = describeFrames(material, frames);
            recognition = described.text();
            visionError = described.error();
            visionUsed = StringUtils.hasText(recognition);
        }
        if (visionUsed) {
            modelTags = requestTagsFromModel(material, recognition);
        } else if (!StringUtils.hasText(recognition)) {
            String extracted = textExtractor.extract(
                    fileStorageService.resolveAbsolutePath(material.getFilePath()), material.getFileName());
            if (StringUtils.hasText(extracted)) {
                recognition = "文档摘要：" + trim(extracted, 200);
                if (textModel) {
                    modelTags = requestTagsFromModel(material, extracted);
                }
            }
        }
        if (!StringUtils.hasText(recognition)) {
            if (video) {
                recognition = (frameFailed
                        ? "视频抽帧失败（H.265/AV1 等编码或文件损坏），依据文件名与说明推断："
                        : "视频未做抽帧识别，依据文件名与说明推断：") + safe(material.getFileName());
            } else if (visionKey) {
                // 配了 Key 却拿不到结果，是调用失败（网络不可达 / Key 无权限 / 模型名下线），不是没配置
                recognition = "视觉模型调用失败（" + (StringUtils.hasText(visionError) ? visionError : "未返回结果")
                        + "），依据文件名与说明推断："
                        + safe(material.getFileName());
            } else {
                recognition = "未配置视觉模型（AI_VISION_API_KEY 为空），依据文件名与说明推断："
                        + safe(material.getFileName());
            }
        }

        Set<String> tags = new LinkedHashSet<>();
        tags.addAll(modelTags);
        if (tags.isEmpty()) {
            tags.addAll(ruleTags(material, recognition));
        } else {
            tags.addAll(ruleTags(material, recognition).stream().limit(2).toList());
        }
        String typeDefault = TYPE_DEFAULT_TAGS.get(material.getFileType());
        if (typeDefault != null && tags.size() < MAX_TAGS) {
            tags.add(typeDefault);
        }

        String model = visionUsed ? visionLlmClient.model()
                : (!modelTags.isEmpty() ? textLlmClient.model() : "local-rule");
        boolean aiGenerated = visionUsed || !modelTags.isEmpty();
        String note;
        if (aiGenerated && video) {
            note = "已从视频抽取 " + frameCount + " 帧图像交给视觉模型识别，标签仅供参考，需人工确认后随素材进入审批";
        } else if (aiGenerated) {
            note = "AI 生成的识别结果与标签建议，仅供参考，需人工确认后随素材进入审批";
        } else if (video) {
            if (!visionKey) {
                note = "未配置视觉模型 API Key（AI_VISION_API_KEY），视频仅按文件名与说明推断标签，需人工确认后随素材进入审批";
            } else if (frameFailed) {
                note = "视频抽帧失败（H.265/AV1 等编码或文件损坏，JCodec 与 ffmpeg 都没取到画面），"
                        + "已回退到文件名与说明按本地规则推断，需人工确认后随素材进入审批";
            } else {
                note = "视觉模型未返回可用的画面描述"
                        + (StringUtils.hasText(visionError) ? "（" + visionError + "）" : "")
                        + "，已回退到文件名与说明按本地规则推断，需人工确认后随素材进入审批";
            }
        } else if (image) {
            note = visionKey
                    ? "已配置视觉模型（" + visionLlmClient.model() + "）但本次调用失败："
                            + (StringUtils.hasText(visionError) ? visionError : "未返回有效结果")
                            + "；已回退到本地关键词规则，标签仅供参考，需人工确认后随素材进入审批"
                    : "未配置视觉模型 AI_VISION_API_KEY，已使用本地关键词规则给出建议";
        } else {
            note = "已使用本地关键词规则给出建议，可在配置大模型 API Key 后重新识别";
        }
        return new Result(recognition, new ArrayList<>(tags), model, aiGenerated, note);
    }

    private List<byte[]> extractFrames(Material material) {
        try {
            String path = fileStorageService.resolveAbsolutePath(material.getFilePath());
            return videoFrameExtractor.extract(Path.of(path), MAX_VIDEO_FRAMES);
        } catch (Exception ex) {
            log.warn("视频抽帧异常：{}", ex.getMessage());
            return List.of();
        }
    }

    private VisionLlmClient.Description describeFrames(Material material, List<byte[]> frames) {
        if (frames.isEmpty()) {
            return new VisionLlmClient.Description(null, null);
        }
        List<String> parts = new ArrayList<>();
        String error = null;
        for (int i = 0; i < frames.size(); i++) {
            String prompt = "这是同一段校园活动视频按时间抽出的第 " + (i + 1) + " 帧画面。"
                    + "请用不超过 30 个字描述画面里有什么，只输出 JSON：{\"description\":\"...\"}。"
                    + "素材标题：" + material.getTitle() + "，学生填写说明：" + safe(material.getDescription());
            VisionLlmClient.Description frame = visionLlmClient.describe(frames.get(i), "image/jpeg", prompt);
            if (frame.error() != null) {
                error = frame.error();
            }
            String response = frame.text();
            if (!StringUtils.hasText(response)) {
                continue;
            }
            JsonNode node = parseJsonObject(response);
            String text = node != null && node.hasNonNull("description")
                    ? node.get("description").asText().trim()
                    : trim(response, 120);
            text = text.replaceAll("[。；;，,、\\s]+$", "");
            if (StringUtils.hasText(text)) {
                parts.add(text);
            }
        }
        if (parts.isEmpty()) {
            return new VisionLlmClient.Description(null, error);
        }
        return new VisionLlmClient.Description(
                "视频抽帧识别（" + frames.size() + " 帧）：" + String.join("；", parts), null);
    }

    private VisionLlmClient.Description describeImage(Material material) {
        try (InputStream in = fileStorageService.open(material.getFilePath())) {
            byte[] bytes = in.readNBytes(8 * 1024 * 1024);
            String prompt = "请用不超过 40 个字描述这张校园活动素材图片的主要内容，"
                    + "只输出 JSON：{\"description\":\"...\",\"tags\":[\"标签1\",\"标签2\",\"标签3\"]}。"
                    + "素材标题：" + material.getTitle() + "，学生填写说明：" + safe(material.getDescription());
            VisionLlmClient.Description result = visionLlmClient.describe(bytes, material.getMimeType(), prompt);
            if (!StringUtils.hasText(result.text())) {
                return new VisionLlmClient.Description(null, result.error());
            }
            JsonNode node = parseJsonObject(result.text());
            if (node != null && node.hasNonNull("description")) {
                return new VisionLlmClient.Description(node.get("description").asText(), null);
            }
            return new VisionLlmClient.Description(trim(result.text(), 200), null);
        } catch (Exception ex) {
            log.warn("图片识别失败：{}", ex.getMessage());
            return new VisionLlmClient.Description(null, "读取图片失败：" + ex.getMessage());
        }
    }

    private List<String> requestTagsFromModel(Material material, String context) {
        String prompt = "素材标题：" + material.getTitle()
                + "\n素材类型：" + material.getFileType()
                + "\n学生填写的说明：" + safe(material.getDescription())
                + "\n识别/抽取到的内容：" + trim(context, 800)
                + "\n\n请为这份校园媒体素材给出 3-6 个简短中文标签（每个 2-6 字），"
                + "只输出 JSON 数组，例如 [\"舞台表演\",\"观众席\"]，不要任何解释。";
        String response = textLlmClient.chat("你是校园媒体中心的素材标注助手，只输出 JSON。", prompt);
        if (!StringUtils.hasText(response)) {
            return List.of();
        }
        List<String> tags = new ArrayList<>();
        int start = response.indexOf('[');
        int end = response.lastIndexOf(']');
        if (start >= 0 && end > start) {
            try {
                JsonNode array = MAPPER.readTree(response.substring(start, end + 1));
                array.forEach(item -> {
                    String tag = item.asText("").trim();
                    if (!tag.isEmpty() && tag.length() <= 20) {
                        tags.add(tag);
                    }
                });
            } catch (Exception ex) {
                log.warn("标签 JSON 解析失败：{}", ex.getMessage());
            }
        }
        return tags.stream().distinct().limit(MAX_TAGS).toList();
    }

    private List<String> ruleTags(Material material, String recognition) {
        String haystack = (safe(material.getTitle()) + " " + safe(material.getDescription()) + " "
                + safe(recognition) + " " + safe(material.getFileName())).toLowerCase();
        List<String> tags = new ArrayList<>();
        for (Map.Entry<String, String> entry : KEYWORD_TAGS.entrySet()) {
            if (haystack.contains(entry.getKey()) && !tags.contains(entry.getValue())) {
                tags.add(entry.getValue());
            }
            if (tags.size() >= 4) {
                break;
            }
        }
        return tags;
    }

    private JsonNode parseJsonObject(String response) {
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
