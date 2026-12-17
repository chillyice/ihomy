package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.entity.HomesteadItem;
import com.ihomy.entity.HomesteadPlayer;
import com.ihomy.entity.HomesteadSkill;
import com.ihomy.entity.HomesteadTool;
import com.ihomy.homestead.HomesteadConst;
import com.ihomy.homestead.content.HomesteadContent;
import com.ihomy.homestead.core.HomesteadCampaign;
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
    void startingWithTimesRunsThatManyThenFreesTheWorkSlot() {
        service.startAction(USER, 1L, "PICK_TWIG", 3, null);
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
    void enqueueRespectsSlotsAndExpandingCosts() {
        service.startAction(USER, 1L, "PICK_TWIG", 0, null);
        assertEquals(2, player.getQueueSlots(), "默认 2 格:正在做一件 + 还能排下一件");
        // 有活在干时直接能把下一件排进去
        service.enqueueAction(USER, 1L, "COOK_RICE", 5, null);
        assertEquals(2, queue().size());
        assertEquals(5, queue().get(1).times());

        var full = assertThrows(BizException.class,
                () -> service.enqueueAction(USER, 1L, "PICK_TWIG", 5, null));
        assertEquals("队列已经排满,先收工或扩容队列", full.getMessage());

        service.expandQueue(USER, 1L, null);
        assertEquals(3, player.getQueueSlots());
        assertEquals(2_000_000L - 12_000L, player.getCoins(), "2 → 3 按当前 2 格计价");

        service.enqueueAction(USER, 1L, "PICK_TWIG", 1, null);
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
        service.startAction(USER, 1L, "PICK_TWIG", 1, null);
        service.expandQueue(USER, 1L, null);
        service.expandQueue(USER, 1L, null);
        // 没有豆粉:中间这件一做就材料不够,应当让给后面那件,而不是占着队头
        service.enqueueAction(USER, 1L, "COOK_RICE", 5, null);
        service.enqueueAction(USER, 1L, "PICK_TWIG", 1, null);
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
        service.startAction(USER, 1L, "COOK_RICE", 5, null);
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
    void scenePreviewAveragesTheThreeChoicesAndOldZoneCodesKeepWorking() {
        var preview = service.actionPreview(USER, "G2_WOOD_T1_ALL");
        assertEquals(12_000L, preview.get("outputPerHour"), "(6 + 12 + 12) ÷ 3 份，每小时 1,200 次");
        service.startAction(USER, 1L, "ZONE_WOOD_T1", 3, null);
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
        assertEquals(1, rows.size(), "铜板不够就原地等,只有后面还有活才丢队头");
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
        service.startAction(USER, 1L, "PICK_TWIG", 0, null);
        service.enqueueAction(USER, 1L, "COOK_RICE", 5, null);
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
        service.startAction(USER, 1L, "PICK_TWIG", 0, null);
        service.enqueueAction(USER, 1L, "COOK_RICE", 5, null);
        assertEquals(2, queue().size(), "默认 2 格已排满");

        service.startAction(USER, 1L, "CATCH_MINNOW", 4, null);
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
        service.startAction(USER, 1L, "PICK_TWIG", 0, null);
        service.enqueueAction(USER, 1L, "COOK_RICE", 5, null);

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
        service.startAction(USER, 1L, "PICK_TWIG", 0, null);
        service.expandQueue(USER, 1L, null);
        service.enqueueAction(USER, 1L, "COOK_RICE", 5, null);
        service.enqueueAction(USER, 1L, "COOK_RICE", 7, null);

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
        service.startAction(USER, 1L, "PICK_TWIG", 0, null);
        service.enqueueAction(USER, 1L, "COOK_RICE", 5, null);
        var error = assertThrows(BizException.class, () -> service.moveQueue(USER, 1L, 0, 3, null));
        assertEquals("队列已经变了,请刷新后再试", error.getMessage());
    }

    /** 删等待中的那一格:只摘掉它,正在做的队头不受影响。 */
    @Test
    void removingAWaitingJobLeavesTheRunningOneGoing() {
        service.startAction(USER, 1L, "PICK_TWIG", 0, null);
        service.enqueueAction(USER, 1L, "COOK_RICE", 5, null);

        service.removeQueue(USER, 1L, 1, null);
        var rows = queue();
        assertEquals(1, rows.size(), "删掉的就是排第二的那格");
        assertEquals("G2_WOOD_T1_A", rows.get(0).action());
        assertEquals("G2_WOOD_T1_A", player.getActionCode(), "正在做的活不被打断");
    }

    /** 删队头:正在做的那件连同半截进度一起取消,下一格顶上开工。 */
    @Test
    void removingTheHeadCancelsItAndStartsTheNextJob() {
        service.startAction(USER, 1L, "PICK_TWIG", 0, null);
        service.enqueueAction(USER, 1L, "COOK_RICE", 5, null);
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
        service.startAction(USER, 1L, "PICK_TWIG", 0, null);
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
        service.startAction(USER, 1L, "PICK_TWIG", 0, null);
        var error = assertThrows(BizException.class, () -> service.removeQueue(USER, 1L, 2, null));
        assertEquals("队列已经变了,请刷新后再试", error.getMessage());
    }

    /** 删掉唯一的队头:队列清空回到空闲,存档写 NULL。 */
    @Test
    void removingTheOnlyJobGoesIdle() {
        service.startAction(USER, 1L, "PICK_TWIG", 0, null);
        service.removeQueue(USER, 1L, 0, null);
        assertNull(player.getActionCode());
        assertNull(player.getActionQueue(), "队列空了要写 NULL");
    }

    /** 采集在跑时「加入队列」一件制造:采集不被打断,制造排在它后面等着。 */
    @Test
    void queueingACraftBehindGatheringKeepsTheGatherGoing() {
        stubToolUpgradeReady();
        service.startAction(USER, 1L, "PICK_TWIG", 0, null);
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
        service.startAction(USER, 1L, "PICK_TWIG", 0, null);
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
        service.startAction(USER, 1L, "PICK_TWIG", 1, null);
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
