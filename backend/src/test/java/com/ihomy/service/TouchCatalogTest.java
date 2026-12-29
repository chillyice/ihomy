package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.dto.TouchDTO.*;
import com.ihomy.entity.*;
import com.ihomy.mapper.*;
import com.ihomy.service.access.ContentAccessService;
import com.ihomy.service.access.ViewerScope;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class TouchCatalogTest {
    @org.junit.jupiter.api.BeforeAll
    static void entities() {
        var config = new com.baomidou.mybatisplus.core.MybatisConfiguration();
        for (Class<?> entity : List.of(Recipe.class, Album.class, Video.class, Diary.class)) {
            var assistant = new org.apache.ibatis.builder.MapperBuilderAssistant(config, entity.getName());
            assistant.setCurrentNamespace(entity.getName());
            com.baomidou.mybatisplus.core.metadata.TableInfoHelper.initTableInfo(assistant, entity);
        }
    }

    private final RecipeMapper recipes = mock(RecipeMapper.class);
    private final VideoMapper videos = mock(VideoMapper.class);
    private final DiaryMapper diaries = mock(DiaryMapper.class);
    private final AlbumMapper albums = mock(AlbumMapper.class);
    private final JellyfinService media = mock(JellyfinService.class);
    private final TouchCatalog catalog = new TouchCatalog(new ContentAccessService(), recipes, videos,
            media, albums, mock(ContentBookMapper.class), mock(ItemMapper.class), mock(FurnitureMapper.class),
            mock(AnniversaryMapper.class), diaries);
    private final ViewerScope member = ViewerScope.of(33L, 8L, false);
    private final Ref ref = new Ref(Kind.RECIPE, "1", "COOK");

    @Test
    void rejectsCommandsInvalidIdsAndDuplicates() {
        for (Ref invalid : List.of(new Ref(Kind.RECIPE, "1", "DELETE"), new Ref(Kind.DIARY, "1", "COOK"),
                new Ref(Kind.RECIPE, "-1", "OPEN"), new Ref(Kind.VIDEO, null, "OPEN"),
                new Ref(Kind.ITEM, "https://example.com", "OPEN"), new Ref(Kind.MEDIA, "../", "OPEN"),
                new Ref(Kind.ITEM, "9999999999999999999", "OPEN"), new Ref(Kind.MESSAGE, "1", "OPEN"))) {
            assertThrows(BizException.class, () -> catalog.entries(member, List.of(invalid), false));
        }
        assertThrows(BizException.class, () -> catalog.entries(member, List.of(ref, ref), false));
        verifyNoInteractions(recipes, videos, diaries, albums, media);
    }

    @Test
    void dynamicShortcutsNeverPersistDatedOrExternalDestinations() {
        for (Kind k : Kind.values()) {
            if (k.resource) continue;
            var entry = catalog.entries(member, List.of(new Ref(k, null, "OPEN")), false).getFirst();
            assertEquals(k, entry.content().kind());
            assertNull(entry.content().id());
        }
    }

    @Test
    void batchResolvesWithoutChangingOrderAndHidesStaleCollection() {
        Recipe r = new Recipe();
        r.setId(1L);
        r.setFamilyId(8L);
        r.setName("Soup");
        when(recipes.selectList(any())).thenReturn(List.of(r));
        var all = List.of(ref, new Ref(Kind.TODAY_TASKS, null, "OPEN"), new Ref(Kind.RECIPE, "1", "OPEN"));
        assertEquals(all, catalog.entries(member, all, false).stream().map(Entry::ref).toList());
        verify(recipes).selectList(any());
        r.setFamilyId(7L);
        assertThrows(BizException.class, () -> catalog.entries(member, all, false));
        assertNull(catalog.entries(member, all, true).getFirst().content());
    }

    @Test
    void privateDiaryStillAuthorOnlyEvenForOwner() {
        Diary d = new Diary();
        d.setId(1L);
        d.setFamilyId(8L);
        d.setAuthorId(12L);
        d.setCreatedAt(java.time.LocalDateTime.now());
        d.setVisibility("PRIVATE");
        when(diaries.selectList(any())).thenReturn(List.of(d));
        List<Ref> request = List.of(new Ref(Kind.DIARY, "1", "OPEN"));
        assertThrows(BizException.class, () -> catalog.entries(ViewerScope.of(5L, 8L, true), request, false));
        assertDoesNotThrow(() -> catalog.entries(ViewerScope.of(12L, 8L, false), request, false));
    }

    @Test
    void legacyAlbumTypeAndFamilyOfPublicVideoAreEnforced() {
        Album album = new Album();
        album.setFamilyId(8L);
        album.setId(1L);
        album.setType("private");
        album.setCreatedBy(44L);
        Video video = new Video();
        video.setFamilyId(55L);
        video.setId(1L);
        video.setVisibility("PUBLIC");
        when(albums.selectList(any())).thenReturn(List.of(album));
        when(videos.selectList(any())).thenReturn(List.of(video));
        for (Kind kind : List.of(Kind.ALBUM, Kind.VIDEO)) {
            assertThrows(BizException.class, () -> catalog.entries(member, List.of(new Ref(kind, "1", "OPEN")), false));
        }
    }

    @Test
    void moviePickerRequestsOnePageFromTheMembersWholeLibrary() {
        var movies = java.util.stream.IntStream.range(0, 33)
                .mapToObj(n -> Map.<String, Object>of("name", "Film " + n, "id", "%032x".formatted(n)))
                .toList();
        when(media.worksPage(8L, 33L, "电影 & Film", 1024, 33)).thenReturn(movies);
        Page<Choice> page = catalog.search(member, Kind.MEDIA, " 电影 & Film ", 1024L);
        assertEquals(32, page.rows().size());
        assertEquals("Film 0", page.rows().getFirst().title());
        assertEquals(1056L, page.before());
        verify(media).worksPage(8L, 33L, "电影 & Film", 1024, 33);
        verifyNoMoreInteractions(media);
    }

    @Test
    void onlyCurrentMembersMediaProfileCanSupplyMovieMetadata() {
        String id = "a".repeat(32);
        var film = new Ref(Kind.MEDIA, id, "PLAY");
        when(media.works(8L, 33L, java.util.Set.of(id))).thenReturn(List.of(Map.of("name", "Movie", "id", "AAAAAAAA-AAAA-AAAA-AAAA-AAAAAAAAAAAA", "type", "Movie")));
        assertEquals("Movie", catalog.entries(member, List.of(film), false).getFirst().content().title());
        assertThrows(BizException.class, () -> catalog.entries(ViewerScope.of(4L, 8L, true), List.of(film), false));
    }
}
