package top.ihomy.app.nativeclient.features.web

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.view.ContextThemeWrapper
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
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
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.doOnLayout
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlinx.serialization.encodeToString
import org.json.JSONObject
import top.ihomy.app.nativeclient.BuildConfig
import top.ihomy.app.nativeclient.features.chat.GameChatSlot
import top.ihomy.app.nativeclient.features.chat.LocalGameChatSlot
import top.ihomy.app.nativeclient.features.chat.isGameChatPath
import top.ihomy.app.nativeclient.features.chat.measureGameChatSlot
import top.ihomy.app.nativeclient.features.main.NativeRoutes
import top.ihomy.app.nativeclient.features.settings.rememberSettingsLanguage
import top.ihomy.app.nativeclient.AppEnvironment
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.auth.AuthUser
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.ErrorState
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.PageHeader
import top.ihomy.app.nativeclient.core.design.paperGround
import top.ihomy.app.nativeclient.core.net.ApiEnvelopeParser

/**
 * 长尾模块的 WebView 容器:
 * - 仅对本站顶层页面提供短期访问令牌，续期和退出由原生端串行处理。
 * - 文件选择、外链跳转、返回手势走系统能力。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebContainerScreen(
    path: String,
    title: String,
    onBack: () -> Unit,
    onOfficeDraft: ((String) -> Boolean)? = null,
    onPathChanged: (String) -> Unit = {},
    onTouchCook: ((Long) -> Boolean)? = null,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    val locale by rememberUpdatedState(rememberSettingsLanguage().locale)
    val gameSlot by rememberUpdatedState(LocalGameChatSlot.current)
    val theme by env.themeStore.theme.collectAsState()
    val mode by env.themeStore.mode.collectAsState()
    val automatic by env.themeStore.autoMode.collectAsState()
    val url = remember(path) { AppConfig.webUrl(path) }
    val origin = remember { AppConfig.webOrigin }
    val touchReader = remember(url) { top.ihomy.app.nativeclient.features.touch.TouchReader() }

    var webView by remember(url) { mutableStateOf<WebView?>(null) }
    var loading by remember(url) { mutableStateOf(true) }
    var progress by remember(url) { mutableIntStateOf(0) }
    var rendererLost by remember(url) { mutableStateOf(false) }
    var navigation by remember(url) { mutableIntStateOf(0) }
    var openedAt by remember(url) { mutableIntStateOf(-1) }
    var retryCount by remember(url) { mutableIntStateOf(0) }
    var slow by remember(url, navigation, loading) { mutableStateOf(false) }
    var prepare by remember(url) { mutableStateOf<Job?>(null) }
    var initialized by remember(url) { mutableStateOf(false) }
    var supportsHost by remember(url) { mutableStateOf(false) }
    var errorText by remember(url) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val officeDraft by rememberUpdatedState(onOfficeDraft)
    val context = androidx.compose.ui.platform.LocalContext.current
    var export by remember(url) { mutableStateOf<Pair<Long,ByteArray>?>(null) }
    val saveOffice = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val item = export
        export = null
        if (uri != null && item != null && item.first == env.session.sessionGeneration && env.session.isLoggedIn) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching { requireNotNull(context.contentResolver.openOutputStream(uri)).use { it.write(item.second) } }.isSuccess
                }
                android.widget.Toast.makeText(context, if(ok) "文件已保存" else "保存失败", android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }
    var currentPath by remember(url) { mutableStateOf(path) }
    // WebView 在部分系统会首次加载 Chromium。先画出本页和返回控件，再初始化内核。
    LaunchedEffect(url) {
        withFrameNanos { }
        withFrameNanos { }
        supportsHost = WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)
        initialized = true
    }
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

    fun isCurrent(view: WebView?): Boolean = view != null && !rendererLost && webView === view

    // 重试创建新实例。失效的 Cookie 回调、上一页以及旧渲染进程的回调都不能操作新页面。
    fun retry() {
        prepare?.cancel()
        fileChooserCallback?.onReceiveValue(null)
        fileChooserCallback = null
        webView = null
        retryCount++
        navigation++
        rendererLost = false
        errorText = null
        loading = true
        progress = 0
    }

    LaunchedEffect(webView, navigation, loading) {
        val view = webView ?: return@LaunchedEffect
        val attempt = navigation
        if (!loading) return@LaunchedEffect
        watchHostedPage(
            active = { isCurrent(view) && attempt == navigation && loading && errorText == null },
            onSlow = {
                slow = true
                if (BuildConfig.DEBUG && BuildConfig.APPLICATION_ID == "top.ihomy.app.reviews26" &&
                    origin == "http://127.0.0.1:19482"
                ) {
                    val stage = when {
                        view.url == null -> "session"
                        progress < 100 -> "document"
                        else -> "paint"
                    }
                    android.util.Log.i("IhomyLayout", "${android.os.SystemClock.elapsedRealtime()} waiting $stage")
                }
            },
            onTimeout = {
                prepare?.cancel()
                navigation++
                rendererLost = true
                loading = false
                errorText = "页面加载失败，请检查网络后重试"
            },
        )
    }

    fun load(view: WebView) {
        val attempt = ++navigation
        errorText = null
        loading = true
        progress = 0
        if (!supportsHost) {
            errorText = "请升级 Android 系统 WebView 后重试"
            loading = false
            return
        }
        val generation = env.session.sessionGeneration
        prepare?.cancel()
        prepare = scope.launch {
            val applied = applySession(env)
            if (!isCurrent(view) || navigation != attempt) return@launch
            if (applied && generation == env.session.sessionGeneration) {
                view.loadUrl(url)
            } else {
                loading = false
                errorText = "页面加载失败，请检查网络后重试"
            }
        }
    }

    fun handleBack() {
        val view = webView
        if (errorText == null && view != null && view.canGoBack()) {
            view.goBack()
        } else {
            onBack()
        }
    }

    val hostedBack by rememberUpdatedState(newValue = { handleBack() })
    val closeModule by rememberUpdatedState(onBack)
    BackHandler { handleBack() }
    val immersive = NativeRoutes.isImmersive(currentPath)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .then(if (immersive && device.isPhone) Modifier.systemBarsPadding() else Modifier)
            .paperGround(palette),
    ) {
        // 手机页头已对齐 web MobileHeader;平板页头与其它子页一致保留主区左右 24dp 内边距
        if (!immersive) PageHeader(
            title = title.ifBlank {
                when (currentPath.substringBefore('?').trimEnd('/')) {
                    "/games" -> "小游戏"
                    "/ops" -> "运维管理"
                    "/app" -> "客户端下载"
                    else -> "ihomy"
                }
            },
            modifier = if (device.isTablet) {
                Modifier.padding(start = 24.dp, end = 24.dp)
            } else {
                Modifier
            },
            onBack = { handleBack() },
            actions = {
                // 首屏内容可能先于 WebView 的绘制回调出现，重试不遮挡正文和编辑区。
                if (loading && slow) {
                    EpButton(text = "重新加载", kind = EpButtonKind.Text, onClick = { retry() })
                }
            },
        )
        Box(modifier = Modifier.fillMaxSize()) {
            if (initialized && !rendererLost) key(url, retryCount) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { context ->
                        // WebView 根据宿主的 isLightTheme 决定 prefers-color-scheme。
                        // 独立产品页也跟随应用的晨暮，不能被系统默认亮色覆盖。
                        val style = if (palette.isDark) android.R.style.Theme_Material_NoActionBar
                            else android.R.style.Theme_Material_Light_NoActionBar
                        val view = WebView(ContextThemeWrapper(context, style))
                        // 只给 AndroidView 设置 fillMaxSize 时，WebView 仍可能按 WRAP_CONTENT
                        // 计算 CSS 视口。此时 innerHeight 非零，100vh / 100dvh 和对话框正文却塌成零高。
                        view.layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                        view.settings.userAgentString += " IhomyHost/1"
                        view.settings.javaScriptEnabled = true
                        view.settings.domStorageEnabled = true
                        view.settings.databaseEnabled = true
                        view.settings.mediaPlaybackRequiresUserGesture = false
                        view.settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        view.settings.useWideViewPort = true
                        view.settings.loadWithOverviewMode = false
                        view.setBackgroundColor(android.graphics.Color.TRANSPARENT)

                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(view, false)
                        val generation = env.session.sessionGeneration
                        val needsSession = env.session.isLoggedIn
                        if (supportsHost) {
                            WebViewCompat.addWebMessageListener(view, "ihomyHost", setOf(origin)) {
                                _, message, _, mainFrame, reply ->
                                if (mainFrame && isCurrent(view)) {
                                    val request = runCatching { JSONObject(message.data.orEmpty()) }.getOrNull()
                                    if (request != null) scope.launch {
                                        if (!isCurrent(view)) return@launch
                                        if (request.optString("action") == "touchCook") {
                                            val current = view.url.orEmpty()
                                            val code = request.optString("code")
                                            val id = request.optString("recipeId").toLongOrNull()
                                            val allowed = current.startsWith("$origin/") && view.isShown && errorText == null &&
                                                code.matches(Regex("[A-Za-z0-9_-]{22}")) && Uri.parse(current).path == "/n/$code" &&
                                                generation == env.session.sessionGeneration && env.session.isLoggedIn
                                            val result = when {
                                                !allowed || id == null || id <= 0 || onTouchCook == null -> "fallback"
                                                onTouchCook(id) -> "ok"
                                                else -> "hidden"
                                            }
                                            reply.postMessage(JSONObject().put("id", request.optLong("id")).put("status", result).toString())
                                        } else if (request.optString("action").startsWith("touch")) {
                                            touchReader.request(view, origin, request, valid = {
                                                val current = view.url.orEmpty()
                                                isCurrent(view) && view.isShown && !loading && errorText == null &&
                                                    current.startsWith("$origin/") && Uri.parse(current).path == "/touch" &&
                                                    generation == env.session.sessionGeneration && env.session.isLoggedIn
                                            }, reply = { reply.postMessage(it) })
                                        } else if (request.optString("action") in setOf("officeDraft","officeExport")) {
                                            val current = Uri.parse(view.url.orEmpty())
                                            val ok = isCurrent(view) && view.isShown && officeDraft != null &&
                                                current.path == "/tools/ai-playground" && current.getQueryParameter("office") == "1" &&
                                                generation == env.session.sessionGeneration && env.session.isLoggedIn
                                            val handled = ok && runCatching {
                                                if (request.optString("action") == "officeDraft") {
                                                    val text = request.getString("text")
                                                    text.length in 1..8000 && officeDraft?.invoke(text) == true
                                                } else {
                                                    val ext=request.getString("ext")
                                                    require(ext in setOf("docx","xlsx","png","txt","md","csv","pdf"))
                                                    val raw=request.getString("data")
                                                    require(raw.length in 1..12_000_000 && export == null)
                                                    val bytes=withContext(Dispatchers.Default) { android.util.Base64.decode(raw,android.util.Base64.NO_WRAP) }
                                                    require(generation == env.session.sessionGeneration && isCurrent(view))
                                                    export = generation to bytes
                                                    try { saveOffice.launch("ihomy-${System.currentTimeMillis()}.$ext") }
                                                    catch(e:Exception) { export=null; throw e }
                                                    true
                                                }
                                            }.getOrDefault(false)
                                            reply.postMessage(JSONObject().put("id",request.optLong("id")).put("handled",handled).toString())
                                        } else if (request.optString("action") in setOf("mealDevice", "mealAlerts")) {
                                            val current = view.url.orEmpty()
                                            val target = current.startsWith("$origin/") && Uri.parse(current).path == "/kitchen/meal" &&
                                                generation == env.session.sessionGeneration && env.session.isLoggedIn
                                            val result = JSONObject().put("id", request.optLong("id"))
                                            if (target) {
                                                val alerts = top.ihomy.app.nativeclient.features.kitchen.MealAlerts
                                                result.put("device", alerts.device(view.context))
                                                if (request.optString("action") == "mealAlerts")
                                                    result.put("scheduled", alerts.bridge(view.context, request.optString("plan")))
                                            }
                                            reply.postMessage(result.toString())
                                        } else if (request.optString("action") == "gameChatSlot") {
                                            // 只接受当前主框架的空位，不处理点击、录音、会话或导航指令。
                                            val slot = gameSlot ?: return@launch
                                            val current = view.url.orEmpty()
                                            val page = Uri.parse(current).path ?: return@launch
                                            if (!view.isShown || loading || errorText != null || !current.startsWith("$origin/") ||
                                                !isGameChatPath(page) || request.optString("path") != page ||
                                                page != currentPath.substringBefore('?') ||
                                                generation != env.session.sessionGeneration || !env.session.isLoggedIn
                                            ) return@launch
                                            val position = IntArray(2)
                                            view.getLocationInWindow(position)
                                            slot.value = when {
                                                request.optBoolean("missing") -> null
                                                request.optBoolean("hidden") -> GameChatSlot.Hidden
                                                else -> measureGameChatSlot(
                                                    request.optDouble("x"), request.optDouble("y"),
                                                    request.optDouble("width"), request.optDouble("height"),
                                                    request.optDouble("viewport"), position[0], position[1],
                                                    view.width, view.height, view.resources.displayMetrics.density,
                                                )
                                            }
                                        } else if (request.optString("action") == "back") {
                                            // 落点只能由原生栈决定，游戏先完成 Web 侧存档或退房。
                                            val current = view.url.orEmpty()
                                            val page = Uri.parse(current).path.orEmpty().trimEnd('/')
                                            val handled = view.isShown && current.startsWith("$origin/") &&
                                                canReturnFromHostedPage(page) && openedAt == navigation &&
                                                generation == env.session.sessionGeneration && env.session.isLoggedIn
                                            val result = JSONObject().put("id", request.optLong("id")).put("handled", handled)
                                            reply.postMessage(result.toString())
                                            if (handled) {
                                                if (page.startsWith("/games/")) closeModule() else hostedBack()
                                            }
                                        } else {
                                            val attempt = navigation
                                            val result = respondToHost(env, generation, request, locale)
                                            if (!isCurrent(view) || navigation != attempt) return@launch
                                            if (request.optString("action") == "open" && result.has("accessToken")) {
                                                openedAt = attempt
                                            }
                                            reply.postMessage(result.toString())
                                        }
                                    }
                                }
                            }
                        }

                        view.webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(webView: WebView?, newProgress: Int) {
                                if (isCurrent(view)) progress = newProgress
                            }

                            override fun onShowFileChooser(
                                webView: WebView?,
                                filePathCallback: ValueCallback<Array<Uri>>?,
                                fileChooserParams: FileChooserParams?,
                            ): Boolean {
                                if (!isCurrent(view)) return false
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
                                if (!isCurrent(view)) return
                                navigation++
                                loading = true
                                errorText = null
                            }

                            private var checking = -1

                            // 子资源缓慢时主文档可能已可见。两个回调都只启动一次当前导航的双帧检查。
                            override fun onPageCommitVisible(webView: WebView?, url: String?) = awaitContent(url)

                            override fun onPageFinished(webView: WebView?, url: String?) = awaitContent(url)

                            private fun awaitContent(url: String?) {
                                if (!isCurrent(view) || !loading || errorText != null || url?.startsWith("$origin/") != true) return
                                val attempt = navigation
                                if (checking == attempt || !view.isAttachedToWindow) return
                                checking = attempt
                                waitForWebPaint(view, active = { isCurrent(view) && navigation == attempt && loading && errorText == null }) { painted ->
                                    loading = false
                                    if (!painted || (needsSession && (openedAt != attempt ||
                                            generation != env.session.sessionGeneration || !env.session.isLoggedIn))) {
                                        errorText = "页面加载失败，请检查网络后重试"
                                    } else if (BuildConfig.DEBUG && BuildConfig.APPLICATION_ID == "top.ihomy.app.reviews26" &&
                                        origin == "http://127.0.0.1:19482"
                                    ) {
                                        confirmHostedLayout(view, origin, env.themeStore.mode.value)
                                    }
                                }
                            }

                            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                                if (isCurrent(view) && url != null && url.startsWith("$origin/")) {
                                    if (Uri.parse(url).path != "/touch") touchReader.cancel()
                                    currentPath = url.removePrefix(origin).substringBefore('#')
                                    onPathChanged(currentPath)
                                }
                            }

                            override fun onReceivedError(
                                webView: WebView?,
                                request: WebResourceRequest?,
                                error: WebResourceError?,
                            ) {
                                if (isCurrent(view) && request?.isForMainFrame == true) {
                                    loading = false
                                    errorText = "页面加载失败，请检查网络后重试"
                                }
                            }

                            override fun onRenderProcessGone(webView: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                                // 进程被系统收回后，旧 WebView 不可重用。onRelease 会移除并释放该实例。
                                if (isCurrent(view)) {
                                    navigation++
                                    rendererLost = true
                                    loading = false
                                    errorText = "页面加载失败，请检查网络后重试"
                                }
                                return true
                            }

                            override fun shouldOverrideUrlLoading(
                                webView: WebView?,
                                request: WebResourceRequest?,
                            ): Boolean {
                                if (!isCurrent(view)) return true
                                val target = request?.url ?: return false
                                if (!request.isForMainFrame || target.toString().startsWith("$origin/")) return false
                                if (target.scheme !in setOf("https", "http", "mailto", "tel")) return true
                                return try {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, target))
                                    true
                                } catch (_: Exception) {
                                    true
                                }
                            }
                        }

                        view.setDownloadListener { downloadUrl, _, _, _, _ ->
                            if (!isCurrent(view)) return@setDownloadListener
                            val target = Uri.parse(downloadUrl)
                            if (target.scheme !in setOf("https", "http")) return@setDownloadListener
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, target))
                            }
                        }

                        webView = view
                        view.doOnLayout { if (isCurrent(view)) load(view) }
                        view
                    },
                    onReset = null,
                    onRelease = { released ->
                        touchReader.cancel()
                        if (webView === released) webView = null
                        released.destroy()
                    },
                )
            }
            // 保持 WebView 附着以完成双帧绘制。认证和首帧确认前，原生层遮住内容并拦截触摸。
            if (loading || errorText != null) {
                Box(Modifier.fillMaxSize().paperGround(palette).pointerInput(Unit) { awaitCancellation() })
            }
            if (loading) {
                if (!slow || immersive) {
                    Column(
                        modifier = Modifier.align(androidx.compose.ui.Alignment.Center),
                        horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                    ) {
                        LoadingState()
                        if (slow) {
                            EpButton(text = "重新加载", kind = EpButtonKind.Primary, onClick = { retry() })
                        }
                    }
                }
                if (progress in 1..99) {
                    // 不占 WebView 布局高度，避免 100vh 在首屏来回变化。
                    LinearProgressIndicator(
                        progress = { progress / 100f },
                        modifier = Modifier.fillMaxWidth().height(2.dp),
                        color = palette.brand,
                        trackColor = Color.Transparent,
                    )
                }
            }
            val message = errorText
            if (message != null) {
                Box(modifier = Modifier.fillMaxSize()) {
                    ErrorState(
                        message = message,
                        onRetry = { retry() },
                        modifier = Modifier.align(androidx.compose.ui.Alignment.Center),
                    )
                }
            }
        }
    }

    // 仅游戏中启用测量。退到大厅、关闭浮窗、切换账号或主动拖开后立即释放占位。
    LaunchedEffect(webView, currentPath, gameSlot, loading, errorText) {
        val slot = gameSlot ?: return@LaunchedEffect
        val view = webView ?: return@LaunchedEffect
        if (loading || errorText != null || !isGameChatPath(currentPath)) return@LaunchedEffect
        val script = withContext(Dispatchers.IO) {
            view.context.assets.open("game-chat-slot.js").bufferedReader().use { it.readText() }
        }
        if (!isCurrent(view) || view.url?.startsWith("$origin/") != true) return@LaunchedEffect
        view.evaluateJavascript(script, null)
        try {
            awaitCancellation()
        } finally {
            slot.value = null
            if (isCurrent(view) && view.url?.startsWith("$origin/") == true) {
                view.evaluateJavascript("window.dispatchEvent(new Event('ihomy-release-game-slot'))", null)
            }
        }
    }

    // 切换设置或自动跨过日落时更新当前文档。保留正在编辑的内容、历史和滚动位置。
    LaunchedEffect(webView, theme, mode, automatic, locale) {
        val view = webView ?: return@LaunchedEffect
        if (view.url?.startsWith("$origin/") != true) return@LaunchedEffect
        val preference = hostAppearance(env, locale)
        view.evaluateJavascript(
            "window.dispatchEvent(new CustomEvent('ihomy-appearance',{detail:$preference}))", null,
        )
    }

    DisposableEffect(url) {
        onDispose {
            touchReader.cancel()
            prepare?.cancel()
            fileChooserCallback?.onReceiveValue(null)
            fileChooserCallback = null
            navigation++
            if (webView != null || initialized) {
                CookieManager.getInstance().setCookie(origin, "ihomy_at=; Max-Age=0; Path=/", null)
            }
        }
    }
}

/**
 * 仅本机隔离调试包。持续绘制的 Canvas 可能让 UIAutomator 始终等不到空闲。
 * 仅记录受控测试路由、配色与单调时间，不记录查询参数、页面文字或会话。
 */
