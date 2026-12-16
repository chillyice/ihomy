package com.ihomy.homestead.core;

import com.ihomy.homestead.content.HomesteadContent;
import com.ihomy.homestead.core.HomesteadDuel.Outcome;
import com.ihomy.homestead.core.HomesteadTrailBook.Stage;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.ihomy.homestead.core.HomesteadTrailBook.battle;
import static com.ihomy.homestead.core.HomesteadTrailBook.claim;
import static com.ihomy.homestead.core.HomesteadTrailBook.view;
import static com.ihomy.homestead.core.HomesteadTrailBook.work;
import static org.junit.jupiter.api.Assertions.*;

class HomesteadTrailBookTest {
    private static final HomesteadContent CONTENT = new HomesteadContent();
    private static final Outcome PLAIN = new Outcome(true, 5, 10, 4, 2, 0, 1, 4, "UNARMED", 5, 15_001);
    private static final Outcome BONUS = new Outcome(true, 8, 24, 4, 4, 1, 0, 4, "UNARMED", 0, 15_000);
    private final Map<String, Integer> progress = new HashMap<>();

    private Stage stage(String skill, int level) {
        return view(progress).stream().filter(line -> line.skill().equals(skill))
                .findFirst().orElseThrow().stages().get(level - 1);
    }

    @Test
    void allEighteenChaptersAreReachableAndTheGiftBelongsToTheUnlockedRecipe() {
        var lines = view(progress);
        var skills = new HashSet<String>();
        var monsters = new HashSet<String>();
        var materials = new HashSet<String>();
        var patterns = new HashSet<String>();
        assertEquals(6, lines.size());
        for (var line : lines) {
            assertEquals(0, line.level());
            assertEquals(3, line.stages().size());
            for (var chapter : line.stages()) {
                for (String text : List.of(line.name(), line.nameEn(), chapter.name(), chapter.nameEn(),
                        chapter.request(), chapter.requestEn(), chapter.reply(), chapter.replyEn(),
                        chapter.battle(), chapter.battleEn())) {
                    assertFalse(text.isBlank());
                }
                assertTrue(monsters.add(chapter.monster()));
                assertTrue(patterns.add(chapter.blueprint()));
                var blueprint = CONTENT.crafting().blueprint(chapter.blueprint());
                assertNotNull(blueprint, chapter.blueprint());
                assertEquals("TRAIL", blueprint.source());
                assertEquals(chapter.level() == 3 ? "MERGE" : "CRAFT", blueprint.type());
                assertEquals(line.skill(), CONTENT.gear(blueprint.output()).line());
                var target = CONTENT.monster(chapter.monster());
                assertNotNull(target);
                assertTrue(target.level() <= blueprint.level(), target.code());
                var region = HomesteadDungeon.all().stream().filter(r -> r.contains(target.code())).findFirst().orElseThrow();
                assertTrue(chapter.battle().contains(region.name()));
                assertTrue(chapter.battleEn().contains(region.nameEn()));
                String find = target.code().equals(region.boss()) ? region.shard() : target.yields().getFirst().item();
                assertEquals(chapter.level() == 1 ? 2 : 3, chapter.cost().size());
                assertTrue(chapter.cost().containsKey(find), find);
                skills.add(chapter.workSkill());
                assertTrue(chapter.workNeed() > 0 && chapter.battleNeed() > 0);
                assertEquals(0, chapter.workHave());
                assertEquals(0, chapter.battleHave());
                String craft = line.stages().get(1).workSkill();
                if (chapter.level() > 1) {
                    long expected = chapter.level() == 2 ? 2 : 1;
                    long processed = chapter.cost().keySet().stream().filter(item -> CONTENT.production().actions().stream()
                            .anyMatch(action -> action.skill().equals(craft) && !action.inputs().isEmpty()
                                    && action.level() <= blueprint.level() && action.yields().stream()
                                    .anyMatch(drop -> drop.item().equals(item)))).count();
                    assertEquals(expected, processed, chapter.name());
                }
                chapter.cost().forEach((item, qty) -> {
                    assertNotNull(CONTENT.item(item), item);
                    assertTrue(materials.add(item), item);
                    assertTrue(qty > 0);
                    if (item.equals(find)) return;
                    assertTrue(CONTENT.production().actions().stream().anyMatch(action ->
                            (action.skill().equals(chapter.workSkill()) || action.skill().equals(craft)) && action.level() <= blueprint.level()
                            && action.yields().stream().anyMatch(drop -> drop.item().equals(item))), item);
                });
                assertEquals(1, chapter.reward().size());
                chapter.reward().forEach((item, qty) -> {
                    assertNotNull(CONTENT.item(item), item);
                    assertTrue(blueprint.materials().stream().anyMatch(ingredient ->
                            ingredient.item().equals(item) && ingredient.qty() == qty), item);
                });
            }
        }
        assertEquals(18, patterns.size());
        assertEquals(Set.of("WOOD", "STONE", "RANCH", "FORAGE", "FISHING", "FARM",
                "CRAFT", "SMITH", "SEWING", "ALCHEMY", "COOKING", "BREWING"), skills);
    }

