package com.ihomy.homestead.core;

import java.util.List;
import java.util.Map;

/** 以已结算的战斗、任务或开箱序号抽取。各奖励独立用种，不消耗普通产出或战斗的随机序列。 */
public final class HomesteadFinds {
    private HomesteadFinds() {}

    public static final int BOOK = 5_000;
    public static final int BOSS_BOOK = 20_000;
    public static final int PATTERN = 20_000;
    public static final int SPECIAL = 30_000;
    public static final int MAX_PPM = 40_000;

    public static int bookPpm(boolean boss, boolean deep, int rareBp) {
        return scaled(boss ? BOSS_BOOK : BOOK, deep, rareBp, 10_000);
    }

    public static int dungeonPpm(int tier, boolean deep, int rareBp, int gearBp) {
        return scaled(tier == 1 ? 10_000 : tier == 4 ? 15_000 : PATTERN, deep, rareBp, gearBp);
    }

    private static int scaled(int base, boolean deep, int rareBp, int gearBp) {
        long chance = (long) base * (deep ? 15 : 10) * Math.max(0, rareBp) / 100_000;
        return (int) Math.min(MAX_PPM, chance * Math.max(0, gearBp) / 10_000);
    }

    public static long draw(long seed, String source) {
        return HomesteadEngine.mix64(seed ^ HomesteadEngine.mix64(source.hashCode()));
    }

    public static boolean hit(long draw, int ppm) {
        return Long.remainderUnsigned(draw, 1_000_000L) < Math.min(ppm, MAX_PPM);
    }

    /** 同次命中只选一张未学图样。额外混合一次，选择候选时不复用命中判断的余数。 */
    public static List<String> learn(Map<String, String> learned, List<String> pool, String source, long draw, int ppm) {
        if (pool.isEmpty() || !hit(draw, ppm)) return List.of();
        var available = pool.stream().filter(code -> !learned.containsKey(code)).distinct().toList();
        if (available.isEmpty()) return List.of();
        int index = (int) Long.remainderUnsigned(HomesteadEngine.mix64(draw), available.size());
        String code = available.get(index);
        learned.put(code, source);
        return List.of(code);
    }
}
