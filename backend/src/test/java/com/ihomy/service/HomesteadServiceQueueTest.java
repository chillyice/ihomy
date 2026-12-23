package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.dto.HomesteadQueuePlanDTO;
import com.ihomy.dto.HomesteadQueuePlanDTO.Step;
import com.ihomy.entity.HomesteadItem;
import com.ihomy.entity.HomesteadPlayer;
import com.ihomy.entity.HomesteadSkill;
import com.ihomy.entity.HomesteadTool;
import com.ihomy.homestead.HomesteadConst;
import com.ihomy.homestead.content.HomesteadContent;
import com.ihomy.homestead.core.HomesteadCampaign;
import com.ihomy.homestead.core.HomesteadQueueSupply;
import com.ihomy.mapper.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * 技能动作队列:开工按次数收尾、加入队列守格数、铜板扩容、材料断掉时换下一件。
 * 只走 mock 装配,不依赖 Spring 上下文;时间用回拨 lastSettleAt 模拟离线。
 */
class HomesteadServiceQueueTest {
    private static final long USER = 7L;
    private static final long DAY = java.time.Duration.ofDays(1).toMillis();
    private final HomesteadContent content = new HomesteadContent();
    private final HomesteadPlayerMapper players = mock(HomesteadPlayerMapper.class);
    private final HomesteadItemMapper items = mock(HomesteadItemMapper.class);
    private final HomesteadSkillMapper skills = mock(HomesteadSkillMapper.class);
    private final HomesteadToolMapper tools = mock(HomesteadToolMapper.class);
    private final HomesteadGearMapper gears = mock(HomesteadGearMapper.class);
    private final HomesteadWearMapper wear = mock(HomesteadWearMapper.class);
    private final HomesteadLoadoutMapper outfits = mock(HomesteadLoadoutMapper.class);
    private final HomesteadRareStatMapper rareStats = mock(HomesteadRareStatMapper.class);
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final HomesteadService service = new HomesteadService(content, players, skills, items,
            tools, gears, wear, mock(HomesteadBuildingMapper.class),
            mock(HomesteadBuffMapper.class), outfits, mock(HomesteadExpeditionMapper.class),
            rareStats, mock(HomesteadEnhanceStatMapper.class), mock(HomesteadCarryMapper.class),
            mock(HomesteadQuestStateMapper.class), mock(HomesteadQuestMetaMapper.class), mock(HomesteadQuestExchangeMapper.class),
            mock(HomesteadApprenticeMapper.class), mock(HomesteadWeeklyMapper.class), redis, mock(PointsService.class), new ObjectMapper());
    private final HomesteadPlayer player = new HomesteadPlayer();

    @BeforeEach
    void loadPlayer() {
        player.setUserId(USER);
        player.setLastSettleAt(LocalDateTime.now());
        player.setCoins(2000000L);
        when(players.selectByUserForUpdate(USER)).thenReturn(player);
        when(players.settlementRows(eq(USER), any())).thenAnswer(call -> new HomesteadPlayerMapper.SettlementRows(
                skills.selectList(null), items.selectList(null), tools.selectList(null), wear.selectList(null),
                List.of(), List.of(), outfits.selectList(null), List.of(), List.of(),
                List.of(), List.of(), rareStats.selectList(null)));
    }

    @Test
    void sceneReceiptOnlyReportsFreshSkillXp() {
        service.startAction(USER, 1L, "G2_WOOD_T1_A", 1, null);
        rewind(10_000);
        var state = service.state(USER, 1L);
        var earned = (Map<?, ?>) state.get("workSkillXp");
        assertTrue(((Number) earned.get("WOOD")).longValue() > 0);
        assertFalse(service.state(USER, 1L).containsKey("workSkillXp"));
    }

    @Test
    void craftingProgressAndWeeklyCountExecutionsWhileEfficiencyAddsShares() {
        var craft = new HomesteadSkill();
        craft.setSkillCode("CRAFT");
        craft.setLevel(76);
        var material = new HomesteadItem();
        material.setItemCode("SMALL_TIMBER");
        material.setQty(150L);
        when(skills.selectList(any())).thenReturn(List.of(craft));
        when(items.selectList(any())).thenReturn(List.of(material));
        service.startAction(USER, 1L, "SAW_PLANK", 7, null);
        rewind(60_000);
        var state = service.state(USER, 1L);
        var gains = (Map<?, ?>) state.get("workGains");
        long shares = (150L - material.getQty()) / 2L;
        assertTrue(shares >= 7L && shares <= 14L, "7 次执行、7500bp 熟练级差：每次保底 1 份，最多 2 份");
        assertEquals(2L * shares, gains.get("WOOD_PLANK"), "按份额放大产出");
        assertNull(player.getActionCode());
        assertEquals(7, weeklySkill(state, "CRAFT").get("progress"), "周常只记 7 次自然执行");
        assertEquals(7L, player.getTotalActions());
    }

    @Test
    void materialPlannerKnowsGuaranteedGatheringAndWeeklyNeverPromisesUnusableXp() {
        var wood = new HomesteadSkill();
        wood.setSkillCode("WOOD");
        wood.setLevel(content.maxLevel());
        var forage = new HomesteadSkill();
        forage.setSkillCode("FORAGE");
        forage.setLevel(content.maxLevel());
        var farm = new HomesteadSkill();
        farm.setSkillCode("FARM");
        farm.setLevel(content.maxLevel() - 1);
        farm.setXp(content.xpForNextLevel(farm.getLevel()) - 17L);
        var craft = new HomesteadSkill();
        craft.setSkillCode("CRAFT");
        craft.setLevel(content.maxLevel());
        when(skills.selectList(any())).thenReturn(List.of(wood, forage, farm, craft));
        var state = service.state(USER, 1L);
        var skillsView = (List<?>) state.get("skills");
        var woodView = (Map<?, ?>) skillsView.stream().filter(r -> "WOOD".equals(((Map<?, ?>) r).get("code")))
                .findFirst().orElseThrow();
        var counts = (Map<?, ?>) woodView.get("gatherMinimumRuns");
        assertEquals(2, counts.get(13));
        assertNull(counts.get(75));
        var craftView = (Map<?, ?>) skillsView.stream().filter(r -> "CRAFT".equals(((Map<?, ?>) r).get("code")))
                .findFirst().orElseThrow();
        var craftCounts = (Map<?, ?>) craftView.get("gatherMinimumRuns");
        var craftAction = content.action("SAW_PLANK");
        assertEquals(2, craftCounts.get(craftAction.level()), "加工动作同样提供保底份额备料口径");
        assertEquals(0, weeklySkill(state, "FORAGE").get("xp"));
        assertEquals(17, weeklySkill(state, "FARM").get("xp"));
    }

    private static Map<?, ?> weeklySkill(Map<String, Object> state, String skill) {
        var rows = (List<?>) ((Map<?, ?>) state.get("weekly")).get("rows");
        return (Map<?, ?>) rows.stream().filter(r -> skill.equals(((Map<?, ?>) r).get("skill")))
                .findFirst().orElseThrow();
    }

    @Test
    void startingWithTimesRunsThatManyThenFreesTheWorkSlot() {
        service.startAction(USER, 1L, "G2_WOOD_T1_A", 3, null);
        assertEquals("G2_WOOD_T1_A", player.getActionCode());
        assertEquals(1, queue().size());
        assertEquals(3, queue().get(0).times(), "输入框的次数要落在队头");

        // 3 秒一件,10 秒窗口只该做满 3 件就收
        rewind(10_000);
        var finished = service.state(USER, 1L);
        var gained = (Map<?, ?>) finished.get("workGains");
        long count = (long) gained.get("PINE_TWIG");
        assertTrue(count >= 24 && count <= 48, "最后一轮收工时仍要显示本次三次采集的总收获");
        assertFalse(service.state(USER, 1L).containsKey("workGains"), "重新读档不能重复显示");
        assertNull(player.getActionCode(), "做满次数后工作位空出来");
        assertNull(player.getActionQueue(), "队列空了要写 NULL");
    }

    @Test
    void editingAnEndlessJobKeepsItsProgressAndReleasesTheNextJob() {
        service.startAction(USER, 1L, "G2_WOOD_T1_A", 0, null);
        service.enqueueAction(USER, 1L, "G2_FISHING_T1_MAIN", 5, null);
        var current = queue().getFirst();
        var next = queue().getLast();
        rewind(4_000);
        var res = service.changeQueueTimes(USER, 1L, 0, current.entryId(), 1, null);
        var rows = queue();
        assertEquals(1, rows.getFirst().done());
        assertEquals(2, rows.getFirst().times(), "剩余一次包含正在做的那一次");
        assertEquals(current.entryId(), rows.getFirst().entryId());
        var display = (List<?>) ((Map<?, ?>) res.get("player")).get("queue");
        assertEquals(current.entryId(), ((Map<?, ?>) display.getFirst()).get("entryId"));
        rewind(2_300);
        service.state(USER, 1L);
        assertEquals(1, queue().size(), "上次留下的一秒应计入剩余工作");
        assertEquals(next.entryId(), queue().getFirst().entryId());
    }

