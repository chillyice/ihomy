package com.ihomy.homestead.core;

import com.ihomy.homestead.content.HomesteadContent;
import com.ihomy.homestead.content.RiverDiscipline;
import com.ihomy.homestead.core.HomesteadRiver.Change;
import com.ihomy.homestead.core.HomesteadRiver.Context;
import com.ihomy.homestead.core.HomesteadVoyage.Last;
import com.ihomy.homestead.core.HomesteadVoyage.Trip;
import com.ihomy.homestead.core.HomesteadVoyageBoard.Cell;
import org.junit.jupiter.api.Test;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.ihomy.homestead.core.HomesteadVoyageBoard.*;
import static org.junit.jupiter.api.Assertions.*;

class HomesteadVoyageTest {
    private static final HomesteadContent CONTENT = new HomesteadContent();

    @Test
    void requirementsAndDailyLimitAreSharedByAllRoutesAndTheBoardSurvivesMidnight() {
        var ctx = context();
        assertThrows(IllegalArgumentException.class, () -> act(ctx, "VOY_SAIL", "REEDS:SOLO:ORDER"));
        assertThrows(IllegalArgumentException.class, () -> act(ctx, "VOY_SAIL", "LOOM:SOLO"));
        ctx.stock().clear();
        assertThrows(IllegalArgumentException.class, () -> act(ctx, "VOY_SAIL", "REEDS:WOOD"));
        assertEquals(0, ctx.value("VOY_USED"));
        ctx.stock().put("SMALL_TIMBER", 8L);
        assertEquals(Map.of("SMALL_TIMBER", 4L), act(ctx, "VOY_SAIL", "REEDS:WOOD").cost());
        assertEquals(0, HomesteadVoyage.view(ctx).get("remaining"));
        var next = new Context(CONTENT, ctx.progress(), ctx.stock(), ctx.userId(), ctx.day() + 1, ctx.patterns(), ctx.hands());
        assertEquals(1, HomesteadVoyage.view(next).get("remaining"));
        assertEquals(trip(ctx), trip(next));
        assertThrows(IllegalArgumentException.class, () -> act(next, "VOY_SAIL", "REEDS:SOLO"));
        act(ctx, "VOY_LAND", "REEDS");
        ctx.progress().put("VOY_FINISHED_REEDS", 1);
        assertThrows(IllegalArgumentException.class, () -> act(ctx, "VOY_SAIL", "LOOM:SOLO"));
        act(next, "VOY_SAIL", "REEDS:SOLO");
        assertEquals(0, trip(next).step());
    }

    @Test
    void adjacentFogIsServerSideAndAVisitedTileCannotPayTwice() {
        var ctx = context();
        act(ctx, "VOY_SAIL", "REEDS:SOLO");
        var first = trip(ctx);
        assertEquals(List.of(0, 1, 9), first.cells().stream().map(Cell::id).toList());
        assertEquals(1, first.pack().level());
        assertEquals(100, first.pack().life());
        assertEquals(0, first.pack().blade() + first.pack().coat() + first.pack().coins() + first.pack().tonics());
        for (String target : List.of("0:OPEN", "1:OPEN", "10:WORK", "80:ARRIVE", "81:WORK", "-1:REST", "1:FORGE")) {
            assertThrows(IllegalArgumentException.class, () -> act(ctx, "VOY_CELL", target));
        }
        assertThrows(IllegalArgumentException.class, () -> act(ctx, "VOY_DRINK", "REEDS"));
        assertThrows(IllegalArgumentException.class, () -> act(ctx, "WATER_SOLVE", "AB"));
        var work = first.cells().stream().filter(c -> c.kind() == Kind.WORK).findFirst().orElseThrow();
        act(ctx, "VOY_CELL", work.id() + ":WORK");
        var second = trip(ctx);
        assertEquals(1, second.pack().blade());
        assertTrue(second.cells().stream().anyMatch(c -> c.id() == 10));
        assertTrue(second.cells().stream().allMatch(c -> distance(0, c.id(), first.rowShifts()) <= 1 || distance(work.id(), c.id(), first.rowShifts()) == 1));
        assertThrows(IllegalArgumentException.class, () -> act(ctx, "VOY_CELL", work.id() + ":WORK"));
        assertEquals(second, trip(ctx));
        assertEquals(1, distance(9, 18, first.rowShifts()));
        assertEquals(2, distance(9, 19, first.rowShifts()));
        assertEquals(14, distance(0, 80, first.rowShifts()));
        assertEquals(6, java.util.stream.IntStream.range(0, 81).filter(i -> distance(40, i, first.rowShifts()) == 1).count());
    }

