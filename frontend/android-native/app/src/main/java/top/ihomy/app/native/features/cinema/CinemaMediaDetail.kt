package top.ihomy.app.nativeclient.features.cinema

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.EmptyState
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpCard
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.EpField
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.EpScaffold
import top.ihomy.app.nativeclient.core.design.EpTabletToolbarActions
import top.ihomy.app.nativeclient.core.design.EpTag
import top.ihomy.app.nativeclient.core.design.EpTagKind
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.PageHeader
import top.ihomy.app.nativeclient.core.design.SectionLabel
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.features.chat.ChatPickItem
import top.ihomy.app.nativeclient.features.chat.shareChatObject

private val CINEMA_WISH_CATEGORIES = listOf("生日礼物", "家庭用品", "旅行", "数码设备", "美食", "影视", "其他")
private const val CINEMA_WISH_DEFAULT_CATEGORY = "影视"

/**
 * 媒体库作品详情(对应 Web CinemaDetail.vue):
 * 电影/剧集元数据、继续观看、标记看过、加入愿望单、分季分集与逐集播放。
 * 站内分享、上次在做和媒体列表共用字符串作品 ID。续看链接只定位季度，不直接播放。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CinemaMediaDetailDialog(
    itemId: String,
    onBack: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
    onChanged: () -> Unit = {},
    initialEpisodeId: String? = null,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isTablet = LocalDeviceLayout.current.isTablet
    val loggedIn = env.session.isLoggedIn

    var detail by remember { mutableStateOf<CinemaMediaWork?>(null) }
    var loading by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf(false) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var season by remember { mutableStateOf<Int?>(null) }
    var markingId by remember { mutableStateOf<String?>(null) }
    var wishOpen by remember { mutableStateOf(false) }
    var wishSavedNotice by remember { mutableStateOf(false) }
    var playerItem by remember { mutableStateOf<CinemaPlaybackItem?>(null) }

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    LaunchedEffect(itemId, initialEpisodeId) {
        detail = null
        loadError = false
        season = null
        playerItem = null
    }

    LaunchedEffect(wishSavedNotice) {
        if (wishSavedNotice) {
            delay(3500)
            wishSavedNotice = false
        }
    }

    LaunchedEffect(itemId, initialEpisodeId, refreshKey, loggedIn) {
        if (!loggedIn) {
            detail = null
            loading = false
            loadError = false
            return@LaunchedEffect
        }
        if (itemId.isBlank()) {
            detail = null
            loading = false
            loadError = true
            return@LaunchedEffect
        }
        loading = true
        loadError = false
        try {
            val work = env.api.get<CinemaMediaWork>("/media/works/${Uri.encode(itemId)}")
            detail = work
            season = work.resumeSeason(initialEpisodeId, season)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            detail = null
            loadError = true
        } finally {
            loading = false
        }
    }

    fun primaryTarget(work: CinemaMediaWork): CinemaPlaybackItem {
        if (!work.isSeries) return CinemaPlaybackItem.fromWork(work)
        val eps = work.episodes
        val target = eps.firstOrNull { it.played != true } ?: eps.firstOrNull()
        return if (target != null) {
            CinemaPlaybackItem.fromWork(target, seriesNameOverride = work.displayName)
        } else {
            CinemaPlaybackItem.fromWork(work)
        }
    }

    fun togglePlayed(workItemId: String, played: Boolean) {
        if (markingId != null || workItemId.isBlank()) return
        markingId = workItemId
        scope.launch {
            try {
                env.api.post<Unit, CinemaPlayedRequest>(
                    "/media/works/${Uri.encode(workItemId)}/played",
                    CinemaPlayedRequest(played),
                )
                toast(if (played) "已标记看过" else "已取消看过")
                refreshKey++
                onChanged()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast(cinemaApiMessage(e, "操作失败"))
            } finally {
                markingId = null
            }
        }
    }

    val webPath = "/cinema/$itemId" + (initialEpisodeId?.let { "?ep=" + Uri.encode(it) } ?: "")
    Dialog(
        onDismissRequest = onBack,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.bg)
                .then(if (isTablet) Modifier.statusBarsPadding() else Modifier)
                .navigationBarsPadding(),
        ) {
            EpScaffold(
                title = detail?.displayName ?: "作品详情",
                onBack = onBack,
                onOpenWeb = onOpenWeb,
                webPath = webPath,
                onRefresh = { refreshKey++ },
                showBreadcrumb = false,
            ) {
                if (isTablet) {
                    PageHeader(
                        title = detail?.displayName ?: "作品详情",
                        onBack = onBack,
                        actions = {
                            EpTabletToolbarActions(
                                title = detail?.displayName ?: "作品详情",
                                webPath = webPath,
                                onOpenWeb = onOpenWeb,
                                onRefresh = { refreshKey++ },
                            )
                        },
                    )
                }
                val work = detail
                when {
                    !loggedIn -> Column(
                        modifier = Modifier.fillMaxWidth().padding(top = 40.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        EmptyState("登录后可以浏览家里的放映厅")
                        Spacer(Modifier.height(12.dp))
                        EpButton(
                            text = "去登录",
                            onClick = { onOpenWeb("/login?redirect=" + Uri.encode(webPath), "登录") },
                            kind = EpButtonKind.Primary,
                        )
                    }

                    loading && work == null -> LoadingState()

                    work != null -> {
                        val currentSeason = season
                        val episodes = if (currentSeason == null) {
                            work.episodes
                        } else {
                            work.episodes.filter { it.seasonNumber == currentSeason }
                        }
                        CinemaDetailHead(
                            work = work,
                            loggedIn = loggedIn,
                            isTablet = isTablet,
                            marking = markingId != null,
                            onPlay = { playerItem = primaryTarget(work) },
                            onTogglePlayed = {
                                togglePlayed(primaryTarget(work).id, !(work.played ?: false))
                            },
                            onWish = { wishOpen = true },
                            onToast = ::toast,
                        )
                        if (work.isSeries) {
                            Spacer(Modifier.height(16.dp))
                            EpisodesCard(
                                work = work,
                                season = currentSeason,
                                episodes = episodes,
                                isTablet = isTablet,
                                markingId = markingId,
                                onSeason = { season = it },
                                onPlay = { ep ->
                                    playerItem = CinemaPlaybackItem.fromWork(
                                        ep,
                                        seriesNameOverride = work.displayName,
                                    )
                                },
                                onTogglePlayed = { ep -> togglePlayed(ep.id, !(ep.played ?: false)) },
                            )
                        }
                    }

                    else -> Column(
                        modifier = Modifier.fillMaxWidth().padding(top = 40.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        EmptyState("作品不存在或已下架")
                        if (loadError) {
                            Spacer(Modifier.height(12.dp))
                            EpButton(text = "重试", onClick = { refreshKey++ })
                        }
                    }
                }
                if (loadError && work != null) {
                    Text(
                        text = "刷新失败，请稍后再试",
                        color = palette.text3,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
            if (wishSavedNotice) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 20.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.card)
                        .border(1.dp, palette.border, RoundedCornerShape(10.dp))
                        .epClickable {
                            wishSavedNotice = false
                            onOpenWeb("/wish", "愿望单")
                        }
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(text = "已加入愿望单", color = palette.text, fontSize = 13.sp)
                    Text(text = "去愿望单看看", color = palette.brand, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }

    if (wishOpen) {
        val work = detail
        CinemaAddWishDialog(
            sourceId = itemId,
            sourceTitle = work?.name?.trim().orEmpty(),
            onDismiss = { wishOpen = false },
            onSaved = {
                wishOpen = false
                wishSavedNotice = true
            },
            onToast = ::toast,
        )
    }

    playerItem?.let { item ->
        CinemaMediaPlayerDialog(
            item = item,
            workId = itemId,
            onDismiss = { playerItem = null },
            onPlayed = {
                refreshKey++
                onChanged()
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CinemaDetailHead(
    work: CinemaMediaWork,
    loggedIn: Boolean,
    isTablet: Boolean,
    marking: Boolean,
    onPlay: () -> Unit,
    onTogglePlayed: () -> Unit,
    onWish: () -> Unit,
    onToast: (String) -> Unit,
) {
    val palette = LocalPalette.current
    val primaryLabel = when {
        work.isSeries -> "开始观看"
        (work.positionTicks ?: 0L) > 0L -> "继续观看"
        else -> "播放"
    }
    val actorsText = work.actors.map { it.displayText }.filter { it.isNotBlank() }.joinToString(" / ")
    EpCard(padding = androidx.compose.foundation.layout.PaddingValues(20.dp)) {
        if (isTablet) {
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                CinemaPoster(work.imageUrl, work.displayName, wide = true)
                Column(modifier = Modifier.weight(1f).heightIn(min = WidePosterHeight)) {
                    DetailMetaContent(
                        work = work,
                        loggedIn = loggedIn,
                        primaryLabel = primaryLabel,
                        marking = marking,
                        actorsText = actorsText,
                        onPlay = onPlay,
                        onTogglePlayed = onTogglePlayed,
                        onWish = onWish,
                        onToast = onToast,
                    )
                }
            }
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CinemaPoster(work.imageUrl, work.displayName, wide = false)
                Spacer(Modifier.height(24.dp))
                Column(modifier = Modifier.fillMaxWidth()) {
                    DetailMetaContent(
                        work = work,
                        loggedIn = loggedIn,
                        primaryLabel = primaryLabel,
                        marking = marking,
                        actorsText = actorsText,
                        onPlay = onPlay,
                        onTogglePlayed = onTogglePlayed,
                        onWish = onWish,
                        onToast = onToast,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.DetailMetaContent(
    work: CinemaMediaWork,
    loggedIn: Boolean,
    primaryLabel: String,
    marking: Boolean,
    actorsText: String,
    onPlay: () -> Unit,
    onTogglePlayed: () -> Unit,
    onWish: () -> Unit,
    onToast: (String) -> Unit,
) {
    val palette = LocalPalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
    ) {
        FlowRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = work.displayName,
                color = palette.text,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 28.sp,
            )
            if ((work.year ?: 0) > 0) {
                Text(
                    text = work.year.toString(),
                    color = palette.text2,
                    fontSize = 15.sp,
                    modifier = Modifier.padding(top = 5.dp),
                )
            }
            if (work.played == true) {
                EpTag(
                    text = "已看",
                    kind = EpTagKind.Success,
                    modifier = Modifier.padding(top = 3.dp),
                )
            } else if (work.isSeries && (work.unplayedCount ?: 0) > 0) {
                EpTag(
                    text = "${work.unplayedCount} 集未看",
                    kind = EpTagKind.Warning,
                    modifier = Modifier.padding(top = 3.dp),
                )
            }
        }
        if (loggedIn) {
            CinemaShareMenu(
                itemId = work.id,
                title = work.displayName.ifBlank { work.name.orEmpty() },
                year = work.year,
                cover = work.imageUrl,
                onToast = onToast,
            )
        }
    }
    if (loggedIn) top.ihomy.app.nativeclient.features.touch.TouchBind("MEDIA", work.id)
    if (!work.originalTitle.isNullOrBlank()) {
        Spacer(Modifier.height(6.dp))
        Text(
            text = work.originalTitle.orEmpty(),
            color = palette.text2,
            fontSize = 13.sp,
            lineHeight = 19.sp,
        )
    }
    val facts = buildList {
        (work.rating ?: 0.0).takeIf { it > 0 }?.let { add("⭐ $it") }
        work.officialRating?.takeIf { it.isNotBlank() }?.let { add(it) }
        work.premiereDate?.takeIf { it.isNotBlank() }?.let { add(it) }
        work.runtimeMinutes?.takeIf { it > 0 }?.let { add("${it.toInt()}分钟") }
        if (work.isSeries && (work.seasonCount ?: 0) > 0) add("${work.seasonCount}季")
    }
    if (facts.isNotEmpty()) {
        Spacer(Modifier.height(10.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            facts.forEach { fact ->
                Text(text = fact, color = palette.text2, fontSize = 13.sp)
            }
        }
    }
    if (work.genres.isNotEmpty()) {
        Spacer(Modifier.height(10.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            work.genres.filter { it.isNotBlank() }.forEach { genre ->
                MediaGenreChip("#$genre")
            }
        }
    }
    val credits = buildList {
        if (work.countries.isNotEmpty()) add("地区：" + work.countries.joinToString(" / "))
        if (work.studios.isNotEmpty()) add("出品：" + work.studios.joinToString(" / "))
        if (work.directors.isNotEmpty()) add("导演:" + work.directors.joinToString(" / "))
        if (actorsText.isNotBlank()) add("主演:$actorsText")
    }
    if (credits.isNotEmpty()) {
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            credits.forEach { line ->
                Text(text = line, color = palette.text2, fontSize = 13.sp, lineHeight = 20.sp)
            }
        }
    }
    if (!work.overview.isNullOrBlank()) {
        Spacer(Modifier.height(12.dp))
        Text(
            text = work.overview.orEmpty(),
            color = palette.text,
            fontSize = 14.sp,
            lineHeight = 23.sp,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    if (LocalDeviceLayout.current.isTablet) Spacer(Modifier.weight(1f))
    Spacer(Modifier.height(16.dp))
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        EpButton(
            text = primaryLabel,
            onClick = onPlay,
            kind = EpButtonKind.Primary,
        )
        EpButton(
            text = if (work.played == true) "取消看过" else "标记看过",
            onClick = onTogglePlayed,
            enabled = !marking,
            loading = marking,
        )
        if (loggedIn) {
            EpButton(text = "加入愿望单", onClick = onWish)
        }
    }
}

@Composable
internal fun CinemaShareMenu(
    itemId: String,
    title: String,
    year: Int?,
    cover: String?,
    onToast: (String) -> Unit,
) {
    val context = LocalContext.current
    var open by remember(itemId) { mutableStateOf(false) }
    val link = remember(itemId) { AppConfig.webUrl("/cinema/${itemId}") }
    val shareTitle = title.ifBlank { "放映厅" }
    Box {
        EpButton(
            text = "分享",
            onClick = { open = true },
            kind = EpButtonKind.Text,
            small = true,
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text("分享到聊天室") },
                onClick = {
                    open = false
                    val ok = shareChatObject(
                        ChatPickItem(
                            objType = "VIDEO",
                            objId = itemId,
                            title = shareTitle,
                            sub = year?.takeIf { it > 0 }?.toString().orEmpty(),
                            url = "/cinema/$itemId",
                            cover = cover.orEmpty(),
                        ),
                    )
                    onToast(if (ok) "已放入聊天草稿" else "分享失败")
                },
            )
            DropdownMenuItem(
                text = { Text("复制分享链接") },
                onClick = {
                    open = false
                    if (copyCinemaLink(context, link)) {
                        onToast("分享链接已复制")
                    } else {
                        onToast("复制失败")
                    }
                },
            )
            DropdownMenuItem(
                text = { Text("系统分享") },
                onClick = {
                    open = false
                    if (!systemShareCinema(context, shareTitle, link)) {
                        onToast("没有可用的分享应用")
                    }
                },
            )
        }
    }
}

private fun copyCinemaLink(context: Context, link: String): Boolean = runCatching {
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    manager.setPrimaryClip(ClipData.newPlainText("分享链接", link))
}.isSuccess

private fun systemShareCinema(context: Context, title: String, link: String): Boolean = runCatching {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, title)
        putExtra(Intent.EXTRA_TEXT, link)
    }
    context.startActivity(Intent.createChooser(send, "分享影片"))
}.isSuccess

internal val WidePosterHeight = 330.dp

@Composable
internal fun CinemaPoster(imageUrl: String?, title: String, wide: Boolean) {
    if (wide) {
        MediaPoster(imageUrl, title, Modifier.width(220.dp).height(WidePosterHeight))
    } else {
        // fillMaxWidth + aspectRatio 会在同时受最大高度限制时越界，压到下一行标题。
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val height = minOf(maxWidth * 1.5f, 420.dp)
            MediaPoster(imageUrl, title, Modifier.fillMaxWidth().height(height))
        }
    }
}

@Composable
private fun MediaPoster(
    imageUrl: String?,
    contentDescription: String,
    modifier: Modifier,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF1C2B3A)),
        contentAlignment = Alignment.Center,
    ) {
        val model = AppConfig.fileUrl(imageUrl)
        if (model != null) {
            AsyncImage(
                model = model,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(text = "🎬", color = Color.White.copy(alpha = 0.25f), fontSize = 54.sp)
        }
    }
}

@Composable
private fun MediaGenreChip(text: String) {
    val palette = LocalPalette.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(palette.brand.copy(alpha = 0.10f))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(text = text, color = palette.brand, fontSize = 12.sp)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EpisodesCard(
    work: CinemaMediaWork,
    season: Int?,
    episodes: List<CinemaMediaWork>,
    isTablet: Boolean,
    markingId: String?,
    onSeason: (Int) -> Unit,
    onPlay: (CinemaMediaWork) -> Unit,
    onTogglePlayed: (CinemaMediaWork) -> Unit,
) {
    val palette = LocalPalette.current
    EpCard(padding = if (isTablet) androidx.compose.foundation.layout.PaddingValues(20.dp) else androidx.compose.foundation.layout.PaddingValues(14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            SectionLabel("分集")
            var seasonMenuOpen by remember { mutableStateOf(false) }
            val selectedSeason = work.seasons.firstOrNull { it.seasonNumber == season }
            val seasonText = selectedSeason?.let { s ->
                val label = s.name?.takeIf { it.isNotBlank() } ?: "第 ${s.seasonNumber ?: 0} 季"
                val unplayed = s.unplayedCount ?: 0
                if (unplayed > 0) "$label · $unplayed 集未看" else label
            } ?: season?.let { "第 $it 季" } ?: "选择季度"
            Box {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .border(1.dp, palette.border, RoundedCornerShape(8.dp))
                        .epClickable(enabled = work.seasons.isNotEmpty()) { seasonMenuOpen = true }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = seasonText,
                        color = palette.text,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 220.dp),
                    )
                    Text(text = "▾", color = palette.text3, fontSize = 12.sp)
                }
                DropdownMenu(expanded = seasonMenuOpen, onDismissRequest = { seasonMenuOpen = false }) {
                    work.seasons.forEach { s ->
                        val number = s.seasonNumber ?: return@forEach
                        val base = s.name?.takeIf { it.isNotBlank() } ?: "第 $number 季"
                        val unplayed = s.unplayedCount ?: 0
                        val label = if (unplayed > 0) "$base · $unplayed 集未看" else base
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = label,
                                    fontWeight = if (number == season) FontWeight.SemiBold else FontWeight.Normal,
                                )
                            },
                            onClick = {
                                seasonMenuOpen = false
                                onSeason(number)
                            },
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        if (episodes.isEmpty()) {
            EmptyState("这部剧还没有分集")
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                episodes.forEach { ep ->
                    EpisodeRow(
                        episode = ep,
                        isTablet = isTablet,
                        marking = markingId != null,
                        onPlay = { onPlay(ep) },
                        onTogglePlayed = { onTogglePlayed(ep) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EpisodeRow(
    episode: CinemaMediaWork,
    isTablet: Boolean,
    marking: Boolean,
    onPlay: () -> Unit,
    onTogglePlayed: () -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (episode.played == true) 0.78f else 1f)
            .clip(shape)
            .border(1.dp, palette.border, shape)
            .padding(if (isTablet) 10.dp else 8.dp),
        horizontalArrangement = Arrangement.spacedBy(if (isTablet) 12.dp else 8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .width(if (isTablet) 132.dp else 100.dp)
                .height(if (isTablet) 76.dp else 60.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF1C2B3A))
                .epClickable(onClick = onPlay),
            contentAlignment = Alignment.Center,
        ) {
            val model = AppConfig.fileUrl(episode.imageUrl)
            if (model != null) {
                AsyncImage(
                    model = model,
                    contentDescription = episode.displayName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text(text = "▶", color = Color.White.copy(alpha = 0.75f), fontSize = 18.sp)
            }
            val progress = episode.progressPercent
            if (progress > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth(progress.toFloat() / 100f)
                        .height(3.dp)
                        .background(palette.brand),
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = episode.episodeOnlyCode,
                    color = palette.text2,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(top = 2.dp),
                )
                Text(
                    text = episode.displayName,
                    color = palette.text,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = 20.sp,
                )
                if (episode.played == true) {
                    EpTag(text = "已看", kind = EpTagKind.Success)
                }
            }
            val meta = buildList {
                episode.runtimeText?.let { add(it) }
                episode.progressPercent.takeIf { it > 0 }?.let { add("已看 ${it.toInt()}%") }
            }
            if (meta.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    meta.forEach { line ->
                        Text(text = line, color = palette.text2, fontSize = 12.sp)
                    }
                }
            }
            if (!episode.overview.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = episode.overview.orEmpty(),
                    color = palette.text2,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                )
            }
            if (!isTablet) {
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EpButton(
                        text = "播放",
                        onClick = onPlay,
                        kind = EpButtonKind.Primary,
                        plain = true,
                        small = true,
                    )
                    EpButton(
                        text = if (episode.played == true) "取消看过" else "标记看过",
                        onClick = onTogglePlayed,
                        kind = EpButtonKind.Text,
                        small = true,
                        enabled = !marking,
                    )
                }
            }
        }
        if (isTablet) {
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                EpButton(
                    text = "播放",
                    onClick = onPlay,
                    kind = EpButtonKind.Primary,
                    plain = true,
                    small = true,
                )
                EpButton(
                    text = if (episode.played == true) "取消看过" else "标记看过",
                    onClick = onTogglePlayed,
                    kind = EpButtonKind.Text,
                    small = true,
                    enabled = !marking,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CinemaAddWishDialog(
    sourceId: String,
    sourceTitle: String,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
    onToast: (String) -> Unit,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()

    var title by remember { mutableStateOf(sourceTitle) }
    var reason by remember { mutableStateOf("") }
    var categories by remember { mutableStateOf(listOf(CINEMA_WISH_DEFAULT_CATEGORY)) }
    var categoryInput by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var titleError by remember { mutableStateOf(false) }

    fun addCategory(raw: String) {
        val value = raw.trim()
        if (value.isEmpty()) return
        if (value !in categories) categories = categories + value
        categoryInput = ""
    }

    fun save() {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) {
            titleError = true
            onToast("请填写愿望内容")
            return
        }
        if (saving) return
        saving = true
        scope.launch {
            try {
                env.api.post<Unit, CinemaWishSaveRequest>(
                    "/wish",
                    CinemaWishSaveRequest(
                        title = cleanTitle,
                        reason = reason.trim().takeIf { it.isNotEmpty() },
                        category = categories.joinToString(","),
                        sourceType = "CINEMA",
                        sourceId = sourceId,
                        sourceTitle = sourceTitle.takeIf { it.isNotBlank() },
                    ),
                )
                onSaved()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onToast(cinemaApiMessage(e, "保存失败"))
            } finally {
                saving = false
            }
        }
    }

    EpDialog(
        title = "添加愿望",
        onDismiss = onDismiss,
        width = 460.dp,
        footer = {
            EpButton(
                text = "取消",
                onClick = onDismiss,
                dialog = true,
            )
            EpButton(
                text = "保存",
                onClick = ::save,
                kind = EpButtonKind.Primary,
                dialog = true,
                loading = saving,
            )
        },
    ) {
        if (sourceTitle.isNotBlank()) {
            EpField("来源") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    EpTag(text = "放映厅", kind = EpTagKind.Info, plain = true)
                    Text(
                        text = sourceTitle,
                        color = palette.text2,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        EpField("愿望") {
            EpInput(
                value = title,
                onValueChange = {
                    title = it
                    if (titleError && it.isNotBlank()) titleError = false
                },
                placeholder = "如：全家去看一场极光",
                maxLength = 100,
                isError = titleError,
            )
        }
        EpField("理由") {
            EpInput(
                value = reason,
                onValueChange = { reason = it },
                placeholder = "为什么想实现它（可选）",
                singleLine = false,
                minHeight = 72.dp,
                maxLength = 500,
                maxLines = 4,
            )
        }
        EpField("分类") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CINEMA_WISH_CATEGORIES.forEach { cat ->
                        val selected = cat in categories
                        val shape = RoundedCornerShape(8.dp)
                        Box(
                            modifier = Modifier
                                .clip(shape)
                                .background(
                                    if (selected) palette.brand.copy(alpha = 0.14f) else Color.Transparent,
                                    shape,
                                )
                                .border(
                                    1.dp,
                                    if (selected) palette.brand else palette.border,
                                    shape,
                                )
                                .epClickable {
                                    categories = if (selected) categories - cat else categories + cat
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = if (selected) "✓ $cat" else cat,
                                color = if (selected) palette.brand else palette.text2,
                                fontSize = 12.sp,
                            )
                        }
                    }
                }
                val custom = categories.filter { it !in CINEMA_WISH_CATEGORIES }
                if (custom.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        custom.forEach { cat ->
                            val shape = RoundedCornerShape(8.dp)
                            Box(
                                modifier = Modifier
                                    .clip(shape)
                                    .background(palette.brand.copy(alpha = 0.14f), shape)
                                    .border(1.dp, palette.brand, shape)
                                    .epClickable { categories = categories - cat }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                            ) {
                                Text(text = "✓ $cat ✕", color = palette.brand, fontSize = 12.sp)
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        EpInput(
                            value = categoryInput,
                            onValueChange = { categoryInput = it },
                            placeholder = "选择或输入分类",
                            maxLength = 30,
                            onSubmit = { addCategory(categoryInput) },
                        )
                    }
                    EpButton(
                        text = "添加",
                        onClick = { addCategory(categoryInput) },
                        enabled = categoryInput.isNotBlank(),
                        small = true,
                    )
                }
            }
        }
    }
}
