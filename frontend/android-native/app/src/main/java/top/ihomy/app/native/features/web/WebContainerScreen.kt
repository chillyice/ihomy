package top.ihomy.app.nativeclient.features.web

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import org.json.JSONObject
import org.json.JSONTokener
import top.ihomy.app.nativeclient.AppEnvironment
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.auth.AuthUser
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.ErrorState
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.PageHeader
import top.ihomy.app.nativeclient.core.design.paperGround
import top.ihomy.app.nativeclient.core.net.ApiEnvelopeParser

/**
 * 长尾模块的 WebView 容器:
 * - 文档开始前注入 localStorage 令牌(userInfo/token/refreshToken)与 ihomy_at cookie;
 * - 页面内续期/切家庭后把 localStorage 的令牌轮询回写原生会话,避免双令牌轮换冲突;
 * - 文件选择、外链跳转、返回手势走系统能力。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebContainerScreen(path: String, title: String, onBack: () -> Unit) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    val url = remember(path) { AppConfig.webUrl(path) }
    val origin = remember { AppConfig.webOrigin }

    var webView by remember(url) { mutableStateOf<WebView?>(null) }
    var loading by remember { mutableStateOf(true) }
    var progress by remember { mutableIntStateOf(0) }
    var errorText by remember { mutableStateOf<String?>(null) }
    val reloadGuard = remember(url) { booleanArrayOf(false) }
    var fileChooserCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }

    val fileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val callback = fileChooserCallback
        fileChooserCallback = null
        if (callback == null) return@rememberLauncherForActivityResult
        val data = result.data
        val uris: Array<Uri>? = when {
            result.resultCode != Activity.RESULT_OK || data == null -> null
            data.clipData != null -> {
                val clip = data.clipData!!
                Array(clip.itemCount) { index -> clip.getItemAt(index).uri }
            }
            data.data != null -> arrayOf(data.data!!)
            else -> null
        }
        callback.onReceiveValue(uris)
    }

    fun syncFromWeb() {
        val view = webView ?: return
        view.evaluateJavascript(SYNC_READ_JS) { raw ->
            val payload = parseEvaluateString(raw) ?: return@evaluateJavascript
            try {
                val obj = JSONObject(payload)
                env.session.applyFromWeb(
                    accessToken = obj.optString("accessToken"),
                    refreshToken = obj.optString("refreshToken"),
                    userInfoJson = obj.optString("userInfo").takeIf { it.isNotBlank() && it != "null" },
                )
            } catch (_: Exception) {
                // 页面尚未写入或结构不符,下一轮再试
            }
        }
    }

    fun reload() {
        val view = webView
        if (view == null) {
            errorText = null
            loading = true
            return
        }
        errorText = null
        loading = true
        progress = 0
        reloadGuard[0] = false
        applySession(env)
        view.loadUrl(url)
    }

    fun handleBack() {
        val view = webView
        if (errorText == null && view != null && view.canGoBack()) {
            view.goBack()
        } else {
            onBack()
        }
    }

    BackHandler { handleBack() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .paperGround(palette),
    ) {
        // 手机页头已对齐 web MobileHeader;平板页头与其它子页一致保留主区左右 24dp 内边距
        PageHeader(
            title = title,
            modifier = if (device.isTablet) {
                Modifier.padding(start = 24.dp, end = 24.dp)
            } else {
                Modifier
            },
            onBack = { handleBack() },
        )
        if (loading && progress in 1..99) {
            LinearProgressIndicator(
                progress = { progress / 100f },
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = palette.brand,
                trackColor = Color.Transparent,
            )
        }
        Box(modifier = Modifier.fillMaxSize()) {
            key(url) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { context ->
                        val view = WebView(context)
                        view.settings.javaScriptEnabled = true
                        view.settings.domStorageEnabled = true
                        view.settings.databaseEnabled = true
                        view.settings.mediaPlaybackRequiresUserGesture = false
                        view.settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        view.settings.useWideViewPort = true
                        view.settings.loadWithOverviewMode = false
                        view.setBackgroundColor(android.graphics.Color.TRANSPARENT)

                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(view, true)

                        view.addJavascriptInterface(NativeBridge(env), BRIDGE_NAME)
                        runCatching {
                            WebViewCompat.addDocumentStartJavaScript(view, DOCUMENT_START_JS, setOf(origin))
                        }

                        view.webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(webView: WebView?, newProgress: Int) {
                                progress = newProgress
                                if (newProgress >= 100) loading = false
                            }

                            override fun onShowFileChooser(
                                webView: WebView?,
                                filePathCallback: ValueCallback<Array<Uri>>?,
                                fileChooserParams: FileChooserParams?,
                            ): Boolean {
                                fileChooserCallback?.onReceiveValue(null)
                                fileChooserCallback = filePathCallback
                                val multiple = fileChooserParams?.mode == FileChooserParams.MODE_OPEN_MULTIPLE
                                return try {
                                    val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
                                        addCategory(Intent.CATEGORY_OPENABLE)
                                        type = "*/*"
                                        putExtra(Intent.EXTRA_ALLOW_MULTIPLE, multiple)
                                    }
                                    fileLauncher.launch(intent)
                                    true
                                } catch (_: Exception) {
                                    fileChooserCallback = null
                                    filePathCallback?.onReceiveValue(null)
                                    true
                                }
                            }
                        }

                        view.webViewClient = object : WebViewClient() {
                            override fun onPageStarted(webView: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                                loading = true
                                errorText = null
                            }

                            override fun onPageFinished(webView: WebView?, url: String?) {
                                loading = false
                                if (webView == null || url == null) return
                                // 文档开始注入失败时的兜底:页面加载后补写 localStorage 再重载一次
                                webView.evaluateJavascript(INJECT_JS) { raw ->
                                    if (raw == "false" && !reloadGuard[0]) {
                                        reloadGuard[0] = true
                                        webView.reload()
                                    }
                                }
                                syncFromWeb()
                            }

                            override fun onReceivedError(
                                webView: WebView?,
                                request: WebResourceRequest?,
                                error: WebResourceError?,
                            ) {
                                if (request?.isForMainFrame == true) {
                                    loading = false
                                    errorText = "页面加载失败，请检查网络后重试"
                                }
                            }

                            override fun shouldOverrideUrlLoading(
                                webView: WebView?,
                                request: WebResourceRequest?,
                            ): Boolean {
                                val target = request?.url ?: return false
                                val scheme = target.scheme.orEmpty()
                                if (scheme != "http" && scheme != "https") return false
                                val host = target.host.orEmpty()
                                val originHost = Uri.parse(origin).host.orEmpty()
                                if (host == originHost || host.endsWith(".$originHost")) return false
                                return try {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, target))
                                    true
                                } catch (_: Exception) {
                                    true
                                }
                            }
                        }

                        view.setDownloadListener { downloadUrl, _, _, _, _ ->
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(downloadUrl)))
                            }
                        }

                        applySession(env)
                        view.loadUrl(url)
                        webView = view
                        view
                    },
                )
            }
            val message = errorText
            if (message != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .paperGround(palette),
                ) {
                    ErrorState(
                        message = message,
                        onRetry = { reload() },
                        modifier = Modifier.align(androidx.compose.ui.Alignment.Center),
                    )
                }
            }
        }
    }

    // 定时把 Web 侧续期后的令牌回写原生会话
    LaunchedEffect(url) {
        while (isActive) {
            delay(3000)
            syncFromWeb()
        }
    }

    DisposableEffect(url) {
        onDispose {
            fileChooserCallback?.onReceiveValue(null)
            fileChooserCallback = null
            webView?.removeJavascriptInterface(BRIDGE_NAME)
            webView?.destroy()
            webView = null
        }
    }
}

