package top.ihomy.app.updater;

import android.content.Context;
import android.content.SharedPreferences;

import com.getcapacitor.plugin.WebView;

import java.io.File;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Web 热更的启动事务。只在 Activity 创建桥前切换页面根目录。
 * 新版首次启动至 webReady 之间持久化 trial，应用崩溃或进程被杀后也能回退。
 */
public final class WebLaunch {
    private static final String SHELL = "ihomy.web.shell";
    private static final String ACTIVE = "ihomy.web.active";
    private static final String PREVIOUS = "ihomy.web.previous";
    private static final String PENDING = "ihomy.web.pending";
    private static final String FAILED = "ihomy.web.failed";
    private static final String TRIAL = "ihomy.web.trial";

    // 文件下载、解压和旧版本清理串行处理，不能阻塞 Capacitor 的插件调用线程。
    static final ExecutorService FILES = Executors.newSingleThreadExecutor();
    private static boolean waiting;

    private WebLaunch() {
    }

    static final class State {
        String active = "";
        String previous = "";
        String pending = "";
        String failed = "";
        boolean trial;

        boolean accepts(String version) {
            int candidate = WebRelease.number(version);
            return !trial && candidate > WebRelease.number(active)
                    && candidate > WebRelease.number(pending) && candidate > WebRelease.number(failed);
        }

        void rollback() {
            if (WebRelease.number(active) > WebRelease.number(failed)) failed = active;
            active = previous;
            previous = "";
            trial = false;
        }

        void begin() {
            if (trial) rollback();
            if (!pending.isEmpty()) {
                previous = active;
                active = pending;
                pending = "";
                trial = true;
            }
        }

        boolean acknowledge(String version) {
            if (active.isEmpty() || !active.equals(version)) return false;
            trial = false;
            return true;
        }
    }

    private static String shell(Context context) {
        try {
            String version = context.getPackageManager().getPackageInfo(context.getPackageName(), 0).versionName;
            return version == null ? "" : version;
        } catch (Exception e) {
            return "";
        }
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(WebView.WEBVIEW_PREFS_NAME, Context.MODE_PRIVATE);
    }

    static synchronized State load(Context context) {
        State state = new State();
        SharedPreferences p = prefs(context);
        String shell = shell(context);
        // APK 更换或从仅支持旧版热更新的壳升级，废弃旧的持久化路径。
        if (shell.isEmpty() || !shell.equals(p.getString(SHELL, ""))) return state;
        state.active = p.getString(ACTIVE, "");
        state.previous = p.getString(PREVIOUS, "");
        state.pending = p.getString(PENDING, "");
        state.failed = p.getString(FAILED, "");
        state.trial = p.getBoolean(TRIAL, false);
        return state;
    }

    private static boolean save(Context context, State state) {
        String path = state.active.isEmpty() ? "" : WebBundle.dirFor(context, state.active).getAbsolutePath();
        // 试启动标记与 Capacitor 根目录必须同一笔落盘，避免崩溃后再进坏包。
        return prefs(context).edit().putString(SHELL, shell(context))
                .putString(ACTIVE, state.active).putString(PREVIOUS, state.previous)
                .putString(PENDING, state.pending).putString(FAILED, state.failed)
                .putBoolean(TRIAL, state.trial).putString(WebView.CAP_SERVER_PATH, path).commit();
    }

    private static boolean usable(Context context, String version) {
        return WebRelease.number(version) >= 0 && WebBundle.hasIndex(WebBundle.dirFor(context, version));
    }

    /** 先恢复未通过试启动的旧版本，再决定是否激活待启动版本。 */
    public static synchronized String start(Context context) {
        State state = load(context);
        if (!usable(context, state.previous)) state.previous = "";
        if (!state.active.isEmpty() && !usable(context, state.active)) state.rollback();
        if (!usable(context, state.pending)) state.pending = "";
        state.begin();
        waiting = !state.active.isEmpty();
        if (!save(context, state)) {
            waiting = false;
            save(context, new State());
            return "";
        }
        return state.active;
    }

    static synchronized boolean ready(Context context, String version) {
        State state = load(context);
        if (state.active.isEmpty()) return version.equals(shell(context));
        if (!state.acknowledge(version)) return false;
        if (!waiting) return true;
        if (!save(context, state)) return false;
        waiting = false;
        Context app = context.getApplicationContext();
        FILES.execute(() -> cleanup(app));
        return true;
    }

    /** 超时的旧页面回调不可覆盖已确认的新页面。null 表示无需切换，空串表示内置资源。 */
    public static synchronized String timeout(Context context, String version) {
        State state = load(context);
        if (!waiting || !state.active.equals(version)) return null;
        state.rollback();
        if (!usable(context, state.active)) state.active = "";
        waiting = !state.active.isEmpty();
        save(context, state);
        return state.active;
    }

    /** 仅限 FILES 队列。持锁期间只读写小型状态，所有网络和文件操作都在锁外。 */
    static void stage(Context context, WebRelease release) throws IOException {
        release.verify(shell(context));
        State state = load(context);
        if (release.version.equals(state.pending) && usable(context, state.pending)) return;
        if (!state.accepts(release.version)) throw new IOException("version-blocked");
        File zip = new File(context.getCacheDir(), "ihomy-signed-web.part");
        try {
            release.download(zip);
            WebBundle.stage(zip, release.sha256, release.version, WebBundle.root(context));
            synchronized (WebLaunch.class) {
                State current = load(context);
                if (!current.accepts(release.version)) throw new IOException("version-blocked");
                current.pending = release.version;
                if (!save(context, current)) throw new IOException("save-failed");
            }
        } finally {
            WebBundle.deleteTree(zip);
            cleanup(context);
        }
    }

    private static void cleanup(Context context) {
        State state = load(context);
        WebBundle.cleanupOld(context, state.active, state.previous, state.pending);
    }
}
