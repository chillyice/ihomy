@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package top.ihomy.app.nativeclient.features.share

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import android.view.DragAndDropPermissions
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.mimeTypes
import androidx.compose.ui.draganddrop.toAndroidDragEvent
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.findActivity
import top.ihomy.app.nativeclient.core.design.EpGlyph
import top.ihomy.app.nativeclient.core.design.EpGlyphIcon
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpCard
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.EpRadio
import top.ihomy.app.nativeclient.core.design.EpScaffold
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.SectionLabel
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.models.AlbumItem
import top.ihomy.app.nativeclient.core.models.CreatedId
import top.ihomy.app.nativeclient.core.models.DiaryPayload
import top.ihomy.app.nativeclient.core.models.UploadResult
import top.ihomy.app.nativeclient.core.models.WishPayload
import top.ihomy.app.nativeclient.core.net.ApiError
import top.ihomy.app.nativeclient.core.theme.Palette
import top.ihomy.app.nativeclient.platform.ShareInboxManager
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

// ---------- 分享收件的数据模型(对齐前端 ShareInbox.vue / sharePhotos.js) ----------

private data class ShareItemUi(
    val index: Int,
    val kind: String,
    val name: String,
    val mime: String,
    val size: Long,
    val thumb: String? = null,
    val uri: Uri? = null,
    val path: String? = null,
)

private data class PayloadUi(
    val local: Boolean,
    val mode: String,
    val text: String,
    val subject: String,
    val receivedAt: Long,
    val files: List<ShareItemUi>,
    val skippedImages: Int = 0,
    val skippedDocs: Int = 0,
) {
    val images: List<ShareItemUi> get() = files.filter { it.mime.startsWith("image/") }
    val docs: List<ShareItemUi> get() = files.filter { !it.mime.startsWith("image/") }
}

@Serializable
private data class PhotoProgress(
    val owner: String,
    val receivedAt: Long,
    val album: Long,
    val strip: Boolean,
    val batch: String,
    val done: Int = 0,
)

@Serializable
private data class AlbumCreateBody(val name: String, val type: String = "public")

@Serializable
private data class VideoCreateBody(val title: String, val videoUrl: String, val mediaType: String = "movie")

@Serializable
private data class LibraryCreateBody(
    val title: String,
    val fileUrl: String,
    val fileFormat: String,
    val fileSize: Long,
    val visibility: String = "FAMILY",
)

private data class Materialized(
    val file: File,
    val name: String,
    val mime: String,
    val owned: Boolean,
)

private val inboxJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

private const val PREFS_SHARE_PROGRESS = "ihomy_share_photo_progress"
private const val KEY_SHARE_PROGRESS = "ihomy:photo-progress"
private const val PREFS_SHARE_META = "ihomy_share_inbox_meta"
private const val KEY_SHARE_OWNER = "owner:"
private const val ONE_HOUR_MS = 3_600_000L

// ---------- 文案(对齐 zh-CN shareInbox + deviceMessages) ----------

private object ShareText {
    const val title = "分享到家庭"
    const val lead = "这些内容是从别的应用分享过来的，挑一个地方存起来吧。"
    const val openLead = "这个文件是用 ihomy 打开的，挑一个地方存起来吧。"
    const val textTitle = "分享的文字"
    const val toWish = "存为愿望"
    const val toDiary = "存为日记"
    const val wishTitlePlaceholder = "给这个愿望起个名字"
    const val titleRequired = "请填写愿望标题"
    const val textRequired = "文字是空的"
    fun filesTitle(n: Int) = "分享的图片（$n 张）"
    fun docsTitle(n: Int) = "分享的文件（$n 个）"
    const val albumPick = "保存到哪个相册"
    const val albumNewPlaceholder = "或新建一个相册"
    const val albumRequired = "请选择相册，或填一个新相册名称"
    fun skippedImages(n: Int) = "有 $n 张图片太大或超出数量上限（单张最多 10MB、一次最多 9 张），没有带过来"
    fun skippedDocs(n: Int) = "有 $n 个文件超过 500MB，没有带过来"
    const val saveText = "保存"
    const val saveImages = "保存图片"
    const val saveToLibrary = "存到图书馆"
    const val saveToVideo = "存到放映厅"
    const val savedToLibrary = "已存到图书馆"
    const val savedToVideo = "已存到放映厅"
    const val saveToFile = "存到文件"
    const val savedToFile = "已存到家庭文件"
    const val saveAll = "全部保存"
    const val unsupportedType = "这个类型还存不进家庭"
    const val docTooLarge = "这个文件超过 500MB，存不进来"
    const val preparing = "正在保存…"
    const val untitled = "分享的文件"
    fun uploading(i: Int, n: Int) = "正在上传 $i/$n"
    const val saveOk = "已保存"
    const val discard = "不保存了"
    const val empty = "现在没有待保存的内容。在别的应用里点「分享」选 ihomy，就会到这里。"
    const val backHome = "回到首页"
    const val fail = "保存没有成功，请稍后再试"
    const val drop = "选择照片，或拖放照片到这里"
    const val strip = "移除定位等元数据（静态照片将重新编码）"
    const val format = "去定位支持 48 MB、1600 万像素以内的静态 JPEG、PNG、WebP。请转换或缩小照片后重试。"
    const val retry = "继续上传"
    fun progress(done: Int, total: Int) = "已保存 $done / $total 张"
    const val offline = "网络已断开，恢复后可继续上传。"
    const val failed = "上传未完成，请检查后继续。"
    const val scope = "账号或家庭已改变，请重新选择。"
    const val limit = "最多选择 10 张照片。"
}

private fun deviceMessage(message: String?): String = when (message) {
    "device.format" -> ShareText.format
    "device.offline" -> ShareText.offline
    "device.failed" -> ShareText.failed
    "device.scope" -> ShareText.scope
    "device.limit" -> ShareText.limit
    else -> ShareText.failed
}

private fun toast(context: Context, message: String) {
    Toast.makeText(context.applicationContext, message, Toast.LENGTH_SHORT).show()
}

private fun humanSize(n: Long): String {
    if (n < 0) return "—"
    if (n < 1024) return "$n B"
    val units = listOf("KB", "MB", "GB")
    var size = n / 1024.0
    var i = 0
    while (size >= 1024 && i < units.size - 1) {
        size /= 1024
        i++
    }
    val pattern = if (size >= 10) "%.0f %s" else "%.1f %s"
    return String.format(Locale.US, pattern, size, units[i])
}

