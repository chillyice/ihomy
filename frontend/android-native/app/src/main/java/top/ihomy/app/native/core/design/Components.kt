package top.ihomy.app.nativeclient.core.design

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import top.ihomy.app.nativeclient.R
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.theme.Palette
import top.ihomy.app.nativeclient.core.theme.ThemePalettes

/** 对齐 Web background-size，默认纸纹为 128dp，日记本布纹为 96/110dp。 */
@Composable
internal fun rememberTiledBrush(@DrawableRes resId: Int, tileDp: Int = 128): Brush? {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    return remember(resId, density, tileDp) {
        runCatching {
            val raw = BitmapFactory.decodeResource(context.resources, resId)
            if (raw == null) {
                null
            } else {
                val target = (tileDp * density).toInt().coerceAtLeast(64)
                val scaled = if (raw.width == target && raw.height == target) {
                    raw
                } else {
                    Bitmap.createScaledBitmap(raw, target, target, true)
                }
                ShaderBrush(ImageShader(scaled.asImageBitmap(), TileMode.Repeated, TileMode.Repeated))
            }
        }.getOrNull()
    }
}

/**
 * 页面大底,对应 web 暖居的纸纹承托面(`--home-paper-ground`):
 * 首页在 128dp 纤维上铺背景色薄纱。业务页使用书页色洗和右上角椭圆提亮。
 * 光尘用纯色 bg;流动玻璃用柔和渐变近似极光底。
 */
@Composable
fun Modifier.paperGround(
    palette: Palette = LocalPalette.current,
    home: Boolean = false,
): Modifier {
    val grain = rememberTiledBrush(R.drawable.paper_grain)
    return when {
        palette.isWarm && grain != null -> drawBehind {
            drawRect(palette.bg)
            drawRect(brush = grain)
            if (home) {
                drawRect(palette.bg.copy(alpha = 0.76f))
            } else {
                val wash = palette.card.copy(alpha = if (palette.isDark) 0.91f else 0.78f)
                drawRect(wash)
                if (!size.isEmpty()) {
                    // CSS radial-gradient(ellipse at 68% 12%, wash, transparent 80%)
                    val center = Offset(size.width * 0.68f, size.height * 0.12f)
                    val radius = center.x * kotlin.math.sqrt(2f) * 0.8f
                    clipRect {
                        scale(scaleX = 1f, scaleY = (size.height - center.y) / center.x, pivot = center) {
                            drawCircle(
                                brush = Brush.radialGradient(listOf(wash, wash.copy(alpha = 0f)), center, radius),
                                radius = radius,
                                center = center,
                            )
                        }
                    }
                }
            }
        }
        palette.isLiquid -> background(
            Brush.linearGradient(
                listOf(palette.bg, palette.bg2, palette.card.copy(alpha = 0.9f)),
            ),
        )
        else -> background(palette.bg)
    }
}

/**
 * 导航/页头/底栏的暖居书布面,对应 web `html.warm-paper-page` 下 mobile-header、mobile-tabbar、
 * gc-side 的 `card-2 + album-bookcloth`;其余主题用半透卡片色近似毛玻璃条。
 */
@Composable
fun Modifier.clothBackground(palette: Palette = LocalPalette.current): Modifier {
    val cloth = rememberTiledBrush(R.drawable.album_bookcloth)
    return when {
        palette.isWarm && cloth != null -> drawBehind {
            drawRect(palette.card2)
            drawRect(brush = cloth, blendMode = BlendMode.Softlight)
        }
        palette.isWarm -> background(palette.card2)
        palette.isLiquid -> background(palette.card.copy(alpha = 0.72f))
        palette.isDark -> background(palette.card.copy(alpha = 0.92f))
        else -> background(Color.White.copy(alpha = 0.92f))
    }
}

