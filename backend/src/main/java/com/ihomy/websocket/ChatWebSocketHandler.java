package com.ihomy.websocket;

import tools.jackson.databind.ObjectMapper;
import com.ihomy.common.DictConst;
import com.ihomy.entity.SysUser;
import com.ihomy.mapper.SysUserMapper;
import com.ihomy.service.ChatService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 聊天室 WebSocket 处理器(协议 v2):
 * - 上行统一 {"type","data"}:ping(心跳,回 pong)/ message(聊天消息);未知 type 回 error 不断连。
 * - 下行 envelope:{"type":"message|pong|error","data":{…}};聊天消息视图与 REST 历史同构(含 senderName/msgType/payload)。
 * - 按 familyId 分房间广播;定向投递索引(userId→sessions)在 {@link PresenceRegistry},
 *   与成员在线状态共用同一真相(连过 WS 即在线),目标不在线不排队补发,由上层走离线落库逻辑。
 * 低并发家庭场景内存房间表足够,不引入 Redis 广播。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ChatWebSocketHandler extends TextWebSocketHandler {

    private final ChatService chatService;
    private final com.ihomy.service.GameMatchService matchService;
    private final com.ihomy.service.GameRoomService roomService;
    private final RoomChatBuffer roomChatBuffer;
    private final SysUserMapper sysUserMapper;
    private final PresenceRegistry presenceRegistry;
    private final ObjectMapper objectMapper;

    /** 房间表:familyId -> 在线会话集合(会话自带 userId/familyId 属性) */
    private final Map<Long, Set<WebSocketSession>> rooms = new ConcurrentHashMap<>();

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        Long familyId = familyOf(session);
        if (familyId == null) {
            closeSilently(session);
            return;
        }
        Long userId = userIdOf(session);
        if (!reviewActive(session)) return;
        if (session.getAttributes().get("reviewChannel") instanceof ReviewChannel channel) {
            reply(session, envelope("review-ready", channel.identity()));
        }
        // 同人多标签:只有从「不在线」变「在线」才广播上线,避免重复推同一条状态
        boolean wasOffline = userId != null && !isOnline(userId);
        rooms.computeIfAbsent(familyId, k -> ConcurrentHashMap.newKeySet()).add(session);
        if (userId != null) {
            presenceRegistry.add(userId, session);
        }
        log.info("聊天连接建立 family={} sessions={} user={}", familyId, rooms.get(familyId).size(), userId);
        if (wasOffline) {
            broadcastPresence(familyId, userId, presenceOfUser(userId));
        }
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) throws Exception {
        Long familyId = familyOf(session);
        Long userId = userIdOf(session);
        if (familyId == null || userId == null) {
            return;
        }
        if (!reviewActive(session)) return;
        // 合作模式的盘面快照会到几 KB;超过 128KB 一律拒收,防止异常客户端打爆服务端内存
        if (message.getPayloadLength() > 128 * 1024) {
            replyError(session, "TOO_LARGE");
            return;
        }
        // 每条 WS 消息一个独立 tid:握手 tid 只代表建连,消息级操作单独成链路
        String tid = java.util.UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        org.slf4j.MDC.put(com.ihomy.filter.TraceIdFilter.TRACE_ID, tid);
        try {
            com.ihomy.common.Loggers.access().info(
                    "WS /ws/chat user={} family={} bytes={}", userId, familyId, message.getPayloadLength());
            Map<?, ?> pkt = objectMapper.readValue(message.getPayload(), Map.class);
            String type = str(pkt.get("type"));
            Map<?, ?> data = pkt.get("data") instanceof Map<?, ?> d ? d : Map.of();
            if (session.getAttributes().get("reviewChannel") instanceof ReviewChannel channel
                    && !channel.permits(type, data)) {
                replyError(session, "BAD_TYPE");
                return;
            }
            switch (type) {
                case "ping" -> reply(session, Map.of("type", "pong"));
                case "message" -> onChatMessage(session, familyId, userId, data);
                case "call-signal" -> onCallSignal(session, familyId, userId, data);
                case "game-signal" -> onGameSignal(session, familyId, userId, data);
                default -> replyError(session, "BAD_TYPE");
            }
        } catch (Exception e) {
            // 载荷不是合法 JSON 等协议错误:回 error envelope,不断连(心跳错配曾在这里关连接)
            // Parser and persistence exceptions may quote the input. Preserve frames, not payloads or causes.
            var safe = new IllegalStateException(e.getClass().getName());
            safe.setStackTrace(e.getStackTrace());
            log.warn("WS 载荷处理失败 user={} bytes={}", userId, message.getPayloadLength(), safe);
            replyError(session, "BAD_FORMAT");
        } finally {
            org.slf4j.MDC.remove(com.ihomy.filter.TraceIdFilter.TRACE_ID);
        }
    }

    /** 聊天消息:校验+落库+广播;带 dm 目标则走私聊(定向投递+发送者回声)。校验失败回 error envelope,连接保留 */
    private void onChatMessage(WebSocketSession session, Long familyId, Long userId, Map<?, ?> data) {
        try {
            String payload = data.get("payload") == null ? null
                    : data.get("payload") instanceof String s ? s : objectMapper.writeValueAsString(data.get("payload"));
            // 私聊:data.dm.userId 指定收件人;落库后定向发对方并回声给发送者(多标签同步),
            // 下行视图带 dm:{userId:对方id} 供前端按会话分桶
            if (data.get("dm") instanceof Map<?, ?> dm && dm.get("userId") instanceof Number n) {
                Map<String, Object> view = chatService.sendDm(userId, n.longValue(), str(data.get("msgType")),
                        str(data.get("content")), payload);
                Map<String, Object> toTarget = new java.util.LinkedHashMap<>(view);
                toTarget.put("dm", Map.of("userId", userId));
                sendToUser(n.longValue(), "message", toTarget);
                Map<String, Object> echo = new java.util.LinkedHashMap<>(view);
                echo.put("dm", Map.of("userId", n.longValue()));
                sendToUser(userId, "message", echo);
                return;
            }
            // 上行带 familyId 时可发到亲友圈其他家庭房间(圈内可读可发言);未带=本家
            Long targetFamilyId = data.get("familyId") instanceof Number n ? n.longValue() : familyId;
            try {
                chatService.requireRoomAccess(userId, familyId, targetFamilyId);
            } catch (com.ihomy.common.BizException e) {
                replyError(session, "BAD_TARGET");
                return;
            }
            Map<String, Object> view = chatService.sendMessage(targetFamilyId, userId, str(data.get("msgType")),
                    str(data.get("content")), payload);
            broadcastRoom(targetFamilyId, envelope("message", view));
        } catch (IllegalArgumentException e) {
            replyError(session, e.getMessage());
        }
    }

    /** 通话信令事件集:end 由服务端代落 CALL 记录,其余(含群组成员自行离开的 leave)按 to 定向转发
     *  (不排队补发,离线由主叫超时逻辑兜底);多人通话协议见 docs/设计想法/完成/多人通话-计划.md §2.2 */
    private static final java.util.Set<String> CALL_EVENTS =
            java.util.Set.of("invite", "accept", "reject", "busy", "offer", "answer", "ice", "leave");

    private void onCallSignal(WebSocketSession session, Long familyId, Long userId, Map<?, ?> data) {
        String event = str(data.get("event"));
        Long to = data.get("to") instanceof Number n ? n.longValue() : null;
        String callId = str(data.get("callId"));
        if (event == null || to == null || callId == null || callId.isBlank() || callId.length() > 64) {
            replyError(session, "BAD_SIGNAL");
            return;
        }
        // 家庭隔离:定向目标必须与发送人同家庭(跨家庭一律拒绝)
        if (!chatService.sameFamily(userId, to)) {
            replyError(session, "BAD_SIGNAL");
            return;
        }
        // Reject only a new incoming invitation. Never drop hangup or renegotiation of an existing call.
        if ("invite".equals(event) && chatService.declinesCall(to, userId)) {
            reply(session, envelope("call-signal", Map.of("event","busy","from",to,"to",userId,"callId",callId)));
            return;
        }
        if (CALL_EVENTS.contains(event)) {
            Map<String, Object> out = new java.util.LinkedHashMap<>();
            data.forEach((k, v) -> out.put(String.valueOf(k), v));
            out.put("from", userId);
            sendToUser(to, "call-signal", out);
            return;
        }
        if ("end".equals(event)) {
            // 先转发给对端:以前只落 CALL 记录卡不转发,对方要等连接超时/自然收尾才发现已挂断,
            // 表现为「一方挂断,另一方反应很慢」。转发与落卡互不依赖,对端离线时转发自然失败。
            Map<String, Object> out = new java.util.LinkedHashMap<>();
            data.forEach((k, v) -> out.put(String.valueOf(k), v));
            out.put("from", userId);
            sendToUser(to, "call-signal", out);
            // 通话结束:服务端统一落 CALL 记录并广播(挂断/拒绝/超时/取消/忙线都收敛到这里)
            String media = "VIDEO".equals(str(data.get("media"))) ? "VIDEO" : "AUDIO";
            String result = switch (str(data.get("reason"))) {
                case "completed" -> "ANSWERED";
                case "rejected" -> "REJECTED";
                case "timeout" -> "MISSED";
                default -> "CANCELLED";
            };
            Integer duration = data.get("duration") instanceof Number n ? n.intValue() : 0;
            Map<String, Object> view = chatService.writeCallRecord(familyId, userId, media, result, duration, callId);
            if (view != null) {
                broadcast(familyId, envelope("message", view));
            }
            return;
        }
        replyError(session, "BAD_SIGNAL");
    }

    /**
     * 对战信令(实时对战输入级同步):
     * - 旧 1v1(matchId):转发给对局中的另一方;
     * - 新房间(roomId):转发给房间内除发送者外的全部成员(合作状态/操作/成绩进度)。
     * 都不排队补发,由各端本地状态兜底。
     */
    private void onGameSignal(WebSocketSession session, Long familyId, Long userId, Map<?, ?> data) {
        Long roomId = data.get("roomId") instanceof Number n ? n.longValue() : null;
        if (roomId != null) {
            if (!roomService.isMember(familyId, roomId, userId)) {
                replyError(session, "BAD_SIGNAL");
                return;
            }
            String roomEvent = str(data.get("event"));
            // Room lifecycle notices originate from the server after an authorized HTTP mutation.
            if ("room".equals(roomEvent) || "kicked".equals(roomEvent)) {
                replyError(session, "BAD_SIGNAL");
                return;
            }
            if ("chat".equals(roomEvent) || "chat:sync".equals(roomEvent)) {
                onRoomChat(session, familyId, roomId, userId, roomEvent, data);
                return;
            }
            Map<String, Object> out = new java.util.LinkedHashMap<>();
            data.forEach((k, v) -> out.put(String.valueOf(k), v));
            out.put("from", userId);
            // 定向信令:麻将等真人对局只把本人手牌发给本人,目标必须也是本房间成员
            Long to = data.get("to") instanceof Number n ? n.longValue() : null;
            if (to != null) {
                if (!roomService.isMember(familyId, roomId, to)) {
                    replyError(session, "BAD_SIGNAL");
                    return;
                }
                if (!to.equals(userId)) {
                    sendToUser(to, "game-signal", out);
                }
                return;
            }
            sendToUsers(roomService.memberIds(familyId, roomId), "game-signal", out, userId);
            return;
        }
        Long matchId = data.get("matchId") instanceof Number n ? n.longValue() : null;
        String event = str(data.get("event"));
        if (matchId == null || event == null || event.isBlank()) {
            replyError(session, "BAD_SIGNAL");
            return;
        }
        com.ihomy.entity.GameMatch m = matchService.participantMatch(userId, familyId, matchId);
        if (m == null) {
            replyError(session, "BAD_SIGNAL");
            return;
        }
        Long other = userId.equals(m.getHostId()) ? m.getGuestId() : m.getHostId();
        if (other == null) {
            return;
        }
        Map<String, Object> out = new java.util.LinkedHashMap<>();
        data.forEach((k, v) -> out.put(String.valueOf(k), v));
        out.put("from", userId);
        sendToUser(other, "game-signal", out);
    }

    /**
     * 房间临时聊天(只存内存,散房/重启即失):
     * - chat:落缓冲并发号,带 seq 广播给房间全部成员(含发送者,各端统一从服务器回声渲染);
     * - chat:sync:只回本人最近 MAX_PER_ROOM 条,供进房/刷新补齐。
     */
    private void onRoomChat(WebSocketSession session, Long familyId, Long roomId, Long userId,
                            String event, Map<?, ?> data) {
        if ("chat:sync".equals(event)) {
            Map<String, Object> init = new java.util.LinkedHashMap<>();
            init.put("roomId", roomId);
            init.put("event", "chat:init");
            init.put("messages", roomChatBuffer.recent(roomId));
            sendToUser(userId, "game-signal", init);
            return;
        }
        String text = str(data.get("text"));
        text = text == null ? "" : text.replaceAll("\\s+", " ").trim();
        if (text.isEmpty() || text.length() > RoomChatBuffer.MAX_TEXT_LEN) {
            replyError(session, "BAD_CHAT");
            return;
        }
        RoomChatBuffer.Msg msg = roomChatBuffer.append(roomId, userId, text);
        Map<String, Object> out = new java.util.LinkedHashMap<>();
        out.put("roomId", roomId);
        out.put("event", "chat");
        out.put("msg", msg);
        sendToUsers(roomService.memberIds(familyId, roomId), "game-signal", out, null);
    }

    // Refresh only the actor's connected devices, and only after the new filter is committed.
    @org.springframework.transaction.event.TransactionalEventListener
    public void roomPreference(com.ihomy.service.StoreService.RoomPreference event) {
        sendToUser(event.actor(), "room-preference",
                Map.of("peer", event.peer(), "mode", event.hidden() ? "ON" : "OFF"));
    }

    private Set<Long> hiddenViewers(Map<String, Object> envelope) {
        if ("message".equals(envelope.get("type")) && envelope.get("data") instanceof Map<?,?> data
                && data.get("senderId") instanceof Number sender) {
            return chatService.hiddenViewers(sender.longValue());
        }
        return java.util.Collections.emptySet();
    }

    /** 广播给同房间全部在线会话(本家) */
    private void broadcast(Long familyId, Map<String, Object> envelope) {
        Set<WebSocketSession> room = rooms.get(familyId);
        if (room == null) {
            return;
        }
        TextMessage msg = new TextMessage(toJson(envelope));
        var hidden = hiddenViewers(envelope);
        for (WebSocketSession s : room) {
            if (s.isOpen() && !hidden.contains(userIdOf(s))) {
                sendQuietly(s, msg);
            }
        }
    }

    /** 广播到某家庭房间:本家 + 同亲友圈家庭的在线会话(圈内可读可发言) */
    private void broadcastRoom(Long targetFamilyId, Map<String, Object> envelope) {
        TextMessage msg = new TextMessage(toJson(envelope));
        var hidden = hiddenViewers(envelope);
        for (Map.Entry<Long, Set<WebSocketSession>> e : rooms.entrySet()) {
            if (!chatService.canAccessRoom(e.getKey(), targetFamilyId)) {
                continue;
            }
            for (WebSocketSession s : e.getValue()) {
                if (s.isOpen() && !hidden.contains(userIdOf(s))) {
                    sendQuietly(s, msg);
                }
            }
        }
    }

    /** REST 侧(对战邀请卡/结果卡等)复用同一 envelope 推送房间在线成员(含同圈家庭) */
    public void broadcastMessage(Long familyId, Map<String, Object> view) {
        broadcastRoom(familyId, envelope("message", view));
    }

    /**
     * 用户是否在线(转发 PresenceRegistry):成员列表/亲友圈成员判状态点用。
     */
    public boolean isOnline(Long userId) {
        return presenceRegistry.isOnline(userId);
    }

    /**
     * 在线状态广播(家庭房间,头像右下角状态点用):
     * 建连/断连与本人手动切换忙碌/离开都走这里,status 取 ONLINE/BUSY/AWAY/OFFLINE。
     */
    public void broadcastPresence(Long familyId, Long userId, String status) {
        if (familyId == null || userId == null) {
            return;
        }
        Map<String, Object> data = new java.util.LinkedHashMap<>();
        data.put("userId", userId);
        data.put("status", status == null ? DictConst.PRESENCE_ONLINE : status);
        broadcast(familyId, envelope("presence", data));
    }

    /** 上线广播用的本人状态偏好:离线态不落库,这里取手动状态(查不到按在线) */
    private String presenceOfUser(Long userId) {
        try {
            SysUser user = sysUserMapper.selectById(userId);
            String status = user == null ? null : user.getPresenceStatus();
            if (DictConst.PRESENCE_BUSY.equals(status) || DictConst.PRESENCE_AWAY.equals(status)) {
                return status;
            }
        } catch (Exception e) {
            // 状态查询失败不能挡住建连,退化为在线
            log.warn("查询成员在线状态失败 user={}", userId, e);
        }
        return DictConst.PRESENCE_ONLINE;
    }

    /** 单会话投递:IO 失败只记日志不中断循环(广播/定向共用,死会话由容器异步关闭回调摘除) */
    private boolean reviewActive(WebSocketSession session) {
        if (!(session.getAttributes().get("reviewChannel") instanceof ReviewChannel channel)) return true;
        if (channel.expiresAt() > System.currentTimeMillis()) return true;
        closeSilently(session);
        return false;
    }

    private void sendQuietly(WebSocketSession s, TextMessage msg) {
        if (!reviewActive(s)) return;
        try {
            s.sendMessage(msg);
        } catch (Exception e) {
            log.warn("WS 投递失败 session={}", s.getId(), e);
        }
    }

    /**
     * 定向投递:按 userId 找全部在线会话(P3 通话/P4 对战信令用),返回送达的会话数。
     * 返回 0 表示目标不在线 —— 上层据此走离线逻辑(如落 CALL MISSED 消息),不排队补发。
     */
    public int sendToUser(Long userId, String type, Map<String, Object> data) {
        Set<WebSocketSession> sessions = presenceRegistry.sessionsOf(userId);
        if (sessions == null || sessions.isEmpty()) {
            return 0;
        }
        TextMessage msg = new TextMessage(toJson(envelope(type, data)));
        int sent = 0;
        for (WebSocketSession s : sessions) {
            TextMessage delivery = msg;
            if (s.getAttributes().get("reviewChannel") instanceof ReviewChannel channel) {
                if (!channel.receives(type, data) || !reviewActive(s)) continue;
                if ("call-signal".equals(type)) {
                    delivery = new TextMessage(toJson(envelope(type, Map.of(
                            "event", data.get("event"), "from", data.get("from"),
                            "to", userId, "callId", data.get("callId")))));
                }
            }
            if (s.isOpen()) {
                sendQuietly(s, delivery);
                sent++;
            }
        }
        return sent;
    }

    /**
     * 多目标定向投递(房间广播用):跳过指定用户与离线用户,返回成功送达的会话数。
     */
    public int sendToUsers(java.util.Collection<Long> userIds, String type, Map<String, Object> data, Long excludeUserId) {
        if (userIds == null || userIds.isEmpty()) {
            return 0;
        }
        TextMessage msg = new TextMessage(toJson(envelope(type, data)));
        int sent = 0;
        for (Long userId : userIds) {
            if (userId == null || userId.equals(excludeUserId)) {
                continue;
            }
            Set<WebSocketSession> sessions = presenceRegistry.sessionsOf(userId);
            if (sessions == null) {
                continue;
            }
            for (WebSocketSession s : sessions) {
                if (s.isOpen()) {
                    sendQuietly(s, msg);
                    sent++;
                }
            }
        }
        return sent;
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        Long familyId = familyOf(session);
        Long userId = userIdOf(session);
        removeFrom(rooms.get(familyId), session);
        presenceRegistry.remove(userId, session);
        // 同人多标签:最后一条会话关闭才算离线,否则另一个标签仍能看到在线
        if (familyId != null && userId != null && !isOnline(userId)) {
            broadcastPresence(familyId, userId, DictConst.PRESENCE_OFFLINE);
        }
    }

    /** 从房间表摘除会话;集合允许留空不删键 —— 删键会与 computeIfAbsent 竞争,可能把并发中的新会话整组孤儿化(空集合内存可忽略) */
    private void removeFrom(Set<WebSocketSession> set, WebSocketSession session) {
        if (set != null) {
            set.remove(session);
        }
    }

    private Map<String, Object> envelope(String type, Map<String, Object> data) {
        Map<String, Object> e = new java.util.LinkedHashMap<>();
        e.put("type", type);
        e.put("data", data);
        return e;
    }

    private void reply(WebSocketSession session, Map<String, Object> envelope) {
        try {
            session.sendMessage(new TextMessage(toJson(envelope)));
        } catch (Exception e) {
            log.warn("WS 回包失败", e);
        }
    }

    /** 协议错误下行:{"type":"error","data":{"reason":"…"}};reason 为协议错误码,不写实现细节 */
    private void replyError(WebSocketSession session, String reason) {
        reply(session, envelope("error", Map.of("reason", reason == null ? "BAD_FORMAT" : reason)));
    }

    private String toJson(Map<String, Object> envelope) {
        return objectMapper.writeValueAsString(envelope);
    }

    private Long familyOf(WebSocketSession s) {
        Object v = s.getAttributes().get("familyId");
        return v instanceof Number n ? n.longValue() : null;
    }

    private Long userIdOf(WebSocketSession s) {
        Object v = s.getAttributes().get("userId");
        return v instanceof Number n ? n.longValue() : null;
    }

    private String str(Object v) {
        return v == null ? null : v.toString();
    }

    private void closeSilently(WebSocketSession s) {
        try {
            s.close(CloseStatus.POLICY_VIOLATION);
        } catch (Exception ignored) {
        }
    }
}
