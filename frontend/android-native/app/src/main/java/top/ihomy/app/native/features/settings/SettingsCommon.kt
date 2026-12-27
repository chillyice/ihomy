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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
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
import java.io.InputStream
import java.io.OutputStream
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
        // 这里复制的是令牌、邀请码或家庭链接，不让系统剪贴板预览明文。
        val clip = ClipData.newPlainText(label, text)
        clip.description.extras = android.os.PersistableBundle().apply {
            putBoolean("android.content.extra.IS_SENSITIVE", true)
        }
        manager.setPrimaryClip(clip)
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
    IhomyCard(
        modifier = modifier.fillMaxWidth().padding(bottom = 16.dp),
        padding = PaddingValues(20.dp),
    ) {
        if (title != null) {
            SectionLabel(title)
            Spacer(Modifier.height(10.dp))
        }
        content()
    }
}

/** 让窄屏表单的输入与操作按钮分行，宽屏仍保留单行。 */
@Composable
internal fun SettingsActionLayout(
    minimumRowWidth: Dp = 440.dp,
    content: @Composable (textModifier: Modifier, buttonModifier: Modifier) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth < minimumRowWidth) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                content(Modifier.fillMaxWidth(), Modifier.fillMaxWidth())
            }
        } else {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                content(Modifier.weight(1f), Modifier)
            }
        }
    }
}

