package top.ihomy.app.nativeclient.core.design

import android.graphics.BitmapFactory
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.ihomy.app.nativeclient.R
import top.ihomy.app.nativeclient.core.theme.Palette
import top.ihomy.app.nativeclient.core.theme.ThemePalettes

/**
 * 暖居手绘卡纸(对照 main.css `painted-card*.webp` 的 9 宫格 border-image)。
 * 分片顺序按 CSS border-image-slice:上 右 下 左;绘制宽度按 border-image-width。
 */
enum class PaintedPaper(
    @DrawableRes val resId: Int,
    val sliceTop: Int,
    val sliceRight: Int,
    val sliceBottom: Int,
    val sliceLeft: Int,
    val widthTopDp: Int,
    val widthRightDp: Int,
    val widthBottomDp: Int,
    val widthLeftDp: Int,
) {
    Card(
        resId = R.drawable.painted_card,
        sliceTop = 48,
        sliceRight = 124,
        sliceBottom = 72,
        sliceLeft = 48,
        widthTopDp = 12,
        widthRightDp = 30,
        widthBottomDp = 18,
        widthLeftDp = 12,
    ),
    Pressed(
        resId = R.drawable.painted_card_pressed,
        sliceTop = 106,
        sliceRight = 54,
        sliceBottom = 46,
        sliceLeft = 132,
        widthTopDp = 24,
        widthRightDp = 12,
        widthBottomDp = 12,
        widthLeftDp = 31,
    ),
    Laid(
        resId = R.drawable.painted_card_laid,
        sliceTop = 38,
        sliceRight = 38,
        sliceBottom = 60,
        sliceLeft = 59,
        widthTopDp = 10,
        widthRightDp = 10,
        widthBottomDp = 15,
        widthLeftDp = 15,
    ),
}

@Composable
private fun rememberPaintedBitmap(@DrawableRes resId: Int): ImageBitmap? {
    val context = LocalContext.current
    return remember(resId) {
        runCatching {
            BitmapFactory.decodeResource(context.resources, resId)?.asImageBitmap()
        }.getOrNull()
    }
}

// main.css 的卡纸色调只处理图像 RGB，保留纸边的透明度。
// 暮色顺序为 brightness(.6) contrast(2.4) brightness(.44) saturate(.72)。
private fun paperTone(dark: Boolean): ColorFilter {
    val saturation = if (dark) 0.72f else 0.78f
    val gain = if (dark) 0.6f * 2.4f * 0.44f else 1f
    val offset = if (dark) 255f * (1f - 2.4f) * 0.5f * 0.44f else 0f
    val channel = saturation * gain
    val gray = (1f - saturation) * gain
    val red = 0.213f * gray
    val green = 0.715f * gray
    val blue = 0.072f * gray
    return ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(
        red + channel, green, blue, 0f, offset,
        red, green + channel, blue, 0f, offset,
        red, green, blue + channel, 0f, offset,
        0f, 0f, 0f, 1f, 0f,
    )))
}

/** 把 9 宫格卡纸铺在当前绘制区域内(CSS `border-image ... fill / widths stretch`)。 */
@Composable
fun Modifier.paintedPaper(
    paper: PaintedPaper = PaintedPaper.Card,
    palette: Palette = LocalPalette.current,
    toolbar: Boolean = false,
): Modifier {
    val bitmap = rememberPaintedBitmap(paper.resId)
    val tone = remember(palette.isDark) { paperTone(palette.isDark) }
    val density = LocalDensity.current.density
    if (bitmap == null) {
        return background(palette.card)
    }
    return drawBehind {
        val w = size.width
        val h = size.height
        val srcW = bitmap.width.toFloat()
        val srcH = bitmap.height.toFloat()
        val srcX = floatArrayOf(0f, paper.sliceLeft.toFloat(), srcW - paper.sliceRight, srcW)
        val srcY = floatArrayOf(0f, paper.sliceTop.toFloat(), srcH - paper.sliceBottom, srcH)
        // 工具栏和首页共用压纹位图，但 main.css 的九宫格边宽不同，不能把卡纸边角放大到整行。
        val dl = ((if (toolbar) 20 else paper.widthLeftDp) * density).coerceAtMost(w / 2f)
        val dr = ((if (toolbar) 9 else paper.widthRightDp) * density).coerceAtMost(w / 2f)
        val dt = ((if (toolbar) 12 else paper.widthTopDp) * density).coerceAtMost(h / 2f)
        val db = ((if (toolbar) 9 else paper.widthBottomDp) * density).coerceAtMost(h / 2f)
        val dstX = floatArrayOf(0f, dl, w - dr, w)
        val dstY = floatArrayOf(0f, dt, h - db, h)
        for (row in 0 until 3) {
            for (col in 0 until 3) {
                val sx = srcX[col]
                val sy = srcY[row]
                val swPart = srcX[col + 1] - sx
                val shPart = srcY[row + 1] - sy
                val dx = dstX[col]
                val dy = dstY[row]
                val dwPart = dstX[col + 1] - dx
                val dhPart = dstY[row + 1] - dy
                if (swPart > 0f && shPart > 0f && dwPart > 0f && dhPart > 0f) {
                    drawImage(
                        image = bitmap,
                        colorFilter = tone,
                        srcOffset = IntOffset(sx.toInt(), sy.toInt()),
                        srcSize = IntSize(swPart.toInt(), shPart.toInt()),
                        dstOffset = IntOffset(dx.toInt(), dy.toInt()),
                        dstSize = IntSize(dwPart.toInt(), dhPart.toInt()),
                    )
                }
            }
        }
    }
}