    @Test
    void largeOfflineBatchesOnlyAdvanceTheOpenChapter() {
        assertFalse(work(progress, "WOOD", -1));
        assertFalse(work(progress, "UNKNOWN", 20));
        assertFalse(work(progress, null, 2));
        assertTrue(progress.isEmpty());
        assertTrue(work(progress, "WOOD", 9));
        assertEquals(6, stage("WOOD", 1).workHave());
        assertEquals(0, stage("WOOD", 2).workHave());
        assertEquals(0, stage("WOOD", 3).workHave());
        assertFalse(work(progress, "WOOD", Long.MAX_VALUE));
        assertFalse(work(progress, "CRAFT", 12));
        assertEquals(1, progress.size());
        assertTrue(battle(progress, "HUNT_RABBIT", false, 1, PLAIN));
        claim(progress, "WOOD", 1);
        assertFalse(work(progress, "WOOD", 1));
        assertTrue(work(progress, "CRAFT", Long.MAX_VALUE));
        assertEquals(12, stage("WOOD", 2).workHave());
        assertEquals(0, stage("WOOD", 3).workHave());
        assertFalse(progress.containsKey("TRAIL_BOOK_WORK_WOOD"));
    }

    @Test
    void onlyVictoriesInTheRightAreaCountAndMarkAndTacticsStack() {
        var loss = new Outcome(false, 0, 20, 2, 2, 1, 0, 2, "UNARMED", 10, 900);
        assertFalse(battle(progress, "HUNT_RABBIT", false, 1, loss));
        assertFalse(battle(progress, "UNKNOWN", false, 1, BONUS));
        assertFalse(battle(progress, "HUNT_BOSS_4", true, 1, BONUS));
        assertTrue(progress.isEmpty());
        assertTrue(battle(progress, "SHOOT_PHEASANT", false, 1, PLAIN));
        assertEquals(1, stage("WOOD", 1).battleHave());
        assertEquals(0, stage("WOOD", 2).battleHave());
        assertEquals(0, stage("WOOD", 3).battleHave());
        assertEquals(0, stage("RANCH", 2).battleHave());
        assertEquals(0, stage("STONE", 1).battleHave());
        assertTrue(battle(progress, "SHOOT_PHEASANT", false, 1, BONUS));
        assertEquals(3, stage("WOOD", 1).battleHave());
        assertFalse(battle(progress, "HUNT_BOSS_1", true, 1, PLAIN));
        assertEquals(0, stage("WOOD", 3).battleHave());
        assertTrue(battle(progress, "NIGHT_PATROL", false, 1, BONUS));
        assertEquals(4, stage("STONE", 1).battleHave());
        assertEquals(2, stage("RANCH", 1).battleHave());
        assertEquals(2, stage("FARM", 1).battleHave());
        assertEquals(0, stage("STONE", 3).battleHave());
        work(progress, "WOOD", 6);
        claim(progress, "WOOD", 1);
        assertTrue(battle(progress, "SHOOT_PHEASANT", false, 1, BONUS));
        assertEquals(4, stage("WOOD", 2).battleHave());
        assertEquals(0, stage("WOOD", 3).battleHave());
    }

    @Test
    void oldWorkAndValorAreCreditedWithoutFillingLockedChapters() {
        progress.putAll(Map.of("TRAIL_BOOK_WOOD", 1, "TRAIL_BOOK_WORK_CRAFT", 10, "TRAIL_BOOK_WORK_WOOD", 20,
                "TRAIL_BOOK_BATTLE_SHOOT_PHEASANT", 5, "TRAIL_BOOK_BATTLE_HUNT_BOSS_1", 4));
        assertEquals(10, stage("WOOD", 2).workHave());
        assertEquals(5, stage("WOOD", 2).battleHave());
        assertTrue(work(progress, "CRAFT", 2));
        assertTrue(battle(progress, "SHOOT_PHEASANT", false, 1, BONUS));
        assertEquals(10, progress.get("TRAIL_BOOK_WORK_CRAFT"));
        assertEquals(2L, claim(progress, "WOOD", 2).cost().get("P2_WOOD_T2_FIELD_ITEM"));
        assertEquals(20, stage("WOOD", 3).workHave());
        assertEquals(4, stage("WOOD", 3).battleHave());
        assertTrue(work(progress, "WOOD", Long.MAX_VALUE));
        assertEquals(48, stage("WOOD", 3).workHave());
        assertEquals(20, progress.get("TRAIL_BOOK_WORK_WOOD"));
        assertEquals(4L, stage("WOOD", 3).cost().get("P2_WOOD_T3_WORK_ITEM"));
    }