    @Test
    void sixRoutesCanBeFullyExploredWithOneJournalSetAndUniqueCraftsEach() {
        var ctx = context();
        for (var route : HomesteadVoyageAtlas.ROUTES) {
            var d = RiverDiscipline.valueOf(route.code());
            var day = new Context(CONTENT, ctx.progress(), ctx.stock(), ctx.userId(), ctx.day() + d.ordinal(),
                    ctx.patterns(), ctx.hands());
            act(day, "VOY_SAIL", route.code() + ":WOOD");
            day.progress().put(TRIP + "SEED", 100 + d.ordinal());
            // 前线工坊的样品可能正是后续航线的宝箱物，逐航次核对本局净入库。
            long stockBefore = day.count(route.item());
            for (int i = 1; i <= 79; i++) {
                step(day);
                assertNotNull(trip(day), route.code() + " fell at cell " + i);
                assertEquals(i, trip(day).step());
                int explored = i;
                assertEquals(d.ordinal() * 3 + JOURNAL.stream().filter(n -> explored >= n).count(), ctx.value("VOY_PAGES"));
            }
            if (d == RiverDiscipline.STARS) {
                String path = new HomesteadWaterwayTest.Solver(HomesteadWaterway.view(day)).solve()[2];
                act(day, "WATER_SOLVE", path);
            }
            assertEquals(innRings(d.ordinal() + 1).size(), trip(day).inns());
            assertEquals(81, trip(day).cells().size());
            assertEquals(stockBefore + trip(day).found(), day.count(route.item()), route.code());
            assertTrue(trip(day).found() >= 3);
            int before = ctx.value("FERRY_TICKETS");
            assertEquals(2L, act(day, "VOY_CELL", "80:ARRIVE").reward().get(d.material()));
            assertEquals(6, day.value("FERRY_TICKETS") - before);
            assertTrue(last(day).finished());
            assertEquals(80, last(day).explored());
            assertThrows(IllegalArgumentException.class, () -> act(day, "VOY_CELL", "80:ARRIVE"));
            assertEquals(1, ctx.value(d.completed()));
            act(day, "FERRY_STUDY", route.code());
            assertEquals(1, ctx.count(d.material()));
            assertThrows(IllegalArgumentException.class, () -> act(day, "FERRY_STUDY", route.code()));
            var bonus = HomesteadRiver.bonus(ctx.progress(), d.process, "PROCESS");
            assertEquals(d.bonusBp, bonus.speedBp() + bonus.saveBp() + bonus.xpBp());
        }
        assertEquals(18, ctx.value("VOY_PAGES"));
        assertEquals(6, ctx.value("VOY_FINISHED"));
    }

    @Test
    void innGateAndDeathPreserveEarnedChestAndNotesButDoNotGrantClear() {
        var ctx = context();
        act(ctx, "VOY_SAIL", "REEDS:SOLO");
        ctx.progress().put(TRIP + "SEED", 35);
        for (int i = 0; i < 35; i++) step(ctx);
        int found = trip(ctx).found();
        assertTrue(found > 0);
        // Open a path all the way to the end without stopping at any remaining inn.
        ctx.progress().put(TRIP + "ROW_2", 1 << 25);
        ctx.progress().put(TRIP + "INN", 1);
        assertThrows(IllegalArgumentException.class, () -> act(ctx, "VOY_CELL", "80:ARRIVE"));
        ctx.progress().put(TRIP + "DAMAGE", trip(ctx).pack().maxLife() - 1);
        Cell fight = trip(ctx).cells().stream().filter(c -> c.kind() == Kind.FIGHT && !c.done()).findFirst().orElseThrow();
        act(ctx, "VOY_CELL", fight.id() + ":FIGHT");
        assertTrue(last(ctx).lost());
        assertFalse(last(ctx).finished());
        assertEquals(found, ctx.count("P2_WOOD_T1_WORK_ITEM"));
        assertEquals(2, ctx.value("VOY_PAGES"));
        assertEquals(0, ctx.value("VOY_FINISHED_REEDS"));
        assertThrows(IllegalArgumentException.class, () -> act(ctx, "VOY_SAIL", "REEDS:WOOD"));
    }

    @Test
    void shopsValidatePricesEquipmentAndPotionsWithoutExploringAgain() {
        var ctx = context();
        act(ctx, "VOY_SAIL", "REEDS:WOOD");
        ctx.progress().put(TRIP + "SEED", 48);
        for (int i = 0; i < 79 && (trip(ctx).inns() < 1 || trip(ctx).pack().tonics() == 0); i++) step(ctx);
        int count = trip(ctx).step();
        int inn = trip(ctx).cells().stream().filter(c -> c.kind() == Kind.INN && c.done()).findFirst().orElseThrow().id();
        ctx.progress().put(TRIP + "COINS", 8);
        assertThrows(IllegalArgumentException.class, () -> act(ctx, "VOY_CELL", inn + ":FORGE"));
        ctx.progress().put(TRIP + "COINS", 21);
        ctx.progress().put(TRIP + "DAMAGE", 50);
        act(ctx, "VOY_CELL", inn + ":FORGE");
        act(ctx, "VOY_CELL", inn + ":REST");
        act(ctx, "VOY_DRINK", "REEDS");
        assertEquals(2, trip(ctx).pack().blade());
        assertEquals(0, trip(ctx).pack().coins());
        assertEquals(8, ctx.value(TRIP + "DAMAGE"));
        assertEquals(count, trip(ctx).step());
    }

