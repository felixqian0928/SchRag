package com.campus.media.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.campus.media.common.Vos;
import com.campus.media.domain.Notification;
import com.campus.media.domain.SysUser;
import com.campus.media.mapper.NotificationMapper;
import com.campus.media.mapper.SysUserMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.List;
import java.util.OptionalLong;

@Service
public class NotificationService {

    /** 未读数是"高频读、低频写"的典型场景，缓存 30 秒，写操作立即失效 */
    private static final Duration UNREAD_TTL = Duration.ofSeconds(30);

    private final NotificationMapper notificationMapper;
    private final SysUserMapper userMapper;
    private final CacheService cacheService;

    public NotificationService(NotificationMapper notificationMapper, SysUserMapper userMapper,
                               CacheService cacheService) {
        this.notificationMapper = notificationMapper;
        this.userMapper = userMapper;
        this.cacheService = cacheService;
    }

    public void notify(Long receiverId, String type, Long bizId, String bizType, String content, String actionType) {
        Notification notification = new Notification();
        notification.setReceiverId(receiverId);
        notification.setType(type);
        notification.setBizId(bizId);
        notification.setBizType(bizType);
        notification.setContent(content);
        notification.setIsRead(0);
        notification.setActionType(actionType);
        notificationMapper.insert(notification);
        cacheService.evict(unreadKey(receiverId));
    }

    /**
     * 待审批通知：普通学生提交 → 所有管理员与超级管理员；超级管理员提交 → 只有超级管理员（自审，管理员无权审批）。
     */
    public void notifyReviewers(Long submitterId, String submitterRole, String type, Long bizId, String bizType,
                                String content, String actionType) {
        List<SysUser> reviewers = userMapper.selectList(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getStatus, 1)
                .in(SysUser::getRole, List.of("OWNER", "ADMIN")));
        if ("OWNER".equals(submitterRole)) {
            reviewers = reviewers.stream().filter(user -> "OWNER".equals(user.getRole())).toList();
        }
        for (SysUser reviewer : reviewers) {
            if (reviewer.getId().equals(submitterId) && "OWNER".equals(submitterRole)) {
                notify(reviewer.getId(), type, bizId, bizType, content + "（自审）", actionType);
            } else if (!reviewer.getId().equals(submitterId)) {
                notify(reviewer.getId(), type, bizId, bizType, content, actionType);
            }
        }
    }

    /**
     * 审批动作完成后，把审批人自己的那条"待处理"通知标记已读。
     * 否则通知中心会一直挂着一条点进去却已经没有内容的待办，看起来像系统出错。
     */
    @Transactional
    public void markHandled(Long receiverId, String type, Long bizId) {
        notificationMapper.update(null, new LambdaUpdateWrapper<Notification>()
                .eq(Notification::getReceiverId, receiverId)
                .eq(Notification::getType, type)
                .eq(Notification::getBizId, bizId)
                .eq(Notification::getIsRead, 0)
                .set(Notification::getIsRead, 1));
        cacheService.evict(unreadKey(receiverId));
    }

    public List<Vos.NotificationVO> list(Long userId, boolean unreadOnly) {
        LambdaQueryWrapper<Notification> wrapper = new LambdaQueryWrapper<Notification>()
                .eq(Notification::getReceiverId, userId)
                .orderByDesc(Notification::getId);
        if (unreadOnly) {
            wrapper.eq(Notification::getIsRead, 0);
        }
        return notificationMapper.selectList(wrapper).stream().map(this::toVo).toList();
    }

    public long unreadCount(Long userId) {
        String key = unreadKey(userId);
        OptionalLong cached = cacheService.getCount(key);
        if (cached.isPresent()) {
            return cached.getAsLong();
        }
        long count = notificationMapper.selectCount(new LambdaQueryWrapper<Notification>()
                .eq(Notification::getReceiverId, userId)
                .eq(Notification::getIsRead, 0));
        cacheService.putCount(key, count, UNREAD_TTL);
        return count;
    }

    @Transactional
    public void markRead(Long id, Long userId) {
        Notification notification = notificationMapper.selectById(id);
        if (notification == null || !notification.getReceiverId().equals(userId)) {
            return;
        }
        notification.setIsRead(1);
        notificationMapper.updateById(notification);
        cacheService.evict(unreadKey(userId));
    }

    @Transactional
    public void markAllRead(Long userId) {
        List<Notification> unread = notificationMapper.selectList(new LambdaQueryWrapper<Notification>()
                .eq(Notification::getReceiverId, userId)
                .eq(Notification::getIsRead, 0));
        unread.forEach(item -> {
            item.setIsRead(1);
            notificationMapper.updateById(item);
        });
        cacheService.evict(unreadKey(userId));
    }

    private String unreadKey(Long userId) {
        return "campus:notify:unread:" + userId;
    }

    private Vos.NotificationVO toVo(Notification notification) {
        return new Vos.NotificationVO(notification.getId(), notification.getType(), notification.getBizId(),
                notification.getBizType(), notification.getContent(),
                Integer.valueOf(1).equals(notification.getIsRead()), notification.getActionType(),
                notification.getCreatedAt());
    }
}
