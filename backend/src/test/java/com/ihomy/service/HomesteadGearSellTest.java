package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.entity.HomesteadGear;
import com.ihomy.entity.HomesteadPlayer;
import com.ihomy.entity.HomesteadRareStat;
import com.ihomy.entity.HomesteadWear;
import com.ihomy.homestead.content.HomesteadContent;
import com.ihomy.mapper.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.data.redis.core.StringRedisTemplate;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * 装备卖出:阶层 × 品质 × 强化折铜板、实例物理删除;锁定或穿在身上不能卖。
 * 只走 mock 装配,不依赖 Spring 上下文。
 */
class HomesteadGearSellTest {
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
    private final HomesteadService service = new HomesteadService(content, players, skills, items,
            tools, gears, wear, mock(HomesteadBuildingMapper.class),
            mock(HomesteadBuffMapper.class), outfits, mock(HomesteadExpeditionMapper.class),
            rareStats, mock(HomesteadEnhanceStatMapper.class), mock(HomesteadCarryMapper.class),
            mock(HomesteadQuestStateMapper.class), mock(HomesteadQuestMetaMapper.class), mock(HomesteadQuestExchangeMapper.class),
            mock(HomesteadApprenticeMapper.class), mock(HomesteadWeeklyMapper.class), mock(StringRedisTemplate.class),
            mock(PointsService.class), new ObjectMapper());
    private final HomesteadPlayer player = new HomesteadPlayer();

    @BeforeEach
    void loadPlayer() {
        player.setUserId(USER);
        player.setLastSettleAt(LocalDateTime.now());
        player.setCoins(1_000L);
        when(players.selectByUserForUpdate(USER)).thenReturn(player);
        when(players.settlementRows(eq(USER), any())).thenAnswer(call -> new HomesteadPlayerMapper.SettlementRows(
                skills.selectList(null), items.selectList(null), tools.selectList(null), wear.selectList(null),
                List.of(), List.of(), outfits.selectList(null), List.of(), List.of(),
                List.of(), List.of(), rareStats.selectList(null)));
    }

    @Test
    void sellingPaysTierPriceAndDeletesTheInstance() {
        HomesteadGear row = gear(11L, "STRAW_HAT", "COMMON", 0);
        when(gears.selectList(any())).thenReturn(List.of(row));

        Map<String, Object> state = service.sellGear(USER, 1L, 11L, "op-1");

        assertEquals(1_158L, player.getCoins(), "一阶普通 +0 卖 158 铜板");
        verify(gears).deleteById(11L);
        assertTrue(((List<?>) state.get("gear")).isEmpty(), "卖掉的实例不再出现在快照里");
    }

    @Test
    void qualityAndEnhanceChangeThePrice() {
        HomesteadGear row = gear(12L, "STRAW_HAT", "LEGENDARY", 10);
        when(gears.selectList(any())).thenReturn(List.of(row));

        service.sellGear(USER, 1L, 12L, null);

        // 新装备 +10:158 × 1.7 × 1.87 向下取整为 502。
        assertEquals(1_502L, player.getCoins());
    }

    @Test
    void lockedOrWornGearCannotBeSold() {
        HomesteadGear locked = gear(13L, "STRAW_HAT", "COMMON", 0);
        locked.setLocked(1);
        when(gears.selectList(any())).thenReturn(List.of(locked));
        BizException lockError = assertThrows(BizException.class, () -> service.sellGear(USER, 1L, 13L, null));
        assertTrue(lockError.getMessage().contains("解锁"));

        HomesteadGear worn = gear(14L, "STRAW_HAT", "COMMON", 0);
        HomesteadWear slot = new HomesteadWear();
        slot.setUserId(USER);
        slot.setSlotCode("HEAD");
        slot.setGearId(14L);
        when(gears.selectList(any())).thenReturn(List.of(worn));
        when(wear.selectList(any())).thenReturn(List.of(slot));
        BizException wornError = assertThrows(BizException.class, () -> service.sellGear(USER, 1L, 14L, null));
        assertTrue(wornError.getMessage().contains("脱下来"));
        verify(gears, never()).deleteById(anyLong());
        assertEquals(1_000L, player.getCoins());
    }

    @ParameterizedTest
    @CsvSource({"0, 502", "10, 1074"})
    void stateExposesTheSamePriceThatSellingPays(int legacyEnhance, long expectedPrice) {
        var hat = gear(15L, "STRAW_HAT", "LEGENDARY", 10);
        hat.setLegacyEnhance(legacyEnhance);
        when(gears.selectList(any())).thenReturn(List.of(hat));

        Map<String, Object> view = ((List<Map<String, Object>>) service.state(USER, 1L).get("gear")).getFirst();
        assertEquals(expectedPrice, view.get("sellPrice"));

        service.sellGear(USER, 1L, 15L, null);
        assertEquals(view.get("sellPrice"), player.getCoins() - 1_000L, "预览价与成交价同一口径");
    }

    @Test
    @SuppressWarnings("unchecked")
    void gearSaleShowsAndSettlesItsFractionWithoutSpendingItInPreview() {
        var credit = new HomesteadRareStat();
        credit.setUserId(USER);
        credit.setItemCode("SELL_CARRY_BP");
        credit.setSince(4_730L);
        when(rareStats.selectList(any())).thenReturn(List.of(credit));
        when(gears.selectList(any())).thenReturn(List.of(gear(15L, "STRAW_HAT", "COMMON", 0)));
        var view = ((List<Map<String, Object>>) service.state(USER, 1L).get("gear")).getFirst();
        assertEquals(158L, view.get("sellPrice"));
        assertEquals(4_730L, view.get("sellRollBp"));
        assertEquals(4_730L, credit.getSince());

        var sale = service.sellGear(USER, 1L, 15L, null);
        long amount = player.getCoins() - 1_000L;
        assertTrue(amount == 158 || amount == 159);
        assertEquals(amount, sale.get("saleCoins"));
        assertFalse(sale.containsKey("workCoins"));
        assertEquals(amount - 158, sale.getOrDefault("saleExtra", 0L));
        assertEquals(0L, credit.getSince());
        verify(rareStats).updateById(credit);
    }

    private static HomesteadGear gear(Long id, String code, String quality, int enhance) {
        HomesteadGear row = new HomesteadGear();
        row.setId(id);
        row.setUserId(USER);
        row.setGearCode(code);
        row.setQuality(quality);
        row.setAffixes("");
        row.setEnhance(enhance);
        row.setWear(0);
        row.setWornLevel(0);
        row.setLocked(0);
        row.setRerollSeq(0);
        row.setRefine("");
        return row;
    }
}
