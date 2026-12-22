package com.ihomy.homestead;

import java.util.List;
import java.util.Map;

/**
 * 小院慢生活的全局常量(只放算法口径,不放内容;内容在 resources/content/homestead/*.json)。
 * 整数口径:倍率一律基点(bp,10000 = 100%),时间一律毫秒,核心不取时钟、不用浮点、不用随机。
 */
public final class HomesteadConst {

    private HomesteadConst() {
    }

    /** 离线最多补算时长:整 24 小时,超出部分丢弃(不惩罚在线时长,只防长期不回来数值失控) */
    public static final int OFFLINE_CAP_HOURS = 24;
    public static final long OFFLINE_CAP_MS = OFFLINE_CAP_HOURS * 3600L * 1000L;

    /**
     * 单次结算最多推进多少次动作:100 级 + 24 小时最快动作也就几万次,
     * 这个上限只防内容写错(耗时 0)导致死循环,正常远到不了。
     */
    public static final int MAX_COMPLETIONS_PER_SETTLE = 200_000;

    /** 速度基数(100%) */
    public static final int SPEED_BASE_BP = 10000;
    /** 每级技能加速 1%(100 级 +99%) */
    public static final int LEVEL_STEP_BP = 100;
    /** 工具最高阶(steps 数量,1 阶即已制造;一技能一件的 9 阶模型) */
    public static final int MAX_TOOL_TIER = 9;
    /** 装备最高强化等级(0→10,与 enhance.json 的 10 行对齐) */
    public static final int MAX_GEAR_TIER = 20;

    /**
     * 12 个穿戴格(顺序即界面顺序)。戒指家族占两格,同一件实例只能穿在一格。
     * 装备蓝本的 slot 用家族码(RING),穿戴格用具体格码(RING_A/RING_B)。
     */
    public static final List<String> GEAR_SLOTS = List.of(
            "HEAD", "NECK", "SHOULDER", "BODY", "CLOAK", "WRIST",
            "HANDS", "WAIST", "FEET", "RING_A", "RING_B", "CHARM", "WEAPON", "OFF_HAND");
    /** 11 个槽位家族(装备蓝本按家族挂,戒指两格共用一个家族) */
    public static final List<String> GEAR_FAMILIES = List.of(
            "HEAD", "NECK", "SHOULDER", "BODY", "CLOAK", "WRIST",
            "HANDS", "WAIST", "FEET", "RING", "CHARM", "WEAPON");
    /** 普通穿戴家族的蓝本数，四件打造档和一件同档掉落变体。 */
    public static final int GEAR_PER_FAMILY = 5;
    /** 穿戴格 → 家族(RING_A/RING_B 都归 RING,其余同名) */
    public static final Map<String, String> SLOT_FAMILY = Map.ofEntries(
            Map.entry("WEAPON", "WEAPON"),
            Map.entry("OFF_HAND", "WEAPON"),
            Map.entry("HEAD", "HEAD"),
            Map.entry("NECK", "NECK"),
            Map.entry("SHOULDER", "SHOULDER"),
            Map.entry("BODY", "BODY"),
            Map.entry("CLOAK", "CLOAK"),
            Map.entry("WRIST", "WRIST"),
            Map.entry("HANDS", "HANDS"),
            Map.entry("WAIST", "WAIST"),
            Map.entry("FEET", "FEET"),
            Map.entry("RING_A", "RING"),
            Map.entry("RING_B", "RING"),
            Map.entry("CHARM", "CHARM"),
            Map.entry("TASK_BADGE", "TASK_BADGE"),
            Map.entry("TASK_BANNER", "TASK_BANNER"),
            Map.entry("TASK_BRACER", "TASK_BRACER"));

    /** 行囊家族码(蓝本按此家族计数;两个袋位独立,不占 12 格) */
    public static final String CARRY_FAMILY = "CARRY";
    /** 行囊袋位 → 袋子:食盒只放 FOOD、水囊只放 DRINK */
    public static final Map<String, String> CARRY_SLOT_BAG = Map.of(
            "BOX", "FOOD",
            "SKIN", "DRINK");
    /** 行囊两个袋位,顺序即界面顺序 */
    public static final List<String> CARRY_SLOTS = List.of("BOX", "SKIN");
    /** 行囊制作蓝本件数(食盒 + 水囊) */
    public static final int CARRY_BLUEPRINTS = 2;
    /** 行囊品质依次对应 T1、T3、T5、T7、T9；旧档 T9 沿用 T7 的容量与效果。 */
    public static final int[] CARRY_CAP_BY_QUALITY = {1, 2, 3, 3, 3};
    public static final int[] CARRY_BP_BY_QUALITY = {0, 0, 0, 200, 200};
    /** T7 起每级强化增加 20 基点，即 0.2 个百分点。 */
    public static final int CARRY_BP_PER_ENHANCE = 20;

