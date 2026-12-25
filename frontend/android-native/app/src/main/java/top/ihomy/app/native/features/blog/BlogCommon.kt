package top.ihomy.app.nativeclient.features.blog

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.WebGlyph
import top.ihomy.app.nativeclient.core.design.WebGlyphIcon
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.models.BlogCategoryNode
import top.ihomy.app.nativeclient.core.models.BlogItem
import top.ihomy.app.nativeclient.core.models.SharedFrom
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** 对齐 Web utils/image.js thumbUrl:本站 /files/ 原图改 _thumb.jpg。 */
fun blogThumbUrl(url: String?): String? {
    val raw = url?.trim().orEmpty()
    if (raw.isEmpty()) return null
    if (!raw.contains("/files/")) return raw
    val dot = raw.lastIndexOf('.')
    val slash = raw.lastIndexOf('/')
    if (dot <= slash) return raw
    return raw.substring(0, dot) + "_thumb.jpg"
}

/** 对齐 BlogList.vue getSummary:优先摘要,否则剥离 Markdown 符号取前 80 字。 */
fun getBlogSummary(b: BlogItem): String {
    if (!b.summary.isNullOrBlank()) return b.summary
    val content = b.content.orEmpty()
    if (content.isEmpty()) return ""
    val text = content
        .replace(Regex("[#*`>\\-_()!\\[\\]]"), "")
        .replace(Regex("\\n+"), " ")
        .trim()
    return text.take(80) + if (text.length > 80) "..." else ""
}

fun splitBlogTags(tags: String?): List<String> =
    tags?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList()

fun sharedFromText(s: SharedFrom?): String {
    val name = s?.alias?.takeIf { it.isNotBlank() } ?: s?.familyName.orEmpty()
    return "来自 $name"
}

private val DATE_TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

private fun parseDateTime(value: String?): LocalDateTime? {
    val raw = value?.trim().orEmpty()
    if (raw.isEmpty()) return null
    val norm = raw.replace('T', ' ')
    if (norm.length < 10) return null
    val candidate = if (norm.length >= 19) norm.take(19) else norm
    return runCatching { LocalDateTime.parse(candidate, DATE_TIME_FORMAT) }.getOrNull()
}

/** 对齐 Web formatDate(zh-CN toLocaleDateString)。 */
fun formatBlogDate(value: String?): String {
    val dt = parseDateTime(value) ?: return value?.take(10).orEmpty()
    return "${dt.year}/${dt.monthValue}/${dt.dayOfMonth}"
}

/** 对齐 Web formatDateTime(zh-CN toLocaleString)。 */
fun formatBlogDateTime(value: String?): String {
    val dt = parseDateTime(value) ?: return value.orEmpty()
    val mm = dt.minute.toString().padStart(2, '0')
    val ss = dt.second.toString().padStart(2, '0')
    return "${dt.year}/${dt.monthValue}/${dt.dayOfMonth} ${dt.hour}:$mm:$ss"
}

fun blogCanEdit(b: BlogItem, isOwner: Boolean, userId: Long?): Boolean =
    !b.readOnly && (isOwner || b.authorId == userId)

data class CategoryChoice(
    val value: String,
    val label: String,
    val depth: Int,
)

/**
 * 扁平分类树(后端返回扁平数组,parentId 建树)。
 * valueByPath=true 时 value=完整路径(文章/筛选),否则 value=分类 id(父分类选择)。
 */
fun flattenBlogCategories(
    nodes: List<BlogCategoryNode>,
    valueByPath: Boolean,
    excludeIds: Set<Long> = emptySet(),
): List<CategoryChoice> {
    val byParent = nodes
        .filter { it.id != null && it.id !in excludeIds }
        .groupBy { it.parentId ?: 0L }
    val result = mutableListOf<CategoryChoice>()
    fun walk(parentId: Long, depth: Int) {
        byParent[parentId].orEmpty().forEach { node ->
            val value = if (valueByPath) node.path else (node.id ?: 0L).toString()
            result.add(CategoryChoice(value = value, label = node.name, depth = depth))
            walk(node.id ?: 0L, depth + 1)
        }
    }
    walk(0L, 0)
    return result
}

