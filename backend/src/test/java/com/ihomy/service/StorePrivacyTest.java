package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.mapper.StoreCaseMapper;
import com.ihomy.mapper.StoreCaseMapper.Entry;
import com.ihomy.mapper.StoreCaseMapper.Member;
import com.ihomy.mapper.StorePrivacyMapper;
import com.ihomy.security.SecurityHelper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class StorePrivacyTest {
    private final StorePrivacyMapper privacy=mock(StorePrivacyMapper.class);
    private final StoreCaseMapper cases=mock(StoreCaseMapper.class);
    private final StoreAccountService accounts=mock(StoreAccountService.class);
    private final StoreService store=mock(StoreService.class);
    private final SecurityHelper security=mock(SecurityHelper.class);
    private final StringRedisTemplate redis=mock(StringRedisTemplate.class);
    private final StoreReviewService review=new StoreReviewService(privacy,cases,accounts,store,
            mock(AuthGuardService.class),null,security,null,redis);
    private final String version=StoreService.VERSION;
    private final Member adult=new Member(10,"parent","OWNER",false,true);
    private final Member child=new Member(11,"kid","CHILD",true,false);

    private Entry active(String kind,long id) {
        return new Entry(1,kind,30,id,0,"ACTIVE",version);
    }

    @BeforeEach void setup() {
        when(security.currentUserId()).thenReturn(10L);
        when(cases.ops(10)).thenReturn(true);
        var context=new StoreService.Context(10,30,adult,List.of(adult,child),
                List.of(active("CONSENT",10),active("ADULT",10)));
        when(store.context(true)).thenReturn(context);
    }

    @Test void messageReferenceOnlyForIndependentActiveReviewer() {
        var row = java.util.Map.<String,Object>of("id",50L,"kind","REPORT","actor",11L,"subject",12L,
                "applicant","member","note","PRIVACY:DM:711");
        when(privacy.inbox(0)).thenReturn(List.of(row));
        when(privacy.suspended(10)).thenReturn(false,true);
        var independent = review.inbox(0).getFirst();
        org.junit.jupiter.api.Assertions.assertEquals("711",independent.get("messageRef"));
        org.junit.jupiter.api.Assertions.assertEquals("PRIVACY",independent.get("note"));
        org.junit.jupiter.api.Assertions.assertFalse(review.inbox(0).getFirst().containsKey("messageRef"));
        when(security.currentUserId()).thenReturn(12L);
        when(cases.ops(12)).thenReturn(true);
        var involved = review.inbox(0).getFirst();
        org.junit.jupiter.api.Assertions.assertEquals(50L,involved.get("id"));
        org.junit.jupiter.api.Assertions.assertFalse(involved.containsKey("messageRef")
                || involved.containsKey("actor") || involved.containsKey("applicant"));
    }

    @Test void operatorCannotReviewOwnCaseAndOrdinaryOwnerCannotBrowse() {
        when(cases.lock(50)).thenReturn(new Entry(50,"REPORT",30,10,11,"PENDING","SPAM"));
        assertThrows(BizException.class,()->review.review(50,decision("RESOLVED")));
        when(cases.ops(10)).thenReturn(false);
        assertThrows(BizException.class,()->review.inbox(0));
        verify(privacy,never()).inbox(anyLong());
    }

    private StoreReviewService.Decision decision(String name) {
        return new StoreReviewService.Decision(name,"checked",null,null);
    }

    @Test void disciplineAndAppealAreBoundToOneReport() {
        when(cases.lock(50)).thenReturn(new Entry(50,"REPORT",30,12,11,"PENDING","SPAM"),
                new Entry(50,"REPORT",30,12,11,"SUSPENDED","SPAM"));
        when(cases.lockUser(11)).thenReturn(11L);
        review.review(50,decision("SUSPENDED"));
        verify(privacy).record("NOTICE",0,0,11,50,"SUSPENDED","checked");
        verify(privacy).record("SUSPEND",11,0,0,50,"ACTIVE",version);
        when(cases.lock(51)).thenReturn(new Entry(51,"APPEAL",30,11,0,"PENDING","50 context"));
        when(privacy.revoke(11,50)).thenReturn(1);
        review.review(51,decision("RESTORED"));
        verify(privacy).revoke(11,50);
        verify(cases).transition(50,"RESTORED");
    }

    @Test void proofRequiresCorrectChildFamilyPasswordAndOneTimeCode() {
        @SuppressWarnings("unchecked") ValueOperations<String,String> values=mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        when(cases.lockUser(11)).thenReturn(11L);
        when(cases.mine(11,30)).thenReturn(List.of(active("CONSENT",11)));
        when(privacy.ownerId(30)).thenReturn(10L);
        var proof=new StoreReviewService.Pair(11,"87654321","pw",version);
        when(values.getAndDelete("ihomy:store:pair:30:11"))
                .thenReturn(StoreAccountService.digest("87654321"),(String)null);
        review.pair(proof);
        assertThrows(BizException.class,()->review.pair(proof));
        assertThrows(BizException.class,()->review.pair(new StoreReviewService.Pair(13,"87654321","pw",version)));
        verify(accounts,times(2)).verify(10,"pw");
        verify(cases,times(1)).save(new Entry(0,"GUARDIAN",30,10,11,"APPROVED",version));
    }

    @Test void onlyDisposableReviewMemberMayQueueDeletion() {
        var service = new StoreAccountService(privacy,cases,null,security,null,null,null,null,
                new PrivacyAgreement(privacy,cases,false,"",0));
        when(security.currentUserId()).thenReturn(10L);
        when(cases.lockUser(10L)).thenReturn(10L);
        assertFalse(service.preview().containsKey("reviewDisposable"));
        service.bindReview(new com.ihomy.config.ReviewPlan(null, "review.example.invalid",
                java.util.UUID.randomUUID().toString(), 30, 10, 11, 12));
        assertEquals(false, service.preview().get("reviewDisposable"));
        assertThrows(BizException.class, () -> service.request("", "", ""));
        when(security.currentUserId()).thenReturn(12L);
        when(cases.lockUser(12L)).thenReturn(12L);
        assertEquals(true, service.preview().get("reviewDisposable"));
    }

    @Test void originalDatabaseAndMissingPrivacyConfigurationAreRejected() {
        var service=new StoreAccountService(privacy,cases,null,null,null,null,null,null,
                new PrivacyAgreement(privacy,cases,false,"",0));
        assertDoesNotThrow(service::validateDeployment);
        assertEquals(false,service.details().get("dedicated"));
        ReflectionTestUtils.setField(service,"dedicated",true);
        ReflectionTestUtils.setField(service,"database","ihomy");
        ReflectionTestUtils.setField(service,"region","test");
        ReflectionTestUtils.setField(service,"backupDays",30);
        assertThrows(IllegalStateException.class,service::validateDeployment);
        ReflectionTestUtils.setField(service,"database","ihomy_store_test");
        when(privacy.databaseName()).thenReturn("ihomy_store_test");
        assertDoesNotThrow(service::validateDeployment);
        ReflectionTestUtils.setField(service,"region","");
        assertThrows(IllegalStateException.class,service::validateDeployment);
    }
}
