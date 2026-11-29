package com.ihomy.garden.core;

import com.ihomy.garden.content.IntercropDef;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 邻作单测(玩法稿 §6.1)。
 *
 * <p>四条规则各自独立、可叠加,再统一钳制到 [−20%, +15%]:
 * 伴生对 +8(双方都拿)、固氮 +8(一固氮一非固氮才成立)、化感只压邻居、遮荫只压矮秆(支架抵消)。
 * 播种时结算并冻结,所以这里的输出直接就是落库的 neighbor_bp。
 */
class GardenIntercropTest {

    private static final List<String> ALL_SEASONS = List.of("SPRING", "SUMMER", "AUTUMN", "WINTER");

    /** 手搓一份最小规则表:伴生 TOMATO+BASIL、固氮 BEET/SOY、化感 MINT −10、遮荫 CORN −8(支架 TRELLIS 抵消) */
    private static final IntercropDef DEF = new IntercropDef(
            new IntercropDef.Clamp(-20, 15),
            8,
            List.of(new IntercropDef.Pair("TOMATO", "BASIL", "番茄+罗勒")),
            8,
            List.of(new IntercropDef.Code("BEET", null), new IntercropDef.Code("SOY", null)),
            List.of(new IntercropDef.Allelopathy("MINT", -10, "薄荷压邻")),
            new IntercropDef.Shade(-8, "TRELLIS", List.of("CORN"), "高秆遮荫"));

    private static List<GardenIntercrop.Neighbor> nb(String... codes) {
        return java.util.Arrays.stream(codes).map(c -> new GardenIntercrop.Neighbor(c, c)).toList();
    }

    @Test
    void 没有邻居就是中性() {
        GardenIntercrop.Result r = GardenIntercrop.evaluate("TOMATO", List.of(), DEF, null);
        assertEquals(100, r.neighborBp());
        assertEquals(100, r.rawBp());
        assertEquals(0, r.bp());
        assertTrue(r.effects().isEmpty());
        // 规则表缺失(内容没加载)也不崩,按中性处理
        assertEquals(100, GardenIntercrop.evaluate("TOMATO", nb("BASIL"), null, null).neighborBp());
    }

    @Test
    void 伴生对双方都拿加八() {
        assertEquals(108, GardenIntercrop.evaluate("TOMATO", nb("BASIL"), DEF, null).neighborBp());
        assertEquals(108, GardenIntercrop.evaluate("BASIL", nb("TOMATO"), DEF, null).neighborBp(), "反向同样成立");
        assertEquals(115, GardenIntercrop.evaluate("TOMATO", nb("BASIL", "BASIL"), DEF, null).neighborBp(),
                "两盆罗勒原始 +16,钳到上限 +15(钳制管的就是这种叠加)");
        assertEquals(GardenIntercrop.COMPANION,
                GardenIntercrop.evaluate("TOMATO", nb("BASIL"), DEF, null).effects().get(0).code());
    }

    @Test
    void 固氮只对非固氮邻居生效() {
        assertEquals(108, GardenIntercrop.evaluate("CARROT", nb("BEET"), DEF, null).neighborBp(), "胡萝卜挨着甜菜 +8");
        assertEquals(108, GardenIntercrop.evaluate("BEET", nb("CARROT"), DEF, null).neighborBp(), "甜菜自己也拿 +8");
        assertEquals(100, GardenIntercrop.evaluate("BEET", nb("SOY"), DEF, null).neighborBp(),
                "两块固氮地挨着没有额外好处(不叠)");
    }

    @Test
    void 化感只压邻居不压自己() {
        GardenIntercrop.Result carrot = GardenIntercrop.evaluate("CARROT", nb("MINT"), DEF, null);
        assertEquals(90, carrot.neighborBp());
        assertEquals(GardenIntercrop.ALLELOPATHY, carrot.effects().get(0).code());

        GardenIntercrop.Result mint = GardenIntercrop.evaluate("MINT", nb("CARROT"), DEF, null);
        assertEquals(100, mint.neighborBp(), "种薄荷的人自己不受罚");
        assertTrue(mint.effects().isEmpty());
    }

