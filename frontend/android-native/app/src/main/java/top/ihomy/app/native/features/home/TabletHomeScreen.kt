package top.ihomy.app.nativeclient.features.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalTextStyle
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.auth.AuthUser
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.GcButton
import top.ihomy.app.nativeclient.core.design.GcCardHeading
import top.ihomy.app.nativeclient.core.design.GcMoreLink
import top.ihomy.app.nativeclient.core.design.GcSpacer
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.WarmBlobColor
import top.ihomy.app.nativeclient.core.design.paintedPaper
import top.ihomy.app.nativeclient.core.models.FeedItem
import top.ihomy.app.nativeclient.core.theme.Palette
import java.time.LocalTime
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min

/**
 * 平板首页:1:1 移植 web components/warm/WarmHome.vue 默认布局 + PhotoCarousel.vue(featured 档)。
 * 12 列网格:照片(8×6)+ 今日 / 家人动态(4×3 上下叠放),第二排 纪念日(4×3)+ 本月收支(8×3);
 * 视口宽度 ≤880dp 时对齐 web `@media (max-width:880px)` 全部整行堆叠,卡片高度自适应。
 */

private sealed interface CardLoad<out T> {
    data object Loading : CardLoad<Nothing>
    data object Error : CardLoad<Nothing>
    data class Ready<T>(val value: T) : CardLoad<T>
}

private data class FinanceData(
    val summary: BookSummary,
    val holdings: List<FinanceHolding>,
)

private data class WeatherNow(val temp: String, val text: String)

@Serializable
private data class PublicWeatherNow(
    val temp: JsonElement? = null,
    val text: JsonElement? = null,
)

