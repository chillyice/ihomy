package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.entity.HomesteadItem;
import com.ihomy.entity.HomesteadPlayer;
import com.ihomy.entity.HomesteadSkill;
import com.ihomy.homestead.content.HomesteadContent;
import com.ihomy.homestead.core.HomesteadCombatBook;
import com.ihomy.homestead.core.HomesteadCampaign;
import com.ihomy.homestead.core.HomesteadProfessions;
import com.ihomy.mapper.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * 主动战斗技能的存档与结算:挂机对局落回放日志、施放熟练度自动升级、日志确认、技能栏保存校验。
 * 与 HomesteadServiceJobTest 同样只走 mock 装配,不依赖 Spring 上下文与数据库。
 */
class HomesteadServiceBattleTest {
    private static final long USER = 7L;
    private final HomesteadContent content = new HomesteadContent();
    private final HomesteadPlayerMapper players = mock(HomesteadPlayerMapper.class);
    private final HomesteadItemMapper items = mock(HomesteadItemMapper.class);
    private final HomesteadSkillMapper skills = mock(HomesteadSkillMapper.class);
    private final HomesteadToolMapper tools = mock(HomesteadToolMapper.class);
    private final HomesteadGearMapper gears = mock(HomesteadGearMapper.class);
    private final HomesteadWearMapper wear = mock(HomesteadWearMapper.class);
    private final HomesteadLoadoutMapper outfits = mock(HomesteadLoadoutMapper.class);
    private final HomesteadRareStatMapper rareStats = mock(HomesteadRareStatMapper.class);
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final HomesteadService service = new HomesteadService(content, players, skills, items,
            tools, gears, wear, mock(HomesteadBuildingMapper.class),
            mock(HomesteadBuffMapper.class), outfits, mock(HomesteadExpeditionMapper.class),
            rareStats, mock(HomesteadEnhanceStatMapper.class), mock(HomesteadCarryMapper.class),
            mock(HomesteadQuestStateMapper.class), mock(HomesteadQuestMetaMapper.class), mock(HomesteadQuestExchangeMapper.class),
            mock(HomesteadApprenticeMapper.class), mock(HomesteadWeeklyMapper.class), redis, mock(PointsService.class), new ObjectMapper());
    private final HomesteadPlayer player = new HomesteadPlayer();
    private final ObjectMapper mapper = new ObjectMapper();

    @BeforeEach
    void loadPlayer() {
        player.setUserId(USER);
        player.setLastSettleAt(LocalDateTime.now());
        player.setCoins(0L);
        when(players.selectByUserForUpdate(USER)).thenReturn(player);
        when(players.settlementRows(eq(USER), any())).thenAnswer(call -> new HomesteadPlayerMapper.SettlementRows(
                skills.selectList(null), items.selectList(null), tools.selectList(null), wear.selectList(null),
                List.of(), List.of(), outfits.selectList(null), List.of(), List.of(),
                List.of(), List.of(), rareStats.selectList(null)));
    }

    @Test
    void dungeonDuelLeavesAReplayLogWithBothManaPools() {
        service.challenge(USER, 1L, "HUNT_1", "HUNT_RABBIT", 0L, null);
        var state = service.state(USER, 1L);

        var battle = (Map<?, ?>) state.get("battle");
        assertNotNull(battle, "打完一场应当留下回放日志");
        assertEquals("DUNGEON", battle.get("kind"));
        assertEquals("MELEE", battle.get("school"), "空手按近战流派");
        assertEquals("HUNT_RABBIT", battle.get("monster"));
        var waves = (List<?>) battle.get("waves");
        assertEquals(1, waves.size(), "单挑一场一波");
        var wave = (Map<?, ?>) waves.get(0);
        assertEquals("HUNT_RABBIT", wave.get("code"));
        assertTrue(((Number) wave.get("hpMax")).longValue() > 0);
        assertTrue(((Number) wave.get("mpMax")).longValue() > 0, "玩家有蓝条");
        assertTrue(((Number) wave.get("empMax")).longValue() > 0, "怪物也有蓝条");
        var foes = (List<?>) wave.get("foes");
        assertEquals(1, foes.size(), "单挑一波只有一只");
        var foe = (Map<?, ?>) foes.getFirst();
        assertEquals("HUNT_RABBIT", foe.get("code"));
        assertEquals(4, ((Number) foe.get("slot")).intValue(), "1v1 站中宫");
        assertEquals(((Number) foe.get("hpMax")).longValue(), ((Number) foe.get("hp0")).longValue());
        var events = (List<?>) wave.get("events");
        assertFalse(events.isEmpty(), "回放要有逐回合事件");
        assertEquals(7, ((Map<?, ?>) events.getLast()).get("kind"), "最后一件事是收尾");
        assertTrue(events.stream().map(Map.class::cast).anyMatch(event -> event.get("hits") instanceof List<?> hits
                && !hits.isEmpty()), "攻击事件带每格命中");
        assertNotNull(player.getBattleLog(), "日志随存档落库");
        var awards = (Map<?, ?>) battle.get("professionXp");
        assertEquals(7, awards.size());
        var latest = HomesteadCampaign.read(player.getCombatJournal()).reports.getFirst();
        assertEquals(latest.professionXp().get("MELEE").longValue(), ((Number) awards.get("MELEE")).longValue());
    }

