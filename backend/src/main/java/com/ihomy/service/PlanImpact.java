package com.ihomy.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.ihomy.common.BizException;
import com.ihomy.common.DictConst;
import com.ihomy.common.ResultCode;
import com.ihomy.dto.ItemLevelDTO;
import com.ihomy.entity.*;
import com.ihomy.mapper.FurnitureMapper;
import com.ihomy.mapper.ItemMapper;
import com.ihomy.mapper.RoomMapper;
import com.ihomy.service.access.ViewerScope;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.*;

import static com.ihomy.common.ResultCode.*;

/** 预览与撤销都对完整的依赖集合做鉴权。持久化最小逆向记录，绝不把快照交给客户端。 */
@Service
@RequiredArgsConstructor
class PlanImpact {
    private final RoomMapper rooms;
    private final FurnitureMapper furniture;
    private final ItemMapper items;
    private final ItemService access;
    private final HouseShareService shares;
    private final ObjectMapper json = new ObjectMapper();
    private final String previewSecret = UUID.randomUUID().toString();

    record Cabinet(Long id, Long roomId) {}
    record Anchor(Long id, Long roomId, Long furnitureId, BigDecimal relX, BigDecimal relY,
                  String markSource, Long locationVersion) {}
    record Recovery(List<Room> rooms, List<Cabinet> furniture, List<Anchor> anchors, List<Long> targets, String signature) {}
    record Relations(List<Room> rooms, List<Furniture> furniture, List<Item> items) {
        List<Long> roomIds() { return rooms.stream().map(Room::getId).sorted().toList(); }
    }

