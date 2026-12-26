package top.ihomy.app.nativeclient.platform

import android.Manifest
import android.app.Activity
import android.app.ActivityManager
import android.app.DownloadManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.os.SystemClock
import android.provider.OpenableColumns
import android.provider.Settings
import android.util.Base64
import android.util.Log
import android.view.HapticFeedbackConstants
import android.view.View
import android.webkit.MimeTypeMap
import androidx.core.app.NotificationManagerCompat
import androidx.work.WorkManager
import top.ihomy.app.nativeclient.platform.reminder.ReminderNotifier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import top.ihomy.app.nativeclient.core.auth.Jwt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import org.json.JSONArray
import org.json.JSONObject
import top.ihomy.app.nativeclient.AppEnvironment
import top.ihomy.app.nativeclient.core.auth.AuthUser
import top.ihomy.app.nativeclient.platform.diagnostics.CrashStore
import top.ihomy.app.nativeclient.platform.live.LiveService
import top.ihomy.app.nativeclient.platform.net.NativeApi
import top.ihomy.app.nativeclient.platform.net.SimpleHttp
import top.ihomy.app.nativeclient.platform.share.ShareIntake
import top.ihomy.app.nativeclient.platform.updater.ApkDownloads
import top.ihomy.app.nativeclient.platform.updater.ApkInstallHelper
import top.ihomy.app.nativeclient.platform.updater.AppVersion
import top.ihomy.app.nativeclient.platform.updater.AutoUpdateWorker
import top.ihomy.app.nativeclient.platform.weather.DailyWeatherNotifier
import top.ihomy.app.nativeclient.platform.weather.DailyWeatherWorker
import top.ihomy.app.nativeclient.platform.widget.WidgetPrefs
import top.ihomy.app.nativeclient.platform.widget.WidgetWorker
import top.ihomy.app.nativeclient.platform.widget.Widgets
import top.ihomy.app.nativeclient.platform.reminder.StaleCheckWorker
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream

/** 仅首次打开前台时恢复已有排期。Worker 唤醒进程时不反过来再注册一轮任务。 */
object PlatformBootstrap {
    fun restoreSchedules(context: Context, scope: CoroutineScope) {
        val app = context.applicationContext
        scope.launch(Dispatchers.IO) {
            runCatching { AutoUpdateWorker.ensureScheduled(app) }
            // 账号相关任务由授权完成后的 WidgetBridge 恢复，避免旧账号和登录页唤起后台任务。
        }
    }
}

// ---------------------------------------------------------------------------
// 启动图标
// ---------------------------------------------------------------------------

data class AppIconOption(val id: String, val component: String)

object AppIconManager {
    private const val PREFS = "launcher"
    private const val KEY_PENDING = "pendingIcon"
    private const val NS = "top.ihomy.app.nativeclient"

    val options = listOf(
        AppIconOption("window-dark", "$NS.WindowDarkLauncher"),
        AppIconOption("window-light", "$NS.WindowLightLauncher"),
        AppIconOption("leaf-dark", "$NS.LeafDarkLauncher"),
        AppIconOption("leaf-light", "$NS.LeafLightLauncher"),
    )

    private var stopped = true

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun component(context: Context, option: AppIconOption) =
        ComponentName(context.packageName, option.component)

    private fun optionOf(id: String?): AppIconOption? = options.firstOrNull { it.id == id }

    private fun isEnabled(context: Context, option: AppIconOption): Boolean {
        val state = context.packageManager.getComponentEnabledSetting(component(context, option))
        return state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED ||
            (state == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT && option.id == "window-dark")
    }

    @JvmStatic
    fun currentIcon(context: Context): String {
        prefs(context).getString(KEY_PENDING, null)?.let { pending ->
            optionOf(pending)?.let { return it.id }
        }
        return options.firstOrNull { isEnabled(context, it) }?.id ?: "window-dark"
    }

    @JvmStatic
    fun setIcon(context: Context, id: String): Boolean {
        val selected = optionOf(id) ?: return false
        if (!prefs(context).edit().putString(KEY_PENDING, selected.id).commit()) return false
        if (stopped) applyPendingIcon(context)
        return true
    }

    @JvmStatic
    fun handleOnStart() {
        stopped = false
    }

    @JvmStatic
    fun handleOnStop(activity: Activity) {
        if (activity.isChangingConfigurations) return
        stopped = true
        applyPendingIcon(activity)
    }

    private fun applyPendingIcon(context: Context) {
        val prefs = prefs(context)
        val selected = optionOf(prefs.getString(KEY_PENDING, null)) ?: return
        if (anotherActivityCoversHost(context)) return
        try {
            switchTo(context, selected)
            prefs.edit().remove(KEY_PENDING).apply()
        } catch (e: RuntimeException) {
            Log.w("IhomyAppIcon", "Could not apply the pending launcher icon", e)
        }
    }

