package com.ihomy.garden.service;

import com.ihomy.garden.GardenConst;
import com.ihomy.garden.content.CropDef;
import com.ihomy.garden.content.FacilityDef;
import com.ihomy.garden.content.GardenContent;
import com.ihomy.garden.content.VenueDef;
import com.ihomy.garden.core.GardenAnomaly;
import com.ihomy.garden.core.GardenGrowth;
import com.ihomy.garden.core.GardenSolarEvents;
import com.ihomy.garden.core.GardenVariant;
import com.ihomy.garden.core.GardenWeatherEvents;
import com.ihomy.garden.dto.AnomalyStateVO;
import com.ihomy.garden.dto.PlotVO;
import com.ihomy.garden.dto.VariantPartVO;
import com.ihomy.garden.entity.GardenPlot;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Map;

/**
 * 地块 → 视图装配:成长 / 阶段 / 冷却全部实时推导(不落库)。
 * mine = 可操作(共享地块对全家成员均为 true),别人的个人地块只读可见。
 */
@Service
@RequiredArgsConstructor
public class GardenPlotAssembler {

    private final GardenContent content;
    private final GardenGrowthService growth;
    private final GardenCodexService codex;
    private final GardenBuffService buffs;

    public PlotVO toVO(GardenPlot p, LocalDateTime now, String myUid,
                       Map<String, String> nicknames, String season, GardenSolarEvents.Schedule events,
                       GardenWeatherEvents.Event weatherEvent) {
        return toVO(p, now, myUid, nicknames, season, events, weatherEvent, null);
    }

