package com.ihomy.homestead.core;

import com.ihomy.homestead.content.ActionDef.BattleDef;
import com.ihomy.homestead.content.AttackType;
import com.ihomy.homestead.content.BattleSkillDef;
import com.ihomy.homestead.content.EquipmentDef;
import com.ihomy.homestead.content.HomesteadContent;
import com.ihomy.homestead.core.HomesteadDuel.BattlePlan;
import com.ihomy.homestead.core.HomesteadDuel.Event;
import com.ihomy.homestead.core.HomesteadDuel.Foe;
import com.ihomy.homestead.core.HomesteadDuel.Loadout;
import com.ihomy.homestead.core.HomesteadDuel.SkillBook;
import com.ihomy.homestead.core.HomesteadDuel.SkillSlot;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

import static com.ihomy.homestead.content.AttackType.*;
import static org.junit.jupiter.api.Assertions.*;

class HomesteadCombatTimelineTest {
    private static final HomesteadContent CONTENT = new HomesteadContent();
    private static final BattleDef RABBIT = CONTENT.monster("HUNT_RABBIT").battle();
    private static final Loadout PLAYER = new Loadout(THRUST, new EquipmentDef.Attrs(194, 0, 0),
            HomesteadProfessions.fresh());

    private static BattleDef move(AttackType type) {
        var template = new com.ihomy.homestead.content.ActionDef.MonsterStats(106, 100, 4,
                type.monsterInterval(), type.accuracy, 500);
        return new BattleDef(template, RABBIT.kind(), RABBIT.name(), RABBIT.nameEn(), RABBIT.weak(),
                RABBIT.tough(), RABBIT.dodge(), type, RABBIT.defenses());
    }

    private static Foe foe(AttackType type, int slot, SkillSlot... skills) {
        return new Foe(move(type), false, List.of(skills), 10000, 10_000_000, 10000, slot);
    }

    private static SkillSlot skill(String code, String type, int castMs, BattleSkillDef.Effect... effects) {
        return new SkillSlot(new BattleSkillDef(code, "COMMON", type, code, code, "", "", "", 10,
                0, 60_000, 0, 0, 5000, 0, 3000, List.of(effects), 1, 0, "SINGLE", castMs,
                "DAMAGE", "SINGLE", "INHERIT", "NONE", null), 1);
    }

    private static HomesteadDuel.BattleReport duel(List<Foe> foes, SkillSlot... bar) {
        var plan = new BattlePlan(new SkillBook(List.of(bar)), List.of(), 200, 200);
        return HomesteadDuel.duel(foes, PLAYER, 0, 0, 5000, 5000, null, plan, 72);
    }

    private static Event first(List<Event> events, int slot, String kind) {
        return events.stream().filter(e -> e.actorSlot() == slot && kind.equals(e.kind())).findFirst().orElseThrow();
    }

    @Test void meadowRabbitHasNoIdleGapBetweenSwingsAgainstANewPlayer() {
        int hits = 0, attempts = 0, oldAttempts = 0, wins = 0;
        var fresh = new Loadout(null, HomesteadProfessions.fresh());
        var original = new Foe(move(BASH), false);
        var rabbit = new Foe(RABBIT, false);
        for (int seed = 0; seed < 256; seed++) {
            var fight = HomesteadDuel.duel(List.of(rabbit), fresh, 0, seed,
                    110, 110, null, BattlePlan.NONE, HomesteadDuel.MAX_EVENTS);
            var baseline = HomesteadDuel.duel(List.of(original), fresh, 0, seed,
                    110, 110, null, BattlePlan.NONE, HomesteadDuel.MAX_EVENTS);
            assertEquals(fight.outcome().turns() + 1, fight.events().size());
            assertEquals(2400, fight.playerReadyAtMs());
            assertEquals(1600, fight.foeReadyAtMs().get(4));
            var attacks = fight.events().stream().filter(e -> e.actor() == 1).toList();
            assertFalse(attacks.isEmpty());
            for (int i = 0; i < attacks.size(); i++) {
                var event = attacks.get(i);
                assertEquals("BASIC", event.kind());
                assertEquals(4, event.actorSlot());
                assertEquals(-1, event.targetSlot());
                assertEquals((i + 1) * 1600, event.atMs());
                assertEquals(event.atMs() + 1600, event.nextAtMs());
                if (event.value() > 0) hits++;
            }
            attempts += attacks.size();
            oldAttempts += (int) baseline.events().stream().filter(e -> e.actor() == 1).count();
            if (fight.outcome().won()) wins++;
        }
        LoggerFactory.getLogger(getClass()).info("256 rabbit battles, attacks {} -> {}, landed {}, player wins {}",
                oldAttempts, attempts, hits, wins);
        assertTrue(attempts > oldAttempts * 1.5);
        assertTrue(wins > 250);
    }

