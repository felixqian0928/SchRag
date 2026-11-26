package com.campus.media.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.campus.media.common.BusinessException;
import com.campus.media.common.Vos;
import com.campus.media.domain.Activity;
import com.campus.media.domain.MemberProfile;
import com.campus.media.domain.MemberSkill;
import com.campus.media.domain.NodeWorker;
import com.campus.media.domain.Notification;
import com.campus.media.domain.SysUser;
import com.campus.media.domain.WorkNode;
import com.campus.media.mapper.ActivityMapper;
import com.campus.media.mapper.NodeWorkerMapper;
import com.campus.media.mapper.SysUserMapper;
import com.campus.media.mapper.WorkNodeMapper;
import com.campus.media.security.AuthUser;
import com.campus.media.security.Role;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 指派与可用性：
 * - 空闲/忙碌不落库，按"工作开关 + 任务时间区间重叠"实时推算，避免手改状态绕过冲突；
 * - 忙碌的学生仍可被指派，但必须带 force=true（前端先弹确认框）；
 * - 工作队伍 = 主负责人 ∪ node_worker，主负责人不能通过移除队伍成员的方式删掉。
 */
@Service
public class AssignmentService {

    public static final String AVAILABILITY_IDLE = "IDLE";
    public static final String AVAILABILITY_BUSY = "BUSY";
    public static final String AVAILABILITY_OFF = "OFF";

    public List<String> typeKeywords(String type) {
        return TYPE_KEYWORDS.getOrDefault(type, TYPE_KEYWORDS.get("OTHER"));
    }

    /** 节点类型 → 相关的技能/意向关键词，用于规则评分与无 Key 时的兜底建议。 */
    private static final Map<String, List<String>> TYPE_KEYWORDS = Map.of(
            "PRE_PROMOTION", List.of("宣传", "海报", "设计", "文案", "排版", "新媒体"),
            "ON_SITE", List.of("摄影", "摄像", "拍摄", "视频", "图片", "直播"),
            "WRITING", List.of("写稿", "新闻写作", "文案", "采访", "稿件", "编辑"),
            "LAYOUT", List.of("排版", "设计", "公众号", "新媒体", "美工"),
            "OTHER", List.of("摄影", "写稿", "剪辑", "设计", "采访", "排版"));

    public record Availability(String code, String text, List<String> conflicts) {
        public boolean busy() {
            return AVAILABILITY_BUSY.equals(code);
        }
    }

    private final WorkNodeMapper workNodeMapper;
    private final NodeWorkerMapper nodeWorkerMapper;
    private final SysUserMapper userMapper;
    private final ActivityMapper activityMapper;
    private final MemberService memberService;
    private final PermissionService permissionService;
    private final NotificationService notificationService;

    public AssignmentService(WorkNodeMapper workNodeMapper, NodeWorkerMapper nodeWorkerMapper,
                             SysUserMapper userMapper, ActivityMapper activityMapper,
                             MemberService memberService, PermissionService permissionService,
                             NotificationService notificationService) {
        this.workNodeMapper = workNodeMapper;
        this.nodeWorkerMapper = nodeWorkerMapper;
        this.userMapper = userMapper;
        this.activityMapper = activityMapper;
        this.memberService = memberService;
        this.permissionService = permissionService;
        this.notificationService = notificationService;
    }

    public boolean isNodeMember(Long nodeId, Long userId) {
        WorkNode node = workNodeMapper.selectById(nodeId);
        if (node == null) {
            return false;
        }
        if (userId.equals(node.getAssigneeId())) {
            return true;
        }
        Long count = nodeWorkerMapper.selectCount(new LambdaQueryWrapper<NodeWorker>()
                .eq(NodeWorker::getNodeId, nodeId)
                .eq(NodeWorker::getUserId, userId));
        return count != null && count > 0;
    }

    public List<WorkNode> nodesOfUser(Long userId) {
        List<WorkNode> nodes = new ArrayList<>(workNodeMapper.selectList(new LambdaQueryWrapper<WorkNode>()
                .eq(WorkNode::getAssigneeId, userId)));
        List<Long> nodeIds = nodeWorkerMapper.selectList(new LambdaQueryWrapper<NodeWorker>()
                        .eq(NodeWorker::getUserId, userId))
                .stream().map(NodeWorker::getNodeId).toList();
        if (!nodeIds.isEmpty()) {
            nodes.addAll(workNodeMapper.selectBatchIds(nodeIds));
        }
        return nodes.stream().distinct().toList();
    }

