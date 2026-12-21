package com.ihomy.homestead.core;

import com.ihomy.homestead.content.RiverDiscipline;
import com.ihomy.homestead.core.HomesteadRiver.Change;
import com.ihomy.homestead.core.HomesteadRiver.Context;
import com.ihomy.homestead.core.HomesteadVoyageAtlas.Route;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.ihomy.homestead.core.HomesteadVoyageBoard.TRIP;

/** Shells are earned at sea only. A voyage keeps the ranks it had when it set sail. */
public final class HomesteadVoyageShop {
    private static final String PURSE = "VOY_SHELLS";
    private static final List<Integer> PRICES = List.of(3, 6, 10, 15, 21);

    enum Trait {
        HEALTH(8), GUARD(1), TONIC(3), CAMP(3),
        LABOR(1), LEARNING(1), SCOUT(2), POWDER(2),
        FORGE(1), BOUNTY(1), SALVAGE(2), MOOR(2);

        final int amount;
        Trait(int amount) { this.amount = amount; }
        String key() { return "VOY_RANK_" + name(); }
        int rank(Context ctx) { return Math.clamp(ctx.value(key()), 0, PRICES.size()); }
        int bonus(Context ctx) { return ctx.value(TRIP + key()) * amount; }
    }

    record Offer(String code, int rank, int max, int amount, int price) {}
    record Trade(String code, int price, int amount, int remaining) {}
    record Store(int shells, List<Offer> offers, List<Trade> trades, List<Trade> materials) {}

    private enum Provision {
        TONICS(2, 1), BOMBS(3, 1), COINS(5, 15);

        final int price, amount;
        Provision(int price, int amount) { this.price = price; this.amount = amount; }
        String used() { return TRIP + "BOUGHT_" + name(); }
        int remaining(Context ctx) {
            return HomesteadVoyage.atStop(ctx) ? Math.max(0, ctx.value(TRIP + "INN") - ctx.value(used())) : 0;
        }
    }
    public record Supply(int loads, Map<String, Long> cost, Map<String, Long> orderCost, Map<String, Long> reward,
                  int material, int patternPercent, int chestPercent, int chestShells, int clearPercent, int clearShells) {}

    private HomesteadVoyageShop() {}

    static Store view(Context ctx) {
        return new Store(ctx.value(PURSE), Arrays.stream(Trait.values()).map(trait -> {
            int rank = trait.rank(ctx);
            return new Offer(trait.name(), rank, PRICES.size(), trait.amount,
                    rank == PRICES.size() ? 0 : PRICES.get(rank));
        }).toList(), Arrays.stream(Provision.values())
                .map(p -> new Trade(p.name(), p.price, p.amount, p.remaining(ctx))).toList(),
                Arrays.stream(RiverDiscipline.values()).filter(d -> ctx.value(d.completed()) > 0)
                        .map(d -> new Trade(d.material(), materialPrice(d), 1, -1)).toList());
    }

    private static int materialPrice(RiverDiscipline d) { return 5 + d.ordinal(); }

    private static void spend(Context ctx, int price) {
        if (ctx.value(PURSE) < price) throw new IllegalArgumentException("渡贝不足");
        ctx.progress().put(PURSE, ctx.value(PURSE) - price);
    }

    static Change exchange(Context ctx, String target, int quantity) {
        if (ctx.value("QUAY_WOOD") < 1 || quantity != 1) throw new IllegalArgumentException("每次兑换一份");
        for (var p : Provision.values()) {
            if (!p.name().equals(target)) continue;
            if (p.remaining(ctx) <= 0) throw new IllegalArgumentException("请先停靠新的驿站");
            spend(ctx, p.price);
            ctx.progress().merge(p.used(), 1, Math::addExact);
            ctx.progress().merge(TRIP + p.name(), p.amount, Math::addExact);
            return new Change(Map.of(), Map.of(), "补给已送上船，仅本次行舟可用。", "Provisions delivered for this voyage.");
        }
        for (var d : RiverDiscipline.values()) {
            if (!d.material().equals(target) || ctx.value(d.completed()) == 0) continue;
            spend(ctx, materialPrice(d));
            return new Change(Map.of(), Map.of(target, 1L), "专属素材已收入仓库。", "Route material added to storage.");
        }
        throw new IllegalArgumentException("请先完成对应的航线委托");
    }

