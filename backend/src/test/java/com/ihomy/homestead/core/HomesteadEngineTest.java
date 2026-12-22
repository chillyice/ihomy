package com.ihomy.homestead.core;

import com.ihomy.homestead.HomesteadConst;
import com.ihomy.homestead.content.ActionDef;
import com.ihomy.homestead.content.EffectKind;
import com.ihomy.homestead.content.HomesteadContent;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 结算引擎:产出与经验、升级换档、材料耗尽自停、24h 封顶、时钟回拨、
 * 确定性掷点(稀有 ppm/多收/省料)、buff 到期分段、150 级封顶、
 * 等级效率(每级 +1%,门槛以上再 +1%/级封顶 +100%/战斗不吃)、数量「整除必得 + 余数掷点」、稀有硬保底、整数确定性。
 * 全部用内容表里的真实条目,避免单测自带一套假数值。
 */
class HomesteadEngineTest {

    private static final long T0 = 1_700_000_000_000L;
    private static final HomesteadContent CONTENT = new com.ihomy.homestead.content.HomesteadSourceFixture();

    private HomesteadEngine.SettleInput in(String actionCode, int level, long xp, int tier,
                                          long seq, long progressMs, long elapsedMs,
                                          Map<String, Long> materials) {
        HomesteadBonus.Bonus bonus = HomesteadBonus.resolve(
                CONTENT, CONTENT.action(actionCode), tier, List.of(), Map.of());
        return new HomesteadEngine.SettleInput(
                CONTENT.action(actionCode), level, xp, seq, progressMs,
                T0, T0 + elapsedMs, materials, bonus);
    }

    @Test
    void eightHoursOfFishingTradeCatchForLessWearOnTheSameBracer() {
        var catalog = CONTENT.crafting();
        var action = CONTENT.action("G2_FISHING_T4_MAIN");
        var reel = catalog.resolve(CONTENT.gear("REEL_FAST"), null, 4, Map.of());
        var guard = catalog.resolve(CONTENT.gear("WATER_GUARD"), null, 4, Map.of());
        var bracer = catalog.merge(CONTENT.gear("WATER_WRAP"), reel, guard);
        for (String stance : List.of("REEL", "GUARD")) {
            var spec = bracer.withStance(stance);
            var worn = new HomesteadBonus.WornGear("WATER_WRAP", "COMMON", 0, List.of(), "", 0, List.of(), spec);
            var bonus = HomesteadBonus.resolve(CONTENT, action, 4, 4, List.of(worn), Map.of(), java.util.Set.of());
            var result = HomesteadEngine.settle(new HomesteadEngine.SettleInput(action, 150, 0, 0, 0,
                    T0, T0 + 8 * 3_600_000L, Map.of(), bonus, List.of(), 86_400_000L, 7L), CONTENT);
            int guardBp = spec.activeEffects().stream().filter(e -> EffectKind.WEAR_GUARD.equals(e.kind()))
                    .mapToInt(e -> e.bp()).max().orElse(0);
            int wear = HomesteadEnhance.guardedWear(0, result.completions(), guardBp);
            int online = 0;
            for (int seq = 0; seq < result.completions(); seq++) online += HomesteadEnhance.guardedWear(seq, 1, guardBp);
            assertEquals(wear, online, "对账频率不能改变护线成本");
            var after = HomesteadEnhance.wearAfter(2000, 4, 0, wear, CONTENT.enhance().decayActions());
            boolean fast = stance.equals("REEL");
            // 固定 150 级避免结算中升级改变效率;单次耗时只吃装备速度，银鳞鱼按采集表内区间结算，计入等级效率。
            int workEffBp = HomesteadEngine.totalEfficiencyBp(bonus.efficiencyBp(), 150, action.level(), false);
            long perCast = HomesteadEngine.msPerItem(action.baseMs(), 150, bonus.speedBp(), action.level(), false);
            long casts = 8 * 3_600_000L / perCast;
            assertEquals(casts, result.completions());
            assertEquals(gatherPieces(action.code(), "SILVER_FISH", casts, 0, 7L, workEffBp),
                    result.gained().get("SILVER_FISH"));
            assertTrue(result.consumed().isEmpty());
            int expectedDecays = Math.min(4, (2000 + wear) / CONTENT.enhance().decayActions());
            assertEquals(4 - expectedDecays, after.enhance());
            assertEquals(4 - expectedDecays > 0 ? (2000 + wear) % CONTENT.enhance().decayActions() : 0,
                    after.wear());
        }
    }

    @Test
    void bonusStepsSwitchStaticBonusRightAfterTheCompletionThatDropsEnhancement() {
        var action = CONTENT.action("G2_WOOD_T1_MAIN");
        var fast = new HomesteadBonus.Bonus(600, 0, 0, 0, 0, 0, 0, 0);
        long fastMs = HomesteadEngine.msPerItem(action.baseMs(), 1, 600, 1, false);
        long slowMs = HomesteadEngine.msPerItem(action.baseMs(), 1, 0, 1, false);
        assertTrue(fastMs < slowMs);
        long window = fastMs * 2 + slowMs * 3;
        var input = new HomesteadEngine.SettleInput(action, 1, 0, 0, 0, T0, T0 + window, Map.of(),
                fast, List.of(), HomesteadConst.OFFLINE_CAP_MS, 7L, Map.of(), null, 0,
                List.of(new HomesteadEngine.BonusStep(2, HomesteadBonus.NONE)));
        var result = HomesteadEngine.settle(input, CONTENT);
        assertEquals(5, result.completions(), "前两件吃旧强化,掉级后的三件立即按新加成计耗时");
        assertEquals(0, result.progressMs());
        var shortWindow = HomesteadEngine.settle(new HomesteadEngine.SettleInput(action, 1, 0, 0, 0,
                T0, T0 + fastMs * 2 + slowMs * 3 - 1, Map.of(), fast, List.of(), HomesteadConst.OFFLINE_CAP_MS, 7L,
                Map.of(), null, 0, List.of(new HomesteadEngine.BonusStep(2, HomesteadBonus.NONE))), CONTENT);
        assertEquals(4, shortWindow.completions(), "掉级后的第 5 件差 1ms 仍不能完成");
    }

