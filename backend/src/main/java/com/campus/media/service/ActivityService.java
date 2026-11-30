package com.campus.media.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.campus.media.ai.KnowledgeIndexer;
import com.campus.media.common.AfterCommit;
import com.campus.media.common.BusinessException;
import com.campus.media.common.Vos;
import com.campus.media.domain.Activity;
import com.campus.media.domain.Article;
import com.campus.media.domain.Material;
import com.campus.media.domain.SysUser;
import com.campus.media.domain.WorkNode;
import com.campus.media.mapper.ActivityMapper;
import com.campus.media.mapper.ArticleMapper;
import com.campus.media.mapper.MaterialMapper;
import com.campus.media.mapper.SysUserMapper;
import com.campus.media.mapper.WorkNodeMapper;
import com.campus.media.security.AuthUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class ActivityService {

    private final ActivityMapper activityMapper;
    private final WorkNodeMapper workNodeMapper;
    private final MaterialMapper materialMapper;
    private final ArticleMapper articleMapper;
    private final SysUserMapper userMapper;
    private final PermissionService permissionService;
    private final KnowledgeIndexer knowledgeIndexer;

    public ActivityService(ActivityMapper activityMapper, WorkNodeMapper workNodeMapper,
                           MaterialMapper materialMapper, ArticleMapper articleMapper,
                           SysUserMapper userMapper, PermissionService permissionService,
                           KnowledgeIndexer knowledgeIndexer) {
        this.activityMapper = activityMapper;
        this.workNodeMapper = workNodeMapper;
        this.materialMapper = materialMapper;
        this.articleMapper = articleMapper;
        this.userMapper = userMapper;
        this.permissionService = permissionService;
        this.knowledgeIndexer = knowledgeIndexer;
    }

    public List<Vos.ActivityVO> list(String status, String keyword) {
        LambdaQueryWrapper<Activity> wrapper = new LambdaQueryWrapper<Activity>().orderByDesc(Activity::getId);
        if (StringUtils.hasText(status)) {
            wrapper.eq(Activity::getStatus, status.trim().toUpperCase());
        }
        if (StringUtils.hasText(keyword)) {
            wrapper.like(Activity::getTitle, keyword.trim());
        }
        List<Activity> activities = activityMapper.selectList(wrapper);
        Map<Long, String> userNames = userNames();
        return activities.stream().map(activity -> toVo(activity, userNames)).toList();
    }

    public Vos.ActivityVO detail(Long id) {
        Activity activity = require(id);
        return toVo(activity, userNames());
    }

    public Activity require(Long id) {
        Activity activity = activityMapper.selectById(id);
        if (activity == null) {
            throw BusinessException.notFound("活动不存在");
        }
        return activity;
    }

    public void assertNotArchived(Activity activity) {
        if (Activity.STATUS_ARCHIVED.equals(activity.getStatus())) {
            throw new BusinessException("活动已归档，不能再新增或修改内容");
        }
    }

    @Transactional
    public Vos.ActivityVO create(String title, String description, LocalDateTime startTime, String location,
                                 AuthUser operator) {
        permissionService.requireCanManage(operator, "创建活动");
        if (!StringUtils.hasText(title)) {
            throw new BusinessException("请填写活动名称");
        }
        Activity activity = new Activity();
        activity.setTitle(title.trim());
        activity.setDescription(description);
        activity.setStartTime(startTime);
        activity.setLocation(location);
        activity.setStatus(Activity.STATUS_ONGOING);
        activity.setCreatedBy(operator.id());
        activityMapper.insert(activity);
        AfterCommit.run("活动《" + activity.getTitle() + "》写入向量库",
                () -> knowledgeIndexer.indexActivity(activity));
        return toVo(activity, userNames());
    }

    @Transactional
    public Vos.ActivityVO update(Long id, String title, String description, LocalDateTime startTime, String location,
                                 AuthUser operator) {
        permissionService.requireCanManage(operator, "编辑活动");
        Activity activity = require(id);
        assertNotArchived(activity);
        if (StringUtils.hasText(title)) {
            activity.setTitle(title.trim());
        }
        activity.setDescription(description);
        activity.setStartTime(startTime);
        activity.setLocation(location);
        activityMapper.updateById(activity);
        AfterCommit.run("活动《" + activity.getTitle() + "》写入向量库",
                () -> knowledgeIndexer.indexActivity(activity));
        return toVo(activity, userNames());
    }

    /**
     * 归档前置条件：所有工作节点已完成，且没有待审批的素材与稿件。
     */
    @Transactional
    public Vos.ActivityVO archive(Long id, AuthUser operator) {
        permissionService.requireCanManage(operator, "归档活动");
        Activity activity = require(id);
        if (Activity.STATUS_ARCHIVED.equals(activity.getStatus())) {
            return toVo(activity, userNames());
        }
        long pendingMaterials = materialMapper.selectCount(new LambdaQueryWrapper<Material>()
                .eq(Material::getActivityId, id)
                .eq(Material::getStatus, Material.STATUS_PENDING));
        long pendingArticles = articleMapper.selectCount(new LambdaQueryWrapper<Article>()
                .eq(Article::getActivityId, id)
                .eq(Article::getStatus, Article.STATUS_PENDING));
        if (pendingMaterials > 0 || pendingArticles > 0) {
            throw new BusinessException("还有 " + pendingMaterials + " 份素材、" + pendingArticles
                    + " 份稿件待审批，处理完才能归档");
        }
        long unfinishedNodes = workNodeMapper.selectCount(new LambdaQueryWrapper<WorkNode>()
                .eq(WorkNode::getActivityId, id)
                .ne(WorkNode::getStatus, WorkNode.STATUS_DONE));
        if (unfinishedNodes > 0) {
            throw new BusinessException("还有 " + unfinishedNodes + " 个工作节点未完成，全部完成后再归档");
        }
        activity.setStatus(Activity.STATUS_ARCHIVED);
        activityMapper.updateById(activity);
        return toVo(activity, userNames());
    }

    private Map<Long, String> userNames() {
        Map<Long, String> names = new HashMap<>();
        for (SysUser user : userMapper.selectList(null)) {
            names.put(user.getId(), user.getRealName());
        }
        return names;
    }

    private Vos.ActivityVO toVo(Activity activity, Map<Long, String> userNames) {
        long nodeCount = workNodeMapper.selectCount(new LambdaQueryWrapper<WorkNode>()
                .eq(WorkNode::getActivityId, activity.getId()));
        long materialCount = materialMapper.selectCount(new LambdaQueryWrapper<Material>()
                .eq(Material::getActivityId, activity.getId())
                .eq(Material::getStatus, Material.STATUS_APPROVED));
        long articleCount = articleMapper.selectCount(new LambdaQueryWrapper<Article>()
                .eq(Article::getActivityId, activity.getId()));
        long pendingCount = materialMapper.selectCount(new LambdaQueryWrapper<Material>()
                .eq(Material::getActivityId, activity.getId())
                .eq(Material::getStatus, Material.STATUS_PENDING))
                + articleMapper.selectCount(new LambdaQueryWrapper<Article>()
                .eq(Article::getActivityId, activity.getId())
                .eq(Article::getStatus, Article.STATUS_PENDING));
        return new Vos.ActivityVO(activity.getId(), activity.getTitle(), activity.getDescription(),
                activity.getStartTime(), activity.getLocation(), activity.getStatus(), activity.getCreatedBy(),
                userNames.getOrDefault(activity.getCreatedBy(), "未知"),
                nodeCount, materialCount, articleCount, pendingCount, activity.getCreatedAt());
    }
}
