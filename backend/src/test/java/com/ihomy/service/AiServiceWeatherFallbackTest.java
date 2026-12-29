package com.ihomy.service;

import com.ihomy.common.AiConst;
import com.ihomy.dto.AiImageDTO;
import com.ihomy.mapper.AiLogMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 天气生图冷却命中时不再回空列表:要回家里「AI 生图」相册的最新一张(带 cached 标记),
 * 否则长期抢不到生成窗口的设备会一直挂着自己几周前的本机缓存。
 */
class AiServiceWeatherFallbackTest {

    private final FamilyAiConfigService familyAi = mock(FamilyAiConfigService.class);
    private final ParameterService parameterService = mock(ParameterService.class);
    private final BaiduAsrClient baiduAsr = mock(BaiduAsrClient.class);
    private final AiLogMapper aiLogMapper = mock(AiLogMapper.class);
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final AlbumService albumService = mock(AlbumService.class);
    private final AiConsentService consent = mock(AiConsentService.class);
    private final AiService service = new AiService(familyAi, parameterService, baiduAsr, aiLogMapper,
            redis, albumService, consent);

    @SuppressWarnings("unchecked")
    private final ValueOperations<String, String> ops = mock(ValueOperations.class);

    @BeforeEach
    void setUp() {
        when(redis.opsForValue()).thenReturn(ops);
    }

    private void occupySlot() {
        when(redis.hasKey("ihomy:ai:weather:cooldown:2")).thenReturn(true);
    }

    @Test
    void cooldownReturnsLatestFamilyImageWithoutCallingTheModel() {
        occupySlot();
        when(albumService.latestWeatherImageUrl(2L)).thenReturn("/files/pictures/AI_生图/latest.jpg");

        List<Map<String, Object>> out = service.images(2L, AiConst.FEATURE_WEATHER_IMAGE, new AiImageDTO());

        assertThat(out).hasSize(1);
        assertThat(out.get(0))
                .containsEntry("url", "/files/pictures/AI_生图/latest.jpg")
                .containsEntry("cached", true);
        verifyNoInteractions(familyAi);
    }

    @Test
    void cooldownWithoutAnyFamilyImageKeepsTheEmptyList() {
        occupySlot();
        when(albumService.latestWeatherImageUrl(2L)).thenReturn(null);

        assertThat(service.images(2L, AiConst.FEATURE_WEATHER_IMAGE, new AiImageDTO())).isEmpty();
        verifyNoInteractions(familyAi);
    }

    @Test
    void anotherMemberWinningTheSlotAfterAuthorizationStillUsesTheCachedImage() {
        var model = mock(FamilyAiConfigService.AiConfig.class);
        when(familyAi.resolveChain(2L, AiConst.FEATURE_WEATHER_IMAGE))
                .thenReturn(new FamilyAiConfigService.Chain(model, null));
        when(ops.setIfAbsent(eq("ihomy:ai:weather:cooldown:2"), anyString(), any(Duration.class)))
                .thenReturn(false);
        when(albumService.latestWeatherImageUrl(2L)).thenReturn("/files/example.jpg");
        var result = service.images(2L, AiConst.FEATURE_WEATHER_IMAGE, new AiImageDTO());
        assertThat(result.getFirst()).containsEntry("cached", true);
        org.mockito.Mockito.verify(consent).require(2L, AiConst.FEATURE_WEATHER_IMAGE, model);
    }
}