    @Test
    void editsFollowTheSelectedJobEvenWhenNamesMatch() {
        service.startAction(USER, 1L, "G2_WOOD_T1_A", 5, null);
        service.enqueueAction(USER, 1L, "G2_WOOD_T1_A", 5, null);
        var first = queue().getFirst();
        var second = queue().getLast();
        assertNotEquals(first.entryId(), second.entryId());
        service.changeQueueTimes(USER, 1L, 1, second.entryId(), 0, null);
        assertEquals(5, queue().getFirst().times());
        assertEquals(0, queue().getLast().times());
        service.moveQueue(USER, 1L, 1, 0, second.entryId(), null);
        assertEquals(second.entryId(), queue().getFirst().entryId());
        var stale = service.changeQueueTimes(USER, 1L, 1, second.entryId(), 2, null);
        assertEquals(true, stale.get("queueChanged"));
        assertEquals(5, queue().getLast().times());
        assertEquals(true, service.moveQueue(USER, 1L, 0, 1, first.entryId(), null).get("queueChanged"));
        assertEquals(second.entryId(), queue().getFirst().entryId());
    }

    @Test
    void startingTheSameActionAgainCountsFromNow() {
        service.startAction(USER, 1L, "G2_WOOD_T1_A", 0, null);
        var id = queue().getFirst().entryId();
        rewind(10_000);
        service.startAction(USER, 1L, "G2_WOOD_T1_A", 2, null);
        var head = queue().getFirst();
        assertEquals(3, head.done());
        assertEquals(5, head.times());
        assertEquals(id, head.entryId());
    }

    @Test
    void staleRemovalReturnsSettlementInsteadOfCancellingTheNewHead() {
        service.startAction(USER, 1L, "G2_WOOD_T1_A", 1, null);
        service.enqueueAction(USER, 1L, "G2_FISHING_T1_MAIN", 5, null);
        var first = queue().getFirst();
        var next = queue().getLast();
        rewind(3_200);
        var res = service.removeQueue(USER, 1L, 0, first.entryId(), null);
        assertEquals(true, res.get("queueChanged"));
        assertTrue(((Map<?, ?>) res.get("workGains")).containsKey("PINE_TWIG"));
        assertEquals(1, queue().size());
        assertEquals(next.entryId(), queue().getFirst().entryId());
        assertEquals(5, queue().getFirst().times());
    }

    @Test
    void legacyJobsGainAStableIdAndRespectRunLimits() {
        service.startAction(USER, 1L, "G2_WOOD_T1_A", 5, null);
        player.setActionQueue("[{\"action\":\"G2_WOOD_T1_A\",\"times\":5,\"done\":0}]");
        service.state(USER, 1L);
        var id = queue().getFirst().entryId();
        assertFalse(id.isBlank());
        service.state(USER, 1L);
        assertEquals(id, queue().getFirst().entryId());
        assertThrows(BizException.class, () -> service.changeQueueTimes(USER, 1L, 0, id, -1, null));
        assertThrows(BizException.class, () -> service.changeQueueTimes(USER, 1L, 0, id, HomesteadConst.QUEUE_TIMES_MAX + 1, null));
        assertEquals(5, queue().getFirst().times());
    }

    @Test
    void migrationKeepsTheTimeLeftOnActiveAndPausedWorkOnlyOnce() {
        var wood = new HomesteadSkill();
        wood.setSkillCode("WOOD");
        wood.setLevel(100);
        when(skills.selectList(any())).thenReturn(List.of(wood));
        player.setActionCode("G2_WOOD_T9_MAIN");
        player.setActionProgressMs(12_000L);
        player.setActionQueue("""
                [{"action":"G2_WOOD_T9_MAIN","times":10,"done":1},
                 {"action":"G2_WOOD_T9_A","times":1,"done":0,"progressMs":9000},
                 {"action":"G2_WOOD_T9_B","times":1,"done":0}]
                """);
        service.state(USER, 1L);
        var rows = queue();
        assertTrue(rows.stream().allMatch(HomesteadService.QueueJob::paced));
        // 原来 36 秒一件，现需 105 秒。手上这件仍剩 24 秒，暂停项仍剩 27 秒。
        assertTrue(player.getActionProgressMs() >= 81_000L);
        assertEquals(78_000L, rows.get(1).progressMs());
        assertNull(rows.getLast().progressMs());
        rewind(10_000);
        service.state(USER, 1L);
        assertEquals(1, queue().getFirst().done());
        assertEquals(78_000L, queue().get(1).progressMs());
        rewind(16_000);
        service.state(USER, 1L);
        assertEquals(2, queue().getFirst().done());
        rewind(40_000);
        service.state(USER, 1L);
        assertEquals(2, queue().getFirst().done(), "从下一件起按新工期计算");
    }

    @Test
    void gemcuttingUsesOrdinaryStoneAndHandsOffToStargazingWhenOffline() {
        var stone = new HomesteadItem();
        stone.setItemCode("PEBBLE");
        stone.setQty(8L);
        when(items.selectList(any())).thenReturn(List.of(stone));
        service.startAction(USER, 1L, "POLISH_T1", 2, null);
        service.enqueueAction(USER, 1L, "OBSERVE_WILD", 1, null);
        rewind(50_000);
        var state = service.state(USER, 1L);
        var gains = (Map<?, ?>) state.get("workGains");
        assertEquals(2L, gains.get("POLISHED_LENS_T1"));
        assertEquals(1L, gains.get("STAR_WILD_LOG"));
        assertEquals(2, weeklySkill(state, "GEMCUTTING").get("progress"));
        assertEquals(1, weeklySkill(state, "STARGAZING").get("progress"));
        assertNull(player.getActionCode());
    }

    @Test
    void sameSourceCanBeSplitAcrossDifferentSwapsAndAnExtraBatch() {
        var wood = tradingStock(43L);
        service.expandQueue(USER, 1L, null);
        service.convert(USER, 1L, "PINE_TWIG", "WILD_BERRY", 3, false, null);
        service.convert(USER, 1L, "PINE_TWIG", "IRON_ORE", 2, true, null);
        var state = service.convert(USER, 1L, "PINE_TWIG", "WILD_BERRY", 1, true, null);
        var jobs = queue();
        assertEquals(3L, jobs.stream().map(HomesteadService.QueueJob::entryId).distinct().count());
        assertEquals(List.of("WILD_BERRY", "IRON_ORE", "WILD_BERRY"),
                jobs.stream().map(job -> job.service().swapTarget()).toList());
        assertEquals(43L, wood.getQty(), "排单不预扣库存");
        assertEquals("WILD_BERRY", ((Map<?, ?>) state.get("serviceJob")).get("swapTarget"));
        var playerView = (Map<?, ?>) state.get("player");
        var rows = (List<?>) playerView.get("queue");
        assertEquals("IRON_ORE", ((Map<?, ?>) rows.get(1)).get("swapTarget"));
        assertTrue(((Map<?, ?>) playerView.get("queueSpare")).containsKey("PINE_TWIG"));
        assertThrows(BizException.class, () -> service.convert(USER, 1L, "PINE_TWIG", "IRON_ORE", 1, true, null));
    }

    private HomesteadItem tradingStock(long qty) {
        var wood = new HomesteadItem();
        wood.setItemCode("PINE_TWIG");
        wood.setQty(qty);
        when(items.selectList(any())).thenReturn(List.of(wood));
        return wood;
    }

    @Test
    void acknowledgingOlderReceiptsDoesNotConsumeTheNextJobsGains() {
        var wood = tradingStock(9L);
        service.sell(USER, 1L, "PINE_TWIG", 1, "BARGAIN", false, null);
        var mapper = new ObjectMapper();
        var original = mapper.readValue(player.getServiceJob(), HomesteadService.ServiceSlot.class);
        var shifted = original.job().shiftedTimes(2 * original.job().perMs(), 0);
        player.setServiceJob(mapper.writeValueAsString(new HomesteadService.ServiceSlot(shifted, original.last())));
        assertFalse(service.ackService(USER, 1L, "earlier-order").containsKey("workCoins"));
        assertFalse(service.ackBattle(USER, 1L, "earlier-battle").containsKey("workCoins"));
        assertEquals(9L, wood.getQty());
        long before = player.getCoins();
        var result = service.state(USER, 1L);
        assertEquals(8L, wood.getQty());
        assertEquals(player.getCoins() - before, result.get("workCoins"));
    }

