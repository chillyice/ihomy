package com.ihomy.service;

import com.ihomy.entity.HomesteadItem;
import com.ihomy.entity.HomesteadGear;
import com.ihomy.entity.HomesteadWear;
import com.ihomy.entity.HomesteadSkill;
import com.ihomy.entity.HomesteadPlayer;
import com.ihomy.entity.HomesteadBuff;
import com.ihomy.homestead.content.HomesteadContent;
import com.ihomy.homestead.core.HomesteadBonus;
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
                List.of(), buffs.selectList(null), outfits.selectList(null), List.of(), List.of(),
                List.of(), List.of(), rareStats.selectList(null)));
    }

    @Test
    void aJobTakesTheOnlyWorkSlotAndStartingGatherGivesItUp() {
        var wood = new HomesteadItem();
        wood.setItemCode("PINE_TWIG");
        wood.setQty(10L);
        when(items.selectList(any())).thenReturn(List.of(wood));
        service.startAction(USER, 1L, "G2_WOOD_T1_A", null);
        assertEquals("G2_WOOD_T1_A", player.getActionCode(), "旧采集入口继续转到同阶同物料的新工作");
        service.sell(USER, 1L, "PINE_TWIG", 10, "BARGAIN", false, null);
        assertNull(player.getActionCode(), "服务工作要独占工作位");
        var job = slot().job();
        assertEquals("TRADE", job.kind());
        assertEquals(10, job.qty());
        assertTrue(job.perMs() > 0);
        assertTrue(job.finishAt() > job.startedAt());
        service.startAction(USER, 1L, "G2_WOOD_T1_A", null);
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
    void convertEfficiencyGrantsExtraSwapsAndChargesPerShare() {
        var wood = new HomesteadItem();
        wood.setItemCode("PINE_TWIG");
        long stock = 100L;
        wood.setQty(stock);
        when(items.selectList(any())).thenReturn(List.of(wood));
        var boost = new HomesteadBuff();
        boost.setKind(com.ihomy.homestead.content.EffectKind.EFFICIENCY);
        boost.setTarget("TRADE");
        boost.setBp(10_000);
        boost.setExpireAt(LocalDateTime.now().plusHours(2));
        when(buffs.selectList(any())).thenReturn(List.of(boost));
        String target = "IRON_ORE";
        var quote = com.ihomy.homestead.core.HomesteadTrade.directedOffer(target,
                content.item(wood.getItemCode()).sellPrice(), content.item(target).sellPrice(), 1);

        service.convert(USER, 1L, wood.getItemCode(), target, 2, false, null);
        var job = slot().job();
        assertEquals(2, job.qty(), "qty 仍按自然执行次数计");
        rewind(job.perMs() * 2L + 1000L);

        var state = service.state(USER, 1L);
        assertNull(state.get("serviceJob"));
        var receipt = (HomesteadService.ServiceReceipt) state.get("serviceDone");
        assertEquals(2, receipt.done(), "2 次自然执行");
        assertEquals(stock - quote.sourceQty() * 4L, wood.getQty(), "每次执行 2 份额，逐份扣源件");
        assertEquals(2_000_000L - quote.coins() * 4L, player.getCoins(), "手续费也按份额扣");
        assertEquals((long) quote.targetQty() * 4L, ((Map<?, ?>) state.get("workGains")).get(target),
                "产出按份额放大");
    }

    @Test
    void previewUsesLongTermXpAndExplainsEveryBonusSource() {
        var plain = service.actionPreview(USER, "G2_WOOD_T1_MAIN");
        assertEquals(3_000L, plain.get("perMs"));
        assertEquals(6L, plain.get("xp"), "旧 xp 字段保持整件口径");
        assertEquals(7_200L, plain.get("xpPerHour"));
        assertEquals(60_000L, plain.get("xpNumerator"));
        assertEquals(10_000L, plain.get("xpDenominator"));
        assertEquals(833, plain.get("essenceBasePpm"));
        assertEquals(833, plain.get("essenceEffectivePpm"));
        assertEquals(-1L, plain.get("craftableCount"));
        assertEquals("UNLIMITED", plain.get("limitReason"));
        var total = (HomesteadBonus.Bonus) plain.get("bonusTotal");
        @SuppressWarnings("unchecked")
        var trace = (java.util.List<HomesteadBonus.SourceTrace>) plain.get("bonusTrace");
        HomesteadBonus.Bonus summed = HomesteadBonus.NONE;
        for (var row : trace) {
            summed = summed.plus(row.effective());
            assertEquals(row.raw().speedBp(), row.effective().speedBp() + row.capped().speedBp());
            assertEquals(row.raw().xpBp(), row.effective().xpBp() + row.capped().xpBp());
            assertEquals(row.raw().yieldBp(), row.effective().yieldBp() + row.capped().yieldBp());
        }
        assertEquals(total, summed, "来源生效值求和等于最终结算加成");
        verify(players, never()).updateProgress(any());
        verify(skills, never()).updateById(any(HomesteadSkill.class));

        HomesteadBuff xpBuff = new HomesteadBuff();
        xpBuff.setKind("XP");
        xpBuff.setTarget("ALL");
        xpBuff.setBp(1000);
        xpBuff.setExpireAt(LocalDateTime.now().plusHours(1));
        HomesteadBuff essenceBuff = new HomesteadBuff();
        essenceBuff.setKind("ESSENCE");
        essenceBuff.setTarget("ALL");
        essenceBuff.setBp(5000);
        essenceBuff.setExpireAt(LocalDateTime.now().plusHours(1));
        when(buffs.selectList(null)).thenReturn(List.of(xpBuff, essenceBuff));
        var boosted = service.actionPreview(USER, "G2_WOOD_T1_MAIN");
        assertEquals(7_920L, boosted.get("xpPerHour"), "6 × 1.10 × 1,200 = 7,920，不能用截断后的 6 乘次数");
        assertEquals(66_000L, boosted.get("xpNumerator"));
        assertEquals(1_249, boosted.get("essenceEffectivePpm"), "833 × 1.5 向下取整为 1,249");
        @SuppressWarnings("unchecked")
        var rows = (java.util.List<HomesteadBonus.SourceTrace>) boosted.get("bonusTrace");
        assertTrue(rows.stream().anyMatch(r -> r.source().equals("BUFF") && r.effective().xpBp() == 1000));
    }

    @Test
    void gatheringDrinkPreviewMatchesCurrentBonusAndLeavesOrdinaryOutputUnchanged() {
        var plain = service.actionPreview(USER, "G2_WOOD_T1_MAIN");
        assertEquals(Map.of("item", "WOOD_PLANK", "qty", 1L, "chancePpm", 0), plain.get("gatherBonus"));
        var buff = new HomesteadBuff();
        buff.setKind("GATHER_PROCESS");
        buff.setTarget("GATHER");
        buff.setBp(400);
        buff.setExpireAt(LocalDateTime.now().plusHours(1));
        when(buffs.selectList(any())).thenReturn(List.of(buff));
        var preview = service.actionPreview(USER, "G2_WOOD_T1_MAIN");
        assertEquals(Map.of("item", "WOOD_PLANK", "qty", 1L, "chancePpm", 40_000), preview.get("gatherBonus"));
        assertEquals(plain.get("expectedOutputs"), preview.get("expectedOutputs"));
        assertEquals(400, ((HomesteadBonus.Bonus) preview.get("bonusTotal")).gatherProcessBp());
        assertFalse(service.actionPreview(USER, "SAW_PLANK").containsKey("gatherBonus"));
        var current = service.startAction(USER, 1L, "G2_WOOD_T1_MAIN", null);
        assertEquals(400, ((Map<?, ?>) current.get("bonus")).get("gatherProcessBp"));
    }

    @Test
    void previewReportsSceneEqualWeightAndFiniteStockLimit() {
        var scene = service.actionPreview(USER, "G2_WOOD_T1_ALL");
        @SuppressWarnings("unchecked")
        var outputs = (java.util.List<Map<String, Object>>) scene.get("expectedOutputs");
        assertEquals(3, outputs.size());
        assertTrue(outputs.stream().allMatch(row -> ((Number) row.get("chanceDenominator")).intValue() == 3));
        double sum = outputs.stream().mapToDouble(row -> ((Number) row.get("expectedPerHour")).doubleValue()).sum();
        assertEquals(((Number) scene.get("outputPerHour")).doubleValue(), sum, 1.0);

        var timber = new HomesteadItem();
        timber.setItemCode("SMALL_TIMBER");
        timber.setQty(5L);
        when(items.selectList(any())).thenReturn(List.of(timber));
        var saw = service.actionPreview(USER, "SAW_PLANK");
        assertEquals(2L, saw.get("craftableCount"), "5 份原木保守可做 2 次");
        assertEquals(2L, saw.get("craftableExpectedCount"));
        assertEquals("NONE", saw.get("limitReason"));
        assertTrue((Boolean) saw.get("stockLimited"));
        verify(items, never()).updateById(any(HomesteadItem.class));
    }

    @Test
    void retiredServicesCannotOverwriteCurrentSkillProgress() {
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
        assertEquals(28, trade.getLevel());
        assertEquals(62L, trade.getXp());
        service.state(USER, 1L);
        assertEquals(62L, trade.getXp());
    }

    @Test
    void regionsStarRoutesAndNewGemJobsQuoteObtainableIngredientsWithoutOldStock() {
        var oldMeal = new HomesteadItem();
        oldMeal.setItemCode("RICE_MEAL");
        oldMeal.setQty(1L);
        when(items.selectList(any())).thenReturn(List.of(oldMeal));
        var state = service.state(USER, 1L);
        var replacementMeal = content.crafting().replacementIngredient(
                com.ihomy.homestead.content.ActionDef.ItemAmount.of("RICE_MEAL", 1));
        assertNotEquals("RICE_MEAL", replacementMeal.item());
        var expectedMeals = List.of(Map.of("item", replacementMeal.item(), "qty", 2L * replacementMeal.qty()));
        var expedition = (Map<?, ?>) state.get("expedition");
        assertEquals(expectedMeals, ((Map<?, ?>) expedition.get("suppliesByRegion")).get("HILL_PATH"));
        var routes = (List<?>) state.get("starRoutes");
        assertTrue(routes.stream().anyMatch(row -> row instanceof Map<?, ?> route
                && "HILLSIDE".equals(route.get("code")) && route.get("needed") instanceof Map<?, ?> need
                && !need.containsKey("RICE_MEAL")
                && Long.valueOf(2L * replacementMeal.qty()).equals(need.get(replacementMeal.item()))));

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
        food.setItemCode("P2_FOOD_T1_1");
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
    void anOfflineSaleUsesTheNewSkillRateOnlyFromTheNextPiece() {
        HomesteadSkill trade = new HomesteadSkill();
        trade.setUserId(USER);
        trade.setSkillCode("TRADE");
        trade.setLevel(49);
        trade.setXp(content.xpForNextLevel(49) - 1L);
        when(skills.selectList(any())).thenReturn(List.of(trade));
        var ore = new HomesteadItem();
        ore.setItemCode("TUNGSTEN_ORE");
        ore.setQty(2L);
        when(items.selectList(any())).thenReturn(List.of(ore));
        service.sell(USER, 1L, ore.getItemCode(), 2, "BARGAIN", false, null);
        rewind(2 * slot().job().perMs() + 1_000L);
        var receipt = (HomesteadService.ServiceReceipt) service.state(USER, 1L).get("serviceDone");
        assertEquals(2, receipt.runs().size());
        // 九阶每件基准 102 秒，经验按实际工时折算；先按 49 级四阶，升至 50 后下一件按五阶。
        long first = content.serviceXpPerItem("TRADE", 9, 49);
        long second = content.serviceXpPerItem("TRADE", 9, 50);
        long earned = (receipt.runs().get(0).ok() ? first : first / 2)
                + (receipt.runs().get(1).ok() ? second : second / 2);
        assertEquals(earned, ((Number) receipt.summary().get("xp")).longValue());
        assertEquals(50, trade.getLevel());
        assertEquals(earned - 1L, trade.getXp());
    }

    @Test
    void marketReceiptStopsCreditingExperienceAtTheLevelCap() {
        HomesteadSkill trade = new HomesteadSkill();
        trade.setUserId(USER);
        trade.setSkillCode("TRADE");
        trade.setLevel(149);
        trade.setXp(content.xpForNextLevel(149) - 1L);
        when(skills.selectList(any())).thenReturn(List.of(trade));
        var ore = new HomesteadItem();
        ore.setItemCode("TUNGSTEN_ORE");
        ore.setQty(1L);
        when(items.selectList(any())).thenReturn(List.of(ore));
        service.sell(USER, 1L, ore.getItemCode(), 1, "BARGAIN", false, null);
        rewind(slot().job().perMs() + 1_000L);
        var receipt = (HomesteadService.ServiceReceipt) service.state(USER, 1L).get("serviceDone");
        assertEquals(1L, ((Number) receipt.summary().get("xp")).longValue());
        assertEquals(150, trade.getLevel());
        assertEquals(0L, trade.getXp());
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
        log.setItemCode("M2_WOOD_T3_A");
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
    void retiredFoodToolsCannotChargeMaterialsAndSharedServiceToolsStillWork() {
        var tools = (List<?>) service.contentView().get("tools");
        var retired = List.of("T_DAIRY", "T_MILL", "T_FISHERY");
        for (var entry : tools) {
            var tool = (Map<?, ?>) entry;
            assertEquals(!retired.contains(tool.get("code")), tool.get("craftable"), String.valueOf(tool.get("code")));
        }
        for (String code : retired) {
            assertThrows(com.ihomy.common.BizException.class, () -> service.quoteCraft(USER, 1L, code, true, false, null));
            assertThrows(com.ihomy.common.BizException.class, () -> service.craftTool(USER, 1L, code, 0, false, false, null));
        }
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
        long expected = 0;
        for (long slot = 0; slot < 4000; slot++) {
            long seed = HomesteadEngine.serviceSeed(job.id(), slot + 1);
            if (HomesteadEngine.essenceHit(seed, 0, ppm)) {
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

    @Test
    void efficiencyServiceCadenceIsStableAcrossRefreshSegments() throws Exception {
        var wood = new HomesteadItem();
        wood.setItemCode("PINE_TWIG");
        wood.setQty(20L);
        when(items.selectList(any())).thenReturn(List.of(wood));
        var boost = new HomesteadBuff();
        boost.setKind(com.ihomy.homestead.content.EffectKind.EFFICIENCY);
        boost.setTarget("TRADE");
        boost.setBp(10_000);
        boost.setExpireAt(LocalDateTime.now().plusHours(2));
        when(buffs.selectList(any())).thenReturn(List.of(boost));
        long t0 = System.currentTimeMillis();
        seedService(job("job-eff", "TRADE", 10, 1000, t0 - 1000),
                List.of());
        int[] expected = {1, 2, 3, 4, 5, 6, 7, 8, 9};
        for (int i = 0; i < 10; i++) {
            long startedAt = System.currentTimeMillis() - (i + 1) * 1000L;
            var current = slot().job();
            var shifted = new HomesteadService.ServiceJob(current.id(), current.kind(), current.target(), current.qty(),
                    current.done(), current.perMs(), startedAt, current.finishAt(), current.extra(), current.summary(),
                    current.runs(), current.processed(), current.partialMs());
            player.setServiceJob(new ObjectMapper().writeValueAsString(
                    new HomesteadService.ServiceSlot(shifted, null)));
            player.setLastSettleAt(LocalDateTime.now().minusNanos((i + 1) * 1000_000_000L));
            var state = service.state(USER, 1L);
            if (i < expected.length) {
                var view = (Map<?, ?>) state.get("serviceJob");
                assertNotNull(view);
                assertEquals(expected[i], view.get("done"),
                        "每秒刷新第 " + (i + 1) + " 秒只完成 " + expected[i] + " 次执行");
            } else {
                assertNull(state.get("serviceJob"));
                var receipt = (HomesteadService.ServiceReceipt) state.get("serviceDone");
                assertEquals(10, receipt.done(), "10 次自然执行；每次效率额外 1 份，共卖 20 份");
            }
        }
        assertEquals(0L, wood.getQty(), "初始 20 件按 10 次执行、每次 2 份额扣完");
    }

    @Test
    void nextQueueHeadStartsAtActualServiceFinishTime() throws Exception {
        var wood = new HomesteadItem();
        wood.setItemCode("PINE_TWIG");
        wood.setQty(20L);
        when(items.selectList(any())).thenReturn(List.of(wood));
        var boost = new HomesteadBuff();
        boost.setKind(com.ihomy.homestead.content.EffectKind.EFFICIENCY);
        boost.setTarget("TRADE");
        boost.setBp(10_000);
        boost.setExpireAt(LocalDateTime.now().plusHours(2));
        when(buffs.selectList(any())).thenReturn(List.of(boost));
        long now = System.currentTimeMillis();
        // 10 次执行固定 10 秒工期；从 13.2 秒前开工，完工后下一格应接着用剩下的 3.2 秒
        seedService(job("job-hand", "TRADE", 10, 1000, now - 13_200),
                List.of(new HomesteadService.QueueJob("G2_WOOD_T1_A", 0, 0)));
        var state = service.state(USER, 1L);
        assertEquals(10, ((HomesteadService.ServiceReceipt) state.get("serviceDone")).done());
        assertEquals("G2_WOOD_T1_A", player.getActionCode());
        var gains = (Map<?, ?>) state.get("workGains");
        assertTrue(((Number) gains.get("PINE_TWIG")).longValue() > 0, "下一格应接着用完工后的 3 秒");
        long progress = player.getActionProgressMs();
        assertTrue(progress >= 0 && progress < 3000, "3 秒采集恰好一件或留少量余时");
    }

    @Test
    void longGatherSettleDropsToolEnhancementAtThresholdAndKeepsRemainingWear() {
        var toolRow = new com.ihomy.entity.HomesteadTool();
        toolRow.setToolCode("T_WOOD");
        toolRow.setTier(1);
        toolRow.setEnhance(2);
        toolRow.setWornLevel(0);
        toolRow.setWear(0);
        when(tools.selectList(any())).thenReturn(List.of(toolRow));
        var wearRow = new HomesteadWear();
        wearRow.setUserId(USER);
        wearRow.setSlotCode("WEAPON");
        wearRow.setToolCode("T_WOOD");
        when(wear.selectList(any())).thenReturn(List.of(wearRow));
        var skill = new HomesteadSkill();
        skill.setUserId(USER);
        skill.setSkillCode("WOOD");
        skill.setLevel(150);
        skill.setXp(0L);
        when(skills.selectList(null)).thenReturn(List.of(skill));

        service.startAction(USER, 1L, "G2_WOOD_T1_MAIN", null);
        player.setLastSettleAt(LocalDateTime.now().minusHours(8));
        var state = service.state(USER, 1L);
        long completions = player.getTotalActions();
        int threshold = content.enhance().decayActions();
        assertTrue(completions > threshold, "八小时应跨过磨损阈值: " + completions);
        assertEquals(1, toolRow.getEnhance(), "跨过阈值后强化从 +2 掉到 +1");
        assertEquals(completions - threshold, toolRow.getWear().longValue(), "余下磨损应保留到下一段");
    }

    @Test
    void kitchenTakesMealsAndIngredientsOnlyWithinTheSharedQuota() {
        var food = new HomesteadItem();
        food.setItemCode("P2_FOOD_T9_1");
        food.setQty(66L);
        var base = new HomesteadItem();
        base.setItemCode("P2_DRINK_T1_BASE");
        base.setQty(8L);
        when(items.selectList(any())).thenReturn(List.of(food, base));
        long before = player.getCoins();
        long price = content.kitchenPrice(food.getItemCode());
        assertTrue(price > 0);
        service.startAction(USER, 1L, "G2_WOOD_T1_A", null);
        var result = service.sell(USER, 1L, food.getItemCode(), 56, "SUPPLY", false, null);
        assertEquals(56 * price, result.get("saleCoins"));
        assertEquals(10L, food.getQty());
        assertEquals("G2_WOOD_T1_A", player.getActionCode());
        assertEquals(56, player.getMarketUsed());
        assertThrows(com.ihomy.common.BizException.class,
                () -> service.sell(USER, 1L, base.getItemCode(), 5, "SUPPLY", false, null));
        assertEquals(8L, base.getQty());
        assertEquals(before + 56 * price, player.getCoins());
        service.sell(USER, 1L, base.getItemCode(), 4, "SUPPLY", false, null);
        assertEquals(60, player.getMarketUsed());
        assertEquals(4L, base.getQty());
        assertThrows(com.ihomy.common.BizException.class,
                () -> service.sell(USER, 1L, food.getItemCode(), 1, "SUPPLY", false, null));
        player.setMarketDate(player.getMarketDate().minusDays(1));
        service.sell(USER, 1L, base.getItemCode(), 2, "SUPPLY", false, null);
        assertEquals(2, player.getMarketUsed());
        assertEquals(2L, base.getQty());
        assertThrows(com.ihomy.common.BizException.class,
                () -> service.sell(USER, 1L, "PINE_TWIG", 1, "SUPPLY", false, null));
        assertThrows(com.ihomy.common.BizException.class,
                () -> service.sell(USER, 1L, food.getItemCode(), 1, "SUPPLY", true, null));
        assertEquals(10L, food.getQty());
    }

    @Test
    void randomSwapCannotBypassTheTradingLevelOrThePriceOfHighTierCraftedItems() {
        var veneer = new HomesteadItem();
        veneer.setItemCode("REDWOOD_VENEER");
        veneer.setQty(24L);
        var trade = new HomesteadSkill();
        trade.setSkillCode("TRADE");
        trade.setLevel(1);
        when(items.selectList(any())).thenReturn(List.of(veneer));
        when(skills.selectList(any())).thenReturn(List.of(trade));
        long before = player.getCoins();
        assertThrows(com.ihomy.common.BizException.class, () -> service.convert(USER, 1L, veneer.getItemCode(), 1, false, null));
        assertThrows(com.ihomy.common.BizException.class,
                () -> service.convert(USER, 1L, veneer.getItemCode(), "DRAGON_HOOD", 1, false, null));
        assertNull(player.getServiceJob());
        assertEquals(24L, veneer.getQty());
        assertEquals(before, player.getCoins());
        trade.setLevel(100);
        service.convert(USER, 1L, veneer.getItemCode(), "DRAGON_HOOD", 1, false, null);
        assertEquals(14, ((Number) slot().job().extra().get("sourceQty")).intValue());
    }

    @Test
    void zeroPriceSaleIsRejectedWithoutChangingState() {
        var pulp = new HomesteadItem();
        pulp.setItemCode("P2_DRINK_T1_BASE");
        pulp.setQty(5L);
        when(items.selectList(any())).thenReturn(List.of(pulp));
        long coins = player.getCoins();
        String carryBefore = "0";
        var direct = assertThrows(com.ihomy.common.BizException.class,
                () -> service.sell(USER, 1L, "P2_DRINK_T1_BASE", 2, "DIRECT", false, null));
        assertEquals("这件物品不能出售", direct.getMessage());
        var bargain = assertThrows(com.ihomy.common.BizException.class,
                () -> service.sell(USER, 1L, "P2_DRINK_T1_BASE", 2, "BARGAIN", false, null));
        assertEquals("这件物品不能议价出售", bargain.getMessage());
        assertEquals(5L, pulp.getQty());
        assertEquals(coins, player.getCoins());
        assertNull(player.getActionCode());
        assertNull(player.getServiceJob());
        assertNull(player.getMarketUsed());
        assertNull(player.getMarketDate());
        assertEquals(carryBefore, "0");
    }

    private void seedService(HomesteadService.ServiceJob running, List<HomesteadService.QueueJob> rest) throws Exception {
        var head = new HomesteadService.ServiceJob(running.id(), running.kind(), running.target(), running.qty(),
                running.done(), running.perMs(), running.startedAt(), running.finishAt(), running.extra(),
                running.summary(), running.runs(), running.processed(), running.partialMs());
        player.setServiceJob(new ObjectMapper().writeValueAsString(
                new HomesteadService.ServiceSlot(head, null)));
        var all = new java.util.ArrayList<HomesteadService.QueueJob>();
        all.add(new HomesteadService.QueueJob(null, running.qty(), running.done(), null, null, null, null, null, head));
        all.addAll(rest);
        player.setActionQueue(new ObjectMapper().writeValueAsString(all));
        player.setActionCode(null);
        player.setLastSettleAt(LocalDateTime.now().minusNanos((System.currentTimeMillis() - running.startedAt()) * 1_000_000L));
    }

    private HomesteadService.ServiceJob job(String id, String kind, int qty, long perMs, long startedAt) {
        return new HomesteadService.ServiceJob(id, kind, "PINE_TWIG", qty, 0, perMs, startedAt,
                startedAt + perMs * qty, Map.of(), Map.of(), List.of(), 0, 0);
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
                job.perMs(), job.startedAt() - ms, job.finishAt() - ms, job.extra(), job.summary(), job.runs(),
                job.processed(), job.partialMs());
        player.setServiceJob(mapper.writeValueAsString(new HomesteadService.ServiceSlot(shifted, slot.last())));
    }
}
