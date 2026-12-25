package top.ihomy.app.nativeclient.features.chat

import android.content.Context
import android.content.res.Configuration
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.auth.SessionState
import top.ihomy.app.nativeclient.core.design.Avatar
import top.ihomy.app.nativeclient.core.design.EpBreadcrumb
import top.ihomy.app.nativeclient.core.design.EpGlyph
import top.ihomy.app.nativeclient.core.design.EpGlyphIcon
import top.ihomy.app.nativeclient.core.design.IhomySwitch
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalGoHome
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.PageHeader
import top.ihomy.app.nativeclient.core.design.PaintedPaper
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.design.paintedPaper
import top.ihomy.app.nativeclient.core.design.paperGround
import top.ihomy.app.nativeclient.core.theme.Palette
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** 暖居聊天内边距:对应 Web --chat-inset: clamp(8px, 1.4vw, 18px) */
internal fun warmChatInset(isTablet: Boolean): Dp = if (isTablet) 18.dp else 8.dp

/** 暖居 --mat-edge: color-mix(text-secondary 28%, card-2) */
internal fun chatMatEdge(palette: Palette): Color = lerp(palette.card2, palette.text2, 0.28f)

internal fun chatRailTextColor(active: Boolean, palette: Palette): Color =
    if (active && !palette.isWarm) palette.accent else palette.text

internal fun presenceColor(status: String, palette: Palette): Color = when (status) {
    CHAT_PRESENCE_ONLINE -> if (palette.isDark) Color(0xFF5FCA77) else Color(0xFF3F8F4F)
    CHAT_PRESENCE_BUSY -> if (palette.isDark) Color(0xFFFF7B6E) else Color(0xFFCF4B3F)
    CHAT_PRESENCE_AWAY -> if (palette.isDark) Color(0xFFF0C05A) else Color(0xFFD09A2A)
    else -> if (palette.isDark) Color(0xFF8D8A86) else Color(0xFF9A9088)
}

