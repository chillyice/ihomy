package top.ihomy.app.nativeclient.features.album

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import top.ihomy.app.nativeclient.AppEnvironment
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.VISIBILITY_OPTIONS
import top.ihomy.app.nativeclient.core.models.SharedFrom
import top.ihomy.app.nativeclient.core.net.ApiError
import top.ihomy.app.nativeclient.core.theme.Palette
import top.ihomy.app.nativeclient.features.home.formatDateTime
import top.ihomy.app.nativeclient.features.home.formatPhotoDate
import top.ihomy.app.nativeclient.features.home.formatRelativeTime
import java.io.File
import java.io.InputStream
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import kotlin.math.roundToInt

// ---------- 文案(对齐 frontend/src/i18n/zh-CN.js) ----------

internal object AlbumText {
    const val CANCEL = "取消"
    const val SAVE = "保存"
    const val SAVE_SUCCESS = "保存成功"
    const val SAVED = "已保存"
    const val DELETE = "删除"
    const val EDIT = "编辑"
    const val CLOSE = "关闭"
    const val CONFIRM = "确定"
    const val TIP = "提示"
    const val DELETED = "已删除"
    const val MORE = "更多"
    const val RETRY = "重试"
    const val LOAD_FAILED = "加载失败"
    const val SELECT = "选择"
    const val DELETE_SELECTED = "删除所选"
    const val TITLE = "相册"
    const val SELECT_ALL = "全选"
    const val VIEW_GRID = "网格视图"
    const val VIEW_LIST = "列表视图"
    const val DELETE_CONFIRM_TITLE = "删除确认"
    const val SHARE_FAILED = "分享没有完成，请稍后再试"
    const val CAN_SHARE_FALSE = "当前设置下，你不能再把这条内容分享到圈外。"
    const val AUDIENCE_NO_TARGET = "还没有勾选具体家庭，保存后仍然只有自家人能看到。"
    const val AUDIENCE_SAVE_FAILED = "内容已保存，但分享没有设置成功"
    const val LINK_COPIED = "分享链接已复制"
    const val COPY_FAILED = "复制失败，请手动复制"
    const val PRIVATE_BLOCKED = "私密内容不能分享到聊天室"
    const val UPLOAD_SUCCESS = "上传成功"
    const val CAPTURE_FAILED = "拍照上传没有成功，请再试一次"
    const val PHOTO_FALLBACK_NAME = "未命名照片"
    const val REFRESH_STARTED = "刷新已开始，完成后将通知你"
    const val EMPTY_PHOTO_HINT = "相册还是空的，上传第一张照片吧"
    const val NO_PUBLIC_PHOTOS = "相册暂无公开照片"
    const val NO_PUBLIC_ALBUM = "暂无公开相册"
    const val EMPTY_ALBUM_HINT = "还没有相册，去创建一个吧"
    const val PICK_ALBUM_HINT = "从左侧选择一个相册"
    const val BATCH_MIXED_CONFIRM = "确定删除所选 %d 个相册和 %d 张照片？相册将连同内部照片一并删除（映射相册仅解除映射，设备文件不受影响），不可恢复。"
    const val BATCH_DELETE_CONFIRM = "确定删除所选 %d 项？相册内照片将一并删除，不可恢复"
    const val BATCH_UNMAP_CONFIRM = "所选 %d 项含映射相册：解除映射仅取消与设备的关联，设备文件不受影响；普通相册将连同照片删除。确定继续？"
    const val PHOTO_DELETE_CONFIRM = "确认删除这张照片？"
    const val PHOTO_BATCH_DELETE_CONFIRM = "确定删除所选 %d 张照片？删除后不可恢复。"

