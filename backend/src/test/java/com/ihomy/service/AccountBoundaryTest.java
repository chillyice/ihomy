package com.ihomy.service;

import com.ihomy.config.AccountBoundary;
import com.ihomy.security.LoginUser;
import com.ihomy.security.OpsAccessFilter;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import com.ihomy.security.SecurityHelper;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AccountBoundaryTest {
    private final SecurityHelper security=mock(SecurityHelper.class);
    private final PrivacyAgreement privacy=mock(PrivacyAgreement.class);
    private final AccountBoundary gate=new AccountBoundary(security,privacy,new ObjectMapper());

    private int request(String path) throws Exception {
        var request=new MockHttpServletRequest();
        request.setServletPath(path);
        var response=new MockHttpServletResponse();
        boolean allowed=gate.preHandle(request,response,this);
        if (!allowed && response.getStatus()==403) assertTrue(response.getContentAsString().matches("(?s).*4032[12].*"));
        return allowed ? 200 : response.getStatus();
    }

    @Test void pureOpsCanReachReviewButCannotBrowseHouseholdContent() throws Exception {
        var roles=mock(com.ihomy.mapper.SysRoleMapper.class);
        when(roles.countOpsRole(11L)).thenReturn(1);
        var filter=new OpsAccessFilter(new ObjectMapper(),roles);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new LoginUser(11L,"ops","OPS",12L),null,java.util.List.of()));
        try {
            for (String path : new String[]{"/store/agreement","/store/profile","/public/store/policy","/store/inbox","/store/review/1",
                    "/store/home","/store/albums/4","/album/list","/store/invite/MEMBER"}) {
                var response=new MockHttpServletResponse();
                filter.doFilter(new MockHttpServletRequest("GET","/api"+path),response,new org.springframework.mock.web.MockFilterChain());
                assertEquals(path.matches("/store/(agreement|profile|inbox|review/1)|/public/store/policy") ? 200 : 403,response.getStatus());
            }
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test void missingAgreementBlocksBusinessAndFamilyActions() throws Exception {
        when(security.current()).thenReturn(new LoginUser(14L,"user","MEMBER",20L));
        when(privacy.accessState(14,20L)).thenReturn("PRIVACY");
        for (String route : new String[]{"/store/profile","/store/actions","/album/list","/auth/family/switch"})
            assertEquals(403,request(route));
        for (String route : new String[]{"/public/store/policy","/store/agreement","/auth/logout","/auth/refresh","/profile/password"})
            assertEquals(200,request(route));
        org.springframework.test.util.ReflectionTestUtils.setField(gate,"dedicated",true);
        assertEquals(403,request("/store/home"));
        assertEquals(200,request("/store/agreement"));
    }

    @Test void noLoginNeededForTermsOrReceipt() throws Exception {
        assertEquals(200,request("/public/store/policy"));
        assertEquals(200,request("/public/store/receipt"));
        verifyNoInteractions(privacy);
    }

    @Test void selfServiceSurvivesRestrictionButNotAccountErasure() throws Exception {
        when(security.current()).thenReturn(new LoginUser(14L,"user","MEMBER",20L));
        for (String state : new String[]{"GUARDIAN","SUSPENDED"}) {
            when(privacy.accessState(14,20L)).thenReturn(state);
            for (String path : new String[]{"/store/profile","/store/code","/store/appeal","/store/preview","/auth/logout"})
                assertEquals(200,request(path));
            for (String path : new String[]{"/album/list","/store/review/3","/health/ingest","/store/inbox","/auth/join"})
                assertEquals(403,request(path));
        }
        when(privacy.accessState(14,20L)).thenReturn("ACTIVE",(String)null);
        assertEquals(200,request("/album/list"));
        assertEquals(401,request("/store/profile"));
        assertEquals(401,request("/home/feed"));
    }
}
