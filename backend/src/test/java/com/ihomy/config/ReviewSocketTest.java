package com.ihomy.config;

import com.ihomy.security.JwtUtils;
import com.ihomy.service.PrivacyAgreement;
import com.ihomy.websocket.ReviewChannel;
import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.server.ServerHttpRequest;
import java.net.URI;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ReviewSocketTest {
    private final ReviewPlan plan = new ReviewPlan(null, "review.example.invalid",
            UUID.randomUUID().toString(), 10, 11, 12, 13);
    private final JwtUtils jwt = mock(JwtUtils.class);
    private final PrivacyAgreement privacy = mock(PrivacyAgreement.class);
    private final WsHandshakeInterceptor gate = new WsHandshakeInterceptor(jwt, privacy);
    private final HttpHeaders headers = new HttpHeaders();
    private final Map<String,Object> attrs = new HashMap<>();

    private boolean open(String query) {
        var request = mock(ServerHttpRequest.class);
        when(request.getURI()).thenReturn(URI.create("https://review.example.invalid/api/ws/chat" + query));
        when(request.getHeaders()).thenReturn(headers);
        return gate.beforeHandshake(request, null, null, attrs);
    }

    private Claims fixture() {
        var claims = mock(Claims.class);
        when(jwt.parse("fixture")).thenReturn(claims);
        when(claims.getSubject()).thenReturn("11");
        when(claims.get("type",String.class)).thenReturn("ACCESS");
        when(claims.get("familyId",Long.class)).thenReturn(10L);
        when(claims.get("reviewCycle")).thenReturn(plan.cycle());
        when(claims.getExpiration()).thenReturn(new Date(System.currentTimeMillis()+60000));
        when(privacy.accessState(11L,10L)).thenReturn("ACTIVE");
        return claims;
    }

    @Test void nativeRequiresExactInstanceAndNoQuery() {
        headers.add(ReviewBoundary.CYCLE, "review/"+plan.cycle());
        headers.setBearerAuth("fixture");
        assertFalse(open(""));
        gate.bindReview(plan);
        assertFalse(open("?token=fixture"));
        var claims = fixture();
        assertTrue(open(""));
        var channel = (ReviewChannel)attrs.get("reviewChannel");
        assertEquals(11L,channel.identity().get("actor"));
        when(claims.get("reviewCycle")).thenReturn(null);
        assertFalse(open(""));
        when(claims.get("reviewCycle")).thenReturn(plan.cycle());
        when(claims.getExpiration()).thenReturn(new Date(0));
        assertFalse(open(""));
        headers.add(ReviewBoundary.CYCLE, "review/"+plan.cycle());
        assertFalse(open(""));
    }

    @Test void foreignOrRestrictedIdentityRejected() {
        gate.bindReview(plan);
        headers.set(ReviewBoundary.CYCLE,"review/"+plan.cycle());
        var claims = fixture();
        assertFalse(open(""));
        headers.setBearerAuth("fixture");
        when(privacy.accessState(11L,10L)).thenReturn("BLOCKED");
        assertFalse(open(""));
        when(claims.getSubject()).thenReturn("99");
        when(privacy.accessState(99L,10L)).thenReturn("ACTIVE");
        assertFalse(open(""));
        when(claims.getSubject()).thenReturn("12");
        when(claims.get("familyId",Long.class)).thenReturn(20L);
        when(privacy.accessState(12L,20L)).thenReturn("ACTIVE");
        assertFalse(open(""));
    }

    @Test void webQueryDoesNotEnableNativeChannel() {
        fixture();
        assertTrue(open("?token=fixture"));
        assertFalse(attrs.containsKey("reviewChannel"));
        gate.bindReview(plan);
        assertTrue(open("?token=fixture"));
        assertFalse(attrs.containsKey("reviewChannel"));
    }

    @Test void onlyTextAndDeclineControls() {
        var channel = new ReviewChannel(plan,11,Long.MAX_VALUE);
        assertTrue(channel.permits("ping", Map.of()));
        assertTrue(channel.permits("message", Map.of("content","hello","familyId",10)));
        assertTrue(channel.permits("message", Map.of("content","hello","dm",Map.of("userId",12))));
        assertFalse(channel.permits("message", Map.of("content","hello","dm",Map.of("userId",14))));
        assertFalse(channel.permits("message", Map.of("content","hello","familyId",20)));
        assertFalse(channel.permits("message", Map.of("content","hello","familyId",10,"payload","x")));
        assertFalse(channel.permits("game-signal", Map.of()));
        assertTrue(channel.permits("call-signal", Map.of("event","reject","to",12,"callId","a")));
        for (String event : List.of("offer","accept","invite","ice","answer","end"))
            assertFalse(channel.permits("call-signal", Map.of("event",event,"to",12,"callId","a")));
    }
}
