package com.ihomy.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.ihomy.common.BizException;
import com.ihomy.common.ResultCode;
import com.ihomy.dto.ItemLevelDTO;
import com.ihomy.entity.House;
import com.ihomy.entity.Room;
import com.ihomy.mapper.FurnitureMapper;
import com.ihomy.mapper.HouseMapper;
import com.ihomy.mapper.RoomMapper;
import com.ihomy.service.access.ViewerScope;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.util.*;

import static com.ihomy.common.ResultCode.BAD_REQUEST;

/** 楼层号是业务标识，顺序只是显示设置。外层写服务持有房屋行锁和事务。 */
@Service
@RequiredArgsConstructor
class PlanLevels {
    private static final Set<String> CONFIG = Set.of("scale","opacity","imageUrl","imageVisible","img","rulers");
    private static final TypeReference<LinkedHashMap<String,Object>> ROOT = new TypeReference<>() {};
    private final RoomMapper rooms;
    private final HouseMapper houses;
    private final FurnitureMapper cabinets;
    private final ItemService items;
    private final ObjectMapper json = new ObjectMapper();

    private static BizException invalid() {
        return new BizException(BAD_REQUEST, "楼层配置无效，未覆盖原图纸");
    }

    private static boolean numeric(String key) {
        try {
            return Integer.toString(Integer.parseInt(key)).equals(key);
        } catch (NumberFormatException ignored) {
            return false;
        }
    }

    static LinkedHashMap<String,Object> parse(ObjectMapper json, String data) {
        if (data == null || data.isBlank()) return new LinkedHashMap<>();
        if (data.getBytes(StandardCharsets.UTF_8).length > 65535) throw invalid();
        try {
            var root = json.readValue(data, ROOT);
            if (root == null) throw invalid();
            for (var entry : root.entrySet()) {
                if (numeric(entry.getKey()) && !(entry.getValue() instanceof Map<?,?>)) throw invalid();
            }
            if (root.containsKey("floorOrder") && !(root.get("floorOrder") instanceof List<?>)) throw invalid();
            return root;
        } catch (tools.jackson.core.JacksonException e) {
            throw invalid();
        }
    }

    static String checkedJson(ObjectMapper json, String data) {
        var config = parse(json, data);
        for (var e : config.entrySet()) {
            if (numeric(e.getKey())) {
                Map<?,?> layer = (Map<?,?>) e.getValue();
                for (String k : CONFIG) if (layer.get(k) != null) validate(k,layer.get(k));
            }
        }
        return data;
    }

    static List<String> images(ObjectMapper json, String data) {
        List<String> urls = new ArrayList<>();
        parse(json, data).forEach((key, level) -> {
            if (numeric(key) && level instanceof Map<?, ?> config && config.get("imageUrl") instanceof String url) {
                urls.add(url);
            }
        });
        return urls;
    }

    static double scale(ObjectMapper json, House h, int floor) {
        var level = parse(json,h.getFloorPlans()).get(String.valueOf(floor));
        return level instanceof Map<?,?> m && m.get("scale") instanceof Number n && n.doubleValue() > 0
                ? n.doubleValue() : 100d;
    }

    private static double number(Object value) {
        if (!(value instanceof Number n) || !Double.isFinite(n.doubleValue())) throw invalid();
        return n.doubleValue();
    }

    private static void point(Object v) {
        if (!(v instanceof Map<?,?> p)) throw invalid();
        number(p.get("x")); number(p.get("y"));
    }

    private static void validate(String key, Object v) {
        switch (key) {
            case "scale" -> { if (number(v) <= 0 || number(v) > 1e6) throw invalid(); }
            case "opacity" -> { if (number(v) < 0 || number(v) > 1) throw invalid(); }
            case "imageVisible" -> { if (!(v instanceof Boolean)) throw invalid(); }
            case "img" -> {
                point(v);
                if (number(((Map<?,?>) v).get("k")) <= 0) throw invalid();
            }
            case "imageUrl" -> {
                if (!(v instanceof String path) || !path.startsWith("/files/") || path.length() > 500
                        || path.contains("..") || path.contains("\\") || path.indexOf('?') >= 0) throw invalid();
            }
            case "rulers" -> {
                if (!(v instanceof List<?> list) || list.size() > 500) throw invalid();
                for (Object value : list) {
                    if (!(value instanceof Map<?,?> ruler) || ruler.get("id") == null) throw invalid();
                    point(ruler.get("a")); point(ruler.get("b"));
                }
            }
            default -> throw invalid();
        }
    }

    static List<Integer> order(Map<String,Object> root, Collection<Room> rows) {
        Set<Integer> levels = new TreeSet<>(Comparator.reverseOrder());
        for (String key : root.keySet()) if (numeric(key)) levels.add(Integer.valueOf(key));
        rows.forEach(r -> levels.add(r.getFloor()));
        if (levels.isEmpty()) levels.add(1);
        Set<Integer> ordered = new LinkedHashSet<>();
        if (root.get("floorOrder") instanceof List<?> list) {
            for (Object value : list) if (value instanceof Number n && levels.contains(n.intValue())) ordered.add(n.intValue());
        }
        ordered.addAll(levels);
        return new ArrayList<>(ordered);
    }

