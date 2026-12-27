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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.features.home.RecentActivityStore
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.epClickable
import java.util.Locale

private const val CINEMA_TICKS_PER_SECOND = 10_000_000L
private const val CINEMA_TICKS_PER_MS = 10_000L
private const val CINEMA_REPORT_INTERVAL_MS = 15_000L

private class CinemaProgressReporter {
    var started: Boolean = false
    var finished: Boolean = false
    var lastReportAt: Long = 0L
}

private data class CinemaPlayRequest(
    val seq: Int,
    val burnInIdx: Int?,
    val preferredIdx: Int?,
    val atTicks: Long?,
)

internal data class CinemaSubtitleCue(
    val startMs: Long,
    val endMs: Long,
    val text: String,
)

private fun pickCinemaSubtitle(list: List<CinemaSubtitleTrack>): Int {
    val def = list.firstOrNull { it.text == true && it.isDefault == true }
    return def?.index ?: -1
}

private fun cinemaCueTime(
    h: String?,
    m: String?,
    s: String?,
    ms: String?,
): Long {
    val hh = h?.toLongOrNull() ?: 0L
    val mm = m?.toLongOrNull() ?: 0L
    val ss = s?.toLongOrNull() ?: 0L
    val frac = ms?.padEnd(3, '0')?.take(3)?.toLongOrNull() ?: 0L
    return ((hh * 3600L + mm * 60L + ss) * 1000L) + frac
}

private fun cleanCinemaSubtitleText(raw: String): String =
    raw.replace("\\N", "\n")
        .replace(Regex("\\{[^}]*\\}"), "")
        .replace(Regex("<[^>]+>"), "")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&nbsp;", " ")
        .replace("&lrm;", "")
        .replace("&rlm;", "")
        .trim()

/** 解析 WebVTT(兼容 SRT);Android MediaPlayer 没有外挂文本字幕,这里自己按时间叠在画面上。 */
internal fun parseCinemaSubtitleCues(raw: String): List<CinemaSubtitleCue> {
    if (raw.isBlank()) return emptyList()
    val normalized = raw.removePrefix("\uFEFF")
        .replace("\r\n", "\n")
        .replace('\r', '\n')
    val timeRegex = Regex(
        """(?:(?:(\d{1,3}):)?(\d{1,3}):)?(\d{1,3})[.,](\d{1,3})\s*-->\s*(?:(?:(\d{1,3}):)?(\d{1,3}):)?(\d{1,3})[.,](\d{1,3})""",
    )
    val cues = mutableListOf<CinemaSubtitleCue>()
    normalized.split(Regex("\n{2,}")).forEach { block ->
        val lines = block.lines().map { it.trimEnd() }
        if (lines.isEmpty()) return@forEach
        val first = lines.firstOrNull()?.trim().orEmpty()
        if (
            first.startsWith("WEBVTT", ignoreCase = true) ||
            first.startsWith("NOTE", ignoreCase = true) ||
            first.startsWith("STYLE", ignoreCase = true) ||
            first.startsWith("REGION", ignoreCase = true)
        ) {
            return@forEach
        }
        val timeIndex = lines.indexOfFirst { it.contains("-->") }
        if (timeIndex < 0) return@forEach
        val match = timeRegex.find(lines[timeIndex]) ?: return@forEach
        val groups = match.groupValues
        val startMs = cinemaCueTime(groups.getOrNull(1), groups.getOrNull(2), groups.getOrNull(3), groups.getOrNull(4))
        val endMs = cinemaCueTime(groups.getOrNull(5), groups.getOrNull(6), groups.getOrNull(7), groups.getOrNull(8))
        if (endMs <= startMs) return@forEach
        val text = lines.drop(timeIndex + 1)
            .joinToString("\n") { cleanCinemaSubtitleText(it) }
            .trim()
        if (text.isNotEmpty()) {
            cues += CinemaSubtitleCue(startMs, endMs, text)
        }
    }
    return cues.sortedBy { it.startMs }
}

