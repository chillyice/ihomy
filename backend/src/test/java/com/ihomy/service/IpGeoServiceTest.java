package com.ihomy.service;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * IP 定位的失败路径是三处线上问题的根因:超时 5s 不缓存、每个新访客各踩一次。
 * 这里锁住「正缓存 / 负缓存 / 熔断 / 内网直返」四种行为。
 */
class IpGeoServiceTest {

    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    @SuppressWarnings("unchecked")
    private final ValueOperations<String, String> ops = mock(ValueOperations.class);
    private final IpGeoService service = spy(new IpGeoService(redis));

    IpGeoServiceTest() {
        when(redis.opsForValue()).thenReturn(ops);
    }

    @Test
    void privateIpReturnsDefaultWithoutTouchingRedis() {
        assertThat(service.lookup("10.0.0.7")).isEqualTo(IpGeoService.DEFAULT);
        assertThat(service.lookup("192.168.1.5")).isEqualTo(IpGeoService.DEFAULT);
        assertThat(service.lookup(null)).isEqualTo(IpGeoService.DEFAULT);
        verify(ops, never()).get(anyString());
        verify(redis, never()).hasKey(anyString());
        verify(service, never()).queryRemote(anyString());
    }

    @Test
    void cachedLocationIsReusedWithoutOutboundCall() {
        when(ops.get("ihomy:geo:ip:1.2.3.4"))
                .thenReturn("{\"lat\":31.23,\"lng\":121.47,\"timezone\":\"Asia/Shanghai\",\"city\":\"上海\"}");

        assertThat(service.lookup("1.2.3.4"))
                .isEqualTo(new IpGeoService.Geo(31.23, 121.47, "Asia/Shanghai", "上海"));
        verify(service, never()).queryRemote(anyString());
    }

    @Test
    void openBreakerSkipsOutboundCall() {
        when(redis.hasKey("ihomy:geo:down")).thenReturn(true);

        assertThat(service.lookup("1.2.3.4")).isEqualTo(IpGeoService.DEFAULT);
        verify(service, never()).queryRemote(anyString());
    }

    @Test
    void failureCachesDefaultBrieflyAndTripsBreaker() {
        doReturn(null).when(service).queryRemote("1.2.3.4");

        assertThat(service.lookup("1.2.3.4")).isEqualTo(IpGeoService.DEFAULT);

        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
        verify(ops).set(eq("ihomy:geo:ip:1.2.3.4"), body.capture(), eq(Duration.ofMinutes(10)));
        assertThat(body.getValue()).contains("\"lat\":36.6512").contains("济南");
        verify(ops).set(eq("ihomy:geo:down"), eq("1"), eq(Duration.ofMinutes(5)));
    }

    @Test
    void successIsCachedForSixHours() {
        var geo = new IpGeoService.Geo(39.9, 116.4, "Asia/Shanghai", "北京");
        doReturn(geo).when(service).queryRemote("1.2.3.4");

        assertThat(service.lookup("1.2.3.4")).isEqualTo(geo);
        verify(ops).set(eq("ihomy:geo:ip:1.2.3.4"), anyString(), eq(Duration.ofHours(6)));
    }
}