    static String digest(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private BizException blocked() {
        return new BizException(NOT_FOUND, "当前不能完成这一调整，请刷新后再试");
    }

    private Relations related(House h, ViewerScope v, Integer floor, List<Long> ids, Long onlyFurniture, boolean lock) {
        if (ids != null && ids.isEmpty()) throw blocked();
        LambdaQueryWrapper<Room> selected = new LambdaQueryWrapper<Room>().eq(Room::getHouseId,h.getId())
                .eq(floor != null,Room::getFloor,floor).in(ids != null,Room::getId,ids).orderByAsc(Room::getId);
        List<Room> layer = rooms.selectList(selected);
        if (ids != null && ids.size() != layer.size()) throw blocked();
        if (layer.isEmpty()) {
            if (onlyFurniture != null) throw blocked();
            return new Relations(List.of(),List.of(),List.of());
        }
        var fq = new LambdaQueryWrapper<Furniture>().in(Furniture::getRoomId, layer.stream().map(Room::getId).toList())
                .eq(onlyFurniture != null, Furniture::getId, onlyFurniture).orderByAsc(Furniture::getId);
        List<Furniture> cabinets = furniture.selectList(lock ? fq.last("FOR UPDATE") : fq);
        if (onlyFurniture != null) {
            if (cabinets.size() != 1) throw blocked();
            // 单个柜子回库或删除时，只展示和锁定它当前所在的房间。
            Long parent = cabinets.getFirst().getRoomId();
            layer = layer.stream().filter(r -> r.getId().equals(parent)).toList();
            if (layer.size() != 1) throw blocked();
        }
        List<Long> roomIds = layer.stream().map(Room::getId).toList();
        if (lock) {
            layer = rooms.selectList(new LambdaQueryWrapper<Room>().in(Room::getId,roomIds)
                    .eq(floor != null,Room::getFloor,floor).orderByAsc(Room::getId).last("FOR UPDATE"));
            if (layer.size() != roomIds.size()) throw blocked();
        }
        if (layer.stream().anyMatch(r -> !h.getFamilyId().equals(r.getFamilyId()) || !h.getId().equals(r.getHouseId()))
                || cabinets.stream().anyMatch(f -> !h.getFamilyId().equals(f.getFamilyId()))) throw blocked();
        List<Long> fids = cabinets.stream().map(Furniture::getId).toList();
        var iq = new LambdaQueryWrapper<Item>().select(Item::getId, Item::getRoomId, Item::getFamilyId,
                        Item::getFurnitureId, Item::getVisibility, Item::getCreatedBy, Item::getLocationVersion,
                        Item::getRelX, Item::getRelY, Item::getMarkSource, Item::getUpdatedAt)
                .orderByAsc(Item::getId);
        if (onlyFurniture != null) iq.eq(Item::getFurnitureId,onlyFurniture);
        else iq.and(q -> {
            q.nested(n -> n.isNull(Item::getFurnitureId).in(Item::getRoomId,roomIds));
            if (!fids.isEmpty()) q.or().in(Item::getFurnitureId,fids);
        });
        var contents = items.selectList(lock ? iq.last("FOR UPDATE") : iq);
        try {
            for (Item i : contents) access.assertItemAccess(i,h,v);
        } catch (BizException denied) { throw blocked(); }
        return new Relations(layer,cabinets,contents);
    }

    private Relations selection(House h, ViewerScope v, ItemLevelDTO intent, boolean lock) {
        String op = intent.getAction();
        boolean whole = Set.of("RENUMBER","DELETE_FLOOR").contains(op);
        boolean single = Set.of("LIBRARY","DELETE_FURNITURE").contains(op);
        if (!whole && !single && (intent.getRoomIds() == null || intent.getRoomIds().isEmpty())) throw blocked();
        if (single && intent.getFurnitureId() == null) throw blocked();
        if (h == null || !Objects.equals(h.getId(),intent.getHouseId())) throw blocked();
        return related(h,v,intent.getFloor(),whole || single ? null : intent.getRoomIds(),
                single ? intent.getFurnitureId() : null,lock);
    }

    /** 绑定房屋版本、具体选区与发起上下文，重启或过期后要求再次预览。 */
    private String proof(ViewerScope v, House h, ItemLevelDTO intent, Relations selected, long expires) {
        String payload = json.writeValueAsString(Arrays.asList(v.userId(),v.familyId(),h.getId(),h.getPlanVersion(),
                intent.getAction(),intent.getFloor(),intent.getTargetFloor(),intent.getFurnitureId(),selected.roomIds(),
                signature(selected),expires));
        try {
            var mac = javax.crypto.Mac.getInstance("HmacSHA256");
            mac.init(new javax.crypto.spec.SecretKeySpec(previewSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return expires + "." + HexFormat.of().formatHex(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.GeneralSecurityException impossible) { throw new IllegalStateException(impossible); }
    }

    Map<String,Object> preview(ViewerScope v, ItemLevelDTO dto) {
        House house = shares.requireWritable(dto.getHouseId(),v);
        ItemLocations.requireVersion(dto.getExpectedPlanVersion(), house.getPlanVersion());
        Relations state = selection(house, v, dto, false);
        Map<String,Object> result = new LinkedHashMap<>();
        long expires = System.currentTimeMillis() + 180_000L;
        result.put("previewId",proof(v,house,dto,state,expires));
        if ("MOVE_ROOMS".equals(dto.getAction())) {
            PlanTransfer move = PlanTransfer.project(json, house, dto.getFloor(), dto.getTargetFloor(), state);
            var all = rooms.selectList(new LambdaQueryWrapper<Room>().eq(Room::getHouseId, house.getId()));
            int to = dto.getTargetFloor();
            result.put("newFloor", !PlanLevels.order(PlanLevels.parse(json, house.getFloorPlans()), all).contains(to));
            result.put("sourceScale", move.sourceScale());
            result.put("targetScale", move.targetScale());
            result.put("overlapRooms", move.overlaps(json, all.stream().filter(r -> r.getFloor() == to).toList()));
        }
        result.put("expiresAt",expires);
        result.put("planVersion",house.getPlanVersion());
        result.put("rooms",state.rooms().stream().map(r -> Map.of("name",r.getName(),"id",r.getId())).toList());
        result.put("furnitureCount",state.furniture().size());
        result.put("itemCount",state.items().size());
        result.put("scatterCount",state.items().stream().filter(i -> i.getFurnitureId() == null).count());
        return result;
    }

    Relations check(House h, ViewerScope v, ItemLevelDTO intent) {
        Relations state = selection(h,v,intent,true);
        String token = intent.getPreviewId();
        long expires = 0;
        if (token != null && token.matches("[0-9]{13}[.][0-9a-f]{64}")) expires = Long.parseLong(token.substring(0,13));
        if (expires <= System.currentTimeMillis() || !MessageDigest.isEqual(token.getBytes(StandardCharsets.US_ASCII),
                proof(v,h,intent,state,expires).getBytes(StandardCharsets.US_ASCII))) {
            throw new BizException(CONFLICT,"预览已失效，请重新核对影响范围");
        }
        return state;
    }

    private String signature(Relations state) {
        return digest(json.writeValueAsString(state));
    }

    String recovery(House h, ViewerScope v, Relations before, List<Long> targets) {
        var after = related(h,v,null,targets,null,true);
        var cabinets = before.furniture().stream().map(f -> new Cabinet(f.getId(),f.getRoomId())).toList();
        var anchors = before.items().stream().filter(i -> i.getFurnitureId() == null || i.getRoomId() != null)
                .map(i -> new Anchor(i.getId(),i.getRoomId(),i.getFurnitureId(),i.getRelX(),i.getRelY(),
                        i.getMarkSource(),i.getLocationVersion())).toList();
        return json.writeValueAsString(new Recovery(before.rooms(),cabinets,anchors,targets,signature(after)));
    }

    void restore(House house, ViewerScope v, ItemOperation original) {
        if (!DictConst.ITEM_SAVED.equals(original.getStatus()) || original.getUndoData() == null
                || original.getUndoUntil() == null || !original.getUndoUntil().isAfter(LocalDateTime.now(java.time.ZoneOffset.UTC))
                || !Objects.equals(original.getPlanVersion(),house.getPlanVersion()))
            throw new BizException(CONFLICT,"本次拆并已过期或之后有新改动");
        Recovery snapshot = json.readValue(original.getUndoData(),Recovery.class);
        Relations current = related(house,v,null,snapshot.targets(),null,true);
        if (!signature(current).equals(snapshot.signature())) throw new BizException(CONFLICT,"房间内容已变化，请刷新后再试");
        var restoreIds = snapshot.rooms().stream().map(Room::getId).toList();
        for (Room r : snapshot.rooms()) {
            if (!r.getHouseId().equals(house.getId()) || !r.getFamilyId().equals(house.getFamilyId())) throw blocked();
            if (snapshot.targets().contains(r.getId())) {
                rooms.update(null,new LambdaUpdateWrapper<Room>().eq(Room::getId,r.getId())
                        .set(Room::getName,r.getName()).set(Room::getNote,r.getNote()).set(Room::getGeometry,r.getGeometry())
                        .set(Room::getDesign, r.getDesign()).setIncrBy(Room::getMountVersion, 1));
            } else {
                if (rooms.selectById(r.getId()) != null) throw new BizException(CONFLICT);
                r.setMountVersion(ItemLocations.version(r.getMountVersion()) + 1);
                rooms.insert(r);
            }
        }
        for (Cabinet f : snapshot.furniture()) furniture.update(null,new LambdaUpdateWrapper<Furniture>()
                .eq(Furniture::getId,f.id()).set(Furniture::getRoomId,f.roomId()));
        for (Anchor i : snapshot.anchors()) {
            int rows = items.update(null, new LambdaUpdateWrapper<Item>().eq(Item::getId,i.id())
                    .eq(Item::getFamilyId,house.getFamilyId()).set(Item::getRoomId,i.roomId())
                    .set(Item::getFurnitureId,i.furnitureId()).set(Item::getRelX,i.relX()).set(Item::getRelY,i.relY())
                    .set(Item::getMarkSource,i.markSource()).setIncrBy(Item::getLocationVersion,1));
            if (rows != 1) throw new BizException(CONFLICT);
        }
        for (Long added : snapshot.targets()) if (!restoreIds.contains(added)) rooms.deleteById(added);
    }
}
