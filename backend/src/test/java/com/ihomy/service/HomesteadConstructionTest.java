package com.ihomy.service;

import com.ihomy.entity.HomesteadBuilding;
import com.ihomy.entity.HomesteadItem;
import com.ihomy.entity.HomesteadPlayer;
import com.ihomy.entity.HomesteadSkill;
import com.ihomy.homestead.content.HomesteadContent;
import com.ihomy.homestead.core.HomesteadEngine;
import com.ihomy.mapper.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Drive the same locked-player service entry points as the controller, retaining the player's rows between calls. */
class HomesteadConstructionTest {
    private static final long USER = 42L;
    private static final long DAY = Duration.ofDays(1).toMillis();
    private final HomesteadContent content = new HomesteadContent();
    private final HomesteadPlayerMapper players = mock(HomesteadPlayerMapper.class);
    private final HomesteadBuildingMapper sites = mock(HomesteadBuildingMapper.class);
    private final HomesteadItemMapper items = mock(HomesteadItemMapper.class);
    private final HomesteadSkillMapper skills = mock(HomesteadSkillMapper.class);
    private final HomesteadService service = new HomesteadService(content, players, skills, items,
            mock(HomesteadToolMapper.class), mock(HomesteadGearMapper.class), mock(HomesteadWearMapper.class), sites,
            mock(HomesteadBuffMapper.class), mock(HomesteadLoadoutMapper.class), mock(HomesteadExpeditionMapper.class),
            mock(HomesteadRareStatMapper.class), mock(HomesteadEnhanceStatMapper.class), mock(HomesteadCarryMapper.class),
            mock(HomesteadQuestStateMapper.class), mock(HomesteadQuestMetaMapper.class), mock(HomesteadQuestExchangeMapper.class),
            mock(StringRedisTemplate.class), mock(PointsService.class), new ObjectMapper());
    private final HomesteadPlayer player = new HomesteadPlayer();
    private final HomesteadBuilding site = new HomesteadBuilding();

    @BeforeEach
    void loadPlayer() {
        player.setUserId(USER);
        player.setLastSettleAt(LocalDateTime.now());
        player.setCoins(2000000L);
        site.setUserId(USER);
        site.setBuildingCode("LUMBER_YARD");
        site.setLevel(9);
        when(players.selectByUserForUpdate(USER)).thenReturn(player);
        when(sites.selectList(any())).thenReturn(List.of(site));
    }

    @Test
    void stockedPlayerPaysOnceAndOnlyReceivesTheNewLevelAtCompletion() {
        var materials = content.building("LUMBER_YARD").nextStep(9).materials().stream().map(material -> {
            var row = new HomesteadItem();
            row.setItemCode(material.item());
            row.setQty(material.qty() + 1);
            return row;
        }).toList();
        when(items.selectList(any())).thenReturn(materials);
        service.upgradeBuilding(USER, 1L, "LUMBER_YARD", 9, null);
        long started = player.getLastSettleAt().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        assertEquals(started + 10 * DAY, site.getConstructionAt());
        assertEquals(started + 31 * DAY, site.getFinishAt());
        assertEquals(9, site.getLevel());
        assertEquals(596640L, player.getCoins());
        assertTrue(materials.stream().allMatch(row -> row.getQty() == 1L));
        site.setConstructionAt(started - 1);
        service.upgradeBuilding(USER, 1L, "LUMBER_YARD", 9, null);
        assertEquals(9, site.getLevel());
        site.setFinishAt(started);
        service.upgradeBuilding(USER, 1L, "LUMBER_YARD", 9, null);
        service.state(USER, 1L);
        assertEquals(10, site.getLevel());
        assertEquals(0L, site.getFinishAt());
        assertEquals(596640L, player.getCoins());
        assertTrue(materials.stream().allMatch(row -> row.getQty() == 1L));
    }

    @Test
    void offlineProductionUsesEachCompletedLevelForItsOwnInterval() {
        long finish = Instant.now().minusSeconds(1800).toEpochMilli();
        long start = finish - 1800000;
        site.setLevel(0);
        site.setConstructionAt(start - DAY);
        site.setFinishAt(finish);
        var wood = new HomesteadSkill();
        wood.setSkillCode("WOOD");
        wood.setLevel(150);
        wood.setXp(0L);
        when(skills.selectList(any())).thenReturn(List.of(wood));
        player.setActionCode("PICK_TWIG");
        player.setLastSettleAt(LocalDateTime.ofInstant(Instant.ofEpochMilli(start), ZoneId.systemDefault()));
        var result = service.state(USER, 1L);
        long end = player.getLastSettleAt().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        long before = HomesteadEngine.msPerItem(3000, 150, 0, 1, false);
        long after = HomesteadEngine.msPerItem(3000, 150, 250, 1, false);
        long carriedProgress = (finish - start) % before * after / before;
        long expected = (finish - start) / before + (carriedProgress + end - finish) / after;
        assertEquals(expected, player.getTotalActions());
        assertEquals(expected, ((Map<?, ?>)result.get("offline")).get("completions"));
        assertEquals(1, site.getLevel());
    }

    @Test
    void aNewGranaryDoesNotRestoreTimeAlreadyLostBeforeItFinished() {
        long finish = Instant.now().minusSeconds(1800).toEpochMilli();
        site.setBuildingCode("GRANARY");
        site.setLevel(0);
        site.setConstructionAt(finish - DAY);
        site.setFinishAt(finish);
        var wood = new HomesteadSkill();
        wood.setSkillCode("WOOD");
        wood.setLevel(150);
        wood.setXp(0L);
        when(skills.selectList(any())).thenReturn(List.of(wood));
        player.setActionCode("GODWOOD_RITE");
        player.setLastSettleAt(LocalDateTime.ofInstant(Instant.ofEpochMilli(finish - 5 * DAY), ZoneId.systemDefault()));
        var result = service.state(USER, 1L);
        long end = player.getLastSettleAt().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        var summary = (Map<?, ?>) result.get("offline");
        assertEquals(DAY + end - finish, summary.get("elapsedMs"));
        assertEquals(true, summary.get("capped"));
        assertEquals(26, ((Map<?, ?>) result.get("bonus")).get("capHours"));
    }
}
