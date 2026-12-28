package top.ihomy.app.nativeclient.features.auth

import android.annotation.SuppressLint
import android.view.View
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import java.io.ByteArrayInputStream
import java.util.UUID
import org.json.JSONObject

internal object DemoSite {
    private val pattern = Regex("""https://review(?:-[a-z0-9]{1,20})?\.(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z]{2,63}""")
    fun valid(value: String) = value.length <= 261 && pattern.matches(value)
    fun accepts(origin: String, url: String) = valid(origin) && (url == origin || url.startsWith(origin + "/"))
}

private class DemoClient(private val origin: String, private val stop: () -> Unit) : WebViewClient() {
    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
        !DemoSite.accepts(origin, request.url.toString())

    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
        if (DemoSite.accepts(origin, request.url.toString())) return null
        return WebResourceResponse("text/plain", "utf-8", 403, "Blocked", emptyMap(), ByteArrayInputStream(byteArrayOf()))
    }

    override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
        if (!DemoSite.accepts(origin, url)) {
            view.stopLoading()
            stop()
        }
    }

    override fun onReceivedError(view: WebView, request: WebResourceRequest, error: android.webkit.WebResourceError) {
        if (request.isForMainFrame) stop()
    }

    override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
        if (request.isForMainFrame) stop()
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun DemoWorkspace(close: () -> Unit) {
    val context = LocalContext.current
    val origin = remember {
        runCatching {
            val json = context.assets.open("WorkspacePolicy.json").bufferedReader().use { it.readText() }
            JSONObject(json).getString("demoOrigin").takeIf(DemoSite::valid)
        }.getOrNull()
    }
    val profile = remember { "ihomy_demo_" + UUID.randomUUID().toString().replace("-", "") }
    var failure by remember { mutableStateOf<String?>(null) }
    var opened by remember { mutableStateOf(false) }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)) {
        Surface(modifier = Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("演示工作区", modifier = Modifier.weight(1f))
                    TextButton(onClick = close) { Text("退出演示") }
                }
                if (!opened || failure != null || origin == null) {
                    Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(failure ?: if (origin == null) "演示环境尚未配置，请稍后再试。" else
                            "使用独立网页会话。只使用演示账号和虚构内容，不会带入日常登录信息或本机照片备份。")
                        if (origin != null && failure == null) {
                            Text(origin)
                            TextButton(onClick = {
                                if (runCatching { WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE) }.getOrDefault(false)) {
                                    opened = true
                                } else {
                                    failure = "系统 WebView 不支持独立会话，请更新后重试。"
                                }
                            }) { Text("进入演示") }
                        }
                    }
                } else {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            WebView(ctx).apply {
                                // Set a fresh profile before any navigation. Never reuse the family WebView.
                                runCatching {
                                    WebViewCompat.setProfile(this, profile)
                                    importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
                                    isSaveEnabled = false
                                    settings.allowFileAccess = false
                                    settings.allowContentAccess = false
                                    settings.domStorageEnabled = true
                                    settings.javaScriptEnabled = true
                                    settings.cacheMode = android.webkit.WebSettings.LOAD_NO_CACHE
                                    webViewClient = DemoClient(origin) { failure = "演示服务不可用，请退出后重试。" }
                                    loadUrl(origin + "/login")
                                }.onFailure { failure = "独立会话不可用，已停止加载。" }
                            }
                        },
                        onRelease = { view ->
                            view.stopLoading()
                            view.destroy()
                            // Cleanup is best effort. A later visit always allocates another profile.
                            runCatching { ProfileStore.getInstance().deleteProfile(profile) }
                        },
                    )
                }
            }
        }
    }
}
