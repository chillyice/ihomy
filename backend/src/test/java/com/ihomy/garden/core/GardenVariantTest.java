package com.ihomy.garden.core;

import com.ihomy.garden.content.CropDef;
import com.ihomy.garden.content.VariantDef;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 变体 roll 单测(玩法稿 §5.3)。
 *
 * <p>守三条:确定性(同地块同茬恒定)、植物学约束(池里没有的位点永远不出)、保底(每 N 茬至少一个少见以上)。
 * 全部整数运算,不取随机源与时钟,所以断言可以写死数值。
 */
class GardenVariantTest {

    private static final VariantDef.Slot FORM = new VariantDef.Slot("FLOWER_FORM", "花型", List.of(
            new VariantDef.Value("SGL", "单瓣", "COMMON"),
            new VariantDef.Value("DBL", "重瓣", "UNCOMMON"),
            new VariantDef.Value("PND", "垂瓣", "RARE")));
    private static final VariantDef.Slot FOLIAGE = new VariantDef.Slot("FOLIAGE", "叶纹", List.of(
            new VariantDef.Value("GRN", "全绿", "COMMON"),
            new VariantDef.Value("WED", "白边", "UNCOMMON"),
            new VariantDef.Value("VGT", "斑叶", "RARE")));
    private static final VariantDef.Slot COLOR = new VariantDef.Slot("COLOR", "花色", List.of(
            new VariantDef.Value("PNK", "粉", "COMMON"),
            new VariantDef.Value("RED", "红", "UNCOMMON"),
            new VariantDef.Value("BLU", "蓝", "RARE")));

    private static final VariantDef DEF = new VariantDef(
            List.of(FORM, FOLIAGE, COLOR),
            List.of(new VariantDef.Rarity("COMMON", "常见", 75, 100),
                    new VariantDef.Rarity("UNCOMMON", "少见", 20, 130),
                    new VariantDef.Rarity("RARE", "稀有", 5, 180)),
            5,
            Map.of("FLOWER", Map.of("FLOWER_FORM", List.of("SGL", "DBL", "PND"),
                            "FOLIAGE", List.of("GRN", "WED", "VGT"),
                            "COLOR", List.of("PNK", "RED", "BLU")),
                    "LEAFY", Map.of("FOLIAGE", List.of("GRN", "WED")),
                    // 天竺葵那种:花型位点只有少见以上(植物学约束,§5.3.2)
                    "FANCY", Map.of("FLOWER_FORM", List.of("DBL", "PND"),
                            "FOLIAGE", List.of("GRN", "WED"),
                            "COLOR", List.of("PNK", "RED")),
                    "PLAIN", Map.of("FOLIAGE", List.of("GRN"), "COLOR", List.of("PNK"))));

    /** 只用到 code 与 family;其余字段给能跑通的中性值 */
    private static CropDef crop(String code) {
        return new CropDef(code, code, "ORNAMENT", "POT", 1, 24, 1, 1, 10, 10,
                List.of("SPRING", "SUMMER", "AUTUMN", "WINTER"), 1.0, 0.5,
                List.of("POT"), List.of("POT"), "NORMAL",
                null, null, false, null, null, null, "ASTERACEAE");
    }

    @Test
    void 同地块同茬恒定_换茬换样() {
        CropDef c = crop("FLOWER");
        GardenVariant.Variant a = GardenVariant.roll(7L, 0, c, DEF);
        GardenVariant.Variant b = GardenVariant.roll(7L, 0, c, DEF);
        assertEquals(a.code(), b.code(), "同一茬两次 roll 必须一样(否则刷新页面就变样)");
        assertNotNull(a.rarity());

        // 顺带看换茬:同一地块不同茬,至少有一个位点会变(种子含茬序号)
        boolean changed = false;
        for (int k = 1; k < 12 && !changed; k++) {
            changed = !GardenVariant.roll(7L, k, c, DEF).code().equals(a.code());
        }
        assertTrue(changed, "茬序号进种子,连种十茬总该换个样子");
    }

