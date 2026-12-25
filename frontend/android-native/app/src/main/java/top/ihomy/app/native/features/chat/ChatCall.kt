package top.ihomy.app.nativeclient.features.chat

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
import androidx.compose.ui.viewinterop.AndroidView
import org.webrtc.EglBase
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoTrack
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.theme.Palette
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private val CALL_BG = Color(0xF00A0C10)
private val CALL_TILE_BG = Color(0xE6181C22)
private val CALL_MINI_BG = Color(0xEB0C0E12)
private const val CALL_LAYOUT_PREF = "ihomy:call:layout:v1"
private const val CALL_MINI_PREF = "ihomy:call:mini:v1"

private data class CallTileData(
    val key: String,
    val self: Boolean,
    val name: String,
    val id: Long? = null,
    val stateLabel: String = "",
    val joined: Boolean = false,
)

private fun callStateLabel(status: String): String = when (status) {
    "joined" -> ""
    "inviting", "ringing" -> "等待接听"
    "rejected" -> "已拒绝"
    "busy" -> "忙线"
    "timeout" -> "无响应"
    else -> "已断开"
}

/**
 * 通话覆盖层(对照 Web CallOverlay.vue):
 * 来电响铃 / 宫格与主次画面 / 语音头像阵列 / 可拖拽最小化小窗 / 布局本机记忆。
 * 实际音视频流由 ChatCallMediaEngine 提供(全局宿主默认注入 NativeChatRtcMediaEngine),瓦片按轨道显示视频或头像。
 */
@Composable
internal fun ChatCallOverlay(
    controller: ChatController,
    palette: Palette,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val prefs = remember(context) {
        context.getSharedPreferences("chat_prefs", Context.MODE_PRIVATE)
    }
    val status = controller.callStatus
    if (status == ChatCallStatus.IDLE || status == ChatCallStatus.ENDED) return

    if (status == ChatCallStatus.ACTIVE && controller.callMinimized) {
        MiniCallWindow(controller = controller, palette = palette, prefs = prefs, modifier = modifier)
        return
    }

    var layoutPrefsLoaded by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val saved = prefs.getString(CALL_LAYOUT_PREF, null)
        if ((saved == "grid" || saved == "focus") && controller.callLayout != saved) {
            controller.applyCallLayout(saved)
        }
        layoutPrefsLoaded = true
    }
    LaunchedEffect(controller.callLayout, layoutPrefsLoaded) {
        if (layoutPrefsLoaded) {
            prefs.edit().putString(CALL_LAYOUT_PREF, controller.callLayout).apply()
        }
    }

    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
        ),
    ) {
        if (status == ChatCallStatus.RINGING_IN) {
            RingingInScreen(controller = controller, palette = palette)
        } else {
            CallStageScreen(controller = controller, palette = palette)
        }
    }
}

