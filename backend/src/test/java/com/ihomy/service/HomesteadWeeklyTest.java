package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.entity.HomesteadItem;
import com.ihomy.entity.HomesteadPlayer;
import com.ihomy.entity.HomesteadSkill;
import com.ihomy.entity.HomesteadWeekly;
import com.ihomy.homestead.content.HomesteadContent;
import com.ihomy.homestead.core.QuestBoard;
import com.ihomy.mapper.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * 技能周常(第四轮 §8 E):每门技能每周一单,动作与服务都推进度,周一换周,领取后不可再领。
 * 只走 mock 装配,不依赖 Spring 上下文。
 */
class HomesteadWeeklyTest {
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
    private final HomesteadApprenticeMapper apprentices = mock(HomesteadApprenticeMapper.class);
    private final HomesteadWeeklyMapper weeks = mock(HomesteadWeeklyMapper.class);
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final ObjectMapper mapper = new ObjectMapper();
    private final HomesteadService service = new HomesteadService(content, players, skills, items,
            tools, gears, wear, mock(HomesteadBuildingMapper.class),
            buffs, outfits, mock(HomesteadExpeditionMapper.class),
            rareStats, mock(HomesteadEnhanceStatMapper.class), mock(HomesteadCarryMapper.class),
            mock(HomesteadQuestStateMapper.class), mock(HomesteadQuestMetaMapper.class), mock(HomesteadQuestExchangeMapper.class),
            apprentices, weeks, redis, mock(PointsService.class), new ObjectMapper());
    private final HomesteadPlayer player = new HomesteadPlayer();

    @BeforeEach
    void loadPlayer() {
        player.setUserId(USER);
        player.setLastSettleAt(LocalDateTime.now());
        player.setCoins(100_000L);
        when(players.selectByUserForUpdate(USER)).thenReturn(player);
        when(players.settlementRows(eq(USER), any())).thenAnswer(call -> new HomesteadPlayerMapper.SettlementRows(
                skills.selectList(null), items.selectList(null), tools.selectList(null), wear.selectList(null),
                List.of(), List.of(), outfits.selectList(null), List.of(), List.of(),
                List.of(), List.of(), rareStats.selectList(null)));
    }

    @Test
    void firstVisitCreatesOneRowPerSkillForTheCurrentWeek() {
        var view = weeklyView(service.state(USER, 1L));

        assertEquals(QuestBoard.weekKey(LocalDate.now()), view.get("weekKey"));
        assertEquals(2, view.get("crystal"));
        @SuppressWarnings("unchecked")
        var rows = (List<Map<String, Object>>) view.get("rows");
        assertEquals(16, rows.size());
        assertTrue(rows.stream().allMatch(row -> content.activeSkill((String) row.get("skill"))));
        verify(weeks, times(16)).insert(any(HomesteadWeekly.class));
        var wood = row(rows, "WOOD");
        assertEquals(60, wood.get("target"));
        assertEquals(0, wood.get("progress"));
        assertEquals(false, wood.get("claimed"));
        assertEquals(1080, wood.get("xp"), "1 级砍木 6 经验 × 60 次 × 3");
        var enhance = row(rows, "ENHANCE");
        assertEquals(20, enhance.get("target"));
    }

    @Test
    void settledActionsAdvanceTheirOwnSkillOnly() {
        service.startAction(USER, 1L, "G2_WOOD_T1_A", 0, null);
        player.setLastSettleAt(LocalDateTime.now().minusSeconds(30));

        var view = weeklyView(service.state(USER, 1L));

        @SuppressWarnings("unchecked")
        var rows = (List<Map<String, Object>>) view.get("rows");
        int progress = (Integer) row(rows, "WOOD").get("progress");
        assertTrue(progress >= 5 && progress <= 12, "30 秒捡松枝(3 秒一次)应记 5–12 次,实际 " + progress);
        assertEquals(0, row(rows, "FORAGE").get("progress"), "别的技能不跟着涨");
    }

    @Test
    void serviceUnitsAlsoAdvanceTheServiceSkill() {
        var twig = new HomesteadItem();
        twig.setItemCode("PINE_TWIG");
        twig.setQty(10L);
        when(items.selectList(any())).thenReturn(List.of(twig));
        service.sell(USER, 1L, "PINE_TWIG", 3, "BARGAIN", false, null);
        var slot = mapper.readValue(player.getServiceJob(), HomesteadService.ServiceSlot.class);
        long per = slot.job().perMs();
        var shifted = new HomesteadService.ServiceJob(slot.job().id(), slot.job().kind(), slot.job().target(),
                slot.job().qty(), slot.job().done(), per, slot.job().startedAt() - per * 3,
                slot.job().finishAt() - per * 3, slot.job().extra(), slot.job().summary(), slot.job().runs());
        player.setServiceJob(mapper.writeValueAsString(new HomesteadService.ServiceSlot(shifted, slot.last())));

        var view = weeklyView(service.state(USER, 1L));

        @SuppressWarnings("unchecked")
        var rows = (List<Map<String, Object>>) view.get("rows");
        assertEquals(3, row(rows, "TRADE").get("progress"), "换钱做了 3 件就记 3 次");
    }

