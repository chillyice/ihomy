package top.ihomy.app.nativeclient.core.design

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import top.ihomy.app.nativeclient.core.theme.Palette

/** 对照 MobileHeader、MobileTabBar 和 main.css 的液态玻璃覆盖规则。底部拍摄键可越出背景。 */
@Composable
internal fun Modifier.mobileBar(palette: Palette, top: Boolean): Modifier {
    val safeSides = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
    if (palette.isLiquid) {
        val surface = if (palette.isDark) Color(0xFF14223A) else Color.White
        val edge = if (palette.isDark) Color(0xFFB4CDFF).copy(alpha = 0.16f) else Color.White.copy(alpha = 0.68f)
        val shade = Color(0xFF0E2246).copy(alpha = if (top) 0.16f else 0.20f)
        return windowInsetsPadding(safeSides)
            .then(if (top) Modifier.statusBarsPadding() else Modifier.navigationBarsPadding())
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .shadow(if (top) 10.dp else 14.dp, CircleShape, clip = false, ambientColor = shade, spotColor = shade)
            .background(surface.copy(alpha = 0.62f), CircleShape)
            .border(1.dp, edge, CircleShape)
            .padding(horizontal = if (top) 8.dp else 6.dp)
    }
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
    palette.isLiquid -> (if (palette.isDark) Color(0xFF121E34) else Color(0xFFF6FAFF)).copy(alpha = 0.95f)
    palette.isDark -> palette.card.copy(alpha = 0.92f)
    else -> Color.White.copy(alpha = 0.92f)
}
