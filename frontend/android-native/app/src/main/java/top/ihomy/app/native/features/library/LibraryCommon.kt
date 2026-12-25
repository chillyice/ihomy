package top.ihomy.app.nativeclient.features.library

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.serialization.Serializable
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.WebGlyph
import top.ihomy.app.nativeclient.core.design.WebGlyphIcon
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.models.SharedFrom
import java.util.Locale
import kotlin.math.roundToInt

// ---------- 数据模型(与后端 LibraryController / LibraryDTO 字段对齐,未知字段忽略) ----------

@Serializable
data class LibraryBook(
    val id: Long = 0,
    val title: String = "",
    val author: String? = null,
    val description: String? = null,
    val coverUrl: String? = null,
    val fileUrl: String? = null,
    val fileFormat: String? = null,
    val fileSize: Long? = null,
    val category: String? = null,
    val categoryIds: List<Long>? = null,
    val tags: String? = null,
    val status: String? = null,
    val visibility: String? = null,
    val uploaderId: Long? = null,
    val familyId: Long? = null,
    val viewCount: Int? = null,
    val likeCount: Int? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null,
    val readOnly: Boolean = false,
    val sharedFrom: SharedFrom? = null,
)

@Serializable
data class LibraryPage(
    val records: List<LibraryBook> = emptyList(),
    val total: Long = 0,
    val current: Long = 1,
    val size: Long = 50,
)

@Serializable
data class LibraryCategory(
    val id: Long = 0,
    val name: String = "",
    val parentId: Long? = null,
    val familyId: Long? = null,
    val sortOrder: Int? = null,
    val createdAt: String? = null,
)

@Serializable
data class LibraryPayload(
    val title: String,
    val author: String = "",
    val description: String = "",
    val coverUrl: String = "",
    val fileUrl: String,
    val fileFormat: String = "",
    val fileSize: Long? = null,
    val categoryIds: List<Long> = emptyList(),
    val tags: String = "",
    val status: String = "PUBLISHED",
    val visibility: String = "FAMILY",
)

@Serializable
data class LibraryCategoryPayload(
    val name: String,
    val parentId: Long? = null,
)

@Serializable
data class BatchMovePayload(
    val ids: List<Long>,
    val categoryId: Long? = null,
)

@Serializable
data class BatchDeletePayload(
    val ids: List<Long>,
)

@Serializable
data class BorrowPayload(
    val status: String? = null,
    val progress: Int? = null,
    val cfi: String? = null,
)

@Serializable
data class BookBorrow(
    val id: Long = 0,
    val bookId: Long? = null,
    val userId: Long? = null,
    val familyId: Long? = null,
    val status: String? = null,
    val progress: Int? = null,
    val cfi: String? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null,
)

@Serializable
data class BookBookmark(
    val id: Long = 0,
    val bookId: Long? = null,
    val userId: Long? = null,
    val familyId: Long? = null,
    val cfi: String? = null,
    val label: String? = null,
    val createdAt: String? = null,
)

@Serializable
data class BookmarkPayload(
    val cfi: String,
    val label: String = "",
)

@Serializable
data class LibraryUploadResult(
    val url: String = "",
    val fileSize: Long = 0,
    val fileFormat: String = "PDF",
)

// ---------- 常量与纯函数 ----------

val LIBRARY_READABLE_FORMATS = listOf("EPUB", "PDF", "TXT")
val LIBRARY_FORMATS = listOf("EPUB", "PDF", "TXT", "MOBI")

fun libraryCanEdit(book: LibraryBook, loggedIn: Boolean, isOwner: Boolean, userId: Long?): Boolean =
    loggedIn && !book.readOnly && (isOwner || (userId != null && book.uploaderId == userId))

fun libraryCanReadOnline(book: LibraryBook): Boolean {
    val format = book.fileFormat?.uppercase().orEmpty()
    return !book.fileUrl.isNullOrBlank() && format in LIBRARY_READABLE_FORMATS
}

fun librarySharedFromText(source: SharedFrom?): String {
    if (source == null) return ""
    val name = source.alias?.takeIf { it.isNotBlank() } ?: source.familyName.orEmpty()
    return if (name.isBlank()) "" else "来自 $name"
}

fun libraryFormatSize(bytes: Long?): String {
    if (bytes == null || bytes <= 0L) return ""
    return when {
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        bytes < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
        else -> String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
    }
}