private fun targetOf(file: ShareItemUi): String {
    val mime = file.mime.lowercase(Locale.ROOT)
    val name = file.name.lowercase(Locale.ROOT)
    if (mime.startsWith("video/")) return "video"
    if (
        mime == "application/pdf" ||
        mime == "application/epub+zip" ||
        mime == "text/plain" ||
        mime == "application/x-mobipocket-ebook" ||
        mime == "application/vnd.amazon.ebook" ||
        Regex("\\.(pdf|epub|txt|mobi)$").containsMatchIn(name)
    ) {
        return "library"
    }
    return "unsupported"
}

private fun titleOf(name: String): String {
    val base = name.replace(Regex("\\.[^.]+$"), "").trim()
    return base.take(120).ifBlank { ShareText.untitled }
}

private fun defaultWishTitle(raw: String): String {
    val line = raw.split("\n").firstOrNull().orEmpty().trim()
    return line.take(60)
}

private fun nowText(): String {
    val d = Date()
    return SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(d)
}

private fun isOnline(context: Context): Boolean {
    return try {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return true
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    } catch (_: Exception) {
        true
    }
}

// ---------- 断点续传状态(ihomy:photo-progress,1 小时有效) ----------

private fun readPhotoProgress(context: Context, owner: String, receivedAt: Long): PhotoProgress? {
    if (owner.isEmpty() || receivedAt <= 0L) return null
    if (System.currentTimeMillis() - receivedAt >= ONE_HOUR_MS) return null
    val raw = context.getSharedPreferences(PREFS_SHARE_PROGRESS, Context.MODE_PRIVATE)
        .getString(KEY_SHARE_PROGRESS, null) ?: return null
    return runCatching { inboxJson.decodeFromString<PhotoProgress>(raw) }.getOrNull()
        ?.takeIf { it.owner == owner && it.receivedAt == receivedAt }
}

private fun writePhotoProgress(context: Context, state: PhotoProgress) {
    runCatching {
        context.getSharedPreferences(PREFS_SHARE_PROGRESS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SHARE_PROGRESS, inboxJson.encodeToString(PhotoProgress.serializer(), state))
            .apply()
    }
}

private fun clearPhotoProgress(context: Context, owner: String, receivedAt: Long) {
    if (readPhotoProgress(context, owner, receivedAt) == null) return
    runCatching {
        context.getSharedPreferences(PREFS_SHARE_PROGRESS, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_SHARE_PROGRESS)
            .apply()
    }
}

private fun newBatchId(): String {
    val bytes = ByteArray(16)
    java.security.SecureRandom().nextBytes(bytes)
    return bytes.joinToString("") { "%02x".format(it) }
}

private fun guessMime(name: String): String = when (name.substringAfterLast('.', "").lowercase(Locale.ROOT)) {
    "jpg", "jpeg" -> "image/jpeg"
    "png" -> "image/png"
    "webp" -> "image/webp"
    "gif" -> "image/gif"
    "heic", "heif" -> "image/heic"
    "pdf" -> "application/pdf"
    "epub" -> "application/epub+zip"
    "txt" -> "text/plain"
    "mobi" -> "application/x-mobipocket-ebook"
    "mp4" -> "video/mp4"
    "mov" -> "video/quicktime"
    "mkv" -> "video/x-matroska"
    "webm" -> "video/webm"
    else -> "application/octet-stream"
}

private fun queryUriMeta(context: Context, uri: Uri): Triple<String, String, Long> {
    val resolver = context.contentResolver
    var name = ""
    var size = 0L
    runCatching {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameIdx >= 0) name = c.getString(nameIdx).orEmpty()
                val sizeIdx = c.getColumnIndex(OpenableColumns.SIZE)
                if (sizeIdx >= 0 && !c.isNull(sizeIdx)) size = c.getLong(sizeIdx)
            }
        }
    }
    val mime = resolver.getType(uri)?.takeIf { it.isNotBlank() } ?: guessMime(name)
    if (name.isBlank()) name = uri.lastPathSegment?.substringAfterLast('/') ?: "file"
    if (size <= 0L) {
        runCatching {
            resolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                if (afd.length >= 0) size = afd.length
            }
        }
    }
    return Triple(name, mime, size)
}

private suspend fun copyUriToCache(context: Context, uri: Uri): File = withContext(Dispatchers.IO) {
    val out = File.createTempFile("share_local_", ".tmp", context.cacheDir)
    try {
        val input = context.contentResolver.openInputStream(uri) ?: error("无法读取文件")
        input.use { src ->
            FileOutputStream(out).use { dst -> src.copyTo(dst) }
        }
        out
    } catch (e: Exception) {
        out.delete()
        throw e
    }
}

private suspend fun materialize(context: Context, item: ShareItemUi): Materialized {
    if (item.uri != null) {
        val file = copyUriToCache(context, item.uri)
        return Materialized(file = file, name = item.name.ifBlank { "share-${item.index + 1}" }, mime = item.mime.ifBlank { "application/octet-stream" }, owned = true)
    }
    return withContext(Dispatchers.IO) {
        val meta = ShareInboxManager.prepare(context, item.index).getOrElse { e ->
            throw IllegalStateException(e.message ?: "prepare_failed", e)
        }
        val path = meta.path ?: throw IllegalStateException("prepare_failed")
        val f = File(path)
        if (!f.isFile) throw IllegalStateException("prepare_failed")
        Materialized(
            file = f,
            name = meta.name.ifBlank { item.name.ifBlank { "share-${item.index + 1}" } },
            mime = meta.mime.ifBlank { item.mime.ifBlank { "application/octet-stream" } },
            owned = false,
        )
    }
}

// ---------- 去定位:复刻 sharePhotos.withoutLocation(校验 + 重新编码丢 EXIF) ----------

private fun readFully(input: InputStream, buf: ByteArray): Boolean {
    var off = 0
    while (off < buf.size) {
        val n = input.read(buf, off, buf.size - off)
        if (n < 0) return false
        off += n
    }
    return true
}