    @Test
    void migrationClampsHealthPreservesRevivalAndRunsOnce() {
        when(skills.selectList(any())).thenReturn(List.of(skill("WOOD", 50)));
        long reviveAt = System.currentTimeMillis() + 180_000;
        player.setCombatJournal("{\"vitals\":{\"hp\":900,\"at\":1000,\"reviveAt\":" + reviveAt + "}}");
        var first = service.state(USER, 1L);
        assertEquals(true, ((Map<?, ?>) first.get("professions")).get("migrated"));
        var savedVitals = HomesteadCampaign.read(player.getCombatJournal()).vitals;
        assertEquals(520, savedVitals.hp());
        assertEquals(reviveAt, savedVitals.reviveAt());
        String saved = player.getProfessions();
        var again = service.state(USER, 1L);
        assertEquals(false, ((Map<?, ?>) again.get("professions")).get("migrated"));
        assertEquals(saved, player.getProfessions());
    }

    @Test
    void replayingSingleDuelReturnsOriginalAwardWithoutTrainingTwice() {
        var first = service.challenge(USER, 1L, "HUNT_1", "HUNT_RABBIT", 0L, null);
        var receipt = (HomesteadCampaign.Report) first.get("battleReport");
        assertEquals(7, receipt.professionXp().size());
        assertTrue(receipt.professionXp().values().stream().mapToLong(Long::longValue).sum() > 0);
        assertTrue(receipt.consumed().isEmpty(), "行囊为空时不虚报消耗");
        var saved = player.getProfessions();
        var replay = service.challenge(USER, 1L, "HUNT_1", "HUNT_RABBIT", 0L, null);
        assertEquals(receipt, replay.get("battleReport"));
        assertEquals(saved, player.getProfessions());
    }

    @Test
    void previewOfAFreshPlayerIsReadOnlyAndMatchesProductionRates() {
        var def = content.actions().stream().filter(a -> a.level() == 1 && a.battle() == null && a.inputs().isEmpty())
                .findFirst().orElseThrow();
        var view = service.actionPreview(USER, def.code());
        long ms = ((Number) view.get("perMs")).longValue();
        assertEquals(def.xp() * 3_600_000L / ms, view.get("xpPerHour"));
        assertTrue(((Number) view.get("outputPerHour")).longValue() > 0);
        assertTrue(((Map<?,?>) view.get("bonusRows")).isEmpty());
        assertTrue(((List<?>) view.get("loadoutOptions")).isEmpty(), "新建档还没有配装");
        verify(players, never()).selectByUserForUpdate(any());
        verify(players, never()).updateProgress(any());
        verify(players, never()).insert(any(HomesteadPlayer.class));
        verifyNoInteractions(redis);
    }

    @Test
    void firstLevelCanChooseLastMapAndReplayKeepsOriginalDifficultyAndLoadout() {
        var outfit = new com.ihomy.entity.HomesteadLoadout();
        outfit.setSlotIndex(1);
        outfit.setPayload("{}");
        when(outfits.selectList(any())).thenReturn(List.of(outfit));
        var result = service.challenge(USER, 1L, "EXORCISE_7", "SEAL_DEMON", 0L, "HARD", 1, null);
        var report = (HomesteadCampaign.Report) result.get("battleReport");
        assertEquals("HARD", report.difficulty());
        assertEquals(1, report.loadoutApplied());
        assertTrue(report.durationMs() > 0);
        assertEquals(report.durationMs(), mapper.readTree(mapper.writeValueAsString(report)).get("durationMs").asLong());
        var replay = service.challenge(USER, 1L, "EXORCISE_7", "SEAL_DEMON", 0L, "HARD", 0, null);
        assertEquals(report, replay.get("battleReport"));
        assertThrows(BizException.class, () -> service.challenge(USER, 1L, "EXORCISE_7", "SEAL_DEMON", 0L, "NORMAL", 1, null));
    }

