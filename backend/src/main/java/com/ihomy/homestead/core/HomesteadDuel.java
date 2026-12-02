package com.ihomy.homestead.core;

import com.ihomy.homestead.content.ActionDef.BattleDef;
import com.ihomy.homestead.content.AttackType;
import com.ihomy.homestead.content.BattleSkillDef;
import com.ihomy.homestead.content.EquipmentDef.Attrs;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongUnaryOperator;

/**
 * A single work encounter. Every swing derives from the completion seed, including offline settlement.
 *
 * 带主动技能的版本:双方各有 HP/MP。一波可以同时有多只怪(副本 2~5 只),玩家单体技能只打当前最前那只,
 * 群体技能同时结算全部存活怪;每只怪按自身模板技能与蓝量单独判定。所有掷点仍然来自
 * mix64(seed + turn * GOLDEN),同一场战斗离线补算与在线一致。
 */
public final class HomesteadDuel {
    private HomesteadDuel() {}

    public static final int MAX_TIME_MS = 300_000;
    /** 每己方回合回蓝(技能栏之外的自然回复) */
    static final int MP_REGEN = 6;
    static final int ENEMY_MP_REGEN = 4;
    /** 单场战斗最多保留的事件条数,超过后只保留收尾事件 */
    public static final int MAX_EVENTS = 72;

    public record Loadout(AttackType weapon, Attrs attrs, HomesteadProfessions professions, HomesteadBonus.CombatTraits affixes) {
        public Loadout(AttackType weapon, Attrs attrs, HomesteadProfessions professions) {
            this(weapon, attrs, professions, HomesteadBonus.CombatTraits.NONE);
        }
        public static final Loadout UNARMED = new Loadout(null, Attrs.ZERO);

        public Loadout(AttackType weapon, Attrs attrs) {
            this(weapon, attrs, null);
        }

        Loadout atLevel(int legacyLevel) {
            return professions == null ? new Loadout(weapon, attrs, HomesteadProfessions.migrate(legacyLevel, weapon), affixes) : this;
        }

        private int armorFifths() {
            return attrs.def() * 5 + professions.levelOf("QI");
        }

        /** Uses the equipped instances' post-quality, enhancement and refinement attributes. */
        public CombatStats stats() {
            if (professions == null) return atLevel(1).stats();
            int attack = attrs.atk(), defense = attrs.def();
            int training = professions.levelOf("ATTACK");
            int haste = Math.min(2500, attack * 8 + defense * 2);
            int speed = (int) (speedBp(weapon) * (10000L + haste) * (2000 + training) / 20000000);
            var trainingTraits = professions.traits();
            speed = speed * 10000 / (10000 - trainingTraits.speedBp());
            int resist = armorResistanceBp(armorFifths());
            return new CombatStats(speed, Math.min(7500, 500 + attack * 8 + trainingTraits.critBp() + affixes.critBp()),
                    Math.min(1200, attack * 10) + trainingTraits.hitBp() + affixes.hitBp(),
                    Math.min(2300, 800 + defense * 12 + affixes.evadeBp()), resist, resist, HIT_CAP_BP,
                    Math.min(500, trainingTraits.lifeStealBp() + affixes.lifeStealBp()), trainingTraits.blockBp(),
                    trainingTraits.controlResistBp(), Math.min(800, trainingTraits.pierceBp() + affixes.pierceBp()),
                    Math.min(3500, affixes.reflectBp()), trainingTraits.mpRegenTenths(), trainingTraits.speedBp());
        }
    }

    private static final int HIT_CAP_BP = 9900;
    private static final int SWING_MS = 2000;

    private static int armorResistanceBp(int fifths) {
        return (int) (10000L * fifths / (500 + Math.max(0, fifths)));
    }

    public record Derived(long maxHp, long maxMp, double armor, double elementResist,
                          int hitBp, int intervalMs, int critBp, long damage) {}

    public static Derived derived(Loadout gear, int powerBp) {
        gear = gear.atLevel(1);
        CombatStats stats = gear.stats();
        int hit = hitBp(gear.weapon(), stats.hitBonusBp(), 0);
        double armor = gear.armorFifths() / 5.0;
        return new Derived(maxHp(gear), playerMpMax(gear), armor, armor, hit,
                (SWING_MS * 10000 + stats.speedBp() / 2) / stats.speedBp(),
                critBp(gear.weapon(), stats.critBp(), hit), basicDamage(gear.weapon(), attack(gear, powerBp)));
    }

    private static int hitBp(AttackType weapon, int bonus, int dodge) {
        return Math.clamp((weapon == null ? 8500 : weapon.accuracy) + bonus - dodge, 1000, HIT_CAP_BP);
    }

    static int critBp(AttackType weapon, int bonus, int hit) {
        int ranged = weapon != null && weapon.group == AttackType.Group.RANGED ? hit * 3 / 10 : 0;
        return Math.clamp(bonus + ranged, 0, 7500);
    }

    private static long basicDamage(AttackType weapon, long attack) {
        return Math.max(1, attack * (weapon == null ? 90 : weapon.damagePercent) / 100);
    }
    public record CombatStats(int speedBp, int critBp, int hitBonusBp, int evadeBp,
                              int physicalResistBp, int magicResistBp, int hitCapBp, int lifeStealBp, int blockBp,
                              int controlResistBp, int pierceBp, int reflectBp, int mpRegenTenths, int hasteBp) {}
    public record Matchup(int hitBp, int dodgeBp, int resistBp) {}

