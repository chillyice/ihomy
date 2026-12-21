package com.ihomy.homestead.core;

import com.ihomy.homestead.content.ActionDef;
import com.ihomy.homestead.content.AttackType;

import java.util.EnumMap;
import java.util.List;

/** 固定出手顺序和单击伤害，避免将实战怪物的平衡改动误判为共鸣或奇境机制变化。 */
final class HomesteadCombatFixtures {
    private HomesteadCombatFixtures() {}

    static HomesteadDuel.Foe slowTarget(int slot, String code) {
        var defenses = new EnumMap<AttackType, ActionDef.Defense>(AttackType.class);
        for (var type : AttackType.values()) defenses.put(type, new ActionDef.Defense(0, 0));
        var enemy = new ActionDef.BattleDef(new ActionDef.MonsterStats(106, 31, 4, 14, 9700, 500), "NORMAL", "演武木人", "Training dummy",
                List.of(AttackType.BOW, AttackType.THROW), List.of(AttackType.BASH, AttackType.EARTH),
                AttackType.Group.MELEE, AttackType.BASH, defenses);
        // 固定 48 血，首击 2800 ms、基础 4 伤。实战兔子的间隔另有回归测试。
        int hpBp = (int) Math.ceilDiv(48 * 10000L, HomesteadDuel.enemyMax(enemy, false, code));
        return new HomesteadDuel.Foe(enemy, false, List.of(), 10000, hpBp, 10000, slot, code);
    }
}
