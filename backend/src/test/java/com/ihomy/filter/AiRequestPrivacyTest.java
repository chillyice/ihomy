package com.ihomy.filter;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.ihomy.annotation.OperationLog;
import com.ihomy.common.Loggers;
import com.ihomy.controller.AiController;
import com.ihomy.dto.AiImageDTO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class AiRequestPrivacyTest {
    @ParameterizedTest
    @ValueSource(strings = {"/ai/chat", "/ai/image", "/ai/transcribe"})
    void accessLogKeepsStatusWithoutUserContent(String path) throws Exception {
        var request = new MockHttpServletRequest("POST", "/api" + path);
        request.setServletPath(path);
        request.setQueryString("language=private-query");
        request.setContentType("application/json");
        request.setContent("{\"prompt\":\"private-input\"}".getBytes(StandardCharsets.UTF_8));
        var response = new MockHttpServletResponse();
        var access = (Logger) Loggers.access();
        var capture = new ListAppender<ILoggingEvent>();
        capture.start();
        access.addAppender(capture);
        try {
            new AccessLogFilter().doFilter(request, response, (req, res) -> {
                assertThat(new String(req.getInputStream().readAllBytes(), StandardCharsets.UTF_8))
                        .contains("private-input");
                res.setContentType("application/json");
                res.getOutputStream().write("{\"code\":0,\"data\":\"private-output\"}"
                        .getBytes(StandardCharsets.UTF_8));
            });
            assertThat(response.getContentAsString()).contains("private-output");
            assertThat(capture.list).anyMatch(e -> e.getFormattedMessage().contains(path)
                    && e.getFormattedMessage().contains("code=0"));
            for (var entry : capture.list) {
                assertThat(entry.getFormattedMessage())
                        .doesNotContain("private-input", "private-output", "private-query");
            }
        } finally {
            access.detachAppender(capture);
            capture.stop();
        }
    }

    @Test
    void imageOperationDoesNotPersistPromptsOrSourcePictures() throws Exception {
        var method = AiController.class.getMethod("image", AiImageDTO.class, String.class);
        var audit = method.getAnnotation(OperationLog.class);
        assertThat(audit).isNotNull();
        assertThat(audit.saveArgs()).isFalse();
        assertThat(audit.saveResult()).isFalse();
    }
}
