package com.ihomy.garden.core;

import com.ihomy.garden.content.CropDef;
import com.ihomy.garden.content.CultivarDef;
import com.ihomy.garden.content.GardenContent;
import com.ihomy.garden.content.VariantDef;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 二期品种层单测(玩法稿 §5.2.2)。
 *
 * <p>品种层不是「再加 63 个物种」,而是**同物种下的园艺品种**:形态 / 用途 / 科 / 时长 /
 * 产量 / 土壤 / 温度 / 阶段全部继承父种,只允许三处覆写——季节倍率、售价、变体池子集。
 * 这组测试守的就是「继承是真的、覆写只在三处、池子只收窄不新增」三条,防止以后
 * 偷偷给品种加一个形态字段(那会让 200 种变成 200 个物种,图鉴与渲染都要重算)。
 */
class GardenCultivarTest {

    private final GardenContent content = new GardenContent();

    private List<CultivarDef> cultivars() {
        return content.cultivars();
    }

    @Test
    void 品种层规模_173种里63个品种110个基种() {
        assertEquals(63, cultivars().size(), "第七批收窄后品种 63 条(ENTRY 层)");
        assertEquals(110, content.crops().size() - cultivars().size(), "基种仍是 §5.2.2 补种后的 110");
        assertEquals(173, content.crops().size(), "合计 110 + 63 = 173(性状不是条目,另见 GardenTraitTest)");
        assertTrue(cultivars().stream().allMatch(c -> content.crop(c.code()) != null), "每条品种都要解析成作物");
    }

    @Test
    void 形态严格继承父种_只有季节售价与变体池可覆写() {
        for (CultivarDef cv : cultivars()) {
            CropDef p = content.crop(cv.parent());
            CropDef c = content.crop(cv.code());
            assertNotNull(p, cv.code() + " 父种要存在");
            assertNull(p.parentCode(), cv.parent() + " 父种自己不能再挂父种(品种层只有一层)");
            assertEquals(cv.code(), c.parentCode(), cv.code() + " 解析结果的 parent_code 要指回自己");
            assertEquals(p.use(), c.use(), cv.code() + " use 继承");
            assertEquals(p.form(), c.form(), cv.code() + " form 继承(零新增形态)");
            assertEquals(p.family(), c.family(), cv.code() + " 科继承(重茬判定跟父种走)");
            assertEquals(p.unlockStage(), c.unlockStage(), cv.code() + " 阶段继承(不另开解锁口)");
            assertEquals(p.durationHours(), c.durationHours(), cv.code() + " 时长继承");
            assertEquals(p.yieldMin(), c.yieldMin(), cv.code() + " 产量下限继承");
            assertEquals(p.yieldMax(), c.yieldMax(), cv.code() + " 产量上限继承");
            assertEquals(p.seasons(), c.seasons(), cv.code() + " 本命季继承");
            assertEquals(p.soilPreference(), c.soilPreference(), cv.code() + " 土壤偏好继承");
            assertEquals(p.soilCompatible(), c.soilCompatible(), cv.code() + " 土壤兼容继承");
            assertEquals(p.hardiness(), c.hardiness(), cv.code() + " 耐寒档继承");
            assertEquals(p.effectiveTempMinC(), c.effectiveTempMinC(), cv.code() + " 低温线继承");
            assertEquals(p.effectiveTempMaxC(), c.effectiveTempMaxC(), cv.code() + " 高温线继承");
            assertEquals(p.requiresFacility(), c.requiresFacility(), cv.code() + " 设施硬前置继承");
            assertFalse(c.firstPot(), cv.code() + " 品种不占「首盆」位(每阶每季的首盆由基种负责)");
            assertEquals(cv.name(), c.name(), cv.code() + " 名称取品种自己的");
            assertEquals(cv.outlet(), c.outlet(), cv.code() + " 独占出口取品种自己的");
            assertNotNull(content.parentOf(cv.code()), cv.code() + " parentOf 要能反查父种");
            assertNull(content.parentOf(cv.parent()), cv.parent() + " 父种的 parentOf 为 null");
        }
    }