@Composable
internal fun TabletHomeScreen(
    user: AuthUser?,
    onOpenWeb: (String, String) -> Unit,
    onOpenMembers: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenAlbum: () -> Unit,
) {
    val env = LocalEnvironment.current
    val compact = LocalConfiguration.current.screenWidthDp <= 880

    var homeKey by remember { mutableIntStateOf(0) }
    var homeState by remember { mutableStateOf<CardLoad<PublicHome>>(CardLoad.Loading) }
    LaunchedEffect(homeKey) {
        homeState = CardLoad.Loading
        homeState = try {
            CardLoad.Ready(env.api.get<PublicHome>("/public/home"))
        } catch (_: Exception) {
            CardLoad.Error
        }
    }

    var feedKey by remember { mutableIntStateOf(0) }
    var feedState by remember { mutableStateOf<CardLoad<List<FeedItem>>>(CardLoad.Loading) }
    LaunchedEffect(feedKey, user?.id) {
        feedState = CardLoad.Loading
        feedState = try {
            val path = if (user != null) "/home/feed" else "/public/feed"
            CardLoad.Ready(env.api.get<List<FeedItem>>(path, mapOf("limit" to "20")))
        } catch (_: Exception) {
            CardLoad.Error
        }
    }

    var todayKey by remember { mutableIntStateOf(0) }
    var todayState by remember { mutableStateOf<CardLoad<List<AgendaRow>>>(CardLoad.Loading) }
    LaunchedEffect(todayKey) {
        todayState = CardLoad.Loading
        todayState = try {
            val today = env.api.get<TodayResponse>("/plan/today")
            CardLoad.Ready(buildAgenda(today))
        } catch (_: Exception) {
            CardLoad.Error
        }
    }

    var financeKey by remember { mutableIntStateOf(0) }
    var financeState by remember { mutableStateOf<CardLoad<FinanceData>>(CardLoad.Loading) }
    LaunchedEffect(financeKey) {
        financeState = CardLoad.Loading
        financeState = try {
            val summary = env.api.get<BookSummary>("/book/summary")
            val holdings = runCatching { env.api.get<List<FinanceHolding>>("/finance/list") }
                .getOrDefault(emptyList())
            CardLoad.Ready(FinanceData(summary, holdings))
        } catch (_: Exception) {
            CardLoad.Error
        }
    }

    var unread by remember { mutableIntStateOf(0) }
    var weather by remember { mutableStateOf<WeatherNow?>(null) }
    LaunchedEffect(user?.id) {
        if (user != null) {
            runCatching { env.api.get<Long>("/notification/unread-count") }
                .onSuccess { unread = it.toInt() }
        }
        runCatching { env.api.get<PublicWeatherNow>("/public/weather") }
            .getOrNull()
            ?.let { now ->
                val temp = jsonPrimitiveText(now.temp)
                if (temp != null) {
                    weather = WeatherNow(normalizeTemp(temp), jsonPrimitiveText(now.text).orEmpty())
                }
            }
    }

    val hour = remember { LocalTime.now().hour }
    val greeting = when {
        hour < 6 -> "凌晨 · 好梦"
        hour < 12 -> "早安"
        hour < 18 -> "午后"
        else -> "晚上好 · 家人都在"
    }
    val home = (homeState as? CardLoad.Ready<PublicHome>)?.value
    val familyName = home?.family?.name?.ifBlank { "ihomy" } ?: "ihomy"
    val memberCount = home?.stats?.memberCount ?: 0

    val openFeed: (FeedItem) -> Unit = { item ->
        if (item.type == "photo") {
            onOpenAlbum()
        } else {
            val path = feedPath(item)
            if (path != null) onOpenWeb(path, feedRouteTitle(path))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
    ) {
        WarmHeader(
            greeting = greeting,
            familyName = familyName,
            memberCount = memberCount,
            weather = weather,
            unread = unread,
            showRemind = user != null,
            onOpenWeather = { onOpenWeb("/weather", "天气") },
            onOpenNotifications = onOpenNotifications,
            onPost = { onOpenWeb("/blog", "博客") },
            onOpenMembers = onOpenMembers,
        )

        if (compact) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                PhotosCard(
                    state = homeState,
                    fillHeight = false,
                    onRetry = { homeKey++ },
                    onOpenAlbum = onOpenAlbum,
                )
                ReminderCard(
                    state = todayState,
                    fillHeight = false,
                    onRetry = { todayKey++ },
                    onOpen = { onOpenWeb("/plan?tab=today", "家庭计划") },
                )
                FeedCard(
                    state = feedState,
                    fillHeight = false,
                    onRetry = { feedKey++ },
                    onOpenFeed = openFeed,
                )
                AnniCard(
                    state = homeState,
                    fillHeight = false,
                    onRetry = { homeKey++ },
                    onOpen = { onOpenWeb("/plan?tab=anniversary", "家庭计划") },
                )
                FinanceCard(
                    state = financeState,
                    fillHeight = false,
                    onRetry = { financeKey++ },
                    onOpen = { onOpenWeb("/book", "记账本") },
                    onOpenFinance = { onOpenWeb("/book?tab=finance", "记账本") },
                )
            }
        } else {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val col = (maxWidth - 16.dp * 11) / 12
                val span8 = col * 8 + 16.dp * 7
                val span4 = col * 4 + 16.dp * 3
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().height(560.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        PhotosCard(
                            state = homeState,
                            modifier = Modifier.width(span8).fillMaxHeight(),
                            fillHeight = true,
                            onRetry = { homeKey++ },
                            onOpenAlbum = onOpenAlbum,
                        )
                        Column(
                            modifier = Modifier.width(span4).fillMaxHeight(),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            ReminderCard(
                                state = todayState,
                                modifier = Modifier.fillMaxWidth().weight(1f),
                                fillHeight = true,
                                onRetry = { todayKey++ },
                                onOpen = { onOpenWeb("/plan?tab=today", "家庭计划") },
                            )
                            FeedCard(
                                state = feedState,
                                modifier = Modifier.fillMaxWidth().weight(1f),
                                fillHeight = true,
                                onRetry = { feedKey++ },
                                onOpenFeed = openFeed,
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().height(272.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        AnniCard(
                            state = homeState,
                            modifier = Modifier.width(span4).fillMaxHeight(),
                            fillHeight = true,
                            onRetry = { homeKey++ },
                            onOpen = { onOpenWeb("/plan?tab=anniversary", "家庭计划") },
                        )
                        FinanceCard(
                            state = financeState,
                            modifier = Modifier.width(span8).fillMaxHeight(),
                            fillHeight = true,
                            onRetry = { financeKey++ },
                            onOpen = { onOpenWeb("/book", "记账本") },
                            onOpenFinance = { onOpenWeb("/book?tab=finance", "记账本") },
                        )
                    }
                }
            }
        }
    }
}

