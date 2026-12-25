package top.ihomy.app.nativeclient.features.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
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
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.SectionLabel
import top.ihomy.app.nativeclient.core.design.TagChip
import top.ihomy.app.nativeclient.core.design.paperGround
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
import java.util.Calendar

private data class FeedFilter(val key: String, val label: String)

private val FEED_FILTERS = listOf(
    FeedFilter("all", "全部"),
    FeedFilter("blog", "博客"),
    FeedFilter("diary", "日记"),
    FeedFilter("photo", "照片"),
    FeedFilter("video", "视频"),
    FeedFilter("wish", "愿望"),
    FeedFilter("task", "任务"),
    FeedFilter("recipe", "菜谱"),
    FeedFilter("book", "记账"),
)

/**
 * 首页原生页,按设备贴两套 web 样式:
 * - 手机:对齐 MobileMoreGrid(纸面分组卡 + 52dp 图标格,4 列)与 MobileHomeFeed(17sp 标题、下划线筛选条、
 *   14dp 圆角动态卡:头像/作者/类型标签/右侧时间 + 80dp 封面 + 标题摘要);
 * - 平板:对齐暖居桌面首页(20sp 问候 + 右侧「发点什么/家庭」按钮 + 6 列分组卡 + 2 列动态宽卡)。
 */
