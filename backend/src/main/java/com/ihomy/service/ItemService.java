package com.ihomy.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.ihomy.common.BizException;
import com.ihomy.common.DictConst;
import com.ihomy.common.ResultCode;
import com.ihomy.dto.FloorPlanGeometryDTO;
import com.ihomy.dto.FloorPlanReshapeDTO;
import com.ihomy.dto.FurnitureDTO;
import com.ihomy.dto.HouseDTO;
import com.ihomy.dto.ItemDTO;
import com.ihomy.dto.ItemLocationDTO;
import com.ihomy.dto.RoomDTO;
import com.ihomy.entity.Furniture;
import com.ihomy.entity.House;
import com.ihomy.entity.Item;
import com.ihomy.entity.Room;
import com.ihomy.mapper.FurnitureMapper;
import com.ihomy.mapper.HouseMapper;
import com.ihomy.mapper.ItemMapper;
import com.ihomy.mapper.RoomMapper;
import com.ihomy.service.access.ContentAccessService;
import com.ihomy.service.access.ContentKind;
import com.ihomy.service.access.ViewerScope;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.awt.geom.Point2D;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 物品定位业务(V5.0,1期):房子/房间/家具/物品 CRUD + 跨级搜索。
 * 五级粒度:家(family_id) > 房子 > 房间 > 家具 > 位置。
 *
 * <p>权限:所有读写都按「房子」判定({@link HouseShareService}),本家房子的人可见可改,
 * 被共享房子的家庭成员同样可增删改查;房间/家具/物品的行仍落房主家庭,
 * 这样户型图、食材、统计口径不会因协作分叉。没挂进房子的物品(家具库/散放)只归本家。
 */
@Service
@RequiredArgsConstructor
public class ItemService {

    private final HouseMapper houseMapper;
    private final RoomMapper roomMapper;
    private final FurnitureMapper furnitureMapper;
    private final ItemMapper itemMapper;
    private final ContentAccessService contentAccess;
    private final HouseShareService houseShareService;
    private final ObjectMapper mapper = new ObjectMapper();

    // ---------- 房子 ----------

    /** 房子列表:本家在前,共享给我家的追加在后(带房主家庭名,前端标「共享自 X」) */
    public List<House> houseList(ViewerScope viewer) {
        Long familyId = viewer.familyId();
        if (familyId == null) return List.of();
        List<House> houses = new ArrayList<>(houseMapper.selectList(new LambdaQueryWrapper<House>()
                .eq(House::getFamilyId, familyId)
                .orderByAsc(House::getSortOrder)
                .orderByAsc(House::getId)));
        houses.addAll(houseShareService.sharedHouses(familyId));
        return houses;
    }

    public House houseCreate(ViewerScope viewer, HouseDTO dto) {
        requireText(dto.getName(), "请填写房子名");
        House h = new House();
        h.setFamilyId(viewer.familyId());
        h.setName(dto.getName());
        h.setAddress(dto.getAddress());
        h.setFloorPlans(PlanLevels.checkedJson(mapper, dto.getFloorPlans()));
        for (String url : PlanLevels.images(mapper, h.getFloorPlans())) {
            ItemMedia.requireUpload(url, null, viewer, dto.getRequestId() == null);
        }
        h.setPlanVersion(0L);
        h.setSortOrder(dto.getSortOrder() == null ? 0 : dto.getSortOrder());
        h.setCreatedBy(viewer.userId());
        houseMapper.insert(h);
        return h;
    }

    /** 改房子:本家成员与共享家庭都可改(协作维护房名/地址/户型图) */
    public void houseUpdate(Long id, ViewerScope viewer, HouseDTO dto) {
        House h = houseShareService.requireWritable(id, viewer);
        if (dto.getName() != null) h.setName(dto.getName());
        if (dto.getAddress() != null) h.setAddress(dto.getAddress());
        if (dto.getSortOrder() != null) h.setSortOrder(dto.getSortOrder());
        houseMapper.updateById(h);
    }

    /** 删房子只归房主家庭(共享家庭看不到删除入口,直接调也 404) */
    @Transactional
    public void houseDelete(Long id, ViewerScope viewer) {
        House h = houseMapper.selectById(id);
        if (h == null || viewer.familyId() == null || !h.getFamilyId().equals(viewer.familyId())) {
            throw new BizException(ResultCode.NOT_FOUND);
        }
        if (roomMapper.selectCount(new LambdaQueryWrapper<Room>()
                .eq(Room::getHouseId, id)) > 0) {
            throw new BizException(ResultCode.BAD_REQUEST, "该房子下还有房间,请先删除或转移房间");
        }
        houseShareService.purge(id);
        houseMapper.deleteById(id);
    }

    // ---------- 房间 ----------

    public List<Room> roomList(ViewerScope viewer, Long houseId) {
        if (houseId != null) {
            houseShareService.requireReadable(houseId, viewer);
            return roomMapper.selectList(new LambdaQueryWrapper<Room>()
                    .eq(Room::getHouseId, houseId)
                    .orderByAsc(Room::getFloor)
                    .orderByAsc(Room::getSortOrder)
                    .orderByAsc(Room::getId));
        }
        List<Long> houseIds = accessibleHouseIds(viewer);
        if (houseIds.isEmpty()) return List.of();
        return roomMapper.selectList(new LambdaQueryWrapper<Room>()
                .in(Room::getHouseId, houseIds)
                .orderByAsc(Room::getFloor)
                .orderByAsc(Room::getSortOrder)
                .orderByAsc(Room::getId));
    }

    public Room roomCreate(ViewerScope viewer, RoomDTO dto) {
        requireText(dto.getName(), "请填写房间名");
        if (dto.getHouseId() == null) throw new BizException(ResultCode.BAD_REQUEST, "请选择所在房子");
        House house = houseShareService.requireWritable(dto.getHouseId(), viewer);
        Room r = new Room();
        r.setFamilyId(house.getFamilyId());
        r.setHouseId(dto.getHouseId());
        r.setName(dto.getName());
        r.setFloor(dto.getFloor() == null ? 1 : dto.getFloor());
        r.setSortOrder(dto.getSortOrder() == null ? 0 : dto.getSortOrder());
        r.setNote(dto.getNote());
        if (dto.getGeometry() != null && !dto.getGeometry().isBlank()) new FloorPlanShape(mapper, dto.getGeometry());
        r.setGeometry(dto.getGeometry());
        if (dto.getDesign() != null) r.setDesign(RoomDesign.checked(mapper, dto.getDesign(),
                r.getGeometry(), PlanLevels.scale(mapper, house, r.getFloor())));
        r.setCreatedBy(viewer.userId());
        roomMapper.insert(r);
        return r;
    }

    public void roomUpdate(Long id, ViewerScope viewer, RoomDTO dto) {
        Room r = requireRoom(id);
        requireRoomWritable(r, viewer);
        if (dto.getName() != null) {
            requireText(dto.getName(), "请填写房间名");
            r.setName(dto.getName());
        }
        if (dto.getSortOrder() != null) r.setSortOrder(dto.getSortOrder());
        if (dto.getNote() != null) r.setNote(dto.getNote());
        if (dto.getDesign() != null) {
            House house = houseShareService.requireWritable(r.getHouseId(), viewer);
            r.setDesign(RoomDesign.checked(mapper, dto.getDesign(), r.getGeometry(), PlanLevels.scale(mapper, house, r.getFloor())));
        }
        // 楼层和轮廓由写服务在经过影响检查后独立处理。
        roomMapper.updateById(r);
    }

