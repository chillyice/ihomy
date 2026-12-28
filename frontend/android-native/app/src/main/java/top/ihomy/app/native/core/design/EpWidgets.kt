package top.ihomy.app.nativeclient.core.design

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import kotlin.math.floor

// ---------- 页面脚手架(手机页头 + 平板居中主区 + 可选面包屑) ----------

@Composable
fun EpScaffold(
    title: String,
    onBack: () -> Unit,
    subtitle: String? = null,
    onOpenWeb: ((String, String) -> Unit)? = null,
    webPath: String? = null,
    onRefresh: (() -> Unit)? = null,
    showBreadcrumb: Boolean = true,
    headerActions: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    val isTablet = device.isTablet
    val goHome = LocalGoHome.current
    Column(
        modifier = if (isTablet) Modifier.fillMaxSize() else Modifier.fillMaxSize().paperGround(palette),
    ) {
        if (!isTablet) {
            PageHeader(
                title = title,
                subtitle = subtitle,
                onBack = onBack,
                actions = {
                    headerActions()
                    if (onOpenWeb != null && webPath != null) {
                        WebVersionAction(webPath, title, onOpenWeb)
                    }
                    if (onRefresh != null) {
                        EpHeaderIconAction(onRefresh)
                    }
                },
            )
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .then(
                        if (isTablet) {
                            Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 16.dp)
                        } else {
                            Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 12.dp)
                        },
                    ),
                horizontalAlignment = if (isTablet) Alignment.CenterHorizontally else Alignment.Start,
            ) {
                Column(
                    modifier = if (isTablet) {
                        Modifier.widthIn(max = 1100.dp).fillMaxWidth()
                    } else {
                        Modifier.fillMaxWidth()
                    },
                ) {
                    if (isTablet && !palette.isWarm && showBreadcrumb) {
                        EpBreadcrumb(label = title, onHome = { (goHome ?: onBack)() })
                    }
                    content()
                }
            }
        }
    }
}

/** 平板工具栏左侧的「网页版 + 刷新」;手机已在页头提供 */
@Composable
fun EpTabletToolbarActions(
    title: String,
    webPath: String?,
    onOpenWeb: ((String, String) -> Unit)?,
    onRefresh: (() -> Unit)?,
) {
    if (!LocalDeviceLayout.current.isTablet) return
    EpPageActions(title, webPath, onOpenWeb, onRefresh)
}

@Composable
internal fun EpPageActions(
    title: String,
    webPath: String?,
    onOpenWeb: ((String, String) -> Unit)?,
    onRefresh: (() -> Unit)?,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (onOpenWeb != null && webPath != null) {
            WebVersionAction(webPath, title, onOpenWeb)
        }
        if (onRefresh != null) {
            EpHeaderIconAction(onRefresh)
        }
    }
}

@Composable
private fun WebVersionAction(path: String, title: String, fallback: (String, String) -> Unit) {
    val showWeb = LocalOpenWebVersion.current ?: fallback
    EpHeaderTextAction("网页版", LocalPalette.current.text2) { showWeb(path, title) }
}

@Composable
fun EpHeaderTextAction(text: String, color: Color, onClick: () -> Unit) {
    Text(
        text = text,
        color = color,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .epClickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
    )
}

@Composable
fun EpIconAction(glyph: EpGlyph, label: String, onClick: () -> Unit) {
    val palette = LocalPalette.current
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(RoundedCornerShape(8.dp))
            .semantics { contentDescription = label }
            .epClickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        EpGlyphIcon(glyph, if (glyph == EpGlyph.Delete) palette.danger else palette.text2, size = 15.dp)
    }
}

@Composable
fun EpHeaderIconAction(onClick: () -> Unit) {
    val palette = LocalPalette.current
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(8.dp))
            .semantics { contentDescription = "刷新" }
            .epClickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        WebGlyphIcon(glyph = WebGlyph.Refresh, tint = palette.text2, size = 18.dp)
    }
}

