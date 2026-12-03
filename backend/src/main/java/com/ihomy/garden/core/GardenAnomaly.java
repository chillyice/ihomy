package com.ihomy.garden.core;

import com.ihomy.garden.content.AnomalyDef;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 作物状态异常纯函数(玩法稿 §8.2「软失败:会病不会死」)。
 *
 * <p>五条状态全部读时推导、零存储:
 * <ul>
 *   <li><b>徒长 ETIOLE</b>:连续 ≥2 天不见晴 + ≥48h 没晒太阳 → 成长 ×1.0 / 产量 −30%;</li>
 *   <li><b>灼叶 SCORCH</b>:当日最高温 ≥35℃ + 晴 + 露天且没遮阳棚 → ×0.6 / −20%;</li>
 *   <li><b>沤根 ROOT_ROT</b>:雨后又浇了一遍(最近雨日起 24h 内浇过水)→ ×0.5 / −20%;</li>
 *   <li><b>虫害 PEST</b>:闷热(日均 25–32℃)+ 连阴雨 ≥2 天 → ×0.8 / −20%(固定,不按天累积);
 *       甲虫屋免疫、修枝/驱虫剂各压一段时间;</li>
 *   <li><b>锦化 CHIMERA</b>:无任何负向 + 最近 24h 照料过 + 本茬满 3 次照料 → 72h 内 ×1.15 / +20%。</li>
 * </ul>
 *
 * <p><b>同一株只取最重的一项负向进成长链</b>(徽章可同时显示多项):连阴 + 高温 + 虫害叠乘会把苗打停,
 * 而这不是「软失败」该有的手感。锦化只在完全没有负向时出现——它是照料得法的奖励,不是惩罚的补偿。
 */
public final class GardenAnomaly {

    public static final String ETIOLE = "ETIOLE";
    public static final String SCORCH = "SCORCH";
    public static final String ROOT_ROT = "ROOT_ROT";
    public static final String PEST = "PEST";
    public static final String CHIMERA = "CHIMERA";

    /** 设施效果码:甲虫屋 */
    public static final String FACILITY_PEST_IMMUNE = "BEETLE_HOUSE";
    /** 设施效果码:遮阳棚 */
    public static final String FACILITY_SHADE = "SHADE";

    private GardenAnomaly() {
    }

    /**
     * 一天天气(家庭天气历史的一行)。condition ∈ clear/cloud/rain/snow/fog/thunder;
     * tempMaxC/tempMinC 缺测为 null(不判依赖它的状态)。
     */
    public record WeatherDay(LocalDate date, String condition, Integer tempMaxC, Integer tempMinC) {
        public boolean clear() {
            return "clear".equals(condition);
        }

        /** 雨雪雷:都算「天在浇水」这一类 */
        public boolean rainLike() {
            return "rain".equals(condition) || "snow".equals(condition) || "thunder".equals(condition);
        }

        Integer tempMean() {
            if (tempMaxC == null || tempMinC == null) {
                return null;
            }
            return (tempMaxC + tempMinC) / 2;
        }
    }

    /**
     * 判定输入:history 须按日期升序、可含今天(缺今天 = 天气没测到,依赖天气的状态不判);
     * careTimes 是本茬的照料时刻(升序,来自 garden_log 的 WATER/SUN/FERTILIZE 行)。
     */
    public record Ctx(
            List<WeatherDay> history,
            boolean outdoor,
            String facility,
            LocalDateTime plantedAt,
            LocalDateTime lastSunAt,
            LocalDateTime lastWateredAt,
            List<LocalDateTime> careTimes,
            /** 驱虫压制到期时刻(修枝 / 驱虫剂写;null 或已过期 = 不压制) */
            LocalDateTime pestClearedUntil,
            LocalDateTime now) {
    }

    /** 一条状态的展示视图(panel 徽章:solverText 是给玩家的那句解法) */
    public record StateView(String code, String name, String tone, int growthBp, int yieldBp,
                            String solverText) {
    }