private fun formatCinemaPlayerTime(ms: Int): String {
    val totalSec = ms.coerceAtLeast(0) / 1000
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) {
        String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    } else {
        String.format(Locale.US, "%02d:%02d", m, s)
    }
}

@Composable
private fun CinemaPlayerChip(text: String, onClick: () -> Unit) {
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

/**
 * 放映厅媒体引擎播放器(对应 Web MediaPlayer.vue):
 * 每次打开现取播放地址;直出失败回退 HLS;文本字幕抓 VTT 叠层显示、位图字幕重取转码地址;
 * 打开时续播上次位置,每 15 秒节流上报进度,播完归零并标记看过。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CinemaMediaPlayerDialog(
    item: CinemaPlaybackItem,
    workId: String?,
    onDismiss: () -> Unit,
    onPlayed: () -> Unit,
) {
    val env = LocalEnvironment.current
    val context = LocalContext.current
    val holderState = remember { mutableStateOf<SurfaceHolder?>(null) }
    val surfaceHolder = holderState.value
    val mpRef = remember { mutableStateOf<MediaPlayer?>(null) }
    val reporter = remember(item.id) { CinemaProgressReporter() }
    val playerGeneration = remember(item.id) { env.session.sessionGeneration }

    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var ready by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    var durationMs by remember { mutableIntStateOf(0) }
    var positionMs by remember { mutableIntStateOf(0) }
    var dragging by remember { mutableStateOf(false) }
    var dragPos by remember { mutableFloatStateOf(0f) }
    var fullscreen by remember { mutableStateOf(false) }

    var subtitles by remember { mutableStateOf<List<CinemaSubtitleTrack>>(emptyList()) }
    var subtitleIndex by remember { mutableIntStateOf(-1) }
    var burnIn by remember { mutableIntStateOf(-1) }
    var transcoding by remember { mutableStateOf(false) }
    var transcodeReason by remember { mutableStateOf("codec") }
    var hlsUrl by remember { mutableStateOf("") }
    var activeMode by remember { mutableStateOf("direct") }
    var activeSource by remember { mutableStateOf("") }
    var sourceKey by remember { mutableIntStateOf(0) }
    var pendingSeekMs by remember { mutableIntStateOf(0) }
    var fallbackTried by remember { mutableStateOf(false) }

    var playSeq by remember { mutableIntStateOf(0) }
    var playRequest by remember { mutableStateOf(CinemaPlayRequest(0, null, null, null)) }

    val subtitleMenuOpen = remember { mutableStateOf(false) }

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    fun reportProgress(force: Boolean) {
        if (!reporter.started || reporter.finished || failed || env.session.sessionGeneration != playerGeneration) return
        val workItemId = item.id
        if (workItemId.isBlank()) return
        val mp = mpRef.value ?: return
        val pos = runCatching { mp.currentPosition }.getOrDefault(positionMs).coerceAtLeast(0)
        val dur = runCatching { mp.duration }.getOrDefault(durationMs)
        if (dur > 0 && pos >= dur - 500) {
            reporter.finished = true
            return
        }
        val now = System.currentTimeMillis()
        if (!force && now - reporter.lastReportAt < CINEMA_REPORT_INTERVAL_MS) return
        reporter.lastReportAt = now
        val ticks = pos.toLong() * CINEMA_TICKS_PER_MS
        env.scope.launch {
            runCatching {
                env.api.post<Unit, CinemaProgressRequest>(
                    "/media/works/${Uri.encode(workItemId)}/progress",
                    CinemaProgressRequest(ticks),
                )
            }
        }
    }

    fun handleCompleted() {
        if (env.session.sessionGeneration != playerGeneration) return
        reporter.finished = true
        playing = false
        positionMs = 0
        dragPos = 0f
        runCatching { mpRef.value?.seekTo(0) }
        val targetId = item.id
        if (targetId.isBlank()) {
            onPlayed()
            return
        }
        env.scope.launch {
            try {
                env.api.post<Unit, CinemaProgressRequest>(
                    "/media/works/${Uri.encode(targetId)}/progress",
                    CinemaProgressRequest(0L, played = true),
                )
                onPlayed()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // 静默:下次进详情页会看到真实状态
            }
        }
    }

    fun handlePlayerError(player: MediaPlayer) {
        val liveMs = runCatching { player.currentPosition }.getOrDefault(0).coerceAtLeast(0)
        if (activeMode == "direct" && hlsUrl.isNotBlank() && !fallbackTried) {
            fallbackTried = true
            transcodeReason = "codec"
            transcoding = true
            pendingSeekMs = if (liveMs > 0) {
                liveMs
            } else {
                ((item.positionTicks ?: 0L) / CINEMA_TICKS_PER_MS).coerceAtLeast(0L)
                    .coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            }
            activeMode = "hls"
            activeSource = hlsUrl
            ready = false
            playing = false
            sourceKey += 1
            return
        }
        failed = true
        transcoding = false
        playing = false
        ready = false
    }

    fun requestPlay(burnInIdx: Int?, preferredIdx: Int?, atTicks: Long?) {
        playSeq += 1
        playRequest = CinemaPlayRequest(playSeq, burnInIdx, preferredIdx, atTicks)
    }

    fun changeSubtitle(value: Int) {
        val track = subtitles.firstOrNull { it.index == value }
        if (track?.burnIn == true) {
            requestPlay(value, value, null)
            return
        }
        if (burnIn >= 0) {
            requestPlay(null, value, null)
            return
        }
        subtitleIndex = value
    }

    fun togglePlay() {
        val mp = mpRef.value ?: return
        if (!ready) return
        if (playing) {
            runCatching { mp.pause() }
            playing = false
            reportProgress(force = false)
        } else {
            if (reporter.finished) {
                reporter.finished = false
                reporter.lastReportAt = 0L
                positionMs = 0
                runCatching { mp.seekTo(0) }
            }
            runCatching { mp.start() }
            playing = true
        }
    }

    // 打开与切换字幕时现取播放地址(带字幕烧录),保留当前位置
    LaunchedEffect(playRequest) {
        val req = playRequest
        if (item.id.isBlank()) {
            failed = true
            loading = false
            return@LaunchedEffect
        }
        val mp = mpRef.value
        val liveMs = mp?.let { runCatching { it.currentPosition }.getOrNull() }?.coerceAtLeast(0) ?: 0
        val fromTicks = req.atTicks ?: (
            if (liveMs > 0) liveMs.toLong() * CINEMA_TICKS_PER_MS else (item.positionTicks ?: 0L)
            )
        loading = true
        failed = false
        try {
            val query = if (req.burnInIdx != null) {
                mapOf("subtitleIndex" to req.burnInIdx.toString())
            } else {
                emptyMap()
            }
            val res = env.api.get<CinemaMediaPlayResponse>(
                "/media/works/${Uri.encode(item.id)}/play",
                query,
            )
            val list = res.subtitles
            var respMode = if (res.mode == "hls") "hls" else "direct"
            var chosen = if (respMode == "hls") {
                res.hlsUrl?.takeIf { it.isNotBlank() } ?: res.url.orEmpty()
            } else {
                res.url.orEmpty()
            }
            if (chosen.isBlank() && !res.hlsUrl.isNullOrBlank()) {
                respMode = "hls"
                chosen = res.hlsUrl.orEmpty()
            }
            if (chosen.isBlank()) throw IllegalStateException("empty play url")

            hlsUrl = res.hlsUrl.orEmpty()
            subtitles = list
            val respBurnIn = res.burnInSubtitle ?: -1
            burnIn = respBurnIn
            subtitleIndex = if (respBurnIn >= 0) respBurnIn else (req.preferredIdx ?: pickCinemaSubtitle(list))
            transcodeReason = if (respBurnIn >= 0) "subtitle" else "codec"
            transcoding = respMode == "hls"
            fallbackTried = false
            reporter.finished = false
            reporter.lastReportAt = 0L
            pendingSeekMs = (fromTicks / CINEMA_TICKS_PER_MS).coerceAtLeast(0L)
                .coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            activeMode = respMode
            activeSource = chosen
            sourceKey += 1
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
            transcoding = false
            toast("获取播放地址失败")
        } finally {
            loading = false
        }
    }

    // 准备/释放 MediaPlayer:Surface 就绪且拿到地址后创建,切源或关闭时释放
    LaunchedEffect(surfaceHolder, sourceKey, activeSource, activeMode) {
        if (surfaceHolder == null) return@LaunchedEffect
        val src = activeSource
        if (src.isBlank()) return@LaunchedEffect
        val initialSeek = pendingSeekMs.coerceAtLeast(0)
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
            mp.setDataSource(context, Uri.parse(src))
            mp.setDisplay(surfaceHolder)
            mp.setOnPreparedListener { player ->
                if (mpRef.value === player) {
                    ready = true
                    val dur = runCatching { player.duration }.getOrDefault(0).coerceAtLeast(0)
                    durationMs = dur
                    val seek = if (dur > 0) initialSeek.coerceAtMost(dur) else initialSeek
                    if (seek > 0) runCatching { player.seekTo(seek) }
                    positionMs = seek
                    playing = runCatching { player.start() }.isSuccess
                    if (playing) reporter.started = true else handlePlayerError(player)
                }
            }
            mp.setOnCompletionListener { player ->
                if (mpRef.value === player) {
                    handleCompleted()
                }
            }
            mp.setOnErrorListener { player, _, _ ->
                if (mpRef.value === player) {
                    handlePlayerError(player)
                }
                true
            }
            mp.prepareAsync()
            awaitCancellation()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            if (mpRef.value === mp) {
                failed = true
                playing = false
                ready = false
            }
        } finally {
            if (mpRef.value === mp) {
                mpRef.value = null
                playing = false
                ready = false
            }
            runCatching { mp.release() }
        }
    }

    // 播放中每 500ms 同步进度并触发节流上报
    LaunchedEffect(ready, playing) {
        while (ready && playing) {
            mpRef.value?.let { mp ->
                runCatching {
                    positionMs = mp.currentPosition.coerceAtLeast(0)
                    val d = mp.duration
                    if (d > 0) durationMs = d
                }
                reportProgress(force = false)
            }
            delay(500)
        }
    }

    // 文本字幕抓取:signature URL 与海报同款免登录中转
    val activeTrack = if (burnIn < 0) {
        subtitles.firstOrNull {
            it.index == subtitleIndex && it.text == true && it.burnIn != true && !it.url.isNullOrBlank()
        }
    } else {
        null
    }
    var cues by remember { mutableStateOf<List<CinemaSubtitleCue>>(emptyList()) }
    LaunchedEffect(activeTrack?.index, activeTrack?.url, burnIn) {
        if (activeTrack == null) {
            cues = emptyList()
            return@LaunchedEffect
        }
        val raw = activeTrack.url.orEmpty()
        val url = AppConfig.fileUrl(raw) ?: raw
        if (url.isBlank()) {
            cues = emptyList()
            return@LaunchedEffect
        }
        try {
            val text = withContext(Dispatchers.IO) {
                val request = Request.Builder().url(url).get().build()
                env.imageOkHttpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) "" else response.body?.string().orEmpty()
                }
            }
            cues = parseCinemaSubtitleCues(text)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            cues = emptyList()
        }
    }
    val activeCue = if (burnIn < 0 && ready) {
        cues.firstOrNull { positionMs >= it.startMs && positionMs <= it.endMs }
    } else {
        null
    }

    // 关闭时把最终位置补报一次(Web onBeforeUnmount / modelValue false)
    DisposableEffect(item.id) {
        onDispose {
            reportProgress(force = true)
            if (reporter.started) {
                val series = item.seriesName?.takeIf { it.isNotBlank() }
                RecentActivityStore.record(
                    context, env, playerGeneration, "CINEMA",
                    id = workId ?: item.seriesId ?: item.id,
                    title = series ?: item.displayName,
                    episodeId = series?.let { item.id },
                    episodeCode = series?.let { item.episodeCode },
                )
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
        ) {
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
                                if (holderState.value === h) {
                                    mpRef.value?.let { mp ->
                                        runCatching { mp.currentPosition }.getOrNull()
                                            ?.takeIf { it > 0 }
                                            ?.let { pendingSeekMs = it }
                                    }
                                    holderState.value = null
                                }
                            }
                        })
                    }
                },
                modifier = if (fullscreen) {
                    Modifier.fillMaxSize()
                } else {
                    Modifier
                        .align(Alignment.Center)
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                },
            )

            // 外挂文本字幕(按时间叠在画面上)
            if (activeCue != null) {
                if (fullscreen) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(start = 24.dp, end = 24.dp, bottom = 112.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        SubtitleCueBox(text = activeCue.text)
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        SubtitleCueBox(text = activeCue.text)
                    }
                }
            }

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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.titleText,
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val foot = if (!item.seriesName.isNullOrBlank()) {
                        val code = if (item.seasonNumber != null) item.episodeCode else ""
                        if (code.isNotEmpty()) "${item.seriesName} · $code" else item.seriesName.orEmpty()
                    } else {
                        item.displayName
                    }
                    if (foot.isNotBlank() && foot != item.titleText) {
                        Text(
                            text = foot,
                            color = Color.White.copy(alpha = 0.65f),
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                CinemaPlayerChip(text = "关闭", onClick = onDismiss)
            }

            // 加载/错误遮罩
            if (failed) {
                Column(
                    modifier = Modifier.align(Alignment.Center).padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "获取播放地址失败",
                        color = Color.White,
                        fontSize = 15.sp,
                        textAlign = TextAlign.Center,
                    )
                    CinemaPlayerChip(
                        text = "重试",
                        onClick = {
                            requestPlay(
                                burnInIdx = if (burnIn >= 0) burnIn else null,
                                preferredIdx = subtitleIndex.takeIf { it >= 0 },
                                atTicks = null,
                            )
                        },
                    )
                }
            } else if (loading || !ready) {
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

            // 底部字幕/警告/进度控制条
            val showBar = ready || activeSource.isNotBlank() || subtitles.isNotEmpty()
            if (showBar) {
                val maxMs = durationMs.coerceAtLeast(1)
                val sliderMax = maxMs.toFloat()
                val sliderValue = (if (dragging) dragPos else positionMs.toFloat()).coerceIn(0f, sliderMax)
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.58f))
                        .navigationBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (subtitles.isNotEmpty() || transcoding || failed) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (subtitles.isNotEmpty()) {
                                val selectedLabel = if (subtitleIndex < 0) {
                                    "关闭字幕"
                                } else {
                                    cinemaSubtitleLabel(subtitles.firstOrNull { it.index == subtitleIndex })
                                }
                                Box {
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(Color.White.copy(alpha = 0.14f))
                                            .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(8.dp))
                                            .epClickable { subtitleMenuOpen.value = true }
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = "字幕：$selectedLabel",
                                            color = Color.White,
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.widthIn(max = 220.dp),
                                        )
                                        Text(text = "▾", color = Color.White.copy(alpha = 0.75f), fontSize = 11.sp)
                                    }
                                    DropdownMenu(
                                        expanded = subtitleMenuOpen.value,
                                        onDismissRequest = { subtitleMenuOpen.value = false },
                                    ) {
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = if (subtitleIndex < 0) "✓ 关闭字幕" else "关闭字幕",
                                                    fontWeight = if (subtitleIndex < 0) FontWeight.SemiBold else FontWeight.Normal,
                                                )
                                            },
                                            onClick = {
                                                subtitleMenuOpen.value = false
                                                changeSubtitle(-1)
                                            },
                                        )
                                        subtitles.forEach { track ->
                                            val label = cinemaSubtitleLabel(track)
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        text = if (subtitleIndex == track.index) "✓ $label" else label,
                                                        fontWeight = if (subtitleIndex == track.index) FontWeight.SemiBold else FontWeight.Normal,
                                                    )
                                                },
                                                onClick = {
                                                    subtitleMenuOpen.value = false
                                                    changeSubtitle(track.index)
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                            val warning = when {
                                transcoding && transcodeReason == "subtitle" ->
                                    "这个字幕需要转码后烧进画面,已改用媒体服务器转码播放"
                                transcoding ->
                                    "这个片源的格式浏览器放不了,已改用媒体服务器转码播放"
                                failed -> "获取播放地址失败"
                                else -> null
                            }
                            if (warning != null) {
                                Text(
                                    text = warning,
                                    color = Color.White.copy(alpha = 0.78f),
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(top = 6.dp),
                                )
                            }
                        }
                    }
                    if (ready) {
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
                                if (durationMs > 0 && seekToMs < durationMs - 500) {
                                    reporter.finished = false
                                }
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
                            CinemaPlayerChip(
                                text = if (playing) "暂停" else "播放",
                                onClick = { togglePlay() },
                            )
                            Text(
                                text = "${formatCinemaPlayerTime(if (dragging) dragPos.toInt() else positionMs)} / ${formatCinemaPlayerTime(durationMs)}",
                                color = Color.White,
                                fontSize = 12.sp,
                                modifier = Modifier.weight(1f),
                            )
                            CinemaPlayerChip(
                                text = if (fullscreen) "退出全屏" else "全屏",
                                onClick = { fullscreen = !fullscreen },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SubtitleCueBox(text: String) {
    Text(
        text = text,
        color = Color.White,
        fontSize = 16.sp,
        lineHeight = 23.sp,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Color.Black.copy(alpha = 0.58f))
            .padding(horizontal = 10.dp, vertical = 5.dp),
    )
}

/**
 * 视频库影片播放弹窗:每次点击卡片现取 /video/{id}/play-url,失败 toast「获取播放地址失败」。
 * 本地视频 URL 的鉴权沿用 existing PlaybackDialog(带 Bearer 头)。
 */
@Composable
fun CinemaVideoPlayerDialog(
    video: VideoItem,
    onDismiss: () -> Unit,
) {
    val env = LocalEnvironment.current
    val context = LocalContext.current

    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var playUrl by remember { mutableStateOf<String?>(null) }
    var retryKey by remember { mutableIntStateOf(0) }

    LaunchedEffect(video.id, retryKey) {
        loading = true
        failed = false
        playUrl = null
        try {
            val res = env.api.get<PlayUrlResponse>("/video/${video.id}/play-url")
            val raw = res.url.trim()
            val resolved = if (raw.isEmpty()) null else AppConfig.fileUrl(raw)?.takeIf { it.isNotBlank() } ?: raw
            if (resolved.isNullOrBlank()) {
                failed = true
                Toast.makeText(context, "获取播放地址失败", Toast.LENGTH_SHORT).show()
            } else {
                playUrl = resolved
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
            playUrl = null
            Toast.makeText(context, "获取播放地址失败", Toast.LENGTH_SHORT).show()
        } finally {
            loading = false
        }
    }

    val resolvedUrl = playUrl
    if (resolvedUrl != null) {
        PlaybackDialog(
            url = resolvedUrl,
            title = video.title.ifBlank { "视频" },
            onDismiss = onDismiss,
        )
        return
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
        ) {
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
                    text = video.title.ifBlank { "视频" },
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                CinemaPlayerChip(text = "关闭", onClick = onDismiss)
            }
            if (loading) {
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
            } else if (failed) {
                Column(
                    modifier = Modifier.align(Alignment.Center).padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(text = "获取播放地址失败", color = Color.White, fontSize = 15.sp)
                    CinemaPlayerChip(text = "重试", onClick = { retryKey++ })
                }
            }
        }
    }
}
