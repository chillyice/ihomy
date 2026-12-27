package top.ihomy.app.nativeclient.features.album

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick as accessibilityClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.design.DialogSystemBars
import top.ihomy.app.nativeclient.core.design.ErrorState
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.net.decodeEnvelopeData
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * 照片瀑布:1:1 移植 frontend/src/views/album/PhotoCascade.vue。
 * 首批最多 3 张直接可见，之后每秒补至 5 张，再每 3 秒增加一张，最多 20 张。
 * 超出最旧淡出 1.5s 移除;窄屏 90–150dp、宽屏 130–220dp;按住查看信息并暂停,点击进全屏查看器。
 */
@Composable
internal fun AlbumPhotoCascade(
    loggedIn: Boolean,
    onClose: () -> Unit,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current

    val session = env.session.sessionGeneration
    var photos by remember(session, loggedIn) { mutableStateOf<List<PhotoRow>>(emptyList()) }
    var loading by remember(session, loggedIn) { mutableStateOf(true) }
    var viewerIndex by remember(session, loggedIn) { mutableStateOf<Int?>(null) }
    val cards = remember(session, loggedIn) { mutableStateListOf<CascadeCard>() }
    var cardSeq by remember { mutableIntStateOf(0) }
    var retry by remember { mutableIntStateOf(0) }
    var failed by remember(session, loggedIn) { mutableStateOf(false) }

    LaunchedEffect(retry, session, loggedIn) {
        loading = true
        failed = false
        try {
            val query = mapOf("limit" to "60")
            val result = if (loggedIn) env.api.get<List<PhotoRow>>("/photo/cascade", query)
            else decodeEnvelopeData<List<PhotoRow>>(env.http.get("/photo/cascade", query))
            if (session == env.session.sessionGeneration) photos = result
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
            photos = emptyList()
        } finally {
            loading = false
        }
    }

    Dialog(
        onDismissRequest = { onClose() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        DialogSystemBars()
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.bg),
        ) {
            val density = LocalDensity.current
            val stageW = with(density) { maxWidth.toPx() }
            val stageH = with(density) { maxHeight.toPx() }
            val narrow = maxWidth < 768.dp
            val motion = rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
            val still = motion <= 0f
            val active = !still && LocalWindowInfo.current.isWindowFocused && viewerIndex == null && photos.isNotEmpty()

            fun swingDistance(limit: Float): Float = limit * (0.4f + Random.nextFloat() * 0.4f)

            fun spawnCard(index: Int = -1) {
                if (photos.isEmpty() || stageW <= 0f) return
                val photo = photos.getOrNull(index) ?: photos[Random.nextInt(photos.size)]
                val lane = when {
                    index < 0 -> Random.nextFloat()
                    photos.size == 1 -> 0.5f
                    index == 0 -> 0.2f
                    index == 1 -> 0.8f
                    else -> 0.45f
                }
                val minSize = if (narrow) 90f else 130f
                val maxSize = if (narrow) 150f else 220f
                val sizeDp: Dp = (minSize + Random.nextFloat() * (maxSize - minSize)).dp
                val sizePx = with(density) { sizeDp.toPx() }
                val room = maxOf(0f, stageW - sizePx)
                val reachMax = if (narrow) 65f else 145f
                val reach = minOf(room * 0.35f, with(density) { reachMax.dp.toPx() })
                cardSeq += 1
                val card = CascadeCard(
                    key = cardSeq,
                    photo = photo,
                    xPx = reach + lane * maxOf(0f, room - 2 * reach),
                    sizeDp = sizeDp,
                    durationSec = 20f + Random.nextFloat() * 12f,
                    rot = (Random.nextFloat() - 0.5f) * 14f,
                    leftSwingPx = swingDistance(reach),
                    rightSwingPx = swingDistance(reach),
                    swingSec = 3.2f + Random.nextFloat() * 1.8f,
                    phaseSec = -Random.nextFloat() * 1.5f,
                    breezePx = reach * (if (Random.nextBoolean()) -0.2f else 0.2f),
                    flutterSec = 6f + Random.nextFloat() * 4f,
                    flutterPhaseSec = -Random.nextFloat() * 6f,
                )
                if (index >= 0) {
                    val progress = if (photos.size == 1) 0.53f else 0.36f + index * 0.17f
                    card.timeMs.floatValue = card.durationSec * progress * 1000f
                }
                cards.add(card)
                if (cards.size > 20) {
                    val old = cards.firstOrNull { !it.fading }
                    if (old != null) old.fading = true
                }
            }

            // 旋转或分屏后按新宽度重新生成照片，避免旧坐标落在屏幕外。
            LaunchedEffect(photos, stageW, stageH, still) { cards.clear() }
            LaunchedEffect(active, photos, stageW, stageH) {
                if (!active || stageW <= 0f || stageH <= 0f) return@LaunchedEffect
                // 与 Web 一致，首批直接出现在屏幕内，返回大图后从原位置继续。
                if (cards.isEmpty()) repeat(minOf(photos.size, 3)) { spawnCard(it) }
                for (i in cards.size until 5) {
                    delay(1000)
                    spawnCard()
                }
                // 之后每 3s 一张
                while (true) {
                    delay(3000)
                    spawnCard()
                }
            }

            // 帧驱动飘落/摆动/颤动;只在 graphicsLayer 内读取状态,不触发重组
            LaunchedEffect(active) {
                if (!active) return@LaunchedEffect
                var lastNanos = 0L
                while (true) {
                    withFrameNanos { now ->
                        if (lastNanos != 0L) {
                            val dtMs = ((now - lastNanos) / 1_000_000f).coerceIn(0f, 80f)
                            if (cards.isNotEmpty()) {
                                val removing = mutableListOf<CascadeCard>()
                                cards.forEach { c ->
                                    if (c.fading) {
                                        c.fadeElapsedMs += dtMs
                                        c.alpha.value = (1f - c.fadeElapsedMs / 1500f).coerceIn(0f, 1f)
                                        c.timeMs.value += dtMs
                                        if (c.fadeElapsedMs >= 1500f) removing.add(c)
                                    } else if (!c.hovered.value) {
                                        c.timeMs.value += dtMs
                                    }
                                }
                                removing.forEach { cards.remove(it) }
                            }
                        }
                        lastNanos = now
                    }
                }
            }

            if (still) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(150.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
                        .padding(start = 16.dp, end = 16.dp, top = 72.dp, bottom = 16.dp),
                ) {
                    itemsIndexed(photos, key = { _, photo -> photo.id }) { index, photo ->
                        Box(Modifier.fillMaxWidth().aspectRatio(1.3f).clip(RoundedCornerShape(8.dp))
                            .epClickable { viewerIndex = index }) {
                            CascadeImage(photo)
                        }
                    }
                }
            } else cards.forEach { card ->
                key(card.key) {
                    CascadeLeafCard(
                        card = card,
                        stageHeightPx = stageH,
                        narrow = narrow,
                        onClick = {
                            val idx = photos.indexOfFirst { it.id == card.photo.id }
                            viewerIndex = idx.coerceAtLeast(0)
                        },
                    )
                }
            }

            if (loading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    androidx.compose.material3.CircularProgressIndicator(
                        color = palette.brand,
                        strokeWidth = 2.5.dp,
                    )
                }
            } else if (failed) {
                ErrorState("照片加载失败", onRetry = { retry++ }, modifier = Modifier.align(Alignment.Center))
            } else if (photos.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "还没有照片，去相册上传几张吧",
                        color = palette.text3,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            // 顶部标题 / 提示 / 关闭
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "照片瀑布",
                    color = palette.text,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
                if (!narrow && !still) {
                    Text(
                        text = "照片随风飘落，按住查看信息，点击进入全屏浏览",
                        color = palette.text2,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(palette.card)
                        .border(1.dp, palette.border, CircleShape)
                        .semantics { contentDescription = "关闭" }
                        .epClickable { onClose() },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(text = "✕", color = palette.text2, fontSize = 13.sp)
                }
            }
        }
    }

    val idx = viewerIndex
    if (idx != null && photos.isNotEmpty()) {
        AlbumPhotoViewer(
            photos = photos,
            initialIndex = idx.coerceIn(0, photos.lastIndex),
            shareBase = "",
            loggedIn = loggedIn,
            canDeleteOf = null,
            onClose = { viewerIndex = null },
            onDelete = {},
            onShareToChat = {},
        )
    }
}

