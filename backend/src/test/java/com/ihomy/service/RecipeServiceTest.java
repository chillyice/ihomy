package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.common.RecipeSteps;
import com.ihomy.dto.RecipeDTO;
import com.ihomy.entity.Recipe;
import com.ihomy.mapper.RecipeMapper;
import com.ihomy.mapper.SysUserMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RecipeServiceTest {
    private static final String STEPS = """
            [{"audio_url":"/files/recipes/7/123_abc.m4a"},
             {"content":"加盐","heat":"MEDIUM","timer_seconds":90,
              "ingredients":[{"name":"盐","quantity":"1","unit":"克"}],
              "video_url":"/files/recipes/7/124_def.mp4","image_url":"/demo/dish.svg"}]
            """;
    private final RecipeMapper recipes = mock(RecipeMapper.class);
    private final RecipeService service = new RecipeService(recipes, mock(SysUserMapper.class));

    @Test
    void roundTripAndGuestFiltering() {
        RecipeDTO form = new RecipeDTO();
        form.setSteps(STEPS);
        form.setStepVersion(2);
        Recipe recipe = service.create(5L, 7L, form);
        when(recipes.selectById(8L)).thenReturn(recipe);
        assertThat(service.detail(8L, 7L).get("steps")).isEqualTo(STEPS);
        assertThat((String) service.detail(8L, 7L, true).get("steps"))
                .contains("/demo/dish.svg", "MEDIUM").doesNotContain("/files/recipes/");
        assertThatThrownBy(() -> service.detail(8L, null)).isInstanceOf(BizException.class);
        assertThatThrownBy(() -> service.detail(8L, 9L)).isInstanceOf(BizException.class);
        assertThatThrownBy(() -> service.update(8L, 7L, 2L, false, form)).isInstanceOf(BizException.class);
        form.setSteps("[]");
        form.setStepVersion(null);
        assertThatThrownBy(() -> service.update(8L, 7L, 5L, false, form))
                .isInstanceOf(BizException.class).hasMessageContaining("更新应用");
        form.setStepVersion(2);
        assertThat(service.update(8L, 7L, 5L, false, form).getSteps()).isEqualTo("[]");
    }

    @Test
    void acceptsLegacyAndRejectsBadStepValuesAndForeignRecordings() {
        String legacy = "[{\"content\":\"切片\",\"video_url\":\"/files/files/2026/demo.mp4\"}]";
        RecipeSteps.validate(legacy, legacy, null, 7L);
        for (String invalid : new String[]{"{", "{}", "[{\"timer_seconds\":-1}]", "[{\"timer_seconds\":86400}]",
                "[{\"timer_seconds\":1.5}]", "[{\"heat\":\"max\"}]", "[{\"ingredients\":[{}]}]",
                "[{\"content\":{}}]", "[{\"ingredients\":[{\"name\":\"盐\",\"quantity\":[]}]}]",
                "[{\"audio_url\":\"https://example.test/x.mp3\"}]", STEPS.replace("/7/", "/8/")}) {
            assertThatThrownBy(() -> RecipeSteps.validate(invalid, null, 2, 7L)).isInstanceOf(BizException.class);
        }
    }

    @Test
    void storesOriginalsUnderFamilyWithoutPublishingUserNames(@TempDir Path temp) throws Exception {
        FileService files = new FileService();
        ReflectionTestUtils.setField(files, "uploadDir", temp.toString());
        ReflectionTestUtils.setField(files, "urlPrefix", "/files");
        var wav = new MockMultipartFile("file", "private.WAV", "audio/wav", new byte[]{1, 2, 3});
        String url = files.uploadRecipeMedia(wav, 9L);
        assertThat(url).startsWith("/files/recipes/9/").endsWith(".wav").doesNotContain("private");
        assertThat(Files.size(temp.resolve(url.substring("/files/".length())))).isEqualTo(3);
        RecipeSteps.validate("[{\"audio_url\":\"" + url + "\"}]", null, 2, 9L);
        assertThatThrownBy(() -> files.uploadRecipeMedia(wav, null)).isInstanceOf(BizException.class);
        assertThatThrownBy(() -> files.uploadRecipeMedia(
                new MockMultipartFile("file", "a.html", "image/jpeg", new byte[]{1}), 9L))
                .isInstanceOf(BizException.class);
    }
}