    static Change buy(Context ctx, String target, int quantity) {
        if (ctx.value("QUAY_WOOD") < 1 || quantity != 1) throw new IllegalArgumentException("请先建好船坞，每次提升一级");
        var trait = Arrays.stream(Trait.values()).filter(row -> row.name().equals(target)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("没有这项行舟本领"));
        int rank = trait.rank(ctx);
        if (rank == PRICES.size()) throw new IllegalArgumentException("该本领已满级");
        int price = PRICES.get(rank);
        spend(ctx, price);
        ctx.progress().put(trait.key(), rank + 1);
        return new Change(Map.of(), Map.of(), "花费 " + price + " 渡贝，永久提升一级，下次启航生效。",
                "Spent " + price + " shells. Permanent upgrade applies from the next departure.");
    }

    static void embark(Context ctx, int loads) {
        ctx.progress().put(TRIP + "LOADS", loads);
        for (var trait : Trait.values()) {
            int rank = trait.rank(ctx);
            if (rank > 0) ctx.progress().put(TRIP + trait.key(), rank);
        }
    }

    static int loads(Context ctx) { return Math.max(1, ctx.value(TRIP + "LOADS")); }

    private static Map<String, Long> scale(Map<String, Long> items, int multiple) {
        var result = new LinkedHashMap<String, Long>();
        items.forEach((code, qty) -> result.put(code, Math.multiplyExact(qty, multiple)));
        return result;
    }

    static Supply supply(Route route, int loads) {
        if (loads < 1 || loads > 3) throw new IllegalArgumentException("请选择一至三份物资");
        int tier = HomesteadVoyageAtlas.ROUTES.indexOf(route) + 1;
        int chance = 10 + loads * 10;
        var cost = scale(route.cost(), loads);
        return new Supply(loads, cost, HomesteadVoyage.orderCost(route, cost),
                scale(route.reward(), loads), 1 + loads, chance, 35, (tier + 1) / 2, 75, tier + 2 * loads);
    }

    // Separate streams keep rewards stable on retry without consuming the layout generator.
    private static boolean hit(Context ctx, String key, int chance) {
        long seed = HomesteadLoot.base(ctx.userId(), "VOY_" + key + "_" + ctx.value(TRIP + "SEED"), ctx.value("VOY_SAILED"));
        return Long.remainderUnsigned(seed, 100) < chance;
    }

    static void credit(Context ctx, Route route, int cell) {
        var offer = supply(route, loads(ctx));
        boolean clear = cell == HomesteadVoyageBoard.END;
        if (!hit(ctx, "SHELL_" + cell, clear ? offer.clearPercent() : offer.chestPercent())) return;
        int count = clear ? offer.clearShells() : offer.chestShells();
        ctx.progress().merge(PURSE, count, Math::addExact);
        ctx.progress().merge(TRIP + "SHELLS", count, Math::addExact);
        if (clear) ctx.progress().put(TRIP + "CLEAR_SHELLS", count);
    }

    static String drawPattern(Context ctx, Route route, String blueprint) {
        if (ctx.patterns().contains(blueprint)) return null;
        int chance = supply(route, loads(ctx)).patternPercent();
        ctx.progress().put(TRIP + "PATTERN_CHANCE", chance);
        if (!hit(ctx, "PATTERN_" + route.code(), chance)) return null;
        ctx.progress().put(TRIP + "PATTERN", 1);
        return blueprint;
    }
}
