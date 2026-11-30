package com.campus.media.common;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 接口出参视图集合。统一放在一处，避免 PO 直接外泄（尤其是密码、内部路径等字段）。
 */
public final class Vos {

    private Vos() {
    }

    public record UserVO(Long id, String username, String realName, String role, Integer status,
                         String gender, String studentNo, String college, String major, String className,
                         boolean admin, String avatarPath,
                         String workStatus, String joinStatus, boolean profileCompleted,
                         LocalDateTime createdAt) {
    }

    public record TagVO(String name, String source) {
    }

    public record SkillVO(String name, Integer proficiency) {
    }

    /**
     * 成员档案：基础信息来自 sys_user，画像部分来自 member_profile / member_skill，
     * tags 是把档案提炼成的可指派标签。
     */
    public record MemberProfileVO(Long userId, String username, String realName, String role, boolean admin,
                                  String gender, String studentNo, String college, String major, String className,
                                  String avatarPath,
                                  String workStatus, String joinStatus,
                                  String specialties, List<String> workIntents,
                                  BigDecimal dailyHours, LocalDate availableFrom, LocalDate availableTo,
                                  String workExperience, List<SkillVO> skills, List<String> tags,
                                  boolean profileCompleted) {
    }

    public record InviteVO(String orgName, String inviteCode) {
    }

    public record JoinApplicationVO(Long id, Long userId, String username, String realName, String role,
                                    String gender, String studentNo, String college, String major, String className,
                                    String avatarPath,
                                    String inviteCode, String status, String applyRemark, String reviewReason,
                                    String reviewerName, LocalDateTime reviewedAt, LocalDateTime createdAt) {
    }

    public record NodeWorkerVO(Long userId, String realName, String avatarPath, boolean forceAssigned,
                               LocalDateTime assignedAt) {
    }

    /**
     * 可指派候选人。availability：IDLE 空闲（绿）/ BUSY 忙碌（红）/ OFF 不工作（灰）。
     * assigned=true 表示已经在当前节点的工作队伍里，界面上给"已指派"标识而不是指派按钮。
     */
    public record CandidateVO(Long userId, String realName, String username, String avatarPath,
                              String workStatus, String availability, String availabilityText,
                              List<String> tags, List<String> conflictNodes, int matchScore,
                              String aiComment, boolean recommended, boolean assigned) {
    }

    /**
     * 指派前给老师看的 AI 分析：活动/节点理解 + 候选人适配简述。
     */
    public record AssignmentPlanVO(Long nodeId, String activityTitle, String nodeName,
                                   LocalDateTime startTime, LocalDateTime endTime,
                                   String analysis, List<String> keyPoints, List<String> requiredSkills,
                                   boolean aiGenerated, String model, String notice,
                                   List<CandidateVO> candidates) {
    }

    public record ActivityVO(Long id, String title, String description, LocalDateTime startTime, String location,
                             String status, Long createdBy, String creatorName,
                             long nodeCount, long materialCount, long articleCount, long pendingCount,
                             LocalDateTime createdAt) {
    }

    public record NodeVO(Long id, Long activityId, String activityTitle, String name, String type,
                         Long assigneeId, String assigneeName, LocalDateTime startTime, LocalDateTime endTime,
                         String status, String remark, long materialCount, List<NodeWorkerVO> workers,
                         LocalDateTime createdAt) {
    }

    public record MaterialVO(Long id, Long activityId, String activityTitle, Long workNodeId, String nodeName,
                             Long uploaderId, String uploaderName, String uploaderRole,
                             String title, String fileType, String fileName, Long fileSize, String mimeType,
                             String description, Integer currentVersion, String status,
                             List<TagVO> tags, String lastReviewReason, boolean selfReviewed,
                             LocalDateTime createdAt, LocalDateTime updatedAt) {
    }

    public record VersionVO(Integer versionNo, String fileName, Long fileSize, String description,
                            String changeNote, String submitterName, LocalDateTime submittedAt) {
    }

    /** 稿件版本：带正文，便于点击某条版本记录直接回看/回填内容 */
    public record ArticleVersionVO(Integer versionNo, String content, String changeNote,
                                   String submitterName, LocalDateTime submittedAt,
                                   boolean current, boolean deletable) {
    }

    public record ReviewVO(Integer versionNo, String submitterName, LocalDateTime submittedAt,
                           String reviewerName, String result, String reason,
                           boolean selfReview, LocalDateTime reviewedAt) {
    }

    public record ArticleVO(Long id, Long activityId, String activityTitle, String title,
                            Long authorId, String authorName, String authorRole, Integer currentVersion,
                            String status, String content, String lastReviewReason, boolean selfReviewed,
                            LocalDateTime createdAt, LocalDateTime updatedAt) {
    }

    public record NotificationVO(Long id, String type, Long bizId, String bizType, String content,
                                 boolean isRead, String actionType, LocalDateTime createdAt) {
    }

    public record AiTagSuggestion(Long materialId, List<TagVO> tags, String recognition, boolean aiGenerated,
                                  String model, String notice) {
    }

    public record AiDraft(String title, String content, List<Long> referenceMaterialIds, boolean aiGenerated,
                          String model, String notice) {
    }

    public record AiSearchHit(String bizType, Long bizId, String title, String content, double score) {
    }

    public record AiPolish(String content, boolean aiGenerated, String model, String notice) {
    }

    public record DashboardVO(long activities, long pendingMaterials, long pendingArticles, long myNodes,
                              long approvedMaterials, long unreadNotifications) {
    }
}
