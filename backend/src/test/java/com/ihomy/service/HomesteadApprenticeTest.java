package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.entity.HomesteadApprentice;
import com.ihomy.entity.HomesteadApprenticeMeta;
import com.ihomy.entity.HomesteadBuilding;
import com.ihomy.entity.HomesteadGear;
import com.ihomy.entity.HomesteadItem;
import com.ihomy.entity.HomesteadPlayer;
import com.ihomy.entity.HomesteadSkill;
import com.ihomy.entity.HomesteadTool;
import com.ihomy.homestead.content.HomesteadContent;
import com.ihomy.homestead.content.SkillDef;
import com.ihomy.homestead.core.HomesteadTrade;
import com.ihomy.mapper.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.StringRedisTemplate;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * 学徒 v2:学堂解锁与槽位、采集/加工/高阶服务分级、六条升级线、单日工时与冷却、
 * 定时换钱/换物/琢石/强化、流水线保存轮转与扩充。全部走 mock 装配,不依赖 Spring 上下文。
 */
class HomesteadApprenticeTest {
    private static final long USER = 7L;
    private static final long FAMILY = 1L;
    private static final long QUOTA_2H = 7_200_000L;

    private final HomesteadContent content = new HomesteadContent();
    private final HomesteadPlayerMapper players = mock(HomesteadPlayerMapper.class);
    private final HomesteadSkillMapper skills = mock(HomesteadSkillMapper.class);
    private final HomesteadItemMapper items = mock(HomesteadItemMapper.class);
    private final HomesteadToolMapper tools = mock(HomesteadToolMapper.class);
    private final HomesteadGearMapper gears = mock(HomesteadGearMapper.class);
    private final HomesteadWearMapper wear = mock(HomesteadWearMapper.class);
    private final HomesteadBuildingMapper buildings = mock(HomesteadBuildingMapper.class);
    private final HomesteadBuffMapper buffs = mock(HomesteadBuffMapper.class);
    private final HomesteadLoadoutMapper outfits = mock(HomesteadLoadoutMapper.class);
    private final HomesteadExpeditionMapper expeditions = mock(HomesteadExpeditionMapper.class);
    private final HomesteadRareStatMapper rareStats = mock(HomesteadRareStatMapper.class);
    private final HomesteadEnhanceStatMapper enhanceStats = mock(HomesteadEnhanceStatMapper.class);
    private final HomesteadCarryMapper carryRows = mock(HomesteadCarryMapper.class);
    private final HomesteadQuestStateMapper questStates = mock(HomesteadQuestStateMapper.class);
    private final HomesteadQuestMetaMapper questMetas = mock(HomesteadQuestMetaMapper.class);
    private final HomesteadQuestExchangeMapper questExchanges = mock(HomesteadQuestExchangeMapper.class);
    private final HomesteadApprenticeMapper apprentices = mock(HomesteadApprenticeMapper.class);
    private final HomesteadWeeklyMapper weekly = mock(HomesteadWeeklyMapper.class);
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final ObjectMapper mapper = new ObjectMapper();
    private final HomesteadService service = new HomesteadService(content, players, skills, items,
            tools, gears, wear, buildings, buffs, outfits, expeditions, rareStats, enhanceStats,
            carryRows, questStates, questMetas, questExchanges, apprentices, weekly, redis,
            mock(PointsService.class), new ObjectMapper());
    private final HomesteadPlayer player = new HomesteadPlayer();
    private final HomesteadBuilding academy = new HomesteadBuilding();
    private final List<HomesteadSkill> skillRows = new ArrayList<>();
    private final List<HomesteadItem> bag = new ArrayList<>();
    private final List<HomesteadTool> toolRows = new ArrayList<>();
    private final List<HomesteadGear> gearRows = new ArrayList<>();
    private final List<HomesteadApprentice> apprenticeRows = new ArrayList<>();
    private HomesteadApprenticeMeta meta;

    @BeforeEach
    void setUp() {
        player.setUserId(USER);
        player.setFamilyId(FAMILY);
        player.setLastSettleAt(LocalDateTime.now());
        player.setCoins(100_000L);
        when(players.selectByUserForUpdate(USER)).thenReturn(player);
        for (SkillDef def : content.skills()) {
            if (!content.activeSkill(def.code())) continue;
            HomesteadSkill row = new HomesteadSkill();
            row.setUserId(USER);
            row.setSkillCode(def.code());
            row.setLevel(100);
            row.setXp(0L);
            skillRows.add(row);
        }
        academy.setUserId(USER);
        academy.setBuildingCode("ACADEMY");
        academy.setLevel(0);
        when(players.settlementRows(eq(USER), any())).thenAnswer(call -> new HomesteadPlayerMapper.SettlementRows(
                new ArrayList<>(skillRows), new ArrayList<>(bag), new ArrayList<>(toolRows), List.of(),
                List.of(academy), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of()));
        when(gears.selectList(any())).thenAnswer(call -> new ArrayList<>(gearRows));
        when(items.selectList(any())).thenAnswer(call -> new ArrayList<>(bag));
        when(apprentices.selectList(any())).thenAnswer(call -> new ArrayList<>(apprenticeRows));
        when(apprentices.insert(any(HomesteadApprentice.class))).thenAnswer(call -> {
            HomesteadApprentice row = call.getArgument(0);
            if (row.getId() == null) row.setId((long) apprenticeRows.size() + 1);
            apprenticeRows.add(row);
            return 1;
        });
        when(apprentices.updateById(any(HomesteadApprentice.class))).thenReturn(1);
        doAnswer(call -> {
            Long id = call.getArgument(0);
            apprenticeRows.removeIf(row -> Objects.equals(row.getId(), id));
            return 1;
        }).when(apprentices).deleteById(any(Long.class));
        when(apprentices.selectMeta(eq(USER))).thenAnswer(call -> meta);
        when(apprentices.upsertMeta(any(HomesteadApprenticeMeta.class))).thenAnswer(call -> {
            meta = call.getArgument(0);
            return 1;
        });
        when(items.insert(any(HomesteadItem.class))).thenAnswer(call -> {
            HomesteadItem row = call.getArgument(0);
            bag.add(row);
            return 1;
        });
    }

