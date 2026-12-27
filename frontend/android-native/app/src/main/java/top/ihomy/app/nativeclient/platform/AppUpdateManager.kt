package top.ihomy.app.nativeclient.platform

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 应用内更新状态机(对齐 Web native/appUpdate.js + updateCenter.js 的 Android 通道)。
 * 检查 /public/app/latest → 下载走系统 DownloadManager → 调起系统安装器;
 * 低于 minSupported 为强制更新,弹窗不可关闭。
 */
data class AppUpdateUiState(
    val visible: Boolean = false,
    val phase: String = "idle", // idle | available | downloading | installer | permission | error
    val version: String = "",
    val notes: String = "",
    val required: Boolean = false,
    val downloaded: Boolean = false,
    val percent: Int = 0,
    val done: Long = 0L,
    val total: Long = 0L,
    val error: String = "",
)

object AppUpdateManager {
    private const val MIN_APK_BYTES = 1024L * 1024L
    private const val POLL_MS = 1000L
    private const val AUTO_INTERVAL = 60L * 60L * 1000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(AppUpdateUiState())
    val state: StateFlow<AppUpdateUiState> = _state

    private var info: UpdateCheckResult? = null
    private var fileName: String = ""
    private var pollJob: Job? = null
    private var downloading = false
    private var lastAutoAt = 0L
    private var autoChecksEnabled = false

    private fun update(block: (AppUpdateUiState) -> AppUpdateUiState) {
        _state.value = block(_state.value)
    }

    /** Wi-Fi(非计费)判断:自动更新只在连着 Wi-Fi 时跑 */
    fun onWifi(context: Context): Boolean {
        return try {
            val cm = context.applicationContext.getSystemService(ConnectivityManager::class.java) ?: return false
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        } catch (_: Exception) {
            false
        }
    }

    /** 设置页手动检查;不弹更新弹窗,只返回检查结果给面板决定下一步按钮文案。 */
    suspend fun manualCheck(context: Context): UpdateCheckResult = withContext(Dispatchers.IO) {
        UpdaterManager.check(context)
    }

    /** 设置页点「下载更新」:把检查结果交给弹窗并立即开始下载(已下好则直接安装)。 */
    fun beginDownload(context: Context, result: UpdateCheckResult): Boolean {
        if (!result.ok || result.kind == "none") return false
        if (result.file.isBlank() || result.url.isBlank()) return false
        present(context.applicationContext, result, autoStart = true)
        return true
    }

    /** 启动 / 回到前台时的自动检查:自动更新开、连 Wi-Fi、每小时最多一次 */
    suspend fun autoCheckUpdate(context: Context, force: Boolean = false): String {
        val app = context.applicationContext
        if (!UpdaterManager.autoUpdateEnabled(app)) return "disabled"
        val now = System.currentTimeMillis()
        if (!force && now - lastAutoAt < AUTO_INTERVAL) return "throttled"
        if (!onWifi(app)) return "no-wifi"
        lastAutoAt = now
        val res = withContext(Dispatchers.IO) { UpdaterManager.check(app) }
        if (!res.ok) return "error"
        if (res.kind == "none") return "none"
        if (res.file.isBlank() || res.url.isBlank()) return "error"
        // 强制更新:弹窗让用户看到,但不自动静默下载;可选更新:后台静默下载
        present(app, res, autoStart = res.kind != "required")
        return res.kind
    }

    /** App 进程进入前台:继续等待中的下载/授权回来续装;并触发节流后的自动检查 */
    fun onForeground(context: Context) {
        val app = context.applicationContext
        autoChecksEnabled = true
        val s = _state.value
        if (s.visible) {
            if (s.phase == "permission" && UpdaterManager.canInstall(app)) {
                installNow(app)
            } else if (s.phase == "downloading" && !downloading) {
                resumeDownload(app)
            }
        }
        if (autoChecksEnabled) {
            scope.launch {
                delay(1500)
                runCatching { autoCheckUpdate(app, force = false) }
            }
        }
    }