fun libraryFormatDate(value: String?): String {
    val raw = value?.trim().orEmpty()
    if (raw.isEmpty()) return ""
    val match = Regex("""(\d{4})-(\d{2})-(\d{2})""").find(raw) ?: return raw.take(10)
    val month = match.groupValues[2].toIntOrNull() ?: return raw.take(10)
    val day = match.groupValues[3].toIntOrNull() ?: return raw.take(10)
    return "${match.groupValues[1]}年${month}月${day}日"
}

fun libraryTags(tags: String?): List<String> =
    tags.orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }

data class LibraryChoice(
    val value: String,
    val label: String,
    val depth: Int = 0,
)

/** 把分类平铺成带缩进的选项列表(对齐 Web flattenCategories:按 parentId 自根向下)。 */
fun flattenLibraryCategories(nodes: List<LibraryCategory>, excludeIds: Set<Long> = emptySet()): List<LibraryChoice> {
    val visible = nodes.filter { it.id !in excludeIds }
    val byParent = visible.groupBy { it.parentId ?: 0L }
    val out = mutableListOf<LibraryChoice>()
    fun walk(parentId: Long, depth: Int) {
        byParent[parentId].orEmpty().forEach { node ->
            out.add(LibraryChoice(node.id.toString(), node.name, depth))
            walk(node.id, depth + 1)
        }
    }
    walk(0L, 0)
    return out
}

fun libraryDescendantIds(nodes: List<LibraryCategory>, rootId: Long): Set<Long> {
    val byParent = nodes.groupBy { it.parentId ?: 0L }
    val out = mutableSetOf<Long>()
    fun walk(id: Long) {
        byParent[id].orEmpty().forEach { child ->
            if (out.add(child.id)) walk(child.id)
        }
    }
    walk(rootId)
    return out
}

fun libraryCategoryName(nodes: List<LibraryCategory>, id: Long?): String =
    if (id == null) "" else nodes.firstOrNull { it.id == id }?.name.orEmpty()

fun libraryPercent(page: Int, total: Int): Int {
    if (total <= 0) return 0
    return ((page.toFloat() / total.toFloat()) * 100f).roundToInt().coerceIn(0, 100)
}

// ---------- 共用小图标与选择控件 ----------

/** 图书占位图标(对齐 Web 详情/书架占位中的线性书本 SVG)。 */
@Composable
fun LibraryBookGlyph(modifier: Modifier = Modifier, tint: Color, size: Dp = 40.dp) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val strokeWidth = w * 0.075f
        val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val left = w * 0.18f
        val top = h * 0.10f
        val right = w * 0.84f
        val bottom = h * 0.90f
        drawRoundRect(
            color = tint,
            topLeft = Offset(left, top),
            size = Size(right - left, bottom - top),
            cornerRadius = CornerRadius(w * 0.09f, w * 0.09f),
            style = stroke,
        )
        drawLine(tint, Offset(w * 0.36f, top), Offset(w * 0.36f, bottom), strokeWidth, StrokeCap.Round)
        drawLine(tint, Offset(left, h * 0.30f), Offset(w * 0.36f, h * 0.30f), strokeWidth, StrokeCap.Round)
        drawLine(tint, Offset(left, h * 0.70f), Offset(w * 0.36f, h * 0.70f), strokeWidth, StrokeCap.Round)
        drawLine(tint, Offset(w * 0.50f, h * 0.36f), Offset(w * 0.72f, h * 0.36f), strokeWidth, StrokeCap.Round)
        drawLine(tint, Offset(w * 0.50f, h * 0.54f), Offset(w * 0.72f, h * 0.54f), strokeWidth, StrokeCap.Round)
    }
}