    @Transactional
    public void roomDelete(Long id, ViewerScope viewer) {
        Room r = requireRoom(id);
        requireRoomWritable(r, viewer);
        releaseRooms(viewer, List.of(r), true);
    }

    /** 已确认的清图或删除。先核对完整依赖，不能只处理调用方看得见的记录。 */
    void releaseRooms(ViewerScope viewer, List<Room> rooms, boolean delete) {
        if (rooms.isEmpty()) return;
        House h = houseShareService.requireWritable(rooms.getFirst().getHouseId(), viewer);
        List<Long> ids = rooms.stream().map(Room::getId).toList();
        List<Furniture> all = furnitureMapper.selectList(new LambdaQueryWrapper<Furniture>()
                .in(Furniture::getRoomId, ids).orderByAsc(Furniture::getId).last("FOR UPDATE"));
        Set<Long> furnitureIds = new HashSet<>();
        for (Furniture f : all) {
            ItemLocations.sameFamily(f.getFamilyId(), h.getFamilyId());
            furnitureIds.add(f.getId());
        }
        lockReshapeItems(h, viewer, ids, furnitureIds);
        var release = new LambdaUpdateWrapper<Furniture>().in(Furniture::getRoomId, ids)
                .set(Furniture::getX, null).set(Furniture::getY, null);
        if (delete) release.set(Furniture::getRoomId, null);
        // 尺寸以厘米保留，回库再摆放时按新楼层的比例尺换算。
        for (Room r : rooms) {
            double ratio = 100d / PlanLevels.scale(mapper, h, r.getFloor());
            if (ratio != 1) furnitureMapper.update(null, new LambdaUpdateWrapper<Furniture>()
                    .eq(Furniture::getRoomId, r.getId()).isNotNull(Furniture::getX)
                    .setSql("w=ROUND(w*{0},2),h=ROUND(h*{0},2)", ratio));
        }
        furnitureMapper.update(null, release);
        var detach = new LambdaUpdateWrapper<Item>().in(Item::getRoomId, ids).isNull(Item::getFurnitureId)
                .set(Item::getRelX, null).set(Item::getRelY, null).set(Item::getMarkSource, DictConst.MARK_NONE)
                .setIncrBy(Item::getLocationVersion, 1);
        if (delete) detach.set(Item::getRoomId, null);
        itemMapper.update(null, detach);
        if (delete) roomMapper.deleteByIds(ids);
        else {
            roomMapper.update(null, new LambdaUpdateWrapper<Room>().in(Room::getId, ids)
                    .set(Room::getGeometry, null).setIncrBy(Room::getMountVersion, 1));
            for (Room r : rooms) if (r.getDesign() != null) roomMapper.update(null, new LambdaUpdateWrapper<Room>()
                    .eq(Room::getId, r.getId()).set(Room::getDesign, RoomDesign.review(mapper, r.getDesign())));
        }
    }

    // ---------- 家具 ----------

    /** 家具列表:按房间过滤时校验房间所属房子;不带房间=本家全部(含家具库)+ 共享房子里的家具 */
    public List<Furniture> furnitureList(ViewerScope viewer, Long roomId) {
        if (roomId != null) {
            requireRoomReadable(requireRoom(roomId), viewer);
            return furnitureMapper.selectList(new LambdaQueryWrapper<Furniture>()
                    .eq(Furniture::getRoomId, roomId)
                    .orderByAsc(Furniture::getId));
        }
        if (viewer.familyId() == null) return List.of();
        List<Furniture> result = new ArrayList<>(furnitureMapper.selectList(new LambdaQueryWrapper<Furniture>()
                .eq(Furniture::getFamilyId, viewer.familyId())
                .orderByAsc(Furniture::getId)));
        List<Long> sharedHouseIds = houseShareService.sharedHouseIds(viewer.familyId());
        if (!sharedHouseIds.isEmpty()) {
            List<Long> sharedRoomIds = roomMapper.selectList(new LambdaQueryWrapper<Room>()
                            .in(Room::getHouseId, sharedHouseIds))
                    .stream().map(Room::getId).toList();
            if (!sharedRoomIds.isEmpty()) {
                result.addAll(furnitureMapper.selectList(new LambdaQueryWrapper<Furniture>()
                        .in(Furniture::getRoomId, sharedRoomIds)
                        .orderByAsc(Furniture::getId)));
            }
        }
        return result;
    }

    /**
     * 家庭默认冰箱(食材默认存放位置):按类型/名称找已有冰箱,无则创建。
     * 优先本家已摆放的冰箱,其次本家家具库,再退到共享房子里的冰箱(协作做饭不重复建档),
     * 都没有才在本家创建(有厨房房间则放入厨房,否则进家具库)。
     */
    public Furniture getDefaultFridge(ViewerScope viewer) {
        Long familyId = viewer.familyId();
        List<Furniture> fridges = furnitureMapper.selectList(new LambdaQueryWrapper<Furniture>()
                .eq(Furniture::getFamilyId, familyId)
                .and(w -> w.eq(Furniture::getType, "冰箱").or().like(Furniture::getName, "冰箱"))
                .orderByAsc(Furniture::getId));
        Furniture fridge = fridges.stream()
                .filter(f -> f.getRoomId() != null)
                .findFirst()
                .orElse(fridges.isEmpty() ? null : fridges.get(0));
        if (fridge != null) return fridge;

        for (House shared : houseShareService.sharedHouses(familyId)) {
            List<Long> roomIds = roomMapper.selectList(new LambdaQueryWrapper<Room>()
                            .eq(Room::getHouseId, shared.getId()))
                    .stream().map(Room::getId).toList();
            if (roomIds.isEmpty()) continue;
            fridge = furnitureMapper.selectList(new LambdaQueryWrapper<Furniture>()
                            .in(Furniture::getRoomId, roomIds)
                            .and(w -> w.eq(Furniture::getType, "冰箱").or().like(Furniture::getName, "冰箱"))
                            .orderByAsc(Furniture::getId))
                    .stream().findFirst().orElse(null);
            if (fridge != null) return fridge;
        }

        Room kitchen = roomMapper.selectList(new LambdaQueryWrapper<Room>()
                        .eq(Room::getFamilyId, familyId)
                        .like(Room::getName, "厨房")
                        .orderByAsc(Room::getId))
                .stream().findFirst().orElse(null);
        fridge = new Furniture();
        fridge.setFamilyId(familyId);
        fridge.setRoomId(kitchen != null ? kitchen.getId() : null);
        fridge.setName("冰箱");
        fridge.setType("冰箱");
        furnitureMapper.insert(fridge);
        return fridge;
    }

    public Furniture furnitureCreate(ViewerScope viewer, FurnitureDTO dto) {
        requireText(dto.getName(), "请填写家具名");
        Long familyId = viewer.familyId();
        if (dto.getRoomId() != null) {
            Room r = requireRoom(dto.getRoomId());
            requireRoomWritable(r, viewer);
            familyId = r.getFamilyId();
        }
        Furniture f = new Furniture();
        f.setFamilyId(familyId);
        f.setRoomId(dto.getRoomId());
        f.setName(dto.getName());
        f.setType(dto.getType());
        f.setX(dto.getX());
        f.setY(dto.getY());
        f.setW(dto.getW());
        f.setH(dto.getH());
        f.setRotation(ItemLocations.rotation(dto.getRotation()));
        f.setNote(dto.getNote());
        f.setCreatedBy(viewer.userId());
        ItemLocations.validatePlacement(mapper, f, f.getRoomId() == null ? null : requireRoom(f.getRoomId()));
        furnitureMapper.insert(f);
        return f;
    }

