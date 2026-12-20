package com.ihomy.homestead.core;

import com.ihomy.homestead.content.AttackType;
import com.ihomy.homestead.content.BattleSkillDef;
import com.ihomy.homestead.content.CombatStat;
import com.ihomy.homestead.content.EquipmentDef;
import com.ihomy.homestead.content.HomesteadContent;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class HomesteadCombatClockTest {
    private static final HomesteadContent CONTENT = new HomesteadContent();
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final HomesteadDuel.Loadout GEAR = new HomesteadDuel.Loadout(AttackType.THRUST,
            new EquipmentDef.Attrs(5, 15, 500), HomesteadProfessions.fresh());

    private static HomesteadDuel.SkillSlot slot(String code) {
        return new HomesteadDuel.SkillSlot(CONTENT.battleSkill(code), 1);
    }

    @Test void provisionsUseEachClockIndependentlyAndPassiveRecoverySurvivesTruncatedReplays() {
        var foe = new HomesteadDuel.Foe(CONTENT.action("TAIYI_CLEANSE").battle(), true);
        var plan = new HomesteadDuel.BattlePlan(new HomesteadDuel.SkillBook(
                List.of(slot("EXORCISE_THUNDER"), slot("EXORCISE_FIRE"), slot("COMMON_STRIKE"))),
                List.of(), 200, 100);
        var food = new HomesteadDuel.Provisions(missing -> 3L, (missing, required) -> 4L, 12, 44);
        var battle = HomesteadDuel.duelWithProvisions(List.of(foe), GEAR, 0, 7L,
                100_000, 50_000, food, plan, 72, null, null);
        for (String kind : List.of(HomesteadDuel.EVENT_EAT, HomesteadDuel.EVENT_DRINK)) {
            var events = battle.events().stream().filter(e -> kind.equals(e.kind())).toList();
            assertEquals(2, events.size(), kind);
            assertTrue(events.getLast().atMs() - events.getFirst().atMs() >= 5_000, kind);
        }
        assertEquals(6L, battle.recovery().foodHp());
        assertEquals(8L, battle.recovery().drinkMp());
        assertTrue(battle.recovery().regenHp() > 0);
        assertTrue(battle.recovery().regenMp() > 0, "每秒不足一点的回气需要累计余数");
        assertTrue(battle.events().stream().filter(e -> e.actor() == 0).allMatch(e -> e.hp() <= 100_000 && e.mp() <= 200));
        var offline = HomesteadDuel.duelWithProvisions(List.of(foe), GEAR, 0, 7L,
                100_000, 50_000, food, plan, 0, null, null);
        assertEquals(battle.recovery(), offline.recovery());
        assertEquals(battle.outcome(), offline.outcome());
        assertTrue(offline.events().isEmpty());
    }

    @Test void aDrinkBoostsOnlyThatCastAndSustainedRecoveryReducesTheWindup() {
        var foe = new HomesteadDuel.Foe(CONTENT.action("TAIYI_CLEANSE").battle(), true);
        var skill = (tools.jackson.databind.node.ObjectNode) MAPPER.valueToTree(CONTENT.battleSkill("COMMON_STRIKE"));
        // 2100 ms 比 2000 ms 的出手间隔稍长。饮用后只需 1890 ms，下一轮即可再次施放。
        skill.put("cd_ms", 2100);
        skill.put("mp", 30);
        var slot = new HomesteadDuel.SkillSlot(MAPPER.treeToValue(skill, BattleSkillDef.class), 1);
        var plan = new HomesteadDuel.BattlePlan(new HomesteadDuel.SkillBook(List.of(slot)), List.of(), 200, 100);
        var standard = HomesteadDuel.duel(List.of(foe), GEAR, 0, 7L, 100_000, 100_000,
                null, plan, 72).events().stream().filter(e -> e.actor() == 0 && "CAST".equals(e.kind())).toList();
        var food = new HomesteadDuel.Provisions(null, (missing, required) -> 28L, 0, 44);
        var result = HomesteadDuel.duelWithProvisions(List.of(foe), GEAR, 0, 7L,
                100_000, 100_000, food, plan, 72, null, null);
        var casts = result.events().stream().filter(e -> e.actor() == 0 && "CAST".equals(e.kind())).toList();
        var drink = result.events().stream().filter(e -> HomesteadDuel.EVENT_DRINK.equals(e.kind())).findFirst().orElseThrow();
        assertEquals(slot.code(), drink.skill());
        assertEquals(casts.getFirst().atMs(), drink.atMs());
        assertEquals(28L, drink.value());
        assertEquals(standard.getFirst().value() * 9560 / 10_000, casts.getFirst().value());
        assertTrue(casts.get(1).atMs() < standard.get(1).atMs() - 1500);
        assertTrue(casts.get(2).atMs() - casts.get(1).atMs() > casts.get(1).atMs() - casts.get(0).atMs() + 1500,
                "第二次出手仍在饮用冷却内，不能重复缩短技能冷却时间");
    }

    @Test void preCastManaRescueRequiresEnoughForTheChosenSkill() {
        var foe = new HomesteadDuel.Foe(CONTENT.action("TAIYI_CLEANSE").battle(), true);
        var skill = (tools.jackson.databind.node.ObjectNode) MAPPER.valueToTree(CONTENT.battleSkill("COMMON_STRIKE"));
        skill.put("cd_ms", 0);
        skill.put("mp", 36);
        var slot = new HomesteadDuel.SkillSlot(MAPPER.treeToValue(skill, BattleSkillDef.class), 1);
        var plan = new HomesteadDuel.BattlePlan(new HomesteadDuel.SkillBook(List.of(slot)), List.of(), 36, 100);
        var drink = new HomesteadDuel.Provisions(null,
                (missing, required) -> required <= 18L && missing >= 18L ? 18L : 0L, 0, 0);
        var events = HomesteadDuel.duelWithProvisions(List.of(foe), GEAR, 0, 7L,
                100_000, 100_000, drink, plan, 72, null, null).events();
        var rescue = events.stream().filter(e -> HomesteadDuel.EVENT_DRINK.equals(e.kind())).findFirst().orElseThrow();
        var cast = events.get(events.indexOf(rescue) + 1);
        assertEquals("CAST", cast.kind());
        assertEquals(rescue.atMs(), cast.atMs());
        assertEquals(36L, rescue.mp());
        assertEquals(0L, cast.mp());
    }

    @Test void aFullManaPoolNeverRequestsAnEmergencyDrink() {
        var foe = new HomesteadDuel.Foe(CONTENT.action("HUNT_RABBIT").battle(), false);
        var plan = new HomesteadDuel.BattlePlan(HomesteadDuel.SkillBook.EMPTY, List.of(), 110, 30);
        var food = new HomesteadDuel.Provisions(null, (missing, required) -> fail("满气不能自动消耗饮品"), 0, 44);
        var result = HomesteadDuel.duelWithProvisions(List.of(foe), GEAR, 0, 7L,
                200, 200, food, plan, 72, null, null);
        assertFalse(result.recovery().used());
    }

    @Test void missedSkillsCountAsAttemptsAndOverkillCannotDrainTheNextFoe() {
        var target = CONTENT.action("HUNT_BEAR").battle();
        var foe = new HomesteadDuel.Foe(target,false);
        var gear = new HomesteadDuel.Loadout(AttackType.SLASH, new EquipmentDef.Attrs(20000,45,300),
                HomesteadProfessions.fresh());
        var plan = new HomesteadDuel.BattlePlan(new HomesteadDuel.SkillBook(List.of(slot("COMMON_STRIKE"))),
                List.of(),100,100);
        long missed = 0;
        for (int seed = 0; seed < 32; seed++) {
            var report = HomesteadDuel.duel(List.of(foe,foe),gear,0,seed,1800,1800,missing -> 0,plan,72);
            var attacks = report.events().stream().filter(e -> e.actor() == 0
                    && ("BASIC".equals(e.kind()) || "SKILL".equals(e.kind()))).toList();
            assertEquals(attacks.size(),report.outcome().swings());
            assertEquals(report.outcome().damage(),attacks.stream().mapToLong(HomesteadDuel.Event::value).sum());
            assertTrue(attacks.stream().flatMap(e -> e.hits().stream()).allMatch(hit -> hit.value() <= foe.maxHp()));
            assertTrue(attacks.stream().filter(e -> "SKILL".equals(e.kind())).allMatch(e -> e.hits().size() <= 1));
            missed += attacks.stream().filter(e -> "SKILL".equals(e.kind()) && e.value() == 0).count();
        }
        assertTrue(missed > 0);
    }

    @Test void triggersKeepTheirSlotAcrossSaveAndUseStrictThresholds() {
        var hp = new HomesteadCombatBook.Trigger("SELF_HP_BELOW", 5000);
        var mp = new HomesteadCombatBook.Trigger("SELF_MP_BELOW", 5000);
        assertFalse(hp.holds(50,100,10,100,false,false));
        assertTrue(hp.holds(49,100,10,100,false,false));
        assertFalse(mp.holds(49,100,50,100,false,false));
        assertTrue(mp.holds(49,100,49,100,false,false));
        assertTrue(new HomesteadCombatBook.Trigger("FOE_BOSS", null).holds(1,1,1,1,false,true));
        assertTrue(new HomesteadCombatBook.Trigger("ON_CONTROL", null).holds(1,1,1,1,true,false));
        assertFalse(new HomesteadCombatBook.Trigger("SELF_HP_BELOW", 9999).valid());
        assertFalse(new HomesteadCombatBook.Trigger("unknown", null).valid());
        var book = HomesteadCombatBook.empty();
        book.setBar(List.of("COMMON_HEAL", "COMMON_STRIKE"), List.of(hp));
        book = HomesteadCombatBook.read(book.write(MAPPER), MAPPER);
        assertEquals(hp, book.triggerOf("COMMON_HEAL"));
        assertEquals(HomesteadCombatBook.Trigger.ALWAYS, book.triggerOf("COMMON_STRIKE"));
        var old = HomesteadCombatBook.read("{\"slots\":{\"HUNT\":[\"COMMON_HEAL\"]}}", MAPPER);
        assertEquals(HomesteadCombatBook.Trigger.ALWAYS, old.triggerOf("COMMON_HEAL"));
    }

    @Test void oldBarsMergeInSavedOrderWithEachSkillsFirstTrigger() {
        String old = """
                {"slots":{"HUNT":["HUNT_AIM","COMMON_HEAL"],"WARD":["COMMON_HEAL","WARD_BASH"],"MAGIC":["EXORCISE_TALISMAN"]},
                 "triggers":{"HUNT":[{"kind":"ALWAYS"},{"kind":"SELF_HP_BELOW","value_bp":4500}]},
                 "learned":["COMMON_HEAL","EXORCISE_TALISMAN","WARD_BASH","HUNT_AIM"]}
                """;
        var merged = HomesteadCombatBook.read(old, MAPPER);
        var restored = HomesteadCombatBook.read(merged.write(MAPPER), MAPPER);
        assertEquals(List.of("HUNT_AIM", "COMMON_HEAL", "WARD_BASH", "EXORCISE_TALISMAN"),
                restored.slotsOf(CONTENT, def -> true));
        assertEquals(new HomesteadCombatBook.Trigger("SELF_HP_BELOW", 4500), restored.triggerOf("COMMON_HEAL"));
    }

    @Test void defaultBarOnlyOffersLearnedSkills() {
        var book = HomesteadCombatBook.empty();
        assertEquals(List.of(), book.slotsOf(CONTENT, def -> true), "没学过就没有技能可放");
        book.learn("COMMON_HEAL");
        assertEquals(List.of("COMMON_HEAL"), book.slotsOf(CONTENT, def -> true), "学过的通用技能要进默认栏");
        book.learn("HUNT_AIM");
        assertEquals(List.of("COMMON_HEAL", "HUNT_AIM"), book.slotsOf(CONTENT, def -> true), "默认栏按习得顺序混排");
    }

    @Test void onlyOldBattleSavesAreMigratedWithTheirFormerSkills() {
        var fresh = HomesteadCombatBook.read(null, MAPPER, false);
        fresh.materialize(CONTENT, school -> 13);
        assertTrue(fresh.learnedCodes().isEmpty(), "全新档不能预置任何技能");

        var legacy = HomesteadCombatBook.read(null, MAPPER, true);
        legacy.materialize(CONTENT, school -> 13);
        assertTrue(legacy.learned("HUNT_AIM"), "老档要保留当时能用的技能");
        assertTrue(legacy.learned("HUNT_PIERCE"));
        assertTrue(legacy.learned("WARD_BASH"), "防御技能老档也按等级可用");
    }

    @Test void legacyContentConvertsEachTurnToOneSecond() {
        var tree = MAPPER.valueToTree(CONTENT.battleSkill("WARD_BLIND"));
        var object = (tools.jackson.databind.node.ObjectNode) tree;
        object.remove("cd_ms");
        object.remove("duration_ms");
        object.put("cd_turns",3);
        object.put("turns",6);
        var legacy = MAPPER.treeToValue(object, BattleSkillDef.class);
        assertEquals(3000, legacy.cdMs());
        assertEquals(6000, legacy.durationMs());
    }

    @Test void combatAffixesScaleToAQuarterAndOpenUpOnArmor() {
        boolean armorCombat = false;
        boolean armorLife = false;
        for (int seed = 0; seed < 100; seed++) {
            var weapon = HomesteadLoot.affixes(CONTENT, "LEGENDARY", seed, true);
            var life = HomesteadLoot.affixes(CONTENT, "LEGENDARY", seed, false);
            assertFalse(weapon.isEmpty());
            assertFalse(life.isEmpty());
            // 武器只出战斗词缀;护具两种都可能出
            assertTrue(weapon.stream().allMatch(a -> "COMBAT".equals(a.target())));
            armorCombat |= life.stream().anyMatch(a -> "COMBAT".equals(a.target()));
            armorLife |= life.stream().anyMatch(a -> !"COMBAT".equals(a.target()));
        }
        assertTrue(armorCombat && armorLife, "护具应同时可能滚出战斗与生活词缀");
        var affix = new HomesteadBonus.Affix("LIFESTEAL","COMBAT",800);
        var weapon = new HomesteadBonus.WornGear("STONE_KNIFE", "FINE",0,List.of(affix));
        var shirt = CONTENT.equipment().stream()
                .filter(g -> "BODY".equals(g.slot()) && g.hasStats()).findFirst().orElseThrow();
        var armor = new HomesteadBonus.WornGear(shirt.code(),"FINE",0,List.of(affix));
        int[] both = HomesteadBonus.combatStats(CONTENT, List.of(weapon, armor));
        assertEquals(400, both[CombatStat.LIFESTEAL.ordinal()], "战斗词缀按 25% 折算(800 → 200/件)");
        // 上限在读取时统一夹:吸血 3000、穿透 6000、暴击 7500、命中 9900
        int[] raw = CombatStat.zeros();
        raw[CombatStat.LIFESTEAL.ordinal()] = 6000;
        raw[CombatStat.PIERCE.ordinal()] = 9000;
        raw[CombatStat.CRIT.ordinal()] = 9000;
        raw[CombatStat.ACCURACY.ordinal()] = 15000;
        var capped = new HomesteadDuel.Loadout(GEAR.weapon(), raw, GEAR.professions());
        assertEquals(3000,capped.stats().lifeStealBp());
        assertEquals(6000,capped.stats().pierceBp());
        assertEquals(7500,capped.stats().critBp());
        assertEquals(9900,HomesteadDuel.derived(capped,0).hitBp());
    }

    @Test void interruptsCancelCastsAndStunFreezesTheActionAndItsCooldown() {
        var foe = CONTENT.action("TAIYI_CLEANSE").battle();
        var stun = new HomesteadDuel.SkillSlot(CONTENT.monsterSkills().stream()
                .filter(s -> "MON_STUN".equals(s.code())).findFirst().orElseThrow(),1);
        var plan = new HomesteadDuel.BattlePlan(new HomesteadDuel.SkillBook(List.of(slot("EXORCISE_PURGE"))),
                List.of(stun),300,300);
        boolean interrupted = false;
        for (int seed = 0; seed < 64; seed++) {
            var report = HomesteadDuel.duel(foe, 1, GEAR, 0, seed, 100000,100000,false, missing -> 0, plan, 72);
            var events = report.events();
            var controls = events.stream().filter(e -> e.actor() == 0 && "CONTROL".equals(e.kind())).toList();
            assertTrue(controls.size() <= 2);
            assertTrue(controls.stream().mapToLong(HomesteadDuel.Event::value).sum() <= 30000);
            for (var control : controls) {
                assertTrue(events.stream().noneMatch(e -> e.actor() == 0 && e.atMs() > control.atMs()
                        && e.atMs() < control.atMs() + control.value() && Set.of("CAST","BASIC","SKILL").contains(e.kind())));
            }
            for (int i = 1; i < events.size(); i++) {
                var event = events.get(i);
                assertTrue(event.atMs() >= events.get(i-1).atMs());
                if (event.actor() == 0 && "INTERRUPT".equals(event.kind())) {
                    interrupted = true;
                    var start = events.subList(0, i).stream().filter(e -> e.actor() == 0 && "CAST".equals(e.kind()))
                            .reduce((first,last) -> last).orElseThrow();
                    assertEquals(Math.min(300, start.mp() + (event.atMs()/1000 - start.atMs()/1000) * HomesteadDuel.MP_REGEN),
                            event.mp(), "An interrupted cast does not refund its mana");
                    var following = events.subList(i + 1, events.size()).stream()
                            .filter(e -> e.actor() == 0 && e.skill() != null && e.skill().equals(event.skill())).findFirst();
                    if (following.isPresent()) {
                        assertEquals("CAST", following.get().kind());
                        assertTrue(following.get().atMs() >= event.atMs() + 2500 + CONTENT.battleSkill(event.skill()).cdMs());
                    }
                }
            }
        }
        assertTrue(interrupted);
    }

    @Test void equalSpeedActionsShareATimestampAndThePlayerGoesFirst() {
        var target = CONTENT.monsters().stream().map(a -> a.battle()).filter(b -> b.power() > 100
                && b.move() == AttackType.THRUST).findFirst().orElseThrow();
        var gear = new HomesteadDuel.Loadout(AttackType.THRUST,EquipmentDef.Attrs.ZERO,
                HomesteadProfessions.migrate(1,AttackType.THRUST));
        var result = HomesteadDuel.duel(target,1,gear,0,0,2000,2000,false,miss -> 0,
                HomesteadDuel.BattlePlan.NONE,72);
        assertEquals(0,result.events().get(0).actor());
        assertEquals(1,result.events().get(1).actor());
        assertEquals(result.events().get(0).atMs(), result.events().get(1).atMs());
    }

    @Test void silenceAllowsBasicAttacksAndAConditionalCleanse() {
        var target = CONTENT.action("TAIYI_CLEANSE").battle();
        var silence = new HomesteadDuel.SkillSlot(CONTENT.monsterSkills().stream()
                .filter(s -> "MON_SILENCE".equals(s.code())).findFirst().orElseThrow(),1);
        var cleanse = new HomesteadDuel.SkillSlot(CONTENT.battleSkill("COMMON_CLEANSE"),1,
                new HomesteadCombatBook.Trigger("ON_CONTROL",null));
        for (boolean equipCleanse : List.of(false,true)) {
            int basicWhileSilent = 0, cleansed = 0;
            var skills = equipCleanse ? List.of(cleanse,slot("COMMON_STRIKE")) : List.of(slot("COMMON_STRIKE"));
            var plan = new HomesteadDuel.BattlePlan(new HomesteadDuel.SkillBook(skills),List.of(silence),150,150);
            for (int seed = 0; seed < 16; seed++) {
                var report = HomesteadDuel.duel(target,1,GEAR,0,seed,10000,10000,false,missing -> 0,plan,72);
                long silentUntil = 0;
                for (var event : report.events()) {
                    if (event.actor() != 0) continue;
                    if ("CONTROL".equals(event.kind()) && "SILENCE".equals(event.skill()))
                        silentUntil = Math.max(silentUntil, event.atMs() + event.value());
                    if (event.atMs() >= silentUntil) continue;
                    if ("CAST".equals(event.kind())) assertEquals("COMMON_CLEANSE", event.skill());
                    if ("BASIC".equals(event.kind())) basicWhileSilent++;
                    if ("BUFF".equals(event.kind()) && "COMMON_CLEANSE".equals(event.skill())) {
                        cleansed++;
                        silentUntil = 0;
                    }
                }
            }
            if (equipCleanse) assertTrue(cleansed > 0);
            else assertTrue(basicWhileSilent > 0);
        }
    }

    private static final class Sample {
        int wins, millis, timedOut, casts, interrupts, controls, resisted, immune, frozenMs;
        int immuneBattles, recoveredBattles;
        long hp, damage, taken, healed, firstSwing;
        void add(HomesteadDuel.BattleReport report, long initialHp) {
            var result = report.outcome();
            if (result.won()) wins++;
            if (result.durationMs() == HomesteadDuel.MAX_TIME_MS) timedOut++;
            else healed += result.hp() + result.damageTaken() - initialHp;
            millis += result.durationMs();
            hp += result.hp();
            damage += result.damage();
            taken += result.damageTaken();
            casts += report.casts().getOrDefault("COMMON_HEAL",0);
            firstSwing += report.events().stream().filter(e -> e.actor() == 0 && "BASIC".equals(e.kind()))
                    .findFirst().map(HomesteadDuel.Event::value).orElse(0L);
            var foe = report.controls().get(1);
            controls += foe.successes();
            resisted += foe.resisted();
            immune += foe.immune();
            interrupts += foe.interrupted();
            frozenMs += foe.frozenMs();
            if (foe.immune() > 0) {
                immuneBattles++;
                var lastStun = report.events().stream().filter(e -> e.actor() == 1 && "CONTROL".equals(e.kind()))
                        .skip(1).findFirst();
                if (lastStun.isPresent()) {
                    long end = lastStun.get().atMs() + lastStun.get().value();
                    boolean acted = report.events().stream().anyMatch(e -> e.actor() == 1 && e.atMs() >= end
                            && ("BASIC".equals(e.kind()) || "CAST".equals(e.kind())));
                    if (acted) recoveredBattles++;
                }
            }
            assertTrue(foe.successes() <= 2 && foe.frozenMs() <= foe.controlledMs() && foe.controlledMs() <= 30000);
        }
    }

    private Sample compare(String label, String code, HomesteadDuel.Loadout gear, HomesteadDuel.SkillSlot... slots) {
        var enemy = CONTENT.action(code).battle();
        var enemySkills = CONTENT.monsterBattleSkills(enemy.kind(),enemy.move().group).stream()
                .map(def -> new HomesteadDuel.SkillSlot(def,1)).toList();
        var plan = new HomesteadDuel.BattlePlan(new HomesteadDuel.SkillBook(List.of(slots)),enemySkills,140,140);
        var sample = new Sample();
        for (int seed = 0; seed < 64; seed++) {
            var report = HomesteadDuel.duel(enemy,1,gear,0,seed,1800,1200,false,missing -> 0,plan,72);
            sample.add(report,1200);
        }
        org.slf4j.LoggerFactory.getLogger(getClass()).info(
                "[balance] {} opponent={} n=64 wins={} meanMs={} meanHp={} meanDamage={} meanTaken={} "
                        + "healCasts={} netHealed={} control/resist/immune={}/{}/{} interrupts={} meanFreezeMs={} "
                        + "actedAfterImmunity={}/{} timedOut={}",
                label, code, sample.wins, sample.millis / 64, sample.hp / 64, sample.damage / 64, sample.taken / 64,
                sample.casts, sample.healed, sample.controls, sample.resisted, sample.immune, sample.interrupts,
                sample.frozenMs / 64, sample.recoveredBattles, sample.immuneBattles, sample.timedOut);
        return sample;
    }

    @Test void pairedSeedsCompareThresholdsControlImmunityAndWeaponTraits() {
        var gear = new HomesteadDuel.Loadout(AttackType.SLASH, new EquipmentDef.Attrs(80,45,300),
                HomesteadProfessions.fresh());
        var base = compare("base","HUNT_BEAR",gear);
        int[] drainStats = new EquipmentDef.Attrs(80,45,300).toStats();
        drainStats[CombatStat.LIFESTEAL.ordinal()] = 3000;
        var drain = compare("life-steal cap","HUNT_BEAR",
                new HomesteadDuel.Loadout(gear.weapon(), drainStats, gear.professions()));
        int[] pierceStats = new EquipmentDef.Attrs(80,45,300).toStats();
        pierceStats[CombatStat.PIERCE.ordinal()] = 8000;
        var pierce = compare("pierce cap","HUNT_BEAR",
                new HomesteadDuel.Loadout(gear.weapon(), pierceStats, gear.professions()));
        assertTrue(drain.healed > base.healed);
        assertTrue(pierce.firstSwing > base.firstSwing);

        var healAlways = compare("heal always", "TAIYI_CLEANSE", GEAR, slot("COMMON_HEAL"),slot("COMMON_STRIKE"));
        var healBelow = compare("heal below 50%", "TAIYI_CLEANSE",GEAR,
                new HomesteadDuel.SkillSlot(CONTENT.battleSkill("COMMON_HEAL"),1,
                        new HomesteadCombatBook.Trigger("SELF_HP_BELOW",5000)),slot("COMMON_STRIKE"));
        assertTrue(healBelow.casts < healAlways.casts);
        var noControl = compare("no control","TAIYI_CLEANSE",GEAR,slot("COMMON_STRIKE"));
        var control = compare("stun first","TAIYI_CLEANSE",GEAR,slot("EXORCISE_STUN"),slot("COMMON_STRIKE"));
        assertEquals(0,noControl.frozenMs);
        assertTrue(control.frozenMs > 0 && control.immune > 0 && control.resisted > 0);
        assertTrue(control.controls <= 2 * 64);
        assertTrue(control.recoveredBattles > 0);
    }

    @Test void allFortyFiveMonstersResolveAtEveryDifficultyWithinFiveMinutes() {
        var durations = new ArrayList<Integer>();
        var controlTimes = new ArrayList<Integer>();
        var seen = new HashSet<String>();
        int controls = 0;
        var skills = new HomesteadDuel.SkillBook(List.of(slot("EXORCISE_STUN"),slot("COMMON_STRIKE")));
        for (var region : HomesteadDungeon.all()) {
            var targets = new ArrayList<>(region.monsters());
            targets.add(region.boss());
            for (String code : targets) {
                seen.add(code);
                var monster = CONTENT.action(code).battle();
                var enemySkills = CONTENT.monsterBattleSkills(monster.kind(),monster.move().group).stream()
                        .map(s -> new HomesteadDuel.SkillSlot(s,1)).toList();
                for (var difficulty : CONTENT.difficulties()) {
                    var foe = new HomesteadDuel.Foe(monster, code.equals(region.boss()), enemySkills,10000,
                            difficulty.hpBp(),difficulty.atkBp());
                    boolean inflictedDamage = false;
                    for (int seed = 0; seed < 8; seed++) {
                        var report = HomesteadDuel.duel(List.of(foe), GEAR, 0, seed, 3000,3000,missing -> 0,
                                new HomesteadDuel.BattlePlan(skills,List.of(),100,100),72);
                        int duration = report.outcome().durationMs();
                        assertTrue(duration > 0 && duration <= HomesteadDuel.MAX_TIME_MS);
                        inflictedDamage |= report.outcome().damage() > 0;
                        durations.add(duration);
                        var status = report.controls().get(1);
                        controlTimes.add(status.controlledMs());
                        assertTrue(status.successes() <= 2 && status.controlledMs() <= 30000);
                        var count = report.events().stream().filter(e -> e.actor() == 1 && "CONTROL".equals(e.kind())).count();
                        assertTrue(count <= 2);
                        controls += (int) count;
                    }
                    assertTrue(inflictedDamage, code + " " + difficulty.code());
                }
            }
        }
        assertEquals(45, seen.size());
        durations.sort(Integer::compareTo);
        controlTimes.sort(Integer::compareTo);
        long timeouts = durations.stream().filter(ms -> ms == HomesteadDuel.MAX_TIME_MS).count();
        org.slf4j.LoggerFactory.getLogger(getClass()).info("[balance] timeline battles={} min={} median={} max={} "
                        + "timedOut={} controls={} targetControlMs p50={} p95={} max={}", durations.size(),
                durations.getFirst(), durations.get(durations.size()/2), durations.getLast(), timeouts, controls,
                controlTimes.get(controlTimes.size()/2), controlTimes.get(controlTimes.size()*95/100), controlTimes.getLast());
    }
}
