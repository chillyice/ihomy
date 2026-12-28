package com.ihomy.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ihomy.common.BizException;
import com.ihomy.common.ResultCode;
import com.ihomy.dto.*;
import com.ihomy.entity.Furniture;
import com.ihomy.entity.House;
import com.ihomy.entity.Item;
import com.ihomy.entity.Room;
import com.ihomy.mapper.FurnitureMapper;
import com.ihomy.mapper.HouseMapper;
import com.ihomy.mapper.ItemMapper;
import com.ihomy.mapper.RoomMapper;
import com.ihomy.service.access.ViewerScope;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.*;

import static com.ihomy.common.ResultCode.NOT_FOUND;

/** 统一写入锁序。先批量解析锚点，再按房屋、家具、房间、物品和各自主键顺序加锁。 */
@Service
@RequiredArgsConstructor
class ItemWriteScope {
    private final HouseMapper houses;
    private final FurnitureMapper cabinets;
    private final RoomMapper rooms;
    private final ItemMapper items;
    private final HouseShareService shares;
    private final ItemService service;

    record References(Set<Long> houses, Set<Long> furniture, Set<Long> rooms, Set<Long> items) {
        References() { this(new TreeSet<>(),new TreeSet<>(),new TreeSet<>(),new TreeSet<>()); }
        void anchor(Long furnitureId,Long roomId) {
            if (furnitureId != null) furniture.add(furnitureId);
            else if (roomId != null) rooms.add(roomId);
        }
    }

    private References resolve(String action, Long id, Object body) {
        References refs = new References();
        switch (action) {
            case "HOUSE_EDIT","HOUSE_DELETE","HOUSE_SHARES","CONFIG","LEVELS","UNDO" -> refs.houses.add(id);
            case "ROOM_EDIT","ROOM_DELETE","DRAW" -> refs.rooms.add(id);
            case "FURNITURE_EDIT","FURNITURE_DELETE","LIBRARY","PLACE" -> refs.furniture.add(id);
            case "ITEM_EDIT","ITEM_DELETE","PIN","TAKE" -> refs.items.add(id);
            case "BATCH" -> {
                var dto = (ItemBatchDTO) body;
                if (dto.getIds() == null || dto.getIds().size() > 200 || dto.getIds().stream().anyMatch(Objects::isNull))
                    throw new BizException(ResultCode.BAD_REQUEST);
                refs.items.addAll(dto.getIds());
                refs.anchor(dto.getFurnitureId(),null);
            }
            default -> { }
        }
        switch (body) {
            case FloorPlanGeometryDTO d -> refs.houses.add(d.houseId());
            case FloorPlanReshapeDTO d -> refs.houses.add(d.houseId());
            case RoomDTO d -> { if (d.getHouseId() != null) refs.houses.add(d.getHouseId()); }
            case ItemDTO d -> refs.anchor(d.getFurnitureId(),d.getRoomId());
            case FurnitureDTO d -> refs.anchor(null,d.getRoomId());
            case ItemLocationDTO data -> data.getItems().forEach(e -> {
                refs.items.add(e.id());
                refs.anchor(e.furnitureId(),e.roomId());
            });
            case null, default -> { }
        }
        if (!refs.items.isEmpty()) {
            List<Item> rows = items.selectByIds(refs.items);
            if (rows.size() != refs.items.size()) throw new BizException(NOT_FOUND);
            rows.forEach(i -> refs.anchor(i.getFurnitureId(),i.getRoomId()));
        }
        if (!refs.furniture.isEmpty()) {
            List<Furniture> rows = cabinets.selectByIds(refs.furniture);
            if (rows.size() != refs.furniture.size()) throw new BizException(NOT_FOUND);
            rows.forEach(f -> refs.anchor(null,f.getRoomId()));
        }
        if (!refs.rooms.isEmpty()) {
            List<Room> rows = rooms.selectByIds(refs.rooms);
            if (rows.size() != refs.rooms.size()) throw new BizException(NOT_FOUND);
            rows.forEach(r -> refs.houses.add(r.getHouseId()));
        }
        return refs;
    }

    record Locked(Map<Long,House> houses, Map<Long,Room> rooms, Map<Long,Furniture> furniture, References refs) {
        House primary() { return houses.isEmpty() ? null : houses.values().iterator().next(); }
    }

    Locked lock(ViewerScope v, String action, Long id, Object body) {
        References refs = resolve(action,id,body);
        Map<Long,House> homes = new LinkedHashMap<>();
        if (!refs.houses.isEmpty()) {
            var locked = houses.selectList(new LambdaQueryWrapper<House>().in(House::getId,refs.houses)
                    .orderByAsc(House::getId).last("FOR UPDATE"));
            if (locked.size() != refs.houses.size()) throw new BizException(NOT_FOUND);
            homes.putAll(shares.writableById(locked, v));
        }
        Map<Long,Furniture> furniture = new LinkedHashMap<>();
        if (!refs.furniture.isEmpty()) cabinets.selectList(new LambdaQueryWrapper<Furniture>()
                .in(Furniture::getId,refs.furniture).orderByAsc(Furniture::getId).last("FOR UPDATE"))
                .forEach(f -> furniture.put(f.getId(),f));
        Map<Long,Room> occupied = new LinkedHashMap<>();
        if (!refs.rooms.isEmpty()) rooms.selectList(new LambdaQueryWrapper<Room>().in(Room::getId,refs.rooms)
                .orderByAsc(Room::getId).last("FOR UPDATE")).forEach(r -> occupied.put(r.getId(),r));
        for (Room r : occupied.values()) {
            House h = homes.get(r.getHouseId());
            if (h == null || !Objects.equals(h.getFamilyId(),r.getFamilyId())) throw new BizException(NOT_FOUND);
        }
        for (Furniture f : furniture.values()) {
            Room r = occupied.get(f.getRoomId());
            if (f.getRoomId() != null && r == null) throw new BizException(ResultCode.CONFLICT);
            ItemLocations.sameFamily(f.getFamilyId(), r == null ? v.familyId() : r.getFamilyId());
        }
        if (!refs.items.isEmpty()) {
            var selected = items.selectList(new LambdaQueryWrapper<Item>().in(Item::getId,refs.items)
                    .orderByAsc(Item::getId).last("FOR UPDATE"));
            if (selected.size() != refs.items.size()) throw new BizException(NOT_FOUND);
            for (Item item : selected) {
                Furniture f = furniture.get(item.getFurnitureId());
                Long currentRoom = f == null ? item.getRoomId() : f.getRoomId();
                Room r = occupied.get(currentRoom);
                if (currentRoom != null && r == null) throw new BizException(ResultCode.CONFLICT);
                if (f != null) ItemLocations.sameFamily(f.getFamilyId(), item.getFamilyId());
                if (item.getFurnitureId() != null && f == null) throw new BizException(ResultCode.CONFLICT);
                service.assertItemAccess(item, r == null ? null : homes.get(r.getHouseId()),v);
            }
        }
        if (occupied.size() != refs.rooms.size() || furniture.size() != refs.furniture.size())
            throw new BizException(ResultCode.CONFLICT);
        return new Locked(homes,occupied,furniture,refs);
    }
}