    @Test
    void orderAndRepeatJournalCannotDuplicateFirstArrivalOrNotes() {
        var ctx = context();
        ctx.progress().put("VOY_FINISHED_REEDS", 1);
        ctx.progress().put("VOY_PAGE_EAVES", 1);
        ctx.progress().put("VOY_PAGES", 1);
        assertThrows(IllegalArgumentException.class, () -> act(ctx, "VOY_SAIL", "REEDS:SOLO:ORDER"));
        ctx.stock().put("P2_FOOD_T1_1", 2L);
        ctx.stock().put("P2_DRINK_T1_1", 1L);
        act(ctx, "VOY_SAIL", "REEDS:SOLO:ORDER");
        ctx.progress().put(TRIP + "SEED", 71);
        for (int i = 0; i < 79; i++) step(ctx);
        act(ctx, "VOY_CELL", "80:ARRIVE");
        assertEquals(4, ctx.value("FERRY_TICKETS"));
        assertEquals(1, ctx.value("VOY_ORDERS_REEDS"));
        assertEquals(3, ctx.value("VOY_PAGES"));
    }

    @Test
    void oldTripCanLandWithCargoWithoutExpenseOrChangingOtherProgress() {
        var ctx = context();
        ctx.progress().putAll(Map.of("VOY_TRIP_REEDS", 1, "VOY_TRIP_CARGO", 3, "VOY_TRIP_STEP", 2, "VOY_USED", 3, "VOY_DAY", ctx.day()));
        assertEquals(0, HomesteadVoyage.view(ctx).get("remaining"));
        assertEquals(trip(ctx), trip(ctx));
        assertEquals(3, act(ctx, "VOY_LAND", "REEDS").reward().get("P2_WOOD_T1_WORK_ITEM"));
        assertThrows(IllegalArgumentException.class, () -> act(ctx, "VOY_LAND", "REEDS"));
    }

    @Test
    void oppositeCornersAreTheUniqueHorizontalExtremesAndOldRunsKeepTheirMap() {
        var ctx = context();
        act(ctx, "VOY_SAIL", "REEDS:SOLO");
        var rows = trip(ctx).rowShifts();
        for (int i = 1; i < END; i++) {
            int x = 2 * (i % SIDE) + rows.get(i / SIDE);
            assertTrue(x > rows.getFirst() && x < 2 * (SIDE - 1) + rows.getLast());
        }
        for (int row = 1; row < SIDE; row++) assertEquals(1, Math.abs(rows.get(row) - rows.get(row - 1)));
        assertEquals(1, distance(71, END, rows));
        assertEquals(1, distance(79, END, rows));
        ctx.progress().remove(TRIP + "LOADS");
        assertEquals(12, distance(0, END, trip(ctx).rowShifts()));
        assertEquals(1, trip(ctx).loads());
    }

    @Test
    void shellsPayOnceAndUpgradesApplyOnlyAtTheNextDeparture() {
        var ctx = context();
        assertThrows(IllegalArgumentException.class, () -> act(ctx, "FERRY_TRAIN", "HEALTH"));
        ctx.progress().put("VOY_SHELLS", 55);
        assertThrows(IllegalArgumentException.class, () -> HomesteadRiver.act(ctx, 0, ctx.day(), "FERRY_TRAIN", "HEALTH", 2));
        assertThrows(IllegalArgumentException.class, () -> act(ctx, "FERRY_TRAIN", "TONICS"));
        assertEquals(12, HomesteadVoyageShop.view(ctx).offers().size());
        act(ctx, "FERRY_TRAIN", "HEALTH");
        assertThrows(IllegalArgumentException.class, () -> HomesteadRiver.act(ctx, 0, ctx.day(), "FERRY_TRAIN", "HEALTH", 1));
        assertEquals(52, HomesteadVoyageShop.view(ctx).shells());
        act(ctx, "VOY_SAIL", "REEDS:SOLO");
        Trip t = trip(ctx);
        assertEquals(108, t.pack().life());
        for (int i = 0; i < 4; i++) act(ctx, "FERRY_TRAIN", "HEALTH");
        assertEquals(t, trip(ctx));
        assertEquals(0, ctx.value("VOY_SHELLS"));
        ctx.progress().put("VOY_SHELLS", 100);
        assertThrows(IllegalArgumentException.class, () -> act(ctx, "FERRY_TRAIN", "HEALTH"));
        assertEquals(100, ctx.value("VOY_SHELLS"));
        act(ctx, "VOY_LAND", "REEDS");
        var next = new Context(CONTENT, ctx.progress(), ctx.stock(), ctx.userId(), ctx.day() + 1, ctx.patterns(), ctx.hands());
        act(next, "VOY_SAIL", "REEDS:SOLO");
        assertEquals(140, trip(next).pack().life());
        assertEquals(1, trip(next).pack().level());
    }

