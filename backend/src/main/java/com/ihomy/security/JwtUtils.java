package com.ihomy.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;

/**
 * JWT 工具类:签发/解析 access token(2h)与 refresh token(7d),
 * token 中携带 userId/username/role/familyId,familyId 用于按家庭解析权限。
 */
@Slf4j
@Component
public class JwtUtils {
    // No claim on ordinary instances, including sessions issued before this change.
    private String reviewCycle;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void bindReview(com.ihomy.config.ReviewPlan plan) {
        reviewCycle = plan.cycle();
    }


    @Value("${jwt.secret}")
    private String secret;

    @Value("${jwt.access-token-expire}")
    private long accessExpire;

    @Value("${jwt.refresh-token-expire}")
    private long refreshExpire;

    /** 桌面卡片令牌有效期(秒),默认 30 天 */
    @Value("${jwt.widget-token-expire:2592000}")
    private long widgetExpire;

    private SecretKey key;

    /** 由配置的 secret 派生 HMAC 密钥(缺失时启动即失败,密钥只允许来自 external.yml 外挂配置) */
    @PostConstruct
    public void init() {
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException("jwt.secret 未配置:请设环境变量 IHOMY_CONFIG_PATH 指向 external.yml 并配置 jwt.secret(参考 external.yml.template)");
        }
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    /** 签发短期访问令牌(携带角色与当前家庭 ID);mustChangePwd=首登强制改密(令牌受限) */
    public String generateAccessToken(Long userId, String username, String role, Long familyId, boolean mustChangePwd) {
        return build(userId, username, role, familyId, accessExpire, "ACCESS", mustChangePwd);
    }

    /**
     * 签发长期刷新令牌:家庭 ID 随令牌携带(签发时快照)。
     * 同一账号在多设备各持一份刷新令牌,续期只认自己令牌里的家庭,别的设备切换家庭不影响本设备会话。
     */
    public String generateRefreshToken(Long userId, String username, Long familyId) {
        return build(userId, username, null, familyId, refreshExpire, "REFRESH", false);
    }

    /**
     * 签发壁纸介质令牌(type=WALLPAPER):桌面壁纸(WE)无法输入账号密码,用它与普通刷新令牌区分——
     * 普通刷新令牌轮换后即拉黑(单次有效),壁纸令牌不轮换拉黑,允许浏览器会话与多个壁纸实例各持一份、各自滑动续期。
     * 家庭 ID 随令牌携带:续期时沿用签发时的家庭,不跟随其他设备的切换。
     */
    public String generateWallpaperToken(Long userId, String username, Long familyId) {
        return build(userId, username, null, familyId, refreshExpire, "WALLPAPER", false);
    }

    /**
     * 签发桌面卡片令牌(type=WIDGET):卡片数据由原生 WorkManager 拉取,不经 WebView、无法复用会话令牌;
     * 默认 30 天,不轮换拉黑(卡片可能与 App 各持一份、各自滑动续期)。角色与家庭随令牌携带(签发时快照)。
     * 过滤器对 WIDGET 令牌做最小权限白名单:允许卡片读取及当天提醒完成，使用时复核家庭角色。
     */
    public String generateWidgetToken(Long userId, String username, String role, Long familyId) {
        return build(userId, username, role, familyId, widgetExpire, "WIDGET", false);
    }

    /** 组装 JWT:type 区分 ACCESS/REFRESH,角色与家庭 ID 仅在访问令牌中携带;pwdChange=首登强制改密标记 */
    private String build(Long userId, String username, String role, Long familyId, long expire, String type,
                         boolean mustChangePwd) {
        Date now = new Date();
        var builder = Jwts.builder()
                .subject(String.valueOf(userId))
                // jti 唯一化:同一秒内同用户重复签发(登录后立即刷新/切换家庭)不会得到字节相同的令牌,
                // 否则轮换拉黑会与被签发的新令牌撞值,把有效会话误判成已拉黑
                .id(java.util.UUID.randomUUID().toString())
                .claim("username", username)
                .claim("type", type);
        if (reviewCycle != null) builder.claim("reviewCycle", reviewCycle);
        if (role != null) {
            builder.claim("role", role);
        }
        if (familyId != null) {
            builder.claim("familyId", familyId);
        }
        if (mustChangePwd) {
            // 首登强制改密:令牌带此标记,JwtAuthenticationFilter 只放行改密/登出
            builder.claim("pwdChange", true);
        }
        return builder.issuedAt(now)
                .expiration(new Date(now.getTime() + expire * 1000))
                .signWith(key)
                .compact();
    }

    /** 解析 token 得到 claims,签名或过期失败会抛异常 */
    public Claims parse(String token) {
        Claims claims = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
        if (!java.util.Objects.equals(reviewCycle, claims.get("reviewCycle")))
            throw new io.jsonwebtoken.JwtException("Session scope mismatch");
        return claims;
    }

    /** 校验 token 是否有效(解析不抛异常即为有效) */
    public boolean isValid(String token) {
        try {
            parse(token);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public long getWidgetExpire() {
        return widgetExpire;
    }

    public long getAccessExpire() {
        return accessExpire;
    }
}
