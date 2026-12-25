package top.ihomy.app.nativeclient.features.health

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.LocalPalette

/** Web 正使用的 Element Plus 图标(1024 viewBox),原生侧按同一矢量路径绘制。 */
internal enum class HealthElementIcon(val paths: List<String>) {
    Share(
        listOf(
            "m679.872 348.8-301.76 188.608a127.8 127.8 0 0 1 5.12 52.16l279.936 104.96a128 128 0 1 1-22.464 59.904l-279.872-104.96a128 128 0 1 1-16.64-166.272l301.696-188.608a128 128 0 1 1 33.92 54.272z",
        ),
    ),
    Calendar(
        listOf(
            "M128 384v512h768V192H768v32a32 32 0 1 1-64 0v-32H320v32a32 32 0 0 1-64 0v-32H128v128h768v64zm192-256h384V96a32 32 0 1 1 64 0v32h160a32 32 0 0 1 32 32v768a32 32 0 0 1-32 32H96a32 32 0 0 1-32-32V160a32 32 0 0 1 32-32h160V96a32 32 0 0 1 64 0zm-32 384h64a32 32 0 0 1 0 64h-64a32 32 0 0 1 0-64m0 192h64a32 32 0 1 1 0 64h-64a32 32 0 1 1 0-64m192-192h64a32 32 0 0 1 0 64h-64a32 32 0 0 1 0-64m0 192h64a32 32 0 1 1 0 64h-64a32 32 0 1 1 0-64m192-192h64a32 32 0 1 1 0 64h-64a32 32 0 1 1 0-64m0 192h64a32 32 0 1 1 0 64h-64a32 32 0 1 1 0-64",
        ),
    ),
    Setting(
        listOf(
            "M600.704 64a32 32 0 0 1 30.464 22.208l35.2 109.376c14.784 7.232 28.928 15.36 42.432 24.512l112.384-24.192a32 32 0 0 1 34.432 15.36L944.32 364.8a32 32 0 0 1-4.032 37.504l-77.12 85.12a357 357 0 0 1 0 49.024l77.12 85.248a32 32 0 0 1 4.032 37.504l-88.704 153.6a32 32 0 0 1-34.432 15.296L708.8 803.904c-13.44 9.088-27.648 17.28-42.368 24.512l-35.264 109.376A32 32 0 0 1 600.704 960H423.296a32 32 0 0 1-30.464-22.208L357.696 828.48a352 352 0 0 1-42.56-24.64l-112.32 24.256a32 32 0 0 1-34.432-15.36L79.68 659.2a32 32 0 0 1 4.032-37.504l77.12-85.248a357 357 0 0 1 0-48.896l-77.12-85.248A32 32 0 0 1 79.68 364.8l88.704-153.6a32 32 0 0 1 34.432-15.296l112.32 24.256c13.568-9.152 27.776-17.408 42.56-24.64l35.2-109.312A32 32 0 0 1 423.232 64H600.64zm-23.424 64H446.72l-36.352 113.088-24.512 11.968a294 294 0 0 0-34.816 20.096l-22.656 15.36-116.224-25.088-65.28 113.152 79.68 88.192-1.92 27.136a293 293 0 0 0 0 40.192l1.92 27.136-79.808 88.192 65.344 113.152 116.224-25.024 22.656 15.296a294 294 0 0 0 34.816 20.096l24.512 11.968L446.72 896h130.688l36.48-113.152 24.448-11.904a288 288 0 0 0 34.752-20.096l22.592-15.296 116.288 25.024 65.28-113.152-79.744-88.192 1.92-27.136a293 293 0 0 0 0-40.256l-1.92-27.136 79.808-88.128-65.344-113.152-116.288 24.96-22.592-15.232a288 288 0 0 0-34.752-20.096l-24.448-11.904L577.344 128zM512 320a192 192 0 1 1 0 384 192 192 0 0 1 0-384m0 64a128 128 0 1 0 0 256 128 128 0 0 0 0-256",
        ),
    ),
    CircleCheck(
        listOf(
            "M512 896a384 384 0 1 0 0-768 384 384 0 0 0 0 768m0 64a448 448 0 1 1 0-896 448 448 0 0 1 0 896",
            "M745.344 361.344a32 32 0 0 1 45.312 45.312l-288 288a32 32 0 0 1-45.312 0l-160-160a32 32 0 1 1 45.312-45.312L480 626.752z",
        ),
    ),
    Loading(
        listOf(
            "M512 64a32 32 0 0 1 32 32v192a32 32 0 0 1-64 0V96a32 32 0 0 1 32-32m0 640a32 32 0 0 1 32 32v192a32 32 0 1 1-64 0V736a32 32 0 0 1 32-32m448-192a32 32 0 0 1-32 32H736a32 32 0 1 1 0-64h192a32 32 0 0 1 32 32m-640 0a32 32 0 0 1-32 32H96a32 32 0 0 1 0-64h192a32 32 0 0 1 32 32M195.2 195.2a32 32 0 0 1 45.248 0L376.32 331.008a32 32 0 0 1-45.248 45.248L195.2 240.448a32 32 0 0 1 0-45.248m452.544 452.544a32 32 0 0 1 45.248 0L828.8 783.552a32 32 0 0 1-45.248 45.248L647.744 692.992a32 32 0 0 1 0-45.248M828.8 195.264a32 32 0 0 1 0 45.184L692.992 376.32a32 32 0 0 1-45.248-45.248l135.808-135.808a32 32 0 0 1 45.248 0m-452.544 452.48a32 32 0 0 1 0 45.248L240.448 828.8a32 32 0 0 1-45.248-45.248l135.808-135.808a32 32 0 0 1 45.248 0",
        ),
    ),
}

