package top.ihomy.app.nativeclient.features.diary

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import top.ihomy.app.nativeclient.features.chat.ChatIcon
import top.ihomy.app.nativeclient.features.chat.ChatIconView
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.models.DiaryItem
import top.ihomy.app.nativeclient.core.theme.Palette

/** 日记信纸单页:1:1 移植 DiaryPage.vue(页眉日期/心情天气 + 正文裁剪窗口 + 页脚页码)。 */
@Composable
fun DiarySheet(
    entry: DiaryItem?,
    pageIndex: Int,
    first: Boolean,
    no: Int,
    side: String,
    canEdit: Boolean,
    canDelete: Boolean,
    shareable: Boolean,
    loggedIn: Boolean,
    onAction: (String) -> Unit,
    modifier: Modifier = Modifier,
    photos: List<String> = emptyList(),
) {
    val palette = LocalPalette.current
    val shape = when (side) {
        "left" -> RoundedCornerShape(topStart = 14.dp, bottomStart = 14.dp, topEnd = 3.dp, bottomEnd = 3.dp)
        "right" -> RoundedCornerShape(topStart = 3.dp, bottomStart = 3.dp, topEnd = 14.dp, bottomEnd = 14.dp)
        else -> RoundedCornerShape(14.dp)
    }
    val ruling = palette.brand.copy(alpha = 0.21f)
    val strokes = remember(entry?.doodle) { parseDiaryDoodle(entry?.doodle) }
    val extentY = remember(strokes) { diaryDoodleExtentY(strokes) }

    Column(
        modifier = modifier
            .width(DIARY_PAPER_W.dp)
            .clip(shape)
            .drawBehind {
                val w = size.width
                val h = size.height
                drawRect(palette.card)
                // 页边印线
                if (palette.isWarm) {
                    val m = palette.danger.copy(alpha = 0.30f)
                    drawRect(m, topLeft = Offset(13.dp.toPx(), 0f), size = Size(1.dp.toPx(), h))
                    drawRect(m, topLeft = Offset(17.dp.toPx(), 0f), size = Size(1.dp.toPx(), h))
                } else {
                    val m = palette.brand.copy(alpha = 0.29f)
                    drawRect(m, topLeft = Offset(16.dp.toPx(), 0f), size = Size(1.dp.toPx(), h))
                }
                // 书脊阴影
                val shadowW = 42.dp.toPx()
                val shadowColor = if (palette.isDark) Color.Black.copy(alpha = 0.20f) else Color(0xFF3A2E22).copy(alpha = 0.08f)
                if (side == "left") {
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(Color.Transparent, shadowColor),
                            startX = w - shadowW,
                            endX = w,
                        ),
                        topLeft = Offset(w - shadowW, 0f),
                        size = Size(shadowW, h),
                    )
                } else if (side == "right") {
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(shadowColor, Color.Transparent),
                            startX = 0f,
                            endX = shadowW,
                        ),
                        topLeft = Offset(0f, 0f),
                        size = Size(shadowW, h),
                    )
                }
                // 边框(inset 1px border)
                drawRoundRect(
                    color = palette.border,
                    size = Size(w, h),
                    cornerRadius = CornerRadius(14.dp.toPx()),
                    style = Stroke(1.dp.toPx()),
                )
            },
    ) {
        // 页眉
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(start = 24.dp, end = 24.dp, top = 8.dp),
        ) {
            if (entry != null && first) {
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom,
                ) {
                    val createdAt = entry.createdAt.orEmpty()
                    Column(
                        modifier = Modifier.padding(bottom = 3.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        HeaderUnderlineLine(text = createdAt.take(10), palette = palette, width = 100.dp)
                        HeaderUnderlineLine(text = createdAt.drop(11).take(5), palette = palette, width = 100.dp)
                    }
                    Column {
                        MoodWeatherLine(icon = entry.mood ?: "😊", label = diaryMoodLabel(entry.mood), palette = palette)
                        MoodWeatherLine(icon = entry.weather ?: "☀️", label = diaryWeatherLabel(entry.weather), palette = palette)
                    }
                }
                if (canEdit || canDelete || shareable) {
                    Row(
                        modifier = Modifier.align(Alignment.TopEnd).padding(top = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (canEdit) {
                            SheetIcon(Icons.Filled.Edit, "编辑", palette.text2) { onAction("edit") }
                        }
                        if (canDelete) {
                            SheetIcon(Icons.Filled.Delete, "删除", palette.danger) { onAction("delete") }
                        }
                        if (shareable && loggedIn) {
                            SheetIcon(Icons.Filled.Share, "分享", palette.text2) { onAction("share") }
                            if (entry.visibility != "PRIVATE" && entry.authorId != null) {
                                Box(
                                    modifier = Modifier.size(28.dp).clip(RoundedCornerShape(6.dp))
                                        .semantics { contentDescription = "分享到聊天" }
                                        .epClickable { onAction("chat-share") },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    ChatIconView(ChatIcon.ChatDot, tint = palette.text2, size = 15.dp)
                                }
                            }
                        }
                    }
                }
            }
        }

        // 正文裁剪窗口(504dp = 18 行)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(DIARY_PAGE_H.dp)
                .clipToBounds()
                .drawBehind {
                    val y0 = 0f
                    var y = DIARY_LINE_H.dp.toPx()
                    while (y <= DIARY_PAGE_H.dp.toPx() + 0.5f) {
                        drawLine(ruling, Offset(24.dp.toPx(), y), Offset(size.width - 24.dp.toPx(), y), 1.dp.toPx())
                        y += DIARY_LINE_H.dp.toPx()
                    }
                },
        ) {
            if (photos.isNotEmpty()) {
                DiaryImagePage(photos)
            } else if (entry != null) {
                val offsetY = -(pageIndex * DIARY_PAGE_H).dp
                // 只裁外层的 18 行窗口；正文必须先完成全高布局，再按页偏移。
                Box(modifier = Modifier.wrapContentHeight(Alignment.Top, unbounded = true).offset(y = offsetY)) {
                    Text(
                        text = entry.content,
                        color = palette.text,
                        fontSize = 16.sp,
                        lineHeight = 28.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                    )
                }
                if (strokes.isNotEmpty()) {
                    val h = maxOf(extentY, 1f).dp
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .wrapContentHeight(Alignment.Top, unbounded = true)
                            .height(h)
                            .offset(y = offsetY),
                    ) {
                        drawDiaryMarkStrokes(strokes, palette.isDark)
                        drawDiaryInkStrokes(strokes)
                    }
                }
            }
        }

        // 页脚
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 30.dp)
                .drawBehind {
                    drawLine(ruling, Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx())
                }
                .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(modifier = Modifier.width(64.dp)) {
                if (entry != null && first) {
                    when (entry.visibility) {
                        "PRIVATE" -> VisTag("仅自己", private = true, palette = palette)
                        "PUBLIC" -> VisTag("公开", private = false, palette = palette)
                    }
                }
            }
            Text(
                text = "· $no ·",
                color = palette.text2.copy(alpha = 0.6f),
                fontSize = 12.sp,
            )
            Box(modifier = Modifier.width(64.dp), contentAlignment = Alignment.CenterEnd) {
                if (entry != null && first) {
                    Text(
                        text = "${entry.content.length} 字",
                        color = palette.text2.copy(alpha = 0.5f),
                        fontSize = 11.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun HeaderUnderlineLine(text: String, palette: Palette, width: androidx.compose.ui.unit.Dp) {
    Column {
        Text(
            text = text,
            color = palette.text,
            fontSize = 13.sp,
            lineHeight = 24.sp,
            modifier = Modifier.width(width),
        )
        Box(
            modifier = Modifier
                .width(width)
                .height(1.dp)
                .drawBehind { drawLine(palette.brand.copy(alpha = 0.21f), Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx()) },
        )
    }
}

@Composable
private fun MoodWeatherLine(icon: String, label: String, palette: Palette) {
    Column(modifier = Modifier.width(80.dp)) {
        Row(
            modifier = Modifier.height(28.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Text(text = icon, fontSize = 16.sp, lineHeight = 16.sp)
            Text(text = label, color = palette.text, fontSize = 13.sp, lineHeight = 28.sp)
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .drawBehind { drawLine(palette.brand.copy(alpha = 0.21f), Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx()) },
        )
    }
}

@Composable
private fun SheetIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    tint: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(RoundedCornerShape(6.dp))
            .epClickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = tint,
            modifier = Modifier.size(15.dp),
        )
    }
}

@Composable
private fun VisTag(text: String, private: Boolean, palette: Palette) {
    val shape = RoundedCornerShape(8.dp)
    val bg = if (private) {
        if (palette.isDark) Color.White.copy(alpha = 0.06f) else Color(0xFF3A2E22).copy(alpha = 0.06f)
    } else {
        if (palette.isDark) Color(0xFF7DBA7D).copy(alpha = 0.12f) else Color(0xFF6B9B6B).copy(alpha = 0.10f)
    }
    val fg = if (private) {
        if (palette.isDark) Color(0xFFE8DCC8).copy(alpha = 0.5f) else palette.text2
    } else {
        if (palette.isDark) Color(0xFF7DBA7D) else Color(0xFF6B9B6B)
    }
    val borderColor = if (private) {
        if (palette.isDark) Color.White.copy(alpha = 0.06f) else Color(0xFF3A2E22).copy(alpha = 0.10f)
    } else {
        if (palette.isDark) Color(0xFF7DBA7D).copy(alpha = 0.12f) else Color(0xFF6B9B6B).copy(alpha = 0.15f)
    }
    Box(
        modifier = Modifier
            .drawBehind {
                drawRoundRect(bg, cornerRadius = CornerRadius(8.dp.toPx()))
                drawRoundRect(borderColor, cornerRadius = CornerRadius(8.dp.toPx()), style = Stroke(1.dp.toPx()))
            }
            .padding(horizontal = 8.dp, vertical = 1.dp),
    ) {
        Text(text = text, color = fg, fontSize = 11.sp, lineHeight = 16.5.sp)
    }
}
