@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package top.ihomy.app.nativeclient.features.storage

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import android.widget.MediaController
import android.widget.Toast
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import top.ihomy.app.nativeclient.AppEnvironment
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.EmptyState
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpCard
import top.ihomy.app.nativeclient.core.design.EpConfirmDialog
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.EpField
import top.ihomy.app.nativeclient.core.design.EpGlyph
import top.ihomy.app.nativeclient.core.design.EpGlyphIcon
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.EpScaffold
import top.ihomy.app.nativeclient.core.design.EpTable
import top.ihomy.app.nativeclient.core.design.EpTabletToolbarActions
import top.ihomy.app.nativeclient.core.design.ErrorState
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.ToolbarLeft
import top.ihomy.app.nativeclient.core.design.ToolbarRight
import top.ihomy.app.nativeclient.core.design.WebGlyph
import top.ihomy.app.nativeclient.core.design.WebGlyphIcon
import top.ihomy.app.nativeclient.core.design.WebToolbar
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.net.ApiEnvelopeParser
import top.ihomy.app.nativeclient.core.net.ApiError
import top.ihomy.app.nativeclient.core.net.HttpClient
import java.io.File
import java.net.URLEncoder
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

// ---------- 数据模型 ----------

@Serializable
internal data class FamilyFileItem(
    val id: Long = 0,
    val familyId: Long? = null,
    val uploaderId: Long? = null,
    val fileName: String = "",
    val fileUrl: String = "",
    val mimeType: String? = null,
    val fileSize: Long? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null,
)

@Serializable
private data class StorageMkdirPayload(val deviceId: Long, val path: String)

@Serializable
private data class StorageRenamePayload(val deviceId: Long, val path: String, val newName: String)

@Serializable
private data class StorageDeleteEntriesPayload(val deviceId: Long, val paths: List<String>)

private enum class BrowsePromptKind { CreateDir, Rename }

// ---------- 文本/路径/时间工具(对齐 Web FileBrowse.vue) ----------

private val BROWSE_TIME_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

private val IMAGE_NAME_REGEX = Regex("\\.(jpg|jpeg|png|gif|webp|bmp)$", RegexOption.IGNORE_CASE)
private val VIDEO_NAME_REGEX = Regex("\\.(mp4|webm|ogg)$", RegexOption.IGNORE_CASE)
private val AUDIO_NAME_REGEX = Regex("\\.(mp3|wav|flac)$", RegexOption.IGNORE_CASE)
private val PDF_NAME_REGEX = Regex("\\.(pdf)$", RegexOption.IGNORE_CASE)
private val DOC_NAME_REGEX = Regex("\\.(doc|docx)$", RegexOption.IGNORE_CASE)
private val ZIP_NAME_REGEX = Regex("\\.(zip|rar|7z)$", RegexOption.IGNORE_CASE)

private fun isImageName(name: String): Boolean = IMAGE_NAME_REGEX.containsMatchIn(name)

private fun isVideoName(name: String): Boolean = VIDEO_NAME_REGEX.containsMatchIn(name)

private fun isPreviewable(name: String): Boolean = isImageName(name) || isVideoName(name)

private fun fileIcon(name: String): String = when {
    isImageName(name) -> "🖼️"
    isVideoName(name) -> "🎞️"
    AUDIO_NAME_REGEX.containsMatchIn(name) -> "🎵"
    PDF_NAME_REGEX.containsMatchIn(name) -> "📄"
    DOC_NAME_REGEX.containsMatchIn(name) -> "📘"
    ZIP_NAME_REGEX.containsMatchIn(name) -> "🗜️"
    else -> "📄"
}

private fun isFamilyPreviewable(file: FamilyFileItem): Boolean =
    file.mimeType.orEmpty().let { it.startsWith("image/") || it.startsWith("video/") }

private fun formatSize(bytes: Long?): String {
    if (bytes == null) return "-"
    if (bytes < 1024) return "$bytes B"
    if (bytes < 1048576) return String.format(Locale.US, "%.1f KB", bytes / 1024.0)
    if (bytes < 1073741824) return String.format(Locale.US, "%.1f MB", bytes / 1048576.0)
    return String.format(Locale.US, "%.1f GB", bytes / 1073741824.0)
}

private fun formatTime(ms: Long?): String {
    if (ms == null || ms == 0L) return "-"
    return Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(BROWSE_TIME_FMT)
}

private fun formatIsoTime(iso: String?): String {
    val raw = iso?.trim().orEmpty()
    if (raw.isEmpty()) return "-"
    runCatching { return LocalDateTime.parse(raw).format(BROWSE_TIME_FMT) }
    runCatching {
        return OffsetDateTime.parse(raw).atZoneSameInstant(ZoneId.systemDefault()).format(BROWSE_TIME_FMT)
    }
    val normalized = raw.replace('T', ' ').replace('t', ' ')
    return if (normalized.length >= 10) normalized.take(10) else normalized
}

private fun storageEntryPath(activePath: String, name: String): String =
    if (activePath.isNotEmpty()) "$activePath/$name" else name

private fun storageFileUrl(deviceId: Long, path: String, download: Boolean): String {
    val encoded = URLEncoder.encode(path, "UTF-8").replace("+", "%20")
    val base = AppConfig.webUrl("/api/storage/file?deviceId=$deviceId&path=$encoded")
    return if (download) "$base&download=true" else base
}

private fun resolveDeviceFileUrl(
    row: StorageBrowseEntry,
    deviceId: Long,
    path: String,
    download: Boolean,
): String {
    val signed = row.signedUrl?.takeIf { it.isNotBlank() }
    if (signed != null) {
        val absolute = AppConfig.fileUrl(signed) ?: signed
        return if (download) "$absolute&download=true" else absolute
    }
    return storageFileUrl(deviceId, path, download)
}

/** 私有文件接口需要 Bearer;签名地址与公开安装包目录不需要 */
private fun urlNeedsAuth(url: String): Boolean {
    val path = Uri.parse(url).encodedPath ?: return false
    return path.startsWith("/files/") || path == "/api/storage/file"
}