    @Test
    void finiteProcessingLimitsExecutionsButKeepsExtraShares() {
        String code = "P2_FOOD_T1_PREP";
        long ms = CONTENT.action(code).baseMs();
        int workEffBp = HomesteadEngine.totalEfficiencyBp(0, 150, CONTENT.action(code).level(), false);
        long firstShares = executionShares(code, 0, 0, workEffBp);
        assertTrue(firstShares > 1L, "150 级做 1 级动作，单次执行必带效率额外份");
        var input = in(code, 150, 0, 0, 0, 0, 6 * ms, Map.of("BEAN", 100L));
        var one = HomesteadEngine.settle(input, CONTENT, null, null, 1);
        assertEquals(1L, one.completions());
        assertEquals(1L, one.orderUnits());
        assertEquals(2L * firstShares, one.consumed().get("BEAN"),
                "限量 1 次执行仍按本次完整份额扣料，不因限量截断额外份");
        assertEquals(4L * firstShares, one.gained().get("P2_FOOD_T1_BASE"));
        assertEquals(5 * ms, one.leftoverMs());
        long fiveShares = 0;
        for (int seq = 0; seq < 5; seq++) fiveShares += executionShares(code, 0, seq, workEffBp);
        var five = HomesteadEngine.settle(input, CONTENT, null, null, 5);
        assertEquals(5L, five.completions(), "限量按执行次数计");
        assertEquals(5L, five.orderUnits());
        assertEquals(2L * fiveShares, five.consumed().get("BEAN"));
        assertEquals(4L * fiveShares, five.gained().get("P2_FOOD_T1_BASE"));
        assertEquals(ms, five.leftoverMs());
        assertEquals(5L, five.actionSeqAfter(), "掷点、磨损按执行次数推进");
        long sixShares = 0;
        for (int seq = 0; seq < 6; seq++) sixShares += executionShares(code, 0, seq, workEffBp);
        var unlimited = HomesteadEngine.settle(input, CONTENT);
        assertEquals(6L, unlimited.completions());
        assertEquals(6L, unlimited.orderUnits());
        assertEquals(2L * sixShares, unlimited.consumed().get("BEAN"));
        assertEquals(4L * sixShares, unlimited.gained().get("P2_FOOD_T1_BASE"));
        assertEquals(unlimited.orderUnits() + five.orderUnits(), unlimited.after(five).orderUnits());
    }

    @Test
    void limitedGatheringKeepsTheEfficiencyHarvest() {
        var result = HomesteadEngine.settle(in("G2_WOOD_T1_A", 150, 0, 0, 0, 0, 10_000, Map.of()),
                CONTENT, null, null, 1);
        assertEquals(1L, result.orderUnits());
        assertEquals(1L, result.completions());
        assertTrue(result.gained().get("PINE_TWIG") >= 24L);
    }

    @Test
    void gatherCompletesItemsAndKeepsRemainder() {
        HomesteadEngine.SettleResult r = HomesteadEngine.settle(
                in("PICK_TWIG", 1, 0, 0, 0, 0, 10_000, Map.of()), CONTENT);
        // 3 秒一件,10 秒 → 3 件 + 余 1 秒
        assertEquals(3, r.completions());
        assertEquals(1000, r.progressMs());
        assertEquals(18, r.xpGained());
        assertEquals(18, r.xpAfter());
        assertEquals(1, r.levelAfter());
        assertEquals(0, r.levelUps());
        assertEquals(gatherPieces("PICK_TWIG", "PINE_TWIG", 3, 0),
                r.gained().getOrDefault("PINE_TWIG", 0L));
        assertTrue(r.consumed().isEmpty());
        assertFalse(r.capped());
        assertFalse(r.stopped());
    }

    @Test
    void leftoverProgressCarriesIntoNextSettle() {
        HomesteadEngine.SettleResult r = HomesteadEngine.settle(
                in("PICK_TWIG", 1, 0, 0, 0, 2500, 600, Map.of()), CONTENT);
        assertEquals(1, r.completions());
        assertEquals(100, r.progressMs());
    }

    @Test
    void levelUpRaisesEfficiencyWithoutShorteningActionTime() {
        // 1→2 级要 215 经验:36 件 × 6 = 216,刚好跨过
        HomesteadEngine.SettleResult r = HomesteadEngine.settle(
                in("PICK_TWIG", 1, 0, 0, 0, 0, 108_000, Map.of()), CONTENT);
        assertEquals(36, r.completions());
        assertEquals(1, r.levelUps());
        assertEquals(2, r.levelAfter());
        assertEquals(1, r.xpAfter());
        assertEquals(0, r.progressMs());
        // 生活技能升级不再缩短单次耗时,等级转成效率:2 级基础 100bp + 超门槛 100bp
        assertEquals(3000, HomesteadEngine.msPerItem(3000, 2, 0));
        assertEquals(200, HomesteadEngine.levelEfficiencyBp(2, 1, false));
        assertEquals(200, HomesteadEngine.totalEfficiencyBp(0, 2, 1, false));
    }

    @Test
    void stopsWhenMaterialsRunOut() {
        // 豆面饼:每次耗 2 份底料和 1 份豌豆,库存 4 → 刚好 2 次,余下时间不入账
        HomesteadEngine.SettleResult r = HomesteadEngine.settle(
                in("P2_FOOD_T1_FINISH_1", 1, 0, 0, 0, 0, 100_000, Map.of("P2_FOOD_T1_BASE", 4L, "PEA", 2L)), CONTENT);
        assertEquals(2, r.completions());
        assertEquals(HomesteadConst.STOP_MATERIALS, r.stopReason());
        assertEquals(0, r.progressMs());
        assertEquals(Map.of("P2_FOOD_T1_BASE", 4L, "PEA", 2L), r.consumed());
        assertEquals(6L, r.gained().getOrDefault("P2_FOOD_T1_1", 0L));
        assertEquals(100_000, r.elapsedMs());
    }

    @Test
    void noMaterialsMeansImmediateStop() {
        HomesteadEngine.SettleResult r = HomesteadEngine.settle(
                in("P2_FOOD_T1_FINISH_1", 1, 0, 0, 0, 0, 60_000, Map.of()), CONTENT);
        assertEquals(0, r.completions());
        assertEquals(HomesteadConst.STOP_MATERIALS, r.stopReason());
        assertEquals(0, r.progressMs());
    }

    @Test
    void offlineTimeIsCappedAtTwentyFourHours() {
        long thirtyHours = 30L * 3600L * 1000L;
        HomesteadEngine.SettleResult r = HomesteadEngine.settle(
                in("PICK_TWIG", 1, 0, 0, 0, 0, thirtyHours, Map.of()), CONTENT);
        assertTrue(r.capped());
        assertEquals(HomesteadConst.OFFLINE_CAP_MS, r.elapsedMs());
        // 生活技能等级不加单次速度,24 小时恰好完成 8,640 次执行;升级只放大每次的额外份额
        assertEquals(HomesteadConst.OFFLINE_CAP_MS / 3000, r.completions());
        assertTrue(r.levelAfter() > 1);
    }

    @Test
    void clockRollbackGainsNothingButKeepsProgress() {
        HomesteadEngine.SettleInput rollback = new HomesteadEngine.SettleInput(
                CONTENT.action("PICK_TWIG"), 1, 0, 0, 1200, T0, T0 - 60_000, Map.of());
        HomesteadEngine.SettleResult r = HomesteadEngine.settle(rollback, CONTENT);
        assertEquals(0, r.completions());
        assertEquals(0, r.elapsedMs());
        assertEquals(1200, r.progressMs());
        assertTrue(r.gained().isEmpty());
        assertNull(r.stopReason());
    }

