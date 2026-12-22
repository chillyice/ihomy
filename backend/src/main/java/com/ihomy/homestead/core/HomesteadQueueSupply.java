package com.ihomy.homestead.core;

import com.ihomy.homestead.HomesteadConst;
import com.ihomy.homestead.content.ActionDef;
import com.ihomy.homestead.content.HomesteadCrafting;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;

/**
 * 只推演可确定的队列收支。入队前校验和快照共用同一口径，不冻结物品、不预发产出。
 * 一次执行按等级保底获得若干份(整除必得，余数掷点不计入保底)：加工按份耗料，
 * 采集与换物按份计数，队列次数始终按执行次数推演。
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
        return appendTradeShares(source, unit, remaining, remaining, 1, target, output, fee);
    }

    /**
     * 换物/换钱按执行次数推演：每次执行保底产出 sharesPerExecution 份，
     * 原料、手续费与入库量都按份折算，Bill.available 返回可执行次数。
     */
    public Bill appendTradeExecutions(String source, long unitPerShare, int remainingExecutions,
                                      int sharesPerExecution, String target, long outputPerShare,
                                      long feePerShare) {
        int ratio = Math.max(1, sharesPerExecution);
        long shares = (long) Math.max(0, remainingExecutions) * ratio;
        if (shares > Integer.MAX_VALUE) {
            known = false;
            return null;
        }
        return appendTradeShares(source, unitPerShare, (int) shares, remainingExecutions, ratio,
                target, outputPerShare, feePerShare);
    }

    private Bill appendTradeShares(String source, long unit, int requiredShares, int remainingExecutions,
                                   int sharesPerExecution, String target, long output, long fee) {
        if (!known) return null;
        if (source == null || unit < 1 || remainingExecutions < 1 || fee < 0 || (target != null && output < 1)) {
            known = false;
            return null;
        }
        long required = unit * requiredShares;
        long cost = fee * requiredShares;
        long have = amount(source);
        long maxShares = Math.min(HomesteadTrade.MAX_QUANTITY * (long) sharesPerExecution,
                Math.min(have / unit, fee > 0 ? coins / fee : Long.MAX_VALUE));
        long available = Math.min(HomesteadTrade.MAX_QUANTITY, maxShares / sharesPerExecution);
        Map<String, Long> missing = have < required ? Map.of(source, required - have) : Map.of();
        boolean waiting = available >= remainingExecutions && inventory.getOrDefault(source, 0L) < required;
        var bill = new Bill(available, missing, waiting, atTail(), Math.max(0L, cost - coins), Map.of(), cost);
        spend(source, required);
        if (available < remainingExecutions) {
            known = false;
            return bill;
        }
        coins -= cost;
        if (target != null) projected.put(target, amount(target) + output * requiredShares);
        return bill;
    }

    /** 已冻结效率(bp)下每次执行保底获得的份数：整除必得，余数掷点不计入队列保底。 */
    public static int guaranteedShares(int effBp) {
        int capped = Math.min(HomesteadConst.MAX_EFFICIENCY_BP, Math.max(0, effBp));
        return 1 + capped / HomesteadConst.BP_BASE;
    }

    /** 一次执行内保底获得的份数：整除必得，余数掷点不计入队列保底。 */
    public static int minimumShares(int level, int required) {
        return 1 + HomesteadEngine.totalEfficiencyBp(0, level, required, false) / HomesteadConst.BP_BASE;
    }

    public static int minimumGatherRuns(int level, int required) {
        return minimumShares(level, required);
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

    /** 兼容旧调用：runs 直接按耗料份数计；生产路径请使用带等级的 covers/append。 */
    public boolean covers(ActionDef action, int runs) {
        return known && runs > 0 && covers(stock(), action.inputs(), runs);
    }

    /** 按执行次数校验：加工/采集都按等级保底的份额折算原料。 */
    public boolean covers(ActionDef action, int runs, int level) {
        if (!known || action == null || runs <= 0 || level < action.level()) return false;
        int shares = action.inputs().isEmpty() ? runs : runs * minimumShares(level, action.level());
        return covers(stock(), action.inputs(), shares);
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

    /** 兼容旧调用：count 按耗料份数计，制造服务当前效率为 0 时执行次数与份数一致。 */
    public Bill appendInputs(List<ActionDef.ItemAmount> inputs, int count, long fee, int max) {
        return appendInputsInternal(inputs, count, 1, fee, max);
    }

    /** 普通生产和制造服务按执行次数消耗原料：每次执行保底 sharesPerExecution 份。 */
    public Bill appendInputsExecutions(List<ActionDef.ItemAmount> inputs, int executions,
                                       int sharesPerExecution, long feePerShare, int maxExecutions) {
        return appendInputsInternal(inputs, executions, sharesPerExecution, feePerShare, maxExecutions);
    }

    private Bill appendInputsInternal(List<ActionDef.ItemAmount> inputs, int executions,
                                      int sharesPerExecution, long feePerShare, int maxExecutions) {
        if (!known) return null;
        int per = Math.max(1, sharesPerExecution);
        long shareCount = (long) Math.max(0, executions) * per;
        if (shareCount > Integer.MAX_VALUE) {
            known = false;
            return null;
        }
        int requiredShares = (int) shareCount;
        var stock = stock();
        var costs = crafting.ingredientCosts(stock, inputs, requiredShares);
        Map<String, Long> missing = new LinkedHashMap<>();
        costs.forEach((code, qty) -> {
            if (qty > amount(code)) missing.put(code, qty - amount(code));
        });
        long total = feePerShare * requiredShares;
        long feePerExecution = feePerShare * per;
        int affordable = feePerExecution <= 0 ? maxExecutions
                : (int) Math.min(maxExecutions, coins / feePerExecution);
        long availableShares = available(stock, inputs, Math.max(0, affordable) * per);
        long availableExecutions = Math.min(affordable, availableShares / per);
        boolean waiting = missing.isEmpty() && total <= coins && !covers(inventory, inputs, requiredShares);
        var bill = new Bill(availableExecutions, missing, waiting, atTail(),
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
        int sharesPerRun = minimumShares(level, action.level());
        Bill bill = action.inputs().isEmpty() ? null
                : appendInputsInternal(action.inputs(), Math.max(1, remaining), sharesPerRun,
                        0L, HomesteadConst.QUEUE_TIMES_MAX);
        if (!known) return bill;
        if (remaining == 0) {
            known = false;
            return bill;
        }
        if (!randomPool && !HomesteadEngine.isZone(action)) {
            long units = (long) remaining * sharesPerRun;
            action.yields().forEach(drop -> projected.put(drop.item(), amount(drop.item()) + drop.qty() * units));
        }
        return bill;
    }
}