    @Test
    void 不同地块互不相同_但不是必然() {
        String first = GardenVariant.roll(1L, 0, crop("FLOWER"), DEF).code();
        boolean differs = false;
        for (long id = 2; id <= 20 && !differs; id++) {
            differs = !GardenVariant.roll(id, 0, crop("FLOWER"), DEF).code().equals(first);
        }
        assertTrue(differs, "地块 id 也进种子,20 块地里总该有不同的");
    }

    @Test
    void 池里没有的位点永远不出() {
        GardenVariant.Variant leafy = GardenVariant.roll(3L, 0, crop("LEAFY"), DEF);
        assertNull(leafy.parts().stream().filter(p -> "FLOWER_FORM".equals(p.slot())).findFirst().orElse(null));
        assertTrue(leafy.parts().stream().allMatch(p -> "FOLIAGE".equals(p.slot())),
                "观叶作物没有花型位点,一条都不许出");
        assertTrue(leafy.code().startsWith(GardenVariant.MISSING + "-"),
                "缺位用 x 占位(不能用 '-',那是位点分隔符):实际 " + leafy.code());
    }

    @Test
    void 首位缺位也能按位反查回同一株() {
        // 番茄那种:没有花型位点,短码 x-GRN-PUR 必须能被 describe 还原
        CropDef leafy = crop("LEAFY");
        for (int k = 0; k < 30; k++) {
            GardenVariant.Variant rolled = GardenVariant.roll(5L, k, leafy, DEF);
            String[] tokens = rolled.code().split("-", -1);
            assertEquals(3, tokens.length, "短码段数恒等于位点数:实际 " + rolled.code());
            assertEquals(GardenVariant.MISSING, tokens[0], "首位缺位必须是 x:实际 " + rolled.code());
            GardenVariant.Variant back = GardenVariant.describe(rolled.code(), DEF);
            assertEquals(rolled.parts(), back.parts(), "第 " + k + " 茬 " + rolled.code() + " 反查丢了位点");
            assertEquals(rolled.rarity(), back.rarity(), "档位必须随位点一起还原");
            assertEquals(rolled.priceBp(), back.priceBp(), "卖价系数必须随档位一起还原");
        }
        // 历史 '-' 码(首版写法)不许把整株打成空:只降级,不炸
        assertEquals(2, GardenVariant.describe("-GRN-PNK", DEF).parts().size());
    }

    @Test
    void 全常见池不会标成稀有_也不会触发保底() {
        CropDef plain = crop("PLAIN");
        for (int k = 0; k < 40; k++) {
            GardenVariant.Variant v = GardenVariant.roll(11L, k, plain, DEF);
            assertEquals(GardenVariant.COMMON, v.rarity(), "池里只有常见,掷到稀有也要降级(不许假稀有)");
            assertEquals(100, v.priceBp());
        }
        assertEquals(GardenVariant.COMMON, GardenVariant.maxTier(plain, DEF));
        assertTrue(GardenVariant.canBeCommon(plain, DEF));
    }

    @Test
    void 池里没有常见取值的作物永远不是常见档() {
        // 天竺葵 / 绣球 / 火龙果的现实版:花型位点只有少见以上 ⇒ 画出来就永远不便宜
        CropDef fancy = crop("FANCY");
        assertFalse(GardenVariant.canBeCommon(fancy, DEF), "花型位点没有常见值,整株不可能常见");
        boolean sawRare = false;
        for (int k = 0; k < 60; k++) {
            GardenVariant.Variant v = GardenVariant.roll(3L, k, fancy, DEF);
            assertNotEquals(GardenVariant.COMMON, v.rarity(), "第 " + k + " 茬标成常见,与画出来的花型矛盾");
            assertTrue(v.priceBp() >= 130, "永远不是常见档,价也就不该按 100% 给");
            assertEquals(v.priceBp(), GardenVariant.describe(v.code(), DEF).priceBp(),
                    "播种时定的档与收获时反查的档必须一致(不许定价漂移)");
            sawRare |= GardenVariant.RARE.equals(v.rarity());
        }
        assertTrue(sawRare, "60 茬里至少一次稀有(垂瓣权重 5% 的合理下界)");
        assertEquals(GardenVariant.RARE, GardenVariant.maxTier(fancy, DEF));
    }

