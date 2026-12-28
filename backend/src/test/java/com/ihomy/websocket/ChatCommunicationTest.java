package com.ihomy.websocket;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxyUtil;
import ch.qos.logback.core.read.ListAppender;
import com.ihomy.common.Loggers;
import com.ihomy.service.ChatService;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class ChatCommunicationTest {
    private final ChatService chat = mock(ChatService.class);
    private final ChatWebSocketHandler handler = new ChatWebSocketHandler(chat, null, null, null,
            null, null, new ObjectMapper());
    private final WebSocketSession session = mock(WebSocketSession.class);

    @Test void reviewConnectionBindsFirstFrameAndStripsMedia() throws Exception {
        var registry = mock(PresenceRegistry.class);
        var endpoint = new ChatWebSocketHandler(chat, null, null, null, null, registry, new ObjectMapper());
        var plan = new com.ihomy.config.ReviewPlan(null, "review.example.invalid",
                java.util.UUID.randomUUID().toString(), 20, 1, 2, 3);
        var channel = new ReviewChannel(plan, 1, Long.MAX_VALUE);
        when(session.getAttributes()).thenReturn(Map.of("userId", 1L, "familyId", 20L, "reviewChannel", channel));
        when(session.isOpen()).thenReturn(true);
        when(registry.sessionsOf(1L)).thenReturn(java.util.Set.of(session));
        when(registry.isOnline(1L)).thenReturn(true);
        endpoint.afterConnectionEstablished(session);
        verify(session).sendMessage(argThat(m -> m.getPayload().toString().contains("review-ready")
                && m.getPayload().toString().contains(plan.cycle())));
        clearInvocations(session);
        assertThat(endpoint.sendToUser(1L,"call-signal",Map.of("event","offer","from",2L,"callId","x"))).isZero();
        assertThat(endpoint.sendToUser(1L,"call-signal",Map.of("event","invite","from",2L,"callId","x",
                "sdp","fixture-private"))).isEqualTo(1);
        verify(session).sendMessage(argThat(m -> !m.getPayload().toString().contains("fixture-private")));
        when(session.getAttributes()).thenReturn(Map.of("reviewChannel",new ReviewChannel(plan,1,0)));
        assertThat(endpoint.sendToUser(1L,"message",Map.of())).isZero();
    }

    @Test void httpChatDoesNotLogQueriesOrBodies() throws Exception {
        var request = new org.springframework.mock.web.MockHttpServletRequest("POST","/api/chat/history");
        request.setServletPath("/chat/history");
        request.setContentType("application/json");
        request.setQueryString("peer=fixture-private");
        request.setContent("{\"body\":\"fixture-private\"}".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        var response = new org.springframework.mock.web.MockHttpServletResponse();
        var access = (Logger) Loggers.access();
        var capture = new ListAppender<ILoggingEvent>();
        capture.start();
        access.addAppender(capture);
        try {
            new com.ihomy.filter.AccessLogFilter().doFilter(request, response, (req,res) -> {
                req.getInputStream().readAllBytes();
                res.setContentType("application/json");
                res.getWriter().write("{\"code\":0,\"data\":\"fixture-private\"}");
                res.getWriter().flush();
            });
            assertThat(response.getContentAsString()).contains("fixture-private");
            assertThat(capture.list).anyMatch(e -> e.getFormattedMessage().contains("/chat/history"));
            for (var entry : capture.list) assertThat(entry.getFormattedMessage()).doesNotContain("fixture-private");
        } finally {
            access.detachAppender(capture);
            capture.stop();
        }
    }

    @Test void declinedInvitationReturnsBusyWithoutForwardingOrRecording() throws Exception {
        when(session.getAttributes()).thenReturn(Map.of("userId", 1L, "familyId", 20L));
        when(chat.sameFamily(1L,3L)).thenReturn(true);
        when(chat.declinesCall(3L,1L)).thenReturn(true);
        handler.handleTextMessage(session, new TextMessage("""
            {"type":"call-signal","data":{"event":"invite","to":3,"callId":"sample"}}
            """));
        verify(session).sendMessage(argThat(m -> String.valueOf(m.getPayload()).contains("busy")));
        verify(chat).sameFamily(1L,3L);
        verify(chat).declinesCall(3L,1L);
        verifyNoMoreInteractions(chat);
    }

    @Test void foreignCallsCannotBeForwardedOrWrittenAndLogsExcludeInput() throws Exception {
        when(session.getAttributes()).thenReturn(Map.of("userId", 1L, "familyId", 20L, "username", "fixture-name"));
        var access = (Logger) Loggers.access();
        var errors = (Logger) LoggerFactory.getLogger(ChatWebSocketHandler.class);
        var capture = new ListAppender<ILoggingEvent>();
        capture.start();
        access.addAppender(capture);
        errors.addAppender(capture);
        try {
            for (String event : new String[]{"invite", "offer", "ice", "end"}) {
                handler.handleTextMessage(session, new TextMessage("""
                    {"type":"call-signal","data":{"event":"%s","to":3,"callId":"fixture-private"}}
                    """.formatted(event)));
            }
            handler.handleTextMessage(session, new TextMessage("{fixture-private"));
            verify(chat, times(4)).sameFamily(1L, 3L);
            verifyNoMoreInteractions(chat);
            verify(session, times(4)).sendMessage(argThat(m -> String.valueOf(m.getPayload()).contains("BAD_SIGNAL")));
            verify(session).sendMessage(argThat(m -> String.valueOf(m.getPayload()).contains("BAD_FORMAT")));
            assertThat(capture.list).anyMatch(e -> e.getFormattedMessage().contains("WS /ws/chat"));
            assertThat(capture.list).anyMatch(e -> e.getThrowableProxy() != null);
            for (var entry : capture.list) {
                String trace = entry.getThrowableProxy() == null ? "" : ThrowableProxyUtil.asString(entry.getThrowableProxy());
                assertThat(entry.getFormattedMessage() + trace).doesNotContain("fixture-private", "fixture-name");
            }
        } finally {
            access.detachAppender(capture);
            errors.detachAppender(capture);
            capture.stop();
        }
    }
}
