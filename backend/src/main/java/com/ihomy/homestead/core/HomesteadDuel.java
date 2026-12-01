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

    public static final int MAX_TURNS = 300;
    /** 每己方回合回蓝(技能栏之外的自然回复) */
    static final int MP_REGEN = 6;
    static final int ENEMY_MP_REGEN = 4;
    /** 单场战斗最多保留的事件条数,超过后只保留收尾事件 */
    public static final int MAX_EVENTS = 72;

    public record Loadout(AttackType weapon, Attrs attrs, HomesteadProfessions professions) {
        public static final Loadout UNARMED = new Loadout(null, Attrs.ZERO);

        public Loadout(AttackType weapon, Attrs attrs) {
            this(weapon, attrs, null);
        }

        Loadout atLevel(int legacyLevel) {
            return professions == null ? new Loadout(weapon, attrs, HomesteadProfessions.migrate(legacyLevel, weapon)) : this;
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
            int resist = armorResistanceBp(armorFifths());
            return new CombatStats(speed, Math.min(7500, 500 + attack * 8),
                    Math.min(1200, attack * 10) + professions.traits().hitBp(),
                    Math.min(2300, 800 + defense * 12), resist, resist, HIT_CAP_BP);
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
                              int physicalResistBp, int magicResistBp, int hitCapBp) {}
    public record Matchup(int hitBp, int dodgeBp, int resistBp) {}

    /**
     * 一只敌人的模板、它的技能模板与血量档(终局首领 ×1.3)。
     * scaleBp 是整波只数的强度折算:一窝怪总血与总伤害控制在单只的 2~2.5 倍内,
     * 否则三只同时出手会让副本变成数值墙。
     * toughBp 是更高难度的整体系数(副本精英 16000):同一只怪的血量与伤害一起抬,
     * 单独一档,不破坏 scaleBp 的只数折算。
     */
    public record Foe(BattleDef def, boolean finalBoss, List<SkillSlot> skills, int scaleBp, int toughBp) {
        public Foe {
            skills = skills == null ? List.of() : List.copyOf(skills);
            scaleBp = scaleBp <= 0 ? 10000 : Math.clamp(scaleBp, 1000, 10000);
            toughBp = toughBp <= 0 ? 10000 : Math.clamp(toughBp, 1000, 20000);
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

    /** 速度条:双方速度可在战斗中随增益变化,回合累计不变。 */
    static final class Timeline {
        private int playerSpeed, monsterSpeed;
        private int playerTurns, monsterTurns;
        Timeline(int playerSpeed, int monsterSpeed) {
            speeds(playerSpeed, monsterSpeed);
        }
        void speeds(int playerSpeed, int monsterSpeed) {
            this.playerSpeed = Math.max(1, playerSpeed);
            this.monsterSpeed = Math.max(1, monsterSpeed);
        }
        boolean nextIsPlayer() {
            long playerTime = (playerTurns + 1L) * monsterSpeed;
            long monsterTime = (monsterTurns + 1L) * playerSpeed;
            boolean player = playerTime < monsterTime || (playerTime == monsterTime && playerSpeed >= monsterSpeed);
            if (player) playerTurns++; else monsterTurns++;
            return player;
        }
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
        return new Matchup(hitBp(weapon, stats.hitBonusBp(), base.dodgeBp()), base.dodgeBp(), base.resistBp());
    }

    public static long attack(Loadout gear, int powerBp) {
        return (gear.atLevel(1).professions().baseAttack(gear.weapon()) + (long) gear.attrs().atk()) * (10000L + powerBp) / 10000;
    }

    public static boolean wins(BattleDef monster, int level, Loadout gear, int powerBp, long seed) {
        long max = maxHp(level, gear);
        return fight(monster, level, gear, powerBp, seed, max, max, false, (missing) -> 0).won();
    }

    public record Outcome(boolean won, long hp, long damage, int swings, int hits, int crits, int meals, int turns,
                          String attackType, long damageTaken) {}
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
    public record SkillSlot(BattleSkillDef def, int level) {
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

    /** 一场战斗的主动技能配置;NONE 表示旧口径(无蓝、无技能、无事件) */
    public record BattlePlan(SkillBook skills, List<SkillSlot> monsterSkills, long playerMpMax, long enemyMpMax) {
        public static final BattlePlan NONE = new BattlePlan(SkillBook.EMPTY, List.of(), 0, 0);
        public BattlePlan {
            skills = skills == null ? SkillBook.EMPTY : skills;
            monsterSkills = monsterSkills == null ? List.of() : List.copyOf(monsterSkills);
        }
    }

    /**
     * 一条对局事件:actor 0=玩家 1=怪物;hp/mp 是该角色事件后的数值(怪物侧为整波合计)。
     * kind:BASIC 普攻 / SKILL 技能伤害 / HEAL 治疗 / BUFF 增益或减益 / DOT 持续伤害 /
     *       EAT 吃干粮 / REFLECT 反弹 / END 收尾(其掉血为终局血量)。
     */
    public record Event(int turn, int actor, String kind, String skill, long value, long hp, long mp) {}

    /** 一场战斗的完整结果:聚合结论 + 逐回合事件 + 各技能施放次数(用于熟练度) */
    public record BattleReport(Outcome outcome, List<Event> events, Map<String, Integer> casts) {}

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

    private record Buff(String stat, int value, int turns) {
        Buff aged() { return new Buff(stat, value, turns - 1); }
    }

    /** 持续伤害:owner 是挂在第几只怪身上(0 起) */
    private record Dot(String skill, long damage, int turns, String kind, int owner) {}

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
        int recover;
        final Map<String, Integer> cooldowns = new LinkedHashMap<>();
        final List<Buff> buffs = new ArrayList<>();
        final int index;

        FoeState(Foe foe, int index, long mpMax) {
            this.def = foe.def();
            this.finalBoss = foe.finalBoss();
            this.skills = foe.skills();
            this.scaleBp = foe.scaleBp();
            this.toughBp = foe.toughBp();
            this.index = index;
            this.maxHp = foe.maxHp();
            this.hp = this.maxHp;
            this.mpMax = mpMax;
            this.mp = mpMax;
        }

        void hurt(long value) {
            hp -= value;
            if (hp <= 0) {
                hp = 0;
                alive = false;
            }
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
        private long damageTaken, mpSpent;
        private int swings, hits, crits, meals, turn, casts, playerRecover;
        private final Map<String, Integer> cooldowns = new LinkedHashMap<>();
        private final Map<String, Integer> castCount = new LinkedHashMap<>();
        private final List<Buff> playerBuffs = new ArrayList<>();
        private final List<Dot> dots = new ArrayList<>();
        private final List<Event> events;
        private final Timeline timeline;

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
            this.maxEvents = maxEvents;
            this.foes = new ArrayList<>(roster.size());
            for (int i = 0; i < roster.size(); i++) {
                foes.add(new FoeState(roster.get(i), i, plan.enemyMpMax()));
            }
            this.enemyMaxAgg = Math.max(1, groupMax(roster));
            this.playerHp = Math.min(startingHp, playerMax);
            this.playerMp = plan.playerMpMax();
            this.attackPower = attack(gear, powerBp);
            this.defenseDamage = 10L + gear.professions().levelOf("QI");
            // 普攻按武器倍率(100 = 100%)折一次,抗性在每次出手时按目标单独结算
            this.playerDamage = basicDamage(weapon, attackPower);
            this.events = maxEvents > 0 ? new ArrayList<>(Math.min(maxEvents, 24)) : null;
            this.timeline = new Timeline(ratings.speedBp(), enemySpeed());
        }

        BattleReport run() {
            for (; turn < MAX_TURNS && !allDead() && playerHp > 0; turn++) {
                long draw = HomesteadEngine.mix64(seed + turn * 0x9E3779B97F4A7C15L);
                timeline.speeds(playerSpeed(), enemySpeed());
                if (timeline.nextIsPlayer()) playerTurn(draw);
                else enemyTurn(draw);
            }
            return report();
        }

        private BattleReport report() {
            long enemyLeft = enemyHp();
            boolean won = playerHp > 0 && (allDead() || playerHp * enemyMaxAgg > enemyLeft * playerMax);
            var outcome = new Outcome(won, won ? playerHp : 0, enemyMaxAgg - Math.max(0, enemyLeft), swings, hits, crits,
                    meals, turn, weapon == null ? "UNARMED" : weapon.name(), damageTaken);
            if (events != null) {
                if (events.size() >= maxEvents) {
                    events.removeLast();
                }
                events.add(new Event(turn, 0, EVENT_END, null, won ? 1 : 0, won ? playerHp : 0, playerMp));
            }
            return new BattleReport(outcome, events == null ? List.of() : List.copyOf(events),
                    Map.copyOf(castCount));
        }

        private void playerTurn(long draw) {
            tickCooldowns(cooldowns);
            if (plan.playerMpMax() > 0) playerMp = Math.min(plan.playerMpMax(), playerMp + MP_REGEN);
            if (playerRecover > 0) {
                playerRecover--;
                age(playerBuffs);
                return;
            }
            SkillSlot slot = plan.skills().slots().isEmpty() ? null : pickPlayerSkill();
            if (slot != null) castPlayer(slot, draw);
            else basicPlayer(draw);
            age(playerBuffs);
        }

        private void enemyTurn(long draw) {
            tickDots();
            if (allDead() || playerHp <= 0) return;
            for (FoeState foe : foes) {
                if (!foe.alive || playerHp <= 0) continue;
                foeTurn(foe, HomesteadEngine.mix64(draw ^ (foe.index + 1) * 0x2545F4914F6CDD1DL));
            }
        }

        private void foeTurn(FoeState foe, long draw) {
            tickCooldowns(foe.cooldowns);
            if (plan.enemyMpMax() > 0) foe.mp = Math.min(foe.mpMax, foe.mp + ENEMY_MP_REGEN);
            if (foe.recover > 0) {
                foe.recover--;
                age(foe.buffs);
                return;
            }
            SkillSlot slot = pickFoeSkill(foe);
            if (slot != null) castFoe(foe, slot, draw);
            else basicFoe(foe, draw);
            age(foe.buffs);
        }

        // ------------------------------------------------------------ 玩家出手

        private SkillSlot pickPlayerSkill() {
            for (SkillSlot slot : plan.skills().slots()) {
                BattleSkillDef def = slot.def();
                if (cooldowns.getOrDefault(def.code(), 0) > 0) continue;
                if (playerMp < def.mp()) continue;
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
            int cost = def.mp();
            playerMp = Math.max(0, playerMp - cost);
            mpSpent += cost;
            casts++;
            castCount.merge(def.code(), 1, Integer::sum);
            cooldowns.put(def.code(), def.cdTurns());
            playerRecover += def.castTurns();
            String skill = def.code();
            switch (def.type()) {
                case BattleSkillDef.TYPE_ATTACK -> {
                    List<FoeState> targets = targetsFor(def);
                    long total = 0;
                    boolean hit = isHit(draw, playerHit(def));
                    boolean crit = hit && isCrit(draw, playerCrit(def));
                    if (hit) {
                        swings++;
                        hits++;
                        if (crit) crits++;
                        for (FoeState target : targets) {
                            if (target == null || !target.alive) continue;
                            long value = applyOutgoingBuffs(skillRaw(def, level, target), target);
                            if (crit) value += (value + 1) / 2;
                            target.hurt(value);
                            total += value;
                        }
                    }
                    int lifesteal = instantValue(def, BattleSkillDef.STAT_LIFESTEAL);
                    if (total > 0 && lifesteal > 0) {
                        long restored = Math.min(playerMax - playerHp, total * lifesteal / 10000);
                        playerHp += restored;
                        emit(EVENT_HEAL, 0, skill, restored);
                    }
                    for (FoeState target : targets) {
                        if (target == null) continue;
                        if (hasEffect(def, BattleSkillDef.STAT_DISPEL)) target.buffs.clear();
                        applyLingering(def, level, playerBuffs, target.buffs);
                    }
                    emit(EVENT_SKILL, 0, skill, total);
                }
                case BattleSkillDef.TYPE_DOT -> {
                    List<FoeState> targets = targetsFor(def);
                    for (FoeState target : targets) {
                        if (target == null || !target.alive) continue;
                        dots.add(new Dot(skill, dotPerTurn(def, level, target), def.turns(), def.dotKind(), target.index));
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
                        applyLingering(def, level, playerBuffs, target.buffs);
                        if (hasEffect(def, BattleSkillDef.STAT_DISPEL)) target.buffs.clear();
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
            target.hurt(value);
            emit(EVENT_BASIC, 0, null, value);
        }

        // ------------------------------------------------------------ 怪物出手

        private SkillSlot pickFoeSkill(FoeState foe) {
            // 优先用自己模板上的技能;老入口(单只怪)由 plan 统一提供
            List<SkillSlot> pool = foe.skills.isEmpty() ? plan.monsterSkills() : foe.skills;
            for (SkillSlot slot : pool) {
                BattleSkillDef def = slot.def();
                if (foe.cooldowns.getOrDefault(def.code(), 0) > 0) continue;
                if (foe.mp < def.mp()) continue;
                return slot;
            }
            return null;
        }

        private void castFoe(FoeState foe, SkillSlot slot, long draw) {
            BattleSkillDef def = slot.def();
            int level = slot.level();
            foe.mp = Math.max(0, foe.mp - def.mp());
            foe.cooldowns.put(def.code(), def.cdTurns());
            foe.recover += def.castTurns();
            String skill = def.code();
            if (BattleSkillDef.TYPE_ATTACK.equals(def.type())) {
                long raw = Math.max(1, foeDamage(foe) * (long) def.scaledPower(level) / 10000);
                long value = foeStrike(foe, raw, draw);
                damageTaken += Math.min(playerHp, value);
                playerHp -= value;
                int lifesteal = instantValue(def, BattleSkillDef.STAT_LIFESTEAL);
                if (value > 0 && lifesteal > 0) {
                    foe.hp = Math.min(foe.maxHp, foe.hp + value * lifesteal / 10000);
                }
                emit(EVENT_SKILL, 1, skill, value);
                onPlayerHurt(foe, value);
            } else {
                applyLingering(def, level, foe.buffs, playerBuffs);
                emit(EVENT_BUFF, 1, skill, 0);
            }
        }

        private void basicFoe(FoeState foe, long draw) {
            long value = foeStrike(foe, foeDamage(foe), draw);
            damageTaken += Math.min(playerHp, value);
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
            long damage = Math.max(1, raw * (10000 - resist) / 10000);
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
            int resist = targetResist(target) * (10000 - Math.min(9000, instantValue(def, BattleSkillDef.STAT_PIERCE)))
                    / 10000;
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
            return defense == null ? 0 : defense.resistBp();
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
            return equippedMatchup(target.def, weapon, ratings).hitBp();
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
            int reflect = buffValue(playerBuffs, BattleSkillDef.STAT_REFLECT);
            if (damage <= 0 || reflect <= 0 || foe == null || !foe.alive) return;
            long back = Math.min(foe.hp, (damage + defenseDamage) * reflect / 10000);
            if (back <= 0) return;
            foe.hurt(back);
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
            List<Dot> alive = new ArrayList<>(dots.size());
            for (Dot dot : dots) {
                FoeState owner = dot.owner() < 0 || dot.owner() >= foes.size() ? null : foes.get(dot.owner());
                if (owner == null || !owner.alive) continue;
                long damage = Math.min(owner.hp, Math.max(1, dot.damage()));
                owner.hurt(damage);
                emit(EVENT_DOT, 0, dot.skill(), damage);
                if (dot.turns() > 1) {
                    alive.add(new Dot(dot.skill(), dot.damage(), dot.turns() - 1, dot.kind(), dot.owner()));
                }
            }
            dots.clear();
            dots.addAll(alive);
        }

        // ------------------------------------------------------------ 增益

        private void applyLingering(BattleSkillDef def, int level, List<Buff> self, List<Buff> foe) {
            boolean debuff = BattleSkillDef.TYPE_DEBUFF.equals(def.type());
            for (BattleSkillDef.Effect effect : def.effects()) {
                if (isInstant(effect.stat())) continue;
                boolean toFoe = debuff || effect.valueBp() < 0 || isFoeStat(effect.stat());
                List<Buff> target = toFoe ? foe : self;
                target.add(new Buff(effect.stat(), def.scaledEffect(effect, level), effect.turns()));
            }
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
        private int enemySpeed() {
            int best = 1;
            for (FoeState foe : foes) {
                if (!foe.alive) continue;
                best = Math.max(best, speedBp(foe.def.move()) * (10000 + buffValue(foe.buffs, BattleSkillDef.STAT_SPEED)) / 10000);
            }
            return best;
        }

        private static void age(List<Buff> buffs) {
            if (buffs.isEmpty()) return;
            buffs.replaceAll(Buff::aged);
            buffs.removeIf(buff -> buff.turns() <= 0);
        }

        private static void tickCooldowns(Map<String, Integer> cooldowns) {
            if (cooldowns.isEmpty()) return;
            cooldowns.replaceAll((code, left) -> Math.max(0, left - 1));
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
            events.add(new Event(turn, actor, kind, skill, value, Math.max(0, hp), Math.max(0, mp)));
        }
    }
}
