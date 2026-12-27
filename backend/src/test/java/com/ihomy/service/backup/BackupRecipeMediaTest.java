package com.ihomy.service.backup;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.ObjectMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class BackupRecipeMediaTest {
    @Test
    void exportsEachFamilyRecordingOnceAlongWithTheCover(@TempDir Path temp) throws Exception {
        String steps = """
                [{"content":"/files/recipes/7/99_dd.mp4","audio_url":"/files/recipes/7/1_ab.wav"},
                 {"image_url":"/files/recipes/7/2_bc.jpg","video_url":"/files/recipes/7/3_cd.mp4"},
                 {"audio_url":"/files/recipes/7/1_ab.wav","image_url":"/files/recipes/8/4_de.png"}]
                """;
        Set<String> refs = new LinkedHashSet<>();
        // JSONEncoder 可能转义斜杠，且同一语音可以在多个步骤引用。
        BackupDumpWriter.collectFileRefs(steps.replace("/", "\\/"), true, 7L, refs);
        BackupDumpWriter.collectFileRefs("/files/files/cover.jpg?size=120", false, 7L, refs);
        BackupDumpWriter.collectFileRefs("/files/recipes/8/4_de.png", false, 7L, refs);
        BackupDumpWriter.collectFileRefs("/files/recipes/7/../8/4_de.png", false, 7L, refs);
        assertThat(refs).containsExactlyInAnyOrder(
                "files/cover.jpg", "recipes/7/1_ab.wav", "recipes/7/2_bc.jpg", "recipes/7/3_cd.mp4");
        Path root = temp.resolve("uploads");
        for (String file : refs) {
            Path path = root.resolve(file);
            Files.createDirectories(path.getParent());
            Files.write(path, new byte[]{1, 2, 3});
        }
        var snapshot = new BackupFileSnapshot(new ObjectMapper());
        var result = snapshot.copyReferenced(root, temp.resolve("backup"), refs);
        assertThat(result.fileCount()).isEqualTo(4);
        for (String file : refs) {
            assertThat(temp.resolve("backup").resolve(file)).hasSameBinaryContentAs(root.resolve(file));
        }
    }
}