/** 按最小单元宽度自动分列的卡片网格(随父级纵向滚动,避免嵌套 LazyGrid) */
@Composable
fun <T> EpAdaptiveGrid(
    items: List<T>,
    minCellWidth: Dp,
    modifier: Modifier = Modifier,
    spacing: Dp = 16.dp,
    fixedColumns: Int? = null,
    content: @Composable (T) -> Unit,
) {
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val columns = (fixedColumns ?: floor((maxWidth + spacing) / (minCellWidth + spacing)).toInt()).coerceAtLeast(1)
        Column(verticalArrangement = Arrangement.spacedBy(spacing)) {
            items.chunked(columns).forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing),
                ) {
                    rowItems.forEach { item ->
                        Box(modifier = Modifier.weight(1f)) {
                            content(item)
                        }
                    }
                    repeat(columns - rowItems.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

// ---------- Element Plus 风格控件 ----------

enum class EpButtonKind { Primary, Default, Text, Danger, DangerText, Success, Info }

@Composable
fun EpButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: EpButtonKind = EpButtonKind.Default,
    small: Boolean = false,
    enabled: Boolean = true,
    dialog: Boolean = false,
    loading: Boolean = false,
    plain: Boolean = false,
) {
    val palette = LocalPalette.current
    val active = enabled && !loading
    val inToolbar = LocalWebToolbar.current
    val link = kind == EpButtonKind.Text || kind == EpButtonKind.DangerText
    val phone = LocalDeviceLayout.current.isPhone
    val height = when {
        phone && !link && inToolbar -> 34.dp
        phone && !link && (dialog || !small) -> 36.dp
        !link && (inToolbar || dialog) -> 44.dp
        small -> 28.dp
        else -> 34.dp
    }
    val shape = RoundedCornerShape(if (small || dialog) 10.dp else 12.dp)
    val hPad = when {
        phone && (inToolbar || small) -> 9.dp
        phone || small -> 12.dp
        dialog -> 18.dp
        else -> 16.dp
    }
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
                // main.css 的主按钮底色始终覆盖 Element Plus 的 plain 变体。
                bg = palette.brand
                fg = palette.brandText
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
                if (plain) {
                    borderColor = fg.copy(alpha = 0.35f)
                }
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
                    borderColor = palette.line
                } else if (palette.isDark) {
                    bg = Color.White.copy(alpha = 0.12f)
                    fg = Color(0xFFE8DCC8)
                } else {
                    bg = Color(0xFFF3EEE6)
                    fg = if (dialog) Color(0xFF3A2E22) else Color(0xFF5C4C3D)
                }
                if (!palette.isWarm) borderColor = palette.border
            }
        }
    }
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .heightIn(min = height)
            .then(if (inToolbar && !link) Modifier.widthIn(min = if (phone) 34.dp else 44.dp) else Modifier)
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

enum class EpTagKind { Default, Info, Success, Warning, Danger, Label }

