package com.ihomy.service;

import cn.hutool.core.text.TextSimilarity;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ihomy.entity.Furniture;
import com.ihomy.entity.Room;
import com.ihomy.mapper.FurnitureMapper;
import com.ihomy.mapper.ItemMapper;
import com.ihomy.mapper.RoomMapper;
import com.ihomy.service.access.ContentAccessService;
import com.ihomy.service.access.ViewerScope;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 物品定位「本地规则解析」(V9.49 第一层):零 token、离线、毫秒级,替代 LLM 做常见找物/放物解析。
 * 找物=闭集反向匹配(把家庭已知的名称/别名/位置/家具/房间/房子当候选词,检查是否出现在用户 query 里,双向包含 + 短词近似);
 * 放物=正则抽取「把X放Y(的Z)里」结构,目标 roomId/furnitureId 从家庭清单闭集子串匹配(防编造)。
 * 只做第一层规则匹配;embedding 语义兜底为后续优化,本层不实现。LLM 兜底由 ItemAiService 在本层不自信时接管。
 */
@Service
@RequiredArgsConstructor
public class ItemLocalParser {

    /** 放物结构:可选「把」+ 物品名 + 动作词 + 位置描述 */
    private static final Pattern PUT_RE = Pattern.compile(
            "^(?:把)?(.+?)(?:放(?:在|到|进|入)?|收(?:在|进|到)?|摆(?:在|到|进)?|搁(?:在|到)?|塞(?:在|到|进)?)(.+)$");
    /** 尾部方位词(剥离后剩下的才是可匹配的目标名称) */
    private static final Pattern TAIL_PARTICLES = Pattern.compile(
            "(?:里|上|内|中|下|上面|下面|里面|中间|旁边|处|顶部|底下|内部|外面|之上|之下)$");
    /** 类型关键词(规则判断,默认 OTHER) */
    private static final Map<String, String> TYPE_KEYWORDS = Map.ofEntries(
            Map.entry("KITCHENWARE", "锅 碗 瓢 盆 刀 铲 勺 筷 叉 盘 杯 壶 砧板 锅铲"),
            Map.entry("INGREDIENT", "菜 米 面 油 盐 酱 醋 糖 肉 蛋 水果 蔬菜 调料 食材"),
            Map.entry("DAILY", "洗发水 沐浴露 肥皂 香皂 牙膏 牙刷 毛巾 纸巾 洗衣液 洗洁精 日化"),
            Map.entry("CLOTHES", "衣 裤 袜 鞋 帽 围巾 手套 外套 毛衣 裙子 衣服"),
            Map.entry("TOOL", "锤 螺丝刀 扳手 钳 剪 电钻 梯子 锯 工具"));

    private final ItemMapper itemMapper;
    private final RoomMapper roomMapper;
    private final FurnitureMapper furnitureMapper;
    private final SynonymService synonymService;
    private final ContentAccessService contentAccess;

    /** 放物解析结果(供 ItemAiService 预览;aliases/quantity/unit 本地规则不强求) */
    public record PutPlan(String name, String aliases, String type, String position,
                          BigDecimal quantity, String unit, Long roomId, Long furnitureId, boolean move) {
    }

    // ---------- 找物 ----------

    /** 闭集反向匹配:家庭物品行(name/aliases/position/room/furniture/house)逐候选词查是否为 query 子串,命中打分排序 */
    public List<Map<String, Object>> findLocal(ViewerScope viewer, String query) {
        return findLocal(contentAccess.visibleFilter(viewer), query);
    }

    List<Map<String, Object>> findLocal(ContentAccessService.VisibleFilter filter, String query) {
        return findLocal(filter, query, null);
    }