    @Test
    void bargainYieldsOnlyNewlyCreditedCoinsEvenAfterRereadingAReceipt() {
        var wood = tradingStock(9L);
        long before = player.getCoins();
        service.sell(USER, 1L, "PINE_TWIG", 3, "BARGAIN", false, null);
        var mapper = new ObjectMapper();
        var original = mapper.readValue(player.getServiceJob(), HomesteadService.ServiceSlot.class);
        var shifted = original.job().shiftedTimes(4 * original.job().perMs(), 0);
        player.setServiceJob(mapper.writeValueAsString(new HomesteadService.ServiceSlot(shifted, original.last())));
        service.quoteCraft(USER, 1L, "T_WOOD", true, false, null);
        assertEquals(9L, wood.getQty(), "预览配方不提前结算另一份工作");
        var result = service.state(USER, 1L);
        assertEquals(6L, wood.getQty());
        assertTrue(player.getCoins() > before);
        assertEquals(player.getCoins() - before, result.get("workCoins"));
        assertFalse(result.containsKey("saleCoins"));
        assertFalse(service.state(USER, 1L).containsKey("workCoins"), "累计回执不能当成新收入");
    }

    @Test
    void offlineWorkPassesTheRestOfTheWindowThroughTwoTradesAndBackToWork() {
        var wood = tradingStock(43L);
        player.setQueueSlots(4);
        service.startAction(USER, 1L, "G2_FISHING_T1_MAIN", 1, null);
        service.sell(USER, 1L, "PINE_TWIG", 1, "BARGAIN", true, null);
        service.sell(USER, 1L, "PINE_TWIG", 2, "BARGAIN", true, null);
        service.enqueueAction(USER, 1L, "G2_WOOD_T1_A", 1, null);
        assertEquals(4, queue().size());
        long coins = player.getCoins();
        rewind(3_600_000L);
        var state = service.state(USER, 1L);
        assertTrue(queue().isEmpty(), "离线剩余时间应在同一次对账中交给后续订单");
        assertNull(player.getActionCode());
        assertTrue(player.getCoins() > coins);
        assertEquals(player.getCoins() - coins, state.get("workCoins"));
        assertTrue(wood.getQty() >= 41L, "议价共卖三件，随后拾柴入账");
        var amount = wood.getQty();
        assertFalse(service.state(USER, 1L).containsKey("workCoins"));
        assertEquals(amount, wood.getQty());
    }

    @Test
    void oldTradeKeepsItsQuoteButCannotGrowAfterReloadPauseOrReduction() {
        tradingStock(43L);
        service.sell(USER, 1L, "PINE_TWIG", 8, "BARGAIN", false, null);
        String id = queue().getFirst().entryId();
        var mapper = new ObjectMapper();
        var json = mapper.readTree(player.getActionQueue());
        ((tools.jackson.databind.node.ObjectNode) json.get(0)).remove("paced");
        player.setActionQueue(mapper.writeValueAsString(json));
        var state = service.state(USER, 1L);
        var rows = (List<?>) ((Map<?, ?>) state.get("player")).get("queue");
        assertEquals(8, ((Map<?, ?>) rows.getFirst()).get("batchLimit"));
        assertThrows(BizException.class, () -> service.changeQueueTimes(USER, 1L, 0, id, 9, null));
        service.changeQueueTimes(USER, 1L, 0, id, 3, null);
        assertEquals(3, queue().getFirst().batchLimit());
        service.startAction(USER, 1L, "G2_FISHING_T1_MAIN", 1, null);
        assertEquals(id, queue().getLast().entryId());
        assertThrows(BizException.class, () -> service.changeQueueTimes(USER, 1L, 1, id, 4, null));
        service.moveQueue(USER, 1L, 1, 0, id, null);
        assertEquals(3, queue().getFirst().batchLimit());
        assertThrows(BizException.class, () -> service.changeQueueTimes(USER, 1L, 0, id, 4, null));
    }

    @Test
    void editingAnActiveTradeKeepsItsClockReceiptAndOrderIdAndOnlyChangesWhatRemains() {
        var wood = tradingStock(43L);
        service.sell(USER, 1L, "PINE_TWIG", 10, "BARGAIN", false, null);
        service.convert(USER, 1L, "PINE_TWIG", "WILD_BERRY", 2, true, null);
        var pending = queue().get(1);
        service.changeQueueTimes(USER, 1L, 1, pending.entryId(), 4, null);
        assertEquals(4, queue().get(1).service().qty());
        assertEquals(4, queue().get(1).times());
        var mapper = new ObjectMapper();
        var original = mapper.readValue(player.getServiceJob(), HomesteadService.ServiceSlot.class);
        var job = original.job();
        var shifted = job.shiftedTimes(job.perMs() * 3 / 2, 0);
        player.setServiceJob(mapper.writeValueAsString(new HomesteadService.ServiceSlot(shifted, original.last())));
        String id = queue().getFirst().entryId();
        long before = player.getCoins();
        var receipt = service.changeQueueTimes(USER, 1L, 0, id, 3, null);
        assertEquals(player.getCoins() - before, receipt.get("workCoins"));
        var current = mapper.readValue(player.getServiceJob(), HomesteadService.ServiceSlot.class).job();
        assertEquals(shifted.id(), current.id());
        assertEquals(shifted.startedAt(), current.startedAt());
        assertEquals(1, current.done());
        assertEquals(4, current.qty());
        assertEquals(42L, wood.getQty());
        assertEquals(current.qty(), queue().getFirst().times());
        assertEquals(id, queue().getFirst().entryId());
        assertFalse(current.runs().isEmpty());
        assertThrows(BizException.class, () -> service.changeQueueTimes(USER, 1L, 0, id, 0, null));
        assertThrows(BizException.class, () -> service.changeQueueTimes(USER, 1L, 0, id, 9999, null));
        assertEquals(42L, wood.getQty(), "重读时不能重复扣料");
    }

    @Test
    void mixedTradesProtectCurrentStockEvenWhenAnItemWillBeProducedAgainLater() {
        var supply = new HomesteadQueueSupply(Map.of("PEA", 43L), content.crafting(), 210L);
        supply.appendTrade("PEA", 1, 10, null, 0, 0);
        var swap = supply.appendTrade("PEA", 3, 10, "PINE_TWIG", 2, 20L);
        assertEquals(10, swap.available());
        assertEquals(20L, supply.atTail().get("PINE_TWIG"));
        assertEquals(10L, supply.coinsAtTail());
        assertTrue(supply.appendTrade("PINE_TWIG", 3, 2, "PEA", 2, 0).waiting());
        assertEquals(7L, supply.atTail().get("PEA"));
        assertEquals(3L, supply.spare().get("PEA"));
        var shortOrder = supply.appendTrade("PEA", 3, 3, "PINE_TWIG", 2, 20L);
        assertEquals(50L, shortOrder.missingCoins());
        assertEquals(2L, shortOrder.missing().get("PEA"));
        assertNull(supply.atTail());
        assertNull(supply.coinsAtTail());
    }

    @Test
    void queueSupplyOnlyCreditsRemainingGuaranteedUnitsAndNeverSpendsAnItemTwice() {
        var supply = new HomesteadQueueSupply(Map.of("IRON_ORE", 7L), content.crafting());
        supply.append(content.action("G2_STONE_T1_C"), 3, 100, false);
        assertEquals(24L, supply.atTail().get("FLINT"));
        supply.append(content.action("G2_STONE_T1_D"), 2, 100, false);
        assertEquals(16L, supply.atTail().get("PEBBLE"));
        var grind = content.action("GRIND_ROUGH");
        assertTrue(supply.covers(grind, 3, 76));
        assertFalse(supply.covers(grind, 4, 76));
        assertTrue(supply.append(grind, 3, 76, false).waiting());
        assertEquals(6L, supply.atTail().get("ROUGH_GRIND"), "加工效率按份额放大产出与扣料");
        assertFalse(supply.covers(grind, 1, 76));
        supply.append(content.action("G2_STONE_T1_MAIN"), 2, 100, false);
        var iron = content.action("SMELT_IRON");
        assertTrue(supply.covers(iron, 3, 2));
        assertFalse(supply.covers(iron, 4, 2));
        assertTrue(supply.append(iron, 3, 2, false).waiting());
        assertEquals(0L, supply.atTail().get("ROUGH_GRIND"));
        assertEquals(3L, supply.atTail().get("IRON_ORE"));
        assertEquals(6L, supply.atTail().get("IRON_INGOT"));
        assertEquals(Map.of("ROUGH_GRIND", 2L), supply.append(iron, 1, 2, false).missing());
        assertNull(supply.atTail(), "前面缺料时不承诺后续库存");
    }

