package com.ihomy.service;

import com.ihomy.security.LoginUser;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;

import java.util.Base64;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PushRegistryTest {
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final PushRegistry registry = new PushRegistry(redis, Base64.getEncoder().encodeToString(new byte[32]));
    private final String installation = UUID.randomUUID().toString();
    private final String lease = UUID.randomUUID().toString();

    private void disable(long user, long family, String binding, long revision) {
        registry.update(new LoginUser(user, "fixture", "MEMBER", family),
                new PushRegistry.Device(installation, binding, revision, "", false, false, true));
    }

    @Test void pendingRevocationsAreScopedWithoutChangingInstallationOrdering() {
        disable(711, 71, lease, 1);
        disable(711, 71, lease, 2);
        disable(711, 72, lease, 3);
        disable(712, 71, lease, 4);
        disable(711, 71, UUID.randomUUID().toString(), 5);
        ArgumentCaptor<List<String>> keys = ArgumentCaptor.captor();
        verify(redis, times(5)).execute(org.mockito.ArgumentMatchers.<RedisScript<Long>>any(), keys.capture(), any(Object[].class));
        var all = keys.getAllValues();
        assertEquals(1, all.stream().map(k -> k.get(1)).distinct().count());
        assertEquals(all.getFirst().get(5), all.get(1).get(5));
        assertEquals(4, all.stream().map(k -> k.get(5)).distinct().count());
        for (var group : all) assertFalse(group.get(5).contains(lease));
    }

    @Test void oldDeviceIndexNeverMakesAReassignedBindingDeliverable() {
        @SuppressWarnings("unchecked")
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        String slot = PushRegistry.PREFIX + "device:one";
        var binding = new PushRegistry.Binding(711, 71, lease, true, true, false, "sample", "fixture");
        when(values.get(slot)).thenReturn(binding.encode());
        when(values.get(PushRegistry.PREFIX + "token:sample")).thenReturn(slot, PushRegistry.PREFIX + "device:two", null);
        assertEquals(binding, registry.read(slot));
        assertNull(registry.read(slot));
        assertNull(registry.read(slot));
    }
}
