package com.ihomy.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.ihomy.common.BizException;
import com.ihomy.common.DictConst;
import com.ihomy.entity.ContentAudience;
import com.ihomy.entity.Photo;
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
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 分享给我的聚合:类型计数只含可分享类型,列表过滤已改私密内容并带来源角标。
 */
class ShareReceivedServiceTest {

    private static final Long FAMILY = 2L;

    private final ContentAudienceMapper audienceMapper = mock(ContentAudienceMapper.class);
    private final PhotoMapper photoMapper = mock(PhotoMapper.class);
    private final AlbumMapper albumMapper = mock(AlbumMapper.class);
    private final BlogMapper blogMapper = mock(BlogMapper.class);
    private final DiaryMapper diaryMapper = mock(DiaryMapper.class);
    private final VideoMapper videoMapper = mock(VideoMapper.class);
    private final WishMapper wishMapper = mock(WishMapper.class);
    private final ContentBookMapper bookMapper = mock(ContentBookMapper.class);
    private final AnniversaryMapper anniversaryMapper = mock(AnniversaryMapper.class);
    private final ReminderMapper reminderMapper = mock(ReminderMapper.class);
    private final GameInfoMapper gameInfoMapper = mock(GameInfoMapper.class);
    private final ItemMapper itemMapper = mock(ItemMapper.class);
    private final SignedUrlService signedUrlService = mock(SignedUrlService.class);
    private final ShareReceivedService service = new ShareReceivedService(audienceMapper, photoMapper, albumMapper,
            blogMapper, diaryMapper, videoMapper, wishMapper, bookMapper, anniversaryMapper, reminderMapper,
            gameInfoMapper, itemMapper, signedUrlService);

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, ContentAudience.class);
    }

    @Test
    void summaryKeepsSupportedTypesOnly() {
        when(audienceMapper.countReceivedByType(FAMILY)).thenReturn(List.of(
                countRow("photo", 3L), countRow("vault", 5L), countRow("blog", 1L)));

        List<Map<String, Object>> result = service.summary(FAMILY);

        assertThat(result).extracting(m -> m.get("type")).containsExactly("photo", "blog");
        assertThat(result.get(0)).containsEntry("count", 3L);
    }

    @Test
    void receivedFiltersPrivateContentAndAddsSourceBadge() {
        when(audienceMapper.selectList(any())).thenReturn(List.of(row(1L), row(2L)));
        when(photoMapper.selectBatchIds(any())).thenReturn(List.of(
                photo(1L, DictConst.VIS_CIRCLE, "海边"), photo(2L, DictConst.VIS_PRIVATE, "草稿")));
        when(audienceMapper.selectSharedSources(eq("photo"), eq(FAMILY), anyList()))
                .thenReturn(List.of(Map.of("contentId", 1L, "familyName", "爸妈家", "alias", "老屋")));
        when(signedUrlService.resolve(any())).thenAnswer(i -> i.getArgument(0));

        Map<String, Object> data = service.received(FAMILY, "photo", 1, 20);

        assertThat(data).containsEntry("type", "photo").containsEntry("total", 1);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> items = (List<Map<String, Object>>) data.get("items");
        assertThat(items).hasSize(1);
        assertThat(items.get(0)).containsEntry("contentId", 1L).containsEntry("readOnly", true)
                .containsEntry("title", "海边");
        @SuppressWarnings("unchecked")
        Map<String, Object> source = (Map<String, Object>) items.get(0).get("sharedFrom");
        assertThat(source).containsEntry("alias", "老屋");
    }

    @Test
    void unknownTypeIsRejected() {
        assertThatThrownBy(() -> service.received(FAMILY, "vault", 1, 20))
                .isInstanceOf(BizException.class);
    }

    private Map<String, Object> countRow(String type, Long count) {
        return Map.of("type", type, "count", count);
    }

    private ContentAudience row(Long contentId) {
        ContentAudience row = new ContentAudience();
        row.setContentType("photo");
        row.setContentId(contentId);
        row.setOwnerFamilyId(9L);
        row.setTargetType(DictConst.AUDIENCE_FAMILY);
        row.setTargetId(FAMILY);
        return row;
    }

    private Photo photo(Long id, String visibility, String title) {
        Photo p = new Photo();
        p.setId(id);
        p.setFamilyId(9L);
        p.setVisibility(visibility);
        p.setTitle(title);
        p.setUrl("/files/" + id + ".jpg");
        return p;
    }
}
