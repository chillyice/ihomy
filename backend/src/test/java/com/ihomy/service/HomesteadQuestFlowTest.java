package com.ihomy.service;

import com.ihomy.entity.HomesteadPlayer;
import com.ihomy.entity.HomesteadItem;
import com.ihomy.entity.HomesteadQuestMeta;
import com.ihomy.entity.HomesteadQuestState;
import com.ihomy.dto.HomesteadRiverDTO;
import com.ihomy.dto.HomesteadTrailDTO;
import com.ihomy.dto.HomesteadWildDTO;
import com.ihomy.homestead.core.HomesteadCampaign;
import com.ihomy.homestead.core.HomesteadTrail;
import com.ihomy.homestead.core.HomesteadTrailBook;
import com.ihomy.homestead.content.HomesteadContent;
import com.ihomy.homestead.content.QuestDef;
import com.ihomy.homestead.core.QuestBoard;
import com.ihomy.homestead.core.HomesteadVoyage;
import com.ihomy.mapper.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.data.redis.core.StringRedisTemplate;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * 任务列表口径:默认 10 条并可扩容到 50 条、每 8 小时补一条、满额不再补、删除即空位、刷新成本按已刷次数翻倍。
 * 只走 mock 装配,不依赖 Spring 上下文。
 */
class HomesteadQuestFlowTest {
    private static final long USER = 9L;
    private final HomesteadContent content = new HomesteadContent();
    private final HomesteadPlayerMapper players = mock(HomesteadPlayerMapper.class);
    private final HomesteadQuestStateMapper questStates = mock(HomesteadQuestStateMapper.class);
    private final HomesteadItemMapper inventory = mock(HomesteadItemMapper.class);
    private final HomesteadService service = new HomesteadService(content, players,
            mock(HomesteadSkillMapper.class), inventory, mock(HomesteadToolMapper.class),
            mock(HomesteadGearMapper.class), mock(HomesteadWearMapper.class), mock(HomesteadBuildingMapper.class),
            mock(HomesteadBuffMapper.class), mock(HomesteadLoadoutMapper.class), mock(HomesteadExpeditionMapper.class),
            mock(HomesteadRareStatMapper.class), mock(HomesteadEnhanceStatMapper.class), mock(HomesteadCarryMapper.class),
            questStates, mock(HomesteadQuestMetaMapper.class), mock(HomesteadQuestExchangeMapper.class),
            mock(HomesteadApprenticeMapper.class), mock(HomesteadWeeklyMapper.class), mock(StringRedisTemplate.class),
            mock(PointsService.class), new ObjectMapper());
    private final HomesteadPlayer player = new HomesteadPlayer();
    private final List<HomesteadItem> items = new ArrayList<>();
    private final List<HomesteadQuestState> rows = new ArrayList<>();
    private final List<HomesteadQuestMeta> meta = new ArrayList<>();

    @BeforeEach
    void setUp() {
        player.setUserId(USER);
        player.setLastSettleAt(LocalDateTime.now());
        player.setCoins(1_000_000L);
        when(players.selectByUserForUpdate(USER)).thenReturn(player);
        when(players.settlementRows(eq(USER), any())).thenAnswer(call ->
                new HomesteadPlayerMapper.SettlementRows(
                        List.of(), items, List.of(), List.of(), List.of(), List.of(), List.of(), List.of(),
                        rows, meta, List.of(), List.of()));
    }

    @Test
    void wildCookingBattleReplayAndRefiningShareOneInventory() {
        var saved = metaRow(currentEpoch());
        var progress = new java.util.LinkedHashMap<String,Integer>();
        progress.put("PARALLEL", 1);
        progress.put("OPEN_WILD", 1);
        progress.put("WILD_SCOUT_0", 1);
        HomesteadTrail.act(content, progress, "TRAIL_PACK", "WOOD_1", 1);
        HomesteadTrail.act(content, progress, "TRAIL_EQUIP", "WOOD", 1);
        saved.setUpgrades(new ObjectMapper().writeValueAsString(progress));
        for (String code : List.of("P2_FOOD_T1_1", "P2_DRINK_T1_1", "P2_WOOD_T1_WORK_ITEM", "WILD_DROP_0",
                "P2_WOOD_T1_FIELD_ITEM")) {
            var item = new HomesteadItem();
            item.setUserId(USER);
            item.setItemCode(code);
            item.setQty(3L);
            items.add(item);
        }
        var cook = new HomesteadWildDTO(0, 0L, "COOK", "GALE", "GALE", "A", false);
        assertNotNull(service.visitWild(USER, 1L, cook, null).get("wildReceipt"));
        assertFalse(service.visitWild(USER, 1L, cook, null).containsKey("wildReceipt"));
        assertEquals(2L, items.getFirst().getQty());
        var fight = new HomesteadWildDTO(1, 0L, "FIGHT", "0", "GALE", "A", true);
        var result = service.visitWild(USER, 1L, fight, null);
        var report = (HomesteadCampaign.Report) result.get("battleReport");
        var first = report.waves().getFirst();
        assertTrue(first.result().won());
        assertTrue(first.wild().meal() && first.wild().scout());
        assertEquals(2, first.wild().links());
        assertEquals(1L, report.loot().get("WILD_DROP_0"));
        assertFalse(report.blueprints().contains("BP_WILD_GEAR_0"));
        assertFalse(report.blueprints().contains("BP_WILD_GEAR_1"));
        assertTrue(saved.getUpgrades().contains("\"WILD_FOOD_GALE\":2"));
        var replay = service.visitWild(USER, 1L, fight, null);
        assertEquals(2, replay.get("wildRevision"));
        assertEquals(report.loot(), ((HomesteadCampaign.Report) replay.get("battleReport")).loot());
        assertEquals(999995L, player.getCoins());
        assertEquals(4L, items.get(3).getQty());
        assertEquals(4 - report.waves().size(), ((HomesteadTrail.Supply) replay.get("trailSupply")).charges());
        var changed = new HomesteadWildDTO(1, 0L, "FIGHT", "0", "GALE", "B", true);
        var stale = service.visitWild(USER, 1L, changed, null);
        assertFalse(stale.containsKey("battleReport"));
        assertEquals(2, stale.get("wildRevision"));
        assertEquals(999995L, player.getCoins());
        var refine = new HomesteadWildDTO(2, 1L, "REFINE", "0", "GALE", "A", false);
        assertNotNull(service.visitWild(USER, 1L, refine, null).get("wildReceipt"));
        assertFalse(service.visitWild(USER, 1L, refine, null).containsKey("wildReceipt"));
        assertEquals(List.of(2L, 3L, 2L, 3L, 4L), items.stream().map(HomesteadItem::getQty).toList());
    }