    /** 判定结果:states = 全部命中的徽章;growthBp/yieldBp = 进成长链与产量链的那一根 */
    public record Result(List<StateView> states, int growthBp, int yieldBp, String worstCode) {
        public boolean hasNegative() {
            return worstCode != null;
        }

        public static Result none() {
            return new Result(List.of(), 100, 100, null);
        }
    }

    /**
     * 判定一株作物的状态。
     *
     * @param defs 内容表 states(顺序即展示顺序,负向在前)
     */
    public static Result evaluate(List<AnomalyDef> defs, Ctx ctx) {
        if (defs == null || defs.isEmpty() || ctx == null || ctx.now() == null) {
            return Result.none();
        }
        LocalDate today = ctx.now().toLocalDate();
        WeatherDay todayWeather = dayOf(ctx.history(), today);
        int nonClearStreak = streak(ctx.history(), today, false);
        int rainStreak = streak(ctx.history(), today, true);
        LocalDateTime latestRainStart = latestRainStart(ctx.history(), today);
        boolean pestImmune = FACILITY_PEST_IMMUNE.equals(ctx.facility());
        boolean shade = FACILITY_SHADE.equals(ctx.facility());
        boolean pestSuppressed = ctx.pestClearedUntil() != null && ctx.now().isBefore(ctx.pestClearedUntil());

        List<StateView> states = new ArrayList<>();
        AnomalyDef worst = null;
        for (AnomalyDef def : defs) {
            if (def.negative()) {
                if (!applies(def, ctx, todayWeather, nonClearStreak, rainStreak, latestRainStart,
                        pestImmune, shade, pestSuppressed)) {
                    continue;
                }
                states.add(new StateView(def.code(), def.name(), def.tone(),
                        def.growthBpOr100(), def.yieldBpOr100(), def.solverText()));
                if (worst == null || heavier(def, worst)) {
                    worst = def;
                }
            }
        }
        if (worst != null) {
            return new Result(states, worst.growthBpOr100(), worst.yieldBpOr100(), worst.code());
        }
        // 锦化:只在完全没有负向时出现(照料得法的奖励)
        AnomalyDef chimera = byCode(defs, CHIMERA);
        if (chimera != null && chimeraActive(chimera, ctx, today)) {
            states.add(new StateView(chimera.code(), chimera.name(), chimera.tone(),
                    chimera.growthBpOr100(), chimera.yieldBpOr100(), chimera.solverText()));
            return new Result(states, chimera.growthBpOr100(), chimera.yieldBpOr100(), null);
        }
        return new Result(states, 100, 100, null);
    }

    /** 单条状态是否命中(纯判据,便于单测逐条点射) */
    private static boolean applies(AnomalyDef def, Ctx ctx, WeatherDay todayWeather, int nonClearStreak,
                                   int rainStreak, LocalDateTime latestRainStart,
                                   boolean pestImmune, boolean shade, boolean pestSuppressed) {
        switch (def.code() == null ? "" : def.code()) {
            case ETIOLE -> {
                int needDays = def.nonClearDays() == null ? 2 : def.nonClearDays();
                int needIdle = def.sunIdleHours() == null ? 48 : def.sunIdleHours();
                LocalDateTime sunRef = ctx.lastSunAt() != null ? ctx.lastSunAt() : ctx.plantedAt();
                if (sunRef == null) {
                    return false;
                }
                return nonClearStreak >= needDays
                        && !ctx.now().isBefore(sunRef.plusHours(needIdle));
            }
            case SCORCH -> {
                if (!ctx.outdoor() || shade || todayWeather == null || !todayWeather.clear()) {
                    return false;
                }
                Integer max = todayWeather.tempMaxC();
                int need = def.tempMaxC() == null ? 35 : def.tempMaxC();
                return max != null && max >= need;
            }
            case ROOT_ROT -> {
                if (ctx.lastWateredAt() == null || latestRainStart == null) {
                    return false;
                }
                int window = def.afterRainHours() == null ? 24 : def.afterRainHours();
                // 雨后又浇了一遍:上次浇水落在「最近一个雨日 0 点」之后,且在 now 前的 window 小时内
                return ctx.lastWateredAt().isAfter(latestRainStart)
                        && !ctx.lastWateredAt().isBefore(ctx.now().minusHours(window));
            }
            case PEST -> {
                if (pestImmune || pestSuppressed) {
                    return false;
                }
                int needRain = def.rainDays() == null ? 2 : def.rainDays();
                if (rainStreak < needRain) {
                    return false;
                }
                Integer mean = todayWeather == null ? null : todayWeather.tempMean();
                if (mean == null) {
                    return false;
                }
                int lo = def.tempMinC() == null ? 25 : def.tempMinC();
                int hi = def.tempMaxC() == null ? 32 : def.tempMaxC();
                return mean >= lo && mean <= hi;
            }
            default -> {
                return false;
            }
        }
    }

