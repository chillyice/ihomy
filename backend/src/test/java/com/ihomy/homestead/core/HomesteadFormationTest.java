package com.ihomy.homestead.core;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 九宫格站位与目标选择:放置确定性/不重复、首领中宫、列优先顺序与四种形态。 */
class HomesteadFormationTest {

    @Test
    void placementIsDeterministicAndUsesUniqueSlots() {
        for (int count = 1; count <= HomesteadFormation.SLOTS; count++) {
            int[] first = HomesteadFormation.place(42L, count);
            int[] again = HomesteadFormation.place(42L, count);
            assertEquals(List.of(box(first)), List.of(box(again)), "同种子同只数结果一致");
            Set<Integer> slots = new HashSet<>();
            for (int slot : first) {
                assertTrue(slot >= 0 && slot < HomesteadFormation.SLOTS, "槽位越界:" + slot);
                assertTrue(slots.add(slot), "槽位重复:" + slot);
            }
            assertEquals(count, slots.size());
            if (count >= 2) {
                assertTrue(slots.stream().anyMatch(slot -> HomesteadFormation.column(slot) == 0),
                        count + " 只时至少一只面向玩家");
            }
        }
    }

    @Test
    void singleFoeAndBossStandInTheCenter() {
        assertEquals(HomesteadFormation.CENTER, HomesteadFormation.place(7L, 1)[0]);
        for (int count = 2; count <= HomesteadFormation.SLOTS; count++) {
            for (int boss = 0; boss < count; boss++) {
                assertEquals(HomesteadFormation.CENTER, HomesteadFormation.place(9L, count, boss)[boss],
                        count + " 只第 " + boss + " 只首领应在中宫");
            }
        }
        assertEquals(HomesteadFormation.CENTER, HomesteadFormation.slot(-3));
        assertEquals(HomesteadFormation.CENTER, HomesteadFormation.slot(99));
    }

    @Test
    void orderIsColumnFirstThenTopDown() {
        // col 0 优先;同列按行;而 slot 本身是行优先编号
        assertEquals(HomesteadFormation.order(0), HomesteadFormation.order(1) - 3);
        assertEquals(HomesteadFormation.order(0), HomesteadFormation.order(3) - 1);
        assertEquals(List.of(0, 3, 6, 1, 4, 7, 2, 5, 8),
                java.util.stream.IntStream.range(0, 9)
                        .boxed()
                        .sorted(java.util.Comparator.comparingInt(HomesteadFormation::order))
                        .toList());
    }

    @Test
    void singleTargetsTheFrontOfTheFormation() {
        int[] slots = {8, 5, 2, 3, 4}; // 乱序上台,只有 slot 3 在 col 0
        boolean[] alive = {true, true, true, true, true};
        // 最前是 col 0 的 slot 3(下标 3)
        assertEquals(List.of(3), HomesteadFormation.targets(slots, alive, HomesteadFormation.Shape.SINGLE));
        // 前排阵亡后顺延到 col 1 里靠上的 slot 4(下标 4)
        alive[3] = false;
        assertEquals(List.of(4), HomesteadFormation.targets(slots, alive, HomesteadFormation.Shape.SINGLE));
        // 全灭返回空表
        java.util.Arrays.fill(alive, false);
        assertTrue(HomesteadFormation.targets(slots, alive, HomesteadFormation.Shape.SINGLE).isEmpty());
    }

    @Test
    void columnHitsTheWholeFrontColumn() {
        int[] slots = {0, 3, 6, 4, 8};
        boolean[] alive = {true, true, true, true, true};
        assertEquals(List.of(0, 1, 2), HomesteadFormation.targets(slots, alive, HomesteadFormation.Shape.COLUMN));
        // col 0 全灭后打 col 1 的 4
        alive[0] = alive[1] = alive[2] = false;
        assertEquals(List.of(3), HomesteadFormation.targets(slots, alive, HomesteadFormation.Shape.COLUMN));
    }

    @Test
    void rowHitsTheWholeTopRow() {
        int[] slots = {0, 1, 2, 4, 8};
        boolean[] alive = {true, true, true, true, true};
        assertEquals(List.of(0, 1, 2), HomesteadFormation.targets(slots, alive, HomesteadFormation.Shape.ROW));
        alive[1] = false;
        assertEquals(List.of(0, 2), HomesteadFormation.targets(slots, alive, HomesteadFormation.Shape.ROW));
        alive[0] = alive[2] = false;
        assertEquals(List.of(3), HomesteadFormation.targets(slots, alive, HomesteadFormation.Shape.ROW));
    }

    @Test
    void allHitsEveryAliveFoeInColumnOrder() {
        int[] slots = {8, 0, 4, 3};
        boolean[] alive = {true, true, false, true};
        assertEquals(List.of(1, 3, 0),
                HomesteadFormation.targets(slots, alive, HomesteadFormation.Shape.ALL));
    }

    @Test
    void randomSeedsStayInsideTheGrid() {
        var random = new Random(1L);
        for (int round = 0; round < 200; round++) {
            int count = 1 + random.nextInt(HomesteadFormation.SLOTS);
            int[] slots = HomesteadFormation.place(random.nextLong(), count);
            Set<Integer> unique = new HashSet<>();
            for (int slot : slots) {
                assertTrue(unique.add(slot));
            }
        }
    }

    private static String box(int[] slots) {
        return java.util.Arrays.toString(slots);
    }
}