    @Test
    void wildBatchChecksAllInputsBeforeRefiningAndOnlyCountsTheWeeklyWorkOnce() {
        metaRow(currentEpoch()).setUpgrades("{\"OPEN_WILD\":1}");
        for (String code : List.of("WILD_DROP_0", "P2_WOOD_T1_WORK_ITEM", "P2_WOOD_T1_FIELD_ITEM", "P2_DRINK_T1_1")) {
            var item = new HomesteadItem();
            item.setUserId(USER);
            item.setItemCode(code);
            item.setQty(8L);
            items.add(item);
        }
        var batch = new HomesteadWildDTO(0, 0L, "REFINE", "0", "GALE", "A", false, 7);
        for (var amount : List.of(-1, 0, 9, 100)) {
            var invalid = new HomesteadWildDTO(0, 0L, "REFINE", "0", "GALE", "A", false, amount);
            assertThrows(com.ihomy.common.BizException.class, () -> service.visitWild(USER, 1L, invalid, null));
        }
        var notRefine = new HomesteadWildDTO(0, 0L, "FIGHT", "0", "GALE", "A", false, 2);
        assertThrows(com.ihomy.common.BizException.class, () -> service.visitWild(USER, 1L, notRefine, null));
        assertTrue(items.stream().allMatch(item -> item.getQty() == 8L));
        var result = service.visitWild(USER, 1L, batch, null);
        assertNotNull(result.get("wildReceipt"));
        assertEquals(1, result.get("wildRevision"));
        var weekly = (Map<?, ?>) result.get("weekly");
        var craft = ((List<?>) weekly.get("rows")).stream().map(row -> (Map<?, ?>) row)
                .filter(row -> "CRAFT".equals(row.get("skill"))).findFirst().orElseThrow();
        assertEquals(7, craft.get("progress"));
        assertFalse(service.visitWild(USER, 1L, batch, null).containsKey("wildReceipt"));
        assertEquals(List.of(1L, 1L, 15L, 15L), items.stream().map(HomesteadItem::getQty).toList());
        assertEquals(1_000_000L, player.getCoins());
    }

    @Test
    void wildMissingIngredientsAndInvalidMapNeverSpendCoinsOrNotes() {
        var saved = metaRow(currentEpoch());
        saved.setUpgrades("{\"PARALLEL\":1,\"OPEN_WILD\":1,\"WILD_SCOUT_0\":1}");
        for (var dto : List.of(new HomesteadWildDTO(0, 0L, "FIGHT", "1", "GALE", "A", true),
                new HomesteadWildDTO(0, 0L, "FIGHT", "4", "GALE", "A", false),
                new HomesteadWildDTO(0, 0L, "REFINE", "0", "GALE", "A", false),
                new HomesteadWildDTO(0, 0L, "COOK", "GALE", "GALE", "A", false))) {
            assertThrows(com.ihomy.common.BizException.class, () -> service.visitWild(USER, 1L, dto, null));
        }
        assertEquals(1_000_000L, player.getCoins());
        assertTrue(saved.getUpgrades().contains("\"WILD_SCOUT_0\":1"));
    }