    /** 当前节点的全部工作人员 id（主负责人 + 追加成员），用来给候选人打「已指派」标记 */
    private Set<Long> workerIdsOf(WorkNode node) {
        Set<Long> ids = new LinkedHashSet<>();
        if (node.getAssigneeId() != null) {
            ids.add(node.getAssigneeId());
        }
        nodeWorkerMapper.selectList(new LambdaQueryWrapper<NodeWorker>()
                        .eq(NodeWorker::getNodeId, node.getId()))
                .forEach(worker -> ids.add(worker.getUserId()));
        return ids;
    }

    public List<Vos.NodeWorkerVO> workersOf(WorkNode node) {
        List<Vos.NodeWorkerVO> workers = new ArrayList<>();
        SysUser primary = userMapper.selectById(node.getAssigneeId());        if (primary != null) {
            workers.add(new Vos.NodeWorkerVO(primary.getId(), primary.getRealName(), primary.getAvatarPath(),
                    false, node.getCreatedAt()));
        }
        List<NodeWorker> extra = nodeWorkerMapper.selectList(new LambdaQueryWrapper<NodeWorker>()
                .eq(NodeWorker::getNodeId, node.getId())
                .orderByAsc(NodeWorker::getId));
        for (NodeWorker worker : extra) {
            SysUser user = userMapper.selectById(worker.getUserId());
            if (user == null) {
                continue;
            }
            workers.add(new Vos.NodeWorkerVO(user.getId(), user.getRealName(), user.getAvatarPath(),
                    Integer.valueOf(1).equals(worker.getForceAssigned()), worker.getAssignedAt()));
        }
        return workers;
    }

    /**
     * 可用性推算：工作开关 OFF 直接判"不工作"；否则看所选时间段内是否已有未完成节点。
     */
    public Availability availabilityOf(SysUser user, LocalDateTime from, LocalDateTime to, Long excludeNodeId) {
        if (SysUser.WORK_STATUS_OFF.equals(user.getWorkStatus())) {
            return new Availability(AVAILABILITY_OFF, "不工作", List.of());
        }
        if (from == null || to == null) {
            return new Availability(AVAILABILITY_IDLE, "空闲", List.of());
        }
        List<String> conflicts = new ArrayList<>();
        for (WorkNode node : nodesOfUser(user.getId())) {
            if (excludeNodeId != null && excludeNodeId.equals(node.getId())) {
                continue;
            }
            if (WorkNode.STATUS_DONE.equals(node.getStatus())) {
                continue;
            }
            if (overlaps(node, from, to)) {
                conflicts.add(node.getName());
            }
        }
        if (conflicts.isEmpty()) {
            return new Availability(AVAILABILITY_IDLE, "空闲", List.of());
        }
        return new Availability(AVAILABILITY_BUSY, "忙碌", conflicts);
    }

    private boolean overlaps(WorkNode node, LocalDateTime from, LocalDateTime to) {
        LocalDateTime nodeStart = node.getStartTime();
        LocalDateTime nodeEnd = node.getEndTime();
        if (nodeStart == null && nodeEnd == null) {
            return false;
        }
        if (nodeStart == null) {
            nodeStart = nodeEnd.minusMinutes(1);
        }
        if (nodeEnd == null) {
            nodeEnd = nodeStart.plusMinutes(1);
        }
        return from.isBefore(nodeEnd) && to.isAfter(nodeStart);
    }

    public List<Vos.CandidateVO> candidates(WorkNode node, LocalDateTime from, LocalDateTime to) {
        Activity activity = activityMapper.selectById(node.getActivityId());
        String haystack = searchText(activity, node);
        List<SysUser> students = userMapper.selectList(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getRole, Role.STUDENT.name())
                .eq(SysUser::getJoinStatus, SysUser.JOIN_ACTIVE)
                .eq(SysUser::getStatus, 1)
                .orderByAsc(SysUser::getId));

