package top.ihomy.app.nativeclient.features.settings

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.LocalPalette

/** 选区以方向已校正的图片像素为单位，窗口旋转或分屏改变的只有显示比例。 */
internal data class AvatarCrop(val left: Float, val top: Float, val side: Float) {
    val centerX get() = left + side / 2f
    val centerY get() = top + side / 2f
}

internal fun avatarCrop(
    width: Int,
    height: Int,
    zoom: Float,
    centerX: Float = width / 2f,
    centerY: Float = height / 2f,
): AvatarCrop {
    require(width > 0 && height > 0)
    val side = (minOf(width, height) * zoom.coerceIn(.2f, 1f)).roundToInt().coerceAtLeast(1).toFloat()
    return AvatarCrop(
        (centerX - side / 2f).coerceIn(0f, width - side),
        (centerY - side / 2f).coerceIn(0f, height - side),
        side,
    )
}

// 预览与导出共用一张受限的 sRGB 软件位图，不把相机原图读进 ByteArray。
internal fun avatarDecodeSize(width: Int, height: Int): Pair<Int, Int> {
    require(width > 0 && height > 0)
    val scale = minOf(1.0, 3072.0 / maxOf(width, height), sqrt(3_200_000.0 / (width.toDouble() * height)))
    return (width * scale).toInt().coerceAtLeast(1) to (height * scale).toInt().coerceAtLeast(1)
}

private fun decodeAvatar(resolver: ContentResolver, uri: Uri): Bitmap {
    require(uri.scheme == ContentResolver.SCHEME_CONTENT)
    // ImageDecoder 从文件头读取 EXIF 旋转和镜像，目标尺寸为应用方向后的宽高。
    return ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
        val (width, height) = avatarDecodeSize(info.size.width, info.size.height)
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
        decoder.setTargetSize(width, height)
    }
}

private fun exportAvatar(source: Bitmap, crop: AvatarCrop): ByteArray {
    val output = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
    try {
        val scale = 256f / crop.side
        val dst = RectF(
            -crop.left * scale, -crop.top * scale,
            (source.width - crop.left) * scale, (source.height - crop.top) * scale,
        )
        android.graphics.Canvas(output).drawBitmap(source, null, dst, Paint(Paint.FILTER_BITMAP_FLAG))
        return ByteArrayOutputStream().use {
            check(output.compress(Bitmap.CompressFormat.PNG, 100, it))
            it.toByteArray()
        }
    } finally {
        output.recycle()
    }
}

