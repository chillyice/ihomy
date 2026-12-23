package com.ihomy.homestead.core;

import com.ihomy.homestead.HomesteadConst;
import com.ihomy.homestead.content.ActionDef;
import com.ihomy.homestead.content.HomesteadContent;
import com.ihomy.homestead.content.HomesteadCrafting;
import com.ihomy.homestead.content.SkillDef;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 小院慢生活的结算引擎(纯函数,唯一数值口径)。
 * <p>
 * 约定:整数毫秒 / 基点倍率,不取时钟(now 由调用方给),不用浮点,不用随机数生成器。
 * <p>
 * 「概率」全部是确定性掷点:每次完成用 {@code mix64(seed ^ actionHash ^ (seq+1)*GOLDEN)}
 * 派生各条目自己的掷点,分别判省料 / 多收 / 稀有,同一玩家同一动作同一次数永远得到同一结果,
 * 因此离线补算、重连补算与单测都能精确复现(刷新页面不会重掷)。
 * <p>
 * 数量口径(计划 §5.6):产出与省料都走「整除必得 + 余数掷点」,长期均值严格等于基础量 ×(1+倍率),
 * 不落小数、不留进位状态;每条目各掷一次(条目序号参与哈希错位)。
 * <p>
 * 稀有口径(计划 §7.2):掉率用 ppm(百万分之一)表达,21 位切片掷点;带 {@code expectedHours} 的稀有
 * 另有 2 倍期望次数的硬保底(计数由调用方传入、结算后回传,引擎不读库)。
 * <p>
 * 等级效率加成:生活技能只保留熟练级差效率,超过动作门槛后每级 +1%,
 * 熟练级差封顶 +100%;战斗动作不吃效率,保留等级速度。效率合计封顶 +400%(每次执行最多额外获得 4 份)。
 * <p>
 * 一次结算只推进「当前一个动作」:挂机时长先按加成上限封顶(默认 24h,仓房/鞋可放宽),
 * 之后逐次完成——每次按当时等级与生效中的料理 buff 重算单次耗时/加成,材料耗尽停在 MATERIALS。
 */
public final class HomesteadEngine {

    private static final long GOLDEN = 0x9E3779B97F4A7C15L;
    /** 条目掷点派生盐:多收 / 节约 / 效率 / 稀有各自一套,互不相关(包内可见,单测同口径) */
    static final long SALT_YIELD = 0xD1B54A32D192ED03L;
    static final long SALT_SAVE = 0x94D049BB133111EBL;
    static final long SALT_WORK = 0x8CB92BA72F3D8DD7L;
    static final long SALT_RARE = 0xBF58476D1CE4E5B9L;
    static final long SALT_BATTLE = 0xC4CEB9FE1A85EC53L;
    static final long SALT_STONE = 0x9FB21C651E98DF25L;
    /** 采集抽取盐:地区采集取池中哪一件、场地一起采集各材料是否独立命中,与多收/省料/稀有互不相关 */
    static final long SALT_ZONE = 0x2545F4914F6CDD1DL;
    /** 区间产量的「在 qty..qty_max 里掷几件」盐:与多收/省料/稀有/取池互不相关 */
    static final long SALT_QTY = 0xDB4F0B9175AE2165L;
    /** 技能精华的掷点盐:独立于稀有(两条通道各掷各的,概率互不影响) */
    static final long SALT_ESSENCE = 0xD6E8FEB86659FD93L;
    static final long SALT_GATHER_PROCESS = 0x37A5E93D68C842BFL;

    /** 稀有掷点切片宽度(21 位,约 210 万档) */
    public static final int RARE_BITS = 21;
    public static final long RARE_SPAN = 1L << RARE_BITS;

    private HomesteadEngine() {
    }

