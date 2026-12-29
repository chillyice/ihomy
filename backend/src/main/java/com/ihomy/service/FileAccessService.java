package com.ihomy.service;

import com.ihomy.common.RecipeSteps;
import com.ihomy.mapper.FileAccessMapper;
import com.ihomy.security.AuthCookie;
import com.ihomy.security.JwtUtils;
import com.ihomy.security.LoginUser;
import io.jsonwebtoken.Claims;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.web.util.UriUtils;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * /files/** 读取鉴权(SecurityConfig 的 access 判定入口):
 * <ol>
 *   <li>登录态放行:SecurityContext(Bearer 头)或 ihomy_at cookie(图片请求带不了 Authorization 头);</li>
 *   <li>游客只放行 PUBLIC 内容:按 URL 反查内容表(FileAccessMapper),仅缓存拒绝结果 60s。</li>
 * </ol>
 * 查不到/查询失败一律拒绝(fail-closed)。反查结果缓存 ⇒ 内容从非公开改公开后,游客最多 60s 才能看到图。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FileAccessService {

    private static final long TTL_MS = 60_000;
    private static final int MAX_ENTRIES = 5000;

    private final FileAccessMapper fileAccessMapper;
    private final JwtUtils jwtUtils;
    private final AuthCookie authCookie;
    private final com.ihomy.service.PrivacyAgreement privacy;

    private final Map<String, Long> deniedUntil = new ConcurrentHashMap<>();

    /** 请求是否可读该文件 */
    public boolean allowed(HttpServletRequest request) {
        String path = pathOf(request);
        if (path == null || path.toLowerCase(java.util.Locale.ROOT).contains(".ai-private")) return false;
        // 步骤媒体只供当前家庭预览和播放。即使被填作公开头像也不能走游客放行。
        boolean recipe = RecipeSteps.isMediaPath(path);
        if (authenticated(request, path, recipe)) return true;
        return !recipe && publicPath(path) && layoutAllowed(path,null,null);
    }

    /** 登录态:SecurityContext(Bearer)或有效 cookie 令牌 */
    private boolean authenticated(HttpServletRequest request, String path, boolean recipe) {
        String recipePath = recipe ? path : null;
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof LoginUser user)
            return matchesFamily(recipePath, user.getFamilyId())
                    && layoutAllowed(path,user.getFamilyId(),user.getUserId())
                    && "ACTIVE".equals(privacy.accessState(user.getUserId(),user.getFamilyId()));

        String token = authCookie.read(request);
        if (token == null) return false;
        try {
            Claims claims = jwtUtils.parse(token);
            String type = claims.get("type", String.class);
            Long familyId = claims.get("familyId", Long.class);
            return ("ACCESS".equals(type) || "WALLPAPER".equals(type))
                    && !Boolean.TRUE.equals(claims.get("pwdChange"))
                    && matchesFamily(recipePath, familyId)
                    && layoutAllowed(path,familyId,Long.valueOf(claims.getSubject()))
                    && "ACTIVE".equals(privacy.accessState(Long.valueOf(claims.getSubject()), familyId));
        } catch (Exception e) {
            return false; // 过期/篡改 → 游客
        }
    }

    private boolean layoutAllowed(String path, Long familyId, Long userId) {
        String original = path.replaceFirst("/@thumbnails-v2/([^/]+)\\.(?:png|jpg)$","/$1");
        String lower = original.toLowerCase(java.util.Locale.ROOT);
        // 通用上传、相册复用和历史路径。音视频、安装包等请求不扫描户型配置。
        boolean itemMedia = ItemMedia.dedicated(original);
        if (!itemMedia && !lower.startsWith("/files/files/") && !lower.matches(".+[.](jpg|jpeg|webp|png|bmp|heic|gif|avif|svg|pdf)$"))
            return true;
        String stem = lower.endsWith("_thumb.jpg") ? original.substring(0, original.length()-10)+"." : null;
        try {
            int level = fileAccessMapper.layoutMedia(original, stem, familyId, userId);
            if (!itemMedia) return level != 1;
            if (level != 0) return level == 2;
            if (ItemMedia.staged(original, familyId, userId)) return true;
            if (stem != null) {
                for (String extension : java.util.List.of("png","jpg","webp","gif","bmp","heic","avif")) {
                    if (ItemMedia.staged(stem + extension, familyId, userId)) return true;
                }
            }
            return false;
        } catch (RuntimeException e) {
            log.warn("物品图片权限核对失败", e);
            return false;
        }
    }

    private boolean matchesFamily(String recipePath, Long familyId) {
        return recipePath == null || RecipeSteps.belongsToFamily(recipePath, familyId);
    }

    /** 请求路径(去 context-path、URL 解码)→ 与库里存的 /files/... 直接比对 */
    private String pathOf(HttpServletRequest request) {
        String uri = request.getRequestURI();
        if (uri == null) return null;
        String ctx = request.getContextPath();
        if (ctx != null && !ctx.isEmpty() && uri.startsWith(ctx)) uri = uri.substring(ctx.length());
        try {
            return UriUtils.decode(uri, StandardCharsets.UTF_8);
        } catch (Exception e) {
            return uri;
        }
    }

    /** 仅缓存拒绝结果，避免家庭关闭公开或内容改为私密后继续使用旧授权。 */
    private boolean publicPath(String path) {
        long now = System.currentTimeMillis();
        Long expiry = deniedUntil.get(path);
        if (expiry != null && expiry > now) return false;

        boolean allowed;
        try {
            allowed = fileAccessMapper.countPublicHits(path) > 0;
        } catch (Exception e) {
            log.warn("public file lookup failed, path={}", path, e);
            return false;
        }
        if (allowed) {
            deniedUntil.remove(path);
            return true;
        }
        if (deniedUntil.size() >= MAX_ENTRIES) deniedUntil.clear();
        deniedUntil.put(path, now + TTL_MS);
        return false;
    }
}
