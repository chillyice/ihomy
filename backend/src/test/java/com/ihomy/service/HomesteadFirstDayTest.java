package com.ihomy.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.ihomy.common.BizException;
import com.ihomy.dto.HomesteadWildDTO;
import com.ihomy.dto.HomesteadRiverDTO;
import com.ihomy.dto.HomesteadTrailDTO;
import com.ihomy.entity.*;
import com.ihomy.homestead.content.HomesteadContent;
import com.ihomy.mapper.*;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 只模拟数据库与时钟。从首次建号到首胜、修船坞和巡山图样制作，全程使用内容表配方和正常结算。 */
class HomesteadFirstDayTest {
    private static final long USER = 119L;
    private static final long FAMILY = 1L;
    private final ObjectMapper json = new ObjectMapper();
    private final HomesteadPlayerMapper players = mock(HomesteadPlayerMapper.class);
    private final HomesteadItemMapper items = mock(HomesteadItemMapper.class);
    private final HomesteadSkillMapper skills = mock(HomesteadSkillMapper.class);
    private final HomesteadToolMapper tools = mock(HomesteadToolMapper.class);
    private final HomesteadWearMapper wear = mock(HomesteadWearMapper.class);
    private final HomesteadBuildingMapper buildings = mock(HomesteadBuildingMapper.class);
    private final HomesteadQuestMetaMapper meta = mock(HomesteadQuestMetaMapper.class);
    private final HomesteadGearMapper gear = mock(HomesteadGearMapper.class);
    private final HomesteadRareStatMapper counters = mock(HomesteadRareStatMapper.class);
    private final HomesteadService service = new HomesteadService(new HomesteadContent(), players, skills, items,
            tools, gear, wear, buildings, mock(HomesteadBuffMapper.class),
            mock(HomesteadLoadoutMapper.class), mock(HomesteadExpeditionMapper.class), counters,
            mock(HomesteadEnhanceStatMapper.class), mock(HomesteadCarryMapper.class), mock(HomesteadQuestStateMapper.class),
            meta, mock(HomesteadQuestExchangeMapper.class), mock(HomesteadApprenticeMapper.class),
            mock(HomesteadWeeklyMapper.class), mock(StringRedisTemplate.class), mock(PointsService.class), json);
    private HomesteadPlayer player;
    private final HomesteadPlayerMapper.SettlementRows rows = new HomesteadPlayerMapper.SettlementRows(
            track(skills, HomesteadSkill.class), track(items, HomesteadItem.class), track(tools, HomesteadTool.class),
            track(wear, HomesteadWear.class), track(buildings, HomesteadBuilding.class), List.of(), List.of(),
            List.of(), List.of(), track(meta, HomesteadQuestMeta.class), List.of(), track(counters, HomesteadRareStat.class));

    private <T> List<T> track(BaseMapper<T> mapper, Class<T> type) {
        List<T> saved = new ArrayList<>();
        when(mapper.insert(any(type))).thenAnswer(call -> {
            saved.add(call.getArgument(0));
            return 1;
        });
        return saved;
    }

    private long count(String code) {
        return rows.items().stream().filter(item -> code.equals(item.getItemCode())).mapToLong(HomesteadItem::getQty).sum();
    }

    private void stock(String code, long qty) {
        rows.items().removeIf(item -> code.equals(item.getItemCode()));
        var item = new HomesteadItem();
        item.setUserId(USER);
        item.setItemCode(code);
        item.setQty(qty);
        rows.items().add(item);
    }

    private void work(String code, int runs) {
        service.startAction(USER, FAMILY, code, runs, null);
        player.setLastSettleAt(LocalDateTime.now().minusMinutes(10));
        service.state(USER, FAMILY);
        assertNull(player.getActionCode(), code);
    }

    private void completeCraft() {
        HomesteadService.ServiceSlot slot = json.readValue(player.getServiceJob(), HomesteadService.ServiceSlot.class);
        var job = slot.job();
        var earlier = new HomesteadService.ServiceJob(job.id(), job.kind(), job.target(), job.qty(), job.done(), job.perMs(),
                job.startedAt() - 3_600_000, job.finishAt() - 3_600_000, job.extra(), job.summary(), job.runs());
        player.setServiceJob(json.writeValueAsString(new HomesteadService.ServiceSlot(earlier, slot.last())));
        player.setLastSettleAt(LocalDateTime.now().minusHours(1));
        service.state(USER, FAMILY);
        assertNull(json.readValue(player.getServiceJob(), HomesteadService.ServiceSlot.class).job());
    }

    private final List<HomesteadGear> equipment = new ArrayList<>();