@Composable
internal fun HealthElementIconView(
    icon: HealthElementIcon,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 16.dp,
    spin: Boolean = false,
) {
    val parsed = remember(icon) {
        icon.paths.mapNotNull { d -> runCatching { PathParser().parsePathString(d).toPath() }.getOrNull() }
    }
    if (spin) {
        val transition = rememberInfiniteTransition(label = "health-icon-spin")
        val angle by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "health-icon-angle",
        )
        HealthElementIconCanvas(
            paths = parsed,
            tint = tint,
            modifier = modifier,
            size = size,
            angle = angle,
        )
    } else {
        HealthElementIconCanvas(
            paths = parsed,
            tint = tint,
            modifier = modifier,
            size = size,
            angle = 0f,
        )
    }
}

@Composable
private fun HealthElementIconCanvas(
    paths: List<Path>,
    tint: Color,
    modifier: Modifier,
    size: Dp,
    angle: Float,
) {
    Canvas(
        modifier = modifier
            .size(size)
            .graphicsLayer { rotationZ = angle },
    ) {
        val factor = this.size.minDimension / 1024f
        scale(factor, factor, pivot = Offset.Zero) {
            paths.forEach { path -> drawPath(path, tint) }
        }
    }
}

/**
 * 带前置图标的 Element Plus 风格按钮。
 * 共享 EpButton 没有图标槽位，这里按同一尺寸、圆角与配色规则补齐 Web 工具栏/设置页里的图标按钮。
 */
