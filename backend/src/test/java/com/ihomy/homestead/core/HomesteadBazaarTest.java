package com.ihomy.homestead.core;

import com.ihomy.homestead.content.HomesteadContent;
import com.ihomy.homestead.content.ItemDef;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 大集货单:多个主题集市按「逢几开集」轮换、每日确定性随机价格、装备实例可复现。
 */
class HomesteadBazaarTest {
    private static final HomesteadContent CONTENT = new HomesteadContent();
    private static final LocalDate DAY = LocalDate.of(2026, 11, 28);

    @Test
    void marketsHaveDistinctThemesAndSchedules() {
        List<HomesteadBazaar.Market> markets = HomesteadBazaar.markets();
        assertTrue(markets.size() >= 3, "大集至少要分成好几个集市");
        assertEquals(markets.size(), markets.stream().map(HomesteadBazaar.Market::id).collect(Collectors.toSet()).size());
        assertEquals(markets.size(), markets.stream().map(HomesteadBazaar.Market::theme).collect(Collectors.toSet()).size());
        assertEquals(markets.size(), markets.stream().map(HomesteadBazaar.Market::days).collect(Collectors.toSet()).size(),
                "各集市的赶集日应当错开");
    }

    @Test
    void everyDayHasAtLeastOneOpenMarketAndClosedMarketsStayEmpty() {
        for (int offset = 0; offset < 64; offset++) {
            LocalDate day = DAY.plusDays(offset);
            long openCount = HomesteadBazaar.markets().stream().filter(m -> m.opensOn(day)).count();
            assertTrue(openCount >= 1, day + " 至少要有一个集市开集");
            for (HomesteadBazaar.Market market : HomesteadBazaar.markets()) {
                List<HomesteadBazaar.Offer> offers = HomesteadBazaar.offers(day, CONTENT, market);
                if (market.opensOn(day)) {
                    assertFalse(offers.isEmpty(), day + " " + market.id() + " 开集应有货");
                    assertEquals(0, market.nextOpenInDays(day));
                } else {
                    assertTrue(offers.isEmpty(), day + " " + market.id() + " 休集不应有货");
                    assertTrue(market.nextOpenInDays(day) > 0);
                }
            }
        }
    }

    @Test
    void openMarketCountsKindsAndPriceRangesFollowTheme() {
        for (int offset = 0; offset < 64; offset++) {
            LocalDate day = DAY.plusDays(offset);
            for (HomesteadBazaar.Market market : HomesteadBazaar.markets()) {
                if (!market.opensOn(day)) {
                    continue;
                }
                List<HomesteadBazaar.Offer> offers = HomesteadBazaar.offers(day, CONTENT, market);
                long basic = offers.stream().filter(o -> HomesteadBazaar.KIND_BASIC.equals(o.kind())).count();
                long gear = offers.stream().filter(o -> HomesteadBazaar.KIND_GEAR.equals(o.kind())).count();
                long rare = offers.stream().filter(o -> HomesteadBazaar.KIND_RARE.equals(o.kind())).count();
                assertTrue(basic >= Math.max(1, market.materialCount() + market.productCount()
                        + market.foodCount() + market.drinkCount()) - 4, "基础道具应大量上架: " + market.id());
                assertEquals(Math.min(market.gearCount(), market.gearQualities().size()), gear,
                        "装备应只有极少数: " + market.id());
                assertEquals(market.rareCount(), rare, "稀有物品应非常少: " + market.id());
                assertTrue(basic > gear + rare, "基础道具必须远多于装备和稀有物品");
                assertEquals(offers.size(),
                        offers.stream().map(HomesteadBazaar.Offer::code).collect(Collectors.toSet()).size(),
                        "同一集市同一天货品编码不能重复");
                for (HomesteadBazaar.Offer offer : offers) {
                    assertEquals(market.id(), offer.marketId());
                    assertTrue(offer.code().startsWith(market.id() + ":"));
                    assertTrue(offer.price() > offer.basePrice(), "大集买入价必须高于卖给商店的价格: " + offer.code());
                    if (HomesteadBazaar.KIND_BASIC.equals(offer.kind())) {
                        assertInRange(offer, market.basicMinBp(), market.basicMaxBp());
                        assertEquals(HomesteadBazaar.MAX_BASIC_QTY, offer.maxQty());
                    } else if (HomesteadBazaar.KIND_RARE.equals(offer.kind())) {
                        assertInRange(offer, market.rareMinBp(), market.rareMaxBp());
                        assertEquals(HomesteadBazaar.MAX_RARE_QTY, offer.maxQty());
                    } else {
                        assertInRange(offer, market.gearMinBp(), market.gearMaxBp());
                        assertEquals(HomesteadBazaar.MAX_GEAR_QTY, offer.maxQty());
                    }
                }
            }
        }
    }

