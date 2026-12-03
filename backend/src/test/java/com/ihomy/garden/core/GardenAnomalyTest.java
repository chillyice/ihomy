package com.ihomy.garden.core;

import com.ihomy.garden.content.AnomalyDef;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 作物状态异常纯函数单测(玩法稿 §8.2「软失败:会病不会死」)。
 *
 * <p>守四件事:①五条判据的边界;②压制/免疫(甲虫屋、修枝、驱虫剂)一律让虫害不判;
 * ③同一株只取**最重一项**进成长链(徽章仍可多项,不叠乘);④锦化是「无负向时的奖励」,不是补偿。
 * 全部固定时刻,不依赖真实天气与数据库。
 */
class GardenAnomalyTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 6, 10);
    private static final LocalDateTime NOW = TODAY.atTime(12, 0);

    // ---- 内容表五条(与 content/anomalies.json 同值) ----

    private static AnomalyDef def(String code, String tone, int growthBp, int yieldBp,
                                  Integer nonClearDays, Integer sunIdleHours, Integer tempMaxC,
                                  Integer tempMinC, Integer rainDays, Integer afterRainHours,
                                  Integer durationHours, Integer careWithinHours, Integer careMin) {
        return new AnomalyDef(code, code, tone, growthBp, yieldBp, nonClearDays, sunIdleHours,
                tempMaxC, tempMinC, rainDays, afterRainHours, durationHours, careWithinHours, careMin,
                code + " 解法");
    }

    private static List<AnomalyDef> defs() {
        return List.of(
                def("ETIOLE", "NEGATIVE", 100, 70, 2, 48, null, null, null, null, null, null, null),
                def("SCORCH", "NEGATIVE", 60, 80, null, null, 35, null, null, null, null, null, null),
                def("ROOT_ROT", "NEGATIVE", 50, 80, null, null, null, null, null, 24, null, null, null),
                def("PEST", "NEGATIVE", 80, 80, null, null, 32, 25, 2, null, null, null, null),
                def("CHIMERA", "POSITIVE", 115, 120, null, null, null, null, null, null, 72, 24, 3));
    }

    // ---- 输入构造 ----

    private static GardenAnomaly.WeatherDay day(int minusDays, String condition, Integer max, Integer min) {
        return new GardenAnomaly.WeatherDay(TODAY.minusDays(minusDays), condition, max, min);
    }

    /** 通用上下文:露天无设施,今天晴,昨夜晒过太阳(避免默认踩到徒长) */
    private static class CtxBuilder {
        List<GardenAnomaly.WeatherDay> history = new ArrayList<>();
        boolean outdoor = true;
        String facility;
        LocalDateTime plantedAt = NOW.minusDays(10);
        LocalDateTime lastSunAt = NOW.minusHours(2);
        LocalDateTime lastWateredAt = NOW.minusHours(3);
        List<LocalDateTime> careTimes = List.of();
        LocalDateTime pestClearedUntil;

        CtxBuilder history(GardenAnomaly.WeatherDay... days) {
            this.history = List.of(days);
            return this;
        }

        CtxBuilder outdoor(boolean v) {
            this.outdoor = v;
            return this;
        }

        CtxBuilder facility(String v) {
            this.facility = v;
            return this;
        }

        CtxBuilder lastSunAt(LocalDateTime v) {
            this.lastSunAt = v;
            return this;
        }

        CtxBuilder lastWateredAt(LocalDateTime v) {
            this.lastWateredAt = v;
            return this;
        }

        CtxBuilder careTimes(LocalDateTime... times) {
            this.careTimes = List.of(times);
            return this;
        }

        CtxBuilder pestClearedUntil(LocalDateTime v) {
            this.pestClearedUntil = v;
            return this;
        }

        GardenAnomaly.Ctx build() {
            return new GardenAnomaly.Ctx(history, outdoor, facility, plantedAt, lastSunAt, lastWateredAt,
                    careTimes, pestClearedUntil, NOW);
        }
    }

    private static CtxBuilder ctx() {
        return new CtxBuilder();
    }

    private static List<String> codes(GardenAnomaly.Result r) {
        return r.states().stream().map(GardenAnomaly.StateView::code).toList();
    }

    // ---- 徒长 ----

    @Test
    void 徒长_连续两天不见晴且四十八小时没晒太阳才判() {
        GardenAnomaly.Result r = GardenAnomaly.evaluate(defs(), ctx()
                .history(day(1, "cloud", 24, 18), day(0, "cloud", 25, 19))
                .lastSunAt(NOW.minusHours(49))
                .build());
        assertEquals(List.of("ETIOLE"), codes(r), "两天非晴 + 49h 没晒 → 徒长");
        assertEquals(100, r.growthBp());
        assertEquals(70, r.yieldBp());
    }

    @Test
    void 徒长_只阴一天或不到四十八小时不判() {
        assertTrue(GardenAnomaly.evaluate(defs(), ctx()
                .history(day(1, "clear", 26, 18), day(0, "cloud", 25, 19))
                .lastSunAt(NOW.minusHours(60))
                .build()).states().isEmpty(), "今天才阴,不够两天");
        assertTrue(GardenAnomaly.evaluate(defs(), ctx()
                .history(day(1, "rain", 22, 18), day(0, "rain", 21, 17))
                .lastSunAt(NOW.minusHours(20))
                .lastWateredAt(null)
                .build()).states().isEmpty(), "两天没晴但 20h 前刚晒过,不判徒长");
    }

    @Test
    void 徒长_没晒过太阳就从播种时刻起算() {
        GardenAnomaly.Result r = GardenAnomaly.evaluate(defs(), ctx()
                .history(day(1, "cloud", 24, 18), day(0, "cloud", 24, 18))
                .lastSunAt(null)
                .build());
        assertEquals(List.of("ETIOLE"), codes(r), "null 晒太阳时刻退到播种 10 天前");
    }

    // ---- 灼叶 ----

    @Test
    void 灼叶_露天晴天三十五度直晒才判_遮阳棚与室内免疫() {
        GardenAnomaly.Result hot = GardenAnomaly.evaluate(defs(), ctx()
                .history(day(0, "clear", 36, 26))
                .build());
        assertEquals(List.of("SCORCH"), codes(hot));
        assertEquals(60, hot.growthBp());
        assertEquals(80, hot.yieldBp());

        assertTrue(GardenAnomaly.evaluate(defs(), ctx()
                .history(day(0, "clear", 36, 26)).facility("SHADE").build()).states().isEmpty(),
                "遮阳棚免疫灼叶");
        assertTrue(GardenAnomaly.evaluate(defs(), ctx()
                .history(day(0, "clear", 36, 26)).outdoor(false).build()).states().isEmpty(),
                "室内不判灼叶");
        assertTrue(GardenAnomaly.evaluate(defs(), ctx()
                .history(day(0, "clear", 34, 26)).build()).states().isEmpty(),
                "34℃ 不到阈值");
        assertTrue(GardenAnomaly.evaluate(defs(), ctx()
                .history(day(0, "cloud", 36, 26)).build()).states().isEmpty(),
                "不是晴天不判灼叶");
    }

    // ---- 沤根 ----

    @Test
    void 沤根_雨后二十四小时内又浇水才判() {
        GardenAnomaly.Result r = GardenAnomaly.evaluate(defs(), ctx()
                .history(day(1, "rain", 22, 18), day(0, "clear", 26, 18))
                .lastWateredAt(NOW.minusHours(3))
                .build());
        assertEquals(List.of("ROOT_ROT"), codes(r));
        assertEquals(50, r.growthBp());
        assertEquals(80, r.yieldBp());

        assertTrue(GardenAnomaly.evaluate(defs(), ctx()
                .history(day(1, "rain", 22, 18), day(0, "clear", 26, 18))
                .lastWateredAt(NOW.minusHours(30))
                .build()).states().isEmpty(), "雨前浇的水已过 24h 窗口,不判沤根");
    }

    @Test
    void 沤根_没有雨日记录不判() {
        assertTrue(GardenAnomaly.evaluate(defs(), ctx()
                .history(day(0, "clear", 26, 18))
                .lastWateredAt(NOW.minusHours(1))
                .build()).states().isEmpty(), "一直晴天,浇再多也不算沤根");
    }

    // ---- 虫害 ----

    @Test
    void 虫害_连阴雨两天且日均闷热才判_固定百分之八十() {
        GardenAnomaly.Result r = GardenAnomaly.evaluate(defs(), ctx()
                .history(day(2, "rain", 30, 24), day(1, "rain", 31, 25), day(0, "thunder", 32, 26))
                .lastSunAt(NOW.minusHours(1))
                .lastWateredAt(null)   // 连雨天没浇过水,免得同时踩到沤根
                .build());
        assertTrue(codes(r).contains("PEST"), "连雨三天 + 日均 28℃ → 虫害");
        assertEquals(80, r.growthBp(), "虫害固定 ×0.8,不按天累积");
        assertEquals(1, codes(r).stream().filter("PEST"::equals).count(), "只挂一枚虫害徽章");
    }

    @Test
    void 虫害_甲虫屋免疫() {
        assertTrue(GardenAnomaly.evaluate(defs(), ctx()
                .history(day(1, "rain", 31, 25), day(0, "rain", 31, 25))
                .lastSunAt(NOW.minusHours(1))
                .lastWateredAt(null)
                .facility("BEETLE_HOUSE")
                .build()).states().isEmpty(), "甲虫屋把虫害挡掉");
    }

    @Test
    void 虫害_修枝或驱虫剂压制到期前不判_到期后恢复() {
        GardenAnomaly.Ctx suppressed = ctx()
                .history(day(1, "rain", 31, 25), day(0, "rain", 31, 25))
                .lastSunAt(NOW.minusHours(1))
                .lastWateredAt(null)
                .pestClearedUntil(NOW.plusHours(6))
                .build();
        assertEquals(List.of(), codes(GardenAnomaly.evaluate(defs(), suppressed)), "压制到期前不判虫害");

        GardenAnomaly.Ctx expired = ctx()
                .history(day(1, "rain", 31, 25), day(0, "rain", 31, 25))
                .lastSunAt(NOW.minusHours(1))
                .lastWateredAt(null)
                .pestClearedUntil(NOW.minusMinutes(1))
                .build();
        assertEquals(List.of("PEST"), codes(GardenAnomaly.evaluate(defs(), expired)), "压制过期又连雨 → 虫害回来");
    }

    @Test
    void 虫害_日均不在闷热区间不判() {
        assertTrue(GardenAnomaly.evaluate(defs(), ctx()
                .history(day(1, "rain", 20, 14), day(0, "rain", 20, 14))
                .lastSunAt(NOW.minusHours(1))
                .lastWateredAt(null)
                .build()).states().isEmpty(), "连雨但凉(日均 17℃),不判虫害");
        assertTrue(GardenAnomaly.evaluate(defs(), ctx()
                .history(day(1, "rain", 38, 33), day(0, "rain", 38, 33))
                .lastSunAt(NOW.minusHours(1))
                .lastWateredAt(null)
                .build()).states().isEmpty(), "太热(日均 35℃)也不在虫害区间,交给灼叶");
    }

    // ---- 最重单项 ----

    @Test
    void 多条负向同时命中_徽章全显示_成长链只取最重一项() {
        // 晴天 36℃ 露天(灼叶 60) + 昨夜下雨今天又浇(沤根 50):两枚徽章,乘子取 50
        GardenAnomaly.Result r = GardenAnomaly.evaluate(defs(), ctx()
                .history(day(1, "rain", 22, 18), day(0, "clear", 36, 26))
                .lastWateredAt(NOW.minusHours(2))
                .build());
        assertEquals(List.of("SCORCH", "ROOT_ROT"), codes(r), "两枚徽章都挂出来");
        assertEquals(50, r.growthBp(), "乘子只取最重(沤根 0.5),不叠乘");
        assertEquals(80, r.yieldBp());
        assertEquals("ROOT_ROT", r.worstCode());
        assertTrue(r.hasNegative());
    }

    @Test
    void 今天天气缺测_依赖天气的状态一律不判() {
        GardenAnomaly.Result r = GardenAnomaly.evaluate(defs(), ctx()
                .history(day(1, "rain", 31, 25))
                .lastSunAt(NOW.minusHours(1))
                .lastWateredAt(null)
                .build());
        assertTrue(r.states().isEmpty(), "今天没测到天气,连雨天数算 0(不猜)");
    }

    // ---- 锦化 ----

    @Test
    void 锦化_无负向且本茬照料三次时正向生效七十二小时() {
        GardenAnomaly.Result r = GardenAnomaly.evaluate(defs(), ctx()
                .history(day(0, "clear", 26, 18))
                .careTimes(NOW.minusDays(3), NOW.minusDays(2), NOW.minusHours(1))
                .build());
        assertEquals(List.of("CHIMERA"), codes(r));
        assertEquals(115, r.growthBp());
        assertEquals(120, r.yieldBp());
        assertNull(r.worstCode(), "锦化不算负向");
        assertFalse(r.hasNegative());
    }

    @Test
    void 锦化_第三次照料超过七十二小时或最近一次超过二十四小时就不再生效() {
        assertTrue(GardenAnomaly.evaluate(defs(), ctx()
                .history(day(0, "clear", 26, 18))
                .careTimes(NOW.minusDays(6), NOW.minusDays(5), NOW.minusHours(73))
                .build()).states().isEmpty(), "第三次照料在 73h 前,窗口已过");

        assertTrue(GardenAnomaly.evaluate(defs(), ctx()
                .history(day(0, "clear", 26, 18))
                .careTimes(NOW.minusDays(3), NOW.minusDays(2), NOW.minusHours(30))
                .build()).states().isEmpty(), "最近一次照料在 30h 前,人已经不在了");
    }

    @Test
    void 锦化_有负向时不出现_它是奖励不是补偿() {
        GardenAnomaly.Result r = GardenAnomaly.evaluate(defs(), ctx()
                .history(day(0, "clear", 36, 26))
                .careTimes(NOW.minusDays(3), NOW.minusDays(2), NOW.minusHours(1))
                .build());
        assertEquals(List.of("SCORCH"), codes(r), "灼叶在身就不给锦化");
        assertEquals(60, r.growthBp(), "乘子仍是灼叶的,不是 115 与 60 中取大");
    }

    @Test
    void 空输入返回中性() {
        GardenAnomaly.Result r = GardenAnomaly.evaluate(null, null);
        assertEquals(100, r.growthBp());
        assertEquals(100, r.yieldBp());
        assertTrue(r.states().isEmpty());
    }

    // ---- 修枝时长(内容表) ----

    @Test
    void 修枝时长随剪刀等级线性增长() {
        AnomalyDef.Prune prune = new AnomalyDef.Prune(24, 6, "test");
        assertEquals(24, prune.clearHours(1));
        assertEquals(30, prune.clearHours(2));
        assertEquals(48, prune.clearHours(5));
        assertEquals(24, prune.clearHours(0), "0 级不该出现(服务层已拦),算式上按 1 级兜底");
    }
}
