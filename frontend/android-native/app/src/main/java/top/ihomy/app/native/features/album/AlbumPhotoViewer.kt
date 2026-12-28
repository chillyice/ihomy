package top.ihomy.app.nativeclient.features.album

import android.net.Uri
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpGlyph
import top.ihomy.app.nativeclient.core.design.EpGlyphIcon
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.WebGlyph
import top.ihomy.app.nativeclient.core.design.WebGlyphIcon
import top.ihomy.app.nativeclient.core.design.epClickable
import kotlin.math.abs

/**
 * 全屏照片查看器:1:1 移植 frontend/src/components/PhotoViewer.vue。
 * 顶栏序号/速度(3s/5s/8s)/分享原图/复制分享链接/分享到聊天室/删除/下载/幻灯片/关闭,
 * 进度条、左右循环箭头、触摸滑动切图(双指不切图)、底部元信息与缩略图条、LIVE 实况播放、
 * 图片加载中/失败重试。删除确认与落库由宿主页回调处理。
 */
@Composable
internal fun AlbumPhotoViewer(
    photos: List<PhotoRow>,
    initialIndex: Int,
    shareBase: String,
    loggedIn: Boolean,
    canDeleteOf: ((PhotoRow) -> Boolean)?,
    onClose: () -> Unit,
    onDelete: (PhotoRow) -> Unit,
    onShareToChat: (PhotoRow) -> Unit,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    if (photos.isEmpty()) {
        LaunchedEffect(Unit) { onClose() }
        return
    }

    var index by remember { mutableIntStateOf(initialIndex.coerceIn(0, photos.lastIndex)) }
    var playing by remember { mutableStateOf(false) }
    var speed by remember { mutableIntStateOf(5) }
    var livePlaying by remember { mutableStateOf(false) }
    var imgLoading by remember { mutableStateOf(false) }
    var imgFailed by remember { mutableStateOf(false) }
    var retryKey by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(photos.size) {
        if (photos.isEmpty()) {
            onClose()
        } else if (index > photos.lastIndex) {
            index = photos.lastIndex
        }
    }
    // 切图重置实况播放与加载态
    LaunchedEffect(index, photos.size) {
        livePlaying = false
    }

    val current = photos.getOrNull(index) ?: photos.first()
    val photoUrl = originalPhotoUrl(current.url)
    val liveVideoUrl = originalPhotoUrl(current.liveVideoUrl)

    LaunchedEffect(current.id, photoUrl) {
        retryKey = 0
        imgFailed = photoUrl == null
        imgLoading = photoUrl != null
    }

    fun next() {
        if (photos.size <= 1) return
        index = (index + 1) % photos.size
    }

    fun prev() {
        if (photos.size <= 1) return
        index = (index - 1 + photos.size) % photos.size
    }

    fun goTo(target: Int) {
        if (target == index || target !in photos.indices) return
        index = target
    }

    fun stopPlay() {
        playing = false
    }

    fun closeViewer() {
        playing = false
        livePlaying = false
        onClose()
    }

    // 幻灯片定时切图;speed 改变或暂停时重启定时器(对齐 Web watch(speed) 重启)
    LaunchedEffect(playing, speed) {
        if (!playing || photos.size < 2) return@LaunchedEffect
        while (true) {
            delay(speed * 1000L)
            next()
        }
    }

    // 进度条按 speed 走满
    var progress by remember { mutableStateOf(0f) }
    LaunchedEffect(playing, speed, index) {
        progress = 0f
        if (!playing) return@LaunchedEffect
        val total = speed * 1000L
        val start = System.currentTimeMillis()
        while (playing) {
            val elapsed = System.currentTimeMillis() - start
            progress = (elapsed.toFloat() / total.toFloat()).coerceIn(0f, 1f)
            if (elapsed >= total) break
            delay(50)
        }
    }

    val canDeleteCurrent = loggedIn && current.id > 0L && canDeleteOf?.invoke(current) == true
    val share = photoShareDestination(shareBase, current)
    val hasMeta = current.title?.isNotBlank() == true ||
        current.description?.isNotBlank() == true ||
        current.uploaderName?.isNotBlank() == true ||
        current.location?.isNotBlank() == true ||
        current.takenAt?.isNotBlank() == true

    val thumbState = rememberLazyListState()
    LaunchedEffect(index) {
        if (photos.size > 1) {
            val target = (index - 2).coerceIn(0, photos.lastIndex)
            thumbState.animateScrollToItem(target)
        }
    }

    Dialog(
        onDismissRequest = { closeViewer() },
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
            // ---------- 照片舞台(点击空白处关闭 + 触摸滑动切图) ----------
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(index, photos.size) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            var multi = false
                            var dragging = false
                            var totalDx = 0f
                            while (true) {
                                val event = awaitPointerEvent()
                                val pressed = event.changes.filter { it.pressed }
                                if (pressed.size > 1) multi = true
                                if (pressed.isEmpty()) break
                                if (!multi) {
                                    val tracked = pressed.firstOrNull { it.id == down.id }
                                    if (tracked == null) {
                                        multi = true
                                    } else {
                                        totalDx = tracked.position.x - down.position.x
                                        if (!dragging && abs(totalDx) > viewConfiguration.touchSlop) dragging = true
                                        if (dragging) tracked.consume()
                                    }
                                }
                            }
                            // 双指捏合或放大状态不触发切图;阈值 50dp(对应 Web 50px)
                            if (!multi && abs(totalDx) > 50.dp.toPx()) {
                                if (totalDx < 0f) next() else prev()
                            }
                        }
                    }
                    .epClickable { closeViewer() },
                contentAlignment = Alignment.Center,
            ) {
                if (livePlaying && liveVideoUrl != null) {
                    LiveVideoSurface(
                        url = liveVideoUrl,
                        token = env.session.accessTokenSnapshot(),
                        modifier = Modifier.fillMaxSize(),
                    )
                } else if (photoUrl != null) {
                    val model: Any = remember(photoUrl, retryKey) {
                        if (retryKey == 0) {
                            photoUrl
                        } else {
                            ImageRequest.Builder(context)
                                .data(photoUrl)
                                .memoryCachePolicy(CachePolicy.DISABLED)
                                .build()
                        }
                    }
                    AsyncImage(
                        model = model,
                        contentDescription = current.title ?: current.description ?: "",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                        onLoading = {
                            imgLoading = true
                            imgFailed = false
                        },
                        onSuccess = {
                            imgLoading = false
                            imgFailed = false
                        },
                        onError = {
                            imgLoading = false
                            imgFailed = true
                            // 播放中图片加载失败停止幻灯片(对齐 Web settleImage)
                            playing = false
                        },
                    )
                }

                if (current.liveVideoUrl?.isNotBlank() == true && !livePlaying) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 16.dp, bottom = 24.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(Color.Black.copy(alpha = 0.55f))
                            .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(20.dp))
                            .semantics { contentDescription = "播放实况照片" }
                            .epClickable {
                                imgLoading = false
                                imgFailed = false
                                livePlaying = true
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFFF5A5F)),
                        )
                        Text(text = "LIVE", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }

                if (imgLoading && !(livePlaying && liveVideoUrl != null)) {
                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp)
                } else if (imgFailed && !(livePlaying && liveVideoUrl != null)) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(24.dp),
                    ) {
                        Text(text = AlbumText.LOAD_FAILED, color = Color.White.copy(alpha = 0.88f), fontSize = 14.sp)
                        if (photoUrl != null) {
                            EpButton(
                                text = AlbumText.RETRY,
                                onClick = {
                                    imgFailed = false
                                    imgLoading = true
                                    retryKey++
                                },
                                small = true,
                                kind = EpButtonKind.Default,
                            )
                        }
                    }
                }
            }

            // ---------- 顶部信息栏 ----------
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.Black.copy(alpha = 0.42f))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(text = "${index + 1}", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text(text = " / ${photos.size}", color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp)
                }
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
                ) {
                    if (playing) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.Black.copy(alpha = 0.42f))
                                .padding(2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            listOf(3 to "3s", 5 to "5s", 8 to "8s").forEach { (value, label) ->
                                val active = speed == value
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (active) Color.White.copy(alpha = 0.22f) else Color.Transparent)
                                        .epClickable { speed = value }
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = label,
                                        color = if (active) Color.White else Color.White.copy(alpha = 0.65f),
                                        fontSize = 11.sp,
                                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                    )
                                }
                            }
                        }
                    }
                    if (loggedIn && !playing) {
                        top.ihomy.app.nativeclient.features.settings.ContentReportButton("PHOTO", current.id, current.authorId, onDark = true)
                    }
                    if (loggedIn && !current.url.isBlank()) {
                        ViewerIconButton(
                            title = "分享",
                            onClick = {
                                if (busy) return@ViewerIconButton
                                busy = true
                                scope.launch {
                                    val ok = sharePhotoFile(
                                        context,
                                        env,
                                        photoUrl.orEmpty(),
                                        current.title ?: current.description ?: AlbumText.PHOTO_FALLBACK_NAME,
                                    )
                                    if (!ok) toast(context, AlbumText.SHARE_FAILED)
                                    busy = false
                                }
                            },
                        ) {
                            Text(text = "⤴", color = Color.White, fontSize = 17.sp)
                        }
                    }
                    if (share?.publicLink != null) {
                        ViewerIconButton(
                            title = "复制分享链接",
                            onClick = {
                                val ok = copyToClipboard(context, share.publicLink)
                                toast(context, if (ok) AlbumText.LINK_COPIED else AlbumText.COPY_FAILED)
                            },
                        ) {
                            EpGlyphIcon(EpGlyph.DocumentCopy, tint = Color.White, size = 16.dp)
                        }
                    }
                    if (share != null && loggedIn) {
                        ViewerIconButton(
                            title = "分享到聊天室",
                            onClick = { onShareToChat(current) },
                        ) {
                            Text(text = "💬", color = Color.White, fontSize = 15.sp)
                        }
                    }
                    if (canDeleteCurrent) {
                        ViewerIconButton(
                            title = AlbumText.DELETE,
                            onClick = { onDelete(current) },
                            danger = true,
                        ) {
                            EpGlyphIcon(EpGlyph.Delete, tint = Color(0xFFFF8A8A), size = 17.dp)
                        }
                    }
                    ViewerIconButton(
                        title = "下载照片",
                        onClick = {
                            if (busy || photoUrl == null) return@ViewerIconButton
                            busy = true
                            scope.launch {
                                val name = downloadFileName(
                                    photoUrl,
                                    current.title?.takeIf { it.isNotBlank() } ?: "photo_${current.id}.jpg",
                                )
                                val ok = downloadPhotoToDownloads(context, env, photoUrl, name)
                                toast(context, if (ok) "已保存到下载目录" else "下载失败")
                                busy = false
                            }
                        },
                    ) {
                        Text(text = "⬇", color = Color.White, fontSize = 17.sp)
                    }
                    if (photos.size > 1) {
                        ViewerIconButton(
                            title = if (playing) "暂停幻灯片" else "播放幻灯片",
                            onClick = {
                                playing = !playing
                                if (playing) livePlaying = false
                            },
                        ) {
                            Text(
                                text = if (playing) "⏸" else "▶",
                                color = Color.White,
                                fontSize = 17.sp,
                            )
                        }
                    }
                    ViewerIconButton(
                        title = AlbumText.CLOSE,
                        onClick = { closeViewer() },
                    ) {
                        Text(text = "✕", color = Color.White, fontSize = 17.sp)
                    }
                }
            }

            // ---------- 播放进度条 ----------
            if (playing) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(top = 56.dp, start = 12.dp, end = 12.dp)
                        .height(2.dp)
                        .clip(RoundedCornerShape(1.dp))
                        .background(Color.White.copy(alpha = 0.22f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress.coerceIn(0f, 1f))
                            .height(2.dp)
                            .background(Color.White),
                    )
                }
            }

            // ---------- 左右导航(首尾循环) ----------
            if (photos.size > 1) {
                ViewerNavButton(
                    glyph = EpGlyph.ArrowLeft,
                    title = "上一张",
                    onClick = { prev() },
                    modifier = Modifier.align(Alignment.CenterStart).padding(start = 6.dp),
                )
                ViewerNavButton(
                    glyph = EpGlyph.ArrowRight,
                    title = "下一张",
                    onClick = { next() },
                    modifier = Modifier.align(Alignment.CenterEnd).padding(end = 6.dp),
                )
            }

            // ---------- 底部元信息 + 缩略图条 ----------
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(bottom = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (hasMeta) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp)
                            .padding(bottom = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        current.title?.takeIf { it.isNotBlank() }?.let { title ->
                            Text(
                                text = title,
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        current.description?.takeIf { it.isNotBlank() }?.let { desc ->
                            Text(
                                text = desc,
                                color = Color.White.copy(alpha = 0.78f),
                                fontSize = 12.5.sp,
                                lineHeight = 18.sp,
                                textAlign = TextAlign.Center,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            current.uploaderName?.takeIf { it.isNotBlank() }?.let { name ->
                                Text(text = name, color = Color.White.copy(alpha = 0.72f), fontSize = 11.sp)
                            }
                            current.location?.takeIf { it.isNotBlank() }?.let { loc ->
                                Text(text = loc, color = Color.White.copy(alpha = 0.72f), fontSize = 11.sp)
                            }
                            if (!current.takenAt.isNullOrBlank()) {
                                Text(
                                    text = albumDayLabel(current.takenAt),
                                    color = Color.White.copy(alpha = 0.72f),
                                    fontSize = 11.sp,
                                )
                            }
                        }
                    }
                }
                if (photos.size > 1) {
                    LazyRow(
                        state = thumbState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        itemsIndexed(photos, key = { _, p -> p.id }) { i, p ->
                            val active = i == index
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color.Black.copy(alpha = 0.35f))
                                    .border(
                                        width = if (active) 2.dp else 1.dp,
                                        color = if (active) palette.leaf else Color.White.copy(alpha = 0.25f),
                                        shape = RoundedCornerShape(6.dp),
                                    )
                                    .epClickable { goTo(i) },
                            ) {
                                AlbumPhotoThumb(
                                    url = p.url,
                                    alt = p.description ?: "",
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ViewerIconButton(
    title: String,
    onClick: () -> Unit,
    danger: Boolean = false,
    content: @Composable () -> Unit,
) {
    val bg = if (danger) Color(0xFF8A3A3A).copy(alpha = 0.55f) else Color.Black.copy(alpha = 0.42f)
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(bg)
            .semantics { contentDescription = title }
            .epClickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
private fun ViewerNavButton(
    glyph: EpGlyph,
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.38f))
            .semantics { contentDescription = title }
            .epClickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        EpGlyphIcon(glyph = glyph, tint = Color.White, size = 26.dp)
    }
}

/** 实况照片短片:原生 VideoView(带 Bearer 头);controls 用系统 MediaController 代替 HTML5 controls */
@Composable
private fun LiveVideoSurface(
    url: String,
    token: String,
    modifier: Modifier = Modifier,
) {
    AndroidView(
        modifier = modifier.background(Color.Black),
        factory = { ctx ->
            VideoView(ctx).apply {
                setBackgroundColor(android.graphics.Color.BLACK)
                val headers = if (AppConfig.isSiteUrl(url) && token.isNotEmpty()) {
                    mapOf("Authorization" to "Bearer $token")
                } else {
                    emptyMap()
                }
                setOnPreparedListener { mp ->
                    mp.isLooping = true
                    start()
                }
                val controller = MediaController(ctx)
                controller.setAnchorView(this)
                setMediaController(controller)
                setVideoURI(Uri.parse(url), headers)
            }
        },
        update = { view ->
            if (!view.isPlaying && !view.canPause()) {
                // 首次 update 前 URI 可能还未准备,由监听器启动
            }
        },
        onRelease = { view ->
            runCatching { view.stopPlayback() }
        },
    )
}