    @Test
    void academyUnlockAndSlotLimit() {
        assertThrows(BizException.class, () -> hire("WOOD", null, 1), "学堂 0 级不能雇佣");
        var lockedView = viewOf(service.state(USER, FAMILY));
        assertEquals(false, lockedView.get("unlocked"));
        assertEquals(0, ((Number) lockedView.get("slots")).intValue());

        academy.setLevel(1);
        var out = hire("WOOD", null, 1);
        assertEquals(99_400L, player.getCoins());
        assertEquals(1, ((Map<?, ?>) out.get("apprenticeHire")).get("tier"));
        assertEquals(600L, ((Map<?, ?>) out.get("apprenticeHire")).get("coins"));
        assertThrows(BizException.class, () -> hire("WOOD", null, 1), "同一门技能只能有一名学徒");

        hire("FARM", null, 1);
        assertThrows(BizException.class, () -> hire("FORAGE", null, 1), "学堂 1 级只开两个槽位");
        var view = viewOf(service.state(USER, FAMILY));
        assertEquals(1, view.get("academyLevel"));
        assertEquals(2, ((Number) view.get("slots")).intValue());
        assertEquals(2, ((Number) view.get("slotsUsed")).intValue());

        academy.setLevel(8);
        var view8 = viewOf(service.state(USER, FAMILY));
        assertEquals(16, ((Number) view8.get("slots")).intValue());
        assertEquals(true, view8.get("pipelineOpen"));
    }

    @Test
    void categoryGatesFollowAcademyLevel() {
        academy.setLevel(1);
        hire("WOOD", null, 1);
        assertTrue(hireError("COOKING", null, 1).contains("4"), "1 级学堂只能采集");

        academy.setLevel(3);
        assertTrue(hireError("COOKING", null, 1).contains("4"), "3 级学堂仍未开放加工");

        academy.setLevel(4);
        hire("COOKING", null, 1);
        assertTrue(hireError("TRADE", "SELL:PINE_TWIG", 1).contains("7"), "4-6 级学堂未开放高阶服务");

        academy.setLevel(6);
        assertTrue(hireError("TRADE", "SELL:PINE_TWIG", 1).contains("7"));

        academy.setLevel(7);
        hire("TRADE", "SELL:PINE_TWIG", 1);
        var view = viewOf(service.state(USER, FAMILY));
        assertEquals(true, view.get("pipelineOpen"));
        @SuppressWarnings("unchecked")
        var categoryOpen = (Map<String, Object>) view.get("categoryOpen");
        assertEquals(true, categoryOpen.get(SkillDef.KIND_GATHER));
        assertEquals(true, categoryOpen.get(SkillDef.KIND_PROCESS));
        assertEquals(true, categoryOpen.get(SkillDef.KIND_SERVICE));
    }

    @Test
    void hireTierControlsFeeAndFreeRanks() {
        academy.setLevel(8);
        player.setCoins(1_000_000L);
        var t3 = hire("WOOD", null, 3);
        assertEquals(1_000_000L - 7_200L, player.getCoins());
        var wood = rowOf(t3, "WOOD");
        assertEquals(3, ((Number) wood.get("tier")).intValue());
        assertEffects(wood, 4, 20, 11_000, 5_200, 2_400, 2_000, 13_640);
        @SuppressWarnings("unchecked")
        var ranks = (Map<String, Object>) wood.get("upgrades");
        for (String key : List.of("DURATION", "COOLDOWN", "QUANTITY", "SPEED", "EFFICIENCY", "INSIGHT")) {
            assertEquals(2, ((Number) ranks.get(key)).intValue(), key + " 应送两级");
        }

        var t5 = hire("FARM", null, 5);
        assertEquals(1_000_000L - 7_200L - 42_000L, player.getCoins());
        var farm = rowOf(t5, "FARM");
        assertEquals(5, ((Number) farm.get("tier")).intValue());
        assertEffects(farm, 6, 18, 12_000, 6_400, 4_800, 4_000, 17_760);

        var view = viewOf(t5);
        assertEquals(600L, view.get("hireCoins"));
        @SuppressWarnings("unchecked")
        var tiers = (List<Map<String, Object>>) view.get("hireTiers");
        assertEquals(5, tiers.size());
        long[] expected = {600L, 2400L, 7200L, 18000L, 42000L};
        for (int i = 0; i < expected.length; i++) {
            assertEquals(expected[i], ((Number) tiers.get(i).get("coins")).longValue());
            assertEquals(i, ((Number) tiers.get(i).get("freeRanks")).intValue());
        }
    }

    @Test
    void invalidTierAndInsufficientCoinsAreRejected() {
        academy.setLevel(1);
        player.setCoins(100_000L);
        assertThrows(BizException.class, () -> hire("WOOD", null, 0));
        assertThrows(BizException.class, () -> hire("WOOD", null, 6));
        player.setCoins(100L);
        assertThrows(BizException.class, () -> hire("WOOD", null, 1));
        assertEquals(100L, player.getCoins());
        assertTrue(apprenticeRows.isEmpty());
    }

    @Test
    void upgradeTracksApplyCapAndPreserveWork() {
        academy.setLevel(1);
        hire("WOOD", "G2_WOOD_T1_MAIN", 1);
        HomesteadApprentice row = row("WOOD");
        row.setLastSettleAt(LocalDateTime.now().plusHours(1));
        row.setWorkUsedMs(12_345L);
        player.setCoins(100_000L);

        upgrade("WOOD", "DURATION");
        assertEquals(99_500L, player.getCoins());
        var second = upgrade("WOOD", "DURATION");
        assertEquals(2, ((Map<?, ?>) second.get("apprenticeUpgrade")).get("rank"));
        assertEquals(98_600L, player.getCoins(), "连续升级接续扣费");
        assertEquals(12_345L, row.getWorkUsedMs(), "升级不打断当前工作");
        var view = rowOf(service.state(USER, FAMILY), "WOOD");
        assertEffects(view, 4, 22, 10_000, 4_000, 0, 0, 10_000);

        upgrade("WOOD", "QUANTITY");
        upgrade("WOOD", "SPEED");
        upgrade("WOOD", "EFFICIENCY");
        upgrade("WOOD", "INSIGHT");
        assertEquals(100_000L - 500L - 900L - 300L - 400L - 500L - 600L, player.getCoins());
        var after = rowOf(service.state(USER, FAMILY), "WOOD");
        assertEffects(after, 4, 22, 10_500, 4_600, 1_200, 1_000, 11_760);
        assertEquals(6_522L, ((Number) after.get("cycleMs")).longValue());
        assertEquals(12_345L, row.getWorkUsedMs());

        assertThrows(BizException.class, () -> upgrade("WOOD", "UNKNOWN"));

        player.setCoins(1_000_000L);
        for (int i = 0; i < 6; i++) upgrade("WOOD", "COOLDOWN");
        assertEquals(1_000_000L - 12_700L, player.getCoins());
        assertEquals(16, ((Number) ((Map<?, ?>) rowOf(service.state(USER, FAMILY), "WOOD").get("effects"))
                .get("cooldownHours")).intValue());
        assertThrows(BizException.class, () -> upgrade("WOOD", "COOLDOWN"), "冷却最低 16 小时");
    }

