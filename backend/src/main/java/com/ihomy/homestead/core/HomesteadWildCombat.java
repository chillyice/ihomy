package com.ihomy.homestead.core;

import java.util.ArrayList;
import java.util.List;

/** 奇境的单敌战斗。每波用独立的 Context，只依赖对局中已发生的动作，不额外掷骰。 */
public final class HomesteadWildCombat {
    private HomesteadWildCombat() {}

    private record Text(String zh, String en) {
        String get(boolean english) { return english ? en : zh; }
    }

    private static final Text[] MECHANICS = {
            new Text("盗铃 · 首次直击若为普攻，伤害降低 60%。用攻击招式起手可破。",
                    "Bell theft · If the first direct hit is a basic attack, it deals 60% less damage. Open with an attack skill."),
            new Text("顶笋 · 首次命中增伤 50%。在它之前用普攻击中，可打落背笋。",
                    "Bamboo ram · The first hit deals 50% more damage. Land a basic attack first to disarm it."),
            new Text("听风 · 普攻命中后，后续普攻减伤 45%，直到你用攻击招式命中。",
                    "Wind sense · Repeated basic hits deal 45% less damage after the first. Land an attack skill between them."),
            new Text("千叶幕 · 半血时展开三层叶幕，每层抵消一次普攻的 60% 伤害。暴击或攻击招式一击破尽。",
                    "Leaf veil · At half HP, three leaves each absorb 60% of one basic hit. A critical hit or attack skill clears all leaves."),
            new Text("余烬 · 体力不超过一半时，你受到的伤害增加 40%。备好干粮，及早治疗。",
                    "Cinders · Take 40% more damage at half HP or less. Pack rations and heal early."),
            new Text("釉壳 · 直击伤害降低 35%，直到首次暴击击碎釉壳。反弹和持续伤害可绕过。",
                    "Glaze · Direct hits deal 35% less damage until a critical hit breaks the shell. Reflections and damage over time bypass it."),
            new Text("炉压 · 每第三次命中增伤 70%。用攻击招式命中可清空炉压。",
                    "Furnace · Every third hit deals 70% more damage. Land an attack skill to reset the count."),
            new Text("换相 · 半血后，连续两次直击同为普攻或同为招式时，后一次减伤 50%。交替出手可破。",
                    "Shifting masks · From half HP onward, repeating a direct attack type halves its damage. Alternate basic attacks and attack skills."),
            new Text("沫灯 · 前两次耗蓝招式各多耗 4 点法力。备足法力，或用普攻应战。",
                    "Foam lights · The first two skills that cost mana each cost 4 more. Bring extra mana or rely on basic attacks."),
            new Text("开合 · 第一次直击减伤 50%，此后隔一次闭壳一次。先以轻击试探，趁开壳重击。",
                    "Clamshell · Odd-numbered direct hits deal 50% less damage. Lead with a light hit and save heavy attacks for the opening."),
            new Text("回桨 · 你的普攻或攻击招式落空后，它的下一次命中增伤 60%。提高命中，或改用持续伤害。",
                    "Backstroke · Missing a basic attack or attack skill empowers its next hit by 60%. Raise accuracy or use damage over time."),
            new Text("涨潮 · 半血后每击增伤 60%。治疗、吸血或进食实际恢复体力，可平息下一击。自然回复无效。",
                    "High tide · At half HP, hits gain 60% damage. Restore HP with healing, life steal or food to calm the next hit. Passive regeneration does not count."),
            new Text("噬刻 · 你施法期间受击，伤害增加 55%。缩短施法时间，或改用普攻。",
                    "Time eater · Take 55% more damage while casting. Cast faster or use basic attacks."),
            new Text("衔星 · 暴击的最终伤害降低 30%。稳定连击和持续伤害更有效。",
                    "Star thief · Critical hits lose 30% of their final damage. Favor repeated hits or damage over time."),
            new Text("漏沙 · 每过 6 秒伤害增加 15%，最多增加 60%。尽早打出爆发。",
                    "Falling sand · Damage rises by 15% every 6 seconds, up to 60%. Use burst damage early."),
            new Text("逆辰 · 降至半血和四分之一体力时，各推迟你下一次行动 2 秒。一击跨过两刻只推迟一次，反弹和持续伤害照常。",
                    "Rewind · At half and quarter HP, delays your next action by 2 seconds. Cross both marks in one hit for a single delay. Reflections and damage over time continue.")
    };

