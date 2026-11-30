package com.ihomy.homestead.core;

import com.ihomy.homestead.content.ActionDef.BattleDef;
import com.ihomy.homestead.content.AttackType;
import com.ihomy.homestead.content.EquipmentDef.Attrs;

/** A single work encounter. Every swing derives from the completion seed, including offline settlement. */
public final class HomesteadDuel {
    private HomesteadDuel() {}

    public record Loadout(AttackType weapon, Attrs attrs) {
        public static final Loadout UNARMED = new Loadout(null, Attrs.ZERO);

        /** Uses the equipped instances' post-quality, enhancement and refinement attributes. */
        public CombatStats stats() {
            int attack = attrs.atk(), defense = attrs.def(), health = attrs.hp();
            int haste = Math.min(2500, attack * 8 + defense * 2);
            int speed = speedBp(weapon) * (10000 + haste) / 10000;
            return new CombatStats(speed, Math.min(7500, 500 + attack * 8), Math.min(1200, attack * 10),
                    Math.min(2300, 800 + defense * 12), Math.min(3500, defense * 12),
                    Math.min(3500, health * 2 + defense * 4), HIT_CAP_BP);
        }
    }

    private static final int HIT_CAP_BP = 9900;
    public record CombatStats(int speedBp, int critBp, int hitBonusBp, int evadeBp,
                              int physicalResistBp, int magicResistBp, int hitCapBp) {}
    public record Matchup(int hitBp, int dodgeBp, int resistBp) {}

    public static int speedBp(AttackType type) {
        int interval = type == null ? 12 : type.interval;
        return (100_000 + interval / 2) / interval;
    }

    static final class Timeline {
        private final int playerSpeed, monsterSpeed;
        private int playerTurns, monsterTurns;
        Timeline(int playerSpeed, int monsterSpeed) {
            this.playerSpeed = playerSpeed;
            this.monsterSpeed = monsterSpeed;
        }
        boolean nextIsPlayer() {
            long playerTime = (playerTurns + 1L) * monsterSpeed;
            long monsterTime = (monsterTurns + 1L) * playerSpeed;
            boolean player = playerTime < monsterTime || (playerTime == monsterTime && playerSpeed >= monsterSpeed);
            if (player) playerTurns++; else monsterTurns++;
            return player;
        }
    }

    public static Matchup matchup(BattleDef monster, AttackType weapon) {
        int accuracy = weapon == null ? 8500 : weapon.accuracy;
        if (weapon == null) {
            int dodge = monster.dodge() == AttackType.Group.MELEE ? 2200 : 600;
            return new Matchup(accuracy - dodge, dodge, 0);
        }
        var defense = monster.defenses().get(weapon);
        return new Matchup(Math.clamp(accuracy - defense.dodgeBp(), 1000, HIT_CAP_BP), defense.dodgeBp(), defense.resistBp());
    }

    public static Matchup equippedMatchup(BattleDef monster, Loadout gear) {
        return equippedMatchup(monster, gear.weapon(), gear.stats());
    }

    private static Matchup equippedMatchup(BattleDef monster, AttackType weapon, CombatStats stats) {
        var base = matchup(monster, weapon);
        return new Matchup(Math.min(stats.hitCapBp(), base.hitBp() + stats.hitBonusBp()), base.dodgeBp(), base.resistBp());
    }

    public static long attack(int level, Loadout gear, int powerBp) {
        return (6L + level * 6L / 10 + gear.attrs().atk()) * (10000L + powerBp) / 10000;
    }

    public static boolean wins(BattleDef monster, int level, Loadout gear, int powerBp, long seed) {
        long max = maxHp(level, gear);
        return fight(monster, level, gear, powerBp, seed, max, max, false, (missing) -> 0).won();
    }

    public record Outcome(boolean won, long hp, long damage, int swings, int hits, int crits, int meals, int turns,
                          String attackType, long damageTaken) {}
    public static long maxHp(int level, Loadout gear) { return 120L + 8L * level + gear.attrs().hp(); }

    public static Outcome fight(BattleDef monster, int level, Loadout gear, int powerBp, long seed,
                                long playerMax, long startingHp, boolean finalBoss,
                                java.util.function.LongUnaryOperator heal) {
        var weapon = gear.weapon();
        var stats = gear.attrs();
        var ratings = gear.stats();
        var profile = equippedMatchup(monster, weapon, ratings);
        long enemyMax = (21L + 3L * monster.power() / 4) * (finalBoss ? 130 : 100) / 100;
        long playerHp = Math.min(startingHp, playerMax), enemyHp = enemyMax;
        long damageTaken = 0;
        int swings = 0, hits = 0, crits = 0, meals = 0, turn = 0;
        int enemyInterval = monster.move().interval;
        var timeline = new Timeline(ratings.speedBp(), speedBp(monster.move()));
        long attack = attack(level, gear, powerBp);
        long playerDamage = Math.max(1, attack * (weapon == null ? 90 : weapon.damagePercent)
                * (10_000 - profile.resistBp()) / 1_000_000);
        long enemyDamage = Math.max(1, (4L + monster.power() / 6) * enemyInterval / 12 - stats.def() / 3);
        if (finalBoss) enemyDamage = Math.max(1, enemyDamage * 115 / 100);
        int resistance = monster.move().group == AttackType.Group.MAGIC ? ratings.magicResistBp() : ratings.physicalResistBp();
        enemyDamage = Math.max(1, enemyDamage * (10000 - resistance) / 10000);
        int enemyHit = Math.clamp(monster.move().accuracy - ratings.evadeBp(), 1000, HIT_CAP_BP);
        for (; turn < 200 && enemyHp > 0 && playerHp > 0; turn++) {
            long draw = HomesteadEngine.mix64(seed + turn * 0x9E3779B97F4A7C15L);
            boolean playerTurn = timeline.nextIsPlayer();
            int precision = playerTurn ? profile.hitBp() : enemyHit;
            long damage = playerTurn ? playerDamage : enemyDamage;
            boolean hit = Long.remainderUnsigned(draw, 10_000) < precision;
            int critChance = playerTurn ? ratings.critBp() : 500;
            boolean critical = hit && (draw >>> 32) % 10000 < critChance;
            if (!hit) damage = 0;
            else if (critical) damage += (damage + 1) / 2;
            if (playerTurn) {
                enemyHp -= damage;
                swings++;
                if (hit) hits++;
                if (critical) crits++;
            } else {
                damageTaken += Math.min(playerHp, damage);
                playerHp -= damage;
                if (damage > 0 && playerHp > 0 && meals < 2) {
                    long restored = heal.applyAsLong(playerMax - playerHp);
                    if (restored > 0) { playerHp += restored; meals++; }
                }
            }
        }
        boolean won = playerHp > 0 && (enemyHp <= 0 || playerHp * enemyMax > enemyHp * playerMax);
        return new Outcome(won, won ? playerHp : 0, enemyMax - Math.max(0, enemyHp), swings, hits, crits, meals, turn,
                weapon == null ? "UNARMED" : weapon.name(), damageTaken);
    }
}
