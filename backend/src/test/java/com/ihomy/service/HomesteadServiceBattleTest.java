package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.entity.HomesteadPlayer;
import com.ihomy.homestead.content.HomesteadContent;
import com.ihomy.homestead.core.HomesteadCombatBook;
import com.ihomy.mapper.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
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
            redis, mock(PointsService.class), new ObjectMapper());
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
    void workBattleLeavesAReplayLogWithBothManaPools() {
        service.startAction(USER, 1L, "HUNT_RABBIT", null);
        rewind(60000);
        var state = service.state(USER, 1L);

        var battle = (Map<?, ?>) state.get("battle");
        assertNotNull(battle, "打完一场应当留下回放日志");
        assertEquals("WORK", battle.get("kind"));
        assertEquals("HUNT", battle.get("school"));
        assertEquals("HUNT_RABBIT", battle.get("monster"));
        var waves = (List<?>) battle.get("waves");
        assertEquals(1, waves.size(), "挂机一场一波");
        var wave = (Map<?, ?>) waves.get(0);
        assertEquals("HUNT_RABBIT", wave.get("code"));
        assertTrue(((Number) wave.get("hpMax")).longValue() > 0);
        assertTrue(((Number) wave.get("mpMax")).longValue() > 0, "玩家有蓝条");
        assertTrue(((Number) wave.get("empMax")).longValue() > 0, "怪物也有蓝条");
        var events = (List<?>) wave.get("events");
        assertFalse(events.isEmpty(), "回放要有逐回合事件");
        assertEquals(7, ((List<?>) events.getLast()).get(2), "最后一件事是收尾");
        assertNotNull(player.getBattleLog(), "日志随存档落库");
    }

    @Test
    void castingBuildsProficiencyAndLevelsTheSkillUp() {
        service.startAction(USER, 1L, "HUNT_RABBIT", null);
        rewind(30 * 60000L);
        service.state(USER, 1L);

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
        service.startAction(USER, 1L, "HUNT_RABBIT", null);
        rewind(60000);
        var battle = (Map<?, ?>) service.state(USER, 1L).get("battle");
        assertNotNull(battle);

        service.stop(USER, 1L, null);
        var kept = service.ackBattle(USER, 1L, "another-one");
        assertNotNull(kept.get("battle"), "别的 id 不能清掉日志");

        var cleared = service.ackBattle(USER, 1L, String.valueOf(battle.get("id")));
        assertNull(cleared.get("battle"));
        assertNull(player.getBattleLog());
    }

    @Test
    void skillBarOrderIsSavedAndValidated() {
        var state = service.saveCombatSlots(USER, 1L, "HUNT", List.of("COMMON_STRIKE", "HUNT_AIM"), null);
        var combat = (Map<?, ?>) state.get("combatSkills");
        assertEquals(5, combat.get("maxSlots"));
        var hunt = (Map<?, ?>) ((List<?>) combat.get("schools")).get(0);
        assertEquals("HUNT", hunt.get("school"));
        assertEquals(List.of("COMMON_STRIKE", "HUNT_AIM"), hunt.get("order"));
        assertEquals(1, hunt.get("level"), "生活技能等级决定解锁门槛");

        assertThrows(BizException.class,
                () -> service.saveCombatSlots(USER, 1L, "HUNT", List.of("HUNT_PIERCE"), null), "未解锁不能放");
        assertThrows(BizException.class,
                () -> service.saveCombatSlots(USER, 1L, "HUNT", List.of("WARD_BASH"), null), "别的流派不能放");
        assertThrows(BizException.class,
                () -> service.saveCombatSlots(USER, 1L, "HUNT", List.of("HUNT_AIM", "HUNT_AIM"), null), "不能重复");
        assertThrows(BizException.class,
                () -> service.saveCombatSlots(USER, 1L, "HUNT",
                        List.of("COMMON_STRIKE", "HUNT_AIM", "COMMON_GALE", "COMMON_FURY", "COMMON_BULWARK", "COMMON_HEAL"),
                        null), "最多 5 个");
        assertThrows(BizException.class,
                () -> service.saveCombatSlots(USER, 1L, "RANCH", List.of(), null), "没有这个流派");
    }

    /** 把结算锚点往前推,模拟已经过去的毫秒 */
    private void rewind(long ms) {
        player.setLastSettleAt(LocalDateTime.now().minusSeconds(ms / 1000));
    }
}
