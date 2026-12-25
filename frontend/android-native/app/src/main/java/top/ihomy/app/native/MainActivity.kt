package top.ihomy.app.nativeclient

import android.content.Intent
import kotlinx.coroutines.launch
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import top.ihomy.app.nativeclient.platform.AppIconManager
import top.ihomy.app.nativeclient.platform.AppUpdateManager
import top.ihomy.app.nativeclient.platform.BiometricPromptManager
import top.ihomy.app.nativeclient.platform.LocalPrefs
import top.ihomy.app.nativeclient.platform.PhotoBackupManager
import top.ihomy.app.nativeclient.platform.LiveController
import top.ihomy.app.nativeclient.platform.PipController
import top.ihomy.app.nativeclient.platform.ShareInboxManager
import top.ihomy.app.nativeclient.platform.live.AppVisibility

class MainActivity : ComponentActivity() {
    private var deepLinkTick by mutableIntStateOf(0)
    private var deepLinkRaw by mutableStateOf<String?>(null)
    private var shareTick by mutableIntStateOf(0)
    private var pausedAt = 0L
    private var lockBusy = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        AppVisibility.setForeground(false)
        handleIncoming(intent, coldStart = true)
        val env = (application as IhomyApplication).environment
        setContent {
            IhomyApp(env, authLinkKey = deepLinkTick, deepLinkRaw = deepLinkRaw, shareTick = shareTick)
        }
    }

    // 冷启动与运行期唤起共用:自定义 scheme / 站内链接更新深链,系统分享/打开文件进 ShareIntake
    private fun handleIncoming(intent: Intent?, coldStart: Boolean) {
        if (intent == null) return
        val data = intent.data
        if (data != null) {
            val raw = data.toString()
            if (!coldStart || deepLinkRaw != raw) {
                deepLinkRaw = raw
                deepLinkTick++
            }
        }
        if (ShareInboxManager.captureAndNotify(this, intent)) shareTick++
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncoming(intent, coldStart = false)
    }

    override fun onStart() {
        super.onStart()
        AppIconManager.handleOnStart()
    }

    override fun onResume() {
        super.onResume()
        AppVisibility.setForeground(true)
        val env = (application as IhomyApplication).environment
        val logged = env.session.isLoggedIn
        LiveController.sync(this, logged)
        runCatching { AppUpdateManager.onForeground(applicationContext) }
        runCatching { PhotoBackupManager.onForeground(applicationContext) }
        val gap = if (pausedAt > 0L) SystemClock.elapsedRealtime() - pausedAt else 0L
        pausedAt = 0L
        if (gap > LocalPrefs.APP_LOCK_AFTER_MS && LocalPrefs.appLockEnabled(this) && logged) {
            checkAppLock(env)
        }
    }

    private fun checkAppLock(env: AppEnvironment) {
        if (lockBusy) return
        val avail = BiometricPromptManager.available(this)
        if (!avail.available) {
            LocalPrefs.setAppLockEnabled(this, false)
            return
        }
        lockBusy = true
        BiometricPromptManager.verify(
            activity = this,
            title = "ihomy 已锁定",
            subtitle = "验证指纹或人脸继续",
            cancelText = "取消",
        ) { result ->
            lockBusy = false
            if (result.isSuccess) return@verify
            val reason = result.exceptionOrNull()?.message.orEmpty()
            if (reason == "busy") return@verify
            if (reason in setOf(
                    "no_enrollment",
                    "no_hardware",
                    "unsupported",
                    "hw_unavailable",
                    "security_update",
                )
            ) {
                LocalPrefs.setAppLockEnabled(this, false)
                return@verify
            }
            env.scope.launch { env.session.logout() }
        }
    }

    override fun onPause() {
        AppVisibility.setForeground(false)
        pausedAt = SystemClock.elapsedRealtime()
        super.onPause()
    }

    override fun onStop() {
        AppIconManager.handleOnStop(this)
        super.onStop()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        PipController.enterIfActive(this)
    }
}
