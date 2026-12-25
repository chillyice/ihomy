package top.ihomy.app.nativeclient.features.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import top.ihomy.app.nativeclient.AppEnvironment
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.IhomyCard
import top.ihomy.app.nativeclient.core.design.IhomySwitch
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.SectionLabel
import top.ihomy.app.nativeclient.core.design.SettingsIcon
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.net.ApiError
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.TimeUnit

// ---------- JSON 取值工具(后端字段多为可选,容错读取) ----------

internal val JsonElement?.asObject: JsonObject?
    get() = this as? JsonObject

internal val JsonElement?.asArray: List<JsonElement>
    get() = (this as? JsonArray) ?: emptyList()

internal fun JsonObject.string(key: String): String? = when (val v = this[key]) {
    null, JsonNull -> null
    is JsonPrimitive -> v.contentOrNull
    else -> null
}

internal fun JsonObject.rawString(key: String): String =
    when (val v = this[key]) {
        null, JsonNull -> ""
        is JsonPrimitive -> v.contentOrNull.orEmpty()
        else -> v.toString()
    }

internal fun JsonObject.boolOrNull(key: String): Boolean? = when (val v = this[key]) {
    null, JsonNull -> null
    is JsonPrimitive -> v.booleanOrNull ?: when (v.contentOrNull) {
        "1", "true" -> true
        "0", "false" -> false
        else -> null
    }
    else -> null
}

internal fun JsonObject.bool(key: String, fallback: Boolean = false): Boolean = boolOrNull(key) ?: fallback

internal fun JsonObject.longOrNull(key: String): Long? = when (val v = this[key]) {
    null, JsonNull -> null
    is JsonPrimitive -> v.longOrNull ?: v.contentOrNull?.toLongOrNull()
    else -> null
}

internal fun JsonObject.long(key: String, fallback: Long = 0L): Long = longOrNull(key) ?: fallback

internal fun JsonObject.int(key: String, fallback: Int = 0): Int =
    when (val v = this[key]) {
        null, JsonNull -> fallback
        is JsonPrimitive -> v.intOrNull ?: v.contentOrNull?.toIntOrNull() ?: fallback
        else -> fallback
    }

internal fun JsonObject.intOrNull(key: String): Int? = when (val v = this[key]) {
    null, JsonNull -> null
    is JsonPrimitive -> v.intOrNull ?: v.contentOrNull?.toIntOrNull()
    else -> null
}

internal fun JsonObject.array(key: String): List<JsonElement> = (this[key] as? JsonArray) ?: emptyList()

internal fun JsonObject.objects(key: String): List<JsonObject> = array(key).mapNotNull { it as? JsonObject }

internal fun ApiError.displayMessage(fallback: String): String {
    val message = userMessage?.takeIf { it.isNotBlank() }
    return message ?: fallback
}

internal fun Throwable.displayMessage(fallback: String): String =
    (this as? ApiError)?.displayMessage(fallback) ?: fallback

// ---------- 通用小工具 ----------

internal fun Context.toast(message: String) {
    Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
}

internal fun Context.copyPlainText(label: String, text: String): Boolean {
    return try {
        val manager = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        manager.setPrimaryClip(ClipData.newPlainText(label, text))
        true
    } catch (_: Exception) {
        false
    }
}

internal fun formatDateTime(raw: String?): String {
    val value = raw?.trim().orEmpty()
    if (value.isEmpty()) return ""
    return try {
        OffsetDateTime.parse(value).atZoneSameInstant(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.US))
    } catch (_: Exception) {
        try {
            LocalDateTime.parse(value).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.US))
        } catch (_: Exception) {
            try {
                Instant.parse(value).atZone(ZoneId.systemDefault())
                    .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.US))
            } catch (_: Exception) {
                try {
                    LocalDate.parse(value.take(10)).format(DateTimeFormatter.ISO_LOCAL_DATE)
                } catch (_: Exception) {
                    value
                }
            }
        }
    }
}

internal fun formatDate(raw: String?): String {
    val value = raw?.trim().orEmpty()
    if (value.isEmpty()) return ""
    return value.take(10)
}