    /**
     * 一只敌人的模板、它的技能模板与血量档(终局首领 ×1.3)。
     * scaleBp 是整波只数的强度折算:一窝怪总血与总伤害控制在单只的 2~2.5 倍内,
     * 否则三只同时出手会让副本变成数值墙。
     * toughBp 与 attackToughBp 分别叠加地区深度和所选难度，再按本波只数折算血量和伤害。
     */
    public record Foe(BattleDef def, boolean finalBoss, List<SkillSlot> skills, int scaleBp, int toughBp, int attackToughBp) {
        public Foe {
            skills = skills == null ? List.of() : List.copyOf(skills);
            scaleBp = scaleBp <= 0 ? 10000 : Math.clamp(scaleBp, 1000, 10000);
            toughBp = toughBp <= 0 ? 10000 : Math.clamp(toughBp, 1000, 1_000_000);
            attackToughBp = attackToughBp <= 0 ? 10000 : Math.clamp(attackToughBp, 1000, 1_000_000);
        }

        public Foe(BattleDef def, boolean finalBoss, List<SkillSlot> skills, int scaleBp, int toughBp) {
            this(def, finalBoss, skills, scaleBp, toughBp, toughBp);
        }

        public Foe(BattleDef def, boolean finalBoss, List<SkillSlot> skills, int scaleBp) {
            this(def, finalBoss, skills, scaleBp, 10000);
        }

        public Foe(BattleDef def, boolean finalBoss) {
            this(def, finalBoss, List.of(), 10000, 10000);
        }

        public long maxHp() {
            return Math.max(1, enemyMax(def, finalBoss) * scaleBp / 10000 * toughBp / 10000);
        }
    }

    public static int speedBp(AttackType type) {
        int interval = type == null ? 12 : type.interval;
        return (100_000 + interval / 2) / interval;
    }

    static int interval(int speed) {
        return Math.max(1, (SWING_MS * 10000 + speed / 2) / speed);
    }

    public static Matchup matchup(BattleDef monster, AttackType weapon) {
        int accuracy = weapon == null ? 8500 : weapon.accuracy;
        if (weapon == null) {
            int dodge = monster.dodge() == AttackType.Group.MELEE ? 2200 : 600;
            return new Matchup(accuracy - dodge, dodge, 0);
        }
        var defense = monster.defenses().get(weapon);
        return new Matchup(Math.clamp(accuracy - defense.dodgeBp(), 1000, HIT_CAP_BP), defense.dodgeBp(), defense.resistBp());
    }

    public static Matchup equippedMatchup(BattleDef monster, Loadout gear) {
        return equippedMatchup(monster, gear.weapon(), gear.stats());
    }

    private static Matchup equippedMatchup(BattleDef monster, AttackType weapon, CombatStats stats) {
        var base = matchup(monster, weapon);
        return new Matchup(hitBp(weapon, stats.hitBonusBp(), base.dodgeBp()), base.dodgeBp(),
                piercedResistance(base.resistBp(), stats.pierceBp()));
    }

    private static int piercedResistance(int resist, int pierceBp) {
        return resist > 0 ? resist * (10000 - pierceBp) / 10000 : resist;
    }

    public static long attack(Loadout gear, int powerBp) {
        return (gear.atLevel(1).professions().baseAttack(gear.weapon()) + (long) gear.attrs().atk()) * (10000L + powerBp) / 10000;
    }

    public static boolean wins(BattleDef monster, int level, Loadout gear, int powerBp, long seed) {
        long max = maxHp(level, gear);
        return fight(monster, level, gear, powerBp, seed, max, max, false, (missing) -> 0).won();
    }

    public record Outcome(boolean won, long hp, long damage, int swings, int hits, int crits, int meals, int turns,
                          String attackType, long damageTaken, int durationMs) {
        public Outcome(boolean won, long hp, long damage, int swings, int hits, int crits, int meals,
                       int turns, String attackType, long damageTaken) {
            this(won, hp, damage, swings, hits, crits, meals, turns, attackType, damageTaken, 0);
        }
    }
    public static long maxHp(Loadout gear) { return gear.atLevel(1).professions().maxHp(gear.attrs().hp()); }

    public static long maxHp(int level, Loadout gear) { return maxHp(gear.atLevel(level)); }

    /** 玩家蓝量上限:等级越高越能连续放技能(150 级 360 点,足够一轮副本连放) */
    public static long playerMpMax(Loadout gear) { return gear.atLevel(1).professions().maxMp(); }

    /** 怪物蓝量上限:按战力给,够放两三次模板技能 */
    public static long enemyMpMax(int power) { return 30L + Math.max(0, power) / 4; }

    /** 怪物血量上限(与旧公式一致,战报头部用它画血条) */
    public static long enemyMax(BattleDef monster, boolean finalBoss) {
        return (21L + 3L * monster.power() / 4) * (finalBoss ? 130 : 100) / 100;
    }

    /** 一波多只怪的总血量上限(战报与血条用) */
    public static long groupMax(List<Foe> foes) {
        long sum = 0;
        for (Foe foe : foes) sum += foe.maxHp();
        return Math.max(1, sum);
    }

    // ---------------------------------------------------------------- 主动技能层

    /** 一路技能栏上的技能与它当前的等级 */
    public record SkillSlot(BattleSkillDef def, int level, HomesteadCombatBook.Trigger trigger) {
        public SkillSlot(BattleSkillDef def, int level) { this(def, level, HomesteadCombatBook.Trigger.ALWAYS); }
        public SkillSlot {
            level = Math.max(1, level);
        }
        public String code() {
            return def.code();
        }
    }

    /** 一场战斗用的技能栏:顺序即优先级 */
    public record SkillBook(List<SkillSlot> slots) {
        public static final SkillBook EMPTY = new SkillBook(List.of());
        public SkillBook {
            slots = slots == null ? List.of() : List.copyOf(slots);
        }
    }