    private fun anotherActivityCoversHost(context: Context): Boolean {
        val activity = context as? Activity ?: return false
        if (activity.isFinishing) return false
        val manager = activity.getSystemService(ActivityManager::class.java) ?: return false
        return try {
            manager.appTasks.any { task ->
                val info = task.taskInfo
                info.taskId == activity.taskId && info.numActivities > 1
            }
        } catch (e: RuntimeException) {
            false
        }
    }

    private fun switchTo(context: Context, selected: AppIconOption) {
        val manager = context.packageManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val changes = options.mapNotNull { option ->
                val enable = option.id == selected.id
                if (enable == isEnabled(context, option)) {
                    null
                } else {
                    PackageManager.ComponentEnabledSetting(
                        component(context, option),
                        if (enable) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                        else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                        PackageManager.DONT_KILL_APP,
                    )
                }
            }
            if (changes.isNotEmpty()) manager.setComponentEnabledSettings(changes)
            return
        }
        if (!isEnabled(context, selected)) {
            manager.setComponentEnabledSetting(
                component(context, selected),
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP,
            )
        }
        options.filter { it.id != selected.id && isEnabled(context, it) }.forEach { option ->
            manager.setComponentEnabledSetting(
                component(context, option),
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP,
            )
        }
    }
}

// ---------------------------------------------------------------------------
// 指纹 / 人脸
// ---------------------------------------------------------------------------

data class BiometricAvailability(val available: Boolean, val enrolled: Boolean, val status: String)

object BiometricPromptManager {
    private val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG
    private const val ERROR_UNSUPPORTED = -2

    private var pending: ((Result<Unit>) -> Unit)? = null
    private var cancellationSignal: CancellationSignal? = null

    fun available(context: Context): BiometricAvailability {
        val result = canAuthenticate(context)
        return BiometricAvailability(
            available = result == BiometricManager.BIOMETRIC_SUCCESS,
            enrolled = result == BiometricManager.BIOMETRIC_SUCCESS,
            status = statusOf(result),
        )
    }

    private fun canAuthenticate(context: Context): Int {
        return try {
            val bm = context.getSystemService(BiometricManager::class.java) ?: return ERROR_UNSUPPORTED
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) bm.canAuthenticate(authenticators)
            else bm.canAuthenticate()
        } catch (_: Exception) {
            ERROR_UNSUPPORTED
        }
    }

    private fun statusOf(result: Int): String = when (result) {
        BiometricManager.BIOMETRIC_SUCCESS -> "ok"
        BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> "no_enrollment"
        BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> "no_hardware"
        BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> "hw_unavailable"
        BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED -> "security_update"
        ERROR_UNSUPPORTED -> "unsupported"
        else -> "unavailable"
    }

    private fun errorName(code: Int): String = when (code) {
        BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED -> "cancel"
        BiometricPrompt.BIOMETRIC_ERROR_LOCKOUT -> "lockout"
        BiometricPrompt.BIOMETRIC_ERROR_LOCKOUT_PERMANENT -> "lockout_permanent"
        BiometricPrompt.BIOMETRIC_ERROR_NO_BIOMETRICS -> "no_enrollment"
        BiometricPrompt.BIOMETRIC_ERROR_HW_NOT_PRESENT -> "no_hardware"
        BiometricPrompt.BIOMETRIC_ERROR_HW_UNAVAILABLE -> "hw_unavailable"
        else -> "failed"
    }

    /** 弹系统校验框;回调在系统主线程返回成功或错误码。 */
    fun verify(
        activity: Activity,
        title: String,
        subtitle: String,
        cancelText: String,
        onResult: (Result<Unit>) -> Unit,
    ) {
        if (pending != null) {
            onResult(Result.failure(IllegalStateException("busy")))
            return
        }
        val result = canAuthenticate(activity)
        if (result != BiometricManager.BIOMETRIC_SUCCESS) {
            onResult(Result.failure(IllegalStateException(statusOf(result))))
            return
        }
        pending = onResult
        val signal = CancellationSignal()
        cancellationSignal = signal
        val prompt = try {
            val builder = BiometricPrompt.Builder(activity)
                .setTitle(title)
                .setSubtitle(subtitle)
                .setNegativeButton(cancelText, activity.mainExecutor) { _, _ -> finishError("cancel") }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                builder.setAllowedAuthenticators(authenticators)
            }
            builder.build()
        } catch (_: Exception) {
            pending = null
            cancellationSignal = null
            onResult(Result.failure(IllegalStateException("unsupported")))
            return
        }
        try {
            prompt.authenticate(
                signal,
                activity.mainExecutor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                        finishOk()
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                        finishError(errorName(errorCode))
                    }

                    override fun onAuthenticationFailed() {
                        // 单次不匹配由系统框自行重试，不结束本次校验
                    }
                },
            )
        } catch (_: Exception) {
            pending = null
            cancellationSignal = null
            onResult(Result.failure(IllegalStateException("unsupported")))
        }
    }

    fun cancel() {
        finishError("cancel")
    }

    private fun finishOk() {
        val callback = pending
        pending = null
        cancellationSignal = null
        callback?.invoke(Result.success(Unit))
    }

    private fun finishError(message: String) {
        val callback = pending
        pending = null
        try {
            cancellationSignal?.cancel()
        } catch (_: Exception) {
        }
        cancellationSignal = null
        callback?.invoke(Result.failure(IllegalStateException(message)))
    }
}

