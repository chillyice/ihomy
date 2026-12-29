package com.ihomy.config;

import com.ihomy.common.DictConst;
import com.ihomy.mapper.StoreCaseMapper;
import com.ihomy.mapper.SysParameterMapper;
import com.ihomy.mapper.SysUserMapper;
import com.ihomy.websocket.PresenceRegistry;
import jakarta.annotation.PostConstruct;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Profile;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;

/** The proxy must overwrite the routing label and preserve Host. The label is not an identity. */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 5)
@RequiredArgsConstructor
public class ReviewBoundary extends OncePerRequestFilter {
    static final String LABEL = "X-Ihomy-Instance";
    static final String CYCLE = "X-Ihomy-Review-Cycle";
    private final ObjectProvider<Guard> guards;

    // Native clients may omit Origin. Browsers must never cross the review boundary,
    // including WS upgrades and protected files served before MVC handles CORS.
    private static boolean acceptsOrigin(HttpServletRequest request, Guard guard) {
        var origins = request.getHeaders("Origin");
        if (!origins.hasMoreElements()) return true;
        String origin = origins.nextElement();
        if (origins.hasMoreElements() || origin.contains(",") || origin.contains(" ")) return false;
        if (guard != null) return origin.equals("https://" + guard.plan.host());
        return !origin.matches("(?i)https?://review(?:-[a-z0-9]{1,20})?\\..+");
    }

    @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                               FilterChain chain) throws IOException, ServletException {
        Guard guard = guards.getIfAvailable();
        String label = request.getHeader(LABEL);
        if (guard != null) response.setHeader("Cache-Control", "private, no-store");
        if (!acceptsOrigin(request, guard)) {
            response.setStatus(421);
            return;
        }
        if (guard == null) {
            if (request.getHeader(CYCLE) != null || label != null || request.getServerName().toLowerCase(java.util.Locale.ROOT)
                    .matches("review(?:-[a-z0-9]{1,20})?\\..+")) {
                response.setStatus(421);
                return;
            }
        } else {
            if (!Collections.list(request.getHeaders(LABEL)).equals(java.util.List.of("apple-review"))
                    || !Collections.list(request.getHeaders("Host")).equals(java.util.List.of(guard.plan.host()))) {
                response.setStatus(421);
                return;
            }
            if (!guard.available()) {
                response.setStatus(503);
                return;
            }
            boolean health = "GET".equals(request.getMethod()) && "/public/health".equals(request.getServletPath());
            String marker = "review/" + guard.plan.cycle();
            var cycles = Collections.list(request.getHeaders(CYCLE));
            // An explicit native session stays bound to its original batch, even across a restart.
            if (!cycles.isEmpty() && !cycles.equals(java.util.List.of(marker))
                    && !(health && cycles.equals(java.util.List.of("probe")))) {
                response.setStatus(421);
                return;
            }
            if (health || !cycles.isEmpty()) response.setHeader("X-Ihomy-Workspace", marker);
        }
        chain.doFilter(request, response);
    }

    @Component
    @Profile(ReviewPlan.PROFILE)
    @RequiredArgsConstructor
    static class Guard {
        private final ReviewPlan plan;
        private final SysParameterMapper parameters;
        private final StringRedisTemplate redis;
        private final StoreCaseMapper cases;
        private final SysUserMapper users;
        private final PresenceRegistry presence;
        private volatile boolean stopped;

        @PostConstruct
        void validate() {
            if (!available()) throw new IllegalStateException("Review stores not ready");
            checkAccount(plan.owner(), "OWNER");
            checkAccount(plan.peer(), "MEMBER");
            checkAccount(plan.disposable(), "MEMBER");
        }

        private void checkAccount(long id, String expectedRole) {
            var user = users.selectOne(new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<com.ihomy.entity.SysUser>()
                    .select("family_id", "default_family_id", "status", "is_fake", "must_change_password")
                    .eq("id", id));
            var memberships = cases.families(id);
            if (user == null || !DictConst.USER_ACTIVE.equals(user.getStatus())
                    || !Long.valueOf(plan.family()).equals(user.getFamilyId())
                    || (user.getDefaultFamilyId() != null && user.getDefaultFamilyId() != plan.family())
                    || !Integer.valueOf(0).equals(user.getMustChangePassword())
                    || !Integer.valueOf(0).equals(user.getIsFake()) || cases.ops(id)
                    || memberships.size() != 1 || !(memberships.getFirst().get("id") instanceof Number family)
                    || family.longValue() != plan.family() || !expectedRole.equals(memberships.getFirst().get("role")))
                throw new IllegalStateException("Review account assignment invalid");
        }

        Path uploadRoot() {
            return Path.of(ReviewPlan.FILES);
        }

        boolean storageMatches() throws IOException {
            var root = uploadRoot();
            Path marker = root.resolveSibling("review.volume");
            if (!root.toRealPath().equals(root) || !Files.isDirectory(root) || !Files.isWritable(root)
                    || !marker.toRealPath().equals(marker) || Files.size(marker) > 64
                    || !plan.cycle().equals(Files.readString(marker).strip())) return false;
            var db = parameters.findByName("review.cycle");
            return db != null && plan.cycle().equals(db.getValue())
                    && plan.cycle().equals(redis.opsForValue().get("ihomy:review:cycle"));
        }

        // Latch closed even if an old plan or a dependency later reappears.
        boolean available() {
            if (stopped) return false;
            try {
                if (plan.equals(ReviewPlan.load(plan.path())) && storageMatches()) return !stopped;
            } catch (Exception ignored) {
                // Never expose connection details or local paths to clients.
            }
            stopped = true;
            return false;
        }

        @Scheduled(fixedDelay = 3000)
        void closeIfUnavailable() {
            if (!available()) presence.closeReviewSessions();
        }
    }
}
