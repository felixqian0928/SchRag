package com.campus.media.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.campus.media.common.ApiResponse;
import com.campus.media.common.Vos;
import com.campus.media.domain.Activity;
import com.campus.media.domain.Article;
import com.campus.media.domain.Material;
import com.campus.media.domain.NodeWorker;
import com.campus.media.domain.WorkNode;
import com.campus.media.mapper.ActivityMapper;
import com.campus.media.mapper.ArticleMapper;
import com.campus.media.mapper.MaterialMapper;
import com.campus.media.mapper.NodeWorkerMapper;
import com.campus.media.mapper.WorkNodeMapper;
import com.campus.media.security.SecurityUtils;
import com.campus.media.service.NotificationService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/dashboard")
public class DashboardController {

    private final ActivityMapper activityMapper;
    private final MaterialMapper materialMapper;
    private final ArticleMapper articleMapper;
    private final WorkNodeMapper workNodeMapper;
    private final NodeWorkerMapper nodeWorkerMapper;
    private final NotificationService notificationService;

    public DashboardController(ActivityMapper activityMapper, MaterialMapper materialMapper,
                               ArticleMapper articleMapper, WorkNodeMapper workNodeMapper,
                               NodeWorkerMapper nodeWorkerMapper, NotificationService notificationService) {
        this.activityMapper = activityMapper;
        this.materialMapper = materialMapper;
        this.articleMapper = articleMapper;
        this.workNodeMapper = workNodeMapper;
        this.nodeWorkerMapper = nodeWorkerMapper;
        this.notificationService = notificationService;
    }

    @GetMapping
    public ApiResponse<Vos.DashboardVO> dashboard() {
        Long userId = SecurityUtils.currentUserId();
        long activities = activityMapper.selectCount(new LambdaQueryWrapper<Activity>()
                .ne(Activity::getStatus, Activity.STATUS_ARCHIVED));
        // 待审批数量只对老师展示，普通学生不暴露全局审批队列
        boolean canManage = SecurityUtils.canManage();
        long pendingMaterials = canManage ? materialMapper.selectCount(new LambdaQueryWrapper<Material>()
                .eq(Material::getStatus, Material.STATUS_PENDING)) : 0;
        long pendingArticles = canManage ? articleMapper.selectCount(new LambdaQueryWrapper<Article>()
                .eq(Article::getStatus, Article.STATUS_PENDING)) : 0;
        long myNodes = workNodeMapper.selectCount(new LambdaQueryWrapper<WorkNode>()
                .eq(WorkNode::getAssigneeId, userId)
                .ne(WorkNode::getStatus, WorkNode.STATUS_DONE));
        myNodes += nodeWorkerMapper.selectCount(new LambdaQueryWrapper<NodeWorker>()
                .eq(NodeWorker::getUserId, userId));
        long approvedMaterials = materialMapper.selectCount(new LambdaQueryWrapper<Material>()
                .eq(Material::getStatus, Material.STATUS_APPROVED));
        long unread = notificationService.unreadCount(userId);
        return ApiResponse.ok(new Vos.DashboardVO(activities, pendingMaterials, pendingArticles, myNodes,
                approvedMaterials, unread));
    }
}
