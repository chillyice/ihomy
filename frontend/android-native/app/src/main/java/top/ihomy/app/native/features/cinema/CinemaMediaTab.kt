package top.ihomy.app.nativeclient.features.cinema

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.EmptyState
import top.ihomy.app.nativeclient.core.design.EpAdaptiveGrid
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpCard
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.SectionLabel
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.net.ApiClient
import kotlin.math.roundToInt

/**
 * 媒体库页签的数据与筛选状态(对应 Web Cinema.vue 的 mediaStatus/works/resume)。
 * 首次切到媒体库才拉取;未配置/未连接时只读状态,不打注定失败的内容接口。
 */
class CinemaMediaState {
    var loading by mutableStateOf(false)
        private set
    var loaded by mutableStateOf(false)
        private set
    var error by mutableStateOf(false)
        private set
    var status by mutableStateOf<CinemaMediaStatus?>(null)
        private set
    var works by mutableStateOf<List<CinemaMediaWork>>(emptyList())
        private set
    var resume by mutableStateOf<List<CinemaMediaWork>>(emptyList())
        private set

    var keyword by mutableStateOf("")
    var typeFilter by mutableStateOf("")
    var genreFilter by mutableStateOf("")
    var countryFilter by mutableStateOf("")
    var yearFilter by mutableStateOf("")

    private var requestSeq = 0

    fun reset() {
        requestSeq += 1
        loading = false
        loaded = false
        error = false
        status = null
        works = emptyList()
        resume = emptyList()
    }

    fun clearFilters() {
        keyword = ""
        typeFilter = ""
        genreFilter = ""
        countryFilter = ""
        yearFilter = ""
    }

    fun filteredWorks(): List<CinemaMediaWork> {
        val k = keyword.trim().lowercase()
        return works.filter { w ->
            if (k.isNotEmpty()) {
                val hay = "${w.name.orEmpty()} ${w.originalTitle.orEmpty()}".lowercase()
                if (!hay.contains(k)) return@filter false
            }
            if (typeFilter.isNotEmpty() && w.type != typeFilter) return@filter false
            if (genreFilter.isNotEmpty() && genreFilter !in w.genres) return@filter false
            if (countryFilter.isNotEmpty() && countryFilter !in w.countries) return@filter false
            if (yearFilter.isNotEmpty() && w.year?.toString() != yearFilter) return@filter false
            true
        }
    }

    val genreOptions: List<String>
        get() = works.flatMap { it.genres }.filter { it.isNotBlank() }.distinct().sorted()

    val countryOptions: List<String>
        get() = works.flatMap { it.countries }.filter { it.isNotBlank() }.distinct().sorted()

    val yearOptions: List<String>
        get() = works.mapNotNull { it.year }.filter { it > 0 }.distinct().sortedDescending().map { it.toString() }

    fun load(api: ApiClient, scope: CoroutineScope, loggedIn: Boolean) {
        if (!loggedIn) {
            reset()
            return
        }
        if (loading) return
        val seq = ++requestSeq
        loading = true
        error = false
        scope.launch {
            try {
                val s = api.get<CinemaMediaStatus>("/media/status")
                if (seq != requestSeq) return@launch
                status = s
                if (s.connected) {
                    val pair = coroutineScope {
                        val worksTask = async { api.get<List<CinemaMediaWork>>("/media/works") }
                        val resumeTask = async { api.get<List<CinemaMediaWork>>("/media/resume") }
                        worksTask.await() to resumeTask.await()
                    }
                    if (seq != requestSeq) return@launch
                    works = pair.first
                    resume = pair.second
                } else {
                    works = emptyList()
                    resume = emptyList()
                }
                error = false
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (seq != requestSeq) return@launch
                error = true
                works = emptyList()
                resume = emptyList()
            } finally {
                if (seq == requestSeq) {
                    loaded = true
                    loading = false
                }
            }
        }
    }
}