// ---------------------------------------------------------------------------
// 画中画 / 安全窗口标记 / 触觉 / 诊断
// ---------------------------------------------------------------------------

object PipController {
    @Volatile
    private var active = false

    fun isSupported(context: Context): Boolean =
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

    fun isActive(): Boolean = active

    fun setActive(context: Context, on: Boolean) {
        active = on
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val activity = context as? Activity ?: return
            activity.mainExecutor.execute {
                runCatching {
                    val builder = android.app.PictureInPictureParams.Builder()
                        .setAspectRatio(android.util.Rational(16, 9))
                        .setAutoEnterEnabled(active)
                    activity.setPictureInPictureParams(builder.build())
                }
            }
        }
    }

    fun enter(context: Context): Boolean {
        val activity = context as? Activity ?: return false
        if (!isSupported(activity)) return false
        return try {
            val params = android.app.PictureInPictureParams.Builder()
                .setAspectRatio(android.util.Rational(16, 9))
                .build()
            activity.enterPictureInPictureMode(params)
        } catch (_: Exception) {
            false
        }
    }

    fun enterIfActive(activity: Activity): Boolean {
        if (!active) return false
        return enter(activity)
    }
}

object ScreenFlags {
    fun setSecure(activity: Activity, on: Boolean) {
        activity.runOnUiThread {
            if (on) activity.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
            else activity.window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    fun setKeepOn(activity: Activity, on: Boolean) {
        activity.runOnUiThread {
            if (on) activity.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            else activity.window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }
}

object HapticsManager {
    private var lastKind = ""
    private var lastAt = 0L

    fun play(context: Context, kind: String, view: View? = null) {
        if (kind != "tap" && kind != "select" && kind != "success" && kind != "warning" && kind != "error") return
        if (!LocalPrefs.hapticsEnabled(context)) return
        val now = System.currentTimeMillis()
        if (kind == lastKind && now - lastAt < 80L) return
        lastKind = kind
        lastAt = now
        val vibrator = context.getSystemService(android.os.Vibrator::class.java)
        if (vibrator == null || !vibrator.hasVibrator()) return
        try {
            if (Settings.System.getInt(context.contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) == 0) return
            val audio = context.getSystemService(android.media.AudioManager::class.java)
            if (audio?.ringerMode == android.media.AudioManager.RINGER_MODE_SILENT) return
        } catch (_: Exception) {
        }
        val feedback = when (kind) {
            "select" -> HapticFeedbackConstants.CONTEXT_CLICK
            "success" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM
            else HapticFeedbackConstants.LONG_PRESS
            "warning" -> HapticFeedbackConstants.LONG_PRESS
            "error" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.REJECT
            else HapticFeedbackConstants.LONG_PRESS
            else -> HapticFeedbackConstants.KEYBOARD_TAP
        }
        if (view != null && view.performHapticFeedback(feedback)) return
        val duration = when (kind) {
            "select" -> 12L
            "success" -> 20L
            "warning" -> 30L
            "error" -> 40L
            else -> 10L
        }
        runCatching { vibrator.vibrate(duration) }
    }
}

data class CrashItem(val name: String, val size: Long, val at: Long)

object DiagnosticsManager {
    fun crashes(context: Context): List<CrashItem> =
        CrashStore.crashFiles(context).map { f ->
            CrashItem(f.name, f.length(), f.lastModified())
        }

    fun frontErrorCount(context: Context): Int = CrashStore.frontErrorCount(context)

    fun read(context: Context, name: String): String? =
        runCatching { CrashStore.read(context, name) }.getOrNull()

    fun exportText(context: Context): String = buildString {
        val crashes = CrashStore.crashFiles(context)
        if (crashes.isEmpty() && frontErrorCount(context) == 0) {
            append("暂无诊断记录")
            return@buildString
        }
        crashes.forEach { file ->
            append("===== ").append(file.name).append(" =====\n")
            append(runCatching { CrashStore.read(context, file.name) }.getOrElse { "(读取失败)" })
            append("\n\n")
        }
        val notes = CrashStore.frontErrorCount(context)
        if (notes > 0) {
            append("===== front-errors.txt (最近 ").append(notes).append(" 条) =====\n")
            append(runCatching { CrashStore.read(context, "front-errors.txt") }.getOrElse { "(读取失败)" })
        }
    }

    fun clear(context: Context): Int = CrashStore.clear(context)
}

// ---------------------------------------------------------------------------
// 应用更新
// ---------------------------------------------------------------------------

data class UpdateCheckResult(
    val ok: Boolean,
    val kind: String, // none / optional / required / unknown / error
    val latest: String = "",
    val minSupported: String = "",
    val url: String = "",
    val file: String = "",
    val notes: String = "",
)

data class ApkStatus(
    val status: String,
    val file: String,
    val bytes: Long,
    val total: Long,
    val size: Long,
    val reason: Int,
)

object UpdaterManager {
    fun currentVersion(context: Context): String = try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    } catch (_: Exception) {
        ""
    }

    fun check(context: Context): UpdateCheckResult {
        val body = try {
            SimpleHttp.get(NativeApi.base() + "/public/app/latest", "")
        } catch (_: Exception) {
            return UpdateCheckResult(false, "error")
        }
        return try {
            val data = JSONObject(body).optJSONObject("data")
                ?: return UpdateCheckResult(false, "error")
            val latest = data.optString("version", "").trim()
            val path = data.optString("url", "").trim()
            val minSupported = data.optString("minSupported", "").trim()
            val notes = data.optString("notes", "")
            if (latest.isEmpty()) return UpdateCheckResult(true, "none")
            val current = currentVersion(context)
            val cmp = AppVersion.compare(current, latest)
            if (cmp >= 0 || AppVersion.code(current) < 0) {
                return UpdateCheckResult(true, "none", latest = latest)
            }
            val required = minSupported.isNotEmpty() && AppVersion.compare(current, minSupported) < 0
            val file = "ihomy-$latest.apk"
            val fullUrl = if (path.startsWith("http")) path else NativeApi.origin() + path
            UpdateCheckResult(
                ok = true,
                kind = if (required) "required" else "optional",
                latest = latest,
                minSupported = minSupported,
                url = fullUrl,
                file = file,
                notes = notes,
            )
        } catch (_: Exception) {
            UpdateCheckResult(false, "error")
        }
    }

    fun status(context: Context): ApkStatus {
        val st: ApkDownloads.State = ApkDownloads.query(context)
        return ApkStatus(st.status, st.file, st.bytes, st.total, st.size, st.reason)
    }

    fun downloaded(context: Context, file: String): Boolean {
        val apk = ApkDownloads.find(context, file) ?: return false
        return apk.isFile && apk.length() >= ApkDownloads.MIN_BYTES
    }

    fun download(context: Context, url: String, file: String, silent: Boolean): Long {
        return ApkDownloads.enqueue(context, url, file, silent)
    }

    fun canInstall(context: Context): Boolean = ApkInstallHelper.canInstall(context)

    fun isDeviceOwner(context: Context): Boolean = ApkInstallHelper.isDeviceOwner(context)

    fun openInstallSettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    fun install(context: Context, file: String): Boolean {
        val apk = ApkDownloads.find(context, file) ?: return false
        if (!apk.isFile || apk.length() <= 0L) return false
        if (!ApkInstallHelper.canInstall(context)) {
            openInstallSettings(context)
            return false
        }
        return try {
            val uri = ApkInstallHelper.contentUri(context, apk)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, ApkDownloads.MIME_APK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun autoInstall(context: Context, file: String) {
        ApkInstallHelper.autoInstall(context, file)
    }

    fun cleanup(context: Context, keep: String): Int = ApkDownloads.cleanup(context, keep)

    fun autoUpdateEnabled(context: Context): Boolean = WidgetPrefs.autoUpdateEnabled(context)

    fun setAutoUpdate(context: Context, enabled: Boolean) {
        WidgetPrefs.setAutoUpdateEnabled(context, enabled)
        if (enabled) {
            WidgetPrefs.setAutoUpdateNotified(context, "")
            AutoUpdateWorker.ensureScheduled(context)
        } else {
            AutoUpdateWorker.cancel(context)
        }
    }
}

// ---------------------------------------------------------------------------
// 桌面卡片 / 后台提醒 / 每日天气
// ---------------------------------------------------------------------------

object LiveController {
    fun sync(context: Context, loggedIn: Boolean) {
        val app = context.applicationContext
        if (loggedIn && WidgetPrefs.unreadNotifyEnabled(app)) start(app) else stop(app)
    }

    fun start(context: Context) {
        val app = context.applicationContext
        if (!LiveService.requestStart()) return
        try {
            val intent = Intent(app, LiveService::class.java).setAction(LiveService.ACTION_START)
            if (app.startForegroundService(intent) == null) LiveService.startFailed()
        } catch (e: Exception) {
            LiveService.startFailed()
            Log.w("IhomyLive", "start live failed", e)
        }
    }

    fun stop(context: Context) {
        val app = context.applicationContext
        LiveService.requestStop()
        runCatching { app.stopService(Intent(app, LiveService::class.java)) }
    }

    fun isRunning(): Boolean = LiveService.isRunning()
}

internal enum class WidgetTokenAction { REPLACE, RENEW, KEEP }

internal fun widgetTokenAction(
    previousScope: String,
    currentScope: String,
    token: String,
    now: Long = System.currentTimeMillis(),
): WidgetTokenAction {
    if (previousScope != currentScope || currentScope.isBlank() || Jwt.isExpired(token, now, skewMillis = 0L)) {
        return WidgetTokenAction.REPLACE
    }
    return if (Jwt.isExpired(token, now, skewMillis = 86_400_000L)) WidgetTokenAction.RENEW else WidgetTokenAction.KEEP
}

object WidgetBridge {
    private val lock = Mutex()

    /** 清理旧归属后再发请求。断网或退出时不能把上一位成员的缓存留在桌面。 */
    suspend fun syncToken(context: Context, env: AppEnvironment) = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val generation = env.session.sessionGeneration
        val user = env.session.currentUserSnapshot()
        if (user == null || user.mustChangePassword || user.familyId == null) {
            clearToken(app)
            return@withContext
        }
        val scope = "${user.id}:${user.familyId}"
        val refresh = lock.withLock {
            if (generation != env.session.sessionGeneration) return@withContext
            val previous = WidgetPrefs.token(app)
            val action = widgetTokenAction(WidgetPrefs.scope(app), scope, previous)
            if (action == WidgetTokenAction.REPLACE) {
                // 旧版本会在登录前安排周期任务，即便没有凭证也需要撤销遗留任务。
                clearLocked(app)
            } else {
                // 续期暂时失败时继续使用本账号尚未过期的令牌。
                scheduleLocked(app)
            }
            action != WidgetTokenAction.KEEP
        }
        if (!refresh) return@withContext
        val token = try {
            env.api.post<JsonObject>("/auth/widget-token")["refreshToken"]?.jsonPrimitive?.contentOrNull
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        if (token.isNullOrBlank()) return@withContext
        lock.withLock {
            if (env.session.sessionGeneration != generation || !env.session.isLoggedIn) return@withContext
            WidgetPrefs.setToken(app, token, scope)
            WidgetPrefs.setReminderSyncAt(app, System.currentTimeMillis())
            runCatching { Widgets.updateAll(app) }
            scheduleLocked(app)
            runCatching { WidgetWorker.refreshNow(app) }
        }
        Unit
    }

    private fun scheduleLocked(context: Context) {
        runCatching { WidgetWorker.schedulePeriodic(context) }
        runCatching { StaleCheckWorker.schedulePeriodic(context) }
        runCatching { DailyWeatherWorker.ensureScheduled(context) }
    }

    private fun clearLocked(context: Context) {
        WidgetPrefs.clearToken(context)
        // 仅取消依赖账号的任务。保留用户的天气时刻、开关和设备级自动更新。
        for (name in listOf(
            WidgetWorker.PERIODIC_WORK, StaleCheckWorker.PERIODIC_WORK,
            DailyWeatherWorker.PERIODIC_WORK, DailyWeatherWorker.PREVIEW_WORK,
        )) {
            runCatching { WorkManager.getInstance(context).cancelUniqueWork(name) }
                .onFailure { Log.w("IhomyWidget", "Could not cancel $name", it) }
        }
        runCatching { ReminderNotifier.cancel(context) }
        runCatching { DailyWeatherNotifier.cancel(context) }
        runCatching { Widgets.updateAll(context) }
    }

    suspend fun clearToken(context: Context) = withContext(Dispatchers.IO) {
        lock.withLock { clearLocked(context.applicationContext) }
    }

    fun setUnreadNotify(context: Context, enabled: Boolean, loggedIn: Boolean) {
        WidgetPrefs.setUnreadNotifyEnabled(context.applicationContext, enabled)
        LiveController.sync(context.applicationContext, loggedIn)
    }

    fun unreadNotifyEnabled(context: Context): Boolean = WidgetPrefs.unreadNotifyEnabled(context)

    fun dailyWeatherEnabled(context: Context): Boolean = WidgetPrefs.dailyWeatherEnabled(context)

    fun dailyWeatherMinute(context: Context): Int = WidgetPrefs.dailyWeatherMinute(context)

    fun setDailyWeatherEnabled(context: Context, enabled: Boolean) {
        WidgetPrefs.setDailyWeatherEnabled(context.applicationContext, enabled)
        DailyWeatherWorker.reschedule(context.applicationContext)
    }

    fun setDailyWeatherMinute(context: Context, minute: Int): Boolean {
        if (minute !in 0..1439) return false
        WidgetPrefs.setDailyWeatherMinute(context.applicationContext, minute)
        DailyWeatherWorker.reschedule(context.applicationContext)
        return true
    }

    /** 设置页预览按钮:返回失败原因（permission / network / ok）。 */
    fun previewDailyWeather(context: Context): String {
        val app = context.applicationContext
        if (!NotificationManagerCompat.from(app).areNotificationsEnabled()) return "permission"
        val cm = app.getSystemService(ConnectivityManager::class.java)
        val network = cm?.activeNetwork
        val caps = network?.let { cm.getNetworkCapabilities(it) }
        val online = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        if (!online) return "network"
        DailyWeatherNotifier.ensureChannel(app)
        DailyWeatherWorker.preview(app)
        return "ok"
    }

    fun openNotificationSettings(context: Context) {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}

// ---------------------------------------------------------------------------
// 分享收件（对齐旧壳 ShareInboxPlugin）
// ---------------------------------------------------------------------------

data class ShareFile(
    val index: Int,
    val kind: String, // image / doc
    val name: String,
    val mime: String,
    val size: Long,
    val path: String? = null,
    val thumb: String? = null,
    val uri: Uri? = null,
) {
    val isImage: Boolean get() = kind == "image" || mime.startsWith("image/")
}

data class SharePayload(
    val has: Boolean,
    val mode: String = ShareIntake.MODE_SHARE,
    val text: String = "",
    val subject: String = "",
    val receivedAt: Long = 0L,
    val files: List<ShareFile> = emptyList(),
    val skippedImages: Int = 0,
    val skippedDocs: Int = 0,
) {
    val images: List<ShareFile> get() = files.filter { it.mime.startsWith("image/") }
    val docs: List<ShareFile> get() = files.filter { !it.mime.startsWith("image/") }
}

object ShareInboxManager {
    private const val TAG = "IhomyShare"
    const val MAX_IMAGE_FILES = 9
    private const val MAX_IMAGE_BYTES = 10L * 1024 * 1024
    private const val MAX_IMAGE_TOTAL_BYTES = 90L * 1024 * 1024
    private const val MAX_DOC_BYTES = 500L * 1024 * 1024
    private const val MAX_DOC_TOTAL_BYTES = 500L * 1024 * 1024
    private const val MAX_TEXT_CHARS = 20000
    private const val THUMB_MAX_SIDE = 720
    private const val THUMB_QUALITY = 70
    private const val DIR_NAME = "share-in"

    private var cachedFor = -1L
    private val preparedPaths = HashMap<Int, String>()
    private var skippedImages = 0
    private var skippedDocs = 0

    @JvmStatic
    fun captureAndNotify(context: Context, intent: Intent?): Boolean {
        if (intent == null || !ShareIntake.capture(intent)) return false
        cachedFor = -1L
        synchronized(preparedPaths) { preparedPaths.clear() }
        return true
    }

    private fun shareDir(context: Context): File {
        val dir = File(context.cacheDir, DIR_NAME)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun clearDir(dir: File) {
        dir.listFiles()?.forEach { if (it.isFile) it.delete() }
    }

    private fun dirSize(dir: File): Long = dir.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L

    @Synchronized
    fun pending(context: Context): SharePayload {
        var pending = ShareIntake.peek()
        if (pending != null && System.currentTimeMillis() - pending.receivedAt >= 3600000L) {
            ShareIntake.clearIfCurrent(pending.receivedAt)
            pending = null
        }
        if (pending == null) {
            clearDir(shareDir(context))
            cachedFor = -1L
            return SharePayload(has = false)
        }
        if (pending.receivedAt == cachedFor) {
            // 重新解析缓存目录，避免页面重建后丢失文件路径
            return parsePayload(context, pending, refresh = false)
        }
        val payload = parsePayload(context, pending, refresh = true)
        cachedFor = pending.receivedAt
        return payload
    }

    private fun parsePayload(context: Context, pending: ShareIntake.Pending, refresh: Boolean): SharePayload {
        val dir = shareDir(context)
        if (refresh) {
            clearDir(dir)
            synchronized(preparedPaths) { preparedPaths.clear() }
            skippedImages = 0
            skippedDocs = 0
        }
        val files = ArrayList<ShareFile>()
        var imageCount = 0
        var imageTotal = 0L
        if (refresh) {
            pending.uris.forEachIndexed { index, uri ->
                runCatching {
                    var mime = context.contentResolver.getType(uri)
                        ?: guessMimeFromUri(uri)
                        ?: pending.mime?.takeIf { it.contains("/") }
                        ?: "application/octet-stream"
                    val name = displayName(context, uri, index, mime)
                    if (mime.startsWith("image/", ignoreCase = true)) {
                        if (imageCount >= MAX_IMAGE_FILES) {
                            skippedImages++
                            return@forEachIndexed
                        }
                        val dest = File(dir, "${pending.receivedAt}-$index-$name")
                        val copied = copyToFile(context, uri, dest, MAX_IMAGE_BYTES, MAX_IMAGE_TOTAL_BYTES - imageTotal)
                        if (copied <= 0) {
                            dest.delete()
                            skippedImages++
                            return@forEachIndexed
                        }
                        imageTotal += copied
                        imageCount++
                        files += ShareFile(
                            index = index,
                            kind = "image",
                            name = name,
                            mime = mime,
                            size = copied,
                            path = dest.absolutePath,
                            thumb = thumbDataUrl(dest, mime),
                        )
                    } else {
                        val size = fileSize(context, uri)
                        if (size > MAX_DOC_BYTES) {
                            skippedDocs++
                            return@forEachIndexed
                        }
                        files += ShareFile(
                            index = index,
                            kind = "doc",
                            name = name,
                            mime = mime,
                            size = size,
                        )
                    }
                }.onFailure { Log.w(TAG, "build share file failed: $uri", it) }
            }
        } else {
            pending.uris.forEachIndexed { index, uri ->
                runCatching {
                    val mime = context.contentResolver.getType(uri)
                        ?: guessMimeFromUri(uri)
                        ?: pending.mime?.takeIf { it.contains("/") }
                        ?: "application/octet-stream"
                    val name = displayName(context, uri, index, mime)
                    if (mime.startsWith("image/", ignoreCase = true)) {
                        val expected = File(dir, "${pending.receivedAt}-$index-$name")
                        if (expected.isFile && expected.length() > 0) {
                            synchronized(preparedPaths) { preparedPaths[index] = expected.absolutePath }
                            files += ShareFile(index, "image", name, mime, expected.length(), expected.absolutePath, thumbDataUrl(expected, mime))
                        } else {
                            skipImageFallback(context, uri, index, name, mime, pending.receivedAt, dir, files)
                        }
                    } else {
                        files += ShareFile(index, "doc", name, mime, fileSize(context, uri))
                    }
                }.onFailure { Log.w(TAG, "parse share file failed: $uri", it) }
            }
        }
        return SharePayload(
            has = true,
            mode = pending.mode ?: ShareIntake.MODE_SHARE,
            text = clipText(pending.text.orEmpty()),
            subject = pending.subject.orEmpty(),
            receivedAt = pending.receivedAt,
            files = files,
            skippedImages = skippedImages,
            skippedDocs = skippedDocs,
        )
    }

    private fun skipImageFallback(
        context: Context,
        uri: Uri,
        index: Int,
        name: String,
        mime: String,
        receivedAt: Long,
        dir: File,
        out: MutableList<ShareFile>,
    ) {
        val dest = File(dir, "$receivedAt-$index-$name")
        val copied = copyToFile(context, uri, dest, MAX_IMAGE_BYTES, MAX_IMAGE_TOTAL_BYTES)
        if (copied > 0) {
            out += ShareFile(index, "image", name, mime, copied, dest.absolutePath, thumbDataUrl(dest, mime))
        } else {
            dest.delete()
            skippedImages++
        }
    }

    @Synchronized
    fun clearPending(context: Context, receivedAt: Long?): Boolean {
        if (!ShareIntake.clearIfCurrent(receivedAt)) return false
        cachedFor = -1L
        synchronized(preparedPaths) { preparedPaths.clear() }
        if (ShareIntake.peek() == null) clearDir(shareDir(context))
        return true
    }

    @Synchronized
    fun prepare(context: Context, index: Int): Result<ShareFile> {
        val pending = ShareIntake.peek() ?: return Result.failure(IllegalStateException("文件已失效,请重新分享"))
        if (index < 0 || index >= pending.uris.size) return Result.failure(IllegalStateException("文件已失效,请重新分享"))
        val uri = pending.uris[index]
        val mime = context.contentResolver.getType(uri) ?: guessMimeFromUri(uri) ?: "application/octet-stream"
        val name = displayName(context, uri, index, mime)
        synchronized(preparedPaths) {
            preparedPaths[index]?.let { cachedPath ->
                val cf = File(cachedPath)
                if (cf.isFile && cf.length() > 0) {
                    return Result.success(ShareFile(index, if (mime.startsWith("image/")) "image" else "doc", name, mime, cf.length(), cf.absolutePath))
                }
                preparedPaths.remove(index)
            }
        }
        val dir = shareDir(context)
        val dest = File(dir, "${pending.receivedAt}-$index-$name")
        if (dest.isFile && dest.length() > 0) {
            synchronized(preparedPaths) { preparedPaths[index] = dest.absolutePath }
            return Result.success(ShareFile(index, if (mime.startsWith("image/")) "image" else "doc", name, mime, dest.length(), dest.absolutePath))
        }
        val remain = MAX_DOC_TOTAL_BYTES - dirSize(dir)
        if (remain <= 0) return Result.failure(IllegalStateException("too_large"))
        val copied = copyToFile(context, uri, dest, MAX_DOC_BYTES, remain)
        if (copied == -1L) {
            dest.delete()
            return Result.failure(IllegalStateException("too_large"))
        }
        if (copied <= 0L) {
            dest.delete()
            return Result.failure(IllegalStateException("copy_failed"))
        }
        synchronized(preparedPaths) { preparedPaths[index] = dest.absolutePath }
        return Result.success(ShareFile(index, if (mime.startsWith("image/")) "image" else "doc", name, mime, copied, dest.absolutePath))
    }

    fun readFileBase64(context: Context, path: String): Result<ByteArray> {
        return try {
            val dir = shareDir(context)
            val file = File(path)
            if (!file.canonicalPath.startsWith(dir.canonicalPath + File.separator) || !file.isFile) {
                return Result.failure(IllegalStateException("文件已失效,请重新分享"))
            }
            if (file.length() > MAX_IMAGE_BYTES) return Result.failure(IllegalStateException("文件超过 10MB"))
            Result.success(file.readBytes())
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun clipText(text: String): String =
        if (text.length > MAX_TEXT_CHARS) text.substring(0, MAX_TEXT_CHARS) else text

    private fun isImageMime(mime: String): Boolean = mime.startsWith("image/", ignoreCase = true)

    private fun resolveMime(context: Context, uri: Uri): String {
        val fromResolver = context.contentResolver.getType(uri)
        if (!fromResolver.isNullOrBlank()) return fromResolver
        return guessMimeFromUri(uri) ?: "application/octet-stream"
    }

    private fun guessMimeFromUri(uri: Uri): String? {
        val ext = MimeTypeMap.getFileExtensionFromUrl(uri.toString())
        if (!ext.isNullOrBlank()) {
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext.lowercase())?.let { return it }
        }
        val last = uri.lastPathSegment?.substringAfterLast('.', "") ?: ""
        if (last.isNotBlank()) {
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(last.lowercase())?.let { return it }
        }
        return null
    }

    private fun displayName(context: Context, uri: Uri, index: Int, mime: String): String {
        var raw: String? = null
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) raw = c.getString(0)
            }
        }
        val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "bin"
        val name = raw?.takeIf { it.isNotBlank() } ?: "share-$index.$ext"
        return name.replace(Regex("[\\\\/:*?\"<>|\\r\\n\\t]"), "_").take(120)
    }

    private fun fileSize(context: Context, uri: Uri): Long {
        var size = -1L
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.SIZE)
                    if (idx >= 0 && !c.isNull(idx)) size = c.getLong(idx)
                }
            }
        }
        if (size < 0) {
            runCatching {
                context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { size = it.length }
            }
        }
        return size
    }

