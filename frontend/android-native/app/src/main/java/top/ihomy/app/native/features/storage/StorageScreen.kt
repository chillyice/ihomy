package top.ihomy.app.nativeclient.features.storage

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.EmptyState
import top.ihomy.app.nativeclient.core.design.ErrorState
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpCard
import top.ihomy.app.nativeclient.core.design.EpConfirmDialog
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.EpField
import top.ihomy.app.nativeclient.core.design.EpGlyph
import top.ihomy.app.nativeclient.core.design.EpGlyphIcon
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.EpProgressBar
import top.ihomy.app.nativeclient.core.design.EpScaffold
import top.ihomy.app.nativeclient.core.design.EpTable
import top.ihomy.app.nativeclient.core.design.EpTabletToolbarActions
import top.ihomy.app.nativeclient.core.design.EpTag
import top.ihomy.app.nativeclient.core.design.EpTagKind
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.SectionLabel
import top.ihomy.app.nativeclient.core.design.WebGlyph
import top.ihomy.app.nativeclient.core.design.WebGlyphIcon
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.net.ApiError
import top.ihomy.app.nativeclient.features.home.formatDateTime
import kotlin.math.roundToInt

// ---------- 共享数据模型与本地偏好(文件浏览页也复用) ----------

@Serializable
internal data class StorageDeviceItem(
    val id: Long = 0,
    val name: String = "",
    val deviceType: String = "",
    val rootPath: String? = null,
    val status: String? = null,
)

@Serializable
internal data class StorageBrowseEntry(
    val name: String = "",
    val isDir: Boolean = false,
    val size: Long? = null,
    val modified: Long? = null,
    val fsId: Long? = null,
    val signedUrl: String? = null,
)

@Serializable
internal data class BaiduCredentialInfo(
    val appId: String? = null,
    val appKey: String? = null,
    val secretKeySet: Boolean = false,
    val signKeySet: Boolean = false,
    val authorized: Boolean = false,
    val tokenExpiresAt: String? = null,
    val updatedAt: String? = null,
)

@Serializable
internal data class BaiduAuthUrlResp(val url: String = "")

@Serializable
internal data class BaiduCredentialPayload(
    val appId: String,
    val appKey: String,
    val secretKey: String = "",
    val signKey: String = "",
)

@Serializable
internal data class BaiduCallbackPayload(
    val code: String,
    val state: String,
    val redirectUri: String,
)

@Serializable
internal data class StorageDevicePayload(
    val name: String,
    val deviceType: String,
    val rootPath: String? = null,
    val username: String? = null,
    val password: String? = null,
)

@Serializable
internal data class SyncMapPayload(
    val deviceId: Long,
    val paths: List<String>,
)

@Serializable
internal data class SyncMapStart(val taskId: Long = 0)

@Serializable
internal data class SyncProgress(
    val status: String = "",
    val totalDirs: Int = 0,
    val doneDirs: Int = 0,
    val lastAlbum: String? = null,
    val message: String? = null,
)

/** 对齐 Web localStorage 的默认设备/浏览设备口径(本地偏好,家庭级设备 ID) */
internal object StoragePrefs {
    private const val NAME = "ihomy_storage"
    private const val KEY_DEFAULT = "ihomy:default-storage"
    private const val KEY_PENDING = "ihomy:pending-browse-device"

    fun defaultDeviceId(context: Context): Long =
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE).getLong(KEY_DEFAULT, 0L)

    fun setDefaultDeviceId(context: Context, id: Long) {
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE).edit().putLong(KEY_DEFAULT, id).apply()
    }

    fun setPendingBrowseDeviceId(context: Context, id: Long) {
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE).edit().putLong(KEY_PENDING, id).apply()
    }

    fun consumePendingBrowseDeviceId(context: Context): Long {
        val prefs = context.getSharedPreferences(NAME, Context.MODE_PRIVATE)
        val id = prefs.getLong(KEY_PENDING, 0L)
        if (id != 0L) prefs.edit().remove(KEY_PENDING).apply()
        return id
    }
}

// ---------- 稀疏补齐图标(Element Plus FolderOpened/Star/Share/Download) ----------

internal enum class StorageGlyph { FolderOpen, Star, Share, Download }

@Composable
internal fun StorageGlyphIcon(
    glyph: StorageGlyph,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 14.dp,
) {
    Canvas(modifier = modifier.size(size)) {
        val s = this.size.minDimension / 24f
        scale(s, s, pivot = Offset.Zero) {
            val paint = Stroke(width = 2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            when (glyph) {
                StorageGlyph.FolderOpen -> {
                    val folder = Path().apply {
                        moveTo(3f, 7f)
                        lineTo(3f, 19f)
                        lineTo(21f, 19f)
                        lineTo(21f, 8f)
                        lineTo(11f, 8f)
                        lineTo(9f, 5f)
                        lineTo(4f, 5f)
                        close()
                    }
                    drawPath(folder, tint, style = paint)
                    drawLine(tint, Offset(3f, 10f), Offset(21f, 10f), strokeWidth = 2f, cap = StrokeCap.Round)
                }
                StorageGlyph.Star -> {
                    val star = Path().apply {
                        for (i in 0..9) {
                            val angle = Math.toRadians((-90 + i * 36).toDouble())
                            val r = if (i % 2 == 0) 9.2f else 4.1f
                            val x = 12f + (r * Math.cos(angle)).toFloat()
                            val y = 12f + (r * Math.sin(angle)).toFloat()
                            if (i == 0) moveTo(x, y) else lineTo(x, y)
                        }
                        close()
                    }
                    drawPath(star, tint)
                }
                StorageGlyph.Share -> {
                    drawCircle(tint, radius = 2.4f, center = Offset(18f, 5f), style = paint)
                    drawCircle(tint, radius = 2.4f, center = Offset(6f, 12f), style = paint)
                    drawCircle(tint, radius = 2.4f, center = Offset(18f, 19f), style = paint)
                    drawLine(tint, Offset(8.1f, 10.8f), Offset(15.9f, 6.2f), strokeWidth = 2f, cap = StrokeCap.Round)
                    drawLine(tint, Offset(8.1f, 13.2f), Offset(15.9f, 17.8f), strokeWidth = 2f, cap = StrokeCap.Round)
                }
                StorageGlyph.Download -> {
                    drawLine(tint, Offset(12f, 3f), Offset(12f, 15f), strokeWidth = 2f, cap = StrokeCap.Round)
                    val arrow = Path().apply {
                        moveTo(7f, 10f)
                        lineTo(12f, 15f)
                        lineTo(17f, 10f)
                    }
                    drawPath(arrow, tint, style = paint)
                    drawLine(tint, Offset(4f, 20f), Offset(20f, 20f), strokeWidth = 2f, cap = StrokeCap.Round)
                }
            }
        }
    }
}

@Composable
private fun StorageIconButton(onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(RoundedCornerShape(8.dp))
            .epClickable(onClick = onClick),
        contentAlignment = Alignment.Center,
        content = { content() },
    )
}

