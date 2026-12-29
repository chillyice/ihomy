package com.ihomy.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.ihomy.common.BizException;
import com.ihomy.common.DictConst;
import com.ihomy.common.Result;
import com.ihomy.common.ResultCode;
import com.ihomy.dto.IotAnchorDTO;
import com.ihomy.dto.IotPlanCommandDTO;
import com.ihomy.entity.*;
import com.ihomy.mapper.HouseMapper;
import com.ihomy.mapper.IotDeviceMapper;
import com.ihomy.mapper.RoomMapper;
import com.ihomy.service.access.ViewerScope;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.async.DeferredResult;
import tools.jackson.databind.ObjectMapper;

import java.util.*;


/** 户型协作权限不授予设备访问权。挂点跟随房间 ID，独立版本防止旧图控制已改绑的设备。 */
@Service
@RequiredArgsConstructor
public class IotPlanService {
    private final HouseMapper houses;
    private final RoomMapper rooms;
    private final IotDeviceMapper devices;
    private final HomeAssistantService ha;
    private final IotLiveFeed feed;
    private final IotPlanUpdates updates;
    private final ObjectMapper json;
    private final Set<Long> running = new HashSet<>();
    @Value("${ihomy.item.layout-writes:true}")
    private boolean layoutWrites;
    @Value("${ihomy.iot.plan-control:true}")
    private boolean planControl;

    private void requireControl() {
        if (!planControl) throw new BizException(ResultCode.CONFLICT, "户型设备控制已暂停");
    }

    // 同一实例内，场景和单设备命令共用在途集合。临界区只占用设备标识，网络请求不持有锁。
    private synchronized void claim(Set<Long> ids) {
        if (!Collections.disjoint(running, ids)) throw new BizException(ResultCode.CONFLICT, "设备操作正在确认");
        running.addAll(ids);
    }

    private synchronized void release(Set<Long> ids) {
        running.removeAll(ids);
    }

    record Anchor(long houseId, long roomId, long version, double x, double y, double height, String entityId, Long binding) {
        boolean matches(IotDevice device) {
            return Objects.equals(entityId, device.getEntityId())
                    && binding != null && binding == ItemLocations.version(device.getAnchorVersion());
        }
    }
    record Snapshot(Map<String,Object> body, Set<Long> visible, String stamp) {}

    private static BizException missing() { return new BizException(ResultCode.NOT_FOUND); }
    private static BizException stale() {
        return new BizException(ResultCode.CONFLICT, "户型或设备位置已经变化，请刷新后核对");
    }

    private House own(ViewerScope v, long houseId, boolean lock) {
        if (v.guest() || !v.hasFamily()) throw missing();
        House h = lock ? houses.selectOne(new LambdaQueryWrapper<House>().eq(House::getId, houseId)
                .eq(House::getFamilyId, v.familyId()).last("FOR UPDATE")) : houses.selectById(houseId);
        if (h == null || !Objects.equals(h.getFamilyId(), v.familyId())) throw missing();
        return h;
    }

    private static boolean sameRoom(Room r, House h, int floor) {
        return r != null && h.getId().equals(r.getHouseId()) && h.getFamilyId().equals(r.getFamilyId())
                && Objects.equals(r.getFloor(), floor);
    }

    private Anchor readAnchor(IotDevice device) {
        if (device.getPlanAnchor() == null) return null;
        try { return json.readValue(device.getPlanAnchor(), Anchor.class); }
        catch (RuntimeException e) { return null; }
    }

    private boolean fits(Anchor a, Room room, IotDevice d, Map<Long,FloorPlanShape> shapes) {
        return a != null && a.matches(d) && fitsRoom(a, room, shapes);
    }

    private boolean fitsRoom(Anchor a, Room room, Map<Long,FloorPlanShape> shapes) {
        if (room == null || room.getGeometry() == null || a.roomId != room.getId()
                || a.houseId != room.getHouseId() || a.version != ItemLocations.version(room.getMountVersion())) return false;
        try {
            return shapes.computeIfAbsent(room.getId(), id -> new FloorPlanShape(json, room.getGeometry())).containsRatio(a.x, a.y);
        } catch (BizException e) { return false; }
    }