    /** 复制到缓存，超过单文件/剩余总量限制返回 -1，其它失败返回 0。 */
    private fun copyToFile(context: Context, uri: Uri, dest: File, maxBytes: Long, maxTotal: Long): Long {
        if (maxTotal <= 0) return -1
        return try {
            val input = context.contentResolver.openInputStream(uri) ?: return 0
            input.use { ins ->
                FileOutputStream(dest).use { out ->
                    val buf = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val n = ins.read(buf)
                        if (n <= 0) break
                        total += n
                        if (total > maxBytes || total > maxTotal) return -1
                        out.write(buf, 0, n)
                    }
                    out.flush()
                    total
                }
            }
        } catch (_: Exception) {
            if (dest.exists()) dest.delete()
            0
        }
    }

    private fun thumbDataUrl(file: File, mime: String): String? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (bounds.outWidth / sample > THUMB_MAX_SIDE || bounds.outHeight / sample > THUMB_MAX_SIDE) sample *= 2
            val bitmap = BitmapFactory.decodeFile(
                file.absolutePath,
                BitmapFactory.Options().apply { inSampleSize = sample },
            ) ?: return null
            val scaled = if (bitmap.width > THUMB_MAX_SIDE || bitmap.height > THUMB_MAX_SIDE) {
                val ratio = THUMB_MAX_SIDE.toFloat() / maxOf(bitmap.width, bitmap.height)
                val w = maxOf(1, (bitmap.width * ratio).toInt())
                val h = maxOf(1, (bitmap.height * ratio).toInt())
                Bitmap.createScaledBitmap(bitmap, w, h, true).also { if (it !== bitmap) bitmap.recycle() }
            } else bitmap
            val out = java.io.ByteArrayOutputStream()
            val fmt = if (mime.equals("image/png", ignoreCase = true)) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
            scaled.compress(fmt, if (fmt == Bitmap.CompressFormat.JPEG) THUMB_QUALITY else 100, out)
            scaled.recycle()
            "data:image/jpeg;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        }.getOrNull()
    }
}

private fun ShareFile.thumbBitmap(): Bitmap? {
    val raw = thumb ?: return null
    return runCatching {
        val data = raw.substringAfter("base64,", raw)
        val bytes = Base64.decode(data, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }.getOrNull()
}