    public static String mechanic(int enemy, boolean en) {
        return enemy >= 0 && enemy < MECHANICS.length ? MECHANICS[enemy].get(en) : "";
    }

    private static int gale(int links) { return 40 + (links - 2) * 25; }
    private static int guard(int links) { return links == 2 ? 35 : links == 3 ? 45 : 50; }
    private static int counter(int links) { return links * 50; }
    private static int ember(int links) { return 60 + (links - 2) * 20; }
    private static int tide(int links) { return links == 4 ? 2 : 3; }

    /** 每个档位返回当前搭配的完整效果，前端无需自行拼接低档文字。 */
    public static String effect(String style, int links, boolean en) {
        if (links < 2) return en ? "Meet at least 2 conditions to activate the style." : "满足至少 2 项搭配条件，激活流派效果。";
        int n = Math.min(links, 4);
        String opening = n == 4 ? (en ? " Also triggers on the first hit." : "首次也触发。") : "";
        return switch (style == null ? "" : style) {
            case "GALE" -> (en ? "Every second basic hit deals " + gale(n) + "% extra damage."
                    : "每命中 2 次普攻，追击追加 " + gale(n) + "% 伤害。") + opening;
            case "BULWARK" -> (en ? "Block " + guard(n) + "% of every second incoming hit and reflect "
                    + counter(n) + "% of the amount blocked."
                    : "每受击 2 次，格挡 " + guard(n) + "% 伤害，反弹格挡量的 " + counter(n) + "%。") + opening;
            case "EMBER" -> (en ? "Every second hit with a mana-consuming attack skill deals " + ember(n) + "% extra damage."
                    : "耗蓝攻击招式每命中 2 次，引爆追加 " + ember(n) + "% 伤害。")
                    + (n < 3 ? "" : en ? " Restore 5 mana on detonation." : "引爆回 5 点法力。") + opening;
            case "TIDE" -> (en ? "Survive " + tide(n) + " damaging hits to recover 5% of maximum HP"
                    + (n < 3 ? "." : " and 10 mana.")
                    : "每承受 " + tide(n) + " 次伤害后若仍存活，回复 5% 最大体力" + (n < 3 ? "。" : "和 10 点法力。"));
            default -> "";
        };
    }

    record Strike(long damage, int mana) {}

    public static final class Context {
        private final int enemy;
        private final String style;
        private final int links;
        private final boolean ward;
        private int enemyTriggers, styleTriggers;
        private int recordedEnemy, recordedStyle;
        private final List<Integer> pulses = new ArrayList<>();
        private int directHits, enemyHits, paidCasts, styleHits;
        private boolean lastSkill, disarmed, shattered, missed, calmed;
        private int phase, leaves;

        public Context(int enemy, String style, int links, boolean ward) {
            this.enemy = enemy;
            this.style = style == null ? "" : style;
            this.links = Math.clamp(links, 0, 4);
            this.ward = ward && enemy % 4 == 3;
        }

        public int enemyTriggers() { return enemyTriggers; }
        public int styleTriggers() { return styleTriggers; }
        /** 以回放事件下标定位：1 为敌方机制，2 为流派。无记录或尾部省略均视为 0。 */
        public List<Integer> pulses() { return List.copyOf(pulses); }

        void recordPulse(int index, String kind) {
            if (enemyTriggers == recordedEnemy && styleTriggers == recordedStyle) return;
            // 吸血的治疗事件先于本击写入。只有听潮回春由治疗本身触发。
            if (HomesteadDuel.EVENT_HEAL.equals(kind) && !("TIDE".equals(style) && styleTriggers > recordedStyle)) return;
            if ("CONTROL".equals(kind) || "INTERRUPT".equals(kind)) return;
            int mask = (enemyTriggers != recordedEnemy ? 1 : 0) | (styleTriggers != recordedStyle ? 2 : 0);
            while (pulses.size() < index) pulses.add(0);
            pulses.add(mask);
            recordedEnemy = enemyTriggers;
            recordedStyle = styleTriggers;
        }

