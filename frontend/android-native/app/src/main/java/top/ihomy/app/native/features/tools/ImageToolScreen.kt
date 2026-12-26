package top.ihomy.app.nativeclient.features.tools

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpCard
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
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.min

/*
 * 图片工具原生页:对齐 Web `ImageTool.vue`、`utils/tools/imageTool.js` 与 `fileTool.js`。
 * 压缩/缩放/格式转换走 Android Bitmap;ICO 打包与 JPEG EXIF 解析为逐行移植的手写实现,
 * 输出字段与 Web 保持一致(EXIF 值格式、ICO 目录与 PNG 内嵌)。
 */

private const val IMG_MAX_BYTES = 30L * 1024 * 1024
private val IMG_ICO_SIZES = listOf(16, 32, 48, 64, 128, 256)
private const val IMG_MAX_ICO_IMAGES = 16

private data class ImgPicked(
    val name: String,
    val mime: String?,
    val bytes: ByteArray,
    val size: Long,
)

private data class ImgCompressed(
    val bytes: ByteArray,
    val bitmap: ImageBitmap,
    val width: Int,
    val height: Int,
    val size: Long,
    val dataUrl: String,
    val ext: String,
    val mime: String,
)

private data class ImgIcoResult(
    val bytes: ByteArray,
    val count: Int,
)

private data class ImgExifTag(
    val tag: String,
    val name: String,
    val value: String,
)

private data class ImgExifResult(
    val hasExif: Boolean,
    val tags: List<ImgExifTag>,
)

private class ImgToolCodeException(val code: String) : Exception(code)

private fun imgErrorText(code: String): String = when (code) {
    "empty" -> "先选择图片"
    "tooMany" -> "一次最多打包 16 个尺寸"
    "invalidImage" -> "图片数据为空"
    "invalidSize" -> "图标尺寸必须是 1–256 的正方形"
    "invalidIco" -> "ICO 文件不完整"
    "notJpeg" -> "请选择 JPEG 图片"
    else -> "图片读取失败，请换一张试试"
}

private fun imgReadU16(bytes: ByteArray, pos: Int, little: Boolean): Int {
    val b0 = bytes[pos].toInt() and 0xFF
    val b1 = bytes[pos + 1].toInt() and 0xFF
    return if (little) (b1 shl 8) or b0 else (b0 shl 8) or b1
}

private fun imgReadU32(bytes: ByteArray, pos: Int, little: Boolean): Long {
    val b0 = (bytes[pos].toInt() and 0xFF).toLong()
    val b1 = (bytes[pos + 1].toInt() and 0xFF).toLong()
    val b2 = (bytes[pos + 2].toInt() and 0xFF).toLong()
    val b3 = (bytes[pos + 3].toInt() and 0xFF).toLong()
    return if (little) {
        (b3 shl 24) or (b2 shl 16) or (b1 shl 8) or b0
    } else {
        (b0 shl 24) or (b1 shl 16) or (b2 shl 8) or b3
    }
}

private val IMG_EXIF_TAGS: Map<Int, String> = mapOf(
    0x010e to "ImageDescription",
    0x010f to "Make",
    0x0110 to "Model",
    0x0112 to "Orientation",
    0x011a to "XResolution",
    0x011b to "YResolution",
    0x0128 to "ResolutionUnit",
    0x0131 to "Software",
    0x0132 to "DateTime",
    0x829a to "ExposureTime",
    0x829d to "FNumber",
    0x8827 to "ISO",
    0x9003 to "DateTimeOriginal",
    0x9004 to "DateTimeDigitized",
    0x9209 to "Flash",
    0x920a to "FocalLength",
    0xa002 to "PixelXDimension",
    0xa003 to "PixelYDimension",
    0xa434 to "LensModel",
)

private val IMG_EXIF_TYPE_SIZES: Map<Int, Int> = mapOf(
    1 to 1,
    2 to 1,
    3 to 2,
    4 to 4,
    5 to 8,
    6 to 1,
    7 to 1,
    8 to 2,
    9 to 4,
    10 to 8,
    11 to 4,
    12 to 8,
)

