package com.ihomy.garden.core;

import com.ihomy.garden.GardenConst;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 成长纯函数(玩法稿 §10 的最小闭环子集 + §14.4 节气事件)。
 * 累计成长分钟 = 现实经过分钟(缺水后 ×0.7、枯萎冻结)× 气温胁迫 × 土壤匹配 × 季节倍率 × 备盆修正 + 累计照料加成,
 * 其中「现实经过分钟」按**事件窗分段积分**:每段速率 = 事件 bp × 缺水 bp × 枯萎 bp(详细设计 §2)。
 * 全程整数运算(基点),无浮点、无随机、不取 now()(NFR-01/02)。
 * 兼容口径:单段且事件 bp=100(空窗)时与旧「全程一次乘」逐位一致。
 */
public final class GardenGrowth {

    private GardenGrowth() {
    }

    /** 成长推导结果视图 */
    public record GrowthView(long progressMinutes, int stageIndex, String stageName, int ratioBp,
                             boolean harvestable, boolean thirsty, long minutesToHarvest,
                             long minutesToNextStage, int soilBp, int seasonBp, int preparedBp,
                             int facilityBp, int neighborBp, int continuousBp) {
    }

    /**
     * @param events 节气事件排期(可 null = 无事件,等价空窗);由调用方按世界设置解析,核心不取时钟
     */
    public static GrowthView evaluate(int durationHours, List<String> soilPreference, List<String> soilCompatible,
                                      String hardiness, List<String> seasons, int seasonMultBp, int offSeasonMultBp,
                                      String season, String venueCode, boolean indoor, boolean prepared,
                                      String soilType, LocalDateTime plantedAt, LocalDateTime lastWateredAt,
                                      int careBoostMinutes, LocalDateTime now) {
        return evaluate(durationHours, soilPreference, soilCompatible, hardiness, seasons, seasonMultBp,
                offSeasonMultBp, season, venueCode, indoor, prepared, soilType, plantedAt, lastWateredAt,
                careBoostMinutes, now, null, null);
    }

    /** 带节气事件、无天气事件的旧路径(兼容) */
    public static GrowthView evaluate(int durationHours, List<String> soilPreference, List<String> soilCompatible,
                                      String hardiness, List<String> seasons, int seasonMultBp, int offSeasonMultBp,
                                      String season, String venueCode, boolean indoor, boolean prepared,
                                      String soilType, LocalDateTime plantedAt, LocalDateTime lastWateredAt,
                                      int careBoostMinutes, LocalDateTime now, GardenSolarEvents.Schedule events) {
        return evaluate(durationHours, soilPreference, soilCompatible, hardiness, seasons, seasonMultBp,
                offSeasonMultBp, season, venueCode, indoor, prepared, soilType, plantedAt, lastWateredAt,
                careBoostMinutes, now, events, null);
    }

    /**
     * @param weatherEvent 天气事件(FROST 冻结 / DROUGHT 干旱 ×0.7 / AUTO_WATER 天在浇水;可 null)。
     *                     事件速率只作用于**今日 0 点起**的时段(不追溯历史天气);事件段内替代内部缺水因子,枯萎冻结照旧。
     */
    public static GrowthView evaluate(int durationHours, List<String> soilPreference, List<String> soilCompatible,
                                      String hardiness, List<String> seasons, int seasonMultBp, int offSeasonMultBp,
                                      String season, String venueCode, boolean indoor, boolean prepared,
                                      String soilType, LocalDateTime plantedAt, LocalDateTime lastWateredAt,
                                      int careBoostMinutes, LocalDateTime now, GardenSolarEvents.Schedule events,
                                      GardenWeatherEvents.Event weatherEvent) {
        return evaluate(durationHours, soilPreference, soilCompatible, hardiness, seasons, seasonMultBp,
                offSeasonMultBp, season, venueCode, indoor, prepared, soilType, plantedAt, lastWateredAt,
                careBoostMinutes, now, events, weatherEvent, 100);
    }

