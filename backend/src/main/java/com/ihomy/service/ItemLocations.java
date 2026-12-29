package com.ihomy.service;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.ihomy.common.BizException;
import com.ihomy.common.DictConst;
import com.ihomy.common.ResultCode;
import com.ihomy.dto.ItemDTO;
import com.ihomy.entity.Furniture;
import com.ihomy.entity.Item;
import com.ihomy.entity.Room;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/** 区域与手动点分开处理。特别注意 (0,0) 可以是准确的点，旧的 (0.5,0.5) 不是。 */
final class ItemLocations {
    private ItemLocations() {}

    static long version(Long value) { return value == null ? 0L : value; }

    static void requireVersion(Long expected, Long current) {
        if (expected != null && expected != version(current)) {
            throw new BizException(ResultCode.CONFLICT, "位置或户型图已更新，请重新加载后再调整");
        }
    }

    static BigDecimal coordinate(BigDecimal d) {
        if (d == null || d.signum() < 0 || d.compareTo(BigDecimal.ONE) > 0) throw invalidPoint();
        return d.setScale(4, RoundingMode.HALF_UP);
    }

    private static BizException invalidPoint() {
        return new BizException(ResultCode.BAD_REQUEST, "请选择房间或家具内的有效位置");
    }

    static Integer rotation(Integer angle) {
        if (angle != null && (angle < 0 || angle >= 360 || angle % 90 != 0)) {
            throw new BizException(ResultCode.BAD_REQUEST, "家具朝向只能按直角旋转");
        }
        return angle;
    }

    // 存储坐标以家具正面朝下的初始朝向为基准。API 继续收发当前外框中的点，
    // 旧客户端仍能显示和编辑。旋转只改家具，不批量覆盖柜内物品或私密记录。
    record Point(BigDecimal x, BigDecimal y) {
        Point turn(int angle) {
            if (x == null || y == null) return this;
            return switch (Math.floorMod(angle, 360)) {
                case 90 -> new Point(BigDecimal.ONE.subtract(y), x);
                case 180 -> new Point(BigDecimal.ONE.subtract(x), BigDecimal.ONE.subtract(y));
                case 270 -> new Point(y, BigDecimal.ONE.subtract(x));
                default -> this;
            };
        }
    }

    static void rotatePin(Item item, Furniture f, boolean toLocal) {
        if (f == null || f.getRotation() == null || f.getRotation() == 0) return;
        var point = new Point(item.getRelX(), item.getRelY()).turn(toLocal ? -f.getRotation() : f.getRotation());
        item.setRelX(point.x());
        item.setRelY(point.y());
    }

    static void clear(Item item) {
        item.setMarkSource(DictConst.MARK_NONE);
        item.setRelX(null);
        item.setRelY(null);
    }

    static boolean lostAnchor(Item item, Long furnitureId, Long roomId) {
        return !Objects.equals(item.getFurnitureId(), furnitureId)
                || (furnitureId == null && !Objects.equals(item.getRoomId(), roomId));
    }

    static void apply(ObjectMapper json, Item item, ItemDTO dto, Furniture furniture, Room room, boolean replacing) {
        boolean changed = replacing && lostAnchor(item, dto.getFurnitureId(), dto.getRoomId());
        if (replacing) {
            item.setFurnitureId(dto.getFurnitureId());
            item.setRoomId(dto.getFurnitureId() == null ? dto.getRoomId() : null);
        }
        if (changed || item.getId() == null) clear(item);
        if (dto.getPosition() != null || (dto.getClearFields() != null && dto.getClearFields().contains("position"))) {
            item.setPosition(dto.getPosition());
        }
        String mark = dto.getMarkSource();
        if (DictConst.MARK_NONE.equals(mark)) { clear(item); return; }
        // 旧表单会回传中心点或绘制前坐标。除明确标点外，更新资料不改变原点。
        if (mark == null && item.getId() != null) return;
        if (mark == null && dto.getRelX() == null && dto.getRelY() == null) return;
        if (mark == null && isCenter(dto.getRelX(), dto.getRelY())) return;
        if (mark != null && !DictConst.MARK_MANUAL.equals(mark)) throw invalidPoint();
        item.setRelX(coordinate(dto.getRelX()));
        item.setRelY(coordinate(dto.getRelY()));
        if (item.getFurnitureId() != null) {
            if (furniture == null || !Objects.equals(item.getFurnitureId(), furniture.getId())
                    || FloorPlanShape.center(furniture) == null || furniture.getW().signum() <= 0
                    || furniture.getH().signum() <= 0 || room == null) throw invalidPoint();
            var shape = new FloorPlanShape(json, room.getGeometry());
            if (!shape.fits(furniture)) throw invalidPoint();
            rotatePin(item, furniture, true);
        } else {
            if (room == null || !Objects.equals(item.getRoomId(), room.getId())) throw invalidPoint();
            var shape = new FloorPlanShape(json, room.getGeometry());
            if (!shape.contains(shape.position(item))) throw invalidPoint();
        }
        item.setMarkSource(DictConst.MARK_MANUAL);
    }