/**
 * web `.page` 在三种宿主里的内边距:
 * - 平板主区(`.gc-main` 已给 24): web 暖居 `.gc-main .page` top/left/right 0,底部保留 16;
 * - 手机子页(`.mobile-sub-content .page`): 左右 12、顶部 8(48dp 页头已占位)、底部 12;
 * - 手机根 Tab 页: 四边 12。
 */
@Composable
fun Modifier.webPageInset(subpage: Boolean = false): Modifier {
    val device = LocalDeviceLayout.current
    return if (device.isTablet) {
        padding(start = 0.dp, end = 0.dp, top = 0.dp, bottom = 16.dp)
    } else if (subpage) {
        padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 12.dp)
    } else {
        padding(12.dp)
    }
}

internal val LocalWebToolbar = staticCompositionLocalOf { false }

/** web `.page-toolbar.card`:圆角卡片 + 10×16 内边距 + 12dp 下间距 + wrap/gap 12;暖居压纹卡纸 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WebToolbar(
    modifier: Modifier = Modifier,
    content: @Composable FlowRowScope.() -> Unit,
) {
    val palette = LocalPalette.current
    val base = modifier.fillMaxWidth().padding(bottom = 12.dp)
    val surface = if (palette.isWarm) {
        // 原纸签由切片自身形成描边和阴影，下面不叠加圆角卡片。
        base.paintedPaper(PaintedPaper.Pressed, palette, toolbar = true)
    } else {
        val shape = RoundedCornerShape(10.dp)
        val shadow = if (palette.isDark) Color(0x66000000) else Color(0x1A3A2E22)
        base.shadow(2.dp, shape, ambientColor = shadow, spotColor = shadow, clip = false)
            .clip(shape).background(palette.card, shape).border(1.dp, palette.border, shape)
    }
    CompositionLocalProvider(LocalWebToolbar provides true) {
        FlowRow(
            modifier = surface.padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

/** web `.tb-right`:靠右的一组操作,8dp 间距 */
@Composable
fun ToolbarRight(content: @Composable RowScope.() -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** web `.tb-left`:靠左的一组操作,10dp 间距,可换行 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ToolbarLeft(content: @Composable FlowRowScope.() -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

/**
 * 暖居外壳按钮 `.gc-btn`(WarmLayout.vue):圆角 11、内边距 9×16、13sp/weight 550;
 * `.ghost` 透明底;`.sm` 6×12、12sp、圆角 9;`.primary` 品牌底 + brandText 字。
 */
@Composable
fun GcButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    ghost: Boolean = false,
    small: Boolean = false,
    enabled: Boolean = true,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(if (small) 9.dp else 11.dp)
    val background = when {
        !enabled -> palette.line
        primary -> palette.brand
        ghost -> Color.Transparent
        else -> palette.line
    }
    val foreground = when {
        !enabled -> palette.text3
        primary -> palette.brandText
        else -> if (palette.isWarm) palette.text else palette.text2
    }
    val borderColor = when {
        primary && enabled -> palette.brand
        ghost -> Color.Transparent
        !enabled -> palette.line
        else -> palette.border
    }
    val shadowColor = if (palette.isDark) Color(0xFF000000) else Color(0x2E7A5A3C)
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .heightIn(min = if (LocalWebToolbar.current) 44.dp else 0.dp)
            .then(
                if (primary && enabled) {
                    Modifier.shadow(3.dp, shape, ambientColor = shadowColor, spotColor = shadowColor, clip = false)
                } else {
                    Modifier
                },
            )
            .clip(shape)
            .background(background, shape)
            .border(1.dp, borderColor, shape)
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(
                horizontal = if (small) 12.dp else 16.dp,
                vertical = if (small) 6.dp else 9.dp,
            ),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            color = foreground,
            fontSize = if (small) 12.sp else 13.sp,
            fontWeight = FontWeight(550),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** web `.gc-card-h3`:13sp/650 + 3×12 色条(chip)+ 可选右侧说明(自动 margin-left) */
@Composable
fun GcCardHeading(
    title: String,
    modifier: Modifier = Modifier,
    chip: Color = WarmBlobColor(1, LocalPalette.current),
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val palette = LocalPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .height(12.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(chip),
        )
        Text(
            text = title,
            color = palette.text,
            fontSize = 13.sp,
            fontWeight = FontWeight(650),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (trailing != null) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                content = trailing,
            )
        }
    }
}

