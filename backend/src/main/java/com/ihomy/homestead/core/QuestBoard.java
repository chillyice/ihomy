package com.ihomy.homestead.core;

import com.ihomy.homestead.HomesteadConst;
import com.ihomy.homestead.content.ActionDef;
import com.ihomy.homestead.content.EffectKind;
import com.ihomy.homestead.content.EquipmentDef;
import com.ihomy.homestead.content.HomesteadContent;
import com.ihomy.homestead.content.ItemDef;
import com.ihomy.homestead.content.QuestDef;
import com.ihomy.homestead.content.SkillDef;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 任务板生成与任务口径(纯函数,唯一来源)。
 * <p>
 * 内容不落库:同一 (userId, spawnEpoch, slot, nonce) 无论重算多少次,产出的任务逐字段一致
 * (技能等级、已建场地与战力作为入参,变了才会换内容)。任务进度只由已经发生的动作累计,
 * 不存在「挂着任务又挂着动作」的双份计时。刷新同一条任务成本逐次翻倍(基础价 × 2^nonce)。
 * <p>
 * 四类任务:DELIVER(交物品,领奖时扣)、PRACTICE(完成指定动作次数)、
 * HUNT(战斗伤害累计)、REFINE(精炼动作次数)。目标次数按「模板时长 ÷ 动作耗时」折算,
 * 奖励铜板 = 目标动作净产出 × 模板系数(12%),所以高等级换高档动作时奖励与时长的比例不变。
 */
public final class QuestBoard {

    private static final long GOLDEN = 0x9E3779B97F4A7C15L;
    /** 稀有度带宽(基点):FINE 25% / RARE 11% / EPIC 由任务台等级从 2% 抬到 12%,COMMON 补齐 */
    private static final int FINE_BP = 2500;
    private static final int RARE_BP = 1100;
    /** 交付任务的件数上限(防高价物折出上百件) */
    private static final int DELIVER_MAX_QTY = 40;
    /** 单格目标次数上限(防动作耗时被改成 0 时算出天文数字) */
    private static final int MAX_TARGET = 400;

    private QuestBoard() {
    }

    /**
     * 一格任务(板面内容,不落库)。
     * target 的意义随类型变:PRACTICE/REFINE 是完成次数,DELIVER 是交付件数,HUNT 是累计伤害 HP。
     */
    public record Quest(String code,
                        String type,
                        String rarity,
                        String skill,
                        String action,
                        String item,
                        int target,
                        int hits,
                        int minutes,
                        long coins,
                        int tokens,
                        List<ActionDef.ItemAmount> materials) {

        public Quest {
            materials = materials == null ? List.of() : List.copyOf(materials);
        }
    }

    /** 当前生成轮次:日期 × 每天几轮 + 时段(spawn_hours 决定每轮几小时,默认 8 小时一轮、一天 3 轮) */
    public static long spawnEpochOf(LocalDate date, int hour, QuestDef.Board board) {
        int hours = board.spawnHours();
        int rounds = Math.max(1, 24 / hours);
        int part = Math.max(0, Math.min(rounds - 1, hour / hours));
        return date.toEpochDay() * rounds + part;
    }

    /**
     * 单条任务刷新一次的铜板成本:refresh_coins × 2^nonce(逐次翻倍)。
     * nonce 是这条任务已经刷新过的次数,所以第一次刷新是基础价,之后每刷一次翻一倍。
     */
    public static long refreshCost(QuestDef.Board board, int nonce) {
        int times = Math.max(0, nonce);
        long cost = Math.max(1L, board.refreshCoins());
        for (int i = 0; i < times && cost < (1L << 40); i++) {
            cost <<= 1;
        }
        return cost;
    }

    /** Draw from a fixed skill family and fall back to practice at a reachable template level. */
    public static Quest generate(HomesteadContent content, QuestDef.QuestsFile quests,
                                 long userId, long epoch, int slot, int nonce,
                                 QuestAccess access, boolean blocked, int deskLevel) {
        if (quests == null) return null;
        long seed = HomesteadEngine.mix64(userId ^ epoch ^ (slot * GOLDEN) ^ ((long) nonce * 0xD6E8FEB86659FD93L));
        String rarity = rarityOf(seed, quests.board().epicBp(deskLevel));
        if (blocked && RARITY_COMMON.equals(rarity)) rarity = RARITY_FINE;
        String type = typeOf(seed);
        var family = content.skills().stream().filter(s -> matchesType(s, type)).toList();
        int start = (int)((seed >>> 40) % family.size());
        var rarities = List.of(RARITY_COMMON, RARITY_FINE, RARITY_RARE, RARITY_EPIC);
        for (int rank = rarities.indexOf(rarity); rank >= (blocked ? 1 : 0); rank--) {
            String grade = rarities.get(rank);
            var template = pickTemplate(quests, type, grade);
            if (template == null) continue;
            for (int i = 0; i < family.size(); i++) {
                var skill = family.get((start + i) % family.size());
                if (access.level(skill.code()) < template.minLevel()) continue;
                var actions = access.options(content, skill, type);
                if (!actions.isEmpty()) return taskFor(content, access, template, actions, seed);
                var practice = pickTemplate(quests, QuestDef.TYPE_PRACTICE, grade);
                var drills = access.options(content, skill, QuestDef.TYPE_PRACTICE);
                if (practice != null && access.level(skill.code()) >= practice.minLevel() && !drills.isEmpty()) {
                    return taskFor(content, access, practice, drills, seed);
                }
            }
        }
        return null;
    }