    static boolean isCenter(BigDecimal x, BigDecimal y) {
        return x != null && y != null && x.compareTo(BigDecimal.valueOf(.5)) == 0 && y.compareTo(BigDecimal.valueOf(.5)) == 0;
    }

    static LambdaUpdateWrapper<Item> positionUpdate(Item i) {
        long version = version(i.getLocationVersion());
        return new LambdaUpdateWrapper<Item>().eq(Item::getId, i.getId())
                .eq(Item::getFamilyId, i.getFamilyId()).eq(Item::getLocationVersion, version)
                .set(Item::getPosition, i.getPosition()).set(Item::getFurnitureId, i.getFurnitureId())
                .set(Item::getRoomId, i.getRoomId()).set(Item::getMarkSource, i.getMarkSource())
                .set(Item::getRelX, i.getRelX()).set(Item::getRelY, i.getRelY())
                .set(Item::getLocationVersion, version + 1);
    }

    static void sameFamily(Long a, Long b) {
        if (a == null || !a.equals(b)) throw new BizException(ResultCode.NOT_FOUND);
    }

    static void validatePlacement(ObjectMapper json, Furniture f, Room target) {
        if (f.getX() == null && f.getY() == null && f.getW() == null && f.getH() == null) return;
        if (target == null || FloorPlanShape.center(f) == null)
            throw new BizException(ResultCode.BAD_REQUEST, "家具的归属和尺寸不完整");
        if (!roundPlacement(new FloorPlanShape(json, target.getGeometry()), f))
            throw new BizException(ResultCode.BAD_REQUEST, "请将家具完整地摆放在房间内");
    }

    /**
     * 墙边保留绘制精度，家具坐标在库里只有两位小数。普通舍入把紧贴墙面的边推到房间外时，
     * 尝试同一百分之一像素区间的另一端。只改起点，不拉伸家具，每个候选都要通过整个轮廓检查。
     * 已有的越界家具仍允许随整间平移或转层，此时保留常规舍入结果并由界面提示调整。
     */
    static boolean roundPlacement(FloorPlanShape target, Furniture f) {
        BigDecimal rawX = f.getX(), rawY = f.getY();
        BigDecimal x = pixels(rawX), y = pixels(rawY);
        f.setX(x);
        f.setY(y);
        f.setW(pixels(f.getW()));
        f.setH(pixels(f.getH()));
        if (target == null) return false;
        if (target.fits(f)) return true;

        BigDecimal altX = otherEndpoint(rawX, x), altY = otherEndpoint(rawY, y);
        boolean xFirst = rawX.subtract(x).abs().compareTo(rawY.subtract(y).abs()) >= 0;
        for (int mask : xFirst ? new int[]{1, 2, 3} : new int[]{2, 1, 3}) {
            if (((mask & 1) != 0 && altX == null) || ((mask & 2) != 0 && altY == null)) continue;
            f.setX((mask & 1) == 0 ? x : altX);
            f.setY((mask & 2) == 0 ? y : altY);
            if (target.fits(f)) return true;
        }
        f.setX(x);
        f.setY(y);
        return false;
    }

    private static BigDecimal otherEndpoint(BigDecimal raw, BigDecimal nearest) {
        int side = raw.compareTo(nearest);
        if (side == 0) return null;
        return raw.setScale(2, side > 0 ? RoundingMode.CEILING : RoundingMode.FLOOR);
    }

    private static BigDecimal pixels(BigDecimal value) {
        if (value.abs().compareTo(new BigDecimal("9999999999.99")) > 0)
            throw new BizException(ResultCode.BAD_REQUEST, "家具尺寸或坐标超出范围");
        return value.scale() > 2 ? value.setScale(2, RoundingMode.HALF_UP) : value;
    }
}