    @Test
    void upgradeRejectsInsufficientCoins() {
        academy.setLevel(1);
        player.setCoins(600L);
        hire("WOOD", null, 1);
        assertEquals(0L, player.getCoins());
        assertThrows(BizException.class, () -> upgrade("WOOD", "DURATION"));
        assertEquals(0L, player.getCoins());
        assertTrue(row("WOOD").getUpgrades().contains("\"DURATION\":0"));
    }

    @Test
    void settlementGathersRespectsQuotaAndInterruption() {
        academy.setLevel(1);
        var out = hire("WOOD", "G2_WOOD_T1_MAIN", 1);
        HomesteadApprentice row = row("WOOD");
        long cycle = cycleOf(out, "WOOD");
        assertEquals(7_500L, cycle);

        row.setLastSettleAt(ago(4 * cycle + 1_000L));
        var settled = service.state(USER, FAMILY);
        long timber = pendingItem(row, "SMALL_TIMBER");
        assertTrue(timber >= 16 && timber <= 32, "4 轮每轮 4-8 份,实际 " + timber);
        long used = row.getWorkUsedMs();
        assertTrue(used >= 4 * cycle && used <= 4 * cycle + 5_000L, "只按真实经过时长折算,实际 " + used);
        var view = rowOf(settled, "WOOD");
        assertEquals(QUOTA_2H, ((Number) view.get("quotaMs")).longValue());
        assertEquals(QUOTA_2H, ((Number) view.get("pendingCapMs")).longValue());
        assertEquals(used, ((Number) view.get("pendingElapsedMs")).longValue());
        service.state(USER, FAMILY);
        assertEquals(timber, pendingItem(row, "SMALL_TIMBER"), "再次进入不重复发");

        row.setLastSettleAt(LocalDateTime.now().plusHours(1));
        long usedBefore = row.getWorkUsedMs();
        var assignOut = service.assignApprentice(USER, FAMILY, "WOOD", "G2_WOOD_T1_B", null);
        assertEquals(7_500L, cycleOf(assignOut, "WOOD"));
        assertEquals(usedBefore, row.getWorkUsedMs(), "临时改工作不重置本次已用工作时长");
        var state = pendingState(row);
        assertEquals("G2_WOOD_T1_B", state.get("action"));
        assertEquals(0, ((Number) state.get("carryMs")).intValue(), "换工作清掉半件读条");
        assertNull(state.get("stopReason"));
        assertEquals(timber, pendingItem(row, "SMALL_TIMBER"), "改工作保留已攒产出");
        assertEquals("G2_WOOD_T1_B", rowOf(assignOut, "WOOD").get("action"));
    }

    @Test
    void collectingPreservesAssignmentAndProgress() {
        academy.setLevel(1);
        hire("WOOD", "G2_WOOD_T1_B", 1);
        HomesteadApprentice row = row("WOOD");
        row.setLastSettleAt(LocalDateTime.now().plusHours(1));
        row.setWorkUsedMs(5_000L);
        seedState(row, "G2_WOOD_T1_B", Map.of("PINE_TWIG", 5L, "MULBERRY_BRANCH", 7L));

        var out = service.collectApprentice(USER, FAMILY, "WOOD", null);
        var captured = ArgumentCaptor.forClass(HomesteadItem.class);
        verify(items, times(2)).insert(captured.capture());
        assertTrue(captured.getAllValues().stream().anyMatch(x -> "PINE_TWIG".equals(x.getItemCode()) && x.getQty() == 5L));
        assertTrue(captured.getAllValues().stream().anyMatch(x -> "MULBERRY_BRANCH".equals(x.getItemCode()) && x.getQty() == 7L));
        assertTrue(pendingItems(row).isEmpty());
        assertEquals("G2_WOOD_T1_B", pendingState(row).get("action"));
        assertEquals(5_000L, row.getWorkUsedMs());
        assertEquals(2, ((List<?>) ((Map<?, ?>) out.get("apprenticeCollect")).get("items")).size());
        assertThrows(BizException.class, () -> service.collectApprentice(USER, FAMILY, "WOOD", null));
    }

    @Test
    void collectAllCombinesIdenticalItemsAndSkipsEmptyWorkers() {
        HomesteadApprentice wood = addApprentice("WOOD", "G2_WOOD_T1_B", 1);
        seedState(wood, "G2_WOOD_T1_B", Map.of("PINE_TWIG", 5L));
        HomesteadApprentice farm = addApprentice("FARM", "G2_FARM_T1_MAIN", 1);
        seedState(farm, "G2_FARM_T1_MAIN", Map.of("PINE_TWIG", 2L, "BEAN", 9L));
        HomesteadApprentice sewing = addApprentice("SEWING", "G2_SEWING_T1_MAIN", 1);
        seedState(sewing, "G2_SEWING_T1_MAIN", Map.of());

        var out = service.collectAllApprentices(USER, FAMILY, null);
        var captured = ArgumentCaptor.forClass(HomesteadItem.class);
        verify(items, times(2)).insert(captured.capture());
        assertTrue(captured.getAllValues().stream().anyMatch(x -> "PINE_TWIG".equals(x.getItemCode()) && x.getQty() == 7L));
        assertTrue(captured.getAllValues().stream().anyMatch(x -> "BEAN".equals(x.getItemCode()) && x.getQty() == 9L));
        assertEquals(2, ((List<?>) ((Map<?, ?>) out.get("apprenticeCollect")).get("items")).size());
        assertEquals("G2_WOOD_T1_B", pendingState(wood).get("action"));
        assertTrue(pendingItems(farm).isEmpty());
        verify(apprentices, never()).updateById(sewing);
        assertThrows(BizException.class, () -> service.collectAllApprentices(USER, FAMILY, null));
    }