@Composable
fun IhomyCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    padding: PaddingValues = PaddingValues(18.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(
        when {
            palette.isWarm -> 16.dp
            palette.isLiquid -> 18.dp
            else -> 10.dp
        },
    )
    val shadowColor = when {
        palette.isWarm && !palette.isDark -> Color(0x247A5A3C)
        palette.isDark -> Color(0x66000000)
        palette.isLiquid -> Color(0x24183460)
        else -> Color(0x143A2E22)
    }
    val background = if (palette.isLiquid) {
        Brush.verticalGradient(
            listOf(palette.card.copy(alpha = 0.94f), palette.card2.copy(alpha = 0.88f)),
        )
    } else {
        Brush.verticalGradient(listOf(palette.card, palette.card))
    }
    val borderBrush = if (palette.isLiquid) {
        Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = if (palette.isDark) 0.20f else 0.75f),
                palette.border,
            ),
        )
    } else {
        Brush.verticalGradient(listOf(palette.border, palette.border))
    }
    val interaction = remember { MutableInteractionSource() }
    Column(
        modifier = modifier
            .shadow(
                elevation = if (palette.isWarm) 6.dp else 3.dp,
                shape = shape,
                ambientColor = shadowColor,
                spotColor = shadowColor,
                clip = false,
            )
            .clip(shape)
            .background(background, shape)
            .border(1.dp, borderBrush, shape)
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = interaction,
                        indication = null,
                        onClick = onClick,
                    )
                } else {
                    Modifier
                },
            )
            .padding(padding),
        content = content,
    )
}

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
) {
    val palette = LocalPalette.current
    Button(
        onClick = onClick,
        enabled = enabled && !loading,
        modifier = modifier
            .fillMaxWidth()
            .height(46.dp),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = palette.brand,
            contentColor = palette.brandText,
            disabledContainerColor = palette.card2,
            disabledContentColor = palette.text3,
        ),
        contentPadding = PaddingValues(horizontal = 16.dp),
        elevation = null,
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = palette.brandText,
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(12.dp)
    val interaction = remember { MutableInteractionSource() }
    val bg = when {
        palette.isWarm -> palette.line
        palette.isDark -> Color.White.copy(alpha = 0.12f)
        else -> palette.card2
    }
    val fg = when {
        palette.isWarm -> palette.text
        palette.isDark -> Color(0xFFE8DCC8)
        else -> palette.text
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(shape)
            .background(if (enabled) bg else palette.card2)
            .then(if (palette.isWarm) Modifier.border(1.dp, palette.line, shape) else Modifier)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (enabled) fg else palette.text3,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
fun IhomyTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    singleLine: Boolean = true,
    password: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Next,
    enabled: Boolean = true,
) {
    val palette = LocalPalette.current
    var visible by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    Column(modifier = modifier.fillMaxWidth()) {
        if (label.isNotBlank()) {
            Text(
                text = label,
                color = palette.text2,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
            Spacer(Modifier.height(6.dp))
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            singleLine = singleLine,
            textStyle = TextStyle(color = palette.text, fontSize = 15.sp),
            cursorBrush = SolidColor(palette.brand),
            visualTransformation = if (password && !visible) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = imeAction),
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { focused = it.isFocused },
            decorationBox = { innerTextField ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 46.dp)
                        .clip(shape)
                        .background(if (enabled) palette.card else palette.card2)
                        .border(1.dp, if (focused) palette.brand else palette.border, shape)
                        .padding(horizontal = 12.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        if (value.isEmpty() && placeholder != null) {
                            Text(
                                text = placeholder,
                                color = palette.text3,
                                fontSize = 15.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        innerTextField()
                    }
                    if (password) {
                        Text(
                            text = if (visible) "隐藏" else "显示",
                            color = palette.brand,
                            fontSize = 13.sp,
                            modifier = Modifier
                                .clickable { visible = !visible }
                                .padding(start = 8.dp, top = 4.dp, bottom = 4.dp),
                        )
                    }
                }
            },
        )
    }
}

/**
 * web `.section-label`:16sp/600,左侧 3px 叶绿竖条 + padding-left 10px。
 * 默认不带外边距(放进工具栏时 web 也是 margin 0),需要间距由调用方或 GcCardHeading 处理。
 */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    Text(
        text = text,
        color = palette.text,
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = modifier
            .drawBehind {
                val barWidth = 3.dp.toPx()
                drawRect(
                    color = palette.leaf,
                    topLeft = androidx.compose.ui.geometry.Offset(0f, 0f),
                    size = androidx.compose.ui.geometry.Size(barWidth, size.height),
                )
            }
            .padding(start = 13.dp),
    )
}

@Composable
private fun HeaderGlyphButton(glyph: EpGlyph, label: String, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(if (palette.isLiquid) CircleShape else RoundedCornerShape(10.dp))
            .semantics { contentDescription = label }
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        EpGlyphIcon(
            glyph = glyph,
            tint = if (palette.isDark && !palette.isLiquid) Color(0xFFE8DCC8) else palette.text,
            size = 18.dp,
        )
    }
}

/**
 * 页头:手机沿用 web MobileHeader(48dp + 安全区、书布/半透底、44dp 返回与首页键、16sp 标题);
 * 平板沿用 web 桌面页头(主区内的 22sp 页码式标题,不带固定条)。
 */
