package com.ihomy.garden.service;

import com.ihomy.entity.Family;
import com.ihomy.garden.entity.GardenWorld;
import com.ihomy.garden.mapper.GardenWorldMapper;
import com.ihomy.mapper.FamilyMapper;
import com.ihomy.service.WeatherService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 天气历史落账(玩法稿 §8.2 状态异常的前置数据):每日 23:55 把**当天**的天气写成
 * `garden_world.settings.weather_history` 的一行,保留最近 14 天。
 *
 * <p>为什么要攒:徒长(连续 2 天不见晴)、虫害(连阴雨 ≥2 天)、沤根(雨后又浇)判的是「连续几天」,
 * 而 WeatherService 只给当前天气 + 未来预报,没有过去。零新表:历史存在世界设置的 JSON 里,
 * 与 cycle_start_at / warned_date 同一处;测试夹具可直接写同一个键,不必等真实天气。
 *
 * <p>只记当天、不回溯:上线第一天没有历史,依赖历史的三种状态当天不判——不凭空造天气。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class GardenWeatherHistory {

    /** 保留天数(判据最长用到「前几天」,14 天足够且 JSON 不至于膨胀) */
    private static final int KEEP_DAYS = 14;

    private final GardenWorldMapper worldMapper;
    private final FamilyMapper familyMapper;
    private final WeatherService weatherService;
    private final ObjectMapper objectMapper;

    @Value("${garden.weather-history.enabled:true}")
    private boolean enabled;

    @Scheduled(cron = "0 55 23 * * ?")
    public void daily() {
        if (!enabled) {
            return;
        }
        int rows = run();
        if (rows > 0) {
            log.info("[garden] weather history updated for {} worlds", rows);
        }
    }

    /** 落一轮(可复用于验证):返回成功写入的世界数 */
    public int run() {
        List<GardenWorld> worlds;
        try {
            worlds = worldMapper.selectList(null);
        } catch (Exception e) {
            log.warn("[garden] weather history: 世界列表读取失败");
            return 0;
        }
        int ok = 0;
        for (GardenWorld world : worlds) {
            try {
                if (recordOne(world, LocalDate.now())) {
                    ok++;
                }
            } catch (Exception e) {
                log.warn("[garden] weather history 写入失败 worldId={}", world.getId());
            }
        }
        return ok;
    }

    @SuppressWarnings("unchecked")
    private boolean recordOne(GardenWorld world, LocalDate today) {
        Family f = world.getId() == null ? null : familyMapper.selectById(world.getId());
        if (f == null || f.getWeatherLat() == null || f.getWeatherLng() == null) {
            return false;
        }
        String[] loc = new String[]{f.getWeatherLat().toPlainString(),
                f.getWeatherLng().toPlainString(), f.getWeatherCity()};
        Map<String, Object> weather = weatherService.getWeather(null, loc);
        if (weather == null || weather.get("condition") == null) {
            return false;
        }
        Integer tempMax = null;
        Integer tempMin = null;
        try {
            Map<String, Object> detail = weatherService.getDetail(null, loc);
            List<Map<String, Object>> daily = (List<Map<String, Object>>) detail.get("daily");
            if (daily != null) {
                for (Map<String, Object> d : daily) {
                    if (today.toString().equals(String.valueOf(d.get("fxDate")))) {
                        tempMax = Integer.parseInt(String.valueOf(d.get("tempMax")));
                        tempMin = Integer.parseInt(String.valueOf(d.get("tempMin")));
                        break;
                    }
                }
            }
        } catch (Exception e) {
            log.debug("[garden] weather history 温度缺失 worldId={}", world.getId());
        }
        List<Map<String, Object>> rows = readExisting(world);
        LocalDate floor = today.minusDays(KEEP_DAYS - 1L);
        List<Map<String, Object>> kept = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Object date = row.get("date");
            if (date == null) {
                continue;
            }
            LocalDate d;
            try {
                d = LocalDate.parse(String.valueOf(date));
            } catch (Exception e) {
                continue;
            }
            if (d.isBefore(floor) || d.equals(today)) {
                continue; // 裁掉过期与今天的旧行(今天以本次为准)
            }
            kept.add(row);
        }
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("date", today.toString());
        row.put("condition", String.valueOf(weather.get("condition")));
        row.put("temp_max_c", tempMax);
        row.put("temp_min_c", tempMin);
        kept.add(row);
        kept.sort((a, b) -> String.valueOf(a.get("date")).compareTo(String.valueOf(b.get("date"))));
        try {
            worldMapper.saveWeatherHistory(world.getId(), objectMapper.writeValueAsString(kept));
            return true;
        } catch (Exception e) {
            log.warn("[garden] weather history 序列化失败 worldId={}", world.getId());
            return false;
        }
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> readExisting(GardenWorld world) {
        List<Map<String, Object>> out = new ArrayList<>();
        String settings = world.getSettings();
        if (settings == null || settings.isBlank()) {
            return out;
        }
        try {
            Map<String, Object> map = objectMapper.readValue(settings, Map.class);
            Object raw = map.get("weather_history");
            if (raw instanceof List<?> list) {
                for (Object o : list) {
                    if (o instanceof Map<?, ?> m) {
                        out.add(new LinkedHashMap<>((Map<String, Object>) m));
                    }
                }
            }
        } catch (Exception e) {
            log.debug("[garden] weather history 读旧值失败 worldId={}", world.getId());
        }
        return out;
    }
}
