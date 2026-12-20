package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.entity.HomesteadApprentice;
import com.ihomy.entity.HomesteadItem;
import com.ihomy.entity.HomesteadPlayer;
import com.ihomy.homestead.content.HomesteadContent;
import com.ihomy.mapper.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.StringRedisTemplate;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * 学徒(第四轮 §8 D):一门技能一名,离线按该技能最低阶动作 40% 产量结算,最多攒 12 小时。
 * 只走 mock 装配,不依赖 Spring 上下文。
 */
class HomesteadApprenticeTest {
    private static final long USER = 7L;
    private final HomesteadContent content = new HomesteadContent();
    private final HomesteadPlayerMapper players = mock(HomesteadPlayerMapper.class);
    private final HomesteadItemMapper items = mock(HomesteadItemMapper.class);
    private final HomesteadSkillMapper skills = mock(HomesteadSkillMapper.class);
    private final HomesteadToolMapper tools = mock(HomesteadToolMapper.class);
    private final HomesteadGearMapper gears = mock(HomesteadGearMapper.class);
    private final HomesteadWearMapper wear = mock(HomesteadWearMapper.class);
    private final HomesteadLoadoutMapper outfits = mock(HomesteadLoadoutMapper.class);
    private final HomesteadRareStatMapper rareStats = mock(HomesteadRareStatMapper.class);
    private final HomesteadBuffMapper buffs = mock(HomesteadBuffMapper.class);
    private final HomesteadApprenticeMapper apprentices = mock(HomesteadApprenticeMapper.class);
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final ObjectMapper mapper = new ObjectMapper();
    private final HomesteadService service = new HomesteadService(content, players, skills, items,
            tools, gears, wear, mock(HomesteadBuildingMapper.class),
            buffs, outfits, mock(HomesteadExpeditionMapper.class),
            rareStats, mock(HomesteadEnhanceStatMapper.class), mock(HomesteadCarryMapper.class),
            mock(HomesteadQuestStateMapper.class), mock(HomesteadQuestMetaMapper.class), mock(HomesteadQuestExchangeMapper.class),
            apprentices, mock(HomesteadWeeklyMapper.class), redis, mock(PointsService.class), new ObjectMapper());
    private final HomesteadPlayer player = new HomesteadPlayer();

    @BeforeEach
    void loadPlayer() {
        player.setUserId(USER);
        player.setLastSettleAt(LocalDateTime.now());
        player.setCoins(100_000L);
        when(players.selectByUserForUpdate(USER)).thenReturn(player);
        when(players.settlementRows(eq(USER), any())).thenAnswer(call -> new HomesteadPlayerMapper.SettlementRows(
                skills.selectList(null), items.selectList(null), tools.selectList(null), wear.selectList(null),
                List.of(), List.of(), outfits.selectList(null), List.of(), List.of(),
                List.of(), List.of(), rareStats.selectList(null)));
    }

    @Test
    void hiringOneApprenticePerSkillCostsCoinsAndUsesTheLowestAction() {
        var out = service.hireApprentice(USER, 1L, "wood", null);

        assertEquals(99_400L, player.getCoins());
        var captor = ArgumentCaptor.forClass(HomesteadApprentice.class);
        verify(apprentices).insert(captor.capture());
        assertEquals("WOOD", captor.getValue().getSkillCode());
        assertEquals(1, captor.getValue().getLevel());
        assertNotNull(captor.getValue().getHiredAt());
        assertNotNull(captor.getValue().getLastSettleAt());
        assertEquals(600L, ((Map<?, ?>) out.get("apprenticeHire")).get("coins"));
    }

    @Test
    void servicesWithoutIdleActionsAndDuplicateHiresAreRejected() {
        assertThrows(BizException.class, () -> service.hireApprentice(USER, 1L, "CONVERT", null),
                "换物是即时服务,没有可挂机的基础动作");

        var hired = new HomesteadApprentice();
        hired.setId(3L);
        hired.setSkillCode("WOOD");
        when(apprentices.selectList(any())).thenReturn(List.of(hired));
        assertThrows(BizException.class, () -> service.hireApprentice(USER, 1L, "WOOD", null));
    }

