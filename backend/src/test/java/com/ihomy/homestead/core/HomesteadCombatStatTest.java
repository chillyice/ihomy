package com.ihomy.homestead.core;

import com.ihomy.homestead.content.AttackType;
import com.ihomy.homestead.content.CombatStat;
import com.ihomy.homestead.content.EquipmentDef;
import com.ihomy.homestead.content.HomesteadContent;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 战斗属性目录:单位/上限、旧常量别名、战力折算的取整口径,
 * 以及装备实例(品质/强化/洗练/词缀)与套装聚合后的数值关系。
 */
class HomesteadCombatStatTest {

    private static final HomesteadContent CONTENT = new HomesteadContent();

    @Test
    void catalogUnitsAndCapsAreConsistent() {
        assertEquals(44, CombatStat.values().length, "属性目录 44 项");
        Set<String> i18n = new HashSet<>();
        for (CombatStat stat : CombatStat.values()) {
            assertTrue(stat.weightPpm() > 0, stat + " 要有战力权重");
            assertNotNull(stat.group(), stat + " 要有分组");
            if (stat.unit() == CombatStat.Unit.BP) {
                assertTrue(stat.capBp() > 0, stat + " 是 bp 属性,必须有上限");
            } else {
                assertEquals(0, stat.capBp(), stat + " 是平铺属性,不设 bp 上限");
            }
            assertTrue(i18n.add(stat.i18n()), "i18n key 不能重复:" + stat.i18n());
            assertTrue(stat.i18n().startsWith("homestead.stat."), stat.i18n());
        }
    }

    @Test
    void legacyAliasesResolveToTheNewIds() {
        assertEquals(CombatStat.ATK, CombatStat.of("ATTACK"));
        assertEquals(CombatStat.DEF, CombatStat.of("DEFENSE"));
        assertEquals(CombatStat.ACCURACY, CombatStat.of("HIT"));
        assertEquals(CombatStat.ATK_SPEED, CombatStat.of("SPEED"));
        assertEquals(CombatStat.PIERCE, CombatStat.of("ARMOR_PIERCE"));
        assertEquals(CombatStat.BLOCK, CombatStat.of("DAMAGE_REDUCTION"));
        assertEquals(List.of(CombatStat.DODGE_MELEE, CombatStat.DODGE_RANGED, CombatStat.DODGE_MAGIC),
                CombatStat.expand("EVADE"));
        // WEAKEN/EXPOSE 是纯战斗效果,不是装备属性
        assertNull(CombatStat.of("WEAKEN"));
        assertTrue(CombatStat.expand("WEAKEN").isEmpty());
    }

    @Test
    void clampOnlyAffectsBpStats() {
        assertEquals(CombatStat.CRIT.capBp(), CombatStat.CRIT.clamp(999_999));
        assertEquals(4_200, CombatStat.CRIT.clamp(4_200));
        assertEquals(999_999, CombatStat.HP.clamp(999_999), "平铺属性不夹上限");
        assertEquals(0, CombatStat.HP.clamp(-5));
    }

    @Test
    void powerRoundsDownPerStat() {
        // HP 0.2/点,ATK 1.0/点,收益属性 0.03/点
        assertEquals(1, CombatStat.HP.power(5));
        assertEquals(0, CombatStat.HP.power(4));
        assertEquals(7, CombatStat.ATK.power(7));
        assertEquals(1, CombatStat.XP_BONUS.power(36));
        assertEquals(0, CombatStat.COIN_BONUS.power(33));
        int[] values = CombatStat.zeros();
        values[CombatStat.ATK.ordinal()] = 100;
        values[CombatStat.DEF.ordinal()] = 100;
        assertEquals(170, CombatStat.powerOf(values), "ATK 1.0 + DEF 0.7");
        assertEquals(0, CombatStat.powerOf(null));
    }

    @Test
    void qualityEnhancesFlatFullyAndBpHalf() {
        EquipmentDef body = CONTENT.equipment().stream()
                .filter(gear -> "BODY".equals(gear.slot()) && "COMMON".equals(gear.school()))
                .filter(gear -> gear.requireLevel() == HomesteadTier.LEVELS.get(8))
                .findFirst().orElseThrow();
        int[] base = HomesteadBonus.gearStats(CONTENT, HomesteadBonus.WornGear.plain(body.code(), 0));
        int[] boosted = HomesteadBonus.gearStats(CONTENT,
                new HomesteadBonus.WornGear(body.code(), "LEGENDARY", 20, List.of()));

        int hp = CombatStat.HP.ordinal();
        int tenacity = CombatStat.TENACITY.ordinal();
        assertTrue(base[hp] > 0 && base[tenacity] > 0, "躯干 COMMON 同时有平铺与 bp 属性");
        assertTrue(boosted[hp] > base[hp]);
        assertTrue(boosted[tenacity] > base[tenacity]);
        // 品质对 bp 只放一半(1.35 倍),平铺满额(1.7 倍):同一件装备上平铺倍率更高
        double flatRatio = (double) boosted[hp] / base[hp];
        double bpRatio = (double) boosted[tenacity] / base[tenacity];
        assertTrue(flatRatio > bpRatio, "平铺 " + flatRatio + " 应大于 bp " + bpRatio);
    }

    @Test
    void instancePowerGrowsWithEveryTier() {
        int previous = 0;
        for (int level : HomesteadTier.LEVELS) {
            EquipmentDef weapon = CONTENT.equipment().stream()
                    .filter(gear -> "WEAPON".equals(gear.slot()) && gear.attackType() == AttackType.SLASH)
                    .filter(gear -> gear.requireLevel() == level)
                    .findFirst().orElseThrow();
            int power = HomesteadBonus.instancePower(CONTENT, HomesteadBonus.WornGear.plain(weapon.code(), 0));
            assertTrue(power > previous, "L" + level + " 单件战力要高于上一档:" + power + " vs " + previous);
            previous = power;
        }
    }

    @Test
    void setStepsStackOnTopOfPieceStats() {
        List<HomesteadBonus.WornGear> armor = CONTENT.equipment().stream()
                .filter(gear -> "COMMON".equals(gear.school()) && gear.hasStats())
                .filter(gear -> Set.of("HEAD", "BODY", "SHOULDER", "HANDS", "FEET", "WAIST", "CLOAK")
                        .contains(gear.slot()))
                .collect(java.util.stream.Collectors.toMap(EquipmentDef::slot, gear -> gear,
                        (a, b) -> a.requireLevel() >= b.requireLevel() ? a : b))
                .values().stream()
                .map(gear -> HomesteadBonus.WornGear.plain(gear.code(), 0))
                .toList();

        int[] pieces = CombatStat.zeros();
        for (HomesteadBonus.WornGear worn : armor) {
            int[] one = HomesteadBonus.gearStats(CONTENT, worn);
            for (int i = 0; i < pieces.length; i++) {
                pieces[i] += one[i];
            }
        }
        int[] total = HomesteadBonus.combatStats(CONTENT, armor);
        for (int i = 0; i < pieces.length; i++) {
            assertTrue(total[i] >= pieces[i], CombatStat.values()[i] + " 聚合后不应低于散件之和");
        }
        assertTrue(total[CombatStat.DEF.ordinal()] > pieces[CombatStat.DEF.ordinal()]
                        || total[CombatStat.HP.ordinal()] > pieces[CombatStat.HP.ordinal()],
                "七件磐石要触发 3/6 档套装属性");
        assertTrue(HomesteadBonus.powerOf(CONTENT, armor) > 0);
    }
}