    /**
     * @param tempStressBp 气温胁迫乘子(玩法稿 §8.1:低温 ×0.6 = 60 / 高温 ×0.7 = 70 / 无胁迫 = 100)。
     *                     日内恒定(日均温当天不变),因此不参与事件窗分段,直接乘在「现实经过分钟」上;
     *                     与天气事件互不替代——室外可以既干旱又高温,两条轴各扣一次(可逆、看得见)。
     */
    public static GrowthView evaluate(int durationHours, List<String> soilPreference, List<String> soilCompatible,
                                      String hardiness, List<String> seasons, int seasonMultBp, int offSeasonMultBp,
                                      String season, String venueCode, boolean indoor, boolean prepared,
                                      String soilType, LocalDateTime plantedAt, LocalDateTime lastWateredAt,
                                      int careBoostMinutes, LocalDateTime now, GardenSolarEvents.Schedule events,
                                      GardenWeatherEvents.Event weatherEvent, int tempStressBp) {
        return evaluate(durationHours, soilPreference, soilCompatible, hardiness, seasons, seasonMultBp,
                offSeasonMultBp, season, venueCode, indoor, prepared, soilType, plantedAt, lastWateredAt,
                careBoostMinutes, now, events, weatherEvent, tempStressBp, 100);
    }

    /**
     * @param facilityBp 设施成长乘子(玩法稿 §14.4:保温棚冬季 ×1.25 = 125;无设施/非冬季 = 100)。
     *                   单独一根乘子、不并进 seasonBp——收获判「是否本命季」用的是 seasonBp == 内容表本命倍率,
     *                   并进季节倍率会让冬季大棚里的错季作物被误判成本命季(多给钱)。
     */
    public static GrowthView evaluate(int durationHours, List<String> soilPreference, List<String> soilCompatible,
                                      String hardiness, List<String> seasons, int seasonMultBp, int offSeasonMultBp,
                                      String season, String venueCode, boolean indoor, boolean prepared,
                                      String soilType, LocalDateTime plantedAt, LocalDateTime lastWateredAt,
                                      int careBoostMinutes, LocalDateTime now, GardenSolarEvents.Schedule events,
                                      GardenWeatherEvents.Event weatherEvent, int tempStressBp, int facilityBp) {
        return evaluate(durationHours, soilPreference, soilCompatible, hardiness, seasons, seasonMultBp,
                offSeasonMultBp, season, venueCode, indoor, prepared, soilType, plantedAt, lastWateredAt,
                careBoostMinutes, now, events, weatherEvent, tempStressBp, facilityBp, 100, 100);
    }

    /**
     * @param neighborBp   播种时冻结的相邻修正(玩法稿 §6.1:100 中性,钳制后 80..115)
     * @param continuousBp 同科重茬乘子(§6.1:100 / 85 / 70 / 55),只作用成长不计产量
     *                     两根都是地块属性,跟着土壤一起乘;取 100 时与旧口径逐位一致(×100/100 恒等)。
     */
    public static GrowthView evaluate(int durationHours, List<String> soilPreference, List<String> soilCompatible,
                                      String hardiness, List<String> seasons, int seasonMultBp, int offSeasonMultBp,
                                      String season, String venueCode, boolean indoor, boolean prepared,
                                      String soilType, LocalDateTime plantedAt, LocalDateTime lastWateredAt,
                                      int careBoostMinutes, LocalDateTime now, GardenSolarEvents.Schedule events,
                                      GardenWeatherEvents.Event weatherEvent, int tempStressBp, int facilityBp,
                                      int neighborBp, int continuousBp) {
        return evaluate(durationHours, soilPreference, soilCompatible, hardiness, seasons, seasonMultBp,
                offSeasonMultBp, season, venueCode, indoor, prepared, soilType, plantedAt, lastWateredAt,
                careBoostMinutes, now, events, weatherEvent, tempStressBp, facilityBp, neighborBp, continuousBp, 100);
    }

