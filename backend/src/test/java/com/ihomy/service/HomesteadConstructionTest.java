package com.ihomy.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import com.ihomy.entity.HomesteadBuilding;
import com.ihomy.entity.HomesteadGear;
import com.ihomy.entity.HomesteadWear;
import com.ihomy.entity.HomesteadItem;
import com.ihomy.entity.HomesteadPlayer;
import com.ihomy.entity.HomesteadRareStat;
import com.ihomy.entity.HomesteadSkill;
import com.ihomy.homestead.HomesteadConst;
import com.ihomy.homestead.content.HomesteadContent;
import com.ihomy.homestead.content.ActionDef;
import com.ihomy.homestead.content.QuestDef;
import com.ihomy.homestead.content.AttackType;
import com.ihomy.homestead.content.EquipmentDef;
import com.ihomy.homestead.core.HomesteadDuel;
import com.ihomy.homestead.core.HomesteadEngine;
import com.ihomy.homestead.core.HomesteadFinds;
import com.ihomy.mapper.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.data.redis.core.StringRedisTemplate;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Drive the same locked-player service entry points as the controller, retaining the player's rows between calls. */
class HomesteadConstructionTest {
    private static final long USER = 42L;
    private static final long DAY = Duration.ofDays(1).toMillis();
    private final HomesteadContent content = new HomesteadContent();
    private final HomesteadPlayerMapper players = mock(HomesteadPlayerMapper.class);
    private final HomesteadBuildingMapper sites = mock(HomesteadBuildingMapper.class);
    private final HomesteadItemMapper items = mock(HomesteadItemMapper.class);
    private final HomesteadSkillMapper skills = mock(HomesteadSkillMapper.class);
    private final HomesteadToolMapper tools = mock(HomesteadToolMapper.class);
    private final HomesteadGearMapper gears = mock(HomesteadGearMapper.class);
    private final HomesteadWearMapper wear = mock(HomesteadWearMapper.class);
    private final HomesteadLoadoutMapper outfits = mock(HomesteadLoadoutMapper.class);
    private final HomesteadRareStatMapper rareStats = mock(HomesteadRareStatMapper.class);
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final HomesteadService service = new HomesteadService(content, players, skills, items,
            tools, gears, wear, sites,
            mock(HomesteadBuffMapper.class), outfits, mock(HomesteadExpeditionMapper.class),
            rareStats, mock(HomesteadEnhanceStatMapper.class), mock(HomesteadCarryMapper.class),
            mock(HomesteadQuestStateMapper.class), mock(HomesteadQuestMetaMapper.class), mock(HomesteadQuestExchangeMapper.class),
            mock(HomesteadApprenticeMapper.class), mock(HomesteadWeeklyMapper.class), redis, mock(PointsService.class), new ObjectMapper());
    private final HomesteadPlayer player = new HomesteadPlayer();
    private final HomesteadBuilding site = new HomesteadBuilding();

    @BeforeEach
    void loadPlayer() {
        player.setUserId(USER);
        player.setLastSettleAt(LocalDateTime.now());
        player.setCoins(2000000L);
        site.setUserId(USER);
        site.setBuildingCode("LUMBER_YARD");
        site.setLevel(9);
        when(players.selectByUserForUpdate(USER)).thenReturn(player);
        when(players.settlementRows(eq(USER), any())).thenAnswer(call -> new HomesteadPlayerMapper.SettlementRows(
                skills.selectList(null), items.selectList(null), tools.selectList(null), wear.selectList(null),
                sites.selectList(null), List.of(), outfits.selectList(null), List.of(), List.of(),
                List.of(), List.of(), rareStats.selectList(null)));
        when(sites.selectList(any())).thenReturn(List.of(site));
    }

    @Test
    void stockedPlayerPaysOnceAndOnlyReceivesTheNewLevelAtCompletion() {
        // 满级木场改按素材价值计价(4,054,824),这个用例需备足铜板
        player.setCoins(6000000L);
        var materials = content.building("LUMBER_YARD").nextStep(9).materials().stream().map(content.crafting()::replacementIngredient).map(material -> {
            var row = new HomesteadItem();
            row.setItemCode(material.item());
            row.setQty(material.qty() + 1);
            return row;
        }).toList();
        when(items.selectList(any())).thenReturn(materials);
        site.setWorkers(4);
        service.upgradeBuilding(USER, 1L, "LUMBER_YARD", 9, false, null);
        long started = player.getLastSettleAt().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        assertEquals(started + 20 * DAY, site.getConstructionAt());
        assertEquals(started + 76 * DAY, site.getFinishAt());
        assertEquals(9, site.getLevel());
        assertEquals(0, site.getWorkers(), "新开项目清空上一处工地留下的工人");
        assertEquals(1945176L, player.getCoins());
        assertTrue(materials.stream().allMatch(row -> row.getQty() == 1L));
        site.setConstructionAt(started - 1);
        site.setWorkers(3);
        service.upgradeBuilding(USER, 1L, "LUMBER_YARD", 9, false, null);
        assertEquals(9, site.getLevel());
        assertEquals(3, site.getWorkers(), "已有工地的在建状态不被重复开工改动");
        site.setFinishAt(started);
        service.upgradeBuilding(USER, 1L, "LUMBER_YARD", 9, false, null);
        service.state(USER, 1L);
        assertEquals(10, site.getLevel());
        assertEquals(0L, site.getFinishAt());
        assertEquals(0, site.getWorkers(), "竣工后工人归零");
        assertEquals(1945176L, player.getCoins());
        assertTrue(materials.stream().allMatch(row -> row.getQty() == 1L));
    }

    @ParameterizedTest
    @CsvSource({"1,4", "10,31"})
    void existingBuildingsKeepTheOriginalStartAndDeadline(int planning, int total) {
        long started = Instant.now().toEpochMilli() - 2 * DAY;
        site.setConstructionAt(started + planning * DAY);
        site.setFinishAt(started + total * DAY);
        var state = service.state(USER, 1L);
        var buildings = (List<?>) state.get("buildings");
        var building = buildings.stream().map(row -> (Map<?, ?>) row)
                .filter(row -> "LUMBER_YARD".equals(row.get("code"))).findFirst().orElseThrow();
        assertEquals(started, building.get("startedAt"));
        service.state(USER, 1L);
        assertEquals(9, site.getLevel());
        assertEquals(started + planning * DAY, site.getConstructionAt());
        assertEquals(started + total * DAY, site.getFinishAt());
        assertEquals(2_000_000L, player.getCoins());
        verify(sites, never()).updateById(site);
    }

    @Test
    void overdueBuildingCompletesOnceWithoutRecharging() {
        long started = Instant.now().toEpochMilli() - 32 * DAY;
        site.setConstructionAt(started + 10 * DAY);
        site.setFinishAt(started + 31 * DAY);
        service.state(USER, 1L);
        service.state(USER, 1L);
        assertEquals(10, site.getLevel());
        assertEquals(0L, site.getFinishAt());
        assertEquals(2_000_000L, player.getCoins());
        verify(sites, times(1)).updateById(site);
    }

    @Test
    void anAlreadyFasterBuildIsNotExtended() {
        long now = Instant.now().toEpochMilli();
        site.setConstructionAt(now - DAY);
        site.setFinishAt(now + DAY);
        service.state(USER, 1L);
        assertEquals(now - DAY, site.getConstructionAt());
        assertEquals(now + DAY, site.getFinishAt());
        verify(sites, never()).updateById(site);
    }

    private HomesteadItem itemRow(String code, long qty) {
        var row = new HomesteadItem();
        row.setItemCode(code);
        row.setQty(qty);
        return row;
    }

    private long scheduleDurationMs(int level) {
        return content.constructionSchedule(level).buildingDays() * DAY;
    }

