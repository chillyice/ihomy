package com.ihomy.garden.content;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * 成就墙与常客里程碑(content/achievements.json,玩法稿 §15.4 / §4.4)。
 *
 * <p>成就码与 oneTime 的 18 个一次性奖励**同一批码**:成就只记账(获得日期靠 garden_log 的 ACHIEVE
 * 标记行,清理豁免),技能点仍走既有 18 点,不重复发。里程碑只给物不给点、断签不清零。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AchievementFile(
        @JsonProperty("achievements") List<Achievement> achievements,
        @JsonProperty("milestones") List<Milestone> milestones) {

    /** 一条成就:code 必须能在 oneTime 里判定 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Achievement(
            @JsonProperty("code") String code,
            @JsonProperty("group") String group,
            @JsonProperty("name") String name,
            @JsonProperty("target") String target) {
    }

    /** 常客里程碑:累计照料天数达标;奖励只给物 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Milestone(
            @JsonProperty("code") String code,
            @JsonProperty("days") int days,
            @JsonProperty("name") String name,
            @JsonProperty("reward_text") String rewardText,
            @JsonProperty("reward") Reward reward) {
    }

    /** 奖励:SEED(crop)发一包种子;ORNAMENT(item/name)发一件摆设 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Reward(
            @JsonProperty("kind") String kind,
            @JsonProperty("crop") String crop,
            @JsonProperty("item") String item,
            @JsonProperty("name") String name) {
    }

    public Milestone milestone(String code) {
        if (milestones == null || code == null) {
            return null;
        }
        return milestones.stream().filter(m -> code.equals(m.code())).findFirst().orElse(null);
    }
}
