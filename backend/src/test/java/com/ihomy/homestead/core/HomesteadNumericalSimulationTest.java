package com.ihomy.homestead.core;

import com.ihomy.homestead.HomesteadConst;
import com.ihomy.homestead.content.*;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * P2 数值模拟:全部用正式内容加载器和真实引擎计算,产物写到 -Dhomestead.report.dir(默认 target/homestead-report)。
 * 不改正式参数、不连库、不执行旧重平衡脚本。
 */
class HomesteadNumericalSimulationTest {
    private static final HomesteadContent CONTENT = new HomesteadContent();
    private static final int SEED = 7;
    private static final long HOUR = 3_600_000L;

    private static Path reportDir() {
        String dir = System.getProperty("homestead.report.dir");
        return dir == null || dir.isBlank() ? Path.of("target", "homestead-report") : Path.of(dir);
    }

    @Test
    void generatesReproducibleNumericalBaselineAndCandidateReports() throws Exception {
        Path dir = reportDir();
        Files.createDirectories(dir);
        gatherReport(dir);
        upgradeReport(dir);
        craftingReport(dir);
        foodChainReport(dir);
        bracerReport(dir);
        expeditionReport(dir);
        tradeReport(dir);
        p0Report(dir);
        combatReport(dir);
        summaryReport(dir);
    }

    private static String esc(String value) {
        if (value == null) return "";
        return value.contains(",") || value.contains("\"") || value.contains("\n")
                ? "\"" + value.replace("\"", "\"\"") + "\"" : value;
    }

    private static String row(Object... values) {
        return String.join(",", Arrays.stream(values).map(v -> esc(String.valueOf(v))).toList()) + "\n";
    }

    private static List<String[]> readBaseline() throws IOException {
        Path path = Path.of("..", "docs", "设计想法", "功能", "瓦舍炊烟-采集数值基线.csv");
        if (!Files.exists(path)) return List.of();
        List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
        List<String[]> rows = new ArrayList<>();
        for (int i = 1; i < lines.size(); i++) {
            if (!lines.get(i).isBlank()) rows.add(lines.get(i).split(",", -1));
        }
        return rows;
    }