    @Test
    void workAndBattleOpenOnlyTheEarnedTrailPatternAndNeverSpendTwiceOnReplay() {
        var saved = metaRow(currentEpoch());
        saved.setUpgrades("{\"PARALLEL\":1,\"OPEN_TRAIL\":1,\"QUAY_WOOD\":1}");
        for (String code : List.of("SMALL_TIMBER", "RABBIT_FUR", "P2_WOOD_T1_FIELD_ITEM", "P2_DRINK_T1_1",
                "P2_WOOD_T1_WORK_ITEM", "P2_FORAGE_T1_CARE_ITEM")) {
            var item = new HomesteadItem();
            item.setUserId(USER);
            item.setItemCode(code);
            item.setQty("SMALL_TIMBER".equals(code) ? 0L : 3L);
            items.add(item);
        }
        service.startAction(USER, 1L, "G2_WOOD_T1_MAIN", 6, null);
        player.setLastSettleAt(LocalDateTime.now().minusMinutes(10));
        var state = service.state(USER, 1L);
        assertTrue(items.getFirst().getQty() >= 4);
        var request = new HomesteadTrailDTO((int) state.get("trailRevision"), "TRAIL_PACK", "WOOD_1", 1);
        var packed = service.visitTrail(USER, 1L, request, null);
        assertNotNull(packed.get("trailReceipt"));
        assertFalse(service.visitTrail(USER, 1L, request, null).containsKey("trailReceipt"));
        assertEquals(2L, items.get(2).getQty());
        assertEquals(2L, items.get(3).getQty());
        var equipped = service.visitTrail(USER, 1L,
                new HomesteadTrailDTO((int) packed.get("trailRevision"), "TRAIL_EQUIP", "WOOD", 1), null);
        assertEquals(4, ((HomesteadTrail.Supply) equipped.get("trailSupply")).charges());
        var duel = service.challenge(USER, 1L, "HUNT_1", "HUNT_RABBIT", 0L, null);
        var report = (HomesteadCampaign.Report) duel.get("battleReport");
        assertTrue(report.won());
        assertEquals("WOOD", report.waves().getFirst().supply().skill());
        assertEquals(3, report.waves().getFirst().supply().left());
        var replay = service.challenge(USER, 1L, "HUNT_1", "HUNT_RABBIT", 0L, null);
        assertEquals(3, ((HomesteadTrail.Supply) replay.get("trailSupply")).charges());
        assertEquals(report, replay.get("battleReport"));
        var claim = new HomesteadTrailDTO((int) replay.get("trailRevision"), "TRAIL_CLAIM", "WOOD", 1);
        var paid = service.visitTrail(USER, 1L, claim, null);
        assertNull(((HomesteadTrailBook.Prize) paid.get("trailReceipt")).blueprint());
        assertEquals(3L, items.get(2).getQty());
        assertFalse(service.visitTrail(USER, 1L, claim, null).containsKey("trailReceipt"));
        var learned = (java.util.Set<?>) service.blueprints(USER, 1L).get("learned");
        assertFalse(learned.contains("BP_TRAIL_WOOD_A"));
        assertFalse(learned.contains("BP_TRAIL_WOOD_B"));
        assertFalse(learned.contains("BP_TRAIL_STONE_A"));
        var test = new HomesteadTrailDTO((int) paid.get("trailRevision"), "TRAIL_STUDY", "WOOD", 1);
        var trained = service.visitTrail(USER, 1L, test, null);
        assertEquals(1, ((HomesteadTrail.Supply) trained.get("trailSupply")).rank());
        var wood = ((List<?>) trained.get("skills")).stream().map(row -> (Map<?, ?>) row)
                .filter(row -> "WOOD".equals(row.get("code"))).findFirst().orElseThrow();
        assertEquals(50, wood.get("trailSpeedBp"));
        assertEquals(50, ((Map<?, ?>) wood.get("riverBonus")).get("speedBp"));
        assertEquals(1, new ObjectMapper().readTree(saved.getUpgrades()).get("PARALLEL").asInt());
        assertEquals(2L, items.get(4).getQty());
        assertEquals(2L, items.get(5).getQty());
        var build = new HomesteadTrailDTO((int) trained.get("trailRevision"), "TRAIL_BUILD", "TRADE", 1);
        assertThrows(com.ihomy.common.BizException.class, () -> service.visitTrail(USER, 1L, build, null));
        assertFalse(saved.getUpgrades().contains("TRAIL_CAMP_TRADE"));
        assertEquals(2L, items.get(4).getQty());
        items.get(4).setQty(8L);
        var ticket = new HomesteadItem();
        ticket.setUserId(USER);
        ticket.setItemCode("TRADE_RUSH");
        ticket.setQty(2L);
        items.add(ticket);
        var built = service.visitTrail(USER, 1L, build, null);
        assertNotNull(built.get("trailReceipt"));
        assertTrue(saved.getUpgrades().contains("TRAIL_CAMP_TRADE"));
        assertFalse(service.visitTrail(USER, 1L, build, null).containsKey("trailReceipt"));
        assertEquals(1L, ticket.getQty());
        assertEquals(2L, items.get(4).getQty());
    }