    @Test
    void rareDropsFollowDeterministicRolls() {
        // 稀有次数必须精确等于「21 位切片掷点落在 ppm 内」的次数(离线重算可复现)
        // 低阶(1/13/25)不出稀有,取 37 级的伐香樟起步
        ActionDef action = CONTENT.action("FELL_CAMPHOR");
        ActionDef.RareDrop rare = action.rares().get(0);
        assertEquals("PINE_RESIN", rare.item());
        HomesteadEngine.SettleResult r = HomesteadEngine.settle(
                in("FELL_CAMPHOR", 37, 0, 0, 0, 0, 900_000, Map.of()), CONTENT);
        long n = r.completions();
        assertTrue(n >= 60);
        long pity = HomesteadEngine.hardPity(rare, action.baseMs());
        assertTrue(pity > n, "这个窗口不该触发保底,考的是逐次掷点");
        assertEquals(rareHits("FELL_CAMPHOR", 0, n, rare.chancePpm(), 0),
                r.gained().getOrDefault(rare.item(), 0L));
    }

    @Test
    void essenceDropsFollowDeterministicRollsOnePerShare() {
        // 精华与稀有不共用通道:每份独立掷一次,每份件数恒为 1,离线重算可复现
        // 用 0 经验的测试动作隔离等级效率,避免结算中途升级改变每次的额外份额
        ActionDef action = syntheticEssenceAction();
        String code = CONTENT.essenceItem(action.skill());
        assertEquals("ESSENCE_WOOD", code);
        int ppm = CONTENT.essencePpm(action.skill(), HomesteadTier.of(action.level()), action.baseMs());
        assertTrue(ppm > 0);
        HomesteadEngine.SettleResult r = HomesteadEngine.settle(new HomesteadEngine.SettleInput(
                action, 1, 0, 0, 0, T0, T0 + 10L * 3600_000L, Map.of()), CONTENT);
        long n = r.completions();
        long hits = r.gained().getOrDefault(code, 0L);
        assertEquals(essenceHits(action.code(), 0, n, ppm), hits);
        assertTrue(hits > 0, "10 小时拾柴该出几件");
        assertTrue(hits <= n, "每份最多一件");
    }

    @Test
    void essenceBonusOnlyRaisesChance() {
        // ESSENCE 与 RARE 同公式(封顶 +50%):只放大命中概率,不改变单次件数
        ActionDef action = syntheticEssenceAction();
        String code = CONTENT.essenceItem(action.skill());
        int basePpm = CONTENT.essencePpm(action.skill(), HomesteadTier.of(action.level()), action.baseMs());
        int boosted = HomesteadEngine.scaledPpm(basePpm, 5000);
        assertEquals(basePpm * 3 / 2, boosted);
        HomesteadBonus.Bonus bonus = new HomesteadBonus.Bonus(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 5000);
        HomesteadEngine.SettleResult r = HomesteadEngine.settle(new HomesteadEngine.SettleInput(
                action, 1, 0, 0, 0, T0, T0 + 10L * 3600_000L, Map.of(),
                bonus, List.of(), HomesteadConst.OFFLINE_CAP_MS, 0L), CONTENT);
        assertEquals(essenceHits(action.code(), 0, r.completions(), boosted),
                r.gained().getOrDefault(code, 0L));
        assertTrue(r.gained().getOrDefault(code, 0L) <= r.completions(), "加成不加件数");
    }

    @Test
    void serviceEssenceSeedIsStablePerJobAndUnit() {
        // 服务件没有动作序列号:按 (jobId, 已完成件数) 派生,重连/离线重算得到同一批结果
        long first = HomesteadEngine.serviceSeed("job-1", 0);
        assertEquals(first, HomesteadEngine.serviceSeed("job-1", 0));
        assertNotEquals(first, HomesteadEngine.serviceSeed("job-1", 1));
        assertNotEquals(first, HomesteadEngine.serviceSeed("job-2", 0));
        int ppm = 500_000;
        long hits = 0;
        for (int i = 0; i < 8; i++) {
            if (HomesteadEngine.essenceHit(first, i, ppm)) hits++;
        }
        long again = 0;
        for (int i = 0; i < 8; i++) {
            if (HomesteadEngine.essenceHit(HomesteadEngine.serviceSeed("job-1", 0), i, ppm)) again++;
        }
        assertEquals(hits, again);
    }

    @Test
    void rareGuaranteeDropsOnePerCompletion() {
        // 稀有引子生效:该技能每次完成都带稀有(不再看 ppm)
        // 低阶动作已经没有稀有,用同形状的 37 级假动作考引子本身
        ActionDef action = syntheticRareAction();
        ActionDef.RareDrop rare = action.rares().get(0);
        HomesteadBonus.BuffSpan buff = new HomesteadBonus.BuffSpan(
                EffectKind.RARE_GUARANTEE, "WOOD", 10_000, T0 + 600_000);
        HomesteadEngine.SettleResult r = HomesteadEngine.settle(new HomesteadEngine.SettleInput(
                action, 1, 0, 0, 0, T0, T0 + 60_000, Map.of(),
                HomesteadBonus.NONE, List.of(buff), HomesteadConst.OFFLINE_CAP_MS, 0L), CONTENT);
        assertTrue(r.completions() > 0);
        assertEquals(r.completions(), r.gained().getOrDefault(rare.item(), 0L));
    }

    @Test
    void rareGuaranteeIsPerSkillAndHonoursExpiry() {
        ActionDef action = syntheticRareAction();
        ActionDef.RareDrop rare = action.rares().get(0);
        // 别的技能的引子对本门无效:仍按普通 ppm 掷点
        HomesteadBonus.BuffSpan otherSkill = new HomesteadBonus.BuffSpan(
                EffectKind.RARE_GUARANTEE, "STONE", 10_000, T0 + 600_000);
        HomesteadEngine.SettleResult plain = HomesteadEngine.settle(new HomesteadEngine.SettleInput(
                action, 1, 0, 0, 0, T0, T0 + 60_000, Map.of(),
                HomesteadBonus.NONE, List.of(otherSkill), HomesteadConst.OFFLINE_CAP_MS, 0L), CONTENT);
        assertEquals(rareHits(action.code(), 0, plain.completions(), rare.chancePpm(), 0),
                plain.gained().getOrDefault(rare.item(), 0L));

        // 引子 4 秒后到期:3 秒一件,游标 0/3 秒两次必出,6 秒起回到正常掷点
        HomesteadBonus.BuffSpan expiring = new HomesteadBonus.BuffSpan(
                EffectKind.RARE_GUARANTEE, "WOOD", 10_000, T0 + 4_000);
        HomesteadEngine.SettleResult split = HomesteadEngine.settle(new HomesteadEngine.SettleInput(
                action, 1, 0, 0, 0, T0, T0 + 60_000, Map.of(),
                HomesteadBonus.NONE, List.of(expiring), HomesteadConst.OFFLINE_CAP_MS, 0L), CONTENT);
        long guaranteed = 2;
        assertTrue(split.completions() > guaranteed);
        long naturalAfter = rareHits(action.code(), 0, split.completions(), rare.chancePpm(), 0)
                - rareHits(action.code(), 0, guaranteed, rare.chancePpm(), 0);
        assertEquals(guaranteed + naturalAfter, split.gained().getOrDefault(rare.item(), 0L));
    }