    @Test void aFirstWeaponSpeedsUpTheFightWithoutEndingItOnTheFirstOrdinaryHit() {
        var fresh = HomesteadProfessions.fresh();
        assertEquals(110, fresh.maxHp(0));
        assertEquals(11, fresh.baseAttack(null));
        assertEquals(106, HomesteadDuel.enemyMax(RABBIT, false));
        var target = List.of(new Foe(RABBIT, false));
        for (String code : List.of("APPRENTICE_THRUST", "APPRENTICE_BOW", "APPRENTICE_FIRE")) {
            int[] stats = HomesteadBonus.combatStats(CONTENT, List.of(
                    new HomesteadBonus.WornGear(code, "COMMON", 0, List.of())));
            var weapon = CONTENT.gear(code).attackType();
            var beginner = new Loadout(weapon, stats, fresh);
            var veteran = new Loadout(weapon, stats, HomesteadProfessions.migrate(150, weapon));
            int blows = 0, rapid = 0;
            for (int seed = 0; seed < 256; seed++) {
                var opening = HomesteadDuel.duel(target, beginner, 0, seed, 110, 110, null, BattlePlan.NONE, 0).outcome();
                assertTrue(opening.won());
                assertTrue(opening.hits() > 1 || opening.crits() > 0, code);
                blows += opening.hits();
                if (opening.hits() == 1) rapid++;
                var old = HomesteadDuel.duel(target, veteran, 0, seed, 1320, 1320, null, BattlePlan.NONE, 0).outcome();
                assertEquals(1, old.hits(), code);
            }
            LoggerFactory.getLogger(getClass()).info("{} rabbit: 256 battles, landed {}, one-hit {}", code, blows, rapid);
            assertEquals(0, rapid, code);
            assertTrue(blows >= 512 && blows <= 1024);
        }
        for (var monster : CONTENT.monsters()) {
            assertEquals(monster.battle().stats().hp(), HomesteadDuel.enemyMax(monster.battle(), false));
        }
    }

