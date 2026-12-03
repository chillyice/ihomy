package com.ihomy.homestead.content;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 套装系列(content/homestead/equipment.json 的 sets)。
 * steps 按穿戴件数从少到多排列,穿够 pieces 件就把该档 effects + stats 全部折进加成(可以叠多档)。
 * <p>
 * 成员判定四种:
 * <ul>
 *   <li>MEMBERS:members 列出蓝本编码(旧战斗套),一件可同时计入多个套;</li>
 *   <li>SCHOOL:按蓝本 school 判定(近战/远程/法术套),武器按 attack_type 的组归入;</li>
 *   <li>SLOTS:按穿戴家族判定(护具套/首饰套),跨流派混搭也能成套;</li>
 *   <li>SET:按蓝本的 set 字段判定(旧家族套,已下线,只用于读旧内容)。</li>
 * </ul>
 * crowned 由玩家档决定(套装加冕),不影响内容本身;加冕后档位 3/6/9、效果与属性 ×1.5。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record GearSetDef(
        @JsonProperty("code") String code,
        @JsonProperty("name") String name,
        @JsonProperty("name_en") String nameEn,
        @JsonProperty("battle") Boolean battle,
        @JsonProperty("match") String match,
        @JsonProperty("school") String school,
        @JsonProperty("slots") List<String> slots,
        @JsonProperty("members") List<String> members,
        @JsonProperty("steps") List<SetStep> steps) {

    public static final String MATCH_SET = "SET";
    public static final String MATCH_MEMBERS = "MEMBERS";
    public static final String MATCH_SCHOOL = "SCHOOL";
    public static final String MATCH_SLOTS = "SLOTS";

    public GearSetDef {
        steps = steps == null ? List.of() : List.copyOf(steps);
        members = members == null ? List.of() : List.copyOf(members);
        slots = slots == null ? List.of() : List.copyOf(slots);
        battle = battle != null && battle;
        school = school == null || school.isBlank() ? null : school.trim().toUpperCase(Locale.ROOT);
        match = normalizeMatch(match, members, school, slots);
    }

    private static String normalizeMatch(String raw, List<String> members, String school, List<String> slots) {
        if (raw != null && !raw.isBlank()) {
            String key = raw.trim().toUpperCase(Locale.ROOT);
            if (MATCH_MEMBERS.equals(key) || MATCH_SCHOOL.equals(key) || MATCH_SLOTS.equals(key) || MATCH_SET.equals(key)) {
                return key;
            }
        }
        if (!members.isEmpty()) return MATCH_MEMBERS;
        if (school != null) return MATCH_SCHOOL;
        if (!slots.isEmpty()) return MATCH_SLOTS;
        return MATCH_SET;
    }

    public boolean byMembers() {
        return MATCH_MEMBERS.equals(match);
    }

    public boolean bySchool() {
        return MATCH_SCHOOL.equals(match);
    }

    public boolean bySlots() {
        return MATCH_SLOTS.equals(match);
    }

    /** 加冕后的档位(3/6/9,效果与属性 ×1.5);非加冕原样返回 */
    public List<SetStep> crownedSteps() {
        List<SetStep> out = new java.util.ArrayList<>(steps.size());
        int[] thresholds = {3, 6, 9};
        for (int i = 0; i < steps.size(); i++) {
            SetStep step = steps.get(i);
            int pieces = i < thresholds.length ? thresholds[i] : step.pieces();
            List<EquipmentDef.EffectDef> boosted = new java.util.ArrayList<>(step.effects().size());
            for (EquipmentDef.EffectDef effect : step.effects()) {
                boosted.add(new EquipmentDef.EffectDef(effect.kind(), effect.target(),
                        effect.bp() * 3 / 2, effect.hours() * 3 / 2));
            }
            Map<String, Integer> stats = new LinkedHashMap<>();
            step.stats().forEach((key, value) -> stats.put(key, value * 3 / 2));
            out.add(new SetStep(pieces, boosted, stats));
        }
        return List.copyOf(out);
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SetStep(
            @JsonProperty("pieces") int pieces,
            @JsonProperty("effects") List<EquipmentDef.EffectDef> effects,
            @JsonProperty("stats") Map<String, Integer> stats) {

        public SetStep {
            effects = effects == null ? List.of() : List.copyOf(effects);
            stats = stats == null ? Map.of() : Map.copyOf(stats);
        }

        public SetStep(int pieces, List<EquipmentDef.EffectDef> effects) {
            this(pieces, effects, Map.of());
        }
    }
}
