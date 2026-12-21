package com.ihomy.homestead.core;

import com.ihomy.homestead.content.ActionDef;
import com.ihomy.homestead.content.AttackType;
import com.ihomy.homestead.content.BattleSkillDef;
import com.ihomy.homestead.content.CombatStat;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import java.util.EnumMap;
import java.util.List;
import java.util.stream.IntStream;

import static com.ihomy.homestead.content.AttackType.*;
import static org.junit.jupiter.api.Assertions.*;

/** 同一配装、阵型与种子，排除职业等级、怪物弱点、掉落装备的干扰。 */
class HomesteadCombatStyleTest {
    private static final int RUNS = 64;
    private static final ActionDef.BattleDef NEUTRAL = dummy(0);

    private static ActionDef.BattleDef dummy(int resist) {
        var defenses = new EnumMap<AttackType, ActionDef.Defense>(AttackType.class);
        for (var type : values()) defenses.put(type, new ActionDef.Defense(0, resist));
        return new ActionDef.BattleDef(new ActionDef.MonsterStats(246, 105, 45, 10, 9400, 500), "NORMAL", "木桩", "Target", List.of(THRUST, SLASH),
                List.of(FIRE, WATER), Group.MELEE, THRUST, defenses);
    }

    private static List<HomesteadDuel.Foe> group(int count) {
        return IntStream.of(1, 6, 3, 0).limit(count)
                .mapToObj(slot -> new HomesteadDuel.Foe(NEUTRAL, false, List.of(), 10000, 10_000_000, 5000, slot))
                .toList();
    }

    private static HomesteadDuel.Loadout gear(AttackType type, int single, int area, int duration) {
        int[] stats = CombatStat.zeros();
        stats[CombatStat.ATK.ordinal()] = 194;
        stats[CombatStat.SINGLE_DMG.ordinal()] = single;
        stats[CombatStat.AREA_DMG.ordinal()] = area;
        stats[CombatStat.BUFF_DURATION.ordinal()] = duration;
        return new HomesteadDuel.Loadout(type, stats, HomesteadProfessions.fresh());
    }

    private static HomesteadDuel.Loadout gear(AttackType type) {
        return gear(type, 0, 0, 0);
    }

    private static BattleSkillDef skill(String type, String shape, AttackType affinity, BattleSkillDef.Effect... effects) {
        return new BattleSkillDef("TEST", "COMMON", type, "试招", "Test", "", "", "", 60, 0, 60_000,
                0, 0, 10000, 0, 3000, List.of(effects), 1, 0, "SINGLE", 100, "DAMAGE",
                shape, "INHERIT", "NONE", affinity);
    }

    private static HomesteadDuel.BattleReport duel(HomesteadDuel.Loadout gear, int count,
                                                   BattleSkillDef skill, int seed, int events) {
        var skills = skill == null ? HomesteadDuel.SkillBook.EMPTY
                : new HomesteadDuel.SkillBook(List.of(new HomesteadDuel.SkillSlot(skill, 1)));
        return HomesteadDuel.duel(group(count), gear, 0, seed, 60_000, 30_000, null,
                new HomesteadDuel.BattlePlan(skills, List.of(), 110, 50), events);
    }

    private static HomesteadDuel.Event first(HomesteadDuel.Loadout gear, int count, BattleSkillDef def, String kind) {
        return duel(gear, count, def, 0, 72).events().stream()
                .filter(e -> e.actor() == 0 && kind.equals(e.kind())).findFirst().orElseThrow();
    }