    /**
     * @param familyBp 图鉴 + 短效食谱增益合成的家庭成长乘子(§4.3/§14.2;100 = 无加成)。
     *                 与设施/邻作/重茬一样是**独立乘子**:不并进 seasonBp,否则收成时的「是否本命季」判定会误判;
     *                 取 100 时与旧口径逐位一致。
     */
    public static GrowthView evaluate(int durationHours, List<String> soilPreference, List<String> soilCompatible,
                                      String hardiness, List<String> seasons, int seasonMultBp, int offSeasonMultBp,
                                      String season, String venueCode, boolean indoor, boolean prepared,
                                      String soilType, LocalDateTime plantedAt, LocalDateTime lastWateredAt,
                                      int careBoostMinutes, LocalDateTime now, GardenSolarEvents.Schedule events,
                                      GardenWeatherEvents.Event weatherEvent, int tempStressBp, int facilityBp,
                                      int neighborBp, int continuousBp, int familyBp) {
        return evaluate(durationHours, soilPreference, soilCompatible, hardiness, seasons, seasonMultBp,
                offSeasonMultBp, season, venueCode, indoor, prepared, soilType, plantedAt, lastWateredAt,
                careBoostMinutes, now, events, weatherEvent, tempStressBp, facilityBp, neighborBp, continuousBp,
                familyBp, 100);
    }

    /**
     * @param growthBp 播种期冻结的来源成长系数(garden_plot.growth_bp:扦插 60 = ×0.6,普通/杂交 100)。
     *                 与设施/邻作/重茬/图鉴一样是独立乘子——不并进 seasonBp,否则「本命季判价」会误判;
     *                 取 100 时与旧口径逐位一致。
     */
    public static GrowthView evaluate(int durationHours, List<String> soilPreference, List<String> soilCompatible,
                                      String hardiness, List<String> seasons, int seasonMultBp, int offSeasonMultBp,
                                      String season, String venueCode, boolean indoor, boolean prepared,
                                      String soilType, LocalDateTime plantedAt, LocalDateTime lastWateredAt,
                                      int careBoostMinutes, LocalDateTime now, GardenSolarEvents.Schedule events,
                                      GardenWeatherEvents.Event weatherEvent, int tempStressBp, int facilityBp,
                                      int neighborBp, int continuousBp, int familyBp, int growthBp) {
        return evaluate(durationHours, soilPreference, soilCompatible, hardiness, seasons, seasonMultBp,
                offSeasonMultBp, season, venueCode, indoor, prepared, soilType, plantedAt, lastWateredAt,
                careBoostMinutes, now, events, weatherEvent, tempStressBp, facilityBp, neighborBp, continuousBp,
                familyBp, growthBp, 100);
    }

