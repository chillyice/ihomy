package com.ihomy.service;

import com.ihomy.common.AiConst;
import com.ihomy.common.ThirdPartyHttp;
import com.ihomy.dto.AiImageDTO;
import com.ihomy.mapper.AiLogMapper;
import com.ihomy.service.AiConsentService.Required;
import com.ihomy.service.FamilyAiConfigService.AiConfig;
import com.ihomy.service.FamilyAiConfigService.Chain;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.mock.web.MockMultipartFile;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class AiConsentDispatchTest {
    private final FamilyAiConfigService configs = mock(FamilyAiConfigService.class);
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final AiConsentService consent = mock(AiConsentService.class);
    private final AiService ai = new AiService(configs, null, new BaiduAsrClient(), mock(AiLogMapper.class),
            redis, mock(AlbumService.class), consent);
    private final AiConfig primary = new AiConfig("https://primary.invalid", "synthetic", "sample", 1000,
            "LLM", "OPENAI", null);
    private final AiConfig backup = new AiConfig("https://backup.invalid", "synthetic", "sample", 1000,
            "LLM", "OPENAI", null);
    private final List<Map<String,String>> messages = List.of(Map.of("role", "user", "content", "input"));
    private final MockMultipartFile audio = new MockMultipartFile("audio", "sample.wav", "audio/wav", new byte[]{1,2});

    private static ThirdPartyHttp.Resp response(int status, String body) {
        return new ThirdPartyHttp.Resp(status, body, null, "application/json");
    }

    private AiImageDTO image() {
        var dto = new AiImageDTO();
        dto.setPrompt("sample");
        return dto;
    }

    @Test
    void refusalStopsEverySendAndIsNotAFailureToRouteAround() {
        when(configs.resolveChain(eq(3L), anyString())).thenReturn(new Chain(primary, backup));
        doThrow(new Required()).when(consent).require(eq(3L), anyString(), eq(primary));
        when(consent.authorizeAssistant(3L, primary)).thenThrow(new Required());
        try (var http = mockStatic(ThirdPartyHttp.class)) {
            assertThatThrownBy(() -> ai.chat(3L, messages)).isInstanceOf(Required.class);
            assertThatThrownBy(() -> ai.chatWithTools(3L, List.of(), List.of(), System.currentTimeMillis()+60000))
                    .isInstanceOf(Required.class);
            assertThatThrownBy(() -> ai.visionJson(3L, "PHOTO_CAPTION", "a", "b", "image")).isInstanceOf(Required.class);
            assertThatThrownBy(() -> ai.images(3L, image())).isInstanceOf(Required.class);
            assertThatThrownBy(() -> ai.images(3L, AiConst.FEATURE_WEATHER_IMAGE, image())).isInstanceOf(Required.class);
            assertThatThrownBy(() -> ai.transcribe(3L, audio, null, 16000)).isInstanceOf(Required.class);
            verify(redis, never()).opsForValue();
            verify(consent, never()).require(eq(3L), anyString(), eq(backup));
            http.verifyNoInteractions();
        }
    }

    @Test
    void genuineFailureMayOnlyUseASeparatelyApprovedBackup() {
        when(configs.resolveChain(3L,"CHAT")).thenReturn(new Chain(primary, backup));
        doThrow(new Required()).when(consent).require(3L, "CHAT", backup);
        try (var http = mockStatic(ThirdPartyHttp.class)) {
            http.when(() -> ThirdPartyHttp.request(eq("ai"), eq("POST"), startsWith("https://primary.invalid/"),
                    anyMap(), any(byte[].class), anyInt())).thenReturn(response(503,"down"));
            assertThatThrownBy(() -> ai.chat(3L, messages)).isInstanceOf(Required.class);
            verify(consent).require(3L, "CHAT", backup);
            http.verify(() -> ThirdPartyHttp.request(anyString(), anyString(), contains("backup.invalid"),
                    anyMap(), any(), anyInt()), never());
            doNothing().when(consent).require(3L, "CHAT", backup);
            http.when(() -> ThirdPartyHttp.request(eq("ai"), eq("POST"), startsWith("https://backup.invalid/"),
                    anyMap(), any(byte[].class), anyInt())).thenReturn(response(200,
                    "{\"choices\":[{\"message\":{\"content\":\"ok\"}}]}"));
            assertThat(ai.chat(3L, messages)).isEqualTo("ok");
        }
    }

    @Test
    void withdrawalBetweenAttemptsStopsBothCompatibilityRetries() {
        when(configs.resolveChain(3L,"IMAGE")).thenReturn(new Chain(primary, backup));
        when(configs.resolveForFeature(3L,"ITEM_FIND")).thenReturn(primary);
        for (String purpose : List.of("IMAGE", "ITEM_FIND")) {
            doNothing().doThrow(new Required()).when(consent).require(3L, purpose, primary);
        }
        try (var http = mockStatic(ThirdPartyHttp.class)) {
            http.when(() -> ThirdPartyHttp.request(eq("ai"), eq("POST"), anyString(),
                    anyMap(), any(byte[].class), anyInt())).thenReturn(response(400, "response_format"));
            assertThatThrownBy(() -> ai.images(3L,image())).isInstanceOf(Required.class);
            assertThatThrownBy(() -> ai.chatJson(3L,"ITEM_FIND","system","text")).isInstanceOf(Required.class);
            http.verify(() -> ThirdPartyHttp.request(eq("ai"), eq("POST"), anyString(),
                    anyMap(), any(byte[].class), anyInt()), times(2));
        }
    }

    @Test
    void withdrawalWhileObtainingSpeechAccessPreventsAudioTransmission() {
        var speech = new AiConfig("https://speech.invalid", "synthetic", "1537", 1000, "ASR", "BAIDU", "example");
        when(configs.resolveChain(3L,"ASR")).thenReturn(new Chain(speech, backup));
        doNothing().doThrow(new Required()).when(consent).require(3L, "ASR", speech);
        try (var http = mockStatic(ThirdPartyHttp.class)) {
            http.when(() -> ThirdPartyHttp.request(eq("baidu-asr"), eq("POST"), anyString(),
                    anyMap(), isNull(), anyInt())).thenReturn(response(200,"{\"access_token\":\"fixture\"}"));
            assertThatThrownBy(() -> ai.transcribe(3L, audio, null, 16000)).isInstanceOf(Required.class);
            verify(consent, times(2)).require(3L, "ASR", speech);
            http.verify(() -> ThirdPartyHttp.request(anyString(), anyString(), anyString(),
                    anyMap(), any(byte[].class), anyInt()), never());
        }
    }

    @Test
    void withoutContextOnlyThisQuestionLeavesAndToolResultsCannotStartANewRound() {
        when(configs.resolveChain(3L, "ASSISTANT")).thenReturn(new Chain(primary, backup));
        var input = new java.util.ArrayList<Map<String, Object>>();
        input.add(Map.of("role", "system", "content", "participant-private-role"));
        input.add(Map.of("role", "assistant", "content", "previous-private-balance"));
        input.add(Map.of("role", "user", "content", "current-question"));
        var sent = new java.util.ArrayList<String>();
        try (var http = mockStatic(ThirdPartyHttp.class)) {
            http.when(() -> ThirdPartyHttp.request(eq("ai"), eq("POST"), anyString(),
                    anyMap(), any(byte[].class), anyInt())).thenAnswer(call -> {
                sent.add(new String(call.getArgument(4, byte[].class), java.nio.charset.StandardCharsets.UTF_8));
                return response(200, "{\"choices\":[{\"message\":{\"content\":\"ok\"}}]}");
            });
            ai.chatWithTools(3L, input, List.of(), System.currentTimeMillis() + 60000);
            assertThat(sent.getFirst()).contains("current-question").doesNotContain("private");
            input.add(Map.of("role", "tool", "content", "private-heart-rate"));
            assertThatThrownBy(() -> ai.chatWithTools(3L, input, List.of(), System.currentTimeMillis() + 60000))
                    .isInstanceOf(com.ihomy.service.assistant.AssistantTurn.ContextRequired.class);
            assertThat(sent).hasSize(1);
            when(consent.authorizeAssistant(3L, primary)).thenReturn(true);
            ai.chatWithTools(3L, input, List.of(), System.currentTimeMillis() + 60000);
            assertThat(sent.getLast()).contains("private-heart-rate", "previous-private-balance");
            when(consent.authorizeAssistant(3L, primary)).thenReturn(false);
            assertThatThrownBy(() -> ai.chatWithTools(3L, input, List.of(), System.currentTimeMillis() + 60000))
                    .isInstanceOf(com.ihomy.service.assistant.AssistantTurn.ContextRequired.class);
            assertThat(sent).hasSize(2);
            verify(consent, never()).authorizeAssistant(3L, backup);
        }
    }

    @Test
    void ordinaryBackupAfterPrimaryFailureMustNotReceiveThePrimaryContext() {
        when(configs.resolveChain(3L, "ASSISTANT")).thenReturn(new Chain(primary, backup));
        when(consent.authorizeAssistant(3L, primary)).thenReturn(true);
        var input = List.<Map<String, Object>>of(Map.of("role","assistant","content","private-record"),
                Map.of("role","user","content","current-question"));
        var sent = new java.util.ArrayList<String>();
        try (var http = mockStatic(ThirdPartyHttp.class)) {
            http.when(() -> ThirdPartyHttp.request(eq("ai"), eq("POST"), anyString(),
                    anyMap(), any(byte[].class), anyInt())).thenAnswer(call -> {
                sent.add(new String(call.getArgument(4, byte[].class), java.nio.charset.StandardCharsets.UTF_8));
                if (sent.size() == 1) return response(503, "down");
                return response(200, "{\"choices\":[{\"message\":{\"content\":\"ok\"}}]}");
            });
            ai.chatWithTools(3L, input, List.of(), System.currentTimeMillis() + 60000);
            assertThat(sent).hasSize(2);
            assertThat(sent.getFirst()).contains("private-record");
            assertThat(sent.getLast()).contains("current-question").doesNotContain("private-record");
        }
    }

    @Test
    void authorizationStorageFailureDoesNotSendOrSelectABackup() {
        when(configs.resolveChain(3L,"CHAT")).thenReturn(new Chain(primary, backup));
        doThrow(new IllegalStateException()).when(consent).require(3L, "CHAT", primary);
        try (var http = mockStatic(ThirdPartyHttp.class)) {
            assertThatThrownBy(() -> ai.chat(3L, messages)).isInstanceOf(Required.class);
            verify(consent, never()).require(3L, "CHAT", backup);
            http.verifyNoInteractions();
        }
    }
}
