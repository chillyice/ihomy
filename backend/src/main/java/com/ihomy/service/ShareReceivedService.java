package com.ihomy.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ihomy.common.BizException;
import com.ihomy.common.DictConst;
import com.ihomy.common.ResultCode;
import com.ihomy.entity.Album;
import com.ihomy.entity.Anniversary;
import com.ihomy.entity.Blog;
import com.ihomy.entity.ContentAudience;
import com.ihomy.entity.ContentBook;
import com.ihomy.entity.Diary;
import com.ihomy.entity.GameInfo;
import com.ihomy.entity.Item;
import com.ihomy.entity.Photo;
import com.ihomy.entity.Reminder;
import com.ihomy.entity.Video;
import com.ihomy.entity.Wish;
import com.ihomy.mapper.AlbumMapper;
import com.ihomy.mapper.AnniversaryMapper;
import com.ihomy.mapper.BlogMapper;
import com.ihomy.mapper.ContentAudienceMapper;
import com.ihomy.mapper.ContentBookMapper;
import com.ihomy.mapper.DiaryMapper;
import com.ihomy.mapper.GameInfoMapper;
import com.ihomy.mapper.ItemMapper;
import com.ihomy.mapper.PhotoMapper;
import com.ihomy.mapper.ReminderMapper;
import com.ihomy.mapper.VideoMapper;
import com.ihomy.mapper.WishMapper;
import com.ihomy.service.access.ContentKind;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 「分享给我的」聚合入口:接收家庭按内容类型浏览别人分享来的条目。
 *
 * <p>只做只读聚合:先按受众行取内容 id(上限 200,禁止逐条 selectById),
 * 再按类型批量取内容并过滤已删/已改私密,最后内存分页。
 * 最小展示字段 + sharedFrom(家庭名/圈内称呼),不暴露对方成员与家谱。
 */
@Service
@RequiredArgsConstructor
public class ShareReceivedService {

    /** 单次最多扫描的受众行;家庭数据量下足够翻完 */
    private static final int MAX_SCAN = 200;
    private static final int MAX_PAGE_SIZE = 50;

    private static final Set<ContentKind> SUPPORTED = EnumSet.of(
            ContentKind.PHOTO, ContentKind.ALBUM, ContentKind.BLOG, ContentKind.DIARY,
            ContentKind.VIDEO, ContentKind.WISH, ContentKind.BOOK,
            ContentKind.ANNIVERSARY, ContentKind.REMINDER, ContentKind.GAME, ContentKind.ITEM);

    private final ContentAudienceMapper audienceMapper;
    private final PhotoMapper photoMapper;
    private final AlbumMapper albumMapper;
    private final BlogMapper blogMapper;
    private final DiaryMapper diaryMapper;
    private final VideoMapper videoMapper;
    private final WishMapper wishMapper;
    private final ContentBookMapper bookMapper;
    private final AnniversaryMapper anniversaryMapper;
    private final ReminderMapper reminderMapper;
    private final GameInfoMapper gameInfoMapper;
    private final ItemMapper itemMapper;
    private final SignedUrlService signedUrlService;