@Composable
private fun RingingInScreen(controller: ChatController, palette: Palette) {
    val context = LocalContext.current
    val neededPermissions = remember(controller.callIsVideo) {
        if (controller.callIsVideo) {
            arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
        } else {
            arrayOf(Manifest.permission.RECORD_AUDIO)
        }
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        if (neededPermissions.all { result[it] == true }) {
            controller.acceptCall()
        } else {
            val msg = if (controller.callIsVideo) {
                "没有麦克风或摄像头权限，无法视频通话：请到手机「设置 → 应用 → ihomy → 权限」中打开后重试"
            } else {
                "没有麦克风权限，无法通话：请到手机「设置 → 应用 → ihomy → 权限」中打开麦克风后重试"
            }
            Toast.makeText(context.applicationContext, msg, Toast.LENGTH_SHORT).show()
        }
    }
    val acceptWithPermission: () -> Unit = {
        val missing = neededPermissions.filter {
            context.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) {
            controller.acceptCall()
        } else {
            permissionLauncher.launch(missing.toTypedArray())
        }
    }
    val transition = rememberInfiniteTransition(label = "call-ring")
    val p1 by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1800, easing = LinearEasing)),
        label = "pulse1",
    )
    val p2 by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1800, delayMillis = 900, easing = LinearEasing)),
        label = "pulse2",
    )
    val shake by transition.animateFloat(
        initialValue = -10f,
        targetValue = 10f,
        animationSpec = infiniteRepeatable(
            tween(600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "shake",
    )
    val callerName = controller.callCallerName
    val initial = callerName.trim().take(1).ifBlank { "?" }
    val hint = if (controller.callIsGroup) {
        "${callerName.ifBlank { "成员" }} 邀请你加入 ${controller.callRingCount} 人通话"
    } else {
        if (controller.callIsVideo) "邀请你视频通话" else "邀请你语音通话"
    }
    val brand = palette.brand

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CALL_BG),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = 140.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(96.dp)
                    .padding(0.dp),
                contentAlignment = Alignment.Center,
            ) {
                RingPulse(progress = p1, brand = brand)
                RingPulse(progress = p2, brand = brand)
                Box(
                    modifier = Modifier
                        .size(96.dp)
                        .clip(CircleShape)
                        .background(brand.copy(alpha = 0.9f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = initial,
                        color = Color.White,
                        fontSize = 40.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            ChatIconView(
                icon = if (controller.callIsVideo) ChatIcon.VideoCamera else ChatIcon.Phone,
                tint = Color.White.copy(alpha = 0.9f),
                size = 24.dp,
                modifier = Modifier.graphicsLayer { rotationZ = shake },
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = callerName.ifBlank { "成员" },
                color = Color.White,
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = hint,
                color = Color.White.copy(alpha = 0.72f),
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
        }

        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 48.dp),
            horizontalArrangement = Arrangement.spacedBy(76.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RingActionButton(
                label = "拒绝",
                background = palette.danger,
                icon = ChatIcon.Close,
                onClick = { controller.rejectCall() },
            )
            RingActionButton(
                label = "接听",
                background = brand,
                icon = ChatIcon.Phone,
                onClick = acceptWithPermission,
            )
        }
    }
}

@Composable
private fun RingPulse(progress: Float, brand: Color) {
    Box(
        modifier = Modifier
            .size(96.dp)
            .graphicsLayer {
                scaleX = 1f + 0.9f * progress
                scaleY = 1f + 0.9f * progress
                alpha = (1f - progress) * 0.8f
            }
            .clip(CircleShape)
            .border(2.dp, brand.copy(alpha = 0.55f), CircleShape),
    )
}

@Composable
private fun RingActionButton(
    label: String,
    background: Color,
    icon: ChatIcon,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(background, CircleShape)
                .epClickable(onClick = onClick)
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) {
            ChatIconView(icon, Color.White, size = 26.dp)
        }
        Text(text = label, color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp)
    }
}

