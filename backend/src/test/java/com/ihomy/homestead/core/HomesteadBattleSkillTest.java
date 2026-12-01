package com.ihomy.homestead.core;

import com.ihomy.homestead.content.ActionDef;
import com.ihomy.homestead.content.AttackType;
import com.ihomy.homestead.content.BattleSkillDef;
import com.ihomy.homestead.content.EquipmentDef.Attrs;
import com.ihomy.homestead.content.HomesteadContent;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 主动战斗技能:蓝量、冷却、技能栏顺序、怪物模板与事件日志。 */
class HomesteadBattleSkillTest {

    private static final HomesteadContent CONTENT = new HomesteadContent();
    private static final HomesteadDuel.Loadout GEAR = new HomesteadDuel.Loadout(AttackType.THRUST,
            new Attrs(20, 30, 300));

    private static HomesteadDuel.SkillSlot slot(String code) {
        BattleSkillDef def = CONTENT.battleSkill(code);
        assertNotNull(def, code);
        return new HomesteadDuel.SkillSlot(def, 1);
    }

    private static HomesteadDuel.BattlePlan plan(ActionDef action, List<String> codes, long mpMax) {
        List<HomesteadDuel.SkillSlot> slots = new ArrayList<>();
        for (String code : codes) slots.add(slot(code));
        List<HomesteadDuel.SkillSlot> monster = new ArrayList<>();
        for (BattleSkillDef def : CONTENT.monsterBattleSkills(action.battle().kind(), action.battle().move().group)) {
            monster.add(new HomesteadDuel.SkillSlot(def, 1));
        }
        return new HomesteadDuel.BattlePlan(new HomesteadDuel.SkillBook(slots), monster, mpMax,
                HomesteadDuel.enemyMpMax(action.battle().power()));
    }

    private static HomesteadDuel.BattleReport run(ActionDef action, HomesteadDuel.BattlePlan plan, long seed) {
        long hp = HomesteadDuel.maxHp(50, GEAR);
        return HomesteadDuel.duel(action.battle(), 50, GEAR, 0, seed, hp, hp, false, missing -> 0, plan,
                HomesteadDuel.MAX_EVENTS);
    }

    private static List<HomesteadDuel.Event> of(HomesteadDuel.BattleReport report, String kind, String skill) {
        return report.events().stream()
                .filter(event -> kind.equals(event.kind()) && (skill == null || skill.equals(event.skill())))
                .toList();
    }

    @Test
    void contentShipsSixPerSchoolAndMonsterTemplates() {
        List<BattleSkillDef> skills = CONTENT.battleSkills();
        assertEquals(24, skills.size());
        for (String school : List.of("COMMON", "HUNT", "WARD", "EXORCISE")) {
            assertEquals(6, skills.stream().filter(def -> school.equals(def.school())).count(), school);
        }
        assertTrue(CONTENT.battleSkillsOf("WARD").stream().anyMatch(def -> "COMMON_STRIKE".equals(def.code())));
        assertEquals(6, CONTENT.battleSkillsOf("WARD").stream()
                .filter(def -> "WARD".equals(def.school())).count());

        assertTrue(CONTENT.monsterBattleSkills("NORMAL", AttackType.Group.MELEE).isEmpty());
        assertEquals(1, CONTENT.monsterBattleSkills("ELITE", AttackType.Group.MELEE).size());
        assertEquals(List.of("MON_HEAVY", "MON_GUARD"),
                CONTENT.monsterBattleSkills("BOSS", AttackType.Group.MELEE).stream()
                        .map(BattleSkillDef::code).toList());
        assertEquals(List.of("MON_HEAVY", "MON_DRAIN"),
                CONTENT.monsterBattleSkills("BOSS", AttackType.Group.MAGIC).stream()
                        .map(BattleSkillDef::code).toList());
    }

    @Test
    void sameSeedReplaysExactSameEvents() {
        ActionDef bear = CONTENT.action("HUNT_BEAR");
        var plan = plan(bear, List.of("COMMON_STRIKE", "COMMON_FURY", "COMMON_HEAL"), 120);
        var first = run(bear, plan, 41L);
        var second = run(bear, plan, 41L);
        assertEquals(first.events(), second.events());
        assertEquals(first.outcome(), second.outcome());
        assertEquals(first.casts(), second.casts());
        assertFalse(first.events().isEmpty());
        assertEquals(HomesteadDuel.EVENT_END, first.events().getLast().kind());
    }