internal fun formatBytes(bytes: Long?): String {
    val value = (bytes ?: 0L).coerceAtLeast(0L)
    if (value < 1024L) return "$value B"
    val units = arrayOf("KB", "MB", "GB", "TB")
    var size = value.toDouble()
    var index = -1
    while (size >= 1024.0 && index < units.lastIndex) {
        size /= 1024.0
        index++
    }
    return if (size >= 100 || index >= 2) {
        String.format(Locale.US, "%.1f %s", size, units[index])
    } else {
        String.format(Locale.US, "%.0f %s", size, units[index])
    }
}

internal fun todayIso(offsetDays: Int = 0): String =
    LocalDate.now().plusDays(offsetDays.toLong()).format(DateTimeFormatter.ISO_LOCAL_DATE)

internal fun taskStatusTitle(status: String?): String = when (status) {
    "RUNNING" -> "生成中"
    "SUCCESS" -> "已完成"
    "FAILED" -> "失败"
    "PURGED" -> "已清理"
    else -> status.orEmpty()
}

internal fun statusTagKind(status: String?): top.ihomy.app.nativeclient.core.design.EpTagKind = when (status) {
    "RUNNING" -> top.ihomy.app.nativeclient.core.design.EpTagKind.Warning
    "SUCCESS" -> top.ihomy.app.nativeclient.core.design.EpTagKind.Success
    "FAILED" -> top.ihomy.app.nativeclient.core.design.EpTagKind.Danger
    else -> top.ihomy.app.nativeclient.core.design.EpTagKind.Info
}

// ---------- 通用 UI ----------

@Composable
internal fun SettingsCard(
    title: String? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalPalette.current
    IhomyCard(
        modifier = modifier.fillMaxWidth().padding(bottom = 16.dp),
        padding = PaddingValues(horizontal = 18.dp, vertical = 18.dp),
    ) {
        if (title != null) {
            SectionLabel(title)
            Spacer(Modifier.height(10.dp))
        }
        content()
        if (palette.isDark && false) Spacer(Modifier.height(0.dp))
    }
}

@Composable
internal fun HintText(text: String, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    Text(
        text = text,
        color = if (palette.isDark) Color(0xFF9A9088) else Color(0xFF776E62),
        fontSize = 12.sp,
        lineHeight = 18.sp,
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
internal fun NoteText(text: String, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    Text(
        text = text,
        color = palette.text2,
        fontSize = 13.sp,
        lineHeight = 20.sp,
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
internal fun SettingsSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    enabled: Boolean = true,
) {
    val palette = LocalPalette.current
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = if (enabled) palette.text else palette.text3, fontSize = 14.sp, lineHeight = 20.sp)
            if (!description.isNullOrBlank()) {
                Text(description, color = palette.text2, fontSize = 12.sp, lineHeight = 18.sp)
            }
        }
        IhomySwitch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    }
}

@Composable
internal fun SettingsActionRow(
    title: String,
    description: String? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val palette = LocalPalette.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = palette.text, fontSize = 14.sp, lineHeight = 20.sp)
            if (!description.isNullOrBlank()) {
                Text(description, color = palette.text2, fontSize = 12.sp, lineHeight = 18.sp)
            }
        }
        if (trailing != null) trailing()
    }
}

@Composable
internal fun SettingsTag(text: String, kind: top.ihomy.app.nativeclient.core.design.EpTagKind) {
    top.ihomy.app.nativeclient.core.design.EpTag(text = text, kind = kind)
}

