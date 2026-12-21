package com.ihomy.homestead.core;

import com.ihomy.homestead.HomesteadConst;
import com.ihomy.homestead.content.ActionDef;
import com.ihomy.homestead.content.BuildingDef;
import com.ihomy.homestead.content.CombatStat;
import com.ihomy.homestead.content.EffectKind;
import com.ihomy.homestead.content.EquipmentDef;
import com.ihomy.homestead.content.GemDef;
import com.ihomy.homestead.content.GearSetDef;
import com.ihomy.homestead.content.HomesteadContent;
import com.ihomy.homestead.content.HomesteadCrafting;
import com.ihomy.homestead.content.RarityDef;
import com.ihomy.homestead.content.SkillDef;
import com.ihomy.homestead.content.ToolDef;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 小院加成聚合(纯函数,唯一口径):工具 + 已穿装备(品质·强化·词缀) + 套装 + 场地 + 生效中的料理 buff
 * 全部折成同一组整数加成,引擎按这组值结算,前端只展示服务端给的结果。
 * <p>
 * 工具只作用于自己的动作;装备/场地/词缀的 target 可以是 GATHER / PROCESS / ALL,也可以直接是技能码
 * (如 FARM、FISHING),按当前动作的技能码命中;buff 由引擎按剩余时间逐次叠加(这里不含 buff)。
 * <p>
 * 数值口径:装备蓝本值 × 品质倍率(基点) × 每强化一级 +50%(整数向下取整);
 * 词缀是掷出来的绝对值(不再乘品质与强化);套装按穿齐件数折进加成,同样不吃强化。
 */
public final class HomesteadBonus {

    private static final long HOUR_MS = 3600_000L;

    /** 场地整体升级的全局增益:每级 +1bp 经验与稀有(数值刻意压低) */
    private static final int BUILDING_LEVEL_GLOBAL_BP = 1;

    private HomesteadBonus() {
    }

    /** coins 为整笔保底，carryBp 为额外一铜板的概率，旧存档余数并入首笔。 */
    public record SaleQuote(long coins, long carryBp) {}

    /** 由调用方提供实际成交的独立掷点，预览不消耗随机数。 */
    public static long directCoins(SaleQuote quote, int drawBp) {
        return quote.coins() + (drawBp < quote.carryBp() ? 1 : 0);
    }

    public static SaleQuote saleQuote(long base, long bonusBp, long carryBp) {
        long amount = Math.max(0, base);
        long scaled = amount * Math.max(0, bonusBp) + Math.clamp(carryBp, 0, HomesteadConst.BP_BASE - 1);
        return new SaleQuote(amount + scaled / HomesteadConst.BP_BASE, scaled % HomesteadConst.BP_BASE);
    }

    /**
     * 一组加成(全部整数)。生活技能口径:
     * speed 速度,xp 经验,efficiency 效率(额外完成次数,10000=必定多做一次),
     * yield 数量(仅采集),rare 稀有,essence 精华获取概率,save 节约(材料少耗),
     * sellBonusBp 卖价,extraCapHours 离线补时,gatherProcessBp 顺手加工概率。
     */
    public record Bonus(int speedBp,
                        int xpBp,
                        int yieldBp,
                        int rareBp,
                        int efficiencyBp,
                        int saveBp,
                        long sellBonusBp,
                        int extraCapHours,
                        int powerBp,
                        int taskSpeedBp,
                        int taskDamageBp,
                        /** 精华获取概率(与 rareBp 同公式同封顶,只放大掉落概率,不改单次数量) */
                        int essenceBp,
                        int gatherProcessBp) {

        /** 旧口径(无节约与战斗/任务/精华维度),保留给单测与探险等调用方 */
        public Bonus(int speedBp, int xpBp, int yieldBp, int rareBp, int efficiencyBp,
                     long sellBonusBp, int extraCapHours) {
            this(speedBp, xpBp, yieldBp, rareBp, efficiencyBp, 0, sellBonusBp, extraCapHours, 0, 0, 0, 0);
        }

        /** 生活技能口径(无战斗/任务/精华维度) */
        public Bonus(int speedBp, int xpBp, int yieldBp, int rareBp, int efficiencyBp, int saveBp,
                     long sellBonusBp, int extraCapHours) {
            this(speedBp, xpBp, yieldBp, rareBp, efficiencyBp, saveBp, sellBonusBp, extraCapHours, 0, 0, 0, 0);
        }

        /** 十一参数口径(精华维度归零):旧调用方按原顺序构造,不必改签名 */
        public Bonus(int speedBp, int xpBp, int yieldBp, int rareBp, int efficiencyBp, int saveBp,
                     long sellBonusBp, int extraCapHours, int powerBp, int taskSpeedBp, int taskDamageBp) {
            this(speedBp, xpBp, yieldBp, rareBp, efficiencyBp, saveBp, sellBonusBp, extraCapHours,
                    powerBp, taskSpeedBp, taskDamageBp, 0);
        }

        /** 旧加成没有顺手加工。仅在饮品生效时叠加该概率。 */
        public Bonus(int speedBp, int xpBp, int yieldBp, int rareBp, int efficiencyBp, int saveBp,
                     long sellBonusBp, int extraCapHours, int powerBp, int taskSpeedBp, int taskDamageBp, int essenceBp) {
            this(speedBp, xpBp, yieldBp, rareBp, efficiencyBp, saveBp, sellBonusBp, extraCapHours,
                    powerBp, taskSpeedBp, taskDamageBp, essenceBp, 0);
        }

        /** 离线补算上限:基础 24 小时 + 鞋/仓房加成 */
        public long capMs() {
            return HomesteadConst.OFFLINE_CAP_MS + Math.max(0, extraCapHours) * HOUR_MS;
        }

        /** 去掉产量维度:产量只对采集生效,加工/精炼的预览不能把 YIELD 加成算进去 */
        public Bonus withoutYield() {
            return yieldBp == 0 ? this : new Bonus(speedBp, xpBp, 0, rareBp, efficiencyBp, saveBp,
                    sellBonusBp, extraCapHours, powerBp, taskSpeedBp, taskDamageBp, essenceBp, gatherProcessBp);
        }

        /** 逐项封顶,防止内容叠出离谱数值 */
        public Bonus capped() {
            return new Bonus(
                    clamp(speedBp, HomesteadConst.MAX_SPEED_BONUS_BP),
                    clamp(xpBp, HomesteadConst.MAX_XP_BONUS_BP),
                    clamp(yieldBp, HomesteadConst.MAX_CHANCE_BP),
                    clamp(rareBp, HomesteadConst.MAX_CHANCE_BP),
                    clamp(efficiencyBp, HomesteadConst.MAX_EFFICIENCY_BP),
                    clamp(saveBp, HomesteadConst.MAX_CHANCE_BP),
                    Math.max(0, sellBonusBp),
                    Math.max(0, extraCapHours),
                    Math.max(0, powerBp),
                    Math.max(0, taskSpeedBp),
                    Math.max(0, taskDamageBp),
                    clamp(essenceBp, HomesteadConst.MAX_CHANCE_BP),
                    clamp(gatherProcessBp, HomesteadConst.MAX_GATHER_PROCESS_BP));
        }

        /** 单笔静态估值不使用玩家余数，实际成交用 saleQuote。 */
        public long sellCoins(long baseCoins) {
            return saleQuote(baseCoins, sellBonusBp, 0).coins();
        }

        public Bonus plus(Bonus other) {
            if (other == null) {
                return this;
            }
            return new Bonus(speedBp + other.speedBp, xpBp + other.xpBp,
                    yieldBp + other.yieldBp, rareBp + other.rareBp,
                    efficiencyBp + other.efficiencyBp, saveBp + other.saveBp,
                    sellBonusBp + other.sellBonusBp,
                    extraCapHours + other.extraCapHours,
                    powerBp + other.powerBp,
                    taskSpeedBp + other.taskSpeedBp,
                    taskDamageBp + other.taskDamageBp,
                    essenceBp + other.essenceBp,
                    gatherProcessBp + other.gatherProcessBp);
        }

        private static int clamp(int value, int max) {
            return Math.max(0, Math.min(max, value));
        }
    }