    /** 216 条标准采集入口:G2_ 排除 120/140 精修,定向 18 + 场景 6 每阶。 */
    private void gatherReport(Path dir) throws IOException {
        Map<String, String[]> baseline = new LinkedHashMap<>();
        for (String[] line : readBaseline()) baseline.put(line[0], line);
        int count = 0;
        StringBuilder out = new StringBuilder();
        out.append(row("code", "skill", "tier", "level", "mode", "baseMs", "perMsBeforeCsv", "perMsAfterEngine",
                "xpBeforeCsv", "xpAfterCheck", "essenceBeforeCsv", "essenceAfterPpm",
                "qtyPerRunBeforeCsv", "qtyPerRunAfter", "copperPerRunBeforeCsv", "copperPerRunAfter",
                "copperPerHourBeforeCsv", "copperPerHourAfter", "qtyPerHourBeforeCsv", "qtyPerHourAfter",
                "xpPerHourBeforeCsv", "xpPerHourAfter", "perMsDelta", "qtyPerHourDelta", "xpPerHourDelta"));
        double maxQtyDelta = 0, maxXpDelta = 0, maxQtyRel = 0, maxXpRel = 0;
        for (ActionDef action : CONTENT.actions()) {
            if (!action.code().startsWith("G2_")) continue;
            if (action.code().contains("_M120") || action.code().contains("_M140")) continue;
            boolean scene = CONTENT.production().gatherAll(action.code());
            int pool = scene && !action.yields().isEmpty() ? action.yields().size() : 1;
            double share = scene && pool > 1
                    ? (Math.pow(pool, pool) + Math.pow(pool - 1, pool)) / Math.pow(pool, pool + 1)
                    : 1.0 / pool;
            long perMs = HomesteadEngine.msPerItem(action.baseMs(), action.level(), 0, action.level(), false);
            double reps = throughput(action.level(), action);
            int tier = HomesteadTier.of(action.level());
            int essence = CONTENT.essencePpm(action.skill(), tier, action.baseMs());
            double qtyRun = 0, copperRun = 0;
            for (ActionDef.ItemAmount yield : action.yields()) {
                double avg = (yield.qty() + yield.maxQty()) / 2.0 * share;
                qtyRun += avg;
                copperRun += avg * CONTENT.sellPrice(yield.item());
            }
            // 没有本地历史 CSV 的构建也要独立校验 216 个入口的期望产量。
            boolean main = action.code().endsWith("_MAIN");
            double expectedRun = main ? 6 : 12;
            if (tier >= 4) {
                if ("RANCH".equals(action.skill())) expectedRun = main ? 6 : 9;
                else expectedRun = main ? 9 : 12;
            }
            if (scene) {
                double baseRun = tier < 4 ? 10 : "RANCH".equals(action.skill()) ? 8 : 11;
                expectedRun = baseRun * 35.0 / 27.0;
            }
            assertEquals(expectedRun, qtyRun, 1e-8, action.code());
            long expectedMs = List.of(3, 5, 10, 15, 25, 38, 56, 78, 105).get(tier - 1) * 1_000L;
            int expectedXp = List.of(6, 13, 30, 51, 225, 912, 3_024, 5_760, 10_816).get(tier - 1);
            assertEquals(expectedMs, perMs, action.code());
            assertEquals(expectedXp, action.xp(), action.code());
            double qtyHour = qtyRun * reps * HOUR / perMs;
            double xpHour = action.xp() * reps * HOUR / perMs;
            String[] before = baseline.get(action.code());
            double perMsBefore = before == null ? Double.NaN : parseDouble(before[8]);
            double essenceBefore = before == null ? Double.NaN : parseDouble(before[12]);
            double qtyRunBefore = before == null ? Double.NaN : parseDouble(before[13]);
            double copperRunBefore = before == null ? Double.NaN : parseDouble(before[14]);
            double copperHourBefore = before == null ? Double.NaN : parseDouble(before[15]);
            double qtyHourBefore = before == null ? Double.NaN : parseDouble(before[16]);
            double xpHourBefore = before == null ? Double.NaN : parseDouble(before[17]);
            double xpBefore = before == null ? Double.NaN : parseDouble(before[9]);
            double qtyDelta = before == null ? 0 : qtyHour - qtyHourBefore;
            double xpDelta = before == null ? 0 : xpHour - xpHourBefore;
            maxQtyDelta = Math.max(maxQtyDelta, Math.abs(qtyDelta));
            maxXpDelta = Math.max(maxXpDelta, Math.abs(xpDelta));
            if (before != null) {
                double timeRatio = parseDouble(before[7]) / expectedMs;
                double adjustedHour = qtyHourBefore * expectedRun / qtyRunBefore * timeRatio;
                double adjustedXp = xpHourBefore * expectedXp / xpBefore * timeRatio;
                maxQtyRel = Math.max(maxQtyRel, Math.abs(qtyHour - adjustedHour) / adjustedHour);
                maxXpRel = Math.max(maxXpRel, Math.abs(xpHour - adjustedXp) / Math.max(1.0, adjustedXp));
            }
            out.append(row(action.code(), action.skill(), tier, action.level(), scene ? "ALL" : "DIRECTED",
                    action.baseMs(), perMsBefore, perMs, xpBefore, action.xp(), essenceBefore, essence,
                    qtyRunBefore, fmt(qtyRun), copperRunBefore, fmt(copperRun),
                    copperHourBefore, fmt(copperRun * reps * HOUR / perMs), qtyHourBefore, fmt(qtyHour), xpHourBefore, fmt(xpHour),
                    before == null ? "" : perMs - perMsBefore, fmt(qtyDelta), fmt(xpDelta)));
            count++;
        }
        assertEquals(216, count, "标准采集入口应为 216 条");
        // 报告保留相对旧版的实际增减。断言先扣除有意调整的产量、单次经验与工期差，余差只允许来自旧版毫秒取整。
        assertTrue(maxQtyRel < 0.002, "与折算基线的件数/小时偏差过大: " + maxQtyRel + "，原始最大增减 " + maxQtyDelta);
        assertTrue(maxXpRel < 0.002, "与折算基线的经验/小时偏差应仅来自整数毫秒取整: " + maxXpRel + " / " + maxXpDelta);
        Files.writeString(dir.resolve("gather-216.csv"), out, StandardCharsets.UTF_8);
    }

