package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.common.ResultCode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** 门窗距有向墙段起点的距离，单位米。未确认的门窗不参与绘制和定位。 */
record RoomDesign(String floor, Double height, List<Opening> openings, Boolean review) {
    private static final Set<String> MATERIALS = Set.of("wood", "tile", "walnut", "stone", "linen");
    record Opening(Integer edge, String type, Double offset, Double width,
                   Double sill, Double height, Integer swing) {}

    private static BizException invalid() {
        return new BizException(ResultCode.BAD_REQUEST, "请核对材质、墙高和门窗尺寸，门窗需在墙内且互不重叠");
    }

    private static boolean range(Double value, double min, double max) {
        return value != null && Double.isFinite(value) && value >= min && value <= max;
    }

    static String checked(ObjectMapper json, String raw, String geometry, double scale) {
        RoomDesign d;
        try {
            d = json.readValue(raw, RoomDesign.class);
        } catch (RuntimeException e) {
            throw invalid();
        }
        if (d == null || d.floor == null || !MATERIALS.contains(d.floor)
                || d.height != null && !range(d.height, 1, 12) || Boolean.TRUE.equals(d.review) || d.openings == null
                || d.openings.size() > 64 || !Double.isFinite(scale) || scale <= 0) throw invalid();
        FloorPlanShape shape = d.openings.isEmpty() ? null : new FloorPlanShape(json, geometry);
        List<Opening> accepted = new ArrayList<>();
        for (Opening o : d.openings) {
            if (o == null || o.type == null || !Set.of("door", "window", "open").contains(o.type)
                    || o.edge == null || o.edge < 0 || o.edge >= shape.edges()
                    || !range(o.offset, 0, 1000) || !range(o.width, .1, 50)
                    || !range(o.sill, 0, "window".equals(o.type) ? 10 : 0)
                    || !range(o.height, .1, 12) || o.sill + o.height > (d.height == null ? 2.7 : d.height) + 1e-6
                    || o.swing == null || o.swing != 1 && o.swing != -1
                    || o.offset + o.width > shape.edgeLength(o.edge) / scale + 1e-6) throw invalid();
            for (Opening a : accepted) if (a.edge.equals(o.edge)
                    && a.offset < o.offset + o.width - 1e-6 && o.offset < a.offset + a.width - 1e-6) throw invalid();
            accepted.add(o);
        }
        return json.writeValueAsString(d);
    }

    static boolean stillFits(ObjectMapper json, String raw, String geometry, double scale) {
        try {
            checked(json, raw, geometry, scale);
            return true;
        } catch (BizException e) {
            return false;
        }
    }

    /** 拆并或重新编号顶点后保留原注记供核对，禁止将旧墙段号套到新轮廓。 */
    static String review(ObjectMapper json, String raw) {
        if (raw == null || raw.isBlank()) return null;
        var d = json.readValue(raw, RoomDesign.class);
        return d.openings.isEmpty() ? raw : json.writeValueAsString(new RoomDesign(d.floor, d.height, d.openings, true));
    }
}
