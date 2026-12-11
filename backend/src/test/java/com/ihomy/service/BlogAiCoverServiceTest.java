package com.ihomy.service;

import com.ihomy.common.AiConst;
import com.ihomy.common.BizException;
import com.ihomy.dto.AiImageDTO;
import com.ihomy.mapper.FamilyMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Base64;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 博客 AI 封面:开关/模型两道门 + 正文摘成提示词 + b64 落盘。
 */
class BlogAiCoverServiceTest {

    private static final Long FAMILY = 2L;

    private final FamilyMapper familyMapper = mock(FamilyMapper.class);
    private final FamilyAiConfigService configService = mock(FamilyAiConfigService.class);
    private final AiService aiService = mock(AiService.class);
    private final FileService fileService = mock(FileService.class);
    private final BlogAiCoverService service = new BlogAiCoverService(familyMapper, configService, aiService, fileService);

    private static FamilyAiConfigService.AiConfig imageConfig() {
        return new FamilyAiConfigService.AiConfig("https://ai.example.com", "key", "seedream", 60000, AiConst.TYPE_IMAGE,
                AiConst.PROVIDER_OPENAI, null);
    }

    private void modelAvailable() {
        FamilyAiConfigService.AiConfig cfg = imageConfig();
        when(configService.resolveForFeature(FAMILY, AiConst.FEATURE_IMAGE)).thenReturn(cfg);
        when(configService.isAvailable(cfg)).thenReturn(true);
    }

    @Test
    void statusNeedsBothSwitchAndModel() {
        when(familyMapper.blogAiCoverEnabled(FAMILY)).thenReturn(false);
        modelAvailable();
        assertThat(service.status(FAMILY)).containsEntry("enabled", false).containsEntry("available", false);

        when(familyMapper.blogAiCoverEnabled(FAMILY)).thenReturn(true);
        assertThat(service.status(FAMILY)).containsEntry("enabled", true).containsEntry("available", true);
    }

    @Test
    void generateRejectsBlankTitle() {
        assertThatThrownBy(() -> service.generate(FAMILY, "  ", "正文"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("标题");
        verify(aiService, never()).images(any(), anyString(), any());
    }

    @Test
    void generateRejectsWhenSwitchOff() {
        when(familyMapper.blogAiCoverEnabled(FAMILY)).thenReturn(false);
        assertThatThrownBy(() -> service.generate(FAMILY, "标题", "正文"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("还没有开启");
        verify(aiService, never()).images(any(), anyString(), any());
    }

    @Test
    void generatePersistsBase64ImageAndPromptUsesTitle() {
        when(familyMapper.blogAiCoverEnabled(FAMILY)).thenReturn(true);
        modelAvailable();
        String b64 = Base64.getEncoder().encodeToString(new byte[]{1, 2, 3});
        when(aiService.images(eq(FAMILY), eq(AiConst.FEATURE_IMAGE), any(AiImageDTO.class)))
                .thenReturn(List.of(Map.of("b64_json", b64)));
        when(fileService.upload(any(byte[].class), anyString(), eq("image/png"))).thenReturn("/files/covers/a.png");

        Map<String, Object> out = service.generate(FAMILY, "秋日小院", "## 标题\n\n今天在院子里收南瓜。");

        assertThat(out).containsEntry("url", "/files/covers/a.png");
        ArgumentCaptor<AiImageDTO> dto = ArgumentCaptor.forClass(AiImageDTO.class);
        verify(aiService).images(eq(FAMILY), eq(AiConst.FEATURE_IMAGE), dto.capture());
        assertThat(dto.getValue().getPrompt()).contains("秋日小院").contains("今天在院子里收南瓜");
        assertThat(dto.getValue().getResponseFormat()).isEqualTo("b64_json");
        assertThat(dto.getValue().getSize()).isEqualTo("2560x1440");
    }

    @Test
    void plainTextStripsMarkdownAndTruncates() {
        String text = BlogAiCoverService.plainText("""
                # 小院
                ```java
                int x = 1;
                ```
                今天[收南瓜](https://example.com)，**很**开心。
                """);
        assertThat(text).isEqualTo("小院 今天收南瓜， 很 开心。");
        assertThat(BlogAiCoverService.plainText("字".repeat(500))).hasSize(400);
    }
}