    // 详情页 / 列表页补齐文案(逐条对齐 frontend/src/i18n/zh-CN.js)
    const val GRID_VIEW = "方块视图"
    const val LIST_VIEW = "列表视图"
    const val EDIT_NOTE = "备注"
    const val RECYCLE = "回收站"
    const val CANCEL_SELECT = "取消选择"
    const val UPLOAD_PHOTOS = "上传照片"
    const val TAKE_PHOTO = "拍照上传"
    const val SET_COVER = "设置封面"
    const val SHARE = "分享"
    const val REFRESH = "刷新"
    const val MAPPED_READ_ONLY = "只读映射"
    const val LAST_SYNCED = "更新于"
    const val NOTE_TITLE = "编辑照片备注"
    const val TITLE_PLACEHOLDER = "给这张照片起个标题（可选）"
    const val NOTE_PLACEHOLDER = "写点什么吧"
    const val AI_CAPTION = "AI 生成"
    const val AI_CAPTION_SELECTED = "AI 生成标题描述"
    const val AI_CAPTION_TOO_MANY = "一次最多生成 %d 张，请分批选择"
    const val AI_CAPTION_DONE = "已为 %d 张照片生成标题描述"
    const val AI_CAPTION_PARTIAL = "生成完成 %d 张，%d 张失败"
    const val MOVE_SELECTED = "移动到相册"
    const val MOVE_TARGET_PLACEHOLDER = "选择目标相册"
    const val MOVE_DONE = "已移动 %d 张照片"
    const val AUDIENCE_LABEL = "分享给哪些家庭"
    const val SELECTED_COUNT = "已选 %d 张照片"
    const val SELECTED_ALBUMS = "已选 %d 个相册"
    const val SELECTED_MIXED = "已选 %d 个相册、%d 张照片"
    const val PHOTO_COUNT = "%d 张"
    const val PHOTO_COUNT_LABEL = "%d 张照片"
    const val SUB_ALBUM_COUNT = "%d 个子相册"
    const val FAMILY_TITLE = "家庭相册"
    const val NEW_ALBUM = "新建相册"
    const val EDIT_ALBUM = "编辑相册"
    const val ALBUM_NAME = "相册名"
    const val VISIBILITY = "可见范围"
    const val NAME_PLACEHOLDER = "如：宝宝成长、旅行回忆"
    const val NAME_REQUIRED = "请输入相册名称"
    const val DELETE_CONFIRM = "确认删除相册「%s」？相册内照片将一并删除"
    const val UNMAP_CONFIRM = "确认解除「%s」的映射？仅取消与%s的关联，设备上的文件不受影响"
    const val FROM_TEXT = "来自 %s"
    const val SEARCH_PLACEHOLDER = "搜索相册"
    const val FILTER_SOURCE = "来源"
    const val ALL_SOURCES = "全部来源"
    const val LOCAL_UPLOAD = "本地上传"
    const val FILTER_TYPE = "类型"
    const val ALL_TYPES = "全部类型"
    const val SYNC_FROM_DEVICE = "从设备同步"
    const val BACKUP_TOOLBAR = "手机备份"
    const val CASCADE_TITLE = "照片瀑布"
    const val CHAT_LINK_COPIED = "已复制照片链接，请到聊天室粘贴发送"
}

/** 对齐 vue-i18n 的 {n} / {name} 占位替换 */
internal fun albumFormat(template: String, vararg args: Any): String =
    String.format(java.util.Locale.ROOT, template, *args)

// ---------- 可见范围(对齐 frontend/src/utils/visibility.js) ----------

internal val ALBUM_VISIBILITY_OPTIONS: List<Pair<String, String>> = VISIBILITY_OPTIONS

internal fun albumVisibility(album: AlbumRow): String =
    album.visibility ?: if (album.type == "private") "PRIVATE" else "PUBLIC"

internal fun visibilityLabel(value: String): String =
    ALBUM_VISIBILITY_OPTIONS.firstOrNull { it.first == value }?.second ?: "公开"

internal fun visibilityColor(value: String, palette: Palette): Color = when {
    palette.isWarm -> if (value == "PRIVATE") palette.accent else palette.brand
    else -> when (value) {
        "CIRCLE" -> Color(0xE07E57C2)
        "FAMILY" -> Color(0xE04C9174)
        "PRIVATE" -> Color(0xE6E6A23C)
        else -> Color(0xD92E74B5)
    }
}

internal fun sharedFromDisplay(s: SharedFrom?): String = sharedFromText(s)

internal fun sharedFromText(s: SharedFrom?): String {
    val name = s?.alias?.takeIf { it.isNotBlank() } ?: s?.familyName.orEmpty()
    return "来自 $name"
}

internal fun albumCoverRaw(album: AlbumRow): String? =
    album.coverPhotoUrl?.takeIf { it.isNotBlank() }
        ?: album.cover?.takeIf { it.isNotBlank() }
        ?: album.coverUrl?.takeIf { it.isNotBlank() }

internal fun albumCover(album: AlbumRow): String? = albumThumbnailUrl(albumCoverRaw(album))

