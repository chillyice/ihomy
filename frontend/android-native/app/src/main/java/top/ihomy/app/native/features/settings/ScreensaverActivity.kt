package top.ihomy.app.nativeclient.features.settings

import android.os.SystemClock
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first

/** 由 Activity 的 onUserInteraction 通知。只更新时间戳，避免滑动过程中频繁重组。 */
internal object ScreensaverActivity {
    private val lastInput = MutableStateFlow(0L)

    fun touch() {
        lastInput.value = SystemClock.elapsedRealtime()
    }

    fun remaining(start: Long, minutes: Int): Long =
        screensaverDelay(start, lastInput.value, SystemClock.elapsedRealtime(), minutes)

    /** 亮灯时只在到期点重算一次，熄灯后才订阅下一次操作。 */
    suspend fun watchLampIdle(minutes: Int, onIdle: (Boolean) -> Unit) {
        val start = SystemClock.elapsedRealtime()
        while (true) {
            val stamp = lastInput.value
            val remaining = lampIdleDelay(start, stamp, SystemClock.elapsedRealtime(), minutes)
            if (remaining > 0) {
                delay(remaining)
                continue
            }
            onIdle(true)
            lastInput.first { it > stamp }
            onIdle(false)
        }
    }
}

internal fun lampIdleDelay(start: Long, lastInput: Long, now: Long, minutes: Int): Long =
    (minutes.coerceIn(1, 120) * 60_000L - (now - maxOf(start, lastInput)).coerceAtLeast(0L)).coerceAtLeast(0L)

internal fun screensaverDelay(start: Long, lastInput: Long, now: Long, minutes: Int): Long =
    (minutes.coerceIn(1, 30) * 60_000L - (now - maxOf(start, lastInput)).coerceAtLeast(0L)).coerceAtLeast(0L)

// 对齐 Web quietContentRoute。阅读正文、观看影片和沉浸内容都不叠光影或自动屏保。
private val readerPage = Regex("/library/[^/]+/read")
private val articlePage = Regex("/(?:blog|kitchen/recipe)/(?!edit$|new$)[^/]+")

internal fun quietContentRoute(path: String): Boolean {
    if (path == "/tools/gba" || path == "/chat" || path == "/vault" || path == "/wallpaper") return true
    if (path.startsWith("/games/") || path.startsWith("/cinema/") || path.startsWith("/diary/book/") ||
        path.startsWith("/tools/gba/") || path.startsWith("/library/read/") || path.startsWith("/chat/")) return true
    return readerPage.matches(path) || articlePage.matches(path)
}

// 编辑中的表单和待发送的分享需要阻止自动屏保，仍应保留用户开启的光影。
internal fun protectedStandbyRoute(raw: String): Boolean {
    val path = raw.substringBefore('?').substringBefore('#').trimEnd('/')
    if (quietContentRoute(path) || path == "/share" || path.startsWith("/tools/mindmap/")) return true
    return path.split('/').any { it == "edit" || it == "new" }
}

@Composable
internal fun ScreensaverTimer(minutes: Int, content: @Composable (dismiss: () -> Unit) -> Unit) {
    val owner = LocalLifecycleOwner.current
    var resumed by remember(owner) { mutableStateOf(owner.lifecycle.currentState == Lifecycle.State.RESUMED) }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, _ ->
            resumed = owner.lifecycle.currentState == Lifecycle.State.RESUMED
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    if (!resumed) return
    var visible by remember { mutableStateOf(false) }
    if (visible) {
        content { visible = false }
        return
    }
    // 弹窗会令宿主窗口失焦。回到前台、关闭弹窗和收起输入法都从零计时。
    if (!LocalWindowInfo.current.isWindowFocused || WindowInsets.ime.getBottom(LocalDensity.current) > 0) return
    LaunchedEffect(minutes) {
        val start = SystemClock.elapsedRealtime()
        while (true) {
            val remaining = ScreensaverActivity.remaining(start, minutes)
            if (remaining == 0L) break
            delay(remaining)
        }
        visible = true
    }
}

/** 自动屏保和预览均使用同一透明窗口，唤醒渐变可以完整露出下层页面。 */
@Composable
internal fun ScreensaverWindow(onWake: () -> Unit, content: @Composable () -> Unit) {
    Dialog(onDismissRequest = onWake, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { window?.setDimAmount(0f) }
        val focus = remember { FocusRequester() }
        val wake by rememberUpdatedState(onWake)
        Box(
            Modifier.fillMaxSize()
                .focusRequester(focus)
                .onPreviewKeyEvent {
                    if (it.type == KeyEventType.KeyDown) wake()
                    true
                }
                .focusable()
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.type == PointerEventType.Move || event.type == PointerEventType.Scroll) wake()
                        }
                    }
                },
        ) { content() }
        LaunchedEffect(Unit) { focus.requestFocus() }
    }
}
