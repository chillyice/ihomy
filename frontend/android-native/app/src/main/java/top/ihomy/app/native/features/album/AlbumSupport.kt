package top.ihomy.app.nativeclient.features.album

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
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
import kotlinx.serialization.json.JsonElement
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
import top.ihomy.app.nativeclient.features.home.parseDateTime
import top.ihomy.app.nativeclient.features.home.formatPhotoDate
import top.ihomy.app.nativeclient.features.home.formatRelativeTime
import java.io.File
import java.time.Instant
import java.time.ZoneId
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

/** 公开相册使用原分享令牌。家庭和亲友圈仅提供需按当前家庭鉴权的站内地址。 */
internal fun albumShareBase(album: AlbumRow): String = when (album.visibility ?: album.type?.uppercase()) {
    "PUBLIC" -> album.shareToken?.takeIf { it.matches(Regex("[A-Za-z0-9_-]+")) }
        ?.let { "${AppConfig.webOrigin}/album/shared/$it" }.orEmpty()
    "FAMILY", "CIRCLE" -> if (album.id > 0) "/album/" + album.id else ""
    else -> ""
}

internal data class AlbumPhotoShare(val path: String, val publicLink: String?, val cover: String)

internal fun photoShareDestination(base: String, photo: PhotoRow): AlbumPhotoShare? {
    if (photo.id <= 0L || base.isEmpty() || photo.visibility?.uppercase() == "PRIVATE") return null
    // 分享页的精简照片没有 visibility；接口只返回 PUBLIC 照片。
    val token = base.substringAfter("/album/shared/", "")
    if (token.isNotEmpty() && (photo.visibility == null || photo.visibility == "PUBLIC")) {
        val path = photoShareUrl("/album/shared/$token", photo.id)
        // 设备中转链接含限时签名，不能把它作为封面快照写进消息。
        val cover = photo.url.takeIf { it.startsWith("/files/") && '?' !in it }.orEmpty()
        return AlbumPhotoShare(path, photoShareUrl(base, photo.id), cover)
    }
    val albumId = if (base.startsWith("/album/")) base.removePrefix("/album/").toLongOrNull() else photo.albumId
    if (albumId == null || albumId <= 0 || (photo.albumId != null && photo.albumId != albumId)) return null
    return AlbumPhotoShare(photoShareUrl("/album/$albumId", photo.id), null, "")
}

internal fun photoShareUrl(base: String, photoId: Long): String = "$base?p=${shareId(photoId)}"

// ---------- 日期 / 状态 ----------

internal fun albumDate(value: String?): String = formatPhotoDate(value)

