package com.ihomy.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.ihomy.common.BizException;
import com.ihomy.common.DictConst;
import com.ihomy.common.ResultCode;
import com.ihomy.dto.*;
import com.ihomy.entity.*;
import com.ihomy.mapper.*;
import com.ihomy.service.access.ViewerScope;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.SerializationFeature;

import java.time.LocalDateTime;
import java.util.*;

import static com.ihomy.common.ResultCode.*;

/** 请求占位、归属检查、版本和业务写入同一事务。重复请求从已提交回执恢复，绝不重放副作用。 */
@Service
@RequiredArgsConstructor
public class ItemWriteService {
    private final ItemService service;
    private final HouseShareService shares;
    private final ItemOperationMapper operations;
    private final HouseMapper houses;
    private final RoomMapper rooms;
    private final FurnitureMapper cabinets;
    private final ItemMapper items;
    private final PlanLevels levels;
    private final PlanImpact impact;
    private final ItemWriteScope scope;
    private final FileService files;
    private final ObjectMapper json = new ObjectMapper();
    @Value("${ihomy.item.layout-writes:true}")
    private boolean enabled;

    public String uploadImage(ViewerScope v, org.springframework.web.multipart.MultipartFile file) {
        if (v.guest() || v.familyId() == null) throw new BizException(NOT_FOUND);
        if (!enabled) throw new BizException(CONFLICT, "户型编辑暂不可用");
        return files.uploadItemImage(file, v.familyId(), v.userId());
    }

    private record Permissions(Set<Long> houses, Set<Long> items) {}
    private static String uuid(String id) {
        try {
            if (id != null && UUID.fromString(id).toString().equals(id)) return id;
        } catch (IllegalArgumentException ignored) { }
        throw new BizException(BAD_REQUEST,"请求标识无效");
    }

    private ItemOperation receipt(String uuid, boolean lock) {
        var q = new LambdaQueryWrapper<ItemOperation>().eq(ItemOperation::getRequestId,uuid(uuid));
        return operations.selectOne(lock ? q.last("FOR UPDATE") : q);
    }

    private void actor(ViewerScope v, ItemOperation op) {
        if (op == null || !Objects.equals(op.getUserId(),v.userId()) || !Objects.equals(op.getActorFamilyId(),v.familyId()))
            throw new BizException(NOT_FOUND);
        if (!op.getExpiresAt().isAfter(LocalDateTime.now(java.time.ZoneOffset.UTC))) throw new BizException(CONFLICT,"请求已过期，请重新加载");
    }

    private void authorize(ViewerScope v, ItemOperation op) {
        actor(v,op);
        if (op.getScopeIds() == null) throw new BizException(NOT_FOUND);
        var ids = json.readValue(op.getScopeIds(),Permissions.class);
        if ("HOUSE_SHARES".equals(op.getAction())) shares.requireOwnerFamily(op.getHouseId(), v);
        shares.writableHouses(ids.houses(), v);
        if (!ids.items().isEmpty()) {
            List<Item> rows = items.selectByIds(ids.items());
            if (rows.size() != ids.items().size()) throw new BizException(NOT_FOUND);
            service.requireEditableBatch(rows, List.of(), v);
        }
    }