private fun skipFully(input: InputStream, count: Long): Boolean {
    var left = count
    if (left < 0) return false
    while (left > 0) {
        val skipped = input.skip(left)
        if (skipped > 0) {
            left -= skipped
            continue
        }
        if (input.read() < 0) return false
        left--
    }
    return true
}

private fun checkStillImage(file: File, mime: String) {
    val len = file.length()
    if (len <= 0) throw IllegalStateException("device.format")
    if (mime == "image/png") {
        BufferedInputStream(FileInputStream(file)).use { input ->
            val sig = ByteArray(8)
            if (!readFully(input, sig)) throw IllegalStateException("device.format")
            val lenBuf = ByteArray(4)
            val typeBuf = ByteArray(4)
            var pos = 8L
            while (pos + 8 <= len) {
                if (!readFully(input, lenBuf) || !readFully(input, typeBuf)) break
                val type = String(typeBuf, Charsets.US_ASCII)
                if (type == "acTL" || type == "ANIM") throw IllegalStateException("device.format")
                val chunkLen = ((lenBuf[0].toLong() and 0xFF) shl 24) or
                    ((lenBuf[1].toLong() and 0xFF) shl 16) or
                    ((lenBuf[2].toLong() and 0xFF) shl 8) or
                    (lenBuf[3].toLong() and 0xFF)
                val skip = chunkLen + 4
                if (skip < 0 || pos + 8 + skip > len) break
                if (!skipFully(input, skip)) break
                pos += 8 + skip
            }
        }
    } else if (mime == "image/webp") {
        BufferedInputStream(FileInputStream(file)).use { input ->
            val header = ByteArray(12)
            if (!readFully(input, header)) throw IllegalStateException("device.format")
            val sizeBuf = ByteArray(4)
            val typeBuf = ByteArray(4)
            var pos = 12L
            while (pos + 8 <= len) {
                if (!readFully(input, typeBuf) || !readFully(input, sizeBuf)) break
                val fourcc = String(typeBuf, Charsets.US_ASCII)
                if (fourcc == "ANIM" || fourcc == "ACTL") throw IllegalStateException("device.format")
                val chunkSize = (sizeBuf[0].toLong() and 0xFF) or
                    ((sizeBuf[1].toLong() and 0xFF) shl 8) or
                    ((sizeBuf[2].toLong() and 0xFF) shl 16) or
                    ((sizeBuf[3].toLong() and 0xFF) shl 24)
                val skip = chunkSize + (chunkSize and 1L)
                if (skip < 0 || pos + 8 + skip > len) break
                if (!skipFully(input, skip)) break
                pos += 8 + skip
            }
        }
    }
}

private fun orientationMatrix(orientation: Int): Matrix? = when (orientation) {
    ExifInterface.ORIENTATION_ROTATE_90 -> Matrix().apply { postRotate(90f) }
    ExifInterface.ORIENTATION_ROTATE_180 -> Matrix().apply { postRotate(180f) }
    ExifInterface.ORIENTATION_ROTATE_270 -> Matrix().apply { postRotate(270f) }
    ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> Matrix().apply { postScale(-1f, 1f) }
    ExifInterface.ORIENTATION_FLIP_VERTICAL -> Matrix().apply { postScale(1f, -1f) }
    ExifInterface.ORIENTATION_TRANSPOSE -> Matrix().apply {
        postRotate(90f)
        postScale(-1f, 1f)
    }
    ExifInterface.ORIENTATION_TRANSVERSE -> Matrix().apply {
        postRotate(270f)
        postScale(-1f, 1f)
    }
    else -> null
}

