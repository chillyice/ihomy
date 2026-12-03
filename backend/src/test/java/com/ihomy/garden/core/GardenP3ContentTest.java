package com.ihomy.garden.core;

import com.ihomy.garden.content.AchievementFile;
import com.ihomy.garden.content.CodexDef;
import com.ihomy.garden.content.CropDef;
import com.ihomy.garden.content.GardenContent;
import com.ihomy.garden.content.RecipeDef;
import com.ihomy.garden.content.ToolDef;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * P3 内容契约单测(玩法稿 §13 工具 / §14 材料链与食谱 / §4.3 图鉴 / §15.4 成就)。
 *
 * <p>GardenContent 启动时已经会拒绝坏内容,这里守的是**改动不会悄悄破掉的结构约定**:
 * 工具升级链必须 1..max 连续(中间缺一级就永远升不上去)、工具加成只放大自己那一处、
 * 食谱任何一条都必须有 effect(NONE 也要显式写)、bp 方向(加成 ≥100 / 设施折价 ≤100)、
 * use 写作物 use、成就 18 条不重名、里程碑按天数递增且奖励可解析。
 */
class GardenP3ContentTest {

    private final GardenContent content = new GardenContent();

    // ---------- 工具 ----------

    @Test
    void 工具升级链连续且只放大自己那一处() {
        List<ToolDef> tools = content.tools();
        assertEquals(3, tools.size(), "P1 三件工具:洒水壶 / 营养土 / 剪刀");
        Set<String> effects = new HashSet<>();
        for (ToolDef t : tools) {
            assertTrue(t.maxLevel() >= 2 && t.maxLevel() <= 5, t.code() + " 等级上限应在 2..5");
            assertTrue(t.perLevelBp() > 0, t.code() + " 每级加成必须为正");
            assertEquals(100, t.bpAt(0), t.code() + " 出厂等级不加成");
            assertEquals(100 + t.perLevelBp() * t.maxLevel(), t.bpAt(t.maxLevel()), t.code() + " 满级系数");
            assertEquals(100 + t.perLevelBp(), t.bpAt(1), t.code() + " 一级系数");
            // 升级链:to_level 恰好是 1..max 各一次(缺一级就永远升不上去,重复一级会收两次钱)
            assertEquals(t.maxLevel(), t.upgrades().size(), t.code() + " 升级档数应等于等级上限");
            int expect = 1;
            int lastCoins = 0;
            for (ToolDef.Upgrade u : t.upgrades()) {
                assertEquals(expect++, u.toLevel(), t.code() + " 升级档必须从 1 起连续");
                assertTrue(u.coins() > 0, t.code() + " 升级要花钱");
                assertTrue(u.coins() >= lastCoins, t.code() + " 升级费不递减(越升越贵)");
                lastCoins = u.coins();
                assertTrue(u.items() == null || u.items().values().stream().allMatch(q -> q > 0),
                        t.code() + " 材料数量必须为正");
            }
            effects.add(t.effect());
        }
        assertEquals(Set.of("WATER_BP", "FERTILIZE_BP", "YIELD_BP"), effects,
                "三件工具各管一处:浇水 / 施肥 / 产量,不许重复接管同一处");
    }

    // ---------- 材料链与食谱 ----------

    @Test
    void 每条食谱都显式写effect且方向正确() {
        RecipeDef.Effect facility = null;
        int buffed = 0;
        for (RecipeDef r : allRecipes()) {
            RecipeDef.Effect e = r.effect();
            assertNotNull(e, r.code() + " 必须显式写 effect(NONE 也要写,静默缺省等于玩家白花食材)");
            if (!e.hasBuff()) {
                continue;
            }
            buffed++;
            assertTrue(e.hours() > 0, r.code() + " 生效的增益必须有截止时间");
            if ("FACILITY_BP".equals(e.kind())) {
                facility = e;
                continue;
            }
            if (!"COOLDOWN_MIN".equals(e.kind())) {
                assertTrue(e.magnitudeBp() > 100 && e.magnitudeBp() <= 150,
                        r.code() + " 加成必须落在 (100, 150]:" + e.magnitudeBp());
            }
        }
        assertTrue(buffed >= 10, "16 道食谱里绝大多数应带短效增益");
        assertNotNull(facility, "亚麻布那条设施折价必须在");
        assertTrue(facility.magnitudeBp() < 100,
                "设施折价是价格乘子(75 = 建造费 ×0.75),与加成方向相反");
    }

    @Test
    void 材料链三层都能被真实作物解析() {
        Set<String> crops = new HashSet<>();
        content.crops().forEach(c -> crops.add(c.code()));
        Set<String> produced = new HashSet<>();
        allRecipes().forEach(r -> {
            if (r.output() != null && r.output().item() != null) {
                produced.add(r.output().item());
            }
        });
        assertEquals(5, produced.size(), "四条材料规则产出 5 种物品(花汁 / 花露 / 纤维 / 干花束 + 驱虫剂 §8.2)");
        for (RecipeDef r : allRecipes()) {
            for (RecipeDef.Input in : r.inputs()) {
                if (in.item() != null) {
                    assertTrue(crops.contains(in.item()) || produced.contains(in.item()),
                            r.code() + " 的输入 " + in.item() + " 既不是作物也不是可产物品");
                }
            }
        }
        // 精炼吃花汁:材料链是有序的,花汁必须先能榨出来
        RecipeDef refine = content.recipes().byCode("REFINE_NECTAR");
        assertNotNull(refine);
        assertTrue(refine.inputs().stream().anyMatch(i -> "FLOWER_JUICE".equals(i.item())));
    }