    @Test
    void dismissingTransfersPendingBeforeDeleting() {
        HomesteadApprentice row = addApprentice("WOOD", "G2_WOOD_T1_MAIN", 1);
        seedState(row, "G2_WOOD_T1_MAIN", Map.of("PINE_TWIG", 3L));
        var out = service.dismissApprentice(USER, FAMILY, "WOOD", null);
        assertEquals(List.of(Map.of("item", "PINE_TWIG", "qty", 3L)),
                ((Map<?, ?>) out.get("apprenticeDismiss")).get("items"));
        verify(items).insert(argThat((HomesteadItem item) -> item.getQty() == 3L && "PINE_TWIG".equals(item.getItemCode())));
        verify(apprentices).deleteById(row.getId());
        assertThrows(BizException.class, () -> service.collectApprentice(USER, FAMILY, "WOOD", null));
    }

    @Test
    void dailyQuotaExhaustionStartsCooldownAndNextDayRecovers() {
        academy.setLevel(1);
        var out = hire("WOOD", "G2_WOOD_T1_MAIN", 1);
        assertEquals(7_500L, cycleOf(out, "WOOD"));
        HomesteadApprentice row = row("WOOD");
        String today = LocalDate.now().toString();

        row.setWorkDay(today);
        row.setWorkUsedMs(QUOTA_2H - 1_000L);
        row.setCooldownUntil(null);
        row.setLastSettleAt(ago(5_000L));
        var out2 = service.state(USER, FAMILY);
        assertEquals(QUOTA_2H, row.getWorkUsedMs(), "中断不返还工时,用尽即进入冷却");
        assertNotNull(row.getCooldownUntil(), "当日额度用尽后开启冷却");
        var view = rowOf(out2, "WOOD");
        assertEquals("COOLDOWN", view.get("stopReason"));
        assertEquals(0L, ((Number) view.get("remainingMs")).longValue());
        long left = ((Number) view.get("cooldownLeftMs")).longValue();
        assertTrue(left > 21L * 3600_000L && left <= 22L * 3600_000L, "冷却约 22 小时,实际 " + left);
        assertTrue(pendingItems(row).isEmpty(), "未凑满一轮不产出");

        row.setCooldownUntil(null);
        row.setWorkDay(LocalDate.now().minusDays(1).toString());
        row.setWorkUsedMs(QUOTA_2H);
        row.setLastSettleAt(ago(2_000L));
        var out3 = service.state(USER, FAMILY);
        assertEquals(today, row.getWorkDay(), "跨天后恢复新一天额度");
        assertTrue(row.getWorkUsedMs() > 0 && row.getWorkUsedMs() < cycleOf(out3, "WOOD"),
                "新一天从零开始累计,实际 " + row.getWorkUsedMs());
        var nextDay = rowOf(out3, "WOOD");
        assertNull(nextDay.get("stopReason"));
        assertTrue(((Number) nextDay.get("remainingMs")).longValue() > QUOTA_2H - cycleOf(out3, "WOOD"));
    }

    @Test
    void cooldownBlocksWorkEvenAfterDayReset() {
        HomesteadApprentice row = addApprentice("WOOD", "G2_WOOD_T1_MAIN", 1);
        row.setWorkDay(LocalDate.now().minusDays(1).toString());
        row.setWorkUsedMs(QUOTA_2H);
        row.setCooldownUntil(LocalDateTime.now().plusHours(10));
        row.setLastSettleAt(ago(3600_000L));
        var out = service.state(USER, FAMILY);
        var view = rowOf(out, "WOOD");
        assertEquals("COOLDOWN", view.get("stopReason"));
        assertEquals(0L, row.getWorkUsedMs());
        assertTrue(pendingItems(row).isEmpty());
        assertTrue(((Number) view.get("cooldownLeftMs")).longValue() > 9L * 3600_000L);
    }

    @Test
    void processingConsumesInputsAndStopsWhenMaterialsRunOut() {
        academy.setLevel(4);
        HomesteadItem bean = addBag("BEAN", 4L);
        var out = hire("COOKING", null, 1);
        HomesteadApprentice row = row("COOKING");
        var view = rowOf(out, "COOKING");
        assertEquals("P2_FOOD_T1_PREP", view.get("action"));
        assertEquals(5_000L, ((Number) view.get("cycleMs")).longValue());

        row.setLastSettleAt(ago(30_000L));
        var out2 = service.state(USER, FAMILY);
        assertEquals(8L, pendingItem(row, "P2_FOOD_T1_BASE"), "4 豆子只能做 2 轮,每轮 4 份豆粉");
        assertEquals(0L, bean.getQty());
        assertEquals(10_000L, row.getWorkUsedMs());
        var after = rowOf(out2, "COOKING");
        assertEquals("MATERIALS", after.get("stopReason"));
        @SuppressWarnings("unchecked")
        var pending = (List<Map<String, Object>>) after.get("pending");
        assertTrue(pending.stream().anyMatch(x -> "P2_FOOD_T1_BASE".equals(x.get("item"))
                && ((Number) x.get("qty")).longValue() == 8L));
    }

    @Test
    void processingIsLockedBelowAcademyFour() {
        academy.setLevel(1);
        HomesteadApprentice row = addApprentice("COOKING", "P2_FOOD_T1_PREP", 1);
        row.setLastSettleAt(ago(30_000L));
        var out = service.state(USER, FAMILY);
        assertEquals("LOCKED", rowOf(out, "COOKING").get("stopReason"));
        assertEquals(0L, row.getWorkUsedMs());
        assertTrue(pendingItems(row).isEmpty());
        assertThrows(BizException.class, () -> service.assignApprentice(USER, FAMILY, "COOKING", "P2_FOOD_T1_PREP", null));
    }