private fun enqueueDownload(context: Context, url: String, fileName: String, token: String): Boolean {
    val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager ?: return false
    return runCatching {
        val safeName = fileName.replace('/', '_').replace('\\', '_').ifBlank { "download" }
        val request = DownloadManager.Request(Uri.parse(url))
            .setTitle(safeName)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, safeName)
        val ext = safeName.substringAfterLast('.', "").lowercase(Locale.US)
        if (ext.isNotEmpty()) {
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)?.let { mime ->
                request.setMimeType(mime)
            }
        }
        if (token.isNotBlank() && urlNeedsAuth(url)) {
            request.addRequestHeader("Authorization", "Bearer $token")
        }
        dm.enqueue(request)
        true
    }.getOrElse { false }
}

private fun queryDisplayName(context: Context, uri: Uri): String {
    var found: String? = null
    runCatching {
        context.contentResolver
            .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (index >= 0) found = cursor.getString(index)
                }
            }
    }
    return found?.takeIf { it.isNotBlank() }
        ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
        ?: "file_${UUID.randomUUID()}"
}

private suspend fun uploadFamilyFile(context: Context, env: AppEnvironment, uri: Uri) {
    val fileName = queryDisplayName(context, uri)
    val temp = withContext(Dispatchers.IO) {
        val file = File.createTempFile("family_upload_", ".tmp", context.cacheDir)
        val input = context.contentResolver.openInputStream(uri)
        if (input == null) {
            file.delete()
            throw ApiError.Business(500, "读取文件失败")
        }
        input.use { src -> file.outputStream().use { dst -> src.copyTo(dst) } }
        file
    }
    val mime = runCatching { context.contentResolver.getType(uri)?.toMediaType() }.getOrNull()
    val part = MultipartBody.Part.createFormData("file", fileName, temp.asRequestBody(mime))
    try {
        env.api.postMultipart<Unit>("/file/family/upload", listOf(part))
    } finally {
        withContext(NonCancellable) { temp.delete() }
    }
}

/**
 * 批量删除需要 DELETE + JSON 体,ApiClient 不暴露带体删除,按同样的 401 续期重放口径直发。
 */
private suspend fun deleteStorageEntries(env: AppEnvironment, deviceId: Long, paths: List<String>) {
    val body = ApiEnvelopeParser.json.encodeToString(StorageDeleteEntriesPayload(deviceId, paths))
    suspend fun send(token: String) {
        val request = Request.Builder()
            .url("${AppConfig.apiBase}/storage/entry/batch")
            .header("Accept", "application/json")
            .header("Authorization", "Bearer $token")
            .delete(body.toRequestBody(HttpClient.JSON_MEDIA))
            .build()
        env.http.execute(request)
    }
    val sent = env.session.validAccessToken()
        ?: throw ApiError.Business(401, "登录状态已失效，请重新登录")
    try {
        send(sent)
    } catch (e: ApiError) {
        if (!e.isUnauthorized) throw e
        val renewed = env.session.refreshAfterUnauthorized(sent) ?: throw e
        try {
            send(renewed)
        } catch (e2: ApiError) {
            if (e2.isUnauthorized) env.session.clearLocalSession()
            throw e2
        }
    }
}

// ---------- 页面 ----------