    @Test void theOpeningPairIntroducesGearGraduallyWithoutChangingLaterOrDeepWaves() {
        var beginner = new Loadout(null, HomesteadProfessions.fresh());
        int[] stats = HomesteadBonus.combatStats(CONTENT, List.of(
                new HomesteadBonus.WornGear("APPRENTICE_THRUST", "COMMON", 0, List.of())));
        var armed = new Loadout(THRUST, stats, HomesteadProfessions.fresh());
        int previousWins = 257;
        for (var region : HomesteadDungeon.all()) {
            if (region.tier() != 1) continue;
            int wins = 0, armedWins = 0, clipped = 0;
            long hp = 0, duration = 0;
            for (int seed = 0; seed < 256; seed++) {
                var group = HomesteadDungeon.waves(region, seed).getFirst();
                assertEquals(region.monsters().subList(0, 2), group);
                int[] slots = HomesteadFormation.place(HomesteadEngine.mix64(seed), group.size());
                var foes = new ArrayList<Foe>();
                for (int i = 0; i < group.size(); i++) {
                    var monster = CONTENT.monster(group.get(i));
                    assertTrue(monster.level() <= 13);
                    var kit = CONTENT.enemyKit(monster.code()).stream().map(skill -> new SkillSlot(skill, 1)).toList();
                    foes.add(new Foe(monster.battle(), false, kit,
                            HomesteadDungeon.groupScaleBp(region, 0, group.size()), 10000,
                            HomesteadDungeon.groupAttackBp(region, 0, 10000), slots[i]));
                }
                var battle = HomesteadDuel.duel(foes, beginner, 0, HomesteadEngine.mix64(seed), 110, 110,
                        null, BattlePlan.NONE, HomesteadDuel.MAX_EVENTS);
                if (battle.outcome().won()) wins++;
                var equipped = HomesteadDuel.duel(foes, armed, 0, HomesteadEngine.mix64(seed), 110, 110,
                        null, BattlePlan.NONE, 0);
                if (equipped.outcome().won()) armedWins++;
                if (battle.events().size() < battle.outcome().turns() + 1) clipped++;
                hp += battle.outcome().hp();
                duration += battle.outcome().durationMs();
            }
            LoggerFactory.getLogger(getClass()).info("{} first wave: unarmed {}/256, equipped {}/256, mean HP {}, ms {}, truncated {}",
                    region.code(), wins, armedWins, hp / 256, duration / 256, clipped);
            if (region.rank() == 1) {
                assertTrue(wins > 250);
                assertTrue(hp / 256 < 90);
            } else {
                assertTrue(wins < previousWins, region.code());
                assertTrue(armedWins > wins, region.code());
            }
            previousWins = wins;
            assertTrue(armedWins >= 192, region.code());
            assertTrue(clipped < 4);
            assertEquals(7500, HomesteadDungeon.groupScaleBp(region, 1, 3));
            assertEquals(10000, HomesteadDungeon.groupAttackBp(region, 1, 10000));
        }
        for (var region : HomesteadDungeon.deep()) {
            assertEquals(10000, HomesteadDungeon.groupScaleBp(region, 0, 2));
            assertEquals(15000, HomesteadDungeon.groupAttackBp(region, 0, 15000));
        }
    }

    @Test void everyCombatantHasAFirstActionEvenIfTheFirstStrikeDefeatsTheOpponent() {
        var thrower = new Loadout(THROW, new EquipmentDef.Attrs(500, 0, 0), HomesteadProfessions.fresh());
        var battle = HomesteadDuel.duel(List.of(new Foe(RABBIT, false)), thrower, 0, 0,
                128, 128, null, BattlePlan.NONE, 72);
        assertEquals(1600, battle.playerReadyAtMs());
        assertEquals(1600, battle.foeReadyAtMs().get(4));
        assertEquals(1600, battle.outcome().durationMs());
        assertEquals(1, battle.outcome().swings());
        assertEquals(4, battle.events().getFirst().targetSlot());
        assertTrue(battle.events().stream().noneMatch(e -> e.actor() == 1));
    }

    @Test void simultaneousSwingsResolvePlayerFirstWhileEveryEnemyRetainsItsOwnClock() {
        var battle = duel(List.of(foe(BASH, 6), foe(THRUST, 0), foe(THROW, 3)));
        var equal = battle.events().stream().filter(e -> e.atMs() == 2000).map(Event::actorSlot).toList();
        assertEquals(List.of(-1, 0), equal);
        for (int slot : List.of(0, 3, 6)) {
            int interval = battle.foeReadyAtMs().get(slot);
            int next = interval;
            int attacks = 0;
            for (var event : battle.events()) {
                if (event.actorSlot() != slot) continue;
                assertEquals(next, event.atMs());
                next += interval;
                assertEquals(next, event.nextAtMs());
                attacks++;
            }
            assertTrue(attacks >= 8);
        }
    }

    @Test void overlappingCastsCompleteOnTimeDespiteReceivedHitsAndFallBackToBasicOnCooldown() {
        var quick = skill("HIT", "ATTACK", 1200);
        var windup = skill("WINDUP", "ATTACK", 5500);
        var battle = duel(List.of(foe(THROW, 0, quick), foe(THRUST, 3), foe(BASH, 6, quick)), windup);
        var events = battle.events();
        for (int slot : List.of(-1, 0, 6)) {
            var begin = first(events, slot, "CAST");
            var done = first(events, slot, "SKILL");
            assertEquals(begin.atMs() + begin.value(), done.atMs());
            assertEquals(begin.nextAtMs(), done.atMs());
            assertEquals(done.nextAtMs(), first(events, slot, "BASIC").atMs());
        }
        var cast = first(events, -1, "CAST");
        assertTrue(events.stream().anyMatch(e -> e.actor() == 1 && e.value() > 0 && "BASIC".equals(e.kind())
                && e.atMs() > cast.atMs() && e.atMs() < cast.nextAtMs()));
        assertTrue(events.stream().noneMatch(e -> "INTERRUPT".equals(e.kind())));
    }