private fun confirmHostedLayout(
    view: WebView,
    origin: String,
    expectedMode: String,
    retries: Int = 180,
    previousMode: String? = null,
) {
    view.postDelayed({
        if (!view.isAttachedToWindow) return@postDelayed
        if (!view.isShown) {
            if (retries > 0) confirmHostedLayout(view, origin, expectedMode, retries - 1)
            return@postDelayed
        }
        val current = view.url ?: return@postDelayed
        if (!current.startsWith("$origin/")) return@postDelayed
        val route = Uri.parse(current).path ?: return@postDelayed
        if (route == "/bit-pouch/tools/json" || route == "/bit-pouch/tools/markup") {
            if (retries > 0) confirmHostedLayout(view, origin, expectedMode, retries - 1)
            return@postDelayed
        }
        if (route !in setOf("/tools/light-lab", "/tools/gba", "/tools/flash", "/bit-pouch/tools/format", "/wallpaper", "/kada", "/games") &&
            !Regex("/games/[a-z0-9/-]+").matches(route)
        ) return@postDelayed
        val boardCheck = if (route == "/games/2048" || route == "/games/huarong") {
            val probe = view.context.assets.open("board-ready.js").bufferedReader().use { it.readText() }
            "if (!(\n$probe\n)()) return null;"
        } else ""
        view.evaluateJavascript(
            """(() => {
                if (location.origin !== '$origin' || location.pathname !== '$route') return null;
                const root = document.getElementById('app');
                const busy = document.querySelectorAll('.el-loading-mask, [aria-busy="true"]');
                if (!root || document.readyState !== 'complete' || [...busy].some(el => el.offsetHeight)) return null;
                if (root.querySelector('.route-unavailable, :scope > button:only-child')) return null;
                if (!root.innerText.trim() && !root.querySelector('canvas, video, iframe')) return null;
                if (location.pathname === '/kada') {
                    const page = root.querySelector('.kada');
                    const toggle = page?.querySelector('.kicon-btn[aria-pressed]');
                    const wanted = '${if (expectedMode == "dawn") "light" else "dark"}';
                    if (!toggle?.offsetWidth || !page.querySelector('.khero-title')?.offsetWidth ||
                        !page.querySelector('.khero a.kbtn-primary[download]')?.offsetWidth ||
                        page.querySelectorAll('.kstat').length !== 4) return null;
                    if (page.dataset.crt !== wanted) {
                        if (page.dataset.qaShade !== wanted) {
                            page.dataset.qaShade = wanted;
                            toggle.click();
                        }
                        return null;
                    }
                    if (toggle.getAttribute('aria-pressed') !== String(wanted === 'light')) return null;
                }
                if (location.pathname === '/games') {
                  const reachable = el => {
                    if (!el || el.disabled) return false;
                    const r = el.getBoundingClientRect();
                    const hit = document.elementFromPoint(r.left + r.width / 2, r.top + r.height / 2);
                    return r.width > 0 && r.height > 0 && hit && el.contains(hit);
                  };
                  const cards = root.querySelectorAll('.game-cat-grid button.game-cat-card');
                  if (!reachable(root.querySelector('.room-toolbar-btn')) || cards.length < 2 ||
                      !reachable(cards[0]) || !cards[0].querySelector('.game-cat-name')?.innerText.trim() ||
                      !cards[1].querySelector('.game-cat-meta')?.innerText.trim()) return null;
                }
                $boardCheck
                if (location.pathname === '/games/eight-ball' && !(() => {
                  const canvas = document.querySelector('.pool-table canvas.pool-surface');
                  return canvas?.width >= 120 && canvas.height >= 120 && canvas.offsetWidth >= 120 && canvas.offsetHeight >= 120 &&
                    document.querySelector('.pool-table canvas.pool-cloth')?.width >= 120;
                })()) return null;
                if (location.pathname === '/games/chinese-checkers' && !(() => {
                  const board = document.querySelector('.cc-board');
                  return board?.offsetWidth >= 120 && board.offsetHeight >= 120 && board.querySelector('svg.cc-drawing') &&
                    board.querySelectorAll('button.cc-cell').length === 121 && board.querySelector('.cc-cell')?.offsetWidth > 0;
                })()) return null;
                if (location.pathname === '/games/gomoku' && !(() => {
                  const board = document.querySelector('.gm-board');
                  return board?.offsetWidth >= 120 && board.offsetHeight >= 120 &&
                    board.querySelectorAll('button.gm-point').length === 225 && board.querySelector('.gm-point')?.offsetWidth > 0;
                })()) return null;
                if (location.pathname === '/games/mahjong' && !(() => {
                  const cover = document.querySelector('.mj-shell .cover');
                  const start = cover?.querySelector('button.start-btn');
                  return start?.offsetWidth > 0 && !start.disabled &&
                    cover.querySelector('button.rules-option[aria-checked="true"]')?.offsetWidth > 0;
                })()) return null;
                if (innerHeight < 120 || innerWidth < 200) return null;
                const meter = document.createElement('div');
                meter.style.cssText = 'position:fixed;inset:0 auto auto 0;width:1px;visibility:hidden;pointer-events:none';
                document.body.appendChild(meter);
                try {
                    for (const height of ['100vh','100dvh']) {
                        if (!CSS.supports('height', height)) continue;
                        meter.style.height = height;
                        if (meter.offsetHeight < innerHeight * 0.9) return null;
                    }
                } finally {
                    meter.remove();
                }
                const stage = root.querySelector('.mobile-sub-content.is-game-stage');
                if (stage && (!stage.firstElementChild || stage.clientHeight < innerHeight * 0.9)) return null;
                const table = {
                  '/games/guandan': ['gu-shell', '掼蛋', 'Guandan'],
                  '/games/baohuang': ['bh-shell', '保皇', 'Bao Huang'],
                  '/games/gouji': ['gj-shell', '够级', 'Gou Ji']
                }[location.pathname];
                if (table) {
                  const title = document.querySelector('.gs-head .gs-title');
                  const start = document.querySelector('.' + table[0] + ' .fight-overlay-actions button.el-button--primary');
                  if (!title?.offsetWidth || !table.slice(1).includes(title.textContent.trim()) ||
                      !start?.offsetWidth || start.disabled) return null;
                }
                if (location.pathname === '/wallpaper' && !(() => {
                    const clock = document.querySelector('.wp-ambient .wp-time');
                    const photo = document.querySelector('.wpw-photos .wp-viewport img');
                    const widgets = [...document.querySelectorAll('.wpw-photos, .wpw-task, .wpw-anni')];
                    if (!clock || !/^[0-9]{2}:[0-9]{2}$/.test(clock.textContent.trim()) ||
                        !photo?.complete || !photo.naturalWidth || !photo.offsetWidth || widgets.length !== 3 ||
                        !document.querySelector('.wpw-task .wpw-row')?.offsetWidth ||
                        !document.querySelector('.wpw-anni .wpw-row')?.offsetWidth) return false;
                    const range = document.createRange();
                    range.selectNodeContents(clock);
                    const time = range.getBoundingClientRect();
                    const cards = widgets.map(w => w.getBoundingClientRect());
                    return time.width > 40 && time.height > 20 && cards.every((b, i) =>
                        b.width > 40 && b.height > 32 && b.left >= -1 && b.right <= innerWidth + 1 &&
                        b.top >= -1 && b.bottom <= innerHeight + 1 &&
                        [time, ...cards.slice(0, i)].every(a => a.left >= b.right || b.left >= a.right ||
                            a.top >= b.bottom || b.top >= a.bottom));
                })()) return null;
                if (location.pathname === '/tools/light-lab') {
                    const canvas = root.querySelector('.light-lab-canvas canvas');
                    for (const selector of ['.hud-back', '.hud-seg button:last-child']) {
                        const control = root.querySelector('.light-lab .hud ' + selector);
                        const box = control?.getBoundingClientRect();
                        if (!box?.width || !control.contains(document.elementFromPoint(box.x + box.width/2, box.y + box.height/2))) return null;
                    }
                    if (!canvas || canvas.width < 120 || canvas.height < 120 || canvas.clientHeight < 120 ||
                        canvas.getContext('webgl2')?.isContextLost() !== false ||
                        !root.querySelector('.light-lab .hud-title')?.offsetWidth) return null;
                }
                if (location.pathname === '/games/mahjong3d') {
                  const cover = root.querySelector('.m3-shell .m3-cover');
                  const start = cover?.querySelector('button.m3-start');
                  if (root.querySelector('.m3-stage canvas') || !start || start.disabled ||
                      start.offsetWidth < 40 || start.offsetHeight < 20 ||
                      !cover.querySelector('.rules-option[aria-checked="true"]')?.offsetWidth) return null;
                }
                if (location.pathname === '/games/ludo' && !(() => {
                    const doc = document.querySelector('.runway-table')?.contentDocument;
                    if (doc?.location.pathname !== '/runway-52.html' || !(doc.getElementById('chart')?.offsetWidth > 100) ||
                        !doc.querySelector('#chart svg > *')) return false;
                    const roll = doc.getElementById('roll');
                    if (!roll?.offsetWidth || roll.disabled) return false;
                    const rect = roll.getBoundingClientRect();
                    return doc.elementFromPoint(rect.left + rect.width / 2, rect.top + rect.height / 2)?.closest('#roll') === roll;
                })()) return null;
                if (location.pathname === '/games/embed/space-cadet' && !(() => {
                    const doc = document.querySelector('.wg-frame')?.contentDocument;
                    if (document.querySelector('.wg-cover')) return false;
                    const canvas = doc?.getElementById('canvas');
                    if (!canvas?.hasAttribute('width') || !canvas.hasAttribute('height') || canvas.offsetWidth <= 40 ||
                        !doc.getElementById('status')?.hidden || doc.defaultView?.Module?.calledRun !== true) return false;
                    const sample = doc.createElement('canvas');
                    sample.width = 16;
                    sample.height = 12;
                    const ctx = sample.getContext('2d');
                    if (!ctx) return false;
                    ctx.drawImage(canvas, 0, 0, 16, 12);
                    const rgba = ctx.getImageData(0, 0, 16, 12).data;
                    let bright = 0, dark = 0;
                    for (let i = 0; i < rgba.length; i += 4) {
                        const value = Math.max(rgba[i], rgba[i + 1], rgba[i + 2]);
                        if (value >= 70) bright++;
                        if (value <= 45) dark++;
                    }
                    return bright >= 4 && dark >= 4;
                })()) return null;
                if (location.pathname === '/games/embed/bubble' && !(() => {
                    return document.querySelector('.bb-home .bb-main')?.offsetWidth > 40;
                })()) return null;
                if (location.pathname === '/games/petlink' && !(() => {
                    return document.querySelector('.pl-layout .start-btn')?.offsetWidth > 40;
                })()) return null;
                if (location.pathname === '/games/cards/spider' && !(() => {
                    return document.querySelectorAll('.sol-card:not(.sol-no-anim) .sol-tableau .sol-pile').length === 10;
                })()) return null;
                if (location.pathname === '/games/homestead') {
                    const scene = root.querySelector('.hs-wrap.atlas-ready .atlas .land > img');
                    if (!scene?.complete || !scene.naturalWidth || scene.offsetWidth < 40 || scene.offsetHeight < 40 ||
                        root.querySelector('.hs-state .el-skeleton')) return null;
                }
                if (location.pathname === '/games/play/73001') {
                    const canvas = root.querySelector('#gba-stage-inner canvas');
                    if (!window.EJS_emulator?.started || !canvas?.width || !canvas.height ||
                        canvas.offsetWidth < 40 || canvas.offsetHeight < 40) return null;
                }
                if (location.pathname === '/games/play/73002') {
                    const player = root.querySelector('.flash-stage-inner > *');
                    const bar = root.querySelector('.flash-name')?.getBoundingClientRect();
                    const back = document.querySelector('.mobile-game-chrome')?.getBoundingClientRect();
                    if (!player?.offsetWidth || player.readyState !== 2 ||
                        player.metadata?.width !== 128 || player.metadata?.height !== 72 ||
                        root.querySelector('.flash-status') || !bar?.width ||
                        (back?.width && bar.left < back.right && bar.top < back.bottom)) return null;
                }
                if (location.pathname === '/games/web/73004') {
                    const frame = root.querySelector('.wg-frame');
                    const inner = frame?.contentDocument;
                    if (!frame?.offsetWidth || frame.offsetHeight < 120 || inner?.location.pathname !== '/bit-pouch/tools/format') return 'frame';
                    const editor = inner.querySelector('#app textarea');
                    if (!editor?.offsetWidth || editor.offsetHeight < 40 || root.querySelector('.wg-cover')) return 'editor';
                }
                if (location.pathname === '/games/sudoku') {
                    const dialog = document.querySelector('.el-dialog.gs-setup');
                    const body = dialog?.querySelector('.el-dialog__body');
                    if (!body || body.offsetHeight < 60 || !dialog.querySelector('button.el-button--primary')?.offsetWidth) return null;
                    for (let el = dialog; el; el = el.parentElement) {
                        const style = getComputedStyle(el);
                        if (style.visibility !== 'visible' || Number(style.opacity) < 0.99) return null;
                    }
                }
                for (const body of document.querySelectorAll('.el-dialog__body')) {
                    if (body.offsetWidth && body.scrollHeight > 90 && body.clientHeight < 60) return null;
                }
                if (location.pathname === '/bit-pouch/tools/format' && !root.querySelector('textarea')) return null;
                return document.documentElement.classList.contains('dark') ? 'dusk' : 'dawn';
            })()""".trimIndent(),
        ) { result ->
            if (!view.isAttachedToWindow) return@evaluateJavascript
            val mode = if (view.url == current && view.isShown) result?.trim('"') else null
            // 首帧可能早于宿主配色同步。连续两次验证实际内容和本次目标模式后再报告。
            if (mode == expectedMode && mode == previousMode && mode in setOf("dawn", "dusk")) {
                val proof = when (route) {
                    "/games/guandan", "/games/baohuang", "/games/gouji" -> " card"
                    "/wallpaper" -> " clock"
                    "/kada" -> " product"
                    "/games" -> " categories"
                    "/games/eight-ball", "/games/chinese-checkers", "/games/gomoku", "/games/mahjong",
                    "/games/2048", "/games/huarong" -> " board"
                    "/games/mahjong3d" -> " rules"
                    "/games/embed/bubble" -> " menu"
                    "/games/web/73004" -> " frame"
                    "/games/play/73002" -> " movie"
                    else -> ""
                }
                android.util.Log.i("IhomyLayout", "${android.os.SystemClock.elapsedRealtime()} $mode $route visible$proof")
            } else if (retries > 0) {
                if (retries % 8 == 0) {
                    val reason = when (mode) {
                        "frame", "editor" -> mode
                        "dawn", "dusk" -> "theme"
                        else -> "viewport"
                    }
                    android.util.Log.i("IhomyLayout", "${android.os.SystemClock.elapsedRealtime()} waiting $reason")
                }
                confirmHostedLayout(view, origin, expectedMode, retries - 1, mode)
            }
        }
    }, 500)
}