    private long ceilDiv(long value, long divisor) {
        return value / divisor + (value % divisor == 0 ? 0L : 1L);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> activeBuilding(Map<String, Object> state, String code) {
        for (Object value : (List<?>) state.get("buildings")) {
            var view = (Map<String, Object>) value;
            if (code.equals(view.get("code"))) return view;
        }
        return fail("missing building " + code);
    }

    @Test
    void constructionValuesUseRawGatherCraftAndDropTime() {
        assertEquals(125L, content.constructionItemValueMs("PINE_TWIG"), "多来源取最快：3 秒产 8–16 枝的原始工时再减半");
        assertEquals(1750L, content.constructionItemValueMs("BEAN_MEAL"), "加工工时计入最快原料采集工时");
        assertEquals(3000L, content.constructionItemValueMs("RICE_MEAL"), "多级加工链逐层累加原料原始工时");
        long resin = content.constructionItemValueMs("PINE_RESIN");
        assertTrue(resin > 3_000_000L && resin < 4_000_000L, "稀有掉落按掉率反推原始工时");
        assertTrue(content.constructionCoinRawMs() > 0);
        assertTrue(content.constructionCoinValueMs() > 0);
        assertTrue(content.constructionCoinValueMs() <= content.constructionCoinRawMs());
    }

    @Test
    void hiringWorkersCostsCoinsAndFoodAndCutsOnlyTheRemainingConstruction() {
        site.setLevel(0);
        long now = Instant.now().toEpochMilli();
        site.setConstructionAt(now + 5 * DAY);
        long duration = scheduleDurationMs(0);
        long finish = site.getConstructionAt() + duration;
        site.setFinishAt(finish);
        player.setCoins(100_000_000L);
        var meal = itemRow("P2_FOOD_T1_1", 1_000_000L);
        var twig = itemRow("PINE_TWIG", 20L);
        when(items.selectList(any())).thenReturn(new java.util.ArrayList<>(List.of(meal, twig)));
        assertThrows(com.ihomy.common.BizException.class,
                () -> service.hireWorker(USER, 1L, "LUMBER_YARD", 0, "PINE_TWIG", null),
                "非食物不能雇工");
        assertEquals(100_000_000L, player.getCoins());
        assertEquals(1_000_000L, meal.getQty());
        long constructionAt = site.getConstructionAt();
        long totalWorkerMs = duration / 3;
        long shareMs = totalWorkerMs / 5;
        long saved = Math.min(shareMs, duration);
        long expectedCoins = ceilDiv(saved, content.constructionCoinValueMs());
        long expectedFood = ceilDiv(saved, content.constructionItemValueMs("P2_FOOD_T1_1"));
        var state = service.hireWorker(USER, 1L, "LUMBER_YARD", 0, "P2_FOOD_T1_1", null);
        assertEquals(constructionAt, site.getConstructionAt(), "筹建长度不因雇工变化");
        assertEquals(finish - saved, site.getFinishAt());
        assertEquals(1, site.getWorkers());
        assertEquals(100_000_000L - expectedCoins, player.getCoins(), "铜板按本次缩短时长的时间价值扣除");
        assertEquals(1_000_000L - expectedFood, meal.getQty(), "食物按本次缩短时长的时间价值扣除");
        var active = activeBuilding(state, "LUMBER_YARD");
        assertEquals(1, active.get("workers"));
        assertEquals(5, active.get("maxWorkers"));
        assertEquals(totalWorkerMs, ((Number) active.get("workerTotalMs")).longValue());
        assertEquals(shareMs, ((Number) active.get("workerShareMs")).longValue());
        assertEquals(expectedCoins, ((Number) active.get("workerCoins")).longValue());
        var acc = (Map<?, ?>) active.get("acceleration");
        assertEquals(finish - saved - constructionAt, ((Number) acc.get("remainingMs")).longValue());
        assertEquals(saved, ((Number) acc.get("workerSavedMs")).longValue());
        var foodsView = (List<?>) acc.get("foods");
        var riceView = foodsView.stream().map(row -> (Map<?, ?>) row)
                .filter(row -> "P2_FOOD_T1_1".equals(row.get("item"))).findFirst().orElseThrow();
        assertEquals(expectedFood, ((Number) riceView.get("needQty")).longValue());
        assertEquals(content.constructionItemValueMs("P2_FOOD_T1_1"),
                ((Number) riceView.get("valueMs")).longValue());
        var soupView = foodsView.stream().map(row -> (Map<?, ?>) row)
                .filter(row -> "P2_FOOD_T2_1".equals(row.get("item"))).findFirst().orElseThrow();
        assertEquals(0L, ((Number) soupView.get("qty")).longValue(), "未持有的料理也列出供制作参考");
        assertEquals(ceilDiv(saved, content.constructionItemValueMs("P2_FOOD_T2_1")),
                ((Number) soupView.get("needQty")).longValue());
        var itemsView = (List<?>) acc.get("items");
        var twigView = itemsView.stream().map(row -> (Map<?, ?>) row)
                .filter(row -> "PINE_TWIG".equals(row.get("item"))).findFirst().orElseThrow();
        assertEquals(content.constructionItemValueMs("PINE_TWIG"),
                ((Number) twigView.get("valueMs")).longValue());
    }

    @Test
    void workerHiringStopsAtTheCapAndResetsWhenTheProjectFinishes() {
        site.setLevel(0);
        long now = Instant.now().toEpochMilli();
        site.setConstructionAt(now + 5 * DAY);
        long duration = scheduleDurationMs(0);
        site.setFinishAt(site.getConstructionAt() + duration);
        player.setCoins(100_000_000L);
        var meal = itemRow("P2_FOOD_T1_1", 1_000_000L);
        when(items.selectList(any())).thenReturn(new java.util.ArrayList<>(List.of(meal)));
        long totalWorkerMs = duration / 3;
        long shareMs = totalWorkerMs / 5;
        long expectedCoins = 0L;
        long expectedFood = 0L;
        for (int i = 0; i < 5; i++) {
            long before = site.getFinishAt();
            long constructionAt = site.getConstructionAt();
            long left = before - constructionAt;
            long saved = Math.min(i == 4 ? totalWorkerMs - shareMs * 4 : shareMs, left);
            expectedCoins += ceilDiv(saved, content.constructionCoinValueMs());
            expectedFood += ceilDiv(saved, content.constructionItemValueMs("P2_FOOD_T1_1"));
            service.hireWorker(USER, 1L, "LUMBER_YARD", 0, "P2_FOOD_T1_1", null);
            assertEquals(before - saved, site.getFinishAt(), "每次按份额缩短，最后一人拿余数");
        }
        assertEquals(5, site.getWorkers());
        assertEquals(site.getConstructionAt() + duration - totalWorkerMs, site.getFinishAt(),
                "5 名工人合计恰好缩短原施工时长的 1/3");
        assertEquals(100_000_000L - expectedCoins, player.getCoins());
        assertEquals(1_000_000L - expectedFood, meal.getQty());
        long finish = site.getFinishAt();
        assertThrows(com.ihomy.common.BizException.class,
                () -> service.hireWorker(USER, 1L, "LUMBER_YARD", 0, "P2_FOOD_T1_1", null),
                "雇满后不能再雇");
        assertEquals(5, site.getWorkers());
        assertEquals(100_000_000L - expectedCoins, player.getCoins());
        assertEquals(1_000_000L - expectedFood, meal.getQty());
        assertEquals(finish, site.getFinishAt());
        site.setConstructionAt(now - DAY);
        site.setFinishAt(now - 1);
        service.state(USER, 1L);
        assertEquals(1, site.getLevel());
        assertEquals(0, site.getWorkers(), "竣工后工人归零");
        assertEquals(0L, site.getFinishAt());
    }

    @Test
    void repeatedWorkerAndInvestmentRequestsDoNotChargeOrConsumeTwice() {
        site.setLevel(0);
        long now = Instant.now().toEpochMilli();
        site.setConstructionAt(now + 5 * DAY);
        long duration = scheduleDurationMs(0);
        site.setFinishAt(site.getConstructionAt() + duration);
        player.setCoins(100_000_000L);
        var meal = itemRow("P2_FOOD_T1_1", 1_000_000L);
        var twig = itemRow("PINE_TWIG", 5000L);
        when(items.selectList(any())).thenReturn(new java.util.ArrayList<>(List.of(meal, twig)));
        var values = mock(org.springframework.data.redis.core.ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        when(values.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(true, false, true, false);
        long saved = duration / 3 / 5;
        long expectedCoins = ceilDiv(saved, content.constructionCoinValueMs());
        long expectedFood = ceilDiv(saved, content.constructionItemValueMs("P2_FOOD_T1_1"));
        service.hireWorker(USER, 1L, "LUMBER_YARD", 0, "P2_FOOD_T1_1", "op-hire");
        long finishAfterHire = site.getFinishAt();
        service.hireWorker(USER, 1L, "LUMBER_YARD", 0, "P2_FOOD_T1_1", "op-hire");
        assertEquals(1, site.getWorkers());
        assertEquals(100_000_000L - expectedCoins, player.getCoins());
        assertEquals(1_000_000L - expectedFood, meal.getQty());
        assertEquals(finishAfterHire, site.getFinishAt());
        service.investBuilding(USER, 1L, "LUMBER_YARD", 0, Map.of("PINE_TWIG", 100L), "op-invest");
        long finishAfterInvest = site.getFinishAt();
        service.investBuilding(USER, 1L, "LUMBER_YARD", 0, Map.of("PINE_TWIG", 100L), "op-invest");
        assertEquals(4900L, twig.getQty());
        assertEquals(finishAfterInvest, site.getFinishAt());
        assertEquals(100_000_000L - expectedCoins, player.getCoins());
    }

    @Test
    void investingSkillMaterialsCutsTimeByRawTimeValueAndRejectsOthers() {
        site.setLevel(0);
        long now = Instant.now().toEpochMilli();
        site.setConstructionAt(now + 5 * DAY);
        long finish = site.getConstructionAt() + 100 * DAY;
        site.setFinishAt(finish);
        player.setCoins(500_000L);
        var twig = itemRow("PINE_TWIG", 1000L);
        var resin = itemRow("PINE_RESIN", 10L);
        var meal = itemRow("P2_FOOD_T1_1", 100L);
        when(items.selectList(any())).thenReturn(new java.util.ArrayList<>(List.of(twig, resin, meal)));
        assertThrows(com.ihomy.common.BizException.class,
                () -> service.investBuilding(USER, 1L, "LUMBER_YARD", 0, Map.of("P2_FOOD_T1_1", 1L), null),
                "不同手艺的食物不能当作木场素材");
        assertThrows(com.ihomy.common.BizException.class,
                () -> service.investBuilding(USER, 1L, "LUMBER_YARD", 0, Map.of("NOT_AN_ITEM", 1L), null));
        assertEquals(100L, meal.getQty());
        assertEquals(finish, site.getFinishAt());
        var state = service.investBuilding(USER, 1L, "LUMBER_YARD", 0, Map.of("PINE_TWIG", 10L), null);
        long twigValue = content.constructionItemValueMs("PINE_TWIG");
        long saved = 10L * twigValue;
        assertEquals(finish - saved, site.getFinishAt(), "素材按绝对时间价值缩短，不再按剩余比例缩放");
        assertEquals(site.getConstructionAt(), now + 5 * DAY);
        assertEquals(990L, twig.getQty());
        assertEquals(500_000L, player.getCoins(), "投入素材不扣铜板");
        assertTrue(content.constructionItemValueMs("PINE_RESIN") > twigValue,
                "稀有素材每件折算的施工时长更高");
        var active = activeBuilding(state, "LUMBER_YARD");
        var acc = (Map<?, ?>) active.get("acceleration");
        assertEquals(finish - saved - site.getConstructionAt(), ((Number) acc.get("remainingMs")).longValue());
        var itemsView = (List<?>) acc.get("items");
        var twigView = itemsView.stream().map(row -> (Map<?, ?>) row)
                .filter(row -> "PINE_TWIG".equals(row.get("item"))).findFirst().orElseThrow();
        assertEquals(twigValue, ((Number) twigView.get("valueMs")).longValue());

        long rare = content.constructionItemValueMs("PINE_RESIN");
        site.setFinishAt(finish);
        twig.setQty(1000L);
        service.investBuilding(USER, 1L, "LUMBER_YARD", 0, Map.of("PINE_TWIG", 1L), null);
        assertEquals(finish - twigValue, site.getFinishAt());
        site.setFinishAt(finish);
        service.investBuilding(USER, 1L, "LUMBER_YARD", 0, Map.of("PINE_RESIN", 1L), null);
        assertEquals(finish - rare, site.getFinishAt());
        assertTrue(rare > twigValue, "同样一件稀有素材应缩短更多时间");
        assertEquals(9L, resin.getQty());
    }

    @Test
    void investingEnoughMaterialCompletesTheBuildingInTheSameRequest() {
        site.setLevel(0);
        long now = Instant.now().toEpochMilli();
        site.setConstructionAt(now - 5 * DAY);
        site.setFinishAt(now + 10 * DAY);
        player.setCoins(500_000L);
        var resin = itemRow("PINE_RESIN", 1000L);
        when(items.selectList(any())).thenReturn(new java.util.ArrayList<>(List.of(resin)));
        long value = content.constructionItemValueMs("PINE_RESIN");
        long bulk = ceilDiv(11 * DAY, value) + 1L;
        service.investBuilding(USER, 1L, "LUMBER_YARD", 0, Map.of("PINE_RESIN", bulk), null);
        assertEquals(1, site.getLevel(), "投入足量素材当次请求即竣工");
        assertEquals(0L, site.getFinishAt());
        assertEquals(0, site.getWorkers());
        assertEquals(1000L - bulk, resin.getQty());
        assertEquals(500_000L, player.getCoins());
    }

    @Test
    void switchingWeaponsChangesTheActiveMatchupAndRestartContinuesTheBattleSequence() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), HomesteadWear.class);
        var slot = new HomesteadWear();
        slot.setUserId(USER);
        slot.setSlotCode("WEAPON");
        when(wear.selectList(any())).thenReturn(List.of(slot));
        var bow = new HomesteadGear();
        bow.setId(73L);
        bow.setGearCode("APPRENTICE_BOW");
        bow.setQuality("COMMON");
        when(gears.selectList(any())).thenReturn(List.of(bow));
        player.setTotalBattles(15L);
        var bare = service.startAction(USER, 1L, "HUNT_RABBIT", null);
        assertEquals("UNARMED", bare.get("attackType"));
        assertEquals(15L, player.getActionSeq());
        var armed = service.wear(USER, 1L, "WEAPON", bow.getId(), null, null);
        assertEquals("BOW", armed.get("attackType"));
        // 换武器后战力与命中口径随之变化(装备属性汇总进面板)
        assertTrue(((Number) armed.get("power")).intValue() > 0, "弓应带来战斗属性");
        var stats = (Map<?, ?>) armed.get("stats");
        assertTrue(stats != null && !stats.isEmpty(), "穿戴属性合计不应为空");
        var combat = (com.ihomy.homestead.core.HomesteadDuel.Matchup) armed.get("combat");
        var bareMatchup = (com.ihomy.homestead.core.HomesteadDuel.Matchup) bare.get("combat");
        assertNotEquals(bareMatchup.hitBp(), combat.hitBp(), "换武器应改变当前对手的命中");
        service.stop(USER, 1L, null);
        service.startAction(USER, 1L, "HUNT_RABBIT", null);
        assertEquals(15L, player.getActionSeq());
    }

