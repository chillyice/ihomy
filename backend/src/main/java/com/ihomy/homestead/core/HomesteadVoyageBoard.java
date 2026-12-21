package com.ihomy.homestead.core;

import com.ihomy.homestead.core.HomesteadRiver.Context;
import com.ihomy.homestead.core.HomesteadVoyageAtlas.Route;
import com.ihomy.homestead.core.HomesteadVoyageAtlas.Scene;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

import static com.ihomy.homestead.core.HomesteadVoyageShop.Trait.*;

/** 行偏移以半格为单位。首尾是唯一最左和最右的两格，旧局保留原邻接关系及随机地图。 */
final class HomesteadVoyageBoard {
    private static final List<Integer> CORNERS = List.of(0, 1, 2, 1, 2, 3, 2, 3, 4);
    private static final List<Integer> LEGACY = List.of(0, 1, 0, 1, 0, 1, 0, 1, 0);
    static final int SIDE = 9, END = SIDE * SIDE - 1;
    static final int EXTRA_PERCENT = 25, XP_PER_LEVEL = 6, MAX_GEAR = 5;
    static final String TRIP = "VOY_TRIP_";
    static final List<Integer> JOURNAL = List.of(15, 35, 60);

    enum Kind { START, WORK, EVENT, FIGHT, CHEST, INN, END }
    record Move(String code, int life, int coins, int xp, int blade, int coat, int tonics, int bombs) {}
    record Cell(int id, Kind kind, boolean done, int danger, String name, String nameEn,
                String text, String textEn, HomesteadVoyageAtlas.Copy risky,
                HomesteadVoyageAtlas.Copy safe, List<Move> moves) {}
    record Pack(int life, int maxLife, int level, int xp, int next, int coins,
                int blade, int coat, int tonics, int bombs, int heal) {}

    private final Context ctx;
    private final Route route;
    private final int tier;
    private final List<Integer> shifts;
    private final Kind[] kinds = new Kind[END + 1];
    private final int[] variants = new int[END + 1];
    private final int[] rolls = new int[END + 1];

    HomesteadVoyageBoard(Context ctx, Route route) {
        this.ctx = ctx;
        this.route = route;
        this.shifts = value("LOADS") == 0 ? LEGACY : CORNERS;
        this.tier = HomesteadVoyageAtlas.ROUTES.indexOf(route) + 1;
        // An older voyage keeps its hold and companion. Its first board is stable across reloads.
        int seed = value("SEED");
        var random = new SplittableRandom(seed == 0 ? ctx.userId() * 31 + ctx.value("VOY_SAILED") : seed);
        kinds[0] = Kind.START;
        kinds[END] = Kind.END;
        for (int id = 1; id < END; id++) {
            int depth = depth(id);
            int roll = random.nextInt(100);
            if (depth <= 2) kinds[id] = roll < 60 ? Kind.WORK : Kind.EVENT;
            else if (depth >= 11 || roll < 8 + 4 * (depth - 3) + tier * 3) kinds[id] = Kind.FIGHT;
            else if (roll >= 96) kinds[id] = Kind.CHEST;
            else kinds[id] = roll % 3 == 0 ? Kind.EVENT : Kind.WORK;
            variants[id] = random.nextInt(3);
            rolls[id] = random.nextInt(100);
        }
        // Two safe, distinct openings, then a cache in each third of the voyage.
        kinds[1] = random.nextBoolean() ? Kind.WORK : Kind.EVENT;
        kinds[SIDE] = kinds[1] == Kind.WORK ? Kind.EVENT : Kind.WORK;
        for (int ring : innRings(tier)) place(random, ring, Kind.INN);
        for (int ring : List.of(3, 6, 9)) place(random, ring, Kind.CHEST);
    }

    static List<Integer> innRings(int tier) {
        if (tier <= 2) return List.of(4, 8);
        if (tier <= 4) return List.of(3, 6, 9);
        return List.of(3, 5, 8, 10);
    }

