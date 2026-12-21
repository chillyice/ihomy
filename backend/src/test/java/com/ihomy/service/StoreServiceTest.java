package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.entity.SysUser;
import com.ihomy.mapper.StoreCaseMapper;
import com.ihomy.mapper.StoreCaseMapper.Entry;
import com.ihomy.mapper.StoreCaseMapper.Member;
import com.ihomy.mapper.SysUserMapper;
import com.ihomy.security.LoginUser;
import com.ihomy.security.SecurityHelper;
import com.ihomy.service.backup.BackupTableSpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class StoreServiceTest {
    private final StoreCaseMapper db = mock(StoreCaseMapper.class);
    private final SecurityHelper security = mock(SecurityHelper.class);
    private final SysUserMapper users = mock(SysUserMapper.class);
    private final PasswordEncoder passwords = mock(PasswordEncoder.class);
    private final StoreService store = new StoreService(db,security,users,passwords,null,null,null,null);
    private final Member owner = new Member(1,"A","OWNER",false,true);
    private final Member member = new Member(2,"B","MEMBER",false,true);
    private final Member child = new Member(3,"C","CHILD",true,false);
    private final String version = StoreService.VERSION;

    private Entry active(String kind, long u) {
        return new Entry(1,kind,11,u,0,"ACTIVE",version);
    }

    private void as(long u) {
        LoginUser login = mock(LoginUser.class);
        when(login.getUserId()).thenReturn(u);
        when(login.getFamilyId()).thenReturn(11L);
        when(security.current()).thenReturn(login);
        when(db.lockUser(u)).thenReturn(u);
        when(db.mine(u,11)).thenReturn(List.of(active("CONSENT",u),active("ADULT",u)));
    }

    @BeforeEach void setup() {
        when(db.members(11)).thenReturn(List.of(owner,member,child));
        as(1);
    }

    private void act(String action,long target) {
        store.act(new StoreService.Command(action,target,version,null));
    }

    @Test void foreignOrSelfBlocked() {
        for (String action : List.of("BLOCK","REPORT","GUARDIAN","OFFER")) {
            assertThrows(BizException.class,() -> act(action,9));
            assertThrows(BizException.class,() -> act(action,1));
        }
        verify(db,never()).save(any());
    }

    @Test void householdOwnerCannotReadReportsOrApproveGuardians() {
        assertThrows(BizException.class,() -> store.queue("REPORT"));
        assertThrows(BizException.class,() -> store.review(9,"APPROVED"));
        assertNull(BackupTableSpec.familyFilter("sys_store_case",Set.of("family_id")));
    }

    @Test void noChildOrStaleConsentBypass() {
        as(3);
        assertThrows(BizException.class,store::home);
        var grant = new Entry(4,"GUARDIAN",11,1,3,"APPROVED",version);
        when(db.mine(3,11)).thenReturn(List.of(active("CONSENT",3),grant));
        assertEquals(true,store.profile().get("open"));
        when(db.members(11)).thenReturn(List.of(member,child));
        assertEquals(false,store.profile().get("open"));
        when(db.members(11)).thenReturn(List.of(owner,member,child));
        when(db.mine(3,11)).thenReturn(List.of(active("CONSENT",3)));
        assertEquals(false,store.profile().get("open"));
    }

    @Test void suspensionDeniesContent() {
        when(db.mine(1,11)).thenReturn(List.of(active("CONSENT",1),active("ADULT",1),active("SUSPEND",1)));
        assertThrows(BizException.class,store::home);
        assertThrows(BizException.class,() -> store.photos(5));
    }

    @Test void offersRequireCurrentQualifiedRecipient() {
        assertThrows(BizException.class,() -> act("OFFER",3));
        act("OFFER",2);
        verify(db).cancelOffers(1,11);
        when(db.lock(8)).thenReturn(new Entry(8,"OFFER",11,1,2,"PENDING",version));
        assertThrows(BizException.class,() -> act("ACCEPT",8));
        as(2);
        act("ACCEPT",8);
        verify(db).transition(8,"ACCEPTED");
        when(db.lock(8)).thenReturn(null);
        assertThrows(BizException.class,() -> act("ACCEPT",8));
    }

    @Test void passwordRequiredAndCannotTargetAnotherAccount() {
        SysUser user = mock(SysUser.class);
        when(users.selectById(1L)).thenReturn(user);
        when(user.getPassword()).thenReturn("hash");
        assertThrows(BizException.class,() -> act("DELETE",2));
        when(passwords.matches("test","hash")).thenReturn(true);
        var cmd = new StoreService.Command("DELETE",2L,null,"test");
        store.act(cmd);
        store.act(cmd);
        verify(db,times(2)).save(new Entry(0,"DELETION",0,1,0,"PENDING",version));
        act("WITHDRAW",2);
        verify(db).cancelOffers(1,0);
    }
}
