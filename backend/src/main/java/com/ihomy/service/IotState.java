package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.common.ResultCode;
import com.ihomy.entity.IotDevice;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.*;

/** 仅保存绘图和控制需要的属性。HA 返回的地址、媒体内容、区域和场景成员不能透传。 */
final class IotState {
    private IotState() {}

    static Long micros(JsonNode state) {
        for (String key : List.of("last_updated", "last_changed", "time_fired")) {
            try {
                String value = state.path(key).asText("");
                if (value.isBlank()) continue;
                var at = OffsetDateTime.parse(value).toInstant();
                return Math.addExact(Math.multiplyExact(at.getEpochSecond(), 1_000_000L), at.getNano() / 1000);
            } catch (DateTimeParseException | ArithmeticException ignored) {
                // 不使用接收时间冒充设备时间。
            }
        }
        return null;
    }

    static String attributes(ObjectMapper json, JsonNode state, String domain) {
        var attrs = state.path("attributes");
        var safe = new LinkedHashMap<String,Object>();
        for (String k : List.of("brightness", "color_temp_kelvin", "current_position", "current_temperature",
                "temperature", "min_temp", "max_temp", "target_temp_step", "supported_features", "percentage")) {
            JsonNode v = attrs.path(k);
            if (v.isNumber() && Double.isFinite(v.asDouble()) && Math.abs(v.asDouble()) < 1e9) safe.put(k, v);
        }
        if ("light".equals(domain) && attrs.path("rgb_color").isArray() && attrs.path("rgb_color").size() == 3) {
            List<Integer> rgb = new ArrayList<>();
            for (var v : attrs.path("rgb_color"))
                if (v.isIntegralNumber() && v.asDouble() >= 0 && v.asDouble() <= 255) rgb.add(v.asInt());
            if (rgb.size() == 3) safe.put("rgb_color", rgb);
        }
        for (String k : List.of("hvac_modes", "supported_color_modes")) {
            List<String> options = new ArrayList<>();
            if (attrs.path(k).isArray()) for (var v : attrs.path(k))
                if (options.size() < 32 && v.asText("").matches("[a-z_]{1,30}")) options.add(v.asText());
            if (!options.isEmpty()) safe.put(k, options);
        }
        // 场景成员只供后端核对。未知范围和过大的场景不能快捷执行。
        if ("scene".equals(domain)) {
            JsonNode ids = attrs.path("entity_id");
            if (ids.isArray() && !ids.isEmpty() && ids.size() <= 32) {
                List<String> members = new ArrayList<>();
                for (var v : ids) if (v.asText("").matches("[a-z_]+[.][a-zA-Z0-9_]{1,80}")) members.add(v.asText());
                if (members.size() == ids.size()) safe.put("members", members);
            }
        }
        return json.writeValueAsString(safe);
    }

    static JsonNode attrs(ObjectMapper json, IotDevice device) {
        return device.getStateAttrs() == null ? json.createObjectNode() : json.readTree(device.getStateAttrs());
    }

    static boolean available(String state) {
        return state != null && !state.isBlank() && !Set.of("unavailable", "unknown", "none").contains(state);
    }

    // 场景状态是上次激活时间，首次执行前为 unknown。实体可用性和场景成员仍需分别核对。
    static boolean sceneAvailable(IotDevice scene) {
        return "scene".equals(scene.getDomain())
                && ("unknown".equals(scene.getState()) || available(scene.getState()));
    }

    static boolean safe(IotDevice d) {
        return switch (d.getDomain()) {
            case "cover" -> Set.of("curtain", "blind", "shade", "shutter", "awning").contains(Objects.toString(d.getDeviceClass(), ""));
            case "light", "switch", "fan", "climate", "media_player", "sensor", "binary_sensor", "humidifier" -> true;
            default -> false;
        };
    }