    public void furnitureUpdate(Long id, ViewerScope viewer, FurnitureDTO dto) {
        Furniture f = requireFurniture(id);
        requireFurnitureWritable(f, viewer);
        if (dto.getName() != null) {
            requireText(dto.getName(), "请填写家具名");
            f.setName(dto.getName());
        }
        if (dto.getType() != null) f.setType(dto.getType());
        if (dto.getRoomId() != null && !dto.getRoomId().equals(f.getRoomId())) {
            Room dest = placementTarget(f, dto.getRoomId(), viewer);
            if (f.getX() != null || f.getY() != null) {
                throw new BizException(ResultCode.BAD_REQUEST, "已摆放的家具请在图上移动，或先放回家具库");
            }
            f.setRoomId(dest.getId());
        }
        if (dto.getNote() != null) f.setNote(dto.getNote());
        furnitureMapper.updateById(f);
    }

    private Room placementTarget(Furniture f, Long roomId, ViewerScope viewer) {
        Room target = requireRoom(roomId);
        requireRoomWritable(target, viewer);
        ItemLocations.sameFamily(f.getFamilyId(), target.getFamilyId());
        if (f.getRoomId() != null && !target.getHouseId().equals(requireRoom(f.getRoomId()).getHouseId())) {
            throw new BizException(ResultCode.BAD_REQUEST, "整件家具不能跨房屋移动");
        }
        return target;
    }

    @Transactional
    public void furnitureDelete(Long id, ViewerScope viewer) {
        Furniture f = requireFurniture(id);
        requireFurnitureWritable(f, viewer);
        House house = houseShareService.houseOfFurniture(id);
        for (Item item : itemMapper.selectList(new LambdaQueryWrapper<Item>().eq(Item::getFurnitureId, id)
                .orderByAsc(Item::getId).last("FOR UPDATE"))) {
            ItemLocations.sameFamily(item.getFamilyId(), f.getFamilyId());
            assertItemAccess(item, house, viewer);
        }
        itemMapper.update(null, new LambdaUpdateWrapper<Item>()
                .eq(Item::getFamilyId, f.getFamilyId())
                .eq(Item::getFurnitureId, id)
                .set(Item::getFurnitureId, null).set(Item::getRoomId, null)
                .setIncrBy(Item::getLocationVersion, 1).set(Item::getMarkSource, DictConst.MARK_NONE)
                .set(Item::getRelX, null)
                .set(Item::getRelY, null));
        furnitureMapper.deleteById(id);
    }

    /**
     * 画板中移除家具:家具回库(room_id/画布几何置空),物品归属不变(furniture_id 不动)。
     */
    public void unplaceFurniture(Long id, ViewerScope viewer) {
        Furniture f = requireFurniture(id);
        requireFurnitureWritable(f, viewer);
        Room old = f.getRoomId() == null ? null : requireRoom(f.getRoomId());
        var patch = new LambdaUpdateWrapper<Furniture>().eq(Furniture::getId, id)
                .set(Furniture::getRoomId, null).set(Furniture::getX, null).set(Furniture::getY, null);
        if (old != null && FloorPlanShape.center(f) != null) {
            double ratio = 100d / PlanLevels.scale(mapper, houseShareService.requireReadable(old.getHouseId(), viewer), old.getFloor());
            patch.setSql("w=ROUND(w*{0},2),h=ROUND(h*{0},2)", ratio);
        }
        furnitureMapper.update(null, patch);
    }

    // ---------- 物品 ----------

    /** 物品列表/搜索:自家按可见性过滤,并混入分享给我家的物品与共享房子里的物品 */
    public List<Map<String, Object>> itemList(ViewerScope viewer, String keyword, Long roomId, Long furnitureId, String type, Integer limit, Long itemId) {
        List<Long> sharedHouseIds = viewer.familyId() == null
                ? List.of() : houseShareService.sharedHouseIds(viewer.familyId());
        return ItemLocationInfo.describe(itemMapper.selectItemByFamily(viewer.familyId(),
                keyword == null || keyword.isBlank() ? null : keyword.trim(),
                roomId, furnitureId, type, contentAccess.visibleFilter(viewer),
                sharedHouseIds, limit == null ? null : Math.clamp(limit, 1, 100), itemId), mapper, roomMapper, furnitureMapper);
    }

    public Item itemCreate(ViewerScope viewer, ItemDTO dto) {
        requireText(dto.getName(), "请填写物品名");
        Furniture target = dto.getFurnitureId() == null ? null : requireFurniture(dto.getFurnitureId());
        if (target != null) requireFurnitureWritable(target, viewer);
        Long roomId = target == null ? dto.getRoomId() : target.getRoomId();
        Room room = roomId == null ? null : requireRoom(roomId);
        if (room != null) requireRoomWritable(room, viewer);
        if (target != null && room != null) ItemLocations.sameFamily(target.getFamilyId(), room.getFamilyId());
        Item i = new Item();
        i.setFamilyId(target != null ? target.getFamilyId() : room != null ? room.getFamilyId() : viewer.familyId());
        i.setLocationVersion(0L);
        ItemLocations.apply(mapper, i, dto, target, room, true);
        i.setName(dto.getName());
        i.setAliases(dto.getAliases());
        i.setPosition(dto.getPosition());
        ItemMedia.requireUpload(dto.getImageUrl(), null, viewer, dto.getRequestId() == null);
        i.setImageUrl(dto.getImageUrl());
        i.setType(dto.getType() == null ? "OTHER" : dto.getType());
        i.setVisibility(DictConst.visibility(dto.getVisibility()));
        i.setQuantity(dto.getQuantity());
        i.setUnit(dto.getUnit());
        i.setNote(dto.getNote());
        i.setStoredAt(dto.getStoredAt());
        if (i.getStoredAt() == null && "INGREDIENT".equals(i.getType())) {
            i.setStoredAt(java.time.LocalDateTime.now());
        }
        i.setShelfLife(dto.getShelfLife());
        i.setShelfLifeUnit(dto.getShelfLifeUnit());
        i.setCreatedBy(viewer.userId());
        itemMapper.insert(i);
        ItemLocations.rotatePin(i, target, false);
        return i;
    }

