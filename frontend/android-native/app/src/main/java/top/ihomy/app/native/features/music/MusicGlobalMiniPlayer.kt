package top.ihomy.app.nativeclient.features.music

import android.content.Context
import android.content.SharedPreferences
import android.widget.Toast
import org.json.JSONObject
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.auth.SessionState
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.epClickable

// ---------- 偏好键:与 Web localStorage 对应 ----------
// Web: useViewMode('music') → ihomy:view:music(默认 grid)
//      floatsStore('music') → ihomy:float:music("1"/"0",默认 true)
//      MusicPlayer.vue 位置 → ihomy:music:pos({x,bottom})
internal const val MUSIC_PREFS_NAME = "ihomy_music"
internal const val PREF_VIEW_MODE = "ihomy:view:music"
internal const val PREF_FLOAT = "ihomy:float:music"
internal const val PREF_POS = "ihomy:music:pos"

internal fun readMusicViewMode(prefs: SharedPreferences): String {
    val value = prefs.getString(PREF_VIEW_MODE, null)
        ?: prefs.getString("view_mode", null)
    return if (value == "list") "list" else "grid"
}

internal fun writeMusicViewMode(prefs: SharedPreferences, value: String) {
    prefs.edit()
        .putString(PREF_VIEW_MODE, if (value == "list") "list" else "grid")
        .putString("view_mode", if (value == "list") "list" else "grid")
        .apply()
}

internal fun readMusicFloat(prefs: SharedPreferences): Boolean {
    if (prefs.contains(PREF_FLOAT)) {
        // Web floats store 写 localStorage 字符串 "1"/"0";兼容早期原生布尔值
        val raw = runCatching { prefs.getString(PREF_FLOAT, null) }.getOrNull()
        if (raw != null) return raw != "0"
        return runCatching { prefs.getBoolean(PREF_FLOAT, true) }.getOrDefault(true)
    }
    return prefs.getBoolean("float_on", true)
}

internal fun writeMusicFloat(prefs: SharedPreferences, value: Boolean) {
    prefs.edit()
        .putString(PREF_FLOAT, if (value) "1" else "0")
        .putBoolean("float_on", value)
        .apply()
}

private fun readMusicPos(prefs: SharedPreferences): Pair<Float, Float> {
    val raw = prefs.getString(PREF_POS, null).orEmpty()
    if (raw.startsWith("{")) {
        // 与 Web localStorage 的 JSON.stringify({ x, bottom }) 保持一致
        runCatching {
            val obj = JSONObject(raw)
            val x = obj.optDouble("x", Double.NaN)
            val bottom = obj.optDouble("bottom", Double.NaN)
            if (!x.isNaN() && !bottom.isNaN()) return x.toFloat() to bottom.toFloat()
        }
    }
    // 兼容旧版 "x,bottom" 字符串
    val parts = raw.split(',')
    if (parts.size == 2) {
        val x = parts[0].trim().toFloatOrNull()
        val bottom = parts[1].trim().toFloatOrNull()
        if (x != null && bottom != null) return x to bottom
    }
    return 240f to 24f
}

private fun writeMusicPos(prefs: SharedPreferences, x: Float, bottom: Float) {
    val safeX = x.coerceAtLeast(0f)
    val safeBottom = bottom.coerceAtLeast(0f)
    prefs.edit().putString(PREF_POS, "{\"x\":$safeX,\"bottom\":$safeBottom}").apply()
}

/**
 * 全局迷你播放器(挂在主壳最外层 overlay):
 * - 曲库播放时:底部条显示全局曲目,离开音乐页仍可控制并继续后台播放;
 * - BGM 歌单存在且开启悬浮播放器时:右下角可拖拽悬浮窗,支持展开/歌单/进度/隐藏,
 *   对应 Web `components/MusicPlayer.vue` 的全局悬浮 BGM 播放器;
 * - 位置/开关/视图偏好与 Web localStorage 键对齐(Android 用 SharedPreferences 模拟 localStorage);
 * - 挂载方式见任务报告:MainShell 最外层 Box 内调用本 composable,不要修改本文件外的代码。
 */
