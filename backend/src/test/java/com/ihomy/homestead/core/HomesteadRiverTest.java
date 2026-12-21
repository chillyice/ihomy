package com.ihomy.homestead.core;

import com.ihomy.homestead.HomesteadConst;
import com.ihomy.homestead.content.HomesteadContent;
import com.ihomy.homestead.core.HomesteadRiver.Context;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class HomesteadRiverTest {
    private static final HomesteadContent CONTENT = new HomesteadContent();
    private static final String CARGO = "P2_WOOD_T7_CARE_ITEM";
    private final Map<String, Integer> progress = new HashMap<>();
    private final Map<String, Long> stock = new HashMap<>();
    private final Context ctx = new Context(CONTENT, progress, stock, 7L, 20801);

    @Test
    void allSuppliesHaveAPortAndDailyCapacityIsSharedAcrossTiers() {
        var ports = (List<?>) HomesteadRiver.view(ctx).get("wharves");
        var goods = ports.stream().map(HomesteadRiver.Wharf.class::cast).flatMap(port -> port.cargo().stream()).toList();
        assertEquals(162, goods.stream().map(HomesteadRiver.Cargo::item).distinct().count());
        assertTrue(goods.stream().allMatch(row -> CONTENT.item(row.item()) != null));
        stock.put(CARGO, 80_000L);
        assertThrows(IllegalArgumentException.class, () -> send(ctx, 0, CARGO, 1));
        progress.put("QUAY_WOOD", 3);
        assertThrows(IllegalArgumentException.class, () -> send(ctx, 0, CARGO, 9));
        var cargo = goods.stream().filter(row -> row.item().equals(CARGO)).findFirst().orElseThrow();
        assertEquals(Map.of(CARGO, 4480L), send(ctx, 0, CARGO, 8).cost());
        assertEquals(8 * cargo.price(), ctx.value("FERRY_TICKETS"));
        assertThrows(IllegalArgumentException.class, () -> send(ctx, 0, CARGO, 1));
        stock.put("P2_WOOD_T1_FIELD_ITEM", 48L);
        assertThrows(IllegalArgumentException.class, () -> send(ctx, 1, "P2_WOOD_T1_FIELD_ITEM", 1));
        progress.put("VOY_PAGES", 1);
        send(ctx, 1, "P2_WOOD_T1_FIELD_ITEM", 1);
        var tomorrow = new Context(CONTENT, progress, stock, 7L, ctx.day() + 1);
        assertThrows(IllegalArgumentException.class, () -> HomesteadRiver.act(tomorrow, 2, ctx.day(), "FERRY_SEND", CARGO, 1));
        send(tomorrow, 2, CARGO, 9);
        assertEquals(3, HomesteadRiver.revision(progress));
    }

    private HomesteadRiver.Change send(Context visit, int version, String code, int qty) {
        return HomesteadRiver.act(visit, version, visit.day(), "FERRY_SEND", code, qty);
    }

    @Test
    void aFullLateGameHoldUsesAccumulatedStockAndStillConsumesDailySlots() {
        progress.put("QUAY_WOOD", 3);
        String item = "P2_WOOD_T9_CARE_ITEM";
        var job = CONTENT.action("P2_WOOD_T9_CARE");
        long quantity = 2160 * job.yields().getFirst().qty();
        stock.put(item, quantity);
        assertEquals(Map.of(item, quantity), send(ctx, 0, item, 8).cost());
        assertTrue(ctx.value("FERRY_TICKETS") >= 72);
        assertThrows(IllegalArgumentException.class, () -> send(ctx, 1, item, 1));
    }

    @Test
    void noPartialChangesOnMissingCargoOrRewardOverflow() {
        progress.put("QUAY_WOOD", 4);
        progress.put("FERRY_TICKETS", 12);
        var original = Map.copyOf(progress);
        stock.put(CARGO, 559L);
        stock.put("REPAIR_STONE", HomesteadConst.MAX_ITEM_QTY);
        assertThrows(IllegalArgumentException.class, () -> send(ctx, 0, CARGO, 1));
        assertThrows(IllegalArgumentException.class, () -> act(0, "FERRY_BUY", "REPAIR_STONE"));
        assertThrows(IllegalArgumentException.class, () -> act(0, "FERRY_BUY", "TASK_CRYSTAL"));
        assertEquals(original, progress);
        stock.clear();
        assertEquals(Map.of("REPAIR_STONE", 1L), act(0, "FERRY_BUY", "REPAIR_STONE").reward());
        assertEquals(6, ctx.value("FERRY_TICKETS"));
    }

    @Test
    void stampsRequireBothStoriesAndJournalPagesAndOnlyOneApplies() {
        progress.put("VOY_FINISHED_REEDS", 1);
        progress.put("FERRY_TICKETS", 24);
        assertThrows(IllegalArgumentException.class, () -> act(0, "FERRY_STAMP", "WOOD"));
        progress.put("QUAY_WOOD", 2);
        progress.put("QUAY_RANCH", 1);
        act(0, "FERRY_STAMP", "WOOD");
        assertEquals(500, HomesteadRiver.bonus(progress, "WOOD", "GATHER").speedBp());
        assertThrows(IllegalArgumentException.class, () -> act(1, "FERRY_STAMP", "RANCH"));
        progress.put("VOY_PAGES", 2);
        act(1, "FERRY_STAMP", "RANCH");
        assertEquals(100, HomesteadRiver.bonus(progress, "WOOD", "GATHER").speedBp());
        assertEquals(400, HomesteadRiver.bonus(progress, "SMITH", "REFINE").saveBp());
        assertEquals(400, HomesteadRiver.bonus(progress, "CRAFT", "PROCESS").saveBp());
        assertEquals(HomesteadBonus.NONE, HomesteadRiver.bonus(progress, null, "COMBAT"));
        act(2, "FERRY_STAMP", "WOOD");
        assertEquals(0, ctx.value("FERRY_TICKETS"));
        assertEquals(0, HomesteadRiver.bonus(progress, "CRAFT", "PROCESS").saveBp());
    }

    private HomesteadRiver.Change act(int revision, String action, String target) {
        return HomesteadRiver.act(ctx, revision, ctx.day(), action, target, 1);
    }
}
