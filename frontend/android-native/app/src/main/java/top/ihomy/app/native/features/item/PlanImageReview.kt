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

internal fun PlanImageSource.render(page: Int, degrees: Int, destination: File) {
    val image = bitmap(page, degrees, 3200)
    try {
        destination.outputStream().use { check(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    } finally {
        image.recycle()
    }
}

@Composable
internal fun PlanImageReview(source: PlanImageSource, title: String, saving: Boolean,
                             onDismiss: () -> Unit, onSave: (Int, Int) -> Unit) {
    var page by remember(source) { mutableStateOf("1") }
    var degrees by remember(source) { mutableIntStateOf(0) }
    val selected = page.toIntOrNull()?.takeIf { it in 1..max(1, source.pages) }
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
                if (selected != null && preview != null) onSave(selected, degrees)
                else context.itemToast("请先选择有效页面")
            }, dialog = true, kind = EpButtonKind.Primary, enabled = preview != null && !saving)
        }) {
            PlanNote("$title · ${source.floor}F   只替换底图，房间和物品不动")
            preview?.let { Image(it.asImageBitmap(), "底图预览", Modifier.fillMaxWidth().height(192.dp)) }
                ?: PlanNote(error ?: if (selected == null) "请输入有效页码" else "正在生成预览…")
            if (!saving) {
                EpButton("顺时针旋转 90°", { degrees = (degrees + 90) % 360 })
                if (source.pages > 1) PlanNumber("页码（共 ${source.pages} 页）", page) { page = it.filter(Char::isDigit).take(6) }
            }
        }
    }
}