    private static boolean matchesType(SkillDef skill, String type) {
        if (SkillDef.KIND_SERVICE.equals(skill.kind())) return false;
        return switch (type) {
            case QuestDef.TYPE_HUNT -> SkillDef.KIND_COMBAT.equals(skill.kind());
            case QuestDef.TYPE_REFINE -> SkillDef.KIND_REFINE.equals(skill.kind());
            case QuestDef.TYPE_DELIVER -> !SkillDef.KIND_COMBAT.equals(skill.kind());
            default -> true;
        };
    }

    private static Quest taskFor(HomesteadContent content, QuestAccess access, QuestDef.Template template,
                                 List<ActionDef> options, long seed) {
        ActionDef action = options.get((int)((seed >>> 20) % options.size()));
        String type = template.type();
        int minutes = template.minutes();
        int count = targetOf(action, minutes);
        long net = netValue(content, action);
        int target = count, hits = 0;
        String itemCode = null;
        List<ActionDef.ItemAmount> rewards = template.materials();
        long coins = rewardCoins(count, net, template);
        if (QuestDef.TYPE_DELIVER.equals(type)) {
            ItemDef item = deliverableOf(content, action);
            target = Math.clamp((minutes * 36L + action.seconds() - 1) / action.seconds(), 1, DELIVER_MAX_QTY);
            itemCode = item.code();
            coins = target * (long)item.sellPrice();
        } else if (QuestDef.TYPE_HUNT.equals(type)) {
            boolean boss = isDungeonBoss(action.code());
            hits = boss ? 1 : count;
            target = Math.clamp((long)hits * access.expectedDamage(action), 1, Integer.MAX_VALUE);
            coins = rewardCoins(hits, net, template);
            rewards = List.of();
        }
        return new Quest(template.code(), type, template.rarity(), action.skill(), action.code(), itemCode,
                target, hits, minutes, coins, template.tokens(), rewards);
    }

    public static boolean isDungeonBoss(String action) {
        return HomesteadDungeon.all().stream().anyMatch(region -> region.boss().equals(action));
    }

    public static final String RARITY_COMMON = "COMMON";
    public static final String RARITY_FINE = "FINE";
    public static final String RARITY_RARE = "RARE";
    public static final String RARITY_EPIC = "EPIC";

    /** 奖励铜板 = 目标动作净产出 × 系数(至少 1,凭证另算) */
    static long rewardCoins(int count, long net, QuestDef.Template template) {
        long base = Math.max(0L, net) * Math.max(0, count);
        long coins = base * Math.max(0, template.rewardBp()) / HomesteadConst.BP_BASE;
        return Math.max(1L, coins);
    }

    /** 目标次数 = 模板时长 ÷ 动作耗时(向上取整,夹在 1..MAX_TARGET) */
    static int targetOf(ActionDef action, int minutes) {
        long seconds = Math.max(1L, action.seconds());
        long count = ((long) minutes * 60L + seconds - 1) / seconds;
        return (int) Math.max(1L, Math.min(MAX_TARGET, count));
    }

    /** 动作净产出(产出卖价 − 输入卖价,可为负;负值动作不进任务池) */
    static long netValue(HomesteadContent content, ActionDef action) {
        long gross = 0;
        for (ActionDef.ItemAmount yield : action.yields()) {
            gross += (long) Math.max(0, yield.qty()) * content.sellPrice(yield.item());
        }
        long cost = 0;
        for (ActionDef.ItemAmount input : action.inputs()) {
            cost += (long) Math.max(0, input.qty()) * content.sellPrice(input.item());
        }
        return gross - cost;
    }

    /** 稀有度掷点:0–99 的整数按带宽落档,EPIC 带宽随任务台等级抬升(COMMON 相应缩小) */
    static String rarityOf(long seed, int epicBp) {
        int roll = (int) ((seed >>> 8) % 10000L);
        int common = 10000 - FINE_BP - RARE_BP - Math.max(0, Math.min(10000 - FINE_BP - RARE_BP, epicBp));
        if (roll < common) {
            return RARITY_COMMON;
        }
        if (roll < common + FINE_BP) {
            return RARITY_FINE;
        }
        if (roll < common + FINE_BP + RARE_BP) {
            return RARITY_RARE;
        }
        return RARITY_EPIC;
    }

    /** 类型掷点:四类等权,种子高位取模 */
    static String typeOf(long seed) {
        return switch ((int) ((seed >>> 24) % 4L)) {
            case 0 -> QuestDef.TYPE_DELIVER;
            case 1 -> QuestDef.TYPE_PRACTICE;
            case 2 -> QuestDef.TYPE_HUNT;
            default -> QuestDef.TYPE_REFINE;
        };
    }

