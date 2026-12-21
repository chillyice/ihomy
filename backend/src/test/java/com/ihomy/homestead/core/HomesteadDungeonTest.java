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
            assertNotNull(content.item(region.shard()), "地图碎片:" + region.code());
        }
        assertEquals(45, targets.size());
        for (String target : targets) assertNotNull(content.action(target).battle());
    }

    @Test void everyMapRaisesCombatPowerAndHealthAtAllFourPositionsAndTheBoss() {
        var regions = HomesteadDungeon.all();
        assertEquals(9, regions.size());
        int[] previous = new int[5];
        long[] previousHp = new long[5];
        for (var region : regions) {
            var codes = new ArrayList<>(region.monsters());
            assertEquals(4, codes.size());
            codes.add(region.boss());
            int last = 0;
            for (int i = 0; i < codes.size(); i++) {
                String code = codes.get(i);
                var monster = content.monster(code).battle();
                long hp = HomesteadDuel.enemyMax(monster, region.boss().equals(code));
                assertTrue(monster.power() > last, code + " 应强于本图前一只怪");
                assertTrue(monster.power() > previous[i], code + " 应强于前一图同位置的怪");
                assertTrue(hp > previousHp[i], code + " 实战生命也要逐图提升");
                last = previous[i] = monster.power();
                previousHp[i] = hp;
            }
        }
    }

    @Test void deepDungeonsAreTheSameMapsWithAHigherBarAndBetterPay() {
        assertEquals(HomesteadDungeon.all().size(), HomesteadDungeon.deep().size());
        for (int i = 0; i < HomesteadDungeon.all().size(); i++) {
            var base = HomesteadDungeon.all().get(i);
            var deep = HomesteadDungeon.deep().get(i);
            assertEquals(base.code() + "_DEEP", deep.code());
            assertTrue(deep.deep());
            assertEquals(i + 1, base.rank());
            assertEquals(base.rank(), deep.rank());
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
        int window = 10000;
        assertEquals(8, window / HomesteadDuel.interval(16000));
        assertEquals(5, window / HomesteadDuel.interval(10000));
    }

    @Test void healingIsBoundedAndRevivalRestoresFullHp() {
        var recovery = new HomesteadVitals(0,1000,81000);
        assertEquals(recovery,recovery.rest(200,80000));
        assertEquals(new HomesteadVitals(200,81000,0),recovery.rest(200,81000), "复活即回满血");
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
        assertEquals(base.speedBp(), enhanced.speedBp(), "旧三维兼容层不带攻速");
        // 新属性直接组数组:装备给攻速/命中/暴击/闪避才算真正进面板
        int[] stats = CombatStat.zeros();
        stats[CombatStat.ATK.ordinal()] = 64;
        stats[CombatStat.DEF.ordinal()] = 48;
        stats[CombatStat.HP.ordinal()] = 125;
        stats[CombatStat.ACCURACY.ordinal()] = 600;
        stats[CombatStat.CRIT.ordinal()] = 500;
        stats[CombatStat.ATK_SPEED.ordinal()] = 700;
        stats[CombatStat.DODGE_MELEE.ordinal()] = 800;
        enhanced = new HomesteadDuel.Loadout(null, stats, null).stats();
        assertTrue(enhanced.speedBp() > base.speedBp());
        assertTrue(enhanced.critBp() > base.critBp());
        assertTrue(enhanced.hitBonusBp() > base.hitBonusBp());
        assertTrue(enhanced.dodgeBp(AttackType.Group.MELEE) > base.dodgeBp(AttackType.Group.MELEE));
        assertTrue(enhanced.magicResistBp() > 0 && enhanced.physicalResistBp() > 0);
        assertEquals(48 * 10000 / (400 + 48), enhanced.physicalResistBp());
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
            assertEquals(100L + 10L * training.levelOf("VITALITY"), view.maxHp());
            assertEquals(100L + 10L * training.levelOf("SPIRIT"), view.maxMp());
            assertEquals(6 + 6 * level / 10, view.damage());
            if (level == 150) assertEquals(360, view.maxMp());
        }
        long xp = 0;
        for (int level = 1; level < 150; level++) xp += content.xpForNextLevel(level);
        var training = HomesteadProfessions.fresh();
        long reward = content.action("HUNT_RABBIT").xp();
        for (long earned = 0; earned < xp; earned += reward) training.grant(reward, true, AttackType.BOW, content);
        // 采集曲线总量按 40% 折算训练经验:本系占一半，未使用的攻击系保持初始等级
        for (String code : HomesteadProfessions.CODES) {
            int value = training.levelOf(code);
            LOG.info("[balance] HUNT_RABBIT L1-150 {} = {}", code, value);
            switch (code) {
                case "RANGED" -> assertTrue(value >= 90 && value <= 110, code + " " + value);
                case "ATTACK" -> assertTrue(value >= 85 && value <= 95, code + " " + value);
                case "MELEE", "MAGIC" -> assertEquals(1, value, code);
                default -> assertTrue(value >= 78 && value <= 88, code + " " + value);
            }
        }
    }

    private record RunScore(int clears, long score, long wavesCleared, long xp, long coins, long durationMs) {
        double perHour(long amount) { return amount * 3_600_000.0 / durationMs; }
    }

    private record Sample(HomesteadDuel.Loadout gear, int power, List<HomesteadBonus.WornGear> worn) {}

    private Sample regionGear(HomesteadDungeon.Region region, AttackType weapon, int enhancement) {
        int level = content.action(region.monsters().getFirst()).level() + 24;
        return gearAtLevel(weapon, enhancement, level);
    }

    private Sample gearAtLevel(AttackType weapon, int enhancement, int level) {
        return gearAtLevel(weapon, enhancement, level, level, false);
    }

    private Sample gearAtLevel(AttackType weapon, int enhancement, int level, int trainingLevel, boolean allSlots) {
        var strongest = new TreeMap<String, EquipmentDef>();
        for (var item : content.equipment()) {
            if (item.requireLevel() > level || item.attackType() != null && item.attackType() != weapon) continue;
            if (!HomesteadConst.GEAR_FAMILIES.contains(item.slot())) continue;
            strongest.merge(item.slot(), item, (a, b) -> a.power() >= b.power() ? a : b);
        }
        var pieces = new ArrayList<>(strongest.values());
        if (allSlots) {
            pieces.add(strongest.get("RING"));
            if (HomesteadHands.canHoldOff(strongest.get("WEAPON"))) pieces.add(strongest.get("WEAPON"));
            int highestTier = pieces.stream().mapToInt(item -> HomesteadTier.of(item.requireLevel())).max().orElse(0);
            assertTrue(highestTier <= HomesteadTier.of(level));
            if (level == 75 || level == 100) assertEquals(HomesteadTier.of(level), highestTier);
        }
        var worn = pieces.stream().map(item -> HomesteadBonus.WornGear.plain(item.code(), enhancement)).toList();
        return new Sample(new HomesteadDuel.Loadout(weapon, HomesteadBonus.combatStats(content, worn),
                HomesteadProfessions.migrate(trainingLevel, weapon)), HomesteadBonus.powerOf(content, worn), worn);
    }

    private RunScore simulate(HomesteadDungeon.Region region, Sample sample) {
        return simulate(region, sample, content.difficulties().getFirst());
    }

    private RunScore simulate(HomesteadDungeon.Region region, Sample sample, BattleDifficulty grade) {
        var equipment = sample.gear();
        long max = HomesteadDuel.maxHp(equipment);
        var skills = new HomesteadDuel.SkillBook(List.of(
                new HomesteadDuel.SkillSlot(content.battleSkill("COMMON_HEAL"), 5),
                new HomesteadDuel.SkillSlot(content.battleSkill("COMMON_STRIKE"), 5)));
        long portion = max * content.item("FIELD_RATION").buff().bp() / 10000;
        int clears = 0;
        long score = 0, wavesCleared = 0, xp = 0, coins = 0, elapsed = 0;
        for (int seed = 0; seed < RUNS; seed++) {
            long baseXp = 0;
            long hp = max;
            int wave = 0;
            var roster = HomesteadDungeon.waves(region, seed);
            var openingAction = content.action(roster.getFirst().getFirst());
            int powerBp = HomesteadBonus.resolve(content, openingAction, 0, sample.worn(), Map.of()).powerBp();
            for (List<String> group : roster) {
                int scale = HomesteadDungeon.groupScaleBp(region, wave, group.size());
                int attack = HomesteadDungeon.groupAttackBp(region, wave, grade.atkBp());
                long waveSeed = HomesteadEngine.mix64(seed + wave);
                // 与线上一致:首领波首领固定中宫,其余按波次种子洗牌
                int[] formation = HomesteadFormation.place(waveSeed, group.size(),
                        wave == 9 ? group.indexOf(region.boss()) : -1);
                var foes = new ArrayList<HomesteadDuel.Foe>();
                int power = 0;
                for (int index = 0; index < group.size(); index++) {
                    String code = group.get(index);
                    var monster = content.action(code).battle();
                    var slots = content.monsterBattleSkills(monster.kind(), monster.move().group).stream()
                            .map(def -> new HomesteadDuel.SkillSlot(def, 1)).toList();
                    foes.add(new HomesteadDuel.Foe(monster, wave == 9, slots, scale,
                            region.difficultyBp(grade.hpBp()), region.difficultyBp(attack),
                            formation[index], code));
                    power = Math.max(power, monster.power());
                }
                var plan = new HomesteadDuel.BattlePlan(skills, List.of(),
                        HomesteadDuel.playerMpMax(equipment), HomesteadDuel.enemyMpMax(power));
                var outcome = HomesteadDuel.duel(foes, equipment, powerBp, HomesteadEngine.mix64(seed + wave),
                        max, hp, missing -> missing >= portion ? portion : 0, plan, 0).outcome();
                hp = outcome.hp();
                elapsed += outcome.durationMs();
                if (!outcome.won()) break;
                baseXp += HomesteadDungeon.waveXp(content.action(group.getFirst()), group.size());
                wave++;
            }
            if (wave == 10) {
                clears++;
                coins += HomesteadDungeon.clearCoins(region, grade);
            }
            xp += HomesteadDungeon.routeXp(region, grade, baseXp);
            wavesCleared += wave;
            score += wave * 10000L + hp * 10000L / max;
        }
        return new RunScore(clears, score, wavesCleared, xp, coins, elapsed);
    }

    @Test void fractionalDropsAndFixedEntryFeesUseThePublishedMultipliers() {
        for (var grade : content.difficulties()) {
            long collected = 0;
            for (int seed = 0; seed < 10000; seed++) {
                long first = grade.quantity(1, seed);
                assertEquals(first, grade.quantity(1, seed));
                collected += first;
            }
            assertEquals(grade.lootBp() / 10000.0, collected / 10000.0, 0.02);
            for (var region : HomesteadDungeon.deep()) {
                assertEquals(45 * region.tier() * region.tier(), region.entryFee());
            }
        }
    }

    @Test void difficultyAcrossNineRoutesAndDepths() {
        var regions = new ArrayList<>(HomesteadDungeon.all());
        regions.addAll(HomesteadDungeon.deep());
        for (var region : regions) {
            var gear = gearAtLevel(AttackType.SLASH, 20, 150, 150, true);
            var results = new LinkedHashMap<String,RunScore>();
            var grades = new LinkedHashMap<String,BattleDifficulty>();
            for (var grade : content.difficulties()) {
                var score = simulate(region, gear, grade);
                assertTrue(score.durationMs > 0);
                results.put(grade.code(), score);
                grades.put(grade.code(), grade);
                LOG.info("[difficulty] {} {} clears={}/{} elapsedSec={} xp/h={} grossCoins/h={}",
                        region.code(), grade.code(), score.clears, RUNS, score.durationMs / 1000,
                        Math.round(score.perHour(score.xp)), Math.round(score.perHour(score.coins)));
            }
            var hard = results.get("HARD");
            var nightmare = results.get("NIGHTMARE");
            var hardGrade = grades.get("HARD");
            var nightmareGrade = grades.get("NIGHTMARE");
            // 更高难度只该靠自身的经验/铜板倍率提升单位时间收益;清怪耗时允许 ±15% 的模拟波动,
            // 但不能额外变成「越难越快」。
            double xpGain = nightmare.perHour(nightmare.xp) / (double) hard.perHour(hard.xp);
            double coinGain = nightmare.perHour(nightmare.coins) / (double) hard.perHour(hard.coins);
            double xpMultiplier = nightmareGrade.xpBp() / (double) hardGrade.xpBp();
            double coinMultiplier = nightmareGrade.coinBp() / (double) hardGrade.coinBp();
            assertTrue(xpGain <= xpMultiplier * 1.15, region.code() + " XP rate " + xpGain);
            assertTrue(coinGain <= coinMultiplier * 1.15, region.code() + " coin rate " + coinGain);
        }
    }

    @Test void compareAllElevenEqualTierLoadoutsAcrossNineRoutes() {
        var leaders = EnumSet.noneOf(AttackType.Group.class);
        LOG.info("[balance] Ten waves, {} seeds, field rations, Mend and Power Strike L5, common +3 equipment", RUNS);
        List<String> impassable = new ArrayList<>();
        for (var region : HomesteadDungeon.all()) {
            var groupBest = new EnumMap<AttackType.Group, RunScore>(AttackType.Group.class);
            for (var type : AttackType.values()) {
                var score = simulate(region, regionGear(region, type, 3));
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

    @Test void enhancementAcrossNineDungeons() {
        int[] reachable = new int[11];
        int t7 = HomesteadTier.LEVELS.get(6);
        for (var region : HomesteadDungeon.deep()) {
            int level = HomesteadTier.LEVELS.get(region.rank() - 1);
            List<Integer> clears = new ArrayList<>();
            List<String> byStep = new ArrayList<>();
            int previous = -1;
            for (int enhancement = 0; enhancement <= 20; enhancement++) {
                var sample = gearAtLevel(AttackType.SLASH, enhancement, level, level, true);
                var result = simulate(region, sample);
                assertFalse(previous == 0 && result.clears() == RUNS, region.code() + " skips straight to guaranteed clears at +" + enhancement);
                previous = result.clears();
                if (enhancement % 10 == 0) clears.add(result.clears());
                byStep.add(String.format(Locale.ROOT, "+%d=%d/%.2f", enhancement, result.clears(), result.wavesCleared() / (double) RUNS));
                if (enhancement % 2 == 0) {
                    var fixed = gearAtLevel(AttackType.SLASH, enhancement, t7, 100, true);
                    if (simulate(region, fixed).clears() >= RUNS / 2) reachable[enhancement / 2] = region.rank();
                }
            }
            LOG.info("[balance] rank {} enhancement steps (clears / mean waves): {}", region.rank(), byStep);
            LOG.info("[balance] rank {} {} common SLASH +0/+10/+20 clears in {} runs: {}",
                    region.rank(), region.code(), RUNS, clears);
            assertTrue(clears.getLast() > clears.getFirst(), region.code() + " " + clears);
        }
        var last = HomesteadDungeon.deep().getLast();
        LOG.info("[balance] fixed T7 common SLASH +0..20 by twos, L100 professions, highest rank with 50% clears: {}", Arrays.toString(reachable));
        int t5 = HomesteadTier.LEVELS.get(4);
        int t9 = HomesteadTier.LEVELS.get(8);
        int best = 0, sameTier = 0, twoBelow = 0;
        for (var weapon : AttackType.values()) {
            int lowerClears = simulate(last, gearAtLevel(weapon, 20, t7, t9, true)).clears();
            int matchingClears = simulate(last, gearAtLevel(weapon, 20, t9, t9, true)).clears();
            int t5Clears = simulate(last, gearAtLevel(weapon, 20, t5, t9, true)).clears();
            LOG.info("[balance] final dungeon {}: T5 +20 {}/{}, T7 +20 {}/{}, T9 +20 {}/{}",
                    weapon, t5Clears, RUNS, lowerClears, RUNS, matchingClears, RUNS);
            best = Math.max(best, lowerClears);
            sameTier = Math.max(sameTier, matchingClears);
            twoBelow = Math.max(twoBelow, t5Clears);
        }
        LOG.info("[balance] best of eleven types, matched L{} professions vs last dungeon, T5 +20 {}/{}, T7 +20 {}/{}, T9 +20 {}/{}",
                t9, twoBelow, RUNS, best, RUNS, sameTier, RUNS);
        // 九档口径下 T7(75 级)与 T9(100 级)同属掉落第七档,T5 低两个档;
        // 深处只该由本档装备压过去,低两档堆满强化也进不去。
        assertEquals(0, twoBelow, "低两档的装备(+20)不该通最终副本");
        assertTrue(sameTier > 0, "T9 +20 must have a viable loadout for the final dungeon");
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