    @Test
    void tradeQueueSupplyScalesPerExecutionShares() {
        var supply = new HomesteadQueueSupply(Map.of("PINE_TWIG", 6L), content.crafting(), 100L);
        var bill = supply.appendTradeExecutions("PINE_TWIG", 1, 3, 2, "PEA", 2, 5L);
        assertEquals(3, bill.available(), "6 件每份额 1 件、每次 2 份额，只够 3 次执行");
        assertEquals(0L, supply.atTail().get("PINE_TWIG"));
        assertEquals(12L, supply.atTail().get("PEA"));
        assertEquals(70L, supply.coinsAtTail());
        var shortSupply = new HomesteadQueueSupply(Map.of("PINE_TWIG", 5L), content.crafting(), 100L);
        var shortBill = shortSupply.appendTradeExecutions("PINE_TWIG", 1, 3, 2, "PEA", 2, 5L);
        assertEquals(2, shortBill.available(), "5 件只够 2 次执行保底份额");
        assertFalse(shortBill.waiting());
    }

    @Test
    void guardedEnqueueRechecksSupplyWithoutBookingDropsOrReplacingPreviousOrders() {
        player.setQueueSlots(4);
        var pea = new HomesteadItem();
        pea.setItemCode("PEA");
        pea.setQty(8L);
        when(items.selectList(any())).thenReturn(List.of(pea));
        service.startAction(USER, 1L, "G2_FARM_T1_MAIN", 1, null);
        var flour = service.enqueueAction(USER, 1L, "P2_FOOD_T1_PREP", 2, null, true, null);
        var stock = (Map<?, ?>) ((Map<?, ?>) flour.get("player")).get("queueStock");
        assertEquals(8L, stock.get("P2_FOOD_T1_BASE"));
        assertEquals(0L, stock.get("BEAN"));
        service.enqueueAction(USER, 1L, "P2_FOOD_T1_FINISH_1", 4, null, true, null);
        var stale = service.enqueueAction(USER, 1L, "P2_FOOD_T1_FINISH_1", 1, null, true, null);
        assertEquals(true, stale.get("supplyChanged"));
        assertEquals(3, queue().size());
        assertEquals(8L, pea.getQty(), "推演不提前扣除豌豆");
        rewind(150_000);
        var done = service.state(USER, 1L);
        assertEquals(12L, ((Map<?, ?>) done.get("workGains")).get("P2_FOOD_T1_1"));
        assertEquals(4L, pea.getQty());
        assertTrue(queue().isEmpty());
    }

    @Test
    void aRandomPoolOrEndlessPredecessorCannotPromiseMaterials() {
        service.startAction(USER, 1L, "G2_FARM_T1_ALL", 20, null);
        var random = service.enqueueAction(USER, 1L, "P2_FOOD_T1_PREP", 1, null, true, null);
        assertEquals(true, random.get("supplyChanged"));
        assertEquals(1, queue().size());
        service.removeQueue(USER, 1L, 0, null);
        service.startAction(USER, 1L, "G2_FARM_T1_MAIN", 0, null);
        var endless = service.enqueueAction(USER, 1L, "P2_FOOD_T1_PREP", 1, null, true, null);
        assertEquals(true, endless.get("supplyChanged"));
        assertNull(((Map<?, ?>) endless.get("player")).get("queueStock"));
        assertEquals(1, queue().size());
    }

    @Test
    void aPlanCanCoverGatheringProcessingAndCookingInOneSettlement() {
        player.setQueueSlots(4);
        var plan = new HomesteadQueuePlanDTO(List.of(new Step("G2_FARM_T1_MAIN", 1), new Step("P2_FOOD_T1_PREP", 2),
                new Step("G2_FARM_T1_K", 1), new Step("P2_FOOD_T1_FINISH_1", 4)), null);
        var result = service.enqueuePlan(USER, 1L, plan, null);
        assertEquals(4, queue().size());
        assertEquals("G2_FARM_T1_MAIN", player.getActionCode());
        assertEquals(4, queue().stream().map(HomesteadService.QueueJob::entryId).distinct().count());
        var rows = (List<?>) ((Map<?, ?>) result.get("player")).get("queue");
        var bill = (HomesteadQueueSupply.Bill) ((Map<?, ?>) rows.getLast()).get("supply");
        assertTrue(bill.waiting());
        assertEquals(8L, bill.before().get("P2_FOOD_T1_BASE"));
        assertEquals(4L, bill.available());
        rewind(150_000);
        var done = service.state(USER, 1L);
        assertEquals(12L, ((Map<?, ?>) done.get("workGains")).get("P2_FOOD_T1_1"));
        assertTrue(queue().isEmpty());
    }

    @Test
    void aBadFinalStepDoesNotLeavePartialWorkOrDisplaceTheHead() {
        var tooMuch = new HomesteadQueuePlanDTO(List.of(new Step("G2_FARM_T1_MAIN", 1), new Step("P2_FOOD_T1_PREP", 4)), null);
        var result = service.enqueuePlan(USER, 1L, tooMuch, null);
        assertEquals(true, result.get("supplyChanged"));
        assertNull(player.getActionCode());
        assertTrue(queue().isEmpty());
        for (String code : List.of("G2_FORAGE_M140", "G2_FARM_T1_ALL", "NOT_A_JOB")) {
            var invalid = new HomesteadQueuePlanDTO(List.of(new Step("G2_FARM_T1_MAIN", 1), new Step(code, 1)), null);
            assertThrows(BizException.class, () -> service.enqueuePlan(USER, 1L, invalid, null));
            assertTrue(queue().isEmpty());
        }
        service.startAction(USER, 1L, "G2_FARM_T1_K", 10, null);
        var headId = queue().getFirst().entryId();
        assertEquals(true, service.enqueuePlan(USER, 1L, tooMuch, null).get("queueChanged"));
        assertEquals(1, queue().size());
        assertEquals(headId, queue().getFirst().entryId());
    }

    @Test
    void queueSupplyNeverSpendsRetiredIngredients() {
        var supply = new HomesteadQueueSupply(Map.of("WILD_BERRY", 8L, "TALISMAN_ASH", 8L,
                "FRESH_CHEESE", 3L, "P2_FOOD_T1_BASE", 4L), content.crafting());
        var oil = content.action("MAKE_HERB_OIL");
        assertTrue(supply.covers(oil, 2));
        assertFalse(supply.covers(oil, 3));
        assertEquals(2, supply.append(oil, 2, 1, false).available());
        assertFalse(supply.atTail().containsKey("FRESH_CHEESE"));
        assertEquals(0L, supply.atTail().get("P2_FOOD_T1_BASE"));
    }

    @Test
    void enqueueRespectsSlotsAndExpandingCosts() {
        service.startAction(USER, 1L, "G2_WOOD_T1_A", 0, null);
        assertEquals(2, player.getQueueSlots(), "默认 2 格:正在做一件 + 还能排下一件");
        // 有活在干时直接能把下一件排进去
        service.enqueueAction(USER, 1L, "P2_FOOD_T1_FINISH_1", 5, null);
        assertEquals(2, queue().size());
        assertEquals(5, queue().get(1).times());

        var full = assertThrows(BizException.class,
                () -> service.enqueueAction(USER, 1L, "G2_WOOD_T1_A", 5, null));
        assertEquals("队列已经排满,先收工或扩容队列", full.getMessage());

        service.expandQueue(USER, 1L, null);
        assertEquals(3, player.getQueueSlots());
        assertEquals(2_000_000L - 12_000L, player.getCoins(), "2 → 3 按当前 2 格计价");

        service.enqueueAction(USER, 1L, "G2_WOOD_T1_A", 1, null);
        assertEquals(3, queue().size());
        assertEquals(1, queue().get(2).times());

        service.expandQueue(USER, 1L, null);
        service.expandQueue(USER, 1L, null);
        assertEquals(HomesteadConst.QUEUE_SLOTS_MAX, player.getQueueSlots());
        assertEquals(2_000_000L - 372_000L, player.getCoins());
        var capped = assertThrows(BizException.class, () -> service.expandQueue(USER, 1L, null));
        assertEquals("队列已经扩到最大了", capped.getMessage());
    }

