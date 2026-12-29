package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.mapper.AiTurnMapper;
import com.ihomy.mapper.AiTurnMapper.Owner;
import com.ihomy.mapper.AiTurnMapper.Turn;
import org.junit.jupiter.api.Test;
import java.io.*;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AiWorkspaceServiceTest {
    private final AiTurnMapper mapper = mock(AiTurnMapper.class);
    private final AiWorkspaceService service = new AiWorkspaceService(mapper,null,null,null);
    private final Owner owner = new Owner(2,3);
    private final Turn t = new Turn("a","a","title","question","answer","DONE");

    @Test void streamThroughRealHttpAndPersist() throws Exception {
        var server = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1",0),0);
        var called = new java.util.concurrent.atomic.AtomicInteger();
        server.createContext("/v1/chat/completions", exchange -> {
            try (exchange) {
                String request = new String(exchange.getRequestBody().readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);
                if (!request.contains("\"max_tokens\":512") || !request.contains("\"temperature\":0.0") || !request.contains("hello") || !request.contains("\"stream\":true")) {
                    exchange.sendResponseHeaders(400,-1);
                    return;
                }
                called.incrementAndGet();
                exchange.getResponseHeaders().set("Content-Type","text/event-stream");
                exchange.sendResponseHeaders(200,0);
                var out = exchange.getResponseBody();
                for (String part : List.of("one","two")) {
                    out.write(("data: {\"choices\":[{\"delta\":{\"content\":\""+part+"\"}}]}\n\n").getBytes());
                    out.flush();
                }
                out.write("data: [DONE]\n\n".getBytes());
            }
        });
        server.start();
        try {
            var configs = mock(FamilyAiConfigService.class);
            var ai = mock(AiService.class);
            when(ai.decryptIfEnc("local-only")).thenReturn("local-only");
            var config = mock(FamilyAiConfigService.AiConfig.class);
            when(config.baseUrl()).thenReturn("http://127.0.0.1:"+server.getAddress().getPort()+"/v1");
            when(config.model()).thenReturn("synthetic");
            when(config.apiKey()).thenReturn("local-only");
            when(config.timeoutMs()).thenReturn(10000);
            when(config.chatRounds()).thenReturn(2);
            when(config.chatMaxTokens()).thenReturn(512);
            when(config.chatTemperature()).thenReturn(0.0);
            when(configs.resolveForFeature(3L,"CHAT")).thenReturn(config);
            var sut = new AiWorkspaceService(mapper,configs,ai,null);
            var job = sut.send(owner,"a",null,"hello",null);
            assertEquals("RUNNING",job.status());
            verify(mapper,timeout(20000)).finish(owner,"a","onetwo","DONE");
            assertEquals(1,called.get());
        } finally {
            server.stop(0);
        }
    }

    @Test void probeAllProtocolsWithStoredKey() throws Exception {
        var server = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1",0),0);
        var captured = new java.util.concurrent.LinkedBlockingQueue<List<String>>();
        server.createContext("/v1/", exchange -> {
            try (exchange) {
                String path = exchange.getRequestURI().getPath();
                var headers = exchange.getRequestHeaders();
                captured.add(List.of(path, String.valueOf(headers.getFirst("Authorization")),
                        String.valueOf(headers.getFirst("x-api-key")),
                        new String(exchange.getRequestBody().readAllBytes(),java.nio.charset.StandardCharsets.UTF_8)));
                String text = switch (path) {
                    case "/v1/responses" -> """
                        data: {"type":"response.output_text.delta","delta":"OK"}
                        data: {"type":"response.completed"}
                        """;
                    case "/v1/messages" -> """
                        data: {"type":"content_block_delta","delta":{"type":"text_delta","text":"OK"}}
                        data: {"type":"message_stop"}
                        """;
                    default -> """
                        data: {"choices":[{"delta":{"content":"OK"}}]}
                        data: [DONE]
                        """;
                };
                exchange.sendResponseHeaders(200,0);
                exchange.getResponseBody().write(text.getBytes());
            }
        });
        server.start();
        try {
            var params = mock(ParameterService.class);
            when(params.decrypt("ENC(test)")).thenReturn("synthetic");
            var models = mock(com.ihomy.mapper.AiModelMapper.class);
            var configs = new FamilyAiConfigService(models,null,params,null);
            var ai = new AiService(configs,params,null,null,null,null,mock(AiConsentService.class));
            var sut = new AiWorkspaceService(mapper,configs,ai,null);
            var m = new com.ihomy.entity.AiModel();
            m.setId(5L);
            m.setFamilyId(3L);
            m.setType("LLM");
            m.setName("qa");
            m.setModel("test");
            m.setApiKey("ENC(test)");
            m.setBaseUrl("http://127.0.0.1:"+server.getAddress().getPort()+"/v1/");
            when(models.selectById(5L)).thenReturn(m);
            assertThrows(BizException.class,()->sut.probe(2L,5L));
            for (String protocol : List.of("CHAT","RESPONSES","ANTHROPIC","QWEN","DEEPSEEK")) {
                configs.saveModel(3L,5L,java.util.Map.of("chatProtocol",protocol,"chatThinking","ON","chatEffort","LOW"));
                assertTrue(sut.probe(3L,5L).containsKey("elapsedMs"));
                var req = captured.remove();
                boolean anthropic = protocol.equals("ANTHROPIC");
                assertEquals(anthropic ? "null" : "Bearer synthetic",req.get(1));
                assertEquals(anthropic ? "synthetic" : "null",req.get(2));
                assertEquals(anthropic ? "/v1/messages" : protocol.equals("RESPONSES") ? "/v1/responses" : "/v1/chat/completions",req.get(0));
                var json = new tools.jackson.databind.ObjectMapper().readTree(req.get(3));
                assertEquals(1,json.path(protocol.equals("RESPONSES") ? "input" : "messages").size());
                switch(protocol) {
                    case "RESPONSES" -> assertEquals("low",json.at("/reasoning/effort").asString());
                    case "ANTHROPIC" -> assertEquals(2048,json.at("/thinking/budget_tokens").asInt());
                    case "QWEN" -> assertTrue(json.at("/chat_template_kwargs/enable_thinking").asBoolean());
                    case "DEEPSEEK" -> assertEquals("enabled",json.at("/thinking/type").asString());
                    default -> assertEquals("low",json.path("reasoning_effort").asString());
                }
            }
            verify(params,times(5)).decrypt("ENC(test)");
            verifyNoInteractions(mapper);
            assertThrows(BizException.class,()->configs.saveModel(3L,5L,java.util.Map.of("chatProtocol","invalid")));
            assertThrows(BizException.class,()->configs.saveModel(3L,5L,java.util.Map.of("chatProtocol","ANTHROPIC","chatMaxTokens","128")));
        } finally {
            server.stop(0);
        }
    }

    @Test void stream() throws Exception {
        var out = new StringBuffer();
        String wire = """
                : ping
                data: {"choices":[{"delta":{"reasoning_content":"private"}}]}
                data: {"choices":[{"delta":{"content":"hi"}}]}
                data: [DONE]
                """;
        AiWorkspaceService.read(new ByteArrayInputStream(wire.getBytes()),out,()->false);
        assertEquals("hi",out.toString());
        assertThrows(EOFException.class,()->AiWorkspaceService.read(InputStream.nullInputStream(),out,()->false));
    }

    @Test void retryAndOwnership() {
        when(mapper.find(owner,"a")).thenReturn(t);
        assertEquals(t,service.send(owner,"a",null,"question",null));
        assertThrows(BizException.class,()->service.send(owner,"a",null,"changed",null));
        assertThrows(BizException.class,()->service.stop(new Owner(4,3),"a"));
        assertThrows(BizException.class,()->service.get(new Owner(2,5),"a"));
        verify(mapper,never()).insert(any(),any());
    }

    @Test void restartNeverReplays() {
        when(mapper.find(owner,"a")).thenReturn(new Turn("a","a","x","q","","RUNNING"));
        assertEquals("FAILED",service.get(owner,"a").status());
        verify(mapper).finish(owner,"a","","FAILED");
    }

    @Test void modelEditsPreserveLegacyClientsAndAllowReset() {
        var models = mock(com.ihomy.mapper.AiModelMapper.class);
        var config = new FamilyAiConfigService(models,null,null,null);
        var m = new com.ihomy.entity.AiModel();
        m.setId(5L);
        m.setFamilyId(3L);
        m.setName("qa");
        m.setType("LLM");
        m.setModel("test");
        when(models.selectById(5L)).thenReturn(m);
        config.saveModel(3L,5L,java.util.Map.of("chatRounds","0","chatTemperature","0","chatMaxTokens","128"));
        config.saveModel(3L,5L,java.util.Map.of("name","legacy"));
        assertEquals(0,m.getChatRounds());
        assertEquals(0.0,m.getChatTemperature());
        assertEquals(128,m.getChatMaxTokens());
        assertThrows(BizException.class,()->config.saveModel(4L,5L,java.util.Map.of("chatRounds","5")));
        assertThrows(BizException.class,()->config.saveModel(3L,5L,java.util.Map.of("chatRounds","13")));
        config.saveModel(3L,5L,java.util.Map.of("chatRounds","","chatTemperature","","chatMaxTokens",""));
        assertNull(m.getChatRounds());
        assertNull(m.getChatTemperature());
        assertNull(m.getChatMaxTokens());
    }

    @Test void configuredHistoryAndLimits() {
        var older = new Turn("z","a","title","代号？","青松42","DONE");
        var code = new Turn("b","a","title","写代码","\u0060\u0060\u0060js\nconst id='青松42'\n\u0060\u0060\u0060","DONE");
        var history = List.of(code,older);
        var all = AiWorkspaceService.context(history,"继续",false,2);
        assertEquals(List.of("user","assistant","user","assistant","user"),all.stream().map(m->m.get("role")).toList());
        assertEquals("青松42",all.get(1).get("content"));
        assertEquals(code.reply(),all.get(3).get("content"));
        assertEquals(3,AiWorkspaceService.context(history,"继续",false,1).size());
        assertEquals(1,AiWorkspaceService.context(history,"继续",false,0).size());
        assertNull(FamilyAiConfigService.chatOption("",0,2,Double::valueOf));
        assertEquals(0.0,FamilyAiConfigService.chatOption("0",0,2,Double::valueOf));
        for (String invalid : List.of("NaN","-1","2.1","Infinity"))
            assertThrows(BizException.class,()->FamilyAiConfigService.chatOption(invalid,0,2,Double::valueOf));
    }

    @Test void quotaAndContext() {
        when(mapper.used(owner)).thenReturn(20);
        assertThrows(BizException.class,()->service.send(owner,"b",null,"q",null));
        assertEquals(1,AiWorkspaceService.context(List.of(t),"question",true).size());
        assertEquals(3,AiWorkspaceService.context(List.of(t),"followup",false).size());
    }
}
