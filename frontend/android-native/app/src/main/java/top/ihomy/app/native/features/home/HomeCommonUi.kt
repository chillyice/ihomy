package top.ihomy.app.nativeclient.features.home

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import top.ihomy.app.nativeclient.R
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.WarmBlobColor
import top.ihomy.app.nativeclient.core.theme.Palette
import top.ihomy.app.nativeclient.features.weather.WeatherDaily
import top.ihomy.app.nativeclient.features.weather.WeatherDetail
import top.ihomy.app.nativeclient.features.weather.WeatherNow
import top.ihomy.app.nativeclient.features.weather.qweatherGlyph
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

internal val HomeMuted = Color.Unspecified

/**
 * 家庭封面门脸:1:1 移植 web components/FamilyCoverBanner.vue。
 * 分享落地时展示被分享家庭的封面 + 族名 + 简介;height 非空为资料卡低矮横条(12dp 圆角),否则 16:9 横幅(14dp 圆角)。
 */
@Composable
internal fun HomeCoverBanner(
    family: PublicHomeFamily,
    modifier: Modifier = Modifier,
    height: Dp? = null,
) {
    val stripHeight = height
    val strip = stripHeight != null
    val desc = family.description
    val shape = RoundedCornerShape(if (strip) 12.dp else 14.dp)
    val boxModifier = modifier
        .fillMaxWidth()
        .then(if (stripHeight != null) Modifier.height(stripHeight) else Modifier.aspectRatio(16f / 9f))
        .clip(shape)
        .background(Color.Black.copy(alpha = 0.06f))
    Box(modifier = boxModifier) {
        AsyncImage(
            model = AppConfig.fileUrl(family.coverImage),
            contentDescription = family.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0x8C000000))))
                .padding(
                    start = if (strip) 16.dp else 18.dp,
                    end = if (strip) 16.dp else 18.dp,
                    top = if (strip) 18.dp else 28.dp,
                    bottom = if (strip) 10.dp else 14.dp,
                ),
        ) {
            if (family.name.isNotBlank()) {
                Text(
                    text = family.name,
                    color = Color.White,
                    fontSize = if (strip) 16.sp else 18.sp,
                    fontWeight = FontWeight(600),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!desc.isNullOrBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(
                    text = desc,
                    color = Color.White.copy(alpha = 0.86f),
                    fontSize = if (strip) 11.sp else 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun HomeCardTitle(
    title: String,
    modifier: Modifier = Modifier,
    chip: Int = 1,
    muted: String? = null,
    trailing: String? = null,
    onTrailing: (() -> Unit)? = null,
) {
    val palette = LocalPalette.current
    Row(
        modifier = modifier.fillMaxWidth().padding(bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .height(12.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(WarmBlobColor(chip, palette)),
        )
        Text(
            text = title,
            color = palette.text,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight(650),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (!muted.isNullOrBlank()) {
            Text(
                text = muted,
                color = palette.text3,
                fontSize = 11.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
        Spacer(Modifier.weight(1f))
        if (trailing != null) {
            Text(
                text = trailing,
                color = palette.text3,
                fontSize = 11.5.sp,
                fontWeight = FontWeight(600),
                maxLines = 1,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(enabled = onTrailing != null) { onTrailing?.invoke() }
                    .padding(horizontal = 4.dp, vertical = 2.dp),
            )
        }
    }
}

@Composable
internal fun HomeEmpty(
    text: String,
    modifier: Modifier = Modifier,
    clickable: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val palette = LocalPalette.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(if (clickable && onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = palette.text3,
            fontSize = 12.5.sp,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
internal fun HomeLoading(modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    Box(modifier = modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
        Text("加载中…", color = palette.text3, fontSize = 12.5.sp)
    }
}

@Composable
internal fun HomeError(onRetry: () -> Unit, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("加载失败", color = palette.text3, fontSize = 12.5.sp)
        Spacer(Modifier.width(6.dp))
        Text(
            text = "重试",
            color = palette.primary,
            fontSize = 12.5.sp,
            fontWeight = FontWeight(600),
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .clickable(onClick = onRetry)
                .padding(horizontal = 4.dp, vertical = 2.dp),
        )
    }
}

@Composable
internal fun HomeStateBox(
    state: HomeLoad<*>,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    when (state) {
        HomeLoad.Loading -> HomeLoading(modifier)
        HomeLoad.Error -> HomeError(onRetry, modifier)
        is HomeLoad.Ready -> Box(modifier = modifier) { content() }
    }
}

internal fun homeChipForeground(index: Int, palette: Palette): Color {
    val base = WarmBlobColor(index, palette)
    return base
}

@Composable
internal fun HomeIconChip(
    icon: String,
    chip: Int = 1,
    size: Dp = 26.dp,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    val color = WarmBlobColor(chip, palette)
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(8.dp))
            .background(color.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = icon, color = color, fontSize = 13.sp, maxLines = 1)
    }
}

@Composable
internal fun HomeTag(
    text: String,
    color: Color = LocalPalette.current.primary,
    background: Color = LocalPalette.current.primary.copy(alpha = 0.10f),
    strike: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        color = color,
        fontSize = 11.sp,
        fontWeight = FontWeight(500),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textDecoration = if (strike) TextDecoration.LineThrough else null,
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(background)
            .padding(horizontal = 7.dp, vertical = 2.dp),
    )
}

@Composable
internal fun HomeSharedPill(text: String, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    Text(
        text = text,
        color = palette.primary,
        fontSize = 10.5.sp,
        fontWeight = FontWeight(600),
        maxLines = 1,
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(palette.primary.copy(alpha = 0.12f))
            .padding(horizontal = 6.dp, vertical = 1.dp),
    )
}

// ---------- 天气 ----------

@Composable
internal fun WeatherGlyph(code: String?, modifier: Modifier = Modifier, sizeSp: Int = 14, color: Color? = null) {
    val palette = LocalPalette.current
    val glyph = qweatherGlyph(code)
    val font = remember { FontFamily(Font(R.font.qweather_icons)) }
    Text(
        text = glyph,
        color = color ?: palette.text2,
        fontSize = sizeSp.sp,
        fontFamily = font,
        maxLines = 1,
        modifier = modifier,
    )
}

@Composable
internal fun WarmWeatherContent(
    now: WeatherNow?,
    detail: WeatherDetail?,
    span: Int,
    row: Int,
) {
    val palette = LocalPalette.current
    val current = now ?: detail?.now
    val today: WeatherDaily? = detail?.daily?.firstOrNull()
    val forecast = detail?.daily.orEmpty().drop(1).take(3)
    val short = row <= 2
    val strip = row == 1
    val inkSoft = palette.text.copy(alpha = 0.82f)
    val bigSize = if (strip) 24.sp else if (short) 34.sp else 54.sp

    val minutes = java.time.LocalTime.now().toSecondOfDay() / 60
    val sunrise = top.ihomy.app.nativeclient.features.weather.parseHm(today?.sunrise) ?: 360
    val sunset = top.ihomy.app.nativeclient.features.weather.parseHm(today?.sunset) ?: 1080
    val scene = morningScene(detail ?: current?.let { WeatherDetail(now = it) })
    val asset = sceneAsset(scene, night = minutes !in sunrise until sunset)
    Column(modifier = Modifier.fillMaxWidth()) {
        if (!strip) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = current?.city?.takeIf { it.isNotBlank() } ?: "天气活窗",
                    color = inkSoft,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight(650),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text("↗", color = inkSoft, fontSize = 16.sp)
            }
            Spacer(Modifier.height(if (short) 4.dp else 10.dp))
        }
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                .background(WarmBlobColor(5, palette).copy(alpha = 0.18f)),
        ) {
            AsyncImage(
                model = asset,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
            Box(
                Modifier.matchParentSize().background(
                    Brush.horizontalGradient(
                        0.12f to palette.card,
                        0.32f to palette.card.copy(alpha = 0.92f),
                        0.7f to palette.card.copy(alpha = 0f),
                    ),
                ),
            )
            if (strip) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = current?.city?.takeIf { it.isNotBlank() } ?: "天气活窗",
                        color = inkSoft,
                        fontSize = 13.sp,
                        fontWeight = FontWeight(650),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth(0.24f),
                    )
                    if (current?.temp != null) {
                        Text("${current.temp}", color = palette.text, fontSize = bigSize, fontWeight = FontWeight(550))
                        Text("°C", color = palette.text, fontSize = 12.sp, modifier = Modifier.align(Alignment.Top))
                    } else {
                        Text("天气不可用", color = inkSoft, fontSize = 13.sp)
                    }
                    if (!current?.text.isNullOrBlank()) {
                        WeatherGlyph(current?.iconCode, sizeSp = 14)
                        Text(current?.text.orEmpty(), color = inkSoft, fontSize = 13.sp, fontWeight = FontWeight(600))
                    }
                }
                return@Box
            }
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(min = if (short) 70.dp else 135.dp),
                verticalArrangement = Arrangement.spacedBy(if (short) 4.dp else 8.dp, Alignment.CenterVertically),
            ) {
                if (!current?.text.isNullOrBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        WeatherGlyph(current?.iconCode, sizeSp = 14)
                        Text(
                            text = current?.text.orEmpty(),
                            color = inkSoft,
                            fontSize = if (short) 12.sp else 14.sp,
                            fontWeight = FontWeight(600),
                        )
                    }
                }
                if (current?.temp != null) {
                    Row(verticalAlignment = Alignment.Top) {
                        Text(
                            text = "${current?.temp}",
                            color = palette.text,
                            fontSize = bigSize,
                            lineHeight = bigSize,
                            fontWeight = FontWeight(550),
                        )
                        Text(
                            text = "°C",
                            color = palette.text,
                            fontSize = if (short) 12.sp else 15.sp,
                            modifier = Modifier.padding(top = 3.dp, start = 2.dp),
                        )
                    }
                } else {
                    Text("天气不可用", color = inkSoft, fontSize = 13.sp)
                }
                if (today?.tempMax != null || today?.tempMin != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (today?.tempMax != null) {
                            Text("↑ ${today?.tempMax}°", color = inkSoft, fontSize = 13.sp)
                        }
                        if (today?.tempMin != null) {
                            Text("↓ ${today?.tempMin}°", color = inkSoft, fontSize = 13.sp)
                        }
                    }
                }
            }
        }

        if (!strip && span == 12) {
            val nowFull = detail?.nowFull
            val pm = detail?.air?.pm2p5
            val wind = listOfNotNull(
                nowFull?.windDir?.takeIf { it.isNotBlank() },
                nowFull?.windScale?.takeIf { it.isNotBlank() }?.let { "$it 级" },
            ).joinToString(" ")
            val metrics = listOfNotNull(
                nowFull?.humidity?.let { "湿度" to "${it}%" },
                wind.takeIf { it.isNotBlank() }?.let { "风力" to it },
                pm?.takeIf { it.isNotBlank() }?.let { "PM2.5" to it },
            )
            if (metrics.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .border(1.dp, palette.line, RoundedCornerShape(0.dp))
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    metrics.forEach { (label, value) ->
                        Column(modifier = Modifier.weight(1f)) {
                            Text(label, color = inkSoft, fontSize = 11.sp)
                            Text(value, color = palette.text, fontSize = 13.sp, fontWeight = FontWeight(650))
                        }
                    }
                }
            }
        }
        if (!strip && span >= 6 && forecast.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                forecast.forEach { day ->
                    Column(modifier = Modifier.weight(1f)) {
                        Text(weatherDateMD(day.fxDate), color = inkSoft, fontSize = 11.sp)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (!day.iconDay.isNullOrBlank()) WeatherGlyph(day.iconDay, sizeSp = 13)
                            Text(
                                text = "${day.tempMin ?: "—"}° / ${day.tempMax ?: "—"}°",
                                color = palette.text,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight(650),
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

internal fun weatherDateMD(fxDate: String?): String {
    val s = fxDate.orEmpty()
    return runCatching {
        if (s.length >= 10) "${s.substring(5, 7).toInt()}/${s.substring(8, 10).toInt()}" else "—"
    }.getOrDefault("—")
}

@Composable
internal fun DesktopWeatherContent(
    now: WeatherNow?,
    detail: WeatherDetail?,
    tier: String,
) {
    val palette = LocalPalette.current
    val current = now ?: detail?.now
    val today = detail?.daily?.firstOrNull()
    if (current == null) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text("天气加载中…", color = palette.text3, fontSize = 12.5.sp)
        }
        return
    }
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = "${current.temp ?: "—"}",
                color = palette.text,
                fontSize = if (tier == "S") 30.sp else 36.sp,
                fontWeight = FontWeight(650),
                lineHeight = if (tier == "S") 32.sp else 38.sp,
            )
            Text("°", color = palette.text, fontSize = 16.sp, modifier = Modifier.padding(bottom = 2.dp, start = 1.dp))
            Spacer(Modifier.weight(1f))
            Text(
                text = current.city?.takeIf { it.isNotBlank() } ?: "济南",
                color = palette.text2,
                fontSize = 12.sp,
                maxLines = 1,
            )
        }
        if (tier != "S") {
            val hi = today?.tempMax ?: "-"
            val lo = today?.tempMin ?: "-"
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (!current.text.isNullOrBlank()) {
                    WeatherGlyph(current.iconCode, sizeSp = 13)
                    Text(current.text.orEmpty(), color = palette.text, fontSize = 12.5.sp, fontWeight = FontWeight(600))
                }
                Spacer(Modifier.weight(1f))
                Text("↑ ${hi}° ↓ ${lo}°", color = palette.text2, fontSize = 11.5.sp)
            }
        }
        if (tier == "XL") {
            val nowFull = detail?.nowFull
            val pm = detail?.air?.pm2p5
            val wind = listOfNotNull(
                nowFull?.windDir?.takeIf { it.isNotBlank() },
                nowFull?.windScale?.takeIf { it.isNotBlank() }?.let { "$it 级" },
            ).joinToString(" ")
            val metrics = listOf(
                "湿度" to (nowFull?.humidity?.let { "$it%" } ?: "—"),
                "风力" to wind.ifBlank { "—" },
                "PM2.5" to (pm?.takeIf { it.isNotBlank() } ?: "—"),
            )
            Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                metrics.forEach { (label, value) ->
                    Column(modifier = Modifier.weight(1f)) {
                        Text(label, color = palette.text3, fontSize = 10.5.sp)
                        Text(value, color = palette.text, fontSize = 11.5.sp, fontWeight = FontWeight(650), maxLines = 1)
                    }
                }
            }
        }
        if (tier == "L" || tier == "XL") {
            val days: List<WeatherDaily> = if (tier == "XL") {
                detail?.daily.orEmpty().drop(1).take(3)
            } else {
                detail?.daily.orEmpty().take(3)
            }
            if (days.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    days.forEach { d ->
                        Column(modifier = Modifier.weight(1f)) {
                            Text(homeDateLabel(d.fxDate), color = palette.text3, fontSize = 10.sp, maxLines = 1)
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                if (!d.iconDay.isNullOrBlank()) WeatherGlyph(d.iconDay, sizeSp = 11)
                                Text(
                                    text = "${d.tempMin ?: "—"}°/${d.tempMax ?: "—"}°",
                                    color = palette.text2,
                                    fontSize = 10.5.sp,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---------- 每日内容 ----------

@Composable
internal fun HomeDailyContent(
    image: HomeDailyImage?,
    knowledge: String?,
    imageOn: Boolean,
    knowledgeOn: Boolean,
    showRefresh: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    onTitleRefresh: (() -> Unit)? = null,
) {
    val palette = LocalPalette.current
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (image != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.card2),
            ) {
                AsyncImage(
                    model = AppConfig.fileUrl(image.url),
                    contentDescription = image.copyright.orEmpty(),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                if (!image.copyright.isNullOrBlank()) {
                    Text(
                        text = image.copyright,
                        color = Color.White,
                        fontSize = 10.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0x99000000))))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
        }
        if (!knowledge.isNullOrBlank()) {
            Text(text = knowledge, color = palette.text, fontSize = 12.5.sp, lineHeight = 18.sp)
        }
        if (image == null && knowledge.isNullOrBlank()) {
            val off = !imageOn && !knowledgeOn
            HomeEmpty(if (off) "去设置开启每日内容" else "加载中…")
        }
    }
}

// ---------- 户型图 ----------

private fun DrawScope.DrawScopeDrawLabel(
    text: String,
    x: Float,
    y: Float,
    sizePx: Float,
    color: Color,
    align: Paint.Align = Paint.Align.CENTER,
) {
    if (text.isEmpty()) return
    val paint = Paint().apply {
        isAntiAlias = true
        textSize = sizePx
        this.color = color.toArgb()
        textAlign = align
    }
    drawContext.canvas.nativeCanvas.drawText(text, x, y, paint)
}

@Composable
internal fun HomeFloorPlanCanvas(
    preview: FloorPlanPreview?,
    hitIds: Set<Long>,
    hitRoomIds: Set<Long>,
    modifier: Modifier = Modifier,
    height: Dp = 190.dp,
) {
    val palette = LocalPalette.current
    val density = LocalDensity.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(10.dp))
            .background(palette.card2.copy(alpha = 0.65f)),
    ) {
        if (preview == null || !preview.hasContent) {
            HomeEmpty("去登记户型图与物品", modifier = Modifier.align(Alignment.Center))
            return@Box
        }
        if (!preview.imageUrl.isNullOrBlank()) {
            AsyncImage(
                model = AppConfig.fileUrl(preview.imageUrl),
                contentDescription = "",
                contentScale = ContentScale.Fit,
                alpha = 0.45f,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val spanX = (preview.maxX - preview.minX).coerceAtLeast(1f)
            val spanY = (preview.maxY - preview.minY).coerceAtLeast(1f)
            val scale = min(w / spanX, h / spanY)
            val ox = (w - spanX * scale) / 2f - preview.minX * scale
            val oy = (h - spanY * scale) / 2f - preview.minY * scale
            fun sx(x: Float) = ox + x * scale
            fun sy(y: Float) = oy + y * scale
            val line = palette.border
            val labelPx = with(density) { 9.sp.toPx() }
            val hitColor = palette.accent
            val roomBase = WarmBlobColor(3, palette)
            preview.rooms.forEach { room ->
                val path = Path().apply {
                    room.poly.forEachIndexed { i, p ->
                        val px = sx(p.first)
                        val py = sy(p.second)
                        if (i == 0) moveTo(px, py) else lineTo(px, py)
                    }
                    close()
                }
                val hit = hitRoomIds.contains(room.id)
                drawPath(path, if (hit) hitColor.copy(alpha = 0.28f) else roomBase.copy(alpha = 0.16f))
                drawPath(
                    path,
                    if (hit) hitColor else roomBase.copy(alpha = 0.55f),
                    style = Stroke(width = if (hit) 2.2.dp.toPx() else 1.dp.toPx(), join = StrokeJoin.Round),
                )
                DrawScopeDrawLabel(room.name, sx(room.cx), sy(room.cy), labelPx, palette.text2)
            }
            preview.furnitures.forEach { f ->
                val topLeft = Offset(sx(f.x), sy(f.y))
                val sizeF = Size(f.w * scale, f.h * scale)
                drawRoundRect(
                    color = palette.card.copy(alpha = 0.70f),
                    topLeft = topLeft,
                    size = sizeF,
                    cornerRadius = CornerRadius(2.dp.toPx()),
                )
                drawRoundRect(
                    color = line,
                    topLeft = topLeft,
                    size = sizeF,
                    cornerRadius = CornerRadius(2.dp.toPx()),
                    style = Stroke(width = 1.dp.toPx()),
                )
                if (f.w > 26 && f.h > 16) {
                    DrawScopeDrawLabel(f.name, sx(f.x + f.w / 2), sy(f.y + f.h / 2) + labelPx * 0.35f, labelPx * 0.9f, palette.text3)
                }
            }
            preview.items.forEach { item ->
                val x = sx(item.ax)
                val y = sy(item.ay)
                val hit = hitIds.contains(item.id)
                if (hit) {
                    drawCircle(hitColor.copy(alpha = 0.22f), radius = 9.dp.toPx(), center = Offset(x, y))
                }
                drawCircle(if (hit) hitColor else palette.primary, radius = 4.dp.toPx(), center = Offset(x, y))
                DrawScopeDrawLabel(item.name, x, y - 7.dp.toPx(), labelPx * 0.9f, palette.text2)
            }
        }
    }
}

// ---------- 相册看图 ----------

@Composable
internal fun HomePhotoViewer(
    photos: List<PublicHomePhoto>,
    startIndex: Int,
    onDismiss: () -> Unit,
) {
    if (photos.isEmpty()) return
    var index by remember(startIndex) { mutableIntStateOf(startIndex.coerceIn(0, photos.lastIndex)) }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        val photo = photos[index.coerceIn(0, photos.lastIndex)]
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xEE000000))
                .clickable(onClick = onDismiss),
        ) {
            AsyncImage(
                model = AppConfig.fileUrl(photo.url),
                contentDescription = photo.description.orEmpty(),
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(56.dp),
            )
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000))))
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val caption = photo.description?.takeIf { it.isNotBlank() }
                    ?: formatPhotoDate(photo.takenAt ?: photo.createdAt).takeIf { it.isNotBlank() }
                    ?: "家庭照片"
                Text(caption, color = Color.White, fontSize = 14.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.height(4.dp))
                Text("${index + 1} / ${photos.size}", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
            }
            if (photos.size > 1) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(12.dp)
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Color(0x66000000))
                        .clickable { index = (index - 1 + photos.size) % photos.size },
                    contentAlignment = Alignment.Center,
                ) { Text("‹", color = Color.White, fontSize = 26.sp) }
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(12.dp)
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Color(0x66000000))
                        .clickable { index = (index + 1) % photos.size },
                    contentAlignment = Alignment.Center,
                ) { Text("›", color = Color.White, fontSize = 26.sp) }
            }
            Text(
                text = "✕",
                color = Color.White,
                fontSize = 18.sp,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(16.dp)
                    .clip(CircleShape)
                    .background(Color(0x66000000))
                    .clickable(onClick = onDismiss)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
    }
}