private fun isWebDavType(type: String?): Boolean = type == "NEXTCLOUD" || type == "WEBDAV"

private val STORAGE_DEVICE_TYPES = listOf(
    "NAS" to "NAS",
    "REMOTE" to "REMOTE",
    "MOUNT" to "MOUNT",
    "NEXTCLOUD" to "Nextcloud",
    "WEBDAV" to "WebDAV",
    "BAIDU" to "百度网盘",
)

private fun deviceTypeLabel(type: String): String =
    STORAGE_DEVICE_TYPES.firstOrNull { it.first == type }?.second ?: type

private fun syncDeviceIcon(type: String?): String = when (type) {
    "BAIDU" -> "☁️"
    "NEXTCLOUD" -> "☁️"
    "WEBDAV" -> "🔗"
    "NAS" -> "🗄️"
    "MOUNT" -> "📁"
    "REMOTE" -> "🌐"
    else -> "💾"
}

private fun syncRootPath(type: String?): String =
    if (type == "BAIDU" || type == "NEXTCLOUD" || type == "WEBDAV") "/" else ""

private fun joinStoragePath(parent: String, name: String): String =
    if (parent.isBlank() || parent == "/") "/$name" else "${parent.trimEnd('/')}/$name"

// ---------- 存储管理设置页 ----------

