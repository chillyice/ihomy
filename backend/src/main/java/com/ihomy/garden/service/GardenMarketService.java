package com.ihomy.garden.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ihomy.common.BizException;
import com.ihomy.common.ResultCode;
import com.ihomy.garden.GardenConst;
import com.ihomy.garden.content.CropDef;
import com.ihomy.garden.content.GardenContent;
import com.ihomy.garden.core.GardenGrowth;
import com.ihomy.garden.core.GardenSeason;
import com.ihomy.garden.core.Ulid;
import com.ihomy.garden.entity.GardenInventory;
import com.ihomy.garden.entity.GardenListing;
import com.ihomy.garden.entity.GardenLog;
import com.ihomy.garden.entity.GardenMember;
import com.ihomy.garden.entity.GardenWallet;
import com.ihomy.garden.mapper.GardenInventoryMapper;
import com.ihomy.garden.mapper.GardenListingMapper;
import com.ihomy.garden.mapper.GardenLogMapper;
import com.ihomy.garden.mapper.GardenStatMapper;
import com.ihomy.garden.mapper.GardenWalletMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 家庭挂单(玩法稿 §12.2 成员互市)+ 系统代售(园币买种子)。
 * 库存口径:挂单即从家庭仓扣走(防双卖);售出 → 货回家庭仓 + 买家币 → 卖家;下架/过期 → 货回仓——
 * 净效果:仓内数量不变,币从买家到卖家(「家庭就是市场」)。价格上限 = 参考价 ×3(家庭保护)。
 *
 * <p><b>并发口径(第一批)</b>:所有市集写动作统一加锁顺序
 * <b>挂单行 → 库存行 → 钱包行 → 当日 stat</b>(`list` 的新挂单行无人争用,等价于「库存 → 挂单」),
 * 不同买家同时买不同挂单不会再交叉(旧实现先扣买家钱包再锁挂单,两人互买时可能成环)。
 *
 * <p><b>幂等口径</b>:先占键({@link GardenOpLedger#claim})再结算。首次回执写进
 * {@code garden_log.result_json},同键重放/并发同键原样回放 + {@code alreadyDone:true}。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GardenMarketService {

    private final GardenContent content;
    private final GardenInventoryMapper inventoryMapper;
    private final GardenWalletMapper walletMapper;
    private final GardenStatMapper statMapper;
    private final GardenLogMapper logMapper;
    private final GardenListingMapper listingMapper;
    private final GardenGrowthService growth;
    private final GardenOpLedger ledger;

    // ---------- 上架 ----------

    /** 上架:条件扣库存(挂单即占仓)、价格上限、48h 过期 */
    @Transactional
    public Map<String, Object> list(Long familyId, GardenMember me, String itemCode, Integer qty,
                                    Integer unitPrice, String opIdIn) {
        if (itemCode == null || itemCode.isBlank()) {
            throw new BizException(ResultCode.BAD_REQUEST, "要卖什么,得说清楚");
        }
        if (qty == null || qty < 1) {
            throw new BizException(ResultCode.BAD_REQUEST, "要挂多少,得说清楚");
        }
        if (unitPrice == null || unitPrice < 1) {
            throw new BizException(ResultCode.BAD_REQUEST, "挂牌单价得是正整数园币");
        }
        CropDef crop = content.crop(itemCode);
        if (crop == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "这不是能挂的东西");
        }
        int cap = referencePriceCap(crop);
        if (unitPrice > cap) {
            throw new BizException(ResultCode.BAD_REQUEST,
                    "挂单价不能超过参考价的 3 倍(参考价 " + cap / 3 + " 园币)");
        }
        String opId = Ulid.orNext(opIdIn);
        GardenLog claimed = ledger.claim(familyId, me.getPlayerUid(), opId, "MARKET_LIST", null, itemCode, null);
        if (claimed != null) {
            ledger.requireSameAction(claimed, "MARKET_LIST");
            Map<String, Object> identity = new LinkedHashMap<>();
            identity.put("itemCode", itemCode);
            identity.put("qty", qty);
            identity.put("unitPrice", unitPrice);
            identity.put("expiresInHours", GardenConst.MARKET_TTL_HOURS);
            Map<String, Object> live = new LinkedHashMap<>();
            live.put("inventoryUsed", inventoryMapper.sumQty(familyId));
            return ledger.replayReceipt(claimed, identity, live);
        }

        GardenInventory row = inventoryMapper.selectOne(new LambdaQueryWrapper<GardenInventory>()
                .eq(GardenInventory::getFamilyId, familyId)
                .eq(GardenInventory::getItemCode, itemCode));
        if (row == null || !GardenConst.ITEM_TYPE_FRUIT.equals(row.getItemType())) {
            throw new BizException(ResultCode.BAD_REQUEST, "种子不是收成,不上市集");
        }
        if (row.getQty() == null || row.getQty() < qty) {
            throw new BizException(ResultCode.CONFLICT,
                    "仓库里只有 " + (row.getQty() == null ? 0 : row.getQty()) + " 个,不够挂 " + qty + " 个");
        }
        if (inventoryMapper.deduct(familyId, itemCode, qty) == 0) {
            throw new BizException(ResultCode.CONFLICT, "仓库里的库存刚被别的成员动了,刷新后再试");
        }
        inventoryMapper.deleteIfZero(familyId, itemCode);
        GardenListing listing = new GardenListing();
        listing.setFamilyId(familyId);
        listing.setSellerUid(me.getPlayerUid());
        listing.setItemCode(itemCode);
        listing.setItemName(crop.name());
        listing.setQty(qty);
        listing.setUnitPrice(unitPrice);
        listing.setStatus("ACTIVE");
        listing.setExpiresAt(LocalDateTime.now().plusHours(GardenConst.MARKET_TTL_HOURS));
        listingMapper.insert(listing);
        log.info("[garden] market list family={} item={} qty={} price={} listingId={}",
                familyId, itemCode, qty, unitPrice, listing.getId());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("listingId", listing.getId());
        out.put("itemCode", itemCode);
        out.put("qty", qty);
        out.put("unitPrice", unitPrice);
        out.put("expiresInHours", GardenConst.MARKET_TTL_HOURS);
        out.put("inventoryUsed", inventoryMapper.sumQty(familyId));
        out.put("alreadyDone", false);
        ledger.complete(familyId, opId, GardenOpLedger.clip(
                "把 " + itemCode + " ×" + qty + " 挂上市集,单价 " + unitPrice + " 园币"), out);
        return out;
    }

    // ---------- 列表 ----------

    /** 家庭在售挂单(未过期;mine 标记给挂单人看)。读时守卫与回仓在同一事务里,不会出现「标了过期却没回仓」 */
    @Transactional
    public List<Map<String, Object>> listings(Long familyId, String myUid) {
        expireStale(familyId);
        List<GardenListing> rows = listingMapper.selectList(new LambdaQueryWrapper<GardenListing>()
                .eq(GardenListing::getFamilyId, familyId)
                .eq(GardenListing::getStatus, "ACTIVE")
                .gt(GardenListing::getExpiresAt, LocalDateTime.now())
                .orderByAsc(GardenListing::getId));
        List<Map<String, Object>> out = new java.util.ArrayList<>();
        for (GardenListing r : rows) {
            CropDef crop = content.crop(r.getItemCode());
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("listingId", r.getId());
            m.put("itemCode", r.getItemCode());
            m.put("itemName", crop == null ? r.getItemName() : crop.name());
            m.put("qty", r.getQty());
            m.put("unitPrice", r.getUnitPrice());
            m.put("sellerUid", r.getSellerUid());
            m.put("mine", r.getSellerUid().equals(myUid));
            m.put("expiresInHours", java.time.Duration.between(
                    LocalDateTime.now(), r.getExpiresAt()).toHours());
            out.add(m);
        }
        return out;
    }

    // ---------- 购买 ----------

    /** 购买:锁定挂单 → 货回家庭仓 → 买家园币条件扣减(不足 1008)→ 卖家钱包加 */
    @Transactional
    public Map<String, Object> buy(Long familyId, GardenMember me, Long listingId, String opIdIn) {
        GardenListing listing = listingMapper.selectById(listingId);
        if (listing == null || !listing.getFamilyId().equals(familyId)) {
            throw new BizException(ResultCode.NOT_FOUND, "没有这个挂单");
        }
        if (listing.getSellerUid().equals(me.getPlayerUid())) {
            throw new BizException(ResultCode.BAD_REQUEST, "这是你自己挂的单,想撤走下架就行");
        }
        String opId = Ulid.orNext(opIdIn);
        GardenLog claimed = ledger.claim(familyId, me.getPlayerUid(), opId, "MARKET_BUY", null,
                listing.getItemCode(), null);
        if (claimed != null) {
            ledger.requireSameAction(claimed, "MARKET_BUY");
            Map<String, Object> identity = new LinkedHashMap<>();
            identity.put("listingId", listingId);
            identity.put("itemCode", listing.getItemCode());
            identity.put("qty", listing.getQty());
            identity.put("sellerUid", listing.getSellerUid());
            Map<String, Object> live = new LinkedHashMap<>();
            live.put("walletCoins", coinsOf(familyId, me.getPlayerUid()));
            live.put("inventoryUsed", inventoryMapper.sumQty(familyId));
            return ledger.replayReceipt(claimed, identity, live);
        }

        LocalDateTime now = LocalDateTime.now();
        int total = listing.getUnitPrice() * listing.getQty();
        // 锁序:挂单行 → 库存行 → 钱包行 → stat(全仓统一,见类注释)
        if (listingMapper.markSold(listingId, familyId, me.getPlayerUid(), now) == 0) {
            throw new BizException(ResultCode.CONFLICT, "这个挂单刚被别人买走或已下架");
        }
        inventoryMapper.upsertAdd(familyId, listing.getItemCode(), GardenConst.ITEM_TYPE_FRUIT, listing.getQty());
        if (walletMapper.deduct(familyId, me.getPlayerUid(), total) == 0) {
            long balance = coinsOf(familyId, me.getPlayerUid());
            throw new BizException(ResultCode.INSUFFICIENT_POINTS,
                    "园币不够,还差 " + Math.max(0, total - balance) + " 枚");
        }
        walletMapper.add(familyId, listing.getSellerUid(), total);
        statMapper.upsertDeltas(familyId, now.toLocalDate(), 0, 0, 0, 0, 0, 0);
        insertSignal(familyId, listing.getSellerUid(), opId, "MARKET_BUY", listing.getItemCode(),
                "挂单被家人买走 " + listing.getQty() + " 个,进账 " + total + " 园币");
        log.info("[garden] market buy family={} listing={} buyer={} seller={} total={}",
                familyId, listingId, me.getPlayerUid(), listing.getSellerUid(), total);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("listingId", listingId);
        out.put("itemCode", listing.getItemCode());
        out.put("qty", listing.getQty());
        out.put("totalPaid", total);
        out.put("sellerUid", listing.getSellerUid());
        out.put("walletCoins", coinsOf(familyId, me.getPlayerUid()));
        out.put("inventoryUsed", inventoryMapper.sumQty(familyId));
        out.put("alreadyDone", false);
        ledger.complete(familyId, opId, GardenOpLedger.clip(
                "从市集买下 " + listing.getItemCode() + " ×" + listing.getQty() + ",付给卖家 " + total + " 园币"), out);
        return out;
    }

    // ---------- 系统代售:园币买种子包(§12.2 系统常挂种子清单)----------

    /** 买种子包:seed_price × qty 园币(买家个人钱包),种子入家庭仓;只卖已解锁作物 */
    @Transactional
    public Map<String, Object> shopBuy(Long familyId, GardenMember me, String cropCode, Integer qty,
                                       Integer stage, String opIdIn) {
        if (cropCode == null || cropCode.isBlank()) {
            throw new BizException(ResultCode.BAD_REQUEST, "要买哪种种子,得说清楚");
        }
        if (qty == null || qty < 1) {
            throw new BizException(ResultCode.BAD_REQUEST, "要买几包,得说清楚");
        }
        CropDef crop = content.crop(cropCode);
        if (crop == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "没有这种种子");
        }
        if (stage != null && crop.unlockStage() > stage) {
            throw new BizException(ResultCode.BAD_REQUEST, "这种种子还没上架(第 " + crop.unlockStage() + " 阶开放)");
        }
        String opId = Ulid.orNext(opIdIn);
        GardenLog claimed = ledger.claim(familyId, me.getPlayerUid(), opId, "SHOP_BUY", null, cropCode, null);
        if (claimed != null) {
            ledger.requireSameAction(claimed, "SHOP_BUY");
            Map<String, Object> identity = new LinkedHashMap<>();
            identity.put("itemCode", GardenConst.seedItemCode(cropCode));
            identity.put("qty", qty);
            Map<String, Object> live = new LinkedHashMap<>();
            live.put("walletCoins", coinsOf(familyId, me.getPlayerUid()));
            live.put("inventoryUsed", inventoryMapper.sumQty(familyId));
            return ledger.replayReceipt(claimed, identity, live);
        }

        int total = crop.seedPrice() * qty;
        // 锁序:库存行 → 钱包行 → stat
        inventoryMapper.upsertAdd(familyId, GardenConst.seedItemCode(cropCode),
                GardenConst.ITEM_TYPE_CONSUMABLE, qty);
        if (walletMapper.deduct(familyId, me.getPlayerUid(), total) == 0) {
            long balance = coinsOf(familyId, me.getPlayerUid());
            throw new BizException(ResultCode.INSUFFICIENT_POINTS,
                    "园币不够,还差 " + Math.max(0, total - balance) + " 枚");
        }
        statMapper.upsertDeltas(familyId, LocalDateTime.now().toLocalDate(), 0, 0, 0, 0, total, 0);
        log.info("[garden] shop buy family={} crop={} qty={} total={} opId={}", familyId, cropCode, qty, total, opId);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("itemCode", GardenConst.seedItemCode(cropCode));
        out.put("qty", qty);
        out.put("coinsSpent", total);
        out.put("walletCoins", coinsOf(familyId, me.getPlayerUid()));
        out.put("inventoryUsed", inventoryMapper.sumQty(familyId));
        out.put("alreadyDone", false);
        ledger.complete(familyId, opId, GardenOpLedger.clip(
                "从系统代售买了 " + crop.name() + " 种子 ×" + qty + ",花了 " + total + " 园币"), out);
        return out;
    }

    // ---------- 下架 ----------

    /** 卖家下架:货回家庭仓(锁序:挂单行 → 库存行) */
    @Transactional
    public Map<String, Object> cancel(Long familyId, GardenMember me, Long listingId, String opIdIn) {
        GardenListing listing = listingMapper.selectById(listingId);
        if (listing == null || !listing.getFamilyId().equals(familyId)) {
            throw new BizException(ResultCode.NOT_FOUND, "没有这个挂单");
        }
        if (!listing.getSellerUid().equals(me.getPlayerUid())) {
            throw new BizException(ResultCode.FORBIDDEN, "只能下架自己挂的单");
        }
        String opId = Ulid.orNext(opIdIn);
        GardenLog claimed = ledger.claim(familyId, me.getPlayerUid(), opId, "MARKET_CANCEL", null,
                listing.getItemCode(), null);
        if (claimed != null) {
            ledger.requireSameAction(claimed, "MARKET_CANCEL");
            Map<String, Object> identity = new LinkedHashMap<>();
            identity.put("listingId", listingId);
            identity.put("itemCode", listing.getItemCode());
            identity.put("qty", listing.getQty());
            Map<String, Object> live = new LinkedHashMap<>();
            live.put("inventoryUsed", inventoryMapper.sumQty(familyId));
            return ledger.replayReceipt(claimed, identity, live);
        }
        if (listingMapper.markCancelled(listingId, familyId, me.getPlayerUid()) == 0) {
            throw new BizException(ResultCode.CONFLICT, "这个挂单刚被买走或已下架");
        }
        inventoryMapper.upsertAdd(familyId, listing.getItemCode(), GardenConst.ITEM_TYPE_FRUIT, listing.getQty());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("listingId", listingId);
        out.put("itemCode", listing.getItemCode());
        out.put("qty", listing.getQty());
        out.put("inventoryUsed", inventoryMapper.sumQty(familyId));
        out.put("alreadyDone", false);
        ledger.complete(familyId, opId, GardenOpLedger.clip(
                "把 " + listing.getItemCode() + " ×" + listing.getQty() + " 从市集收了回来"), out);
        return out;
    }

    // ---------- 过期回仓(读时守卫 + 清理任务)----------

    /** 读时守卫:把已过期的 ACTIVE 单标 EXPIRED 并回仓(逐单条件 UPDATE,防并发;与列表同事务) */
    private void expireStale(Long familyId) {
        for (GardenListing r : listingMapper.selectExpired(familyId, LocalDateTime.now())) {
            if (listingMapper.markExpired(r.getId()) > 0) {
                inventoryMapper.upsertAdd(familyId, r.getItemCode(), GardenConst.ITEM_TYPE_FRUIT, r.getQty());
                log.info("[garden] market expired family={} listing={} item={} qty={}",
                        familyId, r.getId(), r.getItemCode(), r.getQty());
            }
        }
    }

    // ---------- 内部 ----------

    /** 参考价上限:单果价 × 错季 0.5(当日判定)× 3(§12.2 家庭保护) */
    private int referencePriceCap(CropDef crop) {
        String season = GardenSeason.seasonOf(java.time.LocalDate.now());
        int unitPrice = GardenGrowth.sellPrice(crop.fruitPrice(),
                GardenSeason.inSeason(crop.seasons(), season));
        return unitPrice * 3;
    }

    private long coinsOf(Long familyId, String playerUid) {
        GardenWallet w = walletMapper.selectOne(new LambdaQueryWrapper<GardenWallet>()
                .eq(GardenWallet::getFamilyId, familyId)
                .eq(GardenWallet::getPlayerUid, playerUid));
        return w == null ? 0L : w.getCoins();
    }

    /**
     * 给卖家写一条通知型流水:op_id 由买家这笔成交的键确定性合成,
     * 于是「一笔成交恰好一条卖家通知」——重放、并发都不会重复写。
     */
    private void insertSignal(Long familyId, String actorUid, String buyerOpId, String action,
                              String cropCode, String detail) {
        GardenLog row = new GardenLog();
        row.setFamilyId(familyId);
        row.setActorUid(actorUid);
        row.setOpId(GardenConst.synthOpId('N', "market-sold", familyId, buyerOpId));
        row.setLamport(0L);
        row.setOrigin("IHOMY");
        row.setAction(action);
        row.setCropCode(cropCode);
        row.setDetail(GardenOpLedger.clip(detail));
        try {
            logMapper.insert(row);
        } catch (org.springframework.dao.DataIntegrityViolationException ignored) {
            // 同键通知已存在:忽略(通知行不是结算凭据)
        }
    }
}