    /** 3 秒一件、不掉品阶门槛的测试动作:稀有 ppm 固定,便于逐次复算 */
    private static ActionDef syntheticRareAction() {
        return new ActionDef(
                "TEST_RARE_GUARANTEE", "WOOD", "试掷", "Rare Guarantee Test", 37, 3, 0,
                List.of(), List.of(ActionDef.ItemAmount.of("PINE_TWIG", 1)),
                null, List.of(new ActionDef.RareDrop("PINE_RESIN", 1, 0, 1000, 0.0)),
                null, null, null, 0);
    }

    /** 0 经验、3 秒一件的同阶测试动作:隔离等级升级,便于精确复算逐次掷点 */
    private static ActionDef syntheticEssenceAction() {
        return new ActionDef(
                "TEST_ESSENCE_ROLL", "WOOD", "试掷精华", "Essence Roll Test", 1, 3, 0,
                List.of(), List.of(ActionDef.ItemAmount.of("PINE_TWIG", 1)),
                null, null, null, null, null, 0);
    }

    @Test
    void onePercentOfEightProducesActualUnitsAndASeparateBreakdown() {
        int hits = 0;
        for (long roll = 0; roll < 100_000; roll++) {
            hits += (int) HomesteadEngine.extraUnits(8, 100, roll, HomesteadEngine.SALT_YIELD, 0);
        }
        assertTrue(hits > 7600 && hits < 8400, "8 × 1% 额外给一件的次数 " + hits);
        var bonus = new HomesteadBonus.Bonus(0, 0, 100, 0, 0, 0L, 0);
        var action = CONTENT.action("PICK_TWIG");
        var boosted = HomesteadEngine.settle(new HomesteadEngine.SettleInput(
                action, 1, 0, 0, 0, T0, T0 + 3_600_000, Map.of(), bonus), CONTENT);
        var plain = HomesteadEngine.settle(new HomesteadEngine.SettleInput(
                action, 1, 0, 0, 0, T0, T0 + 3_600_000, Map.of()), CONTENT);
        long extra = boosted.extraYield().getOrDefault("PINE_TWIG", 0L);
        assertTrue(extra > 0);
        assertEquals(plain.gained().get("PINE_TWIG") + extra, boosted.gained().get("PINE_TWIG"));
        assertTrue(plain.extraYield().isEmpty());
        assertEquals(extra * 2, boosted.after(boosted).extraYield().get("PINE_TWIG"));
    }

    @Test
    void yieldBonusAddsOneExtraPerHit() {
        HomesteadBonus.Bonus bonus = new HomesteadBonus.Bonus(0, 0, 5000, 0, 0, 0L, 0);
        // 30 秒内只做 10 次、不会升级,排除等级效率的额外产出
        HomesteadEngine.SettleInput input = new HomesteadEngine.SettleInput(
                CONTENT.action("PICK_TWIG"), 1, 0, 0, 0, T0, T0 + 30_000, Map.of(), bonus);
        HomesteadEngine.SettleResult r = HomesteadEngine.settle(input, CONTENT);
        long n = r.completions();
        assertEquals(gatherPieces("PICK_TWIG", "PINE_TWIG", n, 5000),
                r.gained().getOrDefault("PINE_TWIG", 0L));
    }

    @Test
    void saveBonusCutsMaterialsDeterministically() {
        HomesteadBonus.Bonus bonus = new HomesteadBonus.Bonus(0, 0, 0, 0, 0, 5000, 0L, 0);
        HomesteadEngine.SettleInput input = new HomesteadEngine.SettleInput(
                CONTENT.action("P2_FOOD_T1_FINISH_1"), 1, 0, 0, 0, T0, T0 + 60_000,
                Map.of("P2_FOOD_T1_BASE", 100L, "PEA", 50L), bonus);
        HomesteadEngine.SettleResult r = HomesteadEngine.settle(input, CONTENT);
        long n = r.completions();
        assertTrue(n > 0);
        assertEquals(consumedUnits("P2_FOOD_T1_FINISH_1", 2, n, 5000),
                r.consumed().getOrDefault("P2_FOOD_T1_BASE", 0L));
        assertEquals(3 * n, r.gained().getOrDefault("P2_FOOD_T1_1", 0L), "每次产 3 份饼");
    }

    @Test
    void efficiencyDoublesSharesAndConsumesMaterialsPerShare() {
        // 效率 100%:每次执行额外得 1 份,产出与经验按 2 份结算,材料也按 2 份扣
        HomesteadBonus.Bonus bonus = new HomesteadBonus.Bonus(0, 0, 0, 0, 10000, 0, 0L, 0);
        HomesteadEngine.SettleInput input = new HomesteadEngine.SettleInput(
                CONTENT.action("P2_FOOD_T1_FINISH_1"), 1, 0, 0, 0, T0, T0 + 60_000,
                Map.of("P2_FOOD_T1_BASE", 20L, "PEA", 10L), bonus);
        HomesteadEngine.SettleResult r = HomesteadEngine.settle(input, CONTENT);
        assertEquals(5, r.completions(), "每次执行两份额共扣 4 份,20 份刚好执行 5 次");
        assertEquals(30, r.gained().getOrDefault("P2_FOOD_T1_1", 0L));
        assertEquals(20, r.consumed().getOrDefault("P2_FOOD_T1_BASE", 0L));
        assertEquals(HomesteadEngine.xpFor(CONTENT.action("P2_FOOD_T1_FINISH_1").xp(), 0) * 10, r.xpGained());
    }

    @Test
    void efficiencyWithoutMaterialsStopsAtAffordableShares() {
        // 3 份材料够基础 1 份 + 额外 1 份中的一半:额外份额扣不起就不发,执行仍只算 1 次
        HomesteadBonus.Bonus bonus = new HomesteadBonus.Bonus(0, 0, 0, 0, 10000, 0, 0L, 0);
        HomesteadEngine.SettleInput input = new HomesteadEngine.SettleInput(
                CONTENT.action("P2_FOOD_T1_FINISH_1"), 1, 0, 0, 0, T0, T0 + 60_000,
                Map.of("P2_FOOD_T1_BASE", 3L, "PEA", 1L), bonus);
        HomesteadEngine.SettleResult r = HomesteadEngine.settle(input, CONTENT);
        assertEquals(1, r.completions(), "材料只够执行 1 次");
        assertEquals(3, r.gained().getOrDefault("P2_FOOD_T1_1", 0L));
        assertEquals(2, r.consumed().getOrDefault("P2_FOOD_T1_BASE", 0L));
    }

