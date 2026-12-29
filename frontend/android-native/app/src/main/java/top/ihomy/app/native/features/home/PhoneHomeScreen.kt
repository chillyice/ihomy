package top.ihomy.app.nativeclient.features.home

import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.flow.collect
import top.ihomy.app.nativeclient.features.main.TAB_MORE
import top.ihomy.app.nativeclient.core.design.EpGlyph
import top.ihomy.app.nativeclient.core.design.EpGlyphIcon
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.R
import top.ihomy.app.nativeclient.core.auth.AuthUser
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.clothBackground
import top.ihomy.app.nativeclient.core.design.paintedPaper
import top.ihomy.app.nativeclient.core.models.FeedItem
import top.ihomy.app.nativeclient.core.models.HomeModule
import top.ihomy.app.nativeclient.core.theme.Palette

private data class PhoneFeedFilter(val key: String, val label: String)

/** 与 web MobileHomeFeed.vue FILTER_KEYS / i18n feed.all + feed.type.* 完全一致 */
private val PHONE_FEED_FILTERS = listOf(
    PhoneFeedFilter("all", "全部"),
    PhoneFeedFilter("blog", "博客"),
    PhoneFeedFilter("diary", "日记"),
    PhoneFeedFilter("photo", "照片"),
    PhoneFeedFilter("video", "放映厅"),
    PhoneFeedFilter("wish", "愿望"),
    PhoneFeedFilter("task", "任务"),
    PhoneFeedFilter("recipe", "菜谱"),
    PhoneFeedFilter("book", "书架"),
)