    @Test
    void settlementKeepsFortyPercentAndCapsAtTwelveHours() {
        var row = apprentice("WOOD", LocalDateTime.now().minusHours(30));
        when(apprentices.selectList(any())).thenReturn(List.of(row));

        service.state(USER, 1L);

        Map<String, Long> pending = readPending(row);
        // 12 小时 × 40%，每 3 秒收 6 份定向主木。
        assertEquals(Map.of("SMALL_TIMBER", 34_560L), pending);
        assertTrue(row.getLastSettleAt().isAfter(LocalDateTime.now().minusMinutes(1)),
                "锚点推进到此刻,溢出的时长不再补发");
        verify(apprentices).updateById(row);
    }

    @Test
    void savedSceneAssignmentsDrawOnlyOneMaterialPerCompletion() {
        var row = apprentice("WOOD", LocalDateTime.now().minusHours(30));
        row.setPending("{\"action\":\"G2_WOOD_T1_ALL\",\"items\":{}}");
        when(apprentices.selectList(any())).thenReturn(List.of(row));
        service.state(USER, 1L);
        var stock = mapper.readTree(row.getPending()).path("items");
        // 5,760 次每次平均 10 份。三种全给会达到 17 万份。
        long total = 0;
        for (String item : List.of("SMALL_TIMBER", "PINE_TWIG", "MULBERRY_BRANCH")) {
            assertTrue(stock.path(item).asLong() > 0);
            total += stock.path(item).asLong();
        }
        assertTrue(total > 52_000 && total < 63_000);
    }

    @Test
    void enteringAgainDoesNotPayTwice() {
        var row = apprentice("WOOD", LocalDateTime.now().minusHours(30));
        when(apprentices.selectList(any())).thenReturn(List.of(row));

        service.state(USER, 1L);
        long first = readPending(row).get("SMALL_TIMBER");
        service.state(USER, 1L);

        assertEquals(first, readPending(row).get("SMALL_TIMBER"), "重复进入不重复发");
    }

    @Test
    void collectingMovesPendingIntoTheBagAndClearsIt() {
        var row = apprentice("WOOD", LocalDateTime.now());
        row.setPending("{\"PINE_TWIG\":12,\"PINE_RESIN\":1}");
        when(apprentices.selectList(any())).thenReturn(List.of(row));

        var out = service.collectApprentice(USER, 1L, "WOOD", null);

        var captor = ArgumentCaptor.forClass(HomesteadItem.class);
        verify(items, times(2)).insert(captor.capture());
        var twig = captor.getAllValues().stream()
                .filter(item -> "PINE_TWIG".equals(item.getItemCode())).findFirst().orElseThrow();
        assertEquals(12L, twig.getQty());
        assertTrue(readPending(row).isEmpty());
        verify(apprentices).updateById(row);
        @SuppressWarnings("unchecked")
        var receipt = (Map<String, Object>) out.get("apprenticeCollect");
        assertEquals(2, ((List<?>) receipt.get("items")).size());
    }

    @Test
    void dismissingTransfersUncollectedStockBeforeDeletingTheRow() {
        var row = apprentice("WOOD", LocalDateTime.now());
        row.setId(9L);
        row.setPending("{\"PINE_TWIG\":3}");
        when(apprentices.selectList(any())).thenReturn(List.of(row));

        var out = service.dismissApprentice(USER, 1L, "WOOD", null);

        assertEquals(List.of(Map.of("item", "PINE_TWIG", "qty", 3L)), ((Map<?, ?>) out.get("apprenticeDismiss")).get("items"));
        verify(items).insert(argThat((HomesteadItem item) -> item.getQty() == 3 && "PINE_TWIG".equals(item.getItemCode())));
        verify(apprentices).deleteById(9L);
        when(apprentices.selectList(any())).thenReturn(List.of());
        assertThrows(BizException.class, () -> service.collectApprentice(USER, 1L, "WOOD", null),
                "解雇后没有学徒可收取");
    }

    @Test
    void changingTheTargetKeepsExistingStockAndCollectingKeepsTheAssignment() {
        var hired = apprentice("WOOD", LocalDateTime.now());
        hired.setPending("{\"PINE_TWIG\":2}");
        when(apprentices.selectList(any())).thenReturn(List.of(hired));
        service.assignApprentice(USER, 1L, "WOOD", "G2_WOOD_T1_B", null);
        hired.setLastSettleAt(LocalDateTime.now().minusMinutes(1));
        service.state(USER, 1L);
        var pending = mapper.readTree(hired.getPending());
        assertEquals(2, pending.path("items").path("PINE_TWIG").asInt());
        assertTrue(pending.path("items").path("MULBERRY_BRANCH").asInt() >= 4);
        service.collectApprentice(USER, 1L, "WOOD", null);
        var cleared = mapper.readTree(hired.getPending());
        assertEquals("G2_WOOD_T1_B", cleared.path("action").asText());
        assertTrue(cleared.path("items").isEmpty());
    }