    /**
     * @param anomalyBp 作物状态异常乘子(玩法稿 §8.2:徒长 100 / 灼叶 60 / 沤根 50 / 虫害 80 / 锦化 115;
     *                  同一株只取最重的一项负向,不叠乘)。与设施/邻作/重茬/图鉴一样是独立乘子——
     *                  不并进 seasonBp,否则「本命季判价」会误判;取 100 时与旧口径逐位一致。
     */
    public static GrowthView evaluate(int durationHours, List<String> soilPreference, List<String> soilCompatible,
                                      String hardiness, List<String> seasons, int seasonMultBp, int offSeasonMultBp,
                                      String season, String venueCode, boolean indoor, boolean prepared,
                                      String soilType, LocalDateTime plantedAt, LocalDateTime lastWateredAt,
                                      int careBoostMinutes, LocalDateTime now, GardenSolarEvents.Schedule events,
                                      GardenWeatherEvents.Event weatherEvent, int tempStressBp, int facilityBp,
                                      int neighborBp, int continuousBp, int familyBp, int growthBp, int anomalyBp) {
        long durationMin = durationHours * 60L;
        LocalDateTime base = plantedAt == null ? now : plantedAt;
        if (now.isBefore(base)) {
            now = base; // 时钟回拨防御:进度不倒退
        }
        LocalDateTime waterRef = lastWateredAt == null ? base : lastWateredAt;
        if (waterRef.isBefore(base)) {
            waterRef = base;
        }
        // 盛夏缺水阈值减半(向上取整小时);梅雨窗天公浇水
        int thirstyDivisor = events == null ? 1 : Math.max(1, events.thirstyDivisor(now));
        long thirstyHours = (GardenConst.thirstyHours(hardiness) + thirstyDivisor - 1) / thirstyDivisor;
        LocalDateTime thirstyAt = waterRef.plusHours(thirstyHours);
        LocalDateTime wiltAt = waterRef.plusHours(GardenConst.wiltHours(hardiness));
        boolean noWaterNow = events != null && events.noWater(now);
        boolean weatherWaters = weatherEvent != null && weatherEvent.suppressThirsty();
        boolean thirsty = !noWaterNow && !weatherWaters && now.isAfter(thirstyAt);

        // 室外判定:非室内且非大棚(大棚对休眠/寒潮免疫,与 seasonFactor 同口径)
        boolean sheltered = indoor || "GREENHOUSE".equals(venueCode);

        long progressRaw = segmentProgress(base, now, thirstyAt, wiltAt, sheltered, events, weatherEvent);
        long progressRawMin = progressRaw / 100; // 事件/缺水 bp 折回分钟(向下取整)

        int stressBp = tempStressBp <= 0 ? 100 : tempStressBp;
        int soilBp = soilFactor(soilPreference, soilCompatible, soilType);
        int seasonBp = seasonFactor(seasons, seasonMultBp, offSeasonMultBp, season, venueCode, indoor);
        int preparedBp = prepared ? GardenConst.PREPARED_BP : GardenConst.UNPREPARED_BP;
        int facilityBpEff = facilityBp <= 0 ? 100 : facilityBp;
        int neighborBpEff = neighborBp <= 0 ? 100 : neighborBp;
        int continuousBpEff = continuousBp <= 0 ? 100 : continuousBp;
        int familyBpEff = familyBp <= 0 ? 100 : familyBp;
        int growthBpEff = growthBp <= 0 ? 100 : growthBp;
        int anomalyBpEff = anomalyBp <= 0 ? 100 : anomalyBp;

        long grown = progressRawMin;
        grown = grown * stressBp / 100;     // 气温胁迫:日均温越界,室外整体慢下来(§8.1)
        grown = grown * soilBp / 100;
        grown = grown * neighborBpEff / 100;   // 邻作:播种时冻结的相邻修正(§6.1)
        grown = grown * continuousBpEff / 100; // 重茬:同科连茬衰减(§6.1,只扣成长不扣产量)
        grown = grown * seasonBp / 100;
        grown = grown * facilityBpEff / 100; // 设施加成(保温棚冬季 ×1.25,§14.4)
        grown = grown * preparedBp / 100;
        grown = grown * familyBpEff / 100;   // 图鉴 + 食谱短效增益(§4.3/§14.2,独立乘子)
        grown = grown * growthBpEff / 100;   // 来源:扦插 ×0.6(§5.5,播种期冻结)
        grown = grown * anomalyBpEff / 100;  // 状态异常:只取最重一项(§8.2,锦化是唯一正向)
        long progress = grown + Math.max(0, careBoostMinutes);

        int ratioBp = durationMin <= 0 ? 10000 : (int) Math.min(Integer.MAX_VALUE / 2, progress * 10000 / durationMin);
        int stageIndex = 0;
        for (int i = 0; i < GardenConst.STAGE_THRESHOLDS_BP.length; i++) {
            if (ratioBp >= GardenConst.STAGE_THRESHOLDS_BP[i]) {
                stageIndex = i;
            }
        }
        boolean harvestable = progress >= durationMin;
        long minutesToHarvest = harvestable ? 0
                : forecastMinutes(now, durationMin - progress, sheltered, events, weatherEvent, stressBp,
                facilityBpEff, neighborBpEff, continuousBpEff, familyBpEff, growthBpEff, anomalyBpEff);
        long minutesToNextStage = 0;
        if (!harvestable && stageIndex < GardenConst.STAGE_THRESHOLDS_BP.length - 1) {
            int nextBp = GardenConst.STAGE_THRESHOLDS_BP[stageIndex + 1];
            long needed = (nextBp * durationMin + 9999) / 10000;
            minutesToNextStage = Math.max(0, needed - progress);
        }
        return new GrowthView(progress, stageIndex, GardenConst.STAGE_NAMES[stageIndex], ratioBp,
                harvestable, thirsty, minutesToHarvest, minutesToNextStage, soilBp, seasonBp, preparedBp,
                facilityBpEff, neighborBpEff, continuousBpEff);
    }

