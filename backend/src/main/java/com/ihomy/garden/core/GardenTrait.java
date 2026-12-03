package com.ihomy.garden.core;

import com.ihomy.garden.content.TraitDef;
import com.ihomy.garden.content.VariantDef;

import java.util.ArrayList;
import java.util.List;

/**
 * 性状层纯函数(第七批,玩法稿 §5.3 / §5.5.2)。
 *
 * <p><b>性状 = 同一物种的另一种长相</b>,不是新作物:它不占图鉴「种」层、不进商店、不由播种 roll
 * 池产出。一条性状最终落在地块的 {@code garden_plot.variant} 上,短码形如 {@code T-SUCC_PEACH}
 * ——前缀 {@code T-} 与三位变体码永不撞码,读的时候整株按「性状」解释,不再拆三位点。
 *
 * <p>三个出口都在这一个文件里:
 * <ol>
 *   <li>{@link #describe} 把性状还原成展示用 {@link GardenVariant.Variant}(名字 / 卖价系数 / 位点明细);</li>
 *   <li>{@link #slotCode} 把性状摊成三位点短码——<b>带性状的亲本也能把长相传给子代</b>,
 *       否则杂交时亲本写的是 {@code T-xxx},按 {@code -} 拆位会拆成 {@code T}/{@code xxx},一位都对不上;</li>
 *   <li>{@link #is} 判定一个短码是性状还是普通变体(三个调用点统一用它,不各自 startsWith)。</li>
 * </ol>
 * <p>档位口径:{@link #RARITY} 是性状自己的档位名,不与常见 / 少见 / 稀有混用——性状没有「运气」,
 * 它只由杂交配出、由扦插复制。
 */
public final class GardenTrait {

    /** 性状档位码(不是变体三档之一;图鉴「首次变体」按「非常见」判,性状算) */
    public static final String RARITY = "TRAIT";
    public static final String RARITY_NAME = "性状";

    private GardenTrait() {
    }

    /** 是否性状短码(前缀 T-,见 {@link TraitDef#CODE_PREFIX}) */
    public static boolean is(String variantCode) {
        return variantCode != null && variantCode.startsWith(TraitDef.CODE_PREFIX);
    }

    /** 性状 → 展示用变体:名字取性状名,卖价系数取 price_bp,位点明细取 variant_values(多个取值用 / 连写) */
    public static GardenVariant.Variant describe(TraitDef trait, VariantDef def) {
        if (trait == null) {
            return GardenVariant.Variant.none();
        }
        List<GardenVariant.Part> parts = new ArrayList<>();
        if (def != null && def.slots() != null && trait.variantValues() != null) {
            for (VariantDef.Slot slot : def.slots()) {
                List<String> values = trait.variantValues().get(slot.code());
                if (values == null || values.isEmpty()) {
                    continue;
                }
                List<String> labels = new ArrayList<>();
                for (String v : values) {
                    if (def.valueRarity(slot.code(), v) != null) {
                        labels.add(def.valueName(slot.code(), v));
                    }
                }
                String first = values.get(0);
                parts.add(new GardenVariant.Part(slot.code(), slot.name(), first, String.join("/", labels),
                        def.valueRarity(slot.code(), first)));
            }
        }
        int bp = trait.priceBp() == null ? 100 : trait.priceBp();
        return new GardenVariant.Variant(trait.variantCode(), trait.name(), RARITY, RARITY_NAME, bp,
                List.copyOf(parts));
    }

    /**
     * 性状 → 三位点短码(杂交继承用):该性状声明过的位点写它的第一个取值,没声明的位点写 x。
     *
     * <p>只取第一个取值是刻意的:性状的多个取值(如珍珠吊兰的绿 / 白叶纹)是「这一种长相的两种画法」,
     * 继承时给它一位就够,沿位点顺序选值不会漂移。
     */
    public static String slotCode(TraitDef trait, VariantDef def) {
        if (trait == null || def == null || def.slots() == null) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < def.slots().size(); i++) {
            VariantDef.Slot slot = def.slots().get(i);
            if (i > 0) {
                sb.append('-');
            }
            List<String> values = trait.variantValues() == null ? null : trait.variantValues().get(slot.code());
            sb.append(values == null || values.isEmpty() ? GardenVariant.MISSING : values.get(0));
        }
        return sb.toString();
    }
}
