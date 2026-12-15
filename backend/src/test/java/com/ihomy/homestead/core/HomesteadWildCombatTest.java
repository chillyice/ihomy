package com.ihomy.homestead.core;

import com.ihomy.homestead.content.CombatStat;
import com.ihomy.homestead.content.HomesteadContent;
import com.ihomy.homestead.core.HomesteadDuel.BattlePlan;
import com.ihomy.homestead.core.HomesteadDuel.BattleReport;
import com.ihomy.homestead.core.HomesteadDuel.Event;
import com.ihomy.homestead.core.HomesteadDuel.Foe;
import com.ihomy.homestead.core.HomesteadDuel.Loadout;
import com.ihomy.homestead.core.HomesteadDuel.SkillBook;
import com.ihomy.homestead.core.HomesteadDuel.SkillSlot;
import com.ihomy.homestead.core.HomesteadDuel.Tactic;
import com.ihomy.homestead.core.HomesteadWildCombat.Context;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** 同一怪物面板只替换奇境编码，避免把怪物本身的强弱误当成机制效果。 */
class HomesteadWildCombatTest {
    private static final HomesteadContent CONTENT = new HomesteadContent();
    private static final Loadout GEAR = new Loadout(null, CombatStat.zeros(), HomesteadProfessions.fresh());

    private static Foe foe(int enemy) {
        return new Foe(CONTENT.action("HUNT_RABBIT").battle(), false, List.of(),
                10_000, 20_000, 10_000, 4, "WILD_" + enemy);
    }

    private static BattlePlan plan(String skill, int mana) {
        var book = new SkillBook(List.of(new SkillSlot(CONTENT.battleSkill(skill), 1)));
        return new BattlePlan(book, List.of(), mana, 0);
    }

    private static Context context(int enemy) { return new Context(enemy, "", 0, false); }

    private static BattleReport duel(int enemy, int seed, BattlePlan plan, int limit, Context context) {
        return HomesteadDuel.duel(List.of(foe(enemy)), GEAR, 0, seed, 500, 200, missing -> 0,
                plan, limit, null, context);
    }

    private static List<Event> events(BattleReport report, int actor, String kind) {
        return report.events().stream().filter(e -> e.actor() == actor && kind.equals(e.kind())).toList();
    }

    @Test
    void everyEncounterHasALiveTriggerAndAnIdenticalOfflineResolution() {
        for (int enemy = 0; enemy < 16; enemy++) {
            String code = "WILD_" + enemy;
            assertFalse(HomesteadWildCombat.mechanic(enemy, false).isBlank(), code);
            assertFalse(HomesteadWildCombat.mechanic(enemy, true).isBlank(), code);
            var plan = enemy == 8 || enemy == 12 ? plan("COMMON_STRIKE", 20) : BattlePlan.NONE;
            int seed = switch (enemy) {
                case 1, 5, 6, 8, 10, 11 -> 1;
                default -> 0;
            };
            var live = context(enemy);
            var report = duel(enemy, seed, plan, 72, live);
            assertTrue(live.enemyTriggers() > 0, code);
            assertEquals(0, live.styleTriggers());
            assertNotEquals(duel(enemy, seed, plan, 72, null), report, code);
            var offline = context(enemy);
            var silent = duel(enemy, seed, plan, 0, offline);
            assertEquals(report.outcome(), silent.outcome(), code);
            assertEquals(report.casts(), silent.casts(), code);
            assertTrue(silent.events().isEmpty());
            assertEquals(live.enemyTriggers(), offline.enemyTriggers(), code);
        }
    }

    @Test
    void pulsesIdentifyTheActualHitEvenWithLifestealAndTruncatedLogs() {
        int[] stats = CombatStat.zeros();
        stats[CombatStat.LIFESTEAL.ordinal()] = 5000;
        var gear = new Loadout(null, stats, HomesteadProfessions.fresh());
        var first = new Context(0, "GALE", 4, false);
        var log = HomesteadDuel.duel(List.of(foe(0)), gear, 0, 0, 500, 300, missing -> 0,
                BattlePlan.NONE, 72, null, first);
        assertEquals("HEAL", log.events().getFirst().kind());
        assertEquals("BASIC", log.events().get(1).kind());
        assertEquals(List.of(0, 3), first.pulses().subList(0, 2));
        assertEquals(first.styleTriggers(), first.pulses().stream().filter(mask -> (mask & 2) != 0).count());
        assertEquals(first.enemyTriggers(), first.pulses().stream().filter(mask -> (mask & 1) != 0).count());
        var silent = new Context(0, "GALE", 4, false);
        var shortLog = HomesteadDuel.duel(List.of(foe(0)), gear, 0, 0, 500, 300, missing -> 0,
                BattlePlan.NONE, 2, null, silent);
        assertEquals(log.outcome(), shortLog.outcome());
        assertTrue(silent.pulses().isEmpty());
        assertEquals(first.styleTriggers(), silent.styleTriggers());
    }