    /** 一场战斗的技能配置;passives 是学会后被动的常驻效果,不进技能栏也不占出手 */
    public record BattlePlan(SkillBook skills, List<SkillSlot> monsterSkills, List<SkillSlot> passives,
                             long playerMpMax, long enemyMpMax) {
        public static final BattlePlan NONE = new BattlePlan(SkillBook.EMPTY, List.of(), List.of(), 0, 0);
        public BattlePlan(SkillBook skills, List<SkillSlot> monsterSkills, long playerMpMax, long enemyMpMax) {
            this(skills, monsterSkills, List.of(), playerMpMax, enemyMpMax);
        }
        public BattlePlan {
            skills = skills == null ? SkillBook.EMPTY : skills;
            monsterSkills = monsterSkills == null ? List.of() : List.copyOf(monsterSkills);
            passives = passives == null ? List.of() : List.copyOf(passives);
        }
    }

    /**
     * 一条对局事件:actor 0=玩家 1=怪物;hp/mp 是该角色事件后的数值(怪物侧为整波合计)。
     * kind:BASIC 普攻 / SKILL 技能伤害 / HEAL 治疗 / BUFF 增益或减益 / DOT 持续伤害 /
     *       EAT 吃干粮 / REFLECT 反弹 / END 收尾(其掉血为终局血量)。
     */
    public record Event(int turn, int actor, String kind, String skill, long value, long hp, long mp, int atMs) {}

    /** 一场战斗的完整结果:聚合结论 + 逐回合事件 + 各技能施放次数(用于熟练度) */
    public record ControlSummary(int actor, int targetIndex, int successes, int resisted, int immune,
                                 int interrupted, int controlledMs, int frozenMs) {}
    public record BattleReport(Outcome outcome, List<Event> events, Map<String, Integer> casts, List<ControlSummary> controls) {}

    public static final String EVENT_BASIC = "BASIC";
    public static final String EVENT_SKILL = "SKILL";
    public static final String EVENT_HEAL = "HEAL";
    public static final String EVENT_BUFF = "BUFF";
    public static final String EVENT_DOT = "DOT";
    public static final String EVENT_EAT = "EAT";
    public static final String EVENT_REFLECT = "REFLECT";
    public static final String EVENT_END = "END";

    public static Outcome fight(BattleDef monster, int level, Loadout gear, int powerBp, long seed,
                                long playerMax, long startingHp, boolean finalBoss,
                                LongUnaryOperator heal) {
        return duel(List.of(new Foe(monster, finalBoss)), level, gear, powerBp, seed, playerMax, startingHp, heal,
                BattlePlan.NONE, 0).outcome();
    }

    /**
     * 单只怪的战斗(旧口径,等同于只有一只的群战)。
     * maxEvents<=0 时不记录事件(挂机批量结算只累计施放次数)。
     */
    public static BattleReport duel(BattleDef monster, int level, Loadout gear, int powerBp, long seed,
                                    long playerMax, long startingHp, boolean finalBoss,
                                    LongUnaryOperator heal, BattlePlan plan, int maxEvents) {
        return duel(List.of(new Foe(monster, finalBoss)), level, gear, powerBp, seed, playerMax, startingHp, heal,
                plan, maxEvents);
    }

    /** 一波多只怪的战斗;事件上限见 MAX_EVENTS,收尾事件总会保留。 */
    public static BattleReport duel(List<Foe> foes, int level, Loadout gear, int powerBp, long seed,
                                    long playerMax, long startingHp, LongUnaryOperator heal,
                                    BattlePlan plan, int maxEvents) {
        return duel(foes, gear.atLevel(level), powerBp, seed, playerMax, startingHp, heal, plan, maxEvents);
    }

    public static BattleReport duel(List<Foe> foes, Loadout gear, int powerBp, long seed,
                                    long playerMax, long startingHp, LongUnaryOperator heal,
                                    BattlePlan plan, int maxEvents) {
        return new Encounter(foes, gear.atLevel(1), powerBp, seed, playerMax, startingHp, heal,
                plan == null ? BattlePlan.NONE : plan, maxEvents).run();
    }

    private record Buff(String stat, int value, int expiresMs) {}
    private record Dot(String skill, long damage, int nextTickMs, int expiresMs, int owner) {}

    /** One independent action clock. Cooldowns start on completion or interruption. */
    private static final class ActorClock {
        int readyAtMs;
        int castStartMs;
        SkillSlot casting;
        int frozenUntil;
        int controlledUntil, controlledMs, frozenMs;
        int resisted, immune, interrupted;
        int controls;
        int controlTimeMs;
        final Map<String, Integer> cooldowns = new LinkedHashMap<>();

        ControlSummary summary(int actor, int index, int end) {
            return new ControlSummary(actor, index, controls, resisted, immune, interrupted,
                    controlledMs - Math.max(0, controlledUntil - end), frozenMs - Math.max(0, frozenUntil - end));
        }
    }

    private static final class FoeState {
        final BattleDef def;
        final boolean finalBoss;
        final List<SkillSlot> skills;
        final int scaleBp;
        final int toughBp;
        final long maxHp;
        long hp;
        long mp;
        final long mpMax;
        boolean alive = true;
        int defeatedAtMs = MAX_TIME_MS;
        final ActorClock clock = new ActorClock();
        final List<Buff> buffs = new ArrayList<>();
        final int index;

        FoeState(Foe foe, int index, long mpMax) {
            this.def = foe.def();
            this.finalBoss = foe.finalBoss();
            this.skills = foe.skills();
            this.scaleBp = foe.scaleBp();
            this.toughBp = foe.attackToughBp();
            this.index = index;
            this.maxHp = foe.maxHp();
            this.hp = this.maxHp;
            this.mpMax = mpMax;
            this.mp = mpMax;
        }

        long hurt(long value, int atMs) {
            long applied = Math.min(hp, value);
            hp -= applied;
            if (hp == 0) {
                alive = false;
                defeatedAtMs = atMs;
            }
            return applied;
        }
    }

