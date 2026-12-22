package com.ihomy.homestead.core;

import com.ihomy.homestead.content.RiverDiscipline;

import com.ihomy.homestead.core.HomesteadRiver.Change;
import com.ihomy.homestead.core.HomesteadRiver.Context;
import com.ihomy.homestead.core.HomesteadRiverside.Place;
import com.ihomy.homestead.core.HomesteadVoyageAtlas.Copy;
import com.ihomy.homestead.core.HomesteadVoyageAtlas.Route;
import com.ihomy.homestead.core.HomesteadVoyageBoard.Cell;
import com.ihomy.homestead.core.HomesteadVoyageBoard.Pack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import com.ihomy.homestead.core.HomesteadVoyageShop.Supply;

import static com.ihomy.homestead.core.HomesteadVoyageAtlas.ROUTES;
import static com.ihomy.homestead.core.HomesteadVoyageBoard.*;

public final class HomesteadVoyage {
    private static final String ORDER = TRIP + "ORDER";
    private static final String DELIVERED = TRIP + "DELIVERED";
    private static final int ARRIVED = 1, ASHORE = 2, LOST = 3;
    private static final String SOLO = "SOLO";
    private static final String CARGO = TRIP + "CARGO";
    private static final String CLOSED = TRIP + "CLOSED";
    private static final String SAILED = "VOY_SAILED";
    private static final String FINISHED = "VOY_FINISHED";

    private HomesteadVoyage() {}

    public record Order(int quantity, int tickets, Map<String, Long> cost, int completed, boolean active,
                        boolean delivered, int progress) {}

    static Map<String, Long> orderCost(Route route, Map<String, Long> supply) {
        int tier = route.required() < 4 ? 1 : route.required() < 10 ? 4 : 7;
        String food = "P2_FOOD_T" + tier + "_1";
        String drink = "P2_DRINK_T" + tier + "_1";
        var cost = new LinkedHashMap<>(supply);
        long meals = (long) tier * tier;
        cost.put(food, 2 * meals);
        cost.put(drink, meals);
        return cost;
    }

    private static Order order(Context ctx, Route route) {
        boolean active = ctx.value(ORDER) > 0 && ctx.value(TRIP + route.code()) > 0;
        return new Order(route.capacity() - 1, route.capacity() - 3, orderCost(route, route.cost()),
                ctx.value("VOY_ORDERS_" + route.code()), active, active && ctx.value(DELIVERED) > 0,
                active ? ctx.value(TRIP + "WORK") + ctx.value(TRIP + "EVENT") + ctx.value(TRIP + "FIGHT") : 0);
    }

    public record RouteView(String code, String name, String nameEn, String desc, String descEn,
                            int tier, int inns, int required, int finished, boolean found, String item,
                            int startLevel, int endLevel,
                            Map<String, Long> cost, Map<String, Long> reward, Order order, Commission commission, List<Supply> supplies) {}
    public record Commission(String material, String blueprint, String gear, String gearName, String gearNameEn,
                             String gather, String effect, int bp, String process, String art, String artEn,
                             String bonus, int bonusBp, int progress, int goal, int completed, boolean studied,
                             boolean delivered, boolean pattern) {}

    private static Commission commission(Context ctx, Route route) {
        var d = RiverDiscipline.valueOf(route.code());
        boolean current = ctx.value(TRIP + route.code()) > 0;
        return new Commission(d.material(), d.blueprint(), d.gear(), d.gearName, d.gearNameEn,
                d.gather, d.effect, d.bp, d.process, d.art, d.artEn, d.bonus, d.bonusBp,
                current ? Math.min(d.goal, progress(ctx, d)) : 0, d.goal, ctx.value(d.completed()),
                ctx.value(d.studied()) > 0, current && ctx.value(TRIP + "COMMISSION") > 0,
                ctx.patterns().contains(d.blueprint()));
    }

    private static int progress(Context ctx, RiverDiscipline d) {
        int work = ctx.value(TRIP + "WORK"), fight = ctx.value(TRIP + "FIGHT"), event = ctx.value(TRIP + "EVENT");
        return switch (d) {
            case REEDS -> work;
            case LOOM -> Math.min(1, work) + Math.min(1, fight) + Math.min(1, event);
            case KILN -> work + ctx.value(TRIP + "CHEST");
            case HERON -> event;
            case STARS -> ctx.value(TRIP + "LIGHTS");
            case BELL -> fight;
        };
    }