    @Test
    void rejectsUnownedLoadoutAndUnknownDifficultyBeforeChargingEntry() {
        player.setCoins(1000L);
        assertThrows(BizException.class, () -> service.challenge(USER, 1L, "HUNT_1_DEEP", null, 0, "NORMAL", 49, null));
        assertThrows(BizException.class, () -> service.challenge(USER, 1L, "HUNT_1", null, 0, "UNKNOWN", 0, null));
        assertEquals(1000L, player.getCoins());
    }

    @Test
    void castingBuildsProficiencyAndLevelsTheSkillUp() {
        // 技能必须先学会才会施放:新档默认一门都没有
        player.setCombatSkills(mapper.writeValueAsString(new HomesteadCombatBook.Data(
                Map.of(), Map.of(), Map.of(), List.of("HUNT_AIM", "COMMON_STRIKE", "COMMON_GALE",
                        "COMMON_FURY", "COMMON_BULWARK", "COMMON_HEAL"))));
        service.challenge(USER, 1L, "HUNT_1", "HUNT_RABBIT", 0L, null);

        var saved = mapper.readValue(player.getCombatSkills(), HomesteadCombatBook.Data.class);
        assertNotNull(saved, "技能熟练度随对局落库");
        assertFalse(saved.levels().isEmpty(), "至少用过一门技能");
        boolean leveled = saved.levels().values().stream().anyMatch(level -> level > 1);
        boolean earning = saved.xp().values().stream().anyMatch(xp -> xp > 0);
        assertTrue(leveled || earning, "要累计熟练度或已升级");
        int learned = saved.levels().keySet().stream()
                .mapToInt(code -> saved.levels().get(code)).max().orElse(1);
        assertTrue(learned <= content.battleMaxLevel(), "等级不越过上限");
    }

    @Test
    void acknowledgementOnlyClearsTheMatchingBattle() {
        service.challenge(USER, 1L, "HUNT_1", "HUNT_RABBIT", 0L, null);
        var battle = (Map<?, ?>) service.state(USER, 1L).get("battle");
        assertNotNull(battle);

        var kept = service.ackBattle(USER, 1L, "another-one");
        assertNotNull(kept.get("battle"), "别的 id 不能清掉日志");

        var cleared = service.ackBattle(USER, 1L, String.valueOf(battle.get("id")));
        assertNull(cleared.get("battle"));
        assertNull(player.getBattleLog());
    }

    @Test
    void skillBarOrderIsSavedAndValidated() {
        professions(1, 1, 1, 1);
        // 新档默认没有技能,先按「已学会」落一份存档
        player.setCombatSkills(mapper.writeValueAsString(new HomesteadCombatBook.Data(
                Map.of(), Map.of(), Map.of(), List.of("COMMON_STRIKE", "COMMON_GALE", "COMMON_FURY",
                        "COMMON_BULWARK", "COMMON_HEAL", "HUNT_AIM", "MELEE_CLEAVE"))));
        var mixed = List.of("HUNT_AIM", "MELEE_CLEAVE", "COMMON_STRIKE");
        var state = service.saveCombatSlots(USER, 1L, null, mixed, null);
        var combat = (Map<?, ?>) state.get("combatSkills");
        assertEquals(5, combat.get("maxSlots"));
        var ranged = schoolRow(combat, "RANGED");
        assertEquals("RANGED", ranged.get("school"));
        assertEquals(mixed, combat.get("order"));
        assertEquals(mixed, ranged.get("order"));
        assertEquals(mixed, schoolRow(combat, "MAGIC").get("order"));
        assertEquals(1, ranged.get("level"), "远程流派等级决定解锁门槛");
        assertEquals("MELEE", combat.get("activeSchool"), "没配武器时空手按近战流派");

        assertThrows(BizException.class,
                () -> service.saveCombatSlots(USER, 1L, "RANGED", List.of("HUNT_PIERCE"), null), "未解锁不能放");
        assertThrows(BizException.class,
                () -> service.saveCombatSlots(USER, 1L, null, List.of("PASSIVE_IRONBODY"), null), "被动技能不能占主动槽");
        assertThrows(BizException.class,
                () -> service.saveCombatSlots(USER, 1L, "RANGED", List.of("HUNT_AIM", "HUNT_AIM"), null), "不能重复");
        assertThrows(BizException.class,
                () -> service.saveCombatSlots(USER, 1L, "RANGED",
                        List.of("COMMON_STRIKE", "HUNT_AIM", "COMMON_GALE", "COMMON_FURY", "COMMON_BULWARK", "COMMON_HEAL"),
                        null), "最多 5 个");
        assertThrows(BizException.class,
                () -> service.saveCombatSlots(USER, 1L, "RANCH", List.of(), null), "没有这个流派");
    }

