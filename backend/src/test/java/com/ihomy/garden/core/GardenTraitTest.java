package com.ihomy.garden.core;

import com.ihomy.garden.content.CropDef;
import com.ihomy.garden.content.GardenContent;
import com.ihomy.garden.content.HybridDef;
import com.ihomy.garden.content.TraitDef;
import com.ihomy.garden.content.VariantDef;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 性状层单测(第七批,玩法稿 §5.3 / §5.5.2)。
 *
 * <p>分类口径:同一物种、只是长相不同(颜色 / 叶纹 / 皮色 / 株型 / 大小)→ 只保留父种,
 * 长相差的走性状层;彻底变成另一种的才进品种层。这组测试守四条:
 * <ol>
 *   <li><b>性状不是条目</b>:不占种层 / 不进商店 / 不进阶段套装,分母恒 = 110 + 63 = 173;</li>
 *   <li><b>只挂物种</b>:父种是基种(不能再挂品种),且必须是某条杂交配方的子代(配得出来);</li>
 *   <li><b>价格与形态有据</b>:price_bp = 果价 / 父种果价,取值只收窄父种变体池、不新增形态;</li>
 *   <li><b>短码可解释</b>:T- 前缀与三位点码永不撞车,variant()/slotCode()/is() 三个出口口径一致。</li>
 * </ol>
 */
class GardenTraitTest {

    private final GardenContent content = new GardenContent();

    private List<TraitDef> traits() {
        return content.traits();
    }

    @Test
    void 性状规模_27条14物种且不占种层() {
        assertEquals(27, traits().size(), "性状 27 条(第七批从 90 条品种里收下来的「同种不同相」)");
        Set<String> species = new LinkedHashSet<>();
        Set<String> codes = new LinkedHashSet<>();
        for (TraitDef t : traits()) {
            species.add(t.parent());
            assertTrue(codes.add(t.code()), "性状码重复:" + t.code());
            assertTrue(t.code().matches("[A-Z][A-Z0-9_]{1,19}"), t.code() + " code 只许大写字母/数字/下划线");
            assertNotNull(t.name(), t.code() + " 缺中文名");
            assertFalse(t.name().isBlank(), t.code() + " 中文名不能为空");
            assertNotNull(t.outlet(), t.code() + " 缺 outlet(答不出和父种差在哪就不该存在)");
            assertFalse(t.outlet().isBlank(), t.code() + " outlet 不能为空");
            assertEquals("T-" + t.code(), t.variantCode(), t.code() + " 短码 = T-<code>");
            assertTrue(t.variantCode().length() <= 30, t.code() + " T- 短码超 garden_plot.variant 列宽 30");
        }
        assertEquals(14, species.size(), "性状覆盖 14 个物种");
        // 性状不是条目:不出现在 crops()(173 个条目)里,也不在品种表里
        Set<String> cropCodes = new LinkedHashSet<>();
        content.crops().forEach(c -> cropCodes.add(c.code()));
        for (TraitDef t : traits()) {
            assertFalse(cropCodes.contains(t.code()), t.code() + " 性状混进了种层(crops)");
            assertFalse(cropCodes.contains(t.variantCode()), t.variantCode() + " 性状短码混进了种层");
            assertNull(content.cultivar(t.code()), t.code() + " 性状不是品种");
        }
        assertEquals(173, content.crops().size(), "图鉴 / 商店分母仍是 110 + 63 = 173");
    }

    @Test
    void 性状只挂物种_且每个父种都配得出来() {
        Set<String> hybridChildren = new LinkedHashSet<>();
        HybridDef hybrids = content.hybrids();
        if (hybrids != null && hybrids.recipes() != null) {
            hybrids.recipes().forEach(r -> hybridChildren.add(r.child()));
        }
        for (TraitDef t : traits()) {
            CropDef parent = content.crop(t.parent());
            assertNotNull(parent, t.code() + " 父种不存在:" + t.parent());
            assertNull(parent.parentCode(), t.code() + " 不能挂在品种下(性状只挂物种):" + t.parent());
            assertNull(content.cultivar(t.parent()), t.parent() + " 是品种,不是物种");
            assertTrue(hybridChildren.contains(t.parent()),
                    t.code() + " 的物种没有任何杂交配方以它为子代 —— 这条性状永远配不出来");
        }
    }