    /** 生活技能在指定等级做该动作的长期期望完成遍数 = 1 + 等级效率/10000 */
    private static double throughput(int level, ActionDef action) {
        return 1.0 + HomesteadEngine.totalEfficiencyBp(0, level, action.level(), false) / 10000.0;
    }

    private static double parseDouble(String value) {
        if (value == null || value.isBlank()) return Double.NaN;
        return Double.parseDouble(value.trim());
    }

    private static String fmt(double value) {
        return String.format(Locale.ROOT, "%.6f", value);
    }

    /** 单技能拾柴从零升级:每到门槛立即换同阶主木,120/140 切精修;只计实际工作小时。 */
    private void upgradeReport(Path dir) throws IOException {
        int[] targets = {13, 25, 37, 50, 62, 75, 88, 100, 120, 140, 150};
        StringBuilder out = new StringBuilder();
        out.append(row("targetLevel", "hours", "expectedHoursFromPlan", "deltaHours", "engineMsPerItemAtTarget"));
        double[] expected = {1.86, 11.48, 50.97, 215.07, 438.15, 767.00, 1210.70, 1858.69, 3203.89, 4843.26, 5771.08};
        int level = 1;
        long xp = 0;
        double hours = 0;
        int index = 0;
        for (int target : targets) {
            while (level < target) {
                ActionDef action = woodActionFor(level);
                long need = CONTENT.xpForNextLevel(level);
                long remaining = Math.max(1, need - xp);
                long runs = (remaining + action.xp() - 1) / action.xp();
                long perMs = HomesteadEngine.msPerItem(action.baseMs(), level, 0, action.level(), false);
                hours += runs * perMs / (3_600_000.0 * throughput(level, action));
                xp = xp + runs * action.xp() - need;
                level++;
                if (xp >= CONTENT.xpForNextLevel(level)) {
                    // 允许一次溢出升多级
                    while (level < 150 && xp >= CONTENT.xpForNextLevel(level)) {
                        xp -= CONTENT.xpForNextLevel(level);
                        level++;
                    }
                }
            }
            ActionDef at = woodActionFor(target);
            long perMs = HomesteadEngine.msPerItem(at.baseMs(), target, 0, at.level(), false);
            double delta = hours - expected[index];
            assertTrue(Math.abs(delta) < expected[index] * 0.001 + 0.02,
                    "升级耗时与方案基线偏差:" + target + " -> " + hours);
            out.append(row(target, String.format(Locale.ROOT, "%.2f", hours), expected[index],
                    String.format(Locale.ROOT, "%.2f", delta), perMs));
            index++;
        }
        Files.writeString(dir.resolve("upgrade-hours.csv"), out, StandardCharsets.UTF_8);
    }

    private static ActionDef woodActionFor(int level) {
        int tier = HomesteadTier.of(level);
        if (level >= 140) return CONTENT.action("G2_WOOD_M140");
        if (level >= 120) return CONTENT.action("G2_WOOD_M120");
        return CONTENT.action("G2_WOOD_T" + tier + "_MAIN");
    }

    /** 所有 P2_ 加工/食饮动作 + 木作样本:可售成品报库存增值,不可售物品只报用途成本。 */
    private void craftingReport(Path dir) throws IOException {
        StringBuilder out = new StringBuilder();
        out.append(row("code", "skill", "tier", "level", "baseMs", "perMsAtLevel", "inputValue", "outputValue",
                "outputSellable", "netPerRun", "netPerHour", "inputs", "outputs", "valuationNote"));
        List<ActionDef> targets = new ArrayList<>();
        for (ActionDef action : CONTENT.actions()) {
            if (action.code().startsWith("P2_")) targets.add(action);
        }
        for (String code : List.of("SAW_PLANK", "GRIND_ROUGH")) {
            ActionDef action = CONTENT.action(code);
            if (action != null) targets.add(action);
        }
        for (ActionDef action : targets) {
            if (action.inputs().isEmpty() || action.battle() != null) continue;
            long inputValue = 0;
            for (ActionDef.ItemAmount input : action.inputs()) inputValue += input.qty() * CONTENT.sellPrice(input.item());
            long outputValue = 0;
            boolean sellable = true;
            for (ActionDef.ItemAmount output : action.yields()) {
                if (CONTENT.sellPrice(output.item()) <= 0) sellable = false;
                outputValue += output.qty() * CONTENT.sellPrice(output.item());
            }
            long perMs = HomesteadEngine.msPerItem(action.baseMs(), action.level(), 0, action.level(), false);
            double reps = throughput(action.level(), action);
            Object net = sellable ? outputValue - inputValue : "N/A";
            Object perHour = sellable ? (outputValue - inputValue) * reps * HOUR / perMs : "N/A";
            out.append(row(action.code(), action.skill(), HomesteadTier.of(action.level()), action.level(), action.baseMs(),
                    perMs, inputValue, outputValue, sellable, net, perHour,
                    action.inputs().stream().map(i -> i.item() + "x" + i.qty()).toList(),
                    action.yields().stream().map(i -> i.item() + "x" + i.qty()).toList(),
                    sellable ? "EXISTING_STOCK_VALUE_ADDED" : "UNSELLABLE_USE_ONLY"));
        }
        Files.writeString(dir.resolve("craft-net.csv"), out, StandardCharsets.UTF_8);
    }