    @Test
    void learningASkillConsumesItsBookAndUnlocksTheBar() {
        professions(1, 13, 1, 1);
        var book = item("BOOK_HUNT_PIERCE", 2L);
        when(items.selectList(any())).thenReturn(List.of(book));
        // 显式存档(非老档):只学过 COMMON_STRIKE 与 HUNT_AIM
        player.setCombatSkills(mapper.writeValueAsString(new HomesteadCombatBook.Data(
                Map.of(), Map.of(), Map.of(), List.of("COMMON_STRIKE", "HUNT_AIM"))));

        var state = service.learnCombatSkill(USER, 1L, "HUNT_PIERCE", null);
        var ranged = schoolRow((Map<?, ?>) state.get("combatSkills"), "RANGED");
        var pierce = skillRow(ranged, "HUNT_PIERCE");
        assertEquals(true, pierce.get("learned"));
        assertEquals(1L, ((Number) pierce.get("bookQty")).longValue(), "学完扣掉一本");
        verify(items).updateById(book);
        var saved = mapper.readValue(player.getCombatSkills(), HomesteadCombatBook.Data.class);
        assertTrue(saved.learned().contains("HUNT_PIERCE"), "已习得要落库");
        assertThrows(BizException.class,
                () -> service.learnCombatSkill(USER, 1L, "HUNT_PIERCE", null), "不能重复学");
    }

    @Test
    void learningNeedsTheLevelGateAndABookInTheBag() {
        professions(1, 1, 1, 1);
        player.setCombatSkills(mapper.writeValueAsString(new HomesteadCombatBook.Data(
                Map.of(), Map.of(), Map.of(), List.of("COMMON_STRIKE", "HUNT_AIM"))));
        assertThrows(BizException.class,
                () -> service.learnCombatSkill(USER, 1L, "HUNT_PIERCE", null), "远程流派等级不够");
        professions(1, 13, 1, 1);
        assertThrows(BizException.class,
                () -> service.learnCombatSkill(USER, 1L, "HUNT_PIERCE", null), "背包里没有技能书");
        assertThrows(BizException.class,
                () -> service.learnCombatSkill(USER, 1L, "NO_SUCH_SKILL", null), "没有这个技能");
        verify(items, never()).updateById(any(HomesteadItem.class));
    }

    @Test
    void freshSaveHasNoSkillsUntilABookIsLearned() {
        // 全新档:一门技能都不预置,技能栏为空
        var state = service.state(USER, 1L);
        var schools = (List<?>) ((Map<?, ?>) state.get("combatSkills")).get("schools");
        assertEquals(3, schools.size(), "三个武器流派各一条技能栏");
        for (Object value : schools) {
            var row = (Map<?, ?>) value;
            assertEquals(List.of(), row.get("order"), "新档技能栏应为空");
            for (Object skill : (List<?>) row.get("skills")) {
                assertEquals(false, ((Map<?, ?>) skill).get("learned"), "没学过的技能不能使用");
            }
        }
        assertThrows(BizException.class,
                () -> service.saveCombatSlots(USER, 1L, "RANGED", List.of("COMMON_STRIKE"), null),
                "没学会的技能不能上技能栏");

        // 拿到技能书并学会之后才进得了技能栏
        professions(1, 1, 1, 1);
        var book = item("BOOK_COMMON_STRIKE", 1L);
        when(items.selectList(any())).thenReturn(List.of(book));
        var learned = service.learnCombatSkill(USER, 1L, "COMMON_STRIKE", null);
        var ranged = schoolRow((Map<?, ?>) learned.get("combatSkills"), "RANGED");
        var strike = skillRow(ranged, "COMMON_STRIKE");
        assertEquals(true, strike.get("learned"));
        var saved = mapper.readValue(player.getCombatSkills(), HomesteadCombatBook.Data.class);
        assertTrue(saved.learned().contains("COMMON_STRIKE"), "已习得要落库");
        var slotted = service.saveCombatSlots(USER, 1L, "RANGED", List.of("COMMON_STRIKE"), null);
        var rangedRow = schoolRow((Map<?, ?>) slotted.get("combatSkills"), "RANGED");
        assertEquals(List.of("COMMON_STRIKE"), rangedRow.get("order"));
    }