/**
 * 手机首页:1:1 移植 web components/MobileHomeFeed.vue。
 * 暖居主题:17sp「家人动态」标题 + 书布筛选条 + 卡纸动态卡;其余主题:半透筛选条 + 白底卡。
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun PhoneHomeScreen(
    user: AuthUser?,
    onOpenWeb: (String, String) -> Unit,
    onOpenTab: (Int) -> Unit,
    modules: List<HomeModule>,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val warm = palette.isWarm

    var feeds by remember(user?.id, user?.familyId) { mutableStateOf<List<FeedItem>>(emptyList()) }
    var loading by remember(user?.id, user?.familyId) { mutableStateOf(true) }
    var loadError by remember(user?.id, user?.familyId) { mutableStateOf(false) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var activeFilter by rememberSaveable(user?.id, user?.familyId) { mutableStateOf("all") }
    var family by remember { mutableStateOf<PublicHomeFamily?>(null) }
    val listState = rememberLazyListState()
    val scrollRequests = top.ihomy.app.nativeclient.features.main.LocalRootScrollRequest.current
    LaunchedEffect(scrollRequests) {
        scrollRequests.collect { listState.scrollToItem(0) }
    }
    var restorePosition by remember { mutableStateOf(listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset) }
    LaunchedEffect(loading, feeds.size) {
        if (!loading && feeds.isNotEmpty() && restorePosition.first > 0) {
            listState.scrollToItem(restorePosition.first, restorePosition.second)
            restorePosition = 0 to 0
        }
    }

    // 家庭门脸数据:与 web appStore.family 同源,均为 GET /public/home 的 family
    LaunchedEffect(user?.id, user?.familyId) {
        family = null
        family = runCatching { env.homeGet<PublicHome>("/public/home").family }.getOrNull()
    }

    LaunchedEffect(user?.id, user?.familyId, refreshKey) {
        loading = true
        try {
            // web useHomeFeed:登录且无分享参数走 /home/feed,游客/分享落地走 /public/feed
            val path = if (user != null) "/home/feed" else "/public/feed"
            val data = env.homeGet<List<FeedItem>>(path, mapOf("limit" to "20"))
            feeds = data
            loadError = false
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            loadError = true
        } finally {
            loading = false
        }
    }

    val filteredFeeds = remember(feeds, activeFilter) {
        if (activeFilter == "all") feeds else feeds.filter { it.type == activeFilter }
    }

    // 筛选切换:整组先淡出再淡入并轻微上移(对应 web feed-swap 过渡)
    val swapAlpha = remember { Animatable(1f) }
    var firstFilterPass by remember { mutableStateOf(true) }
    LaunchedEffect(activeFilter) {
        if (firstFilterPass) {
            firstFilterPass = false
            return@LaunchedEffect
        }
        swapAlpha.snapTo(0f)
        // 切换时保留已吸顶的筛选栏，并从新分类第一条开始读。
        val filterIndex = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "feed-filters" }?.index
        if (filterIndex != null && listState.firstVisibleItemIndex >= filterIndex) listState.scrollToItem(filterIndex)
        swapAlpha.animateTo(1f, tween(220))
    }

    // web usePullRefresh:手机首页作为首页 Tab,下拉重拉动态流
    PullToRefreshBox(
        isRefreshing = loading && feeds.isNotEmpty(),
        onRefresh = { refreshKey++ },
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = if (warm) 12.dp else 24.dp),
        ) {
            item(key = "last-doing") {
                RecentlyActiveCard(user = user, modules = modules, onOpenWeb = onOpenWeb)
            }
            val doorFamily = family
            val showDoorSign = doorFamily != null && !doorFamily.coverImage.isNullOrBlank() &&
                (user == null || doorFamily.id == null || doorFamily.id != user.familyId)
            if (showDoorSign && doorFamily != null) {
                item(key = "feed-door-sign") {
                    Box(modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp)) {
                        HomeCoverBanner(family = doorFamily)
                    }
                }
            }
            item(key = "feed-heading") {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("家人动态", color = palette.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Row(
                        modifier = Modifier.clip(RoundedCornerShape(12.dp))
                            .clickable { onOpenTab(TAB_MORE) }
                            .heightIn(min = 48.dp)
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        EpGlyphIcon(glyph = EpGlyph.Search, tint = palette.brand, size = 17.dp)
                        Text("全部功能", color = palette.brand, fontSize = 15.sp)
                    }
                }
            }
            stickyHeader(key = "feed-filters") {
                PhoneFilterBar(active = activeFilter, warm = warm) { activeFilter = it }
            }
            if (loading && feeds.isEmpty()) {
                item(key = "feed-loading") {
                    Box(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(color = palette.brand, strokeWidth = 2.5.dp)
                    }
                }
            }
            if (loadError) {
                item(key = "feed-retry") {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("加载失败", color = palette.text2, fontSize = 14.sp)
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = "重试",
                            color = if (loading) palette.text3 else palette.brand,
                            fontSize = 14.sp,
                            modifier = Modifier
                                .clickable(
                                    enabled = !loading,
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                ) { refreshKey++ }
                                .padding(horizontal = 4.dp, vertical = 4.dp),
                        )
                    }
                }
            }
            if (filteredFeeds.isNotEmpty()) {
                itemsIndexed(
                    items = filteredFeeds,
                    key = { index, item -> "${item.type}-${if (item.id != 0L) item.id else index}" },
                ) { _, item ->
                    Box(
                        modifier = Modifier
                            .padding(start = 12.dp, end = 12.dp, top = 12.dp)
                            .graphicsLayer {
                                alpha = swapAlpha.value
                                translationY = (1f - swapAlpha.value) * 6.dp.toPx()
                            },
                    ) {
                        PhoneFeedCard(
                            item = item,
                            onClick = {
                                // web MobileHomeFeed:goFeed 统一走 feedPath(f),photo 也进 /album
                                val path = feedPath(item)
                                if (path != null) onOpenWeb(path, feedRouteTitle(path))
                            },
                        )
                    }
                }
            } else if (!loading && !loadError) {
                item(key = "feed-empty") {
                    Text(
                        text = "暂无数据",
                        color = palette.text2,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 60.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun PhoneFilterBar(
    active: String,
    warm: Boolean,
    onSelect: (String) -> Unit,
) {
    val palette = LocalPalette.current
    val dark = palette.isDark
    val underlineColor = if (dark) palette.brand else palette.primary

    val backgroundModifier = if (warm) {
        Modifier.fillMaxWidth().clothBackground(palette)
    } else {
        Modifier
            .fillMaxWidth()
            .background(if (dark) palette.card.copy(alpha = 0.92f) else Color.White.copy(alpha = 0.92f))
    }

    Box(modifier = backgroundModifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .selectableGroup()
                .padding(
                    horizontal = if (warm) 16.dp else 20.dp,
                    vertical = if (warm) 0.dp else 12.dp,
                ),
            horizontalArrangement = Arrangement.spacedBy(if (warm) 8.dp else 22.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PHONE_FEED_FILTERS.forEach { filter ->
                val selected = filter.key == active
                val textColor = when {
                    selected -> if (dark) Color(0xFFE8DCC8) else palette.text
                    dark -> Color(0xFFB8B8BC)
                    else -> palette.text2
                }
                val chipModifier = if (warm) {
                    Modifier.defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                } else {
                    Modifier.padding(vertical = 4.dp)
                }
                Box(
                    modifier = chipModifier
                        .drawBehind {
                            if (selected) {
                                val w = size.width * 0.6f
                                val h = 2.5.dp.toPx()
                                val bottomGap = if (warm) 4.dp.toPx() else 0f
                                val top = size.height - bottomGap - h
                                drawRoundRect(
                                    color = underlineColor,
                                    topLeft = Offset((size.width - w) / 2f, top),
                                    size = Size(w, h),
                                    cornerRadius = CornerRadius(2.dp.toPx()),
                                )
                            }
                        }
                        .selectable(
                            selected = selected,
                            role = Role.Tab,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { onSelect(filter.key) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = filter.label,
                        color = textColor,
                        fontSize = 15.sp,
                        lineHeight = 22.sp,
                        fontWeight = if (selected) FontWeight(600) else FontWeight(400),
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(1.dp)
                .background(
                    if (dark) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.04f),
                ),
        )
    }
}

@Composable
private fun PhoneFeedCard(
    item: FeedItem,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val warm = palette.isWarm
    val dark = palette.isDark
    val paperKey = if (item.id != 0L) "${item.type}-${item.id}" else "${item.type}-${item.createdAt}"
    val shape = RoundedCornerShape(14.dp)

    val surfaceModifier = when {
        warm -> Modifier.paintedPaper(paperFor(paperKey), palette)
        else -> Modifier
            .clip(shape)
            .background(if (dark) Color.White.copy(alpha = 0.06f) else Color.White.copy(alpha = 0.6f))
            .border(
                1.dp,
                if (dark) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.04f),
                shape,
            )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(surfaceModifier)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(14.dp),
    ) {
        PhoneFeedHead(item = item, palette = palette)
        val cover = phoneFeedCover(item)
        if (item.type == "photo") {
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (warm && item.urls.size > 1) {
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 10f)
                            .clip(RoundedCornerShape(10.dp)),
                    ) {
                        // 先按卡片的有限宽度取 94%，让下一张照片露边并在滑动后吸附。
                        HorizontalPager(
                            state = rememberPagerState(pageCount = { item.urls.size }),
                            pageSize = PageSize.Fixed(maxWidth * 0.94f),
                            pageSpacing = 6.dp,
                            modifier = Modifier.fillMaxSize(),
                        ) { idx ->
                            AsyncImage(
                                model = AppConfig.fileUrl(item.urls[idx]),
                                contentDescription = item.descriptions.getOrNull(idx)
                                    ?.takeIf { it.isNotBlank() } ?: "照片",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                } else if (cover != null) {
                    AsyncImage(
                        model = AppConfig.fileUrl(cover),
                        contentDescription = feedSummary(item, 60),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 10f)
                            .clip(RoundedCornerShape(10.dp)),
                    )
                }
                PhoneFeedText(item = item, palette = palette)
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (cover != null) {
                    AsyncImage(
                        model = AppConfig.fileUrl(cover),
                        contentDescription = feedSummary(item, 60),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(80.dp).clip(RoundedCornerShape(10.dp)),
                    )
                }
                PhoneFeedText(item = item, palette = palette, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun PhoneFeedHead(item: FeedItem, palette: Palette) {
    val dark = palette.isDark
    val authorName = item.authorName?.takeIf { it.isNotBlank() }
    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // el-avatar:品牌色圆底 + brandText 首字母;有头像 URL 时铺图
        val avatarUrl = AppConfig.fileUrl(item.authorAvatar)
        Box(
            modifier = Modifier.size(32.dp).clip(CircleShape).background(palette.brand),
            contentAlignment = Alignment.Center,
        ) {
            if (avatarUrl != null) {
                AsyncImage(
                    model = avatarUrl,
                    contentDescription = authorName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text(
                    text = (authorName ?: "U").take(1),
                    color = palette.brandText,
                    fontSize = 14.sp,
                    fontWeight = FontWeight(500),
                )
            }
        }
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = authorName ?: "家人",
                color = if (dark) Color(0xFFE8DCC8) else palette.text,
                fontSize = 14.sp,
                fontWeight = FontWeight(500),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            val tagShape = RoundedCornerShape(6.dp)
            Text(
                text = feedTypeLabel(item.type),
                color = if (dark) palette.brand else palette.primary,
                fontSize = 12.sp,
                lineHeight = 15.sp,
                maxLines = 1,
                modifier = Modifier
                    .background(
                        if (dark) palette.brand.copy(alpha = 0.15f) else Color(184, 140, 110).copy(alpha = 0.10f),
                        tagShape,
                    )
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
        Text(
            text = formatRelativeTime(item.createdAt),
            color = palette.text2,
            fontSize = 12.sp,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun PhoneFeedText(
    item: FeedItem,
    palette: Palette,
    modifier: Modifier = Modifier,
) {
    val dark = palette.isDark
    Column(modifier = modifier) {
        if (item.type == "blog") {
            Text(
                text = item.title.orEmpty(),
                color = if (dark) Color(0xFFE8DCC8) else palette.text,
                fontSize = 16.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight(600),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )
            val summary = item.summary
            if (!summary.isNullOrBlank() && summary != item.title) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = summary,
                    color = if (dark) Color(0xFFD6C7AC) else palette.text2,
                    fontSize = 14.sp,
                    lineHeight = 21.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        } else {
            Text(
                text = feedSummary(item, 60),
                color = if (dark) Color(0xFFD6C7AC) else palette.text2,
                fontSize = 14.sp,
                lineHeight = 21.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
