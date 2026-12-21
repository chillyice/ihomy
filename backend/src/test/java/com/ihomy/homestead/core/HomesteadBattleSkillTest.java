package com.ihomy.homestead.core;

import com.ihomy.homestead.content.ActionDef;
import com.ihomy.homestead.content.AttackType;
import com.ihomy.homestead.content.BattleSkillDef;
import com.ihomy.homestead.content.EquipmentDef.Attrs;
import com.ihomy.homestead.content.HomesteadContent;
import com.ihomy.homestead.content.ItemDef;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 主动战斗技能:读条/蓝量/冷却、技能书、群体与单体目标、致盲/灼烧/中毒、怪物模板与事件日志。 */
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

    /** 一波多只怪:按斜线错开站位(0/4/8…),技能仍是这一套玩家技能栏。 */
    private static HomesteadDuel.BattleReport runWave(List<String> roster, ActionDef action,
                                                      List<String> skills, long mpMax, long seed) {
        List<HomesteadDuel.Foe> foes = new ArrayList<>();
        for (int i = 0; i < roster.size(); i++) {
            foes.add(new HomesteadDuel.Foe(CONTENT.action(roster.get(i)).battle(), false, List.of(), 10000,
                    10000, 10000, (i * 4) % HomesteadFormation.SLOTS, roster.get(i)));
        }
        long hp = HomesteadDuel.maxHp(50, GEAR);
        return HomesteadDuel.duel(foes, 50, GEAR, 0, seed, hp, hp, missing -> 0,
                plan(action, skills, mpMax), HomesteadDuel.MAX_EVENTS);
    }

    private static List<HomesteadDuel.Event> of(HomesteadDuel.BattleReport report, String kind, String skill) {
        return report.events().stream()
                .filter(event -> kind.equals(event.kind()) && (skill == null || skill.equals(event.skill())))
                .toList();
    }

    @Test
    void shieldAttacksScaleWithQiAndUseTheirOwnDamageMultipliers() {
        var target = CONTENT.action("EXORCISE_BOSS_4");
        for (int level : List.of(1, 100)) {
            var training = HomesteadProfessions.migrate(level, null);
            var gear = new HomesteadDuel.Loadout(null, new Attrs(80, 0, 0), training);
            long hp = HomesteadDuel.maxHp(gear);
            for (String code : List.of("WARD_BASH", "WARD_SWEEP")) {
                var report = HomesteadDuel.duel(target.battle(), level, gear, 0, 0L, hp, hp, false,
                        missing -> 0, plan(target, List.of(code), 100), HomesteadDuel.MAX_EVENTS);
                // Unarmed against a slow earth attacker, seed zero gives a critical first cast.
                long base = (10L + training.levelOf("QI")) * CONTENT.battleSkill(code).scaledPower(1) / 10000;
                assertEquals(base + (base + 1) / 2, of(report, HomesteadDuel.EVENT_SKILL, code).getFirst().value(), code);
            }
        }
    }

    @Test
    void contentShipsCommonWeaponSharedPassiveSchoolsBooksAndMonsterTemplates() {
        List<BattleSkillDef> skills = CONTENT.battleSkills();
        assertEquals(58, skills.size());
        for (AttackType type : AttackType.values()) {
            assertEquals(1, skills.stream().filter(def -> def.affinity() == type).count(), type.name());
        }
        assertEquals(7, skills.stream().filter(def -> "COMMON".equals(def.school())).count());
        for (String school : List.of("MELEE", "RANGED", "MAGIC", "DEFENSE")) {
            assertEquals(
                    "MAGIC".equals(school) ? 14 : "DEFENSE".equals(school) ? 10 : 11,
                    skills.stream().filter(def -> school.equals(def.school())).count(), school);
        }
        assertEquals(5, skills.stream().filter(def -> "PASSIVE".equals(def.school())).count());
        assertTrue(CONTENT.battleSkillsOf("MELEE").stream().anyMatch(def -> "COMMON_STRIKE".equals(def.code())));
        assertEquals(28, CONTENT.battleSkillsOf("MELEE").size(), "11 本流派 + 10 防御 + 7 通用");
        assertEquals(7, CONTENT.battleSkillsOf("DEFENSE").stream()
                .filter(def -> "COMMON".equals(def.school())).count());
        assertEquals(List.of(1, 13, 25, 50, 62, 75), CONTENT.battleSkillsOf("MELEE").stream()
                .filter(def -> "MELEE".equals(def.school())).map(BattleSkillDef::reqLevel).distinct().toList(),
                "近战招式按等级开放");
        assertEquals(5, CONTENT.passiveBattleSkills().size());
        assertTrue(CONTENT.passiveBattleSkills().stream().allMatch(def -> "PASSIVE".equals(def.type())));

        for (BattleSkillDef def : skills) {
            assertTrue(def.castMs() >= 500 && def.castMs() <= 5000, def.code() + " 读条时长越界");
            assertTrue(def.reqLevel() >= 1 && def.reqLevel() <= CONTENT.maxLevel(), def.code());
            var book = CONTENT.item(HomesteadCombatBook.bookCode(def.code()));
            assertNotNull(book, "缺少技能书: " + def.code());
            assertEquals(ItemDef.CAT_BOOK, book.category(), def.code());
            assertEquals(0, book.sellPrice(), "技能书不出售: " + def.code());
        }

        assertEquals(List.of("HUNT_RAIN", "HUNT_KING", "WARD_SWEEP", "EXORCISE_PURGE", "MELEE_WHIRL", "MELEE_EXECUTE",
                        "HUNT_RICOCHET", "EXORCISE_FLARE"),
                skills.stream().filter(BattleSkillDef::aoe).map(BattleSkillDef::code).toList(), "群体技能名单");
        assertEquals(BattleSkillDef.DOT_POISON, CONTENT.battleSkill("HUNT_POISON").dotKind());
        assertEquals(BattleSkillDef.DOT_BURN, CONTENT.battleSkill("EXORCISE_BURN").dotKind());
        assertEquals(BattleSkillDef.DOT_DAMAGE, CONTENT.battleSkill("HUNT_HOUND").dotKind());
        assertTrue(CONTENT.battleSkill("WARD_BLIND").effects().stream()
                .anyMatch(effect -> BattleSkillDef.STAT_BLIND.equals(effect.stat())), "致盲");
        assertTrue(CONTENT.battleSkill("WARD_RIPOSTE").effects().stream()
                .anyMatch(effect -> BattleSkillDef.STAT_REFLECT.equals(effect.stat())), "反伤");
        assertTrue(CONTENT.battleSkill("HUNT_PIERCE").effects().stream()
                .anyMatch(effect -> BattleSkillDef.STAT_PIERCE.equals(effect.stat())), "贯穿");

        assertTrue(CONTENT.monsterBattleSkills("NORMAL", AttackType.Group.MELEE).isEmpty());
        assertEquals(1, CONTENT.monsterBattleSkills("ELITE", AttackType.Group.MELEE).size());
        assertEquals(List.of("MON_HEAVY", "MON_STUN"),
                CONTENT.monsterBattleSkills("BOSS", AttackType.Group.MELEE).stream()
                        .map(BattleSkillDef::code).toList());
        assertEquals(List.of("MON_HEAVY", "MON_SILENCE"),
                CONTENT.monsterBattleSkills("BOSS", AttackType.Group.MAGIC).stream()
                        .map(BattleSkillDef::code).toList());
        for (BattleSkillDef def : CONTENT.monsterSkills()) {
            assertTrue(def.castMs() >= 500 && def.castMs() <= 5000, def.code() + " 读条时长越界");
        }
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
        assertTrue(casts.size() >= 2, "冷却 3 应能放至少两次: " + casts.size());
        int cd = CONTENT.battleSkill("COMMON_STRIKE").cdMs();
        for (int i = 1; i < casts.size(); i++) {
            assertTrue(casts.get(i).atMs() - casts.get(i - 1).atMs() >= cd,
                    "两次施放间隔应不小于冷却: " + casts.get(i - 1).atMs() + "->" + casts.get(i).atMs());
        }
    }

    @Test
    void exhaustedManaFallsBackToBasicAttack() {
        ActionDef bear = CONTENT.action("HUNT_BEAR");
        // 蓝条只够一次瞄准射击(12),自然回蓝 6/回合,放完必须回落普攻
        var report = run(bear, plan(bear, List.of("HUNT_AIM"), 12), 9L);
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
    void areaSkillFinishesAWholeWaveFasterThanSingleTargetShots() {
        // 一波三只:群体技能一次结算全部存活怪,单体技能只能一只一只清
        ActionDef boss = CONTENT.action("TRACK_DEER");
        List<String> roster = List.of("TRACK_DEER", "TRACK_DEER", "TRACK_DEER");
        long areaMs = 0, singleMs = 0;
        // 用同组种子抵消闪避、暴击和出手顺序的波动；比较实耗时间而非事件数。
        for (long seed = 0; seed < 64; seed++) {
            var area = runWave(roster, boss, List.of("HUNT_RAIN"), 400, seed);
            var single = runWave(roster, boss, List.of("HUNT_PIERCE"), 400, seed);
            assertTrue(area.outcome().won() && single.outcome().won(), "seed " + seed);
            assertFalse(of(area, HomesteadDuel.EVENT_SKILL, "HUNT_RAIN").isEmpty());
            areaMs += area.outcome().durationMs();
            singleMs += single.outcome().durationMs();
        }
        assertTrue(areaMs < singleMs, "群体应更快清场: " + areaMs + " ms vs " + singleMs + " ms");
    }

    @Test
    void burnAndPoisonTickOnEnemyTurns() {
        ActionDef boss = CONTENT.action("HUNT_BOSS_7");
        for (String skill : List.of("HUNT_POISON", "EXORCISE_BURN")) {
            var report = run(boss, plan(boss, List.of(skill), 400), 23L);
            var dots = of(report, HomesteadDuel.EVENT_DOT, skill);
            assertFalse(dots.isEmpty(), skill + " 应在敌方回合持续掉血");
            assertTrue(dots.stream().allMatch(event -> event.value() > 0), skill);
        }
    }

    @Test
    void blindDebuffLandsOnTheFoe() {
        ActionDef boss = CONTENT.action("HUNT_BOSS_7");
        var report = run(boss, plan(boss, List.of("WARD_BLIND"), 400), 29L);
        assertTrue(of(report, HomesteadDuel.EVENT_BUFF, "WARD_BLIND").size() >= 1, "致盲应挂到怪物身上");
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
        int leveled = strike.scaledPower(150);
        assertTrue(leveled > base * 3 / 2, "150 级应明显高于 1 级: " + base + "->" + leveled);
        assertTrue(CONTENT.battleXpForNextLevel(1) > 0);
        assertEquals(0, CONTENT.battleXpForNextLevel(CONTENT.battleMaxLevel()));
    }

    @Test
    void fineStepsPreservePowerAndEffectCaps() {
        assertEquals(150, CONTENT.battleMaxLevel());
        for (var skill : CONTENT.battleSkills()) {
            long factor = 10000L + 9L * skill.legacyStepBp();
            assertEquals(skill.powerBp() * factor / 10000, skill.scaledPower(150));
            for (var effect : skill.effects()) {
                assertEquals(effect.valueBp() * factor / 10000, skill.scaledEffect(effect, 150));
            }
        }
        var book = HomesteadCombatBook.empty();
        book.grant(java.util.Map.of("COMMON_STRIKE", 3351), CONTENT);
        assertEquals(149, book.levelOf("COMMON_STRIKE"));
        book.grant(java.util.Map.of("COMMON_STRIKE", 1), CONTENT);
        assertEquals(150, book.levelOf("COMMON_STRIKE"));
    }

    @Test
    void migrateOldSkillProgressOnce() {
        var mapper = new tools.jackson.databind.ObjectMapper();
        var book = HomesteadCombatBook.read("""
                {"levels":{"a":10,"b":2},"xp":{"b":2},"learned":["a","b"]}
                """, mapper);
        assertEquals(150, book.levelOf("a"));
        assertEquals(25, book.levelOf("b"));
        assertEquals(25, HomesteadCombatBook.read(book.write(mapper), mapper).levelOf("b"));
    }
}
