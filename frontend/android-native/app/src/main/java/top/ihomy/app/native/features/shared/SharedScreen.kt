package top.ihomy.app.nativeclient.features.shared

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.EpAdaptiveGrid
import top.ihomy.app.nativeclient.core.design.EpCard
import top.ihomy.app.nativeclient.core.design.EpScaffold
import top.ihomy.app.nativeclient.core.design.EpTabletToolbarActions
import top.ihomy.app.nativeclient.core.design.EmptyState
import top.ihomy.app.nativeclient.core.design.ErrorState
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.models.ShareReceivedItem
import top.ihomy.app.nativeclient.core.models.ShareReceivedPage
import top.ihomy.app.nativeclient.core.models.ShareSummaryItem
import top.ihomy.app.nativeclient.core.net.ApiError
import top.ihomy.app.nativeclient.features.home.formatRelativeTime

/**
 * 分享给我的:亲友圈接收侧聚合入口,1:1 移植 Web `views/shared/Shared.vue`。
 * 只读浏览别人家分享给你家的内容,按类型分页;编辑与撤回都在内容所属家庭。
 */
private val SHARED_TYPE_LABELS = mapOf(
    "photo" to "照片",
    "album" to "相册",
    "blog" to "博客",
    "diary" to "日记",
    "video" to "视频",
    "wish" to "愿望",
    "book" to "图书",
    "anniversary" to "纪念日",
    "reminder" to "提醒",
    "game" to "游戏",
    "item" to "物品",
)

private fun sharedTypeLabel(type: String?): String = SHARED_TYPE_LABELS[type] ?: "内容"

private fun sharedSourceName(item: ShareReceivedItem): String {
    val from = item.sharedFrom
    return from?.alias?.takeIf { it.isNotBlank() }
        ?: from?.familyName?.takeIf { it.isNotBlank() }
        ?: "亲友家庭"
}

/** 点开到原模块查看:沿用各模块现有权限(接收方只读),与 Web open() 路由一致 */
internal fun sharedTargetPath(item: ShareReceivedItem): String? = when (item.type) {
    "blog" -> "/blog/${item.contentId}"
    "diary" -> "/diary"
    "photo", "album" -> "/album"
    "video" -> "/cinema"
    "wish" -> "/wish"
    "book" -> "/library?book=${item.contentId}"
    "anniversary" -> "/plan?kind=ANNIVERSARY&id=${item.contentId}"
    "reminder" -> "/plan?kind=REMINDER&id=${item.contentId}"
    "game" -> "/games"
    "item" -> "/kitchen/ingredients"
    else -> null
}

@Composable
fun SharedScreen(
    onBack: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
) {
    val session = LocalEnvironment.current.session
    val state by session.state.collectAsState()
    val user = session.currentUserSnapshot()
    key(state::class, user?.id, user?.familyId, user?.role) {
        SharedContent(onBack, onOpenWeb)
    }
}

