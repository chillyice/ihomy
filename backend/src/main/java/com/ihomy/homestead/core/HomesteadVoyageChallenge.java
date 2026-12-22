package com.ihomy.homestead.core;

import com.ihomy.homestead.content.ActionDef;
import com.ihomy.homestead.content.AttackType;
import com.ihomy.homestead.content.CombatStat;
import com.ihomy.homestead.content.RiverDiscipline;
import com.ihomy.homestead.core.HomesteadRiver.Context;
import com.ihomy.homestead.core.HomesteadVoyageAtlas.Route;
import com.ihomy.homestead.core.HomesteadVoyageBoard.Kind;
import com.ihomy.homestead.core.HomesteadVoyageBoard.Pack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.function.Function;

import static com.ihomy.homestead.core.HomesteadVoyageBoard.TRIP;
import static com.ihomy.homestead.core.HomesteadVoyageShop.Trait.*;

/** 行舟占用船上的工位与补给。仅取小院当前穿戴、技能和加成，不推进挂机时钟或改写常规战斗记录。 */
public final class HomesteadVoyageChallenge {
    private HomesteadVoyageChallenge() {}

    public record Work(int level, long xp, HomesteadBonus.Bonus bonus, HomesteadWorkArts arts) {}
    public record Hands(Function<ActionDef, Work> work, HomesteadDuel.Loadout gear, HomesteadDuel.BattlePlan plan) {
        static final Hands BARE = new Hands(a -> new Work(1, 0, HomesteadBonus.NONE, HomesteadWorkArts.NONE),
                new HomesteadDuel.Loadout(null, HomesteadProfessions.fresh()), HomesteadDuel.BattlePlan.NONE);
    }

    public record Job(String skill, int trained, String item, long goal, long perMs, long limitMs,
                      int efficiencyBp, long minYield, long maxYield) {}
    public record Enemy(String code, String name, String nameEn, int slot, long hp, AttackType move,
                        List<AttackType> weak, List<AttackType> tough) {}
    public record Battle(long hp, AttackType weapon, int level, List<Enemy> enemies) {}
    public record Brief(String code, String name, String nameEn, int level, boolean rush, boolean linked,
                        int risk, int attempts, Job job, Battle battle) {}
    public record Round(long atMs, long total) {}
    public record Report(int id, Brief brief, boolean won, int loss, long xp, List<Round> rounds,
                         Map<String, Object> wave, Map<String, Long> loot) {
        Report stranded(int remaining) {
            return new Report(id, brief, false, remaining, 0, rounds, wave, Map.of());
        }
    }

    static int levelAt(RiverDiscipline line, int depth) {
        int tier = Math.clamp(line.tier + (depth >= 9 ? 1 : 0) - (depth < 5 ? 1 : 0), 1, 9);
        return HomesteadTier.LEVELS.get(tier - 1);
    }

    // 失败只重掷本格的产出或交战序列。换装、折返、跨日均不重抽工作、工期或敌阵。
    record Challenge(int id, long seed, Brief brief, ActionDef action, Work work, List<HomesteadDuel.Foe> foes) {
        Report run(Context ctx) {
            return work == null ? fight(ctx, this) : produce(ctx, this);
        }
    }

    static Challenge at(Context ctx, Route route, int id, Kind kind, int depth, Pack pack) {
        var line = RiverDiscipline.valueOf(route.code());
        var random = new SplittableRandom(HomesteadLoot.base(ctx.userId(), "VOY_" + route.code() + "_" + ctx.value(TRIP + "SEED"), id));
        int attempts = ctx.value(TRIP + "TRY_" + id);
        long seed = HomesteadEngine.mix64(random.nextLong() + attempts);
        boolean opening = depth <= 1;
        boolean rush = depth >= 4 && random.nextInt(4) == 0;
        int level = levelAt(line, depth);
        int tier = HomesteadTier.of(level);
        int danger = depth + line.ordinal();
        if (kind == Kind.FIGHT) {
            boolean linked = ctx.value(TRIP + "CHAIN_FIGHT") > 0;
            var options = ctx.content().monsters().stream().filter(a -> a.level() == level).toList();
            var lead = options.get(random.nextInt(options.size()));
            var targets = new ArrayList<>(List.of(lead));
            if (depth >= 5 && random.nextBoolean()) {
                var others = options.stream().filter(a -> !a.battle().name().equals(lead.battle().name())).toList();
                targets.add(others.get(random.nextInt(others.size())));
            }
            int[] slots = HomesteadFormation.place(random.nextLong(), targets.size());
            var foes = new ArrayList<HomesteadDuel.Foe>();
            var enemies = new ArrayList<Enemy>();
            int scale = Math.min(10000, 3800 + danger * 400);
            if (targets.size() > 1) scale = scale * 7 / 10;
            int health = (10000 + tier * tier * 520 + (rush ? 4000 : 0)) * (linked ? 75 : 100) / 100;
            int attack = Math.max(2000, 7800 + tier * tier * 180 + (rush ? 2200 : 0) - 700 * pack.coat());
            for (var target : targets) {
                var def = target.battle();
                var skills = ctx.content().enemyKit(target.code()).stream().map(s -> new HomesteadDuel.SkillSlot(s, 1)).toList();
                var foe = new HomesteadDuel.Foe(def, false, skills, scale, health, attack, slots[foes.size()], target.code());
                foes.add(foe);
                enemies.add(new Enemy(target.code(), def.name(), def.nameEn(), foe.slot(), foe.maxHp(), def.move(), def.weak(), def.tough()));
            }
            var gear = ctx.hands().gear().atLevel(1);
            var battle = new Battle(HomesteadDuel.maxHp(gear), gear.weapon(), gear.professions().primaryLevel(gear.weapon()), enemies);
            int risk = Math.max(4, 10 + danger + (rush ? 4 : 0) - ctx.value(TRIP + "STONE") - GUARD.bonus(ctx));
            var brief = new Brief(lead.code(), lead.battle().name(), lead.battle().nameEn(), level, rush, linked, risk, attempts, null, battle);
            return new Challenge(id, seed, brief, lead, null, foes);
        }

        boolean gather = kind == Kind.WORK;
        boolean linked = ctx.value(TRIP + "CHAIN_" + kind) > 0;
        var specialty = gather ? line.gather : line.process;
        boolean local = opening || random.nextInt(4) == 0;
        var production = ctx.content().production();
        var pool = production.actions().stream().filter(a -> a.level() == level && a.yields().size() == 1
                && !route.item().equals(a.yields().getFirst().item())
                && a.consumesMaterials() != gather && (!local || a.skill().equals(specialty))).toList();
        var action = pool.get(random.nextInt(pool.size()));
        var work = ctx.hands().work().apply(action);
        var output = action.yields().getFirst();
        int turns = 3 + random.nextInt(4);
        long total = (output.qty() + output.maxQty()) * turns;
        // 顺水够交基础产量，急流则要靠效率、工具或上格备料。开局按最低产量保底。
        long goal = opening ? output.qty() * 2 : Math.max(1, total * (82 + level + (rush ? 38 : 0)) / 200);
        long limit = action.baseMs() * (turns + (linked ? 1 : 0));
        long per = HomesteadEngine.msPerItem(action.baseMs(), work.level(), work.bonus().speedBp(), level, false);
        var job = new Job(action.skill(), work.level(), output.item(), goal, per, limit,
                HomesteadEngine.totalEfficiencyBp(work.bonus().efficiencyBp(), work.level(), level, false),
                output.qty(), output.maxQty());
        int risk = Math.max(1, 4 + danger / 2 + (rush ? 3 : 0) - ctx.value(TRIP + "RANCH") - LABOR.bonus(ctx));
        var brief = new Brief(action.code(), action.name(), action.nameEn(), level, rush, linked, risk, attempts, job, null);
        return new Challenge(id, seed, brief, action, work, List.of());
    }