    @Test
    void scope带use时写作物use() {
        for (RecipeDef r : allRecipes()) {
            RecipeDef.Effect e = r.effect();
            if (e != null && "USE".equals(e.scope())) {
                // 服务层直接拿 e.use() 和 crop.use() 比;内容若写 ORNAMENTAL 就永远匹配不上
                assertTrue(Set.of("FOOD", "ORNAMENT", "MATERIAL").contains(e.use()),
                        r.code() + " scope=USE 的 use 必须是作物 use(FOOD/ORNAMENT/MATERIAL)");
                assertNotNull(cropUseOf(e.use()), r.code() + " 内容表里应存在该用途的作物");
            }
        }
    }

    @Test
    void 材料规则与食谱共用查找但只有食谱能成家传() {
        // POST /garden/craft 两条路都收:材料规则(榨花/精炼/取纤维)与食谱。
        // 之前的守卫写成 `byCode==null || !isRecipe` → 材料永远 400「没有这道菜/这个做法」,
        // 材料链第一环就断,后面的精炼与需要材料的工具升级全部够不着 —— 这里钉住两条路都通。
        for (RecipeDef m : content.recipes().materials()) {
            RecipeDef found = content.recipes().byCode(m.code());
            assertNotNull(found, "材料规则必须能被 byCode 找到:" + m.code());
            assertEquals(m.code(), found.code());
            assertFalse(content.recipes().isRecipe(m.code()),
                    m.code() + " 是材料规则,不该被当成食谱(家传两态只对食谱)");
        }
        for (RecipeDef r : content.recipes().recipes()) {
            assertTrue(content.recipes().isRecipe(r.code()), r.code() + " 是食谱");
        }
        assertNull(content.recipes().byCode("NOPE"), "未知码返回 null(服务层转 400)");
    }

    // ---------- 图鉴 ----------

    @Test
    void 图鉴三层阈值成序且子帽不越总帽() {
        CodexDef def = content.codex();
        assertNotNull(def);
        int initial = def.tiers().initial();
        int familiar = def.tiers().familiar();
        int manual = def.tiers().manual();
        assertTrue(initial < familiar && familiar < manual);
        assertNull(def.tierOf(0), "没收获过没有层");
        assertEquals("INITIAL", def.tierOf(initial));
        assertEquals("FAMILIAR", def.tierOf(familiar));
        assertEquals("MANUAL", def.tierOf(manual));
        assertEquals("MANUAL", def.tierOf(manual + 50), "超过手记阈值仍是手记,不掉层");
        assertTrue(def.cropCapBp() + def.variantCapBp() + def.setCapBp() >= def.totalCapBp(),
                "三层子帽之和要够到总帽,否则总帽是空话");
        assertEquals(3300, def.totalCapBp(), "玩法稿 §4.3 硬顶 +33%");
        assertEquals("CHENGTAO", def.setRequiresSkill(), "套装层必须挂在「册 · 成套」上");
    }

    // ---------- 成就与里程碑 ----------

    @Test
    void 成就十八条四组不重名() {
        AchievementFile file = content.achievements();
        assertNotNull(file);
        assertEquals(18, file.achievements().size(), "§15.4 成就 18 条");
        Set<String> codes = new HashSet<>();
        Set<String> groups = new HashSet<>();
        for (AchievementFile.Achievement a : file.achievements()) {
            assertTrue(codes.add(a.code()), "成就码重复:" + a.code());
            groups.add(a.group());
            assertFalse(a.name() == null || a.name().isBlank(), a.code() + " 缺名字");
            assertFalse(a.target() == null || a.target().isBlank(), a.code() + " 缺目标文案");
        }
        assertEquals(Set.of("开端", "收藏", "家庭", "坚持"), groups, "四组固定");
    }

    @Test
    void 里程碑按天数递增且奖励可解析() {
        AchievementFile file = content.achievements();
        List<AchievementFile.Milestone> ms = file.milestones();
        assertEquals(8, ms.size(), "§4.4 七档 + 365");
        int last = 0;
        Set<String> codes = new HashSet<>();
        for (AchievementFile.Milestone m : ms) {
            assertTrue(codes.add(m.code()), "里程碑码重复:" + m.code());
            assertTrue(m.days() > last, "里程碑必须按天数递增(否则面板倒序、领取顺序错乱)");
            last = m.days();
            assertNotNull(m.reward(), m.code() + " 缺奖励");
            if ("SEED".equals(m.reward().kind())) {
                assertNotNull(content.crop(m.reward().crop()), m.code() + " 奖励种子作物不存在");
            } else {
                assertFalse(m.reward().item() == null || m.reward().item().isBlank(),
                        m.code() + " 奖励物品码为空");
            }
            assertEquals(m, file.milestone(m.code()), "按码反查必须命中同一条");
        }
        assertEquals(365, last, "最后一档 365 天");
        assertNull(file.milestone("NOPE"), "未知码返回 null(服务层转 400)");
    }

    // ---------- 工具方法 ----------

    private List<RecipeDef> allRecipes() {
        List<RecipeDef> out = new java.util.ArrayList<>();
        out.addAll(content.recipes().materials());
        out.addAll(content.recipes().recipes());
        return out;
    }

    private CropDef cropUseOf(String use) {
        return content.crops().stream().filter(c -> use.equals(c.use())).findFirst().orElse(null);
    }
}
