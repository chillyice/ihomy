package com.ihomy.homestead.core;

import com.ihomy.homestead.HomesteadConst;
import com.ihomy.homestead.content.ActionDef;
import com.ihomy.homestead.content.BuildingDef;
import com.ihomy.homestead.content.EffectKind;
import com.ihomy.homestead.content.EquipmentDef;
import com.ihomy.homestead.content.GearSetDef;
import com.ihomy.homestead.content.HomesteadContent;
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

    /**
     * 一组加成(全部整数)。
     * speed/xp/yield/rare/efficiency 是基点;sellBonusBp 是卖价基点;extraCapHours 是离线多补小时。
     */
    public record Bonus(int speedBp,
                        int xpBp,
                        int yieldBp,
                        int rareBp,
                        int efficiencyBp,
                        long sellBonusBp,
                        int extraCapHours,
                        int powerBp,
                        int taskSpeedBp,
                        int taskDamageBp) {

        /** 旧口径(无战斗/任务维度),保留给单测与探险等不关心新维度的调用方 */
        public Bonus(int speedBp, int xpBp, int yieldBp, int rareBp, int efficiencyBp,
                     long sellBonusBp, int extraCapHours) {
            this(speedBp, xpBp, yieldBp, rareBp, efficiencyBp, sellBonusBp, extraCapHours, 0, 0, 0);
        }

        /** 离线补算上限:基础 24 小时 + 鞋/仓房加成 */
        public long capMs() {
            return HomesteadConst.OFFLINE_CAP_MS + Math.max(0, extraCapHours) * HOUR_MS;
        }

        /** 逐项封顶,防止内容叠出离谱数值 */
        public Bonus capped() {
            return new Bonus(
                    clamp(speedBp, HomesteadConst.MAX_SPEED_BONUS_BP),
                    clamp(xpBp, HomesteadConst.MAX_XP_BONUS_BP),
                    clamp(yieldBp, HomesteadConst.MAX_CHANCE_BP),
                    clamp(rareBp, HomesteadConst.MAX_CHANCE_BP),
                    clamp(efficiencyBp, HomesteadConst.MAX_CHANCE_BP),
                    Math.max(0, sellBonusBp),
                    Math.max(0, extraCapHours),
                    Math.max(0, powerBp),
                    Math.max(0, taskSpeedBp),
                    Math.max(0, taskDamageBp));
        }

        /** 卖货折价:行情算完的铜板再乘卖价加成,向下取整 */
        public long sellCoins(long baseCoins) {
            if (baseCoins <= 0) {
                return 0L;
            }
            long bp = HomesteadConst.BP_BASE + Math.max(0, sellBonusBp);
            return baseCoins * bp / HomesteadConst.BP_BASE;
        }

        public Bonus plus(Bonus other) {
            if (other == null) {
                return this;
            }
            return new Bonus(speedBp + other.speedBp, xpBp + other.xpBp,
                    yieldBp + other.yieldBp, rareBp + other.rareBp,
                    efficiencyBp + other.efficiencyBp,
                    sellBonusBp + other.sellBonusBp,
                    extraCapHours + other.extraCapHours,
                    powerBp + other.powerBp,
                    taskSpeedBp + other.taskSpeedBp,
                    taskDamageBp + other.taskDamageBp);
        }

        private static int clamp(int value, int max) {
            return Math.max(0, Math.min(max, value));
        }
    }

    /** 无任何加成 */
    public static final Bonus NONE = new Bonus(0, 0, 0, 0, 0, 0L, 0, 0, 0, 0);

    /** Show only the effective part of each source, including the effects of aggregate caps. */
    public static Map<String, Bonus> breakdown(Map<String, Bonus> sources) {
        Map<String, Bonus> rows = new java.util.LinkedHashMap<>();
        Bonus prev = NONE;
        for (var entry : sources.entrySet()) {
            Bonus next = prev.plus(entry.getValue()).capped();
            Bonus delta = new Bonus(next.speedBp - prev.speedBp, next.xpBp - prev.xpBp,
                    next.yieldBp - prev.yieldBp, next.rareBp - prev.rareBp, next.efficiencyBp - prev.efficiencyBp,
                    next.sellBonusBp - prev.sellBonusBp, next.extraCapHours - prev.extraCapHours,
                    next.powerBp - prev.powerBp, next.taskSpeedBp - prev.taskSpeedBp, next.taskDamageBp - prev.taskDamageBp);
            if (!delta.equals(NONE)) rows.put(entry.getKey(), delta);
            prev = next;
        }
        return rows;
    }

    /** 掉落实例上的一条词缀(绝对值,不吃品质与强化) */
    public record CombatTraits(int lifeStealBp, int critBp, int hitBp, int evadeBp, int pierceBp, int reflectBp) {
        public static final CombatTraits NONE = new CombatTraits(0, 0, 0, 0, 0, 0);
    }

    private static final int COMBAT_AFFIX_SCALE_BP = 2500;

    public static CombatTraits combatTraits(HomesteadContent content, List<WornGear> worn) {
        var sums = new java.util.HashMap<String, Integer>();
        for (WornGear instance : worn) {
            var def = content.gear(instance.code());
            if (def == null || def.attackType() == null) continue;
            for (Affix affix : instance.affixes()) {
                if ("COMBAT".equals(affix.target())) sums.merge(affix.kind(), affix.bp() * COMBAT_AFFIX_SCALE_BP / 10000, Integer::sum);
            }
        }
        return new CombatTraits(sums.getOrDefault("LIFESTEAL", 0), sums.getOrDefault("CRIT", 0),
                sums.getOrDefault("HIT", 0), sums.getOrDefault("EVADE", 0), sums.getOrDefault("PIERCE", 0),
                sums.getOrDefault("REFLECT", 0));
    }

    public record Affix(String kind, String target, int bp) {
        public Affix {
            target = target == null || target.isBlank() ? EffectKind.TARGET_ALL : target;
        }
    }

    /**
     * 已穿的一件装备(蓝本编码、品质、强化、词缀、洗练与旧强化锚点)。
     * 品质用编码,倍率从内容表取(未知按 100%);打造成的实例固定 COMMON、无词缀。
     * refine 是洗练落库串 {@code atk:def:hp:powerBp}(空串 = 没洗过,按部位权重分配)。
     */
    public record WornGear(String code, String quality, int enhance, List<Affix> affixes, String refine, int legacyEnhance) {

        public WornGear(String code, String quality, int enhance, List<Affix> affixes, String refine) {
            this(code, quality, enhance, affixes, refine, 0);
        }

        public WornGear {
            affixes = affixes == null ? List.of() : List.copyOf(affixes);
            refine = refine == null ? "" : refine;
        }

        /** 旧口径:没洗练 */
        public WornGear(String code, String quality, int enhance, List<Affix> affixes) {
            this(code, quality, enhance, affixes, "");
        }

        public static WornGear plain(String code, int enhance) {
            return new WornGear(code, HomesteadConst.QUALITY_COMMON, enhance, List.of(), "");
        }
    }

    /** 洗练分配:三维权重(和为 10000)+ 战力档位(9500–10500);没洗过按部位权重与 100% */
    public record Refine(int atkBp, int defBp, int hpBp, int powerBp) {

        public static final Refine NONE = new Refine(0, 0, 0, HomesteadConst.BP_BASE);

        public boolean applied() {
            return atkBp > 0 || defBp > 0 || hpBp > 0;
        }

        /** 解析落库串,坏数据按 NONE(不抛异常) */
        public static Refine parse(String raw) {
            if (raw == null || raw.isBlank()) {
                return NONE;
            }
            String[] parts = raw.split(":");
            if (parts.length != 4) {
                return NONE;
            }
            try {
                int atk = Integer.parseInt(parts[0].trim());
                int def = Integer.parseInt(parts[1].trim());
                int hp = Integer.parseInt(parts[2].trim());
                int power = Integer.parseInt(parts[3].trim());
                if (atk < 0 || def < 0 || hp < 0 || atk + def + hp <= 0) {
                    return NONE;
                }
                return new Refine(atk, def, hp, Math.max(1, power));
            } catch (NumberFormatException ignored) {
                return NONE;
            }
        }

        /** 落库串(atk:def:hp:powerBp) */
        public String format() {
            return atkBp + ":" + defBp + ":" + hpBp + ":" + powerBp;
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
        int speed = 0;
        int xp = 0;
        int yield = 0;
        int rare = 0;
        int efficiency = 0;
        int power = 0;
        int taskSpeed = 0;
        int taskDamage = 0;
        long sell = 0L;
        int capHours = 0;

        // 1) 工具:一技能一件(新模型)或一动作一件(旧模型),min_tier 起按阶累加
        ToolDef tool = action == null ? null : content.toolForAction(action);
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
                    case EffectKind.EFFICIENCY -> efficiency += value;
                    case EffectKind.POWER -> power += value;
                    default -> {
                    }
                }
            }
        }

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
                for (EquipmentDef.EffectDef effect : gear.effects()) {
                    if (!matches(effect.target(), skillCode, kind) && !isGlobal(effect.kind())) {
                        continue;
                    }
                    int value = scaled(effect.bp(), qualityBp, multiplier);
                    int hours = scaled(effect.hours(), qualityBp, multiplier);
                    switch (effect.kind()) {
                        case EffectKind.SPEED -> speed += value;
                        case EffectKind.XP -> xp += value;
                        case EffectKind.YIELD -> yield += value;
                        case EffectKind.RARE -> rare += value;
                        case EffectKind.EFFICIENCY -> efficiency += value;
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
                    if (affix == null || (!matches(affix.target(), skillCode, kind) && !isGlobal(affix.kind()))) {
                        continue;
                    }
                    int value = Math.max(0, affix.bp());
                    switch (affix.kind()) {
                        case EffectKind.SPEED -> speed += value;
                        case EffectKind.XP -> xp += value;
                        case EffectKind.YIELD -> yield += value;
                        case EffectKind.RARE -> rare += value;
                        case EffectKind.EFFICIENCY -> efficiency += value;
                        case EffectKind.POWER -> power += value;
                        case EffectKind.TASK_SPEED -> taskSpeed += value;
                        case EffectKind.TASK_DAMAGE -> taskDamage += value;
                        case EffectKind.SELL_BONUS -> sell += value;
                        default -> {
                        }
                    }
                }
            }
        }

        // 3) 套装:按穿齐件数折进,吃多档(加冕套用 3/6/9 档、效果 ×1.5)
        for (GearSetDef.SetStep step : setSteps(content, worn, crownedSets)) {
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
                    case EffectKind.EFFICIENCY -> efficiency += value;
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
                for (BuildingDef.EffectDef effect : building.effects()) {
                    if (!matches(effect.target(), skillCode, kind) && !isGlobal(effect.kind())) {
                        continue;
                    }
                    int value = effect.bp() * level;
                    int hours = effect.hours() * level;
                    switch (effect.kind()) {
                        case EffectKind.SPEED -> speed += value;
                        case EffectKind.XP -> xp += value;
                        case EffectKind.YIELD -> yield += value;
                        case EffectKind.RARE -> rare += value;
                        case EffectKind.EFFICIENCY -> efficiency += value;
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

        // 5) 场地整体等级:每升一级都小幅提高经验与稀有获取(全满 25 栋 × 10 级 ≈ +2.5%)
        int totalBuildingLevels = totalBuildingLevels(content, buildingLevels);
        xp += totalBuildingLevels * BUILDING_LEVEL_GLOBAL_BP;
        rare += totalBuildingLevels * BUILDING_LEVEL_GLOBAL_BP;

        return new Bonus(speed, xp, yield, rare, efficiency, sell, capHours,
                power, taskSpeed, taskDamage).capped();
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
     * 家族套按蓝本 set 归属一件计一次;战斗套(members 非空)按蓝本编码计,可与家族套重叠。
     */
    public static Map<String, Integer> setCounts(HomesteadContent content, List<WornGear> worn) {
        if (content == null || worn == null || worn.isEmpty()) {
            return Map.of();
        }
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (GearSetDef set : content.gearSets()) {
            int pieces = 0;
            for (WornGear wornGear : worn) {
                EquipmentDef gear = wornGear == null ? null : content.gear(wornGear.code());
                if (gear == null) {
                    continue;
                }
                if (set.byMembers() ? set.members().contains(gear.code()) : set.code().equals(gear.set())) {
                    pieces++;
                }
            }
            if (pieces > 0) {
                counts.put(set.code(), pieces);
            }
        }
        return counts;
    }

    /** 穿戴总战力由蓝本、品质、强化与洗练战力档折算，探险判定用。 */
    public static int powerOf(HomesteadContent content, List<WornGear> worn) {
        if (content == null || worn == null || worn.isEmpty()) {
            return 0;
        }
        int total = 0;
        for (WornGear wornGear : worn) {
            EquipmentDef gear = wornGear == null ? null : content.gear(wornGear.code());
            if (gear == null) {
                continue;
            }
            total += instancePower(content, wornGear);
        }
        return total;
    }

    /**
     * 一件实例的洗练战力(品质/强化/洗练档都已折进去,单位与蓝本 power 一致)。
     * 有洗练档时乘 powerBp(9500–10500),形成「洗得好一点/差一点」的小幅浮动。
     */
    public static int instancePower(HomesteadContent content, WornGear wornGear) {
        if (content == null || wornGear == null) {
            return 0;
        }
        EquipmentDef gear = content.gear(wornGear.code());
        if (gear == null) {
            return 0;
        }
        int value = scaled(gear.power(), qualityBp(content, wornGear.quality()), multiplierOf(content, gear, wornGear));
        Refine refine = Refine.parse(wornGear.refine());
        if (refine.applied()) {
            value = Math.max(0, value * refine.powerBp() / HomesteadConst.BP_BASE);
        }
        return Math.max(1, value);
    }

    /** 一件实例的三维属性(atk/def/hp),折叠回它的洗练战力 */
    public static EquipmentDef.Attrs attrsOfInstance(HomesteadContent content, WornGear wornGear) {
        if (content == null || wornGear == null) {
            return EquipmentDef.Attrs.ZERO;
        }
        EquipmentDef gear = content.gear(wornGear.code());
        if (gear == null) {
            return EquipmentDef.Attrs.ZERO;
        }
        Refine refine = Refine.parse(wornGear.refine());
        int[] weights = refine.applied()
                ? new int[]{refine.atkBp(), refine.defBp(), refine.hpBp()}
                : slotWeights(gear.slot());
        if (gear.attrs() != null && !gear.attrs().isZero() && !refine.applied()) {
            // 蓝本显式写了 attrs:按品质/强化缩放三维(不再按部位权重推导)
            int qualityBp = qualityBp(content, wornGear.quality());
            int multiplier = multiplierOf(content, gear, wornGear);
            return new EquipmentDef.Attrs(
                    scaled(gear.attrs().atk(), qualityBp, multiplier),
                    scaled(gear.attrs().def(), qualityBp, multiplier),
                    scaled(gear.attrs().hp(), qualityBp, multiplier));
        }
        return splitPower(instancePower(content, wornGear), weights);
    }

    /** 穿戴三维总和(角色面板/战斗详情展示用;折叠后与 {@link #powerOf} 同口径) */
    public static EquipmentDef.Attrs attrsOf(HomesteadContent content, List<WornGear> worn) {
        EquipmentDef.Attrs total = EquipmentDef.Attrs.ZERO;
        if (content == null || worn == null) {
            return total;
        }
        for (WornGear wornGear : worn) {
            total = total.plus(attrsOfInstance(content, wornGear));
        }
        return total;
    }

    /**
     * 按部位权重把战力拆成 atk/def/hp,保证 {@code atk×3+def×2+hp/5 == power}。
     * 先按权重取整,再把余数依次补到 atk(3)/def(2)/hp(5 → 1),零碎点不会丢失。
     */
    public static EquipmentDef.Attrs splitPower(int power, int[] weightsBp) {
        int budget = Math.max(0, power);
        if (budget == 0) {
            return EquipmentDef.Attrs.ZERO;
        }
        int[] w = weightsBp == null || weightsBp.length != 3 ? new int[]{3000, 3000, 4000} : weightsBp;
        int sum = Math.max(1, w[0] + w[1] + w[2]);
        int atk = budget * w[0] / sum / 3;
        int def = budget * w[1] / sum / 2;
        int hp = budget * w[2] / sum * 5;
        int rem = budget - (atk * 3 + def * 2 + hp / 5);
        while (rem >= 3) {
            atk++;
            rem -= 3;
        }
        while (rem >= 2) {
            def++;
            rem -= 2;
        }
        while (rem >= 1) {
            hp += 5;
            rem--;
        }
        return new EquipmentDef.Attrs(atk, def, hp);
    }

    /** 部位的三维预算权重(atk/def/hp 的和为 10000);未知部位按均衡分配 */
    public static int[] slotWeights(String slot) {
        String code = slot == null ? "" : slot.toUpperCase(java.util.Locale.ROOT);
        return switch (code) {
            case "HEAD" -> new int[]{1000, 4000, 5000};
            case "NECK" -> new int[]{2000, 2000, 6000};
            case "SHOULDER" -> new int[]{1000, 4000, 5000};
            case "BODY" -> new int[]{500, 4500, 5000};
            case "CLOAK" -> new int[]{1000, 3000, 6000};
            case "WRIST" -> new int[]{3000, 3000, 4000};
            case "WEAPON" -> new int[]{8000, 1000, 1000};
            case "HANDS" -> new int[]{5000, 2000, 3000};
            case "WAIST" -> new int[]{1500, 3500, 5000};
            case "FEET" -> new int[]{1500, 2500, 6000};
            case "RING" -> new int[]{4000, 2000, 4000};
            case "CHARM" -> new int[]{4000, 2000, 4000};
            default -> new int[]{3000, 3000, 4000};
        };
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
        int power = 0;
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
                case EffectKind.POWER -> power += Math.max(0, buff.bp());
                default -> {
                }
            }
        }
        if (speed == 0 && xp == 0 && yield == 0 && rare == 0 && power == 0) {
            return out.capped();
        }
        return out.plus(new Bonus(speed, xp, yield, rare, 0, 0L, 0, power, 0, 0)).capped();
    }

    /** 品质倍率(未知/空按 100%) */
    public static int qualityBp(HomesteadContent content, String quality) {
        RarityDef rarity = content == null || quality == null ? null : content.rarity(quality);
        return rarity == null ? HomesteadConst.BP_BASE : Math.max(1, rarity.multBp());
    }

    public static int multiplierOf(HomesteadContent content, EquipmentDef gear, WornGear worn) {
        return content.enhance().multiplierBp(gear.slot(), worn.enhance(), worn.legacyEnhance());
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
        if (EffectKind.TARGET_GATHER.equals(target) || EffectKind.TARGET_PROCESS.equals(target)
                || EffectKind.TARGET_COMBAT.equals(target) || EffectKind.TARGET_REFINE.equals(target)) {
            return target.equals(skillKind);
        }
        return target.equals(skillCode);
    }

    /** 离线上限与卖价不区分技能类别 */
    private static boolean isGlobal(String kind) {
        return EffectKind.OFFLINE_CAP.equals(kind) || EffectKind.SELL_BONUS.equals(kind);
    }
}