// ---------- 头部 ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WarmHeader(
    greeting: String,
    familyName: String,
    memberCount: Int,
    weather: WeatherNow?,
    unread: Int,
    showRemind: Boolean,
    onOpenWeather: () -> Unit,
    onOpenNotifications: () -> Unit,
    onPost: () -> Unit,
    onOpenMembers: () -> Unit,
) {
    val palette = LocalPalette.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(
                text = greeting,
                color = palette.text,
                fontSize = 20.sp,
                fontWeight = FontWeight(650),
                maxLines = 1,
                softWrap = false,
            )
            Spacer(Modifier.width(12.dp))
            FlowRow(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "$familyName · $memberCount 位家人",
                    color = palette.text3,
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                )
                if (weather != null) {
                    HeaderDividerLink(onClick = onOpenWeather) {
                        Text(
                            text = "${weather.temp}° · ${weather.text}",
                            color = palette.text2,
                            fontSize = 12.5.sp,
                            lineHeight = 18.sp,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
                if (showRemind) {
                    HeaderDividerLink(onClick = onOpenNotifications) {
                        Text(
                            text = "🔔 提醒",
                            color = palette.text2,
                            fontSize = 12.5.sp,
                            lineHeight = 18.sp,
                            maxLines = 1,
                            softWrap = false,
                        )
                        if (unread > 0) {
                            Spacer(Modifier.width(4.dp))
                            Box(
                                modifier = Modifier
                                    .widthIn(min = 16.dp)
                                    .height(16.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(palette.brand)
                                    .padding(horizontal = 4.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = unread.toString(),
                                    color = palette.brandText,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight(600),
                                    lineHeight = 16.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                }
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GcButton(text = "+ 发点什么", onClick = onPost, primary = true, small = true)
            GcButton(text = "家人", onClick = onOpenMembers, ghost = true, small = true)
        }
    }
}

@Composable
private fun HeaderDividerLink(
    onClick: () -> Unit,
    content: @Composable RowScope.() -> Unit,
) {
    val palette = LocalPalette.current
    Row(
        modifier = Modifier
            .padding(start = 10.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(1.dp)
                .height(14.dp)
                .background(palette.line),
        )
        Spacer(Modifier.width(10.dp))
        content()
    }
}

// ---------- 卡片外壳 ----------

@Composable
private fun WarmCard(
    paperKey: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    fillHeight: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(if (palette.isWarm) 5.dp else 16.dp)
    val surface = if (palette.isWarm) {
        Modifier.clip(shape).paintedPaper(paperFor(paperKey), palette)
    } else {
        val shadowColor = if (palette.isDark) Color(0x66000000) else Color(0x241A120A)
        Modifier
            .shadow(8.dp, shape, ambientColor = shadowColor, spotColor = shadowColor)
            .clip(shape)
            .background(palette.card, shape)
            .border(1.dp, palette.border, shape)
    }
    val clickModifier = if (onClick != null) {
        Modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = onClick,
        )
    } else {
        Modifier
    }
    Box(modifier = modifier.then(surface).then(clickModifier)) {
        Column(
            modifier = if (fillHeight) {
                Modifier.fillMaxSize().padding(18.dp)
            } else {
                Modifier.fillMaxWidth().padding(18.dp)
            },
            content = content,
        )
    }
}

@Composable
private fun WarmCardHeading(
    title: String,
    chipIndex: Int,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val palette = LocalPalette.current
    val barAlpha = if (palette.isWarm && palette.isDark) 1f else 0.8f
    GcCardHeading(
        title = title,
        chip = WarmBlobColor(chipIndex, palette).copy(alpha = barAlpha),
        trailing = trailing,
    )
}

@Composable
private fun WarmEmpty(
    text: String,
    verticalPadding: Dp = 20.dp,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    val palette = LocalPalette.current
    Text(
        text = text,
        color = palette.text3,
        fontSize = 12.sp,
        textAlign = TextAlign.Center,
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onClick,
                    )
                } else {
                    Modifier
                },
            )
            .padding(vertical = verticalPadding),
    )
}

@Composable
private fun WarmCardError(onRetry: () -> Unit) {
    val palette = LocalPalette.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = "加载失败", color = palette.text3, fontSize = 12.sp)
        GcMoreLink(text = "重试", onClick = onRetry)
    }
}

@Composable
private fun bottomBorder(show: Boolean): Modifier {
    val palette = LocalPalette.current
    if (!show) return Modifier
    return Modifier.drawBehind {
        val stroke = 1.dp.toPx()
        drawRect(
            color = palette.line,
            topLeft = Offset(0f, size.height - stroke),
            size = Size(size.width, stroke),
        )
    }
}