private fun withoutLocation(context: Context, src: File, mimeRaw: String, index: Int): Pair<File, String> {
    val mime = mimeRaw.lowercase(Locale.ROOT)
    if (mime != "image/jpeg" && mime != "image/png" && mime != "image/webp") {
        throw IllegalStateException("device.format")
    }
    if (src.length() > 48L * 1024 * 1024) throw IllegalStateException("device.format")
    if (mime != "image/jpeg") checkStillImage(src, mime)

    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(src.absolutePath, bounds)
    val width = bounds.outWidth
    val height = bounds.outHeight
    if (width <= 0 || height <= 0 || width.toLong() * height.toLong() > 16_000_000L) {
        throw IllegalStateException("device.format")
    }
    val decoded = BitmapFactory.decodeFile(src.absolutePath) ?: throw IllegalStateException("device.format")
    val orientation = runCatching {
        ExifInterface(src.absolutePath).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
    val matrix = orientationMatrix(orientation)
    val oriented: Bitmap = if (matrix != null && !matrix.isIdentity) {
        try {
            val transformed = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            if (transformed !== decoded) decoded.recycle()
            transformed
        } catch (e: Exception) {
            decoded.recycle()
            throw IllegalStateException("device.format", e)
        }
    } else {
        decoded
    }
    val ext = mime.substringAfter('/')
    val out = File(context.cacheDir, "share_strip_${UUID.randomUUID()}.$ext")
    try {
        val format = when (mime) {
            "image/png" -> Bitmap.CompressFormat.PNG
            "image/webp" -> Bitmap.CompressFormat.WEBP
            else -> Bitmap.CompressFormat.JPEG
        }
        var ok = false
        FileOutputStream(out).use { fos ->
            ok = oriented.compress(format, 94, fos)
        }
        if (!ok || out.length() <= 0L) throw IllegalStateException("device.format")
        return out to "ihomy-${index + 1}.$ext"
    } catch (e: Exception) {
        out.delete()
        if (e is IllegalStateException && e.message == "device.format") throw e
        throw IllegalStateException("device.format", e)
    } finally {
        runCatching { oriented.recycle() }
    }
}

// ---------- 页面 ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ShareInboxScreen(
    refreshKey: Long,
    onBack: () -> Unit,
    onDone: (String) -> Unit,
) {
    val env = LocalEnvironment.current
    val context = LocalContext.current
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    val sessionState by env.session.state.collectAsState()
    val owner = remember(sessionState) {
        val u = env.session.currentUserSnapshot()
        if (u != null && u.id != 0L) "${u.id}:${u.familyId ?: ""}" else ""
    }

    var payload by remember { mutableStateOf<PayloadUi?>(null) }
    var text by remember { mutableStateOf("") }
    var textTarget by remember { mutableStateOf("wish") }
    var wishTitle by remember { mutableStateOf("") }
    var albums by remember { mutableStateOf<List<AlbumItem>>(emptyList()) }
    var albumId by remember { mutableStateOf<Long?>(null) }
    var newAlbumName by remember { mutableStateOf("") }
    var strip by remember { mutableStateOf(false) }
    var attempted by remember { mutableStateOf(false) }
    var batch by remember { mutableStateOf<PhotoProgress?>(null) }
    var savingText by remember { mutableStateOf(false) }
    var savingFiles by remember { mutableStateOf(false) }
    var uploaded by remember { mutableStateOf(0) }
    var savingDocIndex by remember { mutableStateOf<Int?>(null) }
    var savingAllDocs by remember { mutableStateOf(false) }
    var savedDocs by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var savingFamilyIndex by remember { mutableStateOf<Int?>(null) }
    var savedToFamily by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var lastOwner by remember { mutableStateOf(owner) }

    fun ownerNow(): String {
        val u = env.session.currentUserSnapshot() ?: return ""
        return if (u.id != 0L) "${u.id}:${u.familyId ?: ""}" else ""
    }

    fun applyPayload(p: PayloadUi) {
        val currentOwner = ownerNow()
        payload = p
        albumId = null
        newAlbumName = ""
        val restored = if (p.local) null else readPhotoProgress(context, currentOwner, p.receivedAt)
        batch = restored
        attempted = restored != null
        strip = restored?.strip ?: false
        if (restored != null) albumId = restored.album
        text = p.text
        wishTitle = defaultWishTitle(p.text)
        textTarget = if (p.text.length > 500) "diary" else "wish"
        uploaded = restored?.done ?: 0
        savedDocs = emptySet()
        savedToFamily = emptySet()
    }

    suspend fun loadAlbums() {
        runCatching {
            val raw = env.api.get<kotlinx.serialization.json.JsonElement>("/album/list")
            val arr: JsonArray? = when (raw) {
                is JsonArray -> raw
                is JsonObject -> (raw["items"] as? JsonArray) ?: (raw["records"] as? JsonArray) ?: (raw["list"] as? JsonArray)
                else -> null
            }
            if (arr != null) {
                albums = inboxJson.decodeFromJsonElement(kotlinx.serialization.builtins.ListSerializer(AlbumItem.serializer()), arr)
            }
        }
    }

    // 账号/家庭切换:与 Web watch(owner) 一致,清空载荷并回到首页
    LaunchedEffect(owner) {
        if (owner != lastOwner) {
            lastOwner = owner
            payload = null
            albums = emptyList()
            text = ""
            wishTitle = ""
            batch = null
            attempted = false
            uploaded = 0
            onDone("/")
        }
    }

    // 加载系统分享/打开收件与相册列表
    LaunchedEffect(refreshKey, owner) {
        if (owner.isEmpty()) return@LaunchedEffect
        runCatching {
            val p = ShareInboxManager.pending(context)
            if (p.has) {
                // 校验收件归属:同一收到的内容被另一个账号/家庭打开时清掉
                val metaPrefs = context.getSharedPreferences(PREFS_SHARE_META, Context.MODE_PRIVATE)
                val savedOwner = metaPrefs.getString(KEY_SHARE_OWNER + p.receivedAt, null)
                if (savedOwner != null && savedOwner != owner) {
                    ShareInboxManager.clearPending(context, p.receivedAt)
                } else {
                    runCatching {
                        context.getSharedPreferences(PREFS_SHARE_META, Context.MODE_PRIVATE)
                            .edit()
                            .putString(KEY_SHARE_OWNER + p.receivedAt, owner)
                            .apply()
                    }
                    val current = payload
                    if (current == null || current.local || current.receivedAt != p.receivedAt) {
                        applyPayload(
                            PayloadUi(
                                local = false,
                                mode = p.mode,
                                text = p.text,
                                subject = p.subject,
                                receivedAt = p.receivedAt,
                                files = p.files.map { f ->
                                    ShareItemUi(
                                        index = f.index,
                                        kind = f.kind,
                                        name = f.name,
                                        mime = f.mime,
                                        size = f.size,
                                        thumb = f.thumb,
                                        uri = f.uri,
                                        path = f.path,
                                    )
                                },
                                skippedImages = p.skippedImages,
                                skippedDocs = p.skippedDocs,
                            ),
                        )
                    }
                }
            }
        }
        if (albums.isEmpty()) loadAlbums()
    }

    var picking by remember(owner) { mutableStateOf(false) }
    var pickerOwner by remember { mutableStateOf("") }
    var dropGrant by remember(owner) { mutableStateOf<DragAndDropPermissions?>(null) }
    DisposableEffect(owner) {
        onDispose { dropGrant?.release() }
    }
    LaunchedEffect(payload?.local) {
        if (payload?.local != true) {
            dropGrant?.release()
            dropGrant = null
        }
    }

    // 拖放和系统选择器使用同一批次。文件提供者可能从云端读取元数据，不能阻塞主线程。
    fun acceptPhotos(uris: List<Uri>, expected: String, grant: DragAndDropPermissions? = null): Boolean {
        if (payload != null || savingFiles || picking || expected.isEmpty() || ownerNow() != expected) {
            grant?.release()
            return false
        }
        if (uris.isEmpty() || uris.size > 10 || uris.any { it.scheme != "content" }) {
            grant?.release()
            if (uris.isNotEmpty()) toast(context, if (uris.size > 10) ShareText.limit else "读取图片失败")
            return false
        }
        picking = true
        scope.launch {
            var retained = false
            try {
                val files = withContext(Dispatchers.IO) {
                    uris.mapIndexedNotNull { idx, uri ->
                        val (name, mime, size) = queryUriMeta(context, uri)
                        if (!mime.startsWith("image/")) return@mapIndexedNotNull null
                        ShareItemUi(index = idx, kind = "image", name = name, mime = mime, size = size, uri = uri)
                    }
                }
                if (ownerNow() != expected || payload != null || savingFiles) return@launch
                if (files.size != uris.size) {
                    toast(context, "请选择图片文件")
                    return@launch
                }
                applyPayload(PayloadUi(
                    local = true, mode = "share", text = "", subject = "",
                    receivedAt = System.currentTimeMillis(), files = files,
                ))
                // 上传和预览均延后读取 URI。保留临时授权，直到草稿释放或账号切换。
                dropGrant = grant
                retained = true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (ownerNow() == expected) toast(context, "读取图片失败")
            } finally {
                if (!retained) grant?.release()
                picking = false
            }
        }
        return true
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        acceptPhotos(uris, pickerOwner)
        pickerOwner = ""
    }
    val receiveDrop by rememberUpdatedState<(DragAndDropEvent) -> Boolean> { event ->
        val native = event.toAndroidDragEvent()
        val clip = native.clipData
        val permission = runCatching { context.findActivity()?.requestDragAndDropPermissions(native) }.getOrNull()
        if (clip == null || permission == null) {
            permission?.release()
            toast(context, "读取图片失败")
            false
        } else {
            acceptPhotos(List(clip.itemCount) { clip.getItemAt(it).uri ?: Uri.EMPTY }, owner, permission)
        }
    }
    val photoDrop = remember {
        object : DragAndDropTarget {
            override fun onDrop(event: DragAndDropEvent): Boolean = receiveDrop(event)
        }
    }

    fun canBack(): Boolean =
        !savingFiles && !savingText && !savingAllDocs && savingDocIndex == null && savingFamilyIndex == null

    suspend fun finish(to: String, expected: PayloadUi) {
        if (payload !== expected) return
        clearPhotoProgress(context, ownerNow(), expected.receivedAt)
        if (!expected.local) {
            val cleared = ShareInboxManager.clearPending(context, expected.receivedAt)
            if (!cleared) return
        }
        if (payload !== expected) return
        payload = null
        toast(context, ShareText.saveOk)
        onDone(to)
    }

    suspend fun discard() {
        val p = payload ?: return
        clearPhotoProgress(context, ownerNow(), p.receivedAt)
        if (!p.local) {
            val cleared = ShareInboxManager.clearPending(context, p.receivedAt)
            if (!cleared) return
        }
        payload = null
        onDone("/")
    }

    fun handleBack() {
        if (!canBack()) return
        val p = payload
        if (p?.local == true) {
            payload = null
            return
        }
        if (p == null) {
            onDone("/album")
            return
        }
        onBack()
    }

    BackHandler(onBack = { handleBack() })

    fun saveText() {
        val draft = payload ?: return
        val content = text.trim()
        if (content.isEmpty()) {
            toast(context, ShareText.textRequired)
            return
        }
        if (savingText) return
        savingText = true
        scope.launch {
            try {
                if (textTarget == "wish") {
                    val title = wishTitle.trim()
                    if (title.isEmpty()) {
                        toast(context, ShareText.titleRequired)
                        return@launch
                    }
                    env.api.post<CreatedId, WishPayload>(
                        "/wish",
                        WishPayload(title = title, reason = content.take(500), category = ""),
                    )
                    finish("/wish", draft)
                } else {
                    env.api.post<CreatedId, DiaryPayload>(
                        "/diary",
                        DiaryPayload(
                            content = content,
                            mood = "",
                            weather = "",
                            date = nowText(),
                            visibility = "PRIVATE",
                            doodle = null,
                        ),
                    )
                    finish("/diary", draft)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                toast(context, ShareText.fail)
            } finally {
                savingText = false
            }
        }
    }

    fun saveImages() {
        val draft = payload ?: return
        val images = draft.images
        if (images.isEmpty() || savingFiles || savingText || owner.isEmpty()) return
        val scopeOwner = owner
        fun stillValid(): Boolean = scopeOwner == ownerNow() && draft === payload
        savingFiles = true
        scope.launch {
            try {
                if (!isOnline(context)) throw IllegalStateException("device.offline")
                var targetId = albumId
                if (targetId == null) {
                    val name = newAlbumName.trim()
                    if (name.isEmpty()) {
                        toast(context, ShareText.albumRequired)
                        return@launch
                    }
                    val created = env.api.post<CreatedId, AlbumCreateBody>("/album", AlbumCreateBody(name = name, type = "public"))
                    if (!stillValid()) return@launch
                    targetId = created.id
                    if (targetId == null || targetId <= 0L) throw IllegalStateException("device.failed")
                    albumId = targetId
                }
                if (!stillValid()) return@launch
                val current = batch?.takeIf {
                    it.owner == scopeOwner && it.receivedAt == draft.receivedAt && it.album == targetId && it.strip == strip
                } ?: PhotoProgress(
                    owner = scopeOwner,
                    receivedAt = draft.receivedAt,
                    album = targetId,
                    strip = strip,
                    batch = newBatchId(),
                    done = 0,
                )
                batch = current
                attempted = true
                var state = current
                if (state.done > uploaded) uploaded = state.done
                writePhotoProgress(context, state)

                fun checkCanContinue() {
                    if (!stillValid()) throw IllegalStateException("device.scope")
                    if (System.currentTimeMillis() - draft.receivedAt >= ONE_HOUR_MS) {
                        throw IllegalStateException("device.scope")
                    }
                    if (!isOnline(context)) throw IllegalStateException("device.offline")
                }

                if (images.size > 10) throw IllegalStateException("device.limit")
                var i = state.done
                while (i < images.size) {
                    checkCanContinue()
                    val item = images[i]
                    var material: Materialized? = null
                    var strippedFile: File? = null
                    try {
                        material = materialize(context, item)
                        val uploadFile: File
                        val uploadName: String
                        val uploadMime: String
                        if (strip) {
                            val (out, name) = withContext(Dispatchers.IO) {
                                withoutLocation(context, material.file, material.mime, i)
                            }
                            strippedFile = out
                            uploadFile = out
                            uploadName = name
                            uploadMime = material.mime.lowercase(Locale.ROOT)
                        } else {
                            uploadFile = material.file
                            uploadName = material.name
                            uploadMime = material.mime
                        }
                        checkCanContinue()
                        val parts = listOf(
                            MultipartBody.Part.createFormData(
                                "files",
                                uploadName,
                                uploadFile.asRequestBody(uploadMime.toMediaTypeOrNull()),
                            ),
                            MultipartBody.Part.createFormData("shareId", "${state.batch}-$i"),
                        )
                        env.api.postMultipartLong<Unit>("/album/$targetId/photos", parts)
                        if (!stillValid()) throw IllegalStateException("device.scope")
                        state = state.copy(done = i + 1)
                        batch = state
                        uploaded = state.done
                        writePhotoProgress(context, state)
                        i++
                    } finally {
                        strippedFile?.delete()
                        if (material?.owned == true) {
                            withContext(NonCancellable + Dispatchers.IO) { runCatching { material.file.delete() } }
                        }
                    }
                }
                if (stillValid()) finish("/album/$targetId", draft)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (stillValid()) {
                    val msg = e.message.orEmpty()
                    toast(
                        context,
                        if (msg.startsWith("device.")) deviceMessage(msg) else ShareText.fail,
                    )
                }
            } finally {
                savingFiles = false
            }
        }
    }

    suspend fun saveOneDoc(doc: ShareItemUi, target: String): Boolean {
        var material: Materialized? = null
        return try {
            material = materialize(context, doc)
            val mat = material
            val mime = mat.mime.ifBlank { "application/octet-stream" }
            if (target == "video") {
                val part = MultipartBody.Part.createFormData(
                    "file",
                    mat.name,
                    mat.file.asRequestBody(mime.toMediaTypeOrNull()),
                )
                val up = env.api.postMultipartLong<UploadResult>("/video/upload", listOf(part))
                env.api.post<CreatedId, VideoCreateBody>(
                    "/video",
                    VideoCreateBody(title = titleOf(doc.name), videoUrl = up.url, mediaType = "movie"),
                )
            } else {
                val part = MultipartBody.Part.createFormData(
                    "file",
                    mat.name,
                    mat.file.asRequestBody(mime.toMediaTypeOrNull()),
                )
                val up = env.api.postMultipartLong<top.ihomy.app.nativeclient.features.library.LibraryUploadResult>(
                    "/library/upload",
                    listOf(part),
                )
                env.api.post<CreatedId, LibraryCreateBody>(
                    "/library",
                    LibraryCreateBody(
                        title = titleOf(doc.name),
                        fileUrl = up.url,
                        fileFormat = up.fileFormat,
                        fileSize = up.fileSize,
                        visibility = "FAMILY",
                    ),
                )
            }
            if (!savedDocs.contains(doc.index)) savedDocs = savedDocs + doc.index
            toast(context, if (target == "video") ShareText.savedToVideo else ShareText.savedToLibrary)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val msg = buildString {
                append(e.message.orEmpty())
                append(' ')
                if (e is ApiError.Business) append(e.code)
            }
            toast(context, if (Regex("too_large", RegexOption.IGNORE_CASE).containsMatchIn(msg)) ShareText.docTooLarge else ShareText.fail)
            false
        } finally {
            val mat = material
            if (mat?.owned == true) {
                withContext(NonCancellable + Dispatchers.IO) { runCatching { mat.file.delete() } }
            }
        }
    }

    fun saveDoc(doc: ShareItemUi) {
        if (savingAllDocs) return
        val draft = payload ?: return
        val target = targetOf(doc)
        if (target == "unsupported" || savedDocs.contains(doc.index)) return
        savingDocIndex = doc.index
        scope.launch {
            try {
                saveOneDoc(doc, target)
            } finally {
                savingDocIndex = null
            }
            val supported = draft.docs.filter { targetOf(it) != "unsupported" }
            if (supported.all { savedDocs.contains(it.index) }) {
                finish(if (target == "video") "/cinema" else "/library", draft)
            }
        }
    }

    fun saveAllDocs() {
        if (savingAllDocs) return
        val draft = payload ?: return
        savingAllDocs = true
        scope.launch {
            var lastTarget: String? = null
            try {
                val supported = draft.docs.filter { targetOf(it) != "unsupported" }
                for (doc in supported) {
                    if (savedDocs.contains(doc.index)) continue
                    savingDocIndex = doc.index
                    val target = targetOf(doc)
                    if (target == "unsupported") continue
                    val ok = saveOneDoc(doc, target)
                    if (ok) lastTarget = target
                }
            } finally {
                savingDocIndex = null
                savingAllDocs = false
            }
            if (lastTarget != null) {
                val supported = draft.docs.filter { targetOf(it) != "unsupported" }
                if (supported.all { savedDocs.contains(it.index) }) {
                    finish(if (lastTarget == "video") "/cinema" else "/library", draft)
                }
            }
        }
    }

    fun saveDocToFamily(doc: ShareItemUi) {
        if (savingFamilyIndex != null || savedToFamily.contains(doc.index)) return
        savingFamilyIndex = doc.index
        scope.launch {
            var material: Materialized? = null
            try {
                material = materialize(context, doc)
                val mat = material
                val part = MultipartBody.Part.createFormData(
                    "file",
                    mat.name,
                    mat.file.asRequestBody(mat.mime.ifBlank { "application/octet-stream" }.toMediaTypeOrNull()),
                )
                env.api.postMultipartLong<UploadResult>("/file/family/upload", listOf(part))
                if (!savedToFamily.contains(doc.index)) savedToFamily = savedToFamily + doc.index
                toast(context, ShareText.savedToFile)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = buildString {
                    append(e.message.orEmpty())
                    append(' ')
                    if (e is ApiError.Business) append(e.code)
                }
                toast(context, if (Regex("too_large", RegexOption.IGNORE_CASE).containsMatchIn(msg)) ShareText.docTooLarge else ShareText.fail)
            } finally {
                savingFamilyIndex = null
                val mat = material
                if (mat?.owned == true) {
                    withContext(NonCancellable + Dispatchers.IO) { runCatching { mat.file.delete() } }
                }
            }
        }
    }

    EpScaffold(
        title = ShareText.title,
        onBack = { handleBack() },
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            val current = payload
            if (current == null) {
                EpCard(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    padding = PaddingValues(18.dp),
                ) {
                    SectionLabel(ShareText.title)
                    Text(
                        text = ShareText.empty,
                        color = tipColor(palette),
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    val shape = RoundedCornerShape(16.dp)
                    val dropBg = palette.line
                    val canPick = payload == null && !picking && !savingFiles && owner.isNotEmpty()
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 16.dp)
                            .clip(shape)
                            .background(dropBg, shape)
                            .drawBehind {
                                val stroke = 1.dp.toPx()
                                drawRoundRect(
                                    color = palette.brand.copy(alpha = 0.52f),
                                    topLeft = Offset(stroke / 2, stroke / 2),
                                    size = Size(size.width - stroke, size.height - stroke),
                                    cornerRadius = CornerRadius(16.dp.toPx()),
                                    style = Stroke(width = stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))),
                                )
                            }
                            .dragAndDropTarget(
                                shouldStartDragAndDrop = { event -> canPick && event.mimeTypes().any { it.startsWith("image/") } },
                                target = photoDrop,
                            )
                            .epClickable(enabled = canPick) {
                                pickerOwner = owner
                                picker.launch(arrayOf("image/*"))
                            }
                            .padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            EpGlyphIcon(glyph = EpGlyph.Picture, tint = palette.primary, size = 26.dp)
                            Text(if (picking) "正在读取照片…" else ShareText.drop, color = palette.text2, fontSize = 14.sp, textAlign = TextAlign.Center)
                            Text(ShareText.limit, color = palette.text2, fontSize = 12.sp, lineHeight = 18.sp, textAlign = TextAlign.Center)
                        }
                    }
                    EpButton(text = ShareText.backHome, onClick = { onDone("/") })
                }
            } else {
                Text(
                    text = if (current.mode == "open") ShareText.openLead else ShareText.lead,
                    color = tipColor(palette),
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    modifier = Modifier.padding(bottom = 12.dp),
                )

                if (text.isNotEmpty()) {
                    EpCard(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
                        padding = PaddingValues(16.dp),
                    ) {
                        SectionLabel(ShareText.textTitle)
                        Spacer(Modifier.height(8.dp))
                        EpInput(
                            value = text,
                            onValueChange = { text = it.take(20000) },
                            placeholder = "",
                            singleLine = false,
                            maxLines = 5,
                            minHeight = 122.dp,
                            maxLength = 20000,
                        )
                        Text(
                            text = "${text.length}/20000",
                            color = palette.text2,
                            fontSize = 11.sp,
                            textAlign = TextAlign.End,
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        )
                        Row(
                            modifier = Modifier.padding(top = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            EpRadio(label = ShareText.toWish, selected = textTarget == "wish", onClick = { textTarget = "wish" })
                            EpRadio(label = ShareText.toDiary, selected = textTarget == "diary", onClick = { textTarget = "diary" })
                        }
                        if (textTarget == "wish") {
                            EpInput(
                                value = wishTitle,
                                onValueChange = { wishTitle = it.take(120) },
                                modifier = Modifier.padding(top = 10.dp),
                                placeholder = ShareText.wishTitlePlaceholder,
                                maxLength = 120,
                            )
                        }
                        Row(modifier = Modifier.padding(top = 12.dp)) {
                            EpButton(
                                text = ShareText.saveText,
                                onClick = { saveText() },
                                kind = EpButtonKind.Primary,
                                loading = savingText,
                                enabled = !savingFiles,
                            )
                        }
                    }
                }

                val images = current.images
                if (images.isNotEmpty()) {
                    EpCard(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
                        padding = PaddingValues(16.dp),
                    ) {
                        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                            val wide = landscape && maxWidth >= 820.dp
                            if (wide) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(28.dp),
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    Column(modifier = Modifier.weight(1.3f)) {
                                        SectionLabel(ShareText.filesTitle(images.size))
                                        ShareThumbs(images = images, palette = palette)
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        ShareImageControls(
                                            skippedImages = current.skippedImages,
                                            count = images.size,
                                            albums = albums,
                                            albumId = albumId,
                                            newAlbumName = newAlbumName,
                                            strip = strip,
                                            attempted = attempted,
                                            uploaded = uploaded,
                                            savingFiles = savingFiles,
                                            savingText = savingText,
                                            onSelectAlbum = { albumId = it; newAlbumName = "" },
                                            onNewAlbumName = { newAlbumName = it },
                                            onToggleStrip = { strip = !strip },
                                            onSave = { saveImages() },
                                        )
                                    }
                                }
                            } else {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    SectionLabel(ShareText.filesTitle(images.size))
                                    ShareThumbs(images = images, palette = palette)
                                    ShareImageControls(
                                        skippedImages = current.skippedImages,
                                        count = images.size,
                                        albums = albums,
                                        albumId = albumId,
                                        newAlbumName = newAlbumName,
                                        strip = strip,
                                        attempted = attempted,
                                        uploaded = uploaded,
                                        savingFiles = savingFiles,
                                        savingText = savingText,
                                        onSelectAlbum = { albumId = it; newAlbumName = "" },
                                        onNewAlbumName = { newAlbumName = it },
                                        onToggleStrip = { strip = !strip },
                                        onSave = { saveImages() },
                                    )
                                }
                            }
                        }
                    }
                }

                val docs = current.docs
                val supportedDocs = docs.filter { targetOf(it) != "unsupported" }
                if (docs.isNotEmpty()) {
                    EpCard(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
                        padding = PaddingValues(16.dp),
                    ) {
                        SectionLabel(ShareText.docsTitle(docs.size))
                        Spacer(Modifier.height(10.dp))
                        docs.forEachIndexed { idx, doc ->
                            val target = targetOf(doc)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = doc.name,
                                        color = palette.text,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = humanSize(doc.size),
                                        color = palette.text2,
                                        fontSize = 11.sp,
                                        modifier = Modifier.padding(top = 2.dp),
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    if (target != "unsupported") {
                                        if (savedDocs.contains(doc.index)) {
                                            Text(
                                                text = if (target == "video") ShareText.savedToVideo else ShareText.savedToLibrary,
                                                color = palette.text2,
                                                fontSize = 12.sp,
                                            )
                                        } else {
                                            EpButton(
                                                text = if (target == "video") ShareText.saveToVideo else ShareText.saveToLibrary,
                                                onClick = { saveDoc(doc) },
                                                loading = savingDocIndex == doc.index,
                                                enabled = !(savingText || savingFiles || savingAllDocs),
                                            )
                                        }
                                    } else {
                                        Text(
                                            text = ShareText.unsupportedType,
                                            color = palette.text2,
                                            fontSize = 12.sp,
                                        )
                                    }
                                    if (savedToFamily.contains(doc.index)) {
                                        Text(
                                            text = ShareText.savedToFile,
                                            color = palette.text2,
                                            fontSize = 12.sp,
                                        )
                                    } else {
                                        EpButton(
                                            text = ShareText.saveToFile,
                                            onClick = { saveDocToFamily(doc) },
                                            small = true,
                                            kind = EpButtonKind.Text,
                                            loading = savingFamilyIndex == doc.index,
                                            enabled = !(savingText || savingFiles || savingAllDocs),
                                        )
                                    }
                                }
                            }
                            if (idx < docs.lastIndex) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(0.5.dp)
                                        .background(palette.border),
                                )
                            }
                        }
                        if (current.skippedDocs > 0) {
                            Text(
                                text = ShareText.skippedDocs(current.skippedDocs),
                                color = tipColor(palette),
                                fontSize = 12.sp,
                                lineHeight = 18.sp,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                        if (supportedDocs.size > 1) {
                            Row(modifier = Modifier.padding(top = 12.dp)) {
                                EpButton(
                                    text = if (savingAllDocs) ShareText.preparing else ShareText.saveAll,
                                    onClick = { saveAllDocs() },
                                    kind = EpButtonKind.Primary,
                                    loading = savingAllDocs,
                                    enabled = !(savingText || savingFiles),
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    EpButton(
                        text = ShareText.discard,
                        onClick = { if (canBack()) scope.launch { discard() } },
                        enabled = canBack(),
                    )
                }
            }
        }
    }
}