/** 编辑重命名时排除分类自身及所有后代,防环。 */
fun blogCategoryExcludeIds(nodes: List<BlogCategoryNode>, rootId: Long?): Set<Long> {
    if (rootId == null) return emptySet()
    val out = mutableSetOf(rootId)
    fun collect(pid: Long) {
        nodes.forEach { item ->
            if (item.parentId == pid && item.id != null && out.add(item.id)) collect(item.id)
        }
    }
    collect(rootId)
    return out
}

/** 分类计数(累加子分类),对齐 BlogList.vue countWithChildren。 */
fun blogCategoryCountWithChildren(nodes: List<BlogCategoryNode>, node: BlogCategoryNode): Int {
    var sum = node.cnt
    if (node.id == null) return sum
    nodes.forEach { child ->
        if (child.parentId == node.id) sum += blogCategoryCountWithChildren(nodes, child)
    }
    return sum
}

/** EP 风格下拉触发框:38dp 高、圆角 10、card 底 + border,支持清除与下拉箭头。 */
@Composable
fun CategorySelectBox(
    text: String,
    placeholder: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onClear: (() -> Unit)? = null,
    clearable: Boolean = false,
    height: Int = 38,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    val inputBg = if (palette.isDark) Color.White.copy(alpha = 0.04f) else Color(0xFFFDFBF8)
    val borderColor = if (palette.isDark) Color(0xFFE8DCC8).copy(alpha = 0.12f) else Color(0xFFE4DDD0)
    Row(
        modifier = modifier
            .height(height.dp)
            .clip(shape)
            .background(inputBg, shape)
            .border(1.dp, borderColor, shape)
            .epClickable(onClick = onClick)
            .padding(horizontal = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = text.ifEmpty { placeholder },
            color = if (text.isEmpty()) {
                if (palette.isDark) Color(0xFFE8DCC8).copy(alpha = 0.35f) else Color(0xFFC4B8A8)
            } else {
                palette.text
            },
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (clearable && text.isNotEmpty() && onClear != null) {
            Text(
                text = "✕",
                color = palette.text3,
                fontSize = 11.sp,
                modifier = Modifier.epClickable { onClear() },
            )
        }
        WebGlyphIcon(WebGlyph.ChevronDown, palette.text2.copy(alpha = 0.7f), size = 13.dp)
    }
}

/** 分类选择弹窗(替代 el-cascader:扁平缩进列表)。 */
@Composable
fun CategoryChoiceDialog(
    title: String,
    choices: List<CategoryChoice>,
    selected: String,
    noneLabel: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
    width: Int = 360,
) {
    val palette = LocalPalette.current
    EpDialog(title = title, onDismiss = onDismiss, width = width.dp) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 360.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            val shape = RoundedCornerShape(8.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(if (selected.isEmpty()) palette.brand.copy(alpha = 0.10f) else Color.Transparent, shape)
                    .epClickable { onSelect("") }
                    .padding(horizontal = 10.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = noneLabel,
                    color = if (selected.isEmpty()) palette.accent else palette.text2,
                    fontSize = 14.sp,
                    fontWeight = if (selected.isEmpty()) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
            choices.forEach { choice ->
                val active = choice.value == selected
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(if (active) palette.brand.copy(alpha = 0.10f) else Color.Transparent, shape)
                        .epClickable { onSelect(choice.value) }
                        .padding(start = (10 + choice.depth * 16).dp, end = 10.dp, top = 9.dp, bottom = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = choice.label,
                        color = if (active) palette.accent else palette.text,
                        fontSize = 14.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** EP textarea 样式:圆角 10、card 底、聚焦叶绿描边。 */
@Composable
fun BlogTextarea(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    minHeight: Int = 324,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    var focused by remember { mutableStateOf(false) }
    val borderColor = when {
        focused -> palette.leaf
        palette.isDark -> Color(0xFFE8DCC8).copy(alpha = 0.12f)
        else -> Color(0xFFE4DDD0)
    }
    val inputBg = if (palette.isDark) Color.White.copy(alpha = 0.04f) else Color(0xFFFDFBF8)
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        textStyle = TextStyle(color = palette.text, fontSize = 14.sp, lineHeight = 22.sp),
        cursorBrush = SolidColor(palette.brand),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = minHeight.dp)
            .clip(shape)
            .background(inputBg, shape)
            .border(if (focused) 2.dp else 1.dp, borderColor, shape)
            .onFocusChanged { focused = it.isFocused },
        decorationBox = { inner ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = minHeight.dp)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        color = if (palette.isDark) Color(0xFFE8DCC8).copy(alpha = 0.35f) else Color(0xFFC4B8A8),
                        fontSize = 14.sp,
                        lineHeight = 22.sp,
                    )
                }
                inner()
            }
        },
    )
}