private fun imgReadTagValue(
    view: ByteArray,
    type: Int,
    count: Long,
    valueOffset: Int,
    tiffStart: Int,
    littleEndian: Boolean,
): String {
    val elemSize = IMG_EXIF_TYPE_SIZES[type] ?: 1
    if (count < 0 || count > 100_000L) return ""
    val size = elemSize.toLong() * count
    val startLong: Long = if (size <= 4L) {
        valueOffset.toLong()
    } else {
        if (valueOffset + 4 > view.size) return ""
        imgReadU32(view, valueOffset, littleEndian) + tiffStart.toLong()
    }
    if (startLong < 0 || startLong + size > view.size.toLong()) return ""
    val start = startLong.toInt()
    val values = ArrayList<String>()
    val n = count.toInt()
    for (i in 0 until n) {
        val offset = start + i * elemSize
        when (type) {
            1, 7 -> values.add((view[offset].toInt() and 0xFF).toString())
            2 -> values.add((view[offset].toInt() and 0xFF).toChar().toString())
            3 -> values.add(imgReadU16(view, offset, littleEndian).toString())
            4, 9 -> values.add(imgReadU32(view, offset, littleEndian).toString())
            5, 10 -> {
                val numerator = imgReadU32(view, offset, littleEndian)
                val denominator = imgReadU32(view, offset + 4, littleEndian)
                values.add(if (denominator != 0L) "$numerator/$denominator" else numerator.toString())
            }
            else -> values.add("")
        }
    }
    if (type == 2) return values.joinToString("").trimEnd('\u0000').trim()
    return if (values.size == 1) values[0] else values.joinToString(", ")
}

private fun imgFindTag(view: ByteArray, ifdOffset: Int, count: Int, wanted: Int, littleEndian: Boolean): Long {
    for (i in 0 until count) {
        val entry = ifdOffset + 2 + i * 12
        if (entry + 12 > view.size) return 0L
        if (imgReadU16(view, entry, littleEndian) == wanted) {
            return imgReadU32(view, entry + 8, littleEndian)
        }
    }
    return 0L
}

private fun imgReadIfd(
    view: ByteArray,
    tiffStart: Int,
    ifdOffset: Int,
    tags: MutableList<ImgExifTag>,
    visited: MutableSet<Int>,
    littleEndian: Boolean,
) {
    if (visited.contains(ifdOffset) || ifdOffset < 8) return
    visited.add(ifdOffset)
    if (ifdOffset + 2 > view.size) return
    val count = imgReadU16(view, ifdOffset, littleEndian)
    for (i in 0 until count) {
        val entry = ifdOffset + 2 + i * 12
        if (entry + 12 > view.size) return
        val tag = imgReadU16(view, entry, littleEndian)
        val type = imgReadU16(view, entry + 2, littleEndian)
        val length = imgReadU32(view, entry + 4, littleEndian)
        if (tag == 0x8769 || tag == 0x8825) continue
        val value = imgReadTagValue(view, type, length, entry + 8, tiffStart, littleEndian)
        val name = IMG_EXIF_TAGS[tag]
        if (value.isNotEmpty() && name != null) {
            tags.add(
                ImgExifTag(
                    tag = "0x" + tag.toString(16).padStart(4, '0'),
                    name = name,
                    value = value,
                ),
            )
        }
    }
    val pointerAt = ifdOffset + 2 + count * 12
    if (pointerAt + 4 <= view.size) {
        val next = imgReadU32(view, pointerAt, littleEndian)
        if (next != 0L && next <= Int.MAX_VALUE) {
            imgReadIfd(view, tiffStart, next.toInt(), tags, visited, littleEndian)
        }
    }
    val exifPointer = imgFindTag(view, ifdOffset, count, 0x8769, littleEndian)
    if (exifPointer != 0L && exifPointer <= Int.MAX_VALUE) {
        imgReadIfd(view, tiffStart, exifPointer.toInt(), tags, visited, littleEndian)
    }
}

