package top.ihomy.app.nativeclient.features.tools

import android.app.DatePickerDialog
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.epClickable
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/* ---------------- 数字/字节格式化 ---------------- */

internal fun toolFormatYuan(value: Double, digits: Int = 2): String {
    val safe = if (value.isFinite()) value else 0.0
    val pattern = if (digits <= 0) "#,##0" else "#,##0." + "0".repeat(digits)
    val format = DecimalFormat(pattern, DecimalFormatSymbols(Locale.US))
    return format.format(safe)
}

internal fun toolFmtRate(value: Double?): String {
    val v = if (value != null && value.isFinite()) value else 0.0
    return String.format(Locale.US, "%.4f", v)
}

internal fun toolFmtPercent(value: Double): String {
    val v = if (value.isFinite()) value else 0.0
    return String.format(Locale.US, "%.2f%%", v * 100.0)
}

/** 对齐 Web `formatFileSize`:B / KB(1 位小数) / MB(1 位小数)。 */
internal fun toolFileSize(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    if (bytes < 1024L * 1024L) return String.format(Locale.US, "%.1f KB", bytes / 1024.0)
    return String.format(Locale.US, "%.1f MB", bytes / 1024.0 / 1024.0)
}

/** 对齐 Web pdfTools `formatBytes`:KB/MB/GB,小于 10 保留 1 位小数,其余取整。 */
internal fun toolPdfBytes(n: Long?): String {
    if (n == null || n < 0) return "—"
    if (n < 1024L) return "$n B"
    val units = listOf("KB", "MB", "GB")
    var value = n / 1024.0
    var idx = 0
    while (value >= 1024.0 && idx < units.size - 1) {
        value /= 1024.0
        idx++
    }
    return if (value < 10.0) {
        String.format(Locale.US, "%.1f %s", value, units[idx])
    } else {
        "${Math.round(value)} ${units[idx]}"
    }
}

internal fun toolRound2(value: Double): Double =
    if (!value.isFinite()) 0.0 else Math.round(value * 100.0) / 100.0

/* ---------------- 通用小组件 ---------------- */

/** Element Plus 风格单选按钮组 / 分段控件。 */
@Composable
internal fun ToolSegmented(
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(8.dp)
    val border = if (palette.isDark) Color(0xFFE8DCC8).copy(alpha = 0.14f) else Color(0xFFE4DDD0)
    Row(
        modifier = modifier
            .clip(shape)
            .border(1.dp, border, shape)
            .horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEachIndexed { index, (key, label) ->
            val active = key == selected
            val bg = when {
                active -> palette.brand.copy(alpha = if (palette.isDark) 0.24f else 0.14f)
                else -> Color.Transparent
            }
            val fg = when {
                !enabled -> palette.text3
                active -> palette.brand
                else -> palette.text2
            }
            Row(
                modifier = Modifier
                    .then(
                        if (index > 0) {
                            Modifier.border(0.5.dp, border)
                        } else {
                            Modifier
                        },
                    )
                    .background(bg)
                    .epClickable(enabled = enabled) { onSelect(key) }
                    .padding(horizontal = 11.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = label,
                    color = fg,
                    fontSize = 12.5.sp,
                    fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                    maxLines = 1,
                )
            }
        }
    }
}

/** 虚线文件选择区(Android 无拖拽,点击调用 SAF 选择器)。 */
@Composable
internal fun ToolDropZone(
    title: String,
    sub: String,
    icon: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    minHeight: Int = 120,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = minHeight.dp)
            .clip(shape)
            .border(1.dp, palette.border, shape)
            .epClickable(onClick = onClick)
            .padding(18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        icon()
        Spacer(Modifier.size(6.dp))
        Text(
            text = title,
            color = palette.text,
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.size(4.dp))
        Text(
            text = sub,
            color = palette.text2,
            fontSize = 12.sp,
            textAlign = TextAlign.Center,
            lineHeight = 17.sp,
        )
    }
}

