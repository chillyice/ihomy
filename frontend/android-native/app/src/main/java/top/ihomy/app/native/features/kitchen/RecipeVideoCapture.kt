package top.ihomy.app.nativeclient.features.kitchen

import android.graphics.SurfaceTexture
import android.os.SystemClock
import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.io.File
import kotlinx.coroutines.delay
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.LocalPalette

/** 拍摄、回看、重录都留在当前步骤。确认之前原片只在应用缓存里。 */
@Composable
internal fun RecipeVideoCapture(busy: Boolean, retry: Boolean, onReset: () -> Unit, onAccept: (File) -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val palette = LocalPalette.current
    val height = (LocalConfiguration.current.screenHeightDp * 0.41f).coerceIn(108f, 340f).dp
    var foreground by remember { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    var preview by remember { mutableStateOf<File?>(null) }
    var failed by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf(ClipStatus.OPENING) }
    var camera by remember { mutableStateOf<RecipeCamera?>(null) }
    var elapsed by remember { mutableIntStateOf(0) }

    fun stop() {
        if (status != ClipStatus.RECORDING && status != ClipStatus.STARTING) return
        status = ClipStatus.FINISHING
        camera?.finish()
    }

    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) foreground = true
            if (event == Lifecycle.Event.ON_PAUSE) {
                foreground = false
                stop()
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            preview?.delete()
        }
    }

    LaunchedEffect(status) {
        if (status == ClipStatus.RECORDING) {
            val start = SystemClock.elapsedRealtime()
            while (status == ClipStatus.RECORDING) {
                elapsed = ((SystemClock.elapsedRealtime() - start) / 1000).toInt().coerceAtMost(120)
                delay(250)
            }
        }
    }

    fun reset() {
        preview?.delete()
        preview = null
        elapsed = 0
        failed = false
        status = ClipStatus.OPENING
        onReset()
    }

    val file = preview
    when {
        file != null -> {
            RecipePlayback(file.path, video = true, local = true, autoPlay = false, height = height)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EpButton("重录", { reset() }, Modifier.weight(1f), dialog = true, enabled = !busy)
                EpButton(if (retry) "重新上传" else "使用这段", { onAccept(file) }, Modifier.weight(1f),
                    EpButtonKind.Primary, dialog = true, enabled = !busy)
            }
        }
        failed -> {
            Text("没有录到视频，请重试，或返回从相册选择。", color = palette.danger)
            EpButton("重试", { reset() }, Modifier.fillMaxWidth(), dialog = true)
        }
        foreground || status == ClipStatus.FINISHING -> {
            val session = remember {
                RecipeCamera(context, onStatus = {
                    if (status != ClipStatus.FINISHING) status = it
                }, onResult = { clip ->
                    preview = clip
                    failed = clip == null
                    status = ClipStatus.OPENING
                })
            }
            DisposableEffect(session) {
                camera = session
                onDispose {
                    session.close()
                    camera = null
                    status = ClipStatus.OPENING
                }
            }
            AndroidView(
                factory = { ctx ->
                    TextureView(ctx).apply {
                        keepScreenOn = true
                        surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                            override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                                session.open(surface, this@apply)
                            }
                            override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
                                session.fit(this@apply)
                            }
                            override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                                session.finish()
                                return true
                            }
                            override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(12.dp)).background(palette.bg),
            )
            val recording = status == ClipStatus.RECORDING
            val label = when (status) {
                ClipStatus.OPENING -> "正在打开相机…"
                ClipStatus.READY -> "开始录制 · 最长 2 分钟"
                ClipStatus.STARTING -> "准备录制…"
                ClipStatus.RECORDING -> "停止录制 · ${stepClock(elapsed)}"
                ClipStatus.FINISHING -> "正在保存…"
            }
            EpButton(
                label, onClick = {
                    if (recording) stop()
                    else if (status == ClipStatus.READY) {
                        status = ClipStatus.STARTING
                        session.start()
                    }
                },
                modifier = Modifier.fillMaxWidth(), kind = if (recording) EpButtonKind.Danger else EpButtonKind.Primary,
                dialog = true, enabled = !busy && (recording || status == ClipStatus.READY),
            )
        }
    }
}
