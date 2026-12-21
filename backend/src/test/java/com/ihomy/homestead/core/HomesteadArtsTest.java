package com.ihomy.homestead.core;

import static org.junit.jupiter.api.Assertions.*;

import com.ihomy.homestead.content.*;

import org.junit.jupiter.api.Test;

import java.util.*;

class HomesteadArtsTest {
    private static final HomesteadContent CONTENT = new HomesteadContent();

    private static HomesteadBonus.WornGear piece(String code) {
        return HomesteadBonus.WornGear.plain(code, 0);
    }

    private static HomesteadDuel.BattleReport run(
            EquipmentDef weapon, Set<String> perks, int cap, int seed) {
        return run(weapon, perks, cap, seed, HomesteadDuel.SkillBook.EMPTY);
    }

    private static HomesteadDuel.BattleReport run(
            EquipmentDef weapon,
            Set<String> perks,
            int cap,
            int seed,
            HomesteadDuel.SkillBook book) {
        var gear =
                new HomesteadDuel.Loadout(
                        weapon.attackType(),
                        HomesteadBonus.combatStats(CONTENT, List.of(piece(weapon.code()))),
                        HomesteadProfessions.migrate(weapon.requireLevel(), weapon.attackType()),
                        new HomesteadArts(
                                HomesteadArsenal.branch(weapon), weapon.requireLevel(), perks));
        var foes = new ArrayList<HomesteadDuel.Foe>();
        for (int i = 0; i < 9; i++) {
            foes.add(
                    new HomesteadDuel.Foe(
                            CONTENT.action("EXORCISE_BOSS_7").battle(),
                            false,
                            List.of(),
                            10000,
                            book.slots().isEmpty() ? 16000 : 160000,
                            2000,
                            i));
        }
        var plan = new HomesteadDuel.BattlePlan(book, List.of(), 100, 0);
        return HomesteadDuel.duel(foes, gear, 0, seed, 100000, 100000, null, plan, cap);
    }

    @Test
    void allSixtyNodesResolveOfflineAndReplayIdentically() {
        int checked = 0;
        for (var g : CONTENT.equipment()) {
            String branch = HomesteadArsenal.branch(g);
            if (g.attackType() == null
                    || branch == null
                    || !List.of(25, 50, 75, 100).contains(g.requireLevel())) continue;
            checked++;
            var arts = HomesteadArts.of(CONTENT, g, List.of(piece(g.code())));
            assertEquals(branch, arts.route());
            var report = run(g, Set.of(), HomesteadDuel.MAX_EVENTS, 17);
            assertEquals(report.outcome(), run(g, Set.of(), 0, 17).outcome(), g.code());
            assertEquals(report, run(g, Set.of(), HomesteadDuel.MAX_EVENTS, 17));
            assertTrue(
                    report.events().stream()
                            .flatMap(e -> e.hits().stream())
                            .allMatch(h -> h.hp() >= 0));
            assertTrue(report.outcome().durationMs() <= 300000);
        }
        assertEquals(60, checked);
        assertEquals(
                "", HomesteadArts.of(CONTENT, CONTENT.gear("AR_HAMMER_13"), List.of()).route());
    }

    @Test
    void extraHitsAreNotCastsOrNewTriggerSources() {
        var g = CONTENT.gear("AR_CROSSBOW_RAPID_100");
        var r = run(g, Set.of("THUNDER", "MARKSMAN_6", "MARKSMAN_9"), HomesteadDuel.MAX_EVENTS, 9);
        assertTrue(r.casts().isEmpty());
        assertTrue(r.events().stream().anyMatch(e -> "ART_CROSSBOW_RAPID".equals(e.skill())));
        long triggers = r.events().stream().filter(e -> "ART_THUNDER".equals(e.skill())).count();
        assertTrue(triggers > 0 && triggers <= r.outcome().hits() / 5);
        var fire = run(CONTENT.gear("AR_STAFF_FIRE_100"), Set.of(), HomesteadDuel.MAX_EVENTS, 9);
        assertTrue(fire.events().stream().anyMatch(e -> "ART_STAFF_FIRE".equals(e.skill())));
    }

    @Test
    void setNeedsBothSlotsAndOnlyActiveWeaponGrantsItsMove() {
        var hammer = piece("AR_HAMMER_25");
        var shield = piece("AR_BASTION_SHIELD_25");
        assertFalse(
                HomesteadArts.of(CONTENT, CONTENT.gear(hammer.code()), List.of(hammer, shield))
                        .has("RAMPART_2"));
        var arts =
                HomesteadArts.of(
                        CONTENT,
                        CONTENT.gear(shield.code()),
                        List.of(hammer, shield, piece("AR_PLATE_25")));
        assertTrue(arts.has("RAMPART_2"));
        assertEquals("BASTION_SHIELD", arts.route());
        var meteor =
                HomesteadArts.of(
                        CONTENT,
                        CONTENT.gear("AR_RICOCHET_50"),
                        List.of(piece("AR_LIGHT_50"), piece("AR_RICOCHET_50")));
        assertTrue(meteor.has("METEOR_2"));
    }