    @ParameterizedTest
    @CsvSource({"true", "false"})
    void restoringAndSailingShareTheLockedInventoryWithoutOverwritingQuestUpgrades(boolean win) {
        var saved = metaRow(currentEpoch());
        saved.setUpgrades("{\"PARALLEL\":1,\"OPEN_RIVER\":1}");
        Map.of("SMALL_TIMBER", 72L, "PINE_TWIG", 24L, "P2_WOOD_T1_FIELD_ITEM", 0L, "RIVER_MAT_REEDS", 0L, "REPAIR_STONE", 0L).forEach((code, qty) -> {
            var item = new HomesteadItem();
            item.setUserId(USER);
            item.setQty(qty);
            item.setItemCode(code);
            items.add(item);
        });
        var river = service.river(USER, 1L);
        int day = (int) river.get("day");
        var restore = new HomesteadRiverDTO(0, day, "QUAY_RESTORE", "WOOD", 1);
        var result = service.visitRiver(USER, 1L, restore, null);
        assertEquals(1, result.get("riverRevision"));
        assertNotNull(result.get("riverReceipt"));
        var boosted = ((List<?>) result.get("skills")).stream().map(row -> (Map<?, ?>) row)
                .filter(row -> row.containsKey("riverBonus")).toList();
        assertEquals(1, boosted.size());
        assertEquals("WOOD", boosted.getFirst().get("code"));
        assertEquals(50, ((Map<?, ?>) boosted.getFirst().get("riverBonus")).get("speedBp"));
        assertFalse(service.visitRiver(USER, 1L, restore, null).containsKey("riverReceipt"));
        assertEquals(4L, items.stream().filter(item -> item.getItemCode().equals("SMALL_TIMBER")).findFirst().orElseThrow().getQty());
        var sail = new HomesteadRiverDTO(1, day, "VOY_SAIL", "REEDS:WOOD", 1);
        service.visitRiver(USER, 1L, sail, null);
        assertEquals(2L, items.stream().mapToLong(HomesteadItem::getQty).sum());
        var initial = (tools.jackson.databind.node.ObjectNode) new ObjectMapper().readTree(saved.getUpgrades());
        initial.put("VOY_TRIP_SEED", 19);
        saved.setUpgrades(new ObjectMapper().writeValueAsString(initial));
        var reloaded = service.river(USER, 1L);
        var trip = (HomesteadVoyage.Trip) ((Map<?, ?>) reloaded.get("voyage")).get("trip");
        assertEquals("WOOD", trip.crew());
        assertEquals(1, trip.crewLevel());
        assertEquals(2, reloaded.get("version"));
        var json = new ObjectMapper();
        var cells = json.valueToTree(trip).get("cells");
        int work = cells.get(1).get("kind").asString().equals("WORK") ? 1 : 9;
        var pick = new HomesteadRiverDTO(2, day, "VOY_CELL", work + ":WORK", 1);
        var started = service.visitRiver(USER, 1L, pick, null);
        assertTrue(json.valueToTree(started).at("/river/voyage/trip/work/rounds").isEmpty());
        assertEquals(0, json.valueToTree(started).at("/river/voyage/trip/step").asInt());
        assertEquals(2L, items.stream().mapToLong(HomesteadItem::getQty).sum());
        var settleWork = new HomesteadRiverDTO(3, day, "VOY_CELL", work + ":SETTLE", 1);
        var underway = (tools.jackson.databind.node.ObjectNode) json.readTree(saved.getUpgrades());
        underway.put("VOY_TRIP_JOB_DAY", underway.get("VOY_TRIP_JOB_DAY").asInt() - 1);
        saved.setUpgrades(json.writeValueAsString(underway));
        var picked = service.visitRiver(USER, 1L, settleWork, null);
        assertFalse(service.visitRiver(USER, 1L, settleWork, null).containsKey("riverReceipt"));
        var challenge = json.valueToTree(picked.get("riverReceipt")).get("challenge");
        assertTrue(challenge.get("won").asBoolean());
        assertTrue(challenge.get("xp").asLong() > 0);
        var wood = ((List<?>) picked.get("skills")).stream().map(row -> (Map<?, ?>) row)
                .filter(row -> "WOOD".equals(row.get("code"))).findFirst().orElseThrow();
        assertEquals(challenge.get("xp").asLong(), ((Number) wood.get("xp")).longValue());
        assertFalse(service.visitRiver(USER, 1L, pick, null).containsKey("riverReceipt"));
        var continued = (HomesteadVoyage.Trip) ((Map<?, ?>) service.river(USER, 1L).get("voyage")).get("trip");
        assertEquals(1, continued.step());
        assertEquals(work, continued.position());
        // Restore a save with all intermediate hexes cleared and verify the actual crafting unlock on arrival.
        var nearEnd = (tools.jackson.databind.node.ObjectNode) json.readTree(saved.getUpgrades());
        int seed = java.util.stream.IntStream.range(1, 200).filter(n ->
                (Long.remainderUnsigned(com.ihomy.homestead.core.HomesteadLoot.base(USER, "VOY_PATTERN_REEDS_" + n, 1), 100) < 20) == win)
                .findFirst().orElseThrow();
        nearEnd.put("VOY_TRIP_SEED", seed);
        nearEnd.put("VOY_TRIP_INN", 2);
        nearEnd.put("VOY_TRIP_ROW_0", (1 << 27) - 2);
        nearEnd.put("VOY_TRIP_ROW_1", (1 << 27) - 1);
        nearEnd.put("VOY_TRIP_ROW_2", (1 << 26) - 1);
        saved.setUpgrades(json.writeValueAsString(nearEnd));
        var arrival = new HomesteadRiverDTO(4, day, "VOY_CELL", "80:ARRIVE", 1);
        assertNotNull(service.visitRiver(USER, 1L, arrival, null).get("riverReceipt"));
        assertFalse(service.visitRiver(USER, 1L, arrival, null).containsKey("riverReceipt"));
        assertEquals(win, player.getCraftBlueprints() != null && player.getCraftBlueprints().contains("BP_RIVER_REEDS"));
        var route = (HomesteadVoyage.RouteView) ((List<?>) ((Map<?, ?>) service.river(USER, 1L).get("voyage")).get("routes")).getFirst();
        assertEquals(win, route.commission().pattern());
        assertEquals(1, route.commission().completed());
        assertEquals(20, route.supplies().getFirst().patternPercent());
        var before = json.valueToTree(service.river(USER, 1L));
        service.adjustDevVoyage(USER, 1L, 100);
        var added = json.valueToTree(service.river(USER, 1L));
        assertEquals(100 + before.at("/voyageShop/shells").asInt(), added.at("/voyageShop/shells").asInt());
        assertEquals(0, added.at("/voyage/remaining").asInt());
        service.adjustDevVoyage(USER, 1L, null);
        var reset = json.valueToTree(service.river(USER, 1L));
        assertEquals(1, reset.at("/voyage/remaining").asInt());
        assertEquals(added.get("voyageShop"), reset.get("voyageShop"));
        assertEquals(before.at("/voyage/last"), reset.at("/voyage/last"));
        assertEquals(2L, items.stream().filter(row -> "RIVER_MAT_REEDS".equals(row.getItemCode())).mapToLong(HomesteadItem::getQty).sum());
        var progress = new ObjectMapper().readTree(saved.getUpgrades());
        assertEquals(1, progress.get("PARALLEL").asInt());
        assertEquals(1, progress.get("QUAY_WOOD").asInt());
    }

