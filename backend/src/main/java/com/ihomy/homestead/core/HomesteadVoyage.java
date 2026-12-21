package com.ihomy.homestead.core;

import com.ihomy.homestead.content.RiverDiscipline;

import com.ihomy.homestead.core.HomesteadRiver.Change;
import com.ihomy.homestead.core.HomesteadRiver.Context;
import com.ihomy.homestead.core.HomesteadRiverside.Place;
import com.ihomy.homestead.core.HomesteadVoyageAtlas.Copy;
import com.ihomy.homestead.core.HomesteadVoyageAtlas.Route;
import com.ihomy.homestead.core.HomesteadVoyageAtlas.Scene;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.ihomy.homestead.core.HomesteadVoyageAtlas.ROUTES;

public final class HomesteadVoyage {
    private static final String TRIP = "VOY_TRIP_";
    private static final String ORDER = TRIP + "ORDER";
    private static final String DELIVERED = TRIP + "DELIVERED";

    public record Order(int steps, int quantity, int tickets, Map<String, Long> cost,
                        int completed, boolean active, boolean delivered, boolean provisioned) {}

    /** 承运在原航线中段插入两次靠泊。旧航次没有 ORDER 标记，途中更新也不会改写原来的航段。 */
    private static Route commission(Route route) {
        int tier = route.required() < 4 ? 1 : route.required() < 10 ? 4 : 7;
        String food = "P2_FOOD_T" + tier + "_1";
        String drink = "P2_DRINK_T" + tier + "_1";
        var cost = new LinkedHashMap<>(route.cost());
        cost.put(food, 2L);
        cost.put(drink, 1L);
        var scenes = new ArrayList<Scene>();
        scenes.add(new Scene(new Copy("风歇渡", "Becalmed"),
                new Copy("逆流把粮船困在了浅滩。岸上的纤夫愿意帮忙，但他们已经饿了一整夜。",
                        "A grain barge is stuck in the shallows. The tow crew have worked all night without food."),
                new Copy("等水涨，顺带一筐", "Wait for the tide"),
                new Copy("趁回流拖船", "Tow against the current"),
                new Copy("分饭，请纤夫搭把手", "Feed the tow crew"), food));
        scenes.add(new Scene(new Copy("雾钟栈桥", "Fogbell Pier"),
                new Copy("雾里传来两次钟声，盲眼的摆渡人能认出回声。他想用航道消息换一壶喝的。",
                        "The ferryman can read the double echo in the fog. He offers directions in exchange for a drink."),
                new Copy("沿栈桥摸索", "Follow the pier"),
                new Copy("循钟声穿雾", "Run through the fog"),
                new Copy("送饮问路", "Share a drink for directions"), drink));
        scenes.addAll(route.downstream());
        return new Route(route.code(), route.name(), route.description(), route.required(), route.capacity(), route.item(),
                Map.copyOf(cost), route.reward(), route.departure(), route.forks(), scenes, route.pages());
    }

    private static Order order(Context ctx, Route base) {
        var route = commission(base);
        boolean active = ctx.value(ORDER) > 0 && ctx.value(TRIP + base.code()) > 0;
        return new Order(route.steps(), base.capacity() - 1, base.capacity() - 3, route.cost(),
                ctx.value("VOY_ORDERS_" + base.code()), active, active && ctx.value(DELIVERED) > 0,
                active && ctx.value(TRIP + "AIDED") > 0);
    }

    private static final int DAILY_LIMIT = 3;
    private static final int ARRIVED = 1;
    private static final int ASHORE = 2;
    private static final String SOLO = "SOLO";
    private static final String CARGO = TRIP + "CARGO";
    private static final String CLOSED = TRIP + "CLOSED";
    private static final String STEP = TRIP + "STEP";
    private static final String SAILED = "VOY_SAILED";
    private static final String FINISHED = "VOY_FINISHED";
    private static final List<Weather> WEATHER = List.of(
            new Weather("水静风轻", "Calm waters", 25, 3, 2),
            new Weather("薄雾漫江", "River mist", 35, 4, 3),
            new Weather("急雨涨潮", "Rising squall", 45, 5, 4));

    private HomesteadVoyage() {}