    @Test
    void oldCompletedAndEarnedDeliveriesKeepTheirOriginalBill() {
        progress.putAll(Map.of("TRAIL_BOOK_WOOD", 1, "TRAIL_BOOK_WORK_CRAFT", 12,
                "TRAIL_BOOK_BATTLE_SHOOT_PHEASANT", 9, "TRAIL_BOOK_WORK_WOOD", 48,
                "TRAIL_BOOK_BATTLE_HUNT_BOSS_1", 15));
        assertFalse(work(progress, "CRAFT", 1));
        assertFalse(battle(progress, "HUNT_RABBIT", false, 1, PLAIN));
        var oldBill = Map.of("PHEASANT_FEATHER", 2L, "P2_WOOD_T2_CARE_ITEM", 4L);
        assertEquals(oldBill, claim(progress, "WOOD", 2).cost());
        assertEquals(oldBill, stage("WOOD", 2).cost());
        // 仅劳作已满，仍需新战功的旧档不会在最后一场胜利时突然改变交付清单。
        var bill = stage("WOOD", 3).cost();
        assertEquals(3, bill.size());
        assertTrue(battle(progress, "HUNT_BOSS_1", true, 1, PLAIN));
        assertEquals(bill, claim(progress, "WOOD", 3).cost());
        assertEquals(bill, stage("WOOD", 3).cost());
        assertFalse(work(progress, "WOOD", 500));
        assertThrows(IllegalArgumentException.class, () -> claim(progress, "WOOD", 3));
    }

    @Test
    void firstChapterNeedsBothTracksAndCannotBeSkippedOrPaidTwice() {
        assertThrows(IllegalArgumentException.class, () -> claim(progress, "WOOD", 1));
        assertTrue(battle(progress, "HUNT_RABBIT", false, 1, PLAIN));
        assertThrows(IllegalArgumentException.class, () -> claim(progress, "WOOD", 1));
        assertTrue(work(progress, "WOOD", 6));
        var before = Map.copyOf(progress);
        for (int level : List.of(-1, 0, 2, 3, 4)) {
            assertThrows(IllegalArgumentException.class, () -> claim(progress, "WOOD", level));
        }
        assertThrows(IllegalArgumentException.class, () -> claim(progress, "CRAFT", 1));
        assertEquals(before, progress);
        var prize = claim(progress, "WOOD", 1);
        assertEquals(Map.of("SMALL_TIMBER", 4L, "RABBIT_FUR", 1L), prize.cost());
        assertEquals("BP_TRAIL_WOOD_A", prize.blueprint());
        assertEquals(Map.of("P2_WOOD_T1_FIELD_ITEM", 1L), prize.reward());
        assertThrows(IllegalArgumentException.class, () -> claim(progress, "WOOD", 1));
    }

    @Test
    void everyChapterCanBeFinishedByOrdinaryWinsAndClaimedExactlyOnce() {
        progress.putAll(Map.of("SPAWN", 1, "QUAY_WOOD", 4));
        for (var line : view(progress)) {
            for (var chapter : line.stages()) {
                work(progress, chapter.workSkill(), chapter.workNeed());
                var region = HomesteadDungeon.all().stream().filter(r -> r.contains(chapter.monster())).findFirst().orElseThrow();
                var other = region.monsters().stream().filter(code -> !chapter.monster().equals(code)).findFirst().orElseThrow();
                for (int i = 0; i < chapter.battleNeed(); i++) battle(progress, other, false, region.tier(), PLAIN);
                Stage now = stage(line.skill(), chapter.level());
                assertEquals(now.workNeed(), now.workHave());
                assertEquals(now.battleNeed(), now.battleHave());
                var prize = claim(progress, line.skill(), chapter.level());
                assertEquals(chapter.cost(), prize.cost());
                assertEquals(chapter.reward(), prize.reward());
                assertEquals(chapter.blueprint(), prize.blueprint());
                assertEquals(chapter.reply(), prize.message());
                assertEquals(chapter.replyEn(), prize.messageEn());
                assertThrows(IllegalArgumentException.class, () -> claim(progress, line.skill(), chapter.level()));
            }
        }
        assertTrue(view(progress).stream().allMatch(line -> line.level() == 3));
        assertFalse(battle(progress, "HUNT_RABBIT", false, 1, BONUS));
        assertEquals(1, progress.get("SPAWN"));
        assertEquals(4, progress.get("QUAY_WOOD"));
    }
}