    /** 按内容类型计数(只统计别人分享给我家的行,自家内容不算) */
    public List<Map<String, Object>> summary(Long familyId) {
        if (familyId == null) return List.of();
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> row : audienceMapper.countReceivedByType(familyId)) {
            String type = String.valueOf(row.get("type"));
            ContentKind kind = find(type);
            if (kind == null) continue;
            long count = row.get("count") == null ? 0 : ((Number) row.get("count")).longValue();
            if (count <= 0) continue;
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("type", kind.code());
            item.put("count", count);
            result.add(item);
        }
        return result;
    }

    /** 某类型的分页列表;type 为空时取计数最多的第一类 */
    public Map<String, Object> received(Long familyId, String type, int page, int size) {
        if (familyId == null) throw new BizException(ResultCode.UNAUTHORIZED);
        ContentKind kind = supported(type);
        if (kind == null) {
            List<Map<String, Object>> summary = summary(familyId);
            kind = summary.isEmpty() ? null : find(String.valueOf(summary.get(0).get("type")));
        }
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        int safePage = Math.max(page, 1);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("page", safePage);
        data.put("size", safeSize);
        if (kind == null) {
            data.put("type", null);
            data.put("total", 0);
            data.put("items", List.of());
            return data;
        }
        List<ContentAudience> rows = audienceMapper.selectList(new LambdaQueryWrapper<ContentAudience>()
                .eq(ContentAudience::getContentType, kind.code())
                .eq(ContentAudience::getTargetType, DictConst.AUDIENCE_FAMILY)
                .eq(ContentAudience::getTargetId, familyId)
                .ne(ContentAudience::getOwnerFamilyId, familyId)
                .orderByDesc(ContentAudience::getId)
                .last("LIMIT " + MAX_SCAN));
        List<Long> ids = rows.stream().map(ContentAudience::getContentId).filter(Objects::nonNull).distinct().toList();
        Map<Long, Map<String, Object>> contents = load(kind, ids);
        Map<Long, Map<String, Object>> sources = sharedSources(kind, familyId, ids);
        List<Map<String, Object>> all = new ArrayList<>();
        for (ContentAudience row : rows) {
            Map<String, Object> content = contents.get(row.getContentId());
            if (content == null) continue;
            Map<String, Object> item = new LinkedHashMap<>(content);
            item.put("type", kind.code());
            item.put("contentId", row.getContentId());
            item.put("sharedAt", row.getCreatedAt());
            item.put("sharedFrom", sources.get(row.getContentId()));
            item.put("readOnly", true);
            all.add(item);
        }
        int from = Math.min((safePage - 1) * safeSize, all.size());
        int to = Math.min(from + safeSize, all.size());
        data.put("type", kind.code());
        data.put("total", all.size());
        data.put("items", new ArrayList<>(all.subList(from, to)));
        return data;
    }

    /** 批量取内容最小视图;已删行由 @TableLogic 过滤,已改私密的分享不再展示 */
    private Map<Long, Map<String, Object>> load(ContentKind kind, List<Long> ids) {
        Map<Long, Map<String, Object>> out = new LinkedHashMap<>();
        if (ids.isEmpty()) return out;
        switch (kind) {
            case PHOTO -> {
                for (Photo p : photoMapper.selectBatchIds(ids)) {
                    if (DictConst.VIS_PRIVATE.equals(p.getVisibility())) continue;
                    Map<String, Object> m = view(display(p.getTitle(), p.getDescription()), null,
                            p.getUrl(), p.getTakenAt() != null ? p.getTakenAt() : p.getCreatedAt());
                    m.put("albumId", p.getAlbumId());
                    out.put(p.getId(), m);
                }
            }
            case ALBUM -> {
                for (Album a : albumMapper.selectBatchIds(ids)) {
                    if (DictConst.VIS_PRIVATE.equals(albumVisibility(a))) continue;
                    String cover = a.getCoverUrl() != null && !a.getCoverUrl().isBlank()
                            ? a.getCoverUrl() : a.getCoverPhotoUrl();
                    out.put(a.getId(), view(a.getName(), null, cover, a.getCreatedAt()));
                }
            }
            case BLOG -> {
                for (Blog b : blogMapper.selectBatchIds(ids)) {
                    if (DictConst.VIS_PRIVATE.equals(b.getVisibility())) continue;
                    out.put(b.getId(), view(b.getTitle(), b.getCategory(), b.getCoverImage(), b.getCreatedAt()));
                }
            }
            case DIARY -> {
                for (Diary d : diaryMapper.selectBatchIds(ids)) {
                    if (DictConst.VIS_PRIVATE.equals(d.getVisibility())) continue;
                    out.put(d.getId(), view(snippet(d.getContent()), null, null, d.getCreatedAt()));
                }
            }
            case VIDEO -> {
                for (Video v : videoMapper.selectBatchIds(ids)) {
                    if (DictConst.VIS_PRIVATE.equals(v.getVisibility())) continue;
                    Map<String, Object> m = view(v.getTitle(), v.getYear() == null ? null : String.valueOf(v.getYear()),
                            v.getPoster(), v.getCreatedAt());
                    out.put(v.getId(), m);
                }
            }
            case WISH -> {
                for (Wish w : wishMapper.selectBatchIds(ids)) {
                    if (DictConst.VIS_PRIVATE.equals(w.getVisibility())) continue;
                    out.put(w.getId(), view(w.getTitle(), w.getCategory(), null, w.getCreatedAt()));
                }
            }
            case BOOK -> {
                for (ContentBook b : bookMapper.selectBatchIds(ids)) {
                    if (DictConst.VIS_PRIVATE.equals(b.getVisibility())) continue;
                    out.put(b.getId(), view(b.getTitle(), b.getAuthor(), b.getCoverUrl(), b.getCreatedAt()));
                }
            }
            case ANNIVERSARY -> {
                for (Anniversary a : anniversaryMapper.selectBatchIds(ids)) {
                    String day = (a.getMonth() == null || a.getDay() == null) ? null
                            : a.getMonth() + "/" + a.getDay();
                    out.put(a.getId(), view(a.getName(), day, null, a.getCreatedAt()));
                }
            }
            case REMINDER -> {
                for (Reminder r : reminderMapper.selectBatchIds(ids)) {
                    out.put(r.getId(), view(r.getTitle(),
                            r.getRemindDate() == null ? null : r.getRemindDate().toString(), null, r.getCreatedAt()));
                }
            }
            case GAME -> {
                for (GameInfo g : gameInfoMapper.selectBatchIds(ids)) {
                    if (DictConst.VIS_PRIVATE.equals(g.getVisibility())) continue;
                    out.put(g.getId(), view(g.getName(), g.getCategory(), null, g.getCreatedAt()));
                }
            }
            case ITEM -> {
                for (Item i : itemMapper.selectBatchIds(ids)) {
                    if (DictConst.VIS_PRIVATE.equals(i.getVisibility())) continue;
                    out.put(i.getId(), view(i.getName(), i.getNote(), i.getImageUrl(), i.getCreatedAt()));
                }
            }
            default -> {
            }
        }
        return out;
    }

    private Map<Long, Map<String, Object>> sharedSources(ContentKind kind, Long familyId, List<Long> ids) {
        if (ids.isEmpty()) return Map.of();
        return audienceMapper.selectSharedSources(kind.code(), familyId, ids).stream()
                .collect(Collectors.toMap(m -> ((Number) m.get("contentId")).longValue(), m -> m, (a, b) -> a));
    }

    private Map<String, Object> view(String title, String summary, String cover, LocalDateTime createdAt) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("title", title);
        m.put("summary", summary);
        m.put("coverUrl", signedUrlService.resolve(cover));
        m.put("createdAt", createdAt);
        return m;
    }

    /** 相册可见范围:新列优先,老数据按 type 推导(与 AlbumService 同口径) */
    private String albumVisibility(Album a) {
        if (a.getVisibility() != null && !a.getVisibility().isBlank()) return a.getVisibility();
        return "private".equals(a.getType()) ? DictConst.VIS_PRIVATE : DictConst.VIS_PUBLIC;
    }

    private String display(String first, String second) {
        if (first != null && !first.isBlank()) return first;
        return second == null || second.isBlank() ? null : second;
    }

    private String snippet(String content) {
        if (content == null || content.isBlank()) return null;
        String flat = content.replaceAll("\\s+", " ").trim();
        return flat.length() > 80 ? flat.substring(0, 80) + "…" : flat;
    }

    /** 路径/参数里的类型码 → 支持的内容类型;未知或不可分享类型一律 BAD_REQUEST */
    private ContentKind supported(String type) {
        if (type == null || type.isBlank() || type.trim().equalsIgnoreCase("all")) return null;
        ContentKind kind = find(type);
        if (kind == null) throw new BizException(ResultCode.BAD_REQUEST);
        return kind;
    }

    private ContentKind find(String type) {
        if (type == null || type.isBlank()) return null;
        for (ContentKind kind : SUPPORTED) {
            if (kind.code().equalsIgnoreCase(type.trim())) return kind;
        }
        return null;
    }
}