    private void place(SplittableRandom random, int ring, Kind kind) {
        var pool = new ArrayList<Integer>();
        for (int id = 1; id < END; id++) {
            if (depth(id) == ring && kinds[id] != Kind.INN) pool.add(id);
        }
        kinds[pool.get(random.nextInt(pool.size()))] = kind;
    }

    List<Integer> rowShifts() { return shifts; }

    private static int q(int id, List<Integer> shifts) {
        int row = id / SIDE;
        return id % SIDE + (shifts.get(row) - row) / 2;
    }

    static int distance(int a, int b, List<Integer> shifts) {
        int dx = q(a, shifts) - q(b, shifts), dz = a / SIDE - b / SIDE;
        return Math.max(Math.abs(dx + dz), Math.max(Math.abs(dx), Math.abs(dz)));
    }

    private int depth(int id) {
        int d = distance(0, id, shifts);
        // Keep the twelve difficulty bands and inn spacing on the longer diagonal.
        return shifts == LEGACY ? d : (d * 12 + 7) / 14;
    }

    private int value(String key) { return ctx.value(TRIP + key); }
    private void change(String key, int delta) {
        if (delta != 0) ctx.progress().merge(TRIP + key, delta, Math::addExact);
    }

    // Three 27-bit masks persist the connected component. The start is free and does not count towards notes.
    private boolean done(int id) {
        return id == 0 || (value("ROW_" + id / 27) & (1 << (id % 27))) != 0;
    }

    private boolean frontier(int id) {
        for (int next = Math.max(0, id - SIDE - 1); next <= Math.min(END, id + SIDE + 1); next++) {
            if (distance(id, next, shifts) == 1 && done(next)) return true;
        }
        return false;
    }

    int explored() {
        return Integer.bitCount(value("ROW_0")) + Integer.bitCount(value("ROW_1")) + Integer.bitCount(value("ROW_2"));
    }

    Pack pack() {
        int level = 1 + value("XP") / XP_PER_LEVEL;
        int max = 100 + HEALTH.bonus(ctx) + 3 * (level - 1);
        return new Pack(max - value("DAMAGE"), max, level, value("XP") % XP_PER_LEVEL, XP_PER_LEVEL,
                value("COINS"), value("BLADE"), value("COAT"), value("TONICS"), value("BOMBS"),
                Math.min(value("DAMAGE"), 18 + value("FARM") + TONIC.bonus(ctx)));
    }

    int inns() { return innRings(tier).size(); }

    List<Cell> visible() {
        var cells = new ArrayList<Cell>();
        for (int id = 0; id <= END; id++) {
            if (done(id) || frontier(id)) cells.add(cell(id));
        }
        return cells;
    }

    private Cell cell(int id) {
        Kind kind = kinds[id];
        int danger = Math.max(0, depth(id) - 2) + tier - 1;
        // Narrative choices belong to this route. Keep the final scene for the distant waters.
        int sceneIndex = 1 + (depth(id) - 1) * (route.steps() - 1) / 9;
        Scene scene = kind == Kind.EVENT && !done(id) ? route.scene(sceneIndex, variants[id]) : null;
        return new Cell(id, kind, done(id), danger, scene == null ? "" : scene.title().zh(),
                scene == null ? "" : scene.title().en(), scene == null ? "" : scene.text().zh(),
                scene == null ? "" : scene.text().en(), scene == null ? null : scene.daring(),
                scene == null ? null : scene.steady(), moves(id, kind, danger));
    }

