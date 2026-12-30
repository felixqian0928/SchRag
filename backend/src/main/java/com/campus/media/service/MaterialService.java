package com.campus.media.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.campus.media.ai.KnowledgeIndexer;
import com.campus.media.common.AfterCommit;
import com.campus.media.common.BusinessException;
import com.campus.media.common.Vos;
import com.campus.media.domain.Activity;
import com.campus.media.domain.Material;
import com.campus.media.domain.MaterialReview;
import com.campus.media.domain.MaterialTag;
import com.campus.media.domain.MaterialVersion;
import com.campus.media.domain.Notification;
import com.campus.media.domain.SysUser;
import com.campus.media.domain.WorkNode;
import com.campus.media.mapper.ActivityMapper;
import com.campus.media.mapper.MaterialMapper;
import com.campus.media.mapper.MaterialReviewMapper;
import com.campus.media.mapper.MaterialTagMapper;
import com.campus.media.mapper.MaterialVersionMapper;
import com.campus.media.mapper.SysUserMapper;
import com.campus.media.mapper.WorkNodeMapper;
import com.campus.media.security.AuthUser;
import com.campus.media.storage.FileStorageService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class MaterialService {

    public record MaterialQuery(Long activityId, Long workNodeId, Long uploaderId, String status,
                                String fileType, String tag, String keyword) {
    }

    /** 一次提交最多几个文件，防止误选上百个文件把存储和审批队列打满 */
    private static final int MAX_BATCH_FILES = 20;

    private final MaterialMapper materialMapper;
    private final MaterialVersionMapper versionMapper;
    private final MaterialReviewMapper reviewMapper;
    private final MaterialTagMapper tagMapper;
    private final WorkNodeMapper workNodeMapper;
    private final ActivityMapper activityMapper;
    private final SysUserMapper userMapper;
    private final FileStorageService fileStorageService;
    private final PermissionService permissionService;
    private final NotificationService notificationService;
    private final KnowledgeIndexer knowledgeIndexer;
    private final AssignmentService assignmentService;

    public MaterialService(MaterialMapper materialMapper, MaterialVersionMapper versionMapper,
                           MaterialReviewMapper reviewMapper, MaterialTagMapper tagMapper,
                           WorkNodeMapper workNodeMapper, ActivityMapper activityMapper, SysUserMapper userMapper,
                           FileStorageService fileStorageService, PermissionService permissionService,
                           NotificationService notificationService, KnowledgeIndexer knowledgeIndexer,
                           AssignmentService assignmentService) {
        this.materialMapper = materialMapper;
        this.versionMapper = versionMapper;
        this.reviewMapper = reviewMapper;
        this.tagMapper = tagMapper;
        this.workNodeMapper = workNodeMapper;
        this.activityMapper = activityMapper;
        this.userMapper = userMapper;
        this.fileStorageService = fileStorageService;
        this.permissionService = permissionService;
        this.notificationService = notificationService;
        this.knowledgeIndexer = knowledgeIndexer;
        this.assignmentService = assignmentService;
    }

    public Material require(Long id) {
        Material material = materialMapper.selectById(id);
        if (material == null) {
            throw BusinessException.notFound("素材不存在");
        }
        return material;
    }

    /**
     * 一次提交多个文件：每个文件生成一份独立的素材草稿，标题按「标题 · 序号」编号，
     * 原有文件名保留在 fileName 字段里。这样多张照片/多份文档可以一批传完，
     * 后续 AI 打标、审批、版本管理仍然按单个素材走，逻辑不用变。
     */
    @Transactional
    public List<Vos.MaterialVO> saveDrafts(Long workNodeId, String title, String description,
                                           List<MultipartFile> files, AuthUser operator) {
        List<MultipartFile> valid = files == null ? List.of()
                : files.stream().filter(file -> file != null && !file.isEmpty()).toList();
        if (valid.isEmpty()) {
            throw new BusinessException("请选择要上传的文件");
        }
        if (valid.size() > MAX_BATCH_FILES) {
            throw new BusinessException("一次最多上传 " + MAX_BATCH_FILES + " 个文件");
        }
        WorkNode node = workNodeMapper.selectById(workNodeId);
        if (node == null) {
            throw BusinessException.notFound("工作节点不存在");
        }
        // 超级管理员拥有最大权限：任何活动的任何节点都可以直接代传素材；
        // 其他角色仍只能在自己被指派的节点下提交
        if (!operator.isOwner() && !assignmentService.isNodeMember(node.getId(), operator.id())) {
            throw BusinessException.forbidden("只能在指派给自己的节点下提交素材");
        }
        Activity activity = activityMapper.selectById(node.getActivityId());
        if (activity == null) {
            throw BusinessException.notFound("活动不存在");
        }
        if (Activity.STATUS_ARCHIVED.equals(activity.getStatus())) {
            throw new BusinessException("活动已归档，不能再提交素材");
        }
        if (!StringUtils.hasText(title)) {
            throw new BusinessException("请填写素材标题");
        }

        boolean multi = valid.size() > 1;
        // 先把文件落盘、算出指纹再统一校验：任何一个重复就整批回滚，不留下半成品文件和脏数据
        List<FileStorageService.StoredFile> stored = new ArrayList<>(valid.size());
        for (MultipartFile file : valid) {
            stored.add(fileStorageService.store(file));
        }
        List<String> hashes = new ArrayList<>(stored.size());
        Set<String> seenInBatch = new HashSet<>();
        for (FileStorageService.StoredFile item : stored) {
            String hash = sha256Of(item.relativePath());
            hashes.add(hash);
            if (!seenInBatch.add(hash)) {
                discard(stored);
                throw new BusinessException("不可重复提交：本次上传里《" + item.originalName()
                        + "》出现了两份内容完全相同的文件");
            }
            Material duplicate = findDuplicate(hash, null);
            if (duplicate != null) {
                discard(stored);
                throw new BusinessException("不可重复提交：该文件与已有素材《" + duplicate.getTitle()
                        + "》内容完全相同，请勿重复上传");
            }
        }

        List<Material> saved = new ArrayList<>();
        for (int index = 0; index < stored.size(); index++) {
            FileStorageService.StoredFile file = stored.get(index);
            Material material = new Material();
            material.setActivityId(node.getActivityId());
            material.setWorkNodeId(node.getId());
            material.setUploaderId(operator.id());
            material.setTitle(multi ? title.trim() + " · " + (index + 1) : title.trim());
            material.setFileType(file.fileType());
            material.setFilePath(file.relativePath());
            material.setFileName(file.originalName());
            material.setFileSize(file.size());
            material.setMimeType(file.contentType());
            material.setFileHash(hashes.get(index));
            material.setDescription(description);
            material.setCurrentVersion(1);
            material.setStatus(Material.STATUS_DRAFT);
            materialMapper.insert(material);

            saveVersion(material, 1, file.relativePath(), file.originalName(), file.size(),
                    file.contentType(), description, "首次上传", operator.id());
            saved.add(material);
        }
        return toVos(saved);
    }

    /** 整批校验失败时把已经落盘的文件删掉，避免留下没人引用的孤儿文件 */
    private void discard(List<FileStorageService.StoredFile> stored) {
        for (FileStorageService.StoredFile item : stored) {
            try {
                fileStorageService.delete(item.relativePath());
            } catch (RuntimeException ignored) {
                // 清理失败不影响主流程，最多留一个孤儿文件
            }
        }
    }

    /** 按内容指纹找重复素材；已软删除的不算，允许重新提交同一份文件 */
    private Material findDuplicate(String fileHash, Long excludeMaterialId) {
        if (!StringUtils.hasText(fileHash)) {
            return null;
        }
        LambdaQueryWrapper<Material> wrapper = new LambdaQueryWrapper<Material>()
                .eq(Material::getFileHash, fileHash)
                .ne(Material::getStatus, Material.STATUS_DELETED)
                .last("LIMIT 1");
        if (excludeMaterialId != null) {
            wrapper.ne(Material::getId, excludeMaterialId);
        }
        return materialMapper.selectOne(wrapper);
    }

    private String sha256Of(String relativePath) {
        try (InputStream in = fileStorageService.open(relativePath)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = in.read(buffer)) > 0) {
                digest.update(buffer, 0, read);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (Exception ex) {
            throw new BusinessException("计算文件指纹失败：" + ex.getMessage());
        }
    }

    /**
     * 草稿提交审批：状态转为待审批并通知审批人；提交前 AI 标签已由学生确认或修改。
     */
    @Transactional
    public Vos.MaterialVO submitForReview(Long materialId, AuthUser operator) {
        Material material = require(materialId);
        if (!material.getUploaderId().equals(operator.id())) {
            throw BusinessException.forbidden("只能提交自己上传的素材");
        }
        if (!Material.STATUS_DRAFT.equals(material.getStatus())) {
            throw new BusinessException("只有草稿状态的素材可以提交审批");
        }
        Activity activity = activityMapper.selectById(material.getActivityId());
        if (activity == null) {
            throw BusinessException.notFound("活动不存在");
        }
        if (Activity.STATUS_ARCHIVED.equals(activity.getStatus())) {
            throw new BusinessException("活动已归档，不能再提交素材");
        }
        material.setStatus(Material.STATUS_PENDING);
        materialMapper.updateById(material);

        notificationService.notifyReviewers(operator.id(), operator.role().name(),
                Notification.TYPE_MATERIAL_SUBMITTED, material.getId(), "MATERIAL",
                operator.realName() + " 在《" + activity.getTitle() + "》提交了素材《" + material.getTitle() + "》，待审批",
                "REVIEW_MATERIAL");
        return toVos(List.of(material)).get(0);
    }

    /**
     * 驳回后重新提交：必须改文件或填修改说明，版本号 +1，历史版本与审批记录全部保留。
     */
    @Transactional
    public Vos.MaterialVO resubmit(Long materialId, String description, String changeNote, MultipartFile file,
                                   AuthUser operator) {
        Material material = require(materialId);
        if (!material.getUploaderId().equals(operator.id())) {
            throw BusinessException.forbidden("只能修改自己提交的素材");
        }
        if (!Material.STATUS_REJECTED.equals(material.getStatus())) {
            throw new BusinessException("只有被驳回的素材可以重新提交");
        }
        Activity activity = activityMapper.selectById(material.getActivityId());
        if (activity != null && Activity.STATUS_ARCHIVED.equals(activity.getStatus())) {
            throw new BusinessException("活动已归档，不能再提交素材");
        }
        boolean hasNewFile = file != null && !file.isEmpty();
        String nextDescription = description == null ? material.getDescription() : description;
        boolean descriptionChanged = !Objects.equals(nextDescription, material.getDescription());
        boolean hasChangeNote = StringUtils.hasText(changeNote);
        if (!hasNewFile && !descriptionChanged && !hasChangeNote) {
            throw new BusinessException("请修改素材内容或填写修改说明后再提交");
        }
        String versionNote = hasChangeNote ? changeNote.trim()
                : (descriptionChanged ? "修改素材说明" : null);

        int nextVersion = material.getCurrentVersion() + 1;
        if (hasNewFile) {
            FileStorageService.StoredFile stored = fileStorageService.store(file);
            String hash = sha256Of(stored.relativePath());
            Material duplicate = findDuplicate(hash, material.getId());
            if (duplicate != null) {
                fileStorageService.delete(stored.relativePath());
                throw new BusinessException("不可重复提交：该文件与已有素材《" + duplicate.getTitle()
                        + "》内容完全相同，请勿重复上传");
            }
            material.setFilePath(stored.relativePath());
            material.setFileName(stored.originalName());
            material.setFileSize(stored.size());
            material.setMimeType(stored.contentType());
            material.setFileType(stored.fileType());
            material.setFileHash(hash);
            saveVersion(material, nextVersion, stored.relativePath(), stored.originalName(), stored.size(),
                    stored.contentType(), nextDescription, versionNote, operator.id());
        } else {
            MaterialVersion previous = versionOf(material.getId(), material.getCurrentVersion());
            saveVersion(material, nextVersion,
                    previous == null ? material.getFilePath() : previous.getFilePath(),
                    previous == null ? material.getFileName() : previous.getFileName(),
                    previous == null ? material.getFileSize() : previous.getFileSize(),
                    previous == null ? previous.getMimeType() : previous.getMimeType(),
                    nextDescription, versionNote, operator.id());
        }
        material.setDescription(nextDescription);
        material.setCurrentVersion(nextVersion);
        material.setStatus(Material.STATUS_PENDING);
        materialMapper.updateById(material);

        notificationService.notifyReviewers(operator.id(), operator.role().name(),
                Notification.TYPE_MATERIAL_SUBMITTED, material.getId(), "MATERIAL",
                operator.realName() + " 重新提交了素材《" + material.getTitle() + "》第 " + nextVersion + " 版，待审批",
                "REVIEW_MATERIAL");
        return toVos(List.of(material)).get(0);
    }

    /**
     * 审批：通过则入库并写入向量库；驳回必须填理由。自审会在记录上打标。
     */
    @Transactional
    public Vos.MaterialVO review(Long materialId, String result, String reason, AuthUser operator) {
        Material material = require(materialId);
        if (!Material.STATUS_PENDING.equals(material.getStatus())) {
            throw new BusinessException("该素材当前状态不是待审批，无法重复审批");
        }
        permissionService.assertCanReview(material.getUploaderId(), operator);

        String normalized = result == null ? "" : result.trim().toUpperCase();
        boolean approved;
        if (MaterialReview.RESULT_APPROVED.equals(normalized)) {
            approved = true;
        } else if (MaterialReview.RESULT_REJECTED.equals(normalized)) {
            approved = false;
            if (!StringUtils.hasText(reason)) {
                throw new BusinessException("驳回必须填写理由");
            }
        } else {
            throw new BusinessException("审批结果只能是 APPROVED 或 REJECTED");
        }

        boolean selfReview = permissionService.isSelfReview(material.getUploaderId(), operator.id());

        // 并发兜底：状态只能从「待审批」改一次。重复点击或并发审批拿不到行就直接失败，
        // 不会插出第二条审批记录，也不会卡在锁等待上。
        Material statusPatch = new Material();
        statusPatch.setStatus(approved ? Material.STATUS_APPROVED : Material.STATUS_REJECTED);
        int changed = materialMapper.update(statusPatch, new LambdaUpdateWrapper<Material>()
                .eq(Material::getId, material.getId())
                .eq(Material::getStatus, Material.STATUS_PENDING));
        if (changed == 0) {
            throw new BusinessException("该素材已被审批过，请刷新后查看最新状态");
        }
        material.setStatus(statusPatch.getStatus());

        MaterialReview review = new MaterialReview();
        review.setMaterialId(material.getId());
        review.setVersionNo(material.getCurrentVersion());
        review.setReviewerId(operator.id());
        review.setResult(approved ? MaterialReview.RESULT_APPROVED : MaterialReview.RESULT_REJECTED);
        review.setReason(StringUtils.hasText(reason) ? reason.trim() : null);
        review.setIsSelfReview(selfReview ? 1 : 0);
        reviewMapper.insert(review);

        notificationService.markHandled(operator.id(), Notification.TYPE_MATERIAL_SUBMITTED, material.getId());

        Activity activity = activityMapper.selectById(material.getActivityId());
        String activityTitle = activity == null ? "活动" : activity.getTitle();
        if (approved) {
            AfterCommit.run("素材《" + material.getTitle() + "》写入向量库",
                    () -> knowledgeIndexer.indexMaterial(material));
            notificationService.notify(material.getUploaderId(), Notification.TYPE_MATERIAL_APPROVED,
                    material.getId(), "MATERIAL",
                    "你在《" + activityTitle + "》提交的素材《" + material.getTitle() + "》已通过审批并入库",
                    "VIEW_ACTIVITY");
        } else {
            notificationService.notify(material.getUploaderId(), Notification.TYPE_MATERIAL_REJECTED,
                    material.getId(), "MATERIAL",
                    "你在《" + activityTitle + "》提交的素材《" + material.getTitle() + "》被驳回："
                            + review.getReason(),
                    "EDIT_MATERIAL");
        }
        return toVos(List.of(material)).get(0);
    }

    public Vos.MaterialVO detail(Long id, AuthUser viewer) {
        Material material = require(id);
        assertReadable(material, viewer);
        return toVos(List.of(material)).get(0);
    }

    /**
     * 删除已入库素材：管理员与超级管理员可用。软删除，行保留用于留痕，
     * 列表里显示「已被删除」，同时把切片从向量库摘掉并通知上传者。
     */
    @Transactional
    public Vos.MaterialVO delete(Long materialId, AuthUser operator) {
        Material material = require(materialId);
        permissionService.requireCanManage(operator, "删除素材");
        if (Material.STATUS_DELETED.equals(material.getStatus())) {
            throw new BusinessException("该素材已被删除");
        }
        if (!Material.STATUS_APPROVED.equals(material.getStatus())) {
            throw new BusinessException("只有已入库的素材可以删除");
        }

        Material patch = new Material();
        patch.setStatus(Material.STATUS_DELETED);
        int changed = materialMapper.update(patch, new LambdaUpdateWrapper<Material>()
                .eq(Material::getId, materialId)
                .eq(Material::getStatus, Material.STATUS_APPROVED));
        if (changed == 0) {
            throw new BusinessException("该素材已被删除，请刷新后查看");
        }
        material.setStatus(Material.STATUS_DELETED);

        AfterCommit.run("素材《" + material.getTitle() + "》从向量库移除",
                () -> knowledgeIndexer.removeMaterial(materialId));

        Activity activity = activityMapper.selectById(material.getActivityId());
        String activityTitle = activity == null ? "活动" : activity.getTitle();
        notificationService.notify(material.getUploaderId(), Notification.TYPE_MATERIAL_DELETED,
                material.getId(), "MATERIAL",
                "你在《" + activityTitle + "》提交的素材《" + material.getTitle() + "》已被 "
                        + operator.realName() + " 删除",
                "EDIT_MATERIAL");
        return toVos(List.of(material)).get(0);
    }

    public void assertReadable(Material material, AuthUser viewer) {
        if (material.getUploaderId().equals(viewer.id()) || viewer.canManage()
                || Material.STATUS_APPROVED.equals(material.getStatus())) {
            return;
        }
        throw BusinessException.forbidden("无权查看该素材");
    }

    public List<Vos.MaterialVO> query(MaterialQuery query, AuthUser viewer) {
        LambdaQueryWrapper<Material> wrapper = new LambdaQueryWrapper<Material>().orderByDesc(Material::getId);
        if (query.activityId() != null) {
            wrapper.eq(Material::getActivityId, query.activityId());
        }
        if (query.workNodeId() != null) {
            wrapper.eq(Material::getWorkNodeId, query.workNodeId());
        }
        if (query.uploaderId() != null) {
            wrapper.eq(Material::getUploaderId, query.uploaderId());
        }
        if (StringUtils.hasText(query.status())) {
            wrapper.eq(Material::getStatus, query.status().trim().toUpperCase());
        }
        if (StringUtils.hasText(query.fileType())) {
            wrapper.eq(Material::getFileType, query.fileType().trim().toUpperCase());
        }
        if (StringUtils.hasText(query.keyword())) {
            String kw = query.keyword().trim();
            wrapper.and(w -> w.like(Material::getTitle, kw).or().like(Material::getDescription, kw));
        }
        if (StringUtils.hasText(query.tag())) {
            List<Long> ids = tagMapper.selectList(new LambdaQueryWrapper<MaterialTag>()
                            .like(MaterialTag::getTagName, query.tag().trim()))
                    .stream().map(MaterialTag::getMaterialId).distinct().toList();
            if (ids.isEmpty()) {
                return List.of();
            }
            wrapper.in(Material::getId, ids);
        }
        // 普通学生浏览素材库时只能看到已审批入库的素材；查看"我的提交"时不受此限制。
        // 已被删除的素材只对上传者本人和管理员可见，列表里显示成「已被删除」留痕。
        boolean browsingOthers = query.uploaderId() == null || !query.uploaderId().equals(viewer.id());
        if (!viewer.canManage() && browsingOthers) {
            if (!StringUtils.hasText(query.status())) {
                wrapper.and(w -> w.eq(Material::getStatus, Material.STATUS_APPROVED)
                        .or(own -> own.eq(Material::getStatus, Material.STATUS_DELETED)
                                .eq(Material::getUploaderId, viewer.id())));
            } else if (Material.STATUS_DELETED.equalsIgnoreCase(query.status().trim())) {
                wrapper.eq(Material::getUploaderId, viewer.id());
            } else {
                wrapper.eq(Material::getStatus, Material.STATUS_APPROVED);
            }
        }
        return toVos(materialMapper.selectList(wrapper));
    }

    public List<Vos.MaterialVO> pending(AuthUser viewer) {
        List<Material> materials = materialMapper.selectList(new LambdaQueryWrapper<Material>()
                .eq(Material::getStatus, Material.STATUS_PENDING)
                .orderByAsc(Material::getId));
        List<Vos.MaterialVO> result = toVos(materials);
        if (viewer.isOwner()) {
            return result;
        }
        // 管理员不能审批超级管理员提交的素材，列表里也不展示，避免无效操作
        return result.stream().filter(item -> !"OWNER".equals(item.uploaderRole())).toList();
    }

    public List<Vos.VersionVO> versions(Long materialId, AuthUser viewer) {
        Material material = require(materialId);
        assertReadable(material, viewer);
        Map<Long, String> names = userNamesOf(List.of(material.getUploaderId()));
        return versionMapper.selectList(new LambdaQueryWrapper<MaterialVersion>()
                        .eq(MaterialVersion::getMaterialId, materialId)
                        .orderByDesc(MaterialVersion::getVersionNo))
                .stream()
                .map(version -> new Vos.VersionVO(version.getVersionNo(), version.getFileName(),
                        version.getFileSize(), version.getDescription(), version.getChangeNote(),
                        names.getOrDefault(version.getSubmittedBy(), "未知"), version.getSubmittedAt()))
                .toList();
    }

    public List<Vos.ReviewVO> reviews(Long materialId, AuthUser viewer) {
        Material material = require(materialId);
        assertReadable(material, viewer);
        List<MaterialReview> reviews = reviewMapper.selectList(new LambdaQueryWrapper<MaterialReview>()
                .eq(MaterialReview::getMaterialId, materialId)
                .orderByDesc(MaterialReview::getId));
        Map<Integer, MaterialVersion> versions = versionMapper.selectList(new LambdaQueryWrapper<MaterialVersion>()
                        .eq(MaterialVersion::getMaterialId, materialId)).stream()
                .collect(Collectors.toMap(MaterialVersion::getVersionNo, version -> version, (a, b) -> a));
        List<Long> userIds = new ArrayList<>();
        reviews.forEach(review -> userIds.add(review.getReviewerId()));
        versions.values().forEach(version -> userIds.add(version.getSubmittedBy()));
        Map<Long, String> names = userNamesOf(userIds);
        return reviews.stream().map(review -> {
            MaterialVersion version = versions.get(review.getVersionNo());
            return new Vos.ReviewVO(review.getVersionNo(),
                    version == null ? null : names.getOrDefault(version.getSubmittedBy(), "未知"),
                    version == null ? null : version.getSubmittedAt(),
                    names.getOrDefault(review.getReviewerId(), "未知"), review.getResult(), review.getReason(),
                    Integer.valueOf(1).equals(review.getIsSelfReview()), review.getReviewedAt());
        }).toList();
    }

    public List<Vos.MaterialVO> toVos(List<Material> materials) {
        if (materials == null || materials.isEmpty()) {
            return List.of();
        }
        List<Long> ids = materials.stream().map(Material::getId).toList();
        Map<Long, List<MaterialTag>> tagsByMaterial = tagMapper.selectList(new LambdaQueryWrapper<MaterialTag>()
                        .in(MaterialTag::getMaterialId, ids)).stream()
                .collect(Collectors.groupingBy(MaterialTag::getMaterialId));

        Map<Long, MaterialReview> latestReview = new HashMap<>();
        for (MaterialReview review : reviewMapper.selectList(new LambdaQueryWrapper<MaterialReview>()
                .in(MaterialReview::getMaterialId, ids))) {
            MaterialReview current = latestReview.get(review.getMaterialId());
            if (current == null || review.getVersionNo() > current.getVersionNo()
                    || (review.getVersionNo().equals(current.getVersionNo()) && review.getId() > current.getId())) {
                latestReview.put(review.getMaterialId(), review);
            }
        }

        Map<Long, String> userNames = userNamesOf(materials.stream().map(Material::getUploaderId).toList());
        Map<Long, String> userRoles = new HashMap<>();
        Set<Long> uploaderIds = materials.stream().map(Material::getUploaderId).collect(Collectors.toSet());
        for (SysUser user : userMapper.selectBatchIds(uploaderIds)) {
            userRoles.put(user.getId(), user.getRole());
        }

        Map<Long, WorkNode> nodes = new HashMap<>();
        Set<Long> nodeIds = materials.stream().map(Material::getWorkNodeId).collect(Collectors.toSet());
        for (WorkNode node : workNodeMapper.selectBatchIds(nodeIds)) {
            nodes.put(node.getId(), node);
        }
        Map<Long, String> activityTitles = new HashMap<>();
        Set<Long> activityIds = materials.stream().map(Material::getActivityId).collect(Collectors.toSet());
        for (Activity activity : activityMapper.selectBatchIds(activityIds)) {
            activityTitles.put(activity.getId(), activity.getTitle());
        }

        List<Vos.MaterialVO> result = new ArrayList<>(materials.size());
        for (Material material : materials) {
            List<Vos.TagVO> tags = tagsByMaterial.getOrDefault(material.getId(), List.of()).stream()
                    .sorted(Comparator.comparing(MaterialTag::getId))
                    .map(tag -> new Vos.TagVO(tag.getTagName(), tag.getSource()))
                    .toList();
            MaterialReview review = latestReview.get(material.getId());
            boolean selfReviewed = review != null && Integer.valueOf(1).equals(review.getIsSelfReview());
            String lastReason = review != null && MaterialReview.RESULT_REJECTED.equals(review.getResult())
                    ? review.getReason() : null;
            WorkNode node = nodes.get(material.getWorkNodeId());
            result.add(new Vos.MaterialVO(material.getId(), material.getActivityId(),
                    activityTitles.getOrDefault(material.getActivityId(), "未知活动"),
                    material.getWorkNodeId(), node == null ? "未知节点" : node.getName(),
                    material.getUploaderId(), userNames.getOrDefault(material.getUploaderId(), "未知"),
                    userRoles.getOrDefault(material.getUploaderId(), "STUDENT"),
                    material.getTitle(), material.getFileType(), material.getFileName(), material.getFileSize(),
                    material.getMimeType(), material.getDescription(), material.getCurrentVersion(),
                    material.getStatus(), tags, lastReason, selfReviewed,
                    material.getCreatedAt(), material.getUpdatedAt()));
        }
        return result;
    }

    @Transactional
    public List<Vos.TagVO> addTag(Long materialId, String tagName, String source, AuthUser operator) {
        Material material = require(materialId);
        if (!material.getUploaderId().equals(operator.id()) && !operator.canManage()) {
            throw BusinessException.forbidden("只能维护自己提交的素材标签");
        }
        if (!StringUtils.hasText(tagName)) {
            throw new BusinessException("标签不能为空");
        }
        String name = tagName.trim();
        if (name.length() > 20) {
            throw new BusinessException("单个标签不超过 20 字");
        }
        Long exists = tagMapper.selectCount(new LambdaQueryWrapper<MaterialTag>()
                .eq(MaterialTag::getMaterialId, materialId)
                .eq(MaterialTag::getTagName, name));
        if (exists == null || exists == 0) {
            MaterialTag tag = new MaterialTag();
            tag.setMaterialId(materialId);
            tag.setTagName(name);
            tag.setSource(MaterialTag.SOURCE_MANUAL.equals(source) ? MaterialTag.SOURCE_MANUAL
                    : MaterialTag.SOURCE_AI);
            tagMapper.insert(tag);
            if (Material.STATUS_APPROVED.equals(material.getStatus())) {
                AfterCommit.run("素材《" + material.getTitle() + "》写入向量库",
                        () -> knowledgeIndexer.indexMaterial(material));
            }
        }
        return tags(materialId);
    }

    @Transactional
    public List<Vos.TagVO> removeTag(Long materialId, String tagName, AuthUser operator) {
        Material material = require(materialId);
        if (!material.getUploaderId().equals(operator.id()) && !operator.canManage()) {
            throw BusinessException.forbidden("只能维护自己提交的素材标签");
        }
        tagMapper.delete(new LambdaQueryWrapper<MaterialTag>()
                .eq(MaterialTag::getMaterialId, materialId)
                .eq(MaterialTag::getTagName, tagName));
        return tags(materialId);
    }

    public List<Vos.TagVO> tags(Long materialId) {
        return tagMapper.selectList(new LambdaQueryWrapper<MaterialTag>()
                        .eq(MaterialTag::getMaterialId, materialId)
                        .orderByAsc(MaterialTag::getId))
                .stream().map(tag -> new Vos.TagVO(tag.getTagName(), tag.getSource())).toList();
    }

    public MaterialVersion versionOf(Long materialId, Integer versionNo) {
        return versionMapper.selectOne(new LambdaQueryWrapper<MaterialVersion>()
                .eq(MaterialVersion::getMaterialId, materialId)
                .eq(MaterialVersion::getVersionNo, versionNo));
    }

    public Map<Long, String> userNamesOf(List<Long> userIds) {
        Set<Long> ids = userIds.stream().filter(Objects::nonNull).collect(Collectors.toSet());
        if (ids.isEmpty()) {
            return Map.of();
        }
        return userMapper.selectBatchIds(ids).stream()
                .collect(Collectors.toMap(SysUser::getId, SysUser::getRealName, (a, b) -> a));
    }

    private void saveVersion(Material material, int versionNo, String filePath, String fileName, long fileSize,
                             String mimeType, String description, String changeNote, Long submitterId) {
        MaterialVersion version = new MaterialVersion();
        version.setMaterialId(material.getId());
        version.setVersionNo(versionNo);
        version.setFilePath(filePath);
        version.setFileName(fileName);
        version.setFileSize(fileSize);
        version.setMimeType(mimeType);
        version.setDescription(description);
        version.setChangeNote(changeNote);
        version.setSubmittedBy(submitterId);
        versionMapper.insert(version);
    }
}