@Composable
internal fun HintText(text: String, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    Text(
        text = text,
        color = palette.text2,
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SettingsRadioRow(
    options: List<Pair<String, String>>,
    value: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    FlowRow(
        modifier = modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        options.forEach { (key, label) ->
            val selected = key == value
            Row(
                modifier = Modifier
                    .heightIn(min = 40.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .selectable(selected, role = Role.RadioButton, onClick = { onSelect(key) })
                    .padding(end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val shape = RoundedCornerShape(8.dp)
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .background(if (selected) palette.brand else Color.Transparent, shape)
                        .border(1.dp, if (selected) palette.brand else palette.border, shape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (selected) Box(Modifier.size(4.dp).background(Color.White, shape))
                }
                Text(label, color = if (selected) palette.brand else palette.text, fontSize = 14.sp)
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

/** 对齐 views/settings/SettingsIcon.vue 中未包含在通用 SettingsIcon 里的图形。 */
private data class SettingsStroke(
    val path: String,
    val fill: String? = null,
    val width: Float = 1.5f,
    val angle: Float = 0f,
    val pivot: Offset = Offset(16f, 16f),
)

private val settingsShapes = mapOf(
    "privacy" to listOf(
        SettingsStroke("M16 3 27 7v8c0 6.5-4.1 11-11 14C9 26 5 21.5 5 15V7Z", "sage", angle = -4f),
        SettingsStroke("M12.5 14v-2a3.5 3.5 0 0 1 7 0v2", angle = -4f),
        SettingsStroke("M12.5 13H19.5Q22 13 22 15.5V20Q22 22.5 19.5 22.5H12.5Q10 22.5 10 20V15.5Q10 13 12.5 13Z", "paper", angle = -4f),
        SettingsStroke("M16 17v2", width = 2.2f, angle = -4f),
    ),
    "health" to listOf(
        SettingsStroke("M11 11V8c0-2 1.3-3 3-3h4c1.7 0 3 1 3 3v3"),
        SettingsStroke("M7.5 9.5H24.5Q28.5 9.5 28.5 13.5V23.5Q28.5 27.5 24.5 27.5H7.5Q3.5 27.5 3.5 23.5V13.5Q3.5 9.5 7.5 9.5Z", "sage"),
        SettingsStroke("M16 23.2c-2.6-1.6-6-4.1-6-6.7a3.3 3.3 0 0 1 6-1.7 3.3 3.3 0 0 1 6 1.7c0 2.6-3.5 5.2-6 6.7Z", "paper"),
    ),
    "pointsRule" to listOf(
        SettingsStroke("m10.5 18-3 10 5-2 3 3 2.5-10M21 18l4 10-5-1.8-2.5 2.8-3.5-10", "clay"),
        SettingsStroke("M6.6 12.8a9.4 9.4 0 1 0 18.8 0a9.4 9.4 0 1 0 -18.8 0Z", "honey"),
        SettingsStroke("m16 7.1 1.7 3.6 4 .6-2.9 2.8.7 4-3.5-1.9-3.5 1.9.7-4-2.9-2.8 4-.6Z", "paper"),
    ),
    "ai" to listOf(
        SettingsStroke("M15.5 10.5V7.3C15.5 4 18.8 3 22 3c-.5 3.5-2.8 5.5-6.5 4.7", "sage"),
        SettingsStroke("M6 17H3.5v5H6m20-5h2.5v5H26", "honey"),
        SettingsStroke("M11.3 10.2H20.8Q26.3 10.2 26.3 15.7V21.2Q26.3 26.7 20.8 26.7H11.3Q5.8 26.7 5.8 21.2V15.7Q5.8 10.2 11.3 10.2Z", "paper"),
        SettingsStroke("M11 16.5v2m10-2v2m-7 3c1.1 1.3 3 1.3 4.1 0", width = 2f),
    ),
    "backup" to listOf(
        SettingsStroke("m5.5 13 1 14.3 19.3-.1 1-14.2Z", "honey"),
        SettingsStroke("M4 13.5h24v-5H4Z", "paper"),
        SettingsStroke("M16 23.3v-8m-3.5 3.5 3.5-3.5 3.5 3.5"),
        SettingsStroke("m9 8.5 1-4.2L23 5l-.2 3.5", "sage"),
    ),
    "content" to listOf(
        SettingsStroke("M7.8 6.5H24.2Q27 6.5 27 9.3V25.2Q27 28 24.2 28H7.8Q5 28 5 25.2V9.3Q5 6.5 7.8 6.5Z", "paper", angle = -4f),
        SettingsStroke("M5 13V9.2a2.7 2.7 0 0 1 2.7-2.7h16.6A2.7 2.7 0 0 1 27 9.2V13Z", "clay", angle = -4f),
        SettingsStroke("M10.5 4.2v5m11-5v5m-12 8.3h3m-3 5h3m3.3-2.5 2.5 2.5 4.6-5.5", angle = -4f),
    ),
    "media" to listOf(
        SettingsStroke("M5 13h22v12a2.2 2.2 0 0 1-2.2 2.2H7.2A2.2 2.2 0 0 1 5 25Z", "sage"),
        SettingsStroke("M5 8h22v5H5Z", "paper", angle = -12f, pivot = Offset(5f, 13f)),
        SettingsStroke("m9 8 2.8 5m4-5 2.8 5m4-5 2.8 5", angle = -12f, pivot = Offset(5f, 13f)),
        SettingsStroke("m13.5 16.4 6.4 3.5-6.4 3.7Z", "paper"),
    ),
    "capabilities" to listOf(
        SettingsStroke("M11 3H20Q24 3 24 7V25Q24 29 20 29H11Q7 29 7 25V7Q7 3 11 3Z", "paper", angle = 5f),
        SettingsStroke("M13 6h5M13 25h5M11 15l3 3 6-7", angle = 5f),
    ),
    "storage" to listOf(
        SettingsStroke("m5 7 3-3h16l3 3", "paper"),
        SettingsStroke("M6.6 7H25.4Q27 7 27 8.6V25.4Q27 27 25.4 27H6.6Q5 27 5 25.4V8.6Q5 7 6.6 7Z", "honey"),
        SettingsStroke("M5 17h22m-19 10v1.5m16-1.5v1.5"),
        SettingsStroke("M12.5 10.5h7v3h-7Zm0 10h7v3h-7Z", "paper"),
    ),
    "features" to listOf(
        SettingsStroke("M7 5H25Q28 5 28 8V24Q28 27 25 27H7Q4 27 4 24V8Q4 5 7 5Z", "paper", angle = -3f),
        SettingsStroke("M10 9H22Q24.5 9 24.5 11.5V11.5Q24.5 14 22 14H10Q7.5 14 7.5 11.5V11.5Q7.5 9 10 9Z", "sage", angle = -3f),
        SettingsStroke("M19.7 11.5a1.8 1.8 0 1 0 3.6 0a1.8 1.8 0 1 0 -3.6 0Z", "paper", angle = -3f),
        SettingsStroke("M10 17H22Q24.5 17 24.5 19.5V19.5Q24.5 22 22 22H10Q7.5 22 7.5 19.5V19.5Q7.5 17 10 17Z", "clay", angle = -3f),
        SettingsStroke("M8.7 19.5a1.8 1.8 0 1 0 3.6 0a1.8 1.8 0 1 0 -3.6 0Z", "paper", angle = -3f),
        SettingsStroke("M7.5 24.6h4m3 0h4", width = 1.8f, angle = -3f),
    ),
)
@Composable
internal fun SettingsIconBadge(name: String, size: Dp = 28.dp) {
    val components = settingsShapes[name]
    if (components == null) {
        SettingsIcon(name, size = size)
        return
    }
    val dark = LocalPalette.current.isDark
    val paths = remember(name) {
        components.mapNotNull { item -> runCatching { item to PathParser().parsePathString(item.path).toPath() }.getOrNull() }
    }
    val ink = if (dark) Color(0xFFEFDCC0) else Color(0xFF674D36)
    val paper = if (dark) Color(0xFF735D48) else Color(0xFFF7E9CA)
    val clay = if (dark) Color(0xFF955F51) else Color(0xFFCE8B77)
    val honey = if (dark) Color(0xFF8C6B40) else Color(0xFFD7B17B)
    val sage = if (dark) Color(0xFF606F51) else Color(0xFFA4B18B)
    Canvas(Modifier.size(size)) {
        val unit = this.size.minDimension / 32f
        scale(unit, unit, pivot = Offset.Zero) {
            paths.forEach { (component, path) ->
                val fill = when (component.fill) {
                    "paper" -> paper
                    "clay" -> clay
                    "honey" -> honey
                    "sage" -> sage
                    "ink" -> ink
                    else -> null
                }
                rotate(component.angle, component.pivot) {
                    if (fill != null) drawPath(path, fill)
                    drawPath(path, ink, style = Stroke(
                        width = component.width,
                        cap = androidx.compose.ui.graphics.StrokeCap.Round,
                        join = androidx.compose.ui.graphics.StrokeJoin.Round,
                    ))
                }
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
        .followRedirects(false)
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
    val generation = env.session.sessionGeneration
    fun stillCurrent() = env.session.isLoggedIn && generation == env.session.sessionGeneration
    val expired = DownloadResult(false, error = "登录状态已变更，请重试")
    try {
        var token = env.session.validAccessToken() ?: return@withContext expired
        val url = AppConfig.apiBase.trimEnd('/') + (if (path.startsWith("/")) path else "/$path") + buildQuery(query)
        val builder = Request.Builder().url(url)
        if (method == "POST") {
            builder.post((jsonBody ?: "{}").toRequestBody("application/json; charset=utf-8".toMediaTypeOrNull()))
        }
        repeat(2) { attempt ->
            currentCoroutineContext().ensureActive()
            if (!stillCurrent()) return@withContext expired
            val request = builder.header("Authorization", "Bearer $token").build()
            downloadClient.newCall(request).execute().use { response ->
                if (response.code == 401) {
                    if (!stillCurrent()) return@withContext expired
                    if (attempt == 0) {
                        response.close()
                        token = env.session.refreshAfterUnauthorized(token) ?: return@withContext expired
                        return@repeat
                    }
                    env.session.clearLocalSession(generation, token)
                    return@withContext expired
                }
                val format = response.header("Content-Type").orEmpty().substringBefore(';').trim().lowercase()
                if (!response.isSuccessful || format.contains("json") || format == "text/html") {
                    val message = runCatching {
                        val obj = kotlinx.serialization.json.Json.parseToJsonElement(response.peekBody(8192L).string()).jsonObject
                        obj.string("message")
                    }.getOrNull()
                    return@withContext DownloadResult(false, error = message?.takeIf { it.isNotBlank() } ?: "下载失败(${response.code})")
                }
                val body = response.body ?: return@withContext DownloadResult(false, error = "文件为空")
                val saved = saveToDownloads(context, filename, mime, body.byteStream(), ::stillCurrent)
                return@withContext DownloadResult(true, path = saved)
            }
        }
        expired
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        DownloadResult(false, error = (e as? ApiError)?.userMessage ?: "下载失败，请检查网络和可用空间后重试")
    }
}

private fun buildQuery(query: Map<String, String?>): String {
    if (query.isEmpty()) return ""
    val encoded = query.entries.filter { it.value != null }.joinToString("&") { (key, value) ->
        "${Uri.encode(key)}=${Uri.encode(value.orEmpty())}"
    }
    return if (encoded.isBlank()) "" else "?$encoded"
}

/** 个人导出和家庭包可能包含原图，只在传输完成且账号未变时发布。 */
private suspend fun saveToDownloads(
    context: Context,
    filename: String,
    mime: String,
    input: InputStream,
    stillCurrent: () -> Boolean,
): String {
    suspend fun streamTo(output: OutputStream) {
        val buffer = ByteArray(64 * 1024)
        var copied = 0L
        while (true) {
            currentCoroutineContext().ensureActive()
            check(stillCurrent())
            val count = input.read(buffer)
            if (count < 0) break
            output.write(buffer, 0, count)
            copied += count
        }
        check(copied > 0L)
    }

    val resolver = context.contentResolver
    val values = ContentValues().apply {
        put(MediaStore.Downloads.DISPLAY_NAME, filename)
        put(MediaStore.Downloads.MIME_TYPE, mime)
        put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/ihomy")
        put(MediaStore.Downloads.IS_PENDING, 1)
    }
    val uri = runCatching { resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) }.getOrNull()
    if (uri == null) {
        val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.cacheDir
        val file = File.createTempFile(filename.substringBeforeLast('.') + "-", "." + filename.substringAfterLast('.'), dir)
        try {
            file.outputStream().use { streamTo(it) }
            return file.absolutePath
        } catch (e: Exception) {
            file.delete()
            throw e
        }
    }
    try {
        requireNotNull(resolver.openOutputStream(uri)).use { streamTo(it) }
        currentCoroutineContext().ensureActive()
        check(stillCurrent())
        values.clear()
        values.put(MediaStore.Downloads.IS_PENDING, 0)
        check(resolver.update(uri, values, null, null) > 0)
        return "下载/ihomy/$filename"
    } catch (e: Exception) {
        runCatching { resolver.delete(uri, null, null) }
        throw e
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
