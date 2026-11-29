package com.ihomy.garden.core;

import com.ihomy.garden.content.CropDef;
import com.ihomy.garden.content.VariantDef;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 变体 roll 纯函数(玩法稿 §5.3)。
 *
 * <p>三个约束一起决定这一株长什么样:
 * <ol>
 *   <li><b>确定性</b>:种子 = 地块 id + 该地块<b>累计收获茬数</b>。同一株刷新页面不变样,重算也不变;</li>
 *   <li><b>植物学约束</b>:取值只能从本作物的池里挑(§5.3.2 逐作物声明),没有花型的作物永远不出花型;</li>
 *   <li><b>保底</b>:同一作物每 N 次收获至少一个「少见以上」——按「往前数 N-1 茬全是常见」判定,
 *       历史档位由同一个纯函数回放得出,不需要额外存状态。</li>
 * </ol>
 *
 * <p>全程整数运算,无随机源、不取时钟(与 core 的确定性规定一致)。
 */
public final class GardenVariant {

    public static final String COMMON = "COMMON";
    public static final String UNCOMMON = "UNCOMMON";
    public static final String RARE = "RARE";

    /**
     * 短码里「本作物没有这个位点」的占位(如番茄没有花型 → {@code x-GRN-PUR})。
     *
     * <p><b>不能用 '-'</b>:'-' 本身就是位点分隔符,首/中位点缺位会写出 {@code --GRN-PUR} 这种
     * 拆出来多一段的码,{@link #describe} 按位对不齐,整株退化回 100bp。取值码恒为 3 位大写字母,
     * 所以小写单字母 {@code x} 永不会与真值冲突。
     */
    public static final String MISSING = "x";

    private GardenVariant() {
    }

    /** 单个位点的取值 */
    public record Part(String slot, String slotName, String code, String name, String rarity) {
    }

    /** 一株的变体:短码 + 展示名 + 档位 + 卖价系数 + 三位点明细 */
    public record Variant(String code, String name, String rarity, String rarityName, int priceBp,
                          List<Part> parts) {

        public static Variant none() {
            return new Variant(null, null, COMMON, "常见", 100, List.of());
        }
    }

    /**
     * 播种时定型:按 (地块 id, 已收茬数) 回放历史档位 → 当前档位(含保底)→ 每个位点在本档池里取值。
     *
     * <p><b>档位口径 = 这一株实际画出来的最高档</b>(与 {@link #describe} 同一套算法),所以
     * 「种下说常见、收获按稀有给钱」这种漂移不可能出现。天竺葵 / 绣球 / 火龙果的池里没有任何
     * 常见取值(§5.3.2 植物学约束),它们自然永远不是常见档——这是内容事实,不是缺陷。
     *
     * @param harvestCount 这块地已累计收获的茬数(播种时为 garden_plot.harvest_count);< 0 视作 0
     */
    public static Variant roll(long plotId, int harvestCount, CropDef crop, VariantDef def) {
        if (crop == null || def == null || def.slots() == null || def.slots().isEmpty()) {
            return Variant.none();
        }
        int upto = Math.max(0, harvestCount);
        int consecutiveCommon = 0;
        Variant current = Variant.none();
        for (int k = 0; k <= upto; k++) {
            current = at(plotId, k, crop, def, consecutiveCommon);
            if (k < upto) {
                // 回放:数「当前已连续几茬是常见」,保底要用(与成品的档位同口径)
                consecutiveCommon = COMMON.equals(current.rarity()) ? consecutiveCommon + 1 : 0;
            }
        }
        return current;
    }