    @Test
    void claimingPaysExperienceCrystalAndMarksTheWeek() {
        stubSeed("WOOD", 60, 60, 0);

        var out = service.claimWeekly(USER, 1L, "WOOD", null);

        verify(items).insert(org.mockito.ArgumentMatchers.argThat(
                (HomesteadItem item) -> "TASK_CRYSTAL".equals(item.getItemCode()) && item.getQty() == 2L));
        verify(items).insert(org.mockito.ArgumentMatchers.argThat(
                (HomesteadItem item) -> "WOOD_RARE_PRIMER".equals(item.getItemCode()) && item.getQty() == 1L));
        HomesteadWeekly claimed = captorRow();
        assertEquals(1, claimed.getClaimed());
        @SuppressWarnings("unchecked")
        var receipt = (Map<String, Object>) out.get("weeklyClaim");
        assertEquals("WOOD", receipt.get("skill"));
        assertEquals(1080, receipt.get("xp"));
        assertEquals(2, receipt.get("crystal"));
        assertEquals("WOOD_RARE_PRIMER", receipt.get("item"), "P8 起周常带回本门稀有引子");
    }

    @Test
    void weeklyExperienceScalesWithTheSkillLevel() {
        HomesteadSkill wood = new HomesteadSkill();
        wood.setUserId(USER);
        wood.setSkillCode("WOOD");
        wood.setLevel(62);
        wood.setXp(0L);
        when(skills.selectList(any())).thenReturn(List.of(wood));
        long perAction = content.action("G2_WOOD_T6_MAIN").xp();
        assertEquals(114 * 8, perAction, "六阶定向采集按本阶倍率给经验");
        assertEquals(perAction, content.timedXpAt("WOOD", 62), "周常读取当前阶位的动作经验");
        long want = 60L * perAction * 3;

        var view = weeklyView(service.state(USER, 1L));
        @SuppressWarnings("unchecked")
        var rows = (List<Map<String, Object>>) view.get("rows");
        assertEquals(want, ((Number) row(rows, "WOOD").get("xp")).longValue(), "周常按当前等级的单件经验 × 目标次数 × 3");

        stubSeed("WOOD", 60, 60, 0);
        var out = service.claimWeekly(USER, 1L, "WOOD", null);
        @SuppressWarnings("unchecked")
        var receipt = (Map<String, Object>) out.get("weeklyClaim");
        assertEquals(want, ((Number) receipt.get("xp")).longValue(), "领取回执与页面同一口径");
    }

    @Test
    void serviceWeekliesAlsoUseTheSameHourlyPace() {
        HomesteadSkill enhance = new HomesteadSkill();
        enhance.setUserId(USER);
        enhance.setSkillCode("ENHANCE");
        enhance.setLevel(62);
        enhance.setXp(0L);
        when(skills.selectList(any())).thenReturn(List.of(enhance));
        long perUnit = content.serviceXpPerItem("ENHANCE", 6);

        var view = weeklyView(service.state(USER, 1L));
        @SuppressWarnings("unchecked")
        var rows = (List<Map<String, Object>>) view.get("rows");
        // 强化周常目标 20 手
        assertEquals(20L * perUnit * 3, ((Number) row(rows, "ENHANCE").get("xp")).longValue(),
                "服务门周常走同工同酬的单件经验");
    }

    @Test
    void unfinishedOrAlreadyClaimedWeeksAreRejected() {
        stubSeed("WOOD", 60, 10, 0);
        assertThrows(BizException.class, () -> service.claimWeekly(USER, 1L, "WOOD", null),
                "没完成目标不能领");

        HomesteadWeekly claimed = new HomesteadWeekly();
        claimed.setId(5L);
        claimed.setUserId(USER);
        claimed.setSkillCode("WOOD");
        claimed.setWeekKey(QuestBoard.weekKey(LocalDate.now()));
        claimed.setTarget(60);
        claimed.setProgress(60);
        claimed.setClaimed(1);
        when(weeks.selectList(any())).thenReturn(List.of(claimed));
        assertThrows(BizException.class, () -> service.claimWeekly(USER, 1L, "WOOD", null),
                "同一周同一门只能领一次");
    }