    @Test
    void quantityRoundingIsIntegerPlusRemainder() {
        long anyRoll = HomesteadEngine.roll(0, HomesteadEngine.actionHash("PICK_TWIG"), 0);
        // 整除必得:2×50% 恒为 1 件、4×25% 恒为 1 件,与掷点无关
        assertEquals(1, HomesteadEngine.extraUnits(2, 5000, anyRoll, HomesteadEngine.SALT_YIELD, 0));
        assertEquals(1, HomesteadEngine.extraUnits(4, 2500, anyRoll, HomesteadEngine.SALT_YIELD, 0));
        assertEquals(2, HomesteadEngine.extraUnits(2, 10000, anyRoll, HomesteadEngine.SALT_YIELD, 0));
        // 余数掷点:1×50% 只能是 0 或 1,同一输入永远同一结果
        long extra = HomesteadEngine.extraUnits(1, 5000, anyRoll, HomesteadEngine.SALT_YIELD, 0);
        assertTrue(extra == 0 || extra == 1);
        assertEquals(extra,
                HomesteadEngine.extraUnits(1, 5000, anyRoll, HomesteadEngine.SALT_YIELD, 0));
        // 不同条目各掷一次(序号参与派生,不会整批同进同出)
        assertNotEquals(
                HomesteadEngine.derived(anyRoll, HomesteadEngine.SALT_YIELD, 0),
                HomesteadEngine.derived(anyRoll, HomesteadEngine.SALT_YIELD, 1));
    }

    @Test
    void levelEfficiencyKicksInAboveActionLevel() {
        // 玩家等级 = 动作门槛:没有熟练级差,但仍拿等级基础 (等级-1)×100 的效率
        assertEquals(0, HomesteadEngine.levelEfficiencyBp(1, 1, false));
        assertEquals(400, HomesteadEngine.levelEfficiencyBp(5, 5, false));
        // 门槛差 100 级封顶 +100%:101 级做 1 级动作 = 10000 基础 + 10000 熟练 = 20000bp 效率
        assertEquals(20000, HomesteadEngine.levelEfficiencyBp(101, 1, false));
        // 生活技能单次耗时不再吃等级速度,150 级做 1 级动作仍是 3000ms
        assertEquals(10000, HomesteadEngine.speedBp(150, 0, 1, false));
        assertEquals(3000, HomesteadEngine.msPerItem(3000, 150, 0, 1, false));
        assertEquals(24900, HomesteadEngine.levelEfficiencyBp(150, 1, false));
        // 战斗动作保留等级速度、不吃效率:150 级拿 14900bp 速度
        assertEquals(24900, HomesteadEngine.speedBp(150, 0, 1, true));
        assertEquals(0, HomesteadEngine.levelEfficiencyBp(150, 1, true));
        assertTrue(HomesteadEngine.msPerItem(3000, 150, 0, 1, true) < 3000);
    }

    @Test
    void levelEfficiencyAddsExtraSharesPerExecution() {
        // 101 级做 1 级动作:等级效率 20000bp → 单次执行额外得 2 份,3000ms 仍是 1 次执行
        HomesteadEngine.SettleResult r = HomesteadEngine.settle(
                in("PICK_TWIG", 101, 0, 0, 0, 0, 3000, Map.of()), CONTENT);
        assertEquals(1, r.completions());
        assertEquals(0, r.progressMs());
        assertEquals(18, r.xpGained(), "6 经验 × 3 份");
        assertTrue(r.gained().getOrDefault("PINE_TWIG", 0L) >= 3, "三份额产出都应入账");
    }

    @Test
    void hardPityEndsLongDrought() {
        // 合成动作:3 秒一次、期望 0.0001 小时 → 期望不到 1 次,pity 取 2 次
        ActionDef.RareDrop pityRare =
                new ActionDef.RareDrop("PINE_RESIN", 1, 0, 1, 0.0001);
        assertEquals(2, HomesteadEngine.hardPity(pityRare, 3000));
        assertEquals(0, HomesteadEngine.hardPity(
                new ActionDef.RareDrop("PINE_RESIN", 1, 320, 0, 0.0), 3000));
        ActionDef pityAction = new ActionDef(
                "TEST_PITY", "WOOD", "试掷", "Pity Test", 1, 3, 6,
                List.of(), List.of(ActionDef.ItemAmount.of("PINE_TWIG", 1)),
                null, List.of(pityRare), null, null, null, 0);
        HomesteadEngine.SettleResult r = HomesteadEngine.settle(
                new HomesteadEngine.SettleInput(pityAction, 1, 0, 0, 0, T0, T0 + 18_000, Map.of()),
                CONTENT);
        assertEquals(6, r.completions());
        assertTrue(r.gained().getOrDefault("PINE_RESIN", 0L) >= 3,
                "2 倍期望次数的硬保底必须兑现");
        assertTrue(r.rareSinceAfter().getOrDefault("PINE_RESIN", 0L) <= 1);
    }

    @Test
    void buffExpirySplitsSettlement() {
        // 前 6 秒 +100% 速度(1500ms 一件),之后回到 3000ms:6 秒内 4 件 + 剩下 6 秒 2 件
        HomesteadBonus.BuffSpan buff = new HomesteadBonus.BuffSpan("SPEED", "ALL", 10_000, T0 + 6_000);
        HomesteadEngine.SettleInput input = new HomesteadEngine.SettleInput(
                CONTENT.action("PICK_TWIG"), 1, 0, 0, 0, T0, T0 + 12_000, Map.of(),
                HomesteadBonus.NONE, List.of(buff), HomesteadConst.OFFLINE_CAP_MS, 0L);
        HomesteadEngine.SettleResult r = HomesteadEngine.settle(input, CONTENT);
        assertEquals(6, r.completions());
        assertEquals(0, r.progressMs());
    }

    @Test
    void expiredBuffDoesNotApply() {
        HomesteadBonus.BuffSpan buff = new HomesteadBonus.BuffSpan("SPEED", "ALL", 10_000, T0 - 1);
        HomesteadEngine.SettleInput input = new HomesteadEngine.SettleInput(
                CONTENT.action("PICK_TWIG"), 1, 0, 0, 0, T0, T0 + 12_000, Map.of(),
                HomesteadBonus.NONE, List.of(buff), HomesteadConst.OFFLINE_CAP_MS, 0L);
        HomesteadEngine.SettleResult r = HomesteadEngine.settle(input, CONTENT);
        assertEquals(4, r.completions());
    }

