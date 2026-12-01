package com.ihomy.homestead.core;

import com.ihomy.homestead.content.ActionDef;
import com.ihomy.homestead.content.AttackType;
import com.ihomy.homestead.content.EquipmentDef.Attrs;
import com.ihomy.homestead.content.HomesteadContent;
import com.ihomy.homestead.content.QuestDef;
import com.ihomy.homestead.content.SkillDef;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class QuestBoardReachabilityTest {
    private static final HomesteadContent CONTENT = new HomesteadContent();

    @Test
    void generatedTasksRespectSkillBandsSitesRenewableInputsAndActualVictoryChance() {
        var kinds = new HashSet<String>();
        for (int level : List.of(1, 5, 13, 25, 37, 50, 62, 75, 88, 100, 150)) {
            var levels = new HashMap<String,Integer>();
            CONTENT.skills().forEach(s -> levels.put(s.code(), level));
            for (int built = 0; built <= 2; built++) {
                var sites = new HashMap<String,Integer>();
                int index = 0;
                for (var site : CONTENT.buildings()) {
                    if (built == 2 || built == 1 && index++ % 2 == 0) sites.put(site.code(), built == 1 ? 1 : 10);
                }
                for (var gear : List.of(HomesteadDuel.Loadout.UNARMED,
                        new HomesteadDuel.Loadout(AttackType.BOW, new Attrs(15,12,20)),
                        new HomesteadDuel.Loadout(AttackType.FIRE, new Attrs(220,180,1200)))) {
                    var access = new QuestAccess(CONTENT,levels,sites,gear, a -> 0);
                    var obtainable = renewableAt(level, sites, gear);
                    for (int nonce = 0; nonce < 24; nonce++) {
                        var q = QuestBoard.generate(CONTENT,CONTENT.questContent(),83,10,nonce % 6,nonce,access,false,0);
                        assertNotNull(q);
                        var action = CONTENT.action(q.action());
                        var skill = CONTENT.skill(action.skill());
                        assertNotEquals(SkillDef.KIND_SERVICE, skill.kind());
                        assertTrue(action.level() <= level);
                        assertTrue(action.inputs().stream().allMatch(input -> obtainable.contains(input.item())), action.code());
                        assertTrue(!action.needsBuilding() || sites.getOrDefault(action.requireBuilding(),0) >= action.requireBuildingLevel());
                        int band = SkillDef.KIND_COMBAT.equals(skill.kind())
                                ? Math.max(1, HomesteadProfessions.migrate(level, gear.weapon()).combatLevel()) : level;
                        assertTrue(HomesteadTier.of(action.level()) >= HomesteadTier.of(band) - 1);
                        var template = CONTENT.questContent().templates().stream().filter(t -> t.code().equals(q.code())).findFirst().orElseThrow();
                        assertTrue(template.minLevel() <= level);
                        if (QuestDef.TYPE_DELIVER.equals(q.type())) {
                            assertEquals(Math.clamp((q.minutes() * 36L + action.seconds() - 1) / action.seconds(),1,40),q.target());
                            assertTrue(obtainable.contains(q.item()), q.item());
                            if (HomesteadTier.of(level) < 3) assertEquals(SkillDef.KIND_GATHER, skill.kind());
                        }
                        if (QuestDef.TYPE_HUNT.equals(q.type())) {
                            int damage = winningDamage(action, level, gear);
                            assertTrue(damage > 0, action.code());
                            assertEquals(damage * q.hits(),q.target());
                            if (QuestBoard.isDungeonBoss(action.code())) assertEquals(1, q.hits());
                        }
                        kinds.add(q.type());
                    }
                }
            }
        }
        assertEquals(Set.of("DELIVER","PRACTICE","HUNT","REFINE"), kinds);
    }

    private static Set<String> renewableAt(int level, Map<String, Integer> sites, HomesteadDuel.Loadout gear) {
        var sources = CONTENT.actions().stream()
                .filter(a -> a.level() <= level && (!a.needsBuilding() || sites.getOrDefault(a.requireBuilding(), 0) >= a.requireBuildingLevel()))
                .filter(a -> a.battle() == null || winningDamage(a, level, gear) > 0)
                .toList();
        Set<String> items = new HashSet<>();
        boolean changed;
        do {
            changed = false;
            for (var source : sources) {
                if (source.inputs().stream().anyMatch(i -> !items.contains(i.item()))) continue;
                for (var output : source.yields()) changed |= items.add(output.item());
            }
        } while (changed);
        return items;
    }

    private static int winningDamage(ActionDef action, int level, HomesteadDuel.Loadout gear) {
        var defeated = new java.util.ArrayList<Long>();
        long hp = HomesteadDuel.maxHp(level, gear);
        for (int i = 0; i < 3; i++) {
            long seed = HomesteadEngine.roll(0xab31L, HomesteadEngine.actionHash(action.code()), i);
            var fight = HomesteadDuel.fight(action.battle(), level, gear, 0, seed, hp, hp, false, missing -> 0);
            if (fight.won()) defeated.add(fight.damage());
        }
        return defeated.size() >= 2 ? (int) defeated.stream().mapToLong(Long::longValue).average().orElseThrow() : 0;
    }

    @Test
    void highCraftingLevelAloneDoesNotUnlockUnobtainableRecipes() {
        var levels = Map.of("COOKING", 100);
        var access = new QuestAccess(CONTENT, levels, Map.of(), HomesteadDuel.Loadout.UNARMED, a -> 0);
        assertTrue(access.options(CONTENT,CONTENT.skill("COOKING"),QuestDef.TYPE_DELIVER).isEmpty());
    }
}
