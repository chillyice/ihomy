package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.homestead.content.HomesteadContent;
import com.ihomy.mapper.HomesteadApprenticeMapper;
import com.ihomy.mapper.HomesteadBuffMapper;
import com.ihomy.mapper.HomesteadBuildingMapper;
import com.ihomy.mapper.HomesteadCarryMapper;
import com.ihomy.mapper.HomesteadEnhanceStatMapper;
import com.ihomy.mapper.HomesteadExpeditionMapper;
import com.ihomy.mapper.HomesteadGearMapper;
import com.ihomy.mapper.HomesteadItemMapper;
import com.ihomy.mapper.HomesteadLoadoutMapper;
import com.ihomy.mapper.HomesteadPlayerMapper;
import com.ihomy.mapper.HomesteadQuestExchangeMapper;
import com.ihomy.mapper.HomesteadQuestMetaMapper;
import com.ihomy.mapper.HomesteadQuestStateMapper;
import com.ihomy.mapper.HomesteadRareStatMapper;
import com.ihomy.mapper.HomesteadSkillMapper;
import com.ihomy.mapper.HomesteadToolMapper;
import com.ihomy.mapper.HomesteadWearMapper;
import com.ihomy.mapper.HomesteadWeeklyMapper;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 调试「初始化存档」:先清空本账号全部小院数据,再走首次访问建号同一条路径回全量存档。
 * 只走 mock 装配,不依赖 Spring 上下文。
 */
class HomesteadDevServiceTest {
    private static final long USER = 7L;
    private static final long FAMILY = 2L;

    private final HomesteadService homestead = mock(HomesteadService.class);
    private final HomesteadContent content = mock(HomesteadContent.class);
    private final HomesteadPlayerMapper players = mock(HomesteadPlayerMapper.class);
    private final HomesteadItemMapper items = mock(HomesteadItemMapper.class);
    private final HomesteadSkillMapper skills = mock(HomesteadSkillMapper.class);
    private final HomesteadToolMapper tools = mock(HomesteadToolMapper.class);
    private final HomesteadGearMapper gears = mock(HomesteadGearMapper.class);
    private final HomesteadWearMapper wear = mock(HomesteadWearMapper.class);
    private final HomesteadBuildingMapper buildings = mock(HomesteadBuildingMapper.class);
    private final HomesteadBuffMapper buffs = mock(HomesteadBuffMapper.class);
    private final HomesteadLoadoutMapper loadouts = mock(HomesteadLoadoutMapper.class);
    private final HomesteadExpeditionMapper trips = mock(HomesteadExpeditionMapper.class);
    private final HomesteadRareStatMapper rares = mock(HomesteadRareStatMapper.class);
    private final HomesteadEnhanceStatMapper enhances = mock(HomesteadEnhanceStatMapper.class);
    private final HomesteadCarryMapper carries = mock(HomesteadCarryMapper.class);
    private final HomesteadQuestStateMapper quests = mock(HomesteadQuestStateMapper.class);
    private final HomesteadQuestMetaMapper questMeta = mock(HomesteadQuestMetaMapper.class);
    private final HomesteadQuestExchangeMapper exchanges = mock(HomesteadQuestExchangeMapper.class);
    private final HomesteadApprenticeMapper apprentices = mock(HomesteadApprenticeMapper.class);
    private final HomesteadWeeklyMapper weekly = mock(HomesteadWeeklyMapper.class);
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final HomesteadDevService service = new HomesteadDevService(homestead, content,
            players, items, skills, tools, gears, wear, buildings, buffs, loadouts, trips, rares, enhances,
            carries, quests, questMeta, exchanges, apprentices, weekly, redis);

    @Test
    void resetIsHiddenWhenDevToolsAreOff() {
        assertThrows(BizException.class, () -> service.reset(USER, FAMILY));
        assertThrows(BizException.class, () -> service.setWallet(USER, FAMILY, null, null, null, true));
        assertThrows(BizException.class, () -> service.setWallet(USER, FAMILY, null, null, 100, false));
        verifyNoInteractions(homestead, players, items);
    }

    @Test
    void voyageToolsAreSeparateFromWalletEdits() {
        ReflectionTestUtils.setField(service, "enabled", true);
        for (int n : new int[]{-1, 0, 100001})
            assertThrows(BizException.class, () -> service.setWallet(USER, FAMILY, null, null, n, false));
        assertThrows(BizException.class, () -> service.setWallet(USER, FAMILY, null, null, 5, true));
        service.setWallet(USER, FAMILY, null, null, 100, false);
        service.setWallet(USER, FAMILY, null, null, null, true);
        verify(homestead).adjustDevVoyage(USER, FAMILY, 100);
        verify(homestead).adjustDevVoyage(USER, FAMILY, null);
        verifyNoInteractions(players, items);
    }

    @Test
    void resetWipesEveryPerUserTableThenRebuildsThroughFirstVisit() {
        ReflectionTestUtils.setField(service, "enabled", true);
        when(redis.keys("ihomy:homestead:op:" + USER + ":*")).thenReturn(Set.of("op-key"));
        when(redis.keys("ihomy:homestead:levelup:" + USER + ":*")).thenReturn(Set.of("level-key"));
        Map<String, Object> fresh = Map.of("coins", 0);
        when(homestead.state(USER, FAMILY)).thenReturn(fresh);

        assertEquals(fresh, service.reset(USER, FAMILY));

        // 先锁玩家行再删,重置与正常结算互斥
        verify(players).selectByUserForUpdate(USER);
        verify(wear).delete(any());
        verify(carries).delete(any());
        verify(gears).delete(any());
        verify(items).delete(any());
        verify(tools).delete(any());
        verify(skills).delete(any());
        verify(buildings).delete(any());
        verify(buffs).delete(any());
        verify(loadouts).delete(any());
        verify(trips).delete(any());
        verify(rares).delete(any());
        verify(enhances).delete(any());
        verify(quests).delete(any());
        verify(questMeta).delete(any());
        verify(exchanges).delete(any());
        verify(apprentices).delete(any());
        verify(players).delete(any());
        // 重建走与首次访问同一条路径,并清掉本账号的幂等标识与升级积分日限
        verify(homestead).state(USER, FAMILY);
        verify(redis).delete(Set.of("op-key", "level-key"));
    }
}
