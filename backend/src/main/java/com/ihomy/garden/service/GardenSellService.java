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
import com.ihomy.garden.entity.GardenLog;
import com.ihomy.garden.entity.GardenMember;
import com.ihomy.garden.entity.GardenWallet;
import com.ihomy.garden.mapper.GardenInventoryMapper;
import com.ihomy.garden.mapper.GardenLogMapper;
import com.ihomy.garden.mapper.GardenPlotMapper;
import com.ihomy.garden.mapper.GardenStatMapper;
import com.ihomy.garden.mapper.GardenWalletMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 卖出(系统收购,玩法稿 §12.2):把仓库里的果实按参考价卖给系统——设计原文点名的保底出口
 * (「否则挂单没人买会卡死经济」),也是满仓禁收(§4.13)的唯一 P1 仓库出口。
 * 参考价 = 单果价 × 错季 0.5 × 节气卖价事件 bp(与收获入账同模型);园币进卖出者钱包。
 *
 * <p>幂等(契约 §0 / §11.4):先占键({@link GardenOpLedger#claim})再查库存与结算——
 * 「首笔恰好卖空库存」后的同键重试因此不会被 409 拦下,而是原样回放首次回执。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GardenSellService {

    private final GardenContent content;
    private final GardenInventoryMapper inventoryMapper;
    private final GardenWalletMapper walletMapper;
    private final GardenStatMapper statMapper;
    private final GardenLogMapper logMapper;
    private final GardenPlotMapper plotMapper;
    private final GardenGrowthService growth;
    private final GardenBuffService buffs;
    private final GardenOpLedger ledger;

    /** 卖出果实给系统(§12.2 系统收购):先占键 → 库存条件扣减 → 参考价入账 → SELL 流水 */
    @Transactional
    public Map<String, Object> sell(Long familyId, GardenMember me, String itemCode, Integer qty, String opIdIn) {
        if (itemCode == null || itemCode.isBlank()) {
            throw new BizException(ResultCode.BAD_REQUEST, "要卖什么,得说清楚");
        }
        if (qty == null || qty < 1) {
            throw new BizException(ResultCode.BAD_REQUEST, "要卖多少,得说清楚");
        }
        CropDef crop = content.crop(itemCode);
        if (crop == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "这不是能卖的东西");
        }
        String opId = Ulid.orNext(opIdIn);
        GardenLog claimed = ledger.claim(familyId, me.getPlayerUid(), opId, "SELL", null, itemCode, null);
        if (claimed != null) {
            ledger.requireSameAction(claimed, "SELL");
            Map<String, Object> identity = new LinkedHashMap<>();
            identity.put("itemCode", itemCode);
            identity.put("qty", qty);
            Map<String, Object> live = new LinkedHashMap<>();
            live.put("inventoryUsed", inventoryMapper.sumQty(familyId));
            live.put("inventoryCap", inventoryCap(familyId));
            live.put("walletCoins", coinsOf(familyId, me.getPlayerUid()));
            return ledger.replayReceipt(claimed, identity, live);
        }

        GardenInventory row = inventoryMapper.selectOne(new LambdaQueryWrapper<GardenInventory>()
                .eq(GardenInventory::getFamilyId, familyId)
                .eq(GardenInventory::getItemCode, itemCode));
        if (row == null) {
            // 仓里根本没这东西(含跨家庭成员:别人的收成也在自家仓,不会落到我这里)
            throw new BizException(ResultCode.CONFLICT,
                    "仓库里没有 " + itemCode + ",不够卖 " + qty + " 个");
        }
        if (!GardenConst.ITEM_TYPE_FRUIT.equals(row.getItemType())) {
            throw new BizException(ResultCode.BAD_REQUEST, "种子不是收成,系统不回收");
        }
        if (row.getQty() == null || row.getQty() < qty) {
            throw new BizException(ResultCode.CONFLICT,
                    "仓库里只有 " + (row.getQty() == null ? 0 : row.getQty()) + " 个,不够卖 " + qty + " 个");
        }

        LocalDateTime now = LocalDateTime.now();
        LocalDate today = now.toLocalDate();
        String season = GardenSeason.seasonOf(today);
        boolean inSeason = GardenSeason.inSeason(crop.seasons(), season);
        int unitPrice = GardenGrowth.sellPrice(crop.fruitPrice(), inSeason);
        int priceBp = growth.scheduleOf(familyId).priceBp(today);
        // 整批出货(§4.2.4):同种一次卖 ≥ 10 份,回收额 ×1.05
        int batchBp = qty >= GardenConst.MARKET_BATCH_MIN_QTY ? GardenConst.MARKET_BATCH_BONUS_BP : 100;
        // 短效增益:卖价类(蓝莓派)×1.2 与园币类(向日葵蜜)×1.2,独立乘子、不并进 priceBp(节气事件口径)
        int buffBp = GardenGrowth.combineBp(buffs.bp(familyId, "SELL_BP", null, null),
                buffs.bp(familyId, "COIN_BP", null, null));
        // 三个 bp 因子(节气事件 / 整批 / 短效增益)只在整个回收额上四舍五入一次:100^3 = 1e6。
        // 算式收在 GardenGrowth.sellCoins 里,分母写错一次就是 100 倍差距(2026-11-29 修的真缺陷)。
        int coinsGranted = GardenGrowth.sellCoins(unitPrice, qty, priceBp, batchBp, buffBp);

        // 条件扣减:库存不足即 0 行(并发/库存变动安全);归零即删行(与种子包同口径)
        if (inventoryMapper.deduct(familyId, itemCode, qty) == 0) {
            throw new BizException(ResultCode.CONFLICT, "仓库里的库存刚被别的成员动了,刷新后再试");
        }
        inventoryMapper.deleteIfZero(familyId, itemCode);
        walletMapper.insertIgnore(familyId, me.getPlayerUid());
        walletMapper.add(familyId, me.getPlayerUid(), coinsGranted);
        statMapper.upsertDeltas(familyId, today, 0, 0, 0, coinsGranted, 0, 0);
        log.info("[garden] sell family={} item={} qty={} coins={} priceBp={} opId={}",
                familyId, itemCode, qty, coinsGranted, priceBp, opId);

        Map<String, Object> out = receipt(familyId, me, itemCode, qty, false, unitPrice, coinsGranted,
                crop.seedPrice() * qty, inSeason ? 1 : 0, priceBp, batchBp, buffBp);
        ledger.complete(familyId, opId, GardenOpLedger.clip(
                "把 " + itemCode + " ×" + qty + " 卖给了系统,进账 " + coinsGranted + " 园币"), out);
        return out;
    }

    // ---------- 内部 ----------

    private Map<String, Object> receipt(Long familyId, GardenMember me, String itemCode, Integer qty,
                                        boolean alreadyDone, Integer unitPrice, Integer coinsGranted,
                                        Integer seedCost, Integer inSeason, Integer priceBp, Integer batchBp,
                                        Integer buffBp) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("itemCode", itemCode);
        out.put("qty", qty);
        out.put("alreadyDone", alreadyDone);
        out.put("inventoryUsed", inventoryMapper.sumQty(familyId));
        out.put("inventoryCap", inventoryCap(familyId));
        out.put("walletCoins", coinsOf(familyId, me.getPlayerUid()));
        if (unitPrice != null) {
            out.put("unitPrice", unitPrice);        // 参考单价(核本)
            out.put("coinsGranted", coinsGranted);
            out.put("seedCost", seedCost);          // 种子参考成本(核本:这批的种子价)
            out.put("inSeason", inSeason != null && inSeason == 1);
            out.put("priceBp", priceBp == null ? 100 : priceBp);
            out.put("batchBp", batchBp == null ? 100 : batchBp);  // 整批出货加成(≥10 份 ×1.05,§4.2.4;数字不藏)
            if (buffBp != null && buffBp != 100) {
                out.put("buffBp", buffBp);                        // 卖价/园币类短效增益合计系数(§14.2)
            }
        }
        return out;
    }

    private int inventoryCap(Long familyId) {
        return GardenConst.WAREHOUSE_BASE + GardenConst.WAREHOUSE_PER_PLOT * plotMapper.countAll(familyId)
                + growth.warehouseBonus(familyId);
    }

    private long coinsOf(Long familyId, String playerUid) {
        GardenWallet wallet = walletMapper.selectOne(new LambdaQueryWrapper<GardenWallet>()
                .eq(GardenWallet::getFamilyId, familyId)
                .eq(GardenWallet::getPlayerUid, playerUid));
        return wallet == null ? 0L : wallet.getCoins();
    }
}