    @Test
    void autoCarrySpanOnlyAppliesAfterItsStart() {
        // 自动续用段:第 9 秒才开始生效、第 12 秒到期 → 前 9 秒 3 件(3000ms),后 3 秒 2 件(1500ms)
        HomesteadBonus.BuffSpan refill =
                new HomesteadBonus.BuffSpan("SPEED", "ALL", 10_000, T0 + 12_000, T0 + 9_000);
        HomesteadEngine.SettleInput input = new HomesteadEngine.SettleInput(
                CONTENT.action("PICK_TWIG"), 1, 0, 0, 0, T0, T0 + 12_000, Map.of(),
                HomesteadBonus.NONE, List.of(refill), HomesteadConst.OFFLINE_CAP_MS, 0L);
        HomesteadEngine.SettleResult r = HomesteadEngine.settle(input, CONTENT);
        assertEquals(5, r.completions());
    }

    @Test
    void toolTierShortensActionTime() {
        // 工具每阶 +400bp:5 阶 = 2000bp,3000 × 10000 / 12000 向上取整 = 2500
        assertEquals(2500, HomesteadEngine.msPerItem(3000, 1, 2000));
        HomesteadEngine.SettleResult r = HomesteadEngine.settle(
                in("PICK_TWIG", 1, 0, 5, 0, 0, 3000, Map.of()), CONTENT);
        assertEquals(1, r.completions());
        assertEquals(500, r.progressMs());
    }

    @Test
    void sameInputAlwaysProducesSameResult() {
        HomesteadEngine.SettleInput input = in("PICK_BERRY", 3, 120, 2, 17, 700, 3_600_000, Map.of());
        HomesteadEngine.SettleResult a = HomesteadEngine.settle(input, CONTENT);
        HomesteadEngine.SettleResult b = HomesteadEngine.settle(input, CONTENT);
        assertEquals(a, b);
    }

    @Test
    void repeatedSettleChunksMatchOneLongSettle() {
        // 分两次结算(模拟页面刷新)= 一次长结算,证明掷点只依赖 (玩家, 动作, 次数)
        HomesteadEngine.SettleResult first = HomesteadEngine.settle(
                in("PICK_TWIG", 1, 0, 0, 0, 0, 12_000, Map.of()), CONTENT);
        HomesteadEngine.SettleResult second = HomesteadEngine.settle(
                in("PICK_TWIG", first.levelAfter(), first.xpAfter(), 0,
                        first.actionSeqAfter(), first.progressMs(), 33_000, Map.of()), CONTENT);
        HomesteadEngine.SettleResult once = HomesteadEngine.settle(
                in("PICK_TWIG", 1, 0, 0, 0, 0, 45_000, Map.of()), CONTENT);
        assertEquals(once.completions(), first.completions() + second.completions());
        assertEquals(once.gained(), merge(first.gained(), second.gained()));
        assertEquals(once.actionSeqAfter(), second.actionSeqAfter());
        assertEquals(once.xpAfter(), second.xpAfter());
    }

    @Test
    void pendingXpIsPromotedEvenWithNoElapsedTime() {
        // 存档里经验已够但等级没推上去(旧内容曲线变更等):结算先补升级,再按新等级算
        HomesteadEngine.SettleResult r = HomesteadEngine.settle(
                in("PICK_TWIG", 1, 216, 0, 0, 0, 0, Map.of()), CONTENT);
        assertEquals(0, r.completions());
        assertEquals(2, r.levelAfter());
        assertEquals(1, r.xpAfter());
    }

    @Test
    void levelStopsAtMaxLevel() {
        HomesteadEngine.SettleResult r = HomesteadEngine.settle(
                in("PICK_TWIG", 150, 999_999, 0, 0, 0, 0, Map.of()), CONTENT);
        assertEquals(150, r.levelAfter());
        assertEquals(0, r.xpAfter(), "满级不再保留经验溢出");
        assertEquals(0L, r.xpCredited());
        assertEquals(0L, r.xpCarryBpAfter());
        assertEquals(0, r.levelUps());
    }

    @Test
    void extraCapExtendsOfflineWindow() {
        long fiftyHours = 50L * 3600_000L;
        long cap44h = HomesteadConst.OFFLINE_CAP_MS + 20L * 3600_000L;
        HomesteadEngine.SettleInput geared = new HomesteadEngine.SettleInput(
                CONTENT.action("PICK_TWIG"), 1, 0, 0, 0, T0, T0 + fiftyHours, Map.of(),
                HomesteadBonus.NONE, List.of(), cap44h, 0L);
        HomesteadEngine.SettleResult withBarn = HomesteadEngine.settle(geared, CONTENT);
        HomesteadEngine.SettleResult withoutBarn = HomesteadEngine.settle(
                in("PICK_TWIG", 1, 0, 0, 0, 0, fiftyHours, Map.of()), CONTENT);
        assertTrue(withBarn.capped());
        assertEquals(cap44h, withBarn.elapsedMs());
        assertEquals(HomesteadConst.OFFLINE_CAP_MS, withoutBarn.elapsedMs());
        assertTrue(withBarn.completions() > withoutBarn.completions());
    }

    @Test
    void completionLimitStopsAndHandsBackLeftoverTime() {
        // 队列任务做满 2 次就收:3 秒一件,10 秒窗口里还剩 4 秒交给下一件任务
        HomesteadEngine.SettleResult r = HomesteadEngine.settle(
                in("PICK_TWIG", 1, 0, 0, 0, 0, 10_000, Map.of()), CONTENT, null, null, 2L);
        assertEquals(2, r.completions());
        assertEquals(HomesteadConst.STOP_TIMES, r.stopReason());
        assertTrue(r.stopped());
        assertEquals(0, r.progressMs());
        assertEquals(4_000, r.leftoverMs());
        assertEquals(gatherPieces("PICK_TWIG", "PINE_TWIG", 2, 0),
                r.gained().getOrDefault("PINE_TWIG", 0L));
    }

    @Test
    void completionLimitBeyondWindowDoesNotStop() {
        // 窗口只够 3 件、却排了 5 件:按窗口收,不算做满,也不留余时
        HomesteadEngine.SettleResult r = HomesteadEngine.settle(
                in("PICK_TWIG", 1, 0, 0, 0, 0, 10_000, Map.of()), CONTENT, null, null, 5L);
        assertEquals(3, r.completions());
        assertFalse(r.stopped());
        assertEquals(1_000, r.progressMs());
        assertEquals(0, r.leftoverMs());
    }

    @Test
    void carriedProgressCountsTowardTheCompletionLimit() {
        // 上一趟留了 2500ms:第一件只再走 500ms,10 秒窗口做满 2 件还剩 6500ms
        HomesteadEngine.SettleResult r = HomesteadEngine.settle(
                in("PICK_TWIG", 1, 0, 0, 0, 2500, 10_000, Map.of()), CONTENT, null, null, 2L);
        assertEquals(2, r.completions());
        assertEquals(HomesteadConst.STOP_TIMES, r.stopReason());
        assertEquals(6_500, r.leftoverMs());
    }