    /** 108 条食饮路线:链首成品、档位、技能、中间/收尾工序与输入输出闭包。 */
    private void foodChainReport(Path dir) throws IOException {
        StringBuilder out = new StringBuilder();
        out.append(row("chainItem", "skill", "tier", "actions", "steps", "inputItems", "outputItems",
                "materialCostAtSellPrice", "finalActionMs"));
        for (var chain : CONTENT.production().foodChains()) {
            List<String> actions = new ArrayList<>();
            TreeSet<String> inputs = new TreeSet<>();
            TreeSet<String> outputs = new TreeSet<>();
            long cost = 0;
            long finalMs = 0;
            for (String code : chain.actions()) {
                ActionDef action = CONTENT.action(code);
                if (action == null) continue;
                actions.add(code);
                finalMs = HomesteadEngine.msPerItem(action.baseMs(), action.level(), 0, action.level(), false);
                for (var input : action.inputs()) {
                    inputs.add(input.item());
                    cost += input.qty() * CONTENT.sellPrice(input.item());
                }
                for (var output : action.yields()) outputs.add(output.item());
            }
            out.append(row(chain.item(), chain.skill(), chain.tier(), actions, actions.size(),
                    inputs, outputs, cost, finalMs));
        }
        assertEquals(108, CONTENT.production().foodChains().size());
        Files.writeString(dir.resolve("food-chains-108.csv"), out, StandardCharsets.UTF_8);
    }

    /** 同一件水泽护腕 8 小时:初始磨损 0 与 2000,快收/护线两种姿态。 */
    private void bracerReport(Path dir) throws IOException {
        var catalog = CONTENT.crafting();
        var action = CONTENT.action("G2_FISHING_T4_MAIN");
        var reel = catalog.resolve(CONTENT.gear("REEL_FAST"), null, 4, Map.of());
        var guard = catalog.resolve(CONTENT.gear("WATER_GUARD"), null, 4, Map.of());
        var bracer = catalog.merge(CONTENT.gear("WATER_WRAP"), reel, guard);
        long t0 = 1_700_000_000_000L;
        StringBuilder out = new StringBuilder();
        out.append(row("stance", "initialWear", "completions", "silverFish", "xp", "addedWear", "enhanceAfter",
                "wearAfter", "repairStonesToPlus4"));
        for (String stance : List.of("REEL", "GUARD")) {
            var spec = bracer.withStance(stance);
            var worn = new HomesteadBonus.WornGear("WATER_WRAP", "COMMON", 0, List.of(), "", 0, List.of(), spec);
            var bonus = HomesteadBonus.resolve(CONTENT, action, 4, 4, List.of(worn), Map.of(), Set.of());
            var result = HomesteadEngine.settle(new HomesteadEngine.SettleInput(action, 37, 0, 0, 0,
                    t0, t0 + 8 * HOUR, Map.of(), bonus, List.of(), 86_400_000L, SEED), CONTENT);
            int guardBp = spec.activeEffects().stream().filter(e -> EffectKind.WEAR_GUARD.equals(e.kind()))
                    .mapToInt(e -> e.bp()).max().orElse(0);
            int added = HomesteadEnhance.guardedWear(0, result.completions(), guardBp);
            int online = 0;
            for (int seq = 0; seq < result.completions(); seq++) online += HomesteadEnhance.guardedWear(seq, 1, guardBp);
            assertEquals(added, online, "护线按累计动作序号折算,逐件与整批一致");
            for (int initialWear : List.of(0, 2000)) {
                var after = HomesteadEnhance.wearAfter(initialWear, 4, 0, added, CONTENT.enhance().decayActions());
                int stones = Math.max(0, 4 - after.enhance());
                out.append(row(stance, initialWear, result.completions(),
                        result.gained().getOrDefault("SILVER_FISH", 0L), result.xpGained(), added,
                        after.enhance(), after.wear(), stones));
            }
            assertTrue(result.completions() > 0);
        }
        Files.writeString(dir.resolve("gear-water-brace.csv"), out, StandardCharsets.UTF_8);
    }

