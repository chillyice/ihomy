package com.ihomy.garden.core;

import com.ihomy.garden.content.CropDef;
import com.ihomy.garden.content.HybridDef;
import com.ihomy.garden.content.VariantDef;

import java.util.ArrayList;
import java.util.List;

/**
 * 定向杂交与属性融合的纯函数部分(玩法稿 §5.5.2)。
 *
 * <p>分工:亲本是否可交由 {@link HybridDef#parentsCompatible(int, int)} 判(规则表在 hybrids.json);
 * 子代变体 = 「子代自己的池正常 roll」+「双亲各继承最多 {@code inheritSlotsPerParent} 个位点」。
 * 继承是<b>确定性</b>的:先按位点顺序让亲本 A 挑(值必须出现在子代该位点的池里),再让 B 挑 A 没占的位点;
 * 不做随机、不取时钟——同一对亲本 + 同一块目标地,结果永远一样(与 golden 口径一致)。
 *
 * <p>为什么继承要限制在子代的池里:变体是植物学事实(番茄没有花型、蕨类没有花色),把父本的
 * 「花型 = 双瓣」硬塞给没有花型池的子代,收获时 {@link GardenVariant#describe} 会跳过这一位,
 * 于是「标着双瓣却全绿」——所以池外的取值一律不继承,宁可不保留。
 */
public final class GardenHybrid {

    private GardenHybrid() {
    }

    /** 两株是否能交(作物不同、且阶段按规则表相容;内容侧校验过的配方也不会因此失效) */
    public static boolean crossable(HybridDef def, CropDef a, CropDef b) {
        return def != null && a != null && b != null
                && !a.code().equals(b.code())
                && def.parentsCompatible(a.unlockStage(), b.unlockStage());
    }

    /**
     * 融合出一个子代短码。
     *
     * @param baseCode      子代按自己的池正常 roll 出来的短码(为空则视为「全是缺位」)
     * @param parentACode   亲本 A 的变体短码(可 null / 空 = 那株没有变体)
     * @param parentBCode   亲本 B 的变体短码
     * @param child         子代作物(决定每个位点允许的池)
     * @param def           变体码表
     * @param slotsPerParent 每个亲本可贡献的位点数(基础 1;0 = 不融合)
     */
    public static String fuse(String baseCode, String parentACode, String parentBCode,
                              CropDef child, VariantDef def, int slotsPerParent) {
        if (child == null || def == null || def.slots() == null || def.slots().isEmpty()) {
            return baseCode;
        }
        List<VariantDef.Slot> slots = def.slots();
        int n = slots.size();
        String[] base = split(baseCode, n);
        String[] a = split(parentACode, n);
        String[] b = split(parentBCode, n);
        int budgetA = Math.max(0, slotsPerParent);
        int budgetB = Math.max(0, slotsPerParent);
        boolean[] taken = new boolean[n];
        for (int round = 0; round < 2; round++) {
            String[] src = round == 0 ? a : b;
            int budget = round == 0 ? budgetA : budgetB;
            for (int i = 0; i < n && budget > 0; i++) {
                if (taken[i] || src[i] == null) {
                    continue;
                }
                String slotCode = slots.get(i).code();
                List<String> pool = def.pool(child.code(), slotCode);
                if (!pool.contains(src[i]) || src[i].equals(base[i])) {
                    continue;
                }
                base[i] = src[i];
                taken[i] = true;
                budget--;
            }
        }
        // 拼回短码:缺位写回 x(MISSING)而不是 null——'-' 是位点分隔符,写成 null 会让整株反查错位
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) {
            if (i > 0) {
                sb.append('-');
            }
            sb.append(base[i] == null ? GardenVariant.MISSING : base[i]);
        }
        return sb.toString();
    }

    /** 双亲实际变体码里能被子代继承的取值(展示用:交集按位点分组,按池顺序) */
    public static List<Inheritable> inheritable(String parentACode, String parentBCode,
                                               CropDef child, VariantDef def) {
        List<Inheritable> out = new ArrayList<>();
        if (child == null || def == null || def.slots() == null) {
            return out;
        }
        int n = def.slots().size();
        String[] a = split(parentACode, n);
        String[] b = split(parentBCode, n);
        for (int i = 0; i < n; i++) {
            VariantDef.Slot slot = def.slots().get(i);
            List<String> pool = def.pool(child.code(), slot.code());
            List<String> fromA = new ArrayList<>();
            List<String> fromB = new ArrayList<>();
            if (a[i] != null && pool.contains(a[i])) {
                fromA.add(a[i]);
            }
            if (b[i] != null && pool.contains(b[i]) && !fromA.contains(b[i])) {
                fromB.add(b[i]);
            }
            if (!fromA.isEmpty() || !fromB.isEmpty()) {
                out.add(new Inheritable(slot.code(), slot.name(), fromA, fromB));
            }
        }
        return out;
    }

    /** 一个位点上双亲可传给子代的取值 */
    public record Inheritable(String slot, String slotName, List<String> fromA, List<String> fromB) {
    }

    /** 短码拆位;缺位点写 null(不参与继承);长度不足补 null */
    private static String[] split(String code, int n) {
        String[] out = new String[n];
        if (code == null || code.isBlank()) {
            return out;
        }
        String[] parts = code.split("-", -1);
        for (int i = 0; i < n && i < parts.length; i++) {
            String v = parts[i];
            if (v == null || v.isBlank() || GardenVariant.MISSING.equals(v)) {
                continue;
            }
            out[i] = v;
        }
        return out;
    }
}
