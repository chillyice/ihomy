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
 * 带主动技能的版本:双方各有 HP/MP,玩家每次己方回合按技能栏顺序挑第一个冷却好且蓝够的技能,
 * 否则普攻;怪物按自身模板技能同样判定,蓝不够回落普攻。所有掷点仍然来自
 * mix64(seed + turn * GOLDEN),同一场战斗离线补算与在线一致。
 */
public final class HomesteadDuel {
    private HomesteadDuel() {}

    public static final int MAX_TURNS = 200;
    /** 每己方回合回蓝(技能栏之外的自然回复) */
    static final int MP_REGEN = 6;
    static final int ENEMY_MP_REGEN = 4;
    /** 单场战斗最多保留的事件条数,超过后只保留收尾事件 */
    public static final int MAX_EVENTS = 48;

    public record Loadout(AttackType weapon, Attrs attrs) {
        public static final Loadout UNARMED = new Loadout(null, Attrs.ZERO);

        /** Uses the equipped instances' post-quality, enhancement and refinement attributes. */
        public CombatStats stats() {
            int attack = attrs.atk(), defense = attrs.def(), health = attrs.hp();
            int haste = Math.min(2500, attack * 8 + defense * 2);
            int speed = speedBp(weapon) * (10000 + haste) / 10000;
            return new CombatStats(speed, Math.min(7500, 500 + attack * 8), Math.min(1200, attack * 10),
                    Math.min(2300, 800 + defense * 12), Math.min(3500, defense * 12),
                    Math.min(3500, health * 2 + defense * 4), HIT_CAP_BP);
        }
    }

