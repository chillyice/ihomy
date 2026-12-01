package com.ihomy.homestead.core;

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
            var gear = new HomesteadDuel.Loadout(AttackType.BOW, attrs);
            long shots = 0, hits = 0, crits = 0;
            for (int seed = 0; seed < 10000; seed++) {
                var result = HomesteadDuel.fight(target, 37, gear, 0, seed, 416, 416, false, missing -> 0);
                shots += result.swings(); hits += result.hits(); crits += result.crits();
            }
            assertEquals(HomesteadDuel.equippedMatchup(target, gear).hitBp() / 10000.0, (double) hits / shots, 0.01);
            assertEquals(gear.stats().critBp() / 10000.0, (double) crits / hits, 0.01);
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
        assertNotEquals(enhanced.magicResistBp(), enhanced.physicalResistBp());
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

    @Test void compareAllElevenEqualTierLoadoutsAcrossNineRoutes() {
        var leaders=new HashSet<AttackType>();
        for(var region:HomesteadDungeon.all()) {
            long best=-1;
            AttackType leader=null;
            int level=region.level()+24;
            for(var type:AttackType.values()) {
                var equipment=new HomesteadDuel.Loadout(type,new EquipmentDef.Attrs(4*region.tier(),5*region.tier(),32*region.tier()));
                long max=HomesteadDuel.maxHp(level,equipment);
                long score=0;
                for(int seed=0;seed<128;seed++) {
                    long hp=max;
                    int wave=0;
                    for(List<String> group:HomesteadDungeon.waves(region,seed)) {
                        wave++;
                        boolean boss=group.contains(region.boss());
                        int scale=10000*3/(group.size()+1);
                        var foes=new ArrayList<HomesteadDuel.Foe>();
                        for(String code:group) {
                            foes.add(new HomesteadDuel.Foe(content.action(code).battle(),wave==10&&boss,List.of(),scale));
                        }
                        var result=HomesteadDuel.duel(foes,level,equipment,0,HomesteadEngine.mix64(seed+wave),
                                max,hp,missing->0,HomesteadDuel.BattlePlan.NONE,0).outcome();
                        hp=result.hp();
                        if(!result.won())break;
                        score+=max;
                    }
                    score+=hp;
                }
                if(score>best) { best=score; leader=type; }
            }
            assertTrue(best>0,region.code());
            leaders.add(leader);
        }
        assertTrue(leaders.size()>=3,"Multiple approaches should excel across the routes: "+leaders);
    }
}
