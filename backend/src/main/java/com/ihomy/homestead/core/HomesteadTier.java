package com.ihomy.homestead.core;

import java.util.List;

/** 小院素材阶位，精修仍使用第九阶。 */
public final class HomesteadTier {
    public static final List<Integer> LEVELS = List.of(1, 13, 25, 37, 50, 62, 75, 88, 100);

    private HomesteadTier() {
    }

    /**
     * 装备工艺台阶 1/3/5/7/9：一步研习解锁「素材阶 ≤ 台阶」的全部蓝本。
     * 向上取档，保证每一档都真有新装备可造（二阶装备要 T3、四阶要 T5…）。
     */
    public static int equipmentBand(int level) {
        int tier = of(level);
        return tier >= 8 ? 9 : tier >= 6 ? 7 : tier >= 4 ? 5 : tier >= 2 ? 3 : 1;
    }

    /** 探险掉落池仍按旧三档（1/4/7）归组，与工艺台阶解耦。 */
    public static int dropBand(int level) {
        int tier = of(level);
        return tier >= 9 ? 9 : tier >= 7 ? 7 : tier >= 4 ? 4 : 1;
    }

    public static int of(int level) {
        for (int index = LEVELS.size() - 1; index > 0; index--) {
            if (level >= LEVELS.get(index)) {
                return index + 1;
            }
        }
        return 1;
    }
}
