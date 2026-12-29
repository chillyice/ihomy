package com.ihomy.config;

import com.ihomy.entity.SysUser;
import com.ihomy.mapper.StoreCaseMapper;
import com.ihomy.mapper.SysParameterMapper;
import com.ihomy.mapper.SysUserMapper;
import com.ihomy.websocket.PresenceRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.socket.WebSocketSession;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ReviewBoundaryTest {
    @TempDir Path temp;
    private Path file;
    private String active;
    private ReviewPlan plan;
    private final StoreCaseMapper cases = mock(StoreCaseMapper.class);
    private final SysUserMapper users = mock(SysUserMapper.class);
    private final PresenceRegistry sessions = new PresenceRegistry();
    private ReviewBoundary.Guard guard;

    @BeforeEach void setup() throws Exception {
        file = temp.resolve("review.plan");
        active = "state=ACTIVE\ncycle=" + UUID.randomUUID()
                + "\nhost=review.example.invalid\nfamily=71\nowner=711\npeer=712\ndisposable=713\n";
        Files.writeString(file, active);
        plan = ReviewPlan.load(file);
        guard = spy(new ReviewBoundary.Guard(plan, mock(SysParameterMapper.class),
                mock(StringRedisTemplate.class), cases, users, sessions));
        doReturn(true).when(guard).storageMatches();
    }

    private MockEnvironment environment() {
        var env = new MockEnvironment().withProperty("ihomy.review.plan", file.toString())
                .withProperty("spring.datasource.url", ReviewPlan.JDBC)
                .withProperty("spring.data.redis.host", "redis-review")
                .withProperty("spring.data.redis.port", "6379")
                .withProperty("file.upload-dir", ReviewPlan.FILES);
        env.setActiveProfiles("apple-review");
        return env;
    }

    private ReviewPlan start(MockEnvironment env) {
        try (var context = new GenericApplicationContext()) {
            context.setEnvironment(env);
            new ReviewPlan.Bootstrap().initialize(context);
            return (ReviewPlan) context.getBeanFactory().getSingleton("appleReviewPlan");
        }
    }

    @Test void bootstrapDoesNotAcceptMixedResources() {
        assertNull(start(new MockEnvironment()));
        assertEquals(plan, start(environment()));
        for (String key : List.of("spring.datasource.url", "spring.data.redis.host", "spring.data.redis.port",
                "spring.data.redis.url", "file.upload-dir", "spring.datasource.hikari.jdbc-url", "ihomy.review.plan"))
            assertThrows(IllegalStateException.class, () -> start(environment().withProperty(key, "other")));
        var env = environment();
        env.setActiveProfiles("default");
        assertThrows(IllegalStateException.class, () -> start(env));
        var empty = new MockEnvironment();
        empty.setActiveProfiles("apple-review");
        assertThrows(IllegalStateException.class, () -> start(empty));
    }

    @Test void reviewCannotInheritNotificationProviders() {
        for (String property : java.util.List.of("ihomy.apns.enabled", "ihomy.apns.key-file",
                "ihomy.apns.storage-salt", "ihomy.kitchen.push.private-key")) {
            assertThrows(IllegalStateException.class, () -> start(environment().withProperty(property, "true")));
        }
    }

    @Test void malformedPlansFailClosed() throws Exception {
        for (String content : List.of(active.replace("ACTIVE", "PAUSED"), active.replace("ACTIVE", "RETIRED"),
                active.replace("review.example.invalid", "ihomy.top"), active + "peer=713\n",
                active.replace("712", "711"), active.replace("family=71", "family=0"), active + "extra=x\n")) {
            Files.writeString(file, content);
            assertThrows(IllegalStateException.class, () -> ReviewPlan.load(file));
        }
    }

    private int request(boolean review, String host, String label, String path, String... cycles) throws Exception {
        return withOrigins(review, host, label, path, List.of(), cycles);
    }

    private int withOrigins(boolean review, String host, String label, String path,
                            List<String> origins, String... cycles) throws Exception {
        var beans = new DefaultListableBeanFactory();
        if (review) beans.registerSingleton("guard", guard);
        var filter = new ReviewBoundary(beans.getBeanProvider(ReviewBoundary.Guard.class));
        var request = new MockHttpServletRequest("GET", path);
        request.setServerName(host);
        request.setServletPath(path);
        request.addHeader("Host", host);
        for (String origin : origins) request.addHeader("Origin", origin);
        for (String cycle : cycles) request.addHeader(ReviewBoundary.CYCLE, cycle);
        if (label != null) request.addHeader(ReviewBoundary.LABEL, label);
        var response = new MockHttpServletResponse();
        filter.doFilter(request, response, (req, res) -> response.setStatus(204));
        String expected = review && response.getStatus() == 204 && (cycles.length > 0 || "/public/health".equals(path))
                ? "review/" + plan.cycle() : null;
        assertEquals(expected, response.getHeader("X-Ihomy-Workspace"));
        return response.getStatus();
    }

    @Test void originsStayInTheirWorkspaceEvenOnSocketUpgradeAndFileRequests() throws Exception {
        String daily = "https://family.example.invalid";
        String demo = "https://" + plan.host();
        for (String path : List.of("/ws/chat", "/files/sample.jpg", "/auth/login")) {
            assertEquals(421, withOrigins(true, plan.host(), "apple-review", path, List.of(daily)));
            assertEquals(421, withOrigins(false, "family.example.invalid", null, path, List.of(demo)));
            assertEquals(421, withOrigins(false, "family.example.invalid", null, path,
                    List.of("https://review-rc1.example.invalid")));
            assertEquals(421, withOrigins(true, plan.host(), "apple-review", path, List.of(demo, daily)));
            assertEquals(421, withOrigins(true, plan.host(), "apple-review", path, List.of("null")));
            assertEquals(204, withOrigins(true, plan.host(), "apple-review", path, List.of(demo)));
            assertEquals(204, withOrigins(false, "family.example.invalid", null, path, List.of(daily)));
            assertEquals(204, withOrigins(false, "family.example.invalid", null, path, List.of("capacitor://localhost")));
        }
    }

    @Test void nativeCycleIsCheckedBeforeBusinessHandlers() throws Exception {
        String marker = "review/" + plan.cycle();
        assertEquals(204, request(true, plan.host(), "apple-review", "/public/health", "probe"));
        assertEquals(421, request(false, "ihomy.top", null, "/public/health", "probe"));
        for (String path : List.of("/auth/login", "/auth/refresh", "/plan/list", "/auth/logout")) {
            assertEquals(421, request(false, "ihomy.top", null, path, marker));
            assertEquals(421, request(true, plan.host(), "apple-review", path, "probe"));
            assertEquals(421, request(true, plan.host(), "apple-review", path, "review/" + UUID.randomUUID()));
            assertEquals(421, request(true, plan.host(), "apple-review", path, marker, marker));
            assertEquals(204, request(true, plan.host(), "apple-review", path, marker));
        }
    }

    @Test void bidirectionalIngressBeforeAuthentication() throws Exception {
        for (String path : List.of("/auth/captcha", "/auth/login", "/auth/refresh", "/ws/chat", "/files/a",
                "/public/health", "/store/profile", "/auth/family/switch")) {
            assertEquals(204, request(false, "ihomy.top", null, path));
            assertEquals(421, request(false, plan.host(), null, path));
            assertEquals(421, request(false, "ihomy.top", "apple-review", path));
            assertEquals(421, request(true, "ihomy.top", "apple-review", path));
            assertEquals(421, request(true, plan.host(), null, path));
            assertEquals(204, request(true, plan.host(), "apple-review", path));
        }
    }

    @Test void withdrawalClosesSocketsAndNeverAutomaticallyReopens() throws Exception {
        var ws = mock(WebSocketSession.class);
        when(ws.isOpen()).thenReturn(true);
        sessions.add(711L, ws);
        Files.delete(file);
        guard.closeIfUnavailable();
        verify(ws).close(org.springframework.web.socket.CloseStatus.POLICY_VIOLATION);
        Files.writeString(file, active);
        assertEquals(503, request(true, plan.host(), "apple-review", "/auth/login"));
    }

    @Test void bootDiscoversInitializer() {
        var factories = org.springframework.core.io.support.SpringFactoriesLoader.forDefaultResourceLocation()
                .load(org.springframework.context.ApplicationContextInitializer.class);
        assertTrue(factories.stream().anyMatch(ReviewPlan.Bootstrap.class::isInstance));
    }

    @Test void allThreeResourceMarkersMustMatch() throws Exception {
        var data = mock(SysParameterMapper.class);
        var redis = mock(StringRedisTemplate.class, RETURNS_DEEP_STUBS);
        var gate = spy(new ReviewBoundary.Guard(plan, data, redis, cases, users, sessions));
        var root = Files.createDirectory(temp.resolve("uploads")).toRealPath();
        doReturn(root).when(gate).uploadRoot();
        var marker = root.resolveSibling("review.volume");
        Files.writeString(marker, plan.cycle());
        var row = new com.ihomy.entity.SysParameter();
        row.setValue(plan.cycle());
        when(data.findByName("review.cycle")).thenReturn(row);
        when(redis.opsForValue().get("ihomy:review:cycle")).thenReturn(plan.cycle());
        assertTrue(gate.storageMatches());
        Files.writeString(marker, "other");
        assertFalse(gate.storageMatches());
        Files.writeString(marker, plan.cycle());
        row.setValue("other");
        assertFalse(gate.storageMatches());
        row.setValue(plan.cycle());
        when(redis.opsForValue().get("ihomy:review:cycle")).thenReturn(null);
        assertFalse(gate.storageMatches());
    }

    @Test void dependencyFailureLatchesClosed() throws Exception {
        doThrow(new java.io.IOException()).when(guard).storageMatches();
        assertFalse(guard.available());
        doReturn(true).when(guard).storageMatches();
        assertFalse(guard.available());
    }

    @Test void assignedMembersMustBeActiveUniqueNonOperators() {
        for (long id : List.of(711L, 712L, 713L)) {
            var user = new SysUser();
            user.setStatus("ACTIVE");
            user.setIsFake(0);
            user.setMustChangePassword(0);
            user.setFamilyId(71L);
            when(users.selectOne(any())).thenReturn(user);
            when(cases.families(id)).thenReturn(List.of(Map.of("id", 71L, "role", id == 711 ? "OWNER" : "MEMBER")));
        }
        guard.validate();
        when(cases.ops(712L)).thenReturn(true);
        assertThrows(IllegalStateException.class, guard::validate);
        when(cases.ops(712L)).thenReturn(false);
        when(cases.families(713L)).thenReturn(List.of(Map.of("id", 72L, "role", "MEMBER")));
        assertThrows(IllegalStateException.class, guard::validate);
    }
}