    @Test
    void price_bp与果价比一致_并落在100到300() {
        for (TraitDef t : traits()) {
            CropDef parent = content.crop(t.parent());
            assertNotNull(t.priceBp(), t.code() + " 缺 price_bp");
            assertTrue(t.priceBp() >= 100 && t.priceBp() <= 300,
                    t.code() + " price_bp=" + t.priceBp() + " 超出可信范围 [100,300]");
            if (t.fruitPrice() != null && t.fruitPrice() > 0 && parent.fruitPrice() > 0) {
                int expected = Math.round(t.fruitPrice() * 100f / parent.fruitPrice());
                assertEquals(expected, t.priceBp().intValue(),
                        t.code() + " price_bp 与果价对不上(果 " + t.fruitPrice() + " / 父种 "
                                + parent.fruitPrice() + " → 应 " + expected + ")");
            }
        }
    }

    @Test
    void 变体取值只收窄父种池_不新增形态() {
        VariantDef def = content.variants();
        for (TraitDef t : traits()) {
            Map<String, List<String>> pool = def.pools().get(t.parent());
            assertNotNull(pool, t.parent() + " 父种要有变体池");
            if (t.variantValues() == null || t.variantValues().isEmpty()) {
                continue; // 株型 / 大小类性状没有位点明细(差异在名字里),合法
            }
            for (Map.Entry<String, List<String>> e : t.variantValues().entrySet()) {
                List<String> allowed = pool.get(e.getKey());
                assertNotNull(allowed, t.code() + " 的位点 " + e.getKey() + " 不在父种池里");
                assertFalse(e.getValue() == null || e.getValue().isEmpty(),
                        t.code() + " 位点 " + e.getKey() + " 给了空表");
                assertTrue(allowed.containsAll(e.getValue()),
                        t.code() + " 位点 " + e.getKey() + " 出现父种池里没有的取值:" + e.getValue());
            }
        }
    }

    @Test
    void 同物种内按码序_traitsOf顺序稳定() {
        Set<String> species = new LinkedHashSet<>();
        traits().forEach(t -> species.add(t.parent()));
        for (String s : species) {
            List<TraitDef> list = content.traitsOf(s);
            assertEquals(list.stream().map(TraitDef::code).sorted().toList(),
                    list.stream().map(TraitDef::code).toList(),
                    s + " 的性状没有按 code 序排列(杂交定型顺序会漂)");
        }
        List<String> succ = content.traitsOf("SUCCULENT").stream().map(TraitDef::code).toList();
        assertEquals(List.of("SUCC_PEACH", "SUCC_PEARL"), succ, "多肉的第一 / 第二条性状 = 桃蛋 / 紫珍珠");
        assertTrue(content.traitsOf("TOMATO").isEmpty(), "没有性状的物种 traitsOf 为空表");
    }

    @Test
    void traitOfVariant只认T前缀() {
        TraitDef peach = content.traitOfVariant("T-SUCC_PEACH");
        assertNotNull(peach, "T-SUCC_PEACH 要能反查性状");
        assertEquals("SUCC_PEACH", peach.code());
        assertNull(content.traitOfVariant("SGL-GRN-GRN"), "三位点普通变体不是性状");
        assertNull(content.traitOfVariant("GRN-WED-RED"), "三位点普通变体不是性状");
        assertNull(content.traitOfVariant("T-NOPE"), "未知性状码返回 null");
        assertNull(content.traitOfVariant(null));
        assertNull(content.traitOfVariant(""), "空串返回 null");
        assertTrue(GardenTrait.is("T-SUCC_PEACH"));
        assertFalse(GardenTrait.is("SGL-GRN-GRN"));
        assertFalse(GardenTrait.is(null));
        assertNull(content.trait("NOPE"));
    }

