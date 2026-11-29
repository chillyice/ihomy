package com.ihomy.homestead.content;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.ihomy.homestead.HomesteadConst;

import java.util.List;

/**
 * 任务模式内容(content/homestead/quests.json):任务板规则 + 模板 + 兑换所 + 访客赠礼。
 * <p>
 * 任务内容不落库:板面由 {@code QuestBoard.generate} 按 (userId, boardEpoch, slot) 现算,
 * 数据库只存每格状态(排队/进行中/已完成/冷却)。模板按四类 × 四档写死数量与奖励,
 * 技能与交付物由确定性掷点在合法池里挑,所以同一格重算结果逐字节一致。
 */
public final class QuestDef {

    private QuestDef() {
    }

    /** 三个任务装备格(独立于主线 12 格):槽位与家族一一对应 */
    public static final List<String> TASK_SLOTS = HomesteadConst.TASK_SLOTS;

    public static final String TYPE_DELIVER = "DELIVER";
    public static final String TYPE_PRACTICE = "PRACTICE";
    public static final String TYPE_HUNT = "HUNT";
    public static final String TYPE_REFINE = "REFINE";

    public static final String STATE_IDLE = "IDLE";
    public static final String STATE_QUEUED = "QUEUED";
    public static final String STATE_ACTIVE = "ACTIVE";
    public static final String STATE_COOLDOWN = "COOLDOWN";

    public static final String KIND_GEAR = "GEAR";
    public static final String KIND_ITEM = "ITEM";
    public static final String KIND_PACK = "PACK";
    public static final String KIND_SYNTH = "SYNTH";

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Board(
            @JsonProperty("slots") int slots,
            @JsonProperty("epoch_hours") int epochHours,
            @JsonProperty("parallel_base") int parallelBase,
            @JsonProperty("parallel_desk_level") int parallelDeskLevel,
            @JsonProperty("parallel_desk_slots") int parallelDeskSlots,
            @JsonProperty("cooldown_minutes") int cooldownMinutes,
            @JsonProperty("cooldown_step_bp") int cooldownStepBp,
            @JsonProperty("cooldown_minutes_min") int cooldownMinutesMin,
            @JsonProperty("epic_bp_base") int epicBpBase,
            @JsonProperty("epic_bp_max") int epicBpMax,
            @JsonProperty("refresh_coins") long refreshCoins,
            @JsonProperty("block_costs") List<Integer> blockCosts,
            @JsonProperty("block_max") int blockMax,
            @JsonProperty("reward_set_bonus_bp") int rewardSetBonusBp) {

        public Board {
            slots = slots <= 0 ? 6 : slots;
            epochHours = epochHours <= 0 ? 6 : epochHours;
            parallelBase = parallelBase <= 0 ? 2 : parallelBase;
            parallelDeskLevel = parallelDeskLevel <= 0 ? 5 : parallelDeskLevel;
            parallelDeskSlots = parallelDeskSlots <= 0 ? 3 : parallelDeskSlots;
            cooldownMinutes = cooldownMinutes <= 0 ? 30 : cooldownMinutes;
            cooldownStepBp = cooldownStepBp < 0 ? 0 : cooldownStepBp;
            cooldownMinutesMin = cooldownMinutesMin <= 0 ? 18 : cooldownMinutesMin;
            epicBpBase = epicBpBase < 0 ? 0 : epicBpBase;
            epicBpMax = Math.max(epicBpBase, epicBpMax);
            blockCosts = blockCosts == null ? List.of() : List.copyOf(blockCosts);
            blockMax = blockMax < 0 ? 0 : blockMax;
            rewardSetBonusBp = rewardSetBonusBp < 0 ? 0 : rewardSetBonusBp;
        }

        /** 并行上限:任务台到 5 级升到 3 */
        public int parallel(int deskLevel) {
            return deskLevel >= parallelDeskLevel ? parallelDeskSlots : parallelBase;
        }

        /** 冷却分钟:任务台每级 −4%,下限 18 分钟 */
        public int cooldown(int deskLevel) {
            long factor = HomesteadConst.BP_BASE - (long) cooldownStepBp * Math.max(0, deskLevel);
            long minutes = (long) cooldownMinutes * Math.max(0, factor) / HomesteadConst.BP_BASE;
            return (int) Math.max(cooldownMinutesMin, minutes);
        }

        /** EPIC 任务权重(基点):随任务台等级从 2% 线性抬到 12% */
        public int epicBp(int deskLevel) {
            int level = Math.max(0, Math.min(10, deskLevel));
            return epicBpBase + (epicBpMax - epicBpBase) * level / 10;
        }
    }

    /**
     * 任务模板。只写「这一档要做多久」与「奖励系数」,具体动作、目标次数与铜板
     * 由 {@code QuestBoard} 按玩家当前等级现算(同一档在高等级换到高档动作,目标次数自然变少)。
     * reward_bp 是「奖励 = 目标动作净产出 × 系数」的万分比(1200 = 12%)。
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Template(
            @JsonProperty("code") String code,
            @JsonProperty("type") String type,
            @JsonProperty("rarity") String rarity,
            @JsonProperty("minutes") Integer minutes,
            @JsonProperty("min_level") Integer minLevel,
            @JsonProperty("tokens") Integer tokens,
            @JsonProperty("reward_bp") Integer rewardBp,
            @JsonProperty("materials") List<ActionDef.ItemAmount> materials) {

        public Template {
            minutes = minutes == null || minutes <= 0 ? 30 : minutes;
            minLevel = minLevel == null || minLevel < 1 ? 1 : minLevel;
            tokens = tokens == null || tokens < 0 ? 0 : tokens;
            rewardBp = rewardBp == null || rewardBp < 0 ? 0 : rewardBp;
            materials = materials == null ? List.of() : List.copyOf(materials);
        }
    }

    /**
     * 兑换所条目。tokens 为任务凭证价格;week 为每周限购(0 = 不限)。
     * kind:GEAR(任务装备蓝本)/ ITEM(固定物品)/ PACK(按品质档随机给几件材料)/
     *       SYNTH(消耗背包里 item × qty 合成一件 reward_pool 品质的稀有物)。
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Exchange(
            @JsonProperty("code") String code,
            @JsonProperty("kind") String kind,
            @JsonProperty("item") String item,
            @JsonProperty("qty") Integer qty,
            @JsonProperty("tokens") Integer tokens,
            @JsonProperty("week") Integer week,
            @JsonProperty("materials") Integer materials,
            @JsonProperty("pool") String pool) {

        public Exchange {
            qty = qty == null || qty < 1 ? 1 : qty;
            tokens = tokens == null || tokens < 0 ? 0 : tokens;
            week = week == null || week < 0 ? 0 : week;
            materials = materials == null || materials < 0 ? 0 : materials;
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Visitor(
            @JsonProperty("min") int min,
            @JsonProperty("max") int max,
            @JsonProperty("pool") List<String> pool) {

        public Visitor {
            min = min < 1 ? 1 : min;
            max = max < min ? min : max;
            pool = pool == null ? List.of() : List.copyOf(pool);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record QuestsFile(
            @JsonProperty("board") Board board,
            @JsonProperty("templates") List<Template> templates,
            @JsonProperty("exchange") List<Exchange> exchange,
            @JsonProperty("visitor") Visitor visitor) {

        public QuestsFile {
            templates = templates == null ? List.of() : List.copyOf(templates);
            exchange = exchange == null ? List.of() : List.copyOf(exchange);
        }
    }
}
