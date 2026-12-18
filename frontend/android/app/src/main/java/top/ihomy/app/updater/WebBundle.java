package top.ihomy.app.updater;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import com.getcapacitor.plugin.WebView;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * 小更新(Web 资源包)的本地管理:校验 SHA-256 → 安全解压到 {@code files/web/<版本>/} → 记录为当前页面根目录。
 *
 * <p>页面根目录的持久化与 Capacitor 内置 {@code WebView} 插件同口径(SharedPreferences
 * {@code CapWebViewSettings.serverBasePath}):冷启动时 {@link com.getcapacitor.Bridge} 看到这个路径存在,
 * 就改从该目录加载页面;APK 升级(versionCode/versionName 变化)时 Capacitor 会自动清掉它,
 * 回落到新 APK 内置的 {@code assets/public}——大更新装完之后天然回到内置资源,不需要额外协调。
 *
 * <p>内置资源始终保留作兜底:热更包缺 {@code index.html}、启动 8 秒没上屏(见 MainActivity.watchFirstPaint)
 * 或用户主动恢复时,清掉持久化路径即可回到内置页面。
 */
public final class WebBundle {

    private static final String TAG = "IhomyWebBundle";
    /** 资源包解压根目录(内部私有目录,与 WebView.hostFiles 要求的应用数据目录一致) */
    public static final String DIR = "web";
    /** 安全上限:真包约 1–1.5 万个文件 / 50MB 上下,留足余量防恶意/坏包 */
    static final long MAX_ENTRIES = 20_000L;
    static final long MAX_TOTAL_BYTES = 300L * 1024 * 1024;

    private WebBundle() {
    }

    /** 资源包根目录:context.getFilesDir()/web */
    public static File root(Context context) {
        return new File(context.getFilesDir(), DIR);
    }

    /** 某版本解压后的页面目录 */
    public static File dirFor(Context context, String version) {
        return new File(root(context), version);
    }

    /** 版本号只认 V<主>.<次>(与 AppVersion 同口径) */
    public static boolean validVersion(String version) {
        return AppVersion.code(version) >= 0;
    }

    public static boolean validSha256(String sha) {
        return sha != null && sha.matches("^[0-9a-fA-F]{64}$");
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
        if (!sha256(zip).equalsIgnoreCase(expectedSha)) throw new IOException("checksum-mismatch");
        File staging = new File(rootDir, ".staging-" + version);
        deleteTree(staging);
        if (!staging.mkdirs()) throw new IOException("staging-mkdir-failed");
        try {
            extract(zip, staging);
            if (!new File(staging, "index.html").isFile()) throw new IOException("missing-index");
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
                if (dirEntry || relative == null) continue;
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

    /** 记录为当前页面根目录(与 Capacitor WebView.persistServerBasePath 同口径) */
    public static void activate(Context context, File dir) {
        SharedPreferences prefs = context.getSharedPreferences(WebView.WEBVIEW_PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putString(WebView.CAP_SERVER_PATH, dir.getAbsolutePath()).apply();
    }

    /** 当前持久化的热更目录;没有或已失效返回 null(此时页面跑的是内置资源) */
    public static File activeDir(Context context) {
        try {
            SharedPreferences prefs = context.getSharedPreferences(WebView.WEBVIEW_PREFS_NAME, Context.MODE_PRIVATE);
            String path = prefs.getString(WebView.CAP_SERVER_PATH, null);
            if (path == null || path.isEmpty()) return null;
            File dir = new File(path);
            if (!dir.isDirectory() || !new File(dir, "index.html").isFile()) return null;
            return dir;
        } catch (Exception e) {
            return null;
        }
    }

    /** 当前热更版本;跑内置资源时返回空串 */
    public static String activeVersion(Context context) {
        File dir = activeDir(context);
        return dir == null ? "" : dir.getName();
    }

    /** 是否持久化过热更目录(不管目录是否还有效,自愈时需要清掉) */
    public static boolean hasActive(Context context) {
        try {
            SharedPreferences prefs = context.getSharedPreferences(WebView.WEBVIEW_PREFS_NAME, Context.MODE_PRIVATE);
            String path = prefs.getString(WebView.CAP_SERVER_PATH, "");
            return path != null && !path.isEmpty();
        } catch (Exception e) {
            return false;
        }
    }

    /** 清掉持久化的热更目录:下次启动(或调用方立刻切回)走内置资源 */
    public static void clearActive(Context context) {
        try {
            SharedPreferences prefs = context.getSharedPreferences(WebView.WEBVIEW_PREFS_NAME, Context.MODE_PRIVATE);
            prefs.edit().putString(WebView.CAP_SERVER_PATH, "").apply();
        } catch (Exception e) {
            Log.w(TAG, "清除热更路径失败", e);
        }
    }

    /** 清掉除 {@code keepVersion} 外的旧版本与暂存目录,避免每版 50MB 的包越攒越大 */
    public static void cleanupOld(Context context, String keepVersion) {
        File[] files = root(context).listFiles();
        if (files == null) return;
        for (File f : files) {
            if (!f.isDirectory()) continue;
            if (keepVersion != null && f.getName().equals(keepVersion)) continue;
            deleteTree(f);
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