@Composable
internal fun ProfileAvatarCropper(
    uri: Uri,
    onDismiss: () -> Unit,
    onConfirmed: suspend (ByteArray) -> Boolean,
) {
    val t = rememberSettingsLanguage()
    val palette = LocalPalette.current
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    // 预览不落盘，关闭时随组合释放引用。不能主动 recycle 仍可能被渲染线程使用的位图。
    var image by remember(uri) { mutableStateOf<Bitmap?>(null) }
    var loadFailed by remember(uri) { mutableStateOf(false) }
    var submitting by remember(uri) { mutableStateOf(false) }
    var submitFailed by remember(uri) { mutableStateOf(false) }
    var zoom by remember(uri) { mutableStateOf(1f) }
    var selection by remember(uri) { mutableStateOf<AvatarCrop?>(null) }

    LaunchedEffect(uri) {
        try {
            val bitmap = withContext(Dispatchers.IO) { decodeAvatar(resolver, uri) }
            selection = avatarCrop(bitmap.width, bitmap.height, 1f)
            image = bitmap
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            loadFailed = true
        } catch (_: OutOfMemoryError) {
            loadFailed = true
        }
    }

    val source = image
    val frame = selection
    fun adjust(x: Float, y: Float, size: Float = zoom) {
        if (source == null || submitting) return
        zoom = (size * 20).roundToInt().coerceIn(4, 20) / 20f
        selection = avatarCrop(source.width, source.height, zoom, x, y)
    }

    fun resize(value: Float) {
        val current = selection ?: return
        adjust(current.centerX, current.centerY, value)
    }

    EpDialog(
        title = t("裁剪头像", "Crop photo"),
        width = 500.dp,
        showClose = !submitting,
        onDismiss = { if (!submitting) onDismiss() },
        footer = {
            EpButton(
                text = t("取消", "Cancel"),
                dialog = true,
                enabled = !submitting,
                onClick = { if (!submitting) onDismiss() },
            )
            EpButton(
                text = t("确定", "Confirm"),
                kind = EpButtonKind.Primary,
                dialog = true,
                loading = submitting,
                enabled = !submitting && source != null && frame != null,
                onClick = {
                    val selected = selection
                    if (source != null && selected != null && !submitting) {
                        submitting = true
                        submitFailed = false
                        scope.launch {
                            try {
                                val png = withContext(Dispatchers.Default) { exportAvatar(source, selected) }
                                if (onConfirmed(png)) onDismiss() else submitFailed = true
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                submitFailed = true
                            } catch (_: OutOfMemoryError) {
                                submitFailed = true
                            } finally {
                                submitting = false
                            }
                        }
                    }
                },
            )
        },
    ) {
        if (source == null || frame == null) {
            HintText(
                if (loadFailed) t("图片无法读取，请重新选图。", "Could not read the image. Choose a different photo.")
                else t("正在读取图片…", "Loading photo…"),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            return@EpDialog
        }
        AvatarCropPreview(
            source, frame, !submitting,
            move = { x, y -> adjust(x, y) },
            wheel = { delta -> resize(zoom + delta) },
        )
        val sizeLabel = t("选区大小", "Crop size")
        val percent = (zoom * 100).roundToInt().toString() + "%"
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(sizeLabel, color = palette.text2, fontSize = 13.sp)
            Slider(
                value = zoom,
                onValueChange = { resize(it) },
                valueRange = .2f..1f,
                steps = 15,
                enabled = !submitting,
                modifier = Modifier.weight(1f).semantics {
                    contentDescription = sizeLabel
                    stateDescription = percent
                },
                colors = SliderDefaults.colors(
                    thumbColor = palette.brand,
                    activeTrackColor = palette.brand,
                    inactiveTrackColor = palette.border,
                ),
            )
            Text(percent, color = palette.text2, fontSize = 13.sp)
        }
        HintText(
            when {
                submitting -> t("正在处理并上传头像…", "Processing and uploading photo…")
                submitFailed -> t("头像处理或上传失败，请重试。", "Could not process or upload this photo. Try again.")
                else -> t("拖动选框调整位置，滑动调节大小。", "Drag the square to move it. Use the slider to resize it.")
            },
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
}

@Composable
private fun AvatarCropPreview(
    bitmap: Bitmap,
    frame: AvatarCrop,
    enabled: Boolean,
    move: (Float, Float) -> Unit,
    wheel: (Float) -> Unit,
) {
    val t = rememberSettingsLanguage()
    val palette = LocalPalette.current
    val current by rememberUpdatedState(frame)
    val onMove by rememberUpdatedState(move)
    val onWheel by rememberUpdatedState(wheel)
    val limit = (LocalConfiguration.current.screenHeightDp.dp * .42f).coerceIn(120.dp, 360.dp)
    val aspect = bitmap.width.toFloat() / bitmap.height
    val step = (frame.side / 10f).coerceAtLeast(1f)
    val xPercent = (frame.centerX / bitmap.width * 100).roundToInt()
    val yPercent = (frame.centerY / bitmap.height * 100).roundToInt()
    val actions = if (!enabled) emptyList() else listOf(
        CustomAccessibilityAction(t("左移", "Move left")) { move(frame.centerX - step, frame.centerY); true },
        CustomAccessibilityAction(t("右移", "Move right")) { move(frame.centerX + step, frame.centerY); true },
        CustomAccessibilityAction(t("上移", "Move up")) { move(frame.centerX, frame.centerY - step); true },
        CustomAccessibilityAction(t("下移", "Move down")) { move(frame.centerX, frame.centerY + step); true },
        CustomAccessibilityAction(t("居中", "Center")) { move(bitmap.width / 2f, bitmap.height / 2f); true },
    )
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val width = minOf(maxWidth, limit * aspect, bitmap.width.dp)
        val height = width / aspect
        Box(
            Modifier.size(width.coerceAtLeast(1.dp), height.coerceAtLeast(1.dp))
                .clipToBounds()
                .background(palette.card2)
                .semantics {
                    contentDescription = t("移动头像选区", "Move crop area")
                    stateDescription = t("中心横向 $xPercent%，纵向 $yPercent%", "Center X $xPercent%, Y $yPercent%")
                    customActions = actions
                }
                .pointerInput(bitmap, enabled) {
                    if (!enabled) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val sx = bitmap.width.toFloat() / size.width
                        val sy = bitmap.height.toFloat() / size.height
                        val start = current
                        if (down.position.x * sx !in start.left..(start.left + start.side) ||
                            down.position.y * sy !in start.top..(start.top + start.side)
                        ) return@awaitEachGesture
                        down.consume()
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            val delta = change.position - down.position
                            onMove(start.centerX + delta.x * sx, start.centerY + delta.y * sy)
                            change.consume()
                        }
                    }
                }
                .pointerInput(bitmap, enabled) {
                    if (!enabled) return@pointerInput
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.type != PointerEventType.Scroll) continue
                            val scroll = event.changes.firstOrNull() ?: continue
                            if (scroll.scrollDelta.y != 0f) {
                                onWheel(if (scroll.scrollDelta.y < 0f) .05f else -.05f)
                                scroll.consume()
                            }
                        }
                    }
                },
        ) {
            Image(
                bitmap = remember(bitmap) { bitmap.asImageBitmap() },
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.FillBounds,
            )
            Canvas(Modifier.fillMaxSize()) {
                val sx = size.width / bitmap.width
                val sy = size.height / bitmap.height
                val x = frame.left * sx
                val y = frame.top * sy
                val w = frame.side * sx
                val h = frame.side * sy
                val shade = Color.Black.copy(alpha = .5f)
                drawRect(shade, Offset.Zero, Size(size.width, y))
                drawRect(shade, Offset(0f, y + h), Size(size.width, (size.height - y - h).coerceAtLeast(0f)))
                drawRect(shade, Offset(0f, y), Size(x, h))
                drawRect(shade, Offset(x + w, y), Size((size.width - x - w).coerceAtLeast(0f), h))
                val grid = Color.White.copy(alpha = .55f)
                for (i in 1..2) {
                    val dx = x + w * i / 3f
                    val dy = y + h * i / 3f
                    drawLine(grid, Offset(dx, y), Offset(dx, y + h), 1.dp.toPx())
                    drawLine(grid, Offset(x, dy), Offset(x + w, dy), 1.dp.toPx())
                }
                drawRect(shade, Offset(x, y), Size(w, h), style = Stroke(3.dp.toPx()))
                drawRect(Color.White, Offset(x, y), Size(w, h), style = Stroke(2.dp.toPx()))
            }
        }
    }
}