/**
 * 存储管理原生页:1:1 移植 storage/Storage.vue(设备管理 + 百度网盘接入 + 目录映射同步)。
 * 文件浏览拆为独立页 [FileBrowseScreen],与 Web /storage/files 路由一致。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StorageScreen(
    onBack: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
    onOpenFiles: () -> Unit = {},
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isTablet = LocalDeviceLayout.current.isTablet
    val isOwner = env.session.isOwner

    var devices by remember { mutableStateOf<List<StorageDeviceItem>>(emptyList()) }
    var loadingDevices by remember { mutableStateOf(true) }
    var devicesError by remember { mutableStateOf<String?>(null) }
    var defaultDeviceId by remember { mutableStateOf(StoragePrefs.defaultDeviceId(context)) }
    var refreshKey by remember { mutableIntStateOf(0) }

    var baiduForm by remember { mutableStateOf(BaiduCredentialInfo()) }
    var baiduLoading by remember { mutableStateOf(false) }
    var baiduLoaded by remember { mutableStateOf(false) }
    var baiduError by remember { mutableStateOf<String?>(null) }

    var clearingThumbs by remember { mutableStateOf(false) }
    var syncVisible by remember { mutableStateOf(false) }

    // 设备编辑弹窗
    var deviceDialog by remember { mutableStateOf(false) }
    var editingId by remember { mutableStateOf<Long?>(null) }
    var formName by remember { mutableStateOf("") }
    var formType by remember { mutableStateOf("NAS") }
    var formRootPath by remember { mutableStateOf("") }
    var formServerUrl by remember { mutableStateOf("") }
    var formUsername by remember { mutableStateOf("") }
    var formPassword by remember { mutableStateOf("") }
    var formAppId by remember { mutableStateOf("") }
    var formAppKey by remember { mutableStateOf("") }
    var formSecretKey by remember { mutableStateOf("") }
    var formSignKey by remember { mutableStateOf("") }
    var formSecretKeySet by remember { mutableStateOf(false) }
    var formSignKeySet by remember { mutableStateOf(false) }
    var savingDevice by remember { mutableStateOf(false) }

    var deleteTarget by remember { mutableStateOf<StorageDeviceItem?>(null) }
    var deleting by remember { mutableStateOf(false) }

    // 百度网盘 OAuth 授权页
    var authUrl by remember { mutableStateOf<String?>(null) }
    var authRedirectUri by remember { mutableStateOf(AppConfig.webUrl("/storage/baidu/callback")) }
    var authVisible by remember { mutableStateOf(false) }

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    LaunchedEffect(refreshKey, isOwner) {
        loadingDevices = true
        devicesError = null
        try {
            devices = env.api.get<List<StorageDeviceItem>>("/storage/device/list")
        } catch (e: Exception) {
            devicesError = (e as? ApiError)?.userMessage ?: "加载失败"
        } finally {
            loadingDevices = false
        }
        if (isOwner) {
            baiduLoading = true
            baiduError = null
            try {
                baiduForm = env.api.get<BaiduCredentialInfo>("/storage/baidu/credential")
            } catch (e: Exception) {
                baiduError = (e as? ApiError)?.userMessage ?: "加载失败"
            } finally {
                baiduLoading = false
                baiduLoaded = true
            }
        }
    }

    val baiduConfigured = !baiduForm.appId.isNullOrBlank() && !baiduForm.appKey.isNullOrBlank()
    val baiduCallbackUrl = AppConfig.webUrl("/storage/baidu/callback")

    fun copyCallbackUrl() {
        try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("baidu-callback-url", baiduCallbackUrl))
            toast("链接已复制")
        } catch (_: Exception) {
            toast("复制失败，请手动复制")
        }
    }

    fun startBaiduAuth() {
        if (!baiduForm.secretKeySet) return
        val redirect = AppConfig.webUrl("/storage/baidu/callback")
        scope.launch {
            try {
                val res = env.api.get<BaiduAuthUrlResp>(
                    "/storage/baidu/auth/url",
                    mapOf("redirectUri" to redirect),
                )
                if (res.url.isBlank()) {
                    toast("授权失败")
                    return@launch
                }
                authRedirectUri = redirect
                authUrl = res.url
                authVisible = true
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "授权失败")
            }
        }
    }

    fun openDevice(row: StorageDeviceItem?) {
        editingId = row?.id
        formName = row?.name.orEmpty()
        formType = row?.deviceType?.takeIf { it.isNotBlank() && it != "SYSTEM" } ?: "NAS"
        formRootPath = ""
        formServerUrl = ""
        formUsername = ""
        formPassword = ""
        formAppId = ""
        formAppKey = ""
        formSecretKey = ""
        formSignKey = ""
        formSecretKeySet = false
        formSignKeySet = false
        if (row != null) {
            if (formType == "BAIDU") {
                formAppId = baiduForm.appId.orEmpty()
                formAppKey = baiduForm.appKey.orEmpty()
                formSecretKeySet = baiduForm.secretKeySet
                formSignKeySet = baiduForm.signKeySet
            } else if (isWebDavType(formType)) {
                val raw = row.rootPath
                if (raw != null && raw.contains("|")) {
                    val parts = raw.split("|")
                    formServerUrl = parts.getOrNull(0).orEmpty()
                    formUsername = parts.getOrNull(1).orEmpty()
                }
            } else {
                formRootPath = row.rootPath.orEmpty()
            }
        }
        deviceDialog = true
    }

    fun saveDevice() {
        if (savingDevice) return
        val type = formType
        if (type == "BAIDU") {
            if (formAppId.isBlank() || formAppKey.isBlank()) {
                toast("AppID 和 AppKey 不能为空")
                return
            }
            savingDevice = true
            scope.launch {
                try {
                    env.api.put<Unit, BaiduCredentialPayload>(
                        "/storage/baidu/credential",
                        BaiduCredentialPayload(
                            appId = formAppId.trim(),
                            appKey = formAppKey.trim(),
                            secretKey = formSecretKey,
                            signKey = formSignKey,
                        ),
                    )
                    val payload = StorageDevicePayload(
                        name = formName,
                        deviceType = "BAIDU",
                        rootPath = "/",
                    )
                    val id = editingId
                    if (id != null) {
                        env.api.put<Unit, StorageDevicePayload>("/storage/device/$id", payload)
                    } else {
                        env.api.post<Unit, StorageDevicePayload>("/storage/device", payload)
                    }
                    toast("操作成功")
                    deviceDialog = false
                    refreshKey++
                } catch (e: Exception) {
                    toast((e as? ApiError)?.userMessage ?: "操作失败")
                } finally {
                    savingDevice = false
                }
            }
            return
        }
        if (isWebDavType(type)) {
            if (formServerUrl.isBlank() || formUsername.isBlank()) {
                toast("服务器地址与账号不能为空")
                return
            }
            if (editingId == null && formPassword.isBlank()) {
                toast("请填写应用密码")
                return
            }
            savingDevice = true
            scope.launch {
                try {
                    val payload = StorageDevicePayload(
                        name = formName,
                        deviceType = type,
                        rootPath = formServerUrl,
                        username = formUsername,
                        password = formPassword,
                    )
                    val id = editingId
                    if (id != null) {
                        env.api.put<Unit, StorageDevicePayload>("/storage/device/$id", payload)
                    } else {
                        env.api.post<Unit, StorageDevicePayload>("/storage/device", payload)
                    }
                    toast("操作成功")
                    deviceDialog = false
                    refreshKey++
                } catch (e: Exception) {
                    toast((e as? ApiError)?.userMessage ?: "操作失败")
                } finally {
                    savingDevice = false
                }
            }
            return
        }
        savingDevice = true
        scope.launch {
            try {
                val payload = StorageDevicePayload(
                    name = formName,
                    deviceType = type,
                    rootPath = formRootPath,
                )
                val id = editingId
                if (id != null) {
                    env.api.put<Unit, StorageDevicePayload>("/storage/device/$id", payload)
                } else {
                    env.api.post<Unit, StorageDevicePayload>("/storage/device", payload)
                }
                toast("操作成功")
                deviceDialog = false
                refreshKey++
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "操作失败")
            } finally {
                savingDevice = false
            }
        }
    }

    fun clearThumbs() {
        if (clearingThumbs) return
        clearingThumbs = true
        scope.launch {
            try {
                val n = env.api.delete<Int>("/storage/thumbs")
                toast("已清理 $n 个缩略图,下次打开相册会重新生成")
            } catch (_: Exception) {
                toast("操作失败")
            } finally {
                clearingThumbs = false
            }
        }
    }

    EpScaffold(
        title = "存储管理",
        onBack = onBack,
        onOpenWeb = onOpenWeb,
        webPath = "/settings?tab=storage",
        onRefresh = { refreshKey++ },
    ) {
        if (isTablet) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                EpTabletToolbarActions(
                    title = "存储管理",
                    webPath = "/settings?tab=storage",
                    onOpenWeb = onOpenWeb,
                    onRefresh = { refreshKey++ },
                )
            }
        }

        // 设备管理
        EpCard(
            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
            padding = PaddingValues(20.dp),
        ) {
            SectionLabel("存储设备")
            Spacer(Modifier.height(16.dp))
            if (isOwner) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    EpButton(
                        text = "添加设备",
                        onClick = { openDevice(null) },
                        kind = EpButtonKind.Primary,
                        plain = true,
                    )
                }
            }
            when {
                loadingDevices && devices.isEmpty() -> LoadingState()
                devicesError != null && devices.isEmpty() -> ErrorState(
                    message = devicesError ?: "加载失败",
                    onRetry = { refreshKey++ },
                )
                devices.isEmpty() -> EmptyState("暂无数据")
                else -> {
                    val nameWeight = if (isTablet) 1.5f else 1.0f
                    val typeWeight = 0.9f
                    val rootWeight = 2.0f
                    val actionWeight = if (isTablet) 1.25f else 1.05f
                    val headers = if (isTablet) {
                        listOf(
                            "设备名称" to nameWeight,
                            "设备类型" to typeWeight,
                            "根路径" to rootWeight,
                            "操作" to actionWeight,
                        )
                    } else {
                        listOf(
                            "设备名称" to nameWeight,
                            "操作" to actionWeight,
                        )
                    }
                    EpTable(headers = headers, rowCount = devices.size) { index ->
                        val d = devices[index]
                        val cellFont = if (isTablet) 14.sp else 12.sp
                        Row(
                            modifier = Modifier.weight(nameWeight).padding(end = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = d.name,
                                color = palette.text,
                                fontSize = cellFont,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (d.id == defaultDeviceId) {
                                Spacer(Modifier.width(6.dp))
                                EpTag("默认", kind = EpTagKind.Success)
                            }
                        }
                        if (isTablet) {
                            Text(
                                text = d.deviceType,
                                color = palette.text,
                                fontSize = cellFont,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(typeWeight).padding(end = 6.dp),
                            )
                            Row(modifier = Modifier.weight(rootWeight).padding(end = 6.dp)) {
                                if (d.id != 0L && d.deviceType != "BAIDU") {
                                    Text(
                                        text = d.rootPath.orEmpty(),
                                        color = palette.text,
                                        fontSize = cellFont,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                } else {
                                    Text(
                                        text = "—",
                                        color = palette.text2,
                                        fontSize = cellFont,
                                        modifier = Modifier.alpha(0.5f),
                                    )
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.weight(actionWeight).padding(end = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Start,
                        ) {
                            if (d.id != 0L) {
                                StorageIconButton(onClick = {
                                    StoragePrefs.setPendingBrowseDeviceId(context, d.id)
                                    onOpenFiles()
                                }) {
                                    StorageGlyphIcon(StorageGlyph.FolderOpen, palette.text2, size = 15.dp)
                                }
                            }
                            if (d.id != 0L && d.id != defaultDeviceId && isOwner) {
                                StorageIconButton(onClick = {
                                    defaultDeviceId = d.id
                                    StoragePrefs.setDefaultDeviceId(context, d.id)
                                    toast("操作成功")
                                }) {
                                    StorageGlyphIcon(StorageGlyph.Star, palette.green, size = 15.dp)
                                }
                            }
                            if (d.id != 0L && isOwner) {
                                StorageIconButton(onClick = { openDevice(d) }) {
                                    EpGlyphIcon(EpGlyph.Edit, palette.text2, size = 14.dp)
                                }
                            }
                            if (d.id != 0L && isOwner) {
                                StorageIconButton(onClick = { deleteTarget = d }) {
                                    EpGlyphIcon(EpGlyph.Delete, palette.danger, size = 14.dp)
                                }
                            }
                        }
                    }
                }
            }
        }

        // 百度网盘接入(仅家长可见)
        if (isOwner) {
            EpCard(
                modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                padding = PaddingValues(20.dp),
            ) {
                SectionLabel("百度网盘接入")
                Spacer(Modifier.height(16.dp))
                when {
                    baiduLoading && !baiduLoaded -> LoadingState()
                    baiduError != null && !baiduLoaded -> ErrorState(
                        message = baiduError ?: "加载失败",
                        onRetry = { refreshKey++ },
                    )
                    !baiduConfigured -> BaiduInfoAlert(
                        "尚未配置：请通过「添加设备」选择类型「百度网盘」并填写 API 凭证（AppID/AppKey/SecretKey/SignKey）",
                    )
                    else -> {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (baiduForm.authorized) {
                                EpTag("已授权", kind = EpTagKind.Success)
                            } else {
                                EpTag("未授权", kind = EpTagKind.Info)
                            }
                            EpButton(
                                text = if (baiduForm.authorized) "重新授权" else "授权百度网盘",
                                onClick = { startBaiduAuth() },
                                enabled = baiduForm.secretKeySet,
                            )
                        }
                        FlowRow(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "回调页地址(需与开放平台「授权回调页地址」一致):",
                                color = palette.text,
                                fontSize = 14.sp,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (palette.isDark) Color.White.copy(alpha = 0.06f) else Color(0xFFF5F7FA))
                                        .padding(horizontal = 8.dp, vertical = 2.dp),
                                ) {
                                    Text(
                                        text = baiduCallbackUrl,
                                        color = palette.text,
                                        fontSize = 12.sp,
                                        lineHeight = 16.sp,
                                        fontFamily = FontFamily.Monospace,
                                    )
                                }
                                EpButton(
                                    text = "复制",
                                    onClick = { copyCallbackUrl() },
                                    small = true,
                                )
                            }
                        }
                        if (baiduForm.authorized && !baiduForm.tokenExpiresAt.isNullOrBlank()) {
                            Text(
                                text = "授权有效期至 ${formatDateTime(baiduForm.tokenExpiresAt)},到期后请重新授权",
                                color = palette.text2,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(bottom = 12.dp),
                            )
                        }
                    }
                }
            }
        }

        // 从设备同步(目录映射)
        EpCard(
            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
            padding = PaddingValues(20.dp),
        ) {
            SectionLabel("从设备同步（目录映射）")
            Spacer(Modifier.height(16.dp))
            Text(
                text = "勾选设备目录后建立同层级相册映射：照片以记录形式展示，文件保留在原设备，不拷贝到 ihomy 服务器。删除映射相册不影响设备文件。",
                color = palette.text2,
                fontSize = 13.sp,
                lineHeight = 20.sp,
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            )
            if (isOwner) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    EpButton(
                        text = "清理缩略图",
                        onClick = { clearThumbs() },
                        loading = clearingThumbs,
                    )
                    EpButton(
                        text = "从设备同步",
                        onClick = { syncVisible = true },
                        kind = EpButtonKind.Primary,
                    )
                }
            }
        }
    }

    if (deviceDialog) {
        EpDialog(
            title = if (editingId != null) "编辑" else "添加设备",
            onDismiss = { if (!savingDevice) deviceDialog = false },
            width = 480.dp,
            footer = {
                EpButton(
                    text = "取消",
                    onClick = { deviceDialog = false },
                    dialog = true,
                    enabled = !savingDevice,
                )
                EpButton(
                    text = "确定",
                    onClick = { saveDevice() },
                    kind = EpButtonKind.Primary,
                    dialog = true,
                    loading = savingDevice,
                    enabled = !savingDevice,
                )
            },
        ) {
            EpField(label = "设备名称") {
                EpInput(
                    value = formName,
                    onValueChange = { formName = it },
                    placeholder = "如：客厅 NAS",
                )
            }
            EpField(label = "设备类型") {
                DeviceTypeSelect(
                    value = formType,
                    onSelect = { formType = it },
                )
            }
            if (formType != "BAIDU" && !isWebDavType(formType)) {
                EpField(label = "根路径") {
                    EpInput(
                        value = formRootPath,
                        onValueChange = { formRootPath = it },
                        placeholder = "服务器可访问目录，如 /mnt/nas/photo",
                    )
                }
            }
            if (isWebDavType(formType)) {
                EpField(label = "服务器地址") {
                    EpInput(
                        value = formServerUrl,
                        onValueChange = { formServerUrl = it },
                        placeholder = if (formType == "NEXTCLOUD") {
                            "Nextcloud 地址，如 https://cloud.example.com（自动拼接 DAV 路径）"
                        } else {
                            "DAV 地址，如 https://dav.jianguoyun.com/dav 或 NAS 的 WebDAV 地址"
                        },
                    )
                }
                EpField(label = "账号") {
                    EpInput(
                        value = formUsername,
                        onValueChange = { formUsername = it },
                        placeholder = "登录账号（Nextcloud 用户名 / 坚果云账号）",
                    )
                }
                EpField(label = "应用密码") {
                    EpInput(
                        value = formPassword,
                        onValueChange = { formPassword = it },
                        placeholder = if (editingId != null) {
                            "已配置，留空保持不变"
                        } else {
                            "应用专用密码（Nextcloud 设置-安全 / 坚果云-安全选项 生成）"
                        },
                        password = true,
                    )
                }
            }
            if (formType == "BAIDU") {
                EpField(label = "AppID") {
                    EpInput(
                        value = formAppId,
                        onValueChange = { formAppId = it },
                        placeholder = "百度网盘开放平台 AppID",
                    )
                }
                EpField(label = "AppKey") {
                    EpInput(
                        value = formAppKey,
                        onValueChange = { formAppKey = it },
                        placeholder = "百度网盘开放平台 AppKey",
                    )
                }
                EpField(label = "SecretKey") {
                    EpInput(
                        value = formSecretKey,
                        onValueChange = { formSecretKey = it },
                        placeholder = if (formSecretKeySet) "已配置，留空保持不变" else "请输入 SecretKey",
                        password = true,
                    )
                }
                EpField(label = "SignKey") {
                    EpInput(
                        value = formSignKey,
                        onValueChange = { formSignKey = it },
                        placeholder = if (formSignKeySet) "已配置，留空保持不变" else "请输入 SignKey",
                        password = true,
                    )
                }
            }
        }
    }

    deleteTarget?.let { target ->
        EpConfirmDialog(
            title = "提示",
            message = "确定删除吗？删除后无法恢复。",
            onDismiss = { if (!deleting) deleteTarget = null },
            onConfirm = {
                if (!deleting) {
                    deleting = true
                    scope.launch {
                        try {
                            env.api.delete<Unit>("/storage/device/${target.id}")
                            toast("操作成功")
                            deleteTarget = null
                            refreshKey++
                        } catch (e: Exception) {
                            toast((e as? ApiError)?.userMessage ?: "操作失败")
                        } finally {
                            deleting = false
                        }
                    }
                }
            },
            busy = deleting,
        )
    }

    if (syncVisible) {
        StorageSyncDialog(onDismiss = { syncVisible = false })
    }

    if (authVisible && authUrl != null) {
        BaiduAuthDialog(
            authUrl = authUrl.orEmpty(),
            redirectUri = authRedirectUri,
            onClose = {
                authVisible = false
                authUrl = null
            },
            onAuthorized = {
                authVisible = false
                authUrl = null
                refreshKey++
            },
        )
    }
}

@Composable
private fun BaiduInfoAlert(text: String) {
    val palette = LocalPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(if (palette.isDark) Color.White.copy(alpha = 0.05f) else Color(0xFFF4F4F5))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .padding(top = 2.dp)
                .size(16.dp)
                .clip(CircleShape)
                .background(if (palette.isDark) Color.White.copy(alpha = 0.12f) else Color(0xFF909399)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "i",
                color = if (palette.isDark) palette.text2 else Color.White,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        Text(
            text = text,
            color = if (palette.isDark) palette.text2 else Color(0xFF73767A),
            fontSize = 13.sp,
            lineHeight = 20.sp,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun DeviceTypeSelect(
    value: String,
    onSelect: (String) -> Unit,
) {
    val palette = LocalPalette.current
    var open by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    val borderColor = if (palette.isDark) Color(0xFFE8DCC8).copy(alpha = 0.12f) else Color(0xFFE4DDD0)
    val inputBg = if (palette.isDark) Color.White.copy(alpha = 0.04f) else Color(0xFFFDFBF8)
    Box(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp)
                .clip(shape)
                .background(inputBg, shape)
                .border(1.dp, borderColor, shape)
                .epClickable { open = true }
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = deviceTypeLabel(value),
                color = palette.text,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            WebGlyphIcon(WebGlyph.ChevronDown, palette.text3, size = 14.dp)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            STORAGE_DEVICE_TYPES.forEach { (v, label) ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = label,
                            color = if (v == value) palette.brand else palette.text,
                            fontSize = 14.sp,
                            fontWeight = if (v == value) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    },
                    onClick = {
                        onSelect(v)
                        open = false
                    },
                )
            }
        }
    }
}

// ---------- 百度网盘 OAuth 授权弹窗(内嵌 WebView,拦截回调页后调后端完成授权) ----------

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun BaiduAuthDialog(
    authUrl: String,
    redirectUri: String,
    onClose: () -> Unit,
    onAuthorized: () -> Unit,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var processing by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var handled by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    fun handleCallback(url: String) {
        if (handled) return
        handled = true
        val uri = Uri.parse(url)
        val code = uri.getQueryParameter("code")
        val state = uri.getQueryParameter("state")
        val error = uri.getQueryParameter("error")
        val errorDesc = uri.getQueryParameter("error_description")
        if (!error.isNullOrBlank()) {
            processing = false
            errorText = "授权失败: ${errorDesc?.takeIf { it.isNotBlank() } ?: error}"
            return
        }
        if (code.isNullOrBlank() || state.isNullOrBlank()) {
            processing = false
            errorText = "授权失败"
            return
        }
        processing = true
        scope.launch {
            try {
                env.api.post<Unit, BaiduCallbackPayload>(
                    "/storage/baidu/auth/callback",
                    BaiduCallbackPayload(code = code, state = state, redirectUri = redirectUri),
                )
                toast("百度网盘授权成功！")
                onAuthorized()
            } catch (e: Exception) {
                errorText = "授权失败: ${(e as? ApiError)?.userMessage ?: "请稍后重试"}"
            } finally {
                processing = false
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.let { view ->
                runCatching {
                    view.stopLoading()
                    view.loadUrl("about:blank")
                    view.destroy()
                }
            }
            webViewRef = null
        }
    }

    Dialog(
        onDismissRequest = { if (!processing) onClose() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            val dialogHeight = (maxHeight * 0.88f).coerceAtMost(640.dp)
            val shape = RoundedCornerShape(14.dp)
            Column(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .height(dialogHeight)
                    .clip(shape)
                    .background(palette.card, shape)
                    .border(1.dp, palette.border, shape),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 10.dp, top = 14.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "百度网盘授权",
                        color = palette.primary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .epClickable(enabled = !processing) { onClose() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(text = "✕", color = palette.text3, fontSize = 14.sp)
                    }
                }
                if (errorText != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(horizontal = 24.dp, vertical = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = errorText.orEmpty(),
                            color = palette.danger,
                            fontSize = 14.sp,
                            lineHeight = 22.sp,
                        )
                        Spacer(Modifier.height(18.dp))
                        EpButton(
                            text = "返回存储设置",
                            onClick = onClose,
                            kind = EpButtonKind.Primary,
                        )
                    }
                } else {
                    Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                WebView(ctx).apply {
                                    settings.javaScriptEnabled = true
                                    settings.domStorageEnabled = true
                                    webViewClient = object : WebViewClient() {
                                        override fun shouldOverrideUrlLoading(
                                            view: WebView?,
                                            request: WebResourceRequest?,
                                        ): Boolean {
                                            val url = request?.url?.toString().orEmpty()
                                            if (url.startsWith(redirectUri)) {
                                                view?.stopLoading()
                                                handleCallback(url)
                                                return true
                                            }
                                            return false
                                        }

                                        override fun onPageStarted(
                                            view: WebView?,
                                            url: String?,
                                            favicon: android.graphics.Bitmap?,
                                        ) {
                                            if (url != null && url.startsWith(redirectUri)) {
                                                view?.stopLoading()
                                                handleCallback(url)
                                            }
                                            super.onPageStarted(view, url, favicon)
                                        }
                                    }
                                    webViewRef = this
                                    this.loadUrl(authUrl)
                                }
                            },
                        )
                        if (processing) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(palette.card.copy(alpha = 0.86f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(26.dp),
                                        color = palette.brand,
                                        strokeWidth = 2.5.dp,
                                    )
                                    Text(
                                        text = "正在完成百度网盘授权…",
                                        color = palette.text,
                                        fontSize = 13.sp,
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

// ---------- 从设备同步向导(选设备 → 目录树懒加载勾选 → 映射为相册) ----------

@Composable
private fun StorageSyncDialog(onDismiss: () -> Unit) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var step by remember { mutableIntStateOf(1) }
    var devices by remember { mutableStateOf<List<StorageDeviceItem>>(emptyList()) }
    var loadingDevices by remember { mutableStateOf(true) }
    var device by remember { mutableStateOf<StorageDeviceItem?>(null) }

    var treeChildren by remember { mutableStateOf<Map<String, List<StorageBrowseEntry>>>(emptyMap()) }
    var expanded by remember { mutableStateOf<Set<String>>(emptySet()) }
    var loadingTree by remember { mutableStateOf(false) }
    var loadingNodes by remember { mutableStateOf<Set<String>>(emptySet()) }
    var selectedPaths by remember { mutableStateOf<Set<String>>(emptySet()) }

    var syncing by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<SyncProgress?>(null) }
    var resultMessage by remember { mutableStateOf<String?>(null) }
    var activeTaskId by remember { mutableStateOf<Long?>(null) }

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    LaunchedEffect(Unit) {
        loadingDevices = true
        try {
            devices = env.api.get<List<StorageDeviceItem>>("/storage/device/list").filter { it.id != 0L }
        } catch (e: Exception) {
            toast((e as? ApiError)?.userMessage ?: "加载失败")
            devices = emptyList()
        } finally {
            loadingDevices = false
        }
    }

    fun pickDevice(d: StorageDeviceItem) {
        device = d
        step = 2
        selectedPaths = emptySet()
        treeChildren = emptyMap()
        expanded = emptySet()
        loadingTree = true
        resultMessage = null
        progress = null
        activeTaskId = null
        scope.launch {
            try {
                val items = env.api.get<List<StorageBrowseEntry>>(
                    "/storage/browse",
                    mapOf("deviceId" to d.id.toString(), "path" to syncRootPath(d.deviceType)),
                ).filter { it.isDir }
                treeChildren = mapOf(SYNC_ROOT_KEY to items)
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "读取目录失败")
                treeChildren = mapOf(SYNC_ROOT_KEY to emptyList())
            } finally {
                expanded = setOf(SYNC_ROOT_KEY)
                loadingTree = false
            }
        }
    }

    fun toggleExpand(key: String, path: String) {
        if (key in expanded) {
            expanded = expanded - key
            return
        }
        expanded = expanded + key
        if (treeChildren[key] == null) {
            val d = device ?: return
            loadingNodes = loadingNodes + key
            scope.launch {
                try {
                    val items = env.api.get<List<StorageBrowseEntry>>(
                        "/storage/browse",
                        mapOf("deviceId" to d.id.toString(), "path" to path),
                    ).filter { it.isDir }
                    treeChildren = treeChildren + (key to items)
                } catch (e: Exception) {
                    toast((e as? ApiError)?.userMessage ?: "读取目录失败")
                    treeChildren = treeChildren + (key to emptyList())
                } finally {
                    loadingNodes = loadingNodes - key
                }
            }
        }
    }

    val checkedPaths = remember(selectedPaths) {
        selectedPaths.filter { p ->
            selectedPaths.none { o -> o != p && o.length > p.length && o.startsWith("$p/") }
        }
    }

    fun startSync() {
        val d = device ?: return
        val paths = checkedPaths
        if (paths.isEmpty() || syncing) return
        syncing = true
        resultMessage = null
        progress = SyncProgress(status = "RUNNING", totalDirs = paths.size)
        scope.launch {
            try {
                val res = env.api.post<SyncMapStart, SyncMapPayload>(
                    "/storage/map",
                    SyncMapPayload(deviceId = d.id, paths = paths),
                )
                activeTaskId = res.taskId
            } catch (e: Exception) {
                syncing = false
                activeTaskId = null
                toast((e as? ApiError)?.userMessage ?: "同步失败")
            }
        }
    }

    LaunchedEffect(syncing, activeTaskId) {
        val taskId = activeTaskId
        if (!syncing || taskId == null) return@LaunchedEffect
        while (true) {
            delay(1000)
            try {
                val p = env.api.get<SyncProgress>("/storage/sync/progress/$taskId")
                progress = p
                if (p.status == "DONE" || p.status == "FAILED") {
                    syncing = false
                    if (p.status == "DONE") {
                        val msg = p.message?.takeIf { it.isNotBlank() } ?: "同步完成"
                        resultMessage = msg
                        toast(msg)
                        delay(800)
                        onDismiss()
                    } else {
                        toast(p.message?.takeIf { it.isNotBlank() } ?: "同步失败")
                    }
                    break
                }
            } catch (_: Exception) {
                syncing = false
                break
            }
        }
    }

    EpDialog(
        title = "从设备同步",
        onDismiss = { onDismiss() },
        width = 560.dp,
        footer = {
            if (step == 2 && !syncing) {
                EpButton(
                    text = "返回",
                    onClick = {
                        step = 1
                        selectedPaths = emptySet()
                        treeChildren = emptyMap()
                        expanded = emptySet()
                        progress = null
                        resultMessage = null
                        activeTaskId = null
                    },
                    dialog = true,
                )
            }
            EpButton(
                text = if (syncing) "后台运行" else "取消",
                onClick = onDismiss,
                dialog = true,
            )
            if (step == 2 && !syncing) {
                EpButton(
                    text = "同步 ${checkedPaths.size} 个目录",
                    onClick = { startSync() },
                    kind = EpButtonKind.Primary,
                    dialog = true,
                    enabled = checkedPaths.isNotEmpty(),
                )
            }
        },
    ) {
        if (step == 1) {
            Text(
                text = "选择要同步的存储设备，勾选的目录将映射为层级相册",
                color = palette.text2,
                fontSize = 13.sp,
                lineHeight = 20.sp,
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            )
            when {
                loadingDevices && devices.isEmpty() -> LoadingState()
                devices.isEmpty() -> EmptyState("还没有自定义设备，请先添加")
                else -> {
                    devices.forEach { d ->
                        val active = device?.id == d.id
                        val shape = RoundedCornerShape(10.dp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 10.dp)
                                .clip(shape)
                                .background(
                                    if (palette.isDark) palette.card2.copy(alpha = 0.55f) else palette.card2.copy(alpha = 0.45f),
                                    shape,
                                )
                                .border(1.dp, if (active) palette.primary else palette.border, shape)
                                .epClickable { pickDevice(d) }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(text = syncDeviceIcon(d.deviceType), fontSize = 22.sp)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = d.name,
                                    color = palette.text,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = d.deviceType,
                                    color = palette.text2,
                                    fontSize = 11.sp,
                                )
                            }
                            if (active) {
                                EpTag("已选择", kind = EpTagKind.Success)
                            }
                        }
                    }
                }
            }
        } else {
            val currentDevice = device
            Text(
                text = "勾选要同步到「${currentDevice?.name.orEmpty()}」的目录（含子目录）",
                color = palette.text2,
                fontSize = 13.sp,
                lineHeight = 20.sp,
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            )
            val treeShape = RoundedCornerShape(10.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 80.dp, max = 380.dp)
                    .clip(treeShape)
                    .border(1.dp, palette.border, treeShape)
                    .verticalScroll(rememberScrollState())
                    .padding(8.dp),
            ) {
                if (loadingTree) {
                    LoadingState()
                } else {
                    SyncTreeNodes(
                        parentKey = SYNC_ROOT_KEY,
                        parentPath = syncRootPath(currentDevice?.deviceType),
                        level = 0,
                        childrenMap = treeChildren,
                        expanded = expanded,
                        loadingKeys = loadingNodes,
                        selected = selectedPaths,
                        onToggleExpanded = { key, path -> toggleExpand(key, path) },
                        onToggleSelected = { path ->
                            selectedPaths = if (path in selectedPaths) {
                                selectedPaths - path
                            } else {
                                selectedPaths + path
                            }
                        },
                    )
                }
            }
        }

        if (syncing) {
            val p = progress
            val fraction = if (p == null || p.totalDirs <= 0) {
                0f
            } else {
                (p.doneDirs.toFloat() / p.totalDirs.toFloat()).coerceIn(0f, 1f)
            }
            val pct = (fraction * 100).roundToInt()
            Column(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    EpProgressBar(
                        fraction = fraction,
                        modifier = Modifier.weight(1f),
                        color = if (p?.status == "DONE") palette.green else palette.brand,
                    )
                    Text(text = "$pct%", color = palette.text2, fontSize = 12.sp)
                }
                val last = p?.lastAlbum
                Text(
                    text = if (!last.isNullOrBlank()) "同步中… · $last" else "同步中…",
                    color = palette.text2,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        } else if (resultMessage != null) {
            Text(
                text = resultMessage.orEmpty(),
                color = palette.text,
                fontSize = 13.sp,
                lineHeight = 20.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(palette.bg2)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
    }
}

private const val SYNC_ROOT_KEY = "__root__"

@Composable
private fun SyncTreeNodes(
    parentKey: String,
    parentPath: String,
    level: Int,
    childrenMap: Map<String, List<StorageBrowseEntry>>,
    expanded: Set<String>,
    loadingKeys: Set<String>,
    selected: Set<String>,
    onToggleExpanded: (String, String) -> Unit,
    onToggleSelected: (String) -> Unit,
) {
    val palette = LocalPalette.current
    val entries = childrenMap[parentKey]
    if (entries == null) {
        if (parentKey in loadingKeys) {
            Text(
                text = "加载中...",
                color = palette.text3,
                fontSize = 12.sp,
                modifier = Modifier.padding(start = (level * 16 + 24).dp, top = 4.dp, bottom = 4.dp),
            )
        }
        return
    }
    entries.forEach { entry ->
        val path = joinStoragePath(parentPath, entry.name)
        val isExpanded = path in expanded
        val isLoading = path in loadingKeys
        val isSelected = path in selected
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = (level * 16).dp)
                .clip(RoundedCornerShape(8.dp))
                .epClickable { onToggleSelected(path) }
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .epClickable { onToggleExpanded(path, path) },
                contentAlignment = Alignment.Center,
            ) {
                if (isLoading) {
                    Text(text = "…", color = palette.text3, fontSize = 11.sp)
                } else {
                    WebGlyphIcon(
                        glyph = if (isExpanded) WebGlyph.ChevronDown else WebGlyph.ChevronRight,
                        tint = palette.text3,
                        size = 12.dp,
                    )
                }
            }
            val boxShape = RoundedCornerShape(4.dp)
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .clip(boxShape)
                    .background(if (isSelected) palette.brand else Color.Transparent)
                    .border(1.dp, if (isSelected) palette.brand else palette.text3, boxShape),
                contentAlignment = Alignment.Center,
            ) {
                if (isSelected) {
                    EpGlyphIcon(EpGlyph.Check, palette.brandText, size = 10.dp)
                }
            }
            Text(
                text = entry.name,
                color = palette.text,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        if (isExpanded) {
            SyncTreeNodes(
                parentKey = path,
                parentPath = path,
                level = level + 1,
                childrenMap = childrenMap,
                expanded = expanded,
                loadingKeys = loadingKeys,
                selected = selected,
                onToggleExpanded = onToggleExpanded,
                onToggleSelected = onToggleSelected,
            )
        }
    }
}