    @Test
    void tradeSellAndConvertAreTimedQueuedServices() {
        academy.setLevel(7);
        HomesteadItem twig = addBag("PINE_TWIG", 50L);
        var out = hire("TRADE", "SELL:PINE_TWIG", 1);
        HomesteadApprentice row = row("TRADE");
        assertEquals("SELL", rowOf(out, "TRADE").get("workKind"));
        long sellCycle = cycleOf(out, "TRADE");
        assertTrue(sellCycle > 0);

        row.setLastSettleAt(ago(2 * sellCycle + 1_000L));
        service.state(USER, FAMILY);
        assertEquals(48L, twig.getQty(), "两轮卖掉 2 件松枝");
        assertTrue(player.getCoins() > 99_400L, "卖东西得铜板");
        long usedAfterSell = row.getWorkUsedMs();
        assertTrue(usedAfterSell >= 2 * sellCycle);
        assertTrue(pendingItems(row).isEmpty());

        row.setLastSettleAt(LocalDateTime.now().plusHours(1));
        long coinsBeforeConvert = player.getCoins();
        var assignOut = service.assignApprentice(USER, FAMILY, "TRADE", "CONVERT:PINE_TWIG:IRON_ORE", null);
        assertEquals(usedAfterSell, row.getWorkUsedMs(), "换工作不重置已用时长");
        assertEquals("CONVERT", rowOf(assignOut, "TRADE").get("workKind"));
        long convertCycle = cycleOf(assignOut, "TRADE");
        var quote = HomesteadTrade.directedOffer("IRON_ORE",
                content.item("PINE_TWIG").sellPrice(), content.item("IRON_ORE").sellPrice(), 1);

        row.setLastSettleAt(ago(2 * convertCycle + 1_000L));
        service.state(USER, FAMILY);
        assertEquals(48L - 2 * quote.sourceQty(), twig.getQty());
        assertEquals(2 * quote.targetQty(), pendingItem(row, "IRON_ORE"));
        assertEquals(coinsBeforeConvert - 2 * quote.coins(), player.getCoins());
        assertTrue(row.getWorkUsedMs() >= usedAfterSell + 2 * convertCycle);
    }

    @Test
    void gemcuttingIsTimedAndConsumesCraftCost() {
        academy.setLevel(7);
        HomesteadItem essence = addBag("ESSENCE_ALCHEMY", 100L);
        HomesteadItem plank = addBag("WOOD_PLANK", 100L);
        var out = hire("GEMCUTTING", "GEM:GEM_XP_T1", 1);
        HomesteadApprentice row = row("GEMCUTTING");
        var view = rowOf(out, "GEMCUTTING");
        assertEquals("GEM", view.get("workKind"));
        long cycle = cycleOf(out, "GEMCUTTING");
        assertEquals(99_400L, player.getCoins());
        long xpBefore = skill("GEMCUTTING").getXp();

        row.setLastSettleAt(ago(2 * cycle + 1_000L));
        service.state(USER, FAMILY);
        assertEquals(2L, pendingItem(row, "GEM_XP_T1"));
        assertEquals(97_800L, player.getCoins(), "两轮各扣 800 铜板");
        assertEquals(96L, essence.getQty());
        assertEquals(92L, plank.getQty());
        assertTrue(skill("GEMCUTTING").getXp() > xpBefore, "琢石服务给琢石经验");
        assertTrue(row.getWorkUsedMs() >= 2 * cycle);
        assertNull(pendingState(row).get("stopReason"));
    }

    @Test
    void gemcuttingStopsWhenMaterialsRunOut() {
        academy.setLevel(7);
        HomesteadItem essence = addBag("ESSENCE_ALCHEMY", 2L);
        HomesteadItem plank = addBag("WOOD_PLANK", 4L);
        var out = hire("GEMCUTTING", "GEM:GEM_XP_T1", 1);
        HomesteadApprentice row = row("GEMCUTTING");
        long cycle = cycleOf(out, "GEMCUTTING");
        row.setLastSettleAt(ago(3 * cycle + 500L));
        var stateOut = service.state(USER, FAMILY);
        assertEquals(1L, pendingItem(row, "GEM_XP_T1"));
        assertEquals(0L, essence.getQty());
        assertEquals(0L, plank.getQty());
        assertEquals(98_600L, player.getCoins());
        assertEquals(cycle, row.getWorkUsedMs());
        assertEquals("MATERIALS", rowOf(stateOut, "GEMCUTTING").get("stopReason"));
    }

    @Test
    void enhanceRunsUntilTargetAndStops() {
        academy.setLevel(7);
        HomesteadItem log = addBag("M2_WOOD_T3_A", 1000L);
        HomesteadTool tool = addTool("T_WOOD", 1, 0);
        academy.setLevel(7);
        var out = hire("ENHANCE", "ENHANCE:TOOL:T_WOOD", 1);
        HomesteadApprentice row = row("ENHANCE");
        assertEquals(99_400L, player.getCoins());

        row.setLastSettleAt(LocalDateTime.now().plusHours(1));
        var assignOut = service.assignApprentice(USER, FAMILY, "ENHANCE", "ENHANCE:TOOL:T_WOOD",
                1, false, 0, null, null);
        var view = rowOf(assignOut, "ENHANCE");
        assertEquals("ENHANCE", view.get("workKind"));
        @SuppressWarnings("unchecked")
        var workSpec = (Map<String, Object>) view.get("workSpec");
        assertEquals(1, ((Number) workSpec.get("targetLevel")).intValue());
        long cycle = cycleOf(assignOut, "ENHANCE");

        row.setLastSettleAt(ago(2 * cycle + 1_000L));
        var out2 = service.state(USER, FAMILY);
        assertEquals(1, tool.getEnhance());
        assertEquals(912L, log.getQty(), "只做一次强化,消耗 88 松木");
        assertEquals(99_400L - 810L, player.getCoins());
        assertEquals(cycle, row.getWorkUsedMs());
        assertEquals("TARGET", rowOf(out2, "ENHANCE").get("stopReason"));
        verify(tools, atLeastOnce()).updateById(tool);
    }

    @Test
    void enhanceGearAlsoStopsAtTarget() {
        academy.setLevel(7);
        HomesteadItem log = addBag("M2_WOOD_T3_A", 1000L);
        HomesteadGear gear = addGear(55L, "STRAW_HAT");
        player.setCoins(1_000_000L);
        var out = hire("ENHANCE", "ENHANCE:GEAR:55", 1);
        HomesteadApprentice row = row("ENHANCE");

        row.setLastSettleAt(LocalDateTime.now().plusHours(1));
        var assignOut = service.assignApprentice(USER, FAMILY, "ENHANCE", "ENHANCE:GEAR:55",
                1, false, 0, null, null);
        long cycle = cycleOf(assignOut, "ENHANCE");
        row.setLastSettleAt(ago(2 * cycle + 1_000L));
        var out2 = service.state(USER, FAMILY);
        assertEquals(1, gear.getEnhance());
        assertEquals(912L, log.getQty());
        assertEquals(1_000_000L - 600L - 810L, player.getCoins(), "聘金 600 加一手强化费用 810 铜板");
        assertEquals(cycle, row.getWorkUsedMs());
        assertEquals("TARGET", rowOf(out2, "ENHANCE").get("stopReason"));
        verify(gears, atLeastOnce()).updateById(gear);
    }