    /** 锦化:无负向 + 最近 careWithinHours 内照料过 + 本茬照料 ≥careMin 次 + 第三次照料在 durationHours 内 */
    private static boolean chimeraActive(AnomalyDef def, Ctx ctx, LocalDate today) {
        List<LocalDateTime> cares = ctx.careTimes();
        int need = def.careMin() == null ? 3 : def.careMin();
        if (cares == null || cares.size() < need) {
            return false;
        }
        LocalDateTime last = cares.get(cares.size() - 1);
        int within = def.careWithinHours() == null ? 24 : def.careWithinHours();
        if (last.isBefore(ctx.now().minusHours(within))) {
            return false;
        }
        LocalDateTime third = cares.get(need - 1);
        int duration = def.durationHours() == null ? 72 : def.durationHours();
        return ctx.now().isBefore(third.plusHours(duration));
    }

    /** 谁更重:成长乘子更低者重;同档比产量乘子;再同档取内容表靠前(先命中先留) */
    private static boolean heavier(AnomalyDef candidate, AnomalyDef current) {
        if (candidate.growthBpOr100() != current.growthBpOr100()) {
            return candidate.growthBpOr100() < current.growthBpOr100();
        }
        return candidate.yieldBpOr100() < current.yieldBpOr100();
    }

    static WeatherDay dayOf(List<WeatherDay> history, LocalDate date) {
        if (history == null) {
            return null;
        }
        for (WeatherDay d : history) {
            if (d != null && date.equals(d.date())) {
                return d;
            }
        }
        return null;
    }

    /**
     * 以今天为终点向前数「连续满足条件」的天数(含今天;今天没测到 = 0,不猜)。
     *
     * @param rainLike true = 数连续雨雪雷;false = 数连续非晴(阴/雨/雪/雾/雷)
     */
    static int streak(List<WeatherDay> history, LocalDate today, boolean rainLike) {
        if (history == null || history.isEmpty()) {
            return 0;
        }
        int count = 0;
        for (LocalDate d = today; ; d = d.minusDays(1)) {
            WeatherDay day = dayOf(history, d);
            if (day == null) {
                break;
            }
            boolean hit = rainLike ? day.rainLike() : !day.clear();
            if (!hit) {
                break;
            }
            count++;
            if (count > 30) {
                break; // 防御:历史再长也不过 30 天
            }
        }
        return count;
    }

    /** 最近一个雨日(含今天)的 0 点;没有雨日 = null */
    static LocalDateTime latestRainStart(List<WeatherDay> history, LocalDate today) {
        if (history == null || history.isEmpty()) {
            return null;
        }
        for (LocalDate d = today; !d.isBefore(today.minusDays(7)); d = d.minusDays(1)) {
            WeatherDay day = dayOf(history, d);
            if (day != null && day.rainLike()) {
                return d.atStartOfDay();
            }
        }
        return null;
    }

    private static AnomalyDef byCode(List<AnomalyDef> defs, String code) {
        for (AnomalyDef d : defs) {
            if (code.equals(d.code())) {
                return d;
            }
        }
        return null;
    }
}
