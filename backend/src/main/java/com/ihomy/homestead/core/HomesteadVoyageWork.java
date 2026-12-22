package com.ihomy.homestead.core;

import com.ihomy.homestead.core.HomesteadBonus.Bonus;
import com.ihomy.homestead.core.HomesteadRiver.Context;
import com.ihomy.homestead.core.HomesteadVoyageChallenge.Challenge;
import com.ihomy.homestead.core.HomesteadVoyageChallenge.Report;
import com.ihomy.homestead.core.HomesteadVoyageChallenge.Round;
import com.ihomy.homestead.core.HomesteadVoyageChallenge.Work;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 船上工单只保存开工时的条件。读档按服务端已过去的整轮重算，未到点的轮次不掷点、不回传。 */
final class HomesteadVoyageWork {
    static final long BASE_MS = 10_000L;
    static final int PUSH_COST = 2;
    private static final long DAY_MS = 86_400_000L;
    private static final String KEY = HomesteadVoyageBoard.TRIP + "JOB_";

    private HomesteadVoyageWork() {}

    static int successBp(int trained, int level) {
        int gap = trained - level;
        // 同级 80%，每级相对修正 -1% 或 +0.5%，按基点精确计算。
        return Math.clamp(8000 + gap * (gap < 0 ? 80 : 40), 500, 10000);
    }

    static int active(Context ctx) { return ctx.value(KEY + "ID"); }
    static boolean pushed(Context ctx) { return ctx.value(KEY + "PUSH") > 0; }

    static void start(Context ctx, Challenge challenge) {
        var work = challenge.work();
        var values = ctx.progress();
        values.put(KEY + "ID", challenge.id());
        values.put(KEY + "DAY", Math.toIntExact(ctx.nowMs() / DAY_MS));
        values.put(KEY + "MS", (int) (ctx.nowMs() % DAY_MS));
        values.put(KEY + "LEVEL", work.level());
        save(values, "", work.bonus());
        save(values, "C_", work.arts().craft());
        save(values, "D_", work.arts().drop());
    }

    // 船家供料，院里稀有、保底和消耗不参与。开工后切换工具、增益到期不回写已接工单。
    private static void save(Map<String, Integer> values, String prefix, Bonus bonus) {
        if (bonus == HomesteadBonus.NONE) return;
        String key = KEY + prefix;
        values.put(key + "SPEED", bonus.speedBp());
        values.put(key + "XP", bonus.xpBp());
        values.put(key + "YIELD", bonus.yieldBp());
        values.put(key + "EFF", bonus.efficiencyBp());
    }

    private static Bonus bonus(Context ctx, String prefix) {
        String key = KEY + prefix;
        if (!ctx.progress().containsKey(key + "SPEED")) return HomesteadBonus.NONE;
        return new Bonus(ctx.value(key + "SPEED"), ctx.value(key + "XP"), ctx.value(key + "YIELD"),
                0, ctx.value(key + "EFF"), 0, 0);
    }

    static Work resume(Context ctx) {
        return new Work(ctx.value(KEY + "LEVEL"), 0, bonus(ctx, ""),
                new HomesteadWorkArts(bonus(ctx, "C_"), bonus(ctx, "D_")));
    }

    static void clear(Context ctx) {
        ctx.progress().keySet().removeIf(k -> k.startsWith(KEY));
    }

    record Live(int id, long elapsedMs, long nextMs, List<Round> rounds, boolean pushed, int pushCost) {}
    record Progress(Live live, Report report) {}

    static void push(Context ctx, Live live, int life) {
        if (live.pushed() || life <= PUSH_COST || live.rounds().stream().allMatch(Round::success))
            throw new IllegalArgumentException("本格无法再抢工");
        ctx.progress().put(KEY + "PUSH", 1);
    }

    static Progress read(Context ctx, Challenge challenge) {
        long start = ctx.value(KEY + "DAY") * DAY_MS + ctx.value(KEY + "MS");
        var job = challenge.brief().job();
        long elapsed = Math.clamp(ctx.nowMs() - start, 0L, job.limitMs());
        var a = challenge.action();
        var work = challenge.work();
        var supplies = new HashMap<String, Long>();
        for (var input : a.inputs()) supplies.merge(input.item(), 5 * input.qty(), Long::sum);
        var rounds = new ArrayList<Round>();
        long total = 0, earned = 0, carry = 0;
        for (long at = job.perMs(); at <= elapsed && total < job.goal(); at += job.perMs()) {
            int index = rounds.size();
            long draw = HomesteadEngine.mix64(challenge.seed() ^ (0x45b2d8abf031ce71L + index));
            int drawBp = 10 * (1 + (int) Long.remainderUnsigned(draw, 1000));
            boolean success = drawBp <= job.successBp();
            long base = 0, extra = 0;
            if (success) {
                // 船上统一 10 秒基础节拍。通过后只做一次原工序，效率、浮动产量、工具特效和经验走院里引擎。
                var input = new HomesteadEngine.SettleInput(a, work.level(), 0, index, 0, 0, a.baseMs(),
                        supplies, work.bonus(), List.of(), a.baseMs(), challenge.seed(), Map.of(), null, carry, List.of(), work.arts());
                var part = HomesteadEngine.settle(input, ctx.content(), null, null, 1);
                // 工单只取单产物动作。按同一随机序列拆出首份产量，剩下的分别来自效率和多收。
                long roll = HomesteadEngine.roll(challenge.seed(), HomesteadEngine.actionHash(a.code()), index);
                base = HomesteadEngine.rollQty(a.yields().getFirst(), roll, 0);
                extra = part.extraYield().getOrDefault(job.item(), 0L);
                carry = part.xpCarryBpAfter();
                earned += part.xpCredited();
                total += part.gained().getOrDefault(job.item(), 0L);
            }
            rounds.add(new Round(at, total, drawBp, success, base, extra));
        }
        boolean won = total >= job.goal();
        boolean finished = won || elapsed >= job.limitMs();
        long next = finished ? 0 : Math.min(job.limitMs(), (rounds.size() + 1L) * job.perMs());
        var live = new Live(challenge.id(), elapsed, next, rounds, pushed(ctx), PUSH_COST);
        var report = finished ? new Report(challenge.id(), challenge.brief(), won, won ? 0 : challenge.brief().risk(),
                won ? earned : 0, rounds, null, won ? Map.of(job.item(), 1L) : Map.of()) : null;
        return new Progress(live, report);
    }
}
