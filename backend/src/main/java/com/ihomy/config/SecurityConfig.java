package com.ihomy.config;

import com.ihomy.common.Result;
import com.ihomy.common.ResultCode;
import tools.jackson.databind.ObjectMapper;
import com.ihomy.security.JwtAuthenticationFilter;
import com.ihomy.security.HealthTokenFilter;
import com.ihomy.security.OpsAccessFilter;
import com.ihomy.service.FileAccessService;
import org.springframework.security.authorization.AuthorizationDecision;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * Spring Security 配置:无状态 JWT 认证,
 * 公开接口白名单放行,其余请求需登录;未认证/无权限统一返回 JSON。
 */
@Configuration
@RequiredArgsConstructor
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final HealthTokenFilter healthTokenFilter;
    private final OpsAccessFilter opsAccessFilter;
    private final FileAccessService fileAccessService;
    private final ObjectMapper objectMapper;

    /** 密码加密器:统一使用 BCrypt */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
            .csrf(AbstractHttpConfigurer::disable)
            .cors(c -> {})
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth
                // 认证/公开接口/接口文档无需登录;ws 握手自校验 JWT
                .requestMatchers("/auth/**", "/public/**", "/ws/**",
                        "/doc.html", "/webjars/**", "/v3/api-docs/**", "/swagger-ui/**").permitAll()
                // 咔哒 / bit_pouch 安装包目录刻意公开(登录页/发布页免登录直接下载)
                .requestMatchers("/files/kada/**").permitAll()
                .requestMatchers("/files/bit_pouch/**").permitAll()
                // Android 安装包目录同样公开:站内 /app 下载页与 /public/app/latest 的直链必须免登录可用
                .requestMatchers("/files/app/**").permitAll()
                // 上传文件目录:登录态(Bearer 或 ihomy_at cookie)放行,游客只放行 PUBLIC 内容
                .requestMatchers("/files/**").access((authentication, context) ->
                        new AuthorizationDecision(fileAccessService.allowed(context.getRequest())))
                // 读类接口(列表/详情/评论/点赞状态)也允许游客访问
                .requestMatchers(org.springframework.http.HttpMethod.GET,
                        "/home/modules", "/home/feed", "/home/dashboard",
                        "/blog/list", "/blog/*", "/blog/categories",
                        "/diary/list",
                        "/album/**",
                        "/anniversary/list",
                        // 日程聚合游客可读(服务层匿名只返回演示家庭的纪念日,其余 kind 为空;近期提醒与闹钟数据源游客为空列表)
                        "/schedule/events", "/schedule/category-events", "/schedule/upcoming", "/schedule/occurrences",
                        "/announcement/list",
                        // 愿望单列表游客可读(服务层匿名只返回演示家庭的 PUBLIC 愿望;写接口仍需登录)
                        "/wish/list",
                        "/video/list", "/video/*",
                        "/photo/cascade",
                        "/comment/list",
                        "/like/state",
                        "/music/background",
                        "/kitchen/menu", "/kitchen/recipe/*",
                        "/book/summary",
                        // 书架读类接口允许游客访问(服务层匿名只返回 PUBLIC 书;写接口仍需登录)
                        "/library/list", "/library/categories", "/library/*",
                        "/storage/file-signed",
                        // 家圃时光能力协商免登录(需求设计说明书 §6.3/架构分册 §28.2;其余 /garden/** 仍需登录)
                        "/garden/meta").permitAll()
                // 放映厅海报/字幕轨中转同样走签名 URL(<img>/<track> 带不了 JWT,签名即凭证)
                .requestMatchers(org.springframework.http.HttpMethod.GET,
                        "/media/image-signed", "/media/subtitle-signed").permitAll()
                .anyRequest().authenticated())
            // /files 响应按「不可执行文档」下发:nosniff 关掉 MIME 嗅探,CSP 让 HTML/SVG 即使被上传也跑不了脚本
            .headers(h -> h.addHeaderWriter((req, resp) -> {
                String uri = req.getRequestURI();
                if (uri == null || !uri.contains("/files/")) return;
                resp.setHeader("X-Content-Type-Options", "nosniff");
                resp.setHeader("Content-Security-Policy",
                        "default-src 'none'; style-src 'unsafe-inline'; img-src 'self' data: blob:;"
                                + " media-src 'self' blob:; frame-ancestors 'none'; base-uri 'none'; form-action 'none'");
            }))
            .exceptionHandling(e -> e
                // 未登录与无权限均以统一 JSON 结构返回,而非跳转登录页
                // 401 必须带真实 HTTP 状态码:前端 axios 只对 HTTP 401 触发 refresh token 自动续期,
                // 此前漏设状态码(默认 200)导致续期逻辑永不执行,用户每 2 小时被登出
                .authenticationEntryPoint((req, resp, ex) -> {
                    resp.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                    resp.setContentType(MediaType.APPLICATION_JSON_VALUE);
                    resp.setCharacterEncoding("UTF-8");
                    resp.getWriter().write(objectMapper.writeValueAsString(Result.fail(ResultCode.UNAUTHORIZED)));
                })
                .accessDeniedHandler((req, resp, ex) -> {
                    resp.setContentType(MediaType.APPLICATION_JSON_VALUE);
                    resp.setCharacterEncoding("UTF-8");
                    resp.getWriter().write(objectMapper.writeValueAsString(Result.fail(ResultCode.FORBIDDEN)));
                }))
            // 健康数据上报令牌(hk_...)先于 JWT 过滤器:JWT 解析不了 hk_ 令牌,
            // 由本过滤器构造最小权限 principal(只放行 /health/ingest 与 /health/ping)。
            // 注意顺序:必须先注册 JWT 过滤器,它才能作为 addFilterBefore 的锚点(自定义过滤器没注册前没有 order)
            .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
            .addFilterBefore(healthTokenFilter, JwtAuthenticationFilter.class)
            // OPS 角色白名单限制（放在 JWT 过滤器之后,认证完成后拦截）
            .addFilterAfter(opsAccessFilter, JwtAuthenticationFilter.class);
        return http.build();
    }
}