    /** 结算输入(不可变) */
    public record SettleInput(
            ActionDef action,
            int level,
            long xp,
            long actionSeq,
            long progressMs,
            long lastSettleAt,
            long now,
            Map<String, Long> materials,
            HomesteadBonus.Bonus bonus,
            List<HomesteadBonus.BuffSpan> buffs,
            long capMs,
            long seed,
            Map<String, Long> rareSince,
            HomesteadDuel.Loadout loadout,
            long xpCarryBp,
            /** 按已完成次数切换的静态加成(工具/装备磨损掉级);afterCompletions 是已完成的件数 */
            List<BonusStep> bonusSteps, HomesteadWorkArts arts) {
        public SettleInput(ActionDef action, int level, long xp, long actionSeq, long progressMs,
                           long lastSettleAt, long now, Map<String, Long> materials,
                           HomesteadBonus.Bonus bonus, List<HomesteadBonus.BuffSpan> buffs,
                           long capMs, long seed, Map<String, Long> rareSince,
                           HomesteadDuel.Loadout loadout, long xpCarryBp, List<BonusStep> bonusSteps) {
            this(action, level, xp, actionSeq, progressMs, lastSettleAt, now, materials, bonus,
                    buffs, capMs, seed, rareSince, loadout, xpCarryBp, bonusSteps, HomesteadWorkArts.NONE);
        }

        public SettleInput {
            materials = materials == null ? Map.of() : Map.copyOf(materials);
            bonus = bonus == null ? HomesteadBonus.NONE : bonus;
            buffs = buffs == null ? List.of() : List.copyOf(buffs);
            capMs = capMs > 0 ? capMs : HomesteadConst.OFFLINE_CAP_MS;
            rareSince = rareSince == null ? Map.of() : Map.copyOf(rareSince);
            loadout = loadout == null ? HomesteadDuel.Loadout.UNARMED : loadout;
            xpCarryBp = Math.clamp(xpCarryBp, 0L, HomesteadConst.BP_BASE - 1L);
            bonusSteps = bonusSteps == null ? List.of() : List.copyOf(bonusSteps);
        }

        /** 兼容旧调用:不带磨损分段 */
        public SettleInput(ActionDef action, int level, long xp, long actionSeq, long progressMs,
                           long lastSettleAt, long now, Map<String, Long> materials,
                           HomesteadBonus.Bonus bonus, List<HomesteadBonus.BuffSpan> buffs,
                           long capMs, long seed, Map<String, Long> rareSince,
                           HomesteadDuel.Loadout loadout, long xpCarryBp) {
            this(action, level, xp, actionSeq, progressMs, lastSettleAt, now, materials,
                    bonus, buffs, capMs, seed, rareSince, loadout, xpCarryBp, List.of());
        }

        /** 兼容旧调用:经验余数从零开始 */
        public SettleInput(ActionDef action, int level, long xp, long actionSeq, long progressMs,
                           long lastSettleAt, long now, Map<String, Long> materials,
                           HomesteadBonus.Bonus bonus, List<HomesteadBonus.BuffSpan> buffs,
                           long capMs, long seed, Map<String, Long> rareSince,
                           HomesteadDuel.Loadout loadout) {
            this(action, level, xp, actionSeq, progressMs, lastSettleAt, now, materials,
                    bonus, buffs, capMs, seed, rareSince, loadout, 0L);
        }

        /** 不带稀有保底计数的写法 */
        public SettleInput(ActionDef action, int level, long xp, long actionSeq, long progressMs,
                           long lastSettleAt, long now, Map<String, Long> materials,
                           HomesteadBonus.Bonus bonus, List<HomesteadBonus.BuffSpan> buffs,
                           long capMs, long seed) {
            this(action, level, xp, actionSeq, progressMs, lastSettleAt, now, materials,
                    bonus, buffs, capMs, seed, Map.of(), null);
        }

        /** 不带掷点种子的写法(旧调用方/单测) */
        public SettleInput(ActionDef action, int level, long xp, long actionSeq, long progressMs,
                           long lastSettleAt, long now, Map<String, Long> materials,
                           HomesteadBonus.Bonus bonus, List<HomesteadBonus.BuffSpan> buffs,
                           long capMs) {
            this(action, level, xp, actionSeq, progressMs, lastSettleAt, now, materials,
                    bonus, buffs, capMs, 0L, Map.of(), null);
        }

        /** 口袋写法:上限取静态加成的 capMs,不做掷点扰动(seed=0) */
        public SettleInput(ActionDef action, int level, long xp, long actionSeq, long progressMs,
                           long lastSettleAt, long now, Map<String, Long> materials,
                           HomesteadBonus.Bonus bonus) {
            this(action, level, xp, actionSeq, progressMs, lastSettleAt, now, materials,
                    bonus, List.of(), bonus == null ? HomesteadConst.OFFLINE_CAP_MS : bonus.capMs(), 0L);
        }

        /** 无任何加成的写法(单测与徒手采集) */
        public SettleInput(ActionDef action, int level, long xp, long actionSeq, long progressMs,
                           long lastSettleAt, long now, Map<String, Long> materials) {
            this(action, level, xp, actionSeq, progressMs, lastSettleAt, now, materials,
                    HomesteadBonus.NONE);
        }
    }

    /** 完成次数达到 afterCompletions 后切换的静态加成(当前物品仍用旧值,下一件起用新值) */
    public record BonusStep(long afterCompletions, HomesteadBonus.Bonus bonus) {
        public BonusStep {
            bonus = bonus == null ? HomesteadBonus.NONE : bonus;
        }
    }