/** 结果概览小格子(2×2 指标卡)。 */
@Composable
internal fun ToolStatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    emphasized: String? = null,
    valueColor: Color? = null,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    val bg = if (palette.isDark) Color.White.copy(alpha = 0.04f) else palette.bg2
    Column(
        modifier = modifier
            .clip(shape)
            .background(bg, shape)
            .border(1.dp, palette.border.copy(alpha = 0.7f), shape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Text(label, color = palette.text2, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.size(4.dp))
        Text(
            text = value,
            color = valueColor ?: palette.text,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (!emphasized.isNullOrEmpty()) {
            Spacer(Modifier.size(3.dp))
            Text(emphasized, color = palette.text2, fontSize = 11.5.sp, lineHeight = 15.sp)
        }
    }
}

/** 字段小标题(Element Plus label)。 */
@Composable
internal fun ToolFieldLabel(text: String, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    Text(text, color = palette.text, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = modifier)
}

/** 提示文字。 */
@Composable
internal fun ToolHintText(text: String, modifier: Modifier = Modifier, accent: Boolean = false) {
    val palette = LocalPalette.current
    Text(
        text = text,
        color = if (accent) palette.danger else palette.text2,
        fontSize = 12.sp,
        lineHeight = 17.sp,
        modifier = modifier,
    )
}

/** 错误横幅(工具页共用)。 */
@Composable
internal fun ToolErrorBox(text: String, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(8.dp)
    Text(
        text = text,
        color = palette.danger,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.danger.copy(alpha = 0.12f), shape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    )
}

/** 空状态文字。 */
@Composable
internal fun ToolEmptyHint(text: String, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    Text(
        text = text,
        color = palette.text2,
        fontSize = 13.sp,
        textAlign = TextAlign.Center,
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 24.dp, horizontal = 8.dp),
    )
}

/** 可选日期输入框:点击弹出系统日期选择器;支持清空。 */
@Composable
internal fun ToolDateField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "年-月-日",
    enabled: Boolean = true,
    allowClear: Boolean = true,
) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    val shape = RoundedCornerShape(10.dp)
    val border = if (palette.isDark) Color(0xFFE8DCC8).copy(alpha = 0.12f) else Color(0xFFE4DDD0)
    val bg = if (palette.isDark) Color.White.copy(alpha = 0.04f) else Color(0xFFFDFBF8)
    fun openPicker() {
        val cal = Calendar.getInstance()
        val parts = value.take(10).split("-")
        if (parts.size == 3) {
            parts[0].toIntOrNull()?.let { cal.set(Calendar.YEAR, it) }
            parts[1].toIntOrNull()?.let { cal.set(Calendar.MONTH, (it - 1).coerceIn(0, 11)) }
            parts[2].toIntOrNull()?.let { cal.set(Calendar.DAY_OF_MONTH, it.coerceIn(1, 31)) }
        }
        DatePickerDialog(
            context,
            { _, y, m, d ->
                onValueChange(
                    String.format(Locale.US, "%04d-%02d-%02d", y, m + 1, d),
                )
            },
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH),
            cal.get(Calendar.DAY_OF_MONTH),
        ).show()
    }
    Row(
        modifier = modifier
            .heightIn(min = 36.dp)
            .clip(shape)
            .background(bg, shape)
            .border(1.dp, border, shape),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .epClickable(enabled = enabled) { openPicker() }
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = if (value.isBlank()) placeholder else value,
                color = if (!enabled) palette.text3 else if (value.isBlank()) palette.text3 else palette.text,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            ToolGlyphIcon(ToolGlyph.Calendar, palette.text3, size = 14.dp)
        }
        if (allowClear && value.isNotBlank() && enabled) {
            Box(
                modifier = Modifier
                    .epClickable { onValueChange("") }
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                ToolGlyphIcon(ToolGlyph.Close, palette.text3, size = 13.dp)
            }
        }
    }
}

