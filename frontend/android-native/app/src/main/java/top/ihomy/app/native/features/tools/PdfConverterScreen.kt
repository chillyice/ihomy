package top.ihomy.app.nativeclient.features.tools

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpCard
import top.ihomy.app.nativeclient.core.design.EpGlyph
import top.ihomy.app.nativeclient.core.design.EpGlyphIcon
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.EpProgressBar
import top.ihomy.app.nativeclient.core.design.EpScaffold
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.SectionLabel
import top.ihomy.app.nativeclient.core.design.EpSegmented
import top.ihomy.app.nativeclient.core.design.ToolbarLeft
import top.ihomy.app.nativeclient.core.design.ToolbarRight
import top.ihomy.app.nativeclient.core.design.WebToolbar
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.math.BigDecimal
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.zip.CRC32
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/*
 * PDF 转换原生页:对齐 Web `PdfConverter.vue` 与 `utils/pdfTools.js`。
 * PDF → 图片用系统 PdfRenderer;图片 → PDF 用与 Web 相同的最小 PDF 1.4 写入;
 * PDF → 文本在 Android 15(API 35)及以上用 PdfRenderer.Page.getTextContents(),
 * 更低版本用 PDFBox-Android 逐页取文字;两者都只在本机处理。
 */

private const val PDF_MAX_IMAGE_PAGES = 200
private const val PDF_MAX_IMAGES = 100
private const val PDF_MAX_SIDE = 12000
private const val PDF_MAX_RENDER_PIXELS = 12_000_000L

private data class PdfLoaded(
    val cacheFile: File,
    val name: String,
    val size: Long,
    val pages: Int,
    val thumb: ImageBitmap?,
)

private data class PdfImageResult(
    val page: Int,
    val ext: String,
    val file: File,
    val thumb: ImageBitmap?,
)

private data class PdfTextPage(val page: Int, val text: String)

private data class PdfPickedImage(
    val id: Long,
    val uri: Uri,
    val name: String,
)

private data class PdfNormalizedImage(
    val data: ByteArray,
    val width: Int,
    val height: Int,
)

private class PdfEncryptedException : Exception()

private fun pdfParsePageRange(input: String, total: Int): List<Int>? {
    val raw = input.trim()
    if (raw.isEmpty()) return if (total <= 0) null else (1..total).toList()
    val pages = sortedSetOf<Int>()
    for (part in raw.split(',', '，')) {
        val piece = part.trim()
        if (piece.isEmpty()) continue
        val m = Regex("^(\\d+)(?:\\s*-\\s*(\\d*))?$").matchEntire(piece) ?: return null
        val from = m.groupValues[1].toLongOrNull()?.takeIf { it <= Int.MAX_VALUE }?.toInt() ?: return null
        val g2 = m.groups[2]
        val to = when {
            g2 == null -> from
            g2.value.isEmpty() -> total
            else -> g2.value.toLongOrNull()?.takeIf { it <= Int.MAX_VALUE }?.toInt() ?: return null
        }
        if (from < 1 || to < 1 || from > total || to > total || from > to) return null
        for (i in from..to) pages.add(i)
    }
    if (pages.isEmpty()) return null
    return pages.toList()
}

private fun pdfReadBytes(context: Context, uri: Uri): ByteArray? = readToolUriBytes(context, uri)

private fun pdfRenderThumb(file: File, maxDim: Int = 360): ImageBitmap? {
    return try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxDim) sample *= 2
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bmp = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
        bmp.asImageBitmap()
    } catch (_: Throwable) {
        null
    }
}

private fun pdfOpenRenderer(file: File): Pair<ParcelFileDescriptor, PdfRenderer> {
    val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    return try {
        pfd to PdfRenderer(pfd)
    } catch (e: SecurityException) {
        runCatching { pfd.close() }
        throw PdfEncryptedException()
    } catch (e: Throwable) {
        runCatching { pfd.close() }
        throw e
    }
}