private fun applySession(env: AppEnvironment) {
    val token = env.session.accessTokenSnapshot()
    if (token.isEmpty()) return
    val origin = AppConfig.webOrigin
    val suffix = if (origin.startsWith("https://")) "Path=/; Secure" else "Path=/"
    runCatching {
        CookieManager.getInstance().setCookie(origin, "ihomy_at=$token; $suffix")
        CookieManager.getInstance().flush()
    }
}

private fun parseEvaluateString(raw: String?): String? {
    if (raw.isNullOrBlank() || raw == "null") return null
    return try {
        JSONTokener(raw).nextValue() as? String
    } catch (_: Exception) {
        null
    }
}

private class NativeBridge(private val env: AppEnvironment) {
    @JavascriptInterface
    fun getSession(): String = buildSessionJson(env)

    @JavascriptInterface
    fun syncSession(accessToken: String?, refreshToken: String?, userInfo: String?) {
        env.scope.launch {
            env.session.applyFromWeb(
                accessToken = accessToken.orEmpty(),
                refreshToken = refreshToken.orEmpty(),
                userInfoJson = userInfo,
            )
        }
    }
}

private fun buildSessionJson(env: AppEnvironment): String {
    val token = env.session.accessTokenSnapshot()
    val refresh = env.session.refreshTokenSnapshot()
    val user = env.session.currentUserSnapshot()
    val userJson = user?.let {
        runCatching { ApiEnvelopeParser.json.encodeToString<AuthUser>(it) }.getOrNull()
    }.orEmpty()
    return JSONObject()
        .put("accessToken", token)
        .put("refreshToken", refresh)
        .put("userInfo", userJson)
        .toString()
}

private const val BRIDGE_NAME = "__ihomyNative"

private const val DOCUMENT_START_JS = """
(function () {
  try {
    var native = window.__ihomyNative;
    if (!native || !native.getSession) return;
    var s = JSON.parse(native.getSession() || '{}');
    if (!s.accessToken) return;
    if (localStorage.getItem('token') !== s.accessToken) {
      localStorage.setItem('token', s.accessToken);
    }
    if (s.refreshToken) localStorage.setItem('refreshToken', s.refreshToken);
    if (s.userInfo) localStorage.setItem('userInfo', s.userInfo);
  } catch (e) {}
})();
"""

private const val INJECT_JS = """
(function () {
  try {
    var native = window.__ihomyNative;
    if (!native || !native.getSession) return 'true';
    var s = JSON.parse(native.getSession() || '{}');
    if (!s.accessToken) return 'true';
    var same = localStorage.getItem('token') === s.accessToken &&
      (!s.refreshToken || localStorage.getItem('refreshToken') === s.refreshToken) &&
      (!s.userInfo || localStorage.getItem('userInfo') === s.userInfo);
    if (same) return 'true';
    localStorage.setItem('token', s.accessToken);
    if (s.refreshToken) localStorage.setItem('refreshToken', s.refreshToken);
    if (s.userInfo) localStorage.setItem('userInfo', s.userInfo);
    return 'false';
  } catch (e) { return 'true'; }
})();
"""

private const val SYNC_READ_JS = """
(function () {
  try {
    return JSON.stringify({
      accessToken: localStorage.getItem('token') || '',
      refreshToken: localStorage.getItem('refreshToken') || '',
      userInfo: localStorage.getItem('userInfo') || ''
    });
  } catch (e) { return ''; }
})();
"""
