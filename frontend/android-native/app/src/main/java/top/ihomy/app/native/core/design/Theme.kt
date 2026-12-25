package top.ihomy.app.nativeclient.core.design

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import top.ihomy.app.nativeclient.core.theme.Palette
import top.ihomy.app.nativeclient.core.theme.ThemePalettes

val LocalPalette = staticCompositionLocalOf { ThemePalettes.warmDawn }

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
    MaterialTheme(colorScheme = colorScheme, content = content)
}
