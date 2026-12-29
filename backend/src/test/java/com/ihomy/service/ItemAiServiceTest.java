package com.ihomy.service;

import com.ihomy.entity.Furniture;
import com.ihomy.entity.Room;
import com.ihomy.mapper.FurnitureMapper;
import com.ihomy.mapper.HouseMapper;
import com.ihomy.mapper.ItemMapper;
import com.ihomy.mapper.RoomMapper;
import com.ihomy.service.access.ContentAccessService;
import com.ihomy.service.access.ContentAccessService.VisibleFilter;
import com.ihomy.service.access.ViewerScope;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ItemAiServiceTest {
    private final ItemMapper items = mock(ItemMapper.class);
    private final RoomMapper rooms = mock(RoomMapper.class);
    private final FurnitureMapper cabinets = mock(FurnitureMapper.class);
    private final SynonymService synonyms = mock(SynonymService.class);
    private final ContentAccessService access = mock(ContentAccessService.class);
    private final HouseShareService shares = mock(HouseShareService.class);
    private final AiService ai = mock(AiService.class);
    private final FamilyAiConfigService configs = mock(FamilyAiConfigService.class);
    private final ItemLocalParser parser = new ItemLocalParser(items, rooms, cabinets, synonyms, access);
    private final ViewerScope actor = ViewerScope.of(7L, 3L, false);
    private final ItemAiService service = new ItemAiService(
            ai, configs, parser, synonyms, mock(HouseMapper.class), rooms, cabinets, items, access, shares);

    private static Furniture cabinet(long id, long roomId, String name) {
        Furniture cabinet = new Furniture();
        cabinet.setId(id);
        cabinet.setName(name);
        cabinet.setRoomId(roomId);
        return cabinet;
    }

    @Test
    void incompleteOrDuplicateCabinetNamesNeverBindToTheFirstMatch() {
        var a = cabinet(8L, 2L, "玄关柜");
        var b = cabinet(9L, 6L, "玄关柜");
        when(cabinets.selectList(any())).thenReturn(List.of(a,b));
        assertThat(parser.parsePut(3L, "把钥匙放入柜")).isNull();
        var ambiguous = parser.parsePut(3L, "把钥匙放入玄关柜");
        assertThat(ambiguous.furnitureId()).isNull();
        assertThat(ambiguous.roomId()).isNull();
        assertThat(ambiguous.position()).isEqualTo("玄关柜");
        Room room = new Room();
        room.setId(6L);
        room.setName("书房");
        when(rooms.selectList(any())).thenReturn(List.of(room));
        when(cabinets.selectList(any())).thenReturn(List.of(a));
        assertThat(parser.parsePut(3L, "把钥匙放入书房的玄关柜").furnitureId()).isNull();
        var one = parser.parsePut(3L, "把钥匙放入玄关柜左侧第一格");
        assertThat(one.furnitureId()).isEqualTo(8L);
        assertThat(one.position()).isEqualTo("左侧第一格");
    }

    @Test
    void previewKeepsEditableNamesAndAliasesAndDoesNotMutateOrCallModel() {
        when(configs.resolveChain(eq(3L), anyString())).thenReturn(new FamilyAiConfigService.Chain(null, null));
        when(cabinets.selectList(any())).thenReturn(List.of(cabinet(8L, 2L, "玄关柜")));
        var filter = new VisibleFilter(3L, null, List.of(), true);
        when(access.visibleFilter(actor)).thenReturn(filter);
        when(shares.sharedHouseIds(3L)).thenReturn(List.of(91L));
        var candidates = List.<Map<String,Object>>of(
                Map.of("name","钥匙","id",1L,"can_edit",1),
                Map.of("name","钥匙","id",2L,"can_edit",false),
                Map.of("name","钥匙","id",3L,"can_edit",0),
                Map.of("name","钥匙","id",4L),
                Map.of("name","备用钥匙","id",5L,"aliases","后门、钥匙","can_edit",true),
                Map.of("name","钥匙扣","id",6L,"can_edit",1));
        when(items.selectItemByFamily(eq(3L), eq("钥匙"), isNull(), isNull(), isNull(), eq(filter),
                any(), isNull(), isNull())).thenReturn(candidates);
        var preview = service.put(actor, "把钥匙放入玄关柜");
        assertThat(preview.get("requiresConfirmation")).isEqualTo(true);
        var rows = (List<?>) preview.get("matches");
        assertThat(rows.stream().map(row -> (Long) ((Map<?,?>) row).get("id")).toList()).containsExactly(1L,5L);
        assertThat(parser.ownNamed(actor,"钥匙")).containsExactly(candidates.getFirst());
        verify(items, times(2)).selectItemByFamily(eq(3L), eq("钥匙"), isNull(), isNull(), isNull(),
                eq(filter), any(), isNull(), isNull());
        verifyNoMoreInteractions(items);
        verifyNoInteractions(ai);
        verify(synonyms).canonicalOf("钥匙");
        verifyNoMoreInteractions(synonyms);
    }

    @Test
    void decliningExternalParsingStillTriesLocalKeywordsWithoutContactingTheBackup() {
        var local = mock(ItemLocalParser.class);
        var search = new ItemAiService(ai, configs, local, synonyms, mock(HouseMapper.class),
                rooms, cabinets, items, access, shares);
        var main = new FamilyAiConfigService.AiConfig("https://main.invalid", "synthetic", "example",
                1000, "LLM", "OPENAI", null);
        var fallback = new FamilyAiConfigService.AiConfig("https://backup.invalid", "synthetic", "example",
                1000, "LLM", "OPENAI", null);
        when(access.visibleFilter(actor)).thenReturn(new VisibleFilter(3L, null, List.of(), true));
        when(configs.resolveChain(3L, "ITEM_FIND")).thenReturn(new FamilyAiConfigService.Chain(main, fallback));
        when(ai.chatJson(eq(3L), eq("ITEM_FIND"), eq(main), anyString(), anyString()))
                .thenThrow(new AiConsentService.Required());
        var result = search.findWithinFamily(actor, "钥匙");
        assertThat(result.get("aiParsed")).isEqualTo(false);
        assertThat(result.get("keywords")).isEqualTo(List.of("钥匙"));
        verify(ai, never()).chatJson(eq(3L), eq("ITEM_FIND"), eq(fallback), anyString(), anyString());
    }
}
