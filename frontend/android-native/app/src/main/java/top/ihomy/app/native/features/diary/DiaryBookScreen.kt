package top.ihomy.app.nativeclient.features.diary

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpConfirmDialog
import top.ihomy.app.nativeclient.core.design.EpScaffold
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.models.DiaryItem
import top.ihomy.app.nativeclient.features.chat.ChatPickItem
import top.ihomy.app.nativeclient.features.chat.shareChatObject
import top.ihomy.app.nativeclient.core.models.DiaryPage
import top.ihomy.app.nativeclient.core.net.ApiError
import top.ihomy.app.nativeclient.core.util.shareText

private data class BookEntry(
    val item: DiaryItem,
    val writingPages: Int,
    val firstPage: Int = 0,
    val photos: List<String> = DiaryPhotos.decode(item.images),
) {
    val pages = writingPages + DiaryPhotos.pageCount(photos)
}

private data class SheetPage(
    val entry: DiaryItem?,
    val index: Int,
    val first: Boolean,
    val photos: List<String>,
)

private fun clipText(text: String, max: Int): String {
    val clean = text.replace(Regex("\\s+"), " ").trim()
    return if (clean.length <= max) clean else clean.take(max) + "..."
}

/** 日记本翻书视图:1:1 移植 DiaryBook.vue(桌面双页信纸 / 移动单页,翻页 + 目录跳转 + 编辑/删除/分享)。 */
@Composable
fun DiaryBookScreen(
    authorId: Long,
    entryId: Long?,
    onBack: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
    onEdit: (Long, Long) -> Unit,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val loggedIn = env.session.isLoggedIn
    val isOwner = env.session.isOwner
    val userId = env.session.currentUserSnapshot()?.id

    var entries by remember { mutableStateOf<List<BookEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    // 始终保存实际页序号，窗口宽度改变时不重复除以二。
    var pos by remember { mutableIntStateOf(0) }
    var tocOpen by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<Pair<DiaryItem, Int>?>(null) }
    var refreshKey by remember { mutableIntStateOf(0) }

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    val fontScale = LocalDensity.current.fontScale
    LaunchedEffect(authorId, entryId, refreshKey, fontScale) {
        loading = true
        try {
            val data = env.api.get<DiaryPage>("/diary/list", mapOf("current" to "1", "size" to "200"))
            val records = data.records.filter { (it.authorId ?: 0L) == authorId }.toMutableList()
            if (entryId != null && records.none { it.id == entryId }) {
                val selected = env.api.get<DiaryItem>("/diary/$entryId")
                if ((selected.authorId ?: 0L) == authorId) records.add(selected)
            }
            val built = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                var first = 0
                records.map { item ->
                    val count = diaryEntryPages(item, fontScale)
                    BookEntry(item, count, first).also { first += it.pages }
                }
            }
            entries = built
            val totalPages = built.sumOf { it.pages }
            pos = 0
            if (entryId != null) {
                val target = built.firstOrNull { it.item.id == entryId }
                if (target != null) {
                    pos = target.firstPage
                }
            }
            if (totalPages == 0) pos = 0
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            entries = emptyList()
            toast((e as? ApiError)?.userMessage ?: "加载失败")
        } finally {
            loading = false
        }
    }

    val pages = remember(entries) {
        val arr = mutableListOf<SheetPage>()
        entries.forEach { be ->
            for (p in 0 until be.writingPages) arr.add(SheetPage(be.item, p, p == 0, emptyList()))
            be.photos.chunked(4).forEachIndexed { index, photos ->
                arr.add(SheetPage(be.item, be.writingPages + index, false, photos))
            }
        }
        arr
    }

    EpScaffold(
        title = "日记本",
        onBack = onBack,
        onOpenWeb = onOpenWeb,
        webPath = "/diary/book/$authorId" + (entryId?.let { "?entry=$it" } ?: ""),
        onRefresh = { refreshKey++ },
    ) {
        when {
            loading -> Box(
                modifier = Modifier.fillMaxWidth().padding(vertical = 60.dp),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = palette.brand)
            }
            entries.isEmpty() -> Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(text = "这个日记本还是空的", color = palette.text2, fontSize = 14.sp)
                EpButton(text = "返回", onClick = onBack)
            }
            else -> BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val singlePage = !device.isTablet || maxWidth < (DIARY_DESKTOP_SPREAD_W * 0.8f).dp
                val maxPos = maxOf(0, (if (singlePage) pages.size else (pages.size + 1) / 2) - 1)
                val stride = if (singlePage) 1 else 2
                val safePos = (pos / stride).coerceIn(0, maxPos)
                val spreadW = if (singlePage) DIARY_PAPER_W.dp else DIARY_DESKTOP_SPREAD_W.dp
                val scale = minOf(1f, maxWidth.value / spreadW.value)
                val indicator = when {
                    pages.isEmpty() -> ""
                    singlePage -> "第 ${safePos + 1} 页 / 共 ${pages.size} 页"
                    else -> {
                        val a = safePos * 2 + 1
                        val b = minOf(safePos * 2 + 2, pages.size)
                        if (b > a) "第 $a-$b 页 / 共 ${pages.size} 页" else "第 $a 页 / 共 ${pages.size} 页"
                    }
                }
                fun canEdit(page: SheetPage?): Boolean {
                    val e = page?.entry ?: return false
                    return canEditDiary(e, userId)
                }

                fun canDelete(page: SheetPage?): Boolean {
                    val e = page?.entry ?: return false
                    return canDeleteDiary(e, userId, isOwner)
                }

                fun onAction(action: String, page: SheetPage?) {
                    val e = page?.entry ?: return
                    when (action) {
                        "edit" -> if (canEdit(page)) onEdit(e.id, authorId)
                        "delete" -> if (canDelete(page)) deleteTarget = e to safePos
                        "chat-share" -> if (loggedIn && e.visibility != "PRIVATE" && e.authorId != null) {
                            val ok = shareChatObject(
                                ChatPickItem(
                                    objType = "DIARY", objId = e.id.toString(),
                                    title = clipText(e.content, 40).ifBlank { "日记" },
                                    sub = e.authorName.orEmpty(), cover = "",
                                    url = "/diary/book/$authorId?entry=${e.id}",
                                ),
                            )
                            toast(if (ok) "已放入聊天草稿" else "暂时无法分享")
                        }
                        "share" -> {
                            val url = AppConfig.webUrl("/diary/book/$authorId?entry=${e.id}")
                            val text = listOf(
                                e.createdAt.orEmpty().take(10),
                                e.content,
                                url,
                            ).filter { it.isNotBlank() }.joinToString("\n")
                            shareText(context, text, clipText(e.content, 40).ifBlank { "日记本" })
                        }
                    }
                }

                Column(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    val density = LocalDensity.current
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        CompositionLocalProvider(
                            LocalDensity provides Density(density.density * scale, density.fontScale),
                        ) {
                            if (singlePage) {
                                val page = pages.getOrNull(safePos)
                                DiarySheet(
                                    entry = page?.entry,
                                    photos = page?.photos.orEmpty(),
                                    pageIndex = page?.index ?: 0,
                                    first = page?.first ?: false,
                                    no = safePos + 1,
                                    side = "single",
                                    canEdit = canEdit(page),
                                    canDelete = canDelete(page),
                                    shareable = true,
                                    loggedIn = loggedIn,
                                    onAction = { onAction(it, page) },
                                )
                            } else {
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    val leftPage = pages.getOrNull(safePos * 2)
                                    val rightPage = pages.getOrNull(safePos * 2 + 1)
                                    DiarySheet(
                                        entry = leftPage?.entry,
                                        photos = leftPage?.photos.orEmpty(),
                                        pageIndex = leftPage?.index ?: 0,
                                        first = leftPage?.first ?: false,
                                        no = safePos * 2 + 1,
                                        side = "left",
                                        canEdit = canEdit(leftPage),
                                        canDelete = canDelete(leftPage),
                                        shareable = true,
                                        loggedIn = loggedIn,
                                        onAction = { onAction(it, leftPage) },
                                    )
                                    DiarySheet(
                                        entry = rightPage?.entry,
                                        photos = rightPage?.photos.orEmpty(),
                                        pageIndex = rightPage?.index ?: 0,
                                        first = rightPage?.first ?: false,
                                        no = safePos * 2 + 2,
                                        side = "right",
                                        canEdit = canEdit(rightPage),
                                        canDelete = canDelete(rightPage),
                                        shareable = true,
                                        loggedIn = loggedIn,
                                        onAction = { onAction(it, rightPage) },
                                    )
                                }
                            }
                        }
                    }

                    // 翻页工具栏
                    val barShape = RoundedCornerShape(14.dp)
                    Row(
                        modifier = Modifier
                            .clip(barShape)
                            .background(palette.card, barShape)
                            .padding(horizontal = if (device.isTablet) 14.dp else 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(if (device.isTablet) 14.dp else 6.dp),
                    ) {
                        EpButton(
                            text = "‹ 上一页",
                            onClick = { if (safePos > 0) pos = (safePos - 1) * stride },
                            small = true,
                            enabled = safePos > 0,
                        )
                        Box {
                            EpButton(
                                text = "目录",
                                onClick = { tocOpen = true },
                                small = true,
                            )
                            DropdownMenu(
                                expanded = tocOpen,
                                onDismissRequest = { tocOpen = false },
                            ) {
                                entries.forEachIndexed { i, be ->
                                    DropdownMenuItem(
                                        text = {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    text = diaryShortDate(be.item.createdAt),
                                                    color = palette.text,
                                                    fontSize = 13.sp,
                                                )
                                                Text(
                                                    text = "${be.pages}P",
                                                    color = palette.text2.copy(alpha = 0.7f),
                                                    fontSize = 11.sp,
                                                    modifier = Modifier.padding(start = 10.dp),
                                                )
                                            }
                                        },
                                        onClick = {
                                            tocOpen = false
                                            pos = be.firstPage
                                        },
                                    )
                                }
                            }
                        }
                        Text(
                            text = indicator,
                            color = palette.text2,
                            fontSize = if (device.isTablet) 13.sp else 12.sp,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                        EpButton(
                            text = "下一页 ›",
                            onClick = { if (safePos < maxPos) pos = (safePos + 1) * stride },
                            small = true,
                            enabled = safePos < maxPos,
                        )
                    }
                }
            }
        }
    }

    val target = deleteTarget
    if (target != null) {
        EpConfirmDialog(
            title = "提示",
            message = "确认删除该日志？",
            onDismiss = { deleteTarget = null },
            onConfirm = {
                val (item, _) = target
                scope.launch {
                    try {
                        env.api.delete<Unit>("/diary/${item.id}")
                        toast("已删除")
                        deleteTarget = null
                        refreshKey++
                    } catch (e: Exception) {
                        toast((e as? ApiError)?.userMessage ?: "删除失败")
                    }
                }
            },
        )
    }
}