    private static final class Encounter {
        private final List<FoeState> foes;
        private final Loadout gear;
        private final AttackType weapon;
        private final CombatStats ratings;
        private final long seed;
        private final long playerMax;
        private final LongUnaryOperator heal;
        private final BattlePlan plan;
        private final int maxEvents;
        private final long enemyMaxAgg;
        private final long attackPower;
        private final long defenseDamage;
        private final long playerDamage;

        private long playerHp, playerMp;
        private long damageTaken;
        private int swings, hits, crits, meals, turn, now, serial, controlRoll, nextRegenMs = 1000, regenTenths;
        private final ActorClock playerClock = new ActorClock();
        private final Map<String, Integer> castCount = new LinkedHashMap<>();
        private final List<Buff> playerBuffs = new ArrayList<>();
        private final List<Dot> dots = new ArrayList<>();
        private final List<Event> events;


        Encounter(List<Foe> roster, Loadout gear, int powerBp, long seed,
                  long playerMax, long startingHp, LongUnaryOperator heal,
                  BattlePlan plan, int maxEvents) {
            this.gear = gear;
            this.weapon = gear.weapon();
            this.ratings = gear.stats();
            this.seed = seed;
            this.playerMax = playerMax;
            this.heal = heal;
            this.plan = plan;
            this.maxEvents = Math.clamp(maxEvents, 0, MAX_EVENTS);
            this.foes = new ArrayList<>(roster.size());
            for (int i = 0; i < roster.size(); i++) {
                foes.add(new FoeState(roster.get(i), i, plan.enemyMpMax()));
            }
            this.enemyMaxAgg = Math.max(1, groupMax(roster));
            this.playerHp = Math.min(startingHp, playerMax);
            this.playerMp = plan.playerMpMax();
            // 被动技能常驻:效果按技能等级放大,整场不失效(不进技能栏、不占出手)
            for (SkillSlot slot : plan.passives()) {
                for (BattleSkillDef.Effect effect : slot.def().effects()) {
                    playerBuffs.add(new Buff(effect.stat(), slot.def().scaledEffect(effect, slot.level()), Integer.MAX_VALUE));
                }
            }
            this.attackPower = attack(gear, powerBp);
            this.defenseDamage = 10L + gear.professions().levelOf("QI");
            // 普攻按武器倍率(100 = 100%)折一次,抗性在每次出手时按目标单独结算
            this.playerDamage = basicDamage(weapon, attackPower);
            this.events = maxEvents > 0 ? new ArrayList<>(Math.min(maxEvents, 24)) : null;
            playerClock.readyAtMs = interval(playerSpeed());
            for (var foe : foes) foe.clock.readyAtMs = interval(foeSpeed(foe));
        }

        BattleReport run() {
            while (now < MAX_TIME_MS && !allDead() && playerHp > 0) {
                int next = Math.min(nextRegenMs, playerClock.readyAtMs);
                for (var foe : foes) if (foe.alive) next = Math.min(next, foe.clock.readyAtMs);
                for (var dot : dots) next = Math.min(next, dot.nextTickMs());
                now = Math.min(next, MAX_TIME_MS);
                if (next > now) break;
                playerBuffs.removeIf(buff -> buff.expiresMs() <= now);
                for (var foe : foes) foe.buffs.removeIf(buff -> buff.expiresMs() <= now);
                if (now == nextRegenMs) {
                    regenTenths += ratings.mpRegenTenths();
                    playerMp = Math.min(plan.playerMpMax(), playerMp + MP_REGEN + regenTenths / 10);
                    regenTenths %= 10;
                    for (var foe : foes) foe.mp = Math.min(foe.mpMax, foe.mp + ENEMY_MP_REGEN);
                    nextRegenMs += 1000;
                }
                tickDots();
                if (allDead()) break;
                if (playerClock.readyAtMs == now) act(null);
                for (var foe : foes) if (foe.alive && playerHp > 0 && foe.clock.readyAtMs == now) act(foe);
            }
            return report();
        }

        private BattleReport report() {
            long enemyLeft = enemyHp();
            boolean won = playerHp > 0 && (allDead() || playerHp * enemyMaxAgg > enemyLeft * playerMax);
            var outcome = new Outcome(won, won ? playerHp : 0, enemyMaxAgg - Math.max(0, enemyLeft), swings, hits, crits,
                    meals, turn, weapon == null ? "UNARMED" : weapon.name(), damageTaken, now);
            if (events != null) {
                if (events.size() >= maxEvents) {
                    events.removeLast();
                }
                events.add(new Event(turn, 0, EVENT_END, null, won ? 1 : 0, won ? playerHp : 0, playerMp, now));
            }
            List<ControlSummary> summaries = new ArrayList<>();
            summaries.add(playerClock.summary(0, 0, now));
            for (var foe : foes) summaries.add(foe.clock.summary(1, foe.index, Math.min(now, foe.defeatedAtMs)));
            return new BattleReport(outcome, events == null ? List.of() : List.copyOf(events),
                    Map.copyOf(castCount), List.copyOf(summaries));
        }

        private void act(FoeState foe) {
            boolean player = foe == null;
            ActorClock clock = player ? playerClock : foe.clock;
            int actor = player ? 0 : 1;
            int swing = interval(player ? playerSpeed() : foeSpeed(foe));
            SkillSlot slot = clock.casting;
            if (slot != null) {
                clock.casting = null;
                clock.cooldowns.put(slot.code(), now + slot.def().cdMs());
                clock.readyAtMs = now + swing + slot.def().recoverMs();
                long draw = HomesteadEngine.mix64(seed + serial++ * 0x9E3779B97F4A7C15L);
                if (player) castPlayer(slot, draw); else castFoe(foe, slot, draw);
                turn++;
                return;
            }
            slot = player ? pickPlayerSkill() : pickFoeSkill(foe);
            if (slot != null) {
                if (player) playerMp -= slot.def().mp(); else foe.mp -= slot.def().mp();
                clock.casting = slot;
                clock.castStartMs = now;
                int duration = slot.def().castMs();
                if (player) duration = duration * 2000 / (2000 + gear.professions().levelOf("ATTACK"))
                        * (10000 - ratings.hasteBp()) / 10000;
                clock.readyAtMs = now + Math.max(1, duration);
                emit("CAST", actor, slot.code(), clock.readyAtMs - now);
            } else {
                clock.readyAtMs = now + swing;
                long draw = HomesteadEngine.mix64(seed + serial++ * 0x9E3779B97F4A7C15L);
                if (player) basicPlayer(draw); else basicFoe(foe, draw);
                turn++;
            }
        }