    @Test
    void enhancePrecheckStopsBeforeSpending() {
        academy.setLevel(7);
        HomesteadTool tool = addTool("T_WOOD", 1, 0);
        var out = hire("ENHANCE", "ENHANCE:TOOL:T_WOOD", 1);
        HomesteadApprentice row = row("ENHANCE");
        long cycle = cycleOf(out, "ENHANCE");

        row.setLastSettleAt(ago(cycle + 1_000L));
        var missing = service.state(USER, FAMILY);
        assertEquals("MATERIALS", rowOf(missing, "ENHANCE").get("stopReason"));
        assertEquals(0, tool.getEnhance());
        assertEquals(0L, row.getWorkUsedMs());
        assertEquals(99_400L, player.getCoins());
        verify(tools, never()).updateById(any(HomesteadTool.class));

        addBag("M2_WOOD_T3_A", 1000L);
        player.setCoins(0L);
        row.setLastSettleAt(ago(cycle + 1_000L));
        var noCoins = service.state(USER, FAMILY);
        assertEquals("COINS", rowOf(noCoins, "ENHANCE").get("stopReason"));
        assertEquals(0, tool.getEnhance());
        assertEquals(1000L, bagItem("M2_WOOD_T3_A").getQty());

        player.setCoins(100_000L);
        row.setLastSettleAt(LocalDateTime.now().plusHours(1));
        var charmOut = service.assignApprentice(USER, FAMILY, "ENHANCE", "ENHANCE:TOOL:T_WOOD",
                2, true, 0, null, null);
        long charmCycle = cycleOf(charmOut, "ENHANCE");
        row.setLastSettleAt(ago(charmCycle + 1_000L));
        var noCharm = service.state(USER, FAMILY);
        assertEquals("CHARM", rowOf(noCharm, "ENHANCE").get("stopReason"));
        assertEquals(0, tool.getEnhance());
        assertEquals(1000L, bagItem("M2_WOOD_T3_A").getQty());

        tool.setEnhance(1);
        row.setLastSettleAt(LocalDateTime.now().plusHours(1));
        var protectOut = service.assignApprentice(USER, FAMILY, "ENHANCE", "ENHANCE:TOOL:T_WOOD",
                20, false, 0, "[{\"item\":\"PINE_TWIG\",\"qty\":1}]", null);
        long protectCycle = cycleOf(protectOut, "ENHANCE");
        row.setLastSettleAt(ago(protectCycle + 1_000L));
        var noProtect = service.state(USER, FAMILY);
        assertEquals("PROTECTION", rowOf(noProtect, "ENHANCE").get("stopReason"));
        assertEquals(1, tool.getEnhance());
        assertEquals(0L, row.getWorkUsedMs());
        assertEquals(1000L, bagItem("M2_WOOD_T3_A").getQty());
    }

    @Test
    void pipelinesSaveExpandAssignRotateAndDelete() {
        academy.setLevel(7);
        player.setCoins(1_000_000L);
        var first = service.savePipeline(USER, FAMILY, null, "林木线",
                List.of(Map.of("skill", "WOOD", "action", "G2_WOOD_T1_MAIN"),
                        Map.of("skill", "FARM", "action", "G2_FARM_T1_MAIN"),
                        Map.of("skill", "WOOD", "action", "G2_WOOD_T1_B")), null);
        @SuppressWarnings("unchecked")
        var saved1 = (Map<String, Object>) first.get("apprenticePipeline");
        assertEquals(1L, ((Number) saved1.get("id")).longValue());
        assertEquals("林木线", saved1.get("name"));
        assertThrows(BizException.class, () -> service.savePipeline(USER, FAMILY, null, "第二条",
                List.of(Map.of("skill", "WOOD", "action", "G2_WOOD_T1_MAIN")), null),
                "初始只能存 1 条");
        assertThrows(BizException.class, () -> service.savePipeline(USER, FAMILY, null, "坏线",
                List.of(Map.of("skill", "UNKNOWN", "action", "X")), null));
        assertThrows(BizException.class, () -> service.savePipeline(USER, FAMILY, null, "坏线",
                List.of(Map.of("skill", "WOOD", "action", "G2_FARM_T1_MAIN")), null));
        assertThrows(BizException.class, () -> service.savePipeline(USER, FAMILY, null, "空线", List.of(), null));

        var expanded = service.expandPipeline(USER, FAMILY, null);
        assertEquals(1_000_000L - 2_000L, player.getCoins());
        assertEquals(1, ((Map<?, ?>) expanded.get("apprenticePipelineExpand")).get("level"));
        var second = service.savePipeline(USER, FAMILY, null, "只木线",
                List.of(Map.of("skill", "WOOD", "action", "G2_WOOD_T1_MAIN")), null);
        assertEquals(2L, ((Number) ((Map<?, ?>) second.get("apprenticePipeline")).get("id")).longValue());
        for (long cost : new long[]{6000L, 18000L, 48000L, 120000L}) {
            var step = service.expandPipeline(USER, FAMILY, null);
            assertEquals(cost, ((Number) ((Map<?, ?>) step.get("apprenticePipelineExpand")).get("coins")).longValue());
        }
        assertEquals(1_000_000L - 194_000L, player.getCoins());
        assertThrows(BizException.class, () -> service.expandPipeline(USER, FAMILY, null), "最多 5 级 6 条");
        var view = viewOf(service.state(USER, FAMILY));
        assertEquals(5, ((Number) view.get("pipelineLevel")).intValue());
        assertEquals(6, ((Number) view.get("pipelineSlots")).intValue());
        assertEquals(0L, ((Number) view.get("pipelineExpandCost")).longValue());

        var woodOut = hire("WOOD", null, 1);
        assertNotNull(woodOut.get("apprenticeHire"));
        HomesteadApprentice wood = row("WOOD");
        hire("FARM", null, 1);
        assertThrows(BizException.class, () -> service.assignApprenticePipeline(USER, FAMILY, "FARM", 2L, null),
                "流水线里没有这门手艺的步骤");
        assertThrows(BizException.class, () -> service.assignApprenticePipeline(USER, FAMILY, "WOOD", 99L, null));

        wood.setLastSettleAt(LocalDateTime.now().plusHours(1));
        var bound = service.assignApprenticePipeline(USER, FAMILY, "WOOD", 1L, null);
        var boundRow = rowOf(bound, "WOOD");
        assertEquals(1L, ((Number) boundRow.get("pipelineId")).longValue());
        assertEquals("G2_WOOD_T1_MAIN", boundRow.get("action"));
        long cycle = cycleOf(bound, "WOOD");

        wood.setLastSettleAt(ago(4 * cycle + 1_000L));
        service.state(USER, FAMILY);
        long timber = pendingItem(wood, "SMALL_TIMBER");
        long branch = pendingItem(wood, "MULBERRY_BRANCH");
        assertTrue(timber >= 8 && timber <= 16, "两轮主木,实际 " + timber);
        assertTrue(branch >= 16 && branch <= 32, "两轮桑枝,实际 " + branch);
        assertEquals(0, ((Number) pendingState(wood).get("pipelineStep")).intValue(), "4 轮后回到第 0 步");
        assertEquals(1L, ((Number) rowOf(service.state(USER, FAMILY), "WOOD").get("pipelineId")).longValue());

        wood.setLastSettleAt(LocalDateTime.now().plusHours(1));
        long usedBeforeDelete = wood.getWorkUsedMs();
        long pendingBeforeDelete = pendingItem(wood, "SMALL_TIMBER");
        service.deletePipeline(USER, FAMILY, 1L, null);
        assertNull(wood.getPipelineId());
        assertEquals(usedBeforeDelete, wood.getWorkUsedMs());
        assertEquals(pendingBeforeDelete, pendingItem(wood, "SMALL_TIMBER"));
        assertEquals(0, ((Number) pendingState(wood).get("pipelineStep")).intValue());
        assertTrue(((List<?>) viewOf(service.state(USER, FAMILY)).get("pipelines")).size() == 1);
        assertThrows(BizException.class, () -> service.deletePipeline(USER, FAMILY, 99L, null));
        assertEquals(false, woodOut.isEmpty());
    }