    /** 结算结果 */
    public record SettleResult(
            long completions,
            long xpGained,
            int levelUps,
            int levelAfter,
            long xpAfter,
            long actionSeqAfter,
            Map<String, Long> consumed,
            Map<String, Long> gained,
            long elapsedMs,
            boolean capped,
            long progressMs,
            String stopReason,
            Map<String, Long> rareSinceAfter,
            long battles,
            long wins, long wonDamage,
            /** 本件停在中途时窗口里没用完的毫秒(做满次数/材料断掉),交给队列下一件接着算 */
            long leftoverMs,
            /** 采集命中计数:地区采集每次只取池中一件,场地一起采集按各材料独立命中累计(任务进度按实际抽到的产物匹配) */
            Map<String, Long> zonePicks,
            /** 多收实际入账的部分，已计入 gained，不再另发。 */
            Map<String, Long> extraYield,
            /** 结算后应保存的经验加成余数(0..9999) */
            long xpCarryBpAfter,
            /** 本次真正进入可用于升级经验池的经验(满级为 0) */
            long xpCredited,
            /** 触及单次保护上限后尚未处理的完整时段毫秒；后续结算从真实游标继续 */
            long pendingMs,
            /** 队列实际执行次数(自然轮次)。效率额外份额不折算执行次数，磨损、委托与掷点用 completions。 */
            long orderUnits) {

        /** 是否停下来了(材料耗尽/做满次数) */
        public boolean stopped() {
            return stopReason != null;
        }

        public SettleResult after(SettleResult earlier) {
            if (earlier == null) return this;
            return new SettleResult(earlier.completions + completions, earlier.xpGained + xpGained,
                    earlier.levelUps + levelUps, levelAfter, xpAfter, actionSeqAfter,
                    sum(earlier.consumed, consumed), sum(earlier.gained, gained),
                    earlier.elapsedMs + elapsedMs, earlier.capped || capped, progressMs, stopReason,
                    rareSinceAfter, earlier.battles + battles, earlier.wins + wins, earlier.wonDamage + wonDamage,
                    leftoverMs, sum(earlier.zonePicks, zonePicks), sum(earlier.extraYield, extraYield),
                    xpCarryBpAfter, earlier.xpCredited + xpCredited, pendingMs, earlier.orderUnits + orderUnits);
        }

        private static Map<String, Long> sum(Map<String, Long> first, Map<String, Long> second) {
            Map<String, Long> totals = new LinkedHashMap<>(first);
            second.forEach((item, qty) -> totals.merge(item, qty, Long::sum));
            return totals;
        }
    }

    /** 基础速度倍率(基点):10000 + 各项加成(生活技能等级不再加速度,战斗保留等级速度) */
    public static long speedBp(int level, int bonusBp) {
        return speedBp(level, bonusBp, level, false);
    }

    /**
     * 当前速度倍率(基点)。生活技能只吃工具/装备/场地/buff 的速度加成;
     * 战斗动作保留 (等级-1)×100 的等级速度,不吃熟练加成。
     */
    public static long speedBp(int level, int bonusBp, int actionLevel, boolean combat) {
        long levelSpeed = combat ? (long) Math.max(0, level - 1) * HomesteadConst.LEVEL_STEP_BP : 0L;
        return HomesteadConst.SPEED_BASE_BP + levelSpeed + Math.max(0, bonusBp);
    }

    /**
     * 等级带来的效率加成(基点):生活技能只按熟练级差 100×级差(封顶 +100%),不再有等级基础效率;
     * 战斗动作不吃效率。该值与装备/工具/场地/buff 的效率合并后仍受 +400% 总封顶约束。
     */
    public static long levelEfficiencyBp(int level, int actionLevel, boolean combat) {
        if (combat) {
            return 0L;
        }
        return 100L * Math.min(Math.max(0, level - actionLevel), 100);
    }

    /** 合并装备/工具/场地/buff 效率与等级效率,并按效率总封顶截断(10000 = 每次执行必得额外 1 份) */
    public static int totalEfficiencyBp(int bonusBp, int level, int actionLevel, boolean combat) {
        long total = Math.max(0, bonusBp) + levelEfficiencyBp(level, actionLevel, combat);
        return (int) Math.min(HomesteadConst.MAX_EFFICIENCY_BP, total);
    }

    /** 单次动作耗时:ceil(baseMs × 10000 / speedBp),至少 1ms */
    public static long msPerItem(long baseMs, int level, int bonusBp) {
        return msPerItem(baseMs, level, bonusBp, level, false);
    }

    /** 单次动作耗时(生活技能不再吃等级速度,等级改走效率;战斗保留等级速度) */
    public static long msPerItem(long baseMs, int level, int bonusBp, int actionLevel, boolean combat) {
        long speedBp = speedBp(level, bonusBp, actionLevel, combat);
        long ms = (baseMs * HomesteadConst.SPEED_BASE_BP + speedBp - 1) / speedBp;
        return Math.max(1L, ms);
    }

    /**
     * 结算。
     *
     * @param in      输入(当前动作/等级/经验/动作次数/余量/上次结算时刻/现在/库存/加成/buff/上限/掷点种子/保底计数)
     * @param content 内容表(取经验曲线与满级)
     */
    @FunctionalInterface
    public interface Encounter {
        HomesteadDuel.Outcome fight(int level, int powerBp, long seed, long at);
    }

    public static SettleResult settle(SettleInput in, HomesteadContent content) {
        return settle(in, content, null, null);
    }

    public record WorkBattle(long at, HomesteadDuel.Outcome outcome, Map<String,Long> loot, long xp) {}
    public static SettleResult settle(SettleInput in, HomesteadContent content, Encounter encounter,
                                      java.util.function.Consumer<WorkBattle> report) {
        return settle(in, content, encounter, report, 0L);
    }