    public record Crew(String code, String name, String nameEn, String desc, String descEn, int level) {}
    public record JournalPage(String code, String route, String name, String nameEn, String hint, String hintEn,
                              boolean unlocked, String text, String textEn) {}
    public record Trip(String route, String crew, int crewLevel, int step, int steps, int position, int inns,
                       Pack pack, List<Cell> cells, int found, int loads, int shells, List<Integer> rowShifts, String nextKind, int bypassed, HomesteadVoyageWork.Live work) {}
    public record Last(String route, boolean finished, boolean lost, int explored, int found,
                       int tickets, Map<String, Long> loot, int shells, int clearShells, boolean pattern, int patternChance) {}

    public static List<Map<String, String>> materialSources() {
        return ROUTES.stream().map(route -> {
            var d = RiverDiscipline.valueOf(route.code());
            return Map.of("code", route.code(), "name", route.name().zh(), "nameEn", route.name().en(),
                    "material", d.material(), "art", d.art, "artEn", d.artEn);
        }).toList();
    }

    public static Map<String, Object> view(Context ctx) {
        var result = new LinkedHashMap<String, Object>();
        result.put("limit", 1);
        result.put("remaining", usedToday(ctx) > 0 ? 0 : 1);
        result.put("extraPercent", EXTRA_PERCENT);
        result.put("thresholds", JOURNAL);
        result.put("stop", atStop(ctx));
        result.put("sailed", ctx.value(SAILED));
        result.put("finished", ctx.value(FINISHED));
        result.put("stages", stages(ctx));
        result.put("routes", ROUTES.stream().map(route -> {
            int tier = ROUTES.indexOf(route) + 1;
            var line = RiverDiscipline.valueOf(route.code());
            return new RouteView(route.code(), route.name().zh(), route.name().en(),
                    route.description().zh(), route.description().en(), tier, innRings(tier).size(), route.required(),
                    ctx.value(FINISHED + "_" + route.code()), ctx.value("VOY_FOUND_" + route.code()) > 0,
                    route.item(), HomesteadVoyageChallenge.levelAt(line, 1), HomesteadVoyageChallenge.levelAt(line, 12),
                    route.cost(), route.reward(), order(ctx, route), commission(ctx, route),
                    List.of(1, 2, 3).stream().map(n -> HomesteadVoyageShop.supply(route, n)).toList());
        }).toList());
        result.put("crew", HomesteadRiverside.places().stream().map(place -> crew(ctx, place)).toList());
        result.put("pages", pages(ctx));
        Route route = currentRoute(ctx);
        boolean sailing = route != null && ctx.value(CLOSED) == 0;
        result.put("trip", sailing ? trip(ctx, route) : null);
        result.put("last", route != null && !sailing ? new Last(route.code(), ctx.value(CLOSED) == ARRIVED,
                ctx.value(CLOSED) == LOST, new HomesteadVoyageBoard(ctx, route).explored(), ctx.value(TRIP + "FOUND"),
                ctx.value(TRIP + "TICKETS"), loot(ctx, route), ctx.value(TRIP + "SHELLS"), ctx.value(TRIP + "CLEAR_SHELLS"),
                ctx.value(TRIP + "PATTERN") > 0, ctx.value(TRIP + "PATTERN_CHANCE")) : null);
        return result;
    }

    private static int level(Context ctx, Place place) {
        return Math.clamp(ctx.value("QUAY_" + place.skill()), 0, place.stages().size());
    }

    private static int stages(Context ctx) {
        return HomesteadRiverside.places().stream().mapToInt(place -> level(ctx, place)).sum();
    }

    private static Crew crew(Context ctx, Place place) {
        int level = level(ctx, place);
        int strength = Math.max(1, level);
        Copy ability = switch (place.skill()) {
            case "WOOD" -> new Copy("采集多得 " + strength + " 舟钱", "Earn " + strength + " more coins per job");
            case "STONE" -> new Copy("战斗少受 " + strength + " 伤害", "Take " + strength + " less damage per fight");
            case "RANCH" -> new Copy("采集少耗 " + strength + " 气血", "Save up to " + strength + " HP per job");
            case "FORAGE" -> new Copy("加工多得 " + strength + " 舟钱", "Earn " + strength + " more coins per workshop order");
            case "FISHING" -> new Copy("宝箱多得 " + strength + " 舟钱", "Earn " + strength + " more coins per chest");
            case "FARM" -> new Copy("用药多回 " + strength + " 气血", "Recover " + strength + " more HP per tonic");
            default -> throw new IllegalStateException("缺少同行本领");
        };
        return new Crew(place.skill(), place.resident(), place.residentEn(), ability.zh(), ability.en(), level);
    }