    /** 无任何加成 */
    public static final Bonus NONE = new Bonus(0, 0, 0, 0, 0, 0, 0L, 0, 0, 0, 0, 0);

    /** Show only the effective part of each source, including the effects of aggregate caps. */
    public static Map<String, Bonus> breakdown(Map<String, Bonus> sources) {
        Map<String, Bonus> rows = new java.util.LinkedHashMap<>();
        Bonus prev = NONE;
        for (var entry : sources.entrySet()) {
            Bonus next = prev.plus(entry.getValue()).capped();
            Bonus delta = subtract(next, prev);
            if (!delta.equals(NONE)) rows.put(entry.getKey(), delta);
            prev = next;
        }
        return rows;
    }

    /** 单个来源的原始值、生效值与被总上限裁掉的部分(维度逐项相减,raw = effective + capped)。 */
    public record SourceTrace(String source, Bonus raw, Bonus effective, Bonus capped) {}

    /**
     * 与 {@link #breakdown(Map)} 同一顺序逐来源累加并逐项封顶,同时保留每一源的原值与被裁值。
     * effective 求和等于最终 capped 合计,可直接与结算使用同一份有效加成对账。
     */
    public static List<SourceTrace> trace(Map<String, Bonus> sources) {
        List<SourceTrace> out = new ArrayList<>();
        Bonus prev = NONE;
        if (sources == null) {
            return out;
        }
        for (var entry : sources.entrySet()) {
            Bonus raw = entry.getValue() == null ? NONE : entry.getValue();
            Bonus next = prev.plus(raw).capped();
            Bonus effective = subtract(next, prev);
            Bonus capped = subtract(raw, effective);
            if (!raw.equals(NONE) || !effective.equals(NONE) || !capped.equals(NONE)) {
                out.add(new SourceTrace(entry.getKey(), raw, effective, capped));
            }
            prev = next;
        }
        return out;
    }

    /** 逐项 a - b(均视为非负整数维度) */
    private static Bonus subtract(Bonus a, Bonus b) {
        return new Bonus(a.speedBp() - b.speedBp(), a.xpBp() - b.xpBp(),
                a.yieldBp() - b.yieldBp(), a.rareBp() - b.rareBp(),
                a.efficiencyBp() - b.efficiencyBp(), a.saveBp() - b.saveBp(),
                a.sellBonusBp() - b.sellBonusBp(), a.extraCapHours() - b.extraCapHours(),
                a.powerBp() - b.powerBp(), a.taskSpeedBp() - b.taskSpeedBp(),
                a.taskDamageBp() - b.taskDamageBp(), a.essenceBp() - b.essenceBp(),
                a.gatherProcessBp() - b.gatherProcessBp());
    }

    /** 战斗词缀折算:词缀 bp 是掷点幅度,折成属性时只按 25% 计入 */
    private static final int COMBAT_AFFIX_SCALE_BP = 2500;

    /** 一件实例的战斗属性(品质/强化/洗练/词缀已折进去,不含套装);按 CombatStat ordinal 排列 */
    public static int[] gearStats(HomesteadContent content, WornGear wornGear) {
        int[] out = CombatStat.zeros();
        if (content == null || wornGear == null) {
            return out;
        }
        EquipmentDef gear = content.gear(wornGear.code());
        if (gear == null) {
            return out;
        }
        int qualityBp = qualityBp(content, wornGear.quality());
        int multiplier = multiplierOf(content, gear, wornGear);
        int bpQuality = HomesteadConst.BP_BASE + Math.max(0, qualityBp - HomesteadConst.BP_BASE) / 2;
        int bpEnhance = HomesteadConst.BP_BASE + Math.max(0, wornGear.enhance()) * 200;
        Refine refine = Refine.parse(wornGear.refine());
        for (Map.Entry<String, Integer> entry : gear.stats().entrySet()) {
            CombatStat stat = CombatStat.of(entry.getKey());
            if (stat == null || entry.getValue() == null || entry.getValue() <= 0) {
                continue;
            }
            int value = stat.unit() == CombatStat.Unit.BP
                    ? scaled(entry.getValue(), bpQuality, bpEnhance)
                    : scaled(entry.getValue(), qualityBp, multiplier);
            if (refine.applied()) {
                value = (int) ((long) value * refine.powerBp() / HomesteadConst.BP_BASE);
                if (stat.name().equals(refine.focus())) {
                    value = (int) ((long) value * 11_000 / HomesteadConst.BP_BASE);
                }
            }
            out[stat.ordinal()] += value;
        }
        if (wornGear.craftSpec() != null) {
            wornGear.craftSpec().activeStats().forEach((key, value) -> {
                CombatStat stat = CombatStat.of(key);
                if (stat != null && value > 0) out[stat.ordinal()] += value;
            });
        }
        for (Affix affix : wornGear.affixes()) {
            if (affix == null || !"COMBAT".equals(affix.target())) {
                continue;
            }
            int value = Math.max(0, affix.bp()) * COMBAT_AFFIX_SCALE_BP / HomesteadConst.BP_BASE;
            for (CombatStat stat : CombatStat.expand(affix.kind())) {
                out[stat.ordinal()] += value;
            }
        }
        // 宝石(战斗族):直接给平铺属性,不吃品质/强化/洗练
        for (String code : wornGear.gems()) {
            GemDef gem = content.gem(code);
            if (gem == null || !gem.combat()) {
                continue;
            }
            for (GemDef.EffectDef effect : gem.effects()) {
                CombatStat stat = CombatStat.of(effect.kind());
                if (stat != null && effect.bp() > 0) {
                    out[stat.ordinal()] += effect.bp();
                }
            }
        }
        for (CombatStat stat : CombatStat.values()) {
            out[stat.ordinal()] = stat.clamp(out[stat.ordinal()]);
        }
        return out;
    }