/** 逐行对齐 `parseJpegExif`:扫描 APP1/Exif,按 IFD 顺序读取已知标签。 */
private fun imgParseJpegExif(data: ByteArray): ImgExifResult {
    if (data.size < 2 || (data[0].toInt() and 0xFF) != 0xFF || (data[1].toInt() and 0xFF) != 0xD8) {
        throw ImgToolCodeException("notJpeg")
    }
    var offset = 2
    while (offset + 4 <= data.size) {
        if ((data[offset].toInt() and 0xFF) != 0xFF) {
            offset += 1
            continue
        }
        val marker = data[offset + 1].toInt() and 0xFF
        if (marker == 0xD8 || marker == 0x01 || marker in 0xD0..0xD7) {
            offset += 2
            continue
        }
        if (marker == 0xDA || marker == 0xD9) break
        val length = ((data[offset + 2].toInt() and 0xFF) shl 8) or (data[offset + 3].toInt() and 0xFF)
        if (length < 2) break
        if (marker == 0xE1 &&
            offset + 6 <= data.size &&
            (data[offset + 4].toInt() and 0xFF) == 0x45 &&
            (data[offset + 5].toInt() and 0xFF) == 0x78
        ) {
            val tiffStart = offset + 10
            if (tiffStart + 8 > data.size) break
            val viewLen = min(length - 8, data.size - tiffStart)
            if (viewLen < 8) break
            val view = data.copyOfRange(tiffStart, tiffStart + viewLen)
            val littleEndian = (view[0].toInt() and 0xFF) == 0x49
            if (imgReadU16(view, 2, littleEndian) != 42) break
            val ifdOffsetLong = imgReadU32(view, 4, littleEndian)
            if (ifdOffsetLong > Int.MAX_VALUE) return ImgExifResult(true, emptyList())
            val tags = ArrayList<ImgExifTag>()
            imgReadIfd(view, 0, ifdOffsetLong.toInt(), tags, HashSet(), littleEndian)
            return ImgExifResult(true, tags)
        }
        offset += 2 + length
    }
    return ImgExifResult(false, emptyList())
}

private data class ImgIcoFrame(val width: Int, val height: Int, val data: ByteArray)

private fun imgBuildIco(frames: List<ImgIcoFrame>): ByteArray {
    if (frames.isEmpty()) throw ImgToolCodeException("empty")
    if (frames.size > IMG_MAX_ICO_IMAGES) throw ImgToolCodeException("tooMany")
    for (frame in frames) {
        if (frame.data.isEmpty()) throw ImgToolCodeException("invalidImage")
        if (frame.width < 1 || frame.width > 256 || frame.width != frame.height) {
            throw ImgToolCodeException("invalidSize")
        }
    }
    val headerSize = 6 + frames.size * 16
    val total = frames.sumOf { it.data.size } + headerSize
    val output = ByteArray(total)
    val buf = ByteBuffer.wrap(output).order(ByteOrder.LITTLE_ENDIAN)
    buf.putShort(0, 0)
    buf.putShort(2, 1)
    buf.putShort(4, frames.size.toShort())
    var entryOffset = 6
    var dataOffset = headerSize
    for (frame in frames) {
        output[entryOffset] = if (frame.width == 256) 0 else frame.width.toByte()
        output[entryOffset + 1] = if (frame.height == 256) 0 else frame.height.toByte()
        output[entryOffset + 2] = 0
        output[entryOffset + 3] = 0
        buf.putShort(entryOffset + 4, 1)
        buf.putShort(entryOffset + 6, 32)
        buf.putInt(entryOffset + 8, frame.data.size)
        buf.putInt(entryOffset + 12, dataOffset)
        System.arraycopy(frame.data, 0, output, dataOffset, frame.data.size)
        entryOffset += 16
        dataOffset += frame.data.size
    }
    return output
}

