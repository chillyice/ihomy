package top.ihomy.app.nativeclient.features.chat

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.json.JSONObject
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.auth.SessionState
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.theme.Palette
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// ---------- 本机偏好键(与 Web localStorage 同名,值存在 SharedPreferences chat_prefs) ----------

internal const val CHAT_PREFS_NAME = "chat_prefs"
internal const val CHAT_PREF_FLOAT_POS = "ihomy:chat:float:v1"
internal const val CHAT_PREF_PANEL = "ihomy:chat:panel:v1"
internal const val CHAT_PREF_SHEET = "ihomy:chat:sheet:v1"
internal const val CHAT_PREF_FLOAT_ENABLED = "ihomy:float:chat"
internal const val CHAT_PREF_RAIL_OPEN = "ihomy:chat:rail:v1"
internal const val CHAT_PREF_RAIL_W = "ihomy:chat:rail:w:v1"
internal const val CHAT_PREF_FONT_SIZE = "font_size"
internal const val CHAT_PREF_FONT_COLOR = "font_color"

private const val FLOAT_VOICE_OWNER = "float"
private const val BALL_SIZE = 48f
private const val PANEL_W = 360f
private const val PANEL_H = 520f
private const val PANEL_MIN_W = 200f
private const val PANEL_MIN_H = 160f
private const val SHEET_MIN_H = 240f
private const val SHEET_TOP_GAP = 8f
private const val DOCK_ZONE = 72f

/** 当前聊天控制器(悬浮/全局宿主注入);页面单独使用时为 null,由页面自己创建控制器 */
val LocalChatController = compositionLocalOf<ChatController?> { null }
internal val LocalGameChatSlot = compositionLocalOf<MutableState<GameChatSlot?>?> { null }

/**
 * 当前挂载中的全局聊天控制器。宿主与 /chat 页既可被内容槽包在同一个组合里
 * (CompositionLocalProvider 生效),也可作为兄弟覆盖层挂载(由这里兜底复用)。
 */
internal object ChatHostController {
    var current by mutableStateOf<ChatController?>(null)
}

/**
 * 跨功能分享到聊天的桥:
 * 全局宿主挂载时把卡片直接投递到控制器;宿主尚未就绪时先暂存,attach 时补投。
 * 对应 Web chatStore.shareCard / consumeShareCard。
 */
internal object ChatShareBridge {
    private var attached: ChatController? = null
    private var pending: ChatShareCard? = null

    @Synchronized
    fun attach(controller: ChatController) {
        attached = controller
        val card = pending
        if (card != null) {
            pending = null
            controller.share(card)
        }
    }

    @Synchronized
    fun detach(controller: ChatController) {
        if (attached === controller) attached = null
    }

    @Synchronized
    fun share(card: ChatShareCard) {
        val target = attached
        if (target != null) target.share(card) else pending = card
    }
}

/** 公开分享入口:其他功能构造 ChatShareCard 后调用即可(GlobalHost 会展开浮窗并预填草稿卡片) */
fun shareToChat(card: ChatShareCard) {
    ChatShareBridge.share(card)
}

fun shareToChat(msgType: String, content: String, payload: JsonObject) {
    ChatShareBridge.share(ChatShareCard(msgType, content, payload))
}

/** 站内对象分享入口(相册/视频/图书/日记/愿望):对象构造符合卡片校验时返回 true */
fun shareChatObject(item: ChatPickItem): Boolean {
    val payload = buildChatCardPayload(item) ?: return false
    ChatShareBridge.share(ChatShareCard(CHAT_MSG_CARD, item.title, payload))
    return true
}

/**
 * 聊天页/浮窗共享的可见性与浮窗开关状态:
 * - chatPageVisible: /chat 页当前是否在看会话(由 ChatScreen 维护,手机进整页聊天室时隐藏浮球)
 * - floatPanelOpen: 浮窗展开且停在家庭聊天页(与 Web chatStore.floatOpen 对齐)
 * - floatEnabled: 本机「聊天浮窗」开关(默认开;拖到底部删除条或聊天室开关修改)
 */
