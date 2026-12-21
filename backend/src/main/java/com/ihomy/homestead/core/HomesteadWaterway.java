package com.ihomy.homestead.core;

import com.ihomy.homestead.core.HomesteadRiver.Change;
import com.ihomy.homestead.core.HomesteadRiver.Context;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;

public final class HomesteadWaterway {
    private static final int SIDE = 5;
    private static final String DAY = "WATER_DAY";
    private static final String BEST = "WATER_BEST";
    private static final String CLEARS = "WATER_CLEARS";
    private record Layout(String channel, List<String> detours) {}
    private record Board(int start, int end, List<Integer> rocks, List<Integer> stops, List<Integer> lights, int maxSteps) {}

    private static final List<Layout> LAYOUTS = List.of(
            new Layout("TONSRMLGB", List.of("JI", "XW", "FA")),
            new Layout("VWRQLGFABC", List.of("XS", "PK", "MH")),
            new Layout("XWVUPQRMLGB", List.of("SN", "KF", "HC")),
            new Layout("UPKLGBCHINOJ", List.of("VQ", "FA", "ST")),
            new Layout("BGLQPUVWX", List.of("AF", "HM", "RS")),
            new Layout("TONMHGFABC", List.of("JI", "SR", "LK")),
            new Layout("FKPQLGHMNOJ", List.of("UV", "BC", "ST")),
            new Layout("TOJINSRMLKPU", List.of("ED", "XW", "GF")),
            new Layout("OTSNMRWVU", List.of("YX", "IH", "QP")),
            new Layout("AFKLQVWXYT", List.of("BG", "MR", "PU")),
            new Layout("KFGLMNOJEDC", List.of("AB", "RS", "IH")),
            new Layout("UVWRQLMNIHCB", List.of("XS", "PK", "OJ")));

    private HomesteadWaterway() {}

    private static int orient(int cell, int symmetry) {
        int row = cell / SIDE;
        int column = cell % SIDE;
        if ((symmetry & 1) != 0) row = SIDE - 1 - row;
        if ((symmetry & 2) != 0) column = SIDE - 1 - column;
        return (symmetry & 4) == 0 ? row * SIDE + column : column * SIDE + row;
    }

    private static Board board(int day) {
        var random = new Random(HomesteadLoot.base(0L, "WATER", day));
        Layout layout = LAYOUTS.get(random.nextInt(LAYOUTS.size()));
        int symmetry = random.nextInt(8);
        var channel = new ArrayList<Integer>();
        for (char cell : layout.channel().toCharArray()) channel.add(orient(cell - 'A', symmetry));
        if (random.nextBoolean()) Collections.reverse(channel);
        int middle = channel.size() / 2;
        var stops = List.of(channel.get(random.nextInt(2, middle)),
                channel.get(random.nextInt(middle + 1, channel.size() - 2)));
        var open = new HashSet<>(channel);
        var lights = new ArrayList<Integer>();
        for (String bend : layout.detours()) {
            for (char cell : bend.toCharArray()) open.add(orient(cell - 'A', symmetry));
            lights.add(orient(bend.charAt(random.nextInt(bend.length())) - 'A', symmetry));
        }
        Collections.sort(lights);
        var rocks = new ArrayList<Integer>();
        for (int cell = 0; cell < SIDE * SIDE; cell++) {
            if (!open.contains(cell)) rocks.add(cell);
        }
        Collections.shuffle(rocks, random);
        return new Board(channel.getFirst(), channel.getLast(), List.copyOf(rocks.subList(0, random.nextInt(4, 7))),
                stops, lights, open.size() - 1);
    }

    private static int best(Context ctx) {
        return ctx.value(DAY) == ctx.day() ? ctx.value(BEST) : -1;
    }

    public static Map<String, Object> view(Context ctx) {
        Board board = board(ctx.day());
        return Map.of("start", board.start(), "end", board.end(), "rocks", board.rocks(), "stops", board.stops(),
                "lights", board.lights(), "maxSteps", board.maxSteps(), "best", best(ctx), "clears", ctx.value(CLEARS));
    }

    private static int score(Board board, String path) {
        if (path == null || path.length() < 2 || path.length() > board.maxSteps() + 1
                || path.charAt(0) - 'A' != board.start() || path.charAt(path.length() - 1) - 'A' != board.end()) {
            throw new IllegalArgumentException("水路起终点或步数有误");
        }
        int previous = board.start();
        int stops = 0;
        int lights = 0;
        var visited = new HashSet<Integer>();
        for (int index = 0; index < path.length(); index++) {
            int cell = path.charAt(index) - 'A';
            if (cell < 0 || cell >= SIDE * SIDE || !visited.add(cell) || board.rocks().contains(cell))
                throw new IllegalArgumentException("水路不能经过浅滩或重复靠岸");
            int distance = Math.abs(cell / SIDE - previous / SIDE) + Math.abs(cell % SIDE - previous % SIDE);
            if (index > 0 && distance != 1) throw new IllegalArgumentException("请上下左右相邻连线");
            if (stops < board.stops().size() && cell == board.stops().get(stops)) stops++;
            if (board.lights().contains(cell)) lights++;
            previous = cell;
        }
        if (stops != board.stops().size()) throw new IllegalArgumentException("请依次经过两处驿站");
        return lights;
    }

    public static Change act(Context ctx, String action, String target, int quantity) {
        if (!"WATER_SOLVE".equals(action) || quantity != 1) throw new IllegalArgumentException("请提交一条水路");
        int lights = score(board(ctx.day()), target);
        if (ctx.value("VOY_TRIP_STARS") > 0 && HomesteadVoyage.atStop(ctx))
            ctx.progress().merge("VOY_TRIP_LIGHTS", lights, Math::max);
        int previous = best(ctx);
        if (lights <= previous) {
            return new Change(Map.of(), Map.of(), "今日最佳仍是 " + previous + " 盏。", "Today's best is still " + previous + ".");
        }
        int reward = previous == -1 ? 3 + 2 * lights : 2 * (lights - previous);
        ctx.progress().merge("FERRY_TICKETS", reward, Math::addExact);
        if (previous == -1) ctx.progress().merge(CLEARS, 1, Math::addExact);
        ctx.progress().put(DAY, ctx.day());
        ctx.progress().put(BEST, lights);
        return new Change(Map.of(), Map.of(), "送达两站，点亮 " + lights + " 盏，潮签 +" + reward + "。",
                "Both stops served. Lanterns lit: " + lights + ". Ferry tickets +" + reward + ".");
    }
}
