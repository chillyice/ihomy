package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.common.ResultCode;
import com.ihomy.entity.Furniture;
import com.ihomy.entity.House;
import com.ihomy.entity.Room;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 预览和提交使用同一份换算。相对标点不变，未摆放家具的宽深本来就是厘米。 */
record PlanTransfer(double sourceScale, double targetScale, Map<Long, String> outlines, List<Furniture> furniture) {
    private static BigDecimal value(BigDecimal input, double ratio, boolean length) {
        BigDecimal raw = input.multiply(BigDecimal.valueOf(ratio));
        BigDecimal value = raw.setScale(2, RoundingMode.HALF_UP);
        if (value.precision() > 12 || length && value.signum() <= 0) {
            throw new BizException(ResultCode.BAD_REQUEST, "目标层比例尺使家具尺寸或坐标超出范围");
        }
        return raw;
    }

    private static boolean hasOutline(Room r) {
        String shape = r.getGeometry();
        return shape != null && !shape.isBlank() && !"[]".equals(shape.trim());
    }

    static PlanTransfer project(ObjectMapper json, House h, int from, Integer to, PlanImpact.Relations selected) {
        if (to == null || from == to || selected == null || selected.rooms().isEmpty()) {
            throw new BizException(ResultCode.BAD_REQUEST, "请选择其他楼层");
        }
        double a = PlanLevels.scale(json, h, from);
        double b = PlanLevels.scale(json, h, to);
        double ratio = b / a;
        if (!Double.isFinite(ratio) || ratio <= 0) throw new BizException(ResultCode.BAD_REQUEST, "楼层比例尺无效");
        Map<Long, String> outlines = new LinkedHashMap<>();
        for (Room r : selected.rooms()) {
            if (hasOutline(r)) {
                String geometry = ratio == 1 ? r.getGeometry() : new FloorPlanShape(json, r.getGeometry()).scaled(json, ratio);
                outlines.put(r.getId(), geometry);
            }
        }
        List<Furniture> moved = new ArrayList<>();
        Map<Long, FloorPlanShape> rooms = new LinkedHashMap<>();
        if (ratio != 1) for (Furniture f : selected.furniture()) {
            if (f.getX() == null && f.getY() == null) continue;
            if (FloorPlanShape.center(f) == null) {
                throw new BizException(ResultCode.BAD_REQUEST, "请先补齐家具位置和尺寸");
            }
            Furniture patch = new Furniture();
            patch.setId(f.getId());
            patch.setX(value(f.getX(), ratio, false));
            patch.setY(value(f.getY(), ratio, false));
            patch.setW(value(f.getW(), ratio, true));
            patch.setH(value(f.getH(), ratio, true));
            FloorPlanShape room = rooms.computeIfAbsent(f.getRoomId(), id -> outlines.containsKey(id)
                    ? new FloorPlanShape(json, outlines.get(id)) : null);
            ItemLocations.roundPlacement(room, patch);
            moved.add(patch);
        }
        return new PlanTransfer(a, b, outlines, moved);
    }

    List<String> overlaps(ObjectMapper json, List<Room> target) {
        if (outlines.isEmpty()) return List.of();
        var projected = outlines.values().stream().map(g -> new FloorPlanShape(json, g)).toList();
        return target.stream().filter(PlanTransfer::hasOutline).filter(r -> {
            var existing = new FloorPlanShape(json, r.getGeometry());
            return projected.stream().anyMatch(existing::overlaps);
        }).map(Room::getName).toList();
    }
}