    private static Report produce(Context ctx, Challenge challenge) {
        var a = challenge.action;
        var job = challenge.brief.job;
        var work = challenge.work;
        if (work.level() < a.level()) throw new IllegalArgumentException("手艺等级不足，请换一条水路");
        // 船家供料，成品交给船家。每轮最多 1 次自然执行 + 4 份效率，独立于玩家的存货与稀有保底。
        var supplies = new HashMap<String, Long>();
        for (var input : a.inputs()) supplies.merge(input.item(), 5 * input.qty(), Long::sum);
        var rounds = new ArrayList<Round>();
        int level = work.level();
        long elapsed = 0, amount = 0, xp = work.xp(), carry = 0, earned = 0;
        while (amount < job.goal() && elapsed < job.limitMs()) {
            var input = new HomesteadEngine.SettleInput(a, level, xp, rounds.size(), 0, elapsed, job.limitMs(),
                    supplies, work.bonus(), List.of(), job.limitMs(), challenge.seed, Map.of(), null, carry, List.of(), work.arts());
            var part = HomesteadEngine.settle(input, ctx.content(), null, null, 1);
            if (part.completions() == 0) break;
            level = part.levelAfter();
            xp = part.xpAfter();
            carry = part.xpCarryBpAfter();
            earned += part.xpCredited();
            elapsed = job.limitMs() - part.leftoverMs();
            amount += part.gained().getOrDefault(job.item(), 0L);
            rounds.add(new Round(elapsed, amount));
        }
        boolean won = amount >= job.goal();
        return new Report(challenge.id, challenge.brief, won, won ? 0 : challenge.brief.risk, won ? earned : 0,
                rounds, null, won ? Map.of(job.item(), 1L) : Map.of());
    }

    private static Report fight(Context ctx, Challenge challenge) {
        var brief = challenge.brief;
        var gear = ctx.hands().gear().atLevel(1);
        var plan = ctx.hands().plan();
        var foes = challenge.foes;
        long hp = brief.battle.hp();
        int power = 1000 * ctx.value(TRIP + "BLADE");
        var result = HomesteadDuel.duel(foes, gear, power, challenge.seed, hp, hp, missing -> 0, plan, HomesteadDuel.MAX_EVENTS);
        var outcome = result.outcome();
        long enemyHp = HomesteadDuel.groupMax(foes);
        long mana = foes.stream().mapToLong(f -> f.def().stats().mp()).sum();
        var wave = HomesteadBattleLog.wave(brief.code, brief.name, false, foes.size(), outcome.won(), hp, hp,
                plan.playerMpMax(), plan.playerMpMax(), enemyHp, enemyHp, mana, mana, foes, result);
        wave.put("cooldownBp", gear.stats().cooldownBp());
        long xp = 0;
        var loot = new HashMap<String, Long>();
        if (outcome.won()) {
            for (var foe : foes) {
                var monster = ctx.content().monster(foe.code());
                xp += monster.xp();
                if (!monster.yields().isEmpty()) loot.merge(monster.yields().getFirst().item(), 1L, Long::sum);
            }
            xp = xp * (10000 + gear.stats().value(CombatStat.XP_BONUS)) / 10000;
        }
        int loss = outcome.won() ? 1 + (int) ((brief.risk - 1) * (hp - Math.min(hp, outcome.hp())) / hp) : brief.risk;
        return new Report(challenge.id, brief, outcome.won(), loss, xp, List.of(), wave, loot);
    }
}
