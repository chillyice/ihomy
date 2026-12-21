package com.ihomy.homestead.core;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.ihomy.homestead.content.BattleSkillDef;
import com.ihomy.homestead.content.HomesteadContent;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 玩家战斗技能的存档(game_homestead_player.combat_skills):
 * learned 是已经用技能书学会的技能(没学会的技能不能进技能栏、也不会在战斗里施放);
 * slots 保存统一技能栏顺序(最多 5 个,顺序即优先级),levels/xp 是已练出的技能等级与熟练度。
 * 任意流派的主动技能可以混排;被动技能学会后常驻,不占槽位。
 * 未出现在 levels 里的技能按 1 级算;熟练度只由服务端按施放次数累加,满了自动升级(上限 battleMaxLevel)。
 */
public final class HomesteadCombatBook {

    /** 技能栏槽位数 */
    public static final int MAX_SLOTS = 5;

    /** 三个武器流派决定学习门槛和掉书范围 */
    public static final List<String> SCHOOLS = List.of(
            BattleSkillDef.SCHOOL_MELEE, BattleSkillDef.SCHOOL_RANGED, BattleSkillDef.SCHOOL_MAGIC);

    /** 与各武器流派共享的技能书 */
    public static final List<String> SHARED = List.of(
            BattleSkillDef.SCHOOL_DEFENSE, BattleSkillDef.SCHOOL_COMMON);

    /** 被动技能:学会后常驻,不占技能栏 */
    public static final String PASSIVE = BattleSkillDef.SCHOOL_PASSIVE;

    /** 旧存档的三个战斗生活技能名迁移到武器流派:狩猎=远程、守夜=防御、驱邪=道法 */
    public static String migrateSchool(String school) {
        if (school == null) return null;
        return switch (school) {
            case BattleSkillDef.LEGACY_HUNT -> BattleSkillDef.SCHOOL_RANGED;
            case BattleSkillDef.LEGACY_WARD -> BattleSkillDef.SCHOOL_DEFENSE;
            case BattleSkillDef.LEGACY_EXORCISE -> BattleSkillDef.SCHOOL_MAGIC;
            default -> school;
        };
    }

    public static boolean canSlot(BattleSkillDef def) {
        return def != null && (SCHOOLS.contains(def.school()) || SHARED.contains(def.school()))
                && !BattleSkillDef.TYPE_PASSIVE.equals(def.type());
    }

    /** 新档只写 ALL。旧档按保存顺序读取每栏，重复技能保留第一次的触发条件。 */
    public static List<String> storedBars(Map<String, ?> bars) {
        if (bars.containsKey("ALL")) return List.of("ALL");
        return bars.keySet().stream().filter(key -> SCHOOLS.contains(migrateSchool(key))
                || BattleSkillDef.LEGACY_WARD.equals(key)).toList();
    }

    public record Trigger(String kind, @JsonProperty("value_bp") Integer valueBp) {
        public static final Trigger ALWAYS = new Trigger("ALWAYS", null);

        public boolean valid() {
            if (kind == null) return false;
            return switch (kind) {
                case "SELF_HP_BELOW", "SELF_MP_BELOW" -> valueBp != null && valueBp >= 100 && valueBp <= 9900;
                case "ALWAYS", "ON_CONTROL", "FOE_BOSS", "FOE_GROUP", "FOE_SINGLE" -> valueBp == null;
                default -> false;
            };
        }