    /** 第 k 茬的成品;consecutiveCommon = 此前已连续几茬是常见(保底判定用) */
    private static Variant at(long plotId, int k, CropDef crop, VariantDef def, int consecutiveCommon) {
        String tier = effectiveTier(rollTier(plotId, k, crop, def), crop, def);
        if (COMMON.equals(tier) && def.guaranteeEvery() > 0
                && consecutiveCommon >= def.guaranteeEvery() - 1 && hasTier(crop, UNCOMMON, def)) {
            tier = UNCOMMON; // 保底:这一茬至少给一个少见
        }

        List<Part> parts = new ArrayList<>();
        List<String> codes = new ArrayList<>();
        List<String> names = new ArrayList<>();
        int index = 0;
        for (VariantDef.Slot slot : def.slots()) {
            List<String> pool = def.pool(crop.code(), slot.code());
            String value = pickValue(plotId, k, slot.code(), pool, tier, index, def);
            if (value == null) {
                codes.add(MISSING);
                index++;
                continue;
            }
            parts.add(new Part(slot.code(), slot.name(), value, def.valueName(slot.code(), value),
                    def.valueRarity(slot.code(), value)));
            codes.add(value);
            names.add(def.valueName(slot.code(), value));
            index++;
        }
        String top = topRarity(parts, def);
        return new Variant(String.join("-", codes), String.join("·", names), top,
                def.rarityName(top), def.priceBpOf(top), List.copyOf(parts));
    }

    /** 一株的档位 = 各位点里最高的那一档(取最高不会虚低;虚高已被 effectiveTier 与池子封住) */
    private static String topRarity(List<Part> parts, VariantDef def) {
        List<String> order = def.rarityOrder();
        String top = COMMON;
        for (Part p : parts) {
            int i = order.indexOf(p.rarity());
            if (i > order.indexOf(top)) {
                top = p.rarity();
            }
        }
        return top;
    }

    /**
     * 把落库的变体短码(如 DBL-GED-PNK)还原成展示用的 Variant:名字 / 档位 / 卖价系数 / 位点明细。
     * <p>播种时已经把结果冻结进 garden_plot.variant,读的时候只做反查、不重掷——重掷会因为
     * harvest_count 在收获后 +1 而漂移。缺位点写成 {@link #MISSING}({@code x}),按位对齐;
     * 空串/历史 '-' 码也照旧跳过,不让整株变空。
     */
    public static Variant describe(String code, VariantDef def) {
        if (code == null || code.isBlank() || def == null || def.slots() == null) {
            return Variant.none();
        }
        String[] codes = code.split("-", -1);
        List<Part> parts = new ArrayList<>();
        List<String> names = new ArrayList<>();
        int i = 0;
        for (VariantDef.Slot slot : def.slots()) {
            String v = i < codes.length ? codes[i] : null;
            i++;
            if (v == null || v.isBlank() || MISSING.equals(v)) {
                continue;
            }
            String rarity = def.valueRarity(slot.code(), v);
            if (rarity == null) {
                continue; // 码表里没有(旧码 / 配错):跳过这一位,不让整株变空
            }
            parts.add(new Part(slot.code(), slot.name(), v, def.valueName(slot.code(), v), rarity));
            names.add(def.valueName(slot.code(), v));
        }
        if (parts.isEmpty()) {
            return Variant.none();
        }
        String top = topRarity(parts, def);
        return new Variant(code, String.join("·", names), top, def.rarityName(top),
                def.priceBpOf(top), List.copyOf(parts));
    }

    /**
     * 第 k 茬的档位(未做「本作物能否达到」降级)。纯函数,回放历史与当次判定共用同一实现。
     */
    public static String rollTier(long plotId, int k, CropDef crop, VariantDef def) {
        int total = def.totalWeight();
        if (total <= 0 || def.rarity() == null || def.rarity().isEmpty()) {
            return COMMON;
        }
        int r = pick(seedOf(plotId, k, 0x5EED), total);
        int acc = 0;
        for (VariantDef.Rarity rarity : def.rarity()) {
            acc += Math.max(0, rarity.weight());
            if (r < acc) {
                return rarity.code();
            }
        }
        return def.rarity().get(def.rarity().size() - 1).code();
    }

    /**
     * 把「掷到的档」落到本作物真能出的档:池里没有稀有值时降到能出的最高档。
     * 例如棕榈只有「全绿 + 绿」,掷到稀有也只会是常见——否则会出现「标着稀有却全绿」的假稀有。
     */
    public static String effectiveTier(String tier, CropDef crop, VariantDef def) {
        List<String> order = def.rarityOrder();
        int want = order.indexOf(tier);
        if (want < 0) {
            want = 0;
        }
        for (int i = want; i >= 0; i--) {
            if (hasTier(crop, order.get(i), def)) {
                return order.get(i);
            }
        }
        // 连常见都没有(内容配错):退到本作物能出的最低档
        for (String t : order) {
            if (hasTier(crop, t, def)) {
                return t;
            }
        }
        return COMMON;
    }

