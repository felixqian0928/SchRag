package com.campus.media.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.campus.media.common.BusinessException;
import com.campus.media.common.Vos;
import com.campus.media.domain.Activity;
import com.campus.media.domain.Material;
import com.campus.media.domain.Notification;
import com.campus.media.domain.SysUser;
import com.campus.media.domain.WorkNode;
import com.campus.media.mapper.ActivityMapper;
import com.campus.media.mapper.MaterialMapper;
import com.campus.media.mapper.SysUserMapper;
import com.campus.media.mapper.WorkNodeMapper;
import com.campus.media.security.AuthUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

@Service
public class WorkNodeService {

    private static final Set<String> TYPES =
            Set.of("PRE_PROMOTION", "ON_SITE", "WRITING", "LAYOUT", "OTHER");
    private static final Set<String> STATUSES =
            Set.of(WorkNode.STATUS_ASSIGNED, WorkNode.STATUS_IN_PROGRESS, WorkNode.STATUS_DONE);

    private final WorkNodeMapper workNodeMapper;
    private final ActivityMapper activityMapper;
    private final SysUserMapper userMapper;
    private final MaterialMapper materialMapper;
    private final PermissionService permissionService;
    private final NotificationService notificationService;
    private final AssignmentService assignmentService;

    public WorkNodeService(WorkNodeMapper workNodeMapper, ActivityMapper activityMapper, SysUserMapper userMapper,
                           MaterialMapper materialMapper, PermissionService permissionService,
                           NotificationService notificationService, AssignmentService assignmentService) {
        this.workNodeMapper = workNodeMapper;
        this.activityMapper = activityMapper;
        this.userMapper = userMapper;
        this.materialMapper = materialMapper;
        this.permissionService = permissionService;
        this.notificationService = notificationService;
        this.assignmentService = assignmentService;
    }

    public WorkNode require(Long nodeId) {
        WorkNode node = workNodeMapper.selectById(nodeId);
        if (node == null) {
            throw BusinessException.notFound("工作节点不存在");
        }
        return node;
    }

    @Transactional
    public Vos.NodeVO create(Long activityId, String name, String type, Long assigneeId,
                             LocalDateTime startTime, LocalDateTime endTime, String remark, AuthUser operator) {
        permissionService.requireCanManage(operator, "创建工作节点");
        Activity activity = activityMapper.selectById(activityId);
        if (activity == null) {
            throw BusinessException.notFound("活动不存在");
        }
        if (Activity.STATUS_ARCHIVED.equals(activity.getStatus())) {
            throw new BusinessException("活动已归档，不能再创建工作节点");
        }
        if (!StringUtils.hasText(name)) {
            throw new BusinessException("请填写节点名称");
        }
        String nodeType = StringUtils.hasText(type) ? type.trim().toUpperCase() : "OTHER";
        if (!TYPES.contains(nodeType)) {
            throw new BusinessException("节点类型不合法");
        }
        SysUser assignee = userMapper.selectById(assigneeId);
        if (assignee == null || !Integer.valueOf(1).equals(assignee.getStatus())) {
            throw new BusinessException("请选择有效的负责学生");
        }
        assertTimeRange(startTime, endTime);
        WorkNode node = new WorkNode();
        node.setActivityId(activityId);
        node.setName(name.trim());
        node.setType(nodeType);
        node.setAssigneeId(assigneeId);
        node.setStartTime(startTime);
        node.setEndTime(endTime);
        node.setStatus(WorkNode.STATUS_ASSIGNED);
        node.setRemark(remark);
        workNodeMapper.insert(node);
        notificationService.notify(assigneeId, Notification.TYPE_NODE_ASSIGNED, node.getId(), "NODE",
                assignmentService.notifyContent(activity, node), "VIEW_ACTIVITY");
        return toVo(node, activity.getTitle());
    }

    @Transactional
    public Vos.NodeVO update(Long nodeId, String name, String type, Long assigneeId,
                             LocalDateTime startTime, LocalDateTime endTime, String remark, AuthUser operator) {
        permissionService.requireCanManage(operator, "编辑工作节点");
        WorkNode node = require(nodeId);
        Activity activity = activityMapper.selectById(node.getActivityId());
        if (activity == null) {
            throw BusinessException.notFound("活动不存在");
        }
        if (Activity.STATUS_ARCHIVED.equals(activity.getStatus())) {
            throw new BusinessException("活动已归档，不能再修改工作节点");
        }
        if (StringUtils.hasText(name)) {
            node.setName(name.trim());
        }
        if (StringUtils.hasText(type)) {
            String nodeType = type.trim().toUpperCase();
            if (!TYPES.contains(nodeType)) {
                throw new BusinessException("节点类型不合法");
            }
            node.setType(nodeType);
        }
        assertTimeRange(startTime, endTime);
        node.setStartTime(startTime);
        node.setEndTime(endTime);
        if (assigneeId != null && !assigneeId.equals(node.getAssigneeId())) {
            SysUser assignee = userMapper.selectById(assigneeId);
            if (assignee == null || !Integer.valueOf(1).equals(assignee.getStatus())) {
                throw new BusinessException("请选择有效的负责学生");
            }
            node.setAssigneeId(assigneeId);
            notificationService.notify(assigneeId, Notification.TYPE_NODE_ASSIGNED, node.getId(), "NODE",
                    assignmentService.notifyContent(activity, node), "VIEW_ACTIVITY");
        }
        node.setRemark(remark);
        workNodeMapper.updateById(node);
        return toVo(node, activity.getTitle());
    }

