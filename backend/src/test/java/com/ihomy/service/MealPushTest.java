package com.ihomy.service;

import com.ihomy.dto.MealDTO;
import com.ihomy.mapper.MealMapper;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import tools.jackson.databind.ObjectMapper;
import java.security.*;
import java.security.spec.ECGenParameterSpec;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MealPushTest {
    @Test void rejectsUntrustedRoutes() {
        for (String url : List.of("http://fcm.googleapis.com/fcm/send/1234","https://example.net/fcm/send/1234",
                "https://fcm.googleapis.com:444/fcm/send/1234","https://localhost@fcm.googleapis.com/fcm/send/1234"))
            assertThrows(IllegalArgumentException.class, () -> MealPush.endpoint(url));
    }

    @Test void deduplicatesDueTimesAndSuppressesPaused() {
        var m = new MealDTO();
        var timer = new MealDTO.Alarm("a",1,0,"鱼",1000,0,10,2);
        m.alarms=List.of(timer,timer,new MealDTO.Alarm("pause",2,0,"饭",0,15,0,0));
        assertEquals(Set.of(1000L,11000L,21000L),MealPush.times(m));
        m.status="DONE";
        assertTrue(MealPush.times(m).isEmpty());
    }

    @Test void cancelledOrMovedNeverHitsExternalNetwork() throws Exception {
        var redis = mock(StringRedisTemplate.class);
        var mapper = mock(MealMapper.class);
        var json = new ObjectMapper();
        var p = new MealPush(redis,mapper,json,"","","");
        var m = new MealDTO();
        m.primaryAccount = 9L;
        m.primaryDevice = "tablet";
        m.alarms = List.of(new MealDTO.Alarm("a",1,0,"鱼",50000,0,10,0));
        when(mapper.find(anyLong(),any(),anyString())).thenReturn(json.writeValueAsString(m));
        assertTrue(p.dispatch("7:2026-12-29:DINNER:1000",1000));
        verifyNoInteractions(redis);
    }

    @Test void signedSignalForPushProvider() throws Exception {
        var gen = KeyPairGenerator.getInstance("EC");
        gen.initialize(new ECGenParameterSpec("secp256r1"));
        var pair=gen.generateKeyPair();
        byte[] pub = pair.getPublic().getEncoded();
        String key = Base64.getUrlEncoder().withoutPadding().encodeToString(Arrays.copyOfRange(pub,pub.length-65,pub.length));
        var push = new MealPush(null,null,new ObjectMapper(),key,Base64.getEncoder().encodeToString(pair.getPrivate().getEncoded()),"mailto:test@example.org");
        String auth = push.authorization(MealPush.endpoint("https://fcm.googleapis.com/fcm/send/abcd"),100000);
        String jwt = auth.substring(8,auth.indexOf(','));
        var sig = Signature.getInstance("SHA256withECDSAinP1363Format");
        sig.initVerify(pair.getPublic());
        sig.update(jwt.substring(0,jwt.lastIndexOf('.')).getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        assertTrue(sig.verify(Base64.getUrlDecoder().decode(jwt.substring(jwt.lastIndexOf('.')+1))));
    }
}
