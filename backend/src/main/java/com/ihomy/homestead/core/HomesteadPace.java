package com.ihomy.homestead.core;

import com.ihomy.homestead.content.ActionDef;

import java.util.List;

/** 工作时间按门槛渐进加长。单件收益以原配方计算，战斗和无技能兑换另计。 */
public final class HomesteadPace {
    private static final List<Integer> PERCENT = List.of(100, 100, 115, 135, 165, 200, 230, 260, 290, 320, 350);

    private HomesteadPace() {
    }

    private static int percent(int level) {
        return PERCENT.get(level >= 140 ? 10 : level >= 120 ? 9 : HomesteadTier.of(level) - 1);
    }

    private static int seconds(int base, int level) {
        return Math.toIntExact(Math.ceilDiv((long) base * percent(level), 100L));
    }

    public static ActionDef timed(ActionDef action) {
        int seconds = seconds(action.seconds(), action.level());
        if (action.battle() != null || seconds == action.seconds()) return action;
        return new ActionDef(action.code(), action.skill(), action.name(), action.nameEn(),
                action.level(), seconds, action.xp(), action.inputs(), action.yields(),
                action.rare(), action.rareList(), action.byproduct(), action.battle(),
                action.requireBuilding(), action.requireBuildingLevel());
    }

    /** 老存档的配方尚未按档加时，向上取整后的秒数可精确还原。 */
    public static int originalSeconds(ActionDef action) {
        if (action.battle() != null) return action.seconds();
        return Math.toIntExact((long) action.seconds() * 100L / percent(action.level()));
    }

    public static long serviceMs(int seconds, int tier) {
        return seconds(seconds, HomesteadServiceTime.tierLevel(tier)) * 1_000L;
    }
}