    /**
     * 同科重茬乘子(玩法稿 §6.1):同地块连茬 0 次 = 100、1 次 = 85、2 次 = 70、3 次及以后 = 55(地板)。
     * 只作用成长、不计产量——否则惩罚过重会让人直接弃耕。
     */
    public static int continuousCropBp(int streak) {
        if (streak <= 0) {
            return 100;
        }
        return switch (streak) {
            case 1 -> 85;
            case 2 -> 70;
            default -> 55;
        };
    }

    /**
     * [base, now] 的分段积分(基点分钟):Σ 段分钟 × 事件bp × 缺水bp × 枯萎bp。
     * 边界 = 事件窗边界 ∪ {thirstyAt, wiltAt};段首定事件与缺水状态(段不跨任何边界)。
     */
    private static long segmentProgress(LocalDateTime base, LocalDateTime now,
                                        LocalDateTime thirstyAt, LocalDateTime wiltAt,
                                        boolean sheltered, GardenSolarEvents.Schedule events,
                                        GardenWeatherEvents.Event weatherEvent) {
        List<LocalDateTime> edges = new ArrayList<>();
        edges.add(base);
        if (events != null) {
            LocalDateTime t = base;
            int guard = 0;
            while (t.isBefore(now) && guard++ < 400) {
                t = events.nextBoundary(t);
                if (!t.isBefore(now)) {
                    break;
                }
                edges.add(t);
            }
        }
        if (thirstyAt.isAfter(base) && thirstyAt.isBefore(now)) {
            edges.add(thirstyAt);
        }
        if (wiltAt.isAfter(base) && wiltAt.isBefore(now)) {
            edges.add(wiltAt);
        }
        if (weatherEvent != null && weatherEvent.since().isAfter(base) && weatherEvent.since().isBefore(now)) {
            edges.add(weatherEvent.since()); // 天气事件边界(今日 0 点):事件速率只作用于今日时段
        }
        edges.add(now);
        edges.sort(LocalDateTime::compareTo);

        long sumBpMinutes = 0;
        for (int i = 0; i < edges.size() - 1; i++) {
            LocalDateTime a = edges.get(i);
            LocalDateTime b = edges.get(i + 1);
            if (a.isBefore(base)) {
                a = base;
            }
            if (b.isBefore(a)) {
                continue;
            }
            long minutes = minutesBetween(a, b);
            if (minutes <= 0) {
                continue;
            }
            int rateBp = 100;
            if (events != null) {
                rateBp = events.growthBp(a, sheltered);
            }
            if (!a.isBefore(wiltAt)) {
                rateBp = 0;                       // 枯萎冻结:进度停走(FR-10)
            } else if (weatherEvent != null && !a.isBefore(weatherEvent.since())) {
                // 天气事件段(今日 0 点起):事件速率替代内部缺水因子(干旱就是缺水的天气面,不双罚);枯萎照旧冻结
                rateBp = rateBp * weatherEvent.rateBp() / 100;
            } else if (!a.isBefore(thirstyAt) && (events == null || !events.noWater(a))) {
                rateBp = rateBp * GardenConst.DROUGHT_RATE_BP / 100; // 缺水 ×0.7(梅雨窗雨替人浇,不罚)
            }
            sumBpMinutes += minutes * rateBp;
        }
        return sumBpMinutes;
    }

