package com.ihomy.service;

import com.ihomy.common.AiConst;
import com.ihomy.common.BizException;
import com.ihomy.common.RemoteImage;
import com.ihomy.common.ResultCode;
import com.ihomy.dto.AiImageDTO;
import com.ihomy.mapper.FamilyMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 博客 AI 封面:按标题与正文生成横版封面,并落盘到本地上传目录(第三方直链会过期,不直接存)。
 * 家庭级总开关存在 sys_family_info.blog_ai_cover_enabled(默认关闭);关闭时编辑页不显示入口。
 * 复用「图片生成(IMAGE)」功能绑定的模型,不再单独占一个功能位。
 */
@Service
@RequiredArgsConstructor
public class BlogAiCoverService {

    /** 正文送进提示词的字数上限:封面只需要主题轮廓,过多正文反而让画面发散 */
    private static final int MAX_EXCERPT = 400;
    /** 封面比例按编辑器预览的 16:9 出图(Seedream lite 最小像素阈值之上) */
    private static final String COVER_SIZE = "2560x1440";

    private final FamilyMapper familyMapper;
    private final FamilyAiConfigService familyAiConfigService;
    private final AiService aiService;
    private final FileService fileService;

    /** 家庭开关 + 图片模型是否已绑定可用(前端据此显示 AI 入口) */
    public Map<String, Object> status(Long familyId) {
        boolean enabled = familyId != null && Boolean.TRUE.equals(familyMapper.blogAiCoverEnabled(familyId));
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("enabled", enabled);
        m.put("available", enabled && imageAvailable(familyId));
        return m;
    }

    /** 总开关(家长):只控制入口是否出现,单次生成仍受模型绑定约束 */
    public void setEnabled(Long familyId, boolean enabled) {
        if (familyId == null) throw new BizException(ResultCode.FORBIDDEN);
        familyMapper.setBlogAiCoverEnabled(familyId, enabled);
    }

    /** 生成封面:标题必填,正文只取前 400 字做主题概要;返回落盘后的 /files 地址 */
    public Map<String, Object> generate(Long familyId, String title, String content) {
        if (familyId == null) throw new BizException(ResultCode.UNAUTHORIZED);
        String cleanTitle = title == null ? "" : title.trim();
        if (cleanTitle.isEmpty()) throw new BizException(ResultCode.BAD_REQUEST, "请先填写博客标题");
        if (!Boolean.TRUE.equals(familyMapper.blogAiCoverEnabled(familyId))) {
            throw new BizException(ResultCode.BAD_REQUEST, "本家庭还没有开启博客 AI 封面");
        }
        if (!imageAvailable(familyId)) {
            throw new BizException(ResultCode.BAD_REQUEST, "AI 图片生成未配置,请家长在设置-家庭 AI 配置中绑定图片模型");
        }
        AiImageDTO dto = new AiImageDTO();
        dto.setPrompt(coverPrompt(cleanTitle, content));
        dto.setSize(COVER_SIZE);
        dto.setN(1);
        // 直链会过期,要 b64 由服务端落盘
        dto.setResponseFormat("b64_json");
        dto.setWatermark(false);
        List<Map<String, Object>> images = aiService.images(familyId, AiConst.FEATURE_IMAGE, dto);
        Map<String, Object> first = images == null || images.isEmpty() ? null : images.get(0);
        if (first == null) throw new BizException(ResultCode.INTERNAL_ERROR, "AI 没有返回封面图片");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("url", persist(first));
        return out;
    }

    private boolean imageAvailable(Long familyId) {
        return familyId != null && familyAiConfigService.isAvailable(
                familyAiConfigService.resolveForFeature(familyId, AiConst.FEATURE_IMAGE));
    }

    /** 优先 b64 落盘;个别端点不支持 b64_json 时回退抓取临时直链,避免封面指向会过期的地址 */
    private String persist(Map<String, Object> image) {
        String name = "blog-cover-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"));
        Object b64 = image.get("b64_json");
        if (b64 instanceof String s && !s.isBlank()) {
            return fileService.upload(RemoteImage.decodeBase64(s), name + ".png", "image/png");
        }
        Object remote = image.get("url");
        if (remote instanceof String u && !u.isBlank()) {
            try {
                String ext = RemoteImage.extOf(u);
                Path tmp = RemoteImage.fetchToTemp(u);
                try {
                    return fileService.upload(tmp, name + "." + ext, RemoteImage.contentTypeOf(ext));
                } finally {
                    Files.deleteIfExists(tmp);
                }
            } catch (IOException e) {
                throw new BizException(ResultCode.INTERNAL_ERROR, "封面图片保存失败:" + e.getMessage());
            }
        }
        throw new BizException(ResultCode.INTERNAL_ERROR, "AI 没有返回可保存的封面图片");
    }

    private String coverPrompt(String title, String content) {
        String excerpt = plainText(content);
        StringBuilder sb = new StringBuilder();
        sb.append("为一篇家庭博客文章生成一张横版封面插画,画面完整、构图简洁,适合作为文章卡片封面。");
        sb.append("\n文章标题:").append(title.length() > 120 ? title.substring(0, 120) : title);
        if (!excerpt.isEmpty()) sb.append("\n内容概要:").append(excerpt);
        sb.append("\n风格:温和细腻的手绘插画,主体明确、层次清楚、色彩协调,氛围与文章主题一致。");
        sb.append("\n画面中不要出现任何文字、字母、数字、水印、边框或拼贴。");
        return sb.toString();
    }

    /** 正文摘成纯文本:去掉代码块与常见 Markdown 标记,压缩空白,截断到 400 字 */
    static String plainText(String content) {
        if (content == null || content.isBlank()) return "";
        String text = content
                .replaceAll("(?s)```.*?```", " ")
                .replaceAll("!\\[[^\\]]*]\\([^)]*\\)", " ")
                .replaceAll("\\[([^\\]]*)]\\([^)]*\\)", "$1")
                .replaceAll("(?m)^\\s{0,3}#{1,6}\\s*", "")
                .replaceAll("[*_`>~|]+", " ")
                .replaceAll("\\s+", " ")
                .trim();
        return text.length() > MAX_EXCERPT ? text.substring(0, MAX_EXCERPT) : text;
    }
}
