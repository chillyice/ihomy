package com.ihomy.service;

import com.ihomy.common.BizException;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.ihomy.entity.HomesteadBuff;
import com.ihomy.entity.HomesteadCarry;
import com.ihomy.entity.HomesteadGear;
import com.ihomy.entity.HomesteadItem;
import com.ihomy.entity.HomesteadLoadout;
import com.ihomy.entity.HomesteadPlayer;
import com.ihomy.entity.HomesteadSkill;
import com.ihomy.entity.HomesteadTool;
import com.ihomy.entity.HomesteadWear;
import com.ihomy.homestead.HomesteadConst;
import com.ihomy.homestead.content.HomesteadContent;
import com.ihomy.homestead.core.HomesteadCarryRules.Slot;
import com.ihomy.homestead.core.HomesteadCombatBook;
import com.ihomy.mapper.*;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.StringRedisTemplate;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * 配装:50 位价格曲线、新建即快照当前穿戴、空穿戴不能建、同蓝本穿强化最高的、戒指两格不抢实例、
 * 显式指定预设才换装、全部属性快照与状态同口径。
 * 只走 mock 装配,不依赖 Spring 上下文。
 */
class HomesteadLoadoutTest {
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
    private final HomesteadBuffMapper buffs = mock(HomesteadBuffMapper.class);
    private final HomesteadCarryMapper carry = mock(HomesteadCarryMapper.class);
    private final HomesteadService service = new HomesteadService(content, players, skills, items,
            tools, gears, wear, mock(HomesteadBuildingMapper.class),
            buffs, outfits, mock(HomesteadExpeditionMapper.class),
            rareStats, mock(HomesteadEnhanceStatMapper.class), carry,
            mock(HomesteadQuestStateMapper.class), mock(HomesteadQuestMetaMapper.class), mock(HomesteadQuestExchangeMapper.class),
            mock(HomesteadApprenticeMapper.class), mock(HomesteadWeeklyMapper.class), mock(StringRedisTemplate.class),
            mock(PointsService.class), new ObjectMapper());
    private final HomesteadPlayer player = new HomesteadPlayer();

