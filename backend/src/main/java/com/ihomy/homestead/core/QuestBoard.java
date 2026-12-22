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
import java.time.temporal.IsoFields;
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
     * targetCode 对 HUNT 是地图码(HUNT_1…),其余类型是技能码。
     */
    public record Quest(String code,
                        String type,
                        String rarity,
                        String targetCode,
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
        return spawnEpochOf(date, hour, board.spawnHours());
    }

    public static long spawnEpochOf(LocalDate date, int hour, int hours) {
        int rounds = Math.max(1, 24 / hours);
        int part = Math.max(0, Math.min(rounds - 1, hour / hours));
        return date.toEpochDay() * rounds + part;
    }

    /**
     * 单条任务刷新一次的铜板成本:refresh_coins × 2^nonce(逐次翻倍)。
     * nonce 是这条任务已经刷新过的次数,所以第一次刷新是基础价,之后每刷一次翻一倍。
     */
    public static long refreshCost(QuestDef.Board board, int nonce) {
        int times = Math.clamp(nonce, 0, 4);
        return (long) board.refreshCoins() << times;
    }

    public static List<ActionDef.ItemAmount> questRewards(QuestBoard.Quest quest) {
        int crystals = switch (quest.rarity()) {
            case QuestBoard.RARITY_RARE -> 1;
            case QuestBoard.RARITY_EPIC -> 2;
            case null, default -> 0;
        };
        if (crystals == 0) return quest.materials();
        var rewards = new ArrayList<>(quest.materials());
        rewards.add(ActionDef.ItemAmount.of(QuestDef.TASK_CRYSTAL, crystals));
        return rewards;
    }

    /** 兑换所奖池:某一稀有档的稀有特产(排除无卖价的碎片,避免换出碎片) */
    public static List<ItemDef> questPool(HomesteadContent content, String rarity) {
        if ("COMMON".equals(rarity) || "FINE".equals(rarity)) {
            boolean fine = "FINE".equals(rarity);
            return content.items().stream().filter(i -> ItemDef.CAT_MATERIAL.equals(i.category()) && i.sellPrice() > 0)
                    .filter(i -> fine ? content.tierOfItem(i.code()) == 3 : content.tierOfItem(i.code()) == 1).toList();
        }
        List<ItemDef> pool = new ArrayList<>();
        for (ItemDef item : content.items()) {
            if (!ItemDef.CAT_RARE.equals(item.category())) {
                continue;
            }
            if (rarity != null && !rarity.equals(item.rarity())) {
                continue;
            }
            if (item.sellPrice() <= 0) {
                continue;
            }
            pool.add(item);
        }
        return pool;
    }

    /** ISO 周键(如 2026-W48):跨年那一周按 ISO 口径,周限购不会因跨年多给一次 */
    public static String weekKey(LocalDate date) {
        int week = date.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR);
        int year = date.get(IsoFields.WEEK_BASED_YEAR);
        return year + "-W" + (week < 10 ? "0" : "") + week;
    }

    public static long claimCoins(Quest quest, int rewardBp) {
        return Math.max(1L, quest.coins() * rewardBp / HomesteadConst.BP_BASE);
    }

    /** Stock is spent in the displayed order, stopping as soon as the order is filled. */
    public static Map<String, Long> deliverySpend(List<String> alternatives, int target,
                                                   java.util.function.ToLongFunction<String> stock) {
        Map<String, Long> spend = new LinkedHashMap<>();
        long remaining = target;
        for (String item : alternatives) {
            if (remaining <= 0) break;
            long take = Math.min(remaining, stock.applyAsLong(item));
            if (take > 0) {
                spend.put(item, take);
                remaining -= take;
            }
        }
        return spend;
    }

    /** Same weekly draw for the same account, offer and purchase count. */
    public static Map<String, Long> openPack(QuestDef.Exchange def, List<ItemDef> pool,
                                              long userId, int used, String week) {
        var gained = new LinkedHashMap<String, Long>();
        gained.put(QuestDef.TASK_CRYSTAL, QuestBoard.RARITY_RARE.equals(def.pool()) ? 2L : 1L);
        long seed = HomesteadEngine.mix64(userId ^ def.code().hashCode()
                ^ (long) (used + 1) * GOLDEN ^ week.hashCode());
        for (int i = 0; i < def.materials(); i++) {
            String pick = pool.get((int) Math.floorMod(HomesteadEngine.mix64(seed ^ (i + 1) * 31L),
                    pool.size())).code();
            gained.merge(pick, 1L, Long::sum);
        }
        return gained;
    }

    public record Gift(long coins, int tokens, String item, int crystals) {}

    /** Rolls against a stable content pool so replaying a gift sequence yields the same receipt. */
    public static Gift gift(long userId, long sequence, List<String> pool) {
        long seed = HomesteadEngine.mix64(userId ^ sequence ^ GOLDEN);
        return new Gift(3 + (seed >>> 1) % 8, 1 + (int) ((seed >>> 12) % 3),
                pool.get((int) ((seed >>> 20) % pool.size())), 1 + (int) ((seed >>> 35) % 2));
    }

    /** Draw from a fixed skill family and fall back to practice at a reachable template level. */
    public static Quest generate(HomesteadContent content, QuestDef.QuestsFile quests,
                                 long userId, long epoch, int slot, int nonce,
                                 QuestAccess access, int deskLevel) {
        return generate(content, quests, userId, epoch, slot, nonce, access, Set.of(), false, deskLevel);
    }

    /** 旧调用兼容:不再按单条任务挂屏蔽牌,统一走全局屏蔽槽。 */
    public static Quest generate(HomesteadContent content, QuestDef.QuestsFile quests,
                                 long userId, long epoch, int slot, int nonce,
                                 QuestAccess access, boolean blocked, int deskLevel) {
        String blockedCode = null;
        return generate(content, quests, userId, epoch, slot, nonce, access, Set.of(), false, deskLevel);
    }

    /** 旧调用兼容:blockedCode 若为技能码则按技能屏蔽,否则忽略。 */
    public static Quest generate(HomesteadContent content, QuestDef.QuestsFile quests,
                                 long userId, long epoch, int slot, int nonce, QuestAccess access,
                                 boolean blocked, int deskLevel, String blockedCode) {
        return generate(content, quests, userId, epoch, slot, nonce, access,
                blocked && blockedCode != null ? Set.of(blockedCode) : Set.of(), false, deskLevel);
    }

    /**
     * 全局屏蔽槽过滤:blockedSkills 里的技能不会出现在任何委托里;blockCombat 为真时不生成讨伐单。
     * 屏蔽只影响后续生成,不改已经接取的任务快照。
     */
    public static Quest generate(HomesteadContent content, QuestDef.QuestsFile quests,
                                 long userId, long epoch, int slot, int nonce, QuestAccess access,
                                 Set<String> blockedSkills, boolean blockCombat, int deskLevel) {
        if (quests == null) return null;
        Set<String> blocked = blockedSkills == null ? Set.of() : blockedSkills;
        long seed = HomesteadEngine.mix64(userId ^ epoch ^ (slot * GOLDEN) ^ ((long) nonce * 0xD6E8FEB86659FD93L));
        String rarity = rarityOf(seed, quests.board().epicBp(deskLevel));
        String rolled = typeOf(seed);
        if (QuestDef.TYPE_HUNT.equals(rolled)) {
            if (!blockCombat) {
                Quest hunt = huntQuest(content, quests, access, seed, rarity);
                if (hunt != null) return hunt;
            }
            rolled = QuestDef.TYPE_PRACTICE;
        }
        // 当前配装打不过任何目标时，用同一种子生成修习单，避免委托空格或刷新失败。
        String type = QuestDef.TYPE_HUNT.equals(rolled) ? QuestDef.TYPE_PRACTICE : rolled;
        var family = content.skills().stream()
                .filter(s -> content.activeSkill(s.code()))
                .filter(s -> matchesType(s, type))
                .filter(s -> !blocked.contains(s.code()))
                .toList();
        if (family.isEmpty()) return null;
        int start = (int)((seed >>> 40) % family.size());
        var rarities = List.of(RARITY_COMMON, RARITY_FINE, RARITY_RARE, RARITY_EPIC);
        for (int rank = rarities.indexOf(rarity); rank >= 0; rank--) {
            String grade = rarities.get(rank);
            var template = pickTemplate(quests, type, grade);
            if (template == null) continue;
            if (QuestDef.TYPE_DELIVER.equals(type) && content.production() != null && (seed >>> 52) % 3 == 0) {
                var recipes = access.supplyRecipes(content, template.minLevel(), null).stream()
                        .filter(recipe -> !blocked.contains(recipe.skill()))
                        .toList();
                if (!recipes.isEmpty()) {
                    ActionDef recipe = recipes.get((int) ((seed >>> 20) % recipes.size()));
                    String item = recipe.yields().getFirst().item();
                    int tier = content.production().deliveryGroup(item).tier();
                    int target = Math.clamp((template.minutes() + 4L) / 5, 1, DELIVER_MAX_QTY);
                    return new Quest(template.code(), type, grade, recipe.skill(), recipe.code(), item,
                            target, 0, template.minutes(), (long) target * tier, template.tokens(), template.materials());
                }
            }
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

    /** 讨伐委托:按七维和配装挑选能打赢的目标(三次模拟胜两场)。 */
    private static Quest huntQuest(HomesteadContent content, QuestDef.QuestsFile quests, QuestAccess access,
                                   long seed, String rarity) {
        var rarities = List.of(RARITY_COMMON, RARITY_FINE, RARITY_RARE, RARITY_EPIC);
        for (int rank = rarities.indexOf(rarity); rank >= 0; rank--) {
            var template = pickTemplate(quests, QuestDef.TYPE_HUNT, rarities.get(rank));
            if (template == null) continue;
            var maps = access.huntMaps(content);
            if (maps.isEmpty()) continue;
            int start = (int) ((seed >>> 44) % maps.size());
            for (int i = 0; i < maps.size(); i++) {
                var map = maps.get((start + i) % maps.size());
                var monsters = access.huntMonsters(content, map);
                if (monsters.isEmpty()) continue;
                return huntTaskFor(content, access, template, monsters, map, seed);
            }
        }
        return null;
    }

    private static Quest huntTaskFor(HomesteadContent content, QuestAccess access, QuestDef.Template template,
                                     List<ActionDef> monsters, HomesteadDungeon.Region map, long seed) {
        ActionDef monster = monsters.get((int) ((seed >>> 20) % monsters.size()));
        int count = targetOf(monster, template.minutes());
        boolean boss = map.boss().equals(monster.code());
        int hits = boss ? 1 : count;
        long net = netValue(content, monster);
        int target = Math.clamp((long) hits * access.expectedDamage(monster), 1, Integer.MAX_VALUE);
        long coins = rewardCoins(hits, net, template);
        return new Quest(template.code(), template.type(), template.rarity(), map.code(), monster.code(), null,
                target, hits, template.minutes(), coins, template.tokens(), List.of());
    }

    private static boolean matchesType(SkillDef skill, String type) {
        if (SkillDef.KIND_SERVICE.equals(skill.kind())) return false;
        return switch (type) {
            case QuestDef.TYPE_HUNT -> false; // 讨伐走地图,不再按技能家族出
            case QuestDef.TYPE_REFINE -> SkillDef.KIND_REFINE.equals(skill.kind());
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
            // 采集产量是区间,估值按均值
            gross += (long) Math.round((yield.qty() + yield.maxQty()) / 2.0) * content.sellPrice(yield.item());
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

    /** 任务装备汇总:当前任务工作速度 / 工作经验 / 讨伐伤害(均为整数基点)。 */
    public record TaskBonus(int workSpeedBp, int workXpBp, int damageBp) {}

    /**
     * 同一项工作的多条任务共用一份进度:按任务板显示顺序先补满前一条,溢出的才算给下一条。
     * targets/progresses 按同一顺序给出,返回值每个下标是这一条本次应加的进度。
     */
    public static int[] sequenceProgress(int[] targets, int[] progresses, int credit) {
        int size = targets == null || progresses == null ? 0 : Math.min(targets.length, progresses.length);
        int[] adds = new int[size];
        long remaining = Math.max(0L, credit);
        for (int i = 0; i < size && remaining > 0; i++) {
            int room = Math.max(0, targets[i] - Math.max(0, progresses[i]));
            int add = (int) Math.min(room, remaining);
            adds[i] = add;
            remaining -= add;
        }
        return adds;
    }

    /** 任务装备三件套奖励加成:穿满三格 +5%(只放大铜板与材料,凭证不变) */
    public static int rewardBp(QuestDef.QuestsFile quests, int pieces) {
        int base = HomesteadConst.BP_BASE;
        return pieces >= HomesteadConst.TASK_BLUEPRINTS && quests != null
                ? base + quests.board().rewardSetBonusBp()
                : base;
    }

    /**
     * 任务装备提供的加成(整数基点)，品质与强化同主线口径。
     * 任务装备不进主线穿戴列表,所以战力/套装/磨损都不受影响。
     */
    public static TaskBonus taskBonus(HomesteadContent content, List<HomesteadBonus.WornGear> taskGear) {
        int workSpeed = 0;
        int workXp = 0;
        int damage = 0;
        if (content == null || taskGear == null) {
            return new TaskBonus(0, 0, 0);
        }
        for (HomesteadBonus.WornGear worn : taskGear) {
            EquipmentDef def = worn == null ? null : content.gear(worn.code());
            if (def == null) {
                continue;
            }
            int multiplier = HomesteadBonus.multiplierOf(content, def, worn);
            int qualityBp = HomesteadBonus.qualityBp(content, worn.quality());
            for (EquipmentDef.EffectDef effect : def.effects()) {
                long byQuality = (long) Math.max(0, effect.bp()) * qualityBp / HomesteadConst.BP_BASE;
                int value = (int) (byQuality * multiplier / HomesteadConst.BP_BASE);
                value = (int) ((long) value * HomesteadBonus.Refine.parse(worn.refine()).powerBp() / HomesteadConst.BP_BASE);
                if (EffectKind.TASK_WORK_SPEED.equals(effect.kind())) {
                    workSpeed += value;
                } else if (EffectKind.TASK_WORK_XP.equals(effect.kind())) {
                    workXp += value;
                } else if (EffectKind.TASK_DAMAGE.equals(effect.kind())) {
                    damage += value;
                }
            }
        }
        return new TaskBonus(workSpeed, workXp, damage);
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
        visitorGift(visitor, userId, epochDay).forEach((code, qty) -> out.add(ActionDef.ItemAmount.of(code, qty.intValue())));
        return out;
    }
}