    @Test
    void 售价围绕父种_50到300区间且为正() {
        for (CultivarDef cv : cultivars()) {
            CropDef p = content.crop(cv.parent());
            CropDef c = content.crop(cv.code());
            assertTrue(c.seedPrice() >= 1 && c.fruitPrice() >= 1, cv.code() + " 售价必须为正");
            assertTrue(c.seedPrice() >= p.seedPrice() * 0.5 && c.seedPrice() <= p.seedPrice() * 3.0,
                    cv.code() + " 种子价不在父种 [50%,300%]:" + c.seedPrice() + " vs " + p.seedPrice());
            assertTrue(c.fruitPrice() >= p.fruitPrice() * 0.5 && c.fruitPrice() <= p.fruitPrice() * 3.0,
                    cv.code() + " 果价不在父种 [50%,300%]:" + c.fruitPrice() + " vs " + p.fruitPrice());
            if (cv.seedPrice() != null) {
                assertEquals(cv.seedPrice().intValue(), c.seedPrice(), cv.code() + " 显式种子价要生效");
            } else {
                assertEquals(p.seedPrice(), c.seedPrice(), cv.code() + " 未写种子价 = 继承父种");
            }
            if (cv.fruitPrice() != null) {
                assertEquals(cv.fruitPrice().intValue(), c.fruitPrice(), cv.code() + " 显式果价要生效");
            }
        }
    }

    @Test
    void 季节倍率覆写只落在自己身上() {
        int overridden = 0;
        for (CultivarDef cv : cultivars()) {
            CropDef p = content.crop(cv.parent());
            CropDef c = content.crop(cv.code());
            if (cv.seasonMult() != null) {
                overridden++;
                assertEquals((int) Math.round(cv.seasonMult() * 100), c.seasonMultBp(),
                        cv.code() + " 显式季节倍率要生效");
            } else {
                assertEquals(p.seasonMultBp(), c.seasonMultBp(), cv.code() + " 未写季节倍率 = 继承父种");
            }
            assertEquals(p.offSeasonMultBp(), c.offSeasonMultBp(),
                    cv.code() + " 本轮不动逆季倍率(要改先加字段与校验)");
        }
        assertTrue(overridden >= 5, "至少有几个品种靠季节倍率做区分,否则「品种」只是一张价目表");
    }

    @Test
    void 变体池只收窄不新增_未声明位点完整继承() {
        VariantDef def = content.variants();
        for (CultivarDef cv : cultivars()) {
            Map<String, List<String>> parent = def.pools().get(cv.parent());
            Map<String, List<String>> pool = def.pools().get(cv.code());
            assertNotNull(parent, cv.parent() + " 父种要有变体池");
            assertNotNull(pool, cv.code() + " 品种要有变体池(解析时从父种复制)");
            assertEquals(parent.keySet(), pool.keySet(), cv.code() + " 位点集合与父种一致(不能只留一个位点)");
            for (Map.Entry<String, List<String>> e : pool.entrySet()) {
                String slot = e.getKey();
                List<String> values = e.getValue();
                List<String> parentValues = parent.get(slot);
                if (parentValues.isEmpty()) {
                    // 父种本来就没有这个位点(如多肉无花型):品种照抄空池,不算「收窄成空」
                    assertTrue(values.isEmpty(), cv.code() + " 父种无 " + slot + " 位点,品种不能凭空造出来");
                    continue;
                }
                assertFalse(values.isEmpty(), cv.code() + " 变体位点 " + slot + " 不能是空池");
                assertTrue(parentValues.containsAll(values),
                        cv.code() + " 变体位点 " + slot + " 出现父种池里没有的取值:" + values);
                if (cv.variantValues() == null || !cv.variantValues().containsKey(slot)) {
                    assertEquals(parentValues, values, cv.code() + " 未声明的位点必须完整继承父种池");
                } else {
                    assertEquals(cv.variantValues().get(slot), values,
                            cv.code() + " 声明了收窄的位点只保留允许取值");
                }
            }
        }
    }

