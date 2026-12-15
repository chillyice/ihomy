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
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

/** 固定种子对照同一波的自然判定和巡山共鸣。技能、站位、伤害及战报均走正式引擎。 */
class HomesteadTrailTacticTest {
    private static final HomesteadContent CONTENT = new HomesteadContent();
    private static final Loadout GEAR = new Loadout(null, CombatStat.zeros(), HomesteadProfessions.fresh());
    private static final Foe RABBIT = new Foe(CONTENT.action("HUNT_RABBIT").battle(), false, List.of(),
            10_000, 20_000, 10_000, 0);
    private static final Foe BOSS = new Foe(CONTENT.action("EXORCISE_BOSS_4").battle(), false);

    private static SkillSlot slot(String skill) {
        return new SkillSlot(CONTENT.battleSkill(skill), 1);
    }

    private static BattleReport basic(Foe foe, long seed, Tactic tactic) {
        return HomesteadDuel.duel(List.of(foe), GEAR, 0, seed, 500, 500, missing -> 0,
                BattlePlan.NONE, HomesteadDuel.MAX_EVENTS, tactic);
    }

    private static List<Event> events(BattleReport report, int actor, String kind) {
        return report.events().stream().filter(e -> e.actor() == actor && kind.equals(e.kind())).toList();
    }

    private static void verifyBasicLog(BattleReport report) {
        var attacks = events(report, 0, "BASIC");
        assertEquals(report.outcome().swings(), attacks.size());
        assertEquals(report.outcome().hits(), attacks.stream().filter(e -> e.value() > 0).count());
        assertEquals(report.outcome().damage(), attacks.stream().mapToLong(Event::value).sum());
        assertEquals(report.outcome().damageTaken(), events(report, 1, "BASIC").stream().mapToLong(Event::value).sum());
        assertEquals(report.outcome().hp(), report.events().getLast().hp());
        for (var event : attacks) assertEquals(event.value(), event.hits().getFirst().value());
    }

    @Test
    void woodRecoversOnlyFirstMissWithoutAdvancingTheRandomSequence() {
        var tactic = new Tactic("WOOD");
        var normal = events(basic(RABBIT, 1, null), 0, "BASIC");
        var report = basic(RABBIT, 1, tactic);
        var attacks = events(report, 0, "BASIC");
        assertEquals(0, normal.get(0).value());
        assertEquals(0, normal.get(1).value());
        assertTrue(tactic.triggered());
        assertTrue(attacks.get(0).value() > 0);
        assertEquals(0, attacks.get(1).value());
        assertEquals(normal.get(2).value(), attacks.get(2).value());
        verifyBasicLog(report);
    }

    @Test
    void fishingWaitsForANoncriticalHitAndUsesActualRemainingHp() {
        var tactic = new Tactic("FISHING");
        var normal = events(basic(RABBIT, 0, null), 0, "BASIC");
        var report = basic(RABBIT, 0, tactic);
        var attacks = events(report, 0, "BASIC");
        assertTrue(tactic.triggered());
        assertEquals(normal.getFirst().value(), attacks.getFirst().value(), "第一下自然暴击不消耗共鸣");
        long second = normal.get(1).value();
        assertTrue(second > 0);
        assertEquals(second + (second + 1) / 2, attacks.get(1).value());
        assertEquals(normal.get(2).value(), attacks.get(2).value());
        assertTrue(report.outcome().crits() >= 2);
        assertEquals(RABBIT.maxHp(), report.outcome().damage());
        verifyBasicLog(report);
    }

    @Test
    void stoneReducesOnlyFirstIncomingHitAndReportsRealDamageForBasicAndSkill() {
        var heavy = new SkillSlot(CONTENT.monsterSkills().stream()
                .filter(s -> "MON_HEAVY".equals(s.code())).findFirst().orElseThrow(), 1);
        for (boolean skill : List.of(false, true)) {
            var plan = new BattlePlan(SkillBook.EMPTY, skill ? List.of(heavy) : List.of(), 0, 100);
            var normal = HomesteadDuel.duel(List.of(RABBIT), GEAR, 0, 1, 500, 500, missing -> 0, plan, 72);
            var tactic = new Tactic("STONE");
            var report = HomesteadDuel.duel(List.of(RABBIT), GEAR, 0, 1, 500, 500, missing -> 0, plan, 72, tactic);
            var received = normal.events().stream().filter(e -> e.actor() == 1 && e.value() > 0
                    && ("BASIC".equals(e.kind()) || "SKILL".equals(e.kind()))).toList();
            assertTrue(tactic.triggered());
            long first = received.getFirst().value();
            assertEquals(skill ? "SKILL" : "BASIC", received.getFirst().kind());
            assertEquals(normal.outcome().damageTaken() - first + first / 2, report.outcome().damageTaken());
            assertEquals(500 - report.outcome().damageTaken(), report.outcome().hp());
            assertEquals(report.outcome().damageTaken(), report.events().stream()
                    .filter(e -> e.actor() == 1 && ("BASIC".equals(e.kind()) || "SKILL".equals(e.kind())))
                    .mapToLong(Event::value).sum());
        }
    }

