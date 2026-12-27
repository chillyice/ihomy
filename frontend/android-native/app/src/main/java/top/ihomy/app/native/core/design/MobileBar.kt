package top.ihomy.app.nativeclient.core.design

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import top.ihomy.app.nativeclient.core.theme.Palette

/** 对照 MobileHeader、MobileTabBar 的安全区与分隔线。底部拍摄键可越出背景。 */
@Composable
internal fun Modifier.mobileBar(palette: Palette, top: Boolean): Modifier {
    val safeSides = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
    val divider = if (palette.isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.06f)
    // 分隔线画在栏内，避免把 48/56dp 再撑高一行。
    return clothBackground(palette)
        .drawBehind {
            val stroke = 1.dp.toPx()
            val y = if (top) size.height - stroke / 2 else stroke / 2
            drawLine(divider, Offset(0f, y), Offset(size.width, y), strokeWidth = stroke)
        }
        .windowInsetsPadding(safeSides)
        .then(if (top) Modifier.statusBarsPadding() else Modifier.navigationBarsPadding())
}

internal fun captureRingColor(palette: Palette): Color = when {
    palette.isDark -> palette.card.copy(alpha = 0.92f)
    else -> Color.White.copy(alpha = 0.92f)
}