private fun imgOrientationMatrix(orientation: Int): Matrix? {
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

private fun imgReadOrientation(bytes: ByteArray): Int {
    return runCatching {
        val exif = ExifInterface(ByteArrayInputStream(bytes))
        exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
}

private fun imgIsRotated(orientation: Int): Boolean =
    orientation == ExifInterface.ORIENTATION_ROTATE_90 ||
        orientation == ExifInterface.ORIENTATION_ROTATE_270 ||
        orientation == ExifInterface.ORIENTATION_TRANSPOSE ||
        orientation == ExifInterface.ORIENTATION_TRANSVERSE

/** 解码并按 EXIF 摆正;inSample 保证解码结果不小于目标尺寸。 */
private fun imgDecodeOriented(bytes: ByteArray, minTargetSide: Int): Bitmap {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    val w = bounds.outWidth
    val h = bounds.outHeight
    if (w <= 0 || h <= 0) throw ImgToolCodeException("image")
    var sample = 1
    while (max(w, h) / (sample * 2) >= max(1, minTargetSide)) sample *= 2
    val opts = BitmapFactory.Options().apply {
        inSampleSize = sample
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    var bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: throw ImgToolCodeException("image")
    val orientation = imgReadOrientation(bytes)
    val matrix = imgOrientationMatrix(orientation)
    if (matrix != null) {
        val transformed = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, matrix, true)
        if (transformed !== bmp) {
            runCatching { bmp.recycle() }
            bmp = transformed
        }
    }
    return bmp
}

private fun imgIsPngSource(mime: String?, name: String, bytes: ByteArray): Boolean {
    if (mime == "image/png") return true
    if (mime != null && mime.isNotBlank()) return false
    if (name.endsWith(".png", ignoreCase = true)) return true
    return bytes.size >= 8 &&
        (bytes[0].toInt() and 0xFF) == 0x89 &&
        bytes[1].toInt() == 0x50 &&
        bytes[2].toInt() == 0x4E &&
        bytes[3].toInt() == 0x47
}

private fun imgCompress(
    picked: ImgPicked,
    maxWidth: Int,
    quality: Int,
    format: String,
): ImgCompressed {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(picked.bytes, 0, picked.bytes.size, bounds)
    val origW = bounds.outWidth
    val origH = bounds.outHeight
    if (origW <= 0 || origH <= 0) throw ImgToolCodeException("image")

    val orientation = imgReadOrientation(picked.bytes)
    val rotated = imgIsRotated(orientation)
    val naturalW = if (rotated) origH else origW
    val naturalH = if (rotated) origW else origH
    val scale = min(1.0, maxWidth.toDouble() / naturalW.toDouble())
    val width = max(1, Math.round(naturalW * scale).toInt())
    val height = max(1, Math.round(naturalH * scale).toInt())

    var bmp = imgDecodeOriented(picked.bytes, max(width, height))
    try {
        if (bmp.width != width || bmp.height != height) {
            val scaled = Bitmap.createScaledBitmap(bmp, width, height, true)
            if (scaled !== bmp) {
                runCatching { bmp.recycle() }
                bmp = scaled
            }
        }
        val autoPng = imgIsPngSource(picked.mime, picked.name, picked.bytes)
        val chosen = if (format == "auto") (if (autoPng) "png" else "jpeg") else format
        val out = ByteArrayOutputStream()
        when (chosen) {
            "png" -> bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
            "webp" -> {
                if (Build.VERSION.SDK_INT >= 30) {
                    bmp.compress(Bitmap.CompressFormat.WEBP_LOSSY, quality, out)
                } else {
                    @Suppress("DEPRECATION")
                    bmp.compress(Bitmap.CompressFormat.WEBP, quality, out)
                }
            }
            else -> bmp.compress(Bitmap.CompressFormat.JPEG, quality, out)
        }
        val bytes = out.toByteArray()
        if (bytes.isEmpty()) throw ImgToolCodeException("image")
        val mime = when (chosen) {
            "png" -> "image/png"
            "webp" -> "image/webp"
            else -> "image/jpeg"
        }
        val ext = when (chosen) {
            "png" -> "png"
            "webp" -> "webp"
            else -> "jpg"
        }
        val dataUrl = "data:$mime;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
        return ImgCompressed(
            bytes = bytes,
            bitmap = bmp.asImageBitmap(),
            width = width,
            height = height,
            size = bytes.size.toLong(),
            dataUrl = dataUrl,
            ext = ext,
            mime = mime,
        )
    } catch (e: Throwable) {
        runCatching { bmp.recycle() }
        throw e
    }
}

private fun imgMakeIco(picked: ImgPicked, sizes: List<Int>): ImgIcoResult {
    val sorted = sizes.distinct().sorted()
    if (sorted.isEmpty()) throw ImgToolCodeException("empty")
    if (sorted.size > IMG_MAX_ICO_IMAGES) throw ImgToolCodeException("tooMany")
    for (s in sorted) {
        if (s < 1 || s > 256) throw ImgToolCodeException("invalidSize")
    }
    val src = imgDecodeOriented(picked.bytes, 256)
    try {
        val frames = ArrayList<ImgIcoFrame>()
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        for (size in sorted) {
            val canvasBmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            try {
                val canvas = Canvas(canvasBmp)
                val scale = max(size.toDouble() / src.width.toDouble(), size.toDouble() / src.height.toDouble())
                val dw = src.width * scale
                val dh = src.height * scale
                val left = ((size - dw) / 2.0).toFloat()
                val top = ((size - dh) / 2.0).toFloat()
                canvas.drawBitmap(
                    src,
                    null,
                    RectF(left, top, left + dw.toFloat(), top + dh.toFloat()),
                    paint,
                )
                val out = ByteArrayOutputStream()
                canvasBmp.compress(Bitmap.CompressFormat.PNG, 100, out)
                val data = out.toByteArray()
                if (data.isEmpty()) throw ImgToolCodeException("invalidImage")
                frames.add(ImgIcoFrame(size, size, data))
            } finally {
                runCatching { canvasBmp.recycle() }
            }
        }
        val bytes = imgBuildIco(frames)
        return ImgIcoResult(bytes, frames.size)
    } finally {
        runCatching { src.recycle() }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ImageToolScreen(
    onBack: () -> Unit,
    onOpenWeb: ((String, String) -> Unit)? = null,
) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    val isTablet = LocalDeviceLayout.current.isTablet
    val scope = rememberCoroutineScope()

    var mode by remember { mutableStateOf("compress") }
    var file by remember { mutableStateOf<ImgPicked?>(null) }
    var maxWidthText by remember { mutableStateOf("1920") }
    var quality by remember { mutableIntStateOf(82) }
    var format by remember { mutableStateOf("auto") }
    var sizes by remember { mutableStateOf(setOf(16, 32, 48, 256)) }

    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var compressed by remember { mutableStateOf<ImgCompressed?>(null) }
    var ico by remember { mutableStateOf<ImgIcoResult?>(null) }
    var exif by remember { mutableStateOf<ImgExifResult?>(null) }

    fun resetResult() {
        error = ""
        compressed = null
        ico = null
        exif = null
    }

    fun reset() {
        file = null
        resetResult()
    }

    fun readExif() {
        val current = file ?: return
        resetResult()
        busy = true
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) { imgParseJpegExif(current.bytes) }
                exif = result
            } catch (e: ImgToolCodeException) {
                error = imgErrorText(e.code)
            } catch (_: Throwable) {
                error = imgErrorText("image")
            } finally {
                busy = false
            }
        }
    }

    fun compress() {
        resetResult()
        val current = file ?: return
        if (busy) return
        busy = true
        scope.launch {
            try {
                val maxW = (maxWidthText.toIntOrNull() ?: 1920).coerceIn(64, 8192)
                val result = withContext(Dispatchers.IO) {
                    imgCompress(current, maxW, quality.coerceIn(40, 100), format)
                }
                compressed = result
            } catch (_: Throwable) {
                error = imgErrorText("image")
            } finally {
                busy = false
            }
        }
    }

    fun makeFavicon() {
        resetResult()
        val current = file ?: return
        if (busy) return
        if (sizes.isEmpty()) return
        val chosenSizes = sizes.toList()
        busy = true
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) { imgMakeIco(current, chosenSizes) }
                ico = result
            } catch (e: ImgToolCodeException) {
                error = imgErrorText(e.code)
            } catch (_: Throwable) {
                error = imgErrorText("image")
            } finally {
                busy = false
            }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        resetResult()
        if (uri == null) {
            file = null
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            val name = toolUriName(context, uri)
            val sizeHint = toolUriSize(context, uri)
            if (sizeHint > IMG_MAX_BYTES) {
                file = null
                error = "图片超过 ${toolFileSize(IMG_MAX_BYTES)}，请先缩小"
                return@launch
            }
            val bytes = withContext(Dispatchers.IO) { readToolUriBytes(context, uri) }
            if (bytes == null) {
                file = null
                error = imgErrorText("image")
                return@launch
            }
            if (bytes.size.toLong() > IMG_MAX_BYTES) {
                file = null
                error = "图片超过 ${toolFileSize(IMG_MAX_BYTES)}，请先缩小"
                return@launch
            }
            val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull()
            file = ImgPicked(name = name, mime = mime, bytes = bytes, size = bytes.size.toLong())
            if (mode == "exif") readExif()
        }
    }

    LaunchedEffect(mode) {
        resetResult()
        if (mode == "exif" && file != null) readExif()
    }

    val metaText = file?.let { "${toolFileSize(it.size)} · 上限 ${toolFileSize(IMG_MAX_BYTES)}" } ?: ""

    EpScaffold(
        title = "图片工具",
        subtitle = "压缩 / ICO 图标 / EXIF 查看",
        onBack = onBack,
        onOpenWeb = onOpenWeb,
        webPath = "/tools/image",
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            WebToolbar {
                ToolbarLeft {
                    EpSegmented(
                        toolbar = true,
                        options = listOf(
                            "compress" to "压缩",
                            "favicon" to "ICO 图标",
                            "exif" to "EXIF",
                        ),
                        selected = mode,
                        onSelect = { mode = it },
                    )
                    if (metaText.isNotEmpty()) {
                        Text(
                            text = metaText,
                            color = palette.text2,
                            fontSize = 12.sp,
                        )
                    }
                }
                ToolbarRight {
                    EpButton(
                        text = "清空",
                        onClick = { reset() },
                        small = true,
                        enabled = file != null,
                    )
                }
            }

            val leftPane: @Composable () -> Unit = {
                EpCard(
                    padding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
                    radius = 12.dp,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        ToolDropZone(
                            title = file?.name ?: "选择图片",
                            sub = file?.let { toolFileSize(it.size) } ?: "拖入或点击选择，图片只在本机处理",
                            icon = {},
                            onClick = {
                                if (!busy) {
                                    picker.launch(if (mode == "exif") "image/jpeg" else "image/*")
                                }
                            },
                            minHeight = 120,
                        )
                        when (mode) {
                            "compress" -> {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    ToolFieldLabel("最大宽度(px)")
                                    ToolDecimalInput(
                                        value = maxWidthText,
                                        onValueChange = { maxWidthText = it },
                                        modifier = Modifier.fillMaxWidth(),
                                        min = 64.0,
                                        max = 8192.0,
                                        step = 128.0,
                                        digits = 0,
                                        decimals = false,
                                    )
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    ToolFieldLabel("质量 ${quality}%")
                                    Slider(
                                        value = quality.toFloat(),
                                        onValueChange = { quality = it.toInt().coerceIn(40, 100) },
                                        valueRange = 40f..100f,
                                        steps = 59,
                                        colors = SliderDefaults.colors(
                                            thumbColor = palette.brand,
                                            activeTrackColor = palette.brand,
                                        ),
                                    )
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    ToolFieldLabel("输出格式")
                                    ToolSelect(
                                        value = format,
                                        options = listOf(
                                            "auto" to "跟随原图",
                                            "jpeg" to "JPEG",
                                            "webp" to "WebP",
                                            "png" to "PNG",
                                        ),
                                        onSelect = { format = it },
                                        modifier = Modifier.width(160.dp),
                                        enabled = !busy,
                                    )
                                }
                                EpButton(
                                    text = "压缩并预览",
                                    onClick = { compress() },
                                    small = true,
                                    kind = EpButtonKind.Primary,
                                    enabled = file != null && !busy,
                                    loading = busy,
                                )
                                ToolHintText("重新编码会一并清除 EXIF 与位置信息。")
                            }
                            "favicon" -> {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    ToolFieldLabel("图标尺寸")
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        IMG_ICO_SIZES.forEach { size ->
                                            ToolCheckPill(
                                                label = size.toString(),
                                                checked = sizes.contains(size),
                                                onClick = {
                                                    sizes = if (sizes.contains(size)) sizes - size else sizes + size
                                                },
                                                enabled = !busy,
                                            )
                                        }
                                    }
                                }
                                EpButton(
                                    text = "生成 ICO",
                                    onClick = { makeFavicon() },
                                    small = true,
                                    kind = EpButtonKind.Primary,
                                    enabled = file != null && sizes.isNotEmpty() && !busy,
                                    loading = busy,
                                )
                            }
                            else -> {
                                ToolHintText("选择 JPEG 图片后自动读取拍摄信息。")
                            }
                        }
                        ToolHintText("图片不会上传，全部在浏览器内处理。")
                    }
                }
            }

            val rightPane: @Composable () -> Unit = {
                EpCard(
                    padding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
                    radius = 12.dp,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SectionLabel("结果")
                        if (error.isNotEmpty()) {
                            ToolErrorBox(error)
                        } else {
                            when (mode) {
                                "compress" -> {
                                    val c = compressed
                                    if (c == null) {
                                        ToolEmptyHint("选择图片并压缩后这里显示预览")
                                    } else {
                                        Image(
                                            bitmap = c.bitmap,
                                            contentDescription = "压缩后的图片预览",
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(max = 320.dp)
                                                .clip(RoundedCornerShape(10.dp)),
                                        )
                                        val delta = file?.let { toolDeltaText(it.size, c.size) } ?: ""
                                        Text(
                                            text = "${c.width} × ${c.height} · ${toolFileSize(c.size)} ($delta)",
                                            color = palette.text2,
                                            fontSize = 12.5.sp,
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            EpButton(
                                                text = "下载图片",
                                                onClick = {
                                                    val ok = saveToolBytes(context, c.bytes, "compressed.${c.ext}", c.mime)
                                                    showToolToast(context, if (ok) "已开始下载" else "下载失败")
                                                },
                                                small = true,
                                            )
                                            EpButton(
                                                text = "复制 Data URI",
                                                onClick = {
                                                    copyToolText(context, c.dataUrl, "已复制", "复制失败，请手动选择")
                                                },
                                                small = true,
                                            )
                                        }
                                    }
                                }
                                "favicon" -> {
                                    val result = ico
                                    if (result == null) {
                                        ToolEmptyHint("选择图片并生成后这里显示结果")
                                    } else {
                                        Text(
                                            text = "${result.count} 个尺寸 · ${toolFileSize(result.bytes.size.toLong())}",
                                            color = palette.text2,
                                            fontSize = 12.5.sp,
                                        )
                                        EpButton(
                                            text = "下载 ICO",
                                            onClick = {
                                                val ok = saveToolBytes(context, result.bytes, "favicon.ico", "image/x-icon")
                                                showToolToast(context, if (ok) "已开始下载" else "下载失败")
                                            },
                                            small = true,
                                        )
                                    }
                                }
                                else -> {
                                    val result = exif
                                    if (result == null) {
                                        ToolEmptyHint("选择图片后这里显示拍摄信息")
                                    } else if (!result.hasExif) {
                                        ToolEmptyHint("这张图片没有可读取的拍摄信息")
                                    } else {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(8.dp))
                                                .border(1.dp, palette.border, RoundedCornerShape(8.dp)),
                                        ) {
                                            result.tags.forEachIndexed { idx, tag ->
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .background(if (idx % 2 == 0) palette.bg2 else androidx.compose.ui.graphics.Color.Transparent)
                                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                ) {
                                                    Text(
                                                        text = tag.name,
                                                        color = palette.text2,
                                                        fontSize = 12.5.sp,
                                                        modifier = Modifier.weight(1f),
                                                    )
                                                    Text(
                                                        text = tag.value,
                                                        color = palette.text,
                                                        fontSize = 12.5.sp,
                                                        fontWeight = FontWeight.Normal,
                                                        modifier = Modifier.weight(1.4f),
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

            if (isTablet) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Column(modifier = Modifier.weight(5f)) { leftPane() }
                    Column(modifier = Modifier.weight(4f)) { rightPane() }
                }
            } else {
                leftPane()
                rightPane()
            }
        }
    }
}