    /** 读档 SQL 必须带队列两列:漏了的话每次 load 都当空队列 + 1 格,加入队列与扩容全被打回默认档。 */
    @Test
    void loadQueryProjectsQueueColumns() throws Exception {
        try (var in = getClass().getResourceAsStream("/mapper/HomesteadPlayerMapper.xml")) {
            assertNotNull(in);
            String xml = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            assertTrue(xml.contains("`queue_slots` AS `queueSlots`"), "progressColumns 要带 queue_slots");
            assertTrue(xml.contains("`action_queue` AS `actionQueue`"), "progressColumns 要带 action_queue");
        }
    }

    @Test
    void aMaterialStopHandsOffToTheNextJobInTheSameWindow() {
        var wood = new HomesteadItem();
        wood.setItemCode("PINE_TWIG");
        wood.setQty(60L);
        when(items.selectList(any())).thenReturn(List.of(wood));
        service.startAction(USER, 1L, "G2_WOOD_T1_A", 1, null);
        service.expandQueue(USER, 1L, null);
        service.expandQueue(USER, 1L, null);
        // 没有豆粉:中间这件一做就材料不够,应当让给后面那件,而不是占着队头
        service.enqueueAction(USER, 1L, "P2_FOOD_T1_FINISH_1", 5, null);
        service.enqueueAction(USER, 1L, "G2_WOOD_T1_A", 1, null);
        assertEquals(3, queue().size());

        rewind(10_000);
        var state = service.state(USER, 1L);
        assertEquals(wood.getQty() - 60L, ((Map<?, ?>) state.get("workGains")).get("PINE_TWIG"),
                "同一轮换了两次队头，同物品的收获合并，既有库存不计入");
        assertNull(player.getActionCode(), "三件都在这一次结算里走完,余时逐件交接");
        assertNull(player.getActionQueue());
    }

    @Test
    void theOnlyJobKeepsWaitingForMaterials() {
        service.startAction(USER, 1L, "P2_FOOD_T1_FINISH_1", 5, null);
        rewind(10_000);
        assertFalse(service.state(USER, 1L).containsKey("workGains"), "缺料空转不显示收获");
        assertEquals("P2_FOOD_T1_FINISH_1", player.getActionCode(), "队列只剩这一件时保持选中,补上材料接着做");
        assertEquals(1, queue().size());
    }

    @Test
    @SuppressWarnings("unchecked")
    void catalogShowsEverySceneAndAllMaterialRangesWithoutLegacyPoolOdds() {
        var actions = (List<java.util.Map<String, Object>>) service.contentView().get("actions");
        var scenes = actions.stream().filter(row -> Boolean.TRUE.equals(row.get("gatherAll"))).toList();
        assertEquals(54, scenes.size());
        for (var scene : scenes) {
            assertEquals(true, scene.get("zone"));
            assertNotNull(scene.get("tier"));
            var yields = (List<java.util.Map<String, Object>>) scene.get("yields");
            assertEquals(3, yields.size());
            assertTrue(yields.stream().allMatch(item -> item.containsKey("qtyMax")));
        }
        assertFalse(actions.stream().anyMatch(row -> row.get("code").toString().startsWith("ZONE_")));
    }

    @Test
    @SuppressWarnings("unchecked")
    void masteryDiscoveryHasItsOwnProgressAndMaxLevelPreviewOnlyShowsActualRewards() {
        var wood = new HomesteadSkill();
        wood.setSkillCode("WOOD");
        wood.setLevel(content.maxLevel());
        when(skills.selectList(any())).thenReturn(List.of(wood));
        var preview = service.actionPreview(USER, "G2_WOOD_M140");
        assertEquals(true, preview.get("maxed"));
        assertEquals(0L, preview.get("xp"));
        assertEquals(0L, preview.get("xpPerHour"));
        assertTrue(((Number) preview.get("outputPerHour")).longValue() > 0);
        var actions = (List<Map<String, Object>>) service.contentView().get("actions");
        var mastery = actions.stream().filter(r -> "G2_WOOD_M140".equals(r.get("code"))).findFirst().orElseThrow();
        var drops = (List<Map<String, Object>>) mastery.get("discoveries");
        assertFalse(drops.isEmpty());
        for (var drop : drops) {
            String key = (String) drop.get("key");
            assertEquals(content.production().discoveryKey("G2_WOOD_M140", (String) drop.get("item")), key);
            assertNotEquals(content.production().discoveryKey("G2_WOOD_T9_MAIN", (String) drop.get("item")), key);
            assertEquals(((Number) drop.get("basePoints")).longValue(),
                    ((Number) ((Map<?, ?>) preview.get("discoveryPoints")).get(key)).longValue());
            assertTrue(((Number) drop.get("threshold")).longValue() > 0);
            assertTrue(((Number) drop.get("expectedHours")).doubleValue() > 0);
        }
    }

    @Test
    void scenePreviewAveragesTheThreeChoicesAndRejectsRetiredZones() {
        assertThrows(BizException.class, () -> service.startAction(USER, 1L, "ZONE_WOOD_T1", 3, null));
        var preview = service.actionPreview(USER, "G2_WOOD_T1_ALL");
        assertEquals(15_555L, preview.get("outputPerHour"),
                "(6 + 12 + 12) × 35/81 份，每小时 1,200 次，已计保底至少一种");
        service.startAction(USER, 1L, "G2_WOOD_T1_ALL", 3, null);
        assertEquals("G2_WOOD_T1_ALL", player.getActionCode());
        service.enqueueAction(USER, 1L, "G2_WOOD_T1_B", 2, null);
        assertEquals("G2_WOOD_T1_ALL", queue().getFirst().action());
        assertEquals("G2_WOOD_T1_B", queue().getLast().action());
        assertThrows(BizException.class, () -> service.startAction(USER, 1L, "G2_WOOD_T2_ALL", 1, null));
    }

    @Test
    void savedFoodOrdersKeepPreparedStockAndResumeWithoutCreatingNewBatches() {
        var beans = new HomesteadItem();
        beans.setItemCode("BEAN");
        beans.setQty(2L);
        var peas = new HomesteadItem();
        peas.setItemCode("PEA");
        peas.setQty(0L);
        java.util.List<HomesteadItem> pantry = new java.util.ArrayList<>(List.of(beans, peas));
        when(items.selectList(any())).thenAnswer(call -> List.copyOf(pantry));
        when(items.insert(any(HomesteadItem.class))).thenAnswer(call -> {
            pantry.add(call.getArgument(0));
            return 1;
        });
        // V17.81 已保存的队头。新版不再接收整批加工请求。
        player.setActionCode("P2_FOOD_T1_PREP");
        player.setActionQueue("""
                [{"action":"P2_FOOD_T1_PREP","times":1,"done":0,
                  "foodOrder":{"item":"P2_FOOD_T1_1","stage":0,"stages":[
                    {"action":"P2_FOOD_T1_PREP","runs":1},{"action":"P2_FOOD_T1_FINISH_1","runs":1}]}}]
                """);
        assertEquals(1, queue().size());
        rewind(60_000);
        service.state(USER, 1L);
        assertEquals(1, queue().getFirst().foodOrder().stage());
        assertEquals("P2_FOOD_T1_FINISH_1", player.getActionCode());
        assertEquals(0L, beans.getQty());
        assertEquals(4L, pantry.stream().filter(row -> "P2_FOOD_T1_BASE".equals(row.getItemCode())).findFirst().orElseThrow().getQty());
        peas.setQty(1L);
        rewind(60_000);
        service.state(USER, 1L);
        assertNull(player.getActionCode());
        assertTrue(queue().isEmpty());
        assertEquals(3L, pantry.stream().filter(row -> "P2_FOOD_T1_1".equals(row.getItemCode())).findFirst().orElseThrow().getQty());
        assertEquals(0L, peas.getQty());
    }

    /** 整区排队:空闲加入当场打一场,扣门票、推序号、出队,不占工作位。 */
    @Test
    void aQueuedRegionBattleRunsOneRunAndChargesTheEntryFee() {
        long before = player.getCoins();
        var out = service.enqueueBattle(USER, 1L, "HUNT_1", null, "NORMAL", null, 1, null);
        assertEquals(1, out.get("queueRan"), "空闲时加入的整区场次当场结算");
        assertEquals(before - 15L, player.getCoins(), "整区门票 = 15 × 档位²");
        var campaign = HomesteadCampaign.read(player.getCombatJournal());
        assertEquals(1, campaign.seq, "每打一场都要推进序号");
        assertEquals("HUNT_1", campaign.reports.getFirst().region());
        assertNull(player.getActionCode(), "战斗是瞬时结算,不占工作位");
        assertNull(player.getActionQueue(), "打满一场就出队");
    }