@Composable
internal fun SettingsSelect(
    value: String,
    options: List<Pair<String, String>>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "请选择",
    enabled: Boolean = true,
    clearable: Boolean = false,
    onClear: (() -> Unit)? = null,
) {
    val palette = LocalPalette.current
    var expanded by remember { mutableStateOf(false) }
    val label = options.firstOrNull { it.first == value }?.second ?: value.takeIf { it.isNotBlank() } ?: placeholder
    val shape = RoundedCornerShape(10.dp)
    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(if (palette.isDark) palette.card2 else palette.card)
                .border(1.dp, palette.border, shape)
                .epClickable(enabled = enabled) { if (enabled) expanded = true }
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = label,
                color = if (value.isBlank()) palette.text3 else palette.text,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (clearable && value.isNotBlank()) {
                Text(
                    text = "×",
                    color = palette.text2,
                    fontSize = 16.sp,
                    modifier = Modifier.clickable {
                        if (enabled) {
                            if (onClear != null) onClear() else onSelect("")
                        }
                    }.padding(horizontal = 2.dp),
                )
            }
            Text("▾", color = palette.text2, fontSize = 12.sp)
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = palette.card,
        ) {
            if (clearable) {
                DropdownMenuItem(
                    text = { Text(placeholder, color = palette.text3, fontSize = 13.sp) },
                    onClick = {
                        expanded = false
                        if (onClear != null) onClear() else onSelect("")
                    },
                )
            }
            options.forEach { (key, text) ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = text,
                            color = if (key == value) palette.brand else palette.text,
                            fontSize = 13.sp,
                            fontWeight = if (key == value) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    },
                    onClick = {
                        expanded = false
                        onSelect(key)
                    },
                )
            }
        }
    }
}

@Composable
internal fun SettingsRadioRow(
    options: List<Pair<String, String>>,
    value: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        options.forEach { (key, label) ->
            val selected = key == value
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .epClickable { onSelect(key) }
                    .padding(vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .border(
                            width = 1.5.dp,
                            color = if (selected) palette.brand else palette.border,
                            shape = RoundedCornerShape(9.dp),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (selected) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(palette.brand),
                        )
                    }
                }
                Text(label, color = palette.text, fontSize = 14.sp)
            }
        }
    }
}

@Composable
internal fun SettingsEmpty(text: String) {
    val palette = LocalPalette.current
    Box(
        modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = palette.text3, fontSize = 13.sp)
    }
}

@Composable
internal fun SettingsIconBadge(name: String, size: Dp = 28.dp) {
    val known = setOf("profile", "family", "appearance", "client", "settings", "dawn", "dusk", "language", "members")
    if (name in known) {
        SettingsIcon(name, size = size)
        return
    }
    SettingsVectorIcon(name, size)
}