        // ------------------------------------------------------------ 玩家出手

        private SkillSlot pickPlayerSkill() {
            for (SkillSlot slot : plan.skills().slots()) {
                BattleSkillDef def = slot.def();
                if (playerClock.cooldowns.getOrDefault(def.code(), 0) > now) continue;
                if (playerMp < def.mp()) continue;
                if (!slot.trigger().holds(playerHp, playerMax, playerMp, plan.playerMpMax(),
                        active(playerBuffs, BattleSkillDef.STAT_SILENCE) || active(playerBuffs, BattleSkillDef.STAT_BLIND),
                        front() != null && "BOSS".equals(front().def.kind()))) continue;
                if (active(playerBuffs, BattleSkillDef.STAT_SILENCE) && !hasEffect(def, BattleSkillDef.STAT_CLEANSE)) continue;
                if (BattleSkillDef.TYPE_HEAL.equals(def.type()) && playerHp * 100 >= playerMax * 95) continue;
                if (BattleSkillDef.TYPE_RESTORE.equals(def.type()) && playerMp * 100 >= plan.playerMpMax() * 95
                        && !hasEffect(def, BattleSkillDef.STAT_HEAL)) continue;
                return slot;
            }
            return null;
        }

        private void castPlayer(SkillSlot slot, long draw) {
            BattleSkillDef def = slot.def();
            int level = slot.level();
            castCount.merge(def.code(), 1, Integer::sum);
            String skill = def.code();
            switch (def.type()) {
                case BattleSkillDef.TYPE_ATTACK -> {
                    List<FoeState> targets = targetsFor(def);
                    long total = 0;
                    swings++;
                    boolean hit = isHit(draw, playerHit(def));
                    boolean crit = hit && isCrit(draw, playerCrit(def));
                    if (hit) {
                        hits++;
                        if (crit) crits++;
                        for (FoeState target : targets) {
                            if (target == null || !target.alive) continue;
                            long value = applyOutgoingBuffs(skillRaw(def, level, target), target);
                            if (crit) value += (value + 1) / 2;
                            total += target.hurt(value, now);
                        }
                    }
                    int lifesteal = Math.min(10000, ratings.lifeStealBp()
                            + instantValue(def, BattleSkillDef.STAT_LIFESTEAL)
                            + buffValue(playerBuffs, BattleSkillDef.STAT_LIFESTEAL));
                    if (total > 0 && lifesteal > 0) {
                        long restored = Math.min(playerMax - playerHp, total * lifesteal / 10000);
                        playerHp += restored;
                        emit(EVENT_HEAL, 0, skill, restored);
                    }
                    for (FoeState target : targets) {
                        if (!target.alive) continue;
                        if (hasEffect(def, BattleSkillDef.STAT_DISPEL)) dispel(target.buffs);
                        applyLingering(def, level, playerBuffs, target.buffs, target);
                    }
                    emit(EVENT_SKILL, 0, skill, total);
                }
                case BattleSkillDef.TYPE_DOT -> {
                    List<FoeState> targets = targetsFor(def);
                    for (FoeState target : targets) {
                        if (target == null || !target.alive) continue;
                        dots.add(new Dot(skill, dotPerTurn(def, level, target), now + 1000, now + def.durationMs(), target.index));
                    }
                    emit(EVENT_BUFF, 0, skill, 0);
                }
                case BattleSkillDef.TYPE_HEAL -> {
                    long restored = Math.min(playerMax - playerHp,
                            playerMax * def.scaledPower(level) / 10000);
                    playerHp += restored;
                    emit(EVENT_HEAL, 0, skill, restored);
                }
                case BattleSkillDef.TYPE_RESTORE -> {
                    long restored = Math.min(plan.playerMpMax() - playerMp,
                            plan.playerMpMax() * def.scaledPower(level) / 10000);
                    playerMp += restored;
                    emit(EVENT_SKILL, 0, skill, restored);
                    int healBp = instantValue(def, BattleSkillDef.STAT_HEAL);
                    if (healBp > 0) {
                        long hp = Math.min(playerMax - playerHp, playerMax * healBp / 10000);
                        playerHp += hp;
                        emit(EVENT_HEAL, 0, skill, hp);
                    }
                }
                default -> {
                    List<FoeState> targets = targetsFor(def);
                    for (FoeState target : targets) {
                        if (target == null) continue;
                        applyLingering(def, level, playerBuffs, target.buffs, target);
                        if (hasEffect(def, BattleSkillDef.STAT_DISPEL)) dispel(target.buffs);
                    }
                    emit(EVENT_BUFF, 0, skill, 0);
                }
            }
        }

        /** 单体技能打当前最前那只,群体技能打全部存活;都为空时返回空表(不抛 NPE) */
        private List<FoeState> targetsFor(BattleSkillDef def) {
            if (def.aoe()) return aliveFoes();
            FoeState target = front();
            return target == null ? List.of() : List.of(target);
        }