    @Test void aControlledCastIsInterruptedAndItsNewClockIncludesTheStun() {
        var stun = skill("STOP", "DEBUFF", 300, new BattleSkillDef.Effect("STUN", 1, 0, 1200));
        var events = duel(List.of(foe(THRUST, 0, stun)), skill("WINDUP", "ATTACK", 5500)).events();
        var stopped = first(events, -1, "INTERRUPT");
        var controlled = first(events, -1, "CONTROL");
        assertEquals(stopped.atMs(), controlled.atMs());
        assertEquals(stopped.nextAtMs(), controlled.nextAtMs());
        assertEquals(stopped.atMs() + 2000 + 1200, controlled.nextAtMs());
        assertEquals(controlled.nextAtMs(), first(events, -1, "BASIC").atMs());
    }

    @Test void aCastFollowsTheNextLiveTargetIfItsOriginalTargetDiesToOngoingDamage() {
        int hpScale = (int) (240 * 10_000 / HomesteadDuel.enemyMax(RABBIT, false));
        var lead = new Foe(move(THRUST), false, List.of(), 10000, hpScale, 10000, 0);
        var events = duel(List.of(lead, foe(BASH, 6)), skill("BLEED", "DOT", 100),
                skill("FINISH", "ATTACK", 4000)).events();
        var cast = events.stream().filter(e -> "CAST".equals(e.kind()) && "FINISH".equals(e.skill()))
                .findFirst().orElseThrow();
        var hit = first(events, -1, "SKILL");
        assertEquals(0, cast.targetSlot());
        assertTrue(events.stream().anyMatch(e -> "DOT".equals(e.kind()) && e.targetSlot() == 0
                && e.hits().getFirst().hp() == 0 && e.atMs() > cast.atMs() && e.atMs() < hit.atMs()));
        assertEquals(6, hit.targetSlot());
        assertEquals(cast.nextAtMs(), hit.atMs());
    }

    @Test void allEnemiesSharePlayerDefinitionsWithTheirManuals() {
        var all = new ArrayList<>(CONTENT.monsters());
        all.addAll(CONTENT.wilds().enemies());
        for (var enemy : all) {
            var kit = CONTENT.enemyKit(enemy.code());
            var books = CONTENT.bookDrops(enemy.code());
            assertFalse(books.isEmpty(), enemy.code());
            for (String book : books) {
                var skill = CONTENT.battleSkill(book.substring(5));
                assertTrue(kit.stream().anyMatch(s -> s == skill), enemy.code());
                assertTrue(skill.mp() <= enemy.battle().stats().mp(), enemy.code() + " " + skill.code());
            }
        }
    }

    @Test void monstersUseManualsAndPassivesNeverConsumeTurns() {
        var player = new Loadout(null, HomesteadProfessions.fresh());
        for (String code : List.of("HUNT_RABBIT", "SHOOT_PHEASANT", "FIGHT_WOLF", "HUNT_BEAR")) {
            var enemy = CONTENT.monster(code).battle();
            var slots = CONTENT.enemyKit(code).stream().map(skill -> new SkillSlot(skill, 1)).toList();
            var foe = new Foe(enemy, false, slots, 10000, 10000, 10000, 4, code);
            var events = HomesteadDuel.duel(List.of(foe), player, 0, 42, 5000, 5000, null,
                    BattlePlan.NONE, HomesteadDuel.MAX_EVENTS).events();
            for (var slot : slots) {
                boolean cast = events.stream().anyMatch(e -> e.actor() == 1 && "CAST".equals(e.kind())
                        && slot.code().equals(e.skill()));
                assertEquals(!BattleSkillDef.TYPE_PASSIVE.equals(slot.def().type()), cast, slot.code());
            }
            if ("FIGHT_WOLF".equals(code)) assertTrue(events.stream().anyMatch(e ->
                    "DOT".equals(e.kind()) && e.actor() == 1 && e.value() > 0));
        }
    }
}