    /**
     * 带「本次最多执行几次」的结算(队列任务用):做满 limit 次执行即停,stopReason=TIMES,
     * 效率额外份额不增加执行次数;窗口里剩下的时间放进 leftoverMs,由调用方交给下一件任务;limit<=0 表示不限。
     */
    public static SettleResult settle(SettleInput in, HomesteadContent content, Encounter encounter,
                                      java.util.function.Consumer<WorkBattle> report, long limit) {
        ActionDef action = in.action();
        int maxLevel = content.maxLevel();
        int level = Math.min(Math.max(in.level(), 1), maxLevel);
        long xp = Math.max(0, in.xp());
        // 经验已够但存档没升级:先补齐
        while (level < maxLevel) {
            int need = content.xpForNextLevel(level);
            if (need <= 0 || xp < need) {
                break;
            }
            xp -= need;
            level++;
        }
        if (level >= maxLevel) {
            xp = 0L;
        }

        long elapsed = in.now() - in.lastSettleAt();
        boolean capped = false;
        if (elapsed < 0) {
            elapsed = 0; // 时钟回拨:不补算,也不回退进度
        } else if (elapsed > in.capMs()) {
            elapsed = in.capMs();
            capped = true;
        }
        long totalMs = Math.max(0, in.progressMs()) + elapsed;

        Map<String, Long> stock = new HashMap<>();
        in.materials().forEach((k, v) -> {
            if (v != null && v > 0) {
                stock.put(k, v);
            }
        });
        Map<String, Long> consumed = new LinkedHashMap<>();
        HomesteadCrafting crafting = content.crafting();
        boolean usesLegacyInput = crafting != null && action.inputs().stream()
                .anyMatch(input -> !crafting.replacementIngredient(input).item().equals(input.item()));
        Map<String, Long> gained = new LinkedHashMap<>();
        Map<String, Long> zonePicks = new LinkedHashMap<>();
        Map<String, Long> extraYield = new LinkedHashMap<>();
        Map<String, Long> rareSince = new HashMap<>(in.rareSince());
        var production = content.production();
        boolean gatheringDiscovery = production != null && production.gatheringAction(action.code());
        boolean gatherAll = gatheringDiscovery && production.gatherAll(action.code());
        String gatherBonus = HomesteadGatheringBonus.item(production, action);
        boolean pool = isZone(action);

        // 怪物/战斗动作不绑生活技能,按 COMBAT 归类,否则 target=COMBAT 的 buff 与装备匹配不上
        String skillKind = action.battle() != null ? SkillDef.KIND_COMBAT : skillKindOf(content, action.skill());
        boolean combat = SkillDef.KIND_COMBAT.equals(skillKind);
        int actionHash = actionHash(action.code());
        long completions = 0;
        long orderUnits = 0;
        long battles = 0;
        long wins = 0;
        long wonDamage = 0;
        long xpGained = 0;
        int levelUps = 0;
        long seq = Math.max(0, in.actionSeq());
        long remaining = totalMs;
        // 当前这段剩余时间对应的墙上时刻:用于判断 buff 是否已到期(每完成一次次向前推进)
        long cursor = in.now() - totalMs;
        String stopReason = null;
        long carryBp = level < maxLevel ? in.xpCarryBp() : 0L;
        long xpCredited = 0;
        long pendingMs = 0;
        int bonusStepIndex = 0;
        HomesteadBonus.Bonus stageBonus = in.bonus();

        while (remaining > 0) {
            while (bonusStepIndex < in.bonusSteps().size()
                    && in.bonusSteps().get(bonusStepIndex).afterCompletions() <= completions) {
                stageBonus = in.bonusSteps().get(bonusStepIndex).bonus();
                bonusStepIndex++;
            }
            HomesteadBonus.Bonus eff = HomesteadBonus.withBuffs(stageBonus, action.skill(), skillKind, in.buffs(), cursor);
            long baseRoll = roll(in.seed(), actionHash, seq);
            if (!combat && in.arts() != null) eff = in.arts().apply(eff, baseRoll);
            // 数量只属于采集:加工/精炼即使吃到 ALL 目标的数量加成也按 0 算
            int yieldBp = SkillDef.KIND_GATHER.equals(skillKind) ? eff.yieldBp() : 0;
            long perItem = msPerItem(action.baseMs(), level, eff.speedBp(), action.level(), combat);
            if (remaining < perItem) {
                break;
            }
            if (completions >= HomesteadConst.MAX_COMPLETIONS_PER_SETTLE) {
                // 保护上限按批分段:剩余完整时长单独回传,不能塞进半件进度
                pendingMs = remaining;
                break;
            }

            // 节约:每条输入各掷一次,整除必省 + 余数掷点(计划 §5.6)
            List<ActionDef.ItemAmount> inputs = action.inputs();
            if (!inputs.isEmpty()
                    && !consumeRep(action, stock, consumed, eff.saveBp(), baseRoll, usesLegacyInput ? crafting : null)) {
                stopReason = HomesteadConst.STOP_MATERIALS;
                break;
            }

            // 战斗:补给已按省料扣好,再按当前武器与对手逐次出手;败则跳过战利品与稀有(计划 §6.3)
            boolean won = true;
            HomesteadDuel.Outcome outcome = null;
            var earned = report == null ? gained : new LinkedHashMap<String,Long>();
            if (combat && action.battle() != null) {
                long fightSeed = derived(baseRoll, SALT_BATTLE, 0);
                long maxHp = HomesteadDuel.maxHp(level, in.loadout());
                outcome = encounter == null ? HomesteadDuel.fight(action.battle(), level, in.loadout(),
                        eff.powerBp(), fightSeed, maxHp, maxHp, false, missing -> 0)
                        : encounter.fight(level, eff.powerBp(), fightSeed, cursor + perItem);
                won = outcome.won();
                if (won) wonDamage += outcome.damage();
                battles++;
                if (won) {
                    wins++;
                }
            }

            // 效率:这一次执行额外获得 floor(bp/10000) 份,余数按概率再多一份;战斗不重复。
            // 等级带来的效率与装备/工具/场地/buff 效率合并后同样受 +400% 封顶。
            // 额外份数同样按份扣材料(节约照常生效),材料不够就少得几份;执行次数始终只算 1 次。
            int workEffBp = totalEfficiencyBp(eff.efficiencyBp(), level, action.level(), combat);
            int extraWork = won && !combat
                    ? (int) Math.min(4L, extraUnits(1L, workEffBp, baseRoll, SALT_WORK, 0))
                    : 0;
            for (int rep = 1; rep <= extraWork; rep++) {
                if (!inputs.isEmpty()
                        && !consumeRep(action, stock, consumed, eff.saveBp(), derived(baseRoll, SALT_WORK, rep),
                                usesLegacyInput ? crafting : null)) {
                    extraWork = rep - 1;
                    break;
                }
            }
            if (won) {
                List<ActionDef.ItemAmount> yields = action.yields();
                int rareIndex = 0;
                for (int rep = 0; rep <= extraWork; rep++) {
                    long repRoll = rep == 0 ? baseRoll : derived(baseRoll, SALT_WORK, rep);
                    if (pool && !yields.isEmpty()) {
                        // 地区采集每次等权抽取一种，沿用该素材的定向区间。效率额外份数不重复推进新场景委托。
                        ActionDef.ItemAmount output = poolOutput(yields, repRoll, rep);
                        zonePicks.merge(output.item(), 1L, Long::sum);
                        long base = rollQty(output, repRoll, rep);
                        addHarvest(earned, extraYield, output.item(), base, yieldBp, repRoll, rep);
                    } else if (gatherAll && !yields.isEmpty()) {
                        // 场地一起采集：每种材料各自独立按 1/n 概率判定，可同时获得多种；全未命中时等权保底一种。
                        for (int i : gatherSceneHits(yields, repRoll, rep)) {
                            ActionDef.ItemAmount output = yields.get(i);
                            if (rep == 0) zonePicks.merge(output.item(), 1L, Long::sum);
                            long base = rollQty(output, repRoll, (i << 3) + rep);
                            addHarvest(earned, extraYield, output.item(), base, yieldBp, repRoll, (i << 3) + rep);
                        }
                    } else {
                        // 多收:每条主产物各掷一次,同样整除必得 + 余数掷点
                        for (int i = 0; i < yields.size(); i++) {
                            ActionDef.ItemAmount output = yields.get(i);
                            long base = rollQty(output, repRoll, (i << 3) + rep);
                            addHarvest(earned, extraYield, output.item(), base, yieldBp, repRoll, (i << 3) + rep);
                        }
                    }

                    // 稀有:ppm + 21 位切片;带 expectedHours 的另有 2 倍期望硬保底。
                    // 八维 RARE 是概率乘数(+50% 封顶);稀有引子(RARE_GUARANTEE)生效时仍按 100% 掷。
                    boolean rareGuaranteed = HomesteadBonus.guaranteesRare(in.buffs(), action.skill(), skillKind, cursor);
                    for (ActionDef.RareDrop rare : action.rares()) {
                        if (rare == null || rare.item() == null || rare.item().isBlank()) {
                            continue;
                        }
                        int ppm = rare.chancePpm() > 0 ? rare.chancePpm() : Math.min(1_000_000, rare.chanceBp() * 100);
                        if (ppm <= 0) {
                            continue;
                        }
                        if (rareGuaranteed && action.battle() == null) {
                            ppm = 1_000_000;
                        } else if (eff.rareBp() > 0) {
                            ppm = (int) Math.min(1_000_000L,
                                    (long) ppm * (HomesteadConst.BP_BASE + eff.rareBp()) / HomesteadConst.BP_BASE);
                        }
                        String code = rare.item();
                        long draw = derived(repRoll, SALT_RARE, rareIndex);
                        if (action.battle() != null) {
                            if (rareHit(draw, ppm)) earned.merge(code, Math.max(1L, rare.qty()), Long::sum);
                        } else {
                            long since = nextRareCount(rare, action.baseMs(), rareSince.getOrDefault(code, 0L), draw, ppm);
                            if (since == 0) earned.merge(code, Math.max(1L, rare.qty()), Long::sum);
                            rareSince.put(code, since);
                        }
                        rareIndex++;
                    }

                    // 技能精华:每次完成独立掷一次(与稀有不共用通道),每次固定 1 件;
                    // ESSENCE 只放大概率(与 RARE 同公式,封顶 +50%),不改变件数。
                    String essenceCode = content.essenceItem(action.skill());
                    if (essenceCode != null) {
                        int ppm = scaledPpm(content.essencePpm(action.skill(),
                                HomesteadTier.of(action.level()), action.baseMs()), eff.essenceBp());
                        boolean hit = essenceHit(repRoll, 0, ppm);
                        if (gatheringDiscovery) {
                            hit = production.advanceDiscoveries(rareSince, action.code(), eff.rareBp(), eff.essenceBp(), rareGuaranteed, hit);
                        }
                        if (hit) {
                            earned.merge(essenceCode, 1L, Long::sum);
                        }
                    }
                }

                // 顺手加工只在自然读条完成时独立掷一次，不跟随效率、多收、稀有或同采材料数放大。
                if (gatherBonus != null && eff.gatherProcessBp() > 0
                        && Long.remainderUnsigned(derived(baseRoll, SALT_GATHER_PROCESS, 0), HomesteadConst.BP_BASE)
                        < eff.gatherProcessBp()) {
                    earned.merge(gatherBonus, 1L, Long::sum);
                }

                // 修具石:战斗专属掉落,不能出现在内容表的 inputs/yields 里(装载校验强制)
                if (combat && action.battle() != null) {
                    long stones = repairStones(action.battle().kind(), derived(baseRoll, SALT_STONE, 0));
                    if (stones > 0) {
                        earned.merge(HomesteadConst.ITEM_REPAIR_STONE, stones, Long::sum);
                    }
                }
            }

            seq++;
            completions++;
            // 执行次数只按自然轮次推进;效率带来的额外份数只放大产出、经验、稀有与精华,不折算额外执行。
            long reps = extraWork + 1L;
            orderUnits++;
            XpGrant grant = xpGrant(action.xp(), eff.xpBp(), level < maxLevel ? carryBp : 0L, reps);
            long xpGain = grant.xp();
            if (!won) {
                xpGain = Math.max(1L, xpGain * HomesteadConst.BATTLE_LOSS_XP_BP / HomesteadConst.BP_BASE);
            }
            if (report != null && outcome != null) {
                earned.forEach((code,qty) -> gained.merge(code,qty,Long::sum));
                report.accept(new WorkBattle(cursor + perItem, outcome, Map.copyOf(earned), xpGain));
            }
            xpGained += xpGain;
            if (level < maxLevel) {
                xp += xpGain;
                xpCredited += xpGain;
                carryBp = grant.carryBp();
            }
            int before = level;
            while (level < maxLevel) {
                int need = content.xpForNextLevel(level);
                if (need <= 0 || xp < need) {
                    break;
                }
                xp -= need;
                level++;
            }
            if (level >= maxLevel) {
                xp = 0L;
                carryBp = 0L;
            }
            levelUps += level - before;

            remaining -= perItem;
            cursor += perItem;
            if (limit > 0 && orderUnits >= limit) {
                stopReason = HomesteadConst.STOP_TIMES;
                break;
            }
            if (!won && encounter != null) {
                stopReason = "DEFEATED";
                break;
            }
        }

        long progressMs = stopReason != null || pendingMs > 0 ? 0L : remaining;
        long leftoverMs = stopReason != null ? remaining : 0L;
        return new SettleResult(
                completions,
                xpGained,
                levelUps,
                level,
                xp,
                seq,
                Map.copyOf(consumed),
                Map.copyOf(gained),
                elapsed,
                capped,
                progressMs,
                stopReason,
                Map.copyOf(rareSince),
                battles,
                wins, wonDamage,
                leftoverMs,
                Map.copyOf(zonePicks), Map.copyOf(extraYield),
                carryBp, xpCredited, pendingMs, orderUnits);
    }