    @Transactional
    public void itemUpdate(Long id, ViewerScope viewer, ItemDTO dto) {
        Item i = requireEditable(id, viewer);
        ItemLocations.requireVersion(dto.getExpectedLocationVersion(), i.getLocationVersion());
        ItemMedia.requireUpload(dto.getImageUrl(), i.getImageUrl(), viewer, dto.getRequestId() == null);
        boolean replace = Boolean.TRUE.equals(dto.getReplaceAnchor()) || dto.getFurnitureId() != null
                || (dto.getRoomId() != null && (i.getFurnitureId() == null || !Objects.equals(i.getRoomId(), dto.getRoomId())));
        Long fid = replace ? dto.getFurnitureId() : i.getFurnitureId();
        Furniture target = fid == null ? null : requireFurniture(fid);
        Long rid = target != null ? target.getRoomId() : replace ? dto.getRoomId() : i.getRoomId();
        Room room = rid == null ? null : requireRoom(rid);
        checkTarget(i, viewer, target, room);
        ItemLocations.apply(mapper, i, dto, target, room, replace);
        Set<String> clear = dto.getClearFields() == null ? Set.of() : dto.getClearFields();
        if (dto.getName() != null) requireText(dto.getName(), "请填写物品名");
        var update = ItemLocations.positionUpdate(i)
                .set(dto.getName() != null, Item::getName, dto.getName())
                .set(dto.getAliases() != null || clear.contains("aliases"), Item::getAliases, dto.getAliases())
                .set(dto.getImageUrl() != null || clear.contains("imageUrl"), Item::getImageUrl, dto.getImageUrl())
                .set(dto.getType() != null, Item::getType, dto.getType())
                .set(dto.getQuantity() != null || clear.contains("quantity"), Item::getQuantity, dto.getQuantity())
                .set(dto.getUnit() != null || clear.contains("unit"), Item::getUnit, dto.getUnit())
                .set(dto.getNote() != null || clear.contains("note"), Item::getNote, dto.getNote())
                .set(dto.getStoredAt() != null || clear.contains("storedAt"), Item::getStoredAt, dto.getStoredAt())
                .set(dto.getShelfLife() != null || clear.contains("shelfLife"), Item::getShelfLife, dto.getShelfLife())
                .set(dto.getShelfLifeUnit() != null || clear.contains("shelfLifeUnit"), Item::getShelfLifeUnit, dto.getShelfLifeUnit());
        if (dto.getVisibility() != null && !dto.getVisibility().isBlank())
            update.set(Item::getVisibility, DictConst.visibility(dto.getVisibility()));
        if (itemMapper.update(null, update) != 1) throw new BizException(ResultCode.CONFLICT);
    }

    private void checkTarget(Item i, ViewerScope viewer, Furniture target, Room room) {
        if (target != null) {
            ItemLocations.sameFamily(i.getFamilyId(), target.getFamilyId());
            requireFurnitureWritable(target, viewer);
        }
        if (room != null) {
            ItemLocations.sameFamily(i.getFamilyId(), room.getFamilyId());
            requireRoomWritable(room, viewer);
        }
        if (target == null && room == null) requireOwnFamily(i.getFamilyId(), viewer);
    }

    record Anchors(Map<Long, Furniture> furniture, Map<Long, Room> rooms) {}

    /** 批量改放和回执鉴权共用同一套有效锚点。家具优先，旧的双归属不能绕过房屋授权。 */
    Anchors requireEditableBatch(java.util.Collection<Item> items, List<ItemLocationDTO.Entry> entries, ViewerScope viewer) {
        Set<Long> fids = new HashSet<>(), rids = new HashSet<>(), hids = new HashSet<>();
        for (Item orig : items) {
            if (orig.getFurnitureId() != null) fids.add(orig.getFurnitureId());
            else if (orig.getRoomId() != null) rids.add(orig.getRoomId());
        }
        for (var entry : entries) {
            if (entry.furnitureId() != null) fids.add(entry.furnitureId());
            else if (entry.roomId() != null) rids.add(entry.roomId());
        }
        Map<Long, Furniture> furniture = new LinkedHashMap<>();
        if (!fids.isEmpty()) furnitureMapper.selectByIds(fids).forEach(f -> {
            furniture.put(f.getId(), f);
            if (f.getRoomId() != null) rids.add(f.getRoomId());
        });
        Map<Long, Room> rooms = new LinkedHashMap<>();
        if (!rids.isEmpty()) roomMapper.selectByIds(rids).forEach(r -> rooms.put(r.getId(), r));
        if (fids.size() != furniture.size() || rids.size() != rooms.size()) throw new BizException(ResultCode.NOT_FOUND);
        for (Room r : rooms.values()) {
            if (r.getHouseId() == null) throw new BizException(ResultCode.NOT_FOUND);
            hids.add(r.getHouseId());
        }
        Map<Long, House> houses = houseShareService.writableHouses(hids, viewer);
        for (Room r : rooms.values())
            ItemLocations.sameFamily(houses.get(r.getHouseId()).getFamilyId(), r.getFamilyId());
        for (Item i : items) {
            Furniture source = furniture.get(i.getFurnitureId());
            Room old = rooms.get(source == null ? i.getRoomId() : source.getRoomId());
            if (source != null) ItemLocations.sameFamily(source.getFamilyId(), i.getFamilyId());
            assertItemAccess(i, old == null ? null : houses.get(old.getHouseId()), viewer);
        }
        return new Anchors(furniture, rooms);
    }

    /** 先批量读取所有旧锚点和目标，验证整批后才更新，部分意图未提供时沿用原值。 */
    @Transactional
    public void locations(ViewerScope viewer, ItemLocationDTO data) {
        var entries = data.getItems();
        List<Long> ids = entries.stream().map(ItemLocationDTO.Entry::id).distinct().sorted().toList();
        if (ids.size() != entries.size()) throw new BizException(ResultCode.BAD_REQUEST, "不能重复选择同一物品");
        Map<Long, Item> items = new LinkedHashMap<>();
        itemMapper.selectList(new LambdaQueryWrapper<Item>().in(Item::getId, ids)
                .orderByAsc(Item::getId).last("FOR UPDATE")).forEach(i -> items.put(i.getId(), i));
        if (items.size() != ids.size()) throw new BizException(ResultCode.NOT_FOUND);
        var anchors = requireEditableBatch(items.values(), entries, viewer);
        var furniture = anchors.furniture();
        var rooms = anchors.rooms();
        for (var e : entries) {
            Item i = items.get(e.id());
            Furniture source = furniture.get(i.getFurnitureId());
            Room old = rooms.get(source == null ? i.getRoomId() : source.getRoomId());
            ItemLocations.requireVersion(e.expectedLocationVersion(), i.getLocationVersion());
            boolean replace = Boolean.TRUE.equals(e.replaceAnchor()) || e.furnitureId() != null || e.roomId() != null;
            Furniture target = replace ? furniture.get(e.furnitureId()) : source;
            Room room = replace ? rooms.get(target == null ? e.roomId() : target.getRoomId()) : old;
            if (target != null) ItemLocations.sameFamily(target.getFamilyId(), i.getFamilyId());
            if (room != null) ItemLocations.sameFamily(room.getFamilyId(), i.getFamilyId());
            else requireOwnFamily(i.getFamilyId(), viewer);
            ItemDTO entry = new ItemDTO();
            entry.setFurnitureId(e.furnitureId()); entry.setRoomId(e.roomId());
            entry.setRelX(e.relX()); entry.setRelY(e.relY()); entry.setMarkSource(e.markSource());
            entry.setPosition(e.position());
            if (Boolean.TRUE.equals(e.clearPosition())) entry.setClearFields(Set.of("position"));
            ItemLocations.apply(mapper, i, entry, target, room, replace);
        }
        for (Item item : items.values()) {
            if (itemMapper.update(null, ItemLocations.positionUpdate(item)) != 1)
                throw new BizException(ResultCode.CONFLICT);
        }
    }

    public void itemDelete(Long id, ViewerScope viewer) {
        itemDelete(id, viewer, null);
    }

    public void itemDelete(Long id, ViewerScope viewer, Long expected) {
        Item item = requireEditable(id, viewer);
        ItemLocations.requireVersion(expected, item.getLocationVersion());
        if (itemMapper.deleteById(id) != 1) throw new BizException(ResultCode.CONFLICT);
    }