/** 复选框标签(ICO 尺寸选择)。 */
@Composable
internal fun ToolCheckPill(label: String, checked: Boolean, onClick: () -> Unit, enabled: Boolean = true) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(8.dp)
    val bg = if (checked) palette.brand.copy(alpha = if (palette.isDark) 0.24f else 0.14f) else Color.Transparent
    val fg = when {
        !enabled -> palette.text3
        checked -> palette.brand
        else -> palette.text2
    }
    Row(
        modifier = Modifier
            .clip(shape)
            .background(bg, shape)
            .border(1.dp, if (checked) palette.brand.copy(alpha = 0.6f) else palette.border, shape)
            .epClickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (checked) {
            ToolGlyphIcon(ToolGlyph.CaretRight, fg, size = 11.dp, strokeWidth = 2.4f)
        }
        Text(label, color = fg, fontSize = 12.5.sp)
    }
}

/** 小号文字按钮(用纯文本 + epClickable,避免按钮高度偏大)。 */
@Composable
internal fun ToolInlineAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color? = null,
    enabled: Boolean = true,
    fontSize: Int = 12.5f.toInt(),
) {
    val palette = LocalPalette.current
    Text(
        text = text,
        color = if (!enabled) palette.text3 else (color ?: palette.brand),
        fontSize = fontSize.sp,
        fontWeight = FontWeight.Medium,
        modifier = modifier
            .epClickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 3.dp),
    )
}

/** 图标按钮。 */
@Composable
internal fun ToolIconAction(
    glyph: ToolGlyph,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color? = null,
    enabled: Boolean = true,
    size: Int = 15,
    padding: Int = 6,
) {
    val palette = LocalPalette.current
    Box(
        modifier = modifier
            .epClickable(enabled = enabled, onClick = onClick)
            .padding(padding.dp),
        contentAlignment = Alignment.Center,
    ) {
        ToolGlyphIcon(
            glyph = glyph,
            tint = if (enabled) (tint ?: palette.text2) else palette.text3.copy(alpha = 0.5f),
            size = size.dp,
        )
    }
}

/* ---------------- Android 文件/下载辅助 ---------------- */

/** 写入系统「下载/ihomy」目录(API 29+ 无需存储权限)。 */
internal fun saveToolBytes(context: Context, bytes: ByteArray, fileName: String, mime: String): Boolean {
    if (fileName.isBlank()) return false
    val safeName = fileName.replace('/', '_').replace('\\', '_')
    return try {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, safeName)
            put(MediaStore.Downloads.MIME_TYPE, mime)
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/ihomy")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return false
        val ok = try {
            resolver.openOutputStream(uri)?.use { out ->
                out.write(bytes)
                out.flush()
                true
            } ?: false
        } catch (_: Exception) {
            false
        }
        if (!ok) {
            runCatching { resolver.delete(uri, null, null) }
            return false
        }
        val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
        resolver.update(uri, done, null, null)
        true
    } catch (_: Exception) {
        false
    }
}

internal fun readToolUriBytes(context: Context, uri: Uri): ByteArray? {
    return try {
        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
    } catch (_: Exception) {
        null
    }
}

internal fun toolUriName(context: Context, uri: Uri): String {
    var name = uri.lastPathSegment?.substringAfterLast('/') ?: "file"
    runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) {
                    val value = cursor.getString(idx)
                    if (!value.isNullOrBlank()) name = value
                }
            }
        }
    }
    return name
}

internal fun toolUriSize(context: Context, uri: Uri): Long {
    runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (idx >= 0 && !cursor.isNull(idx)) return cursor.getLong(idx)
            }
        }
    }
    return readToolUriBytes(context, uri)?.size?.toLong() ?: 0L
}

internal fun toolDeltaText(origSize: Long, newSize: Long): String {
    if (origSize <= 0L) return ""
    val ratio = ((1.0 - newSize.toDouble() / origSize.toDouble()) * 100.0).roundToInt()
    return if (ratio >= 0) "比原图小 $ratio%" else "比原图大 ${abs(ratio)}%"
}

internal fun toolFormatPadded(value: Int, width: Int): String =
    value.toString().padStart(width, '0')

internal fun toolRoundToLong(value: Double): Long = if (value.isFinite()) value.roundToLong() else 0L
