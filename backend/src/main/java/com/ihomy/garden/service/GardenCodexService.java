package com.ihomy.garden.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ihomy.garden.content.CodexDef;
import com.ihomy.garden.content.CropDef;
import com.ihomy.garden.content.GardenContent;
import com.ihomy.garden.core.GardenCodexSets;
import com.ihomy.garden.entity.GardenCodex;
import com.ihomy.garden.mapper.GardenCodexMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 图鉴三层与加成(玩法稿 §4.3/§4.4):<b>初识 1 / 熟悉 3 / 手记 5</b> 次收获,三层加成叠在成长链上。
 *
 * <p>三层子帽(全部读 content/codex.json,改数值不改代码):种 0.15%/种 封 15%、
 * 变体 0.2%/个 封 8%、套装 1%/套 封 10%,合计硬顶 +33%。套装层要点了册 · 成套(CHENGTAO)才计入——
 * 技能没点时面板照常展示「已集齐 N 套」,但 bp 不上账,回执里 setBp=0、setEnabled=false(不藏数)。
 *
 * <p>变体层按「各作物去重后的变体短码个数」求和:同一变体收十次只算一格(图鉴是收集,不是计数)。
 * 变体短码存 garden_codex.variant_codes(逗号分隔,FIND_IN_SET 判重追加),收获时写。
 *
 * <p>套装口径 = 按阶段:阶段 1–10 各一套,阶段 11+ 归「回填套」。一套「集齐」= 该阶段全部作物的
 * harvest_cnt ≥ 初识阈值(收过一次)。这是首版可判定的口径,类别套(食/赏/材)留到内容轮补。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GardenCodexService {

    /** 回填套(阶段 11 及以后)的展示键 */
    public static final String BACKFILL_SET = GardenCodexSets.BACKFILL;

    private final GardenCodexMapper codexMapper;
    private final GardenContent content;
    private final GardenGrowthService growth;

    /** 全景一次要问 36 块地:图鉴加成 3 秒进程内缓存,收获/记变体后立刻失效 */
    private static final long CACHE_MS = 3000;
    private record Cached(long atMs, Map<String, Integer> value) {
    }
    private final Map<Long, Cached> cache = new ConcurrentHashMap<>();

    /** 图鉴变了(新收获 / 新变体)→ 让本家加成缓存失效 */
    public void invalidate(Long familyId) {
        cache.remove(familyId);
    }

    /** 记录变体(收获时调用;地块无变体/老地块 variant 为 NULL 时跳过) */
    public void noteVariant(Long familyId, String cropCode, String variantCode) {
        if (cropCode == null || variantCode == null || variantCode.isBlank()) {
            return;
        }
        int rows = codexMapper.addVariant(familyId, cropCode, variantCode.trim());
        if (rows > 0) {
            log.info("[garden] codex new variant family={} crop={} variant={}", familyId, cropCode, variantCode);
        }
        invalidate(familyId);
    }

    /** 图鉴成长乘子(100 + 三层加成,已按各层子帽与总帽夹紧) */
    public int growthBp(Long familyId) {
        return 100 + bonusBp(familyId).getOrDefault("bp", 0);
    }

    /**
     * 三层明细(面板 / 回执共用):
     * crops(已收种数)/ variants(去重变体数)/ sets(集齐套数)/ 三个子帽后的 bp / 合计 bp。
     */
    public Map<String, Integer> bonusBp(Long familyId) {
        long nowMs = System.currentTimeMillis();
        Cached hit = cache.get(familyId);
        if (hit != null && nowMs - hit.atMs() < CACHE_MS) {
            return hit.value();
        }
        Map<String, Integer> value = computeBonusBp(familyId);
        cache.put(familyId, new Cached(nowMs, value));
        return value;
    }

    private Map<String, Integer> computeBonusBp(Long familyId) {
        CodexDef def = content.codex();
        Map<String, Integer> out = new LinkedHashMap<>();
        if (def == null) {
            out.put("crops", 0);
            out.put("variants", 0);
            out.put("sets", 0);
            out.put("cropBp", 0);
            out.put("variantBp", 0);
            out.put("setBp", 0);
            out.put("bp", 0);
            return out;
        }
        Map<String, GardenCodex> rows = rowsOf(familyId);
        int crops = 0;
        int variants = 0;
        for (GardenCodex row : rows.values()) {
            if (row.getHarvestCnt() != null && row.getHarvestCnt() > 0) {
                crops++;
            }
            variants += variantList(row.getVariantCodes()).size();
        }
        boolean setEnabled = setEnabled(familyId, def);
        int sets = completedSets(rows).size();

        int cropBp = Math.min(def.cropCapBp(), crops * def.perCropBp());
        int variantBp = Math.min(def.variantCapBp(), variants * def.perVariantBp());
        int setBp = setEnabled ? Math.min(def.setCapBp(), sets * def.perSetBp()) : 0;
        int total = def.totalCapBp() > 0
                ? Math.min(def.totalCapBp(), cropBp + variantBp + setBp)
                : cropBp + variantBp + setBp;
        out.put("crops", crops);
        out.put("variants", variants);
        out.put("sets", sets);
        out.put("cropBp", cropBp);
        out.put("variantBp", variantBp);
        out.put("setBp", setBp);
        out.put("bp", total);
        return out;
    }

    /** GET /garden/codex:逐种三层进度 + 套装进度 + 三层加成明细 */
    public Map<String, Object> view(Long familyId) {
        CodexDef def = content.codex();
        Map<String, GardenCodex> rows = rowsOf(familyId);
        List<Map<String, Object>> crops = new ArrayList<>();
        for (CropDef crop : content.crops()) {
            GardenCodex row = rows.get(crop.code());
            int cnt = row == null || row.getHarvestCnt() == null ? 0 : row.getHarvestCnt();
            String tier = def == null ? null : def.tierOf(cnt);
            Map<String, Object> cv = new LinkedHashMap<>();
            cv.put("code", crop.code());
            cv.put("name", crop.name());
            cv.put("use", crop.use());
            cv.put("stage", crop.unlockStage());
            cv.put("harvestCnt", cnt);
            cv.put("tier", tier);
            cv.put("tierName", def == null ? null : def.tierName(tier));
            cv.put("variants", row == null ? List.of() : variantList(row.getVariantCodes()));
            cv.put("firstHarvestAt", row == null ? null : row.getFirstHarvestAt());
            crops.add(cv);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("tiers", def == null ? null : Map.of(
                "initial", def.tiers().initial(),
                "familiar", def.tiers().familiar(),
                "manual", def.tiers().manual()));
        out.put("totalKinds", content.crops().size());
        out.put("sets", setProgress(rows));
        Map<String, Integer> bonus = bonusBp(familyId);
        Map<String, Object> bonusView = new LinkedHashMap<>(bonus);
        bonusView.put("setEnabled", def != null && setEnabled(familyId, def));
        bonusView.put("setRequiresSkill", def == null ? null : def.setRequiresSkill());
        bonusView.put("growthBp", 100 + bonus.getOrDefault("bp", 0));
        out.put("bonus", bonusView);
        out.put("crops", crops);
        return out;
    }

    /** 收获回执用:本次是否新变体(由 noteVariant 的 0/1 行反馈决定,调用方自己拼) */
    public List<String> variantList(String variantCodes) {
        if (variantCodes == null || variantCodes.isBlank()) {
            return List.of();
        }
        Set<String> set = new LinkedHashSet<>();
        for (String part : variantCodes.split(",")) {
            String code = part.trim();
            if (!code.isEmpty()) {
                set.add(code);
            }
        }
        return new ArrayList<>(set);
    }

    // ---------- 内部 ----------

    private Map<String, GardenCodex> rowsOf(Long familyId) {
        Map<String, GardenCodex> out = new LinkedHashMap<>();
        for (GardenCodex row : codexMapper.selectList(new LambdaQueryWrapper<GardenCodex>()
                .eq(GardenCodex::getFamilyId, familyId))) {
            out.put(row.getCropCode(), row);
        }
        return out;
    }

    private boolean setEnabled(Long familyId, CodexDef def) {
        String skill = def.setRequiresSkill();
        return skill == null || growth.levels(familyId).getOrDefault(skill, 0) >= 1;
    }

    /** 集齐的阶段套(键 = 阶段数字串或 BACKFILL) */
    private Set<String> completedSets(Map<String, GardenCodex> rows) {
        return new LinkedHashSet<>(GardenCodexSets.completed(stageSets(), code -> {
            GardenCodex row = rows.get(code);
            return row != null && row.getHarvestCnt() != null && row.getHarvestCnt() >= 1;
        }));
    }

    private List<Map<String, Object>> setProgress(Map<String, GardenCodex> rows) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map.Entry<String, List<CropDef>> e : stageSets().entrySet()) {
            int owned = 0;
            List<String> missing = new ArrayList<>();
            for (CropDef crop : e.getValue()) {
                GardenCodex row = rows.get(crop.code());
                boolean has = row != null && row.getHarvestCnt() != null && row.getHarvestCnt() >= 1;
                if (has) {
                    owned++;
                } else if (missing.size() < 12) {
                    missing.add(crop.code());
                }
            }
            Map<String, Object> sv = new LinkedHashMap<>();
            sv.put("code", e.getKey());
            sv.put("total", e.getValue().size());
            sv.put("owned", owned);
            sv.put("complete", owned == e.getValue().size());
            sv.put("missing", missing);
            out.add(sv);
        }
        return out;
    }

    /** 阶段套:阶段 1–10 各一套,阶段 11+ 并成一套回填套(分组逻辑在 core,成就判定共用) */
    private Map<String, List<CropDef>> stageSets() {
        return GardenCodexSets.stageSets(content.crops());
    }
}
