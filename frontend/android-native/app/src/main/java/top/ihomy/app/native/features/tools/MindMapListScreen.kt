package top.ihomy.app.nativeclient.features.tools

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.EmptyState
import top.ihomy.app.nativeclient.core.design.EpAdaptiveGrid
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpCard
import top.ihomy.app.nativeclient.core.design.EpConfirmDialog
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.EpGlyph
import top.ihomy.app.nativeclient.core.design.EpGlyphIcon
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.EpScaffold
import top.ihomy.app.nativeclient.core.design.EpTabletToolbarActions
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.SectionLabel
import top.ihomy.app.nativeclient.core.design.ToolbarLeft
import top.ihomy.app.nativeclient.core.design.ToolbarRight
import top.ihomy.app.nativeclient.core.design.WebToolbar
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.net.ApiError

/**
 * 脑图列表页（移植 frontend/src/views/tools/MindMap.vue）。
 * 路由 /tools/mindmap；点击卡片进入编辑器（/tools/mindmap/:id）。
 */
@Composable
fun MindMapListScreen(
    onBack: () -> Unit,
    onOpenEditor: (Long) -> Unit,
    onOpenWeb: ((String, String) -> Unit)? = null,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val loggedIn = env.session.isLoggedIn

    var loading by remember { mutableStateOf(false) }
    var list by remember { mutableStateOf<List<MmListItem>>(emptyList()) }
    var refreshKey by remember { mutableIntStateOf(0) }

    LaunchedEffect(loggedIn, refreshKey) {
        if (!loggedIn) {
            list = emptyList()
            loading = false
            return@LaunchedEffect
        }
        loading = true
        try {
            list = env.api.get<List<MmListItem>>("/mindmap/list")
        } catch (e: ApiError) {
            if (!e.isUnauthorized) showToolToast(context, e.userMessage)
        } finally {
            loading = false
        }
    }

    // ---------- 新建脑图 ----------
    var createVisible by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    var tplKey by remember { mutableStateOf("blank") }
    var newTitle by remember { mutableStateOf("") }

    fun openCreateDialog() {
        if (!loggedIn) return
        tplKey = "blank"
        newTitle = ""
        createVisible = true
    }

    fun confirmCreate() {
        if (creating) return
        val title = newTitle.trim()
        if (title.isEmpty()) {
            showToolToast(context, "请输入脑图标题")
            return
        }
        val tpl = MmTemplates.build(tplKey)
        val root = tpl.tree?.invoke()?.let { MmModel.cloneNode(it) } ?: MmModel.defaultRoot(title)
        val data = MmModel.encodeData(root, tpl.layout, "default", JsonObject(emptyMap()))
        scope.launch {
            creating = true
            try {
                val created = env.api.post<MmDetail, MmPayload>(
                    "/mindmap",
                    MmPayload(title = title, data = data),
                )
                createVisible = false
                showToolToast(context, "创建成功")
                onOpenEditor(created.id)
            } catch (e: ApiError) {
                showToolToast(context, e.userMessage)
            } finally {
                creating = false
            }
        }
    }

    // ---------- 删除确认 ----------
    var deleteTarget by remember { mutableStateOf<MmListItem?>(null) }
    var deleting by remember { mutableStateOf(false) }

    fun confirmDelete() {
        val target = deleteTarget ?: return
        if (deleting) return
        scope.launch {
            deleting = true
            try {
                env.api.delete<Unit>("/mindmap/${target.id}")
                deleteTarget = null
                showToolToast(context, "已删除")
                refreshKey++
            } catch (e: ApiError) {
                showToolToast(context, e.userMessage)
            } finally {
                deleting = false
            }
        }
    }

    // ---------- 回收站 ----------
    var trashVisible by remember { mutableStateOf(false) }
    var trashLoading by remember { mutableStateOf(false) }
    var trashList by remember { mutableStateOf<List<MmTrashItem>>(emptyList()) }
    var trashBusyId by remember { mutableStateOf<Long?>(null) }
    var purgeTarget by remember { mutableStateOf<MmTrashItem?>(null) }
    var purging by remember { mutableStateOf(false) }

    fun loadTrash() {
        scope.launch {
            trashLoading = true
            try {
                trashList = env.api.get<List<MmTrashItem>>("/mindmap/trash")
            } catch (e: ApiError) {
                if (!e.isUnauthorized) showToolToast(context, e.userMessage)
            } finally {
                trashLoading = false
            }
        }
    }

    fun openTrash() {
        if (!loggedIn) return
        trashVisible = true
        loadTrash()
    }

    fun restoreMap(m: MmTrashItem) {
        if (trashBusyId != null) return
        scope.launch {
            trashBusyId = m.id
            try {
                env.api.put<Unit>("/mindmap/${m.id}/restore")
                showToolToast(context, "已恢复")
                trashList = env.api.get<List<MmTrashItem>>("/mindmap/trash")
                refreshKey++
            } catch (e: ApiError) {
                showToolToast(context, e.userMessage)
            } finally {
                trashBusyId = null
            }
        }
    }

    fun confirmPurge() {
        val target = purgeTarget ?: return
        if (purging) return
        scope.launch {
            purging = true
            try {
                env.api.delete<Unit>("/mindmap/${target.id}/purge")
                purgeTarget = null
                showToolToast(context, "已彻底删除")
                trashList = env.api.get<List<MmTrashItem>>("/mindmap/trash")
            } catch (e: ApiError) {
                showToolToast(context, e.userMessage)
            } finally {
                purging = false
            }
        }
    }

    EpScaffold(
        title = "脑图设计",
        subtitle = "与家人共同创作思维导图",
        onBack = onBack,
        onOpenWeb = onOpenWeb,
        webPath = "/tools/mindmap",
    ) {
        WebToolbar {
            ToolbarLeft {
                SectionLabel("脑图设计")
            }
            ToolbarRight {
                if (loggedIn) {
                    EpButton(text = "回收站", onClick = { openTrash() })
                    EpButton(text = "新建脑图", onClick = { openCreateDialog() }, kind = EpButtonKind.Primary)
                }
                EpTabletToolbarActions(
                    title = "脑图设计",
                    webPath = "/tools/mindmap",
                    onOpenWeb = onOpenWeb,
                    onRefresh = { refreshKey++ },
                )
            }
        }

        if (loading) {
            LoadingState()
        } else if (list.isEmpty()) {
            EmptyState(if (loggedIn) "还没有脑图，点上方按钮创建第一个吧" else "登录后即可创建与查看脑图")
        } else {
            EpAdaptiveGrid(
                items = list,
                minCellWidth = 250.dp,
                spacing = 16.dp,
            ) { item ->
                MmCard(
                    item = item,
                    onOpen = { onOpenEditor(item.id) },
                    onDelete = { deleteTarget = item },
                )
            }
        }
    }

    if (createVisible) {
        MmCreateDialog(
            tplKey = tplKey,
            onTplKeyChange = { tplKey = it },
            newTitle = newTitle,
            onTitleChange = { newTitle = it },
            creating = creating,
            onDismiss = { if (!creating) createVisible = false },
            onConfirm = { confirmCreate() },
        )
    }

    deleteTarget?.let { target ->
        EpConfirmDialog(
            title = "提示",
            message = "确定删除脑图「${target.title}」吗？",
            onDismiss = { if (!deleting) deleteTarget = null },
            onConfirm = { confirmDelete() },
            busy = deleting,
        )
    }

    if (trashVisible) {
        MmTrashDialog(
            items = trashList,
            loading = trashLoading,
            busyId = trashBusyId,
            onDismiss = { if (trashBusyId == null) trashVisible = false },
            onRestore = { restoreMap(it) },
            onPurge = { purgeTarget = it },
        )
    }

    purgeTarget?.let { target ->
        EpConfirmDialog(
            title = "提示",
            message = "彻底删除后不可恢复，确定删除「${target.title}」吗？",
            onDismiss = { if (!purging) purgeTarget = null },
            onConfirm = { confirmPurge() },
            busy = purging,
        )
    }
}

