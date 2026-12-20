package com.ihomy.homestead.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 对局日志的紧凑行格式(game_homestead_player.battle_log):
 * 前端只按事件数组播放(血量/蓝量条、技能名、飘字),不参与任何数值计算。
 * 每场战斗一段 wave 头(起始与上限血量蓝量)+ 事件数组,副本十五波就是十五条。
 */
public final class HomesteadBattleLog {

    public static final int KIND_BASIC = 0;
    public static final int KIND_SKILL = 1;
    public static final int KIND_HEAL = 2;
    public static final int KIND_BUFF = 3;
    public static final int KIND_DOT = 4;
    public static final int KIND_EAT = 5;
    public static final int KIND_REFLECT = 6;
    public static final int KIND_END = 7;
    public static final int KIND_DRINK = 11;

    private HomesteadBattleLog() {}

    public static int kindCode(String kind) {
        if (HomesteadDuel.EVENT_SKILL.equals(kind)) return KIND_SKILL;
        if (HomesteadDuel.EVENT_HEAL.equals(kind)) return KIND_HEAL;
        if (HomesteadDuel.EVENT_BUFF.equals(kind)) return KIND_BUFF;
        if (HomesteadDuel.EVENT_DOT.equals(kind)) return KIND_DOT;
        if (HomesteadDuel.EVENT_EAT.equals(kind)) return KIND_EAT;
        if (HomesteadDuel.EVENT_DRINK.equals(kind)) return KIND_DRINK;
        if (HomesteadDuel.EVENT_REFLECT.equals(kind)) return KIND_REFLECT;
        if (HomesteadDuel.EVENT_END.equals(kind)) return KIND_END;
        if ("CONTROL".equals(kind)) return 8;
        if ("CAST".equals(kind)) return 9;
        if ("INTERRUPT".equals(kind)) return 10;
        return KIND_BASIC;
    }

    /**
     * 一波战斗的头部与事件。
     * foes = [{code,name,slot,hp0,hpMax,boss}] 是九宫格上每只怪的初始站位与血量;
     * 事件 = {turn,actor,kind,skill,value,hp,mp,atMs,hits:[{slot,value,hp}]},hits 是本手命中的每格。
     */
    public static Map<String, Object> wave(String code, String name, boolean boss, int count, boolean won,
                                           long hp0, long hpMax, long mp0, long mpMax,
                                           long ehp0, long ehpMax, long emp0, long empMax,
                                           List<HomesteadDuel.Foe> foes,
                                           HomesteadDuel.BattleReport report) {
        Map<String, Object> wave = new LinkedHashMap<>();
        wave.put("code", code);
        wave.put("name", name);
        wave.put("boss", boss);
        wave.put("count", Math.max(1, count));
        wave.put("won", won);
        wave.put("hp0", hp0);
        wave.put("hpMax", hpMax);
        wave.put("mp0", mp0);
        wave.put("mpMax", mpMax);
        wave.put("ehp0", ehp0);
        wave.put("ehpMax", ehpMax);
        wave.put("emp0", emp0);
        wave.put("empMax", empMax);
        wave.put("turns", report.outcome().turns());
        wave.put("durationMs", report.outcome().durationMs());
        wave.put("controls", report.controls());
        wave.put("playerReadyAtMs", report.playerReadyAtMs());
        wave.put("damage", report.outcome().damage());
        wave.put("taken", report.outcome().damageTaken());
        if (report.recovery().used()) wave.put("recovery", report.recovery());
        List<Map<String, Object>> roster = new ArrayList<>(foes.size());
        for (HomesteadDuel.Foe foe : foes) {
            Map<String, Object> one = new LinkedHashMap<>();
            one.put("code", foe.code());
            one.put("name", foe.def().name());
            one.put("slot", foe.slot());
            one.put("readyAtMs", report.foeReadyAtMs().get(foe.slot()));
            one.put("hp0", foe.maxHp());
            one.put("hpMax", foe.maxHp());
            one.put("boss", foe.finalBoss() || "BOSS".equals(foe.def().kind()));
            roster.add(one);
        }
        wave.put("foes", roster);
        List<Map<String, Object>> events = new ArrayList<>(report.events().size());
        for (HomesteadDuel.Event event : report.events()) {
            Map<String, Object> one = new LinkedHashMap<>();
            one.put("turn", event.turn());
            one.put("actor", event.actor());
            one.put("kind", kindCode(event.kind()));
            one.put("skill", event.skill() == null ? "" : event.skill());
            one.put("value", event.value());
            one.put("hp", event.hp());
            one.put("mp", event.mp());
            one.put("atMs", event.atMs());
            one.put("actorSlot", event.actorSlot());
            one.put("targetSlot", event.targetSlot());
            one.put("nextAtMs", event.nextAtMs());
            if (!event.hits().isEmpty()) {
                List<Map<String, Object>> hits = new ArrayList<>(event.hits().size());
                for (HomesteadDuel.Hit hit : event.hits()) {
                    Map<String, Object> h = new LinkedHashMap<>();
                    h.put("slot", hit.slot());
                    h.put("v", hit.value());
                    h.put("hp", hit.hp());
                    hits.add(h);
                }
                one.put("hits", hits);
            }
            events.add(one);
        }
        wave.put("events", events);
        return wave;
    }
}
