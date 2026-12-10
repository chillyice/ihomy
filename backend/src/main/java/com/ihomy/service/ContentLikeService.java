package com.ihomy.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ihomy.common.BizException;
import com.ihomy.common.ResultCode;
import com.ihomy.common.UserNames;
import com.ihomy.entity.Blog;
import com.ihomy.entity.ContentLike;
import com.ihomy.entity.Diary;
import com.ihomy.entity.Anniversary;
import com.ihomy.entity.Photo;
import com.ihomy.entity.SysUser;
import com.ihomy.mapper.AnniversaryMapper;
import com.ihomy.mapper.BlogMapper;
import com.ihomy.mapper.ContentLikeMapper;
import com.ihomy.mapper.DiaryMapper;
import com.ihomy.mapper.PhotoMapper;
import com.ihomy.mapper.SysUserMapper;
import com.ihomy.service.access.ContentKind;
import com.ihomy.service.access.ContentAccessService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 统一点赞业务:博客/日记/照片共用一张 content_like 表,
 * 切换点赞状态并回写各内容的 likeCount 冗余字段;
 * 同家庭内容直接可赞,跨家庭只允许「已分享给本家庭」的内容。
 * 纪念日没有 like_count 列,只记 content_like 行(亲友圈里的「送祝福」,总数实时 COUNT)。
 * 亲友圈里送出的祝福会向内容所属家庭作者发一条站内通知(24h 内同一家庭只提醒一次)。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ContentLikeService {

    private static final String BLESS_NOTIFY_KEY = "ihomy:bless-notify:";

    private final ContentLikeMapper likeMapper;
    private final BlogMapper blogMapper;
    private final DiaryMapper diaryMapper;
    private final PhotoMapper photoMapper;
    private final AnniversaryMapper anniversaryMapper;
    private final SysUserMapper sysUserMapper;
    private final AudienceService audienceService;
    private final ContentAccessService contentAccess;
    private final NotificationService notificationService;
    private final StringRedisTemplate redis;

    /** 切换点赞:已赞则取消,未赞则插入(表 UNIQUE 防重复),返回最新状态与总数 */
    @Transactional
    public Map<String, Object> toggle(Long userId, Long familyId, String contentType, Long contentId) {
        if (!validContent(contentType, contentId, familyId, userId)) {
            throw new BizException(ResultCode.NOT_FOUND);
        }
        LambdaQueryWrapper<ContentLike> qw = new LambdaQueryWrapper<>();
        qw.eq(ContentLike::getContentType, contentType)
          .eq(ContentLike::getContentId, contentId)
          .eq(ContentLike::getUserId, userId);
        ContentLike existing = likeMapper.selectOne(qw);
        boolean liked;
        int delta;
        if (existing != null) {
            likeMapper.deleteById(existing.getId());
            liked = false;
            delta = -1;
        } else {
            ContentLike like = new ContentLike();
            like.setContentType(contentType);
            like.setContentId(contentId);
            like.setUserId(userId);
            like.setFamilyId(familyId);
            try {
                likeMapper.insert(like);
                liked = true;
                delta = 1;
            } catch (org.springframework.dao.DuplicateKeyException e) {
                ContentLike existing2 = likeMapper.selectOne(qw);
                if (existing2 != null) {
                    likeMapper.deleteById(existing2.getId());
                    liked = false;
                    delta = -1;
                } else {
                    liked = true;
                    delta = 0;
                }
            }
        }
        // 原子增量更新 like_count(并发交错不再互相覆盖),与 content_like 的增删同事务落库
        adjustCount(contentType, contentId, delta);
        if (liked && delta > 0 && "anniversary".equals(contentType)) {
            notifyBlessing(familyId, contentId);
        }
        Map<String, Object> result = new HashMap<>();
        result.put("liked", liked);
        result.put("likeCount", likeMapper.countByContent(contentType, contentId));
        return result;
    }

    /** 查询某用户对内容的点赞状态与总数(游客未点赞) */
    public Map<String, Object> state(Long userId, Long familyId, String contentType, Long contentId) {
        if ("diary".equals(contentType)) {
            Diary diary = diaryMapper.selectById(contentId);
            if (diary == null) throw new BizException(ResultCode.NOT_FOUND);
            contentAccess.assertDiaryPrivacy(diary, userId, familyId);
        }
        Map<String, Object> result = new HashMap<>();
        result.put("liked", isLiked(userId, contentType, contentId));
        result.put("likeCount", likeMapper.countByContent(contentType, contentId));
        return result;
    }

    /**
     * 谁送了祝福(只对内容所属家庭开放):默认只回家庭名/圈内称呼;
     * 自家成员的祝福可带成员昵称,绝不暴露外部家庭成员的账号。
     */
    public List<Map<String, Object>> blessers(Long viewerFamilyId, String contentType, Long contentId) {
        if (!"anniversary".equals(contentType) || contentId == null || viewerFamilyId == null) {
            throw new BizException(ResultCode.BAD_REQUEST);
        }
        Anniversary anniversary = anniversaryMapper.selectById(contentId);
        if (anniversary == null || !viewerFamilyId.equals(anniversary.getFamilyId())) {
            throw new BizException(ResultCode.NOT_FOUND);
        }
        List<ContentLike> likes = likeMapper.selectList(new LambdaQueryWrapper<ContentLike>()
                .eq(ContentLike::getContentType, "anniversary")
                .eq(ContentLike::getContentId, contentId)
                .orderByDesc(ContentLike::getCreatedAt)
                .last("LIMIT 200"));
        if (likes.isEmpty()) return List.of();
        Set<Long> userIds = likes.stream().map(ContentLike::getUserId).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, SysUser> users = userIds.isEmpty() ? Map.of()
                : sysUserMapper.selectBatchIds(userIds).stream().collect(Collectors.toMap(SysUser::getId, u -> u));
        Map<Long, Map<String, Object>> labels = audienceService.familyLabels(viewerFamilyId,
                likes.stream().map(ContentLike::getFamilyId).filter(Objects::nonNull).distinct().toList());
        List<Map<String, Object>> result = new ArrayList<>();
        for (ContentLike like : likes) {
            Map<String, Object> item = new LinkedHashMap<>();
            boolean own = viewerFamilyId.equals(like.getFamilyId());
            Map<String, Object> label = labels.get(like.getFamilyId());
            item.put("familyName", label == null ? null : label.get("familyName"));
            item.put("alias", label == null ? null : label.get("alias"));
            item.put("memberName", own ? UserNames.of(users.get(like.getUserId())) : null);
            item.put("createdAt", like.getCreatedAt());
            result.add(item);
        }
        return result;
    }

    /** 亲友圈祝福送达:给内容所属家庭作者发通知;同一家庭 24h 内只提醒一次,取消不通知 */
    private void notifyBlessing(Long likerFamilyId, Long anniversaryId) {
        Anniversary anniversary = anniversaryMapper.selectById(anniversaryId);
        if (anniversary == null || anniversary.getCreatedBy() == null
                || Objects.equals(anniversary.getFamilyId(), likerFamilyId)) {
            return;
        }
        String key = BLESS_NOTIFY_KEY + anniversaryId + ":" + likerFamilyId;
        try {
            if (!Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(key, "1", Duration.ofHours(24)))) return;
        } catch (Exception e) {
            // Redis 不可用时不阻断祝福,只失去幂等保护
            log.warn("bless notify dedupe failed anniv={} family={}", anniversaryId, likerFamilyId, e);
        }
        String who = audienceService.displayName(anniversary.getFamilyId(), likerFamilyId);
        notificationService.createInFamily(anniversary.getCreatedBy(), anniversary.getFamilyId(), "bless",
                "「" + (who == null ? "亲友" : who) + "」给" + anniversary.getName() + "送了祝福",
                anniversaryId, "anniversary", anniversaryId);
    }

    public boolean isLiked(Long userId, String contentType, Long contentId) {
        if (userId == null) return false;
        LambdaQueryWrapper<ContentLike> qw = new LambdaQueryWrapper<>();
        qw.eq(ContentLike::getContentType, contentType)
          .eq(ContentLike::getContentId, contentId)
          .eq(ContentLike::getUserId, userId);
        return likeMapper.selectCount(qw) > 0;
    }

    /** 目标内容必须存在,且与操作者同家庭或已分享给本家庭,否则视为资源不存在 */
    private boolean validContent(String contentType, Long contentId, Long familyId, Long userId) {
        if (contentId == null || familyId == null) return false;
        switch (contentType == null ? "" : contentType) {
            case "blog": {
                Blog b = blogMapper.selectById(contentId);
                if (b == null) return false;
                if (b.getFamilyId().equals(familyId)) return true;
                return !com.ihomy.common.DictConst.VIS_PRIVATE.equals(b.getVisibility())
                        && audienceService.sharedTo(ContentKind.BLOG, contentId, familyId);
            }
            case "diary": {
                Diary d = diaryMapper.selectById(contentId);
                if (d == null) return false;
                contentAccess.assertDiaryPrivacy(d, userId, familyId);
                if (d.getFamilyId().equals(familyId)) return true;
                return !com.ihomy.common.DictConst.VIS_PRIVATE.equals(d.getVisibility())
                        && audienceService.sharedTo(ContentKind.DIARY, contentId, familyId);
            }
            case "photo": {
                Photo p = photoMapper.selectById(contentId);
                if (p == null) return false;
                if (p.getFamilyId().equals(familyId)) return true;
                return !com.ihomy.common.DictConst.VIS_PRIVATE.equals(p.getVisibility())
                        && audienceService.sharedTo(ContentKind.PHOTO, contentId, familyId);
            }
            // 纪念日没有 visibility 列:本家庭可送祝福;亲友圈分享给本家庭的也可(祝福不写对方数据)
            case "anniversary": {
                Anniversary a = anniversaryMapper.selectById(contentId);
                if (a == null) return false;
                if (a.getFamilyId().equals(familyId)) return true;
                return audienceService.sharedTo(ContentKind.ANNIVERSARY, contentId, familyId);
            }
            default:
                return false;
        }
    }

    /** 把点赞数增量原子回写到内容表的 like_count 字段。
     * 用 like_count = like_count + delta 而非「先 COUNT 再 SET」,并发交错时不会互相覆盖;
     * delta 为内部常量(±1/0),拼进 SQL 无注入风险。不存在的 id 自然不会受影响。
     */
    private void adjustCount(String contentType, Long contentId, int delta) {
        if (delta == 0) return;
        String expr = "like_count = like_count + " + delta;
        switch (contentType) {
            case "blog" -> {
                com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<Blog> uw =
                        new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<>();
                uw.eq(Blog::getId, contentId).setSql(expr);
                blogMapper.update(null, uw);
            }
            case "diary" -> {
                com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<Diary> uw =
                        new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<>();
                uw.eq(Diary::getId, contentId).setSql(expr);
                diaryMapper.update(null, uw);
            }
            case "photo" -> {
                com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<Photo> uw =
                        new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<>();
                uw.eq(Photo::getId, contentId).setSql(expr);
                photoMapper.update(null, uw);
            }
            default -> {
            }
        }
    }
}