    /** 与引擎同口径:普通采集 n 次该产物的总件数(区间掷点 + 多收加成) */
    @Test
    void xpGrantKeepsFractionalBonusAcrossSettlements() {
        var one = HomesteadEngine.xpGrant(6, 100, 0, 1332);
        assertEquals(8_071L, one.xp(), "1,332 次 × 6 × 1.01");
        assertEquals(9_200L, one.carryBp(), "余 0.92 份");
        var ten = HomesteadEngine.xpGrant(6, 1000, 0, 1332);
        assertEquals(8_791L, ten.xp(), "1,332 次 × 6 × 1.10");
        assertEquals(2_000L, ten.carryBp(), "余 0.20 份");

        long carry = 0;
        long total = 0;
        for (int i = 0; i < 16; i++) {
            var g = HomesteadEngine.xpGrant(6, 100, carry, 1);
            total += g.xp();
            carry = g.carryBp();
        }
        assertEquals(96L, total);
        assertEquals(9_600L, carry);
        var seventeenth = HomesteadEngine.xpGrant(6, 100, carry, 1);
        assertEquals(7L, seventeenth.xp());
        assertEquals(200L, seventeenth.carryBp());
        var hundred = HomesteadEngine.xpGrant(6, 100, 0, 100);
        assertEquals(606L, hundred.xp());
        assertEquals(0L, hundred.carryBp());
        assertEquals(new HomesteadEngine.XpGrant(0, 1234), HomesteadEngine.xpGrant(0, 100, 1234, 1));
    }

    @Test
    void settleCarriesXpBonusAndMaxLevelReportsGeneratedXpSeparately() {
        var action = CONTENT.action("G2_WOOD_T1_MAIN");
        var bonus = new HomesteadBonus.Bonus(0, 100, 0, 0, 0, 0, 0L, 0);
        long carry = 0;
        long xp = 0;
        for (int i = 0; i < 17; i++) {
            var r = HomesteadEngine.settle(new HomesteadEngine.SettleInput(action, 1, xp, i, 0,
                    T0 + i * 3000L, T0 + (i + 1) * 3000L, Map.of(), bonus, List.of(), HomesteadConst.OFFLINE_CAP_MS,
                    0L, Map.of(), null, carry), CONTENT);
            assertEquals(1, r.completions());
            xp = r.xpAfter();
            carry = r.xpCarryBpAfter();
        }
        assertEquals(103L, xp, "前 16 次 96，第 17 次进位 7");
        assertEquals(200L, carry);
        var next = HomesteadEngine.settle(new HomesteadEngine.SettleInput(action, 1, xp, 17, 0,
                T0 + 51_000L, T0 + 54_000L, Map.of(), bonus, List.of(), HomesteadConst.OFFLINE_CAP_MS,
                0L, Map.of(), null, carry), CONTENT);
        assertEquals(109L, next.xpAfter(), "第 18 次再得 6，余数保持 800");
        assertEquals(800L, next.xpCarryBpAfter());

        var max = HomesteadEngine.settle(new HomesteadEngine.SettleInput(action, 150, 0, 0, 0,
                T0, T0 + 3000L, Map.of(), HomesteadBonus.NONE, List.of(), HomesteadConst.OFFLINE_CAP_MS,
                0L, Map.of(), null, 4321L), CONTENT);
        int workEffBp = HomesteadEngine.totalEfficiencyBp(0, 150, action.level(), false);
        long maxRoll = HomesteadEngine.roll(0, HomesteadEngine.actionHash(action.code()), 0);
        int extraWork = (int) Math.min(4L,
                HomesteadEngine.extraUnits(1L, workEffBp, maxRoll, HomesteadEngine.SALT_WORK, 0));
        assertEquals(1, max.completions(), "生活技能等级不再缩短单轮耗时");
        assertEquals(6L * (extraWork + 1), max.xpGained(), "仍统计工作产生的经验(含等级效率额外份额)");
        assertEquals(0L, max.xpCredited(), "满级不再入账可用经验");
        assertEquals(0L, max.xpAfter());
        assertEquals(0L, max.xpCarryBpAfter());
        assertTrue(max.gained().getOrDefault("SMALL_TIMBER", 0L) > 0, "物品照常发放");
    }

    @Test
    void longBacklogIsPendingTimeNotPartialProgress() {
        var action = CONTENT.action("G2_WOOD_T1_MAIN");
        var bonus = new HomesteadBonus.Bonus(30000, 0, 0, 0, 0, 0, 0L, 20);
        long cap = HomesteadConst.OFFLINE_CAP_MS + 20L * 3600_000L;
        long end = T0 + 50L * 3600_000L;
        var first = HomesteadEngine.settle(new HomesteadEngine.SettleInput(action, 150, 0, 0, 0,
                T0, end, Map.of(), bonus, List.of(), cap, 0L), CONTENT);
        assertEquals(HomesteadConst.MAX_COMPLETIONS_PER_SETTLE, first.completions());
        assertEquals(0L, first.progressMs(), "待结算完整时段不能混进单件进度");
        assertEquals(cap - first.completions() * 750L, first.pendingMs());
        assertFalse(first.stopped());

        var rest = HomesteadEngine.settle(new HomesteadEngine.SettleInput(action, 150, 0, first.actionSeqAfter(), 0,
                end - first.pendingMs(), end, Map.of(), bonus, List.of(), first.pendingMs(), 0L), CONTENT);
        assertEquals(cap / 750L - first.completions(), rest.completions());
        assertEquals(0L, rest.progressMs());
        assertEquals(0L, rest.pendingMs());
        assertEquals(cap / 750L, first.completions() + rest.completions());
    }

    private static long gatherPieces(String actionCode, String item, long upto, int yieldBp) {
        return gatherPieces(actionCode, item, upto, yieldBp, 0L);
    }

    private static long gatherPieces(String actionCode, String item, long upto, int yieldBp, long seed) {
        return gatherPieces(actionCode, item, upto, yieldBp, seed, 0);
    }

    private static long gatherPieces(String actionCode, String item, long upto, int yieldBp, long seed,
                                     int workEffBp) {
        int hash = HomesteadEngine.actionHash(actionCode);
        ActionDef.ItemAmount out = CONTENT.action(actionCode).yields().stream()
                .filter(one -> one.item().equals(item)).findFirst().orElseThrow();
        long sum = 0;
        for (long seq = 1; seq <= upto; seq++) {
            long baseRoll = HomesteadEngine.roll(seed, hash, seq - 1);
            int extraWork = (int) Math.min(4L,
                    HomesteadEngine.extraUnits(1L, workEffBp, baseRoll, HomesteadEngine.SALT_WORK, 0));
            for (int rep = 0; rep <= extraWork; rep++) {
                long repRoll = rep == 0 ? baseRoll : HomesteadEngine.derived(baseRoll, HomesteadEngine.SALT_WORK, rep);
                long base = HomesteadEngine.rollQty(out, repRoll, rep);
                sum += base + HomesteadEngine.extraUnits(base, yieldBp, repRoll, HomesteadEngine.SALT_YIELD, rep);
            }
        }
        return sum;
    }

