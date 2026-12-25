package top.ihomy.app.nativeclient.core.design

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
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
    val colorScheme = if (palette.isDark) {
        darkColorScheme(
            primary = palette.brand,
            onPrimary = palette.brandText,
            primaryContainer = palette.card2,
            onPrimaryContainer = palette.text,
            secondary = palette.leaf,
            onSecondary = palette.brandText,
            background = palette.bg,
            onBackground = palette.text,
            surface = palette.card,
            onSurface = palette.text,
            surfaceVariant = palette.card2,
            onSurfaceVariant = palette.text2,
            outline = palette.border,
            outlineVariant = palette.border,
            error = palette.danger,
            onError = Color.White,
        )
    } else {
        lightColorScheme(
            primary = palette.brand,
            onPrimary = palette.brandText,
            primaryContainer = palette.card2,
            onPrimaryContainer = palette.text,
            secondary = palette.leaf,
            onSecondary = palette.brandText,
            background = palette.bg,
            onBackground = palette.text,
            surface = palette.card,
            onSurface = palette.text,
            surfaceVariant = palette.card2,
            onSurfaceVariant = palette.text2,
            outline = palette.border,
            outlineVariant = palette.border,
            error = palette.danger,
            onError = Color.White,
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
