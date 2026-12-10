package com.ihomy.homestead.core;

import com.ihomy.homestead.HomesteadConst;
import com.ihomy.homestead.content.GemDef;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 宝石槽位的唯一口径(纯函数):槽位数与单槽上限只由装备蓝本档位推导,
 * 不写实例表、不做任务开槽。<span>T4 起才有槽,T9 满 4 槽且单槽可镶四阶。</span>
 * <p>
 * 落库串是逗号分隔的宝石 code,空位留空(见 game_homestead_gear.gems),
 * 与洗练 refine 一样按位置解析,读写都走 {@link #parse} / {@link #write}。
 */
public final class HomesteadGems {

    private HomesteadGems() {
    }

    /** 各族顺序同时是宝石编码后缀与内容表校验顺序 */
    public static final List<String> FAMILIES = List.of(
            GemDef.FAMILY_XP, GemDef.FAMILY_WEALTH, GemDef.FAMILY_SPEED, GemDef.FAMILY_ATK, GemDef.FAMILY_DEF);

    /** 首版四阶 */
    public static final int MAX_GEM_TIER = 4;

    /** 装备档位(T1–T9)能开几个槽 */
    public static int slots(int gearTier) {
        return switch (gearTier) {
            case 1, 2, 3 -> 0;
            case 4 -> 1;
            case 5, 6 -> 2;
            case 7, 8 -> 3;
            default -> gearTier >= 9 ? 4 : 0;
        };
    }

    /** 装备档位单槽最高能镶几阶 */
    public static int maxTier(int gearTier) {
        return switch (gearTier) {
            case 1, 2, 3 -> 0;
            case 4, 5 -> 1;
            case 6, 7 -> 2;
            case 8 -> 3;
            default -> gearTier >= 9 ? MAX_GEM_TIER : 0;
        };
    }

    /**
     * 把落库串解析成定长槽位(空串=空槽):多于槽位的截掉,少于槽位的补空。
     * 坏数据不抛异常,按空槽处理。
     */
    public static List<String> parse(String raw, int slots) {
        List<String> out = new ArrayList<>(Math.max(0, slots));
        String[] parts = raw == null || raw.isBlank() ? new String[0] : raw.split(",", -1);
        for (int i = 0; i < slots; i++) {
            String code = i < parts.length ? parts[i].trim() : "";
            out.add(code);
        }
        return out;
    }

    /** 定长槽位写回落库串(空槽留空,保留位置) */
    public static String write(List<String> slots) {
        if (slots == null || slots.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < slots.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            String code = slots.get(i);
            sb.append(code == null ? "" : code.trim());
        }
        return sb.toString();
    }

    /** 槽里现有几件 */
    public static int count(List<String> slots) {
        if (slots == null) {
            return 0;
        }
        int n = 0;
        for (String code : slots) {
            if (code != null && !code.isBlank()) {
                n++;
            }
        }
        return n;
    }

    /** 编码里的家族(GEM_XP_T2 → XP);不合规返回空串 */
    public static String familyOf(String code) {
        if (code == null || !code.startsWith(HomesteadConst.GEM_PREFIX)) {
            return "";
        }
        String rest = code.substring(HomesteadConst.GEM_PREFIX.length());
        int cut = rest.lastIndexOf('_');
        return cut <= 0 ? "" : rest.substring(0, cut).toUpperCase(Locale.ROOT);
    }

    /** 编码里的阶位(GEM_XP_T2 → 2);不合规返回 0 */
    public static int tierOf(String code) {
        if (code == null) {
            return 0;
        }
        int cut = code.lastIndexOf("_T");
        if (cut < 0 || cut + 2 >= code.length()) {
            return 0;
        }
        try {
            return Integer.parseInt(code.substring(cut + 2));
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