    @Test
    void retiredDeliveryAndStockAreDeletedBeforeOfflineWork() {
        long epoch = currentEpoch();
        metaRow(epoch);
        var old = activePracticeRow(0, epoch, "DIG_GRAPHITE", 40);
        old.setType(QuestDef.TYPE_DELIVER);
        old.setTargetCode("STONE");
        old.setItemCode("GRAPHITE");
        var current = activePracticeRow(1, epoch, "G2_WOOD_T1_A", 10);
        current.setProgress(2);
        var stock = new HomesteadItem();
        stock.setId(123L);
        stock.setUserId(USER);
        stock.setItemCode("GRAPHITE");
        stock.setQty(40L);
        items.add(stock);
        player.setActionCode("DIG_GRAPHITE");
        player.setLastSettleAt(LocalDateTime.now().minusHours(1));
        player.setActionQueue("""
                [{"action":"DIG_GRAPHITE","times":10,"done":0},{"action":"G2_WOOD_T1_A","times":10,"done":0,"paced":true},
                 {"action":"COOK_RICE","times":2,"done":0}]
                """);
        var board = (Map<?, ?>) service.state(USER, 1L).get("quest");
        verify(questStates).delete(any());
        verify(inventory).deleteById(123L);
        assertEquals(1, ((List<?>) board.get("slots")).size());
        assertEquals(2, current.getProgress());
        assertEquals("G2_WOOD_T1_A", player.getActionCode());
        assertFalse(player.getActionQueue().contains("DIG_GRAPHITE"));
        assertFalse(player.getActionQueue().contains("COOK_RICE"));
        assertThrows(com.ihomy.common.BizException.class,
                () -> service.startAction(USER, 1L, "DIG_GRAPHITE", 1, null));
    }

    @Test
    void deliveryRequiresOnlyTheNamedItem() {
        long epoch = currentEpoch();
        metaRow(epoch);
        var quest = idleRow(0, epoch, 0);
        quest.setState(QuestDef.STATE_ACTIVE);
        quest.setType(QuestDef.TYPE_DELIVER);
        quest.setQuestCode("Q_DELIVER_C");
        quest.setRarity(QuestBoard.RARITY_COMMON);
        quest.setTargetCode("CRAFT");
        quest.setActionCode("P2_WOOD_T1_FIELD");
        quest.setItemCode("P2_WOOD_T1_FIELD_ITEM");
        quest.setTarget(3);
        var group = content.production().deliveryGroup(quest.getItemCode());
        var codes = List.of(quest.getItemCode(), group.items().stream().filter(c -> !c.equals(quest.getItemCode())).findFirst().orElseThrow(), "P2_WOOD_T1_WORK_ITEM", "P2_WOOD_T2_FIELD_ITEM");
        for (String code : codes) {
            var item = new HomesteadItem();
            item.setUserId(USER);
            item.setItemCode(code);
            item.setQty(2L);
            items.add(item);
        }
        var board = (Map<?, ?>) service.state(USER, 1L).get("quest");
        var slot = (Map<?, ?>) ((List<?>) board.get("slots")).getFirst();
        var offer = (Map<?, ?>) slot.get("quest");
        assertEquals(false, offer.get("claimable"));
        assertEquals(quest.getItemCode(), offer.get("item"));
        assertEquals(false, offer.containsKey("purpose"));
        items.stream().filter(it -> quest.getItemCode().equals(it.getItemCode())).findFirst().orElseThrow().setQty(3L);
        service.claimQuest(USER, 1L, 0, null);
        assertEquals(List.of(0L, 2L, 2L, 2L), items.stream().filter(it -> codes.contains(it.getItemCode())).map(HomesteadItem::getQty).toList());
        verify(questStates).delete(any());
    }

    @Test
    void maxTasksUpgradeFollowsLadderAndCapsAtFifty() {
        var meta = metaRow(currentEpoch());
        player.setTaskToken(5_000);
        int[] prices = {25, 30, 35, 45, 50};
        int spent = 0;
        for (int level = 0; level < 7; level++) {
            var quest = (Map<?, ?>) service.upgradeQuest(USER, 1L, "MAX_TASKS", level, null).get("quest");
            spent += prices[Math.min(level, prices.length - 1)];
            assertEquals(10 + level + 1, quest.get("maxTasks"), "每级只增加一格任务");
            assertEquals(5_000 - spent, player.getTaskToken(), "按价目扣任务凭证");
            assertEquals(level + 1, new ObjectMapper().readTree(meta.getUpgrades()).get("MAX_TASKS").asInt());
        }
        for (int level = 7; level < 40; level++) {
            service.upgradeQuest(USER, 1L, "MAX_TASKS", level, null);
        }
        assertEquals(40, new ObjectMapper().readTree(meta.getUpgrades()).get("MAX_TASKS").asInt());
        var maxed = (Map<?, ?>) service.state(USER, 1L).get("quest");
        assertEquals(50, maxed.get("maxTasks"), "任务列表最多扩到 50 条");
        assertThrows(com.ihomy.common.BizException.class,
                () -> service.upgradeQuest(USER, 1L, "MAX_TASKS", 40, null), "满 50 条后不能再扩容");
    }