@Composable
fun EpTag(
    text: String,
    kind: EpTagKind = EpTagKind.Default,
    color: Color? = null,
    modifier: Modifier = Modifier,
    plain: Boolean = false,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(8.dp)
    var bg = Color.Transparent
    var fg = palette.text
    var borderColor = Color.Transparent
    if (kind == EpTagKind.Label) {
        val base = color ?: Color(0xFFC9807A)
        bg = base
        fg = Color.White
    } else if (palette.isDark) {
        when (kind) {
            EpTagKind.Success -> {
                bg = Color(0xFF7DBA7D).copy(alpha = if (plain) 0.06f else 0.15f)
                borderColor = Color(0xFF7DBA7D).copy(alpha = 0.25f)
                fg = Color(0xFF7DBA7D)
            }
            EpTagKind.Warning -> {
                bg = palette.brand.copy(alpha = if (plain) 0.06f else 0.15f)
                borderColor = palette.brand.copy(alpha = 0.25f)
                fg = palette.brand
            }
            EpTagKind.Danger -> {
                bg = Color(0xFFC97474).copy(alpha = if (plain) 0.06f else 0.15f)
                borderColor = Color(0xFFC97474).copy(alpha = 0.25f)
                fg = palette.danger
            }
            EpTagKind.Info -> {
                bg = Color.White.copy(alpha = if (plain) 0.03f else 0.08f)
                borderColor = Color.White.copy(alpha = 0.16f)
                fg = Color(0xFFE8DCC8).copy(alpha = 0.60f)
            }
            else -> {
                bg = palette.brand.copy(alpha = if (plain) 0.06f else 0.25f)
                borderColor = palette.brand.copy(alpha = 0.25f)
                fg = palette.brand
            }
        }
    } else {
        when (kind) {
            EpTagKind.Success -> {
                bg = Color(0xFF6B9B6B).copy(alpha = if (plain) 0.05f else 0.10f)
                borderColor = Color(0xFF6B9B6B).copy(alpha = 0.25f)
                fg = Color(0xFF4A7A4A)
            }
            EpTagKind.Warning -> {
                bg = Color(0xFF8A6D3B).copy(alpha = if (plain) 0.05f else 0.10f)
                borderColor = Color(0xFF8A6D3B).copy(alpha = 0.25f)
                fg = Color(0xFF8A6D3B)
            }
            EpTagKind.Danger -> {
                bg = Color(0xFFB96058).copy(alpha = if (plain) 0.05f else 0.10f)
                borderColor = Color(0xFFB96058).copy(alpha = 0.25f)
                fg = Color(0xFFB96058)
            }
            EpTagKind.Info -> {
                bg = Color(0xFF3A2E22).copy(alpha = if (plain) 0.03f else 0.06f)
                borderColor = Color(0xFF3A2E22).copy(alpha = 0.16f)
                fg = Color(0xFF5C4C3D)
            }
            else -> {
                bg = palette.brand.copy(alpha = if (plain) 0.04f else 0.08f)
                borderColor = palette.brand.copy(alpha = 0.25f)
                fg = if (kind == EpTagKind.Default && !plain) palette.text else Color(0xFF5C4C3D)
            }
        }
    }
    Box(
        modifier = modifier
            .height(20.dp)
            .clip(shape)
            .background(bg, shape)
            .border(1.dp, borderColor, shape)
            .padding(horizontal = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = fg,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
fun EpCard(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(20.dp),
    radius: Dp? = null,
    dashed: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalPalette.current
    val corner = radius ?: if (palette.isWarm) 16.dp else 10.dp
    val shape = RoundedCornerShape(corner)
    val shadowColor = when {
        palette.isWarm -> Color(0x247A5A3C)
        palette.isDark -> Color(0x66000000)
        else -> Color(0x143A2E22)
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = if (palette.isWarm) 6.dp else 3.dp,
                shape = shape,
                clip = false,
                ambientColor = shadowColor,
                spotColor = shadowColor,
            )
            .clip(shape)
            .background(palette.card, shape)
            .then(
                if (dashed) {
                    Modifier.drawBehind {
                        val stroke = 1.dp.toPx()
                        drawRoundRect(
                            color = palette.border,
                            topLeft = androidx.compose.ui.geometry.Offset(stroke / 2f, stroke / 2f),
                            size = androidx.compose.ui.geometry.Size(
                                size.width - stroke,
                                size.height - stroke,
                            ),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(corner.toPx(), corner.toPx()),
                            style = Stroke(
                                width = stroke,
                                pathEffect = PathEffect.dashPathEffect(
                                    floatArrayOf(4.dp.toPx(), 4.dp.toPx()),
                                ),
                            ),
                        )
                    }
                } else {
                    Modifier.border(1.dp, palette.border, shape)
                },
            )
            .padding(padding),
        content = content,
    )
}

@Composable
fun EpTabs(
    tabs: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    Column(modifier = modifier.fillMaxWidth().padding(bottom = 15.dp)) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(palette.border),
            )
            // 标签宽度由文字决定。横向行内的 fillMaxWidth 会把所有剩余空间分给第一项。
            val state = rememberLazyListState()
            val activeIndex = tabs.indexOfFirst { it.first == selected }
            LaunchedEffect(activeIndex, tabs.size) {
                if (activeIndex < 0) return@LaunchedEffect
                val layout = state.layoutInfo
                val visible = layout.visibleItemsInfo.firstOrNull { it.index == activeIndex }
                if (visible == null || visible.offset < layout.viewportStartOffset ||
                    visible.offset + visible.size > layout.viewportEndOffset
                ) {
                    state.scrollToItem(activeIndex)
                }
            }
            LazyRow(modifier = Modifier.fillMaxWidth().selectableGroup(), state = state) {
                itemsIndexed(tabs, key = { _, tab -> tab.first }) { index, (key, label) ->
                    val active = key == selected
                    Box(
                        modifier = Modifier
                            .selectable(selected = active, role = Role.Tab) { onSelect(key) }
                            .padding(
                                start = if (index == 0) 0.dp else 20.dp,
                                end = if (index == tabs.lastIndex) 0.dp else 20.dp,
                            )
                            .heightIn(min = 42.dp)
                            .drawBehind {
                                if (active) {
                                    val thickness = 2.dp.toPx()
                                    drawRect(
                                        color = palette.leaf,
                                        topLeft = androidx.compose.ui.geometry.Offset(0f, size.height - thickness),
                                        size = androidx.compose.ui.geometry.Size(size.width, thickness),
                                    )
                                }
                            },
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Text(
                            text = label,
                            color = if (active) palette.brand else palette.text,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun EpBreadcrumb(label: String, onHome: () -> Unit) {
    val palette = LocalPalette.current
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.card)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.clip(RoundedCornerShape(4.dp)).epClickable(onClick = onHome),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                EpGlyphIcon(glyph = EpGlyph.HomeFilled, tint = palette.text2, size = 14.dp)
                Text(text = "首页", color = palette.text2, fontSize = 13.sp)
            }
            Text(
                text = "/",
                color = palette.text3,
                fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
            Text(
                text = label,
                color = palette.leafInk,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
        }
        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(palette.border))
    }
}

// Dialog 拥有独立的窗口。跟随应用主题，避免在浅色弹窗和照片页上绘制白色状态栏文字。
@Composable
internal fun DialogSystemBars(replaceDim: Boolean = false) {
    val view = LocalView.current
    val window = (view.parent as? DialogWindowProvider)?.window ?: return
    val light = !LocalPalette.current.isDark
    SideEffect {
        if (replaceDim && window.attributes.dimAmount != 0f) window.setDimAmount(0f)
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = light
        controller.isAppearanceLightNavigationBars = light
    }
}

// 与 Web 的 --overlay-scrim 共用六档色值，避免再叠一层系统黑色遮罩。
@Composable
private fun dialogBackdrop(): Color {
    if (LocalView.current.parent !is DialogWindowProvider) return Color.Transparent
    DialogSystemBars(replaceDim = true)
    return LocalPalette.current.dialogScrim
}

@Composable
fun EpDialog(
    title: String,
    onDismiss: () -> Unit,
    width: Dp,
    footer: (@Composable RowScope.() -> Unit)? = null,
    showClose: Boolean = true,
    body: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(14.dp)
    val bg = if (palette.isWarm) palette.card else if (palette.isDark) palette.card else Color(0xFFFCF8F0)
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize().background(dialogBackdrop()).safeDrawingPadding().padding(horizontal = 16.dp),
        ) {
            val top = maxHeight * 0.14f
            // 常规表单只滚动内容，保存和取消保持可见。极矮的键盘视口允许整窗滚动。
            val pinFooter = footer != null && maxHeight - top >= 240.dp
            val scroll = rememberScrollState()
            Box(
                modifier = Modifier.fillMaxSize().padding(top = top),
                contentAlignment = Alignment.TopCenter,
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = width)
                        .fillMaxWidth()
                        .heightIn(max = this@BoxWithConstraints.maxHeight - top - 8.dp)
                        .shadow(
                            elevation = 20.dp,
                            shape = shape,
                            clip = false,
                            ambientColor = Color(0x553A2E22),
                            spotColor = Color(0x553A2E22),
                        )
                        .clip(shape)
                        .background(bg, shape)
                        .border(1.dp, palette.border, shape)
                        .then(if (pinFooter) Modifier else Modifier.verticalScroll(scroll)),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 10.dp, top = 14.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = title,
                            color = palette.primary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (showClose) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .epClickable(onClick = onDismiss),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(text = "✕", color = palette.text3, fontSize = 14.sp)
                            }
                        } else {
                            Spacer(Modifier.size(10.dp))
                        }
                    }
                    CompositionLocalProvider(LocalFieldInDialog provides true) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(if (pinFooter) Modifier.weight(1f, fill = false).verticalScroll(scroll) else Modifier)
                                .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 20.dp),
                            content = body,
                        )
                    }
                    if (footer != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 20.dp, end = 20.dp, bottom = 18.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                            verticalAlignment = Alignment.CenterVertically,
                            content = footer,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun EpConfirmDialog(
    title: String,
    message: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    busy: Boolean = false,
    confirmText: String = "确定",
    cancelText: String = "取消",
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(14.dp)
    val bg = if (palette.isWarm) palette.card else if (palette.isDark) palette.card else Color(0xFFFCF8F0)
    val amber = if (palette.isDark) Color(0xFFFFC107) else Color(0xFFE09800)
    Dialog(
        onDismissRequest = { if (!busy) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize().background(dialogBackdrop()).safeDrawingPadding().padding(horizontal = 16.dp),
        ) {
            val top = maxHeight * 0.18f
            Box(
                modifier = Modifier.fillMaxSize().padding(top = top),
                contentAlignment = Alignment.TopCenter,
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 360.dp)
                        .fillMaxWidth()
                        .shadow(
                            elevation = 16.dp,
                            shape = shape,
                            clip = false,
                            ambientColor = Color(0x553A2E22),
                            spotColor = Color(0x553A2E22),
                        )
                        .clip(shape)
                        .background(bg, shape)
                        .border(1.dp, palette.border, shape),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .clip(CircleShape)
                                .background(amber.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "!",
                                color = amber,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Text(
                            text = title,
                            color = palette.primary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Text(
                        text = message,
                        color = palette.text,
                        fontSize = 14.sp,
                        lineHeight = 22.sp,
                        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 16.dp),
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        EpButton(
                            text = cancelText,
                            onClick = onDismiss,
                            kind = EpButtonKind.Default,
                            enabled = !busy,
                            dialog = true,
                        )
                        EpButton(
                            text = confirmText,
                            onClick = onConfirm,
                            kind = EpButtonKind.Primary,
                            enabled = !busy,
                            loading = busy,
                            dialog = true,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun EpField(label: String, content: @Composable () -> Unit) {
    val palette = LocalPalette.current
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 18.dp)) {
        Text(
            text = label,
            color = palette.text,
            fontSize = 14.sp,
            lineHeight = 20.sp,
        )
        Spacer(Modifier.height(8.dp))
        content()
    }
}

// 页面输入框跟随卡片配色；弹窗另有更亮的输入层。
private val LocalFieldInDialog = staticCompositionLocalOf { false }

@Composable
internal fun epFieldBackground(): Color {
    val palette = LocalPalette.current
    return when {
        !LocalFieldInDialog.current -> palette.card
        palette.isDark -> Color.White.copy(alpha = 0.04f)
        else -> Color(0xFFFFFDF8)
    }
}

@Composable
internal fun epFieldBorder(): Color {
    val palette = LocalPalette.current
    return when {
        !LocalFieldInDialog.current -> palette.border
        palette.isDark -> Color(0xFFE8DCC8).copy(alpha = 0.12f)
        else -> Color(0xFFE4DDD0)
    }
}

/** 与 Web 的日期、时间输入框一致。触发系统选择器，不弹出软键盘。 */
@Composable
internal fun EpDateTimeField(
    value: String,
    placeholder: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    time: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clip(shape)
            .background(epFieldBackground(), shape)
            .border(1.dp, epFieldBorder(), shape)
            .epClickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EpGlyphIcon(if (time) EpGlyph.AlarmClock else EpGlyph.Calendar, palette.text3, size = 16.dp)
        Spacer(Modifier.width(6.dp))
        Text(
            text = value.ifBlank { placeholder },
            color = if (enabled && value.isNotBlank()) palette.text else palette.text3,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        trailing?.invoke()
    }
}

@Composable
fun EpInput(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    singleLine: Boolean = true,
    minHeight: Dp = 38.dp,
    maxLength: Int? = null,
    clearable: Boolean = false,
    leading: (@Composable () -> Unit)? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = if (singleLine) ImeAction.Done else ImeAction.Default,
    onSubmit: (() -> Unit)? = null,
    onBlur: (() -> Unit)? = null,
    isError: Boolean = false,
    password: Boolean = false,
    maxLines: Int? = null,
    monospace: Boolean = false,
    enabled: Boolean = true,
    showCount: Boolean = false,
    readOnly: Boolean = false,
    textAlign: TextAlign = TextAlign.Start,
    trailing: (@Composable () -> Unit)? = null,
    selectStyle: Boolean = false,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    var focused by remember { mutableStateOf(false) }
    val dialog = LocalFieldInDialog.current
    val borderColor = when {
        isError -> palette.danger
        focused -> palette.leaf
        selectStyle -> palette.border
        else -> epFieldBorder()
    }
    val borderWidth = if (focused || isError) 2.dp else 1.dp
    val inputBg = if (selectStyle) palette.card else epFieldBackground()
    val placeholderColor = when {
        !dialog -> palette.text3
        palette.isDark -> Color(0xFFE8DCC8).copy(alpha = 0.35f)
        else -> Color(0xFFC4B8A8).copy(alpha = 0.70f)
    }
    BasicTextField(
        value = value,
        onValueChange = { next ->
            onValueChange(if (maxLength != null) next.take(maxLength) else next)
        },
        enabled = enabled,
        readOnly = readOnly,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = minHeight)
            .clip(shape)
            .background(inputBg, shape)
            .border(borderWidth, borderColor, shape)
            .onFocusChanged { state ->
                val wasFocused = focused
                focused = state.isFocused
                if (wasFocused && !state.isFocused) onBlur?.invoke()
            },
        singleLine = singleLine,
        maxLines = if (singleLine) 1 else (maxLines ?: 5),
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        textStyle = TextStyle(
            color = palette.text,
            fontSize = 14.sp,
            lineHeight = 22.sp,
            textAlign = textAlign,
            fontFamily = if (monospace) FontFamily.Monospace else FontFamily.Default,
        ),
        cursorBrush = SolidColor(palette.brand),
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = imeAction),
        keyboardActions = KeyboardActions(
            onDone = { onSubmit?.invoke() },
            onSearch = { onSubmit?.invoke() },
        ),
        decorationBox = { inner ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = minHeight)
                    .padding(
                        start = if (trailing != null && leading != null) 0.dp else 12.dp,
                        end = if (trailing != null) 0.dp else 12.dp,
                        top = if (singleLine) 0.dp else 8.dp,
                        bottom = if (singleLine) 0.dp else 8.dp,
                    ),
                verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top,
            ) {
                if (leading != null) {
                    leading()
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = if (textAlign == TextAlign.Center) Alignment.Center else Alignment.TopStart,
                ) {
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
                            color = placeholderColor,
                            fontSize = 14.sp,
                            lineHeight = 22.sp,
                            maxLines = if (singleLine) 1 else 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    inner()
                }
                if (showCount && maxLength != null) {
                    Text(
                        text = "${value.length}/$maxLength",
                        fontSize = 12.sp,
                        color = palette.text3,
                        maxLines = 1,
                        modifier = Modifier.padding(start = 4.dp).align(if (singleLine) Alignment.CenterVertically else Alignment.Bottom),
                    )
                }
                if (!readOnly && enabled && clearable && value.isNotEmpty()) {
                    Text(
                        text = "✕",
                        color = palette.text3,
                        fontSize = 11.sp,
                        modifier = Modifier
                            .padding(start = 6.dp)
                            .epClickable { onValueChange("") },
                    )
                }
                if (trailing != null) {
                    Spacer(modifier = Modifier.width(6.dp))
                    trailing()
                }
            }
        },
    )
}

@Composable
fun EpNumberInput(
    value: String,
    onValueChange: (String) -> Unit,
    min: Int = 1,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    val borderColor = palette.border
    val buttonBg = palette.card2
    val current = value.toIntOrNull()
    Row(
        modifier = modifier
            .width(150.dp)
            .height(38.dp)
            .clip(shape)
            .background(palette.card, shape)
            .border(1.dp, borderColor, shape),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(32.dp)
                .fillMaxHeight()
                .background(buttonBg)
                .epClickable {
                    val next = ((current ?: min) - 1).coerceAtLeast(min)
                    onValueChange(next.toString())
                },
            contentAlignment = Alignment.Center,
        ) {
            Text(text = "−", color = palette.text2, fontSize = 16.sp)
        }
        BasicTextField(
            value = value,
            onValueChange = { next -> onValueChange(next.filter { it.isDigit() || (min < 0 && it == '-') }) },
            singleLine = true,
            textStyle = TextStyle(
                color = palette.text,
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
            ),
            cursorBrush = SolidColor(palette.brand),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
            decorationBox = { inner ->
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    inner()
                }
            },
        )
        Box(
            modifier = Modifier
                .width(32.dp)
                .fillMaxHeight()
                .background(buttonBg)
                .epClickable {
                    val next = ((current ?: (min - 1)) + 1).coerceAtLeast(min)
                    onValueChange(next.toString())
                },
            contentAlignment = Alignment.Center,
        ) {
            Text(text = "+", color = palette.text2, fontSize = 16.sp)
        }
    }
}