private class CascadeCard(
    val key: Int,
    val photo: PhotoRow,
    val xPx: Float,
    val sizeDp: Dp,
    val durationSec: Float,
    val rot: Float,
    val leftSwingPx: Float,
    val rightSwingPx: Float,
    val swingSec: Float,
    val phaseSec: Float,
    val breezePx: Float,
    val flutterSec: Float,
    val flutterPhaseSec: Float,
) {
    val timeMs = mutableFloatStateOf(0f)
    val alpha = mutableFloatStateOf(1f)
    val hovered = mutableStateOf(false)
    var fading: Boolean = false
    var fadeElapsedMs: Float = 0f
}

@Composable
private fun CascadeImage(photo: PhotoRow, onRatio: (Float) -> Unit = {}) {
    var original by remember(photo.url) { mutableStateOf(false) }
    var ready by remember(photo.url) { mutableStateOf(false) }
    var unavailable by remember(photo.url) { mutableStateOf(false) }
    AsyncImage(
        model = if (original) originalPhotoUrl(photo.url) else albumThumbnailUrl(photo.url),
        contentDescription = when {
            ready -> photo.description?.takeIf { it.isNotBlank() }
                ?: photo.title?.takeIf { it.isNotBlank() } ?: "查看照片"
            unavailable -> "照片加载失败"
            else -> "正在加载照片"
        },
        onError = {
            if (!original && albumThumbnailUrl(photo.url) != originalPhotoUrl(photo.url)) original = true
            else unavailable = true
        },
        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
        onSuccess = { state ->
            ready = true
            val size = state.painter.intrinsicSize
            if (size.width > 0f && size.height > 0f) onRatio(size.width / size.height)
        },
    )
}

