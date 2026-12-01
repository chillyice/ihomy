package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.entity.HomesteadPlayer;
import com.ihomy.homestead.HomesteadConst;
import com.ihomy.homestead.content.HomesteadContent;
import com.ihomy.mapper.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * 技能动作队列:开工按次数收尾、加入队列守格数、铜板扩容、材料断掉时换下一件。
 * 只走 mock 装配,不依赖 Spring 上下文;时间用回拨 lastSettleAt 模拟离线。
 */
class HomesteadServiceQueueTest {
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

    @BeforeEach
    void loadPlayer() {
        player.setUserId(USER);
        player.setLastSettleAt(LocalDateTime.now());
        player.setCoins(2000000L);
        when(players.selectByUserForUpdate(USER)).thenReturn(player);
        when(players.settlementRows(eq(USER), any())).thenAnswer(call -> new HomesteadPlayerMapper.SettlementRows(
                skills.selectList(null), items.selectList(null), tools.selectList(null), wear.selectList(null),
                List.of(), List.of(), outfits.selectList(null), List.of(), List.of(),
                List.of(), List.of(), rareStats.selectList(null)));
    }

    @Test
    void startingWithTimesRunsThatManyThenFreesTheWorkSlot() {
        service.startAction(USER, 1L, "PICK_TWIG", 3, null);
        assertEquals("PICK_TWIG", player.getActionCode());
        assertEquals(1, queue().size());
        assertEquals(3, queue().get(0).times(), "输入框的次数要落在队头");

        // 3 秒一件,10 秒窗口只该做满 3 件就收
        rewind(10_000);
        service.state(USER, 1L);
        assertNull(player.getActionCode(), "做满次数后工作位空出来");
        assertNull(player.getActionQueue(), "队列空了要写 NULL");
    }

    @Test
    void enqueueRespectsSlotsAndExpandingCosts() {
        service.startAction(USER, 1L, "PICK_TWIG", 0, null);
        assertEquals(2, player.getQueueSlots(), "默认 2 格:正在做一件 + 还能排下一件");
        // 有活在干时直接能把下一件排进去
        service.enqueueAction(USER, 1L, "COOK_RICE", 5, null);
        assertEquals(2, queue().size());
        assertEquals(5, queue().get(1).times());

        var full = assertThrows(BizException.class,
                () -> service.enqueueAction(USER, 1L, "PICK_TWIG", 5, null));
        assertEquals("队列已经排满,先收工或扩容队列", full.getMessage());

        service.expandQueue(USER, 1L, null);
        assertEquals(3, player.getQueueSlots());
        assertEquals(2_000_000L - 12_000L, player.getCoins(), "2 → 3 按当前 2 格计价");

        service.enqueueAction(USER, 1L, "PICK_TWIG", 1, null);
        assertEquals(3, queue().size());
        assertEquals(1, queue().get(2).times());

        service.expandQueue(USER, 1L, null);
        service.expandQueue(USER, 1L, null);
        assertEquals(HomesteadConst.QUEUE_SLOTS_MAX, player.getQueueSlots());
        assertEquals(2_000_000L - 372_000L, player.getCoins());
        var capped = assertThrows(BizException.class, () -> service.expandQueue(USER, 1L, null));
        assertEquals("队列已经扩到最大了", capped.getMessage());
    }

    /** 读档 SQL 必须带队列两列:漏了的话每次 load 都当空队列 + 1 格,加入队列与扩容全被打回默认档。 */
    @Test
    void loadQueryProjectsQueueColumns() throws Exception {
        try (var in = getClass().getResourceAsStream("/mapper/HomesteadPlayerMapper.xml")) {
            assertNotNull(in);
            String xml = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            assertTrue(xml.contains("`queue_slots` AS `queueSlots`"), "progressColumns 要带 queue_slots");
            assertTrue(xml.contains("`action_queue` AS `actionQueue`"), "progressColumns 要带 action_queue");
        }
    }

    @Test
    void aMaterialStopHandsOffToTheNextJobInTheSameWindow() {
        service.startAction(USER, 1L, "PICK_TWIG", 1, null);
        service.expandQueue(USER, 1L, null);
        service.expandQueue(USER, 1L, null);
        // 没有豆粉:中间这件一做就材料不够,应当让给后面那件,而不是占着队头
        service.enqueueAction(USER, 1L, "COOK_RICE", 5, null);
        service.enqueueAction(USER, 1L, "PICK_TWIG", 1, null);
        assertEquals(3, queue().size());

        rewind(10_000);
        service.state(USER, 1L);
        assertNull(player.getActionCode(), "三件都在这一次结算里走完,余时逐件交接");
        assertNull(player.getActionQueue());
    }

    @Test
    void theOnlyJobKeepsWaitingForMaterials() {
        service.startAction(USER, 1L, "COOK_RICE", 5, null);
        rewind(10_000);
        service.state(USER, 1L);
        assertEquals("COOK_RICE", player.getActionCode(), "队列只剩这一件时保持选中,补上材料接着做");
        assertEquals(1, queue().size());
    }

    private List<HomesteadService.QueueJob> queue() {
        String json = player.getActionQueue();
        if (json == null || json.isBlank()) return List.of();
        return List.of(new ObjectMapper().readValue(json, HomesteadService.QueueJob[].class));
    }

    /** 把上次结算时刻往前推,模拟已经过去了 ms 毫秒 */
    private void rewind(long ms) {
        player.setLastSettleAt(LocalDateTime.now().minusNanos(ms * 1_000_000L));
    }
}