    @Test
    void 品种码与名唯一_且不与基种撞名_每个都有出口() {
        Set<String> allCodes = new HashSet<>();
        Set<String> allNames = new HashSet<>();
        for (CropDef c : content.crops()) {
            assertTrue(allCodes.add(c.code()), "作物码重复:" + c.code());
            assertTrue(allNames.add(c.name()), "作物中文名重复:" + c.name());
            assertNotNull(c.outlet(), c.code() + " 缺 outlet");
            assertFalse(c.outlet().isBlank(), c.code() + " outlet 不能为空(§5.2.2 准入条件)");
        }
        for (CultivarDef cv : cultivars()) {
            assertTrue(cv.code().length() <= 20, cv.code() + " code 超出库列 crop_code 上限 20");
            assertTrue(cv.code().matches("[A-Z][A-Z0-9_]{1,19}"), cv.code() + " code 只许大写字母/数字/下划线");
            assertNotNull(content.cultivar(cv.code()), cv.code() + " cultivar(code) 要能命中");
        }
        assertNull(content.cultivar("TOMATO"), "基种不是品种,cultivar() 应为 null");
        assertNull(content.cultivar("NOPE"), "未知码应为 null");
    }

    @Test
    void 每季仍有首盆_品种不抢基种的首盆位() {
        for (String season : List.of("SPRING", "SUMMER", "AUTUMN", "WINTER")) {
            assertTrue(content.crops().stream().anyMatch(c -> c.firstPot() && c.seasons().contains(season)),
                    season + " 没有 first_pot 基种(建号第一盆的季节兜底)");
        }
        assertTrue(content.crops().stream().anyMatch(c -> c.firstPot() && c.unlockStage() == 1),
                "阶段 1 要有 first_pot 基种(建号当天给的第一盆)");
        assertTrue(content.cultivars().stream().noneMatch(cv -> {
            CropDef c = content.crop(cv.code());
            return c != null && c.firstPot();
        }), "品种不得占 first_pot 位");
    }

    @Test
    void 阶段解锁把品种一并带出来_商店集合按阶段扩张() {
        for (CultivarDef cv : cultivars()) {
            CropDef c = content.crop(cv.code());
            int stage = c.unlockStage();
            assertTrue(content.unlockedCrops(stage).stream().anyMatch(x -> x.code().equals(cv.code())),
                    cv.code() + " 到自己的阶段应出现在解锁集合");
            if (stage > 1) {
                assertFalse(content.unlockedCrops(stage - 1).stream().anyMatch(x -> x.code().equals(cv.code())),
                        cv.code() + " 上一阶段不该提前解锁");
            }
        }
        assertEquals(173, content.unlockedCrops(10).size(), "阶段 10 全表 173 个条目(性状不进商店)");
        assertTrue(content.unlockedCrops(1).size() < 173, "阶段 1 不该一次全开");
    }

    @Test
    void 图鉴阶段套装按173个条目展开() {
        Map<String, List<CropDef>> sets = GardenCodexSets.stageSets(content.crops());
        assertEquals(173, sets.values().stream().mapToInt(List::size).sum(), "阶段套装要覆盖全部 173 个条目");
        for (int stage = 1; stage <= 10; stage++) {
            assertTrue(sets.containsKey(String.valueOf(stage)), "阶段 " + stage + " 套装要有货");
        }
    }

    @Test
    void 规模统计与版本号_173种63品种27性状() {
        Map<String, Object> stats = content.cropStats();
        assertEquals(173, stats.get("crops"));
        assertEquals(63, stats.get("cultivars"));
        assertEquals(27, stats.get("traits"));
        assertEquals("64", String.valueOf(content.contentVersion().length()), "content_version 是 64 位 sha256");
        assertTrue(content.contentVersion().matches("[0-9a-f]{64}"), content.contentVersion());
        // 品种继承父种的 use,所以用途分布仍是基种的 食 48 / 赏 50 / 材 12 + 品种各自的继承量
        @SuppressWarnings("unchecked")
        Map<String, Integer> byUse = (Map<String, Integer>) stats.get("byUse");
        assertEquals(173, byUse.values().stream().mapToInt(Integer::intValue).sum());
        assertTrue(byUse.getOrDefault("FOOD", 0) >= 48, "食类不少于基种 48");
        assertTrue(byUse.getOrDefault("ORNAMENT", 0) >= 50, "赏类不少于基种 50");
        assertTrue(byUse.getOrDefault("MATERIAL", 0) >= 12, "材类不少于基种 12");
    }
}