private fun tipColor(palette: Palette): Color = palette.text2

@Composable
private fun ShareImageControls(
    skippedImages: Int,
    count: Int,
    albums: List<AlbumItem>,
    albumId: Long?,
    newAlbumName: String,
    strip: Boolean,
    attempted: Boolean,
    uploaded: Int,
    savingFiles: Boolean,
    savingText: Boolean,
    onSelectAlbum: (Long) -> Unit,
    onNewAlbumName: (String) -> Unit,
    onToggleStrip: () -> Unit,
    onSave: () -> Unit,
) {
    val palette = LocalPalette.current
    val albumEnabled = !(savingFiles || uploaded > 0)
    val newAlbumEnabled = !(savingFiles || albumId != null)
    val stripEnabled = !(savingFiles || uploaded > 0)
    if (skippedImages > 0) {
        Text(
            text = ShareText.skippedImages(skippedImages),
            color = tipColor(palette),
            fontSize = 12.sp,
            lineHeight = 18.sp,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        AlbumDropdown(
            albums = albums,
            selectedId = albumId,
            enabled = albumEnabled,
            placeholder = ShareText.albumPick,
            modifier = Modifier.widthIn(max = 320.dp),
            onSelect = onSelectAlbum,
        )
    }
    Row(modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
        EpInput(
            value = newAlbumName,
            onValueChange = onNewAlbumName,
            placeholder = ShareText.albumNewPlaceholder,
            maxLength = 40,
            enabled = newAlbumEnabled,
        )
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StripCheckbox(
            checked = strip,
            enabled = stripEnabled,
            label = ShareText.strip,
            onClick = onToggleStrip,
        )
    }
    if (attempted) {
        Text(
            text = ShareText.progress(uploaded, count),
            color = tipColor(palette),
            fontSize = 12.sp,
            lineHeight = 18.sp,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
    Row(modifier = Modifier.padding(top = 12.dp)) {
        EpButton(
            text = when {
                savingFiles -> ShareText.uploading(uploaded, count)
                attempted -> ShareText.retry
                else -> ShareText.saveImages
            },
            onClick = onSave,
            kind = EpButtonKind.Primary,
            loading = savingFiles,
            enabled = !savingText,
        )
    }
}

@Composable
private fun AlbumDropdown(
    albums: List<AlbumItem>,
    selectedId: Long?,
    enabled: Boolean,
    placeholder: String,
    modifier: Modifier = Modifier,
    onSelect: (Long) -> Unit,
) {
    val palette = LocalPalette.current
    var expanded by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    val inputBg = palette.card
    val borderColor = palette.border
    val selected = albums.firstOrNull { it.id == selectedId }
    Box(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp)
                .clip(shape)
                .background(inputBg, shape)
                .border(1.dp, borderColor, shape)
                .epClickable(enabled = enabled) { expanded = true }
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = selected?.name ?: placeholder,
                color = if (selected != null) palette.text else palette.text3,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(text = "▾", color = palette.text2, fontSize = 12.sp)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            albums.forEach { album ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = album.name,
                            color = palette.text,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    onClick = {
                        onSelect(album.id)
                        expanded = false
                    },
                )
            }
        }
    }
}

