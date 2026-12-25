package top.ihomy.app.nativeclient.features.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.auth.AuthUser
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.Avatar
import top.ihomy.app.nativeclient.core.design.EmptyState
import top.ihomy.app.nativeclient.core.design.ErrorState
import top.ihomy.app.nativeclient.core.design.IhomyCard
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.PageHeader
import top.ihomy.app.nativeclient.core.design.SectionLabel
import top.ihomy.app.nativeclient.core.design.TagChip
import top.ihomy.app.nativeclient.core.models.FeedItem
import top.ihomy.app.nativeclient.core.models.HomeDashboard
import top.ihomy.app.nativeclient.core.models.HomeModule
import top.ihomy.app.nativeclient.core.models.ScheduleItem
import top.ihomy.app.nativeclient.core.net.ApiError
import top.ihomy.app.nativeclient.features.main.ModuleDestination
import top.ihomy.app.nativeclient.features.main.ModuleEntry
import top.ihomy.app.nativeclient.features.main.NavCatalog
import top.ihomy.app.nativeclient.features.main.NativeTabTarget
import top.ihomy.app.nativeclient.features.main.TAB_ALBUM
import top.ihomy.app.nativeclient.features.main.TAB_SCHEDULE

/**
 * 首页原生 Tab:
 * - 问候页头 + 近期日程(取 /schedule/upcoming)
 * - 按 sys_home_module 分组的模块入口(客户端映射见 NavCatalog)
 * - 家人动态流(博客/日记/照片等,点开走对应原生页或 WebView 容器)
 */