    /**
     * 带协作房子的找物:sharedHouseIds 非空时把共享房子里的物品也纳入候选
     * (共享房里别人录的 PRIVATE 仍按 SQL 片段过滤,只有作者本人可见)。
     */
    List<Map<String, Object>> findLocal(ContentAccessService.VisibleFilter filter, String query, List<Long> sharedHouseIds) {
        String q = query == null ? "" : query.trim();
        if (q.isEmpty()) return List.of();
        // 同义词变体:原文 + 把 query 中命中的别名替换为组内其它成员,任一叫法都能命中同一条
        List<String> variants = synonymService.expand(q);
        return itemMapper.selectItemByFamily(filter.getFamilyId(), null, null, null, null, filter, sharedHouseIds, null, null)
                .stream()
                .map(row -> Map.entry(maxScore(row, variants), row))
                .filter(e -> e.getKey() > 0)
                .sorted((a, b) -> b.getKey() - a.getKey())
                .limit(20)
                .map(Map.Entry::getValue)
                .toList();
    }

    /** 对每行取所有变体的最大得分(同义词扩展后的最佳命中) */
    private int maxScore(Map<String, Object> row, List<String> variants) {
        int best = 0;
        for (String v : variants) {
            best = Math.max(best, score(row, v));
        }
        return best;
    }

    /** 反向打分:名称 3 > 别名 2(逗号 split 逐个匹配) > 位置/家具/房间/房子各 1;任一命中即保留 */
    private int score(Map<String, Object> row, String query) {
        int s = 0;
        if (hit(str(row.get("name")), query)) s += 3;
        String aliases = str(row.get("aliases"));
        if (!aliases.isEmpty()) {
            for (String a : aliases.split("[,，/|、]")) {
                String al = a.trim();
                if (!al.isEmpty() && hit(al, query)) {
                    s += 2;
                    break;
                }
            }
        }
        if (hit(str(row.get("position")), query)) s += 1;
        if (hit(str(row.get("furniture_name")), query)) s += 1;
        if (hit(str(row.get("room_name")), query)) s += 1;
        if (hit(str(row.get("house_name")), query)) s += 1;
        return s;
    }

    /** 双向包含 + 短词近似(长度≥2 且长度差≤1 时按 LCS 相似度 ≥0.6 视为近似命中) */
    private boolean hit(String candidate, String query) {
        if (candidate == null || candidate.isBlank() || query == null || query.isBlank()) return false;
        String c = candidate.trim().toLowerCase(Locale.ROOT);
        String q = query.trim().toLowerCase(Locale.ROOT);
        if (c.isEmpty() || q.isEmpty()) return false;
        if (c.contains(q) || q.contains(c)) return true;
        if (c.length() >= 2 && q.length() >= 2 && Math.abs(c.length() - q.length()) <= 1) {
            return TextSimilarity.similar(c, q) >= 0.6;
        }
        return false;
    }

    // ---------- 放物 ----------

    /**
     * 本地放物解析:返回 plan,或 null(不自信——解析不出物品名或位置,由 ItemAiService 回退 LLM)。
     * move 恒为 true(本地规则「已存在即挪位更新、否则新增」,无法表达「同名新购」,后者由 LLM 兜底)。
     */
    public PutPlan parsePut(Long familyId, String text) {
        String q = text == null ? "" : text.trim();
        Matcher m = PUT_RE.matcher(q);
        if (!m.matches()) return null;
        String name = m.group(1).trim();
        String locDesc = m.group(2).trim();
        if (name.isEmpty() || name.length() > 100 || locDesc.isEmpty()) return null;

        // 同义词归一化:命中则 name=规范词、aliases=组内其余成员(修正「手纸」等别名不被类型词识别与重复建档)
        String canonical = synonymService.canonicalOf(name);
        String aliases = null;
        if (canonical != null) {
            name = canonical;
            List<String> aliasList = synonymService.aliasesOf(canonical);
            if (!aliasList.isEmpty()) aliases = String.join(",", aliasList);
        }

        String loc = stripTailParticles(locDesc);
        if (loc.isEmpty()) return null;

        List<Room> rooms = roomMapper.selectList(new LambdaQueryWrapper<Room>().eq(Room::getFamilyId, familyId));
        List<Furniture> furnitures = furnitureMapper.selectList(new LambdaQueryWrapper<Furniture>()
                .eq(Furniture::getFamilyId, familyId));

        // 只接受描述中出现的完整名称。重名留给用户核对，不能由数据库返回顺序决定。
        var cabinets = longest(furnitures, loc, Furniture::getName);
        var spaces = longest(rooms, loc, Room::getName);
        if (cabinets.size() > 1 || (cabinets.isEmpty() && spaces.size() > 1)) {
            return new PutPlan(name, aliases, guessType(name), locDesc, null, null, null, null, true);
        }
        Furniture furniture = cabinets.isEmpty() ? null : cabinets.getFirst();
        Room room = spaces.size() == 1 ? spaces.getFirst() : null;
        if (furniture == null && room == null) return null;
        if (room != null && furniture != null && !room.getId().equals(furniture.getRoomId())) {
            // “玄关柜”可能只是柜名，不能把其中的“玄关”误当成用户另选的房间。
            if (loc.replace(furniture.getName(), "").contains(room.getName())) {
                return new PutPlan(name, aliases, guessType(name), locDesc, null, null, null, null, true);
            }
            room = null;
        }
        Long furnitureId = furniture == null ? null : furniture.getId();
        Long roomId = furniture != null ? furniture.getRoomId() : room.getId();
        String position = extractPosition(loc, furniture, room);
        String type = guessType(name);
        return new PutPlan(name, aliases, type, position, null, null, roomId, furnitureId, true);
    }