@Composable
internal fun SettingsVectorIcon(name: String, size: Dp = 28.dp) {
    val palette = LocalPalette.current
    val ink = if (palette.isDark) Color(0xFFEFDCC0) else Color(0xFF674D36)
    val paper = if (palette.isDark) Color(0xFF735D48) else Color(0xFFF7E9CA)
    val clay = if (palette.isDark) Color(0xFF955F51) else Color(0xFFCE8B77)
    val honey = if (palette.isDark) Color(0xFF8C6B40) else Color(0xFFD7B17B)
    val sage = if (palette.isDark) Color(0xFF606F51) else Color(0xFFA4B18B)
    Canvas(modifier = Modifier.size(size)) {
        val u = this.size.minDimension / 32f
        fun p(x: Float, y: Float) = Offset(x * u, y * u)
        val stroke = Stroke(width = 1.5f * u, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)
        val rect = { w: Float, h: Float -> Size(w * u, h * u) }
        when (name) {
            "privacy", "capabilities" -> {
                val path = Path().apply {
                    moveTo(16 * u, 3 * u); lineTo(27 * u, 7 * u); lineTo(27 * u, 15 * u)
                    quadraticBezierTo(27 * u, 23 * u, 16 * u, 29 * u)
                    quadraticBezierTo(5 * u, 23 * u, 5 * u, 15 * u); lineTo(5 * u, 7 * u); close()
                }
                drawPath(path, sage)
                drawPath(path, ink, style = stroke)
                drawRoundRect(paper, p(10f, 13f), rect(12f, 10f), CornerRadius(2.5f * u))
                drawRoundRect(ink, p(10f, 13f), rect(12f, 10f), CornerRadius(2.5f * u), style = stroke)
                drawArc(ink, 180f, 180f, false, p(12.5f, 10f), Size(7f * u, 7f * u), style = stroke)
            }
            "health" -> {
                drawRoundRect(sage, p(3.5f, 9.5f), rect(25f, 18f), CornerRadius(4f * u))
                drawRoundRect(ink, p(3.5f, 9.5f), rect(25f, 18f), CornerRadius(4f * u), style = stroke)
                drawArc(ink, 180f, 180f, false, p(11f, 5f), Size(10f * u, 8f * u), style = stroke)
                val heart = Path().apply {
                    moveTo(16 * u, 23.2f)
                    cubicTo(13.4f * u, 21.6f * u, 10 * u, 19.1f * u, 10 * u, 16.5f * u)
                    cubicTo(10 * u, 13.6f * u, 13f * u, 12.8f * u, 16 * u, 14.8f * u)
                    cubicTo(19 * u, 12.8f * u, 22 * u, 13.6f * u, 22 * u, 16.5f * u)
                    cubicTo(22 * u, 19.1f * u, 18.6f * u, 21.6f * u, 16 * u, 23.2f * u); close()
                }
                drawPath(heart, paper)
            }
            "pointsRule" -> {
                drawCircle(clay, 9f * u, p(16f, 12.8f))
                drawCircle(ink, 9.4f * u, p(16f, 12.8f), style = stroke)
                val star = Path().apply {
                    moveTo(16 * u, 7.1f * u); lineTo(17.7f * u, 10.7f * u); lineTo(21.7f * u, 11.3f * u)
                    lineTo(18.8f * u, 14.1f * u); lineTo(19.5f * u, 18.1f * u); lineTo(16 * u, 16.2f * u)
                    lineTo(12.5f * u, 18.1f * u); lineTo(13.2f * u, 14.1f * u); lineTo(10.3f * u, 11.3f * u)
                    lineTo(14.3f * u, 10.7f * u); close()
                }
                drawPath(star, paper)
            }
            "ai" -> {
                drawRoundRect(paper, p(5.8f, 10.2f), rect(20.5f, 16.5f), CornerRadius(5.5f * u))
                drawRoundRect(ink, p(5.8f, 10.2f), rect(20.5f, 16.5f), CornerRadius(5.5f * u), style = stroke)
                drawCircle(honey, 2f * u, p(11f, 17f)); drawCircle(honey, 2f * u, p(21f, 17f))
                drawLine(ink, p(13f, 21f), p(19f, 21f), 1.5f * u)
                drawLine(ink, p(15.5f, 10.5f), p(15.5f, 7f), 1.5f * u)
                drawCircle(sage, 2.6f * u, p(15.5f, 5f))
            }
            "backup" -> {
                drawRoundRect(honey, p(5.5f, 13f), rect(21f, 14.5f), CornerRadius(1f * u))
                drawRoundRect(paper, p(4f, 8.5f), rect(24f, 5f), CornerRadius(1f * u))
                drawLine(ink, p(16f, 23.3f), p(16f, 15.3f), 1.5f * u)
                drawLine(ink, p(12.5f, 18.8f), p(16f, 15.3f), 1.5f * u)
                drawLine(ink, p(19.5f, 18.8f), p(16f, 15.3f), 1.5f * u)
            }
            "content" -> {
                drawRoundRect(paper, p(5f, 6.5f), rect(22f, 21.5f), CornerRadius(2.8f * u))
                drawRoundRect(clay, p(5f, 6.5f), rect(22f, 6.5f), CornerRadius(2.5f * u))
                drawLine(ink, p(10.5f, 4.2f), p(10.5f, 9.2f), 1.5f * u)
                drawLine(ink, p(21.5f, 4.2f), p(21.5f, 9.2f), 1.5f * u)
                drawLine(ink, p(10.5f, 17.5f), p(13.5f, 17.5f), 1.5f * u)
                drawLine(ink, p(10.5f, 22.5f), p(13.5f, 22.5f), 1.5f * u)
            }
            "media" -> {
                drawRoundRect(sage, p(5f, 13f), rect(22f, 14f), CornerRadius(2.2f * u))
                drawRoundRect(paper, p(5f, 8f), rect(22f, 5f), CornerRadius(1f * u))
                val play = Path().apply {
                    moveTo(13.5f * u, 16.4f * u); lineTo(19.9f * u, 19.9f * u); lineTo(13.5f * u, 23.6f * u); close()
                }
                drawPath(play, paper)
            }
            "storage" -> {
                drawRoundRect(honey, p(5f, 7f), rect(22f, 20f), CornerRadius(1.6f * u))
                drawRoundRect(paper, p(12.5f, 10.5f), rect(7f, 3f), CornerRadius(1f * u))
                drawRoundRect(paper, p(12.5f, 20.5f), rect(7f, 3f), CornerRadius(1f * u))
                drawLine(ink, p(5f, 17f), p(27f, 17f), 1.5f * u)
            }
            "features" -> {
                drawRoundRect(paper, p(4f, 5f), rect(24f, 22f), CornerRadius(3f * u))
                drawRoundRect(sage, p(7.5f, 9f), rect(17f, 5f), CornerRadius(2.5f * u))
                drawRoundRect(clay, p(7.5f, 17f), rect(17f, 5f), CornerRadius(2.5f * u))
                drawCircle(paper, 1.8f * u, p(21.5f, 11.5f))
                drawCircle(paper, 1.8f * u, p(10.5f, 19.5f))
            }
            "client" -> {
                rotate(5f, p(16f, 16f)) {
                    drawRoundRect(clay, p(7.5f, 2.8f), rect(17f, 26.4f), CornerRadius(3.2f * u))
                    drawRoundRect(paper, p(9.7f, 6f), rect(12.6f, 17.5f), CornerRadius(1.3f * u))
                    drawLine(ink, p(13.7f, 26.1f), p(18.2f, 26.1f), 1.5f * u)
                }
            }
            else -> {
                drawRoundRect(paper, p(5f, 4f), rect(22f, 24f), CornerRadius(3f * u))
                drawLine(ink, p(9f, 10.5f), p(23f, 10.5f), 1.5f * u)
                drawLine(ink, p(9f, 16.2f), p(23f, 16.2f), 1.5f * u)
                drawLine(ink, p(9f, 21.9f), p(23f, 21.9f), 1.5f * u)
            }
        }
    }
}