    /**
     * @param anomalyEnv 全景一次算好的判定环境(天气历史 + 按地块归好的照料时刻);
     *                   null = 单盆场景(动作回执 / 影子),这里现算一份(只多一次流水查询)
     */
    public PlotVO toVO(GardenPlot p, LocalDateTime now, String myUid,
                       Map<String, String> nicknames, String season, GardenSolarEvents.Schedule events,
                       GardenWeatherEvents.Event weatherEvent, GardenGrowthService.AnomalyEnv anomalyEnv) {
        PlotVO vo = new PlotVO();
        vo.setId(p.getId());
        vo.setVenue(p.getVenue());
        vo.setSlotNo(p.getSlotNo());
        vo.setOwnerUid(p.getOwnerUid());
        vo.setMine(GardenConst.mayOperate(p.getOwnerUid(), myUid));
        vo.setOwnerName(nicknames.getOrDefault(p.getOwnerUid(), null));
        vo.setSoilType(p.getSoilType());
        vo.setPrepared(p.getPrepared() != null && p.getPrepared() == 1);
        vo.setCareBoostMinutes(p.getCareBoostMinutes());
        vo.setPlantedAt(p.getPlantedAt());
        vo.setLastWateredAt(p.getLastWateredAt());
        vo.setLastSunAt(p.getLastSunAt());
        vo.setLastFertilizedAt(p.getLastFertilizedAt());

        VenueDef venue = content.venue(p.getVenue());
        boolean indoor = venue != null && venue.indoor();
        // 气温胁迫:室内与大棚免疫(与成长口径同一处判定)
        boolean sheltered = indoor || "GREENHOUSE".equals(p.getVenue());
        int tempStressBp = growth.tempStressBpOf(p.getFamilyId(), p.getCropCode(), sheltered);
        vo.setTempStress(GardenWeatherEvents.stressCode(tempStressBp));
        vo.setTempStressBp(tempStressBp == 100 ? null : tempStressBp);
        // 设施(§14.4):一只地块最多一件;保温棚冬季 ×1.25 作为独立乘子回报(facilityBp),
        // 不并进 seasonBp——收获判「本命季」用的是 seasonBp,并进去会让错季作物被误判成本命季
        vo.setFacility(p.getFacility());
        vo.setFacilityName(p.getFacility() == null ? null : content.facilityName(p.getFacility()));
        FacilityDef fac = content.facility(p.getFacility());
        int facilityBp = GardenGrowth.facilityGrowthBp(p.getFacility(), season,
                fac == null ? 100 : fac.winterGrowthBpOr100());
        vo.setFacilityBp(facilityBp == 100 ? null : facilityBp);
        // 蜂箱(§13.1):只放大这一茬的产量,不进成长链;授粉是增益不是门槛
        int facilityYieldBp = fac != null && "POLLINATION_BP".equals(fac.effect())
                ? fac.yieldBpOr100() : 100;
        vo.setFacilityYieldBp(facilityYieldBp == 100 ? null : facilityYieldBp);

        // 重茬 / 邻作(§6.1):都是播种时定型、此后冻结的乘子,读的时候只取落库值
        int continuousBp = GardenGrowth.continuousCropBp(p.getFamilyStreak() == null ? 0 : p.getFamilyStreak());
        vo.setFamilyStreak(p.getFamilyStreak() == null ? 0 : p.getFamilyStreak());
        vo.setContinuousBp(continuousBp == 100 ? null : continuousBp);
        int neighborBp = p.getNeighborBp() == null ? 100 : p.getNeighborBp();
        vo.setNeighborBp(neighborBp == 100 ? null : neighborBp);

        if (p.getCropCode() != null) {
            CropDef crop = content.crop(p.getCropCode());
            vo.setCropCode(p.getCropCode());
            vo.setCropName(crop == null ? p.getCropCode() : crop.name());
            vo.setForm(crop == null ? null : crop.form());
            vo.setFamily(crop == null ? null : crop.family());
            vo.setFamilyName(crop == null ? null : content.familyName(crop.family()));
            // 来源(P4):SEED 只在扦插/杂交上有意义,普通播种不刷字段;扦插的成长系数要明示给前端
            vo.setOrigin(p.getCropCode() == null ? null : p.getOrigin());
            int originBp = p.getGrowthBp() == null ? 100 : p.getGrowthBp();
            vo.setGrowthBp(originBp == 100 ? null : originBp);
            // 变体:播种时已冻结成短码,这里只反查名字 / 档位 / 卖价系数(不重掷);性状码 T- 走 traits 表
            GardenVariant.Variant variant = content.variant(p.getVariant());
            if (variant.code() != null) {
                vo.setVariant(variant.code());
                vo.setVariantName(variant.name());
                vo.setVariantRarity(variant.rarity());
                vo.setVariantRarityName(variant.rarityName());
                vo.setVariantBp(variant.priceBp() == 100 ? null : variant.priceBp());
                vo.setVariantParts(variant.parts().stream().map(part -> {
                    VariantPartVO pv = new VariantPartVO();
                    pv.setSlot(part.slot());
                    pv.setSlotName(part.slotName());
                    pv.setCode(part.code());
                    pv.setName(part.name());
                    pv.setRarity(part.rarity());
                    return pv;
                }).toList());
            }
            if (crop != null) {
                // 作物状态异常(§8.2):读时推导,同一株只取最重一项进成长链;锦化只在无负向时出现
                GardenAnomaly.Result anomaly = growth.anomalyOf(p,
                        anomalyEnv != null ? anomalyEnv : growth.anomalyEnv(p.getFamilyId(), now),
                        !indoor && !"GREENHOUSE".equals(p.getVenue()), now);
                if (!anomaly.states().isEmpty()) {
                    vo.setStates(anomaly.states().stream().map(s -> {
                        AnomalyStateVO sv = new AnomalyStateVO();
                        sv.setCode(s.code());
                        sv.setName(s.name());
                        sv.setTone(s.tone());
                        sv.setSolverText(s.solverText());
                        sv.setGrowthBp(s.growthBp());
                        sv.setYieldBp(s.yieldBp());
                        return sv;
                    }).toList());
                }
                vo.setStateBp(anomaly.growthBp() == 100 ? null : anomaly.growthBp());
                vo.setStateYieldBp(anomaly.yieldBp() == 100 ? null : anomaly.yieldBp());
                vo.setPestClearedAt(p.getPestClearedAt());
                // 图鉴三层(§4.3)× 食谱短效增益(§14.2):两个独立乘子先合成一根,再进成长链(不并进 seasonBp)
                int codexBp = codex.growthBp(p.getFamilyId());
                int recipeBp = buffs.bp(p.getFamilyId(), "GROWTH_BP", p.getVenue(), crop.use());
                int familyBp = GardenGrowth.combineBp(codexBp, recipeBp);
                vo.setCodexBp(codexBp == 100 ? null : codexBp);
                vo.setBuffBp(recipeBp == 100 ? null : recipeBp);
                GardenGrowth.GrowthView growth = GardenGrowth.evaluate(
                        crop.durationHours(), crop.soilPreference(), crop.soilCompatible(),
                        crop.hardiness(), crop.seasons(), crop.seasonMultBp(), crop.offSeasonMultBp(),
                        season, p.getVenue(), indoor, vo.isPrepared(), p.getSoilType(),
                        p.getPlantedAt(), p.getLastWateredAt(), p.getCareBoostMinutes(), now, events,
                        weatherEvent, tempStressBp, facilityBp, neighborBp, continuousBp, familyBp,
                        p.getGrowthBp() == null ? 100 : p.getGrowthBp(), anomaly.growthBp());
                vo.setStage(growth.stageIndex());
                vo.setStageName(growth.stageName());
                vo.setGrowthRatioBp(growth.ratioBp());
                vo.setHarvestable(growth.harvestable());
                vo.setThirsty(growth.thirsty());
                vo.setMinutesToHarvest(growth.minutesToHarvest());
                vo.setMinutesToNextStage(growth.minutesToNextStage());
            }
        } else {
            vo.setStage(null);
            vo.setHarvestable(false);
            vo.setThirsty(false);
        }

        // 浇水冷却按家庭的试水位阶回显(12h/11h/10h),晒太阳/施肥恒 12h(详细设计 §6.4);
        // 短效 COOLDOWN_MIN 增益(三色花茶 −4h)对三种照料一起减,冷却回显与服务端判定同口径
        int cut = buffs.cooldownMinutes(p.getFamilyId());
        vo.setWeatherEvent(weatherEvent == null ? null : weatherEvent.code());
        vo.setWaterCooldownSec(remainingSeconds(p.getLastWateredAt(), now,
                Math.max(0, growth.waterCooldownMinutes(p.getFamilyId()) - cut)));
        vo.setSunCooldownSec(remainingSeconds(p.getLastSunAt(), now,
                Math.max(0, GardenConst.CARE_COOLDOWN_MINUTES - cut)));
        vo.setFertilizeCooldownSec(remainingSeconds(p.getLastFertilizedAt(), now,
                Math.max(0, GardenConst.CARE_COOLDOWN_MINUTES - cut)));
        return vo;
    }

    /** 冷却剩余秒数(0 = 已就绪;向上取秒,FR-07 前端倒计时口径) */
    public static long remainingSeconds(LocalDateTime last, LocalDateTime now) {
        return remainingSeconds(last, now, GardenConst.CARE_COOLDOWN_MINUTES);
    }

    /** 冷却剩余秒数(可传该动作的冷却分钟数:试水改浇水冷却用) */
    public static long remainingSeconds(LocalDateTime last, LocalDateTime now, int cooldownMinutes) {
        if (last == null) {
            return 0;
        }
        LocalDateTime readyAt = last.plusMinutes(cooldownMinutes);
        if (!readyAt.isAfter(now)) {
            return 0;
        }
        return Duration.between(now, readyAt).getSeconds();
    }
}
