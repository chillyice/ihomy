package top.ihomy.app.updater;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Web 资源包(小更新)的解包安全与校验:校验和不对、缺入口页、zip 越界都必须拒绝,
 * 失败不能留下半截目录;成功时整体换名成版本目录。
 */
public class WebBundleTest {

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    private static final String INDEX = "<!doctype html><title>ihomy</title>";

    @Test
    public void sha256MatchesKnownDigest() throws Exception {
        File file = tmp.newFile("hello.txt");
        Files.write(file.toPath(), "hello".getBytes(StandardCharsets.UTF_8));
        assertEquals("2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824",
                WebBundle.sha256(file));
    }

    @Test
    public void validVersionAndSha() {
        assertTrue(WebBundle.validVersion("V17.98"));
        assertFalse(WebBundle.validVersion("17.98"));
        assertTrue(WebBundle.validSha256("a".repeat(64)));
        assertFalse(WebBundle.validSha256("a".repeat(63)));
        assertFalse(WebBundle.validSha256("z".repeat(64)));
    }

    @Test
    public void safeRelativeNormalizesAndRejectsTraversal() throws Exception {
        assertEquals("assets/app.js", WebBundle.safeRelative("./assets/app.js"));
        assertEquals("index.html", WebBundle.safeRelative("index.html"));
        try {
            WebBundle.safeRelative("../evil.txt");
            fail("should reject parent segment");
        } catch (IOException expected) {
            assertEquals("zip-slip", expected.getMessage());
        }
        try {
            WebBundle.safeRelative("/etc/passwd");
            fail("should reject absolute path");
        } catch (IOException expected) {
            assertEquals("bad-entry", expected.getMessage());
        }
        try {
            WebBundle.safeRelative("C:\\evil.txt");
            fail("should reject drive letter");
        } catch (IOException expected) {
            assertEquals("zip-slip", expected.getMessage());
        }
    }

    @Test
    public void extractWritesFilesAndNestedDirs() throws Exception {
        File zip = zip("valid.zip", mapOf(
                "index.html", INDEX,
                "./assets/app.js", "console.log(1)"));
        File out = tmp.newFolder("out");
        long total = WebBundle.extract(zip, out);
        assertEquals(INDEX.length() + "console.log(1)".length(), total);
        assertEquals(INDEX, readText(new File(out, "index.html")));
        assertEquals("console.log(1)", readText(new File(out, "assets/app.js")));
    }

    @Test
    public void extractRejectsZipSlipAndLeavesNothingOutside() throws Exception {
        File zip = zip("slip.zip", mapOf(
                "index.html", INDEX,
                "../evil.txt", "bad"));
        File out = tmp.newFolder("out-slip");
        try {
            WebBundle.extract(zip, out);
            fail("should reject zip slip");
        } catch (IOException expected) {
            assertEquals("zip-slip", expected.getMessage());
        }
        File evil = new File(tmp.getRoot(), "evil.txt");
        assertFalse(evil.exists());
    }

    @Test
    public void stageRejectsInvalidIndexAndDuplicatePaths() throws Exception {
        File root = tmp.newFolder("staged");
        File empty = zip("empty.zip", mapOf("index.html", ""));
        File directory = zip("directory.zip", mapOf("index.html/file", "file"));
        File duplicate = zip("duplicate.zip", mapOf("index.html", INDEX, "./index.html", "other"));
        for (File file : new File[]{empty, directory, duplicate}) {
            assertThrows(IOException.class, () -> WebBundle.stage(file, WebBundle.sha256(file), "V18.4", root));
            assertFalse(new File(root, "V18.4").exists());
            assertFalse(new File(root, ".staging-V18.4").exists());
        }
    }

    @Test
    public void stageRenamesIntoVersionDirAndCleansStaging() throws Exception {
        File zip = zip("ok.zip", mapOf("index.html", INDEX));
        File root = tmp.newFolder("web");
        File target = WebBundle.stage(zip, WebBundle.sha256(zip), "V17.98", root);
        assertEquals("V17.98", target.getName());
        assertNotNull(target.listFiles());
        assertTrue(new File(target, "index.html").isFile());
        assertFalse(new File(root, ".staging-V17.98").exists());
    }

    @Test
    public void stageRejectsMissingIndexAndCleansStaging() throws Exception {
        File zip = zip("noindex.zip", mapOf("assets/app.js", "x"));
        File root = tmp.newFolder("web-noindex");
        try {
            WebBundle.stage(zip, WebBundle.sha256(zip), "V17.98", root);
            fail("should reject missing index");
        } catch (IOException expected) {
            assertEquals("missing-index", expected.getMessage());
        }
        assertFalse(new File(root, ".staging-V17.98").exists());
        assertFalse(new File(root, "V17.98").exists());
    }

    @Test
    public void stageRejectsBadChecksumOrVersion() throws Exception {
        File zip = zip("checksum.zip", mapOf("index.html", INDEX));
        File root = tmp.newFolder("web-checksum");
        try {
            WebBundle.stage(zip, "0".repeat(64), "V17.98", root);
            fail("should reject checksum mismatch");
        } catch (IOException expected) {
            assertEquals("checksum-mismatch", expected.getMessage());
        }
        try {
            WebBundle.stage(zip, WebBundle.sha256(zip), "latest", root);
            fail("should reject bad version");
        } catch (IOException expected) {
            assertEquals("bad-version", expected.getMessage());
        }
        assertFalse(new File(root, ".staging-V17.98").exists());
    }

    private static String readText(File file) throws IOException {
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    private static Map<String, String> mapOf(String... kv) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) map.put(kv[i], kv[i + 1]);
        return map;
    }

    private File zip(String name, Map<String, String> entries) throws Exception {
        File file = tmp.newFile(name);
        try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(file), StandardCharsets.UTF_8)) {
            for (Map.Entry<String, String> e : entries.entrySet()) {
                zos.putNextEntry(new ZipEntry(e.getKey()));
                zos.write(e.getValue().getBytes(StandardCharsets.UTF_8));
                zos.closeEntry();
            }
        }
        return file;
    }
}