    @Test
    void oldEntranceAndWrongOrMissingContextCannotActivateAWildEncounter() {
        var wave = List.of(foe(0));
        var old = HomesteadDuel.duel(wave, GEAR, 0, 0, 500, 200, missing -> 0, BattlePlan.NONE, 72);
        assertEquals(old, duel(0, 0, BattlePlan.NONE, 72, null));
        var wrong = new Context(5, "GALE", 4, false);
        assertEquals(old, duel(0, 0, BattlePlan.NONE, 72, wrong));
        var multiple = List.of(foe(5), foe(0));
        assertEquals(HomesteadDuel.duel(multiple, GEAR, 0, 0, 500, 200, missing -> 0, BattlePlan.NONE, 72),
                HomesteadDuel.duel(multiple, GEAR, 0, 0, 500, 200, missing -> 0, BattlePlan.NONE, 72, null, wrong));
        assertEquals(0, wrong.enemyTriggers());
        assertEquals(0, wrong.styleTriggers());
        var trail = new Context(0, "GALE", 4, false);
        var oldFoe = List.of(new Foe(foe(0).def(), false));
        assertEquals(HomesteadDuel.duel(oldFoe, GEAR, 0, 0, 500, 200, missing -> 0, BattlePlan.NONE, 72),
                HomesteadDuel.duel(oldFoe, GEAR, 0, 0, 500, 200, missing -> 0, BattlePlan.NONE, 72, null, trail));
        assertEquals(0, trail.styleTriggers());
    }

    @Test
    void attackSkillsCounterTheBellCraneAndFurnaceWhileCritBreaksGlaze() {
        var bell = context(0);
        assertEquals(100, bell.direct(100, true, true, false).damage());
        assertEquals(100, bell.direct(100, false, false, false).damage());
        var badger = context(1);
        badger.direct(100, false, false, false);
        assertEquals(100, badger.incoming(100, 50, 100, false, 0));
        var crane = context(2);
        assertEquals(100, crane.direct(100, false, false, false).damage());
        assertEquals(55, crane.direct(100, false, false, false).damage());
        crane.direct(100, true, true, false);
        assertEquals(100, crane.direct(100, false, false, false).damage());
        var shell = context(5);
        assertEquals(65, shell.direct(100, false, false, false).damage());
        assertEquals(100, shell.direct(100, false, false, true).damage());
        assertEquals(100, shell.direct(100, false, false, false).damage());
        var furnace = context(6);
        furnace.incoming(100, 50, 100, false, 0);
        furnace.incoming(100, 50, 100, false, 0);
        furnace.direct(100, true, true, false);
        assertEquals(100, furnace.incoming(100, 50, 100, false, 0));
        assertEquals(0, furnace.enemyTriggers());
    }

    @Test
    void pressureAndTimingRespondToHealingAccuracyCastingAndElapsedTime() {
        var cinders = context(4);
        assertEquals(100, cinders.incoming(100, 51, 100, false, 0));
        assertEquals(140, cinders.incoming(100, 50, 100, false, 0));
        var clam = context(9);
        assertEquals(50, clam.direct(100, false, false, false).damage());
        assertEquals(100, clam.direct(100, true, true, true).damage());
        assertEquals(50, clam.direct(100, true, true, false).damage());
        var otter = context(10);
        otter.miss();
        otter.miss();
        assertEquals(160, otter.incoming(100, 50, 100, false, 0));
        assertEquals(100, otter.incoming(100, 50, 100, false, 0));
        var moth = context(12);
        assertEquals(100, moth.incoming(100, 50, 100, false, 0));
        assertEquals(155, moth.incoming(100, 50, 100, true, 0));
        var raven = context(13);
        assertEquals(100, raven.direct(100, false, false, false).damage());
        assertEquals(70, raven.direct(100, false, false, true).damage());
        var sand = context(14);
        assertEquals(100, sand.incoming(100, 50, 100, false, 5999));
        assertEquals(115, sand.incoming(100, 50, 100, false, 6000));
        assertEquals(160, sand.incoming(100, 50, 100, false, 60_000));
    }