@Composable
private fun MmCard(
    item: MmListItem,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(if (palette.isWarm) 16.dp else 10.dp)
    Box(modifier = Modifier.fillMaxWidth()) {
        EpCard(
            modifier = Modifier.fillMaxWidth().epClickable(onClick = onOpen),
            padding = PaddingValues(18.dp),
        ) {
            if (!item.thumbUrl.isNullOrBlank()) {
                MmThumb(thumbUrl = item.thumbUrl, modifier = Modifier.fillMaxWidth())
                Spacer(modifier = Modifier.height(10.dp))
            }
            Text(
                text = item.title.ifBlank { "未命名脑图" },
                color = palette.text,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().padding(end = 30.dp),
            )
            Spacer(modifier = Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "创建人：${item.creatorName ?: "-"}",
                    color = palette.text2,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "更新于：${mmFormatListTime(item.updatedAt)}",
                    color = palette.text2,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 8.dp, end = 8.dp)
                .size(32.dp)
                .clip(CircleShape)
                .epClickable(onClick = onDelete),
            contentAlignment = Alignment.Center,
        ) {
            EpGlyphIcon(EpGlyph.Delete, palette.text2, size = 17.dp)
        }
    }
}

/** 缩略图：后端可能保存 data URL（PNG base64）或普通相对路径。 */
@Composable
private fun MmThumb(thumbUrl: String?, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    val raw = thumbUrl?.trim().orEmpty()
    if (raw.isEmpty()) return
    val boxModifier = modifier
        .clip(RoundedCornerShape(8.dp))
        .background(palette.card2)
    if (raw.startsWith("data:image", ignoreCase = true)) {
        var bitmap by remember(raw) { mutableStateOf<Bitmap?>(null) }
        LaunchedEffect(raw) {
            bitmap = withContext(Dispatchers.Default) {
                runCatching {
                    val comma = raw.indexOf(',')
                    if (comma < 0) return@runCatching null
                    val bytes = Base64.decode(raw.substring(comma + 1), Base64.DEFAULT)
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                }.getOrNull()
            }
        }
        val bmp = bitmap
        if (bmp != null) {
            BoxWithConstraints(modifier = boxModifier) {
                val ratio = if (bmp.height > 0) bmp.width.toFloat() / bmp.height.toFloat() else 16f / 9f
                val h = (maxWidth / ratio.coerceAtLeast(0.05f)).coerceAtMost(150.dp).coerceAtLeast(24.dp)
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth().height(h),
                )
            }
        } else {
            Spacer(modifier = boxModifier.height(90.dp))
        }
    } else {
        AsyncImage(
            model = AppConfig.fileUrl(raw),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = boxModifier.fillMaxWidth().height(130.dp),
        )
    }
}

