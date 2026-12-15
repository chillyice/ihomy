package com.ihomy.homestead.content;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HomesteadStarRoutesTest {
    @Test
    void twoRoutesShareEachObservationAndHaveTheirOwnCharts() {
        var groups = HomesteadStarRoutes.routes().stream().collect(Collectors.groupingBy(HomesteadStarRoutes.Route::sky));
        assertEquals(3, groups.size());
        var charts = new HashSet<String>();
        var content = new HomesteadContent();
        assertEquals(16, content.skills().stream().filter(skill -> content.activeSkill(skill.code())).count());
        for (var entry : groups.entrySet()) {
            var sky = entry.getKey();
            var action = content.action(sky.action());
            assertEquals(HomesteadStarRoutes.SKILL, action.skill());
            assertEquals(sky.recordItem(), action.yields().getFirst().item());
            assertEquals(2, entry.getValue().size());
            assertEquals(0, content.item(sky.recordItem()).sellPrice());
            for (var route : entry.getValue()) {
                assertTrue(charts.add(route.mapItem()));
                assertTrue(route.level() >= sky.level());
                assertNotNull(content.item(route.mapItem()));
                assertNotNull(content.item(route.rewardItem()));
                if (route.supplyItem() != null) assertNotNull(content.item(route.supplyItem()));
                assertFalse(route.star().isBlank());
                assertEquals(route.eventKind(), content.region(route.region()).events().get(route.eventIndex()).kind());
            }
        }
        assertEquals(6, charts.size());
    }
}
