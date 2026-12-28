package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.common.ResultCode;
import com.ihomy.entity.Furniture;
import com.ihomy.entity.Item;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.awt.geom.Area;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.PathIterator;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** 与 Web 画布一致：房间散放物品锚定外接矩形，家具按中心归属。 */
final class FloorPlanShape {
    private final List<Point2D.Double> vertices = new ArrayList<>();
    private final Path2D.Double path = new Path2D.Double();
    private final Rectangle2D bounds;

    FloorPlanShape(ObjectMapper mapper, String geometry) {
        if (geometry == null || geometry.getBytes(StandardCharsets.UTF_8).length > 65535) throw invalid();
        JsonNode points;
        try {
            points = mapper.readTree(geometry);
        } catch (JacksonException ex) {
            throw invalid();
        }
        if (points == null || !points.isArray() || points.size() < 3) throw invalid();
        for (JsonNode p : points) {
            JsonNode x = p.path("x");
            JsonNode y = p.path("y");
            if (!x.isNumber() || !y.isNumber() || !Double.isFinite(x.asDouble()) || !Double.isFinite(y.asDouble())) {
                throw invalid();
            }
            Point2D.Double point = new Point2D.Double(x.asDouble(), y.asDouble());
            if (vertices.isEmpty()) path.moveTo(point.x, point.y);
            else path.lineTo(point.x, point.y);
            vertices.add(point);
        }
        path.closePath();
        bounds = path.getBounds2D();
        validateOutline();
    }

    private static BizException invalid() {
        return new BizException(ResultCode.BAD_REQUEST, "房间轮廓无效，请检查顶点、墙线与面积");
    }

    private void validateOutline() {
        int n = vertices.size();
        double twiceArea = 0;
        for (int i = 0; i < n; i++) {
            var a = vertices.get(i);
            var b = vertices.get((i + 1) % n);
            var c = vertices.get((i + 2) % n);
            if (a.equals(b) || Line2D.ptSegDistSq(a.x, a.y, b.x, b.y, c.x, c.y) == 0
                    || Line2D.ptSegDistSq(b.x, b.y, c.x, c.y, a.x, a.y) == 0) throw invalid();
            twiceArea += a.x * b.y - a.y * b.x;
            for (int j = i + 2; j < n; j++) {
                if (i == 0 && j == n - 1) continue;
                var u = vertices.get(j);
                var v = vertices.get((j + 1) % n);
                if (Line2D.linesIntersect(a.x, a.y, b.x, b.y, u.x, u.y, v.x, v.y)) throw invalid();
            }
        }
        if (!Double.isFinite(twiceArea) || Math.abs(twiceArea) <= 0.02) throw invalid();
    }

    boolean sameVertices(FloorPlanShape other) {
        return vertices.equals(other.vertices);
    }

    /** 两片应无面积交叠，合起来覆盖且仅覆盖原房间。允许斜切投影的浮点误差。 */
    static void validatePartition(FloorPlanShape whole, FloorPlanShape a, FloorPlanShape b) {
        Area overlap = new Area(a.path);
        overlap.intersect(new Area(b.path));
        Area difference = new Area(a.path);
        difference.add(new Area(b.path));
        difference.exclusiveOr(new Area(whole.path));
        if (area(overlap) > 0.001 || area(difference) > 0.001) {
            throw new BizException(ResultCode.BAD_REQUEST, "调整前后房间范围不一致");
        }
    }

    private static double area(Area region) {
        var it = region.getPathIterator(null);
        double[] xy = new double[6];
        double x = 0, y = 0, x0 = 0, y0 = 0, sum = 0;
        while (!it.isDone()) {
            switch (it.currentSegment(xy)) {
                case PathIterator.SEG_MOVETO -> { x0 = xy[0]; y0 = xy[1]; }
                case PathIterator.SEG_LINETO -> sum += x * xy[1] - y * xy[0];
                case PathIterator.SEG_CLOSE -> sum += x * y0 - y * x0;
                default -> throw invalid();
            }
            x = xy[0];
            y = xy[1];
            it.next();
        }
        if (!Double.isFinite(sum)) throw invalid();
        return Math.abs(sum) / 2;
    }

    static Point2D center(Furniture f) {
        if (f.getX() == null || f.getY() == null || f.getW() == null || f.getH() == null) return null;
        return new Point2D.Double(f.getX().doubleValue() + f.getW().doubleValue() / 2,
                f.getY().doubleValue() + f.getH().doubleValue() / 2);
    }

    Point2D position(Item item) {
        if (item.getRelX() == null && item.getRelY() == null) return null;
        double rx = item.getRelX() == null ? 0.5 : item.getRelX().doubleValue();
        double ry = item.getRelY() == null ? 0.5 : item.getRelY().doubleValue();
        return new Point2D.Double(bounds.getMinX() + bounds.getWidth() * rx,
                bounds.getMinY() + bounds.getHeight() * ry);
    }

    static int destination(List<FloorPlanShape> targets, Point2D position) {
        // 未摆放、落在共享边上或房间外均保留在第一间。
        if (position == null || targets.size() == 1) return 0;
        Path2D first = targets.getFirst().path;
        if (first.intersects(position.getX() - 1e-6, position.getY() - 1e-6, 2e-6, 2e-6)) return 0;
        return targets.get(1).path.intersects(position.getX() - 1e-6, position.getY() - 1e-6, 2e-6, 2e-6) ? 1 : 0;
    }

    void reanchor(Item patch, Point2D point) {
        if (point == null) return;
        patch.setRelX(relative(point.getX(), bounds.getMinX(), bounds.getWidth()));
        patch.setRelY(relative(point.getY(), bounds.getMinY(), bounds.getHeight()));
    }

    private static BigDecimal relative(double value, double start, double size) {
        return BigDecimal.valueOf(Math.clamp((value - start) / size, 0, 1)).setScale(4, RoundingMode.HALF_UP);
    }
}