    @Test
    void tradingRequiresActualInnVisitsOrAPreviouslyDeliveredCommissionAndNeverTeachesGear() {
        var ctx = context();
        ctx.progress().put("VOY_SHELLS", 20);
        act(ctx, "VOY_SAIL", "REEDS:SOLO");
        assertThrows(IllegalArgumentException.class, () -> act(ctx, "FERRY_EXCHANGE", "RIVER_MAT_REEDS"));
        assertThrows(IllegalArgumentException.class, () -> act(ctx, "FERRY_EXCHANGE", "TONICS"));
        ctx.progress().put(TRIP + "INN", 1);
        act(ctx, "FERRY_EXCHANGE", "TONICS");
        assertThrows(IllegalArgumentException.class, () -> act(ctx, "FERRY_EXCHANGE", "TONICS"));
        ctx.progress().put(TRIP + "INN", 2);
        for (var code : List.of("TONICS", "BOMBS", "COINS")) act(ctx, "FERRY_EXCHANGE", code);
        assertEquals(2, trip(ctx).pack().tonics());
        assertEquals(1, trip(ctx).pack().bombs());
        assertEquals(15, trip(ctx).pack().coins());
        act(ctx, "VOY_LAND", "REEDS");
        assertThrows(IllegalArgumentException.class, () -> act(ctx, "FERRY_EXCHANGE", "BOMBS"));
        ctx.progress().put("VOY_TASK_REEDS", 1);
        assertThrows(IllegalArgumentException.class, () -> act(ctx, "FERRY_EXCHANGE", "BP_RIVER_REEDS"));
        assertThrows(IllegalArgumentException.class, () -> act(ctx, "FERRY_EXCHANGE", "RIVER_MAT_LOOM"));
        assertNull(act(ctx, "FERRY_EXCHANGE", "RIVER_MAT_REEDS").blueprint());
        assertEquals(1, ctx.count("RIVER_MAT_REEDS"));
        assertEquals(3, ctx.value("VOY_SHELLS"));
        assertThrows(IllegalArgumentException.class, () -> act(ctx, "FERRY_EXCHANGE", "RIVER_MAT_REEDS"));
    }

    @Test
    void loadPricesAndIndependentPatternOddsAreFixedAndArrivalPaysOnlyOnce() {
        var route = HomesteadVoyageAtlas.ROUTES.getFirst();
        for (int n = 1; n <= 3; n++) {
            var supply = HomesteadVoyageShop.supply(route, n);
            assertEquals(10 + n * 10, supply.patternPercent());
            assertEquals(35, supply.chestPercent());
            assertEquals(75, supply.clearPercent());
            assertEquals(2L, supply.orderCost().get("P2_FOOD_T1_1"));
            assertEquals(4L * n, supply.orderCost().get("SMALL_TIMBER"));
        }
        var ctx = context();
        ctx.stock().put("SMALL_TIMBER", 8L);
        assertThrows(IllegalArgumentException.class, () -> HomesteadRiver.act(ctx, 0, ctx.day(), "VOY_SAIL", "REEDS:SOLO", 3));
        ctx.stock().put("SMALL_TIMBER", 100L);
        assertThrows(IllegalArgumentException.class, () -> HomesteadRiver.act(ctx, 0, ctx.day(), "VOY_SAIL", "REEDS:SOLO", 4));
        assertEquals(12L, HomesteadRiver.act(ctx, 0, ctx.day(), "VOY_SAIL", "REEDS:SOLO", 3).cost().get("SMALL_TIMBER"));
        assertEquals(3, trip(ctx).loads());
        ctx.progress().put(TRIP + "WORK", 1);
        ctx.progress().put(TRIP + "INN", 2);
        ctx.progress().put(TRIP + "ROW_2", 1 << 25);
        var reward = act(ctx, "VOY_CELL", "80:ARRIVE").reward();
        assertEquals(6L, reward.get("P2_DRINK_T1_2"));
        assertEquals(4L, reward.get("RIVER_MAT_REEDS"));
        assertEquals(40, last(ctx).patternChance());
        int shells = ctx.value("VOY_SHELLS");
        assertTrue(shells == 7 || shells == 0);
        assertEquals(shells, last(ctx).shells());
        assertThrows(IllegalArgumentException.class, () -> act(ctx, "VOY_CELL", "80:ARRIVE"));
        assertEquals(shells, ctx.value("VOY_SHELLS"));
    }