    @Test
    void aNewWeekDropsLastWeeksRowsAndRestartsAtZero() {
        HomesteadWeekly stale = new HomesteadWeekly();
        stale.setId(1L);
        stale.setUserId(USER);
        stale.setSkillCode("WOOD");
        stale.setWeekKey("2020-W01");
        stale.setTarget(60);
        stale.setProgress(60);
        stale.setClaimed(0);
        when(weeks.selectList(any())).thenReturn(List.of(stale));

        var view = weeklyView(service.state(USER, 1L));

        verify(weeks).delete(any());
        @SuppressWarnings("unchecked")
        var rows = (List<Map<String, Object>>) view.get("rows");
        assertEquals(0, row(rows, "WOOD").get("progress"), "上周进度不带进新的一周");
        assertEquals(QuestBoard.weekKey(LocalDate.now()), view.get("weekKey"));
    }

    @Test
    void allClaimsUseOneQuoteAndLeaveUnfinishedOrPreviouslyClaimedRowsAlone() {
        var wood = lifeSkill("WOOD", 100);
        var fishing = lifeSkill("FISHING", 50);
        var farm = lifeSkill("FARM", 75);
        var stone = lifeSkill("STONE", 76);
        when(skills.selectList(any())).thenReturn(List.of(wood, fishing, farm, stone));
        var done = weeklyItem(1, "FISHING", 60, 60, 0);
        var ready = weeklyItem(2, "FARM", 60, 60, 0);
        var unfinished = weeklyItem(3, "STONE", 60, 58, 0);
        var claimed = weeklyItem(4, "WOOD", 60, 60, 1);
        when(weeks.selectList(any())).thenReturn(List.of(done, ready, unfinished, claimed));
        @SuppressWarnings("unchecked")
        var rows = (List<Map<String, Object>>) weeklyView(service.state(USER, 1L)).get("rows");
        assertEquals(content.xpForNextLevel(50) / 4, row(rows, "FISHING").get("extraXp"));
        assertEquals(content.xpForNextLevel(75) / 8, row(rows, "FARM").get("extraXp"));
        assertEquals(content.xpForNextLevel(76) * 24L / 200, ((Number) row(rows, "STONE").get("extraXp")).longValue());
        var payout = (Map<?, ?>) service.claimWeekly(USER, 1L, "ALL", null).get("weeklyClaim");
        assertEquals(2, payout.get("count"));
        assertEquals(4, payout.get("crystal"));
        assertEquals((int) row(rows, "FISHING").get("xp") + (int) row(rows, "FARM").get("xp"), payout.get("xp"));
        assertEquals(50, fishing.getLevel());
        assertEquals(75, farm.getLevel());
        assertEquals(((Number) row(rows, "FISHING").get("xp")).longValue(), fishing.getXp());
        assertEquals(((Number) row(rows, "FARM").get("xp")).longValue(), farm.getXp());
        assertEquals(0, unfinished.getClaimed());
        assertEquals(1, claimed.getClaimed());
        assertEquals(1, done.getClaimed());
        assertEquals(1, ready.getClaimed());
        assertFalse(service.claimWeekly(USER, 1L, "ALL", null).containsKey("weeklyClaim"));
        verify(weeks, times(2)).updateById(any(HomesteadWeekly.class));
    }

    private HomesteadSkill lifeSkill(String code, int level) {
        var row = new HomesteadSkill();
        row.setUserId(USER);
        row.setSkillCode(code);
        row.setLevel(level);
        row.setXp(0L);
        return row;
    }

    private HomesteadWeekly weeklyItem(long id, String skill, int target, int progress, int claimed) {
        HomesteadWeekly row = new HomesteadWeekly();
        row.setId(id);
        row.setUserId(USER);
        row.setSkillCode(skill);
        row.setWeekKey(QuestBoard.weekKey(LocalDate.now()));
        row.setTarget(target);
        row.setProgress(progress);
        row.setClaimed(claimed);
        return row;
    }

    private void stubSeed(String skill, int target, int progress, int claimed) {
        when(weeks.selectList(any())).thenReturn(List.of(weeklyItem(4L, skill, target, progress, claimed)));
    }

    private HomesteadWeekly captorRow() {
        var captor = org.mockito.ArgumentCaptor.forClass(HomesteadWeekly.class);
        verify(weeks, atLeastOnce()).updateById(captor.capture());
        return captor.getAllValues().stream()
                .filter(row -> row.getId() != null && row.getId() == 4L)
                .findFirst().orElseThrow();
    }

    private static Map<String, Object> weeklyView(Map<String, Object> state) {
        assertNotNull(state.get("weekly"), "存档里应带周常视图");
        @SuppressWarnings("unchecked")
        var view = (Map<String, Object>) state.get("weekly");
        return view;
    }

    private static Map<String, Object> row(List<Map<String, Object>> rows, String skill) {
        return rows.stream().filter(one -> skill.equals(one.get("skill"))).findFirst().orElseThrow();
    }
}