    private static void addHarvest(Map<String, Long> earned, Map<String, Long> extraYield, String item,
                                   long base, int yieldBp, long roll, int index) {
        long extra = extraUnits(base, yieldBp, roll, SALT_YIELD, index);
        if (extra > 0) extraYield.merge(item, extra, Long::sum);
        earned.merge(item, base + extra, Long::sum);
    }

    /** 地区动作(编码带 ZONE_ 前缀):yields 是候选池,一次只取一件 */
    public static boolean isZone(ActionDef action) {
        return action != null && action.code() != null && action.code().startsWith(HomesteadConst.ZONE_PREFIX);
    }

    public static ActionDef.ItemAmount poolOutput(List<ActionDef.ItemAmount> pool, long roll, int rep) {
        return pool.get((int) Long.remainderUnsigned(derived(roll, SALT_ZONE, rep), pool.size()));
    }

    /**
     * 场地一起采集的命中下标：每种材料各自独立以 1/n 判定，可同时命中多种；
     * 全部未命中时再等权补中一种，保证每次至少获得一种材料。
     */
    public static List<Integer> gatherSceneHits(List<ActionDef.ItemAmount> yields, long roll, int rep) {
        List<Integer> hits = new ArrayList<>();
        if (yields == null || yields.isEmpty()) return hits;
        int size = yields.size();
        for (int i = 0; i < size; i++) {
            long draw = derived(roll, SALT_ZONE, (i << 3) + rep);
            if (Long.remainderUnsigned(draw, size) == 0) hits.add(i);
        }
        if (hits.isEmpty()) {
            long fallback = derived(roll, SALT_ZONE, (size << 3) + rep);
            hits.add((int) Long.remainderUnsigned(fallback, size));
        }
        return hits;
    }