    /** 探险算例:技能 20、战力 40、难度 105,遍历 -1000..1000。 */
    private void expeditionReport(Path dir) throws IOException {
        int successNoKit = 0, successKit = 0;
        int base = 3 * 20 + 40;
        for (int j = -1000; j <= 1000; j++) {
            int score = Math.floorDiv(base * (10000 + j), 10000);
            if (score >= 105) successNoKit++;
            if (score + 10 >= 105) successKit++;
        }
        assertEquals(501, successNoKit);
        assertEquals(1501, successKit);
        StringBuilder out = new StringBuilder();
        out.append(row("skillLevel", "power", "difficulty", "samples", "successNoKit", "successWithKit10"));
        out.append(row(20, 40, 105, 2001, successNoKit, successKit));
        Files.writeString(dir.resolve("expedition.csv"), out, StandardCharsets.UTF_8);
    }

    /** 计算口径:行情拆价、议价期望、零价物品轮转修复前后对比。 */
    private void tradeReport(Path dir) throws IOException {
        ItemDef priceThree = CONTENT.items().stream()
                .filter(i -> ItemDef.CAT_MATERIAL.equals(i.category()) && i.sellPrice() == 3)
                .findFirst().orElseThrow();
        var synthetic = List.of(new HomesteadMarket.Order(priceThree.code(), 5, 3, 2));
        var sale = HomesteadMarket.plan(synthetic, 0, priceThree, 5);
        assertEquals(19L, sale.coins(), "单价3、额度剩2、卖5件:2×5+3×3=19");

        List<ItemDef> allProducts = CONTENT.items().stream()
                .filter(i -> ItemDef.CAT_PRODUCT.equals(i.category())).sorted(Comparator.comparing(ItemDef::code)).toList();
        List<ItemDef> positiveProducts = allProducts.stream().filter(i -> i.sellPrice() > 0).toList();
        LocalDate date = LocalDate.of(2026, 1, 1);
        while (date.isBefore(LocalDate.of(2030, 1, 1))) {
            String oldCode = allProducts.get((int) Math.floorMod(date.toEpochDay(), (long) allProducts.size())).code();
            if (CONTENT.sellPrice(oldCode) <= 0) break;
            date = date.plusDays(1);
        }
        String oldPick = allProducts.get((int) Math.floorMod(date.toEpochDay(), (long) allProducts.size())).code();
        String newPick = positiveProducts.get((int) Math.floorMod(date.toEpochDay(), (long) positiveProducts.size())).code();
        assertEquals(0L, CONTENT.sellPrice(oldPick), "应找到一个旧轮转会选中零价物品的日期");
        assertTrue(CONTENT.sellPrice(newPick) > 0);
        var orders = HomesteadMarket.orders(date, CONTENT);
        assertTrue(orders.stream().allMatch(o -> o.price() > 0), "当日行情单价不能为 0");
        assertFalse(orders.stream().anyMatch(o -> o.itemCode().equals("P2_DRINK_T1_BASE")));

        int rate = HomesteadTrade.bargainRate(1, 1);
        assertEquals(6000, rate);
        String expectedBargain = "3.2";
        assertEquals(32L, (4L * rate + 2L * (10000 - rate)) / 1000, "真实期望 3.2 铜");

        StringBuilder out = new StringBuilder();
        out.append(row("metric", "value", "note"));
        out.append(row("marketPrice3", HomesteadMarket.price(3), "基础价×1.5向上取整"));
        out.append(row("marketPlanExampleCoins", sale.coins(), "2件行情×5+3件原价×3"));
        out.append(row("zeroPriceDate", date, "修复前轮转池与修复后正价池对比"));
        out.append(row("oldRotationPick", oldPick, "旧:未过滤 sellPrice>0"));
        out.append(row("newRotationPick", newPick, "新:HomesteadMarket.orders 过滤后"));
        out.append(row("bargainRateLevel1Tier1", rate, "bargainRate bp"));
        out.append(row("bargainExpectedCoins", expectedBargain, "成功收4/失败收2的整数期望"));
        out.append(row("oldRotationPickPrice", CONTENT.sellPrice(oldPick), "旧轮转命中项基础价"));
        out.append(row("newRotationPickPrice", CONTENT.sellPrice(newPick), "修复后命中项基础价"));
        out.append(row("oldRotationOrderPrice", HomesteadMarket.price(CONTENT.sellPrice(oldPick)), "旧逻辑下行情价"));
        out.append(row("zeroPriceMaterialOrder", HomesteadMarket.price(CONTENT.sellPrice(newPick)),
                "修复后行情价恒 > 0"));
        Files.writeString(dir.resolve("trade.csv"), out, StandardCharsets.UTF_8);
    }