@Composable
private fun CinemaEmptyArtwork() {
    val dark = LocalPalette.current.isDark
    val body = if (dark) Color(0xFF202126) else Color(0xFFF0F1F4)
    val side = if (dark) Color(0xFF17181C) else Color(0xFFD8DAE1)
    val lid = if (dark) Color(0xFF2A2B33) else Color(0xFFF7F8FC)
    val fold = if (dark) Color(0xFF33353D) else Color(0xFFE5E7ED)
    Canvas(Modifier.size(160.dp)) {
        val unit = size.minDimension / 160f
        fun panel(color: Color, vararg points: Int) {
            val path = Path().apply {
                moveTo(points[0] * unit, points[1] * unit)
                for (i in 2 until points.size step 2) lineTo(points[i] * unit, points[i + 1] * unit)
                close()
            }
            drawPath(path, color)
        }
        drawOval(lid, Offset(2 * unit, 145 * unit), Size(156 * unit, 13 * unit))
        panel(fold, 4, 72, 30, 8, 118, 38, 94, 98)
        panel(lid, 30, 8, 91, 4, 118, 38)
        panel(body, 4, 72, 26, 28, 118, 38, 94, 98)
        panel(side, 6, 105, 30, 76, 136, 76, 112, 105)
        panel(body, 30, 76, 110, 76, 110, 149, 30, 149)
        panel(side, 110, 76, 140, 76, 140, 149, 110, 149)
        panel(fold, 110, 76, 140, 76, 158, 105, 127, 105)
    }
}

@Composable
private fun CinemaMediaMessage(
    title: String,
    actionText: String? = null,
    primaryAction: Boolean = false,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CinemaEmptyArtwork()
        Spacer(Modifier.height(20.dp))
        Text(title, color = LocalPalette.current.text2, fontSize = 14.sp)
        if (actionText != null && onAction != null) {
            Spacer(Modifier.height(20.dp))
            EpButton(
                text = actionText,
                onClick = onAction,
                kind = if (primaryAction) EpButtonKind.Primary else EpButtonKind.Default,
            )
        }
    }
}

/** 媒体库内容区:登录/引擎配置/启停/离线状态,继续观看与海报墙。 */
@Composable
fun CinemaMediaSection(
    state: CinemaMediaState,
    loggedIn: Boolean,
    isOwner: Boolean,
    onRefresh: () -> Unit,
    onOpenEngineSettings: () -> Unit,
    onOpenDetail: (CinemaMediaWork) -> Unit,
    onPlay: (CinemaPlaybackItem) -> Unit,
) {
    val isTablet = LocalDeviceLayout.current.isTablet
    when {
        !loggedIn -> EmptyState("登录后可以浏览家里的放映厅")
        state.status == null && !state.loaded -> LoadingState()
        state.loading && !state.loaded -> LoadingState()
        state.error && state.works.isEmpty() && state.resume.isEmpty() -> {
            CinemaMediaMessage(
                title = "暂时连不上家里的放映厅",
                actionText = "刷新",
                onAction = onRefresh,
            )
        }
        state.status?.configured != true -> {
            CinemaMediaMessage(
                title = if (isOwner) "还没有连接家里的放映厅" else "家长还没有配置放映厅",
                actionText = if (isOwner) "去配置" else null,
                primaryAction = true,
                onAction = if (isOwner) onOpenEngineSettings else null,
            )
        }
        state.status?.connected != true -> {
            CinemaMediaMessage(
                title = if (state.status?.enabled == false) "放映厅已由家长停用" else "暂时连不上家里的放映厅",
                actionText = if (isOwner) "去配置" else null,
                onAction = if (isOwner) onOpenEngineSettings else null,
            )
        }
        else -> {
            val filtered = state.filteredWorks()
            val resumeCardWidth = if (isTablet) 168.dp else 132.dp
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (state.resume.isNotEmpty()) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SectionLabel("继续观看")
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            state.resume.forEach { item ->
                                CinemaResumeCard(
                                    item = item,
                                    modifier = Modifier.width(resumeCardWidth),
                                    onClick = { onPlay(CinemaPlaybackItem.fromWork(item)) },
                                )
                            }
                        }
                    }
                }
                when {
                    filtered.isNotEmpty() -> {
                        EpAdaptiveGrid(
                            items = filtered,
                            minCellWidth = if (isTablet) 160.dp else 120.dp,
                            spacing = if (isTablet) 16.dp else 12.dp,
                        ) { work ->
                            CinemaMediaCard(
                                work = work,
                                onClick = { onOpenDetail(work) },
                                onPlay = { onPlay(CinemaPlaybackItem.fromWork(work)) },
                            )
                        }
                    }
                    state.error -> {
                        CinemaMediaMessage(
                            title = "暂时连不上家里的放映厅",
                            actionText = "刷新",
                            onAction = onRefresh,
                        )
                    }
                    else -> EmptyState("家里的媒体库里还没有作品")
                }
            }
        }
    }
}

