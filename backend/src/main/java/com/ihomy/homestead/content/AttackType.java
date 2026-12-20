package com.ihomy.homestead.content;

/** Weapon handling in basis points and ticks between swings. */
public enum AttackType {
    THRUST(Group.MELEE, 9400, 10, 100), BASH(Group.MELEE, 9700, 14, 128),
    SLASH(Group.MELEE, 9200, 11, 93), METAL(Group.MAGIC, 9700, 12, 119),
    WOOD(Group.MAGIC, 9500, 10, 100), WATER(Group.MAGIC, 9800, 11, 107),
    FIRE(Group.MAGIC, 8800, 14, 167), EARTH(Group.MAGIC, 9300, 15, 132),
    BOW(Group.RANGED, 9300, 14, 153), CROSSBOW(Group.RANGED, 9800, 9, 80),
    THROW(Group.RANGED, 9000, 8, 78), BLUNT(Group.MELEE, 9200, 13, 128);

    public enum Group { MELEE, MAGIC, RANGED }

    /** 玩家弓弩与旧怪物招式共用名称，保留怪物原有攻速及单发伤害。 */
    public int monsterInterval() {
        return switch (this) {
            case BOW -> 10;
            case CROSSBOW -> 14;
            default -> interval;
        };
    }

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