    /** 目标不存在时也允许用户在核对页另选地点，不新建柜子或房间。 */
    public PutPlan textOnly(String text) {
        Matcher m = PUT_RE.matcher(text == null ? "" : text.trim());
        if (!m.matches()) return null;
        String name = m.group(1).trim(), position = m.group(2).trim();
        if (name.isBlank() || name.length() > 100 || position.isBlank()) return null;
        return new PutPlan(name,null,guessType(name),position,null,null,null,null,true);
    }

    private static <T> List<T> longest(List<T> list, String text, java.util.function.Function<T, String> nameFn) {
        List<T> best = new java.util.ArrayList<>();
        int length = 0;
        String query = text.toLowerCase(Locale.ROOT);
        for (T t : list) {
            String name = nameFn.apply(t);
            if (name == null || name.isBlank()) continue;
            String candidate = name.trim().toLowerCase(Locale.ROOT);
            if (candidate.length() < length || !query.contains(candidate)) continue;
            if (candidate.length() > length) {
                best.clear();
                length = candidate.length();
            }
            best.add(t);
        }
        return best;
    }

    /** 助手只操作本家庭可编辑的精确名称，不使用亲友圈摘要或相似度候选。 */
    public List<Map<String,Object>> ownNamed(ViewerScope viewer, String name) {
        return itemMapper.selectItemByFamily(viewer.familyId(), name, null, null, null,
                contentAccess.visibleFilter(viewer), null, null, null).stream()
                .filter(ItemLocationInfo::editable)
                .filter(row -> name.equalsIgnoreCase(str(row.get("name")).trim()))
                .toList();
    }

    /** 从位置描述里去掉命中的家具/房间名与连接词后,剩下的作为位置词(如「最上层」) */
    private String extractPosition(String loc, Furniture furniture, Room room) {
        String rest = loc;
        if (furniture != null && furniture.getName() != null) rest = rest.replace(furniture.getName(), " ");
        if (room != null && room.getName() != null) rest = rest.replace(room.getName(), " ");
        rest = rest.replace("的", " ").trim();
        rest = stripTailParticles(rest).trim();
        return rest.isEmpty() ? null : rest;
    }

    private String stripTailParticles(String s) {
        Matcher m = TAIL_PARTICLES.matcher(s);
        while (m.find()) {
            s = s.substring(0, m.start());
            m = TAIL_PARTICLES.matcher(s);
        }
        return s.trim();
    }

    /** 规则判断物品类型:命中任一关键词即归类,否则 OTHER */
    private String guessType(String q) {
        String query = q.toLowerCase(Locale.ROOT);
        for (Map.Entry<String, String> e : TYPE_KEYWORDS.entrySet()) {
            for (String kw : e.getValue().split(" ")) {
                if (!kw.isEmpty() && query.contains(kw)) return e.getKey();
            }
        }
        return "OTHER";
    }

    private String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }
}