    @Test
    void fourBossPhasesCanBeCounteredAndNeverRestartAfterLifeSteal() {
        var leaves = context(3);
        leaves.afterDamage(50, 100);
        assertEquals(40, leaves.direct(100, false, false, false).damage());
        assertEquals(100, leaves.direct(100, true, true, false).damage());
        leaves.afterDamage(60, 100);
        leaves.afterDamage(50, 100);
        assertEquals(100, leaves.direct(100, false, false, false).damage());
        var masks = context(7);
        masks.direct(100, true, true, false);
        masks.afterDamage(50, 100);
        assertEquals(50, masks.direct(100, true, true, false).damage());
        assertEquals(100, masks.direct(100, false, false, false).damage());
        assertEquals(100, masks.direct(100, true, true, false).damage());
        var tide = context(11);
        tide.afterDamage(50, 100);
        tide.healed();
        assertEquals(100, tide.incoming(100, 50, 100, false, 0));
        assertEquals(160, tide.incoming(100, 50, 100, false, 0));
        var clock = context(15);
        assertEquals(2000, clock.afterDamage(50, 100));
        assertEquals(0, clock.afterDamage(49, 100));
        assertEquals(2000, clock.afterDamage(25, 100));
        assertEquals(0, clock.afterDamage(24, 100));
        var burst = context(15);
        assertEquals(2000, burst.afterDamage(17, 100));
        assertEquals(0, burst.afterDamage(5, 100));
        assertEquals(1, burst.enemyTriggers());
    }

    @Test
    void wardSealsOnlyTheBossPhaseAndRewindDelaysTheRealClock() {
        for (int boss : List.of(3, 7, 11, 15)) {
            var ward = new Context(boss, "GALE", 1, true);
            assertEquals(duel(boss, 0, BattlePlan.NONE, 72, null), duel(boss, 0, BattlePlan.NONE, 72, ward));
            assertEquals(0, ward.enemyTriggers());
            assertEquals(0, ward.styleTriggers());
        }
        var normal = new Context(0, "GALE", 1, true);
        duel(0, 0, BattlePlan.NONE, 72, normal);
        assertEquals(1, normal.enemyTriggers());
        var clock = context(15);
        var swings = events(duel(15, 0, BattlePlan.NONE, 72, clock), 0, "BASIC");
        int interval = swings.get(1).atMs() - swings.getFirst().atMs();
        int delays = 0;
        for (int i = 1; i < swings.size(); i++) {
            int duration = swings.get(i).atMs() - swings.get(i - 1).atMs();
            if (duration == interval + 2000) delays++;
            else assertEquals(interval, duration);
        }
        assertTrue(delays > 0);
        assertEquals(clock.enemyTriggers(), delays);
        var styled = new Context(15, "GALE", 4, true);
        duel(15, 0, BattlePlan.NONE, 72, styled);
        assertEquals(0, styled.enemyTriggers());
        assertTrue(styled.styleTriggers() > 0);
    }

    @Test
    void everyStyleProgressesAtTwoThreeAndFourMatches() {
        for (String style : List.of("GALE", "BULWARK", "EMBER", "TIDE")) {
            for (boolean en : List.of(false, true)) {
                assertEquals(4, List.of(1, 2, 3, 4).stream()
                        .map(n -> HomesteadWildCombat.effect(style, n, en)).distinct().count());
            }
        }
        for (int links = 1; links <= 4; links++) {
            var gale = new Context(8, "GALE", links, false);
            var ember = new Context(8, "EMBER", links, false);
            var guard = new Context(8, "BULWARK", links, false);
            var tide = new Context(8, "TIDE", links, false);
            assertEquals(100, gale.direct(100, true, true, false).damage());
            assertEquals(100, ember.direct(100, true, false, false).damage());
            assertEquals(links == 4 ? 190 : 100, gale.direct(100, false, false, false).damage());
            assertEquals(links == 4 ? 200 : 100, ember.direct(100, true, true, false).damage());
            assertEquals(links == 4 ? 50 : 0, guard.blocked(100));
            assertEquals(List.of(100, 140, 165, 190).get(links - 1).longValue(), gale.direct(100, false, false, false).damage());
            var burst = ember.direct(100, true, true, false);
            assertEquals(List.of(100, 160, 180, 200).get(links - 1).longValue(), burst.damage());
            assertEquals(links >= 3 ? 5 : 0, burst.mana());
            long blocked = guard.blocked(100);
            assertEquals(List.of(0, 35, 45, 50).get(links - 1).longValue(), blocked);
            assertEquals(List.of(0, 35, 67, 100).get(links - 1).longValue(), guard.reflected(blocked));
            assertFalse(tide.tideReady());
            assertEquals(links == 4, tide.tideReady());
            assertEquals(links == 2 || links == 3, tide.tideReady());
            assertEquals(links >= 3 ? 10 : 0, tide.tideMana());
            for (var context : List.of(gale, ember, guard)) {
                assertEquals(links < 2 ? 0 : links == 4 ? 2 : 1, context.styleTriggers());
            }
        }
    }

