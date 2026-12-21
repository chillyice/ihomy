package com.ihomy.security;

import com.ihomy.common.Result;
import com.ihomy.common.ResultCode;
import com.ihomy.mapper.SysRoleMapper;
import tools.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.concurrent.ConcurrentHashMap;

/**
 * OPS 角色访问隔离过滤器(V3.8):
 * - 纯 OPS 角色(role=OPS)只放行运维、认证与账号安全白名单,防止运维账号触达业务接口。
 * - 非 OPS 角色访问 /ops/** 时,检查用户是否有系统级 OPS 角色绑定(family_id=NULL),
 *   有则放行(支持 chillyice 这种同时是家庭 OWNER + 系统级 OPS 的场景),无则 403。
 */
@Component
@RequiredArgsConstructor
public class OpsAccessFilter extends OncePerRequestFilter {

    private final ObjectMapper objectMapper;
    private final SysRoleMapper sysRoleMapper;
    // 缓存:userId → 是否有 OPS 角色(5 分钟内不重复查库)
    private final ConcurrentHashMap<Long, Long> opsCache = new ConcurrentHashMap<>();
    private static final long CACHE_TTL_MS = 5 * 60 * 1000L;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof LoginUser loginUser) {
            boolean isPureOps = "OPS".equals(loginUser.getRole());
            boolean opsPath = isOpsPath(request);
            boolean hasOpsRole = hasOpsRole(loginUser.getUserId());

            // 纯 OPS 角色访问非运维/认证路径 → 403
            if (isPureOps && !isAllowed(request)) {
                deny(response);
                return;
            }
            // 非 OPS 角色访问运维路径:白名单子路径(AI 统计/天气本地统计)放行,其余须系统级 OPS 绑定
            if (!isPureOps && opsPath && !isOpsWhitelisted(request) && !hasOpsRole) {
                deny(response);
                return;
            }
        }
        chain.doFilter(request, response);
    }

    /** 检查用户是否有系统级 OPS 角色绑定(family_id=NULL),带 5 分钟缓存 */
    private boolean hasOpsRole(Long userId) {
        if (userId == null) return false;
        long now = System.currentTimeMillis();
        Long cachedAt = opsCache.get(userId);
        if (cachedAt != null && now - cachedAt < CACHE_TTL_MS) {
            return true;
        }
        boolean has = sysRoleMapper.countOpsRole(userId) > 0;
        if (has) {
            opsCache.put(userId, now);
        } else {
            opsCache.remove(userId);
        }
        return has;
    }

    /** 是否为运维接口路径(含 context-path=/api 前缀) */
    private boolean isOpsPath(HttpServletRequest request) {
        return request.getRequestURI().startsWith("/api/ops");
    }

    /**
     * 非 OPS 角色可访问的运维白名单子路径:AI 统计全部 + 天气本地统计(趋势/类型占比/本月配额)。
     * 放行后角色校验仍由接口 @RequirePermission(family:manage) 兜底。
     */
    private boolean isOpsWhitelisted(HttpServletRequest request) {
        String path = request.getRequestURI();
        return path.startsWith("/api/ops/ai/")
                || path.equals("/api/ops/weather/timeline")
                || path.equals("/api/ops/weather/type-distribution")
                || path.equals("/api/ops/weather/quota");
    }

    /** 放行路径:运维接口、认证接口、本人改密(首登强制改密)、预检请求 */
    private boolean isAllowed(HttpServletRequest request) {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        String path = request.getRequestURI();
        return path.startsWith("/api/ops")
                || ("GET".equals(request.getMethod()) && path.equals("/api/ai/assistant/tools"))
                || path.startsWith("/api/auth")
                || path.equals("/api/profile/password")
                || java.util.Set.of("/api/public/store/policy","/api/public/store/receipt","/api/store/profile",
                        "/api/store/agreement","/api/store/inbox","/api/store/preview","/api/store/export","/api/store/deletion",
                        "/api/store/actions").contains(path)
                || path.matches("/api/store/(review|retry)/[0-9]+");
    }

    private void deny(HttpServletResponse response) throws IOException {
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write(objectMapper.writeValueAsString(Result.fail(ResultCode.FORBIDDEN)));
    }
}