    @Test
    void ranchRecoversAtFortyPercentBeforeFoodAndCannotRevive() {
        var missingAtMeal = new AtomicLong();
        var tactic = new Tactic("RANCH");
        var report = HomesteadDuel.duel(List.of(RABBIT), GEAR, 0, 1, 100, 44, missing -> {
            missingAtMeal.compareAndSet(0, missing);
            return 1;
        }, BattlePlan.NONE, 72, tactic);
        assertTrue(tactic.triggered());
        var heals = events(report, 0, "HEAL");
        assertEquals(1, heals.size());
        assertEquals(15, heals.getFirst().value());
        assertEquals(55, heals.getFirst().hp());
        assertEquals(45, missingAtMeal.get());
        assertEquals(56, events(report, 0, "EAT").getFirst().hp());
        assertEquals(2, report.outcome().meals());
        var lethal = new Tactic("RANCH");
        var loss = HomesteadDuel.duel(List.of(RABBIT), GEAR, 0, 1, 100, 4, missing -> 100, BattlePlan.NONE, 72, lethal);
        assertFalse(lethal.triggered());
        assertEquals(0, loss.outcome().hp());
        assertEquals(0, loss.outcome().meals());
    }

    @Test
    void forageRefundsHalfOfTheDiscountedCostOnceButRequiresFullPayment() {
        var stats = CombatStat.zeros();
        stats[CombatStat.MP_COST.ordinal()] = 1000;
        var gear = new Loadout(null, stats, HomesteadProfessions.fresh());
        var book = new SkillBook(List.of(slot("COMMON_STRIKE")));
        var tactic = new Tactic("FORAGE");
        var report = HomesteadDuel.duel(List.of(RABBIT), gear, 0, 1, 500, 500, missing -> 0,
                new BattlePlan(book, List.of(), 20, 0), 72, tactic);
        assertTrue(tactic.triggered());
        var casts = events(report, 0, "CAST");
        assertEquals(16, casts.getFirst().mp(), "10 点降低为 9 点，返还 5 点");
        assertEquals(11, casts.get(1).mp(), "第二次回满后扣 9 点，不再返还");
        var shortfall = new Tactic("FORAGE");
        var plain = HomesteadDuel.duel(List.of(RABBIT), gear, 0, 1, 500, 500, missing -> 0,
                new BattlePlan(book, List.of(), 8, 0), 72, shortfall);
        assertFalse(shortfall.triggered());
        assertTrue(plain.casts().isEmpty());
    }

    @Test
    void farmSavesTheBonusForTheFirstBossHitEvenInsideAnAreaAttack() {
        var tactic = new Tactic("FARM");
        var normal = events(basic(BOSS, 1, null), 0, "BASIC");
        var strikes = events(basic(BOSS, 1, tactic), 0, "BASIC");
        assertTrue(tactic.triggered());
        assertEquals(0, strikes.getFirst().value());
        long direct = normal.stream().filter(e -> e.value() > 0).findFirst().orElseThrow().value();
        assertEquals(direct + direct / 2, strikes.stream().filter(e -> e.value() > 0).findFirst().orElseThrow().value());
        var sweep = new BattlePlan(new SkillBook(List.of(slot("WARD_SWEEP"))), List.of(), 100, 0);
        var roster = List.of(RABBIT, BOSS, new Foe(BOSS.def(), true, List.of(), 10_000, 10_000, 10_000, 8));
        var base = HomesteadDuel.duel(roster, GEAR, 0, 0, 500, 500, missing -> 0, sweep, 72);
        var boosted = HomesteadDuel.duel(roster, GEAR, 0, 0, 500, 500, missing -> 0, sweep, 72, new Tactic("FARM"));
        var before = events(base, 0, "SKILL").getFirst().hits();
        var after = events(boosted, 0, "SKILL").getFirst();
        assertEquals(3, before.size());
        assertEquals(before.getFirst(), after.hits().getFirst());
        long boss = before.get(1).value();
        assertEquals(boss + boss / 2, after.hits().get(1).value());
        assertEquals(before.getLast(), after.hits().getLast());
        assertEquals(after.value(), after.hits().stream().mapToLong(HomesteadDuel.Hit::value).sum());
    }

    @Test
    void noApplicableTriggerPreservesTheOldReportAndOfflineCombatStillTriggers() {
        var stats = CombatStat.zeros();
        stats[CombatStat.ATK.ordinal()] = 5000;
        var fast = new Loadout(null, stats, HomesteadProfessions.fresh());
        var wave = List.of(RABBIT);
        var plain = HomesteadDuel.duel(wave, fast, 0, 0, 500, 500, missing -> 0, BattlePlan.NONE, 72);
        for (String skill : List.of("WOOD", "STONE", "RANCH", "FORAGE", "FISHING", "FARM")) {
            var tactic = new Tactic(skill);
            assertEquals(plain, HomesteadDuel.duel(wave, fast, 0, 0, 500, 500, missing -> 0, BattlePlan.NONE, 72, tactic));
            assertFalse(tactic.triggered(), skill);
        }
        var offline = new Tactic("WOOD");
        var silent = HomesteadDuel.duel(wave, GEAR, 0, 1, 500, 500, missing -> 0, BattlePlan.NONE, 0, offline);
        assertTrue(offline.triggered());
        assertTrue(silent.events().isEmpty());
        assertEquals(basic(RABBIT, 1, new Tactic("WOOD")).outcome(), silent.outcome());
    }
}
