package com.ihomy.homestead.core;

import com.ihomy.homestead.content.EquipmentDef;
import com.ihomy.homestead.content.RarityDef;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 装备合并纯函数(计划 §3.4.1,横向同格合并):
 * <ul>
 *   <li>属性取两版并集、同名取高 —— 不做相加,也不乘额外系数;</li>
 *   <li>品质取两件输入里较高的一档;</li>
 *   <li>强化 {@code floor(max(输入强化) × 70%)},与传承同一系数;</li>
 *   <li>生活效果按 (kind,target) 并集,同名取高。</li>
 * </ul>
 * 词缀、精炼、重铸序号、宝石都不继承(宝石由服务端退回背包)。
 */
public final class HomesteadMerge {

    private HomesteadMerge() {
    }

    /** 与传承一致的继承系数:强化 70% */
    public static final int INHERIT_BP = 7_000;

    /** 属性并集:两版同名属性保留较高值,各自独有的属性都保留 */
    public static Map<String, Integer> stats(Map<String, Integer> a, Map<String, Integer> b) {
        Map<String, Integer> out = new LinkedHashMap<>();
        mergeStats(out, a);
        mergeStats(out, b);
        return Map.copyOf(out);
    }

    private static void mergeStats(Map<String, Integer> out, Map<String, Integer> source) {
        if (source == null) {
            return;
        }
        source.forEach((key, value) -> {
            if (key == null || value == null) {
                return;
            }
            out.merge(key, value, Math::max);
        });
    }

    /** 生活效果并集:同 (kind,target) 取较高 bp / hours */
    public static List<EquipmentDef.EffectDef> effects(List<EquipmentDef.EffectDef> a,
                                                       List<EquipmentDef.EffectDef> b) {
        Map<String, EquipmentDef.EffectDef> out = new LinkedHashMap<>();
        mergeEffects(out, a);
        mergeEffects(out, b);
        return List.copyOf(out.values());
    }

    private static void mergeEffects(Map<String, EquipmentDef.EffectDef> out, List<EquipmentDef.EffectDef> source) {
        if (source == null) {
            return;
        }
        for (EquipmentDef.EffectDef effect : source) {
            if (effect == null) {
                continue;
            }
            String key = effect.kind() + ":" + effect.target();
            EquipmentDef.EffectDef old = out.get(key);
            if (old == null) {
                out.put(key, effect);
            } else if (effect.bp() > old.bp() || effect.hours() > old.hours()) {
                out.put(key, new EquipmentDef.EffectDef(effect.kind(), effect.target(),
                        Math.max(old.bp(), effect.bp()), Math.max(old.hours(), effect.hours())));
            }
        }
    }

    /** 品质取高:按内容表里的品质顺序排位,未知按最低档处理 */
    public static String higherQuality(String a, String b, List<RarityDef> order) {
        String left = a == null || a.isBlank() ? null : a;
        String right = b == null || b.isBlank() ? null : b;
        if (left == null && right == null) {
            return order == null || order.isEmpty() ? null : order.getFirst().code();
        }
        if (left == null) {
            return right;
        }
        if (right == null) {
            return left;
        }
        return index(right, order) > index(left, order) ? right : left;
    }

    private static int index(String quality, List<RarityDef> order) {
        if (order == null) {
            return 0;
        }
        for (int i = 0; i < order.size(); i++) {
            if (quality.equals(order.get(i).code())) {
                return i;
            }
        }
        return 0;
    }

    /** 强化继承:先取两件里较高的一级,再折 70% 向下取整(T4+20 → +14) */
    public static int enhance(int a, int b) {
        return Math.max(0, Math.max(a, b)) * INHERIT_BP / 10_000;
    }
}
