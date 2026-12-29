package top.ihomy.app.nativeclient.features.item

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.Alignment
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import top.ihomy.app.nativeclient.core.design.*
import java.io.File
import kotlin.math.*

/** 文件选择和确认相隔的时间内，目标楼层、旧底图与缩放保持不变。 */
internal data class PlanImageSource(
    val file: File,
    val pages: Int,
    val houseId: Long,
    val floor: Int,
)

private inline fun <T> File.openPdf(read: (PdfRenderer) -> T): T =
    ParcelFileDescriptor.open(this, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
        PdfRenderer(fd).use(read)
    }

private fun File.imageSize() = BitmapFactory.Options().also {
    it.inJustDecodeBounds = true
    BitmapFactory.decodeFile(absolutePath, it)
    require(it.outWidth > 0 && it.outHeight > 0 && it.outMimeType in setOf("image/jpeg", "image/png", "image/webp")) {
        "请选择 JPG、PNG、WebP 图片或 PDF"
    }
}

internal fun readPlanImage(context: Context, uri: Uri, houseId: Long, floor: Int): PlanImageSource {
    val file = File.createTempFile("plan_", ".source", context.cacheDir)
    try {
        val input = context.contentResolver.openInputStream(uri) ?: error("无法读取文件")
        input.use { stream ->
            file.outputStream().use { out ->
                val buffer = ByteArray(16384)
                var size = 0L
                while (true) {
                    val n = stream.read(buffer)
                    if (n <= 0) break
                    size += n
                    require(size <= 50L * 1024 * 1024) { "底图文件不能超过 50 MB" }
                    out.write(buffer, 0, n)
                }
            }
        }
        val header = ByteArray(5)
        file.inputStream().use { it.read(header) }
        val count = if (String(header, Charsets.US_ASCII).startsWith("%PDF")) {
            file.openPdf { it.pageCount.also { n -> require(n > 0) { "PDF 没有页面" } } }
        } else {
            file.imageSize()
            0
        }
        return PlanImageSource(file, count, houseId, floor)
    } catch (e: Exception) {
        file.delete()
        throw e
    }
}

private fun PlanImageSource.bitmap(page: Int, degrees: Int, limit: Int): Bitmap {
    val original = if (pages > 0) file.openPdf { doc ->
        doc.openPage(page - 1).use { p ->
            val w = p.width.coerceAtLeast(1)
            val h = p.height.coerceAtLeast(1)
            val k = min(2.0, limit.toDouble() / max(w, h))
            Bitmap.createBitmap(max(1, (k*w).roundToInt()), max(1, (k*h).roundToInt()), Bitmap.Config.ARGB_8888).also {
                it.eraseColor(Color.WHITE)
                p.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            }
        }
    } else {
        val opts = file.imageSize()
        var sample = 1
        while (max(opts.outWidth, opts.outHeight) / sample > limit) sample *= 2
        BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: error("图片无法解码")
    }
    if (degrees == 0) return original
    val matrix = Matrix().apply { postRotate(degrees.toFloat()) }
    return Bitmap.createBitmap(original, 0, 0, original.width, original.height, matrix, true).also {
        if (it !== original) original.recycle()
    }
}

internal fun PlanImageSource.render(page: Int, degrees: Int, destination: File, crop: PlanPageCrop = PlanPageCrop()) {
    val image = bitmap(page, degrees, 3200)
    try {
        val x = (crop.x*image.width).roundToInt().coerceIn(0,image.width-1)
        val y = (crop.y*image.height).roundToInt().coerceIn(0,image.height-1)
        val right = ((crop.x+crop.width)*image.width).roundToInt().coerceIn(x+1,image.width)
        val bottom = ((crop.y+crop.height)*image.height).roundToInt().coerceIn(y+1,image.height)
        val selected = Bitmap.createBitmap(image,x,y,right-x,bottom-y)
        try { destination.outputStream().use { check(selected.compress(Bitmap.CompressFormat.PNG, 100, it)) } }
        finally { if (selected !== image) selected.recycle() }
    } finally {
        image.recycle()
    }
}

@Composable
internal fun PlanImageReview(source: PlanImageSource, title: String, saving: Boolean,
                             onDismiss: () -> Unit, onSave: (Int, Int, PlanPageCrop) -> Unit) {
    var page by remember(source) { mutableStateOf("1") }
    var degrees by remember(source) { mutableIntStateOf(0) }
    val selected = page.toIntOrNull()?.takeIf { it in 1..max(1, source.pages) }
    var crop by remember(source,selected) { mutableStateOf(PlanPageCrop()) }
    val context = LocalContext.current
    DisposableEffect(source) { onDispose { source.file.delete() } }
    key(source) {
        var preview by remember(selected, degrees) { mutableStateOf<Bitmap?>(null) }
        var error by remember(selected, degrees) { mutableStateOf<String?>(null) }
        LaunchedEffect(selected, degrees) {
            if (selected == null) return@LaunchedEffect
            try {
                preview = withContext(Dispatchers.IO) { source.bitmap(selected, degrees, 860) }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (e: Exception) {
                error = "无法预览，请选择其他页面或文件"
            }
        }
        EpDialog(title = "预览底图", width = 428.dp, onDismiss = { if (!saving) onDismiss() }, footer = {
            EpButton("取消", onClick = onDismiss, enabled = !saving, dialog = true)
            EpButton(if (saving) "正在上传…" else "使用此页", {
                if (selected != null && preview != null) onSave(selected, degrees, crop)
                else context.itemToast("请先选择有效页面")
            }, dialog = true, kind = EpButtonKind.Primary, enabled = preview != null && !saving)
        }) {
            PlanNote("$title · ${source.floor}F   只替换底图，房间和物品不动")
            preview?.let { image -> PlanPageSelector(image, crop, !saving) { crop = it } }
                ?: PlanNote(error ?: if (selected == null) "请输入有效页码" else "正在生成预览…")
            if (!saving) {
                PlanNote("拖动四角裁切，框内拖动，双指缩放。")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    EpButton("转 90°", { crop = crop.turned(); degrees = (degrees + 90) % 360 })
                    EpButton("缩小选框", { crop = crop.adjust(Offset.Zero,.85f) })
                    EpButton("整页", { crop = PlanPageCrop() })
                }
                if (source.pages > 1) PlanNumber("页码（共 ${source.pages} 页）", page) { page = it.filter(Char::isDigit).take(6) }
            }
        }
    }
}