    /**
     * 取出食材:原子扣减库存(quantity = quantity - amount)。amount 必须 > 0,且不超过现有数量。
     */
    public void takeItem(Long id, java.math.BigDecimal amount, ViewerScope viewer) {
        takeItem(id, amount, viewer, null);
    }

    void takeItem(Long id, java.math.BigDecimal amount, ViewerScope viewer, Long expected) {
        Item item = requireEditable(id, viewer);
        ItemLocations.requireVersion(expected, item.getLocationVersion());
        if (amount == null || amount.compareTo(java.math.BigDecimal.ZERO) <= 0) {
            throw new BizException(ResultCode.BAD_REQUEST, "取出数量必须大于 0");
        }
        int updated = itemMapper.takeAmount(id, item.getFamilyId(), amount);
        if (updated == 0) {
            throw new BizException(ResultCode.BAD_REQUEST, "取出数量超过现有库存");
        }
    }

    /**
     * 批量设置物品所属家具:furnitureId 为空时解除归属;非空时物品归入该家具(散放房间与相对坐标随之重置)。
     * 跨家庭挪动一律拒绝(物品只能归入同一家庭的家具)。
     */
    public void itemBatchAssignFurniture(ViewerScope viewer, List<Long> ids, Long furnitureId) {
        if (ids == null || ids.isEmpty()) {
            throw new BizException(ResultCode.BAD_REQUEST, "请选择物品");
        }
        long distinct = ids.stream().distinct().count();
        List<Item> found = itemMapper.selectBatchIds(ids.stream().distinct().toList());
        if (found.size() != distinct) {
            throw new BizException(ResultCode.NOT_FOUND, "部分物品不存在或不属于当前家庭");
        }
        requireEditableBatch(found, List.of(), viewer);
        if (furnitureId != null) {
            Furniture f = requireFurniture(furnitureId);
            requireFurnitureWritable(f, viewer);
            for (Item i : found) {
                if (!Objects.equals(i.getFamilyId(), f.getFamilyId())) {
                    throw new BizException(ResultCode.BAD_REQUEST, "只能把物品归入同一家庭的家具");
                }
            }
        }
        LambdaUpdateWrapper<Item> uw = new LambdaUpdateWrapper<Item>()
                .in(Item::getId, ids.stream().distinct().toList());
        uw.set(Item::getFurnitureId, furnitureId)
                .set(Item::getRoomId, null)
                .set(Item::getRelX, null)
                .set(Item::getRelY, null)
                .set(Item::getMarkSource, DictConst.MARK_NONE)
                .setIncrBy(Item::getLocationVersion, 1);
        itemMapper.update(null, uw);
    }

    // ---------- 户型图(2期) ----------

    public Map<String, Object> floorPlan(ViewerScope viewer, Long houseId, Integer floor) {
        House h = houseShareService.requireReadable(houseId, viewer);
        int fl = floor == null ? 1 : floor;
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("houseId", h.getId());
        result.put("houseName", h.getName());
        result.put("planVersion", ItemLocations.version(h.getPlanVersion()));
        result.put("capabilities", List.of("ATOMIC_GEOMETRY", "LEVELS", "PLACEMENT", "LOCATIONS", "UNDO_RESHAPE", "ITEM_REQUEST_V1", "FACING", "ROOM_DESIGN"));
        result.put("floor", fl);

        String imageUrl = null;
        double scale = 100.0;
        if (h.getFloorPlans() != null && !h.getFloorPlans().isBlank()) {
            try {
                JsonNode fp = mapper.readTree(h.getFloorPlans());
                JsonNode level = fp.get(String.valueOf(fl));
                if (level != null) {
                    if (level.hasNonNull("imageUrl")) imageUrl = level.get("imageUrl").asText();
                    if (level.hasNonNull("scale")) scale = level.get("scale").asDouble(100.0);
                }
            } catch (Exception ignored) {
                // 配置损坏回退默认 100px/m
            }
        }
        result.put("imageUrl", imageUrl);
        result.put("scale", scale);

        List<Room> rooms = roomMapper.selectList(new LambdaQueryWrapper<Room>()
                .eq(Room::getHouseId, houseId)
                .eq(Room::getFloor, fl)
                .orderByAsc(Room::getSortOrder)
                .orderByAsc(Room::getId));
        result.put("rooms", rooms);

        List<Long> roomIds = rooms.stream().map(Room::getId).toList();
        List<Furniture> furnitures = roomIds.isEmpty() ? List.of()
                : furnitureMapper.selectList(new LambdaQueryWrapper<Furniture>()
                .in(Furniture::getRoomId, roomIds));
        result.put("furnitures", furnitures);

        List<Long> furnitureIds = furnitures.stream().map(Furniture::getId).toList();
        LambdaQueryWrapper<Item> iq = new LambdaQueryWrapper<>();
        iq.eq(Item::getFamilyId, h.getFamilyId());
        if (!furnitureIds.isEmpty() && !roomIds.isEmpty()) {
            iq.and(q -> q.in(Item::getFurnitureId, furnitureIds).or(a ->
                    a.isNull(Item::getFurnitureId).in(Item::getRoomId, roomIds)));
        } else if (!furnitureIds.isEmpty()) {
            iq.in(Item::getFurnitureId, furnitureIds);
        } else if (!roomIds.isEmpty()) {
            iq.isNull(Item::getFurnitureId).in(Item::getRoomId, roomIds);
        } else {
            result.put("items", List.of());
            return result;
        }
        if (h.getFamilyId().equals(viewer.familyId())) {
            // 本家房子:PRIVATE 只对作者本人与家长显示,不混入圈内分享来的物品
            contentAccess.applyVisible(iq, ContentKind.ITEM, viewer,
                    Item::getFamilyId, Item::getCreatedBy, Item::getVisibility);
        } else {
            // 共享房里的物品:别人录的 PRIVATE 不展示(仅作者本人可见)
            iq.and(q -> q.eq(Item::getCreatedBy, viewer.userId())
                    .or().ne(Item::getVisibility, DictConst.VIS_PRIVATE));
        }
        List<Item> visible = itemMapper.selectList(iq.orderByAsc(Item::getId));
        Map<Long, Furniture> byId = new LinkedHashMap<>();
        for (Furniture f : furnitures) byId.put(f.getId(), f);
        for (Item item : visible) if (item.getFurnitureId() != null) {
            item.setRoomId(null);
            ItemLocations.rotatePin(item, byId.get(item.getFurnitureId()), false);
        }
        result.put("items", visible);
        return result;
    }

    public void saveFloorPlans(Long houseId, ViewerScope viewer, String floorPlans) {
        houseShareService.requireWritable(houseId, viewer);
        houseMapper.update(null, new LambdaUpdateWrapper<House>()
                .eq(House::getId, houseId)
                .set(House::getFloorPlans, PlanLevels.checkedJson(mapper, floorPlans)));
    }

