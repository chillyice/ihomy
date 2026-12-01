package com.ihomy.homestead.core;

import com.ihomy.homestead.HomesteadConst;
import com.ihomy.homestead.content.*;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class HomesteadDungeonTest {
    private final HomesteadContent content = new HomesteadContent();

    @Test void tenWavesOfTwoToFiveMonstersWithTheRegionBossAloneLast() {
        var targets = new HashSet<String>();
        for (var region : HomesteadDungeon.all()) {
            var order = HomesteadDungeon.waves(region, 926L);
            assertEquals(order, HomesteadDungeon.waves(region, 926L));
            assertEquals(10, order.size());
            for (int wave = 0; wave < 9; wave++) {
                var group = order.get(wave);
                assertTrue(group.size() >= 2 && group.size() <= 5, region.code() + " wave " + wave);
                assertTrue(group.stream().allMatch(region::contains), region.code() + " " + group);
                assertFalse(group.contains(region.boss()), region.code() + " wave " + wave);
                if (group.size() <= region.monsters().size())
                    assertEquals(group.size(), new HashSet<>(group).size(), "同一波不重复: " + group);
            }
            assertEquals(List.of(region.boss()), order.getLast(), "第十波首领独自压阵");
            order.forEach(targets::addAll);
            assertNotNull(content.item(region.skill()+"_SHARD_"+region.tier()));
        }
        assertEquals(45, targets.size());
        for (String target : targets) assertNotNull(content.action(target).battle());
    }

    @Test void deepDungeonsAreTheSameMapsWithAHigherBarAndBetterPay() {
        assertEquals(HomesteadDungeon.all().size(), HomesteadDungeon.deep().size());
        for (int i = 0; i < HomesteadDungeon.all().size(); i++) {
            var base = HomesteadDungeon.all().get(i);
            var deep = HomesteadDungeon.deep().get(i);
            assertEquals(base.code() + "_DEEP", deep.code());
            assertTrue(deep.deep());
            assertTrue(deep.level() > base.level(), deep.code() + " 等级门槛更高");
            assertTrue(deep.toughBp() > base.toughBp(), deep.code() + " 怪更硬");
            assertEquals(base.entryFee() * 3, deep.entryFee(), deep.code() + " 门票三倍");
            assertEquals(base.monsters(), deep.monsters());
            assertEquals(base.boss(), deep.boss());
            assertSame(deep, HomesteadDungeon.get(deep.code()));
            assertEquals(10, HomesteadDungeon.waves(deep, 926L).size());
        }
    }

    @Test void gearCraftLadderGoesOneThreeFiveSevenNineWhileDropPoolsKeepTheOldBands() {
        assertEquals(1, HomesteadTier.equipmentBand(1));
        assertEquals(3, HomesteadTier.equipmentBand(13));
        assertEquals(5, HomesteadTier.equipmentBand(37));
        assertEquals(7, HomesteadTier.equipmentBand(75));
        assertEquals(9, HomesteadTier.equipmentBand(100));
        // 掉落池仍按旧三档(1/4/7)归组:入口区域不能因为工艺台阶改名就掉不出装备
        assertEquals(4, HomesteadTier.dropBand(37));
        assertEquals(7, HomesteadTier.dropBand(75));
        for (var region : HomesteadDungeon.all()) {
            assertFalse(HomesteadDungeon.equipmentPool(content, region).isEmpty(), region.code());
        }
    }

    @Test void speedRatioEightToFivePersistsAcrossRepeatedSimultaneousTurns() {
        var timeline = new HomesteadDuel.Timeline(16000,10000);
        for (int cycle=0; cycle<100; cycle++) {
            int playerTurns=0;
            for (int i=0;i<13;i++) if (timeline.nextIsPlayer()) playerTurns++;
            assertEquals(8,playerTurns);
        }
    }

    @Test void healingIsBoundedAndRevivalUsesTheOriginalTimestamp() {
        var recovery = new HomesteadVitals(0,1000,81000);
        assertEquals(recovery,recovery.rest(200,80000));
        assertEquals(new HomesteadVitals(100,81000,0),recovery.rest(200,81000));
        assertEquals(recovery.rest(200,201500),recovery.rest(200,120000).rest(200,201500));
        var battle = content.action("FIGHT_WOLF").battle();
        var loadout = HomesteadDuel.Loadout.UNARMED;
        for (int seed=0;seed<100;seed++) {
            var result=HomesteadDuel.fight(battle,20,loadout,0,seed,280,170,false,missing -> missing>=50 ? 50 : 0);
            assertTrue(result.meals()<=2);
            assertTrue(result.hp()<=280);
        }
    }

    @Test void hitChanceAndCriticalChanceFollowTheDeclaredProfileAcrossTenThousandEncounters() {
        var target=content.action("HUNT_BEAR").battle();
        for (var attrs : List.of(EquipmentDef.Attrs.ZERO, new EquipmentDef.Attrs(64, 48, 125))) {
            var gear = new HomesteadDuel.Loadout(AttackType.BOW, attrs, HomesteadProfessions.migrate(37, AttackType.BOW));
            long shots = 0, hits = 0, crits = 0;
            for (int seed = 0; seed < 10000; seed++) {
                var result = HomesteadDuel.fight(target, 37, gear, 0, seed, 416, 416, false, missing -> 0);
                shots += result.swings(); hits += result.hits(); crits += result.crits();
            }
            assertEquals(HomesteadDuel.equippedMatchup(target, gear).hitBp() / 10000.0, (double) hits / shots, 0.01);
            int hit = HomesteadDuel.equippedMatchup(target, gear).hitBp();
            assertEquals(Math.min(7500, gear.stats().critBp() + hit * 3 / 10) / 10000.0, (double) crits / hits, 0.01);
        }
    }

    @Test void armorOffenseAndRefinementFeedTheSameCombatRatingsAsThePanel() {
        var base = HomesteadDuel.Loadout.UNARMED.stats();
        assertEquals(500, base.critBp());
        assertEquals(800, base.evadeBp());
        assertEquals(0, base.magicResistBp());
        assertEquals(0, base.physicalResistBp());
        var enhanced = new HomesteadDuel.Loadout(null, new EquipmentDef.Attrs(64, 48, 125)).stats();
        assertTrue(enhanced.speedBp() > base.speedBp());
        assertTrue(enhanced.critBp() > base.critBp());
        assertTrue(enhanced.hitBonusBp() > base.hitBonusBp());
        assertTrue(enhanced.evadeBp() > base.evadeBp());
        assertTrue(enhanced.magicResistBp() > 0 && enhanced.physicalResistBp() > 0);
        assertEquals(48 * 10000 / (100 + 48), enhanced.physicalResistBp());
        assertEquals(enhanced.physicalResistBp(), enhanced.magicResistBp());
        for (var region : HomesteadDungeon.all()) {
            var monsters = new ArrayList<>(region.monsters());
            monsters.add(region.boss());
            for (String code : monsters) {
                var monster = content.action(code).battle();
                for (var group : AttackType.Group.values()) {
                    var types = Arrays.stream(AttackType.values()).filter(type -> type.group == group).toList();
                    assertTrue(types.stream().map(type -> monster.defenses().get(type).dodgeBp()).distinct().count() > 1, code);
                    assertTrue(types.stream().map(type -> monster.defenses().get(type).resistBp()).distinct().count() > 1, code);
                    for (var type : types) {
                        var profile = HomesteadDuel.matchup(monster, type);
                        assertEquals(monster.defenses().get(type).dodgeBp(), profile.dodgeBp());
                        assertEquals(monster.defenses().get(type).resistBp(), profile.resistBp());
                    }
                }
            }
        }
    }

    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(HomesteadDungeonTest.class);
    private static final int RUNS = 64;

    @Test void professionMigrationAndTrainingBalance() {
        for (int level : List.of(1, 50, 100, 150)) {
            var training = HomesteadProfessions.migrate(level, AttackType.THRUST);
            var view = HomesteadDuel.derived(new HomesteadDuel.Loadout(AttackType.THRUST, EquipmentDef.Attrs.ZERO, training), 0);
            LOG.info("[balance] migration L{}: HP {} -> {}, MP {} -> {}, attack {} -> {}", level,
                    120 + 8 * level, view.maxHp(), 60 + 2 * level, view.maxMp(), 6 + 6 * level / 10, view.damage());
            assertEquals(120 + 8 * level, view.maxHp());
            assertEquals(6 + 6 * level / 10, view.damage());
            if (level == 150) assertEquals(360, view.maxMp());
        }
        long xp = 0;
        for (int level = 1; level < 150; level++) xp += content.xpForNextLevel(level);
        var training = HomesteadProfessions.fresh();
        long reward = content.action("HUNT_RABBIT").xp();
        for (long earned = 0; earned < xp; earned += reward) training.grant(reward, true, AttackType.BOW, content);
        for (String code : HomesteadProfessions.CODES) {
            int value = training.levelOf(code);
            LOG.info("[balance] HUNT_RABBIT L1-150 {} = {}", code, value);
            switch (code) {
                case "RANGED" -> assertTrue(value >= 60 && value <= 80, code + " " + value);
                case "MELEE", "MAGIC" -> assertTrue(value >= 20 && value <= 40, code + " " + value);
                default -> assertTrue(value >= 30 && value <= 60, code + " " + value);
            }
        }
    }

    private record RunScore(int clears, long score) {}

    private record Sample(HomesteadDuel.Loadout gear, int power) {}

    private Sample regionGear(HomesteadDungeon.Region region, AttackType weapon, int enhancement) {
        int level = region.level() + 24;
        var strongest = new TreeMap<String, EquipmentDef>();
        for (var item : content.equipment()) {
            if (item.requireLevel() > level || item.attackType() != null && item.attackType() != weapon) continue;
            if (!HomesteadConst.GEAR_FAMILIES.contains(item.slot())) continue;
            strongest.merge(item.slot(), item, (a, b) -> a.power() >= b.power() ? a : b);
        }
        var worn = strongest.values().stream().map(item -> HomesteadBonus.WornGear.plain(item.code(), enhancement)).toList();
        return new Sample(new HomesteadDuel.Loadout(weapon, HomesteadBonus.attrsOf(content, worn),
                HomesteadProfessions.migrate(level, weapon)), HomesteadBonus.powerOf(content, worn));
    }

    private RunScore simulate(HomesteadDungeon.Region region, HomesteadDuel.Loadout equipment) {
        long max = HomesteadDuel.maxHp(equipment);
        var skills = new HomesteadDuel.SkillBook(List.of(
                new HomesteadDuel.SkillSlot(content.battleSkill("COMMON_HEAL"), 5),
                new HomesteadDuel.SkillSlot(content.battleSkill("COMMON_STRIKE"), 5)));
        long portion = max * content.item("FIELD_RATION").buff().bp() / 10000;
        int clears = 0;
        long score = 0;
        for (int seed = 0; seed < RUNS; seed++) {
            long hp = max;
            int wave = 0;
            for (List<String> group : HomesteadDungeon.waves(region, seed)) {
                int scale = 30000 / (group.size() + 1);
                var foes = new ArrayList<HomesteadDuel.Foe>();
                int power = 0;
                for (String code : group) {
                    var monster = content.action(code).battle();
                    var slots = content.monsterBattleSkills(monster.kind(), monster.move().group).stream()
                            .map(def -> new HomesteadDuel.SkillSlot(def, 1)).toList();
                    foes.add(new HomesteadDuel.Foe(monster, wave == 9, slots, scale, region.toughBp()));
                    power = Math.max(power, monster.power());
                }
                var plan = new HomesteadDuel.BattlePlan(skills, List.of(),
                        HomesteadDuel.playerMpMax(equipment), HomesteadDuel.enemyMpMax(power));
                var outcome = HomesteadDuel.duel(foes, equipment, 0, HomesteadEngine.mix64(seed + wave),
                        max, hp, missing -> missing >= portion ? portion : 0, plan, 0).outcome();
                hp = outcome.hp();
                if (!outcome.won()) break;
                wave++;
            }
            if (wave == 10) clears++;
            score += wave * 10000L + hp * 10000L / max;
        }
        return new RunScore(clears, score);
    }

    @Test void compareAllElevenEqualTierLoadoutsAcrossNineRoutes() {
        var leaders = EnumSet.noneOf(AttackType.Group.class);
        LOG.info("[balance] Ten waves, {} seeds, field rations, Mend and Power Strike L5, common +3 equipment", RUNS);
        List<String> impassable = new ArrayList<>();
        for (var region : HomesteadDungeon.all()) {
            var groupBest = new EnumMap<AttackType.Group, RunScore>(AttackType.Group.class);
            for (var type : AttackType.values()) {
                var score = simulate(region, regionGear(region, type, 3).gear());
                groupBest.merge(type.group, score, (a, b) -> a.score() >= b.score() ? a : b);
            }
            var best = Collections.max(groupBest.entrySet(), Comparator.comparingLong(entry -> entry.getValue().score()));
            LOG.info("[balance] {} MELEE {}/{} RANGED {}/{} MAGIC {}/{} best {}", region.code(),
                    groupBest.get(AttackType.Group.MELEE).clears(), RUNS, groupBest.get(AttackType.Group.RANGED).clears(), RUNS,
                    groupBest.get(AttackType.Group.MAGIC).clears(), RUNS, best.getKey());
            if (groupBest.values().stream().noneMatch(score -> score.clears() > 0)) impassable.add(region.code());
            leaders.add(best.getKey());
        }
        assertTrue(impassable.isEmpty(), impassable.toString());
        assertTrue(leaders.size() > 1, leaders.toString());
    }

    @Test void monsterMatchupsAcrossSchools() {
        Set<String> seen = new HashSet<>();
        LOG.info("[balance] Solo basic attacks vs monster skills. Per school: +3 hit (bp), non-critical damage; "
                + "lowest sampled gear power winning at least half the seeds among common +0/+3/+6.");
        for (var region : HomesteadDungeon.all()) {
            var targets = new ArrayList<>(region.monsters());
            targets.add(region.boss());
            for (String code : targets) {
                var monster = content.action(code).battle();
                var enemySkills = content.monsterBattleSkills(monster.kind(), monster.move().group).stream()
                        .map(def -> new HomesteadDuel.SkillSlot(def, 1)).toList();
                var rows = new ArrayList<String>();
                for (var group : AttackType.Group.values()) {
                    var hit = new IntSummaryStatistics();
                    var damage = new LongSummaryStatistics();
                    int viablePower = Integer.MAX_VALUE;
                    for (var type : AttackType.values()) {
                        if (type.group != group) continue;
                        for (int enhancement : List.of(0, 3, 6)) {
                            var sample = regionGear(region, type, enhancement);
                            var gear = sample.gear();
                            if (enhancement == 3) {
                                var matchup = HomesteadDuel.equippedMatchup(monster, gear);
                                hit.accept(matchup.hitBp());
                                long base = HomesteadDuel.derived(gear, 0).damage();
                                damage.accept(Math.max(1, base * (10000 - matchup.resistBp()) / 10000));
                            }
                            if (sample.power() >= viablePower) continue;
                            int wins = 0;
                            long hp = HomesteadDuel.maxHp(gear);
                            var plan = new HomesteadDuel.BattlePlan(HomesteadDuel.SkillBook.EMPTY, enemySkills,
                                    HomesteadDuel.playerMpMax(gear), HomesteadDuel.enemyMpMax(monster.power()));
                            for (int seed = 0; seed < RUNS; seed++) {
                                var battle = HomesteadDuel.duel(List.of(new HomesteadDuel.Foe(monster, false)), gear, 0,
                                        HomesteadEngine.mix64(seed), hp, hp, missing -> 0, plan, 0);
                                if (battle.outcome().won()) wins++;
                            }
                            if (wins * 2 >= RUNS) viablePower = sample.power();
                        }
                    }
                    rows.add(group + " hit=" + hit.getMin() + "-" + hit.getMax() + " dmg=" + damage.getMin()
                            + "-" + damage.getMax() + " power=" + (viablePower == Integer.MAX_VALUE ? "none" : viablePower));
                }
                LOG.info("[balance] {} {}", code, String.join(" | ", rows));
                seen.add(code);
            }
        }
        assertEquals(45, seen.size());
    }
}
