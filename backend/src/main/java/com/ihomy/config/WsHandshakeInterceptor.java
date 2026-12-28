package com.ihomy.config;

import com.ihomy.security.JwtUtils;
import io.jsonwebtoken.Claims;
import lombok.RequiredArgsConstructor;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;

import java.util.Map;

/**
 * WebSocket 握手拦截器:浏览器 WebSocket 握手无法携带 Authorization 头,
 * 故改从 URL 查询参数 ?token= 取 JWT,校验 type=ACCESS(刷新令牌/壁纸令牌不放行)后,
 * 把 userId/familyId/username 写入 session attributes 供 ChatWebSocketHandler 取用。
 * 校验不通过返回 false 直接拒绝握手(不抛异常,避免把失败原因回给客户端)。
 */
@Component
@RequiredArgsConstructor
public class WsHandshakeInterceptor implements HandshakeInterceptor {

    private final JwtUtils jwtUtils;
    private ReviewPlan review;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void bindReview(ReviewPlan plan) {
        this.review = plan;
    }

    private final com.ihomy.service.PrivacyAgreement privacy;

    @Override
    public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response,
                                   WebSocketHandler wsHandler, Map<String, Object> attributes) {
        String query = request.getURI().getQuery();
        var headers = request.getHeaders();
        boolean nativeReview = headers.containsHeader(ReviewBoundary.CYCLE);
        String token;
        if (nativeReview) {
            var auth = headers.get("Authorization");
            if (review == null || query != null || auth == null || auth.size() != 1
                    || !auth.getFirst().startsWith("Bearer ")
                    || !java.util.List.of("review/" + review.cycle()).equals(headers.get(ReviewBoundary.CYCLE))) return false;
            token = auth.getFirst().substring(7);
        } else {
            token = query == null ? null
                : java.util.Arrays.stream(query.split("&"))
                    .filter(p -> p.startsWith("token="))
                    .map(p -> p.substring(6))
                    .findFirst().orElse(null);
        }
        if (!StringUtils.hasText(token)) {
            return false;
        }
        try {
            Claims claims = jwtUtils.parse(token);
            if (!"ACCESS".equals(claims.get("type", String.class))) {
                return false;
            }
            Long user=Long.valueOf(claims.getSubject());
            if (Boolean.TRUE.equals(claims.get("pwdChange")) || !"ACTIVE".equals(privacy.accessState(user,
                    claims.get("familyId", Long.class)))) return false;
            if (nativeReview) {
                var expires = claims.getExpiration();
                if (expires == null || expires.getTime() <= System.currentTimeMillis()
                        || !review.cycle().equals(claims.get("reviewCycle"))
                        || !Long.valueOf(review.family()).equals(claims.get("familyId", Long.class))
                        || !java.util.Set.of(review.owner(), review.peer(), review.disposable()).contains(user)) return false;
                attributes.put("reviewChannel", new com.ihomy.websocket.ReviewChannel(review, user, expires.getTime()));
            }
            attributes.put("userId", user);
            attributes.put("familyId", claims.get("familyId", Long.class));
            attributes.put("username", claims.get("username", String.class));
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    @Override
    public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response,
                               WebSocketHandler wsHandler, Exception exception) {
    }
}