    private static List<JournalPage> pages(Context ctx) {
        var entries = new ArrayList<JournalPage>();
        for (Route route : ROUTES) {
            for (int index = 0; index < route.pages().size(); index++) {
                var page = route.pages().get(index);
                boolean unlocked = ctx.value("VOY_PAGE_" + page.code()) > 0;
                int goal = JOURNAL.get(index);
                entries.add(new JournalPage(page.code(), route.code(), page.title().zh(), page.title().en(),
                        "单局完成 " + goal + " 格（不含火雷）", "Clear " + goal + " cells without bombs in one voyage",
                        unlocked, unlocked ? page.text().zh() : "", unlocked ? page.text().en() : ""));
            }
        }
        return entries;
    }

    private static int usedToday(Context ctx) {
        return ctx.value("VOY_DAY") == ctx.day() ? ctx.value("VOY_USED") : 0;
    }

    private static Route currentRoute(Context ctx) {
        return ROUTES.stream().filter(route -> ctx.value(TRIP + route.code()) > 0).findFirst().orElse(null);
    }

    private static Trip trip(Context ctx, Route route) {
        var board = new HomesteadVoyageBoard(ctx, route);
        var crew = HomesteadRiverside.places().stream().map(Place::skill)
                .filter(key -> ctx.value(TRIP + key) > 0).findFirst().orElse(SOLO);
        return new Trip(route.code(), crew, ctx.value(TRIP + crew), board.explored(), END, ctx.value(TRIP + "POSITION"),
                ctx.value(TRIP + "INN"), board.pack(), board.visible(), ctx.value(TRIP + "FOUND"),
                HomesteadVoyageShop.loads(ctx), ctx.value(TRIP + "SHELLS"), board.rowShifts(),
                List.of("WORK", "PROCESS", "FIGHT").stream().filter(k -> ctx.value(TRIP + "CHAIN_" + k) > 0)
                        .findFirst().orElse(""), ctx.value(TRIP + "BYPASS"), board.live());
    }

    // Only the old hold and the delivery are settled here. Chests pay into the yard immediately.
    private static Map<String, Long> loot(Context ctx, Route route) {
        var items = new LinkedHashMap<String, Long>();
        if (ctx.value(CARGO) > 0) items.put(route.item(), (long) ctx.value(CARGO));
        if (ctx.value(CLOSED) == ARRIVED) {
            var supply = HomesteadVoyageShop.supply(route, HomesteadVoyageShop.loads(ctx));
            items.putAll(supply.reward());
            if (ctx.value(TRIP + "COMMISSION") > 0)
                items.put(RiverDiscipline.valueOf(route.code()).material(), (long) supply.material());
        }
        return items;
    }

    public static Change act(Context ctx, String action, String target, int quantity) {
        if (target == null || (!"VOY_SAIL".equals(action) && quantity != 1)) throw new IllegalArgumentException("行舟每次只能选一项");
        Route route = currentRoute(ctx);
        boolean sailing = route != null && ctx.value(CLOSED) == 0;
        if ("VOY_SAIL".equals(action)) {
            if (sailing) throw new IllegalArgumentException("已有一条船在途中");
            return sail(ctx, target, quantity);
        }
        if (!sailing) throw new IllegalArgumentException("请先选择航线出发");
        int active = HomesteadVoyageWork.active(ctx);
        if (active > 0 && "VOY_PUSH".equals(action) && target.equals(Integer.toString(active))) {
            new HomesteadVoyageBoard(ctx, route).push();
            return new Change(Map.of(), Map.of(), "已加一轮工时。", "One more cycle added.");
        }
        if (active > 0 && !("VOY_CELL".equals(action) && target.equals(active + ":SETTLE")))
            throw new IllegalArgumentException("先完成正在进行的工单");
        if ("VOY_LAND".equals(action) && route.code().equals(target)) {
            ctx.progress().put(CLOSED, ASHORE);
            return new Change(Map.of(), loot(ctx, route), "已提前靠岸。", "Moored early.");
        }
        var board = new HomesteadVoyageBoard(ctx, route);
        if ("VOY_DRINK".equals(action) && route.code().equals(target)) {
            board.drink();
            return new Change(Map.of(), Map.of(), "已服用伤药。", "Tonic used.");
        }
        if (!"VOY_CELL".equals(action) || !target.matches("[0-9]{1,2}:[A-Z]+"))
            throw new IllegalArgumentException("请选择相邻水域");
        int id = Integer.parseInt(target.substring(0, target.indexOf(':')));
        var result = board.resolve(id, target.substring(target.indexOf(':') + 1));
        if (HomesteadVoyageWork.active(ctx) > 0)
            return new Change(Map.of(), Map.of(), "已开工。", "Work started.");
        int found = result.found();
        var report = result.challenge();
        if (board.pack().life() == 0) {
            ctx.progress().put(CLOSED, LOST);
            return new Change(Map.of(), loot(ctx, route), "气血耗尽，船队已返航。", "Out of health. The crew turned back.", null, report);
        }
        if (report != null && !report.won()) {
            return new Change(Map.of(), Map.of(), "挑战未过，可以整备后重试。", "Challenge failed. Regroup and retry.", null, report);
        }
        for (int i = 0; i < JOURNAL.size(); i++) {
            if (board.explored() - ctx.value(TRIP + "BYPASS") >= JOURNAL.get(i)
                    && ctx.progress().putIfAbsent("VOY_PAGE_" + route.pages().get(i).code(), 1) == null)
                ctx.progress().merge("VOY_PAGES", 1, Integer::sum);
        }
        if (found > 0 || id == END) HomesteadVoyageShop.credit(ctx, route, id);
        if (id == END) return finish(ctx, route);
        if (report != null) return new Change(Map.of(), report.loot(), "水路已通。", "Passage cleared.", null, report);
        return new Change(Map.of(), found > 0 ? Map.of(route.item(), (long) found) : Map.of(),
                "水路已更新。", "Course updated.");
    }