    /** 本作物的池里有没有这个档的取值 */
    public static boolean hasTier(CropDef crop, String tier, VariantDef def) {
        if (crop == null || def == null) {
            return false;
        }
        for (VariantDef.Slot slot : def.slots()) {
            for (String v : def.pool(crop.code(), slot.code())) {
                if (tier.equals(def.valueRarity(slot.code(), v))) {
                    return true;
                }
            }
        }
        return false;
    }

    /** 本作物这条池能出的最高档(全是常见 = COMMON) */
    public static String maxTier(CropDef crop, VariantDef def) {
        List<String> order = def.rarityOrder();
        for (int i = order.size() - 1; i >= 0; i--) {
            if (hasTier(crop, order.get(i), def)) {
                return order.get(i);
            }
        }
        return COMMON;
    }

    /**
     * 本作物能不能出「常见档」——每个非空位点都得有常见取值。
     *
     * <p>只要有一个位点只有少见以上(天竺葵的球 / 垂瓣、绣球的球 / 绣球、火龙果的红皮 / 白心),
     * 这一株画出来就永远不是常见档;棕榈的位点全是常见,所以永远是常见档。内容自检用它报清单,
     * 不当作错误——这是 §5.3.2 植物学约束的正常结果。
     */
    public static boolean canBeCommon(CropDef crop, VariantDef def) {
        if (crop == null || def == null || def.slots() == null) {
            return false;
        }
        boolean any = false;
        for (VariantDef.Slot slot : def.slots()) {
            List<String> pool = def.pool(crop.code(), slot.code());
            if (pool == null || pool.isEmpty()) {
                continue;
            }
            boolean hasCommon = false;
            for (String v : pool) {
                hasCommon |= COMMON.equals(def.valueRarity(slot.code(), v));
            }
            if (!hasCommon) {
                return false;
            }
            any = true;
        }
        return any;
    }

    /** 该档在本作物上取到的全部取值(画「这个池能出什么」用) */
    public static Set<String> valuesAt(CropDef crop, String tier, VariantDef def) {
        Set<String> out = new LinkedHashSet<>();
        for (VariantDef.Slot slot : def.slots()) {
            for (String v : def.pool(crop.code(), slot.code())) {
                if (tier.equals(def.valueRarity(slot.code(), v))) {
                    out.add(slot.code() + ":" + v);
                }
            }
        }
        return out;
    }

    // ---------- 内部 ----------

    /**
     * 单个位点取值:先在本档的候选里挑;本档没有(该位点池子小,如只有全绿)就往下退到最近的档,
     * 仍为空(该作物没有这个位点,如绿萝没有花型)返回 null。
     */
    private static String pickValue(long plotId, int k, String slotCode, List<String> pool,
                                    String tier, int slotIndex, VariantDef def) {
        if (pool == null || pool.isEmpty()) {
            return null;
        }
        List<String> order = def.rarityOrder();
        int want = order.indexOf(tier);
        if (want < 0) {
            want = 0;
        }
        for (int i = want; i >= 0; i--) {
            List<String> hits = new ArrayList<>();
            for (String v : pool) {
                if (order.get(i).equals(def.valueRarity(slotCode, v))) {
                    hits.add(v);
                }
            }
            if (!hits.isEmpty()) {
                return hits.get(pick(seedOf(plotId, k, slotCode.hashCode() * 31L + slotIndex), hits.size()));
            }
        }
        return pool.get(pick(seedOf(plotId, k, slotCode.hashCode()), pool.size()));
    }

    /** 种子:(地块 id, 茬序号, 盐) 混成一个 long —— 换茬换值、同茬恒定 */
    private static long seedOf(long plotId, int k, long salt) {
        long z = plotId * 0x9E3779B97F4A7C15L + (long) k * 0xC2B2AE3D27D4EB4FL + salt;
        return mix(z);
    }

    private static long mix(long z) {
        z += 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    private static int pick(long seed, int bound) {
        if (bound <= 1) {
            return 0;
        }
        return (int) Math.floorMod(seed, (long) bound);
    }
}