@Composable
fun ChatScreen(
    onBack: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
    initialPeerId: Long? = null,
    callMediaEngine: ChatCallMediaEngine = UnsupportedChatCallMediaEngine,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val isTablet = device.isTablet
    val goHome = LocalGoHome.current
    val portrait = configuration.orientation == Configuration.ORIENTATION_PORTRAIT
    // Web: 手机竖屏先展示整页会话列表,点选后再进入单会话;横屏保留对象列并排
    val singlePane = !isTablet && portrait

    val sessionState by env.session.state.collectAsState()
    val authUser = when (val s = sessionState) {
        is SessionState.Authenticated -> s.user
        is SessionState.MustChangePassword -> s.user
        else -> env.session.currentUserSnapshot()
    }
    val toast: (String) -> Unit = remember(context) {
        { message -> Toast.makeText(context.applicationContext, message, Toast.LENGTH_SHORT).show() }
    }

    // 全局宿主存在时复用其控制器(WS/未读/通话全局唯一);独立使用时本页自建并负责销毁
    val hosted = LocalChatController.current ?: ChatHostController.current
    val ownController = remember(env, authUser?.id, authUser?.familyId, hosted == null, callMediaEngine) {
        if (hosted == null) ChatController(env, toast, callMediaEngine) else null
    }
    val controller = hosted ?: ownController!!

    val initialHasPeer = initialPeerId != null && initialPeerId > 0
    var phoneInConversation by remember(controller) { mutableStateOf(initialHasPeer) }
    val showContacts = singlePane && !phoneInConversation
    val pageActive = !showContacts

    LaunchedEffect(Unit) { ChatNavState.loadFloat(context) }
    val floatEnabled = ChatNavState.floatEnabled

    // 页面生命周期:进入建连/拉历史,离开释放(仅独立控制器)或交还可见性(宿主控制器)
    DisposableEffect(controller, hosted) {
        if (hosted == null) {
            controller.setPaneVisible(pageActive)
            controller.start(
                homeVisible = pageActive &&
                    controller.activeKey == CHAT_BUCKET_HOME &&
                    !controller.assistantActive &&
                    !initialHasPeer,
            )
        } else {
            ChatNavState.chatRouteVisible = true
            ChatNavState.chatPageVisible = pageActive
            ChatNavState.applyPaneVisible(controller)
            if (pageActive && controller.activeKey == CHAT_BUCKET_HOME &&
                !controller.assistantActive && !initialHasPeer
            ) {
                controller.loadHome(markRead = true)
            }
        }
        onDispose {
            if (hosted == null) {
                controller.dispose()
            } else {
                ChatNavState.chatRouteVisible = false
                ChatNavState.chatPageVisible = false
                ChatNavState.applyPaneVisible(controller)
            }
        }
    }

    LaunchedEffect(controller, hosted, pageActive) {
        if (hosted == null) {
            controller.setPaneVisible(pageActive)
        } else {
            ChatNavState.chatRouteVisible = true
            ChatNavState.chatPageVisible = pageActive
            ChatNavState.applyPaneVisible(controller)
        }
    }

    LaunchedEffect(controller, initialPeerId) {
        val peer = initialPeerId
        if (peer != null && peer > 0) {
            if (singlePane) phoneInConversation = true
            controller.openDm(peer)
        }
    }

    val enterConversation: () -> Unit = {
        if (singlePane) phoneInConversation = true
    }
    val backToContacts: () -> Unit = {
        if (controller.assistantActive) controller.closeAssistant()
        phoneInConversation = false
    }
    val handleHeaderBack: () -> Unit = {
        if (singlePane && phoneInConversation) {
            backToContacts()
        } else {
            onBack()
        }
    }

    BackHandler(enabled = singlePane && phoneInConversation) {
        backToContacts()
    }

    val setFloatEnabled: (Boolean) -> Unit = { next ->
        ChatNavState.setFloatEnabled(context, next)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (isTablet) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 16.dp),
            ) {
                if (!palette.isWarm) {
                    EpBreadcrumb("聊天室", onHome = { (goHome ?: onBack)() })
                }
                ChatCard(
                    palette = palette,
                    modifier = Modifier.fillMaxWidth().weight(1f),
                ) {
                    if (palette.isWarm) {
                        WarmChatTitleBar(
                            isTablet = true,
                            floatEnabled = floatEnabled,
                            onFloatToggle = setFloatEnabled,
                        )
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .then(
                                if (!palette.isWarm) {
                                    Modifier.padding(horizontal = 18.dp, vertical = 16.dp)
                                } else {
                                    Modifier
                                },
                            ),
                    ) {
                        if (!palette.isWarm) {
                            ChatTitleRow(
                                palette = palette,
                                floatEnabled = floatEnabled,
                                onFloatToggle = setFloatEnabled,
                            )
                        }
                        ChatPanelBody(
                            controller = controller,
                            palette = palette,
                            isTablet = true,
                            toast = toast,
                            onOpenWeb = onOpenWeb,
                            modifier = Modifier.fillMaxWidth().weight(1f),
                            singlePane = false,
                        )
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .paperGround(palette),
            ) {
                PageHeader(
                    title = "聊天室",
                    onBack = handleHeaderBack,
                    actions = {
                        FloatToggleCompact(
                            palette = palette,
                            enabled = floatEnabled,
                            onChange = setFloatEnabled,
                            labelColor = palette.text2,
                        )
                    },
                )
                if (showContacts) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 12.dp),
                    ) {
                        ChatCard(
                            palette = palette,
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            Box(modifier = Modifier.fillMaxSize().padding(12.dp)) {
                                ChatRail(
                                    controller = controller,
                                    palette = palette,
                                    fill = true,
                                    narrow = false,
                                    onOpenAssistant = {
                                        controller.openAssistant()
                                        enterConversation()
                                    },
                                    onSelectHome = {
                                        controller.openHome()
                                        enterConversation()
                                    },
                                    onSelectMember = { member ->
                                        controller.openDm(member.id, member.name)
                                        enterConversation()
                                    },
                                    onSelectRoom = { family ->
                                        controller.openRoom(family.familyId, family.displayName)
                                        enterConversation()
                                    },
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 12.dp),
                    ) {
                        ChatCard(
                            palette = palette,
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            Box(modifier = Modifier.fillMaxSize().padding(12.dp)) {
                                ChatPanelBody(
                                    controller = controller,
                                    palette = palette,
                                    isTablet = false,
                                    toast = toast,
                                    onOpenWeb = onOpenWeb,
                                    modifier = Modifier.fillMaxSize(),
                                    singlePane = singlePane,
                                    onContacts = if (singlePane) backToContacts else null,
                                    onSelect = enterConversation,
                                )
                            }
                        }
                    }
                }
            }
        }

        // 独立使用(未被全局宿主包裹)时由页面挂载通话覆盖层;宿主模式下宿主已挂载
        if (hosted == null) {
            ChatCallOverlay(
                controller = controller,
                palette = palette,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/**
 * 聊天主体(对象列 + 会话头 + 消息区/助手 + 输入区):
 * /chat 页(平板、手机单栏/双栏)与全局浮窗共用,对应 Web ChatPanel.vue。
 */
@Composable
internal fun ChatPanelBody(
    controller: ChatController,
    palette: Palette,
    isTablet: Boolean,
    toast: (String) -> Unit,
    onOpenWeb: (String, String) -> Unit,
    modifier: Modifier = Modifier,
    singlePane: Boolean = false,
    onContacts: (() -> Unit)? = null,
    onSelect: () -> Unit = {},
) {
    val context = LocalContext.current
    val prefs = remember(context) {
        context.getSharedPreferences(CHAT_PREFS_NAME, Context.MODE_PRIVATE)
    }
    var fontSize by remember {
        mutableStateOf(normalizeChatFontSize(prefs.getInt(CHAT_PREF_FONT_SIZE, CHAT_FONT_DEFAULT)))
    }
    var fontColor by remember {
        mutableStateOf(normalizeChatColor(prefs.getString(CHAT_PREF_FONT_COLOR, "")))
    }
    fun applyFontSize(value: Int) {
        val next = normalizeChatFontSize(value)
        fontSize = next
        prefs.edit().putInt(CHAT_PREF_FONT_SIZE, next).apply()
    }
    fun applyFontColor(value: String) {
        val next = normalizeChatColor(value)
        fontColor = next
        prefs.edit().putString(CHAT_PREF_FONT_COLOR, next).apply()
    }
    fun resetChatFont() {
        fontSize = CHAT_FONT_DEFAULT
        fontColor = ""
        prefs.edit()
            .putInt(CHAT_PREF_FONT_SIZE, CHAT_FONT_DEFAULT)
            .putString(CHAT_PREF_FONT_COLOR, "")
            .apply()
    }

    var railOpen by remember {
        mutableStateOf(prefs.getString(CHAT_PREF_RAIL_OPEN, "1") != "0")
    }
    var railWidth by remember {
        val saved = try {
            prefs.getString(CHAT_PREF_RAIL_W, null)?.toFloatOrNull()
        } catch (_: Exception) {
            null
        }
        val initial = saved?.takeIf { it > 0f } ?: if (isTablet) 168f else 132f
        mutableStateOf(initial.coerceIn(RAIL_MIN, RAIL_MAX))
    }

    fun persistRailOpen(value: Boolean) {
        prefs.edit().putString(CHAT_PREF_RAIL_OPEN, if (value) "1" else "0").apply()
    }
    fun toggleRail() {
        val next = !railOpen
        railOpen = next
        persistRailOpen(next)
    }
    fun persistRailWidth() {
        prefs.edit().putString(CHAT_PREF_RAIL_W, railWidth.roundToInt().toString()).apply()
    }

    BoxWithConstraints(modifier = modifier) {
        val totalW = maxWidth.value
        val maxRail = max(RAIL_MIN, min(RAIL_MAX, totalW - 200f))
        val curRail = railWidth.coerceIn(RAIL_MIN, maxRail)
        val narrow = curRail < RAIL_NARROW
        val latestRail by rememberUpdatedState(curRail)
        val latestMaxRail by rememberUpdatedState(maxRail)

        Row(modifier = Modifier.fillMaxSize()) {
            if (!singlePane && railOpen) {
                ChatRail(
                    controller = controller,
                    palette = palette,
                    fill = false,
                    narrow = narrow,
                    onOpenAssistant = {
                        controller.openAssistant()
                        onSelect()
                    },
                    onSelectHome = {
                        controller.openHome()
                        onSelect()
                    },
                    onSelectMember = { member ->
                        controller.openDm(member.id, member.name)
                        onSelect()
                    },
                    onSelectRoom = { family ->
                        controller.openRoom(family.familyId, family.displayName)
                        onSelect()
                    },
                    modifier = Modifier.width(curRail.dp).fillMaxHeight(),
                )
                RailResizer(
                    palette = palette,
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(8.dp)
                        .pointerInput(totalW) {
                            var startW = 0f
                            var accum = 0f
                            detectHorizontalDragGestures(
                                onDragStart = {
                                    startW = latestRail
                                    accum = 0f
                                },
                                onHorizontalDrag = { change, dragAmount ->
                                    change.consume()
                                    accum += dragAmount
                                    railWidth = (startW + accum / density)
                                        .coerceIn(RAIL_MIN, latestMaxRail)
                                },
                                onDragEnd = { persistRailWidth() },
                                onDragCancel = { persistRailWidth() },
                            )
                        }
                        .semantics { contentDescription = "拖动调整对象列宽度" },
                )
            }
            Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                ChatPanelHeader(
                    controller = controller,
                    palette = palette,
                    isTablet = isTablet,
                    singlePane = singlePane,
                    railOpen = railOpen,
                    onToggleRail = { toggleRail() },
                    onContacts = onContacts,
                    onOpenHome = {
                        controller.openHome()
                        onSelect()
                    },
                )
                if (controller.assistantActive) {
                    ChatAssistantConversation(
                        controller = controller,
                        palette = palette,
                        isTablet = isTablet,
                        onOpenWeb = onOpenWeb,
                        toast = toast,
                        modifier = Modifier.fillMaxWidth().weight(1f),
                    )
                } else {
                    ChatMessages(
                        controller = controller,
                        palette = palette,
                        isTablet = isTablet,
                        fontSize = fontSize,
                        fontColor = fontColor,
                        onOpenWeb = onOpenWeb,
                        onExternalUrl = { url -> openChatExternalUrl(context, url) },
                        modifier = Modifier.fillMaxWidth().weight(1f),
                    )
                    key(controller.draftKey) {
                        ChatComposer(
                            controller = controller,
                            palette = palette,
                            isTablet = isTablet,
                            fontSize = fontSize,
                            fontColor = fontColor,
                            onFontSizeChange = ::applyFontSize,
                            onFontColorChange = ::applyFontColor,
                            onResetFont = ::resetChatFont,
                            toast = toast,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

private const val RAIL_MIN = 40f
private const val RAIL_MAX = 280f
private const val RAIL_NARROW = 104f

@Composable
private fun RailResizer(palette: Palette, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .width(4.dp)
                .height(34.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(palette.border),
        )
    }
}

@Composable
private fun ChatPanelHeader(
    controller: ChatController,
    palette: Palette,
    isTablet: Boolean,
    singlePane: Boolean,
    railOpen: Boolean,
    onToggleRail: () -> Unit,
    onContacts: (() -> Unit)?,
    onOpenHome: () -> Unit,
) {
    val connected = controller.connStatus == ChatConnectionStatus.OPEN
    val connecting = controller.connStatus == ChatConnectionStatus.CONNECTING
    val assistantActive = controller.assistantActive
    val assistantOk = controller.assistantAvailable
    val ok = if (assistantActive) assistantOk else connected
    val transition = rememberInfiniteTransition(label = "chatConn")
    val blink by transition.animateFloat(
        initialValue = 1f,
        targetValue = 0.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "chatConnBlink",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (palette.isWarm) {
                    Modifier.padding(horizontal = warmChatInset(isTablet), vertical = 8.dp)
                } else {
                    Modifier.padding(top = 2.dp, bottom = 8.dp)
                },
            )
            .drawBehind {
                val y = size.height - 0.5.dp.toPx()
                drawLine(
                    color = palette.border,
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1.dp.toPx(),
                )
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (singlePane) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .epClickable { onContacts?.invoke() }
                    .padding(horizontal = 4.dp, vertical = 2.dp)
                    .semantics { contentDescription = "会话列表" },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                EpGlyphIcon(EpGlyph.ArrowLeft, palette.text, size = 14.dp)
                Text(
                    text = "会话列表",
                    color = palette.text,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
        } else {
            val toggleLabel = if (railOpen) "收起对象列" else "展开对象列"
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .epClickable { onToggleRail() }
                    .padding(horizontal = 4.dp, vertical = 2.dp)
                    .semantics { contentDescription = toggleLabel },
                contentAlignment = Alignment.Center,
            ) {
                ChatIconView(
                    icon = if (railOpen) ChatIcon.Fold else ChatIcon.Expand,
                    tint = palette.text2,
                    size = 16.dp,
                )
            }
        }
        Text(
            text = if (assistantActive) "AI 助手" else controller.conversationTitle,
            color = palette.text,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (!singlePane && !assistantActive &&
            (controller.activePeerId != null || controller.activeRoomId != null)
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .epClickable { onOpenHome() }
                    .padding(horizontal = 4.dp, vertical = 2.dp),
            ) {
                Text(
                    text = "回家庭房",
                    color = palette.text2,
                    fontSize = 12.sp,
                    maxLines = 1,
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (singlePane) 4.dp else 5.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(
                        (if (ok) palette.green else palette.danger)
                            .copy(alpha = if (ok) 1f else blink),
                    ),
            )
            Text(
                text = when {
                    assistantActive -> if (assistantOk) "已就绪" else "暂不可用"
                    connected -> "已连接"
                    connecting -> "连接中..."
                    else -> "连接断开，正在重连"
                },
                color = if (ok) palette.text2 else palette.danger,
                fontSize = if (singlePane) 10.sp else 11.sp,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun ChatCard(
    palette: Palette,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    val elevation = if (palette.isWarm) 6.dp else 3.dp
    val shadowColor = when {
        palette.isWarm && palette.isDark -> Color(0x66000000)
        palette.isWarm -> Color(0x247A5A3C)
        else -> Color(0x143A2E22)
    }
    val bgModifier = if (palette.isWarm) {
        Modifier.paintedPaper(PaintedPaper.Card, palette)
    } else {
        Modifier.background(palette.card, shape)
    }
    Column(
        modifier = modifier
            .shadow(elevation, shape, ambientColor = shadowColor, spotColor = shadowColor)
            .clip(shape)
            .then(bgModifier)
            .border(1.dp, if (palette.isWarm) chatMatEdge(palette) else palette.border, shape),
        content = content,
    )
}

@Composable
private fun FloatToggleCompact(
    palette: Palette,
    enabled: Boolean,
    onChange: (Boolean) -> Unit,
    labelColor: Color,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = "聊天浮窗",
            color = labelColor,
            fontSize = 11.sp,
            maxLines = 1,
        )
        IhomySwitch(
            checked = enabled,
            onCheckedChange = onChange,
        )
    }
}

@Composable
private fun WarmChatTitleBar(
    isTablet: Boolean,
    floatEnabled: Boolean,
    onFloatToggle: (Boolean) -> Unit,
) {
    val palette = LocalPalette.current
    val cloth = if (palette.isDark) Color(0xFF373E31) else Color(0xFF505842)
    val ink = Color(0xFFFFF6E5)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .background(cloth)
            .drawBehind {
                val bar = 3.dp.toPx()
                drawRect(
                    color = Color(0x3D22261A),
                    topLeft = Offset(0f, size.height - bar),
                    size = Size(size.width, bar),
                )
            }
            .padding(horizontal = warmChatInset(isTablet), vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "聊天室",
            color = ink,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
        Text(
            text = "在线成员实时接收",
            color = ink.copy(alpha = 0.82f),
            fontSize = 12.sp,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        FloatToggleCompact(
            palette = palette,
            enabled = floatEnabled,
            onChange = onFloatToggle,
            labelColor = ink.copy(alpha = 0.82f),
        )
    }
}

@Composable
private fun ChatTitleRow(
    palette: Palette,
    floatEnabled: Boolean,
    onFloatToggle: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "聊天室",
            color = palette.text,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
        Text(
            text = "在线成员实时接收",
            color = palette.text2,
            fontSize = 12.sp,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        FloatToggleCompact(
            palette = palette,
            enabled = floatEnabled,
            onChange = onFloatToggle,
            labelColor = palette.text2,
        )
    }
}

@Composable
private fun ChatRail(
    controller: ChatController,
    palette: Palette,
    fill: Boolean,
    narrow: Boolean,
    onOpenAssistant: () -> Unit,
    onSelectHome: () -> Unit,
    onSelectMember: (ChatMember) -> Unit,
    onSelectRoom: (CircleFamilyDto) -> Unit,
    modifier: Modifier = Modifier,
) {
    val ownName = controller.ownFamilyName.ifBlank { "家庭" }
    val railModifier = modifier
        .then(
            if (palette.isWarm && !fill) {
                Modifier.background(palette.card2, RoundedCornerShape(bottomStart = 11.dp))
            } else {
                Modifier
            },
        )
        .then(
            if (!fill) {
                Modifier.drawBehind {
                    val x = size.width - 0.5.dp.toPx()
                    drawLine(
                        color = palette.border,
                        start = Offset(x, 0f),
                        end = Offset(x, size.height),
                        strokeWidth = 1.dp.toPx(),
                    )
                }
            } else {
                Modifier
            },
        )
        .padding(
            start = if (fill) 8.dp else 0.dp,
            end = if (fill) 8.dp else if (narrow) 1.dp else 8.dp,
            top = if (fill) 4.dp else if (palette.isWarm) 8.dp else 0.dp,
            bottom = if (fill) 8.dp else 0.dp,
        )
    Box(modifier = railModifier) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(bottom = if (fill) 12.dp else 4.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (controller.assistantEligible) {
                RailAssistantRow(
                    active = controller.assistantActive,
                    pending = controller.assistantPending.toLong(),
                    fill = fill,
                    narrow = narrow,
                    palette = palette,
                    onClick = onOpenAssistant,
                )
            }
            val ownMembers = controller.ownMembers.filter { it.id != controller.myId }
            if (controller.loadingContacts && ownMembers.isEmpty() && controller.circles.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxWidth().height(120.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    LoadingState()
                }
            } else {
                RailGroupLabel(text = ownName, fill = fill, narrow = narrow, palette = palette)
                RailFamilyRow(
                    name = ownName,
                    cover = controller.ownFamilyCover,
                    active = !controller.assistantActive &&
                        controller.activePeerId == null &&
                        controller.activeRoomId == null,
                    fill = fill,
                    narrow = narrow,
                    palette = palette,
                    unread = controller.homeUnread,
                    familyLike = true,
                    onClick = onSelectHome,
                )
                ownMembers.forEach { member ->
                    RailMemberRow(
                        member = member,
                        status = controller.presenceStatus(member),
                        active = !controller.assistantActive && controller.activePeerId == member.id,
                        unread = controller.unreadForDm(member.id),
                        fill = fill,
                        narrow = narrow,
                        palette = palette,
                        onClick = { onSelectMember(member) },
                    )
                }
                if (ownMembers.isEmpty()) {
                    RailEmpty(fill = fill, narrow = narrow, palette = palette)
                }
                controller.circles.forEach { circle ->
                    val circleTitle = circle.name?.takeIf { it.isNotBlank() } ?: "亲友圈"
                    RailGroupLabel(text = circleTitle, fill = fill, narrow = narrow, palette = palette)
                    circle.families.filter { !it.self }.forEach { family ->
                        val name = family.displayName
                        RailFamilyRow(
                            name = name,
                            cover = family.displayCover,
                            active = !controller.assistantActive &&
                                controller.activePeerId == null &&
                                controller.activeRoomId == family.familyId,
                            fill = fill,
                            narrow = narrow,
                            palette = palette,
                            unread = controller.unreadForRoom(family.familyId),
                            familyLike = false,
                            onClick = { onSelectRoom(family) },
                        )
                        val members = controller.circleMembers[family.familyId]
                        val loading = controller.circleLoading[family.familyId] == true
                        val visibleMembers = members.orEmpty().filter { it.id != controller.myId }
                        if (members != null) {
                            visibleMembers.forEach { member ->
                                RailMemberRow(
                                    member = member,
                                    status = controller.presenceStatus(member),
                                    active = !controller.assistantActive && controller.activePeerId == member.id,
                                    unread = controller.unreadForDm(member.id),
                                    fill = fill,
                                    narrow = narrow,
                                    palette = palette,
                                    onClick = { onSelectMember(member) },
                                )
                            }
                            if (visibleMembers.isEmpty() && !loading) {
                                RailEmpty(fill = fill, narrow = narrow, palette = palette)
                            }
                        } else if (loading) {
                            Box(modifier = Modifier.fillMaxWidth().height(28.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NarrowUnreadDot(palette: Palette, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(8.dp)
            .clip(CircleShape)
            .background(palette.danger),
    )
}

@Composable
private fun RailAssistantRow(
    active: Boolean,
    pending: Long,
    fill: Boolean,
    narrow: Boolean,
    palette: Palette,
    onClick: () -> Unit,
) {
    val avatarSize = if (fill) 36.dp else 24.dp
    RailRow(active = active, fill = fill, narrow = narrow, palette = palette, onClick = onClick) {
        Box(modifier = Modifier.size(avatarSize)) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
                    .background(palette.brand.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                ChatIconView(ChatIcon.MagicStick, palette.text2, size = if (fill) 18.dp else 16.dp)
            }
            if (narrow && pending > 0) {
                NarrowUnreadDot(
                    palette = palette,
                    modifier = Modifier.align(Alignment.TopEnd).offset(x = 2.dp, y = (-2).dp),
                )
            }
        }
        if (!narrow) {
            Text(
                text = "AI 助手",
                color = chatRailTextColor(active, palette),
                fontSize = if (fill) 14.sp else 13.sp,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (pending > 0) {
                UnreadBadge(count = pending, palette = palette)
            }
        }
    }
}

@Composable
private fun RailGroupLabel(
    text: String,
    fill: Boolean,
    narrow: Boolean,
    palette: Palette,
) {
    if (narrow) return
    Text(
        text = text,
        color = palette.text2,
        fontSize = if (fill) 12.sp else 11.sp,
        fontWeight = if (fill) FontWeight.SemiBold else FontWeight.Normal,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = if (fill) 12.dp else 8.dp,
                end = if (fill) 12.dp else 2.dp,
                top = if (fill) 12.dp else 8.dp,
                bottom = if (fill) 4.dp else 2.dp,
            ),
    )
}

@Composable
private fun RailRow(
    active: Boolean,
    fill: Boolean,
    narrow: Boolean,
    palette: Palette,
    onClick: () -> Unit,
    content: @Composable RowScope.() -> Unit,
) {
    val normalShape = RoundedCornerShape(if (fill) 10.dp else 8.dp)
    val warmActiveShape = RoundedCornerShape(topEnd = 8.dp, bottomEnd = 8.dp)
    val shape = if (palette.isWarm && active) warmActiveShape else normalShape
    val bg = when {
        !active -> Color.Transparent
        palette.isWarm -> palette.card
        else -> palette.brand.copy(alpha = 0.14f)
    }
    val base = Modifier
        .fillMaxWidth()
        .clip(shape)
        .background(bg)
    val decorated = if (palette.isWarm && active) {
        base.drawBehind {
            drawRect(
                color = palette.accent,
                topLeft = Offset.Zero,
                size = Size(3.dp.toPx(), size.height),
            )
        }
    } else {
        base
    }
    Row(
        modifier = decorated
            .epClickable(onClick = onClick)
            .padding(
                horizontal = if (narrow) 0.dp else if (fill) 12.dp else 8.dp,
                vertical = if (narrow) 6.dp else if (fill) 10.dp else 6.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (narrow) {
            Arrangement.Center
        } else {
            Arrangement.spacedBy(if (fill) 12.dp else 8.dp)
        },
        content = content,
    )
}

@Composable
private fun RailFamilyRow(
    name: String,
    cover: String?,
    active: Boolean,
    fill: Boolean,
    narrow: Boolean,
    palette: Palette,
    unread: Long,
    familyLike: Boolean,
    onClick: () -> Unit,
) {
    val avatarSize = if (fill) 36.dp else 24.dp
    val coverUrl = chatAssetUrl(cover)
    RailRow(active = active, fill = fill, narrow = narrow, palette = palette, onClick = onClick) {
        Box(modifier = Modifier.size(avatarSize)) {
            if (coverUrl != null) {
                AsyncImage(
                    model = coverUrl,
                    contentDescription = name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().clip(CircleShape),
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .background(palette.brand.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center,
                ) {
                    EpGlyphIcon(EpGlyph.HomeFilled, palette.text2, size = 16.dp)
                }
            }
            if (narrow && unread > 0) {
                NarrowUnreadDot(
                    palette = palette,
                    modifier = Modifier.align(Alignment.TopEnd).offset(x = 2.dp, y = (-2).dp),
                )
            }
        }
        if (!narrow) {
            Text(
                text = name,
                color = chatRailTextColor(active, palette),
                fontSize = if (fill) 14.sp else 13.sp,
                fontWeight = if (active || familyLike) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            UnreadBadge(count = unread, palette = palette)
        }
    }
}

@Composable
private fun RailMemberRow(
    member: ChatMember,
    status: String,
    active: Boolean,
    unread: Long,
    fill: Boolean,
    narrow: Boolean,
    palette: Palette,
    onClick: () -> Unit,
) {
    val avatarSize = if (fill) 36.dp else 24.dp
    RailRow(active = active, fill = fill, narrow = narrow, palette = palette, onClick = onClick) {
        Box(modifier = Modifier.size(avatarSize)) {
            PresenceAvatar(
                member = member,
                status = status,
                size = avatarSize,
                palette = palette,
            )
            if (narrow && unread > 0) {
                NarrowUnreadDot(
                    palette = palette,
                    modifier = Modifier.align(Alignment.TopEnd).offset(x = 2.dp, y = (-2).dp),
                )
            }
        }
        if (!narrow) {
            Text(
                text = member.name,
                color = chatRailTextColor(active, palette),
                fontSize = if (fill) 14.sp else 13.sp,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            UnreadBadge(count = unread, palette = palette)
        }
    }
}

@Composable
private fun PresenceAvatar(
    member: ChatMember,
    status: String,
    size: Dp,
    palette: Palette,
) {
    Box(modifier = Modifier.size(size)) {
        Avatar(
            name = member.name,
            avatarUrl = member.avatar,
            size = size,
        )
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .size(8.dp)
                .clip(CircleShape)
                .background(palette.card)
                .padding(1.5.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
                    .background(presenceColor(status, palette)),
            )
        }
    }
}

@Composable
private fun UnreadBadge(count: Long, palette: Palette) {
    if (count <= 0) return
    val label = if (count > 99) "99+" else count.toString()
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(palette.danger)
            .defaultMinSize(minWidth = 18.dp, minHeight = 18.dp)
            .padding(horizontal = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = Color.White,
            fontSize = 11.sp,
            lineHeight = 18.sp,
            maxLines = 1,
        )
    }
}

@Composable
private fun RailEmpty(fill: Boolean, narrow: Boolean, palette: Palette) {
    if (narrow) return
    Text(
        text = "暂无成员",
        color = palette.text2,
        fontSize = 12.sp,
        modifier = Modifier.padding(
            horizontal = if (fill) 12.dp else 8.dp,
            vertical = if (fill) 8.dp else 6.dp,
        ),
    )
}
