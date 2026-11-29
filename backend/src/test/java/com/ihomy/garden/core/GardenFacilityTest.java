package com.ihomy.garden.core;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 地块设施单测(玩法稿 §14.4 四件一次性设施)。
 * 四件里只有两件动数值:保温棚冬季 ×1.25、堆肥箱施肥 ×0.6;遮阳棚(DROUGHT_IMMUNE)与支架
 * (SHADE_RELIEF / requires_facility)是服务层的布尔与硬前置,P1 不进核心算术。
 * 硬规定:设施乘子单独一根,不并进 seasonBp——收获判「本命季」用的是 seasonBp == 内容表本命倍率,
 * 并进季节倍率会让冬季大棚里的错季作物被误判成本命季(多给钱)。
 * 固定时刻、确定性,不依赖真实天气。
 */
class GardenFacilityTest {

    private static final List<String> POT = List.of("POT");
    private static final List<String> BOX = List.of("BOX");
    private static final List<String> ALL_SEASONS = List.of("SPRING", "SUMMER", "AUTUMN", "WINTER");

    private static final LocalDateTime PLANTED = LocalDate.of(2026, 11, 26).atTime(9, 0); // 前天 09:00
    private static final LocalDateTime NOW = LocalDate.of(2026, 11, 28).atTime(15, 0);    // 今天 15:00
    private static final LocalDateTime WATERED = LocalDate.of(2026, 11, 28).atTime(9, 0); // 今天 09:00 浇过

    /** CATGRASS 后院(FIELD 错配 70bp、未备 90bp、全季 100bp):54h → prm 3240 → grown 2041 */
    private GardenGrowth.GrowthView eval(int careBoostMinutes, int facilityBp) {
        return GardenGrowth.evaluate(24, POT, BOX, "NORMAL", ALL_SEASONS,
                100, 30, GardenSeason.WINTER, "BACKYARD", false, false, "FIELD",
                PLANTED, WATERED, careBoostMinutes, NOW, null, null, 100, facilityBp);
    }

    @Test
    void 保温棚只在冬季加成() {
        assertEquals(125, GardenGrowth.facilityGrowthBp("GREENHOUSE", GardenSeason.WINTER, 125));
        assertEquals(100, GardenGrowth.facilityGrowthBp("GREENHOUSE", GardenSeason.SPRING, 125));
        assertEquals(100, GardenGrowth.facilityGrowthBp("SHADE", GardenSeason.WINTER, 125));
        assertEquals(100, GardenGrowth.facilityGrowthBp(null, GardenSeason.WINTER, 125));
        // 内容表没配 winter_growth_bp(0/缺省)→ 视作无加成,不因设施码硬编码而白给
        assertEquals(100, GardenGrowth.facilityGrowthBp("GREENHOUSE", GardenSeason.WINTER, 0));
    }

    @Test
    void 设施乘子进成长但不进季节倍率() {
        GardenGrowth.GrowthView base = eval(0, 100);
        assertEquals(2041L, base.progressMinutes());
        assertEquals(100, base.seasonBp());
        assertEquals(100, base.facilityBp());

        GardenGrowth.GrowthView warm = eval(0, 125);
        assertEquals(2551L, warm.progressMinutes()); // 2041 × 1.25
        assertEquals(125, warm.facilityBp(), "设施倍子单独一档,前端可画「棚里长得快」");
        assertEquals(100, warm.seasonBp(), "大棚不得改写季节倍率(否则错季作物被误判本命季)");

        // 照料加成是「加分钟」,不被任何倍子放大(改倍子也只放大现实经过的分钟)
        GardenGrowth.GrowthView boosted = eval(60, 125);
        assertEquals(2611L, boosted.progressMinutes());
    }

    @Test
    void 堆肥箱施肥折价() {
        assertEquals(9, GardenGrowth.fertilizeCost(15, 60), "15 × 0.6 = 9");
        assertEquals(6, GardenGrowth.fertilizeCost(10, 60), "四舍五入到整园币");
        assertEquals(15, GardenGrowth.fertilizeCost(15, 100), "无设施 = 原价");
        assertEquals(15, GardenGrowth.fertilizeCost(15, 0), "基点缺省 = 原价");
        assertEquals(15, GardenGrowth.fertilizeCost(15, 130), "基点上限 100:填错也不许加价");
        assertEquals(0, GardenGrowth.fertilizeCost(0, 60), "不施肥不扣币");
    }
}