@Composable
fun FileBrowseScreen(
    onBack: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isTablet = LocalDeviceLayout.current.isTablet
    val maxMediaHeight = LocalConfiguration.current.screenHeightDp.dp * 0.7f
    val isOwner = env.session.isOwner
    val isLoggedIn = env.session.isLoggedIn
    val currentUserId = env.session.currentUserSnapshot()?.id

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    val pendingDeviceId = remember { StoragePrefs.consumePendingBrowseDeviceId(context) }
    var browseTab by remember { mutableStateOf(if (pendingDeviceId != 0L) "device" else "family") }

    // 家庭文件
    var familyFiles by remember { mutableStateOf<List<FamilyFileItem>>(emptyList()) }
    var familyLoading by remember { mutableStateOf(false) }
    var familyError by remember { mutableStateOf<String?>(null) }
    var familyUploading by remember { mutableStateOf(false) }
    var familyKeyword by remember { mutableStateOf("") }
    var familyReloadKey by remember { mutableIntStateOf(0) }
    var familyDeleteTarget by remember { mutableStateOf<FamilyFileItem?>(null) }
    var familyDeleting by remember { mutableStateOf(false) }

    // 存储设备浏览
    var devices by remember { mutableStateOf<List<StorageDeviceItem>>(emptyList()) }
    var devicesLoading by remember { mutableStateOf(true) }
    var devicesError by remember { mutableStateOf<String?>(null) }
    var devicesReloadKey by remember { mutableIntStateOf(0) }
    var selectionInitialized by remember { mutableStateOf(false) }
    var activeDeviceId by remember { mutableStateOf(0L) }
    var activePath by remember { mutableStateOf("") }
    var files by remember { mutableStateOf<List<StorageBrowseEntry>>(emptyList()) }
    var loadingFiles by remember { mutableStateOf(false) }
    var filesError by remember { mutableStateOf<String?>(null) }
    var filesReloadKey by remember { mutableIntStateOf(0) }
    var selectMode by remember { mutableStateOf(false) }
    var selectedPaths by remember { mutableStateOf<Set<String>>(emptySet()) }
    var promptKind by remember { mutableStateOf<BrowsePromptKind?>(null) }
    var promptInitial by remember { mutableStateOf("") }
    var promptBusy by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<StorageBrowseEntry?>(null) }
    var deleteEntriesConfirm by remember { mutableStateOf(false) }
    var deletingEntries by remember { mutableStateOf(false) }

    // 预览
    var previewSrc by remember { mutableStateOf("") }
    var previewName by remember { mutableStateOf("") }
    var previewMeta by remember { mutableStateOf("") }
    var previewIsImage by remember { mutableStateOf(false) }
    var previewIsVideo by remember { mutableStateOf(false) }
    var previewDialog by remember { mutableStateOf(false) }
    var previewToken by remember { mutableStateOf("") }

    val customDevices = remember(devices) { devices.filter { it.id != 0L } }
    val canManage = isOwner && activeDeviceId > 0L
    val previewWide = isTablet && !selectMode && customDevices.isNotEmpty()
    val pathParts = remember(activePath) {
        val result = mutableListOf<Pair<String, String>>()
        var acc = ""
        activePath.split('/').filter { it.isNotEmpty() }.forEach { seg ->
            acc = if (acc.isEmpty()) seg else "$acc/$seg"
            result.add(seg to acc)
        }
        result.toList()
    }

    // ---- 数据加载 ----
    LaunchedEffect(familyReloadKey) {
        familyLoading = true
        familyError = null
        familyFiles = emptyList()
        try {
            val keyword = familyKeyword.trim()
            val query = if (keyword.isNotEmpty()) mapOf("keyword" to keyword) else emptyMap()
            familyFiles = env.api.get<List<FamilyFileItem>>("/file/family/list", query)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            familyFiles = emptyList()
            familyError = (e as? ApiError)?.userMessage ?: "加载失败"
        } finally {
            familyLoading = false
        }
    }

    LaunchedEffect(devicesReloadKey) {
        devicesLoading = true
        devicesError = null
        try {
            val list = env.api.get<List<StorageDeviceItem>>("/storage/device/list")
            devices = list
            val custom = list.filter { it.id != 0L }
            if (!selectionInitialized) {
                val savedDefault = StoragePrefs.defaultDeviceId(context)
                val preferred = when {
                    pendingDeviceId != 0L && custom.any { it.id == pendingDeviceId } -> pendingDeviceId
                    savedDefault != 0L && custom.any { it.id == savedDefault } -> savedDefault
                    else -> custom.firstOrNull()?.id ?: 0L
                }
                activeDeviceId = preferred
                activePath = ""
                selectionInitialized = true
            } else if (activeDeviceId != 0L && custom.none { it.id == activeDeviceId }) {
                activeDeviceId = custom.firstOrNull()?.id ?: 0L
                activePath = ""
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            devicesError = (e as? ApiError)?.userMessage ?: "加载失败"
        } finally {
            devicesLoading = false
        }
    }

    LaunchedEffect(activeDeviceId, activePath, filesReloadKey) {
        if (activeDeviceId <= 0L) {
            files = emptyList()
            filesError = null
            loadingFiles = false
            return@LaunchedEffect
        }
        loadingFiles = true
        filesError = null
        files = emptyList()
        try {
            files = env.api.get<List<StorageBrowseEntry>>(
                "/storage/browse",
                mapOf(
                    "deviceId" to activeDeviceId.toString(),
                    "path" to activePath,
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            files = emptyList()
            filesError = (e as? ApiError)?.userMessage ?: "加载失败"
        } finally {
            loadingFiles = false
        }
    }

    LaunchedEffect(previewSrc) {
        previewToken = if (previewSrc.isNotEmpty() && urlNeedsAuth(previewSrc)) {
            try {
                env.session.validAccessToken().orEmpty()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ""
            }
        } else {
            ""
        }
    }

    val familyPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null && !familyUploading) {
            familyUploading = true
            scope.launch {
                try {
                    uploadFamilyFile(context, env, uri)
                    toast("已存进家庭文件")
                    familyReloadKey++
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    toast("上传没有成功，请稍后再试")
                } finally {
                    familyUploading = false
                }
            }
        }
    }

    // ---- 本地操作 ----
    fun clearPreview() {
        previewSrc = ""
        previewName = ""
        previewMeta = ""
        previewIsImage = false
        previewIsVideo = false
        previewDialog = false
    }

    fun exitSelect() {
        selectMode = false
        selectedPaths = emptySet()
    }

    fun enterSelect() {
        clearPreview()
        selectMode = true
        selectedPaths = emptySet()
    }

    fun togglePath(path: String) {
        selectedPaths = if (path in selectedPaths) selectedPaths - path else selectedPaths + path
    }

    fun selectAllFiles() {
        selectedPaths = files.map { storageEntryPath(activePath, it.name) }.toSet()
    }

    fun selectDevice(id: Long) {
        if (id == activeDeviceId) return
        activeDeviceId = id
        activePath = ""
        exitSelect()
        clearPreview()
    }

    fun navigateToPath(path: String) {
        val same = path == activePath
        activePath = path
        exitSelect()
        clearPreview()
        if (same) filesReloadKey++
    }

    fun goParent() {
        if (activePath.isEmpty()) return
        val idx = activePath.lastIndexOf('/')
        navigateToPath(if (idx >= 0) activePath.substring(0, idx) else "")
    }

    fun previewDeviceRow(row: StorageBrowseEntry) {
        val path = storageEntryPath(activePath, row.name)
        previewSrc = resolveDeviceFileUrl(row, activeDeviceId, path, false)
        previewName = row.name
        previewMeta = if (row.isDir) {
            ""
        } else {
            listOf(formatSize(row.size), formatTime(row.modified)).joinToString(" · ")
        }
        previewIsImage = isImageName(row.name)
        previewIsVideo = isVideoName(row.name)
        previewDialog = !previewWide
    }

    fun previewFamilyRow(row: FamilyFileItem) {
        previewSrc = AppConfig.fileUrl(row.fileUrl).orEmpty()
        previewName = row.fileName
        previewMeta = listOf(formatSize(row.fileSize), formatIsoTime(row.createdAt))
            .filter { it.isNotEmpty() && it != "-" }
            .joinToString(" · ")
        val mime = row.mimeType.orEmpty()
        previewIsImage = mime.startsWith("image/")
        previewIsVideo = mime.startsWith("video/")
        previewDialog = true
    }

    fun downloadWithToast(url: String, fileName: String) {
        if (url.isBlank()) {
            toast("文件下载失败,请稍后重试")
            return
        }
        scope.launch {
            val token = try {
                env.session.validAccessToken().orEmpty()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ""
            }
            val ok = enqueueDownload(context, url, fileName, token)
            if (!ok) toast("文件下载失败,请稍后重试")
        }
    }

    fun downloadDeviceRow(row: StorageBrowseEntry) {
        val path = storageEntryPath(activePath, row.name)
        downloadWithToast(resolveDeviceFileUrl(row, activeDeviceId, path, true), row.name)
    }

    fun shareWithFallback(url: String, fileName: String) {
        toast("当前环境不支持系统分享，已改为下载")
        downloadWithToast(url, fileName)
    }

    fun shareDeviceRow(row: StorageBrowseEntry) {
        if (row.isDir) return
        val path = storageEntryPath(activePath, row.name)
        shareWithFallback(resolveDeviceFileUrl(row, activeDeviceId, path, false), row.name)
    }

    fun downloadFamilyRow(row: FamilyFileItem) {
        downloadWithToast(AppConfig.fileUrl(row.fileUrl).orEmpty(), row.fileName)
    }

    fun shareFamilyRow(row: FamilyFileItem) {
        shareWithFallback(AppConfig.fileUrl(row.fileUrl).orEmpty(), row.fileName)
    }

    fun handleRowTap(row: StorageBrowseEntry) {
        if (selectMode) {
            togglePath(storageEntryPath(activePath, row.name))
            return
        }
        if (previewWide && !row.isDir && isPreviewable(row.name)) previewDeviceRow(row)
    }

    fun handleRowDoubleTap(row: StorageBrowseEntry) {
        if (selectMode) return
        if (row.isDir) {
            navigateToPath(storageEntryPath(activePath, row.name))
        } else if (isPreviewable(row.name)) {
            previewDeviceRow(row)
        }
    }

    fun handleRowLongPress(row: StorageBrowseEntry) {
        if (!canManage || selectMode) return
        clearPreview()
        selectMode = true
        selectedPaths = setOf(storageEntryPath(activePath, row.name))
    }

    fun updateFamilyKeyword(next: String) {
        val wasEmpty = familyKeyword.isEmpty()
        familyKeyword = next
        if (next.isEmpty() && !wasEmpty) familyReloadKey++
    }

    fun pickFamilyFile() {
        if (!familyUploading) familyPicker.launch("*/*")
    }

    fun openCreateDir() {
        renameTarget = null
        promptInitial = ""
        promptKind = BrowsePromptKind.CreateDir
    }

    fun openRename(row: StorageBrowseEntry) {
        renameTarget = row
        promptInitial = row.name
        promptKind = BrowsePromptKind.Rename
    }

    fun closePrompt() {
        if (promptBusy) return
        promptKind = null
        renameTarget = null
    }

    fun submitPrompt(rawValue: String) {
        val kind = promptKind ?: return
        if (promptBusy) return
        val value = rawValue.trim()
        if (value.isEmpty()) return
        val target = renameTarget
        if (kind == BrowsePromptKind.Rename && (target == null || value == target.name)) {
            promptKind = null
            renameTarget = null
            return
        }
        promptBusy = true
        scope.launch {
            try {
                if (kind == BrowsePromptKind.CreateDir) {
                    env.api.post<Unit, StorageMkdirPayload>(
                        "/storage/entry/mkdir",
                        StorageMkdirPayload(deviceId = activeDeviceId, path = value),
                    )
                } else if (target != null) {
                    env.api.put<Unit, StorageRenamePayload>(
                        "/storage/entry/rename",
                        StorageRenamePayload(
                            deviceId = activeDeviceId,
                            path = storageEntryPath(activePath, target.name),
                            newName = value,
                        ),
                    )
                }
                toast("操作成功")
                promptKind = null
                renameTarget = null
                filesReloadKey++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "操作失败")
                promptKind = null
                renameTarget = null
            } finally {
                promptBusy = false
            }
        }
    }

    fun confirmDeleteFamily() {
        val target = familyDeleteTarget ?: return
        if (familyDeleting) return
        familyDeleting = true
        scope.launch {
            try {
                env.api.delete<Unit>("/file/family/${target.id}")
                toast("已删除")
                familyReloadKey++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast("删除没有成功，请稍后再试")
            } finally {
                familyDeleting = false
                familyDeleteTarget = null
            }
        }
    }

    fun confirmDeleteEntries() {
        if (deletingEntries || selectedPaths.isEmpty()) return
        val paths = selectedPaths.toList()
        deletingEntries = true
        scope.launch {
            try {
                deleteStorageEntries(env, activeDeviceId, paths)
                toast("已删除")
                deleteEntriesConfirm = false
                exitSelect()
                filesReloadKey++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "操作失败")
                deleteEntriesConfirm = false
            } finally {
                deletingEntries = false
            }
        }
    }

    EpScaffold(
        title = "文件浏览",
        onBack = onBack,
        onOpenWeb = onOpenWeb,
        webPath = "/storage/files",
        onRefresh = {
            if (browseTab == "family") {
                familyReloadKey++
            } else {
                devicesReloadKey++
                filesReloadKey++
            }
        },
    ) {
        BrowseTabs(selected = browseTab, onSelect = { browseTab = it })

        if (browseTab == "family") {
            WebToolbar {
                ToolbarLeft {
                    EpInput(
                        value = familyKeyword,
                        onValueChange = { updateFamilyKeyword(it) },
                        modifier = Modifier.width(220.dp),
                        placeholder = "按文件名搜索",
                        minHeight = 28.dp,
                        clearable = true,
                        imeAction = ImeAction.Search,
                        onSubmit = { familyReloadKey++ },
                    )
                    EpButton(
                        text = "搜索",
                        onClick = { familyReloadKey++ },
                        small = true,
                    )
                }
                ToolbarRight {
                    EpTabletToolbarActions(
                        title = "文件浏览",
                        webPath = "/storage/files",
                        onOpenWeb = onOpenWeb,
                        onRefresh = { familyReloadKey++ },
                    )
                    EpButton(
                        text = "上传文件",
                        onClick = { pickFamilyFile() },
                        kind = EpButtonKind.Primary,
                        small = true,
                        loading = familyUploading,
                    )
                }
            }
            FamilyFilesCard(
                files = familyFiles,
                loading = familyLoading,
                error = familyError,
                uploading = familyUploading,
                isTablet = isTablet,
                canDelete = { row -> isOwner || (currentUserId != null && row.uploaderId == currentUserId) },
                onRetry = { familyReloadKey++ },
                onUpload = { pickFamilyFile() },
                onPreview = { previewFamilyRow(it) },
                onShare = { shareFamilyRow(it) },
                onDownload = { downloadFamilyRow(it) },
                onDelete = { familyDeleteTarget = it },
            )
        } else {
            when {
                devicesLoading && devices.isEmpty() -> {
                    EpCard { LoadingState() }
                }
                devicesError != null && devices.isEmpty() -> {
                    EpCard {
                        ErrorState(
                            message = devicesError ?: "加载失败",
                            onRetry = { devicesReloadKey++ },
                        )
                    }
                }
                customDevices.isEmpty() -> {
                    EpCard(padding = PaddingValues(horizontal = 20.dp, vertical = 40.dp)) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            Text(
                                text = if (isOwner) {
                                    "还没有自定义设备，请先在「设置 → 存储管理」中添加"
                                } else {
                                    "还没有可浏览的存储设备"
                                },
                                color = palette.text3,
                                fontSize = 14.sp,
                                textAlign = TextAlign.Center,
                            )
                            if (isOwner) {
                                EpButton(
                                    text = "去添加设备",
                                    onClick = { onOpenWeb("/settings?tab=storage", "存储管理") },
                                    kind = EpButtonKind.Primary,
                                )
                            }
                        }
                    }
                }
                else -> {
                    WebToolbar {
                        ToolbarLeft {
                            DeviceSelectBox(
                                selectedId = activeDeviceId,
                                devices = customDevices,
                                onSelect = { selectDevice(it) },
                            )
                            EpButton(
                                text = "返回上一级",
                                onClick = { goParent() },
                                small = true,
                                enabled = activePath.isNotEmpty(),
                            )
                            if (pathParts.isNotEmpty()) {
                                Row(
                                    modifier = Modifier
                                        .height(28.dp)
                                        .horizontalScroll(rememberScrollState()),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    pathParts.forEachIndexed { index, part ->
                                        if (index > 0) {
                                            Text(
                                                text = "/",
                                                color = palette.text3,
                                                fontSize = 13.sp,
                                                modifier = Modifier.padding(horizontal = 6.dp),
                                            )
                                        }
                                        Text(
                                            text = part.first,
                                            color = if (index == pathParts.lastIndex) palette.text else palette.text2,
                                            fontSize = 13.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(4.dp))
                                                .epClickable { navigateToPath(part.second) }
                                                .padding(horizontal = 2.dp, vertical = 4.dp),
                                        )
                                    }
                                }
                            }
                        }
                        if (canManage) {
                            ToolbarRight {
                                if (isTablet) {
                                    EpTabletToolbarActions(
                                        title = "文件浏览",
                                        webPath = "/storage/files",
                                        onOpenWeb = onOpenWeb,
                                        onRefresh = {
                                            devicesReloadKey++
                                            filesReloadKey++
                                        },
                                    )
                                }
                                if (!selectMode) {
                                    EpButton(
                                        text = "新建目录",
                                        onClick = { openCreateDir() },
                                        small = true,
                                    )
                                    EpButton(
                                        text = "多选",
                                        onClick = { enterSelect() },
                                        small = true,
                                    )
                                } else {
                                    Text(
                                        text = "已选 ${selectedPaths.size} 项",
                                        color = palette.text2,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                    )
                                    EpButton(
                                        text = "全选",
                                        onClick = { selectAllFiles() },
                                        small = true,
                                    )
                                    EpButton(
                                        text = "删除",
                                        onClick = { if (selectedPaths.isNotEmpty()) deleteEntriesConfirm = true },
                                        kind = EpButtonKind.Danger,
                                        small = true,
                                        plain = true,
                                        enabled = selectedPaths.isNotEmpty(),
                                    )
                                    EpButton(
                                        text = "取消",
                                        onClick = { exitSelect() },
                                        small = true,
                                    )
                                }
                            }
                        }
                    }

                    if (previewWide) {
                        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                            val previewWidth = (maxWidth * 0.34f).coerceIn(260.dp, 380.dp)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Box(modifier = Modifier.weight(1f)) {
                                    DeviceFilesTableCard(
                                        activeDeviceId = activeDeviceId,
                                        activePath = activePath,
                                        files = files,
                                        loading = loadingFiles,
                                        error = filesError,
                                        selectMode = selectMode,
                                        selectedPaths = selectedPaths,
                                        canManage = canManage,
                                        isLoggedIn = isLoggedIn,
                                        isTablet = isTablet,
                                        previewWide = previewWide,
                                        onRetry = { filesReloadKey++ },
                                        onTap = { handleRowTap(it) },
                                        onDoubleTap = { handleRowDoubleTap(it) },
                                        onLongPress = { handleRowLongPress(it) },
                                        onPreview = { previewDeviceRow(it) },
                                        onShare = { shareDeviceRow(it) },
                                        onDownload = { downloadDeviceRow(it) },
                                        onRename = { openRename(it) },
                                    )
                                }
                                Column(modifier = Modifier.width(previewWidth)) {
                                    if (previewSrc.isNotEmpty()) {
                                        EpCard {
                                            FilePreviewPane(
                                                src = previewSrc,
                                                name = previewName,
                                                meta = previewMeta,
                                                isImage = previewIsImage,
                                                isVideo = previewIsVideo,
                                                authToken = previewToken,
                                                maxMediaHeight = maxMediaHeight,
                                                onClose = { clearPreview() },
                                            )
                                        }
                                    } else {
                                        EpCard(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 200.dp),
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 160.dp),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Text(
                                                    text = "选中一个文件看预览",
                                                    color = palette.text2,
                                                    fontSize = 13.sp,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        DeviceFilesTableCard(
                            activeDeviceId = activeDeviceId,
                            activePath = activePath,
                            files = files,
                            loading = loadingFiles,
                            error = filesError,
                            selectMode = selectMode,
                            selectedPaths = selectedPaths,
                            canManage = canManage,
                            isLoggedIn = isLoggedIn,
                            isTablet = isTablet,
                            previewWide = previewWide,
                            onRetry = { filesReloadKey++ },
                            onTap = { handleRowTap(it) },
                            onDoubleTap = { handleRowDoubleTap(it) },
                            onLongPress = { handleRowLongPress(it) },
                            onPreview = { previewDeviceRow(it) },
                            onShare = { shareDeviceRow(it) },
                            onDownload = { downloadDeviceRow(it) },
                            onRename = { openRename(it) },
                        )
                    }
                }
            }
        }
    }

    if (previewDialog && previewSrc.isNotEmpty()) {
        PreviewDialog(
            src = previewSrc,
            name = previewName,
            isImage = previewIsImage,
            isVideo = previewIsVideo,
            authToken = previewToken,
            maxMediaHeight = maxMediaHeight,
            onClose = { clearPreview() },
        )
    }

    familyDeleteTarget?.let { target ->
        EpConfirmDialog(
            title = "提示",
            message = "确定删除「${target.fileName}」？删除后全家都看不到它了。",
            onDismiss = { if (!familyDeleting) familyDeleteTarget = null },
            onConfirm = { confirmDeleteFamily() },
            busy = familyDeleting,
        )
    }

    if (deleteEntriesConfirm) {
        EpConfirmDialog(
            title = "提示",
            message = "确定删除选中的 ${selectedPaths.size} 项？本地/WebDAV 设备将永久删除（目录含内容一并删除），百度网盘移入其回收站可恢复。",
            onDismiss = { if (!deletingEntries) deleteEntriesConfirm = false },
            onConfirm = { confirmDeleteEntries() },
            busy = deletingEntries,
        )
    }

    promptKind?.let { kind ->
        StoragePromptDialog(
            kind = kind,
            initial = promptInitial,
            busy = promptBusy,
            onDismiss = { closePrompt() },
            onConfirm = { submitPrompt(it) },
        )
    }
}