        boolean matches(String code) {
            return enemy >= 0 && enemy < MECHANICS.length && ("WILD_" + enemy).equals(code);
        }

        // 选招会反复预检，只有真正扣除法力时才消耗沫灯。
        int cost(int base) {
            return base > 0 && enemy == 8 && paidCasts < 2 ? base + 4 : base;
        }

        void spent(int cost) {
            if (cost > 0 && enemy == 8 && paidCasts++ < 2) enemyTriggers++;
        }

        void miss() { missed = true; }
        void healed() { if (enemy == 11 && phase > 0) calmed = true; }

        /** 任何伤害源均能推动阶段。标记只前进，敌人吸血不能反复重开。 */
        int afterDamage(long hp, long maxHp) {
            if (ward || enemy % 4 != 3 || hp <= 0 || hp > maxHp / 2) return 0;
            int reached = enemy == 15 && hp <= maxHp / 4 ? 2 : 1;
            if (phase >= reached) return 0;
            phase = reached;
            if (enemy == 3) leaves = 3;
            if (enemy != 15) return 0;
            enemyTriggers++;
            return 2000;
        }

        /** 只接收命中的普攻或招式。一手追击、引爆与本击合记，不能再次触发吸血、破幕或追击。 */
        Strike direct(long damage, boolean skill, boolean paid, boolean crit) {
            int reduction = switch (enemy) {
                case 0 -> directHits == 0 && !skill ? 60 : 0;
                case 1 -> { if (!skill) disarmed = true; yield 0; }
                case 2 -> directHits > 0 && !lastSkill && !skill ? 45 : 0;
                case 3 -> {
                    if (skill || crit) leaves = 0;
                    if (leaves == 0) yield 0;
                    leaves--;
                    yield 60;
                }
                case 5 -> { shattered |= crit; yield shattered ? 0 : 35; }
                case 6 -> { if (skill) enemyHits = 0; yield 0; }
                case 7 -> phase > 0 && directHits > 0 && skill == lastSkill ? 50 : 0;
                case 9 -> directHits % 2 == 0 ? 50 : 0;
                case 13 -> crit ? 30 : 0;
                default -> 0;
            };
            directHits++;
            lastSkill = skill;
            if (reduction > 0 && damage > 1) {
                damage = Math.max(1, damage * (100 - reduction) / 100);
                enemyTriggers++;
            }
            if (!skill && ready("GALE")) return new Strike(boost(damage, gale(links)), 0);
            if (skill && paid && ready("EMBER")) return new Strike(boost(damage, ember(links)), links >= 3 ? 5 : 0);
            return new Strike(damage, 0);
        }

        /** 怪物命中后，在巡山石印和流派格挡之前计算其攻击机制。 */
        long incoming(long damage, long hp, long maxHp, boolean casting, int now) {
            enemyHits++;
            int bonus = switch (enemy) {
                case 1 -> !disarmed && enemyHits == 1 ? 50 : 0;
                case 4 -> hp <= maxHp / 2 ? 40 : 0;
                case 6 -> enemyHits % 3 == 0 ? 70 : 0;
                case 10 -> missed ? 60 : 0;
                case 11 -> phase > 0 && !calmed ? 60 : 0;
                case 12 -> casting ? 55 : 0;
                case 14 -> Math.min(4, now / 6000) * 15;
                default -> 0;
            };
            missed = calmed = false;
            if (bonus == 0) return damage;
            enemyTriggers++;
            return boost(damage, bonus);
        }

        private static long boost(long value, int percent) {
            return value + Math.max(1, value * percent / 100);
        }

        private boolean ready(String expected) {
            if (links < 2 || !style.equals(expected)) return false;
            styleHits++;
            if (styleHits % 2 != 0 && !(links == 4 && styleHits == 1)) return false;
            styleTriggers++;
            return true;
        }

        long blocked(long damage) {
            return damage > 0 && ready("BULWARK") ? Math.ceilDiv(damage * guard(links), 100) : 0;
        }

        long reflected(long blocked) { return blocked * counter(links) / 100; }

        boolean tideReady() {
            if (links < 2 || !"TIDE".equals(style) || ++styleHits % tide(links) != 0) return false;
            styleTriggers++;
            return true;
        }

        int tideMana() { return links >= 3 ? 10 : 0; }
    }
}
