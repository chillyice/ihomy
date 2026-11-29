package com.ihomy.garden.service;

import com.ihomy.garden.content.GardenContent;
import com.ihomy.garden.content.RecipeDef;
import com.ihomy.garden.entity.GardenBuff;
import com.ihomy.garden.mapper.GardenBuffMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 短效增益(玩法稿 §14.2):吃下食谱 / 做成的干花束生效一段现实时间,到期自动失效。
 *
 * <p><b>为什么不落「效果快照」到 garden_buff</b>:表里只存 buff_code(= 食谱码)+ 到期时间,
 * 效果种类与数值每次读时从 content/recipes.json 解析——调数值只改内容表,历史行自动跟着走,
 * 也不会出现「同一道菜两张表数值打架」。代价是内容表删掉某道菜后它的存量行失效(按 NONE 处理),可接受。
 *
 * <p><b>叠加口径</b>(与 recipes.json 的 note 一致):单条 ≤ ×1.5(内容校验兜底)、
 * 同一 kind 同时生效 ≤2 条、全部短效增益同时 ≤3 条,<b>先到期先失效</b>——
 * 按 expire_at 升序取,满了就丢弃后面的(而不是按数值大小挑,否则玩家会看到「吃了不生效」却没有解释)。
 * 同 kind 多条是**相乘**(1.3 × 1.4),与成长链其它乘子同一算术,不用加法百分比。
 *
 * <p><b>作用域</b>:ALL 恒生效;VENUE 只作用于该场域的地块;USE 只作用于该用途(食/赏/材)的作物。
 * 浇水/施肥/卖价/经验/园币这类没有地块上下文的读取传 null,只吃 ALL 的。
 *
 * <p>3 秒进程内缓存:全景一次要问 36 块地,不能每块一次 SQL;写入(下厨)后立刻失效。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GardenBuffService {

    /** 同一 kind 同时生效上限 */
    public static final int MAX_SAME_KIND = 2;
    /** 全部短效增益同时生效上限 */
    public static final int MAX_TOTAL = 3;
    private static final long CACHE_MS = 3000;

    private final GardenBuffMapper buffMapper;
    private final GardenContent content;

    private record Cached(long atMs, List<Map<String, Object>> rows) {
    }

    private final Map<Long, Cached> cache = new ConcurrentHashMap<>();

    /** 下厨后立刻让本家缓存失效(下一读取按新行算) */
    public void invalidate(Long familyId) {
        cache.remove(familyId);
    }

    /** 写入一条增益(仅当食谱带短效效果);已到期的老行顺手清掉 */
    public void addFromRecipe(Long familyId, RecipeDef recipe, String playerUid, LocalDateTime now) {
        if (recipe == null || recipe.effect() == null || !recipe.effect().hasBuff()) {
            return;
        }
        buffMapper.deleteExpired(familyId, now);
        GardenBuff row = new GardenBuff();
        row.setFamilyId(familyId);
        row.setBuffCode(recipe.code());
        row.setMagnitude(java.math.BigDecimal.valueOf(
                "COOLDOWN_MIN".equals(recipe.effect().kind())
                        ? recipe.effect().magnitudeMinutes()
                        : recipe.effect().magnitudeBp()));
        row.setSource("RECIPE");
        row.setExpireAt(now.plusHours(recipe.effect().hours()));
        row.setCreatedBy(playerUid);
        buffMapper.insert(row);
        invalidate(familyId);
        log.info("[garden] buff add family={} code={} kind={} expire={}",
                familyId, recipe.code(), recipe.effect().kind(), row.getExpireAt());
    }

    /**
     * 某类增益当前的有效系数(bp):同类多条相乘、按到期升序吃满上限;没有 = 100。
     *
     * @param venue 地块场域(可 null = 无地块上下文,只吃 ALL)
     * @param use   作物用途 FOOD/ORNAMENT/MATERIAL(可 null)
     */
    public int bp(Long familyId, String kind, String venue, String use) {
        int product = 100;
        for (Map<String, Object> row : accepted(familyId, venue, use)) {
            if (!kind.equals(row.get("kind"))) {
                continue;
            }
            int bp = ((Number) row.get("bp")).intValue();
            product = (product * Math.max(1, bp)) / 100;
        }
        return product;
    }

    /** 照料冷却缩减合计(分钟,COOLDOWN_MIN 类增益求和;没有 = 0) */
    public int cooldownMinutes(Long familyId) {
        int sum = 0;
        for (Map<String, Object> row : accepted(familyId, null, null)) {
            if (!"COOLDOWN_MIN".equals(row.get("kind"))) {
                continue;
            }
            sum += ((Number) row.get("minutes")).intValue();
        }
        return sum;
    }

    /** 生效中的增益(全集,含被上限挤掉的;accepted 标出是否计入)——GET /garden/buffs 与全景共用 */
    public List<Map<String, Object>> activeRows(Long familyId) {
        return load(familyId);
    }

    /** 生效中的增益(俯瞰视图):只剩计入的那些 */
    public List<Map<String, Object>> acceptedRows(Long familyId) {
        return accepted(familyId, null, null);
    }

    /**
     * GET /garden/buffs:在手效果 + 各 kind 当前实际系数。
     *
     * <p>系数按「无地块上下文」求(只吃 ALL 作用域),场域/用途限定的增益在对应地块上另有加成,
     * 因此单独给 {@code scopedActive} 条数,并在前端提示「场域限定」——不把局部效果冒充全局。
     */
    public Map<String, Object> view(Long familyId) {
        List<Map<String, Object>> active = load(familyId);
        int scoped = 0;
        for (Map<String, Object> row : active) {
            if (Boolean.TRUE.equals(row.get("accepted")) && !"ALL".equals(row.get("scope"))) {
                scoped++;
            }
        }
        Map<String, Object> effects = new LinkedHashMap<>();
        for (String kind : List.of("GROWTH_BP", "YIELD_BP", "SELL_BP", "COIN_BP",
                "WATER_BP", "FERTILIZE_BP", "XP_BP", "FACILITY_BP", "PLATFORM_XP_BP")) {
            effects.put(kind, bp(familyId, kind, null, null));
        }
        effects.put("COOLDOWN_MIN", cooldownMinutes(familyId));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("buffs", active);
        out.put("acceptedCount", acceptedRows(familyId).size());
        out.put("scopedActive", scoped);
        out.put("maxTotal", MAX_TOTAL);
        out.put("maxSameKind", MAX_SAME_KIND);
        out.put("effects", effects);
        return out;
    }

    // ---------- 内部 ----------

    private List<Map<String, Object>> load(Long familyId) {
        long nowMs = System.currentTimeMillis();
        Cached hit = cache.get(familyId);
        if (hit != null && nowMs - hit.atMs() < CACHE_MS) {
            return hit.rows();
        }
        LocalDateTime now = LocalDateTime.now();
        List<GardenBuff> raw = buffMapper.selectActive(familyId, now);
        List<Map<String, Object>> rows = new ArrayList<>();
        int total = 0;
        Map<String, Integer> perKind = new LinkedHashMap<>();
        for (GardenBuff b : raw) {
            RecipeDef recipe = content.recipes() == null ? null : content.recipes().byCode(b.getBuffCode());
            RecipeDef.Effect effect = recipe == null ? null : recipe.effect();
            String kind = effect == null ? "NONE" : effect.kind();
            int cap = "COOLDOWN_MIN".equals(kind) ? effect.magnitudeMinutes() : effect.magnitudeBp();
            int used = perKind.getOrDefault(kind, 0);
            boolean accepted = effect != null && effect.hasBuff()
                    && total < MAX_TOTAL && used < MAX_SAME_KIND;
            if (accepted) {
                total++;
                perKind.put(kind, used + 1);
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("code", b.getBuffCode());
            row.put("name", recipe == null ? b.getBuffCode() : recipe.name());
            row.put("kind", kind);
            row.put("text", effect == null ? null : effect.text());
            row.put("scope", effect == null ? "ALL" : effect.scope());
            row.put("venue", effect == null ? null : effect.venue());
            row.put("use", effect == null ? null : effect.use());
            row.put("bp", "COOLDOWN_MIN".equals(kind) ? null : (cap <= 0 ? 100 : cap));
            row.put("minutes", "COOLDOWN_MIN".equals(kind) ? cap : null);
            row.put("expireAt", b.getExpireAt());
            row.put("remainingMinutes", Math.max(0, Duration.between(now, b.getExpireAt()).toMinutes()));
            row.put("accepted", accepted);
            rows.add(row);
        }
        cache.put(familyId, new Cached(nowMs, rows));
        return rows;
    }

    private List<Map<String, Object>> accepted(Long familyId, String venue, String use) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> row : load(familyId)) {
            if (!Boolean.TRUE.equals(row.get("accepted"))) {
                continue;
            }
            if (!appliesTo(row, venue, use)) {
                continue;
            }
            out.add(row);
        }
        return out;
    }

    private boolean appliesTo(Map<String, Object> row, String venue, String use) {
        String scope = (String) row.get("scope");
        if (scope == null || "ALL".equals(scope)) {
            return true;
        }
        if ("VENUE".equals(scope)) {
            return venue != null && venue.equals(row.get("venue"));
        }
        if ("USE".equals(scope)) {
            return use != null && use.equals(row.get("use"));
        }
        return false;
    }
}
