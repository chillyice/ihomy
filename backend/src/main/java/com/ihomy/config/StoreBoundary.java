package com.ihomy.config;

import com.ihomy.common.BizException;
import com.ihomy.common.ResultCode;
import com.ihomy.mapper.StorePrivacyMapper;
import com.ihomy.mapper.SysUserMapper;
import com.ihomy.security.AuthCookie;
import com.ihomy.security.JwtUtils;
import com.ihomy.security.LoginUser;
import com.ihomy.security.SecurityHelper;
import com.ihomy.service.StoreService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.util.UriUtils;

import java.nio.charset.StandardCharsets;
import java.util.Set;

/** Only installed on the isolated Store deployment. Existing application instances retain their own routes. */
@Configuration
@RequiredArgsConstructor
@ConditionalOnProperty(name="ihomy.store.enabled",havingValue="true")
public class StoreBoundary implements WebMvcConfigurer, HandlerInterceptor {
    private final SecurityHelper security;
    private final SysUserMapper users;
    private final StoreService store;
    private final StorePrivacyMapper privacy;
    private final AuthCookie cookie;
    private final JwtUtils jwt;
    private final com.ihomy.service.PrivacyAgreement agreement;

    @Override public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).order(-100);
    }

    @Override public boolean preHandle(HttpServletRequest request, HttpServletResponse response,Object handler) {
        String path=request.getServletPath();
        if ("OPTIONS".equals(request.getMethod()) || path.startsWith("/public/store/")
                || Set.of("/auth/login","/auth/refresh","/auth/logout","/auth/captcha","/public/health","/error").contains(path))
            return true;
        response.setHeader("Cache-Control","private, no-store");
        LoginUser login=security.current();
        if (path.startsWith("/files/")) {
            if (login==null) {
                try {
                    var claims=jwt.parse(cookie.read(request));
                    if (!"ACCESS".equals(claims.get("type")) || Boolean.TRUE.equals(claims.get("pwdChange")))
                        throw new IllegalStateException();
                    login=new LoginUser(Long.valueOf(claims.getSubject()),"","",((Number)claims.get("familyId")).longValue());
                } catch (Exception e) { throw new BizException(ResultCode.UNAUTHORIZED); }
            }
            if (!store.canRead(login) || !agreement.accepted(login.getUserId()) || !privacy.readable(login.getUserId(),login.getFamilyId(),
                    UriUtils.decode(request.getRequestURI().substring(request.getContextPath().length()), StandardCharsets.UTF_8)))
                throw new BizException(ResultCode.NOT_FOUND);
            return true;
        }
        if (login==null) throw new BizException(ResultCode.UNAUTHORIZED);
        var user=users.selectById(login.getUserId());
        if (user==null || !"ACTIVE".equals(user.getStatus())) throw new BizException(ResultCode.UNAUTHORIZED);
        if (path.startsWith("/store/") || path.equals("/profile/password") || path.equals("/auth/family/switch")) return true;
        if ("POST".equals(request.getMethod()) && path.matches("/album/[0-9]+/photos")) {
            store.photos(Long.parseLong(path.split("/")[2]));
            if (!(request instanceof org.springframework.web.multipart.MultipartHttpServletRequest upload)
                    || upload.getFiles("files").isEmpty() || upload.getFiles("files").size()>10
                    || !upload.getMultiFileMap().keySet().equals(Set.of("files"))
                    || upload.getFiles("files").stream().anyMatch(file -> file.getContentType()==null
                        || !file.getContentType().matches("image/(jpeg|png|gif|webp|heic|heif|avif)")))
                throw new BizException(ResultCode.BAD_REQUEST);
            return true;
        }
        if ("POST".equals(request.getMethod()) && (path.equals("/task")
                || path.matches("/task/[0-9]+/(claim|finish|confirm|cancel)"))) {
            store.requireOpen();
            return true;
        }
        throw new BizException(ResultCode.FORBIDDEN);
    }
}
