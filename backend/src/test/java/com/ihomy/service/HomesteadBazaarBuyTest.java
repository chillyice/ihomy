package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.entity.HomesteadGear;
import com.ihomy.entity.HomesteadItem;
import com.ihomy.entity.HomesteadPlayer;
import com.ihomy.homestead.content.HomesteadContent;
import com.ihomy.homestead.core.HomesteadBazaar;
import com.ihomy.mapper.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.StringRedisTemplate;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * 大集买入:基础道具按份数扣铜入包、装备生成确定性实例、稀有每次 1 件、铜板不足或过期货品拒绝。
 */
class HomesteadBazaarBuyTest {
    private static final long USER = 7L;
    private static final long FAMILY = 1L;
    private final HomesteadContent content = new HomesteadContent();
    private final HomesteadPlayerMapper players = mock(HomesteadPlayerMapper.class);
    private final HomesteadItemMapper items = mock(HomesteadItemMapper.class);
    private final HomesteadGearMapper gears = mock(HomesteadGearMapper.class);
    private final HomesteadRareStatMapper rareStats = mock(HomesteadRareStatMapper.class);
    private final HomesteadService service;
    private final HomesteadPlayer player = new HomesteadPlayer();
    private final List<HomesteadItem> itemRows = new ArrayList<>();
    private final List<HomesteadGear> gearRows = new ArrayList<>();
    private final List<HomesteadBazaar.Offer> todayOffers = HomesteadBazaar.offers(LocalDate.now(), content);

    HomesteadBazaarBuyTest() {
        service = new HomesteadService(content, players, mock(HomesteadSkillMapper.class), items,
                mock(HomesteadToolMapper.class), gears, mock(HomesteadWearMapper.class),
                mock(HomesteadBuildingMapper.class), mock(HomesteadBuffMapper.class),
                mock(HomesteadLoadoutMapper.class), mock(HomesteadExpeditionMapper.class),
                rareStats, mock(HomesteadEnhanceStatMapper.class), mock(HomesteadCarryMapper.class),
                mock(HomesteadQuestStateMapper.class), mock(HomesteadQuestMetaMapper.class),
                mock(HomesteadQuestExchangeMapper.class), mock(HomesteadApprenticeMapper.class),
                mock(HomesteadWeeklyMapper.class), mock(StringRedisTemplate.class),
                mock(PointsService.class), new ObjectMapper());
    }

    @BeforeEach
    void setUp() {
        itemRows.clear();
        gearRows.clear();
        player.setUserId(USER);
        player.setLastSettleAt(LocalDateTime.now());
        player.setCoins(1_000_000L);
        when(players.selectByUserForUpdate(USER)).thenReturn(player);
        when(players.settlementRows(eq(USER), any())).thenAnswer(call -> new HomesteadPlayerMapper.SettlementRows(
                List.of(), itemRows, List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(),
                List.of(), List.of(), List.of()));
        when(items.selectList(any())).thenAnswer(call -> itemRows);
        when(gears.selectList(any())).thenAnswer(call -> gearRows);
    }

    @Test
    void buyingBasicGoodsAddsItemsAndChargesCoins() {
        HomesteadBazaar.Offer offer = offer(HomesteadBazaar.KIND_BASIC);

        Map<String, Object> state = service.buyBazaar(USER, FAMILY, offer.code(), 3, null);

        assertEquals(1_000_000L - offer.price() * 3, player.getCoins());
        ArgumentCaptor<HomesteadItem> captor = ArgumentCaptor.forClass(HomesteadItem.class);
        verify(items).insert(captor.capture());
        HomesteadItem row = captor.getValue();
        assertEquals(offer.itemCode(), row.getItemCode());
        assertEquals(3L, row.getQty());
        verify(players, atLeastOnce()).updateProgress(player);
        assertNotNull(state.get("bazaar"));
    }

    @Test
    void buyingRareGoodsIsLimitedToOneAtATime() {
        HomesteadBazaar.Offer offer = offer(HomesteadBazaar.KIND_RARE);
        long start = 100_000_000_000L;
        player.setCoins(start);
        BizException tooMany = assertThrows(BizException.class,
                () -> service.buyBazaar(USER, FAMILY, offer.code(), 2, null));
        assertTrue(tooMany.getMessage().contains("最多"));
        assertEquals(start, player.getCoins());
        verify(items, never()).insert(any(HomesteadItem.class));

        service.buyBazaar(USER, FAMILY, offer.code(), 1, null);
        assertEquals(start - offer.price(), player.getCoins());
        ArgumentCaptor<HomesteadItem> captor = ArgumentCaptor.forClass(HomesteadItem.class);
        verify(items).insert(captor.capture());
        assertEquals(offer.itemCode(), captor.getValue().getItemCode());
        assertEquals(1L, captor.getValue().getQty());
    }

    @Test
    void buyingGearInsertsDeterministicInstanceWithOfferedQuality() {
        HomesteadBazaar.Offer offer = offer(HomesteadBazaar.KIND_GEAR);
        // 每日装备轮换会改变报价，按当日价格准备余额，仍校验逐笔扣款。
        long start = Math.addExact(offer.price(), 100L);
        player.setCoins(start);

        service.buyBazaar(USER, FAMILY, offer.code(), 1, null);

        ArgumentCaptor<HomesteadGear> captor = ArgumentCaptor.forClass(HomesteadGear.class);
        verify(gears).insert(captor.capture());
        HomesteadGear row = captor.getValue();
        assertEquals(USER, row.getUserId());
        assertEquals(offer.itemCode(), row.getGearCode());
        assertEquals(offer.quality(), row.getQuality());
        assertEquals(0, row.getEnhance());
        assertEquals(0, row.getLocked());
        assertEquals(HomesteadBazaar.gearDrop(content, offer, USER, LocalDate.now()).affixes(), row.getAffixes());
        assertEquals(start - offer.price(), player.getCoins());
    }

    @Test
    void rejectsInsufficientCoinsAndStaleOffersWithoutCharging() {
        player.setCoins(0L);
        HomesteadBazaar.Offer offer = offer(HomesteadBazaar.KIND_BASIC);
        BizException poor = assertThrows(BizException.class,
                () -> service.buyBazaar(USER, FAMILY, offer.code(), 1, null));
        assertTrue(poor.getMessage().contains("铜板不够"));
        verify(items, never()).insert(any(HomesteadItem.class));
        verify(gears, never()).insert(any(HomesteadGear.class));

        player.setCoins(1_000_000L);
        BizException stale = assertThrows(BizException.class,
                () -> service.buyBazaar(USER, FAMILY, "BASIC:NO_SUCH_OFFER", 1, null));
        assertTrue(stale.getMessage().contains("换货"));
        assertEquals(1_000_000L, player.getCoins());
        verify(items, never()).insert(any(HomesteadItem.class));
        verify(gears, never()).insert(any(HomesteadGear.class));
    }

    private HomesteadBazaar.Offer offer(String kind) {
        return todayOffers.stream().filter(o -> kind.equals(o.kind())).findFirst().orElseThrow();
    }
}