    @BeforeEach
    void setUp() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), HomesteadWear.class);
        when(players.selectByUserForUpdate(USER)).thenAnswer(call -> player);
        when(players.insertPlayerIfAbsent(any())).thenAnswer(call -> {
            player = call.getArgument(0);
            return 1;
        });
        when(players.settlementRows(eq(USER), any())).thenReturn(rows);
        when(gear.selectList(any())).thenAnswer(call -> new ArrayList<>(equipment));
        when(gear.insert(any(HomesteadGear.class))).thenAnswer(call -> {
            HomesteadGear row = call.getArgument(0);
            row.setId(equipment.size() + 1L);
            equipment.add(row);
            return 1;
        });
        // 战利品走批量入包，下一次读档要从仓库取回兔毛与掉落秘籍。
        when(items.addDungeonLoot(eq(USER), anyMap(), anyLong())).thenAnswer(call -> {
            Map<String, Long> loot = call.getArgument(1);
            loot.forEach((code, amount) -> {
                var item = new HomesteadItem();
                item.setUserId(USER);
                item.setItemCode(code);
                item.setQty(amount);
                rows.items().add(item);
            });
            return loot.size();
        });
        service.state(USER, FAMILY);
    }

    @Test
    @SuppressWarnings("unchecked")
    void catalogShowsOnlyEligibleDungeonPatternPoolsAndUsesOriginalRewardTiers() {
        var rates = (Map<String, Object>) service.contentView().get("findRates");
        var clear = (Map<String, Map<String, Integer>>) rates.get("clear");
        assertFalse(clear.containsKey("HUNT_1"));
        assertFalse(clear.containsKey("HUNT_1_DEEP"));
        assertEquals(15_000, clear.get("HUNT_4").get("NORMAL"));
        assertEquals(21_000, clear.get("HUNT_4").get("HARD"));
        assertEquals(40_000, clear.get("HUNT_7_DEEP").get("NIGHTMARE"));
        var book = (List<Map<String, Object>>) service.blueprints(USER, FAMILY).get("blueprints");
        var tide = book.stream().filter(row -> "REWARD:TIDE_AMULET".equals(row.get("source"))).findFirst().orElseThrow();
        assertEquals(9, tide.get("rewardTier"));
        assertEquals(0, ((Map<?, ?>) service.state(USER, FAMILY).get("campaign")).get("foldProgress"));
    }

    @Test
    void treasuryAndFoodAreChargedOnceEvenWhenTheFirstTrekStopIsReplayed() {
        var request = new HomesteadWildDTO(0, 0L, "TREK", "0", "GALE", "A", false);
        player.setCoins(20L);
        assertThrows(BizException.class, () -> service.visitWild(USER, FAMILY, request, null));
        rows.meta().getFirst().setUpgrades(json.writeValueAsString(Map.of("WILD_0_A_CLEAR", 1)));
        assertThrows(BizException.class, () -> service.visitWild(USER, FAMILY, request, null));
        assertEquals(20L, player.getCoins());
        var meal = new HomesteadItem();
        meal.setUserId(USER);
        meal.setItemCode("P2_FOOD_T1_1");
        meal.setQty(3L);
        rows.items().add(meal);
        var report = service.visitWild(USER, FAMILY, request, null).get("battleReport");
        assertNotNull(report);
        assertEquals(18L, player.getCoins());
        assertEquals(2L, count("P2_FOOD_T1_1"));
        assertEquals(report, service.visitWild(USER, FAMILY, request, null).get("battleReport"));
        assertEquals(18L, player.getCoins());
        assertEquals(2L, count("P2_FOOD_T1_1"));
        var ordinary = new HomesteadWildDTO(0, 0L, "FIGHT", "0", "GALE", "A", false);
        assertNull(service.visitWild(USER, FAMILY, ordinary, null).get("battleReport"));
    }

    @Test
    void marketBonusRollsOnEachSale() {
        var yard = new HomesteadBuilding();
        yard.setUserId(USER);
        yard.setBuildingCode("DRYING_YARD");
        yard.setLevel(1);
        rows.buildings().add(yard);
        work("G2_WOOD_T1_B", 4);
        player.setMarketDate(java.time.LocalDate.now(java.time.ZoneId.of("Asia/Shanghai")));
        player.setMarketUsed(60);
        long before = player.getCoins();
        for (int i = 0; i < 3; i++) {
            var sale = service.sell(USER, FAMILY, "MULBERRY_BRANCH", 8, null, false, null);
            assertEquals(0L, ((Map<?, ?>) sale.get("bonus")).get("sellCarryBp"));
            long paid = player.getCoins() - before;
            assertTrue(paid == 24 || paid == 25);
            assertEquals(paid, sale.get("saleCoins"));
            assertFalse(sale.containsKey("workCoins"));
            assertEquals(paid - 24, sale.getOrDefault("saleExtra", 0L));
            before = player.getCoins();
        }
    }

    @Test
    void startingOneRunAtATimeKeepsTheSameDrawsAsAnOfflineBatch() {
        var batch = new HomesteadFirstDayTest();
        batch.setUp();
        String scene = "G2_WOOD_T1_ALL";
        batch.work(scene, 24);
        for (int i = 0; i < 24; i++) work(scene, 1);
        for (String item : List.of("SMALL_TIMBER", "PINE_TWIG", "MULBERRY_BRANCH")) {
            assertTrue(count(item) > 0, item);
            assertEquals(batch.count(item), count(item), item);
        }
        assertEquals(batch.count("ESSENCE_WOOD"), count("ESSENCE_WOOD"));
        assertEquals(24L, player.getTotalActions());
        assertEquals(0L, player.getActionSeq());
        assertEquals(0L, player.getActionProgressMs());
    }

    @Test
    void tripsAreLockedUntilEveryTradeIsReadyAndStayOpenAfterUnlock() {
        rows.meta().getFirst().setUpgrades("{\"TRAIL_VERSION\":1,\"TRAIL_BOOK_CHAPTER_HUNT_RABBIT\":1,\"WILD_REV\":1,\"WILD_SCOUT_0\":1}");
        assertThrows(BizException.class, () -> service.trail(USER, FAMILY));
        assertThrows(BizException.class, () -> service.wild(USER, FAMILY));
        assertThrows(BizException.class, () -> service.river(USER, FAMILY));
        rows.skills().forEach(row -> row.setLevel(13));
        var last = rows.skills().stream().filter(row -> "SMITH".equals(row.getSkillCode())).findFirst().orElseThrow();
        last.setLevel(12);
        assertThrows(BizException.class, () -> service.river(USER, FAMILY));
        last.setLevel(13);
        var gates = (Map<?, ?>) service.state(USER, FAMILY).get("expansions");
        assertEquals(13, ((Map<?, ?>) gates.get("RIVER")).get("need"));
        assertEquals(true, ((Map<?, ?>) gates.get("RIVER")).get("open"));
        last.setLevel(1);
        assertNotNull(service.river(USER, FAMILY));
    }

    @Test
    void fromEmptySaveToFirstTrailCraft() {
        assertEquals(0, player.getCoins());
        assertTrue(rows.items().isEmpty());

        // 按引导逐项补缺，取最低产量仍能制斧、卖桑枝筹钱。
        work("G2_WOOD_T1_MAIN", 5);
        work("G2_WOOD_T1_A", 2);
        work("G2_WOOD_T1_B", 3);
        assertTrue(count("SMALL_TIMBER") >= 20 && count("PINE_TWIG") >= 10);
        assertTrue(count("MULBERRY_BRANCH") >= 20);
        service.sell(USER, FAMILY, "MULBERRY_BRANCH", 20, null, false, null);
        long earned = player.getCoins();
        assertTrue(earned >= 60);

        var quote = service.quoteCraft(USER, FAMILY, "T_WOOD", true, false, null);
        assertEquals(true, quote.get("ready"));
        assertEquals(true, quote.get("unlocked"));
        service.craftTool(USER, FAMILY, "T_WOOD", 0, false, false, null);
        completeCraft();
        assertEquals(earned - 60, player.getCoins());
        assertTrue(rows.tools().stream().anyMatch(row -> "T_WOOD".equals(row.getToolCode()) && row.getTier() == 1));
        service.wear(USER, FAMILY, null, null, "T_WOOD", null);
        assertTrue(rows.wear().stream().anyMatch(row -> "T_WOOD".equals(row.getToolCode())));

        // 装斧后按单采保底数量补到 40 松枝，再卖 16 根桑枝筹 48 铜板。
        work("G2_WOOD_T1_A", 5);
        work("G2_WOOD_T1_B", 2);
        service.sell(USER, FAMILY, "MULBERRY_BRANCH", 16, null, false, null);
        long coins = player.getCoins();
        assertTrue(coins >= 48);
        // V18.74 起伐木场首级另收小径原木、松枝与引火炊具包，这里补齐材料后继续走后续流程。
        stock("PINE_TWIG", 80);
        stock("SMALL_TIMBER", 1500);
        stock("P2_WOOD_T1_FIELD_ITEM", 75);
        service.upgradeBuilding(USER, FAMILY, "LUMBER_YARD", 0, false, null);
        assertEquals(coins - 48, player.getCoins());
        var yard = rows.buildings().stream().filter(row -> "LUMBER_YARD".equals(row.getBuildingCode())).findFirst().orElseThrow();
        assertTrue(yard.getFinishAt() > 0);
        // 开工不占工作位，不需要等待一天完工再做饭。
        work("G2_FARM_T1_MAIN", 1);
        work("G2_FARM_T1_K", 1);
        work("P2_FOOD_T1_PREP", 1);
        work("P2_FOOD_T1_FINISH_1", 1);
        assertTrue(count("P2_FOOD_T1_1") >= 3);

        // 固定测试存档的前两轮分别覆盖未命中和命中，首胜与交料都不保证掉落。
        long before = player.getCoins();
        service.challenge(USER, FAMILY, "HUNT_1", "HUNT_RABBIT", 0L, "NORMAL", 0, null);
        assertEquals(before, player.getCoins());
        assertEquals(1L, player.getTotalWins());
        assertEquals(0, count("BOOK_COMMON_STRIKE"));

        // 补齐游历前置条件，再继续核对库存、图样及战斗结算。
        var meta = rows.meta().getFirst();
        var upgrades = (tools.jackson.databind.node.ObjectNode) json.readTree(meta.getUpgrades());
        meta.setUpgrades(json.writeValueAsString(upgrades.put("OPEN_TRAIL", 1).put("OPEN_RIVER", 1)));
        // 按新的一期工料备货，回赠四根原木，正好可用于交信。
        if (count("SMALL_TIMBER") < 72) work("G2_WOOD_T1_MAIN", (int) Math.ceil((72 - count("SMALL_TIMBER")) / 4.0));
        if (count("PINE_TWIG") < 24) work("G2_WOOD_T1_A", 6);
        var river = service.river(USER, FAMILY);
        var repair = service.visitRiver(USER, FAMILY, new HomesteadRiverDTO((Integer) river.get("version"),
                (Integer) river.get("day"), "QUAY_RESTORE", "WOOD", 1), null);
        assertNotNull(repair.get("riverReceipt"));
        var trail = service.trail(USER, FAMILY);
        var claim = service.visitTrail(USER, FAMILY, new HomesteadTrailDTO((Integer) trail.get("version"),
                "TRAIL_CLAIM", "WOOD", 1), null);
        assertNotNull(claim.get("trailReceipt"));
        assertNull(((com.ihomy.homestead.core.HomesteadTrailBook.Prize) claim.get("trailReceipt")).blueprint());
        assertEquals(1, claim.get("trailDelivered"));
        var campaign = (Map<?, ?>) claim.get("campaign");
        assertEquals(List.of("BP_TRAIL_WOOD_A"), ((Map<?, ?>) campaign.get("trailPatterns")).get("HUNT_RABBIT"));
        long timber = count("SMALL_TIMBER");
        // 修街与交信跨过休息时段。首战后仅余的气血不够再打一轮。
        var journal = com.ihomy.homestead.core.HomesteadCampaign.read(player.getCombatJournal());
        journal.vitals = new com.ihomy.homestead.core.HomesteadVitals(journal.vitals.hp(),
                System.currentTimeMillis() - 3 * 60 * 60_000L, 0L);
        player.setCombatJournal(journal.write());
        var retry = service.challenge(USER, FAMILY, "HUNT_1", "HUNT_RABBIT", 1L, "NORMAL", 0, null);
        assertEquals(2L, player.getTotalWins());
        assertTrue(player.getCraftBlueprints().contains("BP_TRAIL_WOOD_A"));
        assertEquals(1L, count("BOOK_COMMON_STRIKE"));
        assertEquals(timber, count("SMALL_TIMBER"));
        assertTrue(((Map<?, ?>) ((Map<?, ?>) retry.get("campaign")).get("trailPatterns")).isEmpty());
        assertEquals(retry.get("battleReport"),
                service.challenge(USER, FAMILY, "HUNT_1", "HUNT_RABBIT", 1L, "NORMAL", 0, null).get("battleReport"));
        assertEquals(1L, count("BOOK_COMMON_STRIKE"));
        service.learnCombatSkill(USER, FAMILY, "COMMON_STRIKE", null);
        service.saveCombatSlots(USER, FAMILY, null, List.of("COMMON_STRIKE"), null);
        // 用第一章送的出行用品，单采一轮亚麻，卖桑枝筹齐 15 铜板。
        if (count("SMALL_TIMBER") < 3) work("G2_WOOD_T1_MAIN", 2);
        work("G2_FORAGE_T1_F", 1);
        work("G2_WOOD_T1_B", 3);
        service.sell(USER, FAMILY, "MULBERRY_BRANCH", 5, null, false, null);
        service.craftGear(USER, FAMILY, "TRAIL_WOOD_A", false, 1, List.of(), false, null);
        completeCraft();
        assertEquals("TRAIL_WOOD_A", equipment.getFirst().getGearCode());
        service.wear(USER, FAMILY, "WRIST", equipment.getFirst().getId(), null, null);
        assertTrue(rows.wear().stream().anyMatch(row -> equipment.getFirst().getId().equals(row.getGearId())));
    }
}