@Composable
private fun CascadeLeafCard(
    card: CascadeCard,
    stageHeightPx: Float,
    narrow: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var ratio by remember(card.photo.url) { mutableFloatStateOf(1f) }
    val shape = RoundedCornerShape(if (narrow) 6.dp else 8.dp)
    val hovered = card.hovered.value
    val photo = card.photo
    val showInfo = hovered && (
        !photo.description.isNullOrBlank() ||
            photo.sharedFrom != null ||
            !photo.uploaderName.isNullOrBlank() ||
            !photo.takenAt.isNullOrBlank()
        )

    Box(
        modifier = modifier
            .offset { IntOffset(card.xPx.roundToInt(), 0) }
            .graphicsLayer {
                val t = card.timeMs.value / 1000f
                // Web leaf-fall 为无限循环，停在底部会导致运行一段时间后相片越来越少。
                val fallProgress = (t % card.durationSec) / card.durationSec
                val top = maxOf(200.dp.toPx(), size.height)
                val fallY = -top + fallProgress * (stageHeightPx + top + 60.dp.toPx())
                // 左右摆动:0..1 余弦缓动(对应 Web leaf-swing alternate)
                val swingT = (t + card.phaseSec) / card.swingSec
                val swing = 0.5f - 0.5f * cos((PI * swingT).toFloat())
                val swingX = -card.leftSwingPx + (card.leftSwingPx + card.rightSwingPx) * swing
                // 颤动:微风、上下浮动、轻微旋转与横向压缩
                val flutterT = (t + card.flutterPhaseSec) / card.flutterSec
                val flutter = sin((2.0 * PI * flutterT).toFloat())
                translationX = swingX + card.breezePx * flutter * 0.5f
                translationY = fallY - 4.dp.toPx() * flutter
                rotationZ = card.rot + 6f * flutter
                val hoverScale = if (hovered) 1.15f else 1f
                scaleX = hoverScale * (1f - 0.04f * maxOf(0f, flutter))
                scaleY = hoverScale
                alpha = card.alpha.value
            }
            .width(card.sizeDp)
            .shadow(if (hovered) 12.dp else 4.dp, shape)
            .semantics(mergeDescendants = true) {
                accessibilityClick("查看大图") {
                    onClick()
                    true
                }
            }
            .pointerInput(card.key) {
                detectTapGestures(
                    onPress = {
                        card.hovered.value = true
                        tryAwaitRelease()
                        card.hovered.value = false
                    },
                    onTap = { onClick() },
                )
            },
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(ratio.coerceIn(0.55f, 2.2f))
                .clip(shape)
                .background(Color.Black.copy(alpha = 0.18f)),
        ) {
            CascadeImage(photo) { ratio = it }
            if (showInfo) {
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.75f))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(1.dp),
                ) {
                    photo.description?.takeIf { it.isNotBlank() }?.let { desc ->
                        Text(
                            text = desc,
                            color = Color.White,
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    photo.sharedFrom?.let { sf ->
                        Text(
                            text = sharedFromText(sf),
                            color = Color.White.copy(alpha = 0.85f),
                            fontSize = 10.sp,
                            lineHeight = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    photo.uploaderName?.takeIf { it.isNotBlank() }?.let { name ->
                        Text(
                            text = name,
                            color = Color.White.copy(alpha = 0.85f),
                            fontSize = 10.sp,
                            lineHeight = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (!photo.takenAt.isNullOrBlank()) {
                        Text(
                            text = albumDayLabel(photo.takenAt),
                            color = Color.White.copy(alpha = 0.85f),
                            fontSize = 10.sp,
                            lineHeight = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
