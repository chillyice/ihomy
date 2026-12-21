package com.ihomy.homestead.core;

import static com.ihomy.homestead.core.HomesteadDuel.*;

import static org.junit.jupiter.api.Assertions.*;

import com.ihomy.homestead.content.*;

import org.junit.jupiter.api.Test;

import java.io.*;
import java.nio.file.*;
import java.util.*;

class HomesteadBalanceTest {
    static final HomesteadContent c = new HomesteadContent();

    static HomesteadBonus.WornGear piece(EquipmentDef g, boolean full) {
        if (!full) return HomesteadBonus.WornGear.plain(g.code(), 0);
        var gold = c.rarity("LEGENDARY");
        var affixes =
                HomesteadLoot.affixes(c, gold.code(), g.code().hashCode(), g.attackType() != null)
                        .stream()
                        .map(a -> new HomesteadBonus.Affix(a.kind(), a.target(), gold.maxBp()))
                        .toList();
        return new HomesteadBonus.WornGear(g.code(), gold.code(), 20, affixes);
    }

    static Loadout equip(EquipmentDef weapon, boolean full) {
        int level = weapon.requireLevel();
        var w = new ArrayList<HomesteadBonus.WornGear>();
        for (String slot :
                List.of(
                        "HEAD",
                        "BODY",
                        "HANDS",
                        "FEET",
                        "NECK",
                        "WAIST",
                        "CLOAK",
                        "WRIST",
                        "CHARM",
                        "SHOULDER",
                        "RING",
                        "RING")) {
            var options =
                    c.equipment().stream()
                            .filter(
                                    g ->
                                            g.slot().equals(slot)
                                                    && g.requireLevel() == level
                                                    && g.craftable()
                                                    && !g.code().endsWith("_ALT"))
                            .toList();
            var common =
                    options.stream()
                            .filter(g -> "COMMON".equals(g.school()))
                            .findFirst()
                            .orElseThrow();
            var item =
                    full
                            ? options.stream()
                                    .filter(g -> weapon.school().equals(g.school()))
                                    .findFirst()
                                    .orElse(common)
                            : common;
            w.add(piece(item, full));
        }
        w.add(piece(weapon, full));
        if (!HomesteadArsenal.twoHanded(weapon)) w.add(piece(weapon, full));
        var crowns = full ? Set.of("VANGUARD", "MARKSMAN", "ARCANIST") : Set.<String>of();
        return new Loadout(
                weapon.attackType(),
                HomesteadBonus.combatStats(c, w, crowns),
                HomesteadProfessions.migrate(full ? 150 : level, weapon.attackType()),
                HomesteadArts.of(c, weapon, w));
    }

    static SkillBook skills(EquipmentDef g, boolean full) {
        var t = g.attackType();
        var list = new ArrayList<SkillSlot>();
        var main =
                switch (t) {
                    case THROW -> "HUNT_RICOCHET";
                    case BASH -> "WARD_SWEEP";
                    case BLUNT -> "MELEE_QUAKE";
                    case THRUST -> "MELEE_NEEDLE";
                    case SLASH -> "MELEE_CRESCENT";
                    case BOW -> "HUNT_LONGBOW";
                    case CROSSBOW -> "HUNT_VOLLEY";
                    case METAL -> "EXORCISE_GOLD";
                    case WOOD -> "EXORCISE_BLOOM";
                    case FIRE -> "EXORCISE_FLARE";
                    case WATER -> "EXORCISE_TIDE";
                    case EARTH -> "EXORCISE_ROCK";
                };
        var area =
                switch (t.group) {
                    case RANGED -> "HUNT_RAIN";
                    case MELEE -> "MELEE_WHIRL";
                    case MAGIC -> "EXORCISE_PURGE";
                };
        for (var code : List.of(main, area, "COMMON_STRIKE")) {
            var def = c.battleSkill(code);
            if (def.reqLevel() <= g.requireLevel()) list.add(new SkillSlot(def, full ? 150 : 1));
        }
        return new SkillBook(list);
    }