    @Test
    void basicOffersUseSellableTradeGoodsAndRareOffersUseRareItems() {
        for (int offset = 0; offset < 32; offset++) {
            LocalDate day = DAY.plusDays(offset);
            for (HomesteadBazaar.Offer offer : HomesteadBazaar.offers(day, CONTENT)) {
                if (HomesteadBazaar.KIND_BASIC.equals(offer.kind())) {
                    ItemDef item = CONTENT.item(offer.itemCode());
                    assertNotNull(item);
                    assertTrue(item.sellPrice() > 0 || CONTENT.kitchenPrice(item.code()) > 0);
                    assertTrue(Set.of(ItemDef.CAT_MATERIAL, ItemDef.CAT_PRODUCT, ItemDef.CAT_FOOD, ItemDef.CAT_DRINK)
                            .contains(item.category()));
                } else if (HomesteadBazaar.KIND_RARE.equals(offer.kind())) {
                    ItemDef item = CONTENT.item(offer.itemCode());
                    assertNotNull(item);
                    assertEquals(ItemDef.CAT_RARE, item.category());
                    assertTrue(item.sellPrice() > 0);
                } else {
                    var gear = CONTENT.gear(offer.itemCode());
                    assertNotNull(gear);
                    assertTrue(gear.craftable());
                    long base = HomesteadGearValue.sellValue(CONTENT, HomesteadTier.of(gear.requireLevel()),
                            offer.quality(), 0);
                    assertEquals(base, offer.basePrice());
                    assertNotNull(CONTENT.rarity(offer.quality()));
                }
            }
        }
    }

    @Test
    void offersRotateWithDateAndRepeatWithSameDate() {
        List<HomesteadBazaar.Offer> first = HomesteadBazaar.offers(DAY, CONTENT);
        assertEquals(first.stream().map(HomesteadBazaar.Offer::code).toList(),
                HomesteadBazaar.offers(DAY, CONTENT).stream().map(HomesteadBazaar.Offer::code).toList());
        assertEquals(first.stream().map(HomesteadBazaar.Offer::code).toList(),
                HomesteadBazaar.offers(DAY, new HomesteadContent()).stream().map(HomesteadBazaar.Offer::code).toList(),
                "货单不能依赖内容实例的顺序");
        assertEquals(first.stream().map(HomesteadBazaar.Offer::price).toList(),
                HomesteadBazaar.offers(DAY, new HomesteadContent()).stream().map(HomesteadBazaar.Offer::price).toList(),
                "同一天随机价格必须稳定");
        assertNotEquals(first.stream().map(HomesteadBazaar.Offer::code).toList(),
                HomesteadBazaar.offers(DAY.plusDays(1), CONTENT).stream().map(HomesteadBazaar.Offer::code).toList(),
                "次日应换货");
    }