    /** 当前穿戴的战斗属性合计(装备 + 词缀 + 套装),按 CombatStat ordinal 排列 */
    public static int[] combatStats(HomesteadContent content, List<WornGear> worn) {
        return combatStats(content, worn, java.util.Set.of());
    }

    public static int[] combatStats(HomesteadContent content, List<WornGear> worn, java.util.Set<String> crownedSets) {
        int[] out = CombatStat.zeros();
        if (content == null || worn == null) {
            return out;
        }
        for (WornGear wornGear : worn) {
            int[] one = gearStats(content, wornGear);
            for (int i = 0; i < out.length; i++) {
                out[i] += one[i];
            }
        }
        for (Map.Entry<String, Integer> entry : scaledSetStats(content, worn, crownedSets).entrySet()) {
            CombatStat stat = CombatStat.of(entry.getKey());
            if (stat == null || entry.getValue() == null) {
                continue;
            }
            out[stat.ordinal()] += Math.max(0, entry.getValue());
        }
        for (CombatStat stat : CombatStat.values()) {
            out[stat.ordinal()] = stat.clamp(out[stat.ordinal()]);
        }
        return out;
    }

    /**
     * 套装属性合计。套装表里的数值按九档口径书写,这里按成员蓝本的最高档位
     * (见 {@link HomesteadTier#budgetBp})缩放,低档不会直接吃满终局加成。
     */
    private static Map<String, Integer> scaledSetStats(HomesteadContent content, List<WornGear> worn,
                                                       java.util.Set<String> crownedSets) {
        Map<String, Integer> out = new LinkedHashMap<>();
        Map<String, Integer> counts = setCounts(content, worn);
        if (counts.isEmpty()) {
            return out;
        }
        for (GearSetDef set : content.gearSets()) {
            int pieces = counts.getOrDefault(set.code(), 0);
            if (pieces <= 0) {
                continue;
            }
            boolean crowned = crownedSets != null && crownedSets.contains(set.code());
            int scaleBp = HomesteadTier.budgetBp(setTier(content, worn, set));
            for (GearSetDef.SetStep step : crowned ? set.crownedSteps() : set.steps()) {
                if (pieces < step.pieces()) {
                    continue;
                }
                for (Map.Entry<String, Integer> entry : step.stats().entrySet()) {
                    if (entry.getValue() == null || entry.getValue() <= 0) {
                        continue;
                    }
                    int value = (int) ((long) entry.getValue() * scaleBp / HomesteadConst.BP_BASE);
                    if (value > 0) {
                        out.merge(entry.getKey(), value, Integer::sum);
                    }
                }
            }
        }
        return out;
    }

    /** 套装成员蓝本的最高档位(1–9);没有成员时按第一档。 */
    private static int setTier(HomesteadContent content, List<WornGear> worn, GearSetDef set) {
        int tier = 0;
        for (WornGear wornGear : worn) {
            EquipmentDef gear = wornGear == null ? null : content.gear(wornGear.code());
            if (gear != null && belongsTo(set, gear)) {
                tier = Math.max(tier, HomesteadTier.of(gear.requireLevel()));
            }
        }
        return Math.max(1, tier);
    }

    /** 一件实例的属性视图(只列非零项,已含品质/强化/洗练/词缀) */
    public static Map<String, Integer> statsOfInstance(HomesteadContent content, WornGear wornGear) {
        int[] stats = gearStats(content, wornGear);
        Map<String, Integer> out = new LinkedHashMap<>();
        for (CombatStat stat : CombatStat.values()) {
            int value = stats[stat.ordinal()];
            if (value > 0) {
                out.put(stat.name(), value);
            }
        }
        return out;
    }

    /** 穿戴属性合计(面板展示用,含套装) */
    public static Map<String, Integer> statsOf(HomesteadContent content, List<WornGear> worn) {
        return statsOf(content, worn, java.util.Set.of());
    }

    public static Map<String, Integer> statsOf(HomesteadContent content, List<WornGear> worn, java.util.Set<String> crowns) {
        int[] stats = combatStats(content, worn, crowns);
        Map<String, Integer> out = new LinkedHashMap<>();
        for (CombatStat stat : CombatStat.values()) {
            int value = stats[stat.ordinal()];
            if (value > 0) {
                out.put(stat.name(), value);
            }
        }
        return out;
    }

    public record Affix(String kind, String target, int bp) {
        public Affix {
            target = target == null || target.isBlank() ? EffectKind.TARGET_ALL : target;
        }
    }

    /**
     * 已穿的一件装备(蓝本编码、品质、强化、词缀、洗练、旧强化锚点与已镶宝石)。
     * 品质用编码,倍率从内容表取(未知按 100%);打造成的实例固定 COMMON、无词缀。
     * refine 是洗练落库串 {@code atk:def:hp:powerBp}(空串 = 没洗过,按部位权重分配);
     * gems 是镶上的宝石 code(空位为空串,不吃强化倍率)。
     */
    public record WornGear(String code, String quality, int enhance, List<Affix> affixes, String refine,
                           int legacyEnhance, List<String> gems, HomesteadCrafting.Spec craftSpec) {

        public WornGear(String code, String quality, int enhance, List<Affix> affixes, String refine,
                        int legacyEnhance, List<String> gems) {
            this(code, quality, enhance, affixes, refine, legacyEnhance, gems, null);
        }

        public WornGear(String code, String quality, int enhance, List<Affix> affixes, String refine, int legacyEnhance) {
            this(code, quality, enhance, affixes, refine, legacyEnhance, List.of());
        }

        public WornGear(String code, String quality, int enhance, List<Affix> affixes, String refine) {
            this(code, quality, enhance, affixes, refine, 0);
        }

        public WornGear {
            affixes = affixes == null ? List.of() : List.copyOf(affixes);
            refine = refine == null ? "" : refine;
            gems = gems == null ? List.of() : List.copyOf(gems);
        }

        /** 旧口径:没洗练 */
        public WornGear(String code, String quality, int enhance, List<Affix> affixes) {
            this(code, quality, enhance, affixes, "");
        }

        public static WornGear plain(String code, int enhance) {
            return new WornGear(code, HomesteadConst.QUALITY_COMMON, enhance, List.of(), "");
        }
    }

