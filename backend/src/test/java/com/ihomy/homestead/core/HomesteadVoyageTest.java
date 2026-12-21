package com.ihomy.homestead.core;

import com.ihomy.homestead.content.HomesteadContent;
import com.ihomy.homestead.core.HomesteadRiver.Change;
import com.ihomy.homestead.core.HomesteadRiver.Context;
import com.ihomy.homestead.core.HomesteadVoyage.Last;
import com.ihomy.homestead.core.HomesteadVoyage.Trip;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class HomesteadVoyageTest {
    private static final HomesteadContent CONTENT = new HomesteadContent();

    @Test
    void commissionNeedsSuppliesAndAHelpfulStopAndOnlyPaysForACargoDeliveredOnce() {
        var ctx = context(5);
        ctx.stock().put("SMALL_TIMBER", 24L);
        assertThrows(IllegalArgumentException.class, () -> act(ctx, "VOY_SAIL", "REEDS:SOLO:ORDER"));
        ctx.progress().put("VOY_FINISHED_REEDS", 1);
        assertThrows(IllegalArgumentException.class, () -> act(ctx, "VOY_SAIL", "REEDS:SOLO:ORDER"));
        assertEquals(24L, ctx.count("SMALL_TIMBER"));
        assertEquals(0, ctx.value("VOY_USED"));
        ctx.stock().put("P2_FOOD_T1_1", 10L);
        ctx.stock().put("P2_DRINK_T1_1", 8L);
        act(ctx, "VOY_SAIL", "REEDS:SOLO:ORDER");
        assertEquals(5, trip(ctx).steps());
        for (int step = 0; step < 5; step++) {
            var choice = trip(ctx).choices().get(step == 2 ? 2 : 0);
            act(ctx, "VOY_CHOOSE", choice.code());
        }
        assertEquals(4, ctx.value("FERRY_TICKETS"));
        assertEquals(1, ctx.value("VOY_ORDERS_REEDS"));
        assertEquals(1L, ctx.count("P2_WOOD_T1_WORK_ITEM"));
        assertThrows(IllegalArgumentException.class, () -> act(ctx, "VOY_CHOOSE", "1:5:0"));
        act(ctx, "VOY_SAIL", "REEDS:SOLO:ORDER");
        for (int step = 0; step < 5; step++) act(ctx, "VOY_CHOOSE", trip(ctx).choices().getFirst().code());
        assertEquals(4, ctx.value("FERRY_TICKETS"));
        assertEquals(6L, ctx.count("P2_WOOD_T1_WORK_ITEM"));
        act(ctx, "VOY_SAIL", "REEDS:SOLO");
        assertEquals(3, trip(ctx).steps());
    }

    @Test
    void firstLaunchAndChoicesArePaidOnceAndCannotSkipOrReplayALeg() {
        var ctx = context(5);
        assertThrows(IllegalArgumentException.class, () -> act(ctx, "VOY_SAIL", "REEDS:SOLO"));
        ctx.progress().clear();
        ctx.stock().put("SMALL_TIMBER", 4L);
        assertThrows(IllegalArgumentException.class, () -> act(ctx, "VOY_SAIL", "REEDS:WOOD"));
        assertThrows(IllegalArgumentException.class, () -> act(ctx, "VOY_SAIL", "KILN:SOLO"));
        assertThrows(IllegalArgumentException.class, () -> act(ctx, "VOY_SAIL", "REEDS:SOLO"));
        assertTrue(ctx.progress().isEmpty());
        ctx.progress().put("QUAY_WOOD", 1);
        assertEquals(Map.of("SMALL_TIMBER", 4L), act(ctx, "VOY_SAIL", "REEDS:SOLO").cost());
        assertEquals(0L, ctx.count("SMALL_TIMBER"));
        Trip first = trip(ctx);
        assertEquals(3, first.steps());
        assertThrows(IllegalArgumentException.class, () -> act(ctx, "VOY_SAIL", "REEDS:SOLO"));
        assertThrows(IllegalArgumentException.class, () -> act(ctx, "VOY_CHOOSE", "1:3:0"));
        assertThrows(IllegalArgumentException.class, () -> act(ctx, "VOY_CHOOSE", first.choices().getLast().code()));
        assertEquals(first, trip(ctx));
        ctx.stock().put("P2_FOOD_T1_1", 1L);
        String selection = first.choices().getLast().code();
        assertTrue(act(ctx, "VOY_CHOOSE", selection).reward().isEmpty());
        assertEquals(0L, ctx.count("P2_FOOD_T1_1"));
        assertEquals("倒着走的桥", trip(ctx).title());
        assertEquals(3, trip(ctx).cargo());
        assertThrows(IllegalArgumentException.class, () -> act(ctx, "VOY_CHOOSE", selection));
        assertThrows(IllegalArgumentException.class, () -> act(ctx, "VOY_LAND", "KILN"));
        assertEquals(Map.of(first.item(), 3L), act(ctx, "VOY_LAND", "REEDS").reward());
        assertFalse(last(ctx).finished());
        assertEquals(0, ctx.value("VOY_PAGES"));
        assertThrows(IllegalArgumentException.class, () -> act(ctx, "VOY_LAND", "REEDS"));
    }

    @Test
    void aTripKeepsItsWeatherCargoAndCrewAtMidnightEvenIfTheQuayHasImproved() {
        var ctx = context(15);
        ctx.progress().put("QUAY_WOOD", 1);
        ctx.stock().put("SMALL_TIMBER", 16L);
        for (int attempt = 0; attempt < 2; attempt++) {
            act(ctx, "VOY_SAIL", "REEDS:SOLO");
            act(ctx, "VOY_LAND", "REEDS");
        }
        act(ctx, "VOY_SAIL", "REEDS:WOOD");
        act(ctx, "VOY_CHOOSE", trip(ctx).choices().getFirst().code());
        assertEquals(0, HomesteadVoyage.view(ctx).get("remaining"));
        Trip saved = trip(ctx);
        assertEquals(1, saved.crewLevel());
        assertEquals(8, saved.capacity());
        ctx.progress().put("QUAY_WOOD", 4);
        var next = new Context(CONTENT, new HashMap<>(ctx.progress()), ctx.stock(), ctx.userId(), ctx.day() + 1);
        assertEquals(saved, trip(next));
        assertEquals(3, HomesteadVoyage.view(next).get("remaining"));
        act(ctx, "VOY_LAND", "REEDS");
        assertThrows(IllegalArgumentException.class, () -> act(ctx, "VOY_SAIL", "REEDS:WOOD"));
        act(next, "VOY_LAND", "REEDS");
        act(next, "VOY_SAIL", "REEDS:WOOD");
        assertEquals(4, trip(next).crewLevel());
        assertEquals(2, HomesteadVoyage.view(next).get("remaining"));
    }

    @Test
    void allRoutesForkAndAllEighteenJournalPagesAreObtainableWithoutDuplicateCredit() {
        var ctx = context(91);
        for (var place : HomesteadRiverside.places()) ctx.progress().put("QUAY_" + place.skill(), 4);
        Set<String> earned = new HashSet<>();
        for (var route : HomesteadVoyageAtlas.ROUTES) {
            Set<String> forks = new HashSet<>();
            for (int index = 0; index < 3; index++) {
                String page = route.pages().get(index).code();
                for (int attempt = 0; attempt < 20 && !earned.contains(page); attempt++) {
                    ctx = new Context(CONTENT, ctx.progress(), ctx.stock(), ctx.userId(), ctx.day() + 1);
                    ctx.stock().putAll(route.cost());
                    act(ctx, "VOY_SAIL", route.code() + ":FISHING");
                    for (int step = 1; step <= route.steps(); step++) {
                        Trip snapshot = trip(ctx);
                        assertEquals(step, snapshot.step());
                        if (step == 2) forks.add(snapshot.title());
                        var choice = snapshot.choices().get(index);
                        choice.cost().forEach((item, qty) -> assertNotNull(CONTENT.item(item)));
                        ctx.stock().putAll(choice.cost());
                        Change change = act(ctx, "VOY_CHOOSE", choice.code());
                        if (step < route.steps()) assertTrue(change.reward().isEmpty());
                        else assertEquals(last(ctx).loot(), change.reward());
                    }
                    Last result = last(ctx);
                    assertTrue(result.finished());
                    assertEquals(route.steps(), result.history().size());
                    assertTrue(result.loot().entrySet().containsAll(route.reward().entrySet()));
                    result.loot().keySet().forEach(item -> assertEquals(0, CONTENT.item(item).sellPrice()));
                    if (!result.page().isEmpty()) {
                        assertEquals(page, result.page());
                        earned.add(page);
                    }
                }
                assertTrue(earned.contains(page));
            }
            assertEquals(3, forks.size());
            assertEquals(0, CONTENT.item(route.item()).sellPrice());
        }
        assertEquals(18, ctx.value("VOY_PAGES"));
        ctx.stock().put("SMALL_TIMBER", 4L);
        act(ctx, "VOY_SAIL", "REEDS:SOLO");
        for (int step = 0; step < 3; step++) act(ctx, "VOY_CHOOSE", trip(ctx).choices().getFirst().code());
        assertEquals("", last(ctx).page());
        assertEquals(18, ctx.value("VOY_PAGES"));
    }

    @Test
    void lanternCreditIsPerTripButTicketsRemainDailyAndEarlyLandingDoesNotPay() {
        var ctx = context(5);
        for (var place : HomesteadRiverside.places()) ctx.progress().put("QUAY_" + place.skill(), 4);
        ctx.progress().put("VOY_FINISHED_HERON", 1);
        var route = HomesteadVoyageAtlas.ROUTES.stream().filter(r -> "STARS".equals(r.code())).findFirst().orElseThrow();
        String path = new HomesteadWaterwayTest.Solver(HomesteadWaterway.view(ctx)).solve()[2];
        for (int attempt = 0; attempt < 2; attempt++) {
            ctx.stock().putAll(route.cost());
            act(ctx, "VOY_SAIL", "STARS:WOOD");
            assertThrows(IllegalArgumentException.class, () -> act(ctx, "WATER_SOLVE", path));
            act(ctx, "VOY_CHOOSE", trip(ctx).choices().getFirst().code());
            assertEquals(0, ctx.value("VOY_TRIP_LIGHTS"));
            act(ctx, "WATER_SOLVE", path);
            assertEquals(7, ctx.value("FERRY_TICKETS"));
            if (attempt == 0) {
                act(ctx, "VOY_LAND", "STARS");
                assertEquals(0L, ctx.count("RIVER_MAT_STARS"));
                assertEquals(0, ctx.value("VOY_TASK_STARS"));
            } else {
                for (int i = 2; i <= route.steps(); i++) act(ctx, "VOY_CHOOSE", trip(ctx).choices().getFirst().code());
                assertEquals(2L, ctx.count("RIVER_MAT_STARS"));
                assertEquals(1, ctx.value("VOY_TASK_STARS"));
            }
        }
    }

    @Test
    void allSixErrandsAwardStudyAndGearMaterialsOnlyOnArrival() {
        for (var route : HomesteadVoyageAtlas.ROUTES) {
            var d = com.ihomy.homestead.content.RiverDiscipline.valueOf(route.code());
            var ctx = context(5);
            for (var place : HomesteadRiverside.places()) ctx.progress().put("QUAY_" + place.skill(), 4);
            for (var line : HomesteadVoyageAtlas.ROUTES) ctx.progress().put("VOY_FINISHED_" + line.code(), 1);
            assertThrows(IllegalArgumentException.class, () -> act(ctx, "FERRY_STUDY", route.code()));
            for (int attempt = 0; attempt < 20 && ctx.value(d.completed()) == 0; attempt++) {
                ctx.progress().remove("VOY_DAY");
                ctx.stock().putAll(route.cost());
                act(ctx, "VOY_SAIL", route.code() + ":FISHING");
                for (int leg = 1; leg <= route.steps(); leg++) {
                    if (leg == 2) {
                        act(ctx, "VOY_REST", route.code());
                        if ("STARS".equals(route.code())) {
                            var path = new HomesteadWaterwayTest.Solver(HomesteadWaterway.view(ctx)).solve()[2];
                            act(ctx, "WATER_SOLVE", path);
                        }
                    }
                    int index = switch (d) {
                        case REEDS -> leg == 2 ? 1 : 0;
                        case LOOM -> (leg - 1) % 3;
                        case HERON, KILN -> 2;
                        case STARS -> 0;
                        case BELL -> 1;
                    };
                    var choice = trip(ctx).choices().get(index);
                    ctx.stock().putAll(choice.cost());
                    assertEquals(0L, ctx.count(d.material()));
                    act(ctx, "VOY_CHOOSE", choice.code());
                }
            }
            assertEquals(2L, ctx.count(d.material()), route.code());
            assertEquals(1, ctx.value(d.completed()));
            assertEquals(2L, last(ctx).loot().get(d.material()));
            var gear = CONTENT.gear(d.gear());
            assertEquals(d.gather, gear.effects().getFirst().target());
            assertTrue(gear.craft().materials().stream().anyMatch(row -> row.item().equals(d.material()) && row.qty() == 1));
            assertEquals("RIVER", CONTENT.crafting().blueprint(d.blueprint()).source());
            act(ctx, "FERRY_STUDY", route.code());
            assertEquals(1L, ctx.count(d.material()));
            assertThrows(IllegalArgumentException.class, () -> act(ctx, "FERRY_STUDY", route.code()));
            var bonus = HomesteadRiver.bonus(ctx.progress(), d.process, "PROCESS");
            assertEquals(d.bonusBp, bonus.speedBp() + bonus.saveBp() + bonus.xpBp());
            assertEquals(HomesteadBonus.NONE, HomesteadRiver.bonus(ctx.progress(), "MILL", "PROCESS"));
        }
    }

    @Test
    void innIsOncePerTripAndFirstArrivalFundsOneStamp() {
        var ctx = context(5);
        ctx.progress().put("QUAY_WOOD", 4);
        ctx.stock().put("SMALL_TIMBER", 8L);
        ctx.stock().put("P2_STONE_T4_FIELD_ITEM", 2L);
        assertThrows(IllegalArgumentException.class, () -> act(ctx, "VOY_SAIL", "KILN:WOOD"));
        for (int i = 0; i < 2; i++) {
            act(ctx, "VOY_SAIL", "REEDS:WOOD");
            assertThrows(IllegalArgumentException.class, () -> act(ctx, "VOY_REST", "REEDS"));
            act(ctx, "VOY_CHOOSE", trip(ctx).choices().getFirst().code());
            assertTrue(HomesteadVoyage.atStop(ctx));
            act(ctx, "VOY_REST", "REEDS");
            assertThrows(IllegalArgumentException.class, () -> act(ctx, "VOY_REST", "REEDS"));
            assertEquals(0, trip(ctx).choices().get(1).risk());
            act(ctx, "VOY_CHOOSE", trip(ctx).choices().get(1).code());
            assertTrue(trip(ctx).choices().get(1).risk() > 0);
            act(ctx, "VOY_CHOOSE", trip(ctx).choices().getFirst().code());
            assertEquals(6, ctx.value("FERRY_TICKETS"));
        }
    }

    @Test
    void weatherAndCompanionsChangeThePreviewAndFailureIsBoundedByCargo() {
        Set<String> weather = new HashSet<>();
        Set<Integer> deltas = new HashSet<>();
        for (int user = 1; user <= 32; user++) {
            var ctx = context(user);
            ctx.progress().put("QUAY_FARM", 1);
            ctx.stock().put("SMALL_TIMBER", 4L);
            act(ctx, "VOY_SAIL", "REEDS:FARM");
            var meal = trip(ctx).choices().getLast();
            assertTrue(meal.cost().isEmpty());
            act(ctx, "VOY_CHOOSE", meal.code());
            Trip snapshot = trip(ctx);
            assertFalse(snapshot.choices().getLast().cost().isEmpty());
            weather.add(snapshot.weather());
            var risk = snapshot.choices().get(1);
            assertTrue(risk.loss() <= snapshot.cargo());
            act(ctx, "VOY_CHOOSE", risk.code());
            int delta = trip(ctx).cargo() - snapshot.cargo();
            assertTrue(delta == risk.gain() || delta == -risk.loss());
            deltas.add(Integer.signum(delta));
        }
        assertEquals(3, weather.size());
        assertEquals(Set.of(-1, 1), deltas);
    }

    private static Context context(long user) {
        return new Context(CONTENT, new HashMap<>(Map.of("QUAY_WOOD", 1)), new HashMap<>(), user, 20000);
    }

    private static Trip trip(Context ctx) {
        return (Trip) HomesteadVoyage.view(ctx).get("trip");
    }

    private static Last last(Context ctx) {
        return (Last) HomesteadVoyage.view(ctx).get("last");
    }

    private static Change act(Context ctx, String action, String target) {
        Change change = HomesteadRiver.act(ctx, HomesteadRiver.revision(ctx.progress()), ctx.day(), action, target, 1);
        change.cost().forEach((item, qty) -> ctx.stock().merge(item, -qty, Long::sum));
        change.reward().forEach((item, qty) -> ctx.stock().merge(item, qty, Long::sum));
        return change;
    }
}