@Composable
private fun SharedContent(onBack: () -> Unit, onOpenWeb: (String, String) -> Unit) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var summary by remember { mutableStateOf<List<ShareSummaryItem>>(emptyList()) }
    var items by remember { mutableStateOf<List<ShareReceivedItem>>(emptyList()) }
    var activeType by remember { mutableStateOf("") }
    var page by remember { mutableIntStateOf(1) }
    val size = 20
    var total by remember { mutableStateOf(0L) }
    var reloadKey by remember { mutableIntStateOf(0) }

    // 刷新先核对可见分类。快速切换分类或页码时取消旧请求，避免旁边页的数据覆盖当前页。
    var loadedSummary by remember { mutableIntStateOf(-1) }
    LaunchedEffect(reloadKey) {
        loading = true
        error = null
        items = emptyList()
        total = 0L
        try {
            summary = env.api.get<List<ShareSummaryItem>>("/share/received/summary")
            if (summary.none { it.type == activeType }) {
                activeType = summary.firstOrNull()?.type ?: ""
                page = 1
            }
            loadedSummary = reloadKey
            if (activeType.isBlank()) loading = false
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            summary = emptyList()
            error = (e as? ApiError)?.userMessage ?: "分享分类加载失败"
            loading = false
        }
    }

    LaunchedEffect(reloadKey, loadedSummary, activeType, page) {
        if (loadedSummary != reloadKey || activeType.isBlank()) return@LaunchedEffect
        loading = true
        error = null
        items = emptyList()
        val type = activeType
        val requestedPage = page
        val query = mapOf("type" to type, "page" to requestedPage.toString(), "size" to size.toString())
        try {
            val data = env.api.get<ShareReceivedPage>("/share/received", query)
            if (activeType != type || page != requestedPage) return@LaunchedEffect
            total = data.total
            val last = ((total + size - 1) / size).toInt().coerceAtLeast(1)
            if (requestedPage > last) page = last else items = data.items
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = (e as? ApiError)?.userMessage ?: "分享内容加载失败"
        } finally {
            loading = false
        }
    }

    EpScaffold(
        title = "分享给我的",
        onBack = onBack,
        onRefresh = { reloadKey++ },
    ) {
        EpCard(
            modifier = Modifier.fillMaxWidth(),
            padding = PaddingValues(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "亲友圈里别的家庭分享给你家的内容。这里只读浏览，编辑与撤回都在内容所属家庭。",
                    color = palette.text2,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    modifier = Modifier.weight(1f),
                )
                EpTabletToolbarActions(
                    title = "分享给我的",
                    webPath = null,
                    onOpenWeb = null,
                    onRefresh = { reloadKey++ },
                )
            }

            if (summary.isNotEmpty()) {
                SharedChips(
                    summary = summary,
                    activeType = activeType,
                    onSelect = {
                        if (it.isNotBlank() && it != activeType) {
                            activeType = it
                            page = 1
                            items = emptyList()
                            total = 0L
                        }
                    },
                )
            }

            Box(
                modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp),
                contentAlignment = Alignment.TopCenter,
            ) {
                when {
                    error != null -> ErrorState(message = error.orEmpty(), onRetry = { reloadKey++ })
                    items.isNotEmpty() -> EpAdaptiveGrid(
                        items = items,
                        minCellWidth = if (device.isPhone) 140.dp else 180.dp,
                        spacing = 12.dp,
                    ) { item ->
                        SharedCard(
                            item = item,
                            isPhone = device.isPhone,
                            onClick = {
                                val target = sharedTargetPath(item)
                                if (target != null) {
                                    onOpenWeb(target, item.title?.takeIf { it.isNotBlank() } ?: sharedTypeLabel(item.type))
                                }
                            },
                        )
                    }
                    loading -> Box(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp),
                        contentAlignment = Alignment.Center,
                    ) { LoadingState() }
                    else -> EmptyState(
                        text = "还没有人分享内容给你家",
                        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                    )
                }
            }

            val totalPages = ((total + size - 1) / size).toInt()
            if (total > size && totalPages > 1) {
                SharedPager(
                    page = page,
                    totalPages = totalPages,
                    onChange = { page = it },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SharedChips(
    summary: List<ShareSummaryItem>,
    activeType: String,
    onSelect: (String) -> Unit,
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        summary.forEach { item ->
            SharedChip(
                label = sharedTypeLabel(item.type),
                count = item.count,
                active = item.type == activeType,
                onClick = { onSelect(item.type) },
            )
        }
    }
}

@Composable
private fun SharedChip(
    label: String,
    count: Long,
    active: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(999.dp)
    val fg = if (active) palette.card else palette.text
    Row(
        modifier = Modifier
            .clip(shape)
            .background(if (active) palette.primary else palette.card)
            .border(1.dp, if (active) palette.primary else palette.border, shape)
            .epClickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(text = label, color = fg, fontSize = 13.sp, maxLines = 1)
        Text(text = count.toString(), color = fg.copy(alpha = 0.7f), fontSize = 12.sp, maxLines = 1)
    }
}

@Composable
private fun SharedCard(
    item: ShareReceivedItem,
    isPhone: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(if (palette.isWarm) 16.dp else 10.dp)
    val cover = item.coverUrl
    var coverFailed by remember(cover) { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.card)
            .border(1.dp, palette.border, shape)
            .epClickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (isPhone) 96.dp else 118.dp)
                .background(palette.card2),
            contentAlignment = Alignment.Center,
        ) {
            if (!cover.isNullOrBlank() && !coverFailed) {
                AsyncImage(
                    model = AppConfig.fileUrl(cover),
                    contentDescription = item.title.orEmpty(),
                    contentScale = ContentScale.Crop,
                    onError = { coverFailed = true },
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text(
                    text = sharedTypeLabel(item.type),
                    color = palette.text2,
                    fontSize = 13.sp,
                )
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 12.dp),
        ) {
            Text(
                text = item.title?.takeIf { it.isNotBlank() } ?: "未命名内容",
                color = palette.text,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val summary = item.summary
            if (!summary.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = summary,
                    color = palette.text2,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "来自 ${sharedSourceName(item)}",
                    color = palette.text2,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = formatRelativeTime(item.sharedAt ?: item.createdAt),
                    color = palette.text2,
                    fontSize = 11.sp,
                    maxLines = 1,
                )
            }
        }
    }
}

/** el-pagination small:上一页 / 页码 / 下一页,中间折叠为省略号 */
@Composable
private fun SharedPager(
    page: Int,
    totalPages: Int,
    onChange: (Int) -> Unit,
) {
    val palette = LocalPalette.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PagerButton(text = "‹", enabled = page > 1, active = false) { onChange((page - 1).coerceAtLeast(1)) }
        pagerItems(page, totalPages).forEach { number ->
            if (number == null) {
                Box(
                    modifier = Modifier.width(28.dp).height(28.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("…", color = palette.text3, fontSize = 12.sp)
                }
            } else {
                PagerButton(text = number.toString(), enabled = true, active = number == page) {
                    if (number != page) onChange(number)
                }
            }
        }
        PagerButton(text = "›", enabled = page < totalPages, active = false) {
            onChange((page + 1).coerceAtMost(totalPages))
        }
    }
}

internal fun pagerItems(current: Int, total: Int): List<Int?> = when {
    total <= 7 -> (1..total).toList()
    current <= 4 -> listOf(1, 2, 3, 4, 5, null, total)
    current >= total - 3 -> listOf(1, null, total - 4, total - 3, total - 2, total - 1, total)
    else -> listOf(1, null, current - 1, current, current + 1, null, total)
}

@Composable
private fun PagerButton(
    text: String,
    enabled: Boolean,
    active: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = Modifier
            .padding(horizontal = 2.dp)
            .size(28.dp)
            .clip(shape)
            .background(if (active) palette.primary else palette.card)
            .border(1.dp, if (active) palette.primary else palette.border, shape)
            .epClickable(enabled = enabled && !active, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = when {
                active -> palette.card
                enabled -> palette.text
                else -> palette.text3.copy(alpha = 0.5f)
            },
            fontSize = 12.sp,
            maxLines = 1,
        )
    }
}