    /** 修具石掉落:普通 35% ×1、精英 50% ×2、首领必掉 3(档位未知按普通算) */
    public static long repairStones(String kind, long draw) {
        long roll = Long.remainderUnsigned(draw, HomesteadConst.BP_BASE);
        if (ActionDef.BATTLE_BOSS.equals(kind)) {
            return HomesteadConst.STONE_QTY_BOSS;
        }
        if (ActionDef.BATTLE_ELITE.equals(kind)) {
            return roll < HomesteadConst.STONE_CHANCE_ELITE_BP ? 2 : 0;
        }
        return roll < HomesteadConst.STONE_CHANCE_NORMAL_BP ? 1 : 0;
    }

    /**
     * 区间产量:在 [qty, qty_max] 内均匀掷一件(固定产量时原样返回)。
     * 长期均值等于两端平均,YIELD 增幅按掷出的件数等比放大。
     */
    public static long rollQty(ActionDef.ItemAmount output, long baseRoll, int index) {
        long min = output.qty();
        long span = output.maxQty() - min;
        if (span <= 0) {
            return min;
        }
        return min + Long.remainderUnsigned(derived(baseRoll, SALT_QTY, index), span + 1);
    }

    /**
     * 整除必得 + 余数掷点:返回 qty 上多出(或多省)的整数件数。
     * 长期均值严格等于 qty × bp / 10000,不落小数、不残留进位。
     */
    public static long extraUnits(long qty, int bp, long baseRoll, long salt, int index) {
        if (qty <= 0 || bp <= 0) {
            return 0L;
        }
        long raw = qty * bp;
        long extra = raw / HomesteadConst.BP_BASE;
        long frac = raw % HomesteadConst.BP_BASE;
        if (frac > 0) {
            long draw = Long.remainderUnsigned(derived(baseRoll, salt, index), HomesteadConst.BP_BASE);
            if (draw < frac) {
                extra++;
            }
        }
        return extra;
    }

