package top.ihomy.app.nativeclient.features.kitchen

import android.media.MediaPlayer
import android.net.Uri
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.delay
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.epClickable

@Composable
internal fun RecipeAction(
    text: String,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    enabled: Boolean = true,
    prominent: Boolean = false,
    onClick: () -> Unit,
) {
    val p = LocalPalette.current
    Box(
        modifier = modifier.defaultMinSize(minWidth = 44.dp, minHeight = if (prominent) 56.dp else 48.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(if (prominent) p.leafInk else if (selected) p.leafWash else p.card2)
            .epClickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text, color = when {
                !enabled -> p.text3
                prominent -> p.card
                selected -> p.leafInk
                else -> p.text
            }, fontSize = if (prominent) 18.sp else 15.sp, lineHeight = 22.sp,
            fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
        )
    }
}

@Composable
internal fun RecipeGuidance(step: RecipeStep, large: Boolean = false, cooking: Boolean = false) {
    val p = LocalPalette.current
    if (!cooking) {
        val notes = listOfNotNull(recipeHeats[step.heat], step.timerSeconds.takeIf { it > 0 }?.let(::stepClock))
        if (notes.isNotEmpty()) Text(notes.joinToString("  ·  "), color = p.accent, fontWeight = FontWeight.SemiBold)
    }
    if (step.ingredients.isNotEmpty()) {
        Text("本步用料", color = p.text2, fontWeight = FontWeight.SemiBold)
        Text(
            text = step.ingredients.joinToString("    ") { "${it.name} ${it.quantity}${it.unit}".trim() },
            fontSize = if (large) 24.sp else if (cooking) 20.sp else 16.sp,
            lineHeight = if (large) 34.sp else if (cooking) 30.sp else 24.sp,
            color = p.leafInk, fontWeight = FontWeight.SemiBold,
        )
    }
}

/** 同时只挂载一段媒体。换步、退出或切后台时停止播放，不把站点凭证交给系统外部播放器。 */
@Composable
internal fun RecipePlayback(
    path: String,
    video: Boolean,
    local: Boolean = false,
    autoPlay: Boolean = true,
    height: Dp = 220.dp,
    onOutput: (Boolean) -> Unit = {},
) {
    val session = LocalEnvironment.current.session
    val p = LocalPalette.current
    var retry by remember(path) { mutableIntStateOf(0) }
    key(path, retry) {
        var failed by remember { mutableStateOf(false) }
        var headers by remember { mutableStateOf<Map<String, String>?>(null) }
        val url = if (local) path else AppConfig.fileUrl(path).orEmpty()
        LaunchedEffect(url) {
            if (local) headers = emptyMap()
            else if (!AppConfig.isSiteUrl(url)) {
                if (url.startsWith("https://")) headers = emptyMap() else failed = true
            }
            else {
                val token = session.validAccessToken()
                headers = if (token.isNullOrEmpty()) emptyMap() else mapOf("Authorization" to "Bearer $token")
            }
        }
        val auth = headers
        when {
            failed -> {
                LaunchedEffect(Unit) { onOutput(false) }
                RecipeAction("无法播放，点此重试", Modifier.fillMaxWidth()) { onOutput(true); retry++ }
            }
            auth == null -> Text("正在加载…", color = p.text2)
            video -> StepVideo(url, auth, height, autoPlay, onOutput) { failed = true }
            else -> StepAudio(url, auth, local, autoPlay, onOutput) { failed = true }
        }
    }
}

@Composable
private fun StepVideo(url: String, headers: Map<String, String>, height: Dp, play: Boolean, onOutput: (Boolean) -> Unit, onFailure: () -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var view by remember { mutableStateOf<VideoView?>(null) }
    Box(Modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(12.dp)).background(LocalPalette.current.bg),
        contentAlignment = Alignment.Center) {
        AndroidView(
            factory = { context ->
                // VideoView 会按片源比例缩窄自己，横屏看竖拍时让进度条仍横跨整块播放区。
                val frame = FrameLayout(context)
                val video = object : VideoView(context) {
                    override fun start() {
                        onOutput(true)
                        super.start()
                    }
                    override fun pause() {
                        super.pause()
                        onOutput(false)
                    }
                }
                frame.addView(video, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT, Gravity.CENTER))
                view = video
                val controls = MediaController(context)
                video.setMediaController(controls)
                video.setOnCompletionListener { onOutput(false) }
                video.setOnErrorListener { _, _, _ -> onFailure(); true }
                video.setOnPreparedListener {
                    controls.setAnchorView(frame)
                    if (play && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) video.start()
                    else video.seekTo(1)
                }
                frame.contentDescription = "显示或隐藏播放控件"
                frame.setOnClickListener {
                    if (controls.isShowing) controls.hide() else controls.show()
                }
                video.setVideoURI(Uri.parse(url), headers)
                frame
            },
            modifier = Modifier.fillMaxSize(),
        )
    }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_PAUSE) view?.pause() }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            view?.stopPlayback()
            view = null
        }
    }
}

@Composable
private fun StepAudio(
    url: String,
    headers: Map<String, String>,
    local: Boolean,
    autoPlay: Boolean,
    onOutput: (Boolean) -> Unit,
    onFailure: () -> Unit,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val context = LocalContext.current
    val player = remember { MediaPlayer() }
    var ready by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    var position by remember { mutableIntStateOf(0) }
    var duration by remember { mutableIntStateOf(0) }

    fun toggle() {
        runCatching {
            if (playing) player.pause() else player.start()
            playing = !playing
            onOutput(playing)
        }.onFailure { onFailure() }
    }
    DisposableEffect(player) {
        val observer = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_PAUSE && playing) toggle()
        }
        lifecycle.addObserver(observer)
        runCatching {
            player.setOnErrorListener { _, _, _ -> onFailure(); true }
            player.setOnPreparedListener {
                ready = true
                duration = (it.duration + 999) / 1000
                if (autoPlay && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) toggle()
            }
            player.setOnCompletionListener {
                playing = false
                position = 0
                onOutput(false)
            }
            if (local) player.setDataSource(url) else player.setDataSource(context, Uri.parse(url), headers)
            player.prepareAsync()
        }.onFailure { onFailure() }
        onDispose {
            lifecycle.removeObserver(observer)
            player.setOnPreparedListener(null)
            player.setOnCompletionListener(null)
            player.setOnErrorListener(null)
            player.release()
        }
    }
    LaunchedEffect(playing) {
        while (playing) {
            position = runCatching { player.currentPosition / 1000 }.getOrDefault(0)
            delay(300)
        }
    }
    val action = if (playing) "暂停" else if (local) "试听" else "播放语音"
    RecipeAction(if (ready) "$action   ${stepClock(position)} / ${stepClock(duration)}" else "正在加载…",
        Modifier.fillMaxWidth(), selected = true, enabled = ready) { toggle() }
}