    @Test
    void dungeonRoundSettlesImmediatelyAndAReplayCannotChargeOrPayTwice() {
        HomesteadSkill hunter = new HomesteadSkill();
        hunter.setUserId(USER);
        hunter.setSkillCode("WOOD");
        hunter.setLevel(150);
        hunter.setXp(0L);
        when(skills.selectList(any())).thenReturn(List.of(hunter));
        var previousLoot = new HomesteadItem();
        previousLoot.setItemCode("HUNT_SHARD_1");
        previousLoot.setQty(HomesteadConst.MAX_ITEM_QTY - 1);
        when(items.selectList(any())).thenReturn(List.of(previousLoot));
        var started = service.challenge(USER, 1L, "HUNT_1", null, 0, null);
        var report = (com.ihomy.homestead.core.HomesteadCampaign.Report) started.get("battleReport");
        assertNotNull(report, "一轮副本当场结算并回战报");
        assertNull(started.get("serviceJob"), "不再占用工作位");
        assertEquals(2_000_005L, player.getCoins(), "通关退还门票，净得 5 铜板");
        assertTrue(report.won());
        assertEquals(10, report.waves().size(), "满轮十波");
        assertEquals(1, report.waves().stream().filter(w -> w.boss()).count(), "只有第十波是首领");
        assertTrue(report.waves().getLast().boss());
        assertEquals(1L, report.loot().get("HUNT_SHARD_1"));
        assertEquals(2_000_005L, player.getCoins());
        assertEquals(report, service.challenge(USER, 1L, "HUNT_1", null, 0, null).get("battleReport"),
                "同一序号重放只回当时的战报");
        assertEquals(10L, player.getTotalBattles());
        assertEquals(2_000_005L, player.getCoins());
        assertEquals(HomesteadConst.MAX_ITEM_QTY, previousLoot.getQty());
        verify(items).addDungeonLoot(USER, report.loot(), HomesteadConst.MAX_ITEM_QTY);
        verify(rareStats, never()).updateById(any(HomesteadRareStat.class));
        // 下一轮:序号 +1、再扣一次入场费;血量延续,赢不赢都算进总场次
        long before = player.getCoins();
        var second = (com.ihomy.homestead.core.HomesteadCampaign.Report)
                service.challenge(USER, 1L, "HUNT_1", null, 1, null).get("battleReport");
        assertNotEquals(report, second);
        assertEquals(before + (second.won() ? 5 : -15), player.getCoins(), "新一轮通关得 5 铜板，未通关扣 15 铜板");
        assertEquals(10L + second.waves().size(), player.getTotalBattles());
        assertThrows(com.ihomy.common.BizException.class,
                () -> service.challenge(USER, 1L, "HUNT_1", "HUNT_RABBIT", 99, null));
    }

    @Test
    void firstLevelCanEnterTheDepthsAtTripleFeeAndTripleClearPay() {
        HomesteadSkill hunter = new HomesteadSkill();
        hunter.setSkillCode("WOOD");
        hunter.setLevel(1);
        when(skills.selectList(any())).thenReturn(List.of(hunter));
        var report = (com.ihomy.homestead.core.HomesteadCampaign.Report)
                service.challenge(USER, 1L, "HUNT_1_DEEP", null, 0, null).get("battleReport");
        assertNotNull(report);
        assertEquals("HUNT_1_DEEP", report.region());
        assertTrue(report.waves().size() >= 1 && report.waves().size() <= 10);
        // 裸装打不穿副本深处是设计如此:更强的小怪血与伤害,免不了中途力竭
        assertEquals(2_000_000L + (report.won() ? 15L : -45L), player.getCoins(), "深处门票和通关净奖励均为三倍");
        assertThrows(com.ihomy.common.BizException.class,
                () -> service.challenge(USER, 1L, "HUNT_1_DEEP", "HUNT_RABBIT", 99, null), "副本只能整轮打");
    }

    @Test
    void bossCannotBeChallengedAlone() {
        assertThrows(com.ihomy.common.BizException.class,
                () -> service.challenge(USER, 1L, "HUNT_1", "HUNT_BOSS_1", 0, null), "首领只能在区域整轮里遇到");
    }

