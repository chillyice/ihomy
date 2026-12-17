package com.ihomy.service;

import com.ihomy.entity.HomesteadItem;
import com.ihomy.entity.HomesteadGear;
import com.ihomy.entity.HomesteadWear;
import com.ihomy.entity.HomesteadSkill;
import com.ihomy.entity.HomesteadPlayer;
import com.ihomy.homestead.content.HomesteadContent;
import com.ihomy.homestead.core.HomesteadEngine;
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
 * 服务类工作位(换物/换钱/强化/分解/兑换/副本):开工占位、逐件补算、回执确认。
 * 只走 mock 装配,不依赖 Spring 上下文。
 */
class HomesteadServiceJobTest {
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
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final HomesteadService service = new HomesteadService(content, players, skills, items,
            tools, gears, wear, mock(HomesteadBuildingMapper.class),
            buffs, outfits, mock(HomesteadExpeditionMapper.class),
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
    void aJobTakesTheOnlyWorkSlotAndStartingGatherGivesItUp() {
        var wood = new HomesteadItem();
        wood.setItemCode("PINE_TWIG");
        wood.setQty(10L);
        when(items.selectList(any())).thenReturn(List.of(wood));
        service.startAction(USER, 1L, "PICK_TWIG", null);
        assertEquals("G2_WOOD_T1_A", player.getActionCode(), "旧采集入口继续转到同阶同物料的新工作");
        service.sell(USER, 1L, "PINE_TWIG", 10, "BARGAIN", false, null);
        assertNull(player.getActionCode(), "服务工作要独占工作位");
        var job = slot().job();
        assertEquals("TRADE", job.kind());
        assertEquals(10, job.qty());
        assertTrue(job.perMs() > 0);
        assertTrue(job.finishAt() > job.startedAt());
        service.startAction(USER, 1L, "PICK_TWIG", null);
        assertNull(player.getServiceJob(), "开工挂机要丢掉没做完的服务工作");
    }

    @Test
    void directedTradeOnlyConsumesCompletedBatchesAndPaysTheQuotedItems() {
        var wood = new HomesteadItem();
        wood.setItemCode("PINE_TWIG");
        long stock = 100L;
        wood.setQty(stock);
        when(items.selectList(any())).thenReturn(List.of(wood));
        String target = "IRON_ORE";
        assertTrue(content.swapPool(wood.getItemCode()).contains(target));
        var quote = com.ihomy.homestead.core.HomesteadTrade.directedOffer(target,
                content.item(wood.getItemCode()).sellPrice(), content.item(target).sellPrice(), 1);
        service.convert(USER, 1L, wood.getItemCode(), target, 2, false, null);
        assertEquals(stock, wood.getQty());
        var job = slot().job();
        rewind(job.perMs() + job.perMs() / 2);
        var state = service.state(USER, 1L);
        var live = (Map<?, ?>) state.get("serviceJob");
        assertEquals(1, live.get("done"));
        assertEquals(stock - quote.sourceQty(), wood.getQty());
        assertEquals(2_000_000L - quote.coins(), player.getCoins());
        var first = (Map<?, ?>) state.get("workGains");
        assertEquals((long) quote.targetQty(), first.get(target));
        assertFalse(first.containsKey(wood.getItemCode()), "消耗的材料不属于收获");

        rewind(job.perMs());
        var done = service.state(USER, 1L);
        assertNull(done.get("serviceJob"));
        assertEquals((long) quote.targetQty(), ((Map<?, ?>) done.get("workGains")).get(target),
                "末次只展示本次完成的一份，不能重复展示前一份");
        var history = service.state(USER, 1L);
        assertNotNull(history.get("serviceDone"), "尚未确认的回执仍保留");
        assertFalse(history.containsKey("workGains"), "保留旧回执不会重播收获");
    }

    @Test
    void legacyServicesCarryOnlyTheHigherSkillProgress() {
        var converted = new HomesteadSkill();
        converted.setSkillCode("CONVERT");
        converted.setLevel(35);
        converted.setXp(42L);
        var trade = new HomesteadSkill();
        trade.setSkillCode("TRADE");
        trade.setLevel(28);
        trade.setXp(62L);
        when(skills.selectList(any())).thenReturn(List.of(converted, trade));

        service.state(USER, 1L);
        assertEquals(35, trade.getLevel());
        assertEquals(42L, trade.getXp());
        assertEquals(35, converted.getLevel());
        service.state(USER, 1L);
        assertEquals(42L, trade.getXp());
    }

    @Test
    void regionsStarRoutesAndNewGemJobsQuoteObtainableIngredientsWithCreditForOldStock() {
        var oldMeal = new HomesteadItem();
        oldMeal.setItemCode("RICE_MEAL");
        oldMeal.setQty(1L);
        when(items.selectList(any())).thenReturn(List.of(oldMeal));
        var state = service.state(USER, 1L);
        var replacementMeal = content.crafting().replacementIngredient(
                com.ihomy.homestead.content.ActionDef.ItemAmount.of("RICE_MEAL", 1));
        assertNotEquals("RICE_MEAL", replacementMeal.item());
        var expectedMeals = List.of(Map.of("item", "RICE_MEAL", "qty", 1L),
                Map.of("item", replacementMeal.item(), "qty", replacementMeal.qty()));
        var expedition = (Map<?, ?>) state.get("expedition");
        assertEquals(expectedMeals, ((Map<?, ?>) expedition.get("suppliesByRegion")).get("HILL_PATH"));
        var routes = (List<?>) state.get("starRoutes");
        assertTrue(routes.stream().anyMatch(row -> row instanceof Map<?, ?> route
                && "HILLSIDE".equals(route.get("code")) && route.get("needed") instanceof Map<?, ?> need
                && Long.valueOf(1).equals(need.get("RICE_MEAL"))
                && Long.valueOf(replacementMeal.qty()).equals(need.get(replacementMeal.item()))));

        var replacementMalt = content.crafting().replacementIngredient(
                com.ihomy.homestead.content.ActionDef.ItemAmount.of("MALT", 6));
        assertNotEquals("MALT", replacementMalt.item());
        assertEquals(List.of(Map.of("item", replacementMalt.item(), "qty", replacementMalt.qty()),
                        Map.of("item", "GEM_XP_T1", "qty", 3L)),
                ((Map<?, ?>) state.get("gemMaterials")).get("GEM_XP_T2"));
    }

    @Test
    void expeditionPaysForItsOptionalKitAtDepartureAndKeepsQuotaOnShortfall() {
        var gatherer = new HomesteadSkill();
        gatherer.setSkillCode("FORAGE");
        gatherer.setLevel(20);
        gatherer.setXp(0L);
        when(skills.selectList(any())).thenReturn(List.of(gatherer));
        var crown = new HomesteadGear();
        crown.setId(5L);
        crown.setGearCode("FOREST_CROWN");
        crown.setEnhance(9);
        crown.setQuality("LEGENDARY");
        var hat = new HomesteadWear();
        hat.setGearId(crown.getId());
        hat.setSlotCode("HEAD");
        when(gears.selectList(any())).thenReturn(List.of(crown));
        when(wear.selectList(any())).thenReturn(List.of(hat));
        var food = new HomesteadItem();
        food.setItemCode("RICE_MEAL");
        food.setQty(2L);
        var kit = new HomesteadItem();
        kit.setItemCode("P2_WOOD_T1_FIELD_ITEM");
        kit.setQty(0L);
        when(items.selectList(any())).thenReturn(List.of(food, kit));

        assertThrows(com.ihomy.common.BizException.class,
                () -> service.startExpedition(USER, 1L, "HILL_PATH", kit.getItemCode(), null));
        assertEquals(2L, food.getQty());
        assertEquals(2_000_000L, player.getCoins());
        assertNull(player.getExpeditionDate());
        kit.setQty(1L);
        service.startExpedition(USER, 1L, "HILL_PATH", kit.getItemCode(), null);
        assertEquals(0L, kit.getQty());
        assertEquals(0L, food.getQty());
        assertEquals(1_999_400L, player.getCoins());
        assertEquals(1, player.getExpeditionUsed());
    }

    @Test
    void aStarMapDoesNotSkipTheExpeditionGateOrPayEarly() {
        var map = new HomesteadItem();
        map.setItemCode("STAR_HILLSIDE_MAP");
        map.setQty(1L);
        when(items.selectList(any())).thenReturn(List.of(map));

        assertThrows(com.ihomy.common.BizException.class, () -> service.visitStars(USER, 1L, "HILLSIDE", null));
        assertEquals(1L, map.getQty());
        assertEquals(2_000_000L, player.getCoins());
        assertNull(player.getExpeditionDate());
    }

    @Test
    void aCompletedObservationCanOnlyBecomeTheChosenChart() {
        var log = new HomesteadItem();
        log.setItemCode("STAR_WILD_LOG");
        log.setQty(1L);
        when(items.selectList(any())).thenReturn(List.of(log));

        var state = service.readStars(USER, 1L, "HILLSIDE", null);

        assertEquals(0L, log.getQty());
        var routes = (List<?>) state.get("starRoutes");
        assertTrue(routes.stream().anyMatch(row -> row instanceof Map<?, ?> view
                && "HILLSIDE".equals(view.get("code")) && Long.valueOf(1).equals(view.get("maps"))));
        assertTrue(routes.stream().anyMatch(row -> row instanceof Map<?, ?> view
                && "WETLAND".equals(view.get("code")) && Long.valueOf(0).equals(view.get("maps"))));
    }

    @Test
    void provenOldGemTierRemainsAvailableAfterStockChanges() {
        var gem = new HomesteadItem();
        gem.setItemCode("GEM_XP_T3");
        gem.setQty(1L);
        when(items.selectList(any())).thenReturn(List.of(gem));

        assertEquals(3, service.state(USER, 1L).get("gemLegacyTier"));
        when(items.selectList(any())).thenReturn(List.of());
        assertEquals(3, service.state(USER, 1L).get("gemLegacyTier"));
    }

    @Test
    void onlyFinishedPiecesArePaidForAndTheRestKeepsRunning() {
        var wood = new HomesteadItem();
        wood.setItemCode("PINE_TWIG");
        wood.setQty(10L);
        when(items.selectList(any())).thenReturn(List.of(wood));
        service.sell(USER, 1L, "PINE_TWIG", 10, "BARGAIN", false, null);
        long per = slot().job().perMs();
        rewind(per * 3 + per / 2);
        var half = service.state(USER, 1L);
        var view = (Map<?, ?>) half.get("serviceJob");
        assertEquals(3, view.get("done"), "只补走了的 3 件");
        assertEquals(7L, wood.getQty(), "没做完的件不扣库存");
        assertNull(half.get("serviceDone"), "没走完不落回执");
        rewind(per * 10);
        var done = service.state(USER, 1L);
        assertNull(done.get("serviceJob"));
        var receipt = (HomesteadService.ServiceReceipt) done.get("serviceDone");
        assertEquals(10, receipt.done());
        assertEquals(0L, wood.getQty());
    }

    @Test
    void receiptStaysUntilItsOwnIdIsAcknowledged() {
        var wood = new HomesteadItem();
        wood.setItemCode("PINE_TWIG");
        wood.setQty(3L);
        when(items.selectList(any())).thenReturn(List.of(wood));
        service.sell(USER, 1L, "PINE_TWIG", 3, "BARGAIN", false, null);
        rewind(slot().job().perMs() * 3 + 1000L);
        var receipt = (HomesteadService.ServiceReceipt) service.state(USER, 1L).get("serviceDone");
        assertNotNull(receipt);
        assertEquals("TRADE", receipt.kind());
        assertEquals(3, receipt.done());
        assertFalse(receipt.stopped());
        var kept = service.ackService(USER, 1L, "another-id");
        assertEquals(receipt.id(), ((HomesteadService.ServiceReceipt) kept.get("serviceDone")).id(),
                "别的回执 id 不能清掉它");
        var cleared = service.ackService(USER, 1L, receipt.id());
        assertNull(cleared.get("serviceDone"));
        assertNull(player.getServiceJob());
    }

    @Test
    void snapshotPublishesServiceTimesForTheDialogEstimate() {
        var state = service.state(USER, 1L);
        var times = (Map<?, ?>) state.get("serviceTimes");
        assertEquals(9, ((List<?>) times.get("CONVERT")).size());
        assertEquals(9, ((List<?>) times.get("TRADE")).size());
        assertEquals(9, ((List<?>) times.get("ENHANCE")).size());
        assertEquals(9, ((List<?>) times.get("SALVAGE")).size());
        assertEquals(10000L, times.get("REDEEM"));
        assertEquals(30000L, times.get("EXCHANGE"));
        assertNull(state.get("serviceJob"));
        assertNull(state.get("serviceDone"));
    }

    /** 进度按「当前这一件」走,每做完一件各自留一条结果(不合并成整批一条)。 */
    @Test
    void everyFinishedPieceGetsItsOwnRunAndUnitProgress() {
        var wood = new HomesteadItem();
        wood.setItemCode("PINE_TWIG");
        wood.setQty(10L);
        when(items.selectList(any())).thenReturn(List.of(wood));
        service.sell(USER, 1L, "PINE_TWIG", 10, "BARGAIN", false, null);
        long per = slot().job().perMs();
        rewind(per * 4 + per / 2);
        var state = service.state(USER, 1L);
        var view = (Map<?, ?>) state.get("serviceJob");
        assertEquals(4, view.get("done"));
        long unitElapsed = ((Number) view.get("unitElapsedMs")).longValue();
        assertTrue(unitElapsed >= per / 2 && unitElapsed < per, "进度条锚在当前这一件的中段");
        assertEquals(per - unitElapsed, ((Number) view.get("unitRemainingMs")).longValue());
        @SuppressWarnings("unchecked")
        var runs = (List<HomesteadService.ServiceRun>) view.get("runs");
        assertEquals(4, runs.size(), "每做完一件各自一条");
        for (int i = 0; i < runs.size(); i++) {
            assertEquals(i + 1, runs.get(i).no());
            assertTrue(runs.get(i).coins() > 0, "议价每件都有进账");
        }

        rewind(per * 10);
        var receipt = (HomesteadService.ServiceReceipt) service.state(USER, 1L).get("serviceDone");
        assertEquals(10, receipt.done());
        assertEquals(10, receipt.runs().size(), "回执里保留逐件结果");
        assertEquals(10, receipt.runs().get(9).no());
    }

    @Test
    void taskGearEnhancesLikeAnyOtherGearAndLandsOnTheRow() {
        var badge = new com.ihomy.entity.HomesteadGear();
        badge.setId(11L);
        badge.setGearCode("TASK_BADGE");
        badge.setQuality("COMMON");
        when(gears.selectList(any())).thenReturn(List.of(badge));
        var log = new HomesteadItem();
        log.setItemCode("PINE_LOG");
        log.setQty(100L);
        when(items.selectList(any())).thenReturn(List.of(log));
        service.enhanceGear(USER, 1L, 11L, false, 0, List.of(), false, null);
        var job = slot().job();
        assertEquals("ENHANCE", job.kind());
        assertEquals("11", job.target());
        rewind(job.perMs() + 1000L);
        var state = service.state(USER, 1L);
        assertEquals(1, badge.getEnhance());
        assertEquals(12L, log.getQty(), "强化 +1 按新成本表扣 88 份松木");
        verify(gears).updateById(badge);
        @SuppressWarnings("unchecked")
        var gearView = ((List<Map<String, Object>>) state.get("gear")).get(0);
        assertEquals(0, gearView.get("ascendMaterials"), "任务装备升阶不用垫子");
    }

    @Test
    void publicToolCatalogListsTheExactPrimaryAndOneDefaultMaterial() {
        var tools = (List<?>) service.contentView().get("tools");
        for (var entry : tools) {
            var tool = (Map<?, ?>) entry;
            var def = content.tool((String) tool.get("code"));
            var steps = (List<?>) tool.get("steps");
            assertEquals(def.steps().size(), steps.size());
            for (int i = 0; i < steps.size(); i++) {
                var step = (Map<?, ?>) steps.get(i);
                var actual = (List<?>) step.get("materials");
                var plan = content.crafting().plan(null, def, i + 1, Map.of(), null, false);
                var expected = content.crafting().ingredientCosts(Map.of(), plan.ingredients(), 1);
                var shown = new java.util.LinkedHashMap<String, Long>();
                for (var value : actual) {
                    var item = (Map<?, ?>) value;
                    assertNull(shown.put((String) item.get("item"), ((Number) item.get("qty")).longValue()), def.code());
                }
                assertEquals(expected, shown, def.code() + " T" + (i + 1));
            }
        }
    }

    @Test
    void replacingAProducedToolChargesOnceAtSettlementAndKeepsItsTierAndEnhance() {
        var tool = new com.ihomy.entity.HomesteadTool();
        tool.setToolCode("T_WOOD");
        tool.setTier(1);
        tool.setEnhance(2);
        tool.setWear(0);
        tool.setWornLevel(0);
        var initial = content.crafting().plan(null, content.tool("T_WOOD"), 1, Map.of(), null, false);
        var json = new ObjectMapper();
        tool.setCraftSpec(json.writeValueAsString(initial.spec()));
        var log = new HomesteadItem();
        log.setItemCode("SMALL_TIMBER");
        log.setQty(19L);
        var branch = new HomesteadItem();
        branch.setItemCode("MULBERRY_BRANCH");
        branch.setQty(20L);
        when(tools.selectList(any())).thenReturn(List.of(tool));
        when(items.selectList(any())).thenReturn(List.of(log, branch));
        var selection = new com.ihomy.dto.HomesteadCraftSelections("MULBERRY_BRANCH", null);
        var shortfall = service.quoteCraft(USER, 1L, "T_WOOD", true, false, selection, true);
        assertEquals(false, shortfall.get("ready"));
        assertEquals(true, shortfall.get("doubled"));
        assertEquals("PINE_TWIG", shortfall.get("currentMaterial"));
        assertEquals("SMALL_TIMBER", shortfall.get("mainMaterial"));
        assertThrows(com.ihomy.common.BizException.class,
                () -> service.craftTool(USER, 1L, "T_WOOD", 1, false, selection, true, false, null));
        log.setQty(20L);
        assertEquals(true, service.quoteCraft(USER, 1L, "T_WOOD", true, false, selection, true).get("ready"));
        long before = player.getCoins();
        service.craftTool(USER, 1L, "T_WOOD", 1, false, selection, true, false, null);
        var job = slot().job();
        service.craftTool(USER, 1L, "T_WOOD", 1, false, selection, true, true, null);
        assertEquals(job.id(), slot().job().id());
        assertEquals(20L, log.getQty());
        assertEquals(20L, branch.getQty());
        rewind(job.perMs() + 1000L);
        service.state(USER, 1L);
        assertEquals(0L, log.getQty());
        assertEquals(0L, branch.getQty());
        assertEquals(1, tool.getTier());
        assertEquals(2, tool.getEnhance());
        assertEquals(before - 60, player.getCoins());
        var after = json.readValue(tool.getCraftSpec(), com.ihomy.homestead.content.HomesteadCrafting.Spec.class);
        assertEquals(selection.materials(), after.selections());
        assertEquals(true, service.quoteCraft(USER, 1L, "T_WOOD", true, false, selection, true).get("sameMaterial"));
        service.craftTool(USER, 1L, "T_WOOD", 1, false, selection, true, false, null);
        var state = service.state(USER, 1L);
        assertNull(state.get("serviceJob"));
        assertEquals(before - 60, player.getCoins());
        var next = ((List<?>) state.get("tools")).stream().map(Map.class::cast)
                .filter(row -> "T_WOOD".equals(row.get("code"))).findFirst().orElseThrow().get("nextCost");
        var bill = (Map<?, ?>) next;
        var normal = service.quoteCraft(USER, 1L, "T_WOOD", true, false, null);
        assertEquals(normal.get("coins"), bill.get("coins"));
        var actual = ((List<?>) bill.get("materials")).stream().map(com.ihomy.homestead.content.ActionDef.ItemAmount.class::cast)
                .map(item -> item.item() + "_" + item.qty()).toList();
        var quoted = ((List<?>) normal.get("materials")).stream().map(Map.class::cast)
                .map(item -> item.get("item") + "_" + item.get("qty")).toList();
        assertEquals(quoted, actual);
    }

    @Test
    void maintenanceItemRepairsToolWithoutStonesAndGrantsWearGuard() {
        var toolRow = new com.ihomy.entity.HomesteadTool();
        toolRow.setToolCode("T_CRAFT");
        toolRow.setTier(1);
        toolRow.setEnhance(1);
        toolRow.setWornLevel(3);
        toolRow.setWear(0);
        when(tools.selectList(any())).thenReturn(List.of(toolRow));
        var grindstone = new HomesteadItem();
        grindstone.setItemCode("GRINDSTONE");
        grindstone.setQty(2L);
        when(items.selectList(any())).thenReturn(List.of(grindstone));

        var out = service.repairEnhance(USER, 1L, "TOOL", "T_CRAFT", null);

        @SuppressWarnings("unchecked")
        var attempt = (Map<String, Object>) out.get("enhance");
        assertEquals(0, ((Number) attempt.get("stones")).intValue(), "有保养件就不再收修具石");
        assertEquals("GRINDSTONE", attempt.get("maintain"));
        assertEquals(2, toolRow.getEnhance());
        assertEquals(1L, grindstone.getQty());
        var captured = org.mockito.ArgumentCaptor.forClass(com.ihomy.entity.HomesteadBuff.class);
        verify(buffs).insert(captured.capture());
        assertEquals("WEAR_GUARD", captured.getValue().getKind());
        assertEquals("PROCESS", captured.getValue().getTarget());
        assertEquals(5000, captured.getValue().getBp());
        assertNotNull(captured.getValue().getExpireAt());
    }

    @Test
    void rushTicketFinishesOnePieceAndKeepsTheQueue() {
        var wood = new HomesteadItem();
        wood.setItemCode("PINE_TWIG");
        wood.setQty(10L);
        var ticket = new HomesteadItem();
        ticket.setItemCode("TRADE_RUSH");
        ticket.setQty(2L);
        when(items.selectList(any())).thenReturn(List.of(wood, ticket));
        service.sell(USER, 1L, "PINE_TWIG", 10, "BARGAIN", false, null);
        assertThrows(com.ihomy.common.BizException.class,
                () -> service.rushService(USER, 1L, "SALVAGE", null), "券只能用在同一门服务上");

        var out = service.rushService(USER, 1L, "TRADE", null);

        assertEquals(1, slot().job().done(), "只做完当前这一件");
        assertEquals(1L, ticket.getQty());
        assertEquals(9L, wood.getQty());
        @SuppressWarnings("unchecked")
        var rush = (Map<String, Object>) out.get("rush");
        assertEquals("TRADE_RUSH", rush.get("ticket"));
    }

    @Test
    void serviceWorkRollsSkillEssencePerPieceDeterministically() {
        // 换物/议价/强化没有动作可掷:精华按 (job id, 已做件数) 逐件掷,重算得到同一批结果
        var wood = new HomesteadItem();
        wood.setItemCode("PINE_TWIG");
        wood.setQty(4000L);
        when(items.selectList(any())).thenReturn(List.of(wood));
        service.sell(USER, 1L, "PINE_TWIG", 4000, "BARGAIN", false, null);
        var job = slot().job();
        int ppm = HomesteadEngine.scaledPpm(
                content.essencePpm("TRADE", Math.max(1, content.tierOfItem("PINE_TWIG")), job.perMs()), 0);
        long seed = HomesteadEngine.serviceSeed(job.id(), job.done());
        long expected = 0;
        for (int i = 0; i < 4000; i++) {
            if (HomesteadEngine.essenceHit(seed, i, ppm)) {
                expected++;
            }
        }
        assertTrue(expected > 0, "4000 件议价该出精华");
        rewind(job.perMs() * 4000 + 1000L);
        var state = service.state(USER, 1L);
        var receipt = (HomesteadService.ServiceReceipt) state.get("serviceDone");
        assertNotNull(receipt);
        @SuppressWarnings("unchecked")
        var essence = (Map<String, Long>) receipt.summary().get("essence");
        assertNotNull(essence, "回执要报出精华");
        assertEquals(expected, essence.get("ESSENCE_TRADE").longValue());
        var gains = (Map<?, ?>) state.get("workGains");
        assertEquals(expected, gains.get("ESSENCE_TRADE"));
        assertFalse(gains.containsKey("PINE_TWIG"), "卖出的物品不属于收获");
        assertFalse(gains.containsKey("coins"), "卖价不作为物品显示");
        assertEquals(expected, essence.values().stream().mapToLong(Long::longValue).sum(), "每次完成固定一件");
    }

    private HomesteadService.ServiceSlot slot() {
        var parsed = new ObjectMapper().readValue(player.getServiceJob(), HomesteadService.ServiceSlot.class);
        assertNotNull(parsed.job(), "开工后应当有在途服务工作");
        return parsed;
    }

    /** 把在途工作的开工/完成时刻整体往前推,模拟已过去 ms 毫秒(已做过的逐件结果原样保留) */
    private void rewind(long ms) {
        var mapper = new ObjectMapper();
        var slot = slot();
        var job = slot.job();
        var shifted = new HomesteadService.ServiceJob(job.id(), job.kind(), job.target(), job.qty(), job.done(),
                job.perMs(), job.startedAt() - ms, job.finishAt() - ms, job.extra(), job.summary(), job.runs());
        player.setServiceJob(mapper.writeValueAsString(new HomesteadService.ServiceSlot(shifted, slot.last())));
    }
}
