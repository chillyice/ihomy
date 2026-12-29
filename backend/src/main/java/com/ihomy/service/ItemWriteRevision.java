package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.dto.*;
import com.ihomy.entity.Furniture;
import com.ihomy.entity.House;
import com.ihomy.entity.Room;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import static com.ihomy.common.ResultCode.*;

/** 划清旧单项调用与新版事务的边界，避免旧端“先建房间、再补图”等流程只提交第一步。 */
record ItemWriteRevision(String id, Long version, Map<Long, Long> versions) {
    private static final Set<String> STOCK = Set.of("ITEM_NEW", "ITEM_EDIT", "ITEM_DELETE", "TAKE");
    private static final Set<String> SINGLE = Set.of("HOUSE_NEW", "HOUSE_EDIT", "HOUSE_DELETE", "HOUSE_SHARES",
            "ROOM_EDIT", "FURNITURE_EDIT", "BATCH");
    private static final Set<String> REPLACED = Set.of("CONFIG", "ROOM_DELETE", "FURNITURE_DELETE", "LIBRARY", "PLACE");

    static ItemWriteRevision of(Object body) {
        return switch (body) {
            case ItemWriteDTO d -> new ItemWriteRevision(d.getRequestId(), d.getExpectedPlanVersion(), d.getExpectedPlanVersions());
            case FloorPlanGeometryDTO d -> new ItemWriteRevision(d.requestId(), d.expectedPlanVersion(), null);
            case FloorPlanReshapeDTO d -> new ItemWriteRevision(d.requestId(), d.expectedPlanVersion(), null);
            case null, default -> new ItemWriteRevision(null, null, null);
        };
    }

    private static BizException upgrade() {
        return new BizException(CONFLICT, "请升级客户端后再编辑户型图");
    }

    // 必须校验原路由的动作，不能在 PLACEMENT 解析成 PLACE / LIBRARY 之后再判断。
    void requireSupported(String action, boolean enabled) {
        if (!enabled && (id != null || !STOCK.contains(action))) {
            throw new BizException(CONFLICT, "户型编辑暂不可用");
        }
        if (REPLACED.contains(action) || id == null && !STOCK.contains(action) && !SINGLE.contains(action)) {
            throw upgrade();
        }
    }

    void check(Collection<House> homes) {
        for (House h : homes) {
            // 带有按房屋编号记录的版本时禁止回退到其他房屋的同值版本。
            Long expected = versions != null ? versions.get(h.getId()) : homes.size() == 1 ? version : null;
            if (id != null && expected == null) throw new BizException(CONFLICT, "缺少房屋版本，请刷新后再试");
            ItemLocations.requireVersion(expected, h.getPlanVersion());
        }
    }

    /** 资料表单只能改资料。同一房屋换层复用批量迁移的预览、授权和事务。 */
    ItemLevelDTO roomChange(Room room, RoomDTO dto) {
        if (dto.getHouseId() != null && !dto.getHouseId().equals(room.getHouseId())) {
            throw new BizException(BAD_REQUEST, "不能跨房屋迁移整个房间");
        }
        if (dto.getGeometry() != null && !Objects.equals(dto.getGeometry(), room.getGeometry())) throw upgrade();
        if (id == null && dto.getDesign() != null) throw upgrade();
        if (dto.getFloor() == null || dto.getFloor().equals(room.getFloor())) return null;
        if (id == null) throw upgrade();
        ItemLevelDTO intent = new ItemLevelDTO();
        intent.setHouseId(room.getHouseId());
        intent.setAction("MOVE_ROOMS");
        intent.setFloor(room.getFloor());
        intent.setTargetFloor(dto.getFloor());
        intent.setRoomIds(List.of(room.getId()));
        intent.setPreviewId(dto.getPreviewId());
        return intent;
    }

    void checkDetail(String action, Long entity, Object body, ItemWriteScope.Locked locked) {
        switch (action) {
            case "HOUSE_EDIT" -> {
                String config = ((HouseDTO) body).getFloorPlans();
                if (config != null && !config.equals(locked.houses().get(entity).getFloorPlans())) throw upgrade();
            }
            case "DRAW" -> {
                String geometry = ((RoomDTO) body).getGeometry();
                String saved = locked.rooms().get(entity).getGeometry();
                if (geometry == null || geometry.isBlank() || "[]".equals(geometry.trim())) throw upgrade();
                if (saved != null && !saved.isBlank() && !"[]".equals(saved.trim())) {
                    throw new BizException(CONFLICT, "房间已绘制，请重新加载后编辑");
                }
            }
            case "FURNITURE_EDIT" -> {
                FurnitureDTO d = (FurnitureDTO) body;
                Furniture source = locked.furniture().get(entity);
                if (id == null && d.getRoomId() != null && !d.getRoomId().equals(source.getRoomId())) throw upgrade();
                if (d.getX() != null || d.getY() != null || d.getW() != null || d.getH() != null || d.getRotation() != null) throw upgrade();
            }
            default -> { }
        }
    }
}
