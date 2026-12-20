package com.ihomy.homestead.core;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.ihomy.homestead.HomesteadConst;
import com.ihomy.homestead.content.AttackType;
import com.ihomy.homestead.content.HomesteadContent;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Persistent combat training. A grant returns only experience that actually fits under the cap. */
public final class HomesteadProfessions {
    public static final List<String> CODES = List.of("VITALITY", "QI", "SPIRIT", "ATTACK", "MELEE", "RANGED", "MAGIC");
    public static final int XP_FACTOR_BP = 4000;
    private static final int MAX_LEVEL = 150;
    // 以十波普通本为基准。后段七维仍按原比例分摊，主修每级约数十趟，低阶单挑不追涨。
    private static final int[] TRAINING_FACTORS = {1, 1, 3, 5, 12, 32, 48, 72, 96};

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Data(Map<String, Integer> levels, Map<String, Integer> xp, Integer hpAdjustment,
                       String migratedSchool, Integer attackAdjustment,
                       Map<String, Map<String, Integer>> allocationDebt) {}

    public record Traits(int hitBp, int speedBp, int blockBp, int controlResistBp, int lifeStealBp,
                         int critBp, int pierceBp, int mpRegenTenths) {}

    private final Map<String, Integer> levels = new LinkedHashMap<>();
    private final Map<String, Integer> xp = new LinkedHashMap<>();
    private final Map<String, Map<String, Integer>> allocationDebt = new LinkedHashMap<>();
    /** 七维场地给的临时等级加成:只影响读出来的有效等级,不写进存档 */
    private Map<String, Integer> levelBonus = Map.of();
    private boolean migrated;
    private int hpAdjustment;
    private String migratedSchool;
    private int attackAdjustment;

    private HomesteadProfessions() {}

    public static HomesteadProfessions fresh() {
        HomesteadProfessions result = new HomesteadProfessions();
        for (String code : CODES) {
            result.levels.put(code, 1);
            result.xp.put(code, 0);
        }
        return result;
    }

    public static HomesteadProfessions migrate(int legacyTopLevel, AttackType weapon) {
        int top = Math.clamp(legacyTopLevel, 1, MAX_LEVEL);
        String school = schoolOf(weapon);
        HomesteadProfessions result = new HomesteadProfessions();
        for (String code : CODES) {
            int level = switch (code) {
                case "VITALITY" -> 2 + (8 * top + 5) / 10;
                case "QI" -> (top + 5) / 10;
                case "SPIRIT" -> Math.max(0, (2 * top + 5) / 10 - 4);
                case "ATTACK" -> (4 * top + 5) / 10;
                default -> ((code.equals(school) ? 6 : 2) * top + 5) / 10;
            };
            result.levels.put(code, level);
            result.xp.put(code, 0);
        }
        // Integer levels alone cannot reproduce 120+8t HP or the old 6+floor(.6t) attack.
        // Keep only the residual, until the corresponding profession earns its next level.
        result.hpAdjustment = (int) (120L + 8L * top - result.maxHp(0));
        result.migratedSchool = school;
        result.attackAdjustment = 6 + 6 * top / 10 - (10 + result.primaryLevel(weapon));
        result.migrated = true;
        return result;
    }

    public static HomesteadProfessions read(String json, ObjectMapper mapper, int legacyTopLevel, AttackType weapon) {
        if (json == null || json.isBlank()) return migrate(legacyTopLevel, weapon);
        Data data;
        try {
            data = mapper.readValue(json, Data.class);
        } catch (JacksonException invalidSave) {
            return migrate(legacyTopLevel, weapon);
        }
        if (data == null || data.levels() == null) return migrate(legacyTopLevel, weapon);
        HomesteadProfessions result = migrate(legacyTopLevel, weapon);
        for (String code : CODES) {
            Integer level = data.levels().get(code);
            if (level != null) result.levels.put(code, Math.clamp(level, 0, MAX_LEVEL));
            Integer experience = data.xp() == null ? null : data.xp().get(code);
            if (experience != null && result.levelOf(code) < MAX_LEVEL) result.xp.put(code, Math.max(0, experience));
        }
        result.migrated = CODES.stream().anyMatch(code -> data.levels().get(code) == null);
        if (data.levels().get("VITALITY") != null) {
            result.hpAdjustment = data.hpAdjustment() == null ? 0 : Math.clamp(data.hpAdjustment(), -4, 4);
        }
        result.migratedSchool = data.migratedSchool();
        result.attackAdjustment = data.attackAdjustment() == null ? 0 : Math.clamp(data.attackAdjustment(), -5, 0);
        if (data.allocationDebt() != null) {
            for (AttackType.Group group : AttackType.Group.values()) {
                var saved = data.allocationDebt().get(group.name());
                if (saved == null) continue;
                var debt = new LinkedHashMap<String, Integer>();
                for (String code : CODES) {
                    if (saved.get(code) != null) debt.put(code, Math.clamp(saved.get(code), -1000, 1000));
                }
                result.allocationDebt.put(group.name(), debt);
            }
        }
        return result;
    }