// ---------- 记账趋势(近半年双柱) ----------

@Composable
internal fun HomeTrendChart(rows: List<HomeTrendRow>, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    val incomeColor = palette.green
    val expenseColor = palette.accent
    val maxVal = rows.maxOfOrNull { maxOf(it.income, it.expense) }?.coerceAtLeast(1.0) ?: 1.0
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().height(112.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            rows.forEach { row ->
                Column(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    verticalArrangement = Arrangement.Bottom,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally),
                    ) {
                        Box(
                            modifier = Modifier
                                .width(9.dp)
                                .fillMaxHeight((row.income / maxVal).toFloat().coerceIn(0.03f, 1f))
                                .clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp))
                                .background(incomeColor),
                        )
                        Box(
                            modifier = Modifier
                                .width(9.dp)
                                .fillMaxHeight((row.expense / maxVal).toFloat().coerceIn(0.03f, 1f))
                                .clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp))
                                .background(expenseColor),
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(row.label, color = palette.text3, fontSize = 10.5.sp, maxLines = 1)
                }
            }
        }
    }
}

/** 暖居 / 桌面通用的寻物结果行点击。 */
internal fun homeItemPath(row: top.ihomy.app.nativeclient.features.item.ItemRow): String =
    listOfNotNull(
        row.houseName?.takeIf { it.isNotBlank() },
        row.roomName?.takeIf { it.isNotBlank() },
        row.furnitureName?.takeIf { it.isNotBlank() } ?: row.position.takeIf { it.isNotBlank() },
    ).joinToString(" / ")

/** web utils/format 的 sleepBars 高度(供桌面健康卡用) */
internal fun homeSleepBarHeight(value: Number?, max: Number): Float {
    if (value == null) return 2f
    val d = value.toDouble()
    if (d.isNaN()) return 2f
    return maxOf(3f, Math.round(d / max.toDouble().coerceAtLeast(1.0) * 28.0).toFloat())
}