    /**
     * 洗练结果:焦点属性(可为空)+ 战力档位(9500–10500)。
     * 新落库串 {@code FOCUS:powerBp};旧串 {@code atk:def:hp:powerBp} 仍可解析(只取 powerBp,无焦点)。
     * 焦点属性额外 +10%,其余属性按 powerBp 等比缩放。
     */
    public record Refine(String focus, int powerBp) {

        public static final Refine NONE = new Refine("", HomesteadConst.BP_BASE);

        public boolean applied() {
            return !focus.isBlank() || powerBp != HomesteadConst.BP_BASE;
        }

        /** 解析落库串,坏数据按 NONE(不抛异常) */
        public static Refine parse(String raw) {
            if (raw == null || raw.isBlank()) {
                return NONE;
            }
            String[] parts = raw.split(":");
            try {
                if (parts.length == 2) {
                    String raw0 = parts[0].trim().toUpperCase(java.util.Locale.ROOT);
                    String focus = "";
                    if (!raw0.isEmpty() && !"EMPTY".equals(raw0)) {
                        CombatStat stat = CombatStat.of(raw0);
                        // 两段串只接受合法属性名或 EMPTY;别的残缺串按未洗练处理
                        if (stat == null) {
                            return NONE;
                        }
                        focus = stat.name();
                    }
                    int power = Integer.parseInt(parts[1].trim());
                    return new Refine(focus, Math.clamp(power, 1, 100_000));
                }
                if (parts.length == 1) {
                    return new Refine("", Math.clamp(Integer.parseInt(parts[0].trim()), 1, 100_000));
                }
                if (parts.length == 4) {
                    int power = Integer.parseInt(parts[3].trim());
                    return new Refine("", Math.max(1, power));
                }
            } catch (NumberFormatException ignored) {
                return NONE;
            }
            return NONE;
        }

        /** 落库串(focus:powerBp;无焦点时以 EMPTY 开头) */
        public String format() {
            return (focus.isBlank() ? "EMPTY" : focus) + ":" + powerBp;
        }
    }

    /**
     * 一条生效中的料理 buff(kind/target/bp/到期时刻)。
     * startAt 只有自动续用后的分段才填(前一段到期时刻);普通 buff 用 {@link Long#MIN_VALUE}
     * 表示「本次结算整段都算它生效」。
     */
    public record BuffSpan(String kind, String target, int bp, long expireAt, long startAt) {

        /** 老口径:没有起始时刻(整段结算都算它生效) */
        public BuffSpan(String kind, String target, int bp, long expireAt) {
            this(kind, target, bp, expireAt, Long.MIN_VALUE);
        }
    }

    /**
     * 折叠当前动作的全部静态加成(工具 + 装备 + 套装 + 场地),不含 buff。
     *
     * @param action          当前动作(工具按动作绑定)
     * @param toolTier        该动作工具的阶数(0 = 徒手)
     * @param worn            当前穿戴的装备(最多 12 件)
     * @param buildingLevels  场地编码 → 等级(未建的不传)
     */
    public static Bonus resolve(HomesteadContent content,
                                ActionDef action,
                                int toolTier,
                                List<WornGear> worn,
                                Map<String, Integer> buildingLevels) {
        return resolve(content, action, toolTier, worn, buildingLevels, java.util.Set.of());
    }

    /** 同 {@link #resolve} 五参版;crownedSets 是已加冕的套装编码(档位换成 3/6/9、效果 ×1.5) */
    public static Bonus resolve(HomesteadContent content,
                                ActionDef action,
                                int toolTier,
                                List<WornGear> worn,
                                Map<String, Integer> buildingLevels,
                                java.util.Set<String> crownedSets) {
        return resolve(content, action, toolTier, 0, worn, buildingLevels, crownedSets);
    }

    public static Bonus resolve(HomesteadContent content, ActionDef action, int toolTier, int toolEnhance,
                                List<WornGear> worn, Map<String, Integer> buildingLevels, java.util.Set<String> crownedSets) {
        ToolDef tool = content == null || action == null ? null : content.toolForAction(action);
        return resolve(content, action, tool, toolTier, toolEnhance, worn, buildingLevels, crownedSets);
    }

    public static Bonus resolve(HomesteadContent content, ActionDef action, ToolDef tool, int toolTier, int toolEnhance,
                                List<WornGear> worn, Map<String, Integer> buildingLevels, java.util.Set<String> crownedSets) {
        if (content == null) {
            return NONE;
        }
        // action 为空 = 空闲(卖货/看离线上限):只折全局效果(OFFLINE_CAP / SELL_BONUS),不认工具。
        // 怪物不绑生活技能(skill == null),但仍是战斗动作:按 COMBAT 类目命中战斗装备/套装/buff。
        SkillDef skill = action == null ? null : content.skill(action.skill());
        String skillCode = skill == null ? null : skill.code();
        String kind = skill == null
                ? (action != null && action.battle() != null ? EffectKind.TARGET_COMBAT : EffectKind.TARGET_ALL)
                : skill.kind();
        return resolveInternal(content, skillCode, kind, HomesteadCrafting.workTarget(action),
                tool, toolTier, toolEnhance, worn, buildingLevels, setSteps(content, worn, crownedSets));
    }

    /**
     * 按技能码取整套加成(无当前动作)。高阶服务没有动作网格,换物/换钱/强化/拆解的
     * 工具、装备、套装、场地与 buff 都走这一条,口径与挂机动作完全一致。
     */
    public static Bonus resolveForSkill(HomesteadContent content, String skillCode, int toolTier, int toolEnhance,
                                        List<WornGear> worn, Map<String, Integer> buildingLevels,
                                        java.util.Set<String> crownedSets) {
        ToolDef tool = content == null || skillCode == null ? null : content.toolsOfSkill(skillCode).stream()
                .filter(ToolDef::perSkill).findFirst().orElse(null);
        return resolveForSkill(content, skillCode, tool, toolTier, toolEnhance, worn, buildingLevels, crownedSets);
    }