internal fun childCover(child: AlbumChildRow): String? =
    albumThumbnailUrl(
        child.cover?.takeIf { it.isNotBlank() }
            ?: child.coverPhotoUrl?.takeIf { it.isNotBlank() }
            ?: child.coverUrl?.takeIf { it.isNotBlank() },
    )

/** 对齐 frontend/src/utils/albumImages.js:缩略图只在 /files/pictures/ 与 file-signed 上加参数 */
internal fun albumThumbnailUrl(raw: String?): String? {
    val url = AppConfig.fileUrl(raw) ?: return null
    return when {
        url.contains("/files/pictures/") -> appendQuery(url, "thumb=1")
        url.contains("/api/storage/file-signed") -> appendQuery(url, "thumb=1&tv=2")
        else -> url
    }
}

internal fun originalPhotoUrl(raw: String?): String? = AppConfig.fileUrl(raw)

private fun appendQuery(url: String, query: String): String =
    if (url.contains("?")) "$url&$query" else "$url?$query"

/** 对齐 frontend/src/utils/shareId.js:混淆照片 ID,供分享链接 ?p= 使用 */
internal fun shareId(id: Long): String =
    ((id * 2654435761L) and 0xFFFFFFFFL).toString(36)

internal fun albumShareBase(album: AlbumRow): String {
    val token = album.shareToken?.takeIf { it.isNotBlank() } ?: return ""
    return "${AppConfig.webOrigin}/album/shared/$token"
}

internal fun photoShareUrl(base: String, photoId: Long): String = "$base?p=${shareId(photoId)}"

// ---------- 日期 / 状态 ----------

internal fun albumDate(value: String?): String = formatPhotoDate(value)

internal fun albumDateTime(value: String?): String = formatDateTime(value)

internal fun albumTimeAgo(value: String?): String = formatRelativeTime(value)

/** 查看器 / 瀑布用的 yyyy-MM-dd(避免纯日期串按 UTC 解析退一天,直接取日期部分) */
internal fun albumDayLabel(value: String?): String {
    val raw = value?.trim().orEmpty()
    if (raw.isEmpty()) return ""
    val dateOnly = Regex("""^(\d{4})-(\d{2})-(\d{2})""").find(raw)
    if (dateOnly != null && raw.length == 10) return raw
    val time = runCatching { java.time.LocalDateTime.parse(raw.replace(' ', 'T')).atZone(ZoneId.systemDefault()).toLocalDate() }.getOrNull()
        ?: runCatching { Instant.parse(raw).atZone(ZoneId.systemDefault()).toLocalDate() }.getOrNull()
        ?: return raw.take(10)
    return "${time.year}-${String.format("%02d", time.monthValue)}-${String.format("%02d", time.dayOfMonth)}"
}

internal fun syncStatusLabel(status: String?): String = when (status) {
    "VALID" -> "可访问"
    "OFFLINE" -> "设备离线或未授权"
    "MISSING" -> "设备目录已不存在"
    "SYNCING" -> "同步中"
    else -> ""
}

internal fun albumStatusText(album: AlbumRow): String = syncStatusLabel(album.syncStatus)

internal fun syncDeviceIcon(type: String?): String = when (type) {
    "BAIDU" -> "☁️"
    "NEXTCLOUD" -> "☁️"
    "WEBDAV" -> "🔗"
    "NAS" -> "🗄️"
    "MOUNT" -> "📁"
    "REMOTE" -> "🌐"
    else -> "💾"
}

internal fun syncRootPath(type: String?): String =
    if (type == "BAIDU" || type == "NEXTCLOUD" || type == "WEBDAV") "/" else ""

internal fun joinStoragePath(parent: String, name: String): String =
    if (parent.isBlank() || parent == "/") "/$name" else "${parent.trimEnd('/')}/$name"

// ---------- 本机偏好(替代 Web localStorage) ----------

internal const val ALBUM_PREFS_NAME = "ihomy_album"
private const val KEY_VIEW_ALBUM = "ihomy:view:album"
private const val KEY_VIEW_ALBUM_PHOTOS = "ihomy:view:album-photos"
private const val KEY_CHILD_VIEW = "ihomy:album:childView"
private const val KEY_PENDING_SYNC = "ihomy:syncTasks"

internal fun albumPrefs(context: Context) =
    context.getSharedPreferences(ALBUM_PREFS_NAME, Context.MODE_PRIVATE)

