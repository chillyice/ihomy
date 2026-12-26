package com.ihomy.security;

import com.ihomy.common.DictConst;
import com.ihomy.entity.SysUser;
import com.ihomy.mapper.SysRoleMapper;
import com.ihomy.mapper.SysUserMapper;
import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import tools.jackson.databind.ObjectMapper;

import java.lang.reflect.Field;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 桌面卡片令牌:type=WIDGET 的签发往返(30 天/角色家庭快照)与过滤器最小权限白名单
 * (只读日程/天气/纪念日/公开接口 + 唯一写例外 POST /reminder/{id}/toggle-done,
 * 控制器再强制只准勾今天;其余写接口与 /files 一律 401;禁用账号失效)。
 */
class WidgetTokenTest {

    private static final String SECRET = "ihomy-secret-key-test-0123456789abcdef0123456789abcdef";

    private JwtUtils jwtUtils;
    private SysUserMapper sysUserMapper;
    private SysRoleMapper sysRoleMapper;
    private JwtAuthenticationFilter filter;

    @BeforeEach
    void init() throws Exception {
        jwtUtils = new JwtUtils();
        set("secret", SECRET);
        set("accessExpire", 7200L);
        set("refreshExpire", 604800L);
        set("widgetExpire", 2592000L);
        jwtUtils.init();
        sysUserMapper = mock(SysUserMapper.class);
        sysRoleMapper = mock(SysRoleMapper.class);
        when(sysRoleMapper.selectRoleCodeByUserAndFamily(7L, 2L)).thenReturn("OWNER");
        filter = new JwtAuthenticationFilter(jwtUtils, sysUserMapper, sysRoleMapper, new AuthCookie(), new ObjectMapper());
    }

    private void set(String name, Object value) throws Exception {
        Field f = JwtUtils.class.getDeclaredField(name);
        f.setAccessible(true);
        f.set(jwtUtils, value);
    }

    private SysUser user(String status) {
        SysUser u = new SysUser();
        u.setId(7L);
        u.setUsername("widgeter");
        u.setFamilyId(2L);
        u.setStatus(status);
        return u;
    }

    // ---------------------------------------------------------------- 签发往返

    @Test
    void widgetTokenCarriesRoleFamilyAndThirtyDayExpiry() {
        String token = jwtUtils.generateWidgetToken(7L, "widgeter", "OWNER", 2L);
        Claims c = jwtUtils.parse(token);
        assertThat(c.get("type", String.class)).isEqualTo("WIDGET");
        assertThat(c.getSubject()).isEqualTo("7");
        assertThat(c.get("role", String.class)).isEqualTo("OWNER");
        assertThat(c.get("familyId", Long.class)).isEqualTo(2L);
        long ttl = c.getExpiration().getTime() - System.currentTimeMillis();
        assertThat(ttl).isBetween(29L * 24 * 3600 * 1000, 30L * 24 * 3600 * 1000);
        assertThat(jwtUtils.isValid(token)).isTrue();
    }

    // ---------------------------------------------------------------- 过滤器白名单

    private MockHttpServletRequest request(String method, String path) {
        MockHttpServletRequest req = new MockHttpServletRequest(method, path);
        req.setServletPath(path);
        req.setRequestURI("/api" + path);
        return req;
    }

    private MockHttpServletResponse run(MockHttpServletRequest req, String token) throws Exception {
        MockHttpServletResponse res = new MockHttpServletResponse();
        req.addHeader("Authorization", "Bearer " + token);
        filter.doFilter(req, res, mock(FilterChain.class));
        return res;
    }

    @Test
    void widgetTokenAllowedOnWhitelistedRead() throws Exception {
        String token = jwtUtils.generateWidgetToken(7L, "widgeter", "OWNER", 2L);
        when(sysUserMapper.selectById(7L)).thenReturn(user(DictConst.USER_ACTIVE));

        run(request("GET", "/schedule/occurrences"), token);

        var auth = SecurityContextHolder.getContext().getAuthentication();
        assertThat(auth).isNotNull();
        LoginUser lu = (LoginUser) auth.getPrincipal();
        assertThat(lu.getUserId()).isEqualTo(7L);
        assertThat(lu.getFamilyId()).isEqualTo(2L);
        SecurityContextHolder.clearContext();
    }

    @Test
    void widgetTokenAllowedOnUnreadCountEndpoints() throws Exception {
        String token = jwtUtils.generateWidgetToken(7L, "widgeter", "OWNER", 2L);
        when(sysUserMapper.selectById(7L)).thenReturn(user(DictConst.USER_ACTIVE));

        run(request("GET", "/notification/unread-count"), token);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNotNull();
        SecurityContextHolder.clearContext();

        run(request("GET", "/chat/unread"), token);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNotNull();
        SecurityContextHolder.clearContext();
    }