    /**
     * Reproducible matrix. Opt in with -Dhomestead.seeds=64 to write target/homestead-balance.csv.
     */
    @Test
    void regionalBalance() throws Exception {
        int seeds = Integer.getInteger("homestead.seeds", 2);
        try (var writer =
                new PrintWriter(Files.newBufferedWriter(Path.of("target/homestead-balance.csv")))) {
            writer.println(
                    "route,level,full,map,grade,skills,wins,seeds,seconds,remainingPct,bossMs,casts,procs");
            int routes = 0;
            for (var g : c.equipment()) {
                String route = HomesteadArsenal.branch(g);
                int level = g.requireLevel();
                if (route == null
                        || g.attackType() == null
                        || !List.of(25, 50, 75, 100).contains(level)) continue;
                routes++;
                var maps = new ArrayList<HomesteadDungeon.Region>();
                for (int rank :
                        switch (level) {
                            case 25 -> List.of(2, 3);
                            case 50 -> List.of(4, 5);
                            case 75 -> List.of(6, 7);
                            default -> List.of(7, 8, 9);
                        }) maps.add(HomesteadDungeon.all().get(rank - 1));
                if (level == 100) maps.addAll(HomesteadDungeon.deep().subList(6, 9));
                for (var region : maps)
                    for (var grade : c.difficulties())
                        for (boolean active : List.of(false, true)) {
                            if (!region.deep() && !grade.code().equals("NORMAL")) continue;
                            boolean full = region.deep();
                            var gear = equip(g, full);
                            var book = active ? skills(g, full) : SkillBook.EMPTY;
                            int wins = 0, cast = 0, procs = 0, bosses = 0;
                            long total = 0, bossMs = 0, left = 0, max = maxHp(gear);
                            for (int seed = 0; seed < seeds; seed++) {
                                long hp = max, ms = 0;
                                int wave = 0;
                                var run = new HomesteadEncounter(region, grade);
                                var plan =
                                        new BattlePlan(book, List.of(), playerMpMax(gear), 0)
                                                .in(run);
                                for (var group : HomesteadDungeon.waves(region, seed)) {
                                    long key = HomesteadEngine.mix64(seed + wave);
                                    var foes =
                                            HomesteadEncounter.formation(
                                                    c, region, grade, group, wave, key, false);
                                    var r =
                                            duel(
                                                    foes,
                                                    gear,
                                                    0,
                                                    key,
                                                    max,
                                                    hp,
                                                    null,
                                                    plan,
                                                    MAX_EVENTS);
                                    var a = r.outcome();
                                    assertTrue(a.hp() >= 0 && a.hp() <= max);
                                    cast += r.casts().values().stream().mapToInt(i -> i).sum();
                                    procs +=
                                            r.events().stream()
                                                    .filter(
                                                            e ->
                                                                    e.skill() != null
                                                                            && e.skill()
                                                                                    .startsWith(
                                                                                            "ART_"))
                                                    .count();
                                    if (!a.won()) break;
                                    if (wave == 9) {
                                        bossMs += a.durationMs();
                                        bosses++;
                                    }
                                    ms += a.durationMs();
                                    hp = a.hp();
                                    wave++;
                                }
                                if (wave == 10) {
                                    wins++;
                                    total += ms;
                                    left += hp;
                                }
                            }
                            writer.printf(
                                    Locale.ROOT,
                                    "%s,%d,%b,%s,%s,%b,%d,%d,%.2f,%.2f,%.1f,%d,%d%n",
                                    route,
                                    level,
                                    full,
                                    region.code(),
                                    grade.code(),
                                    active,
                                    wins,
                                    seeds,
                                    wins == 0 ? -1 : total * .001 / wins,
                                    wins == 0 ? 0 : left * 100. / wins / max,
                                    bosses == 0 ? -1 : bossMs * 1. / bosses,
                                    cast,
                                    procs);
                            // Keep a slow weapon's opener ahead of the first blind in Ashwell
                            // House.
                            if (level == 25
                                    && active
                                    && region.code().equals("EXORCISE_1")
                                    && (route.equals("BOW_AIM") || route.equals("STAFF_FIRE")))
                                assertTrue(wins * 5 >= seeds * 4, route + " lost too many openers");
                            if (level == 100 && !full)
                                assertEquals(seeds, wins, route + region.code());
                        }
            }
            assertEquals(60, routes);
        }
    }

    @Test
    void autoSavesManaOnFinishingBlowsAndDepthOnlyRewardsMatchingWeapons() {
        var gear = equip(c.gear("AR_LANCE_100"), true);
        var region = HomesteadDungeon.all().getFirst();
        var grade = c.difficulties().getLast();
        var run = new HomesteadEncounter(region, grade);
        assertEquals(0, run.pierce(false, true));
        var deep = new HomesteadEncounter(HomesteadDungeon.deep().getLast(), grade);
        assertEquals(0, deep.pierce(true, false));
        assertTrue(deep.pierce(false, true) > deep.pierce(false, false));
        var foes =
                HomesteadEncounter.formation(c, region, grade, List.of("HUNT_RABBIT"), 0, 2, true);
        var book = new SkillBook(List.of(new SkillSlot(c.battleSkill("COMMON_STRIKE"), 1)));
        var plan = new BattlePlan(book, List.of(), playerMpMax(gear), 0).in(run);
        var r = duel(foes, gear, 0, 2, maxHp(gear), maxHp(gear), null, plan, MAX_EVENTS);
        assertTrue(r.outcome().won());
        assertTrue(r.casts().isEmpty());
    }

