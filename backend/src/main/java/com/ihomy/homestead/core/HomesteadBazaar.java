package com.ihomy.homestead.core;

import com.ihomy.homestead.HomesteadConst;
import com.ihomy.homestead.content.EquipmentDef;
import com.ihomy.homestead.content.HomesteadContent;
import com.ihomy.homestead.content.ItemDef;
import com.ihomy.homestead.content.RarityDef;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 大集:分成几个按传统「逢几开集」轮换的主题集市(纯函数,唯一口径)。
 * <p>
 * 每个集市有各自的赶集日、品类侧重、装备品质与随机加价区间;开集当天从内容表按日期确定性
 * 选货并生成随机价格(同一天同货品价格稳定,不能刷新重新掷价)。大量基础道具、极少装备、
 * 非常少的稀有物品;买入价始终高于卖给商店的价格,不能低买高卖套利。不落库、不占玩家额度。
 */
public final class HomesteadBazaar {
    public static final String KIND_BASIC = "BASIC";
    public static final String KIND_GEAR = "GEAR";
    public static final String KIND_RARE = "RARE";

    public static final int MAX_BASIC_QTY = 99;
    public static final int MAX_GEAR_QTY = 1;
    public static final int MAX_RARE_QTY = 1;

    private static final int BP_BASE = 10_000;
    private static final long GOLDEN = 0x9E3779B97F4A7C15L;

    /**
     * 一个主题集市。
     *
     * @param id             集市编码(同时进入货品编码与稳定选货种子)
     * @param theme          视觉主题标识,前端据此套相似但不同的风格
     * @param days           每月逢几开集(取公历日期个位,0 表示逢十)
     * @param materialCount  基础道具里素材上架数
     * @param productCount   基础道具里成品上架数
     * @param foodCount      基础道具里食物上架数
     * @param drinkCount     基础道具里饮品上架数
     * @param gearCount      装备上架数(很少)
     * @param rareCount      稀有物品上架数(非常少)
     * @param basicMinBp     基础道具随机加价下限(基点,10000 = 按卖价)
     * @param basicMaxBp     基础道具随机加价上限
     * @param gearMinBp      装备随机加价下限
     * @param gearMaxBp      装备随机加价上限
     * @param rareMinBp      稀有物品随机加价下限
     * @param rareMaxBp      稀有物品随机加价上限
     * @param gearQualities  上架装备使用的品质档位(内容表品质顺序)
     * @param salt           选货种子盐,保证不同集市同一货池也不撞货
     */
    public record Market(String id, String theme, List<Integer> days,
                         int materialCount, int productCount, int foodCount, int drinkCount,
                         int gearCount, int rareCount,
                         int basicMinBp, int basicMaxBp,
                         int gearMinBp, int gearMaxBp,
                         int rareMinBp, int rareMaxBp,
                         List<Integer> gearQualities, int salt) {
        public boolean opensOn(LocalDate date) {
            if (date == null) {
                return false;
            }
            return days.contains(date.getDayOfMonth() % 10);
        }

        public int nextOpenInDays(LocalDate date) {
            if (date == null) {
                return 0;
            }
            for (int i = 0; i < 31; i++) {
                if (opensOn(date.plusDays(i))) {
                    return i;
                }
            }
            return 0;
        }
    }

    /** 一档集市货品:marketCode 用于筛货,code 全局唯一(含集市前缀) */
    public record Offer(String marketId, String code, String kind, String itemCode, String quality,
                        long price, long basePrice, int maxQty) {
    }

    private record BasicSlot(String category, int count, int salt) {
    }

    private static final Market GRAIN = new Market(
            "GRAIN", "GRAIN", List.of(1, 4, 7),
            7, 2, 5, 4,
            1, 1,
            12_000, 20_000,
            18_000, 30_000,
            30_000, 50_000,
            List.of(1), 11);

    private static final Market CRAFT = new Market(
            "CRAFT", "CRAFT", List.of(2, 5, 8),
            5, 6, 4, 3,
            2, 1,
            13_000, 23_000,
            20_000, 35_000,
            30_000, 50_000,
            List.of(1, 2), 23);