    @Test void neutralDummiesMeasureAllWeaponStylesAtEqualAttack() {
        var single = new EnumMap<AttackType, Long>(AttackType.class);
        var group = new EnumMap<AttackType, Long>(AttackType.class);
        var critical = new EnumMap<AttackType, Double>(AttackType.class);
        for (var type : values()) {
            var loadout = gear(type);
            assertEquals(HomesteadDuel.derived(loadout, 0).critBp(), loadout.stats().view().get("critBp"));
            long one = 0, three = 0, hits = 0, crits = 0;
            for (int seed = 0; seed < RUNS; seed++) {
                var score = duel(loadout, 1, null, seed, 0).outcome();
                one += score.damage();
                hits += score.hits();
                crits += score.crits();
                three += duel(loadout, 3, null, seed, 0).outcome().damage();
            }
            single.put(type, one / RUNS);
            group.put(type, three / RUNS);
            critical.put(type, (double) crits / hits);
        }
        LoggerFactory.getLogger(getClass()).info("300s × {} seeds, single={} group={} crit={}",
                RUNS, single, group, critical);
        assertTrue(single.get(THRUST) > single.get(SLASH) * 1.3);
        assertTrue(group.get(SLASH) > group.get(THRUST));
        assertTrue(critical.get(CROSSBOW) > critical.get(BOW) + 0.08);
        assertTrue(single.get(FIRE) > single.get(WOOD));
        assertTrue(gear(THROW).stats().speedBp() > gear(CROSSBOW).stats().speedBp());
        assertTrue(gear(CROSSBOW).stats().speedBp() > gear(BOW).stats().speedBp());
        assertTrue(HomesteadDuel.derived(gear(BOW), 0).damage() > HomesteadDuel.derived(gear(CROSSBOW), 0).damage() * 1.7);
    }

    @Test void thrustOpensStronglyThenLosesItsBonusOnAWoundedTarget() {
        var weapon = gear(THRUST);
        var target = new HomesteadDuel.Foe(NEUTRAL, false, List.of(), 10000, 30000, 1000);
        var battle = HomesteadDuel.duel(List.of(target), weapon, 0, 0, 5000, 5000, null,
                HomesteadDuel.BattlePlan.NONE, 72);
        var hits = battle.events().stream()
                .filter(e -> e.actor() == 0 && "BASIC".equals(e.kind()) && e.value() > 0).toList();
        long base = HomesteadDuel.derived(weapon, 0).damage();
        long crit = base + (base + 1) / 2;
        long opening = hits.getFirst().value();
        assertTrue(opening == base + base / 4 || opening == crit + crit / 4);
        assertTrue(hits.getFirst().hits().getFirst().hp() * 10 < target.maxHp() * 7);
        long followup = hits.get(1).value();
        assertTrue(followup == base || followup == crit);
        var sweep = skill("ATTACK", "ALL", null);
        assertEquals(-1500, HomesteadDuel.skillDamageBp(THRUST, weapon.stats(), sweep));
    }

    @Test void splashUsesActualTargetsAndPreservesTheOfflineResult() {
        for (var loadout : List.of(gear(SLASH), gear(BOW, 0, 1200, 0))) {
            var battle = duel(loadout, 4, null, 0, 72);
            assertEquals(battle.outcome(), duel(loadout, 4, null, 0, 0).outcome());
            var hit = first(loadout, 4, null, "BASIC");
            assertEquals(List.of(0, 3, 6), hit.hits().stream().map(HomesteadDuel.Hit::slot).toList());
            assertEquals(hit.value(), hit.hits().stream().mapToLong(HomesteadDuel.Hit::value).sum());
            long base = HomesteadDuel.derived(loadout, 0).damage();
            // 多怪并行会改变掷点序列。无论是否暴击，主目标都使用同一份面板倍率。
            for (long primary : List.of(hit.hits().getFirst().value(), first(loadout, 1, null, "BASIC").value())) {
                assertTrue(primary == base || primary == base + (base + 1) / 2);
            }
            assertTrue(hit.hits().getFirst().value() > hit.hits().getLast().value());
        }
        assertEquals(1, first(gear(BOW, 1200, 1200, 0), 4, null, "BASIC").hits().size());
        assertEquals(1, first(gear(THRUST), 4, null, "BASIC").hits().size());
    }

    @Test void declaredShapeControlsDamageEvenWhenOnlyOneEnemyRemains() {
        for (String shape : List.of("SINGLE", "ALL", "ROW", "COLUMN")) {
            for (String type : List.of("ATTACK", "DOT")) {
                var def = skill(type, shape, null);
                String kind = "ATTACK".equals(type) ? "SKILL" : "DOT";
                boolean single = "SINGLE".equals(shape);
                long base = first(gear(null), 1, def, kind).value();
                long boosted = first(gear(null, single ? 3000 : 0, single ? 0 : 3000, 0), 1, def, kind).value();
                assertEquals(base * 1.3, boosted, 2.0);
                assertEquals(base, first(gear(null, single ? 0 : 3000, single ? 3000 : 0, 0), 1, def, kind).value());
            }
        }
        assertTrue(first(gear(SLASH, 0, 2000, 0), 1, null, "BASIC").value() > first(gear(SLASH), 1, null, "BASIC").value());
        assertTrue(first(gear(THRUST, 2000, 0, 0), 1, null, "BASIC").value() > first(gear(THRUST), 1, null, "BASIC").value());
    }

