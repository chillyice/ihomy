package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.config.StoreBoundary;
import com.ihomy.entity.SysUser;
import com.ihomy.mapper.StorePrivacyMapper;
import com.ihomy.mapper.SysUserMapper;
import com.ihomy.security.LoginUser;
import com.ihomy.security.SecurityHelper;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class StoreBoundaryTest {
    private final SecurityHelper security=mock(SecurityHelper.class);
    private final SysUserMapper users=mock(SysUserMapper.class);
    private final StoreService store=mock(StoreService.class);
    private final StorePrivacyMapper privacy=mock(StorePrivacyMapper.class);
    private final PrivacyAgreement agreement=mock(PrivacyAgreement.class);
    private final StoreBoundary boundary=new StoreBoundary(security,users,store,privacy,null,null,agreement);
    private final LoginUser login=new LoginUser(701L,"qa","OWNER",811L);

    private boolean request(String method,String path) {
        var req=new MockHttpServletRequest(method,path);
        req.setServletPath(path);
        return boundary.preHandle(req,new MockHttpServletResponse(),this);
    }

    @Test void accessSnapshotCannotSurviveErasure() {
        when(security.current()).thenReturn(login);
        assertThrows(BizException.class,()->request("GET","/store/profile"));
        assertThrows(BizException.class,()->request("POST","/task"));
        assertThrows(BizException.class,()->request("GET","/files/pictures/a.jpg"));
        verifyNoInteractions(privacy);
    }

    @Test void storeOnlyRoutesAndMediaRequireCurrentPermission() {
        var u=new SysUser();
        u.setStatus("ACTIVE");
        when(security.current()).thenReturn(login);
        when(users.selectById(701L)).thenReturn(u);
        assertTrue(request("POST","/task"));
        verify(store).requireOpen();
        assertThrows(BizException.class,()->request("GET","/album/list"));
        assertThrows(BizException.class,()->request("POST","/auth/register"));
        assertThrows(BizException.class,()->request("GET","/ws/chat"));
        when(store.canRead(login)).thenReturn(true);
        assertThrows(BizException.class,()->request("GET","/files/pictures/a.jpg"));
        when(privacy.readable(701,811,"/files/pictures/a.jpg")).thenReturn(true);
        assertThrows(BizException.class,()->request("GET","/files/pictures/a.jpg"));
        when(agreement.accepted(701)).thenReturn(true);
        assertTrue(request("GET","/files/pictures/a.jpg"));
    }

    @Test void onlyScopedPublicEntryIsAllowed() {
        assertTrue(request("GET","/public/store/policy"));
        assertTrue(request("POST","/public/store/receipt"));
        assertThrows(BizException.class,()->request("GET","/store/inbox"));
        assertThrows(BizException.class,()->request("GET","/public/home"));
    }
}
