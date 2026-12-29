package com.ihomy.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ihomy.common.AiConst;
import com.ihomy.entity.AiFeature;
import com.ihomy.entity.AiModel;
import com.ihomy.mapper.AiFeatureMapper;
import com.ihomy.mapper.AiModelMapper;
import com.ihomy.service.FamilyAiConfigService.AiConfig;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.*;

import static com.ihomy.common.AiConst.*;

/** 模型由家庭配置。协议类型不代表经营者身份，也不把连接路径、参数或凭证带到客户端。 */
@Component
@RequiredArgsConstructor
class AiConsentCatalog {
    private final AiFeatureMapper features;
    private final AiModelMapper models;

    record Use(String purpose, String data, String purposeEn, String dataEn) {}

    static final String CONTEXT = "ASSISTANT_CONTEXT";

    static String binding(String feature) {
        return CONTEXT.equals(feature) ? FEATURE_ASSISTANT : feature;
    }

    static final Map<String, Use> USES = Map.of(
            FEATURE_ITEM_FIND, new Use("查找物品", "本地查找未命中时的找物描述",
                    "Find items", "Your search description when local search cannot find a match"),
            FEATURE_ITEM_PUT, new Use("整理物品", "存放描述及可见的房屋、房间、家具和物品清单（含名称和编号）",
                    "Organize items", "Your description and visible homes, rooms, furniture and items, including names and IDs"),
            FEATURE_CHAT, new Use("对话与食谱建议", "问题、相关对话记录、所选图片或食材等输入",
                    "Chat and recipes", "Prompts, relevant conversation history, selected images or food details"),
            FEATURE_ASSISTANT, new Use("家庭助手问答", "本次问题和通用工具说明。请勿在问题里填写不希望发送的隐私资料",
                    "Family assistant", "Your current question and general tool descriptions. Leave out private details you do not want to share"),
            CONTEXT, new Use("助手敏感上下文", "先同意助手问答。为结合历史和家庭记录回答，可发送历史对话、角色、页面、时间和工具结果，包括成员、日程、物品、设备、账户余额、交易明细和备注，以及本人睡眠、步数、距离、活动消耗、锻炼、心率、血氧、体重和记录时间、来源。接收方可能据此了解生活习惯、财务和健康状况。拒绝不影响普通问答或查看记录",
                    "Sensitive assistant context", "Requires assistant permission. For answers based on past and household records, shares history, role, page, time and tool results, including members, schedules, items, devices, balances, transactions and notes, plus your health summary (sleep, steps, distance, energy, exercise, heart rate, oxygen levels, weight, recording times and sources). This can reveal habits, finances and health. You can still ask questions and view records without it"),
            FEATURE_IMAGE, new Use("生成图片与封面", "提示词、文章标题和正文摘录、参考图或图片链接及生成参数",
                    "Images and covers", "Prompts, article titles and excerpts, reference images or links and generation settings"),
            FEATURE_WEATHER_IMAGE, new Use("生成天气配图", "天气、时间和地点等生成提示，可能由天气页面自动触发",
                    "Weather images", "Weather, time and location prompts, possibly sent automatically by the weather page"),
            FEATURE_ASR, new Use("语音转文字", "录音、语言、文件名和格式，部分接口另需家庭标识",
                    "Speech to text", "Audio, language, file name and format, and a family identifier for some services"),
            FEATURE_PHOTO_CAPTION, new Use("照片标题与描述", "照片和已有标题、描述。家庭开启自动生成后，也包括你新上传的照片",
                    "Photo captions", "Photos and existing captions, including your new uploads if automatic captioning is on"),
            FEATURE_OSS_UPGRADE_EVAL, new Use("评估组件升级", "组件名称、版本、用途、许可证和仓库地址",
                    "Component updates", "Component names, versions, purpose, licenses and repository links"));

    record Slot(String feature, boolean fallback) {
        String kind() {
            return (fallback ? "AI_F_" : "AI_P_") + feature;
        }
    }

    /** 仅在服务内部比较地址和模型，不作为响应或日志参数。 */
    record Target(long id, String label, String origin, String type, String provider, String url, String model) {
        boolean matches(AiConfig actual) {
            return actual != null && Objects.equals(url, actual.baseUrl()) && Objects.equals(model, actual.model())
                    && Objects.equals(type, actual.type()) && Objects.equals(provider, actual.provider());
        }

        boolean sameDestination(Target other) {
            return other != null && Objects.equals(url, other.url) && Objects.equals(model, other.model)
                    && Objects.equals(type, other.type) && Objects.equals(provider, other.provider);
        }

        @Override public String toString() { return "Target[" + id + "]"; }
    }

    // 配置列表和单次发送都只查两批非凭证字段。不能用 listModels，它还会创建本地模型。
    Map<Slot, Target> load(long family, String only) {
        var bindings = features.selectList(new LambdaQueryWrapper<AiFeature>()
                .eq(AiFeature::getFamilyId, family).eq(only != null, AiFeature::getFeatureCode, binding(only)));
        Set<Long> ids = new HashSet<>();
        for (var b : bindings) {
            if (b.getModelId() != null) ids.add(b.getModelId());
            if (b.getFallbackModelId() != null) ids.add(b.getFallbackModelId());
        }
        if (ids.isEmpty()) return Map.of();
        Map<Long, AiModel> byId = new HashMap<>();
        for (var m : models.selectList(new LambdaQueryWrapper<AiModel>()
                .select(AiModel::getId, AiModel::getFamilyId, AiModel::getName, AiModel::getType,
                        AiModel::getProvider, AiModel::getBaseUrl, AiModel::getModel)
                .eq(AiModel::getFamilyId, family).in(AiModel::getId, ids))) {
            if (Objects.equals(m.getFamilyId(), family)) byId.put(m.getId(), m);
        }
        Map<Slot, Target> result = new LinkedHashMap<>();
        for (var binding : bindings) {
            String feature = binding.getFeatureCode();
            if (!Objects.equals(binding.getFamilyId(), family) || !AiConst.FEATURES.contains(feature)) continue;
            var primary = target(feature, byId.get(binding.getModelId()));
            var backup = target(feature, byId.get(binding.getFallbackModelId()));
            if (primary != null) result.put(new Slot(feature, false), primary);
            // 两条凭证访问同一个模型和地址时，数据接收方只有一个。
            if (backup != null && !backup.sameDestination(primary)) result.put(new Slot(feature, true), backup);
        }
        return result;
    }

    private static Target target(String feature, AiModel model) {
        if (model == null || model.getType() == null || TYPE_LOCAL.equals(model.getType())
                || !AiConst.allowedTypes(feature).contains(model.getType())) return null;
        String provider = model.getProvider();
        if (provider == null || provider.isBlank()) provider = PROVIDER_OPENAI;
        String name = Objects.toString(model.getName(), "").replaceAll("[\\p{Cc}\\p{Cf}]", "").strip();
        return new Target(model.getId(), name, origin(model.getBaseUrl()), model.getType(),
                provider, model.getBaseUrl(), model.getModel());
    }

    static String origin(String address) {
        if (address == null) return "";
        try {
            var uri = URI.create(address);
            if (!("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))
                    || uri.getHost() == null || uri.getRawUserInfo() != null || uri.getRawFragment() != null
                    || uri.getPort() > 65535 || uri.getPort() == 0) return "";
            return uri.getScheme().toLowerCase(Locale.ROOT) + "://" + uri.getHost().toLowerCase(Locale.ROOT)
                    + (uri.getPort() < 0 ? "" : ":" + uri.getPort());
        } catch (IllegalArgumentException ignored) {
            return "";
        }
    }
}
