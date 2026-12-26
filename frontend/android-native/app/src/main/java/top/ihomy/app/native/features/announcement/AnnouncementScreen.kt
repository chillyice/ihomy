package top.ihomy.app.nativeclient.features.announcement

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.key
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.EmptyState
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpCard
import top.ihomy.app.nativeclient.core.design.EpGlyph
import top.ihomy.app.nativeclient.core.design.EpIconAction
import top.ihomy.app.nativeclient.core.design.EpConfirmDialog
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.EpField
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.EpNumberInput
import top.ihomy.app.nativeclient.core.design.EpScaffold
import top.ihomy.app.nativeclient.core.design.EpTabletToolbarActions
import top.ihomy.app.nativeclient.core.design.EpAdaptiveGrid
import top.ihomy.app.nativeclient.core.design.ErrorState
import top.ihomy.app.nativeclient.core.design.IhomySwitch
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.ToolbarRight
import top.ihomy.app.nativeclient.core.design.WebToolbar
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.models.AnnouncementItem
import top.ihomy.app.nativeclient.core.models.AnnouncementPayload
import top.ihomy.app.nativeclient.core.models.UploadResult
import top.ihomy.app.nativeclient.core.net.ApiError
import top.ihomy.app.nativeclient.features.book.BookDateField
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

internal fun announcementQuery(hid: String?, homeId: String?): Map<String, String> = when {
    !hid.isNullOrBlank() -> mapOf("hid" to hid)
    !homeId.isNullOrBlank() -> mapOf("home_id" to homeId)
    else -> emptyMap()
}

@Composable
fun AnnouncementScreen(
    onBack: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
    initialHid: String? = null,
    initialHomeId: String? = null,
) {
    val session = LocalEnvironment.current.session
    val state by session.state.collectAsState()
    val user = session.currentUserSnapshot()
    val query = announcementQuery(initialHid, initialHomeId)
    key(state::class, user?.id, user?.familyId, user?.role, query) {
        AnnouncementContent(onBack, query)
    }
}

