package com.ihomy.homestead.core;

import com.ihomy.homestead.content.RiverDiscipline;

import com.ihomy.homestead.HomesteadConst;
import com.ihomy.homestead.content.HomesteadContent;
import com.ihomy.homestead.content.SkillDef;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class HomesteadRiver {
    private static final String VERSION = "QUAY_REV";
    private static final String TICKETS = "FERRY_TICKETS";
    private static final String STAMP = "FERRY_ACTIVE";
    private static final List<String> FAMILIES = List.of("WOOD", "STONE", "RANCH", "FORAGE", "FISHING", "FARM");
    private static final List<String> CARGO = List.of("CARE", "FIELD", "WORK");
    // 每舱约 6–9 次同阶制作。高阶配方已随等级延长工时，舱位与每日限额仍按趟数算。
    private static final List<Integer> CRATES = List.of(48, 80, 128, 192, 288, 400, 560, 800, 1080);

    private HomesteadRiver() {}

    public static int revision(Map<String, Integer> progress) {
        return progress.getOrDefault(VERSION, 0);
    }

    public record Context(HomesteadContent content, Map<String, Integer> progress,
                          Map<String, Long> stock, long userId, int day, Set<String> patterns,
                          HomesteadVoyageChallenge.Hands hands, long nowMs) {
        public Context(HomesteadContent content, Map<String, Integer> progress, Map<String, Long> stock,
                       long userId, int day, Set<String> patterns, HomesteadVoyageChallenge.Hands hands) {
            this(content, progress, stock, userId, day, patterns, hands, System.currentTimeMillis());
        }
        public Context(HomesteadContent content, Map<String, Integer> progress, Map<String, Long> stock,
                       long userId, int day, Set<String> patterns) {
            this(content, progress, stock, userId, day, patterns, HomesteadVoyageChallenge.Hands.BARE);
        }
        public Context(HomesteadContent content, Map<String, Integer> progress, Map<String, Long> stock, long userId, int day) {
            this(content, progress, stock, userId, day, Set.of());
        }
        public int value(String key) { return progress.getOrDefault(key, 0); }
        public long count(String item) { return stock.getOrDefault(item, 0L); }
    }

    public record Change(Map<String, Long> cost, Map<String, Long> reward, String message, String messageEn,
                         String blueprint, HomesteadVoyageChallenge.Report challenge) {
        public Change(Map<String, Long> cost, Map<String, Long> reward, String message, String messageEn, String blueprint) {
            this(cost, reward, message, messageEn, blueprint, null);
        }
        public Change(Map<String, Long> cost, Map<String, Long> reward, String message, String messageEn) {
            this(cost, reward, message, messageEn, null);
        }
    }
    public record Stamp(String skill, String name, String nameEn, int price, int pages,
                        String kind, String effect, int bp) {}
    public record Cargo(String item, int tier, int size, int price, boolean wanted) {}
    public record Wharf(String skill, int level, int limit, int sent, List<Cargo> cargo) {}
    public record Exchange(String item, int price) {}

    private static final List<Stamp> STAMPS = List.of(
            new Stamp("WOOD", "风满篷", "Full Sail", 6, 0, "GATHER", "SPEED", 400),
            new Stamp("STONE", "石上泉", "Stone Spring", 12, 1, "GATHER", "YIELD", 500),
            new Stamp("RANCH", "织云", "Cloud Loom", 18, 2, "PROCESS", "SAVE", 400),
            new Stamp("FORAGE", "灯下读", "Lamplight", 24, 3, "PROCESS", "XP", 2000),
            new Stamp("FISHING", "鲤跃龙门", "Carp Leap", 30, 5, "GATHER", "XP", 2000),
            new Stamp("FARM", "一盏春", "Spring Tea", 42, 7, "PROCESS", "SPEED", 600));
    private static final List<Exchange> GOODS = List.of(
            new Exchange("REPAIR_STONE", 6), new Exchange("TRADE_RUSH", 12),
            new Exchange("ENHANCE_RUSH", 18), new Exchange("FORGE_CHARM", 36));

    public static Map<String, Object> view(Context ctx) {
        var out = new LinkedHashMap<String, Object>();
        out.put("version", ctx.value(VERSION));
        out.put("day", ctx.day());
        out.put("quay", HomesteadRiverside.view(ctx));
        out.put("voyage", HomesteadVoyage.view(ctx));
        out.put("voyageShop", HomesteadVoyageShop.view(ctx));
        out.put("water", HomesteadWaterway.view(ctx));
        out.put("tickets", ctx.value(TICKETS));
        out.put("pages", ctx.value("VOY_PAGES"));
        out.put("wharves", FAMILIES.stream().map(skill -> wharf(ctx, skill)).toList());
        out.put("stamps", STAMPS);
        out.put("collected", STAMPS.stream().map(Stamp::skill).filter(skill -> ctx.value("FERRY_STAMP_" + skill) > 0).toList());
        Stamp active = activeStamp(ctx.progress());
        out.put("active", active == null ? "" : active.skill());
        out.put("goods", GOODS);
        return out;
    }

    public static Change act(Context ctx, int version, int day, String action, String target, int quantity) {
        if (ctx.value(VERSION) != version || ctx.day() != day) {
            throw new IllegalArgumentException("渡口已更新，请按新进度操作");
        }
        if (quantity < 1 || quantity > 100_000) throw new IllegalArgumentException("数量超出范围");
        var next = new LinkedHashMap<>(ctx.progress());
        var attempt = new Context(ctx.content(), next, ctx.stock(), ctx.userId(), ctx.day(), ctx.patterns(), ctx.hands(), ctx.nowMs());
        Change change;
        if (action.startsWith("QUAY_")) change = HomesteadRiverside.act(attempt, action, target, quantity);
        else if (action.startsWith("VOY_")) change = HomesteadVoyage.act(attempt, action, target, quantity);
        else change = switch (action) {
            case "WATER_SOLVE" -> {
                if (!HomesteadVoyage.atStop(attempt)) throw new IllegalArgumentException("请先在棋盘上停靠一处驿站");
                yield HomesteadWaterway.act(attempt, action, target, quantity);
            }
            case "FERRY_EXCHANGE" -> HomesteadVoyageShop.exchange(attempt, target, quantity);
            case "FERRY_TRAIN" -> HomesteadVoyageShop.buy(attempt, target, quantity);
            case "FERRY_STUDY" -> study(attempt, target, quantity);
            case "FERRY_SEND" -> ship(attempt, target, quantity);
            case "FERRY_BUY" -> purchase(attempt, target, quantity);
            case "FERRY_STAMP" -> stamp(attempt, target, quantity);
            default -> throw new IllegalArgumentException("没有这项渡口事务");
        };
        change.cost().forEach((item, qty) -> {
            if (qty <= 0 || ctx.count(item) < qty || ctx.content().item(item) == null)
                throw new IllegalArgumentException("所需物资不足");
        });
        change.reward().forEach((item, qty) -> {
            long afterCost = ctx.count(item) - change.cost().getOrDefault(item, 0L);
            if (qty <= 0 || ctx.content().item(item) == null || qty > HomesteadConst.MAX_ITEM_QTY - afterCost)
                throw new IllegalArgumentException("奖励超出库存上限");
        });
        next.put(VERSION, Math.incrementExact(version));
        ctx.progress().clear();
        ctx.progress().putAll(next);
        return change;
    }

    private static Wharf wharf(Context ctx, String skill) {
        int level = ctx.value("QUAY_" + skill);
        int limit = level < 3 ? 0 : (level == 3 ? 8 : 16) + ctx.value("VOY_PAGES");
        int sent = ctx.value("FERRY_DAY_" + skill) == ctx.day() ? ctx.value("FERRY_SENT_" + skill) : 0;
        int demand = Math.floorMod(ctx.userId() + ctx.day() + FAMILIES.indexOf(skill), CARGO.size());
        var cargo = new java.util.ArrayList<Cargo>();
        for (int tier = 1; tier <= CRATES.size(); tier++) {
            for (String type : CARGO) {
                String code = "P2_" + skill + "_T" + tier + "_" + type + "_ITEM";
                boolean wanted = type.equals(CARGO.get(demand));
                cargo.add(new Cargo(code, tier, CRATES.get(tier - 1), tier + (wanted ? 2 : 0), wanted));
            }
        }
        return new Wharf(skill, level, limit, sent, cargo);
    }

    private static Change ship(Context ctx, String item, int crates) {
        for (String skill : FAMILIES) {
            if (!item.startsWith("P2_" + skill + "_")) continue;
            Wharf port = wharf(ctx, skill);
            Cargo cargo = port.cargo().stream().filter(row -> row.item().equals(item)).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("船队不收这种物品"));
            if (port.sent() + crates > port.limit()) throw new IllegalArgumentException("今日余舱不足");
            long required = (long) crates * cargo.size();
            int payment = crates * cargo.price();
            ctx.progress().put("FERRY_DAY_" + skill, ctx.day());
            ctx.progress().put("FERRY_SENT_" + skill, port.sent() + crates);
            ctx.progress().merge(TICKETS, payment, Math::addExact);
            return new Change(Map.of(item, required), Map.of(), "货船离岸，收到 " + payment + " 枚潮签。",
                    "Cargo shipped. Received " + payment + " tide tokens.");
        }
        throw new IllegalArgumentException("船队不收这种物品");
    }

    private static void pay(Context ctx, int price) {
        if (price > ctx.value(TICKETS)) throw new IllegalArgumentException("潮签不足");
        ctx.progress().put(TICKETS, ctx.value(TICKETS) - price);
    }

    private static Change study(Context ctx, String target, int quantity) {
        var d = java.util.Arrays.stream(RiverDiscipline.values()).filter(row -> row.name().equals(target))
                .findFirst().orElseThrow(() -> new IllegalArgumentException("未知航线"));
        if (quantity != 1 || ctx.value(d.completed()) == 0 || ctx.value(d.studied()) > 0)
            throw new IllegalArgumentException("请先完成航线委托，已学技法不能重复研习");
        ctx.progress().put(d.studied(), 1);
        return new Change(Map.of(d.material(), 1L), Map.of(), "已习得" + d.art, "Mastered " + d.artEn);
    }

    private static Change purchase(Context ctx, String item, int quantity) {
        Exchange offer = GOODS.stream().filter(row -> row.item().equals(item)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("没有这件渡口货物"));
        pay(ctx, offer.price() * quantity);
        return new Change(Map.of(), Map.of(item, (long) quantity), "船家把货物装进了你的背包。", "The ferryman handed over your goods.");
    }

    private static Change stamp(Context ctx, String skill, int quantity) {
        int index = FAMILIES.indexOf(skill);
        if (index < 0 || quantity != 1) throw new IllegalArgumentException("请选择一枚印记");
        Stamp stamp = STAMPS.get(index);
        if ((ctx.value("VOY_FINISHED_REEDS") == 0 && ctx.value("FERRY_STAMP_" + skill) == 0)
                || ctx.value("QUAY_" + skill) < 1 || ctx.value("VOY_PAGES") < stamp.pages())
            throw new IllegalArgumentException("先建成对应铺子并收集足够手记");
        String owned = "FERRY_STAMP_" + skill;
        if (ctx.value(owned) == 0) {
            pay(ctx, stamp.price());
            ctx.progress().put(owned, 1);
        }
        ctx.progress().put(STAMP, index + 1);
        return new Change(Map.of(), Map.of(), "印记「" + stamp.name() + "」已生效。", stamp.nameEn() + " is now active.");
    }

    private static Stamp activeStamp(Map<String, Integer> progress) {
        int slot = progress.getOrDefault(STAMP, 0);
        return slot < 1 || slot > STAMPS.size() ? null : STAMPS.get(slot - 1);
    }

    public static HomesteadBonus.Bonus bonus(Map<String, Integer> progress, String skill, String kind) {
        boolean gathering = SkillDef.KIND_GATHER.equals(kind);
        if (!gathering && !SkillDef.KIND_PROCESS.equals(kind) && !SkillDef.KIND_REFINE.equals(kind)) return HomesteadBonus.NONE;
        var base = stampBonus(progress, skill, gathering);
        if (!gathering) for (var d : RiverDiscipline.values()) {
            if (d.process.equals(skill) && progress.getOrDefault(d.studied(), 0) > 0)
                return base.plus(new HomesteadBonus.Bonus("SPEED".equals(d.bonus) ? d.bonusBp : 0,
                        "XP".equals(d.bonus) ? d.bonusBp : 0, 0, 0, 0,
                        "SAVE".equals(d.bonus) ? d.bonusBp : 0, 0, 0));
        }
        return base;
    }

    private static HomesteadBonus.Bonus stampBonus(Map<String, Integer> progress, String skill, boolean gathering) {
        int speed = gathering ? 50 * progress.getOrDefault("QUAY_" + skill, 0) : 0;
        Stamp stamp = activeStamp(progress);
        if (stamp == null || gathering != SkillDef.KIND_GATHER.equals(stamp.kind())) {
            return speed == 0 ? HomesteadBonus.NONE : new HomesteadBonus.Bonus(speed, 0, 0, 0, 0, 0, 0);
        }
        return new HomesteadBonus.Bonus(speed + ("SPEED".equals(stamp.effect()) ? stamp.bp() : 0),
                "XP".equals(stamp.effect()) ? stamp.bp() : 0,
                "YIELD".equals(stamp.effect()) ? stamp.bp() : 0,
                0, 0, "SAVE".equals(stamp.effect()) ? stamp.bp() : 0, 0, 0);
    }
}
