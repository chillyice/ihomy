package com.ihomy.service;

import com.ihomy.entity.HomesteadPlayer;
import com.ihomy.entity.HomesteadQuestMeta;
import com.ihomy.entity.HomesteadQuestState;
import com.ihomy.homestead.content.HomesteadContent;
import com.ihomy.homestead.content.QuestDef;
import com.ihomy.homestead.core.QuestBoard;
import com.ihomy.mapper.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.data.redis.core.StringRedisTemplate;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * 任务列表口径:每 8 小时补一条、满 20 条不再补、删除即空位、刷新成本按已刷次数翻倍。
 * 只走 mock 装配,不依赖 Spring 上下文。
 */
class HomesteadQuestFlowTest {
    private static final long USER = 9L;
    private final HomesteadContent content = new HomesteadContent();
    private final HomesteadPlayerMapper players = mock(HomesteadPlayerMapper.class);
    private final HomesteadQuestStateMapper questStates = mock(HomesteadQuestStateMapper.class);
    private final HomesteadService service = new HomesteadService(content, players,
            mock(HomesteadSkillMapper.class), mock(HomesteadItemMapper.class), mock(HomesteadToolMapper.class),
            mock(HomesteadGearMapper.class), mock(HomesteadWearMapper.class), mock(HomesteadBuildingMapper.class),
            mock(HomesteadBuffMapper.class), mock(HomesteadLoadoutMapper.class), mock(HomesteadExpeditionMapper.class),
            mock(HomesteadRareStatMapper.class), mock(HomesteadEnhanceStatMapper.class), mock(HomesteadCarryMapper.class),
            questStates, mock(HomesteadQuestMetaMapper.class), mock(HomesteadQuestExchangeMapper.class),
            mock(HomesteadApprenticeMapper.class), mock(HomesteadWeeklyMapper.class), mock(StringRedisTemplate.class),
            mock(PointsService.class), new ObjectMapper());
    private final HomesteadPlayer player = new HomesteadPlayer();
    private final List<HomesteadQuestState> rows = new ArrayList<>();
    private final List<HomesteadQuestMeta> meta = new ArrayList<>();

    @BeforeEach
    void setUp() {
        player.setUserId(USER);
        player.setLastSettleAt(LocalDateTime.now());
        player.setCoins(1_000_000L);
        when(players.selectByUserForUpdate(USER)).thenReturn(player);
        when(players.settlementRows(eq(USER), any())).thenAnswer(call ->
                new HomesteadPlayerMapper.SettlementRows(
                        List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(),
                        rows, meta, List.of(), List.of()));
    }

    private static long currentEpoch() {
        QuestDef.Board board = new HomesteadContent().questContent().board();
        LocalDateTime at = LocalDateTime.now(ZoneId.systemDefault());
        return QuestBoard.spawnEpochOf(at.toLocalDate(), at.getHour(), board);
    }

    private HomesteadQuestMeta metaRow(long lastSpawnEpoch) {
        HomesteadQuestMeta row = new HomesteadQuestMeta();
        row.setUserId(USER);
        row.setBlocks(0);
        row.setLastSpawnEpoch(lastSpawnEpoch);
        meta.add(row);
        return row;
    }

    private HomesteadQuestState idleRow(int slot, long spawnEpoch, int nonce) {
        HomesteadQuestState row = new HomesteadQuestState();
        row.setUserId(USER);
        row.setSlot(slot);
        row.setState(QuestDef.STATE_IDLE);
        row.setSpawnEpoch(spawnEpoch);
        row.setNonce(nonce);
        row.setBlocked(0);
        rows.add(row);
        return row;
    }

    @Test
    void huntQuestCreditsProfessionExperienceWithItsReceipt() {
        long epoch = currentEpoch();
        var quest = idleRow(0, epoch, 0);
        metaRow(epoch);
        quest.setState(QuestDef.STATE_ACTIVE);
        quest.setType(QuestDef.TYPE_HUNT);
        quest.setTargetCode("HUNT_1");
        quest.setActionCode("HUNT_RABBIT");
        quest.setQuestCode("DUEL_HUNT");
        quest.setRarity(QuestBoard.RARITY_COMMON);
        quest.setTarget(3);
        quest.setProgress(3);
        var state = service.claimQuest(USER, 1L, 0, null);
        var claim = (Map<?, ?>) state.get("questClaim");
        var awarded = (Map<?, ?>) claim.get("professionXp");
        assertEquals(7, awarded.size());
        assertTrue(((Number) awarded.get("MELEE")).longValue() > 0);
        var saved = new ObjectMapper().readTree(player.getProfessions());
        assertEquals(((Number) awarded.get("MELEE")).intValue(), saved.get("xp").get("MELEE").asInt());
        verify(questStates).delete(any());
    }

    @ParameterizedTest
    @CsvSource({"R,RARE,1", "E,EPIC,2"})
    void highDifficultyPracticePaysTaskCrystals(String band, String rarity, long crystals) {
        long epoch = currentEpoch();
        var quest = idleRow(0, epoch, 0);
        metaRow(epoch);
        quest.setQuestCode("Q_PRACTICE_" + band);
        quest.setType(QuestDef.TYPE_PRACTICE);
        quest.setRarity(rarity);
        quest.setState(QuestDef.STATE_ACTIVE);
        quest.setTarget(3);
        quest.setProgress(3);
        var state = service.claimQuest(USER, 1L, 0, null);
        var claim = (Map<?, ?>) state.get("questClaim");
        assertEquals(crystals, ((Map<?, ?>) claim.get("materials")).get(QuestDef.TASK_CRYSTAL));
    }

