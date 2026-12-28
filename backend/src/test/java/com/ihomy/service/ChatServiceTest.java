package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.entity.ChatMessage;
import com.ihomy.entity.ChatRead;
import com.ihomy.entity.SysUserRole;
import com.ihomy.mapper.ChatDmMessageMapper;
import com.ihomy.mapper.ChatMessageMapper;
import com.ihomy.mapper.ChatMessageMapper.UnreadRange;
import com.ihomy.mapper.ChatReadMapper;
import com.ihomy.mapper.FamilyMapper;
import com.ihomy.mapper.SysUserMapper;
import com.ihomy.mapper.SysUserRoleMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 聊天室房间准入与房间列表(Mockito 隔离数据库):
 * 本家直接放行、活跃亲友圈家庭放行、不连通/未绑定家庭一律 404;未读数仅统计当前房间已读游标之后的实际消息。
 */
@ExtendWith(MockitoExtension.class)
class ChatServiceTest {

    private static final Long USER = 7L;
    private static final Long FAMILY = 1L;
    private static final Long PEER_FAMILY = 2L;

    @Mock
    private ChatMessageMapper messageMapper;
    @Mock
    private ChatDmMessageMapper dmMapper;
    @Mock
    private ChatReadMapper readMapper;
    @Mock
    private SysUserMapper sysUserMapper;
    @Mock
    private SysUserRoleMapper sysUserRoleMapper;
    @Mock
    private FamilyMapper familyMapper;
    @Mock
    private CircleService circleService;

    @Mock private com.ihomy.mapper.StoreCaseMapper protections;
    @InjectMocks
    private ChatService service;

    @Test void receiverOptInPreventsInsertAndDoesNotAffectOtherDirections() {
        var chat = org.mockito.Mockito.spy(service);
        org.mockito.Mockito.doNothing().when(chat).requireCanChat(7L,8L);
        when(protections.communicationDenied(8L,7L,"DM_DENY")).thenReturn(true);
        assertThatThrownBy(() -> chat.sendDm(7L,8L,"TEXT","hi",null)).hasMessage("BAD_TARGET");
        org.mockito.Mockito.verifyNoInteractions(dmMapper);
        assertThat(chat.declinesCall(8L,7L)).isFalse();
        when(protections.communicationDenied(8L,7L,"CALL_DENY")).thenReturn(true);
        assertThat(chat.declinesCall(8L,7L)).isTrue();
        assertThat(chat.declinesCall(7L,8L)).isFalse();
        when(protections.protectedViewers(7L, "ROOM_HIDE")).thenReturn(List.of(8L,9L));
        assertThat(chat.hiddenViewers(7L)).containsExactlyInAnyOrder(8L,9L);
    }

    @Test void reportChecksRecipientSenderAndCurrentRelationship() {
        ChatService chat = org.mockito.Mockito.spy(service);
        var dm = new com.ihomy.entity.ChatDmMessage();
        dm.setSenderId(9L);
        dm.setRecipientId(1L);
        when(dmMapper.selectById(101L)).thenReturn(dm);
        var report = MessageReport.parse("ABUSE:DM:101:1:11");
        org.mockito.Mockito.doReturn(true, false).when(chat).canChat(1L,9L);
        chat.verifyReport(report,9L);
        assertThatThrownBy(() -> chat.verifyReport(report,9L)).isInstanceOf(BizException.class);
        assertThatThrownBy(() -> chat.verifyReport(report,8L)).isInstanceOf(BizException.class);
        dm.setRecipientId(2L);
        assertThatThrownBy(() -> chat.verifyReport(report,9L)).isInstanceOf(BizException.class);
        assertThatThrownBy(() -> chat.verifyReport(MessageReport.parse("ABUSE:ROOM:101:1:11"),9L))
                .isInstanceOf(BizException.class);
    }

    @Test void reportChecksActualRoomInsteadOfTrustingClient() {
        ChatService chat = org.mockito.Mockito.spy(service);
        ChatMessage msg = new ChatMessage();
        msg.setSenderId(9L);
        msg.setFamilyId(22L);
        when(messageMapper.selectById(42L)).thenReturn(msg);
        var report = MessageReport.parse("SPAM:ROOM:42:1:11");
        org.mockito.Mockito.doReturn(22L).doThrow(new BizException(com.ihomy.common.ResultCode.NOT_FOUND))
                .when(chat).requireRoomAccess(1L,11L,22L);
        chat.verifyReport(report,9L);
        assertThatThrownBy(() -> chat.verifyReport(report,9L)).isInstanceOf(BizException.class);
        assertThatThrownBy(() -> chat.verifyReport(report,8L)).isInstanceOf(BizException.class);
    }

    private void boundTo(Long userId, Long... familyIds) {
        List<SysUserRole> rows = java.util.Arrays.stream(familyIds).map(f -> roleRow(userId, f)).toList();
        when(sysUserRoleMapper.selectList(any())).thenReturn(rows);
    }

    private SysUserRole roleRow(Long userId, Long familyId) {
        SysUserRole r = new SysUserRole();
        r.setUserId(userId);
        r.setFamilyId(familyId);
        return r;
    }

    /**
     * 通话准入(WS call-signal 前置):按「共享任一家庭绑定」判定,不看主家庭。
     * 场景:我在养生协会(第二家庭),小明主家庭就是养生协会——V12.74 之前按 sys_user.family_id 比对会拒,
     * 表现为主叫一直等到超时,被叫完全不响铃。
     */
    @Test
    void callAllowedWhenUsersShareAnyFamilyBinding() {
        when(sysUserRoleMapper.selectList(any()))
                .thenReturn(List.of(roleRow(USER, 2L), roleRow(USER, 41L)))
                .thenReturn(List.of(roleRow(9L, 41L)));

        assertThat(service.sameFamily(USER, 9L)).isTrue();
    }