    @Test
    void everyImprintIsReachableAndStable() {
        var keys = new HashSet<String>();
        for (String code : List.of("TIDE_AMULET", "SPIRIT_BELL")) {
            for (int bp = 300; bp < 304; bp++) {
                var a = new HomesteadBonus.Affix("CRIT", "COMBAT", bp);
                var def = CONTENT.gear(code);
                var epic = new HomesteadBonus.WornGear(code, "EPIC", 0, List.of(a));
                var key = HomesteadArts.special(def, epic);
                keys.add(key);
                assertTrue(HomesteadArts.of(CONTENT, null, List.of(epic)).has(key));
                assertEquals(
                        "",
                        HomesteadArts.special(
                                def, new HomesteadBonus.WornGear(code, "RARE", 0, List.of(a))));
            }
        }
        assertEquals(
                Set.of("THUNDER", "VITAL", "SHELL", "HUNT", "MOON", "BLOOM", "RAIN", "QUAKE"),
                keys);
    }

    @Test
    void allWorkLinesAndDropsHaveOneNonStackingIdentity() {
        Set<String> lines = new HashSet<>();
        for (var def : CONTENT.equipment()) {
            String skill = def.line();
            if (skill == null) continue;
            lines.add(skill);
            var p = piece(def.code());
            var arts = HomesteadWorkArts.find(CONTENT, skill, List.of(p));
            assertEquals(arts, HomesteadWorkArts.find(CONTENT, skill, List.of(p, p)));
            if (HomesteadWorkArts.service(skill, false) != HomesteadBonus.NONE) continue;
            assertNotEquals(HomesteadWorkArts.NONE, arts, def.code());
            assertTrue(
                    java.util.stream.LongStream.range(0, 100)
                            .anyMatch(
                                    i ->
                                            !arts.apply(HomesteadBonus.NONE, i)
                                                    .equals(HomesteadBonus.NONE)));
        }
        assertEquals(19, lines.size());
        assertEquals(
                "STAR_SABRE",
                HomesteadArts.of(CONTENT, CONTENT.gear("STAR_SABRE"), List.of()).route());
    }

    @Test
    void denseWavesRewardSingleKillsButNeverChainPursuit() {
        var single = run(CONTENT.gear("AR_LANCE_100"), Set.of(), HomesteadDuel.MAX_EVENTS, 17);
        long kills = single.events().stream().filter(e -> "ART_PURSUIT".equals(e.skill())).count();
        assertTrue(kills > 0 && kills <= 8);
        var area = run(CONTENT.gear("AR_GREATSWORD_100"), Set.of(), HomesteadDuel.MAX_EVENTS, 17);
        assertFalse(area.events().stream().anyMatch(e -> "ART_PURSUIT".equals(e.skill())));
    }

    @Test
    void waterAndShieldBenefitFromTheirSkillRotations() {
        for (String route : List.of("STAFF_WATER", "BASTION_SHIELD")) {
            var weapon = CONTENT.gear("AR_" + route + "_100");
            String skill = route.equals("STAFF_WATER") ? "EXORCISE_FLARE" : "WARD_SWEEP";
            var book =
                    new HomesteadDuel.SkillBook(
                            List.of(
                                    new HomesteadDuel.SkillSlot(CONTENT.battleSkill(skill), 1),
                                    new HomesteadDuel.SkillSlot(
                                            CONTENT.battleSkill(
                                                    route.equals("STAFF_WATER")
                                                            ? "EXORCISE_PURGE"
                                                            : "COMMON_STRIKE"),
                                            1)));
            var r = run(weapon, Set.of(), HomesteadDuel.MAX_EVENTS, 31, book);
            assertEquals(r.outcome(), run(weapon, Set.of(), 0, 31, book).outcome());
            assertTrue(r.casts().containsKey(skill), skill);
            assertTrue(
                    r.events().stream().anyMatch(e -> ("ART_" + route).equals(e.skill())), route);
            assertTrue(r.events().stream().anyMatch(e -> "ART_HASTE".equals(e.skill())), route);
            assertTrue(r.events().stream().allMatch(e -> e.mp() >= 0));
        }
    }

    @Test
    void moreEnemiesOnlyOnLaterOuterMaps() {
        var map = HomesteadDungeon.all().getLast();
        for (int i = 0; i < 10; i++) {
            int base = i == 9 ? 1 : 3;
            assertEquals(
                    switch (i) {
                        case 2 -> 6;
                        case 5 -> 7;
                        case 8 -> 9;
                        default -> base;
                    },
                    HomesteadDungeon.formationSize(map, i, base));
            assertEquals(
                    base,
                    HomesteadDungeon.formationSize(HomesteadDungeon.deep().getLast(), i, base));
            assertEquals(
                    base,
                    HomesteadDungeon.formationSize(HomesteadDungeon.all().getFirst(), i, base));
        }
    }
}
