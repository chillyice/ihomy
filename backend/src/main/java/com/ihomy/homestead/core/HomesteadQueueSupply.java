package com.ihomy.homestead.core;

import com.ihomy.homestead.HomesteadConst;
import com.ihomy.homestead.content.ActionDef;
import com.ihomy.homestead.content.HomesteadCrafting;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;

/**
 * 只推演可确定的队列收支。入队前校验和快照共用同一口径，不冻结物品、不预发产出。
 * 加工按剩余耗料份数，定向采集只计每轮最低数量和等级保证的额外次数。
 */
public final class HomesteadQueueSupply {
    private final Map<String, Long> inventory;
    private final HomesteadCrafting crafting;
    private final Map<String, Long> projected = new LinkedHashMap<>();
    // 记录沿途的最低水位，防止后续又产出同一物品，掩盖前面那一批对现有库存的依赖。
    private final Map<String, Long> spare = new LinkedHashMap<>();
    private long coins;
    private boolean known = true;

    public HomesteadQueueSupply(Map<String, Long> inventory, HomesteadCrafting crafting) {
        this(inventory, crafting, 0);
    }

    public HomesteadQueueSupply(Map<String, Long> inventory, HomesteadCrafting crafting, long coins) {
        this.inventory = inventory;
        this.crafting = crafting;
        this.coins = Math.max(0L, coins);
    }

    /** 仅返回有变动的物品在队尾的预计总量。无法可靠推演的队尾不提供估值。 */
    public Map<String, Long> atTail() {
        return known ? Map.copyOf(projected) : null;
    }

    /** 现在即可转作他用的数量。仅包含已推演步骤会用到的库存，未知步骤不承诺余量。 */
    public Map<String, Long> spare() {
        return Map.copyOf(spare);
    }

    public Long coinsAtTail() {
        return known ? coins : null;
    }

    public record Bill(long available, Map<String, Long> missing, boolean waiting,
                       Map<String, Long> before, long missingCoins, Map<String, Long> costs, long coins) {}

    private void spend(String code, long qty) {
        long left = Math.max(0L, amount(code) - qty);
        projected.put(code, left);
        if (left < inventory.getOrDefault(code, 0L)) spare.merge(code, left, Math::min);
    }

    /** 议价只计必扣的原料，不预支成交款。定向换物另计手续费和确定的入库量。 */
    public Bill appendTrade(String source, long unit, int remaining, String target, long output, long fee) {
        if (!known) return null;
        if (source == null || unit < 1 || remaining < 1 || fee < 0 || (target != null && output < 1)) {
            known = false;
            return null;
        }
        long required = unit * remaining;
        long cost = fee * remaining;
        long have = amount(source);
        long available = Math.min(HomesteadTrade.MAX_QUANTITY, Math.min(have / unit, fee > 0 ? coins / fee : Long.MAX_VALUE));
        Map<String, Long> missing = have < required ? Map.of(source, required - have) : Map.of();
        boolean waiting = available >= remaining && inventory.getOrDefault(source, 0L) < required;
        var bill = new Bill(available, missing, waiting, atTail(), Math.max(0L, cost - coins), Map.of(), cost);
        spend(source, required);
        if (available < remaining) {
            known = false;
            return bill;
        }
        coins -= cost;
        if (target != null) projected.put(target, amount(target) + output * remaining);
        return bill;
    }

    public static int minimumGatherRuns(int level, int required) {
        return 1 + HomesteadEngine.totalEfficiencyBp(0, level, required, false) / HomesteadConst.BP_BASE;
    }

    private long amount(String code) {
        return projected.getOrDefault(code, inventory.getOrDefault(code, 0L));
    }

    private Map<String, Long> stock() {
        if (projected.isEmpty()) return inventory;
        Map<String, Long> stock = new LinkedHashMap<>(inventory);
        stock.putAll(projected);
        return stock;
    }

    /** 与结算共用旧料优先折算。合并同名输入后再校验，避免一份材料被重复使用。 */
    private boolean covers(Map<String, Long> stock, List<ActionDef.ItemAmount> inputs, int runs) {
        return crafting.ingredientCosts(stock, inputs, runs).entrySet().stream()
                .allMatch(row -> stock.getOrDefault(row.getKey(), 0L) >= row.getValue());
    }

    public boolean covers(ActionDef action, int runs) {
        return known && runs > 0 && covers(stock(), action.inputs(), runs);
    }

    private long available(Map<String, Long> stock, List<ActionDef.ItemAmount> inputs, int hi) {
        int lo = 0;
        while (lo < hi) {
            int mid = (lo + hi + 1) / 2;
            if (covers(stock, inputs, mid)) lo = mid;
            else hi = mid - 1;
        }
        return lo;
    }

    /** 普通生产和装备、工具制造都只计剩余的实际耗料份数。 */
    public Bill appendInputs(List<ActionDef.ItemAmount> inputs, int count, long fee, int max) {
        if (!known) return null;
        var stock = stock();
        var costs = crafting.ingredientCosts(stock, inputs, count);
        Map<String, Long> missing = new LinkedHashMap<>();
        costs.forEach((code, qty) -> {
            if (qty > amount(code)) missing.put(code, qty - amount(code));
        });
        long total = fee * count;
        int affordable = fee == 0 ? max : (int) Math.min(max, coins / fee);
        boolean waiting = missing.isEmpty() && total <= coins && !covers(inventory, inputs, count);
        var bill = new Bill(available(stock, inputs, affordable), missing, waiting, atTail(),
                Math.max(0L, total - coins), costs, total);
        costs.forEach(this::spend);
        if (!missing.isEmpty() || total > coins) known = false;
        else coins -= total;
        return bill;
    }

    public Bill append(ActionDef action, int remaining, int level, boolean randomPool) {
        if (!known) return null;
        if (action == null || action.battle() != null || remaining < 0 || level < action.level()) {
            known = false;
            return null;
        }
        Bill bill = action.inputs().isEmpty() ? null
                : appendInputs(action.inputs(), Math.max(1, remaining), 0L, HomesteadConst.QUEUE_TIMES_MAX);
        if (!known) return bill;
        if (remaining == 0) {
            known = false;
            return bill;
        }
        if (!randomPool && !HomesteadEngine.isZone(action)) {
            long units = (long) remaining * (action.inputs().isEmpty() ? minimumGatherRuns(level, action.level()) : 1);
            action.yields().forEach(drop -> projected.put(drop.item(), amount(drop.item()) + drop.qty() * units));
        }
        return bill;
    }
}
