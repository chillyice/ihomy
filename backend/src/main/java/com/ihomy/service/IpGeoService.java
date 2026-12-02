package com.ihomy.service;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.ihomy.common.ThirdPartyHttp;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * IP 归属地查询唯一入口:天气(WeatherService)与日月( SunService)共用同一份缓存与熔断状态,
 * 同一访客不再被两处各查一次 ip-api。
 *
 * 免费源 ip-api.com 从国内机房经常连不通(connect timeout)或触发 45 req/min 限流,
 * 因此这里必须保证「失败也要快」:
 * - 定位成功按 IP 缓存 6 小时;
 * - 失败按 IP 记 10 分钟负缓存,同一访客不会每次请求都付满超时;
 * - 一次失败即全局熔断 5 分钟(ihomy:geo:down),新访客也不再逐个踩超时;
 * - 超时压到 2 秒,兜底一律回落服务器默认位置(济南),天气与光影照常可用。
 * 命中正缓存/负缓存/熔断期间不发任何出站请求。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class IpGeoService {

    /** 一次 IP 定位结果(时区用于日月与光影) */
    public record Geo(double lat, double lng, String timezone, String city) {}

    /** 服务器默认位置(济南):免费源不可用时的兜底 */
    public static final Geo DEFAULT = new Geo(36.6512, 117.1201, "Asia/Shanghai", "济南");

    private static final String CACHE_PREFIX = "ihomy:geo:ip:";
    private static final String DOWN_KEY = "ihomy:geo:down";
    private static final Duration CACHE_TTL = Duration.ofHours(6);
    private static final Duration FAILURE_TTL = Duration.ofMinutes(10);
    private static final Duration DOWN_TTL = Duration.ofMinutes(5);
    private static final int TIMEOUT_MS = 2000;

    private final StringRedisTemplate redis;
    private final ObjectMapper mapper = new ObjectMapper();

    /** 按 IP 定位;内网/本机/非法 IP 直接给默认位置(不出站、不查缓存) */
    public Geo lookup(String ip) {
        if (!routable(ip)) return DEFAULT;
        Geo cached = read(CACHE_PREFIX + ip);
        if (cached != null) return cached;
        if (Boolean.TRUE.equals(redis.hasKey(DOWN_KEY))) return DEFAULT;
        Geo geo = queryRemote(ip);
        write(CACHE_PREFIX + ip, geo != null ? geo : DEFAULT, geo != null ? CACHE_TTL : FAILURE_TTL);
        if (geo == null) tripBreaker();
        return geo != null ? geo : DEFAULT;
    }

    /** 只读缓存(不发请求):家庭已设置天气位置时,城市名兜底用 */
    public Geo cached(String ip) {
        return routable(ip) ? read(CACHE_PREFIX + ip) : null;
    }

    /** 出站查询;失败返回 null(缓存与熔断由 lookup 统一处理;包内可见,便于测试模拟不可达) */
    Geo queryRemote(String ip) {
        try {
            String url = "http://ip-api.com/json/" + ip + "?fields=status,lat,lon,city,timezone";
            JsonNode resp = mapper.readTree(ThirdPartyHttp.get("ipapi", url, null, TIMEOUT_MS).body());
            if (resp != null && "success".equals(resp.path("status").asText())
                    && resp.has("lat") && resp.has("lon")) {
                return new Geo(resp.get("lat").asDouble(), resp.get("lon").asDouble(),
                        resp.path("timezone").asText(DEFAULT.timezone()),
                        resp.path("city").asText(DEFAULT.city()));
            }
            log.warn("[IpGeo] ip-api 未返回定位结果,ip={}, status={}", ip,
                    resp == null ? "-" : resp.path("status").asText());
        } catch (Exception e) {
            log.warn("[IpGeo] ip-api 定位失败,{} 分钟内改用默认位置: {}", DOWN_TTL.toMinutes(), e.getMessage());
        }
        return null;
    }

    /** 一次失败即熔断:期间所有新访客都不再出站,避免逐个踩满超时 */
    private void tripBreaker() {
        try {
            redis.opsForValue().set(DOWN_KEY, "1", DOWN_TTL);
        } catch (Exception ignored) {}
    }

    /** 内网、本机与非法 IP 无法做地理定位 */
    private static boolean routable(String ip) {
        if (ip == null || ip.isBlank() || "unknown".equalsIgnoreCase(ip)) return false;
        return !(ip.equals("127.0.0.1") || ip.equals("0:0:0:0:0:0:0:1") || ip.equals("::1")
                || ip.startsWith("192.168.") || ip.startsWith("10.")
                || ip.matches("^172\\.(1[6-9]|2\\d|3[01])\\..*")
                || ip.startsWith("169.254.") || ip.startsWith("fc") || ip.startsWith("fd"));
    }

    private Geo read(String key) {
        String json = redis.opsForValue().get(key);
        if (json == null) return null;
        try {
            JsonNode n = mapper.readTree(json);
            if (!n.has("lat") || !n.has("lng")) return null;
            return new Geo(n.get("lat").asDouble(), n.get("lng").asDouble(),
                    n.path("timezone").asText(DEFAULT.timezone()),
                    n.path("city").asText(DEFAULT.city()));
        } catch (Exception ignored) {
            return null;
        }
    }

    private void write(String key, Geo geo, Duration ttl) {
        try {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("lat", geo.lat());
            m.put("lng", geo.lng());
            m.put("timezone", geo.timezone());
            m.put("city", geo.city());
            redis.opsForValue().set(key, mapper.writeValueAsString(m), ttl);
        } catch (Exception ignored) {}
    }
}
