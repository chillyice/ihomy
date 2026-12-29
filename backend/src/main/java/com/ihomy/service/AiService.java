package com.ihomy.service;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.ihomy.common.AiConst;
import com.ihomy.service.assistant.AssistantTurn;
import com.ihomy.common.BizException;
import com.ihomy.common.ResultCode;
import com.ihomy.common.ThirdPartyHttp;
import com.ihomy.dto.AiImageDTO;
import com.ihomy.entity.AiLog;
import com.ihomy.mapper.AiLogMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * AI 模型统一接入层(V9.40,按功能解析模型 V9.48):OpenAI 兼容协议(POST {base-url}/chat/completions),
 * 供物品定位 AI 语义及后续需要大模型的功能(聊天/内容生成)复用。
 * 每个功能按其 feature_code 从家庭模型池解析模型(FamilyAiConfigService.resolveForFeature),
 * 无全局兜底;base-url/api-key/model 任一为空即该功能未配置。三方出站一律走 ThirdPartyHttp
 * (thirdparty 日志 + URL/头脱敏);失败转 BizException 由全局异常处理兜底。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiService {

    private final FamilyAiConfigService familyAiConfigService;
    private final ParameterService parameterService;
    private final BaiduAsrClient baiduAsrClient;
    private final AiLogMapper aiLogMapper;
    private final StringRedisTemplate redis;
    private final AlbumService albumService;
    private final AiConsentService consent;
    private final ObjectMapper mapper = new ObjectMapper();

    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {};

    /** 天气生图家庭级冷却:窗口内最多尝试一次(成功/失败都占窗口),避免多设备重复与故障重试风暴 */
    private static final Duration WEATHER_IMAGE_COOLDOWN = Duration.ofHours(16);

    // 不把校验失败当作模型故障，否则会自动把内容交给另一个接收方。
    void requireConsent(Long familyId, String feature, FamilyAiConfigService.AiConfig model) {
        try {
            consent.require(familyId, feature, model);
        } catch (RuntimeException unavailable) {
            throw new AiConsentService.Required();
        }
    }

    /** 各能力配置状态(Playground):能力→available/model,另附统一超时;模型名非敏感(仅模型标识) */
    public Map<String, Object> status(Long familyId) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("chat", capability(familyId, AiConst.FEATURE_CHAT));
        out.put("image", capability(familyId, AiConst.FEATURE_IMAGE));
        out.put("weatherImage", capability(familyId, AiConst.FEATURE_WEATHER_IMAGE));
        out.put("asr", capability(familyId, AiConst.FEATURE_ASR));
        return out;
    }

    public Map<String, Object> capability(Long familyId, String featureCode) {
        FamilyAiConfigService.AiConfig c = familyAiConfigService.resolveForFeature(familyId, featureCode);
        boolean available = familyAiConfigService.isAvailable(c);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("available", available);
        m.put("model", c.model() == null ? "" : c.model().trim());
        m.put("timeoutMs", c.timeoutMs());
        return m;
    }

    /** 多轮消息对话,返回首条回复文本(messages 元素含 role 与 content,temperature 缺省 0.2) */
    public String chat(Long familyId, List<Map<String, String>> messages) {
        return chat(familyId, messages, null);
    }

    /** 多轮消息对话带自定义采样温度(Playground 调参用);主模型报错时回退兜底模型(容灾) */
    public String chat(Long familyId, List<Map<String, String>> messages, Double temperature) {
        FamilyAiConfigService.Chain chain = familyAiConfigService.resolveChain(familyId, AiConst.FEATURE_CHAT);
        try {
            return doChat(familyId, AiConst.FEATURE_CHAT, chain.primary(), messages, false, temperature);
        } catch (RuntimeException e) {
            if (e instanceof AiConsentService.Required) throw e;
            if (chain.hasFallback()) {
                log.warn("[AI对话] 主模型失败,回退兜底模型 err={}", e.getMessage());
                return doChat(familyId, AiConst.FEATURE_CHAT, chain.fallback(), messages, false, temperature);
            }
            throw e;
        }
    }

    /** 单轮问答并解析 JSON 回复:JSON 模式 + markdown 围栏容错;featureCode 指定用哪个功能绑定的模型 */
    public JsonNode chatJson(Long familyId, String featureCode, String systemPrompt, String userContent) {
        List<Map<String, String>> messages = new ArrayList<>();
        messages.add(message("system", systemPrompt));
        messages.add(message("user", userContent));
        return parseJson(doChat(familyId, featureCode,
                familyAiConfigService.resolveForFeature(familyId, featureCode), messages, true, null));
    }

    /** 单轮看图问答并解析 JSON 回复:content 数组携带文本 + data URL 图片,按功能绑定模型(主/兜底) */
    public JsonNode visionJson(Long familyId, String featureCode, String systemPrompt, String userPrompt,
                               String imageDataUrl) {
        List<Map<String, Object>> messages = new ArrayList<>();
        messages.add(Map.of("role", "system", "content", systemPrompt));
        messages.add(Map.of("role", "user", "content", List.of(
                Map.of("type", "text", "text", userPrompt),
                Map.of("type", "image_url", "image_url", Map.of("url", imageDataUrl)))));
        FamilyAiConfigService.Chain chain = familyAiConfigService.resolveChain(familyId, featureCode);
        try {
            return parseJson(doChat(familyId, featureCode, chain.primary(), messages, true, 0.3));
        } catch (RuntimeException e) {
            if (e instanceof AiConsentService.Required) throw e;
            if (chain.hasFallback()) {
                log.warn("[AI看图] 主模型失败,回退兜底模型 err={}", e.getMessage());
                return parseJson(doChat(familyId, featureCode, chain.fallback(), messages, true, 0.3));
            }
            throw e;
        }
    }

    /** 单轮问答并解析 JSON 回复:显式指定模型配置(找物/放物用兜底模型时传 fallback 配置) */
    public JsonNode chatJson(Long familyId, String featureCode, FamilyAiConfigService.AiConfig c,
                             String systemPrompt, String userContent) {
        List<Map<String, String>> messages = new ArrayList<>();
        messages.add(message("system", systemPrompt));
        messages.add(message("user", userContent));
        return parseJson(doChat(familyId, featureCode, c, messages, true, null));
    }

    private String doChat(Long familyId, String featureCode, FamilyAiConfigService.AiConfig c,
                          List<?> messages, boolean jsonMode, Double temperature) {
        return requestMessage(familyId, featureCode, c, messages, jsonMode, temperature, List.of(),
                Integer.MAX_VALUE).path("content").asText();
    }

    /** 保留调用标识和参数,供助手将工具结果回传给同一轮对话。 */
    public JsonNode chatWithTools(Long familyId, List<Map<String, Object>> messages,
                                  List<Map<String, Object>> tools, long deadline) {
        var chain = familyAiConfigService.resolveChain(familyId, AiConst.FEATURE_ASSISTANT);
        try {
            return assistantMessage(familyId, chain.primary(), messages, tools, deadline);
        } catch (BizException e) {
            if (!chain.hasFallback() || e.getCode() == ResultCode.BAD_REQUEST.getCode()) throw e;
            return assistantMessage(familyId, chain.fallback(), messages, tools, deadline);
        }
    }

    private JsonNode assistantMessage(Long familyId, FamilyAiConfigService.AiConfig config,
                                      List<Map<String, Object>> messages, List<Map<String, Object>> tools, long deadline) {
        long remaining = deadline - System.currentTimeMillis();
        if (remaining <= 0) throw new BizException(ResultCode.BAD_REQUEST, "这次对话已超时，请稍后再试");
        return requestMessage(familyId, AiConst.FEATURE_ASSISTANT, config, messages, false, null, tools,
                (int) Math.min(Integer.MAX_VALUE, remaining));
    }

    private JsonNode requestMessage(Long familyId, String featureCode, FamilyAiConfigService.AiConfig c,
                                    List<?> messages, boolean jsonMode, Double temperature,
                                    List<Map<String, Object>> tools, int maxTimeout) {
        if (c == null || !notBlank(c.baseUrl()) || !notBlank(c.apiKey()) || !notBlank(c.model())) {
            throw new BizException(ResultCode.BAD_REQUEST, "AI 服务未配置,请家长在设置-家庭 AI 配置中填写");
        }
        long t0 = System.currentTimeMillis();
        boolean success = false;
        String errorMsg = null;
        try {
            String url = stripTrailingSlash(c.baseUrl()) + "/chat/completions";
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("model", c.model().trim());
            body.put("temperature", temperature == null ? 0.2 : temperature);
            if (!tools.isEmpty()) {
                body.put("tools", tools);
                body.put("tool_choice", "auto");
            }
            if (jsonMode) {
                body.put("response_format", Map.of("type", "json_object"));
            }
            Map<String, String> headers = Map.of(
                    "Content-Type", "application/json",
                    "Authorization", "Bearer " + decryptIfEnc(c.apiKey()));
            if (AiConst.FEATURE_ASSISTANT.equals(featureCode)) {
                boolean context;
                try {
                    context = consent.authorizeAssistant(familyId, c);
                } catch (RuntimeException denied) {
                    throw new AiConsentService.Required();
                }
                // 在选定主或备用接收方之后才生成请求体，不能复用另一个模型的决定。
                body.put("messages", context ? messages : AssistantTurn.questionOnly(messages));
            } else {
                requireConsent(familyId, featureCode, c);
                body.put("messages", messages);
            }
            ThirdPartyHttp.Resp resp = ThirdPartyHttp.request("ai", "POST", url, headers,
                    mapper.writeValueAsBytes(body), Math.min(c.timeoutMs(), maxTimeout));
            // 部分兼容端点不支持 response_format,400 且报文提到该字段时去掉重试一次
            if (resp.status() == 400 && jsonMode && resp.body() != null && resp.body().contains("response_format")) {
                body.remove("response_format");
                requireConsent(familyId, featureCode, c);
                resp = ThirdPartyHttp.request("ai", "POST", url, headers,
                        mapper.writeValueAsBytes(body), c.timeoutMs());
            }
            if (!resp.ok()) {
                if (!tools.isEmpty() && resp.status() == 400 && resp.body() != null && resp.body().contains("tool")) {
                    throw new BizException(ResultCode.BAD_REQUEST, "当前模型不支持工具调用，请在家庭 AI 设置中更换模型");
                }
                log.warn("[AI] 服务返回异常 status={}", resp.status());
                throw new BizException(ResultCode.INTERNAL_ERROR, "AI 服务暂时不可用,请稍后重试");
            }
            JsonNode root = mapper.readTree(resp.body());
            JsonNode response = root.path("choices").path(0).path("message");
            JsonNode content = response.path("content");
            if ((!content.isTextual() || content.asText().isBlank()) && (tools.isEmpty() || response.path("tool_calls").isEmpty())) {
                throw new BizException(ResultCode.INTERNAL_ERROR, "AI 返回内容为空");
            }
            success = true;
            return response;
        } catch (BizException e) {
            errorMsg = e.getMessage();
            throw e;
        } catch (Exception e) {
            errorMsg = e.getMessage();
            throw new BizException(ResultCode.INTERNAL_ERROR, "AI 服务调用失败:" + e.getMessage());
        } finally {
            logCall(familyId, featureCode, c, success ? "SUCCESS" : "FAIL",
                    (int) (System.currentTimeMillis() - t0), errorMsg);
        }
    }

    /** 剥 markdown 围栏后解析 JSON(部分模型即使 JSON 模式也会包 ```json) */
    private JsonNode parseJson(String content) {
        String text = content.trim();
        if (text.startsWith("```")) {
            int first = text.indexOf('\n');
            int last = text.lastIndexOf("```");
            if (first > 0 && last > first) {
                text = text.substring(first + 1, last).trim();
            }
        }
        try {
            return mapper.readTree(text);
        } catch (Exception e) {
            throw new BizException(ResultCode.INTERNAL_ERROR, "AI 返回格式无法解析");
        }
    }

    /** OpenAI 兼容图片生成:POST {base}/images/generations,返回 data 数组(元素含 url 或 b64_json);主报错回退兜底 */
    public List<Map<String, Object>> images(Long familyId, AiImageDTO dto) {
        return images(familyId, AiConst.FEATURE_IMAGE, dto);
    }

    /** OpenAI 兼容图片生成:指定 featureCode(如 WEATHER_IMAGE 天气生图),按该功能绑定的模型解析 */
    public List<Map<String, Object>> images(Long familyId, String featureCode, AiImageDTO dto) {
        // 未授权的访问只能读冷却期内的旧图，不能占用全家 16 小时的生成窗口。
        boolean weather = AiConst.FEATURE_WEATHER_IMAGE.equals(featureCode);
        if (weather && weatherImageCooling(familyId)) return cachedWeatherImage(familyId);
        FamilyAiConfigService.Chain chain = familyAiConfigService.resolveChain(familyId, featureCode);
        if (weather) {
            requireConsent(familyId, featureCode, chain.primary());
            if (!acquireWeatherImageSlot(familyId)) return cachedWeatherImage(familyId);
        }
        try {
            return doImages(familyId, featureCode, chain.primary(), dto);
        } catch (RuntimeException e) {
            if (e instanceof AiConsentService.Required) throw e;
            if (chain.hasFallback()) {
                log.warn("[AI图片] 主模型失败,回退兜底模型 err={}", e.getMessage());
                return doImages(familyId, featureCode, chain.fallback(), dto);
            }
            throw e;
        }
    }

    private List<Map<String, Object>> cachedWeatherImage(Long familyId) {
        String latest = albumService.latestWeatherImageUrl(familyId);
        return latest == null ? List.of() : List.of(Map.of("url", latest, "cached", true));
    }

    private boolean weatherImageCooling(Long familyId) {
        try {
            return Boolean.TRUE.equals(redis.hasKey("ihomy:ai:weather:cooldown:" + familyId));
        } catch (RuntimeException ignored) {
            return false; // 沿用原有 setIfAbsent 处理 Redis 故障，仍须通过授权。
        }
    }

    /** 占用天气生图的生成窗口:首次尝试占位 16 小时;窗口内再次请求返回 false。Redis 异常时放行,不阻塞出图 */
    private boolean acquireWeatherImageSlot(Long familyId) {
        if (familyId == null) return true;
        String key = "ihomy:ai:weather:cooldown:" + familyId;
        try {
            Boolean first = redis.opsForValue().setIfAbsent(key, String.valueOf(System.currentTimeMillis()), WEATHER_IMAGE_COOLDOWN);
            if (Boolean.FALSE.equals(first)) {
                log.info("[AI] 天气生图冷却中,跳过本次生成 family={}", familyId);
                return false;
            }
            return true;
        } catch (Exception e) {
            log.warn("[AI] 天气生图冷却检查失败,放行本次生成 family={} err={}", familyId, e.getMessage());
            return true;
        }
    }

    Map<String,Object> privatePicture(Long familyId, FamilyAiConfigService.AiConfig config, String prompt, String source) {
        var dto = new AiImageDTO();
        dto.setPrompt(prompt);
        dto.setN(1);
        dto.setSize("1920x1920");
        if (source != null) dto.setImageUrls(List.of(source));
        return doImages(familyId,AiConst.FEATURE_IMAGE,config,dto,false).getFirst();
    }

    private List<Map<String, Object>> doImages(Long familyId, String featureCode, FamilyAiConfigService.AiConfig c, AiImageDTO dto) {
        return doImages(familyId,featureCode,c,dto,true);
    }

    private List<Map<String, Object>> doImages(Long familyId, String featureCode, FamilyAiConfigService.AiConfig c, AiImageDTO dto, boolean allowRetry) {
        if (c == null || !notBlank(c.baseUrl()) || !notBlank(c.apiKey()) || !notBlank(c.model())) {
            throw new BizException(ResultCode.BAD_REQUEST, "AI 图片生成未配置,请家长在设置-家庭 AI 配置中填写");
        }
        requireText(dto.getPrompt(), "请填写图片描述");
        long t0 = System.currentTimeMillis();
        boolean success = false;
        String errorMsg = null;
        try {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("model", c.model().trim());
            body.put("prompt", dto.getPrompt().trim());
            // Seedream 5.0 pro 不支持组图(sequential_image_generation)且仅出单图;强制单图,
            // 不传组图字段、n 恒为 1——避免把 lite 的组图/多图规则套到 pro 上被方舟拒绝
            boolean pro = detectImageEngine(c) == ImageEngine.SEEDREAM_PRO;
            // 组图模式由 sequential_image_generation 驱动,此时不再传 n(避免两者语义冲突)
            boolean groupMode = !pro && "auto".equals(dto.getSequentialMode());
            if (groupMode) {
                body.put("sequential_image_generation", "auto");
                Map<String, Object> seqOpts = new LinkedHashMap<>();
                int maxImages = dto.getSequentialMaxImages() == null ? 4 : dto.getSequentialMaxImages();
                seqOpts.put("max_images", Math.min(Math.max(maxImages, 1), 10));
                body.put("sequential_image_generation_options", seqOpts);
            } else {
                int n;
                if (pro) {
                    n = 1;
                } else {
                    n = dto.getN() == null || dto.getN() < 1 ? 1 : Math.min(dto.getN(), 4);
                }
                body.put("n", n);
            }
            if (dto.getImageUrls() != null && !dto.getImageUrls().isEmpty()) {
                List<String> refs = dto.getImageUrls().stream()
                        .filter(s -> s != null && !s.isBlank())
                        .limit(10)
                        .toList();
                if (!refs.isEmpty()) {
                    body.put("image", refs.size() == 1 ? refs.get(0) : refs);
                }
            }
            if (notBlank(dto.getSize())) {
                body.put("size", adaptImageSize(dto.getSize().trim(), pro));
            }
            // 可选参数:仅在前端显式给出时透传(null=用模型默认,不进请求体)
            if (dto.getSeed() != null && dto.getSeed() >= 0) {
                body.put("seed", Math.min(dto.getSeed(), 2147483647L));
            }
            if (dto.getGuidanceScale() != null) {
                body.put("guidance_scale", Math.min(Math.max(dto.getGuidanceScale(), 1.0), 10.0));
            }
            if (dto.getWatermark() != null) {
                body.put("watermark", dto.getWatermark());
            }
            // 透明背景抠图(Seedream 5.0 pro):background=transparent,须配合 image 输入(PNG 且含透明像素)
            if (notBlank(dto.getBackground())) {
                body.put("background", dto.getBackground());
            }
            body.put("response_format", "b64_json".equals(dto.getResponseFormat()) ? "b64_json" : "url");
            Map<String, String> headers = Map.of(
                    "Content-Type", "application/json",
                    "Authorization", "Bearer " + decryptIfEnc(c.apiKey()));
            String url = stripTrailingSlash(c.baseUrl()) + "/images/generations";
            requireConsent(familyId, featureCode, c);
            ThirdPartyHttp.Resp resp = ThirdPartyHttp.request("ai", "POST", url, headers,
                    mapper.writeValueAsBytes(body), c.timeoutMs());
            // 个别端点不支持 response_format,400 且报文提到该字段时去掉重试一次
            if (allowRetry && resp.status() == 400 && resp.body() != null && resp.body().contains("response_format")) {
                body.remove("response_format");
                requireConsent(familyId, featureCode, c);
                resp = ThirdPartyHttp.request("ai", "POST", url, headers,
                        mapper.writeValueAsBytes(body), c.timeoutMs());
            }
            if (!resp.ok()) {
                log.warn("[AI] 图片生成返回异常 status={}", resp.status());
                throw new BizException(ResultCode.INTERNAL_ERROR, "AI 生图暂时不可用,请稍后重试");
            }
            JsonNode data = mapper.readTree(resp.body()).path("data");
            if (!data.isArray() || data.isEmpty()) {
                throw new BizException(ResultCode.INTERNAL_ERROR, "AI 图片生成返回格式异常");
            }
            List<Map<String, Object>> out = new ArrayList<>();
            for (JsonNode item : data) {
                out.add(mapper.convertValue(item, MAP_TYPE));
            }
            success = true;
            return out;
        } catch (BizException e) {
            errorMsg = e.getMessage();
            throw e;
        } catch (Exception e) {
            errorMsg = e.getMessage();
            throw new BizException(ResultCode.INTERNAL_ERROR, "AI 图片生成调用失败:" + e.getMessage());
        } finally {
            logCall(familyId, featureCode, c, success ? "SUCCESS" : "FAIL",
                    (int) (System.currentTimeMillis() - t0), errorMsg);
        }
    }

    /** 图片模型引擎:按 model 名归一化区分 Seedream 5.0 pro(仅单图、size 规则不同)与其它(组图兼容) */
    private enum ImageEngine { GENERIC, SEEDREAM, SEEDREAM_PRO }

    /** 识别绑定的图片模型属于哪个引擎:pro 走单图+pro size 规则,其余保持组图+通用规则 */
    private ImageEngine detectImageEngine(FamilyAiConfigService.AiConfig c) {
        if (c == null || !notBlank(c.model())) return ImageEngine.GENERIC;
        String m = c.model().trim().toLowerCase();
        boolean seedream = m.contains("seedream");
        if (seedream && m.contains("pro")) return ImageEngine.SEEDREAM_PRO;
        if (seedream) return ImageEngine.SEEDREAM;
        return ImageEngine.GENERIC;
    }

    /** Seedream 5.0 pro 与 lite 的 size 规则不同(pro:档位 1K/1.5K/2K、方式2 总像素 [921600,4624220];
     * lite:档位 2K/3K/4K、[3686400,16777216])。前端可能按 lite 规则传尺寸,给 pro 用会被方舟拒绝,
     * 这里按引擎归一化:pro 档位 3K/4K 回落 2K,WxH 越界按比例缩放回 pro 范围。 */
    private String adaptImageSize(String size, boolean pro) {
        if (!pro || size == null || size.isBlank()) return size;
        String s = size.trim();
        if (s.matches("(?i)^[1-9](\\.5)?K$")) {
            String k = s.toUpperCase();
            return ("3K".equals(k) || "4K".equals(k)) ? "2K" : s;
        }
        String[] parts = s.split("[xX\\*]");
        if (parts.length == 2) {
            try {
                long w = Long.parseLong(parts[0].trim());
                long h = Long.parseLong(parts[1].trim());
                long px = w * h;
                final long MIN = 921600L, MAX = 4624220L;
                if (px >= MIN && px <= MAX) return s;
                double scale = px > MAX ? Math.sqrt((double) MAX / px) : Math.sqrt((double) MIN / px);
                long nw = Math.max(1, Math.round(w * scale));
                long nh = Math.max(1, Math.round(h * scale));
                return nw + "x" + nh;
            } catch (NumberFormatException ignored) {
                // 解析失败走下方兜底
            }
        }
        return "1536x1024";
    }

    /** 百度短语音识别 API 单次上限约 10MB(且需整段 base64),超限拒绝以免整包压进堆 */
    private static final long MAX_BAIDU_BYTES = 10L * 1024 * 1024;

    /** 语音识别:OpenAI 兼容 multipart(/audio/transcriptions)或百度短语音(provider=BAIDU);主报错/空结果回退兜底 */
    public Map<String, Object> transcribe(Long familyId, MultipartFile audio, String language, Integer rate) {
        FamilyAiConfigService.Chain chain = familyAiConfigService.resolveChain(familyId, AiConst.FEATURE_ASR);
        try {
            Map<String, Object> out = doTranscribe(chain.primary(), familyId, audio, language, rate);
            if (out != null && !String.valueOf(out.getOrDefault("text", "")).isBlank()) return out;
            if (chain.hasFallback()) {
                log.warn("[AI语音] 主模型空结果,回退兜底模型");
                return doTranscribe(chain.fallback(), familyId, audio, language, rate);
            }
            return out;
        } catch (RuntimeException e) {
            if (e instanceof AiConsentService.Required) throw e;
            if (chain.hasFallback()) {
                log.warn("[AI语音] 主模型失败,回退兜底模型 err={}", e.getMessage());
                return doTranscribe(chain.fallback(), familyId, audio, language, rate);
            }
            throw e;
        }
    }

    private Map<String, Object> doTranscribe(FamilyAiConfigService.AiConfig c, Long familyId, MultipartFile audio,
                                             String language, Integer rate) {
        boolean baidu = c != null && AiConst.PROVIDER_BAIDU.equals(c.provider());
        if (!baidu && (c == null || !notBlank(c.baseUrl()) || !notBlank(c.apiKey()) || !notBlank(c.model()))) {
            throw new BizException(ResultCode.BAD_REQUEST, "AI 语音识别未配置,请家长在设置-家庭 AI 配置中填写");
        }
        long t0 = System.currentTimeMillis();
        boolean success = false;
        String errorMsg = null;
        try {
            Map<String, Object> out = baidu
                    ? transcribeBaidu(c, familyId, audio, rate)
                    : transcribeOpenAi(c, familyId, audio, language, rate);
            success = true;
            return out;
        } catch (BizException e) {
            errorMsg = e.getMessage();
            throw e;
        } catch (Exception e) {
            errorMsg = e.getMessage();
            throw new BizException(ResultCode.INTERNAL_ERROR, "AI 语音识别调用失败:" + e.getMessage());
        } finally {
            logCall(familyId, AiConst.FEATURE_ASR, c, success ? "SUCCESS" : "FAIL",
                    (int) (System.currentTimeMillis() - t0), errorMsg);
        }
    }

    /** OpenAI 兼容语音识别:multipart(/audio/transcriptions),音频流式写入请求体,不整包入堆 */
    private Map<String, Object> transcribeOpenAi(FamilyAiConfigService.AiConfig c, Long familyId, MultipartFile audio,
                                                 String language, Integer rate) throws Exception {
        if (audio == null || audio.isEmpty()) {
            throw new BizException(ResultCode.BAD_REQUEST, "请上传音频文件");
        }
        String boundary = "ihomy-ai-" + UUID.randomUUID().toString().replace("-", "");
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("model", c.model().trim());
        if (notBlank(language)) {
            fields.put("language", language.trim());
        }
        String filename = audio.getOriginalFilename();
        if (filename == null || filename.isBlank()) filename = "audio.wav";
        byte[] head = multipartHead(boundary, fields, "file", filename, audio.getContentType());
        byte[] tail = multipartTail(boundary);
        long contentLength = head.length + audio.getSize() + tail.length;
        Map<String, String> headers = Map.of(
                "Content-Type", "multipart/form-data; boundary=" + boundary,
                "Authorization", "Bearer " + decryptIfEnc(c.apiKey()));
        String url = stripTrailingSlash(c.baseUrl()) + "/audio/transcriptions";
        requireConsent(familyId, AiConst.FEATURE_ASR, c);
        ThirdPartyHttp.Resp resp = ThirdPartyHttp.requestStreaming("ai", "POST", url, headers, contentLength, out -> {
            out.write(head);
            try (InputStream in = audio.getInputStream()) {
                in.transferTo(out);
            }
            out.write(tail);
        }, c.timeoutMs());
        if (!resp.ok()) {
            log.warn("[AI] 语音识别返回异常 status={}", resp.status());
            throw new BizException(ResultCode.INTERNAL_ERROR, "语音识别服务暂时不可用,请稍后重试");
        }
        String text = mapper.readTree(resp.body()).path("text").asText("");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("text", text);
        return out;
    }

    /** 百度短语音识别:access_token 由 BaiduAsrClient 缓存换取;format 按扩展名推断,rate 缺省 16000 */
    private Map<String, Object> transcribeBaidu(FamilyAiConfigService.AiConfig c, Long familyId,
                                                MultipartFile audio, Integer rate) {
        if (!notBlank(c.baseUrl()) || !notBlank(c.apiKey()) || !notBlank(c.model())) {
            throw new BizException(ResultCode.BAD_REQUEST, "百度语音识别未配置,请家长在设置-家庭 AI 配置中填写");
        }
        if (!notBlank(c.secretKey())) {
            throw new BizException(ResultCode.BAD_REQUEST, "百度语音识别缺 Secret Key,请在模型配置中填写");
        }
        if (audio == null || audio.isEmpty()) {
            throw new BizException(ResultCode.BAD_REQUEST, "请上传音频文件");
        }
        if (audio.getSize() > MAX_BAIDU_BYTES) {
            throw new BizException(ResultCode.BAD_REQUEST, "音频过长,请换一段更短的音频重试");
        }
        int r = rate == null ? 16000 : rate;
        if (r != 16000 && r != 8000) {
                throw new BizException(ResultCode.BAD_REQUEST, "音频格式不支持,请换一段音频重试");
        }
        byte[] bytes;
        try {
            bytes = audio.getBytes();
        } catch (IOException e) {
            throw new BizException(ResultCode.INTERNAL_ERROR, "音频读取失败,请重试");
        }
        requireConsent(familyId, AiConst.FEATURE_ASR, c);
        String text = baiduAsrClient.recognize(
                stripTrailingSlash(c.baseUrl()),
                decryptIfEnc(c.apiKey()),
                decryptIfEnc(c.secretKey()),
                c.model(),
                audioFormat(audio.getOriginalFilename()),
                r,
                "ihomy-family-" + familyId,
                bytes,
                c.timeoutMs(), () -> requireConsent(familyId, AiConst.FEATURE_ASR, c));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("text", text);
        return out;
    }

    /** 按文件扩展名推断百度音频 format:仅 wav/amr/m4a 显式,其余按 pcm */
    private String audioFormat(String filename) {
        if (filename == null) return "pcm";
        String lower = filename.toLowerCase();
        if (lower.endsWith(".wav")) return "wav";
        if (lower.endsWith(".amr")) return "amr";
        if (lower.endsWith(".m4a")) return "m4a";
        return "pcm";
    }

    /** 构建 multipart/form-data 头部字节(字段 + 单文件声明);文件体由调用方流式写入,不整包入堆 */
    private byte[] multipartHead(String boundary, Map<String, String> fields,
                                 String fileField, String filename, String mimeType) {
        StringBuilder sb = new StringBuilder();
        String prefix = "--" + boundary + "\r\n";
        for (Map.Entry<String, String> e : fields.entrySet()) {
            sb.append(prefix).append("Content-Disposition: form-data; name=\"").append(e.getKey())
                    .append("\"\r\n\r\n").append(e.getValue()).append("\r\n");
        }
        sb.append(prefix).append("Content-Disposition: form-data; name=\"").append(fileField)
                .append("\"; filename=\"").append(filename).append("\"\r\n")
                .append("Content-Type: ").append(mimeType == null || mimeType.isBlank()
                        ? "application/octet-stream" : mimeType).append("\r\n\r\n");
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    private byte[] multipartTail(String boundary) {
        return ("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8);
    }

    /** 密钥支持 ENC(...) 密文(盐值 sys_parameter.aes-salt) */
    String decryptIfEnc(String value) {
        String v = value == null ? "" : value.trim();
        if (v.startsWith("ENC(") && v.endsWith(")")) {
            return parameterService.decrypt(v);
        }
        return v;
    }

    /** 记录 AI 调用日志(report_ai):同步落库,失败不影响主流程(同 QWeatherProvider.logCall 套路)。 */
    void logCall(Long familyId, String featureCode, FamilyAiConfigService.AiConfig c,
                         String status, int costMs, String errorMsg) {
        try {
            AiLog entry = new AiLog();
            entry.setFamilyId(familyId);
            entry.setFeatureCode(featureCode);
            entry.setModel(c == null ? null : c.model());
            entry.setProvider(c == null ? null : c.provider());
            entry.setStatus(status);
            entry.setCostMs(costMs);
            if (errorMsg != null) {
                entry.setErrorMsg(errorMsg.length() > 500 ? errorMsg.substring(0, 500) : errorMsg);
            }
            aiLogMapper.insert(entry);
        } catch (Exception e) {
            log.error("[AI调用日志] 落库失败 feature={} family={}", featureCode, familyId, e);
        }
    }

    private Map<String, String> message(String role, String content) {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("role", role);
        m.put("content", content);
        return m;
    }

    private void requireText(String s, String msg) {
        if (s == null || s.isBlank()) throw new BizException(ResultCode.BAD_REQUEST, msg);
    }

    private String stripTrailingSlash(String s) {
        String t = s.trim();
        return t.endsWith("/") ? t.substring(0, t.length() - 1) : t;
    }

    private boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }

    private String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max) + "...";
    }
}