    /** 按一次操作提交。先锁定并核对所有来源和目标，再用只含变化字段的实体批量更新。 */
    @Transactional
    public void saveFloorPlanGeometry(ViewerScope viewer, FloorPlanGeometryDTO dto) {
        House house = houseShareService.requireWritable(dto.houseId(), viewer);
        if (dto.rooms().isEmpty() && dto.furnitures().isEmpty()) {
            throw new BizException(ResultCode.BAD_REQUEST, "请选择要调整的房间或家具");
        }
        Set<Long> roomIds = new HashSet<>();
        List<Room> roomChanges = new ArrayList<>();
        for (var change : dto.rooms()) {
            if (!roomIds.add(change.id())) throw new BizException(ResultCode.BAD_REQUEST, "房间不能重复");
            new FloorPlanShape(mapper, change.geometry());
            Room patch = new Room();
            patch.setId(change.id());
            patch.setGeometry(change.geometry());
            roomChanges.add(patch);
        }

        Set<Long> furnitureIds = new HashSet<>();
        List<Furniture> furnitureChanges = new ArrayList<>();
        for (var change : dto.furnitures()) {
            if (!furnitureIds.add(change.id())) throw new BizException(ResultCode.BAD_REQUEST, "家具不能重复");
            if (change.roomId() != null) roomIds.add(change.roomId());
            Furniture patch = new Furniture();
            patch.setId(change.id());
            patch.setRoomId(change.roomId());
            patch.setX(change.x());
            patch.setY(change.y());
            patch.setW(change.w());
            patch.setH(change.h());
            patch.setRotation(ItemLocations.rotation(change.rotation()));
            furnitureChanges.add(patch);
        }

        // 不能只校验请求里的目标房间。家具库、其他房子和楼层的家具不可借此移入。
        Map<Long, Furniture> current = new LinkedHashMap<>();
        if (!furnitureIds.isEmpty()) {
            List<Furniture> sources = furnitureMapper.selectList(new LambdaQueryWrapper<Furniture>()
                    .in(Furniture::getId, furnitureIds).orderByAsc(Furniture::getId).last("FOR UPDATE"));
            if (sources.size() != furnitureIds.size()) throw new BizException(ResultCode.NOT_FOUND);
            for (Furniture source : sources) {
                if (source.getRoomId() == null || !house.getFamilyId().equals(source.getFamilyId())) {
                    throw new BizException(ResultCode.NOT_FOUND);
                }
                current.put(source.getId(), source);
                roomIds.add(source.getRoomId());
            }
        }
        List<Room> rooms = roomMapper.selectList(new LambdaQueryWrapper<Room>()
                .in(Room::getId, roomIds).orderByAsc(Room::getId).last("FOR UPDATE"));
        if (rooms.size() != roomIds.size()) throw new BizException(ResultCode.NOT_FOUND);
        for (Room room : rooms) {
            if (!house.getId().equals(room.getHouseId()) || !house.getFamilyId().equals(room.getFamilyId())
                    || !dto.floor().equals(room.getFloor())) {
                throw new BizException(ResultCode.NOT_FOUND);
            }
        }
        Map<Long, Room> before = new LinkedHashMap<>();
        rooms.forEach(r -> before.put(r.getId(), r));
        Map<Long, FloorPlanShape> after = new LinkedHashMap<>();
        for (Room patch : roomChanges) {
            FloorPlanShape shape = new FloorPlanShape(mapper, patch.getGeometry());
            after.put(patch.getId(), shape);
            Room prior = before.get(patch.getId());
            if (prior.getDesign() != null) {
                boolean remapped = prior.getGeometry() == null || mapper.readTree(prior.getGeometry()).size() != shape.edges();
                if (remapped || !RoomDesign.stillFits(mapper, prior.getDesign(), patch.getGeometry(),
                        PlanLevels.scale(mapper, house, dto.floor()))) {
                    patch.setDesign(RoomDesign.review(mapper, prior.getDesign()));
                }
            }
        }
        for (Furniture patch : furnitureChanges) {
            Furniture original = current.get(patch.getId());
            Long targetId = patch.getRoomId() == null ? original.getRoomId() : patch.getRoomId();
            Room target = new Room();
            target.setGeometry(after.containsKey(targetId)
                    ? roomChanges.stream().filter(r -> r.getId().equals(targetId)).findFirst().orElseThrow().getGeometry()
                    : before.get(targetId).getGeometry());
            // 整间平移允许保留原本待调整的家具，单独摆放必须完全在室内。
            boolean follow = false;
            if (after.containsKey(targetId) && original.getRoomId().equals(targetId)
                    && FloorPlanShape.center(original) != null && before.get(targetId).getGeometry() != null) {
                Point2D delta = after.get(targetId).translationFrom(new FloorPlanShape(mapper, before.get(targetId).getGeometry()));
                follow = delta != null && original.getW().compareTo(patch.getW()) == 0
                        && original.getH().compareTo(patch.getH()) == 0
                        && Math.abs(original.getX().doubleValue() + delta.getX() - patch.getX().doubleValue()) < .006
                        && Math.abs(original.getY().doubleValue() + delta.getY() - patch.getY().doubleValue()) < .006;
            }
            if (follow) ItemLocations.roundPlacement(after.get(targetId), patch);
            else ItemLocations.validatePlacement(mapper, patch, target);
        }
        adjustScatter(house, viewer, before, after, dto.pins());
        if (!roomChanges.isEmpty()) roomMapper.updateById(roomChanges);
        if (!furnitureChanges.isEmpty()) furnitureMapper.updateById(furnitureChanges);
    }

    private void adjustScatter(House house, ViewerScope viewer, Map<Long, Room> rooms,
                               Map<Long, FloorPlanShape> after, List<FloorPlanGeometryDTO.Pin> restored) {
        Map<Long, FloorPlanGeometryDTO.Pin> pins = new LinkedHashMap<>();
        if (restored != null) for (var pin : restored) {
            if (!after.containsKey(pin.roomId()) || pins.put(pin.id(), pin) != null)
                throw new BizException(ResultCode.BAD_REQUEST);
        }
        if (after.isEmpty()) return;
        Map<Long, FloorPlanShape> origins = new LinkedHashMap<>();
        for (Long id : after.keySet()) {
            String s = rooms.get(id).getGeometry();
            if (s == null || s.isBlank() || "[]".equals(s.trim())) continue;
            var old = new FloorPlanShape(mapper, s);
            if (after.get(id).translationFrom(old) == null) origins.put(id, old);
        }
        if (origins.isEmpty() && pins.isEmpty()) return;
        var rows = itemMapper.selectList(new LambdaQueryWrapper<Item>()
                .in(Item::getRoomId, after.keySet()).isNull(Item::getFurnitureId)
                .isNotNull(Item::getRelX).isNotNull(Item::getRelY)
                .orderByAsc(Item::getId).last("FOR UPDATE"));
        List<Item> updates = new ArrayList<>();
        for (Item i : rows) {
            Long rid = i.getRoomId();
            FloorPlanShape next = after.get(rid), old = origins.get(rid);
            Item change = new Item();
            change.setId(i.getId());
            var pin = pins.remove(i.getId());
            if (pin != null) {
                if (!Objects.equals(pin.roomId(), rid)) throw new BizException(ResultCode.NOT_FOUND);
                change.setRelX(ItemLocations.coordinate(pin.relX()));
                change.setRelY(ItemLocations.coordinate(pin.relY()));
                if (!next.contains(next.position(change))) throw new BizException(ResultCode.BAD_REQUEST);
                change.setMarkSource(DictConst.MARK_MANUAL);
            } else {
                if (old == null || DictConst.MARK_NONE.equals(i.getMarkSource())) continue;
                Point2D point = old.position(i);
                if (!old.contains(point)) continue;
                if (next.contains(point)) {
                    next.reanchor(change, point);
                    if (i.getRelX().compareTo(change.getRelX()) == 0 && i.getRelY().compareTo(change.getRelY()) == 0) continue;
                } else {
                    // 撤下越界标点，保留原数值作为待核对依据，不钳制到边界冒充真实位置。
                    change.setMarkSource(DictConst.MARK_NONE);
                }
            }
            assertItemAccess(i, house, viewer);
            change.setLocationVersion(ItemLocations.version(i.getLocationVersion()) + 1);
            updates.add(change);
        }
        if (!pins.isEmpty()) throw new BizException(ResultCode.NOT_FOUND);
        if (!updates.isEmpty()) itemMapper.updateById(updates);
    }