    /** 任务装备三个独立格(腰牌/令旗/护腕;不占主线 12 格,只对任务生效) */
    public static final List<String> TASK_SLOTS = List.of("TASK_BADGE", "TASK_BANNER", "TASK_BRACER");
    /** 任务装备家族数(= 3 件蓝本,一件一格) */
    public static final int TASK_BLUEPRINTS = 3;
    /** 任务台场地编码(第 21 栋;冷却/并行/EPIC 权重都读它的等级) */
    public static final String TASK_DESK = "TASK_DESK";
    /** 任务凭证物品编码:不进背包,只落玩家列,兑换所直接花 */
    public static final String TASK_TOKEN_ITEM = "TASK_TOKEN";
    /** 稀有碎片:5 片在兑换所合成 1 件 RARE(等价「用时间换确定性」) */
    public static final String RARE_SHARD_ITEM = "RARE_SHARD";
    public static final int RARE_SHARD_SYNTH_QTY = 5;

    /** 装备来源:打造 / 探险与宝箱掉落 / 任务与兑换所(不打造,不进探险池) / 同格两版合并 */
    public static final String SOURCE_CRAFT = "CRAFT";
    public static final String SOURCE_DROP = "DROP";
    public static final String SOURCE_TASK = "TASK";
    public static final String SOURCE_MERGE = "MERGE";
    /** 打造出来的装备固定品质 */
    public static final String QUALITY_COMMON = "COMMON";
    /** 传说品质只能掉落,升品到史诗也就是 EPIC 封顶 */
    public static final String QUALITY_LEGENDARY = "LEGENDARY";

    /** 同时生效的料理 buff 上限(条) */
    public static final int MAX_ACTIVE_BUFFS = 3;
    /** 加成封顶:速度/经验最多 +300%(有效步进防止数值失控) */
    public static final int MAX_SPEED_BONUS_BP = 30000;
    public static final int MAX_XP_BONUS_BP = 30000;
    /** 收集物/稀有/节约都是概率,封顶 50% */
    public static final int MAX_CHANCE_BP = 5000;
    /** 顺手加工按读条独立判定，叠加后最高 15%。 */
    public static final int MAX_GATHER_PROCESS_BP = 1500;
    /** 效率是「每次执行额外获得的份数」,允许超过 100%:封顶 40000 = 最多额外获得四份 */
    public static final int MAX_EFFICIENCY_BP = 40000;

    /** 铜板上限与物品堆上限:防极端离线把数值推到溢出 */
    public static final long MAX_COINS = 1_000_000_000_000L;
    public static final long MAX_ITEM_QTY = 1_000_000_000L;

    /** 小院指数口径:每级技能 1000 分,库存按卖价五成计入 */
    public static final long INDEX_LEVEL_POINTS = 1000L;
    public static final int INDEX_ITEM_SELL_BP = 5000;

    /** 基点基数(100% = 10000,溢价/折扣一律按它换算) */
    public static final int BP_BASE = 10_000;
    /** 赶集日:溢价幅度(15000 = 原价 1.5 倍) */
    public static final int MARKET_BONUS_BP = 15_000;
    /** 赶集日:当天共享的收购额度(件,两单共用;用完就回到原价,次日 0 点换货) */
    public static final int MARKET_QUOTA = 60;

    /** 动作停止原因(写入结算结果,前端据此提示) */
    public static final String STOP_MATERIALS = "MATERIALS";
    /** 队列任务做满设定次数后停下(由服务端按完成边界切段) */
    public static final String STOP_TIMES = "TIMES";

    /**
     * 采集地区动作编码前缀:编码带这个前缀的动作是「地区」,yields 表示候选池,
     * 一次完成由引擎掷点只取池中一件(见 HomesteadEngine),不进 actions.json。
     */
    public static final String ZONE_PREFIX = "ZONE_";

