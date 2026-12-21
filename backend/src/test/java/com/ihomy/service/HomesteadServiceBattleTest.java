package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.entity.HomesteadBuff;
import com.ihomy.entity.HomesteadCarry;
import com.ihomy.entity.HomesteadGear;
import com.ihomy.entity.HomesteadItem;
import com.ihomy.entity.HomesteadPlayer;
import com.ihomy.entity.HomesteadSkill;
import com.ihomy.entity.HomesteadWear;
import com.ihomy.homestead.content.EffectKind;
import com.ihomy.homestead.content.HomesteadContent;
import com.ihomy.homestead.content.SkillDef;
import com.ihomy.homestead.core.HomesteadBonus;
import com.ihomy.homestead.core.HomesteadCombatBook;
import com.ihomy.homestead.core.HomesteadCampaign;
import com.ihomy.homestead.core.HomesteadVitals;
import com.ihomy.homestead.content.AttackType;
import com.ihomy.homestead.core.HomesteadProfessions;
import com.ihomy.mapper.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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
    private final HomesteadBuffMapper buffs = mock(HomesteadBuffMapper.class);
    private final HomesteadCarryMapper carry = mock(HomesteadCarryMapper.class);
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final HomesteadService service = new HomesteadService(content, players, skills, items,
            tools, gears, wear, mock(HomesteadBuildingMapper.class),
            buffs, outfits, mock(HomesteadExpeditionMapper.class),
            rareStats, mock(HomesteadEnhanceStatMapper.class), carry,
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
    void clearingTenWavesReturnsTheTicketOnlyOnceAndReportsTheProfit() {
        player.setProfessions(HomesteadProfessions.migrate(150, AttackType.THRUST).write(mapper));
        player.setCoins(15L);
        var out = service.challenge(USER, 1L, "HUNT_1", null, 0L, null);
        var report = (HomesteadCampaign.Report) out.get("battleReport");
        assertTrue(report.won());
        assertEquals(5L, report.coins());
        assertEquals(20L, player.getCoins());
        service.challenge(USER, 1L, "HUNT_1", null, 0L, null);
        assertEquals(20L, player.getCoins());
    }

    @Test
    void missingTheBossStillCostsTheTicket() {
        player.setCoins(2205L);
        var out = service.challenge(USER, 1L, "EXORCISE_7_DEEP", null, 0L, null);
        var report = (HomesteadCampaign.Report) out.get("battleReport");
        assertFalse(report.won());
        assertEquals(0L, report.coins());
        assertEquals(0L, player.getCoins());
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
        assertTrue(((Number) wave.get("cooldownBp")).intValue() >= 0);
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
        var earnings = HomesteadCampaign.read(player.getCombatJournal()).earnings;
        assertEquals(1L, earnings.rounds);
        assertEquals(receipt.xp(), earnings.xp);
        assertEquals(receipt.loot(), earnings.loot);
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
    void aNormalDuelReportsTheSameTrainingAsTheReadOnlyVictoryPreview() {
        professions(100, 100, 100, 100);
        when(players.selectOne(any())).thenReturn(player);
        String before = player.getProfessions();
        var scout = service.actionPreview(USER, "SLAY_DRAGON");
        assertNotEquals("LEVEL", scout.get("limitReason"));
        assertTrue(((Number) scout.get("xp")).longValue() > content.monster("SLAY_DRAGON").xp());
        var view = service.actionPreview(USER, "HUNT_RABBIT");
        assertEquals(before, player.getProfessions());
        assertEquals(9L, view.get("xp"), "低阶对手不能按人物高阶套倍率");
        var result = service.challenge(USER, 1L, "HUNT_1", "HUNT_RABBIT", 0L, null);
        var receipt = (HomesteadCampaign.Report) result.get("battleReport");
        assertTrue(receipt.won());
        assertEquals(view.get("professionXp"), receipt.professionXp());
        assertEquals(view.get("xp"), receipt.xp());
        assertEquals(receipt.xp(), receipt.professionXp().values().stream().mapToLong(Long::longValue).sum());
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
        assertEquals(HomesteadCombatBook.BOOK_XP, pierce.get("studyXp"));
        var result = service.learnCombatSkill(USER, 1L, "HUNT_PIERCE", null);
        var studied = skillRow(schoolRow((Map<?, ?>) result.get("combatSkills"), "RANGED"), "HUNT_PIERCE");
        assertTrue(((Number) studied.get("level")).intValue() > 1);
        assertEquals(0L, ((Number) studied.get("bookQty")).longValue());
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
    void firstAidIsImmediateSingleUseAndNeverSpendsAtFullHealthDuringRestOrOnCooldown() {
        String code = "P2_FOOD_T1_2";
        var food = item(code, 3L);
        when(items.selectList(any())).thenReturn(List.of(food));
        var state = service.state(USER, 1L);
        long max = ((Number) ((Map<?, ?>) state.get("campaign")).get("maxHp")).longValue();
        assertThrows(BizException.class, () -> service.consume(USER, 1L, code, 1, false, null));
        var campaign = HomesteadCampaign.read(player.getCombatJournal());
        long now = System.currentTimeMillis();
        campaign.vitals = new HomesteadVitals(0L, now, now + 60_000L);
        player.setCombatJournal(campaign.write());
        assertThrows(BizException.class, () -> service.consume(USER, 1L, code, 1, false, null));
        assertEquals(3L, food.getQty());

        campaign.vitals = new HomesteadVitals(1L, now, 0L);
        player.setCombatJournal(campaign.write());
        var used = service.consume(USER, 1L, code, 3, false, null);
        var receipt = (Map<?, ?>) used.get("consume");
        assertEquals(1, receipt.get("qty"));
        assertEquals(true, receipt.get("capped"));
        long restored = Math.max(1L, max * content.item(code).buff().bp() / 10_000L);
        assertEquals(restored, receipt.get("healed"));
        var saved = HomesteadCampaign.read(player.getCombatJournal());
        assertEquals(1L + restored, saved.vitals.hp());
        assertEquals(now, saved.vitals.at());
        assertTrue(saved.healReadyAt >= now + 5_000L);
        assertEquals(saved.healReadyAt, ((Map<?, ?>) used.get("campaign")).get("healReadyAt"));
        saved.healReadyAt = System.currentTimeMillis() + 60_000L;
        player.setCombatJournal(saved.write());
        assertThrows(BizException.class, () -> service.consume(USER, 1L, code, 1, false, null));
        assertEquals(2L, food.getQty());
        verify(buffs, never()).insert(any(HomesteadBuff.class));
    }

    @Test
    void instantManaRequiresAWaterskinAndARealDeficit() {
        var cup = drink(1L, "P2_DRINK_T9_6", 3);
        wearWaterskin();
        when(players.settlementRows(eq(USER), any())).thenAnswer(call -> rows(List.of(), List.of(cup)));
        assertThrows(BizException.class, () -> service.consume(USER, 1L, cup.getItemCode(), 1, true, null));
        player.setCombatSkills(mapper.writeValueAsString(new HomesteadCombatBook.Data(
                Map.of(), Map.of(), Map.of(), List.of("COMMON_STRIKE"))));
        service.challenge(USER, 1L, "HUNT_1", "HUNT_RABBIT", 0L, null);
        assertEquals(3L, cup.getQty(), "十点缺口不消耗二十八点的饮品");
        verify(buffs, never()).insert(any(HomesteadBuff.class));
    }

    @Test
    void aHighTierDrinkIsConsumedByAHeavySkillAndRecordedInTheReplay() {
        var cup = drink(1L, "P2_DRINK_T9_6", 3);
        wearWaterskin();
        when(players.settlementRows(eq(USER), any())).thenAnswer(call -> rows(List.of(), List.of(cup)));
        professions(150, 150, 150, 150);
        player.setCombatSkills(mapper.writeValueAsString(new HomesteadCombatBook.Data(
                Map.of(), Map.of(), Map.of(), List.of("EXORCISE_EDICT"))));
        service.challenge(USER, 1L, "HUNT_1", "HUNT_RABBIT", 0L, null);
        var battle = (Map<?, ?>) service.state(USER, 1L).get("battle");
        var wave = (Map<?, ?>) ((List<?>) battle.get("waves")).getFirst();
        assertEquals(2L, cup.getQty());
        var recovery = (Map<?, ?>) wave.get("recovery");
        assertTrue(((Number) recovery.get("drinkMp")).longValue() >= 28L);
        assertTrue(((List<?>) wave.get("events")).stream()
                .map(event -> (Map<?, ?>) event).anyMatch(event -> ((Number) event.get("kind")).intValue() == 11));
        verify(buffs, never()).insert(any(HomesteadBuff.class));
    }

    @ParameterizedTest
    @ValueSource(ints = {27, 28})
    void enhancedWaterskinUsesTheBaseDoseAsTheMinimumManaDeficit(int deficit) {
        var cup = drink(1L, "P2_DRINK_T9_6", 3);
        // 强化水囊加成 6%，28 点最多可回 29 点。主手词缀按四分之一生效，省气 1% 后实耗为 27 点。
        wearWaterskin(20, deficit == 27 ? "MP_COST:COMBAT:400" : "");
        when(players.settlementRows(eq(USER), any())).thenAnswer(call -> rows(List.of(), List.of(cup)));
        professions(150, 150, 150, 150);
        player.setCombatSkills(mapper.writeValueAsString(new HomesteadCombatBook.Data(
                Map.of("ALL", List.of("EXORCISE_PURGE")), Map.of(), Map.of(), List.of("EXORCISE_PURGE"),
                Map.of("ALL", List.of(new HomesteadCombatBook.Trigger("FOE_SINGLE", null))))));
        service.challenge(USER, 1L, "HUNT_1", "HUNT_RABBIT", 0L, null);
        var state = service.state(USER, 1L);
        var bags = (List<?>) ((Map<?, ?>) state.get("carry")).get("bags");
        var skin = bags.stream().map(b -> (Map<?, ?>) b).filter(b -> "DRINK".equals(b.get("bag")))
                .findFirst().orElseThrow();
        assertEquals(600, skin.get("bonusBp"));
        var wave = (Map<?, ?>) ((List<?>) ((Map<?, ?>) state.get("battle")).get("waves")).getFirst();
        var events = ((List<?>) wave.get("events")).stream().map(e -> (Map<?, ?>) e).toList();
        var cast = events.stream().filter(e -> "EXORCISE_PURGE".equals(e.get("skill"))
                && ((Number) e.get("kind")).intValue() == 9).findFirst().orElseThrow();
        long max = ((Number) wave.get("mpMax")).longValue();
        assertEquals(deficit, max - ((Number) cast.get("mp")).longValue());
        var drinks = events.stream().filter(e -> ((Number) e.get("kind")).intValue() == 11).toList();
        if (deficit == 27) {
            assertEquals(3L, cup.getQty());
            assertTrue(drinks.isEmpty());
            assertFalse(wave.containsKey("recovery"));
        } else {
            assertEquals(2L, cup.getQty());
            assertEquals(1, drinks.size());
            assertEquals(28L, ((Number) drinks.getFirst().get("value")).longValue());
            assertEquals(max, ((Number) drinks.getFirst().get("mp")).longValue());
            assertEquals(28L, ((Number) ((Map<?, ?>) wave.get("recovery")).get("drinkMp")).longValue());
        }
    }

    @Test
    void ongoingRecoveryWorksFromBothBackpackAndWaterskin() {
        var cup = drink(1L, "P2_DRINK_T9_7", 2);
        var food = item("P2_FOOD_T1_5", 2);
        wearWaterskin();
        when(items.selectList(any())).thenReturn(List.of(food));
        when(players.settlementRows(eq(USER), any())).thenAnswer(call -> rows(List.of(), List.of(cup)));
        service.consume(USER, 1L, cup.getItemCode(), 1, true, null);
        service.consume(USER, 1L, food.getItemCode(), 1, false, null);
        verify(buffs).insert(argThat((HomesteadBuff row) -> EffectKind.REGEN_MP.equals(row.getKind())
                && row.getBp() >= 44 && row.getExpireAt().isAfter(LocalDateTime.now().plusMinutes(41))));
        verify(buffs).insert(argThat((HomesteadBuff row) -> EffectKind.REGEN_HP.equals(row.getKind())
                && row.getBp() == 12 && row.getExpireAt().isAfter(LocalDateTime.now().plusMinutes(17))));
        assertEquals(1L, cup.getQty());
        assertEquals(1L, food.getQty());
    }

    @Test
    void anActiveCombatPowerBuffSkipsTheBattleDrink() {
        // 包里带着 POWER/COMBAT 的战斗加成(碎片)时,开战前那瓶酒不该再白喝一份
        var shard = powerBuff("HUNT_SHARD_1", EffectKind.TARGET_COMBAT);
        var wine = drink(1L, "BRAVE_WINE", 2);
        wearWaterskin();
        when(players.settlementRows(eq(USER), any())).thenAnswer(call -> rows(List.of(shard), List.of(wine)));

        service.challenge(USER, 1L, "HUNT_1", "HUNT_RABBIT", 0L, null);

        assertEquals(2L, wine.getQty(), "已有同类战斗加成就保留这瓶酒");
        verify(buffs, never()).insert(any(HomesteadBuff.class));
        verify(carry, never()).updateById(any(HomesteadCarry.class));
    }

    @Test
    void aBattleDrinkFiresOnceAndLandsAsACombatBuff() {
        // 目标不是 COMBAT 的加成挡不住这瓶酒;战斗动作没有生活技能,也必须按 COMBAT 认
        var shard = powerBuff("PEARL", "FISHING");
        var wine = drink(1L, "BRAVE_WINE", 2);
        wearWaterskin();
        when(players.settlementRows(eq(USER), any())).thenAnswer(call -> rows(List.of(shard), List.of(wine)));

        service.challenge(USER, 1L, "HUNT_1", "HUNT_RABBIT", 0L, null);

        assertEquals(1L, wine.getQty(), "目标不对的加成不挡酒,喝完扣一份");
        verify(buffs).insert(argThat((HomesteadBuff row) -> "BRAVE_WINE".equals(row.getItemCode())
                && EffectKind.POWER.equals(row.getKind())
                && EffectKind.TARGET_COMBAT.equals(row.getTarget())));
        verify(carry).updateById(wine);
    }

    @Test
    void yieldBonusOnlyShowsUpInGatherPreviews() {
        // YIELD/ALL 的料理和装备只加采集产量:加工预览再显示「产量 +6%」就是骗人
        var cheese = new HomesteadBuff();
        cheese.setUserId(USER);
        cheese.setItemCode("FRESH_CHEESE");
        cheese.setKind(EffectKind.YIELD);
        cheese.setTarget(EffectKind.TARGET_ALL);
        cheese.setBp(600);
        cheese.setExpireAt(LocalDateTime.now().plusMinutes(10));
        when(players.settlementRows(eq(USER), any())).thenAnswer(call -> rows(List.of(cheese), List.of()));

        var gather = content.actions().stream()
                .filter(action -> action.skill() != null && !action.yields().isEmpty())
                .filter(action -> SkillDef.KIND_GATHER.equals(content.skill(action.skill()).kind()))
                .findFirst().orElseThrow();
        var process = content.actions().stream()
                .filter(action -> action.skill() != null)
                .filter(action -> SkillDef.KIND_PROCESS.equals(content.skill(action.skill()).kind()))
                .findFirst().orElseThrow();

        assertTrue(yieldBpOf(gather) > 0, "采集预览要看得到产量加成");
        assertEquals(0, yieldBpOf(process), "加工预览不能把产量加成算进去");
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
            assertEquals(AttackType.values().length + 1, ((Map<?, ?>) battle.get("defenses")).size(), "所有攻击方式 + 徒手");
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
                new HomesteadProfessions.Data(levels, xp, null, 0, Map.of())));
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

    @SuppressWarnings("unchecked")
    private int yieldBpOf(com.ihomy.homestead.content.ActionDef action) {
        Map<String, HomesteadBonus.Bonus> rows = (Map<String, HomesteadBonus.Bonus>)
                service.actionPreview(USER, action.code()).get("bonusRows");
        return rows.values().stream().mapToInt(HomesteadBonus.Bonus::yieldBp).sum();
    }

    private HomesteadPlayerMapper.SettlementRows rows(List<HomesteadBuff> activeBuffs, List<HomesteadCarry> carried) {
        return new HomesteadPlayerMapper.SettlementRows(
                skills.selectList(null), items.selectList(null), tools.selectList(null), wear.selectList(null),
                List.of(), activeBuffs, outfits.selectList(null), carried, List.of(), List.of(), List.of(),
                rareStats.selectList(null));
    }

    /** 随身格要有水囊才装得下:没戴行囊时载入会把超出容量的东西退回背包,这里先把水囊穿上 */
    private void wearWaterskin() {
        wearWaterskin(0, null);
    }

    private void wearWaterskin(int enhance, String bowAffixes) {
        var skin = new HomesteadGear();
        skin.setId(31L);
        skin.setUserId(USER);
        skin.setGearCode("WATER_SKIN");
        skin.setQuality(enhance > 0 ? "LEGENDARY" : "COMMON");
        skin.setAffixes("");
        skin.setEnhance(enhance);
        skin.setWear(0);
        skin.setWornLevel(0);
        skin.setLocked(0);
        var row = new HomesteadWear();
        row.setUserId(USER);
        row.setSlotCode("SKIN");
        row.setGearId(31L);
        if (bowAffixes == null) {
            when(gears.selectList(any())).thenReturn(List.of(skin));
            when(wear.selectList(any())).thenReturn(List.of(row));
            return;
        }
        var bow = new HomesteadGear();
        bow.setId(32L);
        bow.setUserId(USER);
        bow.setGearCode("APPRENTICE_BOW");
        bow.setQuality("COMMON");
        bow.setAffixes(bowAffixes);
        bow.setEnhance(0);
        bow.setWear(0);
        bow.setWornLevel(0);
        bow.setLocked(0);
        var hand = new HomesteadWear();
        hand.setUserId(USER);
        hand.setSlotCode("WEAPON");
        hand.setGearId(32L);
        when(gears.selectList(any())).thenReturn(List.of(skin, bow));
        when(wear.selectList(any())).thenReturn(List.of(row, hand));
    }

    private static HomesteadBuff powerBuff(String itemCode, String target) {
        var row = new HomesteadBuff();
        row.setUserId(USER);
        row.setItemCode(itemCode);
        row.setKind(EffectKind.POWER);
        row.setTarget(target);
        row.setBp(400);
        row.setExpireAt(LocalDateTime.now().plusMinutes(10));
        return row;
    }

    private static HomesteadCarry drink(long id, String itemCode, long qty) {
        var row = new HomesteadCarry();
        row.setId(id);
        row.setUserId(USER);
        row.setBag("DRINK");
        row.setSlot(1);
        row.setItemCode(itemCode);
        row.setQty(qty);
        return row;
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