    @Test
    void cooldownSeparatesRepeatedCasts() {
        ActionDef boss = CONTENT.action("HUNT_BOSS_7");
        var report = run(boss, plan(boss, List.of("COMMON_STRIKE"), 400), 7L);
        var casts = of(report, HomesteadDuel.EVENT_SKILL, "COMMON_STRIKE");
        assertTrue(casts.size() >= 2, "冷却 2 应能放至少两次: " + casts.size());
        int cd = CONTENT.battleSkill("COMMON_STRIKE").cdTurns();
        for (int i = 1; i < casts.size(); i++) {
            assertTrue(casts.get(i).turn() - casts.get(i - 1).turn() >= cd,
                    "两次施放间隔应不小于冷却: " + casts.get(i - 1).turn() + "->" + casts.get(i).turn());
        }
    }

    @Test
    void exhaustedManaFallsBackToBasicAttack() {
        ActionDef bear = CONTENT.action("HUNT_BEAR");
        // 蓝条只够一次瞄准射击(14),自然回蓝 6/回合,放完必须回落普攻
        var report = run(bear, plan(bear, List.of("HUNT_AIM"), 14), 9L);
        assertTrue(of(report, HomesteadDuel.EVENT_SKILL, "HUNT_AIM").size() >= 1);
        assertTrue(of(report, HomesteadDuel.EVENT_BASIC, null).size() >= 1, "蓝尽只能普攻");
        long spent = report.casts().values().stream().mapToLong(Integer::longValue).sum();
        assertTrue(spent > 0);
    }

    @Test
    void skillBarOrderPicksTheFirstReadySkill() {
        ActionDef bear = CONTENT.action("HUNT_BEAR");
        // 两个同样就绪的技能,取技能栏靠前的那个
        var report = run(bear, plan(bear, List.of("HUNT_AIM", "COMMON_STRIKE"), 200), 13L);
        var skills = of(report, HomesteadDuel.EVENT_SKILL, null);
        assertFalse(skills.isEmpty());
        assertEquals("HUNT_AIM", skills.getFirst().skill());
    }

    @Test
    void healSkillRestoresHealth() {
        ActionDef boss = CONTENT.action("HUNT_BOSS_7");
        var report = run(boss, plan(boss, List.of("COMMON_HEAL"), 400), 23L);
        var heals = of(report, HomesteadDuel.EVENT_HEAL, "COMMON_HEAL");
        assertTrue(heals.stream().anyMatch(event -> event.value() > 0), "半血时应放出治疗");
    }

    @Test
    void monsterUsesItsTemplateSkills() {
        ActionDef boss = CONTENT.action("HUNT_BOSS_7");
        var report = run(boss, plan(boss, List.of("COMMON_STRIKE"), 200), 31L);
        assertTrue(report.events().stream().anyMatch(event -> event.actor() == 1
                && HomesteadDuel.EVENT_SKILL.equals(event.kind())), "首领应放模板技能");
        assertTrue(report.events().stream().anyMatch(event -> "MON_HEAVY".equals(event.skill())));
    }

    @Test
    void eventLogIsBoundedAndKeepsTheEnd() {
        ActionDef boss = CONTENT.action("HUNT_BOSS_7");
        long hp = HomesteadDuel.maxHp(50, GEAR);
        var report = HomesteadDuel.duel(boss.battle(), 50, GEAR, 0, 3L, hp, hp, false, missing -> 0,
                plan(boss, List.of("COMMON_STRIKE", "COMMON_GALE", "COMMON_HEAL"), 400), 6);
        assertTrue(report.events().size() <= 6);
        assertEquals(HomesteadDuel.EVENT_END, report.events().getLast().kind());
    }

    @Test
    void noPlanKeepsLegacyNumbers() {
        ActionDef bear = CONTENT.action("HUNT_BEAR");
        long hp = HomesteadDuel.maxHp(50, GEAR);
        var legacy = HomesteadDuel.fight(bear.battle(), 50, GEAR, 0, 77L, hp, hp, false, missing -> 0);
        var report = HomesteadDuel.duel(bear.battle(), 50, GEAR, 0, 77L, hp, hp, false, missing -> 0,
                HomesteadDuel.BattlePlan.NONE, 0);
        assertEquals(legacy, report.outcome());
        assertTrue(report.events().isEmpty());
        assertTrue(report.casts().isEmpty());
    }

    @Test
    void skillLevelScalesDamage() {
        BattleSkillDef strike = CONTENT.battleSkill("COMMON_STRIKE");
        int base = strike.scaledPower(1);
        int leveled = strike.scaledPower(10);
        assertTrue(leveled > base * 3 / 2, "10 级应明显高于 1 级: " + base + "->" + leveled);
        assertTrue(CONTENT.battleXpForNextLevel(1) > 0);
        assertEquals(0, CONTENT.battleXpForNextLevel(CONTENT.battleMaxLevel()));
    }
}