    /**
     * 前瞻「还要长多少分钟」:按未来事件窗逐窗消耗(不预测未来浇水/缺水,与旧口径同简化)
     */
    private static long forecastMinutes(LocalDateTime now, long remaining, boolean sheltered,
                                        GardenSolarEvents.Schedule events, GardenWeatherEvents.Event weatherEvent,
                                        int tempStressBp, int facilityBp, int neighborBp, int continuousBp,
                                        int familyBp, int growthBp, int anomalyBp) {
        // 气温胁迫 / 设施 / 邻作 / 重茬 / 图鉴与食谱都是这一茬恒定的:先把「还差的进度」折算成需要的现实分钟(向上取整),再走事件窗
        if (tempStressBp > 0 && tempStressBp != 100) {
            remaining = (remaining * 100 + tempStressBp - 1) / tempStressBp;
        }
        if (facilityBp > 0 && facilityBp != 100) {
            remaining = (remaining * 100 + facilityBp - 1) / facilityBp;
        }
        if (neighborBp > 0 && neighborBp != 100) {
            remaining = (remaining * 100 + neighborBp - 1) / neighborBp;
        }
        if (continuousBp > 0 && continuousBp != 100) {
            remaining = (remaining * 100 + continuousBp - 1) / continuousBp;
        }
        if (familyBp > 0 && familyBp != 100) {
            remaining = (remaining * 100 + familyBp - 1) / familyBp;
        }
        if (growthBp > 0 && growthBp != 100) {
            remaining = (remaining * 100 + growthBp - 1) / growthBp;
        }
        if (anomalyBp > 0 && anomalyBp != 100) {
            remaining = (remaining * 100 + anomalyBp - 1) / anomalyBp;
        }
        long[] minutesLeft = {0};
        // 今日剩余的天气事件段先行(霜冻停走 / 干旱 ×0.7,至明日 0 点),之后回节气速率
        if (weatherEvent != null) {
            LocalDateTime eventEnd = weatherEvent.since().plusDays(1);
            if (now.isBefore(eventEnd)) {
                int solarBp = events == null ? 100 : events.growthBp(now, sheltered);
                int bp = solarBp * weatherEvent.rateBp() / 100;
                long windowMin = minutesBetween(now, eventEnd);
                if (bp <= 0) {
                    minutesLeft[0] += windowMin; // 冻结:时间照走,进度不动
                    now = eventEnd;
                } else if ((long) windowMin * bp / 100 >= remaining) {
                    minutesLeft[0] += (remaining * 100 + bp - 1) / bp;
                    return minutesLeft[0];
                } else {
                    minutesLeft[0] += windowMin;
                    remaining -= (long) windowMin * bp / 100;
                    now = eventEnd;
                }
            }
        }
        if (events == null) {
            return minutesLeft[0] + remaining;
        }
        LocalDateTime t = now;
        int guard = 0;
        while (remaining > 0 && guard++ < 200) {
            LocalDateTime edge = events.nextBoundary(t);
            int bp = events.growthBp(t, sheltered);
            long windowMin = minutesBetween(t, edge);
            if (bp <= 0) {
                minutesLeft[0] += windowMin; // 冻结窗:时间照走,进度不动
                t = edge;
                continue;
            }
            long progressInWindow = windowMin * bp / 100;
            if (progressInWindow >= remaining) {
                minutesLeft[0] += (remaining * 100 + bp - 1) / bp; // 向上取分钟
                remaining = 0;
            } else {
                minutesLeft[0] += windowMin;
                remaining -= progressInWindow;
                t = edge;
            }
        }
        return minutesLeft[0];
    }

    /** 土壤匹配基点(§0.7:偏好 ×1.2 / 兼容 ×1.0 / 错配 ×0.7) */
    public static int soilFactor(List<String> preference, List<String> compatible, String soilType) {
        if (soilType == null) {
            return GardenConst.SOIL_COMPATIBLE_BP;
        }
        if (preference != null && preference.contains(soilType)) {
            return GardenConst.SOIL_PREFERRED_BP;
        }
        if (compatible != null && compatible.contains(soilType)) {
            return GardenConst.SOIL_COMPATIBLE_BP;
        }
        return GardenConst.SOIL_MISMATCH_BP;
    }