    /** 与引擎同口径:地区采集 n 次的逐件产出(等权抽池 + 该件区间) */
    private static Map<String, Long> zoneGain(String actionCode, long upto) {
        int hash = HomesteadEngine.actionHash(actionCode);
        List<ActionDef.ItemAmount> yields = CONTENT.action(actionCode).yields();
        Map<String, Long> out = new java.util.HashMap<>();
        for (long seq = 1; seq <= upto; seq++) {
            long baseRoll = HomesteadEngine.roll(0, hash, seq - 1);
            int pick = (int) Long.remainderUnsigned(
                    HomesteadEngine.derived(baseRoll, HomesteadEngine.SALT_ZONE, 0), yields.size());
            ActionDef.ItemAmount one = yields.get(pick);
            out.merge(one.item(), HomesteadEngine.rollQty(one, baseRoll, 0), Long::sum);
        }
        return out;
    }

    /** 与引擎同口径:第 seqIndex 次自然执行在给定效率下结算的份额数(1 + 额外份) */
    private static long executionShares(String actionCode, long seed, long seqIndex, int workEffBp) {
        long baseRoll = HomesteadEngine.roll(seed, HomesteadEngine.actionHash(actionCode), seqIndex);
        return 1 + Math.min(4L,
                HomesteadEngine.extraUnits(1L, workEffBp, baseRoll, HomesteadEngine.SALT_WORK, 0));
    }

    /** 与引擎同口径:某动作 n 次完成按节约加成实扣的材料件数(单输入动作) */
    private static long consumedUnits(String actionCode, long qty, long upto, int saveBp) {
        int hash = HomesteadEngine.actionHash(actionCode);
        long sum = 0;
        for (long seq = 1; seq <= upto; seq++) {
            long baseRoll = HomesteadEngine.roll(0, hash, seq - 1);
            long saved = HomesteadEngine.extraUnits(qty, saveBp, baseRoll, HomesteadEngine.SALT_SAVE, 0);
            sum += qty - saved;
        }
        return sum;
    }

    /** 与引擎同口径:逐次完成时某条产出多出的件数合计(seq 从 1 数到 upto) */
    private static long extras(String actionCode, long seed, long upto, long qty, int bp,
                               long salt, int index) {
        int hash = HomesteadEngine.actionHash(actionCode);
        long sum = 0;
        for (long seq = 1; seq <= upto; seq++) {
            long baseRoll = HomesteadEngine.roll(seed, hash, seq - 1);
            sum += HomesteadEngine.extraUnits(qty, bp, baseRoll, salt, index);
        }
        return sum;
    }

    /** 与引擎同口径:单条稀有的命中次数(21 位切片,ppm) */
    private static long rareHits(String actionCode, long seed, long upto, int ppm, int index) {
        int hash = HomesteadEngine.actionHash(actionCode);
        long n = 0;
        for (long seq = 1; seq <= upto; seq++) {
            long baseRoll = HomesteadEngine.roll(seed, hash, seq - 1);
            long draw = HomesteadEngine.derived(baseRoll, HomesteadEngine.SALT_RARE, index);
            if (HomesteadEngine.rareHit(draw, ppm)) {
                n++;
            }
        }
        return n;
    }

    /** 与引擎同口径:某动作 n 次完成的精华命中次数(独立通道,index 固定 0) */
    private static long essenceHits(String actionCode, long seed, long upto, int ppm) {
        int hash = HomesteadEngine.actionHash(actionCode);
        long n = 0;
        for (long seq = 1; seq <= upto; seq++) {
            long baseRoll = HomesteadEngine.roll(seed, hash, seq - 1);
            if (HomesteadEngine.essenceHit(baseRoll, 0, ppm)) {
                n++;
            }
        }
        return n;
    }

    @Test
    void zoneGatherTakesOnepieceFromThePoolPerCompletion() {
        ActionDef zone = CONTENT.action("ZONE_WOOD_T1");
        // 90 秒内未升级,保持每次完成一件抽取,便于逐次复算
        HomesteadEngine.SettleResult r = HomesteadEngine.settle(
                in(zone.code(), 1, 0, 0, 0, 0, 90_000, Map.of()), CONTENT);
        // 与同阶单采同耗时同经验:每次完成从池里取一件,数量按该件的区间
        assertEquals(zoneGain(zone.code(), r.completions()), r.gained(), "每次完成记一件抽取,数量按区间");
        assertTrue(r.gained().keySet().stream().allMatch(code ->
                zone.yields().stream().anyMatch(m -> m.item().equals(code))), "只能出候选池里的东西");
        assertTrue(r.gained().keySet().stream().noneMatch(code -> CONTENT.item(code).rareDrop()), "地区不掉稀有");
        assertTrue(r.gained().size() > 1, "池子的每件都应有机会出现");
        // 每次完成的抽取都要记到产物上:任务进度按「抽中了哪件」匹配
        long picks = r.zonePicks().values().stream().mapToLong(Long::longValue).sum();
        assertEquals(r.completions(), picks, "每次完成记一次抽取");
        assertTrue(r.zonePicks().keySet().stream().allMatch(code ->
                zone.yields().stream().anyMatch(m -> m.item().equals(code))), "抽取只落在候选池产物上");
        assertEquals(r, HomesteadEngine.settle(
                in(zone.code(), 1, 0, 0, 0, 0, 90_000, Map.of()), CONTENT));
    }

    @Test
    void zoneAndSingleGatherYieldTheSamePiecesPerHour() {
        HomesteadEngine.SettleResult zone = HomesteadEngine.settle(
                in("ZONE_WOOD_T1", 1, 0, 0, 0, 0, 90_000, Map.of()), CONTENT);
        HomesteadEngine.SettleResult single = HomesteadEngine.settle(
                in("PICK_MULBERRY_BRANCH", 1, 0, 0, 0, 0, 90_000, Map.of()), CONTENT);
        assertEquals(single.completions(), zone.completions(), "地区不能比单采更慢");
        assertEquals(gatherPieces("PICK_MULBERRY_BRANCH", "MULBERRY_BRANCH", single.completions(), 0),
                single.gained().getOrDefault("MULBERRY_BRANCH", 0L), "单采按自己的区间结算");
    }

    private static Map<String, Long> merge(Map<String, Long> a, Map<String, Long> b) {
        Map<String, Long> out = new java.util.HashMap<>(a);
        b.forEach((k, v) -> out.merge(k, v, Long::sum));
        return out;
    }
}