    private static final Market MOUNTAIN = new Market(
            "MOUNTAIN", "MOUNTAIN", List.of(3, 6, 9),
            6, 3, 3, 4,
            1, 1,
            15_000, 28_000,
            22_000, 38_000,
            30_000, 55_000,
            List.of(2), 37);

    private static final Market HARVEST = new Market(
            "HARVEST", "HARVEST", List.of(5, 0),
            6, 5, 5, 4,
            2, 1,
            10_500, 19_000,
            18_000, 32_000,
            28_000, 48_000,
            List.of(1, 2), 53);

    private static final List<Market> MARKETS = List.of(GRAIN, CRAFT, MOUNTAIN, HARVEST);

    private HomesteadBazaar() {
    }

    public static List<Market> markets() {
        return MARKETS;
    }

    /** 当天所有开集市的大集货单(各集市合并) */
    public static List<Offer> offers(LocalDate date, HomesteadContent content) {
        if (date == null || content == null) {
            return List.of();
        }
        List<Offer> out = new ArrayList<>();
        for (Market market : MARKETS) {
            out.addAll(offers(date, content, market));
        }
        return List.copyOf(out);
    }

    /** 指定集市当天的货单;休集时为空 */
    public static List<Offer> offers(LocalDate date, HomesteadContent content, Market market) {
        if (date == null || content == null || market == null || !market.opensOn(date)) {
            return List.of();
        }
        long day = date.toEpochDay();
        List<ItemDef> sorted = new ArrayList<>(content.items());
        sorted.sort(Comparator.comparing(ItemDef::code));

        List<Offer> out = new ArrayList<>();
        List<BasicSlot> slots = List.of(
                new BasicSlot(ItemDef.CAT_MATERIAL, market.materialCount(), 0),
                new BasicSlot(ItemDef.CAT_PRODUCT, market.productCount(), 1),
                new BasicSlot(ItemDef.CAT_FOOD, market.foodCount(), 2),
                new BasicSlot(ItemDef.CAT_DRINK, market.drinkCount(), 3));
        for (BasicSlot slot : slots) {
            List<ItemDef> pool = sorted.stream()
                    .filter(item -> slot.category().equals(item.category()))
                    .filter(item -> item.sellPrice() > 0 || content.kitchenPrice(item.code()) > 0)
                    .toList();
            long pickSalt = market.salt() * 31L + slot.salt();
            for (ItemDef item : pick(pool, slot.count(), day, pickSalt)) {
                out.add(itemOffer(content, market, KIND_BASIC, item,
                        market.basicMinBp(), market.basicMaxBp(), MAX_BASIC_QTY, day));
            }
        }

        List<EquipmentDef> gearPool = content.equipment().stream()
                .filter(EquipmentDef::craftable)
                .sorted(Comparator.comparing(EquipmentDef::code))
                .toList();
        int gearCount = Math.min(market.gearCount(), market.gearQualities().size());
        List<EquipmentDef> pickedGear = pick(gearPool, gearCount, day, market.salt() * 97L + 10);
        String fallbackQuality = rarityCode(content, 0, HomesteadConst.QUALITY_COMMON);
        for (int i = 0; i < pickedGear.size(); i++) {
            EquipmentDef gear = pickedGear.get(i);
            int qualityIndex = market.gearQualities().get(i);
            String quality = rarityCode(content, qualityIndex, fallbackQuality);
            long base = HomesteadGearValue.sellValue(content, HomesteadTier.of(gear.requireLevel()), quality, 0);
            String code = market.id() + ":" + KIND_GEAR + ":" + gear.code() + ":" + quality;
            long price = randomPrice(base, market.gearMinBp(), market.gearMaxBp(),
                    offerSeed(day, market.salt(), code));
            out.add(new Offer(market.id(), code, KIND_GEAR, gear.code(), quality, price, base, MAX_GEAR_QTY));
        }

        List<ItemDef> rarePool = sorted.stream()
                .filter(item -> ItemDef.CAT_RARE.equals(item.category()))
                .filter(item -> item.sellPrice() > 0)
                .toList();
        for (ItemDef item : pick(rarePool, market.rareCount(), day, market.salt() * 89L + 20)) {
            out.add(itemOffer(content, market, KIND_RARE, item,
                    market.rareMinBp(), market.rareMaxBp(), MAX_RARE_QTY, day));
        }
        return List.copyOf(out);
    }