    /** 裁剪和粘合均保留第一间房。依赖由服务端完整读取，不能以当前用户可见的户型图替代。 */
    @Transactional
    public List<Long> reshapeFloorPlan(ViewerScope viewer, FloorPlanReshapeDTO dto) {
        House house = houseShareService.requireWritable(dto.houseId(), viewer);
        int n = dto.sources().size();
        if ((n != 1 && n != 2) || dto.targets().size() != 3 - n) {
            throw new BizException(ResultCode.BAD_REQUEST, "仅支持一间拆成两间或两间合为一间");
        }
        List<Long> sourceIds = dto.sources().stream().map(FloorPlanGeometryDTO.RoomChange::id).toList();
        if (new HashSet<>(sourceIds).size() != n) throw new BizException(ResultCode.BAD_REQUEST, "来源房间不能重复");

        // 与联动拖动一致，先锁家具再锁房间，按主键排序。未摆放的家具同样属于房间。
        List<Furniture> furniture = furnitureMapper.selectList(new LambdaQueryWrapper<Furniture>()
                .in(Furniture::getRoomId, sourceIds).orderByAsc(Furniture::getId).last("FOR UPDATE"));
        Map<Long, Room> rooms = new LinkedHashMap<>();
        for (Room r : roomMapper.selectList(new LambdaQueryWrapper<Room>()
                .in(Room::getId, sourceIds).orderByAsc(Room::getId).last("FOR UPDATE"))) {
            if (!house.getId().equals(r.getHouseId()) || !house.getFamilyId().equals(r.getFamilyId())
                    || !dto.floor().equals(r.getFloor())) throw new BizException(ResultCode.NOT_FOUND);
            rooms.put(r.getId(), r);
        }
        Map<Long, FloorPlanShape> origins = new LinkedHashMap<>();
        for (var source : dto.sources()) {
            Room r = rooms.get(source.id());
            if (r == null) throw new BizException(ResultCode.NOT_FOUND);
            var expected = new FloorPlanShape(mapper, source.geometry());
            if (r.getGeometry() == null || !expected.sameVertices(new FloorPlanShape(mapper, r.getGeometry()))) {
                throw new BizException(ResultCode.CONFLICT, "房间已调整，请刷新户型图后重试");
            }
            origins.put(source.id(), expected);
        }
        List<FloorPlanShape> targets = dto.targets().stream().map(t -> new FloorPlanShape(mapper, t.geometry())).toList();
        Room first = rooms.get(sourceIds.getFirst());
        if (n == 1) FloorPlanShape.validatePartition(origins.get(first.getId()), targets.get(0), targets.get(1));
        else FloorPlanShape.validatePartition(targets.getFirst(), origins.get(first.getId()), origins.get(sourceIds.get(1)));

        Map<Long, Integer> furnitureTargets = new LinkedHashMap<>();
        for (Furniture f : furniture) {
            if (!house.getFamilyId().equals(f.getFamilyId())) throw new BizException(ResultCode.NOT_FOUND);
            furnitureTargets.put(f.getId(), FloorPlanShape.destination(targets, FloorPlanShape.center(f)));
        }
        if (dto.assignments() != null) {
            for (var e : dto.assignments().entrySet()) {
                if (!furnitureTargets.containsKey(e.getKey()) || e.getValue() < 0 || e.getValue() >= targets.size())
                    throw new BizException(ResultCode.BAD_REQUEST, "家具分配无效");
                furnitureTargets.put(e.getKey(), e.getValue());
            }
        }
        List<Item> items = lockReshapeItems(house, viewer, sourceIds, furnitureTargets.keySet());

        Room retained = new Room();
        retained.setId(first.getId());
        retained.setName(dto.targets().getFirst().name().trim());
        retained.setNote(dto.targets().getFirst().note());
        retained.setGeometry(dto.targets().getFirst().geometry());
        retained.setDesign(RoomDesign.review(mapper, first.getDesign()));
        retained.setMountVersion(ItemLocations.version(first.getMountVersion()) + 1);
        roomMapper.updateById(retained);
        List<Long> targetIds = new ArrayList<>();
        targetIds.add(first.getId());
        if (n == 1) {
            var target = dto.targets().get(1);
            Room added = new Room();
            added.setFamilyId(house.getFamilyId());
            added.setHouseId(house.getId());
            added.setFloor(dto.floor());
            added.setName(target.name().trim());
            added.setNote(target.note());
            added.setGeometry(target.geometry());
            added.setSortOrder(first.getSortOrder());
            added.setCreatedBy(viewer.userId());
            roomMapper.insert(added);
            targetIds.add(Objects.requireNonNull(added.getId()));
        }

        List<Furniture> moved = new ArrayList<>();
        for (Furniture f : furniture) {
            Long dest = targetIds.get(furnitureTargets.get(f.getId()));
            if (dest.equals(f.getRoomId())) continue;
            Furniture patch = new Furniture();
            patch.setId(f.getId());
            patch.setRoomId(dest);
            moved.add(patch);
        }
        List<Item> reanchored = new ArrayList<>();
        for (Item item : items) {
            Item patch = new Item();
            patch.setId(item.getId());
            if (item.getFurnitureId() != null) {
                if (item.getRoomId() != null) {
                    itemMapper.update(null, new LambdaUpdateWrapper<Item>().eq(Item::getId, item.getId())
                            .set(Item::getRoomId, null).setIncrBy(Item::getLocationVersion, 1));
                }
                continue;
            } else {
                Point2D point = origins.get(item.getRoomId()).position(item);
                int target = FloorPlanShape.destination(targets, point);
                patch.setRoomId(targetIds.get(target));
                if (targets.get(target).contains(point)) targets.get(target).reanchor(patch, point);
                else if (item.getRelX() != null || item.getRelY() != null) patch.setMarkSource(DictConst.MARK_NONE);
                patch.setLocationVersion(ItemLocations.version(item.getLocationVersion()) + 1);
            }
            reanchored.add(patch);
        }
        if (!moved.isEmpty()) furnitureMapper.updateById(moved);
        if (!reanchored.isEmpty()) itemMapper.updateById(reanchored);
        // 已迁完全部依赖，不能复用 roomDelete 的清空归属逻辑。
        if (n == 2) roomMapper.deleteById(sourceIds.get(1));
        return targetIds;
    }

