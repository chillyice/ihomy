package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.common.DictConst;
import com.ihomy.entity.Furniture;
import com.ihomy.entity.Item;
import com.ihomy.mapper.FurnitureMapper;
import com.ihomy.mapper.RoomMapper;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.util.*;

/** 仅处理已按可见性过滤过的列表。各房间解析一次，不随查询结果返回轮廓、柜子尺寸。 */
final class ItemLocationInfo {
    private ItemLocationInfo() {}

    static List<Map<String,Object>> describe(List<Map<String,Object>> rows, ObjectMapper json,
                                             RoomMapper rooms, FurnitureMapper cabinets) {
        if (rows.isEmpty()) return rows;
        Set<Long> roomIds = new HashSet<>(), cabinetIds = new HashSet<>();
        for (var row : rows) {
            if (!yes(row,"can_map") || !(row.get("room_id") instanceof Number room)) continue;
            roomIds.add(room.longValue());
            if (yes(row,"furniture_placed") && row.get("furniture_id") instanceof Number cabinet)
                cabinetIds.add(cabinet.longValue());
        }
        Map<Long,FloorPlanShape> shapes = new HashMap<>();
        if (!roomIds.isEmpty()) for (var room : rooms.selectByIds(roomIds)) {
            try {
                shapes.put(room.getId(),new FloorPlanShape(json,room.getGeometry()));
            } catch (BizException ignored) {
                // 残缺的历史轮廓只返回文字，允许从房间入口修复。
            }
        }
        Map<Long,Long> inside = new HashMap<>();
        Map<Long,Integer> facing = new HashMap<>();
        if (!cabinetIds.isEmpty()) for (Furniture f : cabinets.selectByIds(cabinetIds)) {
            FloorPlanShape shape = shapes.get(f.getRoomId());
            if (f.getRotation() != null && f.getRotation() != 0) facing.put(f.getId(), f.getRotation());
            if (shape != null && shape.fits(f)) inside.put(f.getId(),f.getRoomId());
        }
        return rows.stream().map(row -> {
            var result = describe(row, shapes, inside);
            Integer angle = facing.get(id(row.get("furniture_id")));
            if (angle != null) {
                var point = new ItemLocations.Point(coordinate(row.get("rel_x")), coordinate(row.get("rel_y"))).turn(angle);
                result.put("rel_x", point.x());
                result.put("rel_y", point.y());
            }
            return result;
        }).toList();
    }

    static boolean editable(Map<String,Object> row) {
        return yes(row,"can_edit");
    }

    private static boolean yes(Map<String,Object> row, String k) {
        return Boolean.TRUE.equals(row.get(k)) || "1".equals(String.valueOf(row.get(k)));
    }
    private static Long id(Object value) {
        return value instanceof Number number ? number.longValue() : null;
    }
    private static BigDecimal coordinate(Object value) {
        if (!(value instanceof Number n)) return null;
        BigDecimal v = new BigDecimal(n.toString());
        return v.signum() >= 0 && v.compareTo(BigDecimal.ONE) <= 0 ? v : null;
    }

    static Map<String,Object> describe(Map<String,Object> row, Map<Long,FloorPlanShape> shapes, Map<Long,Long> inside) {
        Map<String,Object> result = new LinkedHashMap<>(row);
        Long room = id(row.get("room_id")), cabinet = id(row.get("furniture_id"));
        FloorPlanShape shape = room == null || !yes(row,"can_map") ? null : shapes.get(room);
        boolean inRoom = shape != null && cabinet != null && room.equals(inside.get(cabinet));
        boolean placed = cabinet != null && yes(row,"furniture_placed");
        BigDecimal x = coordinate(row.get("rel_x")), y = coordinate(row.get("rel_y"));
        boolean precise = false;
        if (shape != null && x != null && y != null && DictConst.MARK_MANUAL.equals(row.get("mark_source"))) {
            if (cabinet == null) {
                Item pin = new Item();
                pin.setRelX(x);
                pin.setRelY(y);
                precise = shape.contains(shape.position(pin));
            } else precise = inRoom;
        }
        result.put("can_map", shape == null ? 0 : 1);
        result.put("location_level", precise ? "point" : inRoom ? "furniture" : shape != null ? "room" : "text");
        if (editable(row)) {
            result.put("outside", placed && shape != null && !inRoom);
            result.put("check_mark", !precise && (row.get("rel_x") != null || row.get("rel_y") != null
                    || DictConst.MARK_MANUAL.equals(row.get("mark_source"))));
        }
        return result;
    }
}