    @Test
    void blockSlotsUseSeparateLadderAndCombatSlotCostsTwoHundred() {
        metaRow(currentEpoch());
        player.setTaskToken(3_000);
        int[] prices = {50, 75, 100, 125, 150, 150, 150, 150, 150};
        int spent = 0;
        for (int level = 0; level < 9; level++) {
            var quest = (Map<?, ?>) service.upgradeQuest(USER, 1L, "BLOCK_CAP", level, null).get("quest");
            spent += prices[level];
            assertEquals(level + 1, quest.get("blockSkillSlots"));
            assertEquals(level + 1, quest.get("blockOwned"));
            assertEquals(3_000 - spent, player.getTaskToken());
            int nextPrice = prices[Math.min(level + 1, prices.length - 1)];
            var offer = ((List<Map<?, ?>>) quest.get("exchange")).stream()
                    .filter(row -> "BLOCK_CAP".equals(row.get("code"))).findFirst().orElseThrow();
            assertEquals(nextPrice, offer.get("tokens"));
        }
        assertThrows(com.ihomy.common.BizException.class,
                () -> service.upgradeQuest(USER, 1L, "BLOCK_CAP", 9, null), "前 9 格技能槽已满");
        var combat = (Map<?, ?>) service.upgradeQuest(USER, 1L, "COMBAT_BLOCK", 0, null).get("quest");
        assertEquals(3_000 - spent - 200, player.getTaskToken(), "解锁讨伐屏蔽需 200 凭证");
        assertEquals(9, combat.get("blockSkillSlots"));
        assertEquals(10, combat.get("blockOwned"));
        assertEquals(true, combat.get("combatBlockUnlocked"));
        assertEquals(false, combat.get("combatBlock"), "解锁后默认仍不屏蔽,由玩家决定");
        assertThrows(com.ihomy.common.BizException.class,
                () -> service.upgradeQuest(USER, 1L, "COMBAT_BLOCK", 1, null), "讨伐屏蔽只需解锁一次");
    }

    @Test
    void blockSlotSelectionsPersistAndValidate() {
        var meta = metaRow(currentEpoch());
        meta.setUpgrades("{\"BLOCK_CAP\":2}");
        assertThrows(com.ihomy.common.BizException.class,
                () -> service.setQuestCombatBlock(USER, 1L, true, null), "未解锁不能屏蔽讨伐");
        service.setQuestBlockSlot(USER, 1L, 0, "WOOD", null);
        assertTrue(meta.getBlockSlots().contains("\"WOOD\""));
        var quest = (Map<?, ?>) service.state(USER, 1L).get("quest");
        assertEquals(1, quest.get("blocks"));
        assertEquals(2, quest.get("blockSkillSlots"));
        var slots = (List<Map<?, ?>>) quest.get("blockSlots");
        assertEquals("WOOD", slots.get(0).get("skillCode"));
        assertEquals(true, slots.get(0).get("unlocked"));
        assertEquals(false, slots.get(2).get("unlocked"));
        assertThrows(com.ihomy.common.BizException.class,
                () -> service.setQuestBlockSlot(USER, 1L, 1, "WOOD", null), "同一技能不能占两个槽");
        assertThrows(com.ihomy.common.BizException.class,
                () -> service.setQuestBlockSlot(USER, 1L, 2, "COOKING", null), "未解锁的槽不能选技能");
        assertThrows(com.ihomy.common.BizException.class,
                () -> service.setQuestBlockSlot(USER, 1L, 1, "TRADE", null), "只能屏蔽采集/加工/精炼技能");
        service.setQuestBlockSlot(USER, 1L, 1, "COOKING", null);
        service.setQuestBlockSlot(USER, 1L, 0, null, null);
        var after = (List<Map<?, ?>>) ((Map<?, ?>) service.state(USER, 1L).get("quest")).get("blockSlots");
        assertNull(after.get(0).get("skillCode"), "清空槽后不再屏蔽该技能");
        assertEquals("COOKING", after.get(1).get("skillCode"));
        assertTrue(meta.getBlockSlots().contains("COOKING"));
    }

    @Test
    void combatBlockTogglesFreelyAfterUnlock() {
        var meta = metaRow(currentEpoch());
        meta.setUpgrades("{\"COMBAT_BLOCK\":1}");
        service.setQuestCombatBlock(USER, 1L, true, null);
        var blocked = (Map<?, ?>) service.state(USER, 1L).get("quest");
        assertEquals(true, blocked.get("combatBlock"));
        assertEquals(1, blocked.get("blocks"));
        assertTrue(meta.getBlockSlots().contains("\"combat\":true"));
        service.setQuestCombatBlock(USER, 1L, false, null);
        var free = (Map<?, ?>) service.state(USER, 1L).get("quest");
        assertEquals(false, free.get("combatBlock"));
        assertEquals(0, free.get("blocks"));
    }

    @Test
    void blockedSkillsAndCombatOnlyAffectFutureOffers() {
        var meta = metaRow(currentEpoch());
        meta.setUpgrades("{\"BLOCK_CAP\":1,\"COMBAT_BLOCK\":1}");
        meta.setBlockSlots("{\"slots\":[\"WOOD\"],\"combat\":true}");
        long epoch = currentEpoch();
        var accepted = activePracticeRow(0, epoch, "G2_WOOD_T1_A", 1);
        accepted.setTargetCode("WOOD");
        for (int slot = 1; slot < 10; slot++) {
            idleRow(slot, epoch - 1, 0);
        }
        var quest = (Map<?, ?>) service.state(USER, 1L).get("quest");
        var slots = (List<Map<?, ?>>) quest.get("slots");
        var kept = slots.stream().map(row -> (Map<?, ?>) row)
                .filter(row -> ((Number) row.get("slot")).intValue() == 0).findFirst().orElseThrow();
        assertEquals("WOOD", ((Map<?, ?>) kept.get("quest")).get("targetCode"), "已接任务快照不受后续屏蔽影响");
        for (var row : slots) {
            if (((Number) row.get("slot")).intValue() == 0) continue;
            var offer = (Map<?, ?>) row.get("quest");
            assertNotEquals("WOOD", offer.get("targetCode"), "新任务不再出现被屏蔽技能");
            assertNotEquals(QuestDef.TYPE_HUNT, offer.get("type"), "屏蔽讨伐后新任务不再是讨伐单");
        }
    }