    @Test
    void 遮荫只压矮秆且支架抵消() {
        GardenIntercrop.Result shortOne = GardenIntercrop.evaluate("CARROT", nb("CORN"), DEF, null);
        assertEquals(92, shortOne.neighborBp());
        assertEquals(GardenIntercrop.SHADE, shortOne.effects().get(0).code());

        assertEquals(100, GardenIntercrop.evaluate("CORN", nb("CARROT"), DEF, null).neighborBp(),
                "高秆不被自己遮到");

        GardenIntercrop.Result relieved = GardenIntercrop.evaluate("CARROT", nb("CORN"), DEF, "TRELLIS");
        assertEquals(100, relieved.neighborBp(), "装了支架 → 遮荫这一条抵消");
        assertEquals(GardenIntercrop.SHADE_RELIEF, relieved.effects().get(0).code());
        assertEquals(0, relieved.effects().get(0).bp(), "抵消项按 0 报,不悄悄消失(前端要能说明为什么没掉速)");
    }

    @Test
    void 合计钳制在正负区间内() {
        GardenIntercrop.Result up = GardenIntercrop.evaluate("TOMATO", nb("BASIL", "BASIL", "BASIL"), DEF, null);
        assertEquals(124, up.rawBp(), "原始合计 100 + 8×3");
        assertEquals(115, up.neighborBp(), "钳到 +15%,不让四周全好邻居叠成 +24%");

        GardenIntercrop.Result down = GardenIntercrop.evaluate("CARROT", nb("CORN", "CORN", "CORN", "MINT"), DEF, null);
        assertEquals(66, down.rawBp(), "100 − 8×3 − 10");
        assertEquals(80, down.neighborBp(), "钳到 −20%");
    }

    @Test
    void 成长乘子真进了成长链() {
        // 邻作 × 重茬两根乘子与 100 基数逐位兼容:全 100 时结果与未加这两根时完全一致
        java.time.LocalDateTime planted = java.time.LocalDate.of(2026, 11, 26).atTime(9, 0);
        java.time.LocalDateTime watered = java.time.LocalDate.of(2026, 11, 28).atTime(9, 0);
        java.time.LocalDateTime now = java.time.LocalDate.of(2026, 11, 28).atTime(15, 0);
        GardenGrowth.GrowthView base = GardenGrowth.evaluate(24, List.of("POT"), List.of("BOX"), "NORMAL",
                ALL_SEASONS, 100, 30, GardenSeason.WINTER, "BACKYARD", false, false, "FIELD",
                planted, watered, 0, now, null, null, 100, 100, 100, 100);
        GardenGrowth.GrowthView boosted = GardenGrowth.evaluate(24, List.of("POT"), List.of("BOX"), "NORMAL",
                ALL_SEASONS, 100, 30, GardenSeason.WINTER, "BACKYARD", false, false, "FIELD",
                planted, watered, 0, now, null, null, 100, 100, 115, 85);
        assertEquals(2041L, base.progressMinutes());
        assertEquals(100, base.neighborBp());
        assertEquals(100, base.continuousBp());
        assertEquals((2041L * 115 / 100) * 85 / 100, boosted.progressMinutes(), "邻作 +15% 再吃重茬 ×0.85");
        assertEquals(115, boosted.neighborBp());
        assertEquals(85, boosted.continuousBp());
    }

    @Test
    void 重茬阶梯() {
        assertEquals(100, GardenGrowth.continuousCropBp(0), "首次播种 / 换科");
        assertEquals(85, GardenGrowth.continuousCropBp(1));
        assertEquals(70, GardenGrowth.continuousCropBp(2));
        assertEquals(55, GardenGrowth.continuousCropBp(3));
        assertEquals(55, GardenGrowth.continuousCropBp(9), "3 茬以上一律 0.55,不无限掉");
        assertEquals(100, GardenGrowth.continuousCropBp(-1), "脏数据不惩罚");
    }
}
