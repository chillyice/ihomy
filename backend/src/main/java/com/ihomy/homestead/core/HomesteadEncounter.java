package com.ihomy.homestead.core;

import com.ihomy.homestead.content.BattleDifficulty;
import com.ihomy.homestead.content.HomesteadContent;
import com.ihomy.homestead.core.HomesteadDungeon.Region;

import java.util.ArrayList;
import java.util.List;

/** A single ordinary challenge. Never stored in a loadout or shared with the wilds. */
public final class HomesteadEncounter {
    public enum Trait {
        NORMAL,
        ARMORED,
        WARD,
        HUNTER,
        FURY,
        SWARM
    }

    public static Trait trait(String code) {
        if (code == null) return Trait.NORMAL;
        return switch (code) {
            case "HUNT_BEAR",
                    "SLAY_DRAGON",
                    "HUNT_BOSS_7",
                    "FIGHT_YAKSHA",
                    "WARD_RITE",
                    "SEAL_NINE_NETHER",
                    "WARD_BOSS_4" ->
                    Trait.ARMORED;
            case "EXORCISE_BOSS_7", "SLAY_PHANTOM", "TEN_THOUSAND_LIGHTS" -> Trait.WARD;
            case "WARD_BOSS_7", "HUNT_BOSS_4", "PIERCE_CLOUD", "CHASE_LEOPARD" -> Trait.HUNTER;
            case "BEAST_KING", "HUNT_RITE", "LUOTIAN_RITE", "EXORCISE_BOSS_4", "SEAL_DEMON" ->
                    Trait.FURY;
            case "PURGE_EVIL", "BIND_JIAO", "ETERNAL_LAMP", "GUARD_ANCESTRAL_HALL" -> Trait.SWARM;
            default -> Trait.NORMAL;
        };
    }

    /** Deep routes already have their own durability curve. Adds never inherit elite bonuses. */
    public static int vitalityBp(Region region, String code) {
        if (region.rank() < 4) return 10000;
        if (region.deep())
            return region.boss().equals(code) ? (region.rank() >= 7 ? 30000 : 19000) : 10000;
        boolean boss = region.boss().equals(code);
        return (region.rank() <= 6 ? (boss ? 40000 : 14500) : (boss ? 120000 : 26000));
    }

    /**
     * Keep roster, reinforcement rules and scouting data on the same path in play and simulation.
     */
    public static List<HomesteadDuel.Foe> formation(
            HomesteadContent content,
            Region region,
            BattleDifficulty grade,
            List<String> group,
            int wave,
            long seed,
            boolean single) {
        int count = group.size();
        int scale = single ? 10000 : HomesteadDungeon.groupScaleBp(region, wave, count);
        int attack =
                single
                        ? grade.atkBp()
                        : HomesteadDungeon.groupAttackBp(region, wave, grade.atkBp());
        int boss = single ? -1 : group.indexOf(region.boss());
        int size = single ? count : HomesteadDungeon.formationSize(region, wave, count);
        int[] slots = HomesteadFormation.place(seed, size, boss);
        var foes = new ArrayList<HomesteadDuel.Foe>(size);
        for (int i = 0; i < size; i++) {
            String code = group.get(i % count);
            boolean extra = i >= count;
            int hp =
                    extra
                            ? grade.hpBp()
                            : (int) ((long) grade.hpBp() * vitalityBp(region, code) / 10000);
            // A veteran leads the second and third surges. The encounter still pays for the
            // original group.
            boolean veteran =
                    !single
                            && !region.deep()
                            && region.rank() >= 4
                            && (wave == 5 || wave == 8)
                            && i == 0;
            if (veteran) hp = hp * 3 / 2;
            var kit =
                    extra
                            ? List.<HomesteadDuel.SkillSlot>of()
                            : content.enemyKit(code).stream()
                                    .map(skill -> new HomesteadDuel.SkillSlot(skill, 1))
                                    .toList();
            foes.add(
                    new HomesteadDuel.Foe(
                            content.action(code).battle(),
                            i == boss,
                            kit,
                            extra ? 1500 : scale,
                            region.difficultyBp(hp),
                            region.difficultyBp(veteran ? attack * 5 / 4 : attack),
                            slots[i],
                            code));
        }
        return foes;
    }

    private final int depthPierce;

    public HomesteadEncounter() {
        depthPierce = 0;
    }

    public HomesteadEncounter(Region region, BattleDifficulty grade) {
        depthPierce =
                region.deep() && region.rank() >= 7
                        ? switch (grade.code()) {
                            case "NIGHTMARE" -> 2000;
                            case "HARD" -> 1500;
                            default -> 1000;
                        }
                        : 0;
    }

    boolean protectedBoss() {
        return depthPierce > 0;
    }

    int pierce(boolean weak, boolean tough) {
        return weak || depthPierce == 0 ? 0 : tough ? 1000 + depthPierce * 3 : depthPierce * 3 / 5;
    }

    // Only unfinished attack meters survive a won wave. Shields, cooldowns and target locks expire.
    int meter, hits, volleys, melee, spells, cleaves;
    public final java.util.Map<String, Long> practiceXp = new java.util.LinkedHashMap<>();

    public static int weaponBonus(String route) {
        return switch (route) {
            case "LANCE" -> 22;
            case "MAUL", "BOW_AIM" -> 24;
            case "BASTION_SHIELD" -> 30;
            case "STAFF_EARTH" -> 43;
            case "STAFF_METAL" -> 14;
            case "BOW_VOLLEY" -> 10;
            case "STAFF_WATER", "STAFF_WOOD" -> 8;
            default -> 0;
        };
    }
}
