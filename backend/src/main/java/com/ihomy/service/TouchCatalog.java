package com.ihomy.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import com.ihomy.common.BizException;
import com.ihomy.common.DictConst;
import com.ihomy.common.ResultCode;
import com.ihomy.dto.TouchDTO.*;
import com.ihomy.entity.*;
import com.ihomy.mapper.*;
import com.ihomy.service.access.ContentAccessService;
import com.ihomy.service.access.ContentKind;
import com.ihomy.service.access.ViewerScope;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 选择和触碰走相同的查找。仅限当前家庭原件，跨家庭分享、文件直链均不作绑定依据。 */
@Service
@RequiredArgsConstructor
public class TouchCatalog {
    private final ContentAccessService access;
    private final RecipeMapper recipes;
    private final VideoMapper videos;
    private final JellyfinService media;
    private final AlbumMapper albums;
    private final ContentBookMapper books;
    private final ItemMapper items;
    private final FurnitureMapper boxes;
    private final AnniversaryMapper anniversaries;
    private final DiaryMapper diaries;

    public Page<Choice> search(ViewerScope viewer, Kind kind, String query, Long before) {
        if (!kind.resource || query.length() > 80 || before != null && before < 1)
            throw new BizException(ResultCode.BAD_REQUEST);
        return lookup(viewer, kind, query.strip(), before, null);
    }

    /** 每种资源一次批查，保持集合里的顺序，同一菜谱可绑定不同动作。 */
    public List<Entry> entries(ViewerScope viewer, List<Ref> refs, boolean editing) {
        Map<Kind, Set<String>> ids = new EnumMap<>(Kind.class);
        Set<Ref> seen = new HashSet<>();
        for (Ref ref : refs) {
            if (ref == null || ref.kind() == null || !ref.kind().allows(ref.action()) ||
                    ref.kind().resource != (ref.id() != null) || !seen.add(ref)) {
                throw new BizException(ResultCode.BAD_REQUEST);
            }
            if (ref.id() != null) {
                if (ref.kind() == Kind.MEDIA ? !ref.id().matches("[a-f0-9]{32}") : !positiveId(ref.id()))
                    throw new BizException(ResultCode.BAD_REQUEST);
                ids.computeIfAbsent(ref.kind(), k -> new HashSet<>()).add(ref.id());
            }
        }
        Map<Kind, Map<String, Choice>> visible = new EnumMap<>(Kind.class);
        ids.forEach((kind, set) -> visible.put(kind, lookup(viewer, kind, "", null, set).rows().stream()
                .collect(Collectors.toMap(Choice::id, Function.identity()))));
        return refs.stream().map(ref -> {
            Choice choice = ref.id() == null ? new Choice(ref.kind(), null, "", null, null, null)
                    : visible.get(ref.kind()).get(ref.id());
            // 不向其他成员泄露失效集合的标题、留言、封面或剩余条目。
            if (choice == null && !editing) throw new BizException(ResultCode.NOT_FOUND);
            return new Entry(ref, choice);
        }).toList();
    }

    private boolean positiveId(String id) {
        try {
            return id.matches("[1-9][0-9]{0,18}") && Long.parseLong(id) > 0;
        } catch (NumberFormatException ignored) {
            return false;
        }
    }