    private static final int HIT_CAP_BP = 9900;
    public record CombatStats(int speedBp, int critBp, int hitBonusBp, int evadeBp,
                              int physicalResistBp, int magicResistBp, int hitCapBp) {}
    public record Matchup(int hitBp, int dodgeBp, int resistBp) {}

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
        return new Matchup(Math.min(stats.hitCapBp(), base.hitBp() + stats.hitBonusBp()), base.dodgeBp(), base.resistBp());
    }

    public static long attack(int level, Loadout gear, int powerBp) {
        return (6L + level * 6L / 10 + gear.attrs().atk()) * (10000L + powerBp) / 10000;
    }

    public static boolean wins(BattleDef monster, int level, Loadout gear, int powerBp, long seed) {
        long max = maxHp(level, gear);
        return fight(monster, level, gear, powerBp, seed, max, max, false, (missing) -> 0).won();
    }

    public record Outcome(boolean won, long hp, long damage, int swings, int hits, int crits, int meals, int turns,
                          String attackType, long damageTaken) {}
    public static long maxHp(int level, Loadout gear) { return 120L + 8L * level + gear.attrs().hp(); }

    /** 玩家蓝量上限:等级越高越能连续放技能(150 级 360 点,足够一轮副本连放) */
    public static long playerMpMax(int level) { return 60L + 2L * Math.max(1, level); }

    /** 怪物蓝量上限:按战力给,够放两三次模板技能 */
    public static long enemyMpMax(int power) { return 30L + Math.max(0, power) / 4; }

    /** 怪物血量上限(与旧公式一致,战报头部用它画血条) */
    public static long enemyMax(BattleDef monster, boolean finalBoss) {
        return (21L + 3L * monster.power() / 4) * (finalBoss ? 130 : 100) / 100;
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
     * 一条对局事件:actor 0=玩家 1=怪物;hp/mp 是该角色事件后的数值。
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
        return duel(monster, level, gear, powerBp, seed, playerMax, startingHp, finalBoss, heal,
                BattlePlan.NONE, 0).outcome();
    }

    /**
     * 带主动技能的战斗。maxEvents<=0 时不记录事件(挂机批量结算只累计施放次数)。
     * 事件上限见 MAX_EVENTS,收尾事件总会保留。
     */
    public static BattleReport duel(BattleDef monster, int level, Loadout gear, int powerBp, long seed,
                                    long playerMax, long startingHp, boolean finalBoss,
                                    LongUnaryOperator heal, BattlePlan plan, int maxEvents) {
        return new Encounter(monster, level, gear, powerBp, seed, playerMax, startingHp, finalBoss, heal,
                plan == null ? BattlePlan.NONE : plan, maxEvents).run();
    }

    private record Buff(String stat, int value, int turns) {
        Buff aged() { return new Buff(stat, value, turns - 1); }
    }

    private record Dot(String skill, long damage, int turns) {}

    private static final class Encounter {
        private final BattleDef monster;
        private final Loadout gear;
        private final AttackType weapon;
        private final CombatStats ratings;
        private final Matchup profile;
        private final long seed;
        private final long playerMax;
        private final boolean finalBoss;
        private final LongUnaryOperator heal;
        private final BattlePlan plan;
        private final int maxEvents;
        private final long enemyMax;
        private final long attackPower;
        private final long playerDamage;
        private final long enemyDamage;
        private final int enemyHit;
        private final int resistance;

        private long playerHp, enemyHp, playerMp, enemyMp;
        private long damageTaken, mpSpent;
        private int swings, hits, crits, meals, turn, casts;
        private int playerRecover, enemyRecover;
        private final Map<String, Integer> cooldowns = new LinkedHashMap<>();
        private final Map<String, Integer> enemyCooldowns = new LinkedHashMap<>();
        private final Map<String, Integer> castCount = new LinkedHashMap<>();
        private final List<Buff> playerBuffs = new ArrayList<>();
        private final List<Buff> enemyBuffs = new ArrayList<>();
        private final List<Dot> dots = new ArrayList<>();
        private final List<Event> events;
        private final Timeline timeline;

        Encounter(BattleDef monster, int level, Loadout gear, int powerBp, long seed,
                  long playerMax, long startingHp, boolean finalBoss, LongUnaryOperator heal,
                  BattlePlan plan, int maxEvents) {
            this.monster = monster;
            this.gear = gear;
            this.weapon = gear.weapon();
            this.ratings = gear.stats();
            this.profile = equippedMatchup(monster, weapon, ratings);
            this.seed = seed;
            this.playerMax = playerMax;
            this.finalBoss = finalBoss;
            this.heal = heal;
            this.plan = plan;
            this.maxEvents = maxEvents;
            this.enemyMax = enemyMax(monster, finalBoss);
            this.playerHp = Math.min(startingHp, playerMax);
            this.enemyHp = enemyMax;
            this.playerMp = plan.playerMpMax();
            this.enemyMp = plan.enemyMpMax();
            this.attackPower = attack(level, gear, powerBp);
            this.playerDamage = Math.max(1, attackPower * (weapon == null ? 90 : weapon.damagePercent)
                    * (10_000 - profile.resistBp()) / 1_000_000);
            int enemyInterval = monster.move().interval;
            long base = Math.max(1, (4L + monster.power() / 6) * enemyInterval / 12 - gear.attrs().def() / 3);
            if (finalBoss) base = Math.max(1, base * 115 / 100);
            this.resistance = monster.move().group == AttackType.Group.MAGIC
                    ? ratings.magicResistBp() : ratings.physicalResistBp();
            this.enemyDamage = base;
            this.enemyHit = Math.clamp(monster.move().accuracy - ratings.evadeBp(), 1000, HIT_CAP_BP);
            this.events = maxEvents > 0 ? new ArrayList<>(Math.min(maxEvents, 24)) : null;
            this.timeline = new Timeline(ratings.speedBp(), speedBp(monster.move()));
        }

        BattleReport run() {
            for (; turn < MAX_TURNS && enemyHp > 0 && playerHp > 0; turn++) {
                long draw = HomesteadEngine.mix64(seed + turn * 0x9E3779B97F4A7C15L);
                timeline.speeds(playerSpeed(), enemySpeed());
                if (timeline.nextIsPlayer()) playerTurn(draw);
                else enemyTurn(draw);
            }
            return report();
        }

        private BattleReport report() {
            boolean won = playerHp > 0 && (enemyHp <= 0 || playerHp * enemyMax > enemyHp * playerMax);
            var outcome = new Outcome(won, won ? playerHp : 0, enemyMax - Math.max(0, enemyHp), swings, hits, crits,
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
            tickCooldowns(enemyCooldowns);
            if (plan.enemyMpMax() > 0) enemyMp = Math.min(plan.enemyMpMax(), enemyMp + ENEMY_MP_REGEN);
            tickDots();
            if (enemyHp <= 0) return;
            if (enemyRecover > 0) {
                enemyRecover--;
                age(enemyBuffs);
                return;
            }
            SkillSlot slot = pickEnemySkill();
            if (slot != null) castEnemy(slot, draw);
            else basicEnemy(draw);
            age(enemyBuffs);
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
                    long value = 0;
                    if (isHit(draw, playerHit(def))) {
                        value = applyOutgoingBuffs(skillRaw(def, level));
                        swings++;
                        hits++;
                        if (isCrit(draw, playerCrit(def))) {
                            value += (value + 1) / 2;
                            crits++;
                        }
                    }
                    enemyHp -= value;
                    int lifesteal = instantValue(def, BattleSkillDef.STAT_LIFESTEAL);
                    if (value > 0 && lifesteal > 0) {
                        long restored = Math.min(playerMax - playerHp, value * lifesteal / 10000);
                        playerHp += restored;
                        emit(EVENT_HEAL, 0, skill, restored);
                    }
                    if (hasEffect(def, BattleSkillDef.STAT_DISPEL)) enemyBuffs.clear();
                    applyLingering(def, level, playerBuffs, enemyBuffs);
                    emit(EVENT_SKILL, 0, skill, value);
                }
                case BattleSkillDef.TYPE_DOT -> {
                    long per = applyOutgoingBuffs(skillRaw(def, level));
                    dots.add(new Dot(skill, Math.max(1, per), def.turns()));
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
                    applyLingering(def, level, playerBuffs, enemyBuffs);
                    if (hasEffect(def, BattleSkillDef.STAT_DISPEL)) enemyBuffs.clear();
                    emit(EVENT_BUFF, 0, skill, 0);
                }
            }
        }

        private void basicPlayer(long draw) {
            swings++;
            long value = 0;
            if (isHit(draw, playerHit(null))) {
                value = applyOutgoingBuffs(playerDamage);
                hits++;
                if (isCrit(draw, playerCrit(null))) {
                    value += (value + 1) / 2;
                    crits++;
                }
            }
            enemyHp -= value;
            emit(EVENT_BASIC, 0, null, value);
        }

        // ------------------------------------------------------------ 怪物出手

        private SkillSlot pickEnemySkill() {
            for (SkillSlot slot : plan.monsterSkills()) {
                BattleSkillDef def = slot.def();
                if (enemyCooldowns.getOrDefault(def.code(), 0) > 0) continue;
                if (enemyMp < def.mp()) continue;
                return slot;
            }
            return null;
        }

        private void castEnemy(SkillSlot slot, long draw) {
            BattleSkillDef def = slot.def();
            int level = slot.level();
            enemyMp = Math.max(0, enemyMp - def.mp());
            enemyCooldowns.put(def.code(), def.cdTurns());
            enemyRecover += def.castTurns();
            String skill = def.code();
            if (BattleSkillDef.TYPE_ATTACK.equals(def.type())) {
                long raw = Math.max(1, enemyDamage * (long) def.scaledPower(level) / 10000);
                long value = enemyStrike(raw, draw);
                damageTaken += Math.min(playerHp, value);
                playerHp -= value;
                int lifesteal = instantValue(def, BattleSkillDef.STAT_LIFESTEAL);
                if (value > 0 && lifesteal > 0) {
                    enemyHp += Math.min(enemyMax - enemyHp, value * lifesteal / 10000);
                }
                emit(EVENT_SKILL, 1, skill, value);
                onPlayerHurt(value);
            } else {
                applyLingering(def, level, enemyBuffs, playerBuffs);
                emit(EVENT_BUFF, 1, skill, 0);
            }
        }

        private void basicEnemy(long draw) {
            long value = enemyStrike(enemyDamage, draw);
            damageTaken += Math.min(playerHp, value);
            playerHp -= value;
            emit(EVENT_BASIC, 1, null, value);
            onPlayerHurt(value);
        }

        // ------------------------------------------------------------ 判定与伤害

        private static boolean isHit(long draw, int hitBp) {
            return Long.remainderUnsigned(draw, 10_000) < hitBp;
        }

        private static boolean isCrit(long draw, int critBp) {
            return (draw >>> 32) % 10000 < critBp;
        }

        /** 怪物一次出手:命中 → 抗性 → 玩家防护/减伤/敌方衰弱 → 暴击 */
        private long enemyStrike(long raw, long draw) {
            if (!isHit(draw, enemyHitFor())) return 0;
            long damage = Math.max(1, raw * (10000 - resistance) / 10000);
            damage = damage * (10000 - Math.min(9000, buffValue(playerBuffs, BattleSkillDef.STAT_DEFENSE))) / 10000;
            damage = damage * (10000 - Math.min(9000, buffValue(playerBuffs, BattleSkillDef.STAT_GUARD))) / 10000;
            damage = damage * (10000 - Math.min(9000, buffValue(enemyBuffs, BattleSkillDef.STAT_WEAKEN))) / 10000;
            damage = Math.max(1, damage);
            if (isCrit(draw, 500)) damage += (damage + 1) / 2;
            return damage;
        }

        /** 玩家受击后的连带效果:反击姿态反弹,然后才是吃干粮 */
        private void onPlayerHurt(long value) {
            reflect(value);
            if (value > 0 && playerHp > 0) eat();
        }

        private long skillRaw(BattleSkillDef def, int level) {
            int resist = profile.resistBp() * (10000 - Math.min(9000, instantValue(def, BattleSkillDef.STAT_PIERCE)))
                    / 10000;
            long raw = attackPower * def.scaledPower(level) / 10000;
            return Math.max(1, raw * (10000 - resist) / 10000);
        }

        private long applyOutgoingBuffs(long raw) {
            long out = raw * (10000 + buffValue(playerBuffs, BattleSkillDef.STAT_ATTACK)) / 10000;
            out = out * (10000 + buffValue(enemyBuffs, BattleSkillDef.STAT_EXPOSE)) / 10000;
            return Math.max(1, out);
        }

        private int playerHit(BattleSkillDef def) {
            int hit = profile.hitBp() + buffValue(playerBuffs, BattleSkillDef.STAT_HIT);
            if (def != null) hit += instantValue(def, BattleSkillDef.STAT_HIT);
            return Math.clamp(hit, 1000, HIT_CAP_BP);
        }

        private int playerCrit(BattleSkillDef def) {
            int crit = ratings.critBp() + buffValue(playerBuffs, BattleSkillDef.STAT_CRIT);
            if (def != null) crit += instantValue(def, BattleSkillDef.STAT_CRIT);
            return Math.min(10000, Math.max(0, crit));
        }

        private int enemyHitFor() {
            int evade = buffValue(playerBuffs, BattleSkillDef.STAT_EVADE);
            return Math.clamp(enemyHit - evade, 500, HIT_CAP_BP);
        }

        private void reflect(long damage) {
            int reflect = buffValue(playerBuffs, BattleSkillDef.STAT_REFLECT);
            if (damage <= 0 || reflect <= 0 || enemyHp <= 0) return;
            long back = Math.min(enemyHp, damage * reflect / 10000);
            if (back <= 0) return;
            enemyHp -= back;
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
                if (enemyHp <= 0) break;
                long damage = Math.min(enemyHp, Math.max(1, dot.damage()));
                enemyHp -= damage;
                emit(EVENT_DOT, 0, dot.skill(), damage);
                if (dot.turns() > 1) alive.add(new Dot(dot.skill(), dot.damage(), dot.turns() - 1));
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
            return BattleSkillDef.STAT_EXPOSE.equals(stat) || BattleSkillDef.STAT_WEAKEN.equals(stat);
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

        private int enemySpeed() {
            return speedBp(monster.move()) * (10000 + buffValue(enemyBuffs, BattleSkillDef.STAT_SPEED)) / 10000;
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

        // ------------------------------------------------------------ 事件

        private void emit(String kind, int actor, String skill, long value) {
            if (events == null || events.size() >= maxEvents - 1) return;
            long hp = actor == 0 ? playerHp : enemyHp;
            long mp = actor == 0 ? playerMp : enemyMp;
            events.add(new Event(turn, actor, kind, skill, value, Math.max(0, hp), Math.max(0, mp)));
        }
    }
}