    /** 铜板不够门票时战斗队头留在原地等,不能当成坏任务丢掉。 */
    @Test
    void aQueuedBattleWaitsWhenCoinsCannotCoverTheFee() {
        player.setCoins(10L);
        service.enqueueBattle(USER, 1L, "HUNT_1", null, "NORMAL", null, 2, null);
        var rows = queue();
        assertEquals(1, rows.size(), "铜板不够时保留队头");
        assertTrue(rows.get(0).battle());
        assertEquals(2, rows.get(0).times());
        assertEquals(10L, player.getCoins());
    }

    /** 休养中 action_code 为空,读档不能把战斗队头当空闲清掉;快照要带战斗字段。 */
    @Test
    void aBattleHeadSurvivesReloadWhileResting() {
        long reviveAt = System.currentTimeMillis() + 60_000L;
        player.setCombatJournal("{\"vitals\":{\"hp\":0,\"at\":0,\"reviveAt\":" + reviveAt
                + "},\"seq\":0,\"readyAt\":0,\"bossKills\":0,\"history\":[]}");
        player.setActionQueue("[{\"action\":null,\"times\":3,\"done\":1,"
                + "\"region\":\"HUNT_1\",\"monster\":\"HUNT_RABBIT\",\"difficulty\":\"HARD\",\"loadout\":2}]");

        var out = service.state(USER, 1L);
        var rows = queue();
        assertEquals(1, rows.size(), "休养中战斗队头不能被清掉");
        assertEquals("HUNT_1", rows.get(0).region());
        assertEquals("HUNT_RABBIT", rows.get(0).monster());
        assertEquals("HARD", rows.get(0).difficulty());
        assertEquals(2, rows.get(0).loadout());
        assertEquals(1, rows.get(0).done());

        @SuppressWarnings("unchecked")
        var playerView = (java.util.Map<String, Object>) out.get("player");
        @SuppressWarnings("unchecked")
        var viewRows = (List<java.util.Map<String, Object>>) playerView.get("queue");
        assertEquals("HUNT_1", viewRows.get(0).get("region"), "快照要带战斗字段给前端显示");
        assertEquals("HARD", viewRows.get(0).get("difficulty"));
        assertEquals(2, viewRows.get(0).get("loadout"));
    }

    @Test
    void continuousBattleStartsOnceAndKeepsItsClockAcrossRefreshesAndAcknowledgements() {
        var state = service.enqueueBattle(USER, 1L, "HUNT_1", null, "NORMAL", null, 0, true, null);
        assertEquals(1, state.get("queueRan"));
        var first = queue().getFirst();
        assertEquals(1, first.done());
        var campaign = HomesteadCampaign.read(player.getCombatJournal());
        var report = campaign.reports.getFirst();
        assertEquals(report.at() + report.durationMs() + 1_000L, first.nextAt());
        assertNotNull(campaign.lastMp);
        var stats = (Map<?, ?>) state.get("campaign");
        assertEquals(Math.min(campaign.lastMp, (long) stats.get("maxMp")), stats.get("mp"));
        var battle = (Map<?, ?>) state.get("battle");
        assertEquals(first.entryId(), battle.get("entryId"));
        var wave = (Map<?, ?>) ((List<?>) battle.get("waves")).getFirst();
        assertTrue(((Number) wave.get("playerReadyAtMs")).intValue() > 0);
        for (var entry : (List<?>) wave.get("foes")) {
            assertTrue(((Number) ((Map<?, ?>) entry).get("readyAtMs")).intValue() > 0);
        }
        var events = (List<?>) wave.get("events");
        assertTrue(events.stream().map(e -> (Map<?, ?>) e)
                .allMatch(e -> e.containsKey("actorSlot") && e.containsKey("nextAtMs") && e.containsKey("targetSlot")));
        var id = (String) battle.get("id");
        var rows = (List<?>) ((Map<?, ?>) state.get("player")).get("queue");
        assertEquals(Math.max(first.nextAt(), campaign.vitals.reviveAt()), ((Map<?, ?>) rows.getFirst()).get("nextAt"));

        var again = service.state(USER, 1L);
        assertEquals(id, ((Map<?, ?>) again.get("battle")).get("id"));
        service.ackBattle(USER, 1L, id);
        assertNull(service.state(USER, 1L).get("battle"));
        assertEquals(1, HomesteadCampaign.read(player.getCombatJournal()).seq);
        assertEquals(first.nextAt(), queue().getFirst().nextAt());
        assertEquals(first.entryId(), queue().getFirst().entryId());
    }

    @Test
    void offlineBattlesUseActualRoundTimesAndKeepOnlyTheLatestReplay() {
        long firstAt = System.currentTimeMillis() - 3_600_000L;
        var job = new HomesteadService.QueueJob(null, 3, 0, "HUNT_1", "HUNT_RABBIT", "NORMAL", null)
                .battleClock(firstAt, null);
        player.setActionQueue(new ObjectMapper().writeValueAsString(List.of(job)));
        rewind(3_601_000L);
        var state = service.state(USER, 1L);
        var reports = HomesteadCampaign.read(player.getCombatJournal()).reports;
        assertEquals(3, reports.size());
        assertEquals(firstAt, reports.getLast().at());
        for (int i = 1; i < reports.size(); i++) {
            var previous = reports.get(i);
            var next = reports.get(i - 1);
            long earliest = previous.at() + previous.durationMs() + 1_000L;
            assertEquals(previous.sequence() + 1, next.sequence());
            if (previous.won()) assertEquals(earliest, next.at());
            else assertTrue(next.at() >= Math.max(earliest, previous.at() + 80_000L), "一阶战败至少休养 80 秒");
        }
        assertTrue(queue().isEmpty());
        var latest = (Map<?, ?>) state.get("battle");
        assertEquals(job.entryId(), latest.get("entryId"));
        assertEquals(3, latest.get("done"));
        assertEquals(reports.getFirst().at(), latest.get("at"));
        service.ackBattle(USER, 1L, "DUNGEON:" + firstAt + ":0");
        assertEquals(latest.get("id"), ((Map<?, ?>) service.state(USER, 1L).get("battle")).get("id"));
        assertEquals(3, HomesteadCampaign.read(player.getCombatJournal()).seq);
    }

    @Test
    void unlimitedBattleResumesMultipleDueRoundsWithoutThePreviousReplayBeingAcknowledged() {
        long now = System.currentTimeMillis();
        var job = new HomesteadService.QueueJob(null, 0, 8, "HUNT_1", "FIGHT_WOLF", "NORMAL", null)
                .battleClock(now - 360_000L, null);
        var campaign = new HomesteadCampaign();
        campaign.seq = 8;
        player.setCombatJournal(campaign.write());
        player.setBattleLog("{\"id\":\"old-replay\"}");
        player.setActionQueue(new ObjectMapper().writeValueAsString(List.of(job)));
        rewind(361_000L);
        var state = service.state(USER, 1L);
        var head = queue().getFirst();
        assertEquals(job.entryId(), head.entryId());
        assertEquals(0, head.times());
        assertTrue(head.done() >= 10, "离开六分钟，至少两轮到期");
        assertEquals(head.done(), HomesteadCampaign.read(player.getCombatJournal()).seq);
        var battle = (Map<?, ?>) state.get("battle");
        assertNotEquals("old-replay", battle.get("id"));
        assertEquals(head.done(), battle.get("done"));
        var row = (Map<?, ?>) ((List<?>) ((Map<?, ?>) state.get("player")).get("queue")).getFirst();
        assertTrue((long) row.get("nextAt") > now);
    }

    @Test
    void aLegacyBattleQueueRespectsTheOfflineCapAndResumesAfterRest() {
        player.setActionQueue("[{\"action\":null,\"times\":2,\"done\":0,"
                + "\"region\":\"HUNT_1\",\"difficulty\":\"NORMAL\"}]");
        rewind(3 * DAY);
        long now = System.currentTimeMillis();
        service.state(USER, 1L);
        var campaign = HomesteadCampaign.read(player.getCombatJournal());
        assertEquals(2, campaign.seq);
        assertTrue(campaign.reports.getLast().at() >= now - HomesteadConst.OFFLINE_CAP_MS);
        assertTrue(campaign.reports.getFirst().at() >= campaign.reports.getLast().at() + 80_000L);
        assertTrue(queue().isEmpty());
    }