/** 写博客按钮:全局 .write-btn(高 32、radius 10、brand 底 brandText 字 13sp/500,带铅笔图标)。 */
@Composable
fun BlogWriteButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = modifier
            .height(32.dp)
            .clip(shape)
            .background(palette.brand, shape)
            .epClickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        androidx.compose.foundation.Canvas(modifier = Modifier.size(16.dp)) {
            val a = size.width / 24f
            val stroke = Stroke(width = 1.8f * a, cap = StrokeCap.Round, join = StrokeJoin.Round)
            drawLine(palette.brandText, androidx.compose.ui.geometry.Offset(12f * a, 20f * a), androidx.compose.ui.geometry.Offset(21f * a, 20f * a), strokeWidth = stroke.width, cap = StrokeCap.Round)
            val path = androidx.compose.ui.graphics.Path().apply {
                moveTo(16.5f * a, 3.5f * a)
                lineTo(20.5f * a, 7.5f * a)
                lineTo(8f * a, 20f * a)
                lineTo(4f * a, 21f * a)
                lineTo(5f * a, 17f * a)
                close()
            }
            drawPath(path, palette.brandText, style = stroke)
        }
        Text(
            text = text,
            color = palette.brandText,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}

/** 管理分类圆角按钮:32×32、brand 6% 底、圆角 10、+ 图标。 */
@Composable
fun ManageCategoryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = modifier
            .size(32.dp)
            .clip(shape)
            .background(palette.brand.copy(alpha = if (palette.isDark) 0.08f else 0.06f), shape)
            .epClickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.foundation.Canvas(modifier = Modifier.size(14.dp)) {
            val a = size.width / 24f
            val w = 2f * a
            drawLine(palette.text2, androidx.compose.ui.geometry.Offset(12f * a, 5f * a), androidx.compose.ui.geometry.Offset(12f * a, 19f * a), strokeWidth = w, cap = StrokeCap.Round)
            drawLine(palette.text2, androidx.compose.ui.geometry.Offset(5f * a, 12f * a), androidx.compose.ui.geometry.Offset(19f * a, 12f * a), strokeWidth = w, cap = StrokeCap.Round)
        }
    }
}

/** 排序按钮:56×24 透明底,chevron + NEW/MOST 11sp/700 text2。 */
@Composable
fun BlogSortButton(
    sortBy: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    Row(
        modifier = modifier
            .height(24.dp)
            .width(56.dp)
            .epClickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        WebGlyphIcon(WebGlyph.ChevronDown, palette.text2, size = 10.dp)
        Text(
            text = if (sortBy == "recent") "NEW" else "MOST",
            color = palette.text2,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.5.sp,
            modifier = Modifier.padding(start = 2.dp),
            maxLines = 1,
        )
    }
}

/** 博客列表标签 chip 文案。 */
@Composable
fun BlogTagChip(tag: String, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(8.dp)
    Text(
        text = "#$tag",
        color = palette.text2,
        fontSize = 12.sp,
        lineHeight = 17.sp,
        maxLines = 1,
        modifier = Modifier
            .clip(shape)
            .background(palette.brand.copy(alpha = if (palette.isDark) 0.10f else 0.06f), shape)
            .border(1.dp, palette.brand.copy(alpha = if (palette.isDark) 0.12f else 0.10f), shape)
            .epClickable(onClick = onClick)
            .padding(horizontal = 7.dp, vertical = 2.dp),
    )
}