    private Page<Choice> lookup(ViewerScope v, Kind k, String text, Long before, Set<String> ids) {
        return switch (k) {
            case MEDIA -> films(v, text, before, ids);
            case RECIPE -> query(recipes, new LambdaQueryWrapper<>(), v, text, before, ids, Recipe::getId, Recipe::getFamilyId,
                    Recipe::getName, null, null, null,
                    x -> new Choice(k, x.getId(), x.getName(), x.getCoverImage(), null, x.getCuisine()),
                    Recipe::getCoverImage, Recipe::getCuisine);
            case VIDEO -> query(videos, new LambdaQueryWrapper<>(), v, text, before, ids, Video::getId, Video::getFamilyId,
                    Video::getTitle, ContentKind.VIDEO, Video::getUploaderId, Video::getVisibility,
                    x -> new Choice(k, x.getId(), x.getTitle(), x.getPoster(), null, x.getMediaType()),
                    Video::getPoster, Video::getMediaType);
            case ALBUM -> query(albums, new LambdaQueryWrapper<>(), v, text, before, ids, Album::getId, Album::getFamilyId,
                    Album::getName, ContentKind.ALBUM, Album::getCreatedBy, Album::getVisibility,
                    x -> new Choice(k, x.getId(), x.getName(),
                            x.getCoverUrl() == null ? x.getCoverPhotoUrl() : x.getCoverUrl(), null, null),
                    Album::getType, Album::getCoverUrl, Album::getCoverPhotoUrl);
            case BOOK -> query(books, new LambdaQueryWrapper<ContentBook>().eq(ContentBook::getStatus, DictConst.BLOG_PUBLISHED), v, text, before, ids, ContentBook::getId, ContentBook::getFamilyId,
                    ContentBook::getTitle, ContentKind.BOOK, ContentBook::getUploaderId, ContentBook::getVisibility,
                    x -> new Choice(k, x.getId(), x.getTitle(), x.getCoverUrl(), null, x.getAuthor()),
                    ContentBook::getCoverUrl, ContentBook::getAuthor);
            case ITEM -> query(items, new LambdaQueryWrapper<>(), v, text, before, ids, Item::getId, Item::getFamilyId,
                    Item::getName, ContentKind.ITEM, Item::getCreatedBy, Item::getVisibility,
                    x -> new Choice(k, x.getId(), x.getName(), x.getImageUrl(), null, x.getPosition()),
                    Item::getImageUrl, Item::getPosition);
            case BOX -> query(boxes, new LambdaQueryWrapper<>(), v, text, before, ids, Furniture::getId, Furniture::getFamilyId,
                    Furniture::getName, null, null, null,
                    x -> new Choice(k, x.getId(), x.getName(), null, null, null));
            case ANNIVERSARY -> query(anniversaries, new LambdaQueryWrapper<>(), v, text, before, ids, Anniversary::getId, Anniversary::getFamilyId,
                    Anniversary::getName, null, null, null,
                    x -> new Choice(k, x.getId(), x.getName(), null, null, x.getMonth() + "/" + x.getDay()),
                    Anniversary::getMonth, Anniversary::getDay);
            case DIARY -> query(diaries, new LambdaQueryWrapper<>(), v, text, before, ids, Diary::getId, Diary::getFamilyId,
                    Diary::getContent, ContentKind.DIARY, Diary::getAuthorId, Diary::getVisibility,
                    x -> new Choice(k, x.getId(), preview(x), null, x.getAuthorId(), x.getCreatedAt().toLocalDate().toString()),
                    Diary::getCreatedAt);
            default -> throw new BizException(ResultCode.BAD_REQUEST);
        };
    }

    private Page<Choice> films(ViewerScope v, String text, Long before, Set<String> ids) {
        long offset = before == null ? 0 : before;
        // 与放映厅共用当前成员的播放档案，不持久化签名图片或播放地址。
        var works = ids == null ? media.worksPage(v.familyId(), v.userId(), text, offset, 33)
                : media.works(v.familyId(), v.userId(), ids);
        var rows = works.stream().map(work -> new Choice(Kind.MEDIA,
                Objects.toString(work.get("id"), "").replace("-", "").toLowerCase(Locale.ROOT), Objects.toString(work.get("name"), ""),
                (String) work.get("imageUrl"), null, (String) work.get("type")))
                .filter(row -> row.id().matches("[a-fA-F0-9]{32}"))
                .filter(row -> ids == null || ids.contains(row.id()))
                .limit(33).toList();
        return new Page<>(rows.stream().limit(32).toList(), rows.size() > 32 ? offset + 32 : null);
    }

    private String preview(Diary diary) {
        String text = Objects.toString(diary.getContent(), "").strip();
        if (text.isEmpty()) return diary.getCreatedAt().toLocalDate().toString();
        return text.substring(0, text.offsetByCodePoints(0, Math.min(42, text.codePointCount(0, text.length()))));
    }

    @SafeVarargs
    private final <T> Page<Choice> query(BaseMapper<T> mapper, LambdaQueryWrapper<T> q, ViewerScope v, String text, Long before, Set<String> ids,
            SFunction<T, Long> key, SFunction<T, Long> family, SFunction<T, String> title, ContentKind kind,
            SFunction<T, Long> author, SFunction<T, String> visibility, Function<T, Choice> convert,
            SFunction<T, ?>... extra) {
        List<SFunction<T, ?>> columns = new ArrayList<>(List.of(key, family, title));
        q.eq(family, v.familyId());
        if (kind != null) {
            columns.add(author);
            columns.add(visibility);
            access.applyVisible(q, kind, v, family, author, visibility);
        }
        columns.addAll(Arrays.asList(extra));
        q.select(columns);
        if (ids != null) q.in(key, ids.stream().map(Long::valueOf).toList());
        else q.lt(before != null, key, before).like(!text.isEmpty(), title, text).orderByDesc(key).last("LIMIT 33");
        List<T> found = mapper.selectList(q);
        Long next = found.size() > 32 ? key.apply(found.get(31)) : null;
        List<Choice> rows = found.stream().limit(32)
                .filter(row -> Objects.equals(v.familyId(), family.apply(row)))
                .filter(row -> kind == null || access.canView(kind, family.apply(row), author.apply(row),
                        row instanceof Album album ? AlbumVisibility.of(album) : visibility.apply(row), v))
                .map(convert).toList();
        return new Page<>(rows, next);
    }
}