    @Test
    void everyPatternDrawUsesOnlyThisRunsSuppliesAndKnownPatternsAreSkipped() {
        var ctx = context();
        var route = HomesteadVoyageAtlas.ROUTES.getFirst();
        var code = RiverDiscipline.REEDS.blueprint();
        act(ctx, "VOY_SAIL", "REEDS:SOLO");
        int hits = 0;
        for (int seed = 1; seed <= 120; seed++) {
            ctx.progress().put(TRIP + "SEED", seed);
            long roll = HomesteadLoot.base(ctx.userId(), "VOY_PATTERN_REEDS_" + seed, 1);
            boolean win = Long.remainderUnsigned(roll, 100) < 20;
            assertEquals(win ? code : null, HomesteadVoyageShop.drawPattern(ctx, route, code));
            assertEquals(20, ctx.value(TRIP + "PATTERN_CHANCE"));
            if (win) hits++;
        }
        assertTrue(hits > 0 && hits < 120);
        var known = new Context(CONTENT, new HashMap<>(), ctx.stock(), ctx.userId(), ctx.day(), java.util.Set.of(code));
        assertNull(HomesteadVoyageShop.drawPattern(known, route, code));
        assertTrue(known.progress().isEmpty());
    }

    @Test
    void suppliesAndActualProductionChainIntoAnEasierFight() {
        var ctx = new Context(CONTENT, new HashMap<>(), new HashMap<>(), 8L, 20000);
        ctx.progress().put("QUAY_WOOD", 1);
        ctx.stock().put("SMALL_TIMBER", 4L);
        act(ctx, "VOY_SAIL", "REEDS:SOLO");
        ctx.progress().put(TRIP + "SEED", 19);
        var work = open(ctx, Kind.WORK);
        var process = open(ctx, Kind.PROCESS);
        assertEquals("WOOD", work.challenge().job().skill());
        assertEquals("CRAFT", process.challenge().job().skill());
        for (String stale : List.of("HELP", "SCOUT", "RUSH", "GUARD", "BOMB", "FIGHT")) {
            assertThrows(IllegalArgumentException.class, () -> act(ctx, "VOY_CELL", process.id() + ":" + stale));
        }
        var gather = act(ctx, "VOY_CELL", work.id() + ":WORK");
        var job = gather.challenge().brief().job();
        assertTrue(gather.challenge().won());
        assertTrue(gather.challenge().xp() > 0);
        assertTrue(gather.challenge().rounds().getLast().total() >= job.goal());
        assertEquals(1L, gather.reward().get(job.item()));
        assertEquals("PROCESS", trip(ctx).nextKind());
        var linked = trip(ctx).cells().stream().filter(c -> c.id() == process.id()).findFirst().orElseThrow().challenge();
        assertEquals(process.challenge().code(), linked.code());
        assertEquals(process.challenge().job().limitMs() + HomesteadVoyageWork.BASE_MS, linked.job().limitMs());
        var order = act(ctx, "VOY_CELL", process.id() + ":PROCESS");
        assertTrue(order.cost().isEmpty());
        assertTrue(order.challenge().won());
        assertEquals(1, trip(ctx).pack().coat());
        assertEquals("FIGHT", trip(ctx).nextKind());
        var route = HomesteadVoyageAtlas.ROUTES.getFirst();
        var aided = HomesteadVoyageChallenge.at(ctx, route, 44, Kind.FIGHT, 8, trip(ctx).pack());
        ctx.progress().remove(TRIP + "CHAIN_FIGHT");
        var plain = HomesteadVoyageChallenge.at(ctx, route, 44, Kind.FIGHT, 8, trip(ctx).pack());
        assertEquals(plain.brief().code(), aided.brief().code());
        assertTrue(HomesteadDuel.groupMax(aided.foes()) < HomesteadDuel.groupMax(plain.foes()));
        var battle = aided.run(ctx);
        assertTrue(((List<?>) battle.wave().get("events")).size() > 1);
        assertEquals(battle, aided.run(ctx));
    }