    private record Sample(HomesteadDuel.Loadout gear, int power, List<HomesteadBonus.WornGear> worn) {}

    private record RunStats(int clears, double meanWave, long p50Ms, long p90Ms, long xp, long netCoins, long durationMs) {}

    private Sample regionGear(HomesteadDungeon.Region region, AttackType weapon, int enhancement) {
        int level = CONTENT.action(region.monsters().getFirst()).level() + 24;
        var strongest = new TreeMap<String, EquipmentDef>();
        for (var item : CONTENT.equipment()) {
            if (item.requireLevel() > level || item.attackType() != null && item.attackType() != weapon) continue;
            if (!HomesteadConst.GEAR_FAMILIES.contains(item.slot())) continue;
            strongest.merge(item.slot(), item, (a, b) -> a.power() >= b.power() ? a : b);
        }
        var pieces = new ArrayList<>(strongest.values());
        var worn = pieces.stream().map(item -> HomesteadBonus.WornGear.plain(item.code(), enhancement)).toList();
        return new Sample(new HomesteadDuel.Loadout(weapon, HomesteadBonus.combatStats(CONTENT, worn),
                HomesteadProfessions.migrate(level, weapon)), HomesteadBonus.powerOf(CONTENT, worn), worn);
    }

    /** 11 种武器 × 9 外图/9 深处 × 3 难度,64 个配对种子;记录通关率、失败波次、P50/P90 与净铜毛估。 */
    private RunStats simulate(HomesteadDungeon.Region region, Sample sample, BattleDifficulty grade) {
        var equipment = sample.gear();
        long max = HomesteadDuel.maxHp(equipment);
        var skills = new HomesteadDuel.SkillBook(List.of(
                new HomesteadDuel.SkillSlot(CONTENT.battleSkill("COMMON_HEAL"), 5),
                new HomesteadDuel.SkillSlot(CONTENT.battleSkill("COMMON_STRIKE"), 5)));
        long portion = max * CONTENT.item("P2_FOOD_T3_2").buff().bp() / 10000;
        int clears = 0;
        long waves = 0, xp = 0, netCoins = 0, elapsed = 0;
        List<Long> durations = new ArrayList<>(64);
        for (int seed = 0; seed < 64; seed++) {
            long baseXp = 0;
            long hp = max;
            int wave = 0;
            var roster = HomesteadDungeon.waves(region, seed);
            var openingAction = CONTENT.action(roster.getFirst().getFirst());
            int powerBp = HomesteadBonus.resolve(CONTENT, openingAction, 0, sample.worn(), Map.of()).powerBp();
            long runDuration = 0;
            for (List<String> group : roster) {
                int scale = HomesteadDungeon.groupScaleBp(region, wave, group.size());
                int attack = HomesteadDungeon.groupAttackBp(region, wave, grade.atkBp());
                long waveSeed = HomesteadEngine.mix64(seed + wave);
                int[] formation = HomesteadFormation.place(waveSeed, group.size(),
                        wave == 9 ? group.indexOf(region.boss()) : -1);
                var foes = new ArrayList<HomesteadDuel.Foe>();
                int power = 0;
                for (int index = 0; index < group.size(); index++) {
                    var monster = CONTENT.action(group.get(index)).battle();
                    var slots = CONTENT.monsterBattleSkills(monster.kind(), monster.move().group).stream()
                            .map(def -> new HomesteadDuel.SkillSlot(def, 1)).toList();
                    foes.add(new HomesteadDuel.Foe(monster, wave == 9, slots, scale,
                            region.difficultyBp(grade.hpBp()), region.difficultyBp(attack),
                            formation[index], group.get(index)));
                    power = Math.max(power, monster.power());
                }
                var plan = new HomesteadDuel.BattlePlan(skills, List.of(),
                        HomesteadDuel.playerMpMax(equipment), HomesteadDuel.enemyMpMax(power));
                var outcome = HomesteadDuel.duel(foes, equipment, powerBp, HomesteadEngine.mix64(seed + wave),
                        max, hp, missing -> missing >= portion ? portion : 0, plan, 0).outcome();
                hp = outcome.hp();
                runDuration += outcome.durationMs();
                if (!outcome.won()) break;
                baseXp += HomesteadDungeon.waveXp(CONTENT.action(group.getFirst()), group.size());
                wave++;
            }
            if (wave == 10) {
                clears++;
                netCoins += HomesteadDungeon.clearCoins(region, grade) - region.entryFee();
            } else {
                netCoins -= region.entryFee();
            }
            xp += HomesteadDungeon.routeXp(region, grade, baseXp);
            waves += wave;
            durations.add(runDuration);
            elapsed += runDuration;
        }
        Collections.sort(durations);
        long p50 = durations.get(31);
        long p90 = durations.get((int) Math.floor(durations.size() * 0.9) - 1);
        return new RunStats(clears, waves / 64.0, p50, p90, xp, netCoins, elapsed);
    }

