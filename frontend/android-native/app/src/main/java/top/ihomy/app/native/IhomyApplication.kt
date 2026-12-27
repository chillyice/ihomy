package top.ihomy.app.nativeclient

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.SvgDecoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import top.ihomy.app.nativeclient.platform.PlatformBootstrap
import top.ihomy.app.nativeclient.platform.diagnostics.CrashStore

class IhomyApplication : Application(), ImageLoaderFactory {
    // 系统可以只为 WorkManager、磁贴或开机广播唤起进程。绑定后台服务不需要创建前台网络、主题和会话。
    private val foreground = lazy {
        AppEnvironment(this).also { PlatformBootstrap.restoreSchedules(this, it.scope) }
    }
    val readyEnvironment: AppEnvironment?
        get() = if (foreground.isInitialized()) foreground.value else null

    suspend fun openForeground(): AppEnvironment = withContext(Dispatchers.IO) { foreground.value }

    override fun onCreate() {
        super.onCreate()
        runCatching { CrashStore.install(this) }
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .okHttpClient { readyEnvironment?.imageOkHttpClient ?: OkHttpClient() }
            .components { add(SvgDecoder.Factory()) }
            .crossfade(true)
            .build()
    }
}
