package top.ihomy.app.nativeclient

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient
import top.ihomy.app.nativeclient.features.settings.WarmBackgroundState
import top.ihomy.app.nativeclient.core.auth.KeystoreSessionStorage
import top.ihomy.app.nativeclient.core.auth.SessionStore
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.net.ApiClient
import top.ihomy.app.nativeclient.core.net.HttpClient
import top.ihomy.app.nativeclient.core.theme.ThemeStore
import java.util.concurrent.TimeUnit

/** 应用级组合根:网络、会话、主题与协程作用域的唯一持有者 */
class AppEnvironment(app: Application) {
    val http: HttpClient = HttpClient(AppConfig.apiBase)
    val sessionStorage = KeystoreSessionStorage(app)
    val session = SessionStore(http, sessionStorage).apply {
        onAccountLeaving = { top.ihomy.app.nativeclient.features.kitchen.DishTimers.clear(app) }
    }
    val api = ApiClient(http, session)
    val themeStore: ThemeStore = ThemeStore.from(app)
    internal val warmBackground = WarmBackgroundState()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** 图片加载专用 OkHttp:给 /files 下的请求补 Bearer 头(后端 FileAccessService 认 Bearer 或 ihomy_at cookie) */
    val imageOkHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val request = chain.request()
                val token = session.accessTokenSnapshot()
                if (token.isNotEmpty() && request.url.encodedPath.startsWith("/files/") &&
                    AppConfig.isSiteUrl(request.url.toString())
                ) {
                    chain.proceed(
                        request.newBuilder()
                            .header("Authorization", "Bearer $token")
                            .build(),
                    )
                } else {
                    chain.proceed(request)
                }
            }
            .build()
    }
}
