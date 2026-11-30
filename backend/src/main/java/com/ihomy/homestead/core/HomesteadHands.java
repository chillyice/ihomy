package com.ihomy.homestead.core;

import com.ihomy.homestead.content.AttackType;
import com.ihomy.homestead.content.EquipmentDef;

/** WEAPON remains the storage key for the main hand so saved gear and outfits keep working. */
public final class HomesteadHands {
    public static final String MAIN = "WEAPON";
    public static final String OFF = "OFF_HAND";

    private HomesteadHands() {}

    public static String slot(String slot) {
        return "MAIN_HAND".equals(slot) ? MAIN : slot;
    }

    public static boolean twoHanded(EquipmentDef gear) {
        return gear != null && (gear.attackType() == AttackType.BOW || gear.attackType() == AttackType.CROSSBOW);
    }

    public static boolean canHoldOff(EquipmentDef gear) {
        return gear != null && gear.attackType() != null && !twoHanded(gear);
    }
}
