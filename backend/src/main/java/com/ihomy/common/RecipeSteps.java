package com.ihomy.common;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/** 三端共享的菜谱步骤协议。旧数据只有 content/image_url/video_url，不需要迁移。 */
public final class RecipeSteps {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Set<String> HEAT = Set.of("", "LOW", "MEDIUM", "HIGH", "OFF");
    private static final List<String> MEDIA = List.of("image_url", "video_url", "audio_url");
    private static final String PREFIX = "/files/recipes/";
    private static final Pattern FILE_NAME = Pattern.compile("[0-9]+_[a-f0-9-]+\\.[a-z0-9]+");

    private RecipeSteps() {}

    public static boolean isMediaPath(String path) {
        return path.regionMatches(true, 0, PREFIX, 0, PREFIX.length());
    }

    public static boolean belongsToFamily(String path, Long familyId) {
        if (familyId == null) return false;
        String own = PREFIX + familyId + "/";
        return path.startsWith(own) && FILE_NAME.matcher(path.substring(own.length())).matches();
    }

    /** 家庭备份只跟随步骤本身的媒体字段，不把做法里的任意文字当成磁盘文件名。 */
    public static List<String> familyMedia(String steps, Long familyId) {
        if (familyId == null || steps == null) return List.of();
        JsonNode rows = JSON.readTree(steps);
        if (rows == null || !rows.isArray()) return List.of();
        List<String> paths = new ArrayList<>();
        for (JsonNode row : rows) {
            for (String key : MEDIA) {
                String url = row.path(key).asString("");
                if (belongsToFamily(url, familyId)) paths.add(url);
            }
        }
        return paths;
    }

    public static void validate(String steps, String previous, Integer version, Long familyId) {
        // 旧原生客户端会重建 JSON 丢掉不认识的字段，甚至过滤掉纯语音步骤。
        if (!Integer.valueOf(2).equals(version) && hasGuidance(previous)) {
            throw new BizException(ResultCode.BAD_REQUEST, "这道菜包含新版步骤，请更新应用后再编辑");
        }
        if (steps == null) return;
        for (JsonNode step : parse(steps)) {
            if (!step.isObject()) throw invalid();
            if (step.hasNonNull("content") && !step.get("content").isString()) throw invalid();
            JsonNode heat = step.get("heat");
            if (heat != null && (!heat.isString() || !HEAT.contains(heat.asString()))) throw invalid();
            JsonNode seconds = step.get("timer_seconds");
            if (seconds != null && (!seconds.isIntegralNumber() || !seconds.canConvertToInt()
                    || seconds.asInt() < 0 || seconds.asInt() >= 86400)) throw invalid();
            if (step.has("ingredients")) {
                JsonNode uses = step.get("ingredients");
                if (!uses.isArray()) throw invalid();
                for (JsonNode item : uses) {
                    if (!item.isObject() || !item.path("name").isString() || item.path("name").asString().isBlank()) throw invalid();
                    if (item.hasNonNull("unit") && !item.get("unit").isString()) throw invalid();
                    JsonNode amount = item.get("quantity");
                    if (amount != null && !amount.isNull() && !amount.isString() && !amount.isNumber()) throw invalid();
                }
            }
            for (String key : MEDIA) {
                if (!step.hasNonNull(key)) continue;
                JsonNode value = step.get(key);
                if (!value.isString()) throw invalid();
                String url = value.asString();
                if (url.isEmpty()) continue;
                if ((isMediaPath(url) || key.equals("audio_url")) && !belongsToFamily(url, familyId)) throw invalid();
            }
        }
    }

    private static boolean hasGuidance(String steps) {
        if (steps == null) return false;
        for (JsonNode step : parse(steps)) {
            if (!step.path("audio_url").asString("").isBlank() || !step.path("heat").asString("").isBlank()
                    || step.path("timer_seconds").asInt(0) > 0 || step.path("ingredients").size() > 0) return true;
        }
        return false;
    }

    /** 演示家庭继续展示公开的文字和示例图，不向游客发送家庭录制的文件地址。 */
    public static String guestView(String steps) {
        if (steps == null) return null;
        JsonNode array = parse(steps);
        for (JsonNode step : array) {
            if (step instanceof ObjectNode object) {
                for (String key : MEDIA) {
                    if (isMediaPath(object.path(key).asString(""))) object.remove(key);
                }
            }
        }
        return JSON.writeValueAsString(array);
    }

    private static JsonNode parse(String steps) {
        try {
            JsonNode array = JSON.readTree(steps);
            if (array == null || !array.isArray()) throw invalid();
            return array;
        } catch (JacksonException e) {
            throw invalid();
        }
    }

    private static BizException invalid() {
        return new BizException(ResultCode.BAD_REQUEST, "请检查菜谱步骤的用料、火候、计时和媒体");
    }
}