@Composable
private fun CallStageScreen(controller: ChatController, palette: Palette) {
    val status = controller.callStatus
    val showTerminal = status == ChatCallStatus.RINGING_OUT || status == ChatCallStatus.CONNECTING
    val tiles = buildList {
        add(
            CallTileData(
                key = "self",
                self = true,
                name = controller.myName,
                id = controller.myId,
            ),
        )
        controller.callParticipants.forEach { p ->
            if (!showTerminal && !p.active) return@forEach
            add(
                CallTileData(
                    key = p.id.toString(),
                    self = false,
                    name = p.name,
                    id = p.id,
                    stateLabel = callStateLabel(p.status),
                    joined = p.status == "joined",
                ),
            )
        }
    }
    val effectiveLayout = if (tiles.size >= 3) controller.callLayout else "focus"
    val primaryKey = if (effectiveLayout != "focus") {
        ""
    } else {
        val pinned = controller.callPinnedId
        if (pinned != null && tiles.any { it.key == pinned.toString() }) {
            pinned.toString()
        } else {
            controller.callPrimaryPeer?.id?.toString() ?: "self"
        }
    }
    val isVideo = controller.callIsVideo
    val rtc = controller.callMediaEngine as? NativeChatRtcMediaEngine
    val onTileClick: (CallTileData) -> Unit = { tile ->
        if (effectiveLayout == "focus" || tiles.size >= 3) {
            if (tile.self) {
                if (tiles.size == 2) {
                    val other = tiles.firstOrNull { !it.self }
                    if (other?.id != null) controller.pinCallPeer(other.id)
                } else {
                    controller.applyCallLayout("grid")
                }
            } else if (tile.id != null) {
                controller.pinCallPeer(tile.id)
            }
        }
    }

    var elapsed by remember { mutableStateOf(0) }
    LaunchedEffect(status) {
        elapsed = 0
        if (status == ChatCallStatus.ACTIVE) {
            while (true) {
                delay(1_000L)
                elapsed += 1
            }
        }
    }
    val titleText = if (controller.callIsGroup) {
        "${max(controller.callJoinedPeers.size + 1, 2)} 人通话"
    } else {
        controller.callPeerName.ifBlank { "成员" }
    }
    val stateText = when (status) {
        ChatCallStatus.RINGING_OUT -> "等待接听…"
        ChatCallStatus.CONNECTING -> "正在接通…"
        ChatCallStatus.ACTIVE -> {
            val m = elapsed / 60
            val s = elapsed % 60
            "$m:${s.toString().padStart(2, '0')}"
        }
        else -> ""
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(CALL_BG),
    ) {
        val compact = maxWidth < 640.dp
        val boxMaxWidth = maxWidth
        val boxMaxHeight = maxHeight
        val stageHeight = maxOf(0.dp, boxMaxHeight - 44.dp - 108.dp)
        val brand = palette.brand

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 12.dp, end = 12.dp, top = 44.dp, bottom = 108.dp),
        ) {
            if (effectiveLayout == "focus") {
                val primary = tiles.firstOrNull { it.key == primaryKey } ?: tiles.first()
                val rest = tiles.filter { it.key != primary.key }
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CallTile(
                        tile = primary,
                        palette = palette,
                        avatarSize = 92.dp,
                        isPrimary = true,
                        rtc = rtc,
                        isVideo = isVideo,
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        onClick = { onTileClick(primary) },
                    )
                    if (rest.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            rest.forEach { tile ->
                                CallTile(
                                    tile = tile,
                                    palette = palette,
                                    avatarSize = 52.dp,
                                    isPrimary = false,
                                    rtc = rtc,
                                    isVideo = isVideo,
                                    modifier = Modifier
                                        .width(if (compact) 128.dp else 168.dp)
                                        .height(
                                            if (!isVideo) 120.dp else if (compact) 76.dp else 96.dp,
                                        ),
                                    onClick = { onTileClick(tile) },
                                )
                            }
                        }
                    }
                }
            } else {
                val columns = if (compact) 1 else 2
                val rows = tiles.chunked(columns)
                val fillRows = rows.size > 2
                val rowHeight = minOf(stageHeight * 0.48f, boxMaxHeight * 0.46f)
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = if (fillRows) {
                        Arrangement.spacedBy(8.dp)
                    } else {
                        Arrangement.spacedBy(8.dp, Alignment.CenterVertically)
                    },
                ) {
                    rows.forEach { rowTiles ->
                        Row(
                            modifier = if (fillRows) {
                                Modifier.fillMaxWidth().weight(1f)
                            } else {
                                Modifier.fillMaxWidth().height(rowHeight)
                            },
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            rowTiles.forEach { tile ->
                                CallTile(
                                    tile = tile,
                                    palette = palette,
                                    avatarSize = 52.dp,
                                    isPrimary = false,
                                    rtc = rtc,
                                    isVideo = isVideo,
                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                    onClick = { onTileClick(tile) },
                                )
                            }
                            repeat(columns - rowTiles.size) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 12.dp, start = 16.dp, end = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = titleText,
                color = Color.White.copy(alpha = 0.88f),
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (stateText.isNotEmpty()) {
                Text(
                    text = stateText,
                    color = Color.White.copy(alpha = 0.66f),
                    fontSize = 13.sp,
                    maxLines = 1,
                )
            }
        }

        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 24.dp, start = 12.dp, end = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CallActionButton(
                icon = if (controller.callMuted) ChatIcon.MicrophoneMuted else ChatIcon.Microphone,
                description = if (controller.callMuted) "取消静音" else "静音",
                background = if (controller.callMuted) palette.danger else Color.White.copy(alpha = 0.14f),
                onClick = { controller.toggleCallMute() },
            )
            if (isVideo) {
                CallActionButton(
                    icon = if (controller.callCameraOff) ChatIcon.VideoCameraOff else ChatIcon.VideoCamera,
                    description = if (controller.callCameraOff) "打开摄像头" else "关闭摄像头",
                    background = if (controller.callCameraOff) palette.danger else Color.White.copy(alpha = 0.14f),
                    onClick = { controller.toggleCallCamera() },
                )
                CallActionButton(
                    icon = ChatIcon.CameraSwitch,
                    description = "切换摄像头",
                    background = Color.White.copy(alpha = 0.14f),
                    onClick = { controller.switchCallCamera() },
                )
            }
            if (isVideo && controller.callJoinedPeers.size >= 2) {
                val grid = controller.callLayout == "grid"
                CallActionButton(
                    icon = if (grid) ChatIcon.Grid else ChatIcon.Focus,
                    description = if (grid) "主次画面" else "宫格并列",
                    background = Color.White.copy(alpha = 0.14f),
                    onClick = { controller.applyCallLayout(if (grid) "focus" else "grid") },
                )
            }
            if (status == ChatCallStatus.ACTIVE) {
                CallActionButton(
                    icon = ChatIcon.Minimize,
                    description = "最小化",
                    background = Color.White.copy(alpha = 0.14f),
                    onClick = { controller.minimizeCall() },
                )
            }
            CallActionButton(
                icon = ChatIcon.Hangup,
                description = "挂断",
                background = palette.danger,
                onClick = { controller.hangupCall() },
            )
        }
    }
}

