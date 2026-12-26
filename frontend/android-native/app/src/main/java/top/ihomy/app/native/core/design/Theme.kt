package top.ihomy.app.nativeclient.core.design

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.unit.dp
import top.ihomy.app.nativeclient.core.theme.Palette
import top.ihomy.app.nativeclient.core.theme.ThemePalettes

val LocalPalette = staticCompositionLocalOf { ThemePalettes.warmDawn }

/** 与 web 的圆角档位对齐:弹窗 16dp、大卡 14dp、中控件 12dp、小控件 10dp */
private val IhomyShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(14.dp),
    extraLarge = RoundedCornerShape(16.dp),
)

@Composable
fun IhomyTheme(palette: Palette, content: @Composable () -> Unit) {
    val colorScheme = remember(palette) {
        val base = if (palette.isDark) darkColorScheme() else lightColorScheme()
        // 弹窗、底部面板、菜单和选中项也要使用站内纸色，避免套用 Material 的默认紫灰容器。
        base.copy(
            primary = palette.brand,
            onPrimary = palette.brandText,
            primaryContainer = palette.card2,
            onPrimaryContainer = palette.text,
            inversePrimary = palette.card,
            secondary = palette.leaf,
            onSecondary = palette.brandText,
            secondaryContainer = palette.leafWash.compositeOver(palette.card),
            onSecondaryContainer = palette.leafInk,
            tertiary = palette.accent,
            onTertiary = palette.brandText,
            tertiaryContainer = palette.accent.copy(alpha = 0.12f).compositeOver(palette.card),
            onTertiaryContainer = palette.accent,
            background = palette.bg,
            onBackground = palette.text,
            surface = palette.card,
            onSurface = palette.text,
            surfaceVariant = palette.card2,
            onSurfaceVariant = palette.text2,
            surfaceTint = Color.Transparent,
            surfaceBright = if (palette.isDark) palette.card2 else palette.card,
            surfaceDim = if (palette.isDark) palette.bg else palette.bg2,
            surfaceContainerLowest = palette.bg,
            surfaceContainerLow = palette.card,
            surfaceContainer = palette.card,
            surfaceContainerHigh = palette.card,
            surfaceContainerHighest = palette.card2,
            inverseSurface = palette.text,
            inverseOnSurface = palette.card,
            outline = palette.border,
            outlineVariant = palette.border,
            error = palette.danger,
            onError = if (palette.isDark) palette.bg else Color.White,
            errorContainer = palette.danger.copy(alpha = 0.12f).compositeOver(palette.card),
            onErrorContainer = palette.danger,
        )
    }
    MaterialTheme(colorScheme = colorScheme, shapes = IhomyShapes) {
        CompositionLocalProvider(
            LocalPalette provides palette,
            LocalDeviceLayout provides currentDeviceLayout(),
            content = content,
        )
    }
}
