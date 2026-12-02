package com.ihomy.homestead.core;

import com.ihomy.homestead.HomesteadConst;
import com.ihomy.homestead.content.ItemDef;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 随身行囊的纯规则:袋子归属、格数/增幅换算、提交格位的合并。
 * 换算一律整数(基点),不取时钟、不查库,便于单测与离线复算。
 */
public final class HomesteadCarryRules {

    private HomesteadCarryRules() {
    }

    /** 物品分类 → 袋子码(FOOD/DRINK);不是随身品返回 null */
    public static String bagOfCategory(String category) {
        if (ItemDef.CAT_FOOD.equals(category) || ItemDef.CAT_DRINK.equals(category)) {
            return category;
        }
        return null;
    }

    /** 格子编码 → 袋子码(BOX → FOOD,SKIN → DRINK);未知返回 null */
    public static String bagOfSlot(String slotCode) {
        String code = slotCode == null ? "" : slotCode.trim().toUpperCase(Locale.ROOT);
        return HomesteadConst.CARRY_SLOT_BAG.get(code);
    }

    /** 袋子码 → 格子编码(FOOD → BOX,DRINK → SKIN);未知返回 null */
    public static String slotOfBag(String bag) {
        String code = bag == null ? "" : bag.trim().toUpperCase(Locale.ROOT);
        for (Map.Entry<String, String> entry : HomesteadConst.CARRY_SLOT_BAG.entrySet()) {
            if (entry.getValue().equals(code)) {
                return entry.getKey();
            }
        }
        return null;
    }

    /** 将存档品质序号 1–5 映射为玩家看到的行囊阶位。 */
    public static int tier(int qualityTier) {
        return qualityTier <= 0 ? 0 : 2 * Math.min(qualityTier, HomesteadConst.CARRY_CAP_BY_QUALITY.length) - 1;
    }

    /** 行囊品质档(1–5)→ 每袋格数，未装备时为 0。 */
    public static int cap(int qualityTier) {
        if (qualityTier <= 0) {
            return 0;
        }
        int index = Math.min(qualityTier, HomesteadConst.CARRY_CAP_BY_QUALITY.length) - 1;
        return HomesteadConst.CARRY_CAP_BY_QUALITY[Math.max(0, index)];
    }

    public static boolean canEnhance(int qualityTier) {
        return tier(qualityTier) >= 7;
    }

    /** 未强化行囊的基础增幅。 */
    public static int bonusBp(int qualityTier) {
        return bonusBp(qualityTier, 0);
    }

    /** 实际穿戴的行囊增幅，T7 及旧档 T9 从 2% 随强化增长至 6%。 */
    public static int bonusBp(int qualityTier, int enhance) {
        if (!canEnhance(qualityTier)) {
            return 0;
        }
        int index = Math.min(qualityTier, HomesteadConst.CARRY_BP_BY_QUALITY.length) - 1;
        return HomesteadConst.CARRY_BP_BY_QUALITY[index]
                + Math.clamp(enhance, 0, HomesteadConst.MAX_GEAR_TIER) * HomesteadConst.CARRY_BP_PER_ENHANCE;
    }

    /** 随身品增幅作用在 buff 上:bp 按「原值 × (10000 + 增幅) / 10000」向下取整 */
    public static int scaleBp(int bp, int carryBp) {
        if (bp <= 0) {
            return 0;
        }
        return (int) ((long) bp * (HomesteadConst.BP_BASE + Math.max(0, carryBp)) / HomesteadConst.BP_BASE);
    }

    /** 一次提交的一格 */
    public record Slot(int slot, String code, long qty) {
    }

    /**
     * 把提交的格位按物品编码合并(同一种只留最靠前的那一格,数量相加);
     * 编码为空的格位忽略。返回顺序即提交顺序(格位升序由调用方先排好)。
     */
    public static Map<String, Slot> mergeByCode(List<Slot> slots) {
        Map<String, Slot> out = new LinkedHashMap<>();
        if (slots == null) {
            return out;
        }
        for (Slot slot : slots) {
            if (slot == null || slot.code() == null || slot.code().isBlank() || slot.qty() <= 0) {
                continue;
            }
            Slot old = out.get(slot.code());
            if (old == null) {
                out.put(slot.code(), slot);
            } else {
                out.put(slot.code(), new Slot(old.slot(), old.code(), old.qty() + slot.qty()));
            }
        }
        return out;
    }

    /** 按格子编码排序(同袋内显示与自动续用取货顺序都用它) */
    public static List<Slot> sorted(List<Slot> slots) {
        List<Slot> out = new ArrayList<>(slots == null ? List.of() : slots);
        out.sort((a, b) -> Integer.compare(a.slot(), b.slot()));
        return out;
    }
}