internal fun readAlbumViewMode(context: Context): String =
    albumPrefs(context).getString(KEY_VIEW_ALBUM, "grid")?.takeIf { it == "list" } ?: "grid"

internal fun writeAlbumViewMode(context: Context, value: String) {
    albumPrefs(context).edit().putString(KEY_VIEW_ALBUM, value).apply()
}

internal fun readPhotoViewMode(context: Context): String =
    albumPrefs(context).getString(KEY_VIEW_ALBUM_PHOTOS, "grid")?.takeIf { it == "list" } ?: "grid"

internal fun writePhotoViewMode(context: Context, value: String) {
    albumPrefs(context).edit().putString(KEY_VIEW_ALBUM_PHOTOS, value).apply()
}

internal fun readChildViewMode(context: Context): String =
    albumPrefs(context).getString(KEY_CHILD_VIEW, "grid")?.takeIf { it == "list" } ?: "grid"

internal fun writeChildViewMode(context: Context, value: String) {
    albumPrefs(context).edit().putString(KEY_CHILD_VIEW, value).apply()
}

internal fun albumMemoryKey(userId: Long?, familyId: Long?): String =
    "ihomy:album:last:${userId ?: "guest"}:${familyId ?: ""}"

internal fun readLastAlbumId(context: Context, key: String): Long? =
    albumPrefs(context).getString(key, null)?.toLongOrNull()

internal fun writeLastAlbumId(context: Context, key: String, albumId: Long) {
    albumPrefs(context).edit().putString(key, albumId.toString()).apply()
}

/** 对齐 frontend/src/utils/albumImages.js preferredAlbum */
internal fun preferredAlbumId(albums: List<AlbumRow>, roots: List<AlbumRow>, savedId: Long?): Long? {
    if (roots.isEmpty()) return null
    if (savedId != null) {
        val byId = albums.associateBy { it.id }
        var current = byId[savedId]
        var guard = 0
        while (current != null && current.parentId != null && guard++ < 32) {
            current = byId[current.parentId]
        }
        val rootId = current?.id
        if (rootId != null && roots.any { it.id == rootId }) return rootId
    }
    val withPhotos = roots.firstOrNull { (it.totalPhotoCount ?: it.photoCount ?: 0) > 0 }
    return (withPhotos ?: roots.first()).id
}

// ---------- 剪贴板 / Toast / 错误文案 ----------

internal fun toast(context: Context, message: String) {
    Toast.makeText(context.applicationContext, message, Toast.LENGTH_SHORT).show()
}

internal fun errorText(e: Exception, fallback: String = "操作失败"): String =
    (e as? ApiError)?.userMessage?.takeIf { it.isNotBlank() } ?: e.message?.takeIf { it.isNotBlank() } ?: fallback

internal fun copyToClipboard(context: Context, text: String): Boolean {
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
    return runCatching {
        manager.setPrimaryClip(ClipData.newPlainText("ihomy", text))
        true
    }.getOrDefault(false)
}

// ---------- 文件下载 / 系统分享 ----------

private fun mimeFromName(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
    "png" -> "image/png"
    "webp" -> "image/webp"
    "gif" -> "image/gif"
    "heic", "heif" -> "image/heic"
    "mov" -> "video/quicktime"
    "mp4" -> "video/mp4"
    else -> "image/jpeg"
}

internal fun downloadFileName(url: String, fallback: String): String {
    val raw = url.substringBefore('?').substringAfterLast('/').trim()
    val name = raw.ifBlank { fallback }
    return if (name.contains('.')) name else "$name.jpg"
}

