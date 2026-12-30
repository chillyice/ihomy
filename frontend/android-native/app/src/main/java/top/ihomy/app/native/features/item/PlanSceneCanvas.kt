package top.ihomy.app.nativeclient.features.item

import android.annotation.SuppressLint
import android.content.Context
import android.util.Base64
import android.webkit.*
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

// 只解析首帧、渲染失败及选区。编号保留十进制文本直至转换为 Long。
internal fun planSceneEvents(raw: String): List<Pair<String, Long>> {
    val events = try {
        Json.decodeFromString<List<String>>(raw)
    } catch (_: IllegalArgumentException) {
        return emptyList()
    }
    return events.mapNotNull { event ->
        val kind = event.substringBefore('/')
        val number = event.substringAfter('/', "")
        val id = number.toLongOrNull() ?: return@mapNotNull null
        if (number != id.toString()) return@mapNotNull null
        when (kind) {
            "ready", "fault" -> if (id == 0L) kind to id else null
            "room", "device" -> if (id > 0) kind to id else null
            else -> null
        }
    }
}

private fun scenePage(context: Context): String {
    fun source(asset: String) = context.assets.open("itemPlan/$asset").bufferedReader().use { it.readText() }
    // 模板只拼本包内的 ES 模块，业务参数由 evaluateJavascript 另行传入。
    val modules = listOf("roomDesign", "scene/shaders", "scene/snapshot", "scene/geometry", "scene/renderer")
        .joinToString("\n") { name ->
            source("$name.js").lineSequence().filterNot { it.trimStart().startsWith("import ") }.joinToString("\n")
        }
    return source("scene/native.html").replace("// IHOMY_MODULES", modules)
}

private class PlanWebClient(val loaded: () -> Unit, val failed: () -> Unit) : WebViewClient() {
    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
    override fun onPageFinished(view: WebView, url: String?) { loaded() }
    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
        failed()
        return true
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun PlanSceneCanvas(
    model: String, data: String, action: Pair<Int, String>,
    onPick: (String, Long) -> Unit, onFault: () -> Unit,
    loading: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val currentFault by rememberUpdatedState(onFault)
    val currentPick by rememberUpdatedState(onPick)
    var page by remember { mutableStateOf<String?>(null) }
    var ready by remember { mutableStateOf(false) }
    var painted by remember(model) { mutableStateOf(false) }
    var web by remember { mutableStateOf<WebView?>(null) }
    var lastModel by remember { mutableStateOf<String?>(null) }
    var lastState by remember { mutableStateOf<String?>(null) }
    var lastAction by remember { mutableIntStateOf(action.first) }

    LaunchedEffect(context) {
        try {
            page = withContext(Dispatchers.IO) { scenePage(context) }
        } catch (_: java.io.IOException) { currentFault() }
    }

    page?.let { document ->
        AndroidView(
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.blockNetworkLoads = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.domStorageEnabled = false
                    settings.cacheMode = WebSettings.LOAD_NO_CACHE
                    contentDescription = "立体户型图，单指旋转，双指缩放"
                    webViewClient = PlanWebClient({ ready = true }, { currentFault() })
                    // 只接受本地页面的选区编号，所有权限、选区和确认仍由原生界面处理。
                    webChromeClient = object : WebChromeClient() {
                        override fun onReceivedTitle(view: WebView, title: String?) {
                            if (view !== web || title.isNullOrBlank()) return
                            view.evaluateJavascript("window.takePlanEvents?.() || []") { raw ->
                                if (view !== web || raw == null) return@evaluateJavascript
                                for ((kind, id) in planSceneEvents(raw)) {
                                    when (kind) {
                                        "fault" -> {
                                            currentFault()
                                            return@evaluateJavascript
                                        }
                                        "ready" -> painted = true
                                        else -> currentPick(kind, id)
                                    }
                                }
                            }
                        }
                    }
                    web = this
                    loadDataWithBaseURL("https://appassets.androidplatform.net/", document, "text/html", "utf-8", null)
                }
            },
            modifier = Modifier.fillMaxSize(),
            onRelease = { view ->
                ready = false
                web = null
                view.stopLoading()
                view.webViewClient = WebViewClient()
                view.webChromeClient = null
                view.destroy()
            },
        )
    }

    if (!painted) {
        loading()
        // 这一段覆盖 WebView 或本地脚本还没有就绪的阶段，首帧呈现或离开页面时取消。
        LaunchedEffect(model) {
            delay(22_000L)
            if (!painted) currentFault()
        }
    }

    LaunchedEffect(ready, model, data, action) {
        val view = web ?: return@LaunchedEffect
        if (!ready) return@LaunchedEffect
        fun send(method: String, value: String = "") {
            val encoded = Base64.encodeToString(value.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
            view.evaluateJavascript("window.planFrame && window.planFrame('$method','$encoded')") {
                if (web === view && it != "true") currentFault()
            }
        }
        if (lastModel != model) {
            send("load", model)
            lastModel = model
            lastState = null
        }
        if (lastState != data) {
            send("state", data)
            lastState = data
        }
        if (lastAction != action.first) {
            lastAction = action.first
            if (action.second in setOf("flat", "reset", "left", "right", "in", "out", "lock")) send(action.second)
        }
    }
}
