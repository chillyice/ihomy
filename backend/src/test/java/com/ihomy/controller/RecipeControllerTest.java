package com.ihomy.controller;

import com.ihomy.entity.Family;
import com.ihomy.entity.Recipe;
import com.ihomy.entity.SysUser;
import com.ihomy.mapper.FamilyMapper;
import com.ihomy.mapper.RecipeMapper;
import com.ihomy.mapper.SysUserMapper;
import com.ihomy.security.SecurityHelper;
import com.ihomy.service.FileService;
import com.ihomy.service.RecipeService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.ObjectMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class RecipeControllerTest {
    @Test
    void uploadEditAndReadWithTheSameMultipartAndJsonNamesAsAllThreeClients(@TempDir Path temp) throws Exception {
        var security = mock(SecurityHelper.class);
        var user = new SysUser();
        user.setId(5L);
        user.setFamilyId(7L);
        when(security.currentUser()).thenReturn(user);
        var families = mock(FamilyMapper.class);
        var demo = new Family();
        demo.setId(7L);
        when(families.selectDefault()).thenReturn(demo);
        var files = new FileService();
        ReflectionTestUtils.setField(files, "uploadDir", temp.toString());
        ReflectionTestUtils.setField(files, "urlPrefix", "/files");
        var recipes = mock(RecipeMapper.class);
        var recipe = new Recipe();
        recipe.setFamilyId(7L);
        recipe.setAuthorId(5L);
        recipe.setId(81L);
        recipe.setSteps("[{\"content\":\"切片\"}]");
        when(recipes.selectById(81L)).thenReturn(recipe);
        when(recipes.insert(any(Recipe.class))).thenAnswer(call -> {
            Recipe inserted = call.getArgument(0);
            inserted.setId(82L);
            return 1;
        });
        var service = new RecipeService(recipes, mock(SysUserMapper.class));
        var mvc = MockMvcBuilders.standaloneSetup(new RecipeController(service, files, security, families)).build();

        var json = new ObjectMapper();
        byte[] clip = new byte[]{1, 2, 3, 4};
        var response = mvc.perform(multipart("/kitchen/media").file(
                        new MockMultipartFile("file", "step.mp4", "video/mp4", clip)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(0))
                .andReturn().getResponse().getContentAsByteArray();
        String url = json.readTree(response).path("data").path("url").asString();
        assertThat(url).startsWith("/files/recipes/7/");
        assertThat(Files.readAllBytes(temp.resolve(url.substring("/files/".length())))).isEqualTo(clip);
        String steps = json.writeValueAsString(List.of(Map.of("video_url", url, "heat", "LOW", "timer_seconds", 90)));
        byte[] payload = json.writeValueAsBytes(Map.of("name", "煎蛋", "steps", steps, "stepVersion", 2));
        mvc.perform(post("/kitchen/recipe").contentType(MediaType.APPLICATION_JSON).content(payload))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.id").value(82))
                .andExpect(jsonPath("$.data.steps").value(steps));
        mvc.perform(put("/kitchen/recipe/81").contentType(MediaType.APPLICATION_JSON).content(payload))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.steps").value(steps));
        mvc.perform(get("/kitchen/recipe/81")).andExpect(jsonPath("$.data.steps").value(steps));
        when(security.currentUser()).thenReturn(null);
        mvc.perform(get("/kitchen/recipe/81")).andExpect(jsonPath("$.data.steps", not(containsString("/files/recipes/"))))
                .andExpect(jsonPath("$.data.steps", containsString("LOW")));
    }
}
