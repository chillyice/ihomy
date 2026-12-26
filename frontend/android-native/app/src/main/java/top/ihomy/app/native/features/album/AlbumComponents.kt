package top.ihomy.app.nativeclient.features.album

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import top.ihomy.app.nativeclient.core.design.EpGlyph
import top.ihomy.app.nativeclient.core.design.EpGlyphIcon
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.epClickable

/** 对齐 Web .pick-badge:圆形对勾选择角标 */
@Composable
internal fun AlbumPickBadge(selected: Boolean, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    val shape = CircleShape
    Box(
        modifier = modifier
            .size(24.dp)
            .clip(shape)
            .background(if (selected) palette.leaf else Color.Black.copy(alpha = 0.28f))
            .border(
                2.dp,
                if (selected) palette.leaf else Color.White.copy(alpha = 0.9f),
                shape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            EpGlyphIcon(EpGlyph.Check, tint = palette.card, size = 12.dp)
        }
    }
}

/** 对齐 Web .status-dot:VALID 绿 / MISSING 红 / 其余灰 */
@Composable
internal fun SyncStatusDot(status: String?, modifier: Modifier = Modifier, withBorder: Boolean = false) {
    val palette = LocalPalette.current
    val color = when (status) {
        "VALID" -> Color(0xFF67B26B)
        "MISSING" -> Color(0xFFB96058)
        else -> Color(0xFF9A9A9A)
    }
    val shape = CircleShape
    Box(
        modifier = modifier
            .size(if (withBorder) 12.dp else 8.dp)
            .clip(shape)
            .background(color)
            .then(if (withBorder) Modifier.border(2.dp, palette.bg, shape) else Modifier),
    )
}

/** 对齐 Web .album-vis:可见范围角标 */
@Composable
internal fun AlbumVisBadge(visibility: String, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(visibilityColor(visibility, palette))
            .padding(horizontal = 10.dp, vertical = 2.dp),
    ) {
        Text(
            text = visibilityLabel(visibility),
            color = if (palette.isWarm) {
                if (visibility == "PRIVATE") Color(0xFFFFF7F0) else palette.card
            } else {
                Color.White
            },
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}

/** 视图切换(方块/网格 与 列表),对应 Web .view-toggle */
@Composable
internal fun AlbumViewToggle(
    mode: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    gridTitle: String = AlbumText.VIEW_GRID,
    listTitle: String = AlbumText.VIEW_LIST,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(9.dp)
    Row(
        modifier = modifier
            .clip(shape)
            .background(palette.card)
            .border(1.dp, palette.border, shape)
            .padding(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ViewToggleButton(active = mode == "grid", title = gridTitle, listIcon = false) { onChange("grid") }
        ViewToggleButton(active = mode == "list", title = listTitle, listIcon = true) { onChange("list") }
    }
}

@Composable
private fun ViewToggleButton(active: Boolean, title: String, listIcon: Boolean, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(7.dp)
    val tint = if (active) palette.brand else palette.text2
    Box(
        modifier = Modifier
            .height(28.dp)
            .width(32.dp)
            .clip(shape)
            .background(if (active) palette.brand.copy(alpha = 0.12f) else Color.Transparent)
            .semantics { contentDescription = title }
            .epClickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(14.dp)) {
            val w = size.width
            val h = size.height
            if (listIcon) {
                val barH = h * 0.18f
                val gap = (h - barH * 3) / 2f
                repeat(3) { i ->
                    drawRoundRect(
                        color = tint,
                        topLeft = Offset(0f, i * (barH + gap)),
                        size = Size(w, barH),
                        cornerRadius = CornerRadius(1.2f, 1.2f),
                    )
                }
            } else {
                val cell = w * 0.34f
                val gap = w - cell * 2
                val positions = listOf(
                    Offset(0f, 0f),
                    Offset(cell + gap, 0f),
                    Offset(0f, cell + gap),
                    Offset(cell + gap, cell + gap),
                )
                positions.forEach { pos ->
                    drawRoundRect(
                        color = tint,
                        topLeft = pos,
                        size = Size(cell, cell),
                        cornerRadius = CornerRadius(1.2f, 1.2f),
                    )
                }
            }
        }
    }
}

@Composable
internal fun AlbumPhotoThumb(
    url: String?,
    alt: String,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    useThumbnail: Boolean = true,
) {
    val palette = LocalPalette.current
    val model = if (useThumbnail) albumThumbnailUrl(url) else originalPhotoUrl(url)
    AsyncImage(
        model = model,
        contentDescription = alt,
        contentScale = contentScale,
        modifier = modifier.background(palette.line),
    )
}

/** 相册内面包屑:家庭相册 → 各级父相册(可点) → 当前相册 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AlbumBreadcrumb(
    items: List<Pair<String, (() -> Unit)?>>,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    FlowRow(
        modifier = modifier.padding(bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        items.forEachIndexed { index, (label, onClick) ->
            if (index > 0) {
                Text(text = "/", color = palette.text3, fontSize = 12.sp)
            }
            val isLast = index == items.lastIndex
            Text(
                text = label,
                color = if (isLast) palette.text else palette.text2,
                fontSize = 12.sp,
                fontWeight = if (isLast) FontWeight.Medium else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = if (onClick != null && !isLast) Modifier.epClickable(onClick = onClick) else Modifier,
            )
        }
    }
}

/** 小圆角标签(用于操作提示/统计) */
@Composable
internal fun AlbumPill(
    text: String,
    modifier: Modifier = Modifier,
    tint: Color? = null,
    bg: Color? = null,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(bg ?: Color.Black.copy(alpha = 0.5f))
            .padding(horizontal = 10.dp, vertical = 2.dp),
    ) {
        Text(
            text = text,
            color = tint ?: Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}