    @Test
    void immediateBattlePausesTheCurrentWorkAndHandsBackOnlyTimeAfterTheLastRound() {
        service.startAction(USER, 1L, "G2_WOOD_T1_A", 0, null);
        String workId = queue().getFirst().entryId();
        rewind(1_000);
        service.enqueueBattle(USER, 1L, "HUNT_1", "HUNT_RABBIT", "NORMAL", null, 1, true, null);
        var rows = queue();
        assertEquals(2, rows.size());
        assertEquals(1, rows.getFirst().done());
        assertEquals(workId, rows.getLast().entryId());
        assertTrue(rows.getLast().progress() >= 1_000L);
        assertNull(player.getActionCode());
        // 离线一小时，最后一轮五秒前才交接。此前一小时不能计给采集。
        long before = player.getTotalActions() == null ? 0L : player.getTotalActions();
        player.setActionQueue(new ObjectMapper().writeValueAsString(List.of(
                rows.getFirst().battleClock(System.currentTimeMillis() - 5_000L, null), rows.getLast())));
        rewind(3_600_000);
        service.state(USER, 1L);
        assertEquals(workId, queue().getFirst().entryId());
        assertEquals("G2_WOOD_T1_A", player.getActionCode());
        assertTrue(player.getTotalActions() > before && player.getTotalActions() - before < 5);
        assertEquals(1, HomesteadCampaign.read(player.getCombatJournal()).seq);
    }

    @Test
    void movingABattleOutAndBackDoesNotGrantAnotherFirstRound() {
        long at = System.currentTimeMillis() + 120_000L;
        var battle = new HomesteadService.QueueJob(null, 0, 1, "HUNT_1", "HUNT_RABBIT", "NORMAL", null)
                .battleClock(at, null);
        var wood = new HomesteadService.QueueJob("G2_WOOD_T1_A", 0, 0);
        player.setActionQueue(new ObjectMapper().writeValueAsString(List.of(battle, wood)));
        service.moveQueue(USER, 1L, 1, 0, null);
        var paused = queue().getLast();
        assertNull(paused.nextAt());
        assertTrue(paused.progress() > 0L);
        service.moveQueue(USER, 1L, 1, 0, null);
        var resumed = queue().getFirst();
        assertEquals(battle.entryId(), resumed.entryId());
        assertTrue(resumed.nextAt() >= at);
        assertEquals(1, resumed.done());
        assertEquals(0, HomesteadCampaign.read(player.getCombatJournal()).seq);
    }

    @Test
    void enteringABattleNeverDisplacesAFullQueueOrDropsWorkWhileWaitingForMoney() {
        player.setCoins(0L);
        service.enqueueBattle(USER, 1L, "HUNT_1", null, "NORMAL", null, 0, true, null);
        service.enqueueAction(USER, 1L, "G2_WOOD_T1_A", 1, null);
        var original = queue().stream().map(HomesteadService.QueueJob::entryId).toList();
        assertEquals(2, original.size());
        service.state(USER, 1L);
        assertThrows(BizException.class,
                () -> service.enqueueBattle(USER, 1L, "HUNT_1", "HUNT_RABBIT", "NORMAL", null, 0, true, null));
        assertEquals(original, queue().stream().map(HomesteadService.QueueJob::entryId).toList());
        assertEquals(0, HomesteadCampaign.read(player.getCombatJournal()).seq);
    }

    /** 地图、目标与难度的校验都在入队前拦下,别让坏任务进队列。 */
    @Test
    void battleQueueValidatesRegionAndTarget() {
        assertEquals("没有这张地图", assertThrows(BizException.class,
                () -> service.enqueueBattle(USER, 1L, "NOPE", null, null, null, null, null)).getMessage());
        assertEquals("副本只能整轮挑战", assertThrows(BizException.class,
                () -> service.enqueueBattle(USER, 1L, "HUNT_1_DEEP", "HUNT_RABBIT", null, null, null, null)).getMessage());
        assertEquals("首领只会在区域整轮的最后压阵，不能单独挑战", assertThrows(BizException.class,
                () -> service.enqueueBattle(USER, 1L, "HUNT_1", "HUNT_BOSS_1", null, null, null, null)).getMessage());
        assertEquals("请选择有效的战斗难度", assertThrows(BizException.class,
                () -> service.enqueueBattle(USER, 1L, "HUNT_1", null, "NOPE", null, null, null)).getMessage());
    }

    /** 「立即执行」:目标挪到队头开工,正在做的那件退回第一位并保留半件进度。 */
    @Test
    void runNowPreemptsTheHeadAndRemembersItsHalfPiece() {
        service.startAction(USER, 1L, "G2_WOOD_T1_A", 0, null);
        service.enqueueAction(USER, 1L, "P2_FOOD_T1_FINISH_1", 5, null);
        // 走 4 秒:3 秒一件,做满 1 件,第 2 件走了 1 秒
        rewind(4_000);
        service.moveQueue(USER, 1L, 1, 0, null);
        assertEquals("P2_FOOD_T1_FINISH_1", player.getActionCode(), "立即执行的那件当场开工");
        var rows = queue();
        assertEquals(2, rows.size());
        assertEquals("P2_FOOD_T1_FINISH_1", rows.get(0).action());
        assertEquals("G2_WOOD_T1_A", rows.get(1).action());
        assertEquals(1, rows.get(1).done(), "做满的那件记在它自己身上");
        long kept = rows.get(1).progress();
        assertTrue(kept >= 1_000L && kept < 2_000L, "半件进度跟着这件一起退回队列");
        assertEquals(0L, player.getActionProgressMs(), "新队头从零开始");

        // 再把队头挪回后面:原队头轮回来时接着上次的半件做
        service.moveQueue(USER, 1L, 0, 1, null);
        assertEquals("G2_WOOD_T1_A", player.getActionCode());
        assertEquals(kept, player.getActionProgressMs(), "轮回来接着上次的半件");
        assertEquals("G2_WOOD_T1_A", queue().get(0).action());
    }

    /** 队满时「开工」不再被拦:新件当场开工,原来在做的退回队列,挤不下的队尾那件静默丢弃。 */
    @Test
    void startingWhenTheQueueIsFullRunsNowAndDropsTheWaitingTail() {
        service.startAction(USER, 1L, "G2_WOOD_T1_A", 0, null);
        service.enqueueAction(USER, 1L, "P2_FOOD_T1_FINISH_1", 5, null);
        assertEquals(2, queue().size(), "默认 2 格已排满");

        service.startAction(USER, 1L, "G2_FISHING_T1_MAIN", 4, null);
        var rows = queue();
        assertEquals(2, rows.size(), "格数不变:新件 + 被顶下来的在做的活");
        assertEquals("G2_FISHING_T1_MAIN", rows.get(0).action(), "新件插到队头立即开工");
        assertEquals(4, rows.get(0).times(), "次数落在这一格");
        assertEquals("G2_WOOD_T1_A", rows.get(1).action(), "正在做的那件退回队列,不丢");
        assertTrue(rows.stream().noneMatch(one -> "P2_FOOD_T1_FINISH_1".equals(one.action())),
                "队尾等待的 COOK_RICE 被挤掉");
        assertEquals("G2_FISHING_T1_MAIN", player.getActionCode());
    }

    /** 队满时「立即执行」一件制造:同一口径腾位开工,挤掉队尾等待的采集。 */
    @Test
    void runningACraftNowWhenTheQueueIsFullDropsTheWaitingTail() {
        stubToolUpgradeReady();
        service.startAction(USER, 1L, "G2_WOOD_T1_A", 0, null);
        service.enqueueAction(USER, 1L, "P2_FOOD_T1_FINISH_1", 5, null);

        service.craftTool(USER, 1L, "T_STONE", 1, false, false, null);
        var rows = queue();
        assertEquals(2, rows.size());
        assertTrue(rows.get(0).isService(), "立即执行的制造插到队头开工");
        assertEquals("G2_WOOD_T1_A", rows.get(1).action(), "在做的采集退回队列,不丢");
        assertTrue(rows.stream().noneMatch(one -> "P2_FOOD_T1_FINISH_1".equals(one.action())),
                "队尾等待的 COOK_RICE 被挤掉");
    }

    /** 只换等待中的两件:正在做的队头不动,顺序按新的排。 */
    @Test
    void reorderingWaitingJobsKeepsTheRunningOneGoing() {
        service.startAction(USER, 1L, "G2_WOOD_T1_A", 0, null);
        service.expandQueue(USER, 1L, null);
        service.enqueueAction(USER, 1L, "P2_FOOD_T1_FINISH_1", 5, null);
        service.enqueueAction(USER, 1L, "P2_FOOD_T1_FINISH_1", 7, null);

        service.moveQueue(USER, 1L, 1, 2, null);
        var rows = queue();
        assertEquals("G2_WOOD_T1_A", rows.get(0).action(), "正在做的队头不挪");
        assertEquals(7, rows.get(1).times());
        assertEquals(5, rows.get(2).times());
        assertEquals("G2_WOOD_T1_A", player.getActionCode());
    }