    @Test
    void deadlineFailureDoesNotPayOrRevealAndBlastingDoesNotAdvanceTheContract() {
        var start = context();
        start.progress().put("VOY_FINISHED_REEDS", 1);
        start.stock().put("P2_FOOD_T1_1", 2L);
        start.stock().put("P2_DRINK_T1_1", 1L);
        act(start, "VOY_SAIL", "REEDS:SOLO:ORDER");
        var ctx = new Context(CONTENT, start.progress(), start.stock(), start.userId(), start.day());
        // 第 71 格是终点前的工坊。
        ctx.progress().put(TRIP + "ROW_2", 1 << (70 - 54));
        ctx.progress().put(TRIP + "SEED", 73);
        // 单一技能压线，寻找需要效率或备料加成的急流订单。
        var gear = ctx.hands().gear();
        var hands = new HomesteadVoyageChallenge.Hands(a -> new HomesteadVoyageChallenge.Work(a.level(), 0,
                HomesteadBonus.NONE, HomesteadWorkArts.NONE), gear, ctx.hands().plan());
        var trainee = new Context(CONTENT, ctx.progress(), ctx.stock(), ctx.userId(), ctx.day(), ctx.patterns(), hands);
        for (int seed = 1; seed < 100; seed++) {
            ctx.progress().put(TRIP + "SEED", seed);
            var snapshot = trip(trainee);
            var order = snapshot.cells().stream().filter(cell -> cell.id() == 71).findFirst().orElseThrow();
            if (!order.challenge().rush()) continue;
            var trial = new Context(CONTENT, new HashMap<>(trainee.progress()), new HashMap<>(trainee.stock()),
                    trainee.userId(), trainee.day(), trainee.patterns(), hands);
            if (act(trial, "VOY_CELL", "71:PROCESS").challenge().won()) continue;
            var failure = act(trainee, "VOY_CELL", "71:PROCESS");
            assertEquals(order.challenge().job().limitMs() / order.challenge().job().perMs(), failure.challenge().rounds().size());
            assertFalse(failure.challenge().won());
            assertTrue(failure.reward().isEmpty());
            assertEquals(0, failure.challenge().xp());
            var after = trip(trainee);
            assertEquals(snapshot.cells().stream().map(Cell::id).toList(), after.cells().stream().map(Cell::id).toList());
            assertEquals(snapshot.step(), after.step());
            assertEquals(snapshot.pack().life() - order.challenge().risk(), after.pack().life());
            assertEquals(1, ctx.value(TRIP + "TRY_71"));
            ctx.progress().put(TRIP + "BOMBS", 1);
            var bypass = act(trainee, "VOY_CELL", "71:BOMB");
            assertNull(bypass.challenge());
            assertTrue(bypass.reward().isEmpty());
            assertEquals(1, trip(trainee).bypassed());
            assertEquals(0, trip(trainee).pack().bombs());
            assertEquals(0, ctx.value(TRIP + "EVENT"));
            assertEquals(0, ctx.value(TRIP + "XP"));
            assertThrows(IllegalArgumentException.class, () -> act(trainee, "VOY_CELL", "71:BOMB"));
            return;
        }
        fail("No rapids generated");
    }

    @Test
    void sixRoutesOfferDifferentSkillsAndFormationsAndFailureCanBeRetriedAfterEquipping() {
        var ctx = context();
        var skills = new java.util.HashSet<String>();
        var enemies = new java.util.HashSet<String>();
        var jobs = new java.util.HashSet<String>();
        boolean pair = false;
        for (var route : HomesteadVoyageAtlas.ROUTES) {
            var pack = new HomesteadVoyageBoard(ctx, route).pack();
            for (int i = 1; i < END; i++) {
                for (Kind kind : List.of(Kind.WORK, Kind.PROCESS, Kind.FIGHT)) {
                    var challenge = HomesteadVoyageChallenge.at(ctx, route, i, kind, i % 12 + 1, pack);
                    if (kind == Kind.FIGHT) {
                        var foes = challenge.brief().battle().enemies();
                        pair |= foes.size() > 1;
                        foes.forEach(f -> enemies.add(f.name()));
                    } else {
                        skills.add(challenge.brief().job().skill());
                        jobs.add(challenge.brief().job().item());
                    }
                }
            }
        }
        assertEquals(12, skills.size());
        assertTrue(jobs.size() > 100 && enemies.size() >= 25 && pair);
        ctx.progress().put("VOY_FINISHED_STARS", 1);
        act(ctx, "VOY_SAIL", "BELL:SOLO");
        ctx.progress().put(TRIP + "SEED", 42);
        ctx.progress().put(TRIP + "ROW_2", 1 << (78 - 54));
        var naked = new Context(CONTENT, ctx.progress(), ctx.stock(), ctx.userId(), ctx.day());
        var defeat = act(naked, "VOY_CELL", "79:FIGHT");
        assertFalse(defeat.challenge().won());
        assertTrue(defeat.reward().isEmpty());
        assertEquals(0, ctx.value(TRIP + "FIGHT"));
        var victory = act(ctx, "VOY_CELL", "79:FIGHT");
        assertEquals(defeat.challenge().brief().code(), victory.challenge().brief().code());
        assertEquals(1, victory.challenge().brief().attempts());
        assertTrue(victory.challenge().won());
        assertTrue(victory.challenge().xp() > 0);
        assertFalse(victory.reward().isEmpty());
        assertEquals(1, ctx.value(TRIP + "FIGHT"));
        assertEquals("WORK", trip(ctx).nextKind());
    }