internal object ChatNavState {
    /** /chat 路由在手机/平板上是否处于前台(手机在 /chat 整页时隐藏浮球,对照 Web route.path === '/chat') */
    var chatRouteVisible by mutableStateOf(false)
    /** /chat 页当前是否真正在看会话内容(用于已读/未读判定,不含手机对象列页) */
    var chatPageVisible by mutableStateOf(false)
    var floatPanelOpen by mutableStateOf(false)
    var floatEnabled by mutableStateOf(true)
    // 供手机滚动列表的末行操作避让浮标，关闭浮标或没有聊天会话时沿用页面原来的留白。
    val actionInset get() = if (floatEnabled && ChatHostController.current != null) BALL_SIZE.dp else 0.dp
    private var loaded = false

    fun loadFloat(context: Context) {
        if (loaded) return
        val prefs = context.getSharedPreferences(CHAT_PREFS_NAME, Context.MODE_PRIVATE)
        floatEnabled = if (prefs.contains(CHAT_PREF_FLOAT_ENABLED)) {
            prefs.getBoolean(CHAT_PREF_FLOAT_ENABLED, true)
        } else {
            true
        }
        loaded = true
    }

    fun setFloatEnabled(context: Context, enabled: Boolean) {
        floatEnabled = enabled
        loaded = true
        context.getSharedPreferences(CHAT_PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(CHAT_PREF_FLOAT_ENABLED, enabled)
            .apply()
    }

    fun applyPaneVisible(controller: ChatController) {
        controller.setPaneVisible(chatPageVisible || floatPanelOpen)
    }
}

private fun readChatPrefBox(prefs: android.content.SharedPreferences, key: String): FloatArray? {
    val raw = prefs.getString(key, null) ?: return null
    return try {
        val obj = JSONObject(raw)
        if (!obj.has("x") || !obj.has("y")) return null
        val w = if (obj.has("w")) obj.optDouble("w").toFloat() else -1f
        val h = if (obj.has("h")) obj.optDouble("h").toFloat() else -1f
        floatArrayOf(obj.optDouble("x").toFloat(), obj.optDouble("y").toFloat(), w, h)
    } catch (_: Exception) {
        null
    }
}

private fun writeChatPrefBox(
    prefs: android.content.SharedPreferences,
    key: String,
    x: Float,
    y: Float,
    w: Float,
    h: Float,
) {
    try {
        val json = JSONObject()
            .put("x", x.roundToInt())
            .put("y", y.roundToInt())
            .put("w", w.roundToInt())
            .put("h", h.roundToInt())
            .toString()
        prefs.edit().putString(key, json).apply()
    } catch (_: Exception) {
    }
}

/**
 * 全局聊天宿主(对照 Web ChatFloat.vue + 外壳里的全局挂载):
 * - 持有全局 ChatController(WS 连接/未读/通话/助手),通过 LocalChatController 给 /chat 页复用
 * - 悬浮球(48dp,未读角标,可拖拽 + 底部删除条,长按对助手语音说话)、新消息横幅
 * - 展开态:平板/桌面可拖拽缩放面板(位置尺寸记忆),手机半屏抽屉(顶部把手改高度)
 * - 挂载通话覆盖层;沉浸页只显示浮球,分享注入不自动展开
 *
 * 接入 MainShell(推荐用内容槽包住主壳,浮窗与通话覆盖层才会盖住全部界面):
 * ```
 * ChatGlobalHost(onOpenWeb = openWeb, modifier = Modifier.fillMaxSize()) { MainShell 内容 }
 * ```
 * 也可作为根 Box 最后的兄弟覆盖层挂载(此时 ChatScreen 通过 ChatHostController 兜底复用控制器)。
 * 独立产品页传 `standalone = true`,游戏/GBA 页传 `immersive = true` 及当前路由
 * `routePath` / `routeName`(仅用于长按助手语音的 pageContext);不传入时路由默认 /chat。
 */
@Composable
fun ChatGlobalHost(
    onOpenWeb: (String, String) -> Unit,
    modifier: Modifier = Modifier,
    standalone: Boolean = false,
    immersive: Boolean = false,
    routePath: String = "/chat",
    routeName: String = "Chat",
    callMediaEngine: ChatCallMediaEngine = UnsupportedChatCallMediaEngine,
    content: @Composable () -> Unit = {},
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    val context = LocalContext.current
    val isTablet = device.isTablet

    val sessionState by env.session.state.collectAsState()
    val authUser = when (val s = sessionState) {
        is SessionState.Authenticated -> s.user
        else -> null
    }
    val loggedIn = authUser != null
    val toast: (String) -> Unit = remember(context) {
        { message -> Toast.makeText(context.applicationContext, message, Toast.LENGTH_SHORT).show() }
    }
    // 未显式注入引擎时用原生 WebRTC 引擎(与 Web useWebRTC/call.js 同协议)
    val appContext = context.applicationContext
    val defaultEngine = remember(appContext) { NativeChatRtcMediaEngine(appContext) }
    val resolvedEngine: ChatCallMediaEngine = if (callMediaEngine === UnsupportedChatCallMediaEngine) {
        defaultEngine
    } else {
        callMediaEngine
    }
    DisposableEffect(resolvedEngine) {
        onDispose {
            if (resolvedEngine === defaultEngine) defaultEngine.dispose()
        }
    }
    val controller = remember(env, authUser?.id, authUser?.familyId, loggedIn, resolvedEngine) {
        if (loggedIn) ChatController(env, toast, resolvedEngine) else null
    }

    val prefs = remember(context) {
        context.getSharedPreferences(CHAT_PREFS_NAME, Context.MODE_PRIVATE)
    }
    LaunchedEffect(Unit) { ChatNavState.loadFloat(context) }

    DisposableEffect(controller) {
        ChatHostController.current = controller
        if (controller != null) {
            ChatNavState.applyPaneVisible(controller)
            controller.start(homeVisible = false)
        }
        onDispose {
            ChatNavState.floatPanelOpen = false
            if (ChatHostController.current === controller) ChatHostController.current = null
            controller?.dispose()
        }
    }

    var expanded by remember(controller) { mutableStateOf(false) }
    var notifyMsg by remember(controller) { mutableStateOf<ChatIncoming?>(null) }
    var holdActive by remember(controller) { mutableStateOf(false) }
    val show = controller != null && !standalone && ChatNavState.floatEnabled &&
        !(ChatNavState.chatRouteVisible && !isTablet)

    LaunchedEffect(show) {
        if (!show) {
            holdActive = false
            expanded = false
            ChatNavState.floatPanelOpen = false
            notifyMsg = null
            controller?.let {
                ChatNavState.applyPaneVisible(it)
                it.discardAssistantVoice(FLOAT_VOICE_OWNER)
            }
        }
    }

    LaunchedEffect(show, expanded, controller) {
        val c = controller
        ChatNavState.floatPanelOpen = show && expanded
        if (c != null) ChatNavState.applyPaneVisible(c)
    }

    fun expandFloat() {
        val c = controller ?: return
        expanded = true
        ChatNavState.floatPanelOpen = true
        ChatNavState.applyPaneVisible(c)
        c.loadHome(force = true, markRead = !c.assistantActive)
        notifyMsg = null
    }

    fun collapseFloat() {
        holdActive = false
        controller?.discardAssistantVoice(FLOAT_VOICE_OWNER)
        expanded = false
        ChatNavState.floatPanelOpen = false
        controller?.let { ChatNavState.applyPaneVisible(it) }
    }

    // 分享注入自动展开预填;沉浸页(游戏/GBA)只显示收起球
    val pendingShare = controller?.shareCard
    LaunchedEffect(pendingShare, show, immersive) {
        if (pendingShare != null && show && !immersive) expandFloat()
    }

    // 新消息横幅:浮窗收起/不在看聊天时才出现,6 秒后自动收起
    val incoming = controller?.lastIncoming
    LaunchedEffect(incoming) {
        val inc = incoming ?: return@LaunchedEffect
        val c = controller ?: return@LaunchedEffect
        if (!show) return@LaunchedEffect
        if (inc.message.senderId == c.myId) return@LaunchedEffect
        val viewing = !c.assistantActive &&
            (ChatNavState.chatPageVisible || (expanded && show))
        if (viewing) return@LaunchedEffect
        notifyMsg = inc
    }
    LaunchedEffect(notifyMsg) {
        val current = notifyMsg ?: return@LaunchedEffect
        delay(6000L)
        if (notifyMsg === current) notifyMsg = null
    }

    // 同一个原生按钮跟随游戏标题栏；用户主动拖开后，本局不再吸附。
    val gameSlot = remember(controller, routePath, show) { mutableStateOf<GameChatSlot?>(null) }
    var detached by remember(gameSlot) { mutableStateOf(false) }
    val docked = show && immersive && !detached && isGameChatPath(routePath)
    var hostOrigin by remember { mutableStateOf(Offset.Zero) }
    CompositionLocalProvider(
        LocalChatController provides controller,
        LocalGameChatSlot provides if (docked) gameSlot else null,
    ) {
    BoxWithConstraints(modifier = modifier.fillMaxSize().onGloballyPositioned {
        hostOrigin = it.positionInWindow()
    }) {
        content()
        val maxW = maxWidth.value
        val maxH = maxHeight.value
        val densityScale = LocalDensity.current.density

        val topInset = WindowInsets.statusBars.getTop(LocalDensity.current) / densityScale
        val bottomInset = WindowInsets.navigationBars.getBottom(LocalDensity.current) / densityScale
        val savedBall = remember(maxW, maxH, isTablet) { readChatPrefBox(prefs, CHAT_PREF_FLOAT_POS) }
        val defaultBallX = max(16f, if (isTablet) maxW - 84f else maxW - (BALL_SIZE + 16f))
        val defaultBallY = max(80f, maxH - bottomInset - if (isTablet) 200f else BALL_SIZE + 68f)
        var ballX by remember(maxW, isTablet) { mutableStateOf(savedBall?.get(0) ?: defaultBallX) }
        var ballY by remember(maxH, bottomInset, isTablet) { mutableStateOf(savedBall?.get(1) ?: defaultBallY) }

        val savedPanel = remember { readChatPrefBox(prefs, CHAT_PREF_PANEL) }
        var panelX by remember {
            mutableStateOf(savedPanel?.get(0) ?: max(16f, maxW - PANEL_W - 24f))
        }
        var panelY by remember {
            mutableStateOf(savedPanel?.get(1) ?: 84f)
        }
        var panelW by remember {
            mutableStateOf((savedPanel?.get(2)?.takeIf { it > 0f } ?: PANEL_W).coerceAtLeast(PANEL_MIN_W))
        }
        var panelH by remember {
            mutableStateOf((savedPanel?.get(3)?.takeIf { it > 0f } ?: PANEL_H).coerceAtLeast(PANEL_MIN_H))
        }

        var sheetH by remember {
            val saved = if (prefs.contains(CHAT_PREF_SHEET)) prefs.getFloat(CHAT_PREF_SHEET, 0f) else 0f
            mutableStateOf(if (saved >= 200f) saved else 0f)
        }

        var dockActive by remember { mutableStateOf(false) }
        var dockOver by remember { mutableStateOf(false) }

        val recorder = remember { ChatVoiceRecorder(context) }
        val startVoice: (ChatController) -> Unit = { c ->
            val pageContext = buildJsonObject {
                put("path", routePath.take(200))
                put("name", routeName.take(80))
            }
            c.startAssistantVoice(
                recorder = recorder,
                owner = FLOAT_VOICE_OWNER,
                autoSend = true,
                pageContext = pageContext,
            )
        }
        val micPermission = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission(),
        ) { granted ->
            val c = controller
            if (granted) {
                if (holdActive && c != null) startVoice(c)
            } else if (holdActive) {
                holdActive = false
                toast("无法使用麦克风，请检查话筒权限或继续打字。")
            }
        }

        fun holdStart() {
            val c = controller ?: return
            holdActive = true
            c.openAssistant()
            expanded = true
            ChatNavState.floatPanelOpen = true
            ChatNavState.applyPaneVisible(c)
            notifyMsg = null
            if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                startVoice(c)
            } else {
                micPermission.launch(Manifest.permission.RECORD_AUDIO)
            }
        }

        fun holdEnd() {
            holdActive = false
            controller?.finishAssistantVoice(FLOAT_VOICE_OWNER)
        }

        fun holdCancel() {
            holdActive = false
            controller?.discardAssistantVoice(FLOAT_VOICE_OWNER)
        }

        fun removeFloat() {
            ChatNavState.setFloatEnabled(context, false)
            expanded = false
            holdActive = false
            ChatNavState.floatPanelOpen = false
            controller?.let {
                ChatNavState.applyPaneVisible(it)
                it.discardAssistantVoice(FLOAT_VOICE_OWNER)
            }
            notifyMsg = null
            dockActive = false
            dockOver = false
            prefs.edit().remove(CHAT_PREF_FLOAT_POS).apply()
            ballX = defaultBallX
            ballY = defaultBallY
            toast("聊天浮窗已隐藏，可在聊天室重新开启")
        }

        // ---------- 通话覆盖层:始终跟随全局控制器 ----------
        if (controller != null) {
            ChatCallOverlay(
                controller = controller,
                palette = palette,
                modifier = Modifier.fillMaxSize(),
            )
        }

        if (show) {
            val interactiveBall = !expanded || holdActive
            val ballShape = if (palette.isWarm) RoundedCornerShape(13.dp) else CircleShape
            val ballBg = if (palette.isWarm) {
                val cloth = if (palette.isDark) Color(0xFF33392E) else Color(0xFF514D37)
                lerp(palette.green, cloth, if (palette.isDark) 0.48f else 0.25f)
            } else {
                palette.brand.copy(alpha = 0.92f)
            }
            val ballInk = if (palette.isWarm) Color(0xFFFFF6E5) else palette.brandText
            val dock = if (docked) gameSlot.value else null
            val side = dock?.let { it.side / densityScale } ?: BALL_SIZE
            val curBallX = dock?.let { (it.x - hostOrigin.x) / densityScale }
                ?: ballX.coerceIn(0f, max(0f, maxW - BALL_SIZE))
            // 初始位置与旋转后的历史位置都避开系统导航手势和应用底栏，拖动中仍允许进入移除区。
            val maxBallY = if (dockActive) maxH - BALL_SIZE else
                maxH - BALL_SIZE - bottomInset - if (!isTablet && !immersive) 60f else 0f
            val curBallY = dock?.let { (it.y - hostOrigin.y) / densityScale }
                ?: ballY.coerceIn(topInset, max(topInset, maxBallY))
            val unread = controller?.totalUnread ?: 0L
            val badge = if (unread > 99) "99+" else if (unread > 0) unread.toString() else ""
            val assistantEligible = controller?.assistantEligible == true
            val ballDescription = when {
                badge.isNotEmpty() -> "聊天室，$badge 条未读"
                assistantEligible -> "点按打开聊天，长按对助手说话，松手即发送"
                else -> "聊天室"
            }

            if (dock != GameChatSlot.Hidden && (dock == null || interactiveBall)) Box(
                modifier = Modifier
                    .offset(x = curBallX.dp, y = curBallY.dp)
                    .size(side.dp)
                    .alpha(if (expanded && holdActive) 0f else 1f),
            ) {
                val pointerModifier = if (interactiveBall) {
                    Modifier.pointerInput(controller, assistantEligible, routePath, routeName, maxW, maxH) {
                        coroutineScope {
                            val gestureScope = this
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                var dragging = false
                                var holdFired = false
                                var finished = false
                                val origin = down.position
                                var lastPos = down.position
                                val holdJob: Job? = if (assistantEligible) {
                                    gestureScope.launch {
                                        delay(450L)
                                        if (!dragging) {
                                            holdFired = true
                                            holdStart()
                                        }
                                    }
                                } else null
                                try {
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                        if (!change.pressed) {
                                            finished = true
                                            when {
                                                dragging -> {
                                                    dockActive = false
                                                    if (dockOver) {
                                                        dockOver = false
                                                        removeFloat()
                                                    } else {
                                                        dockOver = false
                                                        writeChatPrefBox(
                                                            prefs,
                                                            CHAT_PREF_FLOAT_POS,
                                                            ballX.coerceIn(0f, max(0f, maxW - BALL_SIZE)),
                                                            ballY.coerceIn(0f, max(0f, maxH - BALL_SIZE)),
                                                            BALL_SIZE,
                                                            BALL_SIZE,
                                                        )
                                                    }
                                                }
                                                holdFired -> {
                                                    holdFired = false
                                                    holdEnd()
                                                }
                                                else -> expandFloat()
                                            }
                                            break
                                        }
                                        val pos = change.position
                                        val delta = pos - lastPos
                                        lastPos = pos
                                        if (!dragging && (pos - origin).getDistance() > viewConfiguration.touchSlop) {
                                            if (holdFired) {
                                                holdFired = false
                                                holdCancel()
                                            } else {
                                                dragging = true
                                                holdJob?.cancel()
                                                if (docked) {
                                                    // 从手指按下的标题栏开始拖动，不能跳回上次保存的浮球位置。
                                                    gameSlot.value?.let {
                                                        ballX = (it.x + it.side / 2f - hostOrigin.x) / densityScale - BALL_SIZE / 2f
                                                        ballY = (it.y + it.side / 2f - hostOrigin.y) / densityScale - BALL_SIZE / 2f
                                                    }
                                                    detached = true
                                                }
                                                dockActive = true
                                                dockOver = false
                                            }
                                        }
                                        if (dragging) {
                                            change.consume()
                                            ballX = (ballX + delta.x / densityScale).coerceIn(0f, max(0f, maxW - BALL_SIZE))
                                            ballY = (ballY + delta.y / densityScale).coerceIn(0f, max(0f, maxH - BALL_SIZE))
                                            dockOver = ballY + BALL_SIZE > maxH - DOCK_ZONE
                                        }
                                    }
                                } finally {
                                    holdJob?.cancel()
                                    if (!finished) {
                                        if (dragging) {
                                            dockActive = false
                                            dockOver = false
                                        } else if (holdFired) {
                                            holdCancel()
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Modifier
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .shadow(
                            elevation = if (dock != null) 2.dp else if (isTablet) 10.dp else 8.dp,
                            shape = ballShape,
                            clip = false,
                            ambientColor = Color(0x552A241C),
                            spotColor = Color(0x552A241C),
                        )
                        .clip(ballShape)
                        .background(ballBg, ballShape)
                        .then(
                            if (palette.isWarm) {
                                Modifier.border(1.dp, Color(0xFF43412F).copy(alpha = 0.35f), ballShape)
                            } else {
                                Modifier
                            },
                        )
                        .then(pointerModifier)
                        .semantics {
                            contentDescription = ballDescription
                            onClick(label = "打开聊天") {
                                expandFloat()
                                true
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    ChatIconView(
                        icon = ChatIcon.ChatDot,
                        tint = ballInk,
                        size = 22.dp,
                    )
                }
                if (badge.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = if (dock == null) 4.dp else 2.dp, y = (-4).dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(palette.danger)
                            .height(18.dp)
                            .defaultMinSize(minWidth = 18.dp, minHeight = 18.dp)
                            .padding(horizontal = 5.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = badge,
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            lineHeight = 12.sp,
                            maxLines = 1,
                        )
                    }
                }
            }

            if (expanded) {
                if (isTablet) {
                    // ---------- 桌面/平板:可拖拽缩放面板 ----------
                    val pw = panelW.coerceIn(PANEL_MIN_W, max(PANEL_MIN_W, maxW))
                    val ph = panelH.coerceIn(PANEL_MIN_H, max(PANEL_MIN_H, maxH))
                    val px = panelX.coerceIn(0f, max(0f, maxW - pw))
                    val py = panelY.coerceIn(0f, max(0f, maxH - ph))
                    val panelShape = RoundedCornerShape(14.dp)
                    Column(
                        modifier = Modifier
                            .offset(x = px.dp, y = py.dp)
                            .width(pw.dp)
                            .height(ph.dp)
                            .shadow(
                                elevation = 18.dp,
                                shape = panelShape,
                                clip = false,
                                ambientColor = Color(0x553A2E22),
                                spotColor = Color(0x553A2E22),
                            )
                            .clip(panelShape)
                            .background(palette.card, panelShape)
                            .border(1.dp, palette.border, panelShape),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(42.dp)
                                .padding(start = 14.dp, end = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .pointerInput(maxW, maxH, pw, ph) {
                                        detectDragGestures(
                                            onDragStart = {
                                                dockActive = true
                                                dockOver = false
                                            },
                                            onDragEnd = {
                                                dockActive = false
                                                if (dockOver) {
                                                    dockOver = false
                                                    removeFloat()
                                                } else {
                                                    dockOver = false
                                                    writeChatPrefBox(
                                                        prefs,
                                                        CHAT_PREF_PANEL,
                                                        panelX.coerceIn(0f, max(0f, maxW - panelW)),
                                                        panelY.coerceIn(0f, max(0f, maxH - panelH)),
                                                        panelW,
                                                        panelH,
                                                    )
                                                }
                                            },
                                            onDragCancel = {
                                                dockActive = false
                                                dockOver = false
                                            },
                                        ) { change, dragAmount ->
                                            change.consume()
                                            panelX = (panelX + dragAmount.x / densityScale)
                                                .coerceIn(0f, max(0f, maxW - panelW))
                                            panelY = (panelY + dragAmount.y / densityScale)
                                                .coerceIn(0f, max(0f, maxH - panelH))
                                            dockOver = panelY + panelH > maxH - DOCK_ZONE
                                        }
                                    },
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                Text(
                                    text = "聊天室",
                                    color = palette.text,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            PanelCloseButton(palette = palette, onClick = { collapseFloat() })
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(palette.border),
                        )
                        ChatPanelBody(
                            controller = controller!!,
                            palette = palette,
                            isTablet = false,
                            toast = toast,
                            onOpenWeb = onOpenWeb,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 10.dp),
                            singlePane = false,
                        )
                        // 右下角缩放把手(Web 为四边四角 8 个热区;原生先提供右下角缩放)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(18.dp)
                                .pointerInput(maxW, maxH) {
                                    detectDragGestures(
                                        onDragEnd = {
                                            writeChatPrefBox(
                                                prefs,
                                                CHAT_PREF_PANEL,
                                                panelX.coerceIn(0f, max(0f, maxW - panelW)),
                                                panelY.coerceIn(0f, max(0f, maxH - panelH)),
                                                panelW,
                                                panelH,
                                            )
                                        },
                                        onDragCancel = {
                                            writeChatPrefBox(
                                                prefs,
                                                CHAT_PREF_PANEL,
                                                panelX.coerceIn(0f, max(0f, maxW - panelW)),
                                                panelY.coerceIn(0f, max(0f, maxH - panelH)),
                                                panelW,
                                                panelH,
                                            )
                                        },
                                    ) { change, dragAmount ->
                                        change.consume()
                                        panelW = (panelW + dragAmount.x / densityScale)
                                            .coerceIn(PANEL_MIN_W, max(PANEL_MIN_W, maxW - panelX))
                                        panelH = (panelH + dragAmount.y / densityScale)
                                            .coerceIn(PANEL_MIN_H, max(PANEL_MIN_H, maxH - panelY))
                                    }
                                }
                                .semantics { contentDescription = "拖动调整聊天窗口大小" },
                            contentAlignment = Alignment.CenterEnd,
                        ) {
                            Box(
                                modifier = Modifier
                                    .padding(end = 8.dp)
                                    .size(10.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(palette.border)
                                    .border(1.dp, palette.text2.copy(alpha = 0.45f), RoundedCornerShape(2.dp)),
                            )
                        }
                    }
                } else {
                    // ---------- 手机:底部半屏抽屉(顶部把手往上拖放大) ----------
                    val cap = max(PANEL_MIN_H + 60f, maxH - SHEET_TOP_GAP)
                    val minH = min(SHEET_MIN_H, cap)
                    val curSheetH = (if (sheetH >= 200f) sheetH else maxH * 0.52f).coerceIn(minH, cap)
                    val sheetShape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(curSheetH.dp)
                            .shadow(
                                elevation = 18.dp,
                                shape = sheetShape,
                                clip = false,
                                ambientColor = Color(0x552A241C),
                                spotColor = Color(0x552A241C),
                            )
                            .clip(sheetShape)
                            .background(palette.card, sheetShape)
                            .border(1.dp, palette.border, sheetShape)
                            .padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(22.dp)
                                .pointerInput(maxH, minH, cap) {
                                    var startH = 0f
                                    var accum = 0f
                                    detectVerticalDragGestures(
                                        onDragStart = {
                                            startH = sheetH.takeIf { it >= 200f } ?: (maxH * 0.52f)
                                            accum = 0f
                                        },
                                        onDragEnd = {
                                            if (sheetH >= 200f) {
                                                prefs.edit().putFloat(CHAT_PREF_SHEET, sheetH).apply()
                                            }
                                        },
                                        onDragCancel = {
                                            if (sheetH >= 200f) {
                                                prefs.edit().putFloat(CHAT_PREF_SHEET, sheetH).apply()
                                            }
                                        },
                                    ) { change, dragAmount ->
                                        change.consume()
                                        accum += dragAmount
                                        sheetH = (startH - accum / densityScale).coerceIn(minH, cap)
                                    }
                                }
                                .semantics { contentDescription = "往上拖放大聊天窗口" },
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(36.dp)
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(palette.border),
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "聊天室",
                                color = palette.text,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            PanelCloseButton(palette = palette, onClick = { collapseFloat() })
                        }
                        ChatPanelBody(
                            controller = controller!!,
                            palette = palette,
                            isTablet = false,
                            toast = toast,
                            onOpenWeb = onOpenWeb,
                            modifier = Modifier.fillMaxWidth().weight(1f),
                            singlePane = false,
                        )
                    }
                }
            }

            if (dockActive) {
                FloatDeleteDock(
                    over = dockOver,
                    palette = palette,
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        }

        if (show && notifyMsg != null) {
            val inc = notifyMsg!!
            val msg = inc.message
            val senderName = msg.senderDisplayName
            val preview = if (msg.type != CHAT_MSG_TEXT) {
                "收到一条新消息"
            } else {
                msg.content.orEmpty().take(60)
            }
            val toastModifier = if (isTablet) {
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 18.dp, top = 84.dp)
                    .widthIn(max = 360.dp)
            } else {
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(start = 12.dp, end = 12.dp, top = 12.dp)
                    .fillMaxWidth()
            }
            val toastShape = RoundedCornerShape(14.dp)
            Row(
                modifier = toastModifier
                    .shadow(
                        elevation = 12.dp,
                        shape = toastShape,
                        clip = false,
                        ambientColor = Color(0x553A2E22),
                        spotColor = Color(0x553A2E22),
                    )
                    .clip(toastShape)
                    .background(palette.card, toastShape)
                    .border(1.dp, palette.border, toastShape)
                    .epClickable {
                        val c = controller ?: return@epClickable
                        val key = inc.bucketKey
                        when {
                            key.startsWith(CHAT_DM_PREFIX) -> {
                                val peerId = key.removePrefix(CHAT_DM_PREFIX).toLongOrNull()
                                if (peerId != null && peerId > 0) c.openDm(peerId, msg.senderName)
                            }
                            key.startsWith(CHAT_ROOM_PREFIX) -> {
                                val roomId = key.removePrefix(CHAT_ROOM_PREFIX).toLongOrNull()
                                if (roomId != null && roomId > 0) c.openRoom(roomId, null)
                            }
                            else -> c.openHome()
                        }
                        notifyMsg = null
                        expandFloat()
                    }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(palette.brand.copy(alpha = 0.9f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = senderName.trim().take(1).ifBlank { "?" },
                        color = palette.brandText,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = senderName,
                        color = palette.text,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = preview,
                        color = palette.text2,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                Text(
                    text = "打开聊天",
                    color = palette.accent,
                    fontSize = 12.sp,
                    maxLines = 1,
                )
            }
        }
    }
    }
}

@Composable
private fun PanelCloseButton(palette: Palette, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(RoundedCornerShape(8.dp))
            .epClickable(onClick = onClick)
            .semantics { contentDescription = "收起聊天浮窗" },
        contentAlignment = Alignment.Center,
    ) {
        ChatIconView(ChatIcon.Close, palette.text2, size = 16.dp)
    }
}

@Composable
private fun FloatDeleteDock(over: Boolean, palette: Palette, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(104.dp)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color.Transparent,
                        palette.danger.copy(alpha = if (over) 0.36f else 0.18f),
                        palette.danger.copy(alpha = if (over) 0.56f else 0.32f),
                    ),
                ),
            ),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Box(
            modifier = Modifier
                .padding(bottom = 18.dp)
                .size(46.dp)
                .clip(CircleShape)
                .background(palette.danger.copy(alpha = if (over) 0.92f else 0.60f))
                .border(1.dp, Color.White.copy(alpha = 0.55f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            ChatIconView(ChatIcon.Trash, Color.White, size = 20.dp)
        }
    }
}