    static QuestDef.Template pickTemplate(QuestDef.QuestsFile quests, String type, String rarity) {
        if (quests == null) {
            return null;
        }
        for (QuestDef.Template template : quests.templates()) {
            if (type.equals(template.type()) && rarity.equals(template.rarity())) {
                return template;
            }
        }
        return null;
    }

    /** 交付物:该动作产出里的第一件材料/成品(稀有物不进交付,避免把可选路径变成必选) */
    static ItemDef deliverableOf(HomesteadContent content, ActionDef action) {
        for (ActionDef.ItemAmount yield : action.yields()) {
            ItemDef item = content.item(yield.item());
            if (item == null) {
                continue;
            }
            boolean ok = ItemDef.CAT_MATERIAL.equals(item.category()) || ItemDef.CAT_PRODUCT.equals(item.category());
            if (ok && item.sellPrice() > 0) {
                return item;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ 任务口径

    /** Apply the task equipment bonus to damage actually dealt in won encounters. */
    public static int damage(long damage, int taskDamageBp) {
        long bp = HomesteadConst.BP_BASE + Math.max(0, taskDamageBp);
        return Math.clamp(Math.max(0L, damage) * bp / HomesteadConst.BP_BASE, 0, Integer.MAX_VALUE);
    }

    /** 历练/精炼进度:完成次数 ×(1 + TASK_SPEED),向下取整(不足 1 次不记) */
    public static int progress(long completions, int taskSpeedBp) {
        if (completions <= 0) {
            return 0;
        }
        long bp = HomesteadConst.BP_BASE + Math.max(0, taskSpeedBp);
        return (int) Math.min(Integer.MAX_VALUE, completions * bp / HomesteadConst.BP_BASE);
    }

    /** 任务装备三件套奖励加成:穿满三格 +5%(只放大铜板与材料,凭证不变) */
    public static int rewardBp(QuestDef.QuestsFile quests, int pieces) {
        int base = HomesteadConst.BP_BASE;
        return pieces >= HomesteadConst.TASK_BLUEPRINTS && quests != null
                ? base + quests.board().rewardSetBonusBp()
                : base;
    }

    /**
     * 任务装备提供的加成(整数基点):品质倍率 × (10 + 3×强化)/10,与主线同一口径。
     * 任务装备不进主线穿戴列表,所以战力/套装/磨损都不受影响。
     */
    public static int[] taskBonus(HomesteadContent content, List<HomesteadBonus.WornGear> taskGear) {
        int speed = 0;
        int damage = 0;
        if (content == null || taskGear == null) {
            return new int[]{0, 0};
        }
        for (HomesteadBonus.WornGear worn : taskGear) {
            EquipmentDef def = worn == null ? null : content.gear(worn.code());
            if (def == null) {
                continue;
            }
            int enhance = Math.max(0, Math.min(worn.enhance(), content.maxEnhance()));
            int qualityBp = HomesteadBonus.qualityBp(content, worn.quality());
            for (EquipmentDef.EffectDef effect : def.effects()) {
                long byQuality = (long) Math.max(0, effect.bp()) * qualityBp / HomesteadConst.BP_BASE;
                int value = (int) (byQuality * (10 + 3L * enhance) / 10);
                if (EffectKind.TASK_SPEED.equals(effect.kind())) {
                    speed += value;
                } else if (EffectKind.TASK_DAMAGE.equals(effect.kind())) {
                    damage += value;
                }
            }
        }
        return new int[]{speed, damage};
    }

    /**
     * 访客赠礼:按 (userId, 日期) 确定性给 1–3 件材料,同一天重复读结果一致。
     * 返回 物品编码 → 份数(去重后按池顺序)。
     */
    public static Map<String, Long> visitorGift(QuestDef.Visitor visitor, long userId, long epochDay) {
        Map<String, Long> out = new LinkedHashMap<>();
        if (visitor == null || visitor.pool().isEmpty()) {
            return out;
        }
        long seed = HomesteadEngine.mix64(userId ^ epochDay * GOLDEN);
        int count = visitor.min() + (int) ((seed >>> 3) % (visitor.max() - visitor.min() + 1));
        List<String> pool = new ArrayList<>(visitor.pool());
        for (int i = 0; i < count && !pool.isEmpty(); i++) {
            int index = (int) Math.floorMod(HomesteadEngine.mix64(seed ^ (i + 1) * GOLDEN), pool.size());
            String code = pool.remove(index);
            out.merge(code, 1L, Long::sum);
        }
        return out;
    }

    /** 访客赠礼的物品编码列表(界面渲染顺序即池子顺序) */
    public static List<ActionDef.ItemAmount> visitorAmounts(QuestDef.Visitor visitor, long userId, long epochDay) {
        List<ActionDef.ItemAmount> out = new ArrayList<>();
        visitorGift(visitor, userId, epochDay).forEach((code, qty) -> out.add(new ActionDef.ItemAmount(code, qty.intValue())));
        return out;
    }
}
