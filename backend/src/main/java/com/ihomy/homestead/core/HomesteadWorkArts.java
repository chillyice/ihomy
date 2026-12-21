package com.ihomy.homestead.core;

import com.ihomy.homestead.content.*;
import com.ihomy.homestead.core.HomesteadBonus.Bonus;

import java.util.*;

/** Craft and rare effects roll once per completed round, independent of bonus repeats. */
public record HomesteadWorkArts(Bonus craft, Bonus drop) {
    public static final HomesteadWorkArts NONE =
            new HomesteadWorkArts(HomesteadBonus.NONE, HomesteadBonus.NONE);

    public static HomesteadWorkArts find(
            HomesteadContent c, String skill, List<HomesteadBonus.WornGear> worn) {
        if (skill == null) return NONE;
        Bonus craft = HomesteadBonus.NONE, drop = craft;
        Set<String> seen = new HashSet<>();
        for (var piece : worn) {
            EquipmentDef g = c.gear(piece.code());
            if (g == null || !skill.equals(g.line()) || !seen.add(g.code())) continue;
            if ("DROP".equals(g.source())) drop = drop.plus(rare(g.code()));
            else craft = trade(skill);
        }
        return new HomesteadWorkArts(craft, drop);
    }

    public Bonus apply(Bonus base, long roll) {
        if (craft != HomesteadBonus.NONE
                && Long.remainderUnsigned(HomesteadEngine.mix64(roll ^ 0x22f1691L), 8) == 0)
            base = base.plus(craft).capped();
        if (drop != HomesteadBonus.NONE
                && Long.remainderUnsigned(HomesteadEngine.mix64(roll ^ 0x54173fL), 5) == 0)
            base = base.plus(drop).capped();
        return base;
    }

    private static Bonus extra(int xp, int yieldBp, int rare, int repeat, int save) {
        return new Bonus(0, xp, yieldBp, rare, repeat, save, 0, 0);
    }

    static Bonus trade(String skill) {
        return switch (skill) {
            case "WOOD", "FARM" -> extra(0, 2500, 0, 0, 0);
            case "FISHING", "FORAGE" -> extra(1000, 0, 3000, 0, 0);
            case "RANCH", "STONE" -> extra(0, 0, 0, 2500, 0);
            case "DAIRY", "FISHERY", "MILL", "COOKING" -> extra(0, 0, 0, 0, 2000);
            case "SEWING", "CRAFT", "SMITH" -> extra(1000, 0, 0, 2000, 0);
            case "BREWING", "ALCHEMY" -> extra(2000, 0, 0, 0, 1000);
            default -> HomesteadBonus.NONE;
        };
    }

    static Bonus rare(String code) {
        return switch (code) {
            case "TIDE_AMULET" -> extra(0, 1500, 2000, 0, 0);
            case "QUARRY_GUARD" -> extra(0, 2500, 0, 0, 0);
            case "SHEPHERD_CLOAK" -> extra(2500, 0, 0, 0, 0);
            case "GRAIN_WRISTBAND" -> extra(0, 0, 0, 0, 2000);
            case "BREWER_BELT" -> extra(0, 0, 0, 2500, 0);
            case "HERD_RING" -> extra(1500, 0, 0, 2000, 0);
            case "FOREST_CROWN" -> extra(0, 0, 4000, 0, 0);
            case "HUNTER_VEST" -> extra(0, 1500, 1500, 0, 0);
            case "THORN_GLOVES" -> extra(0, 0, 0, 2000, 0);
            case "MOSS_SANDALS" -> extra(0, 0, 2000, 1500, 0);
            case "SPIRIT_BELL" -> extra(1000, 0, 2500, 0, 0);
            case "TIDAL_WADERS" -> extra(0, 0, 0, 2000, 0);
            case "THOUSAND_TURN_GIRDLE" -> extra(0, 0, 0, 1500, 1000);
            case "FORGEHEARTH_MANTLE" -> extra(1500, 0, 0, 0, 1500);
            case "PURPLE_GOLD_CROWN" -> extra(0, 0, 0, 2500, 0);
            default -> HomesteadBonus.NONE;
        };
    }

    // Service jobs quote cost and time before starting. Keep quotes and actual payment identical.
    public static Bonus service(String skill, boolean drop) {
        return switch (skill) {
            case "SALVAGE" -> drop ? extra(0, 0, 0, 500, 0) : extra(350, 0, 0, 0, 0);
            case "CONVERT" -> drop ? extra(0, 0, 0, 0, 400) : new Bonus(300, 0, 0, 0, 0, 0, 0, 0);
            case "TRADE" -> drop ? new Bonus(0, 0, 0, 0, 0, 0, 400, 0) : extra(350, 0, 0, 0, 0);
            case "ENHANCE" -> drop ? extra(0, 0, 0, 0, 400) : new Bonus(300, 0, 0, 0, 0, 0, 0, 0);
            default -> HomesteadBonus.NONE;
        };
    }
}