    public record RouteView(String code, String name, String nameEn, String desc, String descEn,
                            int steps, int required, int finished, String item, Map<String, Long> cost,
                            Map<String, Long> reward, Order order, Commission commission) {}
    public record Commission(String material, String blueprint, String gear, String gearName, String gearNameEn,
                             String gather, String effect, int bp, String process, String art, String artEn,
                             String bonus, int bonusBp, int progress, int goal, int completed, boolean studied,
                             boolean delivered) {}

    private static Commission commission(Context ctx, Route route) {
        var d = RiverDiscipline.valueOf(route.code());
        boolean current = ctx.value(TRIP + route.code()) > 0;
        return new Commission(d.material(), d.blueprint(), d.gear(), d.gearName, d.gearNameEn,
                d.gather, d.effect, d.bp, d.process, d.art, d.artEn, d.bonus, d.bonusBp,
                current ? Math.min(d.goal, progress(ctx, d)) : 0, d.goal, ctx.value(d.completed()),
                ctx.value(d.studied()) > 0, current && ctx.value(TRIP + "COMMISSION") > 0);
    }

    private static int progress(Context ctx, RiverDiscipline d) {
        int mask = 0, aided = 0, daring = 0;
        for (int step = 1; step < ctx.value(STEP); step++) {
            int pick = ctx.value(TRIP + "PICK_" + step);
            mask |= 1 << pick;
            if (pick == 2) aided++;
            if (pick == 1 && ctx.value(TRIP + "MISS_" + step) == 0) daring++;
        }
        return switch (d) {
            case REEDS -> ctx.value(TRIP + "REST") == 2 ? 1 : 0;
            case LOOM -> Integer.bitCount(mask);
            case KILN -> ctx.value(TRIP + "PEAK");
            case HERON -> aided;
            case STARS -> ctx.value(TRIP + "LIGHTS");
            case BELL -> daring;
        };
    }
    public record Crew(String code, String name, String nameEn, String desc, String descEn, int level) {}
    public record JournalPage(String code, String route, String name, String nameEn, String hint, String hintEn,
                              boolean unlocked, String text, String textEn) {}
    public record Line(String text, String textEn) {}
    public record Choice(String code, String name, String nameEn, String desc, String descEn,
                         Map<String, Long> cost, int risk, int gain, int loss, String page) {}
    public record Trip(String route, String crew, int crewLevel, int step, int steps, String weather, String weatherEn,
                       String title, String titleEn, String text, String textEn, String item, int cargo, int capacity,
                       Map<String, Long> loot, List<Choice> choices, List<Line> history) {}
    public record Last(String route, String crew, int crewLevel, boolean finished, List<Line> history,
                       String page, Map<String, Long> loot) {}
    private record Weather(String name, String nameEn, int risk, int gain, int loss) {}
    private record Companion(String skill, int level) {
        int bonus(String code) {
            return skill.equals(code) ? level : 0;
        }
    }

    public static List<Map<String, String>> materialSources() {
        return ROUTES.stream().map(route -> {
            var d = RiverDiscipline.valueOf(route.code());
            return Map.of("code", route.code(), "name", route.name().zh(), "nameEn", route.name().en(),
                    "material", d.material(), "art", d.art, "artEn", d.artEn);
        }).toList();
    }

