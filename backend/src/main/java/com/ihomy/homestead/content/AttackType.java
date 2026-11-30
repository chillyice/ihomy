package com.ihomy.homestead.content;

/** Weapon handling in basis points and ticks between swings. */
public enum AttackType {
    THRUST(Group.MELEE, 9400, 10, 100), BASH(Group.MELEE, 9700, 14, 131),
    SLASH(Group.MELEE, 9200, 11, 113), METAL(Group.MAGIC, 9700, 12, 119),
    WOOD(Group.MAGIC, 9500, 10, 100), WATER(Group.MAGIC, 9800, 11, 107),
    FIRE(Group.MAGIC, 8800, 14, 150), EARTH(Group.MAGIC, 9300, 15, 150),
    BOW(Group.RANGED, 9300, 10, 102), CROSSBOW(Group.RANGED, 9800, 14, 139),
    THROW(Group.RANGED, 9000, 8, 86);

    public enum Group { MELEE, MAGIC, RANGED }

    public final Group group;
    public final int accuracy;
    public final int interval;
    public final int damagePercent;

    AttackType(Group group, int accuracy, int interval, int damagePercent) {
        this.group = group;
        this.accuracy = accuracy;
        this.interval = interval;
        this.damagePercent = damagePercent;
    }
}