@Composable
private fun CallTile(
    tile: CallTileData,
    palette: Palette,
    avatarSize: Dp,
    isPrimary: Boolean,
    rtc: NativeChatRtcMediaEngine?,
    isVideo: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    val videoTrack = callVideoTrack(rtc, self = tile.self, peerId = tile.id, joined = tile.joined, isVideo = isVideo)
    val eglContext = rtc?.eglContext
    Box(
        modifier = modifier
            .shadow(2.dp, shape)
            .clip(shape)
            .background(CALL_TILE_BG, shape)
            .epClickable(onClick = onClick)
            .semantics { contentDescription = "点按切换主画面" },
    ) {
        if (videoTrack != null && eglContext != null) {
            // Web: .call-tile-video 铺满裁切(object-fit: cover),自视图镜像
            RtcVideoSurface(
                track = videoTrack,
                mirror = tile.self,
                eglContext = eglContext,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(avatarSize)
                    .clip(CircleShape)
                    .background(palette.brand.copy(alpha = 0.9f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = (tile.name.trim().take(1)).ifBlank { "?" },
                    color = Color.White,
                    fontSize = if (avatarSize.value >= 80f) 34.sp else 20.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = if (tile.self) "我" else tile.name,
                color = Color.White.copy(alpha = 0.92f),
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (tile.stateLabel.isNotEmpty()) {
                Text(
                    text = tile.stateLabel,
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = 11.sp,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun CallActionButton(
    icon: ChatIcon,
    description: String,
    background: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(52.dp)
            .clip(CircleShape)
            .background(background, CircleShape)
            .epClickable(onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        ChatIconView(icon, Color.White, size = 22.dp)
    }
}

@Composable
private fun MiniCallWindow(
    controller: ChatController,
    palette: Palette,
    prefs: android.content.SharedPreferences,
    modifier: Modifier = Modifier,
) {
    val isVideo = controller.callIsVideo
    val rtc = controller.callMediaEngine as? NativeChatRtcMediaEngine
    val primaryPeer = controller.callPrimaryPeer
    val miniVideoTrack = callVideoTrack(
        rtc,
        self = false,
        peerId = primaryPeer?.id,
        joined = primaryPeer != null,
        isVideo = isVideo,
    )
    val miniEglContext = rtc?.eglContext
    val saved = remember {
        val raw = prefs.getString(CALL_MINI_PREF, null)
        val obj = parseChatPayload(raw)
        val x = obj?.chatInt("x")
        val y = obj?.chatInt("y")
        if (x != null && y != null) x to y else null
    }
    val title = if (controller.callIsGroup) {
        "${max(controller.callJoinedPeers.size + 1, 2)} 人通话"
    } else {
        controller.callPeerName.ifBlank { "成员" }
    }
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        var posX by remember { mutableStateOf<Dp?>(saved?.first?.dp) }
        var posY by remember { mutableStateOf<Dp?>(saved?.second?.dp) }
        val minX = 0.dp
        val maxX = maxOf(0.dp, maxWidth - 220.dp)
        val curX = (posX ?: maxOf(16.dp, maxWidth - 236.dp)).coerceIn(minX, maxX)
        val maxY = maxOf(0.dp, maxHeight - 116.dp)
        val curY = (posY ?: 84.dp).coerceIn(0.dp, maxY)
        val shape = RoundedCornerShape(12.dp)
        Box(
            modifier = Modifier
                .offset(x = curX, y = curY)
                .width(220.dp)
                .shadow(12.dp, shape)
                .clip(shape)
                .background(CALL_MINI_BG, shape)
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragEnd = {
                            prefs.edit().putString(
                                CALL_MINI_PREF,
                                "{\"x\":${(posX ?: curX).value.roundToInt()},\"y\":${(posY ?: curY).value.roundToInt()},\"w\":220,\"h\":${if (isVideo) 150 else 84}}",
                            ).apply()
                        },
                        onDragCancel = {
                            prefs.edit().putString(
                                CALL_MINI_PREF,
                                "{\"x\":${(posX ?: curX).value.roundToInt()},\"y\":${(posY ?: curY).value.roundToInt()},\"w\":220,\"h\":${if (isVideo) 150 else 84}}",
                            ).apply()
                        },
                    ) { change, dragAmount ->
                        change.consume()
                        val baseX = (posX ?: maxOf(16.dp, maxWidth - 236.dp)).coerceIn(minX, maxX)
                        val baseY = (posY ?: 84.dp).coerceIn(0.dp, maxY)
                        val nx = (baseX.value + dragAmount.x / density).coerceIn(0f, maxOf(0f, maxX.value))
                        val ny = (baseY.value + dragAmount.y / density).coerceIn(0f, maxOf(0f, maxY.value))
                        posX = nx.dp
                        posY = ny.dp
                    }
                },
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                if (isVideo && miniVideoTrack != null && miniEglContext != null) {
                    RtcVideoSurface(
                        track = miniVideoTrack,
                        mirror = false,
                        eglContext = miniEglContext,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(150.dp)
                            .background(Color.Black),
                    )
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(84.dp)
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ChatIconView(ChatIcon.Phone, Color.White, size = 20.dp)
                        Text(
                            text = title,
                            color = Color.White,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MiniIconButton(
                        icon = ChatIcon.Expand,
                        description = "展开通话",
                        onClick = { controller.restoreCall() },
                    )
                    MiniIconButton(
                        icon = ChatIcon.Hangup,
                        description = "挂断",
                        tint = palette.danger,
                        onClick = { controller.hangupCall() },
                    )
                }
            }
        }
    }
}


@Composable
private fun callVideoTrack(
    rtc: NativeChatRtcMediaEngine?,
    self: Boolean,
    peerId: Long?,
    joined: Boolean,
    isVideo: Boolean,
): VideoTrack? {
    if (!isVideo || rtc == null) return null
    // 读取版本号订阅本地/远端轨变化(轨道到达或释放时重挂渲染器)
    rtc.videoVersion
    return if (self) {
        rtc.localVideoTrack()
    } else if (joined && peerId != null) {
        rtc.remoteVideoTrack(peerId)
    } else {
        null
    }
}

@Composable
private fun RtcVideoSurface(
    track: VideoTrack,
    mirror: Boolean,
    eglContext: EglBase.Context,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    key(track, eglContext) {
        val renderer = remember {
            SurfaceViewRenderer(context).apply {
                init(eglContext, null)
                setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
                setEnableHardwareScaler(true)
                setMirror(mirror)
            }
        }
        AndroidView(
            factory = { renderer },
            modifier = modifier,
            update = { view -> view.setMirror(mirror) },
            onRelease = { view -> runCatching { view.release() } },
        )
        DisposableEffect(track, renderer, mirror) {
            renderer.setMirror(mirror)
            runCatching { track.addSink(renderer) }
            onDispose {
                runCatching { track.removeSink(renderer) }
                runCatching { renderer.clearImage() }
            }
        }
    }
}

@Composable
private fun MiniIconButton(
    icon: ChatIcon,
    description: String,
    onClick: () -> Unit,
    tint: Color = Color.White,
) {
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(CircleShape)
            .epClickable(onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        ChatIconView(icon, tint, size = 16.dp)
    }
}