    private ItemOperation reserve(ViewerScope v, String action, Long id, Object body, ItemWriteRevision revision, String original) {
        if (revision.id() == null) return null;
        ItemOperation op = new ItemOperation();
        op.setRequestId(uuid(revision.id()));
        op.setAction(action);
        op.setActorFamilyId(v.familyId());
        op.setUserId(v.userId());
        op.setFamilyId(v.familyId());
        op.setPayloadHash(PlanImpact.digest(json.writer().with(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
                .writeValueAsString(Arrays.asList(action, id, body, original))));
        operations.reserve(op);
        var stored = receipt(op.getRequestId(),true);
        actor(v,stored);
        if (!Objects.equals(op.getPayloadHash(),stored.getPayloadHash()))
            throw new BizException(CONFLICT,"同一请求标识不能用于不同的操作");
        return stored;
    }

    private Object existing(ViewerScope v, ItemOperation op) {
        authorize(v,op);
        Long id = op.getResultId();
        Object data = switch (op.getAction()) {
            case "HOUSE_NEW" -> shares.requireWritable(id,v);
            case "ROOM_NEW" -> rooms.selectById(id);
            case "FURNITURE_NEW" -> cabinets.selectById(id);
            case "ITEM_NEW" -> items.selectById(id);
            default -> null;
        };
        if (op.getAction().endsWith("_NEW") && data == null) throw new BizException(NOT_FOUND);
        if (data instanceof Room r) shares.requireWritable(r.getHouseId(),v);
        // 新建响应和回执重放必须使用同一显示坐标。库存里的点始终保持家具局部坐标。
        if (data instanceof Item i && i.getFurnitureId() != null) {
            ItemLocations.rotatePin(i, cabinets.selectById(i.getFurnitureId()), false);
        }
        if (data instanceof Furniture f) {
            if (f.getRoomId() == null) ItemLocations.sameFamily(f.getFamilyId(),v.familyId());
            else {
                House h = shares.houseOfFurniture(f.getId());
                if (h == null || !shares.canRead(h,v)) throw new BizException(NOT_FOUND);
            }
        }
        return data;
    }

    public record AssistantPlace(long houseId, long planVersion, String path) {}

    /** 助手卡片只关联本家庭位置，确认时再走通用锁序并检查该房屋版本。 */
    public AssistantPlace assistantPlace(ViewerScope viewer, Long roomId) {
        Room room = rooms.selectById(roomId);
        if (room == null || !Objects.equals(room.getFamilyId(), viewer.familyId())) throw new BizException(NOT_FOUND);
        House house = houses.selectById(room.getHouseId());
        if (house == null || !Objects.equals(house.getFamilyId(), viewer.familyId())) throw new BizException(NOT_FOUND);
        return new AssistantPlace(house.getId(), ItemLocations.version(house.getPlanVersion()),
                house.getName() + " › " + room.getFloor() + "F › " + room.getName());
    }

    public Map<String,Object> preview(ViewerScope v, ItemLevelDTO intent) {
        if (!enabled) throw new BizException(CONFLICT,"户型编辑暂不可用");
        return impact.preview(v,intent);
    }

    public Map<String,Object> plan(ViewerScope v, Long houseId, Integer floor) {
        var plan = service.floorPlan(v,houseId,floor);
        if (!enabled) {
            plan.put("capabilities",List.of());
            return plan;
        }
        ItemOperation undo = operations.latestUndo(houseId,v.familyId(),v.userId(),(long)plan.get("planVersion"));
        // 不把另一层的操作入口或已不可见的关联内容带到当前楼层。
        if (undo != null && undo.getScopeIds() != null
                && plan.get("rooms") instanceof List<?> rooms
                && rooms.stream().anyMatch(row -> row instanceof Room r && r.getId().equals(undo.getResultId()))
                && plan.get("items") instanceof List<?> visible) {
            Set<Long> present = new HashSet<>();
            for (Object row : visible) if (row instanceof Item item) present.add(item.getId());
            var scope = json.readValue(undo.getScopeIds(), Permissions.class);
            if (present.containsAll(scope.items())) plan.put("undo", summary(undo));
        }
        return plan;
    }

    private Map<String,Object> summary(ItemOperation op) {
        Map<String,Object> out = new LinkedHashMap<>();
        out.put("requestId",op.getRequestId());
        out.put("action",op.getAction());
        out.put("status",op.getStatus() == null ? DictConst.ITEM_SAVED : op.getStatus());
        out.put("resultId",op.getResultId());
        out.put("planVersion",op.getPlanVersion());
        if (op.getUndoUntil() != null) out.put("undoSeconds",Math.max(0,
                java.time.Duration.between(LocalDateTime.now(java.time.ZoneOffset.UTC),op.getUndoUntil()).toSeconds()));
        return out;
    }

    public Map<String,Object> status(ViewerScope v,String id) {
        var op = receipt(id,false);
        authorize(v,op);
        var result = summary(op);
        if (op.getHouseId() != null && !Objects.equals(op.getPlanVersion(),
                shares.requireReadable(op.getHouseId(),v).getPlanVersion())) result.remove("undoSeconds");
        return result;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Object apply(ViewerScope v, String action, Long id, Object body) {
        return execute(v,action,id,body,null);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void undo(ViewerScope v,String request,ItemWriteDTO intent) {
        ItemOperation original = receipt(request,false);
        authorize(v,original);
        if (!Set.of("SPLIT","MERGE").contains(original.getAction())) throw new BizException(BAD_REQUEST);
        execute(v,"UNDO",original.getHouseId(),intent,request);
    }

    private Object execute(ViewerScope v,String action,Long id,Object body,String original) {
        if (v.guest() || v.familyId() == null) throw new BizException(NOT_FOUND);
        var revision = ItemWriteRevision.of(body);
        String route = action;
        if ("RESHAPE".equals(action)) action = ((FloorPlanReshapeDTO)body).sources().size()==1 ? "SPLIT" : "MERGE";
        if ("PLACEMENT".equals(action)) {
            String type = ((FurnitureDTO) body).getAction();
            action = switch (type == null ? "PLACE" : type) {
                case "PLACE" -> "PLACE";
                case "LIBRARY" -> "LIBRARY";
                case "DELETE" -> "FURNITURE_DELETE";
                default -> throw new BizException(BAD_REQUEST);
            };
        }
        // 兼容写先按现有关联校验权限，再返回升级提示，不泄露其他家庭数据。
        boolean legacy = revision.id() == null;
        if (!legacy) revision.requireSupported(route, enabled);
        ItemOperation op = reserve(v,action,id,body,revision,original);
        if (op != null && !DictConst.ITEM_PENDING.equals(op.getStatus())) return existing(v,op);
        var locked = scope.lock(v,action,id,body);
        if (legacy) revision.requireSupported(route, enabled);
        revision.check(locked.houses().values());
        revision.checkDetail(action, id, body, locked);
        House h = locked.primary();
        if (body instanceof ItemDTO d && op != null && !action.equals("ITEM_NEW") && d.getExpectedLocationVersion() == null)
            throw new BizException(CONFLICT,"请重新读取物品位置");
        if (op != null && body instanceof FurnitureDTO d && h != null && Set.of("LIBRARY","FURNITURE_DELETE").contains(action)) {
            ItemLevelDTO check = new ItemLevelDTO();
            check.setAction("LIBRARY".equals(action) ? "LIBRARY" : "DELETE_FURNITURE");
            check.setHouseId(h.getId());
            check.setFloor(locked.rooms().get(locked.furniture().get(id).getRoomId()).getFloor());
            check.setFurnitureId(id);
            check.setPreviewId(d.getPreviewId());
            impact.check(h,v,check);
        }
        Object result = null;
        switch (action) {
            case "HOUSE_NEW" -> result = service.houseCreate(v,(HouseDTO)body);
            case "HOUSE_EDIT" -> service.houseUpdate(id,v,(HouseDTO)body);
            case "HOUSE_SHARES" -> shares.replaceShares(id, v, v.userId(), ((HouseShareDTO) body).getFamilyIds());
            case "HOUSE_DELETE" -> {
                operations.invalidate(id);
                service.houseDelete(id,v);
                locked.refs().houses().remove(id);
                h = null;
            }
            case "ROOM_NEW" -> result = service.roomCreate(v,(RoomDTO)body);
            case "ROOM_EDIT" -> {
                var dto = (RoomDTO) body;
                var move = revision.roomChange(locked.rooms().get(id), dto);
                if (move != null) {
                    var dependencies = impact.check(h, v, move);
                    levels.update(h, v, move, dependencies);
                }
                service.roomUpdate(id, v, dto);
            }
            case "DRAW" -> service.saveRoomGeometry(id,v,((RoomDTO)body).getGeometry());
            case "FURNITURE_NEW" -> result = service.furnitureCreate(v,(FurnitureDTO)body);
            case "FURNITURE_EDIT" -> service.furnitureUpdate(id,v,(FurnitureDTO)body);
            case "FURNITURE_DELETE" -> service.furnitureDelete(id,v);
            case "LIBRARY" -> service.unplaceFurniture(id,v);
            case "PLACE" -> service.saveFurnitureGeometry(id,v,(FurnitureDTO)body);
            case "ITEM_NEW" -> result = service.itemCreate(v,(ItemDTO)body);
            case "ITEM_EDIT" -> service.itemUpdate(id,v,(ItemDTO)body);
            case "ITEM_DELETE" -> {
                service.itemDelete(id, v, body instanceof ItemDTO d ? d.getExpectedLocationVersion() : null);
                locked.refs().items().remove(id);
            }
            case "TAKE" -> {
                var d = (ItemTakeDTO) body;
                if (op != null && d.getExpectedLocationVersion() == null) throw new BizException(CONFLICT);
                service.takeItem(id, d.getAmount(), v, d.getExpectedLocationVersion());
            }
            case "BATCH" -> {
                var d = (ItemBatchDTO)body;
                service.itemBatchAssignFurniture(v,d.getIds(),d.getFurnitureId());
            }
            case "PIN" -> service.saveItemPlace(id,v,(ItemDTO)body);
            case "LOCATIONS" -> service.locations(v,(ItemLocationDTO)body);
            case "GEOMETRY" -> service.saveFloorPlanGeometry(v,(FloorPlanGeometryDTO)body);
            case "LEVELS" -> {
                var d = (ItemLevelDTO)body;
                if (d.getHouseId() == null) d.setHouseId(id);
                var dependencies = Set.of("RENUMBER","DELETE_FLOOR","CLEAR","DELETE_ROOMS","MOVE_ROOMS").contains(d.getAction())
                        ? impact.check(h, v, d) : null;
                levels.update(h, v, d, dependencies);
            }
            case "SPLIT","MERGE" -> {
                var d = (FloorPlanReshapeDTO)body;
                ItemLevelDTO intent = new ItemLevelDTO();
                intent.setAction("RESHAPE");
                intent.setHouseId(d.houseId()); intent.setFloor(d.floor()); intent.setPreviewId(d.previewId());
                intent.setRoomIds(d.sources().stream().map(FloorPlanGeometryDTO.RoomChange::id).toList());
                var before = impact.check(h, v, intent);
                var targets = service.reshapeFloorPlan(v, d);
                before.items().forEach(i -> locked.refs().items().add(i.getId()));
                op.setResultId(targets.getFirst());
                op.setUndoData(impact.recovery(h, v, before, targets));
            }
            case "UNDO" -> {
                var previous = receipt(original,true);
                authorize(v,previous);
                impact.restore(h,v,previous);
                int changed = operations.update(null, new LambdaUpdateWrapper<ItemOperation>()
                        .eq(ItemOperation::getId,previous.getId()).eq(ItemOperation::getStatus,DictConst.ITEM_SAVED)
                        .gt(ItemOperation::getUndoUntil,LocalDateTime.now(java.time.ZoneOffset.UTC)).set(ItemOperation::getStatus,DictConst.ITEM_UNDONE)
                        .set(ItemOperation::getUndoUntil,null).set(ItemOperation::getUndoData,null));
                if (changed != 1) throw new BizException(CONFLICT);
            }
            default -> throw new BizException(BAD_REQUEST);
        }
        if (!action.equals("HOUSE_DELETE")) for (House house : locked.houses().values()) {
            long version = ItemLocations.version(house.getPlanVersion());
            if (houses.update(null,new LambdaUpdateWrapper<House>().eq(House::getId,house.getId())
                    .eq(House::getPlanVersion,version).setIncrBy(House::getPlanVersion,1)) != 1)
                throw new BizException(CONFLICT);
            house.setPlanVersion(version + 1);
        }
        if (op != null) {
            if (result instanceof House x) { h=x; locked.refs().houses().add(x.getId()); op.setResultId(x.getId()); }
            if (result instanceof Room x) op.setResultId(x.getId());
            if (result instanceof Furniture x) op.setResultId(x.getId());
            if (result instanceof Item x) { op.setResultId(x.getId()); locked.refs().items().add(x.getId()); }
            if (h != null) {
                op.setHouseId(h.getId()); op.setFamilyId(h.getFamilyId()); op.setPlanVersion(h.getPlanVersion());
            }
            op.setScopeIds(json.writeValueAsString(new Permissions(locked.refs().houses(),locked.refs().items())));
            if (operations.finish(op) != 1) throw new BizException(CONFLICT);
        }
        return result;
    }

    @Scheduled(fixedDelay = 60000)
    public void expireOperations() {
        operations.purgeSnapshots();
        operations.purgeReceipts();
    }
}