    @Test
    void legacySavesKeepTheSkillsTheyCouldAlreadyCast() {
        // 技能书上线前的老档:没有 learned 字段,远程练到 13 级
        professions(1, 13, 1, 1);
        player.setCombatSkills(mapper.writeValueAsString(new HomesteadCombatBook.Data(
                Map.of(), Map.of(), Map.of(), null)));

        var state = service.state(USER, 1L);
        var ranged = schoolRow((Map<?, ?>) state.get("combatSkills"), "RANGED");
        var learned = ((List<?>) ranged.get("skills")).stream().map(row -> (Map<?, ?>) row)
                .filter(row -> Boolean.TRUE.equals(row.get("learned")))
                .map(row -> row.get("code")).toList();
        assertTrue(learned.contains("HUNT_AIM"), "老档原本能用的技能要保留: " + learned);
        assertTrue(learned.contains("HUNT_PIERCE"), "等级已到的流派技能也要保留: " + learned);
        assertTrue(learned.contains("WARD_BASH"), "防御技能老档也按等级可用: " + learned);
        assertEquals(13, ((Number) ranged.get("level")).intValue());
    }

    @Test
    void contentShipsEveryMonsterAttributeForTheScoutingPanel() {
        var monsters = (List<?>) service.contentView().get("monsters");
        for (Object value : monsters) {
            var battle = (Map<?, ?>) ((Map<?, ?>) value).get("battle");
            assertNotNull(battle, "怪物要带战斗属性: " + value);
            assertEquals(2, ((List<?>) battle.get("weak")).size(), "弱点两项: " + battle);
            assertEquals(2, ((List<?>) battle.get("tough")).size(), "抗性两项: " + battle);
            assertNotNull(battle.get("dodge"), "闪避倾向要下发: " + battle);
            assertEquals(12, ((Map<?, ?>) battle.get("defenses")).size(), "11 种攻击方式 + 徒手");
        }
        assertEquals(60, monsters.size(), "全部怪物都带完整对手属性");
    }

    /** 七维等级:战斗解锁门槛只看这里(近战/远程/道法/气),与生活技能无关 */
    private void professions(int melee, int ranged, int magic, int qi) {
        Map<String, Integer> levels = new LinkedHashMap<>();
        Map<String, Integer> xp = new LinkedHashMap<>();
        for (String code : HomesteadProfessions.CODES) {
            levels.put(code, 1);
            xp.put(code, 0);
        }
        levels.put("MELEE", melee);
        levels.put("RANGED", ranged);
        levels.put("MAGIC", magic);
        levels.put("QI", qi);
        player.setProfessions(mapper.writeValueAsString(
                new HomesteadProfessions.Data(levels, xp, 0, null, 0, Map.of())));
    }

    private static Map<?, ?> schoolRow(Map<?, ?> combatSkills, String school) {
        return ((List<?>) combatSkills.get("schools")).stream()
                .map(row -> (Map<?, ?>) row)
                .filter(row -> school.equals(row.get("school")))
                .findFirst().orElseThrow();
    }

    private static Map<?, ?> skillRow(Map<?, ?> school, String code) {
        return ((List<?>) school.get("skills")).stream()
                .map(row -> (Map<?, ?>) row)
                .filter(row -> code.equals(row.get("code")))
                .findFirst().orElseThrow();
    }

    private HomesteadSkill skill(String code, int level) {
        var row = new HomesteadSkill();
        row.setUserId(USER);
        row.setSkillCode(code);
        row.setLevel(level);
        row.setXp(0L);
        return row;
    }

    private HomesteadItem item(String code, long qty) {
        var row = new HomesteadItem();
        row.setUserId(USER);
        row.setItemCode(code);
        row.setQty(qty);
        return row;
    }
}