@Composable
private fun AnnouncementContent(onBack: () -> Unit, query: Map<String, String>) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isTablet = device.isTablet
    val loggedIn = env.session.isLoggedIn
    val isOwner = env.session.isOwner && query.isEmpty()

    var list by remember { mutableStateOf<List<AnnouncementItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var refreshKey by remember { mutableIntStateOf(0) }

    var editorVisible by remember { mutableStateOf(false) }
    var editId by remember { mutableStateOf<Long?>(null) }
    var title by remember { mutableStateOf("") }
    var imageUrl by remember { mutableStateOf("") }
    var linkUrl by remember { mutableStateOf("") }
    var startDate by remember { mutableStateOf("") }
    var endDate by remember { mutableStateOf("") }
    var sortOrder by remember { mutableStateOf("0") }
    var enabled by remember { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }
    var uploading by remember { mutableStateOf(false) }

    var deleteTarget by remember { mutableStateOf<AnnouncementItem?>(null) }
    var deleting by remember { mutableStateOf(false) }

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    fun todayStr(): String = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())

    fun statusText(item: AnnouncementItem): String {
        if (item.enabled == 0) return "已停用"
        val today = todayStr()
        val start = item.startDate?.take(10)
        val end = item.endDate?.take(10)
        if (!start.isNullOrEmpty() && start > today) return "待生效"
        if (!end.isNullOrEmpty() && end < today) return "已过期"
        return ""
    }

    fun statusColor(text: String): Color = when (text) {
        "已停用" -> Color(0x8C000000)
        "已过期" -> Color(0xD9787878)
        "待生效" -> Color(0xE6E6A23C)
        else -> Color.Transparent
    }

    LaunchedEffect(refreshKey) {
        loading = true
        error = null
        try {
            list = env.api.get<List<AnnouncementItem>>("/announcement/list", query)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = (e as? ApiError)?.userMessage ?: "公告加载失败"
        } finally {
            loading = false
        }
    }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null || uploading) return@rememberLauncherForActivityResult
        uploading = true
        scope.launch {
            var temp: File? = null
            try {
                val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
                val ext = when {
                    mime.contains("png") -> "png"
                    mime.contains("webp") -> "webp"
                    mime.contains("gif") -> "gif"
                    else -> "jpg"
                }
                val part = withContext(Dispatchers.IO) {
                    val file = File(context.cacheDir, "ann_${UUID.randomUUID()}.$ext")
                    temp = file
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        file.outputStream().use { output -> input.copyTo(output) }
                    }
                    MultipartBody.Part.createFormData(
                        "file",
                        "banner.$ext",
                        file.asRequestBody(mime.toMediaTypeOrNull()),
                    )
                }
                val uploaded = env.api.postMultipart<UploadResult>("/file/upload", listOf(part))
                imageUrl = uploaded.url
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "图片上传失败")
            } finally {
                withContext(Dispatchers.IO) { runCatching { temp?.delete() } }
                uploading = false
            }
        }
    }

    fun openEditor(item: AnnouncementItem?) {
        editId = item?.id
        title = item?.title.orEmpty()
        imageUrl = item?.imageUrl.orEmpty()
        linkUrl = item?.linkUrl.orEmpty()
        startDate = item?.startDate?.take(10).orEmpty()
        endDate = item?.endDate?.take(10).orEmpty()
        sortOrder = (item?.sortOrder ?: 0).toString()
        enabled = item?.enabled != 0
        editorVisible = true
    }

    fun submit() {
        if (!isOwner || saving || uploading) return
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) {
            toast("请输入公告标题")
            return
        }
        val cleanStart = startDate.trim().takeIf { it.isNotEmpty() }
        val cleanEnd = endDate.trim().takeIf { it.isNotEmpty() }
        if (cleanStart != null && cleanEnd != null && cleanStart > cleanEnd) {
            toast("结束日期不能早于开始日期")
            return
        }
        saving = true
        scope.launch {
            try {
                val payload = AnnouncementPayload(
                    title = cleanTitle,
                    imageUrl = imageUrl.trim().ifBlank { null },
                    linkUrl = linkUrl.trim().ifBlank { null },
                    sortOrder = sortOrder.trim().toIntOrNull()?.coerceIn(0, 9999) ?: 0,
                    enabled = if (enabled) 1 else 0,
                    startDate = cleanStart,
                    endDate = cleanEnd,
                )
                if (editId != null) {
                    env.api.put<Unit, AnnouncementPayload>("/announcement/${editId}", payload)
                } else {
                    env.api.post<Unit, AnnouncementPayload>("/announcement", payload)
                }
                toast("保存成功")
                editorVisible = false
                refreshKey++
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "保存失败")
            } finally {
                saving = false
            }
        }
    }

    fun confirmDelete() {
        val target = deleteTarget ?: return
        if (deleting) return
        deleting = true
        scope.launch {
            try {
                env.api.delete<Unit>("/announcement/${target.id}")
                toast("已删除")
                deleteTarget = null
                refreshKey++
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "删除失败")
            } finally {
                deleting = false
            }
        }
    }

    fun openLink(item: AnnouncementItem) {
        val raw = item.linkUrl?.trim().orEmpty()
        if (raw.isEmpty()) return
        val url = if (raw.startsWith("http://") || raw.startsWith("https://")) raw else "https://$raw"
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }.onFailure { toast("无法打开链接") }
    }

    EpScaffold(
        title = "家庭公告",
        onBack = onBack,
        onRefresh = { refreshKey++ },
    ) {
        WebToolbar {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                EpTabletToolbarActions(
                    title = "家庭公告",
                    webPath = null,
                    onOpenWeb = null,
                    onRefresh = { refreshKey++ },
                )
                if (!isOwner) {
                    Text(
                        text = "仅家长可发布与维护",
                        color = palette.text2,
                        fontSize = 12.sp,
                    )
                }
                Spacer(Modifier.weight(1f))
                ToolbarRight {
                    if (isOwner) {
                        EpButton(
                            text = "发布公告",
                            onClick = { openEditor(null) },
                            kind = EpButtonKind.Primary,
                        )
                    }
                }
            }
        }

        when {
            loading && list.isEmpty() -> LoadingState()
            error != null && list.isEmpty() -> ErrorState(
                message = error.orEmpty(),
                onRetry = { refreshKey++ },
            )
            list.isEmpty() -> EmptyState(if (loggedIn) "还没有公告" else "暂无公告")
            else -> {
                val card: @Composable (AnnouncementItem) -> Unit = { item ->
                    AnnouncementCard(
                        item = item,
                        owner = isOwner,
                        statusText = statusText(item),
                        statusColor = statusColor(statusText(item)),
                        onOpenLink = { openLink(item) },
                        onEdit = { openEditor(item) },
                        onDelete = { deleteTarget = item },
                    )
                }
                if (isTablet) {
                    EpAdaptiveGrid(items = list, minCellWidth = 300.dp, spacing = 16.dp) { card(it) }
                } else {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        list.forEach { card(it) }
                    }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
    }

    if (editorVisible) {
        EpDialog(
            title = if (editId != null) "编辑公告" else "发布公告",
            onDismiss = { if (!saving && !uploading) editorVisible = false },
            width = 520.dp,
            footer = {
                EpButton(
                    text = "取消",
                    onClick = { editorVisible = false },
                    kind = EpButtonKind.Default,
                    enabled = !saving && !uploading,
                    dialog = true,
                )
                EpButton(
                    text = "保存",
                    onClick = { submit() },
                    kind = EpButtonKind.Primary,
                    enabled = !saving && !uploading,
                    loading = saving,
                    dialog = true,
                )
            },
        ) {
            EpField("标题") {
                EpInput(
                    value = title,
                    onValueChange = { title = it },
                    placeholder = "如：周末家庭聚餐通知",
                    maxLength = 100,
                    clearable = true,
                )
            }
            EpField("横幅图片") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Box(modifier = Modifier.epClickable(enabled = !uploading) {
                        imagePicker.launch("image/*")
                    }) {
                        val preview = AppConfig.fileUrl(imageUrl)
                        if (preview != null) {
                            AsyncImage(
                                model = preview,
                                contentDescription = "横幅图片",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(width = 200.dp, height = 88.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .border(1.dp, palette.border, RoundedCornerShape(8.dp)),
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(width = 200.dp, height = 88.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .border(1.dp, palette.border, RoundedCornerShape(8.dp)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = if (uploading) "上传中…" else "上传图片",
                                    color = palette.text2,
                                    fontSize = 13.sp,
                                )
                            }
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "建议使用宽幅图片，展示更完整",
                            color = palette.text2,
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                        )
                        if (imageUrl.isNotEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            EpButton(
                                text = "删除",
                                onClick = { imageUrl = "" },
                                kind = EpButtonKind.DangerText,
                                small = true,
                                enabled = !uploading,
                            )
                        }
                    }
                }
            }
            EpField("跳转链接") {
                EpInput(
                    value = linkUrl,
                    onValueChange = { linkUrl = it },
                    placeholder = "https://...（可留空）",
                    maxLength = 500,
                    clearable = true,
                )
            }
            EpField("生效开始") {
                BookDateField(
                    value = startDate,
                    onChange = { startDate = it },
                    placeholder = "留空表示长期有效",
                    optional = true,
                    maxIso = endDate.takeIf { it.isNotBlank() },
                )
            }
            EpField("生效结束") {
                BookDateField(
                    value = endDate,
                    onChange = { endDate = it },
                    placeholder = "留空表示长期有效",
                    optional = true,
                    minIso = startDate.takeIf { it.isNotBlank() },
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    EpField("排序") {
                        EpNumberInput(
                            value = sortOrder,
                            onValueChange = { raw ->
                                val next = raw.toIntOrNull()
                                sortOrder = when {
                                    raw.isBlank() -> "0"
                                    next == null -> sortOrder
                                    else -> next.coerceIn(0, 9999).toString()
                                }
                            },
                            min = 0,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                Box(modifier = Modifier.weight(1f)) {
                    EpField("启用") {
                        Box(modifier = Modifier.height(38.dp), contentAlignment = Alignment.CenterStart) {
                            IhomySwitch(checked = enabled, onCheckedChange = { enabled = it })
                        }
                    }
                }
            }
        }
    }

    val target = deleteTarget
    if (target != null) {
        EpConfirmDialog(
            title = "提示",
            message = "确认删除「${target.title}」？",
            onDismiss = { if (!deleting) deleteTarget = null },
            onConfirm = { confirmDelete() },
            busy = deleting,
        )
    }
}

@Composable
private fun AnnouncementCard(
    item: AnnouncementItem,
    owner: Boolean,
    statusText: String,
    statusColor: Color,
    onOpenLink: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val palette = LocalPalette.current
    val off = item.enabled == 0
    val image = AppConfig.fileUrl(item.imageUrl)
    EpCard(
        modifier = Modifier.alpha(if (off) 0.55f else 1f),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 7f)
                .background(Color(0x0F1F3A5F))
                .epClickable(enabled = !item.linkUrl.isNullOrBlank()) { onOpenLink() },
        ) {
            if (image != null) {
                AsyncImage(
                    model = image,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(
                    modifier = Modifier.fillMaxSize().padding(16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = item.title,
                        color = palette.primary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            if (owner && statusText.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(statusColor)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = statusText,
                        color = Color.White,
                        fontSize = 11.sp,
                    )
                }
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.card)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = item.title,
                    color = palette.text,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (!item.linkUrl.isNullOrBlank()) {
                    Text(
                        text = "↗",
                        color = palette.accent,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            if (!item.linkUrl.isNullOrBlank()) {
                Text(
                    text = item.linkUrl.orEmpty(),
                    color = palette.text2,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
        if (owner) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                EpIconAction(EpGlyph.Edit, "编辑", onEdit)
                EpIconAction(EpGlyph.Delete, "删除", onDelete)
            }
        }
    }
}