@Composable
private fun CinemaResumeCard(
    item: CinemaMediaWork,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val progress = item.progressPercent
    val image = AppConfig.fileUrl(item.imageUrl)
    Column(
        modifier = modifier.epClickable { onClick() },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(96.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF1C2B3A)),
            contentAlignment = Alignment.Center,
        ) {
            if (image != null) {
                AsyncImage(
                    model = image,
                    contentDescription = item.displayName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().height(96.dp),
                )
            } else {
                Text(
                    text = "🎬",
                    color = Color.White.copy(alpha = 0.25f),
                    fontSize = 32.sp,
                )
            }
            if (progress > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth((progress / 100.0).toFloat().coerceIn(0f, 1f))
                        .height(3.dp)
                        .background(palette.brand),
                )
            }
        }
        Text(
            text = item.seriesName?.takeIf { it.isNotBlank() } ?: item.displayName,
            color = palette.text,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val sub = buildList {
            if (!item.seriesName.isNullOrBlank()) add(item.episodeCode)
            if (progress > 0) add("已看 ${progress.roundToInt()}%")
        }
        if (sub.isNotEmpty()) {
            Text(
                text = sub.joinToString("  "),
                color = palette.text2,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun CinemaMediaCard(
    work: CinemaMediaWork,
    onClick: () -> Unit,
    onPlay: () -> Unit,
) {
    val palette = LocalPalette.current
    val progress = work.progressPercent
    val image = AppConfig.fileUrl(work.imageUrl)
    EpCard(
        modifier = Modifier.fillMaxWidth().epClickable { onClick() },
        padding = PaddingValues(0.dp),
        radius = if (palette.isWarm) 14.dp else 10.dp,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .background(Color(0xFF1C2B3A)),
            contentAlignment = Alignment.Center,
        ) {
            if (image != null) {
                AsyncImage(
                    model = image,
                    contentDescription = work.displayName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f),
                )
            } else {
                Text(
                    text = "🎬",
                    color = Color.White.copy(alpha = 0.25f),
                    fontSize = 48.sp,
                )
            }
            // 类型徽标(左上)
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.Black.copy(alpha = 0.55f))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Text(
                    text = if (work.isSeries) "剧集" else "电影",
                    color = Color.White,
                    fontSize = 11.sp,
                )
            }
            // 剧集未看集数 / 已看勾(右上)
            val unplayed = work.unplayedCount ?: 0
            if (work.isSeries && unplayed > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.brand)
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = unplayed.toString(),
                        color = palette.brandText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            } else if (work.played == true) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF67B26B))
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = "✓",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            // 观看进度条(底部)
            if (progress > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth((progress / 100.0).toFloat().coerceIn(0f, 1f))
                        .height(3.dp)
                        .background(palette.brand),
                )
            }
            // 触屏替代 Web hover:电影直接给出播放/继续观看入口;剧集点卡片进详情选分集
            if (!work.isSeries) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.Black.copy(alpha = 0.62f))
                        .epClickable { onPlay() }
                        .padding(horizontal = 9.dp, vertical = 5.dp),
                ) {
                    Text(
                        text = if (progress > 0) "继续观看" else "播放",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = work.displayName,
                color = palette.text,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val meta = buildList {
                work.year?.let { if (it > 0) add(it.toString()) }
                work.rating?.let { if (it > 0) add("⭐ ${formatCinemaRating(it)}") }
                work.seasonCount?.let { if (it > 0) add("${it}季") }
            }
            if (meta.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    meta.forEach { part ->
                        Text(
                            text = part,
                            color = palette.text2,
                            fontSize = 12.sp,
                            maxLines = 1,
                        )
                    }
                }
            }
            if (work.genres.isNotEmpty()) {
                Text(
                    text = work.genres.take(3).joinToString(" · "),
                    color = palette.text3,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