        List<Vos.CandidateVO> candidates = new ArrayList<>();
        Set<Long> team = workerIdsOf(node);
        for (SysUser student : students) {
            Availability availability = availabilityOf(student, from, to, node.getId());
            Match match = match(student, node, haystack);
            boolean recommended = AVAILABILITY_IDLE.equals(availability.code()) && match.score() >= 20;
            candidates.add(new Vos.CandidateVO(student.getId(), student.getRealName(), student.getUsername(),
                    student.getAvatarPath(), student.getWorkStatus(), availability.code(),
                    availability.text(), memberService.tagsOf(student.getId()), availability.conflicts(),
                    match.score(), match.comment(), recommended, team.contains(student.getId())));
        }
        return sort(candidates);
    }

    public List<Vos.CandidateVO> sort(List<Vos.CandidateVO> candidates) {
        return candidates.stream()
                .sorted(Comparator.comparingInt((Vos.CandidateVO c) -> rank(c.availability()))
                        .thenComparing(c -> c.recommended() ? 0 : 1)
                        .thenComparing(Comparator.comparingInt(Vos.CandidateVO::matchScore).reversed())
                        .thenComparing(Vos.CandidateVO::userId))
                .toList();
    }

    private int rank(String availability) {
        return switch (availability) {
            case AVAILABILITY_IDLE -> 0;
            case AVAILABILITY_BUSY -> 1;
            default -> 2;
        };
    }

    private record Match(int score, String comment) {
    }

    /**
     * 无大模型时的本地匹配：技能/意向/特长与节点描述的命中情况 → 分值 + 一句简述。
     */
    private Match match(SysUser student, WorkNode node, String haystack) {
        List<String> hits = new ArrayList<>();
        int score = 0;
        for (MemberSkill skill : memberService.skillsOf(student.getId())) {
            String name = skill.getSkillName();
            if (haystack.contains(name.toLowerCase(Locale.ROOT))) {
                score += 18;
                if (skill.getProficiency() != null && skill.getProficiency() >= 4) {
                    score += 6;
                }
                hits.add(name);
            }
        }
        MemberProfile profile = memberService.profileOf(student.getId());
        if (profile != null) {
            for (String intent : MemberService.splitTokens(profile.getWorkIntents())) {
                if (haystack.contains(intent.toLowerCase(Locale.ROOT))) {
                    score += 12;
                    addOnce(hits, intent);
                }
            }
            for (String specialty : MemberService.splitTokens(profile.getSpecialties())) {
                if (haystack.contains(specialty.toLowerCase(Locale.ROOT))) {
                    score += 6;
                    addOnce(hits, specialty);
                }
            }
            if (StringUtils.hasText(profile.getWorkExperience())) {
                for (String keyword : TYPE_KEYWORDS.getOrDefault(node.getType(), List.of())) {
                    if (profile.getWorkExperience().contains(keyword) && !hits.contains(keyword)) {
                        score += 4;
                        addOnce(hits, keyword);
                    }
                }
            }
            if (profile.getDailyHours() != null && profile.getDailyHours().doubleValue() >= 3) {
                score += 3;
            }
        }
        score = Math.min(score, 100);
        String comment = hits.isEmpty()
                ? "档案与该节点没有明显技能交集，可结合线下沟通确认"
                : "匹配技能/意向：" + String.join("、", hits.stream().limit(4).toList());
        return new Match(score, comment);
    }

    private void addOnce(List<String> hits, String value) {
        if (!hits.contains(value)) {
            hits.add(value);
        }
    }

    private String searchText(Activity activity, WorkNode node) {
        StringBuilder sb = new StringBuilder();
        if (activity != null) {
            sb.append(activity.getTitle() == null ? "" : activity.getTitle()).append(' ')
                    .append(activity.getDescription() == null ? "" : activity.getDescription()).append(' ');
        }
        sb.append(node.getName() == null ? "" : node.getName()).append(' ')
                .append(node.getRemark() == null ? "" : node.getRemark()).append(' ');
        for (String keyword : TYPE_KEYWORDS.getOrDefault(node.getType(), List.of())) {
            sb.append(keyword).append(' ');
        }
        return sb.toString().toLowerCase(Locale.ROOT);
    }

    @Transactional
    public Vos.NodeWorkerVO addWorker(Long nodeId, Long userId, boolean force,
                                      LocalDateTime from, LocalDateTime to, AuthUser operator) {
        permissionService.requireCanManage(operator, "指派工作者");
        WorkNode node = workNodeMapper.selectById(nodeId);
        if (node == null) {
            throw BusinessException.notFound("工作节点不存在");
        }
        Activity activity = activityMapper.selectById(node.getActivityId());
        if (activity != null && Activity.STATUS_ARCHIVED.equals(activity.getStatus())) {
            throw new BusinessException("活动已归档，不能再指派工作者");
        }
        SysUser target = permissionService.requireUser(userId);
        if (!Role.STUDENT.name().equals(target.getRole())) {
            throw new BusinessException("只能指派普通学生");
        }
        if (!SysUser.JOIN_ACTIVE.equals(target.getJoinStatus())) {
            throw new BusinessException("该学生还未正式加入组织");
        }
        if (userId.equals(node.getAssigneeId()) || isNodeMember(nodeId, userId)) {
            throw new BusinessException("该学生已在工作队伍中");
        }
        LocalDateTime start = from != null ? from : node.getStartTime();
        LocalDateTime end = to != null ? to : node.getEndTime();
        Availability availability = availabilityOf(target, start, end, nodeId);
        if (availability.busy() && !force) {
            throw new BusinessException(409, "该学生在对应时间段内有其他工作（"
                    + String.join("、", availability.conflicts()) + "），请确认后再指派");
        }
        NodeWorker worker = new NodeWorker();
        worker.setNodeId(nodeId);
        worker.setUserId(userId);
        worker.setAssignedBy(operator.id());
        worker.setForceAssigned(availability.busy() ? 1 : 0);
        nodeWorkerMapper.insert(worker);

        String timeText = describeTime(start, end);
        notificationService.notify(userId, Notification.TYPE_NODE_WORKER_ASSIGNED, nodeId, "NODE",
                (activity == null ? "" : activity.getTitle() + " / ") + node.getName()
                        + (timeText.isEmpty() ? "" : "（" + timeText + "）") + " 把你加入了工作队伍",
                "VIEW_ACTIVITY");
        return new Vos.NodeWorkerVO(target.getId(), target.getRealName(), target.getAvatarPath(),
                availability.busy(), worker.getAssignedAt());
    }

    @Transactional
    public void removeWorker(Long nodeId, Long userId, AuthUser operator) {
        permissionService.requireCanManage(operator, "移除工作者");
        WorkNode node = workNodeMapper.selectById(nodeId);
        if (node == null) {
            throw BusinessException.notFound("工作节点不存在");
        }
        if (userId.equals(node.getAssigneeId())) {
            throw new BusinessException("主负责人不能直接移出工作队伍，请先改派负责人");
        }
        nodeWorkerMapper.delete(new LambdaQueryWrapper<NodeWorker>()
                .eq(NodeWorker::getNodeId, nodeId)
                .eq(NodeWorker::getUserId, userId));
    }

    public String describeTime(LocalDateTime start, LocalDateTime end) {
        if (start == null && end == null) {
            return "";
        }
        String from = start == null ? "不限" : start.toString().replace('T', ' ').substring(0, 16);
        String to = end == null ? "不限" : end.toString().replace('T', ' ').substring(0, 16);
        return from + " ~ " + to;
    }

    /** 节点创建/改派时的通知文案，带上时间段，方便学生判断冲突。 */
    public String notifyContent(Activity activity, WorkNode node) {
        String timeText = describeTime(node.getStartTime(), node.getEndTime());
        return "你被指派了新的工作节点：" + (activity == null ? "" : activity.getTitle() + " / ")
                + node.getName() + (timeText.isEmpty() ? "" : "（" + timeText + "）");
    }

    public Set<Long> nodeIdsOfUser(Long userId) {
        Set<Long> ids = new LinkedHashSet<>();
        workNodeMapper.selectList(new LambdaQueryWrapper<WorkNode>().eq(WorkNode::getAssigneeId, userId))
                .forEach(node -> ids.add(node.getId()));
        nodeWorkerMapper.selectList(new LambdaQueryWrapper<NodeWorker>().eq(NodeWorker::getUserId, userId))
                .forEach(worker -> ids.add(worker.getNodeId()));
        return ids;
    }

    public Map<Long, List<Vos.NodeWorkerVO>> workersByNodes(List<WorkNode> nodes) {
        Map<Long, List<Vos.NodeWorkerVO>> map = new HashMap<>();
        for (WorkNode node : nodes) {
            map.put(node.getId(), workersOf(node));
        }
        return map;
    }
}
