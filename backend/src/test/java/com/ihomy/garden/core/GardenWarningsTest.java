package com.ihomy.garden.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 灾害预警单测(玩法稿 §8.4)。
 *
 * <p>两条铁律要在这里守住:只给对策不给恐慌(文案报块数与总价,不报损失)、
 * 只报玩家买得到的解法(抗寒剂要薰衣草,没到阶段不提);再加「一天一条」由调用方打卡。
 */
class GardenWarningsTest {

    @Test
    void 霜冻的三个前置缺一不报() {
        assertNull(GardenWarnings.frost(null, 3, 120, false), "没有最低温预报 → 不判(不许瞎报)");
        assertNull(GardenWarnings.frost(6, 3, 120, false), "最低温 > 0 → 不霜冻");
        assertNull(GardenWarnings.frost(-3, 0, 120, false), "没有露天地块在种 → 不报");
        assertNull(GardenWarnings.frost(0, -1, 120, false), "负数块数是脏数据,不报");
    }

    @Test
    void 霜冻报块数与明码标价() {
        GardenWarnings.Warning w = GardenWarnings.frost(-2, 3, 120, false);
        assertNotNull(w);
        assertEquals(GardenWarnings.FROST, w.code());
        assertEquals(3, w.plotCount(), "只报几块地,不报损失");
        assertEquals(360, w.solutionPrice(), "总价 = 单价 × 块数,数字不藏");
        assertEquals("GREENHOUSE", w.solutionCode());
        assertTrue(w.text().contains("-2"));
        assertTrue(w.text().contains("360"));
        assertNull(w.extraHint(), "没解锁薰衣草 → 不提抗寒剂");
    }

    @Test
    void 抗寒剂只在能造出来时才提() {
        GardenWarnings.Warning w = GardenWarnings.frost(-2, 1, 120, true);
        assertEquals("或用抗寒剂(薰衣草 ×1)", w.extraHint());
        assertTrue(w.text().contains("抗寒剂"));
    }

    @Test
    void 干旱要同时满足缺水和晴天() {
        assertNull(GardenWarnings.drought(2, false), "下雨天不提醒——天在浇");
        assertNull(GardenWarnings.drought(0, true));
        GardenWarnings.Warning w = GardenWarnings.drought(2, true);
        assertNotNull(w);
        assertEquals(GardenWarnings.DROUGHT, w.code());
        assertEquals(2, w.plotCount());
        assertEquals(0, w.solutionPrice(), "浇水不要钱,文案就是解法");
        assertNull(w.solutionCode());
    }

    @Test
    void 两条合并成今晚照料清单() {
        GardenWarnings.Warning frost = GardenWarnings.frost(-1, 2, 100, false);
        GardenWarnings.Warning drought = GardenWarnings.drought(4, true);
        GardenWarnings.Warning merged = GardenWarnings.merge(frost, drought);
        assertEquals("FROST+DROUGHT", merged.code());
        assertEquals("今晚照料清单", merged.title());
        assertEquals(6, merged.plotCount(), "块数相加,玩家按 6 块地准备");
        assertEquals(200, merged.solutionPrice(), "只有盖棚花钱,浇水不花钱");
        assertTrue(merged.text().contains("4"));
    }

    @Test
    void 只有一条时原样返回() {
        GardenWarnings.Warning frost = GardenWarnings.frost(-1, 2, 100, false);
        GardenWarnings.Warning drought = GardenWarnings.drought(1, true);
        assertEquals(frost, GardenWarnings.merge(frost, null));
        assertEquals(drought, GardenWarnings.merge(null, drought));
        assertNull(GardenWarnings.merge(null, null));
    }
}
