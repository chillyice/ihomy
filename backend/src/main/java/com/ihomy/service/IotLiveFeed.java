package com.ihomy.service;

import com.ihomy.common.ThirdPartyHttp;
import com.ihomy.entity.IotConfig;
import com.ihomy.filter.TraceIdFilter;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionalEventListener;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.http.WebSocket;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.*;

/** 仅在有人打开设备图层时按家庭订阅。先订阅，再取快照，合并时按设备时间防止旧状态覆盖新值。 */
@Slf4j
@Service
@RequiredArgsConstructor
class IotLiveFeed {
    private final HomeAssistantService ha;
    private final IotPlanUpdates updates;
    private final ObjectMapper json;
    private final ConcurrentMap<Long, Stream> feeds = new ConcurrentHashMap<>();
    private final ExecutorService worker = Executors.newVirtualThreadPerTaskExecutor();

    @TransactionalEventListener
    public void reset(HomeAssistantService.SourceChanged e) {
        var stream = feeds.remove(e.familyId());
        if (stream != null) stream.stop();
        updates.signal(e.familyId(), null);
    }

    String follow(IotConfig cfg) {
        if (cfg == null || !Integer.valueOf(1).equals(cfg.getEnabled())) return "disabled";
        long now = System.currentTimeMillis();
        Stream stream = feeds.compute(cfg.getFamilyId(), (id, current) -> {
            if (current != null && current.same(cfg) && (!current.closed || now < current.retryAfter)) return current;
            if (current != null) current.stop();
            return new Stream(cfg);
        });
        stream.used = now;
        stream.start();
        if (stream.ready) return "live";
        if (!stream.lost && cfg.getLastSyncAt() != null && cfg.getLastError() == null
                && cfg.getLastSyncAt().isAfter(LocalDateTime.now().minusSeconds(80))) return "poll";
        return stream.closed ? "offline" : "connecting";
    }

    @Scheduled(fixedDelay = 10000)
    public void prune() {
        long now = System.currentTimeMillis();
        feeds.forEach((family, stream) -> {
            if (now - stream.used > 35000) {
                if (feeds.remove(family, stream)) stream.stop();
            } else if (!stream.closed) {
                if (now - stream.lastFrame > (stream.ready ? 32000 : 16000)) stream.fail();
                else if (stream.ready && now - stream.lastFrame > 8000) stream.send(Map.of("id", ++stream.ping, "type", "ping"));
            }
        });
    }

    @PreDestroy
    void shutdown() {
        feeds.values().forEach(Stream::stop);
        feeds.clear();
        worker.shutdownNow();
    }

    private final class Stream implements WebSocket.Listener {
        final IotConfig source;
        final Long family;
        final StringBuilder buffer = new StringBuilder();
        final String trace = UUID.randomUUID().toString().replace("-", "");
        volatile WebSocket socket;
        volatile long used = System.currentTimeMillis(), lastFrame = used, retryAfter;
        volatile boolean ready, closed, lost;
        int ping = 10;
        boolean started, authenticated;

        Stream(IotConfig cfg) {
            source = cfg;
            family = cfg.getFamilyId();
        }

        boolean same(IotConfig c) {
            return source.getId().equals(c.getId()) && Objects.equals(source.getBaseUrl(), c.getBaseUrl())
                    && Objects.equals(source.getToken(), c.getToken());
        }

        boolean active() { return !closed && feeds.get(family) == this; }

        synchronized void start() {
            if (started || !active()) return;
            started = true;
            try {
                ThirdPartyHttp.homeAssistantSocket(source.getBaseUrl(), this).whenComplete((ws, err) -> {
                    if (err != null) fail();
                });
            } catch (RuntimeException e) {
                fail();
            }
        }

        @Override public void onOpen(WebSocket ws) {
            socket = ws;
            if (active()) ws.request(1);
            else ws.abort();
        }

        void send(Map<String, Object> data) {
            if (active() && socket != null) socket.sendText(json.writeValueAsString(data), true)
                    .whenComplete((ws, error) -> { if (error != null) fail(); });
        }

        @Override public CompletionStage<?> onText(WebSocket ws, CharSequence text, boolean last) {
            if (!active()) return null;
            if (buffer.length() + text.length() > 8 * 1024 * 1024) { fail(); return null; }
            buffer.append(text);
            if (!last) { ws.request(1); return null; }
            String frame = buffer.toString();
            buffer.setLength(0);
            if (buffer.capacity() > 65536) buffer.trimToSize();
            return CompletableFuture.runAsync(() -> {
                try (var ignored = MDC.putCloseable(TraceIdFilter.TRACE_ID, trace)) {
                    if (!active()) return;
                    handle(json.readTree(frame));
                    lastFrame = System.currentTimeMillis();
                } catch (RuntimeException ex) {
                    // 状态帧含设备隐私，解析异常只记类别与家庭。
                    log.warn("iot stream rejected, familyId={}, type={}", family, ex.getClass().getSimpleName());
                    fail();
                } finally {
                    if (active()) ws.request(1);
                }
            }, worker);
        }

        void handle(JsonNode msg) {
            switch (msg.path("type").asText("")) {
                case "auth_required" -> {
                    if (!authenticated) send(Map.of("type", "auth", "access_token", ha.token(source)));
                }
                case "auth_ok" -> {
                    authenticated = true;
                    send(Map.of("id", 1, "type", "subscribe_events", "event_type", "state_changed"));
                }
                case "auth_invalid" -> fail();
                case "result" -> {
                    if (!authenticated || !msg.path("success").asBoolean()) { fail(); return; }
                    if (msg.path("id").asInt() == 1) send(Map.of("id", 2, "type", "get_states"));
                    if (msg.path("id").asInt() == 2) {
                        ha.applyStates(source, msg.path("result"));
                        if (!active()) return;
                        ready = true;
                        updates.signal(family, null);
                    }
                }
                case "event" -> {
                    if (!authenticated || msg.path("id").asInt() != 1
                            || !"state_changed".equals(msg.path("event").path("event_type").asText())) return;
                    var data = msg.path("event").path("data");
                    if (data.has("new_state")) {
                        JsonNode state = data.get("new_state");
                        ha.event(source, data.path("entity_id").asText(""), state,
                                state.isNull() ? IotState.micros(msg.path("event")) : null, this::active);
                    }
                }
                default -> { /* pong */ }
            }
        }

        synchronized void fail() {
            if (!active()) return;
            lost = ready;
            retryAfter = System.currentTimeMillis() + 12000;
            stop();
            updates.signal(family, null);
        }

        void stop() {
            closed = true;
            ready = false;
            if (socket != null) socket.abort();
        }

        @Override public CompletionStage<?> onClose(WebSocket ws, int statusCode, String reason) { fail(); return null; }
        @Override public void onError(WebSocket ws, Throwable error) { fail(); }
    }
}