    @Test
    void 播种定型与收获反查同口径() {
        CropDef c = crop("FLOWER");
        for (int k = 0; k < 120; k++) {
            GardenVariant.Variant rolled = GardenVariant.roll(21L, k, c, DEF);
            GardenVariant.Variant back = GardenVariant.describe(rolled.code(), DEF);
            assertEquals(rolled.rarity(), back.rarity(), "第 " + k + " 茬:收获按 " + back.rarity()
                    + " 计价,播种却标 " + rolled.rarity());
            assertEquals(rolled.priceBp(), back.priceBp());
        }
    }

    @Test
    void 保底五茬之内必有一个少见以上() {
        CropDef c = crop("FLOWER");
        int run = 0;
        for (int k = 0; k < 400; k++) {
            GardenVariant.Variant v = GardenVariant.roll(5L, k, c, DEF);
            run = GardenVariant.COMMON.equals(v.rarity()) ? run + 1 : 0;
            assertTrue(run < 5, "第 " + k + " 茬出现连续 5 次常见,保底失效(guarantee_every=5)");
        }
    }

    @Test
    void 卖价系数按档位() {
        assertEquals(100, DEF.priceBpOf(GardenVariant.COMMON));
        assertEquals(130, DEF.priceBpOf(GardenVariant.UNCOMMON));
        assertEquals(180, DEF.priceBpOf(GardenVariant.RARE));
        assertEquals(100, DEF.priceBpOf("NOT_A_TIER"), "未知档不外扩");

        CropDef c = crop("FLOWER");
        boolean sawUncommon = false;
        for (int k = 0; k < 60; k++) {
            GardenVariant.Variant v = GardenVariant.roll(9L, k, c, DEF);
            if (GardenVariant.UNCOMMON.equals(v.rarity())) {
                sawUncommon = true;
                assertEquals(130, v.priceBp());
                assertEquals("少见", v.rarityName());
            }
        }
        assertTrue(sawUncommon, "60 茬里至少出一次少见(20% 权重的合理下界)");
    }

    @Test
    void 短码能原样还原成展示信息() {
        CropDef c = crop("FLOWER");
        GardenVariant.Variant v = GardenVariant.roll(4L, 2, c, DEF);
        GardenVariant.Variant back = GardenVariant.describe(v.code(), DEF);
        assertEquals(v.code(), back.code());
        assertEquals(v.name(), back.name());
        assertEquals(v.rarity(), back.rarity());
        assertEquals(v.priceBp(), back.priceBp());
        assertEquals(v.parts().size(), back.parts().size());
        // 名字用「·」拼位点值,前端可直接显示
        assertTrue(v.name().contains("·") || v.parts().size() == 1);
    }

    @Test
    void 还原对脏数据宽容() {
        assertNull(GardenVariant.describe(null, DEF).code());
        assertNull(GardenVariant.describe("", DEF).code());
        assertEquals(100, GardenVariant.describe("XXX-YYY-ZZZ", DEF).priceBp(), "码表里没有的值一律当无变体");
        assertEquals(100, GardenVariant.describe("DBL-GED-PNK", null).priceBp(), "规则表缺失不崩");
        // 老地块 variant 为 NULL:收获时按 100 计价,不会凭空多给钱
        assertEquals(100, GardenVariant.describe(null, DEF).priceBp());
        assertNotEquals("", GardenVariant.roll(1L, 0, crop("FLOWER"), DEF).code());
    }
}
