package com.ihomy.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 安装包与 Web 资源包版本挑选:更新接口以 uploads/app 里实际存在的包为准,挑错就会「客户端拿旧版本」。
 */
class AndroidReleaseServiceTest {

    private static final String SHA = "a".repeat(64);

    @Test
    void picksHighestMinorOfSameMajor() {
        assertEquals("V12.12", AndroidReleaseService.pickLatest(
                List.of("ihomy-V12.10.apk", "ihomy-V12.12.apk", "ihomy-V12.2.apk")));
    }

    @Test
    void picksHigherMajorEvenWhenItsMinorIsSmaller() {
        assertEquals("V12.2", AndroidReleaseService.pickLatest(
                List.of("ihomy-V11.89.apk", "ihomy-V11.84.apk", "ihomy-V12.2.apk")));
    }

    @Test
    void comparesMinorNumericallyNotAlphabetically() {
        assertEquals("V9.110", AndroidReleaseService.pickLatest(
                List.of("ihomy-V9.99.apk", "ihomy-V9.110.apk")));
    }

    @Test
    void ignoresUnrelatedFiles() {
        assertEquals("", AndroidReleaseService.pickLatest(
                List.of("ihomy-V12.12.apk.bak", "ihomy-V12.10-arm64.apk", "README.md", "")));
    }

    @Test
    void ignoresThreePartNames() {
        assertEquals("", AndroidReleaseService.pickLatest(List.of("ihomy-V12.12.1.apk")));
    }

    @Test
    void emptyWhenNoPackage() {
        assertEquals("", AndroidReleaseService.pickLatest(List.of()));
    }

    @Test
    void picksHighestValidWebBundle(@TempDir Path webDir) throws Exception {
        writeSidecar(webDir, "V17.98", SHA, 1234, "V17.84", "修了首页");
        writeSidecar(webDir, "V17.99", SHA, 1234, "V17.84", "更新");
        AndroidReleaseService.WebRelease web = AndroidReleaseService.pickWeb(webDir,
                List.of("ihomy-web-V17.98.zip", "ihomy-web-V17.99.zip", "ihomy-web-V17.99.json", "README.md"));
        assertEquals("V17.99", web.version());
        assertEquals("V17.84", web.minShell());
        assertEquals(1234L, web.size());
        assertEquals("更新", web.notes());
    }

    @Test
    void skipsWebBundleWithMissingOrBrokenSidecar(@TempDir Path webDir) throws Exception {
        writeSidecar(webDir, "V18.0", SHA, 999, "V18.0", "ok");
        // 更高版本但旁车损坏 / 缺失 → 跳过它,退到 V18.0
        Files.writeString(webDir.resolve("ihomy-web-V18.1.json"), "{not-json", StandardCharsets.UTF_8);
        Files.writeString(webDir.resolve("ihomy-web-V18.2.json"),
                "{\"sha256\":\"xxxx\",\"size\":10,\"minShell\":\"V18.0\"}", StandardCharsets.UTF_8);
        AndroidReleaseService.WebRelease web = AndroidReleaseService.pickWeb(webDir,
                List.of("ihomy-web-V18.0.zip", "ihomy-web-V18.1.zip", "ihomy-web-V18.1.json",
                        "ihomy-web-V18.2.zip", "ihomy-web-V18.2.json", "ihomy-web-V18.3.zip"));
        assertEquals("V18.0", web.version());
    }

    @Test
    void rejectsSidecarWithBadMinShellOrMismatchedVersion(@TempDir Path webDir) throws Exception {
        writeSidecar(webDir, "V17.98", SHA, 10, "17.84", "bad");
        assertNull(AndroidReleaseService.pickWeb(webDir, List.of("ihomy-web-V17.98.zip")));
        writeSidecar(webDir, "V18.0", SHA, 10, "V17.84", "ok");
        Files.writeString(webDir.resolve("ihomy-web-V18.1.json"),
                "{\"version\":\"V18.9\",\"sha256\":\"" + SHA + "\",\"size\":10,\"minShell\":\"V17.84\"}",
                StandardCharsets.UTF_8);
        assertEquals("V18.0", AndroidReleaseService.pickWeb(webDir,
                List.of("ihomy-web-V18.0.zip", "ihomy-web-V18.1.zip", "ihomy-web-V18.1.json")).version());
    }

    @Test
    void latestCarriesWebInfoAndNullWhenAbsent(@TempDir Path uploadDir) throws Exception {
        Path appDir = Files.createDirectories(uploadDir.resolve("app"));
        Files.writeString(appDir.resolve("ihomy-V17.84.apk"), "apk", StandardCharsets.UTF_8);

        AndroidReleaseService withoutWeb = new AndroidReleaseService(uploadDir.toString(), "", "V17.0", "notes");
        Map<String, Object> plain = withoutWeb.latest();
        assertEquals("V17.84", plain.get("version"));
        assertNull(plain.get("web"));

        Path webDir = Files.createDirectories(appDir.resolve("web"));
        Files.writeString(webDir.resolve("ihomy-web-V17.98.zip"), "zip", StandardCharsets.UTF_8);
        writeSidecar(webDir, "V17.98", SHA, 4321, "V17.84", "热更");
        AndroidReleaseService withWeb = new AndroidReleaseService(uploadDir.toString(), "", "V17.0", "notes");
        Map<String, Object> latest = withWeb.latest();
        @SuppressWarnings("unchecked")
        Map<String, Object> web = (Map<String, Object>) latest.get("web");
        assertEquals("V17.98", web.get("version"));
        assertEquals("/files/app/web/ihomy-web-V17.98.zip", web.get("url"));
        assertEquals(4321L, web.get("size"));
        assertEquals(SHA, web.get("sha256"));
        assertEquals("V17.84", web.get("minShell"));
        assertEquals("热更", web.get("notes"));
        assertTrue(latest.containsKey("minSupported"));
    }

    private static void writeSidecar(Path webDir, String version, String sha, long size, String minShell, String notes)
            throws Exception {
        String json = "{\"version\":\"" + version + "\",\"sha256\":\"" + sha + "\",\"size\":" + size
                + ",\"minShell\":\"" + minShell + "\",\"notes\":\"" + notes + "\"}";
        Files.writeString(webDir.resolve("ihomy-web-" + version + ".json"), json, StandardCharsets.UTF_8);
    }
}
