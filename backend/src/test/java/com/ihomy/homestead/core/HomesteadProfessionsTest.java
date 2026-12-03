package com.ihomy.homestead.core;

import com.ihomy.homestead.content.AttackType;
import com.ihomy.homestead.content.HomesteadContent;
import com.ihomy.homestead.content.ProfessionDef;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Map;
import java.util.HashMap;

import static org.junit.jupiter.api.Assertions.*;

class HomesteadProfessionsTest {
    private static final HomesteadContent CONTENT = new HomesteadContent();
    private static final ObjectMapper JSON = new ObjectMapper();

    @Test
    void smallFightsStillTrainBothOffSchoolsAndReloadDoesNotResetRounding() {
        var stats = HomesteadProfessions.fresh();
        Map<String, Long> totals = new HashMap<>();
        for (int i = 0; i < 100; i++) {
            var gains = stats.grant(24, true, null, CONTENT);
            assertEquals(9, gains.values().stream().mapToLong(Long::longValue).sum());
            assertTrue(gains.get("MELEE") == 3 || gains.get("MELEE") == 4);
            gains.forEach((code, amount) -> totals.merge(code, amount, Long::sum));
            stats = HomesteadProfessions.read(stats.write(JSON), JSON, 99, AttackType.FIRE);
        }
        assertEquals(HomesteadProfessions.allocate(900, null), totals);
    }

    @Test
    void contentAndFreshProfileHaveSevenDimensions() {
        assertEquals(HomesteadProfessions.CODES, CONTENT.professions().stream().map(ProfessionDef::code).toList());
        var stats = HomesteadProfessions.fresh();
        assertFalse(stats.migrated());
        assertEquals(1, stats.combatLevel());
        assertEquals(110, stats.maxHp(0));
        assertEquals(110, stats.maxMp());
        assertEquals(11, stats.baseAttack(null));
        for (String code : HomesteadProfessions.CODES) {
            assertEquals(1, stats.levelOf(code));
            assertEquals(0, stats.xpOf(code));
            assertEquals(CONTENT.xpForNextLevel(1), stats.xpToNext(code, CONTENT));
        }
    }

    @Test
    void migrationPreservesLegacyVitalsAndDamageAcrossAllLevelsAndReloads() {
        for (int level = 1; level <= 150; level++) {
            for (AttackType type : List.of(AttackType.SLASH, AttackType.FIRE, AttackType.BOW)) {
                var first = HomesteadProfessions.read(null, JSON, level, type);
                assertTrue(first.migrated());
                assertEquals(120 + 8 * level + 19, first.maxHp(19));
                assertEquals(6 + 6 * level / 10, first.baseAttack(type));
                if (level == 150) assertEquals(360, first.maxMp());
                var second = HomesteadProfessions.read(first.write(JSON), JSON, 1, null);
                assertFalse(second.migrated());
                assertEquals(first.maxHp(19), second.maxHp(19));
                assertEquals(first.baseAttack(type), second.baseAttack(type));
                assertEquals(first.write(JSON), second.write(JSON));
            }
        }
    }

    @Test
    void roundsEachShareWithinOneAndConservesEveryPoint() {
        for (int amount = 0; amount < 150; amount++) {
            for (AttackType type : AttackType.values()) {
                var shares = HomesteadProfessions.allocate(amount, type);
                assertEquals(amount, shares.values().stream().mapToLong(Long::longValue).sum());
                for (String code : HomesteadProfessions.CODES) {
                    int weight = switch (code) {
                        case "VITALITY", "QI", "SPIRIT" -> 10;
                        case "ATTACK" -> 20;
                        default -> type.group.name().equals(code) ? 40 : 5;
                    };
                    assertTrue(Math.abs(100 * shares.get(code) - amount * weight) < 100);
                }
            }
        }
        assertEquals(HomesteadProfessions.allocate(17, AttackType.BASH), HomesteadProfessions.allocate(17, null));
    }

    @Test
    void lossUsesThirtyPercentAndGrantsReportOnlyActualGains() {
        var stats = HomesteadProfessions.fresh();
        var earned = stats.grant(1000, false, AttackType.BOW, CONTENT);
        assertEquals(120, earned.values().stream().mapToLong(Long::longValue).sum());
        assertEquals(48L, earned.get("RANGED"));
        assertEquals(6L, earned.get("MAGIC"));
        var restored = HomesteadProfessions.read(stats.write(JSON), JSON, 99, AttackType.FIRE);
        assertEquals(stats.xpOf("RANGED"), restored.xpOf("RANGED"));

        var toCap = restored.grant(Long.MAX_VALUE, true, null, CONTENT);
        long fullCurve = 0;
        for (int level = 1; level < 150; level++) fullCurve += CONTENT.xpForNextLevel(level);
        for (String code : HomesteadProfessions.CODES) {
            assertEquals(fullCurve - earned.get(code), toCap.get(code));
            assertEquals(150, restored.levelOf(code));
            assertEquals(0, restored.xpOf(code));
            assertEquals(0, restored.xpToNext(code, CONTENT));
        }
        assertEquals(150, restored.combatLevel());
        assertEquals(new HomesteadProfessions.Traits(300, 300, 300, 700, 500, 300, 300, 5), restored.traits());
        assertTrue(restored.grant(5000, true, null, CONTENT).values().stream().allMatch(n -> n == 0));
    }

    @Test
    void partialSaveUsesMigrationDefaultsAndZeroLevelCanProgress() {
        String partial = JSON.writeValueAsString(Map.of("levels", Map.of("QI", 12), "xp", Map.of("QI", 5)));
        var stats = HomesteadProfessions.read(partial, JSON, 1, AttackType.FIRE);
        assertTrue(stats.migrated());
        assertEquals(12, stats.levelOf("QI"));
        assertEquals(5, stats.xpOf("QI"));
        assertEquals(0, stats.levelOf("SPIRIT"));
        assertEquals(CONTENT.xpForNextLevel(1), stats.xpToNext("SPIRIT", CONTENT));
        stats.grant(1_000_000, true, AttackType.FIRE, CONTENT);
        assertTrue(stats.levelOf("SPIRIT") > 0);
        assertEquals(10L * (10 + stats.levelOf("VITALITY")), stats.maxHp(0));
        assertEquals(10 + stats.primaryLevel(AttackType.FIRE), stats.baseAttack(AttackType.FIRE));
    }

    @Test
    void buildingBonusRaisesEffectiveLevelButNotTheXpThreshold() {
        var stats = HomesteadProfessions.fresh();
        int threshold = CONTENT.xpForNextLevel(1);
        // 七维场地加成是瞬态:有效等级 +N(封顶),升级阈值仍按存档基础等级算
        stats.withLevelBonus(Map.of("VITALITY", 3, "MELEE", 200));
        assertEquals(4, stats.levelOf("VITALITY"));
        assertEquals(150, stats.levelOf("MELEE"), "场地加成同样封顶");
        assertEquals(threshold, stats.xpToNext("VITALITY", CONTENT));
        assertEquals(stats.write(JSON), HomesteadProfessions.read(stats.write(JSON), JSON, 1, null).write(JSON),
                "加成不落库");
        assertEquals(1, HomesteadProfessions.read(stats.write(JSON), JSON, 1, null).levelOf("VITALITY"));
    }
}