        public boolean holds(long hp, long hpMax, long mp, long mpMax, boolean controlled, boolean boss) {
            return switch (kind) {
                case "SELF_HP_BELOW" -> hp * 10000 < hpMax * valueBp;
                case "SELF_MP_BELOW" -> mp * 10000 < mpMax * valueBp;
                case "ON_CONTROL" -> controlled;
                case "FOE_BOSS" -> boss;
                default -> true;
            };
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Data(@JsonProperty("slots") Map<String, List<String>> slots,
                       @JsonProperty("levels") Map<String, Integer> levels,
                       @JsonProperty("xp") Map<String, Integer> xp,
                       @JsonProperty("learned") List<String> learned,
                       @JsonProperty("triggers") Map<String, List<Trigger>> triggers,
                       @JsonProperty("levelCap") Integer levelCap) {
        public Data(Map<String,List<String>> slots, Map<String,Integer> levels, Map<String,Integer> xp,
                    List<String> learned, Map<String,List<Trigger>> triggers) {
            this(slots, levels, xp, learned, triggers, BattleSkillDef.MAX_LEVEL);
        }
        public Data(Map<String,List<String>> slots, Map<String,Integer> levels, Map<String,Integer> xp, List<String> learned) {
            this(slots, levels, xp, learned, Map.of());
        }
    }

    private final Map<String, Trigger> bar = new LinkedHashMap<>();
    private final Map<String, Integer> levels = new LinkedHashMap<>();
    private final Map<String, Integer> xp = new LinkedHashMap<>();
    private final java.util.LinkedHashSet<String> learned = new java.util.LinkedHashSet<>();
    /** 老存档(没有 learned 字段):读过之后再按当前流派等级把原本能用的技能补进已习得 */
    private boolean legacy;
    /** 本次请求刚升过级的技能(前端弹提示;不落库) */
    private final List<String> levelUps = new ArrayList<>();

    public static HomesteadCombatBook empty() {
        return new HomesteadCombatBook();
    }

    /** 读存档;格式坏掉时退回空档(技能栏走默认顺序、等级全 1 级),不阻断游戏 */
    public static HomesteadCombatBook read(String json, ObjectMapper mapper) {
        return read(json, mapper, false);
    }

    /**
     * 读存档。空档默认就是全新档:一门技能都不预置,必须靠技能书学会后才能用。
     * legacyWhenEmpty 只给「技能书上线前就已经打过战斗」的老存档用,按流派等级补记当时能用的技能。
     */
    public static HomesteadCombatBook read(String json, ObjectMapper mapper, boolean legacyWhenEmpty) {
        HomesteadCombatBook book = new HomesteadCombatBook();
        if (json == null || json.isBlank()) {
            book.legacy = legacyWhenEmpty;
            return book;
        }
        try {
            Data data = mapper.readValue(json, Data.class);
            if (data == null) {
                book.legacy = true;
                return book;
            }
            if (data.slots() != null) {
                for (String key : storedBars(data.slots())) {
                    List<String> codes = data.slots().get(key);
                    if (codes == null) continue;
                    List<Trigger> conditions = data.triggers() == null ? null : data.triggers().get(key);
                    for (int i = 0; i < codes.size(); i++) {
                        String code = codes.get(i);
                        if (code == null || code.isBlank()) continue;
                        if (data.learned() == null) book.learn(code);
                        book.bar.putIfAbsent(code, conditionAt(conditions, i, code));
                    }
                }
            }
            if (data.levels() != null) {
                data.levels().forEach((code, level) -> {
                    if (level != null) book.levels.put(code, Math.clamp(level, 1, BattleSkillDef.MAX_LEVEL));
                });
            }
            if (data.xp() != null) {
                data.xp().forEach((code, value) -> {
                    if (value != null) book.xp.put(code, Math.max(0, value));
                });
            }
            if (data.levelCap() == null) book.migrateTenLevels();
            if (data.learned() == null) {
                book.legacy = true;
            } else {
                data.learned().forEach(code -> {
                    if (code != null && !code.isBlank()) book.learned.add(code);
                });
            }
        } catch (RuntimeException ex) {
            book.legacy = true;
            return book;
        }
        return book;
    }

    /** 旧档按已完成等级和本级进度换算，向上取整避免降低已有倍率。 */
    private void migrateTenLevels() {
        int[] oldCosts = {3, 5, 8, 12, 16, 21, 27, 34, 42};
        var codes = new java.util.HashSet<>(levels.keySet());
        codes.addAll(xp.keySet());
        for (String code : codes) {
            int done = Math.min(levelOf(code) - 1, oldCosts.length);
            double progress = done == oldCosts.length ? done
                    : done + Math.min(1.0, xpOf(code) / (double) oldCosts[done]);
            levels.put(code, 1 + (int) Math.ceil(progress * (BattleSkillDef.MAX_LEVEL - 1) / oldCosts.length));
            xp.remove(code);
        }
    }

    public String write(ObjectMapper mapper) {
        return mapper.writeValueAsString(new Data(
                Map.of("ALL", List.copyOf(bar.keySet())), levels, xp, List.copyOf(learned),
                Map.of("ALL", List.copyOf(bar.values()))));
    }

    /**
     * 老存档迁移:技能书上线前,技能按「流派等级达到 req_level」自动可用,默认栏就是当时能用的那批。
     * 把它们(以及已经练出等级的、写在技能栏里的)全部记为已习得,迁移后下次保存即写进 learned。
     */
    public void materialize(HomesteadContent content, java.util.function.ToIntFunction<String> schoolLevel) {
        if (!legacy) {
            return;
        }
        legacy = false;
        for (String school : SCHOOLS) {
            int level = schoolLevel.applyAsInt(school);
            for (String code : defaultSlots(school, content, level)) {
                learned.add(code);
            }
        }
        learned.addAll(levels.keySet());
        learned.addAll(xp.keySet());
    }

    public boolean learned(String code) {
        return code != null && learned.contains(code);
    }

    /** 记一次学习(技能书已在调用方扣掉) */
    public boolean learn(String code) {
        return code != null && learned.add(code);
    }

    /** 已习得的技能编码(存档写回与前端面板用) */
    public List<String> learnedCodes() {
        return List.copyOf(learned);
    }

    /** 技能书物品编码:BOOK_<技能编码>(items.json 里必须是 BOOK 分类) */
    public static String bookCode(String skill) {
        return "BOOK_" + skill;
    }

    public int levelOf(String code) {
        return levels.getOrDefault(code, 1);
    }

    public int xpOf(String code) {
        return xp.getOrDefault(code, 0);
    }

    /** 显式编排优先；恢复默认时按习得顺序选前五个符合门槛的主动技能。 */
    public List<String> slotsOf(HomesteadContent content, java.util.function.Predicate<BattleSkillDef> unlocked) {
        var codes = bar.isEmpty() ? learned : bar.keySet();
        return codes.stream().filter(this::learned).map(content::battleSkill)
                .filter(HomesteadCombatBook::canSlot).filter(unlocked)
                .limit(MAX_SLOTS).map(BattleSkillDef::code).toList();
    }

    public static List<String> defaultSlots(String school, HomesteadContent content, int schoolLevel) {
        // 仅用于恢复技能书机制上线之前的已习得技能。
        List<String> out = new ArrayList<>();
        List<BattleSkillDef> pool = content.battleSkillsOf(school);
        // 本流派专属先占前两格(玩家最想看到的自己的招牌技),再补防御与通用技能
        int own = 0;
        for (BattleSkillDef def : pool) {
            if (out.size() >= MAX_SLOTS || own >= 2) {
                break;
            }
            if (!school.equals(def.school()) || def.reqLevel() > schoolLevel) {
                continue;
            }
            out.add(def.code());
            own++;
        }
        for (BattleSkillDef def : pool) {
            if (out.size() >= MAX_SLOTS) {
                break;
            }
            if (!SHARED.contains(def.school()) || def.reqLevel() > schoolLevel) {
                continue;
            }
            out.add(def.code());
        }
        return out;
    }

    public Trigger triggerOf(String skill) {
        return bar.getOrDefault(skill, Trigger.ALWAYS);
    }

    private static Trigger conditionAt(List<Trigger> values, int index, String code) {
        Trigger trigger = values != null && index < values.size() ? values.get(index) : null;
        return trigger != null && trigger.valid() && (!"ON_CONTROL".equals(trigger.kind()) || "COMMON_CLEANSE".equals(code))
                ? trigger : Trigger.ALWAYS;
    }

    public void setBar(List<String> codes, List<Trigger> conditions) {
        bar.clear();
        for (int i = 0; i < codes.size() && bar.size() < MAX_SLOTS; i++) {
            bar.putIfAbsent(codes.get(i), conditionAt(conditions, i, codes.get(i)));
        }
    }

    public static final int BOOK_XP = 240;
    public static final int CASTS_PER_XP = 10;

    public int remainingXp(String code, HomesteadContent content) {
        int need = 0;
        for (int i = levelOf(code); i < content.battleMaxLevel(); i++) need += content.battleXpForNextLevel(i);
        return Math.max(0, need - xpOf(code));
    }

    /** Only completed casts count. Keep the fractional remainder even when a fight ends early. */
    public void practice(Map<String,Integer> casts, HomesteadContent content,
                         Map<String,Integer> remainders, Map<String,Long> earned) {
        casts.forEach((code,count) -> {
            if (!learned(code) || count <= 0 || levelOf(code) >= content.battleMaxLevel()) return;
            int total = remainders.getOrDefault(code,0) + count;
            int points = total / CASTS_PER_XP;
            if (points > 0) {
                if (levelOf(code) + points >= content.battleMaxLevel())
                    points = Math.min(points, remainingXp(code, content));
                grant(Map.of(code,points), content);
                earned.merge(code,(long) points,Long::sum);
            }
            if (levelOf(code) >= content.battleMaxLevel() || total % CASTS_PER_XP == 0) remainders.remove(code);
            else remainders.put(code,total % CASTS_PER_XP);
        });
    }

    /** Grant proficiency points, carrying surplus through levels up to the configured cap. */
    public void grant(Map<String, Integer> casts, HomesteadContent content) {
        if (casts == null || casts.isEmpty()) {
            return;
        }
        int max = content.battleMaxLevel();
        for (Map.Entry<String, Integer> entry : casts.entrySet()) {
            String code = entry.getKey();
            int count = entry.getValue() == null ? 0 : entry.getValue();
            if (count <= 0 || content.battleSkill(code) == null) {
                continue;
            }
            int level = levelOf(code);
            int value = xpOf(code) + count;
            while (level < max) {
                int need = content.battleXpForNextLevel(level);
                if (need <= 0 || value < need) {
                    break;
                }
                value -= need;
                level++;
                if (!levelUps.contains(code)) {
                    levelUps.add(code);
                }
            }
            if (level >= max) value = 0;
            levels.put(code, level);
            xp.put(code, value);
        }
    }

    /** 取出本次请求的升级列表并清空 */
    public List<String> takeLevelUps() {
        List<String> out = List.copyOf(levelUps);
        levelUps.clear();
        return out;
    }
}