/** web `--blob-N` 五色锚点(卡片色相与图标底) */
fun WarmBlobColor(index: Int, palette: Palette): Color {
    val rgb = when {
        palette.isDark && palette.id == ThemePalettes.WARM -> when (index) {
            1 -> Triple(225, 154, 140)
            2 -> Triple(201, 161, 110)
            3 -> Triple(143, 160, 128)
            4 -> Triple(154, 122, 92)
            else -> Triple(176, 140, 110)
        }
        palette.isDark && palette.id == ThemePalettes.LIQUID -> when (index) {
            1 -> Triple(50, 100, 220)
            2 -> Triple(110, 80, 210)
            3 -> Triple(30, 150, 160)
            4 -> Triple(150, 70, 140)
            else -> Triple(60, 120, 220)
        }
        palette.isDark -> when (index) {
            1 -> Triple(201, 128, 122)
            2 -> Triple(201, 161, 110)
            3 -> Triple(124, 139, 108)
            4 -> Triple(228, 213, 191)
            else -> Triple(176, 140, 110)
        }
        palette.id == ThemePalettes.WARM -> when (index) {
            1 -> Triple(156, 208, 181)
            2 -> Triple(237, 219, 140)
            3 -> Triple(236, 192, 172)
            4 -> Triple(168, 201, 222)
            else -> Triple(192, 216, 168)
        }
        palette.id == ThemePalettes.LIQUID -> when (index) {
            1 -> Triple(130, 180, 255)
            2 -> Triple(190, 160, 255)
            3 -> Triple(110, 215, 200)
            4 -> Triple(255, 200, 220)
            else -> Triple(160, 210, 255)
        }
        else -> when (index) {
            1 -> Triple(182, 199, 177)
            2 -> Triple(244, 219, 170)
            3 -> Triple(221, 204, 178)
            4 -> Triple(211, 221, 195)
            else -> Triple(225, 209, 182)
        }
    }
    return Color(rgb.first, rgb.second, rgb.third)
}

/**
 * Element Plus 表单字段(label-position=top):14sp 标签 + 32dp 高圆角 10 输入框,
 * 背景 card、描边 border、聚焦品牌色描边;密码带「显示/隐藏」。
 */
