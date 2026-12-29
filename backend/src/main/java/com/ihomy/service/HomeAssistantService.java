package com.ihomy.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.ihomy.common.BizException;
import com.ihomy.common.DictConst;
import com.ihomy.common.HttpUrlUtil;
import com.ihomy.common.NetErrorText;
import com.ihomy.common.ResultCode;
import com.ihomy.common.ThirdPartyHttp;
import com.ihomy.dto.IotConfigDTO;
import com.ihomy.dto.IotControlDTO;
import com.ihomy.dto.IotDeviceDTO;
import com.ihomy.entity.IotConfig;
import com.ihomy.entity.IotData;
import com.ihomy.entity.IotDevice;
import com.ihomy.mapper.IotConfigMapper;
import com.ihomy.mapper.IotDataMapper;
import com.ihomy.mapper.IotDeviceMapper;
import com.ihomy.service.access.ViewerScope;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 智能家居中控(Home Assistant 接入):
 * ihomy 只做「数据沉淀 + 家人控制入口」,协议与设备接入全归 HA——
 * 读实体状态走 GET /api/states(后端每分钟轮询),控制走 POST /api/services/{domain}/{service}。
 *
 * 每家庭一条接入配置({@link IotConfig},站点地址 + 长期访问令牌 ENC 加密);
 * 设备与历史是从 HA 同步来的派生数据,按 family_id 隔离,移除接入时一并清掉。
 * 采样节流:状态一变就记一条,不变时读数类设备最短 10 分钟记一条心跳,执行类设备只记变更。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class HomeAssistantService {

    /** 关心的实体域(其余如 automation/script/person 一概不入库) */
    private static final Set<String> TRACKED = Set.of(
            "sensor", "binary_sensor", "switch", "light", "climate", "cover", "fan",
            "lock", "humidifier", "number", "input_boolean", "input_number", "media_player", "scene");

    /** 可在中控页直接控制的域 */
    private static final Set<String> CONTROLLABLE = Set.of(
            "switch", "light", "fan", "cover", "lock", "humidifier", "climate",
            "number", "input_boolean", "input_number", "media_player");

    /** 读数类设备:状态没变也按心跳补一条历史曲线;执行类(开关灯)只记真实变更 */
    private static final Set<String> HEARTBEAT = Set.of("sensor", "binary_sensor", "climate", "number", "input_number");

    private static final Duration SAMPLE_INTERVAL = Duration.ofMinutes(10);
    private static final int TIMEOUT_MS = 8000;
    private static final int TEST_TIMEOUT_MS = 6000;
    private static final int HISTORY_HOURS_MAX = 24 * 30;
    private static final int HISTORY_LIMIT = 2000;
    private static final int MAX_NAME = 100;
    private static final int MAX_STATE = 255;

    private static final Pattern ENTITY_ID = Pattern.compile("^[a-z0-9_]+\\.[A-Za-z0-9_]+$");

    private final IotConfigMapper configMapper;
    private final IotDeviceMapper deviceMapper;
    private final IotDataMapper dataMapper;
    private final ParameterService parameterService;
    private final ObjectMapper json;
    private final IotPlanUpdates updates;
    private final org.springframework.context.ApplicationEventPublisher events;
    record SourceChanged(long familyId) {}

    // ==================== 配置 ====================

    /** 配置视图:令牌只回是否已设置,不回明文/密文 */
    public Map<String, Object> configView(Long familyId) {
        IotConfig row = find(familyId);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("configured", row != null);
        m.put("baseUrl", row == null ? null : row.getBaseUrl());
        m.put("hasToken", row != null && notBlank(row.getToken()));
        m.put("enabled", row == null || row.getEnabled() == null || row.getEnabled() == 1);
        m.put("lastSyncAt", row == null ? null : row.getLastSyncAt());
        m.put("lastError", row == null ? null : row.getLastError());
        m.put("deviceCount", familyId == null ? 0
                : deviceMapper.selectCount(new LambdaQueryWrapper<IotDevice>().eq(IotDevice::getFamilyId, familyId)));
        return m;
    }

    @Transactional
    public Map<String, Object> saveConfig(Long familyId, Long userId, IotConfigDTO dto) {
        if (familyId == null) throw new BizException(ResultCode.BAD_REQUEST, "请先加入一个家庭");
        String baseUrl = HttpUrlUtil.normalize(dto.getBaseUrl(), "请填写 Home Assistant 地址");
        IotConfig row = find(familyId);
        boolean isNew = row == null;
        if (isNew) {
            row = new IotConfig();
            row.setFamilyId(familyId);
            row.setCreatedBy(userId);
        }
        boolean changedSite = !isNew && !Objects.equals(baseUrl, row.getBaseUrl());
        if (changedSite && !notBlank(dto.getToken())) {
            throw new BizException(ResultCode.BAD_REQUEST, "更换站点时请重新填写令牌");
        }
        String token = row.getToken();
        if (notBlank(dto.getToken())) token = parameterService.encrypt(dto.getToken().trim());
        if (!notBlank(token)) throw new BizException(ResultCode.BAD_REQUEST, "请填写长期访问令牌");
        int enabled;
        if (dto.getEnabled() != null) {
            enabled = dto.getEnabled() ? 1 : 0;
        } else if (isNew) {
            enabled = 1;
        } else {
            enabled = row.getEnabled() == null ? 1 : row.getEnabled();
        }

        if (isNew) {
            row.setBaseUrl(baseUrl);
            row.setToken(token);
            row.setEnabled(enabled);
            configMapper.insert(row);
        } else {
            configMapper.update(null, new LambdaUpdateWrapper<IotConfig>()
                    .eq(IotConfig::getId, row.getId())
                    .set(IotConfig::getBaseUrl, baseUrl)
                    .set(IotConfig::getToken, token)
                    .set(IotConfig::getEnabled, enabled));
        }
        if (changedSite) {
            deviceMapper.update(null, new LambdaUpdateWrapper<IotDevice>().eq(IotDevice::getFamilyId, familyId)
                    .set(IotDevice::getPlanAnchor, null).setIncrBy(IotDevice::getAnchorVersion, 1)
                    .set(IotDevice::getState, "unavailable").set(IotDevice::getStateMicros, null)
                    .set(IotDevice::getStateAttrs, null));
            configMapper.update(null, new LambdaUpdateWrapper<IotConfig>().eq(IotConfig::getId, row.getId())
                    .set(IotConfig::getLastSyncAt, null));
        }
        events.publishEvent(new SourceChanged(familyId));
        return configView(familyId);
    }

    /** 移除接入:配置 + 同步来的设备与历史一并清掉(数据源仍是 HA,重新接入会再同步回来) */
    @Transactional
    public void removeConfig(Long familyId) {
        if (familyId == null) return;
        IotConfig row = find(familyId);
        if (row == null) throw new BizException(ResultCode.NOT_FOUND, "尚未接入智能家居");
        List<Long> ids = deviceMapper.selectList(new LambdaQueryWrapper<IotDevice>()
                        .eq(IotDevice::getFamilyId, familyId).select(IotDevice::getId))
                .stream().map(IotDevice::getId).toList();
        if (!ids.isEmpty()) {
            dataMapper.delete(new LambdaQueryWrapper<IotData>().in(IotData::getDeviceId, ids));
        }
        deviceMapper.delete(new LambdaQueryWrapper<IotDevice>().eq(IotDevice::getFamilyId, familyId));
        configMapper.deleteById(row.getId());
        events.publishEvent(new SourceChanged(familyId));
    }

    /** 连通测试:未填的项沿用已保存配置(先测再存) */
    public Map<String, Object> test(Long familyId, IotConfigDTO dto) {
        IotConfig row = find(familyId);
        String url = notBlank(dto.getBaseUrl()) ? dto.getBaseUrl()
                : (row == null ? null : row.getBaseUrl());
        String token = notBlank(dto.getToken()) ? dto.getToken().trim()
                : (row == null ? null : parameterService.decrypt(row.getToken()));
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("ok", false);
        if (!notBlank(url) || !notBlank(token)) {
            m.put("message", "请填写地址与令牌");
            return m;
        }
        String base;
        try {
            base = HttpUrlUtil.normalize(url, "地址不正确");
        } catch (BizException e) {
            m.put("message", e.getMessage());
            return m;
        }
        if (!notBlank(dto.getToken()) && (row == null || !Objects.equals(base, row.getBaseUrl()))) {
            m.put("message", "测试其他站点请重新填写令牌");
            return m;
        }
        ThirdPartyHttp.Resp r;
        try {
            r = ThirdPartyHttp.get("homeassistant", base + "/api/", bearer(token), TEST_TIMEOUT_MS);
        } catch (IOException e) {
            log.warn("iot test connection failed, url={}", base, e);
            m.put("message", "Home Assistant " + NetErrorText.of(base, e));
            return m;
        }
        if (!r.ok()) {
            m.put("message", httpMessage(r.status()));
            return m;
        }
        try {
            JsonNode cfg = json.readTree(r.body());
            m.put("ok", true);
            m.put("locationName", text(cfg, "location_name"));
            m.put("version", text(cfg, "version"));
        } catch (Exception e) {
            log.warn("iot test parse failed, url={}", base, e);
            m.put("message", "读取 Home Assistant 返回内容失败,请确认地址指向的是 HA 实例");
        }
        return m;
    }

    // ==================== 设备 ====================

    /** 设备列表:PRIVATE 档只有家长看得到(设备无作者,不按成员细分) */
    public List<Map<String, Object>> devices(ViewerScope viewer) {
        Long familyId = viewer.familyId();
        if (viewer.guest() || familyId == null) return List.of();
        LambdaQueryWrapper<IotDevice> qw = new LambdaQueryWrapper<IotDevice>()
                .eq(IotDevice::getFamilyId, familyId)
                .orderByAsc(IotDevice::getRoom, IotDevice::getName);
        if (!viewer.owner()) {
            qw.and(w -> w.isNull(IotDevice::getVisibility).or().eq(IotDevice::getVisibility, DictConst.VIS_FAMILY));
        }
        return deviceMapper.selectList(qw.ne(IotDevice::getDomain, "scene")).stream().map(this::view).toList();
    }

    public Map<String, Object> updateDevice(ViewerScope viewer, Long deviceId, IotDeviceDTO dto) {
        IotDevice d = requireDevice(viewer, deviceId, null);
        String name = notBlank(dto.getName()) ? truncate(dto.getName().trim(), MAX_NAME) : d.getName();
        String room = dto.getRoom() == null ? d.getRoom()
                : (dto.getRoom().trim().isEmpty() ? null : truncate(dto.getRoom().trim(), 50));
        int enabled = dto.getEnabled() == null ? (d.getEnabled() == null ? 1 : d.getEnabled())
                : (dto.getEnabled() ? 1 : 0);
        LambdaUpdateWrapper<IotDevice> updater = new LambdaUpdateWrapper<IotDevice>()
                .eq(IotDevice::getId, d.getId())
                .set(IotDevice::getName, name)
                .set(IotDevice::getRoom, room)
                .set(IotDevice::getEnabled, enabled);
        // 房间别名和设备的显示名各自维护。设备改名后保留挂点供复核，旧页面不能再发控制。
        boolean renamed = !Objects.equals(name, d.getName());
        if (renamed) updater.setIncrBy(IotDevice::getAnchorVersion, 1);
        if (dto.getVisibility() != null && !dto.getVisibility().isBlank()) {
            // 设备不跨家庭,也不按成员区分可见对象:只允许「仅家长」与「家庭成员」两档
            if (!viewer.owner()) throw new BizException(ResultCode.FORBIDDEN, "只有家长可以调整设备可见范围");
            updater.set(IotDevice::getVisibility, deviceVisibility(dto.getVisibility()));
        }
        deviceMapper.update(null, updater);
        updates.signal(d.getFamilyId(), d.getId());
        if (renamed) d.setAnchorVersion(ItemLocations.version(d.getAnchorVersion()) + 1);
        d.setName(name);
        d.setRoom(room);
        d.setEnabled(enabled);
        if (dto.getVisibility() != null && !dto.getVisibility().isBlank()) {
            d.setVisibility(deviceVisibility(dto.getVisibility()));
        }
        return view(d);
    }

    /** 智能设备只有两档可见范围:仅家长 / 家庭成员 */
    private String deviceVisibility(String raw) {
        if (DictConst.VIS_PRIVATE.equalsIgnoreCase(raw == null ? "" : raw.trim())) {
            return DictConst.VIS_PRIVATE;
        }
        return DictConst.VIS_FAMILY;
    }

    public List<Map<String, Object>> history(ViewerScope viewer, Long deviceId, Integer hours) {
        requireDevice(viewer, deviceId, null);
        int h = hours == null || hours <= 0 ? 24 : Math.min(hours, HISTORY_HOURS_MAX);
        List<Map<String, Object>> out = new ArrayList<>();
        for (IotData r : dataMapper.selectList(new LambdaQueryWrapper<IotData>()
                .eq(IotData::getDeviceId, deviceId)
                .ge(IotData::getCreatedAt, LocalDateTime.now().minusHours(h))
                .orderByAsc(IotData::getCreatedAt)
                .last("limit " + HISTORY_LIMIT))) {
            Map<String, Object> p = new LinkedHashMap<>();
            p.put("t", r.getCreatedAt().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli());
            p.put("v", r.getValue());
            out.add(p);
        }
        return out;
    }

    // ==================== 控制 ====================

    public Map<String, Object> control(ViewerScope viewer, IotControlDTO dto) {
        Long familyId = viewer.familyId();
        IotConfig cfg = requireReady(familyId);
        String entityId = dto.getEntityId() == null ? "" : dto.getEntityId().trim();
        if (!ENTITY_ID.matcher(entityId).matches()) {
            throw new BizException(ResultCode.BAD_REQUEST, "设备标识不正确");
        }
        String domain = entityId.substring(0, entityId.indexOf('.'));
        if (!CONTROLLABLE.contains(domain)) {
            throw new BizException(ResultCode.BAD_REQUEST, "该设备不支持在这里控制");
        }
        String service = dto.getService() == null ? "" : dto.getService().trim();
        IotDevice device = requireDevice(viewer, null, entityId);
        IotState.validate(device, service, dto.getData(), IotState.attrs(json, device), false);
        return invoke(viewer, cfg, device, service, dto.getData());
    }

    Map<String, Object> invoke(ViewerScope viewer, IotConfig cfg, IotDevice device, String service, Map<String,Object> data) {
        String entityId = device.getEntityId();
        String domain = device.getDomain();
        if (!ENTITY_ID.matcher(entityId).matches() || !entityId.startsWith(domain + ".")
                || !viewer.familyId().equals(cfg.getFamilyId()) || !viewer.familyId().equals(device.getFamilyId())
                || Integer.valueOf(0).equals(device.getEnabled())) throw new BizException(ResultCode.NOT_FOUND);

        // 配置、可见范围或挂点在核对期间发生过改变时，旧动作不能发往新站点或新位置。
        IotDevice current = requireDevice(viewer, device.getId(), entityId);
        if (!sameSource(cfg) || !Integer.valueOf(1).equals(current.getEnabled())
                || !Objects.equals(current.getAnchorVersion(), device.getAnchorVersion())) {
            throw new BizException(ResultCode.CONFLICT, "接入或设备位置已经变化，请重新核对");
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("entity_id", entityId);
        if (data != null) body.putAll(data);
        String url = cfg.getBaseUrl() + "/api/services/" + domain + "/" + service;
        ThirdPartyHttp.Resp r;
        try {
            r = ThirdPartyHttp.request("homeassistant", "POST", url, headers(token(cfg)),
                    json.writeValueAsBytes(body), TIMEOUT_MS);
        } catch (IOException e) {
            log.error("iot control failed, entityId={}, service={}", entityId, service, e);
            throw new BizException(ResultCode.INTERNAL_ERROR, "控制失败,连不上 Home Assistant");
        }
        if (!r.ok()) {
            throw new BizException(ResultCode.INTERNAL_ERROR, "控制失败:" + httpMessage(r.status()));
        }
        if (!sameSource(cfg)) throw new BizException(ResultCode.CONFLICT, "智能家居接入已变化，请刷新后核对");
        boolean observed = false;
        try {
            JsonNode arr = json.readTree(r.body());
            if (arr != null && arr.isArray()) for (JsonNode st : arr) {
                if (entityId.equals(text(st, "entity_id"))) {
                    observed = accept(device, st);
                    break;
                }
            }
        } catch (RuntimeException e) {
            log.warn("iot action response unreadable, id={}", device.getId(), e);
        }
        // HA 返回的是执行期间更新的实体。缺少目标时单读该实体，绝不重复发送命令。
        if (!observed && !"scene".equals(domain)) observed = refresh(cfg, device);
        IotDevice fresh = requireDevice(viewer, device.getId(), entityId);
        var result = view(fresh);
        result.put("observed", observed);
        result.put("confirmed", observed && IotState.matches(service, data, fresh.getState(), IotState.attrs(json, fresh)));
        return result;
    }

    boolean refresh(IotConfig cfg, IotDevice d) {
        if (!ENTITY_ID.matcher(d.getEntityId()).matches()) return false;
        try {
            var result = ThirdPartyHttp.get("homeassistant", cfg.getBaseUrl() + "/api/states/" + d.getEntityId(),
                    headers(token(cfg)), 3500);
            if (!sameSource(cfg)) return false;
            if (result.ok()) return accept(d, json.readTree(result.body()));
            if (result.status() == 404) missing(d);
        } catch (IOException | RuntimeException e) {
            log.warn("iot reading state failed, id={}", d.getId(), e);
        }
        return false;
    }

    private boolean accept(IotDevice d, JsonNode state) {
        if (state == null || !d.getEntityId().equals(text(state, "entity_id")) || !state.hasNonNull("state")) return false;
        if (older(d, IotState.micros(state))) return false;
        applyOne(d, state);
        return true;
    }

    private static boolean older(IotDevice d, Long time) {
        return d.getStateMicros() != null && (time == null || time < d.getStateMicros());
    }

    private void missing(IotDevice d) {
        missing(d, null, false);
    }

    private void missing(IotDevice d, Long removedAt, boolean removed) {
        if (removedAt != null && older(d, removedAt)) return;
        // WS 明确删除实体后，即便后续新设备重用同一 entity_id，也必须重新确认原挂点。
        // 网络中断、设备短暂 unavailable 或轮询缺项只暂停控制。
        boolean review = removed && d.getPlanAnchor() != null;
        if (!review && removedAt == null && "unavailable".equals(d.getState())) return;
        var update = new LambdaUpdateWrapper<IotDevice>().eq(IotDevice::getId, d.getId())
                .eq(IotDevice::getFamilyId, d.getFamilyId())
                .eq(d.getStateMicros() != null, IotDevice::getStateMicros, d.getStateMicros())
                .isNull(d.getStateMicros() == null, IotDevice::getStateMicros)
                .eq(d.getAnchorVersion() != null, IotDevice::getAnchorVersion, d.getAnchorVersion())
                .set(removedAt != null, IotDevice::getStateMicros, removedAt)
                .set(IotDevice::getState, "unavailable").set(IotDevice::getStateAttrs, null);
        if (review) update.setIncrBy(IotDevice::getAnchorVersion, 1);
        if (deviceMapper.update(null, update) == 1) updates.signal(d.getFamilyId(), d.getId());
    }

    void event(IotConfig cfg, String entityId, JsonNode st, Long eventMicros, java.util.function.BooleanSupplier active) {
        if (entityId == null || !ENTITY_ID.matcher(entityId).matches()) return;
        String domain = entityId.substring(0, entityId.indexOf('.'));
        if (!TRACKED.contains(domain)) return;
        IotDevice d = deviceMapper.selectOne(new LambdaQueryWrapper<IotDevice>()
                .eq(IotDevice::getFamilyId, cfg.getFamilyId()).eq(IotDevice::getEntityId, entityId));
        if (d == null || !active.getAsBoolean()) return; // 新实体从下一次完整快照建档
        if (st == null || st.isNull()) missing(d, eventMicros, true);
        else accept(d, st);
    }

    // ==================== 同步(由 IotSyncService 定时调) ====================

    /** 拉一次 HA 全量实体状态并入库;失败只写 last_error,不抛给调度器 */
    public void sync(IotConfig cfg) {
        String url = cfg.getBaseUrl() + "/api/states";
        ThirdPartyHttp.Resp r;
        try {
            r = ThirdPartyHttp.get("homeassistant", url, headers(token(cfg)), TIMEOUT_MS);
        } catch (IOException e) {
            markSync(cfg, null, "Home Assistant " + NetErrorText.of(cfg.getBaseUrl(), e));
            return;
        }
        if (!r.ok()) {
            markSync(cfg, null, httpMessage(r.status()));
            return;
        }
        try {
            JsonNode arr = json.readTree(r.body());
            if (!arr.isArray()) throw new IllegalStateException("states is not an array");
            int n = applyStates(cfg, arr);
            markSync(cfg, LocalDateTime.now(), null);
            log.debug("iot sync done, familyId={}, devices={}", cfg.getFamilyId(), n);
        } catch (Exception e) {
            log.warn("iot sync failed, familyId={}", cfg.getFamilyId(), e);
            markSync(cfg, null, "读取设备状态失败,请确认地址指向的是 Home Assistant");
        }
    }

    private boolean sameSource(IotConfig cfg) {
        IotConfig current = find(cfg.getFamilyId());
        return current != null && Objects.equals(current.getId(), cfg.getId())
                && Objects.equals(current.getToken(), cfg.getToken()) && Objects.equals(current.getBaseUrl(), cfg.getBaseUrl())
                && !Integer.valueOf(0).equals(current.getEnabled());
    }

    /** 全量实体 → 设备行:新增/回写变更,按采样规则写历史。返回本次有变动的设备数。 */
    int applyStates(IotConfig cfg, JsonNode arr) {
        if (arr == null || !arr.isArray()) throw new IllegalArgumentException("Invalid states");
        if (!sameSource(cfg)) return 0;
        Map<String, IotDevice> byEntity = new LinkedHashMap<>();
        for (IotDevice d : deviceMapper.selectList(new LambdaQueryWrapper<IotDevice>()
                .eq(IotDevice::getFamilyId, cfg.getFamilyId()))) {
            byEntity.put(d.getEntityId(), d);
        }
        LocalDateTime now = LocalDateTime.now();
        int touched = 0;
        var seen = new java.util.HashSet<String>();
        for (JsonNode st : arr) {
            String entityId = text(st, "entity_id");
            if (entityId == null || entityId.length() > 100 || !ENTITY_ID.matcher(entityId).matches()) continue;
            String domain = entityId.substring(0, entityId.indexOf('.')).toLowerCase(Locale.ROOT);
            if (!TRACKED.contains(domain) || !seen.add(entityId)) continue;
            IotDevice d = byEntity.remove(entityId);
            if (d == null) {
                d = insertDevice(cfg, st, entityId, domain, now);
                updates.signal(d.getFamilyId(), d.getId());
                touched++;
                continue;
            }
            if (applyOne(d, st)) touched++;
        }
        for (var missing : byEntity.values()) missing(missing);
        return touched;
    }

    /** 回写单个实体;返回是否发生了变更(新增历史也计入)。
     *  显示名只在首次建行时取自 HA,之后归家长改(否则每次同步会把改好的名字盖掉)。 */
    private boolean applyOne(IotDevice d, JsonNode st) {
        return applyOne(d, st, 2);
    }

    private boolean applyOne(IotDevice d, JsonNode st, int retries) {
        LocalDateTime now = LocalDateTime.now();
        String state = truncate(text(st, "state"), MAX_STATE);
        String unit = truncate(text(st.path("attributes"), "unit_of_measurement"), 20);
        String deviceClass = truncate(text(st.path("attributes"), "device_class"), 40);
        LocalDateTime seen = lastUpdated(st);
        Long micros = IotState.micros(st);
        if (older(d, micros)) return false;
        String attrs = IotState.attributes(json, st, d.getDomain());

        boolean stateChanged = !Objects.equals(state, d.getState());
        boolean metaChanged = !Objects.equals(attrs, d.getStateAttrs()) || !Objects.equals(unit, d.getUnit())
                || !Objects.equals(deviceClass, d.getDeviceClass());
        boolean seenChanged = !Objects.equals(micros, d.getStateMicros());
        boolean due = d.getLastSampleAt() == null
                || Duration.between(d.getLastSampleAt(), now).compareTo(SAMPLE_INTERVAL) >= 0;
        boolean sample = stateChanged || (HEARTBEAT.contains(d.getDomain()) && due);
        if (!stateChanged && !metaChanged && !seenChanged && !sample) return false;

        d.setState(state);
        d.setUnit(unit);
        d.setDeviceClass(deviceClass);
        if (seen != null) d.setLastSeenAt(seen);
        if (sample) d.setLastSampleAt(now);
        // UPDATE 只 SET 业务字段,保住 updated_at 的 ON UPDATE CURRENT_TIMESTAMP(见踩坑速查 §2.2)
        var update = new LambdaUpdateWrapper<IotDevice>()
                .eq(IotDevice::getId, d.getId()).eq(IotDevice::getFamilyId, d.getFamilyId())
                .eq(d.getStateMicros() != null, IotDevice::getStateMicros, d.getStateMicros())
                .isNull(d.getStateMicros() == null, IotDevice::getStateMicros)
                .eq(d.getAnchorVersion() != null, IotDevice::getAnchorVersion, d.getAnchorVersion())
                .set(IotDevice::getStateMicros, micros).set(IotDevice::getStateAttrs, attrs)
                .set(IotDevice::getState, d.getState())
                .set(IotDevice::getUnit, d.getUnit())
                .set(IotDevice::getDeviceClass, d.getDeviceClass())
                .set(IotDevice::getLastSeenAt, d.getLastSeenAt())
                .set(IotDevice::getLastSampleAt, d.getLastSampleAt());
        if (deviceMapper.update(null, update) != 1) {
            // 定时快照、命令回读与事件可能并发。只允许严格更新的事件重试。
            var current = deviceMapper.selectById(d.getId());
            if (retries > 0 && current != null && micros != null && Objects.equals(d.getAnchorVersion(), current.getAnchorVersion())
                    && (current.getStateMicros() == null || micros > current.getStateMicros()))
                return applyOne(current, st, retries - 1);
            return false;
        }
        d.setStateAttrs(attrs);
        d.setStateMicros(micros);
        if (stateChanged || metaChanged || seenChanged) updates.signal(d.getFamilyId(), d.getId());
        if (sample) insertSample(d);
        return true;
    }

    private IotDevice insertDevice(IotConfig cfg, JsonNode st, String entityId, String domain, LocalDateTime now) {
        IotDevice d = new IotDevice();
        d.setFamilyId(cfg.getFamilyId());
        d.setEntityId(entityId);
        d.setDomain(domain);
        d.setName(truncate(friendlyName(st, entityId), MAX_NAME));
        d.setUnit(truncate(text(st.path("attributes"), "unit_of_measurement"), 20));
        d.setDeviceClass(truncate(text(st.path("attributes"), "device_class"), 40));
        d.setState(truncate(text(st, "state"), MAX_STATE));
        d.setEnabled(1);
        d.setLastSeenAt(lastUpdated(st));
        d.setStateMicros(IotState.micros(st));
        d.setStateAttrs(IotState.attributes(json, st, domain));
        d.setLastSampleAt(now);
        deviceMapper.insert(d);
        insertSample(d);
        return d;
    }

    private void insertSample(IotDevice d) {
        IotData row = new IotData();
        row.setDeviceId(d.getId());
        row.setValue(d.getState() == null ? "" : d.getState());
        dataMapper.insert(row);
    }

    private void markSync(IotConfig cfg, LocalDateTime at, String error) {
        configMapper.update(null, new LambdaUpdateWrapper<IotConfig>()
                .eq(IotConfig::getId, cfg.getId())
                .eq(IotConfig::getBaseUrl, cfg.getBaseUrl())
                .eq(IotConfig::getToken, cfg.getToken())
                .set(IotConfig::getLastSyncAt, at)
                .set(IotConfig::getLastError, error));
    }

    // ==================== 内部 ====================

    Map<String, Object> view(IotDevice d) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", d.getId());
        m.put("entityId", d.getEntityId());
        m.put("name", d.getName());
        m.put("domain", d.getDomain());
        m.put("deviceClass", d.getDeviceClass());
        m.put("unit", d.getUnit());
        m.put("room", d.getRoom());
        m.put("state", d.getState());
        m.put("enabled", d.getEnabled() == null || d.getEnabled() == 1);
        m.put("visibility", d.getVisibility() == null ? DictConst.VIS_FAMILY : d.getVisibility());
        m.put("controllable", CONTROLLABLE.contains(d.getDomain()));
        m.put("canPlace", IotState.safe(d));
        m.put("lastSeenAt", d.getLastSeenAt());
        m.put("attributes", "scene".equals(d.getDomain()) ? Map.of() : IotState.attrs(json, d));
        m.put("stateMicros", d.getStateMicros());
        m.put("anchorVersion", ItemLocations.version(d.getAnchorVersion()));
        return m;
    }

    IotConfig find(Long familyId) {
        if (familyId == null) return null;
        return configMapper.selectOne(new LambdaQueryWrapper<IotConfig>()
                .eq(IotConfig::getFamilyId, familyId).last("limit 1"));
    }

    IotConfig requireReady(Long familyId) {
        IotConfig row = find(familyId);
        if (row == null) throw new BizException(ResultCode.BAD_REQUEST, "还没接入智能家居");
        if (row.getEnabled() != null && row.getEnabled() == 0) {
            throw new BizException(ResultCode.BAD_REQUEST, "智能家居接入已停用");
        }
        return row;
    }

    IotDevice requireDevice(ViewerScope viewer, Long deviceId, String entityId) {
        Long familyId = viewer.familyId();
        if (viewer.guest() || familyId == null) throw new BizException(ResultCode.NOT_FOUND, "设备不存在");
        LambdaQueryWrapper<IotDevice> qw = new LambdaQueryWrapper<IotDevice>()
                .eq(IotDevice::getFamilyId, familyId);
        if (!viewer.owner()) {
            qw.and(w -> w.isNull(IotDevice::getVisibility).or().eq(IotDevice::getVisibility, DictConst.VIS_FAMILY));
        }
        // 场景不进入普通中控，其历史与管理入口同样只允许家长访问。
        if (!viewer.owner()) qw.ne(IotDevice::getDomain, "scene");
        if (deviceId != null) qw.eq(IotDevice::getId, deviceId);
        if (entityId != null) qw.eq(IotDevice::getEntityId, entityId);
        IotDevice d = deviceMapper.selectOne(qw.last("limit 1"));
        if (d == null) throw new BizException(ResultCode.NOT_FOUND, "设备不存在");
        return d;
    }

    String token(IotConfig cfg) {
        return parameterService.decrypt(cfg.getToken());
    }

    private static Map<String, String> headers(String token) {
        if (!notBlank(token)) return Map.of();
        return Map.of("Authorization", "Bearer " + token, "Content-Type", "application/json");
    }

    private static Map<String, String> bearer(String token) {
        return notBlank(token) ? Map.of("Authorization", "Bearer " + token) : Map.of();
    }

    private static String friendlyName(JsonNode st, String entityId) {
        String name = text(st.path("attributes"), "friendly_name");
        if (notBlank(name)) return name;
        return entityId.substring(entityId.indexOf('.') + 1).replace('_', ' ').trim();
    }

    /** 取实体最近更新时间:优先 last_updated,缺失退 last_changed */
    private static LocalDateTime lastUpdated(JsonNode st) {
        String s = text(st, "last_updated");
        if (!notBlank(s)) s = text(st, "last_changed");
        if (!notBlank(s)) return null;
        try {
            // 先按带时区格式解析(HA 新旧版本格式不同):成功则换算成本机时区
            return LocalDateTime.ofInstant(OffsetDateTime.parse(s).toInstant(), ZoneId.systemDefault());
        } catch (Exception e) {
            try {
                // 退回无时区格式;两层都失败才返回 null(去掉任一层都会静默丢 lastSeenAt)
                return LocalDateTime.parse(s);
            } catch (Exception e2) {
                return null;
            }
        }
    }

    private static String text(JsonNode node, String field) {
        JsonNode v = node == null ? null : node.get(field);
        return v == null || v.isNull() ? null : v.asText(null);
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }

    private static String truncate(String s, int max) {
        if (s == null) return null;
        String v = s.trim();
        return v.length() <= max ? v : v.substring(0, max);
    }

    private static String httpMessage(int status) {
        if (status == 401 || status == 403) return "令牌无效或已过期(HTTP " + status + "),请重新生成长期访问令牌";
        if (status == 404) return "地址不对(HTTP 404),找不到 Home Assistant";
        if (status >= 500) return "Home Assistant 暂时不可用(HTTP " + status + "),请稍后再试";
        return "请求失败(HTTP " + status + "),请稍后再试";
    }
}
