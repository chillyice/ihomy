package com.ihomy.homestead.content;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * 套装系列(content/homestead/equipment.json 的 sets)。
 * steps 按穿戴件数从少到多排列,穿够 pieces 件就把该档 effects 全部折进加成(可以叠多档)。
 * <p>
 * 两种判定方式:
 * <ul>
 *   <li>主线家族套(林间/窑火/星霜/行者):members 为空,按蓝本的 set 归属算件数(一件只属于一个家族套);</li>
 *   <li>战斗套(猎风/守夜):members 列出跨家族的蓝本编码,一件可以同时计入家族套与战斗套。</li>
 * </ul>
 * crowned 由玩家档决定(套装加冕),不影响内容本身;加冕后档位从 2/4/6 换成 3/6/9、效果 ×1.5。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record GearSetDef(
        @JsonProperty("code") String code,
        @JsonProperty("name") String name,
        @JsonProperty("name_en") String nameEn,
        @JsonProperty("battle") Boolean battle,
        @JsonProperty("members") List<String> members,
        @JsonProperty("steps") List<SetStep> steps) {

    public GearSetDef {
        steps = steps == null ? List.of() : List.copyOf(steps);
        members = members == null ? List.of() : List.copyOf(members);
        battle = battle != null && battle;
    }

    /** 按蓝本编码判定件数的套装(战斗套);否走蓝本 set 归属 */
    public boolean byMembers() {
        return !members.isEmpty();
    }

    /** 加冕后的档位(2/4/6 → 3/6/9,效果 ×1.5);非加冕原样返回 */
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
            out.add(new SetStep(pieces, boosted));
        }
        return List.copyOf(out);
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SetStep(
            @JsonProperty("pieces") int pieces,
            @JsonProperty("effects") List<EquipmentDef.EffectDef> effects) {

        public SetStep {
            effects = effects == null ? List.of() : List.copyOf(effects);
        }
    }
}