    static boolean supports(String domain, String action) {
        return switch (action) {
            case "turn_on", "turn_off", "toggle" -> Set.of("light", "switch", "fan", "climate", "media_player",
                    "humidifier", "input_boolean").contains(domain);
            case "open_cover", "close_cover", "stop_cover", "set_cover_position" -> "cover".equals(domain);
            case "lock", "unlock" -> "lock".equals(domain);
            case "set_hvac_mode", "set_temperature" -> "climate".equals(domain);
            case "set_humidity" -> "humidifier".equals(domain);
            case "set_value" -> "number".equals(domain) || "input_number".equals(domain);
            case "play", "pause", "media_play", "media_pause", "volume_set", "volume_up", "volume_down" -> "media_player".equals(domain);
            default -> false;
        };
    }

    private static boolean between(Object v, double min, double max, boolean integer) {
        return v instanceof Number n && n.doubleValue() >= min && n.doubleValue() <= max
                && (!integer || Math.rint(n.doubleValue()) == n.doubleValue());
    }

    static void validate(IotDevice d, String action, Map<String,Object> data, JsonNode attrs, boolean plan) {
        if (!supports(d.getDomain(), action) || plan && (!safe(d) || "toggle".equals(action))) throw unsupported();
        if (data == null) data = Map.of();
        boolean ok = switch (action) {
            case "turn_on" -> data.isEmpty() || "light".equals(d.getDomain()) && data.size() == 1
                    && between(data.get("brightness"), 1, 255, true)
                    && (!plan || attrs.has("brightness") || attrs.path("supported_color_modes").size() > 0
                    && !"onoff".equals(attrs.path("supported_color_modes").path(0).asText()));
            case "set_cover_position" -> data.size() == 1 && between(data.get("position"), 0, 100, true)
                    && (attrs.path("supported_features").asInt(0) & 4) != 0;
            case "set_temperature" -> data.size() == 1 && between(data.get("temperature"),
                    attrs.path("min_temp").asDouble(5), attrs.path("max_temp").asDouble(40), false);
            case "set_hvac_mode" -> data.size() == 1 && data.get("hvac_mode") instanceof String mode
                    && contains(attrs.path("hvac_modes"), mode);
            case "set_humidity" -> data.size() == 1 && between(data.get("humidity"), 0, 100, true);
            case "volume_set" -> data.size() == 1 && between(data.get("volume_level"), 0, 1, false);
            case "set_value" -> data.size() == 1 && between(data.get("value"), -1e12, 1e12, false);
            default -> data.isEmpty();
        };
        if (!ok) throw unsupported();
    }

    private static BizException unsupported() {
        return new BizException(ResultCode.BAD_REQUEST, "设备不支持这个操作或参数无效");
    }

    private static boolean contains(JsonNode values, String expected) {
        if (!values.isArray()) return false;
        for (var value : values) if (expected.equals(value.asText())) return true;
        return false;
    }

    static boolean matches(String action, Map<String,Object> data, String state, JsonNode attrs) {
        if (!available(state)) return false;
        return switch (action) {
            case "turn_on" -> Set.of("on", "playing", "paused", "idle", "heat", "cool", "auto", "dry", "heat_cool", "fan_only").contains(state)
                    && (data == null || !data.containsKey("brightness")
                    || same(attrs, "brightness", data.get("brightness")));
            case "turn_off" -> "off".equals(state);
            case "open_cover" -> "open".equals(state) && attrs.path("current_position").asInt(100) == 100;
            case "close_cover" -> "closed".equals(state) && attrs.path("current_position").asInt(0) == 0;
            case "set_cover_position" -> !"opening".equals(state) && !"closing".equals(state)
                    && same(attrs, "current_position", data.get("position"));
            case "set_hvac_mode" -> state.equals(data.get("hvac_mode"));
            case "set_temperature" -> same(attrs, "temperature", data.get("temperature"));
            case "lock" -> "locked".equals(state);
            case "unlock" -> "unlocked".equals(state);
            case "media_play", "play" -> "playing".equals(state);
            case "media_pause", "pause" -> "paused".equals(state);
            case "stop_cover" -> "closed".equals(state) || "open".equals(state);
            default -> false;
        };
    }

    private static boolean same(JsonNode attrs, String key, Object value) {
        return value instanceof Number n && attrs.path(key).isNumber()
                && Math.abs(attrs.path(key).asDouble() - n.doubleValue()) < .001;
    }
}