/** 下拉/级联样式选择框:外观对齐 Web 的 el-cascader / el-select 输入框。 */
@Composable
fun LibrarySelectBox(
    text: String,
    placeholder: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    clearable: Boolean = false,
    onClear: (() -> Unit)? = null,
    height: Dp = 38.dp,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    val bg = if (palette.isDark) Color.White.copy(alpha = 0.04f) else Color(0xFFFDFBF8)
    val borderColor = if (palette.isDark) Color(0xFFE8DCC8).copy(alpha = 0.12f) else Color(0xFFE4DDD0)
    val placeholderColor = if (palette.isDark) {
        Color(0xFFE8DCC8).copy(alpha = 0.35f)
    } else {
        Color(0xFFC4B8A8).copy(alpha = 0.70f)
    }
    Row(
        modifier = modifier
            .height(height)
            .clip(shape)
            .background(bg)
            .border(1.dp, borderColor, shape),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .height(height)
                .epClickable(onClick = onClick)
                .padding(start = 12.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = text.ifEmpty { placeholder },
                color = if (text.isEmpty()) placeholderColor else palette.text,
                fontSize = 13.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (clearable && text.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .epClickable { onClear?.invoke() },
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.size(10.dp)) {
                    val pad = 1.dp.toPx()
                    drawLine(
                        color = palette.text3,
                        start = Offset(pad, pad),
                        end = Offset(size.width - pad, size.height - pad),
                        strokeWidth = 1.5.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        color = palette.text3,
                        start = Offset(size.width - pad, pad),
                        end = Offset(pad, size.height - pad),
                        strokeWidth = 1.5.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .width(30.dp)
                .height(height)
                .epClickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            WebGlyphIcon(glyph = WebGlyph.ChevronDown, tint = palette.text3, size = 14.dp)
        }
    }
}

@Composable
private fun LibraryChoiceRow(
    label: String,
    active: Boolean,
    depth: Int,
    shape: RoundedCornerShape,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (active) palette.leafWash else Color.Transparent)
            .border(1.dp, if (active) palette.leaf else Color.Transparent, shape)
            .epClickable(onClick = onClick)
            .padding(start = (12 + depth * 16).dp, end = 12.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = if (active) palette.leafInk else palette.text,
            fontSize = 13.5.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 单选选择弹窗(分类筛选/移动分类/父分类共用)。 */
@Composable
fun LibraryChoiceDialog(
    title: String,
    choices: List<LibraryChoice>,
    selected: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
    noneLabel: String? = null,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    EpDialog(title = title, onDismiss = onDismiss, width = 360.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (noneLabel != null) {
                LibraryChoiceRow(
                    label = noneLabel,
                    active = selected.isEmpty(),
                    depth = 0,
                    shape = shape,
                    onClick = {
                        onSelect("")
                        onDismiss()
                    },
                )
            }
            if (choices.isEmpty()) {
                Text(
                    text = "暂无数据",
                    color = palette.text3,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            } else {
                choices.forEach { choice ->
                    LibraryChoiceRow(
                        label = choice.label,
                        active = selected == choice.value,
                        depth = choice.depth,
                        shape = shape,
                        onClick = {
                            onSelect(choice.value)
                            onDismiss()
                        },
                    )
                }
            }
        }
    }
}

/** 多选分类弹窗:对齐 Web 分类多选级联(checkStrictly)。 */
@Composable
fun LibraryMultiChoiceDialog(
    title: String,
    choices: List<LibraryChoice>,
    selected: Set<String>,
    onDismiss: () -> Unit,
    onConfirm: (Set<String>) -> Unit,
    emptyText: String = "暂无数据",
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    var picked by remember(selected) { mutableStateOf(selected) }
    EpDialog(
        title = title,
        onDismiss = onDismiss,
        width = 360.dp,
        footer = {
            EpButton(text = "取消", onClick = onDismiss, dialog = true)
            EpButton(
                text = "确定",
                onClick = {
                    onConfirm(picked)
                    onDismiss()
                },
                kind = EpButtonKind.Primary,
                dialog = true,
            )
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (choices.isEmpty()) {
                Text(
                    text = emptyText,
                    color = palette.text3,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            } else {
                choices.forEach { choice ->
                    val checked = choice.value in picked
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .background(if (checked) palette.leafWash else Color.Transparent)
                            .epClickable {
                                picked = if (checked) picked - choice.value else picked + choice.value
                            }
                            .padding(start = (12 + choice.depth * 16).dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val boxShape = RoundedCornerShape(4.dp)
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .clip(boxShape)
                                .background(if (checked) palette.leaf else Color.Transparent)
                                .border(1.dp, if (checked) palette.leaf else palette.border, boxShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (checked) {
                                WebGlyphIcon(
                                    glyph = WebGlyph.Check,
                                    tint = Color.White,
                                    size = 11.dp,
                                    strokeWidth = 2f,
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = choice.label,
                            color = if (checked) palette.leafInk else palette.text,
                            fontSize = 13.5.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
