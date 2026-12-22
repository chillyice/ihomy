package com.ihomy.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.ihomy.common.BizException;
import com.ihomy.common.PointsRuleConst;
import com.ihomy.common.ResultCode;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import com.ihomy.entity.HomesteadApprentice;
import com.ihomy.entity.HomesteadApprenticeMeta;
import com.ihomy.entity.HomesteadBuff;
import com.ihomy.entity.HomesteadBuilding;
import com.ihomy.entity.HomesteadCarry;
import com.ihomy.entity.HomesteadEnhanceStat;
import com.ihomy.entity.HomesteadExpedition;
import com.ihomy.entity.HomesteadGear;
import com.ihomy.entity.HomesteadItem;
import com.ihomy.entity.HomesteadLoadout;
import com.ihomy.entity.HomesteadPlayer;
import com.ihomy.entity.HomesteadQuestExchange;
import com.ihomy.entity.HomesteadQuestMeta;
import com.ihomy.entity.HomesteadQuestState;
import com.ihomy.entity.HomesteadRareStat;
import com.ihomy.entity.HomesteadSkill;
import com.ihomy.entity.HomesteadTool;
import com.ihomy.entity.HomesteadWear;
import com.ihomy.entity.HomesteadWeekly;
import com.ihomy.homestead.HomesteadConst;
import com.ihomy.homestead.content.ActionDef;
import com.ihomy.homestead.content.AttackType;
import com.ihomy.homestead.content.HomesteadArsenal;
import com.ihomy.homestead.content.BattleDifficulty;
import com.ihomy.homestead.content.BattleSkillDef;
import com.ihomy.homestead.content.BuildingDef;
import com.ihomy.homestead.content.CombatStat;
import com.ihomy.homestead.content.ConstructionAccelerationDef;
import com.ihomy.homestead.content.EffectKind;
import com.ihomy.homestead.content.EquipmentDef;
import com.ihomy.homestead.content.EnhanceDef;
import com.ihomy.homestead.content.ExpeditionDef;
import com.ihomy.homestead.content.GearMergeDef;
import com.ihomy.homestead.content.GearSetDef;
import com.ihomy.homestead.content.GemDef;
import com.ihomy.homestead.content.HomesteadContent;
import com.ihomy.homestead.content.HomesteadProductionCatalog;
import com.ihomy.homestead.content.HomesteadStarRoutes;
import com.ihomy.homestead.content.HomesteadCrafting;
import com.ihomy.homestead.core.HomesteadFinds;
import com.ihomy.homestead.core.HomesteadGatheringBonus;
import com.ihomy.dto.HomesteadCraftSelections;
import com.ihomy.dto.HomesteadQueuePlanDTO;
import com.ihomy.homestead.content.ItemDef;
import com.ihomy.homestead.content.QuestDef;
import com.ihomy.homestead.content.RarityDef;
import com.ihomy.homestead.content.SkillDef;
import com.ihomy.homestead.content.ToolDef;
import com.ihomy.homestead.content.ZoneDef;
import com.ihomy.homestead.core.HomesteadArts;
import com.ihomy.homestead.core.HomesteadWorkArts;
import com.ihomy.homestead.core.HomesteadBonus;
import com.ihomy.homestead.core.HomesteadBattleLog;
import com.ihomy.homestead.core.HomesteadCombatBook;
import com.ihomy.homestead.core.HomesteadHands;
import com.ihomy.homestead.core.HomesteadWorkHand;
import com.ihomy.homestead.core.HomesteadWorkOutfit;
import com.ihomy.homestead.core.HomesteadQueueSupply;
import com.ihomy.homestead.core.HomesteadCarryRules;
import com.ihomy.homestead.core.HomesteadEnhance;
import com.ihomy.homestead.core.HomesteadEngine;
import com.ihomy.homestead.core.HomesteadFormation;
import com.ihomy.homestead.core.HomesteadEncounter;
import com.ihomy.homestead.core.HomesteadGearValue;
import com.ihomy.homestead.core.HomesteadGems;
import com.ihomy.homestead.core.HomesteadDuel;
import com.ihomy.homestead.core.HomesteadPace;
import com.ihomy.homestead.core.HomesteadProfessions;
import com.ihomy.homestead.core.HomesteadVitals;
import com.ihomy.homestead.core.HomesteadCampaign;
import com.ihomy.homestead.core.HomesteadDungeon;
import com.ihomy.homestead.core.HomesteadIndex;
import com.ihomy.homestead.core.HomesteadLoot;
import com.ihomy.homestead.core.HomesteadBazaar;
import com.ihomy.homestead.core.HomesteadMarket;
import com.ihomy.homestead.core.HomesteadMerge;
import com.ihomy.homestead.core.HomesteadServiceTime;
import com.ihomy.homestead.core.HomesteadTier;
import com.ihomy.homestead.core.HomesteadTrade;
import com.ihomy.homestead.core.HomesteadRiver;
import com.ihomy.homestead.core.HomesteadVoyageChallenge;
import com.ihomy.dto.HomesteadRiverDTO;
import com.ihomy.dto.HomesteadTrailDTO;
import com.ihomy.dto.HomesteadWildDTO;
import com.ihomy.homestead.core.HomesteadWild;
import com.ihomy.homestead.core.HomesteadWildCombat;
import com.ihomy.homestead.core.HomesteadTrail;
import com.ihomy.homestead.core.HomesteadTrailBook;
import com.ihomy.homestead.core.HomesteadServiceFind;
import com.ihomy.homestead.core.QuestBoard;
import com.ihomy.homestead.core.QuestAccess;
import com.ihomy.mapper.HomesteadApprenticeMapper;
import com.ihomy.mapper.HomesteadBuffMapper;
import com.ihomy.mapper.HomesteadBuildingMapper;
import com.ihomy.mapper.HomesteadCarryMapper;
import com.ihomy.mapper.HomesteadEnhanceStatMapper;
import com.ihomy.mapper.HomesteadExpeditionMapper;
import com.ihomy.mapper.HomesteadGearMapper;
import com.ihomy.mapper.HomesteadItemMapper;
import com.ihomy.mapper.HomesteadLoadoutMapper;
import com.ihomy.mapper.HomesteadPlayerMapper;
import com.ihomy.mapper.HomesteadQuestExchangeMapper;
import com.ihomy.mapper.HomesteadQuestMetaMapper;
import com.ihomy.mapper.HomesteadQuestStateMapper;
import com.ihomy.mapper.HomesteadRareStatMapper;
import com.ihomy.mapper.HomesteadSkillMapper;
import com.ihomy.mapper.HomesteadToolMapper;
import com.ihomy.mapper.HomesteadWearMapper;
import com.ihomy.mapper.HomesteadWeeklyMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 小院慢生活:服务端权威的放置游戏。
 * <p>
 * 口径:
 * <ul>
 *   <li>进度只由服务端结算;客户端只渲染状态并插值进度环,不做本地收益模拟(避免两套引擎漂移)。</li>
 *   <li>每次读状态都先结算一次(离线时长按 last_settle_at 补算,上限 24 小时 + 仓房/鞋加成)。</li>
 *   <li>概率产出(省料 / 多收 / 稀有 / 掉落品质与词缀)由引擎用「玩家 + 来源 + 序号」确定性掷点,
 *       同一进度重读结果不变;探险手记落库后不再重算。</li>
 *   <li>加成唯一口径 {@link HomesteadBonus}:工具(按动作) + 穿戴实例(品质·强化·词缀) + 套装 + 场地
 *       + 生效中的料理 buff。</li>
 *   <li>并发:事务内 SELECT ... FOR UPDATE 锁玩家行,同一账号的多标签页/多设备串行入账。</li>
 *   <li>幂等:写操作带 Idempotency-Key 时用 Redis SETNX 去重(10 分钟);Redis 不可用则放行(家庭内互信)。</li>
 *   <li>积分:技能升级与探险得分由服务端直接发放,客户端没有任何上报收益或积分的入口。</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class HomesteadService {

    /** 榜单条数(家庭人数通常远小于此) */
    private static final int RANKING_LIMIT = 20;
    /** 离开超过 5 分钟才在状态里带离线结算摘要,避免 60 秒轮询每次都弹「离线收益」 */
    private static final long OFFLINE_SUMMARY_MIN_MS = 5 * 60_000L;
    private static final Duration OP_TTL = Duration.ofMinutes(10);
    private static final String OP_KEY_PREFIX = "ihomy:homestead:op:";
    private static final String OWNER_SERVICE = "SERVICE";
    /** 与场景发现共用玩家的持久化计数器。单位为万分之一铜板，与物品编码隔离。 */
    private static final String SALE_CARRY = "SELL_CARRY_BP";
    /** 技能升级发积分的每日上限(次),防止离线回来一次升几十级刷爆积分 */
    private static final int LEVEL_AWARD_DAILY_LIMIT = 5;
    private static final String LEVEL_AWARD_KEY_PREFIX = "ihomy:homestead:levelup:";
    /** 单次使用的物品数量上限（重复使用延长同一加成） */
    private static final int MAX_CONSUME_QTY = 99;
    /** 自动续用一次请求最多续几段(防一条 buff 把随身格整袋吃穿) */
    private static final int AUTO_CARRY_MAX_SEGMENTS = 64;
    /** 自动续用只续「结算里真会用到」的 buff 种类 */
    private static final Set<String> AUTO_CARRY_KINDS = Set.of(
            EffectKind.SPEED, EffectKind.XP, EffectKind.YIELD, EffectKind.RARE, EffectKind.RARE_GUARANTEE,
            EffectKind.GATHER_PROCESS, EffectKind.EFFICIENCY, EffectKind.SAVE, EffectKind.POWER);
    /** 单条 buff 的时长上限:多份合成一条,塞不下的份数不消耗 */
    private static final long BUFF_CAP_MS = 24L * 3600_000L;
    /** 一次最多兑换几份(整数点数,无取整套利空间) */
    private static final int MAX_EXCHANGE_QTY = 9999;
    /** 可投入场地施工加速的素材类别（书、修具、补给、强化剂不参与） */
    private static final Set<String> ACCELERATION_CATEGORIES = Set.of(
            ItemDef.CAT_MATERIAL, ItemDef.CAT_PRODUCT, ItemDef.CAT_RARE, ItemDef.CAT_FOOD, ItemDef.CAT_DRINK);
    /** 场地技能 → 对应素材编码缓存（内容加载后只读） */
    private final Map<String, Set<String>> accelerationSkillItems = new ConcurrentHashMap<>();
    /** 状态里带最近几份探险手记(更早的留在库里,不随轮询下发) */
    private static final int TRIP_HISTORY = 3;
    /** 一次请求最多结算几趟探险(攒着多趟没看的兜底,正常一天 3 趟) */
    private static final int TRIP_SETTLE_LIMIT = 10;
    /** 积分上限:防极端存档把值推到溢出 */
    private static final long MAX_EXPLORE_POINTS = 100_000_000L;
    /** 词缀重铸消耗的稀有材质(松脂:最早能稳定拿到的稀有副产) */
    private static final String REROLL_ITEM = "PINE_RESIN";
    /** 强化护符:失败本手只掉 1 级(只在失败时扣) */
    private static final String CHARM_ITEM = "FORGE_CHARM";
    /** 修复磨损的唯一材料:只从战斗/探险/任务兑换产出,不参与任何动作配方 */
    private static final String REPAIR_ITEM = "REPAIR_STONE";
    private static final String OWNER_GEAR = "GEAR";
    private static final String OWNER_TOOL = "TOOL";
    /** 一键最优支持的追求项(对应装备加成类型) */
    private static final Set<String> AUTO_FOCUS = Set.of("SPEED", "XP", "RARE", "YIELD", "POWER");
    private static final ZoneId ZONE = ZoneId.systemDefault();
    /** 周常委托的三倍经验:同样次数的活按同档节奏给三倍,随等级/阶位自动放大 */
    private static final int WEEKLY_XP_BONUS = 3;

    private final HomesteadContent content;
    private final HomesteadPlayerMapper playerMapper;
    private final HomesteadSkillMapper skillMapper;
    private final HomesteadItemMapper itemMapper;
    private final HomesteadToolMapper toolMapper;
    private final HomesteadGearMapper gearMapper;
    private final HomesteadWearMapper wearMapper;
    private final HomesteadBuildingMapper buildingMapper;
    private final HomesteadBuffMapper buffMapper;
    private final HomesteadLoadoutMapper loadoutMapper;
    private final HomesteadExpeditionMapper expeditionMapper;
    private final HomesteadRareStatMapper rareStatMapper;
    private final HomesteadEnhanceStatMapper enhanceStatMapper;
    private final HomesteadCarryMapper carryMapper;
    private final HomesteadQuestStateMapper questStateMapper;
    private final HomesteadQuestMetaMapper questMetaMapper;
    private final HomesteadQuestExchangeMapper questExchangeMapper;
    private final HomesteadApprenticeMapper apprenticeMapper;
    private final HomesteadWeeklyMapper weeklyMapper;
    private final StringRedisTemplate redis;
    private final PointsService pointsService;
    private final ObjectMapper objectMapper;

    // ------------------------------------------------------------------ 对外接口

    /** 读状态(顺带结算);首次访问建号 */
    @Transactional
    public Map<String, Object> state(Long userId, Long familyId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        return snapshot(profile, settle);
    }

    /** 不带次数的写法(老调用方/单测):不限次数 */
    public Map<String, Object> startAction(Long userId, Long familyId, String actionCode, String opId) {
        return startAction(userId, familyId, actionCode, null, opId);
    }

    /** 切换挂机动作:先结算旧动作,再落新动作(同一动作不清零掷点计数与余量);times=0 表示不限次数 */
    @Transactional
    public Map<String, Object> startAction(Long userId, Long familyId, String actionCode, Integer times, String opId) {
        return startAction(userId, familyId, actionCode, times, null, opId);
    }

    /**
     * 立即执行某个挂机动作:这件插到队头,原来在做的(连同半件进度)退回队里排后面,不会丢。
     * 同一动作重复点只是按新的次数重开这一格;次数在弹窗里填。
     */
    @Transactional
    public Map<String, Object> startAction(Long userId, Long familyId, String actionCode, Integer times,
                                           Integer loadoutIndex, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        ActionDef action = content.action(currentWorkCode(actionCode));
        if (action == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "没有这个动作");
        }
        requireActionUnlocked(profile, action);
        if (action.battle() != null) requireAlive(profile);
        int runs = queueTimes(times);
        Integer applied = null;
        if (allowOp(userId, opId)) {
            boolean changed = !action.code().equals(profile.player.getActionCode());
            if (loadoutIndex != null) applied = prepareLoadout(profile, userId, loadoutIndex);
            // 配装随这一格记下:小院首页要显示「这活在用哪套配装」,刷新/换设备后也认
            pushToFront(profile, new QueueJob(action.code(), runs, 0, null, null, null, loadoutIndex));
            if (changed) battleDrink(profile, userId, action);
            playerMapper.updateProgress(profile.player);
        }
        Map<String, Object> out = new LinkedHashMap<>(snapshot(profile, settle));
        out.put("loadoutApplied", applied);
        if (!profile.battleCarry.isEmpty()) {
            out.put("carryUsed", new LinkedHashMap<>(profile.battleCarry));
        }
        return out;
    }

    /**
     * 排队:把手艺动作排到队尾(队头就是正在做的)。队满不排;空闲时这一件直接开工。
     * 队列格数含正在做的那格,默认 2 格 = 正在做一件 + 能排下一件。
     */
    @Transactional
    public Map<String, Object> enqueueAction(Long userId, Long familyId, String actionCode, Integer times, String opId) {
        return enqueueAction(userId, familyId, actionCode, times, null, opId);
    }

    @Transactional
    public Map<String, Object> enqueueAction(Long userId, Long familyId, String actionCode, Integer times,
                                             Integer loadoutIndex, String opId) {
        return enqueueAction(userId, familyId, actionCode, times, loadoutIndex, false, opId);
    }

    @Transactional
    public Map<String, Object> enqueueAction(Long userId, Long familyId, String actionCode, Integer times,
                                             Integer loadoutIndex, boolean checkSupply, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        ActionDef action = content.action(currentWorkCode(actionCode));
        if (action == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "没有这个动作");
        }
        requireActionUnlocked(profile, action);
        if (action.battle() != null) requireAlive(profile);
        if (profile.queue.size() >= profile.queueSlots) {
            throw new BizException(ResultCode.BAD_REQUEST, "队列已经排满,先收工或扩容队列");
        }
        int runs = queueTimes(times);
        if (checkSupply && !action.inputs().isEmpty()) {
            int level = skillOf(profile, action.skill()).getLevel();
            if (!supplyAtTail(profile).covers(action, runs, level)) return changedSupply(profile, settle);
        }
        if (allowOp(userId, opId)) {
            profile.queue.add(new QueueJob(action.code(), runs, 0, null, null, null, loadoutIndex));
            // 只补位不抢位:空闲(含只有战斗队头)时才把队头点亮;正在做的活不受影响
            ensureQueueRunning(profile);
            saveQueue(profile);
            playerMapper.updateProgress(profile.player);
        }
        return snapshot(profile, settle);
    }

    private String currentWorkCode(String actionCode) {
        var catalog = content.production();
        return catalog == null ? actionCode : catalog.currentWork(actionCode);
    }

    /**
     * 安排一场战斗:region=地图,monster 空=整区一轮、有值=单挑一只;难度与配装随这一格记下。
     * 空闲时新排的战斗当场开打(与工作队列「空闲加入直接开工」同口径),返回里的 queueRan 说明本次打了几场。
     */
    @Transactional
    public Map<String, Object> enqueueBattle(Long userId, Long familyId, String regionCode, String monster,
                                             String difficulty, Integer loadoutIndex, Integer times, String opId) {
        return enqueueBattle(userId, familyId, regionCode, monster, difficulty, loadoutIndex, times, false, opId);
    }

    @Transactional
    public Map<String, Object> enqueueBattle(Long userId, Long familyId, String regionCode, String monster,
                                             String difficulty, Integer loadoutIndex, Integer times,
                                             boolean immediate, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        HomesteadDungeon.Region region = HomesteadDungeon.get(regionCode);
        if (region == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "没有这张地图");
        }
        if (monster != null) {
            if (region.deep()) throw new BizException(ResultCode.BAD_REQUEST, "副本只能整轮挑战");
            if (!region.contains(monster)) throw new BizException(ResultCode.BAD_REQUEST, "请选择地图内的对手");
            if (region.boss().equals(monster)) {
                throw new BizException(ResultCode.BAD_REQUEST, "首领只会在区域整轮的最后压阵，不能单独挑战");
            }
        }
        String grade = difficulty == null || difficulty.isBlank() ? "NORMAL" : difficulty;
        if (content.difficulties().stream().noneMatch(one -> one.code().equals(grade))) {
            throw new BizException(ResultCode.BAD_REQUEST, "请选择有效的战斗难度");
        }
        int runs = 0;
        if (allowOp(userId, opId)) {
            if (profile.queue.size() >= profile.queueSlots) {
                throw new BizException(ResultCode.BAD_REQUEST, "队列已满，请先腾出一格");
            }
            if (loadoutIndex != null && loadoutIndex > 0) requireLoadout(profile, loadoutIndex);
            long nowMs = Instant.now().toEpochMilli();
            QueueJob job = new QueueJob(null, battleTimes(times), 0, region.code(), monster, grade, loadoutIndex);
            // 立即开战只暂停原来的队头，不挤掉队尾，也不重置别的战斗的等待时间。
            if (immediate) captureRunningHead(profile, nowMs);
            profile.queue.add(immediate ? 0 : profile.queue.size(), job);
            if (profile.queue.getFirst() == job) {
                startQueueHead(profile, nowMs);
                runs = startBattleQueue(profile, nowMs);
            }
            saveQueue(profile);
            playerMapper.updateProgress(profile.player);
        }
        Map<String, Object> out = new LinkedHashMap<>(snapshot(profile, settle));
        out.put("queueRan", runs);
        return out;
    }

    /**
     * 队列换位:把第 from 格挪到第 to 格。to=0 就是「立即执行」——
     * 正在做的那件连同半截进度被挤到队列第一位(原第二格),目标这件当场开工;
     * 战斗队头只结算已到期的场次,返回里的 queueRan 说明本次打了几场。
     */
    @Transactional
    public Map<String, Object> moveQueue(Long userId, Long familyId, Integer from, Integer to, String opId) {
        return moveQueue(userId, familyId, from, to, null, opId);
    }

    @Transactional
    public Map<String, Object> moveQueue(Long userId, Long familyId, Integer from, Integer to, String entryId, String opId) {
        Profile profile = load(userId, familyId);
        int src = from == null ? -1 : from;
        String expected = entryId == null ? queueEntryAt(profile, src) : entryId;
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        if (expected != null && !expected.equals(queueEntryAt(profile, src))) return changedQueue(profile, settle);
        int size = profile.queue.size();
        int dst = to == null ? -1 : to;
        if (src < 0 || src >= size || dst < 0 || dst >= size) {
            throw new BizException(ResultCode.BAD_REQUEST, "队列已经变了,请刷新后再试");
        }
        int runs = 0;
        if (src != dst && allowOp(userId, opId)) {
            // 动到队头就要先把在做的活连同半截进度收回队列,轮回来时接着做(服务类同样只收进度不丢活)
            if (src == 0 || dst == 0) {
                captureRunningHead(profile, Instant.now().toEpochMilli());
            }
            QueueJob moved = profile.queue.remove(src);
            profile.queue.add(dst, moved);
            if (src == 0 || dst == 0) {
                startQueueHead(profile);
                if (profile.player.getActionCode() == null && !profile.queue.isEmpty()
                        && profile.queue.get(0).battle()) {
                    runs = startBattleQueue(profile, Instant.now().toEpochMilli());
                }
            }
            saveQueue(profile);
            playerMapper.updateProgress(profile.player);
        }
        Map<String, Object> out = new LinkedHashMap<>(snapshot(profile, settle));
        out.put("queueRan", runs);
        return out;
    }

    /**
     * 从队列里删掉某一格:删队头就是把正在做的那件取消掉(连同半截进度),后面的格子顶上继续;
     * 删等待中的格子只摘掉它,正在做的活不受影响。战斗队头按剩余等待时间开打,queueRan 说明本次打了几场。
     */
    @Transactional
    public Map<String, Object> removeQueue(Long userId, Long familyId, Integer index, String opId) {
        return removeQueue(userId, familyId, index, null, opId);
    }

    @Transactional
    public Map<String, Object> removeQueue(Long userId, Long familyId, Integer index, String entryId, String opId) {
        Profile profile = load(userId, familyId);
        int idx = index == null ? -1 : index;
        String expected = entryId == null ? queueEntryAt(profile, idx) : entryId;
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        if (expected != null && !expected.equals(queueEntryAt(profile, idx))) return changedQueue(profile, settle);
        int size = profile.queue.size();
        if (idx < 0 || idx >= size) {
            throw new BizException(ResultCode.BAD_REQUEST, "队列已经变了,请刷新后再试");
        }
        int runs = 0;
        if (allowOp(userId, opId)) {
            profile.queue.remove(idx);
            if (idx == 0) {
                // 删的是正在做的那格:运行态一并清掉(不收回进度,这一件就是不要了),再让下一格顶上
                profile.player.setActionCode(null);
                profile.player.setActionSeq(0L);
                profile.player.setActionProgressMs(0L);
                dropServiceJob(profile);
                startQueueHead(profile);
                if (profile.player.getActionCode() == null && !profile.queue.isEmpty()
                        && profile.queue.get(0).battle()) {
                    runs = startBattleQueue(profile, Instant.now().toEpochMilli());
                }
            }
            saveQueue(profile);
            playerMapper.updateProgress(profile.player);
        }
        Map<String, Object> out = new LinkedHashMap<>(snapshot(profile, settle));
        out.put("queueRan", runs);
        return out;
    }

    private HomesteadQueueSupply supplyAtTail(Profile profile) {
        var supply = new HomesteadQueueSupply(qtyMap(profile.items), content.crafting(), nz(profile.player.getCoins()));
        for (var job : profile.queue) projectSupply(profile, supply, job);
        return supply;
    }

    private Map<String, Object> changedSupply(Profile profile, HomesteadEngine.SettleResult settle) {
        var out = new LinkedHashMap<>(snapshot(profile, settle));
        out.put("supplyChanged", true);
        return out;
    }

    /** 一次锁档、结算和写回。步骤在独立的库存副本上依次校验，任何一步失败都不会排入半份计划。 */
    @Transactional
    public Map<String, Object> enqueuePlan(Long userId, Long familyId, HomesteadQueuePlanDTO dto, String opId) {
        Profile profile = load(userId, familyId);
        var settle = advance(profile, familyId);
        if (profile.queue.size() + dto.steps().size() > profile.queueSlots) return changedQueue(profile, settle);
        if (dto.loadoutIndex() != null && dto.loadoutIndex() > 0) requireLoadout(profile, dto.loadoutIndex());

        var supply = supplyAtTail(profile);
        var planned = new ArrayList<QueueJob>();
        for (int i = 0; i < dto.steps().size(); i++) {
            var step = dto.steps().get(i);
            ActionDef action = content.action(currentWorkCode(step.actionCode()));
            if (action == null || action.battle() != null || HomesteadEngine.isZone(action)
                    || (content.production() != null && content.production().gatherAll(action.code()))
                    || action.code().startsWith("RECYCLE_")) {
                throw new BizException(ResultCode.BAD_REQUEST, "只能安排定向采集或加工");
            }
            requireActionUnlocked(profile, action);
            int level = skillOf(profile, action.skill()).getLevel();
            if (!supply.covers(action, step.times(), level)) return changedSupply(profile, settle);
            Integer outfit = i == dto.steps().size() - 1 ? dto.loadoutIndex() : null;
            var job = new QueueJob(action.code(), step.times(), 0, null, null, null, outfit);
            projectSupply(profile, supply, job);
            planned.add(job);
        }
        if (allowOp(userId, opId)) {
            profile.queue.addAll(planned);
            ensureQueueRunning(profile);
            saveQueue(profile);
            playerMapper.updateProgress(profile.player);
        }
        return snapshot(profile, settle);
    }

    private static String queueEntryAt(Profile profile, int index) {
        return index >= 0 && index < profile.queue.size() ? profile.queue.get(index).entryId() : null;
    }

    /** 结算可能刚好换了队头，交回结算成果和最新队列，绝不把操作施加给顶上来的工作。 */
    private Map<String, Object> changedQueue(Profile profile, HomesteadEngine.SettleResult settle) {
        var result = new LinkedHashMap<>(snapshot(profile, settle));
        result.put("queueChanged", true);
        return result;
    }

    /** 按结算后的实际完成数追加剩余次数，不重开、不换装、不丢半件进度。 */
    @Transactional
    public Map<String, Object> changeQueueTimes(Long userId, Long familyId, int index, String entryId, int remaining, String opId) {
        Profile profile = load(userId, familyId);
        var settle = advance(profile, familyId);
        if (entryId == null || !entryId.equals(queueEntryAt(profile, index))) return changedQueue(profile, settle);
        QueueJob job = profile.queue.get(index);
        if (job.foodOrder() != null || job.isService() && job.batchLimit() == 0) {
            throw new BizException(ResultCode.BAD_REQUEST, "这类工作按订单结算，不能修改次数");
        }
        if (job.isService() && (remaining <= 0 || remaining > job.batchLimit() - job.done())) {
            throw new BizException(ResultCode.BAD_REQUEST, "必须指定数量，整单最多 " + job.batchLimit() + " 次");
        }
        int max = job.battle() ? HomesteadConst.QUEUE_BATTLE_TIMES_MAX : HomesteadConst.QUEUE_TIMES_MAX;
        if (remaining < 0 || remaining > max || job.done() > Integer.MAX_VALUE - remaining) {
            throw new BizException(ResultCode.BAD_REQUEST, "剩余次数超出范围");
        }
        if (allowOp(userId, opId)) {
            QueueJob updated = job.withRemaining(remaining);
            if (index == 0 && job.isService()) {
                // 在做的服务同时有计时槽与队头镜像。只换总量，保留时段游标、流水、工单 ID 和进度。
                var slot = profile.serviceSlot;
                if (slot == null || slot.job() == null || !slot.job().id().equals(job.service().id())) {
                    return changedQueue(profile, settle);
                }
                updated = updated.withService(slot.job().withQuantity(updated.times()));
                profile.serviceSlot = new ServiceSlot(updated.service(), slot.last());
                saveServiceSlot(profile);
            }
            profile.queue.set(index, updated);
            saveQueue(profile);
            playerMapper.updateProgress(profile.player);
        }
        return snapshot(profile, settle);
    }

    /** 扩容队列:一次加一格,铜板按当前格数计价;上限 QUEUE_SLOTS_MAX */
    @Transactional
    public Map<String, Object> expandQueue(Long userId, Long familyId, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        if (profile.queueSlots >= HomesteadConst.QUEUE_SLOTS_MAX) {
            throw new BizException(ResultCode.BAD_REQUEST, "队列已经扩到最大了");
        }
        long cost = HomesteadConst.QUEUE_EXPAND_COINS[profile.queueSlots];
        if (nz(profile.player.getCoins()) < cost) {
            throw new BizException(ResultCode.BAD_REQUEST, "铜板不够扩容队列");
        }
        if (allowOp(userId, opId)) {
            profile.player.setCoins(profile.player.getCoins() - cost);
            profile.queueSlots++;
            saveQueue(profile);
            playerMapper.updateProgress(profile.player);
        }
        return snapshot(profile, settle);
    }

    /** 输入框的次数:空/0 = 不限;越界按 1..QUEUE_TIMES_MAX 夹住 */
    private int queueTimes(Integer times) {
        if (times == null || times <= 0) return 0;
        return Math.min(times, HomesteadConst.QUEUE_TIMES_MAX);
    }

    /** 战斗任务的次数:空/0 = 不限场次(一直打下去);越界夹在 1..QUEUE_BATTLE_TIMES_MAX */
    private int battleTimes(Integer times) {
        if (times == null || times <= 0) return 0;
        return Math.min(times, HomesteadConst.QUEUE_BATTLE_TIMES_MAX);
    }

    private static int clampQueueSlots(Integer slots) {
        int value = slots == null ? HomesteadConst.QUEUE_SLOTS_INITIAL : slots;
        return Math.clamp(value, HomesteadConst.QUEUE_SLOTS_INITIAL, HomesteadConst.QUEUE_SLOTS_MAX);
    }

    /** 队列换成 JSON 落库(空队列写 NULL,别留空对象) */
    private void saveQueue(Profile profile) {
        profile.player.setQueueSlots(profile.queueSlots);
        profile.player.setActionQueue(profile.queue.isEmpty() ? null : objectMapper.writeValueAsString(profile.queue));
    }

    /** 让队头成为当前动作(队列内部切换用;不开战补给,离线补算也不该临时喝随身品) */
    private void startQueueHead(Profile profile) {
        startQueueHead(profile, Instant.now().toEpochMilli());
    }

    /** 离线补算时以交接时刻开工，避免普通工作转入服务后丢掉剩余时间。 */
    private void startQueueHead(Profile profile, long nowMs) {
        if (profile.queue.isEmpty()) {
            profile.player.setActionCode(null);
            profile.player.setActionSeq(0L);
            profile.player.setActionProgressMs(0L);
            profile.player.setLastSettleAt(fromMillis(nowMs));
            return;
        }
        QueueJob head = profile.queue.get(0);
        // 战斗不占普通动作槽。第一次轮到立即开打，换回队头时只等此前还没走完的时间。
        if (head.battle()) {
            if (head.nextAt() == null) profile.queue.set(0, head.battleClock(nowMs + head.progress(), null));
            profile.player.setActionCode(null);
            profile.player.setActionSeq(0L);
            profile.player.setActionProgressMs(0L);
            profile.player.setLastSettleAt(fromMillis(nowMs));
            return;
        }
        // 服务任务(制造/强化/拆解/换物…)由服务工作位跑运行态,到这里按这一格自己的进度点亮
        if (head.isService()) {
            startServiceHead(profile, head, nowMs);
            return;
        }
        ActionDef action = content.action(head.action());
        if (action == null) {
            profile.queue.remove(0);
            startQueueHead(profile, nowMs);
            return;
        }
        // 轮到这一格就换上它开工时选的配装(排队的活轮到时才生效,不抢正在做的那件)
        if (head.loadout() != null && head.loadout() > 0) {
            HomesteadLoadout row = findLoadout(profile, head.loadout());
            if (row != null && row.getPayload() != null && !row.getPayload().isBlank()) {
                applyLoadoutInternal(profile, profile.player.getUserId(), row, true);
            }
        }
        if (!action.code().equals(profile.player.getActionCode())) {
            profile.player.setActionCode(action.code());
            profile.player.setActionSeq(action.battle() == null ? 0L : nz(profile.player.getTotalBattles()));
        }
        // 换到这一格就按这一格自己的进度接着做:「立即执行」把在做的活挤到后面时,
        // 它的半截进度存在 QueueJob.progressMs 里,轮回来还得从那儿续上
        profile.player.setActionProgressMs(head.battle() ? 0L : head.progress());
        profile.player.setLastSettleAt(fromMillis(nowMs));
    }

    /** 队头是服务任务:把这一格点亮成 service_job 运行态(半件进度从 QueueJob.progressMs 续上) */
    private void startServiceHead(Profile profile, QueueJob head, long nowMs) {
        ServiceJob spec = head.service();
        profile.player.setActionCode(null);
        profile.player.setActionSeq(0L);
        profile.player.setActionProgressMs(0L);
        if (spec.done() >= spec.qty()) {
            // 已经做完的格子(离线补算里落下的)直接作废,接着看下一件
            profile.queue.remove(0);
            startQueueHead(profile, nowMs);
            return;
        }
        ServiceJob running = profile.serviceSlot == null ? null : profile.serviceSlot.job();
        ServiceJob next;
        if (running != null && running.id().equals(spec.id()) && spec.startedAt() > 0) {
            // 上一次读档留下的运行态,时间锚点不能丢;老存档缺时段游标时只按已完成件数保守迁入
            long mergedProcessed = running.processed() == 0 && running.done() > 0
                    ? Math.min(running.qty(), running.done()) : serviceProcessed(running);
            next = running.processed() == 0 && running.done() > 0
                    ? new ServiceJob(running.id(), running.kind(), running.target(), running.qty(),
                            (int) Math.min(running.qty(), mergedProcessed),
                            running.perMs(), running.startedAt(), running.finishAt(), running.extra(), running.summary(),
                            running.runs(), mergedProcessed, running.partialMs(),
                            running.effBp())
                    : running;
            if (next.effBp() == null) {
                next = next.withEffBp(frozenServiceEffBp(profile, next.kind()));
            }
        } else {
            long unit = Math.max(1L, spec.perMs());
            long progress = Math.min(unit - 1, Math.max(0L, Math.max(head.progress(), spec.partialMs())));
            long processed = Math.clamp(spec.processed(), 0L, Math.max(0L, spec.qty()));
            if (processed == 0 && spec.done() > 0) {
                processed = Math.min(spec.qty(), spec.done());
            }
            long startedAt = nowMs - unit * processed - progress;
            int effBp = spec.effBp() != null ? spec.effBp() : frozenServiceEffBp(profile, spec.kind());
            next = new ServiceJob(spec.id(), spec.kind(), spec.target(), spec.qty(),
                    (int) Math.min(spec.qty(), processed),
                    unit, startedAt, startedAt + unit * Math.max(1, spec.qty()),
                    spec.extra(), spec.summary(), spec.runs(), processed, progress, effBp);
        }
        profile.serviceSlot = new ServiceSlot(next, profile.serviceSlot == null ? null : profile.serviceSlot.last());
        profile.player.setLastSettleAt(fromMillis(nowMs));
        saveServiceSlot(profile);
    }

    /** 普通动作与服务槽均空闲，此时才可按战斗队头的计时开战。 */
    private boolean queueIdle(Profile profile) {
        if (profile.player.getActionCode() != null) {
            return false;
        }
        return profile.serviceSlot == null || profile.serviceSlot.job() == null;
    }

    /** 队列本来空着(或队头是战斗)时,把第一格点亮;别抢正在做的活 */
    private void ensureQueueRunning(Profile profile) {
        if (!profile.queue.isEmpty() && queueIdle(profile)) {
            startQueueHead(profile);
        }
    }

    /**
     * 把在做的这一格收回队列并保留半件进度:挂机动作存 action_progress_ms,
     * 服务任务存已完成的件数 + 本件已走的毫秒,轮回来接着做。
     */
    private void captureRunningHead(Profile profile, long nowMs) {
        if (profile.queue.isEmpty()) {
            return;
        }
        QueueJob head = profile.queue.get(0);
        if (head.isService()) {
            ServiceJob job = profile.serviceSlot == null ? null : profile.serviceSlot.job();
            if (job != null) {
                long unit = Math.max(1L, job.perMs());
                ServicePlan plan = servicePlan(profile, job, nowMs);
                int done = Math.min(job.qty(), plan.done());
                long progress = Math.max(0L, Math.min(unit - 1, plan.partialMs()));
                ServiceJob spec = new ServiceJob(job.id(), job.kind(), job.target(), job.qty(), done,
                        unit, 0L, 0L, job.extra(), job.summary(), job.runs(), plan.processed(), progress, job.effBp());
                profile.queue.set(0, new QueueJob(null, job.qty(), done, null, null, null, null, progress, spec, null, head.entryId(), head.paced()));
            }
            profile.serviceSlot = new ServiceSlot(null, profile.serviceSlot == null ? null : profile.serviceSlot.last());
            saveServiceSlot(profile);
        } else if (head.battle()) {
            if (head.nextAt() != null) {
                profile.queue.set(0, head.battleClock(null, Math.max(0L, head.nextAt() - nowMs)));
            }
        } else {
            profile.queue.set(0, head.withProgress(nz(profile.player.getActionProgressMs())));
        }
        profile.player.setActionCode(null);
        profile.player.setActionSeq(0L);
        profile.player.setActionProgressMs(0L);
        profile.player.setLastSettleAt(fromMillis(nowMs));
    }

    /**
     * 立即执行某一格:把这件插到队头(同身份的先摘掉再插),原来在做的活退回队列并保留进度。
     * 身份:动作任务看 action,服务任务看 kind+target。
     * 队满时不拦开工:挤掉队尾那件(优先级最低,连同它攒的进度)给这件让位,正在做的队头不动。
     */
    private void pushToFront(Profile profile, QueueJob job) {
        int existing = findQueueJob(profile, job);
        if (existing > 0) {
            // 已经排在后面:把它攒下的件数/进度带上来,挪到队头继续(配装沿用这一格原选的)
            QueueJob old = profile.queue.remove(existing);
            job = old.resumeAction(job);
        } else if (existing < 0) {
            dropTailForFront(profile);
        }
        long nowMs = Instant.now().toEpochMilli();
        captureRunningHead(profile, nowMs);
        if (existing == 0 && !profile.queue.isEmpty()) {
            // 同一格正在做:只按新次数重开这一格,进度不丢(这次选了新配装就换掉,没选沿用原来的)
            QueueJob head = profile.queue.get(0);
            profile.queue.set(0, head.resumeAction(job));
        } else {
            profile.queue.add(0, job);
        }
        startQueueHead(profile);
        if (profile.player.getActionCode() == null && !profile.queue.isEmpty() && profile.queue.get(0).battle()) {
            startBattleQueue(profile, nowMs);
        }
        saveQueue(profile);
    }

    /**
     * 「立即执行」腾位:队满(或老档超格)时从队尾往下丢掉挤不下的那几件,给插到队头的新件让位。
     * 队头是正在做的那件,永远不动(队列至少 2 格,丢的都是后面等待的)。
     */
    private void dropTailForFront(Profile profile) {
        while (profile.queue.size() >= profile.queueSlots && profile.queue.size() > 1) {
            profile.queue.remove(profile.queue.size() - 1);
        }
    }

    /** 队列里同身份的格子:-1 没找到,0 就是队头,其余为下标 */
    private int findQueueJob(Profile profile, QueueJob job) {
        for (int i = 0; i < profile.queue.size(); i++) {
            QueueJob one = profile.queue.get(i);
            if (job.isService()) {
                if (one.isService() && sameServiceOrder(one.service(), job.service())) {
                    return i;
                }
            } else if (job.foodOrder() == null && one.foodOrder() == null
                    && job.action() != null && job.action().equals(one.action())) {
                return i;
            }
        }
        return -1;
    }

    /** 收工:结算后置为空闲(空闲时间不入账,last_settle_at 每读一次就前移);队列一并清空 */
    @Transactional
    public Map<String, Object> stop(Long userId, Long familyId, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        if (allowOp(userId, opId)) {
            profile.player.setActionCode(null);
            profile.player.setActionSeq(0L);
            profile.player.setActionProgressMs(0L);
            profile.player.setLastSettleAt(now());
            profile.queue.clear();
            dropServiceJob(profile);
            saveQueue(profile);
            playerMapper.updateProgress(profile.player);
        }
        return snapshot(profile, settle);
    }

    /** 收工也放弃在途服务任务的剩余件(已完成的件已由 advance 结清) */
    private void dropServiceJob(Profile profile) {
        if (profile.serviceSlot != null && profile.serviceSlot.job() != null) {
            profile.serviceSlot = new ServiceSlot(null, profile.serviceSlot.last());
            saveServiceSlot(profile);
        }
    }

    /** 卖物品换铜板:命中当天赶集行情且还有额度的部分按行情价,其余按内容表原价 */
    @Transactional
    public Map<String, Object> sell(Long userId, Long familyId, String itemCode, long qty, String mode, boolean queued, String opId) {
        Profile profile = load(userId, familyId);
        ItemDef item = content.item(itemCode);
        if (item == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "没有这个物品");
        }
        if (qty < 1 || qty > HomesteadTrade.MAX_QUANTITY) {
            throw new BizException(ResultCode.BAD_REQUEST, "一次可卖 1 到 9999 件");
        }
        boolean supply = "SUPPLY".equals(mode);
        long kitchenPrice = content.kitchenPrice(itemCode);
        if (supply) {
            if (kitchenPrice <= 0 || queued) throw new BizException(ResultCode.BAD_REQUEST, "请选择现有的食饮或底料供货");
        } else if (item.sellPrice() <= 0) {
            throw new BizException(ResultCode.BAD_REQUEST,
                    "BARGAIN".equals(mode) ? "这件物品不能议价出售" : "这件物品不能出售");
        }
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        if ("BARGAIN".equals(mode)) {
            return bargain(profile, settle, item, (int) qty, queued, opId);
        }
        HomesteadItem row = itemRow(profile, itemCode);
        long have = row == null ? 0L : nz(row.getQty());
        if (have < qty) {
            throw new BizException(ResultCode.BAD_REQUEST, "背包里没有这么多");
        }
        LocalDate today = LocalDate.now(ZONE);
        int used = marketUsed(profile.player, today);
        if (supply && qty > HomesteadConst.MARKET_QUOTA - used) {
            throw new BizException(ResultCode.BAD_REQUEST, "今日赶集余量不足");
        }
        HomesteadMarket.Sale sale = supply
                ? new HomesteadMarket.Sale(qty, 0, qty * kitchenPrice, 0, used + (int) qty)
                : HomesteadMarket.plan(HomesteadMarket.orders(today, content), used, item, qty);
        long paid = -1;
        if (allowOp(userId, opId)) {
            applyItems(profile, Map.of(), Map.of(itemCode, qty));
            // 行情与原价分段合计后才计加成，整笔计算一次，绝不逐件抹零。
            var bonus = effectiveBonus(profile, null, System.currentTimeMillis());
            var quote = HomesteadBonus.saleQuote(sale.coins(), bonus.sellBonusBp(), saleCarry(profile));
            paid = settleDirectSale(profile, quote);
            profile.player.setMarketDate(today);
            profile.player.setMarketUsed(sale.usedAfter());
            playerMapper.updateProgress(profile.player);
        }
        return saleSnapshot(profile, settle, paid, sale.coins());
    }

    /** 生活经验余数:复用稀有计数表(SELL_CARRY_BP 同机制),按玩家+归一技能独立存放 */
    private static final String XP_CARRY_PREFIX = "XPBP_";

    private static String xpCarryKey(String skillCode) {
        if (skillCode == null) {
            return null;
        }
        String skill = HomesteadTrade.sharedServiceSkill(skillCode.trim().toUpperCase(Locale.ROOT));
        return skill == null || skill.isEmpty() ? null : XP_CARRY_PREFIX + skill;
    }

    private long xpCarry(Profile profile, String skillCode) {
        String key = xpCarryKey(skillCode);
        if (key == null) {
            return 0L;
        }
        var row = profile.rareStats.get(key);
        return row == null ? 0L : Math.clamp(nz(row.getSince()), 0L, HomesteadConst.BP_BASE - 1L);
    }

    private void saveXpCarry(Profile profile, String skillCode, long carryBp) {
        String key = xpCarryKey(skillCode);
        if (key == null) {
            return;
        }
        long safe = Math.clamp(carryBp, 0L, HomesteadConst.BP_BASE - 1L);
        if (safe != xpCarry(profile, skillCode)) {
            saveRareCounter(profile, key, safe);
        }
    }

    private long saleCarry(Profile profile) {
        var row = profile.rareStats.get(SALE_CARRY);
        return row == null ? 0 : nz(row.getSince());
    }

    /** 直售只在实际成交时掷点。旧存档的卖价零头参与本次判定，此后不再积存。 */
    private long settleDirectSale(Profile profile, HomesteadBonus.SaleQuote quote) {
        long coins = HomesteadBonus.directCoins(quote,
                java.util.concurrent.ThreadLocalRandom.current().nextInt(HomesteadConst.BP_BASE));
        clearSaleCredit(profile);
        long before = nz(profile.player.getCoins());
        long after = clampCoins(before + coins);
        profile.player.setCoins(after);
        return after - before;
    }

    private Map<String, Object> saleSnapshot(Profile profile, HomesteadEngine.SettleResult settle, long paid, long base) {
        var result = snapshot(profile, settle);
        if (paid >= 0) result.put("saleCoins", paid);
        if (paid > base) result.put("saleExtra", paid - base);
        return result;
    }

    private void clearSaleCredit(Profile profile) {
        if (saleCarry(profile) != 0) saveRareCounter(profile, SALE_CARRY, 0L);
    }

    /** 议价出售:开工后按件慢慢卖,每件都按开工时的技能等级与副手加成掷点 */
    private Map<String, Object> bargain(Profile profile, HomesteadEngine.SettleResult settle,
                                        ItemDef item, int qty, boolean queued, String opId) {
        if (item.sellPrice() <= 0) {
            throw new BizException(ResultCode.BAD_REQUEST, "这件物品不能议价出售");
        }
        long userId = profile.player.getUserId();
        if (itemQty(profile, item.code()) < qty) {
            throw new BizException(ResultCode.BAD_REQUEST, "背包里没有这么多");
        }
        int tier = Math.max(1, content.tierOfItem(item.code()));
        if (allowOp(userId, opId)) {
            submitService(profile, HomesteadServiceTime.TRADE, item.code(), qty,
                    serviceMs(profile, HomesteadServiceTime.TRADE, tier), new LinkedHashMap<>(), queued);
        }
        return snapshot(profile, settle);
    }

    @Transactional
    public Map<String, Object> convert(Long userId, Long familyId, String itemCode, int qty, boolean queued, String opId) {
        return convert(userId, familyId, itemCode, null, qty, queued, opId);
    }

    @Transactional
    public Map<String, Object> convert(Long userId, Long familyId, String itemCode, String targetItemCode,
                                       int qty, boolean queued, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        if (qty < 1 || qty > HomesteadTrade.MAX_QUANTITY) {
            throw new BizException(ResultCode.BAD_REQUEST, "一次可换 1 到 9999 件");
        }
        var offers = directedSwapOffers(itemCode);
        if (offers.isEmpty()) {
            throw new BizException(ResultCode.BAD_REQUEST, "这件物品没有同阶换物对象");
        }
        int tier = Math.max(1, content.tierOfItem(itemCode));
        Map<String, Object> extra = new LinkedHashMap<>();
        long neededQty = qty;
        long neededCoins = HomesteadTrade.swapFee(tier);
        if (targetItemCode != null && !targetItemCode.isBlank()) {
            var offer = offers.stream().filter(row -> row.targetItemCode().equals(targetItemCode)).findFirst()
                    .orElseThrow(() -> new BizException(ResultCode.BAD_REQUEST, "只能换同阶可交易的普通物料"));
            if (!offer.legacy() && HomesteadTier.of(skillOf(profile, HomesteadTrade.TRADE).getLevel()) < tier) {
                throw new BizException(ResultCode.BAD_REQUEST, "交易等级还未解锁这阶换物");
            }
            neededQty = qty * offer.sourceQty();
            neededCoins = qty * offer.coins();
            extra.put("targetItemCode", offer.targetItemCode());
            extra.put("sourceQty", offer.sourceQty());
            extra.put("targetQty", offer.targetQty());
            extra.put("coins", offer.coins());
            extra.put("legacy", offer.legacy());
        } else {
            if (offers.stream().allMatch(HomesteadTrade.DirectedOffer::legacy)) {
                throw new BizException(ResultCode.BAD_REQUEST, "回收旧库存时请指定换取的新材料");
            }
            if (HomesteadTier.of(skillOf(profile, HomesteadTrade.TRADE).getLevel()) < tier) {
                throw new BizException(ResultCode.BAD_REQUEST, "交易等级还未解锁这阶换物");
            }
            if (randomSwapPool(itemCode).isEmpty()) {
                throw new BizException(ResultCode.BAD_REQUEST, "没有等价或低价货，请指定换物目标");
            }
            extra.put("ordinaryOnly", true);
        }
        if (nz(profile.player.getCoins()) < neededCoins) {
            throw new BizException(ResultCode.BAD_REQUEST, "铜板不够付换物手续费");
        }
        if (itemQty(profile, itemCode) < neededQty) {
            throw new BizException(ResultCode.BAD_REQUEST, "背包里没有这么多");
        }
        if (allowOp(userId, opId)) {
            submitService(profile, HomesteadServiceTime.CONVERT, itemCode, qty,
                    serviceMs(profile, HomesteadServiceTime.CONVERT, tier), extra, queued);
        }
        return snapshot(profile, settle);
    }

    private List<HomesteadTrade.DirectedOffer> directedSwapOffers(String itemCode) {
        ItemDef source = content.item(itemCode);
        var catalog = content.production();
        var replacement = catalog == null ? null : catalog.replacementMaterial(itemCode);
        if (source != null && replacement != null && !replacement.item().equals(itemCode)) {
            return List.of(new HomesteadTrade.DirectedOffer(replacement.item(), 1, 1, 0, true));
        }
        if (!ordinaryTradeItem(source)) return List.of();
        int tier = content.tierOfItem(itemCode);
        return content.swapPool(itemCode).stream()
                .map(content::item).filter(this::ordinaryTradeItem)
                .map(target -> HomesteadTrade.directedOffer(target.code(), source.sellPrice(), target.sellPrice(), tier))
                .toList();
    }

    // 旧客户端的随机换物每次只扣一件，不得绕过定向换物的价差。
    private List<String> randomSwapPool(String code) {
        long value = content.sellPrice(code);
        return directedSwapOffers(code).stream()
                .filter(row -> !row.legacy() && content.sellPrice(row.targetItemCode()) <= value)
                .map(HomesteadTrade.DirectedOffer::targetItemCode).toList();
    }

    private boolean ordinaryTradeItem(ItemDef item) {
        return item != null && item.sellPrice() > 0 && !item.rareDrop() && item.serviceSkill() == null
                && content.ordinaryTradeItem(item.code())
                && (ItemDef.CAT_MATERIAL.equals(item.category()) || ItemDef.CAT_PRODUCT.equals(item.category()));
    }

    @Transactional
    public Map<String, Object> wild(Long userId, Long familyId) {
        return wildView(expansionProfile(userId, familyId, "WILD"));
    }

    private Profile expansionProfile(Long userId, Long familyId, String code) {
        var profile = load(userId, familyId);
        int power = HomesteadBonus.powerOf(content, wornList(profile), crownedSets(profile));
        if (!expansions(profile, power).get(code).get("open").equals(true))
            throw new BizException(ResultCode.BAD_REQUEST, "尚未达到游历条件");
        return profile;
    }

    private Map<String, Map<String, Object>> expansions(Profile profile, int power) {
        int lowest = content.skills().stream().filter(def -> "gather".equals(def.group()) || "process".equals(def.group()))
                .mapToInt(def -> skillOf(profile, def.code()).getLevel()).min().orElse(0);
        var progress = profile.upgrades;
        // 日常采集、战斗和探险也会推进手札或探路版本，不能据此判定已进入玩法。
        boolean trail = HomesteadTrailBook.delivered(progress) > 0 || progress.keySet().stream().anyMatch(key ->
                key.startsWith("TRAIL_LEFT_") || key.startsWith("TRAIL_SPENT_") || key.startsWith("TRAIL_CAMP_")
                        || key.startsWith("TRAIL_RANK_"));
        boolean wild = progress.keySet().stream().anyMatch(key -> key.startsWith("WILD_")
                && !key.startsWith("WILD_SCOUT_") && !"WILD_REV".equals(key));
        return Map.of("TRAIL", gate(progress, "TRAIL", power, 30, trail),
                "WILD", gate(progress, "WILD", power, 150, wild),
                "RIVER", gate(progress, "RIVER", lowest, 13, HomesteadRiver.revision(progress) > 0));
    }

    private Map<String, Object> gate(Map<String, Integer> progress, String code, int value, int need, boolean started) {
        return Map.of("open", started || value >= need || progress.containsKey("OPEN_" + code),
                "value", value, "need", need);
    }

    private Set<String> wildGear(Profile profile) {
        var result = new HashSet<String>();
        for (var wear : profile.wear) {
            if (wear.getGearId() == null) continue;
            var row = gearById(profile, wear.getGearId());
            if (row != null && row.getGearCode().startsWith("WILD_GEAR_")) result.add(row.getGearCode());
        }
        return result;
    }

    private Map<String, Object> wildView(Profile profile) {
        var progress = profile.upgrades;
        var active = HomesteadTrail.supply(progress, Set.of());
        var equipped = wildGear(profile);
        var loadout = combatLoadout(profile);
        var slots = configuredSkills(profile).stream().map(content::battleSkill).toList();
        var out = new LinkedHashMap<String, Object>();
        out.put("version", HomesteadWild.version(progress));
        out.put("maps", HomesteadWild.maps(content, progress, learnedCraftBlueprints(profile).keySet()));
        var refineXp = new LinkedHashMap<Integer, HomesteadWild.RefineXp>();
        for (int id = 0; id < content.wilds().enemies().size(); id++) {
            var skill = skillOf(profile, HomesteadWild.refine(id).skill());
            refineXp.put(id, HomesteadWild.refineXp(content, id, skill.getLevel(), nz(skill.getXp())));
        }
        out.put("refineXp", refineXp);
        out.put("styles", HomesteadWild.STYLES.stream()
                .map(style -> HomesteadWild.describe(style, progress, loadout, equipped, slots, active)).toList());
        if (active != null) out.put("supply", Map.of("skill", active.skill(), "charges", active.charges(),
                "bossOnly", active.bossOnly(), "carryWins", progress.getOrDefault("TRAIL_WINS_" + active.skill(), 0)));
        out.put("recovery", progress.getOrDefault("TRAIL_CAMP_ENHANCE", 0) > 0);
        return out;
    }

    @Transactional
    public Map<String, Object> visitWild(Long userId, Long familyId, HomesteadWildDTO dto, String opId) {
        var profile = expansionProfile(userId, familyId, "WILD");
        boolean current = dto.version() == HomesteadWild.version(profile.upgrades);
        var settle = advance(profile, familyId);
        HomesteadCampaign.Report report = null;
        HomesteadWild.Receipt receipt = null;
        int quantity = dto.quantity() == null ? 1 : dto.quantity();
        if (quantity != 1 && !"REFINE".equals(dto.action())) {
            throw new BizException(ResultCode.BAD_REQUEST, "只有战利品炼成可指定组数");
        }
        boolean trek = "TREK".equals(dto.action());
        if ((trek || "FIGHT".equals(dto.action())) && dto.sequence() != profile.campaign.seq) {
            // 同一序号只重放同一场。其他端已改变战况时仅返回新快照，由玩家重新确认。
            report = profile.campaign.reports.stream().filter(r -> r.sequence() == dto.sequence()
                    && ("WILD_" + dto.target() + "_" + dto.branch() + (trek ? "_TREK" : "")).equals(r.region())
                    && !r.waves().isEmpty() && r.waves().getFirst().wild() != null
                    && dto.style().equals(r.waves().getFirst().wild().style())
                    && dto.meal() == r.waves().getFirst().wild().meal()).findFirst()
                    .orElse(null);
        } else if (current && allowOp(userId, opId)) {
            try {
                switch (dto.action()) {
                    case "COOK" -> {
                        var style = HomesteadWild.style(dto.target());
                        int stock = profile.upgrades.getOrDefault(style.stockKey(), 0);
                        if (stock > 996) throw new IllegalArgumentException("该食盒最多存放 999 份");
                        exchangeWild(profile, style.cost(), Map.of());
                        profile.upgrades.put(style.stockKey(), stock + 3);
                        receipt = new HomesteadWild.Receipt("备好" + style.food() + " ×3。", style.foodEn() + " ×3 prepared.");
                    }
                    case "REFINE" -> {
                        int id = Integer.parseInt(dto.target());
                        var exchange = HomesteadWild.refine(id, quantity);
                        exchangeWild(profile, exchange.cost(), exchange.reward());
                        var row = skillOf(profile, exchange.skill());
                        long xp = HomesteadWild.refineXp(content, id, row.getLevel(), nz(row.getXp())).amount(quantity);
                        grantServiceExperience(profile, row, xp);
                        advanceWeekly(profile, exchange.skill(), quantity);
                        var skill = content.skill(exchange.skill());
                        receipt = new HomesteadWild.Receipt("已炼成 " + quantity + " 组"
                                + (xp > 0 ? " · " + skill.name() + "经验 +" + xp : ""),
                                "Refined ×" + quantity + (xp > 0 ? " · " + skill.nameEn() + " XP +" + xp : ""));
                    }
                    case "FIGHT", "TREK" -> report = runWild(profile, dto);
                    default -> throw new IllegalArgumentException("未知的奇境操作");
                }
            } catch (IllegalArgumentException ex) {
                throw new BizException(ResultCode.BAD_REQUEST, ex instanceof NumberFormatException ? "奇境目标不正确" : ex.getMessage());
            }
            HomesteadWild.touch(profile.upgrades);
            if (profile.trailChanged) {
                HomesteadTrail.touch(profile.upgrades);
                profile.trailChanged = false;
            }
            profile.questMeta.setUpgrades(objectMapper.writeValueAsString(profile.upgrades));
            questMetaMapper.updateById(profile.questMeta);
        }
        var result = snapshot(profile, settle);
        result.put("wild", wildView(profile));
        if (report != null) result.put("battleReport", report);
        if (receipt != null) result.put("wildReceipt", receipt);
        return result;
    }

    private void exchangeWild(Profile profile, Map<String, Long> cost, Map<String, Long> reward) {
        for (var input : cost.entrySet()) {
            if (input.getValue() <= 0 || itemQty(profile, input.getKey()) < input.getValue())
                throw new IllegalArgumentException("奇境备料不足");
        }
        for (var item : reward.entrySet()) {
            if (item.getValue() <= 0 || content.item(item.getKey()) == null
                    || item.getValue() > HomesteadConst.MAX_ITEM_QTY - itemQty(profile, item.getKey()))
                throw new IllegalArgumentException("战利品超过库存上限");
        }
        applyItems(profile, reward, cost);
    }

    private HomesteadCampaign.Report runWild(Profile profile, HomesteadWildDTO dto) {
        var route = HomesteadWild.route(Integer.parseInt(dto.target()));
        var style = HomesteadWild.style(dto.style());
        var progress = profile.upgrades;
        var trek = "TREK".equals(dto.action()) ? HomesteadWild.trek(route, progress) : null;
        if (trek != null && !trek.open()) throw new IllegalArgumentException("先走通本地一条奇境路线");
        var leg = trek == null ? null : trek.leg(dto.branch());
        var path = leg == null ? route.path(dto.branch()) : List.of(leg.foe());
        int fee = leg == null ? route.fee() : leg.fee();
        var journal = profile.campaign;
        requireAlive(profile);
        if (nz(profile.player.getCoins()) < fee) throw new IllegalArgumentException("奇境入场铜板不足");
        if (leg != null) exchangeWild(profile, leg.cost(), Map.of());
        if (dto.meal() && progress.getOrDefault(style.stockKey(), 0) < 1)
            throw new IllegalArgumentException("请先备好所选食盒");
        if (dto.meal()) progress.merge(style.stockKey(), -1, Integer::sum);
        boolean scout = progress.getOrDefault(route.scoutKey(), 0) > 0;
        if (scout) progress.merge(route.scoutKey(), -1, Integer::sum);
        long at = Instant.now().toEpochMilli();
        captureRunningHead(profile, at);
        saveQueue(profile);
        long userId = profile.player.getUserId();
        String region = route.code(dto.branch()) + (leg == null ? "" : "_TREK");
        long seed = HomesteadEngine.mix64(userId ^ ((long) region.hashCode() << 32) ^ journal.seq);
        profile.player.setCoins(nz(profile.player.getCoins()) - fee);
        var equipped = combatLoadout(profile);
        // 先检查穿戴，食盒和战备的临时属性不能重复充当装备条件。
        boolean hasGear = style.gearReady(equipped, wildGear(profile));
        boolean hasSkill = style.artReady(configuredSkills(profile).stream().map(content::battleSkill).toList());
        var loadout = dto.meal() ? style.dine(equipped) : equipped;
        var carry = carrySnapshot(profile);
        ActionDef first = content.wilds().enemy(path.getFirst());
        battleDrink(profile, userId, first);
        int power = effectiveBonus(profile, first, at).powerBp() + (scout ? 2000 : 0);
        var waves = new ArrayList<HomesteadCampaign.Wave>();
        var fresh = new ArrayList<String>();
        var learned = learnedCraftBlueprints(profile);
        var loot = new LinkedHashMap<String, Long>();
        long xp = 0;
        int clearedLevel = 1;
        beginBattle(profile, "DUNGEON", region, null, battleSchool(loadout), at);
        for (int id : path) {
            boolean boss = id % 4 == 3;
            boolean ward = boss && "A".equals(dto.branch());
            var target = content.wilds().enemy(id);
            var active = HomesteadTrail.supply(progress, Set.of());
            int links = style.links(hasGear, hasSkill, dto.meal(), active, boss);
            var context = new HomesteadWildCombat.Context(id, style.code(), links, ward);
            var foe = HomesteadWild.opponent(content, id, leg == null ? 100 : leg.strength());
            var plan = battlePlan(profile, loadout);
            var result = fight(profile, List.of(foe), target.code(), target.battle().name(), power, plan,
                    loadout, HomesteadEngine.mix64(seed + waves.size()), HomesteadDuel.maxHp(loadout), at,
                    boss, route.tier(), HomesteadDuel.MAX_EVENTS, context).outcome();
            var trace = new HomesteadCampaign.WildUse(style.code(), links, dto.meal(), ward, scout,
                    context.enemyTriggers(), context.styleTriggers());
            waves.add(new HomesteadCampaign.Wave(target.code(), boss, result, profile.waveSupply, trace));
            var replay = objectMapper.convertValue(trace, new TypeReference<LinkedHashMap<String, Object>>() {});
            replay.put("pulses", context.pulses());
            profile.battleWaves.getLast().put("wild", replay);
            if (!result.won()) break;
            clearedLevel = Math.max(clearedLevel, target.level());
            xp += target.xp();
            long waveSeed = HomesteadEngine.mix64(seed + waves.size() - 1);
            dropBooks(profile, target.code(), waveSeed, HomesteadFinds.bookPpm(boss, false, 10_000), loot);
            if (leg == null) {
                HomesteadWild.victory(progress, learned, route, dto.branch(), id, loot, fresh,
                        HomesteadFinds.draw(waveSeed, "WILD"));
            } else {
                HomesteadWild.finishLeg(route, dto.branch(), progress, loot);
                fresh.addAll(leg.learn(learned, HomesteadFinds.draw(waveSeed, "WILD_TREK")));
            }
            if (boss) journal.bossKills++;
        }
        boolean won = waves.getLast().result().won();
        if (!fresh.isEmpty()) profile.player.setCraftBlueprints(objectMapper.writeValueAsString(learned));
        xp = xp * (10000 + loadout.stats().value(CombatStat.XP_BONUS)) / 10000;
        var professionXp = xp > 0 ? profile.professions.grant(xp, true, loadout.weapon(), content,
                HomesteadBonus.professionXpBp(content, buildingLevels(profile)), clearedLevel) : Map.<String, Long>of();
        xp = trainingTotal(professionXp);
        profile.battle.put("professionXp", professionXp);
        flushMeals(profile);
        var consumed = carryConsumed(profile, carry);
        exchangeWild(profile, Map.of(), loot);
        profile.player.setTotalBattles(nz(profile.player.getTotalBattles()) + waves.size());
        profile.player.setTotalWins(nz(profile.player.getTotalWins()) + waves.size() - (won ? 0 : 1));
        var report = new HomesteadCampaign.Report(region, null, journal.seq, at, won, waves, loot, null,
                0L, xp, professionXp, "NORMAL", null, consumed, fresh);
        journal.record(report);
        journal.seq++;
        saveCampaign(profile);
        saveBattle(profile);
        playerMapper.updateProgress(profile.player);
        startQueueHead(profile);
        saveQueue(profile);
        return report;
    }

    private Set<String> trailGear(Profile profile) {
        var codes = new java.util.HashSet<String>();
        for (var wear : profile.wear) {
            if (wear.getGearId() == null) continue;
            var row = gearById(profile, wear.getGearId());
            if (row == null) continue;
            var blueprint = content.crafting().blueprintFor(row.getGearCode());
            if (blueprint != null && HomesteadCrafting.TRAIL.equals(blueprint.source())) codes.add(row.getGearCode());
        }
        return codes;
    }

    @Transactional
    public Map<String, Object> trail(Long userId, Long familyId) {
        var profile = expansionProfile(userId, familyId, "TRAIL");
        return HomesteadTrail.view(content, profile.upgrades, trailGear(profile));
    }

    @Transactional
    public Map<String, Object> visitTrail(Long userId, Long familyId, HomesteadTrailDTO dto, String opId) {
        var profile = expansionProfile(userId, familyId, "TRAIL");
        // 对照加锁时的版本。当前请求补结的工作不应使它自己的交付失效。
        boolean current = dto.version() == HomesteadTrail.version(profile.upgrades);
        var settle = advance(profile, familyId);
        HomesteadTrailBook.Prize receipt = null;
        if (current && allowOp(userId, opId)) {
            var progress = new LinkedHashMap<>(profile.upgrades);
            try {
                receipt = HomesteadTrail.act(content, progress, dto.action(), dto.target(), dto.quantity());
            } catch (IllegalArgumentException ex) {
                throw new BizException(ResultCode.BAD_REQUEST, ex.getMessage());
            }
            for (var item : receipt.cost().entrySet()) {
                if (item.getValue() <= 0 || itemQty(profile, item.getKey()) < item.getValue())
                    throw new BizException(ResultCode.BAD_REQUEST, "巡山物资不足");
            }
            for (var reward : receipt.reward().entrySet()) {
                long total = itemQty(profile, reward.getKey()) - receipt.cost().getOrDefault(reward.getKey(), 0L);
                if (reward.getValue() <= 0 || content.item(reward.getKey()) == null
                        || reward.getValue() > HomesteadConst.MAX_ITEM_QTY - total)
                    throw new BizException(ResultCode.BAD_REQUEST, "巡山回礼超过库存上限");
            }
            if (receipt.blueprint() != null) {
                var blueprint = content.crafting().blueprint(receipt.blueprint());
                if (blueprint == null || !HomesteadCrafting.TRAIL.equals(blueprint.source()))
                    throw new IllegalStateException("缺少巡山图样 " + receipt.blueprint());
                long draw = HomesteadFinds.draw(userId, blueprint.code());
                if (awardPattern(profile, List.of(blueprint.code()), HomesteadCrafting.TRAIL, draw, HomesteadFinds.SPECIAL).isEmpty()) {
                    receipt = new HomesteadTrailBook.Prize(null, receipt.cost(), receipt.reward(), receipt.message(), receipt.messageEn());
                } else {
                    playerMapper.updateProgress(profile.player);
                }
            }
            applyItems(profile, Map.of(), receipt.cost());
            applyItems(profile, receipt.reward(), Map.of());
            profile.upgrades = progress;
            profile.trailChanged = true;
            saveTrail(profile);
        }
        var result = snapshot(profile, settle);
        result.put("trail", HomesteadTrail.view(content, profile.upgrades, trailGear(profile)));
        if (receipt != null) result.put("trailReceipt", receipt);
        return result;
    }

    private void saveTrail(Profile profile) {
        if (!profile.trailChanged) return;
        HomesteadTrail.touch(profile.upgrades);
        profile.questMeta.setUpgrades(objectMapper.writeValueAsString(profile.upgrades));
        questMetaMapper.updateById(profile.questMeta);
        profile.trailChanged = false;
    }

    @Transactional
    public Map<String, Object> river(Long userId, Long familyId) {
        return HomesteadRiver.view(riverContext(expansionProfile(userId, familyId, "RIVER")));
    }

    // Only called inside the dev service's guarded transaction. Leave the live board intact.
    Map<String, Object> adjustDevVoyage(Long userId, Long familyId, Integer addShells) {
        var profile = expansionProfile(userId, familyId, "RIVER");
        var progress = profile.upgrades;
        if (addShells == null) {
            progress.remove("VOY_USED");
        } else {
            int balance = progress.getOrDefault("VOY_SHELLS", 0);
            if (balance > Integer.MAX_VALUE - addShells)
                throw new BizException(ResultCode.BAD_REQUEST, "渡贝数量超出上限");
            progress.put("VOY_SHELLS", balance + addShells);
        }
        progress.put("QUAY_REV", Math.incrementExact(HomesteadRiver.revision(progress)));
        profile.questMeta.setUpgrades(objectMapper.writeValueAsString(progress));
        questMetaMapper.updateById(profile.questMeta);
        var result = snapshot(profile, advance(profile, familyId));
        result.put("river", HomesteadRiver.view(riverContext(profile)));
        return result;
    }

    private HomesteadRiver.Context riverContext(Profile profile) {
        int day = Math.toIntExact(LocalDate.now(ZoneId.of("Asia/Shanghai")).toEpochDay());
        long now = System.currentTimeMillis();
        var gear = combatLoadout(profile);
        var worn = wornList(profile);
        var hands = new HomesteadVoyageChallenge.Hands(action -> {
            var skill = skillOf(profile, action.skill());
            return new HomesteadVoyageChallenge.Work(skill.getLevel(), nz(skill.getXp()),
                    effectiveBonus(profile, action, now), HomesteadWorkArts.find(content, action.skill(), worn));
        }, gear, battlePlan(profile, gear));
        return new HomesteadRiver.Context(content, profile.upgrades, qtyMap(profile.items), profile.player.getUserId(),
                day, learnedCraftBlueprints(profile).keySet(), hands);
    }

    @Transactional
    public Map<String, Object> visitRiver(Long userId, Long familyId, HomesteadRiverDTO dto, String opId) {
        Profile profile = expansionProfile(userId, familyId, "RIVER");
        var settle = advance(profile, familyId);
        var context = riverContext(profile);
        HomesteadRiver.Change receipt = null;
        Map<String, Long> riverProfessionXp = Map.of();
        if (HomesteadRiver.revision(profile.upgrades) == dto.version() && context.day() == dto.day() && allowOp(userId, opId)) {
            try {
                receipt = HomesteadRiver.act(context, dto.version(), dto.day(), dto.action(), dto.target(), dto.quantity());
            } catch (IllegalArgumentException ex) {
                throw new BizException(ResultCode.BAD_REQUEST, ex.getMessage());
            }
            applyItems(profile, Map.of(), receipt.cost());
            applyItems(profile, receipt.reward(), Map.of());
            var report = receipt.challenge();
            if (report != null && report.won() && report.xp() > 0) {
                var job = report.brief().job();
                if (job != null) {
                    grantServiceExperience(profile, skillOf(profile, job.skill()), report.xp());
                } else {
                    riverProfessionXp = profile.professions.grant(report.xp(), true, context.hands().gear().weapon(), content,
                            HomesteadBonus.professionXpBp(content, buildingLevels(profile)), report.brief().level());
                    profile.player.setProfessions(profile.professions.write(objectMapper));
                    playerMapper.updateProgress(profile.player);
                }
            }
            if (receipt.blueprint() != null) {
                var learned = learnedCraftBlueprints(profile);
                if (learned.putIfAbsent(receipt.blueprint(), HomesteadCrafting.RIVER) == null) {
                    profile.player.setCraftBlueprints(objectMapper.writeValueAsString(learned));
                    playerMapper.updateProgress(profile.player);
                }
            }
            profile.questMeta.setUpgrades(objectMapper.writeValueAsString(profile.upgrades));
            questMetaMapper.updateById(profile.questMeta);
        }
        var result = snapshot(profile, settle);
        result.put("river", HomesteadRiver.view(riverContext(profile)));
        if (receipt != null) result.put("riverReceipt", receipt);
        if (!riverProfessionXp.isEmpty()) result.put("riverProfessionXp", riverProfessionXp);
        return result;
    }

    @Transactional
    public Map<String, Object> readStars(Long userId, Long familyId, String routeCode, String opId) {
        Profile profile = load(userId, familyId);
        var settle = advance(profile, familyId);
        var route = requireStarRoute(profile, routeCode);
        if (allowOp(userId, opId)) {
            var cost = Map.of(route.sky().recordItem(), 1L);
            requireItemsOwned(profile, cost);
            applyItems(profile, Map.of(route.mapItem(), 1L), cost);
        }
        return snapshot(profile, settle);
    }

    @Transactional
    public Map<String, Object> visitStars(Long userId, Long familyId, String routeCode, String opId) {
        Profile profile = load(userId, familyId);
        var settle = advance(profile, familyId);
        var route = requireStarRoute(profile, routeCode);
        launchExpedition(profile, userId, route.region(), route, null, opId);
        return snapshot(profile, settle);
    }

    private HomesteadStarRoutes.Route requireStarRoute(Profile profile, String code) {
        var route = HomesteadStarRoutes.find(code);
        if (route == null || skillOf(profile, HomesteadStarRoutes.SKILL).getLevel() < route.level()) {
            throw new BizException(ResultCode.BAD_REQUEST, "星图路线尚未解锁");
        }
        return route;
    }

    private String starRewardItem(HomesteadStarRoutes.Route route) {
        var current = content.production().replacementMaterial(route.rewardItem());
        return current == null ? route.rewardItem() : current.item();
    }

    private void requireItemsOwned(Profile profile, Map<String, Long> needed) {
        needed.forEach((code, qty) -> {
            if (itemQty(profile, code) < qty) {
                throw new BizException(ResultCode.BAD_REQUEST, "观测记录或寻访所需物品不足");
            }
        });
    }

    private void recordServiceAttempts(HomesteadEnhanceStat stat, int attempts, int failures) {
        stat.setAttemptSeq(nz(stat.getAttemptSeq()) + attempts);
        stat.setTotalAttempts(nz(stat.getTotalAttempts()) + attempts);
        stat.setTotalFails(nz(stat.getTotalFails()) + failures);
        if (stat.getId() == null) {
            enhanceStatMapper.insert(stat);
        } else {
            enhanceStatMapper.updateById(stat);
        }
    }

    private Map<String, Long> grantFind(Profile profile, HomesteadServiceFind service, int tier, long units) {
        if (units <= 0) return Map.of();
        String item = service.code(tier);
        long userId = profile.player.getUserId();
        var stat = enhanceStatOf(profile, userId, OWNER_SERVICE, item);
        long count = service.quantity(userId, tier, nz(stat.getAttemptSeq()), units);
        recordServiceAttempts(stat, Math.toIntExact(units), 0);
        if (count == 0) return Map.of();
        var reward = Map.of(item, count);
        applyItems(profile, reward, Map.of());
        return reward;
    }

    /**
     * 服务类工作(换物/议价/强化没有动作可掷)的技能精华:按份额独立掷点,
     * 种子取 job id + 时段序号,段内按份额序号错位;刷新分段或批量补齐都得到同一批结果。
     * 每份固定 1 个,ESSENCE 只放大概率。
     */
    private Map<String, Long> grantServiceEssence(Profile profile, ServiceJob job, String skillCode, int tier,
                                                  int units, HomesteadBonus.Bonus svc) {
        if (units <= 0 || skillCode == null) {
            return Map.of();
        }
        String code = content.essenceItem(skillCode);
        if (code == null) {
            return Map.of();
        }
        int ppm = HomesteadEngine.scaledPpm(
                content.essencePpm(skillCode, Math.max(1, tier), Math.max(1L, job.perMs())),
                svc == null ? 0 : svc.essenceBp());
        if (ppm <= 0) {
            return Map.of();
        }
        int effBp = serviceJobEffBp(profile, job);
        long slot = serviceProcessed(job);
        int remaining = units;
        long found = 0;
        int guard = 0;
        long slots = Math.max(1L, job.qty());
        while (remaining > 0 && guard++ <= slots) {
            int slotShares = serviceSlotUnits(job, slot, effBp);
            int take = Math.min(remaining, slotShares);
            long seed = HomesteadEngine.serviceSeed(job.id(), slot + 1L);
            for (int i = 0; i < take; i++) {
                if (HomesteadEngine.essenceHit(seed, i, ppm)) {
                    found++;
                }
            }
            remaining -= take;
            slot++;
        }
        if (remaining > 0) {
            long seed = HomesteadEngine.serviceSeed(job.id(), slot + 1L);
            for (int i = 0; i < remaining; i++) {
                if (HomesteadEngine.essenceHit(seed, i, ppm)) {
                    found++;
                }
            }
        }
        if (found == 0) {
            return Map.of();
        }
        Map<String, Long> items = Map.of(code, found);
        applyItems(profile, items, Map.of());
        return items;
    }

    private List<String> redemptionOptions(ItemDef token) {
        if (token.serviceSkill() == null || "TRADE".equals(token.serviceSkill())) return List.of();
        return content.items().stream().filter(item -> ItemDef.CAT_MATERIAL.equals(item.category())
                && item.sellPrice() > 0 && content.tierOfItem(item.code()) == token.serviceTier()
                && !content.swapPool(item.code()).isEmpty()).map(ItemDef::code).toList();
    }

    @Transactional
    public Map<String, Object> redeemFind(Long userId, Long familyId, String tokenCode, String target, boolean queued, String opId) {
        Profile profile = load(userId, familyId);
        var settle = advance(profile, familyId);
        ItemDef token = content.item(tokenCode);
        if (token == null || !redemptionOptions(token).contains(target)) {
            throw new BizException(ResultCode.BAD_REQUEST, "请选择可兑换的同阶材料");
        }
        if (itemQty(profile, target) >= HomesteadConst.MAX_ITEM_QTY) {
            throw new BizException(ResultCode.BAD_REQUEST, "这种材料已经存满了");
        }
        if (itemQty(profile, token.code()) < 1) {
            throw new BizException(ResultCode.BAD_REQUEST, "这种服务特产不够");
        }
        if (allowOp(userId, opId)) {
            Map<String, Object> extra = new LinkedHashMap<>();
            extra.put("target", target);
            submitService(profile, HomesteadServiceTime.REDEEM, token.code(), 1,
                    HomesteadServiceTime.baseMs(HomesteadServiceTime.REDEEM, 1), extra, queued);
        }
        return snapshot(profile, settle);
    }

    private void payWorkshop(Profile profile, long coins, List<ActionDef.ItemAmount> materials,
                             boolean useFind, HomesteadServiceFind find, int tier) {
        if (useFind) {
            var alternate = find.recipe(content, tier, coins, materials);
            if (alternate == null) throw new BizException(ResultCode.BAD_REQUEST, "这张配方没有可替换的辅料");
            coins = alternate.coins();
            materials = alternate.materials();
        }
        var need = checkCost(profile, coins, currentIngredients(profile, materials));
        applyItems(profile, Map.of(), need);
        profile.player.setCoins(clampCoins(nz(profile.player.getCoins()) - coins));
    }

    private void grantServiceExperience(Profile profile, HomesteadSkill skill, long gain) {
        int previous = skill.getLevel();
        if (previous >= content.maxLevel()) {
            // 满级不再保留或积累可用经验,物件照常发放
            if (nz(skill.getXp()) != 0) {
                skill.setXp(0L);
                skillMapper.updateById(skill);
            }
            saveXpCarry(profile, skill.getSkillCode(), 0L);
            return;
        }
        if (gain < 0) {
            gain = 0;
        }
        int level = previous;
        long xp = nz(skill.getXp()) + gain;
        while (level < content.maxLevel() && xp >= content.xpForNextLevel(level)) {
            xp -= content.xpForNextLevel(level);
            level++;
        }
        skill.setLevel(level);
        skill.setXp(level < content.maxLevel() ? xp : 0L);
        skillMapper.updateById(skill);
        if (level >= content.maxLevel()) {
            saveXpCarry(profile, skill.getSkillCode(), 0L);
        }
        awardLevelUps(profile.player.getUserId(), profile.player.getFamilyId(), level - previous);
    }

    /**
     * 服务经验按该技能的经验加成累计余数,返回本次真正入账的经验。
     * 满级不积累余数;基础经验为 0 时不发经验、不动余数。报价/规则计算不会调用这里。
     */
    private long serviceXp(Profile profile, String skillCode, long base) {
        if (base <= 0 || skillCode == null) {
            return 0L;
        }
        HomesteadSkill skill = skillOf(profile, skillCode);
        if (skill.getLevel() >= content.maxLevel()) {
            saveXpCarry(profile, skillCode, 0L);
            return 0L;
        }
        int bp = serviceBonus(profile, skillCode).xpBp();
        HomesteadEngine.XpGrant grant = HomesteadEngine.xpGrant(base, bp, xpCarry(profile, skillCode), 1L);
        saveXpCarry(profile, skillCode, grant.carryBp());
        return creditableExperience(skill, grant.xp());
    }

    /** 周常预览和实际工作均只报能入账的部分。 */
    private long creditableExperience(HomesteadSkill skill, long reward) {
        long room = -nz(skill.getXp());
        for (int level = skill.getLevel(); level < content.maxLevel() && room < reward; level++) {
            room += content.xpForNextLevel(level);
        }
        return Math.clamp(reward, 0L, Math.max(0L, room));
    }

    /** 强化一手的实际成本(含强化技能的节约加成) */
    private ServiceCost enhanceCost(Profile profile, EnhanceDef.Level row) {
        if (row == null) {
            return new ServiceCost(0L, List.of());
        }
        int saveBp = serviceBonus(profile, HomesteadTrade.ENHANCE).saveBp();
        if (saveBp <= 0) {
            return new ServiceCost(row.coins(), currentIngredients(profile, row.materials()));
        }
        long coins = row.coins() * (HomesteadConst.BP_BASE - saveBp) / HomesteadConst.BP_BASE;
        List<ActionDef.ItemAmount> mats = new ArrayList<>(row.materials().size());
        for (ActionDef.ItemAmount m : row.materials()) {
            mats.add(ActionDef.ItemAmount.of(m.item(), m.qty() - m.qty() * saveBp / HomesteadConst.BP_BASE));
        }
        return new ServiceCost(coins, currentIngredients(profile, mats));
    }

    private record ServiceCost(long coins, List<ActionDef.ItemAmount> materials) {
    }

    /** 制造 / 升级工具:一门技能一件,tier 0→9,配方逐阶换更高档材料 */
    @Transactional
    public Map<String, Object> craftTool(Long userId, Long familyId, String toolCode, Integer expectedTier, boolean useFind, boolean queued, String opId) {
        return craftTool(userId, familyId, toolCode, expectedTier, useFind, null, queued, opId);
    }

    @Transactional
    public Map<String, Object> craftTool(Long userId, Long familyId, String toolCode, Integer expectedTier,
                                         boolean useFind, HomesteadCraftSelections selections, boolean queued, String opId) {
        return craftTool(userId, familyId, toolCode, expectedTier, useFind, selections, false, queued, opId);
    }

    @Transactional
    public Map<String, Object> craftTool(Long userId, Long familyId, String toolCode, Integer expectedTier,
                                         boolean useFind, HomesteadCraftSelections selections, boolean replace,
                                         boolean queued, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        var workHand = HomesteadWorkHand.find(toolCode);
        if (workHand != null) {
            if (replace || (selections != null && !selections.materials().isEmpty())) {
                throw new BizException(ResultCode.BAD_REQUEST, "这件副手工具没有选料工位");
            }
            return craftWorkHand(profile, settle, workHand, expectedTier, queued, opId);
        }
        ToolDef tool = content.tool(toolCode);
        if (!craftableTool(tool)) throw new BizException(ResultCode.BAD_REQUEST, "没有可用的工具图样");
        int tier = toolTier(profile, toolCode);
        if (expectedTier != null && expectedTier != tier) return snapshot(profile, settle);
        if (replace && (tier == 0 || expectedTier == null || useFind || selections == null || selections.materials().isEmpty())) {
            throw new BizException(ResultCode.BAD_REQUEST, "换料时须指定已有工具的当前阶和新辅材，不能使用发现物");
        }
        if (pending(profile, "TOOL", toolCode)) return snapshot(profile, settle);
        if (serviceBusy(profile, HomesteadServiceTime.TOOL, toolCode)) return snapshot(profile, settle);
        int target = replace ? tier : tier + 1;
        ToolDef.ToolStep step = tool.nextStep(target - 1);
        if (step == null) throw new BizException(ResultCode.BAD_REQUEST, "这件工具已经升到顶了");
        String workshop = HomesteadCrafting.toolWorkshop(tool);
        requireSkillLevel(profile, workshop, HomesteadTier.LEVELS.get(target - 1), "做这件工具");
        if (buildingLevel(profile, workshopOf(workshop)) < workshopLevel(target)) {
            throw new BizException(ResultCode.BAD_REQUEST, "先升级制作这件工具的工坊");
        }
        var plan = craftPlan(profile, null, tool, target, selections, replace);
        if (replace && plan.same()) return snapshot(profile, settle);
        var spec = plan.spec();
        if (allowOp(userId, opId)) {
            var cost = selectedCraftCost(profile, workshop, step.coins(), plan.fixed(), useFind,
                    HomesteadServiceFind.SALVAGE, target, spec);
            checkCost(profile, cost.coins(), cost.materials());
            Map<String, Object> extra = new LinkedHashMap<>();
            extra.put("useFind", useFind);
            if (replace) extra.put("replace", true);
            extra.put("craftSpec", encodeCraftSpec(spec));
            extra.put("craftChoices", spec.selections());
            extra.put("craftBase", objectMapper.writeValueAsString(new EquipmentDef.EquipmentStep(step.coins(), plan.fixed())));
            submitService(profile, HomesteadServiceTime.TOOL, toolCode, 1,
                    craftPerMs(profile, HomesteadServiceTime.TOOL, target,
                            HomesteadTier.LEVELS.get(target - 1), workshop), extra, queued);
        }
        return snapshot(profile, settle);
    }

    /** 制造逐件结算。新版实例可选低阶传承料，存量材质工艺继续识别旧消耗。 */
    @Transactional
    public Map<String, Object> craftGear(Long userId, Long familyId, String gearCode, boolean useFind, int qty,
                                         List<Long> feedIds, boolean queued, String opId) {
        return craftGear(userId, familyId, gearCode, useFind, qty, feedIds, null, queued, opId);
    }

    @Transactional
    public Map<String, Object> craftGear(Long userId, Long familyId, String gearCode, boolean useFind, int qty,
                                         List<Long> feedIds, HomesteadCraftSelections selections,
                                         boolean queued, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        EquipmentDef def = content.gear(gearCode);
        if (def == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "没有这件装备");
        }
        if (!def.craftable()) {
            throw new BizException(ResultCode.BAD_REQUEST, "这件装备只能从探险或宝箱里获得");
        }
        var blueprint = content.crafting().blueprintFor(gearCode);
        if (!craftBlueprintUnlocked(profile, blueprint)) {
            throw new BizException(ResultCode.BAD_REQUEST, "先习得这件装备的制造蓝图");
        }
        if (HomesteadConst.SOURCE_TASK.equals(def.source()) && (qty != 1 || ownsTaskGear(profile, gearCode))) {
            throw new BizException(ResultCode.BAD_REQUEST, "任务装备只需制作一件");
        }
        if (gearCode.endsWith("_ALT") && selections != null && !selections.materials().isEmpty()) {
            throw new BizException(ResultCode.BAD_REQUEST, "旧材质图样请按原配方打造");
        }
        boolean modern = !gearCode.endsWith("_ALT");
        int tier = HomesteadTier.of(def.requireLevel());
        var plan = craftPlan(profile, def, null, tier, selections, false);
        var spec = plan.spec();
        if (pending(profile, "CRAFT", gearCode)) return snapshot(profile, settle);
        int band = gearBand(def);
        if (band > profile.player.getGearCraftTier()) throw new BizException(ResultCode.BAD_REQUEST, "先研习这一档装备工艺");
        String workshop = HomesteadCrafting.equipmentWorkshop(def);
        requireSkillLevel(profile, workshop, def.requireLevel(), "做这件装备");
        EquipmentDef.EquipmentStep step = def.craft();
        if (step == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "这件装备没有制造配方");
        }
        List<Long> feeds = new ArrayList<>();
        Set<Long> seenFeeds = new HashSet<>();
        for (Long feedId : feedIds == null ? List.<Long>of() : feedIds) {
            HomesteadGear row = feedId == null ? null : gearById(profile, feedId);
            if (row == null || !feedEligible(profile, def, row)) {
                throw new BizException(ResultCode.BAD_REQUEST, feedRuleText(def));
            }
            if (!seenFeeds.add(feedId)) {
                throw new BizException(ResultCode.BAD_REQUEST, "同一件传承料不能重复选");
            }
            feeds.add(feedId);
        }
        // 提交时至少保证第一件喂得动:材料先判、传承料后判,与按件结算同序;
        // 多件批次照材料的口径逐件停(先用完就先停下)
        if (allowOp(userId, opId)) {
            var cost = selectedCraftCost(profile, workshop, step.coins(), plan.fixed(), useFind,
                    HomesteadServiceFind.ENHANCE, tier, spec);
            checkCost(profile, cost.coins(), cost.materials());
            if (!modern && feedTier(def) > 0 && feeds.isEmpty() && feedPool(profile, def).isEmpty()) {
                throw new BizException(ResultCode.BAD_REQUEST, feedRuleText(def));
            }
            Map<String, Object> extra = new LinkedHashMap<>();
            extra.put("useFind", useFind);
            if (spec != null) {
                extra.put("craftSpec", encodeCraftSpec(spec));
                extra.put("craftChoices", spec.selections());
                extra.put("craftBase", objectMapper.writeValueAsString(new EquipmentDef.EquipmentStep(step.coins(), plan.fixed())));
            }
            if (!feeds.isEmpty()) extra.put("feedIds", feeds);
            if (spec != null && feeds.isEmpty() && !useFind && !HomesteadConst.SOURCE_TASK.equals(def.source())) {
                extra.put("repeatable", true);
            }
            submitService(profile, HomesteadServiceTime.GEAR, gearCode, Math.clamp(qty, 1, MAX_CRAFT_QTY),
                    craftPerMs(profile, HomesteadServiceTime.GEAR, band,
                            HomesteadTier.LEVELS.get(band - 1), workshop), extra, queued);
        }
        return snapshot(profile, settle);
    }

    @Transactional
    public Map<String, Object> blueprints(Long userId, Long familyId) {
        Profile profile = load(userId, familyId);
        Map<String, String> learned = learnedCraftBlueprints(profile);
        var visible = visibleCraftBlueprints(profile, learned);
        List<Map<String, Object>> entries = content.crafting().blueprints().stream()
                .map(blueprint -> {
                    Map<String, Object> view = objectMapper.convertValue(blueprint, new TypeReference<LinkedHashMap<String, Object>>() {});
                    EquipmentDef gear = content.gear(blueprint.output());
                    view.put("use", gear != null && (content.skill(gear.line()) != null || HomesteadConst.TASK_SLOTS.contains(gear.slot()))
                            ? "LIFE" : "COMBAT");
                    view.put("unlocked", HomesteadCrafting.BASIC.equals(blueprint.source())
                            ? gearBand(gear) <= profile.player.getGearCraftTier()
                            : visible.contains(blueprint.code()));
                    view.put("learnedFrom", learned.get(blueprint.code()));
                    view.put("chancePpm", blueprintPpm(blueprint));
                    if (blueprint.source().startsWith("REWARD:")) {
                        var original = content.gear(blueprint.source().substring("REWARD:".length()));
                        if (original != null) view.put("rewardTier", HomesteadTier.of(original.requireLevel()));
                    }
                    if (HomesteadCrafting.MERGE.equals(blueprint.type()) && !HomesteadCrafting.TRAIL.equals(blueprint.source())
                            && !HomesteadCrafting.WILD.equals(blueprint.source())) {
                        boolean survey = "SURVEY".equals(blueprint.source());
                        view.put("progress", blueprintProgress(learned, blueprint.code(), survey));
                        view.put("threshold", survey ? 2 : 5);
                    }
                    return view;
                }).toList();
        return Map.of("blueprints", entries, "gear", content.crafting().gear(), "learned", visible);
    }

    @Transactional
    public Map<String, Object> quoteCraft(Long userId, Long familyId, String code, boolean isTool,
                                           boolean useFind, HomesteadCraftSelections selections) {
        return quoteCraft(userId, familyId, code, isTool, useFind, selections, false);
    }

    @Transactional
    public Map<String, Object> quoteCraft(Long userId, Long familyId, String code, boolean isTool,
                                           boolean useFind, HomesteadCraftSelections selections, boolean replace) {
        Profile profile = load(userId, familyId);
        // 报价不返回工作快照，推进队列会让正在制造或议价的收入从本轮收获里消失。
        ToolDef tool = isTool ? content.tool(code) : null;
        EquipmentDef gear = isTool ? null : content.gear(code);
        if (isTool ? !craftableTool(tool) : gear == null || !gear.craftable() || gear.craft() == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "没有可用的制造图样");
        }
        int tier = isTool ? toolTier(profile, code) + (replace ? 0 : 1) : HomesteadTier.of(gear.requireLevel());
        if (replace && (!isTool || useFind || tier < 1))
            throw new BizException(ResultCode.BAD_REQUEST, "只有已制作的工具可换料，不能使用发现物");
        ToolDef.ToolStep toolStep = isTool ? tool.nextStep(tier - 1) : null;
        if (isTool && toolStep == null) throw new BizException(ResultCode.BAD_REQUEST, "工具已完成全部升阶");
        boolean legacy = !isTool && code.endsWith("_ALT");
        var plan = craftPlan(profile, gear, tool, tier, selections, replace);
        var spec = plan.spec();
        String workshop = isTool ? HomesteadCrafting.toolWorkshop(tool) : HomesteadCrafting.equipmentWorkshop(gear);
        var formula = craftInputs(profile, workshop, isTool ? toolStep.coins() : gear.craft().coins(),
                plan.fixed(), useFind,
                isTool ? HomesteadServiceFind.SALVAGE : HomesteadServiceFind.ENHANCE, tier, spec);
        var stock = qtyMap(profile.items);
        var cost = new HomesteadServiceFind.Recipe(formula.coins(), currentIngredients(stock, formula.materials(), 1));
        boolean unlocked = craftBlueprintUnlocked(profile, content.crafting().blueprintFor(code));
        int level = isTool ? HomesteadTier.LEVELS.get(tier - 1) : gear.requireLevel();
        boolean gateReady = unlocked && skillOf(profile, workshop).getLevel() >= level
                && (isTool ? buildingLevel(profile, workshopOf(workshop)) >= workshopLevel(tier)
                    : gearBand(gear) <= profile.player.getGearCraftTier())
                && (!legacy || feedTier(gear) <= 0 || !feedPool(profile, gear).isEmpty());
        boolean unique = !isTool && HomesteadConst.SOURCE_TASK.equals(gear.source());
        if (unique && ownsTaskGear(profile, code)) gateReady = false;
        if (replace && plan.same()) gateReady = false;
        if (isTool && (pending(profile, "TOOL", code) || serviceBusy(profile, HomesteadServiceTime.TOOL, code))) gateReady = false;
        Map<String, Long> need = new LinkedHashMap<>();
        for (var material : cost.materials()) need.merge(material.item(), material.qty(), Long::sum);
        long stockCoins = nz(profile.player.getCoins());
        long affordable = cost.coins() > 0 ? stockCoins / cost.coins() : MAX_CRAFT_QTY;
        long maximum = maxCraftBatch(stock, formula.materials(), isTool || unique ? Math.min(1, affordable) : affordable);
        var quotedMaterials = new ArrayList<Map<String, Object>>();
        for (var material : need.entrySet()) {
            long have = itemQty(profile, material.getKey());
            if (material.getValue() <= 0) continue;
            quotedMaterials.add(Map.of("item", material.getKey(), "qty", material.getValue(), "have", have));
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("code", code);
        result.put("workshop", workshop);
        result.put("tier", tier);
        result.put("coins", cost.coins());
        result.put("materials", quotedMaterials);
        result.put("mainMaterial", quotedMaterials.isEmpty() ? "" : quotedMaterials.getFirst().get("item"));
        result.put("currentMaterial", plan.currentMaterial());
        result.put("sameMaterial", replace && plan.same());
        result.put("doubled", plan.doubled());
        result.put("optionalMaterial", content.crafting().optionalMaterial(gear));
        result.put("options", legacy ? Map.of() : content.crafting().options(gear, tool, tier));
        result.put("stockCoins", stockCoins);
        result.put("maxQty", gateReady ? Math.min(isTool ? 1 : MAX_CRAFT_QTY, maximum) : 0);
        result.put("craftSpec", spec);
        // 传承会继承特定实物的品质、强化。选料不确定时不能拿普通成品充当已知结果。
        if (!isTool && !isCarryGear(gear) && (spec != null || feedTier(gear) == 0)) {
            addCraftComparison(profile, gear, spec, result);
        }
        result.put("ready", gateReady && maximum > 0);
        result.put("unlocked", unlocked);
        return result;
    }

    private Map<String, String> learnedCraftBlueprints(Profile profile) {
        String raw = profile.player.getCraftBlueprints();
        return raw == null || raw.isBlank() ? new LinkedHashMap<>()
                : objectMapper.readValue(raw, new TypeReference<LinkedHashMap<String, String>>() {});
    }

    private boolean craftBlueprintUnlocked(Profile profile, HomesteadCrafting.Blueprint blueprint) {
        if (blueprint == null) return true;
        if (HomesteadCrafting.BASIC.equals(blueprint.source())) {
            return gearBand(content.gear(blueprint.output())) <= profile.player.getGearCraftTier();
        }
        return learnedCraftBlueprints(profile).containsKey(blueprint.code())
                || ("TASK_BRACER".equals(blueprint.source()) && ownsTaskGear(profile, blueprint.output()))
                || (blueprint.source().startsWith("REWARD:")
                    && profile.gear.stream().anyMatch(row -> ("REWARD:" + row.getGearCode()).equals(blueprint.source())));
    }

    private Set<String> visibleCraftBlueprints(Profile profile) {
        return visibleCraftBlueprints(profile, learnedCraftBlueprints(profile));
    }

    private Set<String> visibleCraftBlueprints(Profile profile, Map<String, String> learned) {
        Set<String> result = new java.util.LinkedHashSet<>();
        learned.keySet().stream().filter(code -> content.crafting().blueprint(code) != null)
                .forEach(result::add);
        Set<String> oldRewards = new HashSet<>();
        for (var held : profile.gear) oldRewards.add("REWARD:" + held.getGearCode());
        for (var blueprint : content.crafting().blueprints()) {
            if (oldRewards.contains(blueprint.source()) || ("TASK_BRACER".equals(blueprint.source())
                    && oldRewards.contains("REWARD:TASK_BRACER"))) result.add(blueprint.code());
        }
        return result;
    }

    private void retainLegacyCraftBlueprints(Profile profile) {
        Map<String, String> learned = learnedCraftBlueprints(profile);
        boolean changed = false;
        for (String code : visibleCraftBlueprints(profile, learned)) {
            if (learned.putIfAbsent(code, "LEGACY") == null) changed = true;
        }
        if (changed) {
            profile.player.setCraftBlueprints(objectMapper.writeValueAsString(learned));
            playerMapper.updateProgress(profile.player);
        }
    }

    private static int blueprintPpm(HomesteadCrafting.Blueprint blueprint) {
        String source = blueprint.source();
        if (HomesteadCrafting.BASIC.equals(source) || HomesteadCrafting.RIVER.equals(source) || source.startsWith("REWARD:")) return 0;
        if (HomesteadCrafting.WILD.equals(source)) {
            int id = Integer.parseInt(blueprint.code().substring("BP_WILD_GEAR_".length()));
            return id % 4 <= 1 ? HomesteadFinds.PATTERN : HomesteadFinds.SPECIAL;
        }
        return HomesteadCrafting.TRAIL.equals(source) || HomesteadCrafting.MERGE.equals(blueprint.type())
                || "TASK_BRACER".equals(source) ? HomesteadFinds.SPECIAL : HomesteadFinds.PATTERN;
    }

    private List<String> awardPattern(Profile profile, List<String> pool, String source, long draw, int ppm) {
        if (pool.isEmpty() || !HomesteadFinds.hit(draw, ppm)) return List.of();
        var learned = learnedCraftBlueprints(profile);
        var fresh = HomesteadFinds.learn(learned, pool, source, draw, ppm);
        if (!fresh.isEmpty()) profile.player.setCraftBlueprints(objectMapper.writeValueAsString(learned));
        return fresh;
    }

    /** 各来源独立判定。合并图样保留探索/战绩条件，满足后每次合格结算都能重试。 */
    private List<String> discoverCraftBlueprints(Profile profile, String source, int tier, long seed) {
        var pool = content.crafting().blueprints().stream()
                .filter(row -> source.equals(row.source()) && HomesteadTier.of(row.level()) <= tier)
                .toList();
        if (pool.isEmpty()) return List.of();
        return awardPattern(profile, pool.stream().map(HomesteadCrafting.Blueprint::code).toList(), source,
                HomesteadFinds.draw(seed, source), blueprintPpm(pool.getFirst()));
    }

    private static int blueprintProgress(Map<String, String> learned, String blueprint, boolean distinct) {
        String raw = learned.get("$" + blueprint);
        if (raw == null || raw.isEmpty()) return 0;
        return distinct ? raw.split(",").length : Integer.parseInt(raw);
    }

    private List<String> trackCraftBlueprint(Profile profile, String blueprint, String event, int limit, long seed) {
        Map<String, String> learned = learnedCraftBlueprints(profile);
        if (learned.containsKey(blueprint)) return List.of();
        String key = "$" + blueprint;
        int progress = blueprintProgress(learned, blueprint, event != null);
        if (progress < limit) {
            if (event == null) {
                learned.put(key, Integer.toString(++progress));
            } else {
                var areas = new java.util.LinkedHashSet<String>();
                String saved = learned.get(key);
                if (saved != null && !saved.isEmpty()) areas.addAll(List.of(saved.split(",")));
                if (!areas.add(event)) return List.of();
                progress = areas.size();
                learned.put(key, String.join(",", areas));
            }
            profile.player.setCraftBlueprints(objectMapper.writeValueAsString(learned));
        }
        return progress < limit ? List.of() : awardPattern(profile, List.of(blueprint), event == null ? "BATTLE" : "SURVEY",
                HomesteadFinds.draw(seed, blueprint), HomesteadFinds.SPECIAL);
    }

    private List<String> unlockRewardBlueprint(Profile profile, String gearCode, String source) {
        Map<String, String> learned = learnedCraftBlueprints(profile);
        EquipmentDef original = content.gear(gearCode);
        String exact = "REWARD:" + gearCode;
        int maxLevel = original == null ? 0 : original.requireLevel();
        HomesteadCrafting.Blueprint next = null;
        for (var blueprint : content.crafting().blueprints()) {
            if (!blueprint.source().startsWith("REWARD:") || blueprint.level() > maxLevel || learned.containsKey(blueprint.code())) continue;
            if (next == null || exact.equals(blueprint.source())) next = blueprint;
        }
        if (next != null) {
            learned.put(next.code(), source);
            profile.player.setCraftBlueprints(objectMapper.writeValueAsString(learned));
            return List.of(next.code());
        }
        if (original != null && !original.dismantle().isEmpty()) {
            applyItems(profile, Map.of(original.dismantle().getFirst().item(), 1L), Map.of());
        }
        return List.of();
    }

    private HomesteadCrafting.Plan craftPlan(Profile profile, EquipmentDef gear, ToolDef tool, int tier,
                                             HomesteadCraftSelections selections, boolean replace) {
        HomesteadTool row = tool == null ? null : toolRow(profile, tool.code());
        var previous = row == null ? null : decodeCraftSpec(row.getCraftSpec());
        try {
            return content.crafting().plan(gear, tool, tier, selections == null ? Map.of() : selections.materials(), previous, replace);
        } catch (IllegalArgumentException ex) {
            throw new BizException(ResultCode.BAD_REQUEST, ex.getMessage());
        }
    }

    private String encodeCraftSpec(HomesteadCrafting.Spec spec) {
        return objectMapper.writeValueAsString(spec);
    }

    private HomesteadCrafting.Spec decodeCraftSpec(Object raw) {
        return raw instanceof String json && !json.isBlank()
                ? objectMapper.readValue(json, HomesteadCrafting.Spec.class) : null;
    }

    private HomesteadCrafting.Spec jobCraftSpec(ServiceJob job) {
        return decodeCraftSpec(job.extra() == null ? null : job.extra().get("craftSpec"));
    }

    private EquipmentDef.EquipmentStep jobCraftBase(ServiceJob job, long coins, List<ActionDef.ItemAmount> materials) {
        Object raw = job.extra() == null ? null : job.extra().get("craftBase");
        return raw instanceof String json ? objectMapper.readValue(json, EquipmentDef.EquipmentStep.class)
                : new EquipmentDef.EquipmentStep(coins, materials);
    }

    /** 目录展示无存档时的配方。已有工具按本件选料延续到下一阶，缺料提示和工单报价共用同一算法。 */
    private Map<String, Object> toolNextCost(Profile profile, ToolDef tool, int tier, HomesteadCrafting.Spec previous,
                                              Map<String, Long> inventory) {
        ToolDef.ToolStep step = tool.nextStep(tier);
        if (step == null || tier == 0) return null;
        int target = tier + 1;
        var plan = content.crafting().plan(null, tool, target, Map.of(), previous, false);
        var find = HomesteadServiceFind.SALVAGE;
        String workshop = HomesteadCrafting.toolWorkshop(tool);
        var cost = craftInputs(profile, workshop, step.coins(), plan.fixed(), false, find, target, plan.spec());
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("coins", cost.coins());
        result.put("materials", currentIngredients(inventory, cost.materials(), 1));
        result.put("alternate", null);
        String part = find.code(target);
        if (inventory.getOrDefault(part, 0L) > 0) {
            var alternative = craftInputs(profile, workshop, step.coins(), plan.fixed(), true, find, target, plan.spec());
            if (alternative.materials().stream().anyMatch(row -> part.equals(row.item()))) {
                result.put("alternate", Map.of("find", part, "coins", alternative.coins(),
                        "materials", currentIngredients(inventory, alternative.materials(), 1)));
            }
        }
        return result;
    }

    private HomesteadServiceFind.Recipe selectedCraftCost(Profile profile, String workshop, long coins,
                                                           List<ActionDef.ItemAmount> materials, boolean useFind,
                                                           HomesteadServiceFind find, int tier, HomesteadCrafting.Spec spec) {
        var formula = craftInputs(profile, workshop, coins, materials, useFind, find, tier, spec);
        return new HomesteadServiceFind.Recipe(formula.coins(), currentIngredients(profile, formula.materials()));
    }

    private HomesteadServiceFind.Recipe craftInputs(Profile profile, String workshop, long coins,
                                                     List<ActionDef.ItemAmount> materials, boolean useFind,
                                                     HomesteadServiceFind find, int tier, HomesteadCrafting.Spec spec) {
        var cost = craftUnitCost(profile, workshop, coins, materials, useFind, find, tier);
        if (spec == null || spec.materials().isEmpty()) return cost;
        Map<String, Long> combined = new LinkedHashMap<>();
        for (var material : cost.materials()) combined.merge(material.item(), material.qty(), Long::sum);
        for (var material : spec.materials()) combined.merge(material.item(), material.qty(), Long::sum);
        return new HomesteadServiceFind.Recipe(cost.coins(), combined.entrySet().stream()
                .map(entry -> ActionDef.ItemAmount.of(entry.getKey(), entry.getValue())).toList());
    }

    /**
     * 打造宝石:成品是背包物品(不是实例),同一蓝本可以反复打造。
     * 一阶吃本门技能精华,二至四阶固定吃 3 件同族低一阶;读条复用 GEAR 服务,
     * 档位取 2×阶−1,单件工期只吃速度加成,手艺等级用于解锁与选项。
     */
    @Transactional
    public Map<String, Object> craftGem(Long userId, Long familyId, String gemCode, int qty,
                                        boolean queued, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        GemDef gem = content.gem(gemCode);
        if (gem == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "没有这种宝石");
        }
        if (pending(profile, "CRAFT", gemCode)) return snapshot(profile, settle);
        if (serviceBusy(profile, HomesteadServiceTime.GEAR, gemCode)) return snapshot(profile, settle);
        if (allowOp(userId, opId)) {
            if (skillOf(profile, GEM_CRAFT_SKILL).getLevel() < gemRequireLevel(gem)
                    && nzInt(profile.player.getGemLegacyTier()) < gem.tier()) {
                throw new BizException(ResultCode.BAD_REQUEST, "琢石等级未达到这阶宝石的加工要求");
            }
            var cost = gemCraftCost(profile, gem, GEM_CRAFT_SKILL);
            checkCost(profile, cost.coins(), cost.materials());
            int band = gemBand(gem);
            submitService(profile, HomesteadServiceTime.GEAR, gemCode, Math.clamp(qty, 1, MAX_CRAFT_QTY),
                    craftPerMs(profile, HomesteadServiceTime.GEAR, band, HomesteadTier.LEVELS.get(band - 1),
                            GEM_CRAFT_SKILL), Map.of("gemSkill", GEM_CRAFT_SKILL), queued);
        }
        return snapshot(profile, settle);
    }

    /**
     * 镶宝石:背包移入槽位,即时免费。槽位数与单槽上限按蓝本档位推导(见 {@link HomesteadGems}),
     * 高阶槽可以镶低阶宝石,反过来不行;行囊件与任务件不吃宝石,直接拒绝。
     */
    @Transactional
    public Map<String, Object> socketGem(Long userId, Long familyId, Long gearId, String gemCode, int slot,
                                         String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        HomesteadGear row = requireGear(profile, gearId);
        EquipmentDef def = requireGearDef(row);
        GemDef gem = content.gem(gemCode);
        if (gem == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "没有这种宝石");
        }
        int tier = HomesteadTier.of(def.requireLevel());
        int slots = gemSlots(def);
        if (slots <= 0) {
            throw new BizException(ResultCode.BAD_REQUEST, "这件装备还没有宝石槽");
        }
        if (slot < 0 || slot >= slots) {
            throw new BizException(ResultCode.BAD_REQUEST, "没有这个槽位");
        }
        if (gem.tier() > HomesteadGems.maxTier(tier)) {
            throw new BizException(ResultCode.BAD_REQUEST, "这个槽位镶不了这一阶的宝石");
        }
        List<String> held = HomesteadGems.parse(row.getGems(), slots);
        if (!held.get(slot).isEmpty()) {
            throw new BizException(ResultCode.BAD_REQUEST, "这个槽位已经有宝石了");
        }
        if (itemQty(profile, gemCode) <= 0) {
            throw new BizException(ResultCode.BAD_REQUEST, "背包里没有这颗宝石");
        }
        if (allowOp(userId, opId)) {
            applyItems(profile, Map.of(), Map.of(gemCode, 1L));
            held.set(slot, gemCode);
            row.setGems(HomesteadGems.write(held));
            gearMapper.updateById(row);
        }
        return snapshot(profile, settle);
    }

    /** 取下宝石:原槽位清空、宝石退回背包;空槽与越界槽位直接拒绝 */
    @Transactional
    public Map<String, Object> removeGem(Long userId, Long familyId, Long gearId, int slot, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        HomesteadGear row = requireGear(profile, gearId);
        EquipmentDef def = requireGearDef(row);
        int slots = gemSlots(def);
        if (slots <= 0 || slot < 0 || slot >= slots) {
            throw new BizException(ResultCode.BAD_REQUEST, "没有这个槽位");
        }
        List<String> held = HomesteadGems.parse(row.getGems(), slots);
        String code = held.get(slot);
        if (code.isEmpty()) {
            throw new BizException(ResultCode.BAD_REQUEST, "这个槽位是空的");
        }
        if (allowOp(userId, opId)) {
            held.set(slot, "");
            row.setGems(HomesteadGems.write(held));
            gearMapper.updateById(row);
            applyItems(profile, Map.of(code, 1L), Map.of());
        }
        return snapshot(profile, settle);
    }

    /**
     * 强化装备一手:开工后按件计时，完成时才掷点与扣费。
     * 成功率 = enhance.json 曲线 + 1%×(品质档−1) + 0.5%×本门场地等级,失败归零;
     * 带护符(charm=true 且背包有)失败只掉 1 级。掷点序号落 enhance_stat,失败也 +1。
     */
    @Transactional
    public Map<String, Object> enhanceGear(Long userId, Long familyId, Long gearId, boolean charm, int minProtectLevel,
                                           List<ActionDef.ItemAmount> protect, boolean queued, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        HomesteadGear row = requireGear(profile, gearId);
        EquipmentDef def = requireGearDef(row);
        if (!canEnhanceGear(def, row)) {
            throw new BizException(ResultCode.BAD_REQUEST, "行囊升到 T7 后才能强化");
        }
        int protectionTier = HomesteadTier.of(def.requireLevel());
        int before = nzInt(row.getEnhance());
        checkEnhanceStart(profile, before, protectionTier, HomesteadEnhance.charmActive(charm, before, minProtectLevel), protect,
                enhanceStep(profile, before, row));
        if (allowOp(userId, opId)) {
            submitService(profile, HomesteadServiceTime.ENHANCE, String.valueOf(row.getId()), 1,
                    serviceMs(profile, HomesteadServiceTime.ENHANCE, protectionTier),
                    enhanceExtra(OWNER_GEAR, String.valueOf(row.getId()), def.skill(),
                            qualityTier(row.getQuality()), protectionTier, charm, minProtectLevel, protect), queued);
        }
        return snapshot(profile, settle);
    }

    /**
     * 强化工具一手:与装备同一张曲线表、同一套计时;成功率按工具阶数(1–9)与本门场地等级修正。
     * 升阶不清零强化,强化到顶后要等阶位或换更高阶材料才能继续(曲线表不变)。
     */
    @Transactional
    public Map<String, Object> enhanceTool(Long userId, Long familyId, String skillCode, boolean charm, int minProtectLevel,
                                           List<ActionDef.ItemAmount> protect, boolean queued, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        ToolDef def = content.toolsOfSkill(skillCode).stream().findFirst()
                .orElseThrow(() -> new BizException(ResultCode.BAD_REQUEST, "这门手艺还没有工具"));
        HomesteadTool row = toolRow(profile, def.code());
        int tier = row == null ? 0 : nzInt(row.getTier());
        if (tier <= 0) {
            throw new BizException(ResultCode.BAD_REQUEST, "先把这件工具造出来再强化");
        }
        int before = nzInt(row.getEnhance());
        checkEnhanceStart(profile, before, tier, HomesteadEnhance.charmActive(charm, before, minProtectLevel), protect, enhanceStep(profile, before, null));
        if (allowOp(userId, opId)) {
            submitService(profile, HomesteadServiceTime.ENHANCE, def.code(), 1,
                    serviceMs(profile, HomesteadServiceTime.ENHANCE, tier),
                    enhanceExtra(OWNER_TOOL, def.code(), def.skill(), tier, tier, charm, minProtectLevel, protect),
                    queued);
        }
        return snapshot(profile, settle);
    }

    /** 强化开工校验:没到顶、付得起一手;保护料与原来一样先挑一遍(挑不出来立刻报错) */
    private void checkEnhanceStart(Profile profile, int before, int protectionTier, boolean charm,
                                   List<ActionDef.ItemAmount> protect, EnhanceDef.Level costRow) {
        if (before >= content.maxEnhance()) {
            throw new BizException(ResultCode.BAD_REQUEST, "已经强化到顶了");
        }
        if (costRow == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "强化曲线缺了这一级");
        }
        ServiceCost cost = enhanceCost(profile, costRow);
        Map<String, Long> need = checkCost(profile, cost.coins(), cost.materials());
        if (!protect.isEmpty() && !(charm && itemQty(profile, CHARM_ITEM) > 0)) {
            protection(profile, protectionTier, protect, need);
        }
    }

    private Map<String, Object> enhanceExtra(String ownerType, String ownerId, String skill, int tier,
                                             int protectionTier, boolean charm, int minProtectLevel, List<ActionDef.ItemAmount> protect) {
        Map<String, Object> extra = new LinkedHashMap<>();
        extra.put("ownerType", ownerType);
        extra.put("ownerId", ownerId);
        extra.put("skill", skill);
        extra.put("tier", tier);
        extra.put("protectionTier", protectionTier);
        extra.put("charm", charm);
        extra.put("minProtectLevel", minProtectLevel);
        extra.put("protect", protect);
        return extra;
    }

    /**
     * 修复被磨损掉的一级:必成,收修具石 ×enhance.json.repairCost[目标等级]。
     * 只能补欠账(worn_level),不能把没磨损的装备「修」上去;补到欠账时清零。
     */
    @Transactional
    public Map<String, Object> repairEnhance(Long userId, Long familyId, String ownerType,
                                             String ownerId, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        HomesteadGear gearRow = null;
        HomesteadTool tool = null;
        if (OWNER_GEAR.equalsIgnoreCase(ownerType)) {
            gearRow = requireGear(profile, parseId(ownerId));
            if (!canEnhanceGear(requireGearDef(gearRow), gearRow)) {
                throw new BizException(ResultCode.BAD_REQUEST, "行囊升到 T7 后才能修复强化等级");
            }
        } else if (OWNER_TOOL.equalsIgnoreCase(ownerType)) {
            tool = toolRow(profile, ownerId);
            if (tool == null || nzInt(tool.getTier()) <= 0) {
                throw new BizException(ResultCode.BAD_REQUEST, "这件工具还没造出来");
            }
        } else {
            throw new BizException(ResultCode.BAD_REQUEST, "没有这个修复对象");
        }
        int enhance = gearRow != null ? nzInt(gearRow.getEnhance()) : nzInt(tool.getEnhance());
        int worn = gearRow != null ? nzInt(gearRow.getWornLevel()) : nzInt(tool.getWornLevel());
        if (worn <= enhance) {
            throw new BizException(ResultCode.BAD_REQUEST, "这件没有磨损掉的等级要修");
        }
        int cost = content.enhance() == null ? 0 : content.enhance().repairCost(enhance + 1);
        if (cost <= 0) {
            throw new BizException(ResultCode.BAD_REQUEST, "这件不用修");
        }
        // 保养件(磨刀石/护具油/炉膛灰):对应技能的工具有存货时优先用它,不再收修具石
        ItemDef maintain = tool == null ? null : maintenanceItem(profile, content.tool(tool.getToolCode()));
        Map<String, Long> need = checkCost(profile, 0L, List.of(maintain != null
                ? ActionDef.ItemAmount.of(maintain.code(), 1)
                : ActionDef.ItemAmount.of(REPAIR_ITEM, cost)));
        if (allowOp(userId, opId)) {
            applyItems(profile, Map.of(), need);
            if (maintain != null) {
                grantWearGuard(profile, userId, maintain);
            }
            int after = Math.min(worn, enhance + 1);
            if (gearRow != null) {
                gearRow.setEnhance(after);
                gearRow.setWornLevel(after >= worn ? 0 : worn);
                gearMapper.updateById(gearRow);
            } else {
                tool.setEnhance(after);
                tool.setWornLevel(after >= worn ? 0 : worn);
                toolMapper.updateById(tool);
            }
            playerMapper.updateProgress(profile.player);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ownerType", OWNER_GEAR.equalsIgnoreCase(ownerType) ? OWNER_GEAR : OWNER_TOOL);
        out.put("ownerId", ownerId);
        out.put("from", enhance);
        out.put("to", Math.min(worn, enhance + 1));
        out.put("stones", maintain == null ? cost : 0);
        if (maintain != null) {
            out.put("maintain", maintain.code());
        }
        out.put("result", HomesteadEnhance.SUCCESS);
        return withEnhanceResult(snapshot(profile, settle), out);
    }

    /** 工具有对应技能的保养件且背包里有货时返回它,否则 null(没有就退回修具石) */
    private ItemDef maintenanceItem(Profile profile, ToolDef toolDef) {
        if (toolDef == null) {
            return null;
        }
        String code = HomesteadConst.MAINTENANCE_BY_SKILL.get(toolDef.skill());
        if (code == null) {
            return null;
        }
        ItemDef item = content.item(code);
        return item != null && itemQty(profile, code) > 0 ? item : null;
    }

    /** 修具时给对应技能挂一条磨损守卫(同件再修只延长到期时刻,不占料理的 3 条上限) */
    private void grantWearGuard(Profile profile, Long userId, ItemDef item) {
        ItemDef.BuffDef buff = item.buff();
        if (buff == null) {
            return;
        }
        long nowMs = Instant.now().toEpochMilli();
        long expire = nowMs + buff.minutes() * 60_000L;
        HomesteadBuff existing = activeBuffOf(profile, item.code(), nowMs);
        if (existing == null) {
            HomesteadBuff fresh = new HomesteadBuff();
            fresh.setUserId(userId);
            fresh.setItemCode(item.code());
            fresh.setKind(buff.kind());
            fresh.setTarget(buff.target());
            fresh.setBp(buff.bp());
            fresh.setExpireAt(fromMillis(expire));
            buffMapper.insert(fresh);
            profile.buffs.add(fresh);
        } else {
            existing.setBp(buff.bp());
            existing.setExpireAt(fromMillis(Math.max(expire, toMillis(existing.getExpireAt()))));
            buffMapper.updateById(existing);
        }
    }

    /** 一手强化:算成功率、掷点、扣费与序号(失败也 +1),返回结果明细(未落等级) */
    private Map<String, Object> enhanceOne(Profile profile, String skillCode,
                                           String ownerType, String ownerId, int before,
                                           int tier, int protectionTier, boolean charm,
                                           List<ActionDef.ItemAmount> protect, EnhanceDef.Level costRow) {
        long userId = profile.player.getUserId();
        int maxLevel = content.maxEnhance();
        if (before >= maxLevel) {
            throw new BizException(ResultCode.BAD_REQUEST, "已经强化到顶了");
        }
        if (costRow == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "强化曲线缺了这一级");
        }
        ServiceCost cost = enhanceCost(profile, costRow);
        Map<String, Long> need = checkCost(profile, cost.coins(), cost.materials());
        int rate = enhanceRate(profile, before, tier, skillCode);
        boolean charmAvailable = charm && itemQty(profile, CHARM_ITEM) > 0;
        List<ActionDef.ItemAmount> materials = rate < 10_000 && !charmAvailable ? protect : List.of();
        Protection protection = protection(profile, protectionTier, materials, need);
        HomesteadEnhanceStat stat = enhanceStatOf(profile, userId, ownerType, ownerId);
        long seq = nz(stat.getAttemptSeq()) + 1;
        boolean success = HomesteadEnhance.succeeds(userId, ownerType, ownerId, seq, rate);
        boolean useCharm = !success && charmAvailable;
        boolean materialHit = !success && HomesteadEnhance.materialProtects(userId, ownerType, ownerId, seq, protection.rate());
        String outcome = HomesteadEnhance.outcome(success, useCharm || materialHit, before);
        int after = HomesteadEnhance.levelAfter(outcome, before, maxLevel);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("result", outcome);
        out.put("from", before);
        out.put("to", after);
        out.put("seq", seq);
        out.put("rateBp", rate);
        out.put("charm", useCharm);
        out.put("protectBp", charmAvailable ? 10_000 : protection.rate());
        out.put("protectHit", useCharm || materialHit);
        out.put("finds", grantFind(profile, HomesteadServiceFind.ENHANCE, Math.clamp(protectionTier, 1, 9), 1));
        out.put("protectionUsed", success ? Map.of() : protection.items());
        out.put("coins", cost.coins());
        out.put("materials", cost.materials());
        applyItems(profile, Map.of(), need);
        if (useCharm) {
            applyItems(profile, Map.of(), Map.of(CHARM_ITEM, 1L));
        } else if (!success && !protection.items().isEmpty()) {
            applyItems(profile, Map.of(), protection.items());
        }
        HomesteadSkill enhancement = skillOf(profile, HomesteadTrade.ENHANCE);
        long unitExperience = content.serviceXpPerItem(HomesteadTrade.ENHANCE, tier, enhancement.getLevel());
        grantServiceExperience(profile, enhancement,
                serviceXp(profile, HomesteadTrade.ENHANCE, success ? unitExperience : unitExperience * 2 / 5));
        profile.player.setCoins(clampCoins(nz(profile.player.getCoins()) - cost.coins()));
        stat.setAttemptSeq(seq);
        stat.setTotalAttempts(nz(stat.getTotalAttempts()) + 1);
        if (!success) {
            stat.setTotalFails(nz(stat.getTotalFails()) + 1);
        }
        if (stat.getId() == null) {
            enhanceStatMapper.insert(stat);
            profile.enhanceStats.put(statKey(ownerType, ownerId), stat);
        } else {
            enhanceStatMapper.updateById(stat);
        }
        return out;
    }

    private Protection protection(Profile profile, int targetTier, List<ActionDef.ItemAmount> materials, Map<String, Long> baseCost) {
        Map<String, Long> reserved = new LinkedHashMap<>();
        int lowestTier = HomesteadTier.LEVELS.size();
        long quantity = 0;
        for (ActionDef.ItemAmount material : materials) {
            ItemDef item = content.item(material.item());
            int tier = content.tierOfItem(material.item());
            if (item == null || !item.protectionMaterial() || tier == 0 || material.qty() < 1 || material.qty() > 3) {
                throw new BizException(ResultCode.BAD_REQUEST, "请选择有阶位的普通原料或加工品作为保护材料");
            }
            quantity += material.qty();
            long required = reserved.merge(item.code(), material.qty(), Long::sum) + baseCost.getOrDefault(item.code(), 0L);
            if (itemQty(profile, item.code()) < required) {
                throw new BizException(ResultCode.BAD_REQUEST, "强化材料和保护材料加起来不够");
            }
            lowestTier = Math.min(lowestTier, tier);
        }
        if (quantity > 3) {
            throw new BizException(ResultCode.BAD_REQUEST, "一次最多使用 3 份保护材料");
        }
        return new Protection(HomesteadEnhance.protectionBp(lowestTier, targetTier, quantity), reserved);
    }

    private record Protection(int rate, Map<String, Long> items) {
    }

    /** 状态快照 + 本手强化明细(前端据此弹「成功了 / 归零了」) */
    private Map<String, Object> withEnhanceResult(Map<String, Object> snapshot, Map<String, Object> attempt) {
        if (attempt.isEmpty()) {
            return snapshot;
        }
        Map<String, Object> out = new LinkedHashMap<>(snapshot);
        out.put("enhance", attempt);
        return out;
    }

    private int enhanceRate(Profile profile, int level, int tier, String skillCode) {
        int base = HomesteadEnhance.successBp(content.enhance(), level, tier, buildingLevel(profile, "QUENCH_ROOM"));
        if (base == 0 || base == 10_000) {
            return base;
        }
        // 强化效率只折算进成功率,不增加执行次数也不额外扣料
        int efficiency = skillCode == null ? 0 : serviceBonus(profile, skillCode).efficiencyBp();
        int rate = base + (int) ((long) (10_000 - base) * efficiency / HomesteadConst.BP_BASE);
        int bonus = HomesteadTrade.levelBonus(skillOf(profile, HomesteadTrade.ENHANCE).getLevel(), 15);
        return Math.min(HomesteadEnhance.MAX_SUCCESS_BP, rate + bonus + serviceHandBonus(profile));
    }

    /** 装备品质档(1–5,按 equipment.json 的 rarities 顺序),未知按 1 */
    private int qualityTier(String quality) {
        List<RarityDef> rarities = content.rarities();
        for (int i = 0; i < rarities.size(); i++) {
            if (rarities.get(i).code().equals(quality)) {
                return i + 1;
            }
        }
        return 1;
    }

    private HomesteadEnhanceStat enhanceStatOf(Profile profile, Long userId, String ownerType, String ownerId) {
        String key = statKey(ownerType, ownerId);
        HomesteadEnhanceStat row = profile.enhanceStats.get(key);
        if (row == null) {
            row = new HomesteadEnhanceStat();
            row.setUserId(userId);
            row.setOwnerType(ownerType);
            row.setOwnerId(ownerId);
            row.setAttemptSeq(0L);
            row.setTotalAttempts(0L);
            row.setTotalFails(0L);
            profile.enhanceStats.put(key, row);
        }
        return row;
    }

    private static String statKey(String ownerType, String ownerId) {
        return ownerType + ":" + ownerId;
    }

    private static Long parseId(String raw) {
        try {
            return Long.valueOf(String.valueOf(raw).trim());
        } catch (NumberFormatException e) {
            throw new BizException(ResultCode.BAD_REQUEST, "没有这个修复对象");
        }
    }

    private long itemQty(Profile profile, String itemCode) {
        HomesteadItem row = itemRow(profile, itemCode);
        return row == null ? 0L : nz(row.getQty());
    }

    /** 拆解返还:强化到 +n 已投入的材料按 40% 返(向下取整),铜板不返 */
    private Map<String, Long> enhanceInvested(int enhance, int salvageLevel, int saveBp) {
        Map<String, Long> out = new HashMap<>();
        if (content.enhance() == null || enhance <= 0) {
            return out;
        }
        // 强化投入的返还比例:基础 40% + 拆解等级,再吃「拆解节约」(最多返满)
        long share = Math.min(10_000L, 4_000L + HomesteadTrade.levelBonus(salvageLevel, 30) + Math.max(0, saveBp));
        for (int i = 0; i < enhance; i++) {
            EnhanceDef.Level level = content.enhance().level(i);
            if (level == null) {
                break;
            }
            for (ActionDef.ItemAmount material : level.materials()) {
                long back = material.qty() * share / 10_000L;
                if (back > 0) {
                    out.merge(material.item(), back, Long::sum);
                }
            }
        }
        return out;
    }

    /**
     * 穿 / 脱:gearId 与 toolCode 都为空即脱下该部位。工具也是装备,占 WEAPON / OFF_HAND 格,
     * 与武器同格互斥:穿上工具才算生效,拿着武器就没有工具。穿上按实例所在的槽位家族判格
     * (戒指两格都能穿),同一件实例只能穿一格,要求技能等级达标。
     */
    @Transactional
    public Map<String, Object> wear(Long userId, Long familyId, String slotCode, Long gearId, String toolCode, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        slotCode = HomesteadHands.slot(slotCode);
        boolean wearingTool = toolCode != null && !toolCode.isBlank();
        if (wearingTool && gearId != null) {
            throw new BizException(ResultCode.BAD_REQUEST, "一只手只能拿一件,先卸下再换");
        }
        String slot;
        Long target = null;
        String targetTool = null;
        if (gearId == null && !wearingTool) {
            if (slotCode == null || !wearableSlot(slotCode)) {
                throw new BizException(ResultCode.BAD_REQUEST, "没有这个部位");
            }
            slot = slotCode;
        } else if (wearingTool) {
            slot = toolSlotOf(profile, toolCode);
            if (slotCode != null && !slotCode.isBlank() && !slot.equals(slotCode)) {
                throw new BizException(ResultCode.BAD_REQUEST, "这件工具装不到这个部位");
            }
            // 双手武器把副手一起占了:拿不了副手工具,先换下武器
            if (HomesteadHands.OFF.equals(slot) && HomesteadHands.twoHanded(heldGear(profile, HomesteadHands.MAIN))) {
                throw new BizException(ResultCode.BAD_REQUEST, "双手武器占着副手,先换下再拿工具");
            }
            targetTool = toolCode;
        } else {
            HomesteadGear row = requireGear(profile, gearId);
            EquipmentDef def = requireGearDef(row);
            if (gearBand(def) > profile.player.getGearCraftTier()) throw new BizException(ResultCode.BAD_REQUEST, "先研习这一档装备工艺");
            requireSkillLevel(profile, def.skill(), def.requireLevel(), "穿这件装备");
            if (slotCode != null && !slotCode.isBlank()) {
                if (!wearableSlot(slotCode) || !familyOf(slotCode).equals(def.slot())) {
                    throw new BizException(ResultCode.BAD_REQUEST, "这件装备穿不到这个部位");
                }
                slot = slotCode;
            } else {
                slot = def.attackType() == null ? freeSlotOf(profile, def.slot()) : HomesteadHands.MAIN;
            }
            if (HomesteadHands.OFF.equals(slot) && (!HomesteadHands.canHoldOff(def)
                    || HomesteadHands.twoHanded(heldGear(profile, HomesteadHands.MAIN)))) {
                throw new BizException(ResultCode.BAD_REQUEST, "双手武器需要占用两只手");
            }
            if (HomesteadHands.MAIN.equals(slot) && HomesteadHands.twoHanded(def) && heldGear(profile, HomesteadHands.OFF) != null) {
                throw new BizException(ResultCode.BAD_REQUEST, "先卸下副手再装备双手武器");
            }
            target = row.getId();
        }
        if (allowOp(userId, opId)) {
            setWear(profile, userId, slot, target, targetTool);
            // 双手武器把副手一起占了:副手的手艺工具跟着卸下
            if (HomesteadHands.MAIN.equals(slot) && target != null
                    && HomesteadHands.twoHanded(heldGear(profile, HomesteadHands.MAIN))) {
                setWear(profile, userId, HomesteadHands.OFF, null, null);
            }
            profile.player.setActiveHand(activeHand(profile));
            // 行囊换装会改袋子容量:超出新容量的随身品原数退回背包(守恒)
            if (HomesteadConst.CARRY_SLOTS.contains(slot)) restoreCarryCapacity(profile);
            playerMapper.updateProgress(profile.player);
        }
        return snapshot(profile, settle);
    }

    /** 工具也是装备:三门手艺的副手工具落副手格,其余技能工具落工作主手;都得先做出来 */
    private String toolSlotOf(Profile profile, String toolCode) {
        HomesteadWorkHand hand = HomesteadWorkHand.find(toolCode);
        if (hand == null && content.tool(toolCode) == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "没有这件工具");
        }
        HomesteadTool row = toolRow(profile, toolCode);
        if (row == null || nzInt(row.getTier()) <= 0) {
            throw new BizException(ResultCode.BAD_REQUEST, "这件工具还没做出来");
        }
        return hand == null ? HomesteadHands.MAIN : HomesteadHands.OFF;
    }

    /**
     * 配装快照 token 是不是一件已经做出来、且正好落在这格上的工具:
     * 技能工具落工作主手(WEAPON),三门手艺的副手工具落 OFF_HAND;其余部位与没做出来的都不算。
     */
    private String loadoutTool(Profile profile, String slot, String token) {
        if (token == null || token.isBlank()) {
            return null;
        }
        HomesteadWorkHand hand = HomesteadWorkHand.find(token);
        if (hand == null && content.tool(token) == null) {
            return null;
        }
        String want = hand == null ? HomesteadHands.MAIN : HomesteadHands.OFF;
        if (!want.equals(slot)) {
            return null;
        }
        HomesteadTool tool = toolRow(profile, token);
        return tool != null && nzInt(tool.getTier()) > 0 ? token : null;
    }

    /** 分解实例:开工后按件计时,完成时返还蓝本材料 × 品质系数;锁定或穿在身上的不能分解 */
    @Transactional
    public Map<String, Object> dismantleGear(Long userId, Long familyId, Long gearId, boolean queued, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        HomesteadGear row = requireGear(profile, gearId);
        EquipmentDef def = requireGearDef(row);
        if (nzInt(row.getLocked()) > 0) {
            throw new BizException(ResultCode.BAD_REQUEST, "这件装备锁着呢,先解锁再分解");
        }
        if (wornSlotOf(profile, row.getId()) != null) {
            throw new BizException(ResultCode.BAD_REQUEST, "先把这件装备脱下来再分解");
        }
        if (allowOp(userId, opId)) {
            submitService(profile, HomesteadServiceTime.SALVAGE, String.valueOf(row.getId()), 1,
                    serviceMs(profile, HomesteadServiceTime.SALVAGE, HomesteadTier.of(def.requireLevel())),
                    new LinkedHashMap<>(), queued);
        }
        return snapshot(profile, settle);
    }

    /** 卖出实例:按阶层 × 品质 × 强化折成铜板(唯一口径 HomesteadGearValue);锁定或穿在身上不能卖 */
    @Transactional
    public Map<String, Object> sellGear(Long userId, Long familyId, Long gearId, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        HomesteadGear row = requireGear(profile, gearId);
        EquipmentDef def = requireGearDef(row);
        if (nzInt(row.getLocked()) > 0) {
            throw new BizException(ResultCode.BAD_REQUEST, "这件装备锁着呢,先解锁再卖出");
        }
        if (wornSlotOf(profile, row.getId()) != null) {
            throw new BizException(ResultCode.BAD_REQUEST, "先把这件装备脱下来再卖出");
        }
        long paid = -1;
        long base = gearSellPrice(HomesteadBonus.NONE, row, def, nzInt(row.getEnhance()));
        if (allowOp(userId, opId)) {
            var quote = gearSale(profile, effectiveBonus(profile, null, System.currentTimeMillis()), row, def);
            paid = settleDirectSale(profile, quote);
            // 卖掉的装备上的宝石照样退回背包,不让卖件把石头一起收走
            returnGems(profile, row);
            gearMapper.deleteById(row.getId());
            profile.gear.remove(row);
            playerMapper.updateProgress(profile.player);
        }
        return saleSnapshot(profile, settle, paid, base);
    }

    /** 与直售物品相同，预览报出保底售价和再得 1 铜板的概率。 */
    private HomesteadBonus.SaleQuote gearSale(Profile profile, HomesteadBonus.Bonus sellBonus,
                                                HomesteadGear row, EquipmentDef def) {
        return HomesteadGearValue.quote(content, HomesteadTier.of(def.requireLevel()), qualityOf(row), def.slot(),
                nzInt(row.getEnhance()), nzInt(row.getLegacyEnhance()), sellBonus, saleCarry(profile));
    }

    private long gearSellPrice(HomesteadBonus.Bonus sellBonus, HomesteadGear row, EquipmentDef def, int level) {
        return HomesteadGearValue.sellValue(content, HomesteadTier.of(def.requireLevel()),
                qualityOf(row), def.slot(), level, nzInt(row.getLegacyEnhance()), sellBonus);
    }

    private EnhanceDef.Level enhanceStep(Profile profile, int before, HomesteadGear gear) {
        var step = content.enhance().level(before);
        if (gear == null || step == null) return step;
        var def = requireGearDef(gear);
        if (!canEnhanceGear(def, gear)) return null;
        var sellBonus = bonusOf(profile, null);
        return gearEnhanceStep(gear, def, sellBonus, step);
    }

    private EnhanceDef.Level gearEnhanceStep(HomesteadGear gear, EquipmentDef def, HomesteadBonus.Bonus sellBonus, EnhanceDef.Level step) {
        int after = step.level();
        long resaleGain = gearSellPrice(sellBonus, gear, def, after) - gearSellPrice(sellBonus, gear, def, after - 1);
        return step.withMinCoins(resaleGain);
    }

    /** 锁定 / 解锁(防误分解与误重铸) */
    @Transactional
    public Map<String, Object> lockGear(Long userId, Long familyId, Long gearId, boolean locked, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        HomesteadGear row = requireGear(profile, gearId);
        if (allowOp(userId, opId)) {
            row.setLocked(locked ? 1 : 0);
            gearMapper.updateById(row);
        }
        return snapshot(profile, settle);
    }

    /** 重铸词缀:花铜板 + 稀有材质把词缀整组重掷(品质不变);没有词缀的打造装不用重铸 */
    @Transactional
    public Map<String, Object> rerollGear(Long userId, Long familyId, Long gearId, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        HomesteadGear row = requireGear(profile, gearId);
        if (nzInt(row.getLocked()) > 0) {
            throw new BizException(ResultCode.BAD_REQUEST, "这件装备锁着呢,先解锁再重铸");
        }
        RarityDef rarity = content.rarity(row.getQuality());
        EquipmentDef def = requireGearDef(row);
        if (isCarryGear(def) || rarity == null || rarity.affixes() <= 0) {
            throw new BizException(ResultCode.BAD_REQUEST, "这件装备没有词缀,不用重铸");
        }
        Map<String, Long> need = checkCost(profile, HomesteadConst.REROLL_COINS,
                List.of(ActionDef.ItemAmount.of(REROLL_ITEM, HomesteadConst.REROLL_RARE_QTY)));
        if (allowOp(userId, opId)) {
            applyItems(profile, Map.of(), need);
            profile.player.setCoins(clampCoins(nz(profile.player.getCoins()) - HomesteadConst.REROLL_COINS));
            int seq = nzInt(row.getRerollSeq());
            long base = HomesteadLoot.base(userId, "REROLL:" + row.getId(), seq);
            String affixes = HomesteadLoot.formatAffixes(HomesteadLoot.affixes(content, row.getQuality(), base, def.attackType() != null));
            row.setAffixes(affixes == null ? "" : affixes);
            row.setRerollSeq(seq + 1);
            gearMapper.updateById(row);
            playerMapper.updateProgress(profile.player);
        }
        return snapshot(profile, settle);
    }

    /**
     * 洗练:任务装备消耗 1 枚任务水晶，其他装备消耗 1 枚精工淬石，重掷总强度档(95%–105%)与焦点属性(+10%)。
     * 不改品质、不改词缀、不动强化;序号沿用 rerollSeq,洗练/重铸/升品共用同一条确定性序号。
     */
    @Transactional
    public Map<String, Object> refineGear(Long userId, Long familyId, Long gearId, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        HomesteadGear row = requireGear(profile, gearId);
        EquipmentDef def = requireGearDef(row);
        if (nzInt(row.getLocked()) > 0) {
            throw new BizException(ResultCode.BAD_REQUEST, "这件装备锁着呢,先解锁再洗练");
        }
        boolean taskGear = HomesteadConst.SOURCE_TASK.equals(def.source());
        if (!def.hasStats() && !taskGear) {
            throw new BizException(ResultCode.BAD_REQUEST, "这件没有可洗练的属性");
        }
        Map<String, Long> need = checkCost(profile, 0L,
                List.of(ActionDef.ItemAmount.of(taskGear ? QuestDef.TASK_CRYSTAL : HomesteadConst.REFINE_ITEM, HomesteadConst.REFINE_QTY)));
        if (allowOp(userId, opId)) {
            applyItems(profile, Map.of(), need);
            int seq = nzInt(row.getRerollSeq());
            // 洗练只掷总强度与焦点属性:焦点多 +10%,其余属性按 powerBp 等比缩放
            int powerBp = HomesteadConst.REFINE_POWER_MIN_BP + (int) Long.remainderUnsigned(
                    HomesteadLoot.base(userId, "REFINE:P:" + row.getId(), seq) >>> 8,
                    HomesteadConst.REFINE_POWER_MAX_BP - HomesteadConst.REFINE_POWER_MIN_BP + 1);
            EquipmentDef blueprint = content.gear(row.getGearCode());
            List<String> keys = blueprint == null ? List.of() : blueprint.stats().keySet().stream().sorted().toList();
            String focus = "";
            if (!keys.isEmpty()) {
                focus = keys.get((int) Long.remainderUnsigned(
                        HomesteadLoot.base(userId, "REFINE:F:" + row.getId(), seq) >>> 8, keys.size()));
            }
            row.setRefine(new HomesteadBonus.Refine(focus, powerBp).format());
            row.setRerollSeq(seq + 1);
            gearMapper.updateById(row);
            playerMapper.updateProgress(profile.player);
        }
        return snapshot(profile, settle);
    }

    /**
     * 工具加冕:满阶工具一次性投入 天外陨晶 ×2 + 铜板,永久 +2% 速度并把磨损阈值 ×2。
     * 不加冕也能玩满,加冕只是长尾维护的减负。
     */
    @Transactional
    public Map<String, Object> crownTool(Long userId, Long familyId, String toolCode, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        ToolDef def = content.tool(toolCode);
        if (def == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "没有这件工具");
        }
        HomesteadTool row = toolRow(profile, toolCode);
        if (row == null || nzInt(row.getTier()) < HomesteadConst.MAX_TOOL_TIER) {
            throw new BizException(ResultCode.BAD_REQUEST, "先把这件工具升到满阶再加冕");
        }
        if (nzInt(row.getCrowned()) > 0) {
            throw new BizException(ResultCode.BAD_REQUEST, "这件工具已经加冕过了");
        }
        Map<String, Long> need = checkCost(profile, HomesteadConst.CROWN_TOOL_COINS,
                List.of(ActionDef.ItemAmount.of(HomesteadConst.CROWN_TOOL_ITEM, HomesteadConst.CROWN_TOOL_QTY)));
        if (allowOp(userId, opId)) {
            applyItems(profile, Map.of(), need);
            profile.player.setCoins(clampCoins(nz(profile.player.getCoins()) - HomesteadConst.CROWN_TOOL_COINS));
            row.setCrowned(1);
            toolMapper.updateById(row);
            playerMapper.updateProgress(profile.player);
        }
        return snapshot(profile, settle);
    }

    /**
     * 套装加冕:穿够 9 件后一次性投入 天工精髓 ×1 + 铜板,该套档位换成 3/6/9、效果 ×1.5,磨损阈值 ×2。
     * 一件蓝本可同时计入家族套与战斗套,加冕互不影响。
     */
    @Transactional
    public Map<String, Object> crownSet(Long userId, Long familyId, String setCode, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        GearSetDef set = content.gearSet(setCode);
        if (set == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "没有这套套装");
        }
        java.util.Set<String> crowned = crownedSets(profile);
        if (crowned.contains(set.code())) {
            throw new BizException(ResultCode.BAD_REQUEST, "这套已经加冕过了");
        }
        List<HomesteadBonus.WornGear> worn = wornList(profile);
        int pieces = HomesteadBonus.setCounts(content, worn).getOrDefault(set.code(), 0);
        if (pieces < HomesteadConst.CROWN_SET_PIECES) {
            throw new BizException(ResultCode.BAD_REQUEST,
                    "先把这套穿够 " + HomesteadConst.CROWN_SET_PIECES + " 件再加冕");
        }
        Map<String, Long> need = checkCost(profile, HomesteadConst.CROWN_SET_COINS,
                List.of(ActionDef.ItemAmount.of(HomesteadConst.CROWN_SET_ITEM, HomesteadConst.CROWN_SET_QTY)));
        if (allowOp(userId, opId)) {
            applyItems(profile, Map.of(), need);
            profile.player.setCoins(clampCoins(nz(profile.player.getCoins()) - HomesteadConst.CROWN_SET_COINS));
            java.util.LinkedHashSet<String> next = new java.util.LinkedHashSet<>(crowned);
            next.add(set.code());
            profile.player.setCrownedSets(String.join(",", next));
            playerMapper.updateProgress(profile.player);
        }
        return snapshot(profile, settle);
    }

    /**
     * 升品:同家族 3 件同品质合成高一档(基底 1 件 + 垫子 2 件,净损 2 件),上限 EPIC。
     * 基底保留强化 / 磨损,词缀按新品质重掷(品质高一档词缀条数也变多);
     * 锁定或穿在身上的都不能参与,垫子必须是同一部位家族、同一品质。
     * 任务装备三件各只有一件,没有同款可当垫子,升阶不收垫子、只收天然砥石与铜板。
     */
    @Transactional
    public Map<String, Object> ascendGear(Long userId, Long familyId, Long gearId,
                                          List<Long> materialIds, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        HomesteadGear base = requireGear(profile, gearId);
        EquipmentDef baseDef = requireGearDef(base);
        if (nzInt(base.getLocked()) > 0) {
            throw new BizException(ResultCode.BAD_REQUEST, "这件装备锁着呢,先解锁再升品");
        }
        if (wornSlotOf(profile, base.getId()) != null) {
            throw new BizException(ResultCode.BAD_REQUEST, "先把这件装备脱下来再升品");
        }
        List<RarityDef> rarities = content.rarities();
        int index = rarityIndex(rarities, base.getQuality());
        if (index < 0 || index + 1 >= rarities.size()) {
            throw new BizException(ResultCode.BAD_REQUEST, "这件已经是最高品质,升不上去了");
        }
        RarityDef next = rarities.get(index + 1);
        if (HomesteadConst.QUALITY_LEGENDARY.equals(next.code())) {
            if (isCarryGear(baseDef)) throw new BizException(ResultCode.BAD_REQUEST, "行囊 T9 暂未开放");
            throw new BizException(ResultCode.BAD_REQUEST, "传说品质只能靠掉落,升品到史诗封顶");
        }
        // 任务装备升阶用任务水晶代替垫子，铜板费用按普通装备的四分之三计算
        boolean taskGear = HomesteadConst.SOURCE_TASK.equals(baseDef.source());
        int needPads = taskGear ? 0 : HomesteadConst.ASCEND_MATERIALS;
        List<Long> pads = materialIds == null ? List.of() : materialIds;
        if (pads.size() != needPads) {
            throw new BizException(ResultCode.BAD_REQUEST, taskGear
                    ? "任务装备只有一件,升阶不用垫子"
                    : "升品要带 2 件同家族同品质的垫子");
        }
        Set<Long> seen = new HashSet<>();
        List<HomesteadGear> consumed = new ArrayList<>();
        for (Long padId : pads) {
            if (padId == null || padId.equals(gearId) || !seen.add(padId)) {
                throw new BizException(ResultCode.BAD_REQUEST, "垫子不能重复,也不能拿基底自己当垫子");
            }
            HomesteadGear pad = requireGear(profile, padId);
            EquipmentDef padDef = requireGearDef(pad);
            if (!baseDef.slot().equals(padDef.slot())) {
                throw new BizException(ResultCode.BAD_REQUEST, "垫子要和基底同一个部位");
            }
            if (!qualityOf(base).equals(qualityOf(pad))) {
                throw new BizException(ResultCode.BAD_REQUEST, "垫子要和基底同品质");
            }
            if (nzInt(pad.getLocked()) > 0) {
                throw new BizException(ResultCode.BAD_REQUEST, "垫子锁着呢,先解锁");
            }
            if (wornSlotOf(profile, pad.getId()) != null) {
                throw new BizException(ResultCode.BAD_REQUEST, "垫子还穿在身上,先脱下来");
            }
            consumed.add(pad);
        }
        WorkCost cost = ascendCost(baseDef, index + 1);
        Map<String, Long> need = checkCost(profile, cost.coins(), cost.materials());
        if (allowOp(userId, opId)) {
            applyItems(profile, Map.of(), need);
            profile.player.setCoins(clampCoins(nz(profile.player.getCoins()) - cost.coins()));
            for (HomesteadGear pad : consumed) {
                returnGems(profile, pad);
                gearMapper.deleteById(pad.getId());
                profile.gear.remove(pad);
            }
            startProject(profile, "ASCEND", gearId.toString(), index + 1, cost.days());
            playerMapper.updateProgress(profile.player);
        }
        return snapshot(profile, settle);
    }

    /**
     * 合并同格两件材质版(计划 §3.4.1):主材版 + 特产版 → 第三件独立蓝本(source=MERGE)。
     * 兼容图与新图都走制造工位。排队预留两件实例，完工消耗材料与铜钱，同时退回宝石。
     * 品质取高、强化取较高一件的 70%(向下取整),词缀与精炼不继承。
     * 产物蓝本不再参与合并(它只出现在配方产物侧,不构成配对键)。
     */
    @Transactional
    public Map<String, Object> mergeGear(Long userId, Long familyId, Long gearId, Long withGearId, String opId) {
        return mergeGear(userId, familyId, gearId, withGearId, null, false, opId);
    }

    @Transactional
    public Map<String, Object> mergeGear(Long userId, Long familyId, Long gearId, Long withGearId,
                                          String blueprintCode, boolean queued, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        if (gearId == null || withGearId == null || gearId.equals(withGearId)) {
            throw new BizException(ResultCode.BAD_REQUEST, "合并要选两件不同的装备");
        }
        List<HomesteadGear> inputs = new ArrayList<>();
        for (Long id : List.of(gearId, withGearId)) {
            HomesteadGear row = requireGear(profile, id);
            if (nzInt(row.getLocked()) > 0) {
                throw new BizException(ResultCode.BAD_REQUEST, "有装备锁着呢,先解锁再合并");
            }
            if (wornSlotOf(profile, row.getId()) != null) {
                throw new BizException(ResultCode.BAD_REQUEST, "先把两件都脱下来再合并");
            }
            if (row.getAffixes() != null && !row.getAffixes().isBlank()) {
                throw new BizException(ResultCode.BAD_REQUEST, "带词缀的装备不能合并,先重铸掉词缀");
            }
            inputs.add(row);
        }
        if (blueprintCode != null && !blueprintCode.isBlank()) {
            var blueprint = content.crafting().blueprint(blueprintCode);
            if (blueprint == null || !HomesteadCrafting.MERGE.equals(blueprint.type()) || !craftBlueprintUnlocked(profile, blueprint)) {
                throw new BizException(ResultCode.BAD_REQUEST, "先习得对应的合并图样");
            }
            inputs = orderedMergeInputs(blueprint, inputs);
            if (inputs.isEmpty() || inputs.stream().anyMatch(row -> decodeCraftSpec(row.getCraftSpec()) == null)) {
                throw new BizException(ResultCode.BAD_REQUEST, "合并需要图样指定的两件成品及其工艺记录");
            }
            Set<Long> protectedIds = mergeLoadoutIds(profile);
            if (inputs.stream().anyMatch(row -> protectedIds.contains(row.getId()))) {
                throw new BizException(ResultCode.BAD_REQUEST, "先从保存的配装中移除合并用的装备");
            }
            EquipmentDef product = content.gear(blueprint.output());
            int band = gearBand(product);
            if (band > profile.player.getGearCraftTier()) throw new BizException(ResultCode.BAD_REQUEST, "先研习这一档装备工艺");
            requireSkillLevel(profile, blueprint.workshop(), blueprint.level(), "合并这两件装备");
            checkCost(profile, blueprint.coins(), blueprint.materials());
            if (allowOp(userId, opId)) {
                submitService(profile, HomesteadServiceTime.GEAR, blueprint.output(), 1,
                        craftPerMs(profile, HomesteadServiceTime.GEAR, band, blueprint.level(), blueprint.workshop()),
                        Map.of("mergeIds", inputs.stream().map(HomesteadGear::getId).toList()), queued);
            }
            return snapshot(profile, settle);
        }
        EquipmentDef left = requireGearDef(inputs.get(0));
        EquipmentDef right = requireGearDef(inputs.get(1));
        if (!HomesteadConst.SOURCE_CRAFT.equals(left.source()) || !HomesteadConst.SOURCE_CRAFT.equals(right.source())) {
            throw new BizException(ResultCode.BAD_REQUEST, "只有同格的主材版与特产版才能合并");
        }
        GearMergeDef recipe = content.mergeRecipeOfPair(left.code(), right.code());
        if (recipe == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "这两件不是同一格的主材版与特产版");
        }
        EquipmentDef product = content.gear(recipe.code());
        if (product == null || !HomesteadConst.SOURCE_MERGE.equals(product.source())) {
            throw new BizException(ResultCode.BAD_REQUEST, "合并蓝图不在图鉴里");
        }
        List<ActionDef.ItemAmount> cost = new ArrayList<>(recipe.materials());
        cost.addAll(recipe.advanced());
        checkCost(profile, recipe.coins(), currentIngredients(profile, cost));
        if (allowOp(userId, opId)) {
            String workshop = HomesteadCrafting.equipmentWorkshop(left);
            submitService(profile, HomesteadServiceTime.GEAR, product.code(), 1,
                    craftPerMs(profile, HomesteadServiceTime.GEAR, gearBand(product), product.requireLevel(), workshop),
                    Map.of("mergeIds", inputs.stream().map(HomesteadGear::getId).toList()), queued);
        }
        return snapshot(profile, settle);
    }

    private List<HomesteadGear> orderedMergeInputs(HomesteadCrafting.Blueprint blueprint, List<HomesteadGear> inputs) {
        if (inputs.size() != 2 || inputs.get(0) == null || inputs.get(1) == null) return List.of();
        var seen = inputs.stream().map(HomesteadGear::getGearCode).toList();
        if (seen.equals(blueprint.inputs())) return inputs;
        if (seen.reversed().equals(blueprint.inputs())) return inputs.reversed();
        return List.of();
    }

    private Set<Long> mergeLoadoutIds(Profile profile) {
        Set<Long> ids = new HashSet<>();
        if (profile.loadouts.isEmpty()) return ids;
        var inputCodes = content.crafting().blueprints().stream()
                .filter(b -> HomesteadCrafting.MERGE.equals(b.type())).flatMap(b -> b.inputs().stream())
                .collect(java.util.stream.Collectors.toSet());
        for (var loadout : profile.loadouts) {
            Set<Long> used = new HashSet<>();
            for (var slot : parsePayload(loadout.getPayload()).entrySet()) {
                String token = slot.getValue();
                if (inputCodes.contains(token)) {
                    var row = resolveInstance(profile, slot.getKey(), token, used);
                    if (row != null) ids.add(row.getId());
                } else if (token.chars().allMatch(Character::isDigit)) {
                    try {
                        long id = Long.parseLong(token);
                        used.add(id);
                        ids.add(id);
                    } catch (NumberFormatException ignored) {
                        // 与配装应用相同，忽略无法解析的旧实例编号。
                    }
                }
            }
        }
        return ids;
    }

    private JobOutcome mergeGearUnit(Profile profile, ServiceJob job, EquipmentDef product, List<?> ids,
                                     Map<String, Object> summary) {
        var blueprint = content.crafting().blueprintFor(product.code());
        if (ids.size() != 2 || ids.get(0).equals(ids.get(1)) || !craftBlueprintUnlocked(profile, blueprint)) {
            return new JobOutcome(0, true, "MISSING", summary);
        }
        List<HomesteadGear> found = new ArrayList<>();
        for (Object id : ids) found.add(gearById(profile, asLong(id)));
        List<HomesteadGear> inputs = blueprint == null ? found : orderedMergeInputs(blueprint, found);
        if (inputs.isEmpty() || inputs.stream().anyMatch(row -> row == null || nzInt(row.getLocked()) > 0
                || pending(profile, "ASCEND", String.valueOf(row.getId()))
                || wornSlotOf(profile, row.getId()) != null || row.getAffixes() != null && !row.getAffixes().isBlank()
                || blueprint != null && row.getCraftSpec() == null)) {
            return new JobOutcome(0, true, "FEED", summary);
        }
        HomesteadGear first = inputs.getFirst();
        HomesteadGear second = inputs.getLast();
        HomesteadCrafting.Spec spec = null;
        long coins;
        List<ActionDef.ItemAmount> materials;
        String workshop = HomesteadCrafting.equipmentWorkshop(requireGearDef(first));
        if (blueprint == null) {
            var old = content.mergeRecipeOfPair(first.getGearCode(), second.getGearCode());
            if (old == null || !product.code().equals(old.code())) return new JobOutcome(0, true, "FEED", summary);
            coins = old.coins();
            var costs = new ArrayList<>(old.materials());
            costs.addAll(old.advanced());
            materials = currentIngredients(profile, costs);
        } else {
            coins = blueprint.coins();
            materials = blueprint.materials();
            workshop = blueprint.workshop();
            spec = content.crafting().merge(product, decodeCraftSpec(first.getCraftSpec()), decodeCraftSpec(second.getCraftSpec()));
        }
        String shortfall = serviceShortfall(profile, coins, materials);
        if (shortfall != null) return new JobOutcome(0, true, shortfall, summary);
        payWorkshop(profile, coins, materials, false, HomesteadServiceFind.ENHANCE, HomesteadTier.of(product.requireLevel()));
        String quality = HomesteadMerge.higherQuality(qualityOf(first), qualityOf(second), content.rarities());
        HomesteadGear result = insertGear(profile, profile.player.getUserId(),
                new HomesteadLoot.Instance(product.code(), quality, ""));
        result.setEnhance(HomesteadMerge.enhance(nzInt(first.getEnhance()), nzInt(second.getEnhance())));
        if (spec != null) result.setCraftSpec(encodeCraftSpec(spec));
        gearMapper.updateById(result);
        for (HomesteadGear input : inputs) {
            returnGems(profile, input);
            gearMapper.deleteById(input.getId());
            profile.gear.remove(input);
        }
        int band = gearBand(product);
        long xp = content.timedXpFor(HomesteadServiceTime.rewardMs(HomesteadServiceTime.GEAR, band),
                band, skillOf(profile, workshop).getLevel());
        grantServiceExperience(profile, skillOf(profile, workshop), serviceXp(profile, workshop, xp));
        addSummaryNumber(summary, "spentCoins", coins);
        addSummaryCounts(summary, "gained", Map.of(product.code(), 1L));
        summary.put("gear", product.code());
        return new JobOutcome(1, false, null, summary, List.of(ServiceRun.of((int) serviceSharesBefore(profile, job) + 1, true, Map.of(product.code(), 1L))));
    }

    @Transactional
    public Map<String, Object> gearStance(Long userId, Long familyId, long gearId, String stance, String opId) {
        Profile profile = load(userId, familyId);
        var settle = advance(profile, familyId);
        HomesteadGear gear = requireGear(profile, gearId);
        var spec = decodeCraftSpec(gear.getCraftSpec());
        if (spec == null || stance == null || !spec.stances().containsKey(stance)) {
            throw new BizException(ResultCode.BAD_REQUEST, "这件装备没有该工艺姿态");
        }
        if (allowOp(userId, opId)) {
            gear.setCraftSpec(encodeCraftSpec(spec.withStance(stance)));
            gearMapper.updateById(gear);
        }
        return snapshot(profile, settle);
    }

    /** 品质在内容表里排第几档(0 = 最低);未知按最低档处理 */
    private int rarityIndex(List<RarityDef> rarities, String quality) {
        String code = quality == null || quality.isBlank() ? HomesteadConst.QUALITY_COMMON : quality;
        for (int i = 0; i < rarities.size(); i++) {
            if (code.equals(rarities.get(i).code())) {
                return i;
            }
        }
        return -1;
    }

    private String qualityOf(HomesteadGear row) {
        return row.getQuality() == null || row.getQuality().isBlank()
                ? HomesteadConst.QUALITY_COMMON : row.getQuality();
    }

    @Transactional
    public Map<String, Object> autoWear(Long userId, Long familyId, String focus, String opId) {
        return autoWear(userId, familyId, focus, null, null, opId);
    }

    /** 与确认穿戴共用候选、槽位及套装比较，不结算工作，不替玩家改装备。 */
    @Transactional(readOnly = true)
    public Map<String, Object> previewAutoWear(Long userId, String focus, String skill) {
        Profile profile = previewProfile(userId);
        readActiveJobs(profile);
        return autoPlan(profile, focus, skill).view();
    }

    @Transactional
    public Map<String, Object> autoWear(Long userId, Long familyId, String focus, String skill, String expected, String opId) {
        Profile profile = load(userId, familyId);
        var settle = advance(profile, familyId);
        var plan = autoPlan(profile, focus, skill);
        if (expected != null && !expected.equals(plan.view().get("stamp"))) {
            var out = new LinkedHashMap<>(snapshot(profile, settle));
            out.put("gearPlanChanged", true);
            return out;
        }
        if (allowOp(userId, opId)) {
            for (var change : plan.changes()) {
                setWear(profile, userId, change.slot(), change.nextId(), change.nextTool());
            }
            profile.player.setActiveHand(activeHand(profile));
            playerMapper.updateProgress(profile.player);
        }
        return snapshot(profile, settle);
    }

    private record WearChange(String slot, Long currentId, String currentTool, Long nextId, String nextTool) {}
    private record AutoPlan(List<WearChange> changes, Map<String, Object> view) {}

    private AutoPlan autoPlan(Profile profile, String focus, String skill) {
        String want = focus == null || focus.isBlank() ? "SPEED" : focus.trim().toUpperCase(java.util.Locale.ROOT);
        if (!AUTO_FOCUS.contains(want)) {
            throw new BizException(ResultCode.BAD_REQUEST, "没有这种追求方向");
        }
        List<HomesteadGear> candidates = new ArrayList<>();
        for (HomesteadGear row : profile.gear) {
            EquipmentDef def = content.gear(row.getGearCode());
            if (def == null) {
                continue;
            }
            // 行囊件(食盒/水囊)与任务件不参与一键最优:它们不占 12 个战斗/生产格
            if (isCarryGear(def)) {
                continue;
            }
            if (HomesteadConst.SOURCE_TASK.equals(def.source())) {
                continue;
            }
            if (wearable(profile, def, row)) candidates.add(row);
        }
        candidates.sort(Comparator.comparingLong(HomesteadGear::getId));
        SkillDef target = skill == null || skill.isBlank() ? null : content.skill(skill);
        if (target == null && skill != null && !skill.isBlank()) {
            throw new BizException(ResultCode.BAD_REQUEST, "没有这门手艺");
        }
        long now = System.currentTimeMillis();
        var original = profile.wear;
        try {
            if ("POWER".equals(want)) {
                if (target != null) throw new BizException(ResultCode.BAD_REQUEST, "战力选装不指定手艺");
                selectPowerOutfit(profile, candidates);
            } else if (target == null) {
                var chosen = combinedOutfit(candidates, want);
                var main = gearById(profile, chosen.get(HomesteadHands.MAIN));
                boolean twoHands = main != null && HomesteadHands.twoHanded(content.gear(main.getGearCode()));
                chosen.forEach((slot, id) -> {
                    boolean blocked = HomesteadHands.OFF.equals(slot) && twoHands;
                    String tool = id == null && !blocked ? wornToolCode(profile, slot) : null;
                    profile.wear = replacing(profile.wear, slot, id, tool);
                });
            } else {
                selectWorkOutfit(profile, candidates, target, want, now);
            }
            var proposed = profile.wear;
            profile.wear = original;
            var changes = wearChanges(profile, proposed, HomesteadConst.GEAR_SLOTS);
            var view = compareOutfit(profile, proposed, now);
            view.put("focus", want);
            view.put("skill", target == null ? "" : target.code());
            view.put("changes", changes);
            // 只作并发更新检查。提交时重新按本人的背包和穿戴计算，不接受客户端配装清单。
            view.put("stamp", Integer.toUnsignedString(view.hashCode(), 36));
            return new AutoPlan(changes, view);
        } finally {
            profile.wear = original;
        }
    }

    private List<WearChange> wearChanges(Profile profile, List<HomesteadWear> proposed, Iterable<String> slots) {
        var changes = new ArrayList<WearChange>();
        for (String slot : slots) {
            var before = wearRow(profile, slot);
            var after = proposed.stream().filter(w -> slot.equals(w.getSlotCode())).findFirst().orElse(null);
            Long id = before == null ? null : before.getGearId();
            String tool = before == null ? null : before.getToolCode();
            Long next = after == null ? null : after.getGearId();
            String nextTool = after == null ? null : after.getToolCode();
            if (!java.util.Objects.equals(id, next) || !java.util.Objects.equals(tool, nextTool)) {
                changes.add(new WearChange(slot, id, tool, next, nextTool));
            }
        }
        return changes;
    }

    private List<HomesteadWear> replacing(List<HomesteadWear> current, String slot, Long id, String tool) {
        var next = new ArrayList<>(current);
        next.removeIf(w -> slot.equals(w.getSlotCode()) || id != null && id.equals(w.getGearId()));
        var item = new HomesteadWear();
        item.setSlotCode(slot);
        item.setGearId(id);
        item.setToolCode(tool);
        next.add(item);
        return next;
    }

    private Map<String, Long> improvedSlots(Profile profile, List<HomesteadGear> candidates,
                                            String skill, ActionDef action, String focus) {
        var current = new LinkedHashMap<String, Long>();
        for (var row : profile.wear) {
            if (row.getGearId() != null && HomesteadConst.GEAR_SLOTS.contains(row.getSlotCode())) {
                current.put(row.getSlotCode(), row.getGearId());
            }
        }
        var pieces = new LinkedHashMap<Long, HomesteadBonus.WornGear>();
        for (var gear : candidates) pieces.put(gear.getId(), worn(gear));
        var eligible = Set.copyOf(pieces.keySet());
        current.values().forEach(id -> {
            var gear = gearById(profile, id);
            if (gear != null) pieces.computeIfAbsent(id, key -> worn(gear));
        });
        return HomesteadWorkOutfit.improvements(content, skill, action, focus,
                crownedSets(profile), current, pieces, eligible);
    }

    /** 战力目标同时比较整套的属性上限与加冕收益。武器按双手组合判断，不提升就保留手上工具。 */
    private void selectPowerOutfit(Profile profile, List<HomesteadGear> candidates) {
        var crowns = crownedSets(profile);
        var improved = improvedSlots(profile, candidates, null, null, "POWER");
        for (var entry : improved.entrySet()) profile.wear = replacing(profile.wear, entry.getKey(), entry.getValue(), null);
        var weapons = new LinkedHashMap<String, Long>();
        chooseWeapons(candidates, "POWER", weapons);
        if (weapons.isEmpty()) return;
        var original = profile.wear;
        int previous = HomesteadBonus.powerOf(content, wornList(profile), crowns);
        var main = gearById(profile, weapons.get(HomesteadHands.MAIN));
        boolean twoHands = main != null && HomesteadHands.twoHanded(content.gear(main.getGearCode()));
        for (var entry : weapons.entrySet()) {
            String tool = entry.getValue() == null && !twoHands ? wornToolCode(profile, entry.getKey()) : null;
            profile.wear = replacing(profile.wear, entry.getKey(), entry.getValue(), tool);
        }
        if (HomesteadBonus.powerOf(content, wornList(profile), crowns) <= previous) profile.wear = original;
    }

    /** 手艺模式只接受对所选技能确实有效的提升。武器不抢工具位，必要时可换上已有的工具。 */
    private void selectWorkOutfit(Profile profile, List<HomesteadGear> candidates, SkillDef skill, String focus, long now) {
        if ("YIELD".equals(focus) && !SkillDef.KIND_GATHER.equals(skill.kind())) return;
        if ("XP".equals(focus) && skillOf(profile, skill.code()).getLevel() >= content.maxLevel()) return;
        var action = sheetAction(profile, skill);
        var original = profile.wear;
        var proposed = improvedSlots(profile, candidates, skill.code(), action, focus);
        int score = HomesteadWorkOutfit.value(sheetBonus(profile, skill, action, now), focus);
        for (var entry : proposed.entrySet()) {
            profile.wear = replacing(profile.wear, entry.getKey(), entry.getValue(), null);
        }
        int next = HomesteadWorkOutfit.value(sheetBonus(profile, skill, action, now), focus);
        if (next <= score) profile.wear = original;
        else score = next;

        for (var tool : profile.tools) {
            if (nzInt(tool.getTier()) <= 0) continue;
            String code = tool.getToolCode();
            var hand = HomesteadWorkHand.find(code);
            String slot = hand == null ? HomesteadHands.MAIN : HomesteadHands.OFF;
            if (code.equals(wornToolCode(profile, slot))) continue;
            if (hand != null) {
                if (hand != HomesteadWorkHand.forSkill(skill) || HomesteadHands.twoHanded(heldGear(profile, HomesteadHands.MAIN))) continue;
            } else {
                var def = content.tool(code);
                if (def == null || !HomesteadTrade.sharedServiceSkill(def.skill()).equals(HomesteadTrade.sharedServiceSkill(skill.code()))) continue;
            }
            var before = profile.wear;
            profile.wear = replacing(before, slot, null, code);
            int after = HomesteadWorkOutfit.value(sheetBonus(profile, skill, action, now), focus);
            if (after > score) score = after;
            else profile.wear = before;
        }
    }

    /** 综合搭配沿用战力与追求项加权，只有明确选择此模式才会按战斗武器替换手上工具。 */
    private Map<String, Long> combinedOutfit(List<HomesteadGear> candidates, String want) {
        Map<String, Long> chosen = new LinkedHashMap<>();
        Set<Long> used = new HashSet<>();
        chooseWeapons(candidates, want, chosen);
        for (String slot : HomesteadConst.GEAR_SLOTS) {
            if (HomesteadHands.MAIN.equals(slot) || HomesteadHands.OFF.equals(slot)) continue;
            String family = familyOf(slot);
            HomesteadGear best = null;
            long bestScore = Long.MIN_VALUE;
            for (HomesteadGear row : candidates) {
                EquipmentDef def = content.gear(row.getGearCode());
                if (def == null || !family.equals(def.slot()) || used.contains(row.getId())) {
                    continue;
                }
                long score = autoScore(row, want);
                if (score > bestScore) {
                    bestScore = score;
                    best = row;
                }
            }
            if (best != null) {
                used.add(best.getId());
                chosen.put(slot, best.getId());
            }
        }
        return chosen;
    }

    /** 保存配装:把当前穿戴快照写进指定配装(存蓝本编码,实例分解后该格自动跳过);空穿戴不能存 */
    @Transactional
    public Map<String, Object> saveLoadout(Long userId, Long familyId, int index, String name, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        HomesteadLoadout row = requireLoadout(profile, index);
        String payload = payloadOf(profile);
        if (payload.isBlank()) {
            throw new BizException(ResultCode.BAD_REQUEST, "身上还没穿戴，存不了配装");
        }
        if (allowOp(userId, opId)) {
            row.setPayload(payload);
            row.setCombatSkills(combatSnapshot(profile));
            row.setName(name == null ? "" : name.trim());
            loadoutMapper.updateById(row);
        }
        return snapshot(profile, settle);
    }

    /**
     * 新建配装:把当前穿戴整套存成一条,名称留空;名称与内容之后再改。
     * 前两套免费,第 3 套起按价目扣铜板;列表里只出现建好的配装,空穿戴不允许建。
     */
    @Transactional
    public Map<String, Object> createLoadout(Long userId, Long familyId, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        String payload = payloadOf(profile);
        if (payload.isBlank()) {
            throw new BizException(ResultCode.BAD_REQUEST, "身上还没穿戴，先穿上装备再新建配装");
        }
        int index = 0;
        HomesteadLoadout slot = null;
        for (int i = 1; i <= HomesteadConst.MAX_LOADOUTS; i++) {
            HomesteadLoadout row = findLoadout(profile, i);
            if (row == null || row.getPayload() == null || row.getPayload().isBlank()) {
                index = i;
                slot = row;
                break;
            }
        }
        if (index == 0) {
            throw new BizException(ResultCode.BAD_REQUEST, "配装位满了，最多能存 " + HomesteadConst.MAX_LOADOUTS + " 套");
        }
        // 复用的空行是以前买下的位置,不再扣费;真缺一整行才按序号收费
        long price = slot == null ? HomesteadConst.loadoutPrice(index) : 0L;
        if (price > 0 && nz(profile.player.getCoins()) < price) {
            throw new BizException(ResultCode.BAD_REQUEST, "铜板不够，第 " + index + " 套配装要 " + price + " 铜板");
        }
        if (allowOp(userId, opId)) {
            if (price > 0) {
                profile.player.setCoins(clampCoins(nz(profile.player.getCoins()) - price));
            }
            String skills = combatSnapshot(profile);
            if (slot == null) {
                slot = new HomesteadLoadout();
                slot.setUserId(userId);
                slot.setSlotIndex(index);
                slot.setName("");
                slot.setPayload(payload);
                slot.setCombatSkills(skills);
                loadoutMapper.insert(slot);
                profile.loadouts.add(slot);
            } else {
                slot.setPayload(payload);
                slot.setCombatSkills(skills);
                loadoutMapper.updateById(slot);
            }
            playerMapper.updateProgress(profile.player);
        }
        return snapshot(profile, settle);
    }

    /** 被动比较不结算存档。开工/出战保留未指定的格子，装备页整套应用时按预设本身还原。 */
    @Transactional(readOnly = true)
    public Map<String, Object> previewLoadout(Long userId, int index, boolean keepMissing) {
        Profile profile = previewProfile(userId);
        readActiveJobs(profile);
        profile.professions = readProfessions(profile);
        return loadoutPlan(profile, requireLoadout(profile, index), keepMissing);
    }

    private Map<String, Object> loadoutPlan(Profile profile, HomesteadLoadout row, boolean keepMissing) {
        String raw = row.getPayload();
        if (raw == null || raw.isBlank()) throw new BizException(ResultCode.BAD_REQUEST, "这套配装还是空的");
        var payload = parsePayload(raw);
        var proposed = resolveLoadoutWear(profile, payload, keepMissing);
        var result = compareOutfit(profile, proposed, System.currentTimeMillis());
        result.put("index", row.getSlotIndex());
        result.put("keepMissing", keepMissing);
        result.put("changes", wearChanges(profile, proposed, loadoutSlots()));
        var unavailable = new ArrayList<String>();
        for (var entry : payload.entrySet()) {
            var next = proposed.stream().filter(w -> entry.getKey().equals(w.getSlotCode())).findFirst().orElse(null);
            var piece = next == null ? null : gearById(profile, next.getGearId());
            String token = entry.getValue();
            if (next == null || !token.equals(next.getToolCode()) && (piece == null
                    || !token.equals(piece.getGearCode()) && !token.equals(String.valueOf(piece.getId())))) {
                unavailable.add(entry.getKey());
            }
        }
        result.put("unavailable", unavailable);
        result.put("skills", combatSkillCounts(row.getCombatSkills()));
        var original = profile.wear;
        try {
            profile.wear = proposed;
            var main = heldGear(profile, HomesteadHands.MAIN);
            var off = heldGear(profile, HomesteadHands.OFF);
            var active = off != null && (main == null || raw.endsWith(",ACTIVE_OFF")) ? off : main;
            var type = active == null ? null : active.attackType();
            var loadout = new HomesteadDuel.Loadout(type,
                    HomesteadBonus.combatStats(content, wornList(profile), crownedSets(profile)), profile.professions);
            result.put("attackType", type == null ? "UNARMED" : type.name());
            result.put("maxHp", HomesteadDuel.maxHp(loadout));
            result.put("rareBonusBp", loadout.stats().value(CombatStat.RARE_BONUS));
            result.put("stats", loadout.stats().view());
        } finally {
            profile.wear = original;
        }
        result.put("stamp", Integer.toUnsignedString(java.util.Objects.hash(raw, row.getCombatSkills(), result), 36));
        return result;
    }

    /** 应用配装:按快照整套换上(快照里没有的格子脱下);同蓝本多件穿强化最高的,实例已分解或等级不够则跳过 */
    @Transactional
    public Map<String, Object> applyLoadout(Long userId, Long familyId, int index, String opId) {
        return applyLoadout(userId, familyId, index, null, opId);
    }

    @Transactional
    public Map<String, Object> applyLoadout(Long userId, Long familyId, int index, String expected, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        HomesteadLoadout row = requireLoadout(profile, index);
        if (row.getPayload() == null || row.getPayload().isBlank()) {
            throw new BizException(ResultCode.BAD_REQUEST, "这套配装还是空的");
        }
        if (expected != null && !expected.equals(loadoutPlan(profile, row, false).get("stamp"))) {
            var out = new LinkedHashMap<>(snapshot(profile, settle));
            out.put("gearPlanChanged", true);
            return out;
        }
        if (allowOp(userId, opId)) {
            applyLoadoutInternal(profile, userId, row);
            playerMapper.updateProgress(profile.player);
        }
        return snapshot(profile, settle);
    }

    /**
     * 把一份预设快照落到穿戴格:快照里没有的格脱下;used 保证戒指两格/主副手不抢同一件,
     * 末了按快照末尾的 ACTIVE_OFF 复原主攻手。
     */
    private void applyLoadoutInternal(Profile profile, Long userId, HomesteadLoadout row) {
        applyLoadoutInternal(profile, userId, row, false);
    }

    /**
     * 把一份预设落到穿戴格,顺带换上这套配装的技能栏(老配装没有技能快照就不动技能栏)。
     * keepMissing = 自动换装时保留快照里没写的格子(当前穿着的继续穿着)。
     */
    private void applyLoadoutInternal(Profile profile, Long userId, HomesteadLoadout row, boolean keepMissing) {
        String raw = row.getPayload();
        Map<String, String> payload = parsePayload(raw);
        boolean carryTouched = false;
        for (var selected : resolveLoadoutWear(profile, payload, keepMissing)) {
            String slot = selected.getSlotCode();
            setWear(profile, userId, slot, selected.getGearId(), selected.getToolCode());
            if (HomesteadConst.CARRY_SLOTS.contains(slot)) carryTouched = true;
        }
        // 行囊换装会改袋子容量:超出新容量的随身品原数退回背包(守恒),与手动换装同口径
        if (carryTouched) {
            restoreCarryCapacity(profile);
        }
        if (!keepMissing || !payload.isEmpty()) profile.player.setActiveHand(raw != null && raw.endsWith(",ACTIVE_OFF")
                ? HomesteadHands.OFF : HomesteadHands.MAIN);
        profile.player.setActiveHand(activeHand(profile));
        applyCombatSnapshot(profile, row.getCombatSkills());
    }

    /** 开工与预览共用选装规则。这里只生成新格子，不改原穿戴，不写库或触碰随身品。 */
    private List<HomesteadWear> resolveLoadoutWear(Profile profile, Map<String, String> payload, boolean keepMissing) {
        List<String> slots = loadoutSlots();
        Set<Long> used = new HashSet<>();
        Map<String, HomesteadGear> resolved = new LinkedHashMap<>();
        Map<String, String> tools = new LinkedHashMap<>();
        for (String slot : slots) {
            String token = payload.get(slot);
            HomesteadGear gear = resolveInstance(profile, slot, token, used);
            resolved.put(slot, gear);
            // 工具也是装备:快照里存的是工具编码(toolCode),与武器同一格
            String tool = gear == null ? loadoutTool(profile, slot, token) : null;
            if (tool != null) {
                tools.put(slot, tool);
            }
        }
        var selections = new ArrayList<HomesteadWear>();
        boolean twoHands = false;
        for (String slot : slots) {
            HomesteadGear gear = resolved.get(slot);
            String tool = tools.get(slot);
            // 快照没提这一格:自动换装(keepMissing)连装备一起留着;普通应用配装只留工具
            boolean unlisted = !payload.containsKey(slot);
            if (gear == null && tool == null && (keepMissing || unlisted)) {
                HomesteadWear current = profile.wear.stream().filter(w -> slot.equals(w.getSlotCode())).findFirst().orElse(null);
                if (current != null && current.getGearId() != null) {
                    if (keepMissing && used.add(current.getGearId())) {
                        gear = gearById(profile, current.getGearId());
                    }
                } else if (current != null && current.getGearId() == null
                        && current.getToolCode() != null && !current.getToolCode().isBlank()) {
                    // 工具是工作装备,不写进战斗配装:套一套配装不该把手上的工具卸掉(双手武器仍会把它挤掉)
                    tool = current.getToolCode();
                }
            }
            // 行囊/任务格没人穿过就不必为它们建空行
            if (gear == null && tool == null && wearRow(profile, slot) == null) {
                continue;
            }
            // 主手先于副手解析，按本次将穿上的武器判断占用，不能读旧的主手。
            if (HomesteadHands.MAIN.equals(slot)) {
                twoHands = gear != null && HomesteadHands.twoHanded(content.gear(gear.getGearCode()));
            }
            if (HomesteadHands.OFF.equals(slot)) {
                if (twoHands || gear != null && !HomesteadHands.canHoldOff(content.gear(gear.getGearCode()))) {
                    gear = null;
                }
                if (twoHands) tool = null;
            }
            var selection = new HomesteadWear();
            selection.setSlotCode(slot);
            selection.setGearId(gear == null ? null : gear.getId());
            selection.setToolCode(tool);
            selections.add(selection);
        }
        return selections;
    }

    /** 配装保存一份技能顺序和与之对齐的触发条件。 */
    private String combatSnapshot(Profile profile) {
        List<String> order = configuredSkills(profile);
        if (order.isEmpty()) return null;
        return objectMapper.writeValueAsString(Map.of("ALL", Map.of(
                "slots", order, "triggers", order.stream().map(profile.combatBook::triggerOf).toList())));
    }

    /** 旧配装的多栏按快照顺序合并；空快照不改变当前编排。 */
    private void applyCombatSnapshot(Profile profile, String raw) {
        if (raw == null || raw.isBlank()) {
            return;
        }
        Map<String, Object> data;
        try {
            data = objectMapper.readValue(raw, new TypeReference<Map<String, Object>>() {});
        } catch (RuntimeException ex) {
            log.warn("配装技能快照解析失败,跳过技能栏切换: userId={}", profile.player.getUserId(), ex);
            return;
        }
        if (data == null || data.isEmpty()) {
            return;
        }
        boolean found = false;
        List<String> codes = new ArrayList<>();
        List<HomesteadCombatBook.Trigger> triggers = new ArrayList<>();
        for (String key : HomesteadCombatBook.storedBars(data)) {
            if (!(data.get(key) instanceof Map<?, ?> saved)) continue;
            found = true;
            List<?> rawSlots = saved.get("slots") instanceof List<?> list ? list : List.of();
            List<?> rawTriggers = saved.get("triggers") instanceof List<?> list ? list : List.of();
            for (int i = 0; i < rawSlots.size() && codes.size() < HomesteadCombatBook.MAX_SLOTS; i++) {
                if (!(rawSlots.get(i) instanceof String code) || code.isBlank() || codes.contains(code)) {
                    continue;
                }
                BattleSkillDef def = content.battleSkill(code);
                if (!HomesteadCombatBook.canSlot(def)
                        || def.reqLevel() > skillGate(profile, def) || !profile.combatBook.learned(code)) {
                    continue;
                }
                HomesteadCombatBook.Trigger trigger = HomesteadCombatBook.Trigger.ALWAYS;
                if (i < rawTriggers.size() && rawTriggers.get(i) instanceof Map<?, ?> source) {
                    try {
                        HomesteadCombatBook.Trigger parsed = objectMapper.convertValue(source, HomesteadCombatBook.Trigger.class);
                        if (parsed != null && parsed.valid()
                                && (!"ON_CONTROL".equals(parsed.kind()) || "COMMON_CLEANSE".equals(code))) {
                            trigger = parsed;
                        }
                    } catch (RuntimeException ignored) {
                        // 坏掉的触发条件按「随时」处理
                    }
                }
                codes.add(code);
                triggers.add(trigger);
            }
        }
        if (found) {
            profile.combatBook.setBar(codes, triggers);
            profile.player.setCombatSkills(profile.combatBook.write(objectMapper));
        }
    }

    /**
     * 快照 token → 实例:纯数字按旧快照的实例 id 取;蓝本编码则在同蓝本里挑强化最高的一件
     * (同强化再看品质档、单体战力,最后取 id 大的),本套别的格子已经用掉的实例不再参与。
     */
    private HomesteadGear resolveInstance(Profile profile, String slot, String token, Set<Long> used) {
        if (token == null || token.isBlank()) {
            return null;
        }
        String family = familyOf(slot);
        long legacyId = -1L;
        try {
            legacyId = Long.parseLong(token);
        } catch (NumberFormatException ignored) {
            // 不是数字 = 蓝本编码,走下面的同蓝本择优
        }
        HomesteadGear best = null;
        for (HomesteadGear row : profile.gear) {
            if (row.getId() == null || used.contains(row.getId())
                    || (legacyId > 0 ? row.getId() != legacyId : !token.equals(row.getGearCode()))) {
                continue;
            }
            EquipmentDef def = content.gear(row.getGearCode());
            if (def == null || !family.equals(def.slot()) || !wearable(profile, def, row)) {
                continue;
            }
            if (legacyId > 0) {
                used.add(row.getId());
                return row;
            }
            if (best == null || wearsBetter(row, best)) {
                best = row;
            }
        }
        if (best != null) {
            used.add(best.getId());
        }
        return best;
    }

    /** 这格穿不穿得上:工艺档、在途升品、技能等级三道闸 */
    private boolean wearable(Profile profile, EquipmentDef def, HomesteadGear row) {
        return gearBand(def) <= profile.player.getGearCraftTier()
                && !gearReserved(profile, row.getId())
                && skillOf(profile, def.skill()).getLevel() >= def.requireLevel();
    }

    /** 同蓝本多件:强化高优先,其次品质档、单体战力,最后 id 大的(后拿到的那件) */
    private boolean wearsBetter(HomesteadGear row, HomesteadGear other) {
        if (nzInt(row.getEnhance()) != nzInt(other.getEnhance())) {
            return nzInt(row.getEnhance()) > nzInt(other.getEnhance());
        }
        int star = rarityIndex(content.rarities(), qualityOf(row));
        int rival = rarityIndex(content.rarities(), qualityOf(other));
        if (star != rival) {
            return star > rival;
        }
        int power = HomesteadBonus.powerOf(content, List.of(worn(row)));
        int rivalPower = HomesteadBonus.powerOf(content, List.of(worn(other)));
        if (power != rivalPower) {
            return power > rivalPower;
        }
        return nz(row.getId()) > nz(other.getId());
    }

    /** 进副本前换装:显式指定序号就换上(0/空 = 保持当前穿戴),战斗不再按技能自动匹配配装 */
    private Integer prepareLoadout(Profile profile, Long userId, Integer index) {
        if (index == null || index == 0) {
            return null;
        }
        HomesteadLoadout selected = requireLoadout(profile, index);
        applyLoadoutInternal(profile, userId, selected, true);
        return index;
    }

    private Map<String, Object> workAttributes(HomesteadBonus.Bonus bonus, ActionDef action, int shownLevel,
                                               QuestBoard.TaskBonus task) {
        int shownEfficiency = action == null ? bonus.efficiencyBp()
                : HomesteadEngine.totalEfficiencyBp(bonus.efficiencyBp(), shownLevel, action.level(),
                action.battle() != null);

        Map<String, Object> bonusView = new LinkedHashMap<>();
        bonusView.put("speedBp", bonus.speedBp());
        bonusView.put("xpBp", bonus.xpBp());
        bonusView.put("yieldBp", bonus.yieldBp());
        bonusView.put("rareBp", bonus.rareBp());
        bonusView.put("efficiencyBp", shownEfficiency);
        bonusView.put("saveBp", bonus.saveBp());
        bonusView.put("sellBonusBp", bonus.sellBonusBp());
        bonusView.put("powerBp", bonus.powerBp());
        bonusView.put("capHours", HomesteadConst.OFFLINE_CAP_HOURS + bonus.extraCapHours());
        bonusView.put("essenceBp", bonus.essenceBp());
        bonusView.put("gatherProcessBp", bonus.gatherProcessBp());
        bonusView.put("taskWorkSpeedBp", task.workSpeedBp());
        bonusView.put("taskWorkXpBp", task.workXpBp());
        bonusView.put("taskDamageBp", task.damageBp());

        return bonusView;
    }

    private HomesteadBonus.Bonus sheetBonus(Profile profile, SkillDef def, ActionDef action, long nowMs) {
        if (action == null && def != null) return serviceBonus(profile, def.code(), nowMs);
        var bonus = effectiveBonus(profile, action, nowMs);
        return def != null && !SkillDef.KIND_GATHER.equals(def.kind()) ? bonus.withoutYield() : bonus;
    }

    /** 试穿只换请求内的穿戴列表，同一个时刻比较，避免食饮跨过到期边界。 */
    @Transactional(readOnly = true)
    public Map<String, Object> previewWear(Long userId, Long gearId, String slotCode) {
        Profile profile = previewProfile(userId);
        HomesteadGear candidate = requireGear(profile, gearId);
        EquipmentDef def = requireGearDef(candidate);
        String slot = HomesteadHands.slot(slotCode);
        return previewPiece(profile, def, gearId, slot);
    }

    /** 试穿工具:和装备走同一份穿戴快照比较,只把目标格临时换成这把工具。 */
    @Transactional(readOnly = true)
    public Map<String, Object> previewWearTool(Long userId, String toolCode, String slotCode) {
        Profile profile = previewProfile(userId);
        String slot = toolSlotOf(profile, toolCode);
        String requested = slotCode == null || slotCode.isBlank() ? slot : HomesteadHands.slot(slotCode);
        if (!slot.equals(requested)) {
            throw new BizException(ResultCode.BAD_REQUEST, "这件工具装不到这个部位");
        }
        if (HomesteadHands.OFF.equals(slot) && HomesteadHands.twoHanded(heldGear(profile, HomesteadHands.MAIN))) {
            throw new BizException(ResultCode.BAD_REQUEST, "双手武器占着副手,先换下再拿工具");
        }
        var original = wearRow(profile, slot);
        var outfit = replacing(profile.wear, slot, null, toolCode);
        var result = compareOutfit(profile, outfit, System.currentTimeMillis());
        result.put("toolCode", toolCode);
        result.put("slot", slot);
        result.put("currentId", original == null ? null : original.getGearId());
        result.put("currentTool", original == null ? null : original.getToolCode());
        return result;
    }

    /** 报价试穿使用本次请求内的临时成品，不创建实例、发奖或改动真实穿戴。 */
    private void addCraftComparison(Profile profile, EquipmentDef def, HomesteadCrafting.Spec spec, Map<String, Object> quote) {
        var item = new HomesteadGear();
        item.setId(-1L);
        item.setGearCode(def.code());
        item.setQuality(HomesteadConst.QUALITY_COMMON);
        if (spec != null) item.setCraftSpec(encodeCraftSpec(spec));
        var piece = worn(item);
        quote.put("productPower", HomesteadBonus.powerOf(content, List.of(piece)));
        quote.put("productStats", HomesteadBonus.statsOfInstance(content, piece));
        var previews = new ArrayList<Map<String, Object>>();
        var saved = profile.gear;
        try {
            profile.gear = new ArrayList<>(saved);
            profile.gear.add(item);
            for (String slot : HomesteadConst.GEAR_SLOTS) {
                if (!familyOf(slot).equals(def.slot())) continue;
                if (HomesteadHands.OFF.equals(slot) && (!HomesteadHands.canHoldOff(def)
                        || HomesteadHands.twoHanded(heldGear(profile, HomesteadHands.MAIN)))) continue;
                if (HomesteadHands.MAIN.equals(slot) && HomesteadHands.twoHanded(def)
                        && heldGear(profile, HomesteadHands.OFF) != null) continue;
                var comparison = previewPiece(profile, def, item.getId(), slot);
                comparison.remove("gearId");
                previews.add(comparison);
            }
            quote.put("comparisons", previews);
        } finally {
            profile.gear = saved;
        }
    }

    private Map<String, Object> previewPiece(Profile profile, EquipmentDef def, Long gearId, String slot) {
        if (slot == null || !wearableSlot(slot) || !familyOf(slot).equals(def.slot())) {
            throw new BizException(ResultCode.BAD_REQUEST, "这件装备穿不到这个部位");
        }
        if (HomesteadHands.OFF.equals(slot) && (!HomesteadHands.canHoldOff(def)
                || HomesteadHands.twoHanded(heldGear(profile, HomesteadHands.MAIN)))) {
            throw new BizException(ResultCode.BAD_REQUEST, "双手武器需要占用两只手");
        }
        boolean twoHands = HomesteadHands.MAIN.equals(slot) && HomesteadHands.twoHanded(def);
        if (twoHands && heldGear(profile, HomesteadHands.OFF) != null) {
            throw new BizException(ResultCode.BAD_REQUEST, "先卸下副手再装备双手武器");
        }
        var original = wearRow(profile, slot);
        var outfit = replacing(profile.wear, slot, gearId, null);
        if (twoHands) outfit.removeIf(wear -> HomesteadHands.OFF.equals(wear.getSlotCode()));
        var result = compareOutfit(profile, outfit, System.currentTimeMillis());
        result.put("gearId", gearId);
        result.put("slot", slot);
        result.put("currentId", original == null ? null : original.getGearId());
        result.put("currentTool", original == null ? null : original.getToolCode());
        return result;
    }

    private Map<String, Object> compareOutfit(Profile profile, List<HomesteadWear> outfit, long now) {
        var original = profile.wear;
        var professions = profile.professions == null ? readProfessions(profile) : profile.professions;
        var crowns = crownedSets(profile);
        var before = previewCombat(wornList(profile), crowns, professions);
        var oldWork = previewWorkAttributes(profile, now);
        Map<String, Object> after;
        Map<String, Map<String, Object>> newWork;
        try {
            profile.wear = outfit;
            after = previewCombat(wornList(profile), crowns, professions);
            newWork = previewWorkAttributes(profile, now);
        } finally {
            profile.wear = original;
        }
        List<Map<String, Object>> changes = new ArrayList<>();
        oldWork.forEach((skill, values) -> values.forEach((key, prior) -> {
            var next = newWork.get(skill).get(key);
            if (!java.util.Objects.equals(prior, next)) {
                changes.add(Map.of("skill", skill, "key", key, "before", prior, "after", next));
            }
        }));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("work", changes);
        result.put("before", before);
        result.put("after", after);
        return result;
    }

    private Map<String, Object> previewCombat(List<HomesteadBonus.WornGear> worn, Set<String> crowns,
                                               HomesteadProfessions professions) {
        // 气血、内力展示角色上限，不能把卸下装备后少掉的加成误作角色只剩 0 点。
        var gear = new HomesteadDuel.Loadout(null, HomesteadBonus.combatStats(content, worn, crowns), professions);
        return Map.of("stats", HomesteadBonus.statsOf(content, worn, crowns),
                "maxHp", HomesteadDuel.maxHp(gear), "maxMp", HomesteadDuel.playerMpMax(gear),
                "power", HomesteadBonus.powerOf(content, worn, crowns), "sets", HomesteadBonus.setCounts(content, worn));
    }

    private Map<String, Map<String, Object>> previewWorkAttributes(Profile profile, long now) {
        Map<String, Map<String, Object>> out = new LinkedHashMap<>();
        QuestBoard.TaskBonus task = QuestBoard.taskBonus(content, taskGearList(profile));
        for (SkillDef skill : content.skills()) {
            var action = sheetAction(profile, skill);
            int level = skillOf(profile, skill.code()).getLevel();
            out.put(skill.code(), workAttributes(sheetBonus(profile, skill, action, now), action, level, task));
        }
        return out;
    }

    /** 效率取决于动作等级。优先展示正在做的工法，空闲时注明参照的工作。 */
    private ActionDef sheetAction(Profile profile, SkillDef skill) {
        if (skill == null) return null;
        ActionDef running = content.action(profile.player.getActionCode());
        if (running != null && skill.code().equals(running.skill())) return running;
        var actions = content.actionsOf(skill.code());
        return actions.isEmpty() ? null : actions.getFirst();
    }

    /**
     * 全部属性(只读):装备/词条/套装/工具/副手/料理饮品/行囊/加冕/场地全部折进一组数字。
     * skill 留空只折全局加成(卖价、离线上限等)。
     */
    @Transactional
    public Map<String, Object> statSheet(Long userId, Long familyId, String skill) {
        Profile profile = load(userId, familyId);
        long nowMs = Instant.now().toEpochMilli();
        SkillDef def = skill == null || skill.isBlank() ? null : content.skill(skill.trim());
        ActionDef action = sheetAction(profile, def);
        HomesteadBonus.Bonus bonus = sheetBonus(profile, def, action, nowMs);
        HomesteadDuel.Loadout loadout = combatLoadout(profile);
        HomesteadDuel.CombatStats stats = loadout.stats();
        Map<String, Object> combat = new LinkedHashMap<>();
        var derived = HomesteadDuel.derived(loadout, bonus.powerBp());
        combat.put("maxHp", derived.maxHp());
        combat.put("mpMax", derived.maxMp());
        combat.put("damage", derived.damage());
        combat.put("speedBp", stats.speedBp());
        combat.put("critBp", derived.critBp());
        combat.put("critDmgBp", stats.critDamageBp());
        combat.put("hitBonusBp", stats.hitBonusBp());
        combat.put("evadeBp", stats.evadeBp());
        combat.put("physicalResistBp", stats.physicalResistBp());
        combat.put("magicResistBp", stats.magicResistBp());
        combat.put("skillDmgBp", stats.skillDamageBp());
        combat.put("singleDmgBp", stats.value(CombatStat.SINGLE_DMG));
        combat.put("areaDmgBp", stats.value(CombatStat.AREA_DMG));
        combat.put("buffDurationBp", stats.value(CombatStat.BUFF_DURATION));
        combat.put("bossDmgBp", stats.bossDamageBp());
        combat.put("castSpeedBp", stats.castSpeedBp());
        combat.put("cooldownBp", stats.cooldownBp());
        combat.put("mpCostBp", stats.mpCostBp());
        combat.put("healBonusBp", stats.healBonusBp());
        combat.put("hpRegen", stats.hpRegen());
        combat.put("mpRegen", stats.mpRegen());
        combat.put("interval", loadout.weapon() == null ? 12 : loadout.weapon().interval);

        int shownLevel = def == null ? profile.skills.stream().mapToInt(row -> nzInt(row.getLevel())).max().orElse(1)
                : skillOf(profile, def.code()).getLevel();
        var bonusView = workAttributes(bonus, action, shownLevel, QuestBoard.taskBonus(content, taskGearList(profile)));

        HomesteadWorkHand hand = def == null ? null : HomesteadWorkHand.forSkill(def);
        Map<String, Object> offhand = null;
        if (hand != null) {
            boolean offOn = !offHandOccupied(profile)
                    && hand.name().equals(wornToolCode(profile, HomesteadHands.OFF));
            int rank = offOn ? workRank(profile, hand) : 0;
            offhand = new LinkedHashMap<>();
            offhand.put("code", hand.name());
            offhand.put("rank", rank);
            offhand.put("bonusBp", rank * hand.perRankBp);
        }
        boolean crownTool = false;
        if (action != null) {
            ToolDef toolDef = content.toolForAction(action);
            HomesteadTool toolRow = mainToolWorn(profile, toolDef) ? toolRow(profile, toolDef.code()) : null;
            crownTool = toolRow != null && nzInt(toolRow.getCrowned()) > 0;
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("skill", def == null ? "" : def.code());
        out.put("level", shownLevel);
        if (action != null) {
            out.put("reference", Map.of("name", action.name(), "nameEn", action.nameEn(), "level", action.level(),
                    "active", action.code().equals(profile.player.getActionCode())));
        }
        var equipped = wornList(profile);
        var crowns = crownedSets(profile);
        out.put("stats", HomesteadBonus.statsOf(content, equipped, crowns));
        out.put("power", HomesteadBonus.powerOf(content, equipped, crowns));
        out.put("combat", combat);
        out.put("bonus", bonusView);
        var sources = action == null ? passiveBonusSources(profile, def, nowMs)
                : actionBonusSources(profile, action, shownLevel, nowMs);
        out.put("sources", namedBonusSources(profile, action, def, sources, def != null && SkillDef.KIND_GATHER.equals(def.kind())));
        out.put("crownedSets", new ArrayList<>(crownedSets(profile)));
        out.put("offhand", offhand);
        out.put("crownTool", crownTool);
        return out;
    }

    /**
     * 派遣探险:与挂机并行,但每天限 {@value HomesteadConst#EXPEDITION_PER_DAY} 趟、同时只允许一趟在途;
     * 前置条件 = 技能等级 + 战力下限 + 铜板费用 + 供给品,出发即扣费扣料,到点由 advance() 惰性结算。
     */
    @Transactional
    public Map<String, Object> startExpedition(Long userId, Long familyId, String regionCode, String opId) {
        return startExpedition(userId, familyId, regionCode, null, opId);
    }

    @Transactional
    public Map<String, Object> startExpedition(Long userId, Long familyId, String regionCode, String fieldItem, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        launchExpedition(profile, userId, regionCode, null, fieldItem, opId);
        return snapshot(profile, settle);
    }

    private void launchExpedition(Profile profile, Long userId, String regionCode, HomesteadStarRoutes.Route route,
                                  String fieldItem, String opId) {
        ExpeditionDef.Region region = content.region(regionCode);
        if (region == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "没有这个探险区域");
        }
        LocalDate today = LocalDate.now(ZONE);
        int used = expeditionUsed(profile.player, today);
        if (used >= HomesteadConst.EXPEDITION_PER_DAY) {
            throw new BizException(ResultCode.BAD_REQUEST, "今天的探险次数用完了");
        }
        if (activeTrip(profile) != null) {
            throw new BizException(ResultCode.BAD_REQUEST, "已经有一趟在路上了,等它回来");
        }
        requireSkillLevel(profile, region.skill(), region.requireLevel(), "去" + region.name());
        int power = HomesteadBonus.powerOf(content, wornList(profile), crownedSets(profile));
        if (power < region.powerFloor()) {
            throw new BizException(ResultCode.BAD_REQUEST,
                    "战力不够,至少 " + region.powerFloor() + "(现在 " + power + ")");
        }
        var supply = content.production().fieldSupply(fieldItem);
        var materials = new ArrayList<>(currentIngredients(profile, expeditionSupplies(region, route)));
        if (fieldItem != null && !fieldItem.isBlank()) {
            if (supply == null || region.events().stream().noneMatch(event -> event.kind().equals(supply.eventKind()))) {
                throw new BizException(ResultCode.BAD_REQUEST, "这件物品无法作为该区域的行囊补给");
            }
            materials.add(ActionDef.ItemAmount.of(supply.item(), 1L));
        }
        Map<String, Long> need = checkCost(profile, region.feeCoins(), materials);
        if (allowOp(userId, opId)) {
            applyItems(profile, Map.of(), need);
            profile.player.setCoins(clampCoins(nz(profile.player.getCoins()) - region.feeCoins()));
            profile.player.setExpeditionDate(today);
            profile.player.setExpeditionUsed(used + 1);
            long startedMs = Instant.now().toEpochMilli();
            HomesteadExpedition trip = new HomesteadExpedition();
            trip.setUserId(userId);
            trip.setRegionCode(region.code());
            if (route != null) trip.setStarRoute(route.code());
            trip.setStatus(HomesteadConst.TRIP_ACTIVE);
            trip.setStartedAt(fromMillis(startedMs));
            trip.setEndsAt(fromMillis(startedMs + region.minutes() * 60_000L));
            trip.setReport(objectMapper.writeValueAsString(new ExpeditionDeparture(expeditionLevels(profile), wornList(profile), supply)));
            expeditionMapper.insert(trip);
            profile.trips.add(0, trip);
            playerMapper.updateProgress(profile.player);
        }
    }

    private static List<ActionDef.ItemAmount> expeditionSupplies(ExpeditionDef.Region region, HomesteadStarRoutes.Route route) {
        if (route == null) return region.supplies();
        var supplies = new ArrayList<>(region.supplies());
        supplies.add(ActionDef.ItemAmount.of(route.mapItem(), 1L));
        if (route.supplyItem() != null) supplies.add(ActionDef.ItemAmount.of(route.supplyItem(), route.supplyQty()));
        return supplies;
    }

    private Map<String, Object> starRouteStatus(Profile profile, HomesteadStarRoutes.Route route, int starLevel, int power) {
        var region = content.region(route.region());
        Map<String, Long> needed = new LinkedHashMap<>();
        if (region != null) {
            currentIngredients(profile, expeditionSupplies(region, route)).forEach(row -> needed.merge(row.item(), row.qty(), Long::sum));
        }
        Map<String, Long> stock = new LinkedHashMap<>();
        needed.keySet().forEach(code -> stock.put(code, itemQty(profile, code)));
        boolean canEnter = region != null && skillOf(profile, region.skill()).getLevel() >= region.requireLevel()
                && power >= region.powerFloor();
        boolean canAfford = region != null && nz(profile.player.getCoins()) >= region.feeCoins()
                && needed.entrySet().stream().allMatch(row -> stock.get(row.getKey()) >= row.getValue());
        return Map.of("code", route.code(), "unlocked", starLevel >= route.level(),
                "records", itemQty(profile, route.sky().recordItem()), "maps", itemQty(profile, route.mapItem()),
                "needed", needed,
                "stock", stock, "canEnter", canEnter, "canAfford", canAfford);
    }

    /** 先消耗旧档已有原料，缺少的份数按工料谱替换；报价与扣料共用同一清单。 */
    private List<ActionDef.ItemAmount> currentIngredients(Profile profile, List<ActionDef.ItemAmount> original) {
        return currentIngredients(qtyMap(profile.items), original, 1);
    }

    private List<ActionDef.ItemAmount> currentIngredients(Map<String, Long> inventory, List<ActionDef.ItemAmount> original, int units) {
        Map<String, Long> amounts = content.crafting().ingredientCosts(inventory, original, units);
        return amounts.entrySet().stream().map(e -> ActionDef.ItemAmount.of(e.getKey(), e.getValue())).toList();
    }

    /**
     * 积分兑换:宝箱按「材料掷点 + 装备掷点」开箱(装备从掉落专属蓝本里抽,品质有下限),
     * 直接换物品比开箱贵;每次兑换把 shop_seq 推一格,保证同样的点数不会连开同一个结果。
     * 可一次换多份:点数不够整单 400,不静默夹取。
     */
    @Transactional
    public Map<String, Object> exchange(Long userId, Long familyId, String shopCode, int qty, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        ExpeditionDef.Shop shop = content.shop(shopCode);
        if (shop == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "没有这个兑换项");
        }
        if (qty <= 0 || qty > MAX_EXCHANGE_QTY) {
            throw new BizException(ResultCode.BAD_REQUEST, "一次最多兑换 " + MAX_EXCHANGE_QTY + " 次");
        }
        long points = nz(profile.player.getExplorePoints());
        long total = shop.points() * qty;
        if (points < total) {
            long max = shop.points() <= 0 ? qty : points / shop.points();
            throw new BizException(ResultCode.BAD_REQUEST, "探险券不够,最多可换 " + max + " 次");
        }
        long seqBase = nz(profile.player.getShopSeq());
        if (allowOp(userId, opId)) {
            Map<String, Long> items = new LinkedHashMap<>();
            List<HomesteadLoot.Instance> drops = new ArrayList<>();
            for (int i = 0; i < qty; i++) {
                openShop(profile, shop, seqBase + i, items, drops);
            }
            profile.player.setExplorePoints(Math.max(0L,
                    Math.min(MAX_EXPLORE_POINTS, points - total)));
            profile.player.setShopSeq(seqBase + qty);
            applyItems(profile, items, Map.of());
            List<String> patterns = new ArrayList<>();
            for (HomesteadLoot.Instance inst : drops) {
                patterns.addAll(unlockRewardBlueprint(profile, inst.code(), "CHEST"));
            }
            playerMapper.updateProgress(profile.player);
            profile.lastExchange = Map.of("shop", shop.code(), "qty", qty, "items", items, "gear", List.of(),
                    "blueprints", patterns);
        }
        return snapshot(profile, settle);
    }

    /**
     * 大集买入:每天按日期确定性轮换货单(基础道具、装备、稀有物品),
     * 不占额度、不落库货单;装备实例按「玩家 + 日期 + 货品」确定性掷词缀。
     */
    @Transactional
    public Map<String, Object> buyBazaar(Long userId, Long familyId, String offerCode, int qty, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        LocalDate today = LocalDate.now(ZONE);
        HomesteadBazaar.Offer offer = HomesteadBazaar.find(today, content, offerCode);
        if (offer == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "这个集市今天不开集,或者已经换货了,请刷新后再看");
        }
        if (qty <= 0 || qty > offer.maxQty()) {
            throw new BizException(ResultCode.BAD_REQUEST, "这种货一次最多买 " + offer.maxQty() + " 件");
        }
        long total;
        try {
            total = Math.multiplyExact(offer.price(), (long) qty);
        } catch (ArithmeticException e) {
            throw new BizException(ResultCode.BAD_REQUEST, "数量太多了");
        }
        long coins = nz(profile.player.getCoins());
        if (coins < total) {
            throw new BizException(ResultCode.BAD_REQUEST, "铜板不够");
        }
        if (allowOp(userId, opId)) {
            if (HomesteadBazaar.KIND_GEAR.equals(offer.kind())) {
                for (int i = 0; i < qty; i++) {
                    HomesteadLoot.Instance inst = HomesteadBazaar.gearDrop(content, offer, userId, today);
                    if (inst != null) {
                        insertGear(profile, userId, inst);
                    }
                }
            } else {
                applyItems(profile, Map.of(offer.itemCode(), (long) qty), Map.of());
            }
            profile.player.setCoins(clampCoins(coins - total));
            playerMapper.updateProgress(profile.player);
        }
        return snapshot(profile, settle);
    }

    /** 造 / 升场地:0→10 级,效果按级线性叠加,工坊 Lv5 解锁该技能的门槛 70 动作 */
    @Transactional
    public Map<String, Object> upgradeBuilding(Long userId, Long familyId, String buildingCode, Integer expectedLevel, boolean useFind, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        BuildingDef def = content.building(buildingCode);
        if (def == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "没有这栋场地");
        }
        HomesteadBuilding row = buildingRow(profile, buildingCode);
        int level = row.getLevel();
        if (nz(row.getFinishAt()) > 0 || (expectedLevel != null && expectedLevel != level)) return snapshot(profile, settle);
        BuildingDef.BuildingStep step = def.nextStep(level);
        if (step == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "这栋场地已经升到顶了");
        }
        if (allowOp(userId, opId)) {
            payWorkshop(profile, step.coins(), step.materials(), useFind, HomesteadServiceFind.TRADE, Math.min(9, level + 1));
            BuildingDef.Schedule schedule = content.constructionSchedule(level);
            long started = toMillis(profile.player.getLastSettleAt());
            row.setConstructionAt(schedule.constructionAt(started));
            row.setFinishAt(schedule.finishAt(started));
            row.setWorkers(0);
            buildingMapper.updateById(row);
            playerMapper.updateProgress(profile.player);
        }
        return snapshot(profile, settle);
    }

    /**
     * 雇佣工人缩短当前在场地的施工窗口。每次消耗铜板与指定食物，按剩余施工时长缩短截止时刻；
     * 因只改竣工时刻不动开工时刻，筹建阶段长度保持不变。
     */
    @Transactional
    public Map<String, Object> hireWorker(Long userId, Long familyId, String buildingCode, Integer expectedLevel,
                                          String foodItem, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        BuildingDef def = content.building(buildingCode);
        if (def == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "没有这栋场地");
        }
        HomesteadBuilding row = buildingRow(profile, buildingCode);
        if (row == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "没有这栋场地");
        }
        if ((expectedLevel != null && expectedLevel != nzInt(row.getLevel())) || nz(row.getFinishAt()) <= 0) {
            return snapshot(profile, settle);
        }
        if (allowOp(userId, opId)) {
            BuildingDef.BuildingStep step = def.nextStep(nzInt(row.getLevel()));
            if (step == null) {
                throw new BizException(ResultCode.BAD_REQUEST, "这栋场地已经升到顶了");
            }
            ConstructionAccelerationDef acc = content.constructionAcceleration();
            int workers = nzInt(row.getWorkers());
            if (workers >= acc.maxWorkers()) {
                throw new BizException(ResultCode.BAD_REQUEST, "这处工地已经雇满工人");
            }
            long nowMs = Instant.now().toEpochMilli();
            long saved = workerSavedMs(row, acc, nowMs);
            if (saved <= 0) {
                throw new BizException(ResultCode.BAD_REQUEST, "当前没有可缩短的施工时间");
            }
            ItemDef food = content.item(foodItem);
            if (food == null || !ItemDef.CAT_FOOD.equals(food.category())) {
                throw new BizException(ResultCode.BAD_REQUEST, "雇佣工人需要食物");
            }
            long foodValue = content.constructionItemValueMs(food.code());
            if (foodValue <= 0) {
                throw new BizException(ResultCode.BAD_REQUEST, "这种食物无法折算施工时间");
            }
            long foodQty = ceilDiv(saved, foodValue);
            long coins = workerCoinsFor(saved);
            if (nz(profile.player.getCoins()) < coins) {
                throw new BizException(ResultCode.BAD_REQUEST, "铜板不够");
            }
            if (itemQty(profile, food.code()) < foodQty) {
                throw new BizException(ResultCode.BAD_REQUEST, "食物不够");
            }
            long constructionAt = nz(row.getConstructionAt());
            long finishAt = nz(row.getFinishAt());
            long newFinish = Math.max(constructionAt + 1L, finishAt - saved);
            applyItems(profile, Map.of(), Map.of(food.code(), foodQty));
            profile.player.setCoins(clampCoins(nz(profile.player.getCoins()) - coins));
            row.setWorkers(workers + 1);
            row.setFinishAt(newFinish);
            buildingMapper.updateById(row);
            if (newFinish <= nowMs) {
                var completed = advance(profile, familyId);
                if (completed != null) settle = settle == null ? completed : settle.after(completed);
            } else {
                playerMapper.updateProgress(profile.player);
            }
        }
        return snapshot(profile, settle);
    }

    /**
     * 投入技能对应的素材缩短当前施工窗口。每件按原始采集/制作工时折算可缩短的施工时长，
     * 投入后立即满足完工条件时当次请求结算。
     */
    @Transactional
    public Map<String, Object> investBuilding(Long userId, Long familyId, String buildingCode, Integer expectedLevel,
                                              Map<String, Long> investments, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        BuildingDef def = content.building(buildingCode);
        if (def == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "没有这栋场地");
        }
        HomesteadBuilding row = buildingRow(profile, buildingCode);
        if (row == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "没有这栋场地");
        }
        if ((expectedLevel != null && expectedLevel != nzInt(row.getLevel())) || nz(row.getFinishAt()) <= 0) {
            return snapshot(profile, settle);
        }
        if (allowOp(userId, opId)) {
            BuildingDef.BuildingStep step = def.nextStep(nzInt(row.getLevel()));
            if (step == null) {
                throw new BizException(ResultCode.BAD_REQUEST, "这栋场地已经升到顶了");
            }
            if (investments == null || investments.isEmpty()) {
                throw new BizException(ResultCode.BAD_REQUEST, "请选择要投入的素材");
            }
            Map<String, Long> stock = qtyMap(profile.items);
            Map<String, Long> consumed = new LinkedHashMap<>();
            long investValue = 0L;
            for (Map.Entry<String, Long> entry : investments.entrySet()) {
                String code = entry.getKey();
                long qty = entry.getValue() == null ? 0L : entry.getValue();
                if (code == null || code.isBlank() || qty <= 0) {
                    throw new BizException(ResultCode.BAD_REQUEST, "投入数量必须大于 0");
                }
                ItemDef item = content.item(code);
                if (item == null) {
                    throw new BizException(ResultCode.BAD_REQUEST, "没有这个物品");
                }
                if (!accelerationAllowed(def, item)) {
                    throw new BizException(ResultCode.BAD_REQUEST, "这种素材不能用于加速这处场地");
                }
                long valueMs = content.constructionItemValueMs(item.code());
                if (valueMs <= 0) {
                    throw new BizException(ResultCode.BAD_REQUEST, "这种素材无法折算施工时间");
                }
                long have = stock.getOrDefault(code, 0L);
                if (have < qty) {
                    throw new BizException(ResultCode.BAD_REQUEST, "素材不够");
                }
                consumed.put(code, qty);
                investValue = saturatedAdd(investValue, saturatedMultiply(qty, valueMs));
            }
            long nowMs = Instant.now().toEpochMilli();
            long constructionAt = nz(row.getConstructionAt());
            long finishAt = nz(row.getFinishAt());
            long anchor = Math.max(nowMs, constructionAt);
            long remaining = Math.max(0L, finishAt - anchor);
            long saved = Math.min(remaining, investValue);
            long newFinish = Math.max(constructionAt + 1L, finishAt - saved);
            applyItems(profile, Map.of(), consumed);
            row.setFinishAt(newFinish);
            buildingMapper.updateById(row);
            if (newFinish <= nowMs) {
                var completed = advance(profile, familyId);
                if (completed != null) settle = settle == null ? completed : settle.after(completed);
            } else {
                playerMapper.updateProgress(profile.player);
            }
        }
        return snapshot(profile, settle);
    }

    private long buildingDurationMs(HomesteadBuilding row) {
        BuildingDef.Schedule schedule = content.constructionSchedule(nzInt(row.getLevel()));
        return schedule == null ? 0L : schedule.buildingDays() * 86_400_000L;
    }

    private long workerTotalMs(HomesteadBuilding row, ConstructionAccelerationDef acc) {
        long duration = buildingDurationMs(row);
        return duration <= 0 ? 0L : Math.max(1L, duration / acc.workerTotalDivisor());
    }

    private long workerNextShareMs(HomesteadBuilding row, ConstructionAccelerationDef acc) {
        int workers = nzInt(row.getWorkers());
        int max = acc.maxWorkers();
        if (workers >= max) {
            return 0L;
        }
        long total = workerTotalMs(row, acc);
        if (total <= 0) {
            return 0L;
        }
        long base = Math.max(1L, total / max);
        if (workers == max - 1) {
            return Math.max(0L, total - base * workers);
        }
        return base;
    }

    private long workerSavedMs(HomesteadBuilding row, ConstructionAccelerationDef acc, long nowMs) {
        long share = workerNextShareMs(row, acc);
        if (share <= 0) {
            return 0L;
        }
        long constructionAt = nz(row.getConstructionAt());
        long finishAt = nz(row.getFinishAt());
        long anchor = Math.max(nowMs, constructionAt);
        long remaining = Math.max(0L, finishAt - anchor);
        if (remaining <= 0) {
            return 0L;
        }
        return Math.min(share, remaining);
    }

    private long workerCoinsFor(long savedMs) {
        if (savedMs <= 0) {
            return 0L;
        }
        return Math.max(1L, ceilDiv(savedMs, content.constructionCoinValueMs()));
    }

    private static long ceilDiv(long value, long divisor) {
        return value / divisor + (value % divisor == 0 ? 0L : 1L);
    }

    private static long saturatedMultiply(long a, long b) {
        if (a <= 0 || b <= 0) {
            return 0L;
        }
        if (a > Long.MAX_VALUE / b) {
            return Long.MAX_VALUE;
        }
        return a * b;
    }

    private static long saturatedAdd(long a, long b) {
        if (a > Long.MAX_VALUE - b) {
            return Long.MAX_VALUE;
        }
        return a + b;
    }

    private boolean accelerationAllowed(BuildingDef def, ItemDef item) {
        if (!ACCELERATION_CATEGORIES.contains(item.category())) {
            return false;
        }
        String skill = def.skill();
        if (skill == null || skill.isBlank()) {
            return true;
        }
        Set<String> mapped = accelerationSkillItems(skill);
        return mapped.isEmpty() || mapped.contains(item.code());
    }

    private Set<String> accelerationSkillItems(String skill) {
        return accelerationSkillItems.computeIfAbsent(skill, key -> {
            Set<String> codes = new HashSet<>();
            for (ActionDef action : content.actions()) {
                if (!key.equals(action.skill())) {
                    continue;
                }
                action.yields().forEach(row -> codes.add(row.item()));
                action.rares().forEach(row -> codes.add(row.item()));
            }
            for (var material : content.production().materials()) {
                if (!key.equals(material.skill())) {
                    continue;
                }
                if (material.item() != null) {
                    codes.add(material.item());
                }
                if (material.legacyItem() != null) {
                    codes.add(material.legacyItem());
                }
            }
            for (ItemDef item : content.items()) {
                if (key.equals(item.serviceSkill())) {
                    codes.add(item.code());
                }
            }
            return Set.copyOf(codes);
        });
    }

    private Map<String, Object> accelerationView(Profile profile, BuildingDef def, HomesteadBuilding row, long nowMs) {
        ConstructionAccelerationDef acc = content.constructionAcceleration();
        Map<String, Object> view = new LinkedHashMap<>();
        long constructionAt = nz(row.getConstructionAt());
        long finishAt = nz(row.getFinishAt());
        long anchor = Math.max(nowMs, constructionAt);
        long remaining = Math.max(0L, finishAt - anchor);
        long workerSaved = workerSavedMs(row, acc, nowMs);
        view.put("remainingMs", remaining);
        view.put("workerSavedMs", workerSaved);
        view.put("workerCoins", workerCoinsFor(workerSaved));
        List<Map<String, Object>> foods = new ArrayList<>();
        List<Map<String, Object>> items = new ArrayList<>();
        Map<String, Long> ownedQty = new HashMap<>();
        for (HomesteadItem owned : profile.items) {
            long qty = nz(owned.getQty());
            if (qty > 0 && owned.getItemCode() != null) {
                ownedQty.put(owned.getItemCode(), qty);
            }
        }
        for (ItemDef item : content.items()) {
            long valueMs = content.constructionItemValueMs(item.code());
            if (valueMs <= 0) {
                continue;
            }
            long qty = ownedQty.getOrDefault(item.code(), 0L);
            if (ItemDef.CAT_FOOD.equals(item.category())) {
                // 食物候选列全量(含未持有),让玩家先看清可用的料理和所需份数再制作。
                Map<String, Object> one = new LinkedHashMap<>();
                one.put("item", item.code());
                one.put("qty", qty);
                one.put("valueMs", valueMs);
                one.put("needQty", workerSaved <= 0 ? 0L : ceilDiv(workerSaved, valueMs));
                foods.add(one);
            } else if (qty > 0 && accelerationAllowed(def, item)) {
                Map<String, Object> one = new LinkedHashMap<>();
                one.put("item", item.code());
                one.put("qty", qty);
                one.put("valueMs", valueMs);
                items.add(one);
            }
        }
        foods.sort((a, b) -> {
            int byNeed = Long.compare(((Number) a.get("needQty")).longValue(), ((Number) b.get("needQty")).longValue());
            return byNeed != 0 ? byNeed : ((String) a.get("item")).compareTo((String) b.get("item"));
        });
        items.sort((a, b) -> {
            int byValue = Long.compare(((Number) b.get("valueMs")).longValue(), ((Number) a.get("valueMs")).longValue());
            return byValue != 0 ? byValue : ((String) a.get("item")).compareTo((String) b.get("item"));
        });
        view.put("foods", foods);
        view.put("items", items);
        return view;
    }

    /**
     * 使用物品获得限时加成，重复使用延长到期时间。
     * 同时最多 {@value HomesteadConst#MAX_ACTIVE_BUFFS} 种(第四种要等最早那份到期或手动等它过)。
     * 多份合成一条,单条封顶 24 小时:塞不下的份数不消耗,按能塞进的份数夹取并回执。
     */
    @Transactional
    public Map<String, Object> consume(Long userId, Long familyId, String itemCode, int qty,
                                       boolean fromCarry, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        ItemDef item = content.item(itemCode);
        if (item == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "没有这个物品");
        }
        ItemDef.BuffDef buff = item.buff();
        if (buff == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "此物品无法直接使用");
        }
        if (ItemDef.CAT_REPAIR.equals(item.category())) {
            throw new BizException(ResultCode.BAD_REQUEST, "保养件要在修复工具时用");
        }
        if (qty <= 0 || qty > MAX_CONSUME_QTY) {
            throw new BizException(ResultCode.BAD_REQUEST, "一次最多使用 " + MAX_CONSUME_QTY + " 件");
        }
        if (EffectKind.RESTORE_MP.equals(buff.kind())) {
            throw new BizException(ResultCode.BAD_REQUEST, "放入水囊，战斗中缺气时自动使用");
        }
        boolean immediate = EffectKind.HEAL.equals(buff.kind());
        int requested = immediate ? 1 : qty;
        int bp = buff.bp();
        if (fromCarry) {
            HomesteadCarry carried = carryRowOf(profile, itemCode);
            if (carried == null || nz(carried.getQty()) < requested) {
                throw new BizException(ResultCode.BAD_REQUEST, "随身数量不足");
            }
            bp = HomesteadCarryRules.scaleBp(bp, carryBonusBp(profile, carried.getBag()));
        } else {
            HomesteadItem row = itemRow(profile, itemCode);
            if (row == null || nz(row.getQty()) < requested) {
                throw new BizException(ResultCode.BAD_REQUEST, "背包里没有这么多");
            }
        }
        long nowMs = Instant.now().toEpochMilli();
        if (immediate) {
            return firstAid(profile, settle, itemCode, qty, bp, fromCarry, nowMs, opId);
        }
        long unitMs = buff.minutes() * 60_000L;
        HomesteadBuff existing = activeBuffOf(profile, itemCode, nowMs);
        if (existing == null) {
            // 保养件的磨损守卫不占普通物品的 3 条上限
            long activeKinds = profile.buffs.stream()
                    .filter(b -> b.getExpireAt() != null && toMillis(b.getExpireAt()) > nowMs)
                    .filter(b -> !ItemDef.BuffDef.KIND_WEAR_GUARD.equals(b.getKind()))
                    .count();
            if (activeKinds >= HomesteadConst.MAX_ACTIVE_BUFFS) {
                throw new BizException(ResultCode.BAD_REQUEST,
                        "同时最多 " + HomesteadConst.MAX_ACTIVE_BUFFS + " 种物品加成，请等一项到期");
            }
        }
        // 能接上多少份:从现有到期时刻往后算,整条 buff 不超过 24 小时
        long base = existing == null ? nowMs : Math.max(nowMs, toMillis(existing.getExpireAt()));
        long room = BUFF_CAP_MS - (base - nowMs);
        int fit = (int) Math.min(qty, Math.max(0L, room / unitMs));
        if (fit <= 0) {
            throw new BizException(ResultCode.BAD_REQUEST, "这条加成已经到 24 小时上限了");
        }
        String from = fromCarry ? "CARRY" : "BAG";
        if (allowOp(userId, opId)) {
            if (fromCarry) {
                takeCarry(profile, itemCode, fit);
            } else {
                applyItems(profile, Map.of(), Map.of(itemCode, (long) fit));
            }
            if (existing == null) {
                HomesteadBuff fresh = new HomesteadBuff();
                fresh.setUserId(userId);
                fresh.setItemCode(itemCode);
                fresh.setKind(buff.kind());
                fresh.setTarget(buff.target());
                fresh.setBp(bp);
                fresh.setExpireAt(fromMillis(base + unitMs * fit));
                buffMapper.insert(fresh);
                profile.buffs.add(fresh);
            } else {
                existing.setBp(bp);
                existing.setExpireAt(fromMillis(base + unitMs * fit));
                buffMapper.updateById(existing);
            }
            playerMapper.updateProgress(profile.player);
        }
        Map<String, Object> out = new LinkedHashMap<>(snapshot(profile, settle));
        Map<String, Object> used = new LinkedHashMap<>();
        used.put("itemCode", itemCode);
        used.put("requested", qty);
        used.put("qty", fit);
        used.put("capped", fit < qty);
        used.put("from", from);
        used.put("bp", bp);
        out.put("consume", used);
        return out;
    }

    /** 即时补血一次一份，不占限时增益位，也不重置休息已积累的秒数。 */
    private Map<String, Object> firstAid(Profile profile, HomesteadEngine.SettleResult settle, String itemCode,
                                         int qty, int bp, boolean fromCarry, long now, String opId) {
        var campaign = profile.campaign;
        var vitals = campaign.vitals;
        long max = maxCombatHp(profile);
        if (vitals.reviveAt() > now) throw new BizException(ResultCode.BAD_REQUEST, "休养中，暂时无法补血");
        if (vitals.hp() >= max) throw new BizException(ResultCode.BAD_REQUEST, "生命已满");
        if (campaign.healReadyAt > now) throw new BizException(ResultCode.BAD_REQUEST, "急救冷却中");
        long restored = Math.min(max - vitals.hp(), combatPortion(max, bp));
        if (!allowOp(profile.player.getUserId(), opId)) return snapshot(profile, settle);
        if (fromCarry) takeCarry(profile, itemCode, 1);
        else applyItems(profile, Map.of(), Map.of(itemCode, 1L));
        campaign.vitals = new HomesteadVitals(vitals.hp() + restored, vitals.at(), 0L);
        campaign.healReadyAt = now + HomesteadDuel.Provisions.COOLDOWN_MS;
        saveCampaign(profile);
        playerMapper.updateProgress(profile.player);
        Map<String, Object> out = new LinkedHashMap<>(snapshot(profile, settle));
        out.put("consume", Map.of("itemCode", itemCode, "requested", qty, "qty", 1, "capped", qty > 1,
                "from", fromCarry ? "CARRY" : "BAG", "bp", bp, "healed", restored));
        return out;
    }

    /**
     * 整理随身行囊:整袋全量提交(空 = 清空),按「新格子数 − 旧格子数」的差额从背包扣 / 原数退回。
     * 一格一种(同一种合并到靠前的格),超过容量、超出持有数、食物放水囊这类一律 400,不静默夹取。
     */
    @Transactional
    public Map<String, Object> putCarry(Long userId, Long familyId, String bagCode,
                                        List<HomesteadCarryRules.Slot> slots, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        String bag = bagCode == null ? "" : bagCode.trim().toUpperCase(java.util.Locale.ROOT);
        if (!ItemDef.CAT_FOOD.equals(bag) && !ItemDef.CAT_DRINK.equals(bag)) {
            throw new BizException(ResultCode.BAD_REQUEST, "只有食盒和水囊能装随身品");
        }
        int cap = carryCap(profile, bag);
        if (cap == 0 && slots != null && !slots.isEmpty()) {
            throw new BizException(ResultCode.BAD_REQUEST,
                    ItemDef.CAT_FOOD.equals(bag) ? "先制作并装备食盒" : "先制作并装备水囊");
        }
        List<HomesteadCarryRules.Slot> input = new ArrayList<>();
        Set<Integer> usedSlots = new HashSet<>();
        for (HomesteadCarryRules.Slot slot : slots == null ? List.<HomesteadCarryRules.Slot>of() : slots) {
            if (slot == null || slot.slot() <= 0 || slot.code() == null || slot.code().isBlank()) {
                throw new BizException(ResultCode.BAD_REQUEST, "随身格填写不完整");
            }
            if (slot.slot() > cap) {
                throw new BizException(ResultCode.BAD_REQUEST, "这袋子只有 " + cap + " 格(换更好的行囊能多装)");
            }
            if (!usedSlots.add(slot.slot())) {
                throw new BizException(ResultCode.BAD_REQUEST, "同一个格位不能放两样东西");
            }
            ItemDef item = content.item(slot.code());
            if (item == null || !item.carryable()) {
                throw new BizException(ResultCode.BAD_REQUEST, "这个物品不能随身带");
            }
            if (!bag.equals(HomesteadCarryRules.bagOfCategory(item.category()))) {
                throw new BizException(ResultCode.BAD_REQUEST,
                        ItemDef.CAT_FOOD.equals(bag) ? "食盒只装吃的,喝的放水囊" : "水囊只装喝的,吃的放食盒");
            }
            if (slot.qty() <= 0) {
                throw new BizException(ResultCode.BAD_REQUEST, "每格数量至少 1 件");
            }
            input.add(slot);
        }
        Map<String, HomesteadCarryRules.Slot> merged =
                HomesteadCarryRules.mergeByCode(HomesteadCarryRules.sorted(input));
        Map<String, Long> carried = new LinkedHashMap<>();
        for (HomesteadCarry row : storedCarry(profile)) {
            if (bag.equals(row.getBag())) {
                carried.merge(row.getItemCode(), nz(row.getQty()), Long::sum);
            }
        }
        Set<String> codes = new java.util.LinkedHashSet<>(carried.keySet());
        codes.addAll(merged.keySet());
        Map<String, Long> takeFromBag = new LinkedHashMap<>();
        Map<String, Long> backToBag = new LinkedHashMap<>();
        for (String code : codes) {
            long was = carried.getOrDefault(code, 0L);
            long want = merged.containsKey(code) ? merged.get(code).qty() : 0L;
            long owned = was + itemQty(profile, code);
            if (want > owned) {
                ItemDef item = content.item(code);
                throw new BizException(ResultCode.BAD_REQUEST,
                        "背包里没有这么多「" + (item == null ? code : item.name()) + "」(最多 " + owned + " 件)");
            }
            long delta = want - was;
            if (delta > 0) {
                takeFromBag.merge(code, delta, Long::sum);
            } else if (delta < 0) {
                if (-delta > HomesteadConst.MAX_ITEM_QTY - itemQty(profile, code)) {
                    throw new BizException(ResultCode.BAD_REQUEST, "背包里的同种物品已达上限，请先腾出空间");
                }
                backToBag.merge(code, -delta, Long::sum);
            }
        }
        if (allowOp(userId, opId)) {
            if (!backToBag.isEmpty()) {
                applyItems(profile, backToBag, Map.of());
            }
            if (!takeFromBag.isEmpty()) {
                applyItems(profile, Map.of(), takeFromBag);
            }
            persistCarry(profile, userId, bag, merged);
            playerMapper.updateProgress(profile.player);
        }
        return snapshot(profile, settle);
    }

    // ------------------------------------------------------------------ 任务与支线

    /** 任务凭证余额上限(与其它计数列同口径,防溢出) */
    private static final int MAX_TASK_TOKENS = 999_999;

    /** 同一工作/讨伐分组内的推进顺序:先按生成轮次,再按行 id,最后按槽号(展示排序见 questView) */
    private static final Comparator<HomesteadQuestState> QUEST_BOARD_ORDER =
            Comparator.comparingLong((HomesteadQuestState r) -> nz(r.getSpawnEpoch()))
                    .thenComparingLong(r -> nz(r.getId()))
                    .thenComparingInt(r -> nzInt(r.getSlot()));

    /** 任务板展示的技能分组顺序:与左侧技能导航一致(采集→加工→精炼→服务),讨伐任务排在技能任务之后。 */
    private static final List<String> QUEST_SKILL_GROUPS = List.of("gather", "process", "finish", "service");

    private int questSkillOrder(String skillCode) {
        SkillDef skill = content.skill(skillCode);
        if (skill == null) {
            return Integer.MAX_VALUE;
        }
        int group = QUEST_SKILL_GROUPS.indexOf(skill.group() == null ? "" : skill.group());
        if (group < 0) {
            group = QUEST_SKILL_GROUPS.size();
        }
        return group * 1000 + skill.sort();
    }

    private static int questGroupOrder(QuestBoard.Quest quest) {
        if (quest == null) {
            return 2;
        }
        return QuestDef.TYPE_HUNT.equals(quest.type()) ? 1 : 0;
    }

    private int questSortOrder(QuestBoard.Quest quest) {
        if (quest == null) {
            return Integer.MAX_VALUE;
        }
        if (QuestDef.TYPE_HUNT.equals(quest.type())) {
            HomesteadDungeon.Region region = HomesteadDungeon.get(quest.targetCode());
            return region == null ? Integer.MAX_VALUE : region.rank() * 2 + (region.deep() ? 1 : 0);
        }
        return questSkillOrder(quest.targetCode());
    }

    /** 任务板当前轮次(默认 6 小时一轮,内容不落库、同轮重算逐字段一致) */
    private int questSpawnHours(Profile profile, QuestDef.Board board) {
        return board.spawnSteps().get(Math.clamp(profile.upgrades.getOrDefault("SPAWN", 0), 0, board.spawnSteps().size() - 1));
    }

    private int questParallel(Profile profile, QuestDef.Board board, int deskLevel) {
        return board.parallel(deskLevel);
    }

    /**
     * 任务板容量 = 基础 max_tasks(10) + 兑换所 MAX_TASKS 每级 1 格,封顶 max_tasks_max(50)。
     */
    private int questMaxTasks(Profile profile, QuestDef.Board board) {
        return board.maxTasksFor(Math.clamp(profile.upgrades.getOrDefault("MAX_TASKS", 0), 0, board.maxTasksMax() - board.maxTasks()));
    }

    /** 已解锁的屏蔽槽数:前 9 格由 BLOCK_CAP 解锁,第 10 格讨伐槽由 COMBAT_BLOCK 解锁。 */
    private int questSkillBlockSlots(Profile profile, QuestDef.Board board) {
        return Math.clamp(profile.upgrades.getOrDefault("BLOCK_CAP", 0), 0, board.blockSkillSlots());
    }

    private boolean questCombatBlockUnlocked(Profile profile) {
        return profile.upgrades.getOrDefault("COMBAT_BLOCK", 0) > 0;
    }

    private int questBlockOwned(Profile profile, QuestDef.Board board) {
        return questSkillBlockSlots(profile, board) + (questCombatBlockUnlocked(profile) ? 1 : 0);
    }

    private boolean questBlockSkillAllowed(String code) {
        SkillDef skill = code == null ? null : content.skill(code);
        return skill != null && content.activeSkill(code)
                && (SkillDef.KIND_GATHER.equals(skill.kind()) || SkillDef.KIND_PROCESS.equals(skill.kind())
                || SkillDef.KIND_REFINE.equals(skill.kind()));
    }

    private void ensureBlockSkillSize(Profile profile, QuestDef.Board board, int size) {
        if (profile.blockSkills == null) {
            profile.blockSkills = new ArrayList<>();
        }
        while (profile.blockSkills.size() < size) {
            profile.blockSkills.add("");
        }
        while (profile.blockSkills.size() > size) {
            profile.blockSkills.removeLast();
        }
    }

    private void readQuestBlocks(Profile profile, QuestDef.Board board) {
        profile.blockSkills = new ArrayList<>();
        profile.blockCombat = false;
        if (profile.questMeta != null && profile.questMeta.getBlockSlots() != null
                && !profile.questMeta.getBlockSlots().isBlank()) {
            try {
                Map<String, Object> raw = objectMapper.readValue(profile.questMeta.getBlockSlots(),
                        new TypeReference<Map<String, Object>>() {});
                Object slots = raw.get("slots");
                if (slots instanceof List<?> list) {
                    for (Object value : list) {
                        profile.blockSkills.add(value == null ? "" : String.valueOf(value));
                    }
                }
                Object combat = raw.get("combat");
                profile.blockCombat = Boolean.TRUE.equals(combat) || "true".equalsIgnoreCase(String.valueOf(combat));
            } catch (Exception ignored) {
                profile.blockSkills = new ArrayList<>();
                profile.blockCombat = false;
            }
        }
        if (board != null) {
            ensureBlockSkillSize(profile, board, board.blockSkillSlots());
        }
    }

    private void saveQuestBlocks(Profile profile) {
        if (profile.questMeta == null) {
            return;
        }
        Map<String, Object> state = new LinkedHashMap<>();
        state.put("slots", profile.blockSkills == null ? List.of() : profile.blockSkills);
        state.put("combat", profile.blockCombat);
        profile.questMeta.setBlockSlots(objectMapper.writeValueAsString(state));
        questMetaMapper.updateById(profile.questMeta);
    }

    private Set<String> questBlockedSkills(Profile profile, QuestDef.Board board) {
        Set<String> blocked = new java.util.LinkedHashSet<>();
        int owned = questSkillBlockSlots(profile, board);
        ensureBlockSkillSize(profile, board, board.blockSkillSlots());
        for (int i = 0; i < owned; i++) {
            String code = profile.blockSkills.get(i);
            if (code != null && !code.isBlank() && questBlockSkillAllowed(code)) {
                blocked.add(code);
            }
        }
        return blocked;
    }

    private boolean questBlocksCombat(Profile profile, QuestDef.Board board) {
        return questCombatBlockUnlocked(profile) && profile.blockCombat;
    }

    private int questUsedBlockCount(Profile profile, QuestDef.Board board) {
        return questBlockedSkills(profile, board).size() + (questBlocksCombat(profile, board) ? 1 : 0);
    }

    private List<Map<String, Object>> questBlockSlotViews(Profile profile, QuestDef.Board board) {
        int max = board.blockSkillSlots();
        int owned = questSkillBlockSlots(profile, board);
        ensureBlockSkillSize(profile, board, max);
        List<Map<String, Object>> slots = new ArrayList<>();
        for (int i = 0; i < max; i++) {
            String code = profile.blockSkills.get(i);
            Map<String, Object> one = new LinkedHashMap<>();
            one.put("slot", i);
            one.put("unlocked", i < owned);
            one.put("skillCode", code == null || code.isBlank() ? null : code);
            slots.add(one);
        }
        return slots;
    }

    private List<Map<String, Object>> questBlockSkillOptions() {
        List<Map<String, Object>> options = new ArrayList<>();
        for (SkillDef skill : content.skills()) {
            if (!questBlockSkillAllowed(skill.code())) {
                continue;
            }
            Map<String, Object> one = new LinkedHashMap<>();
            one.put("code", skill.code());
            one.put("kind", skill.kind());
            one.put("icon", skill.icon());
            options.add(one);
        }
        return options;
    }

    private int questUpgradePrice(Profile profile, QuestDef.QuestsFile quests, QuestDef.Exchange offer, int level) {
        QuestDef.Board board = quests.board();
        return switch (offer.code()) {
            case "MAX_TASKS" -> board.upgradePrice(board.maxTaskCosts(), level, offer.tokens());
            case "BLOCK_CAP" -> board.upgradePrice(board.blockCosts(), level, offer.tokens());
            case "COMBAT_BLOCK" -> offer.tokens();
            default -> offer.tokens() * (level + 1);
        };
    }

    private long questSpawnEpoch(Profile profile, QuestDef.Board board) {
        LocalDateTime at = LocalDateTime.now(ZONE);
        return QuestBoard.spawnEpochOf(at.toLocalDate(), at.getHour(), questSpawnHours(profile, board));
    }

    /** 下一个新增任务的时刻(界面上的「几小时后出新任务」) */
    private long questNextSpawnAt(Profile profile, QuestDef.Board board) {
        LocalDateTime at = LocalDateTime.now(ZONE);
        int hours = questSpawnHours(profile, board);
        int rounds = Math.max(1, 24 / hours);
        int part = Math.max(0, Math.min(rounds - 1, at.getHour() / hours));
        LocalDateTime end = part + 1 >= rounds
                ? at.toLocalDate().plusDays(1).atStartOfDay()
                : at.toLocalDate().atTime((part + 1) * hours, 0);
        return toMillis(end);
    }

    private QuestDef.QuestsFile requireQuestContent() {
        QuestDef.QuestsFile quests = content.questContent();
        if (quests == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "任务板还没开放");
        }
        return quests;
    }

    private QuestDef.Template questTemplate(String code) {
        QuestDef.QuestsFile quests = content.questContent();
        if (quests == null || code == null) {
            return null;
        }
        for (QuestDef.Template template : quests.templates()) {
            if (code.equals(template.code())) {
                return template;
            }
        }
        return null;
    }

    private HomesteadQuestState questRowOf(Profile profile, int slot) {
        for (HomesteadQuestState row : profile.quests) {
            if (nzInt(row.getSlot()) == slot) {
                return row;
            }
        }
        return null;
    }

    private HomesteadQuestState requireQuestRow(Profile profile, int slot) {
        HomesteadQuestState row = questRowOf(profile, slot);
        if (row == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "没有这一条任务");
        }
        return row;
    }

    private static String questState(HomesteadQuestState row) {
        return row == null || row.getState() == null ? QuestDef.STATE_IDLE : row.getState();
    }

    private int questActiveCount(Profile profile) {
        int active = 0;
        for (HomesteadQuestState row : profile.quests) {
            if (QuestDef.STATE_ACTIVE.equals(questState(row))) {
                active++;
            }
        }
        return active;
    }

    private QuestAccess questAccess(Profile profile, long at) {
        Map<String, Integer> sites = new HashMap<>();
        profile.buildings.forEach(row -> sites.put(row.getBuildingCode(), nzInt(row.getLevel())));
        Map<String, Integer> powerByAction = new HashMap<>();
        return new QuestAccess(content, levelMap(profile.skills), sites, combatLoadout(profile),
                action -> powerByAction.computeIfAbsent(action.code(), code -> effectiveBonus(profile, action, at).powerBp()));
    }

    /** 任务装备三格(独立于主线 12 格:战力/套装/磨损都不受它影响) */
    private List<HomesteadBonus.WornGear> taskGearList(Profile profile) {
        List<HomesteadBonus.WornGear> worn = new ArrayList<>();
        for (String slot : HomesteadConst.TASK_SLOTS) {
            HomesteadWear wear = wearRow(profile, slot);
            if (wear == null || wear.getGearId() == null) {
                continue;
            }
            HomesteadGear row = gearById(profile, wear.getGearId());
            if (row == null) {
                continue;
            }
            EquipmentDef def = content.gear(row.getGearCode());
            if (def == null || !HomesteadConst.SOURCE_TASK.equals(def.source())) {
                continue;
            }
            worn.add(worn(row));
        }
        return worn;
    }

    private boolean ownsTaskGear(Profile profile, String code) {
        for (HomesteadGear row : profile.gear) {
            if (code != null && code.equals(row.getGearCode())) {
                return true;
            }
        }
        return false;
    }

    private boolean hasTaskAward(Profile profile, String code) {
        return ownsTaskGear(profile, code) || ("TASK_BRACER".equals(code)
                && learnedCraftBlueprints(profile).containsKey("BP_TASK_BRACER"));
    }

    /** 按当前等级/场地/战力现算某条任务(内容只由生成轮次/行号/刷新次数决定,不随刷新时间变) */
    private QuestBoard.Quest boardQuest(Profile profile, HomesteadQuestState row, long spawnEpoch,
                                       int deskLevel, QuestAccess access) {
        QuestDef.QuestsFile quests = content.questContent();
        if (quests == null) {
            return null;
        }
        QuestDef.Board board = quests.board();
        return QuestBoard.generate(content, quests, nz(profile.player.getUserId()), spawnEpoch,
                nzInt(row.getSlot()), nzInt(row.getNonce()), access,
                questBlockedSkills(profile, board), questBlocksCombat(profile, board), deskLevel);
    }

    /** 已接的任务读快照(升级换了动作也不改已接任务的目标与奖励) */
    private QuestBoard.Quest questFromRow(HomesteadQuestState row) {
        String storedCode = row.getQuestCode();
        boolean challenge = storedCode != null && storedCode.startsWith("DUEL_");
        String code = challenge ? storedCode.substring(5) : storedCode;
        QuestDef.Template template = questTemplate(code);
        return new QuestBoard.Quest(code, row.getType(), row.getRarity(), row.getTargetCode(),
                row.getActionCode(), row.getItemCode(), nzInt(row.getTarget()), nzInt(row.getHits()),
                nzInt(row.getMinutes()), nz(row.getCoins()), nzInt(row.getTokens()),
                template == null || challenge ? List.of() : template.materials());
    }

    private List<String> questDeliveryItems(String item, String action) {
        if (item == null) return List.of();
        var catalog = content.production();
        if (catalog != null) {
            var group = catalog.deliveryGroup(item);
            if (group != null) return group.items();
            if (action != null && !action.equals(catalog.currentWork(action))) {
                ActionDef replacement = catalog.action(catalog.currentWork(action));
                if (replacement != null && !replacement.yields().isEmpty()) {
                    String alternative = replacement.yields().getFirst().item();
                    if (!item.equals(alternative)) return List.of(item, alternative);
                }
            }
        }
        return List.of(item);
    }

    /** 任务进度:交付按背包现有件数(领奖时才扣),其余看累计进度 */
    private int questProgress(Profile profile, HomesteadQuestState row) {
        int target = nzInt(row.getTarget());
        if (QuestDef.TYPE_DELIVER.equals(row.getType())) {
            return QuestBoard.deliverySpend(questDeliveryItems(row.getItemCode(), row.getActionCode()),
                    target, item -> itemQty(profile, item)).values().stream().mapToInt(Long::intValue).sum();
        }
        return Math.min(Math.max(0, target), nzInt(row.getProgress()));
    }

    /**
     * 这条任务还能执行几次(界面上的「还能执行 N 次」,也是「前往」预填的次数):
     * 采集/历练 = 剩余进度;加工按背包剩余材料折算;讨伐按每场能打出的伤害折算;交付按每轮产量折算。
     */
    private int questRuns(Profile profile, HomesteadQuestState row, int remaining) {
        if (remaining <= 0) {
            return 0;
        }
        String type = row.getType();
        if (QuestDef.TYPE_HUNT.equals(type)) {
            int hits = Math.max(1, nzInt(row.getHits()));
            int target = Math.max(1, nzInt(row.getTarget()));
            long perRun = Math.max(1L, (target + hits - 1L) / hits);
            return (int) Math.min(9999L, (remaining + perRun - 1) / perRun);
        }
        ActionDef action = content.action(currentWorkCode(row.getActionCode()));
        if (action == null) {
            return remaining;
        }
        if (QuestDef.TYPE_DELIVER.equals(type)) {
            long perRun = 1;
            for (ActionDef.ItemAmount yield : action.yields()) {
                if (questDeliveryItems(row.getItemCode(), row.getActionCode()).contains(yield.item())) {
                    // 采集区间按均值折算「还要做几次」
                    perRun = Math.max(1, (yield.qty() + yield.maxQty()) / 2);
                }
            }
            return (int) Math.min(9999L, (remaining + perRun - 1) / perRun);
        }
        long runs = remaining;
        // 加工类按最紧的一样材料折算(省料是额外收益,这里按名义消耗算保守值)
        for (ActionDef.ItemAmount input : action.inputs()) {
            long can = itemQty(profile, input.item()) / Math.max(1, input.qty());
            runs = Math.min(runs, can);
        }
        return (int) Math.max(0, Math.min(9999L, runs));
    }

    private Map<String, Object> questBrief(Profile profile, QuestBoard.Quest quest, int progress, boolean claimable) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("code", quest.code());
        view.put("type", quest.type());
        view.put("rarity", quest.rarity());
        view.put("targetCode", quest.targetCode());
        view.put("map", mapBrief(quest.targetCode()));
        view.put("action", quest.action());
        view.put("item", quest.item());
        if (QuestDef.TYPE_DELIVER.equals(quest.type())) {
            List<String> items = questDeliveryItems(quest.item(), quest.action());
            if (items.size() > 1) {
                var group = content.production().deliveryGroup(quest.item());
                view.put("deliveryItems", items);
                view.put("deliverySpend", QuestBoard.deliverySpend(items, quest.target(), item -> itemQty(profile, item)));
                if (group != null) {
                    view.put("purpose", group.purpose());
                    view.put("deliveryTier", group.tier());
                }
            }
        }
        view.put("target", quest.target());
        view.put("hits", quest.hits());
        view.put("boss", QuestBoard.isDungeonBoss(quest.action()));
        view.put("xp", trainingTotal(huntTraining(profile, quest, false)));
        view.put("minutes", quest.minutes());
        view.put("coins", quest.coins());
        view.put("tokens", quest.tokens());
        view.put("materials", amountViews(QuestBoard.questRewards(quest)));
        view.put("progress", progress);
        view.put("claimable", claimable);
        return view;
    }

    /** 讨伐单的地图信息;非地图编码(技能/杂务)返回 null */
    private Map<String, Object> mapBrief(String code) {
        HomesteadDungeon.Region region = HomesteadDungeon.get(code);
        if (region == null) {
            return null;
        }
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("code", region.code());
        view.put("name", region.name());
        view.put("nameEn", region.nameEn());
        view.put("tier", region.tier());
        view.put("deep", region.deep());
        return view;
    }

    /** 任务板 + 任务装备 + 兑换所 + 访客的完整视图 */
    private Map<String, Object> questView(Profile profile, long nowMs) {
        QuestDef.QuestsFile quests = content.questContent();
        Map<String, Object> out = new LinkedHashMap<>();
        if (quests == null) {
            out.put("enabled", false);
            return out;
        }
        QuestDef.Board board = quests.board();
        long spawnEpoch = questSpawnEpoch(profile, board);
        int deskLevel = buildingLevel(profile, HomesteadConst.TASK_DESK);
        QuestAccess access = questAccess(profile, nowMs);
        List<HomesteadBonus.WornGear> taskGear = taskGearList(profile);
        QuestBoard.TaskBonus taskBonus = QuestBoard.taskBonus(content, taskGear);
        int rewardBp = QuestBoard.rewardBp(quests, taskGear.size());
        out.put("enabled", true);
        out.put("spawnEpoch", spawnEpoch);
        out.put("spawnHours", questSpawnHours(profile, board));
        out.put("maxTasks", questMaxTasks(profile, board));
        out.put("maxTasksMax", board.maxTasksMax());
        out.put("maxTaskCosts", board.maxTaskCosts());
        out.put("count", profile.quests.size());
        out.put("nextSpawnAt", questNextSpawnAt(profile, board));
        out.put("parallel", questParallel(profile, board, deskLevel));
        out.put("active", questActiveCount(profile));
        out.put("deskLevel", deskLevel);
        out.put("taskToken", nzInt(profile.player.getTaskToken()));
        out.put("blocks", questUsedBlockCount(profile, board));
        out.put("blockOwned", questBlockOwned(profile, board));
        out.put("blockMax", board.blockMax());
        out.put("blockSkillSlots", questSkillBlockSlots(profile, board));
        out.put("blockSkillSlotMax", board.blockSkillSlots());
        out.put("blockSlots", questBlockSlotViews(profile, board));
        out.put("blockSkillOptions", questBlockSkillOptions());
        out.put("points", nzInt(profile.player.getQuestPoints()));
        out.put("giftSeq", nz(profile.player.getGiftSeq()));
        out.put("combatBlock", questBlocksCombat(profile, board));
        out.put("combatBlockUnlocked", questCombatBlockUnlocked(profile));
        out.put("blockCosts", board.blockCosts());
        out.put("refreshCoins", board.refreshCoins());
        out.put("taskWorkSpeedBp", taskBonus.workSpeedBp());
        out.put("taskWorkXpBp", taskBonus.workXpBp());
        out.put("taskDamageBp", taskBonus.damageBp());
        out.put("rewardBp", rewardBp);
        out.put("setBonusBp", rewardBp - HomesteadConst.BP_BASE);
        out.put("setRewardBp", board.rewardSetBonusBp());

        record SlotEntry(Map<String, Object> view, QuestBoard.Quest quest, long spawnEpoch, long id, int slot) {}
        List<SlotEntry> entries = new ArrayList<>();
        for (HomesteadQuestState row : profile.quests) {
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("slot", nzInt(row.getSlot()));
            view.put("spawnEpoch", nz(row.getSpawnEpoch()));
            view.put("nonce", nzInt(row.getNonce()));
            view.put("blockedCode", row.getBlockedCode());
            view.put("blockedMap", mapBrief(row.getBlockedCode()));
            view.put("refreshCost", QuestBoard.refreshCost(board, nzInt(row.getNonce())));
            String state = questState(row);
            view.put("state", state);
            view.put("blocked", nzInt(row.getBlocked()) > 0);
            QuestBoard.Quest quest;
            if (QuestDef.STATE_IDLE.equals(state)) {
                quest = boardQuest(profile, row, nz(row.getSpawnEpoch()), deskLevel, access);
                view.put("quest", quest == null ? null : questBrief(profile, quest, 0, false));
                view.put("remaining", 0);
                view.put("runs", 0);
            } else {
                quest = questFromRow(row);
                int progress = questProgress(profile, row);
                int remaining = Math.max(0, nzInt(row.getTarget()) - progress);
                boolean claimable = QuestDef.STATE_ACTIVE.equals(state)
                        && progress >= nzInt(row.getTarget()) && nzInt(row.getTarget()) > 0;
                view.put("quest", questBrief(profile, quest, progress, claimable));
                view.put("acceptedAt", toMillis(row.getAcceptedAt()));
                view.put("remaining", remaining);
                view.put("runs", claimable ? 0 : questRuns(profile, row, remaining));
            }
            entries.add(new SlotEntry(view, quest, nz(row.getSpawnEpoch()), nz(row.getId()), nzInt(row.getSlot())));
        }
        entries.sort(Comparator
                .comparingInt((SlotEntry e) -> questGroupOrder(e.quest()))
                .thenComparingInt(e -> questSortOrder(e.quest()))
                .thenComparingLong(SlotEntry::spawnEpoch)
                .thenComparingLong(SlotEntry::id)
                .thenComparingInt(SlotEntry::slot));
        List<Map<String, Object>> slots = new ArrayList<>(entries.size());
        for (SlotEntry entry : entries) {
            slots.add(entry.view());
        }
        out.put("slots", slots);

        String week = QuestBoard.weekKey(LocalDate.now(ZONE));
        long tokens = nzInt(profile.player.getTaskToken());
        List<Map<String, Object>> exchange = new ArrayList<>();
        for (QuestDef.Exchange def : quests.exchange()) {
            HomesteadQuestExchange row = profile.exchanges.get(def.code());
            int used = row == null || !week.equals(row.getWeekKey()) ? 0 : nzInt(row.getUsed());
            Map<String, Object> one = new LinkedHashMap<>();
            one.put("code", def.code());
            one.put("kind", def.kind());
            one.put("item", def.item());
            one.put("qty", def.qty());
            one.put("tokens", def.tokens());
            one.put("week", def.week());
            one.put("materials", def.materials());
            one.put("pool", def.pool());
            if ("UPGRADE".equals(def.kind())) {
                int level = profile.upgrades.getOrDefault(def.code(), 0);
                int price = questUpgradePrice(profile, quests, def, level);
                one.put("level", level);
                one.put("tokens", price);
                one.put("affordable", tokens >= price);
                one.put("owned", level >= def.qty());
                one.put("remaining", Math.max(0, def.qty() - level));
                exchange.add(one);
                continue;
            }
            one.put("weekKey", week);
            one.put("used", used);
            one.put("remaining", def.week() <= 0 ? -1 : Math.max(0, def.week() - used));
            one.put("affordable", tokens >= def.tokens());
            one.put("owned", QuestDef.KIND_GEAR.equals(def.kind()) && hasTaskAward(profile, def.item()));
            if ("TASK_BRACER".equals(def.item())) {
                one.put("blueprint", "BP_TASK_BRACER");
                one.put("patternPpm", HomesteadFinds.SPECIAL);
                one.put("supplies", bracerSupplies());
            }
            exchange.add(one);
        }
        out.put("exchange", exchange);

        LocalDate today = LocalDate.now(ZONE);
        QuestDef.Visitor visitor = quests.visitor();
        Map<String, Object> visitorView = new LinkedHashMap<>();
        visitorView.put("min", visitor == null ? 0 : visitor.min());
        visitorView.put("max", visitor == null ? 0 : visitor.max());
        visitorView.put("date", today.toString());
        visitorView.put("claimed", profile.questMeta != null && today.equals(profile.questMeta.getVisitorDate()));
        visitorView.put("gift", visitor == null ? List.of()
                : amountViews(QuestBoard.visitorAmounts(visitor, nz(profile.player.getUserId()), today.toEpochDay())));
        out.put("visitor", visitorView);

        List<Map<String, Object>> taskGearView = new ArrayList<>();
        for (String slot : HomesteadConst.TASK_SLOTS) {
            HomesteadWear wear = wearRow(profile, slot);
            Map<String, Object> one = new LinkedHashMap<>();
            one.put("slot", slot);
            one.put("gearId", wear == null ? null : wear.getGearId());
            taskGearView.add(one);
        }
        out.put("taskGear", taskGearView);
        return out;
    }

    /**
     * 每 spawn_hours 小时补一条任务,列表满 max_tasks 就不再补;满期间错过的轮次不追溯(计时不以删除重置)。
     * 旧模型的冷却格直接物理清掉;旧行没有生成轮次的(升版前的行)按当前轮次盖章,内容从此固定。
     * 任务板容量 = 基础 max_tasks + MAX_TASKS 扩容(刷新出来就自动接取)。
     */
    private void ensureQuestSpawns(Profile profile, long nowMs) {
        QuestDef.QuestsFile quests = content.questContent();
        if (quests == null) {
            return;
        }
        QuestDef.Board board = quests.board();
        int maxTasks = questMaxTasks(profile, board);
        LocalDateTime atTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(nowMs), ZONE);
        long epoch = QuestBoard.spawnEpochOf(atTime.toLocalDate(), atTime.getHour(), questSpawnHours(profile, board));
        for (HomesteadQuestState row : new ArrayList<>(profile.quests)) {
            if (QuestDef.STATE_COOLDOWN.equals(questState(row))) {
                deleteQuestRow(profile, row);
                continue;
            }
            // 排队状态是旧模型遗留:任务自动接取后不再有并行名额限制
            if (QuestDef.STATE_QUEUED.equals(questState(row))) {
                row.setState(QuestDef.STATE_ACTIVE);
                persistQuestState(row);
            }
            if (nz(row.getSpawnEpoch()) <= 0) {
                row.setSpawnEpoch(epoch);
                questStateMapper.update(null, new UpdateWrapper<HomesteadQuestState>()
                        .eq("user_id", row.getUserId())
                        .eq("slot", row.getSlot())
                        .set("spawn_epoch", epoch));
            }
        }
        if (profile.questMeta != null) {
            long last = nz(profile.questMeta.getLastSpawnEpoch());
            if (last < epoch) {
                if (last <= 0) {
                    last = epoch - 1;
                }
                long from = Math.max(last + 1, epoch - MAX_CATCHUP_SPAWNS + 1);
                for (long at = from; at <= epoch; at++) {
                    if (profile.quests.size() >= maxTasks) {
                        break;
                    }
                    spawnQuestRow(profile, at, maxTasks);
                }
                profile.questMeta.setLastSpawnEpoch(epoch);
                questMetaMapper.update(null, new UpdateWrapper<HomesteadQuestMeta>()
                        .eq("user_id", profile.questMeta.getUserId())
                        .set("last_spawn_epoch", epoch));
            }
        }
        // 刷新出来即已接:新补充的和旧版本遗留的 IDLE 行都在这里快照成已接任务
        autoAcceptQuests(profile, nowMs);
    }

    /** 补任务最多一次推进的轮次数(久未登录时只补最近的几十个轮次) */
    private static final int MAX_CATCHUP_SPAWNS = 64;

    /** 在最小的空行号上插一条新任务(IDLE,内容按生成轮次现算) */
    private void spawnQuestRow(Profile profile, long spawnEpoch, int maxTasks) {
        Set<Integer> used = new HashSet<>();
        profile.quests.forEach(q -> used.add(nzInt(q.getSlot())));
        int slot = -1;
        for (int index = 0; index < maxTasks; index++) {
            if (used.add(index)) {
                slot = index;
                break;
            }
        }
        if (slot < 0) {
            return;
        }
        HomesteadQuestState fresh = new HomesteadQuestState();
        fresh.setUserId(nz(profile.player.getUserId()));
        fresh.setSlot(slot);
        fresh.setState(QuestDef.STATE_IDLE);
        fresh.setBoardEpoch(0L);
        fresh.setSpawnEpoch(spawnEpoch);
        fresh.setNonce(0);
        fresh.setTarget(0);
        fresh.setHits(0);
        fresh.setMinutes(0);
        fresh.setCoins(0L);
        fresh.setTokens(0);
        fresh.setProgress(0);
        fresh.setBlocked(0);
        questStateMapper.insert(fresh);
        profile.quests.add(fresh);
    }

    /** 物理删掉一条任务,空出的行号留给下一次补充 */
    private void deleteQuestRow(Profile profile, HomesteadQuestState row) {
        questStateMapper.delete(new QueryWrapper<HomesteadQuestState>()
                .eq("user_id", row.getUserId())
                .eq("slot", row.getSlot()));
        profile.quests.remove(row);
    }

    /**
     * 任务刷新出来就是已接:IDLE 行按当前等级/场地现算内容并快照落库。
     * 现算不出合适委托的行保持 IDLE(界面只给刷新/删除),下次读取再试。
     */
    private void autoAcceptQuests(Profile profile, long nowMs) {
        QuestDef.QuestsFile quests = content.questContent();
        if (quests == null) {
            return;
        }
        int deskLevel = buildingLevel(profile, HomesteadConst.TASK_DESK);
        QuestAccess access = null;
        for (HomesteadQuestState row : new ArrayList<>(profile.quests)) {
            if (!QuestDef.STATE_IDLE.equals(questState(row))) {
                continue;
            }
            long spawnEpoch = nz(row.getSpawnEpoch());
            if (spawnEpoch <= 0) {
                continue;
            }
            if (access == null) {
                access = questAccess(profile, nowMs);
            }
            QuestBoard.Quest quest = boardQuest(profile, row, spawnEpoch, deskLevel, access);
            if (quest == null) {
                continue;
            }
            applyQuestSnapshot(row, quest, QuestDef.STATE_ACTIVE);
        }
    }

    /** 把一条现算出的委托快照到任务行(接了就不随等级/刷新时间变) */
    private void applyQuestSnapshot(HomesteadQuestState row, QuestBoard.Quest quest, String state) {
        row.setState(state);
        row.setBoardEpoch(nz(row.getSpawnEpoch()));
        row.setQuestCode(QuestDef.TYPE_HUNT.equals(quest.type()) ? "DUEL_" + quest.code() : quest.code());
        row.setType(quest.type());
        row.setRarity(quest.rarity());
        row.setTargetCode(quest.targetCode());
        row.setActionCode(quest.action());
        row.setItemCode(quest.item());
        row.setTarget(quest.target());
        row.setHits(quest.hits());
        row.setMinutes(quest.minutes());
        row.setCoins(quest.coins());
        row.setTokens(quest.tokens());
        row.setProgress(0);
        row.setCooldownUntil(null);
        row.setAcceptedAt(fromMillis(Instant.now().toEpochMilli()));
        persistQuestState(row);
    }

    /**
     * 把本次结算折成任务进度:历练/精炼按自然完成次数(任务腰牌只提高当前任务工作的速度),
     * 讨伐按胜场伤害 ×(1 + TASK_DAMAGE);交付类的进度看背包,不在这里累计。
     * 地区采集(ZONE_*)一次只抽一件产物:抽到任务目标的主产物才算一次,
     * 所以「柏树岗」扫到柏木同样累计「伐柏木」这类单采任务。
     * 同一项工作同时挂着多条任务时必须一条接一条做:按任务板显示顺序先补满前一条,
     * 溢出的进度才算给下一条,不再并行累计。
     */
    private void advanceQuests(Profile profile, ActionDef action, HomesteadEngine.SettleResult settle) {
        if (content.questContent() == null || settle == null || action == null) return;
        QuestBoard.TaskBonus buffs = QuestBoard.taskBonus(content, taskGearList(profile));
        Map<String, Long> zonePicks = settle.zonePicks();
        List<HomesteadQuestState> ordered = new ArrayList<>(profile.quests);
        ordered.sort(QUEST_BOARD_ORDER);
        Map<String, List<HomesteadQuestState>> groups = new LinkedHashMap<>();
        Map<String, Integer> credits = new LinkedHashMap<>();
        for (HomesteadQuestState row : ordered) {
            if (!QuestDef.STATE_ACTIVE.equals(questState(row)) && !QuestDef.STATE_QUEUED.equals(questState(row))) continue;
            if (QuestDef.TYPE_HUNT.equals(row.getType())) {
                if (!action.code().equals(row.getActionCode())) continue;
                String key = "HUNT|" + row.getActionCode() + "|" + row.getTargetCode();
                groups.computeIfAbsent(key, k -> new ArrayList<>()).add(row);
                int credit = QuestBoard.isDungeonBoss(action.code())
                        ? (int) Math.min(Integer.MAX_VALUE, settle.wins())
                        : QuestBoard.damage(settle.wonDamage(), buffs.damageBp());
                credits.merge(key, credit, Math::max);
                continue;
            }
            if (!QuestDef.TYPE_PRACTICE.equals(row.getType()) && !QuestDef.TYPE_REFINE.equals(row.getType())) continue;
            long completions;
            if (action.code().equals(row.getActionCode()) || action.code().equals(currentWorkCode(row.getActionCode()))) {
                completions = settle.completions();
            } else if (!zonePicks.isEmpty()) {
                String target = HomesteadEngine.isZone(action) ? row.getActionCode() : currentWorkCode(row.getActionCode());
                completions = zonePicked(zonePicks, target);
            } else {
                continue;
            }
            if (completions <= 0) continue;
            String key = "WORK|" + currentWorkCode(row.getActionCode());
            groups.computeIfAbsent(key, k -> new ArrayList<>()).add(row);
            credits.merge(key, (int) Math.min(Integer.MAX_VALUE, completions), Math::max);
        }
        for (var entry : groups.entrySet()) {
            int credit = credits.getOrDefault(entry.getKey(), 0);
            if (entry.getKey().startsWith("HUNT|") && QuestBoard.isDungeonBoss(action.code())) {
                advanceBossSequential(entry.getValue(), credit);
            } else {
                advanceSequential(entry.getValue(), credit);
            }
        }
    }

    /** 同一项工作的多条任务按任务板顺序依次灌进度:前一条做满才轮到下一条。 */
    private void advanceSequential(List<HomesteadQuestState> rows, int credit) {
        if (rows.isEmpty() || credit <= 0) return;
        int[] targets = new int[rows.size()];
        int[] progresses = new int[rows.size()];
        for (int i = 0; i < rows.size(); i++) {
            targets[i] = nzInt(rows.get(i).getTarget());
            progresses[i] = nzInt(rows.get(i).getProgress());
        }
        int[] adds = QuestBoard.sequenceProgress(targets, progresses, credit);
        for (int i = 0; i < rows.size(); i++) {
            if (adds[i] > 0) addQuestProgress(rows.get(i), adds[i]);
        }
    }

    /** 首领按胜场依次完成:一场胜利只完成第一条还没满的任务,多出的胜场再给下一条。 */
    private void advanceBossSequential(List<HomesteadQuestState> rows, int wins) {
        int remaining = wins;
        for (HomesteadQuestState row : rows) {
            if (remaining <= 0) break;
            int room = Math.max(0, nzInt(row.getTarget()) - nzInt(row.getProgress()));
            if (room <= 0) continue;
            addQuestProgress(row, room);
            remaining--;
        }
    }

    /** 同采按目标物料的完成次数推进，旧地区队列仍按抽中的次数推进。 */
    private long zonePicked(Map<String, Long> picks, String actionCode) {
        ActionDef target = actionCode == null ? null : content.action(actionCode);
        if (target == null) return 0;
        long best = 0;
        for (ActionDef.ItemAmount yield : target.yields()) {
            best = Math.max(best, picks.getOrDefault(yield.item(), 0L));
        }
        return best;
    }

    /** 讨伐单按地图累计:一场副本结束后,把命中的怪物伤害记到对应地图的委托上(同一怪物的多条委托依次推进) */
    private void advanceDungeonQuests(Profile profile, String mapCode, List<HomesteadCampaign.Wave> waves) {
        QuestBoard.TaskBonus buffs = QuestBoard.taskBonus(content, taskGearList(profile));
        List<HomesteadQuestState> ordered = new ArrayList<>(profile.quests);
        ordered.sort(QUEST_BOARD_ORDER);
        Map<String, List<HomesteadQuestState>> groups = new LinkedHashMap<>();
        for (HomesteadQuestState row : ordered) {
            if ((!QuestDef.STATE_ACTIVE.equals(questState(row)) && !QuestDef.STATE_QUEUED.equals(questState(row)))
                    || !QuestDef.TYPE_HUNT.equals(row.getType())
                    || !mapCode.equals(row.getTargetCode())) continue;
            groups.computeIfAbsent(String.valueOf(row.getActionCode()), k -> new ArrayList<>()).add(row);
        }
        for (var entry : groups.entrySet()) {
            long damage = 0;
            int bossWins = 0;
            for (var wave : waves) {
                if (!wave.result().won() || !entry.getKey().equals(wave.monster())) continue;
                if (wave.boss()) bossWins++;
                else damage += QuestBoard.damage(wave.result().damage(), buffs.damageBp());
            }
            advanceSequential(entry.getValue(), (int) Math.min(Integer.MAX_VALUE, damage));
            advanceBossSequential(entry.getValue(), bossWins);
        }
    }

    private void addQuestProgress(HomesteadQuestState row, int add) {
        int previous = nzInt(row.getProgress());
        int next = (int)Math.min(nzInt(row.getTarget()), previous + (long)add);
        if (next <= previous) return;
        row.setProgress(next);
        questStateMapper.update(null, new UpdateWrapper<HomesteadQuestState>()
                .eq("user_id", row.getUserId())
                .eq("slot", row.getSlot())
                .set("progress", next));
    }

    private static long trainingTotal(Map<String, Long> awards) {
        return awards.values().stream().mapToLong(Long::longValue).sum();
    }

    private Map<String, Long> huntTraining(Profile profile, QuestBoard.Quest quest, boolean claim) {
        if (!QuestDef.TYPE_HUNT.equals(quest.type())) return Map.of();
        var action = content.action(quest.action());
        if (action == null) return Map.of();
        long xp = Math.max(1L, action.xp() / 2);
        var weapon = equippedWeapon(profile);
        var bonus = HomesteadBonus.professionXpBp(content, buildingLevels(profile));
        return claim ? profile.professions.grant(xp, true, weapon, content, bonus, action.level())
                : profile.professions.preview(xp, weapon, content, bonus, action.level());
    }

    /** 整行写回任务行(用显式 set:清空 item_code / cooldown_until 这类列必须写 NULL,MP 默认会跳过) */
    private void persistQuestState(HomesteadQuestState row) {
        questStateMapper.update(null, new UpdateWrapper<HomesteadQuestState>()
                .eq("user_id", row.getUserId())
                .eq("slot", row.getSlot())
                .set("state", row.getState())
                .set("board_epoch", row.getBoardEpoch())
                .set("spawn_epoch", row.getSpawnEpoch())
                .set("nonce", row.getNonce())
                .set("quest_code", row.getQuestCode())
                .set("type", row.getType())
                .set("rarity", row.getRarity())
                .set("target_code", row.getTargetCode())
                .set("action_code", row.getActionCode())
                .set("item_code", row.getItemCode())
                .set("target", row.getTarget())
                .set("hits", row.getHits())
                .set("minutes", row.getMinutes())
                .set("coins", row.getCoins())
                .set("tokens", row.getTokens())
                .set("progress", row.getProgress())
                .set("blocked", row.getBlocked())
                .set("blocked_code", row.getBlockedCode())
                .set("cooldown_until", row.getCooldownUntil())
                .set("accepted_at", row.getAcceptedAt()));
    }

    /** 有并行的空位时把排队里最早的一条顶上来(quests 已按生成顺序排序) */
    private void promoteQueued(Profile profile, int parallel) {
        while (true) {
            HomesteadQuestState next = null;
            int active = 0;
            for (HomesteadQuestState row : profile.quests) {
                if (QuestDef.STATE_ACTIVE.equals(questState(row))) {
                    active++;
                } else if (QuestDef.STATE_QUEUED.equals(questState(row))
                        && (next == null || nz(row.getSpawnEpoch()) < nz(next.getSpawnEpoch()))) {
                    next = row;
                }
            }
            if (next == null || active >= parallel) {
                return;
            }
            next.setState(QuestDef.STATE_ACTIVE);
            persistQuestState(next);
        }
    }

    private Map<String, Long> bracerSupplies() {
        Map<String, Long> items = new LinkedHashMap<>();
        for (var material : content.gear("TASK_BRACER").craft().materials())
            items.merge(material.item(), material.qty(), Long::sum);
        return items;
    }

    /** 史诗任务可额外获得一件未持有的成品。护腕图样另随任务结算抽取。 */
    private HomesteadLoot.Instance grantTaskBlueprint(Profile profile, long userId, HomesteadQuestState row) {
        List<String> missing = new ArrayList<>();
        for (String code : HomesteadConst.TASK_SLOTS) {
            if (!"TASK_BRACER".equals(code) && !hasTaskAward(profile, code)) {
                missing.add(code);
            }
        }
        if (missing.isEmpty()) {
            return null;
        }
        long seed = HomesteadEngine.mix64(userId ^ nz(row.getSpawnEpoch()) ^ (nzInt(row.getSlot()) + 1L) * 977L);
        if (!HomesteadFinds.hit(HomesteadFinds.draw(seed, "EPIC_GEAR"), HomesteadFinds.SPECIAL)) return null;
        HomesteadLoot.Instance inst = new HomesteadLoot.Instance(
                missing.get(Math.floorMod(seed, missing.size())), HomesteadConst.QUALITY_COMMON, "");
        insertGear(profile, userId, inst);
        return inst;
    }

    /**
     * 兼容旧客户端:任务现在刷新出来就自动接取,这个接口只会返回「已经接了」。
     * 保留端点是为了旧版本前端拿到明确提示而不是 404。
     */
    @Transactional
    public Map<String, Object> acceptQuest(Long userId, Long familyId, int slot, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        requireQuestContent();
        HomesteadQuestState row = requireQuestRow(profile, slot);
        if (!QuestDef.STATE_IDLE.equals(questState(row))) {
            throw new BizException(ResultCode.BAD_REQUEST, "任务刷新出来就已经接了,直接去完成就好");
        }
        long spawnEpoch = nz(row.getSpawnEpoch());
        if (spawnEpoch <= 0) {
            spawnEpoch = questSpawnEpoch(profile, requireQuestContent().board());
            row.setSpawnEpoch(spawnEpoch);
        }
        QuestBoard.Quest quest = boardQuest(profile, row, spawnEpoch, buildingLevel(profile, HomesteadConst.TASK_DESK),
                questAccess(profile, Instant.now().toEpochMilli()));
        if (quest == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "这一条暂时没有合适的委托");
        }
        if (allowOp(userId, opId)) {
            applyQuestSnapshot(row, quest, QuestDef.STATE_ACTIVE);
            playerMapper.updateProgress(profile.player);
        }
        return snapshot(profile, settle);
    }

    /**
     * 领取任务奖励:交付类要背包里有足量物品(领奖时扣),其余看累计进度。
     * 领完这条任务移出列表(空出的位置等下一次 8 小时补充),排队里的下一条顶上来。
     * 三件任务装备齐了奖励 +5%;EPIC 任务另保底一件还没持有的蓝本。
     */
    @Transactional
    public Map<String, Object> claimQuest(Long userId, Long familyId, int slot, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        QuestDef.QuestsFile quests = requireQuestContent();
        HomesteadQuestState row = requireQuestRow(profile, slot);
        if (!QuestDef.STATE_ACTIVE.equals(questState(row))) {
            throw new BizException(ResultCode.BAD_REQUEST, "这一条还没有进行中的任务");
        }
        QuestBoard.Quest quest = questFromRow(row);
        int target = nzInt(row.getTarget());
        if (target <= 0) {
            throw new BizException(ResultCode.BAD_REQUEST, "这一条的任务数据不完整,换一条吧");
        }
        Map<String, Long> need = Map.of();
        if (QuestDef.TYPE_DELIVER.equals(quest.type())) {
            need = QuestBoard.deliverySpend(questDeliveryItems(quest.item(), quest.action()), target, item -> itemQty(profile, item));
            long owned = need.values().stream().mapToLong(Long::longValue).sum();
            if (owned < target) {
                ItemDef item = content.item(quest.item());
                throw new BizException(ResultCode.BAD_REQUEST,
                        "背包里还不够「" + (item == null ? quest.item() : item.name()) + "」(还差 "
                                + (target - owned) + " 件)");
            }
        } else if (nzInt(row.getProgress()) < target) {
            throw new BizException(ResultCode.BAD_REQUEST, "进度还没到,再挂一会儿");
        }
        if (allowOp(userId, opId)) {
            int deskLevel = buildingLevel(profile, HomesteadConst.TASK_DESK);
            int bp = QuestBoard.rewardBp(quests, taskGearList(profile).size());
            long coins = QuestBoard.claimCoins(quest, bp);
            int tokens = (int) Math.min(MAX_TASK_TOKENS, nzInt(profile.player.getTaskToken()) + quest.tokens());
            Map<String, Long> gained = new LinkedHashMap<>();
            for (ActionDef.ItemAmount amount : QuestBoard.questRewards(quest)) {
                gained.merge(amount.item(), (long) amount.qty(), Long::sum);
            }
            if (!need.isEmpty()) {
                applyItems(profile, Map.of(), need);
            }
            if (!gained.isEmpty()) {
                applyItems(profile, gained, Map.of());
            }
            profile.player.setCoins(clampCoins(nz(profile.player.getCoins()) + coins));
            profile.player.setTaskToken(tokens);
            profile.player.setQuestPoints(Math.clamp((long) nzInt(profile.player.getQuestPoints()) + quest.tokens(), 0, Integer.MAX_VALUE));
            var professionXp = huntTraining(profile, quest, true);
            long huntXp = trainingTotal(professionXp);
            if (!professionXp.isEmpty()) {
                profile.player.setProfessions(profile.professions.write(objectMapper));
            }
            HomesteadLoot.Instance blueprint = !row.getQuestCode().startsWith("DUEL_") && QuestBoard.RARITY_EPIC.equals(row.getRarity())
                    ? grantTaskBlueprint(profile, userId, row)
                    : null;
            ActionDef targetAction = row.getActionCode() == null ? null : content.action(row.getActionCode());
            int tier = targetAction == null ? 0 : HomesteadTier.of(targetAction.level());
            if (quest.item() != null) tier = Math.max(tier, content.tierOfItem(quest.item()));
            if (tier == 0 && QuestBoard.RARITY_EPIC.equals(row.getRarity())) tier = 4;
            long questSeed = HomesteadEngine.mix64(userId ^ nz(row.getSpawnEpoch()) ^ (nzInt(row.getSlot()) + 1L) * 977L);
            List<String> craftPatterns = new ArrayList<>(discoverCraftBlueprints(profile, "QUEST", tier, questSeed));
            if (!row.getQuestCode().startsWith("DUEL_") && !hasTaskAward(profile, "TASK_BRACER"))
                craftPatterns.addAll(discoverCraftBlueprints(profile, "TASK_BRACER", 1, questSeed));
            row.setCoins(coins);
            deleteQuestRow(profile, row);
            promoteQueued(profile, questParallel(profile, quests.board(), deskLevel));
            Map<String, Object> claim = new LinkedHashMap<>();
            claim.put("kind", "QUEST");
            claim.put("slot", slot);
            claim.put("code", quest.code());
            claim.put("rarity", quest.rarity());
            claim.put("coins", coins);
            claim.put("tokens", quest.tokens());
            claim.put("materials", gained);
            claim.put("xp", huntXp);
            claim.put("professionXp", professionXp);
            claim.put("gear", blueprint == null ? null : blueprint.code());
            claim.put("blueprints", craftPatterns);
            profile.lastQuestClaim = claim;
            playerMapper.updateProgress(profile.player);
        }
        return snapshot(profile, settle);
    }

    /** 放弃已接的任务:直接移出列表,空出的行号留给下一次补充(不吃惩罚,也不立刻出新任务) */
    @Transactional
    public Map<String, Object> abandonQuest(Long userId, Long familyId, int slot, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        QuestDef.QuestsFile quests = requireQuestContent();
        HomesteadQuestState row = requireQuestRow(profile, slot);
        String state = questState(row);
        if (!QuestDef.STATE_ACTIVE.equals(state) && !QuestDef.STATE_QUEUED.equals(state)) {
            throw new BizException(ResultCode.BAD_REQUEST, "这一条没有可以放弃的任务");
        }
        if (allowOp(userId, opId)) {
            int deskLevel = buildingLevel(profile, HomesteadConst.TASK_DESK);
            deleteQuestRow(profile, row);
            promoteQueued(profile, questParallel(profile, quests.board(), deskLevel));
            playerMapper.updateProgress(profile.player);
        }
        return snapshot(profile, settle);
    }

    /** 删除一条任务(已接的也可以删):腾出列表位置,但不重置补充计时 */
    @Transactional
    public Map<String, Object> deleteQuest(Long userId, Long familyId, int slot, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        requireQuestContent();
        HomesteadQuestState row = requireQuestRow(profile, slot);
        if (allowOp(userId, opId)) {
            deleteQuestRow(profile, row);
            promoteQueued(profile, Integer.MAX_VALUE);
            playerMapper.updateProgress(profile.player);
        }
        return snapshot(profile, settle);
    }

    /**
     * 花铜板换一条任务的内容(已接的也可以换:换完进度归零、按新委托重新计时)。
     * 成本 基础价 × 2^已刷新次数,逐次翻倍。
     */
    @Transactional
    public Map<String, Object> refreshQuest(Long userId, Long familyId, int slot, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        QuestDef.QuestsFile quests = requireQuestContent();
        HomesteadQuestState row = requireQuestRow(profile, slot);
        QuestDef.Board board = quests.board();
        long cost = QuestBoard.refreshCost(board, nzInt(row.getNonce()));
        long coins = nz(profile.player.getCoins());
        if (coins < cost) {
            throw new BizException(ResultCode.BAD_REQUEST, "铜板不够刷新(要 " + cost + " 文)");
        }
        long spawnEpoch = nz(row.getSpawnEpoch());
        if (spawnEpoch <= 0) {
            spawnEpoch = questSpawnEpoch(profile, board);
        }
        String state = questState(row);
        int previousNonce = nzInt(row.getNonce());
        row.setNonce(previousNonce + 1);
        QuestBoard.Quest quest = boardQuest(profile, row, spawnEpoch, buildingLevel(profile, HomesteadConst.TASK_DESK),
                questAccess(profile, Instant.now().toEpochMilli()));
        if (quest == null) {
            row.setNonce(previousNonce);
            throw new BizException(ResultCode.BAD_REQUEST, "换不到新的委托了,换一条试试");
        }
        if (allowOp(userId, opId)) {
            profile.player.setCoins(clampCoins(coins - cost));
            row.setSpawnEpoch(spawnEpoch);
            if (QuestDef.STATE_IDLE.equals(state)) {
                persistQuestState(row);
            } else {
                applyQuestSnapshot(row, quest, QuestDef.STATE_ACTIVE);
            }
            playerMapper.updateProgress(profile.player);
        }
        return snapshot(profile, settle);
    }

    /**
     * 配置前 9 个屏蔽槽中的一个:选中某技能后,后续生成的任务不再出现该技能;
     * skillCode 为空表示清空这个槽。每个技能最多占一个槽。
     */
    @Transactional
    public Map<String, Object> setQuestBlockSlot(Long userId, Long familyId, int slot, String skillCode, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        QuestDef.QuestsFile quests = requireQuestContent();
        QuestDef.Board board = quests.board();
        int owned = questSkillBlockSlots(profile, board);
        if (slot < 0 || slot >= owned) {
            throw new BizException(ResultCode.BAD_REQUEST, "请先解锁这个屏蔽槽");
        }
        String code = skillCode == null ? "" : skillCode.trim();
        if (!code.isEmpty()) {
            if (!questBlockSkillAllowed(code)) {
                throw new BizException(ResultCode.BAD_REQUEST, "只能屏蔽采集或加工技能");
            }
            ensureBlockSkillSize(profile, board, board.blockSkillSlots());
            for (int i = 0; i < owned; i++) {
                if (i != slot && code.equals(profile.blockSkills.get(i))) {
                    throw new BizException(ResultCode.BAD_REQUEST, "该技能已经在其他屏蔽槽中");
                }
            }
        }
        if (allowOp(userId, opId)) {
            ensureBlockSkillSize(profile, board, board.blockSkillSlots());
            profile.blockSkills.set(slot, code);
            saveQuestBlocks(profile);
        }
        return snapshot(profile, settle);
    }

    /** 解锁第 10 个屏蔽槽后,自由开关是否屏蔽讨伐委托。 */
    @Transactional
    public Map<String, Object> setQuestCombatBlock(Long userId, Long familyId, boolean blocked, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        requireQuestContent();
        if (!questCombatBlockUnlocked(profile)) {
            throw new BizException(ResultCode.BAD_REQUEST, "请先解锁讨伐委托屏蔽");
        }
        if (allowOp(userId, opId)) {
            profile.blockCombat = blocked;
            saveQuestBlocks(profile);
        }
        return snapshot(profile, settle);
    }

    @Transactional
    public Map<String,Object> openQuestGift(Long userId, Long familyId, long expected, String opId) {
        Profile profile = load(userId, familyId);
        var settle = advance(profile, familyId);
        long seq = nz(profile.player.getGiftSeq());
        if (expected < seq) return snapshot(profile, settle);
        if (expected != seq) throw new BizException(ResultCode.BAD_REQUEST, "福袋记录已更新，请刷新");
        int points = nzInt(profile.player.getQuestPoints());
        if (points < 50) throw new BizException(ResultCode.BAD_REQUEST, "攒满 50 点可领一份福袋");
        if (allowOp(userId, opId)) {
            var gift = QuestBoard.gift(userId, seq, requireQuestContent().giftPool());
            var items = Map.of(QuestDef.TASK_CRYSTAL, (long) gift.crystals(), gift.item(), 1L);
            applyItems(profile, items, Map.of());
            profile.player.setQuestPoints(points - 50);
            profile.player.setGiftSeq(seq + 1);
            profile.player.setCoins(clampCoins(nz(profile.player.getCoins()) + gift.coins()));
            profile.player.setTaskToken(Math.min(MAX_TASK_TOKENS, nzInt(profile.player.getTaskToken()) + gift.tokens()));
            profile.lastQuestClaim = Map.of("kind", "GIFT", "coins", gift.coins(), "tokens", gift.tokens(), "materials", items);
            playerMapper.updateProgress(profile.player);
        }
        return snapshot(profile, settle);
    }

    @Transactional
    public Map<String,Object> upgradeQuest(Long userId, Long familyId, String code, int expected, String opId) {
        Profile profile = load(userId, familyId);
        var settle = advance(profile, familyId);
        var quests = requireQuestContent();
        var offer = quests.exchange().stream().filter(e -> "UPGRADE".equals(e.kind()) && e.code().equals(code))
                .findFirst().orElseThrow(() -> new BizException(ResultCode.BAD_REQUEST, "没有这项升级"));
        int level = profile.upgrades.getOrDefault(code, 0);
        if (expected < level) return snapshot(profile, settle);
        if (expected != level || level >= offer.qty()) throw new BizException(ResultCode.BAD_REQUEST, "升级档位已变更");
        int price = questUpgradePrice(profile, quests, offer, level);
        int tokens = nzInt(profile.player.getTaskToken());
        if (tokens < price) throw new BizException(ResultCode.BAD_REQUEST, "任务凭证不足");
        if (allowOp(userId, opId)) {
            profile.upgrades.put(code, level + 1);
            profile.questMeta.setUpgrades(objectMapper.writeValueAsString(profile.upgrades));
            if ("SPAWN".equals(code)) {
                // Both epochs count intervals since 1970; changing the denominator starts a new epoch.
                profile.questMeta.setLastSpawnEpoch(questSpawnEpoch(profile, quests.board()));
            }
            questMetaMapper.updateById(profile.questMeta);
            profile.player.setTaskToken(tokens - price);
            promoteQueued(profile, questParallel(profile, quests.board(), buildingLevel(profile, HomesteadConst.TASK_DESK)));
            playerMapper.updateProgress(profile.player);
        }
        return snapshot(profile, settle);
    }

    /** 庭院访客:每天一次 1–3 件材料(按账号与日期确定性给,重复读结果一致) */
    @Transactional
    public Map<String, Object> claimVisitor(Long userId, Long familyId, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        QuestDef.QuestsFile quests = requireQuestContent();
        LocalDate today = LocalDate.now(ZONE);
        if (profile.questMeta != null && today.equals(profile.questMeta.getVisitorDate())) {
            throw new BizException(ResultCode.BAD_REQUEST, "今天的访客已经来过了,明天再来");
        }
        Map<String, Long> gift = QuestBoard.visitorGift(quests.visitor(),
                nz(profile.player.getUserId()), today.toEpochDay());
        if (allowOp(userId, opId)) {
            if (!gift.isEmpty()) {
                applyItems(profile, gift, Map.of());
            }
            if (profile.questMeta == null) {
                HomesteadQuestMeta fresh = new HomesteadQuestMeta();
                fresh.setUserId(userId);
                fresh.setVisitorDate(today);
                questMetaMapper.insert(fresh);
                profile.questMeta = fresh;
            } else {
                profile.questMeta.setVisitorDate(today);
                questMetaMapper.updateById(profile.questMeta);
            }
            Map<String, Object> receipt = new LinkedHashMap<>();
            receipt.put("kind", "VISITOR");
            receipt.put("items", gift);
            profile.lastQuestClaim = receipt;
            playerMapper.updateProgress(profile.player);
        }
        return snapshot(profile, settle);
    }

    /**
     * 凭证兑换所:GEAR 换任务装备蓝本实例,ITEM 换固定物品,PACK 从稀有池开几件,
     * SYNTH 用碎片合成一件。周限购按 ISO 周重置,凭证只从任务来、不能兑铜板。
     * 兑换是即时购买:不占工作位、不进队列、无读条,校验通过后当次请求直接发货。
     * queued 参数仅为旧客户端兼容保留,不再生效。
     */
    @Transactional
    public Map<String, Object> exchangeQuest(Long userId, Long familyId, String code, boolean queued, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        QuestDef.QuestsFile quests = requireQuestContent();
        QuestDef.Exchange def = null;
        for (QuestDef.Exchange entry : quests.exchange()) {
            if (entry.code().equals(code)) {
                def = entry;
                break;
            }
        }
        if (def == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "没有这个兑换项");
        }
        LocalDate today = LocalDate.now(ZONE);
        String week = QuestBoard.weekKey(today);
        HomesteadQuestExchange row = profile.exchanges.get(def.code());
        int used = row == null || !week.equals(row.getWeekKey()) ? 0 : nzInt(row.getUsed());
        if (def.week() > 0 && used >= def.week()) {
            throw new BizException(ResultCode.BAD_REQUEST, "这一项本周已经换完了(每周 " + def.week() + " 次)");
        }
        long tokens = nzInt(profile.player.getTaskToken());
        if (tokens < def.tokens()) {
            throw new BizException(ResultCode.BAD_REQUEST, "任务凭证不够(要 " + def.tokens() + " 张)");
        }
        switch (def.kind()) {
            case QuestDef.KIND_GEAR -> {
                if (hasTaskAward(profile, def.item())) {
                    throw new BizException(ResultCode.BAD_REQUEST, "这件任务装备已经有了");
                }
            }
            case QuestDef.KIND_ITEM -> {
                // 固定物品无需额外校验
            }
            case QuestDef.KIND_PACK -> {
                if (QuestBoard.questPool(content, def.pool()).isEmpty()) {
                    throw new BizException(ResultCode.BAD_REQUEST, "奖池里暂时没有可换的东西");
                }
            }
            case QuestDef.KIND_SYNTH -> {
                if (itemQty(profile, def.item()) < def.qty()) {
                    ItemDef source = content.item(def.item());
                    throw new BizException(ResultCode.BAD_REQUEST, "「"
                            + (source == null ? def.item() : source.name()) + "」不够(要 " + def.qty() + " 份)");
                }
                if (QuestBoard.questPool(content, def.pool()).isEmpty()) {
                    throw new BizException(ResultCode.BAD_REQUEST, "奖池里暂时没有可换的东西");
                }
            }
            default -> throw new BizException(ResultCode.BAD_REQUEST, "这个兑换项还没开通");
        }
        if (allowOp(userId, opId)) {
            Map<String, Object> summary = new LinkedHashMap<>();
            String error = applyExchange(profile, def, summary);
            if (error != null) {
                throw new BizException(ResultCode.BAD_REQUEST, "兑换失败，请刷新后重试");
            }
            playerMapper.updateProgress(profile.player);
        }
        return snapshot(profile, settle);
    }

    /**
     * 家庭小院指数榜:指数由服务端从自己的表现算(等级×1000 + 铜板 + 库存半价),
     * 不接受客户端上报;成员口径取 sys_user_role 的当前绑定,退家庭即消失。
     */
    public Map<String, Object> ranking(Long familyId, Long userId) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ranking", List.of());
        out.put("me", null);
        if (familyId == null) {
            return out;
        }
        List<Map<String, Object>> members = playerMapper.selectFamilyPlayers(familyId);
        if (members.isEmpty()) {
            return out;
        }
        List<Long> userIds = new ArrayList<>(members.size());
        for (Map<String, Object> member : members) {
            Object raw = member.get("userId");
            if (raw instanceof Number number) {
                userIds.add(number.longValue());
            }
        }
        if (userIds.isEmpty()) {
            return out;
        }
        Map<Long, Map<String, Integer>> levels = groupLevels(
                skillMapper.selectList(new LambdaQueryWrapper<HomesteadSkill>().in(HomesteadSkill::getUserId, userIds)));
        Map<Long, Map<String, Long>> stock = groupQty(
                itemMapper.selectList(new LambdaQueryWrapper<HomesteadItem>().in(HomesteadItem::getUserId, userIds)));

        List<Map<String, Object>> rows = new ArrayList<>(members.size());
        for (Map<String, Object> member : members) {
            Long id = asLong(member.get("userId"));
            long score = HomesteadIndex.compute(
                    levels.getOrDefault(id, Map.of()),
                    asLong(member.get("coins")),
                    stock.getOrDefault(id, Map.of()),
                    content);
            Map<String, Object> row = new LinkedHashMap<>(member);
            String saved = (String) row.remove("professions");
            int legacyLevel = levels.getOrDefault(id, Map.of()).values().stream().mapToInt(Integer::intValue).max().orElse(1);
            // The folded level depends on the highest school, regardless of which weapon the old save used.
            row.put("combatLevel", HomesteadProfessions.read(saved, objectMapper, legacyLevel, null).combatLevel());
            row.put("score", score);
            row.put("isMe", userId != null && userId.equals(id));
            rows.add(row);
        }
        // 战斗等级优先，同级按小院指数、最近动静排序。
        rows.sort(Comparator
                .comparingInt((Map<String, Object> r) -> (int) r.get("combatLevel")).reversed()
                .thenComparing(Comparator.comparingLong((Map<String, Object> r) -> (long) r.get("score")).reversed())
                .thenComparing((Map<String, Object> r) -> String.valueOf(r.get("updatedAt")), Comparator.reverseOrder()));

        List<Map<String, Object>> top = new ArrayList<>();
        Map<String, Object> me = null;
        int rank = 0;
        for (Map<String, Object> row : rows) {
            rank++;
            Map<String, Object> view = new LinkedHashMap<>(row);
            view.put("rank", rank);
            if (rank <= RANKING_LIMIT) {
                top.add(view);
            }
            if (Boolean.TRUE.equals(row.get("isMe"))) {
                me = view;
            }
        }
        out.put("ranking", top);
        out.put("me", me);
        return out;
    }

    // ------------------------------------------------------------------ 装载与结算

    // 乳坊、鱼作棚、磨坊的旧工具保留在存档。换物与拆解仍可使用各自工具。
    private boolean craftableTool(ToolDef tool) {
        return tool != null && content.activeSkill(HomesteadTrade.sharedServiceSkill(tool.skill()));
    }

    private static final List<Integer> TOOL_DAYS = List.of(0, 2, 3, 5, 7, 10, 14, 19, 30);

    public record Project(String kind, String target, int tier, long startedAt, long finishAt) {}
    public record WorkCost(int tier, int days, long coins, List<ActionDef.ItemAmount> materials) {}

    /**
     * 服务类工作(换物/换钱/强化/分解/兑换/副本):与挂机动作共用唯一工作位。
     * 单件毫秒在开工时算一次(中途升级不影响本趟),每个自然时段为一次执行,由服务端时钟补算已完成执行次数;
     * 效率让单次执行额外获得若干份产出/奖励,不缩短工期也不增加执行次数;
     * summary 是整趟累计的回执摘要(分批结算只往上加,不重算);runs 是每一份份额的结果,按次展示。
     */
    public record ServiceJob(String id, String kind, String target, int qty, int done,
                             long perMs, long startedAt, long finishAt,
                             Map<String, Object> extra, Map<String, Object> summary,
                             List<ServiceRun> runs,
                             /** 已处理的时间段数(每段 perMs),与已完成执行次数 done 同口径 */
                             long processed,
                             /** 暂停时当前未完成时段已走的毫秒(0..perMs-1) */
                             long partialMs,
                             /** 开工/入队时冻结的效率加成(bp),旧存档缺省 null 时按首次读到此刻冻结 */
                             Integer effBp) {
        public ServiceJob {
            runs = runs == null ? List.of() : runs;
        }

        String swapTarget() {
            if (!HomesteadServiceTime.CONVERT.equals(kind) || extra == null) return null;
            return extra.get("targetItemCode") instanceof String code && !code.isBlank() ? code : null;
        }

        boolean tradeBatch() {
            return HomesteadServiceTime.TRADE.equals(kind) || swapTarget() != null;
        }

        int batchLimit() {
            if (tradeBatch()) return HomesteadTrade.MAX_QUANTITY;
            return HomesteadServiceTime.GEAR.equals(kind) && extra != null
                    && Boolean.TRUE.equals(extra.get("repeatable")) ? MAX_CRAFT_QTY : 0;
        }

        ServiceJob withQuantity(int amount) {
            return new ServiceJob(id, kind, target, amount, done, perMs, startedAt,
                    startedAt > 0 ? startedAt + perMs * amount : 0L, extra, summary, runs, processed, partialMs, effBp);
        }

        /** 旧构造兼容:未带冻结效率,首次读到此刻冻结 */
        ServiceJob(String id, String kind, String target, int qty, int done,
                   long perMs, long startedAt, long finishAt,
                   Map<String, Object> extra, Map<String, Object> summary,
                   List<ServiceRun> runs, long processed, long partialMs) {
            this(id, kind, target, qty, done, perMs, startedAt, finishAt, extra, summary, runs, processed, partialMs, null);
        }

        /** 旧存档/旧构造兼容:没有时段游标时按 0 迁入 */
        ServiceJob(String id, String kind, String target, int qty, int done,
                   long perMs, long startedAt, long finishAt,
                   Map<String, Object> extra, Map<String, Object> summary,
                   List<ServiceRun> runs) {
            this(id, kind, target, qty, done, perMs, startedAt, finishAt, extra, summary, runs, 0L, 0L, null);
        }

        ServiceJob(String id, String kind, String target, int qty, int done,
                   long perMs, long startedAt, long finishAt,
                   Map<String, Object> extra, Map<String, Object> summary) {
            this(id, kind, target, qty, done, perMs, startedAt, finishAt, extra, summary, List.of(), 0L, 0L, null);
        }

        ServiceJob advanced(int completed, Map<String, Object> merged, List<ServiceRun> allRuns) {
            return new ServiceJob(id, kind, target, qty, completed, perMs, startedAt, finishAt, extra, merged, allRuns,
                    processed, partialMs, effBp);
        }

        ServiceJob advancedState(int completed, long newProcessed, long newPartial,
                                 Map<String, Object> merged, List<ServiceRun> allRuns) {
            return new ServiceJob(id, kind, target, qty, completed, perMs, startedAt, finishAt, extra, merged, allRuns,
                    newProcessed, newPartial, effBp);
        }

        ServiceJob shiftedTimes(long shift, long newPartial) {
            return new ServiceJob(id, kind, target, qty, done, perMs, startedAt - shift, finishAt - shift,
                    extra, summary, runs, processed, newPartial, effBp);
        }

        ServiceJob withEffBp(int frozen) {
            return new ServiceJob(id, kind, target, qty, done, perMs, startedAt, finishAt, extra, summary, runs,
                    processed, partialMs, frozen);
        }
    }

    /**
     * 服务类工作的单次结果:no = 第几次(1 起),ok = 这一件成没成;
     * items = 这一件的产出,coins = 这一件的进账,from/to = 强化前后的级数。
     */
    public record ServiceRun(int no, boolean ok, Map<String, Long> items, long coins, Integer from, Integer to) {
        public ServiceRun {
            items = items == null ? Map.of() : items;
        }

        static ServiceRun of(int no, boolean ok, Map<String, Long> items) {
            return new ServiceRun(no, ok, items, 0, null, null);
        }
    }

    /** 最近一次完成的服务回执(前端弹结果后调 /service/ack 清空) */
    public record ServiceReceipt(String id, String kind, String target, int qty, int done,
                                 boolean stopped, String reason, long finishedAt,
                                 Map<String, Object> summary, List<ServiceRun> runs) {
        public ServiceReceipt {
            runs = runs == null ? List.of() : runs;
        }
    }

    /** service_job 列的 JSON 信封:在途工作 + 未确认的完成回执 */
    public record ServiceSlot(ServiceJob job, ServiceReceipt last) {}

    /**
     * 队列里的一格,三种活共用一条队列:挂机动作、战斗、服务(制造/强化/拆解/换物…)。
     * 动作任务是 action 非空 + 执行次数(0 = 不限,做到材料断掉为止);
     * 战斗任务 region 非空,按场结算,记打哪张图、单挑谁、难度、配装;
     * 服务任务 service 非空,按件结算,perMs 在入队时算一次。
     * 队头就是正在做的那件:动作任务靠 action_code 对齐,战斗按 nextAt 触发,服务任务由 service_job 跑运行态。
     * 被「立即执行」顶下去时，progressMs 保存半件进度或下一轮战斗的剩余等待。
     */
    public record FoodOrder(String item, List<HomesteadProductionCatalog.FoodStage> stages, int stage) {
        public FoodOrder { stages = List.copyOf(stages); }

        FoodOrder next() {
            return stage + 1 >= stages.size() ? null : new FoodOrder(item, stages, stage + 1);
        }
    }

    public record QueueJob(String action, int times, int done,
                           String region, String monster, String difficulty, Integer loadout,
                           Long progressMs, ServiceJob service, FoodOrder foodOrder, String entryId, Boolean paced, Long nextAt) {
        public QueueJob {
            // 旧存档没有标识时在首次读档补齐，advance 会把它和进度一同写回。
            if (entryId == null || entryId.isBlank()) entryId = UUID.randomUUID().toString();
        }

        public QueueJob(String action, int times, int done, String region, String monster, String difficulty, Integer loadout,
                        Long progressMs, ServiceJob service, FoodOrder foodOrder, String entryId, Boolean paced) {
            this(action, times, done, region, monster, difficulty, loadout, progressMs, service, foodOrder, entryId, paced, null);
        }

        /** 队头以绝对时间计时，退到队中只记剩余等待毫秒。 */
        QueueJob battleClock(Long at, Long wait) {
            return new QueueJob(action, times, done, region, monster, difficulty, loadout, wait, service, foodOrder, entryId, paced, at);
        }

        public QueueJob(String action, int times, int done, String region, String monster, String difficulty, Integer loadout,
                        Long progressMs, ServiceJob service, FoodOrder foodOrder, String entryId) {
            this(action, times, done, region, monster, difficulty, loadout, progressMs, service, foodOrder, entryId, true);
        }

        QueueJob(String action, int times, int done, String region, String monster, String difficulty, Integer loadout,
                 Long progressMs, ServiceJob service, FoodOrder foodOrder) {
            this(action, times, done, region, monster, difficulty, loadout, progressMs, service, foodOrder, null);
        }

        // 再点同一个动作，输入次数指从现在起还要做的次数，不能扣掉过去已完成的次数。
        QueueJob resumeAction(QueueJob request) {
            Integer outfit = request.loadout() == null ? loadout : request.loadout();
            return new QueueJob(action, times, done, region, monster, difficulty, outfit,
                    progressMs, service, foodOrder, entryId).withRemaining(request.times());
        }

        // 老工单的单件工期已冻结，只能减量。追加的货另开新单，按现行工期算。
        int batchLimit() {
            if (service == null) return 0;
            int max = service.batchLimit();
            return Boolean.TRUE.equals(paced) ? max : Math.min(max, service.qty());
        }

        QueueJob withRemaining(int remaining) {
            int limit = remaining == 0 ? 0 : Math.addExact(done, remaining);
            return new QueueJob(action, limit, done, region, monster, difficulty, loadout, progressMs,
                    service == null ? null : service.withQuantity(limit), foodOrder, entryId, paced, nextAt);
        }

        QueueJob(String action, int times, int done, String region, String monster, String difficulty, Integer loadout,
                 Long progressMs, ServiceJob service) {
            this(action, times, done, region, monster, difficulty, loadout, progressMs, service, null);
        }

        QueueJob(String action, int times, int done) {
            this(action, times, done, null, null, null, null, null, null);
        }

        QueueJob(String action, int times, int done,
                 String region, String monster, String difficulty, Integer loadout) {
            this(action, times, done, region, monster, difficulty, loadout, null, null);
        }

        static QueueJob service(ServiceJob job) {
            return new QueueJob(null, job.qty(), job.done(), null, null, null, null, null, job);
        }

        static QueueJob food(FoodOrder order, Integer loadout) {
            var stage = order.stages().get(order.stage());
            return new QueueJob(stage.action(), stage.runs(), 0, null, null, null, loadout, null, null, order);
        }

        QueueJob advanced(int completed) {
            return new QueueJob(action, times, done + completed, region, monster, difficulty, loadout, progressMs, service, foodOrder, entryId, paced, nextAt);
        }

        /** 顶下去时攒下的半件进度(毫秒);轮到它时从这里接着做 */
        long progress() {
            return progressMs == null ? 0L : Math.max(0L, progressMs);
        }

        QueueJob withProgress(Long progressMs) {
            return new QueueJob(action, times, done, region, monster, difficulty, loadout, progressMs, service, foodOrder, entryId);
        }

        QueueJob withService(ServiceJob job) {
            return new QueueJob(action, times, job.done(), region, monster, difficulty, loadout, progressMs, job, foodOrder, entryId, paced);
        }

        /** 战斗任务:region 有值就是打图(monster 空=整区,有值=单挑);工作任务的 region 为空 */
        boolean battle() {
            return region != null;
        }

        /** 服务任务(制造/强化/拆解/换物…):由 service 负载驱动,不占挂机动作位 */
        boolean isService() {
            return service != null;
        }

        /** 还差几次(0 = 不限) */
        long remaining() {
            return times <= 0 ? 0L : Math.max(0L, (long) times - done);
        }
    }

    /** 一次结算推进的结果(已应用件数 / 是否提前停 / 停因 / 本次摘要 / 本次逐件结果) */
    private record JobOutcome(int applied, boolean stopped, String reason, Map<String, Object> summary,
                              List<ServiceRun> runs) {
        JobOutcome(int applied, boolean stopped, String reason, Map<String, Object> summary) {
            this(applied, stopped, reason, summary, List.of());
        }
    }

    private static int gearBand(EquipmentDef def) {
        return HomesteadTier.equipmentBand(def == null ? 1 : def.requireLevel());
    }

    /** 宝石合成手艺:走「制造」线,只影响读条与经验 */
    private static final String GEM_CRAFT_SKILL = HomesteadStarRoutes.GEM_SKILL;

    private static int gemRequireLevel(GemDef gem) {
        return gem.tier() == 1 ? 1 : (gem.tier() - 1) * 25;
    }

    private int detectLegacyGemTier(Profile profile) {
        int tier = 0;
        var owned = qtyMap(profile.items);
        for (HomesteadGear row : profile.gear) {
            heldGems(row).forEach((code, qty) -> owned.merge(code, qty, Long::sum));
        }
        for (GemDef gem : content.gems()) {
            if (owned.getOrDefault(gem.code(), 0L) > 0) tier = Math.max(tier, gem.tier());
        }
        ServiceReceipt history = profile.serviceSlot == null ? null : profile.serviceSlot.last();
        GemDef previous = history == null || history.done() < 1 ? null : content.gem(history.target());
        if (previous != null) tier = Math.max(tier, previous.tier());
        return tier;
    }

    private HomesteadServiceFind.Recipe gemCraftCost(Profile profile, GemDef gem, String skill) {
        if (!GEM_CRAFT_SKILL.equals(skill)) {
            return craftSaving(profile, skill, gem.craft().coins(), gemMaterials(gem));
        }
        var materials = discountedGemMaterials(gem, serviceBonus(profile, skill).saveBp());
        return new HomesteadServiceFind.Recipe(gem.craft().coins(), currentIngredients(profile, materials));
    }

    private static List<ActionDef.ItemAmount> discountedGemMaterials(GemDef gem, int saveBp) {
        List<ActionDef.ItemAmount> materials = new ArrayList<>();
        for (ActionDef.ItemAmount row : gem.craft().materials()) {
            long qty = row.item().startsWith(HomesteadConst.ESSENCE_PREFIX)
                    ? row.qty() : row.qty() - row.qty() * saveBp / HomesteadConst.BP_BASE;
            materials.add(ActionDef.ItemAmount.of(row.item(), qty));
        }
        for (GemDef.GemAmount input : gem.craft().gems()) {
            materials.add(ActionDef.ItemAmount.of(input.code(), input.qty()));
        }
        return materials;
    }

    private int maxCraftBatch(Map<String, Long> stock, List<ActionDef.ItemAmount> materials, long affordable) {
        int lo = 0;
        int hi = (int) Math.min(affordable, MAX_CRAFT_QTY);
        while (lo < hi) {
            int units = (lo + hi + 1) / 2;
            var cost = currentIngredients(stock, materials, units);
            if (cost.stream().allMatch(row -> stock.getOrDefault(row.item(), 0L) >= row.qty())) lo = units;
            else hi = units - 1;
        }
        return lo;
    }

    /** 宝石阶(1–4)映射到 GEAR 工艺档 1/3/5/7(10/20/40/75 秒) */
    private static int gemBand(GemDef gem) {
        return Math.clamp(2 * gem.tier() - 1, 1, 9);
    }

    /** 宝石槽数:行囊件与任务件不吃宝石,一律 0 */
    private int gemSlots(EquipmentDef def) {
        if (def == null || isCarryGear(def) || HomesteadConst.SOURCE_TASK.equals(def.source())) {
            return 0;
        }
        return HomesteadGems.slots(HomesteadTier.of(def.requireLevel()));
    }

    /** 宝石配方总料(常规素材 + 低阶宝石,后者同样按物品扣) */
    private static List<ActionDef.ItemAmount> gemMaterials(GemDef gem) {
        List<ActionDef.ItemAmount> out = new ArrayList<>(gem.craft().materials());
        for (GemDef.GemAmount input : gem.craft().gems()) {
            out.add(ActionDef.ItemAmount.of(input.code(), Math.max(1L, input.qty())));
        }
        return out;
    }

    /** 这件装备上镶着的宝石(离手退回背包用;不按当前槽位裁剪,免得档位变化丢石头) */
    private Map<String, Long> heldGems(HomesteadGear row) {
        Map<String, Long> out = new LinkedHashMap<>();
        if (row == null || row.getGems() == null || row.getGems().isBlank()) {
            return out;
        }
        for (String code : row.getGems().split(",", -1)) {
            if (code != null && !code.isBlank()) {
                out.merge(code.trim(), 1L, Long::sum);
            }
        }
        return out;
    }

    /** 装备离手(传承喂料 / 升品 / 分解 / 卖出)时宝石退回背包,避免玩家误丢 */
    private void returnGems(Profile profile, HomesteadGear row) {
        Map<String, Long> back = heldGems(row);
        if (!back.isEmpty()) {
            applyItems(profile, back, Map.of());
        }
    }

    private static int craftDays(int band) {
        return switch (band) { case 5 -> 3; case 7 -> 7; case 9 -> 14; default -> 0; };
    }

    private static int nextBand(int band) {
        return switch (band) { case 1 -> 3; case 3 -> 5; case 5 -> 7; case 7 -> 9; default -> 0; };
    }

    private static String workshopOf(String skill) {
        return switch (skill) { case "CRAFT" -> "WORKSHOP"; case "SEWING" -> "DYE_WORKS";
            case "ALCHEMY" -> "ALCHEMY_LAB"; case "SMITH" -> "SMITHY";
            default -> throw new IllegalArgumentException("Unknown workshop " + skill); };
    }

    private static int workshopLevel(int tier) {
        return tier >= 7 ? tier - 1 : tier >= 4 ? 4 : 0;
    }

    /** 各阶平均采集量(与内容区间中位一致),研习/升品素材按此放大 */
    private static final double[] GEAR_MEAN = {0, 2, 2.5, 3.5, 4, 5, 5.5, 7, 8, 9.5};
    /** 升级素材在按时间折算之上再乘的重量(拍板值 5) */
    private static final long GEAR_MAT_MULT = 5;
    /** 金币成本 = 素材价值 × 该系数 */
    private static final double GEAR_COIN_K = 0.6;

    private static WorkCost researchCost(int tier) {
        return switch (tier) {
            // 研习首档三天，后续随装备档位延长，与日常工作和场地建设并行。
            case 3 -> new WorkCost(3, 3, 60000, List.of(ActionDef.ItemAmount.of("WOOD_PLANK", 200),
                    ActionDef.ItemAmount.of("IRON_INGOT", 120), ActionDef.ItemAmount.of("STEEL_INGOT", 40)));
            case 5 -> new WorkCost(5, 24, 400000, List.of(ActionDef.ItemAmount.of("TIMBER_TRUSS", 40),
                    ActionDef.ItemAmount.of("IRON_BRACKET", 36), ActionDef.ItemAmount.of("STEEL_INGOT", 80),
                    ActionDef.ItemAmount.of("AGATE", 4)));
            case 7 -> new WorkCost(7, 48, 1600000, List.of(ActionDef.ItemAmount.of("TIMBER_TRUSS", 100),
                    ActionDef.ItemAmount.of("IRON_BRACKET", 90), ActionDef.ItemAmount.of("DARK_IRON", 40),
                    ActionDef.ItemAmount.of("AGATE", 8)));
            case 9 -> new WorkCost(9, 96, 5000000, List.of(ActionDef.ItemAmount.of("TIMBER_TRUSS", 200),
                    ActionDef.ItemAmount.of("IRON_BRACKET", 180), ActionDef.ItemAmount.of("DARK_IRON", 100),
                    ActionDef.ItemAmount.of("AGATE", 16), ActionDef.ItemAmount.of("STAR_DUST", 4)));
            default -> throw new IllegalArgumentException("Unknown research tier " + tier);
        };
    }

    /**
     * 研习/升品的普通素材按「物品所在阶的平均采集量 ×5」放大，稀有物已经按采集工时定量,金币取素材价值的 0.6 倍
     * (与 scripts/homestead-rebalance.mjs 的成本口径一致,避免旧金币表在陡增价阶下失效)。
     */
    private WorkCost gearCost(int tier, int days, List<ActionDef.ItemAmount> rawMaterials) {
        List<ActionDef.ItemAmount> materials = new ArrayList<>(rawMaterials.size());
        long value = 0;
        for (ActionDef.ItemAmount one : rawMaterials) {
            int own = content.tierOfItem(one.item());
            int scaleTier = own > 0 ? Math.min(own, GEAR_MEAN.length - 1) : Math.max(1, Math.min(tier, GEAR_MEAN.length - 1));
            long qty = ItemDef.CAT_RARE.equals(content.item(one.item()).category()) ? one.qty()
                    : Math.max(1, Math.round(one.qty() * GEAR_MEAN[scaleTier] * GEAR_MAT_MULT));
            materials.add(ActionDef.ItemAmount.of(one.item(), qty));
            value += content.sellPrice(one.item()) * qty;
        }
        return new WorkCost(tier, days, Math.max(1, Math.round(value * GEAR_COIN_K)), materials);
    }

    private WorkCost researchGearCost(int tier) {
        WorkCost raw = researchCost(tier);
        return gearCost(tier, raw.days(), raw.materials());
    }

    private WorkCost ascendCost(EquipmentDef def, int quality) {
        WorkCost original = ascendCost(HomesteadTier.of(def.requireLevel()), quality);
        if (!HomesteadConst.SOURCE_TASK.equals(def.source())) return original;
        var materials = new ArrayList<>(original.materials());
        materials.add(ActionDef.ItemAmount.of(QuestDef.TASK_CRYSTAL, quality * 2));
        return new WorkCost(original.tier(), original.days(), original.coins() * 3 / 4, materials);
    }

    private static final List<Integer> ASCEND_DAYS = List.of(0, 3, 10, 28);

    private WorkCost ascendCost(int gearTier, int quality) {
        int tier = Math.max(gearTier, List.of(0, 2, 7, 9).get(quality));
        var materials = new ArrayList<ActionDef.ItemAmount>();
        materials.add(ActionDef.ItemAmount.of("WHETSTONE", List.of(0, 6, 18, 60).get(quality)));
        if (quality >= 2) materials.add(ActionDef.ItemAmount.of("IRON_BRACKET", quality == 2 ? 4 : 12));
        if (tier >= 7) materials.add(ActionDef.ItemAmount.of("AGATE", tier == 7 ? 1 : 2));
        if (tier == 9) materials.add(ActionDef.ItemAmount.of("STAR_DUST", 1));
        return gearCost(Math.max(tier, quality), ASCEND_DAYS.get(quality), materials);
    }

    @Transactional
    public Map<String, Object> researchGear(Long userId, Long familyId, int expectedTier, String opId) {
        Profile profile = load(userId, familyId);
        var settle = advance(profile, familyId);
        int tier = nextBand(profile.player.getGearCraftTier());
        if (tier != 0 && tier == expectedTier && !pending(profile, "RESEARCH", "GEAR")) {
            WorkCost cost = researchGearCost(tier);
            var need = checkCost(profile, cost.coins(), cost.materials());
            if (allowOp(userId, opId)) {
                applyItems(profile, Map.of(), need);
                profile.player.setCoins(profile.player.getCoins() - cost.coins());
                startProject(profile, "RESEARCH", "GEAR", tier, cost.days());
                playerMapper.updateProgress(profile.player);
            }
        }
        return snapshot(profile, settle);
    }

    private boolean pending(Profile profile, String kind, String target) {
        return profile.projects.stream().anyMatch(project -> project.kind().equals(kind) && project.target().equals(target));
    }

    private void saveProjects(Profile profile) {
        profile.player.setWorkshopProjects(profile.projects.isEmpty() ? null : objectMapper.writeValueAsString(profile.projects));
    }

    private void startProject(Profile profile, String kind, String target, int tier, int days) {
        long start = toMillis(profile.player.getLastSettleAt());
        var project = new Project(kind, target, tier, start, start + Duration.ofDays(days).toMillis());
        if (days == 0) completeProject(profile, project);
        else {
            profile.projects.add(project);
            saveProjects(profile);
        }
    }

    private int serviceHandBonus(Profile profile) {
        // 副手工具也是装备:穿在副手格上、副手没被武器占住才算
        if (offHandOccupied(profile)
                || !HomesteadWorkHand.OFF_SERVICE.name().equals(wornToolCode(profile, HomesteadHands.OFF))) {
            return 0;
        }
        return HomesteadWorkHand.OFF_SERVICE.perRankBp * workRank(profile, HomesteadWorkHand.OFF_SERVICE);
    }

    /**
     * 服务技能的整套加成:主手工具 + 装备/套装 + 场地 + buff。
     * 副手单独走 {@link #serviceHandBonus} 的档位口径,不在这里重复计。
     */
    private HomesteadBonus.Bonus serviceBonus(Profile profile, String skillCode) {
        if (skillCode == null) {
            return HomesteadBonus.NONE;
        }
        return serviceBonus(profile, skillCode, System.currentTimeMillis());
    }

    private ToolDef serviceTool(Profile profile, String skillCode) {
        ToolDef def = content.tool(wornToolCode(profile, HomesteadHands.MAIN));
        return def != null && HomesteadTrade.sharedServiceSkill(skillCode).equals(HomesteadTrade.sharedServiceSkill(def.skill()))
                ? def : null;
    }

    private HomesteadBonus.Bonus serviceToolEffects(Profile profile, String skillCode, ToolDef def) {
        if (def == null) return HomesteadBonus.NONE;
        HomesteadTool tool = toolRow(profile, def.code());
        if (tool == null) return HomesteadBonus.NONE;
        return HomesteadBonus.craftEffects(decodeCraftSpec(tool.getCraftSpec()), skillCode, skillKind(skillCode))
                .plus(crownToolBonus(profile, def));
    }

    private HomesteadBonus.Bonus serviceBonus(Profile profile, String skillCode, long now) {
        String skill = HomesteadTrade.sharedServiceSkill(skillCode);
        ToolDef def = serviceTool(profile, skillCode);
        // 场地按原始技能码精确命中（换物/换钱共享进度但各有专属场地）
        HomesteadBonus.Bonus base = HomesteadBonus.resolveForSkill(content, skillCode, def,
                def == null ? 0 : toolTier(profile, def.code()), def == null ? 0 : toolEnhance(profile, def.code()),
                wornList(profile), buildingLevels(profile), crownedSets(profile)).plus(serviceToolEffects(profile, skillCode, def));
        return HomesteadBonus.withBuffs(base, skill, skillKind(skill), activeBuffSpans(profile, now), now);
    }

    // ---------------------------------------------------------------- 服务工作位

    /** 回执摘要里按「物品 → 件数」累加的键 */
    private static final Set<String> SUMMARY_COUNTS = Set.of("gained", "consumed", "finds");
    /** 回执摘要里按数值累加的键 */
    private static final Set<String> SUMMARY_SUMS = Set.of("coins", "spentCoins", "xp", "successes", "failed",
            "hits", "misses", "returned", "attempts", "tokens");

    /** 服务种类 → 参与的技能(兑换类无技能,返回 null) */
    private static String serviceSkill(String kind) {
        return switch (kind) {
            case HomesteadServiceTime.CONVERT, HomesteadServiceTime.TRADE -> HomesteadTrade.TRADE;
            case HomesteadServiceTime.ENHANCE, HomesteadServiceTime.SALVAGE -> HomesteadTrade.ENHANCE;
            default -> null;
        };
    }

    /** 某门服务在当前等级/副手/工具/装备/场地/buff 加成下的单件毫秒(开工时算一次写进任务) */
    private long serviceMs(Profile profile, String kind, int tier) {
        String skill = serviceSkill(kind);
        int level = skill == null ? 1 : skillOf(profile, skill).getLevel();
        int bonus = serviceHandBonus(profile);
        if (skill != null) {
            bonus += serviceBonus(profile, skill).speedBp();
        }
        return HomesteadServiceTime.perMs(kind, tier, level, bonus);
    }

    /**
     * 制造类(工具升阶/装备打造/副手工具)的单件工期:基准表只吃主手工具、装备、场地与 buff 的速度加成;
     * 手艺等级用于解锁与制造选项,不再缩短读条。
     *
     * @param gate 动作门槛等级(工具按目标阶、装备按工艺档、副手按副手档位)
     */
    private long craftPerMs(Profile profile, String kind, int tier, int gate, String skill) {
        int level = skill == null ? 1 : skillOf(profile, skill).getLevel();
        int bonus = skill == null ? 0 : serviceBonus(profile, skill).speedBp();
        return craftMsAt(kind, tier, gate, level, bonus);
    }

    /** 已算好等级与加成的制造工期(工期表一次算很多档,避免每档重算一遍加成) */
    private static long craftMsAt(String kind, int tier, int gate, int level, int bonus) {
        long base = HomesteadServiceTime.craftMs(kind, tier);
        if (base <= 0L) {
            return 1L;
        }
        return HomesteadEngine.msPerItem(base, Math.max(1, level), bonus, Math.max(1, gate), false);
    }

    /** 制造单件工期表(按手艺 × 类别),下发前端给工坊卡片显示真实读条时长 */
    private Map<String, Object> craftTimesView(Profile profile) {
        java.util.Set<String> skills = new java.util.LinkedHashSet<>();
        skills.add(GEM_CRAFT_SKILL);
        content.tools().forEach(def -> {
            if (def.craftSkill() != null && !def.craftSkill().isBlank()) skills.add(def.craftSkill());
        });
        content.equipment().forEach(def -> {
            if (def.craftSkill() != null && !def.craftSkill().isBlank()) skills.add(def.craftSkill());
        });
        for (HomesteadWorkHand hand : HomesteadWorkHand.values()) {
            skills.add(hand.trade);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        for (String skill : skills) {
            int level = skillOf(profile, skill).getLevel();
            int bonus = serviceBonus(profile, skill).speedBp();
            Map<String, Object> row = new LinkedHashMap<>();
            List<Long> tools = new ArrayList<>(HomesteadTier.LEVELS.size());
            for (int tier = 1; tier <= HomesteadTier.LEVELS.size(); tier++) {
                tools.add(craftMsAt(HomesteadServiceTime.TOOL, tier, HomesteadTier.LEVELS.get(tier - 1),
                        level, bonus));
            }
            row.put(HomesteadServiceTime.TOOL, tools);
            // 装备按工艺档 1/3/5/7/9,表按档位下标对齐(其它下标留最近的档,前端只取 band − 1)
            List<Long> gear = new ArrayList<>(java.util.Collections.nCopies(HomesteadTier.LEVELS.size(), 0L));
            for (int index = 0; index < HomesteadTier.LEVELS.size(); index++) {
                int band = HomesteadTier.equipmentBand(HomesteadTier.LEVELS.get(index));
                gear.set(band - 1, craftMsAt(HomesteadServiceTime.GEAR, band,
                        HomesteadTier.LEVELS.get(band - 1), level, bonus));
            }
            for (int index = 0; index < gear.size(); index++) {
                if (gear.get(index) == 0L) gear.set(index, gear.get(Math.max(0, index - 1)));
            }
            row.put(HomesteadServiceTime.GEAR, gear);
            List<Long> hands = new ArrayList<>(HomesteadWorkHand.LEVELS.size());
            for (int rank = 0; rank < HomesteadWorkHand.LEVELS.size(); rank++) {
                hands.add(craftMsAt(HomesteadServiceTime.HAND, rank + 1,
                        HomesteadWorkHand.LEVELS.get(rank), level, bonus));
            }
            row.put(HomesteadServiceTime.HAND, hands);
            out.put(skill, row);
        }
        return out;
    }

    /**
     * 服务开工:制造/强化/拆解/换物… 也是队列里的一格。
     * queued=false 是「立即执行」——插到队头,原来在做的活带进度退回队列,不丢;队满就挤掉队尾那件腾位;
     * queued=true 是「加入队列」——排到队尾,不影响正在做的活,队满不排。
     * 单件毫秒在入队时算一次(排队期间升级工具不会改变这一趟的节奏)。
     */
    private ServiceJob submitService(Profile profile, String kind, String target, int qty,
                                     long perMs, Map<String, Object> extra, boolean queued) {
        int amount = Math.max(1, qty);
        long unit = Math.max(1L, perMs);
        ServiceJob spec = new ServiceJob(UUID.randomUUID().toString(), kind, target, amount, 0,
                unit, 0L, 0L, extra, new LinkedHashMap<>(), List.of(), 0L, 0L,
                frozenServiceEffBp(profile, kind));
        QueueJob item = QueueJob.service(spec);
        ServiceJob running = profile.serviceSlot == null ? null : profile.serviceSlot.job();
        if (sameServiceOrder(running, spec)) {
            // 同一件正在做:不重置进度
            return running;
        }
        int existing = findQueueJob(profile, item);
        if (existing >= 0) {
            // 同一件已经排在队里:不重复排,也不动它攒下的进度
            return profile.queue.get(existing).service();
        }
        if (profile.queue.size() >= profile.queueSlots) {
            if (queued) {
                throw new BizException(ResultCode.BAD_REQUEST, "队列已经排满,先收工或扩容队列");
            }
            // 「立即执行」不因队满被拦:挤掉队尾那件给这件腾位
            dropTailForFront(profile);
        }
        if (queued) {
            profile.queue.add(item);
            ensureQueueRunning(profile);
        } else {
            captureRunningHead(profile, Instant.now().toEpochMilli());
            profile.queue.add(0, item);
            startQueueHead(profile);
        }
        saveQueue(profile);
        playerMapper.updateProgress(profile.player);
        return spec;
    }

    private static boolean sameServiceOrder(ServiceJob left, ServiceJob right) {
        if (left == null || right == null || !left.kind().equals(right.kind()) || !left.target().equals(right.target())) {
            return false;
        }
        // 可重复的交易和打造每次明确提交的批次均需单独入队。
        // 请求重试由 allowOp 的操作号去重，不按物料吞掉有效订单。
        if (left.batchLimit() > 0 || right.batchLimit() > 0) return false;
        if (!HomesteadServiceTime.GEAR.equals(left.kind())) return true;
        Map<String, Object> l = left.extra() == null ? Map.of() : left.extra();
        Map<String, Object> r = right.extra() == null ? Map.of() : right.extra();
        return java.util.Objects.equals(l.get("craftChoices"), r.get("craftChoices"))
                && java.util.Objects.equals(l.get("mergeIds"), r.get("mergeIds"))
                && java.util.Objects.equals(l.get("useFind"), r.get("useFind"))
                && java.util.Objects.equals(l.get("feedIds"), r.get("feedIds"));
    }

    private void saveServiceSlot(Profile profile) {
        ServiceSlot slot = profile.serviceSlot;
        boolean empty = slot == null || (slot.job() == null && slot.last() == null);
        profile.player.setServiceJob(empty ? null : objectMapper.writeValueAsString(slot));
    }

    /** 逐件扣费前的非抛错检查:铜板/材料差什么就返回对应停因 */
    private String serviceShortfall(Profile profile, long coins, List<ActionDef.ItemAmount> materials) {
        if (nz(profile.player.getCoins()) < coins) {
            return "COINS";
        }
        Map<String, Long> stock = qtyMap(profile.items);
        Map<String, Long> need = new HashMap<>();
        for (ActionDef.ItemAmount material : materials) {
            long required = need.merge(material.item(), material.qty(), Long::sum);
            if (stock.getOrDefault(material.item(), 0L) < required) {
                return "MATERIALS";
            }
        }
        return null;
    }

    /** 同一件东西正在读条或已经排在队里:重复点开工不再重复排,也不重置进度 */
    private boolean serviceBusy(Profile profile, String kind, String target) {
        ServiceJob job = profile.serviceSlot == null ? null : profile.serviceSlot.job();
        if (job != null && kind.equals(job.kind()) && target.equals(job.target())) {
            return true;
        }
        return profile.queue.stream().anyMatch(one -> one.isService()
                && kind.equals(one.service().kind()) && target.equals(one.service().target()));
    }

    /**
     * 单件制造配方:勾了「用发现的部件替换辅料」且手上正好有这一档部件时换成替换配方,
     * 部件用完就退回原配方(不再整趟中断)。
     */
    private HomesteadServiceFind.Recipe craftUnitCost(Profile profile, String skill, long coins,
                                                      List<ActionDef.ItemAmount> materials,
                                                      boolean useFind, HomesteadServiceFind find, int tier) {
        HomesteadServiceFind.Recipe base = new HomesteadServiceFind.Recipe(coins, materials);
        if (useFind) {
            var alternate = find.recipe(content, tier, coins, materials);
            if (alternate != null && itemQty(profile, find.code(tier)) > 0) {
                base = alternate;
            }
        }
        return craftSaving(profile, skill, base.coins(), base.materials());
    }

    /** 制作技能的节约加成:与强化同一口径,铜板与每种材料按基点打折(向下取整) */
    private HomesteadServiceFind.Recipe craftSaving(Profile profile, String skill, long coins,
                                                    List<ActionDef.ItemAmount> materials) {
        int saveBp = skill == null ? 0 : serviceBonus(profile, skill).saveBp();
        if (saveBp <= 0) {
            return new HomesteadServiceFind.Recipe(coins, materials);
        }
        long saved = coins * (HomesteadConst.BP_BASE - saveBp) / HomesteadConst.BP_BASE;
        List<ActionDef.ItemAmount> mats = new ArrayList<>(materials.size());
        for (ActionDef.ItemAmount m : materials) {
            long qty = m.qty() - m.qty() * saveBp / HomesteadConst.BP_BASE;
            mats.add(ActionDef.ItemAmount.of(m.item(), Math.max(0L, qty)));
        }
        return new HomesteadServiceFind.Recipe(saved, mats);
    }

    /** 一次开工最多排多少件(防止客户端传个天文数字把回执/循环撑爆) */
    private static final int MAX_CRAFT_QTY = 999;

    /** 传承:四阶起高阶打造要吃同部位上一档的打造装(与宝石开槽同一道门槛) */
    private static final int FEED_MIN_TIER = 4;
    /** 传承继承强化:floor(输入强化 × 70%) */
    private static final int FEED_INHERIT_BP = 7000;

    private static void addSummaryNumber(Map<String, Object> summary, String key, long value) {
        if (value == 0) {
            return;
        }
        summary.merge(key, value, (left, right) -> asLong(left) + asLong(right));
    }

    private static void addSummaryCounts(Map<String, Object> summary, String key, Map<String, Long> delta) {
        if (delta == null || delta.isEmpty()) {
            return;
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> target = (Map<String, Object>) summary.computeIfAbsent(key, k -> new LinkedHashMap<String, Object>());
        delta.forEach((code, qty) -> {
            if (code != null && qty != null && qty > 0) {
                target.merge(code, qty, (left, right) -> asLong(left) + asLong(right));
            }
        });
    }

    /** 分批结算累计回执:物品/发现按件数加,数值项相加,其余覆盖 */
    @SuppressWarnings("unchecked")
    private static void mergeServiceSummary(Map<String, Object> into, Map<String, Object> delta) {
        if (delta == null) {
            return;
        }
        delta.forEach((key, value) -> {
            if (value == null) {
                return;
            }
            if (SUMMARY_COUNTS.contains(key) && value instanceof Map<?, ?> counts) {
                Map<String, Object> target = (Map<String, Object>) into.computeIfAbsent(key, k -> new LinkedHashMap<String, Object>());
                counts.forEach((code, qty) -> target.merge(String.valueOf(code), qty, (left, right) -> asLong(left) + asLong(right)));
            } else if (SUMMARY_SUMS.contains(key) && value instanceof Number number) {
                into.merge(key, number.longValue(), (left, right) -> asLong(left) + asLong(right));
            } else {
                into.put(key, value);
            }
        });
    }

    private int workRank(Profile profile, HomesteadWorkHand def) {
        var row = def == null ? null : toolRow(profile, def.name());
        return row == null ? 0 : Math.clamp(nzInt(row.getTier()), 0, HomesteadWorkHand.LEVELS.size());
    }

    private Map<String, Object> craftWorkHand(Profile profile, HomesteadEngine.SettleResult settle,
                                              HomesteadWorkHand def, Integer expectedTier, boolean queued, String opId) {
        int rank = workRank(profile, def);
        if ((expectedTier != null && expectedTier != rank) || pending(profile, "TOOL", def.name())) return snapshot(profile, settle);
        if (serviceBusy(profile, HomesteadServiceTime.HAND, def.name())) return snapshot(profile, settle);
        if (rank == HomesteadWorkHand.LEVELS.size()) throw new BizException(ResultCode.BAD_REQUEST, "这件副手工具已经满阶");
        int level = HomesteadWorkHand.LEVELS.get(rank);
        requireSkillLevel(profile, def.trade, level, "制作这件副手工具");
        if (buildingLevel(profile, workshopOf(def.trade)) < workshopLevel(HomesteadTier.of(level))) {
            throw new BizException(ResultCode.BAD_REQUEST, "先升级制作这件副手工具的工坊");
        }
        if (allowOp(profile.player.getUserId(), opId)) {
            var step = def.cost(content, rank);
            var cost = craftSaving(profile, def.trade, step.coins(), step.materials());
            checkCost(profile, cost.coins(), cost.materials());
            submitService(profile, HomesteadServiceTime.HAND, def.name(), 1,
                    craftPerMs(profile, HomesteadServiceTime.HAND, rank + 1, level, def.trade), Map.of(), queued);
        }
        return snapshot(profile, settle);
    }

    private List<Map<String, Object>> workHandViews(Profile profile) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (var def : HomesteadWorkHand.values()) {
            int rank = workRank(profile, def);
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("code", def.name());
            view.put("trade", def.trade);
            view.put("rank", rank);
            view.put("bonusBp", rank * def.perRankBp);
            // 副手工具也是装备:穿在 OFF_HAND 格才算生效
            view.put("wornSlot", toolWornSlot(profile, def.name()));
            if (rank < HomesteadWorkHand.LEVELS.size()) {
                view.put("nextBonusBp", (rank + 1) * def.perRankBp);
                int level = HomesteadWorkHand.LEVELS.get(rank);
                int required = workshopLevel(HomesteadTier.of(level));
                String workshop = workshopOf(def.trade);
                var step = def.cost(content, rank);
                var cost = craftSaving(profile, def.trade, step.coins(), step.materials());
                view.put("level", level);
                view.put("workshop", workshop);
                view.put("workshopLevel", required);
                view.put("days", HomesteadWorkHand.DAYS.get(rank));
                view.put("perMs", craftPerMs(profile, HomesteadServiceTime.HAND, rank + 1, level, def.trade));
                view.put("materials", amountViews(cost.materials()));
                view.put("coins", cost.coins());
                view.put("ready", skillOf(profile, def.trade).getLevel() >= level && buildingLevel(profile, workshop) >= required
                        && nz(profile.player.getCoins()) >= cost.coins()
                        && cost.materials().stream().allMatch(mat -> itemQty(profile, mat.item()) >= mat.qty()));
                profile.projects.stream().filter(p -> "TOOL".equals(p.kind()) && def.name().equals(p.target()))
                        .findFirst().ifPresent(p -> view.put("finishAt", p.finishAt()));
            }
            rows.add(view);
        }
        return rows;
    }

    private void completeProject(Profile profile, Project project) {
        Long userId = profile.player.getUserId();
        switch (project.kind()) {
            case "TOOL" -> {
                HomesteadTool tool = toolRow(profile, project.target());
                tool.setTier(project.tier());
                toolMapper.updateById(tool);
            }
            case "RESEARCH" -> profile.player.setGearCraftTier(project.tier());
            case "CRAFT" -> insertGear(profile, userId, new HomesteadLoot.Instance(project.target(), HomesteadConst.QUALITY_COMMON, ""));
            case "ASCEND" -> {
                HomesteadGear base = gearById(profile, Long.valueOf(project.target()));
                // 旧档中的基底可能已被排队分解或传承消耗。到期清掉该项目，保留其余结算。
                if (base == null) return;
                String quality = content.rarities().get(project.tier()).code();
                base.setQuality(quality);
                EquipmentDef def = requireGearDef(base);
                if (isCarryGear(def)) {
                    base.setAffixes("");
                } else {
                    int seq = nzInt(base.getRerollSeq());
                    long roll = HomesteadLoot.base(userId, "ASCEND:" + base.getId(), seq);
                    base.setAffixes(HomesteadLoot.formatAffixes(HomesteadLoot.affixes(content, quality, roll, def.attackType() != null)));
                    base.setRerollSeq(seq + 1);
                }
                gearMapper.updateById(base);
            }
            default -> throw new IllegalStateException("Unknown workshop project " + project.kind());
        }
    }

    private static final class Profile {
        HomesteadPlayer player;
        HomesteadCampaign campaign;
        /** 服务工作位(与 actionCode 互斥)与最近一次完成回执 */
        ServiceSlot serviceSlot;
        /** 技能动作队列(队头即当前动作;times=0 不限次数)与格数(含队头) */
        List<QueueJob> queue = new ArrayList<>();
        int queueSlots = HomesteadConst.QUEUE_SLOTS_INITIAL;
        /** 同一请求中的离线分段、交接和立即开战共享次数与耗时上限。 */
        int queueBattles;
        long battleStartedNs;
        long battleBacklogAt;
        /** 主动战斗技能:各流派技能栏顺序、等级与熟练度 */
        HomesteadCombatBook combatBook = HomesteadCombatBook.empty();
        HomesteadProfessions professions;
        /** 正在拼的对局日志(副本十五波或挂机一场);结算完落 battle_log 供前端回放 */
        Map<String, Object> battle;
        List<Map<String, Object>> battleWaves;
        final Map<String, Long> foodUsed = new LinkedHashMap<>();
        final Map<String, Long> workFinds = new LinkedHashMap<>();
        /** 本次请求各工作段实际产出的物品，随快照返回一次。不能用背包差额，后一段可能已消耗前一段的产物。 */
        final Map<String, Long> workGains = new LinkedHashMap<>();
        /** 本次议价到账，不混入其他交易，也不使用可能重放的累计回执。 */
        long workCoins;
        List<Project> projects = new ArrayList<>();
        List<HomesteadSkill> skills;
        List<HomesteadItem> items;
        List<HomesteadTool> tools;
        List<HomesteadGear> gear;
        List<HomesteadWear> wear;
        List<HomesteadBuilding> buildings;
        List<HomesteadBuff> buffs;
        List<HomesteadLoadout> loadouts;
        /** 随身格(按袋与格位排序;一格一种) */
        List<HomesteadCarry> carry;
        // 背包同种物品已满时保留超出格位的余量；只有 carry 中的物品参与展示和结算。
        final List<HomesteadCarry> pendingCarryReturn = new ArrayList<>();
        /** 任务列表(每 8 小时补一条,满容量不再补;领取/放弃/删除即移出) */
        List<HomesteadQuestState> quests;
        /** 任务元数据(屏蔽槽/访客赠礼);一人一行 */
        HomesteadQuestMeta questMeta;
        Map<String, Integer> upgrades = new LinkedHashMap<>();
        /** 屏蔽槽前 9 格选中的技能码(空串表示未选,与槽位一一对应) */
        List<String> blockSkills = new ArrayList<>();
        /** 第 10 格讨伐屏蔽开关(解锁 COMBAT_BLOCK 后生效) */
        boolean blockCombat;
        boolean trailChanged;
        HomesteadCampaign.TrailUse waveSupply;
        /** 兑换所本周限购(条目编码 → 行) */
        final Map<String, HomesteadQuestExchange> exchanges = new LinkedHashMap<>();
        /** 本次请求领取的任务回执(前端据此弹奖励) */
        Map<String, Object> lastQuestClaim;
        /** 本次请求自动续用消耗的份数(FOOD/DRINK → 份数),用于结算摘要 */
        final Map<String, Integer> autoCarryUsed = new LinkedHashMap<>();
        /** 本次开战自动喝掉的随身品(DRINK 份数 / item / bp),只随开工回执下发 */
        final Map<String, Object> battleCarry = new LinkedHashMap<>();
        /** 最近若干趟探险(含在途那一趟) */
        List<HomesteadExpedition> trips;
        /** 已雇佣的学徒(一门技能最多一行) */
        List<HomesteadApprentice> apprentices;
        /** 学徒全局数据(流水线等级与保存的流水线) */
        HomesteadApprenticeMeta apprenticeMeta;
        /** 本周技能周常(19 门各一行;只装当前 ISO 周) */
        List<HomesteadWeekly> weekly;
        /** 稀有硬保底计数(物品编码 → 行;没有行等价于 0 次) */
        final Map<String, HomesteadRareStat> rareStats = new LinkedHashMap<>();
        /** 强化掷点序号(ownerType:ownerId → 行;没有行等价于 0 次) */
        final Map<String, HomesteadEnhanceStat> enhanceStats = new LinkedHashMap<>();
        /** 本次请求新结算完的探险(前端据此弹「探险手记」) */
        final List<HomesteadExpedition> settledTrips = new ArrayList<>();
        /** 本次请求兑换开出的东西(前端据此弹开箱结果) */
        Map<String, Object> lastExchange;
    }

    /** 锁行装载;首次访问建号并补齐技能/工具/12 格穿戴/场地(内容扩表后老存档也能直接用) */
    private Profile load(Long userId, Long familyId) {
        HomesteadPlayer player = playerMapper.selectByUserForUpdate(userId);
        if (player == null) {
            HomesteadPlayer fresh = new HomesteadPlayer();
            fresh.setUserId(userId);
            fresh.setFamilyId(familyId);
            fresh.setCoins(0L);
            fresh.setActionSeq(0L);
            fresh.setActionProgressMs(0L);
            fresh.setTotalActions(0L);
            fresh.setMarketUsed(0);
            fresh.setLastSettleAt(now());
            fresh.setContentVersion(content.contentVersion());
            fresh.setProfessions(HomesteadProfessions.fresh().write(objectMapper));
            playerMapper.insertPlayerIfAbsent(fresh);
            player = playerMapper.selectByUserForUpdate(userId);
            if (player == null) {
                throw new IllegalStateException("小院存档建立失败:userId=" + userId);
            }
        }
        Profile profile = new Profile();
        profile.player = player;
        profile.campaign = HomesteadCampaign.read(player.getCombatJournal());
        readActiveJobs(profile);
        // 与运行态对齐:服务在跑就一定在队头(老档服务不占队列,这里补一格,开工锚点原样保留)
        ServiceJob running = profile.serviceSlot == null ? null : profile.serviceSlot.job();
        if (running != null) {
            int at = -1;
            for (int i = 0; i < profile.queue.size(); i++) {
                QueueJob one = profile.queue.get(i);
                if (one.isService() && one.service().id().equals(running.id())) {
                    at = i;
                    break;
                }
            }
            int runningDone = (int) Math.min(running.qty(), serviceProcessed(running));
            if (at == 0) {
                profile.queue.set(0, profile.queue.get(0).withService(running));
            } else {
                QueueJob active = at > 0 ? profile.queue.remove(at).withService(running)
                        : new QueueJob(null, running.qty(), runningDone, null, null, null,
                                null, null, running, null, null, false);
                profile.queue.add(0, active);
            }
        }
        // 旧在途服务工单缺时段游标:按开工锚点与上次结算时刻保守迁入,不用当前时刻吞掉离线段
        ServiceJob legacyRun = profile.serviceSlot == null ? null : profile.serviceSlot.job();
        if (legacyRun != null && legacyRun.startedAt() > 0 && legacyRun.done() > 0 && legacyRun.processed() == 0) {
            long unit = Math.max(1L, legacyRun.perMs());
            long anchor = Math.max(legacyRun.startedAt(), toMillis(player.getLastSettleAt()));
            long qty = Math.max(0, legacyRun.qty());
            long clockSlots = Math.max(0L, (anchor - legacyRun.startedAt()) / unit);
            long slots = Math.min(qty, Math.min(legacyRun.done(), clockSlots));
            long partial = slots < qty ? Math.max(0L, Math.min(unit - 1L, anchor - legacyRun.startedAt() - slots * unit)) : 0L;
            ServiceJob migrated = new ServiceJob(legacyRun.id(), legacyRun.kind(), legacyRun.target(), legacyRun.qty(),
                    (int) Math.min(qty, slots), unit, legacyRun.startedAt(), legacyRun.finishAt(), legacyRun.extra(),
                    legacyRun.summary(), legacyRun.runs(), slots, partial, legacyRun.effBp());
            profile.serviceSlot = new ServiceSlot(migrated, profile.serviceSlot.last());
            if (!profile.queue.isEmpty() && profile.queue.get(0).isService()
                    && migrated.id().equals(profile.queue.get(0).service().id())) {
                profile.queue.set(0, profile.queue.get(0).withService(migrated));
            }
        }
        // 与 action_code 对齐:老存档只有 action_code、没有队列 → 补一条不限次数的任务;空闲则清空队列。
        // 例外:队头是战斗(独立按场计时)或服务(由 service_job 点亮)时 action_code 本来就为空,不能当空闲清掉。
        if (player.getActionCode() == null) {
            if (profile.queue.isEmpty() || (!profile.queue.get(0).battle() && !profile.queue.get(0).isService())) {
                profile.queue.clear();
            }
        } else if (profile.queue.isEmpty()) {
            profile.queue.add(new QueueJob(player.getActionCode(), 0, 0, null, null, null, null, null, null, null, null, false));
        } else if (!profile.queue.get(0).battle() && !profile.queue.get(0).isService()
                && !player.getActionCode().equals(profile.queue.get(0).action())) {
            QueueJob head = profile.queue.get(0);
            profile.queue.set(0, new QueueJob(player.getActionCode(), head.times(), head.done()));
        }
        // 全新档从零开始(技能只能靠技能书学);只有技能书上线前就打过战斗的老档才补记当时能用的技能
        boolean legacyCombatSave = nz(player.getTotalBattles()) > 0;
        profile.combatBook = HomesteadCombatBook.read(player.getCombatSkills(), objectMapper, legacyCombatSave);
        var rows = playerMapper.settlementRows(userId, objectMapper);
        profile.skills = new ArrayList<>(rows.skills());
        profile.items = new ArrayList<>(rows.items());
        foldRenamedItems(profile);
        profile.tools = new ArrayList<>(rows.tools());
        profile.wear = new ArrayList<>(rows.wear());
        profile.buildings = new ArrayList<>(rows.buildings());
        profile.buffs = new ArrayList<>(rows.buffs());
        profile.loadouts = new ArrayList<>(rows.loadouts());
        profile.carry = new ArrayList<>(rows.carry());
        profile.quests = new ArrayList<>(rows.quests());
        profile.quests.sort(Comparator.comparing(HomesteadQuestState::getSlot));
        profile.questMeta = rows.meta().isEmpty() ? null : rows.meta().getFirst();
        if (profile.questMeta != null && profile.questMeta.getUpgrades() != null) {
            profile.upgrades = objectMapper.readValue(profile.questMeta.getUpgrades(), new TypeReference<Map<String,Integer>>() {});
        }
        rows.exchanges().forEach(row -> profile.exchanges.put(row.getExchangeCode(), row));
        rows.rare().forEach(row -> profile.rareStats.put(row.getItemCode(), row));
        profile.gear = new ArrayList<>(gearMapper.selectList(
                new LambdaQueryWrapper<HomesteadGear>().eq(HomesteadGear::getUserId, userId)));
        // 在离线/战斗结算前归还旧档免费格中的物资；玩家行锁保证重试不会重复退回。
        restoreCarryCapacity(profile);
        enhanceStatMapper.selectList(new LambdaQueryWrapper<HomesteadEnhanceStat>()
                        .eq(HomesteadEnhanceStat::getUserId, userId))
                .forEach(row -> profile.enhanceStats.put(statKey(row.getOwnerType(), row.getOwnerId()), row));
        profile.trips = new ArrayList<>(expeditionMapper.selectList(
                new LambdaQueryWrapper<HomesteadExpedition>()
                        .eq(HomesteadExpedition::getUserId, userId)
                        .orderByDesc(HomesteadExpedition::getId)
                        .last("LIMIT 30")));
        profile.apprentices = new ArrayList<>(apprenticeMapper.selectList(
                new LambdaQueryWrapper<HomesteadApprentice>().eq(HomesteadApprentice::getUserId, userId)));
        profile.apprenticeMeta = apprenticeMapper.selectMeta(userId);
        profile.weekly = new ArrayList<>(weeklyMapper.selectList(
                new LambdaQueryWrapper<HomesteadWeekly>().eq(HomesteadWeekly::getUserId, userId)));
        ensureWeekly(profile);
        if (player.getGearCraftTier() == null) {
            int established = 1;
            for (HomesteadWear equipped : profile.wear) {
                HomesteadGear instance = gearById(profile, equipped.getGearId());
                if (instance != null) established = Math.max(established, gearBand(content.gear(instance.getGearCode())));
            }
            player.setGearCraftTier(established);
        }
        // 旧台阶 1/4/7/9 的「4」等于四阶素材，新台阶 1/3/5/7/9 里是 5；在途研习跨版本完成也在这里归正
        if (Integer.valueOf(4).equals(player.getGearCraftTier())) player.setGearCraftTier(5);
        ensureRows(profile, userId);
        QuestDef.QuestsFile loadedQuests = content.questContent();
        readQuestBlocks(profile, loadedQuests == null ? null : loadedQuests.board());
        carryServiceSkill(profile, HomesteadTrade.CONVERT, HomesteadTrade.TRADE);
        carryServiceSkill(profile, "SALVAGE", HomesteadTrade.ENHANCE);
        carryFoodSkills(profile);
        if (player.getGemLegacyTier() == null) player.setGemLegacyTier(detectLegacyGemTier(profile));
        profile.professions = readProfessions(profile);
        // 技能书上线前的老存档:原本按流派等级自动可用的技能补记为已习得(必须在补齐技能行之后);全新档不补
        profile.combatBook.materialize(content, profile.professions::levelOf);
        if (profile.professions.migrated()) {
            HomesteadVitals vitals = profile.campaign.vitals;
            if (vitals != null) {
                profile.campaign.vitals = new HomesteadVitals(Math.min(vitals.hp(), maxCombatHp(profile)), vitals.at(), vitals.reviveAt());
                saveCampaign(profile);
            }
            player.setProfessions(profile.professions.write(objectMapper));
            playerMapper.updateProgress(player);
        }
        retainLegacyCraftBlueprints(profile);
        return profile;
    }

    /** 木盆并入木桶：旧档里的 WOODEN_BASIN 库存按 1:1 计入 WOODEN_BUCKET；超出单格上限的余量留在旧行。 */
    private void foldRenamedItems(Profile profile) {
        HomesteadItem legacy = itemRow(profile, "WOODEN_BASIN");
        if (legacy == null || nz(legacy.getQty()) <= 0) return;
        long moved = nz(legacy.getQty());
        HomesteadItem bucket = itemRow(profile, "WOODEN_BUCKET");
        long room = HomesteadConst.MAX_ITEM_QTY - (bucket == null ? 0L : nz(bucket.getQty()));
        long transfer = Math.min(moved, Math.max(0L, room));
        if (transfer <= 0) return;
        if (bucket == null) {
            bucket = new HomesteadItem();
            bucket.setUserId(profile.player.getUserId());
            bucket.setItemCode("WOODEN_BUCKET");
            bucket.setQty(transfer);
            itemMapper.insert(bucket);
            profile.items.add(bucket);
        } else {
            bucket.setQty(nz(bucket.getQty()) + transfer);
            itemMapper.updateById(bucket);
        }
        legacy.setQty(moved - transfer);
        itemMapper.updateById(legacy);
    }

    private void carryServiceSkill(Profile profile, String retired, String replacement) {
        var old = profile.skills.stream().filter(row -> retired.equals(row.getSkillCode())).findFirst().orElse(null);
        if (old == null) return;
        var current = skillOf(profile, replacement);
        int oldLevel = nzInt(old.getLevel());
        int currentLevel = nzInt(current.getLevel());
        if (oldLevel > currentLevel || (oldLevel == currentLevel && nz(old.getXp()) > nz(current.getXp()))) {
            current.setLevel(oldLevel);
            current.setXp(old.getXp());
            skillMapper.updateById(current);
        }
    }

    private void carryFoodSkills(Profile profile) {
        long fishery = historicalSkillXp(profile, "FISHERY");
        long dairy = historicalSkillXp(profile, "DAIRY");
        long mill = historicalSkillXp(profile, "MILL");
        long cookedDairy = dairy * 75 / 100;
        long cookedMill = mill * 70 / 100;
        carryFoodXp(profile, "COOKING", fishery + cookedDairy + cookedMill);
        carryFoodXp(profile, "BREWING", dairy - cookedDairy + mill - cookedMill);
    }

    private long historicalSkillXp(Profile profile, String code) {
        return profile.skills.stream().filter(row -> code.equals(row.getSkillCode()))
                .findFirst().map(this::cumulativeSkillXp).orElse(0L);
    }

    private long cumulativeSkillXp(HomesteadSkill row) {
        long xp = nz(row.getXp());
        for (int level = 1; level < nzInt(row.getLevel()) && level < content.maxLevel(); level++) {
            xp += content.xpForNextLevel(level);
        }
        return xp;
    }

    private void carryFoodXp(Profile profile, String skill, long xp) {
        HomesteadSkill row = skillOf(profile, skill);
        if (xp <= cumulativeSkillXp(row) || nzInt(row.getLevel()) >= content.maxLevel()) return;
        int level = 1;
        while (level < content.maxLevel() && xp >= content.xpForNextLevel(level)) {
            xp -= content.xpForNextLevel(level++);
        }
        row.setLevel(level);
        row.setXp(level < content.maxLevel() ? xp : 0L);
        skillMapper.updateById(row);
    }

    private void ensureRows(Profile profile, Long userId) {
        Set<String> skillCodes = new HashSet<>();
        profile.skills.forEach(s -> skillCodes.add(s.getSkillCode()));
        for (SkillDef def : content.skills()) {
            if (skillCodes.add(def.code())) {
                HomesteadSkill skill = new HomesteadSkill();
                skill.setUserId(userId);
                skill.setSkillCode(def.code());
                skill.setLevel(1);
                skill.setXp(0L);
                skillMapper.insert(skill);
                profile.skills.add(skill);
            }
        }
        Set<String> toolCodes = new HashSet<>();
        profile.tools.forEach(t -> toolCodes.add(t.getToolCode()));
        for (ToolDef def : content.tools()) {
            if (toolCodes.add(def.code())) {
                HomesteadTool tool = new HomesteadTool();
                tool.setUserId(userId);
                tool.setToolCode(def.code());
                tool.setTier(0);
                toolMapper.insert(tool);
                profile.tools.add(tool);
            }
        }
        Set<String> slotCodes = new HashSet<>();
        profile.wear.forEach(w -> slotCodes.add(w.getSlotCode()));
        List<String> wearSlots = new ArrayList<>(HomesteadConst.GEAR_SLOTS);
        wearSlots.addAll(HomesteadConst.CARRY_SLOTS);
        wearSlots.addAll(HomesteadConst.TASK_SLOTS);
        for (String slot : wearSlots) {
            if (slotCodes.add(slot)) {
                HomesteadWear wear = new HomesteadWear();
                wear.setUserId(userId);
                wear.setSlotCode(slot);
                wearMapper.insert(wear);
                profile.wear.add(wear);
            }
        }
        Set<String> buildingCodes = new HashSet<>();
        profile.buildings.forEach(b -> buildingCodes.add(b.getBuildingCode()));
        for (BuildingDef def : content.buildings()) {
            if (buildingCodes.add(def.code())) {
                HomesteadBuilding building = new HomesteadBuilding();
                building.setUserId(userId);
                building.setBuildingCode(def.code());
                building.setLevel(0);
                buildingMapper.insert(building);
                profile.buildings.add(building);
            }
        }
        QuestDef.QuestsFile quests = content.questContent();
        if (quests == null) {
            return;
        }
        profile.quests.sort(Comparator.comparingInt(q -> nzInt(q.getSlot())));
        if (profile.questMeta == null) {
            HomesteadQuestMeta fresh = new HomesteadQuestMeta();
            fresh.setUserId(userId);
            questMetaMapper.insert(fresh);
            profile.questMeta = fresh;
        }
    }

    /**
     * 结算当前动作并把结果落库;空闲时只把锚点前移(空闲时长不入账)。返回本次结算摘要(可能为 null)。
     * 同一次结算里顺手收尾到点的探险(手记落库、奖励入账),两者共用一个事务与一次玩家行回写。
     * 一般推进到 now；战斗补算遇到单次请求上限时保留尚未结算的游标。
     */
    private HomesteadEngine.SettleResult advance(Profile profile, Long familyId) {
        var result = settleToNow(profile, familyId);
        saveCombat(profile);
        saveQueue(profile);
        playerMapper.updateProgress(profile.player);
        return result;
    }

    /** 批量补算仅序列化最后一份完整回放，历史摘要与角色成长保留每一场。 */
    private void saveCombat(Profile profile) {
        saveTrail(profile);
        saveCampaign(profile);
        saveBattle(profile);
    }

    /** 战斗日志与技能熟练度随玩家行落库(对局结束才写,平时不动这两列) */
    private void saveBattle(Profile profile) {
        if (profile.battle == null) {
            return;
        }
        profile.player.setBattleLog(objectMapper.writeValueAsString(profile.battle));
        profile.player.setProfessions(profile.professions.write(objectMapper));
        profile.player.setCombatSkills(profile.combatBook.write(objectMapper));
        profile.battle = null;
        profile.battleWaves = null;
    }

    /**
     * 旧队列只存已走毫秒。把新旧时差一次性补到手上这件，保持原剩余时间；
     * 未开工的下一件用新工期。服务已有 perMs 快照，战斗也不参与。
     */
    private void preserveStartedWork(Profile profile) {
        for (int i = 0; i < profile.queue.size(); i++) {
            QueueJob job = profile.queue.get(i);
            if (Boolean.TRUE.equals(job.paced()) || job.action() == null) continue;
            ActionDef action = content.action(job.action());
            if (action == null || action.battle() != null) continue;
            long progress = i == 0 ? nz(profile.player.getActionProgressMs()) : job.progress();
            int original = HomesteadPace.originalSeconds(action);
            if (progress > 0 && original < action.seconds()) {
                long time = toMillis(profile.player.getLastSettleAt());
                int speed = effectiveBonus(profile, action, time).speedBp();
                int level = skillOf(profile, action.skill()).getLevel();
                long previous = HomesteadEngine.msPerItem(original * 1_000L, level, speed, action.level(), false);
                long current = HomesteadEngine.msPerItem(action.baseMs(), level, speed, action.level(), false);
                progress += current - previous;
                if (i == 0) profile.player.setActionProgressMs(progress);
            }
            profile.queue.set(i, job.withProgress(i == 0 || progress == 0L ? null : progress));
        }
    }

    private HomesteadEngine.SettleResult settleToNow(Profile profile, Long familyId) {
        preserveStartedWork(profile);
        long nowMs = Instant.now().toEpochMilli();
        // 先补齐到点的任务(每 8 小时一条),再结算动作
        ensureQuestSpawns(profile, nowMs);
        var due = new TreeMap<Long, List<HomesteadBuilding>>();
        for (HomesteadBuilding row : profile.buildings) {
            long finish = nz(row.getFinishAt());
            if (finish <= 0) continue;
            if (finish <= nowMs) due.computeIfAbsent(finish, key -> new ArrayList<>()).add(row);
        }
        for (Project project : profile.projects) {
            if (project.finishAt() <= nowMs) due.computeIfAbsent(project.finishAt(), key -> new ArrayList<>());
        }
        long last = toMillis(profile.player.getLastSettleAt());
        ActionDef active = content.action(profile.player.getActionCode());
        long cap = bonusOf(profile, active).capMs();
        long earliest = last;
        for (var boundary : due.entrySet()) {
            earliest = Math.max(earliest, boundary.getKey() - cap);
            for (HomesteadBuilding row : boundary.getValue()) {
                for (BuildingDef.EffectDef effect : content.building(row.getBuildingCode()).effects()) {
                    if (EffectKind.OFFLINE_CAP.equals(effect.kind())) cap += Duration.ofHours(effect.hours()).toMillis();
                }
            }
        }
        earliest = Math.max(earliest, nowMs - cap);
        long cursor = earliest;
        HomesteadEngine.SettleResult total = null;
        for (var boundary : due.entrySet()) {
            long finish = boundary.getKey();
            if (cursor < finish) {
                var part = settleWork(profile, familyId, finish, cursor);
                if (part != null) total = part.after(total);
                cursor = finish;
            }
            long progress = nz(profile.player.getActionProgressMs());
            // 队列可能在上一段换过动作,这里的耗时折算按「此刻正在做的那件」算
            ActionDef current = content.action(profile.player.getActionCode());
            long oldDuration = actionDurationAt(profile, current, finish, progress);
            for (HomesteadBuilding row : boundary.getValue()) {
                row.setLevel(row.getLevel() + 1);
                row.setConstructionAt(0L);
                row.setFinishAt(0L);
                row.setWorkers(0);
                buildingMapper.updateById(row);
            }
            var ready = profile.projects.stream().filter(project -> project.finishAt() == finish).toList();
            for (Project project : ready) completeProject(profile, project);
            if (!ready.isEmpty()) {
                profile.projects.removeAll(ready);
                saveProjects(profile);
            }
            if (oldDuration > 0) {
                long newDuration = actionDurationAt(profile, current, finish, progress);
                profile.player.setActionProgressMs(progress * newDuration / oldDuration);
            }
        }
        // 队头无论是工作、战斗还是服务,都由 settleWork 在同一段补算里推进;服务做完接着做下一件
        var part = settleWork(profile, familyId, nowMs, Math.min(cursor, nowMs));
        if (part != null) total = part.after(total);
        settleExpeditions(profile, nowMs);
        settleApprentices(profile, nowMs);
        // 补算受请求预算打断时，不能把战斗恢复、饮品过期或下次补算的起点提前推到现在。
        long settledAt = profile.battleBacklogAt > 0L ? profile.battleBacklogAt : nowMs;
        profile.campaign.rest(maxCombatHp(profile), settledAt);
        purgeExpiredBuffs(profile, settledAt);
        profile.player.setFamilyId(familyId);
        profile.player.setContentVersion(content.contentVersion());
        profile.player.setLastSettleAt(fromMillis(settledAt));
        return total;
    }

    private long actionDurationAt(Profile profile, ActionDef action, long at, long progress) {
        if (action == null || progress == 0) return 0;
        int speed = effectiveBonus(profile, action, at).speedBp();
        return HomesteadEngine.msPerItem(action.baseMs(), skillOf(profile, action.skill()).getLevel(),
                speed, action.level(), action.battle() != null);
    }

    /**
     * 结算当前动作。队头这件做满次数(或材料断了/做不下去)时,在同一个窗口里接着结算下一件——
     * 靠引擎交还的 leftoverMs 把「做满那一刻」之后的时长原样交给下一件,离线回来也能整段补算。
     */
    private HomesteadEngine.SettleResult settleWork(Profile profile, Long familyId, long nowMs, long windowStart) {
        HomesteadEngine.SettleResult total = null;
        long until = nowMs;
        long from = windowStart;
        for (int handoff = 0; handoff <= HomesteadConst.QUEUE_HANDOFF_LIMIT; handoff++) {
            // 队头是服务任务:按服务端时钟推进,做完/中止就把那一刻之后的时长原样交给下一件
            if (!profile.queue.isEmpty() && profile.queue.get(0).isService()) {
                long finishedAt = settleServiceHead(profile, until);
                if (finishedAt < 0) break;
                if (profile.queue.isEmpty()) break;
                // 连续服务逐单推进。切回普通工作时仍受本次离线窗口限制。
                from = Math.min(until, Math.max(from, finishedAt));
                if (from >= until && !profile.queue.getFirst().battle()) break;
                profile.player.setLastSettleAt(fromMillis(from));
                continue;
            }
            if (profile.player.getActionCode() == null) {
                from = drainBattleQueue(profile, until, from);
                if (profile.queue.isEmpty() || profile.queue.getFirst().battle() || from >= until) break;
                continue;
            }
            ActionDef head = content.action(profile.player.getActionCode());
            // 内容改版可能让在做的配方换门/抬门槛:这件做不了就换下一件,时间不浪费
            if (head == null || skillOf(profile, head.skill()).getLevel() < head.level()
                    || (head.needsBuilding() && buildingLevel(profile, head.requireBuilding()) < head.requireBuildingLevel())) {
                if (!profile.queue.isEmpty()) profile.queue.remove(0);
                profile.player.setActionCode(null);
                profile.player.setActionSeq(0L);
                profile.player.setActionProgressMs(0L);
                startQueueHead(profile, from);
                saveQueue(profile);
                continue;
            }
            QueueJob job = profile.queue.isEmpty() ? null : profile.queue.get(0);
            long limit = job == null ? 0L : job.remaining();
            HomesteadEngine.SettleResult part = settleWorkOnce(profile, familyId, until, from, limit);
            if (part == null) break;
            if (job != null) profile.queue.set(0, job.advanced((int) part.orderUnits()));
            total = total == null ? part : total.after(part);
            if (!part.stopped()) break;
            from = Math.max(from, until - Math.max(0L, part.leftoverMs()));
            if (!advanceQueue(profile, part, from) || profile.queue.isEmpty()) break;
            if (from >= until && !profile.queue.getFirst().battle()) break;
        }
        return total;
    }

    /** 显式开战/队列调序发生在 advance 之后，最新一场要随本次存档一起写回。 */
    private int startBattleQueue(Profile profile, long nowMs) {
        int before = profile.queueBattles;
        drainBattleQueue(profile, nowMs, nowMs);
        if (profile.queueBattles > before) saveCombat(profile);
        return profile.queueBattles - before;
    }

    /**
     * 队头首轮立即结算，之后按每轮战报的真实时长加一秒间隙续战。
     * 游标从本次离线窗口内开始；每次只结算已到期的场次，读档和战报确认都不能快进。
     * 返回交给后续工作的时刻。尚有战斗在等时，外层不再尝试同一队头。
     */
    private long drainBattleQueue(Profile profile, long until, long from) {
        if (profile.battleBacklogAt != 0L) return from;
        String outfitEntry = null;
        while (queueIdle(profile) && !profile.queue.isEmpty() && profile.queue.getFirst().battle()) {
            QueueJob job = profile.queue.getFirst();
            long at = Math.max(from, job.nextAt() == null ? from + job.progress() : job.nextAt());
            boolean finished = job.times() > 0 && job.remaining() == 0;
            if (!finished && profile.campaign.vitals != null) {
                at = Math.max(at, profile.campaign.vitals.reviveAt());
            }
            if (at > until) {
                if (job.nextAt() == null) profile.queue.set(0, job.battleClock(at, null));
                break;
            }
            HomesteadDungeon.Region region = HomesteadDungeon.get(job.region());
            BattleDifficulty grade = job.difficulty() == null ? null : content.difficulties().stream()
                    .filter(one -> one.code().equals(job.difficulty())).findFirst().orElse(null);
            boolean broken = region == null || grade == null
                    || (job.monster() != null && (!region.contains(job.monster()) || region.deep() || region.boss().equals(job.monster())));
            if (finished || broken) {
                profile.queue.removeFirst();
                from = at;
                startQueueHead(profile, at);
                continue;
            }
            int fee = job.monster() == null ? region.entryFee() : 0;
            if (nz(profile.player.getCoins()) < fee) {
                // 不吃掉排在后面的任务，也不把等钱的时长折算成以后补发的战斗。
                profile.queue.set(0, job.battleClock(null, null));
                break;
            }
            if (profile.queueBattles == 0) profile.battleStartedNs = System.nanoTime();
            long elapsedMs = java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - profile.battleStartedNs);
            if (profile.queueBattles >= HomesteadConst.QUEUE_BATTLE_RUNS_PER_SETTLE
                    || elapsedMs >= HomesteadConst.QUEUE_BATTLE_SETTLE_MS) {
                // 请求预算耗尽，保持精确的离线游标，下次读档接着补，不能按当前时间重新起算。
                profile.queue.set(0, job.battleClock(at, null));
                profile.battleBacklogAt = at;
                break;
            }
            Integer applied = null;
            if (!job.entryId().equals(outfitEntry)) {
                // 旧存档的配装可能已被清空，沿用当前穿戴，不能阻断整个读档。
                var outfit = job.loadout() == null || job.loadout() <= 0 ? null : findLoadout(profile, job.loadout());
                if (outfit != null && outfit.getPayload() != null && !outfit.getPayload().isBlank()) {
                    applied = prepareLoadout(profile, profile.player.getUserId(), job.loadout());
                }
                outfitEntry = job.entryId();
            }
            profile.campaign.rest(maxCombatHp(profile), at);
            long seed = HomesteadEngine.mix64(profile.player.getUserId() ^ ((long) region.code().hashCode() << 32)
                    ^ profile.campaign.seq);
            profile.player.setCoins(nz(profile.player.getCoins()) - fee);
            var report = resolveRun(profile, region, job.monster(), profile.campaign.seq, seed, at, grade, applied, job.entryId());
            profile.queueBattles++;
            QueueJob done = job.advanced(1);
            profile.battle.put("entryId", job.entryId());
            profile.battle.put("done", done.done());
            // 单独一格打完即出队；有后续工作时，最后一轮也要走完再移交。
            if (done.times() > 0 && done.remaining() == 0 && profile.queue.size() == 1) {
                profile.queue.removeFirst();
                break;
            }
            from = at + Math.max(0L, report.durationMs()) + 1_000L;
            profile.queue.set(0, done.battleClock(from, null));
        }
        return from;
    }

    /**
     * 队头停下后的交接:做满次数出队;材料断了 / 战败出队换下一件;队列空了就收工。
     * 例外:只剩这一件又只是材料断了,保留在原地等补料(与没有队列时的老行为一致)。
     */
    private boolean advanceQueue(Profile profile, HomesteadEngine.SettleResult part, long nextAt) {
        if (profile.queue.isEmpty()) {
            profile.player.setActionCode(null);
            return false;
        }
        QueueJob head = profile.queue.getFirst();
        if (HomesteadConst.STOP_MATERIALS.equals(part.stopReason()) && (profile.queue.size() <= 1 || head.foodOrder() != null)) {
            return false;
        }
        profile.queue.remove(0);
        if (head.foodOrder() != null) {
            FoodOrder next = head.foodOrder().next();
            if (next != null) {
                profile.queue.addFirst(QueueJob.food(next, head.loadout()));
            }
        }
        profile.player.setActionCode(null);
        profile.player.setActionSeq(0L);
        profile.player.setActionProgressMs(0L);
        startQueueHead(profile, nextAt);
        saveQueue(profile);
        return true;
    }

    /** 一次结算(单一窗口;limit>0 表示这件任务本次最多做几次) */
    private HomesteadEngine.SettleResult settleWorkOnce(Profile profile, Long familyId, long until, long windowStart, long limit) {
        ActionDef action = content.action(profile.player.getActionCode());
        HomesteadSkill skill = skillOf(profile, action.skill());
        long totalActionsBefore = nz(profile.player.getTotalActions());
        Map<String, Long> rareSince = new HashMap<>();
        for (var entry : profile.rareStats.entrySet()) {
            rareSince.put(entry.getKey(), nz(entry.getValue().getSince()));
        }
        // buff 只在本次结算窗口内生效:窗口起点取「上次结算」与离线上限里更晚的那个,
        // 这样窗口中途到期的 buff 也能按开始/到期分段结算(而不是整段消失或整段多算)
        List<CarryRefill> refills = new ArrayList<>();
        List<HomesteadBonus.BuffSpan> spans = withAutoCarry(profile, action,
                activeBuffSpans(profile, windowStart), until, refills);
        // 重开普通工作只重置本轮进度。用累计完成数延续掷点，避免逐次开停总抽到第一份掉落。
        // 战斗继续使用原本的对局序号；中途对账和未完成的半轮均不推进掷点。
        long storedActionSeq = nz(profile.player.getActionSeq());
        long seq = action.battle() == null ? nz(profile.player.getTotalActions()) : storedActionSeq;
        long level = skill.getLevel();
        long xp = nz(skill.getXp());
        long carry = xpCarry(profile, action.skill());
        long progress = nz(profile.player.getActionProgressMs());
        long segFrom = toMillis(profile.player.getLastSettleAt());
        long segNow = until;
        long segCap = Math.max(1L, until - windowStart);
        Map<String, Long> stock = new HashMap<>(qtyMap(profile.items));
        HomesteadEngine.SettleResult settle = null;
        long done = 0L;
        // 触及单次保护上限时 pendingMs 是尚未处理的完整时段;保持原时间窗和效果,从真实游标续算,
        // 不能塞进半件进度,也不能对后续分段重新套用离线上限。
        for (int segment = 0; segment < 100_000; segment++) {
            long segLimit = limit > 0 ? Math.max(0L, limit - (settle == null ? 0L : settle.orderUnits())) : 0L;
            if (limit > 0 && segLimit <= 0) {
                break;
            }
            HomesteadBonus.Bonus base = bonusOf(profile, action);
            List<HomesteadEngine.BonusStep> bonusSteps = action.battle() == null
                    ? wearBonusSteps(profile, action, totalActionsBefore + done) : List.of();
            HomesteadEngine.SettleInput input = new HomesteadEngine.SettleInput(
                    action,
                    (int) level,
                    xp,
                    seq,
                    progress,
                    segFrom,
                    segNow,
                    stock,
                    base,
                    spans,
                    segCap,
                    nz(profile.player.getUserId()),
                    rareSince,
                    action.battle() == null ? null : combatLoadout(profile),
                    carry, bonusSteps, action.battle() == null
                            ? HomesteadWorkArts.find(content, action.skill(), wornList(profile)) : HomesteadWorkArts.NONE);
            final HomesteadEngine.SettleInput battleInput = input;
            HomesteadEngine.SettleResult part = HomesteadEngine.settle(input, content,
                    action.battle() == null ? null : (lvl, bp, seed, at) -> {
                        beginBattle(profile, "WORK", null, action.code(), battleSchool(battleInput.loadout()), at);
                        return fight(profile, action, battleInput.loadout(), bp, seed, HomesteadDuel.maxHp(battleInput.loadout()), at, false,
                                ActionDef.BATTLE_BOSS.equals(action.battle().kind()), HomesteadTier.of(action.level()),
                                HomesteadDuel.MAX_EVENTS).outcome();
                    },
                    action.battle() == null ? null : result -> {
                        var awarded = profile.professions.grant(action.xp(), result.outcome().won(), battleInput.loadout().weapon(), content,
                                taskAwareProfessionXpBp(profile, List.of(action)), action.level());
                        profile.battle.put("professionXp", awarded);
                        profile.campaign.record(new HomesteadCampaign.Report(null, action.code(), -1, result.at(), result.outcome().won(),
                                List.of(new HomesteadCampaign.Wave(action.code(), ActionDef.BATTLE_BOSS.equals(action.battle().kind()),
                                        result.outcome(), profile.waveSupply)),
                                result.loot(), null, 0, trainingTotal(awarded), awarded));
                    },
                    segLimit);
            long previousDone = done;
            done += part.completions();
            if (part.completions() > 0) {
                // 磨损按段立即推进到本段末尾:下一段(或下一件)重新读取降级后的工具/装备加成
                profile.player.setTotalActions(totalActionsBefore + previousDone + part.completions());
                applyWear(profile, action, part.completions());
            }
            settle = settle == null ? part : part.after(settle);
            part.consumed().forEach((code, qty) -> stock.merge(code, -qty, Long::sum));
            part.gained().forEach((code, qty) -> stock.merge(code, qty, Long::sum));
            level = part.levelAfter();
            xp = part.xpAfter();
            carry = part.xpCarryBpAfter();
            seq = part.actionSeqAfter();
            progress = part.progressMs();
            rareSince = new HashMap<>(part.rareSinceAfter());
            if (part.pendingMs() <= 0L) {
                break;
            }
            segFrom = segNow - part.pendingMs();
            segCap = part.pendingMs();
            progress = 0L;
        }
        if (settle == null) {
            return null;
        }
        flushMeals(profile);
        if (settle.completions() > 0) {
            applyItems(profile, settle.gained(), settle.consumed());
            // gained 已经包含多收和精华，extraYield 只是其中的明细。
            settle.gained().forEach((code, qty) -> profile.workGains.merge(code, qty, Long::sum));
            if ("SALVAGE".equals(action.skill()) && action.consumesMaterials()) {
                int tier = action.inputs().stream().mapToInt(m -> content.tierOfItem(m.item())).max().orElse(1);
                var finds = grantFind(profile, HomesteadServiceFind.SALVAGE, Math.clamp(tier, 1, 9), settle.completions());
                finds.forEach((code, count) -> {
                    profile.workFinds.merge(code, count, Long::sum);
                    profile.workGains.merge(code, count, Long::sum);
                });
            }
            skill.setLevel(settle.levelAfter());
            skill.setXp(settle.xpAfter());
            skillMapper.updateById(skill);
            profile.player.setTotalActions(totalActionsBefore + settle.completions());
            if (settle.battles() > 0) {
                profile.player.setTotalBattles(nz(profile.player.getTotalBattles()) + settle.battles());
                profile.player.setTotalWins(nz(profile.player.getTotalWins()) + settle.wins());
                if (QuestBoard.isDungeonBoss(action.code())) profile.campaign.bossKills += settle.wins();
            }
            saveXpCarry(profile, action.skill(), settle.xpCarryBpAfter());
            awardLevelUps(profile.player.getUserId(), familyId, settle.levelUps());
            persistRareSince(profile, action, settle);
            // 磨损已在各结算段末尾逐段推进,这里不能按整段再扣一次
            // 任务进度:领取/精炼按自然完成次数(腰牌提高当前任务工作速度),讨伐按胜场伤害(受累加任务伤害)
            advanceQuests(profile, action, settle);
            // 与队列同口径：按自然执行次数记，效率带来的额外份额不折算执行次数。
            ActionDef current = content.action(currentWorkCode(action.code()));
            if (action.battle() == null) {
                profile.trailChanged |= HomesteadTrailBook.work(profile.upgrades,
                        current == null ? action.skill() : current.skill(), settle.orderUnits());
            }
            advanceWeekly(profile, current == null ? action.skill() : current.skill(), settle.orderUnits());
            // 自动续用:只扣结算真正走到的续用段(做满次数停下时剩下的时间交给下一件,不算已用)
            applyAutoCarry(profile, refills, until - settle.progressMs() - settle.leftoverMs());
        } else if (skill.getLevel() >= content.maxLevel() && nz(skill.getXp()) != 0) {
            skill.setXp(0L);
            skillMapper.updateById(skill);
            saveXpCarry(profile, action.skill(), 0L);
        }
        profile.player.setActionSeq(action.battle() == null ? storedActionSeq + settle.completions() : settle.actionSeqAfter());
        profile.player.setActionProgressMs(settle.progressMs());
        profile.player.setLastSettleAt(fromMillis(until));
        return settle;
    }

    // ---------------------------------------------------------------- 服务结算

    /** 单趟服务最多留在档里的逐件结果条数:超出只保留最近的,避免 JSON 列被长跑任务撑大 */
    private static final int SERVICE_RUN_KEEP = 200;

    /** 逐件结果入档:追加本次结算的结果,超过上限只留最近的 */
    private static List<ServiceRun> keepRuns(List<ServiceRun> base, List<ServiceRun> added) {
        if (added == null || added.isEmpty()) {
            return base == null ? List.of() : base;
        }
        List<ServiceRun> all = new ArrayList<>((base == null ? 0 : base.size()) + added.size());
        if (base != null) all.addAll(base);
        all.addAll(added);
        if (all.size() > SERVICE_RUN_KEEP) {
            all = new ArrayList<>(all.subList(all.size() - SERVICE_RUN_KEEP, all.size()));
        }
        return all;
    }

    /**
     * 队头服务任务按服务端时钟推进到 untilMs:完成的件逐件入账,做完/中止时出回执并点亮下一件。
     * 返回「做完那一刻」(毫秒;可能早于窗口起点,调用方据此把剩余时长交给下一件);还在做返回 -1。
     * 任务总量天然封顶,不做 24 小时离线上限;逐件扣费在结算时才发生,所以排队是安全的。
     */
    private long settleServiceHead(Profile profile, long untilMs) {
        if (profile.queue.isEmpty() || !profile.queue.get(0).isService()) {
            return -1L;
        }
        ServiceJob running = profile.serviceSlot == null ? null : profile.serviceSlot.job();
        if (running == null || !running.id().equals(profile.queue.get(0).service().id())) {
            // 运行态没点亮(刚读档/刚入队):先按这一格自己的进度点亮;已经做完的格子会被直接作废推进
            startServiceHead(profile, profile.queue.get(0), untilMs);
            running = profile.serviceSlot == null ? null : profile.serviceSlot.job();
            if (running == null) {
                return untilMs;
            }
        }
        ServicePlan plan = servicePlan(profile, running, untilMs);
        long processed = serviceProcessed(running);
        int done = (int) Math.min(running.qty(), processed);
        boolean stopped = false;
        String reason = null;
        Map<String, Object> summary = running.summary() == null
                ? new LinkedHashMap<>() : new LinkedHashMap<>(running.summary());
        List<ServiceRun> runs = running.runs();
        if (plan.units() > 0) {
            JobOutcome outcome = applyServiceUnits(profile, running, plan.units(), untilMs);
            int planned = plan.units();
            int applied = Math.max(0, Math.min(planned, outcome.applied()));
            // 份额按执行时段顺序落账:某次执行只要落了基础 1 份就算完成,额外份数只放大产出与奖励。
            int left = applied;
            int completed = 0;
            int effBp = processed >= running.qty() ? 0 : serviceJobEffBp(profile, running);
            for (long slot = processed; slot < plan.processed() && left > 0; slot++) {
                left -= serviceSlotUnits(running, slot, effBp);
                completed++;
            }
            done = Math.min(running.qty(), done + completed);
            stopped = outcome.stopped() || applied < planned;
            reason = outcome.reason();
            // 只读本次结算的增量。累计回执在客户端确认前会重复下发，不能拿它来播报本轮收获。
            for (String key : List.of("gained", "finds", "essence")) {
                countsOf(outcome.summary().get(key)).forEach((code, qty) -> profile.workGains.merge(code, qty, Long::sum));
            }
            // 兑换装备单独记在 gear；制造与合并的装备已经记在 gained。
            if (HomesteadServiceTime.EXCHANGE.equals(running.kind()) && outcome.summary().get("gear") instanceof String gear) {
                profile.workGains.merge(gear, 1L, Long::sum);
            }
            mergeServiceSummary(summary, outcome.summary());
            runs = keepRuns(runs, outcome.runs());
            // 技能周常按执行次数记:换物/换钱/强化/拆解每完成 1 次记 1 次(含失败的那次)
            String weeklySkill = serviceSkill(running.kind());
            if (weeklySkill != null && completed > 0) {
                advanceWeekly(profile, weeklySkill, completed);
            }
        }
        long unit = Math.max(1L, running.perMs());
        long finishAt = plan.finished() ? plan.finishAt()
                : running.startedAt() + unit * Math.max(1L, plan.processed());
        if (done >= running.qty() || stopped) {
            ServiceReceipt receipt = new ServiceReceipt(running.id(), running.kind(), running.target(), running.qty(), done,
                    stopped, reason, untilMs, summary, runs);
            profile.serviceSlot = new ServiceSlot(null, receipt);
            // 回执必须立刻落库:不写 service_job 的话,player 里留着的还是「在做的这件」,
            // 下一次读档会把已经做完的格子再跑一遍(材料已扣,直接以 MATERIALS 停下)
            saveServiceSlot(profile);
            if (stopped && HomesteadServiceTime.DUNGEON.equals(running.kind())) {
                // 行程中途放弃不发货也不吃冷却:入场费已在开工时扣掉
                profile.campaign.readyAt = 0L;
            }
            saveCampaign(profile);
            // 做完/中止的格子出队,下一件在同一段补算里接着做
            profile.queue.remove(0);
            profile.player.setActionCode(null);
            profile.player.setActionSeq(0L);
            profile.player.setActionProgressMs(0L);
            long resumedAt = stopped ? untilMs : Math.max(0L, finishAt);
            startQueueHead(profile, resumedAt);
            saveQueue(profile);
            return resumedAt;
        }
        // 没做完:把件数/时段游标/逐件结果镜像回队头这一格
        ServiceJob advanced = running.advancedState(done, plan.processed(), plan.partialMs(), summary, runs);
        profile.serviceSlot = new ServiceSlot(advanced, profile.serviceSlot == null ? null : profile.serviceSlot.last());
        profile.queue.set(0, profile.queue.get(0).withService(advanced));
        saveServiceSlot(profile);
        saveQueue(profile);
        return -1L;
    }

    /** 服务按时间段推进的结果:done/processed 都是已完成的执行次数,units 是本次新增的份额数 */
    private record ServicePlan(int done, int units, long processed, long partialMs,
                               long finishAt, boolean finished) {}

    /** 服务效率冻结值:开工/入队时算一次;旧存档没有该字段时按此刻首次读到冻结 */
    private int frozenServiceEffBp(Profile profile, String kind) {
        String skill = serviceSkill(kind);
        if (skill == null || HomesteadTrade.ENHANCE.equals(kind) || HomesteadServiceTime.SALVAGE.equals(kind)) {
            return 0;
        }
        return Math.min(HomesteadConst.MAX_EFFICIENCY_BP,
                Math.max(0, serviceBonus(profile, skill).efficiencyBp()));
    }

    private int serviceJobEffBp(Profile profile, ServiceJob job) {
        return job.effBp() != null ? Math.min(HomesteadConst.MAX_EFFICIENCY_BP, Math.max(0, job.effBp()))
                : frozenServiceEffBp(profile, job.kind());
    }

    /** 旧存档/旧语义迁移:执行完成数统一以时段游标为准,额外份数不再折算成执行次数。 */
    private long serviceProcessed(ServiceJob job) {
        int qty = Math.max(0, job.qty());
        long done = Math.min(qty, Math.max(0, job.done()));
        long processed = Math.clamp(job.processed(), 0L, (long) qty);
        if (processed == 0 && done > 0) {
            processed = done;
        }
        return Math.min(qty, Math.max(0L, processed));
    }

    /** 单次执行在冻结效率下获得的份额数(1 份基础 + 掷点额外份,上限 +4)。 */
    private int serviceSlotUnits(ServiceJob job, long slot, int effBp) {
        int count = 1;
        if (effBp > 0) {
            long roll = HomesteadEngine.serviceSeed(job.id(), slot + 1L);
            count += (int) Math.min(4L, HomesteadEngine.extraUnits(1L, effBp, roll, 0L, 0));
        }
        return count;
    }

    /** 当前时段之前已结算的累计份额数(用于结果编号与精华掷点,刷新分段不影响结果)。 */
    private long serviceSharesBefore(Profile profile, ServiceJob job) {
        long processed = serviceProcessed(job);
        int effBp = serviceJobEffBp(profile, job);
        long units = 0;
        for (long slot = 0; slot < processed; slot++) {
            units += serviceSlotUnits(job, slot, effBp);
        }
        return units;
    }

    /**
     * 计算服务工单推进到 nowMs 的结果(纯计算,不写档)。
     * 每个完整时段消耗 perMs、对应一次执行;第 slot 段(0 起)用「工单 id + 时段序号」
     * 决定本次执行额外获得几份,刷新频率、分段方式和批次大小都不影响结果。
     */
    private ServicePlan servicePlan(Profile profile, ServiceJob job, long nowMs) {
        long unit = Math.max(1L, job.perMs());
        int qty = Math.max(0, job.qty());
        long processed = serviceProcessed(job);
        long elapsed = job.startedAt() > 0 ? Math.max(0L, nowMs - job.startedAt()) : 0L;
        long clockSlots = elapsed / unit;
        long target = Math.min(qty, Math.max(processed, clockSlots));
        int effBp = processed >= qty ? 0 : serviceJobEffBp(profile, job);
        int units = 0;
        for (long slot = processed; slot < target; slot++) {
            units += serviceSlotUnits(job, slot, effBp);
        }
        long partial = 0L;
        if (target < qty) {
            partial = Math.max(0L, Math.min(unit - 1L, elapsed - target * unit));
        }
        long finishAt = target >= qty ? job.startedAt() + Math.max(1L, qty) * unit : 0L;
        return new ServicePlan((int) target, units, target, partial, finishAt, target >= qty);
    }

    /** 按执行时段向前推演到完工的预计时刻(仅展示用,不扣材料/不改档);效率不缩短工期。 */
    private long projectedServiceFinish(Profile profile, ServiceJob job, ServicePlan plan) {
        long unit = Math.max(1L, job.perMs());
        int qty = Math.max(0, job.qty());
        return job.startedAt() + Math.max(1L, qty) * unit;
    }

    /**
     * 在途服务工作视图:件数按服务端时钟插值,前端只做进度条与倒计时。
     * unitElapsedMs/unitRemainingMs 是当前这一件的进度(进度条按次走,不合并成整批);
     * runs 是已完成的逐件结果(最近 SERVICE_RUN_KEEP 条,no 从 1 连续编号)。
     */
    private Map<String, Object> serviceJobView(Profile profile, long nowMs) {
        ServiceJob job = profile.serviceSlot == null ? null : profile.serviceSlot.job();
        if (job == null) {
            return null;
        }
        long unit = Math.max(1L, job.perMs());
        long elapsed = Math.max(0L, nowMs - job.startedAt());
        ServicePlan plan = servicePlan(profile, job, nowMs);
        int done = plan.done();
        boolean finished = plan.finished();
        long unitElapsed = finished ? unit : plan.partialMs();
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("id", job.id());
        view.put("kind", job.kind());
        view.put("target", job.target());
        if (job.swapTarget() != null) view.put("swapTarget", job.swapTarget());
        if (job.extra() != null && job.extra().get("craftChoices") instanceof Map<?, ?> choices && !choices.isEmpty()) {
            view.put("craftChoices", choices);
            if (Boolean.TRUE.equals(job.extra().get("replace"))) view.put("replace", true);
        }
        view.put("qty", job.qty());
        view.put("done", done);
        long projectedFinish = finished ? plan.finishAt() : projectedServiceFinish(profile, job, plan);
        view.put("perMs", job.perMs());
        view.put("startedAt", job.startedAt());
        view.put("finishAt", projectedFinish > 0L ? projectedFinish : job.finishAt());
        view.put("remainingMs", finished ? 0L : Math.max(0L, projectedFinish - nowMs));
        view.put("unitElapsedMs", unitElapsed);
        view.put("unitRemainingMs", Math.max(0L, unit - unitElapsed));
        view.put("runs", job.runs());
        return view;
    }

    /** 九阶单件耗时(换物/换钱/强化/分解)与无技能服务的固定毫秒,供前端预估 */
    private Map<String, Object> serviceTimesView(Profile profile) {
        Map<String, Object> view = new LinkedHashMap<>();
        for (String kind : List.of(HomesteadServiceTime.CONVERT, HomesteadServiceTime.TRADE,
                HomesteadServiceTime.ENHANCE, HomesteadServiceTime.SALVAGE)) {
            String skill = serviceSkill(kind);
            int bonus = serviceHandBonus(profile);
            if (skill != null) {
                bonus += serviceBonus(profile, skill).speedBp();
            }
            view.put(kind, HomesteadServiceTime.table(kind, skillOf(profile, skill).getLevel(), bonus));
        }
        view.put(HomesteadServiceTime.REDEEM, HomesteadServiceTime.baseMs(HomesteadServiceTime.REDEEM, 1));
        view.put(HomesteadServiceTime.EXCHANGE, HomesteadServiceTime.baseMs(HomesteadServiceTime.EXCHANGE, 1));
        // 制造类按手艺分开算(不同手艺的工具/等级不一样),前端按 craftSkill 取对应那张表
        view.put("craft", craftTimesView(profile));
        return view;
    }

    /** 领取服务完成回执(前端展示完调用一次;id 不匹配时不动,防串期) */
    @Transactional
    public Map<String, Object> ackService(Long userId, Long familyId, String id) {
        Profile profile = load(userId, familyId);
        // 已读响应不参与前端对账，不能顺带结算下一项并带走它的一次性收获。
        ServiceReceipt last = profile.serviceSlot == null ? null : profile.serviceSlot.last();
        if (last != null && (id == null || id.isBlank() || id.equals(last.id()))) {
            profile.serviceSlot = new ServiceSlot(profile.serviceSlot.job(), null);
            saveServiceSlot(profile);
            playerMapper.updateProgress(profile.player);
        }
        return snapshot(profile, null);
    }

    /**
     * 服务加急券:消耗 1 张对应券,立刻完成当前正在做的那 1 件(不是整批)。
     * 做法是把本件的读条补到此刻(startedAt 往前挪一档),再走同一个结算入口,
     * 这样效率掷点、逐件扣费与回执口径都与自然到点一致;opId 幂等靠 allowOp。
     */
    @Transactional
    public Map<String, Object> rushService(Long userId, Long familyId, String kind, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        String serviceKind = kind == null ? "" : kind.trim().toUpperCase(java.util.Locale.ROOT);
        String ticketCode = HomesteadConst.RUSH_TICKETS.get(serviceKind);
        if (ticketCode == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "这门服务没有加急券");
        }
        ServiceJob job = profile.serviceSlot == null ? null : profile.serviceSlot.job();
        if (job == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "现在没有正在做的服务");
        }
        if (!serviceKind.equals(job.kind())) {
            throw new BizException(ResultCode.BAD_REQUEST, "加急券只能用在正在做的那门服务上");
        }
        if (itemQty(profile, ticketCode) <= 0) {
            throw new BizException(ResultCode.BAD_REQUEST, "背包里没有这种加急券");
        }
        long nowMs = Instant.now().toEpochMilli();
        if (allowOp(userId, opId)) {
            applyItems(profile, Map.of(), Map.of(ticketCode, 1L));
            ServicePlan plan = servicePlan(profile, job, nowMs);
            long unit = Math.max(1L, job.perMs());
            long processed = plan.processed();
            // 只把下一时段补到「刚走完」:定时游标不倒退,已完成的时段不会被重算
            long startedAt = nowMs - unit * (processed + 1L);
            profile.serviceSlot = new ServiceSlot(new ServiceJob(job.id(), job.kind(), job.target(), job.qty(),
                    Math.min(job.qty(), plan.done()), unit, startedAt, startedAt + unit * job.qty(),
                    job.extra(), job.summary(), job.runs(), processed, 0L, job.effBp()),
                    profile.serviceSlot.last());
            saveServiceSlot(profile);
            // 走队头结算:这一时段到点入账,整批做完时接着点亮下一件
            settleServiceHead(profile, nowMs);
            playerMapper.updateProgress(profile.player);
        }
        Map<String, Object> out = new LinkedHashMap<>(snapshot(profile, settle));
        Map<String, Object> rush = new LinkedHashMap<>();
        rush.put("kind", serviceKind);
        rush.put("ticket", ticketCode);
        out.put("rush", rush);
        return out;
    }

    /** 学徒升级线(六条;没有恢复速度) */
    private static final String TRACK_DURATION = "DURATION";
    private static final String TRACK_COOLDOWN = "COOLDOWN";
    private static final String TRACK_QUANTITY = "QUANTITY";
    private static final String TRACK_SPEED = "SPEED";
    private static final String TRACK_EFFICIENCY = "EFFICIENCY";
    private static final String TRACK_INSIGHT = "INSIGHT";

    private static final List<String> APPRENTICE_TRACKS = List.of(
            TRACK_DURATION, TRACK_COOLDOWN, TRACK_QUANTITY, TRACK_SPEED, TRACK_EFFICIENCY, TRACK_INSIGHT);

    /**
     * 雇佣学徒:学徒按技能各一名,需要先有学堂;每级学堂开两个槽位(最多 16)。
     * 前三档学徒一次性收聘金,档位越高初始升级等级越高(每档送 1 级六条升级线)。
     */
    @Transactional
    public Map<String, Object> hireApprentice(Long userId, Long familyId, String skillCode, String opId) {
        return hireApprentice(userId, familyId, skillCode, null, 1, opId);
    }

    @Transactional
    public Map<String, Object> hireApprentice(Long userId, Long familyId, String skillCode, String actionCode, String opId) {
        return hireApprentice(userId, familyId, skillCode, actionCode, 1, opId);
    }

    @Transactional
    public Map<String, Object> hireApprentice(Long userId, Long familyId, String skillCode, String actionCode,
                                              Integer tier, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        int academyLevel = buildingLevel(profile, HomesteadConst.APPRENTICE_ACADEMY);
        if (academyLevel < 1) {
            throw new BizException(ResultCode.BAD_REQUEST, "先解锁学堂才能雇佣学徒");
        }
        String skill = skillCode == null ? "" : skillCode.trim().toUpperCase(Locale.ROOT);
        SkillDef def = content.skill(skill);
        if (def == null || !content.activeSkill(skill)) {
            throw new BizException(ResultCode.BAD_REQUEST, "没有这门技能");
        }
        if (!apprenticeCategoryOpen(profile, skill)) {
            throw new BizException(ResultCode.BAD_REQUEST, apprenticeCategoryLockMessage(skill));
        }
        int slotLimit = apprenticeSlotLimit(academyLevel);
        if (profile.apprentices.size() >= slotLimit) {
            throw new BizException(ResultCode.BAD_REQUEST, "学徒槽位已满,升级学堂可以开启更多槽位");
        }
        if (apprenticeRow(profile, skill) != null) {
            throw new BizException(ResultCode.BAD_REQUEST, "这门技能的学徒已经在院里了");
        }
        int chosenTier = tier == null ? 1 : tier;
        if (chosenTier < 1 || chosenTier > HomesteadConst.APPRENTICE_HIRE_TIERS.length) {
            throw new BizException(ResultCode.BAD_REQUEST, "学徒档位不合法");
        }
        long fee = HomesteadConst.APPRENTICE_HIRE_TIERS[chosenTier - 1];
        if (nz(profile.player.getCoins()) < fee) {
            throw new BizException(ResultCode.BAD_REQUEST, "铜板不够雇佣学徒");
        }
        Map<String, Object> config = new LinkedHashMap<>();
        ApprenticeWorkSpec target = null;
        if (actionCode != null && !actionCode.isBlank()) {
            target = resolveApprenticeWork(profile, skill, actionCode, config, true);
        } else {
            String defaultCode = apprenticeDefaultCode(profile, skill);
            if (defaultCode != null) target = resolveApprenticeWork(profile, skill, defaultCode, config, true);
        }
        if (allowOp(userId, opId)) {
            profile.player.setCoins(clampCoins(nz(profile.player.getCoins()) - fee));
            HomesteadApprentice row = new HomesteadApprentice();
            row.setUserId(userId);
            row.setSkillCode(skill);
            row.setLevel(skillOf(profile, skill).getLevel());
            row.setHiredAt(fromMillis(Instant.now().toEpochMilli()));
            row.setLastSettleAt(fromMillis(Instant.now().toEpochMilli()));
            row.setTier(chosenTier);
            Map<String, Integer> ranks = new LinkedHashMap<>();
            int freeRank = chosenTier - 1;
            for (String track : APPRENTICE_TRACKS) {
                ranks.put(track, Math.min(ApprenticeConst.maxRank(track), freeRank));
            }
            row.setUpgrades(writeApprenticeUpgrades(ranks));
            row.setWorkDay(LocalDate.now(ZONE).toString());
            row.setWorkUsedMs(0L);
            ApprenticeState state = new ApprenticeState();
            if (target != null) {
                state.action = target.code;
                state.config = config;
            }
            writeApprenticeState(row, state);
            apprenticeMapper.insert(row);
            profile.apprentices.add(row);
            playerMapper.updateProgress(profile.player);
        }
        Map<String, Object> out = new LinkedHashMap<>(snapshot(profile, settle));
        Map<String, Object> receipt = new LinkedHashMap<>();
        receipt.put("skill", skill);
        receipt.put("tier", chosenTier);
        receipt.put("coins", fee);
        out.put("apprenticeHire", receipt);
        return out;
    }

    /** 解雇前按同一事务内的结算结果收取产出，避免确认弹窗打开期间又产出了一批。 */
    @Transactional
    public Map<String, Object> dismissApprentice(Long userId, Long familyId, String skillCode, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        String skill = skillCode == null ? "" : skillCode.trim().toUpperCase(Locale.ROOT);
        HomesteadApprentice row = apprenticeRow(profile, skill);
        if (row == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "这门技能还没有学徒");
        }
        Map<String, Long> taken = Map.of();
        if (allowOp(userId, opId)) {
            taken = new LinkedHashMap<>(readApprenticeState(row).items);
            if (!taken.isEmpty()) applyItems(profile, taken, Map.of());
            apprenticeMapper.deleteById(row.getId());
            profile.apprentices.remove(row);
        }
        Map<String, Object> out = new LinkedHashMap<>(snapshot(profile, settle));
        Map<String, Object> receipt = new LinkedHashMap<>();
        receipt.put("skill", skill);
        receipt.put("items", apprenticeItems(taken));
        out.put("apprenticeDismiss", receipt);
        return out;
    }

    /** 收取学徒产出:把 pending 一次性入背包,保留当前派工、进度与当日工时额度 */
    @Transactional
    public Map<String, Object> collectApprentice(Long userId, Long familyId, String skillCode, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        String skill = skillCode == null ? "" : skillCode.trim().toUpperCase(Locale.ROOT);
        HomesteadApprentice row = apprenticeRow(profile, skill);
        if (row == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "这门技能还没有学徒");
        }
        return collectApprentices(profile, settle, List.of(row), skill, opId);
    }

    @Transactional
    public Map<String, Object> collectAllApprentices(Long userId, Long familyId, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        return collectApprentices(profile, settle, profile.apprentices, "ALL", opId);
    }

    /** 单收和全收都只结算一次。同一种材料合并入库，清空时保留每门学徒的派工与工期进度。 */
    private Map<String, Object> collectApprentices(Profile profile, HomesteadEngine.SettleResult settle,
            List<HomesteadApprentice> rows, String skill, String opId) {
        var pending = new LinkedHashMap<String, Long>();
        record Withdrawal(HomesteadApprentice row, ApprenticeState state) {}
        var ready = new ArrayList<Withdrawal>();
        for (var row : rows) {
            var state = readApprenticeState(row);
            if (state.items.isEmpty()) continue;
            ready.add(new Withdrawal(row, state));
            state.items.forEach((item, qty) -> {
                if (qty != null && qty > 0) pending.merge(item, qty, Long::sum);
            });
        }
        if (pending.isEmpty()) throw new BizException(ResultCode.BAD_REQUEST, "学徒还没有攒下产出");
        if (allowOp(profile.player.getUserId(), opId)) {
            applyItems(profile, pending, Map.of());
            for (var entry : ready) {
                entry.state().items.clear();
                writeApprenticeState(entry.row(), entry.state());
                apprenticeMapper.updateById(entry.row());
            }
        } else {
            pending.clear();
        }
        var out = new LinkedHashMap<>(snapshot(profile, settle));
        out.put("apprenticeCollect", Map.of("skill", skill, "items", apprenticeItems(pending)));
        return out;
    }

    private List<Map<String, Object>> apprenticeItems(Map<String, Long> items) {
        return items.entrySet().stream().filter(e -> e.getValue() != null && e.getValue() > 0)
                .map(e -> Map.<String, Object>of("item", e.getKey(), "qty", e.getValue())).toList();
    }

    /** 直接派工:换目标/改强化参数不会重置已经用掉的工作时长,只清掉当前这一轮的读条余量。 */
    @Transactional
    public Map<String, Object> assignApprentice(Long userId, Long familyId, String skillCode, String actionCode, String opId) {
        return assignApprentice(userId, familyId, skillCode, actionCode, null, null, null, null, opId);
    }

    @Transactional
    public Map<String, Object> assignApprentice(Long userId, Long familyId, String skillCode, String actionCode,
                                                Integer targetLevel, Boolean charm, Integer minProtectLevel,
                                                String protectJson, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        String skill = skillCode == null ? "" : skillCode.trim().toUpperCase(Locale.ROOT);
        HomesteadApprentice row = apprenticeRow(profile, skill);
        if (row == null) throw new BizException(ResultCode.BAD_REQUEST, "这门技能还没有学徒");
        if (!apprenticeCategoryOpen(profile, skill)) {
            throw new BizException(ResultCode.BAD_REQUEST, apprenticeCategoryLockMessage(skill));
        }
        Map<String, Object> config = new LinkedHashMap<>();
        if (targetLevel != null) config.put("targetLevel", targetLevel);
        if (charm != null) config.put("charm", charm);
        if (minProtectLevel != null) config.put("minProtectLevel", minProtectLevel);
        if (protectJson != null && !protectJson.isBlank()) {
            try {
                config.put("protect", objectMapper.readValue(protectJson,
                        new TypeReference<List<Map<String, Object>>>() {}));
            } catch (Exception e) {
                throw new BizException(ResultCode.BAD_REQUEST, "保护材料格式不正确");
            }
        }
        ApprenticeWorkSpec spec = resolveApprenticeWork(profile, skill, actionCode, config, true);
        if (spec == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "请为学徒选择工作");
        }
        var state = readApprenticeState(row);
        if (allowOp(userId, opId)) {
            boolean changed = !java.util.Objects.equals(state.action, spec.code)
                    || !java.util.Objects.equals(state.config, config)
                    || row.getPipelineId() != null;
            state.action = spec.code;
            state.config = new LinkedHashMap<>(config);
            if (changed) {
                state.carryMs = 0L;
                row.setPipelineId(null);
            }
            state.stopReason = null;
            writeApprenticeState(row, state);
            row.setLastSettleAt(now());
            apprenticeMapper.updateById(row);
        }
        return snapshot(profile, settle);
    }

    /** 升级一名学徒的一条升级线;扣铜板、立刻生效,不打断当前工作。 */
    @Transactional
    public Map<String, Object> upgradeApprentice(Long userId, Long familyId, String skillCode, String trackCode, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        String skill = skillCode == null ? "" : skillCode.trim().toUpperCase(Locale.ROOT);
        HomesteadApprentice row = apprenticeRow(profile, skill);
        if (row == null) throw new BizException(ResultCode.BAD_REQUEST, "这门技能还没有学徒");
        String track = trackCode == null ? "" : trackCode.trim().toUpperCase(Locale.ROOT);
        if (!APPRENTICE_TRACKS.contains(track)) {
            throw new BizException(ResultCode.BAD_REQUEST, "没有这条升级线");
        }
        Map<String, Integer> ranks = readApprenticeUpgrades(row);
        int rank = ranks.getOrDefault(track, 0);
        if (rank >= ApprenticeConst.maxRank(track)) {
            throw new BizException(ResultCode.BAD_REQUEST, "这条升级线已经满级");
        }
        long cost = ApprenticeConst.upgradeCost(track, rank);
        if (nz(profile.player.getCoins()) < cost) {
            throw new BizException(ResultCode.BAD_REQUEST, "铜板不够升级");
        }
        int newRank = rank + 1;
        if (allowOp(userId, opId)) {
            profile.player.setCoins(clampCoins(nz(profile.player.getCoins()) - cost));
            ranks.put(track, newRank);
            row.setUpgrades(writeApprenticeUpgrades(ranks));
            apprenticeMapper.updateById(row);
            playerMapper.updateProgress(profile.player);
        }
        Map<String, Object> out = new LinkedHashMap<>(snapshot(profile, settle));
        Map<String, Object> receipt = new LinkedHashMap<>();
        receipt.put("skill", skill);
        receipt.put("track", track);
        receipt.put("rank", newRank);
        receipt.put("coins", cost);
        out.put("apprenticeUpgrade", receipt);
        return out;
    }

    /** 把学徒绑定到流水线;学徒只会执行与自己技能相符的步骤并按顺序轮转。 */
    @Transactional
    public Map<String, Object> assignApprenticePipeline(Long userId, Long familyId, String skillCode,
                                                        Long pipelineId, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        String skill = skillCode == null ? "" : skillCode.trim().toUpperCase(Locale.ROOT);
        HomesteadApprentice row = apprenticeRow(profile, skill);
        if (row == null) throw new BizException(ResultCode.BAD_REQUEST, "这门技能还没有学徒");
        if (!apprenticeCategoryOpen(profile, skill)) {
            throw new BizException(ResultCode.BAD_REQUEST, apprenticeCategoryLockMessage(skill));
        }
        if (!pipelineOpen(profile)) {
            throw new BizException(ResultCode.BAD_REQUEST, "学堂 7 级才开启流水线");
        }
        Map<String, Object> pipeline = pipelineById(profile, pipelineId);
        if (pipeline == null) throw new BizException(ResultCode.BAD_REQUEST, "流水线不存在");
        if (pipelineMatchingSteps(pipeline, skill).isEmpty()) {
            throw new BizException(ResultCode.BAD_REQUEST, "这条流水线里没有这门手艺的步骤");
        }
        if (allowOp(userId, opId)) {
            ApprenticeState state = readApprenticeState(row);
            state.carryMs = 0L;
            state.pipelineStep = 0;
            state.stopReason = null;
            row.setPipelineId(pipelineId);
            writeApprenticeState(row, state);
            row.setLastSettleAt(now());
            apprenticeMapper.updateById(row);
        }
        return snapshot(profile, settle);
    }

    /** 扩充流水线数量:学堂 7 级开放,初始 1 条,最多 6 条。 */
    @Transactional
    public Map<String, Object> expandPipeline(Long userId, Long familyId, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        if (!pipelineOpen(profile)) {
            throw new BizException(ResultCode.BAD_REQUEST, "学堂 7 级才开启流水线");
        }
        HomesteadApprenticeMeta meta = apprenticeMeta(profile);
        int level = nzInt(meta.getPipelineLevel());
        if (level >= HomesteadConst.APPRENTICE_PIPELINE_MAX_LEVEL) {
            throw new BizException(ResultCode.BAD_REQUEST, "流水线数量已经扩到上限");
        }
        long cost = HomesteadConst.APPRENTICE_PIPELINE_COSTS[level];
        if (nz(profile.player.getCoins()) < cost) {
            throw new BizException(ResultCode.BAD_REQUEST, "铜板不够扩充流水线");
        }
        if (allowOp(userId, opId)) {
            profile.player.setCoins(clampCoins(nz(profile.player.getCoins()) - cost));
            meta.setPipelineLevel(level + 1);
            saveApprenticeMeta(profile, meta);
            playerMapper.updateProgress(profile.player);
        }
        Map<String, Object> out = new LinkedHashMap<>(snapshot(profile, settle));
        out.put("apprenticePipelineExpand", Map.of("level", level + 1, "coins", cost));
        return out;
    }

    /** 保存一条流水线(步骤按技能执行,配置随步骤保存)或更新已有流水线。 */
    @Transactional
    public Map<String, Object> savePipeline(Long userId, Long familyId, Long id, String name,
                                            List<Map<String, Object>> rawSteps, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        if (!pipelineOpen(profile)) {
            throw new BizException(ResultCode.BAD_REQUEST, "学堂 7 级才开启流水线");
        }
        if (rawSteps == null || rawSteps.isEmpty()) {
            throw new BizException(ResultCode.BAD_REQUEST, "流水线至少要有一个步骤");
        }
        if (rawSteps.size() > 12) {
            throw new BizException(ResultCode.BAD_REQUEST, "一条流水线最多 12 个步骤");
        }
        List<Map<String, Object>> steps = new ArrayList<>();
        for (Map<String, Object> raw : rawSteps) {
            if (raw == null) throw new BizException(ResultCode.BAD_REQUEST, "流水线步骤格式不正确");
            String stepSkill = String.valueOf(raw.getOrDefault("skill", "")).trim().toUpperCase(Locale.ROOT);
            String action = String.valueOf(raw.getOrDefault("action", "")).trim();
            SkillDef def = content.skill(stepSkill);
            if (def == null || !content.activeSkill(stepSkill)) {
                throw new BizException(ResultCode.BAD_REQUEST, "流水线里有未知技能");
            }
            if (action.isBlank()) {
                throw new BizException(ResultCode.BAD_REQUEST, "流水线步骤缺少工作目标");
            }
            Map<String, Object> config = new LinkedHashMap<>();
            Object rawConfig = raw.get("config");
            if (rawConfig instanceof Map<?, ?> map) {
                for (Map.Entry<?, ?> e : map.entrySet()) {
                    config.put(String.valueOf(e.getKey()), e.getValue());
                }
            }
            // 保存时校验工作码/参数格式;等级、库存等运行时再检查,方便预先编排后续步骤。
            resolveApprenticeWork(profile, stepSkill, action, config, false);
            Map<String, Object> step = new LinkedHashMap<>();
            step.put("skill", stepSkill);
            step.put("action", action);
            step.put("config", config);
            steps.add(step);
        }
        HomesteadApprenticeMeta meta = apprenticeMeta(profile);
        List<Map<String, Object>> pipelines = readPipelines(profile);
        Map<String, Object> saved;
        if (id == null || id <= 0) {
            int maxSlots = HomesteadConst.APPRENTICE_PIPELINE_BASE_SLOTS + nzInt(meta.getPipelineLevel());
            if (pipelines.size() >= maxSlots) {
                throw new BizException(ResultCode.BAD_REQUEST, "流水线数量已满,先扩充流水线数量");
            }
            long newId = 1L;
            for (Map<String, Object> row : pipelines) {
                newId = Math.max(newId, nz(asLong(row.get("id"))) + 1);
            }
            saved = new LinkedHashMap<>();
            saved.put("id", newId);
            saved.put("name", sanitizePipelineName(name));
            saved.put("steps", steps);
        } else {
            Map<String, Object> existing = pipelines.stream()
                    .filter(row -> nz(asLong(row.get("id"))) == id).findFirst().orElse(null);
            if (existing == null) throw new BizException(ResultCode.BAD_REQUEST, "流水线不存在");
            pipelines.remove(existing);
            saved = new LinkedHashMap<>();
            saved.put("id", id);
            saved.put("name", sanitizePipelineName(name));
            saved.put("steps", steps);
        }
        pipelines.add(saved);
        if (allowOp(userId, opId)) {
            writePipelines(profile, meta, pipelines);
        }
        Map<String, Object> out = new LinkedHashMap<>(snapshot(profile, settle));
        out.put("apprenticePipeline", saved);
        return out;
    }

    private String sanitizePipelineName(String name) {
        String value = name == null ? "" : name.trim();
        if (value.isEmpty()) value = "流水线";
        return value.length() <= 40 ? value : value.substring(0, 40);
    }

    /** 删除流水线;绑在这条流水线上的学徒会回到空闲状态,产出和当日工时保留。 */
    @Transactional
    public Map<String, Object> deletePipeline(Long userId, Long familyId, Long id, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        if (!pipelineOpen(profile)) {
            throw new BizException(ResultCode.BAD_REQUEST, "学堂 7 级才开启流水线");
        }
        List<Map<String, Object>> pipelines = readPipelines(profile);
        Map<String, Object> pipeline = pipelines.stream()
                .filter(row -> nz(asLong(row.get("id"))) == (id == null ? 0L : id)).findFirst().orElse(null);
        if (pipeline == null) throw new BizException(ResultCode.BAD_REQUEST, "流水线不存在");
        HomesteadApprenticeMeta meta = apprenticeMeta(profile);
        if (allowOp(userId, opId)) {
            pipelines.remove(pipeline);
            writePipelines(profile, meta, pipelines);
            for (HomesteadApprentice row : profile.apprentices) {
                if (id.equals(row.getPipelineId())) {
                    row.setPipelineId(null);
                    ApprenticeState state = readApprenticeState(row);
                    state.pipelineStep = 0;
                    writeApprenticeState(row, state);
                    apprenticeMapper.updateById(row);
                }
            }
        }
        Map<String, Object> out = new LinkedHashMap<>(snapshot(profile, settle));
        out.put("apprenticePipelineDelete", Map.of("id", id == null ? 0L : id));
        return out;
    }

    // ---------------------------------------------------------------- 技能周常

    /**
     * 周常行按需建:读档时只留当前 ISO 周,上周的行整批删掉(不保留历史);
     * 本周缺哪门补哪门,目标次数取 quests.json 的 weekly 段。周一零点换周。
     */
    private void ensureWeekly(Profile profile) {
        QuestDef.Weekly config = content.weeklyContent();
        if (config == null || config.skills().isEmpty()) {
            profile.weekly.clear();
            return;
        }
        String week = QuestBoard.weekKey(LocalDate.now(ZONE));
        List<HomesteadWeekly> stale = new ArrayList<>();
        for (HomesteadWeekly row : profile.weekly) {
            if (!week.equals(row.getWeekKey())) stale.add(row);
        }
        if (!stale.isEmpty()) {
            weeklyMapper.delete(new LambdaQueryWrapper<HomesteadWeekly>()
                    .eq(HomesteadWeekly::getUserId, profile.player.getUserId())
                    .ne(HomesteadWeekly::getWeekKey, week));
            profile.weekly.removeAll(stale);
        }
        Set<String> present = new HashSet<>();
        for (HomesteadWeekly row : profile.weekly) present.add(row.getSkillCode());
        for (QuestDef.WeeklyTarget target : config.skills()) {
            if (!present.add(target.skill())) continue;
            HomesteadWeekly row = new HomesteadWeekly();
            row.setUserId(profile.player.getUserId());
            row.setSkillCode(target.skill());
            row.setWeekKey(week);
            row.setTarget(target.target());
            row.setProgress(0);
            row.setClaimed(0);
            weeklyMapper.insert(row);
            profile.weekly.add(row);
        }
        carryServiceWeekly(profile, HomesteadTrade.CONVERT, HomesteadTrade.TRADE);
        carryServiceWeekly(profile, "SALVAGE", HomesteadTrade.ENHANCE);
        // 历史周常只存技能与次数。整行折入一项现役周常，保留领取标记，避免一份奖励被分领两次。
        carryServiceWeekly(profile, "FISHERY", "COOKING");
        carryServiceWeekly(profile, "DAIRY", "COOKING");
        carryServiceWeekly(profile, "MILL", "BREWING");
    }

    private void carryServiceWeekly(Profile profile, String retired, String replacement) {
        var previous = weeklyRow(profile, retired);
        var current = weeklyRow(profile, replacement);
        if (previous == null || current == null) return;
        int target = Math.max(1, nzInt(current.getTarget()));
        int carry = (int) Math.min(target, (long) nzInt(previous.getProgress()) * target
                / Math.max(1, nzInt(previous.getTarget())));
        int progress = Math.max(nzInt(current.getProgress()), carry);
        int claimed = Math.max(nzInt(current.getClaimed()), nzInt(previous.getClaimed()));
        if (progress != nzInt(current.getProgress()) || claimed != nzInt(current.getClaimed())) {
            current.setProgress(progress);
            current.setClaimed(claimed);
            weeklyMapper.updateById(current);
        }
    }

    /** 动作/服务完成若干次就累加一门技能的周常进度;到目标封顶,已领取就不再累加 */
    private void advanceWeekly(Profile profile, String skillCode, long completions) {
        if (skillCode == null || completions <= 0) return;
        HomesteadWeekly row = weeklyRow(profile, HomesteadTrade.sharedServiceSkill(skillCode));
        if (row == null || nzInt(row.getClaimed()) != 0) return;
        int target = Math.max(1, nzInt(row.getTarget()));
        int progress = nzInt(row.getProgress());
        if (progress >= target) return;
        row.setProgress((int) Math.min(target, progress + completions));
        weeklyMapper.updateById(row);
    }

    /** 本周某门技能的周常行(跨周后旧行已被清掉,取不到就是本周还没有) */
    private HomesteadWeekly weeklyRow(Profile profile, String skillCode) {
        String week = QuestBoard.weekKey(LocalDate.now(ZONE));
        for (HomesteadWeekly row : profile.weekly) {
            if (skillCode != null && skillCode.equals(row.getSkillCode()) && week.equals(row.getWeekKey())) {
                return row;
            }
        }
        return null;
    }

    private QuestDef.WeeklyTarget weeklyTarget(String skillCode) {
        QuestDef.Weekly weekly = content.weeklyContent();
        if (weekly == null) return null;
        for (QuestDef.WeeklyTarget target : weekly.skills()) {
            if (target.skill().equals(skillCode)) return target;
        }
        return null;
    }

    /**
     * 领取本周某门技能的周常奖励:本门经验 + 任务水晶,采集/加工再给一件本门稀有引子。
     * 未完成、本周已领、配置里没有这门技能都直接拒;opId 幂等。
     */
    @Transactional
    public Map<String, Object> claimWeekly(Long userId, Long familyId, String skillCode, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        String skill = HomesteadTrade.sharedServiceSkill(skillCode == null ? "" : skillCode.trim().toUpperCase(Locale.ROOT));
        boolean all = "ALL".equals(skill);
        QuestDef.Weekly weekly = content.weeklyContent();
        if (weekly == null || (!all && weeklyTarget(skill) == null)) {
            throw new BizException(ResultCode.BAD_REQUEST, "这门技能没有周常委托");
        }
        // 先按同一快照算完全部报价，不能因遍历顺序让后领取的手艺突然多拿经验。
        int highest = weeklyBestLevel(profile);
        List<WeeklyPayout> payouts = new ArrayList<>();
        for (var target : weekly.skills()) {
            if (!all && !target.skill().equals(skill)) continue;
            var row = weeklyRow(profile, target.skill());
            if (row == null || nzInt(row.getClaimed()) != 0 || nzInt(row.getProgress()) < Math.max(1, nzInt(row.getTarget()))) {
                if (all) continue;
                if (row == null) throw new BizException(ResultCode.BAD_REQUEST, "本周这门技能的委托还没建立");
                if (nzInt(row.getClaimed()) != 0) throw new BizException(ResultCode.BAD_REQUEST, "本周这门技能的委托已经领过了");
                throw new BizException(ResultCode.BAD_REQUEST, "本周这门技能的委托还没完成");
            }
            payouts.add(weeklyPayout(profile, row, target, highest));
        }
        if (payouts.isEmpty() || !allowOp(userId, opId)) return snapshot(profile, settle);
        Map<String, Long> gained = new LinkedHashMap<>();
        long xp = 0;
        int crystals = weekly.crystal() * payouts.size();
        if (crystals > 0) gained.put(QuestDef.TASK_CRYSTAL, (long) crystals);
        for (var payout : payouts) {
            String item = payout.target().item();
            if (item != null && !item.isBlank()) gained.merge(item, 1L, Long::sum);
            grantServiceExperience(profile, skillOf(profile, payout.target().skill()), payout.xp());
            xp += payout.xp();
            payout.row().setClaimed(1);
            weeklyMapper.updateById(payout.row());
        }
        if (!gained.isEmpty()) applyItems(profile, gained, Map.of());
        Map<String, Object> out = new LinkedHashMap<>(snapshot(profile, settle));
        Map<String, Object> receipt = new LinkedHashMap<>();
        receipt.put("skill", skill);
        receipt.put("xp", Math.toIntExact(xp));
        receipt.put("crystal", crystals);
        receipt.put("item", all ? null : payouts.getFirst().target().item());
        receipt.put("count", payouts.size());
        receipt.put("items", gained);
        out.put("weeklyClaim", receipt);
        return out;
    }

    private record WeeklyPayout(HomesteadWeekly row, QuestDef.WeeklyTarget target, int xp, int extra) {}

    private int weeklyBestLevel(Profile profile) {
        return content.weeklyContent().skills().stream()
                .mapToInt(target -> skillOf(profile, target.skill()).getLevel()).max().orElse(1);
    }

    /** 练到 50 级后，落后每级补下一级经验的 0.5%，最多补四分之一级。只算现役生活技能。 */
    private WeeklyPayout weeklyPayout(Profile profile, HomesteadWeekly row, QuestDef.WeeklyTarget target, int highest) {
        int goal = row == null ? target.target() : Math.max(1, nzInt(row.getTarget()));
        int base = weeklyExperience(profile, target.skill(), goal, nzInt(target.xp()));
        HomesteadSkill skill = skillOf(profile, target.skill());
        int level = skill.getLevel();
        int gap = highest < 50 ? 0 : Math.clamp(highest - level, 0, 50);
        long amount = base + (long) content.xpForNextLevel(level) * gap / 200L;
        int actual = Math.toIntExact(creditableExperience(skill, amount));
        return new WeeklyPayout(row, target, actual, actual - base);
    }

    /**
     * 周常经验 = 目标次数 × 本门单件经验 × 3,等于把一周的委托量按同档动作的节奏折成三倍经验:
     * 计时技能取该级已解锁的最后一个动作,服务门取同工同酬的单件经验(V17.5),随等级与阶位自动放大;
     * 内容里的 xp 只当下限,避免早期目标少时被三倍放大后仍低于原 320–520 的数值。
     */
    private int weeklyExperience(Profile profile, String skillCode, int target, int configured) {
        HomesteadSkill skill = skillOf(profile, skillCode);
        long perUnit = HomesteadServiceTime.supports(skillCode)
                ? content.serviceXpPerItem(skillCode, HomesteadTier.of(skill.getLevel()))
                : content.timedXpAt(skillCode, skill.getLevel());
        long reward = Math.max(configured, perUnit * Math.max(1, target) * WEEKLY_XP_BONUS);
        return (int) Math.min(creditableExperience(skill, reward), Integer.MAX_VALUE);
    }

    /** 每个现役技能列出本周的进度、目标、奖励和领取状态。 */
    private Map<String, Object> weeklyView(Profile profile) {
        QuestDef.Weekly config = content.weeklyContent();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("weekKey", QuestBoard.weekKey(LocalDate.now(ZONE)));
        out.put("resetsAt", nextWeekStartMs());
        out.put("crystal", config == null ? 0 : config.crystal());
        List<Map<String, Object>> rows = new ArrayList<>();
        if (config != null) {
            int highest = weeklyBestLevel(profile);
            for (QuestDef.WeeklyTarget target : config.skills()) {
                HomesteadWeekly row = weeklyRow(profile, target.skill());
                Map<String, Object> one = new LinkedHashMap<>();
                one.put("skill", target.skill());
                int goal = row == null ? target.target() : nzInt(row.getTarget());
                one.put("target", goal);
                one.put("progress", row == null ? 0 : nzInt(row.getProgress()));
                one.put("claimed", row != null && nzInt(row.getClaimed()) != 0);
                WeeklyPayout payout = weeklyPayout(profile, row, target, highest);
                one.put("xp", payout.xp());
                one.put("extraXp", payout.extra());
                one.put("item", target.item());
                rows.add(one);
            }
        }
        out.put("rows", rows);
        return out;
    }

    /** 下一个周一零点(周常换周时刻) */
    private static long nextWeekStartMs() {
        LocalDate today = LocalDate.now(ZONE);
        return today.plusDays(8 - today.getDayOfWeek().getValue())
                .atStartOfDay(ZONE).toInstant().toEpochMilli();
    }

    /** 领取对局日志(前端播放完调用一次;id 不匹配时不动,防把新开的一局清掉) */
    @Transactional
    public Map<String, Object> ackBattle(Long userId, Long familyId, String id) {
        Profile profile = load(userId, familyId);
        // 与工作回执一致，结算留给下一次可见的状态响应。
        String stored = profile.player.getBattleLog();
        if (stored != null) {
            String storedId = null;
            try {
                Map<String, Object> log = objectMapper.readValue(stored, new TypeReference<Map<String, Object>>() {});
                storedId = log.get("id") == null ? null : String.valueOf(log.get("id"));
            } catch (RuntimeException ignored) {
                // 日志坏掉就不再比对,直接清掉
            }
            if (id == null || id.isBlank() || id.equals(storedId)) {
                profile.player.setBattleLog(null);
                playerMapper.updateProgress(profile.player);
            }
        }
        return snapshot(profile, null);
    }

    /** 保存配装的统一技能栏；旧客户端仍可携带武器流派参数 */
    @Transactional
    public Map<String, Object> saveCombatSlots(Long userId, Long familyId, String school, List<String> slots, String opId) {
        return saveCombatSlots(userId, familyId, school, slots, null, opId);
    }

    @Transactional
    public Map<String, Object> saveCombatSlots(Long userId, Long familyId, String school, List<String> slots,
                                             List<HomesteadCombatBook.Trigger> triggers, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        if (school != null && !HomesteadCombatBook.SCHOOLS.contains(school)) {
            throw new BizException(ResultCode.BAD_REQUEST, "没有这个流派");
        }
        List<String> codes = slots == null ? List.of() : slots;
        if (triggers != null) {
            if (triggers.size() > codes.size()) throw new BizException(ResultCode.BAD_REQUEST, "触发条件超出技能栏");
            for (int i = 0; i < triggers.size(); i++) {
                var trigger = triggers.get(i);
                if (trigger == null || !trigger.valid()) throw new BizException(ResultCode.BAD_REQUEST, "请选择有效的触发条件");
                if ("ON_CONTROL".equals(trigger.kind()) && !"COMMON_CLEANSE".equals(codes.get(i)))
                    throw new BizException(ResultCode.BAD_REQUEST, "受控时触发仅适用于解控技能");
            }
        }
        if (codes.size() > HomesteadCombatBook.MAX_SLOTS) {
            throw new BizException(ResultCode.BAD_REQUEST, "技能栏最多放 5 个技能");
        }
        Set<String> seen = new HashSet<>();
        for (String code : codes) {
            BattleSkillDef def = content.battleSkill(code);
            if (!HomesteadCombatBook.canSlot(def)) {
                throw new BizException(ResultCode.BAD_REQUEST, "这个技能不能放进这个技能栏");
            }
            if (def.reqLevel() > skillGate(profile, def)) {
                throw new BizException(ResultCode.BAD_REQUEST, "这个技能还没有解锁");
            }
            if (!profile.combatBook.learned(code)) {
                throw new BizException(ResultCode.BAD_REQUEST, "这个技能还没有学会");
            }
            if (!seen.add(code)) {
                throw new BizException(ResultCode.BAD_REQUEST, "同一个技能只能占一个槽位");
            }
        }
        if (allowOp(userId, opId)) {
            profile.combatBook.setBar(codes, triggers);
            profile.player.setCombatSkills(profile.combatBook.write(objectMapper));
            playerMapper.updateProgress(profile.player);
        }
        return snapshot(profile, settle);
    }

    /**
     * 用技能书学一个技能:书在背包里(学会扣 1 本),还要满足对应流派的等级门槛。
     * 近战/远程/道法看各自那一维;防御看气;通用看三门武器流派里最高的一门;被动看七维中最高的一项。
     */
    @Transactional
    public Map<String, Object> learnCombatSkill(Long userId, Long familyId, String code, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        BattleSkillDef def = content.battleSkill(code);
        if (def == null || BattleSkillDef.SCHOOL_MONSTER.equals(def.school())) {
            throw new BizException(ResultCode.BAD_REQUEST, "没有这个技能");
        }
        boolean study = profile.combatBook.learned(code);
        if (study && profile.combatBook.levelOf(code) >= content.battleMaxLevel()) {
            throw new BizException(ResultCode.BAD_REQUEST, "这个技能已满级");
        }
        int gate = skillGate(profile, def);
        if (def.reqLevel() > gate) {
            throw new BizException(ResultCode.BAD_REQUEST,
                    skillGateLabel(def) + "要到 " + def.reqLevel() + " 级才能学这个技能");
        }
        String book = HomesteadCombatBook.bookCode(code);
        boolean owned = profile.items.stream().anyMatch(row -> book.equals(row.getItemCode()) && nz(row.getQty()) > 0);
        if (!owned) {
            throw new BizException(ResultCode.BAD_REQUEST, "背包里还没有这本技能书");
        }
        if (allowOp(userId, opId)) {
            applyItems(profile, Map.of(), Map.of(book, 1L));
            if (study) {
                profile.combatBook.grant(Map.of(code, HomesteadCombatBook.BOOK_XP), content);
                if (profile.combatBook.levelOf(code) >= content.battleMaxLevel()) profile.campaign.practice.remove(code);
                profile.player.setCombatJournal(profile.campaign.write());
            } else profile.combatBook.learn(code);
            profile.player.setCombatSkills(profile.combatBook.write(objectMapper));
            playerMapper.updateProgress(profile.player);
        }
        return snapshot(profile, settle);
    }

    private JobOutcome applyServiceUnits(Profile profile, ServiceJob job, int units, long nowMs) {
        Map<String, Object> summary = new LinkedHashMap<>();
        if (units <= 0 || job.kind() == null) {
            return new JobOutcome(0, true, "UNKNOWN", summary);
        }
        return switch (job.kind()) {
            case HomesteadServiceTime.CONVERT -> convertUnits(profile, job, units, summary);
            case HomesteadServiceTime.TRADE -> tradeUnits(profile, job, units, summary);
            case HomesteadServiceTime.ENHANCE -> enhanceUnits(profile, job, units, summary);
            case HomesteadServiceTime.SALVAGE -> dismantleUnit(profile, job, summary);
            case HomesteadServiceTime.DUNGEON -> dungeonUnit(profile, job, summary);
            case HomesteadServiceTime.EXCHANGE -> exchangeUnit(profile, job, summary);
            case HomesteadServiceTime.REDEEM -> redeemUnit(profile, job, summary);
            case HomesteadServiceTime.TOOL -> craftToolUnits(profile, job, units, summary);
            case HomesteadServiceTime.GEAR -> craftGearUnits(profile, job, units, summary);
            case HomesteadServiceTime.HAND -> craftHandUnits(profile, job, units, summary);
            default -> new JobOutcome(0, true, "UNKNOWN", summary);
        };
    }

    /** 换物:按阶位收手续费,逐件扣;背包/铜板不足即停(已完成的部分照常入账) */
    private JobOutcome convertUnits(Profile profile, ServiceJob job, int units, Map<String, Object> summary) {
        String itemCode = job.target();
        Map<String, Object> extra = job.extra() == null ? Map.of() : job.extra();
        if (extra.get("targetItemCode") instanceof String target) {
            return directedSwapUnits(profile, job, units, summary, target, extra);
        }
        List<String> pool = randomSwapPool(itemCode);
        if (pool.isEmpty()) {
            return new JobOutcome(0, true, "MISSING", summary);
        }
        int tier = Math.max(1, content.tierOfItem(itemCode));
        HomesteadBonus.Bonus svc = serviceBonus(profile, HomesteadTrade.CONVERT);
        long fee = HomesteadTrade.swapFee(tier);
        if (svc.saveBp() > 0) {
            fee = fee * (HomesteadConst.BP_BASE - svc.saveBp()) / HomesteadConst.BP_BASE;
        }
        long coins = nz(profile.player.getCoins());
        int affordableByCoins = fee <= 0 ? units : (int) Math.min(units, coins / fee);
        int have = (int) Math.min(Integer.MAX_VALUE, itemQty(profile, itemCode));
        int batch = Math.min(affordableByCoins, have);
        if (batch <= 0) {
            return new JobOutcome(0, true, have <= 0 ? "MATERIALS" : "COINS", summary);
        }
        HomesteadSkill skill = skillOf(profile, HomesteadTrade.CONVERT);
        HomesteadEnhanceStat stat = enhanceStatOf(profile, profile.player.getUserId(), OWNER_SERVICE, HomesteadTrade.CONVERT);
        List<HomesteadTrade.SwapRun> rolls = HomesteadTrade.swapRuns(profile.player.getUserId(), nz(stat.getAttemptSeq()),
                skill.getLevel(), tier, batch, pool, serviceHandBonus(profile),
                (int) Math.min(Integer.MAX_VALUE, svc.sellBonusBp()));
        int base = (int) serviceSharesBefore(profile, job);
        Map<String, Long> gained = new LinkedHashMap<>();
        int successes = 0;
        List<ServiceRun> runs = new ArrayList<>(rolls.size());
        for (int i = 0; i < rolls.size(); i++) {
            HomesteadTrade.SwapRun roll = rolls.get(i);
            int no = base + i + 1;
            if (!roll.ok()) {
                runs.add(ServiceRun.of(no, false, Map.of()));
                continue;
            }
            successes++;
            long count = Math.min(roll.qty(), content.sellPrice(itemCode) / content.sellPrice(roll.item()));
            gained.merge(roll.item(), count, Long::sum);
            runs.add(ServiceRun.of(no, true, Map.of(roll.item(), count)));
        }
        int failed = batch - successes;
        long previousFailures = job.summary() == null ? 0L : asLong(job.summary().get("failed"));
        int returned = HomesteadTrade.swapRefund(previousFailures, failed);
        applyItems(profile, gained, Map.of(itemCode, (long) (batch - returned)));
        profile.player.setCoins(clampCoins(coins - fee * batch));
        Map<String, Long> finds = grantFind(profile, HomesteadServiceFind.CONVERT, tier, successes);
        Map<String, Long> essence = grantServiceEssence(profile, job, HomesteadTrade.TRADE, tier, batch, svc);
        recordServiceAttempts(stat, batch, failed);
        long xp = marketExperience(profile, skill, HomesteadTrade.CONVERT, tier, svc.xpBp(), runs);
        grantServiceExperience(profile, skill, xp);
        addSummaryCounts(summary, "gained", gained);
        addSummaryCounts(summary, "finds", finds);
        addSummaryCounts(summary, "essence", essence);
        addSummaryNumber(summary, "successes", successes);
        addSummaryNumber(summary, "failed", failed);
        addSummaryNumber(summary, "returned", returned);
        addSummaryNumber(summary, "spentCoins", fee * batch);
        addSummaryNumber(summary, "xp", xp);
        boolean stopped = batch < units;
        return new JobOutcome(batch, stopped, stopped ? (have <= batch ? "MATERIALS" : "COINS") : null, summary, runs);
    }

    private JobOutcome directedSwapUnits(Profile profile, ServiceJob job, int units, Map<String, Object> summary,
                                         String target, Map<String, Object> extra) {
        long sourceQty = asLong(extra.get("sourceQty"));
        long targetQty = asLong(extra.get("targetQty"));
        long fee = asLong(extra.get("coins"));
        boolean legacy = Boolean.TRUE.equals(extra.get("legacy"));
        if (sourceQty < 1 || targetQty < 1 || fee < 0 || (!legacy && fee == 0) || content.item(target) == null) {
            return new JobOutcome(0, true, "MISSING", summary);
        }
        String source = job.target();
        long eligible = itemQty(profile, source) / sourceQty;
        long affordable = fee == 0 ? Long.MAX_VALUE : nz(profile.player.getCoins()) / fee;
        int batch = (int) Math.min(units, Math.min(eligible, affordable));
        String shortfall = eligible <= affordable ? "MATERIALS" : "COINS";
        if (batch == 0) return new JobOutcome(0, true, shortfall, summary);

        var acquired = Map.of(target, targetQty * batch);
        var spent = Map.of(source, sourceQty * batch);
        applyItems(profile, acquired, spent);
        profile.player.setCoins(clampCoins(nz(profile.player.getCoins()) - fee * batch));
        int tier = content.tierOfItem(source);
        if (!legacy) {
            var bonus = serviceBonus(profile, HomesteadTrade.TRADE);
            HomesteadSkill trade = skillOf(profile, HomesteadTrade.TRADE);
            long unit = content.serviceXpPerItem(HomesteadTrade.CONVERT, tier, trade.getLevel());
            long xp = serviceXp(profile, HomesteadTrade.TRADE, unit * batch);
            grantServiceExperience(profile, trade, xp);
            addSummaryCounts(summary, "finds", grantFind(profile, HomesteadServiceFind.CONVERT, tier, batch));
            addSummaryCounts(summary, "essence", grantServiceEssence(profile, job, HomesteadTrade.TRADE, tier, batch, bonus));
            addSummaryNumber(summary, "xp", xp);
        }
        addSummaryCounts(summary, "gained", acquired);
        addSummaryCounts(summary, "consumed", spent);
        addSummaryNumber(summary, "spentCoins", fee * batch);
        addSummaryNumber(summary, "successes", batch);
        int base = (int) serviceSharesBefore(profile, job);
        List<ServiceRun> runs = new ArrayList<>(batch);
        for (int i = 1; i <= batch; i++) {
            runs.add(ServiceRun.of(base + i, true, Map.of(target, targetQty)));
        }
        return new JobOutcome(batch, batch < units, batch < units ? shortfall : null, summary, runs);
    }

    /**
     * 议价与旧版随机换物允许越阶。一批内跨阶时，下一件立即按新阶记经验。
     * 用同一批已掷出的结果试算过级点，最后一次性记账，避免离线整批一直按起始低阶结算。
     */
    private long marketExperience(Profile profile, HomesteadSkill skill, String kind, int tier,
                                  int xpBp, List<ServiceRun> runs) {
        int level = skill.getLevel();
        long next = content.xpForNextLevel(level) - nz(skill.getXp());
        long carry = xpCarry(profile, kind);
        long unit = content.serviceXpPerItem(kind, tier, level);
        long base = 0L;
        for (ServiceRun run : runs) {
            base += run.ok() ? unit : unit / 2;
            if (tier <= HomesteadTier.of(level)) continue;
            long earned = HomesteadEngine.xpGrant(base, xpBp, carry, 1L).xp();
            if (earned < next) continue;
            while (level < content.maxLevel() && earned >= next) {
                next += content.xpForNextLevel(++level);
            }
            unit = content.serviceXpPerItem(kind, tier, level);
        }
        return serviceXp(profile, kind, base);
    }

    /** 换钱(议价出售):逐件消耗背包物品,铜板与发现按件入账 */
    private JobOutcome tradeUnits(Profile profile, ServiceJob job, int units, Map<String, Object> summary) {
        String itemCode = job.target();
        ItemDef item = content.item(itemCode);
        if (item == null || item.sellPrice() <= 0) {
            return new JobOutcome(0, true, "MISSING", summary);
        }
        int have = (int) Math.min(Integer.MAX_VALUE, itemQty(profile, itemCode));
        int batch = Math.min(units, have);
        if (batch <= 0) {
            return new JobOutcome(0, true, "MATERIALS", summary);
        }
        int tier = Math.max(1, content.tierOfItem(itemCode));
        HomesteadSkill skill = skillOf(profile, HomesteadTrade.TRADE);
        HomesteadEnhanceStat stat = enhanceStatOf(profile, profile.player.getUserId(), OWNER_SERVICE, HomesteadTrade.TRADE);
        HomesteadBonus.Bonus svc = serviceBonus(profile, HomesteadTrade.TRADE);
        int premiumBp = serviceHandBonus(profile)
                + (int) Math.min(Integer.MAX_VALUE, svc.sellBonusBp());
        var deal = HomesteadTrade.bargainBatch(profile.player.getUserId(),
                nz(stat.getAttemptSeq()), skill.getLevel(), tier, batch, item.sellPrice(), premiumBp,
                svc.saveBp(), saleCarry(profile));
        if (deal.carryBp() == 0) clearSaleCredit(profile);
        var rolls = deal.runs();
        int base = (int) serviceSharesBefore(profile, job);
        int hits = 0;
        long coins = 0;
        long room = Math.max(0, HomesteadConst.MAX_COINS - nz(profile.player.getCoins()));
        List<ServiceRun> runs = new ArrayList<>(rolls.size());
        for (int i = 0; i < rolls.size(); i++) {
            HomesteadTrade.BargainRun roll = rolls.get(i);
            if (roll.hit()) hits++;
            long earned = Math.min(roll.coins(), room - coins);
            coins += earned;
            runs.add(new ServiceRun(base + i + 1, roll.hit(), Map.of(), earned, null, null));
        }
        int misses = batch - hits;
        applyItems(profile, Map.of(), Map.of(itemCode, (long) batch));
        profile.player.setCoins(clampCoins(nz(profile.player.getCoins()) + coins));
        profile.workCoins += coins;
        Map<String, Long> finds = grantFind(profile, HomesteadServiceFind.TRADE, tier, batch);
        Map<String, Long> essence = grantServiceEssence(profile, job, HomesteadTrade.TRADE, tier, batch, svc);
        recordServiceAttempts(stat, batch, misses);
        long xp = marketExperience(profile, skill, HomesteadTrade.TRADE, tier, svc.xpBp(), runs);
        grantServiceExperience(profile, skill, xp);
        addSummaryCounts(summary, "consumed", Map.of(itemCode, (long) batch));
        addSummaryCounts(summary, "finds", finds);
        addSummaryCounts(summary, "essence", essence);
        addSummaryNumber(summary, "coins", coins);
        addSummaryNumber(summary, "hits", hits);
        addSummaryNumber(summary, "misses", misses);
        addSummaryNumber(summary, "xp", xp);
        return new JobOutcome(batch, batch < units, batch < units ? "MATERIALS" : null, summary, runs);
    }

    /** 强化:按手推进;到顶/费用不足/对象消失即停(每一手都按开工时记下的护符与保护料口径) */
    private JobOutcome enhanceUnits(Profile profile, ServiceJob job, int units, Map<String, Object> summary) {
        Map<String, Object> extra = job.extra() == null ? Map.of() : job.extra();
        String ownerType = String.valueOf(extra.getOrDefault("ownerType", OWNER_GEAR));
        String ownerId = String.valueOf(extra.getOrDefault("ownerId", ""));
        String skill = java.util.Objects.toString(extra.getOrDefault("skill", HomesteadTrade.ENHANCE), null);
        int tier = (int) asLong(extra.getOrDefault("tier", 1));
        int protectionTier = (int) asLong(extra.getOrDefault("protectionTier", tier));
        boolean charm = Boolean.TRUE.equals(extra.get("charm"));
        int minProtectLevel = (int) asLong(extra.get("minProtectLevel"));
        List<ActionDef.ItemAmount> protect = itemAmounts(extra.get("protect"));
        int applied = 0;
        String reason = null;
        int from = -1;
        int to = 0;
        int base = (int) serviceSharesBefore(profile, job);
        HomesteadBonus.Bonus svc = serviceBonus(profile, skill);
        List<ServiceRun> runs = new ArrayList<>(Math.max(1, units));
        for (int i = 0; i < units; i++) {
            HomesteadGear gearRow = OWNER_GEAR.equals(ownerType) ? gearById(profile, parseId(ownerId)) : null;
            HomesteadTool tool = OWNER_TOOL.equals(ownerType) ? toolRow(profile, ownerId) : null;
            if (gearRow == null && tool == null) {
                reason = "MISSING";
                break;
            }
            int before = gearRow != null ? nzInt(gearRow.getEnhance()) : nzInt(tool.getEnhance());
            if (from < 0) {
                from = before;
            }
            EnhanceDef.Level costRow = enhanceStep(profile, before, gearRow);
            if (costRow == null || before >= content.maxEnhance()) {
                reason = "MAX";
                break;
            }
            String shortfall = serviceShortfall(profile, costRow.coins(), costRow.materials());
            if (shortfall != null) {
                reason = shortfall;
                break;
            }
            Map<String, Object> attempt = enhanceOne(profile, skill, ownerType, ownerId, before, tier,
                    protectionTier, HomesteadEnhance.charmActive(charm, before, minProtectLevel), protect, costRow);
            int after = (int) asLong(attempt.get("to"));
            boolean success = HomesteadEnhance.SUCCESS.equals(attempt.get("result"));
            if (gearRow != null) {
                gearRow.setEnhance(after);
                gearRow.setWornLevel(HomesteadEnhance.repairTargetAfterAttempt(nzInt(gearRow.getWornLevel()), before, after));
                gearMapper.updateById(gearRow);
            } else {
                tool.setEnhance(after);
                tool.setWornLevel(HomesteadEnhance.repairTargetAfterAttempt(nzInt(tool.getWornLevel()), before, after));
                toolMapper.updateById(tool);
            }
            applied++;
            to = after;
            runs.add(new ServiceRun(base + applied, success, countsOf(attempt.get("finds")), 0, before, after));
            addSummaryNumber(summary, "attempts", 1);
            addSummaryNumber(summary, success ? "successes" : "failed", 1);
            addSummaryNumber(summary, "spentCoins", costRow.coins());
            addSummaryNumber(summary, "xp", success ? 30 : 12);
            addSummaryCounts(summary, "finds", countsOf(attempt.get("finds")));
            summary.put("ownerType", ownerType);
            summary.put("target", ownerId);
            summary.put("from", from);
            summary.put("to", to);
        }
        addSummaryCounts(summary, "essence",
                grantServiceEssence(profile, job, skill, tier, applied, svc));
        return new JobOutcome(applied, reason != null, reason, summary, runs);
    }

    /** 工具逐件支付，换料沿用当前阶，不改变强化、冠阶和装备槽。 */
    private JobOutcome craftToolUnits(Profile profile, ServiceJob job, int units, Map<String, Object> summary) {
        String toolCode = job.target();
        ToolDef tool = content.tool(toolCode);
        if (tool == null) {
            return new JobOutcome(0, true, "MISSING", summary);
        }
        String workshop = HomesteadCrafting.toolWorkshop(tool);
        HomesteadCrafting.Spec spec = jobCraftSpec(job);
        boolean replace = job.extra() != null && Boolean.TRUE.equals(job.extra().get("replace"));
        boolean useFind = Boolean.TRUE.equals(job.extra() == null ? null : job.extra().get("useFind"));
        int base = (int) serviceSharesBefore(profile, job);
        int applied = 0;
        long xp = 0L;
        String reason = null;
        List<ServiceRun> runs = new ArrayList<>(Math.max(1, units));
        for (int i = 0; i < units; i++) {
            HomesteadTool row = toolRow(profile, toolCode);
            if (row == null) {
                reason = "MISSING";
                break;
            }
            int tier = nzInt(row.getTier());
            int target = replace ? tier : tier + 1;
            ToolDef.ToolStep step = tool.nextStep(target - 1);
            if (step == null) {
                reason = "MAX";
                break;
            }
            if (replace && (spec == null || spec.selections().size() != 1
                    || spec.selections().equals(java.util.Optional.ofNullable(decodeCraftSpec(row.getCraftSpec()))
                            .map(HomesteadCrafting.Spec::selections).orElse(Map.of())))) {
                reason = "MISSING";
                break;
            }
            if (spec != null && spec.tier() != target) {
                reason = "MAX";
                break;
            }
            var baseCost = jobCraftBase(job, step.coins(), step.materials());
            var cost = selectedCraftCost(profile, workshop, baseCost.coins(), baseCost.materials(), useFind,
                    HomesteadServiceFind.SALVAGE, target, spec);
            String shortfall = serviceShortfall(profile, cost.coins(), cost.materials());
            if (shortfall != null) {
                reason = shortfall;
                break;
            }
            payWorkshop(profile, cost.coins(), cost.materials(), false, HomesteadServiceFind.SALVAGE, target);
            row.setTier(target);
            if (spec != null && !spec.selections().isEmpty()) row.setCraftSpec(encodeCraftSpec(spec));
            toolMapper.updateById(row);
            applied++;
            // 制造占着唯一工作位,经验按这一阶的工期同工同酬记进制作技能
            xp += content.timedXpFor(HomesteadServiceTime.rewardMs(HomesteadServiceTime.TOOL, target),
                    target, skillOf(profile, workshop).getLevel());
            runs.add(new ServiceRun(base + applied, true, Map.of(), 0, tier, target));
            addSummaryNumber(summary, "spentCoins", cost.coins());
            summary.put("tool", toolCode);
            if (replace) summary.put("replace", true);
            summary.put("to", target);
        }
        if (xp > 0) {
            xp = serviceXp(profile, workshop, xp);
            grantServiceExperience(profile, skillOf(profile, workshop), xp);
            addSummaryNumber(summary, "xp", xp);
        }
        return new JobOutcome(applied, reason != null, reason, summary, runs);
    }

    /** 装备打造:一件一实例,按件扣料并入包;工艺没解锁、缺料或缺传承料即停 */
    private JobOutcome craftGearUnits(Profile profile, ServiceJob job, int units, Map<String, Object> summary) {
        String gearCode = job.target();
        GemDef gem = gearCode == null ? null : content.gem(gearCode);
        if (gem != null) {
            return craftGemUnits(profile, job, gem, units, summary);
        }
        EquipmentDef def = content.gear(gearCode);
        if (def != null && HomesteadConst.SOURCE_MERGE.equals(def.source()) && job.extra() != null
                && job.extra().get("mergeIds") instanceof List<?> ids) {
            return mergeGearUnit(profile, job, def, ids, summary);
        }
        EquipmentDef.EquipmentStep step = def == null ? null : def.craft();
        if (def == null || step == null || !def.craftable()) {
            return new JobOutcome(0, true, "MISSING", summary);
        }
        int band = gearBand(def);
        String workshop = HomesteadCrafting.equipmentWorkshop(def);
        HomesteadCrafting.Spec spec = jobCraftSpec(job);
        boolean useFind = Boolean.TRUE.equals(job.extra() == null ? null : job.extra().get("useFind"));
        int base = (int) serviceSharesBefore(profile, job);
        int applied = 0;
        long xp = 0L;
        String reason = null;
        List<ServiceRun> runs = new ArrayList<>(Math.max(1, units));
        for (int i = 0; i < units; i++) {
            if (band > profile.player.getGearCraftTier()) {
                reason = "LOCKED";
                break;
            }
            if (HomesteadConst.SOURCE_TASK.equals(def.source()) && ownsTaskGear(profile, gearCode)) {
                reason = "OWNED";
                break;
            }
            var baseCost = jobCraftBase(job, step.coins(), step.materials());
            var cost = selectedCraftCost(profile, workshop, baseCost.coins(), baseCost.materials(), useFind,
                    HomesteadServiceFind.ENHANCE, HomesteadTier.of(def.requireLevel()), spec);
            String shortfall = serviceShortfall(profile, cost.coins(), cost.materials());
            if (shortfall != null) {
                reason = shortfall;
                break;
            }
            boolean explicitFeed = job.extra() != null && job.extra().get("feedIds") instanceof List<?> list && !list.isEmpty();
            HomesteadGear feed = spec == null || explicitFeed ? pickFeed(profile, def, job) : null;
            if ((spec == null && feedTier(def) > 0 || explicitFeed) && feed == null) {
                reason = "FEED";
                break;
            }
            int inherit = feed == null ? 0 : nzInt(feed.getEnhance()) * FEED_INHERIT_BP / 10000;
            String quality = feed == null ? HomesteadConst.QUALITY_COMMON : inheritedQuality(feed);
            payWorkshop(profile, cost.coins(), cost.materials(), false, HomesteadServiceFind.ENHANCE,
                    HomesteadTier.of(def.requireLevel()));
            if (feed != null) {
                // 传承:喂掉的旧装备不退还,产物拿它 70% 的强化与更高的品质;
                // 上面的宝石不移交(§3.7.1),先退回背包再删行
                returnGems(profile, feed);
                gearMapper.deleteById(feed.getId());
                profile.gear.remove(feed);
                summary.put("feed", feed.getGearCode());
            }
            HomesteadGear made = insertGear(profile, profile.player.getUserId(),
                    new HomesteadLoot.Instance(gearCode, quality, ""));
            if (spec != null) made.setCraftSpec(encodeCraftSpec(spec));
            if (inherit > 0 || spec != null) {
                made.setEnhance(inherit);
                gearMapper.updateById(made);
            }
            applied++;
            xp += content.timedXpFor(HomesteadServiceTime.rewardMs(HomesteadServiceTime.GEAR, band),
                    band, skillOf(profile, workshop).getLevel());
            runs.add(ServiceRun.of(base + applied, true, Map.of(gearCode, 1L)));
            addSummaryNumber(summary, "spentCoins", cost.coins());
            addSummaryCounts(summary, "gained", Map.of(gearCode, 1L));
            summary.put("gear", gearCode);
        }
        if (xp > 0) {
            xp = serviceXp(profile, workshop, xp);
            grantServiceExperience(profile, skillOf(profile, workshop), xp);
            addSummaryNumber(summary, "xp", xp);
        }
        return new JobOutcome(applied, reason != null, reason, summary, runs);
    }

    /** 宝石合成:一件一包(物品不是实例),按件扣料;缺料即停,已完成的部分照常入账 */
    private JobOutcome craftGemUnits(Profile profile, ServiceJob job, GemDef gem, int units,
                                     Map<String, Object> summary) {
        int band = gemBand(gem);
        String skill = job.extra() != null && GEM_CRAFT_SKILL.equals(job.extra().get("gemSkill")) ? GEM_CRAFT_SKILL : "CRAFT";
        int base = (int) serviceSharesBefore(profile, job);
        int applied = 0;
        long xp = 0L;
        String reason = null;
        List<ServiceRun> runs = new ArrayList<>(Math.max(1, units));
        for (int i = 0; i < units; i++) {
            var cost = gemCraftCost(profile, gem, skill);
            String shortfall = serviceShortfall(profile, cost.coins(), cost.materials());
            if (shortfall != null) {
                reason = shortfall;
                break;
            }
            payWorkshop(profile, cost.coins(), cost.materials(), false, HomesteadServiceFind.ENHANCE, band);
            applyItems(profile, Map.of(gem.code(), 1L), Map.of());
            applied++;
            xp += content.timedXpFor(HomesteadServiceTime.rewardMs(HomesteadServiceTime.GEAR, band),
                    band, skillOf(profile, skill).getLevel());
            runs.add(ServiceRun.of(base + applied, true, Map.of(gem.code(), 1L)));
            addSummaryNumber(summary, "spentCoins", cost.coins());
            addSummaryCounts(summary, "gained", Map.of(gem.code(), 1L));
            summary.put("gem", gem.code());
        }
        if (xp > 0) {
            xp = serviceXp(profile, skill, xp);
            grantServiceExperience(profile, skillOf(profile, skill), xp);
            addSummaryNumber(summary, "xp", xp);
        }
        if (GEM_CRAFT_SKILL.equals(skill) && applied > 0) {
            advanceWeekly(profile, skill, applied);
            addSummaryCounts(summary, "essence",
                    grantServiceEssence(profile, job, skill, band, applied, serviceBonus(profile, skill)));
        } else if (applied > 0) {
            profile.player.setGemLegacyTier(Math.max(nzInt(profile.player.getGemLegacyTier()), gem.tier()));
        }
        return new JobOutcome(applied, reason != null, reason, summary, runs);
    }

    /** 副手工具升阶:一件一阶,完成才建行/升阶;缺料或到顶即停 */
    private JobOutcome craftHandUnits(Profile profile, ServiceJob job, int units, Map<String, Object> summary) {
        HomesteadWorkHand def = HomesteadWorkHand.find(job.target());
        if (def == null) {
            return new JobOutcome(0, true, "MISSING", summary);
        }
        int base = (int) serviceSharesBefore(profile, job);
        int applied = 0;
        long xp = 0L;
        String reason = null;
        List<ServiceRun> runs = new ArrayList<>(Math.max(1, units));
        for (int i = 0; i < units; i++) {
            int rank = workRank(profile, def);
            if (rank >= HomesteadWorkHand.LEVELS.size()) {
                reason = "MAX";
                break;
            }
            var step = def.cost(content, rank);
            var cost = craftSaving(profile, def.trade, step.coins(), step.materials());
            String shortfall = serviceShortfall(profile, cost.coins(), cost.materials());
            if (shortfall != null) {
                reason = shortfall;
                break;
            }
            int xpTier = HomesteadTier.of(HomesteadWorkHand.LEVELS.get(rank));
            payWorkshop(profile, cost.coins(), cost.materials(), false, HomesteadServiceFind.SALVAGE, xpTier);
            HomesteadTool row = toolRow(profile, def.name());
            if (row == null) {
                row = new HomesteadTool();
                row.setToolCode(def.name());
                row.setUserId(profile.player.getUserId());
                row.setTier(rank + 1);
                toolMapper.insert(row);
                profile.tools.add(row);
            } else {
                row.setTier(rank + 1);
                toolMapper.updateById(row);
            }
            applied++;
            xp += content.timedXpFor(HomesteadServiceTime.rewardMs(HomesteadServiceTime.HAND, rank + 1),
                    xpTier, skillOf(profile, def.trade).getLevel());
            runs.add(new ServiceRun(base + applied, true, Map.of(), 0, rank, rank + 1));
            addSummaryNumber(summary, "spentCoins", step.coins());
            summary.put("tool", def.name());
            summary.put("to", rank + 1);
        }
        if (xp > 0) {
            xp = serviceXp(profile, def.trade, xp);
            grantServiceExperience(profile, skillOf(profile, def.trade), xp);
            addSummaryNumber(summary, "xp", xp);
        }
        return new JobOutcome(applied, reason != null, reason, summary, runs);
    }

    /** 分解:单件;锁定/已穿戴/不见了就中止 */
    private JobOutcome dismantleUnit(Profile profile, ServiceJob job, Map<String, Object> summary) {
        HomesteadGear row = gearById(profile, parseId(job.target()));
        if (row == null) {
            return new JobOutcome(0, true, "MISSING", summary);
        }
        EquipmentDef def = content.gear(row.getGearCode());
        if (def == null) {
            return new JobOutcome(0, true, "MISSING", summary);
        }
        if (nzInt(row.getLocked()) > 0 || gearReserved(profile, row.getId())) {
            return new JobOutcome(0, true, "LOCKED", summary);
        }
        if (wornSlotOf(profile, row.getId()) != null) {
            return new JobOutcome(0, true, "WORN", summary);
        }
        List<ActionDef.ItemAmount> output = HomesteadLoot.dismantle(content, def.code(), row.getQuality());
        Map<String, Long> gained = new HashMap<>();
        for (ActionDef.ItemAmount amount : output) {
            gained.merge(amount.item(), amount.qty(), Long::sum);
        }
        // 强化投入返 40%(铜板不返):换装不会让材料全废,拆解棚也有稳定出口
        int salvageLevel = skillOf(profile, "SALVAGE").getLevel();
        HomesteadBonus.Bonus salvage = serviceBonus(profile, "SALVAGE");
        enhanceInvested(nzInt(row.getEnhance()), salvageLevel, salvage.saveBp())
                .forEach((item, qty) -> gained.merge(item, qty, Long::sum));
        // 效率按「额外拆一件」折算返还:同一件分解出更多材料
        int extraBp = HomesteadTrade.levelBonus(salvageLevel, 20) + serviceHandBonus(profile)
                + salvage.efficiencyBp();
        long userId = profile.player.getUserId();
        gained.replaceAll((item, qty) -> {
            long extra = qty * extraBp;
            long roll = HomesteadLoot.base(userId, item, row.getId());
            return qty + extra / 10000 + (Long.remainderUnsigned(roll, 10000) < extra % 10000 ? 1 : 0);
        });
        // 已镶宝石不跟着分解掉(与传承同口径),原样退回背包
        heldGems(row).forEach((item, qty) -> gained.merge(item, qty, Long::sum));
        applyItems(profile, gained, Map.of());
        long xp = serviceXp(profile, "SALVAGE",
                content.serviceXpPerItem("SALVAGE", HomesteadTier.of(def.requireLevel()), salvageLevel));
        grantServiceExperience(profile, skillOf(profile, "SALVAGE"), xp);
        gearMapper.deleteById(row.getId());
        profile.gear.remove(row);
        Map<String, Long> finds = grantFind(profile, HomesteadServiceFind.SALVAGE, HomesteadTier.of(def.requireLevel()), 1);
        addSummaryCounts(summary, "gained", gained);
        addSummaryCounts(summary, "finds", finds);
        addSummaryNumber(summary, "xp", xp);
        Map<String, Long> yielded = new HashMap<>(gained);
        finds.forEach((item, qty) -> yielded.merge(item, qty, Long::sum));
        return new JobOutcome(1, false, null, summary,
                List.of(ServiceRun.of((int) serviceSharesBefore(profile, job) + 1, true, yielded)));
    }

    /** 旧存档兼容:老流程里出发会占工作位走完路程再结算,现在新开打即时结算,只余在途任务由这里收尾 */
    private JobOutcome dungeonUnit(Profile profile, ServiceJob job, Map<String, Object> summary) {
        Map<String, Object> extra = job.extra() == null ? Map.of() : job.extra();
        HomesteadDungeon.Region region = HomesteadDungeon.get(job.target());
        if (region == null) {
            return new JobOutcome(0, true, "MISSING", summary);
        }
        Object rawMonster = extra.get("monster");
        String monster = rawMonster == null || String.valueOf(rawMonster).isBlank() ? null : String.valueOf(rawMonster);
        long expected = asLong(extra.get("expected"));
        long seed = asLong(extra.get("seed"));
        if (profile.campaign.seq != expected) {
            return new JobOutcome(0, true, "STALE", summary);
        }
        HomesteadCampaign.Report report = resolveRun(profile, region, monster, expected, seed, job.finishAt(),
                content.difficulties().getFirst(), null, null);
        addSummaryCounts(summary, "gained", report.loot());
        addSummaryNumber(summary, "coins", report.coins());
        addSummaryNumber(summary, "xp", report.xp());
        summary.put("report", report);
        return new JobOutcome(1, false, null, summary);
    }

    /** 旧存档兼容:老流程里兑换要占工作位读条,现在新开兑换即时发货,只余在途任务由这里收尾 */
    private JobOutcome exchangeUnit(Profile profile, ServiceJob job, Map<String, Object> summary) {
        QuestDef.QuestsFile quests = requireQuestContent();
        QuestDef.Exchange def = null;
        for (QuestDef.Exchange entry : quests.exchange()) {
            if (entry.code().equals(job.target())) {
                def = entry;
                break;
            }
        }
        if (def == null) {
            return new JobOutcome(0, true, "MISSING", summary);
        }
        String error = applyExchange(profile, def, summary);
        if (error != null) {
            return new JobOutcome(0, true, error, summary);
        }
        return new JobOutcome(1, false, null, summary);
    }

    /**
     * 兑换发货:校验库存/周配额/凭证后扣款、落周配额、发物品或装备,并写入 profile.lastQuestClaim。
     * 返回 null 表示成功,否则返回失败码(QUOTA/TOKENS/OWNED/MATERIALS/MISSING)。
     */
    private String applyExchange(Profile profile, QuestDef.Exchange def, Map<String, Object> summary) {
        LocalDate today = LocalDate.now(ZONE);
        String week = QuestBoard.weekKey(today);
        HomesteadQuestExchange row = profile.exchanges.get(def.code());
        int used = row == null || !week.equals(row.getWeekKey()) ? 0 : nzInt(row.getUsed());
        if (def.week() > 0 && used >= def.week()) {
            return "QUOTA";
        }
        long tokens = nzInt(profile.player.getTaskToken());
        if (tokens < def.tokens()) {
            return "TOKENS";
        }
        long userId = profile.player.getUserId();
        Map<String, Long> gained = new LinkedHashMap<>();
        Map<String, Long> consumed = new LinkedHashMap<>();
        HomesteadLoot.Instance gear = null;
        switch (def.kind()) {
            case QuestDef.KIND_GEAR -> {
                if (hasTaskAward(profile, def.item())) {
                    return "OWNED";
                }
                if ("TASK_BRACER".equals(def.item())) {
                    // 花代币必得一套制作材料，图样额外抽取。未命中也能通过普通任务继续找。
                    gained.putAll(bracerSupplies());
                    long seed = HomesteadLoot.base(userId, "BRACER:" + week, used);
                    summary.put("blueprints", discoverCraftBlueprints(profile, def.item(), 1, seed));
                } else {
                    gear = new HomesteadLoot.Instance(def.item(), HomesteadConst.QUALITY_COMMON, "");
                }
            }
            case QuestDef.KIND_ITEM -> gained.merge(def.item(), (long) def.qty(), Long::sum);
            case QuestDef.KIND_PACK -> {
                List<ItemDef> pool = QuestBoard.questPool(content, def.pool());
                if (pool.isEmpty()) {
                    return "MISSING";
                }
                gained.putAll(QuestBoard.openPack(def, pool, userId, used, week));
            }
            case QuestDef.KIND_SYNTH -> {
                if (itemQty(profile, def.item()) < def.qty()) {
                    return "MATERIALS";
                }
                List<ItemDef> pool = QuestBoard.questPool(content, def.pool());
                if (pool.isEmpty()) {
                    return "MISSING";
                }
                consumed.put(def.item(), (long) def.qty());
                long seed = HomesteadEngine.mix64(userId ^ def.code().hashCode() ^ (long) (used + 1));
                for (int i = 0; i < Math.max(1, def.materials()); i++) {
                    String pick = pool.get((int) Math.floorMod(HomesteadEngine.mix64(seed ^ (i + 1) * 31L),
                            pool.size())).code();
                    gained.merge(pick, 1L, Long::sum);
                }
            }
            default -> {
                return "MISSING";
            }
        }
        if (!consumed.isEmpty()) {
            applyItems(profile, Map.of(), consumed);
        }
        if (!gained.isEmpty()) {
            applyItems(profile, gained, Map.of());
        }
        if (gear != null) {
            insertGear(profile, userId, gear);
        }
        profile.player.setTaskToken((int) Math.max(0L, tokens - def.tokens()));
        if (row == null) {
            HomesteadQuestExchange fresh = new HomesteadQuestExchange();
            fresh.setUserId(userId);
            fresh.setExchangeCode(def.code());
            fresh.setWeekKey(week);
            fresh.setUsed(1);
            questExchangeMapper.insert(fresh);
            profile.exchanges.put(def.code(), fresh);
        } else if (!week.equals(row.getWeekKey())) {
            row.setWeekKey(week);
            row.setUsed(1);
            questExchangeMapper.updateById(row);
        } else {
            row.setUsed(used + 1);
            questExchangeMapper.updateById(row);
        }
        addSummaryCounts(summary, "gained", gained);
        addSummaryCounts(summary, "consumed", consumed);
        addSummaryNumber(summary, "tokens", def.tokens());
        summary.put("code", def.code());
        summary.put("gear", gear == null ? null : gear.code());
        Map<String, Object> receipt = new LinkedHashMap<>();
        receipt.put("kind", "EXCHANGE");
        if (summary.containsKey("blueprints")) receipt.put("blueprints", summary.get("blueprints"));
        receipt.put("code", def.code());
        receipt.put("items", gained);
        receipt.put("gear", gear == null ? null : gear.code());
        profile.lastQuestClaim = receipt;
        return null;
    }

    /** 服务凭证兑换:单件;凭证用掉换一件同阶材料 */
    private JobOutcome redeemUnit(Profile profile, ServiceJob job, Map<String, Object> summary) {
        String tokenCode = job.target();
        Object raw = job.extra() == null ? null : job.extra().get("target");
        String target = raw == null ? null : String.valueOf(raw);
        ItemDef token = content.item(tokenCode);
        if (token == null || target == null || !redemptionOptions(token).contains(target)) {
            return new JobOutcome(0, true, "MISSING", summary);
        }
        if (itemQty(profile, tokenCode) < 1) {
            return new JobOutcome(0, true, "MATERIALS", summary);
        }
        if (itemQty(profile, target) >= HomesteadConst.MAX_ITEM_QTY) {
            return new JobOutcome(0, true, "FULL", summary);
        }
        applyItems(profile, Map.of(target, 1L), Map.of(tokenCode, 1L));
        addSummaryCounts(summary, "gained", Map.of(target, 1L));
        addSummaryCounts(summary, "consumed", Map.of(tokenCode, 1L));
        return new JobOutcome(1, false, null, summary);
    }

    /** 回执里的物品件数表(JSON 往返后可能变成 Integer,统一转回 Long) */
    private static Map<String, Long> countsOf(Object raw) {
        if (!(raw instanceof Map<?, ?> map)) {
            return Map.of();
        }
        Map<String, Long> out = new LinkedHashMap<>();
        map.forEach((key, value) -> out.put(String.valueOf(key), asLong(value)));
        return out;
    }

    /** 开工时记下的保护料(JSON 往返后是 [{item,qty}]) */
    private List<ActionDef.ItemAmount> itemAmounts(Object raw) {
        if (raw == null) {
            return List.of();
        }
        return objectMapper.convertValue(raw, new TypeReference<List<ActionDef.ItemAmount>>() {});
    }

    /**
     * 把本次结算后的稀有保底计数回写(只有这次动作真有稀有挂点时才写)。
     * 计数跨结算累计,否则「离线一晚上」分段重读会让硬保底永远攒不满。
     */
    private void persistRareSince(Profile profile, ActionDef action,
                                  HomesteadEngine.SettleResult settle) {
        // 新采集的场景发现不列在 action.rares；点数和旧精华保底余量也要跨离线结算保留。
        var production = content.production();
        if (production != null) {
            for (var reward : production.discoveries(action.code())) {
                String key = production.discoveryKey(action.code(), reward.item());
                Long points = settle.rareSinceAfter().get(key);
                if (points != null) saveRareCounter(profile, key, points);
            }
        }
        for (ActionDef.RareDrop rare : action.rares()) {
            String code = rare == null ? null : rare.item();
            Long since = code == null ? null : settle.rareSinceAfter().get(code);
            if (since == null) {
                continue;
            }
            saveRareCounter(profile, code, since);
        }
    }

    private void saveRareCounter(Profile profile, String code, Long since) {
        HomesteadRareStat row = profile.rareStats.get(code);
        if (row == null) {
            row = new HomesteadRareStat();
            row.setUserId(profile.player.getUserId());
            row.setItemCode(code);
            row.setSince(since);
            rareStatMapper.insert(row);
            profile.rareStats.put(code, row);
        } else if (!since.equals(row.getSince())) {
            row.setSince(since);
            rareStatMapper.updateById(row);
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> claimGatheringDiscoveries(Long userId, Long familyId, String opId) {
        Profile profile = load(userId, familyId);
        HomesteadEngine.SettleResult settle = advance(profile, familyId);
        Map<String, Long> gained = new LinkedHashMap<>();
        if (allowOp(userId, opId)) {
            content.production().claimableDiscoveries().forEach((key, discovery) -> {
                HomesteadRareStat progress = profile.rareStats.get(key);
                long points = progress == null ? 0 : nz(progress.getSince());
                long count = points / discovery.points();
                if (count > 0) {
                    gained.merge(discovery.item(), count * discovery.qty(), Long::sum);
                    saveRareCounter(profile, key, points % discovery.points());
                }
            });
            applyItems(profile, gained, Map.of());
        }
        Map<String, Object> result = new LinkedHashMap<>(snapshot(profile, settle));
        result.put("discoveryClaimed", gained);
        return result;
    }

    private List<Map<String, Object>> gatheringDiscoveries(Profile profile) {
        var production = content.production();
        if (production == null) {
            return List.of();
        }
        List<Map<String, Object>> progress = new ArrayList<>();
        production.claimableDiscoveries().entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry -> {
            HomesteadRareStat row = profile.rareStats.get(entry.getKey());
            long points = row == null ? 0 : nz(row.getSince());
            if (points > 0) {
                var discovery = entry.getValue();
                progress.add(Map.of("key", entry.getKey(), "item", discovery.item(), "points", points,
                        "threshold", discovery.points(), "available", (points / discovery.points()) * discovery.qty()));
            }
        });
        return progress;
    }

    /** 一段结算内的磨损掉级点:按已完成的件数返回静态加成快照,让引擎在掉级后的下一件就换新加成 */
    private List<HomesteadEngine.BonusStep> wearBonusSteps(Profile profile, ActionDef action, long previousActions) {
        if (content.enhance() == null) return List.of();
        int threshold = content.enhance().decayActions();
        if (threshold <= 0) return List.of();
        String skillCode = action.skill();
        String kind = skillKind(skillCode);
        int guardBp = Math.clamp(wearGuardBp(profile, skillCode, kind), 0, 10_000);
        int retained = 10_000 - guardBp;
        if (retained <= 0) return List.of();
        List<WearRef> refs = new ArrayList<>();
        ToolDef toolDef = content.toolForAction(action);
        if (toolDef != null && mainToolWorn(profile, toolDef)) {
            HomesteadTool tool = toolRow(profile, toolDef.code());
            if (tool != null && nzInt(tool.getEnhance()) > 0) {
                int rows = nzInt(tool.getCrowned()) > 0 ? threshold * HomesteadConst.CROWN_WEAR_FACTOR : threshold;
                refs.add(new WearRef(tool, null, nzInt(tool.getWear()), nzInt(tool.getEnhance()), rows));
            }
        }
        java.util.Set<String> crowned = crownedSets(profile);
        for (String slot : HomesteadConst.GEAR_SLOTS) {
            HomesteadWear wear = wearRow(profile, slot);
            if (wear == null || wear.getGearId() == null) continue;
            HomesteadGear gear = gearById(profile, wear.getGearId());
            if (gear == null || nzInt(gear.getEnhance()) <= 0) continue;
            EquipmentDef def = content.gear(gear.getGearCode());
            if (def == null || !gearAffects(def, skillCode, kind)) continue;
            int rows = def.set() != null && crowned.contains(def.set())
                    ? threshold * HomesteadConst.CROWN_WEAR_FACTOR : threshold;
            refs.add(new WearRef(null, gear, nzInt(gear.getWear()), nzInt(gear.getEnhance()), rows));
        }
        if (refs.isEmpty()) return List.of();
        long phase = Math.floorMod(previousActions, 10_000L);
        long baseFloor = phase * retained / 10_000L;
        java.util.TreeMap<Long, List<int[]>> events = new java.util.TreeMap<>();
        for (int i = 0; i < refs.size(); i++) {
            WearRef ref = refs.get(i);
            for (int drop = 1; drop <= ref.enhance; drop++) {
                long need = (long) ref.threshold - ref.wear + (long) (drop - 1) * ref.threshold;
                if (need <= 0) need = 1;
                long target = baseFloor + need;
                java.math.BigInteger t = java.math.BigInteger.valueOf(target)
                        .multiply(java.math.BigInteger.valueOf(10_000L))
                        .add(java.math.BigInteger.valueOf(retained - 1L))
                        .divide(java.math.BigInteger.valueOf(retained));
                long k = t.longValue() - phase;
                if (k < 1) k = 1;
                // 单次引擎结算最多处理 20 万件,超出的掉级点由下一段按真实状态重新计算
                if (k >= HomesteadConst.MAX_COMPLETIONS_PER_SETTLE) continue;
                events.computeIfAbsent(k, key -> new ArrayList<>()).add(new int[]{i, drop});
            }
        }
        if (events.isEmpty()) return List.of();
        List<HomesteadEngine.BonusStep> steps = new ArrayList<>();
        for (var entry : events.entrySet()) {
            for (int[] drop : entry.getValue()) {
                refs.get(drop[0]).currentEnhance = refs.get(drop[0]).enhance - drop[1];
            }
            for (WearRef ref : refs) ref.setEnhance(ref.currentEnhance);
            HomesteadBonus.Bonus snapshot = bonusOf(profile, action);
            for (WearRef ref : refs) ref.setEnhance(ref.enhance);
            steps.add(new HomesteadEngine.BonusStep(entry.getKey(), snapshot));
        }
        return steps;
    }

    /** 磨损快照用的临时引用:只读时改 enhance 算加成快照,随后恢复原值 */
    private static final class WearRef {
        final HomesteadTool tool;
        final HomesteadGear gear;
        final int wear;
        final int enhance;
        final int threshold;
        int currentEnhance;

        WearRef(HomesteadTool tool, HomesteadGear gear, int wear, int enhance, int threshold) {
            this.tool = tool;
            this.gear = gear;
            this.wear = wear;
            this.enhance = enhance;
            this.threshold = threshold;
            this.currentEnhance = enhance;
        }

        void setEnhance(int value) {
            if (tool != null) tool.setEnhance(value);
            else if (gear != null) gear.setEnhance(value);
        }
    }

    /**
     * 磨损推进(纯计数,无随机):工具只算本技能动作,装备算「它提供加成的那些技能」的动作,
     * target=ALL 的通用件算全部动作。到 decay_actions 次就掉 1 级强化、欠账记掉级前等级、计数清零。
     */
    private void applyWear(Profile profile, ActionDef action, long completions) {
        if (completions <= 0 || content.enhance() == null) {
            return;
        }
        int threshold = content.enhance().decayActions();
        if (threshold <= 0) {
            return;
        }
        String skillCode = action.skill();
        String kind = skillKind(skillCode);
        int guardBp = wearGuardBp(profile, skillCode, kind);
        int add = HomesteadEnhance.guardedWear(nz(profile.player.getTotalActions()) - completions, completions, guardBp);
        java.util.Set<String> crownedSets = crownedSets(profile);
        ToolDef toolDef = content.toolForAction(action);
        if (toolDef != null && mainToolWorn(profile, toolDef)) {
            HomesteadTool tool = toolRow(profile, toolDef.code());
            if (tool != null) {
                // 加冕工具的磨损阈值 ×2(掉级速度减半)
                int toolThreshold = nzInt(tool.getCrowned()) > 0
                        ? threshold * HomesteadConst.CROWN_WEAR_FACTOR : threshold;
                HomesteadEnhance.WearStep step = HomesteadEnhance.wearAfter(nzInt(tool.getWear()),
                        nzInt(tool.getEnhance()), nzInt(tool.getWornLevel()), add, toolThreshold);
                if (changed(step, tool.getWear(), tool.getEnhance(), tool.getWornLevel())) {
                    tool.setWear(step.wear());
                    tool.setEnhance(step.enhance());
                    tool.setWornLevel(step.wornLevel());
                    toolMapper.updateById(tool);
                }
            }
        }
        for (String slot : HomesteadConst.GEAR_SLOTS) {
            HomesteadWear wear = wearRow(profile, slot);
            if (wear == null || wear.getGearId() == null) {
                continue;
            }
            HomesteadGear gear = gearById(profile, wear.getGearId());
            if (gear == null || nzInt(gear.getEnhance()) <= 0) {
                continue;
            }
            EquipmentDef def = content.gear(gear.getGearCode());
            if (def == null || !gearAffects(def, skillCode, kind)) {
                continue;
            }
            // 加冕套装件的磨损阈值 ×2
            int gearThreshold = def.set() != null && crownedSets.contains(def.set())
                    ? threshold * HomesteadConst.CROWN_WEAR_FACTOR : threshold;
            HomesteadEnhance.WearStep step = HomesteadEnhance.wearAfter(nzInt(gear.getWear()),
                    nzInt(gear.getEnhance()), nzInt(gear.getWornLevel()), add, gearThreshold);
            if (changed(step, gear.getWear(), gear.getEnhance(), gear.getWornLevel())) {
                gear.setWear(step.wear());
                gear.setEnhance(step.enhance());
                gear.setWornLevel(step.wornLevel());
                gearMapper.updateById(gear);
            }
        }
    }

    private static boolean changed(HomesteadEnhance.WearStep step, Integer wear, Integer enhance, Integer worn) {
        return step.wear() != nzInt(wear) || step.enhance() != nzInt(enhance) || step.wornLevel() != nzInt(worn);
    }

    /** 当前生效的磨损守卫基点(同技能多份取最大;保养件 buff 不参与料理加成结算) */
    private int wearGuardBp(Profile profile, String skillCode, String kind) {
        long nowMs = Instant.now().toEpochMilli();
        int bp = 0;
        for (HomesteadBuff buff : profile.buffs) {
            if (buff.getExpireAt() == null || toMillis(buff.getExpireAt()) <= nowMs) {
                continue;
            }
            if (!ItemDef.BuffDef.KIND_WEAR_GUARD.equals(buff.getKind())) {
                continue;
            }
            if (!HomesteadBonus.matches(buff.getTarget(), skillCode, kind)) {
                continue;
            }
            bp = Math.max(bp, nzInt(buff.getBp()));
        }
        for (var gear : wornList(profile)) {
            if (gear.craftSpec() == null) continue;
            for (var effect : gear.craftSpec().activeEffects()) {
                if (EffectKind.WEAR_GUARD.equals(effect.kind()) && HomesteadBonus.matches(effect.target(), skillCode, kind)) {
                    bp = Math.max(bp, effect.bp());
                }
            }
        }
        return bp;
    }

    /** 这件装备是否参与本技能的动作(效果 target 命中技能码/门类/ALL,或属于全局效果) */
    private static boolean gearAffects(EquipmentDef def, String skillCode, String kind) {
        for (EquipmentDef.EffectDef effect : def.effects()) {
            String target = effect.target();
            if (target == null || target.isBlank()
                    || EffectKind.TARGET_ALL.equals(target)
                    || target.equals(skillCode)
                    || target.equals(kind)) {
                return true;
            }
            if (EffectKind.OFFLINE_CAP.equals(effect.kind()) || EffectKind.SELL_BONUS.equals(effect.kind())) {
                return true;
            }
        }
        return false;
    }

    /**
     * 到点的探险就地结算:手记按「玩家 + 趟次」确定性算出(战力取结算时刻的穿戴),
     * 物品/装备/积分当场入账,状态置 DONE 后不再重算。已在 profile.trips 里按 id 倒序,取最新几趟。
     */
    private void settleExpeditions(Profile profile, long nowMs) {
        long userId = nz(profile.player.getUserId());
        int settled = 0;
        for (HomesteadExpedition trip : profile.trips) {
            if (settled >= TRIP_SETTLE_LIMIT) {
                break;
            }
            if (!HomesteadConst.TRIP_ACTIVE.equals(trip.getStatus())
                    || toMillis(trip.getEndsAt()) > nowMs) {
                continue;
            }
            settled++;
            trip.setStatus(HomesteadConst.TRIP_DONE);
            ExpeditionDef.Region region = content.region(trip.getRegionCode());
            if (region == null) {
                // 区域被内容表下掉了:直接收尾,不发奖也不报错
                expeditionMapper.updateById(trip);
                continue;
            }
            var departure = trip.getReport() == null || trip.getReport().isBlank()
                    ? new ExpeditionDeparture(expeditionLevels(profile), wornList(profile), null)
                    : objectMapper.readValue(trip.getReport(), ExpeditionDeparture.class);
            com.ihomy.homestead.core.HomesteadExpedition.Report report =
                    com.ihomy.homestead.core.HomesteadExpedition.resolve(content, region,
                            userId, trip.getId(), departure.levels(), departure.worn(), departure.supply());
            var items = new LinkedHashMap<>(report.items());
            List<String> patterns = new ArrayList<>();
            var route = HomesteadStarRoutes.find(trip.getStarRoute());
            if (route != null && route.region().equals(region.code()) && report.steps().stream().anyMatch(step ->
                    step.index() == route.eventIndex() && route.eventKind().equals(step.kind()) && step.passed())) {
                items.merge(starRewardItem(route), (long) route.rewardQty(), Long::sum);
                if (route.blueprintTier() > 0) {
                    patterns.addAll(discoverCraftBlueprints(profile, "SURVEY", route.blueprintTier(), trip.getId() ^ userId));
                }
            }
            applyItems(profile, items, Map.of());
            if (report.passedCount() > 0) {
                if (HomesteadWild.scout(profile.upgrades, region.code(), report.passedCount())) {
                    profile.questMeta.setUpgrades(objectMapper.writeValueAsString(profile.upgrades));
                    questMetaMapper.updateById(profile.questMeta);
                }
                patterns.addAll(discoverCraftBlueprints(profile, "EXPEDITION", HomesteadTier.of(region.requireLevel()),
                        HomesteadEngine.mix64(trip.getId()) ^ userId));
            }
            if (HomesteadTier.of(region.requireLevel()) >= 4
                    && report.steps().stream().anyMatch(step -> "SCOUT".equals(step.kind()) && step.passed())
                    && report.passedCount() >= Math.max(1, (report.steps().size() + 1) / 2)) {
                patterns.addAll(trackCraftBlueprint(profile, "BP_WATER_WRAP", region.code(), 2,
                        HomesteadEngine.mix64(trip.getId()) ^ userId));
            }
            int gearRoll = 0;
            for (HomesteadLoot.Instance inst : report.gear()) {
                long draw = HomesteadLoot.base(userId, "EXPEDITION:" + trip.getId(), gearRoll++);
                if (HomesteadFinds.hit(draw, HomesteadFinds.SPECIAL))
                    patterns.addAll(unlockRewardBlueprint(profile, inst.code(), "EXPEDITION"));
                else {
                    var original = content.gear(inst.code());
                    if (original != null && !original.dismantle().isEmpty()) {
                        String scrap = original.dismantle().getFirst().item();
                        applyItems(profile, Map.of(scrap, 1L), Map.of());
                        items.merge(scrap, 1L, Long::sum);
                    }
                }
            }
            report = new com.ihomy.homestead.core.HomesteadExpedition.Report(report.region(), report.regionName(),
                    report.regionNameEn(), report.power(), report.steps().stream()
                            .map(com.ihomy.homestead.core.HomesteadExpedition.Step::afterBlueprintAward).toList(),
                    report.points(), items, List.of(), patterns);
            profile.player.setExplorePoints(clampPoints(
                    nz(profile.player.getExplorePoints()) + report.points()));
            trip.setReport(writeReport(report));
            expeditionMapper.updateById(trip);
            profile.settledTrips.add(trip);
        }
    }

    private static final class ApprenticeConst {
        private ApprenticeConst() {
        }

        static int maxRank(String track) {
            return switch (track) {
                case TRACK_DURATION, TRACK_COOLDOWN -> HomesteadConst.APPRENTICE_DURATION_MAX_RANK;
                default -> HomesteadConst.APPRENTICE_MAX_UPGRADE_RANK;
            };
        }

        static long upgradeCost(String track, int rank) {
            long[] costs = switch (track) {
                case TRACK_DURATION -> HomesteadConst.APPRENTICE_DURATION_COSTS;
                case TRACK_COOLDOWN -> HomesteadConst.APPRENTICE_COOLDOWN_COSTS;
                case TRACK_QUANTITY -> HomesteadConst.APPRENTICE_QUANTITY_COSTS;
                case TRACK_SPEED -> HomesteadConst.APPRENTICE_SPEED_COSTS;
                case TRACK_EFFICIENCY -> HomesteadConst.APPRENTICE_EFFICIENCY_COSTS;
                case TRACK_INSIGHT -> HomesteadConst.APPRENTICE_INSIGHT_COSTS;
                default -> new long[0];
            };
            return rank >= 0 && rank < costs.length ? costs[rank] : Long.MAX_VALUE;
        }
    }

    private record ApprenticeEffects(int durationHours, int cooldownHours, int quantityBp, int speedBp,
                                     int efficiencyBp, int insightBp, int yieldBp) {
    }

    private static final class ApprenticeState {
        String action;
        Map<String, Long> items = new LinkedHashMap<>();
        Map<String, Object> config = new LinkedHashMap<>();
        long carryMs;
        long tradeSeq;
        long seq;
        int pipelineStep;
        String stopReason;
    }

    private static final class ApprenticeWorkSpec {
        String kind;
        String code;
        String skill;
        ActionDef action;
        GemDef gem;
        String source;
        String target;
        String ownerType;
        String ownerId;
        long sourceQty;
        long targetQty;
        long fee;
        boolean legacy;
        int tier;
        int protectionTier;
        int targetLevel;
        boolean charm;
        int minProtectLevel;
        List<ActionDef.ItemAmount> protect = List.of();
        long baseMs;
        boolean randomPool;
    }

    private static final class ApprenticeRun {
        final Map<String, Long> consumed = new LinkedHashMap<>();
        final Map<String, Long> completedByAction = new LinkedHashMap<>();
        final Map<String, Long> xpBySkill = new LinkedHashMap<>();
        long coinsDelta;
    }

    private record PipelineSelection(ApprenticeWorkSpec spec, int matchCount) {
    }

    private ApprenticeEffects apprenticeEffects(Map<String, Integer> ranks) {
        int durationRank = Math.clamp(ranks.getOrDefault(TRACK_DURATION, 0), 0, HomesteadConst.APPRENTICE_DURATION_MAX_RANK);
        int cooldownRank = Math.clamp(ranks.getOrDefault(TRACK_COOLDOWN, 0), 0, HomesteadConst.APPRENTICE_COOLDOWN_MAX_RANK);
        int quantityRank = Math.clamp(ranks.getOrDefault(TRACK_QUANTITY, 0), 0, HomesteadConst.APPRENTICE_MAX_UPGRADE_RANK);
        int speedRank = Math.clamp(ranks.getOrDefault(TRACK_SPEED, 0), 0, HomesteadConst.APPRENTICE_MAX_UPGRADE_RANK);
        int efficiencyRank = Math.clamp(ranks.getOrDefault(TRACK_EFFICIENCY, 0), 0, HomesteadConst.APPRENTICE_MAX_UPGRADE_RANK);
        int insightRank = Math.clamp(ranks.getOrDefault(TRACK_INSIGHT, 0), 0, HomesteadConst.APPRENTICE_MAX_UPGRADE_RANK);
        int durationHours = Math.min(HomesteadConst.APPRENTICE_MAX_HOURS,
                HomesteadConst.APPRENTICE_BASE_HOURS + durationRank * HomesteadConst.APPRENTICE_DURATION_STEP_HOURS);
        int cooldownHours = Math.max(HomesteadConst.APPRENTICE_MIN_COOLDOWN_HOURS,
                HomesteadConst.APPRENTICE_BASE_COOLDOWN_HOURS - cooldownRank * HomesteadConst.APPRENTICE_COOLDOWN_STEP_HOURS);
        int quantityBp = HomesteadConst.APPRENTICE_BASE_QUANTITY_BP + quantityRank * HomesteadConst.APPRENTICE_QUANTITY_STEP_BP;
        int speedBp = HomesteadConst.APPRENTICE_BASE_SPEED_BP + speedRank * HomesteadConst.APPRENTICE_SPEED_STEP_BP;
        int efficiencyBp = HomesteadConst.APPRENTICE_BASE_EFFICIENCY_BP + efficiencyRank * HomesteadConst.APPRENTICE_EFFICIENCY_STEP_BP;
        int insightBp = HomesteadConst.APPRENTICE_BASE_INSIGHT_BP + insightRank * HomesteadConst.APPRENTICE_INSIGHT_STEP_BP;
        int yieldBp = (int) Math.min(Integer.MAX_VALUE, (long) quantityBp * (HomesteadConst.BP_BASE + efficiencyBp)
                / HomesteadConst.BP_BASE);
        return new ApprenticeEffects(durationHours, cooldownHours, quantityBp, speedBp, efficiencyBp, insightBp, yieldBp);
    }

    private Map<String, Object> apprenticeEffectsView(ApprenticeEffects fx) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("durationHours", fx.durationHours());
        out.put("cooldownHours", fx.cooldownHours());
        out.put("quantityBp", fx.quantityBp());
        out.put("speedBp", fx.speedBp());
        out.put("efficiencyBp", fx.efficiencyBp());
        out.put("insightBp", fx.insightBp());
        out.put("yieldBp", fx.yieldBp());
        return out;
    }

    private Map<String, Integer> readApprenticeUpgrades(HomesteadApprentice row) {
        Map<String, Integer> ranks = new LinkedHashMap<>();
        for (String track : APPRENTICE_TRACKS) ranks.put(track, 0);
        if (row == null || row.getUpgrades() == null || row.getUpgrades().isBlank()) return ranks;
        try {
            Map<String, Integer> parsed = objectMapper.readValue(row.getUpgrades(),
                    new TypeReference<Map<String, Integer>>() {});
            if (parsed != null) {
                for (String track : APPRENTICE_TRACKS) {
                    Integer value = parsed.get(track);
                    if (value != null) ranks.put(track, Math.clamp(value, 0, ApprenticeConst.maxRank(track)));
                }
            }
        } catch (Exception e) {
            log.warn("[homestead] 学徒升级解析失败,skill={}, err={}", row.getSkillCode(), e.getMessage());
        }
        return ranks;
    }

    private String writeApprenticeUpgrades(Map<String, Integer> ranks) {
        try {
            return objectMapper.writeValueAsString(ranks);
        } catch (Exception e) {
            log.warn("[homestead] 学徒升级序列化失败, err={}", e.getMessage());
            return "{}";
        }
    }

    private ApprenticeState readApprenticeState(HomesteadApprentice row) {
        ApprenticeState state = new ApprenticeState();
        if (row == null || row.getPending() == null || row.getPending().isBlank()) return state;
        try {
            var node = objectMapper.readTree(row.getPending());
            if (node == null || !node.isObject()) return state;
            boolean structured = node.has("action") || node.has("items") || node.has("carryMs")
                    || node.has("config") || node.has("tradeSeq") || node.has("seq") || node.has("pipelineStep");
            if (!structured) {
                Map<String, Long> legacy = objectMapper.convertValue(node, new TypeReference<Map<String, Long>>() {});
                if (legacy != null) state.items.putAll(legacy);
                return state;
            }
            if (node.hasNonNull("action")) state.action = node.get("action").asText(null);
            if (node.path("items").isObject()) {
                Map<String, Object> rawItems = objectMapper.convertValue(node.path("items"),
                        new TypeReference<Map<String, Object>>() {});
                if (rawItems != null) {
                    rawItems.forEach((item, qty) -> {
                        long value = asLong(qty);
                        if (item != null && value > 0) state.items.put(item, value);
                    });
                }
            }
            if (node.path("config").isObject()) {
                Map<String, Object> config = objectMapper.convertValue(node.path("config"),
                        new TypeReference<Map<String, Object>>() {});
                if (config != null) state.config = new LinkedHashMap<>(config);
            }
            state.carryMs = Math.max(0L, node.path("carryMs").asLong(0L));
            state.tradeSeq = Math.max(0L, node.path("tradeSeq").asLong(0L));
            state.seq = Math.max(0L, node.path("seq").asLong(0L));
            state.pipelineStep = Math.max(0, node.path("pipelineStep").asInt(0));
            if (node.hasNonNull("stopReason")) state.stopReason = node.get("stopReason").asText(null);
        } catch (Exception e) {
            log.warn("[homestead] 学徒状态解析失败,按空处理,skill={}, err={}", row.getSkillCode(), e.getMessage());
        }
        return state;
    }

    private void writeApprenticeState(HomesteadApprentice row, ApprenticeState state) {
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("action", state.action);
            payload.put("items", state.items);
            payload.put("config", state.config);
            payload.put("carryMs", state.carryMs);
            payload.put("tradeSeq", state.tradeSeq);
            payload.put("seq", state.seq);
            payload.put("pipelineStep", state.pipelineStep);
            payload.put("stopReason", state.stopReason);
            row.setPending(objectMapper.writeValueAsString(payload));
        } catch (Exception e) {
            log.warn("[homestead] 学徒状态序列化失败,skill={}, err={}", row.getSkillCode(), e.getMessage());
        }
    }

    private Map<String, Long> readApprenticePending(HomesteadApprentice row) {
        return readApprenticeState(row).items;
    }

    private HomesteadApprenticeMeta apprenticeMeta(Profile profile) {
        HomesteadApprenticeMeta meta = profile.apprenticeMeta;
        if (meta == null) {
            meta = new HomesteadApprenticeMeta();
            meta.setUserId(profile.player.getUserId());
            meta.setPipelineLevel(0);
            profile.apprenticeMeta = meta;
        }
        if (meta.getPipelineLevel() == null) meta.setPipelineLevel(0);
        return meta;
    }

    private void saveApprenticeMeta(Profile profile, HomesteadApprenticeMeta meta) {
        meta.setUserId(profile.player.getUserId());
        apprenticeMapper.upsertMeta(meta);
        profile.apprenticeMeta = meta;
    }

    private List<Map<String, Object>> readPipelines(Profile profile) {
        HomesteadApprenticeMeta meta = apprenticeMeta(profile);
        if (meta.getPipelines() == null || meta.getPipelines().isBlank()) return new ArrayList<>();
        try {
            List<Map<String, Object>> list = objectMapper.readValue(meta.getPipelines(),
                    new TypeReference<List<Map<String, Object>>>() {});
            return list == null ? new ArrayList<>() : new ArrayList<>(list);
        } catch (Exception e) {
            log.warn("[homestead] 流水线解析失败,按空处理, err={}", e.getMessage());
            return new ArrayList<>();
        }
    }

    private void writePipelines(Profile profile, HomesteadApprenticeMeta meta, List<Map<String, Object>> pipelines) {
        try {
            meta.setPipelines(objectMapper.writeValueAsString(pipelines));
            saveApprenticeMeta(profile, meta);
        } catch (Exception e) {
            throw new BizException(ResultCode.BAD_REQUEST, "流水线保存失败");
        }
    }

    private Map<String, Object> pipelineById(Profile profile, Long id) {
        if (id == null) return null;
        for (Map<String, Object> row : readPipelines(profile)) {
            if (nz(asLong(row.get("id"))) == id) return row;
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> pipelineMatchingSteps(Map<String, Object> pipeline, String skill) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (pipeline == null) return out;
        Object rawSteps = pipeline.get("steps");
        if (!(rawSteps instanceof List<?> list)) return out;
        for (Object raw : list) {
            if (!(raw instanceof Map<?, ?> map)) continue;
            String stepSkill = map.get("skill") == null ? "" : String.valueOf(map.get("skill")).trim().toUpperCase(Locale.ROOT);
            if (skill != null && skill.equals(stepSkill)) {
                Map<String, Object> copy = new LinkedHashMap<>();
                map.forEach((k, v) -> copy.put(String.valueOf(k), v));
                out.add(copy);
            }
        }
        return out;
    }

    private Map<String, Object> stepConfig(Map<String, Object> step) {
        Map<String, Object> config = new LinkedHashMap<>();
        if (step == null) return config;
        Object raw = step.get("config");
        if (raw instanceof Map<?, ?> map) {
            for (Map.Entry<?, ?> e : map.entrySet()) config.put(String.valueOf(e.getKey()), e.getValue());
        }
        return config;
    }

    private boolean apprenticeCategoryOpen(Profile profile, String skillCode) {
        SkillDef def = content.skill(skillCode);
        if (def == null || !content.activeSkill(skillCode)) return false;
        int academy = buildingLevel(profile, HomesteadConst.APPRENTICE_ACADEMY);
        return switch (def.kind()) {
            case SkillDef.KIND_GATHER -> academy >= 1;
            case SkillDef.KIND_PROCESS -> academy >= HomesteadConst.APPRENTICE_PROCESS_ACADEMY_LEVEL;
            case SkillDef.KIND_SERVICE -> academy >= HomesteadConst.APPRENTICE_SERVICE_ACADEMY_LEVEL;
            default -> false;
        };
    }

    private String apprenticeCategoryLockMessage(String skillCode) {
        SkillDef def = content.skill(skillCode);
        if (def == null) return "没有这门技能";
        return switch (def.kind()) {
            case SkillDef.KIND_PROCESS -> "学堂 4 级后才能让学徒加工";
            case SkillDef.KIND_SERVICE -> "学堂 7 级后才能让学徒参与高阶服务";
            default -> "先解锁学堂才能雇佣学徒";
        };
    }

    private boolean pipelineOpen(Profile profile) {
        return buildingLevel(profile, HomesteadConst.APPRENTICE_ACADEMY)
                >= HomesteadConst.APPRENTICE_PIPELINE_ACADEMY_LEVEL;
    }

    private static int apprenticeSlotLimit(int academyLevel) {
        return Math.min(HomesteadConst.APPRENTICE_MAX_SLOTS, Math.max(0, academyLevel * 2));
    }

    /** 学徒结算:按自然日恢复工作时长额度,中断不恢复;当日额度用尽后进入工作冷却,冷却结束前即使跨天也不能开工。 */
    private void settleApprentices(Profile profile, long nowMs) {
        if (profile.apprentices == null || profile.apprentices.isEmpty()) return;
        boolean anyPlayerDirty = false;
        String dayAtNow = LocalDate.ofInstant(Instant.ofEpochMilli(nowMs), ZONE).toString();
        for (HomesteadApprentice row : profile.apprentices) {
            ApprenticeEffects fx = apprenticeEffects(readApprenticeUpgrades(row));
            ApprenticeState state = readApprenticeState(row);
            boolean rowDirty = false;
            boolean stateDirty = false;
            long last = toMillis(row.getLastSettleAt());
            if (last <= 0L) {
                last = nowMs;
                row.setLastSettleAt(fromMillis(nowMs));
                rowDirty = true;
            }
            long elapsed = nowMs - last;
            if (elapsed > 0L) {
                ApprenticeRun ctx = new ApprenticeRun();
                long cursor = last;
                int guard = 0;
                while (cursor < nowMs && guard++ < 1000) {
                    LocalDate cursorDate = LocalDate.ofInstant(Instant.ofEpochMilli(cursor), ZONE);
                    String cursorDay = cursorDate.toString();
                    if (!cursorDay.equals(row.getWorkDay())) {
                        row.setWorkDay(cursorDay);
                        row.setWorkUsedMs(0L);
                        rowDirty = true;
                    }
                    long cooldownUntil = toMillis(row.getCooldownUntil());
                    if (cooldownUntil > cursor) {
                        if (cooldownUntil >= nowMs) {
                            cursor = nowMs;
                            if (!"COOLDOWN".equals(state.stopReason)) {
                                state.stopReason = "COOLDOWN";
                                stateDirty = true;
                            }
                            break;
                        }
                        cursor = cooldownUntil;
                        continue;
                    }
                    long dayEnd = cursorDate.plusDays(1).atStartOfDay(ZONE).toInstant().toEpochMilli();
                    long segEnd = Math.min(nowMs, dayEnd);
                    long quotaMs = fx.durationHours() * 3600000L;
                    long used = nz(row.getWorkUsedMs());
                    long remaining = quotaMs - used;
                    if (remaining <= 0L) {
                        cursor = segEnd;
                        if (segEnd >= nowMs) break;
                        continue;
                    }
                    long activeAllowance = Math.min(segEnd - cursor, remaining);
                    if (activeAllowance <= 0L) {
                        cursor = segEnd;
                        continue;
                    }
                    long consumed = 0L;
                    long remainingAllowance = activeAllowance;
                    int loopGuard = 0;
                    boolean blocked = false;
                    String blockedReason = null;
                    String activeKind = null;
                    try {
                        while (remainingAllowance > 0L && loopGuard++ < 20000) {
                            ApprenticeWorkSpec spec = null;
                            int pipelineCount = 1;
                            String selectReason = null;
                            if (!apprenticeCategoryOpen(profile, row.getSkillCode())) {
                                spec = null;
                                selectReason = "LOCKED";
                            } else if (row.getPipelineId() != null) {
                                try {
                                    PipelineSelection selection = resolvePipelineWork(profile, row, state);
                                    if (selection == null) selectReason = "PIPELINE";
                                    else {
                                        spec = selection.spec();
                                        pipelineCount = selection.matchCount();
                                    }
                                } catch (Exception e) {
                                    selectReason = "PIPELINE";
                                }
                            } else {
                                try {
                                    spec = resolveApprenticeWork(profile, row.getSkillCode(), state.action, state.config, true);
                                } catch (Exception e) {
                                    selectReason = "INVALID";
                                }
                            }
                            if (spec == null) {
                                blocked = true;
                                blockedReason = selectReason == null ? "NO_WORK" : selectReason;
                                break;
                            }
                            if (activeKind != null && !activeKind.equals(spec.kind)) {
                                if (flushApprenticeRun(profile, ctx)) anyPlayerDirty = true;
                                activeKind = null;
                            }
                            boolean immediate = "ENHANCE".equals(spec.kind) || "GEM".equals(spec.kind);
                            if (immediate) {
                                if (flushApprenticeRun(profile, ctx)) anyPlayerDirty = true;
                            } else {
                                activeKind = spec.kind;
                            }
                            long cycleMs = apprenticeCycleMs(spec.baseMs, fx.speedBp());
                            long need = cycleMs - state.carryMs;
                            if (need <= 0L) {
                                state.carryMs = 0L;
                                need = cycleMs;
                            }
                            if (remainingAllowance < need) {
                                state.carryMs += remainingAllowance;
                                consumed += remainingAllowance;
                                remainingAllowance = 0L;
                                stateDirty = true;
                                break;
                            }
                            String reason = apprenticePrecheck(profile, row, state, spec, fx, ctx);
                            if (reason != null) {
                                blocked = true;
                                blockedReason = reason;
                                break;
                            }
                            apprenticeExecuteOne(profile, row, state, spec, fx, ctx);
                            if ("ENHANCE".equals(spec.kind)) anyPlayerDirty = true;
                            if (immediate) {
                                if (flushApprenticeRun(profile, ctx)) anyPlayerDirty = true;
                            }
                            consumed += need;
                            remainingAllowance -= need;
                            state.carryMs = 0L;
                            stateDirty = true;
                            state.stopReason = null;
                            if (pipelineCount > 1) {
                                state.pipelineStep = Math.floorMod(state.pipelineStep + 1, pipelineCount);
                            }
                        }
                    } catch (BizException e) {
                        blocked = true;
                        blockedReason = "BLOCKED";
                    }
                    if (consumed > 0L) {
                        row.setWorkUsedMs(nz(row.getWorkUsedMs()) + consumed);
                        rowDirty = true;
                    }
                    if (blocked) {
                        if (!java.util.Objects.equals(state.stopReason, blockedReason)) {
                            state.stopReason = blockedReason;
                            stateDirty = true;
                        }
                    } else if (consumed > 0L && state.stopReason != null) {
                        state.stopReason = null;
                        stateDirty = true;
                    }
                    long usedNow = nz(row.getWorkUsedMs());
                    if (consumed > 0L && usedNow >= quotaMs) {
                        long exhaustAt = cursor + consumed;
                        row.setCooldownUntil(fromMillis(exhaustAt + fx.cooldownHours() * 3600000L));
                        rowDirty = true;
                        if (!"COOLDOWN".equals(state.stopReason)) {
                            state.stopReason = "COOLDOWN";
                            stateDirty = true;
                        }
                    }
                    cursor = segEnd;
                    if (blocked) {
                        cursor = nowMs;
                        break;
                    }
                    if (segEnd >= nowMs) break;
                }
                if (flushApprenticeRun(profile, ctx)) anyPlayerDirty = true;
                if (!ctx.xpBySkill.isEmpty()) {
                    for (Map.Entry<String, Long> entry : ctx.xpBySkill.entrySet()) {
                        if (entry.getValue() <= 0) continue;
                        HomesteadSkill skill = skillOf(profile, entry.getKey());
                        long gain = serviceXp(profile, entry.getKey(), entry.getValue());
                        if (gain > 0) grantServiceExperience(profile, skill, gain);
                    }
                }
                if (!ctx.completedByAction.isEmpty()) {
                    var production = content.production();
                    if (production != null) {
                        for (Map.Entry<String, Long> entry : ctx.completedByAction.entrySet()) {
                            long completed = entry.getValue();
                            if (completed <= 0 || !production.gatheringAction(entry.getKey())) continue;
                            long bonus = fx.insightBp() > 0 ? completed * fx.insightBp() / HomesteadConst.BP_BASE : 0L;
                            Map<String, Long> progress = new LinkedHashMap<>();
                            production.addApprenticeDiscoveries(progress, entry.getKey(), completed + bonus);
                            progress.forEach((key, points) -> {
                                HomesteadRareStat saved = profile.rareStats.get(key);
                                saveRareCounter(profile, key, points + (saved == null ? 0L : nz(saved.getSince())));
                            });
                        }
                    }
                }
                row.setLastSettleAt(fromMillis(nowMs));
                rowDirty = true;
            }
            if (!dayAtNow.equals(row.getWorkDay())) {
                row.setWorkDay(dayAtNow);
                row.setWorkUsedMs(0L);
                rowDirty = true;
            }
            if (rowDirty || stateDirty) {
                if (stateDirty) writeApprenticeState(row, state);
                apprenticeMapper.updateById(row);
            }
        }
        if (anyPlayerDirty) playerMapper.updateProgress(profile.player);
    }

    private boolean flushApprenticeRun(Profile profile, ApprenticeRun ctx) {
        boolean coinsChanged = false;
        if (!ctx.consumed.isEmpty()) {
            Map<String, Long> consumed = new LinkedHashMap<>(ctx.consumed);
            ctx.consumed.clear();
            applyItems(profile, Map.of(), consumed);
        }
        if (ctx.coinsDelta != 0L) {
            profile.player.setCoins(clampCoins(nz(profile.player.getCoins()) + ctx.coinsDelta));
            ctx.coinsDelta = 0L;
            coinsChanged = true;
        }
        return coinsChanged;
    }

    private long availableCoins(Profile profile, ApprenticeRun ctx) {
        return nz(profile.player.getCoins()) + ctx.coinsDelta;
    }

    private long apprenticeCycleMs(long baseMs, int speedBp) {
        int bp = Math.clamp(speedBp, 1, HomesteadConst.BP_BASE);
        return Math.max(1L, Math.ceilDiv(Math.max(1L, baseMs) * HomesteadConst.BP_BASE, bp));
    }

    private long scaleApprenticeYield(long baseQty, int yieldBp, long userId, String key, long seq) {
        if (baseQty <= 0) return 0L;
        int deltaBp = Math.max(0, yieldBp - HomesteadConst.BP_BASE);
        long raw = baseQty * deltaBp;
        long extra = raw / HomesteadConst.BP_BASE;
        long frac = raw % HomesteadConst.BP_BASE;
        long draw = Long.remainderUnsigned(HomesteadLoot.base(userId, key, (int) Math.floorMod(seq, Integer.MAX_VALUE)),
                HomesteadConst.BP_BASE);
        return baseQty + extra + (draw < frac ? 1L : 0L);
    }

    private String apprenticePrecheck(Profile profile, HomesteadApprentice row, ApprenticeState state,
                                      ApprenticeWorkSpec spec, ApprenticeEffects fx, ApprenticeRun ctx) {
        switch (spec.kind) {
            case "ACTION" -> {
                for (ActionDef.ItemAmount input : spec.action.inputs()) {
                    if (input == null || input.item() == null || input.item().isBlank() || input.qty() <= 0) continue;
                    long have = itemQty(profile, input.item()) - ctx.consumed.getOrDefault(input.item(), 0L);
                    if (have < input.qty()) return "MATERIALS";
                }
                return null;
            }
            case "GEM" -> {
                if (spec.gem == null || spec.gem.craft() == null) return "MISSING";
                var cost = gemCraftCost(profile, spec.gem, GEM_CRAFT_SKILL);
                if (cost == null) return "MISSING";
                if (availableCoins(profile, ctx) < cost.coins()) return "COINS";
                for (ActionDef.ItemAmount mat : cost.materials()) {
                    if (mat == null || mat.item() == null || mat.qty() <= 0) continue;
                    long have = itemQty(profile, mat.item()) - ctx.consumed.getOrDefault(mat.item(), 0L);
                    if (have < mat.qty()) return "MATERIALS";
                }
                return null;
            }
            case "SELL" -> {
                ItemDef item = content.item(spec.target);
                if (item == null || item.sellPrice() <= 0) return "MISSING";
                long have = itemQty(profile, item.code()) - ctx.consumed.getOrDefault(item.code(), 0L);
                if (have <= 0) return "MATERIALS";
                if (availableCoins(profile, ctx) >= HomesteadConst.MAX_COINS) return "COINS";
                return null;
            }
            case "CONVERT" -> {
                long have = itemQty(profile, spec.source) - ctx.consumed.getOrDefault(spec.source, 0L);
                if (have < spec.sourceQty) return "MATERIALS";
                if (availableCoins(profile, ctx) < spec.fee) return "COINS";
                return null;
            }
            case "ENHANCE" -> {
                return apprenticeEnhancePrecheck(profile, spec);
            }
            default -> {
                return "NO_WORK";
            }
        }
    }

    private String apprenticeEnhancePrecheck(Profile profile, ApprenticeWorkSpec spec) {
        if (content.enhance() == null) return "MISSING";
        HomesteadGear gearRow = null;
        HomesteadTool tool = null;
        if (OWNER_GEAR.equals(spec.ownerType)) {
            Long id;
            try {
                id = parseId(spec.ownerId);
            } catch (Exception e) {
                return "MISSING";
            }
            gearRow = gearById(profile, id);
            if (gearRow == null) return "MISSING";
        } else if (OWNER_TOOL.equals(spec.ownerType)) {
            tool = toolRow(profile, spec.ownerId);
            if (tool == null) return "MISSING";
        } else {
            return "MISSING";
        }
        int before = gearRow != null ? nzInt(gearRow.getEnhance()) : nzInt(tool.getEnhance());
        if (before >= spec.targetLevel) return "TARGET";
        if (before >= content.maxEnhance()) return "MAX";
        EnhanceDef.Level costRow = enhanceStep(profile, before, gearRow);
        if (costRow == null) return "MAX";
        ServiceCost cost = enhanceCost(profile, costRow);
        String shortfall = serviceShortfall(profile, cost.coins(), cost.materials());
        if (shortfall != null) return shortfall;
        boolean charmActive = HomesteadEnhance.charmActive(spec.charm, before, spec.minProtectLevel);
        boolean charmUsable = charmActive && itemQty(profile, CHARM_ITEM) > 0;
        if (spec.charm && charmActive && !charmUsable) return "CHARM";
        int rate = enhanceRate(profile, before, spec.tier, HomesteadTrade.ENHANCE);
        if (!charmUsable && rate < 10_000 && !spec.protect.isEmpty()) {
            try {
                Map<String, Long> need = checkCost(profile, cost.coins(), cost.materials());
                protection(profile, spec.protectionTier, spec.protect, need);
            } catch (BizException e) {
                return "PROTECTION";
            }
        }
        return null;
    }

    private void apprenticeExecuteOne(Profile profile, HomesteadApprentice row, ApprenticeState state,
                                      ApprenticeWorkSpec spec, ApprenticeEffects fx, ApprenticeRun ctx) {
        long userId = profile.player.getUserId();
        switch (spec.kind) {
            case "ACTION" -> {
                for (ActionDef.ItemAmount input : spec.action.inputs()) {
                    if (input == null || input.item() == null || input.item().isBlank() || input.qty() <= 0) continue;
                    ctx.consumed.merge(input.item(), input.qty(), Long::sum);
                }
                long seq = state.seq++;
                var catalog = content.production();
                if (spec.randomPool && catalog != null && !spec.action.yields().isEmpty()) {
                    long roll = HomesteadLoot.base(userId, "APPRENTICE_POOL:" + spec.action.code(),
                            (int) Math.floorMod(seq, Integer.MAX_VALUE));
                    ActionDef.ItemAmount out = HomesteadEngine.poolOutput(spec.action.yields(), roll, 0);
                    long baseQty = HomesteadEngine.rollQty(out, roll, 0);
                    long qty = scaleApprenticeYield(baseQty, fx.yieldBp(), userId,
                            "APPRENTICE_QTY:" + spec.action.code() + ":" + out.item(), seq);
                    if (qty > 0) state.items.merge(out.item(), qty, Long::sum);
                } else {
                    int idx = 0;
                    for (ActionDef.ItemAmount out : spec.action.yields()) {
                        if (out == null || out.item() == null || out.item().isBlank() || out.qty() <= 0) {
                            idx++;
                            continue;
                        }
                        long roll = HomesteadLoot.base(userId, "APPRENTICE_OUT:" + spec.action.code() + ":" + out.item(),
                                (int) Math.floorMod(seq, Integer.MAX_VALUE));
                        long baseQty = HomesteadEngine.rollQty(out, roll, idx);
                        long qty = scaleApprenticeYield(baseQty, fx.yieldBp(), userId,
                                "APPRENTICE_QTY:" + spec.action.code() + ":" + out.item(), seq);
                        if (qty > 0) state.items.merge(out.item(), qty, Long::sum);
                        idx++;
                    }
                }
                for (ActionDef.RareDrop rare : spec.action.rares()) {
                    if (rare == null || rare.item() == null || rare.item().isBlank()) continue;
                    int ppm = rare.chancePpm() > 0 ? rare.chancePpm() : Math.min(1_000_000, rare.chanceBp() * 100);
                    if (ppm <= 0) continue;
                    if (fx.insightBp() > 0) {
                        ppm = (int) Math.min(1_000_000L, (long) ppm * (HomesteadConst.BP_BASE + fx.insightBp())
                                / HomesteadConst.BP_BASE);
                    }
                    long draw = Long.remainderUnsigned(HomesteadLoot.base(userId,
                            "APPRENTICE_RARE:" + spec.skill + ":" + rare.item(),
                            (int) Math.floorMod(seq, Integer.MAX_VALUE)), 1_000_000L);
                    if (draw < ppm) {
                        state.items.merge(rare.item(), Math.max(1L, rare.qty()), Long::sum);
                    }
                }
                ctx.completedByAction.merge(spec.action.code(), 1L, Long::sum);
            }
            case "GEM" -> {
                var cost = gemCraftCost(profile, spec.gem, GEM_CRAFT_SKILL);
                if (cost == null) throw new BizException(ResultCode.BAD_REQUEST, "宝石配方缺失");
                ctx.coinsDelta -= cost.coins();
                for (ActionDef.ItemAmount mat : cost.materials()) {
                    if (mat != null && mat.item() != null && mat.qty() > 0) {
                        ctx.consumed.merge(mat.item(), mat.qty(), Long::sum);
                    }
                }
                state.items.merge(spec.gem.code(), 1L, Long::sum);
                state.seq++;
                ctx.completedByAction.merge(spec.code, 1L, Long::sum);
                HomesteadSkill skill = skillOf(profile, GEM_CRAFT_SKILL);
                long baseXp = content.timedXpFor(HomesteadServiceTime.rewardMs(HomesteadServiceTime.GEAR,
                        gemBand(spec.gem)), spec.tier, skill.getLevel());
                ctx.xpBySkill.merge(GEM_CRAFT_SKILL, Math.max(1L, baseXp), Long::sum);
            }
            case "SELL" -> {
                ItemDef item = content.item(spec.target);
                if (item == null || item.sellPrice() <= 0) return;
                HomesteadSkill trade = skillOf(profile, HomesteadTrade.TRADE);
                var bonus = serviceBonus(profile, HomesteadTrade.TRADE);
                int premiumBp = serviceHandBonus(profile) + (int) Math.min(Integer.MAX_VALUE, bonus.sellBonusBp());
                var deal = HomesteadTrade.bargainBatch(userId, state.tradeSeq, trade.getLevel(), spec.tier, 1,
                        item.sellPrice(), premiumBp, bonus.saveBp(), 0L);
                long earned = deal.runs().isEmpty() ? 0L : deal.runs().getFirst().coins();
                long room = Math.max(0L, HomesteadConst.MAX_COINS - availableCoins(profile, ctx));
                earned = Math.max(0L, Math.min(earned, room));
                ctx.consumed.merge(item.code(), 1L, Long::sum);
                ctx.coinsDelta += earned;
                state.tradeSeq++;
                state.seq++;
                ctx.completedByAction.merge(spec.code, 1L, Long::sum);
                long baseXp = content.serviceXpPerItem(HomesteadTrade.TRADE, spec.tier, trade.getLevel());
                ctx.xpBySkill.merge(HomesteadTrade.TRADE, Math.max(1L, baseXp), Long::sum);
            }
            case "CONVERT" -> {
                ctx.consumed.merge(spec.source, spec.sourceQty, Long::sum);
                ctx.coinsDelta -= spec.fee;
                state.items.merge(spec.target, spec.targetQty, Long::sum);
                state.seq++;
                ctx.completedByAction.merge(spec.code, 1L, Long::sum);
                HomesteadSkill trade = skillOf(profile, HomesteadTrade.TRADE);
                long baseXp = content.serviceXpPerItem(HomesteadServiceTime.CONVERT, spec.tier, trade.getLevel());
                ctx.xpBySkill.merge(HomesteadTrade.TRADE, Math.max(1L, baseXp), Long::sum);
            }
            case "ENHANCE" -> {
                HomesteadGear gearRow = OWNER_GEAR.equals(spec.ownerType) ? gearById(profile, parseId(spec.ownerId)) : null;
                HomesteadTool tool = OWNER_TOOL.equals(spec.ownerType) ? toolRow(profile, spec.ownerId) : null;
                if (gearRow == null && tool == null) return;
                int before = gearRow != null ? nzInt(gearRow.getEnhance()) : nzInt(tool.getEnhance());
                EnhanceDef.Level costRow = enhanceStep(profile, before, gearRow);
                if (costRow == null) return;
                boolean charmActive = HomesteadEnhance.charmActive(spec.charm, before, spec.minProtectLevel);
                Map<String, Object> attempt = enhanceOne(profile, HomesteadTrade.ENHANCE, spec.ownerType, spec.ownerId,
                        before, spec.tier, spec.protectionTier, charmActive, spec.protect, costRow);
                int after = (int) asLong(attempt.get("to"));
                if (gearRow != null) {
                    gearRow.setEnhance(after);
                    gearRow.setWornLevel(HomesteadEnhance.repairTargetAfterAttempt(nzInt(gearRow.getWornLevel()), before, after));
                    gearMapper.updateById(gearRow);
                } else {
                    tool.setEnhance(after);
                    tool.setWornLevel(HomesteadEnhance.repairTargetAfterAttempt(nzInt(tool.getWornLevel()), before, after));
                    toolMapper.updateById(tool);
                }
                state.seq++;
            }
            default -> {
            }
        }
    }

    private PipelineSelection resolvePipelineWork(Profile profile, HomesteadApprentice row, ApprenticeState state) {
        Map<String, Object> pipeline = pipelineById(profile, row.getPipelineId());
        if (pipeline == null) return null;
        List<Map<String, Object>> matches = pipelineMatchingSteps(pipeline, row.getSkillCode());
        if (matches.isEmpty()) return null;
        int index = Math.floorMod(state.pipelineStep, matches.size());
        Map<String, Object> step = matches.get(index);
        String action = step.get("action") == null ? "" : String.valueOf(step.get("action")).trim();
        Map<String, Object> config = stepConfig(step);
        ApprenticeWorkSpec spec = resolveApprenticeWork(profile, row.getSkillCode(), action, config, true);
        if (spec == null) return null;
        return new PipelineSelection(spec, matches.size());
    }

    private ActionDef apprenticeBaseAction(String skillCode) {
        var production = content.production();
        if (production != null) {
            if ("COOKING".equals(skillCode) || "BREWING".equals(skillCode)) {
                var starter = production.foodChains().stream().filter(chain -> chain.tier() == 1
                        && skillCode.equals(chain.skill())).findFirst().orElse(null);
                return starter == null ? null : production.action(starter.actions().getFirst());
            }
            for (var job : production.gatheringJobs()) {
                if (skillCode.equals(job.skill()) && job.tier() == 1 && job.targets().size() == 1) {
                    return production.resolveGather(job.code(), null);
                }
            }
        }
        List<ActionDef> actions = content.actionsOf(skillCode);
        return actions.isEmpty() ? null : content.action(currentWorkCode(actions.getFirst().code()));
    }

    private String apprenticeDefaultCode(Profile profile, String skillCode) {
        if (HomesteadStarRoutes.SKILL.equals(skillCode)) {
            ActionDef star = apprenticeBaseAction(skillCode);
            return star == null ? null : star.code();
        }
        if ("TRADE".equals(skillCode) || "ENHANCE".equals(skillCode) || HomesteadStarRoutes.GEM_SKILL.equals(skillCode)) {
            return null;
        }
        ActionDef base = apprenticeBaseAction(skillCode);
        return base == null ? null : base.code();
    }

    private ApprenticeWorkSpec resolveApprenticeWork(Profile profile, String skillCode, String actionCode,
                                                     Map<String, Object> config, boolean strict) {
        String skill = skillCode == null ? "" : skillCode.trim().toUpperCase(Locale.ROOT);
        SkillDef def = content.skill(skill);
        if (def == null || !content.activeSkill(skill)) {
            throw new BizException(ResultCode.BAD_REQUEST, "没有这门技能");
        }
        Map<String, Object> cfg = config == null ? Map.of() : config;
        String raw = actionCode == null ? "" : actionCode.trim();
        if (raw.isEmpty()) {
            raw = apprenticeDefaultCode(profile, skill);
            if (raw == null) {
                if (strict) throw new BizException(ResultCode.BAD_REQUEST, "请为学徒选择工作");
                return null;
            }
        }
        String upper = raw.toUpperCase(Locale.ROOT);
        ApprenticeWorkSpec spec = new ApprenticeWorkSpec();
        spec.skill = skill;
        if (upper.startsWith("GEM:")) {
            if (!HomesteadStarRoutes.GEM_SKILL.equals(skill)) {
                throw new BizException(ResultCode.BAD_REQUEST, "只有琢石学徒可以打磨宝石");
            }
            String gemCode = raw.substring(4).trim().toUpperCase(Locale.ROOT);
            GemDef gem = content.gem(gemCode);
            if (gem == null) throw new BizException(ResultCode.BAD_REQUEST, "没有这种宝石");
            if (strict && skillOf(profile, skill).getLevel() < gemRequireLevel(gem)
                    && nzInt(profile.player.getGemLegacyTier()) < gem.tier()) {
                throw new BizException(ResultCode.BAD_REQUEST, "琢石等级未达到这阶宝石的加工要求");
            }
            int band = gemBand(gem);
            long ms = HomesteadServiceTime.craftMs(HomesteadServiceTime.GEAR, band);
            spec.kind = "GEM";
            spec.gem = gem;
            spec.tier = Math.max(1, gem.tier());
            spec.baseMs = Math.max(1000L, ms);
            spec.code = "GEM:" + gem.code();
            return spec;
        }
        if (upper.startsWith("SELL:")) {
            if (!"TRADE".equals(skill)) throw new BizException(ResultCode.BAD_REQUEST, "只有交易学徒可以换钱");
            String itemCode = raw.substring(5).trim().toUpperCase(Locale.ROOT);
            ItemDef item = content.item(itemCode);
            if (item == null || item.sellPrice() <= 0) {
                throw new BizException(ResultCode.BAD_REQUEST, "这件物品不能出售");
            }
            spec.kind = "SELL";
            spec.target = item.code();
            spec.tier = Math.max(1, content.tierOfItem(item.code()));
            spec.baseMs = Math.max(1000L, HomesteadServiceTime.baseMs(HomesteadServiceTime.TRADE, spec.tier));
            spec.code = "SELL:" + item.code();
            return spec;
        }
        if (upper.startsWith("CONVERT:")) {
            if (!"TRADE".equals(skill)) throw new BizException(ResultCode.BAD_REQUEST, "只有交易学徒可以换物");
            String[] parts = raw.split(":", -1);
            if (parts.length < 3 || parts[1].isBlank() || parts[2].isBlank()) {
                throw new BizException(ResultCode.BAD_REQUEST, "换物需要指定来源和目标");
            }
            String source = parts[1].trim().toUpperCase(Locale.ROOT);
            String target = parts[2].trim().toUpperCase(Locale.ROOT);
            if (content.item(source) == null || content.item(target) == null) {
                throw new BizException(ResultCode.BAD_REQUEST, "换物物品不存在");
            }
            var offer = directedSwapOffers(source).stream()
                    .filter(row -> target.equals(row.targetItemCode())).findFirst().orElse(null);
            if (offer == null) {
                throw new BizException(ResultCode.BAD_REQUEST, "只能换同阶可交易的普通物料");
            }
            int tier = Math.max(1, content.tierOfItem(source));
            if (strict && !offer.legacy()
                    && HomesteadTier.of(skillOf(profile, HomesteadTrade.TRADE).getLevel()) < tier) {
                throw new BizException(ResultCode.BAD_REQUEST, "交易等级还未解锁这阶换物");
            }
            spec.kind = "CONVERT";
            spec.source = source;
            spec.target = offer.targetItemCode();
            spec.sourceQty = offer.sourceQty();
            spec.targetQty = offer.targetQty();
            spec.fee = offer.coins();
            spec.legacy = offer.legacy();
            spec.tier = tier;
            spec.baseMs = Math.max(1000L, HomesteadServiceTime.baseMs(HomesteadServiceTime.CONVERT, tier));
            spec.code = "CONVERT:" + source + ":" + offer.targetItemCode();
            return spec;
        }
        if (upper.startsWith("ENHANCE:")) {
            if (!"ENHANCE".equals(skill)) throw new BizException(ResultCode.BAD_REQUEST, "只有整备学徒可以强化");
            String[] parts = raw.split(":", -1);
            if (parts.length < 3 || parts[1].isBlank() || parts[2].isBlank()) {
                throw new BizException(ResultCode.BAD_REQUEST, "强化需要指定装备或工具");
            }
            String ownerType = parts[1].trim().toUpperCase(Locale.ROOT);
            String ownerId = parts[2].trim();
            if (OWNER_GEAR.equals(ownerType)) {
                Long gearId;
                try {
                    gearId = parseId(ownerId);
                } catch (Exception e) {
                    throw new BizException(ResultCode.BAD_REQUEST, "强化装备不存在");
                }
                HomesteadGear gearRow = gearById(profile, gearId);
                if (gearRow == null) throw new BizException(ResultCode.BAD_REQUEST, "强化装备不存在");
                EquipmentDef gearDef = content.gear(gearRow.getGearCode());
                if (gearDef == null) throw new BizException(ResultCode.BAD_REQUEST, "强化装备不存在");
                if (!canEnhanceGear(gearDef, gearRow)) {
                    throw new BizException(ResultCode.BAD_REQUEST, "行囊升到 T7 后才能强化");
                }
                spec.ownerType = OWNER_GEAR;
                spec.ownerId = String.valueOf(gearRow.getId());
                spec.tier = Math.max(1, qualityTier(gearRow.getQuality()));
                spec.protectionTier = HomesteadTier.of(gearDef.requireLevel());
            } else if (OWNER_TOOL.equals(ownerType)) {
                ToolDef toolDef = content.tool(ownerId);
                if (toolDef == null) throw new BizException(ResultCode.BAD_REQUEST, "强化工具不存在");
                HomesteadTool tool = toolRow(profile, toolDef.code());
                if (tool == null || nzInt(tool.getTier()) <= 0) {
                    throw new BizException(ResultCode.BAD_REQUEST, "先把这件工具造出来再强化");
                }
                spec.ownerType = OWNER_TOOL;
                spec.ownerId = toolDef.code();
                spec.tier = Math.max(1, nzInt(tool.getTier()));
                spec.protectionTier = spec.tier;
            } else {
                throw new BizException(ResultCode.BAD_REQUEST, "强化对象类型不正确");
            }
            int maxEnhance = content.maxEnhance();
            int targetLevel = configInt(cfg, "targetLevel", maxEnhance);
            if (targetLevel <= 0) targetLevel = maxEnhance;
            spec.targetLevel = Math.clamp(targetLevel, 1, Math.max(1, maxEnhance));
            spec.charm = Boolean.TRUE.equals(boolValue(cfg.get("charm")));
            spec.minProtectLevel = Math.max(0, configInt(cfg, "minProtectLevel", 0));
            spec.protect = itemAmounts(cfg.get("protect"));
            spec.kind = "ENHANCE";
            spec.baseMs = Math.max(1000L, HomesteadServiceTime.baseMs(HomesteadServiceTime.ENHANCE, spec.tier));
            spec.code = "ENHANCE:" + spec.ownerType + ":" + spec.ownerId;
            return spec;
        }
        if ("TRADE".equals(skill) || "ENHANCE".equals(skill) || HomesteadStarRoutes.GEM_SKILL.equals(skill)) {
            throw new BizException(ResultCode.BAD_REQUEST, "请选择这门服务的工作目标");
        }
        String workCode = currentWorkCode(raw);
        ActionDef action = content.action(workCode);
        if (action == null && content.production() != null) action = content.production().action(workCode);
        if (action == null || !skill.equals(action.skill()) || action.battle() != null) {
            throw new BizException(ResultCode.BAD_REQUEST, "请为学徒选择同一门手艺的工作");
        }
        var catalog = content.production();
        if (catalog != null && !catalog.availableForNewWork(action)) {
            throw new BizException(ResultCode.BAD_REQUEST, "这个工作已停用");
        }
        if (strict) requireActionUnlocked(profile, action);
        spec.kind = "ACTION";
        spec.action = action;
        spec.code = action.code();
        spec.tier = Math.max(1, HomesteadTier.of(action.level()));
        spec.baseMs = Math.max(1L, action.baseMs());
        spec.randomPool = catalog != null && catalog.gatherAll(action.code());
        return spec;
    }

    private boolean actionUnlocked(Profile profile, ActionDef action) {
        if (action == null) return false;
        if (skillOf(profile, action.skill()).getLevel() < action.level()) return false;
        return !action.needsBuilding()
                || buildingLevel(profile, action.requireBuilding()) >= action.requireBuildingLevel();
    }

    private List<Map<String, Object>> apprenticeOptions(Profile profile, String skill) {
        List<Map<String, Object>> options = new ArrayList<>();
        SkillDef def = content.skill(skill);
        if (def == null || !content.activeSkill(skill)) return options;
        int skillLevel = skillOf(profile, skill).getLevel();
        if (HomesteadStarRoutes.GEM_SKILL.equals(skill)) {
            for (GemDef gem : content.gems()) {
                long ms = Math.max(1000L, HomesteadServiceTime.craftMs(HomesteadServiceTime.GEAR, gemBand(gem)));
                Map<String, Object> opt = new LinkedHashMap<>();
                opt.put("action", "GEM:" + gem.code());
                opt.put("kind", "GEM");
                opt.put("name", gem.name());
                opt.put("nameEn", gem.nameEn());
                opt.put("tier", gem.tier());
                opt.put("perMs", ms);
                opt.put("unlock", skillLevel >= gemRequireLevel(gem) || nzInt(profile.player.getGemLegacyTier()) >= gem.tier());
                options.add(opt);
            }
            return options;
        }
        if ("TRADE".equals(skill)) {
            int tradeLevel = skillOf(profile, HomesteadTrade.TRADE).getLevel();
            for (HomesteadItem itemRow : new ArrayList<>(profile.items)) {
                if (itemRow == null || nz(itemRow.getQty()) <= 0) continue;
                ItemDef item = content.item(itemRow.getItemCode());
                if (item == null) continue;
                if (item.sellPrice() > 0) {
                    int tier = Math.max(1, content.tierOfItem(item.code()));
                    Map<String, Object> opt = new LinkedHashMap<>();
                    opt.put("action", "SELL:" + item.code());
                    opt.put("kind", "SELL");
                    opt.put("name", item.name());
                    opt.put("nameEn", item.nameEn());
                    opt.put("item", item.code());
                    opt.put("tier", tier);
                    opt.put("available", nz(itemRow.getQty()));
                    opt.put("price", item.sellPrice());
                    opt.put("perMs", Math.max(1000L, HomesteadServiceTime.baseMs(HomesteadServiceTime.TRADE, tier)));
                    opt.put("unlock", true);
                    options.add(opt);
                }
                for (var offer : directedSwapOffers(item.code())) {
                    ItemDef targetItem = content.item(offer.targetItemCode());
                    if (targetItem == null) continue;
                    int tier = Math.max(1, content.tierOfItem(item.code()));
                    Map<String, Object> opt = new LinkedHashMap<>();
                    opt.put("action", "CONVERT:" + item.code() + ":" + offer.targetItemCode());
                    opt.put("kind", "CONVERT");
                    opt.put("name", targetItem.name());
                    opt.put("nameEn", targetItem.nameEn());
                    opt.put("source", item.code());
                    opt.put("target", offer.targetItemCode());
                    opt.put("sourceQty", offer.sourceQty());
                    opt.put("targetQty", offer.targetQty());
                    opt.put("coins", offer.coins());
                    opt.put("legacy", offer.legacy());
                    opt.put("tier", tier);
                    opt.put("perMs", Math.max(1000L, HomesteadServiceTime.baseMs(HomesteadServiceTime.CONVERT, tier)));
                    opt.put("unlock", offer.legacy() || HomesteadTier.of(tradeLevel) >= tier);
                    options.add(opt);
                }
            }
            return options;
        }
        if ("ENHANCE".equals(skill)) {
            for (HomesteadGear gearRow : profile.gear) {
                if (nzInt(gearRow.getEnhance()) >= content.maxEnhance()) continue;
                EquipmentDef gearDef = content.gear(gearRow.getGearCode());
                if (gearDef == null || !canEnhanceGear(gearDef, gearRow)) continue;
                int tier = Math.max(1, qualityTier(gearRow.getQuality()));
                Map<String, Object> opt = new LinkedHashMap<>();
                opt.put("action", "ENHANCE:" + OWNER_GEAR + ":" + gearRow.getId());
                opt.put("kind", "ENHANCE");
                opt.put("name", gearDef.name());
                opt.put("nameEn", gearDef.nameEn());
                opt.put("ownerType", OWNER_GEAR);
                opt.put("ownerId", String.valueOf(gearRow.getId()));
                opt.put("tier", tier);
                opt.put("protectionTier", HomesteadTier.of(gearDef.requireLevel()));
                opt.put("enhance", nzInt(gearRow.getEnhance()));
                opt.put("maxEnhance", content.maxEnhance());
                opt.put("perMs", Math.max(1000L, HomesteadServiceTime.baseMs(HomesteadServiceTime.ENHANCE, tier)));
                opt.put("unlock", true);
                options.add(opt);
            }
            for (HomesteadTool tool : profile.tools) {
                if (tool == null || nzInt(tool.getTier()) <= 0) continue;
                ToolDef toolDef = content.tool(tool.getToolCode());
                if (toolDef == null || nzInt(tool.getEnhance()) >= content.maxEnhance()) continue;
                int tier = Math.max(1, nzInt(tool.getTier()));
                Map<String, Object> opt = new LinkedHashMap<>();
                opt.put("action", "ENHANCE:" + OWNER_TOOL + ":" + toolDef.code());
                opt.put("kind", "ENHANCE");
                opt.put("name", toolDef.name());
                opt.put("nameEn", toolDef.nameEn());
                opt.put("ownerType", OWNER_TOOL);
                opt.put("ownerId", toolDef.code());
                opt.put("tier", tier);
                opt.put("protectionTier", tier);
                opt.put("enhance", nzInt(tool.getEnhance()));
                opt.put("maxEnhance", content.maxEnhance());
                opt.put("perMs", Math.max(1000L, HomesteadServiceTime.baseMs(HomesteadServiceTime.ENHANCE, tier)));
                opt.put("unlock", true);
                options.add(opt);
            }
            return options;
        }
        var catalog = content.production();
        for (ActionDef action : content.actionsOf(skill)) {
            if (action == null || action.battle() != null) continue;
            if (catalog != null && !catalog.availableForNewWork(action)) continue;
            Map<String, Object> opt = new LinkedHashMap<>();
            opt.put("action", action.code());
            opt.put("kind", "ACTION");
            opt.put("name", action.name());
            opt.put("nameEn", action.nameEn());
            opt.put("level", action.level());
            opt.put("perMs", Math.max(1L, action.baseMs()));
            opt.put("randomPool", catalog != null && catalog.gatherAll(action.code()));
            opt.put("unlock", actionUnlocked(profile, action));
            opt.put("requiresMaterials", action.consumesMaterials());
            options.add(opt);
        }
        return options;
    }

    private HomesteadApprentice apprenticeRow(Profile profile, String skillCode) {
        for (HomesteadApprentice row : profile.apprentices) {
            if (skillCode != null && skillCode.equals(row.getSkillCode())) {
                return row;
            }
        }
        return null;
    }

    /** 学徒页:学堂/槽位/升级线/流水线与全部可派工技能;前端只做展示插值。 */
    private Map<String, Object> apprenticeView(Profile profile, long nowMs) {
        int academyLevel = buildingLevel(profile, HomesteadConst.APPRENTICE_ACADEMY);
        int slots = apprenticeSlotLimit(academyLevel);
        HomesteadApprenticeMeta meta = apprenticeMeta(profile);
        int pipelineLevel = nzInt(meta.getPipelineLevel());
        List<Map<String, Object>> rows = new ArrayList<>();
        for (SkillDef def : content.skills()) {
            HomesteadApprentice row = apprenticeRow(profile, def.code());
            if (row == null && !content.activeSkill(def.code())) continue;
            boolean active = content.activeSkill(def.code());
            boolean open = active && apprenticeCategoryOpen(profile, def.code());
            int requiredAcademy = switch (def.kind()) {
                case SkillDef.KIND_GATHER -> 1;
                case SkillDef.KIND_PROCESS -> HomesteadConst.APPRENTICE_PROCESS_ACADEMY_LEVEL;
                case SkillDef.KIND_SERVICE -> HomesteadConst.APPRENTICE_SERVICE_ACADEMY_LEVEL;
                default -> 99;
            };
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("skill", def.code());
            view.put("name", def.name());
            view.put("nameEn", def.nameEn());
            view.put("kind", def.kind());
            view.put("category", def.kind());
            view.put("requiredAcademy", requiredAcademy);
            view.put("open", open);
            view.put("locked", !open);
            view.put("eligible", active && open);
            view.put("hired", row != null);
            if (open) view.put("options", apprenticeOptions(profile, def.code()));
            else view.put("options", List.of());
            if (row != null) {
                ApprenticeState state = readApprenticeState(row);
                ApprenticeEffects fx = apprenticeEffects(readApprenticeUpgrades(row));
                Map<String, Object> ranks = new LinkedHashMap<>();
                readApprenticeUpgrades(row).forEach(ranks::put);
                view.put("level", nzInt(row.getLevel()));
                view.put("tier", nzInt(row.getTier()) <= 0 ? 1 : nzInt(row.getTier()));
                view.put("hiredAt", toMillis(row.getHiredAt()));
                view.put("lastSettleAt", toMillis(row.getLastSettleAt()));
                view.put("upgrades", ranks);
                view.put("effects", apprenticeEffectsView(fx));
                long quotaMs = fx.durationHours() * 3600000L;
                String todayKey = LocalDate.ofInstant(Instant.ofEpochMilli(nowMs), ZONE).toString();
                long usedMs = todayKey.equals(row.getWorkDay()) ? nz(row.getWorkUsedMs()) : 0L;
                view.put("quotaMs", quotaMs);
                view.put("usedMs", usedMs);
                view.put("remainingMs", Math.max(0L, quotaMs - usedMs));
                long cooldownUntil = toMillis(row.getCooldownUntil());
                view.put("cooldownUntil", cooldownUntil);
                view.put("cooldownLeftMs", Math.max(0L, cooldownUntil - nowMs));
                view.put("pipelineId", row.getPipelineId());
                view.put("pending", apprenticeItems(state.items));
                view.put("stopReason", state.stopReason);
                view.put("pendingElapsedMs", usedMs);
                view.put("pendingCapMs", quotaMs);
                view.put("workConfig", state.config);
                ApprenticeWorkSpec spec = null;
                try {
                    if (row.getPipelineId() != null) {
                        PipelineSelection selection = resolvePipelineWork(profile, row, state);
                        if (selection != null) spec = selection.spec();
                    } else {
                        spec = resolveApprenticeWork(profile, def.code(), state.action, state.config, false);
                    }
                } catch (Exception ignored) {
                    spec = null;
                }
                if (spec != null) {
                    view.put("action", spec.code);
                    view.put("perMs", spec.baseMs);
                    view.put("cycleMs", apprenticeCycleMs(spec.baseMs, fx.speedBp()));
                    view.put("randomPool", spec.randomPool);
                    view.put("workKind", spec.kind);
                    if ("ENHANCE".equals(spec.kind)) {
                        Map<String, Object> wc = new LinkedHashMap<>();
                        wc.put("targetLevel", spec.targetLevel);
                        wc.put("charm", spec.charm);
                        wc.put("minProtectLevel", spec.minProtectLevel);
                        wc.put("protect", spec.protect);
                        view.put("workSpec", wc);
                    }
                } else if (state.action != null) {
                    view.put("action", state.action);
                }
            } else {
                String defaultCode = apprenticeDefaultCode(profile, def.code());
                if (defaultCode != null) {
                    try {
                        ApprenticeWorkSpec spec = resolveApprenticeWork(profile, def.code(), defaultCode,
                                Map.of(), false);
                        if (spec != null) {
                            view.put("action", spec.code);
                            view.put("perMs", spec.baseMs);
                            view.put("cycleMs", apprenticeCycleMs(spec.baseMs, HomesteadConst.APPRENTICE_BASE_SPEED_BP));
                            view.put("randomPool", spec.randomPool);
                            view.put("workKind", spec.kind);
                        }
                    } catch (Exception ignored) {
                        // 未解锁的默认工作不需要展示
                    }
                }
            }
            rows.add(view);
        }
        Map<String, Object> categoryOpen = new LinkedHashMap<>();
        categoryOpen.put(SkillDef.KIND_GATHER, academyLevel >= 1);
        categoryOpen.put(SkillDef.KIND_PROCESS, academyLevel >= HomesteadConst.APPRENTICE_PROCESS_ACADEMY_LEVEL);
        categoryOpen.put(SkillDef.KIND_SERVICE, academyLevel >= HomesteadConst.APPRENTICE_SERVICE_ACADEMY_LEVEL);
        List<Map<String, Object>> tracks = new ArrayList<>();
        for (String track : APPRENTICE_TRACKS) {
            int maxRank = ApprenticeConst.maxRank(track);
            List<Long> costs = new ArrayList<>();
            for (int i = 0; i < maxRank; i++) costs.add(ApprenticeConst.upgradeCost(track, i));
            Map<String, Object> t = new LinkedHashMap<>();
            t.put("key", track);
            t.put("maxRank", maxRank);
            t.put("costs", costs);
            tracks.add(t);
        }
        List<Map<String, Object>> hireTiers = new ArrayList<>();
        for (int i = 0; i < HomesteadConst.APPRENTICE_HIRE_TIERS.length; i++) {
            Map<String, Object> tier = new LinkedHashMap<>();
            tier.put("tier", i + 1);
            tier.put("coins", HomesteadConst.APPRENTICE_HIRE_TIERS[i]);
            tier.put("freeRanks", i);
            hireTiers.add(tier);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("unlocked", academyLevel >= 1);
        out.put("academyLevel", academyLevel);
        out.put("slots", slots);
        out.put("slotsUsed", profile.apprentices.size());
        out.put("categoryOpen", categoryOpen);
        out.put("pipelineOpen", academyLevel >= HomesteadConst.APPRENTICE_PIPELINE_ACADEMY_LEVEL);
        out.put("pipelineLevel", pipelineLevel);
        out.put("pipelineSlots", HomesteadConst.APPRENTICE_PIPELINE_BASE_SLOTS + pipelineLevel);
        out.put("pipelineExpandCost", pipelineLevel < HomesteadConst.APPRENTICE_PIPELINE_MAX_LEVEL
                ? HomesteadConst.APPRENTICE_PIPELINE_COSTS[pipelineLevel] : 0L);
        out.put("pipelines", readPipelines(profile));
        out.put("hireCoins", HomesteadConst.APPRENTICE_HIRE_TIERS[0]);
        out.put("hireTiers", hireTiers);
        out.put("upgradeTracks", tracks);
        out.put("keepBp", HomesteadConst.APPRENTICE_KEEP_BP);
        out.put("capHours", HomesteadConst.APPRENTICE_MAX_HOURS);
        out.put("rows", rows);
        return out;
    }

    private static int configInt(Map<String, Object> config, String key, int fallback) {
        Object raw = config == null ? null : config.get(key);
        if (raw == null) return fallback;
        if (raw instanceof Number number) return number.intValue();
        try {
            return Integer.parseInt(String.valueOf(raw).trim());
        } catch (Exception e) {
            return fallback;
        }
    }

    private static boolean boolValue(Object raw) {
        if (raw == null) return false;
        if (raw instanceof Boolean b) return b;
        String text = String.valueOf(raw).trim();
        return "true".equalsIgnoreCase(text) || "1".equals(text);
    }

    private String writeReport(com.ihomy.homestead.core.HomesteadExpedition.Report report) {
        try {
            return objectMapper.writeValueAsString(report);
        } catch (Exception e) {
            log.warn("[homestead] 探险手记序列化失败,region={}, err={}", report.region(), e.getMessage());
            return null;
        }
    }

    private Map<String, Object> readReport(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(raw, new TypeReference<Map<String, Object>>() {
            });
        } catch (Exception e) {
            log.warn("[homestead] 探险手记解析失败,按无手记处理, err={}", e.getMessage());
            return null;
        }
    }

    private void purgeExpiredBuffs(Profile profile, long nowMs) {
        List<HomesteadBuff> expired = new ArrayList<>();
        for (HomesteadBuff buff : profile.buffs) {
            if (buff.getExpireAt() == null || toMillis(buff.getExpireAt()) <= nowMs) {
                expired.add(buff);
            }
        }
        if (expired.isEmpty()) {
            return;
        }
        List<Long> ids = new ArrayList<>(expired.size());
        expired.forEach(buff -> ids.add(buff.getId()));
        buffMapper.deleteBatchIds(ids);
        profile.buffs.removeAll(expired);
    }

    /**
     * 技能升级发积分:按积分规则的「生活技能升级」分值发一次,每天最多 5 次。
     * 只认服务端结算出的 levelUps(离线补算也算),Redis 计数跨设备共享;
     * Redis 不可用时不做日限(家庭内互信),但不能阻断结算。
     */
    private void awardLevelUps(Long userId, Long familyId, int levelUps) {
        if (levelUps <= 0 || !pointsService.ruleEnabled(familyId, PointsRuleConst.GAME_HOMESTEAD)) {
            return;
        }
        int perLevel = pointsService.rulePoints(familyId, PointsRuleConst.GAME_HOMESTEAD);
        if (perLevel <= 0) {
            return;
        }
        String key = LEVEL_AWARD_KEY_PREFIX + userId + ":" + LocalDate.now();
        long usedBefore;
        try {
            long used = redis.opsForValue().increment(key, levelUps);
            if (used == levelUps) {
                redis.expire(key, Duration.ofSeconds(secondsUntilMidnight()));
            }
            usedBefore = used - levelUps;
        } catch (Exception e) {
            log.warn("小院升级积分计数失败,按未使用处理,userId={}", userId, e);
            usedBefore = 0L;
        }
        long allowed = Math.min(levelUps, Math.max(0L, LEVEL_AWARD_DAILY_LIMIT - usedBefore));
        if (allowed <= 0) {
            return;
        }
        pointsService.addRecord(userId, familyId, "REWARD", (int) (perLevel * allowed),
                "小院生活技能升级 " + allowed + " 次");
    }

    private long secondsUntilMidnight() {
        LocalDateTime now = LocalDateTime.now();
        return Duration.between(now, now.toLocalDate().plusDays(1).atStartOfDay()).getSeconds();
    }

    /** 背包增减:行不存在则插入(数量为 0 的行保留,不删行) */
    private void applyItems(Profile profile, Map<String, Long> gained, Map<String, Long> consumed) {
        Map<String, HomesteadItem> byCode = new HashMap<>();
        profile.items.forEach(item -> byCode.put(item.getItemCode(), item));
        for (Map.Entry<String, Long> entry : gained.entrySet()) {
            long delta = entry.getValue() == null ? 0 : entry.getValue();
            if (delta <= 0) {
                continue;
            }
            HomesteadItem row = byCode.get(entry.getKey());
            if (row == null) {
                HomesteadItem fresh = new HomesteadItem();
                fresh.setUserId(profile.player.getUserId());
                fresh.setItemCode(entry.getKey());
                fresh.setQty(Math.min(delta, HomesteadConst.MAX_ITEM_QTY));
                itemMapper.insert(fresh);
                profile.items.add(fresh);
                byCode.put(fresh.getItemCode(), fresh);
            } else {
                row.setQty(Math.min(HomesteadConst.MAX_ITEM_QTY, nz(row.getQty()) + delta));
                itemMapper.updateById(row);
            }
        }
        for (Map.Entry<String, Long> entry : consumed.entrySet()) {
            long delta = entry.getValue() == null ? 0 : entry.getValue();
            HomesteadItem row = byCode.get(entry.getKey());
            if (delta <= 0 || row == null) {
                continue;
            }
            row.setQty(Math.max(0L, nz(row.getQty()) - delta));
            itemMapper.updateById(row);
        }
    }

    // ------------------------------------------------------------------ 状态组装

    private AttackType equippedWeapon(Profile profile) {
        var gear = heldGear(profile, activeHand(profile));
        return gear == null ? null : gear.attackType();
    }

    private EquipmentDef heldGear(Profile profile, String hand) {
        var slot = wearRow(profile, hand);
        var row = slot == null || slot.getGearId() == null ? null : gearById(profile, slot.getGearId());
        return row == null ? null : content.gear(row.getGearCode());
    }

    private String activeHand(Profile profile) {
        boolean off = HomesteadHands.OFF.equals(profile.player.getActiveHand()) || heldGear(profile, HomesteadHands.MAIN) == null;
        return off && heldGear(profile, HomesteadHands.OFF) != null ? HomesteadHands.OFF : HomesteadHands.MAIN;
    }

    @Transactional
    public Map<String, Object> selectHand(Long userId, Long familyId, String hand, String opId) {
        Profile profile = load(userId, familyId);
        var settle = advance(profile, familyId);
        String slot = HomesteadHands.slot(hand);
        if (slot == null || !Set.of(HomesteadHands.MAIN, HomesteadHands.OFF).contains(slot) || heldGear(profile, slot) == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "这只手还没有武器");
        }
        if (allowOp(userId, opId)) {
            profile.player.setActiveHand(slot);
            playerMapper.updateProgress(profile.player);
        }
        return snapshot(profile, settle);
    }

    private long maxCombatHp(Profile profile) {
        return HomesteadDuel.maxHp(combatLoadout(profile));
    }

    private void requireAlive(Profile profile) {
        if (profile.campaign.vitals.reviveAt() > 0) throw new BizException(ResultCode.BAD_REQUEST, "休养结束后才能再次出战");
    }

    private void saveCampaign(Profile profile) {
        profile.player.setCombatJournal(profile.campaign.write());
    }

    private Map<String,Object> campaignView(Profile profile) {
        var campaign = profile.campaign;
        long max = maxCombatHp(profile);
        long now = Instant.now().toEpochMilli();
        var vitality = campaign.vitals.rest(max, now);
        var loadout = combatLoadout(profile);
        var stats = loadout.stats();
        Map<String, Object> view = new LinkedHashMap<>(Map.of("hp", vitality.hp(), "maxHp", max, "reviveAt", vitality.reviveAt(),
                "interval", loadout.weapon() == null ? 12 : loadout.weapon().interval, "critBp", stats.previewCritBp(),
                "stats", stats.view(),
                "seq", campaign.seq, "readyAt", campaign.readyAt, "reports", campaign.reports, "bossKills", campaign.bossKills));
        long maxMp = HomesteadDuel.playerMpMax(loadout);
        view.put("maxMp", maxMp);
        view.put("mp", campaign.lastMp == null ? maxMp : Math.min(maxMp, campaign.lastMp));
        view.put("rareBonusBp", stats.value(CombatStat.RARE_BONUS));
        var learned = learnedCraftBlueprints(profile);
        view.put("trailPatterns", HomesteadTrailBook.missingPatterns(profile.upgrades, learned.keySet()));
        view.put("earnings", campaign.earnings);
        view.put("masteredBooks", profile.combatBook.learnedCodes().stream()
                .filter(code -> profile.combatBook.levelOf(code) >= content.battleMaxLevel())
                .map(HomesteadCombatBook::bookCode).sorted().toList());
        view.put("learnedBooks", profile.combatBook.learnedCodes().stream().map(HomesteadCombatBook::bookCode).sorted().toList());
        view.put("foldProgress", blueprintProgress(learned, "BP_BLADE_FOLD", false));
        view.put("reviveHp", vitality.reviveAt() > now ? vitality.rest(max, vitality.reviveAt()).hp() : vitality.hp());
        view.put("healReadyAt", campaign.healReadyAt > now ? campaign.healReadyAt : 0L);
        return view;
    }

    /**
     * 打一场:被动数值与旧口径逐位一致,再叠加主动技能(蓝量 / 冷却 / 技能栏顺序)并记录对局事件。
     * maxEvents<=0 时不记事件;挂机补算可能一次打很多场,只保留最近一场(每场开打前 beginBattle 重开日志)。
     */
    private HomesteadDuel.BattleReport fight(Profile profile, ActionDef target, HomesteadDuel.Loadout gear,
                                             int powerBp, long seed, long max, long at, boolean finalBoss, boolean boss,
                                             int tier, int maxEvents) {
        var plan = battlePlan(profile, gear);
        var foe = new HomesteadDuel.Foe(target.battle(), finalBoss, monsterSlots(target.code()), 10000,
                10000, 10000, HomesteadFormation.CENTER, target.code());
        return fight(profile, List.of(foe), target.code(), target.battle().name(), powerBp, plan, gear,
                seed, max, at, boss, tier, maxEvents);
    }

    /** 一波多只怪的同一套流程:每只怪各自消耗法力并读条 */
    private HomesteadDuel.BattleReport fight(Profile profile, List<HomesteadDuel.Foe> foes, String code, String name,
                                             int powerBp, HomesteadDuel.BattlePlan plan,
                                             HomesteadDuel.Loadout gear, long seed, long max, long at,
                                             boolean boss, int tier, int maxEvents) {
        return fight(profile, foes, code, name, powerBp, plan, gear, seed, max, at, boss, tier, maxEvents, null);
    }

    private HomesteadDuel.BattleReport fight(Profile profile, List<HomesteadDuel.Foe> foes, String code, String name,
                                             int powerBp, HomesteadDuel.BattlePlan plan,
                                             HomesteadDuel.Loadout gear, long seed, long max, long at,
                                             boolean boss, int tier, int maxEvents, HomesteadWildCombat.Context wild) {
        var journal = profile.campaign;
        journal.rest(max, at);
        long hp0 = journal.vitals.hp();
        profile.waveSupply = null;
        var supply = HomesteadTrail.canUse(profile.upgrades, boss)
                ? HomesteadTrail.supply(profile.upgrades, trailGear(profile)) : null;
        var tactic = supply != null && supply.resonance() ? new HomesteadDuel.Tactic(supply.skill()) : null;
        var waveGear = supply == null ? gear : supply.apply(gear);
        var report = HomesteadDuel.duelWithProvisions(foes, waveGear, powerBp, seed,
                max, hp0, combatProvisions(profile, max, plan.playerMpMax(), at), plan, maxEvents, tactic, wild);
        if (supply != null) {
            int left = HomesteadTrail.spend(profile.upgrades, boss, report.outcome().won());
            profile.trailChanged = true;
            profile.waveSupply = new HomesteadCampaign.TrailUse(supply.skill(), supply.rank(),
                    left, supply.resonance(), tactic != null && tactic.triggered(), left == supply.charges());
        }
        profile.trailChanged |= HomesteadTrailBook.battle(profile.upgrades, code, boss, tier, report.outcome());
        journal.vitals = journal.vitals.after(report.outcome().hp(), tier, at);
        if (report.events() != null && !report.events().isEmpty()) {
            journal.lastMp = report.events().getLast().mp();
        }
        if (plan.run() == null) profile.combatBook.grant(report.casts(), content);
        else profile.combatBook.practice(report.casts(), content, journal.practice, plan.run().practiceXp);
        if (profile.battleWaves != null && maxEvents > 0) {
            long groupMax = HomesteadDuel.groupMax(foes);
            long enemyMpMax = foes.stream().mapToLong(foe -> foe.def().stats().mp()).sum();
            profile.battleWaves.add(HomesteadBattleLog.wave(code, name, boss, foes.size(),
                    report.outcome().won(), hp0, max, plan.playerMpMax(), plan.playerMpMax(),
                    groupMax, groupMax, enemyMpMax, enemyMpMax, foes, report));
            profile.battleWaves.getLast().put("cooldownBp", waveGear.stats().cooldownBp());
            if (profile.waveSupply != null) profile.battleWaves.getLast().put("supply", profile.waveSupply);
        }
        return report;
    }

    /** 掉书和战报使用出战武器的攻击方式组，空手按近战 */
    private static String battleSchool(HomesteadDuel.Loadout gear) {
        return HomesteadProfessions.schoolOf(gear == null ? null : gear.weapon());
    }

    /** 一只怪按模板能用的主动技能(与所在波的其他怪无关) */
    private List<HomesteadDuel.SkillSlot> monsterSlots(String source) {
        List<HomesteadDuel.SkillSlot> slots = new ArrayList<>();
        for (BattleSkillDef skill : content.enemyKit(source)) {
            if (skill != null) slots.add(new HomesteadDuel.SkillSlot(skill, 1));
        }
        return slots;
    }

    private List<String> configuredSkills(Profile profile) {
        return profile.combatBook.slotsOf(content, def -> def.reqLevel() <= skillGate(profile, def));
    }

    /** 单挑、区域和副本都从当前配装读取同一份玩家技能栏。 */
    private HomesteadDuel.BattlePlan battlePlan(Profile profile, HomesteadDuel.Loadout gear) {
        List<HomesteadDuel.SkillSlot> slots = configuredSkills(profile).stream()
                .map(code -> new HomesteadDuel.SkillSlot(content.battleSkill(code),
                        profile.combatBook.levelOf(code), profile.combatBook.triggerOf(code))).toList();
        List<HomesteadDuel.SkillSlot> passives = new ArrayList<>();
        for (BattleSkillDef def : content.passiveBattleSkills()) {
            if (profile.combatBook.learned(def.code())) {
                passives.add(new HomesteadDuel.SkillSlot(def, profile.combatBook.levelOf(def.code()), HomesteadCombatBook.Trigger.ALWAYS));
            }
        }
        return new HomesteadDuel.BattlePlan(new HomesteadDuel.SkillBook(slots), List.of(), passives,
                HomesteadDuel.playerMpMax(gear), 0);
    }

    /** 未学会前保留背包去重。普通战斗和宝箱在学会后可继续获得研读本，奇境规则不变。 */
    private void dropBooks(Profile profile, String source, long seed, int ppm, Map<String, Long> loot) {
        dropBooks(profile, source, seed, ppm, loot, false);
    }

    private void dropBooks(Profile profile, String source, long seed, int ppm, Map<String, Long> loot, boolean repeat) {
        var books = content.bookDrops(source);
        if (books.isEmpty()) return;
        int each = Math.min(HomesteadFinds.MAX_PPM, ppm) / books.size();
        for (int i = 0; i < books.size(); i++) {
            String book = books.get(i);
            long draw = HomesteadFinds.draw(seed, i == 0 ? "SKILL_BOOK" : "SKILL_BOOK:" + book);
            if (!HomesteadFinds.hit(draw, each)) continue;
            String skill = book.substring("BOOK_".length());
            if (profile.combatBook.learned(skill)) {
                if (repeat && profile.combatBook.levelOf(skill) < content.battleMaxLevel()) loot.merge(book, 1L, Long::sum);
            } else if (itemQty(profile, book) == 0) loot.putIfAbsent(book, 1L);
        }
    }

    /** 开一局新日志:挂机一场打一次就重开;副本十五波共用一个信封 */
    private void beginBattle(Profile profile, String kind, String region, String monster, String school, long at) {
        Map<String, Object> log = new LinkedHashMap<>();
        log.put("id", kind + ":" + at + ":" + profile.campaign.seq);
        log.put("at", at);
        log.put("kind", kind);
        log.put("region", region);
        log.put("monster", monster);
        log.put("school", school);
        String hand = activeHand(profile);
        EquipmentDef weapon = heldGear(profile, hand);
        log.put("attackType", weapon == null || weapon.attackType() == null ? "UNARMED" : weapon.attackType().name());
        log.put("attackHand", hand);
        if (weapon != null) log.put("weaponCode", weapon.code());
        profile.battleWaves = new ArrayList<>();
        log.put("waves", profile.battleWaves);
        profile.battle = log;
    }

    private Map<String, Object> battleView(Profile profile) {
        String json = profile.player.getBattleLog();
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, new TypeReference<Map<String, Object>>() {});
        } catch (RuntimeException ex) {
            log.warn("战斗日志解析失败,按空处理: userId={}", profile.player.getUserId(), ex);
            return null;
        }
    }

    /**
     * 所有武器共用顶层的顺序与触发条件。流派分组保留技能归属、学习门槛和旧客户端读取格式。
     */
    private Map<String, Object> combatSkillsView(Profile profile) {
        Map<String, Long> books = new LinkedHashMap<>();
        for (HomesteadItem row : profile.items) {
            if (nz(row.getQty()) > 0) books.put(row.getItemCode(), nz(row.getQty()));
        }
        List<String> order = configuredSkills(profile);
        var conditions = order.stream().map(profile.combatBook::triggerOf).toList();
        var loadout = combatLoadout(profile);
        var stats = loadout.stats();
        List<Map<String, Object>> schools = new ArrayList<>();
        for (String school : HomesteadCombatBook.SCHOOLS) {
            int schoolLevel = profile.professions.levelOf(school);
            List<Map<String, Object>> skills = new ArrayList<>();
            for (BattleSkillDef def : content.battleSkillsOf(school)) {
                skills.add(combatSkillRow(profile, def, books, order.indexOf(def.code()), loadout.weapon(), stats));
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("school", school);
            row.put("level", schoolLevel);
            row.put("xp", profile.professions.xpOf(school));
            row.put("xpToNext", profile.professions.xpToNext(school, content));
            row.put("order", order);
            row.put("triggers", conditions);
            row.put("skills", skills);
            schools.add(row);
        }
        List<Map<String, Object>> passives = new ArrayList<>();
        for (BattleSkillDef def : content.passiveBattleSkills()) {
            passives.add(combatSkillRow(profile, def, books, -1, loadout.weapon(), stats));
        }
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("maxLevel", content.battleMaxLevel());
        view.put("maxSlots", HomesteadCombatBook.MAX_SLOTS);
        view.put("activeSchool", HomesteadProfessions.schoolOf(equippedWeapon(profile)));
        view.put("order", order);
        view.put("triggers", conditions);
        view.put("schools", schools);
        view.put("passives", passives);
        view.put("levelUps", profile.combatBook.takeLevelUps());
        return view;
    }

    /** 技能行:解锁看对应维度的门槛,习得看技能书,等级/熟练度只对已学会的技能展示 */
    private Map<String, Object> combatSkillRow(Profile profile, BattleSkillDef def,
                                               Map<String, Long> books, int slot, AttackType weapon,
                                               HomesteadDuel.CombatStats stats) {
        boolean learned = profile.combatBook.learned(def.code());
        int level = profile.combatBook.levelOf(def.code());
        String book = HomesteadCombatBook.bookCode(def.code());
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("code", def.code());
        view.put("school", def.school());
        view.put("type", def.type());
        view.put("unlocked", def.reqLevel() <= skillGate(profile, def));
        view.put("learned", learned);
        view.put("book", book);
        view.put("bookQty", books.getOrDefault(book, 0L));
        view.put("studyXp", learned ? Math.min(HomesteadCombatBook.BOOK_XP, profile.combatBook.remainingXp(def.code(), content)) : 0);
        view.put("practice", profile.campaign.practice.getOrDefault(def.code(), 0));
        view.put("castsPerXp", HomesteadCombatBook.CASTS_PER_XP);
        view.put("reqLevel", def.reqLevel());
        view.put("gate", skillGate(profile, def));
        view.put("level", learned ? level : 0);
        view.put("xp", learned ? profile.combatBook.xpOf(def.code()) : 0);
        view.put("xpToNext", !learned || level >= content.battleMaxLevel() ? 0
                : content.battleXpForNextLevel(level));
        view.put("slot", slot);
        if (def.affinity() != null) view.put("affinityActive", def.affinity() == weapon);
        if (BattleSkillDef.TYPE_ATTACK.equals(def.type()) || BattleSkillDef.TYPE_DOT.equals(def.type())) {
            int bonus = HomesteadDuel.skillDamageBp(weapon, stats, def);
            view.put("effectivePowerBp", (long) def.scaledPower(level) * (10000 + bonus) / 10000);
        } else if (BattleSkillDef.TYPE_RESTORE.equals(def.type())) {
            view.put("effectivePowerBp", HomesteadDuel.restorePowerBp(weapon, def, level));
        }
        if (!def.effects().isEmpty()) {
            view.put("effectMs", def.effects().stream()
                    .map(effect -> HomesteadDuel.effectDurationMs(weapon, stats, def, effect)).toList());
        }
        return view;
    }

    /** 主动技能的内容视图(名称/描述/数值/解锁门槛),前端拼技能面板与日志文案 */
    private Map<String, Object> enemyDetails(ActionDef action) {
        var def = action.battle();
        var stats = def.stats();
        return Map.of("power", def.power(), "stats", stats, "intervalMs", stats.tempo() * 200,
                "skills", content.enemyKit(action.code()).stream().map(HomesteadService::battleSkillView).toList());
    }

    private static Map<String, Object> battleSkillView(BattleSkillDef def) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("code", def.code());
        view.put("school", def.school());
        view.put("type", def.type());
        view.put("name", def.name());
        view.put("nameEn", def.nameEn());
        view.put("desc", def.desc());
        view.put("descEn", def.descEn());
        view.put("icon", def.icon());
        view.put("mp", def.mp());
        view.put("cdMs", def.cdMs());
        view.put("recoverMs", def.recoverMs());
        view.put("durationMs", def.durationMs());

        view.put("castMs", def.castMs());
        view.put("target", def.target());
        view.put("shape", def.shape());
        view.put("channel", def.channel());
        view.put("element", def.element());
        view.put("dotKind", def.dotKind());
        if (def.affinity() != null) view.put("affinity", def.affinity());
        view.put("powerBp", def.powerBp());

        view.put("reqLevel", def.reqLevel());
        view.put("perLevelBp", def.perLevelBp());
        List<Map<String, Object>> effects = new ArrayList<>();
        for (BattleSkillDef.Effect effect : def.effects()) {
            Map<String, Object> one = new LinkedHashMap<>();
            one.put("stat", effect.stat());
            one.put("valueBp", effect.valueBp());
            one.put("durationMs", effect.durationMs());
            effects.add(one);
        }
        view.put("effects", effects);
        return view;
    }

    /** 料理与饮品只取战斗开始时仍在生效的增益，延续副本各波共用开战时间的规则。 */
    private HomesteadDuel.Provisions combatProvisions(Profile profile, long maxHp, long maxMp, long at) {
        int hp = 0, mp = 0;
        for (var buff : profile.buffs) {
            if (buff.getExpireAt() == null || toMillis(buff.getExpireAt()) <= at
                    || !EffectKind.TARGET_COMBAT.equals(buff.getTarget())) continue;
            if (EffectKind.REGEN_HP.equals(buff.getKind())) hp += nzInt(buff.getBp());
            if (EffectKind.REGEN_MP.equals(buff.getKind())) mp += nzInt(buff.getBp());
        }
        return new HomesteadDuel.Provisions(
                missing -> useCombatPortion(profile, EffectKind.HEAL, maxHp, missing, 1L),
                (missing, required) -> useCombatPortion(profile, EffectKind.RESTORE_MP, maxMp, missing, required), hp, mp);
    }

    private static long combatPortion(long max, int bp) {
        return Math.max(1L, max * Math.clamp(bp, 0, HomesteadConst.BP_BASE) / HomesteadConst.BP_BASE);
    }

    private long useCombatPortion(Profile profile, String kind, long max, long missing, long required) {
        if (missing <= 0 || max <= 0) return 0L;
        String picked = null;
        long best = 0L;
        for (HomesteadCarry row : profile.carry) {
            // 旧版治疗饮品仍可通过水囊补血；回气只从水囊取。
            if (!ItemDef.CAT_DRINK.equals(row.getBag())
                    && !(EffectKind.HEAL.equals(kind) && ItemDef.CAT_FOOD.equals(row.getBag()))) continue;
            if (nz(row.getQty()) <= profile.foodUsed.getOrDefault(row.getItemCode(), 0L)) continue;
            var item = content.item(row.getItemCode());
            if (item == null || item.buff() == null || !kind.equals(item.buff().kind())) continue;
            // 基础份量放得下才用。食盒或水囊加成只补到上限，升级后不能反而吃不到。
            boolean mana = EffectKind.RESTORE_MP.equals(kind);
            int base = item.buff().bp();
            if ((mana ? base : combatPortion(max, base)) > missing) continue;
            int bp = HomesteadCarryRules.scaleBp(base, carryBonusBp(profile, row.getBag()));
            long portion = Math.min(missing, mana ? bp : combatPortion(max, bp));
            if (portion >= required && portion > best) {
                best = portion;
                picked = item.code();
            }
        }
        if (picked != null) profile.foodUsed.merge(picked, 1L, Long::sum);
        return best;
    }

    private void flushMeals(Profile profile) {
        profile.foodUsed.forEach((item, qty) -> takeCarry(profile, item, qty));
        profile.foodUsed.clear();
    }

    /** 随身补给按物品码合计一份快照(同一物品分装多行也只记一条) */
    private static Map<String, Long> carrySnapshot(Profile profile) {
        Map<String, Long> out = new LinkedHashMap<>();
        for (HomesteadCarry row : profile.carry) out.merge(row.getItemCode(), nz(row.getQty()), Long::sum);
        return out;
    }

    /** 快照与当前随身数量之差里减少的部分,就是这一场消耗掉的补给 */
    private static Map<String, Long> carryConsumed(Profile profile, Map<String, Long> before) {
        if (before.isEmpty()) return Map.of();
        Map<String, Long> after = carrySnapshot(profile);
        Map<String, Long> out = new LinkedHashMap<>();
        before.forEach((item, qty) -> {
            long used = qty - after.getOrDefault(item, 0L);
            if (used > 0) out.put(item, used);
        });
        return out;
    }

    /**
     * 打一轮战斗:当场结算(不再占工作位、没有路程等待),入场费开打即扣,快照里带回本轮战报。
     * 区域一轮 = 十波(前九波 2~5 只小怪、第十波首领);副本是同一张图的精英版(门票与奖励更高);
     * 单挑一只不收入场费。手动挑战只打一轮，持续战斗走可离线补算的战斗队列。
     * 旧存档里在途的 DUNGEON 服务任务仍由 dungeonUnit 兼容结算。
     */
    @Transactional
    public Map<String,Object> challenge(Long userId, Long familyId, String regionCode, String monster, long expected,
                                        String opId) {
        return challenge(userId, familyId, regionCode, monster, expected, "NORMAL", null, opId);
    }

    @Transactional
    public Map<String,Object> challenge(Long userId, Long familyId, String regionCode, String monster, long expected,
                                        String difficulty, Integer loadoutIndex, String opId) {
        BattleDifficulty grade = content.difficulties().stream().filter(d -> d.code().equals(difficulty)).findFirst()
                .orElseThrow(() -> new BizException(ResultCode.BAD_REQUEST, "请选择有效的战斗难度"));
        Profile profile = load(userId, familyId);
        var settle = advance(profile, familyId);
        var region = HomesteadDungeon.get(regionCode);
        if (region == null || (monster != null && !region.contains(monster)))
            throw new BizException(ResultCode.BAD_REQUEST, "请选择地图内的对手");
        if (monster != null && region.deep()) throw new BizException(ResultCode.BAD_REQUEST, "副本只能整轮挑战");
        if (monster != null && region.boss().equals(monster)) {
            throw new BizException(ResultCode.BAD_REQUEST, "首领只会在区域整轮的最后压阵，不能单独挑战");
        }
        var journal = profile.campaign;
        if (expected != journal.seq) {
            var previous = journal.reports.stream().filter(row -> row.sequence() == expected && regionCode.equals(row.region())
                    && java.util.Objects.equals(monster, row.target()) && grade.code().equals(row.difficulty())).findFirst();
            if (previous.isPresent()) {
                // 同一次点击重放:返回当时那一轮的战报,不扣费也不再打
                var result = snapshot(profile, settle);
                result.put("battleReport", previous.get());
                return result;
            }
            throw new BizException(ResultCode.BAD_REQUEST, "出战记录已更新，请刷新后再试");
        }
        requireAlive(profile);
        int fee = monster == null ? region.entryFee() : 0;
        if (nz(profile.player.getCoins()) < fee) throw new BizException(ResultCode.BAD_REQUEST, "入场铜板不足");
        if (allowOp(userId, opId)) {
            // 显式指定配装序号就换上;重放命中历史时已在上面提前返回,不会二次换装
            Integer applied = prepareLoadout(profile, userId, loadoutIndex);
            long at = Instant.now().toEpochMilli();
            long seed = HomesteadEngine.mix64(userId ^ ((long)regionCode.hashCode() << 32) ^ journal.seq);
            profile.player.setCoins(nz(profile.player.getCoins()) - fee);
            // 出战是瞬时结算:在做的活(挂机动作/服务)先连半截进度收回队列,打完接着做,队列不丢
            captureRunningHead(profile, at);
            saveQueue(profile);
            var report = resolveRun(profile, region, monster, expected, seed, at, grade, applied, null);
            // 打完把队头接着点亮,工作从半截进度续上
            startQueueHead(profile);
            saveCombat(profile);
            saveQueue(profile);
            playerMapper.updateProgress(profile.player);
            var result = snapshot(profile, settle);
            result.put("battleReport", report);
            return result;
        }
        return snapshot(profile, settle);
    }

    /**
     * 副本结算主体:按开工时记下的种子打完整条路线,发奖、记战报、推进序号,返回战报。
     * 调用前已校验 expected == journal.seq(否则返回 STALE 中止)。
     */
    private HomesteadCampaign.Report resolveRun(Profile profile, HomesteadDungeon.Region region,
                                                String monster, long expected, long seed, long at,
                                                BattleDifficulty grade, Integer applied, String entryId) {
        long userId = profile.player.getUserId();
        String regionCode = region.code();
        var journal = profile.campaign;
        List<List<String>> roster = monster == null
                ? HomesteadDungeon.waves(region, seed) : List.of(List.of(monster));
        var waves = new ArrayList<HomesteadCampaign.Wave>();
        var loot = new LinkedHashMap<String, Long>();
        long max = maxCombatHp(profile), xp = 0, coins = 0;
        var loadout = combatLoadout(profile);
        // 装备收益属性:经验/铜板/稀有掉率,整场统一折算
        var ratings = loadout.stats();
        int xpBp = 10000 + ratings.value(CombatStat.XP_BONUS);
        int coinBp = 10000 + ratings.value(CombatStat.COIN_BONUS);
        int rareBp = 10000 + ratings.value(CombatStat.RARE_BONUS);
        var openingAction = content.action(roster.getFirst().getFirst());
        // 开打前的随身快照:打完用差额倒推这一场真吃掉/喝掉的补给(干粮在收工统一扣、饮品开战即扣)
        var carryBefore = carrySnapshot(profile);
        battleDrink(profile, userId, openingAction, at);
        // Each route uses one skill, one loadout and a single encounter timestamp.
        int powerBp = effectiveBonus(profile, openingAction, at).powerBp();
        List<String> blueprints = new ArrayList<>();
        beginBattle(profile, "DUNGEON", regionCode, monster, battleSchool(loadout), at);
        var encounter = new HomesteadEncounter(region, grade);
        int clearedLevel = 1;
        for (List<String> group : roster) {
            int count = group.size();
            long waveSeed = HomesteadEngine.mix64(seed + waves.size());
            var foes = HomesteadEncounter.formation(content, region, grade, group, waves.size(), waveSeed, monster != null);
            int fighters = foes.size();
            boolean boss = group.contains(region.boss());
            int waveLevel = group.stream().mapToInt(code -> content.action(code).level()).max().orElse(1);
            ActionDef lead = content.action(group.getFirst());
            var plan = battlePlan(profile, loadout).in(encounter);
            String name = fighters == 1 ? lead.battle().name() : lead.battle().name() + " ×" + fighters;
            var outcome = fight(profile, foes, lead.code(), name, powerBp, plan, loadout,
                    waveSeed, max, at, boss, region.tier(), HomesteadDuel.MAX_EVENTS).outcome();
            waves.add(new HomesteadCampaign.Wave(lead.code(), boss, outcome, profile.waveSupply));
            if (!outcome.won()) {
                if (monster != null) xp += Math.max(1, lead.xp() * 3 / 10);
                break;
            }
            // 一窝怪的奖励按整波给:经验按只数递减叠加(2 只 1.6 倍、4 只 2.8 倍),
            // 采集物只滚领队那份,其余每只 55% 概率再掉一份
            clearedLevel = Math.max(clearedLevel, waveLevel);
            xp += HomesteadDungeon.waveXp(lead, count);
            lead.yields().forEach(drop -> loot.merge(drop.item(), grade.quantity(
                    1L + Long.remainderUnsigned(waveSeed, 2), waveSeed ^ drop.item().hashCode()), Long::sum));
            for (int extra = 1; extra < count; extra++) {
                long drawExtra = HomesteadEngine.mix64(waveSeed ^ (extra * 0x632BE59BD9B4E019L));
                if (Long.remainderUnsigned(drawExtra, 100) >= 55) continue;
                ActionDef other = content.action(group.get(extra));
                var yields = other.yields();
                if (yields.isEmpty()) continue;
                loot.merge(yields.getFirst().item(), grade.quantity(1, drawExtra), Long::sum);
            }
            int i = 0;
            for (var rare : lead.rares()) {
                long draw = HomesteadEngine.mix64(waveSeed ^ (++i * 0x94D049BB133111EBL));
                int ppm = (int) Math.min(1_000_000L,
                        (long) rare.chancePpm() * grade.rareBp() / 10000 * rareBp / 10000);
                if (HomesteadEngine.rareHit(draw, ppm)) loot.merge(rare.item(), rare.qty(), Long::sum);
            }
            if (boss && monster == null) {
                // 副本的首领多掉一块碎片(碎片码由地图显式给出)
                loot.merge(region.shard(), grade.quantity(region.deep() ? 2L : 1L, waveSeed), Long::sum);
            }
            if (boss) journal.bossKills++;
            // 每只参战怪物都有自己的书目。保留领怪原种子，同种怪物并排时也各自判定。
            for (int member = 0; member < count; member++) {
                String source = group.get(member);
                long bookSeed = member == 0 ? waveSeed : HomesteadFinds.draw(waveSeed, "MEMBER:" + member);
                dropBooks(profile, source, bookSeed,
                        HomesteadFinds.bookPpm(region.boss().equals(source), region.deep(), grade.rareBp()), loot, true);
            }
            long trailDraw = HomesteadFinds.draw(waveSeed, "TRAIL");
            if (HomesteadFinds.hit(trailDraw, HomesteadFinds.SPECIAL)) {
                var pending = HomesteadTrailBook.missingPatterns(profile.upgrades, learnedCraftBlueprints(profile).keySet());
                blueprints.addAll(awardPattern(profile, pending.getOrDefault(lead.code(), List.of()),
                        HomesteadCrafting.TRAIL, trailDraw, HomesteadFinds.SPECIAL));
            }
        }
        boolean won = waves.getLast().result().won();
        if (won && waves.getLast().boss()) {
            boolean cliff = "HUNT_BOSS_4".equals(region.boss());
            if (cliff) blueprints.addAll(discoverCraftBlueprints(profile, "BATTLE", region.tier(), seed));
            if (cliff && (region.deep() || grade.hpBp() > 10_000)) {
                blueprints.addAll(discoverCraftBlueprints(profile, "BATTLE_CHALLENGE", region.tier(), seed));
            } else if (region.tier() >= 4) {
                blueprints.addAll(trackCraftBlueprint(profile, "BP_BLADE_FOLD", null, 5, seed));
            }
        }
        // 副本的经验同档多五成
        xp = HomesteadDungeon.routeXp(region, grade, xp) * xpBp / 10000;
        // Regions award cleared waves. A lost single duel still grants the loss share.
        List<ActionDef> rosterActions = new ArrayList<>(roster.stream()
                .map(group -> content.action(group.getFirst()))
                .filter(java.util.Objects::nonNull)
                .toList());
        if (rosterActions.isEmpty() && openingAction != null) rosterActions.add(openingAction);
        var professionXpBp = taskAwareProfessionXpBp(profile, rosterActions);
        var professionXp = monster != null && !won
                ? profile.professions.grant(openingAction.xp() * grade.xpBp() / 10000, false, loadout.weapon(), content, professionXpBp)
                : profile.professions.grant(xp, true, loadout.weapon(), content, professionXpBp, clearedLevel);
        xp = trainingTotal(professionXp);
        profile.battle.put("professionXp", professionXp);
        profile.battle.put("difficulty", grade.code());
        profile.battle.put("loadoutApplied", applied);
        if (won && monster == null) {
            // 通关按地图和难度计算铜板。图样只在合格的原装备池中抽选一次。
            coins = HomesteadDungeon.clearReward(region, grade) * coinBp / 10000;
            profile.player.setCoins(clampCoins(nz(profile.player.getCoins()) + region.entryFee() + coins));
            for (String code : region.monsters()) loot.merge(content.action(code).yields().getFirst().item(),
                    grade.quantity(1, seed ^ code.hashCode()), Long::sum);
            long roll = HomesteadFinds.draw(seed, "DUNGEON_GEAR");
            if (HomesteadFinds.hit(roll, HomesteadFinds.dungeonPpm(region.tier(), region.deep(), grade.rareBp(), rareBp))) {
                var pool = dungeonPatternPool(region);
                if (!pool.isEmpty()) {
                    var reward = pool.get((int) Long.remainderUnsigned(HomesteadEngine.mix64(roll), pool.size()));
                    blueprints.addAll(unlockRewardBlueprint(profile, reward.code(), "BATTLE"));
                }
            }
        }
        flushMeals(profile);
        var consumed = carryConsumed(profile, carryBefore);
        persistDungeonRewards(profile, loot);
        advanceDungeonQuests(profile, region.code(), waves);
        profile.player.setTotalBattles(nz(profile.player.getTotalBattles()) + waves.size());
        profile.player.setTotalWins(nz(profile.player.getTotalWins()) + waves.stream().filter(w -> w.result().won()).count());
        journal.readyAt = 0L;
        var report = new HomesteadCampaign.Report(regionCode, monster, expected, at, won, waves, loot, null,
                coins, xp, professionXp, grade.code(), applied, consumed, blueprints);
        journal.record(report);
        journal.credit(entryId == null ? "RUN:" + expected : entryId, report,
                monster == null ? region.entryFee() : 0, encounter.practiceXp);
        journal.seq++;
        ActionDef active = content.action(profile.player.getActionCode());
        if (!won && active != null && active.battle() != null) {
            profile.player.setActionCode(null);
            profile.player.setActionProgressMs(0L);
        }
        return report;
    }

    /** The player lock spans the encounter and the loot upsert. A repeated sequence returns before awarding loot. */
    private void persistDungeonRewards(Profile profile, Map<String, Long> loot) {
        Long userId = profile.player.getUserId();
        if (!loot.isEmpty()) {
            itemMapper.addDungeonLoot(userId, loot, HomesteadConst.MAX_ITEM_QTY);
            Map<String, HomesteadItem> bag = new HashMap<>();
            profile.items.forEach(row -> bag.put(row.getItemCode(), row));
            loot.forEach((code, amount) -> {
                HomesteadItem row = bag.get(code);
                if (row == null) {
                    row = new HomesteadItem();
                    row.setUserId(userId);
                    row.setItemCode(code);
                    profile.items.add(row);
                }
                row.setQty(Math.min(HomesteadConst.MAX_ITEM_QTY, nz(row.getQty()) + amount));
            });
        }
    }

    private HomesteadProfessions readProfessions(Profile profile) {
        int legacyLevel = profile.skills.stream().mapToInt(row -> nzInt(row.getLevel())).max().orElse(1);
        return HomesteadProfessions.read(profile.player.getProfessions(), objectMapper, legacyLevel, equippedWeapon(profile))
                // 七维场地:对应维度的场地每升一级,该维度有效等级 +1(只影响读取,不落库)
                .withLevelBonus(HomesteadBonus.professionLevelBonus(content, buildingLevels(profile)));
    }

    private HomesteadDuel.Loadout combatLoadout(Profile profile) {
        var worn = wornList(profile);
        return new HomesteadDuel.Loadout(equippedWeapon(profile),
                HomesteadBonus.combatStats(content, worn, crownedSets(profile)), profile.professions,
                HomesteadArts.of(content, heldGear(profile, activeHand(profile)), worn));
    }

    private HomesteadQueueSupply.Bill projectSupply(Profile profile, HomesteadQueueSupply supply, QueueJob job) {
        if (job.isService() && job.service().tradeBatch()) {
            var service = job.service();
            String target = service.swapTarget();
            int sharesPerExecution = HomesteadQueueSupply.guaranteedShares(
                    serviceJobEffBp(profile, service));
            int left = (int) (service.qty() - serviceProcessed(service));
            if (target == null) {
                return supply.appendTradeExecutions(service.target(), 1, left, sharesPerExecution,
                        null, 0, 0);
            }
            var offer = service.extra();
            return supply.appendTradeExecutions(service.target(), asLong(offer.get("sourceQty")), left,
                    sharesPerExecution, target, asLong(offer.get("targetQty")), asLong(offer.get("coins")));
        }
        if (job.isService()) {
            var service = job.service();
            var extra = service.extra();
            boolean tool = HomesteadServiceTime.TOOL.equals(service.kind());
            if ((tool || service.batchLimit() > 0) && extra != null && extra.get("craftBase") instanceof String
                    && (tool ? content.tool(service.target()) != null : content.gear(service.target()) != null)
                    && !Boolean.TRUE.equals(extra.get("useFind"))) {
                var base = jobCraftBase(service, 0, List.of());
                var spec = jobCraftSpec(service);
                String workshop = tool ? HomesteadCrafting.toolWorkshop(content.tool(service.target()))
                        : HomesteadCrafting.equipmentWorkshop(content.gear(service.target()));
                var cost = craftInputs(profile, workshop, base.coins(), base.materials(), false,
                        tool ? HomesteadServiceFind.SALVAGE : HomesteadServiceFind.ENHANCE,
                        spec != null ? spec.tier() : 1, spec);
                int sharesPerExecution = HomesteadQueueSupply.guaranteedShares(
                        serviceJobEffBp(profile, service));
                int left = (int) (service.qty() - serviceProcessed(service));
                return supply.appendInputsExecutions(cost.materials(), left, sharesPerExecution,
                        cost.coins(), tool ? 1 : MAX_CRAFT_QTY);
            }
        }
        // 战斗、随机服务和旧版多段订单没有普通配方可用，不能把它们之后的余量当成确定库存。
        ActionDef action = job.action() == null || job.foodOrder() != null ? null : content.action(job.action());
        int level = action == null ? 0 : skillOf(profile, action.skill()).getLevel();
        boolean random = action != null && content.production() != null && content.production().gatherAll(action.code());
        return supply.append(action, job.times() == 0 ? 0 : job.times() - job.done(), level, random);
    }

    private Map<String, Object> snapshot(Profile profile, HomesteadEngine.SettleResult settle) {
        HomesteadPlayer player = profile.player;
        long nowMs = Instant.now().toEpochMilli();
        Map<String, Object> playerView = new LinkedHashMap<>();
        playerView.put("gearCraftTier", player.getGearCraftTier());
        playerView.put("blueprints", visibleCraftBlueprints(profile));
        playerView.put("projects", profile.projects);
        int nextTier = nextBand(player.getGearCraftTier());
        if (nextTier != 0) playerView.put("research", researchGearCost(nextTier));
        playerView.put("coins", nz(player.getCoins()));
        playerView.put("explorePoints", nz(player.getExplorePoints()));
        playerView.put("actionCode", player.getActionCode());
        playerView.put("actionSeq", nz(player.getActionSeq()));
        playerView.put("progressMs", nz(player.getActionProgressMs()));
        playerView.put("totalActions", nz(player.getTotalActions()));
        playerView.put("totalBattles", nz(player.getTotalBattles()));
        playerView.put("totalWins", nz(player.getTotalWins()));
        playerView.put("taskToken", nzInt(player.getTaskToken()));
        playerView.put("lastSettleAt", toMillis(player.getLastSettleAt()));

        List<Map<String, Object>> queueRows = new ArrayList<>();
        var supply = new HomesteadQueueSupply(qtyMap(profile.items), content.crafting(), nz(profile.player.getCoins()));
        for (int queueIndex = 0; queueIndex < profile.queue.size(); queueIndex++) {
            QueueJob job = profile.queue.get(queueIndex);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("index", queueIndex);
            row.put("entryId", job.entryId());
            var bill = projectSupply(profile, supply, job);
            if (bill != null) row.put("supply", bill);
            row.put("action", job.action());
            row.put("times", Math.max(0, job.times()));
            row.put("done", Math.max(0, job.done()));
            // 战斗任务没有动作码,靠 region(可空)+monster(可空=整区/副本整轮)识别
            row.put("region", job.region());
            row.put("monster", job.monster());
            row.put("difficulty", job.difficulty());
            row.put("loadout", job.loadout());
            if (job.foodOrder() != null) {
                row.put("foodOrder", job.foodOrder());
            }
            // 被「立即执行」挤下队的活保留已做的进度,轮回来时接着做
            row.put("progressMs", job.battle() ? 0L : job.progress());
            long nextAt = nz(job.nextAt());
            if (queueIndex == 0 && job.battle() && profile.campaign.vitals != null
                    && (job.times() == 0 || job.remaining() > 0)) {
                nextAt = Math.max(nextAt, profile.campaign.vitals.reviveAt());
            }
            row.put("nextAt", nextAt);
            // 服务任务(制造/强化/拆解/换物…):没有动作码,靠 kind+target 认身份,按 done/qty 显示件数
            ServiceJob service = job.service();
            if (service != null) {
                row.put("serviceKind", service.kind());
                row.put("serviceTarget", service.target());
                if (job.batchLimit() > 0) row.put("batchLimit", job.batchLimit());
                if (service.swapTarget() != null) {
                    row.put("swapTarget", service.swapTarget());
                    row.put("sourceQty", asLong(service.extra().get("sourceQty")));
                    row.put("targetQty", asLong(service.extra().get("targetQty")));
                    row.put("swapFee", asLong(service.extra().get("coins")));
                }
                row.put("serviceQty", Math.max(1, service.qty()));
                row.put("perMs", service.perMs());
                if (service.extra() != null && service.extra().get("craftChoices") instanceof Map<?, ?> choices && !choices.isEmpty()) {
                    row.put("craftChoices", choices);
                    if (Boolean.TRUE.equals(service.extra().get("replace"))) row.put("replace", true);
                }
            }
            queueRows.add(row);
        }
        playerView.put("queue", queueRows);
        if (!queueRows.isEmpty()) {
            playerView.put("queueStock", supply.atTail());
            playerView.put("queueCoins", supply.coinsAtTail());
            playerView.put("queueSpare", supply.spare());
        }
        playerView.put("queueSlots", profile.queueSlots);
        playerView.put("queueMax", HomesteadConst.QUEUE_SLOTS_MAX);
        // 下一格的铜板价(已到顶为 0,前端据此隐藏扩容按钮)
        playerView.put("queueExpandCost", profile.queueSlots >= HomesteadConst.QUEUE_SLOTS_MAX
                ? 0L : HomesteadConst.QUEUE_EXPAND_COINS[profile.queueSlots]);

        List<Map<String, Object>> skills = new ArrayList<>();
        for (SkillDef def : content.skills()) {
            HomesteadSkill row = skillOf(profile, def.code());
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("code", def.code());
            view.put("kind", def.kind());
            view.put("level", row.getLevel());
            view.put("xp", nz(row.getXp()));
            view.put("xpToNext", row.getLevel() >= content.maxLevel() ? 0 : content.xpForNextLevel(row.getLevel()));
            var river = HomesteadRiver.bonus(profile.upgrades, def.code(), def.kind());
            // 采集列表可以查看非当前技能。按手艺取一次实效，不把正在工作的精华加成套到另一门。
            if (SkillDef.KIND_GATHER.equals(def.kind())) {
                var actions = content.actionsOf(def.code());
                if (!actions.isEmpty()) view.put("essenceBp", effectiveBonus(profile, actions.getFirst(), nowMs).essenceBp());
            }
            // 配方追溯只算等级保证的每次执行份额。装备可换、临时增益会到期，不把它们算进保底。
            Map<Integer, Integer> guaranteed = new LinkedHashMap<>();
            for (ActionDef action : content.actionsOf(def.code())) {
                if (action.level() > row.getLevel()) continue;
                int minimum = HomesteadQueueSupply.minimumGatherRuns(row.getLevel(), action.level());
                if (minimum > 1) guaranteed.putIfAbsent(action.level(), minimum);
            }
            if (!guaranteed.isEmpty()) view.put("gatherMinimumRuns", guaranteed);
            int trailSpeed = HomesteadTrail.lifeBp(profile.upgrades, def.code());
            if (trailSpeed > 0) view.put("trailSpeedBp", trailSpeed);
            if (!HomesteadBonus.NONE.equals(river)) {
                view.put("riverBonus", Map.of("speedBp", river.speedBp(), "xpBp", river.xpBp(),
                        "yieldBp", river.yieldBp(), "saveBp", river.saveBp()));
            }
            skills.add(view);
        }

        List<Map<String, Object>> items = new ArrayList<>();
        int convertLevel = skillOf(profile, HomesteadTrade.CONVERT).getLevel();
        int bargainLevel = skillOf(profile, HomesteadTrade.TRADE).getLevel();
        for (HomesteadItem row : profile.items) {
            if (nz(row.getQty()) <= 0) {
                continue;
            }
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("code", row.getItemCode());
            view.put("qty", row.getQty());
            int tier = content.tierOfItem(row.getItemCode());
            if (!content.swapPool(row.getItemCode()).isEmpty()) {
                view.put("conversionRateBp", HomesteadTrade.swapRate(convertLevel, tier));
            }
            ItemDef item = content.item(row.getItemCode());
            if (item != null && item.sellPrice() > 0) {
                view.put("bargainRateBp", HomesteadTrade.bargainRate(bargainLevel, Math.max(1, tier)));
            }
            items.add(view);
        }

        List<Map<String, Object>> tools = new ArrayList<>();
        Map<String, Long> toolInventory = qtyMap(profile.items);
        for (ToolDef def : content.tools()) {
            HomesteadTool row = toolRow(profile, def.code());
            int tier = row == null ? 0 : nzInt(row.getTier());
            int enhance = row == null ? 0 : nzInt(row.getEnhance());
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("code", def.code());
            view.put("tier", tier);
            view.put("enhance", enhance);
            view.put("wear", row == null ? 0 : nzInt(row.getWear()));
            view.put("wornLevel", row == null ? 0 : nzInt(row.getWornLevel()));
            boolean crowned = row != null && nzInt(row.getCrowned()) > 0;
            view.put("crowned", crowned);
            var previous = row == null ? null : decodeCraftSpec(row.getCraftSpec());
            view.put("craftSpec", previous);
            if (tier > 0 && tier < HomesteadConst.MAX_TOOL_TIER) {
                view.put("nextCost", toolNextCost(profile, def, tier, previous, toolInventory));
            }
            view.put("canCrown", !crowned && tier >= HomesteadConst.MAX_TOOL_TIER);
            view.put("enhanceRate", content.enhance() == null || tier <= 0
                    ? 0
                    : enhanceRate(profile, enhance, tier, def.skill()));
            // 工具也是装备:穿在哪格(WEAPON / OFF_HAND),没穿为 null
            view.put("wornSlot", toolWornSlot(profile, def.code()));
            // 保养件:这件工具的修具优先件与库存(没库存时前端退回修具石口径)
            String maintainCode = HomesteadConst.MAINTENANCE_BY_SKILL.get(def.skill());
            if (maintainCode != null) {
                view.put("maintainItem", maintainCode);
                view.put("maintainQty", itemQty(profile, maintainCode));
            }
            tools.add(view);
        }

        List<HomesteadBonus.WornGear> worn = wornList(profile);
        List<Map<String, Object>> gear = new ArrayList<>();
        // 卖价加成与穿戴无关,整份快照只算一次,避免每件装备重算一遍加成
        HomesteadBonus.Bonus sellBonus = effectiveBonus(profile, null, nowMs);
        var loadoutIds = mergeLoadoutIds(profile);
        for (HomesteadGear row : profile.gear) {
            if (content.gear(row.getGearCode()) == null) {
                continue;
            }
            gear.add(gearView(profile, row, sellBonus, loadoutIds));
        }

        List<Map<String, Object>> wear = new ArrayList<>();
        for (String slot : HomesteadConst.GEAR_SLOTS) {
            HomesteadWear row = wearRow(profile, slot);
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("slot", slot);
            view.put("gearId", row == null ? null : row.getGearId());
            view.put("toolCode", row == null ? null : row.getToolCode());
            wear.add(view);
        }

        List<Map<String, Object>> buildings = new ArrayList<>();
        for (BuildingDef def : content.buildings()) {
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("code", def.code());
            HomesteadBuilding row = buildingRow(profile, def.code());
            view.put("level", row.getLevel());
            if (nz(row.getFinishAt()) > 0) {
                view.put("targetLevel", row.getLevel() + 1);
                view.put("startedAt", content.constructionSchedule(row.getLevel())
                        .startedAt(row.getLevel(), nz(row.getConstructionAt()), nz(row.getFinishAt())));
                view.put("constructionAt", row.getConstructionAt());
                view.put("finishAt", row.getFinishAt());
                ConstructionAccelerationDef acc = content.constructionAcceleration();
                view.put("workers", nzInt(row.getWorkers()));
                view.put("maxWorkers", acc.maxWorkers());
                view.put("workerTotalMs", workerTotalMs(row, acc));
                long shareMs = workerNextShareMs(row, acc);
                view.put("workerShareMs", shareMs);
                view.put("workerCoins", workerCoinsFor(workerSavedMs(row, acc, nowMs)));
                view.put("acceleration", accelerationView(profile, def, row, nowMs));
            }
            buildings.add(view);
        }

        ActionDef current = content.action(player.getActionCode());
        HomesteadBonus.Bonus bonus = effectiveBonus(profile, current, nowMs);
        int currentLevel = current == null
                ? profile.skills.stream().mapToInt(row -> nzInt(row.getLevel())).max().orElse(1)
                : skillOf(profile, current.skill()).getLevel();
        int shownEfficiency = current == null ? bonus.efficiencyBp()
                : HomesteadEngine.totalEfficiencyBp(bonus.efficiencyBp(), currentLevel, current.level(),
                current.battle() != null);
        Map<String, Object> bonusView = new LinkedHashMap<>();
        bonusView.put("speedBp", bonus.speedBp());
        bonusView.put("xpBp", bonus.xpBp());
        bonusView.put("yieldBp", bonus.yieldBp());
        bonusView.put("rareBp", bonus.rareBp());
        bonusView.put("efficiencyBp", shownEfficiency);
        bonusView.put("saveBp", bonus.saveBp());
        bonusView.put("sellBonusBp", sellBonus.sellBonusBp());
        bonusView.put("sellCarryBp", saleCarry(profile));
        bonusView.put("essenceBp", bonus.essenceBp());
        bonusView.put("gatherProcessBp", bonus.gatherProcessBp());
        var tradeBonus = serviceBonus(profile, HomesteadTrade.TRADE);
        bonusView.put("bargainPremiumBp", tradeBonus.sellBonusBp() + serviceHandBonus(profile));
        bonusView.put("bargainSaveBp", tradeBonus.saveBp());
        bonusView.put("powerBp", bonus.powerBp());
        bonusView.put("capHours", HomesteadConst.OFFLINE_CAP_HOURS + bonus.extraCapHours());
        QuestBoard.TaskBonus taskBonus = QuestBoard.taskBonus(content, taskGearList(profile));
        bonusView.put("taskWorkSpeedBp", taskBonus.workSpeedBp());
        bonusView.put("taskWorkXpBp", taskBonus.workXpBp());
        bonusView.put("taskDamageBp", taskBonus.damageBp());

        List<Map<String, Object>> buffs = new ArrayList<>();
        for (HomesteadBuff buff : profile.buffs) {
            long expireAt = toMillis(buff.getExpireAt());
            if (expireAt <= nowMs) {
                continue;
            }
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("item", buff.getItemCode());
            view.put("kind", buff.getKind());
            view.put("target", buff.getTarget());
            view.put("bp", nzInt(buff.getBp()));
            view.put("expireAt", expireAt);
            view.put("remainingMs", expireAt - nowMs);
            buffs.add(view);
        }

        int power = HomesteadBonus.powerOf(content, worn, crownedSets(profile));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("player", playerView);
        out.put("skills", skills);
        out.put("professions", professionView(profile, bonus.powerBp()));
        out.put("items", items);
        out.put("gatheringDiscoveries", gatheringDiscoveries(profile));
        out.put("tools", tools);
        out.put("offhandTools", workHandViews(profile));
        out.put("gear", gear);
        out.put("wear", wear);
        out.put("power", power);
        var gates = expansions(profile, power);
        out.put("expansions", gates);
        // 达标后换装不收回入口。只有初次达标需要写回。
        boolean unlocked = false;
        for (var entry : gates.entrySet()) {
            if (Boolean.TRUE.equals(entry.getValue().get("open"))
                    && profile.upgrades.putIfAbsent("OPEN_" + entry.getKey(), 1) == null) unlocked = true;
        }
        if (unlocked) {
            profile.questMeta.setUpgrades(objectMapper.writeValueAsString(profile.upgrades));
            questMetaMapper.updateById(profile.questMeta);
        }
        out.put("stats", HomesteadBonus.statsOf(content, worn, crownedSets(profile)));
        AttackType weapon = equippedWeapon(profile);
        out.put("activeHand", activeHand(profile));
        out.put("attackType", weapon == null ? "UNARMED" : weapon.name());
        out.put("combat", current == null || current.battle() == null ? null : HomesteadDuel.equippedMatchup(current.battle(), combatLoadout(profile)));
        out.put("sets", setViews(profile, worn));
        out.put("loadouts", loadoutViews(profile));
        out.put("loadoutNext", loadoutNextView(profile));
        out.put("expedition", expeditionView(profile, nowMs));
        out.put("opened", profile.lastExchange);
        out.put("buildings", buildings);
        out.put("buffs", buffs);
        out.put("carry", carryView(profile));
        out.put("quest", questView(profile, nowMs));
        out.put("questClaim", profile.lastQuestClaim);
        out.put("apprentice", apprenticeView(profile, nowMs));
        out.put("weekly", weeklyView(profile));
        out.put("riverRevision", HomesteadRiver.revision(profile.upgrades));
        out.put("trailRevision", HomesteadTrail.version(profile.upgrades));
        out.put("trailDelivered", HomesteadTrailBook.delivered(profile.upgrades));
        out.put("wildRevision", HomesteadWild.version(profile.upgrades));
        out.put("trailSupply", HomesteadTrail.supply(profile.upgrades, trailGear(profile)));
        out.put("bonus", bonusView);
        out.put("campaign", campaignView(profile));
        out.put("battle", battleView(profile));
        out.put("combatSkills", combatSkillsView(profile));
        out.put("index", HomesteadIndex.compute(levelMap(profile.skills), nz(player.getCoins()),
                qtyMap(profile.items), content));
        out.put("serverNow", nowMs);
        out.put("msPerItem", currentMsPerItem(profile, current, bonus));
        out.put("speedBp", current == null
                ? HomesteadConst.SPEED_BASE_BP
                : HomesteadEngine.speedBp(skillOf(profile, current.skill()).getLevel(), bonus.speedBp(), current.level(), current.battle() != null));
        out.put("market", marketView(profile));
        out.put("bazaar", bazaarView());
        int starLevel = skillOf(profile, HomesteadStarRoutes.SKILL).getLevel();
        out.put("starRoutes", HomesteadStarRoutes.routes().stream()
                .map(route -> starRouteStatus(profile, route, starLevel, power)).toList());
        out.put("gemLegacyTier", nzInt(profile.player.getGemLegacyTier()));
        int gemSaveBp = serviceBonus(profile, GEM_CRAFT_SKILL).saveBp();
        var gemStock = qtyMap(profile.items);
        Map<String, List<Map<String, Object>>> gemMaterials = new LinkedHashMap<>();
        Map<String, Integer> gemMaximum = new LinkedHashMap<>();
        for (GemDef gem : content.gems()) {
            var materials = discountedGemMaterials(gem, gemSaveBp);
            var unit = currentIngredients(gemStock, materials, 1);
            gemMaterials.put(gem.code(), amountViews(unit));
            long affordable = gem.craft().coins() <= 0 ? MAX_CRAFT_QTY : nz(player.getCoins()) / gem.craft().coins();
            int max = unit.stream().allMatch(row -> gemStock.getOrDefault(row.item(), 0L) >= row.qty())
                    ? maxCraftBatch(gemStock, materials, affordable) : 0;
            gemMaximum.put(gem.code(), max);
        }
        out.put("gemMaterials", gemMaterials);
        out.put("gemMaxQty", gemMaximum);
        out.put("workFinds", profile.workFinds);
        if (!profile.workGains.isEmpty()) out.put("workGains", profile.workGains);
        if (profile.workCoins > 0) out.put("workCoins", profile.workCoins);
        if (settle != null && !settle.extraYield().isEmpty()) out.put("extraYield", settle.extraYield());
        out.put("serviceJob", serviceJobView(profile, nowMs));
        out.put("serviceDone", profile.serviceSlot == null ? null : profile.serviceSlot.last());
        out.put("serviceTimes", serviceTimesView(profile));
        out.put("offline", offlineView(settle, current, profile.workFinds));
        out.put("contentVersion", content.contentVersion());
        return out;
    }

    /** 一件实例的下发视图:蓝本 + 品质 + 词缀 + 强化 + 锁定 + 单体战力 + 穿在哪格 */
    private Map<String, Object> gearView(Profile profile, HomesteadGear row, HomesteadBonus.Bonus sellBonus, Set<Long> loadoutIds) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("id", row.getId());
        view.put("code", row.getGearCode());
        view.put("quality", row.getQuality() == null ? HomesteadConst.QUALITY_COMMON : row.getQuality());
        view.put("enhance", nzInt(row.getEnhance()));
        view.put("wear", nzInt(row.getWear()));
        view.put("wornLevel", nzInt(row.getWornLevel()));
        EquipmentDef def = content.gear(row.getGearCode());
        boolean carryGear = isCarryGear(def);
        boolean canEnhance = def != null && canEnhanceGear(def, row);
        int quality = qualityTier(row.getQuality());
        int level = nzInt(row.getEnhance());
        view.put("tier", def == null ? 0 : HomesteadTier.of(def.requireLevel()));
        if (carryGear) {
            view.put("carryTier", HomesteadCarryRules.tier(quality));
            view.put("carryBonusBp", HomesteadCarryRules.bonusBp(quality, level));
            if (canEnhance && level < content.maxEnhance()) {
                view.put("nextCarryBonusBp", HomesteadCarryRules.bonusBp(quality, level + 1));
            }
        }
        view.put("enhanceRate", canEnhance && content.enhance() != null
                ? enhanceRate(profile, level, quality, def.skill()) : 0);
        view.put("locked", nzInt(row.getLocked()) > 0);
        view.put("reservedForMerge", gearReservedForMerge(profile, row.getId()));
        view.put("inSavedLoadout", loadoutIds.contains(row.getId()));
        List<Map<String, Object>> affixes = new ArrayList<>();
        for (HomesteadBonus.Affix affix : HomesteadLoot.parseAffixes(carryGear ? "" : row.getAffixes())) {
            Map<String, Object> one = new LinkedHashMap<>();
            one.put("kind", affix.kind());
            one.put("target", affix.target());
            one.put("bp", affix.bp());
            affixes.add(one);
        }
        view.put("affixes", affixes);
        if (!affixes.isEmpty()) view.put("special", HomesteadArts.special(def, worn(row)));
        view.put("craftSpec", decodeCraftSpec(row.getCraftSpec()));
        view.put("power", carryGear ? 0 : HomesteadBonus.powerOf(content, List.of(worn(row))));
        view.put("stats", carryGear ? Map.of() : HomesteadBonus.statsOfInstance(content, worn(row)));
        if (!carryGear && def != null && !def.effects().isEmpty()) {
            view.put("effects", effectViews(HomesteadBonus.instanceEffects(content, worn(row))));
        }
        view.put("school", def == null ? "" : def.school());
        view.put("material", def == null || def.material() == null ? "" : def.material());
        view.put("refine", carryGear || row.getRefine() == null ? "" : row.getRefine());
        // 宝石槽:槽数与单槽上限按蓝本档位推导,行囊件/任务件为 0(前端据此画空槽/可镶/超阶禁用)
        int gearTier = def == null ? 0 : HomesteadTier.of(def.requireLevel());
        int gemSlots = gemSlots(def);
        view.put("gemSlots", gemSlots);
        view.put("gemMaxTier", gemSlots <= 0 ? 0 : HomesteadGems.maxTier(gearTier));
        List<Map<String, Object>> gemViews = new ArrayList<>(gemSlots);
        List<String> held = gemSlots <= 0 ? List.of() : HomesteadGems.parse(row.getGems(), gemSlots);
        for (int slot = 0; slot < gemSlots; slot++) {
            gemViews.add(gemView(slot, held.get(slot)));
        }
        view.put("gems", gemViews);
        int nextQuality = rarityIndex(content.rarities(), qualityOf(row)) + 1;
        if (def != null && nextQuality >= 1 && nextQuality <= 3) {
            view.put("ascendCost", ascendCost(def, nextQuality));
            if (carryGear) view.put("ascendTier", HomesteadCarryRules.tier(quality + 1));
        }
        // 升品要几件垫子:任务装备是孤品,升阶不用垫子
        view.put("ascendMaterials", def != null && HomesteadConst.SOURCE_TASK.equals(def.source())
                ? 0 : HomesteadConst.ASCEND_MATERIALS);
        view.put("wornSlot", wornSlotOf(profile, row.getId()));
        var sale = def == null ? new HomesteadBonus.SaleQuote(0, 0) : gearSale(profile, sellBonus, row, def);
        view.put("sellPrice", sale.coins());
        if (sale.carryBp() > 0) view.put("sellRollBp", sale.carryBp());
        if (canEnhance) {
            if (!carryGear) {
                int anchor = nzInt(row.getLegacyEnhance());
                view.put("enhanceMultiplierBp", content.enhance().multiplierBp(def.slot(), level, anchor));
                view.put("nextMultiplierBp", content.enhance().multiplierBp(def.slot(), level + 1, anchor));
            }
            var step = content.enhance().level(level);
            if (step != null) {
                view.put("nextEnhanceCoins", gearEnhanceStep(row, def, sellBonus, step).coins());
            }
        }
        return view;
    }

    /** 单槽视图:空槽只带 slot(前端画空位),已镶的带名称/阶位/家族/效果 */
    private Map<String, Object> gemView(int slot, String code) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("slot", slot);
        view.put("code", code == null ? "" : code);
        GemDef gem = code == null ? null : content.gem(code);
        if (gem == null) {
            return view;
        }
        view.put("name", gem.name());
        view.put("tier", gem.tier());
        view.put("family", gem.family());
        view.put("combat", gem.combat());
        view.put("effects", effectViews(gem.effects()));
        return view;
    }

    /**
     * 装备属性下发键是 {@link CombatStat} 的 id,只含非零项(见 HomesteadBonus.statsOf / statsOfInstance)。
     * 旧前端读 attrs.atk/def/hp 的写法已在前端改造中替换为按属性目录渲染。
     */

    /** 套装进度:件数是当前穿戴的,active 标出已触发的档位(加冕套按 3/6/9 档) */
    private List<Map<String, Object>> setViews(Profile profile, List<HomesteadBonus.WornGear> worn) {
        Map<String, Integer> counts = HomesteadBonus.setCounts(content, worn);
        java.util.Set<String> crowned = crownedSets(profile);
        List<Map<String, Object>> out = new ArrayList<>();
        for (GearSetDef set : content.gearSets()) {
            int pieces = counts.getOrDefault(set.code(), 0);
            boolean isCrowned = crowned.contains(set.code());
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("code", set.code());
            view.put("pieces", pieces);
            view.put("battle", set.battle());
            view.put("crowned", isCrowned);
            view.put("canCrown", !isCrowned && pieces >= HomesteadConst.CROWN_SET_PIECES);
            List<Map<String, Object>> steps = new ArrayList<>();
            for (GearSetDef.SetStep step : isCrowned ? set.crownedSteps() : set.steps()) {
                Map<String, Object> one = new LinkedHashMap<>();
                one.put("pieces", step.pieces());
                one.put("active", pieces >= step.pieces());
                one.put("effects", effectViews(step.effects()));
                one.put("stats", step.stats());
                steps.add(one);
            }
            view.put("steps", steps);
            out.add(view);
        }
        return out;
    }

    /** 配装列表只回建好的那几条(空行是历史遗留的已购空位,不展示) */
    private List<Map<String, Object>> loadoutViews(Profile profile) {
        List<Map<String, Object>> out = new ArrayList<>();
        profile.loadouts.stream()
                .sorted(Comparator.comparingInt(row -> nzInt(row.getSlotIndex())))
                .forEach(row -> {
                    if (row.getPayload() == null || row.getPayload().isBlank()) {
                        return;
                    }
                    Map<String, Object> view = new LinkedHashMap<>();
                    view.put("index", nzInt(row.getSlotIndex()));
                    view.put("name", row.getName() == null ? "" : row.getName());
                    view.put("items", parsePayload(row.getPayload()));
                    view.put("skills", combatSkillCounts(row.getCombatSkills()));
                    out.add(view);
                });
        return out;
    }

    /** 配装技能栏的槽位数量(前端只用来提示这套配装带几个技能) */
    private Map<String, Integer> combatSkillCounts(String raw) {
        Map<String, Integer> out = new LinkedHashMap<>();
        Set<String> counted = new HashSet<>();
        for (String school : HomesteadCombatBook.SCHOOLS) out.put(school, 0);
        if (raw != null && !raw.isBlank()) {
            try {
                Map<String, Object> data = objectMapper.readValue(raw, new TypeReference<Map<String, Object>>() {});
                for (String key : HomesteadCombatBook.storedBars(data)) {
                    if (!(data.get(key) instanceof Map<?, ?> row) || !(row.get("slots") instanceof List<?> slots)) continue;
                    for (Object value : slots) {
                        if (counted.size() >= HomesteadCombatBook.MAX_SLOTS) break;
                        if (!(value instanceof String code)) continue;
                        BattleSkillDef def = content.battleSkill(code);
                        if (HomesteadCombatBook.canSlot(def) && counted.add(code)) {
                            out.merge(def.school(), 1, Integer::sum);
                        }
                    }
                }
            } catch (RuntimeException ignored) {
                // 坏掉的快照按 0 个显示,应用时也会整段跳过
            }
        }
        out.put("total", counted.size());
        return out;
    }

    /** 下一条配装会落在哪个序号、要不要铜板;50 套全建好时是 null */
    private Map<String, Object> loadoutNextView(Profile profile) {
        for (int index = 1; index <= HomesteadConst.MAX_LOADOUTS; index++) {
            HomesteadLoadout row = findLoadout(profile, index);
            if (row == null || row.getPayload() == null || row.getPayload().isBlank()) {
                Map<String, Object> view = new LinkedHashMap<>();
                view.put("index", index);
                view.put("price", row == null ? HomesteadConst.loadoutPrice(index) : 0L);
                return view;
            }
        }
        return null;
    }

    /** 探险:每日余次 + 在途一趟 + 最近手记 + 本次新结算的手记 */
    private Map<String, Object> professionView(Profile profile, int powerBp) {
        var p = profile.professions;
        var rows = content.professions().stream().map(def -> Map.of(
                "code", def.code(), "icon", def.icon(), "level", p.levelOf(def.code()), "xp", p.xpOf(def.code()),
                "nextXp", p.xpToNext(def.code(), content))).toList();
        var gear = combatLoadout(profile);
        return Map.of("rows", rows, "combatLevel", p.combatLevel(), "migrated", p.migrated(),
                "trainingTraits", p.traits(), "combatStats", gear.stats().view(),
                "derived", HomesteadDuel.derived(gear, powerBp));
    }

    private Map<String, Object> expeditionView(Profile profile, long nowMs) {
        LocalDate today = LocalDate.now(ZONE);
        int used = expeditionUsed(profile.player, today);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("limit", HomesteadConst.EXPEDITION_PER_DAY);
        out.put("scouts", HomesteadWild.ROUTES.stream().map(route ->
                profile.upgrades.getOrDefault(route.scoutKey(), 0)).toList());
        out.put("combatLevel", profile.professions.combatLevel());
        Map<String, List<Map<String, Object>>> provisions = new LinkedHashMap<>();
        for (var region : content.regions()) {
            provisions.put(region.code(), amountViews(currentIngredients(profile, region.supplies())));
        }
        out.put("suppliesByRegion", provisions);
        var fieldSupplies = new ArrayList<Map<String, Object>>();
        for (var item : profile.items) {
            if (nz(item.getQty()) <= 0) continue;
            var kit = content.production().fieldSupply(item.getItemCode());
            if (kit != null) fieldSupplies.add(Map.of("item", kit.item(), "qty", item.getQty(),
                    "eventKind", kit.eventKind(), "score", kit.score()));
        }
        out.put("fieldSupplies", fieldSupplies);
        out.put("used", used);
        out.put("resetAt", today.plusDays(1).atStartOfDay(ZONE).toInstant().toEpochMilli());
        HomesteadExpedition active = activeTrip(profile);
        if (active == null) {
            out.put("active", null);
        } else {
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("id", active.getId());
            view.put("region", active.getRegionCode());
            view.put("starRoute", active.getStarRoute());
            view.put("endsAt", toMillis(active.getEndsAt()));
            view.put("remainingMs", Math.max(0L, toMillis(active.getEndsAt()) - nowMs));
            out.put("active", view);
        }
        List<Map<String, Object>> history = new ArrayList<>();
        List<Map<String, Object>> fresh = new ArrayList<>();
        for (HomesteadExpedition trip : profile.trips) {
            if (!HomesteadConst.TRIP_DONE.equals(trip.getStatus())) {
                continue;
            }
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("id", trip.getId());
            view.put("region", trip.getRegionCode());
            view.put("starRoute", trip.getStarRoute());
            view.put("endedAt", toMillis(trip.getEndsAt()));
            view.put("report", readReport(trip.getReport()));
            if (history.size() < TRIP_HISTORY) {
                history.add(view);
            }
            if (profile.settledTrips.contains(trip)) {
                fresh.add(view);
            }
        }
        out.put("history", history);
        out.put("fresh", fresh);
        return out;
    }

    private long currentMsPerItem(Profile profile, ActionDef action, HomesteadBonus.Bonus bonus) {
        if (action == null) {
            return 0L;
        }
        return HomesteadEngine.msPerItem(action.baseMs(),
                skillOf(profile, action.skill()).getLevel(), bonus.speedBp(), action.level(), action.battle() != null);
    }

    /** 当前动作的生效加成(静态 + buff),空闲时只有全局项(离线上限/卖价) */
    private HomesteadBonus.Bonus effectiveBonus(Profile profile, ActionDef action, long nowMs) {
        HomesteadBonus.Bonus base = bonusOf(profile, action);
        return HomesteadBonus.withBuffs(base, action == null ? null : action.skill(), skillKind(action),
                activeBuffSpans(profile, nowMs), nowMs);
    }

    private HomesteadBonus.Bonus bonusOf(Profile profile, ActionDef action) {
        // 工具也是装备:穿在工作主手上才生效;主手拿着武器就没格放工具,自然没有工具加成
        ToolDef def = equippedWorkTool(profile, action);
        boolean toolOn = mainToolWorn(profile, def);
        HomesteadBonus.Bonus base = HomesteadBonus.resolve(content, action, def,
                toolOn ? toolTier(profile, def.code()) : 0,
                toolOn ? toolEnhance(profile, def.code()) : 0,
                wornList(profile), buildingLevels(profile), crownedSets(profile));
        if (action != null) {
            base = base.plus(explorationBonus(profile, action));
        }
        return base.plus(toolCraftBonus(profile, toolOn ? def : null, action)).plus(offhandBonus(profile, action))
                .plus(crownToolBonus(profile, def)).plus(taskWorkBonus(profile, action)).capped();
    }

    /** 任务腰牌/护腕只在动作属于仍在进行的当前任务时提供工作速度/经验。 */
    private HomesteadBonus.Bonus taskWorkBonus(Profile profile, ActionDef action) {
        return action == null ? HomesteadBonus.NONE : taskWorkBonus(profile, List.of(action));
    }

    private HomesteadBonus.Bonus taskWorkBonus(Profile profile, List<ActionDef> actions) {
        if (profile == null || actions == null || actions.isEmpty() || content.questContent() == null
                || profile.quests == null || profile.quests.isEmpty()) {
            return HomesteadBonus.NONE;
        }
        QuestBoard.TaskBonus task = QuestBoard.taskBonus(content, taskGearList(profile));
        if (task.workSpeedBp() <= 0 && task.workXpBp() <= 0) {
            return HomesteadBonus.NONE;
        }
        for (HomesteadQuestState row : profile.quests) {
            if (!questStillWorking(profile, row)) continue;
            for (ActionDef action : actions) {
                if (questWorkMatches(action, row)) {
                    return new HomesteadBonus.Bonus(task.workSpeedBp(), task.workXpBp(), 0, 0, 0, 0, 0L, 0);
                }
            }
        }
        return HomesteadBonus.NONE;
    }

    /** 已满进度的任务在领奖前不算「当前任务的工作」。 */
    private boolean questStillWorking(Profile profile, HomesteadQuestState row) {
        String state = questState(row);
        if (!QuestDef.STATE_ACTIVE.equals(state) && !QuestDef.STATE_QUEUED.equals(state)) {
            return false;
        }
        int target = nzInt(row.getTarget());
        if (target <= 0) return false;
        if (QuestDef.TYPE_DELIVER.equals(row.getType())) {
            return questProgress(profile, row) < target;
        }
        return nzInt(row.getProgress()) < target;
    }

    /** 与任务进度同口径:动作本身、旧码映射、地区采集产出池和交付物品组都算当前任务的工作。 */
    private boolean questWorkMatches(ActionDef action, HomesteadQuestState row) {
        if (action == null || row == null) return false;
        String type = row.getType();
        String rowAction = row.getActionCode();
        if (QuestDef.TYPE_HUNT.equals(type)) {
            return action.code().equals(rowAction);
        }
        if (QuestDef.TYPE_DELIVER.equals(type)) {
            List<String> items = questDeliveryItems(row.getItemCode(), rowAction);
            if (items.isEmpty() || action.yields().isEmpty()) return false;
            for (ActionDef.ItemAmount yield : action.yields()) {
                if (items.contains(yield.item())) return true;
            }
            return false;
        }
        if (!QuestDef.TYPE_PRACTICE.equals(type) && !QuestDef.TYPE_REFINE.equals(type)) {
            return false;
        }
        String currentWork = rowAction == null ? null : currentWorkCode(rowAction);
        if (action.code().equals(rowAction) || action.code().equals(currentWork)) {
            return true;
        }
        if (!HomesteadEngine.isZone(action)) return false;
        List<String> targetCodes = new ArrayList<>();
        if (rowAction != null) {
            targetCodes.add(rowAction);
            String current = currentWorkCode(rowAction);
            if (current != null && !current.equals(rowAction)) targetCodes.add(current);
        }
        for (String targetCode : targetCodes) {
            ActionDef target = content.action(targetCode);
            if (target == null || target.yields().isEmpty()) continue;
            for (ActionDef.ItemAmount wanted : target.yields()) {
                for (ActionDef.ItemAmount offered : action.yields()) {
                    if (wanted.item().equals(offered.item())) return true;
                }
            }
        }
        return false;
    }

    /** 战斗职业经验也要吃到当前任务工作的经验加成(与动作经验同源)。 */
    private Map<String, Integer> taskAwareProfessionXpBp(Profile profile, List<ActionDef> actions) {
        Map<String, Integer> bonus = new LinkedHashMap<>(HomesteadBonus.professionXpBp(content, buildingLevels(profile)));
        int taskXpBp = taskWorkBonus(profile, actions).xpBp();
        if (taskXpBp > 0) {
            for (String code : HomesteadProfessions.CODES) {
                bonus.merge(code, taskXpBp, Integer::sum);
            }
        }
        return bonus;
    }

    private HomesteadBonus.Bonus explorationBonus(Profile profile, ActionDef action) {
        var river = HomesteadRiver.bonus(profile.upgrades, action.skill(), skillKind(action));
        int speed = HomesteadTrail.lifeBp(profile.upgrades, action.skill());
        return speed > 0 ? river.plus(new HomesteadBonus.Bonus(speed, 0, 0, 0, 0, 0, 0)) : river;
    }

    private ToolDef equippedWorkTool(Profile profile, ActionDef action) {
        if (action == null) return null;
        if ("SALVAGE".equals(action.skill())) {
            var worn = content.tool(wornToolCode(profile, HomesteadHands.MAIN));
            if (worn != null && HomesteadTrade.ENHANCE.equals(HomesteadTrade.sharedServiceSkill(worn.skill()))) return worn;
        }
        return content.toolForAction(action);
    }

    private HomesteadBonus.Bonus toolCraftBonus(Profile profile, ToolDef def, ActionDef action) {
        HomesteadTool row = def == null ? null : toolRow(profile, def.code());
        return row == null ? HomesteadBonus.NONE : HomesteadBonus.craftEffects(
                decodeCraftSpec(row.getCraftSpec()), def.skill(), skillKind(def.skill()), HomesteadCrafting.workTarget(action));
    }

    private Map<String, Integer> buildingLevels(Profile profile) {
        Map<String, Integer> levels = new HashMap<>();
        profile.buildings.forEach(row -> levels.put(row.getBuildingCode(), nzInt(row.getLevel())));
        return levels;
    }

    private HomesteadBonus.Bonus offhandBonus(Profile profile, ActionDef action) {
        if (action == null) return HomesteadBonus.NONE;
        var hand = HomesteadWorkHand.forSkill(content.skill(action.skill()));
        if (hand == null) return HomesteadBonus.NONE;
        int rank = workRank(profile, hand);
        // 副手工具也是装备:没穿在副手格上、或副手被武器占住,都不生效
        if (rank == 0 || offHandOccupied(profile) || !hand.name().equals(wornToolCode(profile, HomesteadHands.OFF))) {
            return HomesteadBonus.NONE;
        }
        int bp = rank * hand.perRankBp;
        // 八维口径:副手采集给数量,副手加工/精炼给节约,副手服务给效率
        int yield = hand == HomesteadWorkHand.OFF_GATHER ? bp : 0;
        int save = hand == HomesteadWorkHand.OFF_PROCESS ? bp : 0;
        int efficiency = hand == HomesteadWorkHand.OFF_SERVICE ? bp : 0;
        return new HomesteadBonus.Bonus(0, 0, yield, 0, efficiency, save, 0L, 0);
    }

    private HomesteadBonus.Bonus crownToolBonus(Profile profile, ToolDef def) {
        if (!mainToolWorn(profile, def)) return HomesteadBonus.NONE;
        HomesteadTool tool = toolRow(profile, def.code());
        if (tool == null || nzInt(tool.getCrowned()) == 0) return HomesteadBonus.NONE;
        return new HomesteadBonus.Bonus(HomesteadConst.CROWN_TOOL_SPEED_BP, 0, 0, 0, 0, 0L, 0);
    }

    /** 配装要避开正在升品、合成的装备，预览和正式载入共用同一份占用记录。 */
    private void readActiveJobs(Profile profile) {
        var player = profile.player;
        if (player.getWorkshopProjects() != null) {
            profile.projects = new ArrayList<>(objectMapper.readValue(player.getWorkshopProjects(), new TypeReference<List<Project>>() {}));
        }
        profile.serviceSlot = player.getServiceJob() == null
                ? new ServiceSlot(null, null)
                : objectMapper.readValue(player.getServiceJob(), ServiceSlot.class);
        profile.queueSlots = clampQueueSlots(player.getQueueSlots());
        if (player.getActionQueue() != null && !player.getActionQueue().isBlank()) {
            profile.queue.addAll(objectMapper.readValue(player.getActionQueue(), new TypeReference<List<QueueJob>>() {}));
        }
    }

    private Profile previewProfile(Long userId) {
        Profile p = new Profile();
        p.player = playerMapper.selectOne(new LambdaQueryWrapper<HomesteadPlayer>().eq(HomesteadPlayer::getUserId, userId));
        if (p.player == null) p.player = new HomesteadPlayer();
        var rows = playerMapper.settlementRows(userId, objectMapper);
        p.skills = new ArrayList<>(rows.skills());
        p.items = new ArrayList<>(rows.items());
        p.quests = new ArrayList<>(rows.quests());
        p.wear = rows.wear();
        p.tools = rows.tools();
        p.loadouts = rows.loadouts();
        p.buffs = rows.buffs();
        p.buildings = rows.buildings();
        if (!rows.meta().isEmpty()) {
            p.questMeta = rows.meta().getFirst();
            if (p.questMeta.getUpgrades() != null) {
                p.upgrades = objectMapper.readValue(p.questMeta.getUpgrades(), new TypeReference<Map<String,Integer>>() {});
            }
        }
        QuestDef.QuestsFile previewQuests = content.questContent();
        readQuestBlocks(p, previewQuests == null ? null : previewQuests.board());
        p.gear = gearMapper.selectList(new LambdaQueryWrapper<HomesteadGear>().eq(HomesteadGear::getUserId, userId));
        return p;
    }

    /** Preview uses a repeatable read without creating a player, settling work or updating migration markers. */
    @Transactional(readOnly = true)
    public Map<String, Object> actionPreview(Long userId, String code) {
        return actionPreview(userId, code, null);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> actionPreview(Long userId, String code, Integer loadoutIndex) {
        ActionDef action = content.action(code);
        if (action == null) throw new BizException(ResultCode.BAD_REQUEST, "没有这个动作");
        Profile p = previewProfile(userId);
        if (loadoutIndex != null && loadoutIndex != 0) {
            var selected = requireLoadout(p, loadoutIndex);
            readActiveJobs(p);
            p.wear = resolveLoadoutWear(p, parsePayload(selected.getPayload()), true);
        }
        String skillCode = HomesteadTrade.sharedServiceSkill(action.skill());
        int level = p.skills.stream().filter(row -> java.util.Objects.equals(skillCode, HomesteadTrade.sharedServiceSkill(row.getSkillCode())))
                .mapToInt(HomesteadSkill::getLevel).max().orElse(1);
        long nowMs = System.currentTimeMillis();
        var sources = actionBonusSources(p, action, level, nowMs);
        boolean toolOn = mainToolWorn(p, equippedWorkTool(p, action));
        boolean gather = SkillDef.KIND_GATHER.equals(skillKind(action.skill()));
        var breakdown = HomesteadBonus.breakdown(sources);
        var trace = HomesteadBonus.trace(sources);
        var effective = breakdown.values().stream().reduce(HomesteadBonus.NONE, HomesteadBonus.Bonus::plus);
        long perMs = HomesteadEngine.msPerItem(action.baseMs(), level, effective.speedBp(), action.level(), action.battle() != null);
        boolean maxed = level >= content.maxLevel();
        long xp = maxed ? 0L : HomesteadEngine.xpFor(action.xp(), effective.xpBp());
        Map<String, Long> training = null;
        if (action.battle() != null) {
            p.professions = readProfessions(p);
            var loadout = combatLoadout(p);
            long battleXp = action.xp() * (10_000L + loadout.stats().value(CombatStat.XP_BONUS)) / 10_000;
            training = p.professions.preview(battleXp, loadout.weapon(), content,
                    taskAwareProfessionXpBp(p, List.of(action)), action.level());
            maxed = p.professions.fullyTrained();
            xp = trainingTotal(training);
        }

        // 静态长期均值:时段数 × 每次执行期望份额;所有除法到展示最后一步才取整。
        int efficiencyBp = Math.max(0, effective.efficiencyBp());
        java.math.BigInteger shareFactor = java.math.BigInteger.valueOf(10_000L + efficiencyBp);
        final java.math.BigInteger hourlyRunsNum = java.math.BigInteger.valueOf(3_600_000L)
                .multiply(shareFactor);
        final java.math.BigInteger hourlyRunsDen = java.math.BigInteger.valueOf(Math.max(1L, perMs))
                .multiply(java.math.BigInteger.valueOf(10_000L));
        int yieldBp = gather ? Math.max(0, effective.yieldBp()) : 0;
        int yieldFactor = 10_000 + yieldBp;
        List<ActionDef.ItemAmount> yields = action.yields();
        boolean pool = HomesteadEngine.isZone(action)
                || (content.production() != null && content.production().gatherAll(action.code()));
        int poolSize = pool && !yields.isEmpty() ? yields.size() : 1;
        List<Map<String, Object>> expectedOutputs = new ArrayList<>();
        java.math.BigInteger commonOutputDen = hourlyRunsDen
                .multiply(java.math.BigInteger.valueOf(10_000L * 2L * poolSize));
        java.math.BigInteger totalOutputNum = java.math.BigInteger.ZERO;
        for (ActionDef.ItemAmount output : yields) {
            long minQty = Math.max(0L, output.qty());
            long maxQty = Math.max(minQty, output.maxQty());
            java.math.BigInteger runNum = java.math.BigInteger.valueOf(yieldFactor)
                    .multiply(java.math.BigInteger.valueOf(minQty + maxQty));
            java.math.BigInteger runDen = java.math.BigInteger.valueOf(10_000L * 2L * poolSize);
            java.math.BigInteger hourNum = hourlyRunsNum.multiply(runNum);
            java.math.BigInteger hourDen = hourlyRunsDen.multiply(runDen);
            totalOutputNum = totalOutputNum.add(hourNum.multiply(commonOutputDen).divide(hourDen));
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("item", output.item());
            row.put("minQty", minQty);
            row.put("maxQty", maxQty);
            row.put("chanceNumerator", 1);
            row.put("chanceDenominator", poolSize);
            row.put("expectedPerRun", ratioDecimal(runNum.multiply(shareFactor),
                    runDen.multiply(java.math.BigInteger.valueOf(10_000L))));
            row.put("expectedPerHour", ratioDecimal(hourNum, hourDen));
            expectedOutputs.add(row);
        }
        long outputPerHour = floorRatio(totalOutputNum, commonOutputDen);

        long xpNumerator = maxed || action.xp() <= 0 ? 0L
                : action.xp() * (10_000L + Math.max(0, effective.xpBp()));
        long xpDenominator = 10_000L;
        if (training != null) xpNumerator = xp * xpDenominator;
        java.math.BigInteger xpPerHourNum = hourlyRunsNum.multiply(java.math.BigInteger.valueOf(xpNumerator));
        java.math.BigInteger xpPerHourDen = hourlyRunsDen.multiply(java.math.BigInteger.valueOf(xpDenominator));
        long xpPerHour = floorRatio(xpPerHourNum, xpPerHourDen);

        int essenceBasePpm = skillCode == null ? 0 : content.essencePpm(action.skill(),
                HomesteadTier.of(action.level()), action.baseMs());
        int essenceEffectivePpm = HomesteadEngine.scaledPpm(essenceBasePpm, effective.essenceBp());
        java.math.BigInteger essenceHourNum = hourlyRunsNum.multiply(java.math.BigInteger.valueOf(essenceEffectivePpm));
        java.math.BigInteger essenceHourDen = hourlyRunsDen.multiply(java.math.BigInteger.valueOf(1_000_000L));
        long essencePerHour = floorRatio(essenceHourNum, essenceHourDen);

        // 有限库存另给可执行估算:craftableCount 按保底份额、不触发节约的保守口径;
        // 期望值才按长期平均节约与期望份额折算。两者都返回执行次数。
        long craftableCount = -1L;
        long craftableExpectedCount = -1L;
        String limitReason = "UNLIMITED";
        // 单挑按地图和战斗实力开放，怪物等级只影响训练，不能当作生活技能门槛。
        if (action.battle() == null && level < action.level()) {
            craftableCount = 0L;
            craftableExpectedCount = 0L;
            limitReason = "LEVEL";
        } else if (action.needsBuilding()
                && buildingLevel(p, action.requireBuilding()) < action.requireBuildingLevel()) {
            craftableCount = 0L;
            craftableExpectedCount = 0L;
            limitReason = "BUILDING";
        } else if (!action.inputs().isEmpty()) {
            Map<String, Long> stock = qtyMap(p.items);
            long guaranteed = Long.MAX_VALUE;
            long expected = Long.MAX_VALUE;
            String limiting = null;
            int save = Math.max(0, effective.saveBp());
            long sharesPerExecution = HomesteadQueueSupply.guaranteedShares(efficiencyBp);
            for (ActionDef.ItemAmount input : action.inputs()) {
                long need = Math.max(1L, input.qty());
                long have = Math.max(0L, stock.getOrDefault(input.item(), 0L));
                long runs;
                if (have < need) {
                    runs = 0L;
                } else if (need > Long.MAX_VALUE / sharesPerExecution) {
                    runs = 1L;
                } else {
                    long perExecution = need * sharesPerExecution;
                    long full = have / perExecution;
                    runs = full + (have % perExecution >= need ? 1L : 0L);
                }
                if (runs < guaranteed) {
                    guaranteed = runs;
                    limiting = input.item();
                }
                java.math.BigInteger averageNeedBp = java.math.BigInteger.valueOf(need)
                        .multiply(java.math.BigInteger.valueOf(Math.max(1L, 10_000L - save)));
                java.math.BigInteger expectedDen = averageNeedBp
                        .multiply(java.math.BigInteger.valueOf(10_000L + efficiencyBp));
                java.math.BigInteger expectedNum = java.math.BigInteger.valueOf(have)
                        .multiply(java.math.BigInteger.valueOf(100_000_000L));
                java.math.BigInteger expectedBig = expectedNum.divide(expectedDen);
                long expectedRuns = expectedBig.compareTo(java.math.BigInteger.valueOf(Long.MAX_VALUE)) > 0
                        ? Long.MAX_VALUE : expectedBig.longValue();
                if (expectedRuns < expected) {
                    expected = expectedRuns;
                }
            }
            craftableCount = Math.max(0L, guaranteed == Long.MAX_VALUE ? 0L : guaranteed);
            craftableExpectedCount = Math.max(0L, expected == Long.MAX_VALUE ? 0L : expected);
            limitReason = craftableCount == 0L && limiting != null ? "MATERIAL:" + limiting : "NONE";
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("code", code);
        out.put("loadoutIndex", loadoutIndex);
        out.put("toolEquipped", toolOn);
        out.put("capHours", HomesteadConst.OFFLINE_CAP_HOURS + effective.extraCapHours());
        out.put("perMs", perMs);
        out.put("xp", xp);
        if (training != null) out.put("professionXp", training);
        out.put("maxed", maxed);
        out.put("xpPerHour", xpPerHour);
        if (gather && content.production() != null) {
            var production = content.production();
            String gatherBonus = HomesteadGatheringBonus.item(production, action);
            if (gatherBonus != null) {
                out.put("gatherBonus", Map.of("item", gatherBonus, "qty", 1L, "chancePpm", effective.gatherProcessBp() * 100));
            }
            boolean guaranteed = HomesteadBonus.guaranteesRare(activeBuffSpans(p, nowMs),
                    action.skill(), skillKind(action), nowMs);
            var points = new LinkedHashMap<String, Long>();
            for (var reward : production.discoveries(action.code())) {
                if (!reward.item().startsWith("ESSENCE_")) {
                    points.put(production.discoveryKey(action.code(), reward.item()),
                            HomesteadProductionCatalog.discoveryPoints(reward, effective.rareBp(), guaranteed));
                }
            }
            out.put("discoveryPoints", points);
        }
        out.put("outputPerHour", outputPerHour);
        out.put("efficiencyBp", effective.efficiencyBp());
        out.put("yieldBp", yieldBp);
        out.put("saveBp", effective.saveBp());
        out.put("bonusRows", breakdown);
        var details = namedBonusSources(p, action, content.skill(action.skill()), sources, gather);
        details.keySet().removeIf(key -> !key.contains("/"));
        out.put("bonusDetails", details);
        out.put("bonusTrace", trace);
        out.put("bonusTotal", effective);
        out.put("xpNumerator", xpNumerator);
        out.put("xpDenominator", xpDenominator);
        out.put("executionsPerHourNumerator", 3_600_000L);
        out.put("executionsPerHourDenominator", Math.max(1L, perMs));
        out.put("xpPerHourExactNumerator", xpPerHourNum.toString());
        out.put("xpPerHourExactDenominator", xpPerHourDen.toString());
        out.put("essenceBasePpm", essenceBasePpm);
        out.put("essenceEffectivePpm", essenceEffectivePpm);
        out.put("essencePerHour", essencePerHour);
        out.put("expectedOutputs", expectedOutputs);
        out.put("craftableCount", craftableCount);
        out.put("craftableExpectedCount", craftableExpectedCount);
        out.put("limitReason", limitReason);
        out.put("stockLimited", !action.inputs().isEmpty());
        out.put("loadoutOptions", loadoutViews(p));
        return out;
    }

    /** 生产预览和按手艺查看装备收益共用同一组来源，等级按当前动作门槛计算。 */
    private Map<String, HomesteadBonus.Bonus> actionBonusSources(Profile p, ActionDef action, int level, long nowMs) {
        var sources = new LinkedHashMap<String, HomesteadBonus.Bonus>();
        long levelEfficiency = HomesteadEngine.levelEfficiencyBp(level, action.level(), action.battle() != null);
        sources.put("LEVEL", new HomesteadBonus.Bonus(0, 0, 0, 0,
                (int) Math.min(HomesteadConst.MAX_EFFICIENCY_BP, levelEfficiency), 0, 0L, 0));
        sources.put("GEAR", HomesteadBonus.resolve(content, action, 0, wornList(p), Map.of(), crownedSets(p)));
        ToolDef toolDef = equippedWorkTool(p, action);
        boolean toolOn = mainToolWorn(p, toolDef);
        sources.put("TOOL", HomesteadBonus.resolve(content, action, toolDef,
                toolOn ? toolTier(p, toolDef.code()) : 0,
                toolOn ? toolEnhance(p, toolDef.code()) : 0,
                List.of(), Map.of(), Set.of()).plus(toolCraftBonus(p, toolOn ? toolDef : null, action)).plus(crownToolBonus(p, toolDef)));
        sources.put("OFFHAND", offhandBonus(p, action));
        sources.put("EXPLORATION", explorationBonus(p, action));
        sources.put("BUILDING", HomesteadBonus.resolve(content, action, 0, List.of(), buildingLevels(p)));
        sources.put("BUFF", HomesteadBonus.withBuffs(HomesteadBonus.NONE, action.skill(), skillKind(action),
                activeBuffSpans(p, nowMs), nowMs));
        sources.put("TASK", taskWorkBonus(p, action));
        boolean gather = SkillDef.KIND_GATHER.equals(skillKind(action.skill()));
        // 产量只对采集生效:加工/精炼的预览不能把 YIELD 摊进合计,否则和结算对不上
        if (!gather) {
            sources.replaceAll((key, bonus) -> bonus.withoutYield());
        }
        return sources;
    }

    /** 全局或无动作的高阶服务。没有所选技能时只展示全局生效的部分。 */
    private Map<String, HomesteadBonus.Bonus> passiveBonusSources(Profile p, SkillDef def, long now) {
        var sources = new LinkedHashMap<String, HomesteadBonus.Bonus>();
        String code = def == null ? null : def.code();
        sources.put("GEAR", def == null
                ? HomesteadBonus.resolve(content, null, 0, wornList(p), Map.of(), crownedSets(p))
                : HomesteadBonus.resolveForSkill(content, code, null, 0, 0, wornList(p), Map.of(), crownedSets(p)));
        if (code != null) {
            var tool = serviceTool(p, code);
            if (tool != null) {
                sources.put("TOOL", HomesteadBonus.resolveForSkill(content, code, tool, toolTier(p, tool.code()),
                        toolEnhance(p, tool.code()), List.of(), Map.of(), Set.of()).plus(serviceToolEffects(p, code, tool)));
            }
        }
        sources.put("BUILDING", def == null ? HomesteadBonus.resolve(content, null, 0, List.of(), buildingLevels(p))
                : HomesteadBonus.resolveForSkill(content, code, null, 0, 0, List.of(), buildingLevels(p), Set.of()));
        sources.put("BUFF", HomesteadBonus.withBuffs(HomesteadBonus.NONE, HomesteadTrade.sharedServiceSkill(code),
                def == null ? "ALL" : def.kind(), activeBuffSpans(p, now), now));
        return sources;
    }

    /** 保持来源组原来的优先级。名字只挂到真正给这个动作提供该项增益的装备、套装和场地上。 */
    private Map<String, HomesteadBonus.Bonus> namedBonusSources(Profile p, ActionDef action, SkillDef def,
            Map<String, HomesteadBonus.Bonus> sources, boolean gather) {
        var expanded = new LinkedHashMap<String, HomesteadBonus.Bonus>();
        sources.forEach((key, value) -> {
            if ("GEAR".equals(key) && !HomesteadBonus.NONE.equals(value)) {
                expanded.putAll(HomesteadBonus.gearSources(content, action, def, wornList(p), crownedSets(p)));
            } else if ("BUILDING".equals(key) && !HomesteadBonus.NONE.equals(value)) {
                buildingLevels(p).forEach((code, level) -> {
                    if (level > 0) expanded.put("BUILDING/" + code, action == null && def != null
                            ? HomesteadBonus.resolveForSkill(content, def.code(), null, 0, 0, List.of(), Map.of(code, level), Set.of())
                            : HomesteadBonus.resolve(content, action, 0, List.of(), Map.of(code, level)));
                });
            } else {
                expanded.put(key, value);
            }
        });
        if (!gather) expanded.replaceAll((key, value) -> value.withoutYield());
        return HomesteadBonus.breakdown(expanded);
    }

    /** BigInteger 精确比值保留 6 位小数(展示用,计算仍用整数分子分母) */
    private static double ratioDecimal(java.math.BigInteger num, java.math.BigInteger den) {
        if (den.signum() == 0) return 0.0;
        return new java.math.BigDecimal(num).divide(new java.math.BigDecimal(den), 6, java.math.RoundingMode.HALF_UP)
                .doubleValue();
    }

    private static long floorRatio(java.math.BigInteger num, java.math.BigInteger den) {
        if (den.signum() == 0 || num.signum() <= 0) return 0L;
        java.math.BigInteger value = num.divide(den);
        return value.bitLength() > 62 ? Long.MAX_VALUE : value.longValue();
    }

    /** 玩家档里已加冕的套装编码(逗号分隔,空串=无) */
    private static java.util.Set<String> crownedSets(Profile profile) {
        String raw = profile.player == null ? null : profile.player.getCrownedSets();
        if (raw == null || raw.isBlank()) {
            return java.util.Set.of();
        }
        java.util.Set<String> out = new java.util.LinkedHashSet<>();
        for (String part : raw.split(",")) {
            if (!part.isBlank()) {
                out.add(part.trim());
            }
        }
        return out;
    }

    /** 某格穿着的工具编码:穿在格上才算装备(穿着武器或空着都返回 null) */
    private String wornToolCode(Profile profile, String slot) {
        HomesteadWear row = wearRow(profile, slot);
        if (row == null || row.getGearId() != null) {
            return null;
        }
        String code = row.getToolCode();
        return code == null || code.isBlank() ? null : code;
    }

    /** 主手工具:穿在工作主手格上才生效(主手拿着武器时该格放不了工具) */
    private boolean mainToolWorn(Profile profile, ToolDef def) {
        return def != null && def.code().equals(wornToolCode(profile, HomesteadHands.MAIN));
    }

    /** 工具穿在哪格(没穿返回 null) */
    private String toolWornSlot(Profile profile, String toolCode) {
        if (toolCode == null) {
            return null;
        }
        for (HomesteadWear row : profile.wear) {
            if (toolCode.equals(row.getToolCode()) && row.getGearId() == null) {
                return row.getSlotCode();
            }
        }
        return null;
    }

    /** 副手被武器占:副手有单手武器/法器,或主手是双手武器(弓、弩)把副手一起占了 */
    private boolean offHandOccupied(Profile profile) {
        return wornDef(profile, HomesteadHands.OFF) != null
                || HomesteadHands.twoHanded(wornDef(profile, HomesteadHands.MAIN));
    }

    /** 某格实际穿着的武器蓝本;空格、已删蓝本、行囊件与任务件都不算占位(工具不算武器) */
    private EquipmentDef wornDef(Profile profile, String slot) {
        for (HomesteadWear row : profile.wear) {
            if (!slot.equals(HomesteadHands.slot(row.getSlotCode())) || row.getGearId() == null) {
                continue;
            }
            HomesteadGear gear = gearById(profile, row.getGearId());
            EquipmentDef def = gear == null ? null : content.gear(gear.getGearCode());
            if (def != null && !isCarryGear(def) && !HomesteadConst.SOURCE_TASK.equals(def.source())) {
                return def;
            }
        }
        return null;
    }

    /** 穿戴实例 → 引擎口径(自动跳过已不存在的实例与内容表里被删的蓝本) */
    private List<HomesteadBonus.WornGear> wornList(Profile profile) {
        List<HomesteadBonus.WornGear> out = new ArrayList<>();
        for (HomesteadWear row : profile.wear) {
            if (row.getGearId() == null) {
                continue;
            }
            HomesteadGear gear = gearById(profile, row.getGearId());
            EquipmentDef def = gear == null ? null : content.gear(gear.getGearCode());
            if (def == null) {
                continue;
            }
            // 行囊件(食盒/水囊)只给容量与随身增幅;任务件只挂任务速度/伤害,
            // 两者都不参与战力/套装/技能加成
            if (isCarryGear(def)) {
                continue;
            }
            if (HomesteadConst.SOURCE_TASK.equals(def.source())) {
                continue;
            }
            out.add(worn(gear));
        }
        return out;
    }

    private HomesteadBonus.WornGear worn(HomesteadGear row) {
        return new HomesteadBonus.WornGear(row.getGearCode(), row.getQuality(),
                nzInt(row.getEnhance()), HomesteadLoot.parseAffixes(row.getAffixes()),
                row.getRefine() == null ? "" : row.getRefine(), nzInt(row.getLegacyEnhance()),
                HomesteadGems.parse(row.getGems(), HomesteadGems.slots(tierOfGear(row.getGearCode()))),
                decodeCraftSpec(row.getCraftSpec()));
    }

    /** 蓝本档位(1–9);蓝本不在内容表里按 0 算,槽位自然为 0。 */
    private int tierOfGear(String gearCode) {
        EquipmentDef def = gearCode == null ? null : content.gear(gearCode);
        return def == null ? 0 : HomesteadTier.of(def.requireLevel());
    }

    private List<HomesteadBonus.BuffSpan> activeBuffSpans(Profile profile, long nowMs) {
        List<HomesteadBonus.BuffSpan> spans = new ArrayList<>(profile.buffs.size());
        for (HomesteadBuff buff : profile.buffs) {
            long expireAt = toMillis(buff.getExpireAt());
            if (expireAt > nowMs) {
                spans.add(new HomesteadBonus.BuffSpan(buff.getKind(), buff.getTarget(),
                        nzInt(buff.getBp()), expireAt));
            }
        }
        return spans;
    }

    // ---------------------------------------------------------------- 随身行囊

    private static boolean isCarryGear(EquipmentDef def) {
        return def != null && HomesteadCarryRules.bagOfSlot(def.slot()) != null;
    }

    private boolean canEnhanceGear(EquipmentDef def, HomesteadGear gear) {
        return !isCarryGear(def) || HomesteadCarryRules.canEnhance(qualityTier(gear.getQuality()));
    }

    /** 自动续用的一格取用记录(结算窗口里真正走到的那一段才扣) */
    private record CarryRefill(HomesteadCarry row, long startAt) {
    }

    /** 一袋一个格:找到这一袋的数据(没有返回 null) */
    private HomesteadCarry carryRowOf(Profile profile, String itemCode) {
        for (HomesteadCarry row : profile.carry) {
            if (itemCode != null && itemCode.equals(row.getItemCode()) && nz(row.getQty()) > 0) {
                return row;
            }
        }
        return null;
    }

    /** 穿在这一袋格位上的行囊实例(没穿或不是行囊件返回 null) */
    private HomesteadGear carryGear(Profile profile, String bag) {
        String slot = HomesteadCarryRules.slotOfBag(bag);
        if (slot == null) {
            return null;
        }
        HomesteadWear wear = wearRow(profile, slot);
        if (wear == null || wear.getGearId() == null) {
            return null;
        }
        HomesteadGear gear = gearById(profile, wear.getGearId());
        if (gear == null) {
            return null;
        }
        EquipmentDef def = content.gear(gear.getGearCode());
        if (def == null || !bag.equals(HomesteadCarryRules.bagOfSlot(def.slot()))) {
            return null;
        }
        return gear;
    }

    /** 这一袋按实际穿戴的行囊档位开放格数。 */
    private int carryCap(Profile profile, String bag) {
        HomesteadGear gear = carryGear(profile, bag);
        return HomesteadCarryRules.cap(gear == null ? 0 : qualityTier(gear.getQuality()));
    }

    /** 只有从这一袋取用的食物或饮品才获得相应档位的增幅。 */
    private int carryBonusBp(Profile profile, String bag) {
        HomesteadGear gear = carryGear(profile, bag);
        return gear == null ? 0 : HomesteadCarryRules.bonusBp(qualityTier(gear.getQuality()), nzInt(gear.getEnhance()));
    }

    /** 随身行囊视图:两袋各自的容量、增幅、穿的哪件、装了哪些格,以及本次请求自动续用了几份 */
    private Map<String, Object> carryView(Profile profile) {
        List<Map<String, Object>> bags = new ArrayList<>();
        for (String bag : List.of(ItemDef.CAT_FOOD, ItemDef.CAT_DRINK)) {
            HomesteadGear gear = carryGear(profile, bag);
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("bag", bag);
            view.put("slotCode", HomesteadCarryRules.slotOfBag(bag));
            int quality = gear == null ? 0 : qualityTier(gear.getQuality());
            view.put("tier", HomesteadCarryRules.tier(quality));
            view.put("cap", HomesteadCarryRules.cap(quality));
            view.put("bonusBp", HomesteadCarryRules.bonusBp(quality, gear == null ? 0 : nzInt(gear.getEnhance())));
            view.put("gearId", gear == null ? null : gear.getId());
            view.put("gearCode", gear == null ? null : gear.getGearCode());
            view.put("gearQuality", gear == null ? null : gear.getQuality());
            List<Map<String, Object>> slots = new ArrayList<>();
            for (HomesteadCarry row : profile.carry) {
                if (!bag.equals(row.getBag()) || nz(row.getQty()) <= 0) {
                    continue;
                }
                Map<String, Object> one = new LinkedHashMap<>();
                one.put("slot", nzInt(row.getSlot()));
                one.put("code", row.getItemCode());
                one.put("qty", nz(row.getQty()));
                slots.add(one);
            }
            slots.sort(Comparator.comparingInt(one -> (Integer) one.get("slot")));
            view.put("slots", slots);
            bags.add(view);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("bags", bags);
        out.put("autoUsed", new LinkedHashMap<>(profile.autoCarryUsed));
        out.put("autoMaxSegments", AUTO_CARRY_MAX_SEGMENTS);
        return out;
    }

    /**
     * 自动续用:当前动作的 buff 在结算窗口里到期后,从随身行囊按「同类同目标」取一份接上,
     * 一段一份、最多 {@value #AUTO_CARRY_MAX_SEGMENTS} 段;续上的段带 startAt,引擎只在它覆盖的时段算加成。
     */
    private List<HomesteadBonus.BuffSpan> withAutoCarry(Profile profile, ActionDef action,
                                                        List<HomesteadBonus.BuffSpan> spans,
                                                        long nowMs, List<CarryRefill> refills) {
        if (action == null || spans.isEmpty()) {
            return spans;
        }
        String skillKind = skillKind(action.skill());
        List<HomesteadBonus.BuffSpan> out = new ArrayList<>(spans);
        int segments = 0;
        Map<Long, Long> took = new HashMap<>();
        for (HomesteadBonus.BuffSpan span : spans) {
            if (span == null || span.bp() <= 0 || !AUTO_CARRY_KINDS.contains(span.kind())
                    || !HomesteadBonus.matches(span.target(), action.skill(), skillKind)) {
                continue;
            }
            long from = span.expireAt();
            while (from <= nowMs && segments < AUTO_CARRY_MAX_SEGMENTS) {
                HomesteadCarry picked = pickCarry(profile, span.kind(), span.target(), took);
                if (picked == null) {
                    break;
                }
                ItemDef.BuffDef buff = content.item(picked.getItemCode()).buff();
                long unitMs = buff.minutes() * 60_000L;
                long to = from + unitMs;
                int bp = HomesteadCarryRules.scaleBp(buff.bp(),
                        carryBonusBp(profile, picked.getBag()));
                out.add(new HomesteadBonus.BuffSpan(buff.kind(), buff.target(), bp, to, from));
                refills.add(new CarryRefill(picked, from));
                took.merge(picked.getId(), 1L, Long::sum);
                from = to;
                segments++;
            }
            if (segments >= AUTO_CARRY_MAX_SEGMENTS) {
                break;
            }
        }
        return out;
    }

    /**
     * 开战补给(§11.6 战斗侧):切到战斗动作时,随身有「战斗向」饮品且当前没有战斗加成,就先喝 1 份。
     * 饮品按袋内格位选取，治疗食物在交战时按缺失生命单独消耗。
     */
    private void battleDrink(Profile profile, Long userId, ActionDef action) {
        battleDrink(profile, userId, action, Instant.now().toEpochMilli());
    }

    private void battleDrink(Profile profile, Long userId, ActionDef action, long nowMs) {
        if (action.battle() == null || profile.carry.isEmpty()) {
            return;
        }
        String skillKind = skillKind(action);
        boolean covered = profile.buffs.stream().anyMatch(buff -> buff.getExpireAt() != null
                && toMillis(buff.getExpireAt()) > nowMs
                && EffectKind.POWER.equals(buff.getKind())
                && HomesteadBonus.matches(buff.getTarget(), action.skill(), skillKind));
        if (covered) {
            return;
        }
        HomesteadCarry picked = null;
        ItemDef.BuffDef pickedBuff = null;
        for (HomesteadCarry row : profile.carry) {
            if (!ItemDef.CAT_DRINK.equals(row.getBag()) || nz(row.getQty()) <= 0) {
                continue;
            }
            ItemDef item = content.item(row.getItemCode());
            ItemDef.BuffDef buff = item == null ? null : item.buff();
            if (buff == null || !EffectKind.POWER.equals(buff.kind())
                    || !HomesteadBonus.matches(buff.target(), action.skill(), skillKind)) {
                continue;
            }
            if (picked == null || nzInt(row.getSlot()) < nzInt(picked.getSlot())) {
                picked = row;
                pickedBuff = buff;
            }
        }
        if (picked == null) {
            return;
        }
        HomesteadBuff existing = activeBuffOf(profile, picked.getItemCode(), nowMs);
        if (existing == null) {
            long activeKinds = profile.buffs.stream()
                    .filter(buff -> buff.getExpireAt() != null && toMillis(buff.getExpireAt()) > nowMs)
                    .filter(buff -> !ItemDef.BuffDef.KIND_WEAR_GUARD.equals(buff.getKind()))
                    .count();
            if (activeKinds >= HomesteadConst.MAX_ACTIVE_BUFFS) {
                return;
            }
        }
        long unitMs = pickedBuff.minutes() * 60_000L;
        long base = existing == null ? nowMs : Math.max(nowMs, toMillis(existing.getExpireAt()));
        if (base + unitMs - nowMs > BUFF_CAP_MS) {
            return;
        }
        int bp = HomesteadCarryRules.scaleBp(pickedBuff.bp(), carryBonusBp(profile, picked.getBag()));
        takeCarry(profile, picked.getItemCode(), 1);
        if (existing == null) {
            HomesteadBuff fresh = new HomesteadBuff();
            fresh.setUserId(userId);
            fresh.setItemCode(picked.getItemCode());
            fresh.setKind(pickedBuff.kind());
            fresh.setTarget(pickedBuff.target());
            fresh.setBp(bp);
            fresh.setExpireAt(fromMillis(base + unitMs));
            buffMapper.insert(fresh);
            profile.buffs.add(fresh);
        } else {
            existing.setBp(bp);
            existing.setExpireAt(fromMillis(base + unitMs));
            buffMapper.updateById(existing);
        }
        profile.battleCarry.put("DRINK", 1);
        profile.battleCarry.put("item", picked.getItemCode());
        profile.battleCarry.put("bp", bp);
    }

    /** 行囊里第一份「同类同目标」且还有货的随身品(先食盒后水囊,袋内按格位升序;排掉本次已续走的份数) */
    private HomesteadCarry pickCarry(Profile profile, String kind, String target, Map<Long, Long> took) {
        for (String bag : List.of(ItemDef.CAT_FOOD, ItemDef.CAT_DRINK)) {
            HomesteadCarry best = null;
            for (HomesteadCarry row : profile.carry) {
                long left = nz(row.getQty()) - took.getOrDefault(row.getId(), 0L);
                if (!bag.equals(row.getBag()) || left <= 0) {
                    continue;
                }
                ItemDef item = content.item(row.getItemCode());
                if (item == null || item.buff() == null) {
                    continue;
                }
                if (!kind.equals(item.buff().kind()) || !target.equals(item.buff().target())) {
                    continue;
                }
                if (best == null || nzInt(row.getSlot()) < nzInt(best.getSlot())) {
                    best = row;
                }
            }
            if (best != null) {
                return best;
            }
        }
        return null;
    }

    /** 只扣「续用段的起点早于本次结算终点」的那些份(终点 = now − 剩余进度) */
    private void applyAutoCarry(Profile profile, List<CarryRefill> refills, long endMs) {
        for (CarryRefill refill : refills) {
            if (refill.startAt() >= endMs || nz(refill.row().getQty()) <= 0) {
                continue;
            }
            HomesteadCarry row = refill.row();
            long left = nz(row.getQty()) - 1;
            profile.autoCarryUsed.merge(row.getBag(), 1, Integer::sum);
            if (left <= 0) {
                carryMapper.deleteById(row.getId());
                profile.carry.remove(row);
            } else {
                row.setQty(left);
                carryMapper.updateById(row);
            }
        }
    }

    /** 从行囊取用若干份(吃完/自动续用都走它);不够由调用方先校验 */
    private void takeCarry(Profile profile, String itemCode, long qty) {
        HomesteadCarry row = carryRowOf(profile, itemCode);
        if (row == null) {
            return;
        }
        long left = nz(row.getQty()) - qty;
        if (left <= 0) {
            carryMapper.deleteById(row.getId());
            profile.carry.remove(row);
        } else {
            row.setQty(left);
            carryMapper.updateById(row);
        }
    }

    /** 整袋落库:先删这一袋旧行,再按提交顺序插入(一格一种,同种已合并) */
    private void persistCarry(Profile profile, Long userId, String bag,
                              Map<String, HomesteadCarryRules.Slot> merged) {
        carryMapper.delete(new LambdaQueryWrapper<HomesteadCarry>()
                .eq(HomesteadCarry::getUserId, userId)
                .eq(HomesteadCarry::getBag, bag));
        profile.carry.removeIf(row -> bag.equals(row.getBag()));
        profile.pendingCarryReturn.removeIf(row -> bag.equals(row.getBag()));
        List<HomesteadCarryRules.Slot> ordered = new ArrayList<>(merged.values());
        ordered.sort(Comparator.comparingInt(HomesteadCarryRules.Slot::slot));
        for (HomesteadCarryRules.Slot slot : ordered) {
            HomesteadCarry row = new HomesteadCarry();
            row.setUserId(userId);
            row.setBag(bag);
            row.setSlot(slot.slot());
            row.setItemCode(slot.code());
            row.setQty(slot.qty());
            carryMapper.insert(row);
            profile.carry.add(row);
        }
    }

    private List<HomesteadCarry> storedCarry(Profile profile) {
        var rows = new ArrayList<>(profile.carry);
        rows.addAll(profile.pendingCarryReturn);
        return rows;
    }

    /** 按实际格号检查两袋容量。背包满时把剩余份数保留在原行，下次装载再退。 */
    private void restoreCarryCapacity(Profile profile) {
        if (profile.carry.isEmpty() && profile.pendingCarryReturn.isEmpty()) return;
        var rows = storedCarry(profile);
        rows.sort(Comparator.comparing(HomesteadCarry::getBag).thenComparing(HomesteadCarry::getSlot));
        profile.carry.clear();
        profile.pendingCarryReturn.clear();
        Map<String, Integer> capacities = Map.of(ItemDef.CAT_FOOD, carryCap(profile, ItemDef.CAT_FOOD),
                ItemDef.CAT_DRINK, carryCap(profile, ItemDef.CAT_DRINK));
        for (HomesteadCarry row : rows) {
            if (row.getSlot() > 0 && row.getSlot() <= capacities.getOrDefault(row.getBag(), 0)) {
                profile.carry.add(row);
                continue;
            }
            long qty = nz(row.getQty());
            long space = HomesteadConst.MAX_ITEM_QTY - itemQty(profile, row.getItemCode());
            long returned = Math.min(qty, Math.max(0, space));
            if (returned > 0) applyItems(profile, Map.of(row.getItemCode(), returned), Map.of());
            if (returned == qty) {
                carryMapper.deleteById(row.getId());
            } else {
                if (returned > 0) {
                    row.setQty(qty - returned);
                    carryMapper.updateById(row);
                }
                profile.pendingCarryReturn.add(row);
            }
        }
    }

    /** 可穿戴的部位:12 个装备格 + 2 个行囊袋位 + 3 个任务格 */
    private static boolean wearableSlot(String slotCode) {
        return HomesteadConst.GEAR_SLOTS.contains(slotCode)
                || HomesteadConst.CARRY_SLOTS.contains(slotCode)
                || HomesteadConst.TASK_SLOTS.contains(slotCode);
    }

    /** 赶集日行情:当天两单 + 共享额度 + 下次换货时刻(前端据此显示剩余与倒计时) */
    private Map<String, Object> marketView(Profile profile) {
        LocalDate today = LocalDate.now(ZONE);
        int used = marketUsed(profile.player, today);
        List<Map<String, Object>> orders = new ArrayList<>();
        for (HomesteadMarket.Order order : HomesteadMarket.orders(today, content)) {
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("code", order.itemCode());
            view.put("price", order.price());
            view.put("basePrice", order.basePrice());
            view.put("remaining", order.remaining(used));
            orders.add(view);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("date", today.toString());
        out.put("bonusBp", HomesteadConst.MARKET_BONUS_BP);
        out.put("quota", HomesteadConst.MARKET_QUOTA);
        out.put("used", used);
        out.put("resetAt", today.plusDays(1).atStartOfDay(ZONE).toInstant().toEpochMilli());
        out.put("orders", orders);
        return out;
    }

    /** 大集货单:各主题集市按「逢几开集」轮换,只下发当天开集市集市的货品与下次换货时刻 */
    private Map<String, Object> bazaarView() {
        LocalDate today = LocalDate.now(ZONE);
        List<Map<String, Object>> markets = new ArrayList<>();
        for (HomesteadBazaar.Market market : HomesteadBazaar.markets()) {
            List<Map<String, Object>> offers = new ArrayList<>();
            for (HomesteadBazaar.Offer offer : HomesteadBazaar.offers(today, content, market)) {
                Map<String, Object> view = new LinkedHashMap<>();
                view.put("code", offer.code());
                view.put("kind", offer.kind());
                view.put("itemCode", offer.itemCode());
                if (offer.quality() != null) {
                    view.put("quality", offer.quality());
                }
                view.put("price", offer.price());
                view.put("basePrice", offer.basePrice());
                view.put("maxQty", offer.maxQty());
                offers.add(view);
            }
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("id", market.id());
            view.put("theme", market.theme());
            view.put("days", market.days());
            view.put("open", market.opensOn(today));
            view.put("nextOpenInDays", market.nextOpenInDays(today));
            view.put("offers", offers);
            markets.add(view);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("date", today.toString());
        out.put("resetAt", today.plusDays(1).atStartOfDay(ZONE).toInstant().toEpochMilli());
        out.put("markets", markets);
        return out;
    }

    /** 当天已用额度:存档日期不是今天就当 0(读的时候不写库,真正卖货时才落日期) */
    private int marketUsed(HomesteadPlayer player, LocalDate today) {
        if (player == null || player.getMarketDate() == null || !today.equals(player.getMarketDate())) {
            return 0;
        }
        return player.getMarketUsed() == null ? 0 : Math.max(0, player.getMarketUsed());
    }

    /** 当天已派遣次数:日期不是今天就当 0(读的时候不写库,真正派遣时才落日期) */
    private int expeditionUsed(HomesteadPlayer player, LocalDate today) {
        if (player == null || player.getExpeditionDate() == null || !today.equals(player.getExpeditionDate())) {
            return 0;
        }
        return player.getExpeditionUsed() == null ? 0 : Math.max(0, player.getExpeditionUsed());
    }

    private HomesteadExpedition activeTrip(Profile profile) {
        for (HomesteadExpedition trip : profile.trips) {
            if (HomesteadConst.TRIP_ACTIVE.equals(trip.getStatus())) {
                return trip;
            }
        }
        return null;
    }

    /** 离线摘要只在离开够久且有实际产出时返回,前端据此弹一次结算卡片 */
    private Map<String, Object> offlineView(HomesteadEngine.SettleResult settle, ActionDef action, Map<String, Long> finds) {
        if (settle == null || settle.completions() <= 0 || settle.elapsedMs() < OFFLINE_SUMMARY_MIN_MS) {
            return null;
        }
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("completions", settle.completions());
        view.put("xpGained", settle.xpGained());
        view.put("levelUps", settle.levelUps());
        view.put("battles", settle.battles());
        view.put("wins", settle.wins());
        // 经验按「工作所属技能」逐条下发:结算只补当前这一个工作,所以现在是一条;
        // 前端按此渲染「各工作的经验」,将来多工作结算不用再改协议
        List<Map<String, Object>> skillXp = new ArrayList<>();
        if (action != null && settle.xpGained() > 0) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("skill", action.skill());
            row.put("action", action.code());
            row.put("xp", settle.xpGained());
            row.put("levelUps", settle.levelUps());
            skillXp.add(row);
        }
        view.put("skillXp", skillXp);
        view.put("elapsedMs", settle.elapsedMs());
        view.put("capped", settle.capped());
        view.put("stopped", settle.stopped());
        view.put("stopReason", settle.stopReason());
        List<Map<String, Object>> gained = new ArrayList<>();
        var allGained = new LinkedHashMap<>(settle.gained());
        finds.forEach((code, count) -> allGained.merge(code, count, Long::sum));
        allGained.forEach((code, qty) -> {
            if (qty != null && qty > 0) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("code", code);
                row.put("qty", qty);
                if (settle.extraYield().containsKey(code)) row.put("extraYield", settle.extraYield().get(code));
                gained.add(row);
            }
        });
        view.put("items", gained);
        return view;
    }

    /** 工料谱以辅材线和最高可用材料阶关联装备与工具。 */
    private void addMaterialOptions(Map<String, Object> view, EquipmentDef gear, ToolDef tool, int tier) {
        var lines = new LinkedHashMap<String, List<String>>();
        content.crafting().options(gear, tool, tier).forEach((slot, choices) -> lines.put(slot,
                choices.stream().map(HomesteadProductionCatalog.Material::line).distinct().toList()));
        view.put("craftLines", lines);
        view.put("materialTier", tier);
    }

    /** 单条工作动作或怪物的视图，前端按动作码合并。 */
    private Map<String, Object> actionView(ActionDef def) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("code", def.code());
        view.put("skill", def.skill());
        view.put("name", def.name());
        view.put("nameEn", def.nameEn());
        view.put("level", def.level());
        view.put("seconds", def.seconds());
        view.put("xp", def.xp());
        view.put("inputs", currentIngredientViews(def.inputs()));
        if (def.battle() == null) {
            view.put("battle", null);
        } else {
            Map<String, Object> battle = new LinkedHashMap<>();
            battle.putAll(enemyDetails(def));
            battle.put("maxHp", HomesteadDuel.enemyMax(def.battle(), ActionDef.BATTLE_BOSS.equals(def.battle().kind())));
            // 领阵敌人胜利掉落的基础数量范围，难度倍率在其后计算。
            battle.put("books", content.bookDrops(def.code()));
            battle.put("minLoot", 1);
            battle.put("maxLoot", 2);
            battle.put("kind", def.battle().kind());
            battle.put("name", def.battle().name());
            battle.put("nameEn", def.battle().nameEn());
            battle.put("move", def.battle().move());
            battle.put("dodge", def.battle().dodge());
            battle.put("weak", def.battle().weak());
            battle.put("trait", HomesteadEncounter.trait(def.code()));
            for (var region : HomesteadDungeon.all()) {
                if (region.contains(def.code())) {
                    battle.put("vitalityBp", HomesteadEncounter.vitalityBp(region, def.code()));
                    var deep = HomesteadDungeon.get(region.code() + "_DEEP");
                    battle.put("deepVitalityBp", HomesteadEncounter.vitalityBp(deep, def.code()));
                    battle.put("deepPierce", region.rank() >= 7 && region.boss().equals(def.code()));
                    break;
                }
            }
            battle.put("tough", def.battle().tough());
            Map<String, HomesteadDuel.Matchup> defenses = new LinkedHashMap<>();
            for (AttackType type : AttackType.values()) {
                defenses.put(type.name(), HomesteadDuel.matchup(def.battle(), type));
            }
            defenses.put("UNARMED", HomesteadDuel.matchup(def.battle(), null));
            battle.put("defenses", defenses);
            view.put("battle", battle);
        }
        view.put("yields", amountViews(def.yields()));
        String gatherBonus = HomesteadGatheringBonus.item(content.production(), def);
        if (gatherBonus != null) view.put("gatherBonus", Map.of("item", gatherBonus, "qty", 1L));
        if (content.production() != null && content.production().gatherAll(def.code())) {
            view.put("zone", true);
            view.put("gatherAll", true);
            view.put("tier", HomesteadTier.of(def.level()));
        }
        List<Map<String, Object>> rares = new ArrayList<>();
        for (ActionDef.RareDrop drop : def.rares()) {
            Map<String, Object> rare = new LinkedHashMap<>();
            rare.put("item", drop.item());
            rare.put("qty", drop.qty());
            rare.put("chanceBp", drop.chanceBp());
            rare.put("chancePpm", drop.chancePpm());
            rare.put("expectedHours", drop.expectedHours());
            rares.add(rare);
        }
        // rare 是旧前端读的单条字段,rares 是新列表(一条动作可以挂多件稀有)
        view.put("rare", rares.isEmpty() ? null : rares.get(0));
        view.put("rares", rares);
        // 生产版采集的稀有物挂在 discoveries 里(不分走旧 rares,避免与旧引擎重复掷点)
        List<Map<String, Object>> discoveries = new ArrayList<>();
        if (content.production() != null) {
            long seconds = Math.max(1L, def.seconds());
            for (var reward : content.production().discoveries(def.code())) {
                if (reward.item().startsWith("ESSENCE_") || reward.points() <= 0 || reward.qty() <= 0) continue;
                double perAction = (double) HomesteadProductionCatalog.DISCOVERY_POINTS_PER_ACTION / reward.points();
                Map<String, Object> rare = new LinkedHashMap<>();
                rare.put("item", reward.item());
                rare.put("qty", reward.qty());
                rare.put("chanceBp", 0);
                rare.put("chancePpm", Math.max(1L, Math.min(1_000_000L, Math.round(perAction * 1_000_000d))));
                rare.put("key", content.production().discoveryKey(def.code(), reward.item()));
                rare.put("threshold", reward.points());
                rare.put("basePoints", HomesteadProductionCatalog.DISCOVERY_POINTS_PER_ACTION);
                rare.put("expectedHours", Math.round(seconds / (36.0 * perAction)) / 100.0);
                discoveries.add(rare);
            }
        }
        view.put("discoveries", discoveries);
        // 技能精华:每条动作按「技能 × 动作档位」下发单次 ppm,前端按 ESSENCE 加成折成百分比展示
        String essenceCode = def.skill() == null ? null : content.essenceItem(def.skill());
        if (essenceCode == null) {
            view.put("essence", null);
        } else {
            view.put("essence", Map.of("item", essenceCode, "ppm",
                    content.essencePpm(def.skill(), HomesteadTier.of(def.level()), def.baseMs())));
        }
        view.put("requireBuilding", def.requireBuilding());
        view.put("requireBuildingLevel", def.requireBuildingLevel());
        return view;
    }

    private List<EquipmentDef> dungeonPatternPool(HomesteadDungeon.Region region) {
        return content.dropGear().stream()
                .filter(gear -> HomesteadTier.of(gear.requireLevel()) <= region.tier()).toList();
    }

    /** 与通关共用入池条件和倍率。只下发实际有图样的地区，按配装浮动的稀有加成另计。 */
    private Map<String, Map<String, Integer>> clearPatternRates() {
        Map<String, Map<String, Integer>> rates = new LinkedHashMap<>();
        for (var maps : List.of(HomesteadDungeon.all(), HomesteadDungeon.deep())) {
            for (var region : maps) {
                if (dungeonPatternPool(region).isEmpty()) continue;
                Map<String, Integer> byGrade = new LinkedHashMap<>();
                for (var grade : content.difficulties()) {
                    byGrade.put(grade.code(), HomesteadFinds.dungeonPpm(region.tier(), region.deep(), grade.rareBp(), 10_000));
                }
                rates.put(region.code(), byGrade);
            }
        }
        return rates;
    }

    public Map<String, Object> contentView() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("version", content.contentVersion());
        out.put("maxLevel", content.maxLevel());
        List<Integer> xp = new ArrayList<>();
        for (int level = 1; level < content.maxLevel(); level++) {
            xp.add(content.xpForNextLevel(level));
        }
        out.put("xpToNext", xp);
        out.put("consumeLimits", Map.of("perUse", MAX_CONSUME_QTY,
                "active", HomesteadConst.MAX_ACTIVE_BUFFS, "durationMs", BUFF_CAP_MS));
        out.put("tierLevels", HomesteadTier.LEVELS);
        out.put("difficulties", content.difficulties());
        out.put("findRates", Map.of(
                "pattern", HomesteadFinds.PATTERN, "special", HomesteadFinds.SPECIAL, "cap", HomesteadFinds.MAX_PPM,
                "book", HomesteadFinds.BOOK, "bossBook", HomesteadFinds.BOSS_BOOK,
                "clear", clearPatternRates(),
                "battle", content.difficulties().stream().collect(java.util.stream.Collectors.toMap(BattleDifficulty::code, grade ->
                        Map.of("normal", HomesteadFinds.bookPpm(false, false, grade.rareBp()),
                                "boss", HomesteadFinds.bookPpm(true, false, grade.rareBp()),
                                "deep", HomesteadFinds.bookPpm(false, true, grade.rareBp()),
                                "deepBoss", HomesteadFinds.bookPpm(true, true, grade.rareBp()))))));
        out.put("dungeons", HomesteadDungeon.all());
        out.put("riverSources", com.ihomy.homestead.core.HomesteadVoyage.materialSources());
        out.put("wildIndex", HomesteadWild.index(content));
        out.put("wildBattles", content.wilds().enemies().stream().collect(java.util.stream.Collectors.toMap(
                ActionDef::code, this::enemyDetails)));
        out.put("wildMeals", HomesteadWild.STYLES.stream().map(style -> Map.of("name", style.food(),
                "nameEn", style.foodEn(), "cost", style.cost(), "code", style.code())).toList());
        out.put("deepDungeons", HomesteadDungeon.deep());
        out.put("protection", Map.of("baseBp", HomesteadEnhance.PROTECTION_BASE_BP,
                "stepBp", HomesteadEnhance.PROTECTION_STEP_BP, "minBp", HomesteadEnhance.PROTECTION_MIN_BP,
                "maxBp", HomesteadEnhance.PROTECTION_MAX_BP));

        List<Map<String, Object>> skills = new ArrayList<>();
        for (SkillDef def : content.skills()) {
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("code", def.code());
            view.put("name", def.name());
            view.put("nameEn", def.nameEn());
            view.put("kind", def.kind());
            view.put("group", def.group());
            view.put("line", def.line());
            view.put("sort", def.sort());
            view.put("icon", def.icon());
            view.put("desc", def.desc());
            view.put("descEn", def.descEn());
            skills.add(view);
        }
        out.put("skills", skills);

        List<Map<String, Object>> battleSkills = new ArrayList<>();
        for (BattleSkillDef def : content.battleSkills()) {
            battleSkills.add(battleSkillView(def));
        }
        out.put("battleSkills", battleSkills);
        List<Map<String, Object>> monsterSkills = new ArrayList<>();
        for (BattleSkillDef def : content.monsterSkills()) {
            monsterSkills.add(battleSkillView(def));
        }
        out.put("battleMonsterSkills", monsterSkills);
        out.put("battleMaxLevel", content.battleMaxLevel());
        List<Integer> battleXp = new ArrayList<>();
        for (int level = 1; level < content.battleMaxLevel(); level++) {
            battleXp.add(content.battleXpForNextLevel(level));
        }
        out.put("battleXpToNext", battleXp);

        List<Map<String, Object>> items = new ArrayList<>();
        for (ItemDef def : content.items()) {
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("code", def.code());
            view.put("name", def.name());
            view.put("nameEn", def.nameEn());
            view.put("category", def.category());
            view.put("sellPrice", def.sellPrice());
            long kitchenPrice = content.kitchenPrice(def.code());
            if (kitchenPrice > 0) view.put("kitchenPrice", kitchenPrice);
            view.put("rarity", def.rarity());
            view.put("protectionMaterial", def.protectionMaterial());
            if (def.serviceSkill() != null) {
                view.put("serviceSkill", def.serviceSkill());
                view.put("interval", HomesteadServiceFind.valueOf(def.serviceSkill()).interval);
                view.put("redeemTargets", redemptionOptions(def));
            }
            view.put("carry", def.carryable());
            view.put("expectedHours", def.expectedHours());
            int tier = content.tierOfItem(def.code());
            view.put("tier", tier);
            List<HomesteadTrade.DirectedOffer> offers = directedSwapOffers(def.code());
            List<String> pool = offers.stream().map(HomesteadTrade.DirectedOffer::targetItemCode).toList();
            if (!pool.isEmpty()) {
                view.put("swapPool", pool);
                view.put("swapFee", HomesteadTrade.swapFee(tier));
                view.put("directedSwap", offers);
            }
            if (def.buff() == null) {
                view.put("buff", null);
            } else {
                Map<String, Object> buff = new LinkedHashMap<>();
                buff.put("kind", def.buff().kind());
                buff.put("target", def.buff().target());
                buff.put("bp", def.buff().bp());
                buff.put("minutes", def.buff().minutes());
                view.put("buff", buff);
            }
            items.add(view);
        }
        out.put("items", items);

        // 宝石(gems.json):工坊合成入口与装备槽位 UI 共用这一份,包里就是 items 里的同名物品
        List<Map<String, Object>> gems = new ArrayList<>();
        for (GemDef def : content.gems()) {
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("code", def.code());
            view.put("name", def.name());
            view.put("nameEn", def.nameEn());
            view.put("tier", def.tier());
            view.put("requireLevel", gemRequireLevel(def));
            view.put("family", def.family());
            view.put("combat", def.combat());
            view.put("effects", effectViews(def.effects()));
            Map<String, Object> craft = new LinkedHashMap<>();
            craft.put("coins", def.craft().coins());
            craft.put("materials", currentIngredientViews(def.craft().materials()));
            List<Map<String, Object>> inputs = new ArrayList<>();
            for (GemDef.GemAmount input : def.craft().gems()) {
                inputs.add(Map.of("code", input.code(), "qty", input.qty()));
            }
            craft.put("gems", inputs);
            craft.put("skill", GEM_CRAFT_SKILL);
            craft.put("requireLevel", gemRequireLevel(def));
            craft.put("band", gemBand(def));
            craft.put("perMs", HomesteadServiceTime.craftMs(HomesteadServiceTime.GEAR, gemBand(def)));
            view.put("craft", craft);
            gems.add(view);
        }
        out.put("gems", gems);
        out.put("starRoutes", HomesteadStarRoutes.routes().stream().map(route -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("code", route.code());
            row.put("name", route.name());
            row.put("nameEn", route.nameEn());
            row.put("sky", route.sky().name());
            row.put("skyEn", route.sky().nameEn());
            row.put("anchor", route.anchor());
            row.put("anchorEn", route.anchorEn());
            row.put("star", route.star());
            row.put("starEn", route.starEn());
            row.put("level", route.level());
            row.put("observationAction", route.sky().action());
            row.put("recordItem", route.sky().recordItem());
            row.put("mapItem", route.mapItem());
            row.put("supplyItem", route.supplyItem());
            row.put("supplyQty", route.supplyQty());
            row.put("rewardItem", starRewardItem(route));
            row.put("rewardQty", route.rewardQty());
            row.put("blueprintTier", route.blueprintTier());
            row.put("region", route.region());
            row.put("eventKind", route.eventKind());
            ExpeditionDef.Region region = content.region(route.region());
            if (region != null) {
                row.put("regionName", region.name());
                row.put("regionNameEn", region.nameEn());
                row.put("expeditionFee", region.feeCoins());
                row.put("expeditionMinutes", region.minutes());
                row.put("expeditionSupplies", currentIngredientViews(region.supplies()));
                row.put("expeditionSkill", region.skill());
                row.put("expeditionLevel", region.requireLevel());
                row.put("expeditionPower", region.powerFloor());
            }
            return row;
        }).toList());
        out.put("gemFamilies", HomesteadGems.FAMILIES);
        // 槽位规则表:下标=装备档位−1,前端画槽位与判「超阶禁用」都读它
        List<Map<String, Object>> gemSlotRules = new ArrayList<>(HomesteadTier.LEVELS.size());
        for (int tier : HomesteadTier.LEVELS) {
            gemSlotRules.add(Map.of("slots", HomesteadGems.slots(tier), "maxTier", HomesteadGems.maxTier(tier)));
        }
        out.put("gemSlots", gemSlotRules);

        List<Map<String, Object>> actions = new ArrayList<>();
        var production = content.production();
        List<ActionDef> visible = production == null ? content.actions() : production.visibleActions(content.actions());
        List<Map<String, Object>> compatibility = new ArrayList<>();
        for (ActionDef def : visible) {
            actions.add(actionView(def));
        }
        if (production != null) {
            Set<String> visibleCodes = new HashSet<>();
            visible.forEach(action -> visibleCodes.add(action.code()));
            content.actions().stream().filter(action -> !visibleCodes.contains(action.code()))
                    .map(this::actionView).forEach(compatibility::add);
            out.put("trailUses", HomesteadTrail.uses(content));
            out.put("production", Map.of("version", production.version(), "materials", production.materials(),
                    "gatheringJobs", production.gatheringJobs(), "foodChains", production.foodChains(),
                    "legacyFood", production.legacyFood(), "legacyGather", production.legacyGather(), "workAliases", production.workAliases(),
                    "compatibilityActions", compatibility, "usages", production.usages()));
        }
        // 怪物独立成表(monsters.json):没有 skill,战斗引擎按码取,前端合并进 actionMap 取名字与战斗数值
        List<Map<String, Object>> monsters = new ArrayList<>();
        for (ActionDef def : content.monsters()) {
            monsters.add(actionView(def));
        }
        // 旧存档保留地区随机池，现行的场景同采已随其他可执行动作下发。
        for (ActionDef def : content.zoneActions()) {
            ZoneDef zone = content.zone(def.code());
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("code", def.code());
            view.put("skill", def.skill());
            view.put("name", def.name());
            view.put("nameEn", def.nameEn());
            view.put("level", def.level());
            view.put("seconds", def.seconds());
            view.put("xp", def.xp());
            view.put("inputs", List.of());
            view.put("battle", null);
            view.put("yields", amountViews(def.yields()));
            view.put("rares", List.of());
            view.put("rare", null);
            String zoneEssence = content.essenceItem(def.skill());
            view.put("essence", zoneEssence == null ? null : Map.of("item", zoneEssence, "ppm",
                    content.essencePpm(def.skill(), HomesteadTier.of(def.level()), def.baseMs())));
            view.put("requireBuilding", null);
            view.put("requireBuildingLevel", 0);
            view.put("zone", true);
            view.put("tier", zone == null ? 0 : zone.tier());
            if (production == null) actions.add(view);
            else compatibility.add(view);
        }
        out.put("actions", actions);
        out.put("monsters", monsters);

        List<Map<String, Object>> tools = new ArrayList<>();
        for (ToolDef def : content.tools()) {
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("code", def.code());
            view.put("action", def.action());
            view.put("skill", def.skill());
            view.put("name", def.name());
            view.put("names", def.names());
            view.put("nameEn", def.nameEn());
            view.put("namesEn", def.namesEn());
            view.put("desc", def.desc());
            view.put("descEn", def.descEn());
            view.put("craftSkill", HomesteadCrafting.toolWorkshop(def));
            view.put("craftable", craftableTool(def));
            addMaterialOptions(view, null, def, def.steps().size());
            view.put("requireLevel", def.requireLevel());
            view.put("effects", effectViews(def.effects()));
            List<Map<String, Object>> steps = new ArrayList<>();
            for (ToolDef.ToolStep step : def.steps()) {
                Map<String, Object> stepView = new LinkedHashMap<>();
                int target = steps.size() + 1;
                var ingredients = content.crafting().plan(null, def, target, Map.of(), null, false).ingredients();
                stepView.put("alternate", HomesteadServiceFind.SALVAGE.recipe(content, target, step.coins(), ingredients));
                stepView.put("days", TOOL_DAYS.get(target - 1));
                stepView.put("perMs", HomesteadServiceTime.craftMs(HomesteadServiceTime.TOOL, target));
                stepView.put("workshop", workshopOf(HomesteadCrafting.toolWorkshop(def)));
                stepView.put("workshopLevel", workshopLevel(target));
                stepView.put("requireLevel", HomesteadTier.LEVELS.get(target - 1));
                stepView.put("coins", step.coins());
                stepView.put("materials", currentIngredientViews(ingredients));
                steps.add(stepView);
            }
            view.put("steps", steps);
            tools.add(view);
        }
        out.put("tools", tools);

        List<Map<String, Object>> equipment = new ArrayList<>();
        var equipmentFrames = new ArrayList<>(content.equipment());
        equipmentFrames.addAll(content.crafting().gear());
        for (EquipmentDef def : equipmentFrames) {
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("code", def.code());
            view.put("slot", def.slot());
            view.put("skill", def.skill());
            view.put("craftSkill", def.craftable() ? HomesteadCrafting.equipmentWorkshop(def) : def.craftSkill());
            view.put("requireLevel", def.requireLevel());
            view.put("source", def.source());
            var blueprint = content.crafting().blueprintFor(def.code());
            view.put("blueprintCode", blueprint == null ? null : blueprint.code());
            view.put("blueprintType", blueprint == null ? null : blueprint.type());
            view.put("blueprintSource", blueprint == null ? null : blueprint.source());
            if (def.craftable() && !def.code().endsWith("_ALT")) {
                addMaterialOptions(view, def, null, HomesteadTier.of(def.requireLevel()));
            }
            view.put("legacy", def.code().endsWith("_ALT") || HomesteadConst.SOURCE_DROP.equals(def.source()));
            view.put("power", def.statPower());
            view.put("attackType", def.attackType());
            view.put("school", def.school());
            view.put("line", def.line());
            view.put("material", def.material());
            view.put("stats", def.stats());
            putWeaponRoute(view, def);
            view.put("set", def.set());
            view.put("name", def.name());
            view.put("nameEn", def.nameEn());
            view.put("desc", def.desc());
            view.put("descEn", def.descEn());
            view.put("effects", effectViews(def.effects()));
            view.put("craft", stepView(def.craft()));
            if (def.craft() != null) view.put("alternate", HomesteadServiceFind.ENHANCE.recipe(content,
                    HomesteadTier.of(def.requireLevel()), def.craft().coins(), def.craft().materials()));
            view.put("band", gearBand(def));
            view.put("feedTier", def.code().endsWith("_ALT") ? feedTier(def) : 0);
            view.put("days", craftDays(gearBand(def)));
            view.put("perMs", HomesteadServiceTime.craftMs(HomesteadServiceTime.GEAR, gearBand(def)));
            view.put("dismantle", amountViews(def.dismantle()));
            List<Map<String, Object>> steps = new ArrayList<>();
            for (EquipmentDef.EquipmentStep step : def.steps()) {
                steps.add(stepView(step));
            }
            view.put("steps", steps);
            equipment.add(view);
        }
        out.put("equipment", equipment);

        // 合并蓝本单独一段:产物蓝本(source=MERGE)不进装备网格与制作表,只给装备页的合并面板用
        List<Map<String, Object>> merges = new ArrayList<>();
        for (EquipmentDef def : content.mergedGear()) {
            GearMergeDef recipe = content.mergeRecipe(def.code());
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("code", def.code());
            view.put("slot", def.slot());
            view.put("skill", def.skill());
            view.put("craftSkill", def.craftSkill());
            view.put("requireLevel", def.requireLevel());
            view.put("source", def.source());
            view.put("power", def.statPower());
            view.put("attackType", def.attackType());
            view.put("school", def.school());
            view.put("line", def.line());
            view.put("stats", def.stats());
            putWeaponRoute(view, def);
            view.put("set", def.set());
            view.put("name", def.name());
            view.put("nameEn", def.nameEn());
            view.put("desc", def.desc());
            view.put("descEn", def.descEn());
            view.put("effects", effectViews(def.effects()));
            view.put("band", gearBand(def));
            view.put("dismantle", amountViews(def.dismantle()));
            view.put("from", recipe == null ? List.of() : recipe.from());
            view.put("coins", recipe == null ? 0L : recipe.coins());
            view.put("materials", amountViews(recipe == null ? List.of() : recipe.materials()));
            view.put("advanced", amountViews(recipe == null ? List.of() : recipe.advanced()));
            merges.add(view);
        }
        out.put("merges", merges);

        List<Map<String, Object>> rarities = new ArrayList<>();
        for (RarityDef def : content.rarities()) {
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("code", def.code());
            view.put("name", def.name());
            view.put("nameEn", def.nameEn());
            view.put("multBp", def.multBp());
            view.put("affixes", def.affixes());
            view.put("minBp", def.minBp());
            view.put("maxBp", def.maxBp());
            rarities.add(view);
        }
        out.put("rarities", rarities);
        List<WorkCost> researchCosts = new ArrayList<>();
        for (int tier = nextBand(1); tier != 0; tier = nextBand(tier)) researchCosts.add(researchGearCost(tier));
        out.put("researchCosts", researchCosts);
        List<Map<String, Object>> ascensionCosts = new ArrayList<>();
        for (int tier = 1; tier <= HomesteadTier.LEVELS.size(); tier++) {
            for (int quality = 1; quality <= 3 && quality < content.rarities().size(); quality++) {
                ascensionCosts.add(Map.of("gearTier", tier, "quality", content.rarities().get(quality).code(),
                        "materials", ascendCost(tier, quality).materials()));
            }
        }
        out.put("ascensionCosts", ascensionCosts);

        List<Map<String, Object>> affixes = new ArrayList<>();
        for (com.ihomy.homestead.content.AffixDef def : content.affixPool()) {
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("kind", def.kind());
            view.put("target", def.target());
            affixes.add(view);
        }
        out.put("affixes", affixes);

        List<Map<String, Object>> sets = new ArrayList<>();
        for (GearSetDef def : content.gearSets()) {
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("code", def.code());
            view.put("name", def.name());
            view.put("nameEn", def.nameEn());
            view.put("battle", def.battle());
            view.put("members", def.members());
            view.put("crownedPieces", HomesteadConst.CROWN_SET_PIECES);
            List<Map<String, Object>> steps = new ArrayList<>();
            for (GearSetDef.SetStep step : def.steps()) {
                Map<String, Object> one = new LinkedHashMap<>();
                one.put("pieces", step.pieces());
                one.put("effects", effectViews(step.effects()));
                steps.add(one);
            }
            view.put("steps", steps);
            List<Map<String, Object>> crowned = new ArrayList<>();
            for (GearSetDef.SetStep step : def.crownedSteps()) {
                Map<String, Object> one = new LinkedHashMap<>();
                one.put("pieces", step.pieces());
                one.put("effects", effectViews(step.effects()));
                crowned.add(one);
            }
            view.put("crownedSteps", crowned);
            sets.add(view);
        }
        out.put("sets", sets);

        out.put("costs", costView());

        List<Map<String, Object>> regions = new ArrayList<>();
        for (ExpeditionDef.Region def : content.regions()) {
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("code", def.code());
            view.put("name", def.name());
            view.put("nameEn", def.nameEn());
            view.put("skill", def.skill());
            view.put("requireLevel", def.requireLevel());
            view.put("powerFloor", def.powerFloor());
            view.put("feeCoins", def.feeCoins());
            view.put("supplies", currentIngredientViews(def.supplies()));
            view.put("minutes", def.minutes());
            view.put("gearQualityFloor", def.gearQualityFloor());
            view.put("gearPool", def.gearPool());
            List<Map<String, Object>> events = new ArrayList<>();
            for (ExpeditionDef.Event event : def.events()) {
                Map<String, Object> one = new LinkedHashMap<>();
                one.put("kind", event.kind());
                one.put("skill", event.skill());
                one.put("difficulty", event.difficulty());
                one.put("points", event.points());
                one.put("failPoints", event.failPoints());
                List<Map<String, Object>> loot = new ArrayList<>();
                for (ExpeditionDef.Loot one2 : event.loot()) {
                    loot.add(lootView(one2));
                }
                one.put("loot", loot);
                events.add(one);
            }
            view.put("events", events);
            regions.add(view);
        }
        out.put("regions", regions);

        List<Map<String, Object>> shops = new ArrayList<>();
        for (ExpeditionDef.Shop def : content.shops()) {
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("code", def.code());
            view.put("kind", def.kind());
            view.put("name", def.name());
            view.put("nameEn", def.nameEn());
            view.put("desc", def.desc());
            view.put("descEn", def.descEn());
            view.put("points", def.points());
            view.put("item", def.item());
            view.put("qty", def.qty());
            view.put("materials", def.materials());
            view.put("gearRolls", def.gearRolls());
            view.put("bookPpm", Math.min(HomesteadFinds.MAX_PPM, def.bookPpm()));
            if (def.bookPpm() > 0) view.put("books", content.bookDrops(def.code()));
            view.put("patternPpm", def.gearRolls() > 0 ? HomesteadFinds.SPECIAL : 0);
            view.put("gearQualityFloor", def.gearQualityFloor());
            List<Map<String, Object>> pool = new ArrayList<>();
            for (ExpeditionDef.Loot one : def.pool()) {
                pool.add(lootView(one));
            }
            view.put("pool", pool);
            shops.add(view);
        }
        out.put("shops", shops);

        List<Map<String, Object>> buildings = new ArrayList<>();
        for (BuildingDef def : content.buildings()) {
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("code", def.code());
            view.put("skill", def.currentSkill());
            view.put("group", def.group());
            view.put("unlockAction", def.unlockAction());
            view.put("name", def.name());
            view.put("nameEn", def.nameEn());
            view.put("icon", def.icon());
            view.put("desc", def.desc());
            view.put("descEn", def.descEn());
            view.put("maxLevel", def.maxLevel());
            view.put("effects", effectViews(def.currentEffects()));
            List<Map<String, Object>> steps = new ArrayList<>();
            for (BuildingDef.BuildingStep step : def.steps()) {
                Map<String, Object> stepView = new LinkedHashMap<>();
                BuildingDef.Schedule schedule = content.constructionSchedule(steps.size());
                var alternate = HomesteadServiceFind.TRADE.recipe(content, Math.min(9, steps.size() + 1), step.coins(), step.materials());
                stepView.put("alternate", alternate == null ? null : Map.of("coins", alternate.coins(),
                        "materials", currentIngredientViews(alternate.materials())));
                stepView.put("planningDays", schedule.planningDays());
                stepView.put("buildingDays", schedule.buildingDays());
                stepView.put("coins", step.coins());
                stepView.put("materials", currentIngredientViews(step.materials()));
                steps.add(stepView);
            }
            view.put("steps", steps);
            buildings.add(view);
        }
        out.put("buildings", buildings);
        out.put("gearSlots", new ArrayList<>(HomesteadConst.GEAR_SLOTS));
        out.put("gearFamilies", new ArrayList<>(HomesteadConst.GEAR_FAMILIES));
        out.put("carrySlots", new ArrayList<>(HomesteadConst.CARRY_SLOTS));
        out.put("carryBags", List.of(ItemDef.CAT_FOOD, ItemDef.CAT_DRINK));
        List<Map<String, Object>> carryTiers = new ArrayList<>();
        for (RarityDef rarity : content.rarities()) {
            int quality = qualityTier(rarity.code());
            int baseBp = HomesteadCarryRules.bonusBp(quality, 0);
            carryTiers.add(Map.of("tier", HomesteadCarryRules.tier(quality), "quality", rarity.code(),
                    "cap", HomesteadCarryRules.cap(quality), "bonusBp", baseBp,
                    "enhanceStepBp", HomesteadCarryRules.bonusBp(quality, 1) - baseBp,
                    "maxEnhance", HomesteadCarryRules.canEnhance(quality) ? content.maxEnhance() : 0,
                    "available", !HomesteadConst.QUALITY_LEGENDARY.equals(rarity.code())));
        }
        out.put("carryTiers", carryTiers);
        out.put("expeditionPerDay", HomesteadConst.EXPEDITION_PER_DAY);
        out.put("loadoutFree", HomesteadConst.LOADOUT_FREE);
        out.put("loadoutPrices", loadoutPrices());
        out.put("rerollCoins", HomesteadConst.REROLL_COINS);
        out.put("rerollItem", REROLL_ITEM);
        out.put("rerollQty", HomesteadConst.REROLL_RARE_QTY);
        out.put("enhance", enhanceView());
        return out;
    }

    /**
     * 强化曲线下发:成功率/下一手成本/修具石枚数与护符、升品常数都在内容表唯一一份,
     * 前端只按这份数据排版(别再在界面里硬编码曲线)。
     */
    private Map<String, Object> enhanceView() {
        Map<String, Object> view = new LinkedHashMap<>();
        EnhanceDef def = content.enhance();
        List<Map<String, Object>> levels = new ArrayList<>();
        if (def != null) {
            for (EnhanceDef.Level level : def.levels()) {
                Map<String, Object> one = new LinkedHashMap<>();
                one.put("level", level.level());
                one.put("successBp", level.successBp());
                one.put("bonusBp", level.bonusBp());
                one.put("coins", level.coins());
                one.put("materials", currentIngredientViews(level.materials()));
                one.put("repairCost", level.repairCost());
                levels.add(one);
            }
            view.put("decayActions", def.decayActions());
            view.put("familyMultiplier", def.familyMultiplier());
        }
        view.put("levels", levels);
        view.put("charmItem", CHARM_ITEM);
        view.put("repairItem", REPAIR_ITEM);
        view.put("ascendCoins", HomesteadConst.ASCEND_COINS);
        view.put("ascendItem", HomesteadConst.ASCEND_ITEM);
        view.put("ascendQty", HomesteadConst.ASCEND_QTY);
        view.put("ascendMaterials", HomesteadConst.ASCEND_MATERIALS);
        return view;
    }

    /**
     * 洗练与加冕的花费口径(唯一一份):前端只按此渲染按钮上的花费,
     * 服务端真正扣费仍读 HomesteadConst,不读前端传值。
     */
    private Map<String, Object> costView() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("refineItem", HomesteadConst.REFINE_ITEM);
        view.put("refineQty", HomesteadConst.REFINE_QTY);
        view.put("refinePowerMinBp", HomesteadConst.REFINE_POWER_MIN_BP);
        view.put("refinePowerMaxBp", HomesteadConst.REFINE_POWER_MAX_BP);
        view.put("crownToolItem", HomesteadConst.CROWN_TOOL_ITEM);
        view.put("crownToolQty", HomesteadConst.CROWN_TOOL_QTY);
        view.put("crownToolCoins", HomesteadConst.CROWN_TOOL_COINS);
        view.put("crownToolSpeedBp", HomesteadConst.CROWN_TOOL_SPEED_BP);
        view.put("crownSetItem", HomesteadConst.CROWN_SET_ITEM);
        view.put("crownSetQty", HomesteadConst.CROWN_SET_QTY);
        view.put("crownSetCoins", HomesteadConst.CROWN_SET_COINS);
        view.put("crownSetPieces", HomesteadConst.CROWN_SET_PIECES);
        view.put("crownWearFactor", HomesteadConst.CROWN_WEAR_FACTOR);
        return view;
    }

    private Map<String, Object> lootView(ExpeditionDef.Loot loot) {        Map<String, Object> view = new LinkedHashMap<>();
        view.put("item", loot.item());
        view.put("qty", loot.qty());
        view.put("weight", loot.weight());
        view.put("gear", loot.gear());
        view.put("qualityFloor", loot.qualityFloor());
        return view;
    }

    private List<Long> loadoutPrices() {
        List<Long> prices = new ArrayList<>();
        for (int index = 1; index <= HomesteadConst.MAX_LOADOUTS; index++) {
            prices.add(HomesteadConst.loadoutPrice(index));
        }
        return prices;
    }

    private List<Map<String, Object>> effectViews(List<?> effects) {
        List<Map<String, Object>> out = new ArrayList<>(effects.size());
        for (Object raw : effects) {
            Map<String, Object> view = new LinkedHashMap<>();
            if (raw instanceof ToolDef.ToolEffect effect) {
                view.put("kind", effect.kind());
                view.put("target", "ACTION");
                view.put("bp", effect.bp());
                // 工具效果按「从第几阶起算」叠加(与 HomesteadBonus 同口径),前端预估要用
                view.put("minTier", effect.minTier());
                view.put("hours", 0);
            } else if (raw instanceof EquipmentDef.EffectDef effect) {
                view.put("kind", effect.kind());
                view.put("target", effect.target());
                view.put("bp", effect.bp());
                view.put("hours", effect.hours());
            } else if (raw instanceof BuildingDef.EffectDef effect) {
                view.put("kind", effect.kind());
                view.put("target", effect.target());
                view.put("bp", effect.bp());
                view.put("hours", effect.hours());
            } else if (raw instanceof GemDef.EffectDef effect) {
                view.put("kind", effect.kind());
                view.put("target", effect.target());
                view.put("bp", effect.bp());
                view.put("hours", 0);
            }
            out.add(view);
        }
        return out;
    }

    private Map<String, Object> stepView(EquipmentDef.EquipmentStep step) {
        if (step == null) {
            return null;
        }
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("coins", step.coins());
        view.put("materials", amountViews(step.materials()));
        return view;
    }

    private List<Map<String, Object>> currentIngredientViews(List<ActionDef.ItemAmount> amounts) {
        var current = amounts.stream().map(content.crafting()::replacementIngredient).toList();
        var views = amountViews(current);
        for (int i = 0; i < amounts.size(); i++) {
            var original = amounts.get(i);
            if (!original.item().equals(current.get(i).item())) {
                views.get(i).put("legacyItem", original.item());
                views.get(i).put("legacyQty", original.qty());
            }
        }
        return views;
    }

    private List<Map<String, Object>> amountViews(List<ActionDef.ItemAmount> amounts) {
        List<Map<String, Object>> out = new ArrayList<>(amounts.size());
        for (ActionDef.ItemAmount amount : amounts) {
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("item", amount.item());
            view.put("qty", amount.qty());
            if (amount.ranged()) view.put("qtyMax", amount.maxQty());
            out.add(view);
        }
        return out;
    }

    // ------------------------------------------------------------------ 装备与预设

    /** 按实例 id 取自己名下的装备;别人的 / 不存在的统一当「没有这件装备」 */
    private HomesteadGear requireGear(Profile profile, Long gearId) {
        if (pending(profile, "ASCEND", String.valueOf(gearId))) throw new BizException(ResultCode.BAD_REQUEST, "这件装备正在升品");
        if (gearReservedForMerge(profile, gearId)) throw new BizException(ResultCode.BAD_REQUEST, "这件装备已为合并预留");
        HomesteadGear row = gearById(profile, gearId);
        if (row == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "没有这件装备");
        }
        return row;
    }

    /** 队列等待期间装备可能已另作他用，实际消耗前也要检查。 */
    private boolean gearReserved(Profile profile, Long id) {
        return pending(profile, "ASCEND", String.valueOf(id)) || gearReservedForMerge(profile, id);
    }

    private boolean gearReservedForMerge(Profile profile, Long id) {
        if (id == null) return false;
        if (profile.serviceSlot != null && isMergeInput(profile.serviceSlot.job(), id)) return true;
        return profile.queue.stream().anyMatch(queued -> queued.isService() && isMergeInput(queued.service(), id));
    }

    private boolean isMergeInput(ServiceJob job, Long id) {
        return job != null && job.extra() != null && job.extra().get("mergeIds") instanceof List<?> ids
                && ids.stream().anyMatch(value -> asLong(value) == id);
    }

    private record ExpeditionDeparture(Map<String, Integer> levels, List<HomesteadBonus.WornGear> worn,
                                       HomesteadProductionCatalog.FieldSupply supply) {}

    private EquipmentDef requireGearDef(HomesteadGear row) {
        EquipmentDef def = content.gear(row.getGearCode());
        if (def == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "这件装备已经不在图鉴里了");
        }
        return def;
    }

    private static void putWeaponRoute(Map<String, Object> view, EquipmentDef def) {
        view.put("twoHanded", HomesteadHands.twoHanded(def));
        if (def.attackType() != null) {
            view.put("baseIntervalMs", HomesteadDuel.baseIntervalMs(def.attackType()));
            view.put("basicPercent", def.attackType().damagePercent);
        }
        if (HomesteadArsenal.branch(def) != null) {
            view.put("branch", HomesteadArsenal.branch(def));
            view.put("encounterBonus", HomesteadEncounter.weaponBonus(HomesteadArsenal.branch(def)));
            view.put("previousGear", HomesteadArsenal.previous(def));
        }
    }

    /** 旧式图样自四阶起消耗上一档同部位装备。分支另有自愿指定的前件。 */
    private int feedTier(EquipmentDef def) {
        if (def == null || !def.craftable()) {
            return 0;
        }
        int tier = HomesteadTier.of(def.requireLevel());
        return tier >= FEED_MIN_TIER ? tier - 1 : 0;
    }

    private String feedRuleText(EquipmentDef def) {
        if (HomesteadArsenal.branch(def) != null) return "请选择未穿戴、未锁定、无词缀且不在配装中的上一级装备";
        return "造这件装备要拿一件 T" + feedTier(def) + " 的同部位打造装当传承料(未锁定、没穿在身上、没词缀)";
    }

    /** 分支只允许沿图鉴的前件传承，可以跨档，但不得动用已保存的配装。 */
    private boolean feedEligible(Profile profile, EquipmentDef def, HomesteadGear row) {
        int want = feedTier(def);
        if (row == null || nzInt(row.getLocked()) > 0 || gearReserved(profile, row.getId())) {
            return false;
        }
        if (row.getAffixes() != null && !row.getAffixes().isBlank()) {
            return false;
        }
        EquipmentDef src = content.gear(row.getGearCode());
        if (src == null || !src.craftable() || !def.slot().equals(src.slot())) {
            return false;
        }
        if (HomesteadArsenal.branch(def) != null) {
            return src.code().equals(HomesteadArsenal.previous(def)) && wornSlotOf(profile, row.getId()) == null
                    && !mergeLoadoutIds(profile).contains(row.getId());
        }
        if (want <= 0 || HomesteadTier.of(src.requireLevel()) != want) {
            return false;
        }
        return wornSlotOf(profile, row.getId()) == null;
    }

    /** 可喂件按「强化最低 → id 最小」排,默认先吃没强过的那件,别把强满的当柴烧 */
    private List<HomesteadGear> feedPool(Profile profile, EquipmentDef def) {
        List<HomesteadGear> rows = new ArrayList<>();
        for (HomesteadGear row : profile.gear) {
            if (feedEligible(profile, def, row)) {
                rows.add(row);
            }
        }
        rows.sort(Comparator.comparingInt((HomesteadGear row) -> nzInt(row.getEnhance()))
                .thenComparing(HomesteadGear::getId, Comparator.nullsLast(Long::compareTo)));
        return rows;
    }

    /** 传承取件:先按玩家指定顺序(已被喂掉/状态变了的跳过),再从池子里自动挑;没有就 null */
    private HomesteadGear pickFeed(Profile profile, EquipmentDef def, ServiceJob job) {
        boolean branch = HomesteadArsenal.branch(def) != null;
        if (!branch && feedTier(def) <= 0) return null;
        Object raw = job.extra() == null ? null : job.extra().get("feedIds");
        if (raw instanceof List<?> list) {
            for (Object one : list) {
                HomesteadGear row = gearById(profile, asLong(one));
                if (feedEligible(profile, def, row)) {
                    return row;
                }
            }
            if (jobCraftSpec(job) != null) return null;
        }
        if (branch) return null;
        List<HomesteadGear> pool = feedPool(profile, def);
        return pool.isEmpty() ? null : pool.getFirst();
    }

    /** 传承继承的品质:只保底不降级(打造产物本来是普通品质) */
    private String inheritedQuality(HomesteadGear feed) {
        String quality = qualityOf(feed);
        return rarityIndex(content.rarities(), quality) > rarityIndex(content.rarities(), HomesteadConst.QUALITY_COMMON)
                ? quality : HomesteadConst.QUALITY_COMMON;
    }

    private HomesteadGear insertGear(Profile profile, Long userId, HomesteadLoot.Instance inst) {
        HomesteadGear fresh = new HomesteadGear();
        fresh.setUserId(userId);
        fresh.setGearCode(inst.code());
        fresh.setQuality(inst.quality() == null ? HomesteadConst.QUALITY_COMMON : inst.quality());
        fresh.setAffixes(inst.affixes() == null ? "" : inst.affixes());
        fresh.setEnhance(0);
        fresh.setLocked(0);
        fresh.setRerollSeq(0);
        gearMapper.insert(fresh);
        profile.gear.add(fresh);
        return fresh;
    }

    /** 写穿戴格:gearId 为空即脱下(必须用 set 显式写 NULL,MP 默认会跳过 null) */
    private void setWear(Profile profile, Long userId, String slot, Long gearId) {
        setWear(profile, userId, slot, gearId, null);
    }

    /**
     * 写穿戴格:gearId 与 toolCode 互斥(同一格只能放一件武器或一件工具);
     * 两个都空即脱下(必须用 set 显式写 NULL,MP 默认会跳过 null)。
     */
    private void setWear(Profile profile, Long userId, String slot, Long gearId, String toolCode) {
        HomesteadWear row = wearRow(profile, slot);
        if (gearId != null) {
            // 同一件实例只能穿一格:先从别的格子脱下
            for (HomesteadWear other : profile.wear) {
                if (other != row && gearId.equals(other.getGearId())) {
                    other.setGearId(null);
                    wearMapper.update(null, new LambdaUpdateWrapper<HomesteadWear>()
                            .eq(HomesteadWear::getUserId, userId)
                            .eq(HomesteadWear::getSlotCode, other.getSlotCode())
                            .set(HomesteadWear::getGearId, null));
                }
            }
        }
        String tool = toolCode == null || toolCode.isBlank() ? null : toolCode;
        if (row == null) {
            HomesteadWear fresh = new HomesteadWear();
            fresh.setUserId(userId);
            fresh.setSlotCode(slot);
            fresh.setGearId(gearId);
            fresh.setToolCode(tool);
            wearMapper.insert(fresh);
            profile.wear.add(fresh);
        } else {
            if (java.util.Objects.equals(row.getGearId(), gearId) && java.util.Objects.equals(row.getToolCode(), tool)) return;
            row.setGearId(gearId);
            row.setToolCode(tool);
            wearMapper.update(null, new LambdaUpdateWrapper<HomesteadWear>()
                    .eq(HomesteadWear::getUserId, userId)
                    .eq(HomesteadWear::getSlotCode, slot)
                    .set(HomesteadWear::getGearId, gearId)
                    .set(HomesteadWear::getToolCode, tool));
        }
    }

    private String familyOf(String slot) {
        String family = HomesteadConst.SLOT_FAMILY.get(slot);
        return family == null ? slot : family;
    }

    /** 没指定格子时:优先空着的那一格,都满就换掉同家族的第一格(戒指两格走同一条规则,行囊袋位/任务格同理) */
    private String freeSlotOf(Profile profile, String family) {
        String fallback = null;
        List<String> slots = new ArrayList<>(HomesteadConst.GEAR_SLOTS);
        slots.addAll(HomesteadConst.CARRY_SLOTS);
        slots.addAll(HomesteadConst.TASK_SLOTS);
        for (String slot : slots) {
            if (!family.equals(familyOf(slot))) {
                continue;
            }
            HomesteadWear row = wearRow(profile, slot);
            if (row != null && row.getGearId() == null) {
                return slot;
            }
            if (fallback == null) {
                fallback = slot;
            }
        }
        return fallback == null ? HomesteadConst.GEAR_SLOTS.get(0) : fallback;
    }

    private String wornSlotOf(Profile profile, Long gearId) {
        if (gearId == null) {
            return null;
        }
        for (HomesteadWear row : profile.wear) {
            if (gearId.equals(row.getGearId())) {
                return row.getSlotCode();
            }
        }
        return null;
    }

    /** 一键最优的打分:战力为主,追求项(速度/经验/稀有/多收)按 3 倍权重 */
    private void chooseWeapons(List<HomesteadGear> candidates, String focus, Map<String, Long> chosen) {
        record Option(Long id, long score, boolean twoHanded) {}
        List<Option> options = new ArrayList<>();
        for (HomesteadGear row : candidates) {
            EquipmentDef def = content.gear(row.getGearCode());
            if (HomesteadHands.MAIN.equals(def.slot())) {
                options.add(new Option(row.getId(), autoScore(row, focus), HomesteadHands.twoHanded(def)));
            }
        }
        if (options.isEmpty()) return;
        options.sort(Comparator.comparingLong(Option::score).reversed());
        var twoHanded = options.stream().filter(Option::twoHanded).findFirst().orElse(null);
        var pair = options.stream().filter(weapon -> !weapon.twoHanded()).limit(2).toList();
        long pairScore = pair.stream().mapToLong(Option::score).sum();
        if (twoHanded != null && (pair.isEmpty() || twoHanded.score() > pairScore)) {
            chosen.put(HomesteadHands.MAIN, twoHanded.id());
            chosen.put(HomesteadHands.OFF, null);
        } else {
            chosen.put(HomesteadHands.MAIN, pair.getFirst().id());
            chosen.put(HomesteadHands.OFF, pair.size() > 1 ? pair.get(1).id() : null);
        }
    }

    private long autoScore(HomesteadGear row, String focus) {
        var piece = worn(row);
        long score = (long) HomesteadBonus.powerOf(content, List.of(piece)) * 10L;
        for (EquipmentDef.EffectDef effect : HomesteadBonus.instanceEffects(content, piece)) {
            if (focus.equals(effect.kind())) {
                score += Math.max(0, effect.bp()) * 3L;
            }
        }
        for (HomesteadBonus.Affix affix : piece.affixes()) {
            if (focus.equals(affix.kind())) {
                score += Math.max(0, affix.bp()) * 3L;
            }
        }
        return score;
    }

    /**
     * 当前穿戴 → 预设快照串(WEAPON:T_SMITH,HEAD:RUNE_HELM,RING_A:15;存蓝本编码或工具编码,
     * 同蓝本多件应用时自动挑强化最高的;空着的格子不写)。工具也是装备,只穿工具也算穿戴。
     * 行囊两袋与任务三件同样能穿,一并进快照——不然换套配装会把它们留在身上、换套还原不回来。
     */
    private String payloadOf(Profile profile) {
        StringBuilder sb = new StringBuilder();
        for (String slot : loadoutSlots()) {
            HomesteadWear row = wearRow(profile, slot);
            if (row == null) {
                continue;
            }
            String token = null;
            if (row.getGearId() != null) {
                HomesteadGear gear = gearById(profile, row.getGearId());
                token = gear == null ? null : gear.getGearCode();
            } else {
                token = row.getToolCode();
            }
            if (token == null || token.isBlank()) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append(slot).append(':').append(token);
        }
        if (HomesteadHands.OFF.equals(activeHand(profile))) sb.append(",ACTIVE_OFF");
        return sb.toString();
    }

    /** 配装能存/能还原的全部穿戴格:主线 14 格 + 行囊两袋 + 任务三件 */
    private static List<String> loadoutSlots() {
        List<String> slots = new ArrayList<>(HomesteadConst.GEAR_SLOTS);
        slots.addAll(HomesteadConst.CARRY_SLOTS);
        slots.addAll(HomesteadConst.TASK_SLOTS);
        return slots;
    }

    /** 预设快照串 → 格子 → token(token 是蓝本编码;旧快照里是数字实例 id) */
    private Map<String, String> parsePayload(String raw) {
        Map<String, String> out = new LinkedHashMap<>();
        if (raw == null || raw.isBlank()) {
            return out;
        }
        for (String part : raw.split(",")) {
            int at = part.indexOf(':');
            if (at <= 0) {
                continue;
            }
            String slot = HomesteadHands.slot(part.substring(0, at).trim());
            if (!loadoutSlots().contains(slot)) {
                continue;
            }
            String token = part.substring(at + 1).trim();
            if (!token.isEmpty()) {
                out.put(slot, token);
            }
        }
        return out;
    }

    private HomesteadLoadout findLoadout(Profile profile, int index) {
        for (HomesteadLoadout row : profile.loadouts) {
            if (nzInt(row.getSlotIndex()) == index) {
                return row;
            }
        }
        return null;
    }

    private HomesteadLoadout requireLoadout(Profile profile, int index) {
        HomesteadLoadout row = findLoadout(profile, index);
        if (row == null || row.getPayload() == null || row.getPayload().isBlank()) {
            throw new BizException(ResultCode.BAD_REQUEST, "没有这套配装");
        }
        return row;
    }

    /** 开箱 / 换物:宝箱按材料次数抽物品、按装备次数抽掉落专属蓝本(品质有下限),另有低概率技能书 */
    private void openShop(Profile profile, ExpeditionDef.Shop shop, long seqBase,
                          Map<String, Long> items, List<HomesteadLoot.Instance> drops) {
        Long userId = profile.player.getUserId();
        if (!shop.chest()) {
            if (shop.item() != null) {
                items.merge(shop.item(), (long) shop.qty(), Long::sum);
            }
            return;
        }
        String salt = "SHOP:" + shop.code();
        for (int i = 0; i < shop.materials(); i++) {
            long seq = seqBase * 64 + i;
            ExpeditionDef.Loot loot = com.ihomy.homestead.core.HomesteadExpedition.pick(
                    shop.pool(), HomesteadLoot.base(userId, salt + ":item", seq));
            if (loot == null || loot.gear() || loot.item() == null) {
                continue;
            }
            items.merge(loot.item(), (long) loot.qty(), Long::sum);
        }
        if (shop.bookPpm() > 0)
            dropBooks(profile, shop.code(), HomesteadLoot.base(userId, salt + ":book", seqBase), shop.bookPpm(), items, true);
        List<EquipmentDef> pool = content.dropGear();
        if (pool.isEmpty()) {
            return;
        }
        for (int i = 0; i < shop.gearRolls(); i++) {
            long seq = seqBase * 64 + shop.materials() + i;
            long roll = HomesteadLoot.base(userId, salt + ":gear", seq);
            if (!HomesteadFinds.hit(roll, HomesteadFinds.SPECIAL)) continue;
            EquipmentDef pick = pool.get((int) Long.remainderUnsigned(HomesteadEngine.mix64(roll), pool.size()));
            HomesteadLoot.Instance inst = HomesteadLoot.roll(content, pick.code(), userId,
                    salt + ":inst", seq, shop.gearQualityFloor());
            if (inst != null) {
                drops.add(inst);
            }
        }
    }

    // ------------------------------------------------------------------ 小工具

    /** 动作解锁:技能等级 + (工坊动作)对应场地等级 */
    private void requireActionUnlocked(Profile profile, ActionDef action) {
        HomesteadSkill skill = skillOf(profile, action.skill());
        if (skill.getLevel() < action.level()) {
            throw new BizException(ResultCode.BAD_REQUEST,
                    "这个动作要 " + action.level() + " 级才能做");
        }
        if (action.needsBuilding()) {
            int level = buildingLevel(profile, action.requireBuilding());
            if (level < action.requireBuildingLevel()) {
                BuildingDef building = content.building(action.requireBuilding());
                String name = building == null ? "对应场地" : building.name();
                throw new BizException(ResultCode.BAD_REQUEST,
                        "要先把" + name + "升到 " + action.requireBuildingLevel() + " 级");
            }
        }
    }

    private void requireSkillLevel(Profile profile, String skillCode, int level, String what) {
        if (level <= 1) {
            return;
        }
        if (skillOf(profile, skillCode).getLevel() < level) {
            throw new BizException(ResultCode.BAD_REQUEST, what + "要 " + level + " 级");
        }
    }

    /** 校验铜板与材料够不够,返回材料总需求(同物品合并) */
    private Map<String, Long> checkCost(Profile profile, long coins, List<ActionDef.ItemAmount> materials) {
        if (nz(profile.player.getCoins()) < coins) {
            throw new BizException(ResultCode.BAD_REQUEST, "铜板不够");
        }
        Map<String, Long> need = new HashMap<>();
        Map<String, Long> stock = qtyMap(profile.items);
        for (ActionDef.ItemAmount material : materials) {
            long required = need.merge(material.item(), material.qty(), Long::sum);
            if (stock.getOrDefault(material.item(), 0L) < required) {
                throw new BizException(ResultCode.BAD_REQUEST, "材料不够");
            }
        }
        return need;
    }

    private String skillKind(String skillCode) {
        SkillDef def = content.skill(skillCode);
        return def == null || def.kind() == null ? "ALL" : def.kind();
    }

    /**
     * 动作的加成类别:怪物/战斗动作不绑生活技能(skill 为空),要按 COMBAT 归类,
     * 否则 target=COMBAT 的 buff(战斗饮品)与装备在战斗里永远匹配不上。
     */
    private String skillKind(ActionDef action) {
        if (action == null) return "ALL";
        return action.battle() == null ? skillKind(action.skill()) : SkillDef.KIND_COMBAT;
    }

    /** 写操作幂等:同一 opId 只生效一次;Redis 异常时放行(可用性优先于去重) */
    private boolean allowOp(Long userId, String opId) {
        if (opId == null || opId.isBlank()) {
            return true;
        }
        String key = operationKey(userId, opId);
        try {
            Boolean first = redis.opsForValue().setIfAbsent(key, "1", OP_TTL);
            if (Boolean.TRUE.equals(first) && TransactionSynchronizationManager.isSynchronizationActive()) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCompletion(int status) {
                        if (status == STATUS_ROLLED_BACK) {
                            try {
                                redis.delete(key);
                            } catch (Exception e) {
                                log.warn("[homestead] 无法清理未生效的请求标识,userId={}", userId, e);
                            }
                        }
                    }
                });
            }
            return !Boolean.FALSE.equals(first);
        } catch (Exception e) {
            log.warn("[homestead] 幂等键写入失败,按未重放处理,userId={}, err={}", userId, e.getMessage());
            return true;
        }
    }

    private static String operationKey(long userId, String opId) {
        return OP_KEY_PREFIX + userId + ":" + opId.trim();
    }

    private HomesteadSkill skillOf(Profile profile, String skillCode) {
        skillCode = HomesteadTrade.sharedServiceSkill(skillCode);
        for (HomesteadSkill skill : profile.skills) {
            if (skillCode != null && skillCode.equals(skill.getSkillCode())) {
                return skill;
            }
        }
        // ensureRows 已补齐,走到这里说明内容表被运行时改动,按 1 级兜底而不是抛错
        HomesteadSkill fallback = new HomesteadSkill();
        fallback.setUserId(profile.player.getUserId());
        fallback.setSkillCode(skillCode);
        fallback.setLevel(1);
        fallback.setXp(0L);
        profile.skills.add(fallback);
        return fallback;
    }

    /**
     * 技能解锁门槛:近战/远程/道法看各自那一维;防御看气;通用看三门武器流派里最高的一维;
     * 被动看七维中最高的一项。地图只决定打什么怪、掉什么,不再参与技能解锁。
     */
    private static int skillGate(Profile profile, BattleSkillDef def) {
        var professions = profile.professions;
        return switch (def.school()) {
            case BattleSkillDef.SCHOOL_MELEE, BattleSkillDef.SCHOOL_RANGED, BattleSkillDef.SCHOOL_MAGIC ->
                    professions.levelOf(def.school());
            case BattleSkillDef.SCHOOL_DEFENSE -> professions.levelOf("QI");
            case BattleSkillDef.SCHOOL_PASSIVE -> HomesteadProfessions.CODES.stream().mapToInt(professions::levelOf).max().orElse(1);
            default -> HomesteadCombatBook.SCHOOLS.stream().mapToInt(professions::levelOf).max().orElse(1);
        };
    }

    private static String skillGateLabel(BattleSkillDef def) {
        return switch (def.school()) {
            case BattleSkillDef.SCHOOL_MELEE -> "近战";
            case BattleSkillDef.SCHOOL_RANGED -> "远程";
            case BattleSkillDef.SCHOOL_MAGIC -> "道法";
            case BattleSkillDef.SCHOOL_DEFENSE -> "气";
            case BattleSkillDef.SCHOOL_PASSIVE -> "七维中任一项";
            default -> "三门武器流派";
        };
    }

    private int toolTier(Profile profile, ActionDef action) {
        ToolDef def = content.toolForAction(action);
        return def == null ? 0 : toolTier(profile, def.code());
    }

    private int toolEnhance(Profile profile, ActionDef action) {
        ToolDef def = action == null ? null : content.toolForAction(action);
        return def == null ? 0 : toolEnhance(profile, def.code());
    }

    private int toolTier(Profile profile, String toolCode) {
        HomesteadTool row = toolRow(profile, toolCode);
        return row == null ? 0 : nzInt(row.getTier());
    }

    private int toolEnhance(Profile profile, String toolCode) {
        HomesteadTool row = toolRow(profile, toolCode);
        return row == null ? 0 : nzInt(row.getEnhance());
    }

    private HomesteadTool toolRow(Profile profile, String toolCode) {
        for (HomesteadTool tool : profile.tools) {
            if (toolCode != null && toolCode.equals(tool.getToolCode())) {
                return tool;
            }
        }
        return null;
    }

    private HomesteadGear gearById(Profile profile, Long gearId) {
        if (gearId == null) {
            return null;
        }
        for (HomesteadGear row : profile.gear) {
            if (gearId.equals(row.getId())) {
                return row;
            }
        }
        return null;
    }

    private HomesteadWear wearRow(Profile profile, String slotCode) {
        for (HomesteadWear row : profile.wear) {
            if (slotCode != null && slotCode.equals(row.getSlotCode())) {
                return row;
            }
        }
        return null;
    }

    private HomesteadBuilding buildingRow(Profile profile, String buildingCode) {
        for (HomesteadBuilding row : profile.buildings) {
            if (buildingCode != null && buildingCode.equals(row.getBuildingCode())) {
                return row;
            }
        }
        return null;
    }

    private int buildingLevel(Profile profile, String buildingCode) {
        HomesteadBuilding row = buildingRow(profile, buildingCode);
        return row == null ? 0 : nzInt(row.getLevel());
    }

    private HomesteadBuff activeBuffOf(Profile profile, String itemCode, long nowMs) {
        for (HomesteadBuff buff : profile.buffs) {
            if (itemCode.equals(buff.getItemCode()) && buff.getExpireAt() != null
                    && toMillis(buff.getExpireAt()) > nowMs) {
                return buff;
            }
        }
        return null;
    }

    private HomesteadItem itemRow(Profile profile, String itemCode) {
        for (HomesteadItem item : profile.items) {
            if (itemCode != null && itemCode.equals(item.getItemCode())) {
                return item;
            }
        }
        return null;
    }

    private Map<String, Long> qtyMap(List<HomesteadItem> items) {
        Map<String, Long> out = new HashMap<>();
        for (HomesteadItem item : items) {
            if (nz(item.getQty()) > 0) {
                out.put(item.getItemCode(), item.getQty());
            }
        }
        return out;
    }

    private Map<String, Integer> levelMap(List<HomesteadSkill> skills) {
        Map<String, Integer> out = new HashMap<>();
        for (HomesteadSkill skill : skills) {
            if (skill.getSkillCode() != null) {
                out.put(skill.getSkillCode(), nzInt(skill.getLevel()));
            }
        }
        return out;
    }

    /** 探险事件可能挂七维码(战斗类事件),判定时把七维等级并进技能等级表 */
    private Map<String, Integer> expeditionLevels(Profile profile) {
        Map<String, Integer> out = levelMap(profile.skills);
        out.put("SALVAGE", skillOf(profile, HomesteadTrade.ENHANCE).getLevel());
        for (String code : HomesteadProfessions.CODES) {
            out.put(code, profile.professions.levelOf(code));
        }
        return out;
    }

    private Map<Long, Map<String, Integer>> groupLevels(List<HomesteadSkill> skills) {
        Map<Long, Map<String, Integer>> out = new HashMap<>();
        for (HomesteadSkill skill : skills) {
            out.computeIfAbsent(skill.getUserId(), k -> new HashMap<>())
                    .put(skill.getSkillCode(), skill.getLevel());
        }
        return out;
    }

    private Map<Long, Map<String, Long>> groupQty(List<HomesteadItem> items) {
        Map<Long, Map<String, Long>> out = new HashMap<>();
        for (HomesteadItem item : items) {
            if (nz(item.getQty()) <= 0) {
                continue;
            }
            out.computeIfAbsent(item.getUserId(), k -> new HashMap<>())
                    .put(item.getItemCode(), item.getQty());
        }
        return out;
    }

    private static long nz(Long value) {
        return value == null ? 0L : value;
    }

    private static int nzInt(Integer value) {
        return value == null ? 0 : value;
    }

    private static long asLong(Object value) {
        return value instanceof Number number ? number.longValue() : 0L;
    }

    private static long clampCoins(long coins) {
        return Math.max(0L, Math.min(HomesteadConst.MAX_COINS, coins));
    }

    private static long clampPoints(long points) {
        return Math.max(0L, Math.min(MAX_EXPLORE_POINTS, points));
    }

    private static long toMillis(LocalDateTime time) {
        return time == null ? 0L : time.atZone(ZONE).toInstant().toEpochMilli();
    }

    private static LocalDateTime fromMillis(long millis) {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), ZONE);
    }

    private static LocalDateTime now() {
        return LocalDateTime.now(ZONE);
    }
}
