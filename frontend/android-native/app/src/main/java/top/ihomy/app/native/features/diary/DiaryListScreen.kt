package top.ihomy.app.nativeclient.features.diary

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpScaffold
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.models.DiaryPage
import top.ihomy.app.nativeclient.core.models.SharedFrom
import top.ihomy.app.nativeclient.features.blog.BlogWriteButton
import top.ihomy.app.nativeclient.features.blog.sharedFromText

private data class DiaryBookItem(
    val authorId: Long,
    val authorName: String,
    val count: Int,
    val latest: String,
    val earliest: String,
    val sharedFrom: SharedFrom? = null,
)

/** 日记本书架:1:1 移植 DiaryList.vue(成员封面网格,点击进入翻书视图)。 */
@Composable
fun DiaryListScreen(
    onBack: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
    onOpenBook: (Long) -> Unit,
    onNewDiary: () -> Unit,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    val loggedIn = env.session.isLoggedIn
    val isTablet = device.isTablet

    var books by remember { mutableStateOf<List<DiaryBookItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf(false) }
    var refreshKey by remember { mutableIntStateOf(0) }

    LaunchedEffect(refreshKey) {
        loading = true
        loadError = false
        try {
            val data = env.api.get<DiaryPage>(
                "/diary/list",
                mapOf("current" to "1", "size" to "200"),
            )
            val map = LinkedHashMap<Long, DiaryBookItem>()
            data.records.forEach { d ->
                val key = d.authorId ?: 0L
                val day = diaryShortDate(d.createdAt)
                val existing = map[key]
                if (existing == null) {
                    map[key] = DiaryBookItem(
                        authorId = key,
                        authorName = d.authorName.orEmpty(),
                        count = 1,
                        latest = day,
                        earliest = day,
                        sharedFrom = d.sharedFrom,
                    )
                } else {
                    map[key] = existing.copy(
                        sharedFrom = d.sharedFrom ?: existing.sharedFrom,
                        count = existing.count + 1,
                        latest = if (existing.latest.isEmpty() || day > existing.latest) day else existing.latest,
                        earliest = if (existing.earliest.isEmpty() || day < existing.earliest) day else existing.earliest,
                    )
                }
            }
            books = map.values.sortedByDescending { it.latest }
        } catch (_: Exception) {
            loadError = true
        } finally {
            loading = false
        }
    }

    EpScaffold(
        title = "日记本",
        onBack = onBack,
        onOpenWeb = onOpenWeb,
        webPath = "/diary",
        onRefresh = { refreshKey++ },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (loggedIn) {
                BlogWriteButton(text = "写日记", onClick = onNewDiary)
            }
        }
        when {
            loading -> Box(
                modifier = Modifier.fillMaxWidth().padding(vertical = 60.dp),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = palette.brand)
            }
            loadError -> Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(text = "加载失败", color = palette.text2, fontSize = 14.sp)
                EpButton(
                    text = "重试",
                    onClick = { refreshKey++ },
                    kind = EpButtonKind.Text,
                    small = true,
                )
            }
            books.isEmpty() -> Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(text = "还没有日记", color = palette.text2, fontSize = 14.sp)
                if (loggedIn) {
                    BlogWriteButton(text = "写第一篇日记", onClick = onNewDiary)
                }
            }
            else -> BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val minCell = if (isTablet) 180.dp else 140.dp
                val hGap = if (isTablet) 22.dp else 14.dp
                val vGap = if (isTablet) 26.dp else 18.dp
                val cols = maxOf(1, ((maxWidth + hGap) / (minCell + hGap)).toInt())
                val cellW = (maxWidth - hGap * (cols - 1)) / cols
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(vGap),
                ) {
                    books.chunked(cols).forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(hGap),
                        ) {
                            row.forEach { book ->
                                NotebookCover(
                                    book = book,
                                    width = cellW,
                                    dark = palette.isDark,
                                    warm = palette.isWarm,
                                    bg = palette.bg,
                                    card = palette.card,
                                    onClick = { onOpenBook(book.authorId) },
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
private fun NotebookCover(
    book: DiaryBookItem,
    width: Dp,
    dark: Boolean,
    warm: Boolean,
    bg: Color,
    card: Color,
    onClick: () -> Unit,
) {
    val art = remember(book.authorId) { diaryJournalArt(book.authorId) }
    val coverShape = RoundedCornerShape(topStart = 5.dp, topEnd = 12.dp, bottomEnd = 12.dp, bottomStart = 5.dp)
    Box(
        modifier = Modifier
            .width(width)
            .aspectRatio(3f / 4f)
            .clip(coverShape)
            .epClickable(onClick = onClick)
            .drawBehind {
                val w = size.width
                val h = size.height
                val baseColor: Color
                when {
                    warm && art == "journal-linen" -> {
                        baseColor = blendColor(Color(0xFFAA976F), bg, 0.68f)
                        drawRect(baseColor)
                        var x = 0f
                        while (x < w) {
                            drawLine(Color.White.copy(alpha = 0.05f), Offset(x, 0f), Offset(x, h), 1.dp.toPx())
                            x += 6.dp.toPx()
                        }
                    }
                    warm && art == "journal-floral" -> {
                        baseColor = blendColor(Color(0xFFA05240), bg, 0.72f)
                        drawRect(baseColor)
                        var x = 0f
                        while (x < w) {
                            drawLine(Color.White.copy(alpha = 0.05f), Offset(x, 0f), Offset(x, h), 1.dp.toPx())
                            x += 6.dp.toPx()
                        }
                    }
                    dark -> {
                        baseColor = Color(0xFF463622)
                        drawRect(
                            brush = Brush.linearGradient(
                                colors = listOf(Color(0xFF5A4630), Color(0xFF463622), Color(0xFF322616)),
                                start = Offset(0f, 0f),
                                end = Offset(w * 0.75f, h),
                            ),
                        )
                    }
                    else -> {
                        baseColor = Color(0xFF8B6F47)
                        drawRect(
                            brush = Brush.linearGradient(
                                colors = listOf(Color(0xFFA8845C), Color(0xFF8B6F47), Color(0xFF6B5435)),
                                start = Offset(0f, 0f),
                                end = Offset(w * 0.75f, h),
                            ),
                        )
                    }
                }
                if (!warm) {
                    var x = 0f
                    while (x < w + h) {
                        drawLine(
                            Color.White.copy(alpha = if (dark) 0f else 0.03f),
                            Offset(x, 0f),
                            Offset(x - h * 0.45f, h),
                            1.dp.toPx(),
                        )
                        x += 8.dp.toPx()
                    }
                }
                // 书脊
                val spineW = if (warm && art == "journal-linen") w * 0.10f else 16.dp.toPx()
                if (warm && art == "journal-linen") {
                    drawRect(color = blendColor(Color(0xFF536977), bg, 0.78f), size = Size(spineW, h))
                    drawLine(
                        color = Color(0xFFB5B4A1),
                        start = Offset(spineW, 0f),
                        end = Offset(spineW, h),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())),
                    )
                } else if (dark) {
                    drawRect(color = Color.Black.copy(alpha = 0.30f), size = Size(spineW, h))
                } else {
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(Color.Black.copy(alpha = 0.32f), Color.Black.copy(alpha = 0.08f)),
                            startX = 0f,
                            endX = spineW,
                        ),
                        size = Size(spineW, h),
                    )
                }
                // 红带
                val bandRight = if (warm && art == "journal-floral") w * 0.09f else 12.dp.toPx()
                val bandW = if (warm && art == "journal-floral") 7.dp.toPx() else 5.dp.toPx()
                val bandX = w - bandRight - bandW
                val bandColor = when {
                    warm && art == "journal-linen" -> Color(0xFF536977)
                    warm && art == "journal-floral" -> Color(0xFF694438)
                    else -> null
                }
                if (bandColor != null) {
                    drawRoundRect(
                        color = bandColor,
                        topLeft = Offset(bandX, 0f),
                        size = Size(bandW, h * 0.92f),
                        cornerRadius = CornerRadius(0f, 3.dp.toPx()),
                    )
                } else {
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(Color(0xBFA8483A), Color(0xBF7A3228)),
                            startY = 0f,
                            endY = h * 0.92f,
                        ),
                        topLeft = Offset(bandX, 0f),
                        size = Size(bandW, h * 0.92f),
                    )
                }
                if (warm && art == "journal-floral") {
                    val insetX = 19.dp.toPx()
                    val insetY = 9.dp.toPx()
                    drawRoundRect(
                        color = Color(0xFFCDA878),
                        topLeft = Offset(insetX, insetY),
                        size = Size(w - insetX - 10.dp.toPx(), h - insetY * 2),
                        cornerRadius = CornerRadius(2.dp.toPx(), 6.dp.toPx()),
                        style = Stroke(width = 3.dp.toPx()),
                    )
                }
            },
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val w = maxWidth
            val h = maxHeight
            val labelBg = if (dark) card.copy(alpha = 0.92f) else Color(0xFFFFFDF8).copy(alpha = 0.94f)
            Column(
                modifier = Modifier
                    .padding(start = w * 0.13f, top = h * 0.16f, end = w * 0.14f)
                    .rotate(-1.2f)
                    .clip(RoundedCornerShape(4.dp))
                    .background(labelBg)
                    .drawBehind {
                        drawRoundRect(
                            color = if (dark) Color(0xFFE8DCC8).copy(alpha = 0.20f) else Color(0xFF3A2E22).copy(alpha = 0.22f),
                            topLeft = Offset(4.dp.toPx(), 4.dp.toPx()),
                            size = Size(size.width - 8.dp.toPx(), size.height - 8.dp.toPx()),
                            cornerRadius = CornerRadius(3.dp.toPx()),
                            style = Stroke(
                                width = 1.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx())),
                            ),
                        )
                    }
                    .padding(start = 12.dp, end = 12.dp, top = 14.dp, bottom = 12.dp),
            ) {
                Text(
                    text = book.authorName.ifBlank { "-" },
                    color = if (dark) Color(0xFFE8DCC8) else Color(0xFF3A2E22),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (book.sharedFrom != null) {
                    Text(
                        text = sharedFromText(book.sharedFrom),
                        color = if (dark) Color(0xFFE8DCC8).copy(alpha = 0.6f) else Color(0xFF7A4B32),
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 3.dp),
                    )
                }
                Text(
                    text = "${book.count} 篇日记",
                    color = if (dark) Color(0xFFE8DCC8).copy(alpha = 0.6f) else Color(0xFF6B5C4A),
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 6.dp),
                )
                Column(modifier = Modifier.padding(top = 4.dp)) {
                    val dateColor = if (dark) Color(0xFFE8DCC8).copy(alpha = 0.45f) else Color(0xFF8A7A64)
                    if (book.count > 1) {
                        Text(
                            text = "起 ${book.earliest}",
                            color = dateColor,
                            fontSize = 11.sp,
                            lineHeight = 16.5.sp,
                        )
                        Text(
                            text = "迄 ${book.latest}",
                            color = dateColor,
                            fontSize = 11.sp,
                            lineHeight = 16.5.sp,
                        )
                    } else {
                        Text(
                            text = book.latest,
                            color = dateColor,
                            fontSize = 11.sp,
                            lineHeight = 16.5.sp,
                        )
                    }
                }
            }
        }
    }
}

private fun blendColor(a: Color, b: Color, weightA: Float): Color =
    Color(
        red = a.red * weightA + b.red * (1 - weightA),
        green = a.green * weightA + b.green * (1 - weightA),
        blue = a.blue * weightA + b.blue * (1 - weightA),
        alpha = 1f,
    )