    public static Offer find(LocalDate date, HomesteadContent content, String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        for (Offer offer : offers(date, content)) {
            if (offer.code().equals(code)) {
                return offer;
            }
        }
        return null;
    }

    /** 买入价 = 基价 × 加价倍率,向上取整,且至少比基价高 1(杜绝同日低买高卖) */
    public static long buyPrice(long basePrice, int markupBp) {
        if (basePrice <= 0) {
            return 1;
        }
        long scaled = (basePrice * markupBp + BP_BASE - 1) / BP_BASE;
        return Math.max(basePrice + 1, scaled);
    }

    /** 在给定加价区间内按种子稳定随机取一个买入价;同种子同价,始终高于基价 */
    public static long randomPrice(long basePrice, int minBp, int maxBp, long seed) {
        if (basePrice <= 0) {
            return 1;
        }
        int lo = Math.max(0, Math.min(minBp, maxBp));
        int hi = Math.max(lo, Math.max(minBp, maxBp));
        long span = (long) hi - lo + 1L;
        int bp = (int) (lo + Long.remainderUnsigned(mix64(seed), span));
        long scaled = (basePrice * bp + BP_BASE - 1L) / BP_BASE;
        return Math.max(basePrice + 1L, scaled);
    }

    /** 买入装备的实例:同一天同一玩家同一集市货品的品质/词缀固定 */
    public static HomesteadLoot.Instance gearDrop(HomesteadContent content, Offer offer, long userId, LocalDate date) {
        if (content == null || offer == null || !KIND_GEAR.equals(offer.kind())) {
            return null;
        }
        EquipmentDef def = content.gear(offer.itemCode());
        if (def == null) {
            return null;
        }
        long seed = HomesteadLoot.base(userId, "BAZAAR:" + offer.marketId() + ":" + date + ":" + offer.code(), 0L);
        String quality = offer.quality() == null || offer.quality().isBlank()
                ? HomesteadConst.QUALITY_COMMON : offer.quality();
        List<HomesteadBonus.Affix> affixes = HomesteadLoot.affixes(
                content, quality, seed, def.attackType() != null);
        return new HomesteadLoot.Instance(offer.itemCode(), quality, HomesteadLoot.formatAffixes(affixes));
    }

    private static Offer itemOffer(HomesteadContent content, Market market, String kind, ItemDef item,
                                   int minBp, int maxBp, int maxQty, long day) {
        long base = Math.max(item.sellPrice(), content.kitchenPrice(item.code()));
        String code = market.id() + ":" + kind + ":" + item.code();
        long price = randomPrice(base, minBp, maxBp, offerSeed(day, market.salt(), code));
        return new Offer(market.id(), code, kind, item.code(), null, price, base, maxQty);
    }

    private static String rarityCode(HomesteadContent content, int index, String fallback) {
        List<RarityDef> rarities = content.rarities();
        if (rarities.size() <= index) {
            return fallback;
        }
        return rarities.get(index).code();
    }

    private static long offerSeed(long day, int salt, String code) {
        long state = day * 1_000_003L + salt * 9_176L + 0x5DEECE66DL;
        for (int i = 0; i < code.length(); i++) {
            state = mix64(state ^ code.charAt(i));
        }
        return state;
    }

    private static <T> List<T> pick(List<T> pool, int count, long day, long salt) {
        if (pool.isEmpty() || count <= 0) {
            return List.of();
        }
        int[] order = new int[pool.size()];
        for (int i = 0; i < order.length; i++) {
            order[i] = i;
        }
        long state = day * 1_000_003L + salt * 9_176L + 0x5DEECE66DL;
        for (int i = order.length - 1; i > 0; i--) {
            state = mix64(state + GOLDEN);
            int j = (int) Long.remainderUnsigned(state, i + 1L);
            int tmp = order[i];
            order[i] = order[j];
            order[j] = tmp;
        }
        List<T> out = new ArrayList<>(Math.min(count, pool.size()));
        for (int i = 0; i < Math.min(count, pool.size()); i++) {
            out.add(pool.get(order[i]));
        }
        return List.copyOf(out);
    }

    private static long mix64(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }
}