@Composable
fun WebField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    password: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Next,
    enabled: Boolean = true,
    singleLine: Boolean = true,
) {
    val palette = LocalPalette.current
    var visible by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    Column(modifier = modifier.fillMaxWidth()) {
        if (label.isNotBlank()) {
            Text(
                text = label,
                color = if (palette.isWarm) palette.text else palette.text2,
                fontSize = 14.sp,
                lineHeight = 22.sp,
            )
            Spacer(Modifier.height(2.dp))
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            singleLine = singleLine,
            textStyle = TextStyle(color = palette.text, fontSize = 14.sp),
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
                        .heightIn(min = 32.dp)
                        .clip(shape)
                        .background(if (enabled) palette.card else palette.card2, shape)
                        .border(1.dp, if (focused) palette.brand else palette.border, shape)
                        .padding(horizontal = 11.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        if (value.isEmpty() && placeholder != null) {
                            Text(
                                text = placeholder,
                                color = palette.text3,
                                fontSize = 14.sp,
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
                            fontSize = 12.sp,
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
 * web WarmModeToggle:晨 / 暮 / 自动 三态开关。
 * 点击循环:自动 → 晨 → 暮 → 自动(与 WarmModeToggle.vue cycleMode 一致)。
 */
@Composable
fun WarmModeToggle(
    autoMode: Boolean,
    isDusk: Boolean,
    onSetDawn: () -> Unit,
    onSetDusk: () -> Unit,
    onSetAuto: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    val current = when {
        autoMode -> "auto"
        isDusk -> "dusk"
        else -> "dawn"
    }
    val shape = RoundedCornerShape(11.dp)
    val interaction = remember { MutableInteractionSource() }
    val paper: Color
    val rim: Color
    val ink: Color
    when (current) {
        "dawn" -> {
            paper = Color(0xFFFAE7BC)
            rim = Color(0xFFB79462)
            ink = Color(0xFF654624)
        }
        "dusk" -> {
            paper = Color(0xFF4A3B46)
            rim = Color(0xFF796572)
            ink = Color(0xFFFFF0D6)
        }
        else -> {
            paper = palette.card
            rim = palette.border
            ink = palette.text
        }
    }
    Row(
        modifier = modifier
            .heightIn(min = 44.dp)
            .clip(shape)
            .clickable(interactionSource = interaction, indication = null) {
                when (current) {
                    "auto" -> onSetDawn()
                    "dawn" -> onSetDusk()
                    else -> onSetAuto()
                }
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        val shadowColor = if (palette.isDark) Color(0xFF000000) else Color(0x242E2017)
        Row(
            modifier = Modifier
                .heightIn(min = 36.dp)
                .shadow(2.dp, shape, ambientColor = shadowColor, spotColor = shadowColor, clip = false)
                .clip(shape)
                .background(paper, shape)
                .border(1.dp, rim, shape)
                .padding(horizontal = 13.dp, vertical = 0.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            when (current) {
                "dawn" -> WebGlyphIcon(WebGlyph.Sun, ink, size = 16.dp)
                "dusk" -> WebGlyphIcon(WebGlyph.Moon, ink, size = 16.dp)
                else -> WebGlyphIcon(WebGlyph.Refresh, ink, size = 15.dp)
            }
            Text(
                text = when (current) {
                    "dawn" -> "晨"
                    "dusk" -> "暮"
                    else -> "自动"
                },
                color = ink,
                fontSize = 13.sp,
                fontWeight = FontWeight(650),
                lineHeight = 13.sp,
                maxLines = 1,
            )
        }
    }
}

/** web IhomyWordmark:应用图标 1.25em + 「ihomy」,间距 0.3em */
@Composable
fun IhomyWordmark(fontSize: Int = 26, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy((fontSize * 0.3f).dp),
    ) {
        Image(
            painter = painterResource(R.drawable.ihomy_icon),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.size((fontSize * 1.25f).dp),
        )
        Text(
            text = "ihomy",
            color = palette.primary,
            fontSize = fontSize.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

/** 暖居纸面卡(me-header/me-section 等 `paper-surface`):暖居实卡 + 边框,其余主题半透层 */
@Composable
fun Modifier.paperSurface(
    palette: Palette = LocalPalette.current,
    radius: Int = 14,
): Modifier {
    val shape = RoundedCornerShape(radius.dp)
    val bg = when {
        palette.isWarm -> palette.card
        palette.isDark -> Color.White.copy(alpha = 0.06f)
        else -> Color.White.copy(alpha = 0.5f)
    }
    val borderColor = if (palette.isWarm) palette.border else if (palette.isDark) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.04f)
    return clip(shape).background(bg, shape).border(1.dp, borderColor, shape)
}

/** web `.gc-more`:右侧 11.5sp/600 text3 的文字入口 */
@Composable
fun GcMoreLink(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    Text(
        text = text,
        color = palette.text3,
        fontSize = 11.5.sp,
        fontWeight = FontWeight(600),
        maxLines = 1,
        modifier = modifier
            .clickable(onClick = onClick)
            .padding(start = 4.dp),
    )
}

/** 空白占位(用于 Row 中右侧自动顶开) */
@Composable
fun RowScope.GcSpacer() {
    Spacer(Modifier.weight(1f))
}