    private static long currentEpoch() {
        QuestDef.Board board = new HomesteadContent().questContent().board();
        LocalDateTime at = LocalDateTime.now(ZoneId.systemDefault());
        return QuestBoard.spawnEpochOf(at.toLocalDate(), at.getHour(), board);
    }

    private HomesteadQuestMeta metaRow(long lastSpawnEpoch) {
        HomesteadQuestMeta row = new HomesteadQuestMeta();
        row.setUserId(USER);
        row.setBlocks(0);
        row.setLastSpawnEpoch(lastSpawnEpoch);
        meta.add(row);
        return row;
    }

    private HomesteadQuestState activePracticeRow(int slot, long spawnEpoch, String actionCode, int target) {
        var row = idleRow(slot, spawnEpoch, 0);
        row.setState(QuestDef.STATE_ACTIVE);
        row.setType(QuestDef.TYPE_PRACTICE);
        row.setActionCode(actionCode);
        row.setTargetCode("WOOD");
        row.setQuestCode("Q_PRACTICE_C");
        row.setRarity(QuestBoard.RARITY_COMMON);
        row.setTarget(target);
        row.setProgress(0);
        row.setHits(0);
        row.setMinutes(30);
        row.setCoins(10L);
        row.setTokens(1);
        row.setAcceptedAt(LocalDateTime.now());
        return row;
    }

    @Test
    void sameWorkQuestsAdvanceOneAfterAnother() {
        long epoch = currentEpoch();
        metaRow(epoch);
        var first = activePracticeRow(0, epoch, "G2_WOOD_T1_A", 2);
        var second = activePracticeRow(1, epoch, "G2_WOOD_T1_A", 3);
        service.startAction(USER, 1L, "G2_WOOD_T1_A", 3, null);
        player.setLastSettleAt(LocalDateTime.now().minusSeconds(10));
        service.state(USER, 1L);
        assertEquals(2, first.getProgress(), "先在第一条上做满");
        assertEquals(1, second.getProgress(), "溢出的那一次才轮到第二条,不再两条一起涨");
    }

    private HomesteadQuestState idleRow(int slot, long spawnEpoch, int nonce) {
        HomesteadQuestState row = new HomesteadQuestState();
        row.setUserId(USER);
        row.setSlot(slot);
        row.setState(QuestDef.STATE_IDLE);
        row.setSpawnEpoch(spawnEpoch);
        row.setNonce(nonce);
        row.setBlocked(0);
        rows.add(row);
        return row;
    }

    @Test
    void huntQuestCreditsProfessionExperienceWithItsReceipt() {
        long epoch = currentEpoch();
        var quest = idleRow(0, epoch, 0);
        metaRow(epoch);
        quest.setState(QuestDef.STATE_ACTIVE);
        quest.setType(QuestDef.TYPE_HUNT);
        quest.setTargetCode("HUNT_1");
        quest.setActionCode("HUNT_RABBIT");
        quest.setQuestCode("DUEL_HUNT");
        quest.setRarity(QuestBoard.RARITY_COMMON);
        quest.setTarget(3);
        quest.setProgress(3);
        var state = service.claimQuest(USER, 1L, 0, null);
        var claim = (Map<?, ?>) state.get("questClaim");
        var awarded = (Map<?, ?>) claim.get("professionXp");
        assertEquals(7, awarded.size());
        assertEquals(awarded.values().stream().mapToLong(value -> ((Number) value).longValue()).sum(),
                ((Number) claim.get("xp")).longValue());
        assertTrue(((Number) awarded.get("MELEE")).longValue() > 0);
        var saved = new ObjectMapper().readTree(player.getProfessions());
        assertEquals(((Number) awarded.get("MELEE")).intValue(), saved.get("xp").get("MELEE").asInt());
        verify(questStates).delete(any());
    }

    @ParameterizedTest
    @CsvSource({"R,RARE,1", "E,EPIC,2"})
    void highDifficultyPracticePaysTaskCrystals(String band, String rarity, long crystals) {
        long epoch = currentEpoch();
        var quest = idleRow(0, epoch, 0);
        metaRow(epoch);
        quest.setQuestCode("Q_PRACTICE_" + band);
        quest.setType(QuestDef.TYPE_PRACTICE);
        quest.setRarity(rarity);
        quest.setState(QuestDef.STATE_ACTIVE);
        quest.setTarget(3);
        quest.setProgress(3);
        var state = service.claimQuest(USER, 1L, 0, null);
        var claim = (Map<?, ?>) state.get("questClaim");
        assertEquals(crystals, ((Map<?, ?>) claim.get("materials")).get(QuestDef.TASK_CRYSTAL));
    }

    @Test
    void upgradeChangesIntervalWithoutCatchingUpOldEpochsAndRetriesAreFree() {
        var meta = metaRow(currentEpoch());
        player.setTaskToken(300);
        var before = (Map<?,?>) service.upgradeQuest(USER, 1L, "SPAWN", 0, null).get("quest");
        assertEquals(6, before.get("spawnHours"));
        assertTrue(meta.getUpgrades().contains("SPAWN"));
        assertEquals(200, player.getTaskToken());
        service.upgradeQuest(USER, 1L, "SPAWN", 0, null);
        assertEquals(200, player.getTaskToken());
        var upgraded = (Map<?,?>) service.upgradeQuest(USER, 1L, "SPAWN", 1, null).get("quest");
        assertEquals(4, upgraded.get("spawnHours"));
        assertEquals(0, player.getTaskToken());
        verify(questStates, never()).insert(any(HomesteadQuestState.class));
    }

