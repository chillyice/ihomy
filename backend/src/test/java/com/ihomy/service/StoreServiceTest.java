package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.mapper.StoreCaseMapper;
import com.ihomy.mapper.StoreCaseMapper.Entry;
import com.ihomy.mapper.StoreCaseMapper.Member;
import com.ihomy.security.LoginUser;
import com.ihomy.security.SecurityHelper;
import com.ihomy.service.backup.BackupTableSpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class StoreServiceTest {
    private final StoreCaseMapper db = mock(StoreCaseMapper.class);
    private final SecurityHelper security = mock(SecurityHelper.class);
    private final com.ihomy.mapper.StorePrivacyMapper privacy = mock(com.ihomy.mapper.StorePrivacyMapper.class);
    private final ChatService chat = mock(ChatService.class);
    private final StoreService store = new StoreService(db,security,null,null,null,null,privacy,mock(StoreAccountService.class),chat);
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

    @Test void messageReportBindsSessionAndOnlyKeepsReasonAndLocator() {
        var cmd = new StoreService.Command("REPORT_MESSAGE",9L,"PRIVACY:DM:101:1:11",null);
        store.act(cmd);
        verify(chat).verifyReport(MessageReport.parse(cmd.note()),9L);
        verify(privacy).record(eq("REPORT"),eq(1L),eq(11L),eq(9L),anyLong(),eq("PENDING"),eq("PRIVACY:DM:101"));
        when(db.mine(1,11)).thenReturn(List.of(active("CONSENT",1),active("ADULT",1),
                new Entry(50,"REPORT",11,1,9,"PENDING","PRIVACY:DM:101")));
        assertThrows(BizException.class, () -> store.act(cmd));
        verifyNoMoreInteractions(privacy);
    }

    @Test void staleOrMalformedReportDoesNotReachMessages() {
        for (String value : List.of("ABUSE:DM:1:2:11","ABUSE:ROOM:7:1:22","ABUSE:ROOM:0:1:11",
                "ABUSE:ROOM:1:1:11:other","OTHER:DM:2:1:11","SPAM:BAD:2:1:11","SPAM:DM:999999999999999999999:1:11")) {
            assertThrows(BizException.class, () -> store.act(new StoreService.Command("REPORT_MESSAGE",2L,value,null)));
        }
        assertThrows(BizException.class, () -> store.act(new StoreService.Command("REPORT_MESSAGE",1L,"HARM:DM:12:1:11",null)));
        when(db.mine(1,11)).thenReturn(List.of());
        assertThrows(BizException.class, () -> store.act(new StoreService.Command("REPORT_MESSAGE",2L,"HARM:DM:12:1:11",null)));
        verifyNoInteractions(chat,privacy);
    }

    @Test void legacyReportAndReviewerProjection() {
        store.act(new StoreService.Command("REPORT",2L,"SPAM",null));
        verify(privacy).record(eq("REPORT"),eq(1L),eq(11L),eq(2L),anyLong(),eq("PENDING"),eq("SPAM"));
        var row = java.util.Map.<String,Object>of("kind","REPORT","actor",1L,"subject",2L,
                "applicant","A","note","HARM:ROOM:9007199254740993");
        var safe = MessageReport.reviewRow(row,3);
        org.junit.jupiter.api.Assertions.assertEquals("9007199254740993",safe.get("messageRef"));
        org.junit.jupiter.api.Assertions.assertEquals("ROOM",safe.get("messageChannel"));
        org.junit.jupiter.api.Assertions.assertEquals("HARM",safe.get("note"));
        var conflict = MessageReport.reviewRow(row,2);
        org.junit.jupiter.api.Assertions.assertFalse(conflict.containsKey("messageRef") || conflict.containsKey("actor")
                || conflict.containsKey("applicant"));
    }

    @Test void foreignOrSelfBlocked() {
        for (String action : List.of("BLOCK","REPORT","GUARDIAN","OFFER")) {
            assertThrows(BizException.class,() -> act(action,9));
            assertThrows(BizException.class,() -> act(action,1));
        }
        verify(db,never()).save(any());
    }

    @Test void noPrivateReportsInHouseholdBackup() {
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

    @Test void withdrawalKeepsReceiptAndRechecksTheLockedState() {
        var pending=new Entry(19,"DELETION",0,1,0,"PENDING","digest");
        when(db.mine(1,11)).thenReturn(List.of(pending));
        when(db.lock(19)).thenReturn(pending,new Entry(19,"DELETION",0,1,0,"DECLINED","digest"));
        act("WITHDRAW",0);
        verify(db).transition(19,"CANCELLED");
        verify(db,never()).save(any());
        assertThrows(BizException.class,()->act("WITHDRAW",0));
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

    @Test void legacyDeleteAndUnverifiedGuardianCommandsAreClosed() {
        as(1);
        assertThrows(BizException.class,() -> act("DELETE",2));
        assertThrows(BizException.class,() -> act("GUARDIAN",3));
        verify(db,never()).save(any());
    }
}