    public static Bonus resolveForSkill(HomesteadContent content, String skillCode, ToolDef tool,
                                        int toolTier, int toolEnhance, List<WornGear> worn,
                                        Map<String, Integer> buildingLevels, java.util.Set<String> crownedSets) {
        if (content == null || skillCode == null) {
            return NONE;
        }
        SkillDef skill = content.skill(skillCode);
        if (skill == null) {
            return NONE;
        }
        return resolveInternal(content, skill.code(), skill.kind(), null, tool, toolTier, toolEnhance,
                worn, buildingLevels, setSteps(content, worn, crownedSets));
    }

    /** 单件与套装分开归因。两只戒指可能同蓝本，同名来源合并，最终按整套加成的顺序封顶。 */
    public static Map<String, Bonus> gearSources(HomesteadContent content, ActionDef action, SkillDef skill,
                                                List<WornGear> worn, java.util.Set<String> crowns) {
        var result = new java.util.LinkedHashMap<String, Bonus>();
        var bySet = new java.util.LinkedHashMap<String, List<WornGear>>();
        String code = skill == null ? null : skill.code();
        String kind = skill != null ? skill.kind()
                : action != null && action.battle() != null ? EffectKind.TARGET_COMBAT : EffectKind.TARGET_ALL;
        String stage = HomesteadCrafting.workTarget(action);
        for (var piece : worn) {
            var def = content.gear(piece.code());
            if (def == null) continue;
            var bonus = resolveInternal(content, code, kind, stage, null, 0, 0, List.of(piece), Map.of(), List.of());
            if (!NONE.equals(bonus)) result.merge("GEAR/" + piece.code(), bonus, Bonus::plus);
            if (def.set() != null && !def.set().isBlank()) {
                bySet.computeIfAbsent(def.set(), k -> new java.util.ArrayList<>()).add(piece);
            }
        }
        bySet.forEach((set, pieces) -> {
            var steps = setSteps(content, pieces, crowns);
            if (steps.isEmpty()) return;
            var bonus = resolveInternal(content, code, kind, stage, null, 0, 0, List.of(), Map.of(), steps);
            if (!NONE.equals(bonus)) result.put("SET/" + set, bonus);
        });
        return result;
    }

