package com.ihomy.homestead.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 九宫格站位:slot = row * 3 + col,row 0 是最上行,col 0 是最靠近玩家的一列(敌人在右、面朝左)。
 * 放置只由种子决定(服务端与回放同一结果),目标选择按「列优先、列内自上而下」。
 * 1v1 固定中宫(4),前端仍按单列渲染;1vN 才真正用到九格。
 */
public final class HomesteadFormation {

    public static final int SLOTS = 9;
    public static final int CENTER = 4;

    /** 技能作用形态;SINGLE 是缺省,单体列优先取最前一只 */
    public enum Shape {
        SINGLE, COLUMN, ROW, ALL;

        public static Shape of(String raw) {
            if (raw == null || raw.isBlank()) {
                return SINGLE;
            }
            try {
                return valueOf(raw.trim().toUpperCase(java.util.Locale.ROOT));
            } catch (IllegalArgumentException unknown) {
                return SINGLE;
            }
        }
    }

    private HomesteadFormation() {}

    /** 没有指定首领时为普通一波 */
    public static int[] place(long seed, int count) {
        return place(seed, count, -1);
    }

    /**
     * 确定性放置:count 只怪分到九格且互不重复;bossIndex 固定中宫;
     * count>=2 时至少一只落在 col 0(面向玩家的一列),其余按种子洗牌。
     */
    public static int[] place(long seed, int count, int bossIndex) {
        int n = Math.clamp(count, 0, SLOTS);
        int[] slots = new int[n];
        if (n == 0) {
            return slots;
        }
        if (n == 1) {
            slots[0] = CENTER;
            return slots;
        }
        boolean[] used = new boolean[SLOTS];
        int boss = bossIndex >= 0 && bossIndex < n ? bossIndex : -1;
        if (boss >= 0) {
            slots[boss] = CENTER;
            used[CENTER] = true;
        }
        int front = 0;
        while (front < n && front == boss) {
            front++;
        }
        if (front < n) {
            int[] frontSlots = {0, 3, 6};
            int col0 = frontSlots[(int) Long.remainderUnsigned(HomesteadEngine.mix64(seed ^ 0x51ED270B5F1C6E1L), 3)];
            slots[front] = col0;
            used[col0] = true;
        }
        var pool = new ArrayList<Integer>(SLOTS);
        for (int slot = 0; slot < SLOTS; slot++) {
            if (!used[slot]) {
                pool.add(slot);
            }
        }
        for (int i = pool.size() - 1; i > 0; i--) {
            int j = (int) Long.remainderUnsigned(HomesteadEngine.mix64(seed + i * 0x9E3779B97F4A7C15L), i + 1);
            Integer swap = pool.get(i);
            pool.set(i, pool.get(j));
            pool.set(j, swap);
        }
        int cursor = 0;
        for (int i = 0; i < n; i++) {
            if (i == boss || i == front) {
                continue;
            }
            slots[i] = pool.get(cursor++);
        }
        return slots;
    }

    /** 非法槽位一律归中宫,老调用方(单只怪)不用关心站位 */
    public static int slot(int slot) {
        return slot >= 0 && slot < SLOTS ? slot : CENTER;
    }

    /** 列优先、列内自上而下的比较键:越靠玩家(列小)、越靠上(行小)越先 */
    public static int order(int slot) {
        int row = slot / 3;
        int col = slot % 3;
        return col * 3 + row;
    }

    public static int column(int slot) { return slot % 3; }

    public static int row(int slot) { return slot / 3; }

    /**
     * 按形态选目标,返回 roster 下标(与 slots 同序),自动跳过阵亡。
     * SINGLE 取最前一只;COLUMN 取最前有人的整列;ROW 取最上方的整行;ALL 取全部。
     */
    public static List<Integer> targets(int[] slots, boolean[] alive, Shape shape) {
        var order = new ArrayList<Integer>(slots.length);
        for (int i = 0; i < slots.length; i++) {
            if (alive == null || i >= alive.length || alive[i]) {
                order.add(i);
            }
        }
        order.sort(Comparator.comparingInt(index -> order(slots[index])));
        if (order.isEmpty()) {
            return List.of();
        }
        if (shape == null || shape == Shape.SINGLE) {
            return List.of(order.getFirst());
        }
        if (shape == Shape.ALL) {
            return List.copyOf(order);
        }
        if (shape == Shape.COLUMN) {
            int frontColumn = column(slots[order.getFirst()]);
            return order.stream().filter(index -> column(slots[index]) == frontColumn).toList();
        }
        int frontRow = order.stream().mapToInt(index -> row(slots[index])).min().orElse(0);
        return order.stream().filter(index -> row(slots[index]) == frontRow).toList();
    }
}