// ---------- 上传与下载 ----------

private const val DOWNLOAD_PREFS = "ihomy.settings.downloads"

internal suspend fun uploadUriToApi(
    context: Context,
    env: AppEnvironment,
    path: String,
    uri: Uri,
    field: String = "file",
): JsonElement? = withContext(Dispatchers.IO) {
    val resolver = context.contentResolver
    var displayName = "upload.bin"
    var mime: String? = null
    resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index >= 0) displayName = cursor.getString(index) ?: displayName
        }
    }
    mime = resolver.getType(uri)
    val bytes = resolver.openInputStream(uri)?.use { it.readBytes() }
        ?: throw IllegalStateException("无法读取文件")
    uploadBytesToApi(env, path, field, displayName, mime, bytes)
}

internal suspend fun uploadBytesToApi(
    env: AppEnvironment,
    path: String,
    field: String,
    filename: String,
    mime: String?,
    bytes: ByteArray,
): JsonElement? {
    val body = bytes.toRequestBody(mime?.toMediaTypeOrNull())
    val part = MultipartBody.Part.createFormData(field, filename, body)
    return env.api.postMultipart<JsonElement>(path, listOf(part))
}

internal suspend fun uploadFilesToApi(
    env: AppEnvironment,
    path: String,
    field: String,
    files: List<Pair<String, ByteArray>>,
    extraFields: Map<String, String> = emptyMap(),
): JsonElement? {
    val parts = mutableListOf<MultipartBody.Part>()
    files.forEach { (name, bytes) ->
        parts.add(MultipartBody.Part.createFormData(field, name, bytes.toRequestBody("application/octet-stream".toMediaTypeOrNull())))
    }
    extraFields.forEach { (key, value) ->
        parts.add(MultipartBody.Part.createFormData(key, value))
    }
    return env.api.postMultipart<JsonElement>(path, parts)
}

private val downloadClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(180, TimeUnit.SECONDS)
        .build()
}

internal data class DownloadResult(val ok: Boolean, val path: String = "", val error: String = "")