    /**
     * 技能动作队列:一格任务 = 一个动作 + 执行次数(0 = 不限,做到材料断掉为止)。
     * 初始 2 格(正在做的一件 + 能排一件下一项),用铜板一格格扩容;格数含正在做的那格。
     */
    public static final int QUEUE_SLOTS_INITIAL = 2;
    public static final int QUEUE_SLOTS_MAX = 5;
    /** 扩容到下一格要花的铜板,下标 = 当前格数(2 → 3 花 1.2 万,依次抬到 30 万) */
    public static final long[] QUEUE_EXPAND_COINS = {0L, 2_000L, 12_000L, 60_000L, 300_000L};
    /** 单个任务最多排几次 */
    public static final int QUEUE_TIMES_MAX = 9999;
    /** 战斗任务单格最多排几场(整区/副本一场十波,别让一次请求打太久);0 = 不限场次,一直打 */
    public static final int QUEUE_BATTLE_TIMES_MAX = 999;
    /** 一次请求最多自动结算几场排队战斗(硬上限,只防写错);真正掐断靠下面的时间预算 */
    public static final int QUEUE_BATTLE_RUNS_PER_SETTLE = QUEUE_BATTLE_TIMES_MAX;
    /** 一次请求花在排队战斗上的时间预算:填几次就连续打完,不再按 20 场一批切,到点剩下的留给下次读档 */
    public static final long QUEUE_BATTLE_SETTLE_MS = 4_000L;
    /** 一次请求最多补算几个队列任务的切换(防内容写错导致死循环) */
    public static final int QUEUE_HANDOFF_LIMIT = 64;

    // ---------------------------------------------------------------- 战斗

    /** 修具石:只由战斗掉落 / 探险 / 任务兑换产出,任何动作的 inputs/yields 都不许引用 */
    public static final String ITEM_REPAIR_STONE = "REPAIR_STONE";
    /**
     * 工具保养件(第四轮 §8 A):修对应工坊主手工具时优先于修具石消耗 1 件,
     * 修掉 1 级磨损并给该技能 30 分钟磨损减速(WEAR_GUARD)。
     * 磨刀石对木作/精工通用,护具油只给缝纫,炉膛灰只给炼丹。
     */
    public static final Map<String, String> MAINTENANCE_BY_SKILL = Map.ofEntries(
            Map.entry("CRAFT", "GRINDSTONE"),
            Map.entry("SMITH", "GRINDSTONE"),
            Map.entry("SEWING", "GEAR_OIL"),
            Map.entry("ALCHEMY", "HEARTH_ASH"));
    public static final java.util.Set<String> MAINTENANCE_CODES = java.util.Set.of("GRINDSTONE", "GEAR_OIL", "HEARTH_ASH");

    // ---------------------------------------------------------------- 技能精华

    /** 技能精华:每门技能一件 ESSENCE_&lt;技能码&gt;,工作副产物,也是宝石的主料 */
    public static final String ESSENCE_PREFIX = "ESSENCE_";
    /**
     * 精华没有产出动作(副产物通道),换物池按这一档入组:它跨全档可出,
     * 不随动作档位分阶,取中档 T4 与常规 T4 加工料同池互换。
     */
    public static final int ESSENCE_POOL_TIER = 4;

    // ---------------------------------------------------------------- 宝石