    /** P0 修复前后可直接复算的数值对照:服务对账、经验余数、零价轮转。 */
    private void p0Report(Path dir) throws IOException {
        var one = HomesteadEngine.xpGrant(6, 100, 0, 1332);
        var ten = HomesteadEngine.xpGrant(6, 1000, 0, 1332);
        long oldOne = 1332L * (6 + 6 * 100 / 10000);
        long oldTen = 1332L * (6 + 6 * 1000 / 10000);
        StringBuilder out = new StringBuilder();
        out.append(row("item", "before", "after", "note"));
        out.append(row("serviceRefresh5s", "2,2,4,4,6,6,8,8,10(9s才完成)", "1,2,3,4,5,6,7,8,9,10(10s完成)",
                "10次执行/1s时段/效率+100%,每秒刷新;每次执行多 1 份产出,执行次数与工期不变"));
        out.append(row("xpCarry1pct1332", oldOne, one.xp() + " / carryBp=" + one.carryBp(),
                "6经验×1%×1332次;旧版每批向下取整,新版余数带走"));
        out.append(row("xpCarry10pct1332", oldTen, ten.xp() + " / carryBp=" + ten.carryBp(),
                "6经验×10%×1332次"));
        out.append(row("zeroPriceRotation", "旧池含零价成品,可选出0铜行情", "过滤 sellPrice>0,行情价恒>0",
                "见 trade.csv 同日修复前后命中项"));
        out.append(row("maxLevelXp", "满级仍可能保留/累积经验余数", "满级清零 carry,保留 xpGained 统计,不发可用经验",
                "引擎与 HomesteadService 服务经验同口径"));
        Files.writeString(dir.resolve("p0-before-after.csv"), out, StandardCharsets.UTF_8);
    }

