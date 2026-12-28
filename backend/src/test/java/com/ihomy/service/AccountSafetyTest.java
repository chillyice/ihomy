package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.entity.SysUser;
import com.ihomy.mapper.StoreCaseMapper;
import com.ihomy.mapper.StoreCaseMapper.Entry;
import com.ihomy.mapper.StoreCaseMapper.Member;
import com.ihomy.mapper.StorePrivacyMapper;
import com.ihomy.mapper.SysUserMapper;
import com.ihomy.security.SecurityHelper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;
import tools.jackson.databind.ObjectMapper;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.HashSet;
import java.util.List;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AccountSafetyTest {
    private final StorePrivacyMapper privacy = mock(StorePrivacyMapper.class);
    private final StoreCaseMapper cases = mock(StoreCaseMapper.class);
    private final SysUserMapper users = mock(SysUserMapper.class);
    private final SecurityHelper security = mock(SecurityHelper.class);
    private final PasswordEncoder passwords = mock(PasswordEncoder.class);
    private final ObjectMapper json = new ObjectMapper();
    private final StoreAccountService accounts = new StoreAccountService(privacy, cases, users, security,
            passwords, mock(AuthGuardService.class), json, null, null);
    private final String receipt = "a".repeat(64);

    @BeforeEach void fixture() {
        when(security.currentUserId()).thenReturn(10L);
        when(cases.lockUser(10)).thenReturn(10L);
        var user = new SysUser();
        user.setPassword("fixture");
        when(users.selectById(10L)).thenReturn(user);
        when(passwords.matches("correct","fixture")).thenReturn(true);
    }

    @Test void queueWithoutReviewerButNeverAutoErase() {
        String plan = accounts.preview().get("version").toString();
        assertThrows(BizException.class, () -> accounts.request("wrong", plan, receipt));
        assertThrows(BizException.class, () -> accounts.request("correct", "stale", receipt));
        accounts.request("correct", plan, receipt);
        String note = StoreAccountService.digest(receipt) + ":" + plan;
        verify(cases).save(new Entry(0,"DELETION",0,10,0,"PENDING",note));
        var pending = new Entry(5,"DELETION",0,10,0,"PENDING",note);
        when(cases.mine(10,0)).thenReturn(List.of(pending));
        when(cases.lock(5)).thenReturn(pending);
        accounts.request("correct", plan, receipt);
        verify(cases, times(1)).save(any());
        assertThrows(BizException.class, () -> accounts.request("correct", plan, "b".repeat(64)));
        assertThrows(BizException.class, () -> accounts.execute(pending));
        verify(privacy, never()).erase(anyLong());
    }

    @Test void receiptOfAnotherAccountCannotStandInForMyRequest() {
        String plan = accounts.preview().get("version").toString();
        when(privacy.receipt(StoreAccountService.digest(receipt))).thenReturn("PENDING");
        assertThrows(BizException.class, () -> accounts.request("correct", plan, receipt));
        verify(cases, never()).save(any());
    }

    @Test void guardianAndConsentMustBothBelongToCurrentFamily() {
        Member parent = new Member(10,"p","OWNER",false,true);
        Member child = new Member(11,"c","CHILD",true,false);
        var consent = new Entry(1,"CONSENT",30,11,0,"ACTIVE",StoreService.VERSION);
        var grant = new Entry(2,"GUARDIAN",30,10,11,"APPROVED",StoreService.VERSION);
        var family = List.of(parent,child);
        var records = List.of(consent,grant);
        assertTrue(new StoreService.Context(11,30,child,family,records).open());
        assertFalse(new StoreService.Context(11,31,child,family,records).open());
        var other = new Entry(3,"CONSENT",31,11,0,"ACTIVE",StoreService.VERSION);
        assertFalse(new StoreService.Context(11,31,child,family,List.of(other,grant)).open());
        assertFalse(new StoreService.Context(11,30,child,List.of(child),records).open());
        assertFalse(new StoreService.Context(11,30,child,family,List.of(grant)).open());
    }

    @Test void exportedManifestMatchesZipAndUsesOnlyCurrentAccount() throws Exception {
        org.springframework.test.util.ReflectionTestUtils.setField(accounts,"dedicated",true);
        var bytes = new ByteArrayOutputStream();
        accounts.export("correct",bytes);
        var actual = new HashSet<String>();
        try (var zip = new ZipInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                var node = json.readTree(zip.readAllBytes());
                if (entry.getName().equals("manifest.json")) {
                    assertEquals("DEDICATED",node.get("scope").asText());
                    assertTrue(node.get("allLocalPhotosPresent").asBoolean());
                    for (var section : node.get("sections")) assertTrue(actual.remove(section.asText()+".json"));
                    assertTrue(actual.isEmpty());
                    assertNull(zip.getNextEntry());
                    verify(privacy,never()).rows(eq(11L),anyString());
                    return;
                }
                assertTrue(actual.add(entry.getName()));
            }
        }
        fail("Missing final manifest");
    }
}