    private static Bonus resolveInternal(HomesteadContent content, String skillCode, String kind, String stage, ToolDef tool,
                                         int toolTier, int toolEnhance, List<WornGear> worn,
                                         Map<String, Integer> buildingLevels, List<GearSetDef.SetStep> activeSets) {
        int speed = 0;
        int xp = 0;
        int yield = 0;
        int rare = 0;
        int essence = 0;
        int efficiency = 0;
        int save = 0;
        int power = 0;
        int taskSpeed = 0;
        int taskDamage = 0;
        long sell = 0L;
        int capHours = 0;
        Bonus crafted = NONE;

        // 1) 工具:一技能一件(新模型)或一动作一件(旧模型),min_tier 起按阶累加
        if (tool != null && toolTier > 0) {
            int multiplier = content.enhance().multiplierBp(null, toolEnhance, 0);
            for (ToolDef.ToolEffect effect : tool.effects()) {
                long tiers = Math.max(0, toolTier - effect.minTier() + 1L);
                int value = (int) Math.min(Integer.MAX_VALUE, (long) Math.max(0, effect.bp()) * tiers * multiplier / HomesteadConst.BP_BASE);
                switch (effect.kind()) {
                    case EffectKind.SPEED -> speed += value;
                    case EffectKind.XP -> xp += value;
                    case EffectKind.YIELD -> yield += value;
                    case EffectKind.RARE -> rare += value;
                    case EffectKind.ESSENCE -> essence += value;
                    case EffectKind.EFFICIENCY -> efficiency += value;
                    case EffectKind.SAVE -> save += value;
                    case EffectKind.POWER -> power += value;
                    default -> {
                    }
                }
            }
        }

        boolean profession = false;
        boolean relic = false;
        // 2) 装备:蓝本值 × 品质倍率 × 本件强化倍率，词缀直接相加
        if (worn != null) {
            for (WornGear wornGear : worn) {
                if (wornGear == null) {
                    continue;
                }
                EquipmentDef gear = content.gear(wornGear.code());
                if (gear == null) {
                    continue;
                }
                int multiplier = multiplierOf(content, gear, wornGear);
                int qualityBp = qualityBp(content, wornGear.quality());
                if (skillCode != null && skillCode.equals(gear.line())) {
                    boolean drop = "DROP".equals(gear.source());
                    if (drop ? !relic : !profession) {
                        crafted = crafted.plus(HomesteadWorkArts.service(skillCode, drop));
                        if (drop) relic = true;
                        else profession = true;
                    }
                }
                crafted = crafted.plus(craftEffects(wornGear.craftSpec(), skillCode, kind, stage));
                for (EquipmentDef.EffectDef effect : gear.effects()) {
                    if (!matches(effect.target(), skillCode, kind) && !isGlobal(effect.kind())
                            && !HomesteadCrafting.matchesRetiredStage(effect.target(), stage)) {
                        continue;
                    }
                    int value = scaled(effect.bp(), qualityBp, multiplier);
                    int hours = scaled(effect.hours(), qualityBp, multiplier);
                    switch (effect.kind()) {
                        case EffectKind.SPEED -> speed += value;
                        case EffectKind.XP -> xp += value;
                        case EffectKind.YIELD -> yield += value;
                        case EffectKind.RARE -> rare += value;
                        case EffectKind.ESSENCE -> essence += value;
                        case EffectKind.EFFICIENCY -> efficiency += value;
                    case EffectKind.SAVE -> save += value;
                        case EffectKind.POWER -> power += value;
                        case EffectKind.TASK_SPEED -> taskSpeed += value;
                        case EffectKind.TASK_DAMAGE -> taskDamage += value;
                        case EffectKind.OFFLINE_CAP -> capHours += hours;
                        case EffectKind.SELL_BONUS -> sell += value;
                        default -> {
                        }
                    }
                }
                for (Affix affix : wornGear.affixes()) {
                    if (affix == null || (!matches(affix.target(), skillCode, kind) && !isGlobal(affix.kind())
                            && !HomesteadCrafting.matchesRetiredStage(affix.target(), stage))) {
                        continue;
                    }
                    int value = Math.max(0, affix.bp());
                    switch (affix.kind()) {
                        case EffectKind.SPEED -> speed += value;
                        case EffectKind.XP -> xp += value;
                        case EffectKind.YIELD -> yield += value;
                        case EffectKind.RARE -> rare += value;
                        case EffectKind.ESSENCE -> essence += value;
                        case EffectKind.EFFICIENCY -> efficiency += value;
                    case EffectKind.SAVE -> save += value;
                        case EffectKind.POWER -> power += value;
                        case EffectKind.TASK_SPEED -> taskSpeed += value;
                        case EffectKind.TASK_DAMAGE -> taskDamage += value;
                        case EffectKind.SELL_BONUS -> sell += value;
                        default -> {
                        }
                    }
                }
                // 宝石(工作族):全值生效,不吃强化倍率;战斗族在 gearStats 里算
                for (String code : wornGear.gems()) {
                    GemDef gem = content.gem(code);
                    if (gem == null || gem.combat()) {
                        continue;
                    }
                    for (GemDef.EffectDef effect : gem.effects()) {
                        if (effect.bp() <= 0 || !matches(effect.target(), skillCode, kind)) {
                            continue;
                        }
                        switch (effect.kind()) {
                            case EffectKind.SPEED -> speed += effect.bp();
                            case EffectKind.XP -> xp += effect.bp();
                            case EffectKind.SELL_BONUS -> sell += effect.bp();
                            default -> {
                            }
                        }
                    }
                }
            }
        }

        // 3) 套装:按穿齐件数折进,吃多档(加冕套用 3/6/9 档、效果 ×1.5)
        for (GearSetDef.SetStep step : activeSets) {
            for (EquipmentDef.EffectDef effect : step.effects()) {
                if (!matches(effect.target(), skillCode, kind) && !isGlobal(effect.kind())) {
                    continue;
                }
                int value = effect.bp();
                int hours = effect.hours();
                switch (effect.kind()) {
                    case EffectKind.SPEED -> speed += value;
                    case EffectKind.XP -> xp += value;
                    case EffectKind.YIELD -> yield += value;
                    case EffectKind.RARE -> rare += value;
                    case EffectKind.ESSENCE -> essence += value;
                    case EffectKind.EFFICIENCY -> efficiency += value;
                    case EffectKind.SAVE -> save += value;
                    case EffectKind.POWER -> power += value;
                    case EffectKind.TASK_SPEED -> taskSpeed += value;
                    case EffectKind.TASK_DAMAGE -> taskDamage += value;
                    case EffectKind.OFFLINE_CAP -> capHours += hours;
                    case EffectKind.SELL_BONUS -> sell += value;
                    default -> {
                    }
                }
            }
        }

        // 4) 场地:按等级线性累加
        if (buildingLevels != null) {
            for (Map.Entry<String, Integer> entry : buildingLevels.entrySet()) {
                BuildingDef building = content.building(entry.getKey());
                if (building == null || entry.getValue() == null || entry.getValue() <= 0) {
                    continue;
                }
                int level = Math.min(entry.getValue(), building.maxLevel());
                var effects = skillCode != null && skillCode.equals(building.skill())
                        ? building.effects() : building.currentEffects();
                for (BuildingDef.EffectDef effect : effects) {
                    // 场地主增益只认本技能码（不走服务技能共享映射），或显式 ALL 的全局效果
                    if (!matchesBuilding(effect.target(), skillCode, kind) && !isGlobal(effect.kind())) {
                        continue;
                    }
                    int value = effect.bp() * level;
                    int hours = effect.hours() * level;
                    switch (effect.kind()) {
                        case EffectKind.SPEED -> speed += value;
                        case EffectKind.XP -> xp += value;
                        case EffectKind.YIELD -> yield += value;
                        case EffectKind.RARE -> rare += value;
                        case EffectKind.ESSENCE -> essence += value;
                        case EffectKind.EFFICIENCY -> efficiency += value;
                    case EffectKind.SAVE -> save += value;
                        case EffectKind.POWER -> power += value;
                        case EffectKind.TASK_SPEED -> taskSpeed += value;
                        case EffectKind.TASK_DAMAGE -> taskDamage += value;
                        case EffectKind.OFFLINE_CAP -> capHours += Math.max(0, hours);
                        case EffectKind.SELL_BONUS -> sell += value;
                        default -> {
                        }
                    }
                }
            }
        }

        // 5) 所有场地(含技能场地/摆件)的等级合计：每升一级都小幅提高经验与稀有获取(全局小额增益)
        int totalBuildingLevels = totalBuildingLevels(content, buildingLevels);
        xp += totalBuildingLevels * BUILDING_LEVEL_GLOBAL_BP;
        rare += totalBuildingLevels * BUILDING_LEVEL_GLOBAL_BP;

        return new Bonus(speed, xp, yield, rare, efficiency, save, sell, capHours,
                power, taskSpeed, taskDamage, essence).plus(crafted).capped();
    }

    public static Bonus craftEffects(HomesteadCrafting.Spec spec, String skill, String kind) {
        return craftEffects(spec, skill, kind, null);
    }

    public static Bonus craftEffects(HomesteadCrafting.Spec spec, String skill, String kind, String stage) {
        if (spec == null) return NONE;
        int speed = 0, xp = 0, yield = 0, rare = 0, save = 0, efficiency = 0;
        long sell = 0;
        for (EquipmentDef.EffectDef effect : spec.activeEffects()) {
            if (!matches(effect.target(), skill, kind) && !effect.target().equals(stage)) continue;
            int amount = Math.max(0, effect.bp());
            switch (effect.kind()) {
                case EffectKind.SPEED -> speed += amount;
                case EffectKind.XP -> xp += amount;
                case EffectKind.YIELD -> yield += amount;
                case EffectKind.RARE -> rare += amount;
                case EffectKind.SAVE -> save += amount;
                case EffectKind.EFFICIENCY -> efficiency += amount;
                case EffectKind.SELL_BONUS -> sell += amount;
                default -> { }
            }
        }
        return new Bonus(speed, xp, yield, rare, efficiency, save, sell, 0);
    }

    /** 所有场地等级之和(不含未建/越界的行) */
    private static int totalBuildingLevels(HomesteadContent content, Map<String, Integer> buildingLevels) {
        if (buildingLevels == null) {
            return 0;
        }
        int total = 0;
        for (Map.Entry<String, Integer> entry : buildingLevels.entrySet()) {
            BuildingDef building = content.building(entry.getKey());
            if (building == null || entry.getValue() == null || entry.getValue() <= 0) {
                continue;
            }
            total += Math.min(entry.getValue(), building.maxLevel());
        }
        return total;
    }