    private void combatReport(Path dir) throws IOException {
        StringBuilder out = new StringBuilder();
        out.append(row("map", "region", "rank", "weapon", "group", "difficulty", "seeds", "clears", "clearRate",
                "meanWave", "p50Ms", "p90Ms", "xpPerHour", "netCoinsPerHour", "gearPower"));
        List<HomesteadDungeon.Region> regions = new ArrayList<>(HomesteadDungeon.all());
        regions.addAll(HomesteadDungeon.deep());
        for (var region : regions) {
            for (var weapon : AttackType.values()) {
                var sample = regionGear(region, weapon, 3);
                for (var grade : CONTENT.difficulties()) {
                    var stats = simulate(region, sample, grade);
                    double xpPerHour = stats.xp() * HOUR / Math.max(1, stats.durationMs());
                    double coinsPerHour = stats.netCoins() * HOUR / Math.max(1, stats.durationMs());
                    out.append(row(region.deep() ? "DEEP" : "OUTER", region.code(), region.rank(), weapon,
                            weapon.group, grade.code(), 64, stats.clears(),
                            String.format(Locale.ROOT, "%.4f", stats.clears() / 64.0),
                            String.format(Locale.ROOT, "%.2f", stats.meanWave()), stats.p50Ms(), stats.p90Ms(),
                            Math.round(xpPerHour), Math.round(coinsPerHour), sample.power()));
                }
            }
        }
        Files.writeString(dir.resolve("combat-distribution.csv"), out, StandardCharsets.UTF_8);
    }

    private void summaryReport(Path dir) throws IOException {
        StringBuilder out = new StringBuilder();
        out.append("# 瓦舍炊烟数值模拟报告(自动生成)\n\n");
        out.append("- 生成提交: ").append(gitCommit()).append("\n");
        out.append("- 内容版本: production-v2 version=").append(CONTENT.production().version()).append("\n");
        out.append("- 玩家种子: ").append(SEED).append("\n");
        out.append("- 取整方式: 时长/经验/铜板均用整数基点,逐项 floor/ceil;报告中的小时值在最后一步取整\n");
        out.append("- 起始档位: 采集基线按各动作门槛等级;升级模拟从 1 级零经验;水泽护腕从垂钓 37 级经验 0\n");
        out.append("- 起始库存: 采集无库存约束;加工净值按已有库存机会成本;水泽护腕空仓\n");
        out.append("- 配装: 模拟基线无工具/无增益/无场地;水泽护腕用 T4 鱼竿+4 与水泽护腕普通 0\n");
        out.append("- 时长: 采集按每小时;升级累计工作小时;水泽护腕 8 小时;战斗 64 种子\n");
        out.append("- 行情: 采集基线按基础售价;行情拆价样本见 trade.csv\n\n");
        out.append("产物文件:\n\n");
        out.append("| 文件 | 口径 |\n|---|---|\n");
        out.append("| gather-216.csv | 216 条标准采集入口:修改前(方案 CSV)与当前真实 Java 引擎逐列对照 |\n");
        out.append("| upgrade-hours.csv | 拾柴从零到 13/25/37/50/62/75/88/100/120/140/150 级累计工作小时 |\n");
        out.append("| craft-net.csv | `P2_` 加工与食饮:已有库存增值、每小时净值与素材闭包;零售价产物标 N/A/UNSELLABLE_USE_ONLY |\n");
        out.append("| food-chains-108.csv | 108 条食饮路线的工序、食材闭包与原料机会成本 |\n");
        out.append("| gear-water-brace.csv | 水泽护腕快收/护线 × 起始磨损 0/2000 的 8 小时实测 |\n");
        out.append("| expedition.csv | 技能 20、战力 40、难度 105 的 2,001 档扰动穷举 |\n");
        out.append("| trade.csv | 行情拆价、议价期望、零价物品轮转修复前后对比 |\n");
        out.append("| p0-before-after.csv | 服务刷新节奏、经验进位、零价行情轮转、满级经验四项修复前后对比 |\n");
        out.append("| combat-distribution.csv | 11 武器 × 9 外图/9 深处 × 3 难度 × 64 种子的通关率/波次/耗时/收益(入场费计入,未扣药水/修理) |\n");
        Files.writeString(dir.resolve("README.md"), out.toString(), StandardCharsets.UTF_8);
    }

    private static String gitCommit() {
        try {
            Process process = new ProcessBuilder("git", "rev-parse", "--short", "HEAD")
                    .directory(Path.of("..").toFile()).redirectErrorStream(true).start();
            String text = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
            return process.waitFor() == 0 && !text.isEmpty() ? text : "unknown";
        } catch (Exception e) {
            return "unknown";
        }
    }
}