        private void basicPlayer(long draw) {
            FoeState target = front();
            if (target == null) return;
            swings++;
            long value = 0;
            if (isHit(draw, playerHit(null))) {
                long raw = Math.max(1, playerDamage * (10000 - targetResist(target)) / 10000);
                value = applyOutgoingBuffs(raw, target);
                hits++;
                if (isCrit(draw, playerCrit(null))) {
                    value += (value + 1) / 2;
                    crits++;
                }
            }
            value = target.hurt(value, now);
            int lifesteal = Math.min(10000, ratings.lifeStealBp() + buffValue(playerBuffs, BattleSkillDef.STAT_LIFESTEAL));
            long restored = Math.min(playerMax - playerHp, value * lifesteal / 10000);
            if (restored > 0) {
                playerHp += restored;
                emit(EVENT_HEAL, 0, null, restored);
            }
            emit(EVENT_BASIC, 0, null, value);
        }

        // ------------------------------------------------------------ 怪物出手

        private SkillSlot pickFoeSkill(FoeState foe) {
            // 优先用自己模板上的技能;老入口(单只怪)由 plan 统一提供
            List<SkillSlot> pool = foe.skills.isEmpty() ? plan.monsterSkills() : foe.skills;
            for (SkillSlot slot : pool) {
                BattleSkillDef def = slot.def();
                if (foe.clock.cooldowns.getOrDefault(def.code(), 0) > now) continue;
                if (foe.mp < def.mp() || active(foe.buffs, BattleSkillDef.STAT_SILENCE)) continue;
                return slot;
            }
            return null;
        }

        private void castFoe(FoeState foe, SkillSlot slot, long draw) {
            BattleSkillDef def = slot.def();
            int level = slot.level();
            String skill = def.code();
            if (BattleSkillDef.TYPE_ATTACK.equals(def.type())) {
                long raw = Math.max(1, foeDamage(foe) * (long) def.scaledPower(level) / 10000);
                long value = Math.min(playerHp, foeStrike(foe, raw, draw));
                damageTaken += value;
                playerHp -= value;
                int lifesteal = instantValue(def, BattleSkillDef.STAT_LIFESTEAL);
                if (value > 0 && lifesteal > 0) {
                    foe.hp = Math.min(foe.maxHp, foe.hp + value * lifesteal / 10000);
                }
                emit(EVENT_SKILL, 1, skill, value);
                onPlayerHurt(foe, value);
            } else {
                applyLingering(def, level, foe.buffs, playerBuffs, null);
                emit(EVENT_BUFF, 1, skill, 0);
            }
        }

        private void basicFoe(FoeState foe, long draw) {
            long value = Math.min(playerHp, foeStrike(foe, foeDamage(foe), draw));
            damageTaken += value;
            playerHp -= value;
            emit(EVENT_BASIC, 1, null, value);
            onPlayerHurt(foe, value);
        }

        // ------------------------------------------------------------ 判定与伤害

        private static boolean isHit(long draw, int hitBp) {
            return Long.remainderUnsigned(draw, 10_000) < hitBp;
        }

        private static boolean isCrit(long draw, int critBp) {
            return (draw >>> 32) % 10000 < critBp;
        }

        /** 一只怪一次出手:命中 → 抗性 → 玩家防护/减伤/敌方衰弱 → 暴击 */
        private long foeStrike(FoeState foe, long raw, long draw) {
            if (!isHit(draw, foeHit(foe))) return 0;
            int resist = foeResistance(foe);
            long damage = Math.max(1, raw * (10000 - resist) / 10000 * (10000 - ratings.blockBp()) / 10000);
            damage = damage * (10000 - Math.min(9000, buffValue(playerBuffs, BattleSkillDef.STAT_DEFENSE))) / 10000;
            damage = damage * (10000 - Math.min(9000, buffValue(playerBuffs, BattleSkillDef.STAT_GUARD))) / 10000;
            damage = damage * (10000 - Math.min(9000, buffValue(foe.buffs, BattleSkillDef.STAT_WEAKEN))) / 10000;
            damage = Math.max(1, damage);
            if (isCrit(draw, 500)) damage += (damage + 1) / 2;
            return damage;
        }

        /** 玩家受击后的连带效果:反击姿态反弹,然后才是吃干粮 */
        private void onPlayerHurt(FoeState foe, long value) {
            reflect(foe, value);
            if (value > 0 && playerHp > 0) eat();
        }

        private long skillRaw(BattleSkillDef def, int level, FoeState target) {
            int resist = piercedResistance(targetResist(target), Math.min(9000, instantValue(def, BattleSkillDef.STAT_PIERCE)));
            // Both shield attacks use the same Qi-derived base as the counterattack stance.
            long base = switch (def.code()) {
                case "WARD_BASH", "WARD_SWEEP" -> defenseDamage;
                default -> attackPower;
            };
            long raw = base * def.scaledPower(level) / 10000;
            return Math.max(1, raw * (10000 - resist) / 10000);
        }

        /** 持续伤害每跳的数值:中毒按目标血量上限的百分比,灼烧按攻击力且不吃抗性 */
        private long dotPerTurn(BattleSkillDef def, int level, FoeState target) {
            int power = def.scaledPower(level);
            if (BattleSkillDef.DOT_POISON.equals(def.dotKind())) {
                return Math.max(1, target.maxHp * power / 10000);
            }
            if (BattleSkillDef.DOT_BURN.equals(def.dotKind())) {
                return Math.max(1, attackPower * power / 10000);
            }
            return applyOutgoingBuffs(skillRaw(def, level, target), target);
        }

        private long applyOutgoingBuffs(long raw, FoeState target) {
            long out = raw * (10000 + buffValue(playerBuffs, BattleSkillDef.STAT_ATTACK)) / 10000;
            out = out * (10000 + buffValue(target == null ? List.of() : target.buffs, BattleSkillDef.STAT_EXPOSE)) / 10000;
            return Math.max(1, out);
        }

        private int targetResist(FoeState target) {
            if (weapon == null) return 0;
            var defense = target.def.defenses().get(weapon);
            return defense == null ? 0 : piercedResistance(defense.resistBp(), ratings.pierceBp());
        }