    /** 宝石编码前缀:GEM_&lt;家族&gt;_T&lt;阶&gt;,同 code 的物品就是背包里的那一件 */
    public static final String GEM_PREFIX = "GEM_";
    /** 服务加急券(第四轮 §8 B):每种券只对应一门服务,一张立刻完成当前在做的那 1 件 */
    public static final Map<String, String> RUSH_TICKETS = Map.ofEntries(
            Map.entry("CONVERT", "CONVERT_RUSH"),
            Map.entry("TRADE", "TRADE_RUSH"),
            Map.entry("ENHANCE", "ENHANCE_RUSH"),
            Map.entry("SALVAGE", "SALVAGE_RUSH"));
    public static final java.util.Set<String> RUSH_CODES = java.util.Set.of(
            "CONVERT_RUSH", "TRADE_RUSH", "ENHANCE_RUSH", "SALVAGE_RUSH");
    /**
     * 学徒 v2:学堂解锁,每级学堂 2 个槽位(最多 16 名),按技能雇佣;
     * L1–3 只能采集,L4+ 可加工,L7+ 可参与高阶服务并解锁流水线。
     */
    public static final String APPRENTICE_ACADEMY = "ACADEMY";
    public static final int APPRENTICE_MAX_SLOTS = 16;
    public static final int APPRENTICE_PROCESS_ACADEMY_LEVEL = 4;
    public static final int APPRENTICE_SERVICE_ACADEMY_LEVEL = 7;
    public static final int APPRENTICE_PIPELINE_ACADEMY_LEVEL = 7;
    public static final int APPRENTICE_BASE_HOURS = 2;
    public static final int APPRENTICE_MAX_HOURS = 8;
    public static final int APPRENTICE_BASE_COOLDOWN_HOURS = 22;
    public static final int APPRENTICE_MIN_COOLDOWN_HOURS = 16;
    public static final int APPRENTICE_DURATION_STEP_HOURS = 1;
    public static final int APPRENTICE_DURATION_MAX_RANK = 6;
    public static final int APPRENTICE_COOLDOWN_STEP_HOURS = 1;
    public static final int APPRENTICE_COOLDOWN_MAX_RANK = 6;
    public static final int APPRENTICE_BASE_QUANTITY_BP = 10000;
    public static final int APPRENTICE_QUANTITY_STEP_BP = 500;
    public static final int APPRENTICE_BASE_SPEED_BP = 4000;
    public static final int APPRENTICE_SPEED_STEP_BP = 600;
    public static final int APPRENTICE_BASE_EFFICIENCY_BP = 0;
    public static final int APPRENTICE_EFFICIENCY_STEP_BP = 1200;
    public static final int APPRENTICE_BASE_INSIGHT_BP = 0;
    public static final int APPRENTICE_INSIGHT_STEP_BP = 1000;
    public static final int APPRENTICE_MAX_UPGRADE_RANK = 10;
    /** 兼容旧口径:初始速度 4000bp(40%),最低档聘金 600 */
    public static final int APPRENTICE_KEEP_BP = APPRENTICE_BASE_SPEED_BP;
    public static final long APPRENTICE_HIRE_COINS = 600L;
    /// 学徒档位 1–5 的单次聘金与初始升级等级(tier-1)
    public static final long[] APPRENTICE_HIRE_TIERS = {600L, 2_400L, 7_200L, 18_000L, 42_000L};
    /** 各升级轨道从 rank r 升到 r+1 的铜板花费;下标 = 当前 rank */
    public static final long[] APPRENTICE_DURATION_COSTS = {500L, 900L, 1_600L, 2_800L, 4_800L, 8_000L};
    public static final long[] APPRENTICE_COOLDOWN_COSTS = {400L, 700L, 1_200L, 2_000L, 3_200L, 5_200L};
    public static final long[] APPRENTICE_QUANTITY_COSTS = {300L, 450L, 600L, 800L, 1_000L, 1_250L, 1_550L, 1_900L, 2_300L, 2_800L};
    public static final long[] APPRENTICE_SPEED_COSTS = {400L, 600L, 800L, 1_050L, 1_350L, 1_700L, 2_100L, 2_600L, 3_200L, 3_900L};
    public static final long[] APPRENTICE_EFFICIENCY_COSTS = {500L, 750L, 1_000L, 1_300L, 1_650L, 2_050L, 2_500L, 3_000L, 3_600L, 4_300L};
    public static final long[] APPRENTICE_INSIGHT_COSTS = {600L, 900L, 1_200L, 1_600L, 2_100L, 2_700L, 3_400L, 4_200L, 5_100L, 6_100L};
    /** 流水线:学堂 7 级解锁基础 1 条,元数据每升 1 级 +1 条,最多 6 条 */
    public static final int APPRENTICE_PIPELINE_BASE_SLOTS = 1;
    public static final int APPRENTICE_PIPELINE_MAX_LEVEL = 5;
    public static final long[] APPRENTICE_PIPELINE_COSTS = {2_000L, 6_000L, 18_000L, 48_000L, 120_000L};
    /** 战败的经验折扣(30%,不卡进度只亏补给) */
    public static final int BATTLE_LOSS_XP_BP = 3000;
    /** 修具石掉落(万分比):普通 35% ×1、精英 50% ×2、首领必掉 3 */
    public static final int STONE_CHANCE_NORMAL_BP = 3500;
    public static final int STONE_CHANCE_ELITE_BP = 5000;
    public static final int STONE_QTY_BOSS = 3;

