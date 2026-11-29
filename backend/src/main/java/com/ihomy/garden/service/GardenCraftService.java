package com.ihomy.garden.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ihomy.common.BizException;
import com.ihomy.common.ResultCode;
import com.ihomy.garden.GardenConst;
import com.ihomy.garden.content.CropDef;
import com.ihomy.garden.content.GardenContent;
import com.ihomy.garden.content.RecipeDef;
import com.ihomy.garden.core.Ulid;
import com.ihomy.garden.entity.GardenInventory;
import com.ihomy.garden.entity.GardenLog;
import com.ihomy.garden.entity.GardenMember;
import com.ihomy.garden.mapper.GardenInventoryMapper;
import com.ihomy.garden.mapper.GardenLogMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * 材料链与下厨(玩法稿 §14.1/§14.2):3 条材料规则 + 16 道食谱,吃的是仓库里的果实、吐的是材料/陈列品/短效增益。
 *
 * <p><b>按标签吃</b>:什锦沙拉这类只写「USE_FOOD ×3、阶段 ≤1」,不写死作物码——
 * 挑选顺序固定为「阶段升序 → 作物码升序」,同一仓库状态永远吃同样的三样(可解释、可重放)。
 * 写死物品码的食谱(番茄浓汤等)照码扣。
 *
 * <p><b>家传两态</b>:同一道菜做满 family_heirloom_cooks(5)次 → 食谱变「家传」(展示层),
 * 次数 = garden_log 里 action=COOK、crop_code=食谱码 的行数。COOK 行同时是日志清理的豁免标记
 * (见 GardenLogMapper.xml 的清理条件),不会被 180 天清理删掉。
 *
 * <p>幂等:action=COOK,先占键再扣料;重试同键回放首次的吃/产/增益快照。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GardenCraftService {

    public static final String ACTION = "COOK";

    private final GardenInventoryMapper inventoryMapper;
    private final GardenLogMapper logMapper;
    private final GardenBuffService buffs;
    private final GardenContent content;
    private final GardenOpLedger ledger;

    /** GET /garden/recipes:材料规则 + 食谱(含材料够不够、做过几次、是否家传) */
    public Map<String, Object> view(Long familyId) {
        Map<String, Integer> stock = stock(familyId);
        Map<String, Integer> cooks = cookCounts(familyId);
        int heirloomAt = content.recipes().familyHeirloomCooks();
        List<Map<String, Object>> materials = new ArrayList<>();
        for (RecipeDef r : content.recipes().materials() == null
                ? List.<RecipeDef>of() : content.recipes().materials()) {
            materials.add(entryView(familyId, r, stock, cooks, heirloomAt, false));
        }
        List<Map<String, Object>> recipes = new ArrayList<>();
        for (RecipeDef r : content.recipes().recipes() == null
                ? List.<RecipeDef>of() : content.recipes().recipes()) {
            recipes.add(entryView(familyId, r, stock, cooks, heirloomAt, true));
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("heirloomCooks", heirloomAt);
        out.put("materials", materials);
        out.put("recipes", recipes);
        return out;
    }

    /** POST /garden/craft:做一次(材料 → 产物 + 短效增益);材料规则与食谱同端点,同键重放 */
    @Transactional
    public Map<String, Object> craft(Long familyId, GardenMember me, String code, String opIdIn) {
        RecipeDef recipe = content.recipes() == null ? null : content.recipes().byCode(code);
        if (recipe == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "没有这道菜/这个做法");
        }
        // 材料规则(榨花 / 精炼 / 取纤维)与食谱共用一个端点:两者都是「一组输入 → 一份产出」,
        // 差别只在材料没有「家传两态」(见入口面板 isRecipe=false 那一列)。
        boolean isDish = content.recipes().isRecipe(code);
        String opId = Ulid.orNext(opIdIn);
        GardenLog claimed = ledger.claim(familyId, me.getPlayerUid(), opId, ACTION, null, recipe.code(), null);
        if (claimed != null) {
            ledger.requireSameAction(claimed, ACTION);
            Map<String, Object> identity = new LinkedHashMap<>();
            identity.put("code", recipe.code());
            identity.put("name", recipe.name());
            Map<String, Object> live = new LinkedHashMap<>();
            live.put("inventoryUsed", inventoryMapper.sumQty(familyId));
            return ledger.replayReceipt(claimed, identity, live);
        }

        Map<String, Integer> stock = stock(familyId);
        Map<String, Integer> plan = planConsumption(recipe, stock);
        Map<String, Object> consumed = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> e : plan.entrySet()) {
            if (inventoryMapper.deduct(familyId, e.getKey(), e.getValue()) == 0) {
                throw new BizException(ResultCode.CONFLICT,
                        itemName(e.getKey()) + "不够,要 " + e.getValue() + " 份");
            }
            inventoryMapper.deleteIfZero(familyId, e.getKey());
            consumed.put(e.getKey(), e.getValue());
        }
        Map<String, Object> produced = new LinkedHashMap<>();
        if (recipe.output() != null && recipe.output().item() != null && recipe.output().qty() > 0) {
            String type = recipe.output().itemType() == null
                    ? GardenConst.ITEM_TYPE_CONSUMABLE : recipe.output().itemType();
            inventoryMapper.upsertAdd(familyId, recipe.output().item(), type, recipe.output().qty());
            produced.put("item", recipe.output().item());
            produced.put("name", recipe.output().name());
            produced.put("qty", recipe.output().qty());
            produced.put("itemType", type);
        }
        LocalDateTime now = LocalDateTime.now();
        if (recipe.effect() != null && recipe.effect().hasBuff()) {
            buffs.addFromRecipe(familyId, recipe, me.getPlayerUid(), now);
        }
        // 本次的 COOK 占位行已在事务里(claim 先插),cookCounts 读到的已含这一笔
        int cooksNow = cookCounts(familyId).getOrDefault(recipe.code(), 1);
        int heirloomAt = content.recipes().familyHeirloomCooks();
        // 家传只对食谱成立;材料规则做多少次都不会变成「家传菜」
        boolean heirloom = isDish && cooksNow >= heirloomAt;

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("code", recipe.code());
        out.put("name", recipe.name());
        out.put("group", recipe.group());
        out.put("consumed", consumed);
        out.put("produced", produced.isEmpty() ? null : produced);
        Map<String, Object> effect = new LinkedHashMap<>();
        if (recipe.effect() != null) {
            String kind = recipe.effect().kind();
            effect.put("kind", kind);
            // 冷却类用 minutes;NONE(纯转化材料)两项都不填,免得前端把 100 当成「+0%」
            effect.put("bp", "COOLDOWN_MIN".equals(kind) || "NONE".equals(kind)
                    ? null : recipe.effect().magnitudeBp());
            effect.put("minutes", "COOLDOWN_MIN".equals(kind) ? recipe.effect().magnitudeMinutes() : null);
            effect.put("hours", recipe.effect().hours());
            effect.put("text", recipe.effect().text());
            effect.put("applied", recipe.effect().hasBuff());
        }
        out.put("effect", effect);
        out.put("cooks", cooksNow);
        out.put("heirloom", heirloom);
        out.put("heirloomCooks", heirloomAt);
        out.put("inventoryUsed", inventoryMapper.sumQty(familyId));
        out.put("alreadyDone", false);
        ledger.complete(familyId, opId, GardenOpLedger.clip(
                (isDish ? "做好了" : "做出了") + recipe.name() + (heirloom && cooksNow == heirloomAt ? ",这道菜成了家传" : "")), out);
        log.info("[garden] craft family={} code={} cooked={} heirloom={} opId={}",
                familyId, recipe.code(), cooksNow, heirloom, opId);
        return out;
    }

    /** 同一道菜做过几次(COOK 行按食谱码计数;日志清理对 COOK 豁免) */
    public Map<String, Integer> cookCounts(Long familyId) {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (GardenLog row : logMapper.selectList(new LambdaQueryWrapper<GardenLog>()
                .eq(GardenLog::getFamilyId, familyId)
                .eq(GardenLog::getAction, ACTION))) {
            if (row.getCropCode() != null) {
                out.merge(row.getCropCode(), 1, Integer::sum);
            }
        }
        return out;
    }

    // ---------- 内部 ----------

    /**
     * 消耗计划(物品码 → 数量):按标签的输入先按「阶段升序 → 码升序」挑果实,再与按码的输入合并。
     * 计划先算全再扣——中途发现不够时一行都没扣(同一事务内抛错也会整体回滚)。
     */
    private Map<String, Integer> planConsumption(RecipeDef recipe, Map<String, Integer> stock) {
        Map<String, Integer> plan = new TreeMap<>();
        if (recipe.inputs() == null) {
            return plan;
        }
        // 按码的输入先占额,标签输入再从剩下的里挑(避免把某道菜点名要的果实先被标签吃掉)
        List<RecipeDef.Input> tagged = new ArrayList<>();
        for (RecipeDef.Input in : recipe.inputs()) {
            if (in.item() != null) {
                plan.merge(in.item(), in.qty(), Integer::sum);
            } else {
                tagged.add(in);
            }
        }
        for (Map.Entry<String, Integer> e : plan.entrySet()) {
            if (stock.getOrDefault(e.getKey(), 0) < e.getValue()) {
                throw new BizException(ResultCode.CONFLICT,
                        itemName(e.getKey()) + "不够,要 " + e.getValue() + " 份");
            }
        }
        Map<String, Integer> left = new TreeMap<>(stock);
        for (Map.Entry<String, Integer> e : plan.entrySet()) {
            left.merge(e.getKey(), -e.getValue(), Integer::sum);
        }
        for (RecipeDef.Input in : tagged) {
            List<CropDef> pool = tagPool(in);
            int need = in.qty();
            for (CropDef crop : pool) {
                if (need <= 0) {
                    break;
                }
                int have = Math.max(0, left.getOrDefault(crop.code(), 0));
                if (have <= 0) {
                    continue;
                }
                int take = Math.min(need, have);
                plan.merge(crop.code(), take, Integer::sum);
                left.merge(crop.code(), -take, Integer::sum);
                need -= take;
            }
            if (need > 0) {
                throw new BizException(ResultCode.CONFLICT,
                        tagName(in.tag()) + "不够,还差 " + need + " 份");
            }
        }
        return plan;
    }

    /** 标签可吃的作物池:用途匹配 + 阶段上限;固定「阶段升序 → 码升序」 */
    private List<CropDef> tagPool(RecipeDef.Input in) {
        String use = RecipeDef.useOfTag(in.tag());
        if (use == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "内容表里有认不出的材料类别:" + in.tag());
        }
        List<CropDef> pool = new ArrayList<>();
        for (CropDef crop : content.crops()) {
            if (!use.equals(crop.use())) {
                continue;
            }
            if (in.maxStage() != null && crop.unlockStage() > in.maxStage()) {
                continue;
            }
            pool.add(crop);
        }
        pool.sort(Comparator.comparingInt(CropDef::unlockStage).thenComparing(CropDef::code));
        return pool;
    }

    private Map<String, Object> entryView(Long familyId, RecipeDef r, Map<String, Integer> stock,
                                          Map<String, Integer> cooks, int heirloomAt, boolean recipe) {
        Map<String, Object> ev = new LinkedHashMap<>();
        ev.put("code", r.code());
        ev.put("name", r.name());
        ev.put("group", r.group());
        List<Map<String, Object>> inputs = new ArrayList<>();
        boolean ok = true;
        int heirloomAt2 = heirloomAt;
        for (RecipeDef.Input in : r.inputs() == null ? List.<RecipeDef.Input>of() : r.inputs()) {
            Map<String, Object> iv = new LinkedHashMap<>();
            if (in.item() != null) {
                int have = stock.getOrDefault(in.item(), 0);
                iv.put("item", in.item());
                iv.put("name", itemName(in.item()));
                iv.put("need", in.qty());
                iv.put("have", have);
                ok &= have >= in.qty();
            } else {
                List<CropDef> pool = tagPool(in);
                int have = 0;
                for (CropDef crop : pool) {
                    have += stock.getOrDefault(crop.code(), 0);
                }
                iv.put("tag", in.tag());
                iv.put("name", tagName(in.tag()));
                iv.put("maxStage", in.maxStage());
                iv.put("need", in.qty());
                iv.put("have", have);
                ok &= have >= in.qty();
            }
            inputs.add(iv);
        }
        ev.put("inputs", inputs);
        if (r.output() != null) {
            Map<String, Object> ovv = new LinkedHashMap<>();
            ovv.put("item", r.output().item());
            ovv.put("name", r.output().name());
            ovv.put("qty", r.output().qty());
            ovv.put("itemType", r.output().itemType());
            ev.put("output", ovv);
        }
        if (r.effect() != null) {
            Map<String, Object> eff = new LinkedHashMap<>();
            eff.put("kind", r.effect().kind());
            eff.put("bp", r.effect().bp());
            eff.put("minutes", r.effect().minutes());
            eff.put("scope", r.effect().scope());
            eff.put("venue", r.effect().venue());
            eff.put("use", r.effect().use());
            eff.put("hours", r.effect().hours());
            eff.put("text", r.effect().text());
            ev.put("effect", eff);
        }
        int cooked = cooks.getOrDefault(r.code(), 0);
        ev.put("cooks", cooked);
        ev.put("heirloom", cooked >= heirloomAt2);
        ev.put("canCraft", ok);
        return ev;
    }

    private Map<String, Integer> stock(Long familyId) {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (GardenInventory row : inventoryMapper.selectList(new LambdaQueryWrapper<GardenInventory>()
                .eq(GardenInventory::getFamilyId, familyId))) {
            out.put(row.getItemCode(), row.getQty() == null ? 0 : row.getQty());
        }
        return out;
    }

    /** 物品名:作物名 / 材料产物名 / 原码兜底 */
    private String itemName(String itemCode) {
        CropDef crop = content.crop(itemCode);
        if (crop != null) {
            return crop.name();
        }
        for (RecipeDef r : content.recipes().recipes() == null
                ? List.<RecipeDef>of() : content.recipes().recipes()) {
            if (r.output() != null && itemCode.equals(r.output().item()) && r.output().name() != null) {
                return r.output().name();
            }
        }
        for (RecipeDef r : content.recipes().materials() == null
                ? List.<RecipeDef>of() : content.recipes().materials()) {
            if (r.output() != null && itemCode.equals(r.output().item()) && r.output().name() != null) {
                return r.output().name();
            }
        }
        return itemCode;
    }

    private String tagName(String tag) {
        return switch (tag == null ? "" : tag) {
            case "USE_FOOD" -> "吃的";
            case "USE_ORNAMENTAL" -> "赏的";
            case "USE_MATERIAL" -> "材类";
            default -> tag;
        };
    }
}