@Composable
fun HomeScreen(
    user: AuthUser?,
    onOpenWeb: (String, String) -> Unit,
    onOpenTab: (Int) -> Unit,
    onOpenTasks: () -> Unit,
    onOpenMembers: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenNotifications: () -> Unit,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current

    var modules by remember { mutableStateOf<List<HomeModule>>(emptyList()) }
    var upcoming by remember { mutableStateOf<List<ScheduleItem>>(emptyList()) }
    var feed by remember { mutableStateOf<List<FeedItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var activeFilter by remember { mutableStateOf("all") }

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

    val entries = remember(modules) { NavCatalog.entries(modules) }
    val groups = remember(entries) { NavCatalog.groups(entries) }
    val filteredFeed = remember(feed, activeFilter) {
        if (activeFilter == "all") feed else feed.filter { it.type.equals(activeFilter, ignoreCase = true) }
    }

    Column(modifier = Modifier.fillMaxSize().paperGround(palette)) {
        if (device.isPhone) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .statusBarsPadding(),
            ) {
                // 问候条:左侧问好 + 右侧通知 / 刷新
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "你好，${user?.displayName ?: "家人"}",
                            color = palette.text,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(1.dp))
                        Text("家庭内容共享空间", color = palette.text2, fontSize = 12.sp)
                    }
                    HeaderActionIcon(Icons.Filled.Notifications, "通知", onOpenNotifications)
                    HeaderActionIcon(Icons.Filled.Refresh, "刷新") { refreshKey++ }
                }

                when {
                    loading && modules.isEmpty() && feed.isEmpty() -> LoadingState()
                    error != null && modules.isEmpty() -> ErrorState(message = error.orEmpty(), onRetry = { refreshKey++ })
                    else -> {
                        if (upcoming.isNotEmpty()) {
                            UpcomingCard(
                                items = upcoming.take(4),
                                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 12.dp),
                                onOpenSchedule = { onOpenTab(TAB_SCHEDULE) },
                            )
                        } else {
                            Spacer(Modifier.height(10.dp))
                        }

                        if (groups.isEmpty()) {
                            EmptyState("暂无可用的首页模块")
                        } else {
                            Column(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(24.dp),
                            ) {
                                groups.forEach { (category, items) ->
                                    ModuleGroupCard(
                                        title = NavCatalog.GROUP_LABELS[category] ?: category,
                                        items = items,
                                        columns = 4,
                                        isTablet = false,
                                        onEntry = { openEntry(it) },
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(18.dp))
                        Text(
                            text = "家庭动态",
                            color = palette.text,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                        Spacer(Modifier.height(6.dp))
                        FilterBar(
                            active = activeFilter,
                            onSelect = { activeFilter = it },
                        )
                        Spacer(Modifier.height(12.dp))
                        if (loading && feed.isEmpty()) {
                            LoadingState()
                        } else if (filteredFeed.isEmpty()) {
                            EmptyState("暂无动态")
                        } else {
                            Column(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                filteredFeed.forEach { item ->
                                    FeedCard(
                                        item = item,
                                        isTablet = false,
                                        modifier = Modifier.fillMaxWidth(),
                                        onClick = { openFeed(item) },
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(20.dp))
                    }
                }
            }
        } else {
            // 平板:暖居桌面首页(问候 + 发点什么/家庭 + 分组卡 6 列 + 两列动态)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${greetingText()}，${user?.displayName ?: "家人"}",
                            color = palette.text,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("家庭内容共享空间", color = palette.text2, fontSize = 12.5.sp)
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = "🔔 提醒",
                                color = palette.brand,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.clickable { onOpenNotifications() },
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        DeskButton(text = "发点什么", primary = true) { onOpenWeb("/blog", "博客") }
                        DeskButton(text = "家庭", primary = false, onClick = onOpenMembers)
                        DeskIconButton(Icons.Filled.Refresh, "刷新") { refreshKey++ }
                    }
                }

                when {
                    loading && modules.isEmpty() && feed.isEmpty() -> LoadingState()
                    error != null && modules.isEmpty() -> ErrorState(message = error.orEmpty(), onRetry = { refreshKey++ })
                    else -> Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        if (upcoming.isNotEmpty()) {
                            UpcomingCard(
                                items = upcoming.take(4),
                                onOpenSchedule = { onOpenTab(TAB_SCHEDULE) },
                            )
                        }
                        if (groups.isNotEmpty()) {
                            groups.forEach { (category, items) ->
                                ModuleGroupCard(
                                    title = NavCatalog.GROUP_LABELS[category] ?: category,
                                    items = items,
                                    columns = device.moduleColumns,
                                    isTablet = true,
                                    onEntry = { openEntry(it) },
                                )
                            }
                        }
                        SectionLabel("家庭动态")
                        if (filteredFeed.isEmpty()) {
                            EmptyState("暂无动态")
                        } else {
                            filteredFeed.chunked(device.feedColumns).forEach { rowItems ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                                ) {
                                    rowItems.forEach { item ->
                                        FeedCard(
                                            item = item,
                                            isTablet = true,
                                            modifier = Modifier.weight(1f),
                                            onClick = { openFeed(item) },
                                        )
                                    }
                                    repeat(device.feedColumns - rowItems.size) {
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeaderActionIcon(icon: ImageVector, label: String, onClick: () -> Unit) {
    val palette = LocalPalette.current
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = label, tint = palette.text2, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun DeskButton(text: String, primary: Boolean, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(9.dp)
    val bg = if (primary) palette.brand else Color.Transparent
    val fg = if (primary) palette.brandText else palette.text2
    Box(
        modifier = Modifier
            .clip(shape)
            .background(bg)
            .then(if (primary) Modifier else Modifier.border(1.dp, palette.border, shape))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = fg, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun DeskIconButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(9.dp)
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(shape)
            .border(1.dp, palette.border, shape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = label, tint = palette.text2, modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun FilterBar(active: String, onSelect: (String) -> Unit) {
    val palette = LocalPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FEED_FILTERS.forEach { filter ->
            val selected = filter.key == active
            Column(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onSelect(filter.key) }
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = filter.label,
                    color = if (selected) palette.text else palette.text2,
                    fontSize = 15.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                )
                Spacer(Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .width(22.dp)
                        .height(2.5.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(if (selected) palette.primary else Color.Transparent),
                )
            }
        }
    }
}

@Composable
private fun UpcomingCard(
    items: List<ScheduleItem>,
    onOpenSchedule: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    IhomyCard(
        modifier = modifier.fillMaxWidth(),
        onClick = onOpenSchedule,
        padding = PaddingValues(16.dp),
    ) {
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

/** 对齐 MobileMoreGrid / 暖居 .gc-card:整组一张卡片 + 均匀宫格 */
@Composable
private fun ModuleGroupCard(
    title: String,
    items: List<ModuleEntry>,
    columns: Int,
    isTablet: Boolean,
    onEntry: (ModuleEntry) -> Unit,
) {
    val palette = LocalPalette.current
    IhomyCard(
        modifier = Modifier.fillMaxWidth(),
        padding = if (isTablet) PaddingValues(18.dp) else PaddingValues(start = 10.dp, end = 10.dp, top = 14.dp, bottom = 16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (isTablet) {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .height(13.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(palette.leaf),
                )
                Spacer(Modifier.width(7.dp))
            }
            Text(
                text = title,
                color = palette.text2,
                fontSize = if (isTablet) 13.sp else 14.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = if (isTablet) 0.dp else 4.dp),
            )
        }
        Spacer(Modifier.height(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            items.chunked(columns).forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    rowItems.forEach { entry ->
                        ModuleTile(
                            entry = entry,
                            modifier = Modifier.weight(1f),
                            onClick = { onEntry(entry) },
                        )
                    }
                    repeat(columns - rowItems.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun ModuleTile(entry: ModuleEntry, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val iconColor = if (palette.isDark) palette.brand else palette.primary
    val iconBg = if (palette.isDark) palette.brand.copy(alpha = 0.12f) else palette.brand.copy(alpha = 0.08f)
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(iconBg),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = entry.title.take(1),
                color = iconColor,
                fontSize = 22.sp,
                fontWeight = FontWeight.Medium,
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

/** 对齐 MobileHomeFeed .feed-card(手机)与暖居 .gc-card(平板) */
@Composable
private fun FeedCard(item: FeedItem, isTablet: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val author = item.authorName?.takeIf { it.isNotBlank() } ?: "家人"
    val cover = AppConfig.fileUrl(
        item.coverImage?.takeIf { it.isNotBlank() }
            ?: item.urls.firstOrNull()?.takeIf { it.isNotBlank() }
            ?: item.images.firstOrNull()?.takeIf { it.isNotBlank() },
    )
    val isBlog = item.type.equals("blog", ignoreCase = true)
    val summaryRaw = item.summary?.takeIf { it.isNotBlank() } ?: item.content?.takeIf { it.isNotBlank() }
    val title = item.title?.takeIf { it.isNotBlank() }
    val summary = when {
        isBlog -> summaryRaw?.takeIf { it != title }
        else -> summaryRaw
    }?.let { truncateFeedSummary(it) }
    val shape = RoundedCornerShape(if (isTablet) 16.dp else 14.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(palette.card)
            .border(1.dp, if (isTablet || palette.isWarm) palette.border else palette.line, shape)
            .clickable(onClick = onClick)
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(name = author, avatarUrl = item.authorAvatar, size = 32.dp)
            Spacer(Modifier.width(8.dp))
            Text(
                text = author,
                color = palette.text,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.width(8.dp))
            TagChip(feedTypeLabel(item.type))
            Spacer(Modifier.weight(1f))
            Spacer(Modifier.width(6.dp))
            Text(
                text = formatDateTime(item.createdAt),
                color = palette.text2,
                fontSize = 12.sp,
                maxLines = 1,
            )
        }
        val hasText = (isBlog && title != null) || summary != null
        if (cover != null || hasText) {
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.Top) {
                if (cover != null) {
                    AsyncImage(
                        model = cover,
                        contentDescription = title ?: author,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(if (isTablet) 96.dp else 80.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.card2),
                    )
                    Spacer(Modifier.width(12.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    if (isBlog && title != null) {
                        Text(
                            text = title,
                            color = palette.text,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (summary != null) {
                        if (isBlog && title != null) Spacer(Modifier.height(4.dp))
                        Text(
                            text = summary,
                            color = palette.text2,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (!hasText && cover == null) {
                        Text(feedTypeLabel(item.type), color = palette.text2, fontSize = 13.sp)
                    }
                }
            }
        }
        val meta = buildList {
            item.likeCount?.takeIf { it > 0 }?.let { add("赞 $it") }
            item.commentCount?.takeIf { it > 0 }?.let { add("评论 $it") }
            if (item.type.equals("photo", ignoreCase = true) && item.count > 0) add("${item.count} 张照片")
        }
        if (meta.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(meta.joinToString(" · "), color = palette.text3, fontSize = 11.sp)
        }
    }
}

private fun truncateFeedSummary(text: String): String {
    val clean = text.replace(Regex("\\s+"), " ").trim()
    return if (clean.length > 60) clean.take(60) + "…" else clean
}

private fun greetingText(): String {
    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    return when {
        hour < 6 -> "夜深了"
        hour < 11 -> "早上好"
        hour < 13 -> "中午好"
        hour < 18 -> "下午好"
        else -> "晚上好"
    }
}

private fun feedTypeLabel(type: String): String = when (type.lowercase()) {
    "blog" -> "博客"
    "diary" -> "日记"
    "photo" -> "照片"
    "video" -> "视频"
    "wish" -> "愿望"
    "task" -> "任务"
    "recipe" -> "菜谱"
    "book" -> "记账"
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