        private int playerHit(BattleSkillDef def) {
            int hit = baseHit() + buffValue(playerBuffs, BattleSkillDef.STAT_HIT)
                    - Math.min(HIT_CAP_BP, buffValue(playerBuffs, BattleSkillDef.STAT_BLIND));
            if (def != null) hit += instantValue(def, BattleSkillDef.STAT_HIT);
            return Math.clamp(hit, 1000, HIT_CAP_BP);
        }

        /** 玩家对当前最前那只的命中率(装备加成与怪物闪避对的那一只算) */
        private int baseHit() {
            FoeState target = front();
            if (target == null) return HIT_CAP_BP;
            int accuracy = weapon == null ? 8500 : weapon.accuracy;
            return accuracy + ratings.hitBonusBp() - matchup(target.def, weapon).dodgeBp();
        }

        private int playerCrit(BattleSkillDef def) {
            int crit = ratings.critBp() + buffValue(playerBuffs, BattleSkillDef.STAT_CRIT);
            if (def != null) crit += instantValue(def, BattleSkillDef.STAT_CRIT);
            return critBp(weapon, crit, playerHit(def));
        }

        private int foeHit(FoeState foe) {
            int evade = buffValue(playerBuffs, BattleSkillDef.STAT_EVADE);
            int blind = buffValue(foe.buffs, BattleSkillDef.STAT_BLIND);
            return Math.clamp(foe.def.move().accuracy - ratings.evadeBp() - evade - blind, 500, HIT_CAP_BP);
        }

        /** 单只怪的裸伤害(终局首领 ×1.15;整波只数按 scaleBp、难度按 toughBp 折算) */
        private long foeDamage(FoeState foe) {
            int interval = foe.def.move().interval;
            long base = Math.max(1, (4L + foe.def.power() / 6) * interval / 12);
            if (foe.finalBoss) base = Math.max(1, base * 115 / 100);
            return Math.max(1, base * foe.scaleBp / 10000 * foe.toughBp / 10000);
        }

        private int foeResistance(FoeState foe) {
            return foe.def.move().group == AttackType.Group.MAGIC
                    ? ratings.magicResistBp() : ratings.physicalResistBp();
        }

        private void reflect(FoeState foe, long damage) {
            int reflect = Math.min(9000, ratings.reflectBp() + buffValue(playerBuffs, BattleSkillDef.STAT_REFLECT));
            if (damage <= 0 || reflect <= 0 || foe == null || !foe.alive) return;
            long back = Math.min(foe.hp, (damage + defenseDamage) * reflect / 10000);
            if (back <= 0) return;
            foe.hurt(back, now);
            emit(EVENT_REFLECT, 0, null, back);
        }

        private void eat() {
            if (meals >= 2 || playerHp >= playerMax) return;
            long restored = heal.applyAsLong(playerMax - playerHp);
            if (restored <= 0) return;
            playerHp = Math.min(playerMax, playerHp + restored);
            meals++;
            emit(EVENT_EAT, 0, null, restored);
        }

        private void tickDots() {
            if (dots.isEmpty()) return;
            for (var iterator = dots.listIterator(); iterator.hasNext();) {
                var dot = iterator.next();
                var owner = foes.get(dot.owner());
                if (!owner.alive || dot.nextTickMs() > dot.expiresMs()) { iterator.remove(); continue; }
                if (dot.nextTickMs() > now) continue;
                long damage = Math.min(owner.hp, Math.max(1, dot.damage()));
                owner.hurt(damage, now);
                emit(EVENT_DOT, 0, dot.skill(), damage);
                if (now + 1000 <= dot.expiresMs()) {
                    iterator.set(new Dot(dot.skill(), dot.damage(), now + 1000, dot.expiresMs(), dot.owner()));
                } else iterator.remove();
            }
        }

        // ------------------------------------------------------------ 增益

        private void applyLingering(BattleSkillDef def, int level, List<Buff> self, List<Buff> foe, FoeState targetFoe) {
            boolean debuff = BattleSkillDef.TYPE_DEBUFF.equals(def.type());
            for (BattleSkillDef.Effect effect : def.effects()) {
                if (BattleSkillDef.STAT_CLEANSE.equals(effect.stat())) {
                    cleanse(playerClock, playerBuffs);
                    continue;
                }
                if (isControl(effect.stat())) {
                    applyControl(effect, targetFoe, foe, def.scaledEffect(effect, level));
                    continue;
                }
                if (isInstant(effect.stat())) continue;
                boolean toFoe = debuff || effect.valueBp() < 0 || isFoeStat(effect.stat());
                List<Buff> target = toFoe ? foe : self;
                target.add(new Buff(effect.stat(), def.scaledEffect(effect, level), now + effect.durationMs()));
            }
        }

        private static boolean isControl(String stat) {
            return BattleSkillDef.STAT_BLIND.equals(stat) || BattleSkillDef.STAT_SILENCE.equals(stat)
                    || BattleSkillDef.STAT_STUN.equals(stat);
        }

        private static boolean active(List<Buff> buffs, String stat) {
            return buffs.stream().anyMatch(buff -> stat.equals(buff.stat()));
        }