private suspend fun streamToDownloads(
    context: Context,
    env: AppEnvironment,
    url: String,
    filename: String,
    mime: String,
): Uri? = withContext(Dispatchers.IO) {
    try {
        val builder = Request.Builder().url(url)
        if (url.startsWith(AppConfig.webOrigin)) {
            val token = env.session.accessTokenSnapshot()
            if (token.isNotEmpty()) builder.header("Authorization", "Bearer $token")
        }
        env.imageOkHttpClient.newCall(builder.build()).execute().use { response ->
            if (!response.isSuccessful) return@withContext null
            val body = response.body ?: return@withContext null
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, filename)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/ihomy")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: return@withContext null
            try {
                resolver.openOutputStream(uri)?.use { output ->
                    body.byteStream().use { input -> input.copyTo(output) }
                } ?: return@withContext null
                val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
                uri
            } catch (e: Exception) {
                runCatching { resolver.delete(uri, null, null) }
                null
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}

internal suspend fun downloadPhotoToDownloads(
    context: Context,
    env: AppEnvironment,
    url: String,
    filename: String,
): Boolean {
    val mime = mimeFromName(filename)
    return streamToDownloads(context, env, url, filename, mime) != null
}

/** 分享原图:壳内先下载到系统下载目录,再交给系统分享面板(无需 FileProvider) */
internal suspend fun sharePhotoFile(
    context: Context,
    env: AppEnvironment,
    url: String,
    title: String,
): Boolean {
    val filename = downloadFileName(url, "photo")
    val mime = mimeFromName(filename)
    val uri = streamToDownloads(context, env, url, filename, mime) ?: return false
    return try {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, title))
        true
    } catch (_: Exception) {
        false
    }
}

// ---------- 上传(流式落盘到缓存文件,不把整文件读进内存) ----------

private fun safeFileName(name: String): String {
    val cleaned = name.replace(Regex("""[\\/:*?"<>|]"""), "_").trim()
    return cleaned.ifBlank { "upload.bin" }
}

private fun displayNameFor(context: Context, uri: Uri): String? =
    runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull()

private fun resolveUploadName(context: Context, uri: Uri, index: Int): String {
    val fromProvider = displayNameFor(context, uri)?.takeIf { it.isNotBlank() }
    if (fromProvider != null) return safeFileName(fromProvider)
    val mime = context.contentResolver.getType(uri).orEmpty()
    val ext = when {
        mime.startsWith("video/quicktime") -> "mov"
        mime.startsWith("video/") -> "mp4"
        mime == "image/png" -> "png"
        mime == "image/webp" -> "webp"
        mime == "image/heic" || mime == "image/heif" -> "heic"
        else -> "jpg"
    }
    return "photo_${System.currentTimeMillis()}_$index.$ext"
}

private fun guessMime(context: Context, uri: Uri, name: String): String? =
    context.contentResolver.getType(uri)?.takeIf { it.isNotBlank() } ?: mimeFromName(name)

private fun copyUriToCache(context: Context, uri: Uri, name: String): File? {
    return try {
        val file = File(context.cacheDir, "album_${UUID.randomUUID()}_${safeFileName(name)}")
        val input = context.contentResolver.openInputStream(uri) ?: return null
        input.use { src -> file.outputStream().use { dst -> src.copyTo(dst) } }
        if (file.length() <= 0L) {
            file.delete()
            null
        } else file
    } catch (_: Exception) {
        null
    }
}

/**
 * 批量上传照片/视频(含实况照片:静态图 + 同名 MOV 一并提交,后端按同名配对)。
 * 文件先复制到缓存再以 multipart part 提交,结束后清理临时文件。
 */
internal suspend fun uploadAlbumUris(
    env: AppEnvironment,
    context: Context,
    albumId: Long,
    uris: List<Uri>,
) {
    if (uris.isEmpty()) return
    val tempFiles = mutableListOf<File>()
    try {
        val parts = withContext(Dispatchers.IO) {
            uris.mapIndexedNotNull { index, uri ->
                val name = resolveUploadName(context, uri, index)
                val file = copyUriToCache(context, uri, name)
                if (file == null) {
                    null
                } else {
                    tempFiles.add(file)
                    val mime = guessMime(context, uri, name)
                    MultipartBody.Part.createFormData(
                        "files",
                        name,
                        file.asRequestBody(mime?.toMediaTypeOrNull()),
                    )
                }
            }
        }
        if (parts.isEmpty()) throw IllegalStateException("没有读到文件，请从文件管理器重试")
        env.api.postMultipart<Unit>("/album/$albumId/photos", parts)
    } finally {
        withContext(Dispatchers.IO) { tempFiles.forEach { runCatching { it.delete() } } }
    }
}