private fun waitForWebPaint(
    view: WebView,
    active: () -> Boolean,
    retries: Int = 140,
    complete: (Boolean) -> Unit,
) {
    if (!active() || !view.isAttachedToWindow) return
    // 旧页面允许按首个可见元素判断绘制，但仍需通过本次主文档的会话检查。
    view.evaluateJavascript(
        """(() => {
            const app = document.getElementById('app');
            if (!app?.hasAttribute('data-v-app') && app?.querySelector(':scope > button:only-child')) return false;
            if (location.pathname === '/login' || location.pathname === '/reset-password') return false;
            return window.__ihomyBootPainted === true ||
                ($retries < 118 && !!app?.firstElementChild?.getClientRects().length) || null;
        })()""".trimIndent(),
    ) { state ->
        if (!active() || !view.isAttachedToWindow) return@evaluateJavascript
        if (state == "true") {
            complete(true)
        } else if (state != "false" && retries > 0) {
            view.postDelayed({ waitForWebPaint(view, active, retries - 1, complete) }, 300)
        } else {
            complete(false)
        }
    }
}

private suspend fun applySession(env: AppEnvironment): Boolean {
    val token = env.session.accessTokenSnapshot()
    if (token.isEmpty()) return true
    val origin = AppConfig.webOrigin
    val suffix = if (origin.startsWith("https://")) "Path=/; Secure" else "Path=/"
    // 让 Chromium 异步写入。首个请求仍需等到 Cookie 生效，不能让 UI 线程等磁盘。
    return suspendCancellableCoroutine { continuation ->
        try {
            CookieManager.getInstance().setCookie(origin, "ihomy_at=$token; HttpOnly; SameSite=Lax; $suffix") { ok ->
                if (continuation.isActive) continuation.resume(ok == true)
            }
        } catch (_: IllegalArgumentException) {
            if (continuation.isActive) continuation.resume(false)
        }
    }
}