    private fun present(context: Context, result: UpdateCheckResult, autoStart: Boolean) {
        val file = result.file
        if (file.isBlank()) return
        info = result
        fileName = file
        val st = UpdaterManager.status(context)
        val sameFile = st.file == file
        val ready = sameFile && st.status == "SUCCESSFUL" && st.size >= MIN_APK_BYTES
        val running = sameFile && (st.status == "PENDING" || st.status == "RUNNING" || st.status == "PAUSED")
        if (!running) {
            // 其他版本的包与旧任务没用了;任务正在下时不清
            runCatching { UpdaterManager.cleanup(context, if (ready) file else "") }
        }
        _state.value = AppUpdateUiState(
            visible = true,
            phase = "available",
            version = result.latest,
            notes = result.notes,
            required = result.kind == "required",
            downloaded = ready,
            percent = 0,
            done = 0L,
            total = 0L,
            error = "",
        )
        if (running) {
            resumeDownload(context)
        } else if (autoStart) {
            if (ready) installNow(context) else startDownload(context)
        }
    }

    private fun stopPolling() {
        pollJob?.cancel()
        pollJob = null
    }

    private fun pollUntilTerminal(context: Context, onDone: (ApkStatus) -> Unit) {
        stopPolling()
        pollJob = scope.launch {
            while (true) {
                val st = UpdaterManager.status(context)
                val total = st.total
                val done = st.bytes
                if (done > 0 || total > 0) {
                    val pct = if (total > 0) ((done * 100L) / total).toInt().coerceIn(0, 100) else 0
                    update { it.copy(done = if (done > 0) done else it.done, total = if (total > 0) total else it.total, percent = pct) }
                }
                if (st.status == "SUCCESSFUL" || st.status == "FAILED" || st.status == "NONE" || st.status.isBlank()) {
                    onDone(st)
                    break
                }
                delay(POLL_MS)
            }
        }
    }

    private fun startDownload(context: Context) {
        if (downloading) return
        val target = info ?: return
        if (fileName.isBlank()) return
        downloading = true
        update { it.copy(phase = "downloading", downloaded = false, percent = 0, done = 0L, total = 0L, error = "") }
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    UpdaterManager.download(context, target.url, fileName, silent = false)
                }
                pollUntilTerminal(context) { st ->
                    scope.launch {
                        downloading = false
                        if (st.status == "SUCCESSFUL" && st.size >= MIN_APK_BYTES) {
                            update { it.copy(percent = 100) }
                            installNow(context)
                        } else {
                            update { it.copy(phase = "error", error = "下载没有完成，请检查网络后重试。") }
                        }
                    }
                }
            } catch (e: Exception) {
                downloading = false
                stopPolling()
                update { it.copy(phase = "error", error = "下载没有完成，请检查网络后重试。") }
            }
        }
    }

    private fun resumeDownload(context: Context) {
        if (downloading) return
        downloading = true
        update { it.copy(phase = "downloading", downloaded = false, error = "") }
        pollUntilTerminal(context) { st ->
            scope.launch {
                downloading = false
                if (st.status == "SUCCESSFUL" && st.size >= MIN_APK_BYTES) {
                    update { it.copy(percent = 100) }
                    installNow(context)
                } else {
                    update { it.copy(phase = "error", error = "下载没有完成，请检查网络后重试。") }
                }
            }
        }
    }

    fun installNow(context: Context) {
        val app = context.applicationContext
        if (fileName.isBlank()) return
        update { it.copy(phase = "installer", error = "") }
        if (!UpdaterManager.canInstall(app)) {
            update { it.copy(phase = "permission") }
            return
        }
        val ok = UpdaterManager.install(app, fileName)
        if (ok) return
        if (!UpdaterManager.canInstall(app)) {
            update { it.copy(phase = "permission") }
            return
        }
        val exists = UpdaterManager.downloaded(app, fileName)
        update {
            it.copy(
                downloaded = if (exists) it.downloaded else false,
                phase = "error",
                error = if (!exists) "安装包不见了，请重新下载。" else "这台设备不支持应用内安装，请到下载页手动更新。",
            )
        }
    }

    fun openPermissionSettings(context: Context) {
        runCatching { UpdaterManager.openInstallSettings(context.applicationContext) }
    }

    fun retry(context: Context) {
        startDownload(context.applicationContext)
    }

    fun dismiss() {
        if (_state.value.required) return
        stopPolling()
        downloading = false
        _state.value = AppUpdateUiState()
    }
}