    @Test
    void skillGapAdjustsEachRollAndDoesNotBlockWorkingBelowLevel() {
        assertEquals(8000, HomesteadVoyageWork.successBp(25, 25));
        assertEquals(7200, HomesteadVoyageWork.successBp(15, 25));
        assertEquals(8400, HomesteadVoyageWork.successBp(35, 25));
        assertEquals(500, HomesteadVoyageWork.successBp(1, 150));
        assertEquals(10000, HomesteadVoyageWork.successBp(150, 1));
        var start = context();
        act(start, "VOY_SAIL", "REEDS:SOLO");
        var ctx = new Context(CONTENT, start.progress(), start.stock(), 8L, start.day());
        ctx.progress().put(TRIP + "ROW_2", 1 << (70 - 54));
        ctx.progress().put(TRIP + "SEED", 73);
        var order = trip(ctx).cells().stream().filter(c -> c.id() == 71).findFirst().orElseThrow().challenge();
        assertTrue(order.level() > order.job().trained());
        assertTrue(order.job().successBp() < 8000);
        var begin = request(ctx, "VOY_CELL", "71:PROCESS");
        assertNull(begin.challenge());
        assertTrue(begin.reward().isEmpty());
        assertEquals(0, trip(ctx).work().rounds().size());
        var result = request(later(ctx, order.job().limitMs()), "VOY_CELL", "71:SETTLE").challenge();
        long prev = 0;
        for (var round : result.rounds()) {
            assertEquals(round.drawBp() <= order.job().successBp(), round.success());
            assertEquals(round.success(), round.total() > prev);
            prev = round.total();
        }
        assertEquals(prev >= order.job().goal(), result.won());
    }

    @Test
    void serverTimeLocksTheCellAndWorkStatsUntilTheLastFullRoundEvenAcrossMidnight() {
        var ctx = context();
        act(ctx, "VOY_SAIL", "REEDS:SOLO");
        var work = open(ctx, Kind.WORK);
        var job = work.challenge().job();
        assertEquals(5000, job.perMs());
        var id = work.id();
        var initial = trip(ctx);
        request(ctx, "VOY_CELL", id + ":WORK");
        var early = later(ctx, job.perMs() - 1);
        assertEquals(initial.step(), trip(early).step());
        assertEquals(initial.pack(), trip(early).pack());
        assertTrue(trip(early).work().rounds().isEmpty());
        for (String target : List.of(id + ":WORK", id + ":SETTLE", "9:BOMB", "1:PROCESS"))
            assertThrows(IllegalArgumentException.class, () -> request(early, "VOY_CELL", target));
        assertThrows(IllegalArgumentException.class, () -> request(early, "VOY_LAND", "REEDS"));
        var changed = new Context(CONTENT, ctx.progress(), ctx.stock(), ctx.userId(), ctx.day() + 1,
                ctx.patterns(), HomesteadVoyageChallenge.Hands.BARE, ctx.nowMs() + job.perMs());
        assertEquals(job, open(changed, Kind.WORK).challenge().job());
        assertEquals(1, trip(changed).work().rounds().size());
        var first = trip(changed).work().rounds().getFirst();
        assertTrue(first.baseYield() >= job.minYield() && first.baseYield() <= job.maxYield());
        assertTrue(first.total() >= first.baseYield() + 4 * job.minYield());
        assertEquals(trip(changed).work(), trip(later(ctx, job.perMs())).work());
        var back = later(changed, 240_000);
        assertEquals(0, trip(back).work().nextMs());
        var rounds = trip(back).work().rounds();
        var done = request(back, "VOY_CELL", id + ":SETTLE");
        assertTrue(done.challenge().won());
        assertEquals(rounds, done.challenge().rounds());
        assertNull(trip(back).work());
        assertThrows(IllegalArgumentException.class, () -> request(back, "VOY_CELL", id + ":SETTLE"));
        assertTrue(ctx.progress().keySet().stream().noneMatch(k -> k.startsWith(TRIP + "JOB_")));
    }