    // ---------------------------------------------------------------- 探险

    /** 每天可派遣的探险次数(与挂机并行,不分时段) */
    public static final int EXPEDITION_PER_DAY = 3;
    /** 探险判定抖动幅度(±10%,确定性掷点) */
    public static final int EXPEDITION_JITTER_BP = 1000;
    /** 探险事件判定的技能权重(每级 3 分) */
    public static final int EXPEDITION_LEVEL_WEIGHT = 3;
    /** 探险状态 */
    public static final String TRIP_ACTIVE = "ACTIVE";
    public static final String TRIP_DONE = "DONE";
    /** 宝箱品质提升概率表:QUALITY_ROLL_BANDS[i] = 掷点 < 该值时跳到第 i 档(从品质下限起算) */
    public static final int[] QUALITY_ROLL_BANDS = {60, 85, 96, 100};

    // ---------------------------------------------------------------- 配装

    /** 免费配装套数(新建前两套不收费) */
    public static final int LOADOUT_FREE = 2;
    /** 可拥有的配装上限 */
    public static final int MAX_LOADOUTS = 50;
    /** 第 3~5 套的新建价(下标 = 套号,0 号占位);6 起按 +15 万/位 递进 */
    public static final long[] LOADOUT_PRICES = {0L, 0L, 0L, 20_000L, 60_000L, 150_000L};
    /** 6 套之后的每套加价 */
    public static final long LOADOUT_STEP_COINS = 150_000L;

    /** 某套配装的新建价:2 以内免费;3~5 沿用旧价;6 起 15 万 × (index − 4)(6→30 万 … 50→690 万) */
    public static long loadoutPrice(int index) {
        if (index <= LOADOUT_FREE) return 0L;
        if (index < LOADOUT_PRICES.length) return LOADOUT_PRICES[index];
        return LOADOUT_STEP_COINS * (index - 4);
    }

    // ---------------------------------------------------------------- 其他花费

    /** 词缀重铸:铜板 + 稀有材质(内容表里的 RARE 类物品)数量 */
    public static final long REROLL_COINS = 3_000L;
    public static final int REROLL_RARE_QTY = 2;

    /** 升品:同家族 3 件同品质(基底 + 2 件垫子)→ 高一档,上限 EPIC;收天然砥石 ×3 + 铜板 */
    public static final long ASCEND_COINS = 3_000L;
    public static final String ASCEND_ITEM = "WHETSTONE";
    public static final int ASCEND_QTY = 3;
    public static final int ASCEND_MATERIALS = 2;

    // ---------------------------------------------------------------- 洗练与加冕

    /** 洗练:消耗精工淬石 ×1;重掷三维权重与战力档(95%–105%),不改品质/词缀/强化 */
    public static final String REFINE_ITEM = "QUENCH_STONE";
    public static final int REFINE_QTY = 1;
    public static final int REFINE_POWER_MIN_BP = 9_500;
    public static final int REFINE_POWER_MAX_BP = 10_500;

    /** 工具加冕:满阶工具 + 天外陨晶 ×2 + 铜板;追加 +2% 速度、磨损阈值 ×2 */
    public static final String CROWN_TOOL_ITEM = "METEOR_CRYSTAL";
    public static final int CROWN_TOOL_QTY = 2;
    public static final long CROWN_TOOL_COINS = 50_000L;
    public static final int CROWN_TOOL_SPEED_BP = 200;

    /** 套装加冕:穿够 9 件(或该套最高档) + 天工精髓 ×1 + 铜板;档位 3/6/9、效果 ×1.5、磨损阈值 ×2 */
    public static final String CROWN_SET_ITEM = "HEAVEN_ESSENCE";
    public static final int CROWN_SET_QTY = 1;
    public static final long CROWN_SET_COINS = 80_000L;
    public static final int CROWN_SET_PIECES = 9;
    /** 加冕装备/工具的磨损阈值倍率 */
    public static final int CROWN_WEAR_FACTOR = 2;
}