@Composable
private fun WarmIconChip(text: String, chipColor: Color) {
    Box(
        modifier = Modifier.size(26.dp).clip(RoundedCornerShape(8.dp)).background(chipColor),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text, fontSize = 13.sp, lineHeight = 16.sp)
    }
}

@Composable
private fun SharedPill(text: String) {
    val palette = LocalPalette.current
    Text(
        text = text,
        color = palette.text3,
        fontSize = 10.5.sp,
        lineHeight = 15.sp,
        maxLines = 1,
        softWrap = false,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(palette.card2)
            .padding(horizontal = 6.dp),
    )
}

private fun chipAlpha(palette: Palette): Float =
    if (palette.isWarm && palette.isDark) 0.26f else 0.2f

// ---------- 照片卡 ----------

@Composable
private fun PhotosCard(
    state: CardLoad<PublicHome>,
    modifier: Modifier = Modifier,
    fillHeight: Boolean,
    onRetry: () -> Unit,
    onOpenAlbum: () -> Unit,
) {
    WarmCard(paperKey = "photos", modifier = modifier, fillHeight = fillHeight) {
        when (state) {
            CardLoad.Loading -> {
                WarmCardHeading("照片", 2)
                WarmEmpty("加载中...")
            }
            CardLoad.Error -> {
                WarmCardHeading("照片", 2)
                WarmCardError(onRetry)
            }
            is CardLoad.Ready -> {
                WarmCardHeading(
                    title = "照片",
                    chipIndex = 2,
                    trailing = {
                        GcSpacer()
                        GcMoreLink("相册 →", onClick = onOpenAlbum)
                    },
                )
                val photos = state.value.photos
                if (photos.isEmpty()) {
                    WarmEmpty("去相册添加家庭照片", onClick = onOpenAlbum)
                } else {
                    PhotoCarouselBox(
                        photos = photos,
                        modifier = if (fillHeight) {
                            Modifier.fillMaxWidth().weight(1f)
                        } else {
                            Modifier.fillMaxWidth().height(180.dp)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun PhotoCarouselBox(
    photos: List<PublicHomePhoto>,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    val count = photos.size
    var index by remember(photos) { mutableIntStateOf(0) }
    var direction by remember(photos) { mutableIntStateOf(1) }
    val safeIndex = if (count == 0) 0 else index.coerceIn(0, count - 1)
    val ease = remember { CubicBezierEasing(0.22f, 1f, 0.36f, 1f) }

    LaunchedEffect(count, safeIndex) {
        if (count > 1) {
            delay(5000)
            direction = 1
            index = (safeIndex + 1) % count
        }
    }

    Box(modifier = modifier.clip(RoundedCornerShape(10.dp)).background(palette.line)) {
        AnimatedContent(
            targetState = safeIndex,
            transitionSpec = {
                val enter = slideInHorizontally(tween(450, easing = ease)) { full -> full * direction }
                val exit = slideOutHorizontally(tween(450, easing = ease)) { full -> -full * direction }
                (enter + fadeIn(tween(450))) togetherWith (exit + fadeOut(tween(450)))
            },
            label = "photo-slide",
            modifier = Modifier.fillMaxSize(),
        ) { targetIndex ->
            val photo = photos.getOrNull(targetIndex)
            if (photo != null) {
                AsyncImage(
                    model = AppConfig.fileUrl(photo.url),
                    contentDescription = photo.description.orEmpty(),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Box(
            modifier = Modifier
                .matchParentSize()
                .pointerInput(count, safeIndex) {
                    detectTapGestures {
                        if (count > 1) {
                            direction = 1
                            index = (safeIndex + 1) % count
                        }
                    }
                }
                .pointerInput(count, safeIndex) {
                    var total = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { total = 0f },
                        onHorizontalDrag = { change, amount ->
                            change.consume()
                            total += amount
                        },
                        onDragEnd = {
                            val threshold = min(42.dp.toPx(), size.width / 4f)
                            if (count > 1 && abs(total) >= threshold) {
                                if (total < 0f) {
                                    direction = 1
                                    index = (safeIndex + 1) % count
                                } else {
                                    direction = -1
                                    index = (safeIndex - 1 + count) % count
                                }
                            }
                        },
                    )
                },
        )
        val current = photos.getOrNull(safeIndex)
        val caption = current?.let { photo ->
            photo.description?.takeIf { it.isNotBlank() }
                ?: formatPhotoDate(photo.takenAt ?: photo.createdAt).ifBlank { "家庭照片" }
        }.orEmpty()
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.62f)),
                    ),
                )
                .padding(start = 16.dp, end = 16.dp, top = 48.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = caption,
                color = Color.White,
                fontSize = 15.sp,
                lineHeight = 21.sp,
                fontWeight = FontWeight(600),
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "${safeIndex + 1} / $count",
                color = Color.White.copy(alpha = 0.85f),
                fontSize = 11.sp,
                style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
                maxLines = 1,
                softWrap = false,
            )
        }
        if (count > 1) {
            PhotoNavButton(
                prev = true,
                onClick = {
                    direction = -1
                    index = (safeIndex - 1 + count) % count
                },
                modifier = Modifier.align(Alignment.CenterStart).padding(start = 8.dp),
            )
            PhotoNavButton(
                prev = false,
                onClick = {
                    direction = 1
                    index = (safeIndex + 1) % count
                },
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = 8.dp),
            )
        }
    }
}

@Composable
private fun PhotoNavButton(
    prev: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(28.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.35f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(16.dp)) {
            val path = Path()
            val w = size.width
            val h = size.height
            if (prev) {
                path.moveTo(w * 15f / 24f, h * 5f / 24f)
                path.lineTo(w * 8f / 24f, h * 12f / 24f)
                path.lineTo(w * 15f / 24f, h * 19f / 24f)
            } else {
                path.moveTo(w * 9f / 24f, h * 5f / 24f)
                path.lineTo(w * 16f / 24f, h * 12f / 24f)
                path.lineTo(w * 9f / 24f, h * 19f / 24f)
            }
            drawPath(
                path = path,
                color = Color.White,
                style = Stroke(
                    width = 2.4.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )
        }
    }
}

// ---------- 今日(提醒)卡 ----------

@Composable
private fun ReminderCard(
    state: CardLoad<List<AgendaRow>>,
    modifier: Modifier = Modifier,
    fillHeight: Boolean,
    onRetry: () -> Unit,
    onOpen: () -> Unit,
) {
    WarmCard(paperKey = "reminder", modifier = modifier, fillHeight = fillHeight) {
        WarmCardHeading("今日", 1)
        when (state) {
            CardLoad.Loading -> WarmEmpty("加载中...")
            CardLoad.Error -> WarmCardError(onRetry)
            is CardLoad.Ready -> {
                val rows = state.value.take(3)
                if (rows.isEmpty()) {
                    WarmEmpty("今日没有安排")
                } else {
                    val chipA = chipAlpha(LocalPalette.current)
                    Column(modifier = Modifier.fillMaxWidth()) {
                        rows.forEachIndexed { idx, row ->
                            WarmAgendaRow(
                                row = row,
                                showBorder = idx < rows.lastIndex,
                                chipA = chipA,
                                onClick = onOpen,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WarmAgendaRow(
    row: AgendaRow,
    showBorder: Boolean,
    chipA: Float,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val muted = row.time.ifBlank {
        if (row.overdueDays > 0) "已逾期 ${row.overdueDays} 天" else ""
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(bottomBorder(showBorder))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        WarmIconChip(
            text = if (row.kind == "reminder") "🔔" else "📋",
            chipColor = WarmBlobColor(1, palette).copy(alpha = chipA),
        )
        Text(
            text = row.title,
            color = palette.brand,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight(650),
            modifier = Modifier.weight(1f),
        )
        if (muted.isNotBlank()) {
            Text(
                text = muted,
                color = palette.text3,
                fontSize = 11.5.sp,
                lineHeight = 16.sp,
                maxLines = 1,
                softWrap = false,
                textAlign = TextAlign.End,
            )
        }
    }
}

// ---------- 家人动态卡 ----------

@Composable
private fun FeedCard(
    state: CardLoad<List<FeedItem>>,
    modifier: Modifier = Modifier,
    fillHeight: Boolean,
    onRetry: () -> Unit,
    onOpenFeed: (FeedItem) -> Unit,
) {
    WarmCard(paperKey = "feed", modifier = modifier, fillHeight = fillHeight) {
        WarmCardHeading("家人动态", 3)
        when (state) {
            CardLoad.Loading -> WarmEmpty("加载中...")
            CardLoad.Error -> WarmCardError(onRetry)
            is CardLoad.Ready -> {
                val rows = state.value.take(3)
                if (rows.isEmpty()) {
                    WarmEmpty("暂无动态")
                } else {
                    val chipA = chipAlpha(LocalPalette.current)
                    Column(modifier = Modifier.fillMaxWidth()) {
                        rows.forEachIndexed { idx, row ->
                            WarmFeedRow(
                                item = row,
                                showBorder = idx < rows.lastIndex,
                                chipA = chipA,
                                onClick = { onOpenFeed(row) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WarmFeedRow(
    item: FeedItem,
    showBorder: Boolean,
    chipA: Float,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val author = item.authorName?.takeIf { it.isNotBlank() } ?: "家人"
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(bottomBorder(showBorder))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        WarmIconChip(
            text = feedIcon(item.type),
            chipColor = WarmBlobColor(feedChip(item.type), palette).copy(alpha = chipA),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = feedSummary(item),
                color = palette.text,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight(600),
            )
            Text(
                text = author,
                color = palette.text2,
                fontSize = 12.sp,
                lineHeight = 17.sp,
            )
        }
    }
}

// ---------- 纪念日卡 ----------

@Composable
private fun AnniCard(
    state: CardLoad<PublicHome>,
    modifier: Modifier = Modifier,
    fillHeight: Boolean,
    onRetry: () -> Unit,
    onOpen: () -> Unit,
) {
    WarmCard(
        paperKey = "anni",
        modifier = modifier,
        onClick = if (state is CardLoad.Ready) onOpen else null,
        fillHeight = fillHeight,
    ) {
        val palette = LocalPalette.current
        WarmCardHeading("纪念日", 1)
        when (state) {
            CardLoad.Loading -> WarmEmpty("加载中...")
            CardLoad.Error -> WarmCardError(onRetry)
            is CardLoad.Ready -> {
                val events = state.value.stats.upcomingEvents
                if (events.isEmpty()) {
                    WarmEmpty("暂无纪念日")
                } else {
                    val chipA = chipAlpha(palette)
                    val first = events.first()
                    Text(
                        text = first.label,
                        color = palette.brand,
                        fontSize = 16.sp,
                        lineHeight = 22.sp,
                        fontWeight = FontWeight(650),
                    )
                    Spacer(Modifier.height(4.dp))
                    val shared = sharedFromText(first.sharedFrom)
                    if (shared != null) {
                        SharedPill(shared)
                        Spacer(Modifier.height(2.dp))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "${first.date.orEmpty()} · ",
                            color = palette.text3,
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                        )
                        Text(
                            text = "还有 ${first.days} 天",
                            color = palette.accent,
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                            fontWeight = FontWeight(650),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    val fraction = (first.days / 100f).coerceIn(0f, 1f)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(palette.line),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(fraction)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(6.dp))
                                .background(palette.accent),
                        )
                    }
                    if (events.size > 1) {
                        val more = events.drop(1).take(2)
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        ) {
                            more.forEachIndexed { idx, event ->
                                WarmAnniRow(
                                    event = event,
                                    showBorder = idx < more.lastIndex,
                                    chipA = chipA,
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
private fun WarmAnniRow(
    event: UpcomingEvent,
    showBorder: Boolean,
    chipA: Float,
) {
    val palette = LocalPalette.current
    val shared = sharedFromText(event.sharedFrom)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(bottomBorder(showBorder))
            .padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        WarmIconChip(
            text = "🎂",
            chipColor = WarmBlobColor(1, palette).copy(alpha = chipA),
        )
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = event.label,
                color = palette.brand,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight(650),
                modifier = Modifier.weight(1f, fill = false),
            )
            if (shared != null) SharedPill(shared)
        }
        Text(
            text = "${event.days} 天",
            color = palette.text3,
            fontSize = 11.5.sp,
            lineHeight = 16.sp,
            maxLines = 1,
            softWrap = false,
        )
    }
}

// ---------- 本月收支卡 ----------

@Composable
private fun FinanceCard(
    state: CardLoad<FinanceData>,
    modifier: Modifier = Modifier,
    fillHeight: Boolean,
    onRetry: () -> Unit,
    onOpen: () -> Unit,
    onOpenFinance: () -> Unit,
) {
    WarmCard(
        paperKey = "finance",
        modifier = modifier,
        onClick = if (state is CardLoad.Ready) onOpen else null,
        fillHeight = fillHeight,
    ) {
        val palette = LocalPalette.current
        val data = (state as? CardLoad.Ready<FinanceData>)?.value
        WarmCardHeading(
            title = "本月收支",
            chipIndex = 3,
            trailing = {
                GcSpacer()
                Text(
                    text = data?.summary?.month.orEmpty(),
                    color = palette.text3,
                    fontSize = 11.5.sp,
                )
            },
        )
        when (state) {
            CardLoad.Loading -> WarmEmpty("加载中...")
            CardLoad.Error -> WarmCardError(onRetry)
            is CardLoad.Ready -> {
                val summary = state.value.summary
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Text(
                        text = "¥ ${money(summary.balance)}",
                        color = palette.brand,
                        fontSize = 16.sp,
                        lineHeight = 22.sp,
                        fontWeight = FontWeight(650),
                    )
                    Text(
                        text = "${summary.count} 笔",
                        color = palette.text3,
                        fontSize = 11.5.sp,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.padding(top = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Text(
                        text = "+${money(summary.income)}",
                        color = palette.green,
                        fontSize = 12.5.sp,
                        style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
                    )
                    Text(
                        text = "-${money(summary.expense)}",
                        color = palette.accent,
                        fontSize = 12.5.sp,
                        style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
                    )
                }
                val total = summary.income + summary.expense
                if (total > 0) {
                    val inPct = (summary.income / total).coerceIn(0.0, 1.0).toFloat()
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp)
                            .height(8.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(palette.line),
                    ) {
                        val barWidth = maxWidth
                        Row(modifier = Modifier.fillMaxSize()) {
                            Box(
                                modifier = Modifier
                                    .width(barWidth * inPct)
                                    .fillMaxHeight()
                                    .background(palette.green),
                            )
                            Box(
                                modifier = Modifier
                                    .width(barWidth * (1f - inPct))
                                    .fillMaxHeight()
                                    .background(palette.accent),
                            )
                        }
                    }
                } else {
                    WarmEmpty("本月还没有记账", verticalPadding = 8.dp)
                }
                val (holdingCount, holdingPrincipal) = summarizeHoldings(state.value.holdings)
                if (holdingCount > 0) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(160, 140, 110).copy(alpha = 0.1f))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onOpenFinance,
                            )
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        Text(
                            text = "理财 $holdingCount 笔",
                            color = palette.text.copy(alpha = 0.55f),
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "¥ ${money(holdingPrincipal)}",
                            color = palette.text,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            fontWeight = FontWeight.Bold,
                            style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
                        )
                    }
                }
            }
        }
    }
}

// ---------- 数据/格式辅助 ----------

private fun sharedFromText(shared: SharedFromInfo?): String? {
    if (shared == null) return null
    val name = shared.alias?.takeIf { it.isNotBlank() } ?: shared.familyName.orEmpty()
    return "共享自 $name"
}

/** web utils/finance.js summarizePortfolio 的口径:只跳过 REDEEMED / CANCELLED,持仓与到期都计入 */
private fun summarizeHoldings(list: List<FinanceHolding>): Pair<Int, Double> {
    var count = 0
    var principal = 0.0
    list.forEach { p ->
        val status = (p.status ?: "").uppercase(Locale.US)
        if (status == "REDEEMED" || status == "CANCELLED") return@forEach
        count++
        principal += p.principal
    }
    return count to principal
}

/** JS `(Number(n) || 0).toFixed(2)` */
private fun money(value: Double): String {
    val n = if (value.isNaN() || value.isInfinite()) 0.0 else value
    return String.format(Locale.US, "%.2f", n)
}

private fun jsonPrimitiveText(el: JsonElement?): String? = when (el) {
    null, is JsonNull -> null
    is JsonPrimitive -> el.contentOrNull?.takeIf { it.isNotBlank() }
    else -> null
}

/** temp 数值型 23.0 归一成 "23",其余原样,对齐 JS 模板字符串输出 */
private fun normalizeTemp(raw: String): String {
    val d = raw.toDoubleOrNull() ?: return raw
    return if (!d.isNaN() && !d.isInfinite() && d == Math.floor(d)) d.toLong().toString() else raw
}