/** 裁切值与预览分辨率无关，每次只处理当前页，保存时按原图像素取整。 */
internal data class PlanPageCrop(val x: Float = 0f, val y: Float = 0f, val width: Float = 1f, val height: Float = 1f) {
    fun turned() = PlanPageCrop(1f-y-height,x,height,width)

    fun adjust(delta: Offset, factor: Float = 1f, sx: Int = 0, sy: Int = 0): PlanPageCrop {
        if (sx != 0 && sy != 0) {
            val left = if (sx < 0) (x+delta.x).coerceIn(0f,max(0f,x+width-.04f)) else x
            val top = if (sy < 0) (y+delta.y).coerceIn(0f,max(0f,y+height-.04f)) else y
            val right = if (sx > 0) (x+width+delta.x).coerceIn(min(x+.04f,1f),1f) else x+width
            val bottom = if (sy > 0) (y+height+delta.y).coerceIn(min(y+.04f,1f),1f) else y+height
            return PlanPageCrop(left,top,right-left,bottom-top)
        }
        val w = (width*factor).coerceIn(.04f,1f)
        val h = (height*factor).coerceIn(.04f,1f)
        return PlanPageCrop((x+delta.x+(width-w)*.5f).coerceIn(0f,1f-w),
            (y+delta.y+(height-h)*.5f).coerceIn(0f,1f-h),w,h)
    }
}

@Composable
private fun PlanPageSelector(image: Bitmap, crop: PlanPageCrop, enabled: Boolean, update: (PlanPageCrop) -> Unit) {
    val ink = LocalPalette.current.brand
    val current by rememberUpdatedState(crop)
    val ratio = image.width.toFloat()/image.height
    BoxWithConstraints(Modifier.fillMaxWidth().height(198.dp),contentAlignment = Alignment.Center) {
        val width = minOf(maxWidth,maxHeight*ratio)
        Box(Modifier.width(width).height(width/ratio)) {
            Image(image.asImageBitmap(),"底图预览",Modifier.fillMaxSize())
            Canvas(Modifier.fillMaxSize().semantics { contentDescription = "裁切范围，拖动四角调整" }
                .pointerInput(image,enabled) {
                    if (!enabled || size.width == 0 || size.height == 0) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val start = current
                        var next = start
                        val cornerX = if (down.position.x < (start.x+start.width/2)*size.width) -1 else 1
                        val cornerY = if (down.position.y < (start.y+start.height/2)*size.height) -1 else 1
                        val dx = (start.x + if (cornerX == 1) start.width else 0f)*size.width - down.position.x
                        val dy = (start.y + if (cornerY == 1) start.height else 0f)*size.height - down.position.y
                        val corner = hypot(dx,dy) < 28.dp.toPx()
                        var pinch = false
                        do {
                            val event = awaitPointerEvent()
                            if (event.changes.count { it.pressed } > 1) pinch = true
                            val pan = event.calculatePan()
                            val shift = Offset(pan.x/size.width,pan.y/size.height)
                            val scale = event.calculateZoom().takeIf { it.isFinite() && it > 0 } ?: 1f
                            next = if (corner && !pinch) next.adjust(shift,1f,cornerX,cornerY)
                                else next.adjust(shift,1f/scale)
                            update(next)
                            event.changes.forEach { it.consume() }
                        } while (event.changes.any { it.pressed })
                    }
                }) {
                val left = crop.x*size.width
                val top = crop.y*size.height
                val w = crop.width*size.width
                val h = crop.height*size.height
                val shade = androidx.compose.ui.graphics.Color.Black.copy(alpha=.42f)
                drawRect(shade,Offset.Zero,Size(size.width,maxOf(0f,top)))
                drawRect(shade,Offset(0f,top+h),Size(size.width,maxOf(0f,size.height-top-h)))
                drawRect(shade,Offset(0f,top),Size(maxOf(0f,left),h))
                drawRect(shade,Offset(left+w,top),Size(maxOf(0f,size.width-left-w),h))
                drawRect(ink,Offset(left,top),Size(w,h),style=Stroke(2.dp.toPx()))
                for (x in listOf(left,left+w)) for (y in listOf(top,top+h))
                    drawCircle(ink,6.dp.toPx(),Offset(x,y))
            }
        }
    }
}
