package top.ihomy.app.nativeclient.features.main

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.models.HomeModule

internal fun opensMore(up: Float, sideways: Float, elapsedMs: Long): Boolean =
    up > abs(sideways) * 1.25f && (up >= 56f || (up >= 28f && elapsedMs in 1..180))

internal enum class PullPhase { Idle, Tracking, Open, Closing }

@Stable
internal class MorePullState {
    var phase by mutableStateOf(PullPhase.Idle)
    var lift by mutableFloatStateOf(0f)
    fun close() { if (phase != PullPhase.Idle) phase = PullPhase.Closing }
}

// 触点离开底栏仍接收事件，只有锁定上滑方向后才消费。长按不与拖动同时生效。
internal fun Modifier.homePull(
    state: MorePullState,
    onTap: () -> Unit,
    onHold: () -> Unit,
) = pointerInput(state) {
    awaitEachGesture {
        val down = awaitFirstDown()
        if (state.phase != PullPhase.Idle) return@awaitEachGesture
        var waiting = true
        try {
            withTimeoutOrNull(550L) {
                while (true) {
                    val change = awaitPointerEvent().changes.singleOrNull()
                    if (change == null || change.id != down.id || change.isConsumed) {
                        waiting = false
                        break
                    }
                    val delta = change.position - down.position
                    if (delta.getDistance() >= 9.dp.toPx()) {
                        waiting = false
                        if (-delta.y > abs(delta.x) * 1.25f && change.pressed) {
                            change.consume()
                            state.lift = -delta.y
                            state.phase = PullPhase.Tracking
                        }
                        break
                    }
                    if (!change.pressed) {
                        waiting = false
                        change.consume()
                        onTap()
                        break
                    }
                }
            }
            if (waiting) onHold()
            while (state.phase == PullPhase.Tracking) {
                val change = awaitPointerEvent().changes.singleOrNull() ?: break
                if (change.id != down.id || change.isConsumed) break
                val delta = change.position - down.position
                change.consume()
                state.lift = (-delta.y).coerceAtLeast(0f)
                if (!change.pressed) {
                    if (opensMore(-delta.y / density, delta.x / density, change.uptimeMillis - down.uptimeMillis)) {
                        state.phase = PullPhase.Open
                    }
                    break
                }
            }
        } finally {
            if (state.phase == PullPhase.Tracking) state.close()
        }
    }
}

@Composable
internal fun MorePullPanel(
    state: MorePullState,
    modules: List<HomeModule>,
    hasOps: Boolean,
    openWeb: (String, String) -> Unit,
) {
    if (state.phase == PullPhase.Idle) return
    val palette = LocalPalette.current
    val density = LocalDensity.current
    BackHandler { state.close() }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val height = maxHeight * 0.88f
        val extent = with(density) { height.toPx() }
        var dragging by remember { mutableStateOf(false) }
        val open = state.phase == PullPhase.Open
        LaunchedEffect(state.phase, extent, dragging) {
            if (dragging || state.phase == PullPhase.Tracking) return@LaunchedEffect
            animate(state.lift, if (open) extent else 0f, animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 520f,
            )) { value, _ -> state.lift = value }
            if (!open) state.phase = PullPhase.Idle
        }
        Box(Modifier.fillMaxSize()
            .graphicsLayer { alpha = (state.lift / extent).coerceIn(0f, 1f) }
            .background(Color.Black.copy(alpha = 0.32f))
            .clickable(onClickLabel = "关闭", onClick = state::close))
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(height)
            .graphicsLayer { translationY = (extent - state.lift).coerceAtLeast(0f) }
            .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
            .background(palette.bg)
            .semantics { paneTitle = "更多" }
            .navigationBarsPadding()) {
            Box(Modifier.fillMaxWidth().height(44.dp)
                .draggable(
                    state = rememberDraggableState { dy -> state.lift = (state.lift - dy).coerceIn(0f, extent) },
                    orientation = Orientation.Vertical,
                    enabled = open,
                    onDragStarted = { dragging = true },
                    onDragStopped = { velocity ->
                        if (state.lift < extent * 0.78f || velocity > 800f * density.density) state.close()
                        dragging = false
                    },
                )) {
                Text("更多", color = palette.text, modifier = Modifier.align(Alignment.CenterStart).padding(start = 16.dp))
                Box(Modifier.align(Alignment.Center).size(36.dp, 4.dp)
                    .background(palette.text2.copy(alpha = 0.35f), RoundedCornerShape(4.dp)))
                TextButton(onClick = state::close, modifier = Modifier.align(Alignment.CenterEnd)) { Text("关闭") }
            }
            MobileMoreScreen(modules, hasOps, onPickPath = { path, title ->
                if (open) {
                    state.close()
                    openWeb(path, title)
                }
            }, inPanel = true)
        }
    }
}