    private void assertTimeRange(LocalDateTime startTime, LocalDateTime endTime) {
        if (startTime != null && endTime != null && endTime.isBefore(startTime)) {
            throw new BusinessException("工作结束时间不能早于开始时间");
        }
    }

    @Transactional
    public Vos.NodeVO updateStatus(Long nodeId, String status, AuthUser operator) {
        WorkNode node = require(nodeId);
        Activity activity = activityMapper.selectById(node.getActivityId());
        if (activity == null) {
            throw BusinessException.notFound("活动不存在");
        }
        if (Activity.STATUS_ARCHIVED.equals(activity.getStatus())) {
            throw new BusinessException("活动已归档，不能变更节点状态");
        }
        permissionService.requireCanManage(operator, "更新节点状态");
        String next = status == null ? "" : status.trim().toUpperCase();
        if (!STATUSES.contains(next)) {
            throw new BusinessException("节点状态不合法");
        }
        node.setStatus(next);
        workNodeMapper.updateById(node);
        return toVo(node, activity.getTitle());
    }

    @Transactional
    public void delete(Long nodeId, AuthUser operator) {
        permissionService.requireCanManage(operator, "删除工作节点");
        WorkNode node = require(nodeId);
        long materialCount = materialMapper.selectCount(new LambdaQueryWrapper<Material>()
                .eq(Material::getWorkNodeId, nodeId));
        if (materialCount > 0) {
            throw new BusinessException("该节点下已有 " + materialCount + " 份素材，不能删除");
        }
        workNodeMapper.deleteById(nodeId);
    }

    public Vos.NodeVO detail(Long nodeId, AuthUser viewer) {
        WorkNode node = require(nodeId);
        if (!viewer.canManage() && !assignmentService.isNodeMember(nodeId, viewer.id())) {
            throw BusinessException.forbidden("只能查看指派给自己的节点");
        }
        Activity activity = activityMapper.selectById(node.getActivityId());
        return toVo(node, activity == null ? "未知活动" : activity.getTitle());
    }

    public List<Vos.NodeVO> listByActivity(Long activityId) {
        List<WorkNode> nodes = workNodeMapper.selectList(new LambdaQueryWrapper<WorkNode>()
                .eq(WorkNode::getActivityId, activityId)
                .orderByAsc(WorkNode::getId));
        Activity activity = activityMapper.selectById(activityId);
        String activityTitle = activity == null ? "未知活动" : activity.getTitle();
        return nodes.stream().map(node -> toVo(node, activityTitle)).toList();
    }

    public List<Vos.NodeVO> listMine(AuthUser viewer) {
        // 超级管理员拥有最大权限：所有活动的节点都返回，便于直接代传素材
        List<WorkNode> nodes = viewer.isOwner()
                ? workNodeMapper.selectList(new LambdaQueryWrapper<WorkNode>().orderByDesc(WorkNode::getId))
                : assignmentService.nodesOfUser(viewer.id());
        return nodes.stream()
                .sorted((a, b) -> Long.compare(b.getId(), a.getId()))
                .map(node -> {
                    Activity activity = activityMapper.selectById(node.getActivityId());
                    return toVo(node, activity == null ? "未知活动" : activity.getTitle());
                }).toList();
    }

    public String assigneeName(Long userId) {
        SysUser user = userMapper.selectById(userId);
        return user == null ? "未知" : user.getRealName();
    }

    public Vos.NodeVO toVo(WorkNode node, String activityTitle) {
        long materialCount = materialMapper.selectCount(new LambdaQueryWrapper<Material>()
                .eq(Material::getWorkNodeId, node.getId()));
        return new Vos.NodeVO(node.getId(), node.getActivityId(), activityTitle, node.getName(), node.getType(),
                node.getAssigneeId(), assigneeName(node.getAssigneeId()), node.getStartTime(), node.getEndTime(),
                node.getStatus(), node.getRemark(), materialCount, assignmentService.workersOf(node),
                node.getCreatedAt());
    }
}