// ---------- 标签切换 ----------

@Composable
private fun BrowseTabs(selected: String, onSelect: (String) -> Unit) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(8.dp)
    Row(
        modifier = Modifier
            .padding(bottom = 12.dp)
            .height(28.dp)
            .clip(shape)
            .border(1.dp, palette.border, shape),
    ) {
        BrowseTabItem(text = "家庭文件", active = selected == "family", onClick = { onSelect("family") })
        Box(
            modifier = Modifier
                .width(1.dp)
                .height(28.dp)
                .background(palette.border),
        )
        BrowseTabItem(text = "存储设备", active = selected == "device", onClick = { onSelect("device") })
    }
}

@Composable
private fun BrowseTabItem(text: String, active: Boolean, onClick: () -> Unit) {
    val palette = LocalPalette.current
    Box(
        modifier = Modifier
            .height(28.dp)
            .background(if (active) palette.brand else palette.card)
            .epClickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (active) palette.brandText else palette.text2,
            fontSize = 12.sp,
            fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1,
        )
    }
}

// ---------- 设备选择 ----------

@Composable
private fun DeviceSelectBox(
    selectedId: Long,
    devices: List<StorageDeviceItem>,
    onSelect: (Long) -> Unit,
) {
    val palette = LocalPalette.current
    var open by remember { mutableStateOf(false) }
    val selected = devices.firstOrNull { it.id == selectedId }
    val shape = RoundedCornerShape(10.dp)
    Box(modifier = Modifier.width(180.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .clip(shape)
                .background(if (palette.isDark) Color.White.copy(alpha = 0.04f) else Color(0xFFFDFBF8))
                .border(
                    1.dp,
                    if (palette.isDark) Color(0xFFE8DCC8).copy(alpha = 0.12f) else Color(0xFFE4DDD0),
                    shape,
                )
                .epClickable { open = true }
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = selected?.name ?: "请选择设备后浏览",
                color = if (selected != null) palette.text else palette.text3,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (selected != null) {
                Text(
                    text = "✕",
                    color = palette.text3,
                    fontSize = 11.sp,
                    modifier = Modifier
                        .padding(start = 6.dp)
                        .epClickable { onSelect(0L) },
                )
            } else {
                WebGlyphIcon(
                    glyph = WebGlyph.ChevronDown,
                    tint = palette.text3,
                    size = 14.dp,
                )
            }
        }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            modifier = Modifier
                .width(180.dp)
                .background(if (palette.isDark) palette.card2 else palette.card),
        ) {
            devices.forEach { device ->
                val active = device.id == selectedId
                DropdownMenuItem(
                    text = {
                        Text(
                            text = device.name,
                            color = if (active) palette.brand else palette.text,
                            fontSize = 13.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    onClick = {
                        open = false
                        onSelect(device.id)
                    },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                )
            }
        }
    }
}

// ---------- 家庭文件表格 ----------

@Composable
private fun FamilyFilesCard(
    files: List<FamilyFileItem>,
    loading: Boolean,
    error: String?,
    uploading: Boolean,
    isTablet: Boolean,
    canDelete: (FamilyFileItem) -> Boolean,
    onRetry: () -> Unit,
    onUpload: () -> Unit,
    onPreview: (FamilyFileItem) -> Unit,
    onShare: (FamilyFileItem) -> Unit,
    onDownload: (FamilyFileItem) -> Unit,
    onDelete: (FamilyFileItem) -> Unit,
) {
    val palette = LocalPalette.current
    EpCard {
        when {
            loading -> LoadingState()
            error != null -> ErrorState(message = error, onRetry = onRetry)
            files.isEmpty() -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text(
                        text = "还没有家庭文件，上传一个试试",
                        color = palette.text3,
                        fontSize = 14.sp,
                    )
                    EpButton(
                        text = "上传文件",
                        onClick = onUpload,
                        kind = EpButtonKind.Primary,
                        loading = uploading,
                    )
                }
            }
            else -> {
                val headers = if (isTablet) {
                    listOf(
                        "名称" to 5.0f,
                        "大小" to 1.0f,
                        "上传时间" to 1.42f,
                        "操作" to 1.42f,
                    )
                } else {
                    listOf(
                        "名称" to 1.23f,
                        "操作" to 1.0f,
                    )
                }
                val actionWeight = if (isTablet) 1.42f else 1.0f
                val cellFont = if (isTablet) 14 else 12
                val iconFont = if (isTablet) 16 else 14
                EpTable(headers = headers, rowCount = files.size) { index ->
                    val row = files[index]
                    Row(
                        modifier = Modifier
                            .weight(headers[0].second)
                            .padding(end = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = fileIcon(row.fileName),
                            fontSize = iconFont.sp,
                            modifier = Modifier.padding(end = 6.dp),
                        )
                        Text(
                            text = row.fileName,
                            color = palette.text,
                            fontSize = cellFont.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (isTablet) {
                        Text(
                            text = formatSize(row.fileSize),
                            color = palette.text2,
                            fontSize = 12.sp,
                            maxLines = 1,
                            modifier = Modifier
                                .weight(1.0f)
                                .padding(end = 6.dp),
                        )
                        Text(
                            text = formatIsoTime(row.createdAt),
                            color = palette.text2,
                            fontSize = 12.sp,
                            maxLines = 1,
                            modifier = Modifier
                                .weight(1.42f)
                                .padding(end = 6.dp),
                        )
                    }
                    Row(
                        modifier = Modifier
                            .weight(actionWeight)
                            .padding(end = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        if (isFamilyPreviewable(row)) {
                            FileActionButton(description = "预览", onClick = { onPreview(row) }) {
                                EpGlyphIcon(EpGlyph.View, palette.text2, size = 15.dp)
                            }
                        }
                        FileActionButton(description = "分享", onClick = { onShare(row) }) {
                            StorageGlyphIcon(StorageGlyph.Share, palette.text2, size = 15.dp)
                        }
                        FileActionButton(description = "下载", onClick = { onDownload(row) }) {
                            StorageGlyphIcon(StorageGlyph.Download, palette.text2, size = 15.dp)
                        }
                        if (canDelete(row)) {
                            FileActionButton(description = "删除", onClick = { onDelete(row) }) {
                                EpGlyphIcon(EpGlyph.Delete, palette.text2, size = 15.dp)
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---------- 设备文件表格 ----------

@Composable
private fun DeviceFilesTableCard(
    activeDeviceId: Long,
    activePath: String,
    files: List<StorageBrowseEntry>,
    loading: Boolean,
    error: String?,
    selectMode: Boolean,
    selectedPaths: Set<String>,
    canManage: Boolean,
    isLoggedIn: Boolean,
    isTablet: Boolean,
    previewWide: Boolean,
    onRetry: () -> Unit,
    onTap: (StorageBrowseEntry) -> Unit,
    onDoubleTap: (StorageBrowseEntry) -> Unit,
    onLongPress: (StorageBrowseEntry) -> Unit,
    onPreview: (StorageBrowseEntry) -> Unit,
    onShare: (StorageBrowseEntry) -> Unit,
    onDownload: (StorageBrowseEntry) -> Unit,
    onRename: (StorageBrowseEntry) -> Unit,
) {
    val palette = LocalPalette.current
    EpCard {
        when {
            activeDeviceId <= 0L -> EmptyState("请选择设备后浏览")
            loading && files.isEmpty() -> LoadingState()
            files.isEmpty() && error != null -> ErrorState(message = error, onRetry = onRetry)
            files.isEmpty() -> EmptyState("暂无数据")
            else -> {
                val showExtra = isTablet && !previewWide
                val nameWeight = if (previewWide) 3.0f else if (isTablet) 5.0f else 1.17f
                val actionWeight = if (isTablet) 1.17f else 1.0f
                val headers = buildList {
                    add("名称" to nameWeight)
                    if (showExtra) {
                        add("大小" to 1.0f)
                        add("修改时间" to 1.33f)
                    }
                    add("操作" to actionWeight)
                }
                val cellFont = if (isTablet) 14 else 12
                val iconFont = if (isTablet) 16 else 14
                EpTable(headers = headers, rowCount = files.size) { index ->
                    val row = files[index]
                    val path = storageEntryPath(activePath, row.name)
                    val selected = path in selectedPaths
                    val currentTap by rememberUpdatedState(onTap)
                    val currentDoubleTap by rememberUpdatedState(onDoubleTap)
                    val currentLongPress by rememberUpdatedState(onLongPress)
                    Row(
                        modifier = Modifier
                            .weight(nameWeight)
                            .heightIn(min = 28.dp)
                            .padding(end = 6.dp)
                            .pointerInput(row, selectMode, previewWide, canManage) {
                                detectTapGestures(
                                    onTap = { _ -> currentTap(row) },
                                    onDoubleTap = if (selectMode) {
                                        null
                                    } else {
                                        { _ -> currentDoubleTap(row) }
                                    },
                                    onLongPress = { _ ->
                                        if (canManage && !selectMode) currentLongPress(row)
                                    },
                                )
                            },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (selectMode) {
                            PickBadge(selected)
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(
                            text = if (row.isDir) "📁" else fileIcon(row.name),
                            fontSize = iconFont.sp,
                            modifier = Modifier.padding(end = 6.dp),
                        )
                        Text(
                            text = row.name,
                            color = palette.text,
                            fontSize = cellFont.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (showExtra) {
                        Text(
                            text = if (row.isDir) "-" else formatSize(row.size),
                            color = palette.text2,
                            fontSize = 12.sp,
                            maxLines = 1,
                            modifier = Modifier
                                .weight(1.0f)
                                .padding(end = 6.dp),
                        )
                        Text(
                            text = formatTime(row.modified),
                            color = palette.text2,
                            fontSize = 12.sp,
                            maxLines = 1,
                            modifier = Modifier
                                .weight(1.33f)
                                .padding(end = 6.dp),
                        )
                    }
                    if (!selectMode) {
                        Row(
                            modifier = Modifier
                                .weight(actionWeight)
                                .padding(end = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            if (isPreviewable(row.name)) {
                                FileActionButton(description = "预览", onClick = { onPreview(row) }) {
                                    EpGlyphIcon(EpGlyph.View, palette.text2, size = 15.dp)
                                }
                            }
                            if (isLoggedIn && !row.isDir) {
                                FileActionButton(description = "分享", onClick = { onShare(row) }) {
                                    StorageGlyphIcon(StorageGlyph.Share, palette.text2, size = 15.dp)
                                }
                            }
                            FileActionButton(description = "下载", onClick = { onDownload(row) }) {
                                StorageGlyphIcon(StorageGlyph.Download, palette.text2, size = 15.dp)
                            }
                            if (canManage) {
                                FileActionButton(description = "重命名", onClick = { onRename(row) }) {
                                    EpGlyphIcon(EpGlyph.Edit, palette.text2, size = 15.dp)
                                }
                            }
                        }
                    } else {
                        Spacer(Modifier.weight(actionWeight))
                    }
                }
            }
        }
    }
}

@Composable
private fun PickBadge(selected: Boolean) {
    val palette = LocalPalette.current
    val borderColor = if (selected) palette.leaf else palette.text2.copy(alpha = 0.66f)
    Box(
        modifier = Modifier
            .size(20.dp)
            .clip(CircleShape)
            .background(if (selected) palette.leaf else palette.card.copy(alpha = 0.85f))
            .border(2.dp, borderColor, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            WebGlyphIcon(
                glyph = WebGlyph.Check,
                tint = palette.card,
                size = 12.dp,
                strokeWidth = 2.4f,
            )
        }
    }
}

@Composable
private fun FileActionButton(
    description: String,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(26.dp)
            .clip(RoundedCornerShape(8.dp))
            .epClickable(onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

// ---------- 预览 ----------

@Composable
private fun FilePreviewPane(
    src: String,
    name: String,
    meta: String,
    isImage: Boolean,
    isVideo: Boolean,
    authToken: String,
    maxMediaHeight: Dp,
    onClose: () -> Unit,
) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = name,
                    color = palette.text,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (meta.isNotEmpty()) {
                    Text(
                        text = meta,
                        color = palette.text2,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .epClickable(onClick = onClose)
                    .semantics { contentDescription = "关闭" },
                contentAlignment = Alignment.Center,
            ) {
                Text(text = "✕", color = palette.text3, fontSize = 12.sp)
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(palette.border),
        )
        Spacer(Modifier.height(10.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 160.dp),
            contentAlignment = Alignment.Center,
        ) {
            when {
                isImage -> {
                    val request = ImageRequest.Builder(context)
                        .data(src)
                        .apply {
                            if (authToken.isNotBlank() && urlNeedsAuth(src)) {
                                addHeader("Authorization", "Bearer $authToken")
                            }
                        }
                        .build()
                    AsyncImage(
                        model = request,
                        contentDescription = name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = maxMediaHeight)
                            .clip(RoundedCornerShape(8.dp)),
                    )
                }
                isVideo -> {
                    val headers = if (authToken.isNotBlank() && urlNeedsAuth(src)) {
                        mapOf("Authorization" to "Bearer $authToken")
                    } else {
                        emptyMap()
                    }
                    VideoPreview(
                        url = src,
                        headers = headers,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = maxMediaHeight)
                            .clip(RoundedCornerShape(8.dp)),
                    )
                }
                else -> {
                    Text(
                        text = "此文件不支持预览",
                        color = palette.text2,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 40.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun VideoPreview(
    url: String,
    headers: Map<String, String>,
    modifier: Modifier = Modifier,
) {
    key(url, headers) {
        AndroidView(
            modifier = modifier,
            factory = { ctx ->
                VideoView(ctx).apply {
                    setBackgroundColor(android.graphics.Color.BLACK)
                    val controller = MediaController(ctx)
                    controller.setAnchorView(this)
                    setMediaController(controller)
                    setOnPreparedListener { mp ->
                        mp.setLooping(false)
                        start()
                        controller.show()
                    }
                    setOnErrorListener { _, _, _ -> true }
                    val uri = Uri.parse(url)
                    if (headers.isNotEmpty()) setVideoURI(uri, headers) else setVideoURI(uri)
                }
            },
            onRelease = { view -> view.stopPlayback() },
        )
    }
}

@Composable
private fun PreviewDialog(
    src: String,
    name: String,
    isImage: Boolean,
    isVideo: Boolean,
    authToken: String,
    maxMediaHeight: Dp,
    onClose: () -> Unit,
) {
    val palette = LocalPalette.current
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val viewportWidth = maxWidth
            val viewportHeight = maxHeight
            val top = viewportHeight * 0.06f
            val dialogWidth = (viewportWidth * 0.7f).coerceAtMost(viewportWidth - 32.dp)
            val shape = RoundedCornerShape(14.dp)
            val bg = if (palette.isWarm || palette.isDark) palette.card else Color(0xFFFCF8F0)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 16.dp, end = 16.dp, top = top),
                contentAlignment = Alignment.TopCenter,
            ) {
                Column(
                    modifier = Modifier
                        .width(dialogWidth)
                        .heightIn(max = viewportHeight - top - 8.dp)
                        .shadow(
                            elevation = 20.dp,
                            shape = shape,
                            clip = false,
                            ambientColor = Color(0x553A2E22),
                            spotColor = Color(0x553A2E22),
                        )
                        .clip(shape)
                        .background(bg, shape)
                        .border(1.dp, palette.border, shape)
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp),
                ) {
                    FilePreviewPane(
                        src = src,
                        name = name,
                        meta = "",
                        isImage = isImage,
                        isVideo = isVideo,
                        authToken = authToken,
                        maxMediaHeight = maxMediaHeight,
                        onClose = onClose,
                    )
                }
            }
        }
    }
}

// ---------- 新建目录 / 重命名输入框 ----------

@Composable
private fun StoragePromptDialog(
    kind: BrowsePromptKind,
    initial: String,
    busy: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val palette = LocalPalette.current
    var value by remember(kind, initial) { mutableStateOf(initial) }
    var error by remember(kind, initial) { mutableStateOf(false) }
    val title = if (kind == BrowsePromptKind.CreateDir) "新建目录" else "重命名"
    val label = if (kind == BrowsePromptKind.CreateDir) "输入目录名称" else "输入新名称"

    fun submit() {
        if (busy) return
        val trimmed = value.trim()
        if (trimmed.isEmpty()) {
            error = true
        } else {
            error = false
            onConfirm(trimmed)
        }
    }

    EpDialog(
        title = title,
        onDismiss = { if (!busy) onDismiss() },
        width = 420.dp,
        footer = {
            EpButton(
                text = "取消",
                onClick = onDismiss,
                kind = EpButtonKind.Default,
                dialog = true,
                enabled = !busy,
            )
            EpButton(
                text = "确定",
                onClick = { submit() },
                kind = EpButtonKind.Primary,
                dialog = true,
                enabled = !busy,
                loading = busy,
            )
        },
    ) {
        EpField(label = label) {
            Column {
                EpInput(
                    value = value,
                    onValueChange = { next ->
                        value = next
                        if (error && next.isNotBlank()) error = false
                    },
                    isError = error,
                    onSubmit = { submit() },
                )
                if (error) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "名称不能为空",
                        color = palette.danger,
                        fontSize = 12.sp,
                    )
                }
            }
        }
    }
}