@Composable
fun MusicGlobalMiniPlayer(
    onOpenMusic: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    val controller = remember(env, context) { MusicPlaybackManager.init(context, env) }
    val prefs = remember(context) {
        context.getSharedPreferences(MUSIC_PREFS_NAME, Context.MODE_PRIVATE)
    }
    val sessionState by env.session.state.collectAsState()
    val user = (sessionState as? SessionState.Authenticated)?.user
    val scopeKey = user?.let { "${it.id}/${it.familyId ?: 0}" } ?: ""

    // 错误提示回调(与 MusicScreen 共用管理器;后挂载者覆盖,页面销毁时若仍是自己则清空)
    val errorToast: (String) -> Unit = remember(context) {
        { message -> Toast.makeText(context, message, Toast.LENGTH_SHORT).show() }
    }
    DisposableEffect(controller, errorToast) {
        controller.errorHandler = errorToast
        onDispose {
            if (controller.errorHandler === errorToast) controller.errorHandler = null
        }
    }

    LaunchedEffect(scopeKey) {
        controller.syncSession()
    }

    // 监听悬浮播放器开关(MusicScreen 与全局条共用同一个偏好文件)
    var floatOn by remember { mutableStateOf(readMusicFloat(prefs)) }
    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { shared, key ->
            if (key == PREF_FLOAT || key == "float_on") {
                floatOn = readMusicFloat(shared)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    // 读取快照状态,确保 Compose 订阅(管理器属性为 mutableStateOf)
    val libraryCurrent = controller.current
    val librarySource = controller.source
    val playing = controller.isPlaying
    val loading = controller.isLoading
    val error = controller.errorMessage
    val duration = controller.durationMs
    val position = controller.positionMs
    val source = controller.source
    @Suppress("UNUSED_VARIABLE")
    val revision = controller.backgroundRevision
    val bgTracks = controller.backgroundTracks
    val bgPlaylist = controller.backgroundPlaylist
    val pageActive = controller.musicPageActive
    val repeatMode = controller.repeatMode
    val shuffleOn = controller.shuffle

    val showLibraryBar = source == MusicPlaybackSource.LIBRARY && libraryCurrent != null && pageActive == 0
    val showFloatingBgm = bgTracks.isNotEmpty() && floatOn &&
        (source == MusicPlaybackSource.BACKGROUND || libraryCurrent == null)

    if (!showLibraryBar && !showFloatingBgm) return

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val maxWidthDp = maxWidth.value
        val maxHeightDp = maxHeight.value
        val density = LocalDensity.current.density
        val isPhone = device.isPhone

        if (showLibraryBar && libraryCurrent != null) {
            val track = libraryCurrent
            var dragValue by remember(track.id) { mutableStateOf<Float?>(null) }
            val shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp)
                    .shadow(8.dp, shape, clip = false, ambientColor = Color(0x333A2E22), spotColor = Color(0x333A2E22))
                    .clip(shape)
                    .background(palette.card)
                    .border(1.dp, palette.border, shape),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    GlobalMusicCover(
                        url = track.coverUrl,
                        modifier = Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)).epClickable { onOpenMusic() },
                    )
                    Column(
                        modifier = Modifier.weight(1f).epClickable { onOpenMusic() },
                        verticalArrangement = Arrangement.spacedBy(1.dp),
                    ) {
                        Text(
                            text = track.displayTitle(),
                            color = palette.text,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val sub = buildString {
                            track.artist?.takeIf { it.isNotBlank() }?.let { append(it) }
                            when {
                                error != null -> {
                                    if (isNotEmpty()) append(" · ")
                                    append(error)
                                }
                                loading -> Unit
                                !playing -> {
                                    if (isNotEmpty()) append(" · ")
                                    append(MusicText.playerPaused)
                                }
                                else -> {
                                    if (isNotEmpty()) append(" · ")
                                    append(MusicText.playerPlaying)
                                }
                            }
                        }
                        if (sub.isNotEmpty()) {
                            Text(
                                text = sub,
                                color = if (error != null) palette.danger else palette.text2,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (loading) {
                        GlobalLoadingDot()
                    } else {
                        GlobalIconButton(
                            icon = GlobalMusicIcon.Prev,
                            description = MusicText.prevTrack,
                            dimension = 32.dp,
                            onClick = { controller.prev() },
                        )
                        GlobalIconButton(
                            icon = if (playing) GlobalMusicIcon.Pause else GlobalMusicIcon.Play,
                            description = if (playing) MusicText.pauseToggle else MusicText.playToggle,
                            dimension = 36.dp,
                            onClick = { controller.toggle() },
                            primary = true,
                        )
                        GlobalIconButton(
                            icon = GlobalMusicIcon.Next,
                            description = MusicText.nextTrack,
                            dimension = 32.dp,
                            onClick = { controller.next() },
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .epClickable { controller.stop() }
                            .semantics { contentDescription = MusicText.close },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("✕", color = palette.text3, fontSize = 13.sp)
                    }
                }
                val sliderMax = duration.coerceAtLeast(1L).toFloat()
                val sliderValue = (dragValue ?: position.coerceIn(0L, duration.coerceAtLeast(0L)).toFloat())
                    .coerceIn(0f, sliderMax)
                Slider(
                    value = sliderValue,
                    onValueChange = { dragValue = it },
                    onValueChangeFinished = {
                        dragValue?.let { controller.seekTo(it.toLong()) }
                        dragValue = null
                    },
                    valueRange = 0f..sliderMax,
                    enabled = duration > 0L && !loading && error == null,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp).height(20.dp),
                    colors = SliderDefaults.colors(
                        thumbColor = palette.brand,
                        activeTrackColor = palette.brand,
                        inactiveTrackColor = palette.line,
                    ),
                )
            }
        }

        if (showFloatingBgm) {
            var expanded by remember { mutableStateOf(false) }
            var showList by remember { mutableStateOf(false) }
            val panelWidthDp = if (expanded) 280f else 240f
            // 对齐 Web:手机默认抬到 72px 底栏之上,桌面最小 8px;左右保留 8px 边距
            val minBottomDp = if (isPhone) 72f else 8f
            val minXDp = 8f
            val maxXDp = (maxWidthDp - panelWidthDp - 8f).coerceAtLeast(minXDp)
            var xDp by remember { mutableStateOf(readMusicPos(prefs).first) }
            var bottomDp by remember { mutableStateOf(readMusicPos(prefs).second) }
            var dragging by remember { mutableStateOf(false) }
            var dragDownAccum by remember { mutableStateOf(0f) }
            val effectiveX = xDp.coerceIn(minXDp, maxXDp)
            val effectiveBottom = bottomDp.coerceAtLeast(if (dragging) 0f else minBottomDp)

            val activeBg = source == MusicPlaybackSource.BACKGROUND && libraryCurrent != null
            val displayTrack = if (activeBg) {
                libraryCurrent
            } else {
                bgTracks.getOrNull(controller.backgroundIndex) ?: bgTracks.first()
            }
            val bgIsPlaying = activeBg && playing
            val bgDuration = if (activeBg) duration else ((displayTrack?.duration ?: 0).coerceAtLeast(0)).toLong() * 1000L
            val bgPosition = if (activeBg) position else 0L
            val bgLoading = activeBg && loading
            val bgError = if (activeBg) error else null

            fun hideBgm() {
                writeMusicFloat(prefs, false)
                floatOn = false
                controller.stop()
                Toast.makeText(context, MusicText.floatRemoved, Toast.LENGTH_SHORT).show()
            }

            fun playOrToggle() {
                if (activeBg) {
                    controller.toggle()
                } else {
                    controller.playBackground(controller.backgroundIndex)
                }
            }

            val shape = RoundedCornerShape(16.dp)
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .offset {
                        IntOffset(
                            (effectiveX * density).toInt(),
                            -(effectiveBottom * density).toInt(),
                        )
                    }
                    .width(panelWidthDp.dp)
                    .shadow(10.dp, shape, clip = false, ambientColor = Color(0x443A2E22), spotColor = Color(0x443A2E22))
                    .clip(shape)
                    .background(palette.card)
                    .border(
                        if (dragging) 1.5.dp else 1.dp,
                        if (dragging) palette.brand else palette.border,
                        shape,
                    ),
            ) {
                // 顶部拖拽区(对应 Web MusicPlayer 的拖动手柄/唱片)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(panelWidthDp, maxWidthDp, maxHeightDp, minBottomDp) {
                            detectDragGestures(
                                onDragStart = {
                                    dragging = true
                                    dragDownAccum = 0f
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    val dx = dragAmount.x / density
                                    val dy = dragAmount.y / density
                                    xDp = (xDp + dx).coerceIn(minXDp, maxXDp)
                                    bottomDp = (bottomDp - dy).coerceIn(
                                        0f,
                                        (maxHeightDp - 96f).coerceAtLeast(0f),
                                    )
                                    if (dy > 0f) dragDownAccum += dy
                                },
                                onDragEnd = {
                                    dragging = false
                                    if (bottomDp <= 12f && dragDownAccum > 28f) {
                                        hideBgm()
                                    } else {
                                        bottomDp = bottomDp.coerceAtLeast(minBottomDp)
                                        xDp = xDp.coerceIn(minXDp, maxXDp)
                                        writeMusicPos(prefs, xDp, bottomDp)
                                    }
                                },
                                onDragCancel = {
                                    dragging = false
                                    bottomDp = bottomDp.coerceAtLeast(minBottomDp)
                                },
                            )
                        }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GlobalMusicCover(
                        url = displayTrack?.coverUrl,
                        modifier = Modifier
                            .size(if (expanded) 56.dp else 40.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .epClickable { expanded = !expanded },
                    )
                    Column(
                        modifier = Modifier.weight(1f).epClickable { expanded = !expanded },
                        verticalArrangement = Arrangement.spacedBy(1.dp),
                    ) {
                        Text(
                            text = displayTrack?.displayTitle() ?: MusicText.unknownTrack,
                            color = palette.text,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val sub = when {
                            bgError != null -> bgError
                            bgLoading -> MusicText.playerPaused
                            bgIsPlaying -> MusicText.playerPlaying
                            else -> MusicText.playerPaused
                        }
                        Text(
                            text = sub,
                            color = if (bgError != null) palette.danger else palette.text2,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (bgLoading) {
                        GlobalLoadingDot()
                    } else {
                        GlobalIconButton(
                            icon = if (bgIsPlaying) GlobalMusicIcon.Pause else GlobalMusicIcon.Play,
                            description = if (bgIsPlaying) MusicText.pauseToggle else MusicText.playToggle,
                            dimension = 34.dp,
                            onClick = { playOrToggle() },
                            primary = true,
                        )
                    }
                }

                if (expanded) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val sliderMax = bgDuration.coerceAtLeast(1L).toFloat()
                        val sliderValue = bgPosition.coerceIn(0L, bgDuration.coerceAtLeast(0L)).toFloat()
                            .coerceIn(0f, sliderMax)
                        Slider(
                            value = sliderValue,
                            onValueChange = { if (activeBg) controller.seekTo(it.toLong()) },
                            valueRange = 0f..sliderMax,
                            enabled = activeBg && bgDuration > 0L && !bgLoading && bgError == null,
                            modifier = Modifier.fillMaxWidth().height(20.dp),
                            colors = SliderDefaults.colors(
                                thumbColor = palette.brand,
                                activeTrackColor = palette.brand,
                                inactiveTrackColor = palette.line,
                            ),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(formatMusicTime(bgPosition), color = palette.text2, fontSize = 10.sp)
                            Text(formatMusicTime(bgDuration), color = palette.text2, fontSize = 10.sp)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            GlobalIconButton(
                                icon = GlobalMusicIcon.Repeat,
                                description = when (repeatMode) {
                                    MusicRepeatMode.OFF -> MusicText.repeatOff
                                    MusicRepeatMode.ALL -> MusicText.repeatAll
                                    MusicRepeatMode.ONE -> MusicText.repeatOne
                                },
                                dimension = 28.dp,
                                active = repeatMode != MusicRepeatMode.OFF,
                                onClick = { controller.cycleRepeat() },
                            )
                            GlobalIconButton(
                                icon = GlobalMusicIcon.Prev,
                                description = MusicText.prevTrack,
                                dimension = 32.dp,
                                onClick = {
                                    when {
                                        activeBg -> controller.prev()
                                        bgTracks.isNotEmpty() -> {
                                            val idx = (controller.backgroundIndex - 1 + bgTracks.size) % bgTracks.size
                                            controller.playBackground(idx)
                                        }
                                    }
                                },
                            )
                            GlobalIconButton(
                                icon = if (bgIsPlaying) GlobalMusicIcon.Pause else GlobalMusicIcon.Play,
                                description = if (bgIsPlaying) MusicText.pauseToggle else MusicText.playToggle,
                                dimension = 42.dp,
                                primary = true,
                                onClick = { playOrToggle() },
                            )
                            GlobalIconButton(
                                icon = GlobalMusicIcon.Next,
                                description = MusicText.nextTrack,
                                dimension = 32.dp,
                                onClick = {
                                    when {
                                        activeBg -> controller.next()
                                        bgTracks.isNotEmpty() -> {
                                            val idx = (controller.backgroundIndex + 1) % bgTracks.size
                                            controller.playBackground(idx)
                                        }
                                    }
                                },
                            )
                            GlobalIconButton(
                                icon = GlobalMusicIcon.Shuffle,
                                description = if (shuffleOn) MusicText.shuffleOn else MusicText.shuffleOff,
                                dimension = 28.dp,
                                active = shuffleOn,
                                onClick = { controller.toggleShuffle() },
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = bgPlaylist?.name?.takeIf { it.isNotBlank() } ?: MusicText.pageTitle,
                                color = palette.text2,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .epClickable { showList = !showList }
                                    .padding(horizontal = 6.dp, vertical = 3.dp),
                            ) {
                                Text(
                                    text = MusicText.queueTitle,
                                    color = palette.brand,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                            GlobalIconButton(
                                icon = GlobalMusicIcon.Close,
                                description = MusicText.close,
                                dimension = 26.dp,
                                onClick = { hideBgm() },
                            )
                        }
                        if (showList) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 160.dp)
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                bgTracks.forEachIndexed { index, item ->
                                    val currentItem = activeBg && libraryCurrent?.id == item.id
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(if (currentItem) palette.leafWash else Color.Transparent)
                                            .epClickable { controller.playFromBackground(item) }
                                            .padding(horizontal = 6.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = "${index + 1}",
                                            color = palette.text3,
                                            fontSize = 10.sp,
                                        )
                                        Text(
                                            text = item.displayTitle(),
                                            color = if (currentItem) palette.brand else palette.text,
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        item.artist?.takeIf { it.isNotBlank() }?.let { artist ->
                                            Text(
                                                text = artist,
                                                color = palette.text3,
                                                fontSize = 10.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.width(64.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GlobalMusicCover(url: String?, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    val bg = if (palette.isDark) Color(0xFFE8DCC8).copy(alpha = 0.06f) else Color(0xFFE9E2D7)
    val resolved = AppConfig.fileUrl(url)
    Box(modifier = modifier.background(bg), contentAlignment = Alignment.Center) {
        Text(
            text = "🎵",
            color = palette.text3,
            fontSize = 18.sp,
        )
        if (!resolved.isNullOrBlank()) {
            AsyncImage(
                model = resolved,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }
    }
}

@Composable
private fun GlobalLoadingDot() {
    val palette = LocalPalette.current
    Box(
        modifier = Modifier.size(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text("…", color = palette.brand, fontSize = 18.sp)
    }
}

private enum class GlobalMusicIcon { Play, Pause, Prev, Next, Repeat, Shuffle, Close }

@Composable
private fun GlobalIconButton(
    icon: GlobalMusicIcon,
    description: String,
    dimension: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit,
    primary: Boolean = false,
    active: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    Box(
        modifier = modifier
            .size(dimension)
            .clip(CircleShape)
            .background(
                when {
                    primary -> palette.brand
                    active -> palette.leafWash
                    else -> Color.Transparent
                },
            )
            .border(
                1.dp,
                when {
                    primary -> palette.brand
                    active -> palette.leaf
                    else -> Color.Transparent
                },
                CircleShape,
            )
            .epClickable { onClick() }
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        GlobalMusicIconCanvas(
            icon = icon,
            tint = if (primary) palette.brandText else if (active) palette.brand else palette.text,
            modifier = Modifier.size(dimension * 0.44f),
        )
    }
}

@Composable
private fun GlobalMusicIconCanvas(
    icon: GlobalMusicIcon,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        when (icon) {
            GlobalMusicIcon.Play -> {
                val path = Path().apply {
                    moveTo(w * 0.26f, h * 0.14f)
                    lineTo(w * 0.88f, h * 0.5f)
                    lineTo(w * 0.26f, h * 0.86f)
                    close()
                }
                drawPath(path, tint)
            }
            GlobalMusicIcon.Pause -> {
                val barW = w * 0.26f
                val corner = CornerRadius(barW * 0.25f, barW * 0.25f)
                drawRoundRect(tint, Offset(w * 0.2f, h * 0.16f), Size(barW, h * 0.68f), corner)
                drawRoundRect(tint, Offset(w * 0.54f, h * 0.16f), Size(barW, h * 0.68f), corner)
            }
            GlobalMusicIcon.Next -> {
                val corner = CornerRadius(w * 0.04f, w * 0.04f)
                drawRoundRect(tint, Offset(w * 0.78f, h * 0.18f), Size(w * 0.12f, h * 0.64f), corner)
                val path = Path().apply {
                    moveTo(w * 0.22f, h * 0.18f)
                    lineTo(w * 0.74f, h * 0.5f)
                    lineTo(w * 0.22f, h * 0.82f)
                    close()
                }
                drawPath(path, tint)
            }
            GlobalMusicIcon.Prev -> {
                val corner = CornerRadius(w * 0.04f, w * 0.04f)
                drawRoundRect(tint, Offset(w * 0.1f, h * 0.18f), Size(w * 0.12f, h * 0.64f), corner)
                val path = Path().apply {
                    moveTo(w * 0.78f, h * 0.18f)
                    lineTo(w * 0.26f, h * 0.5f)
                    lineTo(w * 0.78f, h * 0.82f)
                    close()
                }
                drawPath(path, tint)
            }
            GlobalMusicIcon.Repeat -> {
                val stroke = w * 0.12f
                drawLine(tint, Offset(w * 0.16f, h * 0.30f), Offset(w * 0.84f, h * 0.30f), stroke)
                drawLine(tint, Offset(w * 0.84f, h * 0.30f), Offset(w * 0.68f, h * 0.14f), stroke)
                drawLine(tint, Offset(w * 0.16f, h * 0.70f), Offset(w * 0.84f, h * 0.70f), stroke)
                drawLine(tint, Offset(w * 0.16f, h * 0.70f), Offset(w * 0.32f, h * 0.86f), stroke)
            }
            GlobalMusicIcon.Shuffle -> {
                val stroke = w * 0.11f
                drawLine(tint, Offset(w * 0.08f, h * 0.24f), Offset(w * 0.34f, h * 0.24f), stroke)
                drawLine(tint, Offset(w * 0.34f, h * 0.24f), Offset(w * 0.66f, h * 0.76f), stroke)
                drawLine(tint, Offset(w * 0.66f, h * 0.76f), Offset(w * 0.92f, h * 0.76f), stroke)
                drawLine(tint, Offset(w * 0.92f, h * 0.76f), Offset(w * 0.78f, h * 0.62f), stroke)
                drawLine(tint, Offset(w * 0.08f, h * 0.76f), Offset(w * 0.34f, h * 0.76f), stroke)
                drawLine(tint, Offset(w * 0.34f, h * 0.76f), Offset(w * 0.66f, h * 0.24f), stroke)
                drawLine(tint, Offset(w * 0.66f, h * 0.24f), Offset(w * 0.92f, h * 0.24f), stroke)
                drawLine(tint, Offset(w * 0.92f, h * 0.24f), Offset(w * 0.78f, h * 0.38f), stroke)
            }
            GlobalMusicIcon.Close -> {
                val stroke = w * 0.13f
                drawLine(tint, Offset(w * 0.2f, h * 0.2f), Offset(w * 0.8f, h * 0.8f), stroke)
                drawLine(tint, Offset(w * 0.8f, h * 0.2f), Offset(w * 0.2f, h * 0.8f), stroke)
            }
        }
    }
}
