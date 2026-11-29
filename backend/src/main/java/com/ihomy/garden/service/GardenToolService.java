package com.ihomy.garden.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ihomy.common.BizException;
import com.ihomy.common.ResultCode;
import com.ihomy.garden.content.GardenContent;
import com.ihomy.garden.content.RecipeDef;
import com.ihomy.garden.content.ToolDef;
import com.ihomy.garden.core.GardenGrowth;
import com.ihomy.garden.core.Ulid;
import com.ihomy.garden.entity.GardenInventory;
import com.ihomy.garden.entity.GardenLog;
import com.ihomy.garden.entity.GardenMember;
import com.ihomy.garden.entity.GardenTool;
import com.ihomy.garden.entity.GardenWallet;
import com.ihomy.garden.entity.GardenWorld;
import com.ihomy.garden.mapper.GardenInventoryMapper;
import com.ihomy.garden.mapper.GardenStatMapper;
import com.ihomy.garden.mapper.GardenToolMapper;
import com.ihomy.garden.mapper.GardenWalletMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * 工具强化(玩法稿 §13):洒水壶 / 营养土 / 剪刀三件,1–5 级,费用 20/40/80/160/240 园币
 * 外加花汁与精炼花露(工具升级吃「下厨的产出」——这是材料链唯一的常规消耗出口)。
 *
 * <p><b>只作用于自己那一处</b>:洒水壶放大浇水加成、营养土放大施肥加成、剪刀放大收获产量;
 * 三件之间不相乘、也不进成长链公共乘子——否则一把满级壶就能影响到别的系统,数值会失控。
 *
 * <p>等级 0 = 出厂(garden_tool 不建行),强化第一次才插行;uk_family_tool 兜底并发,
 * `upsertLevelUp` 的 `level = level + 1` 让并发两次升级各算一级(服务层先判上限,超过 5 级不可能到)。
 *
 * <p>幂等:走统一重放(action=TOOL_UPGRADE)。先占键再校验费用/材料,失败回滚连带删占位行;
 * 重试同键回放首次快照(升到几级、花了什么),余额与仓容取「现在」。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GardenToolService {

    public static final String ACTION = "TOOL_UPGRADE";

    private final GardenToolMapper toolMapper;
    private final GardenInventoryMapper inventoryMapper;
    private final GardenWalletMapper walletMapper;
    private final GardenStatMapper statMapper;
    private final GardenWorldService worldService;
    private final GardenContent content;
    private final GardenOpLedger ledger;

    /** 工具当前等级(无行 = 0 级 = 出厂) */
    public Map<String, Integer> levels(Long familyId) {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (GardenTool row : toolMapper.selectList(new LambdaQueryWrapper<GardenTool>()
                .eq(GardenTool::getFamilyId, familyId))) {
            out.put(row.getToolCode(), row.getLevel() == null ? 0 : row.getLevel());
        }
        return out;
    }

    /** 某件工具的效果系数(bp):0 级 = 100 */
    public int bp(Long familyId, String toolCode) {
        ToolDef def = content.tool(toolCode);
        if (def == null) {
            return 100;
        }
        Integer level = levels(familyId).get(toolCode);
        return def.bpAt(level == null ? 0 : level);
    }

    /** 照料动作的工具有效系数:WATER → 洒水壶、FERTILIZE → 营养土,其余 = 100 */
    public int careBp(Long familyId, String action) {
        return switch (action) {
            case "WATER" -> bp(familyId, "WATERING_CAN");
            case "FERTILIZE" -> bp(familyId, "NUTRIENT_SOIL");
            default -> 100;
        };
    }

    /** 收获产量的工具系数(剪刀 YIELD_BP) */
    public int yieldBp(Long familyId) {
        return bp(familyId, "SHEARS");
    }

    /** GET /garden/tools:三件工具当前等级、效果、下一步费用与材料缺额(缺什么明码给) */
    public Map<String, Object> view(Long familyId) {
        GardenWorld world = worldService.ensureWorld(familyId);
        int stage = worldService.stageOf(world);
        Map<String, Integer> levels = levels(familyId);
        Map<String, Integer> stock = stock(familyId);
        List<Map<String, Object>> tools = new ArrayList<>();
        for (ToolDef def : content.tools()) {
            int level = levels.getOrDefault(def.code(), 0);
            ToolDef.Upgrade next = def.stepFrom(level);
            Map<String, Object> tv = new LinkedHashMap<>();
            tv.put("code", def.code());
            tv.put("name", def.name());
            tv.put("effect", def.effect());
            tv.put("effectText", def.effectText());
            tv.put("level", level);
            tv.put("maxLevel", def.maxLevel());
            tv.put("bp", def.bpAt(level));
            tv.put("unlockStage", def.unlockStage());
            tv.put("unlocked", stage >= def.unlockStage());
            tv.put("maxed", level >= def.maxLevel());
            if (next != null) {
                Map<String, Integer> missing = new LinkedHashMap<>();
                if (next.items() != null) {
                    for (Map.Entry<String, Integer> e : new TreeMap<>(next.items()).entrySet()) {
                        int have = stock.getOrDefault(e.getKey(), 0);
                        if (have < e.getValue()) {
                            missing.put(e.getKey(), e.getValue() - have);
                        }
                    }
                }
                Map<String, Object> nv = new LinkedHashMap<>();
                nv.put("toLevel", next.toLevel());
                nv.put("coins", next.coins());
                nv.put("items", next.items() == null ? Map.of() : new TreeMap<>(next.items()));
                nv.put("missing", missing);
                nv.put("bp", def.bpAt(next.toLevel()));
                tv.put("next", nv);
            }
            tools.add(tv);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("tools", tools);
        out.put("walletCoins", coinsOf(familyId, null));
        return out;
    }

    /** POST /garden/tools/{code}/upgrade:升一级(园币 + 材料),先占键再结算 */
    @Transactional
    public Map<String, Object> upgrade(Long familyId, GardenMember me, String toolCode, String opIdIn) {
        ToolDef def = content.tool(toolCode);
        if (def == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "没有这件工具");
        }
        GardenWorld world = worldService.ensureWorld(familyId);
        int stage = worldService.stageOf(world);

        String opId = Ulid.orNext(opIdIn);
        GardenLog claimed = ledger.claim(familyId, me.getPlayerUid(), opId, ACTION, null, def.code(), null);
        if (claimed != null) {
            ledger.requireSameAction(claimed, ACTION);
            Map<String, Object> identity = new LinkedHashMap<>();
            identity.put("toolCode", def.code());
            identity.put("name", def.name());
            Map<String, Object> live = new LinkedHashMap<>();
            live.put("level", levels(familyId).getOrDefault(def.code(), 0));
            live.put("walletCoins", coinsOf(familyId, me.getPlayerUid()));
            live.put("inventoryUsed", inventoryMapper.sumQty(familyId));
            return ledger.replayReceipt(claimed, identity, live);
        }
        if (stage < def.unlockStage()) {
            throw new BizException(ResultCode.FORBIDDEN,
                    "第 " + def.unlockStage() + " 阶段才能强化" + def.name() + "(现在是第 " + stage + " 阶)");
        }
        int fromLevel = levels(familyId).getOrDefault(def.code(), 0);
        if (fromLevel >= def.maxLevel()) {
            throw new BizException(ResultCode.CONFLICT, def.name() + "已经满级了");
        }
        ToolDef.Upgrade step = def.stepFrom(fromLevel);
        if (step == null) {
            throw new BizException(ResultCode.CONFLICT, "内容表缺这一级,联系运维处理");
        }

        LocalDate today = LocalDate.now();
        // 材料:逐项条件扣减(0 行 = 不够),明细进回执;空耗不会发生(扣完才升)
        Map<String, Integer> itemsSpent = new TreeMap<>();
        if (step.items() != null) {
            for (Map.Entry<String, Integer> e : new TreeMap<>(step.items()).entrySet()) {
                if (e.getValue() <= 0) {
                    continue;
                }
                if (inventoryMapper.deduct(familyId, e.getKey(), e.getValue()) == 0) {
                    GardenInventory row = inventoryMapper.selectOne(new LambdaQueryWrapper<GardenInventory>()
                            .eq(GardenInventory::getFamilyId, familyId)
                            .eq(GardenInventory::getItemCode, e.getKey()));
                    int have = row == null || row.getQty() == null ? 0 : row.getQty();
                    throw new BizException(ResultCode.CONFLICT,
                            itemName(e.getKey()) + "不够,要 " + e.getValue() + " 份,现在只有 " + have + " 份");
                }
                inventoryMapper.deleteIfZero(familyId, e.getKey());
                itemsSpent.put(e.getKey(), e.getValue());
            }
        }
        int coins = Math.max(0, step.coins());
        if (coins > 0) {
            walletMapper.insertIgnore(familyId, me.getPlayerUid());
            if (walletMapper.deduct(familyId, me.getPlayerUid(), coins) == 0) {
                long balance = coinsOf(familyId, me.getPlayerUid());
                throw new BizException(ResultCode.INSUFFICIENT_POINTS,
                        "园币不够,还差 " + Math.max(0, coins - balance) + " 枚");
            }
            statMapper.upsertDeltas(familyId, today, 0, 0, 0, 0, coins, 0);
        }
        toolMapper.upsertLevelUp(familyId, def.code());
        int level = fromLevel + 1;

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("toolCode", def.code());
        out.put("name", def.name());
        out.put("fromLevel", fromLevel);
        out.put("level", level);
        out.put("maxLevel", def.maxLevel());
        out.put("toolBp", def.bpAt(level));
        out.put("coinsSpent", coins);
        out.put("itemsSpent", itemsSpent);
        out.put("walletCoins", coinsOf(familyId, me.getPlayerUid()));
        out.put("inventoryUsed", inventoryMapper.sumQty(familyId));
        out.put("alreadyDone", false);
        ledger.complete(familyId, opId, GardenOpLedger.clip(
                "把" + def.name() + "升到了 " + level + " 级"), out);
        log.info("[garden] tool upgrade family={} tool={} {}->{} coins={} opId={}",
                familyId, def.code(), fromLevel, level, coins, opId);
        return out;
    }

    // ---------- 内部 ----------

    private Map<String, Integer> stock(Long familyId) {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (GardenInventory row : inventoryMapper.selectList(new LambdaQueryWrapper<GardenInventory>()
                .eq(GardenInventory::getFamilyId, familyId))) {
            out.put(row.getItemCode(), row.getQty() == null ? 0 : row.getQty());
        }
        return out;
    }

    private long coinsOf(Long familyId, String playerUid) {
        LambdaQueryWrapper<GardenWallet> qw = new LambdaQueryWrapper<GardenWallet>()
                .eq(GardenWallet::getFamilyId, familyId);
        if (playerUid != null) {
            qw.eq(GardenWallet::getPlayerUid, playerUid);
        }
        List<GardenWallet> rows = walletMapper.selectList(qw);
        if (playerUid != null) {
            return rows.isEmpty() || rows.get(0).getCoins() == null ? 0 : rows.get(0).getCoins();
        }
        return rows.stream().mapToLong(w -> w.getCoins() == null ? 0 : w.getCoins()).sum();
    }

    /** 材料名(取自 recipes.json 的 materials 产物名):回执文案要能直接念出来 */
    private String itemName(String itemCode) {
        if (content.recipes() != null && content.recipes().materials() != null) {
            for (RecipeDef r : content.recipes().materials()) {
                if (r.output() != null && itemCode.equals(r.output().item())) {
                    return r.output().name() == null ? itemCode : r.output().name();
                }
            }
        }
        return itemCode;
    }
}