    @Test
    void pipelineRequiresAcademySeven() {
        academy.setLevel(6);
        hire("WOOD", null, 1);
        assertThrows(BizException.class, () -> service.savePipeline(USER, FAMILY, null, "线",
                List.of(Map.of("skill", "WOOD", "action", "G2_WOOD_T1_MAIN")), null));
        assertThrows(BizException.class, () -> service.expandPipeline(USER, FAMILY, null));
        assertThrows(BizException.class, () -> service.assignApprenticePipeline(USER, FAMILY, "WOOD", 1L, null));
    }

    @Test
    void snapshotExposesOptionsAndV2Fields() {
        academy.setLevel(7);
        addBag("PINE_TWIG", 10L);
        addTool("T_WOOD", 1, 0);
        addGear(55L, "STRAW_HAT");
        var out = service.state(USER, FAMILY);
        var view = viewOf(out);
        assertEquals(true, view.get("unlocked"));
        assertEquals(7, ((Number) view.get("academyLevel")).intValue());
        assertEquals(14, ((Number) view.get("slots")).intValue());
        assertEquals(0, ((Number) view.get("slotsUsed")).intValue());
        assertEquals(true, view.get("pipelineOpen"));
        assertEquals(1, ((Number) view.get("pipelineSlots")).intValue());
        assertEquals(2000L, ((Number) view.get("pipelineExpandCost")).longValue());
        assertEquals(600L, ((Number) view.get("hireCoins")).longValue());
        assertEquals(4000, ((Number) view.get("keepBp")).intValue());
        assertEquals(8, ((Number) view.get("capHours")).intValue());
        assertEquals(5, ((List<?>) view.get("hireTiers")).size());
        assertEquals(6, ((List<?>) view.get("upgradeTracks")).size());
        @SuppressWarnings("unchecked")
        var rows = (List<Map<String, Object>>) view.get("rows");
        assertEquals(16, rows.size());

        var wood = rowOf(out, "WOOD");
        assertEquals(true, wood.get("eligible"));
        assertEquals(false, wood.get("hired"));
        assertEquals("G2_WOOD_T1_MAIN", wood.get("action"));
        assertEquals(7_500L, ((Number) wood.get("cycleMs")).longValue());
        @SuppressWarnings("unchecked")
        var woodOptions = (List<Map<String, Object>>) wood.get("options");
        assertTrue(woodOptions.stream().anyMatch(o -> "G2_WOOD_T1_MAIN".equals(o.get("action"))
                && "ACTION".equals(o.get("kind")) && Boolean.TRUE.equals(o.get("unlock"))));
        assertTrue(woodOptions.stream().anyMatch(o -> "G2_WOOD_T1_ALL".equals(o.get("action"))
                && Boolean.TRUE.equals(o.get("randomPool"))));

        var trade = rowOf(out, "TRADE");
        assertNull(trade.get("action"));
        @SuppressWarnings("unchecked")
        var tradeOptions = (List<Map<String, Object>>) trade.get("options");
        var sell = tradeOptions.stream().filter(o -> "SELL:PINE_TWIG".equals(o.get("action"))).findFirst().orElseThrow();
        assertEquals("SELL", sell.get("kind"));
        assertEquals(10L, ((Number) sell.get("available")).longValue());
        assertEquals(3L, ((Number) sell.get("price")).longValue());
        var convert = tradeOptions.stream().filter(o -> "CONVERT:PINE_TWIG:IRON_ORE".equals(o.get("action")))
                .findFirst().orElseThrow();
        assertEquals("CONVERT", convert.get("kind"));
        assertEquals("PINE_TWIG", convert.get("source"));
        assertEquals("IRON_ORE", convert.get("target"));
        assertEquals(Boolean.TRUE, convert.get("unlock"));

        var enhance = rowOf(out, "ENHANCE");
        @SuppressWarnings("unchecked")
        var enhanceOptions = (List<Map<String, Object>>) enhance.get("options");
        assertTrue(enhanceOptions.stream().anyMatch(o -> "ENHANCE:TOOL:T_WOOD".equals(o.get("action"))
                && "ENHANCE".equals(o.get("kind")) && "TOOL".equals(o.get("ownerType"))));
        assertTrue(enhanceOptions.stream().anyMatch(o -> "ENHANCE:GEAR:55".equals(o.get("action"))
                && "GEAR".equals(o.get("ownerType"))));

        var gem = rowOf(out, "GEMCUTTING");
        @SuppressWarnings("unchecked")
        var gemOptions = (List<Map<String, Object>>) gem.get("options");
        assertTrue(gemOptions.stream().anyMatch(o -> "GEM:GEM_XP_T1".equals(o.get("action"))
                && "GEM".equals(o.get("kind")) && Boolean.TRUE.equals(o.get("unlock"))));
    }

