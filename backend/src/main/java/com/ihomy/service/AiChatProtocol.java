package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.common.ResultCode;
import com.ihomy.service.FamilyAiConfigService.AiConfig;
import java.util.*;

/** One protocol decision for live chat and the saved-model probe. */
final class AiChatProtocol {
    private AiChatProtocol() {}

    static String endpoint(AiConfig c) {
        String base = c.baseUrl().strip().replaceAll("/+$", "");
        String path = switch (Objects.toString(c.chatProtocol(),"CHAT")) {
            case "RESPONSES" -> "/responses";
            case "ANTHROPIC" -> "/messages";
            default -> "/chat/completions";
        };
        return base.endsWith(path) ? base : base + path;
    }

    static Map<String,String> headers(AiConfig c, String key) {
        if (key == null || key.isBlank() || key.startsWith("ENC("))
            throw new BizException(ResultCode.BAD_REQUEST, "模型密钥不可用");
        return "ANTHROPIC".equals(c.chatProtocol())
                ? Map.of("x-api-key",key,"anthropic-version","2023-06-01")
                : Map.of("Authorization","Bearer " + key);
    }

    static void attach(Map<String,Object> request, AiConfig c, List<Map<String,String>> history, String data) {
        boolean responses = "RESPONSES".equals(c.chatProtocol());
        boolean anthropic = "ANTHROPIC".equals(c.chatProtocol());
        Map<String,Object> image;
        if (anthropic) {
            int comma = data.indexOf(',');
            image = Map.of("type","image","source",Map.of("type","base64",
                    "media_type",data.substring(5,data.indexOf(';')),"data",data.substring(comma+1)));
        } else if (responses) {
            image = Map.of("type","input_image","image_url",data);
        } else {
            image = Map.of("type","image_url","image_url",Map.of("url",data));
        }
        var messages = new ArrayList<Object>(history);
        var text = Map.of("type",responses ? "input_text" : "text","text",history.getLast().get("content"));
        messages.set(messages.size()-1,Map.of("role","user","content",List.of(text,image)));
        request.put(responses ? "input" : "messages",messages);
    }

    static Map<String,Object> request(AiConfig c, List<Map<String,String>> messages) {
        var body = new LinkedHashMap<String,Object>();
        String protocol = Objects.toString(c.chatProtocol(),"CHAT");
        boolean responses = protocol.equals("RESPONSES");
        boolean anthropic = protocol.equals("ANTHROPIC");
        body.put("model",c.model());
        body.put("stream",true);
        body.put(responses ? "input" : "messages", messages);
        if (responses) body.put("store",false);
        boolean enabled = "ON".equals(c.chatThinking());
        int budget = switch (Objects.toString(c.chatEffort(),"MEDIUM")) {
            case "LOW" -> 2048;
            case "HIGH" -> 32000;
            default -> 8192;
        };
        Integer limit = c.chatMaxTokens();
        if (anthropic && limit == null) limit = enabled ? Math.min(32768,budget + 4096) : 4096;
        if (anthropic && enabled && limit <= budget)
            throw new BizException(ResultCode.BAD_REQUEST,"最大输出 Token 需高于思考预算 " + budget);
        if (limit != null) {
            String field = responses ? "max_output_tokens"
                    : enabled && protocol.equals("CHAT") ? "max_completion_tokens" : "max_tokens";
            body.put(field,limit);
        }
        if (!enabled && c.chatTemperature()!=null) body.put("temperature",c.chatTemperature());
        if (!enabled && !"OFF".equals(c.chatThinking())) return body;
        String effort = enabled ? Objects.toString(c.chatEffort(),"MEDIUM").toLowerCase(Locale.ROOT) : "none";
        switch (protocol) {
            case "RESPONSES" -> body.put("reasoning",Map.of("effort",effort));
            case "QWEN" -> body.put("chat_template_kwargs",Map.of("enable_thinking",enabled));
            case "DEEPSEEK" -> body.put("thinking",Map.of("type",enabled ? "enabled" : "disabled"));
            case "ANTHROPIC" -> body.put("thinking",enabled
                    ? Map.of("type","enabled","budget_tokens",budget) : Map.of("type","disabled"));
            default -> body.put("reasoning_effort",effort);
        }
        return body;
    }
}