    @Test
    void paidSkillChecksDoNotConsumeSurchargeAndEmberRefundsOnlyOnHit() {
        var shortfall = new Context(8, "EMBER", 4, false);
        var fallback = duel(8, 1, plan("COMMON_STRIKE", 13), 72, shortfall);
        assertTrue(fallback.casts().isEmpty());
        assertEquals(0, shortfall.enemyTriggers());
        assertEquals(0, shortfall.styleTriggers());
        var burst = new Context(8, "EMBER", 4, false);
        var fight = duel(8, 1, plan("COMMON_STRIKE", 20), 72, burst);
        assertEquals(6, events(fight, 0, "CAST").getFirst().mp());
        var first = events(fight, 0, "SKILL").getFirst();
        assertTrue(first.value() > 0);
        assertEquals(17, first.mp(), "剩 6，施法期间自然回复 6，引爆再回 5");
        assertTrue(burst.styleTriggers() > 0);
        assertEquals(2, burst.enemyTriggers());
        assertEquals(10, burst.cost(10));
        var miss = duel(8, 0, plan("COMMON_STRIKE", 20), 72, new Context(8, "EMBER", 4, false));
        var failed = events(miss, 0, "SKILL").getFirst();
        assertEquals(0, failed.value());
        assertEquals(12, failed.mp());
    }

    @Test
    void blockedDamageAndCounterShareTheTrailTacticAndCombatLog() {
        var stone = new Tactic("STONE");
        var guard = new Context(8, "BULWARK", 4, false);
        var report = HomesteadDuel.duel(List.of(foe(8)), GEAR, 0, 1, 500, 500, missing -> 0,
                BattlePlan.NONE, 72, stone, guard);
        assertTrue(stone.triggered());
        assertEquals(1, events(report, 1, "BASIC").getFirst().value(), "4 点先石印减至 2，再挡 1 点");
        assertEquals(2, events(report, 0, "REFLECT").getFirst().value());
        assertEquals(500 - report.outcome().damageTaken(), report.outcome().hp());
        assertEquals(report.outcome().damage(), report.events().stream()
                .filter(e -> e.actor() == 0 && ("REFLECT".equals(e.kind()) || "BASIC".equals(e.kind())))
                .mapToLong(Event::value).sum());
        assertEquals(foe(8).maxHp(), report.outcome().damage());
    }

    @Test
    void tideCannotReviveAndTheHealUsesActualMissingHealth() {
        var lethal = new Context(8, "TIDE", 4, false);
        var loss = HomesteadDuel.duel(List.of(foe(8)), GEAR, 0, 1, 500, 8, missing -> 0,
                BattlePlan.NONE, 72, null, lethal);
        assertEquals(0, loss.outcome().hp());
        assertEquals(0, lethal.styleTriggers());
        var tide = new Context(8, "TIDE", 4, false);
        var report = HomesteadDuel.duel(List.of(foe(8)), GEAR, 0, 1, 500, 500, missing -> 0,
                BattlePlan.NONE, 72, null, tide);
        var heals = events(report, 0, "HEAL");
        assertEquals(tide.styleTriggers(), heals.size());
        assertEquals(8, heals.getFirst().value());
        assertEquals(500, heals.getFirst().hp());
        assertEquals(500 - report.outcome().damageTaken() + heals.stream().mapToLong(Event::value).sum(),
                report.outcome().hp());
    }
}
