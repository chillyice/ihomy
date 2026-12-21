package com.ihomy.homestead.core;

import com.ihomy.homestead.content.HomesteadContent;
import com.ihomy.homestead.core.HomesteadRiver.Context;
import com.ihomy.homestead.core.HomesteadRiverside.Fair;
import com.ihomy.homestead.core.HomesteadRiverside.Place;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class HomesteadRiversideTest {
    private static final HomesteadContent CONTENT = new HomesteadContent();

    @Test
    void eachShopOpensInOrderWithOnlyThatSkillsStartingMaterials() {
        assertEquals(List.of("WOOD", "STONE", "RANCH", "FORAGE", "FISHING", "FARM"),
                HomesteadRiverside.places().stream().map(Place::skill).toList());
        var stoneworks = HomesteadRiverside.places().get(1);
        assertEquals("听潮石作", stoneworks.name());
        assertEquals("Tidewater Stoneworks", stoneworks.nameEn());
        var progress = new HashMap<String, Integer>();
        for (var place : HomesteadRiverside.places()) {
            var cost = place.stages().getFirst().cost();
            cost.forEach((code, qty) -> {
                var material = CONTENT.production().material(code);
                assertEquals(place.skill(), material.skill());
                assertEquals(1, material.tier());
                assertTrue(qty >= 24 && qty <= 72);
            });
            var ctx = new Context(CONTENT, progress, cost, 73L, 20000);
            if ("STONE".equals(place.skill())) {
                assertThrows(IllegalArgumentException.class, () -> HomesteadRiver.act(ctx, 1, ctx.day(), "QUAY_RESTORE", "STONE", 1));
                progress.put("VOY_FINISHED_REEDS", 1);
            }
            var change = HomesteadRiver.act(ctx, HomesteadRiver.revision(progress), ctx.day(), "QUAY_RESTORE", place.skill(), 1);
            assertEquals(4L, change.reward().get("SMALL_TIMBER"));
            assertEquals(1L, change.reward().get("P2_" + place.skill() + "_T1_FIELD_ITEM"));
            assertEquals(1, ctx.value("QUAY_" + place.skill()));
        }
    }

    @Test
    void allStagesMatchTheirBilingualPreviewsAndTheFairCanOnlyBeClaimedOnce() {
        Map<String, Integer> progress = new HashMap<>(Map.of("SPAWN", 3, "VOY_PAGES", 2, "VOY_FINISHED_REEDS", 1));
        int revision = 0;
        for (var place : HomesteadRiverside.places()) {
            assertEquals(4, place.stages().size());
            for (var stage : place.stages()) {
                var ctx = new Context(CONTENT, progress, stage.cost(), 57L, 20000);
                assertThrows(IllegalArgumentException.class,
                        () -> HomesteadRiverside.act(ctx, "QUAY_FAIR", "SIX_LIGHTS", 1));
                assertEquals(revision, HomesteadRiverside.view(ctx).get("total"));
                assertEquals(ctx.value("QUAY_" + place.skill()) + 1, stage.level());
                assertFalse(stage.cost().isEmpty());
                assertTrue(stage.reward().getOrDefault("REPAIR_STONE", 0L) > 0);
                assertTrue(stage.cost().values().stream().mapToLong(Long::longValue).sum() >= 72);
                for (String line : List.of(stage.name(), stage.nameEn(), stage.request(), stage.requestEn(),
                        stage.reply(), stage.replyEn())) assertFalse(line.isBlank());
                var change = HomesteadRiver.act(ctx, revision++, ctx.day(), "QUAY_RESTORE", place.skill(), stage.level());
                assertEquals(stage.cost(), change.cost());
                assertEquals(stage.reward(), change.reward());
                assertEquals(stage.reply(), change.message());
                assertEquals(stage.replyEn(), change.messageEn());
                assertThrows(IllegalArgumentException.class,
                        () -> HomesteadRiverside.act(ctx, "QUAY_RESTORE", place.skill(), stage.level()));
            }
        }
        var ctx = new Context(CONTENT, progress, Map.of(), 57L, 20000);
        var fair = (Fair) HomesteadRiverside.view(ctx).get("fair");
        assertFalse(fair.claimed());
        var change = HomesteadRiver.act(ctx, 24, ctx.day(), "QUAY_FAIR", "SIX_LIGHTS", 1);
        assertEquals(fair.reward(), change.reward());
        assertTrue(change.cost().isEmpty());
        assertEquals(24, HomesteadRiverside.view(ctx).get("total"));
        assertTrue(((Fair) HomesteadRiverside.view(ctx).get("fair")).claimed());
        assertThrows(IllegalArgumentException.class,
                () -> HomesteadRiver.act(ctx, 25, ctx.day(), "QUAY_FAIR", "SIX_LIGHTS", 1));
        assertEquals(3, ctx.value("SPAWN"));
        assertEquals(2, ctx.value("VOY_PAGES"));
    }

    @Test
    void rejectedRepairsLeaveTheSaveUntouched() {
        Map<String, Long> shortByOne = Map.of("SMALL_TIMBER", 11L, "PINE_TWIG", 4L);
        var ctx = new Context(CONTENT, new HashMap<>(), shortByOne, 57L, 20000);
        assertThrows(IllegalArgumentException.class,
                () -> HomesteadRiver.act(ctx, 0, ctx.day(), "QUAY_RESTORE", "WOOD", 1));
        assertThrows(IllegalArgumentException.class,
                () -> HomesteadRiver.act(ctx, 0, ctx.day(), "QUAY_RESTORE", "WOOD", 2));
        assertThrows(IllegalArgumentException.class,
                () -> HomesteadRiver.act(ctx, 0, ctx.day(), "QUAY_RESTORE", "FAIR", 1));
        assertThrows(IllegalArgumentException.class,
                () -> HomesteadRiver.act(ctx, 0, ctx.day(), "QUAY_FAIR", "WOOD", 1));
        assertTrue(ctx.progress().isEmpty());
    }
}