    /** 生活工作专用，战斗不读写此计数。 */
    public static long nextRareCount(ActionDef.RareDrop rare, long baseMs, long previous, long draw, int ppm) {
        long since = previous + 1;
        long limit = hardPity(rare, baseMs);
        return (limit > 0 && since >= limit) || rareHit(draw, ppm) ? 0L : since;
    }

    /** 稀有掷点:21 位切片与 ppm 比较(整数,不放大到浮点) */
    public static boolean rareHit(long draw, int ppm) {
        long slice = Long.remainderUnsigned(draw, RARE_SPAN);
        return slice * 1_000_000L < (long) ppm * RARE_SPAN;
    }

    /** 硬保底次数 = 2 × 期望完成次数(仅带 expectedHours 的稀有启用;未知返回 0 = 不保底) */
    public static long hardPity(ActionDef.RareDrop rare, long baseMs) {
        if (rare == null || rare.expectedHours() <= 0 || baseMs <= 0) {
            return 0L;
        }
        double expected = 3_600_000.0 * rare.expectedHours() / baseMs;
        return 2L * Math.max(1L, Math.round(expected));
    }

    /** 每次完成的经验(含经验加成,至少 1;静态展示用,精确累计见 {@link #xpGrant}) */
    public static long xpFor(long baseXp, int xpBp) {
        if (baseXp <= 0) {
            return 0;
        }
        long gain = baseXp * (HomesteadConst.BP_BASE + (long) Math.max(0, xpBp)) / HomesteadConst.BP_BASE;
        return Math.max(1L, gain);
    }

    /** 经验整份与万分比余数 */
    public record XpGrant(long xp, long carryBp) {}

    /**
     * 经验按万分比余数累计:scaled = base × reps × xpBp + carry;
     * 整份入账,余数留给下次。基础经验为 0 时不发经验、不动余数。
     */
    public static XpGrant xpGrant(long baseXp, int xpBp, long carryBp, long reps) {
        long carry = Math.clamp(carryBp, 0L, HomesteadConst.BP_BASE - 1L);
        if (baseXp <= 0 || reps <= 0) {
            return new XpGrant(0, carry);
        }
        long units = Math.multiplyExact(baseXp, reps);
        long scaled = Math.addExact(Math.multiplyExact(units, (long) Math.max(0, xpBp)), carry);
        return new XpGrant(units + scaled / HomesteadConst.BP_BASE, scaled % HomesteadConst.BP_BASE);
    }