    @Test
    void pricesAreRandomInsideEachMarketRangeNotAllTheSameMarkup() {
        Set<Long> markups = new HashSet<>();
        for (int offset = 0; offset < 64; offset++) {
            LocalDate day = DAY.plusDays(offset);
            for (HomesteadBazaar.Offer offer : HomesteadBazaar.offers(day, CONTENT)) {
                markups.add(offer.price() * 10_000L / Math.max(1L, offer.basePrice()));
            }
        }
        assertTrue(markups.size() > 5, "集市内部应是随机价格,而不是统一倍率");
    }

    @Test
    void buyPriceRoundsUpAndAlwaysBeatsResale() {
        assertEquals(4, HomesteadBazaar.buyPrice(2, 20_000));
        assertEquals(8, HomesteadBazaar.buyPrice(5, 15_000));
        assertEquals(2, HomesteadBazaar.buyPrice(1, 10_000), "零加价也要至少高 1 铜");
    }

    @Test
    void randomPriceIsStableForSeedAndAlwaysAboveResale() {
        long a = HomesteadBazaar.randomPrice(10, 12_000, 20_000, 42L);
        assertEquals(a, HomesteadBazaar.randomPrice(10, 12_000, 20_000, 42L));
        assertTrue(a >= 13 && a <= 20, "10 铜在 120%~200% 区间内: " + a);
        assertTrue(HomesteadBazaar.randomPrice(1, 0, 0, 1L) >= 2L);
        assertNotEquals(HomesteadBazaar.randomPrice(100, 12_000, 20_000, 1L),
                HomesteadBazaar.randomPrice(100, 12_000, 20_000, 2L),
                "不同种子应能摇出不同价格");
    }

    @Test
    void findOnlyMatchesOpenMarketOffersAndGearDropIsDeterministic() {
        LocalDate openDay = null;
        HomesteadBazaar.Market target = null;
        for (int offset = 0; offset < 16; offset++) {
            LocalDate day = DAY.plusDays(offset);
            for (HomesteadBazaar.Market market : HomesteadBazaar.markets()) {
                if (market.opensOn(day) && !market.opensOn(day.plusDays(1))) {
                    openDay = day;
                    target = market;
                    break;
                }
            }
            if (target != null) {
                break;
            }
        }
        assertNotNull(target);
        HomesteadBazaar.Offer offer = HomesteadBazaar.offers(openDay, CONTENT, target).getFirst();
        assertNotNull(HomesteadBazaar.find(openDay, CONTENT, offer.code()));
        assertNull(HomesteadBazaar.find(openDay.plusDays(1), CONTENT, offer.code()), "休集后货品不可买");

        LocalDate gearDay = DAY;
        HomesteadBazaar.Offer gearOffer = HomesteadBazaar.offers(gearDay, CONTENT).stream()
                .filter(o -> HomesteadBazaar.KIND_GEAR.equals(o.kind()))
                .findFirst()
                .orElseThrow();
        HomesteadLoot.Instance first = HomesteadBazaar.gearDrop(CONTENT, gearOffer, 7L, gearDay);
        HomesteadLoot.Instance again = HomesteadBazaar.gearDrop(CONTENT, gearOffer, 7L, gearDay);
        assertNotNull(first);
        assertEquals(gearOffer.itemCode(), first.code());
        assertEquals(gearOffer.quality(), first.quality());
        assertEquals(first.affixes(), again.affixes(), "同一玩家同一天同一货品词缀固定");
        assertNull(HomesteadBazaar.gearDrop(CONTENT, HomesteadBazaar.offers(gearDay, CONTENT).getFirst(), 7L, gearDay));
    }

    private static void assertInRange(HomesteadBazaar.Offer offer, int minBp, int maxBp) {
        long lo = HomesteadBazaar.buyPrice(offer.basePrice(), minBp);
        long hi = HomesteadBazaar.buyPrice(offer.basePrice(), maxBp);
        assertTrue(offer.price() >= lo && offer.price() <= hi,
                offer.code() + " 价格 " + offer.price() + " 应在 [" + lo + ", " + hi + "] 内");
    }
}
