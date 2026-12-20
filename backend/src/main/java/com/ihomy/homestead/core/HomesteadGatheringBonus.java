package com.ihomy.homestead.core;

import com.ihomy.homestead.content.ActionDef;
import com.ihomy.homestead.content.HomesteadProductionCatalog;

import java.util.List;
import java.util.Map;

/** 顺手加工按门类和动作阶位固定产物，定向、同采与精修共用。没有对应初加工品时给同档辅料。 */
public final class HomesteadGatheringBonus {
    private static final Map<String, List<String>> ITEMS = Map.of(
            "WOOD", List.of("WOOD_PLANK", "WILLOW_STRIP", "BAMBOO_ROD", "CAMPHOR_BEAM",
                    "REDWOOD_VENEER", "FIR_PANEL", "BOXWOOD_DOWEL", "LACQUER_BOARD", "ROSEWOOD_BLOCK"),
            "STONE", List.of("ROUGH_GRIND", "IRON_SAND", "QUENCH_OIL", "OPAL_PASTE",
                    "STAR_STEEL", "DARK_IRON", "COLD_IRON", "METEOR_CORE", "HEAVEN_STONE"),
            "FORAGE", List.of("P2_DRINK_T1_BASE", "P2_DRINK_T2_BASE", "P2_DRINK_T3_BASE", "RAMIE_CLOTH",
                    "DRAGON_BROCADE", "SHU_BROCADE", "M2_FORAGE_T7_F", "DRAGON_SATIN", "LOTUS_SILK"),
            "FISHING", List.of("POND_SNAIL", "P2_FOOD_T2_BASE", "P2_FOOD_T3_BASE", "P2_FOOD_T4_BASE",
                    "P2_FOOD_T5_BASE", "P2_FOOD_T6_BASE", "P2_FOOD_T7_BASE", "P2_FOOD_T8_BASE", "P2_FOOD_T9_BASE"),
            "RANCH", List.of("M2_RANCH_T1_G", "M2_RANCH_T2_G", "M2_RANCH_T3_G", "M2_RANCH_T4_G",
                    "M2_RANCH_T5_G", "M2_RANCH_T6_G", "M2_RANCH_T7_G", "M2_RANCH_T8_G", "M2_RANCH_T9_G"),
            "FARM", List.of("P2_FOOD_T1_BASE", "OAT", "M2_FARM_T3_L", "P2_DRINK_T4_BASE",
                    "P2_DRINK_T5_BASE", "P2_DRINK_T6_BASE", "P2_DRINK_T7_BASE", "P2_DRINK_T8_BASE", "P2_DRINK_T9_BASE"));

    private HomesteadGatheringBonus() {
    }

    public static String item(HomesteadProductionCatalog production, ActionDef action) {
        if (production == null || action == null || !production.gatheringAction(action.code())) return null;
        var items = ITEMS.get(action.skill());
        return items == null ? null : items.get(HomesteadTier.of(action.level()) - 1);
    }
}