    @Test
    void singleChallengeIgnoresLegacyRareCounterEvenAtFormerThreshold() {
        var hunter = new HomesteadSkill();
        hunter.setSkillCode("WOOD");
        hunter.setLevel(150);
        var action = content.action("HUNT_RABBIT");
        var drop = action.rares().getFirst();
        var counter = new HomesteadRareStat();
        counter.setItemCode(drop.item());
        counter.setSince(HomesteadEngine.hardPity(drop, action.baseMs()) - 1);
        when(skills.selectList(any())).thenReturn(List.of(hunter));
        when(rareStats.selectList(any())).thenReturn(List.of(counter));
        var report = (com.ihomy.homestead.core.HomesteadCampaign.Report)
                service.challenge(USER, 1L, "HUNT_1", action.code(), 0, null).get("battleReport");
        assertNotNull(report, "单挑也即时结算");
        assertEquals(2000000L, player.getCoins(), "单挑不收入场费");
        assertFalse(report.loot().containsKey(drop.item()), "旧存档的下一次保底不能将未命中改成掉落");
        assertEquals(HomesteadEngine.hardPity(drop, action.baseMs()) - 1, counter.getSince());
        assertEquals(report, service.challenge(USER, 1L, "HUNT_1", action.code(), 0, null).get("battleReport"));
        verify(rareStats, never()).updateById(any(HomesteadRareStat.class));
        verify(items).addDungeonLoot(USER, report.loot(), HomesteadConst.MAX_ITEM_QTY);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void firstUnarmedWinCanOnlyAwardTheHuntedBirdsManual(boolean alreadyHeld) {
        var finds = new com.ihomy.homestead.core.HomesteadCampaign();
        // 选定第一本命中、第二本未命中的交战序号。即使上一本已持有，也不能换成别的书。
        for (; finds.seq < 100_000; finds.seq++) {
            long seed = HomesteadEngine.mix64(USER ^ ((long) "HUNT_1".hashCode() << 32) ^ finds.seq);
            long wave = HomesteadEngine.mix64(seed);
            if (HomesteadFinds.hit(HomesteadFinds.draw(wave, "SKILL_BOOK"), 2500)
                    && !HomesteadFinds.hit(HomesteadFinds.draw(wave, "SKILL_BOOK:BOOK_PASSIVE_KEEN"), 2500)) break;
        }
        assertTrue(finds.seq < 100_000);
        player.setCombatJournal(finds.write());
        var hunter = new HomesteadSkill();
        hunter.setSkillCode("WOOD");
        hunter.setLevel(150);
        when(skills.selectList(any())).thenReturn(List.of(hunter));
        if (alreadyHeld) {
            var book = new HomesteadItem();
            book.setItemCode("BOOK_HUNT_AIM");
            book.setQty(1L);
            when(items.selectList(any())).thenReturn(List.of(book));
        }
        var result = service.challenge(USER, 1L, "HUNT_1", "SHOOT_PHEASANT", finds.seq, null);
        var report = (com.ihomy.homestead.core.HomesteadCampaign.Report) result.get("battleReport");
        assertTrue(report.won());
        assertEquals(alreadyHeld ? List.of() : List.of("BOOK_HUNT_AIM"),
                report.loot().keySet().stream().filter(key -> key.startsWith("BOOK_")).toList());
        assertFalse(((Map<?, ?>) result.get("campaign")).containsKey("rareSince"));
    }

    @Test
    void everyBookHasAFixedReachableOpponentAndNoPityIsAdvertised() {
        var catalog = service.contentView();
        var published = (List<?>) catalog.get("monsters");
        assertEquals(content.monsters().size(), published.size());
        for (var entry : published) {
            var enemy = (Map<?, ?>) entry;
            var books = content.bookDrops((String) enemy.get("code"));
            assertFalse(books.isEmpty());
            assertEquals(books, ((Map<?, ?>) enemy.get("battle")).get("books"));
            for (var row : (List<?>) enemy.get("rares")) assertFalse(((Map<?, ?>) row).containsKey("pity"));
        }
        var reachable = new java.util.HashSet<String>();
        for (var region : com.ihomy.homestead.core.HomesteadDungeon.all()) {
            reachable.addAll(content.bookDrops(region.boss()));
            for (var monster : region.monsters()) reachable.addAll(content.bookDrops(monster));
        }
        assertEquals(content.battleSkills().size(), reachable.size());
        assertEquals(List.of("BOOK_COMMON_STRIKE"), content.bookDrops("HUNT_RABBIT"));
        assertTrue(content.bookDrops("FIGHT_WOLF").contains("BOOK_MELEE_BLEED"));
        assertTrue(content.bookDrops("FERRY_GHOST").contains("BOOK_EXORCISE_TIDE"));
        assertEquals(List.of("BOOK_PASSIVE_IRONBODY"), content.bookDrops("CHEST_IRON"));
        for (var map : (List<?>) catalog.get("wildIndex")) {
            for (var foe : (List<?>) ((Map<?, ?>) map).get("foes")) {
                var row = (Map<?, ?>) foe;
                assertEquals(content.bookDrops("WILD_" + row.get("id")), row.get("books"));
            }
        }
    }

    @Test
    void singleFailureWritesReviveTimeLeavesProductionAvailableAndBlocksCombat() {
        var finished = service.challenge(USER, 1L, "HUNT_1", "FIGHT_WOLF", 0, null);
        var report = (com.ihomy.homestead.core.HomesteadCampaign.Report) finished.get("battleReport");
        assertFalse(report.won());
        var campaign = (Map<?,?>)finished.get("campaign");
        assertEquals(0L,campaign.get("hp"));
        assertTrue((long)campaign.get("reviveAt") > System.currentTimeMillis());
        assertEquals(1,report.waves().size());
        assertTrue(report.loot().isEmpty());
        assertThrows(com.ihomy.common.BizException.class, () -> service.challenge(USER, 1L, "HUNT_1", "FIGHT_WOLF", 1, null));
        assertThrows(com.ihomy.common.BizException.class, () -> service.startAction(USER,1L,"HUNT_RABBIT",null));
        service.startAction(USER,1L,"G2_WOOD_T1_A",null);
        assertEquals("G2_WOOD_T1_A",player.getActionCode());
    }

    @Test
    void handChoiceSurvivesOutfitRestoreAndTwoHandedWeaponsNeedBothSlots() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), HomesteadWear.class);
        var main = new HomesteadWear();
        main.setSlotCode("WEAPON");
        var off = new HomesteadWear();
        off.setSlotCode("OFF_HAND");
        when(wear.selectList(any())).thenReturn(List.of(main, off));
        var saved = new com.ihomy.entity.HomesteadLoadout();
        saved.setSlotIndex(1);
        // 配装建好才有内容;这里预置一份非空快照,后面 saveLoadout 会用当前穿戴覆盖
        saved.setPayload("WEAPON:STONE_KNIFE");
        when(outfits.selectList(any())).thenReturn(List.of(saved));
        var blueprints = List.of("STONE_KNIFE", "APPRENTICE_BASH", "APPRENTICE_BOW");
        var equipment = java.util.stream.IntStream.range(0, 3).mapToObj(index -> {
            var gear = new HomesteadGear();
            gear.setId(index + 1L);
            gear.setGearCode(blueprints.get(index));
            gear.setQuality("COMMON");
            return gear;
        }).toList();
        when(gears.selectList(any())).thenReturn(equipment);
        service.wear(USER, 1L, "MAIN_HAND", 1L, null, null);
        service.wear(USER, 1L, "OFF_HAND", 2L, null, null);
        var selected = service.selectHand(USER, 1L, "OFF_HAND", null);
        assertEquals("BASH", selected.get("attackType"));
        service.saveLoadout(USER, 1L, 1, "shield", null);
        assertThrows(com.ihomy.common.BizException.class, () -> service.wear(USER, 1L, "WEAPON", 3L, null, null));
        service.wear(USER, 1L, "OFF_HAND", null, null, null);
        assertEquals("BOW", service.wear(USER, 1L, "WEAPON", 3L, null, null).get("attackType"));
        assertThrows(com.ihomy.common.BizException.class, () -> service.wear(USER, 1L, "OFF_HAND", 1L, null, null));
        assertEquals("BASH", service.applyLoadout(USER, 1L, 1, null).get("attackType"));
        assertEquals(1L, main.getGearId());
        assertEquals(2L, off.getGearId());
        saved.setPayload("WEAPON:3");
        assertEquals("BOW", service.applyLoadout(USER, 1L, 1, null).get("attackType"));
        assertNull(off.getGearId());
        service.autoWear(USER, 1L, "SPEED", null);
        assertEquals(1L, main.getGearId());
        assertEquals(2L, off.getGearId());
        equipment.get(2).setAffixes("SPEED:ALL:120");
        assertEquals("BOW", service.autoWear(USER, 1L, "SPEED", null).get("attackType"));
        assertNull(off.getGearId());
    }

    @Test
    void workHandDeliveryStartsItsBonusAfterThePaidConstructionWindow() {
        var def = com.ihomy.homestead.core.HomesteadWorkHand.OFF_GATHER;
        var basket = new com.ihomy.entity.HomesteadTool();
        basket.setToolCode(def.name());
        basket.setTier(0);
        when(tools.selectList(any())).thenReturn(List.of(basket));
        site.setBuildingCode("DYE_WORKS");
        var sewing = new HomesteadSkill();
        sewing.setSkillCode("SEWING");
        sewing.setLevel(50);
        when(skills.selectList(any())).thenReturn(List.of(sewing));
        var recipe = def.cost(content, 0);
        stock(recipe.materials());
        service.craftTool(USER, 1L, def.name(), 0, false, false, null);
        service.craftTool(USER, 1L, def.name(), 0, false, false, null);
        var job = currentServiceJob();
        assertEquals("HAND", job.kind());
        // 30 秒基准只吃染坊 9 级 PROCESS 提速 250×9=2250bp → 12250bp,约 24.5 秒;等级不再缩短读条
        assertEquals(40_817L, job.perMs(), "副手一阶按 50 级工期 50 秒再叠加 9 级染坊速度");
        assertEquals(0, basket.getTier(), "读条走完才算到手");
        assertEquals(2000000L, player.getCoins(), "开工不先扣料");
        finishServiceJob();
        assertEquals(1, basket.getTier());
        assertEquals(2000000L - recipe.coins(), player.getCoins());
        // 做好之后要穿到副手格才生效
        var hand = new HomesteadWear();
        hand.setUserId(USER);
        hand.setSlotCode("OFF_HAND");
        hand.setToolCode(def.name());
        when(wear.selectList(any())).thenReturn(List.of(hand));
        var state = service.startAction(USER, 1L, "G2_WOOD_T1_A", null);
        assertEquals(200, ((Map<?, ?>)state.get("bonus")).get("yieldBp"));
    }

    private List<HomesteadItem> stock(List<com.ihomy.homestead.content.ActionDef.ItemAmount> cost) {
        var rows = cost.stream().map(content.crafting()::replacementIngredient).map(amount -> {
            HomesteadItem row = new HomesteadItem();
            row.setItemCode(amount.item());
            row.setQty(amount.qty() + 1);
            return row;
        }).toList();
        when(items.selectList(any())).thenReturn(rows);
        return rows;
    }

    /** 一件已有的装备实例(传承料/垫子的口径都一样:id、蓝本、品质、强化) */
    private HomesteadGear piece(long id, String code, String quality, int enhance) {
        var row = new HomesteadGear();
        row.setId(id);
        row.setGearCode(code);
        row.setQuality(quality);
        row.setEnhance(enhance);
        row.setAffixes("");
        row.setLocked(0);
        return row;
    }

    /** 把药农斗笠(四阶 HEAD)的打造条件备齐:缝纫 45 级、工艺 T5、材料各一份 */
    private void readyForHerbHat() {
        var sewing = new HomesteadSkill();
        sewing.setSkillCode("SEWING");
        sewing.setLevel(45);
        when(skills.selectList(any())).thenReturn(List.of(sewing));
        player.setGearCraftTier(5);
        stock(content.gear("HERB_HAT").craft().materials());
    }

    private HomesteadService.Project currentProject() {
        return new ObjectMapper().readValue(player.getWorkshopProjects(), HomesteadService.Project[].class)[0];
    }

    private HomesteadService.ServiceJob currentServiceJob() {
        var slot = new ObjectMapper().readValue(player.getServiceJob(), HomesteadService.ServiceSlot.class);
        assertNotNull(slot.job(), "开工后应当有在途服务工作");
        return slot.job();
    }

    private void finish(HomesteadService.Project work) {
        player.setWorkshopProjects(new ObjectMapper().writeValueAsString(List.of(
                new HomesteadService.Project(work.kind(), work.target(), work.tier(), 1L, 2L))));
        service.state(USER, 1L);
        service.state(USER, 1L);
        assertNull(player.getWorkshopProjects());
    }

    /** 把在途服务工作整体推到过去,让下一次 state() 一次补满全部件数(模拟服务端时间走完) */
    private Map<String, Object> finishServiceJob() {
        var mapper = new ObjectMapper();
        var slot = mapper.readValue(player.getServiceJob(), HomesteadService.ServiceSlot.class);
        var job = slot.job();
        assertNotNull(job, "开工后应当有在途服务工作");
        long span = job.perMs() * job.qty();
        long start = System.currentTimeMillis() - span - 2000L;
        var finished = new HomesteadService.ServiceJob(job.id(), job.kind(), job.target(), job.qty(),
                job.done(), job.perMs(), start, start + span, job.extra(), job.summary());
        player.setServiceJob(mapper.writeValueAsString(new HomesteadService.ServiceSlot(finished, slot.last())));
        return service.state(USER, 1L);
    }

    /** 服务走完后的回执(前端 ack 前服务端一直留着最近一次) */
    private HomesteadService.ServiceReceipt completedReceipt(Map<String, Object> state) {
        var receipt = (HomesteadService.ServiceReceipt) state.get("serviceDone");
        assertNotNull(receipt, "工作做完应当有完成回执");
        return receipt;
    }

    @Test
    void bargainCreditsATieredVoucherAndConstructionSpendsItOnlyWhenSelected() {
        var stock = new java.util.ArrayList<HomesteadItem>();
        var wood = new HomesteadItem();
        wood.setItemCode("PINE_TWIG");
        wood.setQty(200L);
        stock.add(wood);
        when(items.selectList(any())).thenReturn(stock);
        doAnswer(call -> { stock.add(call.getArgument(0)); return 1; }).when(items).insert(any(HomesteadItem.class));
        var values = mock(org.springframework.data.redis.core.ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        when(values.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(true, false);
        service.sell(USER, 1L, wood.getItemCode(), 200, "BARGAIN", false, "voucher-test");
        assertEquals(200L, wood.getQty(), "开工还没卖,背包要等逐件完成才扣");
        assertNotNull(player.getServiceJob());
        service.sell(USER, 1L, wood.getItemCode(), 200, "BARGAIN", false, "voucher-test");
        assertEquals(200L, wood.getQty(), "重放不重开也不扣");
        var receipt = completedReceipt(finishServiceJob());
        assertEquals("TRADE", receipt.kind());
        var finds = (Map<?, ?>) receipt.summary().get("finds");
        assertEquals(1L, ((Number) finds.get("GUILD_VOUCHER_1")).longValue());
        assertEquals(0L, wood.getQty());
        var voucher = stock.stream().filter(item -> "GUILD_VOUCHER_1".equals(item.getItemCode())).findFirst().orElseThrow();
        assertEquals(1L, voucher.getQty());
        site.setLevel(0);
        var step = content.building(site.getBuildingCode()).nextStep(0);
        for (var mat : step.materials()) {
            var row = new HomesteadItem();
            row.setItemCode(mat.item());
            row.setQty(mat.qty());
            stock.add(row);
        }
        long before = player.getCoins();
        service.upgradeBuilding(USER, 1L, site.getBuildingCode(), 0, true, null);
        assertEquals(before - step.coins() + step.coins() / 10, player.getCoins());
        assertEquals(0L, voucher.getQty());
    }

    @Test
    void redemptionRequiresTheSelectedTiersTokenAndReturnsOneCommonMaterial() {
        var tally = new HomesteadItem();
        tally.setItemCode("GOODS_TALLY_1");
        tally.setQty(1L);
        var timber = new HomesteadItem();
        timber.setItemCode("SMALL_TIMBER");
        timber.setQty(0L);
        when(items.selectList(any())).thenReturn(List.of(tally, timber));
        assertThrows(com.ihomy.common.BizException.class,
                () -> service.redeemFind(USER, 1L, tally.getItemCode(), "IRON_BIRCH", false, null));
        assertEquals(1L, tally.getQty());
        timber.setQty(com.ihomy.homestead.HomesteadConst.MAX_ITEM_QTY);
        assertThrows(com.ihomy.common.BizException.class,
                () -> service.redeemFind(USER, 1L, tally.getItemCode(), timber.getItemCode(), false, null));
        assertEquals(1L, tally.getQty());
        timber.setQty(0L);
        service.redeemFind(USER, 1L, tally.getItemCode(), timber.getItemCode(), false, null);
        assertEquals(1L, tally.getQty(), "开工不先扣凭证");
        assertEquals(0L, timber.getQty(), "产物要等兑换走完");
        var receipt = completedReceipt(finishServiceJob());
        assertEquals("REDEEM", receipt.kind());
        assertEquals(Map.of(timber.getItemCode(), 1L), receipt.summary().get("gained"));
        assertEquals(1L, timber.getQty());
        assertEquals(0L, tally.getQty());
        assertThrows(com.ihomy.common.BizException.class,
                () -> service.redeemFind(USER, 1L, tally.getItemCode(), timber.getItemCode(), false, null));
    }

    @Test
    void offlineSalvageAwardsOnlyCompletedUnitsAndIncludesTheFindInTheSummary() {
        var action = content.action("SALVAGE_WOOD");
        int count = 200;
        var material = action.inputs().getFirst();
        var row = new HomesteadItem();
        row.setItemCode(material.item());
        row.setQty(material.qty() * count);
        when(items.selectList(any())).thenReturn(List.of(row));
        player.setActionCode(action.code());
        player.setLastSettleAt(LocalDateTime.now().minusHours(6));
        var output = service.state(USER, 1L);
        var summary = (Map<?,?>)output.get("offline");
        // 升级带来的等级效率会带来额外份额,额外份额同样耗料,所以材料限定下执行次数会少于材料组数
        long completions = ((Number) summary.get("completions")).longValue();
        assertTrue(completions > 0 && completions < count, "材料限定下应完成但少做若干次: " + completions);
        String item = "INTACT_PART_" + content.tierOfItem(material.item());
        assertEquals(Map.of(item, 2L), output.get("workFinds"));
        assertTrue(((List<?>)summary.get("items")).contains(Map.of("code", item, "qty", 2L)));
        assertEquals(Map.of(), service.state(USER, 1L).get("workFinds"));
    }

    @Test
    void everyServiceFindHasAnAvailableUseAtItsOwnTier() {
        var view = service.contentView();
        var catalog = (List<?>) view.get("items");
        int count = 0;
        for (var value : catalog) {
            var item = (Map<?, ?>) value;
            if (!item.containsKey("serviceSkill")) continue;
            count++;
            if ("TRADE".equals(item.get("serviceSkill"))) continue;
            var choices = (List<?>) item.get("redeemTargets");
            assertFalse(choices.isEmpty(), item.toString());
            for (var choice : choices) assertEquals(item.get("tier"), content.tierOfItem((String)choice));
        }
        assertEquals(36, count);
    }

    @Test
    void toolUpgradeKeepsItsPreviousTierUntilDeliveredOnce() {
        var tool = new com.ihomy.entity.HomesteadTool();
        tool.setToolCode("T_STONE");
        tool.setTier(1);
        when(tools.selectList(any())).thenReturn(List.of(tool));
        var smith = new HomesteadSkill();
        smith.setSkillCode("SMITH");
        smith.setLevel(13);
        when(skills.selectList(any())).thenReturn(List.of(smith));
        var recipe = content.tool("T_STONE").nextStep(1);
        stock(content.crafting().plan(null, content.tool("T_STONE"), 2, java.util.Map.of(), null, false).ingredients());
        service.craftTool(USER, 1L, "T_STONE", 1, false, false, null);
        service.craftTool(USER, 1L, "T_STONE", 1, false, false, null);
        var work = currentServiceJob();
        assertEquals("TOOL", work.kind());
        assertEquals(15_000L, work.perMs(), "15 秒基准不因等级缩短读条");
        assertEquals(1, tool.getTier(), "读条走完才升阶");
        assertEquals(2000000L, player.getCoins(), "开工不先扣料");
        finishServiceJob();
        assertEquals(2, tool.getTier());
        assertEquals(2000000L - recipe.coins(), player.getCoins());
        var receipt = completedReceipt(service.state(USER, 1L));
        assertEquals("TOOL", receipt.kind());
        assertEquals(2, receipt.runs().getFirst().to().intValue());
    }

    @Test
    void theCraftToolsOwnBonusesShortenTheBarAndTheBill() {
        // 精工工具穿在工作主手:制造同门工具时速度与节约都要生效
        var stone = new com.ihomy.entity.HomesteadTool();
        stone.setToolCode("T_STONE");
        stone.setTier(1);
        var hammer = new com.ihomy.entity.HomesteadTool();
        hammer.setToolCode("T_SMITH");
        hammer.setTier(5);
        when(tools.selectList(any())).thenReturn(List.of(stone, hammer));
        var smith = new HomesteadSkill();
        smith.setSkillCode("SMITH");
        smith.setLevel(13);
        when(skills.selectList(any())).thenReturn(List.of(smith));
        var hand = new HomesteadWear();
        hand.setUserId(USER);
        hand.setSlotCode("WEAPON");
        hand.setToolCode("T_SMITH");
        when(wear.selectList(any())).thenReturn(List.of(hand));
        var recipe = content.tool("T_STONE").nextStep(1);
        stock(content.crafting().plan(null, content.tool("T_STONE"), 2, java.util.Map.of(), null, false).ingredients());

        service.craftTool(USER, 1L, "T_STONE", 1, false, false, null);
        long plain = HomesteadEngine.msPerItem(15_000L, 13, 0, 13, false);
        assertTrue(currentServiceJob().perMs() < plain, "五阶精工工具的速度加成要折进制造读条");
        long before = player.getCoins();
        finishServiceJob();
        assertTrue(before - player.getCoins() < recipe.coins(), "工具自带的节约要少收铜板");
    }

    @ParameterizedTest
    @ValueSource(strings = {"LUNCHBOX", "WATER_SKIN"})
    void starterCarryGearRequiresMaterialsAndArrivesOnCraft(String code) {
        var recipe = content.gear(code).craft();
        long balance = player.getCoins();
        assertThrows(com.ihomy.common.BizException.class, () -> service.craftGear(USER, 1L, code, false, 1, null, false, null));
        verify(gears, never()).insert(any(HomesteadGear.class));
        assertEquals(balance, player.getCoins());

        var materials = stock(recipe.materials());
        var stocked = materials.stream()
                .collect(java.util.stream.Collectors.toMap(HomesteadItem::getItemCode, HomesteadItem::getQty));
        service.craftGear(USER, 1L, code, false, 1, null, false, null);
        assertTrue(materials.stream().allMatch(row -> row.getQty() == stocked.get(row.getItemCode())), "开工不先扣料");
        assertEquals(balance, player.getCoins(), "开工不先扣料");
        verify(gears, never()).insert(any(HomesteadGear.class));
        var job = currentServiceJob();
        assertEquals("GEAR", job.kind());
        assertEquals(10_000L, job.perMs(), "起步装备也要读条,不再点一下出成品");
        var receipt = completedReceipt(finishServiceJob());
        assertEquals("GEAR", receipt.kind());
        assertEquals(1L, ((Number) ((Map<?, ?>) receipt.summary().get("gained")).get(code)).longValue());
        assertTrue(materials.stream().allMatch(row -> row.getQty() == 1L));
        assertEquals(balance - recipe.coins(), player.getCoins());
        verify(gears).insert(argThat((HomesteadGear row) ->
                code.equals(row.getGearCode()) && "COMMON".equals(row.getQuality())));
    }

    @Test
    void laterResearchUsesDiscoveryCountsWithoutTheOrdinaryGatheringMultiplier() {
        player.setCoins(90_000_000L);
        player.setGearCraftTier(5);
        for (int tier : List.of(7, 9)) {
            var state = service.state(USER, 1L);
            var cost = (HomesteadService.WorkCost) ((Map<?, ?>) state.get("player")).get("research");
            assertEquals(tier, cost.tier());
            var inputs = cost.materials().stream().collect(java.util.stream.Collectors.toMap(
                    ActionDef.ItemAmount::item, ActionDef.ItemAmount::qty));
            assertEquals(tier == 7 ? 8L : 16L, inputs.get("AGATE"));
            if (tier == 9) assertEquals(4L, inputs.get("STAR_DUST"));
            assertTrue(inputs.get("IRON_BRACKET") > 180);
            var materials = stock(cost.materials());
            var rare = materials.getLast();
            long full = rare.getQty();
            rare.setQty(full - 2);
            long before = player.getCoins();
            assertThrows(com.ihomy.common.BizException.class, () -> service.researchGear(USER, 1L, tier, null));
            assertEquals(before, player.getCoins());
            rare.setQty(full);
            service.researchGear(USER, 1L, tier, null);
            var job = currentProject();
            assertEquals((tier == 7 ? 48 : 96) * DAY, job.finishAt() - job.startedAt());
            assertEquals(before - cost.coins(), player.getCoins());
            assertTrue(materials.stream().allMatch(row -> row.getQty() == 1L));
            finish(job);
            assertEquals(tier, player.getGearCraftTier());
        }
    }

    @Test
    void oldResearchGetsCreditForElapsedTimeAndNeverPaysTwice() {
        player.setGearCraftTier(7);
        long now = System.currentTimeMillis();
        player.setWorkshopProjects(new ObjectMapper().writeValueAsString(List.of(
                new HomesteadService.Project("RESEARCH", "GEAR", 9, now - 8 * DAY, now + 24 * DAY))));
        service.state(USER, 1L);
        assertEquals(7, player.getGearCraftTier());
        assertEquals(now + 24 * DAY, currentProject().finishAt());
        finish(currentProject());
        assertEquals(9, player.getGearCraftTier());
        assertNull(player.getWorkshopProjects());
        service.state(USER, 1L);
        assertEquals(2_000_000L, player.getCoins());
    }

    @Test
    void researchUnlocksCraftingThenBlueprintTakesItsOwnTime() {
        // 装备工艺台阶 1/3/5/7/9:37 级蓝本(四阶素材)要研习到 T5 才能造,中间还有一道 T3
        var blueprint = content.gear("HERB_HAT");
        assertThrows(com.ihomy.common.BizException.class, () -> service.craftGear(USER, 1L, blueprint.code(), false, 1, null, false, null));
        var state = service.state(USER, 1L);
        var first = (HomesteadService.WorkCost)((Map<?,?>)state.get("player")).get("research");
        assertEquals(3, first.tier());
        stock(first.materials());
        service.researchGear(USER, 1L, 3, null);
        assertEquals(1, player.getGearCraftTier());
        var work = currentProject();
        assertEquals(3 * DAY, work.finishAt() - work.startedAt());
        finish(work);
        assertEquals(3, player.getGearCraftTier());
        assertThrows(com.ihomy.common.BizException.class, () -> service.craftGear(USER, 1L, blueprint.code(), false, 1, null, false, null));
        var second = (HomesteadService.WorkCost)((Map<?,?>)service.state(USER, 1L).get("player")).get("research");
        assertEquals(5, second.tier());
        stock(second.materials());
        service.researchGear(USER, 1L, 5, null);
        work = currentProject();
        assertEquals(24 * DAY, work.finishAt() - work.startedAt());
        finish(work);
        assertEquals(5, player.getGearCraftTier());
        var sewing = new HomesteadSkill();
        sewing.setSkillCode("SEWING");
        sewing.setLevel(45);
        when(skills.selectList(any())).thenReturn(List.of(sewing));
        stock(blueprint.craft().materials());
        // 四阶起要吃一件同部位上一档的打造装,药农斗笠吃 T3 的铜冠
        when(gears.selectList(any())).thenReturn(List.of(piece(9L, "G_HEAD_COMMON_25", "COMMON", 0)));
        service.craftGear(USER, 1L, blueprint.code(), false, 1, null, false, null);
        var order = currentServiceJob();
        assertEquals("GEAR", order.kind());
        assertEquals(66_000L, order.perMs(), "五阶 66 秒不因等级缩短读条");
        verify(gears, never()).insert(any(com.ihomy.entity.HomesteadGear.class));
        finishServiceJob();
        verify(gears).insert(any(com.ihomy.entity.HomesteadGear.class));
    }

    @Test
    void batchCraftingReadsOneBarPerItemAndStopsWhenMaterialsRunOut() {
        var sewing = new HomesteadSkill();
        sewing.setSkillCode("SEWING");
        sewing.setLevel(45);
        when(skills.selectList(any())).thenReturn(List.of(sewing));
        player.setGearCraftTier(5);
        var recipe = content.gear("HERB_HAT").craft();
        // 两份材料、排三件:第三件缺料时停,前两件照常入账
        var materials = recipe.materials().stream().map(amount -> {
            HomesteadItem row = new HomesteadItem();
            row.setItemCode(amount.item());
            row.setQty(amount.qty() * 2);
            return row;
        }).toList();
        when(items.selectList(any())).thenReturn(new java.util.ArrayList<>(materials));
        // 传承料备两件:第三件先卡在材料上(校验顺序 工艺 → 材料 → 传承料)
        when(gears.selectList(any())).thenReturn(List.of(
                piece(91L, "G_HEAD_COMMON_25", "COMMON", 0), piece(92L, "G_HEAD_MELEE_25", "COMMON", 0)));
        long balance = player.getCoins();
        service.craftGear(USER, 1L, "HERB_HAT", false, 3, null, false, null);
        var job = currentServiceJob();
        assertEquals(3, job.qty());
        var receipt = completedReceipt(finishServiceJob());
        assertEquals("GEAR", receipt.kind());
        assertEquals(2, receipt.done(), "材料只够两件,第三件停下");
        assertTrue(receipt.stopped());
        assertEquals("MATERIALS", receipt.reason());
        assertEquals(2, receipt.runs().size());
        assertEquals(balance - recipe.coins() * 2, player.getCoins());
        verify(gears, times(2)).insert(any(com.ihomy.entity.HomesteadGear.class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void queuedEquipmentKeepsBothOrdersAndReservesOnlyRemainingCosts() {
        readyForHerbHat();
        var recipe = content.gear("HERB_HAT").craft();
        var materials = stock(recipe.materials());
        for (int i = 0; i < materials.size(); i++) {
            materials.get(i).setQty(recipe.materials().get(i).qty() * 3L);
        }
        service.craftGear(USER, 1L, "HERB_HAT", false, 1, null, false, null);
        var state = service.craftGear(USER, 1L, "HERB_HAT", false, 1, null, true, null);
        var queue = (List<Map<String, Object>>) ((Map<?, ?>) state.get("player")).get("queue");
        assertEquals(2, queue.size());
        var next = queue.getLast();
        assertEquals(999, next.get("batchLimit"));
        var entryId = (String) next.get("entryId");
        assertThrows(com.ihomy.common.BizException.class, () -> service.changeQueueTimes(USER, 1L, 1, entryId, 1000, null));
        state = service.changeQueueTimes(USER, 1L, 1, entryId, 2, null);
        var after = (Map<?, ?>) state.get("player");
        queue = (List<Map<String, Object>>) after.get("queue");
        assertEquals(entryId, queue.getLast().get("entryId"));
        var bill = (com.ihomy.homestead.core.HomesteadQueueSupply.Bill) queue.getLast().get("supply");
        assertEquals(2, bill.available());
        assertEquals(recipe.coins() * 2, bill.coins());
        for (var input : recipe.materials()) {
            assertEquals(input.qty() * 2L, bill.costs().get(input.item()));
            assertEquals(0L, ((Map<?, ?>) after.get("queueSpare")).get(input.item()));
        }
    }

    @Test
    void newRecipeKeepsBothStoredPiecesWithoutExplicitInheritance() {
        readyForHerbHat();
        when(gears.selectList(any())).thenReturn(List.of(
                piece(1L, "G_HEAD_COMMON_25", "FINE", 20), piece(2L, "G_HEAD_MELEE_25", "COMMON", 4)));
        service.craftGear(USER, 1L, "HERB_HAT", false, 1, null, false, null);
        finishServiceJob();
        // 新蓝本默认普通打造，只有指定实例才参与传承
        verify(gears, never()).deleteById(2L);
        verify(gears, never()).deleteById(1L);
        verify(gears).insert(argThat((HomesteadGear row) -> "HERB_HAT".equals(row.getGearCode())
                && "COMMON".equals(row.getQuality())));
        verify(gears).updateById(argThat((HomesteadGear row) -> row.getEnhance() != null && row.getEnhance() == 0));
    }

    @Test
    void bracerExchangeAlwaysIncludesSuppliesAndOnlyLearnedPlansAllowSewing() {
        player.setTaskToken(120);
        var bracer = content.gear("TASK_BRACER");
        stock(bracer.craft().materials());
        var locked = service.quoteCraft(USER, 1L, bracer.code(), false, false, null);
        assertEquals(false, locked.get("unlocked"));
        var exchanged = service.exchangeQuest(USER, 1L, "QEX_BRACER", false, null);
        assertNull(player.getServiceJob(), "兑换是即时购买,不进队列不占工作位");
        var receipt = (Map<?, ?>) exchanged.get("questClaim");
        assertEquals("EXCHANGE", receipt.get("kind"));
        assertEquals(Map.of("FLAX", 3L, "LINEN_CLOTH", 1L), receipt.get("items"));
        var patterns = (List<?>) receipt.get("blueprints");
        assertTrue(patterns.isEmpty() || patterns.equals(List.of("BP_TASK_BRACER")));
        assertEquals(115, player.getTaskToken());
        assertEquals(!patterns.isEmpty(), service.quoteCraft(USER, 1L, bracer.code(), false, false, null).get("unlocked"));
        player.setCraftBlueprints(new ObjectMapper().writeValueAsString(Map.of("BP_TASK_BRACER", "QUEST")));
        verify(gears, never()).insert(any(HomesteadGear.class));
        assertThrows(com.ihomy.common.BizException.class, () -> service.exchangeQuest(USER, 1L, "QEX_BRACER", false, null));
        var quote = service.quoteCraft(USER, 1L, bracer.code(), false, false, null);
        assertEquals("SEWING", quote.get("workshop"));
        assertEquals(true, quote.get("ready"));
        assertEquals(1L, quote.get("maxQty"));
        service.craftGear(USER, 1L, bracer.code(), false, 1, null, false, null);
        assertEquals(1, completedReceipt(finishServiceJob()).done());
        verify(gears).insert(argThat((HomesteadGear row) -> bracer.code().equals(row.getGearCode())));
    }

    private void readyForWeapons(HomesteadGear... weapons) {
        var smith = new HomesteadSkill();
        smith.setSkillCode("SMITH");
        smith.setLevel(50);
        var craft = new HomesteadSkill();
        craft.setSkillCode("CRAFT");
        craft.setLevel(50);
        when(skills.selectList(any())).thenReturn(List.of(smith, craft));
        player.setGearCraftTier(5);
        when(gears.selectList(any())).thenReturn(List.of(weapons));
    }

    private List<HomesteadWear> emptyHands() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), HomesteadWear.class);
        var main = new HomesteadWear();
        main.setSlotCode("WEAPON");
        var off = new HomesteadWear();
        off.setSlotCode("OFF_HAND");
        when(wear.selectList(any())).thenReturn(List.of(main, off));
        return List.of(main, off);
    }

    @ParameterizedTest
    @CsvSource({"APPRENTICE_BOW,BOW", "AR_BOW_AIM_25,BOW", "AR_BOW_VOLLEY_25,BOW", "AR_MAUL_25,BLUNT",
            "AR_STAFF_WOOD_25,WOOD", "AR_STAFF_FIRE_25,FIRE", "AR_STAFF_METAL_25,METAL",
            "AR_STAFF_WATER_25,WATER", "AR_STAFF_EARTH_25,EARTH"})
    void twoHandedRoutesAndShieldsAreExclusiveInBothEquipOrders(String weapon, String attack) {
        var hands = emptyHands();
        readyForWeapons(piece(1L, "APPRENTICE_CROSSBOW", "COMMON", 0), piece(2L, "APPRENTICE_BASH", "COMMON", 0),
                piece(3L, weapon, "COMMON", 0));

        assertEquals("CROSSBOW", service.wear(USER, 1L, "MAIN_HAND", 1L, null, null).get("attackType"));
        service.wear(USER, 1L, "OFF_HAND", 2L, null, null);
        assertThrows(com.ihomy.common.BizException.class, () -> service.wear(USER, 1L, "WEAPON", 3L, null, null));
        assertEquals(1L, hands.getFirst().getGearId());
        assertEquals(2L, hands.getLast().getGearId());
        service.wear(USER, 1L, "OFF_HAND", null, null, null);
        assertThrows(com.ihomy.common.BizException.class, () -> service.wear(USER, 1L, "OFF_HAND", 3L, null, null));
        assertEquals(attack, service.wear(USER, 1L, "WEAPON", 3L, null, null).get("attackType"));
        assertThrows(com.ihomy.common.BizException.class, () -> service.wear(USER, 1L, "OFF_HAND", 2L, null, null));
        assertEquals(3L, hands.getFirst().getGearId());
        assertNull(hands.getLast().getGearId());
    }

    @ParameterizedTest
    @CsvSource({"AR_CROSSBOW_RAPID_25,CROSSBOW", "AR_CROSSBOW_CRIT_25,CROSSBOW", "AR_HAMMER_25,BLUNT"})
    void oneHandedBranchesKeepTheShieldUsable(String weapon, String attack) {
        var hands = emptyHands();
        readyForWeapons(piece(1L, weapon, "COMMON", 0), piece(2L, "APPRENTICE_BASH", "COMMON", 0));
        service.wear(USER, 1L, "WEAPON", 1L, null, null);
        service.wear(USER, 1L, "OFF_HAND", 2L, null, null);
        assertEquals("BASH", service.selectHand(USER, 1L, "OFF_HAND", null).get("attackType"));
        assertEquals(attack, service.selectHand(USER, 1L, "WEAPON", null).get("attackType"));
        assertEquals(1L, hands.getFirst().getGearId());
        assertEquals(2L, hands.getLast().getGearId());
    }

    private HomesteadGear readyForAimBow() {
        var chosen = piece(1L, "AR_BOW_AIM_25", "FINE", 20);
        readyForWeapons(chosen, piece(2L, "AR_BOW_AIM_25", "COMMON", 0), piece(3L, "AR_BOW_VOLLEY_25", "FINE", 20));
        stock(content.gear("AR_BOW_AIM_50").craft().materials());
        return chosen;
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void aimBowSkipsAnEquipmentTierButOnlyInheritsAnExplicitlySelectedPredecessor(boolean inherit) {
        readyForAimBow();
        service.craftGear(USER, 1L, "AR_BOW_AIM_50", false, 1, inherit ? List.of(1L) : null, false, null);
        var receipt = completedReceipt(finishServiceJob());
        assertEquals(1, receipt.done());
        assertFalse(receipt.stopped());
        verify(gears, times(inherit ? 1 : 0)).deleteById(1L);
        verify(gears, never()).deleteById(2L);
        verify(gears, never()).deleteById(3L);
        verify(gears).insert(argThat((HomesteadGear row) -> "AR_BOW_AIM_50".equals(row.getGearCode())
                && (inherit ? "FINE" : "COMMON").equals(row.getQuality())));
        verify(gears).updateById(argThat((HomesteadGear row) -> "AR_BOW_AIM_50".equals(row.getGearCode())
                && row.getEnhance() != null && row.getEnhance() == (inherit ? 14 : 0)));
    }

    @Test
    void aimBowRejectsOtherBranchesAndRechecksLocksWithoutReplacingTheChosenPiece() {
        var chosen = readyForAimBow();
        assertThrows(com.ihomy.common.BizException.class,
                () -> service.craftGear(USER, 1L, "AR_BOW_AIM_50", false, 1, List.of(3L), false, null));
        chosen.setLocked(1);
        assertThrows(com.ihomy.common.BizException.class,
                () -> service.craftGear(USER, 1L, "AR_BOW_AIM_50", false, 1, List.of(1L), false, null));
        chosen.setLocked(0);
        service.craftGear(USER, 1L, "AR_BOW_AIM_50", false, 1, List.of(1L), false, null);
        chosen.setLocked(1);
        long coins = player.getCoins();
        var receipt = completedReceipt(finishServiceJob());
        assertTrue(receipt.stopped());
        assertEquals("FEED", receipt.reason());
        assertEquals(0, receipt.done());
        assertEquals(coins, player.getCoins());
        verify(gears, never()).deleteById(1L);
        verify(gears, never()).deleteById(2L);
        verify(gears, never()).deleteById(3L);
        verify(gears, never()).insert(any(HomesteadGear.class));
    }

    @Test
    void heritageFeedKeepsTheChosenPieceAtSeventyPercentEnhanceAndQuality() {
        readyForHerbHat();
        when(gears.selectList(any())).thenReturn(List.of(
                piece(1L, "G_HEAD_COMMON_25", "FINE", 20), piece(2L, "G_HEAD_MELEE_25", "COMMON", 4)));
        service.craftGear(USER, 1L, "HERB_HAT", false, 1, List.of(1L), false, null);
        finishServiceJob();
        verify(gears).deleteById(1L);
        verify(gears, never()).deleteById(2L);
        verify(gears).insert(argThat((HomesteadGear row) -> "FINE".equals(row.getQuality())));
        verify(gears).updateById(argThat((HomesteadGear row) -> row.getEnhance() != null && row.getEnhance() == 14));
    }

    @Test
    void heritageFeedRejectsLockedWornOrUnfitPieces() {
        readyForHerbHat();
        var locked = piece(1L, "G_HEAD_COMMON_25", "COMMON", 0);
        locked.setLocked(1);
        when(gears.selectList(any())).thenReturn(List.of(locked));
        assertThrows(com.ihomy.common.BizException.class,
                () -> service.craftGear(USER, 1L, "HERB_HAT", false, 1, List.of(1L), false, null));

        var affixed = piece(2L, "G_HEAD_COMMON_25", "COMMON", 0);
        affixed.setAffixes("SPEED:FORAGE:100");
        when(gears.selectList(any())).thenReturn(List.of(affixed));
        assertThrows(com.ihomy.common.BizException.class,
                () -> service.craftGear(USER, 1L, "HERB_HAT", false, 1, List.of(2L), false, null));

        // 档位不对(本草帽是 T1)也不能当四阶的传承料
        when(gears.selectList(any())).thenReturn(List.of(piece(3L, "STRAW_HAT", "COMMON", 0)));
        assertThrows(com.ihomy.common.BizException.class,
                () -> service.craftGear(USER, 1L, "HERB_HAT", false, 1, List.of(3L), false, null));

        var worn = piece(4L, "G_HEAD_COMMON_25", "COMMON", 0);
        when(gears.selectList(any())).thenReturn(List.of(worn));
        var slot = new HomesteadWear();
        slot.setUserId(USER);
        slot.setSlotCode("HEAD");
        slot.setGearId(4L);
        when(wear.selectList(any())).thenReturn(List.of(slot));
        assertThrows(com.ihomy.common.BizException.class,
                () -> service.craftGear(USER, 1L, "HERB_HAT", false, 1, List.of(4L), false, null));
        verify(gears, never()).deleteById(any(Long.class));
    }

    @Test
    void heritageFeedRunsOutMidBatchAndStopsWithFeedReason() {
        var sewing = new HomesteadSkill();
        sewing.setSkillCode("SEWING");
        sewing.setLevel(45);
        when(skills.selectList(any())).thenReturn(List.of(sewing));
        player.setGearCraftTier(5);
        var materials = content.gear("HERB_HAT").craft().materials().stream().map(amount -> {
            HomesteadItem row = new HomesteadItem();
            row.setItemCode(amount.item());
            row.setQty(amount.qty() * 2);
            return row;
        }).toList();
        when(items.selectList(any())).thenReturn(new java.util.ArrayList<>(materials));
        when(gears.selectList(any())).thenReturn(List.of(piece(1L, "G_HEAD_COMMON_25", "COMMON", 0)));
        service.craftGear(USER, 1L, "HERB_HAT", false, 2, List.of(1L), false, null);
        var receipt = completedReceipt(finishServiceJob());
        assertEquals(1, receipt.done(), "材料够两件、传承料只有一件,第二件要停下");
        assertTrue(receipt.stopped());
        assertEquals("FEED", receipt.reason());
        verify(gears, times(1)).deleteById(1L);
    }

    @Test
    void quoteComparesTheActualChosenMaterialWithoutCreatingOrEquippingTheProduct() {
        var choice = new com.ihomy.dto.HomesteadCraftSelections(null, "JUJUBE_WOOD");
        var quote = service.quoteCraft(USER, 1L, "TRAIL_WOOD_B", false, false, choice);
        assertEquals(8, ((Number) quote.get("productPower")).intValue());
        assertEquals(78, ((Map<?, ?>) quote.get("productStats")).get("SKILL_DMG"));
        var previews = (List<?>) quote.get("comparisons");
        assertEquals(1, previews.size());
        var comparison = (Map<?, ?>) previews.getFirst();
        assertFalse(comparison.containsKey("gearId"));
        var after = (Map<?, ?>) comparison.get("after");
        assertEquals(quote.get("productPower"), after.get("power"));
        assertTrue(((List<?>) comparison.get("work")).stream().map(row -> (Map<?, ?>) row)
                .anyMatch(row -> "WOOD".equals(row.get("skill")) && "yieldBp".equals(row.get("key"))));
        verify(gears, never()).insert(any(HomesteadGear.class));
        verify(gears, never()).updateById(any(HomesteadGear.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {"SALVAGE", "FEED"})
    void queuedWorkRechecksTheAscensionBaseBeforeConsumingIt(String job) {
        readyForHerbHat();
        var base = piece(1L, "G_HEAD_COMMON_25", "COMMON", 0);
        when(gears.selectList(any())).thenReturn(List.of(base));
        boolean salvage = "SALVAGE".equals(job);
        if (salvage) service.dismantleGear(USER, 1L, 1L, false, null);
        else service.craftGear(USER, 1L, "HERB_HAT", false, 1, List.of(1L), false, null);

        // 旧存档的工作已指定这件装备，但结算前它又成为升品基底。
        long now = System.currentTimeMillis();
        var project = new HomesteadService.Project("ASCEND", "1", 1, now, now + DAY);
        player.setWorkshopProjects(new ObjectMapper().writeValueAsString(List.of(project)));
        long coins = player.getCoins();
        var receipt = completedReceipt(finishServiceJob());
        assertTrue(receipt.stopped());
        assertEquals(0, receipt.done());
        assertEquals(salvage ? "LOCKED" : "FEED", receipt.reason());
        assertEquals(coins, player.getCoins());
        assertThrows(com.ihomy.common.BizException.class,
                () -> service.craftGear(USER, 1L, "HERB_HAT", false, 1, List.of(1L), false, null));
        verify(gears, never()).deleteById(1L);
        verify(gears, never()).insert(any(HomesteadGear.class));
        finish(project);
        assertEquals("FINE", base.getQuality());
    }

    @Test
    void missingLegacyAscensionBaseDoesNotBlockOtherProjectsOrRepeatSettlement() {
        var kept = piece(2L, "STRAW_HAT", "COMMON", 0);
        when(gears.selectList(any())).thenReturn(List.of(kept));
        player.setWorkshopProjects(new ObjectMapper().writeValueAsString(List.of(
                new HomesteadService.Project("ASCEND", "1", 1, 1L, 2L),
                new HomesteadService.Project("ASCEND", "2", 1, 1L, 2L))));
        service.state(USER, 1L);
        service.state(USER, 1L);
        assertNull(player.getWorkshopProjects());
        assertEquals("FINE", kept.getQuality());
        assertEquals(1, kept.getRerollSeq());
        verify(gears).updateById(kept);
        verify(gears, never()).insert(any(HomesteadGear.class));
    }

    @Test
    void ascensionReturnsAllSocketedGemsFromTheTwoConsumedPieces() {
        var base = piece(51L, "G_HEAD_COMMON_25", "COMMON", 0);
        var first = piece(52L, "G_HEAD_COMMON_25", "COMMON", 0);
        var second = piece(53L, "G_HEAD_MELEE_25", "COMMON", 0);
        base.setGems("GEM_XP_T1");
        first.setGems("GEM_XP_T1");
        second.setGems("GEM_XP_T1");
        when(gears.selectList(any())).thenReturn(List.of(base, first, second));
        var stored = stock(List.of(com.ihomy.homestead.content.ActionDef.ItemAmount.of("WHETSTONE", 1000),
                com.ihomy.homestead.content.ActionDef.ItemAmount.of("GEM_XP_T1", 1)));
        service.ascendGear(USER, 1L, base.getId(), List.of(first.getId(), second.getId()), null);
        assertEquals(4L, stored.get(1).getQty());
        assertEquals("GEM_XP_T1", base.getGems());
        verify(gears).deleteById(52L);
        verify(gears).deleteById(53L);
    }

    @Test
    void ascensionConsumesTwoPadsAndProtectsTheBaseUntilFinished() {
        var gear = java.util.stream.LongStream.rangeClosed(1, 3).mapToObj(id -> {
            var row = new com.ihomy.entity.HomesteadGear();
            row.setId(id);
            row.setGearCode("STRAW_HAT");
            row.setQuality("COMMON");
            return row;
        }).toList();
        when(gears.selectList(any())).thenReturn(gear);
        stock(List.of(com.ihomy.homestead.content.ActionDef.ItemAmount.of("WHETSTONE", 75)));
        service.ascendGear(USER, 1L, 1L, List.of(2L, 3L), null);
        verify(gears).deleteById(2L);
        verify(gears).deleteById(3L);
        assertEquals("COMMON", gear.get(0).getQuality());
        assertThrows(com.ihomy.common.BizException.class, () -> service.dismantleGear(USER, 1L, 1L, false, null));
        assertThrows(com.ihomy.common.BizException.class, () -> service.sellGear(USER, 1L, 1L, null));
        verify(gears, never()).deleteById(1L);
        var work = currentProject();
        assertEquals(3 * DAY, work.finishAt() - work.startedAt());
        finish(work);
        assertEquals("FINE", gear.get(0).getQuality());
        assertEquals(1, gear.get(0).getRerollSeq());
    }

    @ParameterizedTest
    @CsvSource({"LUNCHBOX,COMMON,FINE,1,3", "WATER_SKIN,FINE,RARE,3,5", "LUNCHBOX,RARE,EPIC,5,7", "WATER_SKIN,EPIC,EPIC,7,0"})
    void carryAscensionKeepsTheBaseAndStopsAtTierSeven(String code, String quality, String resultQuality, int carryTier, int nextTier) {
        var pieces = java.util.stream.LongStream.rangeClosed(1, 3).mapToObj(id -> {
            var piece = new HomesteadGear();
            piece.setId(id);
            piece.setGearCode(code);
            piece.setQuality(quality);
            return piece;
        }).toList();
        when(gears.selectList(any())).thenReturn(pieces);
        var state = service.state(USER, 1L);
        var gearViews = (List<?>) state.get("gear");
        var base = (Map<?, ?>) gearViews.getFirst();
        assertEquals(1, base.get("tier"), "装备的材料阶位随蓝本固定");
        assertEquals(carryTier, base.get("carryTier"), "行囊的显示阶位随品质变化");
        if (nextTier == 0) {
            assertNull(base.get("ascendTier"));
            assertNull(base.get("ascendCost"));
            assertThrows(com.ihomy.common.BizException.class, () -> service.ascendGear(USER, 1L, 1L, List.of(2L, 3L), null));
            assertEquals(2_000_000L, player.getCoins());
            assertNull(player.getWorkshopProjects());
            verify(gears, never()).deleteById(any(Long.class));
            return;
        }

        assertEquals(nextTier, base.get("ascendTier"));
        var cost = (HomesteadService.WorkCost) base.get("ascendCost");
        assertEquals(Map.of(3, 3, 5, 10, 7, 28).get(nextTier), cost.days());
        if (nextTier == 7) {
            assertTrue(cost.materials().contains(ActionDef.ItemAmount.of("STAR_DUST", 1)));
            assertTrue(cost.materials().contains(ActionDef.ItemAmount.of("AGATE", 2)));
        }
        var materials = stock(cost.materials());
        service.ascendGear(USER, 1L, 1L, List.of(2L, 3L), null);
        verify(gears).deleteById(2L);
        verify(gears).deleteById(3L);
        assertEquals(2_000_000L - cost.coins(), player.getCoins());
        assertTrue(materials.stream().allMatch(row -> row.getQty() == 1L));
        assertEquals(quality, pieces.getFirst().getQuality());
        finish(currentProject());
        assertEquals(resultQuality, pieces.getFirst().getQuality());
        assertEquals("", pieces.getFirst().getAffixes());
    }

    @ParameterizedTest
    @CsvSource({"LUNCHBOX,COMMON", "WATER_SKIN,FINE", "LUNCHBOX,RARE"})
    void lowerCarryTiersRejectRerollEnhancementAndRepair(String code, String quality) {
        var piece = new HomesteadGear();
        piece.setId(1L);
        piece.setGearCode(code);
        piece.setQuality(quality);
        piece.setAffixes("SPEED:ALL:200");
        piece.setWornLevel(1);
        when(gears.selectList(any())).thenReturn(List.of(piece));

        var recipe = new java.util.ArrayList<>(content.enhance().level(0).materials());
        recipe.add(ActionDef.ItemAmount.of("PINE_RESIN", HomesteadConst.REROLL_RARE_QTY));
        recipe.add(ActionDef.ItemAmount.of("REPAIR_STONE", content.enhance().repairCost(1)));
        var materials = stock(recipe);
        var initialQuantities = materials.stream().map(HomesteadItem::getQty).toList();
        var gearViews = (List<?>) service.state(USER, 1L).get("gear");
        var row = (Map<?, ?>) gearViews.getFirst();
        assertEquals(List.of(), row.get("affixes"));

        assertThrows(com.ihomy.common.BizException.class, () -> service.rerollGear(USER, 1L, 1L, null));
        assertThrows(com.ihomy.common.BizException.class, () -> service.enhanceGear(USER, 1L, 1L, false, 0, List.of(), false, null));
        assertThrows(com.ihomy.common.BizException.class, () -> service.repairEnhance(USER, 1L, "GEAR", "1", null));
        assertEquals(2_000_000L, player.getCoins());
        assertEquals(initialQuantities, materials.stream().map(HomesteadItem::getQty).toList());
        assertNull(player.getServiceJob());
    }

    @ParameterizedTest
    @CsvSource({"LUNCHBOX,EPIC", "WATER_SKIN,LEGENDARY"})
    void highTierContainerChargesForItsCompletedEnhancementAndCanRepairWear(String code, String quality) {
        var piece = new HomesteadGear();
        piece.setId(11L);
        piece.setGearCode(code);
        piece.setQuality(quality);
        piece.setEnhance(0);
        piece.setAffixes("SPEED:ALL:200");
        when(gears.selectList(any())).thenReturn(List.of(piece));

        assertThrows(com.ihomy.common.BizException.class, () -> service.enhanceGear(USER, 1L, 11L, false, 0, List.of(), false, null));
        assertNull(player.getServiceJob());
        var step = content.enhance().level(0);
        var materials = stock(step.materials());
        long balance = player.getCoins();
        var state = service.enhanceGear(USER, 1L, 11L, false, 0, List.of(), false, null);
        var view = (Map<?, ?>) ((List<?>) state.get("gear")).getFirst();
        assertEquals(200, view.get("carryBonusBp"));
        assertEquals(220, view.get("nextCarryBonusBp"));
        assertEquals(List.of(), view.get("affixes"));
        long fee = ((Number) view.get("nextEnhanceCoins")).longValue();
        assertTrue(fee >= step.coins() && fee > 0);
        assertEquals(balance, player.getCoins());
        assertEquals(0, piece.getEnhance());

        var done = finishServiceJob();
        assertEquals("ENHANCE", completedReceipt(done).kind());
        assertEquals(1, piece.getEnhance());
        assertEquals(balance - fee, player.getCoins());
        assertTrue(materials.stream().allMatch(row -> row.getQty() == 1L));
        var enhanced = (Map<?, ?>) ((List<?>) done.get("gear")).getFirst();
        assertEquals(220, enhanced.get("carryBonusBp"));

        piece.setWornLevel(1);
        piece.setEnhance(0);
        int cost = content.enhance().repairCost(1);
        assertThrows(com.ihomy.common.BizException.class, () -> service.repairEnhance(USER, 1L, "GEAR", "11", null));
        var stones = stock(List.of(ActionDef.ItemAmount.of("REPAIR_STONE", cost))).getFirst();
        var repaired = service.repairEnhance(USER, 1L, "GEAR", "11", null);
        assertEquals(1L, stones.getQty());
        assertEquals(1, piece.getEnhance());
        assertEquals(0, piece.getWornLevel());
        assertEquals(220, ((Map<?, ?>) ((List<?>) repaired.get("gear")).getFirst()).get("carryBonusBp"));
        assertThrows(com.ihomy.common.BizException.class, () -> service.repairEnhance(USER, 1L, "GEAR", "11", null));
        assertEquals(1L, stones.getQty());
    }

    @Test
    void taskGearAscendsWithoutPadsAndRefusesPadMaterial() {
        var badge = new com.ihomy.entity.HomesteadGear();
        badge.setId(9L);
        badge.setGearCode("TASK_BADGE");
        badge.setQuality("COMMON");
        when(gears.selectList(any())).thenReturn(List.of(badge));
        var materials = stock(List.of(com.ihomy.homestead.content.ActionDef.ItemAmount.of("WHETSTONE", 75),
                com.ihomy.homestead.content.ActionDef.ItemAmount.of(QuestDef.TASK_CRYSTAL, 2)));
        var stones = materials.getFirst();
        var crystals = materials.getLast();
        crystals.setQty(1L);
        assertThrows(com.ihomy.common.BizException.class, () -> service.ascendGear(USER, 1L, 9L, List.of(), null));
        assertEquals(2000000L, player.getCoins());
        assertEquals(76L, stones.getQty());
        assertEquals(1L, crystals.getQty());
        assertNull(player.getWorkshopProjects());
        crystals.setQty(3L);
        service.ascendGear(USER, 1L, 9L, List.of(), null);
        var work = currentProject();
        assertEquals("ASCEND", work.kind());
        assertEquals(3 * DAY, work.finishAt() - work.startedAt());
        assertEquals(2000000L - 337L, player.getCoins());
        assertEquals(1L, stones.getQty());
        assertEquals(1L, crystals.getQty());
        finish(work);
        assertEquals(1L, crystals.getQty());
        assertEquals("FINE", badge.getQuality());
        assertThrows(com.ihomy.common.BizException.class,
                () -> service.ascendGear(USER, 1L, 9L, List.of(2L, 3L), null), "任务装备升阶不用垫子");
        service.refineGear(USER, 1L, 9L, null);
        assertEquals(0L, crystals.getQty());
        assertEquals(1L, stones.getQty());
        assertEquals(2000000L - 337L, player.getCoins());
        assertNotNull(badge.getRefine());
        assertThrows(com.ihomy.common.BizException.class, () -> service.refineGear(USER, 1L, 9L, null));
    }

    @Test
    void offlineProductionUsesEachCompletedLevelForItsOwnInterval() {
        long finish = Instant.now().minusSeconds(1800).toEpochMilli();
        long start = finish - 1800000;
        site.setLevel(0);
        site.setConstructionAt(start - DAY);
        site.setFinishAt(finish);
        var wood = new HomesteadSkill();
        wood.setSkillCode("WOOD");
        wood.setLevel(150);
        wood.setXp(0L);
        when(skills.selectList(any())).thenReturn(List.of(wood));
        player.setActionCode("G2_WOOD_T1_A");
        player.setLastSettleAt(LocalDateTime.ofInstant(Instant.ofEpochMilli(start), ZoneId.systemDefault()));
        var result = service.state(USER, 1L);
        long end = player.getLastSettleAt().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        long before = HomesteadEngine.msPerItem(3000, 150, 0, 1, false);
        long after = HomesteadEngine.msPerItem(3000, 150, 250, 1, false);
        long carriedProgress = (finish - start) % before * after / before;
        long expected = (finish - start) / before + (carriedProgress + end - finish) / after;
        assertEquals(expected, player.getTotalActions());
        assertEquals(expected, ((Map<?, ?>)result.get("offline")).get("completions"));
        assertEquals(1, site.getLevel());
    }

    @Test
    void aNewGranaryDoesNotRestoreTimeAlreadyLostBeforeItFinished() {
        long finish = Instant.now().minusSeconds(1800).toEpochMilli();
        site.setBuildingCode("GRANARY");
        site.setLevel(0);
        site.setConstructionAt(finish - DAY);
        site.setFinishAt(finish);
        var wood = new HomesteadSkill();
        wood.setSkillCode("WOOD");
        wood.setLevel(150);
        wood.setXp(0L);
        when(skills.selectList(any())).thenReturn(List.of(wood));
        player.setActionCode("G2_WOOD_M140");
        player.setLastSettleAt(LocalDateTime.ofInstant(Instant.ofEpochMilli(finish - 5 * DAY), ZoneId.systemDefault()));
        var result = service.state(USER, 1L);
        long end = player.getLastSettleAt().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        var summary = (Map<?, ?>) result.get("offline");
        assertEquals(DAY + end - finish, summary.get("elapsedMs"));
        assertEquals(true, summary.get("capped"));
        assertEquals(26, ((Map<?, ?>) result.get("bonus")).get("capHours"));
    }
}
