package com.ihomy.service;

import com.ihomy.mapper.StoreCaseMapper;
import java.time.LocalTime;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PushDispatchTest {
    private final PushRegistry registry = mock(PushRegistry.class);
    private final AppleDelivery apple = mock(AppleDelivery.class);
    private final ChatService chat = mock(ChatService.class);
    private final NotificationService notices = mock(NotificationService.class);
    private final StoreCaseMapper safety = mock(StoreCaseMapper.class);
    private final PrivacyAgreement privacy = mock(PrivacyAgreement.class);
    private final PushDispatch push = new PushDispatch(registry,apple,chat,notices,safety,privacy);
    private final String lease = java.util.UUID.randomUUID().toString();
    private final PushRegistry.Binding device = new PushRegistry.Binding(2,7,lease,true,true,true,"fixture","opaque");
    private final PushSignal room = new PushSignal(PushSignal.Kind.ROOM,7L,null,1L);
    private final PushSignal dm = new PushSignal(PushSignal.Kind.DM,null,2L,1L);

    @BeforeEach void setup() {
        when(privacy.accessState(2,7L)).thenReturn("ACTIVE");
        when(notices.isFamilyMember(2L,7L)).thenReturn(true);
        when(notices.isFamilyMember(1L,7L)).thenReturn(true);
        when(chat.canChat(1L,2L)).thenReturn(true);
    }
    @AfterEach void close() { push.close(); }

    @Test void scopeAndQuietHours() {
        assertTrue(push.allows(device,room,LocalTime.NOON));
        assertFalse(push.allows(device,room,LocalTime.of(22,0)));
        assertFalse(push.allows(device,room,LocalTime.of(7,59)));
        assertTrue(push.allows(device,room,LocalTime.of(8,0)));
        assertFalse(push.allows(device,new PushSignal(PushSignal.Kind.ROOM,8L,null,1L), LocalTime.NOON));
        assertFalse(push.allows(device,new PushSignal(PushSignal.Kind.ROOM,7L,null,2L), LocalTime.NOON));
        assertFalse(push.allows(device,new PushSignal(PushSignal.Kind.FAMILY,7L,3L,null), LocalTime.NOON));
        assertTrue(push.allows(device,new PushSignal(PushSignal.Kind.FAMILY,7L,2L,null), LocalTime.NOON));
        when(privacy.accessState(2,7L)).thenReturn("RESTRICTED");
        assertFalse(push.allows(device,room,LocalTime.NOON));
    }

    @Test void preferencesAndProtectionAreRechecked() {
        assertTrue(push.allows(device,dm,LocalTime.NOON));
        var off = new PushRegistry.Binding(2,7,lease,false,false,false,"fixture","opaque");
        assertFalse(push.allows(off,dm,LocalTime.NOON));
        when(safety.communicationDenied(2L,1L,"DM_DENY")).thenReturn(true);
        when(safety.communicationDenied(2L,1L,"ROOM_HIDE")).thenReturn(true);
        assertFalse(push.allows(device,dm,LocalTime.NOON));
        assertFalse(push.allows(device,room,LocalTime.NOON));
    }

    @Test void rotatedWhileQueued() {
        when(registry.read("a")).thenReturn(device,(PushRegistry.Binding)null);
        push.send("a",dm,LocalTime.NOON);
        verifyNoInteractions(apple);
    }

    @Test void invalidDeviceIsRevoked() throws Exception {
        when(registry.read("a")).thenReturn(device);
        when(registry.token(device)).thenReturn("fixture");
        when(apple.send("fixture",lease,true)).thenReturn(410);
        push.send("a",dm,LocalTime.NOON);
        verify(registry).invalidate("a",device);
    }

    @Test void payloadNeverCarriesBusinessData() {
        assertEquals(device, PushRegistry.Binding.decode(device.encode()));
        assertFalse(device.toString().contains("opaque"));
        assertTrue(AppleDelivery.payload(lease,true).contains("/chat"));
        assertFalse(AppleDelivery.payload(lease,false).contains("familyId"));
        assertThrows(IllegalArgumentException.class, () -> AppleDelivery.payload("invalid",true));
    }
}
