package com.ihomy.garden.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ihomy.common.BizException;
import com.ihomy.common.ResultCode;
import com.ihomy.garden.GardenConst;
import com.ihomy.garden.content.CropDef;
import com.ihomy.garden.content.FacilityDef;
import com.ihomy.garden.content.GardenContent;
import com.ihomy.garden.content.VenueDef;
import com.ihomy.garden.core.GardenGrowth;
import com.ihomy.garden.core.GardenIntercrop;
import com.ihomy.garden.core.GardenSeason;
import com.ihomy.garden.core.GardenSolarEvents;
import com.ihomy.garden.core.GardenVariant;
import com.ihomy.garden.core.GardenWeatherEvents;
import com.ihomy.garden.core.Ulid;
import com.ihomy.garden.dto.BatchCareRequest;
import com.ihomy.garden.dto.BatchSowRequest;
import com.ihomy.garden.dto.PlotActionVO;
import com.ihomy.garden.dto.SowRequest;
import com.ihomy.garden.entity.GardenLog;
import com.ihomy.garden.entity.GardenMember;
import com.ihomy.garden.entity.GardenPlot;
import com.ihomy.garden.entity.GardenWallet;
import com.ihomy.garden.entity.GardenWorld;
import com.ihomy.garden.mapper.GardenCodexMapper;
import com.ihomy.garden.mapper.GardenInventoryMapper;
import com.ihomy.garden.mapper.GardenMemberMapper;
import com.ihomy.garden.mapper.GardenPlotMapper;
import com.ihomy.garden.mapper.GardenStatMapper;
import com.ihomy.garden.mapper.GardenWalletMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAspectSupport;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 地块写动作:备盆 / 播种 / 浇水 / 晒太阳 / 施肥 / 收获(FR-04/04a/07/08/12)。
 * 统一纪律(架构分册 §17.1):① 归属是统一前置(共享放行、本人放行、其余 403);
 * ② 所有扣减与状态变更都是条件 UPDATE + 0 行即失败,不用「先查后写」;
 * ③ 收获与入仓同事务;④ 全部写动作先占 op_id 再结算({@link GardenOpLedger})。
 *
 * <p>批量动作(一畦齐播 / 巡园)逐盆落 savepoint:单盆失败只回滚该盆,
 * 不会出现「盆种下去了、扣费抛错却被上层接住、整批照提交」的白种地,也不会让一盆失败拖累其余。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GardenPlotService {

    private final GardenWorldService worldService;
    private final GardenContent content;
    private final GardenGrowthService growth;
    private final GardenToolService tools;
    private final GardenBuffService buffs;
    private final GardenCodexService codex;
    private final GardenPlotMapper plotMapper;
    private final GardenInventoryMapper inventoryMapper;
    private final GardenWalletMapper walletMapper;
    private final GardenStatMapper statMapper;
    private final GardenCodexMapper codexMapper;
    private final GardenMemberMapper memberMapper;
    private final GardenPlotAssembler assembler;
    private final GardenOpLedger ledger;

    /** 播种(FR-04):校归属 → 场域/阶段 → 占坑(条件 UPDATE)→ 扣 1 包种子(包优先、无包扣币) */
    @Transactional
    public PlotActionVO sow(Long familyId, Long userId, SowRequest req, String opIdIn) {
        GardenMember me = worldService.requireMember(familyId, userId);
        // 顺带引导世界:世界/成员/地块缺行都补齐(按世界阶段;测试夹具 settings.stage 可为后院等共享场域补行)
        GardenWorld world = worldService.ensureWorld(familyId);
        int stage = worldService.stageOf(world);
        if (req == null || req.getVenue() == null || req.getSlotNo() == null || req.getCropCode() == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "要种哪块地、种什么,得说清楚");
        }
        CropDef crop = content.crop(req.getCropCode());
        if (crop == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "还不认识这种作物");
        }
        if (crop.unlockStage() > stage) {
            throw new BizException(ResultCode.FORBIDDEN, "这一阶还没解锁,先看看当期的任务");
        }
        VenueDef venue = content.venue(req.getVenue());
        if (venue == null) {
            throw new BizException(ResultCode.NOT_FOUND, "没有这个场域");
        }
        VenueDef.SlotDef slot = venue.slots().stream()
                .filter(s -> s.slotNo() == req.getSlotNo()).findFirst().orElse(null);
        if (slot == null) {
            throw new BizException(ResultCode.NOT_FOUND, "这一格不存在");
        }
        if (slot.unlockStage() > stage) {
            throw new BizException(ResultCode.NOT_FOUND, "这一格还没解锁");
        }
        String ownerUid = GardenConst.isPersonalVenue(venue.code()) ? me.getPlayerUid() : GardenConst.OWNER_SHARED;
        GardenPlot plot = plotMapper.selectOne(new LambdaQueryWrapper<GardenPlot>()
                .eq(GardenPlot::getFamilyId, familyId)
                .eq(GardenPlot::getOwnerUid, ownerUid)
                .eq(GardenPlot::getVenue, venue.code())
                .eq(GardenPlot::getSlotNo, req.getSlotNo()));
        if (plot == null) {
            throw new BizException(ResultCode.NOT_FOUND, "这块地还没开垦出来");
        }
        requireOperable(plot, familyId, me);
        // 需设施作物(玩法稿 §14.4):攀援要支架、耐旱要遮阳棚——缺设施就种不下(硬前置,不是惩罚倍率)
        if (crop.requiresFacility() != null && !crop.requiresFacility().isBlank()
                && !crop.requiresFacility().equals(plot.getFacility())) {
            throw new BizException(ResultCode.CONFLICT,
                    "这块地还没装" + content.facilityName(crop.requiresFacility()) + "," + crop.name() + "种不下");
        }
        // 先占键再结算:同键重放原样回放首次回执,不重复占坑/扣费(契约 §0)
        String opId = Ulid.orNext(opIdIn);
        GardenLog claimed = ledger.claim(familyId, me.getPlayerUid(), opId, "PLANT", plot.getId(),
                crop.code(), trim(req.getMessage()));
        if (claimed != null) {
            return replay(familyId, plot.getId(), me, claimed, "PLANT");
        }

        LocalDateTime now = LocalDateTime.now();
        // 播种时定型三件(§5.3 / §6.1):变体 / 同科连茬 / 相邻修正——此后这一茬不再受邻居变动影响
        GardenVariant.Variant variant = GardenVariant.roll(plot.getId(),
                plot.getHarvestCount() == null ? 0 : plot.getHarvestCount(), crop, content.variants());
        int streak = streakAfterSow(plot, crop.family());
        int neighborBp = GardenIntercrop.evaluate(crop.code(), neighborsOf(plot, familyId),
                content.intercrop(), plot.getFacility()).neighborBp();
        // 占坑:仅空地可种(0 行 = 已有植物,FR-04 ①)
        if (plotMapper.sow(plot.getId(), familyId, crop.code(), now, variant.code(),
                crop.family(), streak, neighborBp) == 0) {
            throw new BizException(ResultCode.CONFLICT, "这块地已经有植物在长了");
        }
        // 付费:有包用包(免费),没包按种子价扣园币(§11:种子不入仓,播种直接扣 1 包种子价)
        final String seedUsed;
        final int coinsSpent;
        if (inventoryMapper.deduct(familyId, GardenConst.seedItemCode(crop.code()), 1) > 0) {
            inventoryMapper.deleteIfZero(familyId, GardenConst.seedItemCode(crop.code()));
            seedUsed = "PACK";
            coinsSpent = 0;
        } else {
            seedUsed = "COINS";
            coinsSpent = crop.seedPrice();
            chargeCoins(familyId, me.getPlayerUid(), coinsSpent);
        }
        LocalDate today = now.toLocalDate();
        statMapper.upsertDeltas(familyId, today, 0, 1, 0, 0, coinsSpent, 0);
        memberMapper.touchActive(familyId, me.getPlayerUid(), today);
        log.info("[garden] sow familyId={} plot={} crop={} seedUsed={} opId={}",
                familyId, plot.getId(), crop.code(), seedUsed, opId);
        PlotActionVO vo = actionVO(familyId, plot.getId(), me, v -> {
            v.setSeedUsed(seedUsed);
            v.setCoinsSpent(coinsSpent);
        });
        Map<String, Object> snap = new LinkedHashMap<>();
        snap.put("seedUsed", seedUsed);
        snap.put("coinsSpent", coinsSpent);
        ledger.complete(familyId, opId, GardenOpLedger.clip(
                "种下了" + crop.name() + (seedUsed.equals("PACK") ? "(用了 1 包种子)" : "(买了 1 包种子)")), snap);
        return vo;
    }

    /**
     * 播种预览(玩法稿 §6.1 的 UI 要求:种之前就看得到「挨着谁、加减多少」)。
     * 只读,不占坑不扣费;口径与 {@link #sow} 完全同一套纯函数,预览说 +8% 落库就是 +8%。
     */
    public Map<String, Object> sowPreview(Long familyId, Long userId, Long plotId, String cropCode) {
        GardenMember me = worldService.requireMember(familyId, userId);
        GardenPlot plot = requirePlot(familyId, plotId);
        requireOperable(plot, familyId, me);
        CropDef crop = cropCode == null || cropCode.isBlank() ? null : content.crop(cropCode);
        if (crop == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "还不认识这种作物");
        }
        List<GardenIntercrop.Neighbor> neighbors = neighborsOf(plot, familyId);
        GardenIntercrop.Result result = GardenIntercrop.evaluate(crop.code(), neighbors,
                content.intercrop(), plot.getFacility());
        int streak = streakAfterSow(plot, crop.family());
        int continuousBp = GardenGrowth.continuousCropBp(streak);

        List<Map<String, Object>> effects = new ArrayList<>();
        for (GardenIntercrop.Effect e : result.effects()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("code", e.code());
            row.put("label", e.label());
            row.put("bp", e.bp());
            effects.add(row);
        }
        List<String> neighborCodes = new ArrayList<>();
        for (GardenIntercrop.Neighbor n : neighbors) {
            neighborCodes.add(n.cropCode());
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("plotId", plot.getId());
        out.put("venue", plot.getVenue());
        out.put("slotNo", plot.getSlotNo());
        out.put("occupied", plot.getCropCode() != null);
        out.put("cropCode", crop.code());
        out.put("cropName", crop.name());
        out.put("family", crop.family());
        out.put("familyName", content.familyName(crop.family()));
        out.put("prevFamily", plot.getPrevFamily());
        out.put("prevFamilyName", content.familyName(plot.getPrevFamily()));
        out.put("familyStreak", streak);
        out.put("continuousBp", continuousBp);
        out.put("neighborBp", result.neighborBp());
        out.put("neighborDelta", result.bp());
        out.put("rawNeighborBp", result.rawBp());
        out.put("clampMinBp", content.intercrop() == null ? -20 : content.intercrop().clampMinBp());
        out.put("clampMaxBp", content.intercrop() == null ? 15 : content.intercrop().clampMaxBp());
        out.put("neighbors", neighborCodes);
        out.put("effects", effects);
        out.put("requiresFacility", crop.requiresFacility());
        out.put("facilityOk", crop.requiresFacility() == null || crop.requiresFacility().isBlank()
                || crop.requiresFacility().equals(plot.getFacility()));
        return out;
    }

    /**
     * 播种后这一茬的同科连茬次数:与本格上一茬同科 → +1,换科 / 首次播种 → 0(玩法稿 §6.1)。
     * prev_family 在播种时被改写为本茬科属,收获不清空,所以它永远是「上一茬种的是什么科」。
     */
    public static int streakAfterSow(GardenPlot plot, String family) {
        String prev = plot.getPrevFamily();
        int cur = plot.getFamilyStreak() == null ? 0 : plot.getFamilyStreak();
        if (prev == null || family == null || !prev.equals(family)) {
            return 0;
        }
        return cur + 1;
    }

    /**
     * 本格真正相邻的邻居(玩法稿 §6.1):同家庭 + 同归属 + 同场域 + 在种,
     * 并且同属一个格组、行列曼哈顿距离 = 1。网格来自 venues.json 的 grid
     * (小盆 / 扩建、后院 / 深土区、农场 / 经济垄 / 加垄 各自成组,不会误判成相邻)。
     */
    public List<GardenIntercrop.Neighbor> neighborsOf(GardenPlot plot, Long familyId) {
        VenueDef venue = content.venue(plot.getVenue());
        if (venue == null || plot.getSlotNo() == null || plot.getId() == null) {
            return List.of();
        }
        VenueDef.GridDef mine = venue.gridOf(plot.getSlotNo());
        if (mine == null) {
            return List.of();
        }
        List<GardenIntercrop.Neighbor> out = new ArrayList<>();
        for (GardenPlot nb : plotMapper.neighborCandidates(familyId, plot.getOwnerUid(), plot.getVenue(),
                plot.getId())) {
            if (nb.getSlotNo() == null) {
                continue;
            }
            VenueDef.GridDef g = venue.gridOf(nb.getSlotNo());
            if (g == null || !Objects.equals(g.group(), mine.group())) {
                continue;
            }
            if (Math.abs(g.row() - mine.row()) + Math.abs(g.col() - mine.col()) != 1) {
                continue;
            }
            CropDef c = content.crop(nb.getCropCode());
            out.add(new GardenIntercrop.Neighbor(nb.getCropCode(), c == null ? nb.getCropCode() : c.name()));
        }
        return out;
    }

    /** 备盆(FR-04a):一次性 5 园币,首盆免单;重复调用幂等不重复扣费 */
    @Transactional
    public PlotActionVO prepare(Long familyId, Long userId, Long plotId, String opIdIn) {
        GardenMember me = worldService.requireMember(familyId, userId);
        GardenPlot plot = requirePlot(familyId, plotId);
        requireOperable(plot, familyId, me);
        if (plot.getPrepared() != null && plot.getPrepared() == 1) {
            // 幂等:已备盆直接成功,不重复扣费(也不落幂等流水)
            return actionVO(familyId, plot.getId(), me, vo -> vo.setCoinsSpent(0));
        }
        String opId = Ulid.orNext(opIdIn);
        GardenLog claimed = ledger.claim(familyId, me.getPlayerUid(), opId, "PREPARE", plot.getId(),
                plot.getCropCode(), null);
        if (claimed != null) {
            return replay(familyId, plot.getId(), me, claimed, "PREPARE");
        }
        LocalDateTime now = LocalDateTime.now();
        LocalDate today = now.toLocalDate();
        int cost = growth.prepareCost(familyId);   // 轻锄:5 → 4 → 3 园币(详细设计 §6.4)
        boolean freeFirst = plotMapper.countPrepared(familyId) == 0;
        if (!freeFirst) {
            chargeCoins(familyId, me.getPlayerUid(), cost);
        }
        if (plotMapper.prepare(plot.getId(), familyId) == 0) {
            // 并发:他人刚备好;本事务一律回滚(含已扣的钱)
            throw new BizException(ResultCode.CONFLICT, "这只盆刚备好了");
        }
        if (!freeFirst) {
            statMapper.upsertDeltas(familyId, today, 0, 0, 0, 0, cost, 0);
        }
        memberMapper.touchActive(familyId, me.getPlayerUid(), today);
        PlotActionVO vo = actionVO(familyId, plot.getId(), me, null);
        vo.setCoinsSpent(freeFirst ? 0 : cost);
        Map<String, Object> snap = new LinkedHashMap<>();
        snap.put("coinsSpent", freeFirst ? 0 : cost);
        ledger.complete(familyId, opId, GardenOpLedger.clip(
                freeFirst ? "备好了第一只盆(免单)" : "备好了盆(花了 " + cost + " 园币)"), snap);
        return vo;
    }

    /** 浇水(FR-07):12h 地块冷却(试水 11h/10h),+120 分钟加成;0 行 = 冷却中(带剩余秒数) */
    @Transactional
    public PlotActionVO water(Long familyId, Long userId, Long plotId, String opIdIn) {
        return care(familyId, userId, plotId, "WATER", GardenConst.WATER_BOOST_MINUTES, 0, opIdIn, "浇了水");
    }

    /** 晒太阳(FR-07) */
    @Transactional
    public PlotActionVO sun(Long familyId, Long userId, Long plotId, String opIdIn) {
        return care(familyId, userId, plotId, "SUN", GardenConst.SUN_BOOST_MINUTES, 0, opIdIn, "晒了太阳");
    }

    /**
     * 装设施(玩法稿 §14.4):遮阳棚 / 保温棚 / 支架 / 堆肥箱,一次性买断、装在这块地上,不占仓库。
     * 每地块最多一件(换设施属 P2 拆除);阶段不够 403(还没开放),重复装同一件幂等不扣费(409 只给「换另一件」)。
     * 效果在读取侧解释:遮阳棚压干旱、保温棚压霜冻 + 冬季 ×1.25、堆肥箱施肥打折、支架解除遮荫(P2)。
     */
    @Transactional
    public PlotActionVO installFacility(Long familyId, Long userId, Long plotId, String facilityCode, String opIdIn) {
        GardenMember me = worldService.requireMember(familyId, userId);
        GardenWorld world = worldService.ensureWorld(familyId);
        int stage = worldService.stageOf(world);
        GardenPlot plot = requirePlot(familyId, plotId);
        requireOperable(plot, familyId, me);
        if (facilityCode == null || facilityCode.isBlank()) {
            throw new BizException(ResultCode.BAD_REQUEST, "要装哪件设施,得说清楚");
        }
        FacilityDef def = content.facility(facilityCode);
        if (def == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "还不认识这件设施");
        }
        if (def.unlockStage() > stage) {
            throw new BizException(ResultCode.FORBIDDEN, "这件设施第 " + def.unlockStage() + " 阶才开放");
        }
        if (plot.getFacility() != null) {
            if (plot.getFacility().equals(def.code())) {
                // 幂等:同一件再点一次 → 成功且不重复扣费(不落流水,与备盆同口径)
                return actionVO(familyId, plot.getId(), me, v -> v.setCoinsSpent(0));
            }
            throw new BizException(ResultCode.CONFLICT,
                    "这块地已经装了" + content.facilityName(plot.getFacility()) + ",换设施得先拆(P2)");
        }
        String opId = Ulid.orNext(opIdIn);
        GardenLog claimed = ledger.claim(familyId, me.getPlayerUid(), opId, "FACILITY", plot.getId(),
                def.code(), null);
        if (claimed != null) {
            return replay(familyId, plot.getId(), me, claimed, "FACILITY");
        }
        LocalDateTime now = LocalDateTime.now();
        LocalDate today = now.toLocalDate();
        // 条件 UPDATE 0 行 = 并发被别人装了(整事务回滚,不扣费)
        if (plotMapper.installFacility(plot.getId(), familyId, def.code()) == 0) {
            throw new BizException(ResultCode.CONFLICT, "这块地刚被家人装了设施,刷新看看");
        }
        // 设施建造折价(亚麻布 −25%):与堆肥箱的「施肥折价」共用同一截断口径(只许打折不许加价)
        int facilityBuffBp = buffs.bp(familyId, "FACILITY_BP", null, null);
        int price = GardenGrowth.fertilizeCost(def.price(), facilityBuffBp);
        chargeCoins(familyId, me.getPlayerUid(), price);
        statMapper.upsertDeltas(familyId, today, 0, 0, 0, 0, price, 0);
        memberMapper.touchActive(familyId, me.getPlayerUid(), today);
        log.info("[garden] facility familyId={} plot={} facility={} coins={} buffBp={} opId={}",
                familyId, plot.getId(), def.code(), price, facilityBuffBp, opId);
        int charged = price;
        PlotActionVO vo = actionVO(familyId, plot.getId(), me, v -> v.setCoinsSpent(charged));
        Map<String, Object> snap = new LinkedHashMap<>();
        snap.put("coinsSpent", charged);
        if (facilityBuffBp != 100) {
            snap.put("buffBp", facilityBuffBp);
        }
        ledger.complete(familyId, opId, GardenOpLedger.clip("装好了" + def.name()), snap);
        return vo;
    }

    /** 施肥(FR-08):15 园币,12h 冷却,+360 分钟加成;堆肥箱地块 ×0.6 = 9 园币(§14.4) */
    @Transactional
    public PlotActionVO fertilize(Long familyId, Long userId, Long plotId, String opIdIn) {
        return care(familyId, userId, plotId, "FERTILIZE", GardenConst.FERTILIZE_BOOST_MINUTES,
                GardenConst.FERTILIZE_COST, opIdIn, "施了肥");
    }

    /** 收获(FR-12/14/15/18):锁定地块 + 入仓 + 图鉴 + 入账,同一事务 */
    @Transactional
    public PlotActionVO harvest(Long familyId, Long userId, Long plotId, String opIdIn) {
        GardenMember me = worldService.requireMember(familyId, userId);
        GardenPlot plot = requirePlot(familyId, plotId);
        requireOperable(plot, familyId, me);
        // 先占键:收完再重试时盆已空,若先判「还没种东西」会挡住重放
        String opId = Ulid.orNext(opIdIn);
        GardenLog claimed = ledger.claim(familyId, me.getPlayerUid(), opId, "HARVEST", plot.getId(),
                plot.getCropCode(), null);
        if (claimed != null) {
            PlotActionVO vo = replay(familyId, plot.getId(), me, claimed, "HARVEST");
            vo.setItemCode(claimed.getCropCode());
            return vo;
        }
        if (plot.getCropCode() == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "这块地还没种东西");
        }
        CropDef crop = content.crop(plot.getCropCode());
        if (crop == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "这种作物已下架,联系运维处理");
        }
        LocalDateTime now = LocalDateTime.now();
        LocalDate today = now.toLocalDate();
        String season = GardenSeason.seasonOf(today);
        VenueDef venue = content.venue(plot.getVenue());
        GardenSolarEvents.Schedule events = this.growth.scheduleOf(familyId);
        GardenWeatherEvents.Event weatherEvent = this.growth.weatherEventOf(familyId, plot.getVenue(),
                venue != null && venue.indoor(), plot.getLastWateredAt(), plot.getPlantedAt(), now,
                plot.getFacility());
        FacilityDef fac = content.facility(plot.getFacility());
        int facilityBp = GardenGrowth.facilityGrowthBp(plot.getFacility(), season,
                fac == null ? 100 : fac.winterGrowthBpOr100());
        // 重茬 / 邻作:播种时冻结的两个乘子,收获时与全景取同一口径(否则面板说「可收」而收获说「还没熟」)
        int neighborBp = plot.getNeighborBp() == null ? 100 : plot.getNeighborBp();
        int continuousBp = GardenGrowth.continuousCropBp(
                plot.getFamilyStreak() == null ? 0 : plot.getFamilyStreak());
        // 图鉴三层 × 食谱短效成长增益(§4.3/§14.2):与全景同一处合成,否则面板「可收」而收获「还没熟」
        int codexBp = codex.growthBp(familyId);
        int recipeGrowthBp = buffs.bp(familyId, "GROWTH_BP", plot.getVenue(), crop.use());
        int familyBp = GardenGrowth.combineBp(codexBp, recipeGrowthBp);
        GardenGrowth.GrowthView growth = GardenGrowth.evaluate(
                crop.durationHours(), crop.soilPreference(), crop.soilCompatible(), crop.hardiness(),
                crop.seasons(), crop.seasonMultBp(), crop.offSeasonMultBp(), season, plot.getVenue(),
                venue != null && venue.indoor(),
                plot.getPrepared() != null && plot.getPrepared() == 1, plot.getSoilType(),
                plot.getPlantedAt(), plot.getLastWateredAt(), plot.getCareBoostMinutes(), now, events, weatherEvent,
                // 气温胁迫(§8.1):与全景同口径,否则面板显示「可收」而收获报「还没熟」
                this.growth.tempStressBpOf(familyId, crop.code(),
                        (venue != null && venue.indoor()) || "GREENHOUSE".equals(plot.getVenue())),
                facilityBp, neighborBp, continuousBp, familyBp);
        if (!growth.harvestable()) {
            long remainMin = growth.minutesToHarvest();
            throw new BizException(ResultCode.CONFLICT,
                    "还没成熟,还要长 " + humanDuration(remainMin));
        }
        // 产量:剪刀(§13)× 产量类食谱增益(§14.2)只放大这一茬的果实数,不回头改成长
        int yieldBp = GardenGrowth.combineBp(tools.yieldBp(familyId),
                buffs.bp(familyId, "YIELD_BP", plot.getVenue(), crop.use()));
        int baseYield = GardenGrowth.yieldAmount(crop.yieldMin(), crop.yieldMax(), growth.soilBp());
        int yieldQty = yieldBp == 100 ? baseYield : Math.max(1, (baseYield * yieldBp + 50) / 100);
        // 满仓禁收(FR-13:容量现算,含仓廪技能加成)
        int used = inventoryMapper.sumQty(familyId);
        int cap = GardenConst.WAREHOUSE_BASE + GardenConst.WAREHOUSE_PER_PLOT * plotMapper.countAll(familyId)
                + this.growth.warehouseBonus(familyId);
        if (used + yieldQty > cap) {
            throw new BizException(ResultCode.CONFLICT, "仓库满了,先处理一些收成再摘");
        }
        // 锁定地块(0 行 = 并发重复收获)
        if (plotMapper.harvest(plot.getId(), familyId, crop.code()) == 0) {
            throw new BizException(ResultCode.CONFLICT, "这块地刚被收获过了");
        }
        inventoryMapper.upsertAdd(familyId, crop.code(), GardenConst.ITEM_TYPE_FRUIT, yieldQty);
        int codexRows = codexMapper.upsertHarvest(familyId, crop.code(), now);
        boolean firstCodex = codexRows == 1;
        // 变体层:同一变体只记一次(短码存 garden_codex.variant_codes);老地块 variant 为 NULL 时跳过
        codex.noteVariant(familyId, crop.code(), plot.getVariant());
        codex.invalidate(familyId);
        // 收获入账:错季 ×0.5 后再乘节气卖价事件(立秋/霜降 ×1.1、秋分 ×1.2)与变体系数(§5.3),
        // 三个系数合起来只在总数上四舍五入一次(与历史口径逐位一致,variantBp=100 时不变)
        int priceBp = events.priceBp(today);
        // 变体:播种时已把短码冻结进 plot.variant,这里只按码表反查卖价系数(不重掷);
        // 第四批之前种下的老地块 variant 为 NULL → 系数 100(不会凭空多给钱)
        int variantBp = GardenVariant.describe(plot.getVariant(), content.variants()).priceBp();
        // 卖价类(蓝莓派 ×1.2)与园币类(向日葵蜜 ×1.2)短效增益:独立乘子,不并进 priceBp(那是节气事件的口径)
        int sellBuffBp = buffs.bp(familyId, "SELL_BP", null, null);
        int coinBuffBp = buffs.bp(familyId, "COIN_BP", null, null);
        int baseCoins = GardenGrowth.sellPrice(crop.fruitPrice(), growth.seasonBp() == crop.seasonMultBp()) * yieldQty;
        int unitPriceBase = GardenGrowth.sellPrice(crop.fruitPrice(), growth.seasonBp() == crop.seasonMultBp());
        long scaled = (long) baseCoins * priceBp * variantBp * sellBuffBp * coinBuffBp;
        int coinsGranted = (int) ((scaled + 50000000L) / 100000000L);
        int unitPrice = (int) (((long) unitPriceBase * priceBp * variantBp * sellBuffBp * coinBuffBp
                + 50000000L) / 100000000L);
        if (coinsGranted > 0) {
            walletMapper.insertIgnore(familyId, me.getPlayerUid());
            walletMapper.add(familyId, me.getPlayerUid(), coinsGranted);
        }
        int xpRaw = GardenConst.harvestStageXp(crop.unlockStage()) + (firstCodex ? GardenConst.XP_FIRST_CROP : 0);
        int xpBp = buffs.bp(familyId, "XP_BP", null, null);
        int xpGain = xpBp == 100 ? xpRaw : (xpRaw * xpBp + 50) / 100;
        statMapper.upsertDeltas(familyId, today, 0, 0, 1, coinsGranted, 0, xpGain);
        memberMapper.touchActive(familyId, me.getPlayerUid(), today);
        log.info("[garden] harvest familyId={} plot={} crop={} yield={} coins={} firstCodex={} opId={}",
                familyId, plot.getId(), crop.code(), yieldQty, coinsGranted, firstCodex, opId);
        PlotActionVO vo = actionVO(familyId, plot.getId(), me, v -> {
            v.setItemCode(crop.code());
            v.setYieldQty(yieldQty);
            v.setCoinsGranted(coinsGranted);
            v.setUnitPrice(unitPrice);
            v.setPriceBp(priceBp == 100 ? null : priceBp);
            v.setVariantBp(variantBp == 100 ? null : variantBp);
            v.setYieldBp(yieldBp == 100 ? null : yieldBp);
            v.setFirstCodex(firstCodex);
        });
        Map<String, Object> snap = new LinkedHashMap<>();
        snap.put("itemCode", crop.code());
        snap.put("yieldQty", yieldQty);
        snap.put("coinsGranted", coinsGranted);
        snap.put("unitPrice", unitPrice);
        snap.put("priceBp", priceBp);
        snap.put("variantBp", variantBp);
        snap.put("yieldBp", yieldBp);
        snap.put("firstCodex", firstCodex);
        ledger.complete(familyId, opId, GardenOpLedger.clip(
                "收获了" + crop.name() + " ×" + yieldQty + (firstCodex ? ",记进图鉴了" : "")), snap);
        return vo;
    }

    /** 批量上限(约束单事务规模;36 块地上限远用不满) */
    public static final int BATCH_MAX = 40;

    /**
     * 批量播种(一畦齐播,§4.2.4):一次确认播同种,逐盆校验归属/占用/解锁,分别扣费、分别记流水(§4.2.3)。
     * 子动作确定性 op_id = synth('B', batch-sow, family, 批次键, plotId)——同键重放逐盆 alreadyDone,不重复扣费。
     * 个人场域只认本人空盆(共享放行),防止把它翻译成自己的同号盆;
     * 逐盆 savepoint:一盆失败只回滚这一盆(不会留下「种下去了却没扣费」的半截状态)。
     */
    @Transactional
    public Map<String, Object> batchSow(Long familyId, Long userId, BatchSowRequest req, String opIdIn) {
        GardenMember me = worldService.requireMember(familyId, userId);
        if (growth.levels(familyId).getOrDefault("YIQI", 0) < 1) {
            throw new BizException(ResultCode.FORBIDDEN, "还没学会「一畦齐播」,先去技能树点它");
        }
        if (req == null || req.getCropCode() == null || req.getCropCode().isBlank()) {
            throw new BizException(ResultCode.BAD_REQUEST, "要种什么,得说清楚");
        }
        List<Long> ids = normalizeBatchIds(req.getPlotIds());
        if (ids.isEmpty()) {
            throw new BizException(ResultCode.BAD_REQUEST, "要种哪几块,得说清楚");
        }
        String batchKey = Ulid.orNext(opIdIn);
        Map<String, String> nicknames = worldService.nicknames(familyId);
        List<Map<String, Object>> results = new ArrayList<>();
        int succeeded = 0;
        int coinsSpent = 0;
        for (Long plotId : ids) {
            Object savepoint = savepoint();
            try {
                GardenPlot plot = requirePlot(familyId, plotId);
                if (GardenConst.isPersonalVenue(plot.getVenue()) && !plot.getOwnerUid().equals(me.getPlayerUid())) {
                    throw new BizException(ResultCode.FORBIDDEN, "这是 "
                            + nicknames.getOrDefault(plot.getOwnerUid(), "家人") + " 的房间");
                }
                SowRequest single = new SowRequest();
                single.setVenue(plot.getVenue());
                single.setSlotNo(plot.getSlotNo());
                single.setCropCode(req.getCropCode());
                single.setMessage(trim(req.getMessage()));
                PlotActionVO vo = sow(familyId, userId, single,
                        GardenConst.synthOpId('B', "batch-sow", familyId, batchKey, plotId));
                Map<String, Object> r = new LinkedHashMap<>();
                r.put("plotId", plotId);
                r.put("venue", plot.getVenue());
                r.put("slotNo", plot.getSlotNo());
                r.put("code", 0);
                r.put("seedUsed", vo.getSeedUsed());
                r.put("coinsSpent", vo.getCoinsSpent());
                r.put("alreadyDone", Boolean.TRUE.equals(vo.getAlreadyDone()));
                results.add(r);
                succeeded++;
                coinsSpent += vo.getCoinsSpent() == null ? 0 : vo.getCoinsSpent();
            } catch (BizException e) {
                rollbackTo(savepoint);
                results.add(perPlotFailure(plotId, e));
            }
        }
        return batchOut(req.getCropCode(), ids.size(), succeeded, coinsSpent, 0, results, familyId, me);
    }

    /** 批量照料(巡园,§4.2.4):同一动作(WATER/SUN/FERTILIZE)一次确认,逐盆校验冷却与费用 */
    @Transactional
    public Map<String, Object> batchCare(Long familyId, Long userId, BatchCareRequest req, String opIdIn) {
        GardenMember me = worldService.requireMember(familyId, userId);
        if (growth.levels(familyId).getOrDefault("XUNYUAN", 0) < 1) {
            throw new BizException(ResultCode.FORBIDDEN, "还没学会「巡园」,先去技能树点它");
        }
        List<Long> ids = normalizeBatchIds(req == null ? null : req.getPlotIds());
        String action = req == null ? null : req.getAction();
        boolean known = "WATER".equals(action) || "SUN".equals(action) || "FERTILIZE".equals(action);
        if (ids.isEmpty() || !known) {
            throw new BizException(ResultCode.BAD_REQUEST, "照料哪几块、做什么(浇水/晒太阳/施肥),得说清楚");
        }
        int boost = "WATER".equals(action) ? GardenConst.WATER_BOOST_MINUTES
                : "SUN".equals(action) ? GardenConst.SUN_BOOST_MINUTES : GardenConst.FERTILIZE_BOOST_MINUTES;
        int cost = "FERTILIZE".equals(action) ? GardenConst.FERTILIZE_COST : 0;
        String detail = "WATER".equals(action) ? "浇了水" : "SUN".equals(action) ? "晒了太阳" : "施了肥";
        String batchKey = Ulid.orNext(opIdIn);
        List<Map<String, Object>> results = new ArrayList<>();
        int succeeded = 0;
        int coinsSpent = 0;
        int coinsEarned = 0;
        for (Long plotId : ids) {
            Object savepoint = savepoint();
            try {
                PlotActionVO vo = care(familyId, userId, plotId, action, boost, cost,
                        GardenConst.synthOpId('B', "batch-care", familyId, batchKey, action, plotId), detail);
                Map<String, Object> r = new LinkedHashMap<>();
                r.put("plotId", plotId);
                r.put("code", 0);
                r.put("careBoostMinutes", vo.getPlot() == null ? null : vo.getPlot().getCareBoostMinutes());
                r.put("coinsEarned", vo.getCoinsEarned() == null ? 0 : vo.getCoinsEarned());
                r.put("alreadyDone", Boolean.TRUE.equals(vo.getAlreadyDone()));
                results.add(r);
                succeeded++;
                coinsSpent += vo.getCoinsSpent() == null ? 0 : vo.getCoinsSpent();
                coinsEarned += vo.getCoinsEarned() == null ? 0 : vo.getCoinsEarned();
            } catch (BizException e) {
                rollbackTo(savepoint);
                results.add(perPlotFailure(plotId, e));
            }
        }
        return batchOut(action, ids.size(), succeeded, coinsSpent, coinsEarned, results, familyId, me);
    }

    private List<Long> normalizeBatchIds(List<Long> plotIds) {
        if (plotIds != null && plotIds.size() > BATCH_MAX) {
            throw new BizException(ResultCode.BAD_REQUEST, "一次最多 " + BATCH_MAX + " 块");
        }
        return plotIds == null ? List.of()
                : plotIds.stream().filter(Objects::nonNull).distinct().toList();
    }

    private Map<String, Object> perPlotFailure(Long plotId, BizException e) {
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("plotId", plotId);
        r.put("code", e.getCode());
        r.put("message", e.getMessage());
        return r;
    }

    private Map<String, Object> batchOut(String subject, int total, int succeeded, int coinsSpent, int coinsEarned,
                                         List<Map<String, Object>> results, Long familyId, GardenMember me) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("subject", subject);
        out.put("total", total);
        out.put("succeeded", succeeded);
        out.put("failed", total - succeeded);
        out.put("coinsSpent", coinsSpent);
        out.put("coinsEarned", coinsEarned);
        out.put("results", results);
        GardenWallet wallet = walletMapper.selectOne(new LambdaQueryWrapper<GardenWallet>()
                .eq(GardenWallet::getFamilyId, familyId)
                .eq(GardenWallet::getPlayerUid, me.getPlayerUid()));
        out.put("walletCoins", wallet == null ? 0L : wallet.getCoins());
        return out;
    }

    // ---------- 内部 ----------

    private PlotActionVO care(Long familyId, Long userId, Long plotId, String action, int boost, int cost,
                              String opIdIn, String detail) {
        GardenMember me = worldService.requireMember(familyId, userId);
        GardenPlot plot = requirePlot(familyId, plotId);
        requireOperable(plot, familyId, me);
        // 堆肥箱(§14.4):这块地施肥成本 ×0.6(15 → 9);其余设施/无设施 = 原价
        FacilityDef facility = content.facility(plot.getFacility());
        int appliedCost = cost > 0 && facility != null
                ? GardenGrowth.fertilizeCost(cost, facility.fertilizeCostBpOr100())
                : cost;
        String opId = Ulid.orNext(opIdIn);
        GardenLog claimed = ledger.claim(familyId, me.getPlayerUid(), opId, action, plot.getId(),
                plot.getCropCode(), null);
        if (claimed != null) {
            return replay(familyId, plot.getId(), me, claimed, action);
        }
        if (plot.getCropCode() == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "这块地还没种东西");
        }
        LocalDateTime now = LocalDateTime.now();
        LocalDate today0 = now.toLocalDate();
        // 冷却边界:试水只缩浇水的地块冷却(11h/10h),晒太阳/施肥沿用 12h(详细设计 §6.4)
        int cooldownMinutes = "WATER".equals(action)
                ? growth.waterCooldownMinutes(familyId)
                : GardenConst.CARE_COOLDOWN_MINUTES;
        // 短效 COOLDOWN_MIN 增益(三色花茶 −4h)对三种照料一起减;与全景回显同一处口径
        cooldownMinutes = Math.max(0, cooldownMinutes - buffs.cooldownMinutes(familyId));
        LocalDateTime boundary = now.minusMinutes(cooldownMinutes);
        // 照料倍率(玩法稿 §8 表):晒太阳 = 天气 × 季节(「当日阳光量」);浇水 = 天气;施肥不乘。
        // 无天气数据一律回退 100 基线,不阻断游戏。
        int appliedBoost = boost;
        if (!"FERTILIZE".equals(action)) {
            Map<String, Object> weather = growth.weatherOf(familyId);
            String condition = weather == null ? null : (String) weather.get("condition");
            int weatherBp = condition == null ? 100
                    : ("SUN".equals(action)
                        ? GardenConst.WEATHER_SUN_BP.getOrDefault(condition, 100)
                        : GardenConst.WEATHER_WATER_BP.getOrDefault(condition, 100));
            appliedBoost = (boost * weatherBp + 50) / 100;
            if ("SUN".equals(action)) {
                int seasonBp = GardenConst.SUN_SEASON_BP.getOrDefault(GardenSeason.seasonOf(today0), 100);
                appliedBoost = (appliedBoost * seasonBp + 50) / 100;
            }
        }
        // 工具(§13)与短效食谱增益(§14.2)只放大自己那一处的照料量:洒水壶 → 浇水、营养土 → 施肥;
        // 两者相乘(工具是常驻能力、食谱是限时增益),晒太阳不吃任何工具
        if (!"SUN".equals(action)) {
            int toolBp = tools.careBp(familyId, action);
            int buffBp = buffs.bp(familyId, "WATER".equals(action) ? "WATER_BP" : "FERTILIZE_BP", null, null);
            appliedBoost = appliedBoost * toolBp * buffBp / 10000;
        }
        int rows = switch (action) {
            case "WATER" -> plotMapper.water(plot.getId(), familyId, now, boundary, appliedBoost);
            case "SUN" -> plotMapper.sun(plot.getId(), familyId, now, boundary, appliedBoost);
            default -> plotMapper.fertilize(plot.getId(), familyId, now, boundary, appliedBoost);
        };
        if (rows == 0) {
            GardenPlot fresh = plotMapper.selectById(plot.getId());
            LocalDateTime last = switch (action) {
                case "WATER" -> fresh.getLastWateredAt();
                case "SUN" -> fresh.getLastSunAt();
                default -> fresh.getLastFertilizedAt();
            };
            long remainSec = GardenPlotAssembler.remainingSeconds(last, now, cooldownMinutes);
            throw new BizException(ResultCode.CONFLICT,
                    switch (action) {
                        case "WATER" -> "浇水冷却中,还需 " + remainSec + " 秒";
                        case "SUN" -> "晒太阳冷却中,还需 " + remainSec + " 秒";
                        default -> "施肥冷却中,还需 " + remainSec + " 秒";
                    });
        }
        LocalDate today = now.toLocalDate();
        // 照料 XP / 园币:每地块每日只计第一次(写时判定,§15.2 判定禁读日志;园币口径见契约 §13)
        int firstCareToday = plotMapper.grantCareXpDay(plot.getId(), familyId, today);
        final int boostApplied = appliedBoost;
        int xpGain = firstCareToday > 0 ? GardenConst.XP_PER_CARE_DAY : 0;
        int coinsEarned = firstCareToday > 0 ? GardenConst.CARE_COINS_PER_DAY : 0;
        if (appliedCost > 0) {
            chargeCoins(familyId, me.getPlayerUid(), appliedCost);
            statMapper.upsertDeltas(familyId, today, 1, 0, 0, coinsEarned, appliedCost, xpGain);
        } else {
            statMapper.upsertDeltas(familyId, today, 1, 0, 0, coinsEarned, 0, xpGain);
        }
        if (coinsEarned > 0) {
            // 园币进操作者个人钱包(与卖出一致),同时写 stat.coin_in——该列口径是
            // 「累计入账园币(含首封礼金/收获/任务奖励)」,SELL_COINS 类任务文案写的是
            // 「攒下 X 园币」(任务链详设 §4.2),照料这份小额入账同走 stat 才与口径一致
            walletMapper.insertIgnore(familyId, me.getPlayerUid());
            walletMapper.add(familyId, me.getPlayerUid(), coinsEarned);
        }
        memberMapper.touchActive(familyId, me.getPlayerUid(), today);
        PlotActionVO vo = actionVO(familyId, plot.getId(), me,
                appliedCost > 0 || coinsEarned > 0 || appliedBoost != boost ? v -> {
                    if (appliedCost > 0) {
                        v.setCoinsSpent(appliedCost);
                    }
                    if (coinsEarned > 0) {
                        v.setCoinsEarned(coinsEarned);
                    }
                    v.setCareBoostApplied(boostApplied);
                } : null);
        Map<String, Object> snap = new LinkedHashMap<>();
        if (appliedCost > 0) {
            snap.put("coinsSpent", appliedCost);
        }
        if (coinsEarned > 0) {
            snap.put("coinsEarned", coinsEarned);
        }
        snap.put("careBoostApplied", appliedBoost);
        ledger.complete(familyId, opId, GardenOpLedger.clip(detail + ",这块地更有劲了"), snap);
        return vo;
    }

    private GardenPlot requirePlot(Long familyId, Long plotId) {
        GardenPlot plot = plotId == null ? null : plotMapper.selectById(plotId);
        // 跨家庭一律 404,不泄露存在性(项目口径)
        if (plot == null || !plot.getFamilyId().equals(familyId)) {
            throw new BizException(ResultCode.NOT_FOUND, "这块地不存在");
        }
        return plot;
    }

    /** 归属统一前置(架构分册 §17.1):共享放行、本人放行、其余 403「这是 {昵称} 的房间」 */
    private void requireOperable(GardenPlot plot, Long familyId, GardenMember me) {
        if (GardenConst.mayOperate(plot.getOwnerUid(), me.getPlayerUid())) {
            return;
        }
        Map<String, String> nicknames = worldService.nicknames(familyId);
        String ownerName = nicknames.getOrDefault(plot.getOwnerUid(), "家人");
        throw new BizException(ResultCode.FORBIDDEN, "这是 " + ownerName + " 的房间");
    }

    /**
     * 断线重试回执(契约 §0「重试/重放返回当前状态、不重复生效」):
     * 同 op_id → 当前地块/钱包/仓库 + alreadyDone,结算全部跳过;键被其他动作占用 → 400。
     * 地块状态取「现在」,而首次那一次的业务回执(种子/收获量/入账)从 result_json 快照回填——
     * 收获重试也能显示「收了几个、进了多少币」,不必让前端自己记。
     */
    private PlotActionVO replay(Long familyId, Long plotId, GardenMember me, GardenLog prevOp, String expectAction) {
        if (!expectAction.equals(prevOp.getAction())) {
            throw new BizException(ResultCode.BAD_REQUEST, "这个操作编号已被别的动作用掉了");
        }
        GardenPlot plot = requirePlot(familyId, plotId);
        requireOperable(plot, familyId, me);
        PlotActionVO vo = actionVO(familyId, plot.getId(), me, null);
        applySnapshot(vo, ledger.snapshotOf(prevOp));
        vo.setAlreadyDone(true);
        return vo;
    }

    /** 首次回执的业务字段回填(只覆盖非空项;老流水没快照就保持现值) */
    private static void applySnapshot(PlotActionVO vo, Map<String, Object> snap) {
        if (snap == null) {
            return;
        }
        Object seedUsed = snap.get("seedUsed");
        if (seedUsed instanceof String s) {
            vo.setSeedUsed(s);
        }
        Object itemCode = snap.get("itemCode");
        if (itemCode instanceof String s) {
            vo.setItemCode(s);
        }
        Object yieldQty = snap.get("yieldQty");
        if (yieldQty instanceof Number n) {
            vo.setYieldQty(n.intValue());
        }
        Object coinsGranted = snap.get("coinsGranted");
        if (coinsGranted instanceof Number n) {
            vo.setCoinsGranted(n.intValue());
        }
        Object coinsSpent = snap.get("coinsSpent");
        if (coinsSpent instanceof Number n) {
            vo.setCoinsSpent(n.intValue());
        }
        Object coinsEarned = snap.get("coinsEarned");
        if (coinsEarned instanceof Number n) {
            vo.setCoinsEarned(n.intValue());
        }
        Object firstCodex = snap.get("firstCodex");
        if (firstCodex instanceof Boolean b) {
            vo.setFirstCodex(b);
        }
        Object unitPrice = snap.get("unitPrice");
        if (unitPrice instanceof Number n) {
            vo.setUnitPrice(n.intValue());
        }
        Object priceBp = snap.get("priceBp");
        if (priceBp instanceof Number n) {
            vo.setPriceBp(n.intValue());
        }
        Object variantBp = snap.get("variantBp");
        if (variantBp instanceof Number n) {
            vo.setVariantBp(n.intValue());
        }
    }

    /** 条件扣款;余额不足 → 1008 带差额(FR-23) */
    private void chargeCoins(Long familyId, String playerUid, int amount) {
        walletMapper.insertIgnore(familyId, playerUid);
        if (walletMapper.deduct(familyId, playerUid, amount) > 0) {
            return;
        }
        GardenWallet wallet = walletMapper.selectOne(new LambdaQueryWrapper<GardenWallet>()
                .eq(GardenWallet::getFamilyId, familyId)
                .eq(GardenWallet::getPlayerUid, playerUid));
        long balance = wallet == null ? 0 : wallet.getCoins();
        throw new BizException(ResultCode.INSUFFICIENT_POINTS,
                "园币不够,还差 " + Math.max(0, amount - balance) + " 枚");
    }

    private PlotActionVO actionVO(Long familyId, Long plotId, GardenMember me,
                                  java.util.function.Consumer<PlotActionVO> extra) {
        PlotActionVO vo = new PlotActionVO();
        LocalDateTime now = LocalDateTime.now();
        GardenPlot plot = plotMapper.selectById(plotId);
        VenueDef av = content.venue(plot.getVenue());
        vo.setPlot(assembler.toVO(plot, now, me.getPlayerUid(),
                worldService.nicknames(familyId), GardenSeason.seasonOf(now.toLocalDate()),
                this.growth.scheduleOf(familyId),
                this.growth.weatherEventOf(familyId, plot.getVenue(),
                        av != null && av.indoor(), plot.getLastWateredAt(), plot.getPlantedAt(), now,
                        plot.getFacility())));
        GardenWallet wallet = walletMapper.selectOne(new LambdaQueryWrapper<GardenWallet>()
                .eq(GardenWallet::getFamilyId, familyId)
                .eq(GardenWallet::getPlayerUid, me.getPlayerUid()));
        vo.setWalletCoins(wallet == null ? 0L : wallet.getCoins());
        vo.setInventoryUsed(inventoryMapper.sumQty(familyId));
        vo.setInventoryCap(GardenConst.WAREHOUSE_BASE
                + GardenConst.WAREHOUSE_PER_PLOT * plotMapper.countAll(familyId)
                + growth.warehouseBonus(familyId));
        if (extra != null) {
            extra.accept(vo);
        }
        // 首次执行显式带上 alreadyDone=false(重放会覆盖成 true),前端不必靠字段缺失判断
        vo.setAlreadyDone(Boolean.FALSE);
        return vo;
    }

    /** 批量子动作的保存点:单盆失败只回滚这一盆(含已占的 op_id 行与已改的地块/钱包) */
    private static Object savepoint() {
        return TransactionAspectSupport.currentTransactionStatus().createSavepoint();
    }

    private static void rollbackTo(Object savepoint) {
        TransactionAspectSupport.currentTransactionStatus().rollbackToSavepoint(savepoint);
    }

    private String trim(String message) {
        if (message == null || message.isBlank()) {
            return null;
        }
        String m = message.trim();
        return m.length() > 200 ? m.substring(0, 200) : m;
    }

    private String humanDuration(long minutes) {
        if (minutes < 60) {
            return minutes + " 分钟";
        }
        long h = minutes / 60;
        long m = minutes % 60;
        return m == 0 ? h + " 小时" : h + " 小时 " + m + " 分";
    }
}