@Composable
private fun MmCreateDialog(
    tplKey: String,
    onTplKeyChange: (String) -> Unit,
    newTitle: String,
    onTitleChange: (String) -> Unit,
    creating: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val palette = LocalPalette.current
    EpDialog(
        title = "新建脑图",
        onDismiss = { if (!creating) onDismiss() },
        width = 560.dp,
        footer = {
            EpButton(text = "取消", onClick = onDismiss, dialog = true, enabled = !creating)
            EpButton(
                text = "确定",
                onClick = onConfirm,
                kind = EpButtonKind.Primary,
                dialog = true,
                loading = creating,
            )
        },
    ) {
        Text(
            text = "选择模板",
            color = palette.text2,
            fontSize = 13.sp,
            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
        )
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val columns = if (maxWidth < 420.dp) 2 else 3
            val templates = MmTemplates.all
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                templates.chunked(columns).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        rowItems.forEach { tpl ->
                            val active = tplKey == tpl.key
                            val shape = RoundedCornerShape(10.dp)
                            val borderColor = if (active) palette.primary else palette.border
                            val bg = if (active) palette.brand.copy(alpha = 0.08f) else Color.Transparent
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(shape)
                                    .background(bg, shape)
                                    .border(1.dp, borderColor, shape)
                                    .epClickable { onTplKeyChange(tpl.key) }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    MmTplIcon(tpl.key, if (active) palette.primary else palette.text2)
                                    Text(
                                        text = tpl.label,
                                        color = if (active) palette.primary else palette.text,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = tpl.desc,
                                    color = palette.text2,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        repeat(columns - rowItems.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(14.dp))
        EpInput(
            value = newTitle,
            onValueChange = onTitleChange,
            modifier = Modifier.fillMaxWidth(),
            placeholder = "请输入脑图标题",
            maxLength = 100,
        )
    }
}

@Composable
private fun MmTrashDialog(
    items: List<MmTrashItem>,
    loading: Boolean,
    busyId: Long?,
    onDismiss: () -> Unit,
    onRestore: (MmTrashItem) -> Unit,
    onPurge: (MmTrashItem) -> Unit,
) {
    val palette = LocalPalette.current
    EpDialog(
        title = "回收站",
        onDismiss = onDismiss,
        width = 520.dp,
    ) {
        if (loading) {
            LoadingState()
        } else if (items.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxWidth().padding(vertical = 22.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(text = "回收站是空的", color = palette.text3, fontSize = 13.sp)
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items.forEach { m ->
                    val shape = RoundedCornerShape(10.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .border(1.dp, palette.border, shape)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = m.title.ifBlank { "未命名脑图" },
                                color = palette.text,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "创建人：${m.creatorName ?: "-"} · 更新于：${mmFormatListTime(m.updatedAt)}",
                                color = palette.text2,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            EpButton(
                                text = "恢复",
                                onClick = { onRestore(m) },
                                kind = EpButtonKind.Primary,
                                small = true,
                                plain = true,
                                enabled = busyId == null,
                                loading = busyId == m.id,
                            )
                            EpButton(
                                text = "彻底删除",
                                onClick = { onPurge(m) },
                                kind = EpButtonKind.DangerText,
                                small = true,
                                enabled = busyId == null,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 模板小图标：用 Canvas 矢量替代 Web 端的 emoji 字符（保持同一视觉语义）。 */
@Composable
private fun MmTplIcon(key: String, tint: Color, size: Dp = 15.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val s = this.size.minDimension / 24f
        scale(s, s, pivot = Offset.Zero) {
            when (key) {
                "blank" -> drawBlank(tint)
                "project" -> drawClipboard(tint)
                "weekly" -> drawCalendar(tint)
                "reading" -> drawBook(tint)
                "meeting" -> drawMeeting(tint)
                "problem" -> drawFishbone(tint)
                else -> drawTrip(tint)
            }
        }
    }
}

private fun DrawScope.mmStroke(width: Float = 1.8f): Stroke =
    Stroke(width = width, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)

private fun DrawScope.drawBlank(tint: Color) {
    val p = Path().apply {
        moveTo(5f, 2.5f); lineTo(14f, 2.5f); lineTo(19f, 7.5f); lineTo(19f, 21.5f); lineTo(5f, 21.5f); close()
    }
    drawPath(p, tint, style = mmStroke())
    drawLine(tint, Offset(14f, 2.5f), Offset(14f, 7.5f), 1.8f)
    drawLine(tint, Offset(14f, 7.5f), Offset(19f, 7.5f), 1.8f)
    drawLine(tint, Offset(8f, 12f), Offset(16f, 12f), 1.8f)
    drawLine(tint, Offset(8f, 16f), Offset(14f, 16f), 1.8f)
}

private fun DrawScope.drawClipboard(tint: Color) {
    drawRoundRect(tint, Offset(4.5f, 4.5f), Size(15f, 17f), CornerRadius(2f, 2f), style = mmStroke())
    drawRoundRect(tint, Offset(8.5f, 2f), Size(7f, 4.5f), CornerRadius(1.5f, 1.5f), style = mmStroke())
    drawLine(tint, Offset(8f, 11f), Offset(16f, 11f), 1.8f)
    drawLine(tint, Offset(8f, 15f), Offset(14f, 15f), 1.8f)
}

private fun DrawScope.drawCalendar(tint: Color) {
    drawRoundRect(tint, Offset(3.5f, 5f), Size(17f, 15.5f), CornerRadius(2f, 2f), style = mmStroke())
    drawLine(tint, Offset(3.5f, 9.5f), Offset(20.5f, 9.5f), 1.8f)
    drawLine(tint, Offset(8f, 2.5f), Offset(8f, 6.5f), 1.8f)
    drawLine(tint, Offset(16f, 2.5f), Offset(16f, 6.5f), 1.8f)
    drawCircle(tint, 1.2f, Offset(8f, 13.5f))
    drawCircle(tint, 1.2f, Offset(12f, 13.5f))
    drawCircle(tint, 1.2f, Offset(16f, 13.5f))
    drawCircle(tint, 1.2f, Offset(8f, 17f))
    drawCircle(tint, 1.2f, Offset(12f, 17f))
}

private fun DrawScope.drawBook(tint: Color) {
    val left = Path().apply {
        moveTo(12f, 5.5f); cubicTo(9f, 3.5f, 5.5f, 3.5f, 3f, 4.5f); lineTo(3f, 19.5f)
        cubicTo(5.5f, 18.5f, 9f, 18.5f, 12f, 20.5f); close()
    }
    val right = Path().apply {
        moveTo(12f, 5.5f); cubicTo(15f, 3.5f, 18.5f, 3.5f, 21f, 4.5f); lineTo(21f, 19.5f)
        cubicTo(18.5f, 18.5f, 15f, 18.5f, 12f, 20.5f); close()
    }
    drawPath(left, tint, style = mmStroke())
    drawPath(right, tint, style = mmStroke())
    drawLine(tint, Offset(12f, 6f), Offset(12f, 20f), 1.8f)
}

private fun DrawScope.drawMeeting(tint: Color) {
    drawRoundRect(tint, Offset(3.5f, 4f), Size(17f, 16f), CornerRadius(2f, 2f), style = mmStroke())
    drawLine(tint, Offset(7.5f, 9f), Offset(16.5f, 9f), 1.8f)
    drawLine(tint, Offset(7.5f, 13f), Offset(13f, 13f), 1.8f)
    drawLine(tint, Offset(14.5f, 17.5f), Offset(20f, 12f), 1.8f)
    drawLine(tint, Offset(20f, 12f), Offset(21.5f, 13.5f), 1.8f)
    drawLine(tint, Offset(21.5f, 13.5f), Offset(16f, 19f), 1.8f)
}

private fun DrawScope.drawFishbone(tint: Color) {
    drawLine(tint, Offset(3f, 12f), Offset(21f, 12f), 2f)
    drawLine(tint, Offset(18f, 8.5f), Offset(21f, 12f), 2f)
    drawLine(tint, Offset(18f, 15.5f), Offset(21f, 12f), 2f)
    drawLine(tint, Offset(8f, 7f), Offset(10.5f, 12f), 1.8f)
    drawLine(tint, Offset(8f, 17f), Offset(10.5f, 12f), 1.8f)
    drawLine(tint, Offset(14f, 7f), Offset(16.5f, 12f), 1.8f)
    drawLine(tint, Offset(14f, 17f), Offset(16.5f, 12f), 1.8f)
}

private fun DrawScope.drawTrip(tint: Color) {
    drawRoundRect(tint, Offset(3f, 7.5f), Size(18f, 13f), CornerRadius(2.5f, 2.5f), style = mmStroke())
    drawRoundRect(tint, Offset(8.5f, 4f), Size(7f, 3.5f), CornerRadius(1.2f, 1.2f), style = mmStroke())
    drawLine(tint, Offset(8f, 7.5f), Offset(8f, 20.5f), 1.8f)
    drawLine(tint, Offset(16f, 7.5f), Offset(16f, 20.5f), 1.8f)
}
