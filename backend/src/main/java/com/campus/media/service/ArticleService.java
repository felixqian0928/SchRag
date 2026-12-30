package com.campus.media.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.campus.media.ai.KnowledgeIndexer;
import com.campus.media.common.AfterCommit;
import com.campus.media.common.BusinessException;
import com.campus.media.common.Vos;
import com.campus.media.domain.Activity;
import com.campus.media.domain.Article;
import com.campus.media.domain.ArticleReview;
import com.campus.media.domain.ArticleVersion;
import com.campus.media.domain.NodeWorker;
import com.campus.media.domain.Notification;
import com.campus.media.domain.SysUser;
import com.campus.media.domain.WorkNode;
import com.campus.media.mapper.ActivityMapper;
import com.campus.media.mapper.ArticleMapper;
import com.campus.media.mapper.ArticleReviewMapper;
import com.campus.media.mapper.ArticleVersionMapper;
import com.campus.media.mapper.NodeWorkerMapper;
import com.campus.media.mapper.SysUserMapper;
import com.campus.media.mapper.WorkNodeMapper;
import com.campus.media.security.AuthUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class ArticleService {

    public static final String STATUS_DRAFT = "DRAFT";

    private final ArticleMapper articleMapper;
    private final ArticleVersionMapper versionMapper;
    private final ArticleReviewMapper reviewMapper;
    private final ActivityMapper activityMapper;
    private final WorkNodeMapper workNodeMapper;
    private final NodeWorkerMapper nodeWorkerMapper;
    private final SysUserMapper userMapper;
    private final PermissionService permissionService;
    private final NotificationService notificationService;
    private final KnowledgeIndexer knowledgeIndexer;

    public ArticleService(ArticleMapper articleMapper, ArticleVersionMapper versionMapper,
                          ArticleReviewMapper reviewMapper, ActivityMapper activityMapper,
                          WorkNodeMapper workNodeMapper, SysUserMapper userMapper,
                          PermissionService permissionService, NotificationService notificationService,
                          KnowledgeIndexer knowledgeIndexer, NodeWorkerMapper nodeWorkerMapper) {
        this.articleMapper = articleMapper;
        this.versionMapper = versionMapper;
        this.reviewMapper = reviewMapper;
        this.activityMapper = activityMapper;
        this.workNodeMapper = workNodeMapper;
        this.nodeWorkerMapper = nodeWorkerMapper;
        this.userMapper = userMapper;
        this.permissionService = permissionService;
        this.notificationService = notificationService;
        this.knowledgeIndexer = knowledgeIndexer;
    }

    public Article require(Long id) {
        Article article = articleMapper.selectById(id);
        if (article == null) {
            throw BusinessException.notFound("稿件不存在");
        }
        return article;
    }

    @Transactional
    public Vos.ArticleVO create(Long activityId, String title, String content, AuthUser operator) {
        Activity activity = activityMapper.selectById(activityId);
        if (activity == null) {
            throw BusinessException.notFound("活动不存在");
        }
        if (Activity.STATUS_ARCHIVED.equals(activity.getStatus())) {
            throw new BusinessException("活动已归档，不能再新建稿件");
        }
        if (!StringUtils.hasText(title)) {
            throw new BusinessException("请填写稿件标题");
        }
        if (!canWriteIn(activityId, operator)) {
            throw BusinessException.forbidden("只有老师或该活动的节点负责人可以撰写宣传稿");
        }
        Article article = new Article();
        article.setActivityId(activityId);
        article.setTitle(title.trim());
        article.setAuthorId(operator.id());
        article.setCurrentVersion(1);
        article.setStatus(STATUS_DRAFT);
        articleMapper.insert(article);

        saveVersion(article.getId(), 1, content, "新建草稿", operator.id());
        return toVos(List.of(article)).get(0);
    }

    /**
     * 保存草稿：草稿状态下直接覆盖当前版内容；被驳回后保存会自动生成新版本，旧版本及其审批记录不可改。
     */
    @Transactional
    public Vos.ArticleVO save(Long articleId, String title, String content, String changeNote, AuthUser operator) {
        Article article = require(articleId);
        if (!article.getAuthorId().equals(operator.id())) {
            throw BusinessException.forbidden("只能修改自己撰写的稿件");
        }
        Activity activity = activityMapper.selectById(article.getActivityId());
        if (activity != null && Activity.STATUS_ARCHIVED.equals(activity.getStatus())) {
            throw new BusinessException("活动已归档，不能再修改稿件");
        }
        if (Article.STATUS_PENDING.equals(article.getStatus())) {
            throw new BusinessException("稿件正在审批中，不能修改；如需修改请等审批结果");
        }
        if (Article.STATUS_APPROVED.equals(article.getStatus())) {
            throw new BusinessException("稿件已通过审批，不能再修改");
        }
        if (StringUtils.hasText(title)) {
            article.setTitle(title.trim());
        }
        String nextContent = content == null ? "" : content;
        ArticleVersion current = versionOf(articleId, article.getCurrentVersion());
        String currentContent = current == null || current.getContent() == null ? "" : current.getContent();
        boolean contentChanged = !currentContent.equals(nextContent);

        if (Article.STATUS_REJECTED.equals(article.getStatus())) {
            int nextVersion = article.getCurrentVersion() + 1;
            saveVersion(articleId, nextVersion, nextContent, StringUtils.hasText(changeNote)
                    ? changeNote : "按审批意见修改", operator.id());
            article.setCurrentVersion(nextVersion);
        } else if (contentChanged) {
            // 正文有变化才生成新版本；内容没动时只更新标题，不产生空版本
            int nextVersion = article.getCurrentVersion() + 1;
            saveVersion(articleId, nextVersion, nextContent,
                    StringUtils.hasText(changeNote) ? changeNote : "保存草稿", operator.id());
            article.setCurrentVersion(nextVersion);
        } else if (current == null) {
            saveVersion(articleId, article.getCurrentVersion(), nextContent, "保存草稿", operator.id());
        }
        article.setStatus(STATUS_DRAFT);
        articleMapper.updateById(article);
        return toVos(List.of(article)).get(0);
    }

    @Transactional
    public Vos.ArticleVO submit(Long articleId, String title, String content, String changeNote, AuthUser operator) {
        Article article = require(articleId);
        if (!article.getAuthorId().equals(operator.id())) {
            throw BusinessException.forbidden("只能提交自己撰写的稿件");
        }
        if (!STATUS_DRAFT.equals(article.getStatus()) && !Article.STATUS_REJECTED.equals(article.getStatus())) {
            throw new BusinessException("当前状态不能提交审批");
        }
        Activity activity = activityMapper.selectById(article.getActivityId());
        if (activity == null) {
            throw BusinessException.notFound("活动不存在");
        }
        if (Activity.STATUS_ARCHIVED.equals(activity.getStatus())) {
            throw new BusinessException("活动已归档，不能再提交稿件");
        }
        if (StringUtils.hasText(title)) {
            article.setTitle(title.trim());
        }
        String text = content;
        if (!StringUtils.hasText(text)) {
            ArticleVersion current = versionOf(articleId, article.getCurrentVersion());
            text = current == null ? null : current.getContent();
        }
        if (text == null || text.trim().length() < 10) {
            throw new BusinessException("稿件正文太短，请完善后再提交");
        }
        if (Article.STATUS_REJECTED.equals(article.getStatus())) {
            ArticleVersion previous = versionOf(articleId, article.getCurrentVersion());
            String previousContent = previous == null || previous.getContent() == null ? "" : previous.getContent();
            boolean contentChanged = !Objects.equals(text, previousContent);
            boolean hasChangeNote = StringUtils.hasText(changeNote);
            if (!contentChanged && !hasChangeNote) {
                throw new BusinessException("请修改稿件内容或填写修改说明后再提交");
            }
            int nextVersion = article.getCurrentVersion() + 1;
            saveVersion(articleId, nextVersion, text,
                    hasChangeNote ? changeNote.trim() : "按审批意见修改后重新提交", operator.id());
            article.setCurrentVersion(nextVersion);
        } else {
            ArticleVersion current = versionOf(articleId, article.getCurrentVersion());
            if (current == null) {
                saveVersion(articleId, 1, text, "提交审批", operator.id());
                article.setCurrentVersion(1);
            } else {
                current.setContent(text);
                versionMapper.updateById(current);
            }
        }
        article.setStatus(Article.STATUS_PENDING);
        articleMapper.updateById(article);

        notificationService.notifyReviewers(operator.id(), operator.role().name(),
                Notification.TYPE_ARTICLE_SUBMITTED, article.getId(), "ARTICLE",
                operator.realName() + " 在《" + activity.getTitle() + "》提交了宣传稿《" + article.getTitle() + "》，待审核",
                "REVIEW_ARTICLE");
        return toVos(List.of(article)).get(0);
    }

    @Transactional
    public Vos.ArticleVO review(Long articleId, String result, String reason, AuthUser operator) {
        Article article = require(articleId);
        if (!Article.STATUS_PENDING.equals(article.getStatus())) {
            throw new BusinessException("该稿件当前不是待审核状态");
        }
        permissionService.assertCanReview(article.getAuthorId(), operator);

        String normalized = result == null ? "" : result.trim().toUpperCase();
        boolean approved;
        if (Article.STATUS_APPROVED.equals(normalized)) {
            approved = true;
        } else if (Article.STATUS_REJECTED.equals(normalized)) {
            approved = false;
            if (!StringUtils.hasText(reason)) {
                throw new BusinessException("驳回必须填写理由");
            }
        } else {
            throw new BusinessException("审批结果只能是 APPROVED 或 REJECTED");
        }

        boolean selfReview = permissionService.isSelfReview(article.getAuthorId(), operator.id());

        // 与素材审批同一套并发兜底：只有第一个事务能把状态从待审核改掉，重复点提交不会插出两条审核记录
        Article statusPatch = new Article();
        statusPatch.setStatus(approved ? Article.STATUS_APPROVED : Article.STATUS_REJECTED);
        int changed = articleMapper.update(statusPatch, new LambdaUpdateWrapper<Article>()
                .eq(Article::getId, articleId)
                .eq(Article::getStatus, Article.STATUS_PENDING));
        if (changed == 0) {
            throw new BusinessException("该稿件已被审核过，请刷新后查看最新状态");
        }
        article.setStatus(statusPatch.getStatus());

        ArticleReview review = new ArticleReview();
        review.setArticleId(articleId);
        review.setVersionNo(article.getCurrentVersion());
        review.setReviewerId(operator.id());
        review.setResult(approved ? Article.STATUS_APPROVED : Article.STATUS_REJECTED);
        review.setReason(StringUtils.hasText(reason) ? reason.trim() : null);
        review.setIsSelfReview(selfReview ? 1 : 0);
        reviewMapper.insert(review);

        notificationService.markHandled(operator.id(), Notification.TYPE_ARTICLE_SUBMITTED, articleId);

        Activity activity = activityMapper.selectById(article.getActivityId());
        String activityTitle = activity == null ? "活动" : activity.getTitle();
        if (approved) {
            ArticleVersion version = versionOf(articleId, article.getCurrentVersion());
            String content = version == null ? "" : version.getContent();
            AfterCommit.run("稿件《" + article.getTitle() + "》写入向量库",
                    () -> knowledgeIndexer.indexArticle(article, content));
            notificationService.notify(article.getAuthorId(), Notification.TYPE_ARTICLE_APPROVED, articleId,
                    "ARTICLE", "你在《" + activityTitle + "》的稿件《" + article.getTitle() + "》已通过审核",
                    "VIEW_ACTIVITY");
        } else {
            notificationService.notify(article.getAuthorId(), Notification.TYPE_ARTICLE_REJECTED, articleId,
                    "ARTICLE", "你在《" + activityTitle + "》的稿件《" + article.getTitle() + "》被驳回："
                            + review.getReason(), "EDIT_ARTICLE");
        }
        return toVos(List.of(article)).get(0);
    }

    public Vos.ArticleVO detail(Long id, AuthUser viewer) {
        Article article = require(id);
        assertReadable(article, viewer);
        return toVos(List.of(article)).get(0);
    }

    private void assertReadable(Article article, AuthUser viewer) {
        if (article.getAuthorId().equals(viewer.id()) || viewer.canManage()
                || Article.STATUS_APPROVED.equals(article.getStatus())) {
            return;
        }
        throw BusinessException.forbidden("无权查看该稿件");
    }

    public List<Vos.ArticleVO> query(Long activityId, String status, Long authorId, AuthUser viewer) {
        LambdaQueryWrapper<Article> wrapper = new LambdaQueryWrapper<Article>().orderByDesc(Article::getId);
        if (activityId != null) {
            wrapper.eq(Article::getActivityId, activityId);
        }
        if (authorId != null) {
            wrapper.eq(Article::getAuthorId, authorId);
        }
        if (StringUtils.hasText(status)) {
            wrapper.eq(Article::getStatus, status.trim().toUpperCase());
        }
        if (!viewer.canManage()) {
            wrapper.and(w -> w.eq(Article::getStatus, Article.STATUS_APPROVED)
                    .or().eq(Article::getAuthorId, viewer.id()));
        }
        return toVos(articleMapper.selectList(wrapper));
    }

    public List<Vos.ArticleVO> pending(AuthUser viewer) {
        List<Vos.ArticleVO> result = toVos(articleMapper.selectList(new LambdaQueryWrapper<Article>()
                .eq(Article::getStatus, Article.STATUS_PENDING)
                .orderByAsc(Article::getId)));
        if (viewer.isOwner()) {
            return result;
        }
        // 管理员不能审批超级管理员提交的稿件，列表里也不展示
        return result.stream().filter(item -> !"OWNER".equals(item.authorRole())).toList();
    }

    public List<Vos.ArticleVersionVO> versions(Long articleId, AuthUser viewer) {
        Article article = require(articleId);
        assertReadable(article, viewer);
        List<ArticleVersion> versions = versionMapper.selectList(new LambdaQueryWrapper<ArticleVersion>()
                .eq(ArticleVersion::getArticleId, articleId)
                .orderByDesc(ArticleVersion::getVersionNo));
        Map<Long, String> names = userNames(versions.stream().map(ArticleVersion::getSubmittedBy).toList());
        // 有过审批记录的版本属于留痕，不允许删除
        Set<Integer> reviewed = new HashSet<>(reviewMapper.selectList(new LambdaQueryWrapper<ArticleReview>()
                        .eq(ArticleReview::getArticleId, articleId))
                .stream().map(ArticleReview::getVersionNo).toList());
        boolean editableStatus = STATUS_DRAFT.equals(article.getStatus())
                || Article.STATUS_REJECTED.equals(article.getStatus());
        boolean canDeleteAny = editableStatus && article.getAuthorId().equals(viewer.id()) && versions.size() > 1;
        return versions.stream().map(item -> new Vos.ArticleVersionVO(
                item.getVersionNo(), item.getContent(), item.getChangeNote(),
                names.getOrDefault(item.getSubmittedBy(), "未知"), item.getSubmittedAt(),
                item.getVersionNo().equals(article.getCurrentVersion()),
                canDeleteAny && !reviewed.contains(item.getVersionNo()))).toList();
    }

    /**
     * 删除某个版本记录：只允许作者本人在草稿/驳回状态下删除，
     * 有审批记录的版本、以及最后一个版本不允许删。
     */
    @Transactional
    public void deleteVersion(Long articleId, Integer versionNo, AuthUser operator) {
        Article article = require(articleId);
        if (!article.getAuthorId().equals(operator.id())) {
            throw BusinessException.forbidden("只能删除自己稿件的版本记录");
        }
        if (!STATUS_DRAFT.equals(article.getStatus()) && !Article.STATUS_REJECTED.equals(article.getStatus())) {
            throw new BusinessException("审批中或已通过的稿件不能删除版本记录");
        }
        ArticleVersion target = versionOf(articleId, versionNo);
        if (target == null) {
            throw BusinessException.notFound("该版本不存在");
        }
        Long reviewed = reviewMapper.selectCount(new LambdaQueryWrapper<ArticleReview>()
                .eq(ArticleReview::getArticleId, articleId)
                .eq(ArticleReview::getVersionNo, versionNo));
        if (reviewed != null && reviewed > 0) {
            throw new BusinessException("该版本有审批记录，不能删除");
        }
        Long total = versionMapper.selectCount(new LambdaQueryWrapper<ArticleVersion>()
                .eq(ArticleVersion::getArticleId, articleId));
        if (total == null || total <= 1) {
            throw new BusinessException("至少要保留一个版本");
        }
        versionMapper.deleteById(target.getId());
        if (versionNo.equals(article.getCurrentVersion())) {
            Integer latest = versionMapper.selectList(new LambdaQueryWrapper<ArticleVersion>()
                            .eq(ArticleVersion::getArticleId, articleId)).stream()
                    .map(ArticleVersion::getVersionNo).max(Integer::compareTo).orElse(1);
            article.setCurrentVersion(latest);
            articleMapper.updateById(article);
        }
    }

    public Vos.ReviewVO lastReview(Long articleId) {
        ArticleReview review = reviewMapper.selectOne(new LambdaQueryWrapper<ArticleReview>()
                .eq(ArticleReview::getArticleId, articleId)
                .orderByDesc(ArticleReview::getId)
                .last("limit 1"));
        if (review == null) {
            return null;
        }
        ArticleVersion version = versionOf(articleId, review.getVersionNo());
        List<Long> userIds = new ArrayList<>();
        userIds.add(review.getReviewerId());
        if (version != null) {
            userIds.add(version.getSubmittedBy());
        }
        Map<Long, String> names = userNames(userIds);
        return new Vos.ReviewVO(review.getVersionNo(),
                version == null ? null : names.getOrDefault(version.getSubmittedBy(), "未知"),
                version == null ? null : version.getSubmittedAt(),
                names.getOrDefault(review.getReviewerId(), "未知"),
                review.getResult(), review.getReason(), Integer.valueOf(1).equals(review.getIsSelfReview()),
                review.getReviewedAt());
    }

    public ArticleVersion versionOf(Long articleId, Integer versionNo) {
        return versionMapper.selectOne(new LambdaQueryWrapper<ArticleVersion>()
                .eq(ArticleVersion::getArticleId, articleId)
                .eq(ArticleVersion::getVersionNo, versionNo));
    }

    private boolean canWriteIn(Long activityId, AuthUser operator) {
        if (operator.canManage()) {
            return true;
        }
        Long count = workNodeMapper.selectCount(new LambdaQueryWrapper<WorkNode>()
                .eq(WorkNode::getActivityId, activityId)
                .eq(WorkNode::getAssigneeId, operator.id()));
        if (count != null && count > 0) {
            return true;
        }
        // 工作队伍里的成员同样有权限在该活动下撰稿
        List<Long> nodeIds = workNodeMapper.selectList(new LambdaQueryWrapper<WorkNode>()
                        .eq(WorkNode::getActivityId, activityId))
                .stream().map(WorkNode::getId).toList();
        if (nodeIds.isEmpty()) {
            return false;
        }
        Long workerCount = nodeWorkerMapper.selectCount(new LambdaQueryWrapper<NodeWorker>()
                .eq(NodeWorker::getUserId, operator.id())
                .in(NodeWorker::getNodeId, nodeIds));
        return workerCount != null && workerCount > 0;
    }

    public List<Vos.ArticleVO> toVos(List<Article> articles) {
        if (articles == null || articles.isEmpty()) {
            return List.of();
        }
        Set<Long> activityIds = articles.stream().map(Article::getActivityId).collect(Collectors.toSet());
        Map<Long, String> activityTitles = new HashMap<>();
        for (Activity activity : activityMapper.selectBatchIds(activityIds)) {
            activityTitles.put(activity.getId(), activity.getTitle());
        }
        Map<Long, String> names = userNames(articles.stream().map(Article::getAuthorId).toList());
        Map<Long, String> roles = new HashMap<>();
        for (SysUser user : userMapper.selectBatchIds(
                articles.stream().map(Article::getAuthorId).collect(Collectors.toSet()))) {
            roles.put(user.getId(), user.getRole());
        }

        List<Vos.ArticleVO> result = new ArrayList<>(articles.size());
        for (Article article : articles) {
            ArticleVersion version = versionOf(article.getId(), article.getCurrentVersion());
            Vos.ReviewVO review = lastReview(article.getId());
            boolean selfReviewed = review != null && review.selfReview();
            String lastReason = review != null && Article.STATUS_REJECTED.equals(review.result())
                    ? review.reason() : null;
            result.add(new Vos.ArticleVO(article.getId(), article.getActivityId(),
                    activityTitles.getOrDefault(article.getActivityId(), "未知活动"),
                    article.getTitle(), article.getAuthorId(), names.getOrDefault(article.getAuthorId(), "未知"),
                    roles.getOrDefault(article.getAuthorId(), "STUDENT"), article.getCurrentVersion(),
                    article.getStatus(), version == null ? "" : version.getContent(), lastReason, selfReviewed,
                    article.getCreatedAt(), article.getUpdatedAt()));
        }
        return result;
    }

    private Map<Long, String> userNames(List<Long> ids) {
        Set<Long> distinct = ids.stream().filter(Objects::nonNull).collect(Collectors.toSet());
        if (distinct.isEmpty()) {
            return Map.of();
        }
        return userMapper.selectBatchIds(distinct).stream()
                .collect(Collectors.toMap(SysUser::getId, SysUser::getRealName, (a, b) -> a));
    }

    private void saveVersion(Long articleId, int versionNo, String content, String changeNote, Long submitterId) {
        ArticleVersion version = new ArticleVersion();
        version.setArticleId(articleId);
        version.setVersionNo(versionNo);
        version.setContent(content == null ? "" : content);
        version.setChangeNote(changeNote);
        version.setSubmittedBy(submitterId);
        versionMapper.insert(version);
    }
}