    @Test
    void earningsSurviveTruncationReloadAndRetries() {
        var campaign = new HomesteadCampaign();
        for (int i = 1; i <= 27; i++) {
            var report =
                    new HomesteadCampaign.Report(
                            "HUNT_4",
                            null,
                            i,
                            1000L + i,
                            i % 2 == 1,
                            List.of(),
                            Map.of("MEAT", 3L),
                            null,
                            i % 2 == 1 ? 100 : 0,
                            6,
                            Map.of("QI", 6L),
                            "NORMAL",
                            null,
                            Map.of("CAKE", 1L),
                            List.of("BP_AXE"));
            campaign.record(report);
            campaign.credit("a", report, 20, Map.of("HUNT_AIM", 1L));
            campaign = HomesteadCampaign.read(campaign.write());
            campaign.credit("a", report, 20, Map.of("HUNT_AIM", 1L));
        }
        var e = campaign.earnings;
        assertEquals(20, campaign.reports.size());
        assertEquals(27, e.rounds);
        assertEquals(14, e.wins);
        assertEquals(260, e.lostFees);
        assertEquals(1400, e.coins);
        assertEquals(81L, e.loot.get("MEAT"));
        assertEquals(27L, e.consumed.get("CAKE"));
        assertEquals(27L, e.skillXp.get("HUNT_AIM"));
        assertEquals(162L, e.professionXp.get("QI"));
        assertEquals(List.of("BP_AXE"), e.blueprints);
        campaign.credit(
                "b",
                new HomesteadCampaign.Report(
                        "HUNT_4", "HUNT_BEAR", 28, 2000, true, List.of(), Map.of(), null, 0, 1),
                0,
                Map.of());
        assertEquals(1, campaign.earnings.rounds);
        assertTrue(campaign.earnings.loot.isEmpty());
    }

    @Test
    void fractionalPracticeAndBooksRespectCap() {
        var book = HomesteadCombatBook.read(null, new tools.jackson.databind.json.JsonMapper());
        String code = "COMMON_STRIKE";
        book.learn(code);
        var journal = new HomesteadCampaign();
        var earned = new LinkedHashMap<String, Long>();
        book.practice(Map.of(code, 9), c, journal.practice, earned);
        assertTrue(earned.isEmpty());
        journal = HomesteadCampaign.read(journal.write());
        book.practice(Map.of(code, 2), c, journal.practice, earned);
        assertEquals(1, book.xpOf(code));
        assertEquals(1, journal.practice.get(code));
        assertEquals(1L, earned.get(code));
        book.grant(Map.of(code, HomesteadCombatBook.BOOK_XP), c);
        assertTrue(book.levelOf(code) > 2);
        book.grant(Map.of(code, book.remainingXp(code, c) - 1), c);
        book.practice(Map.of(code, 200), c, journal.practice, earned);
        assertEquals(150, book.levelOf(code));
        assertEquals(2L, earned.get(code));
        assertEquals(0, book.remainingXp(code, c));
    }

    @Test
    void weakAndResistantChannelsAgreeWithScouting() {
        var covered = EnumSet.noneOf(AttackType.class);
        for (var region : HomesteadDungeon.all()) {
            var roster = new ArrayList<>(region.monsters());
            roster.add(region.boss());
            for (String code : roster) {
                var foe = c.action(code).battle();
                covered.addAll(foe.weak());
                for (var type : foe.weak())
                    assertTrue(foe.defenses().get(type).resistBp() < 0, code);
                for (var type : foe.tough())
                    assertTrue(foe.defenses().get(type).resistBp() > 0, code);
            }
        }
        assertEquals(EnumSet.allOf(AttackType.class), covered);
    }

    @Test
    void explicitGroupAndSoloConditionsWinOverAutomaticFinishing() {
        var weapon = c.gear("AR_LANCE_100");
        var gear = equip(weapon, false);
        var region = HomesteadDungeon.all().getLast();
        var first = c.battleSkill("MELEE_WHIRL");
        var second = c.battleSkill("COMMON_STRIKE");
        var book =
                new SkillBook(
                        List.of(
                                new SkillSlot(
                                        first,
                                        1,
                                        new HomesteadCombatBook.Trigger("FOE_GROUP", null)),
                                new SkillSlot(
                                        second,
                                        1,
                                        new HomesteadCombatBook.Trigger("FOE_SINGLE", null))));
        for (var roster : List.of(List.of("PURGE_EVIL"), List.of("PURGE_EVIL", "SEAL_DEMON"))) {
            var foes =
                    HomesteadEncounter.formation(
                            c, region, c.difficulties().getFirst(), roster, 1, 7, false);
            var plan = new BattlePlan(book, List.of(), playerMpMax(gear), 0);
            var r =
                    duel(
                            foes,
                            gear,
                            0,
                            7,
                            maxHp(gear),
                            maxHp(gear),
                            null,
                            plan.in(new HomesteadEncounter()),
                            MAX_EVENTS);
            assertEquals(
                    roster.size() == 1 ? second.code() : first.code(),
                    r.events().stream()
                            .filter(e -> e.actor() == 0 && "CAST".equals(e.kind()))
                            .findFirst()
                            .orElseThrow()
                            .skill());
            assertEquals(
                    r.outcome(),
                    duel(
                                    foes,
                                    gear,
                                    0,
                                    7,
                                    maxHp(gear),
                                    maxHp(gear),
                                    null,
                                    plan.in(new HomesteadEncounter()),
                                    0)
                            .outcome());
        }
    }
}