    private List<Move> moves(int id, Kind kind, int danger) {
        Pack p = pack();
        var moves = new ArrayList<Move>();
        if (done(id)) {
            if (kind == Kind.INN) {
                if (p.life < p.maxLife) moves.add(new Move("REST", Math.min(24 + CAMP.bonus(ctx), p.maxLife - p.life), -12 - 4 * value("RESTS"), 0, 0, 0, 0, 0));
                if (p.blade > 0 && p.blade < MAX_GEAR) moves.add(new Move("FORGE", 0, -6 + FORGE.bonus(ctx) - 3 * p.blade, 0, 1, 0, 0, 0));
                if (p.coat > 0 && p.coat < MAX_GEAR) moves.add(new Move("SEW", 0, -6 + FORGE.bonus(ctx) - 3 * p.coat, 0, 0, 1, 0, 0));
            }
            return moves;
        }
        switch (kind) {
            case WORK -> {
                int cost = Math.max(0, danger / 2 - value("RANCH") - LABOR.bonus(ctx));
                int pay = 3 + value("WOOD");
                moves.add(new Move("WORK", -cost, pay, 1, p.blade == 0 ? 1 : 0, 0, 0, 0));
                moves.add(new Move("RUSH", -cost - 5, pay + 3, 2, 0, 0, 0, 0));
            }
            case EVENT -> {
                moves.add(new Move("HELP", -danger / 2, 4 + value("FORAGE"), 1, 0, p.coat == 0 ? 1 : 0, 0, 0));
                moves.add(new Move("SCOUT", Math.min(6 + SCOUT.bonus(ctx), p.maxLife - p.life), 1, 1, 0, 0, 0, 0));
            }
            case FIGHT -> {
                int hit = Math.max(4, 6 + danger * 2 - p.blade * 2 - p.coat * 2 - p.level / 2 - value("STONE") - GUARD.bonus(ctx));
                moves.add(new Move("FIGHT", -hit, 3 + BOUNTY.bonus(ctx), 2, 0, 0, 0, 0));
                if (p.coat > 0) moves.add(new Move("GUARD", -Math.max(1, hit - 4), 0, 1, 0, 0, 0, 0));
                if (p.bombs > 0) moves.add(new Move("BOMB", -Math.max(0, hit - 12 - POWDER.bonus(ctx)), 3 + BOUNTY.bonus(ctx), 2, 0, 0, 0, -1));
            }
            case CHEST -> moves.add(new Move("OPEN", 0, 2 + value("FISHING") + SALVAGE.bonus(ctx), 1, 0, 0, 1, 1));
            case INN -> moves.add(new Move("MOOR", 0, 2 + MOOR.bonus(ctx), 1, 0, 0, 0, 0));
            case END -> {
                if (value("INN") == inns()) moves.add(new Move("ARRIVE", 0, 0, 0, 0, 0, 0, 0));
            }
            default -> throw new IllegalStateException();
        }
        int bonus = LEARNING.bonus(ctx);
        if (bonus > 0 && (explored() + 1) % 5 == 0 && kind != Kind.END)
            moves.replaceAll(move -> new Move(move.code, move.life, move.coins, move.xp + bonus,
                    move.blade, move.coat, move.tonics, move.bombs));
        return moves;
    }

    void drink() {
        if (value("TONICS") < 1 || pack().heal == 0) throw new IllegalArgumentException("没有可用的药，或气血已满");
        change("TONICS", -1);
        change("DAMAGE", -pack().heal);
    }

    int resolve(int id, String code) {
        if (id < 1 || id > END || (!done(id) && !frontier(id))) throw new IllegalArgumentException("水路尚未探明");
        Move move = cell(id).moves.stream().filter(m -> m.code.equals(code)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("此处无法执行该操作"));
        if (value("COINS") + move.coins < 0) throw new IllegalArgumentException("舟钱不足");
        change("DAMAGE", -move.life);
        if (pack().life <= 0) {
            change("DAMAGE", pack().life);
            return 0;
        }
        change("XP", move.xp);
        change("COINS", move.coins);
        change("BLADE", move.blade);
        change("COAT", move.coat);
        change("TONICS", move.tonics);
        change("BOMBS", move.bombs);
        if (done(id)) {
            if ("REST".equals(code)) change("RESTS", 1);
            return 0;
        }
        change("ROW_" + id / 27, 1 << (id % 27));
        change(kinds[id].name(), 1);
        ctx.progress().put(TRIP + "POSITION", id);
        if (kinds[id] != Kind.CHEST) return 0;
        int qty = rolls[id] < EXTRA_PERCENT ? 2 : 1;
        change("FOUND", qty);
        ctx.progress().put("VOY_FOUND_" + route.code(), 1);
        return qty;
    }
}
