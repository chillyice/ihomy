package com.ihomy.homestead.core;

import com.ihomy.homestead.core.HomesteadRiver.Context;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class HomesteadWaterwayTest {
    @Test
    void acrossALeapYearEverySharedBoardHasAPathForEachLanternCount() {
        for (int day = 20000; day < 20366; day++) {
            var ctx = context(day);
            var board = HomesteadWaterway.view(ctx);
            assertEquals(board, HomesteadWaterway.view(new Context(null, new HashMap<>(), Map.of(), 99, day)));
            assertEquals(-1, board.get("best"));
            var paths = new Solver(board).solve();
            for (int count = 0; count <= 3; count++) {
                assertNotNull(paths[count], "day " + day + " / lights " + count);
                HomesteadWaterway.act(ctx, "WATER_SOLVE", paths[count], 1);
                assertEquals(3 + 2 * count, ctx.value("FERRY_TICKETS"));
                assertEquals(count, HomesteadWaterway.view(ctx).get("best"));
                assertEquals(1, HomesteadWaterway.view(ctx).get("clears"));
            }
        }
    }

    @Test
    void repeatClearsGiveOnlyTheDifferenceAndResetAtTheNextServerDay() {
        Context ctx = context(20366);
        ctx.progress().put("FERRY_TICKETS", 30);
        var paths = new Solver(HomesteadWaterway.view(ctx)).solve();
        for (int score : List.of(1, 0, 3, 3, 1)) HomesteadWaterway.act(ctx, "WATER_SOLVE", paths[score], 1);
        assertEquals(39, ctx.value("FERRY_TICKETS"));
        assertEquals(1, ctx.value("WATER_CLEARS"));
        var next = new Context(null, ctx.progress(), Map.of(), ctx.userId(), ctx.day() + 1);
        assertEquals(-1, HomesteadWaterway.view(next).get("best"));
        HomesteadWaterway.act(next, "WATER_SOLVE", new Solver(HomesteadWaterway.view(next)).solve()[3], 1);
        assertEquals(48, ctx.value("FERRY_TICKETS"));
        assertEquals(2, ctx.value("WATER_CLEARS"));
    }

    @Test
    void invalidRoutesCannotClaimTickets() {
        var ctx = context(20123);
        var board = HomesteadWaterway.view(ctx);
        String path = new Solver(board).solve()[0];
        String start = path.substring(0, 1);
        String end = path.substring(path.length() - 1);
        for (String invalid : List.of("", start + end, start + path, start + "Z" + path.substring(2),
                path.substring(1), path.repeat(2), path.substring(0, 1) + path.substring(2))) {
            assertThrows(IllegalArgumentException.class, () -> HomesteadWaterway.act(ctx, "WATER_SOLVE", invalid, 1));
        }
        assertThrows(IllegalArgumentException.class, () -> HomesteadWaterway.act(ctx, "WATER_SOLVE", path, 2));
        assertThrows(IllegalArgumentException.class, () -> HomesteadWaterway.act(ctx, "WATER_CLAIM", path, 1));
        assertTrue(ctx.progress().isEmpty());
    }

    private static Context context(int day) {
        return new Context(null, new HashMap<>(), Map.of(), 5L, day);
    }

    private static final class Solver {
        private final int start;
        private final int end;
        private final List<Integer> stops;
        private final List<Integer> lights;
        private final char[] path;
        private final boolean[] blocked = new boolean[25];
        private final String[] solutions = new String[4];
        private int found;

        @SuppressWarnings("unchecked")
        Solver(Map<String, Object> board) {
            start = (int) board.get("start");
            end = (int) board.get("end");
            stops = (List<Integer>) board.get("stops");
            lights = (List<Integer>) board.get("lights");
            path = new char[(int) board.get("maxSteps") + 1];
            for (int rock : (List<Integer>) board.get("rocks")) blocked[rock] = true;
        }

        String[] solve() {
            visit(start, 0, 0, 0);
            return solutions;
        }

        private void visit(int cell, int depth, int station, int lit) {
            if (found == solutions.length || depth >= path.length || blocked[cell]) return;
            path[depth] = (char) ('A' + cell);
            if (stops.contains(cell)) {
                if (stops.indexOf(cell) != station) return;
                station++;
            }
            if (lights.contains(cell)) lit++;
            if (cell == end) {
                if (station == 2 && solutions[lit] == null) {
                    solutions[lit] = new String(path, 0, depth + 1);
                    found++;
                }
                return;
            }
            blocked[cell] = true;
            if (cell % 5 > 0) visit(cell - 1, depth + 1, station, lit);
            if (cell % 5 < 4) visit(cell + 1, depth + 1, station, lit);
            if (cell >= 5) visit(cell - 5, depth + 1, station, lit);
            if (cell < 20) visit(cell + 5, depth + 1, station, lit);
            blocked[cell] = false;
        }
    }
}