    @Test
    void variant把性状解释成展示变体_名字档位系数位点() {
        GardenVariant.Variant v = content.variant("T-SUCC_PEACH");
        assertEquals("T-SUCC_PEACH", v.code());
        assertEquals("桃蛋", v.name(), "展示名取性状名,不是父种名");
        assertEquals(GardenTrait.RARITY, v.rarity());
        assertEquals(GardenTrait.RARITY_NAME, v.rarityName());
        assertEquals(117, v.priceBp(), "卖价系数 = price_bp");
        assertEquals(1, v.parts().size(), "只声明了 COLOR 一个位点");
        GardenVariant.Part part = v.parts().get(0);
        assertEquals("COLOR", part.slot());
        assertEquals("RED", part.code());
        assertEquals("红", part.name(), "位点明细走变体码表的展示名");
        // 株型类性状没有位点明细,但名字 / 系数照常
        TraitDef upright = content.trait("ROSEMARY_UPRIGHT");
        assertNotNull(upright, "迷迭香直立型是株型类性状");
        GardenVariant.Variant rv = content.variant(upright.variantCode());
        assertEquals(upright.name(), rv.name());
        assertEquals(GardenTrait.RARITY, rv.rarity());
        assertTrue(rv.parts().isEmpty(), "株型类性状不拆位点");
    }

    @Test
    void slotCode把性状摊成三位点短码_杂交继承用() {
        VariantDef def = content.variants();
        String peach = GardenTrait.slotCode(content.trait("SUCC_PEACH"), def);
        assertEquals("x-x-RED", peach, "桃蛋只有 COLOR=RED,其余位点写 x");
        String pearl = GardenTrait.slotCode(content.trait("SUCC_PEARL"), def);
        assertEquals("x-GRN-x", pearl, "紫珍珠取叶纹第一个取值,没声明的位点写 x");
        // 展开后的码必须是合法三位点短码(三段、每段要么 x 要么在池里),否则杂交融合会错位
        String[] parts = peach.split("-", -1);
        assertEquals(3, parts.length, "展开结果固定三段");
        assertNull(GardenTrait.slotCode(null, def));
        assertNull(GardenTrait.slotCode(content.trait("SUCC_PEACH"), null));
    }

    @Test
    void 普通变体仍走原解释_与性状互不干扰() {
        GardenVariant.Variant normal = content.variant("SGL-GRN-GRN");
        assertEquals("SGL-GRN-GRN", normal.code());
        assertNotNull(normal.name());
        assertFalse(GardenTrait.RARITY.equals(normal.rarity()), "普通变体的档位不是 TRAIT");
        assertTrue(normal.priceBp() >= 100);
        GardenVariant.Variant missing = content.variant("x-x-RED");
        assertEquals("x-x-RED", missing.code(), "缺位点写成 x 的码照样能解释");
        // 未配置的短码退回 none(不凭空多给钱)
        GardenVariant.Variant none = content.variant("NOPE-NOPE-NOPE");
        assertNull(none.code(), "未知码 code 为 null");
        assertEquals(100, none.priceBp(), "未知码卖价系数 100");
    }

    @Test
    void 性状不进解锁集合与图鉴套装() {
        Set<String> unlocked = new LinkedHashSet<>();
        content.unlockedCrops(10).forEach(c -> unlocked.add(c.code()));
        assertEquals(173, unlocked.size(), "阶段 10 解锁集合 = 173 个条目");
        for (TraitDef t : traits()) {
            assertFalse(unlocked.contains(t.code()), t.code() + " 性状进了商店解锁集合");
            assertFalse(unlocked.contains(t.variantCode()), t.variantCode() + " 性状短码进了商店解锁集合");
        }
        Map<String, List<CropDef>> sets = GardenCodexSets.stageSets(content.crops());
        int setSize = sets.values().stream().mapToInt(List::size).sum();
        assertEquals(173, setSize, "阶段套装覆盖 173 个条目(性状只进变体层)");
        Map<String, Object> stats = content.cropStats();
        assertEquals(27, stats.get("traits"));
        assertEquals(173, stats.get("crops"));
    }
}
