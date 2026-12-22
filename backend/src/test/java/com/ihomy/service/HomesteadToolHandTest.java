package com.ihomy.service;

import com.ihomy.entity.HomesteadGear;
import com.ihomy.entity.HomesteadPlayer;
import com.ihomy.entity.HomesteadSkill;
import com.ihomy.entity.HomesteadTool;
import com.ihomy.entity.HomesteadWear;
import com.ihomy.homestead.content.HomesteadContent;
import com.ihomy.homestead.core.HomesteadBonus;
import com.ihomy.mapper.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * 工具也是装备:穿在手位格(wear.tool_code)上才生效,和武器同格互斥。
 * 没穿在格上的工具只是一件存货,不参与加成;主手拿武器时该格放不了工具。
 */
class HomesteadToolHandTest {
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
            mock(HomesteadQuestStateMapper.class), mock(HomesteadQuestMetaMapper.class),
            mock(HomesteadQuestExchangeMapper.class),
            mock(HomesteadApprenticeMapper.class), mock(HomesteadWeeklyMapper.class), redis, mock(PointsService.class), new ObjectMapper());
    private final HomesteadPlayer player = new HomesteadPlayer();
    private final List<HomesteadWear> wearRows = new ArrayList<>();
    private final List<HomesteadGear> gearRows = new ArrayList<>();
    private final List<HomesteadTool> toolRows = new ArrayList<>();

    @BeforeEach
    void loadPlayer() {
        player.setUserId(USER);
        player.setLastSettleAt(LocalDateTime.now());
        player.setCoins(1000L);
        when(players.selectOne(any())).thenReturn(player);
        when(players.selectByUserForUpdate(USER)).thenReturn(player);
        when(skills.selectList(any())).thenReturn(List.of(skill("WOOD")));
        when(items.selectList(any())).thenReturn(List.of());
        when(tools.selectList(any())).thenReturn(toolRows);
        when(gears.selectList(any())).thenReturn(gearRows);
        when(wear.selectList(any())).thenReturn(wearRows);
        when(outfits.selectList(any())).thenReturn(List.of());
        when(rareStats.selectList(any())).thenReturn(List.of());
        when(players.settlementRows(eq(USER), any())).thenAnswer(call -> new HomesteadPlayerMapper.SettlementRows(
                skills.selectList(null), items.selectList(null), toolRows, wearRows,
                List.of(), List.of(), outfits.selectList(null), List.of(), List.of(),
                List.of(), List.of(), rareStats.selectList(null)));
    }

    @Test
    void toolCountsOnlyWhileItIsWornOnTheMainHand() {
        toolRows.add(tool("T_WOOD", 3));
        // 没穿在格上:只是存货,不生效
        assertNull(toolRow());

        // 穿到工作主手:拾柴斧 3 阶 = 400 × 3 = +12% 速度
        wearTool("WEAPON", "T_WOOD");
        assertEquals(1200, toolRow().speedBp());

        // 主手换成武器:同格互斥,工具让位,加成整段消失
        wearRows.clear();
        wearGear("WEAPON", gear(1L, "STONE_KNIFE"));
        assertNull(toolRow());
    }

    @Test
    void offhandToolCountsOnlyWhileItIsWorn() {
        toolRows.add(tool("OFF_GATHER", 1));
        // 做出来了但没穿:不生效
        assertNull(offhandRow());

        // 穿在副手格:采集副手 +2% 多收
        wearTool("OFF_HAND", "OFF_GATHER");
        assertEquals(200, offhandRow().yieldBp());

        // 主手换双手弓:副手被一起占掉,副手工具不生效
        wearRows.clear();
        wearGear("WEAPON", gear(2L, "APPRENTICE_BOW"));
        assertNull(offhandRow());
    }

    @SuppressWarnings("unchecked")
    private Map<String, HomesteadBonus.Bonus> bonusRows() {
        return (Map<String, HomesteadBonus.Bonus>) service.actionPreview(USER, "G2_WOOD_T1_A").get("bonusRows");
    }

    private HomesteadBonus.Bonus toolRow() {
        return bonusRows().get("TOOL");
    }

    private HomesteadBonus.Bonus offhandRow() {
        return bonusRows().get("OFFHAND");
    }

    private HomesteadSkill skill(String code) {
        HomesteadSkill row = new HomesteadSkill();
        row.setSkillCode(code);
        row.setLevel(10);
        return row;
    }

    private HomesteadTool tool(String code, int tier) {
        HomesteadTool row = new HomesteadTool();
        row.setUserId(USER);
        row.setToolCode(code);
        row.setTier(tier);
        row.setEnhance(0);
        row.setWear(0);
        row.setWornLevel(0);
        row.setCrowned(0);
        return row;
    }

    private HomesteadGear gear(long id, String code) {
        HomesteadGear row = new HomesteadGear();
        row.setId(id);
        row.setUserId(USER);
        row.setGearCode(code);
        row.setQuality("COMMON");
        row.setEnhance(0);
        row.setWear(0);
        row.setWornLevel(0);
        gearRows.add(row);
        return row;
    }

    private void wearGear(String slot, HomesteadGear gear) {
        HomesteadWear row = new HomesteadWear();
        row.setUserId(USER);
        row.setSlotCode(slot);
        row.setGearId(gear.getId());
        wearRows.add(row);
    }

    private void wearTool(String slot, String toolCode) {
        HomesteadWear row = new HomesteadWear();
        row.setUserId(USER);
        row.setSlotCode(slot);
        row.setToolCode(toolCode);
        wearRows.add(row);
    }
}
