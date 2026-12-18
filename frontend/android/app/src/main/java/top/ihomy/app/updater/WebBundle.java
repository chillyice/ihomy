package top.ihomy.app.updater;

import android.content.Context;
import android.util.Log;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** 将已签名的 Web 包校验、解压至应用私有目录。启动切换与回滚由 WebLaunch 负责。 */
public final class WebBundle {

    private static final String TAG = "IhomyWebBundle";
    /** 资源包解压根目录(内部私有目录,与 WebView.hostFiles 要求的应用数据目录一致) */
    public static final String DIR = "web";
    static final long MAX_ENTRIES = 10_000L;
    static final long MAX_TOTAL_BYTES = 256L * 1024 * 1024;

    private WebBundle() {
    }

    /** 资源包根目录:context.getNoBackupFilesDir()/web */
    public static File root(Context context) {
        return new File(context.getNoBackupFilesDir(), DIR);
    }

    /** 某版本解压后的页面目录 */
    public static File dirFor(Context context, String version) {
        return new File(root(context), version);
    }

    /** 版本号只认 V<主>.<次> */
    public static boolean validVersion(String version) {
        return WebRelease.number(version) >= 0;
    }

    public static boolean validSha256(String sha) {
        return sha != null && sha.matches("^[0-9a-fA-F]{64}$");
    }

    static boolean hasIndex(File dir) {
        File index = new File(dir, "index.html");
        return index.isFile() && index.length() > 0;
    }

    /** 计算文件 SHA-256(小写十六进制) */
    public static String sha256(File file) throws IOException {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            try (InputStream in = new FileInputStream(file)) {
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
            }
            StringBuilder sb = new StringBuilder(64);
            for (byte b : md.digest()) sb.append(String.format(Locale.ROOT, "%02x", b));
            return sb.toString();
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("sha256-unavailable", e);
        }
    }

    /**
     * 校验并解压到暂存目录,成功后整体换名成正式版本目录,返回该目录。
     * 失败会清掉暂存目录;错误 message 供插件层映射成拒绝码(checksum-mismatch / bad-version / extract-failed)。
     */
    static File stage(File zip, String expectedSha, String version, File rootDir) throws IOException {
        if (!validVersion(version)) throw new IOException("bad-version");
        if (!validSha256(expectedSha)) throw new IOException("bad-sha");
        if (zip.length() > WebRelease.MAX_SIZE) throw new IOException("bundle-too-large");
        if (!sha256(zip).equalsIgnoreCase(expectedSha)) throw new IOException("checksum-mismatch");
        File staging = new File(rootDir, ".staging-" + version);
        deleteTree(staging);
        if (!staging.mkdirs()) throw new IOException("staging-mkdir-failed");
        try {
            extract(zip, staging);
            if (!hasIndex(staging)) throw new IOException("missing-index");
            File target = new File(rootDir, version);
            deleteTree(target);
            if (!staging.renameTo(target)) {
                throw new IOException("rename-failed");
            }
            return target;
        } catch (IOException e) {
            deleteTree(staging);
            throw e;
        }
    }

    /**
     * 安全解压:拒绝绝对路径、盘符/冒号与 {@code ..} 路径段,限制条目数与解压总字节,返回解压总字节。
     * 包内可能带 {@code ./index.html} 这类前缀,按段规范化后丢弃空段与 {@code .} 段。
     */
    static long extract(File zip, File targetDir) throws IOException {
        if (!targetDir.exists() && !targetDir.mkdirs()) throw new IOException("mkdirs-failed");
        String canonicalRoot = targetDir.getCanonicalPath() + File.separator;
        Set<String> seen = new HashSet<>();
        long total = 0;
        long count = 0;
        byte[] buf = new byte[64 * 1024];
        try (ZipInputStream zin = new ZipInputStream(new FileInputStream(zip), StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = zin.getNextEntry()) != null) {
                count++;
                if (count > MAX_ENTRIES) throw new IOException("too-many-entries");
                String name = entry.getName();
                boolean dirEntry = entry.isDirectory() || name.endsWith("/") || name.endsWith("\\");
                String relative = safeRelative(name);
                if (dirEntry) {
                    if (zin.read() >= 0) throw new IOException("bad-entry");
                    continue;
                }
                if (relative == null || !seen.add(relative)) throw new IOException("bad-entry");
                File out = new File(targetDir, relative);
                if (!out.getCanonicalPath().startsWith(canonicalRoot)) throw new IOException("zip-slip");
                File parent = out.getParentFile();
                if (parent != null && !parent.exists() && !parent.mkdirs()) throw new IOException("mkdirs-failed");
                try (OutputStream os = new FileOutputStream(out)) {
                    int n;
                    while ((n = zin.read(buf)) > 0) {
                        total += n;
                        if (total > MAX_TOTAL_BYTES) throw new IOException("bundle-too-large");
                        os.write(buf, 0, n);
                    }
                }
            }
        }
        return total;
    }

    /** 把 zip 条目名规范成安全的相对路径;纯目录/空路径返回 null,非法条目抛 IOException */
    static String safeRelative(String raw) throws IOException {
        if (raw == null) return null;
        String name = raw.replace('\\', '/');
        if (name.startsWith("/") || name.indexOf('\0') >= 0) throw new IOException("bad-entry");
        StringBuilder sb = new StringBuilder();
        for (String part : name.split("/")) {
            // 注意 split("/") 会丢掉末尾空段,/ 开头的空段仍在
            if (part.isEmpty() || part.equals(".")) continue;
            if (part.equals("..") || part.indexOf(':') >= 0) throw new IOException("zip-slip");
            if (sb.length() > 0) sb.append('/');
            sb.append(part);
        }
        return sb.length() == 0 ? null : sb.toString();
    }

    /** 当前、上一稳定版本和待启动版本之外的目录均可回收。 */
    static void cleanupOld(Context context, String... keep) {
        File[] files = root(context).listFiles();
        if (files == null) return;
        for (File f : files) {
            if (!Arrays.asList(keep).contains(f.getName())) deleteTree(f);
        }
    }

    static void deleteTree(File file) {
        if (file == null || !file.exists()) return;
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) deleteTree(child);
        }
        if (!file.delete()) Log.w(TAG, "删不掉:" + file.getAbsolutePath());
    }
}