    @Transactional
    public void bind(ViewerScope v, long id, IotAnchorDTO dto) {
        if (!layoutWrites) throw new BizException(ResultCode.CONFLICT, "户型编辑暂不可用");
        var house = own(v, dto.houseId(), true);
        ItemLocations.requireVersion(dto.expectedPlanVersion(), house.getPlanVersion());
        var d = ha.requireDevice(v, id, null);
        if (!IotState.safe(d) || !Integer.valueOf(1).equals(d.getEnabled())) throw missing();
        Anchor anchor = null;
        if (!Boolean.TRUE.equals(dto.remove())) {
            if (dto.roomId() == null || dto.x() == null || dto.y() == null || dto.height() == null
                    || !Double.isFinite(dto.height()) || dto.height() < 0 || dto.height() > 12) {
                throw new BizException(ResultCode.BAD_REQUEST, "请选择设备位置和安装高度");
            }
            Room room = rooms.selectById(dto.roomId());
            if (!sameRoom(room, house, dto.floor())) throw missing();
            anchor = new Anchor(house.getId(), room.getId(), ItemLocations.version(room.getMountVersion()),
                    dto.x(), dto.y(), dto.height(), d.getEntityId(), dto.anchorVersion() + 1);
            if (!fitsRoom(anchor, room, new HashMap<>())) throw new BizException(ResultCode.BAD_REQUEST, "请将设备放在房间内");
        } else {
            var old = readAnchor(d);
            if (old == null || old.houseId != dto.houseId()) throw missing();
        }
        int count = devices.update(null, new LambdaUpdateWrapper<IotDevice>()
                .eq(IotDevice::getFamilyId, v.familyId()).eq(IotDevice::getId, id)
                .eq(IotDevice::getEnabled, 1).eq(IotDevice::getEntityId, d.getEntityId())
                .eq(IotDevice::getAnchorVersion, dto.anchorVersion())
                .set(IotDevice::getPlanAnchor, anchor == null ? null : json.writeValueAsString(anchor))
                .setIncrBy(IotDevice::getAnchorVersion, 1));
        if (count != 1) throw stale();
        org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                new org.springframework.transaction.support.TransactionSynchronization() {
                    @Override public void afterCommit() { updates.signal(v.familyId(), id); }
                });
    }

    public Map<String,Object> snapshot(ViewerScope v, long houseId, int floor, boolean manage, boolean control) {
        return collect(v, houseId, floor, manage, control).body;
    }

    public DeferredResult<Result<Boolean>> watch(ViewerScope v, long houseId, int floor, String stamp,
                                                 boolean manage, boolean control) {
        Snapshot snapshot = collect(v, houseId, floor, manage, control);
        return updates.listen(v.familyId(), snapshot.visible, !snapshot.stamp.equals(stamp));
    }

    private Snapshot collect(ViewerScope v, long houseId, int floor, boolean manage, boolean control) {
        manage = manage && layoutWrites;
        control = control && planControl;
        House h = own(v, houseId, false);
        var cfg = ha.find(v.familyId());
        String link = feed.follow(cfg);
        boolean online = "live".equals(link) || "poll".equals(link);
        var roomMap = new HashMap<Long,Room>();
        var versions = new HashMap<Long,Long>();
        var shapes = new HashMap<Long,FloorPlanShape>();
        var rows = new ArrayList<Map<String,Object>>();
        var choices = new ArrayList<Map<String,Object>>();
        var sceneRows = new ArrayList<Map<String,Object>>();
        var visible = new HashSet<Long>();
        if (!"disabled".equals(link)) {
            for (Room r : rooms.selectList(new LambdaQueryWrapper<Room>().eq(Room::getHouseId, houseId)
                    .eq(!manage, Room::getFloor, floor))) if (h.getFamilyId().equals(r.getFamilyId())) roomMap.put(r.getId(), r);
            var query = new LambdaQueryWrapper<IotDevice>().eq(IotDevice::getFamilyId, v.familyId()).eq(IotDevice::getEnabled, 1);
            if (!v.owner()) query.eq(IotDevice::getVisibility, DictConst.VIS_FAMILY);
            var all = devices.selectList(query.orderByAsc(IotDevice::getId));
            var byEntity = new HashMap<String,IotDevice>();
            for (var d : all) {
                if (!IotState.safe(d)) continue;
                if (manage) visible.add(d.getId());
                Anchor a = readAnchor(d);
                var room = a == null ? null : roomMap.get(a.roomId);
                boolean valid = fits(a, room, d, shapes);
                if (manage) {
                    var option = new LinkedHashMap<String,Object>();
                    option.put("id", d.getId());
                    option.put("name", d.getName());
                    option.put("entityId", d.getEntityId());
                    option.put("domain", d.getDomain());
                    option.put("state", d.getState());
                    option.put("anchorVersion", ItemLocations.version(d.getAnchorVersion()));
                    if (a != null) {
                        option.put("houseId", a.houseId);
                        option.put("roomId", a.roomId);
                        option.put("review", a.houseId == houseId && !valid);
                    }
                    choices.add(option);
                }
                if (!valid || !sameRoom(room, h, floor)) continue;
                visible.add(d.getId());
                var row = ha.view(d);
                row.put("roomId", a.roomId);
                row.put("room", room.getName());
                row.put("x", a.x);
                row.put("y", a.y);
                row.put("height", a.height);
                row.put("available", online && IotState.available(d.getState()));
                rows.add(row);
                byEntity.put(d.getEntityId(), d);
                versions.put(d.getId(), ItemLocations.version(d.getAnchorVersion()));
            }
            if (v.owner() && control) for (var d : all) if ("scene".equals(d.getDomain())) {
                var ids = members(d, byEntity);
                if (!ids.isEmpty()) {
                    visible.add(d.getId());
                    var anchors = new LinkedHashMap<String,Long>();
                    ids.forEach(key -> anchors.put(key.toString(), versions.get(key)));
                    sceneRows.add(Map.of("id", d.getId(), "name", d.getName(), "ids", ids, "anchorVersions", anchors));
                }
            }
        }
        String stamp = Integer.toUnsignedString(Objects.hash(h.getPlanVersion(), link, rows, sceneRows, manage, control,
                choices), 36);
        Map<String,Object> out = new LinkedHashMap<>();
        out.put("stamp", stamp);
        out.put("link", link);
        out.put("planVersion", ItemLocations.version(h.getPlanVersion()));
        out.put("manage", manage);
        out.put("control", control);
        out.put("devices", rows);
        out.put("scenes", sceneRows);
        if (manage) out.put("choices", choices);
        return new Snapshot(out, visible, stamp);
    }

    private List<Long> members(IotDevice scene, Map<String,IotDevice> all) {
        List<Long> ids = new ArrayList<>();
        var list = IotState.attrs(json, scene).path("members");
        if (!list.isArray() || !IotState.sceneAvailable(scene)) return List.of();
        for (var key : list) {
            var target = all.get(key.asText());
            if (target == null || !IotState.safe(target) || !Integer.valueOf(1).equals(target.getEnabled())
                    || ids.contains(target.getId()) || !Set.of("light", "climate", "cover", "media_player", "fan").contains(target.getDomain())
                    || !IotState.available(target.getState())) return List.of();
            ids.add(target.getId());
        }
        return ids;
    }

    private IotDevice target(ViewerScope v, long id, IotPlanCommandDTO dto) {
        requireControl();
        House h = own(v, dto.houseId(), false);
        ItemLocations.requireVersion(dto.expectedPlanVersion(), h.getPlanVersion());
        var device = ha.requireDevice(v, id, null);
        if (!Integer.valueOf(1).equals(device.getEnabled()) || !IotState.safe(device)) throw missing();
        ItemLocations.requireVersion(dto.anchorVersion(), device.getAnchorVersion());
        Room r = rooms.selectById(dto.roomId());
        if (!sameRoom(r, h, dto.floor()) || !fits(readAnchor(device), r, device, new HashMap<>())) throw stale();
        return device;
    }

    public Map<String,Object> command(ViewerScope v, long id, IotPlanCommandDTO dto) {
        var source = ha.requireReady(v.familyId());
        var d = target(v, id, dto);
        if (!IotState.available(d.getState()) || !Set.of("live","poll").contains(feed.follow(source))) {
            throw new BizException(ResultCode.CONFLICT, "设备暂不可用，请核对连接");
        }
        IotState.validate(d, dto.service(), dto.data(), IotState.attrs(json, d), true);
        claim(Set.of(id));
        try {
            var result = ha.invoke(v, source, d, dto.service(), dto.data());
            target(v, id, dto);
            return result;
        } finally { release(Set.of(id)); }
    }

    public Map<String,Object> verify(ViewerScope v, long id, IotPlanCommandDTO dto) {
        var d = target(v, id, dto);
        IotState.validate(d, dto.service(), dto.data(), IotState.attrs(json, d), true);
        boolean read = ha.refresh(ha.requireReady(v.familyId()), d);
        var fresh = target(v, id, dto);
        var result = ha.view(fresh);
        result.put("observed", read);
        result.put("confirmed", read && IotState.matches(dto.service(), dto.data(), fresh.getState(), IotState.attrs(json, fresh)));
        return result;
    }

    public Map<String,Object> scene(ViewerScope v, long id, long houseId, int floor, List<Long> expected, long version,
                                    Map<Long,Long> anchorVersions) {
        requireControl();
        if (!v.owner() || expected == null || expected.isEmpty() || expected.size() > 32) throw missing();
        var group = new HashSet<>(expected);
        if (group.size() != expected.size() || !group.equals(anchorVersions.keySet()) || !group.add(id)) throw stale();
        var cfg = ha.requireReady(v.familyId());
        var scene = ha.requireDevice(v, id, null);
        if (!"scene".equals(scene.getDomain()) || !Integer.valueOf(1).equals(scene.getEnabled())) throw missing();
        if (!ha.refresh(cfg, scene)) throw stale();
        var verified = collect(v, houseId, floor, false, true);
        if (!Set.of("live","poll").contains(verified.body.get("link"))
                || !Objects.equals(verified.body.get("planVersion"), version)
                || !verified.visible.contains(id)) throw stale();
        var current = ha.requireDevice(v, id, null);
        var devicesByEntity = new HashMap<String,IotDevice>();
        for (var d : devices.selectByIds(expected)) {
            if (!v.familyId().equals(d.getFamilyId()) || !verified.visible.contains(d.getId())) throw missing();
            ItemLocations.requireVersion(anchorVersions.get(d.getId()), d.getAnchorVersion());
            devicesByEntity.put(d.getEntityId(), d);
        }
        if (!members(current, devicesByEntity).equals(expected)) throw stale();
        claim(group);
        try {
            ha.invoke(v, cfg, current, "turn_on", Map.of());
            // HA 场景没有目标状态契约，调用成功不代表每个实体都达到目标。
            return Map.of("invoked", true, "ids", expected);
        } finally { release(group); }
    }
}