    /** 季节倍率基点(§7:本命 1.0~1.3 / 逆季 0.2~0.4;室内软化取下限;大棚免疫) */
    public static int seasonFactor(List<String> seasons, int seasonMultBp, int offSeasonMultBp,
                                   String season, String venueCode, boolean indoor) {
        if ("GREENHOUSE".equals(venueCode)) {
            return GardenConst.GREENHOUSE_SEASON_BP;
        }
        if (GardenSeason.isAllSeason(seasons) || GardenSeason.inSeason(seasons, season)) {
            return seasonMultBp;
        }
        int off = offSeasonMultBp;
        if (indoor) {
            int floor = "TERRARIUM".equals(venueCode)
                    ? GardenConst.TERRARIUM_OFF_SEASON_FLOOR_BP
                    : GardenConst.INDOOR_OFF_SEASON_FLOOR_BP;
            off = Math.max(off, floor);
        }
        return off;
    }

    /**
     * 设施成长倍子(玩法稿 §14.4):保温棚冬季 ×1.25,其余设施/其余季节 = 100。
     * 设施效果码写在内容表,facility=GREENHOUSE 是唯一带成长加成的 P1 设施;
     * winterGrowthBp 由内容表给(缺省/0 视作 100),这样调数值不必改代码。
     */
    public static int facilityGrowthBp(String facility, String season, int winterGrowthBp) {
        if (facility == null || !"GREENHOUSE".equals(facility) || !GardenSeason.WINTER.equals(season)) {
            return 100;
        }
        return winterGrowthBp <= 0 ? 100 : winterGrowthBp;
    }

    /** 两个基点乘子相乘(向下取整 /100;任一 ≤0 视作 100,拿来拼图鉴 × 食谱这类独立乘子) */
    public static int combineBp(int a, int b) {
        return (Math.max(1, a) * Math.max(1, b)) / 100;
    }

    /**
     * 施肥实付成本(玩法稿 §14.4 堆肥箱:成本 × 基点,四舍五入到整园币)。
     * costBp 由内容表给(60 = −40%,15 → 9);缺省/非正/≥100 = 原价(只许打折不许加价)。
     */
    public static int fertilizeCost(int baseCost, int costBp) {
        if (baseCost <= 0 || costBp <= 0 || costBp >= 100) {
            return Math.max(0, baseCost);
        }
        return Math.max(0, (baseCost * costBp + 50) / 100);
    }

    /** 收获产量(§10:区间中值 × 土壤匹配,整数四舍五入) */
    public static int yieldAmount(int yieldMin, int yieldMax, int soilBp) {
        int sum = Math.max(0, yieldMin) + Math.max(0, yieldMax);
        return (sum * soilBp + 100) / 200;
    }

    /** 参考卖价(§7:错季 ×0.5;收获入账 FR-15 用;节气卖价事件由调用方再乘 priceBp) */
    public static int sellPrice(int fruitPrice, boolean inSeason) {
        if (inSeason) {
            return fruitPrice;
        }
        return (fruitPrice * GardenConst.OFF_SEASON_PRICE_BP + 50) / 100;
    }

    /**
     * 系统收购回收额 = 单价 × 数量 × 三个 bp 因子(节气卖价 / 整批 / 短效增益)。
     *
     * <p>除数是 {@code 100^3 = 1_000_000}(正好三个 bp 因子),**只在这最后一处四舍五入一次**。
     * 2026-11-29 修掉的真缺陷:分母误按四个因子写成 {@code 100^4},回收额被再砍 100 倍,
     * 12 币的卖单算成 0 币。抽成纯函数是为了让这个比例永远只有一个出处。
     */
    public static int sellCoins(int unitPrice, int qty, int priceBp, int batchBp, int buffBp) {
        final long scale = 1_000_000L; // 100 × 100 × 100
        long raw = (long) unitPrice * qty * priceBp * batchBp * buffBp;
        return (int) ((raw + scale / 2) / scale);
    }

    private static long minutesBetween(LocalDateTime a, LocalDateTime b) {
        if (b.isBefore(a)) {
            return 0;
        }
        return Duration.between(a, b).toMinutes();
    }
}
