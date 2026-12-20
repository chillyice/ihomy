package com.ihomy.homestead.core;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class HomesteadFindsTest {
    @Test
    void perWaveChancesHaveAnExclusiveBoundaryAndACap() {
        assertEquals(5_000, HomesteadFinds.bookPpm(false, false, 10_000));
        assertEquals(20_000, HomesteadFinds.bookPpm(true, false, 10_000));
        assertEquals(30_000, HomesteadFinds.bookPpm(true, true, 10_000));
        assertEquals(40_000, HomesteadFinds.bookPpm(true, true, 20_000));
        assertEquals(10_000, HomesteadFinds.dungeonPpm(1, false, 10_000, 10_000));
        assertEquals(40_000, HomesteadFinds.dungeonPpm(9, true, 20_000, 14_000));
        assertTrue(HomesteadFinds.hit(4_999, 5_000));
        assertFalse(HomesteadFinds.hit(5_000, 5_000));
        assertFalse(HomesteadFinds.hit(0, 0));
        assertFalse(HomesteadFinds.hit(40_000, 100_000));
    }

    @Test
    void missesAreRetryableAndKnownPlansNeverOccupyAnotherDraw() {
        Map<String, String> known = new HashMap<>(Map.of("A", "LEGACY"));
        var pool = List.of("A", "B", "B", "C");
        assertEquals(List.of(), HomesteadFinds.learn(known, pool, "QUEST", 20_000, 20_000));
        assertEquals(Map.of("A", "LEGACY"), known);
        assertEquals(1, HomesteadFinds.learn(known, pool, "QUEST", 19_999, 20_000).size());
        assertEquals(1, HomesteadFinds.learn(known, pool, "QUEST", 1L, 20_000).size());
        assertEquals(Map.of("A", "LEGACY", "B", "QUEST", "C", "QUEST"), known);
        assertTrue(HomesteadFinds.learn(known, pool, "QUEST", 0L, 20_000).isEmpty());
    }

    @Test
    void actualIndependentSeedStreamsStayInTheLowProbabilityRange() {
        int book = 0, pattern = 0, both = 0;
        for (int i = 0; i < 100_000; i++) {
            long seed = HomesteadEngine.mix64(i);
            boolean gotBook = HomesteadFinds.hit(HomesteadFinds.draw(seed, "SKILL_BOOK"), HomesteadFinds.BOOK);
            boolean gotPattern = HomesteadFinds.hit(HomesteadFinds.draw(seed, "TRAIL"), HomesteadFinds.SPECIAL);
            if (gotBook) book++;
            if (gotPattern) pattern++;
            if (gotBook && gotPattern) both++;
        }
        assertTrue(book > 380 && book < 620);
        assertTrue(pattern > 2700 && pattern < 3300);
        assertTrue(both > 0 && both < 40);
    }
}