internal fun albumDateTime(value: String?): String {
    val time = parseDateTime(value) ?: return ""
    val local = Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault())
    return local.format(java.time.format.DateTimeFormatter.ofPattern("yyyy/M/d HH:mm:ss"))
}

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
        val seen = mutableSetOf<Long>()
        while (current != null && current.parentId != null && seen.add(current.id)) {
            current = byId[current.parentId]
        }
        // 根相册只用于判断筛选可见性。与 Web 一样，记忆的是用户打开的那一级。
        val rootId = current?.takeIf { it.parentId == null }?.id
        if (rootId != null && roots.any { it.id == rootId }) return savedId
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
        if (AppConfig.isSiteUrl(url)) {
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

private fun checkUploadSession(env: AppEnvironment, generation: Long) {
    check(env.session.isLoggedIn && generation == env.session.sessionGeneration) {
        "账号或家庭已切换，请重新选择相册"
    }
}

internal suspend fun uploadAlbumUris(
    env: AppEnvironment,
    context: Context,
    albumId: Long,
    uris: List<Uri>,
) {
    if (uris.isEmpty()) return
    val generation = env.session.sessionGeneration
    AlbumUploadCache(context.cacheDir).useCopies {
        val (expected, parts) = withContext(Dispatchers.IO) {
            val files = uris.mapIndexed { index, uri ->
                val name = resolveUploadName(context, uri, index)
                AlbumUploadFile(name, guessMime(context, uri, name))
            }
            val count = expectedAlbumPhotos(files)
            val payload = files.mapIndexed { index, file ->
                val copy = stage(index) { context.contentResolver.openInputStream(uris[index]) }
                MultipartBody.Part.createFormData(
                    "files", file.name, copy.asRequestBody(file.mime?.toMediaTypeOrNull()),
                )
            }
            count to payload
        }
        checkUploadSession(env, generation)
        val saved = env.api.postMultipartLong<List<JsonElement>>("/album/$albumId/photos", parts)
        verifyAlbumUpload(expected, saved.size)
    }
}

internal suspend fun uploadAlbumCover(
    env: AppEnvironment,
    context: Context,
    albumId: Long,
    uri: Uri,
) {
    val generation = env.session.sessionGeneration
    AlbumUploadCache(context.cacheDir).useCopies {
        val part = withContext(Dispatchers.IO) {
            val name = resolveUploadName(context, uri, 0)
            val mime = guessMime(context, uri, name)
            val copy = stage(0) { context.contentResolver.openInputStream(uri) }
            MultipartBody.Part.createFormData("file", name, copy.asRequestBody(mime?.toMediaTypeOrNull()))
        }
        checkUploadSession(env, generation)
        env.api.postMultipartLong<Unit>("/album/$albumId/cover", listOf(part))
    }
}

internal suspend fun uploadCameraPhoto(env: AppEnvironment, albumId: Long, file: File) {
    val part = MultipartBody.Part.createFormData(
        "files", file.name, file.asRequestBody("image/jpeg".toMediaTypeOrNull()),
    )
    val saved = env.api.postMultipartLong<List<JsonElement>>("/album/$albumId/photos", listOf(part))
    verifyAlbumUpload(1, saved.size)
}

// ---------- 后台同步 store(对齐 frontend/src/stores/sync.js) ----------

/** 同一成员返回原家庭可以继续轮询；会话版本只拦截迟到响应，不影响持久化键。 */
internal data class AlbumSyncOwner(val userId: Long, val familyId: Long, val generation: Long) {
    val storageKey: String get() = "ihomy:syncTasks:$userId:$familyId"
}

internal fun albumSyncOwner(env: AppEnvironment): AlbumSyncOwner? {
    if (!env.session.isLoggedIn) return null
    val user = env.session.currentUserSnapshot() ?: return null
    val userId = user.id.takeIf { it > 0L } ?: return null
    val familyId = user.familyId?.takeIf { it > 0L } ?: return null
    return AlbumSyncOwner(userId, familyId, env.session.sessionGeneration)
}

internal fun pendingAlbumTasks(owner: AlbumSyncOwner, read: (String) -> String?): Set<Long> =
    read(owner.storageKey).orEmpty().split(',').mapNotNull { it.trim().toLongOrNull() }.filter { it > 0L }.toSet()

/** 仅从成员和家庭均匹配的键恢复。旧版无归属的 ihomy:syncTasks 不能推断归属。 */
internal object AlbumSyncStore {
    private const val POLL_INTERVAL_MS = 3000L

    var doneCount by mutableStateOf(0)
        private set

    private var polling: AlbumSyncOwner? = null
    private var job: Job? = null

    private fun tasks(context: Context, owner: AlbumSyncOwner): Set<Long> =
        pendingAlbumTasks(owner) { key -> albumPrefs(context).getString(key, null) }

    private fun persist(context: Context, owner: AlbumSyncOwner, tasks: Set<Long>) {
        val edit = albumPrefs(context).edit()
        if (tasks.isEmpty()) edit.remove(owner.storageKey) else edit.putString(owner.storageKey, tasks.joinToString(","))
        edit.apply()
    }

    fun watch(env: AppEnvironment, context: Context, taskId: Long, owner: AlbumSyncOwner) {
        if (taskId <= 0L) return
        // 弹窗退出时家庭可能已经切换，任务仍写回创建者，不能让新家庭接管。
        persist(context, owner, tasks(context, owner) + taskId)
        if (owner.storageKey == albumSyncOwner(env)?.storageKey) restore(env, context)
    }

    fun restore(env: AppEnvironment, context: Context) {
        val owner = albumSyncOwner(env)
        if (owner != polling) {
            job?.cancel()
            job = null
            polling = owner
        }
        if (owner == null || job?.isActive == true || tasks(context, owner).isEmpty()) return
        val app = context.applicationContext
        job = env.scope.launch {
            var failures = 0
            while (albumSyncOwner(env) == owner && tasks(app, owner).isNotEmpty()) {
                delay(POLL_INTERVAL_MS)
                var retry = false
                for (id in tasks(app, owner)) {
                    if (albumSyncOwner(env) != owner) return@launch
                    try {
                        val p = env.api.get<AlbumSyncProgress>("/storage/sync/progress/$id")
                        if (albumSyncOwner(env) != owner) return@launch
                        if (p.status != "DONE" && p.status != "FAILED") continue
                        persist(app, owner, tasks(app, owner) - id)
                        if (p.status == "DONE") doneCount += 1
                        val fallback = if (p.status == "DONE") "同步完成" else "同步失败"
                        toast(app, p.message?.takeIf { it.isNotBlank() } ?: fallback)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        if (albumSyncOwner(env) != owner) return@launch
                        val code = when (e) {
                            is ApiError.Business -> e.code
                            is ApiError.Http -> e.status
                            else -> null
                        }
                        if (code == 403 || code == 404) {
                            persist(app, owner, tasks(app, owner) - id)
                            toast(app, errorText(e, "无法读取同步任务"))
                        } else {
                            retry = true
                        }
                    }
                }
                failures = if (retry) failures + 1 else 0
                if (failures >= 3) {
                    toast(app, "暂时无法读取同步进度，重新进入相册时继续检查")
                    return@launch
                }
            }
        }
    }
}

/** 供删除确认/批量确认计算进度百分比(测试与 UI 共用) */
internal fun syncProgressPercent(p: AlbumSyncProgress?): Int {
    if (p == null || p.totalDirs <= 0) return 0
    return ((p.doneDirs.toFloat() / p.totalDirs.toFloat()) * 100f).roundToInt().coerceIn(0, 100)
}
