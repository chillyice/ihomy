package com.ihomy.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import com.ihomy.entity.HomesteadBuilding;
import com.ihomy.entity.HomesteadGear;
import com.ihomy.entity.HomesteadWear;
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
    private final HomesteadToolMapper tools = mock(HomesteadToolMapper.class);
    private final HomesteadGearMapper gears = mock(HomesteadGearMapper.class);
    private final HomesteadWearMapper wear = mock(HomesteadWearMapper.class);
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final HomesteadService service = new HomesteadService(content, players, skills, items,
            tools, gears, wear, sites,
            mock(HomesteadBuffMapper.class), mock(HomesteadLoadoutMapper.class), mock(HomesteadExpeditionMapper.class),
            mock(HomesteadRareStatMapper.class), mock(HomesteadEnhanceStatMapper.class), mock(HomesteadCarryMapper.class),
            mock(HomesteadQuestStateMapper.class), mock(HomesteadQuestMetaMapper.class), mock(HomesteadQuestExchangeMapper.class),
            redis, mock(PointsService.class), new ObjectMapper());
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
        service.upgradeBuilding(USER, 1L, "LUMBER_YARD", 9, false, null);
        long started = player.getLastSettleAt().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        assertEquals(started + 10 * DAY, site.getConstructionAt());
        assertEquals(started + 31 * DAY, site.getFinishAt());
        assertEquals(9, site.getLevel());
        assertEquals(596640L, player.getCoins());
        assertTrue(materials.stream().allMatch(row -> row.getQty() == 1L));
        site.setConstructionAt(started - 1);
        service.upgradeBuilding(USER, 1L, "LUMBER_YARD", 9, false, null);
        assertEquals(9, site.getLevel());
        site.setFinishAt(started);
        service.upgradeBuilding(USER, 1L, "LUMBER_YARD", 9, false, null);
        service.state(USER, 1L);
        assertEquals(10, site.getLevel());
        assertEquals(0L, site.getFinishAt());
        assertEquals(596640L, player.getCoins());
        assertTrue(materials.stream().allMatch(row -> row.getQty() == 1L));
    }

    @Test
    void switchingWeaponsChangesTheActiveMatchupAndRestartContinuesTheBattleSequence() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), HomesteadWear.class);
        var slot = new HomesteadWear();
        slot.setUserId(USER);
        slot.setSlotCode("WEAPON");
        when(wear.selectList(any())).thenReturn(List.of(slot));
        var bow = new HomesteadGear();
        bow.setId(73L);
        bow.setGearCode("APPRENTICE_BOW");
        bow.setQuality("COMMON");
        when(gears.selectList(any())).thenReturn(List.of(bow));
        player.setTotalBattles(15L);
        var bare = service.startAction(USER, 1L, "HUNT_RABBIT", null);
        assertEquals("UNARMED", bare.get("attackType"));
        assertEquals(15L, player.getActionSeq());
        var armed = service.wear(USER, 1L, "WEAPON", bow.getId(), null);
        assertEquals("BOW", armed.get("attackType"));
        assertEquals(com.ihomy.homestead.core.HomesteadDuel.matchup(content.action("HUNT_RABBIT").battle(),
                com.ihomy.homestead.content.AttackType.BOW), armed.get("combat"));
        service.stop(USER, 1L, null);
        service.startAction(USER, 1L, "HUNT_RABBIT", null);
        assertEquals(15L, player.getActionSeq());
    }

    private void stock(List<com.ihomy.homestead.content.ActionDef.ItemAmount> cost) {
        var rows = cost.stream().map(amount -> {
            HomesteadItem row = new HomesteadItem();
            row.setItemCode(amount.item());
            row.setQty(amount.qty() + 1);
            return row;
        }).toList();
        when(items.selectList(any())).thenReturn(rows);
    }

    private HomesteadService.Project currentProject() {
        return new ObjectMapper().readValue(player.getWorkshopProjects(), HomesteadService.Project[].class)[0];
    }

    private void finish(HomesteadService.Project work) {
        player.setWorkshopProjects(new ObjectMapper().writeValueAsString(List.of(
                new HomesteadService.Project(work.kind(), work.target(), work.tier(), 1L, 2L))));
        service.state(USER, 1L);
        service.state(USER, 1L);
        assertNull(player.getWorkshopProjects());
    }

    @Test
    void bargainCreditsATieredVoucherAndConstructionSpendsItOnlyWhenSelected() {
        var stock = new java.util.ArrayList<HomesteadItem>();
        var wood = new HomesteadItem();
        wood.setItemCode("PINE_TWIG");
        wood.setQty(200L);
        stock.add(wood);
        when(items.selectList(any())).thenReturn(stock);
        doAnswer(call -> { stock.add(call.getArgument(0)); return 1; }).when(items).insert(any(HomesteadItem.class));
        var values = mock(org.springframework.data.redis.core.ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        when(values.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(true, false);
        var cached = new java.util.concurrent.atomic.AtomicReference<String>();
        doAnswer(call -> { cached.set(call.getArgument(1)); return null; }).when(values).set(anyString(), anyString(), any(Duration.class));
        when(values.get(anyString())).thenAnswer(call -> cached.get());
        var sold = service.sell(USER, 1L, wood.getItemCode(), 200, "BARGAIN", "voucher-test");
        long paid = player.getCoins();
        var replay = service.sell(USER, 1L, wood.getItemCode(), 200, "BARGAIN", "voucher-test");
        var repeated = (Map<?, ?>)((Map<?, ?>)replay.get("bargain")).get("finds");
        assertEquals(1L, ((Number)repeated.get("GUILD_VOUCHER_1")).longValue());
        assertEquals(paid, player.getCoins());
        assertEquals(Map.of("GUILD_VOUCHER_1", 1L), ((Map<?, ?>) sold.get("bargain")).get("finds"));
        var voucher = stock.stream().filter(item -> "GUILD_VOUCHER_1".equals(item.getItemCode())).findFirst().orElseThrow();
        assertEquals(1L, voucher.getQty());
        site.setLevel(0);
        var step = content.building(site.getBuildingCode()).nextStep(0);
        for (var mat : step.materials()) {
            var row = new HomesteadItem();
            row.setItemCode(mat.item());
            row.setQty(mat.qty());
            stock.add(row);
        }
        long before = player.getCoins();
        service.upgradeBuilding(USER, 1L, site.getBuildingCode(), 0, true, null);
        assertEquals(before - step.coins() + step.coins() / 10, player.getCoins());
        assertEquals(0L, voucher.getQty());
    }

    @Test
    void redemptionRequiresTheSelectedTiersTokenAndReturnsOneCommonMaterial() {
        var tally = new HomesteadItem();
        tally.setItemCode("GOODS_TALLY_1");
        tally.setQty(1L);
        var timber = new HomesteadItem();
        timber.setItemCode("SMALL_TIMBER");
        timber.setQty(0L);
        when(items.selectList(any())).thenReturn(List.of(tally, timber));
        assertThrows(com.ihomy.common.BizException.class,
                () -> service.redeemFind(USER, 1L, tally.getItemCode(), "IRON_BIRCH", null));
        assertEquals(1L, tally.getQty());
        timber.setQty(com.ihomy.homestead.HomesteadConst.MAX_ITEM_QTY);
        assertThrows(com.ihomy.common.BizException.class,
                () -> service.redeemFind(USER, 1L, tally.getItemCode(), timber.getItemCode(), null));
        assertEquals(1L, tally.getQty());
        timber.setQty(0L);
        service.redeemFind(USER, 1L, tally.getItemCode(), timber.getItemCode(), null);
        assertEquals(1L, timber.getQty());
        assertEquals(0L, tally.getQty());
        assertThrows(com.ihomy.common.BizException.class,
                () -> service.redeemFind(USER, 1L, tally.getItemCode(), timber.getItemCode(), null));
    }

    @Test
    void offlineSalvageAwardsOnlyCompletedUnitsAndIncludesTheFindInTheSummary() {
        var action = content.action("SALVAGE_WOOD");
        int count = 200;
        var material = action.inputs().getFirst();
        var row = new HomesteadItem();
        row.setItemCode(material.item());
        row.setQty(material.qty() * count);
        when(items.selectList(any())).thenReturn(List.of(row));
        player.setActionCode(action.code());
        player.setLastSettleAt(LocalDateTime.now().minusHours(6));
        var output = service.state(USER, 1L);
        var summary = (Map<?,?>)output.get("offline");
        assertEquals((long)count, summary.get("completions"));
        String item = "INTACT_PART_" + content.tierOfItem(material.item());
        assertEquals(Map.of(item, 2L), output.get("workFinds"));
        assertTrue(((List<?>)summary.get("items")).contains(Map.of("code", item, "qty", 2L)));
        assertEquals(Map.of(), service.state(USER, 1L).get("workFinds"));
    }

    @Test
    void everyServiceFindHasAnAvailableUseAtItsOwnTier() {
        var view = service.contentView();
        var catalog = (List<?>) view.get("items");
        int count = 0;
        for (var value : catalog) {
            var item = (Map<?, ?>) value;
            if (!item.containsKey("serviceSkill")) continue;
            count++;
            if ("TRADE".equals(item.get("serviceSkill"))) continue;
            var choices = (List<?>) item.get("redeemTargets");
            assertFalse(choices.isEmpty(), item.toString());
            for (var choice : choices) assertEquals(item.get("tier"), content.tierOfItem((String)choice));
        }
        assertEquals(36, count);
    }

    @Test
    void toolUpgradeKeepsItsPreviousTierUntilDeliveredOnce() {
        var tool = new com.ihomy.entity.HomesteadTool();
        tool.setToolCode("T_STONE");
        tool.setTier(1);
        when(tools.selectList(any())).thenReturn(List.of(tool));
        var smith = new HomesteadSkill();
        smith.setSkillCode("SMITH");
        smith.setLevel(13);
        when(skills.selectList(any())).thenReturn(List.of(smith));
        var recipe = content.tool("T_STONE").nextStep(1);
        stock(recipe.materials());
        service.craftTool(USER, 1L, "T_STONE", 1, false, null);
        service.craftTool(USER, 1L, "T_STONE", 1, false, null);
        var work = currentProject();
        assertEquals(2 * DAY, work.finishAt() - work.startedAt());
        assertEquals(1, tool.getTier());
        assertEquals(2000000L - recipe.coins(), player.getCoins());
        finish(work);
        service.craftTool(USER, 1L, "T_STONE", 1, false, null);
        assertNull(player.getWorkshopProjects());
        assertEquals(2, tool.getTier());
        verify(tools, times(1)).updateById(tool);
    }

    @Test
    void researchUnlocksCraftingThenBlueprintTakesItsOwnTime() {
        var blueprint = content.gear("HERB_HAT");
        assertThrows(com.ihomy.common.BizException.class, () -> service.craftGear(USER, 1L, blueprint.code(), false, null));
        var state = service.state(USER, 1L);
        var research = (HomesteadService.WorkCost)((Map<?,?>)state.get("player")).get("research");
        stock(research.materials());
        service.researchGear(USER, 1L, 4, null);
        assertEquals(1, player.getGearCraftTier());
        var work = currentProject();
        assertEquals(14 * DAY, work.finishAt() - work.startedAt());
        finish(work);
        assertEquals(4, player.getGearCraftTier());
        var sewing = new HomesteadSkill();
        sewing.setSkillCode("SEWING");
        sewing.setLevel(45);
        when(skills.selectList(any())).thenReturn(List.of(sewing));
        stock(blueprint.craft().materials());
        service.craftGear(USER, 1L, blueprint.code(), false, null);
        var order = currentProject();
        assertEquals(3 * DAY, order.finishAt() - order.startedAt());
        verify(gears, never()).insert(any(com.ihomy.entity.HomesteadGear.class));
        finish(order);
        verify(gears).insert(any(com.ihomy.entity.HomesteadGear.class));
    }

    @Test
    void ascensionConsumesTwoPadsAndProtectsTheBaseUntilFinished() {
        var gear = java.util.stream.LongStream.rangeClosed(1, 3).mapToObj(id -> {
            var row = new com.ihomy.entity.HomesteadGear();
            row.setId(id);
            row.setGearCode("STRAW_HAT");
            row.setQuality("COMMON");
            return row;
        }).toList();
        when(gears.selectList(any())).thenReturn(gear);
        stock(List.of(new com.ihomy.homestead.content.ActionDef.ItemAmount("WHETSTONE", 6)));
        service.ascendGear(USER, 1L, 1L, List.of(2L, 3L), null);
        verify(gears).deleteById(2L);
        verify(gears).deleteById(3L);
        assertEquals("COMMON", gear.get(0).getQuality());
        assertThrows(com.ihomy.common.BizException.class, () -> service.dismantleGear(USER, 1L, 1L, null));
        var work = currentProject();
        assertEquals(2 * DAY, work.finishAt() - work.startedAt());
        finish(work);
        assertEquals("FINE", gear.get(0).getQuality());
        assertEquals(1, gear.get(0).getRerollSeq());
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
