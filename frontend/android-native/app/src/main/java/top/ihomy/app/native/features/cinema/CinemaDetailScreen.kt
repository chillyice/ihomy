package top.ihomy.app.nativeclient.features.cinema

import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.widget.Toast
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.EmptyState
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpCard
import top.ihomy.app.nativeclient.core.design.EpScaffold
import top.ihomy.app.nativeclient.core.design.ErrorState
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.epClickable
import java.util.Locale

/**
 * 放映厅详情入口(对应 Web /cinema/:itemId -> CinemaDetail.vue)。
 * 媒体服务器作品使用字符串 ID,展示媒体库详情与播放;为兼容旧数据/本地视频深链,
 * 数字 ID 先探测媒体作品,不存在时退回本地视频详情。
 */
@Composable
fun CinemaDetailScreen(
    itemId: Long,
    onBack: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
) {
    val env = LocalEnvironment.current
    val loggedIn = env.session.isLoggedIn
    var mode by remember(itemId, loggedIn) {
        mutableStateOf<String?>(if (!loggedIn) "media" else null)
    }
    LaunchedEffect(itemId, loggedIn) {
        if (!loggedIn) {
            mode = "media"
            return@LaunchedEffect
        }
        val found = try {
            env.api.get<CinemaMediaWork>("/media/works/$itemId")
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
        mode = if (found) "media" else "video"
    }
    when (mode) {
        "media" -> CinemaMediaDetailDialog(
            itemId = itemId.toString(),
            onBack = onBack,
            onOpenWeb = onOpenWeb,
        )
        "video" -> LegacyCinemaVideoDetailScreen(
            itemId = itemId,
            onBack = onBack,
            onOpenWeb = onOpenWeb,
        )
        else -> EpScaffold(
            title = "作品详情",
            onBack = onBack,
            onOpenWeb = onOpenWeb,
            webPath = "/cinema/$itemId",
        ) {
            LoadingState()
        }
    }
}

/**
 * 本地视频详情(兼容旧深链与 /video/{id}/play-url 直链):
 * 读取 /video/list 定位影片,展示元数据并播放。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LegacyCinemaVideoDetailScreen(
    itemId: Long,
    onBack: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isTablet = LocalDeviceLayout.current.isTablet
    val loggedIn = env.session.isLoggedIn

    var loading by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf(false) }
    var item by remember { mutableStateOf<VideoItem?>(null) }
    var refreshKey by remember { mutableIntStateOf(0) }

    var playLoading by remember { mutableStateOf(false) }
    var playUrl by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(itemId, refreshKey, loggedIn) {
        if (!loggedIn) {
            item = null
            loading = false
            loadError = false
            return@LaunchedEffect
        }
        loading = true
        loadError = false
        try {
            val list = env.api.get<List<VideoItem>>("/video/list")
            item = list.firstOrNull { it.id == itemId }
        } catch (_: Exception) {
            item = null
            loadError = true
        } finally {
            loading = false
        }
    }

    fun play() {
        val target = item ?: return
        if (playLoading) return
        playLoading = true
        scope.launch {
            try {
                val res = env.api.get<PlayUrlResponse>("/video/${target.id}/play-url")
                val raw = res.url.trim()
                val resolved = if (raw.isEmpty()) null else AppConfig.fileUrl(raw)?.takeIf { it.isNotBlank() } ?: raw
                if (resolved.isNullOrBlank()) {
                    Toast.makeText(context, "获取播放地址失败", Toast.LENGTH_SHORT).show()
                } else {
                    playUrl = resolved
                }
            } catch (_: Exception) {
                Toast.makeText(context, "获取播放地址失败", Toast.LENGTH_SHORT).show()
            } finally {
                playLoading = false
            }
        }
    }

    EpScaffold(
        title = item?.title ?: "放映厅",
        onBack = onBack,
        onOpenWeb = onOpenWeb,
        webPath = "/cinema/$itemId",
        onRefresh = { refreshKey++ },
    ) {
        when {
            !loggedIn -> {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "登录后可以浏览家里的放映厅",
                        color = palette.text2,
                        fontSize = 14.sp,
                    )
                    Spacer(Modifier.height(14.dp))
                    EpButton(
                        text = "去登录",
                        onClick = { onOpenWeb("/login?redirect=/cinema/$itemId", "登录") },
                        kind = EpButtonKind.Primary,
                    )
                }
            }
            loading && item == null -> LoadingState()
            loadError && item == null -> ErrorState(message = "加载失败", onRetry = { refreshKey++ })
            item == null -> EmptyState("作品不存在或已下架")
            else -> {
                val v = item!!
                val poster = AppConfig.fileUrl(v.poster)
                val genres = splitGenres(v.genres)
                val facts = buildList {
                    v.rating?.let { add("⭐ ${formatCinemaRating(it)}") }
                    add(cinemaTypeLabel(v.mediaType))
                    v.region?.takeIf { it.isNotBlank() }?.let { add(it) }
                    v.language?.takeIf { it.isNotBlank() }?.let { add(it) }
                    if (v.mediaType == "series") {
                        add("${v.episodes ?: "?"}集")
                    } else if ((v.duration ?: 0) > 0) {
                        add("${v.duration}分钟")
                    }
                }
                val credits = buildList {
                    v.director?.takeIf { it.isNotBlank() }?.let { add("导演:$it") }
                    v.actors?.takeIf { it.isNotBlank() }?.let { add("主演:$it") }
                }

                EpCard(
                    modifier = Modifier.fillMaxWidth(),
                    padding = PaddingValues(20.dp),
                ) {
                    if (isTablet) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(24.dp),
                        ) {
                            PosterBox(
                                poster = poster,
                                title = v.title,
                                modifier = Modifier.width(220.dp).height(330.dp),
                            )
                            DetailMeta(
                                video = v,
                                genres = genres,
                                facts = facts,
                                credits = credits,
                                playLoading = playLoading,
                                onPlay = { play() },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    } else {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            PosterBox(
                                poster = poster,
                                title = v.title,
                                modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f),
                            )
                            Spacer(Modifier.height(16.dp))
                            DetailMeta(
                                video = v,
                                genres = genres,
                                facts = facts,
                                credits = credits,
                                playLoading = playLoading,
                                onPlay = { play() },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    playUrl?.let { url ->
        PlaybackDialog(
            url = url,
            title = item?.title.orEmpty(),
            onDismiss = { playUrl = null },
        )
    }
}

@Composable
private fun PosterBox(
    poster: String?,
    title: String,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(Color(0xFF1C2B3A)),
        contentAlignment = Alignment.Center,
    ) {
        if (poster != null) {
            AsyncImage(
                model = poster,
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                text = "🎬",
                color = Color.White.copy(alpha = 0.25f),
                fontSize = 54.sp,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailMeta(
    video: VideoItem,
    genres: List<String>,
    facts: List<String>,
    credits: List<String>,
    playLoading: Boolean,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = video.title,
                color = palette.text,
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold,
            )
            video.year?.let { year ->
                Text(
                    text = year.toString(),
                    color = palette.text2,
                    fontSize = 15.sp,
                )
            }
            sharedFromLabel(video.sharedFrom)?.let { label ->
                Text(
                    text = label,
                    color = palette.brand,
                    fontSize = 13.sp,
                )
            }
        }
        if (!video.originalTitle.isNullOrBlank()) {
            Text(
                text = video.originalTitle,
                color = palette.text2,
                fontSize = 13.sp,
            )
        }
        if (facts.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                facts.forEach { fact ->
                    Text(text = fact, color = palette.text2, fontSize = 13.sp)
                }
            }
        }
        if (genres.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                genres.forEach { g ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.accent.copy(alpha = 0.08f))
                            .padding(horizontal = 8.dp, vertical = 1.dp),
                    ) {
                        Text(text = "#$g", color = palette.accent, fontSize = 12.sp)
                    }
                }
            }
        }
        if (credits.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                credits.forEach { line ->
                    Text(text = line, color = palette.text2, fontSize = 13.sp)
                }
            }
        }
        if (!video.intro.isNullOrBlank()) {
            Text(
                text = video.intro,
                color = palette.text,
                fontSize = 14.sp,
                lineHeight = 24.sp,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            EpButton(
                text = "播放",
                onClick = onPlay,
                kind = EpButtonKind.Primary,
                loading = playLoading,
            )
        }
    }
}

// ---------- 播放器(MediaPlayer + SurfaceView,无新增依赖) ----------

@Composable
internal fun PlaybackDialog(
    url: String,
    title: String,
    onDismiss: () -> Unit,
) {
    val env = LocalEnvironment.current
    val context = LocalContext.current

    var token by remember { mutableStateOf<String?>(null) }
    var tokenReady by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        token = runCatching { env.session.validAccessToken() }.getOrNull()
        tokenReady = true
    }

    val holderState = remember { mutableStateOf<SurfaceHolder?>(null) }
    val surfaceHolder = holderState.value
    val mpRef = remember { mutableStateOf<MediaPlayer?>(null) }

    var ready by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    var durationMs by remember { mutableIntStateOf(0) }
    var positionMs by remember { mutableIntStateOf(0) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var retryKey by remember { mutableIntStateOf(0) }
    var dragging by remember { mutableStateOf(false) }
    var dragPos by remember { mutableFloatStateOf(0f) }
    var fullscreen by remember { mutableStateOf(false) }

    // 准备/释放播放器:Surface 就绪且 token 判定完成后创建,key 变化或弹窗关闭时释放
    LaunchedEffect(surfaceHolder, url, retryKey, tokenReady, token) {
        if (surfaceHolder == null || !tokenReady) return@LaunchedEffect
        errorMessage = null
        ready = false
        playing = false
        durationMs = 0
        positionMs = 0
        dragging = false
        dragPos = 0f

        val mp = MediaPlayer()
        mpRef.value = mp
        try {
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                    .build(),
            )
            val headers: Map<String, String> = if (!token.isNullOrBlank() && AppConfig.isSiteUrl(url)) {
                mapOf("Authorization" to "Bearer ${token.orEmpty()}")
            } else {
                emptyMap()
            }
            mp.setDataSource(context, Uri.parse(url), headers)
            mp.setDisplay(surfaceHolder)
            mp.setOnPreparedListener { player ->
                ready = true
                durationMs = player.duration.coerceAtLeast(0)
                positionMs = 0
                runCatching { player.start() }
                playing = true
            }
            mp.setOnCompletionListener { player ->
                playing = false
                positionMs = 0
                runCatching { player.seekTo(0) }
            }
            mp.setOnErrorListener { _, _, _ ->
                errorMessage = "播放失败"
                playing = false
                ready = false
                true
            }
            mp.prepareAsync()
            awaitCancellation()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            errorMessage = "播放失败"
            playing = false
            ready = false
        } finally {
            if (mpRef.value === mp) mpRef.value = null
            playing = false
            ready = false
            runCatching { mp.release() }
        }
    }

    // 播放中每 500ms 同步一次进度
    LaunchedEffect(ready, playing) {
        while (ready && playing) {
            mpRef.value?.let { mp ->
                runCatching {
                    positionMs = mp.currentPosition.coerceAtLeast(0)
                    val d = mp.duration
                    if (d > 0) durationMs = d
                }
            }
            delay(500)
        }
    }

    fun togglePlay() {
        val mp = mpRef.value ?: return
        if (!ready) return
        if (playing) {
            runCatching { mp.pause() }
            playing = false
        } else {
            runCatching { mp.start() }
            playing = true
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
        ) {
            val surfaceModifier = if (fullscreen) {
                Modifier.fillMaxSize()
            } else {
                Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
            }
            AndroidView(
                factory = { ctx ->
                    SurfaceView(ctx).apply {
                        keepScreenOn = true
                        holder.addCallback(object : SurfaceHolder.Callback {
                            override fun surfaceCreated(h: SurfaceHolder) {
                                holderState.value = h
                            }

                            override fun surfaceChanged(h: SurfaceHolder, format: Int, w: Int, hgt: Int) = Unit

                            override fun surfaceDestroyed(h: SurfaceHolder) {
                                if (holderState.value === h) holderState.value = null
                            }
                        })
                    }
                },
                modifier = surfaceModifier,
            )

            // 顶部标题栏
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.45f))
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = title,
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                PlayerChip(text = "关闭", onClick = onDismiss)
            }

            // 加载/错误遮罩
            if (errorMessage != null) {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(text = errorMessage.orEmpty(), color = Color.White, fontSize = 15.sp)
                    PlayerChip(text = "重试", onClick = { retryKey++ })
                }
            } else if (!ready) {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(28.dp),
                    )
                    Text(text = "加载中…", color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp)
                }
            }

            // 底部控制条
            if (ready) {
                val maxMs = durationMs.coerceAtLeast(1)
                val sliderMax = maxMs.toFloat()
                val sliderValue = (if (dragging) dragPos else positionMs.toFloat()).coerceIn(0f, sliderMax)
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.55f))
                        .navigationBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Slider(
                        value = sliderValue,
                        onValueChange = { value ->
                            dragging = true
                            dragPos = value
                        },
                        onValueChangeFinished = {
                            val seekToMs = dragPos.toInt().coerceIn(0, maxMs)
                            runCatching { mpRef.value?.seekTo(seekToMs) }
                            positionMs = seekToMs
                            dragging = false
                        },
                        valueRange = 0f..sliderMax,
                        colors = SliderDefaults.colors(
                            thumbColor = Color.White,
                            activeTrackColor = Color.White,
                            inactiveTrackColor = Color.White.copy(alpha = 0.3f),
                        ),
                        modifier = Modifier.fillMaxWidth().height(28.dp),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        PlayerChip(text = if (playing) "暂停" else "播放", onClick = { togglePlay() })
                        Text(
                            text = "${formatPlayerTime(if (dragging) dragPos.toInt() else positionMs)} / ${formatPlayerTime(durationMs)}",
                            color = Color.White,
                            fontSize = 12.sp,
                            modifier = Modifier.weight(1f),
                        )
                        PlayerChip(
                            text = if (fullscreen) "退出全屏" else "全屏",
                            onClick = { fullscreen = !fullscreen },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerChip(text: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color.White.copy(alpha = 0.16f))
            .border(1.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(8.dp))
            .epClickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

private fun formatPlayerTime(ms: Int): String {
    val totalSec = (ms.coerceAtLeast(0) / 1000)
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) {
        String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    } else {
        String.format(Locale.US, "%02d:%02d", m, s)
    }
}
