package com.ihomy.homestead.core;

import java.util.List;

/** 小院素材阶位，精修仍使用第九阶。 */
public final class HomesteadTier {
    public static final List<Integer> LEVELS = List.of(1, 13, 25, 37, 50, 62, 75, 88, 100);

    private HomesteadTier() {
    }

    public static int equipmentBand(int level) {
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