    @Test
    void upgradeChangesIntervalWithoutCatchingUpOldEpochsAndRetriesAreFree() {
        var meta = metaRow(currentEpoch());
        player.setTaskToken(120);
        var before = (Map<?,?>) service.upgradeQuest(USER, 1L, "SPAWN", 0, null).get("quest");
        assertEquals(6, before.get("spawnHours"));
        assertTrue(meta.getUpgrades().contains("SPAWN"));
        service.upgradeQuest(USER, 1L, "SPAWN", 0, null);
        assertEquals(104, player.getTaskToken());
        var upgraded = (Map<?,?>) service.upgradeQuest(USER, 1L, "SPAWN", 1, null).get("quest");
        assertEquals(4, upgraded.get("spawnHours"));
        assertEquals(72, player.getTaskToken());
        verify(questStates, never()).insert(any(HomesteadQuestState.class));
    }

    @Test
    void giftConsumesPointsOnceAndRollsFromPersistedSequence() {
        metaRow(currentEpoch());
        player.setQuestPoints(100);
        var state = service.openQuestGift(USER, 1L, 0, null);
        var claim = (Map<?,?>) state.get("questClaim");
        assertEquals("GIFT", claim.get("kind"));
        var actual = QuestBoard.gift(USER, 0, content.questContent().giftPool());
        assertEquals(actual.coins(), claim.get("coins"));
        assertEquals(Map.of(QuestDef.TASK_CRYSTAL, (long) actual.crystals(), actual.item(), 1L), claim.get("materials"));
        assertEquals(actual.tokens(), player.getTaskToken());
        assertEquals(50, player.getQuestPoints());
        service.openQuestGift(USER, 1L, 0, null);
        assertEquals(1L, player.getGiftSeq());
        assertEquals(50, player.getQuestPoints());
        assertEquals(actual.tokens(), player.getTaskToken());
    }

    @Test
    void firstVisitSpawnsExactlyOneTaskAndThenWaitsForTheNextRound() {
        metaRow(0);
        service.state(USER, 1L);
        verify(questStates, times(1)).insert(any(HomesteadQuestState.class));
    }

    @Test
    void missedRoundsCatchUpOneByOneUntilTheListIsFull() {
        metaRow(currentEpoch() - 2);
        service.state(USER, 1L);
        var inserted = org.mockito.ArgumentCaptor.forClass(HomesteadQuestState.class);
        verify(questStates, times(2)).insert(inserted.capture());
        var slots = inserted.getAllValues().stream().map(HomesteadQuestState::getSlot).sorted().toList();
        assertEquals(List.of(0, 1), slots, "两个错过的轮次各补一条,占最小空行");
    }

    @Test
    void fullListStopsSpawningEvenAfterSeveralRounds() {
        long epoch = currentEpoch();
        for (int slot = 0; slot < 20; slot++) {
            idleRow(slot, epoch - 4, 0);
        }
        metaRow(epoch - 4);
        service.state(USER, 1L);
        verify(questStates, never()).insert(any(HomesteadQuestState.class));
    }

    @Test
    void deletingAnIdleTaskFreesItsRow() {
        long epoch = currentEpoch();
        idleRow(3, epoch, 0);
        metaRow(epoch);
        service.deleteQuest(USER, 1L, 3, null);
        verify(questStates).delete(any());
    }

    @Test
    void refreshCostDoublesWithPreviousRefreshCount() {
        long epoch = currentEpoch();
        idleRow(0, epoch, 1);
        metaRow(epoch);
        long base = content.questContent().board().refreshCoins();
        service.refreshQuest(USER, 1L, 0, null);
        assertEquals(1_000_000L - base * 2, player.getCoins(), "第二次刷新按基础价 ×2 收费");
        assertEquals(2, rows.getFirst().getNonce(), "刷新次数累加后下一次更贵");
    }

    @Test
    void spawnedTasksAreAcceptedAutomatically() {
        long epoch = currentEpoch();
        idleRow(0, epoch, 0);
        metaRow(epoch);
        var state = service.state(USER, 1L);
        var quest = (Map<?, ?>) state.get("quest");
        var slot = (Map<?, ?>) ((List<?>) quest.get("slots")).getFirst();
        assertEquals(QuestDef.STATE_ACTIVE, slot.get("state"), "刷新出来的任务直接就是已接状态");
        assertNotNull(slot.get("quest"));
        verify(questStates, atLeastOnce()).update(any(), any());
    }

    @Test
    void acceptedTasksCanBeDeleted() {
        long epoch = currentEpoch();
        HomesteadQuestState row = idleRow(0, epoch, 0);
        row.setState(QuestDef.STATE_ACTIVE);
        metaRow(epoch);
        service.deleteQuest(USER, 1L, 0, null);
        verify(questStates).delete(any());
    }

    @Test
    void questViewPublishesTheAccumulatingListHeader() {
        long epoch = currentEpoch();
        idleRow(5, epoch, 0);
        idleRow(2, epoch - 1, 0);
        metaRow(epoch);
        var state = service.state(USER, 1L);
        var quest = (Map<?, ?>) state.get("quest");
        assertEquals(2, quest.get("count"));
        assertEquals(20, quest.get("maxTasks"));
        assertEquals(8, quest.get("spawnHours"));
        var slots = (List<?>) quest.get("slots");
        assertEquals(2, slots.size(), "空行不再是空卡,只列真实存在的任务");
        var first = (Map<?, ?>) slots.getFirst();
        assertEquals(2, ((Number) first.get("slot")).intValue(), "按生成轮次排序,先来先列");
    }
}