@Composable
private fun StripCheckbox(
    checked: Boolean,
    enabled: Boolean,
    label: String,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val boxShape = RoundedCornerShape(4.dp)
    val boxColor = when {
        !enabled -> palette.text3.copy(alpha = 0.4f)
        checked -> palette.primary
        else -> palette.text3.copy(alpha = 0.7f)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .epClickable(enabled = enabled, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(16.dp)
                .clip(boxShape)
                .background(if (checked && enabled) palette.primary else Color.Transparent, boxShape)
                .border(1.dp, boxColor, boxShape),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                Text(
                    text = "✓",
                    color = palette.brandText,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            color = if (enabled) palette.text else palette.text3,
            fontSize = 14.sp,
            lineHeight = 22.sp,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ShareThumbs(images: List<ShareItemUi>, palette: Palette) {
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        images.forEach { item -> ShareThumb(item = item, palette = palette) }
    }
}

@Composable
private fun ShareThumb(item: ShareItemUi, palette: Palette) {
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(initialValue = null, item.thumb, item.uri) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val thumb = item.thumb
                when {
                    !thumb.isNullOrBlank() && thumb.startsWith("data:image") -> decodeDataUrl(thumb)
                    item.uri != null -> {
                        val opts = BitmapFactory.Options().apply {
                            inSampleSize = 2
                        }
                        context.contentResolver.openInputStream(item.uri)?.use { stream ->
                            BitmapFactory.decodeStream(stream, null, opts)?.asImageBitmap()
                        }
                    }
                    else -> null
                }
            }.getOrNull()
        }
    }
    Box(
        modifier = Modifier
            .size(96.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(palette.bg),
        contentAlignment = Alignment.Center,
    ) {
        val image = bitmap
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = item.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                text = item.name,
                color = palette.text2,
                fontSize = 11.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(6.dp),
            )
        }
    }
}

private fun decodeDataUrl(raw: String): ImageBitmap? {
    val comma = raw.indexOf(',')
    if (comma < 0) return null
    val bytes = Base64.decode(raw.substring(comma + 1), Base64.DEFAULT)
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
}