    /**
     * 按份扣材料(节约按该份的掷点算)。库存不够时这一份都不扣并返回 false;
     * 基础一份与效率额外获得的每一份都各调一次,序号不同、节约掷点也不同。
     */
    private static boolean consumeRep(ActionDef action, Map<String, Long> stock, Map<String, Long> consumed,
                                      int saveBp, long repRoll, HomesteadCrafting ingredientCatalog) {
        List<ActionDef.ItemAmount> inputs = action.inputs();
        if (ingredientCatalog != null) {
            List<ActionDef.ItemAmount> needed = new ArrayList<>();
            for (int i = 0; i < inputs.size(); i++) {
                var input = inputs.get(i);
                long use = input.qty() - extraUnits(input.qty(), saveBp, repRoll, SALT_SAVE, i);
                if (use > 0) needed.add(ActionDef.ItemAmount.of(input.item(), use));
            }
            var cost = ingredientCatalog.ingredientCosts(stock, needed, 1);
            if (cost.entrySet().stream().anyMatch(e -> stock.getOrDefault(e.getKey(), 0L) < e.getValue())) return false;
            cost.forEach((code, amount) -> {
                stock.merge(code, -amount, Long::sum);
                consumed.merge(code, amount, Long::sum);
            });
            return true;
        }
        for (int i = 0; i < inputs.size(); i++) {
            ActionDef.ItemAmount input = inputs.get(i);
            long saved = extraUnits(input.qty(), saveBp, repRoll, SALT_SAVE, i);
            long use = Math.max(0L, input.qty() - saved);
            if (use > 0 && stock.getOrDefault(input.item(), 0L) < use) {
                return false;
            }
        }
        for (int i = 0; i < inputs.size(); i++) {
            ActionDef.ItemAmount input = inputs.get(i);
            long saved = extraUnits(input.qty(), saveBp, repRoll, SALT_SAVE, i);
            long use = Math.max(0L, input.qty() - saved);
            if (use > 0) {
                stock.merge(input.item(), -use, Long::sum);
                consumed.merge(input.item(), use, Long::sum);
            }
        }
        return true;
    }

    /** 一次完成的确定性掷点(引擎与单测共用同一口径) */
    static long roll(long seed, int actionHash, long seq) {
        return mix64(seed ^ actionHash ^ (seq + 1) * GOLDEN);
    }

    /** 条目掷点:同一 baseRoll 按 (盐, 序号) 错位派生,互不相关 */
    static long derived(long baseRoll, long salt, int index) {
        return mix64(baseRoll ^ salt * (index + 1L));
    }

    /** 技能精华掷点:ppm 百万分之,每次完成(或服务每件)各掷一次,与稀有通道互不相关 */
    public static boolean essenceHit(long roll, int index, int ppm) {
        return ppm > 0 && Long.remainderUnsigned(derived(roll, SALT_ESSENCE, index), 1_000_000L)
                < Math.min(1_000_000, ppm);
    }

    /** 概率加成后的 ppm:稀有/精华共用同一个乘法口径(基点,封顶 100%) */
    public static int scaledPpm(int ppm, int bp) {
        if (ppm <= 0) {
            return 0;
        }
        if (bp <= 0) {
            return Math.min(1_000_000, ppm);
        }
        return (int) Math.min(1_000_000L, (long) ppm * (HomesteadConst.BP_BASE + bp) / HomesteadConst.BP_BASE);
    }

    /** 服务类工作(换物/议价/强化没有动作可掷)的精华种子:job id + 已做件数,重连补算稳定 */
    public static long serviceSeed(String jobId, long done) {
        long hash = 0xCBF29CE484222325L;
        if (jobId != null) {
            for (byte b : jobId.getBytes(StandardCharsets.UTF_8)) {
                hash ^= (b & 0xFF);
                hash *= 0x100000001B3L;
            }
        }
        return mix64(hash ^ (done + 1) * GOLDEN);
    }

    /** splitmix64 收尾:雪崩好、无状态、跨 JVM 一致(全游戏确定性掷点的唯一混洗函数) */
    public static long mix64(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    /** 动作编码的 FNV-1a 32 位哈希(跨进程稳定,不用 String.hashCode) */
    static int actionHash(String code) {
        int hash = 0x811C9DC5;
        if (code != null) {
            for (byte b : code.getBytes(StandardCharsets.UTF_8)) {
                hash ^= (b & 0xFF);
                hash *= 0x01000193;
            }
        }
        return hash == 0 ? 1 : hash;
    }

    /** 动作所属技能的类别(有加成按 GATHER/PROCESS/COMBAT/REFINE 分类,查不到按 ALL) */
    private static String skillKindOf(HomesteadContent content, String skillCode) {
        var skill = content == null ? null : content.skill(skillCode);
        return skill == null || skill.kind() == null ? "ALL" : skill.kind();
    }
}