private fun pdfLoadDocument(context: Context, cacheFile: File, name: String, size: Long, bytes: ByteArray): PdfLoaded {
    cacheFile.parentFile?.mkdirs()
    FileOutputStream(cacheFile).use { out ->
        out.write(bytes)
        out.flush()
    }
    val (pfd, renderer) = pdfOpenRenderer(cacheFile)
    try {
        val count = renderer.pageCount
        if (count <= 0) throw IllegalStateException("empty pdf")
        var thumb: ImageBitmap? = null
        val page = renderer.openPage(0)
        try {
            val bw = max(1, floor(page.width * 0.5).toInt())
            val bh = max(1, floor(page.height * 0.5).toInt())
            val bitmap = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(android.graphics.Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
            thumb = bitmap.asImageBitmap()
        } catch (_: Throwable) {
            thumb = null
        } finally {
            runCatching { page.close() }
        }
        return PdfLoaded(cacheFile = cacheFile, name = name, size = size, pages = count, thumb = thumb)
    } finally {
        runCatching { renderer.close() }
        runCatching { pfd.close() }
    }
}

private fun pdfRenderPageToFile(
    source: File,
    pageIndex: Int,
    scale: Double,
    png: Boolean,
    outFile: File,
): PdfImageResult {
    val (pfd, renderer) = pdfOpenRenderer(source)
    try {
        val page = renderer.openPage(pageIndex)
        try {
            val baseW = page.width.toDouble() * scale
            val baseH = page.height.toDouble() * scale
            var fitScale = 1.0
            val side = max(baseW, baseH)
            if (side > PDF_MAX_SIDE) fitScale = PDF_MAX_SIDE / side
            var bw = max(1, floor(baseW * fitScale).toInt())
            var bh = max(1, floor(baseH * fitScale).toInt())
            val pixels = bw.toLong() * bh.toLong()
            if (pixels > PDF_MAX_RENDER_PIXELS) {
                val f = sqrt(PDF_MAX_RENDER_PIXELS.toDouble() / pixels.toDouble())
                bw = max(1, floor(bw * f).toInt())
                bh = max(1, floor(bh * f).toInt())
            }
            val bitmap = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
            try {
                if (!png) bitmap.eraseColor(android.graphics.Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                val out = ByteArrayOutputStream()
                if (png) {
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                } else {
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
                }
                val bytes = out.toByteArray()
                outFile.parentFile?.mkdirs()
                FileOutputStream(outFile).use { fos ->
                    fos.write(bytes)
                    fos.flush()
                }
            } finally {
                runCatching { bitmap.recycle() }
            }
        } finally {
            runCatching { page.close() }
        }
    } finally {
        runCatching { renderer.close() }
        runCatching { pfd.close() }
    }
    return PdfImageResult(
        page = pageIndex + 1,
        ext = if (png) "png" else "jpg",
        file = outFile,
        thumb = pdfRenderThumb(outFile),
    )
}

private fun pdfWriteLe16(out: ByteArrayOutputStream, v: Int) {
    out.write(v and 0xFF)
    out.write((v ushr 8) and 0xFF)
}

private fun pdfWriteLe32(out: ByteArrayOutputStream, v: Long) {
    out.write((v and 0xFF).toInt())
    out.write(((v ushr 8) and 0xFF).toInt())
    out.write(((v ushr 16) and 0xFF).toInt())
    out.write(((v ushr 24) and 0xFF).toInt())
}

private fun pdfCrc32(data: ByteArray): Long {
    val crc = CRC32()
    crc.update(data)
    return crc.value and 0xFFFFFFFFL
}

/** 与 Web `createZip` 相同的仅存储 ZIP(本地头 + 中央目录 + EOCD)。 */
private fun pdfBuildStoreZip(files: List<Pair<String, ByteArray>>, date: Date = Date()): ByteArray {
    val cal = Calendar.getInstance().apply { time = date }
    val year = max(1980, cal.get(Calendar.YEAR))
    val time = (cal.get(Calendar.HOUR_OF_DAY) shl 11) or
        (cal.get(Calendar.MINUTE) shl 5) or
        (cal.get(Calendar.SECOND) / 2)
    val dosDate = ((year - 1980) shl 9) or
        ((cal.get(Calendar.MONTH) + 1) shl 5) or
        cal.get(Calendar.DAY_OF_MONTH)

    val out = ByteArrayOutputStream()
    val central = ByteArrayOutputStream()
    var offset = 0L
    for ((name, data) in files) {
        val nameBytes = name.toByteArray(Charsets.UTF_8)
        val crc = pdfCrc32(data)
        val localSize = 30 + nameBytes.size
        pdfWriteLe32(out, 0x04034b50L)
        pdfWriteLe16(out, 20)
        pdfWriteLe16(out, 0x0800)
        pdfWriteLe16(out, 0)
        pdfWriteLe16(out, time)
        pdfWriteLe16(out, dosDate)
        pdfWriteLe32(out, crc)
        pdfWriteLe32(out, data.size.toLong())
        pdfWriteLe32(out, data.size.toLong())
        pdfWriteLe16(out, nameBytes.size)
        pdfWriteLe16(out, 0)
        out.write(nameBytes)
        out.write(data)

        pdfWriteLe32(central, 0x02014b50L)
        pdfWriteLe16(central, 20)
        pdfWriteLe16(central, 20)
        pdfWriteLe16(central, 0x0800)
        pdfWriteLe16(central, 0)
        pdfWriteLe16(central, time)
        pdfWriteLe16(central, dosDate)
        pdfWriteLe32(central, crc)
        pdfWriteLe32(central, data.size.toLong())
        pdfWriteLe32(central, data.size.toLong())
        pdfWriteLe16(central, nameBytes.size)
        pdfWriteLe16(central, 0)
        pdfWriteLe16(central, 0)
        pdfWriteLe16(central, 0)
        pdfWriteLe16(central, 0)
        pdfWriteLe32(central, 0)
        pdfWriteLe32(central, offset)
        central.write(nameBytes)

        offset += localSize.toLong() + data.size.toLong()
    }
    val centralBytes = central.toByteArray()
    out.write(centralBytes)
    pdfWriteLe32(out, 0x06054b50L)
    pdfWriteLe16(out, 0)
    pdfWriteLe16(out, 0)
    pdfWriteLe16(out, files.size)
    pdfWriteLe16(out, files.size)
    pdfWriteLe32(out, centralBytes.size.toLong())
    pdfWriteLe32(out, offset)
    pdfWriteLe16(out, 0)
    return out.toByteArray()
}

private fun pdfNum(v: Double): String {
    val r = Math.round(v * 100.0) / 100.0
    return BigDecimal.valueOf(r).stripTrailingZeros().toPlainString()
}

private data class PdfPageMetrics(val w: Double, val h: Double, val x: Double, val y: Double, val dw: Double, val dh: Double)

private fun pdfPageMetrics(pxWidth: Int, pxHeight: Int, pageSize: String, margin: Int): PdfPageMetrics {
    if (pageSize == "IMAGE") {
        val w = pxWidth * 72.0 / 96.0
        val h = pxHeight * 72.0 / 96.0
        return PdfPageMetrics(w, h, 0.0, 0.0, w, h)
    }
    val w = if (pageSize == "A4_LANDSCAPE") 841.89 else 595.28
    val h = if (pageSize == "A4_LANDSCAPE") 595.28 else 841.89
    val availW = max(1.0, w - margin * 2.0)
    val availH = max(1.0, h - margin * 2.0)
    val fit = min(availW / pxWidth.toDouble(), availH / pxHeight.toDouble())
    val dw = pxWidth * fit
    val dh = pxHeight * fit
    return PdfPageMetrics(w, h, (w - dw) / 2.0, (h - dh) / 2.0, dw, dh)
}

private fun pdfBuildImagePdf(images: List<PdfNormalizedImage>, pageSize: String, margin: Int): ByteArray {
    if (images.isEmpty()) throw IllegalStateException("no images")
    val out = ByteArrayOutputStream()
    fun pushText(text: String) {
        out.write(text.toByteArray(Charsets.ISO_8859_1))
    }
    pushText("%PDF-1.4\n")
    out.write(byteArrayOf(0x25, 0xe2.toByte(), 0xe3.toByte(), 0xcf.toByte(), 0xd3.toByte(), 0x0a))

    val totalObjects = 3 + images.size * 3
    val offsets = LongArray(totalObjects)
    fun startObject(n: Int) {
        offsets[n] = out.size().toLong()
        pushText("$n 0 obj\n")
    }
    val pageIds = images.indices.map { 3 + it * 3 }
    startObject(1)
    pushText("<< /Type /Catalog /Pages 2 0 R >>\nendobj\n")
    startObject(2)
    pushText("<< /Type /Pages /Kids [${pageIds.joinToString(" ") { "$it 0 R" }}] /Count ${images.size} >>\nendobj\n")

    images.forEachIndexed { i, img ->
        val pageId = 3 + i * 3
        val contentId = pageId + 1
        val imageId = pageId + 2
        val m = pdfPageMetrics(img.width, img.height, pageSize, margin)
        val content = "q\n${pdfNum(m.dw)} 0 0 ${pdfNum(m.dh)} ${pdfNum(m.x)} ${pdfNum(m.y)} cm\n/Im0 Do\nQ\n"
        val contentBytes = content.toByteArray(Charsets.ISO_8859_1)
        startObject(pageId)
        pushText(
            "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 ${pdfNum(m.w)} ${pdfNum(m.h)}] " +
                "/Resources << /XObject << /Im0 $imageId 0 R >> /ProcSet [/PDF /ImageC] >> " +
                "/Contents $contentId 0 R >>\nendobj\n",
        )
        startObject(contentId)
        pushText("<< /Length ${contentBytes.size} >>\nstream\n")
        out.write(contentBytes)
        pushText("endstream\nendobj\n")
        startObject(imageId)
        pushText(
            "<< /Type /XObject /Subtype /Image /Width ${img.width} /Height ${img.height} " +
                "/ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length ${img.data.size} >>\nstream\n",
        )
        out.write(img.data)
        pushText("\nendstream\nendobj\n")
    }

    val xrefOffset = out.size().toLong()
    pushText("xref\n0 $totalObjects\n")
    pushText("0000000000 65535 f \n")
    for (i in 1 until totalObjects) {
        pushText(String.format(Locale.US, "%010d 00000 n \n", offsets[i]))
    }
    pushText("trailer\n<< /Size $totalObjects /Root 1 0 R /Producer (ihomy) >>\nstartxref\n$xrefOffset\n%%EOF\n")
    return out.toByteArray()
}

private fun pdfOrientedMatrix(orientation: Int): Matrix? {
    val m = Matrix()
    when (orientation) {
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.postScale(-1f, 1f)
        ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.postScale(1f, -1f)
        ExifInterface.ORIENTATION_TRANSPOSE -> {
            m.postRotate(90f)
            m.postScale(-1f, 1f)
        }
        ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
        ExifInterface.ORIENTATION_TRANSVERSE -> {
            m.postRotate(270f)
            m.postScale(-1f, 1f)
        }
        ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
        else -> return null
    }
    return m
}

/** 对齐 Web `normalizeImage`:按 EXIF 摆正、最长边限制 4096、白底 JPEG(0.9)。 */
private fun pdfNormalizeImage(bytes: ByteArray): PdfNormalizedImage {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    val origW = bounds.outWidth
    val origH = bounds.outHeight
    if (origW <= 0 || origH <= 0) throw IllegalStateException("image decode failed")

    var orientation = ExifInterface.ORIENTATION_NORMAL
    runCatching {
        val exif = ExifInterface(ByteArrayInputStream(bytes))
        orientation = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    }
    val rotates = orientation == ExifInterface.ORIENTATION_ROTATE_90 ||
        orientation == ExifInterface.ORIENTATION_ROTATE_270 ||
        orientation == ExifInterface.ORIENTATION_TRANSPOSE ||
        orientation == ExifInterface.ORIENTATION_TRANSVERSE
    val orientedW = if (rotates) origH else origW
    val orientedH = if (rotates) origW else origH
    val scale = min(1.0, 4096.0 / max(orientedW, orientedH).toDouble())
    val targetW = max(1, Math.round(orientedW * scale).toInt())
    val targetH = max(1, Math.round(orientedH * scale).toInt())

    var sample = 1
    while (max(origW, origH) / (sample * 2) >= 4096) sample *= 2
    val decodeOpts = BitmapFactory.Options().apply {
        inSampleSize = sample
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    var bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
        ?: throw IllegalStateException("image decode failed")
    val matrix = pdfOrientedMatrix(orientation)
    if (matrix != null) {
        val transformed = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, matrix, true)
        if (transformed !== bmp) {
            runCatching { bmp.recycle() }
            bmp = transformed
        }
    }
    if (bmp.width != targetW || bmp.height != targetH) {
        val scaled = Bitmap.createScaledBitmap(bmp, targetW, targetH, true)
        if (scaled !== bmp) {
            runCatching { bmp.recycle() }
            bmp = scaled
        }
    }
    val white = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
    try {
        val canvas = Canvas(white)
        canvas.drawColor(android.graphics.Color.WHITE)
        canvas.drawBitmap(bmp, 0f, 0f, null)
        val out = ByteArrayOutputStream()
        white.compress(Bitmap.CompressFormat.JPEG, 90, out)
        runCatching { bmp.recycle() }
        return PdfNormalizedImage(out.toByteArray(), targetW, targetH)
    } finally {
        runCatching { white.recycle() }
    }
}

private fun pdfNormalizeText(raw: String): String {
    return raw
        .replace("\r\n", "\n")
        .replace('\r', '\n')
        .replace("\u000C", "\n")
        .lines()
        .joinToString("\n") { it.replace(Regex("[ \t]+$"), "") }
        .trim('\n')
}

/** 文本提取会话:API 35+ 走系统 PdfRenderer,PdfBox 仅在低版本打开一次文档按页取字。 */
private class PdfTextSession(private val source: File) : java.io.Closeable {
    private var document: PDDocument? = null

    private fun openPdfBox(): PDDocument {
        return document ?: PDDocument.load(source).also { document = it }
    }

    fun extract(pageIndex: Int): String {
        if (Build.VERSION.SDK_INT >= 35) {
            val (pfd, renderer) = pdfOpenRenderer(source)
            try {
                val page = renderer.openPage(pageIndex)
                try {
                    val blocks = page.textContents
                    return pdfNormalizeText(blocks.joinToString("\n") { it.text })
                } finally {
                    runCatching { page.close() }
                }
            } finally {
                runCatching { renderer.close() }
                runCatching { pfd.close() }
            }
        }
        val doc = openPdfBox()
        val stripper = PDFTextStripper()
        stripper.sortByPosition = true
        stripper.startPage = pageIndex + 1
        stripper.endPage = pageIndex + 1
        return pdfNormalizeText(stripper.getText(doc))
    }

    override fun close() {
        runCatching { document?.close() }
        document = null
    }
}

@Composable
fun PdfConverterScreen(
    onBack: () -> Unit,
    onOpenWeb: ((String, String) -> Unit)? = null,
) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    val isTablet = LocalDeviceLayout.current.isTablet
    val scope = rememberCoroutineScope()

    var tab by remember { mutableStateOf("pdf2img") }
    var pdf by remember { mutableStateOf<PdfLoaded?>(null) }
    var pdfLoading by remember { mutableStateOf(false) }

    var imgFormat by remember { mutableStateOf("png") }
    var imgQuality by remember { mutableStateOf("high") }
    var pageRange by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<PdfImageResult>>(emptyList()) }
    var textPages by remember { mutableStateOf<List<PdfTextPage>>(emptyList()) }

    var images by remember { mutableStateOf<List<PdfPickedImage>>(emptyList()) }
    var pageSize by remember { mutableStateOf("A4") }
    var margin by remember { mutableStateOf(24) }
    var generatedFile by remember { mutableStateOf<File?>(null) }
    var generatedName by remember { mutableStateOf("") }

    var busy by remember { mutableStateOf(false) }
    var cancelRequested by remember { mutableStateOf(false) }
    var phase by remember { mutableStateOf("") }
    var progressCurrent by remember { mutableIntStateOf(0) }
    var progressTotal by remember { mutableIntStateOf(0) }

    val pdfBaseName = remember(pdf?.name) {
        (pdf?.name ?: "document").replace(Regex("\\.pdf$", RegexOption.IGNORE_CASE), "")
    }
    val displayText = remember(textPages) {
        textPages.joinToString("\n\n") { "—— 第 ${it.page} 页 ——\n${it.text}" }
    }
    val phaseText = when (phase) {
        "render" -> "正在转换图片…"
        "text" -> "正在提取文字…"
        "pdf" -> "正在生成 PDF…"
        else -> ""
    }

    fun clearResults() {
        results.forEach { runCatching { it.file.delete() } }
        results = emptyList()
    }

    fun destroyPdf() {
        pdf?.cacheFile?.let { runCatching { it.delete() } }
        pdf = null
        pageRange = ""
        clearResults()
        textPages = emptyList()
    }

    fun resolvePages(): List<Int>? {
        val loaded = pdf ?: return null
        val pages = pdfParsePageRange(pageRange, loaded.pages)
        if (pages == null) {
            showToolToast(context, "页码范围无效，请填写 1~${loaded.pages} 之间的页码")
            return null
        }
        if (pages.size > PDF_MAX_IMAGE_PAGES) {
            showToolToast(context, "一次最多处理 $PDF_MAX_IMAGE_PAGES 页，请缩小页码范围")
            return null
        }
        return pages
    }

    fun loadPdfUri(uri: Uri) {
        scope.launch {
            val name = toolUriName(context, uri)
            val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull()
            if (mime != "application/pdf" && !name.endsWith(".pdf", ignoreCase = true)) {
                showToolToast(context, "请选择 PDF 文件")
                return@launch
            }
            pdfLoading = true
            try {
                val bytes = withContext(Dispatchers.IO) { pdfReadBytes(context, uri) }
                if (bytes == null || bytes.isEmpty()) {
                    showToolToast(context, "PDF 读取失败，请确认文件完整后重试")
                    return@launch
                }
                destroyPdf()
                val cacheFile = File(context.cacheDir, "pdf-tool/source-${System.currentTimeMillis()}.pdf")
                val loaded = try {
                    withContext(Dispatchers.IO) {
                        pdfLoadDocument(context, cacheFile, name, bytes.size.toLong(), bytes)
                    }
                } catch (_: PdfEncryptedException) {
                    runCatching { cacheFile.delete() }
                    showToolToast(context, "这个 PDF 有打开密码，请先解除密码后再试")
                    destroyPdf()
                    return@launch
                } catch (_: Throwable) {
                    runCatching { cacheFile.delete() }
                    showToolToast(context, "PDF 读取失败，请确认文件完整后重试")
                    destroyPdf()
                    return@launch
                }
                pdf = loaded
            } finally {
                pdfLoading = false
            }
        }
    }

    fun runPdf2img() {
        val loaded = pdf ?: return
        if (busy) return
        val pages = resolvePages() ?: return
        scope.launch {
            clearResults()
            busy = true
            cancelRequested = false
            phase = "render"
            progressCurrent = 0
            progressTotal = pages.size
            val scale = when (imgQuality) {
                "standard" -> 1.5
                "ultra" -> 3.0
                else -> 2.0
            }
            val png = imgFormat == "png"
            val ext = if (png) "png" else "jpg"
            val out = ArrayList<PdfImageResult>()
            try {
                val dir = File(context.cacheDir, "pdf-tool/results-${System.currentTimeMillis()}")
                for ((idx, pageNo) in pages.withIndex()) {
                    if (cancelRequested) break
                    val outFile = File(dir, "page-${toolFormatPadded(pageNo, 3)}.$ext")
                    val item = withContext(Dispatchers.IO) {
                        pdfRenderPageToFile(loaded.cacheFile, pageNo - 1, scale, png, outFile)
                    }
                    out.add(item)
                    results = out.toList()
                    progressCurrent = idx + 1
                }
                if (cancelRequested) showToolToast(context, "已取消")
                else showToolToast(context, "已转换 ${out.size} 页")
            } catch (_: Throwable) {
                showToolToast(context, "转换失败，请重试")
            } finally {
                busy = false
                phase = ""
            }
        }
    }

    fun runExtract() {
        val loaded = pdf ?: return
        if (busy) return
        val pages = resolvePages() ?: return
        scope.launch {
            textPages = emptyList()
            busy = true
            cancelRequested = false
            phase = "text"
            progressCurrent = 0
            progressTotal = pages.size
            val out = ArrayList<PdfTextPage>()
            var session: PdfTextSession? = null
            try {
                session = withContext(Dispatchers.IO) {
                    // API 35 起走系统取字。旧版只在用户实际选择取字时加载 PdfBox 的资源。
                    if (Build.VERSION.SDK_INT < 35) PDFBoxResourceLoader.init(context.applicationContext)
                    PdfTextSession(loaded.cacheFile)
                }
                for ((idx, pageNo) in pages.withIndex()) {
                    if (cancelRequested) break
                    val extractor = session
                    val text = withContext(Dispatchers.IO) {
                        extractor.extract(pageNo - 1)
                    }
                    out.add(PdfTextPage(pageNo, text))
                    textPages = out.toList()
                    progressCurrent = idx + 1
                }
                if (cancelRequested) {
                    showToolToast(context, "已取消")
                } else {
                    val joined = out.joinToString("\n\n") { "—— 第 ${it.page} 页 ——\n${it.text}" }
                    when {
                        joined.trim().isEmpty() -> showToolToast(context, "没有提取到文字，这个 PDF 可能是扫描件")
                        else -> showToolToast(context, "已提取 ${out.size} 页文字")
                    }
                }
            } catch (_: Throwable) {
                showToolToast(context, "提取失败，请重试")
            } finally {
                withContext(Dispatchers.IO) { runCatching { session?.close() } }
                busy = false
                phase = ""
            }
        }
    }

    fun downloadResult(item: PdfImageResult) {
        val bytes = runCatching { item.file.readBytes() }.getOrNull()
        if (bytes == null) {
            showToolToast(context, "下载失败，请重试")
            return
        }
        val fileName = "$pdfBaseName-p${toolFormatPadded(item.page, 3)}.${item.ext}"
        val mime = if (item.ext == "png") "image/png" else "image/jpeg"
        if (saveToolBytes(context, bytes, fileName, mime)) showToolToast(context, "已开始下载")
        else showToolToast(context, "下载失败，请重试")
    }

    fun downloadZip() {
        if (results.isEmpty() || busy) return
        scope.launch {
            busy = true
            try {
                val list = results.toList()
                val zipBytes = withContext(Dispatchers.IO) {
                    val width = list.maxOf { it.page }.toString().length
                    val entries = list.map { r ->
                        val name = "page-${toolFormatPadded(r.page, width)}.${r.ext}"
                        name to r.file.readBytes()
                    }
                    pdfBuildStoreZip(entries)
                }
                if (saveToolBytes(context, zipBytes, "$pdfBaseName-images.zip", "application/zip")) {
                    showToolToast(context, "已开始下载")
                } else {
                    showToolToast(context, "打包失败，请重试")
                }
            } catch (_: Throwable) {
                showToolToast(context, "打包失败，请重试")
            } finally {
                busy = false
            }
        }
    }

    fun downloadText() {
        if (textPages.isEmpty()) return
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        val content = displayText.toByteArray(Charsets.UTF_8)
        val bytes = ByteArray(bom.size + content.size)
        System.arraycopy(bom, 0, bytes, 0, bom.size)
        System.arraycopy(content, 0, bytes, bom.size, content.size)
        if (saveToolBytes(context, bytes, "$pdfBaseName.txt", "text/plain")) showToolToast(context, "已开始下载")
        else showToolToast(context, "下载失败，请重试")
    }

    fun addImages(uris: List<Uri>) {
        if (uris.isEmpty()) {
            showToolToast(context, "请选择图片文件")
            return
        }
        val accepted = uris.filter { uri ->
            val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull().orEmpty()
            val name = toolUriName(context, uri)
            mime.startsWith("image/") || Regex("\\.(png|jpe?g|webp|gif|bmp)$", RegexOption.IGNORE_CASE).containsMatchIn(name)
        }
        if (accepted.isEmpty()) {
            showToolToast(context, "请选择图片文件")
            return
        }
        if (images.size + accepted.size > PDF_MAX_IMAGES) {
            showToolToast(context, "一次最多添加 $PDF_MAX_IMAGES 张图片")
            return
        }
        var stamp = System.nanoTime()
        val extra = accepted.map { uri ->
            stamp += 1
            PdfPickedImage(stamp, uri, toolUriName(context, uri))
        }
        images = images + extra
    }

    fun moveImage(index: Int, delta: Int) {
        val target = index + delta
        if (target < 0 || target >= images.size) return
        val list = images.toMutableList()
        val tmp = list[index]
        list[index] = list[target]
        list[target] = tmp
        images = list
    }

    fun removeImage(index: Int) {
        if (index !in images.indices) return
        val list = images.toMutableList()
        list.removeAt(index)
        images = list
    }

    fun generatePdf() {
        if (images.isEmpty() || busy) return
        val sourceImages = images.toList()
        val chosenPageSize = pageSize
        val chosenMargin = margin
        scope.launch {
            busy = true
            cancelRequested = false
            phase = "pdf"
            progressCurrent = 0
            progressTotal = sourceImages.size
            try {
                val source = ArrayList<PdfNormalizedImage>()
                for ((idx, item) in sourceImages.withIndex()) {
                    if (cancelRequested) break
                    val normalized = withContext(Dispatchers.IO) {
                        val bytes = pdfReadBytes(context, item.uri)
                            ?: throw IllegalStateException("image read failed")
                        pdfNormalizeImage(bytes)
                    }
                    source.add(normalized)
                    progressCurrent = idx + 1
                }
                if (source.isEmpty()) {
                    showToolToast(context, "已取消")
                    return@launch
                }
                val pdfBytes = withContext(Dispatchers.IO) {
                    pdfBuildImagePdf(source, chosenPageSize, chosenMargin)
                }
                val old = generatedFile
                val outFile = File(context.cacheDir, "pdf-tool/generated-${System.currentTimeMillis()}.pdf")
                outFile.parentFile?.mkdirs()
                withContext(Dispatchers.IO) {
                    FileOutputStream(outFile).use { it.write(pdfBytes) }
                }
                generatedFile = outFile
                val firstBase = sourceImages.first().name.replace(Regex("\\.[^.]+$"), "")
                generatedName = "$firstBase-${source.size}.pdf"
                old?.let { runCatching { it.delete() } }
                showToolToast(context, "已生成 ${source.size} 页 PDF")
            } catch (_: Throwable) {
                showToolToast(context, "生成失败，请重试")
            } finally {
                busy = false
                phase = ""
            }
        }
    }

    fun downloadGenerated() {
        val file = generatedFile ?: return
        val bytes = runCatching { file.readBytes() }.getOrNull()
        if (bytes == null) {
            showToolToast(context, "下载失败，请重试")
            return
        }
        val name = generatedName.ifBlank { "images.pdf" }
        if (saveToolBytes(context, bytes, name, "application/pdf")) showToolToast(context, "已开始下载")
        else showToolToast(context, "下载失败，请重试")
    }

    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) loadPdfUri(uri)
    }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        addImages(uris)
    }

    DisposableEffect(Unit) {
        onDispose {
            pdf?.cacheFile?.let { runCatching { it.delete() } }
            results.forEach { runCatching { it.file.delete() } }
            generatedFile?.let { runCatching { it.delete() } }
        }
    }

    EpScaffold(
        title = "PDF 转换",
        subtitle = "PDF 转图片 / 图片合成 PDF / 提取文字",
        onBack = onBack,
        onOpenWeb = onOpenWeb,
        webPath = "/tools/pdf",
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            WebToolbar {
                ToolbarLeft {
                    EpSegmented(
                        toolbar = true,
                        options = listOf(
                            "pdf2img" to "PDF 转图片",
                            "img2pdf" to "图片转 PDF",
                            "pdf2txt" to "PDF 转文本",
                        ),
                        selected = tab,
                        onSelect = { tab = it },
                    )
                }
                ToolbarRight {
                    if (tab == "pdf2img" && results.isNotEmpty()) {
                        EpButton(
                            text = "打包下载 ZIP",
                            onClick = { downloadZip() },
                            small = true,
                            enabled = !busy,
                        )
                    }
                    if (tab == "pdf2txt" && textPages.isNotEmpty()) {
                        EpButton(
                            text = "复制全文",
                            onClick = { copyToolText(context, displayText, "已复制", "复制失败，请手动选择文本") },
                            small = true,
                        )
                        EpButton(
                            text = "下载 TXT",
                            onClick = { downloadText() },
                            small = true,
                        )
                    }
                }
            }

            if (tab != "img2pdf") {
                val sourceCard: @Composable () -> Unit = {
                    EpCard(
                        padding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
                        radius = 12.dp,
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            SectionLabel("PDF 文件")
                            val loaded = pdf
                            if (loaded == null) {
                                ToolDropZone(
                                    title = "拖入或点击选择 PDF 文件",
                                    sub = "转换全程在本机完成，文件不会离开设备",
                                    icon = {
                                        ToolGlyphIcon(ToolGlyph.Document, palette.text2, size = 36.dp, strokeWidth = 1.5f)
                                    },
                                    onClick = {
                                        if (!busy) pdfPicker.launch(arrayOf("application/pdf"))
                                    },
                                    minHeight = 180,
                                )
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(72.dp)
                                            .heightIn(max = 96.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(palette.card2),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        val thumb = loaded.thumb
                                        if (thumb != null) {
                                            Image(
                                                bitmap = thumb,
                                                contentDescription = null,
                                                contentScale = ContentScale.Fit,
                                                modifier = Modifier.fillMaxWidth().aspectRatio(
                                                    thumb.width.toFloat() / max(1, thumb.height).toFloat(),
                                                ),
                                            )
                                        } else {
                                            ToolGlyphIcon(ToolGlyph.Document, palette.text2, size = 28.dp)
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = loaded.name,
                                            color = palette.text,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Spacer(Modifier.size(4.dp))
                                        Text(
                                            text = "${loaded.pages} 页 · ${toolPdfBytes(loaded.size)}",
                                            color = palette.text2,
                                            fontSize = 12.sp,
                                        )
                                    }
                                    EpButton(
                                        text = "更换文件",
                                        onClick = { if (!busy) pdfPicker.launch(arrayOf("application/pdf")) },
                                        small = true,
                                        kind = EpButtonKind.Text,
                                        enabled = !busy,
                                    )
                                }
                            }
                            if (pdfLoading) ToolHintText("正在读取 PDF…")
                            ToolHintText("文件只在本机浏览器内处理，不会上传服务器。")
                        }
                    }
                }

                val controlCard: @Composable () -> Unit = {
                    EpCard(
                        padding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
                        radius = 12.dp,
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            SectionLabel(if (tab == "pdf2img") "输出图片" else "提取文字")
                            if (tab == "pdf2img") {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    ToolFieldLabel("输出格式")
                                    EpSegmented(
                                        options = listOf("png" to "PNG", "jpeg" to "JPEG"),
                                        selected = imgFormat,
                                        onSelect = { imgFormat = it },
                                        enabled = !busy,
                                    )
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    ToolFieldLabel("清晰度")
                                    ToolSelect(
                                        value = imgQuality,
                                        options = listOf(
                                            "standard" to "标准（文件更小）",
                                            "high" to "高清（推荐）",
                                            "ultra" to "超清（文件更大）",
                                        ),
                                        onSelect = { imgQuality = it },
                                        enabled = !busy,
                                    )
                                }
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                ToolFieldLabel("页码范围")
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .alpha(if (busy || pdf == null) 0.55f else 1f),
                                ) {
                                    EpInput(
                                        value = pageRange,
                                        onValueChange = { if (!busy && pdf != null) pageRange = it },
                                        modifier = Modifier.fillMaxWidth(),
                                        placeholder = "留空为全部，如 1-3,5",
                                        clearable = true,
                                        minHeight = 36.dp,
                                    )
                                }
                                val loaded = pdf
                                if (loaded != null) {
                                    ToolHintText("共 ${loaded.pages} 页；支持 1-3,5 与 2- 的写法")
                                }
                            }
                            if (tab == "pdf2img") {
                                EpButton(
                                    text = "开始转换",
                                    onClick = { runPdf2img() },
                                    kind = EpButtonKind.Primary,
                                    enabled = !busy && pdf != null,
                                    loading = busy && phase == "render",
                                )
                            } else {
                                EpButton(
                                    text = "提取文字",
                                    onClick = { runExtract() },
                                    kind = EpButtonKind.Primary,
                                    enabled = !busy && pdf != null,
                                    loading = busy && phase == "text",
                                )
                            }
                        }
                    }
                }

                if (isTablet) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Column(modifier = Modifier.weight(1f)) { sourceCard() }
                        Column(modifier = Modifier.weight(1f)) { controlCard() }
                    }
                } else {
                    sourceCard()
                    controlCard()
                }
            } else {
                val imagesCard: @Composable () -> Unit = {
                    EpCard(
                        padding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
                        radius = 12.dp,
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            SectionLabel("图片")
                            ToolDropZone(
                                title = "拖入或点击选择图片",
                                sub = "支持 JPG / PNG / WebP / GIF，可一次选多张",
                                icon = {
                                    EpGlyphIcon(EpGlyph.Picture, palette.text2, size = 36.dp)
                                },
                                onClick = {
                                    if (!busy) imagePicker.launch("image/*")
                                },
                                minHeight = 180,
                            )
                            if (images.isNotEmpty()) {
                                val cols = if (isTablet) 4 else 3
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    images.chunked(cols).forEach { rowItems ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            rowItems.forEachIndexed { colIdx, item ->
                                                val index = images.indexOf(item)
                                                Box(
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .height(96.dp)
                                                        .clip(RoundedCornerShape(10.dp))
                                                        .background(palette.card2),
                                                ) {
                                                    AsyncImage(
                                                        model = item.uri,
                                                        contentDescription = null,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize(),
                                                    )
                                                    Box(
                                                        modifier = Modifier
                                                            .align(Alignment.TopStart)
                                                            .padding(6.dp)
                                                            .clip(RoundedCornerShape(10.dp))
                                                            .background(Color.Black.copy(alpha = 0.55f))
                                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                                    ) {
                                                        Text(
                                                            text = "${index + 1}",
                                                            color = Color.White,
                                                            fontSize = 11.sp,
                                                        )
                                                    }
                                                    Row(
                                                        modifier = Modifier
                                                            .align(Alignment.BottomEnd)
                                                            .padding(4.dp)
                                                            .clip(RoundedCornerShape(8.dp))
                                                            .background(palette.card),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                    ) {
                                                        ToolIconAction(
                                                            glyph = ToolGlyph.ArrowUp,
                                                            onClick = { moveImage(index, -1) },
                                                            enabled = !busy && index > 0,
                                                            tint = palette.text2,
                                                            size = 13,
                                                            padding = 4,
                                                        )
                                                        ToolIconAction(
                                                            glyph = ToolGlyph.ArrowUp,
                                                            onClick = { moveImage(index, 1) },
                                                            modifier = Modifier.rotate(180f),
                                                            enabled = !busy && index < images.size - 1,
                                                            tint = palette.text2,
                                                            size = 13,
                                                            padding = 4,
                                                        )
                                                        ToolIconAction(
                                                            glyph = ToolGlyph.Close,
                                                            onClick = { removeImage(index) },
                                                            enabled = !busy,
                                                            tint = palette.danger,
                                                            size = 13,
                                                            padding = 4,
                                                        )
                                                    }
                                                }
                                            }
                                            repeat(cols - rowItems.size) {
                                                Spacer(Modifier.weight(1f))
                                            }
                                        }
                                    }
                                }
                                ToolHintText("共 ${images.size} 张 · 用箭头调整页序")
                            }
                            ToolHintText("文件只在本机浏览器内处理，不会上传服务器。")
                        }
                    }
                }

                val outputCard: @Composable () -> Unit = {
                    EpCard(
                        padding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
                        radius = 12.dp,
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            SectionLabel("输出 PDF")
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                ToolFieldLabel("页面尺寸")
                                ToolSelect(
                                    value = pageSize,
                                    options = listOf(
                                        "A4" to "A4 纵向",
                                        "A4_LANDSCAPE" to "A4 横向",
                                        "IMAGE" to "跟随图片",
                                    ),
                                    onSelect = { pageSize = it },
                                    enabled = !busy,
                                )
                            }
                            if (pageSize != "IMAGE") {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    ToolFieldLabel("页边距")
                                    ToolSelect(
                                        value = margin.toString(),
                                        options = listOf(
                                            "0" to "无边距",
                                            "12" to "窄边距",
                                            "24" to "标准边距",
                                        ),
                                        onSelect = { margin = it.toIntOrNull() ?: 0 },
                                        enabled = !busy,
                                    )
                                }
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                EpButton(
                                    text = "生成 PDF",
                                    onClick = { generatePdf() },
                                    kind = EpButtonKind.Primary,
                                    enabled = !busy && images.isNotEmpty(),
                                    loading = busy && phase == "pdf",
                                )
                                if (generatedFile != null) {
                                    EpButton(
                                        text = "下载 PDF",
                                        onClick = { downloadGenerated() },
                                        enabled = !busy,
                                    )
                                }
                            }
                        }
                    }
                }

                if (isTablet) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Column(modifier = Modifier.weight(1f)) { imagesCard() }
                        Column(modifier = Modifier.weight(1f)) { outputCard() }
                    }
                } else {
                    imagesCard()
                    outputCard()
                }
            }

            if (busy) {
                EpCard(
                    padding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
                    radius = 12.dp,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = phaseText,
                                color = palette.text,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            EpButton(
                                text = "取消",
                                onClick = { cancelRequested = true },
                                small = true,
                                kind = EpButtonKind.DangerText,
                            )
                        }
                        val fraction = if (progressTotal > 0) progressCurrent.toFloat() / progressTotal.toFloat() else 0f
                        EpProgressBar(
                            fraction = fraction,
                            color = if (cancelRequested) palette.warning else palette.brand,
                        )
                        ToolHintText("$progressCurrent / $progressTotal 页")
                    }
                }
            }

            if (tab == "pdf2img" && results.isNotEmpty()) {
                EpCard(
                    padding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
                    radius = 12.dp,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SectionLabel("转换结果（${results.size} 页）")
                        val cols = if (isTablet) 4 else 2
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            results.chunked(cols).forEach { rowItems ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    rowItems.forEach { item ->
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(10.dp))
                                                .border(1.dp, palette.border, RoundedCornerShape(10.dp)),
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(180.dp)
                                                    .background(palette.card2),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                val thumb = item.thumb
                                                if (thumb != null) {
                                                    Image(
                                                        bitmap = thumb,
                                                        contentDescription = null,
                                                        contentScale = ContentScale.Fit,
                                                        modifier = Modifier.fillMaxSize(),
                                                    )
                                                }
                                            }
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text(
                                                    text = "第 ${item.page} 页",
                                                    color = palette.text,
                                                    fontSize = 12.sp,
                                                )
                                                ToolInlineAction(
                                                    text = "下载",
                                                    onClick = { downloadResult(item) },
                                                    color = palette.brand,
                                                )
                                            }
                                        }
                                    }
                                    repeat(cols - rowItems.size) {
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (tab == "pdf2txt" && textPages.isNotEmpty()) {
                EpCard(
                    padding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
                    radius = 12.dp,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SectionLabel("文字结果（${textPages.size} 页）")
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 480.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.card2)
                                .verticalScroll(rememberScrollState())
                                .padding(12.dp),
                        ) {
                            Text(
                                text = displayText,
                                color = palette.text,
                                fontSize = 13.sp,
                                lineHeight = 22.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                    }
                }
            }
        }
    }
}
