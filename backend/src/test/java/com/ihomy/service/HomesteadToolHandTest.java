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
 * 工具要装在工作主手才生效:主手被武器占住时,工具与副手工具的加成都按已卸下处理。
 * 口径与纸娃娃一致——手位被占就只显示武器、不显示工具,所以加成也不该算。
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
            redis, mock(PointsService.class), new ObjectMapper());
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
    void toolCountsOnlyWhileTheWorkHandIsFree() {
        toolRows.add(tool("T_WOOD", 3));
        // 空手:拾柴斧 3 阶 = 400 × 3 = +12% 速度
        assertEquals(1200, toolRow().speedBp());

        wear("WEAPON", gear(1L, "STONE_KNIFE"));
        // 主手拿着武器:工具视为已卸下,加成整段消失
        assertNull(toolRow());
    }

    @Test
    void offhandToolIsOffWhenOffHandOrTwoHandedWeaponTakesIt() {
        toolRows.add(tool("OFF_GATHER", 1));
        // 主手单手武器、副手空着:副手工具 +2% 多收(采集副手给 YIELD)
        wear("WEAPON", gear(1L, "STONE_KNIFE"));
        assertEquals(200, offhandRow().yieldBp());

        // 主手换双手弓:副手被一起占掉,副手工具不生效
        wearRows.clear();
        wear("WEAPON", gear(2L, "APPRENTICE_BOW"));
        assertNull(offhandRow());
    }

    @SuppressWarnings("unchecked")
    private Map<String, HomesteadBonus.Bonus> bonusRows() {
        return (Map<String, HomesteadBonus.Bonus>) service.actionPreview(USER, "PICK_TWIG").get("bonusRows");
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

    private void wear(String slot, HomesteadGear gear) {
        HomesteadWear row = new HomesteadWear();
        row.setUserId(USER);
        row.setSlotCode(slot);
        row.setGearId(gear.getId());
        wearRows.add(row);
    }
}