private fun hostAppearance(env: AppEnvironment, locale: String): JSONObject = JSONObject()
    .put("theme", env.themeStore.theme.value)
    .put("mode", env.themeStore.mode.value)
    .put("autoMode", env.themeStore.autoMode.value)
    .put("locale", if (locale == "en") "en" else "zh-CN")

private suspend fun respondToHost(
    env: AppEnvironment,
    generation: Long,
    request: JSONObject,
    locale: String,
): JSONObject {
    val reply = JSONObject().put("id", request.optLong("id"))
    val session = env.session
    if (session.sessionGeneration != generation || !session.isLoggedIn) return reply
    val sent = request.optString("sentToken")
    val token = when (request.optString("action")) {
        "open" -> session.validAccessToken()
        "refresh" -> session.refreshAfterUnauthorized(sent)
        "logout" -> {
            if (sent.isNotEmpty() && sent == session.accessTokenSnapshot()) session.logout()
            return reply
        }
        else -> null
    } ?: return reply
    val user = session.currentUserSnapshot() ?: return reply
    if (session.sessionGeneration != generation || !session.isLoggedIn) return reply
    if (!applySession(env) || session.sessionGeneration != generation || !session.isLoggedIn) return reply
    return reply.put("accessToken", token)
        .put("user", JSONObject(ApiEnvelopeParser.json.encodeToString<AuthUser>(user)))
        .put("appearance", hostAppearance(env, locale))
}