@Composable
fun HomeScreen(
    user: AuthUser?,
    onOpenWeb: (String, String) -> Unit,
    onOpenTab: (Int) -> Unit,
    onOpenTasks: () -> Unit,
    onOpenMembers: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current

    var modules by remember { mutableStateOf<List<HomeModule>>(emptyList()) }
    var upcoming by remember { mutableStateOf<List<ScheduleItem>>(emptyList()) }
    var feed by remember { mutableStateOf<List<FeedItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var refreshKey by remember { mutableIntStateOf(0) }

    LaunchedEffect(refreshKey) {
        loading = true
        error = null
        try {
            val dashboard = env.api.get<HomeDashboard>("/home/dashboard")
            modules = dashboard.modules
            upcoming = runCatching {
                env.api.get<List<ScheduleItem>>("/schedule/upcoming", mapOf("days" to "4"))
            }.getOrDefault(emptyList())
            feed = runCatching {
                env.api.get<List<FeedItem>>("/home/feed", mapOf("limit" to "15"))
            }.getOrDefault(emptyList())
        } catch (e: Exception) {
            error = (e as? ApiError)?.userMessage ?: "加载失败，请稍后重试"
        } finally {
            loading = false
        }
    }

    fun openEntry(entry: ModuleEntry) {
        when (val dest = NavCatalog.destinationFor(entry)) {
            is ModuleDestination.NativeTarget -> when (dest.target) {
                NativeTabTarget.ALBUM -> onOpenTab(TAB_ALBUM)
                NativeTabTarget.SCHEDULE -> onOpenTab(TAB_SCHEDULE)
                NativeTabTarget.TASKS -> onOpenTasks()
                NativeTabTarget.MEMBERS -> onOpenMembers()
                NativeTabTarget.SETTINGS -> onOpenSettings()
            }
            is ModuleDestination.WebTarget -> onOpenWeb(dest.path, dest.title)
        }
    }

    fun openFeed(item: FeedItem) {
        when (item.type.lowercase()) {
            "blog" -> onOpenWeb("/blog/${item.id}", "博客")
            "diary" -> onOpenWeb("/diary", "日记")
            "photo" -> onOpenTab(TAB_ALBUM)
            "video" -> onOpenWeb("/cinema", "放映厅")
            "wish" -> onOpenWeb("/wish", "愿望")
            else -> onOpenWeb("/diary", "动态")
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bg),
    ) {
        PageHeader(
            title = "你好，${user?.displayName ?: "家人"}",
            subtitle = "家庭内容共享空间",
            actions = {
                IconButton(onClick = { refreshKey++ }) {
                    Icon(Icons.Filled.Refresh, contentDescription = "刷新", tint = palette.text2)
                }
            },
        )
        when {
            loading && modules.isEmpty() && feed.isEmpty() -> LoadingState()
            error != null && modules.isEmpty() -> ErrorState(message = error.orEmpty(), onRetry = { refreshKey++ })
            else -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (upcoming.isNotEmpty()) {
                    UpcomingCard(items = upcoming.take(4), onOpenSchedule = { onOpenTab(TAB_SCHEDULE) })
                }

                val entries = NavCatalog.entries(modules)
                val groups = NavCatalog.groups(entries)
                if (groups.isEmpty()) {
                    EmptyState("暂无可用的首页模块")
                } else {
                    groups.forEach { (category, items) ->
                        SectionLabel(text = NavCatalog.GROUP_LABELS[category] ?: category)
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items.chunked(4).forEach { rowItems ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    rowItems.forEach { entry ->
                                        ModuleTile(
                                            entry = entry,
                                            modifier = Modifier.weight(1f),
                                            onClick = { openEntry(entry) },
                                        )
                                    }
                                    repeat(4 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        }
                    }
                }

                if (feed.isNotEmpty()) {
                    Spacer(Modifier.height(2.dp))
                    SectionLabel("家人动态")
                    feed.forEach { item ->
                        FeedCard(item = item, onClick = { openFeed(item) })
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun UpcomingCard(items: List<ScheduleItem>, onOpenSchedule: () -> Unit) {
    val palette = LocalPalette.current
    IhomyCard(onClick = onOpenSchedule, padding = PaddingValues(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SectionLabel("近期日程", modifier = Modifier.weight(1f))
            Text("查看全部", color = palette.brand, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }
        Spacer(Modifier.height(10.dp))
        items.forEach { item ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = shortDate(item.date),
                    color = palette.brand,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.width(52.dp),
                )
                Text(
                    text = item.title.ifBlank { "未命名事项" },
                    color = palette.text,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                val time = item.time
                if (!time.isNullOrBlank()) {
                    Spacer(Modifier.width(6.dp))
                    Text(time.take(5), color = palette.text2, fontSize = 12.sp)
                }
                if (item.done || item.doneToday) {
                    Spacer(Modifier.width(6.dp))
                    TagChip("已完成", color = palette.green)
                }
            }
        }
    }
}

@Composable
private fun ModuleTile(entry: ModuleEntry, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(palette.card)
            .border(1.dp, palette.border, shape)
            .clickable { onClick() }
            .padding(vertical = 12.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(palette.leafWash),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = entry.title.take(1),
                color = palette.leafInk,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = entry.title,
            color = palette.text,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun FeedCard(item: FeedItem, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val author = item.authorName?.takeIf { it.isNotBlank() } ?: "家人"
    val cover = AppConfig.fileUrl(
        item.coverImage?.takeIf { it.isNotBlank() } ?: item.images.firstOrNull(),
    )
    IhomyCard(onClick = onClick, padding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(name = author, avatarUrl = item.authorAvatar, size = 34.dp)
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(author, color = palette.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    text = formatDateTime(item.createdAt),
                    color = palette.text3,
                    fontSize = 11.sp,
                )
            }
            TagChip(feedTypeLabel(item.type))
        }
        val title = item.title?.takeIf { it.isNotBlank() }
        val body = item.summary?.takeIf { it.isNotBlank() } ?: item.content?.takeIf { it.isNotBlank() }
        if (title != null || body != null) {
            Spacer(Modifier.height(8.dp))
            if (title != null) {
                Text(
                    text = title,
                    color = palette.text,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (body != null) {
                if (title != null) Spacer(Modifier.height(4.dp))
                Text(
                    text = body,
                    color = palette.text2,
                    fontSize = 13.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (cover != null) {
            Spacer(Modifier.height(10.dp))
            AsyncImage(
                model = cover,
                contentDescription = title ?: author,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(150.dp)
                    .clip(RoundedCornerShape(14.dp)),
            )
        }
        val meta = buildList {
            item.likeCount?.takeIf { it > 0 }?.let { add("赞 $it") }
            item.commentCount?.takeIf { it > 0 }?.let { add("评论 $it") }
            if (item.type.lowercase() == "photo" && item.count > 0) add("${item.count} 张照片")
        }
        if (meta.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(meta.joinToString(" · "), color = palette.text3, fontSize = 11.sp)
        }
    }
}

private fun feedTypeLabel(type: String): String = when (type.lowercase()) {
    "blog" -> "博客"
    "diary" -> "日记"
    "photo" -> "照片"
    "video" -> "视频"
    "wish" -> "愿望"
    else -> "动态"
}

internal fun shortDate(date: String?): String {
    if (date.isNullOrBlank()) return ""
    val parts = date.split("-")
    return if (parts.size >= 3) "${parts[1].toIntOrNull() ?: parts[1]}/${parts[2].toIntOrNull() ?: parts[2]}" else date
}

internal fun formatDateTime(value: String?): String {
    if (value.isNullOrBlank()) return ""
    return value.replace("T", " ").take(16)
}
