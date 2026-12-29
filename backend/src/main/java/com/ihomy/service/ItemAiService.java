package com.ihomy.service;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.ihomy.common.AiConst;
import com.ihomy.common.BizException;
import com.ihomy.common.ResultCode;
import com.ihomy.entity.Furniture;
import com.ihomy.entity.House;
import com.ihomy.entity.Room;
import com.ihomy.mapper.FurnitureMapper;
import com.ihomy.mapper.HouseMapper;
import com.ihomy.mapper.ItemMapper;
import com.ihomy.mapper.RoomMapper;
import com.ihomy.service.access.ContentAccessService;
import com.ihomy.service.access.ContentAccessService.VisibleFilter;
import com.ihomy.service.access.ViewerScope;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 物品定位 AI 语义(3期,V9.40;V9.49 改「本地规则优先 + LLM 兜底」):
 * 找物/放物默认走 ItemLocalParser 本地规则(零 token 离线);绑定 LLM 时本地覆盖不了才回 aiService.chatJson。
 * 找物:本地反向闭集匹配,或 LLM 提取关键词后内存打分(名称>别名>位置/家具/房间/房子);
 * 放物:本地正则抽取「把X放Y(的Z)里」,或 LLM 解析五级粒度目标(roomId/furnitureId 必须从上下文清单选防编造);
 * 收纳只解析并返回候选项，确认后客户端走物品写入事务。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ItemAiService {

    private static final String FIND_SYSTEM_PROMPT = """
            你是家庭物品定位助手。用户会用自然语言描述要找的物品(如"我的充电器在哪""谁看见遥控器了")。
            你的任务是从描述中提取用于查找物品的关键词:物品名(含常见叫法/别名)、可能的位置词(家具、房间、房子)。
            物品类型仅六种:KITCHENWARE(厨具)、INGREDIENT(食材)、DAILY(日化)、CLOTHES(衣服)、TOOL(工具)、OTHER(其他)。
            只输出 JSON 对象,不要输出任何其他内容:
            {"keywords": ["关键词1", "关键词2", "关键词3"], "type": null}
            keywords 提取 2~5 个:核心物品名(含常见叫法/别名/量词变体)、可能的放置位置词;type 仅在用户明确说出物品类别时填对应代码,否则必须为 null。""";

    private static final String PUT_SYSTEM_PROMPT = """
            你是家庭物品位置记录助手。用户会说"把X放在Y""X在Y的Z里"等,请解析出物品与位置。
            规则:
            1. 目标位置必须从给出的家具/房间清单中选择(furnitureId / roomId 只能填清单里已有的项),严禁编造;
            2. 用户提到家具时优先给 furnitureId(家具会决定房间);只提到房间(如"在客厅地上")给 roomId;
            3. 清单里找不到匹配的家具/房间时,对应字段填 null(物品仍会被记录,位置留空);
            4. type 仅六种:KITCHENWARE/INGREDIENT/DAILY/CLOTHES/TOOL/OTHER,判断不出填 OTHER;
            5. 物品名提取简短通用叫法(如"剪刀"),优先复用家庭里常用的叫法;aliases 数组给 3~5 个常见同义叫法;quantity/unit 仅在用户说明数量时给;
            6. 若用户描述的是已有物品换了位置(如"剪刀现在在厨房"),move 填 true;明确是新买的物品填 false。
               给出的已有物品清单形如「名称(别名1/别名2)」,不含位置信息,仅用于判断用户说的是否是已有物品。
            只输出 JSON 对象,不要输出任何其他内容:
            {"name":"物品名","aliases":["别名"],"type":"TOOL","position":"最上层抽屉","quantity":null,"unit":null,"roomId":null,"furnitureId":null,"move":true}""";

    private static final Set<String> ITEM_TYPES = Set.of("KITCHENWARE", "INGREDIENT", "DAILY", "CLOTHES", "TOOL", "OTHER");
    /** 上下文清单上限:防止大户型提示词膨胀(超出截断,按 id 升序保前 150) */
    private static final int CONTEXT_LIMIT = 150;

    private final AiService aiService;
    private final FamilyAiConfigService familyAiConfigService;
    private final ItemLocalParser itemLocalParser;
    private final SynonymService synonymService;
    private final HouseMapper houseMapper;
    private final RoomMapper roomMapper;
    private final FurnitureMapper furnitureMapper;
    private final ItemMapper itemMapper;
    private final ContentAccessService contentAccess;
    private final HouseShareService houseShareService;
    private final ObjectMapper mapper = new ObjectMapper();

    // ---------- 找物 ----------

    public Map<String, Object> find(ViewerScope viewer, String query) {
        // 协作共享的房子也参与找物:否则「我爱我家」的成员问「和岳府的钥匙在哪」会空手而归
        List<Long> sharedHouseIds = viewer.familyId() == null
                ? List.of() : houseShareService.sharedHouseIds(viewer.familyId());
        return withLocations(find(contentAccess.visibleFilter(viewer), query, sharedHouseIds));
    }

    @SuppressWarnings("unchecked")
    private Map<String,Object> withLocations(Map<String,Object> found) {
        var result = new LinkedHashMap<>(found);
        if (found.get("matches") instanceof List<?> rows)
            result.put("matches", ItemLocationInfo.describe((List<Map<String,Object>>) rows, mapper, roomMapper, furnitureMapper));
        return result;
    }

    /** 助手的找物工具只搜本家庭，在数据库检索与匹配排序前就排除其他家庭分享的物品。 */
    public Map<String, Object> findWithinFamily(ViewerScope viewer, String query) {
        VisibleFilter filter = contentAccess.visibleFilter(viewer);
        return find(new VisibleFilter(filter.getFamilyId(), filter.getAuthorId(), filter.getVisibilities(), filter.isAll()),
                query, List.of());
    }

    private Map<String, Object> find(VisibleFilter filter, String query, List<Long> sharedHouseIds) {
        Long familyId = filter.getFamilyId();
        String q = requireText(query, "请描述要找的物品");
        FamilyAiConfigService.Chain chain = familyAiConfigService.resolveChain(familyId, AiConst.FEATURE_ITEM_FIND);
        try {
            Map<String, Object> result = findWith(filter, q, chain.primary(), sharedHouseIds);
            if (hasMatches(result) || !chain.hasFallback()) return result;
            log.info("[AI找物] 主模型无命中,回退兜底模型 family={}", familyId);
            return findWith(filter, q, chain.fallback(), sharedHouseIds);
        } catch (AiConsentService.Required ignored) {
            // 保留本地关键词查找，拒绝授权不触发跨模型重试。
            return keywordMatches(filter, q, sharedHouseIds, null, false);
        }
    }

    /** 按单个模型配置找物:LOCAL/未配置 → 纯本地;LLM → 本地优先,无命中才 LLM */
    private Map<String, Object> findWith(VisibleFilter filter, String q, FamilyAiConfigService.AiConfig cfg,
                                         List<Long> sharedHouseIds) {
        boolean localOnly = cfg == null || cfg.type() == null || AiConst.TYPE_LOCAL.equals(cfg.type());
        if (localOnly) {
            return findResult(q, itemLocalParser.findLocal(filter, q, sharedHouseIds), true);
        }
        List<Map<String, Object>> localMatches = itemLocalParser.findLocal(filter, q, sharedHouseIds);
        if (!localMatches.isEmpty()) {
            return findResult(q, localMatches, true);
        }
        return llmFind(filter, q, cfg, sharedHouseIds);
    }

    private boolean hasMatches(Map<String, Object> result) {
        Object matches = result == null ? null : result.get("matches");
        return matches instanceof List && !((List<?>) matches).isEmpty();
    }

    /** LLM 找物兜底:提取关键词+类型 → 内存打分;模型不可用/异常回退原文关键词 */
    private Map<String, Object> llmFind(VisibleFilter filter, String q, FamilyAiConfigService.AiConfig cfg,
                                        List<Long> sharedHouseIds) {
        Long familyId = filter.getFamilyId();
        boolean aiParsed = true;
        JsonNode plan = null;
        try {
            plan = aiService.chatJson(familyId, AiConst.FEATURE_ITEM_FIND, cfg, FIND_SYSTEM_PROMPT, "用户找物描述:" + q);
        } catch (AiConsentService.Required denied) {
            throw denied;
        } catch (Exception e) {
            aiParsed = false;
            log.warn("[AI找物] AI 解析不可用,回退原文关键词 family={}", familyId);
        }
        return keywordMatches(filter, q, sharedHouseIds, plan, aiParsed);
    }

    private Map<String, Object> keywordMatches(VisibleFilter filter, String q, List<Long> sharedHouseIds,
                                                JsonNode plan, boolean aiParsed) {
        Long familyId = filter.getFamilyId();
        List<String> parsed = plan == null ? List.of() : strings(plan.get("keywords"));
        String type = plan == null ? null : normTypeOrNull(plan.path("type"));
        List<String> keywords = parsed.isEmpty() ? List.of(q.trim()) : parsed; // AI 拆解失败回退原文

        List<Map<String, Object>> matches = itemMapper.selectItemByFamily(familyId, null, null, null, null,
                        filter, sharedHouseIds, null, null)
                .stream()
                .filter(row -> type == null || type.equals(str(row.get("type"))))
                .map(row -> Map.entry(score(row, keywords), row))
                .filter(e -> e.getKey() > 0)
                .sorted((a, b) -> b.getKey() - a.getKey())
                .limit(20)
                .map(Map.Entry::getValue)
                .toList();

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("aiParsed", aiParsed);
        result.put("reply", matches.isEmpty() ? "没有找到相关物品" : "找到 " + matches.size() + " 件相关物品");
        result.put("keywords", keywords);
        result.put("matches", matches);
        return result;
    }

    private Map<String, Object> findResult(String q, List<Map<String, Object>> matches, boolean aiParsed) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("aiParsed", aiParsed);
        result.put("reply", matches.isEmpty() ? "没有找到相关物品" : "找到 " + matches.size() + " 件相关物品");
        result.put("keywords", List.of(q.trim()));
        result.put("matches", matches);
        return result;
    }

    /** 关键词打分:物品名 3 > 别名 2 > 位置/家具/房间/房子 1;任一关键词命中即保留 */
    private int score(Map<String, Object> row, List<String> keywords) {
        String name = str(row.get("name"));
        String aliases = str(row.get("aliases"));
        String position = str(row.get("position"));
        String furniture = str(row.get("furniture_name"));
        String room = str(row.get("room_name"));
        String house = str(row.get("house_name"));
        int s = 0;
        for (String kw : keywords) {
            String k = kw == null ? "" : kw.trim();
            if (k.isEmpty()) continue;
            if (name.contains(k)) s += 3;
            if (aliases.contains(k)) s += 2;
            if (position.contains(k) || furniture.contains(k) || room.contains(k) || house.contains(k)) s += 1;
        }
        return s;
    }

    // ---------- 放物 ----------

    public Map<String, Object> put(ViewerScope viewer, String text) {
        Long familyId = viewer.familyId();
        String q = requireText(text, "请描述物品放置位置");
        FamilyAiConfigService.Chain chain = familyAiConfigService.resolveChain(familyId, AiConst.FEATURE_ITEM_PUT);
        // 本地规则优先，预览不产生业务写入。
        ItemLocalParser.PutPlan localPlan = itemLocalParser.parsePut(familyId, q);
        if (localPlan != null) {
            return previewPut(viewer, localPlan);
        }
        if (!isLlm(chain.primary()) && !isLlm(chain.fallback())) {
            var draft = itemLocalParser.textOnly(q);
            if (draft != null) return previewPut(viewer, draft);
        }
        return putViaLlm(viewer, q, chain);
    }

    /** 本地解析不出时走 LLM:主模型优先,不足/失败再兜底 */
    private Map<String, Object> putViaLlm(ViewerScope viewer, String q, FamilyAiConfigService.Chain chain) {
        if (isLlm(chain.primary())) {
            try {
                return llmPut(viewer, q, chain.primary());
            } catch (RuntimeException e) {
                if (e instanceof AiConsentService.Required) throw e;
                if (chain.hasFallback() && isLlm(chain.fallback())) {
                    log.warn("[AI放物] 主模型失败,回退兜底模型 err={}", e.getMessage());
                    return llmPut(viewer, q, chain.fallback());
                }
                throw e;
            }
        }
        // 主模型是 LOCAL/未配置(本地已试过失败):兜底是 LLM 才回退,否则提示
        if (chain.hasFallback() && isLlm(chain.fallback())) {
            return llmPut(viewer, q, chain.fallback());
        }
        throw new BizException(ResultCode.BAD_REQUEST, "未能识别物品与位置,请换个说法(如「把温度计放厨房的橱柜里」)");
    }

    private boolean isLlm(FamilyAiConfigService.AiConfig c) {
        return c != null && AiConst.TYPE_LLM.equals(c.type());
    }

    /** LLM 放物兜底:解析五级粒度目标，返回需要用户核对的草稿 */
    private Map<String, Object> llmPut(ViewerScope viewer, String q, FamilyAiConfigService.AiConfig cfg) {
        Long familyId = viewer.familyId();
        JsonNode plan = aiService.chatJson(familyId, AiConst.FEATURE_ITEM_PUT, cfg, putSystemPrompt(),
                "家庭上下文清单:\n" + toJson(buildContext(viewer)) + "\n\n用户描述:" + q);

        String name = plan.path("name").asText("").trim();
        if (name.isEmpty()) {
            throw new BizException(ResultCode.BAD_REQUEST, "AI 未能识别物品名,请换个说法重试");
        }
        if (name.length() > 100) name = name.substring(0, 100);
        // 归一化:LLM 若给的是已知别名,改用规范词(防反向同义对)
        String canonical = synonymService.canonicalOf(name);
        if (canonical != null) name = canonical;
        String type = normType(plan.path("type").asText(null));
        String position = truncateTo(blankToNull(plan.path("position").asText(null)), 50);
        String aliases = joinAliases(plan.get("aliases"));
        BigDecimal quantity = plan.path("quantity").isNumber() ? plan.path("quantity").decimalValue() : null;
        String unit = truncateTo(blankToNull(plan.path("unit").asText(null)), 20);
        boolean move = plan.path("move").asBoolean(true);

        // 只认本家庭的房间/家具(防 LLM 编造或越权写入他家庭 id)
        Set<Long> roomIds = roomMapper.selectList(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<Room>()
                        .eq(Room::getFamilyId, familyId))
                .stream().map(Room::getId).collect(Collectors.toSet());
        Set<Long> furnitureIds = furnitureMapper.selectList(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<Furniture>()
                        .eq(Furniture::getFamilyId, familyId))
                .stream().map(Furniture::getId).collect(Collectors.toSet());
        Long furnitureId = validId(plan.path("furnitureId"), furnitureIds);
        Long roomId = validId(plan.path("roomId"), roomIds);
        Furniture furniture = furnitureId == null ? null : furnitureMapper.selectById(furnitureId);
        if (furnitureId != null) {
            if (furniture == null) {
                throw new BizException(ResultCode.NOT_FOUND, "家具不存在");
            }
            // 家具决定房间(与画布/裁剪的家具分配口径一致);家具在库中(roomId 空)时物品仅锚家具
            roomId = furniture.getRoomId();
        }

        return previewPut(viewer, new ItemLocalParser.PutPlan(
                name, aliases, type, position, quantity, unit, roomId, furnitureId, move));
    }

    private Map<String,Object> previewPut(ViewerScope viewer, ItemLocalParser.PutPlan p) {
        List<Long> shared = houseShareService.sharedHouseIds(viewer.familyId());
        var candidates = itemMapper.selectItemByFamily(viewer.familyId(),p.name(),null,null,null,
                contentAccess.visibleFilter(viewer),shared,null,null).stream()
                .filter(ItemLocationInfo::editable)
                .filter(row -> p.name().equalsIgnoreCase(str(row.get("name")).trim()) ||
                        java.util.Arrays.stream(str(row.get("aliases")).split("[,，/|、]"))
                                .map(String::trim).anyMatch(p.name()::equalsIgnoreCase))
                .toList();
        var result = new LinkedHashMap<String,Object>();
        result.put("plan",p);
        result.put("matches",ItemLocationInfo.describe(candidates, mapper, roomMapper, furnitureMapper));
        result.put("requiresConfirmation",true);
        return result;
    }

    /** 放物提示词:把当前同义词表规范词集合注入上下文,要求 LLM 优先复用 */
    private String putSystemPrompt() {
        String canonicals = synonymService.canonicalList();
        if (canonicals.isEmpty()) return PUT_SYSTEM_PROMPT;
        return PUT_SYSTEM_PROMPT + "\n家庭里常用的物品叫法(物品名优先从中复用,勿另造同义新词):" + canonicals;
    }

    // ---------- 上下文 ----------

    /** 家庭五级粒度上下文(房子/房间/家具 + 已有物品),供 AI 从清单中选目标与判定挪位 */
    private Map<String, Object> buildContext(ViewerScope viewer) {
        Long familyId = viewer.familyId();
        Map<String, Object> ctx = new LinkedHashMap<>();
        ctx.put("houses", houseMapper.selectList(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<House>()
                .eq(House::getFamilyId, familyId)).stream()
                .limit(CONTEXT_LIMIT)
                .map(h -> brief(h.getId(), h.getName()))
                .toList());
        ctx.put("rooms", roomMapper.selectList(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<Room>()
                .eq(Room::getFamilyId, familyId)).stream()
                .limit(CONTEXT_LIMIT)
                .map(r -> {
                    Map<String, Object> m = brief(r.getId(), r.getName());
                    m.put("floor", r.getFloor());
                    m.put("houseId", r.getHouseId());
                    return m;
                })
                .toList());
        ctx.put("furnitures", furnitureMapper.selectList(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<Furniture>()
                .eq(Furniture::getFamilyId, familyId)).stream()
                .limit(CONTEXT_LIMIT)
                .map(f -> {
                    Map<String, Object> m = brief(f.getId(), f.getName());
                    if (f.getRoomId() != null) m.put("roomId", f.getRoomId());
                    return m;
                })
                .toList());
        ctx.put("items", itemMapper.selectItemByFamily(familyId, null, null, null, null,
                        contentAccess.visibleFilter(viewer), null, CONTEXT_LIMIT, null).stream()
                .filter(ItemLocationInfo::editable)
                .map(row -> {
                    // 紧凑"名称(别名1/别名2)"文本:省 id(AI 无需回传物品 id,后端按名称/别名匹配)与 JSON 键名 token
                    String name = str(row.get("name"));
                    String aliases = str(row.get("aliases"));
                    return aliases.isEmpty() ? name : name + "(" + aliases.replace(",", "/") + ")";
                })
                .toList());
        return ctx;
    }

    private Map<String, Object> brief(Long id, String name) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("name", name);
        return m;
    }

    private String toJson(Object o) {
        try {
            return mapper.writeValueAsString(o);
        } catch (Exception e) {
            return "{}";
        }
    }

    // ---------- 小工具 ----------

    /** AI 返回的 id 必须在家庭清单内(防编造/防跨家庭),否则视为未识别 */
    private Long validId(JsonNode node, Set<Long> allowed) {
        if (node == null || !node.canConvertToLong()) return null;
        long v = node.asLong();
        return allowed.contains(v) ? v : null;
    }

    private String normType(String type) {
        String t = type == null ? "" : type.trim().toUpperCase(Locale.ROOT);
        return ITEM_TYPES.contains(t) ? t : "OTHER";
    }

    /** 找物用:AI 未给类型(或非法)返回 null=不按类型过滤;normType 的 OTHER 默认仅放物入参用 */
    private String normTypeOrNull(JsonNode node) {
        if (node == null || !node.isTextual()) return null;
        String t = node.asText("").trim().toUpperCase(Locale.ROOT);
        return ITEM_TYPES.contains(t) ? t : null;
    }

    private List<String> strings(JsonNode array) {
        List<String> out = new ArrayList<>();
        if (array != null && array.isArray()) {
            for (JsonNode n : array) {
                String s = n.asText("").trim();
                if (!s.isEmpty()) out.add(s);
            }
        }
        return out;
    }

    private String joinAliases(JsonNode array) {
        List<String> list = strings(array);
        if (list.isEmpty()) return null;
        String joined = String.join(",", list);
        return truncateTo(joined, 200);
    }

    private String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private String truncateTo(String s, int max) {
        if (s == null) return null;
        return s.length() <= max ? s : s.substring(0, max);
    }

    private String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }

    private String requireText(String s, String msg) {
        if (s == null || s.isBlank()) throw new BizException(ResultCode.BAD_REQUEST, msg);
        return s.trim();
    }
}
