package com.ihomy.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.ihomy.entity.Notification;
import com.ihomy.entity.SysUserRole;
import com.ihomy.mapper.NotificationMapper;
import com.ihomy.mapper.SysUserRoleMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 站内通知业务:评论/回复/家庭申请等场景写入通知,
 * 支持列表/未读数/单条与全部已读。
 */
@Service
@RequiredArgsConstructor
public class NotificationService {
    @org.springframework.beans.factory.annotation.Autowired(required=false)
    private PushSignal.Publisher push;

    private final NotificationMapper notificationMapper;
    private final SysUserRoleMapper sysUserRoleMapper;

    /** 创建通知,receiverId 为空(如无作者)时忽略 */
    public void create(Long receiverId, String type, String content, Long sourceId, String contentType, Long contentId) {
        if (receiverId == null) return;
        Notification n = new Notification();
        n.setReceiverId(receiverId);
        n.setType(type);
        n.setContent(content);
        n.setSourceId(sourceId);
        n.setContentType(contentType);
        n.setContentId(contentId);
        n.setIsRead(0);
        notificationMapper.insert(n);
    }

    /**
     * 家庭内通知:先校验接收者确实在该家庭有角色绑定,否则丢弃。
     * 跨家庭内容不外泄(评论/回复/分享等带家庭上下文的通知一律走这里)。
     */
    public boolean createInFamily(Long receiverId, Long familyId, String type, String content,
                               Long sourceId, String contentType, Long contentId) {
        if (receiverId == null || familyId == null) return false;
        if (!isFamilyMember(receiverId, familyId)) return false;
        create(receiverId, type, content, sourceId, contentType, contentId);
        if (push != null) push.emit(new PushSignal(PushSignal.Kind.FAMILY, familyId, receiverId, null));
        return true;
    }

    /** 用户是否是该家庭成员(查 sys_user_role,不以 sys_user.family_id 为准) */
    public boolean isFamilyMember(Long userId, Long familyId) {
        LambdaQueryWrapper<SysUserRole> qw = new LambdaQueryWrapper<>();
        qw.eq(SysUserRole::getUserId, userId).eq(SysUserRole::getFamilyId, familyId);
        return sysUserRoleMapper.selectCount(qw) > 0;
    }

    /** 最近 50 条通知(倒序) */
    public List<Notification> list(Long receiverId) {
        LambdaQueryWrapper<Notification> qw = new LambdaQueryWrapper<>();
        qw.eq(Notification::getReceiverId, receiverId)
          .orderByDesc(Notification::getCreatedAt).last("LIMIT 50");
        return notificationMapper.selectList(qw);
    }

    /** 未读条数(铃铛角标) */
    public long unreadCount(Long receiverId) {
        LambdaQueryWrapper<Notification> qw = new LambdaQueryWrapper<>();
        qw.eq(Notification::getReceiverId, receiverId).eq(Notification::getIsRead, 0);
        return notificationMapper.selectCount(qw);
    }

    /** 单条标记已读(校验归属) */
    public void markRead(Long id, Long receiverId) {
        LambdaUpdateWrapper<Notification> uw = new LambdaUpdateWrapper<>();
        uw.eq(Notification::getId, id).eq(Notification::getReceiverId, receiverId)
          .set(Notification::getIsRead, 1);
        notificationMapper.update(null, uw);
    }

    /** 全部标记已读 */
    public void markAllRead(Long receiverId) {
        LambdaUpdateWrapper<Notification> uw = new LambdaUpdateWrapper<>();
        uw.eq(Notification::getReceiverId, receiverId)
          .set(Notification::getIsRead, 1);
        notificationMapper.update(null, uw);
    }

    /** 实体转前端视图结构 */
    public Map<String, Object> toView(Notification n) {
        Map<String, Object> m = new HashMap<>();
        m.put("id", n.getId());
        m.put("type", n.getType());
        m.put("content", n.getContent());
        m.put("contentType", n.getContentType());
        m.put("contentId", n.getContentId());
        m.put("isRead", n.getIsRead());
        m.put("createdAt", n.getCreatedAt());
        return m;
    }
}