    /** 队列在两次请求之间变短时,旧序号必须打回而不是挪错一件。 */
    @Test
    void movingAnIndexThatNoLongerExistsIsRejected() {
        service.startAction(USER, 1L, "G2_WOOD_T1_A", 0, null);
        service.enqueueAction(USER, 1L, "P2_FOOD_T1_FINISH_1", 5, null);
        var error = assertThrows(BizException.class, () -> service.moveQueue(USER, 1L, 0, 3, null));
        assertEquals("队列已经变了,请刷新后再试", error.getMessage());
    }

    /** 删等待中的那一格:只摘掉它,正在做的队头不受影响。 */
    @Test
    void removingAWaitingJobLeavesTheRunningOneGoing() {
        service.startAction(USER, 1L, "G2_WOOD_T1_A", 0, null);
        service.enqueueAction(USER, 1L, "P2_FOOD_T1_FINISH_1", 5, null);

        service.removeQueue(USER, 1L, 1, null);
        var rows = queue();
        assertEquals(1, rows.size(), "删掉的就是排第二的那格");
        assertEquals("G2_WOOD_T1_A", rows.get(0).action());
        assertEquals("G2_WOOD_T1_A", player.getActionCode(), "正在做的活不被打断");
    }

    /** 删队头:正在做的那件连同半截进度一起取消,下一格顶上开工。 */
    @Test
    void removingTheHeadCancelsItAndStartsTheNextJob() {
        service.startAction(USER, 1L, "G2_WOOD_T1_A", 0, null);
        service.enqueueAction(USER, 1L, "P2_FOOD_T1_FINISH_1", 5, null);
        rewind(4_000);

        service.removeQueue(USER, 1L, 0, null);
        assertEquals("P2_FOOD_T1_FINISH_1", player.getActionCode(), "下一格顶上开工");
        assertEquals(0L, player.getActionProgressMs(), "新队头从零开始");
        var rows = queue();
        assertEquals(1, rows.size());
        assertEquals("P2_FOOD_T1_FINISH_1", rows.get(0).action());
    }

    /** 删服务队头:运行态(service_job)一并丢掉,后面的采集接着做。 */
    @Test
    void removingTheServiceHeadDropsItsRunningSlot() throws Exception {
        stubToolUpgradeReady();
        service.startAction(USER, 1L, "G2_WOOD_T1_A", 0, null);
        service.craftTool(USER, 1L, "T_STONE", 1, false, false, null);
        assertTrue(queue().get(0).isService(), "立即执行的制造占着队头");

        service.removeQueue(USER, 1L, 0, null);
        assertEquals("G2_WOOD_T1_A", player.getActionCode(), "被顶下去的采集顶上继续");
        var rows = queue();
        assertEquals(1, rows.size());
        assertEquals("G2_WOOD_T1_A", rows.get(0).action());
        String slotJson = player.getServiceJob();
        if (slotJson != null && !slotJson.isBlank()) {
            var slot = new ObjectMapper().readValue(slotJson, HomesteadService.ServiceSlot.class);
            assertNull(slot.job(), "删掉的制造运行态要清掉");
        }
    }

    /** 删一个已经不在的序号:打回让前端刷新,别删错一件。 */
    @Test
    void removingAnIndexThatNoLongerExistsIsRejected() {
        service.startAction(USER, 1L, "G2_WOOD_T1_A", 0, null);
        var error = assertThrows(BizException.class, () -> service.removeQueue(USER, 1L, 2, null));
        assertEquals("队列已经变了,请刷新后再试", error.getMessage());
    }

    /** 删掉唯一的队头:队列清空回到空闲,存档写 NULL。 */
    @Test
    void removingTheOnlyJobGoesIdle() {
        service.startAction(USER, 1L, "G2_WOOD_T1_A", 0, null);
        service.removeQueue(USER, 1L, 0, null);
        assertNull(player.getActionCode());
        assertNull(player.getActionQueue(), "队列空了要写 NULL");
    }

    /** 采集在跑时「加入队列」一件制造:采集不被打断,制造排在它后面等着。 */
    @Test
    void queueingACraftBehindGatheringKeepsTheGatherGoing() {
        stubToolUpgradeReady();
        service.startAction(USER, 1L, "G2_WOOD_T1_A", 0, null);
        service.craftTool(USER, 1L, "T_STONE", 1, false, true, null);
        var rows = queue();
        assertEquals(2, rows.size());
        assertEquals("G2_WOOD_T1_A", rows.get(0).action(), "正在做的采集不被打断");
        assertTrue(rows.get(1).isService(), "制造排在采集后面");
        assertEquals("TOOL", rows.get(1).service().kind());
        assertEquals("G2_WOOD_T1_A", player.getActionCode());
    }

    /** 「立即执行」一件制造:采集退回队列并带着半件进度,轮回来接着做;制造也能再挪回去。 */
    @Test
    void runningACraftNowPushesTheGatherBackWithItsHalfPiece() {
        stubToolUpgradeReady();
        service.startAction(USER, 1L, "G2_WOOD_T1_A", 0, null);
        rewind(4_000);
        service.craftTool(USER, 1L, "T_STONE", 1, false, false, null);
        var rows = queue();
        assertEquals(2, rows.size());
        assertTrue(rows.get(0).isService(), "立即执行的制造插到队头开工");
        assertNull(player.getActionCode(), "服务任务不占挂机动作位");
        assertEquals("G2_WOOD_T1_A", rows.get(1).action());
        assertEquals(1, rows.get(1).done(), "做满的那件记在它自己身上");
        long kept = rows.get(1).progress();
        assertTrue(kept >= 1_000L && kept < 2_000L, "半件进度跟着采集退回队列");

        // 采集挪回队头:制造让位,采集接着上次的半件做
        service.moveQueue(USER, 1L, 1, 0, null);
        assertEquals("G2_WOOD_T1_A", player.getActionCode());
        assertEquals(kept, player.getActionProgressMs(), "轮回来接着上次的半件");
        var back = queue();
        assertEquals("G2_WOOD_T1_A", back.get(0).action());
        assertTrue(back.get(1).isService(), "制造退到后面继续排队,进度不丢");
    }

    /** 采集做满收工后,同一段补算里把工作位交给后面排队的制造。 */
    @Test
    void aQueuedCraftStartsOnceTheGatherInFrontWrapsUp() {
        stubToolUpgradeReady();
        service.startAction(USER, 1L, "G2_WOOD_T1_A", 1, null);
        service.craftTool(USER, 1L, "T_STONE", 1, false, true, null);
        rewind(10_000);
        service.state(USER, 1L);
        assertNull(player.getActionCode(), "采集收工,工作位交给服务");
        var slot = new ObjectMapper().readValue(player.getServiceJob(), HomesteadService.ServiceSlot.class);
        assertNotNull(slot.job(), "轮到排队里的制造开工");
        assertEquals("TOOL", slot.job().kind());
        var rows = queue();
        assertEquals(1, rows.size(), "队头只剩正在做的制造");
        assertTrue(rows.get(0).isService());
    }

    /** 工具升阶一件的门槛:工坊/技能/材料都备齐(材料按一件的量再多一件)。 */
    private void stubToolUpgradeReady() {
        var tool = new HomesteadTool();
        tool.setToolCode("T_STONE");
        tool.setTier(1);
        when(tools.selectList(any())).thenReturn(List.of(tool));
        var smith = new HomesteadSkill();
        smith.setSkillCode("SMITH");
        smith.setLevel(13);
        when(skills.selectList(any())).thenReturn(List.of(smith));
        var recipe = content.crafting().plan(null, content.tool("T_STONE"), 2, java.util.Map.of(), null, false);
        when(items.selectList(any())).thenReturn(recipe.ingredients().stream().map(amount -> {
            HomesteadItem row = new HomesteadItem();
            row.setItemCode(amount.item());
            row.setQty(amount.qty() + 1);
            return row;
        }).toList());
    }

    private List<HomesteadService.QueueJob> queue() {
        String json = player.getActionQueue();
        if (json == null || json.isBlank()) return List.of();
        return List.of(new ObjectMapper().readValue(json, HomesteadService.QueueJob[].class));
    }

    /** 把上次结算时刻往前推,模拟已经过去了 ms 毫秒 */
    private void rewind(long ms) {
        player.setLastSettleAt(LocalDateTime.now().minusNanos(ms * 1_000_000L));
    }
}