    @Test
    void aMissConsumesRealTimeAndMayBeRecoveredOnceAtTheCostOfHealth() {
        var ctx = new Context(CONTENT, new HashMap<>(), new HashMap<>(), 8L, 20000);
        ctx.progress().put("QUAY_WOOD", 1);
        ctx.stock().put("SMALL_TIMBER", 4L);
        act(ctx, "VOY_SAIL", "REEDS:SOLO");
        for (int seed = 1; seed <= 100; seed++) {
            ctx.progress().put(TRIP + "SEED", seed);
            var work = open(ctx, Kind.WORK);
            var id = work.id();
            var job = work.challenge().job();
            assertEquals(10_000, job.perMs());
            request(ctx, "VOY_CELL", id + ":WORK");
            assertThrows(IllegalArgumentException.class, () -> request(ctx, "VOY_PUSH", "" + id));
            var first = later(ctx, job.perMs());
            var roll = trip(first).work().rounds().getFirst();
            if (roll.success()) {
                HomesteadVoyageWork.clear(ctx);
                continue;
            }
            assertEquals(0, roll.total());
            assertEquals(100, trip(first).pack().life());
            request(first, "VOY_PUSH", "" + id);
            assertEquals(98, trip(first).pack().life());
            assertEquals(job.limitMs() + job.perMs(), open(first, Kind.WORK).challenge().job().limitMs());
            assertEquals(roll, trip(first).work().rounds().getFirst());
            assertThrows(IllegalArgumentException.class, () -> request(first, "VOY_PUSH", "" + id));
            assertEquals(98, trip(first).pack().life());
            return;
        }
        fail("No miss found");
    }

    private static Context later(Context ctx, long ms) {
        return new Context(CONTENT, ctx.progress(), ctx.stock(), ctx.userId(), ctx.day(), ctx.patterns(),
                ctx.hands(), ctx.nowMs() + ms);
    }

    private static Cell open(Context ctx, Kind kind) {
        return trip(ctx).cells().stream().filter(c -> !c.done() && c.kind() == kind).findFirst().orElseThrow();
    }

    private static void step(Context ctx) {
        var t = trip(ctx);
        var cell = t.cells().stream().filter(c -> !c.done() && c.id() != END)
                .min(Comparator.comparingInt(c -> c.danger() + (c.kind() == Kind.FIGHT ? 5 : 0))).orElseThrow();
        if (t.pack().life() < 55 && t.pack().tonics() > 0) act(ctx, "VOY_DRINK", t.route());
        else if (t.inns() > 0) {
            var inn = t.cells().stream().filter(c -> c.kind() == Kind.INN && c.done()).findFirst().orElseThrow();
            for (var option : inn.moves()) {
                if (t.pack().coins() + option.coins() < 0) continue;
                if ("REST".equals(option.code()) && t.pack().life() >= 55) continue;
                if (!"REST".equals(option.code()) && "REEDS".equals(t.route())) continue;
                act(ctx, "VOY_CELL", inn.id() + ":" + option.code());
                break;
            }
        }
        String move = cell.moves().getFirst().code();
        act(ctx, "VOY_CELL", cell.id() + ":" + move);
    }

    private static Context context() {
        var gear = new HomesteadDuel.Loadout(null, new com.ihomy.homestead.content.EquipmentDef.Attrs(2000, 1000, 5000),
                HomesteadProfessions.migrate(150, null));
        var hands = new HomesteadVoyageChallenge.Hands(a -> new HomesteadVoyageChallenge.Work(150, 0,
                new HomesteadBonus.Bonus(10000, 0, 0, 0, 40000, 0, 0), HomesteadWorkArts.NONE),
                gear, HomesteadDuel.BattlePlan.NONE);
        var ctx = new Context(CONTENT, new HashMap<>(), new HashMap<>(), 8L, 20000, java.util.Set.of(), hands);
        for (var place : HomesteadRiverside.places()) ctx.progress().put("QUAY_" + place.skill(), 4);
        for (var route : HomesteadVoyageAtlas.ROUTES) route.cost().forEach((item, qty) -> ctx.stock().put(item, qty * 100));
        return ctx;
    }

    private static Trip trip(Context ctx) { return (Trip) HomesteadVoyage.view(ctx).get("trip"); }
    private static Last last(Context ctx) { return (Last) HomesteadVoyage.view(ctx).get("last"); }

    private static Change act(Context ctx, String action, String target) {
        Change begin = request(ctx, action, target);
        if (!"VOY_CELL".equals(action) || HomesteadVoyageWork.active(ctx) == 0) return begin;
        assertNull(begin.challenge());
        return request(later(ctx, 240_000), action, HomesteadVoyageWork.active(ctx) + ":SETTLE");
    }

    private static Change request(Context ctx, String action, String target) {
        Change change = HomesteadRiver.act(ctx, HomesteadRiver.revision(ctx.progress()), ctx.day(), action, target, 1);
        change.cost().forEach((item, qty) -> ctx.stock().merge(item, -qty, Long::sum));
        change.reward().forEach((item, qty) -> ctx.stock().merge(item, qty, Long::sum));
        return change;
    }
}