    @Test
    void giftConsumesPointsOnceAndRollsFromPersistedSequence() {
        metaRow(currentEpoch());
        player.setQuestPoints(100);
        var state = service.openQuestGift(USER, 1L, 0, null);
        var claim = (Map<?,?>) state.get("questClaim");
        assertEquals("GIFT", claim.get("kind"));
        var actual = QuestBoard.gift(USER, 0, content.questContent().giftPool());
        assertEquals(actual.coins(), claim.get("coins"));
        assertEquals(Map.of(QuestDef.TASK_CRYSTAL, (long) actual.crystals(), actual.item(), 1L), claim.get("materials"));
        assertEquals(actual.tokens(), player.getTaskToken());
        assertEquals(50, player.getQuestPoints());
        service.openQuestGift(USER, 1L, 0, null);
        assertEquals(1L, player.getGiftSeq());
        assertEquals(50, player.getQuestPoints());
        assertEquals(actual.tokens(), player.getTaskToken());
    }

    @Test
    void firstVisitSpawnsExactlyOneTaskAndThenWaitsForTheNextRound() {
        metaRow(0);
        service.state(USER, 1L);
        verify(questStates, times(1)).insert(any(HomesteadQuestState.class));
    }

    @Test
    void missedRoundsCatchUpOneByOneUntilTheListIsFull() {
        metaRow(currentEpoch() - 2);
        service.state(USER, 1L);
        var inserted = org.mockito.ArgumentCaptor.forClass(HomesteadQuestState.class);
        verify(questStates, times(2)).insert(inserted.capture());
        var slots = inserted.getAllValues().stream().map(HomesteadQuestState::getSlot).sorted().toList();
        assertEquals(List.of(0, 1), slots, "两个错过的轮次各补一条,占最小空行");
    }

    @Test
    void fullListStopsSpawningEvenAfterSeveralRounds() {
        long epoch = currentEpoch();
        for (int slot = 0; slot < content.questContent().board().maxTasks(); slot++) {
            idleRow(slot, epoch - 4, 0);
        }
        metaRow(epoch - 4);
        service.state(USER, 1L);
        verify(questStates, never()).insert(any(HomesteadQuestState.class));
    }

    @Test
    void deletingAnIdleTaskFreesItsRow() {
        long epoch = currentEpoch();
        idleRow(3, epoch, 0);
        metaRow(epoch);
        service.deleteQuest(USER, 1L, 3, null);
        verify(questStates).delete(any());
    }

    @Test
    void refreshCostDoublesWithPreviousRefreshCount() {
        long epoch = currentEpoch();
        idleRow(0, epoch, 1);
        metaRow(epoch);
        long base = content.questContent().board().refreshCoins();
        service.refreshQuest(USER, 1L, 0, null);
        assertEquals(1_000_000L - base * 2, player.getCoins(), "第二次刷新按基础价 ×2 收费");
        assertEquals(2, rows.getFirst().getNonce(), "刷新次数累加后下一次更贵");
    }

    @Test
    void spawnedTasksAreAcceptedAutomatically() {
        long epoch = currentEpoch();
        idleRow(0, epoch, 0);
        metaRow(epoch);
        var state = service.state(USER, 1L);
        var quest = (Map<?, ?>) state.get("quest");
        var slot = (Map<?, ?>) ((List<?>) quest.get("slots")).getFirst();
        assertEquals(QuestDef.STATE_ACTIVE, slot.get("state"), "刷新出来的任务直接就是已接状态");
        assertNotNull(slot.get("quest"));
        verify(questStates, atLeastOnce()).update(any(), any());
    }

    @Test
    void acceptedTasksCanBeDeleted() {
        long epoch = currentEpoch();
        HomesteadQuestState row = idleRow(0, epoch, 0);
        row.setState(QuestDef.STATE_ACTIVE);
        metaRow(epoch);
        service.deleteQuest(USER, 1L, 0, null);
        verify(questStates).delete(any());
    }

    @Test
    void questViewPublishesTheAccumulatingListHeader() {
        long epoch = currentEpoch();
        idleRow(5, epoch, 0);
        idleRow(2, epoch - 1, 0);
        metaRow(epoch);
        var state = service.state(USER, 1L);
        var quest = (Map<?, ?>) state.get("quest");
        assertEquals(2, quest.get("count"));
        assertEquals(10, quest.get("maxTasks"));
        assertEquals(50, quest.get("maxTasksMax"));
        assertEquals(10, quest.get("blockMax"));
        assertEquals(9, quest.get("blockSkillSlotMax"));
        assertEquals(8, quest.get("spawnHours"));
        var slots = (List<?>) quest.get("slots");
        assertEquals(2, slots.size(), "空行不再是空卡,只列真实存在的任务");
    }

    @Test
    void questViewSortsBySkillAndBattleOrder() {
        long epoch = currentEpoch();
        metaRow(epoch);
        var hunt = activePracticeRow(0, epoch, "HUNT_RABBIT", 1);
        hunt.setType(QuestDef.TYPE_HUNT);
        hunt.setTargetCode("HUNT_1");
        var lateSkill = activePracticeRow(1, epoch, "BOIL_WATER", 1);
        lateSkill.setTargetCode("COOKING");
        var earlySkill = activePracticeRow(2, epoch, "G2_WOOD_T1_A", 1);
        earlySkill.setTargetCode("WOOD");
        var quest = (Map<?, ?>) service.state(USER, 1L).get("quest");
        var slots = (List<?>) quest.get("slots");
        assertEquals(3, slots.size());
        assertEquals(List.of(2, 1, 0), slots.stream()
                .map(slot -> ((Number) ((Map<?, ?>) slot).get("slot")).intValue())
                .toList(), "技能任务按技能导航顺序在前,讨伐任务按地图顺序在后");
    }
}