    @Test
    void selectHireTargetBeforePayingAndOnlyWithinUnlockedSkill() {
        assertThrows(BizException.class, () -> service.hireApprentice(USER, 1L, "WOOD", "G2_WOOD_T7_MAIN", null));
        assertThrows(BizException.class, () -> service.hireApprentice(USER, 1L, "WOOD", "G2_FARM_T1_MAIN", null));
        assertEquals(100_000L, player.getCoins());
        var out = service.hireApprentice(USER, 1L, "WOOD", "G2_WOOD_T1_B", null);
        var captor = ArgumentCaptor.forClass(HomesteadApprentice.class);
        verify(apprentices).insert(captor.capture());
        assertEquals("G2_WOOD_T1_B", mapper.readTree(captor.getValue().getPending()).path("action").asText());
        var rows = (List<?>) ((Map<?, ?>) out.get("apprentice")).get("rows");
        var wood = rows.stream().map(x -> (Map<?, ?>) x).filter(x -> "WOOD".equals(x.get("skill"))).findFirst().orElseThrow();
        assertEquals(7500L, wood.get("cycleMs"));
    }

    @Test
    void collectAllCombinesIdenticalItemsRetainsTargetsAndSkipsEmptyWorkers() {
        var wood = apprentice("WOOD", LocalDateTime.now());
        wood.setPending(mapper.writeValueAsString(Map.of("action", "G2_WOOD_T1_B", "items", Map.of("PINE_TWIG", 5))));
        var farm = apprentice("FARM", LocalDateTime.now());
        farm.setId(2L);
        farm.setPending(mapper.writeValueAsString(Map.of("PINE_TWIG", 2, "BEAN", 9)));
        var sewing = apprentice("SEWING", LocalDateTime.now());
        sewing.setId(3L);
        when(apprentices.selectList(any())).thenReturn(List.of(wood, farm, sewing));
        var out = service.collectAllApprentices(USER, 1L, null);
        var captured = ArgumentCaptor.forClass(HomesteadItem.class);
        verify(items, times(2)).insert(captured.capture());
        assertTrue(captured.getAllValues().stream().anyMatch(x -> x.getQty() == 7 && x.getItemCode().equals("PINE_TWIG")));
        assertEquals(2, ((List<?>) ((Map<?, ?>) out.get("apprenticeCollect")).get("items")).size());
        assertEquals("G2_WOOD_T1_B", mapper.readTree(wood.getPending()).path("action").asText());
        assertTrue(readPending(farm).isEmpty());
        verify(apprentices, never()).updateById(sewing);
        assertThrows(BizException.class, () -> service.collectAllApprentices(USER, 1L, null));
    }

    @Test
    void snapshotListsEverySkillWithEligibility() {
        var view = (Map<?, ?>) service.state(USER, 1L).get("apprentice");
        @SuppressWarnings("unchecked")
        var rows = (List<Map<String, Object>>) view.get("rows");
        assertEquals(16, rows.size());
        assertEquals(600L, view.get("hireCoins"));
        assertEquals(4000, view.get("keepBp"));
        assertEquals(12, view.get("capHours"));
        assertFalse(rows.stream().anyMatch(row -> "CONVERT".equals(row.get("skill"))));
        var trade = rows.stream().filter(row -> "TRADE".equals(row.get("skill"))).findFirst().orElseThrow();
        assertFalse((Boolean) trade.get("eligible"), "即时服务不能雇学徒");
        var wood = rows.stream().filter(row -> "WOOD".equals(row.get("skill"))).findFirst().orElseThrow();
        assertTrue((Boolean) wood.get("eligible"));
        assertEquals("G2_WOOD_T1_MAIN", wood.get("action"));
    }

    private HomesteadApprentice apprentice(String skill, LocalDateTime lastSettleAt) {
        var row = new HomesteadApprentice();
        row.setId(1L);
        row.setUserId(USER);
        row.setSkillCode(skill);
        row.setLevel(1);
        row.setHiredAt(lastSettleAt.minusDays(1));
        row.setLastSettleAt(lastSettleAt);
        return row;
    }

    private Map<String, Long> readPending(HomesteadApprentice row) {
        assertNotNull(row.getPending(), "应当攒下了产出");
        return mapper.readValue(row.getPending(), new TypeReference<Map<String, Long>>() {});
    }
}
