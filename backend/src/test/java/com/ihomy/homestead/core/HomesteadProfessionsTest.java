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
    void smallFightsOnlyTrainTheHeldWeaponAndReloadDoesNotResetRounding() {
        var stats = HomesteadProfessions.fresh();
        Map<String, Long> totals = new HashMap<>();
        for (int i = 0; i < 100; i++) {
            var gains = stats.grant(24, true, null, CONTENT);
            assertEquals(9, gains.values().stream().mapToLong(Long::longValue).sum());
            assertTrue(gains.get("MELEE") == 4 || gains.get("MELEE") == 5);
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
    void migrationUsesSevenStatsAndPreservesLegacyDamageAcrossReloads() {
        for (int level = 1; level <= 150; level++) {
            for (AttackType type : List.of(AttackType.SLASH, AttackType.FIRE, AttackType.BOW)) {
                var first = HomesteadProfessions.read(null, JSON, level, type);
                assertTrue(first.migrated());
                assertEquals(119 + 10L * first.levelOf("VITALITY"), first.maxHp(19));
                assertEquals(100 + 10L * first.levelOf("SPIRIT"), first.maxMp());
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
                        default -> type.group.name().equals(code) ? 50 : 0;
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
        assertEquals(60L, earned.get("RANGED"));
        assertEquals(0L, earned.get("MAGIC"));
        assertEquals(0L, earned.get("MELEE"));
        var restored = HomesteadProfessions.read(stats.write(JSON), JSON, 99, AttackType.FIRE);
        assertEquals(stats.xpOf("RANGED"), restored.xpOf("RANGED"));

        Map<String, Long> toCap = new HashMap<>();
        for (AttackType type : List.of(AttackType.SLASH, AttackType.CROSSBOW, AttackType.WATER)) {
            restored.grant(Long.MAX_VALUE, true, type, CONTENT).forEach((code, amount) -> toCap.merge(code, amount, Long::sum));
        }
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

    private HomesteadProfessions atLevel(int level, Map<String, Integer> progress) {
        Map<String, Integer> levels = new HashMap<>();
        HomesteadProfessions.CODES.forEach(code -> levels.put(code, level));
        var data = new HomesteadProfessions.Data(levels, progress, null, 0, Map.of());
        return HomesteadProfessions.read(JSON.writeValueAsString(data), JSON, 1, null);
    }

    @Test
    void trainingRequiresBothRealMasteryAndADefeatedOpponent() {
        var advanced = atLevel(100, Map.of());
        assertEquals(200L, advanced.preview(1000, null, CONTENT, Map.of(), 1).get("MELEE"));
        assertEquals(200L * 12, advanced.preview(1000, null, CONTENT, Map.of(), 50).get("MELEE"));
        assertEquals(200L * 96, advanced.preview(1000, null, CONTENT, Map.of(), 140).get("MELEE"));
        assertEquals(60L, advanced.grant(1000, false, null, CONTENT, Map.of(), 140).get("MELEE"));
        var novice = atLevel(1, Map.of()).withLevelBonus(Map.of("MELEE", 149));
        assertEquals(200L, novice.preview(1000, null, CONTENT, Map.of(), 140).get("MELEE"));
        assertFalse(novice.fullyTrained());
    }

    @Test
    void previewKeepsRoundingDebtAndExperienceIntactAndMatchesTheReloadedGrant() {
        var stats = atLevel(75, Map.of());
        stats.grant(24, true, AttackType.FIRE, CONTENT);
        String before = stats.write(JSON);
        var bonus = Map.of("MAGIC", 1000);
        var expected = stats.preview(525, AttackType.FIRE, CONTENT, bonus, 75);
        assertEquals(before, stats.write(JSON));
        var restored = HomesteadProfessions.read(before, JSON, 1, null);
        assertEquals(expected, restored.grant(525, true, AttackType.FIRE, CONTENT, bonus, 75));
        assertEquals((long) (105 * 48 * 1.1), expected.get("MAGIC"));
    }

    @Test
    void highLevelTrainingCreditsOnlyRemainingRoomAndNeverShowsPhantomGains() {
        var stats = atLevel(149, Map.of("MELEE", CONTENT.xpForNextLevel(149) - 1));
        assertEquals(1L, stats.preview(1944, null, CONTENT, Map.of(), 140).get("MELEE"));
        assertEquals(1L, stats.grant(1944, true, null, CONTENT, Map.of(), 140).get("MELEE"));
        assertEquals(0, stats.xpOf("MELEE"));
        assertEquals(0L, stats.grant(1944, true, null, CONTENT, Map.of(), 140).get("MELEE"));
        stats.grant(Long.MAX_VALUE, true, null, CONTENT, Map.of("RANGED", 200), 140);
        assertFalse(stats.fullyTrained());
        stats.grant(Long.MAX_VALUE, true, AttackType.FIRE, CONTENT);
        stats.grant(Long.MAX_VALUE, true, AttackType.BOW, CONTENT);
        assertTrue(stats.fullyTrained());
        assertEquals(0L, stats.preview(1944, null, CONTENT, Map.of(), 140).values().stream()
                .mapToLong(Long::longValue).sum());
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

    @Test
    void vitalityAndSpiritOwnTheirRespectiveCapsEvenAfterReload() {
        var training = HomesteadProfessions.fresh();
        int initial = training.combatLevel();
        training.withLevelBonus(Map.of("MELEE", 99, "ATTACK", 80, "QI", 60));
        assertTrue(training.combatLevel() > initial);
        assertEquals(110, training.maxHp(0));
        assertEquals(110, training.maxMp());
        training.withLevelBonus(Map.of("VITALITY", 3));
        assertEquals(140, training.maxHp(0));
        assertEquals(110, training.maxMp());
        training.withLevelBonus(Map.of("SPIRIT", 5));
        assertEquals(110, training.maxHp(0));
        assertEquals(160, training.maxMp());
        String legacy = training.write(JSON).replaceFirst("\\{", "{\"hpAdjustment\":-4,");
        var restored = HomesteadProfessions.read(legacy, JSON, 150, AttackType.FIRE);
        assertEquals(110, restored.maxHp(0));
        assertEquals(110, restored.maxMp());
        assertFalse(restored.write(JSON).contains("hpAdjustment"));
    }
}