    @Test
    void widgetTokenRejectedOnNotificationBody() throws Exception {
        String token = jwtUtils.generateWidgetToken(7L, "widgeter", "OWNER", 2L);
        // 只放行计数,通知正文/聊天历史仍须 401(白名单必须精确到路径)
        assertThat(run(request("GET", "/notification/list"), token).getStatus()).isEqualTo(401);
        assertThat(run(request("GET", "/chat/history"), token).getStatus()).isEqualTo(401);
    }

    @Test
    void widgetTokenAllowedOnToggleDonePathOnly() throws Exception {
        String token = jwtUtils.generateWidgetToken(7L, "widgeter", "OWNER", 2L);
        when(sysUserMapper.selectById(7L)).thenReturn(user(DictConst.USER_ACTIVE));

        // 唯一写例外:精确路径放行,并标记 WIDGET 令牌供控制器收紧到「只准勾今天」
        MockHttpServletRequest req = request("POST", "/reminder/5/toggle-done");
        run(req, token);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNotNull();
        assertThat(req.getAttribute(SecurityHelper.WIDGET_TOKEN_ATTR)).isEqualTo(Boolean.TRUE);
        SecurityContextHolder.clearContext();

        // 路径变体与其它写接口仍拒绝
        assertThat(run(request("POST", "/reminder/5/toggle-done/extra"), token).getStatus()).isEqualTo(401);
        assertThat(run(request("POST", "/reminder/5"), token).getStatus()).isEqualTo(401);
        assertThat(run(request("POST", "/plan"), token).getStatus()).isEqualTo(401);
    }

    @Test
    void widgetTokenRejectedOnWrite() throws Exception {
        String token = jwtUtils.generateWidgetToken(7L, "widgeter", "OWNER", 2L);
        MockHttpServletResponse res = run(request("POST", "/plan"), token);
        assertThat(res.getStatus()).isEqualTo(401);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void widgetTokenRejectedOnFilesAndOffWhitelistPaths() throws Exception {
        String token = jwtUtils.generateWidgetToken(7L, "widgeter", "OWNER", 2L);
        assertThat(run(request("GET", "/files/pictures/a.jpg"), token).getStatus()).isEqualTo(401);
        assertThat(run(request("GET", "/profile"), token).getStatus()).isEqualTo(401);
    }

    @Test
    void widgetTokenFailsForDisabledUser() throws Exception {
        String token = jwtUtils.generateWidgetToken(7L, "widgeter", "OWNER", 2L);
        when(sysUserMapper.selectById(7L)).thenReturn(user(DictConst.USER_DISABLED));

        assertThat(run(request("GET", "/schedule/occurrences"), token).getStatus()).isEqualTo(401);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void checksRoleForBoundFamilyOnEveryWidgetRead() throws Exception {
        String token = jwtUtils.generateWidgetToken(7L, "widgeter", "OWNER", 3L);
        when(sysUserMapper.selectById(7L)).thenReturn(user(DictConst.USER_ACTIVE));
        when(sysRoleMapper.selectRoleCodeByUserAndFamily(7L, 3L)).thenReturn("MEMBER", (String) null);
        try {
            MockHttpServletResponse allowed = run(request("GET", "/book/summary"), token);
            assertThat(allowed.getHeader("Set-Cookie")).isNull();
            var auth = SecurityContextHolder.getContext().getAuthentication();
            LoginUser user = (LoginUser) auth.getPrincipal();
            assertThat(user.getFamilyId()).isEqualTo(3L);
            assertThat(user.getRole()).isEqualTo("MEMBER");
        } finally {
            SecurityContextHolder.clearContext();
        }
        assertThat(run(request("GET", "/book/summary"), token).getStatus()).isEqualTo(401);
        assertThat(run(request("GET", "/book/list"), token).getStatus()).isEqualTo(401);
        assertThat(run(request("POST", "/reminder/5/toggle-done"), token).getStatus()).isEqualTo(401);
    }

    @Test
    void legacyWidgetWithoutFamilyChecksPrimaryMembershipAndPasswordState() throws Exception {
        String token = jwtUtils.generateWidgetToken(7L, "widgeter", "OWNER", null);
        SysUser user = user(DictConst.USER_ACTIVE);
        when(sysUserMapper.selectById(7L)).thenReturn(user);
        try {
            run(request("GET", "/schedule/occurrences"), token);
            var auth = SecurityContextHolder.getContext().getAuthentication();
            assertThat(((LoginUser) auth.getPrincipal()).getFamilyId()).isEqualTo(2L);
        } finally {
            SecurityContextHolder.clearContext();
        }
        user.setMustChangePassword(1);
        assertThat(run(request("GET", "/schedule/occurrences"), token).getStatus()).isEqualTo(401);
    }
}
