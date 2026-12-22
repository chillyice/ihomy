package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.entity.HomesteadGear;
import com.ihomy.entity.HomesteadItem;
import com.ihomy.entity.HomesteadPlayer;
import com.ihomy.entity.HomesteadSkill;
import com.ihomy.entity.HomesteadWear;
import com.ihomy.homestead.content.HomesteadContent;
import com.ihomy.mapper.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.StringRedisTemplate;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * 合并同格两件材质版:两件实例都消失、只留一件产物蓝本;品质取高、强化取较高一件的 70%;
 * 锁定/穿戴/带词缀的不能合,产物不能再合。只走 mock 装配,不依赖 Spring 上下文。
 */
class HomesteadGearMergeTest {
    private static final long USER = 7L;
    /** T2 护额:主材版 + 特产版 → 双材版,配方 848 铜板 + 棉花 ×2 + 黄麻 ×2 */
    private static final String MAIN = "G_HEAD_COMMON_13";
    private static final String ALT = "G_HEAD_COMMON_13_ALT";
    private static final String PRODUCT = "G_HEAD_COMMON_13_M";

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
        player.setCoins(2_000L);
        when(players.selectByUserForUpdate(USER)).thenReturn(player);
        when(players.settlementRows(eq(USER), any())).thenAnswer(call -> new HomesteadPlayerMapper.SettlementRows(
                skills.selectList(null), items.selectList(null), tools.selectList(null), wear.selectList(null),
                List.of(), List.of(), outfits.selectList(null), List.of(), List.of(),
                List.of(), List.of(), rareStats.selectList(null)));
        when(items.selectList(any())).thenReturn(List.of(item("M2_FORAGE_T2_H", 3), item("JUTE", 3)));
    }

    @Test
    void mergingConsumesBothVersionsAndKeepsTheTwinBlueprint() {
        HomesteadGear main = gear(21L, MAIN, "COMMON", 0);
        HomesteadGear alt = gear(22L, ALT, "FINE", 10);
        when(gears.selectList(any())).thenReturn(List.of(main, alt));

        service.mergeGear(USER, 1L, 21L, 22L, "op-merge-1");
        verify(gears, never()).deleteById(anyLong());
        Map<String, Object> state = finishMerge();
        assertEquals(Map.of(PRODUCT, 1L), state.get("workGains"), "gear 和 gained 引用同一件合成产物，只计一件");

        verify(gears).deleteById(21L);
        verify(gears).deleteById(22L);
        ArgumentCaptor<HomesteadGear> inserted = ArgumentCaptor.forClass(HomesteadGear.class);
        verify(gears).insert(inserted.capture());
        assertEquals(PRODUCT, inserted.getValue().getGearCode());
        assertEquals("FINE", inserted.getValue().getQuality(), "品质取两件里较高的一档");
        // 强化:取较高的 +10 的 70% = +7
        ArgumentCaptor<HomesteadGear> updated = ArgumentCaptor.forClass(HomesteadGear.class);
        verify(gears).updateById(updated.capture());
        assertEquals(7, updated.getValue().getEnhance().intValue(), "强化取较高一件的 70%");
        assertEquals(1_152L, player.getCoins(), "2 000 − 848 配方铜板");
        List<Map<String, Object>> gear = (List<Map<String, Object>>) state.get("gear");
        assertEquals(1, gear.size(), "两件输入换成一件产物");
        assertEquals(PRODUCT, gear.getFirst().get("code"));
        assertEquals("FINE", gear.getFirst().get("quality"), "品质取两件里较高的一档");
    }

    @Test
    void lockedWornOrAffixedGearCannotMerge() {
        HomesteadGear locked = gear(31L, MAIN, "COMMON", 0);
        locked.setLocked(1);
        HomesteadGear alt = gear(32L, ALT, "COMMON", 0);
        when(gears.selectList(any())).thenReturn(List.of(locked, alt));
        BizException lockError = assertThrows(BizException.class, () -> service.mergeGear(USER, 1L, 31L, 32L, null));
        assertTrue(lockError.getMessage().contains("解锁"));

        HomesteadGear worn = gear(33L, MAIN, "COMMON", 0);
        HomesteadWear slot = new HomesteadWear();
        slot.setUserId(USER);
        slot.setSlotCode("HEAD");
        slot.setGearId(33L);
        when(gears.selectList(any())).thenReturn(List.of(worn, alt));
        when(wear.selectList(any())).thenReturn(List.of(slot));
        BizException wornError = assertThrows(BizException.class, () -> service.mergeGear(USER, 1L, 33L, 32L, null));
        assertTrue(wornError.getMessage().contains("脱下来"));

        HomesteadGear affixed = gear(34L, MAIN, "COMMON", 0);
        affixed.setAffixes("CRIT:200");
        when(wear.selectList(any())).thenReturn(List.of());
        when(gears.selectList(any())).thenReturn(List.of(affixed, alt));
        BizException affixError = assertThrows(BizException.class, () -> service.mergeGear(USER, 1L, 34L, 32L, null));
        assertTrue(affixError.getMessage().contains("词缀"));

        verify(gears, never()).deleteById(anyLong());
        assertEquals(2_000L, player.getCoins(), "失败不动铜板");
    }

    @Test
    void twoCopiesOfTheSameBlueprintOrAMergedProductCannotMerge() {
        // 同一蓝本两件不是「主材版 + 特产版」,没有配方
        HomesteadGear one = gear(41L, MAIN, "COMMON", 0);
        HomesteadGear two = gear(42L, MAIN, "COMMON", 0);
        when(gears.selectList(any())).thenReturn(List.of(one, two));
        BizException sameError = assertThrows(BizException.class, () -> service.mergeGear(USER, 1L, 41L, 42L, null));
        assertTrue(sameError.getMessage().contains("同一格"));

        // 产物(source=MERGE)不再参与合并
        HomesteadGear product = gear(43L, PRODUCT, "COMMON", 0);
        when(gears.selectList(any())).thenReturn(List.of(product, one));
        BizException productError = assertThrows(BizException.class, () -> service.mergeGear(USER, 1L, 43L, 41L, null));
        assertTrue(productError.getMessage().contains("主材版与特产版"));

        verify(gears, never()).insert(any(HomesteadGear.class));
    }

    @Test
    void shortOnCoinsLeavesBothInstancesAlone() {
        player.setCoins(100L);
        HomesteadGear main = gear(51L, MAIN, "COMMON", 0);
        HomesteadGear alt = gear(52L, ALT, "COMMON", 0);
        when(gears.selectList(any())).thenReturn(List.of(main, alt));

        BizException error = assertThrows(BizException.class, () -> service.mergeGear(USER, 1L, 51L, 52L, null));
        assertTrue(error.getMessage().contains("铜板"));
        verify(gears, never()).deleteById(anyLong());
        assertEquals(100L, player.getCoins());
    }

    @Test
    void trailPatternsRequireTheirOwnUnlocksAndCarryChoicesThroughRealJobs() {
        var json = new ObjectMapper();
        var a = content.crafting().blueprint("BP_TRAIL_WOOD_A");
        var b = content.crafting().blueprint("BP_TRAIL_WOOD_B");
        var pair = content.crafting().blueprint("BP_TRAIL_WOOD_PAIR");
        var workshop = new HomesteadSkill();
        workshop.setUserId(USER);
        workshop.setSkillCode("CRAFT");
        workshop.setLevel(25);
        workshop.setXp(0L);
        when(skills.selectList(any())).thenReturn(List.of(workshop));
        player.setGearCraftTier(3);
        var costs = new java.util.LinkedHashMap<String, Long>();
        pair.materials().forEach(mat -> costs.merge(mat.item(), mat.qty(), Long::sum));
        String wood = content.crafting().options(content.gear(a.output()), null, 1)
                .get("process").stream().filter(m -> m.line().equals("A")).findFirst().orElseThrow().item();
        String branch = content.crafting().options(content.gear(b.output()), null, 2)
                .get("structure").stream().filter(m -> m.tier() == 2).findFirst().orElseThrow().item();
        for (var pattern : List.of(a, b)) {
            var base = pattern.materials();
            costs.merge(base.getFirst().item(), base.getFirst().qty(), Long::sum);
            costs.merge(pattern == a ? wood : branch, base.get(1).qty(), Long::sum);
            costs.merge(base.getLast().item(), base.getLast().qty(), Long::sum);
        }
        var stock = costs.entrySet().stream().map(entry -> item(entry.getKey(), entry.getValue())).toList();
        when(items.selectList(any())).thenReturn(stock);
        var inventory = new java.util.ArrayList<HomesteadGear>();
        when(gears.selectList(any())).thenAnswer(call -> List.copyOf(inventory));
        when(gears.insert(any(HomesteadGear.class))).thenAnswer(call -> {
            HomesteadGear made = call.getArgument(0);
            made.setId(71L + inventory.size());
            inventory.add(made);
            return 1;
        });
        var process = new com.ihomy.dto.HomesteadCraftSelections(null, wood);
        var structure = new com.ihomy.dto.HomesteadCraftSelections(branch, null);
        player.setCraftBlueprints(json.writeValueAsString(Map.of("BP_BLADE_FOLD", "BATTLE_CHALLENGE")));
        assertEquals(false, service.quoteCraft(USER, 1L, a.output(), false, false, process).get("unlocked"));
        assertThrows(BizException.class, () -> service.craftGear(USER, 1L, a.output(), false, 1, List.of(), process, false, null));
        player.setCraftBlueprints(json.writeValueAsString(Map.of(a.code(), "TRAIL", b.code(), "TRAIL")));
        assertEquals(true, service.quoteCraft(USER, 1L, a.output(), false, false, process).get("ready"));
        service.craftGear(USER, 1L, a.output(), false, 1, List.of(), process, false, null);
        finishMerge();
        service.craftGear(USER, 1L, b.output(), false, 1, List.of(), structure, false, null);
        finishMerge();
        assertEquals(2, inventory.size());
        assertThrows(BizException.class, () -> service.mergeGear(USER, 1L, 71L, 72L, null));
        assertThrows(BizException.class, () -> service.mergeGear(USER, 1L, 71L, 72L, pair.code(), false, null));
        player.setCraftBlueprints(json.writeValueAsString(Map.of(a.code(), "TRAIL", b.code(), "TRAIL", pair.code(), "TRAIL")));
        service.mergeGear(USER, 1L, 72L, 71L, pair.code(), false, null);
        finishMerge();
        verify(gears).deleteById(71L);
        verify(gears).deleteById(72L);
        assertEquals(0L, stock.stream().mapToLong(HomesteadItem::getQty).sum());
        var result = inventory.getLast();
        assertEquals(pair.output(), result.getGearCode());
        var before = json.readValue(result.getCraftSpec(), com.ihomy.homestead.content.HomesteadCrafting.Spec.class);
        assertEquals("PATROL", before.stance());
        assertEquals(process.materials(), before.stances().get("PATROL").selections());
        inventory.removeIf(item -> item != result);
        assertThrows(BizException.class, () -> service.gearStance(USER, 1L, result.getId(), "FAST", null));
        service.gearStance(USER, 1L, result.getId(), "HARVEST", null);
        var after = json.readValue(result.getCraftSpec(), com.ihomy.homestead.content.HomesteadCrafting.Spec.class);
        assertEquals("HARVEST", after.stance());
        assertEquals(structure.materials(), after.stances().get("HARVEST").selections());
        assertEquals(2_000L - a.coins() - b.coins() - pair.coins(), player.getCoins());
    }

    @Test
    void learnedMergeQueuesAndReservesTheSelectedInstances() {
        var blueprint = content.crafting().blueprint("BP_BLADE_FOLD");
        var json = new ObjectMapper();
        player.setGearCraftTier(9);
        player.setCraftBlueprints(json.writeValueAsString(Map.of(blueprint.code(), "BATTLE_CHALLENGE")));
        var smith = new HomesteadSkill();
        smith.setUserId(USER);
        smith.setSkillCode("SMITH");
        smith.setLevel(50);
        smith.setXp(0L);
        when(skills.selectList(any())).thenReturn(List.of(smith));
        HomesteadGear first = gear(61L, "BLADE_OPEN", "COMMON", 4);
        HomesteadGear second = gear(62L, "BLADE_GUARD", "FINE", 10);
        first.setCraftSpec(json.writeValueAsString(content.crafting().resolve(content.gear("BLADE_OPEN"), null, 4, Map.of())));
        second.setCraftSpec(json.writeValueAsString(content.crafting().resolve(content.gear("BLADE_GUARD"), null, 4, Map.of())));
        when(gears.selectList(any())).thenReturn(List.of(first, second));
        when(items.selectList(any())).thenReturn(blueprint.materials().stream().map(m -> item(m.item(), m.qty())).toList());

        var saved = new com.ihomy.entity.HomesteadLoadout();
        saved.setSlotIndex(1);
        saved.setPayload("WEAPON:61");
        when(outfits.selectList(any())).thenReturn(List.of(saved));
        var inLoadout = assertThrows(BizException.class,
                () -> service.mergeGear(USER, 1L, 62L, 61L, blueprint.code(), false, null));
        assertTrue(inLoadout.getMessage().contains("配装"));
        when(outfits.selectList(any())).thenReturn(List.of());
        service.mergeGear(USER, 1L, 62L, 61L, blueprint.code(), false, null);

        assertTrue(player.getActionQueue().contains("BLADE_FOLD"));
        assertTrue(player.getActionQueue().contains("mergeIds"));
        verify(gears, never()).deleteById(anyLong());
        var reserved = assertThrows(BizException.class, () -> service.sellGear(USER, 1L, 61L, null));
        assertTrue(reserved.getMessage().contains("预留"));
        service.removeQueue(USER, 1L, 0, null);
        verify(gears, never()).deleteById(anyLong());
        assertEquals(2_000L, player.getCoins());
        service.mergeGear(USER, 1L, 61L, 62L, blueprint.code(), false, null);
        finishMerge();
        verify(gears).deleteById(61L);
        verify(gears).deleteById(62L);
        var result = ArgumentCaptor.forClass(HomesteadGear.class);
        verify(gears).insert(result.capture());
        assertEquals("FINE", result.getValue().getQuality());
        assertEquals(7, result.getValue().getEnhance());
        var snapshot = json.readValue(result.getValue().getCraftSpec(), com.ihomy.homestead.content.HomesteadCrafting.Spec.class);
        assertEquals("FAST", snapshot.stance());
        assertEquals(200, snapshot.activeStats().get("ATK_SPEED"));
        assertEquals(200, snapshot.withStance("PIERCE").activeStats().get("PIERCE"));
        assertEquals(2_000L - blueprint.coins(), player.getCoins());
    }

    private Map<String, Object> finishMerge() {
        var json = new ObjectMapper();
        var slot = json.readValue(player.getServiceJob(), HomesteadService.ServiceSlot.class);
        var job = slot.job();
        long start = System.currentTimeMillis() - job.perMs() - 2_000L;
        var finished = new HomesteadService.ServiceJob(job.id(), job.kind(), job.target(), job.qty(), job.done(),
                job.perMs(), start, start + job.perMs(), job.extra(), job.summary());
        player.setServiceJob(json.writeValueAsString(new HomesteadService.ServiceSlot(finished, slot.last())));
        return service.state(USER, 1L);
    }

    private static HomesteadItem item(String code, long qty) {
        HomesteadItem row = new HomesteadItem();
        row.setUserId(USER);
        row.setItemCode(code);
        row.setQty(qty);
        return row;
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