    @Test
    void callRejectedWhenUsersShareNoFamily() {
        when(sysUserRoleMapper.selectList(any()))
                .thenReturn(List.of(roleRow(USER, 2L)))
                .thenReturn(List.of(roleRow(9L, 41L)));

        assertThat(service.sameFamily(USER, 9L)).isFalse();
    }

    @Test
    void ownFamilyRoomAlwaysAllowed() {
        boundTo(USER, FAMILY);
        assertThat(service.requireRoomAccess(USER, FAMILY, null)).isEqualTo(FAMILY);
        assertThat(service.requireRoomAccess(USER, FAMILY, FAMILY)).isEqualTo(FAMILY);
    }

    @Test
    void circleSiblingRoomAllowed() {
        boundTo(USER, FAMILY);
        when(circleService.connectedFamilyIds(FAMILY)).thenReturn(Set.of(FAMILY, PEER_FAMILY));
        assertThat(service.requireRoomAccess(USER, FAMILY, PEER_FAMILY)).isEqualTo(PEER_FAMILY);
    }

    @Test
    void unrelatedFamilyRoomRejected() {
        boundTo(USER, FAMILY);
        when(circleService.connectedFamilyIds(FAMILY)).thenReturn(Set.of(FAMILY));
        assertThatThrownBy(() -> service.requireRoomAccess(USER, FAMILY, PEER_FAMILY))
                .isInstanceOf(BizException.class);
    }

    @Test
    void userNotBoundToCurrentFamilyRejected() {
        boundTo(USER, 99L);
        assertThatThrownBy(() -> service.requireRoomAccess(USER, FAMILY, null))
                .isInstanceOf(BizException.class);
    }

    @Test
    void canAccessRoomFollowsCircleConnectivity() {
        when(circleService.connectedFamilyIds(FAMILY)).thenReturn(Set.of(FAMILY, PEER_FAMILY));
        when(circleService.connectedFamilyIds(3L)).thenReturn(Set.of(3L));
        assertThat(service.canAccessRoom(FAMILY, FAMILY)).isTrue();
        assertThat(service.canAccessRoom(FAMILY, PEER_FAMILY)).isTrue();
        assertThat(service.canAccessRoom(3L, PEER_FAMILY)).isFalse();
        assertThat(service.canAccessRoom(null, PEER_FAMILY)).isFalse();
    }

    @Test
    void firstMessageWithLargeGlobalIdOnlyCountsOnce() {
        ChatMessage last = new ChatMessage();
        last.setId(73001L);
        last.setFamilyId(FAMILY);
        last.setSenderId(11L);
        when(messageMapper.selectOne(any())).thenReturn(last);
        when(messageMapper.countUnreadByRoom(List.of(new UnreadRange(FAMILY, 0, 73001)), List.of()))
                .thenReturn(List.of(Map.of("familyId", FAMILY, "unread", 1L)));

        assertThat(service.unread(USER, FAMILY))
                .containsEntry("lastMsgId", 73001L).containsEntry("unread", 1L);
    }

    @Test
    void emptyRoomOrCursorPastLastDoesNotScanHistory() {
        ChatMessage last = new ChatMessage();
        last.setId(80L);
        last.setFamilyId(FAMILY);
        last.setSenderId(11L);
        ChatRead read = new ChatRead();
        read.setLastReadMsgId(120L);
        when(messageMapper.selectOne(any())).thenReturn(null, last);
        when(readMapper.selectOne(any())).thenReturn(read);

        assertThat(service.unread(USER, FAMILY)).containsEntry("lastMsgId", 0L).containsEntry("unread", 0L);
        assertThat(service.unread(USER, FAMILY)).containsEntry("lastMsgId", 80L).containsEntry("unread", 0L);
        verify(messageMapper, never()).countUnreadByRoom(any(), any());
    }

    @Test
    void roomsCountMessagesWithinEachRoomInOneQuery() {
        Map<String, Object> own = new LinkedHashMap<>();
        own.put("familyId", FAMILY);
        own.put("familyName", "本家");
        own.put("self", true);
        Map<String, Object> peer = new LinkedHashMap<>();
        peer.put("familyId", PEER_FAMILY);
        peer.put("familyName", "爸妈家");
        peer.put("alias", "爸妈");
        peer.put("self", false);
        when(circleService.connectedFamilies(FAMILY)).thenReturn(List.of(own, peer));

        when(messageMapper.selectLastIds(List.of(FAMILY, PEER_FAMILY), List.of())).thenReturn(List.of(
                Map.of("familyId", FAMILY, "lastMsgId", 120L),
                Map.of("familyId", PEER_FAMILY, "lastMsgId", 8L)));

        ChatRead read = new ChatRead();
        read.setUserId(USER);
        read.setFamilyId(FAMILY);
        read.setLastReadMsgId(100L);
        when(readMapper.selectList(any())).thenReturn(List.of(read));

        when(messageMapper.countUnreadByRoom(List.of(
                new UnreadRange(FAMILY, 100, 120), new UnreadRange(PEER_FAMILY, 0, 8)), List.of()))
                .thenReturn(List.of(Map.of("familyId", FAMILY, "unread", 3L),
                        Map.of("familyId", PEER_FAMILY, "unread", 1L)));

        List<Map<String, Object>> rooms = service.rooms(USER, FAMILY);
        assertThat(rooms).hasSize(2);
        assertThat(rooms.get(0).get("unread")).isEqualTo(3L);
        assertThat(rooms.get(1).get("unread")).isEqualTo(1L);
        assertThat(rooms.get(1).get("alias")).isEqualTo("爸妈");
    }
}