    static boolean atStop(Context ctx) {
        return ctx.value(TRIP + "INN") > 0 && ctx.value(CLOSED) == 0 && currentRoute(ctx) != null;
    }

    private static Change sail(Context ctx, String target, int loads) {
        String[] parts = target.split(":", -1);
        boolean order = parts.length == 3 && "ORDER".equals(parts[2]);
        if (parts.length != 2 && !order) throw new IllegalArgumentException("请选择航线和同行人");
        Route route = ROUTES.stream().filter(row -> row.code().equals(parts[0])).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("没有这条航线"));
        if (ctx.value("QUAY_WOOD") < 1) throw new IllegalArgumentException("先建好乌篷船坞");
        int index = ROUTES.indexOf(route);
        if (index > 0 && ctx.value(FINISHED + "_" + route.code()) == 0
                && ctx.value(FINISHED + "_" + ROUTES.get(index - 1).code()) == 0)
            throw new IllegalArgumentException("请先抵达上一条航线的终点");
        if (order) {
            if (ctx.value(FINISHED + "_" + route.code()) == 0) throw new IllegalArgumentException("先完整走完这条航线再承运");
        }
        if (route.required() > stages(ctx)) throw new IllegalArgumentException("请先建设渡口");
        if (usedToday(ctx) > 0) throw new IllegalArgumentException("今日航次已用完");
        int level = 0;
        if (!SOLO.equals(parts[1])) {
            Place place = HomesteadRiverside.places().stream().filter(row -> row.skill().equals(parts[1])).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("没有这位同行人"));
            level = level(ctx, place);
            if (level == 0) throw new IllegalArgumentException("请先结识这位同行人");
        }
        var progress = ctx.progress();
        progress.keySet().removeIf(key -> key.startsWith(TRIP));
        var supply = HomesteadVoyageShop.supply(route, loads);
        HomesteadVoyageShop.embark(ctx, loads);
        if (order) progress.put(ORDER, 1);
        progress.put(TRIP + route.code(), 1);
        if (level > 0) progress.put(TRIP + parts[1], level);
        progress.put(TRIP + "RAPIDS", 1);
        progress.put(TRIP + "SEED", ThreadLocalRandom.current().nextInt(1, Integer.MAX_VALUE));
        progress.put("VOY_DAY", ctx.day());
        progress.put("VOY_USED", 1);
        progress.merge(SAILED, 1, Integer::sum);
        return new Change(order ? supply.orderCost() : supply.cost(), Map.of(),
                "解缆出发，" + route.name().zh() + "。", "Cast off for " + route.name().en() + ".");
    }

    private static Change finish(Context ctx, Route route) {
        var progress = ctx.progress();
        progress.put(CLOSED, ARRIVED);
        var discipline = RiverDiscipline.valueOf(route.code());
        String blueprint = null;
        if (progress(ctx, discipline) >= discipline.goal) {
            progress.merge(discipline.completed(), 1, Math::addExact);
            progress.put(TRIP + "COMMISSION", 1);
            blueprint = HomesteadVoyageShop.drawPattern(ctx, route, discipline.blueprint());
        }
        progress.merge(FINISHED, 1, Integer::sum);
        int tickets = progress.merge(FINISHED + "_" + route.code(), 1, Integer::sum) == 1 ? 6 : 0;
        var order = order(ctx, route);
        if (order.active() && order.progress() >= order.quantity()) {
            tickets += order.tickets();
            progress.merge("VOY_ORDERS_" + route.code(), 1, Math::addExact);
            progress.put(DELIVERED, 1);
        }
        progress.put(TRIP + "TICKETS", tickets);
        progress.merge("FERRY_TICKETS", tickets, Math::addExact);
        return new Change(Map.of(), loot(ctx, route), "已抵达终点。", "Arrived.", blueprint);
    }
}