    public String write(ObjectMapper mapper) {
        return mapper.writeValueAsString(new Data(levels, xp, hpAdjustment, migratedSchool, attackAdjustment, allocationDebt));
    }

    public boolean migrated() { return migrated; }

    /** 挂上七维场地的等级加成(瞬态,不落库);返回自身方便链式调用 */
    public HomesteadProfessions withLevelBonus(Map<String, Integer> bonus) {
        this.levelBonus = bonus == null ? Map.of() : Map.copyOf(bonus);
        return this;
    }

    private int baseLevelOf(String code) {
        Integer level = levels.get(code);
        return level == null ? 0 : level;
    }

    /** 有效等级 = 存档基础等级 + 场地加成;封顶 MAX_LEVEL */
    public int levelOf(String code) {
        int level = baseLevelOf(code);
        Integer extra = levelBonus.get(code);
        return extra == null || extra <= 0 ? level : Math.min(MAX_LEVEL, level + extra);
    }
    public int xpOf(String code) { return xp.get(code); }
    public int xpToNext(String code, HomesteadContent content) {
        // 升级阈值始终按存档基础等级算,场地加成不会白送一整级
        int level = baseLevelOf(code);
        return level >= MAX_LEVEL ? 0 : content.xpForNextLevel(Math.max(1, level));
    }

    /** 武器对应的战斗流派:空手按近战算;技能栏跟着这把武器的攻击方式组走 */
    public static String schoolOf(AttackType weapon) {
        return weapon == null ? "MELEE" : weapon.group.name();
    }

    public int primaryLevel(AttackType weapon) { return levelOf(schoolOf(weapon)); }
    public int baseAttack(AttackType weapon) {
        return 10 + primaryLevel(weapon) + (schoolOf(weapon).equals(migratedSchool) ? attackAdjustment : 0);
    }
    public long maxHp(long gearHp) { return 10L * (10 + levelOf("VITALITY")) + hpAdjustment + gearHp; }
    public long maxMp() { return 10L * (10 + levelOf("SPIRIT")); }

    public int combatLevel() {
        int bestSchool = Math.max(levelOf("MAGIC"), Math.max(levelOf("MELEE"), levelOf("RANGED")));
        int best = Math.max(bestSchool, Math.max(levelOf("QI"), levelOf("ATTACK")));
        return (levelOf("VITALITY") + levelOf("QI") + levelOf("SPIRIT") + levelOf("ATTACK") + bestSchool + 5 * best) / 10;
    }

    public Traits traits() {
        int attackBonus = levelOf("ATTACK") / 40 * 100;
        return new Traits(attackBonus, attackBonus, levelOf("VITALITY") / 40 * 100,
                levelOf("QI") / 20 * 100, levelOf("MELEE") / 30 * 100, levelOf("RANGED") / 50 * 100,
                levelOf("MAGIC") / 50 * 100, levelOf("SPIRIT") / 30);
    }

    /** First grant: Hamilton apportionment, breaking exact ties by the stable display order. */
    public static Map<String, Long> allocate(long total, AttackType weapon) {
        return allocate(total, schoolOf(weapon), new LinkedHashMap<>());
    }

    /** Carry the unpaid hundredths between fights in one school. Even a small fight stays
     *  within one point per profession, and repeated small fights can train off-school skills. */
    private static Map<String, Long> allocate(long total, String school, Map<String, Integer> debt) {
        if (total < 0) throw new IllegalArgumentException("negative profession experience");
        Map<String, Long> shares = new LinkedHashMap<>();
        List<String> priority = new ArrayList<>();
        long remaining = total;
        for (String code : CODES) {
            int percent = switch (code) {
                case "VITALITY", "QI", "SPIRIT" -> 10;
                case "ATTACK" -> 20;
                default -> code.equals(school) ? 40 : 5;
            };
            long tail = total % 100 * percent;
            long share = total / 100 * percent + tail / 100;
            shares.put(code, share);
            int remainder = (int) (tail % 100);
            if (remainder != 0) {
                debt.merge(code, remainder, Integer::sum);
                priority.add(code);
            }
            remaining -= share;
        }
        priority.sort(Comparator.comparingInt((String code) -> debt.get(code)).reversed());
        for (int i = 0; i < remaining; i++) {
            String code = priority.get(i);
            shares.merge(code, 1L, Long::sum);
            debt.merge(code, -100, Integer::sum);
        }
        return shares;
    }