    static void patch(Map<String,Object> root, int floor, Map<String,Object> updates) {
        if (updates == null || updates.isEmpty() || !CONFIG.containsAll(updates.keySet())) throw invalid();
        Map<String,Object> changed = new LinkedHashMap<>();
        String id = String.valueOf(floor);
        if (root.get(id) instanceof Map<?,?> layer) layer.forEach((k,v) -> changed.put(k.toString(),v));
        updates.forEach((k,v) -> {
            if (v == null) changed.remove(k);
            else { validate(k,v); changed.put(k,v); }
        });
        root.put(id,changed);
    }

    void update(House h, ViewerScope viewer, ItemLevelDTO dto, PlanImpact.Relations dependencies) {
        if (dto.getHouseId() != null && !h.getId().equals(dto.getHouseId())) throw new BizException(ResultCode.NOT_FOUND);
        var config = parse(json,h.getFloorPlans());
        List<Room> all = rooms.selectList(new LambdaQueryWrapper<Room>().eq(Room::getHouseId,h.getId())
                .orderByAsc(Room::getId));
        List<Integer> order = order(config,all);
        Integer floor = dto.getFloor(), to = dto.getTargetFloor();
        String key = floor.toString();
        if (!numeric(key) || !order.contains(floor)) throw invalid();
        List<Room> layer = all.stream().filter(r -> floor.equals(r.getFloor())).toList();
        if (layer.stream().anyMatch(r -> !h.getFamilyId().equals(r.getFamilyId()))) throw new BizException(ResultCode.NOT_FOUND);
        // 保留没有画过户型的空层，避免添加第二层或迁走最后一个房间后第一层消失。
        for (Integer n : order) config.putIfAbsent(n.toString(),new LinkedHashMap<>());
        String action = dto.getAction();
        switch (action) {
            case "PATCH" -> {
                if (dto.getPatch() != null && dto.getPatch().get("imageUrl") instanceof String url) {
                    Object old = ((Map<?, ?>) config.get(key)).get("imageUrl");
                    ItemMedia.requireUpload(url, old instanceof String s ? s : null, viewer, false);
                }
                patch(config, floor, dto.getPatch());
                if (dto.getPatch().containsKey("scale")) {
                    var value = ((Map<?, ?>) config.get(key)).get("scale");
                    double unit = value instanceof Number n ? n.doubleValue() : 100;
                    for (Room r : layer) {
                        if (r.getDesign() == null || r.getGeometry() == null ||
                                RoomDesign.stillFits(json, r.getDesign(), r.getGeometry(), unit)) continue;
                        rooms.update(null, new LambdaUpdateWrapper<Room>().eq(Room::getId, r.getId())
                                .set(Room::getDesign, RoomDesign.review(json, r.getDesign())));
                    }
                }
            }
            case "ORDER" -> {
                var wanted = dto.getFloorOrder();
                if (wanted == null || wanted.size() != order.size() || !wanted.containsAll(order)) throw invalid();
                order = wanted;
            }
            case "ADD", "RENUMBER" -> {
                if (to == null || !numeric(to.toString()) || order.contains(to))
                    throw new BizException(BAD_REQUEST, "目标层号已存在或无效");
                if ("ADD".equals(action)) {
                    config.put(to.toString(), Map.of("scale",100));
                    order.addFirst(to);
                } else {
                    config.put(to.toString(), config.remove(key));
                    order.set(order.indexOf(floor),to);
                    if (!layer.isEmpty()) rooms.update(null, new LambdaUpdateWrapper<Room>()
                            .eq(Room::getHouseId,h.getId()).eq(Room::getFloor,floor).set(Room::getFloor,to));
                }
            }
            case "DELETE_FLOOR" -> {
                if (order.size() <= 1) throw new BizException(BAD_REQUEST, "不能删除最后一层");
                items.releaseRooms(viewer,layer,true);
                config.remove(key);
                order.remove(floor);
            }
            case "DELETE_ROOMS", "CLEAR", "MOVE_ROOMS" -> {
                List<Long> ids = dto.getRoomIds();
                if (ids == null || ids.isEmpty()) throw invalid();
                var chosen = layer.stream().filter(r -> ids.contains(r.getId())).toList();
                if (chosen.size() != ids.size()) throw new BizException(ResultCode.NOT_FOUND);
                if ("MOVE_ROOMS".equals(action)) {
                    PlanTransfer move = PlanTransfer.project(json, h, floor, to, dependencies);
                    if (!order.contains(to)) {
                        config.put(to.toString(), Map.of("scale", move.targetScale()));
                        order.addFirst(to);
                    }
                    rooms.update(null, new LambdaUpdateWrapper<Room>().eq(Room::getHouseId, h.getId())
                            .in(Room::getId, ids).set(Room::getFloor, to).setIncrBy(Room::getMountVersion, 1));
                    if (move.sourceScale() != move.targetScale()) {
                        move.outlines().forEach((id, shape) -> rooms.update(null, new LambdaUpdateWrapper<Room>()
                                .eq(Room::getId, id).set(Room::getGeometry, shape)));
                        if (!move.furniture().isEmpty()) cabinets.updateById(move.furniture());
                    }
                } else items.releaseRooms(viewer,chosen,"DELETE_ROOMS".equals(action));
            }
            default -> throw invalid();
        }
        if (!"PATCH".equals(action)) config.put("floorOrder", order);
        String output = json.writeValueAsString(config);
        if (output.getBytes(StandardCharsets.UTF_8).length > 65535) throw new BizException(BAD_REQUEST, "楼层配置过大，请减少标尺数量");
        houses.update(null,new LambdaUpdateWrapper<House>().eq(House::getId,h.getId()).set(House::getFloorPlans,output));
    }
}
