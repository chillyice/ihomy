package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.common.ResultCode;
import com.ihomy.dto.TouchDTO.*;
import com.ihomy.entity.TouchTag;
import com.ihomy.mapper.TouchTagMapper;
import com.ihomy.security.LoginUser;
import com.ihomy.service.access.ViewerScope;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.ObjectMapper;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class TouchServiceTest {
    private static final String CODE = "Qwerty1234567890_ab-CD";
    private final LoginUser member = new LoginUser(31L, "fixture", "MEMBER", 8L);
    private final LoginUser owner = new LoginUser(13L, "fixture", "OWNER", 8L);
    private final TouchTagMapper mapper = mock(TouchTagMapper.class);
    private final TouchCatalog catalog = mock(TouchCatalog.class);
    private final ObjectMapper json = new ObjectMapper();
    private final TouchService tags = new TouchService(mapper, catalog, json);
    private final TouchTag row = new TouchTag();
    private final Ref ref = new Ref(Kind.RECIPE, "17", "COOK");
    private final List<Entry> entries = List.of(new Entry(ref, new Choice(Kind.RECIPE, "17", "Test", null, null, null)));

    @BeforeEach
    void seed() {
        row.setCode(CODE);
        row.setRevision(3);
        row.setCreatedBy(31L);
        row.setFamilyId(8L);
        row.setTitle("Kitchen");
        row.setNote("Note");
        row.setEnabled(true);
        row.setPayload(json.writeValueAsString(List.of(ref)));
        row.setRecent("[121,120]");
        when(mapper.find(8L, CODE)).thenReturn(row);
        when(mapper.replace(row)).thenReturn(1);
        when(mapper.visit(8, CODE, 3)).thenReturn(1);
        when(catalog.entries(any(), eq(List.of(ref)), anyBoolean())).thenReturn(entries);
    }

    private Draft draft(String code, long revision) {
        return new Draft(8, code, revision, "  Recipes  ", "", 2, "🍅", -1, true, List.of(ref));
    }

    @Test
    void newTagsStoreRandomCodeAndReferencesOnly() {
        when(mapper.create(any())).thenReturn(1);
        Card card = tags.save(member, draft(null, 0));
        assertEquals(1, card.revision());
        assertTrue(card.code().matches(com.ihomy.dto.TouchDTO.CODE));
        assertNotEquals(card.code(), tags.save(member, draft(null, 0)).code());
        ArgumentCaptor<TouchTag> rows = ArgumentCaptor.forClass(TouchTag.class);
        verify(mapper, times(2)).create(rows.capture());
        TouchTag created = rows.getAllValues().getFirst();
        assertEquals("Recipes", created.getTitle());
        assertEquals(31L, created.getCreatedBy());
        assertEquals(8L, created.getFamilyId());
        assertFalse(created.getPayload().contains("Test"));
        assertArrayEquals(new Ref[]{ref}, json.readValue(created.getPayload(), Ref[].class));
    }

    @Test
    void changingBindingKeepsLinkAndChecksRevision() {
        assertThrows(BizException.class, () -> tags.save(member, draft(CODE, 2)));
        Card saved = tags.save(member, draft(CODE, 3));
        assertEquals(4, saved.revision());
        assertEquals(CODE, saved.code());
        verify(mapper).replace(row);
    }

    @Test
    void onlyCreatorMayManageEvenWhenAnotherMemberIsOwner() {
        assertThrows(BizException.class, () -> tags.manage(owner, CODE));
        assertThrows(BizException.class, () -> tags.change(owner, new Command(8, CODE, 3, Change.DELETE)));
        assertThrows(BizException.class, () -> tags.save(owner, draft(CODE, 3)));
        assertEquals(entries, tags.open(owner, new Scan(CODE, null), true).targets());
        verify(catalog).entries(ViewerScope.of(13L, 8L, true), List.of(ref), false);
        verify(mapper, never()).replace(any());
    }

    @Test
    void switchedFamilyGuestOpsOrChildCannotManage() {
        for (String role : List.of("CHILD", "GUEST", "OPS")) {
            LoginUser user = new LoginUser(31L, "fixture", role, 8L);
            assertThrows(BizException.class, () -> tags.save(user, draft(null, 0)));
        }
        assertThrows(BizException.class, () -> tags.mine(null, "", null));
        assertThrows(BizException.class, () -> tags.mine(new LoginUser(31L, "ops", "OPS", null), "", null));
        assertThrows(BizException.class, () -> tags.change(member, new Command(10, CODE, 3, Change.ENABLE)));
        assertThrows(BizException.class, () -> tags.open(new LoginUser(31L, "fixture", "OWNER", 7L), new Scan(CODE, null), true));
        verify(mapper, never()).replace(any());
    }

    @Test
    void pauseAndUnbindInvalidateEveryCopy() {
        tags.change(member, new Command(8, CODE, 3, Change.DISABLE));
        assertFalse(row.isEnabled());
        assertThrows(BizException.class, () -> tags.open(member, new Scan(CODE, null), true));
        tags.change(member, new Command(8, CODE, 3, Change.ENABLE));
        assertTrue(row.isEnabled());
        tags.change(member, new Command(8, CODE, 3, Change.UNBIND));
        assertFalse(row.isEnabled());
        assertEquals("[]", row.getPayload());
        assertEquals("", row.getNote());
        assertThrows(BizException.class, () -> tags.change(member, new Command(8, CODE, 3, Change.ENABLE)));
        verify(mapper, never()).visit(anyLong(), anyString(), anyLong());
    }

    @Test
    void staleDeliveryAndRevocationDoNotIncrementUsage() {
        assertThrows(BizException.class, () -> tags.open(member, new Scan(CODE, 2L), true));
        when(catalog.entries(any(), anyList(), eq(false))).thenThrow(new BizException(ResultCode.NOT_FOUND));
        assertThrows(BizException.class, () -> tags.open(member, new Scan(CODE, null), true));
        assertDoesNotThrow(() -> tags.manage(member, CODE));
        verify(mapper, never()).visit(anyLong(), anyString(), anyLong());
    }

    @Test
    void concurrentEditFailsClosedAndDoesNotRedirectToOldContent() {
        when(mapper.replace(any())).thenReturn(0);
        when(mapper.visit(8, CODE, 3)).thenReturn(0);
        assertThrows(BizException.class, () -> tags.open(member, new Scan(CODE, null), true));
        assertThrows(BizException.class, () -> tags.save(member, draft(CODE, 3)));
    }

    @Test
    void preflightDoesNotCountAsVisit() {
        tags.open(member, new Scan(CODE, 3L), false);
        tags.manage(member, CODE);
        verify(mapper, never()).visit(anyLong(), anyString(), anyLong());
    }

    @Test
    void messageAndCoverMustMatchTheDraft() {
        for (Draft invalid : List.of(
                new Draft(8, null, 0, "x", " ", 0, "", -1, true, List.of(new Ref(Kind.MESSAGE, null, "OPEN"))),
                new Draft(8, null, 0, "x", "", 0, "", 1, true, List.of(ref)), draft(CODE, 0), draft(null, 2))) {
            assertThrows(BizException.class, () -> tags.save(member, invalid));
        }
    }
}