    public Map<String, Long> grant(long actionXp, boolean won, AttackType weapon, HomesteadContent content) {
        return grant(actionXp, won, weapon, content, Map.of());
    }

    /**
     * 按七维场地加成放大对应维度的经验份额(professionXpBp:职业码 → 基点)。
     * 放大后再 credit,返回值是实际入账的经验。
     */
    public Map<String, Long> grant(long actionXp, boolean won, AttackType weapon, HomesteadContent content,
                                   Map<String, Integer> professionXpBp) {
        return grant(actionXp, won, weapon, content, professionXpBp, 1);
    }

    /** 预览沿用同一笔分摊余数，在副本上试算，不提前消耗实际战斗的经验或余数。 */
    public Map<String, Long> preview(long actionXp, AttackType weapon, HomesteadContent content,
                                     Map<String, Integer> professionXpBp, int enemyLevel) {
        HomesteadProfessions copy = new HomesteadProfessions();
        copy.levels.putAll(levels);
        copy.xp.putAll(xp);
        String school = schoolOf(weapon);
        copy.allocationDebt.put(school, new LinkedHashMap<>(allocationDebt.getOrDefault(school, Map.of())));
        return copy.grant(actionXp, true, weapon, content, professionXpBp, enemyLevel);
    }

    public boolean fullyTrained() {
        return CODES.stream().allMatch(code -> baseLevelOf(code) >= MAX_LEVEL);
    }

    /** 自身只取存档基础等级，敌方只计已经击败的对手。低级对手和败退都不能套用高阶倍率。 */
    private int trainingFactor(String code, int enemyLevel) {
        int level = Math.min(baseLevelOf(code), enemyLevel);
        if (level >= 140) return 144;
        if (level >= 120) return 128;
        return TRAINING_FACTORS[HomesteadTier.of(level) - 1];
    }

    public Map<String, Long> grant(long actionXp, boolean won, AttackType weapon, HomesteadContent content,
                                   Map<String, Integer> professionXpBp, int enemyLevel) {
        long base = Math.max(0, actionXp);
        int bp = HomesteadConst.BP_BASE;
        int factor = won ? XP_FACTOR_BP : XP_FACTOR_BP * HomesteadConst.BATTLE_LOSS_XP_BP / bp;
        long total = base / bp * factor + base % bp * factor / bp;
        String school = schoolOf(weapon);
        var debt = allocationDebt.computeIfAbsent(school, ignored -> new LinkedHashMap<>());
        Map<String, Long> shares = allocate(total, school, debt);
        shares.replaceAll((code, amount) -> {
            // 单级阈值为 int。先限制在全程可容纳的上界，再乘训练与场地倍率。
            long useful = Math.min(amount, (long) MAX_LEVEL * Integer.MAX_VALUE);
            long trained = won ? useful * trainingFactor(code, enemyLevel) : useful;
            return credit(code, boosted(code, trained, professionXpBp), content);
        });
        return shares;
    }

    private static long boosted(String code, long amount, Map<String, Integer> professionXpBp) {
        if (professionXpBp == null || amount <= 0) {
            return amount;
        }
        Integer extra = professionXpBp.get(code);
        if (extra == null || extra <= 0) {
            return amount;
        }
        int bp = HomesteadConst.BP_BASE + Math.min(extra, HomesteadConst.MAX_XP_BONUS_BP);
        return amount * bp / HomesteadConst.BP_BASE;
    }

    private long credit(String code, long amount, HomesteadContent content) {
        int startLevel = baseLevelOf(code);
        int level = startLevel;
        int value = xpOf(code);
        long remaining = amount;
        while (remaining > 0 && level < MAX_LEVEL) {
            int threshold = content.xpForNextLevel(Math.max(1, level));
            long used = Math.min(remaining, Math.max(0, threshold - value));
            remaining -= used;
            value += (int) used;
            if (value < threshold) break;
            value -= threshold;
            level++;
        }
        if (level != startLevel) {
            if (code.equals("VITALITY")) hpAdjustment = 0;
            if (code.equals(migratedSchool)) {
                migratedSchool = null;
                attackAdjustment = 0;
            }
        }
        levels.put(code, level);
        xp.put(code, level == MAX_LEVEL ? 0 : value);
        return amount - remaining;
    }
}
