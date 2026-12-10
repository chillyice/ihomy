package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.entity.HomesteadGear;
import com.ihomy.entity.HomesteadItem;
import com.ihomy.entity.HomesteadPlayer;
import com.ihomy.homestead.content.EquipmentDef;
import com.ihomy.homestead.content.HomesteadContent;
import com.ihomy.homestead.core.HomesteadTier;
import com.ihomy.mapper.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * 宝石镶嵌:槽位按蓝本档位推导、低阶槽拒绝高阶宝石、镶/取与背包守恒、
 * 装备离手(卖出)时宝石退回背包。只走 mock 装配,不依赖 Spring 上下文。
 */
class HomesteadGemTest {
    private static final long USER = 9L;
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
    private final List<HomesteadItem> bag = new ArrayList<>();

    @BeforeEach
    void loadPlayer() {
        player.setUserId(USER);
        player.setLastSettleAt(LocalDateTime.now());
        player.setCoins(1_000L);
        when(players.selectByUserForUpdate(USER)).thenReturn(player);
        when(items.selectList(null)).thenReturn(bag);
        when(players.settlementRows(eq(USER), any())).thenAnswer(call -> new HomesteadPlayerMapper.SettlementRows(
                skills.selectList(null), items.selectList(null), tools.selectList(null), wear.selectList(null),
                List.of(), List.of(), outfits.selectList(null), List.of(), List.of(),
                List.of(), List.of(), rareStats.selectList(null)));
    }

    @Test
    void socketMovesTheGemFromBagIntoTheSlot() {
        HomesteadGear row = gear(21L, tierGear(4));
        when(gears.selectList(any())).thenReturn(List.of(row));
        HomesteadItem gem = item("GEM_XP_T1", 2L);

        service.socketGem(USER, 1L, 21L, "GEM_XP_T1", 0, "op-1");

        assertEquals("GEM_XP_T1", row.getGems(), "槽位记宝石 code,空位留空");
        assertEquals(1L, gem.getQty(), "镶一颗背包 −1");
        verify(gears).updateById(row);
        verify(items).updateById(gem);
    }

    @Test
    void lowTierSlotRejectsAHighTierGem() {
        // T4 只有 1 个槽、单槽上限 1 阶(§3.7)
        HomesteadGear row = gear(22L, tierGear(4));
        when(gears.selectList(any())).thenReturn(List.of(row));
        item("GEM_ATK_T2", 1L);

        BizException error = assertThrows(BizException.class,
                () -> service.socketGem(USER, 1L, 22L, "GEM_ATK_T2", 0, null));

        assertTrue(error.getMessage().contains("镶不了"));
        assertEquals("", row.getGems() == null ? "" : row.getGems());
        verify(gears, never()).updateById(any(HomesteadGear.class));
    }

    @Test
    void gearBelowT4HasNoSlot() {
        HomesteadGear row = gear(23L, tierGear(3));
        when(gears.selectList(any())).thenReturn(List.of(row));
        item("GEM_XP_T1", 1L);

        BizException error = assertThrows(BizException.class,
                () -> service.socketGem(USER, 1L, 23L, "GEM_XP_T1", 0, null));

        assertTrue(error.getMessage().contains("宝石槽"));
        verify(gears, never()).updateById(any(HomesteadGear.class));
    }

    @Test
    void removePutsTheGemBackAndClearsThatSlot() {
        HomesteadGear row = gear(24L, tierGear(6));
        row.setGems("GEM_XP_T1,");
        when(gears.selectList(any())).thenReturn(List.of(row));
        HomesteadItem gem = item("GEM_XP_T1", 0L);

        service.removeGem(USER, 1L, 24L, 0, "op-2");

        assertEquals(",", row.getGems(), "取下后该槽留空、位置不变");
        assertEquals(1L, gem.getQty(), "取下退回背包");
        verify(items).updateById(gem);
    }

    @Test
    void sellingGearReturnsItsGemsToTheBag() {
        HomesteadGear row = gear(25L, tierGear(5));
        row.setGems("GEM_SPEED_T1,GEM_WEALTH_T1");
        when(gears.selectList(any())).thenReturn(List.of(row));
        HomesteadItem speed = item("GEM_SPEED_T1", 0L);
        HomesteadItem wealth = item("GEM_WEALTH_T1", 1L);

        service.sellGear(USER, 1L, 25L, null);

        assertEquals(1L, speed.getQty(), "卖掉的装备上的宝石退回背包");
        assertEquals(2L, wealth.getQty());
        verify(gears).deleteById(25L);
    }

    private String tierGear(int tier) {
        int level = HomesteadTier.LEVELS.get(tier - 1);
        return content.equipment().stream()
                .filter(def -> def.requireLevel() == level)
                .map(EquipmentDef::code)
                .filter(code -> HomesteadTier.of(level) == tier)
                .findFirst().orElseThrow();
    }

    private HomesteadItem item(String code, long qty) {
        HomesteadItem row = new HomesteadItem();
        row.setUserId(USER);
        row.setItemCode(code);
        row.setQty(qty);
        bag.add(row);
        return row;
    }

    private static HomesteadGear gear(Long id, String code) {
        HomesteadGear row = new HomesteadGear();
        row.setId(id);
        row.setUserId(USER);
        row.setGearCode(code);
        row.setQuality("COMMON");
        row.setAffixes("");
        row.setEnhance(0);
        row.setWear(0);
        row.setWornLevel(0);
        row.setLocked(0);
        row.setRerollSeq(0);
        row.setRefine("");
        row.setGems("");
        return row;
    }
}
