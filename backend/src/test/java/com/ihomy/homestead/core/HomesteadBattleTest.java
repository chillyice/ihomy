package com.ihomy.homestead.core;

import com.ihomy.homestead.content.ActionDef;
import com.ihomy.homestead.content.AttackType;
import com.ihomy.homestead.content.EquipmentDef.Attrs;
import com.ihomy.homestead.content.HomesteadContent;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 怪物模板与对抗的确定性:同数值换武器换结果、每张脸的攻防匹配、修具石档位。 */
class HomesteadBattleTest {

    private static final HomesteadContent CONTENT = new HomesteadContent();

    @Test
    void changingWeaponsChangesTheResultAtEqualStats() {
        // 用地图对应的装备档位对比。高等级压过岩背熊时，两种武器都接近全胜。
        var region = HomesteadDungeon.get("HUNT_4");
        assertTrue(region.contains("HUNT_BEAR"));
        int level = HomesteadTier.LEVELS.get(region.rank() - 1);
        var bear = CONTENT.monster("HUNT_BEAR").battle();
        assertTrue(HomesteadDuel.matchup(bear, AttackType.THRUST).resistBp() < 0);
        assertTrue(HomesteadDuel.matchup(bear, AttackType.SLASH).resistBp() > 0);
        var weak = new HomesteadDuel.Loadout(AttackType.THRUST, Attrs.ZERO);
        var resisted = new HomesteadDuel.Loadout(AttackType.SLASH, Attrs.ZERO);
        int winsWeak = 0, winsResisted = 0;
        for (int seed = 0; seed < 500; seed++) {
            boolean win = HomesteadDuel.wins(bear, level, weak, 0, seed);
            assertEquals(win, HomesteadDuel.wins(bear, level, weak, 0, seed));
            if (win) winsWeak++;
            if (HomesteadDuel.wins(bear, level, resisted, 0, seed)) winsResisted++;
        }
        assertTrue(winsWeak > winsResisted + 200, winsWeak + "/" + winsResisted);
    }

    @Test
    void allMonstersHaveComparableMatchupsAndAllStylesCanBeCrafted() {
        var battles = CONTENT.monsters();
        assertEquals(60, battles.size());
        assertEquals(45, battles.stream().map(a -> a.battle().name()).distinct().count());
        for (var type : AttackType.values()) {
            assertTrue(battles.stream().anyMatch(a -> HomesteadDuel.matchup(a.battle(), type).resistBp() < 0));
            assertTrue(battles.stream().anyMatch(a -> HomesteadDuel.matchup(a.battle(), type).resistBp() > 5000));
            for (int level : List.of(1, 37, 75, 100)) {
                assertTrue(CONTENT.equipment().stream().anyMatch(g -> g.attackType() == type
                        && g.craftable() && g.requireLevel() == level));
            }
        }
    }

    @Test
    void repairStonesFollowTheTierTable() {
        // 普通:35% 掉 1 枚
        assertEquals(1, HomesteadEngine.repairStones(ActionDef.BATTLE_NORMAL, 0));
        assertEquals(1, HomesteadEngine.repairStones(ActionDef.BATTLE_NORMAL, 3499));
        assertEquals(0, HomesteadEngine.repairStones(ActionDef.BATTLE_NORMAL, 3500));
        // 精英:50% 掉 2 枚
        assertEquals(2, HomesteadEngine.repairStones(ActionDef.BATTLE_ELITE, 0));
        assertEquals(2, HomesteadEngine.repairStones(ActionDef.BATTLE_ELITE, 4999));
        assertEquals(0, HomesteadEngine.repairStones(ActionDef.BATTLE_ELITE, 5000));
        // 首领:必掉 3 枚
        assertEquals(3, HomesteadEngine.repairStones(ActionDef.BATTLE_BOSS, 0));
        assertEquals(3, HomesteadEngine.repairStones(ActionDef.BATTLE_BOSS, 9999));
    }
}