    @BeforeEach
    void loadPlayer() {
        // LambdaUpdateWrapper 在纯 mock 环境下要先登记实体的表信息(不连库)
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), HomesteadWear.class);
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), HomesteadCarry.class);
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), HomesteadLoadout.class);
        player.setUserId(USER);
        player.setLastSettleAt(LocalDateTime.now());
        player.setCoins(400_000L);
        // 工艺档拉满,免得蓝图被「阶不够」挡掉
        player.setGearCraftTier(9);
        when(players.selectByUserForUpdate(USER)).thenReturn(player);
        when(players.settlementRows(eq(USER), any())).thenAnswer(call -> new HomesteadPlayerMapper.SettlementRows(
                skills.selectList(null), items.selectList(null), tools.selectList(null), wear.selectList(null),
                List.of(), buffs.selectList(null), outfits.selectList(null), carry.selectList(null), List.of(),
                List.of(), List.of(), rareStats.selectList(null)));
    }

    @Test
    void fiftySlotsFollowOnePriceCurve() {
        assertEquals(0L, HomesteadConst.loadoutPrice(2), "前两套建号即有");
        assertEquals(20_000L, HomesteadConst.loadoutPrice(3));
        assertEquals(60_000L, HomesteadConst.loadoutPrice(4));
        assertEquals(150_000L, HomesteadConst.loadoutPrice(5));
        assertEquals(300_000L, HomesteadConst.loadoutPrice(6), "6 套起每位 +15 万");
        assertEquals(6_900_000L, HomesteadConst.loadoutPrice(50), "第 50 套 15 万 × 46");
    }

    @Test
    void creatingTheFirstLoadoutIsFreeAndSnapshotsTheWear() {
        when(outfits.selectList(any())).thenReturn(List.of());
        when(gears.selectList(any())).thenReturn(List.of(gear(22L, "STRAW_HAT", 1)));
        when(wear.selectList(any())).thenReturn(List.of(worn("HEAD", 22L)));

        service.createLoadout(USER, 1L, null);

        assertEquals(400_000L, player.getCoins(), "前两套免费");
        ArgumentCaptor<HomesteadLoadout> saved = ArgumentCaptor.forClass(HomesteadLoadout.class);
        verify(outfits).insert(saved.capture());
        assertEquals(1, saved.getValue().getSlotIndex());
        assertEquals("HEAD:STRAW_HAT", saved.getValue().getPayload());
    }

    @Test
    void creatingTheSixthLoadoutChargesTheStepPrice() {
        when(outfits.selectList(any())).thenReturn(List.of(
                loadout(1, "HEAD:STRAW_HAT"), loadout(2, "HEAD:STRAW_HAT"), loadout(3, "HEAD:STRAW_HAT"),
                loadout(4, "HEAD:STRAW_HAT"), loadout(5, "HEAD:STRAW_HAT")));
        when(gears.selectList(any())).thenReturn(List.of(gear(22L, "STRAW_HAT", 1)));
        when(wear.selectList(any())).thenReturn(List.of(worn("HEAD", 22L)));

        service.createLoadout(USER, 1L, null);

        assertEquals(100_000L, player.getCoins(), "400000 − 300000");
        ArgumentCaptor<HomesteadLoadout> saved = ArgumentCaptor.forClass(HomesteadLoadout.class);
        verify(outfits).insert(saved.capture());
        assertEquals(6, saved.getValue().getSlotIndex());
        assertEquals("HEAD:STRAW_HAT", saved.getValue().getPayload());
    }

    @Test
    void creatingReusesALegacyEmptyRowWithoutChargingAgain() {
        HomesteadLoadout empty = loadout(2, "");
        when(outfits.selectList(any())).thenReturn(List.of(loadout(1, "HEAD:STRAW_HAT"), empty));
        when(gears.selectList(any())).thenReturn(List.of(gear(22L, "STRAW_HAT", 1)));
        when(wear.selectList(any())).thenReturn(List.of(worn("HEAD", 22L)));

        service.createLoadout(USER, 1L, null);

        assertEquals(400_000L, player.getCoins(), "以前买下的空位不再收钱");
        assertEquals("HEAD:STRAW_HAT", empty.getPayload());
        verify(outfits).updateById(empty);
        verify(outfits, never()).insert(any(HomesteadLoadout.class));
    }

    @Test
    void creatingWithoutWearingAnythingIsRejected() {
        when(outfits.selectList(any())).thenReturn(List.of());
        when(gears.selectList(any())).thenReturn(List.of());
        when(wear.selectList(any())).thenReturn(List.of());

        BizException bare = assertThrows(BizException.class, () -> service.createLoadout(USER, 1L, null));
        assertEquals("身上还没穿戴，先穿上装备再新建配装", bare.getMessage());
    }

    @Test
    void aWornToolAloneIsEnoughToCreateALoadout() {
        when(outfits.selectList(any())).thenReturn(List.of());
        when(gears.selectList(any())).thenReturn(List.of());
        when(wear.selectList(any())).thenReturn(List.of(wornTool("WEAPON", "T_SMITH")));
        when(tools.selectList(any())).thenReturn(List.of(tool("T_SMITH", 3)));

        service.createLoadout(USER, 1L, null);

        ArgumentCaptor<HomesteadLoadout> saved = ArgumentCaptor.forClass(HomesteadLoadout.class);
        verify(outfits).insert(saved.capture());
        assertEquals("WEAPON:T_SMITH", saved.getValue().getPayload(), "工具也是装备,只穿工具也算穿戴");
    }

    @Test
    void applyingALoadoutPutsTheToolBackInItsHandSlot() {
        HomesteadLoadout slot = loadout(1, "WEAPON:T_SMITH");
        when(outfits.selectList(any())).thenReturn(List.of(slot));
        when(gears.selectList(any())).thenReturn(List.of());
        HomesteadWear hand = worn("WEAPON", null);
        when(wear.selectList(any())).thenReturn(List.of(hand));
        when(tools.selectList(any())).thenReturn(List.of(tool("T_SMITH", 3)));

        service.applyLoadout(USER, 1L, 1, null);

        assertEquals("T_SMITH", hand.getToolCode(), "快照里的工具编码换回工作主手");
        assertNull(hand.getGearId());
    }

    @Test
    void aToolThatWasNeverCraftedIsSkippedOnApply() {
        HomesteadLoadout slot = loadout(1, "WEAPON:T_SMITH");
        when(outfits.selectList(any())).thenReturn(List.of(slot));
        when(gears.selectList(any())).thenReturn(List.of());
        HomesteadWear hand = wornTool("WEAPON", "T_SMITH");
        when(wear.selectList(any())).thenReturn(List.of(hand));
        when(tools.selectList(any())).thenReturn(List.of(tool("T_SMITH", 0)));

        service.applyLoadout(USER, 1L, 1, null);

        assertNull(hand.getToolCode(), "还没做出来(tier 0)的工具跳过,不硬塞");
    }

    @Test
    void applyingALoadoutThatDoesNotMentionTheHandKeepsTheWornTool() {
        HomesteadLoadout slot = loadout(1, "HEAD:STRAW_HAT");
        when(outfits.selectList(any())).thenReturn(List.of(slot));
        when(gears.selectList(any())).thenReturn(List.of(gear(21L, "STRAW_HAT", 1)));
        HomesteadWear hand = wornTool("WEAPON", "T_SMITH");
        HomesteadWear head = worn("HEAD", null);
        when(wear.selectList(any())).thenReturn(List.of(hand, head));

        service.applyLoadout(USER, 1L, 1, null);

        assertEquals("T_SMITH", hand.getToolCode(), "配装快照没写手部,工具是工作装备不跟着被卸");
        assertNull(hand.getGearId());
        assertEquals("HEAD", gearView(21L).get("wornSlot"));
    }

    @Test
    void aTwoHandedWeaponStillClearsTheOffHandTool() {
        HomesteadLoadout slot = loadout(1, "WEAPON:APPRENTICE_BOW");
        when(outfits.selectList(any())).thenReturn(List.of(slot));
        when(gears.selectList(any())).thenReturn(List.of(gear(41L, "APPRENTICE_BOW", 0)));
        HomesteadWear main = worn("WEAPON", null);
        HomesteadWear off = wornTool("OFF_HAND", "T_FORAGE");
        when(wear.selectList(any())).thenReturn(List.of(main, off));

        service.applyLoadout(USER, 1L, 1, null);

        assertEquals("WEAPON", gearView(41L).get("wornSlot"));
        assertNull(off.getToolCode(), "双手武器占住双手,副手工具照样让位");
    }

    @Test
    void powerOutfitUsesActualPowerAndSkipsTies() {
        when(players.selectOne(any())).thenReturn(player);
        when(skills.selectList(any())).thenReturn(List.of(skill("FORAGE", 76)));
        var work = gear(22L, "WORK_FORAGE_1", 1);
        when(gears.selectList(any())).thenReturn(List.of(gear(21L, "STRAW_HAT", 0), work));
        var head = worn("HEAD", 22L);
        when(wear.selectList(any())).thenReturn(List.of(head));
        var plan = service.previewAutoWear(USER, "POWER", null);
        assertEquals(22L, head.getGearId());
        var before = (Map<?, ?>) plan.get("before");
        var after = (Map<?, ?>) plan.get("after");
        assertTrue((int) after.get("power") > (int) before.get("power"));
        assertThrows(BizException.class, () -> service.previewAutoWear(USER, "POWER", "WOOD"));
        var result = service.autoWear(USER, 1L, "POWER", null, (String) plan.get("stamp"), null);
        assertEquals(after.get("power"), result.get("power"));
        assertEquals(21L, head.getGearId());
        assertTrue(((List<?>) service.previewAutoWear(USER, "POWER", null).get("changes")).isEmpty());
    }

    @Test
    void savedOutfitPreviewMatchesManualAndOnStartRulesAndGuardsAgainstStalePlans() {
        when(players.selectOne(any())).thenReturn(player);
        var head = worn("HEAD", 21L);
        var weapon = worn("WEAPON", null);
        when(wear.selectList(any())).thenReturn(List.of(head, weapon));
        when(gears.selectList(any())).thenReturn(List.of(gear(21L, "STRAW_HAT", 0), gear(41L, "APPRENTICE_BOW", 0)));
        when(outfits.selectList(any())).thenReturn(List.of(loadout(1, "WEAPON:APPRENTICE_BOW")));
        var manual = service.previewLoadout(USER, 1, false);
        var automatic = service.previewLoadout(USER, 1, true);
        verify(players, never()).updateProgress(any());
        assertEquals(2, ((List<?>) manual.get("changes")).size());
        assertEquals(1, ((List<?>) automatic.get("changes")).size());
        assertEquals(21L, head.getGearId());
        assertNull(weapon.getGearId());
        assertThrows(BizException.class, () -> service.previewLoadout(USER, 5, true));
        var stale = service.applyLoadout(USER, 1L, 1, (String) automatic.get("stamp"), null);
        assertEquals(true, stale.get("gearPlanChanged"));
        assertEquals(21L, head.getGearId());
        var applied = service.applyLoadout(USER, 1L, 1, (String) manual.get("stamp"), null);
        assertNull(head.getGearId());
        assertEquals(41L, weapon.getGearId());
        assertEquals(((Map<?, ?>) manual.get("after")).get("power"), applied.get("power"));
        assertEquals(manual.get("maxHp"), ((Map<?, ?>) applied.get("campaign")).get("maxHp"));
    }

    @Test
    void savedOutfitListsUnavailablePiecesWithoutReplacingCurrentGearInAnAutomaticPreview() {
        when(players.selectOne(any())).thenReturn(player);
        when(wear.selectList(any())).thenReturn(List.of(worn("HEAD", 21L)));
        when(gears.selectList(any())).thenReturn(List.of(gear(21L, "STRAW_HAT", 0)));
        when(outfits.selectList(any())).thenReturn(List.of(loadout(1, "HEAD:MISSING_BLUEPRINT")));
        var plan = service.previewLoadout(USER, 1, true);
        assertEquals(List.of("HEAD"), plan.get("unavailable"));
        assertTrue(((List<?>) plan.get("changes")).isEmpty());
    }

    @Test
    void autoWearKeepsTheOffHandWorkToolWhenNothingFitsThere() {
        HomesteadWear main = worn("WEAPON", null);
        HomesteadWear off = wornTool("OFF_HAND", "T_FORAGE");
        when(wear.selectList(any())).thenReturn(List.of(main, off));
        when(gears.selectList(any())).thenReturn(List.of(gear(51L, "STONE_KNIFE", 0)));

        service.autoWear(USER, 1L, "SPEED", null);

        assertEquals(51L, main.getGearId(), "一键最优挑上的单手武器进主手");
        assertEquals("T_FORAGE", off.getToolCode(), "副手没挑到装备,工作工具不被顺手脱掉");
    }

    @Test
    void autoWearClearsTheOffHandToolForATwoHandedWeapon() {
        HomesteadWear main = worn("WEAPON", null);
        HomesteadWear off = wornTool("OFF_HAND", "T_FORAGE");
        when(wear.selectList(any())).thenReturn(List.of(main, off));
        when(gears.selectList(any())).thenReturn(List.of(gear(41L, "APPRENTICE_BOW", 0)));

        service.autoWear(USER, 1L, "SPEED", null);

        assertEquals(41L, main.getGearId());
        assertNull(off.getToolCode(), "双手武器占住副手,副手工具让位");
    }

    @Test
    void savingStoresTheBlueprintCodeAndApplyingTakesTheBestEnhance() {
        HomesteadLoadout slot = loadout(1, "HEAD:STRAW_HAT");
        when(outfits.selectList(any())).thenReturn(List.of(slot));
        HomesteadGear weak = gear(22L, "STRAW_HAT", 1);
        HomesteadGear strong = gear(21L, "STRAW_HAT", 3);
        when(gears.selectList(any())).thenReturn(List.of(weak, strong));
        when(wear.selectList(any())).thenReturn(List.of(worn("HEAD", 22L)));

        service.saveLoadout(USER, 1L, 1, "甲", null);
        assertEquals("HEAD:STRAW_HAT", slot.getPayload(), "快照存蓝本编码,不绑死实例 id");

        service.applyLoadout(USER, 1L, 1, null);
        assertEquals("HEAD", gearView(21L).get("wornSlot"), "同蓝本多件穿强化最高的那件");
        assertNull(gearView(22L).get("wornSlot"));
    }

    @Test
    void legacyNumericPayloadStillResolvesByInstanceId() {
        HomesteadLoadout slot = loadout(1, "HEAD:22");
        when(outfits.selectList(any())).thenReturn(List.of(slot));
        when(gears.selectList(any())).thenReturn(List.of(gear(22L, "STRAW_HAT", 1), gear(21L, "STRAW_HAT", 3)));
        when(wear.selectList(any())).thenReturn(List.of(worn("HEAD", null)));

        service.applyLoadout(USER, 1L, 1, null);

        assertEquals("HEAD", gearView(22L).get("wornSlot"), "旧快照里的数字仍是实例 id,不按强化择优");
        assertNull(gearView(21L).get("wornSlot"));
    }

    @Test
    void twoRingSlotsNeverTakeTheSameInstance() {
        HomesteadLoadout slot = loadout(1, "RING_A:CHEESE_RING,RING_B:CHEESE_RING");
        when(outfits.selectList(any())).thenReturn(List.of(slot));
        when(gears.selectList(any())).thenReturn(List.of(gear(31L, "CHEESE_RING", 0), gear(32L, "CHEESE_RING", 2)));
        when(wear.selectList(any())).thenReturn(List.of(worn("RING_A", null), worn("RING_B", null)));

        service.applyLoadout(USER, 1L, 1, null);

        assertEquals("RING_A", gearView(32L).get("wornSlot"), "第一格拿强化最高的");
        assertEquals("RING_B", gearView(31L).get("wornSlot"), "第二格顺延次优,不能抢同一件");
    }

    @Test
    void explicitWorkLoadoutIsAppliedAndKeepsMissingSlots() {
        var selected = loadout(2, "HEAD:MISSING_BLUEPRINT");
        when(outfits.selectList(any())).thenReturn(List.of(loadout(1, "HEAD:STRAW_HAT"), selected));
        when(gears.selectList(any())).thenReturn(List.of(gear(21L, "STRAW_HAT", 3), gear(22L, "STRAW_HAT", 1)));
        when(wear.selectList(any())).thenReturn(List.of(worn("HEAD", 22L)));
        var receipt = service.startAction(USER, 1L, "G2_FORAGE_T1_MAIN", 1, 2, null);
        assertEquals(2, receipt.get("loadoutApplied"));
        assertEquals("HEAD", gearView(22L).get("wornSlot"));
        assertNull(gearView(21L).get("wornSlot"));
    }

    @Test
    void startingWithoutAnExplicitLoadoutKeepsTheCurrentGear() {
        when(outfits.selectList(any())).thenReturn(List.of(loadout(1, "HEAD:STRAW_HAT")));
        when(gears.selectList(any())).thenReturn(List.of(gear(21L, "STRAW_HAT", 3), gear(22L, "STRAW_HAT", 1)));
        when(wear.selectList(any())).thenReturn(List.of(worn("HEAD", 22L)));

        service.startAction(USER, 1L, "G2_FORAGE_T1_MAIN", 1, null);

        assertEquals("HEAD", gearView(22L).get("wornSlot"), "不指定配装就保持当前穿戴");
        assertNull(gearView(21L).get("wornSlot"));
    }

    @Test
    void savingALoadoutSnapshotsTheCurrentSkillBar() throws Exception {
        when(skills.selectList(null)).thenReturn(List.of(skill("HUNT", 13)));
        player.setCombatSkills(new ObjectMapper().writeValueAsString(new HomesteadCombatBook.Data(
                Map.of("HUNT", List.of("HUNT_AIM", "COMMON_STRIKE")), Map.of(), Map.of(),
                List.of("HUNT_AIM", "COMMON_STRIKE"))));
        HomesteadLoadout slot = loadout(1, "HEAD:STRAW_HAT");
        when(outfits.selectList(any())).thenReturn(List.of(slot));
        when(gears.selectList(any())).thenReturn(List.of(gear(22L, "STRAW_HAT", 1)));
        when(wear.selectList(any())).thenReturn(List.of(worn("HEAD", 22L)));

        var saved = service.saveLoadout(USER, 1L, 1, "甲", null);
        var outfit = (Map<?, ?>) ((List<?>) saved.get("loadouts")).getFirst();
        assertEquals(2, ((Map<?, ?>) outfit.get("skills")).get("total"));
        assertNotNull(slot.getCombatSkills(), "配装要连技能栏一起存");
        assertTrue(slot.getCombatSkills().contains("HUNT_AIM"));
        assertTrue(slot.getCombatSkills().contains("COMMON_STRIKE"));
    }

    @Test
    void applyingALoadoutRestoresItsSkillBarAndDropsUnusableSkills() {
        when(skills.selectList(null)).thenReturn(List.of(skill("HUNT", 13)));
        player.setCombatSkills(new ObjectMapper().writeValueAsString(new HomesteadCombatBook.Data(
                Map.of(), Map.of(), Map.of(), List.of("HUNT_AIM"))));
        HomesteadLoadout slot = loadout(1, "HEAD:STRAW_HAT");
        // 快照里混进没学会的 HUNT_PIERCE,应用时要被剔掉;触发条件照抄
        slot.setCombatSkills("{\"HUNT\":{\"slots\":[\"HUNT_AIM\",\"HUNT_PIERCE\"],"
                + "\"triggers\":[{\"kind\":\"SELF_HP_BELOW\",\"value_bp\":5000},{\"kind\":\"ALWAYS\"}]}}");
        when(outfits.selectList(any())).thenReturn(List.of(slot));
        when(gears.selectList(any())).thenReturn(List.of(gear(22L, "STRAW_HAT", 1)));
        when(wear.selectList(any())).thenReturn(List.of(worn("HEAD", 22L)));

        Map<String, Object> state = service.applyLoadout(USER, 1L, 1, null);

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> schools = (List<Map<String, Object>>)
                ((Map<String, Object>) state.get("combatSkills")).get("schools");
        Map<String, Object> hunt = schools.stream()
                .filter(row -> "RANGED".equals(row.get("school"))).findFirst().orElseThrow();
        assertEquals(List.of("HUNT_AIM"), hunt.get("order"), "没学会的技能不能跟着配装混进技能栏");
        @SuppressWarnings("unchecked")
        List<HomesteadCombatBook.Trigger> triggers = (List<HomesteadCombatBook.Trigger>) hunt.get("triggers");
        assertEquals("SELF_HP_BELOW", triggers.get(0).kind());
        assertEquals(5000, triggers.get(0).valueBp());
    }

    @Test
    @SuppressWarnings("unchecked")
    void previewComparesTheActualOutfitWithoutWritingIt() {
        var current = worn("HEAD", 21L);
        var hat = gear(22L, "WORK_FORAGE_1", 2);
        hat.setQuality("RARE");
        when(gears.selectList(any())).thenReturn(List.of(gear(21L, "STRAW_HAT", 0), hat));
        when(wear.selectList(any())).thenReturn(List.of(current));
        var preview = service.previewWear(USER, 22L, "HEAD");
        assertEquals(21L, preview.get("currentId"));
        assertEquals(21L, current.getGearId());
        verify(players, never()).selectByUserForUpdate(any());
        verify(players, never()).updateProgress(any());
        var changes = (List<Map<String, Object>>) preview.get("work");
        var speed = changes.stream().filter(row -> "FORAGE".equals(row.get("skill"))
                && "speedBp".equals(row.get("key"))).findFirst().orElseThrow();
        assertTrue(((Number) speed.get("after")).longValue() > 0);
        var before = service.statSheet(USER, 1L, "FORAGE");
        assertEquals(((Map<?, ?>) before.get("bonus")).get("speedBp"), speed.get("before"));
        var result = service.wear(USER, 1L, "HEAD", 22L, null, null);
        assertEquals(result.get("power"), ((Map<?, ?>) preview.get("after")).get("power"));
        assertEquals(result.get("stats"), ((Map<?, ?>) preview.get("after")).get("stats"));
        var actual = service.statSheet(USER, 1L, "FORAGE");
        assertEquals(((Map<?, ?>) actual.get("bonus")).get("speedBp"), speed.get("after"));
        var resultStats = (Map<?, ?>) preview.get("after");
        assertEquals(((Map<?, ?>) before.get("combat")).get("maxHp"), ((Map<?, ?>) preview.get("before")).get("maxHp"));
        assertEquals(((Map<?, ?>) actual.get("combat")).get("maxHp"), resultStats.get("maxHp"));
        assertEquals(((Map<?, ?>) actual.get("combat")).get("mpMax"), resultStats.get("maxMp"));
        assertTrue(((Number) resultStats.get("maxHp")).longValue() > 0);
    }

    @Test
    void actionPreviewUsesTheSelectedOutfitWithoutEquippingOrSettling() {
        var current = worn("HEAD", 21L);
        var hat = gear(22L, "WORK_FORAGE_1", 2);
        hat.setQuality("RARE");
        when(players.selectOne(any())).thenReturn(player);
        when(skills.selectList(any())).thenReturn(List.of(skill("FORAGE", 141), skill("CRAFT", 76)));
        when(gears.selectList(any())).thenReturn(List.of(gear(21L, "STRAW_HAT", 0), hat));
        when(wear.selectList(any())).thenReturn(List.of(current));
        when(outfits.selectList(any())).thenReturn(List.of(loadout(1, "HEAD:WORK_FORAGE_1")));

        var base = service.actionPreview(USER, "G2_FORAGE_M140");
        var selected = service.actionPreview(USER, "G2_FORAGE_M140", 1);

        assertEquals(1, selected.get("loadoutIndex"));
        assertEquals(HomesteadConst.OFFLINE_CAP_HOURS, selected.get("capHours"));
        assertTrue((long) selected.get("perMs") < (long) base.get("perMs"));
        assertEquals(21L, current.getGearId());
        assertNull(player.getActionCode());
        assertThrows(BizException.class, () -> service.actionPreview(USER, "G2_FORAGE_M140", 2));
        verify(players, never()).selectByUserForUpdate(any());
        verify(players, never()).updateProgress(any());
        verify(wear, never()).update(any(), any());

        service.startAction(USER, 1L, "G2_FORAGE_M140", 1, 1, null);
        assertEquals(22L, current.getGearId());
        var applied = service.actionPreview(USER, "G2_FORAGE_M140");
        assertEquals(selected.get("perMs"), applied.get("perMs"));
        assertEquals(selected.get("bonusTotal"), applied.get("bonusTotal"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void autoPreviewTargetsTheWorkingSkillAndPreservesUnrelatedSlots() {
        var current = worn("HEAD", 22L);
        var body = worn("BODY", null);
        var forOtherSkill = gear(21L, "STRAW_HAT", 0);
        forOtherSkill.setAffixes("RARE:WOOD:700");
        var hat = gear(22L, "WORK_FORAGE_1", 2);
        hat.setQuality("RARE");
        var vest = gear(23L, "WORK_WOOD_1", 1);
        vest.setAffixes("RARE:GATHER:465");
        when(players.selectOne(any())).thenReturn(player);
        when(skills.selectList(any())).thenReturn(List.of(skill("FORAGE", 141), skill("WOOD", 76), skill("CRAFT", 76)));
        when(gears.selectList(any())).thenReturn(List.of(hat, forOtherSkill, vest));
        when(wear.selectList(any())).thenReturn(List.of(current, body));
        var plan = service.previewAutoWear(USER, "RARE", "FORAGE");
        assertEquals(1, ((List<?>) plan.get("changes")).size());
        var deltas = (List<Map<String, Object>>) plan.get("work");
        assertTrue(deltas.stream().anyMatch(d -> "FORAGE".equals(d.get("skill")) && "rareBp".equals(d.get("key"))));
        assertNull(body.getGearId());
        verify(wear, never()).update(any(), any());
        verify(players, never()).selectByUserForUpdate(any());
        assertThrows(BizException.class, () -> service.previewAutoWear(USER, "RARE", "UNKNOWN"));
        assertThrows(BizException.class, () -> service.previewAutoWear(USER, "UNKNOWN", "FORAGE"));

        var stamp = (String) plan.get("stamp");
        var stale = service.autoWear(USER, 1L, "RARE", "FORAGE", "stale", null);
        assertEquals(true, stale.get("gearPlanChanged"));
        assertNull(body.getGearId());
        var state = service.autoWear(USER, 1L, "RARE", "FORAGE", stamp, null);
        assertFalse(state.containsKey("gearPlanChanged"));
        assertEquals(22L, current.getGearId());
        assertEquals(23L, body.getGearId());
        var job = service.actionPreview(USER, "G2_FORAGE_M120");
        var details = (Map<String, com.ihomy.homestead.core.HomesteadBonus.Bonus>) job.get("bonusDetails");
        assertEquals(465, details.get("GEAR/WORK_WOOD_1").rareBp());
        assertEquals(0, details.get("GEAR/WORK_FORAGE_1").rareBp());
        assertTrue(details.get("GEAR/WORK_FORAGE_1").speedBp() > 0);
        var sheet = service.statSheet(USER, 1L, "FORAGE");
        var sources = (Map<String, com.ihomy.homestead.core.HomesteadBonus.Bonus>) sheet.get("sources");
        assertEquals(details.get("GEAR/WORK_WOOD_1"), sources.get("GEAR/WORK_WOOD_1"));
        assertEquals(details.get("GEAR/WORK_FORAGE_1"), sources.get("GEAR/WORK_FORAGE_1"));
        assertEquals(((Map<?, ?>) sheet.get("bonus")).get("efficiencyBp"),
                sources.values().stream().mapToInt(b -> b.efficiencyBp()).sum());
        for (String skill : List.of("", "TRADE", "CRAFT")) {
            var other = service.statSheet(USER, 1L, skill);
            var active = (Map<String, com.ihomy.homestead.core.HomesteadBonus.Bonus>) other.get("sources");
            assertEquals(0, active.values().stream().mapToInt(b -> b.rareBp()).sum());
            assertEquals(((Map<?, ?>) other.get("bonus")).get("speedBp"), active.values().stream().mapToInt(b -> b.speedBp()).sum());
        }
        assertTrue(((List<?>) service.previewAutoWear(USER, "RARE", "FORAGE").get("changes")).isEmpty());
    }

    @Test
    void workOutfitCanRecommendAToolAndNeverChasesWastedXp() {
        when(players.selectOne(any())).thenReturn(player);
        when(skills.selectList(any())).thenReturn(List.of(skill("WOOD", 150)));
        when(tools.selectList(any())).thenReturn(List.of(tool("T_WOOD", 3), tool("T_FORAGE", 6)));
        var hand = worn("WEAPON", null);
        when(wear.selectList(any())).thenReturn(List.of(hand));
        var plan = service.previewAutoWear(USER, "SPEED", "WOOD");
        assertEquals(1, ((List<?>) plan.get("changes")).size());
        assertTrue(((List<?>) service.previewAutoWear(USER, "XP", "WOOD").get("changes")).isEmpty());
        assertNull(hand.getToolCode());
        service.autoWear(USER, 1L, "SPEED", "WOOD", (String) plan.get("stamp"), null);
        assertEquals("T_WOOD", hand.getToolCode());
    }

    @Test
    void sheetUsesTheActualMasteryJobWhenShowingEfficiency() {
        when(players.selectOne(any())).thenReturn(player);
        when(skills.selectList(any())).thenReturn(List.of(skill("FORAGE", 141)));
        String work = "G2_FORAGE_M120";
        service.startAction(USER, 1L, work, 10, null, null);
        var sheet = service.statSheet(USER, 1L, "FORAGE");
        var reference = (Map<?, ?>) sheet.get("reference");
        assertEquals(true, reference.get("active"));
        assertEquals(120, reference.get("level"));
        assertEquals(service.actionPreview(USER, work).get("efficiencyBp"), ((Map<?, ?>) sheet.get("bonus")).get("efficiencyBp"));
    }

    @Test
    void previewRejectsAnotherPlayersItemAndTheWrongSlot() {
        when(gears.selectList(any())).thenReturn(List.of(gear(21L, "STRAW_HAT", 0)));
        assertThrows(BizException.class, () -> service.previewWear(USER, 97L, "HEAD"));
        assertThrows(BizException.class, () -> service.previewWear(USER, 21L, "BODY"));
        verify(players, never()).updateProgress(any());
    }

    @Test
    void previewMovesOneRingAndKeepsTheOtherSlot() {
        var left = worn("RING_A", 31L);
        var right = worn("RING_B", 32L);
        when(wear.selectList(any())).thenReturn(List.of(left, right));
        when(gears.selectList(any())).thenReturn(List.of(gear(31L, "CHEESE_RING", 0), gear(32L, "CHEESE_RING", 2),
                gear(33L, "CHEESE_RING", 4)));
        assertEquals(31L, service.previewWear(USER, 33L, "RING_A").get("currentId"));
        assertEquals(32L, service.previewWear(USER, 33L, "RING_B").get("currentId"));
        assertEquals(31L, left.getGearId());
        assertEquals(32L, right.getGearId());
    }

    @Test
    @SuppressWarnings("unchecked")
    void previewToolComparesTheSameHandWithoutWritingWear() {
        var hand = wornTool("WEAPON", "T_SMITH");
        when(tools.selectList(any())).thenReturn(List.of(tool("T_WOOD", 3), tool("T_SMITH", 2)));
        when(wear.selectList(any())).thenReturn(List.of(hand));

        var preview = service.previewWearTool(USER, "T_WOOD", "WEAPON");

        assertEquals("T_WOOD", preview.get("toolCode"));
        assertEquals("WEAPON", preview.get("slot"));
        assertEquals("T_SMITH", preview.get("currentTool"));
        assertNull(preview.get("currentId"));
        assertNotNull(preview.get("before"));
        assertNotNull(preview.get("after"));
        assertEquals("T_SMITH", hand.getToolCode());
        verify(players, never()).updateProgress(any());
        assertThrows(BizException.class, () -> service.previewWearTool(USER, "T_WOOD", "OFF_HAND"));
        assertThrows(BizException.class, () -> service.previewWearTool(USER, "T_MISSING", "WEAPON"));
    }

    @Test
    void statSheetUsesTheSameNumbersAsTheState() {
        when(gears.selectList(any())).thenReturn(List.of(gear(21L, "STRAW_HAT", 0)));
        when(wear.selectList(any())).thenReturn(List.of(worn("HEAD", 21L)));
        HomesteadBuff meal = new HomesteadBuff();
        meal.setUserId(USER);
        meal.setItemCode("BERRY_JAM");
        meal.setKind("SPEED");
        meal.setTarget("ALL");
        meal.setBp(1_000);
        meal.setExpireAt(LocalDateTime.now().plusHours(1));
        when(buffs.selectList(any())).thenReturn(List.of(meal));

        Map<String, Object> sheet = service.statSheet(USER, 1L, "");
        Map<String, Object> state = service.state(USER, 1L);

        @SuppressWarnings("unchecked")
        Map<String, Object> sheetBonus = (Map<String, Object>) sheet.get("bonus");
        @SuppressWarnings("unchecked")
        Map<String, Object> stateBonus = (Map<String, Object>) state.get("bonus");
        assertEquals(stateBonus.get("speedBp"), sheetBonus.get("speedBp"), "全局加成与状态快照同口径");
        assertTrue(((Number) sheetBonus.get("speedBp")).intValue() >= 1_000, "料理 10%(草帽已收窄到采集,只计全局加成)");
        assertEquals(state.get("power"), sheet.get("power"));

        Map<String, Object> hunt = service.statSheet(USER, 1L, "");
        @SuppressWarnings("unchecked")
        Map<String, Object> campaign = (Map<String, Object>) state.get("campaign");
        @SuppressWarnings("unchecked")
        Map<String, Object> combat = (Map<String, Object>) hunt.get("combat");
        assertEquals(campaign.get("maxHp"), combat.get("maxHp"), "战斗面板与副本口径一致");
        assertEquals(campaign.get("interval"), combat.get("interval"));
        assertEquals(campaign.get("critBp"), combat.get("critBp"));
    }

    @Test
    void carryingRequiresTheMatchingEquippedContainer() {
        when(gears.selectList(any())).thenReturn(List.of(gear(21L, "LUNCHBOX", 0), gear(22L, "WATER_SKIN", 0)));
        var food = new HomesteadItem();
        food.setItemCode("P2_FOOD_T1_1");
        food.setQty(8L);
        when(items.selectList(any())).thenReturn(List.of(food));
        var packed = List.of(new Slot(1, "P2_FOOD_T1_1", 3));
        assertThrows(BizException.class, () -> service.putCarry(USER, 1L, "FOOD", packed, null));
        when(wear.selectList(any())).thenReturn(List.of(worn("BOX", 21L)));

        var state = service.putCarry(USER, 1L, "FOOD", packed, null);
        assertEquals(1, carryBag(state, "FOOD").get("cap"));
        assertEquals(0, carryBag(state, "DRINK").get("cap"));
        assertEquals(5L, food.getQty());
        assertEquals(List.of(Map.of("slot", 1, "code", "P2_FOOD_T1_1", "qty", 3L)), carryBag(state, "FOOD").get("slots"));
        assertThrows(BizException.class, () -> service.putCarry(USER, 1L, "DRINK", List.of(new Slot(1, "P2_DRINK_T1_1", 1)), null));
    }

    @Test
    void removingContainerReturnsItsContentsAndPreservesTheOtherBag() {
        when(gears.selectList(any())).thenReturn(List.of(gear(21L, "LUNCHBOX", 0), gear(22L, "WATER_SKIN", 0)));
        when(wear.selectList(any())).thenReturn(List.of(worn("BOX", 21L), worn("SKIN", 22L)));
        when(carry.selectList(any())).thenReturn(List.of(carried(1, "FOOD", 1, "P2_FOOD_T1_1", 5),
                carried(2, "DRINK", 1, "P2_DRINK_T1_1", 3)));
        var state = service.wear(USER, 1L, "BOX", null, null, null);
        assertEquals(List.of(), carryBag(state, "FOOD").get("slots"));
        assertEquals(0, carryBag(state, "FOOD").get("cap"));
        assertEquals(List.of(Map.of("slot", 1, "code", "P2_DRINK_T1_1", "qty", 3L)), carryBag(state, "DRINK").get("slots"));
        var returned = ArgumentCaptor.forClass(HomesteadItem.class);
        verify(items).insert(returned.capture());
        assertEquals("P2_FOOD_T1_1", returned.getValue().getItemCode());
        assertEquals(5L, returned.getValue().getQty());
        verify(carry).deleteById(1L);
        verify(carry, never()).deleteById(2L);
    }

    @Test
    void legacyOverflowReturnsOnlyWhatFitsAndNeverConsumesTheReservedRest() {
        when(gears.selectList(any())).thenReturn(List.of(gear(22L, "WATER_SKIN", 0)));
        when(wear.selectList(any())).thenReturn(List.of(worn("SKIN", 22L)));
        var legacy = carried(1, "DRINK", 2, "P2_DRINK_T2_1", 5);
        var retained = carried(2, "DRINK", 1, "P2_DRINK_T1_1", 2);
        when(carry.selectList(any())).thenReturn(List.of(legacy, retained));
        var drink = new HomesteadItem();
        drink.setItemCode("P2_DRINK_T2_1");
        drink.setQty(HomesteadConst.MAX_ITEM_QTY - 2);
        when(items.selectList(any())).thenReturn(List.of(drink));

        var state = service.state(USER, 1L);
        assertEquals(1, carryBag(state, "DRINK").get("cap"));
        assertEquals(List.of(Map.of("slot", 1, "code", "P2_DRINK_T1_1", "qty", 2L)), carryBag(state, "DRINK").get("slots"));
        assertEquals(HomesteadConst.MAX_ITEM_QTY, drink.getQty());
        assertEquals(3L, legacy.getQty());
        verify(carry).updateById(legacy);
        assertThrows(BizException.class, () -> service.consume(USER, 1L, "P2_DRINK_T2_1", 1, true, null));
        assertThrows(BizException.class, () -> service.putCarry(USER, 1L, "DRINK", List.of(), null));
        assertFalse(service.startAction(USER, 1L, "HUNT_RABBIT", null).containsKey("carryUsed"));
        verify(buffs, never()).insert(any(HomesteadBuff.class));
        verify(carry, never()).deleteById(1L);

        drink.setQty(HomesteadConst.MAX_ITEM_QTY - 4);
        service.state(USER, 1L);
        assertEquals(HomesteadConst.MAX_ITEM_QTY - 1, drink.getQty());
        verify(carry).deleteById(1L);
        verify(carry, never()).deleteById(2L);
    }

    @ParameterizedTest
    @CsvSource({"EPIC,0,RARE,20,428,420", "RARE,20,EPIC,0,420,428", "LEGENDARY,1,EPIC,20,429,445",
            "EPIC,20,LEGENDARY,1,445,429"})
    void onlyTheMatchingContainerAmplifiesItsFoodOrDrink(String boxQuality, int boxEnhance, String skinQuality, int skinEnhance,
                                                          int foodBp, int drinkBp) {
        var box = gear(21L, "LUNCHBOX", boxEnhance);
        box.setQuality(boxQuality);
        var skin = gear(22L, "WATER_SKIN", skinEnhance);
        skin.setQuality(skinQuality);
        when(gears.selectList(any())).thenReturn(List.of(box, skin));
        when(wear.selectList(any())).thenReturn(List.of(worn("BOX", 21L), worn("SKIN", 22L)));
        when(carry.selectList(any())).thenReturn(List.of(carried(1, "FOOD", 1, "P2_FOOD_T1_1", 2),
                carried(2, "DRINK", 1, "P2_DRINK_T1_1", 2)));

        service.consume(USER, 1L, "P2_FOOD_T1_1", 1, true, null);
        service.consume(USER, 1L, "P2_DRINK_T1_1", 1, true, null);

        verify(buffs).insert(argThat((HomesteadBuff row) -> "P2_FOOD_T1_1".equals(row.getItemCode()) && row.getBp() == foodBp));
        verify(buffs).insert(argThat((HomesteadBuff row) -> "P2_DRINK_T1_1".equals(row.getItemCode()) && row.getBp() == drinkBp));
    }

    @Test
    void renewingAnExistingMealUsesTheCurrentServingSource() {
        var box = gear(21L, "LUNCHBOX", 0);
        box.setQuality("EPIC");
        when(gears.selectList(any())).thenReturn(List.of(box));
        when(wear.selectList(any())).thenReturn(List.of(worn("BOX", 21L)));
        when(carry.selectList(any())).thenReturn(List.of(carried(1, "FOOD", 1, "P2_FOOD_T1_1", 2)));
        var food = new HomesteadItem();
        food.setItemCode("P2_FOOD_T1_1");
        food.setQty(2L);
        when(items.selectList(any())).thenReturn(List.of(food));
        var active = new HomesteadBuff();
        active.setUserId(USER);
        active.setItemCode("P2_FOOD_T1_1");
        active.setKind("SPEED");
        active.setTarget("ALL");
        active.setBp(420);
        active.setExpireAt(LocalDateTime.now().plusMinutes(10));
        when(buffs.selectList(any())).thenReturn(List.of(active));

        service.consume(USER, 1L, "P2_FOOD_T1_1", 1, true, null);
        assertEquals(428, active.getBp());
        service.consume(USER, 1L, "P2_FOOD_T1_1", 1, false, null);
        assertEquals(420, active.getBp());
        verify(buffs, times(2)).updateById(active);
    }

    @Test
    void bagsAndTaskGearAreSavedAndRestoredWithTheLoadout() {
        when(gears.selectList(any())).thenReturn(List.of(gear(21L, "LUNCHBOX", 0), gear(22L, "WATER_SKIN", 0),
                gear(23L, "TASK_BADGE", 0)));
        when(wear.selectList(any())).thenReturn(List.of(worn("BOX", 21L), worn("SKIN", 22L), worn("TASK_BADGE", 23L)));
        when(outfits.selectList(any())).thenReturn(List.of());

        service.createLoadout(USER, 1L, null);

        ArgumentCaptor<HomesteadLoadout> saved = ArgumentCaptor.forClass(HomesteadLoadout.class);
        verify(outfits).insert(saved.capture());
        assertEquals("BOX:LUNCHBOX,SKIN:WATER_SKIN,TASK_BADGE:TASK_BADGE", saved.getValue().getPayload(),
                "行囊两袋与任务件也要进配装,不然换套就丢");

        // 身上全脱之后再应用这套:两袋与任务件要按快照还原
        when(wear.selectList(any())).thenReturn(List.of());
        HomesteadLoadout slot = saved.getValue();
        slot.setId(1L);
        slot.setSlotIndex(1);
        when(outfits.selectList(any())).thenReturn(List.of(slot));

        service.applyLoadout(USER, 1L, 1, null);

        // ensureRows 会为空格各插一行,这里只看被真填上装备的那几格
        ArgumentCaptor<HomesteadWear> restored = ArgumentCaptor.forClass(HomesteadWear.class);
        verify(wear, atLeastOnce()).insert(restored.capture());
        assertEquals(java.util.Set.of("BOX", "SKIN", "TASK_BADGE"),
                restored.getAllValues().stream().filter(row -> row.getGearId() != null)
                        .map(HomesteadWear::getSlotCode)
                        .collect(java.util.stream.Collectors.toSet()));
    }

    private static HomesteadCarry carried(long id, String bag, int slot, String code, long qty) {
        var row = new HomesteadCarry();
        row.setId(id);
        row.setUserId(USER);
        row.setBag(bag);
        row.setSlot(slot);
        row.setItemCode(code);
        row.setQty(qty);
        return row;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> carryBag(Map<String, Object> state, String bag) {
        Map<?, ?> carry = (Map<?, ?>) state.get("carry");
        var bags = (List<Map<String, Object>>) carry.get("bags");
        return bags.stream().filter(row -> bag.equals(row.get("bag"))).findFirst().orElseThrow();
    }

    private Map<String, Object> gearView(long id) {
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rows = (List<Map<String, Object>>) service.state(USER, 1L).get("gear");
        return rows.stream().filter(row -> Long.valueOf(id).equals(row.get("id"))).findFirst().orElseThrow();
    }

    private static HomesteadLoadout loadout(int index, String payload) {
        HomesteadLoadout row = new HomesteadLoadout();
        row.setId((long) index);
        row.setUserId(USER);
        row.setSlotIndex(index);
        row.setName("");
        row.setPayload(payload);
        return row;
    }

    private static HomesteadSkill skill(String code, int level) {
        var row = new HomesteadSkill();
        row.setUserId(USER);
        row.setSkillCode(code);
        row.setLevel(level);
        row.setXp(0L);
        return row;
    }

    private static HomesteadGear gear(Long id, String code, int enhance) {
        HomesteadGear row = new HomesteadGear();
        row.setId(id);
        row.setUserId(USER);
        row.setGearCode(code);
        row.setQuality(HomesteadConst.QUALITY_COMMON);
        row.setAffixes("");
        row.setEnhance(enhance);
        row.setWear(0);
        row.setWornLevel(0);
        row.setLocked(0);
        return row;
    }

    private static HomesteadWear worn(String slot, Long gearId) {
        HomesteadWear row = new HomesteadWear();
        row.setUserId(USER);
        row.setSlotCode(slot);
        row.setGearId(gearId);
        return row;
    }

    /** 工具也是装备:穿戴表里 gearId 为空、toolCode 有值 */
    private static HomesteadWear wornTool(String slot, String toolCode) {
        HomesteadWear row = worn(slot, null);
        row.setToolCode(toolCode);
        return row;
    }

    private static HomesteadTool tool(String code, int tier) {
        var row = new HomesteadTool();
        row.setUserId(USER);
        row.setToolCode(code);
        row.setTier(tier);
        return row;
    }
}