    @Test void shieldBluntAndElementalStatsAffectTheBattleAndMatchup() {
        var armor = dummy(5000);
        assertEquals(3800, HomesteadDuel.equippedMatchup(armor, gear(BLUNT)).resistBp());
        assertEquals(3500, HomesteadDuel.equippedMatchup(armor, gear(METAL)).resistBp());
        assertEquals(-2000, HomesteadDuel.equippedMatchup(dummy(-2000), gear(METAL)).resistBp());
        long neutral = duel(gear(THRUST), 1, null, 0, 0).outcome().damageTaken();
        for (var type : List.of(BASH, EARTH)) {
            assertTrue(duel(gear(type), 1, null, 0, 0).outcome().damageTaken() < neutral * 0.94);
        }
        assertTrue(first(gear(WOOD), 1, null, "HEAL").value() > 0);
        var cast = skill("ATTACK", "SINGLE", null);
        assertTrue(first(gear(WATER), 1, cast, "BASIC").mp() > first(gear(THRUST), 1, cast, "BASIC").mp());
        var blunt = duel(gear(BLUNT), 1, null, 0, 72);
        assertTrue(blunt.events().stream().anyMatch(e -> e.actor() == 1 && "CONTROL".equals(e.kind())
                && "STUN".equals(e.skill()) && e.value() == 1200));
        assertTrue(blunt.controls().stream().filter(c -> c.actor() == 1).allMatch(c -> c.successes() <= 2));
    }

    @Test void affinityBoostsTheMatchingWeaponWithoutDisablingOtherWeapons() {
        var attack = skill("ATTACK", "SINGLE", FIRE);
        var restore = skill("RESTORE", "SINGLE", WATER);
        assertEquals(1500, HomesteadDuel.skillDamageBp(FIRE, gear(FIRE).stats(), attack));
        assertEquals(0, HomesteadDuel.skillDamageBp(METAL, gear(METAL).stats(), attack));
        assertEquals(11500, HomesteadDuel.restorePowerBp(WATER, restore, 1));
        assertEquals(10000, HomesteadDuel.restorePowerBp(METAL, restore, 1));
        assertTrue(first(gear(METAL), 1, attack, "SKILL").value() > 0);
    }

    @Test void aPositiveBuffAppliesOnceAndOnlyPlayerBenefitsAreExtended() {
        var up = new BattleSkillDef.Effect("ATTACK", 2500, 0, 3000);
        var def = skill("BUFF", "ALL", EARTH, up);
        var stats = gear(EARTH, 0, 0, 9000).stats();
        assertEquals(5000, stats.view().get("buffDurationBp"));
        assertEquals(5175, HomesteadDuel.effectDurationMs(EARTH, stats, def, up));
        assertEquals(4500, HomesteadDuel.effectDurationMs(THRUST, stats, def, up));
        for (String type : List.of("PASSIVE", "DOT", "DEBUFF")) {
            assertEquals(3000, HomesteadDuel.effectDurationMs(EARTH, stats, skill(type, "SINGLE", EARTH, up), up));
        }
        var stun = new BattleSkillDef.Effect("STUN", 1, 0, 3000);
        assertEquals(3000, HomesteadDuel.effectDurationMs(EARTH, stats, def, stun));
        var one = first(gear(THRUST), 1, def, "BASIC");
        var many = first(gear(THRUST), 3, def, "BASIC");
        assertEquals(one.value(), many.value());
        var plain = duel(gear(THRUST), 1, def, 0, 72).events().stream()
                .filter(e -> e.actor() == 0 && "BASIC".equals(e.kind())).toList();
        var extended = duel(gear(THRUST, 0, 0, 5000), 1, def, 0, 72).events().stream()
                .filter(e -> e.actor() == 0 && "BASIC".equals(e.kind())).toList();
        assertEquals(plain.getFirst().value(), extended.getFirst().value());
        assertTrue(extended.get(1).value() > plain.get(1).value());
    }
}
