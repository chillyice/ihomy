package com.ihomy.garden.core;

import com.ihomy.garden.GardenConst;
import com.ihomy.garden.content.CropDef;
import com.ihomy.garden.content.GardenContent;
import com.ihomy.garden.content.HybridDef;
import com.ihomy.garden.content.SkillDefs;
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
 * P4 繁殖单测(玩法稿 §5.5 扦插 / §5.5.2 定向杂交与属性融合)。
 *
 * <p>守四件:
 * <ol>
 *   <li><b>配方自洽</b>:38 条配方的双亲都存在、阶段相容、子代不高于双亲最高阶(不许绕过解锁阶梯);</li>
 *   <li><b>融合确定性</b>:同亲本同子代永远同一结果(A 先挑、B 挑 A 没占的位点);</li>
 *   <li><b>池约束</b>:子代池里没有的取值一律不继承(否则「标着双瓣却全绿」);</li>
 *   <li><b>技能可见</b>:live=true 的节点分期必须 ≤ 本期开放上限(否则技能面板永远看不到扦插/杂交)。</li>
 * </ol>
 */
class GardenP4Test {

    private final GardenContent content = new GardenContent();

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
                    "LEAFY", Map.of("FOLIAGE", List.of("GRN", "WED"))));

    // ---------- 配方自洽 ----------

    @Test
    void 杂交配方三十八条且阶段相容() {
        HybridDef def = content.hybrids();
        assertNotNull(def, "hybrids.json 必须加载");
        assertNotNull(def.rules(), "规则表缺失则内容校验应当已拒绝启动");
        assertEquals(38, def.recipes().size(), "38 条配方(第六批 28 + 第七批补 10:让 14 个有性状的物种都配得出来)");

        HybridDef.Rules r = def.rules();
        assertEquals(1, r.parentFruit(), "每条配方每种亲本果实 1 枚");
        assertEquals(15, r.coins(), "默认 15 园币");
        assertEquals(1, r.inheritSlotsPerParent(), "每个亲本最多贡献 1 个位点");
        assertEquals(120, r.hybridPriceBp(), "子代固定卖价 ×1.2(不吃季节与节气事件)");
        assertEquals(0, r.maxChildStageOverParent(), "子代不得高于双亲最高阶(不许跳过解锁阶梯)");

        Set<String> codes = new HashSet<>();
        int stageFive = 0;
        for (HybridDef.Recipe recipe : def.recipes()) {
            assertTrue(codes.add(recipe.code()), "配方码重复:" + recipe.code());
            assertEquals(2, recipe.parents().size(), recipe.code() + " 必须恰好两个亲本");
            assertFalse(recipe.parents().get(0).equals(recipe.parents().get(1)),
                    recipe.code() + " 双亲不能是同一种");
            CropDef pa = content.crop(recipe.parents().get(0));
            CropDef pb = content.crop(recipe.parents().get(1));
            CropDef child = content.crop(recipe.child());
            assertNotNull(pa, recipe.code() + " 亲本 A 不存在");
            assertNotNull(pb, recipe.code() + " 亲本 B 不存在");
            assertNotNull(child, recipe.code() + " 子代不存在");
            assertTrue(GardenHybrid.crossable(def, pa, pb),
                    recipe.code() + " 双亲阶段不相容:" + pa.unlockStage() + " × " + pb.unlockStage());
            assertTrue(child.unlockStage()
                            <= Math.max(pa.unlockStage(), pb.unlockStage()) + r.maxChildStageOverParent(),
                    recipe.code() + " 子代阶(" + child.unlockStage() + ")高于双亲最高阶,成了跳过阶梯的捷径");
            assertTrue(def.coinsOf(recipe) >= 0, recipe.code() + " 成本不能为负");
            if (pa.unlockStage() == 5 || pb.unlockStage() == 5) {
                stageFive++;
                assertEquals(5, pa.unlockStage(), recipe.code() + " 五阶亲本只许配五阶");
            }
        }
        assertTrue(stageFive >= 2, "五阶作物之间应留有配方(否则五阶自交无意义),实际 " + stageFive);
        assertNull(content.hybrid("NOPE"), "未知配方码返回 null(服务层转 404)");
    }

    @Test
    void 亲本兼容规则表() {
        HybridDef def = content.hybrids();
        HybridDef.Rules r = def.rules();
        assertTrue(def.parentsCompatible(2, 2), "同阶段可交");
        assertTrue(def.parentsCompatible(2, 3), "跨 1 阶段可交");
        assertFalse(def.parentsCompatible(2, 4), "跨 2 阶段不可交");
        assertTrue(def.parentsCompatible(5, 5), "五阶与五阶可交");
        assertFalse(def.parentsCompatible(5, 4), "五阶只与五阶可交(五阶作物不能回配低阶)");
        assertFalse(def.parentsCompatible(1, 5), "一阶 × 五阶不可交");
    }

    // ---------- 融合 ----------

    @Test
    void 融合确定性_A先挑_B挑剩下的位点() {
        String base = "SGL-GRN-PNK";
        String a = "PND-GRN-RED";
        String b = "DBL-WED-BLU";
        String once = GardenHybrid.fuse(base, a, b, crop("FLOWER"), DEF, 1);
        String twice = GardenHybrid.fuse(base, a, b, crop("FLOWER"), DEF, 1);
        assertEquals(once, twice, "同一对亲本 + 同一子代必须永远同一结果(不用随机源)");
        assertEquals("PND-WED-PNK", once,
                "A 先挑走花型(PND),B 只能挑 A 没占的叶纹(WED);花色留在子代自己的 roll 上");
    }

    @Test
    void 池里没有的取值不继承() {
        // 观叶子代没有花型/花色池:父本带来的 PND 与 RED 一律丢掉
        String out = GardenHybrid.fuse("x-GRN-x", "PND-WED-PNK", null, crop("LEAFY"), DEF, 2);
        assertEquals("x-WED-x", out, "只有叶纹能继承,而且必须是子代池里的值:" + out);
    }

    @Test
    void 缺位与空亲本不参与继承() {
        // 父本短码里的 x 是缺位,不许把它当值传给子代
        String out = GardenHybrid.fuse("SGL-GRN-PNK", "x-GRN-x", null, crop("FLOWER"), DEF, 3);
        assertEquals("SGL-GRN-PNK", out, "亲本没有变体时子代保持自己的 roll");
        assertEquals("SGL-GRN-PNK",
                GardenHybrid.fuse("SGL-GRN-PNK", "DBL-WED-BLU", null, crop("FLOWER"), DEF, 0),
                "slotsPerParent=0 = 不融合");
    }

    @Test
    void 融合不新增子代池外的组合() {
        CropDef flower = crop("FLOWER");
        for (long seed = 0; seed < 30; seed++) {
            String base = GardenVariant.roll(seed + 1, 0, flower, DEF).code();
            String fused = GardenHybrid.fuse(base, "PND-WED-BLU", "DBL-VGT-RED", flower, DEF, 1);
            GardenVariant.Variant back = GardenVariant.describe(fused, DEF);
            assertEquals(3, back.parts().size(), "融合后仍是三个位点:" + fused);
            assertEquals(fused, back.code(), "融合结果必须能被 describe 原样还原:" + fused);
        }
    }

    @Test
    void 可继承清单按位点分组() {
        List<GardenHybrid.Inheritable> list =
                GardenHybrid.inheritable("PND-GRN-RED", "DBL-WED-BLU", crop("FLOWER"), DEF);
        assertEquals(3, list.size(), "三个位点都能继承");
        assertEquals("FLOWER_FORM", list.get(0).slot());
        assertTrue(list.get(0).fromA().contains("PND"));
        assertTrue(list.get(0).fromB().contains("DBL"));
        assertEquals("COLOR", list.get(2).slot());

        List<GardenHybrid.Inheritable> leafy =
                GardenHybrid.inheritable("PND-GRN-RED", null, crop("LEAFY"), DEF);
        assertEquals(1, leafy.size(), "观叶子代只列出叶纹一层");
        assertEquals("FOLIAGE", leafy.get(0).slot());
    }

    // ---------- 技能可见 ----------

    @Test
    void live技能节点的分期不超过本期开放上限() {
        for (SkillDefs.SkillTreeDef tree : content.skillTrees()) {
            for (SkillDefs.SkillNodeDef node : tree.nodes()) {
                if (!node.live()) {
                    continue;
                }
                assertTrue(releaseRank(node.release()) <= GardenConst.RELEASE_MAX,
                        node.code() + " live=true 但分期 " + node.release()
                                + " 超过本期开放上限 P" + GardenConst.RELEASE_MAX
                                + "(面板会把它藏起来,玩家永远学不到)");
            }
        }
        SkillDefs.SkillNodeDef duiqin = content.skillTrees().stream()
                .flatMap(t -> t.nodes().stream())
                .filter(n -> "DUIQIN".equals(n.code())).findFirst().orElse(null);
        assertNotNull(duiqin, "繁 · 对亲 必须在技能表里");
        assertEquals(List.of("BEISUI"), duiqin.prereq(), "对亲挂在保种之后");
        assertEquals(2, duiqin.prereqMin().get("BEISUI"), "保种要到 2 级才开对亲(二阶节点)");
    }

    // ---------- 工具 ----------

    private static int releaseRank(String release) {
        if (release == null || release.length() < 2 || release.charAt(0) != 'P') {
            return Integer.MAX_VALUE;
        }
        try {
            return Integer.parseInt(release.substring(1));
        } catch (NumberFormatException e) {
            return Integer.MAX_VALUE;
        }
    }

    /** 只用到 code 与 family;其余字段给能跑通的中性值 */
    private static CropDef crop(String code) {
        return new CropDef(code, code, "ORNAMENT", "POT", 1, 24, 1, 1, 10, 10,
                List.of("SPRING", "SUMMER", "AUTUMN", "WINTER"), 1.0, 0.5,
                List.of("POT"), List.of("POT"), "NORMAL",
                null, null, false, null, null, null, "ASTERACEAE");
    }
}
