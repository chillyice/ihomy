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
 * 玩家主动战斗技能的存档(game_homestead_player.combat_skills):
 * learned 是已经用技能书学会的技能(没学会的技能不能进技能栏、也不会在战斗里施放);
 * slots 是各流派的技能栏顺序(最多 5 个,顺序即优先级),levels/xp 是已练出的技能等级与熟练度。
 * 未出现在 levels 里的技能按 1 级算;熟练度只由服务端按施放次数累加,满了自动升级(上限 battleMaxLevel)。
 */
public final class HomesteadCombatBook {

    /** 技能栏槽位数 */
    public static final int MAX_SLOTS = 5;

    /** 三个战斗流派(互相对战动作归属的生活技能) */
    public static final List<String> SCHOOLS = List.of(
            BattleSkillDef.SCHOOL_HUNT, BattleSkillDef.SCHOOL_WARD, BattleSkillDef.SCHOOL_EXORCISE);

    public record Trigger(String kind, @JsonProperty("value_bp") Integer valueBp) {
        public static final Trigger ALWAYS = new Trigger("ALWAYS", null);

        public boolean valid() {
            if (kind == null) return false;
            return switch (kind) {
                case "SELF_HP_BELOW", "SELF_MP_BELOW" -> valueBp != null && valueBp >= 100 && valueBp <= 9900;
                case "ALWAYS", "ON_CONTROL", "FOE_BOSS" -> valueBp == null;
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
                       @JsonProperty("triggers") Map<String, List<Trigger>> triggers) {
        public Data(Map<String,List<String>> slots, Map<String,Integer> levels, Map<String,Integer> xp, List<String> learned) {
            this(slots, levels, xp, learned, Map.of());
        }
    }

    private final Map<String, List<Trigger>> triggers = new LinkedHashMap<>();
    private final Map<String, List<String>> slots = new LinkedHashMap<>();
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
                data.slots().forEach((school, codes) -> {
                    if (codes == null || codes.isEmpty()) {
                        return;
                    }
                    book.slots.put(school, List.copyOf(codes.subList(0, Math.min(MAX_SLOTS, codes.size()))));
                });
            }
            if (data.triggers() != null) data.triggers().forEach((school, saved) -> {
                if (saved == null || !SCHOOLS.contains(school)) return;
                var clean = new ArrayList<Trigger>();
                for (var value : saved.subList(0, Math.min(MAX_SLOTS, saved.size()))) {
                    if (value != null && value.valid()) clean.add(value);
                    else {
                        org.slf4j.LoggerFactory.getLogger(HomesteadCombatBook.class).warn("Invalid saved trigger in {}", school);
                        clean.add(Trigger.ALWAYS);
                    }
                }
                book.triggers.put(school, clean);
            });
            if (data.levels() != null) {
                data.levels().forEach((code, level) -> {
                    if (level != null) book.levels.put(code, Math.max(1, level));
                });
            }
            if (data.xp() != null) {
                data.xp().forEach((code, value) -> {
                    if (value != null) book.xp.put(code, Math.max(0, value));
                });
            }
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

    public String write(ObjectMapper mapper) {
        return mapper.writeValueAsString(new Data(slots, levels, xp, List.copyOf(learned), triggers));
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
        slots.values().forEach(learned::addAll);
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

    /**
     * 本流派的技能栏:存过就用存的;没存过按「流派专属技能优先、其次通用,只取已解锁」推出默认栏。
     * 只会带回已习得的技能(没学过的书不会偷偷出现在栏里);空列表等价于回到默认。
     */
    public List<String> slotsOf(String school, HomesteadContent content, int schoolLevel) {
        List<String> saved = slots.get(school);
        List<String> codes = saved != null && !saved.isEmpty()
                ? saved
                : defaultSlots(school, content, schoolLevel, this::learned);
        List<String> out = new ArrayList<>(codes.size());
        for (String code : codes) {
            if (learned(code)) {
                out.add(code);
            }
        }
        return out;
    }

    public static List<String> defaultSlots(String school, HomesteadContent content, int schoolLevel) {
        return defaultSlots(school, content, schoolLevel, code -> true);
    }

    /** 默认栏:流派专属先占前两格,再补通用;keep 用来只留当前确实可用的技能 */
    private static List<String> defaultSlots(String school, HomesteadContent content, int schoolLevel,
                                             java.util.function.Predicate<String> keep) {
        List<String> out = new ArrayList<>();
        List<BattleSkillDef> pool = content.battleSkillsOf(school);
        // 流派专属先占前两格(玩家最想看到的自己的招牌技),再补通用技能
        int own = 0;
        for (BattleSkillDef def : pool) {
            if (out.size() >= MAX_SLOTS || own >= 2) {
                break;
            }
            if (!school.equals(def.school()) || def.reqLevel() > schoolLevel) {
                continue;
            }
            if (!keep.test(def.code())) {
                continue;
            }
            out.add(def.code());
            own++;
        }
        for (BattleSkillDef def : pool) {
            if (out.size() >= MAX_SLOTS) {
                break;
            }
            if (!BattleSkillDef.SCHOOL_COMMON.equals(def.school()) || def.reqLevel() > schoolLevel) {
                continue;
            }
            if (!keep.test(def.code())) {
                continue;
            }
            out.add(def.code());
        }
        return out;
    }

    /** 保存技能栏;空列表=恢复默认顺序 */
    public Trigger triggerOf(String school, String skill) {
        int index = slots.getOrDefault(school, List.of()).indexOf(skill);
        List<Trigger> values = triggers.getOrDefault(school, List.of());
        return index >= 0 && index < values.size() ? values.get(index) : Trigger.ALWAYS;
    }

    public void setTriggers(String school, List<Trigger> values) {
        if (values != null && !values.isEmpty()) triggers.put(school, List.copyOf(values));
    }

    public void setSlots(String school, List<String> codes) {
        triggers.remove(school);
        if (codes == null || codes.isEmpty()) {
            slots.remove(school);
        } else {
            slots.put(school, List.copyOf(codes.subList(0, Math.min(MAX_SLOTS, codes.size()))));
        }
    }

    /** 按本场施放次数累计熟练度,满了自动升级(会扣掉对应经验,可连升) */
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