        private void applyControl(BattleSkillDef.Effect effect, FoeState foe, List<Buff> buffs, int value) {
            ActorClock clock = foe == null ? playerClock : foe.clock;
            int actor = foe == null ? 0 : 1;
            int resist = foe == null ? ratings.controlResistBp() : switch (foe.def.kind()) {
                case "BOSS" -> 6000;
                case "ELITE" -> 3000;
                default -> 0;
            };
            int duration = Math.min(effect.durationMs(), 30000 - clock.controlTimeMs);
            long draw = HomesteadEngine.mix64(seed ^ ((long) serial << 32) ^ ++controlRoll);
            if (duration <= 0 || clock.controls >= 2) {
                clock.immune++;
                return;
            }
            if (!isHit(draw, (10000 - resist) >> clock.controls)) {
                clock.resisted++;
                return;
            }
            clock.controls++;
            clock.controlTimeMs += duration;
            clock.controlledMs += Math.max(0, now + duration - Math.max(clock.controlledUntil, now));
            clock.controlledUntil = Math.max(clock.controlledUntil, now + duration);
            boolean cleanseReady = clock.casting != null && clock.readyAtMs <= now
                    && hasEffect(clock.casting.def(), BattleSkillDef.STAT_CLEANSE);
            if (clock.casting != null && !cleanseReady) {
                var interrupted = clock.casting.def();
                clock.interrupted++;
                emit("INTERRUPT", actor, interrupted.code(), now - clock.castStartMs);
                clock.casting = null;
                clock.cooldowns.put(interrupted.code(), now + interrupted.cdMs());
                clock.readyAtMs = now + interval(foe == null ? playerSpeed() : foeSpeed(foe));
            }
            int freeze = switch (effect.stat()) {
                case BattleSkillDef.STAT_BLIND -> Math.min(2000, duration);
                case BattleSkillDef.STAT_STUN -> duration;
                default -> 0;
            };
            int extra = cleanseReady ? 0 : Math.max(0, now + freeze - Math.max(now, clock.frozenUntil));
            if (extra > 0) {
                clock.frozenMs += extra;
                clock.frozenUntil = now + freeze;
                clock.readyAtMs += extra;
                clock.cooldowns.replaceAll((code, ready) -> ready > now ? ready + extra : ready);
            }
            int expires = now + duration;
            for (var it = buffs.iterator(); it.hasNext();) {
                var previous = it.next();
                if (!effect.stat().equals(previous.stat())) continue;
                expires = Math.max(expires, previous.expiresMs());
                value = Math.max(value, previous.value());
                it.remove();
            }
            buffs.add(new Buff(effect.stat(), value, expires));
            emit("CONTROL", actor, effect.stat(), duration);
        }

        private void cleanse(ActorClock clock, List<Buff> buffs) {
            buffs.removeIf(buff -> isControl(buff.stat()));
            int unused = Math.max(0, clock.frozenUntil - now);
            clock.controlledMs -= Math.max(0, clock.controlledUntil - now);
            clock.controlledUntil = now;
            clock.frozenMs -= unused;
            clock.frozenUntil = now;
            if (unused == 0) return;
            clock.readyAtMs = Math.max(now, clock.readyAtMs - unused);
            clock.cooldowns.replaceAll((code, ready) -> Math.max(now, ready - unused));
        }

        private static boolean isInstant(String stat) {
            return BattleSkillDef.STAT_PIERCE.equals(stat) || BattleSkillDef.STAT_LIFESTEAL.equals(stat)
                    || BattleSkillDef.STAT_DISPEL.equals(stat) || BattleSkillDef.STAT_HIT.equals(stat)
                    || BattleSkillDef.STAT_CRIT.equals(stat) || BattleSkillDef.STAT_HEAL.equals(stat);
        }

        private static boolean isFoeStat(String stat) {
            return BattleSkillDef.STAT_EXPOSE.equals(stat) || BattleSkillDef.STAT_WEAKEN.equals(stat)
                    || BattleSkillDef.STAT_BLIND.equals(stat);
        }

        private static void dispel(List<Buff> buffs) {
            buffs.removeIf(buff -> !isFoeStat(buff.stat()) && !isControl(buff.stat()));
        }

        private static boolean hasEffect(BattleSkillDef def, String stat) {
            for (BattleSkillDef.Effect effect : def.effects()) {
                if (stat.equals(effect.stat())) return true;
            }
            return false;
        }

        private static int instantValue(BattleSkillDef def, String stat) {
            int total = 0;
            for (BattleSkillDef.Effect effect : def.effects()) {
                if (stat.equals(effect.stat())) total += effect.valueBp();
            }
            return total;
        }

        private static int buffValue(List<Buff> buffs, String stat) {
            int total = 0;
            for (Buff buff : buffs) {
                if (stat.equals(buff.stat())) total += buff.value();
            }
            return total;
        }

        private int playerSpeed() {
            return ratings.speedBp() * (10000 + buffValue(playerBuffs, BattleSkillDef.STAT_SPEED)) / 10000;
        }

        /** 一波里最快的那只决定敌方出手节奏;同速并列时按列表顺序 */
        private static int foeSpeed(FoeState foe) {
            return speedBp(foe.def.move()) * (10000 + buffValue(foe.buffs, BattleSkillDef.STAT_SPEED)) / 10000;
        }

        // ------------------------------------------------------------ 波次状态

        private FoeState front() {
            for (FoeState foe : foes) {
                if (foe.alive) return foe;
            }
            return null;
        }

        private List<FoeState> aliveFoes() {
            List<FoeState> out = new ArrayList<>(foes.size());
            for (FoeState foe : foes) {
                if (foe.alive) out.add(foe);
            }
            return out;
        }

        private boolean allDead() {
            return front() == null;
        }

        private long enemyHp() {
            long sum = 0;
            for (FoeState foe : foes) sum += Math.max(0, foe.hp);
            return sum;
        }

        private long enemyMp() {
            long sum = 0;
            for (FoeState foe : foes) sum += Math.max(0, foe.mp);
            return sum;
        }

        // ------------------------------------------------------------ 事件

        private void emit(String kind, int actor, String skill, long value) {
            if (events == null || events.size() >= maxEvents - 1) return;
            long hp = actor == 0 ? playerHp : enemyHp();
            long mp = actor == 0 ? playerMp : enemyMp();
            events.add(new Event(turn, actor, kind, skill, value, Math.max(0, hp), Math.max(0, mp), now));
        }
    }
}