    private Map<String, Object> hire(String skill, String action, int tier) {
        return service.hireApprentice(USER, FAMILY, skill, action, tier, null);
    }

    private String hireError(String skill, String action, int tier) {
        BizException error = assertThrows(BizException.class, () -> hire(skill, action, tier));
        return error.getMessage() == null ? "" : error.getMessage();
    }

    private Map<String, Object> upgrade(String skill, String track) {
        return service.upgradeApprentice(USER, FAMILY, skill, track, null);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> viewOf(Map<String, Object> out) {
        return (Map<String, Object>) out.get("apprentice");
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> rowOf(Map<String, Object> out, String skill) {
        List<Map<String, Object>> rows = (List<Map<String, Object>>) viewOf(out).get("rows");
        for (Map<String, Object> row : rows) {
            if (skill.equals(row.get("skill"))) return row;
        }
        throw new AssertionError("缺少技能行:" + skill);
    }

    private long cycleOf(Map<String, Object> out, String skill) {
        Object value = rowOf(out, skill).get("cycleMs");
        assertNotNull(value, skill + " 应返回 cycleMs");
        return ((Number) value).longValue();
    }

    private void assertEffects(Map<String, Object> row, int durationHours, int cooldownHours,
                               int quantityBp, int speedBp, int efficiencyBp, int insightBp, int yieldBp) {
        @SuppressWarnings("unchecked")
        var fx = (Map<String, Object>) row.get("effects");
        assertEquals(durationHours, ((Number) fx.get("durationHours")).intValue());
        assertEquals(cooldownHours, ((Number) fx.get("cooldownHours")).intValue());
        assertEquals(quantityBp, ((Number) fx.get("quantityBp")).intValue());
        assertEquals(speedBp, ((Number) fx.get("speedBp")).intValue());
        assertEquals(efficiencyBp, ((Number) fx.get("efficiencyBp")).intValue());
        assertEquals(insightBp, ((Number) fx.get("insightBp")).intValue());
        assertEquals(yieldBp, ((Number) fx.get("yieldBp")).intValue());
    }

    private HomesteadSkill skill(String code) {
        return skillRows.stream().filter(row -> code.equals(row.getSkillCode())).findFirst().orElseThrow();
    }

    private HomesteadApprentice row(String code) {
        return apprenticeRows.stream().filter(row -> code.equals(row.getSkillCode())).findFirst().orElseThrow();
    }

    private HomesteadApprentice addApprentice(String code, String action, int tier) {
        HomesteadApprentice row = new HomesteadApprentice();
        row.setId((long) apprenticeRows.size() + 1);
        row.setUserId(USER);
        row.setSkillCode(code);
        row.setLevel(100);
        row.setTier(tier);
        row.setHiredAt(LocalDateTime.now().minusDays(1));
        row.setLastSettleAt(LocalDateTime.now().plusHours(1));
        row.setWorkDay(LocalDate.now().toString());
        row.setWorkUsedMs(0L);
        row.setUpgrades("{}");
        seedState(row, action, Map.of());
        apprenticeRows.add(row);
        return row;
    }

    private HomesteadItem addBag(String code, long qty) {
        HomesteadItem row = new HomesteadItem();
        row.setUserId(USER);
        row.setItemCode(code);
        row.setQty(qty);
        bag.add(row);
        return row;
    }

    private HomesteadItem bagItem(String code) {
        return bag.stream().filter(row -> code.equals(row.getItemCode())).findFirst().orElseThrow();
    }

    private HomesteadTool addTool(String code, int tier, int enhance) {
        HomesteadTool tool = new HomesteadTool();
        tool.setUserId(USER);
        tool.setToolCode(code);
        tool.setTier(tier);
        tool.setEnhance(enhance);
        tool.setWear(0);
        tool.setWornLevel(0);
        tool.setCrowned(0);
        toolRows.add(tool);
        return tool;
    }

    private HomesteadGear addGear(long id, String code) {
        HomesteadGear gear = new HomesteadGear();
        gear.setId(id);
        gear.setUserId(USER);
        gear.setGearCode(code);
        gear.setQuality("COMMON");
        gear.setAffixes("");
        gear.setEnhance(0);
        gear.setLegacyEnhance(0);
        gear.setWear(0);
        gear.setWornLevel(0);
        gear.setGems("");
        gearRows.add(gear);
        return gear;
    }

    private static LocalDateTime ago(long millis) {
        return LocalDateTime.now().minus(Duration.ofMillis(millis));
    }

    private void seedState(HomesteadApprentice row, String action, Map<String, Long> items) {
        Map<String, Object> state = new LinkedHashMap<>();
        state.put("action", action);
        state.put("items", new LinkedHashMap<>(items));
        state.put("config", new LinkedHashMap<>());
        state.put("carryMs", 0L);
        state.put("tradeSeq", 0L);
        state.put("seq", 0L);
        state.put("pipelineStep", 0);
        state.put("stopReason", null);
        try {
            row.setPending(mapper.writeValueAsString(state));
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private Map<String, Object> pendingState(HomesteadApprentice row) {
        try {
            return mapper.readValue(row.getPending(), new TypeReference<Map<String, Object>>() {});
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private Map<?, ?> pendingItems(HomesteadApprentice row) {
        Object raw = pendingState(row).get("items");
        return raw instanceof Map<?, ?> map ? map : Map.of();
    }

    private long pendingItem(HomesteadApprentice row, String item) {
        Object raw = pendingItems(row).get(item);
        return raw == null ? 0L : ((Number) raw).longValue();
    }
}
