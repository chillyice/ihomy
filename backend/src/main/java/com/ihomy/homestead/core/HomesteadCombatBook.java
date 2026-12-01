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
 * slots 是各流派的技能栏顺序(最多 5 个,顺序即优先级),levels/xp 是已练出的技能等级与熟练度。
 * 未出现在 levels 里的技能按 1 级算;熟练度只由服务端按施放次数累加,满了自动升级(上限 battleMaxLevel)。
 */
public final class HomesteadCombatBook {

    /** 技能栏槽位数 */
    public static final int MAX_SLOTS = 5;

    /** 三个战斗流派(互相对战动作归属的生活技能) */
    public static final List<String> SCHOOLS = List.of(
            BattleSkillDef.SCHOOL_HUNT, BattleSkillDef.SCHOOL_WARD, BattleSkillDef.SCHOOL_EXORCISE);

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Data(@JsonProperty("slots") Map<String, List<String>> slots,
                       @JsonProperty("levels") Map<String, Integer> levels,
                       @JsonProperty("xp") Map<String, Integer> xp) {}

    private final Map<String, List<String>> slots = new LinkedHashMap<>();
    private final Map<String, Integer> levels = new LinkedHashMap<>();
    private final Map<String, Integer> xp = new LinkedHashMap<>();
    /** 本次请求刚升过级的技能(前端弹提示;不落库) */
    private final List<String> levelUps = new ArrayList<>();

    public static HomesteadCombatBook empty() {
        return new HomesteadCombatBook();
    }

    /** 读存档;格式坏掉时退回空档(技能栏走默认顺序、等级全 1 级),不阻断游戏 */
    public static HomesteadCombatBook read(String json, ObjectMapper mapper) {
        HomesteadCombatBook book = new HomesteadCombatBook();
        if (json == null || json.isBlank()) {
            return book;
        }
        try {
            Data data = mapper.readValue(json, Data.class);
            if (data == null) {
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
        } catch (RuntimeException ex) {
            return new HomesteadCombatBook();
        }
        return book;
    }

    public String write(ObjectMapper mapper) {
        return mapper.writeValueAsString(new Data(slots, levels, xp));
    }

    public int levelOf(String code) {
        return levels.getOrDefault(code, 1);
    }

    public int xpOf(String code) {
        return xp.getOrDefault(code, 0);
    }

    /**
     * 本流派的技能栏:存过就用存的;没存过按「流派专属技能优先、其次通用,只取已解锁」推出默认栏。
     * 关卡技能栏(空列表)等价于回到默认。
     */
    public List<String> slotsOf(String school, HomesteadContent content, int schoolLevel) {
        List<String> saved = slots.get(school);
        if (saved != null && !saved.isEmpty()) {
            return saved;
        }
        return defaultSlots(school, content, schoolLevel);
    }

    public static List<String> defaultSlots(String school, HomesteadContent content, int schoolLevel) {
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
            out.add(def.code());
        }
        return out;
    }

    /** 保存技能栏;空列表=恢复默认顺序 */
    public void setSlots(String school, List<String> codes) {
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
