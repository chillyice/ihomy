package com.ihomy.service;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.ihomy.common.AiConst;
import com.ihomy.common.BizException;
import com.ihomy.common.ThirdPartyHttp;
import com.ihomy.dto.AiImageDTO;
import com.ihomy.mapper.AiLogMapper;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class AiImageFailurePrivacyTest {
    @Test
    void imageProviderFailureRetainsStatusWithoutEchoingTheResponse() {
        var config = mock(FamilyAiConfigService.class);
        var model = mock(FamilyAiConfigService.AiConfig.class);
        when(model.baseUrl()).thenReturn("https://images.invalid");
        when(model.model()).thenReturn("fixture");
        when(model.apiKey()).thenReturn("synthetic");
        when(model.timeoutMs()).thenReturn(1000);
        when(config.resolveChain(10L, AiConst.FEATURE_IMAGE))
                .thenReturn(new FamilyAiConfigService.Chain(model, null));
        var service = new AiService(config, null, null, mock(AiLogMapper.class), null, null,
                mock(AiConsentService.class));
        var request = new AiImageDTO();
        request.setPrompt("private-image-description");
        var logger = (Logger) LoggerFactory.getLogger(AiService.class);
        var events = new ListAppender<ILoggingEvent>();
        events.start();
        logger.addAppender(events);
        try (var http = mockStatic(ThirdPartyHttp.class)) {
            http.when(() -> ThirdPartyHttp.request(eq("ai"), eq("POST"), anyString(),
                    anyMap(), any(byte[].class), anyInt())).thenReturn(
                    new ThirdPartyHttp.Resp(422, "private-image-description, private-photo", null, "text/plain"));
            assertThatThrownBy(() -> service.images(10L, request))
                    .isInstanceOf(BizException.class).hasMessageNotContaining("private-");
            assertThat(events.list).anyMatch(e -> e.getFormattedMessage().contains("status=422"));
            for (var event : events.list) assertThat(event.getFormattedMessage()).doesNotContain("private-");
        } finally {
            logger.detachAppender(events);
            events.stop();
        }
    }
}
