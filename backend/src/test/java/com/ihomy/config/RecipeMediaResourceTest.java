package com.ihomy.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockServletContext;
import org.springframework.test.context.support.TestPropertySourceUtils;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class RecipeMediaResourceTest {
    @EnableWebMvc
    static class TestMvc {}

    @Test
    void protectedRecordingsCanSeekButDoNotStayInHttpCache(@TempDir Path root) throws Exception {
        try (var context = new AnnotationConfigWebApplicationContext()) {
            context.setServletContext(new MockServletContext());
            TestPropertySourceUtils.addInlinedPropertiesToEnvironment(context,
                    "file.upload-dir=" + root.toString().replace('\\', '/'), "file.url-prefix=/files");
            context.register(TestMvc.class, WebMvcConfig.class);
            context.refresh();
            var mvc = MockMvcBuilders.webAppContextSetup(context).build();
            Path family = Files.createDirectories(root.resolve("recipes/7"));
            Files.write(family.resolve("123_abc.mp4"), new byte[]{1, 2, 3, 4, 5, 6});
            Files.write(root.resolve("old.jpg"), new byte[]{1, 2, 3});
            mvc.perform(get("/files/recipes/7/123_abc.mp4").header("Range", "bytes=1-3"))
                    .andExpect(status().isPartialContent())
                    .andExpect(header().string("Content-Range", "bytes 1-3/6"))
                    .andExpect(header().string("Cache-Control", containsString("no-store")))
                    .andExpect(content().bytes(new byte[]{2, 3, 4}));
            mvc.perform(get("/files/old.jpg")).andExpect(status().isOk())
                    .andExpect(header().string("Cache-Control", containsString("private")));
        }
    }
}