internal suspend fun uploadAlbumCover(
    env: AppEnvironment,
    context: Context,
    albumId: Long,
    uri: Uri,
) {
    val file = withContext(Dispatchers.IO) {
        val name = resolveUploadName(context, uri, 0)
        val copied = copyUriToCache(context, uri, name) ?: throw IllegalStateException("没有读到文件，请从文件管理器重试")
        copied to guessMime(context, uri, name)
    }
    try {
        withContext(Dispatchers.IO) {
            val part = MultipartBody.Part.createFormData(
                "file",
                file.first.name.substringAfter("album_").substringAfter("_"),
                file.first.asRequestBody(file.second?.toMediaTypeOrNull()),
            )
            env.api.postMultipart<Unit>("/album/$albumId/cover", listOf(part))
        }
    } finally {
        withContext(Dispatchers.IO) { runCatching { file.first.delete() } }
    }
}

/** 整机拍照上传:无 CAMERA 权限时用 TakePicturePreview 返回缩略 Bitmap,压缩成 JPEG 后按文件上传 */
internal suspend fun uploadAlbumBitmap(
    env: AppEnvironment,
    context: Context,
    albumId: Long,
    bitmap: Bitmap,
) {
    val file = withContext(Dispatchers.IO) {
        val target = File(context.cacheDir, "album_capture_${System.currentTimeMillis()}.jpg")
        target.outputStream().use { out -> bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out) }
        target
    }
    try {
        withContext(Dispatchers.IO) {
            val part = MultipartBody.Part.createFormData(
                "files",
                "capture_${System.currentTimeMillis()}.jpg",
                file.asRequestBody("image/jpeg".toMediaTypeOrNull()),
            )
            env.api.postMultipart<Unit>("/album/$albumId/photos", listOf(part))
        }
    } finally {
        withContext(Dispatchers.IO) { runCatching { file.delete() } }
    }
}

// ---------- 后台同步 store(对齐 frontend/src/stores/sync.js) ----------

/**
 * 相册/详情页「后台运行」后的全局同步轮询:
 * - 每 3s 轮询 GET /storage/sync/progress/{taskId};
 * - DONE 时 doneCount + 1(列表/详情观察它自动刷新)并提示;
 * - FAILED 或请求异常移除任务并提示失败;
 * - 任务 ID 存 SharedPreferences,页面重新进入时可恢复轮询。
 */
internal object AlbumSyncStore {
    private const val POLL_INTERVAL_MS = 3000L

    var doneCount by mutableStateOf(0)
        private set

    private val tasks = mutableSetOf<Long>()
    private var job: Job? = null
    private var envRef: AppEnvironment? = null
    private var appContext: Context? = null

    fun watch(env: AppEnvironment, context: Context, taskId: Long) {
        if (taskId <= 0L) return
        envRef = env
        appContext = context.applicationContext
        tasks.add(taskId)
        persist()
        ensureLoop()
    }

    fun restore(env: AppEnvironment, context: Context) {
        envRef = env
        appContext = context.applicationContext
        val stored = context.getSharedPreferences(ALBUM_PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_PENDING_SYNC, null)
            .orEmpty()
            .split(',')
            .mapNotNull { it.trim().toLongOrNull() }
            .filter { it > 0L }
        if (stored.isEmpty()) return
        tasks.addAll(stored)
        ensureLoop()
    }

    private fun persist() {
        val ctx = appContext ?: return
        ctx.getSharedPreferences(ALBUM_PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PENDING_SYNC, tasks.joinToString(","))
            .apply()
    }

    private fun ensureLoop() {
        if (job?.isActive == true) return
        val env = envRef ?: return
        job = env.scope.launch {
            while (tasks.isNotEmpty()) {
                delay(POLL_INTERVAL_MS)
                for (id in tasks.toList()) {
                    try {
                        val p = env.api.get<AlbumSyncProgress>("/storage/sync/progress/$id")
                        if (p.status == "DONE" || p.status == "FAILED") {
                            tasks.remove(id)
                            persist()
                            if (p.status == "DONE") {
                                doneCount += 1
                                toast(appContext ?: return@launch, p.message?.takeIf { it.isNotBlank() } ?: "同步完成")
                            } else {
                                toast(appContext ?: return@launch, p.message?.takeIf { it.isNotBlank() } ?: "同步失败")
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        tasks.remove(id)
                        persist()
                    }
                }
            }
            job = null
        }
    }
}

/** 供删除确认/批量确认计算进度百分比(测试与 UI 共用) */
internal fun syncProgressPercent(p: AlbumSyncProgress?): Int {
    if (p == null || p.totalDirs <= 0) return 0
    return ((p.doneDirs.toFloat() / p.totalDirs.toFloat()) * 100f).roundToInt().coerceIn(0, 100)
}