@Composable
fun EpRadio(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true,
    minHeight: Dp = 32.dp,
    trailingGap: Dp = 30.dp,
) {
    val palette = LocalPalette.current
    val radioColor = if (palette.isDark) {
        Color(0xFFE8DCC8).copy(alpha = 0.35f)
    } else {
        Color(0xFFDCDFE6)
    }
    Row(
        modifier = Modifier
            .padding(end = trailingGap)
            .heightIn(min = minHeight)
            .semantics {
                role = Role.RadioButton
                this.selected = selected
            }
            .epClickable(enabled = enabled, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(14.dp)
                .clip(CircleShape)
                .background(if (selected) palette.brand.copy(alpha = if (enabled) 1f else 0.55f) else Color.Transparent, CircleShape)
                .border(1.dp, if (selected) palette.brand.copy(alpha = if (enabled) 1f else 0.55f) else radioColor, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Box(
                    modifier = Modifier
                        .size(4.dp)
                        .clip(CircleShape)
                        .background(Color.White),
                )
            }
        }
        Text(
            text = label,
            color = if (!enabled) palette.text3 else if (selected) palette.brand else palette.text,
            fontSize = 14.sp,
            maxLines = 1,
        )
    }
}

/** 简版 el-table:表头 + 斑马纹行,列宽用 weight 控制 */
@Composable
fun EpTable(
    headers: List<Pair<String, Float>>,
    rowCount: Int,
    modifier: Modifier = Modifier,
    row: @Composable RowScope.(Int) -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(8.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .border(1.dp, palette.border, shape),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(if (palette.isDark) palette.card2 else palette.bg2.copy(alpha = 0.55f))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            headers.forEach { (label, weight) ->
                Text(
                    text = label,
                    color = palette.text2,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(weight).padding(end = 6.dp),
                )
            }
        }
        for (index in 0 until rowCount) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(palette.border.copy(alpha = 0.6f)),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(if (index % 2 == 1) palette.card2.copy(alpha = 0.28f) else Color.Transparent)
                    .padding(horizontal = 12.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                content = { row(index) },
            )
        }
    }
}

@Composable
fun EpProgressBar(
    fraction: Float,
    modifier: Modifier = Modifier,
    height: Dp = 8.dp,
    color: Color = LocalPalette.current.brand,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(height / 2)
    val clamped = fraction.coerceIn(0f, 1f)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(shape)
            .background(palette.line),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(clamped)
                .fillMaxHeight()
                .clip(shape)
                .background(color),
        )
    }
}

@Composable
fun Modifier.epClickable(enabled: Boolean = true, onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    return clickable(
        interactionSource = source,
        indication = null,
        enabled = enabled,
        onClick = onClick,
    )
}