    /**
     * 七维场地给对应战斗职业的经验加成(场地 XP 效果 × 等级)。
     * 战斗结算按这一维放大职业经验,和上面按动作聚合的 Bonus 分开算(动作处没有七维维度)。
     */
    public static Map<String, Integer> professionXpBp(HomesteadContent content, Map<String, Integer> buildingLevels) {
        Map<String, Integer> out = new java.util.LinkedHashMap<>();
        if (content == null || buildingLevels == null) {
            return out;
        }
        for (Map.Entry<String, Integer> entry : buildingLevels.entrySet()) {
            BuildingDef building = content.building(entry.getKey());
            if (building == null || entry.getValue() == null || entry.getValue() <= 0) {
                continue;
            }
            int level = Math.min(entry.getValue(), building.maxLevel());
            for (BuildingDef.EffectDef effect : building.effects()) {
                if (EffectKind.XP.equals(effect.kind()) && HomesteadProfessions.CODES.contains(effect.target())) {
                    out.merge(effect.target(), effect.bp() * level, Integer::sum);
                }
            }
        }
        return out;
    }

    /** 七维场地每升一级给对应维度 +1 有效等级(战斗 HP/攻击/战斗等级都跟着涨) */
    public static Map<String, Integer> professionLevelBonus(HomesteadContent content,
                                                            Map<String, Integer> buildingLevels) {
        Map<String, Integer> out = new java.util.LinkedHashMap<>();
        if (content == null || buildingLevels == null) {
            return out;
        }
        for (Map.Entry<String, Integer> entry : buildingLevels.entrySet()) {
            BuildingDef building = content.building(entry.getKey());
            if (building == null || building.skill() == null || entry.getValue() == null || entry.getValue() <= 0
                    || !HomesteadProfessions.CODES.contains(building.skill())) {
                continue;
            }
            int level = Math.min(entry.getValue(), building.maxLevel());
            out.merge(building.skill(), level, Integer::sum);
        }
        return out;
    }

    /** 当前穿戴已触发(件数够)的套装档位,按内容表顺序 */
    public static List<GearSetDef.SetStep> setSteps(HomesteadContent content, List<WornGear> worn) {
        return setSteps(content, worn, java.util.Set.of());
    }

    /** 同 {@link #setSteps} 两参版;已加冕的套装改用 3/6/9 档位与 ×1.5 效果 */
    public static List<GearSetDef.SetStep> setSteps(HomesteadContent content, List<WornGear> worn,
                                                    java.util.Set<String> crownedSets) {
        Map<String, Integer> counts = setCounts(content, worn);
        if (counts.isEmpty()) {
            return List.of();
        }
        List<GearSetDef.SetStep> active = new ArrayList<>();
        for (GearSetDef set : content.gearSets()) {
            int pieces = counts.getOrDefault(set.code(), 0);
            if (pieces <= 0) {
                continue;
            }
            boolean crowned = crownedSets != null && crownedSets.contains(set.code());
            for (GearSetDef.SetStep step : crowned ? set.crownedSteps() : set.steps()) {
                if (pieces >= step.pieces()) {
                    active.add(step);
                }
            }
        }
        return active;
    }

    /**
     * 穿戴的各套装件数(仅含有穿戴的套装,按内容表顺序)。
     * <ul>
     *   <li>MEMBERS:按蓝本编码计,一件可同时计入多个套;</li>
     *   <li>SCHOOL:按蓝本流派计,武器按 attack_type 组归入(与护具混搭成套);</li>
     *   <li>SLOTS:按穿戴家族计(护具套/首饰套),跨流派也能成套;</li>
     *   <li>SET:旧家族套按蓝本 set 字段计(已下线,只用于读旧档)。</li>
     * </ul>
     */
    public static Map<String, Integer> setCounts(HomesteadContent content, List<WornGear> worn) {
        if (content == null || worn == null || worn.isEmpty()) {
            return Map.of();
        }
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (GearSetDef set : content.gearSets()) {
            int pieces = 0;
            boolean themed = "RAMPART".equals(set.code()) || "METEOR".equals(set.code());
            boolean weapon = false;
            for (WornGear wornGear : worn) {
                EquipmentDef gear = wornGear == null ? null : content.gear(wornGear.code());
                if (gear == null) {
                    continue;
                }
                if (belongsTo(set, gear)) {
                    if (themed && gear.attackType() != null) {
                        if (weapon) continue;
                        weapon = true;
                    }
                    pieces++;
                }
            }
            if (pieces > 0) {
                counts.put(set.code(), pieces);
            }
        }
        return counts;
    }

    private static boolean belongsTo(GearSetDef set, EquipmentDef gear) {
        if (set.byMembers()) {
            return set.members().contains(gear.code());
        }
        if (set.bySchool()) {
            return set.school() != null && set.school().equals(gear.school());
        }
        if (set.bySlots()) {
            String slot = gear.slot() == null ? "" : gear.slot().trim().toUpperCase(java.util.Locale.ROOT);
            for (String member : set.slots()) {
                if (member != null && member.trim().equalsIgnoreCase(slot)) {
                    return true;
                }
            }
            return false;
        }
        return set.code().equals(gear.set());
    }

    /**
     * 穿戴总战力(装备属性 + 词缀 + 已触发套装属性按 {@link CombatStat#powerOf} 折算)。
     * 探险判定与副本站力门槛统一读这里,与面板显示同口径。
     */
    public static int powerOf(HomesteadContent content, List<WornGear> worn) {
        return powerOf(content, worn, java.util.Set.of());
    }

    public static int powerOf(HomesteadContent content, List<WornGear> worn, java.util.Set<String> crowns) {
        return CombatStat.powerOf(combatStats(content, worn, crowns));
    }

    /** 一件实例的战力(品质/强化/洗练/词缀已折进去);无战斗属性的蓝本(行囊/任务孤品)返回 0 */
    public static int instancePower(HomesteadContent content, WornGear wornGear) {
        if (content == null || wornGear == null) {
            return 0;
        }
        EquipmentDef gear = content.gear(wornGear.code());
        if (gear == null || !gear.hasStats()) {
            return 0;
        }
        return Math.max(1, CombatStat.powerOf(gearStats(content, wornGear)));
    }