/** 下载后端文件流并保存到系统「下载」目录(Android 10+ 无需存储权限)。 */
internal suspend fun downloadApiFile(
    context: Context,
    env: AppEnvironment,
    path: String,
    method: String = "GET",
    jsonBody: String? = null,
    query: Map<String, String?> = emptyMap(),
    filename: String,
    mime: String = "application/octet-stream",
): DownloadResult = withContext(Dispatchers.IO) {
    val token = env.session.validAccessToken()
        ?: return@withContext DownloadResult(false, error = "登录状态已失效，请重新登录")
    val url = AppConfig.apiBase.trimEnd('/') + (if (path.startsWith("/")) path else "/$path") + buildQuery(query)
    val builder = Request.Builder().url(url).header("Authorization", "Bearer $token")
    if (method == "POST") {
        builder.post((jsonBody ?: "{}").toRequestBody("application/json; charset=utf-8".toMediaTypeOrNull()))
    } else {
        builder.get()
    }
    try {
        downloadClient.newCall(builder.build()).execute().use { response ->
            val bytes = response.body?.bytes() ?: ByteArray(0)
            if (!response.isSuccessful) {
                val text = runCatching { bytes.toString(Charsets.UTF_8) }.getOrDefault("")
                val message = runCatching {
                    val obj = kotlinx.serialization.json.Json.parseToJsonElement(text).jsonObject
                    obj.string("message") ?: ""
                }.getOrNull().orEmpty()
                return@withContext DownloadResult(false, error = message.ifBlank { "下载失败(${response.code})" })
            }
            val saved = saveToDownloads(context, filename, mime, bytes)
            if (saved.isBlank()) DownloadResult(false, error = "保存文件失败") else DownloadResult(true, path = saved)
        }
    } catch (e: Exception) {
        DownloadResult(false, error = e.message ?: "下载失败")
    }
}

private fun buildQuery(query: Map<String, String?>): String {
    if (query.isEmpty()) return ""
    val encoded = query.entries.filter { it.value != null }.joinToString("&") { (key, value) ->
        "${Uri.encode(key)}=${Uri.encode(value.orEmpty())}"
    }
    return if (encoded.isBlank()) "" else "?$encoded"
}

private fun saveToDownloads(context: Context, filename: String, mime: String, bytes: ByteArray): String {
    return try {
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, filename)
            put(MediaStore.Downloads.MIME_TYPE, mime)
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/ihomy")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: return saveToAppDir(context, filename, bytes)
        resolver.openOutputStream(uri)?.use { it.write(bytes) }
        values.clear()
        values.put(MediaStore.Downloads.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        "下载/ihomy/$filename"
    } catch (_: Exception) {
        saveToAppDir(context, filename, bytes)
    }
}

private fun saveToAppDir(context: Context, filename: String, bytes: ByteArray): String {
    return try {
        val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.cacheDir
        val file = File(dir, filename)
        file.writeBytes(bytes)
        file.absolutePath
    } catch (_: Exception) {
        ""
    }
}

// ---------- 本地偏好 ----------

internal fun settingsPrefs(context: Context) = context.getSharedPreferences("ihomy_settings", Context.MODE_PRIVATE)

internal fun featureGateKey(userId: Long?) = "feature_gates_u${userId ?: 0}_v1"

internal fun readFeatureGates(context: Context, userId: Long?): MutableMap<String, String> {
    val raw = settingsPrefs(context).getString(featureGateKey(userId), null) ?: return mutableMapOf()
    return try {
        val obj = kotlinx.serialization.json.Json.parseToJsonElement(raw).jsonObject
        val out = mutableMapOf<String, String>()
        obj.forEach { (key, element) ->
            val state = (element as? JsonPrimitive)?.contentOrNull
            if (state == "off" || state == "adult") out[key] = state
        }
        out
    } catch (_: Exception) {
        mutableMapOf()
    }
}

internal fun writeFeatureGates(context: Context, userId: Long?, gates: Map<String, String>) {
    val clean = gates.filterValues { it == "off" || it == "adult" }
    val editor = settingsPrefs(context).edit()
    if (clean.isEmpty()) {
        editor.remove(featureGateKey(userId))
    } else {
        val json = JsonObject(clean.mapValues { JsonPrimitive(it.value) })
        editor.putString(featureGateKey(userId), json.toString())
    }
    editor.apply()
}
