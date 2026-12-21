package com.ihomy.config;

import com.ihomy.common.Result;
import com.ihomy.common.ResultCode;
import com.ihomy.security.SecurityHelper;
import com.ihomy.service.PrivacyAgreement;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.util.Set;

/** Standard clients keep their existing routes. A restricted account can still appeal and pair. */
@Configuration
@RequiredArgsConstructor
public class AccountBoundary implements WebMvcConfigurer, HandlerInterceptor {
    @Value("${ihomy.store.enabled:false}") private boolean dedicated;
    private final SecurityHelper security;
    private final PrivacyAgreement privacy;
    private final ObjectMapper json;
    private static final Set<String> SESSION = Set.of("/auth/login","/auth/refresh","/auth/logout","/auth/captcha",
            "/auth/register","/auth/forgot-password","/auth/reset-password","/error");
    private static final Set<String> SELF_SERVICE = Set.of("/auth/families","/auth/family/switch","/profile/password",
            "/store/profile","/store/actions","/store/preview","/store/deletion","/store/export","/store/code","/store/appeal");

    @Override public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).order(-101);
    }

    @Override public boolean preHandle(HttpServletRequest request, HttpServletResponse response,Object handler) throws IOException {
        String path=request.getServletPath();
        if ("OPTIONS".equals(request.getMethod()) || SESSION.contains(path)) return true;
        if (path.startsWith("/store/") || path.startsWith("/public/store/"))
            response.setHeader("Cache-Control","private, no-store");
        var user=security.current();
        if (user==null || path.startsWith("/public/store/") || path.startsWith("/files/")) return true;
        String state=privacy.accessState(user.getUserId(),user.getFamilyId());
        boolean pending = "PRIVACY".equals(state);
        if (state != null && (path.equals("/store/agreement") || path.equals("/profile/password"))) return true;
        if (state != null && !pending && (dedicated || "ACTIVE".equals(state) || SELF_SERVICE.contains(path))) return true;
        response.setContentType("application/json;charset=UTF-8");
        response.setStatus(state==null ? 401 : 403);
        json.writeValue(response.getOutputStream(),state==null ? Result.fail(ResultCode.UNAUTHORIZED)
                : pending ? Result.fail(40322,"请先确认最新隐私协议")
                : Result.fail(40321,"请前往账号与家庭安全查看访问状态"));
        return false;
    }
}