    /**
     * 把某时刻仍生效的 buff 折进静态加成。
     * 同维直接相加(target ALL / 类别 / 技能码都算),最终统一封顶。
     */
    public static Bonus withBuffs(Bonus base, String skillCode, String skillKind, List<BuffSpan> buffs, long at) {
        Bonus out = base == null ? NONE : base;
        if (buffs == null || buffs.isEmpty()) {
            return out.capped();
        }
        int speed = 0;
        int xp = 0;
        int yield = 0;
        int rare = 0;
        int essence = 0;
        int efficiency = 0;
        int save = 0;
        int power = 0;
        long sell = 0L;
        int gatherProcess = 0;
        for (BuffSpan buff : buffs) {
            if (buff == null || buff.expireAt() <= at || buff.startAt() > at) {
                continue;
            }
            if (!matches(buff.target(), skillCode, skillKind)) {
                continue;
            }
            switch (buff.kind()) {
                case EffectKind.SPEED -> speed += Math.max(0, buff.bp());
                case EffectKind.XP -> xp += Math.max(0, buff.bp());
                case EffectKind.YIELD -> yield += Math.max(0, buff.bp());
                case EffectKind.RARE -> rare += Math.max(0, buff.bp());
                case EffectKind.ESSENCE -> essence += Math.max(0, buff.bp());
                case EffectKind.GATHER_PROCESS -> {
                    if (SkillDef.KIND_GATHER.equals(skillKind)) {
                        gatherProcess += Math.clamp(buff.bp(), 0, HomesteadConst.MAX_GATHER_PROCESS_BP);
                    }
                }
                case EffectKind.EFFICIENCY -> efficiency += Math.max(0, buff.bp());
                case EffectKind.SAVE -> save += Math.max(0, buff.bp());
                case EffectKind.SELL_BONUS -> sell += Math.max(0, buff.bp());
                case EffectKind.POWER -> power += Math.max(0, buff.bp());
                default -> {
                }
            }
        }
        if (speed == 0 && xp == 0 && yield == 0 && rare == 0 && essence == 0 && efficiency == 0 && save == 0
                && sell == 0 && power == 0 && gatherProcess == 0) {
            return out.capped();
        }
        return out.plus(new Bonus(speed, xp, yield, rare, efficiency, save, sell, 0, power, 0, 0, essence, gatherProcess)).capped();
    }

    /**
     * 稀有引子是否覆盖这一步(第四轮 §8 F)。
     * 引子 buff 是 {@link EffectKind#RARE_GUARANTEE} + 技能码 target,生效/起始判断与 {@link #withBuffs} 同一套口径。
     */
    public static boolean guaranteesRare(List<BuffSpan> buffs, String skillCode, String skillKind, long at) {
        if (buffs == null || buffs.isEmpty()) {
            return false;
        }
        for (BuffSpan buff : buffs) {
            if (buff == null || buff.expireAt() <= at || buff.startAt() > at) {
                continue;
            }
            if (EffectKind.RARE_GUARANTEE.equals(buff.kind()) && matches(buff.target(), skillCode, skillKind)) {
                return true;
            }
        }
        return false;
    }

    /** 品质倍率(未知/空按 100%) */
    public static int qualityBp(HomesteadContent content, String quality) {
        RarityDef rarity = content == null || quality == null ? null : content.rarity(quality);
        return rarity == null ? HomesteadConst.BP_BASE : Math.max(1, rarity.multBp());
    }

    public static int multiplierOf(HomesteadContent content, EquipmentDef gear, WornGear worn) {
        return content.enhance().multiplierBp(gear.slot(), worn.enhance(), worn.legacyEnhance());
    }

    /** 单件详情沿用结算的品质和实际强化倍率，词缀、工艺与宝石由各自的栏位显示。 */
    public static List<EquipmentDef.EffectDef> instanceEffects(HomesteadContent content, WornGear piece) {
        EquipmentDef def = content.gear(piece.code());
        if (def == null || def.effects().isEmpty()) return List.of();
        int quality = qualityBp(content, piece.quality());
        int multiplier = multiplierOf(content, def, piece);
        return def.effects().stream().map(effect -> new EquipmentDef.EffectDef(
                effect.kind(), effect.target(), scaled(effect.bp(), quality, multiplier),
                scaled(effect.hours(), quality, multiplier))).toList();
    }

    /**
     * 蓝本值 → 品质 × 强化后的值(整数向下取整)。
     */
    private static int scaled(int base, int qualityBp, int multiplierBp) {
        if (base <= 0) {
            return 0;
        }
        long byQuality = (long) base * qualityBp / HomesteadConst.BP_BASE;
        return (int) (byQuality * multiplierBp / HomesteadConst.BP_BASE);
    }

    /**
     * target 是否命中当前动作:ALL 恒命中;GATHER / PROCESS 比技能类别;其余按技能码比。
     * 传入 skillCode 为 null(如 buff 匹配)时只认类别。
     */
    /** buff 目标是否作用于这个动作(服务端自动续用也用它判断「续了会不会白吃」) */
    public static boolean matches(String target, String skillCode, String skillKind) {
        if (target == null || EffectKind.TARGET_ALL.equals(target)) {
            return true;
        }
        if (EffectKind.TARGET_WORKSHOP.equals(target)) {
            return EffectKind.TARGET_PROCESS.equals(skillKind) || EffectKind.TARGET_REFINE.equals(skillKind);
        }
        if (EffectKind.TARGET_GATHER.equals(target) || EffectKind.TARGET_PROCESS.equals(target)
                || EffectKind.TARGET_COMBAT.equals(target) || EffectKind.TARGET_REFINE.equals(target)
                || EffectKind.TARGET_SERVICE.equals(target)) {
            return target.equals(skillKind);
        }
        return HomesteadTrade.sharedServiceSkill(target).equals(HomesteadTrade.sharedServiceSkill(skillCode));
    }

    /**
     * 场地效果的目标匹配：ALL 恒命中；类别目标比技能类别；
     * 技能码目标按字面精确比较（服务技能共享进度不共享场地加成，CONVERT_STAND 只给 CONVERT）。
     */
    private static boolean matchesBuilding(String target, String skillCode, String skillKind) {
        if (target == null || EffectKind.TARGET_ALL.equals(target)) {
            return true;
        }
        if (EffectKind.TARGET_GATHER.equals(target) || EffectKind.TARGET_PROCESS.equals(target)
                || EffectKind.TARGET_COMBAT.equals(target) || EffectKind.TARGET_REFINE.equals(target)
                || EffectKind.TARGET_SERVICE.equals(target)) {
            return target.equals(skillKind);
        }
        return target.equals(skillCode);
    }

    /** 离线上限不区分技能类别;卖价按 target 定向(ALL 才通吃,CONVERT/TRADE 挂饰只作用于对应服务) */
    private static boolean isGlobal(String kind) {
        return EffectKind.OFFLINE_CAP.equals(kind);
    }
}