@Composable
internal fun HealthButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: EpButtonKind = EpButtonKind.Default,
    small: Boolean = false,
    enabled: Boolean = true,
    dialog: Boolean = false,
    loading: Boolean = false,
    plain: Boolean = false,
    leadingIcon: (@Composable (Color) -> Unit)? = null,
) {
    val palette = LocalPalette.current
    val active = enabled && !loading
    val height = if (small) 28.dp else 34.dp
    val shape = RoundedCornerShape(if (small || dialog) 10.dp else 12.dp)
    val hPad = if (small) 12.dp else if (dialog) 18.dp else 16.dp
    val fontSize = if (small) 12 else if (dialog) 13 else 14
    var bg = Color.Transparent
    var fg = palette.text
    var borderColor = Color.Transparent
    if (!active) {
        if (kind == EpButtonKind.Text || kind == EpButtonKind.DangerText) {
            bg = Color.Transparent
            fg = if (palette.isWarm) {
                palette.text3
            } else if (palette.isDark) {
                Color(0xFFE8DCC8).copy(alpha = 0.30f)
            } else {
                Color(0xFFB0A898)
            }
        } else if (palette.isWarm) {
            bg = palette.line
            fg = palette.text3
        } else if (palette.isDark) {
            bg = Color(0xFFE8DCC8).copy(alpha = 0.06f)
            fg = Color(0xFFE8DCC8).copy(alpha = 0.30f)
        } else {
            bg = Color(0xFFE4DDD0)
            fg = Color(0xFFB0A898)
        }
    } else {
        when (kind) {
            EpButtonKind.Primary -> {
                if (plain) {
                    bg = palette.brand.copy(alpha = 0.10f)
                    borderColor = palette.brand.copy(alpha = 0.45f)
                    fg = palette.brand
                } else {
                    bg = palette.brand
                    fg = palette.brandText
                }
            }
            EpButtonKind.Success -> {
                if (palette.isDark) {
                    bg = Color(0xFF7DBA7D).copy(alpha = 0.15f)
                    borderColor = Color(0xFF7DBA7D).copy(alpha = 0.35f)
                    fg = Color(0xFF7DBA7D)
                } else {
                    bg = Color(0xFF6B9B6B).copy(alpha = 0.12f)
                    borderColor = Color(0xFF6B9B6B).copy(alpha = 0.35f)
                    fg = Color(0xFF4A7A4A)
                }
            }
            EpButtonKind.Info -> {
                if (palette.isDark) {
                    bg = Color.White.copy(alpha = 0.08f)
                    borderColor = Color.White.copy(alpha = 0.16f)
                    fg = Color(0xFFE8DCC8).copy(alpha = 0.72f)
                } else {
                    bg = Color(0xFF3A2E22).copy(alpha = 0.06f)
                    borderColor = Color(0xFF3A2E22).copy(alpha = 0.16f)
                    fg = Color(0xFF5C4C3D)
                }
            }
            EpButtonKind.Danger -> {
                if (palette.isDark) {
                    bg = Color(0xFFC97474).copy(alpha = 0.15f)
                    fg = palette.danger
                } else {
                    bg = Color(0xFFF9ECEA)
                    fg = Color(0xFFB96058)
                }
                if (plain) borderColor = fg.copy(alpha = 0.35f)
            }
            EpButtonKind.DangerText -> {
                bg = Color.Transparent
                fg = if (palette.isDark) palette.danger else Color(0xFFB96058)
            }
            EpButtonKind.Text -> {
                bg = Color.Transparent
                fg = if (palette.isWarm) palette.text else if (palette.isDark) Color(0xFFE8DCC8) else Color(0xFF5C4C3D)
            }
            EpButtonKind.Default -> {
                if (palette.isWarm) {
                    bg = palette.line
                    fg = palette.text
                } else if (palette.isDark) {
                    bg = Color.White.copy(alpha = 0.12f)
                    fg = Color(0xFFE8DCC8)
                } else {
                    bg = Color(0xFFF3EEE6)
                    fg = if (dialog) Color(0xFF3A2E22) else Color(0xFF5C4C3D)
                }
                borderColor = palette.border
            }
        }
    }
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .height(height)
            .clip(shape)
            .background(bg, shape)
            .border(1.dp, borderColor, shape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = active,
                onClick = onClick,
            )
            .padding(horizontal = hPad),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(if (small) 11.dp else 13.dp),
                    color = fg,
                    strokeWidth = 1.6.dp,
                )
            } else if (leadingIcon != null) {
                leadingIcon(fg)
            }
            Text(
                text = text,
                color = fg,
                fontSize = fontSize.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )
        }
    }
}
