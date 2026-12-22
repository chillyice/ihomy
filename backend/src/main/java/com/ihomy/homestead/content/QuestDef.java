package com.ihomy.homestead.content;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.ihomy.homestead.HomesteadConst;

import java.util.List;

/**
 * 任务模式内容(content/homestead/quests.json):任务板规则 + 模板 + 兑换所 + 访客赠礼。
 * <p>
 * 任务内容不落库:每条任务由 {@code QuestBoard.generate} 按 (userId, spawnEpoch, slot, nonce) 现算,
 * 数据库只存任务列表本身(IDLE 待接 / QUEUED 排队 / ACTIVE 进行中)。模板按四类 × 四档写死数量与奖励,
 * 技能与交付物由确定性掷点在合法池里挑,所以同一条任务重算结果逐字节一致。
 * 任务板每 spawn_hours 小时补一条,列表上限 max_tasks;领取/放弃/删除都直接移出列表。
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
    public static final String TASK_CRYSTAL = "TASK_CRYSTAL";
    public static final String KIND_PACK = "PACK";
    public static final String KIND_SYNTH = "SYNTH";

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Board(
            @JsonProperty("max_tasks") int maxTasks,
            @JsonProperty("max_tasks_max") int maxTasksMax,
            @JsonProperty("max_task_costs") List<Integer> maxTaskCosts,
            @JsonProperty("spawn_hours") int spawnHours,
            @JsonProperty("spawn_steps") List<Integer> spawnSteps,
            @JsonProperty("parallel_base") int parallelBase,
            @JsonProperty("parallel_desk_level") int parallelDeskLevel,
            @JsonProperty("parallel_desk_slots") int parallelDeskSlots,
            @JsonProperty("epic_bp_base") int epicBpBase,
            @JsonProperty("epic_bp_max") int epicBpMax,
            @JsonProperty("refresh_coins") long refreshCoins,
            @JsonProperty("block_costs") List<Integer> blockCosts,
            @JsonProperty("block_skill_slots") int blockSkillSlots,
            @JsonProperty("block_max") int blockMax,
            @JsonProperty("reward_set_bonus_bp") int rewardSetBonusBp) {

        public Board {
            maxTasks = maxTasks <= 0 ? 10 : maxTasks;
            maxTasksMax = maxTasksMax <= 0 ? 50 : Math.max(maxTasks, maxTasksMax);
            maxTaskCosts = maxTaskCosts == null ? List.of() : List.copyOf(maxTaskCosts);
            spawnHours = spawnHours <= 0 || 24 % spawnHours != 0 ? 8 : spawnHours;
            spawnSteps = spawnSteps == null ? List.of(spawnHours) : List.copyOf(spawnSteps);
            parallelBase = parallelBase <= 0 ? 2 : parallelBase;
            parallelDeskLevel = parallelDeskLevel <= 0 ? 5 : parallelDeskLevel;
            parallelDeskSlots = parallelDeskSlots <= 0 ? 3 : parallelDeskSlots;
            epicBpBase = epicBpBase < 0 ? 0 : epicBpBase;
            epicBpMax = Math.max(epicBpBase, epicBpMax);
            refreshCoins = refreshCoins <= 0 ? 200 : refreshCoins;
            blockCosts = blockCosts == null ? List.of() : List.copyOf(blockCosts);
            blockMax = blockMax < 0 ? 0 : blockMax;
            blockSkillSlots = blockSkillSlots <= 0 ? Math.max(0, blockMax - 1) : blockSkillSlots;
            rewardSetBonusBp = rewardSetBonusBp < 0 ? 0 : rewardSetBonusBp;
        }

        /** 任务列表上限:基础 maxTasks + MAX_TASKS 升级级数,封顶 maxTasksMax */
        public int maxTasksFor(int level) {
            return Math.min(maxTasksMax, maxTasks + Math.max(0, level));
        }

        /** 永久升级价目:按当前已升等级取阶梯价,最后一档重复 */
        public int upgradePrice(List<Integer> costs, int level, int fallback) {
            if (costs == null || costs.isEmpty()) return fallback;
            return costs.get(Math.clamp(level, 0, costs.size() - 1));
        }

        /** 并行上限:任务台到 5 级升到 3 */
        public int parallel(int deskLevel) {
            return deskLevel >= parallelDeskLevel ? parallelDeskSlots : parallelBase;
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

    /**
     * 技能周常(第四轮 §8 E):每门技能每周一单,目标次数配在内容里,进度由动作/服务结算累加,
     * 周一零点按 ISO 周键换周。xp 只当保底下限——V17.7 起经验按「目标次数 × 本门单件经验 × 3」
     * 在 HomesteadService 里随当前等级折算,内容不再写绝对值。
     * item 是本门技能的稀有引子(11 门采集/加工有,其余为 null),crystal 是固定奖励的任务水晶数。
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Weekly(
            @JsonProperty("crystal") Integer crystal,
            @JsonProperty("skills") List<WeeklyTarget> skills) {

        public Weekly {
            crystal = crystal == null || crystal < 0 ? 0 : crystal;
            skills = skills == null ? List.of() : List.copyOf(skills);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record WeeklyTarget(
            @JsonProperty("skill") String skill,
            @JsonProperty("target") Integer target,
            @JsonProperty("xp") Integer xp,
            @JsonProperty("item") String item) {

        public WeeklyTarget {
            target = target == null || target < 1 ? 1 : target;
            xp = xp == null || xp < 0 ? 0 : xp;
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record QuestsFile(
            @JsonProperty("board") Board board,
            @JsonProperty("templates") List<Template> templates,
            @JsonProperty("exchange") List<Exchange> exchange,
            @JsonProperty("visitor") Visitor visitor,
            @JsonProperty("weekly") Weekly weekly,
            @JsonProperty("gift_pool") List<String> giftPool) {

        public QuestsFile {
            giftPool = giftPool == null ? List.of() : List.copyOf(giftPool);
            templates = templates == null ? List.of() : List.copyOf(templates);
            exchange = exchange == null ? List.of() : List.copyOf(exchange);
        }
    }
}