    public static Map<String, Object> view(Context ctx) {
        var result = new LinkedHashMap<String, Object>();
        result.put("limit", DAILY_LIMIT);
        result.put("stop", atStop(ctx));
        result.put("rested", ctx.value(TRIP + "REST") > 0);
        result.put("remaining", DAILY_LIMIT - usedToday(ctx));
        result.put("sailed", ctx.value(SAILED));
        result.put("finished", ctx.value(FINISHED));
        result.put("stages", stages(ctx));
        result.put("routes", ROUTES.stream().map(route -> new RouteView(route.code(), route.name().zh(), route.name().en(),
                route.description().zh(), route.description().en(), route.steps(), route.required(),
                ctx.value(FINISHED + "_" + route.code()), route.item(), route.cost(), route.reward(), order(ctx, route), commission(ctx, route))).toList());
        result.put("crew", HomesteadRiverside.places().stream().map(place -> crew(ctx, place)).toList());
        result.put("pages", pages(ctx));
        Route route = currentRoute(ctx);
        result.put("trip", route != null && ctx.value(CLOSED) == 0 ? trip(ctx, route) : null);
        result.put("last", route != null && ctx.value(CLOSED) != 0 ? last(ctx, route) : null);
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
            case "WOOD" -> new Copy("加固货舱，多装 " + strength + " 件。", "Brace the hold for " + strength + " more cargo.");
            case "STONE" -> new Copy("涉险成功多捞 " + strength + " 件。", "Gain " + strength + " extra cargo on a successful gamble.");
            case "RANCH" -> new Copy("系紧篷布，失手少掉 " + strength + " 件。", "Secure up to " + strength + " cargo on each mishap.");
            case "FORAGE" -> new Copy("灯下装货，借物相助多得 " + strength + " 件。", "Gain " + strength + " extra cargo on supplied choices.");
            case "FISHING" -> new Copy("识水势，失手率降低 " + 5 * strength + " 个百分点。",
                    "Read the current to reduce risk by " + 5 * strength + " percentage points.");
            case "FARM" -> new Copy("禾娘用餐食换物，前 " + strength + " 次借物相助免耗。",
                    "Madam He trades meals for supplies on your first " + strength + " aided choices.");
            default -> throw new IllegalStateException("缺少同行本领");
        };
        return new Crew(place.skill(), place.resident(), place.residentEn(), ability.zh(), ability.en(), level);
    }

    private static List<JournalPage> pages(Context ctx) {
        var entries = new ArrayList<JournalPage>();
        for (Route route : ROUTES) {
            Scene end = route.downstream().getLast();
            var endings = List.of(end.steady(), end.daring(), end.aided());
            for (int index = 0; index < route.pages().size(); index++) {
                var page = route.pages().get(index);
                boolean unlocked = ctx.value("VOY_PAGE_" + page.code()) > 0;
                Copy hint = endings.get(index);
                entries.add(new JournalPage(page.code(), route.code(), page.title().zh(), page.title().en(),
                        "末段成功「" + hint.zh() + "」", "Succeed at “" + hint.en() + "” on the last leg",
                        unlocked, unlocked ? page.text().zh() : "", unlocked ? page.text().en() : ""));
            }
        }
        return entries;
    }

    private static int usedToday(Context ctx) {
        return ctx.value("VOY_DAY") == ctx.day() ? ctx.value("VOY_USED") : 0;
    }

    private static Route currentRoute(Context ctx) {
        return ROUTES.stream().filter(route -> ctx.value(TRIP + route.code()) > 0)
                .map(route -> ctx.value(ORDER) > 0 ? commission(route) : route).findFirst().orElse(null);
    }

    private static Companion companion(Context ctx) {
        for (Place place : HomesteadRiverside.places()) {
            int level = ctx.value(TRIP + place.skill());
            if (level > 0) return new Companion(place.skill(), level);
        }
        return new Companion(SOLO, 0);
    }

    private static int roll(Context ctx, String group, int bound) {
        long seed = HomesteadLoot.base(ctx.userId(), group + ":" + ctx.value(STEP), ctx.value(SAILED));
        return (int) Long.remainderUnsigned(seed, bound);
    }

    private static Trip trip(Context ctx, Route route) {
        Companion companion = companion(ctx);
        Weather weather = WEATHER.get(roll(ctx, "VOY_WEATHER", WEATHER.size()));
        int step = ctx.value(STEP);
        Scene scene = route.scene(step, ctx.value(TRIP + "FORK"));
        int capacity = route.capacity() + companion.bonus("WOOD");
        int cargo = ctx.value(CARGO);
        var choices = new ArrayList<Choice>();
        List<Copy> names = List.of(scene.steady(), scene.daring(), scene.aided());
        int risk = ctx.value(TRIP + "REST") == 1 ? 0 : weather.risk() - companion.bonus("FISHING") * 5;
        int loss = Math.max(0, weather.loss() - companion.bonus("RANCH"));
        boolean hosted = companion.bonus("FARM") > ctx.value(TRIP + "HOSTED");
        for (int index = 0; index < names.size(); index++) {
            Copy name = names.get(index);
            Copy desc;
            int gain;
            boolean gamble = index == 1;
            if (gamble) {
                desc = new Copy("涉险打捞", "Take a chance");
                gain = weather.gain() + companion.bonus("STONE");
            } else if (index == 2) {
                desc = hosted ? new Copy("禾娘备物", "Madam He provides") : new Copy("借物相助", "Use supplies");
                gain = 3 + companion.bonus("FORAGE");
            } else {
                desc = new Copy("稳妥通行", "Take it slowly");
                gain = 1;
            }
            if (step == 1) {
                Copy next = route.forks().get(index).title();
                desc = new Copy(desc.zh() + " · 前往" + next.zh(), desc.en() + " · Next stop: " + next.en());
            }
            String code = ctx.value(SAILED) + ":" + step + ":" + index;
            String page = step == route.steps() ? route.pages().get(index).code() : "";
            choices.add(new Choice(code, name.zh(), name.en(), desc.zh(), desc.en(),
                    index == 2 && !hosted ? Map.of(scene.supply(), 1L) : Map.of(),
                    gamble ? risk : 0, Math.min(gain, capacity - cargo), gamble ? Math.min(cargo, loss) : 0, page));
        }
        return new Trip(route.code(), companion.skill(), companion.level(), step, route.steps(),
                weather.name(), weather.nameEn(), scene.title().zh(), scene.title().en(), scene.text().zh(), scene.text().en(),
                route.item(), cargo, capacity, loot(ctx, route), choices, history(ctx, route));
    }

    private static List<Line> history(Context ctx, Route route) {
        var lines = new ArrayList<Line>();
        for (int step = 1; step < ctx.value(STEP); step++) {
            var scene = route.scene(step, ctx.value(TRIP + "FORK"));
            int choice = ctx.value(TRIP + "PICK_" + step);
            Copy name = List.of(scene.steady(), scene.daring(), scene.aided()).get(choice);
            int delta = ctx.value(TRIP + "DELTA_" + step);
            boolean lost = ctx.value(TRIP + "MISS_" + step) > 0;
            lines.add(new Line(scene.title().zh() + " · " + name.zh() + (lost ? "失手，失去 " : "，收获 ") + Math.abs(delta) + " 件",
                    scene.title().en() + " · " + name.en() + (lost ? " · Mishap, lost " : " · Gained ") + Math.abs(delta) + " cargo"));
        }
        return lines;
    }

    private static Map<String, Long> loot(Context ctx, Route route) {
        var items = new LinkedHashMap<String, Long>();
        if (ctx.value(CARGO) > 0) items.put(route.item(), (long) ctx.value(CARGO));
        if (ctx.value(CLOSED) == ARRIVED) items.putAll(route.reward());
        if (ctx.value(TRIP + "COMMISSION") > 0) items.put(RiverDiscipline.valueOf(route.code()).material(), 2L);
        return items;
    }

    private static Last last(Context ctx, Route route) {
        Companion companion = companion(ctx);
        int page = ctx.value(TRIP + "PAGE");
        return new Last(route.code(), companion.skill(), companion.level(), ctx.value(CLOSED) == ARRIVED,
                history(ctx, route), page > 0 ? route.pages().get(page - 1).code() : "", loot(ctx, route));
    }

    public static Change act(Context ctx, String action, String target, int quantity) {
        if (quantity != 1 || target == null) throw new IllegalArgumentException("行舟每次只能选一项");
        Route route = currentRoute(ctx);
        boolean sailing = route != null && ctx.value(CLOSED) == 0;
        if ("VOY_SAIL".equals(action)) {
            if (sailing) throw new IllegalArgumentException("已有一条船在途中");
            return sail(ctx, target);
        }
        if (!sailing) throw new IllegalArgumentException("请先选择航线出发");
        if ("VOY_REST".equals(action) && atStop(ctx) && ctx.value(TRIP + "REST") == 0 && route.code().equals(target)) {
            ctx.progress().put(TRIP + "REST", 1);
            return new Change(Map.of(), Map.of(), "驿站歇脚，下一次涉险有船夫护航。", "Rested. The ferryman guards your next risk.");
        }
        if ("VOY_CHOOSE".equals(action)) return choose(ctx, route, target);
        if ("VOY_LAND".equals(action) && route.code().equals(target)) {
            ctx.progress().put(CLOSED, ASHORE);
            return new Change(Map.of(), loot(ctx, route), "已提前靠岸，船货入库。", "Moored early. Cargo unloaded.");
        }
        throw new IllegalArgumentException("没有这项行舟操作");
    }

    static boolean atStop(Context ctx) {
        return ctx.value(STEP) == 2 && ctx.value(CLOSED) == 0 && currentRoute(ctx) != null;
    }

    private static Change sail(Context ctx, String target) {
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
            route = commission(route);
        }
        if (route.required() > stages(ctx)) throw new IllegalArgumentException("请先建设渡口");
        int used = usedToday(ctx);
        if (used >= DAILY_LIMIT) throw new IllegalArgumentException("今日航次已用完");
        int level = 0;
        if (!SOLO.equals(parts[1])) {
            Place place = HomesteadRiverside.places().stream().filter(row -> row.skill().equals(parts[1])).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("没有这位同行人"));
            level = level(ctx, place);
            if (level == 0) throw new IllegalArgumentException("请先结识这位同行人");
        }
        var progress = ctx.progress();
        progress.keySet().removeIf(key -> key.startsWith(TRIP));
        if (order) progress.put(ORDER, 1);
        progress.put(TRIP + route.code(), 1);
        if (level > 0) progress.put(TRIP + parts[1], level);
        progress.put(STEP, 1);
        progress.put("VOY_DAY", ctx.day());
        progress.put("VOY_USED", used + 1);
        progress.merge(SAILED, 1, Integer::sum);
        return new Change(route.cost(), Map.of(), "解缆出发，" + route.name().zh() + "。", "Cast off for " + route.name().en() + ".");
    }

    private static Change choose(Context ctx, Route route, String target) {
        Trip trip = trip(ctx, route);
        Choice choice = trip.choices().stream().filter(row -> row.code().equals(target)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("这一段航程已变更"));
        int index = trip.choices().indexOf(choice);
        int step = trip.step();
        boolean missed = roll(ctx, "VOY_RISK", 100) < choice.risk();
        int delta = missed ? -choice.loss() : choice.gain();
        var progress = ctx.progress();
        if (index == 1 && ctx.value(TRIP + "REST") == 1) progress.put(TRIP + "REST", 2);
        progress.put(TRIP + "PICK_" + step, index);
        progress.put(TRIP + "DELTA_" + step, delta);
        if (index == 2) progress.put(TRIP + "AIDED", 1);
        if (index == 2 && choice.cost().isEmpty()) progress.merge(TRIP + "HOSTED", 1, Integer::sum);
        if (missed) progress.put(TRIP + "MISS_" + step, 1);
        if (step == 1) progress.put(TRIP + "FORK", index);
        progress.put(CARGO, trip.cargo() + delta);
        progress.merge(TRIP + "PEAK", ctx.value(CARGO), Math::max);
        progress.put(STEP, step + 1);
        Line line = history(ctx, route).getLast();
        if (step < trip.steps()) return new Change(choice.cost(), Map.of(), line.text(), line.textEn());
        progress.put(CLOSED, ARRIVED);
        var discipline = RiverDiscipline.valueOf(route.code());
        if (progress(ctx, discipline) >= discipline.goal) {
            progress.merge(discipline.completed(), 1, Math::addExact);
            progress.put(TRIP + "COMMISSION", 1);
        }
        progress.merge(FINISHED, 1, Integer::sum);
        if (progress.merge(FINISHED + "_" + route.code(), 1, Integer::sum) == 1)
            progress.merge("FERRY_TICKETS", 6, Math::addExact);
        if (!missed && progress.putIfAbsent("VOY_PAGE_" + choice.page(), 1) == null) {
            progress.merge("VOY_PAGES", 1, Integer::sum);
            progress.put(TRIP + "PAGE", index + 1);
        }
        if (ctx.value(ORDER) > 0 && ctx.value(TRIP + "AIDED") > 0 && ctx.value(CARGO) >= route.capacity() - 1) {
            progress.put(CARGO, ctx.value(CARGO) - (route.capacity() - 1));
            progress.merge("FERRY_TICKETS", route.capacity() - 3, Math::addExact);
            progress.merge("VOY_ORDERS_" + route.code(), 1, Math::addExact);
            progress.put(DELIVERED, 1);
        }
        return new Change(choice.cost(), loot(ctx, route), "已抵达。" + line.text(), "Arrived. " + line.textEn());
    }
}