    private List<Item> lockReshapeItems(House house, ViewerScope viewer, List<Long> sourceIds, Set<Long> furnitureIds) {
        LambdaQueryWrapper<Item> query = new LambdaQueryWrapper<Item>()
                .select(Item::getId, Item::getFamilyId, Item::getRoomId, Item::getFurnitureId,
                        Item::getRelX, Item::getRelY, Item::getCreatedBy, Item::getVisibility, Item::getMarkSource, Item::getLocationVersion)
                .and(q -> {
                    q.nested(n -> n.isNull(Item::getFurnitureId).in(Item::getRoomId, sourceIds));
                    if (!furnitureIds.isEmpty()) q.or().in(Item::getFurnitureId, furnitureIds);
                }).orderByAsc(Item::getId).last("FOR UPDATE");
        List<Item> items = itemMapper.selectList(query);
        for (Item i : items) {
            if (i.getFurnitureId() != null && !furnitureIds.contains(i.getFurnitureId())) {
                throw new BizException(ResultCode.NOT_FOUND);
            }
            // 房屋写权限已一次校验，物品仍按本家或受邀家庭的编辑准入逐条核对，不暴露依赖明细。
            assertItemAccess(i, house, viewer);
        }
        return items;
    }

    public void saveRoomGeometry(Long id, ViewerScope viewer, String geometry) {
        Room room = requireRoom(id);
        requireRoomWritable(room, viewer);
        if (geometry == null || geometry.isBlank() || "[]".equals(geometry.trim())) {
            releaseRooms(viewer, List.of(room), false);
            return;
        }
        saveFloorPlanGeometry(viewer, new FloorPlanGeometryDTO(room.getHouseId(), room.getFloor(),
                List.of(new FloorPlanGeometryDTO.RoomChange(id, geometry)), List.of()));
    }

    public void saveFurnitureGeometry(Long id, ViewerScope viewer, FurnitureDTO dto) {
        Furniture f = requireFurniture(id);
        requireFurnitureWritable(f, viewer);
        Room target = placementTarget(f, dto.getRoomId() != null ? dto.getRoomId() : f.getRoomId(), viewer);
        f.setRoomId(target.getId());
        f.setX(dto.getX()); f.setY(dto.getY()); f.setW(dto.getW()); f.setH(dto.getH());
        if (dto.getRotation() != null) f.setRotation(ItemLocations.rotation(dto.getRotation()));
        if (FloorPlanShape.center(f) == null) throw new BizException(ResultCode.BAD_REQUEST, "请先选择摆放位置");
        ItemLocations.validatePlacement(mapper, f, target);
        furnitureMapper.update(null, new LambdaUpdateWrapper<Furniture>().eq(Furniture::getId, id)
                .set(Furniture::getX, f.getX()).set(Furniture::getY, f.getY())
                .set(Furniture::getW, f.getW()).set(Furniture::getH, f.getH())
                .set(dto.getRotation() != null, Furniture::getRotation, f.getRotation())
                .set(Furniture::getRoomId, f.getRoomId()));
    }

    public void saveItemPlace(Long id, ViewerScope viewer, ItemDTO dto) {
        ItemDTO point = new ItemDTO();
        point.setExpectedLocationVersion(dto.getExpectedLocationVersion());
        point.setRelX(dto.getRelX()); point.setRelY(dto.getRelY());
        point.setMarkSource(dto.getRelX() == null && dto.getRelY() == null ? DictConst.MARK_NONE : DictConst.MARK_MANUAL);
        itemUpdate(id, viewer, point);
    }

    private void requireText(String s, String msg) {
        if (s == null || s.isBlank()) throw new BizException(ResultCode.BAD_REQUEST, msg);
    }

    /** 本家 + 共享给我的房子 id(房间/家具列表用) */
    private List<Long> accessibleHouseIds(ViewerScope viewer) {
        Long familyId = viewer.familyId();
        if (familyId == null) return List.of();
        List<Long> ids = new ArrayList<>(houseMapper.selectList(new LambdaQueryWrapper<House>()
                        .eq(House::getFamilyId, familyId))
                .stream().map(House::getId).toList());
        ids.addAll(houseShareService.sharedHouseIds(familyId));
        return ids;
    }

    private Room requireRoom(Long id) {
        Room r = id == null ? null : roomMapper.selectById(id);
        if (r == null) throw new BizException(ResultCode.NOT_FOUND);
        return r;
    }

    private Furniture requireFurniture(Long id) {
        Furniture f = id == null ? null : furnitureMapper.selectById(id);
        if (f == null) throw new BizException(ResultCode.NOT_FOUND);
        return f;
    }

    private Item requireItem(Long id) {
        Item i = id == null ? null : itemMapper.selectById(id);
        if (i == null) throw new BizException(ResultCode.NOT_FOUND);
        return i;
    }

    /** 房间可读:挂在房子下按房子判定;理论上房间必挂房子,防御性回退到本家 */
    private void requireRoomReadable(Room r, ViewerScope viewer) {
        House h = houseShareService.houseOfRoom(r.getId());
        if (h == null) {
            requireOwnFamily(r.getFamilyId(), viewer);
            return;
        }
        if (!houseShareService.canRead(h, viewer)) throw new BizException(ResultCode.NOT_FOUND);
    }

    private void requireRoomWritable(Room r, ViewerScope viewer) {
        House h = houseShareService.houseOfRoom(r.getId());
        if (h == null) {
            requireOwnFamily(r.getFamilyId(), viewer);
            return;
        }
        if (!houseShareService.canWrite(h.getId(), h.getFamilyId(), viewer)) {
            throw new BizException(ResultCode.NOT_FOUND);
        }
    }

    private void requireFurnitureWritable(Furniture f, ViewerScope viewer) {
        House h = houseShareService.houseOfFurniture(f.getId());
        if (h == null) {
            requireOwnFamily(f.getFamilyId(), viewer);
            return;
        }
        if (!houseShareService.canWrite(h.getId(), h.getFamilyId(), viewer)) {
            throw new BizException(ResultCode.NOT_FOUND);
        }
    }

    private void requireOwnFamily(Long familyId, ViewerScope viewer) {
        if (familyId == null || !familyId.equals(viewer.familyId())) {
            throw new BizException(ResultCode.NOT_FOUND);
        }
    }

    /** 改/删/取用物品:同家庭按可见性(PRIVATE 只作者本人与家长);共享房子里别人录的 PRIVATE 同样不可动 */
    private Item requireEditable(Long id, ViewerScope viewer) {
        Item i = requireItem(id);
        assertEditable0(i, viewer);
        return i;
    }

    void assertEditable0(Item i, ViewerScope viewer) {
        House house = houseShareService.houseOf(i.getFurnitureId(), i.getRoomId());
        if (house != null && !house.getFamilyId().equals(viewer.familyId())
                && !houseShareService.canWrite(house.getId(), house.getFamilyId(), viewer)) {
            throw new BizException(ResultCode.NOT_FOUND);
        }
        assertItemAccess(i, house, viewer);
    }

    void assertItemAccess(Item i, House house, ViewerScope viewer) {
        if (house != null) ItemLocations.sameFamily(house.getFamilyId(), i.getFamilyId());
        if (house != null && !house.getFamilyId().equals(viewer.familyId())) {
            if (DictConst.VIS_PRIVATE.equals(i.getVisibility())
                    && !Objects.equals(viewer.userId(), i.getCreatedBy())) {
                throw new BizException(ResultCode.NOT_FOUND);
            }
            return;
        }
        requireOwnFamily(i.getFamilyId(), viewer);
        if (!contentAccess.canView(ContentKind.ITEM, i.getFamilyId(), i.getCreatedBy(), i.getVisibility(), viewer)) {
            throw new BizException(ResultCode.NOT_FOUND);
        }
    }
}