@Composable
fun PageHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    if (device.isTablet) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (onBack != null) {
                val shape = RoundedCornerShape(10.dp)
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(shape)
                        .background(palette.card)
                        .border(1.dp, palette.border, shape)
                        .semantics { contentDescription = "返回" }
                    .clickable(role = Role.Button, onClick = onBack),
                    contentAlignment = Alignment.Center,
                ) {
                    EpGlyphIcon(
                        glyph = EpGlyph.ArrowLeft,
                        tint = palette.text2,
                        size = 16.dp,
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = palette.text,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle != null) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        color = palette.text2,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            actions()
        }
        return
    }

    val goHome = LocalGoHome.current
    val headerOnDark = palette.isDark && !palette.isLiquid
    Column(
        modifier = modifier
            .fillMaxWidth()
            .mobileBar(palette, top = true),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .then(if (palette.isLiquid) Modifier else Modifier.padding(start = 8.dp, end = 12.dp)),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (onBack != null) {
                HeaderGlyphButton(EpGlyph.ArrowLeft, "返回", onBack)
            }
            if (onBack != null && goHome != null) {
                HeaderGlyphButton(EpGlyph.HomeFilled, "首页", goHome)
            }
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (title.isNotBlank() && !LocalMobileTabHasActive.current) {
                    Box(
                        modifier = Modifier
                            .padding(end = 7.dp)
                            .size(7.dp)
                            .clip(RoundedCornerShape(topStart = 2.dp, topEnd = 6.dp, bottomEnd = 2.dp, bottomStart = 6.dp))
                            .background(palette.leaf),
                    )
                }
                Text(
                    text = title,
                    color = if (headerOnDark) Color(0xFFE8DCC8) else palette.text,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                content = actions,
            )
        }
    }
}

@Composable
fun LoadingState(modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    Box(modifier = modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = palette.brand, strokeWidth = 2.5.dp)
    }
}

@Composable
fun EmptyState(text: String, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    Box(modifier = modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, color = palette.text3, fontSize = 14.sp)
    }
}

@Composable
fun ErrorState(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    Column(
        modifier = modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(message, color = palette.danger, fontSize = 14.sp)
        SecondaryButton(text = "重试", onClick = onRetry, modifier = Modifier.width(140.dp))
    }
}

@Composable
fun Avatar(name: String, avatarUrl: String?, size: Dp = 40.dp, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    val url = AppConfig.fileUrl(avatarUrl)
    if (url != null) {
        AsyncImage(
            model = url,
            contentDescription = name,
            contentScale = ContentScale.Crop,
            modifier = modifier.size(size).clip(CircleShape),
        )
    } else {
        Box(
            modifier = modifier
                .size(size)
                .clip(CircleShape)
                .background(palette.leafWash),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = name.take(1).ifBlank { "我" },
                color = palette.leafInk,
                fontSize = (size.value * 0.42f).sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
fun TagChip(text: String, color: Color = LocalPalette.current.primary, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (palette.isDark) color.copy(alpha = 0.18f) else color.copy(alpha = 0.10f))
            .padding(horizontal = 8.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = color,
        )
    }
}

@Composable
fun SmallPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val palette = LocalPalette.current
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(34.dp),
        shape = RoundedCornerShape(10.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = palette.brand,
            contentColor = palette.brandText,
            disabledContainerColor = palette.card2,
            disabledContentColor = palette.text3,
        ),
        contentPadding = PaddingValues(horizontal = 14.dp),
        elevation = null,
    ) {
        Text(text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** 单选/筛选用的胶囊按钮,选中态对齐 web el-radio-button 的叶绿高亮 */
@Composable
fun ChoiceChip(
    text: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(if (selected) palette.leafWash else palette.card2)
            .border(1.dp, if (selected) palette.leaf else palette.border, shape)
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 12.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = when {
                !enabled -> palette.text3
                selected -> palette.leafInk
                else -> palette.text2
            },
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

@Composable
fun IhomySwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val palette = LocalPalette.current
    val position by animateDpAsState(if (checked) 20.dp else 0.dp, label = "switch")
    // Web 的轨道 40×20、圆钮 16，点击区域保留 48dp，支持读屏与键盘切换。
    Box(
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
            .alpha(if (enabled) 1f else 0.6f),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(width = 40.dp, height = 20.dp)
                .background(if (checked) palette.brand else palette.border, CircleShape)
                .padding(2.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(Modifier.offset(x = position).size(16.dp).background(Color.White, CircleShape))
        }
    }
}

@Composable
fun OnlineDot(online: Boolean, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    Box(
        modifier = modifier
            .size(10.dp)
            .clip(CircleShape)
            .background(if (online) palette.green else palette.text3),
    )
}
