package com.ihomy.homestead.core;

import com.ihomy.homestead.content.ActionDef.BattleDef;
import com.ihomy.homestead.content.AttackType;
import com.ihomy.homestead.content.EquipmentDef.Attrs;

/** A single work encounter. Every swing derives from the completion seed, including offline settlement. */
public final class HomesteadDuel {
    private HomesteadDuel() {}

    public record Loadout(AttackType weapon, Attrs attrs) {
        public static final Loadout UNARMED = new Loadout(null, Attrs.ZERO);
    }

    public record Matchup(int hitBp, int dodgeBp, int resistBp) {}

    public static Matchup matchup(BattleDef monster, AttackType weapon) {
        int resist = weapon == null ? 0 : monster.weak().contains(weapon) ? -3000 : monster.tough().contains(weapon) ? 5500 : 500;
        int accuracy = weapon == null ? 8500 : weapon.accuracy;
        var group = weapon == null ? AttackType.Group.MELEE : weapon.group;
        int dodge = monster.dodge() == group ? 2200 : 600;
        if (weapon == monster.tough().getFirst()) dodge += 700;
        if (weapon == monster.weak().getFirst()) dodge -= 400;
        return new Matchup(accuracy - dodge, dodge, resist);
    }

    public static boolean wins(BattleDef monster, int level, Loadout gear, int powerBp, long seed) {
        var weapon = gear.weapon();
        var stats = gear.attrs();
        var profile = matchup(monster, weapon);
        long playerMax = 32L + 4L * level + stats.hp();
        long enemyMax = 21L + 3L * monster.power() / 4;
        long playerHp = playerMax, enemyHp = enemyMax;
        int interval = weapon == null ? 12 : weapon.interval;
        int enemyInterval = monster.move().interval;
        int nextPlayer = interval, nextEnemy = enemyInterval;
        long attack = (5L + level / 2 + stats.atk()) * (10_000L + powerBp) / 10_000;
        long playerDamage = Math.max(1, attack * (weapon == null ? 90 : weapon.damagePercent)
                * (10_000 - profile.resistBp()) / 1_000_000);
        long enemyDamage = Math.max(1, (3L + monster.power() / 11) * enemyInterval / 12 - stats.def() / 3);
        for (int turn = 0; turn < 200; turn++) {
            long draw = HomesteadEngine.mix64(seed + turn * 0x9E3779B97F4A7C15L);
            boolean playerTurn = nextPlayer < nextEnemy || (nextPlayer == nextEnemy && interval <= enemyInterval);
            int precision = playerTurn ? profile.hitBp() : monster.move().accuracy - 800;
            long damage = playerTurn ? playerDamage : enemyDamage;
            if (Long.remainderUnsigned(draw, 10_000) >= precision) damage = 0;
            else if ((draw >>> 32) % 100 < 5) damage += (damage + 1) / 2;
            if (playerTurn) {
                nextPlayer += interval;
                enemyHp -= damage;
                if (enemyHp <= 0) return true;
            } else {
                nextEnemy += enemyInterval;
                playerHp -= damage;
                if (playerHp <= 0) return false;
            }
        }
        return playerHp * enemyMax > enemyHp * playerMax;
    }
}
