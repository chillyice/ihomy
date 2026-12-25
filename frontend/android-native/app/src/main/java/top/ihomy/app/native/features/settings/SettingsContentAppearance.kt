@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package top.ihomy.app.nativeclient.features.settings

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import top.ihomy.app.nativeclient.AppEnvironment
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.BuildConfig
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.auth.SessionState
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpConfirmDialog
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.EpField
import top.ihomy.app.nativeclient.core.design.EpGlyph
import top.ihomy.app.nativeclient.core.design.EpGlyphIcon
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.EpNumberInput
import top.ihomy.app.nativeclient.core.design.EpTag
import top.ihomy.app.nativeclient.core.design.EpTagKind
import top.ihomy.app.nativeclient.core.design.IhomySwitch
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.WarmBlobColor
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.models.HomeDashboard
import top.ihomy.app.nativeclient.core.models.HomeModule
import top.ihomy.app.nativeclient.core.models.MemberItem
import top.ihomy.app.nativeclient.core.net.ApiError
import top.ihomy.app.nativeclient.core.net.decodeEnvelopeData
import top.ihomy.app.nativeclient.core.theme.Palette
import top.ihomy.app.nativeclient.core.theme.ThemePalettes
import top.ihomy.app.nativeclient.features.home.PublicHome
import top.ihomy.app.nativeclient.features.home.TodayResponse
import top.ihomy.app.nativeclient.features.home.timeOf
import top.ihomy.app.nativeclient.features.weather.WeatherCredentialForm
import top.ihomy.app.nativeclient.features.weather.WeatherCredentialView
import top.ihomy.app.nativeclient.features.weather.WeatherDetail
import top.ihomy.app.nativeclient.features.weather.WeatherLocation
import top.ihomy.app.nativeclient.findActivity
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan
import kotlin.math.roundToInt
import kotlin.random.Random

// ============================================================================
// 通用小工具
// ============================================================================

private const val MAX_IMAGE_UPLOAD_BYTES = 8L * 1024 * 1024

private val BG_PRESET_LIST: List<Pair<String, String>> = listOf(
    "amber" to "暖阳",
    "sage" to "林影",
    "linen" to "亚麻",
    "dusk" to "暮色",
    "plain" to "素色",
)
private val BG_PRESET_IDS = BG_PRESET_LIST.map { it.first }.toSet()

private fun parseJsonObject(raw: String?): JsonObject? {
    val text = raw?.trim().orEmpty()
    if (text.isEmpty()) return null
    return try {
        when (val element = Json.parseToJsonElement(text)) {
            is JsonObject -> element
            is JsonPrimitive -> if (element.isString) {
                (runCatching { Json.parseToJsonElement(element.content) }.getOrNull() as? JsonObject)
            } else null
            else -> null
        }
    } catch (_: Exception) {
        null
    }
}

private fun JsonElement?.numberOrNull(): Double? = when (this) {
    null, JsonNull -> null
    is JsonPrimitive -> contentOrNull?.toDoubleOrNull()
    else -> null
}

private fun JsonElement?.primitiveString(): String? = when (this) {
    null, JsonNull -> null
    is JsonPrimitive -> contentOrNull
    else -> null
}

private fun remotePrefValue(element: JsonElement?): String? = when (element) {
    null, JsonNull -> null
    is JsonPrimitive -> element.contentOrNull
    else -> element.toString()
}

private fun JsonObject.boolOrNullStrict(key: String): Boolean? {
    val primitive = this[key] as? JsonPrimitive ?: return null
    if (primitive.isString) return null
    return primitive.contentOrNull?.toBooleanStrictOrNull()
}

private fun JsonObject.doubleOrNull(key: String): Double? = this[key].numberOrNull()

private fun JsonObject.intOrNullRounded(key: String): Int? =
    this[key].numberOrNull()?.takeIf { it.isFinite() }?.roundToInt()

@Composable
private fun WebSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val palette = LocalPalette.current
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        IhomySwitch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
        Text(
            text = label,
            color = if (enabled) palette.text else palette.text3,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            lineHeight = 20.sp,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun CheckRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(4.dp)
    Row(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.55f)
            .epClickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(16.dp)
                .clip(shape)
                .background(if (checked) palette.brand else palette.card)
                .border(1.dp, if (checked) palette.brand else palette.border, shape),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                Canvas(Modifier.size(12.dp)) {
                    val s = size.minDimension
                    drawLine(
                        color = palette.brandText,
                        start = Offset(s * 0.2f, s * 0.52f),
                        end = Offset(s * 0.43f, s * 0.74f),
                        strokeWidth = 1.8.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        color = palette.brandText,
                        start = Offset(s * 0.43f, s * 0.74f),
                        end = Offset(s * 0.82f, s * 0.26f),
                        strokeWidth = 1.8.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
            }
        }
        Text(
            text = label,
            color = if (enabled) palette.text else palette.text3,
            fontSize = 14.sp,
            lineHeight = 20.sp,
        )
    }
}

@Composable
private fun SegmentedOptions(
    options: List<Pair<String, String>>,
    value: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    compact: Boolean = false,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(8.dp)
    Row(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.55f)
            .clip(shape)
            .border(1.dp, palette.border, shape)
            .background(if (palette.isDark) palette.card2.copy(alpha = 0.35f) else palette.card.copy(alpha = 0.6f)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEachIndexed { index, (key, label) ->
            val active = key == value
            if (index > 0) {
                Box(Modifier.width(1.dp).height(28.dp).background(palette.border))
            }
            Box(
                modifier = Modifier
                    .background(
                        if (active) palette.brand.copy(alpha = if (palette.isDark) 0.28f else 0.13f) else Color.Transparent,
                    )
                    .epClickable(enabled = enabled) { if (enabled) onSelect(key) }
                    .padding(horizontal = if (compact) 8.dp else 10.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    color = if (active) palette.brand else if (enabled) palette.text else palette.text3,
                    fontSize = if (compact) 12.sp else 13.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun PlainSlider(
    value: Int,
    range: IntRange,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    description: String? = null,
) {
    val palette = LocalPalette.current
    val sliderModifier = modifier.then(
        if (description != null) Modifier.semantics { contentDescription = description } else Modifier,
    )
    Slider(
        value = value.coerceIn(range.first, range.last).toFloat(),
        onValueChange = { onValueChange(it.roundToInt()) },
        valueRange = range.first.toFloat()..range.last.toFloat(),
        enabled = enabled,
        colors = SliderDefaults.colors(
            thumbColor = palette.brand,
            activeTrackColor = palette.brand,
            inactiveTrackColor = palette.border,
            disabledThumbColor = palette.text3,
            disabledActiveTrackColor = palette.text3,
            disabledInactiveTrackColor = palette.border,
        ),
        modifier = sliderModifier,
    )
}

@Composable
private fun SliderNumberRow(
    value: Int,
    range: IntRange,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        PlainSlider(
            value = value,
            range = range,
            onValueChange = onValueChange,
            modifier = Modifier.weight(1f),
            description = description,
        )
        Box(
            modifier = Modifier.semantics { contentDescription = description ?: "" },
        ) {
            EpInput(
                value = value.coerceIn(range.first, range.last).toString(),
                onValueChange = { raw ->
                    val digits = raw.filter { it in '0'..'9' }
                    if (digits.isEmpty()) {
                        onValueChange(range.first)
                    } else {
                        digits.toIntOrNull()?.let { onValueChange(it.coerceIn(range.first, range.last)) }
                    }
                },
                keyboardType = KeyboardType.Number,
                singleLine = true,
                modifier = Modifier.width(64.dp),
            )
        }
    }
}

@Composable
private fun NumberInputBox(
    value: String,
    onValueChange: (String) -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    min: Int = 1,
    description: String? = null,
) {
    val semanticsModifier = if (description != null) {
        Modifier.semantics { contentDescription = description }
    } else Modifier
    Box(modifier = modifier.alpha(if (enabled) 1f else 0.55f).then(semanticsModifier)) {
        EpNumberInput(
            value = value,
            onValueChange = { if (enabled) onValueChange(it) },
            min = min,
        )
        if (!enabled) {
            Box(Modifier.matchParentSize().epClickable(onClick = {}))
        }
    }
}

@Composable
private fun SolidDivider(modifier: Modifier = Modifier, color: Color = LocalPalette.current.border) {
    Box(modifier.fillMaxWidth().height(1.dp).background(color))
}

@Composable
private fun DashedDivider(modifier: Modifier = Modifier, color: Color = LocalPalette.current.border) {
    Canvas(modifier.fillMaxWidth().height(1.dp)) {
        val dash = 4.dp.toPx()
        val gap = 3.dp.toPx()
        var x = 0f
        while (x < size.width) {
            drawLine(
                color = color,
                start = Offset(x, size.height / 2f),
                end = Offset(minOf(x + dash, size.width), size.height / 2f),
                strokeWidth = 1.dp.toPx(),
            )
            x += dash + gap
        }
    }
}

@Composable
private fun LeadText(text: String, modifier: Modifier = Modifier) {
    HintText(text = text, modifier = modifier.fillMaxWidth())
}

@Composable
private fun WarningPlainButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(palette.warning.copy(alpha = if (palette.isDark) 0.16f else 0.08f))
            .border(1.dp, palette.warning.copy(alpha = 0.45f), shape)
            .epClickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text, color = palette.warning, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

// ============================================================================
// 背景图片选择(暖居背景与屏保共用,对应 BackgroundImagePicker.vue)
// ============================================================================

private data class BgImagePrefs(
    val pick: String = "preset",
    val preset: String = "linen",
    val url: String = "",
    val opacity: Int = 60,
)

private data class BgPatch(
    val pick: String? = null,
    val preset: String? = null,
    val url: String? = null,
    val opacity: Int? = null,
)

private fun isAllowedImageUrl(value: String?): Boolean {
    val url = value ?: return false
    if (url.startsWith("/files/")) return true
    return Regex("^https?://", RegexOption.IGNORE_CASE).containsMatchIn(url)
}

private fun normalizeBgImage(
    raw: JsonElement?,
    defaultPreset: String = "linen",
): BgImagePrefs {
    val src = raw as? JsonObject
    val pick = if (src?.string("pick") == "upload") "upload" else "preset"
    val presetRaw = src?.string("preset")
    val preset = if (presetRaw != null && presetRaw in BG_PRESET_IDS) presetRaw else defaultPreset
    val urlRaw = src?.string("url")
    val url = if (isAllowedImageUrl(urlRaw)) urlRaw.orEmpty() else ""
    val opacityRaw = src?.doubleOrNull("opacity")
    val opacity = if (opacityRaw != null && opacityRaw.isFinite()) {
        opacityRaw.roundToInt().coerceIn(20, 100)
    } else {
        60
    }
    return BgImagePrefs(pick = pick, preset = preset, url = url, opacity = opacity)
}

private fun applyBgPatch(base: BgImagePrefs, patch: BgPatch): BgImagePrefs {
    val raw = buildJsonObject {
        put("pick", patch.pick ?: base.pick)
        put("preset", patch.preset ?: base.preset)
        put("url", patch.url ?: base.url)
        put("opacity", patch.opacity ?: base.opacity)
    }
    return normalizeBgImage(raw, defaultPreset = base.preset)
}

@Composable
private fun PresetBackdrop(
    preset: String,
    palette: Palette,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        fun blob(color: Color, cx: Float, cy: Float, radius: Float, alpha: Float) {
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(color.copy(alpha = alpha), color.copy(alpha = 0f)),
                    center = Offset(w * cx, h * cy),
                    radius = max(w, h) * radius,
                ),
                size = Size(w, h),
            )
        }
        when (preset) {
            "amber" -> {
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(palette.bg, palette.bg2),
                        start = Offset(0f, 0f),
                        end = Offset(w, h),
                    ),
                    size = Size(w, h),
                )
                blob(WarmBlobColor(2, palette), 0.22f, 0.16f, 0.62f, 0.55f)
                blob(WarmBlobColor(1, palette), 0.82f, 0.06f, 0.55f, 0.42f)
            }
            "sage" -> {
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(palette.bg, palette.bg2),
                        start = Offset(w, 0f),
                        end = Offset(0f, h),
                    ),
                    size = Size(w, h),
                )
                blob(WarmBlobColor(3, palette), 0.14f, 0.76f, 0.60f, 0.50f)
                blob(WarmBlobColor(5, palette), 0.78f, 0.20f, 0.58f, 0.40f)
            }
            "linen" -> {
                drawRect(color = palette.bg, size = Size(w, h))
                drawRect(color = palette.card.copy(alpha = 0.42f), size = Size(w, h))
                val step = 6.dp.toPx()
                var y = 0f
                while (y < h) {
                    drawLine(
                        color = palette.text.copy(alpha = 0.045f),
                        start = Offset(0f, y),
                        end = Offset(w, y),
                        strokeWidth = 1.dp.toPx(),
                    )
                    y += step
                }
            }
            "dusk" -> {
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(palette.bg2, palette.bg),
                        start = Offset(0f, h),
                        end = Offset(w, 0f),
                    ),
                    size = Size(w, h),
                )
                blob(WarmBlobColor(1, palette), 0.76f, 0.82f, 0.62f, 0.50f)
                blob(WarmBlobColor(2, palette), 0.20f, 0.08f, 0.56f, 0.36f)
            }
            else -> {
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(palette.bg, palette.bg2),
                        start = Offset(0f, 0f),
                        end = Offset(0f, h),
                    ),
                    size = Size(w, h),
                )
            }
        }
    }
}

@Composable
private fun PresetTile(
    label: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    preset: String? = null,
    isCustom: Boolean = false,
    photoUrl: String? = null,
    disabled: Boolean = false,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier = modifier
            .alpha(if (disabled) 0.6f else 1f)
            .epClickable(enabled = !disabled) { if (!disabled) onClick() },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(58.dp)
                .clip(shape)
                .background(palette.card)
                .then(
                    when {
                        isCustom && photoUrl == null -> Modifier.drawBehind {
                            drawRoundRect(
                                color = if (active) palette.brand else palette.border.copy(alpha = 0.9f),
                                cornerRadius = CornerRadius(12.dp.toPx()),
                                style = Stroke(
                                    width = 2.dp.toPx(),
                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())),
                                ),
                            )
                        }
                        else -> Modifier.border(2.dp, if (active) palette.brand else Color.Transparent, shape)
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (isCustom) {
                if (photoUrl != null) {
                    AsyncImage(
                        model = AppConfig.fileUrl(photoUrl),
                        contentDescription = label,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.matchParentSize(),
                    )
                } else {
                    Text(text = "+", color = palette.text2, fontSize = 22.sp)
                }
            } else if (preset != null) {
                PresetBackdrop(preset = preset, palette = palette, modifier = Modifier.matchParentSize())
            }
        }
        Text(
            text = label,
            color = if (active) palette.brand else palette.text2,
            fontSize = 12.sp,
            fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

private data class PickedImageMeta(val mime: String?, val size: Long?)

private fun pickImageMeta(context: Context, uri: Uri): PickedImageMeta {
    var size: Long? = null
    try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (index >= 0 && !cursor.isNull(index)) size = cursor.getLong(index)
            }
        }
    } catch (_: Exception) {
    }
    if (size == null) {
        try {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { descriptor ->
                val length = descriptor.length
                if (length >= 0L) size = length
            }
        } catch (_: Exception) {
        }
    }
    val mime = try {
        context.contentResolver.getType(uri)
    } catch (_: Exception) {
        null
    }
    return PickedImageMeta(mime = mime, size = size)
}

@Composable
private fun BackgroundImagePicker(
    model: BgImagePrefs,
    onPatch: (BgPatch) -> Unit,
    modifier: Modifier = Modifier,
    showOpacity: Boolean = true,
    showPhoto: Boolean = true,
    customTile: Boolean = false,
    presetsLabel: String = "内置氛围",
) {
    val context = LocalContext.current
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val sessionState by env.session.state.collectAsState()
    val loggedIn = sessionState is SessionState.Authenticated
    val latestPatch by rememberUpdatedState(onPatch)
    var uploading by remember { mutableStateOf(false) }
    val hasPhoto = model.url.isNotBlank()

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null || uploading) return@rememberLauncherForActivityResult
        scope.launch {
            uploading = true
            try {
                val meta = pickImageMeta(context, uri)
                if (meta.mime == null || !meta.mime.startsWith("image/")) {
                    context.toast("请选择图片文件")
                    return@launch
                }
                if (meta.size != null && meta.size > MAX_IMAGE_UPLOAD_BYTES) {
                    context.toast("图片太大,请选择 8MB 以内的图片")
                    return@launch
                }
                val result = try {
                    uploadUriToApi(context, env, "/file/upload", uri)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
                val url = result?.asObject?.string("url").orEmpty()
                if (url.isBlank()) {
                    context.toast("上传失败,请稍后再试")
                    return@launch
                }
                latestPatch(BgPatch(pick = "upload", url = url))
                context.toast("背景已更新")
            } finally {
                uploading = false
            }
        }
    }

    fun pickFile() {
        if (!loggedIn) {
            context.toast("上传自己的照片需要先登录。")
            return
        }
        if (uploading) return
        launcher.launch("image/*")
    }

    fun onCustom() {
        if (uploading) return
        if (hasPhoto) latestPatch(BgPatch(pick = "upload")) else pickFile()
    }

    Column(modifier = modifier.fillMaxWidth()) {
        EpField(presetsLabel) {
            Column(Modifier.fillMaxWidth()) {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val gap = 10.dp
                    val columns = (((maxWidth + gap).value) / ((96.dp + gap).value)).toInt().coerceAtLeast(2)
                    val cellWidth = (maxWidth - gap * (columns - 1).toFloat()) / columns.toFloat()
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(gap),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        BG_PRESET_LIST.forEach { (id, label) ->
                            PresetTile(
                                label = label,
                                active = model.pick != "upload" && model.preset == id,
                                preset = id,
                                modifier = Modifier.width(cellWidth),
                                onClick = { latestPatch(BgPatch(pick = "preset", preset = id)) },
                            )
                        }
                        if (customTile) {
                            PresetTile(
                                label = "自定义",
                                active = model.pick == "upload",
                                isCustom = true,
                                photoUrl = model.url.takeIf { it.isNotBlank() },
                                disabled = uploading,
                                modifier = Modifier.width(cellWidth),
                                onClick = { onCustom() },
                            )
                        }
                    }
                }
                if (customTile) {
                    Spacer(Modifier.height(6.dp))
                    if (hasPhoto) {
                        Box(
                            modifier = Modifier.epClickable { pickFile() }.padding(vertical = 2.dp),
                        ) {
                            Text(text = "更换照片", color = palette.brand, fontSize = 12.sp, lineHeight = 18.sp)
                        }
                    } else {
                        HintText(text = if (loggedIn) "支持 JPG、PNG、WebP,建议横图,单张不超过 8MB。" else "上传自己的照片需要先登录。")
                    }
                }
            }
        }

        if (showPhoto) {
            DashedDivider()
            Spacer(Modifier.height(12.dp))
            EpField("我的照片") {
                Column(Modifier.fillMaxWidth()) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (hasPhoto) {
                            Box(
                                modifier = Modifier
                                    .width(132.dp)
                                    .height(74.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(palette.card2)
                                    .border(1.dp, palette.border, RoundedCornerShape(10.dp)),
                            ) {
                                AsyncImage(
                                    model = AppConfig.fileUrl(model.url),
                                    contentDescription = "当前背景照片",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.matchParentSize(),
                                )
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            EpButton(
                                text = if (hasPhoto) "更换照片" else "上传照片",
                                onClick = { pickFile() },
                                kind = EpButtonKind.Primary,
                                plain = true,
                                loading = uploading,
                            )
                            if (hasPhoto) {
                                EpButton(
                                    text = "移除照片",
                                    onClick = { latestPatch(BgPatch(pick = "preset", url = "")) },
                                    kind = EpButtonKind.Text,
                                    enabled = !uploading,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    HintText(text = if (loggedIn) "支持 JPG、PNG、WebP,建议横图,单张不超过 8MB。" else "上传自己的照片需要先登录。")
                }
            }
        }

        if (showOpacity) {
            DashedDivider()
            Spacer(Modifier.height(12.dp))
            EpField("背景浓度") {
                Column(Modifier.fillMaxWidth()) {
                    SliderNumberRow(
                        value = model.opacity,
                        range = 20..100,
                        onValueChange = { latestPatch(BgPatch(opacity = it)) },
                        description = "背景浓度",
                    )
                    Spacer(Modifier.height(4.dp))
                    HintText("数值越高背景越明显;觉得影响阅读就调低。")
                }
            }
        }
    }
}

@Composable
private fun WarmBgPreview(
    prefs: WarmBgPrefs,
    loggedIn: Boolean,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(12.dp)
    val kind = when {
        prefs.mode != "mine" -> null
        prefs.pick == "upload" && prefs.url.isNotBlank() -> if (loggedIn) "upload" else null
        else -> "preset"
    }
    Box(
        modifier = modifier
            .clip(shape)
            .background(palette.card)
            .border(1.dp, palette.border, shape)
            .semantics { contentDescription = "效果预览" },
    ) {
        when (kind) {
            "upload" -> {
                AsyncImage(
                    model = AppConfig.fileUrl(prefs.url),
                    contentDescription = "效果预览",
                    contentScale = ContentScale.Crop,
                    alpha = prefs.opacity.coerceIn(20, 100) / 100f,
                    modifier = Modifier.matchParentSize(),
                )
            }
            "preset" -> {
                PresetBackdrop(
                    preset = prefs.preset,
                    palette = palette,
                    modifier = Modifier.matchParentSize().alpha(prefs.opacity.coerceIn(20, 100) / 100f),
                )
            }
        }
    }
}

// ============================================================================
// 首页内容面板:每日内容 + 画面布局 + 天气(有 family:manage 权限时显示)
// ============================================================================

private val KNOWLEDGE_TYPE_LIST: List<Pair<String, String>> = listOf(
    "history" to "历史",
    "science" to "科学",
    "literature" to "文学",
    "life" to "生活",
)

private val PANEL_RESET_KEYS = listOf(
    "ihomy:vinyl:pos",
    "ihomy:music:pos",
    "ihomy:chat:float:v1",
    "ihomy:chat:panel:v1",
    "ihomy:chat:sheet:v1",
    "ihomy:chat:rail:v1",
    "ihomy:chat:rail:w:v1",
    "ihomy:chat:text:v1",
    "ihomy:games:lastRoomGame",
    "ihomy:room:autoReady",
    "ihomy:room:chat:v1",
    "ihomy:mahjong3d:view",
    "ihomy:call:mini:v1",
    "ihomy:last-doing:float:v1",
    "ihomy:last-doing:float:collapsed",
)

@Composable
fun ContentSettingsPanel(initialAnchor: String? = null) {
    val dailyRequester = remember { BringIntoViewRequester() }
    val weatherRequester = remember { BringIntoViewRequester() }

    LaunchedEffect(initialAnchor) {
        val target = when (initialAnchor) {
            "daily" -> dailyRequester
            "weather" -> weatherRequester
            else -> null
        }
        if (target != null) {
            delay(120)
            runCatching { target.bringIntoView() }
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        DailySettingsCard(modifier = Modifier.bringIntoViewRequester(dailyRequester))
        PanelLayoutCard()
        WeatherSettingsCard(modifier = Modifier.bringIntoViewRequester(weatherRequester))
    }
}

@Composable
private fun DailySettingsCard(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val prefs = remember(context) { settingsPrefs(context) }
    val saved = remember {
        parseJsonObject(prefs.getString("ihomy-daily", null)) ?: JsonObject(emptyMap())
    }
    var imageOn by remember { mutableStateOf(saved.boolOrNullStrict("imageOn") ?: true) }
    var knowledgeOn by remember { mutableStateOf(saved.boolOrNullStrict("knowledgeOn") ?: true) }
    var types by remember {
        mutableStateOf(
            when (val rawTypes = saved["types"]) {
                is JsonArray -> rawTypes.mapNotNull { it.primitiveString() }
                else -> listOf("history", "life")
            },
        )
    }

    SettingsCard(title = "每日内容", modifier = modifier) {
        EpField("显示每日一图") {
            IhomySwitch(checked = imageOn, onCheckedChange = { imageOn = it })
        }
        EpField("显示每日知识") {
            IhomySwitch(checked = knowledgeOn, onCheckedChange = { knowledgeOn = it })
        }
        EpField("知识类型与方向") {
            Column(Modifier.fillMaxWidth()) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    KNOWLEDGE_TYPE_LIST.forEach { (key, label) ->
                        CheckRow(
                            label = label,
                            checked = key in types,
                            onCheckedChange = { checked ->
                                types = if (checked) {
                                    if (key in types) types else types + key
                                } else {
                                    types.filter { it != key }
                                }
                            },
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                HintText("每日知识只从这些分类出题")
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            EpButton(
                text = "保存设置",
                onClick = {
                    val next = buildJsonObject {
                        saved.forEach { (key, value) ->
                            if (key != "imageOn" && key != "knowledgeOn" && key != "types") put(key, value)
                        }
                        put("imageOn", imageOn)
                        put("knowledgeOn", knowledgeOn)
                        put("types", JsonArray(types.map { JsonPrimitive(it) }))
                    }
                    prefs.edit().putString("ihomy-daily", next.toString()).apply()
                    context.toast("每日内容设置已保存")
                },
                kind = EpButtonKind.Primary,
            )
        }
    }
}

@Composable
private fun PanelLayoutCard(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var confirming by remember { mutableStateOf(false) }

    SettingsCard(title = "画面布局", modifier = modifier) {
        LeadText("首页与各类浮窗面板的位置、大小都存在这台设备上,摆乱了可以一键恢复默认。")
        Spacer(Modifier.height(12.dp))
        WarningPlainButton(text = "恢复默认画面布局", onClick = { confirming = true })
    }

    if (confirming) {
        EpConfirmDialog(
            title = "恢复默认画面布局",
            message = "确定恢复首页与浮窗的默认位置和大小?当前自定义布局将被清除。",
            onDismiss = { confirming = false },
            onConfirm = {
                confirming = false
                val prefs = settingsPrefs(context)
                val editor = prefs.edit()
                prefs.all.keys.filter { it.startsWith("ihomy:panel:") }.forEach { editor.remove(it) }
                PANEL_RESET_KEYS.forEach { editor.remove(it) }
                editor.apply()
                context.toast("画面布局已重置,即将刷新...")
                scope.launch {
                    delay(800)
                    runCatching { context.findActivity()?.recreate() }
                }
            },
        )
    }
}

@Composable
private fun WeatherSettingsCard(modifier: Modifier = Modifier) {
    val env = LocalEnvironment.current
    val sessionState by env.session.state.collectAsState()
    val loggedIn = sessionState is SessionState.Authenticated
    val canManageWeather = env.session.currentUserSnapshot()?.permissions?.contains("family:manage") == true
    if (!canManageWeather) return
    WeatherSettingsContent(
        env = env,
        loggedIn = loggedIn,
        modifier = modifier,
    )
}

@Composable
private fun WeatherSettingsContent(
    env: AppEnvironment,
    loggedIn: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()

    var weatherLocationId by remember { mutableStateOf("") }
    var weatherCity by remember { mutableStateOf("") }
    var weatherLat by remember { mutableStateOf("") }
    var weatherLng by remember { mutableStateOf("") }
    var savingWeather by remember { mutableStateOf(false) }
    var locationOptions by remember { mutableStateOf<List<WeatherLocation>>(emptyList()) }
    var locLoading by remember { mutableStateOf(false) }
    var searchSeq by remember { mutableStateOf(0) }
    var searchJob by remember { mutableStateOf<Job?>(null) }
    var alertPushEnabled by remember { mutableStateOf(true) }

    var weatherCreds by remember { mutableStateOf<List<WeatherCredentialView>>(emptyList()) }
    var weatherCredLoading by remember { mutableStateOf(false) }
    var weatherCredDialog by remember { mutableStateOf(false) }
    var weatherCredForm by remember { mutableStateOf(WeatherCredentialForm()) }
    var weatherCredSaving by remember { mutableStateOf(false) }
    var enableTarget by remember { mutableStateOf<WeatherCredentialView?>(null) }
    var deleteTarget by remember { mutableStateOf<WeatherCredentialView?>(null) }

    val persistRegion: (String?, Double?, Double?) -> Unit = { city, lat, lng ->
        scope.launch {
            savingWeather = true
            try {
                val cityValue = city?.takeIf { it.isNotEmpty() }
                val latValue = lat?.takeIf { it.isFinite() }
                val lngValue = lng?.takeIf { it.isFinite() }
                val body = buildJsonObject {
                    if (cityValue == null) put("weatherCity", JsonNull) else put("weatherCity", cityValue)
                    if (latValue == null) put("weatherLat", JsonNull) else put("weatherLat", latValue)
                    if (lngValue == null) put("weatherLng", JsonNull) else put("weatherLng", lngValue)
                }
                env.api.put<Unit, JsonObject>("/family", body)
                weatherCity = cityValue.orEmpty()
                weatherLat = latValue?.toString().orEmpty()
                weatherLng = lngValue?.toString().orEmpty()
                context.toast("天气地区已更新")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                context.toast(e.displayMessage("保存失败"))
            } finally {
                savingWeather = false
            }
        }
    }

    val clearLocation: () -> Unit = {
        weatherLocationId = ""
        persistRegion(null, null, null)
    }

    val searchLocations: (String) -> Unit = { query ->
        searchJob?.cancel()
        val seq = ++searchSeq
        if (query.isEmpty()) {
            locationOptions = emptyList()
            locLoading = false
        } else {
            searchJob = scope.launch {
                locLoading = true
                try {
                    val result = try {
                        env.api.get<List<WeatherLocation>>(
                            "/public/weather/locations",
                            mapOf("keyword" to query),
                        )
                    } catch (e: ApiError.EmptyData) {
                        emptyList()
                    }
                    if (seq == searchSeq) locationOptions = result
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // 搜索失败保持静默,与 Web 一致(保留上次候选)
                } finally {
                    if (seq == searchSeq) locLoading = false
                }
            }
        }
    }

    val onSelectLocation: (String) -> Unit = { id ->
        if (id.isEmpty()) {
            clearLocation()
        } else {
            val loc = locationOptions.firstOrNull { it.id == id }
            if (loc != null) {
                weatherLocationId = id
                persistRegion(loc.name.orEmpty(), loc.lat, loc.lng)
            }
        }
    }

    val onAlertPushChange: (Boolean) -> Unit = { enabled ->
        alertPushEnabled = enabled
        scope.launch {
            try {
                env.api.authorized<Unit> { token ->
                    env.http.putJson(
                        path = "/family/weather-alert-push",
                        bodyJson = "{}",
                        query = mapOf("enabled" to enabled.toString()),
                        token = token,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                alertPushEnabled = !enabled
                context.toast(e.displayMessage("保存失败"))
            }
        }
    }

    val loadWeatherCreds: suspend () -> Unit = {
        if (env.session.isLoggedIn) {
            weatherCredLoading = true
            try {
                weatherCreds = try {
                    env.api.get<List<WeatherCredentialView>>("/weather/credentials")
                } catch (e: ApiError.EmptyData) {
                    emptyList()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                context.toast(e.displayMessage("加载失败"))
            } finally {
                weatherCredLoading = false
            }
        }
    }

    val openWeatherCred: (WeatherCredentialView?) -> Unit = { row ->
        weatherCredForm = if (row == null) {
            WeatherCredentialForm()
        } else {
            WeatherCredentialForm(
                id = row.id,
                name = row.name.orEmpty(),
                env = row.env.orEmpty(),
                provider = row.provider?.takeIf { it.isNotEmpty() } ?: "QWEATHER",
                apiHost = row.apiHost.orEmpty(),
                projectId = row.projectId.orEmpty(),
                keyId = row.keyId.orEmpty(),
                privateKey = "",
                publicKey = "",
                apiKey = "",
                remark = row.remark.orEmpty(),
                privateKeySet = row.privateKeySet,
                publicKeySet = row.publicKeySet,
                apiKeySet = row.apiKeySet,
            )
        }
        weatherCredDialog = true
    }

    val saveWeatherCred: () -> Unit = {
        if (!weatherCredSaving) {
            val form = weatherCredForm
            val isQ = form.provider == "QWEATHER"
            when {
                form.name.isEmpty() || form.env.isEmpty() -> context.toast("请填写凭证名称/环境,和风天气还需 API Host/项目 ID/凭证 ID")
                isQ && (form.apiHost.isEmpty() || form.projectId.isEmpty() || form.keyId.isEmpty()) ->
                    context.toast("请填写凭证名称/环境,和风天气还需 API Host/项目 ID/凭证 ID")
                !isQ && form.apiKey.isEmpty() && !form.apiKeySet -> context.toast("该天气源需要填写 API Key")
                else -> {
                    scope.launch {
                        weatherCredSaving = true
                        try {
                            val payload = buildJsonObject {
                                put("name", form.name)
                                put("env", form.env)
                                put("provider", form.provider)
                                put("remark", form.remark)
                                if (isQ) {
                                    put("apiHost", form.apiHost)
                                    put("projectId", form.projectId)
                                    put("keyId", form.keyId)
                                    if (form.privateKey.isNotEmpty()) put("privateKey", form.privateKey)
                                    if (form.publicKey.isNotEmpty()) put("publicKey", form.publicKey)
                                } else if (form.apiKey.isNotEmpty()) {
                                    put("apiKey", form.apiKey)
                                }
                            }
                            if (form.id != null) {
                                env.api.put<Unit, JsonObject>("/weather/credentials/${form.id}", payload)
                            } else {
                                env.api.post<Unit, JsonObject>("/weather/credentials", payload)
                            }
                            context.toast("已保存")
                            weatherCredDialog = false
                            loadWeatherCreds()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            context.toast(e.displayMessage("保存失败"))
                        } finally {
                            weatherCredSaving = false
                        }
                    }
                }
            }
        }
    }

    LaunchedEffect(loggedIn) {
        if (!loggedIn) return@LaunchedEffect
        try {
            val family = env.api.get<JsonElement>("/family")
            if (family is JsonObject) {
                weatherCity = family.string("weatherCity").orEmpty()
                weatherLat = family.string("weatherLat").orEmpty()
                weatherLng = family.string("weatherLng").orEmpty()
                weatherLocationId = ""
                try {
                    val alert = env.api.get<JsonElement>("/family/weather-alert-push")
                    if (alert is JsonObject) {
                        alertPushEnabled = alert.boolOrNull("enabled") != false
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // 家庭配置读取失败时保持默认地区,与 Web 一致
        }
        loadWeatherCreds()
    }

    Column(modifier = modifier.fillMaxWidth()) {
        SettingsCard(title = "天气地区与预警") {
            EpField("天气地区") {
                Column(Modifier.fillMaxWidth()) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        WeatherLocationSelect(
                            selectedId = weatherLocationId,
                            selectedLabel = if (weatherLocationId.isBlank()) {
                                ""
                            } else {
                                locationOptions.firstOrNull { it.id == weatherLocationId }?.let {
                                    "${it.name.orEmpty()} · ${it.adm1.orEmpty()}"
                                } ?: weatherCity
                            },
                            options = locationOptions,
                            loading = locLoading,
                            onSearch = searchLocations,
                            onSelect = onSelectLocation,
                            onClear = clearLocation,
                            modifier = Modifier.width(240.dp),
                        )
                        if (weatherCity.isNotEmpty()) {
                            EpButton(
                                text = "使用 IP 定位",
                                onClick = clearLocation,
                                loading = savingWeather,
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    val regionHint = buildAnnotatedString {
                        append("当前地区: ")
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = palette.text)) {
                            append(weatherCity.ifEmpty { "IP 自动定位" })
                        }
                        append(" · 选择城市后自动保存并生效")
                    }
                    Text(
                        text = regionHint,
                        color = if (palette.isDark) Color(0xFF9A9088) else Color(0xFF776E62),
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            EpField("气象预警推送") {
                Column(Modifier.fillMaxWidth()) {
                    WebSwitchRow(
                        label = "推送到通知铃铛",
                        checked = alertPushEnabled,
                        onCheckedChange = onAlertPushChange,
                    )
                    Spacer(Modifier.height(4.dp))
                    HintText("当地发布气象预警时通知全家人（可能延迟半小时左右）")
                }
            }
        }

        SettingsCard(title = "天气 API 配置") {
            Column(Modifier.fillMaxWidth()) {
                HintText("可添加多条，只有默认那条生效；密钥保存后不再显示。")
                Spacer(Modifier.height(12.dp))
                EpButton(
                    text = "新增凭证",
                    onClick = { openWeatherCred(null) },
                    kind = EpButtonKind.Primary,
                    plain = true,
                )
                Spacer(Modifier.height(12.dp))
                if (weatherCredLoading) {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("加载中…", color = palette.text3, fontSize = 13.sp)
                    }
                }
                if (weatherCreds.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        weatherCreds.forEach { row ->
                            WeatherCredentialRow(
                                row = row,
                                onEnable = { enableTarget = row },
                                onEdit = { openWeatherCred(row) },
                                onDelete = { deleteTarget = row },
                            )
                        }
                    }
                }
                if (weatherCreds.isEmpty() && !weatherCredLoading) {
                    SettingsEmpty("暂无凭证,点击「新增凭证」添加")
                }
            }
        }
    }

    if (weatherCredDialog) {
        EpDialog(
            title = if (weatherCredForm.id != null) "编辑" else "新增凭证",
            onDismiss = { weatherCredDialog = false },
            width = 560.dp,
            footer = {
                EpButton(
                    text = "取消",
                    onClick = { weatherCredDialog = false },
                    dialog = true,
                )
                EpButton(
                    text = "确定",
                    onClick = saveWeatherCred,
                    kind = EpButtonKind.Primary,
                    dialog = true,
                    enabled = !weatherCredSaving,
                    loading = weatherCredSaving,
                )
            },
        ) {
            WeatherCredentialDialogBody(
                form = weatherCredForm,
                onFormChange = { weatherCredForm = it },
            )
        }
    }

    enableTarget?.let { target ->
        EpConfirmDialog(
            title = "设为默认",
            message = "设为默认后,其他凭证将自动变为备用,确定?",
            onDismiss = { enableTarget = null },
            onConfirm = {
                enableTarget = null
                scope.launch {
                    try {
                        env.api.put<Unit>("/weather/credentials/${target.id}/enable")
                        context.toast("已保存")
                        loadWeatherCreds()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        context.toast(e.displayMessage("操作失败"))
                    }
                }
            },
        )
    }

    deleteTarget?.let { target ->
        EpConfirmDialog(
            title = "删除",
            message = "确定删除该凭证?删除后不可恢复。",
            onDismiss = { deleteTarget = null },
            onConfirm = {
                deleteTarget = null
                scope.launch {
                    try {
                        env.api.delete<Unit>("/weather/credentials/${target.id}")
                        context.toast("已删除")
                        loadWeatherCreds()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        context.toast(e.displayMessage("删除失败"))
                    }
                }
            },
        )
    }
}

@Composable
private fun WeatherLocationSelect(
    selectedId: String,
    selectedLabel: String,
    options: List<WeatherLocation>,
    loading: Boolean,
    onSearch: (String) -> Unit,
    onSelect: (String) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    var expanded by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }

    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp)
                .clip(shape)
                .background(if (palette.isDark) palette.card2 else palette.card)
                .border(1.dp, palette.border, shape)
                .epClickable { expanded = true }
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = selectedLabel.ifBlank { "搜索城市名(如:济南)" },
                color = if (selectedLabel.isBlank()) palette.text3 else palette.text,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (selectedId.isNotBlank()) {
                Text(
                    text = "×",
                    color = palette.text2,
                    fontSize = 16.sp,
                    modifier = Modifier
                        .epClickable {
                            expanded = false
                            query = ""
                            onClear()
                        }
                        .padding(horizontal = 2.dp),
                )
            }
            Text("▾", color = palette.text2, fontSize = 12.sp)
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = {
                expanded = false
                query = ""
            },
            containerColor = palette.card,
        ) {
            Column(modifier = Modifier.width(280.dp).padding(horizontal = 4.dp)) {
                EpInput(
                    value = query,
                    onValueChange = { next ->
                        query = next
                        onSearch(next)
                    },
                    placeholder = "搜索城市名(如:济南)",
                    clearable = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(4.dp))
                if (loading) {
                    Text(
                        text = "搜索中…",
                        color = palette.text3,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                    )
                } else if (options.isEmpty()) {
                    Text(
                        text = if (query.isEmpty()) "输入城市名搜索" else "没有找到匹配的城市",
                        color = palette.text3,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                    )
                } else {
                    Column(modifier = Modifier.heightIn(max = 260.dp)) {
                        options.forEach { loc ->
                            val active = loc.id == selectedId
                            Text(
                                text = "${loc.name.orEmpty()} · ${loc.adm1.orEmpty()}",
                                color = if (active) palette.brand else palette.text,
                                fontSize = 13.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .epClickable {
                                        expanded = false
                                        query = ""
                                        onSelect(loc.id.orEmpty())
                                    }
                                    .padding(horizontal = 8.dp, vertical = 9.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WeatherCredentialRow(
    row: WeatherCredentialView,
    onEnable: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.card2)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = row.name.orEmpty(),
            color = palette.text,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (row.status == 1) {
            EpTag(text = "默认", kind = EpTagKind.Success)
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            if (row.status != 1) {
                EpButton(
                    text = "设为默认",
                    onClick = onEnable,
                    kind = EpButtonKind.Primary,
                    small = true,
                    plain = true,
                )
            }
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .epClickable { onEdit() }
                    .semantics { contentDescription = "编辑" },
                contentAlignment = Alignment.Center,
            ) {
                EpGlyphIcon(glyph = EpGlyph.Edit, tint = palette.text2, size = 16.dp)
            }
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .epClickable { onDelete() }
                    .semantics { contentDescription = "删除" },
                contentAlignment = Alignment.Center,
            ) {
                EpGlyphIcon(glyph = EpGlyph.Delete, tint = palette.danger, size = 16.dp)
            }
        }
    }
}

@Composable
private fun WeatherCredentialDialogBody(
    form: WeatherCredentialForm,
    onFormChange: (WeatherCredentialForm) -> Unit,
) {
    EpField("凭证名称") {
        EpInput(
            value = form.name,
            onValueChange = { onFormChange(form.copy(name = it)) },
            placeholder = "如:Windows 测试 / Linux 生产",
        )
    }
    EpField("环境") {
        SettingsSelect(
            value = form.env,
            options = listOf("test" to "test", "prod" to "prod"),
            onSelect = { onFormChange(form.copy(env = it)) },
            placeholder = "请选择",
            modifier = Modifier.fillMaxWidth(),
        )
    }
    EpField("天气源") {
        SettingsSelect(
            value = form.provider,
            options = listOf(
                "QWEATHER" to "和风天气",
                "OPENWEATHER" to "OpenWeather",
                "AMAP" to "高德地图",
            ),
            onSelect = { onFormChange(form.copy(provider = it)) },
            placeholder = "请选择",
            modifier = Modifier.fillMaxWidth(),
        )
    }
    if (form.isQWeather) {
        EpField("API Host") {
            EpInput(
                value = form.apiHost,
                onValueChange = { onFormChange(form.copy(apiHost = it)) },
                placeholder = "如:xxx.qweatherapi.com",
            )
        }
        EpField("项目 ID") {
            EpInput(
                value = form.projectId,
                onValueChange = { onFormChange(form.copy(projectId = it)) },
                placeholder = "和风控制台的项目 ID(JWT sub)",
            )
        }
        EpField("凭证 ID") {
            EpInput(
                value = form.keyId,
                onValueChange = { onFormChange(form.copy(keyId = it)) },
                placeholder = "和风控制台的凭证 ID(JWT kid)",
            )
        }
        EpField("私钥") {
            EpInput(
                value = form.privateKey,
                onValueChange = { onFormChange(form.copy(privateKey = it)) },
                placeholder = if (form.privateKeySet) {
                    "留空保留原私钥"
                } else {
                    "Ed25519 私钥 PEM(-----BEGIN PRIVATE KEY-----)"
                },
                singleLine = false,
                maxLines = 4,
                minHeight = 88.dp,
            )
        }
        EpField("公钥(可选)") {
            EpInput(
                value = form.publicKey,
                onValueChange = { onFormChange(form.copy(publicKey = it)) },
                placeholder = if (form.publicKeySet) {
                    "留空保留原公钥"
                } else {
                    "Ed25519 公钥 PEM,仅作对照"
                },
                singleLine = false,
                maxLines = 3,
                minHeight = 68.dp,
            )
        }
    } else {
        EpField("API Key") {
            EpInput(
                value = form.apiKey,
                onValueChange = { onFormChange(form.copy(apiKey = it)) },
                placeholder = if (form.apiKeySet) {
                    "留空保留原 API Key"
                } else {
                    "该天气源的 API Key"
                },
                password = true,
            )
        }
    }
    EpField("备注") {
        EpInput(
            value = form.remark,
            onValueChange = { onFormChange(form.copy(remark = it)) },
            placeholder = "可选",
        )
    }
}

// ============================================================================
// 外观:主题 + 应用图标 + 暖居背景 + 窗下桌面 + 光影
// ============================================================================

private fun decideSync(local: String?, remote: String?, unsynced: Boolean): String {
    if (local.isNullOrEmpty()) return if (!remote.isNullOrEmpty()) "use-remote" else "none"
    if (local == remote) return "none"
    if (unsynced) return "push-local"
    if (remote.isNullOrEmpty()) return "push-local"
    return "use-remote"
}

@Composable
private fun InlineRadioOption(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .epClickable { onClick() }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(16.dp)
                .border(1.5.dp, if (selected) palette.brand else palette.border, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(palette.brand),
                )
            }
        }
        Text(text = label, color = palette.text, fontSize = 13.sp)
    }
}

@Composable
private fun SmallSectionLabel(text: String, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    Text(
        text = text,
        color = palette.text,
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = modifier
            .fillMaxWidth()
            .drawBehind {
                drawRect(
                    color = palette.leaf,
                    topLeft = Offset(0f, 0f),
                    size = Size(3.dp.toPx(), size.height),
                )
            }
            .padding(start = 13.dp),
    )
}

@Composable
private fun ThemeSwatchCircle(
    themeId: String,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val dawn = ThemePalettes.palette(themeId, ThemePalettes.DAWN)
    val dusk = ThemePalettes.palette(themeId, ThemePalettes.DUSK)
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .epClickable { onClick() }
            .semantics { contentDescription = label },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(modifier = Modifier.size(50.dp), contentAlignment = Alignment.Center) {
            if (active) {
                Box(Modifier.matchParentSize().border(2.dp, palette.brand, CircleShape))
            }
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(dawn.bg),
            ) {
                Canvas(Modifier.matchParentSize()) {
                    val w = size.width
                    val h = size.height
                    when (themeId) {
                        ThemePalettes.GUANGCHEN -> {
                            drawCircle(
                                color = dusk.bg.copy(alpha = 0.38f),
                                radius = w * 0.28f,
                                center = Offset(w * 0.74f, h * 0.22f),
                            )
                            drawLine(
                                color = dusk.bg.copy(alpha = 0.24f),
                                start = Offset(w * 0.80f, h * 0.16f),
                                end = Offset(w * 0.20f, h * 0.86f),
                                strokeWidth = w * 0.12f,
                                cap = StrokeCap.Round,
                            )
                            drawCircle(
                                color = palette.brand.copy(alpha = 0.55f),
                                radius = w * 0.028f,
                                center = Offset(w * 0.34f, h * 0.42f),
                            )
                            drawCircle(
                                color = palette.brand.copy(alpha = 0.38f),
                                radius = w * 0.022f,
                                center = Offset(w * 0.58f, h * 0.64f),
                            )
                        }
                        ThemePalettes.LIQUID -> {
                            drawCircle(
                                color = dusk.bg.copy(alpha = 0.30f),
                                radius = w * 0.36f,
                                center = Offset(w * 0.20f, h * 0.80f),
                            )
                            drawRoundRect(
                                color = Color.White.copy(alpha = 0.38f),
                                topLeft = Offset(w * 0.27f, h * 0.25f),
                                size = Size(w * 0.47f, h * 0.47f),
                                cornerRadius = CornerRadius(w * 0.13f),
                            )
                            drawLine(
                                color = Color.White.copy(alpha = 0.60f),
                                start = Offset(w * 0.36f, h * 0.36f),
                                end = Offset(w * 0.62f, h * 0.62f),
                                strokeWidth = w * 0.05f,
                            )
                        }
                        else -> {
                            drawCircle(
                                color = dusk.bg.copy(alpha = 0.30f),
                                radius = w * 0.44f,
                                center = Offset(w * 0.26f, h * 0.74f),
                            )
                            drawRoundRect(
                                color = Color(0xCCFFF2D8),
                                topLeft = Offset(w * 0.32f, h * 0.22f),
                                size = Size(w * 0.36f, h * 0.44f),
                                cornerRadius = CornerRadius(w * 0.04f),
                            )
                            drawLine(
                                color = dawn.brand.copy(alpha = 0.65f),
                                start = Offset(w * 0.5f, h * 0.24f),
                                end = Offset(w * 0.5f, h * 0.64f),
                                strokeWidth = w * 0.035f,
                            )
                            drawLine(
                                color = dawn.brand.copy(alpha = 0.65f),
                                start = Offset(w * 0.34f, h * 0.45f),
                                end = Offset(w * 0.66f, h * 0.45f),
                                strokeWidth = w * 0.035f,
                            )
                            drawCircle(
                                color = dusk.brand.copy(alpha = 0.60f),
                                radius = w * 0.035f,
                                center = Offset(w * 0.27f, h * 0.32f),
                            )
                        }
                    }
                }
            }
            if (active) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(palette.brand),
                    contentAlignment = Alignment.Center,
                ) {
                    EpGlyphIcon(
                        glyph = EpGlyph.Check,
                        tint = palette.card,
                        size = 10.dp,
                    )
                }
            }
        }
        Text(
            text = label,
            color = if (active) palette.brand else palette.text,
            fontSize = 13.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
        )
    }
}

private val APP_ICON_OPTIONS: List<Pair<String, String>> = listOf(
    "window-dark" to "深色窗户",
    "window-light" to "浅色窗户",
    "leaf-dark" to "深色叶片",
    "leaf-light" to "浅色叶片",
)

@Composable
private fun AppIconTile(
    id: String,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier = Modifier
            .clip(shape)
            .border(1.dp, if (active) palette.brand else Color.Transparent, shape)
            .epClickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Canvas(
            Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(9.dp)),
        ) {
            val w = size.width
            val h = size.height
            val dark = id.endsWith("-dark")
            val isLeaf = id.startsWith("leaf")
            if (isLeaf) {
                drawRect(color = if (dark) Color(0xFF2F3A26) else Color(0xFFE8EDD9))
                val leafColor = if (dark) Color(0xFFB7C98B) else Color(0xFF6D7F40)
                val stemColor = if (dark) Color(0xFF8FA080) else Color(0xFF50622F)
                val path = Path().apply {
                    moveTo(w * 0.20f, h * 0.80f)
                    quadraticBezierTo(w * 0.24f, h * 0.20f, w * 0.82f, h * 0.18f)
                    quadraticBezierTo(w * 0.80f, h * 0.76f, w * 0.20f, h * 0.80f)
                    close()
                }
                drawPath(path, leafColor)
                drawLine(
                    color = stemColor,
                    start = Offset(w * 0.27f, h * 0.76f),
                    end = Offset(w * 0.66f, h * 0.36f),
                    strokeWidth = w * 0.05f,
                    cap = StrokeCap.Round,
                )
            } else {
                drawRect(color = if (dark) Color(0xFF2E2217) else Color(0xFFEFE3CF))
                val frame = if (dark) Color(0xFFF1E7D6) else Color(0xFF6D5A44)
                drawRoundRect(
                    color = frame,
                    topLeft = Offset(w * 0.21f, h * 0.14f),
                    size = Size(w * 0.58f, h * 0.70f),
                    cornerRadius = CornerRadius(w * 0.04f),
                    style = Stroke(width = w * 0.07f),
                )
                drawLine(
                    color = frame,
                    start = Offset(w * 0.5f, h * 0.16f),
                    end = Offset(w * 0.5f, h * 0.82f),
                    strokeWidth = w * 0.055f,
                )
                drawLine(
                    color = frame,
                    start = Offset(w * 0.23f, h * 0.49f),
                    end = Offset(w * 0.77f, h * 0.49f),
                    strokeWidth = w * 0.055f,
                )
            }
        }
        Text(
            text = label,
            color = if (active) palette.brand else palette.text,
            fontSize = 13.sp,
            maxLines = 1,
        )
    }
}

@Composable
private fun ThemeSettingsCard(env: AppEnvironment, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val theme by env.themeStore.theme.collectAsState()
    val autoMode by env.themeStore.autoMode.collectAsState()
    val mode by env.themeStore.mode.collectAsState()
    val prefs = remember(context) { settingsPrefs(context) }
    val activeIcon = remember {
        prefs.getString("ihomy:app-icon", null)
            ?.takeIf { id -> APP_ICON_OPTIONS.any { it.first == id } }
            ?: "window-dark"
    }

    SettingsCard(title = "主题", modifier = modifier) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(22.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ThemePalettes.themes.forEach { option ->
                    ThemeSwatchCircle(
                        themeId = option.id,
                        label = option.label,
                        active = theme == option.id,
                        onClick = { env.themeStore.setTheme(option.id) },
                    )
                }
            }
            WebSwitchRow(
                label = "日出日落自动切换晨幕色彩",
                checked = autoMode,
                onCheckedChange = { env.themeStore.setAutoMode(it) },
            )
            if (!autoMode) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    InlineRadioOption(
                        label = "晨",
                        selected = mode == ThemePalettes.DAWN,
                        onClick = { env.themeStore.setMode(ThemePalettes.DAWN) },
                    )
                    InlineRadioOption(
                        label = "暮",
                        selected = mode == ThemePalettes.DUSK,
                        onClick = { env.themeStore.setMode(ThemePalettes.DUSK) },
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        EpField("应用图标") {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                APP_ICON_OPTIONS.forEach { (id, label) ->
                    AppIconTile(
                        id = id,
                        label = label,
                        active = activeIcon == id,
                        onClick = {
                            if (id != activeIcon) {
                                context.toast("请安装新版应用后再切换桌面图标。")
                            }
                        },
                    )
                }
            }
        }
    }
}

// ---------- 暖居背景(带 userPref 账号同步) ----------

private const val WARM_BG_LOCAL_KEY = "ihomy:warm-bg:v1"
private const val WARM_BG_PREF_KEY = "home.warm.bg.v1"
private const val WARM_BG_UNSYNCED_KEY = "ihomy:pref:unsynced:ihomy:warm-bg:v1"
private const val WARM_BG_DEBOUNCE_MS = 400L

private data class WarmBgPrefs(
    val mode: String = "mine",
    val pick: String = "preset",
    val preset: String = "linen",
    val url: String = "",
    val opacity: Int = 60,
)

private fun warmBgToJson(prefs: WarmBgPrefs): JsonObject = buildJsonObject {
    put("mode", prefs.mode)
    put("pick", prefs.pick)
    put("preset", prefs.preset)
    put("url", prefs.url)
    put("opacity", prefs.opacity)
}

private fun parseWarmBg(raw: String?): WarmBgPrefs {
    val obj = parseJsonObject(raw) ?: return WarmBgPrefs()
    return parseWarmBg(obj)
}

private fun parseWarmBg(obj: JsonObject): WarmBgPrefs {
    val modeRaw = obj.string("mode")
    val mode = if (modeRaw == "mine" || modeRaw == "weather") modeRaw else "mine"
    val pick = if (obj.string("pick") == "upload") "upload" else "preset"
    val presetRaw = obj.string("preset")
    val preset = if (presetRaw != null && presetRaw in BG_PRESET_IDS) presetRaw else "linen"
    val urlRaw = obj.string("url")
    val url = if (isAllowedImageUrl(urlRaw)) urlRaw.orEmpty() else ""
    val opacityRaw = obj.doubleOrNull("opacity")
    val opacity = if (opacityRaw != null && opacityRaw.isFinite()) {
        opacityRaw.roundToInt().coerceIn(20, 100)
    } else {
        60
    }
    return WarmBgPrefs(mode = mode, pick = pick, preset = preset, url = url, opacity = opacity)
}

// ---------- 窗下桌面 ----------

private data class DeskDestination(val path: String, val label: String)

private data class WindowDeskPrefs(
    val enabled: Boolean = true,
    val destinations: Map<String, String> = emptyMap(),
)

private val DESK_DESTINATIONS: List<DeskDestination> = listOf(
    DeskDestination("/weather", "天气"),
    DeskDestination("/library", "书架"),
    DeskDestination("/diary", "日记本"),
    DeskDestination("/music", "背景音乐"),
    DeskDestination("/kitchen", "厨房"),
    DeskDestination("/kitchen/ingredients", "素材"),
    DeskDestination("/plan", "日程提醒"),
)

private val DESK_DEFAULT_PATHS: Map<String, String> = linkedMapOf(
    "cup" to "/weather",
    "fruit" to "/kitchen/ingredients",
    "journal" to "/diary",
    "leaf" to "/plan",
    "bookmark" to "/library",
    "record" to "/music",
    "recipe" to "/kitchen",
)

private val DESK_OBJECT_OPTIONS: List<Pair<String, String>> = listOf(
    "cup" to "咖啡杯与茶杯",
    "fruit" to "时令水果",
    "journal" to "布面日记本",
    "leaf" to "季节枝叶",
    "bookmark" to "压花书签",
    "record" to "黑胶唱片",
    "recipe" to "木夹食谱卡",
)

private val CHILD_ALLOWED_PATHS: List<String> = listOf(
    "/",
    "/home",
    "/blog",
    "/diary",
    "/album",
    "/library",
    "/cinema",
    "/music",
    "/games",
    "/weather",
    "/help",
    "/points",
    "/achievements",
    "/login",
    "/reset-password",
    "/app",
)

private fun isChildAllowedPath(path: String): Boolean {
    val cleaned = path.substringBefore('?').substringBefore('#').ifEmpty { "/" }
    return CHILD_ALLOWED_PATHS.any { base -> cleaned == base || cleaned.startsWith("$base/") }
}

private fun deskPathAllowed(path: String, modules: List<HomeModule>, child: Boolean): Boolean {
    if (child && !isChildAllowedPath(path)) return false
    val code = path.split('/', '?').getOrNull(1).orEmpty()
    if (code == "weather" || code == "notification") return true
    return modules.any { it.code == code && it.enabled != 0 }
}

private fun loadWindowDeskPrefs(prefs: SharedPreferences): WindowDeskPrefs {
    val obj = parseJsonObject(prefs.getString("ihomy:window-desk:v1", null)) ?: return WindowDeskPrefs()
    val enabled = obj.boolOrNullStrict("enabled") != false
    val dest = linkedMapOf<String, String>()
    (obj["destinations"] as? JsonObject)?.forEach { (key, value) ->
        value.primitiveString()?.let { dest[key] = it }
    }
    return WindowDeskPrefs(enabled = enabled, destinations = dest)
}

private fun windowDeskToJson(prefs: WindowDeskPrefs): JsonObject = buildJsonObject {
    put("enabled", prefs.enabled)
    put("destinations", buildJsonObject {
        prefs.destinations.forEach { (key, value) -> put(key, value) }
    })
}

private data class DeskSlot(
    val side: Int,
    val u: Float,
    val v: Float,
    val angle: Int,
)

// 对应 web utils/deskSpace.js sampleDeskPlan:一次抽样决定这一批摆几件、落在哪条桌沿和角度。
private fun sampleDeskSlots(random: Random = Random.Default, minimumCount: Int = 0): List<DeskSlot> {
    val roll = random.nextFloat()
    val count = when {
        roll < 0.15f -> 0
        roll < 0.5f -> 1
        roll < 0.87f -> 2
        else -> 3
    }
    val firstSide = random.nextInt(2)
    return List(max(minimumCount, count)) { index ->
        DeskSlot(
            side = (firstSide + index) % 2,
            u = 0.22f + random.nextFloat() * 0.56f,
            v = 0.12f + random.nextFloat() * 0.76f,
            angle = (random.nextFloat() * 60f - 30f).roundToInt(),
        )
    }
}

@Composable
private fun DeskPlanPreview(plan: List<DeskSlot>, arrangement: Int, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(116.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(palette.card)
            .border(1.dp, palette.border, RoundedCornerShape(12.dp)),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            drawLine(
                color = palette.border,
                start = Offset(14.dp.toPx(), h * 0.5f),
                end = Offset(w - 14.dp.toPx(), h * 0.5f),
                strokeWidth = 1.dp.toPx(),
            )
            plan.forEach { slot ->
                val cx = w * (0.14f + slot.u * 0.72f)
                val cy = h * (0.18f + slot.v * 0.64f)
                val r = 17.dp.toPx()
                drawCircle(color = palette.brand.copy(alpha = 0.14f), radius = r, center = Offset(cx, cy))
                drawCircle(
                    color = palette.brand.copy(alpha = 0.55f),
                    radius = r,
                    center = Offset(cx, cy),
                    style = Stroke(width = 1.dp.toPx()),
                )
            }
        }
        plan.forEachIndexed { index, slot ->
            val option = DESK_OBJECT_OPTIONS[(index + arrangement) % DESK_OBJECT_OPTIONS.size]
            val x = maxWidth * (0.14f + slot.u * 0.72f) - 34.dp
            val y = maxHeight * (0.18f + slot.v * 0.64f) - 12.dp
            Box(
                modifier = Modifier
                    .offset(x = x, y = y)
                    .widthIn(max = 74.dp),
            ) {
                Text(
                    text = option.second,
                    color = palette.text,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (plan.isEmpty()) {
            Text(
                text = "这一批没有桌面小物",
                color = palette.text3,
                fontSize = 12.sp,
                modifier = Modifier.align(Alignment.Center),
            )
        }
    }
}


@Composable
private fun WindowDeskSection(modeRevision: Int) {
    val context = LocalContext.current
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val sp = remember(context) { settingsPrefs(context) }
    val sessionState by env.session.state.collectAsState()
    val userId = env.session.currentUserSnapshot()?.id?.takeIf {
        sessionState is SessionState.Authenticated || sessionState is SessionState.MustChangePassword
    }
    val childMode = remember(modeRevision, userId) {
        readDisplayRecord(sp, userId).mode == "child"
    }
    var desk by remember { mutableStateOf(loadWindowDeskPrefs(sp)) }
    var modules by remember { mutableStateOf<List<HomeModule>>(emptyList()) }
    var kind by remember { mutableStateOf("cup") }
    var deskPlan by remember { mutableStateOf(sampleDeskSlots()) }
    var deskArrangement by remember { mutableStateOf(0) }

    LaunchedEffect(Unit) {
        try {
            modules = env.api.get<HomeDashboard>("/home/dashboard").modules
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // 模块列表拿不到时只保留天气等始终允许的入口
        }
    }

    val available = DESK_DESTINATIONS.filter { deskPathAllowed(it.path, modules, childMode) }
    val availablePaths = available.map { it.path }
    val defaultPath = DESK_DEFAULT_PATHS[kind] ?: ""
    val target = listOf(desk.destinations[kind], defaultPath)
        .firstOrNull { it != null && it.isNotEmpty() && it in availablePaths }
        .orEmpty()

    val saveDesk: (WindowDeskPrefs) -> Unit = { next ->
        desk = next
        sp.edit().putString("ihomy:window-desk:v1", windowDeskToJson(next).toString()).apply()
    }

    Column(Modifier.fillMaxWidth()) {
        SmallSectionLabel("窗下桌面")
        Spacer(Modifier.height(10.dp))
        WebSwitchRow(
            label = "踩一踩",
            checked = desk.enabled,
            onCheckedChange = { saveDesk(desk.copy(enabled = it)) },
        )
        if (desk.enabled) {
            Spacer(Modifier.height(4.dp))
            HintText("侧栏物品，点击打开对应功能")
            Spacer(Modifier.height(12.dp))
            EpField("点击物品时打开") {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SettingsSelect(
                        value = kind,
                        options = DESK_OBJECT_OPTIONS,
                        onSelect = { kind = it },
                        modifier = Modifier
                            .width(150.dp)
                            .semantics { contentDescription = "选择桌面物品" },
                    )
                    Text(
                        text = "→",
                        color = palette.text2,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(top = 9.dp),
                    )
                    SettingsSelect(
                        value = target,
                        options = available.map { it.path to it.label },
                        onSelect = { path ->
                            val nextDest = if (path == defaultPath) {
                                desk.destinations - kind
                            } else {
                                desk.destinations + (kind to path)
                            }
                            saveDesk(desk.copy(destinations = nextDest))
                        },
                        placeholder = "选择打开的页面",
                        modifier = Modifier
                            .width(160.dp)
                            .semantics { contentDescription = "选择打开的页面" },
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            DeskPlanPreview(
                plan = deskPlan,
                arrangement = deskArrangement,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            EpButton(
                text = "换一批",
                onClick = {
                    deskPlan = sampleDeskSlots(minimumCount = if (deskPlan.isEmpty()) 1 else 0)
                    deskArrangement += 1
                },
            )
        }
    }
}

@Composable
private fun WarmBackgroundCard(
    env: AppEnvironment,
    modeRevision: Int,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val device = LocalDeviceLayout.current
    val scope = rememberCoroutineScope()
    val sp = remember(context) { settingsPrefs(context) }
    val theme by env.themeStore.theme.collectAsState()
    val sessionState by env.session.state.collectAsState()
    val loggedIn = sessionState is SessionState.Authenticated

    var prefs by remember {
        mutableStateOf(parseWarmBg(sp.getString(WARM_BG_LOCAL_KEY, null)))
    }
    var touched by remember { mutableStateOf(false) }
    var uploaded by remember { mutableStateOf<String?>(null) }
    var debounceJob by remember { mutableStateOf<Job?>(null) }

    val pushPref: suspend (String) -> Unit = { value ->
        if (value.isNotEmpty() && env.session.isLoggedIn) {
            try {
                env.api.put<Unit, JsonObject>(
                    "/user-pref",
                    buildJsonObject {
                        put("key", WARM_BG_PREF_KEY)
                        put("value", value)
                    },
                )
                uploaded = value
                sp.edit().remove(WARM_BG_UNSYNCED_KEY).apply()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                sp.edit().putString(WARM_BG_UNSYNCED_KEY, "1").apply()
            }
        }
    }

    LaunchedEffect(Unit) {
        if (!env.session.isLoggedIn) return@LaunchedEffect
        val map = try {
            env.api.get<JsonObject>("/user-pref")
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        } ?: return@LaunchedEffect
        val remote = remotePrefValue(map[WARM_BG_PREF_KEY])?.takeIf { it.isNotEmpty() }
        val localRaw = sp.getString(WARM_BG_LOCAL_KEY, null)?.takeIf { it.isNotEmpty() }
        val unsynced = !sp.getString(WARM_BG_UNSYNCED_KEY, null).isNullOrEmpty()
        when (decideSync(localRaw, remote, unsynced)) {
            "use-remote" -> {
                if (remote != null) {
                    sp.edit().putString(WARM_BG_LOCAL_KEY, remote).apply()
                    uploaded = remote
                    if (!touched) prefs = parseWarmBg(remote)
                }
            }
            "push-local" -> {
                if (localRaw != null) pushPref(localRaw)
            }
        }
    }

    val updatePrefs: (WarmBgPrefs) -> Unit = { next ->
        touched = true
        val normalized = parseWarmBg(warmBgToJson(next))
        prefs = normalized
        val json = warmBgToJson(normalized).toString()
        val editor = sp.edit().putString(WARM_BG_LOCAL_KEY, json)
        if (json == uploaded) {
            editor.remove(WARM_BG_UNSYNCED_KEY).apply()
            debounceJob?.cancel()
        } else {
            editor.putString(WARM_BG_UNSYNCED_KEY, "1").apply()
            debounceJob?.cancel()
            debounceJob = scope.launch {
                delay(WARM_BG_DEBOUNCE_MS)
                pushPref(json)
            }
        }
    }

    val backgroundAvailable = theme == "warm" && device.isTablet
    val backgroundHint = if (theme == "warm") {
        "背景只对桌面端的暖居外壳生效;手机上不显示这组设置。"
    } else {
        "当前是光尘主题,切到暖居后就能设置背景。"
    }
    val showPreview = prefs.mode == "mine" &&
        !(prefs.pick == "upload" && prefs.url.isNotBlank() && !loggedIn)

    SettingsCard(title = "暖居", modifier = modifier) {
        if (backgroundAvailable) {
            EpField("背景来源") {
                SegmentedOptions(
                    options = listOf("mine" to "我的背景", "weather" to "每日天气图"),
                    value = if (prefs.mode == "weather") "weather" else "mine",
                    onSelect = { mode ->
                        if (mode == "mine") updatePrefs(prefs.copy(mode = "mine"))
                        else updatePrefs(prefs.copy(mode = "weather"))
                    },
                )
            }
            if (prefs.mode == "mine") {
                Column(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
                    if (showPreview) {
                        WarmBgPreview(
                            prefs = prefs,
                            loggedIn = loggedIn,
                            modifier = Modifier.fillMaxWidth().height(96.dp),
                        )
                    }
                    PlainSlider(
                        value = prefs.opacity,
                        range = 20..100,
                        onValueChange = { updatePrefs(prefs.copy(opacity = it)) },
                        modifier = Modifier.fillMaxWidth().padding(top = if (showPreview) 6.dp else 0.dp),
                        description = "背景浓度",
                    )
                }
                BackgroundImagePicker(
                    model = BgImagePrefs(
                        pick = prefs.pick,
                        preset = prefs.preset,
                        url = prefs.url,
                        opacity = prefs.opacity,
                    ),
                    onPatch = { patch ->
                        val nextImage = applyBgPatch(
                            BgImagePrefs(prefs.pick, prefs.preset, prefs.url, prefs.opacity),
                            patch,
                        )
                        updatePrefs(
                            prefs.copy(
                                pick = nextImage.pick,
                                preset = nextImage.preset,
                                url = nextImage.url,
                                opacity = nextImage.opacity,
                            ),
                        )
                    },
                    showOpacity = false,
                    showPhoto = false,
                    customTile = true,
                    presetsLabel = "背景",
                )
                EpButton(
                    text = "恢复默认",
                    onClick = { updatePrefs(WarmBgPrefs()) },
                    kind = EpButtonKind.Text,
                )
                Spacer(Modifier.height(4.dp))
            }
        } else {
            HintText(backgroundHint)
        }
        Spacer(Modifier.height(4.dp))
        DashedDivider()
        Spacer(Modifier.height(16.dp))
        WindowDeskSection(modeRevision = modeRevision)
    }
}

// ---------- 光影 ----------

private data class LightPrefs(
    val masterEnabled: Boolean = true,
    val lampMode: String = "auto",
    val lampTemp: Int = 30,
    val lampBrightness: Int = 50,
    val shadowEnabled: Boolean = true,
    val projectionStandard: String = "corrected",
    val shadowDepth: Int = 130,
    val featherStrength: Int = 50,
    val weatherEffectEnabled: Boolean = true,
    val blobsEnabled: Boolean = true,
    val glassEnabled: Boolean = true,
)

private fun parseLightPrefs(raw: String?): LightPrefs {
    val obj = parseJsonObject(raw) ?: return LightPrefs()
    val base = LightPrefs()
    val lampMode = obj.string("lampMode") ?: base.lampMode
    val featherRaw = obj.doubleOrNull("featherStrength")
    val feather = if (featherRaw != null && featherRaw.isFinite()) {
        featherRaw.coerceIn(0.0, 100.0).roundToInt()
    } else {
        base.featherStrength
    }
    return LightPrefs(
        masterEnabled = obj.boolOrNullStrict("effectsEnabled") ?: base.masterEnabled,
        lampMode = lampMode,
        lampTemp = obj.intOrNullRounded("lampTemp") ?: base.lampTemp,
        lampBrightness = obj.intOrNullRounded("lampBrightness") ?: base.lampBrightness,
        shadowEnabled = obj.boolOrNullStrict("shadowEnabled") ?: base.shadowEnabled,
        projectionStandard = if (obj.string("projectionStandard") == "real") "real" else "corrected",
        shadowDepth = obj.intOrNullRounded("shadowDepth") ?: base.shadowDepth,
        featherStrength = feather,
        weatherEffectEnabled = obj.boolOrNullStrict("weatherEffectEnabled") ?: base.weatherEffectEnabled,
        blobsEnabled = obj.boolOrNullStrict("blobsEnabled") ?: base.blobsEnabled,
        glassEnabled = obj.boolOrNullStrict("glassEnabled") ?: base.glassEnabled,
    )
}

private fun lightPrefsToJson(prefs: LightPrefs): JsonObject = buildJsonObject {
    put("effectsEnabled", prefs.masterEnabled)
    put("lampMode", prefs.lampMode)
    put("lampTemp", prefs.lampTemp)
    put("lampBrightness", prefs.lampBrightness)
    put("shadowEnabled", prefs.shadowEnabled)
    put("projectionStandard", prefs.projectionStandard)
    put("shadowDepth", prefs.shadowDepth)
    put("featherStrength", prefs.featherStrength)
    put("weatherEffectEnabled", prefs.weatherEffectEnabled)
    put("blobsEnabled", prefs.blobsEnabled)
    put("glassEnabled", prefs.glassEnabled)
}

@Composable
private fun LightGroup(
    title: String?,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalPalette.current
    Column(modifier = modifier.fillMaxWidth().padding(top = 20.dp)) {
        SolidDivider()
        if (title != null) {
            Text(
                text = title,
                color = palette.text,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 10.dp),
            )
            Spacer(Modifier.height(8.dp))
        } else {
            Spacer(Modifier.height(12.dp))
        }
        content()
    }
}

@Composable
private fun LightSettingsCard(env: AppEnvironment, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val sp = remember(context) { settingsPrefs(context) }
    val theme by env.themeStore.theme.collectAsState()
    var prefs by remember { mutableStateOf(parseLightPrefs(sp.getString("ihomy:effects", null))) }
    var idleText by remember { mutableStateOf("5") }
    var testOpen by remember { mutableStateOf(false) }
    var labOpen by remember { mutableStateOf(false) }

    val hasEffectPreference = prefs.shadowEnabled || prefs.weatherEffectEnabled ||
        prefs.blobsEnabled || prefs.glassEnabled || prefs.lampMode != "off"
    val effectsEnabled = prefs.masterEnabled && hasEffectPreference

    val update: (LightPrefs) -> Unit = { next ->
        prefs = next
        sp.edit().putString("ihomy:effects", lightPrefsToJson(next).toString()).apply()
    }

    SettingsCard(title = "光影", modifier = modifier) {
        WebSwitchRow(
            label = "开启光影效果",
            checked = effectsEnabled,
            onCheckedChange = { enabled ->
                if (enabled && !hasEffectPreference) {
                    update(
                        prefs.copy(
                            masterEnabled = true,
                            shadowEnabled = true,
                            weatherEffectEnabled = true,
                            blobsEnabled = true,
                            glassEnabled = true,
                            lampMode = "auto",
                        ),
                    )
                } else {
                    update(prefs.copy(masterEnabled = enabled))
                }
            },
        )
        Spacer(Modifier.height(4.dp))
        HintText("关闭后不显示氛围色块、台灯、阴影与天气光影;各项偏好会保留。")

        if (effectsEnabled) {
            if (theme != "warm") {
                LightGroup(title = "背景效果") {
                    WebSwitchRow(
                        label = "背景色块",
                        checked = prefs.blobsEnabled,
                        onCheckedChange = { update(prefs.copy(blobsEnabled = it)) },
                    )
                    Spacer(Modifier.height(4.dp))
                    HintText("关闭后色块不再飘动")
                    Spacer(Modifier.height(8.dp))
                    WebSwitchRow(
                        label = "毛玻璃效果",
                        checked = prefs.glassEnabled,
                        onCheckedChange = { update(prefs.copy(glassEnabled = it)) },
                    )
                    Spacer(Modifier.height(4.dp))
                    HintText("关闭后改用不透明背景，更省性能")
                }
            }

            LightGroup(title = "台灯") {
                Box(Modifier.semantics { contentDescription = "台灯模式" }) {
                    SettingsRadioRow(
                        options = listOf(
                            "auto" to "自动（阴雨雪等昏暗天气、天光偏暗或大片深影时补光）",
                            "on" to "常开",
                            "off" to "关闭",
                        ),
                        value = prefs.lampMode,
                        onSelect = { update(prefs.copy(lampMode = it)) },
                    )
                }
                Spacer(Modifier.height(8.dp))
                EpField("亮度") {
                    SliderNumberRow(
                        value = prefs.lampBrightness,
                        range = 0..100,
                        onValueChange = { update(prefs.copy(lampBrightness = it)) },
                    )
                }
                EpField("色温") {
                    Column(Modifier.fillMaxWidth()) {
                        SliderNumberRow(
                            value = prefs.lampTemp,
                            range = 0..100,
                            onValueChange = { update(prefs.copy(lampTemp = it)) },
                        )
                        Spacer(Modifier.height(4.dp))
                        HintText("0=暖光(橙黄),100=冷光(蓝白)")
                    }
                }
                EpField("闲置关灯（分钟）") {
                    Column(Modifier.fillMaxWidth()) {
                        NumberInputBox(
                            value = idleText,
                            onValueChange = { raw ->
                                val digits = raw.filter { it in '0'..'9' }
                                idleText = if (digits.isEmpty()) {
                                    ""
                                } else {
                                    val number = digits.toIntOrNull()?.coerceIn(1, 120) ?: 5
                                    number.toString()
                                }
                            },
                            min = 1,
                            description = "闲置关灯（分钟）",
                        )
                        Spacer(Modifier.height(6.dp))
                        HintText("仅「自动」台灯模式生效")
                    }
                }
            }

            LightGroup(title = "窗影") {
                WebSwitchRow(
                    label = "阴影效果",
                    checked = prefs.shadowEnabled,
                    onCheckedChange = { update(prefs.copy(shadowEnabled = it)) },
                )
                if (prefs.shadowEnabled) {
                    Spacer(Modifier.height(12.dp))
                    EpField("窗影标准") {
                        SegmentedOptions(
                            options = listOf("corrected" to "修正标准", "real" to "真实标准"),
                            value = prefs.projectionStandard,
                            onSelect = { update(prefs.copy(projectionStandard = it)) },
                        )
                    }
                    EpField("阴影深度") {
                        SliderNumberRow(
                            value = prefs.shadowDepth,
                            range = 0..200,
                            onValueChange = { update(prefs.copy(shadowDepth = it)) },
                        )
                    }
                    EpField("阴影羽化强度") {
                        SliderNumberRow(
                            value = prefs.featherStrength,
                            range = 0..100,
                            onValueChange = { update(prefs.copy(featherStrength = it)) },
                            description = "阴影羽化强度",
                        )
                    }
                }
            }

            LightGroup(title = null) {
                WebSwitchRow(
                    label = "天气效果",
                    checked = prefs.weatherEffectEnabled,
                    onCheckedChange = { update(prefs.copy(weatherEffectEnabled = it)) },
                )
                Spacer(Modifier.height(4.dp))
                HintText("按真实天气显示光柱与雨雪")
            }

            LightGroup(title = "预览与测试") {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    EpButton(
                        text = "光影测试",
                        onClick = { testOpen = true },
                    )
                    EpButton(
                        text = "光影实验台",
                        onClick = { labOpen = true },
                    )
                }
                Spacer(Modifier.height(8.dp))
                HintText("光影测试会回到首页并拉起控制台,时间/天气/台灯/阴影/夜灯都能当场调;光影实验台是 3D 太阳与真实阴影试验场。")
            }
        }
    }

    if (testOpen) {
        LightTestOverlay(
            prefs = prefs,
            onPrefsChange = update,
            onDismiss = { testOpen = false },
        )
    }
    if (labOpen) {
        LightLabOverlay(onDismiss = { labOpen = false })
    }
}


// ---------- 太阳位置(NOAA,对应 web utils/solarPosition.js)与光影测试 / 实验台 ----------

private const val JINAN_LAT = 36.6512
private const val JINAN_LNG = 117.1201

private data class SolarAngle(val altitude: Double, val azimuth: Double, val time: String)
private data class OverlaySky(val level: Float, val color: Color)

private fun normDeg(value: Double): Double {
    var v = value % 360.0
    if (v < 0) v += 360.0
    return v
}

private fun solarJulianDay(y: Int, month: Int, d: Int, hour: Double): Double {
    var yy = y
    var mm = month
    if (mm <= 2) {
        yy -= 1
        mm += 12
    }
    val a = floor(yy / 100.0)
    val b = 2 - a + floor(a / 4.0)
    return floor(365.25 * (yy + 4716)) + floor(30.6001 * (mm + 1)) + d + hour / 24.0 + b - 1524.5
}

private fun solarPosition(lat: Double, lng: Double, dateStr: String, minutesOfDay: Double): SolarAngle {
    val parts = dateStr.split("-").mapNotNull { it.toIntOrNull() }
    val minutes = ((minutesOfDay % 1440.0) + 1440.0) % 1440.0
    val hh = (floor(minutes / 60.0).toInt()) % 24
    val min = floor(minutes % 60.0).toInt()
    val timeText = "%02d:%02d".format(Locale.US, hh, min)
    if (parts.size < 3) return SolarAngle(-30.0, 0.0, timeText)
    val y0 = parts[0]
    val m0 = parts[1].coerceIn(1, 12)
    val d0 = parts[2].coerceIn(1, 31)
    val localCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        clear()
        set(y0, m0 - 1, d0, 0, 0, 0)
    }
    val localMs = localCal.timeInMillis + (minutes * 60_000.0).toLong()
    val ud = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        timeInMillis = localMs - 8L * 3_600_000L
    }
    val hour = ud.get(Calendar.HOUR_OF_DAY) + ud.get(Calendar.MINUTE) / 60.0 + ud.get(Calendar.SECOND) / 3600.0
    val jd = solarJulianDay(
        ud.get(Calendar.YEAR),
        ud.get(Calendar.MONTH) + 1,
        ud.get(Calendar.DAY_OF_MONTH),
        hour,
    )
    val t = (jd - 2451545.0) / 36525.0
    val rad = Math.PI / 180.0
    val l0 = normDeg(280.46646 + t * (36000.76983 + t * 0.0003032))
    val mAnom = 357.52911 + t * (35999.05029 - 0.0001537 * t)
    val ecc = 0.016708634 - t * (0.000042037 + 0.0000001267 * t)
    val mRad = mAnom * rad
    val eqCenter = sin(mRad) * (1.914602 - t * (0.004817 + 0.000014 * t)) +
        sin(2 * mRad) * (0.019993 - 0.000101 * t) +
        sin(3 * mRad) * 0.000289
    val trueLong = l0 + eqCenter
    val omega = 125.04 - 1934.136 * t
    val appLong = trueLong - 0.00569 - 0.00478 * sin(omega * rad)
    val sec = 21.448 - t * (46.815 + t * (0.00059 - t * 0.001813))
    val meanObliq = 23.0 + (26.0 + sec / 60.0) / 60.0
    val obliq = meanObliq + 0.00256 * cos(omega * rad)
    val decl = asin(sin(obliq * rad) * sin(appLong * rad)) / rad
    val yVar = tan((obliq / 2.0) * rad).let { it * it }
    val sin2l0 = sin(2 * l0 * rad)
    val sinm = sin(mRad)
    val cos2l0 = cos(2 * l0 * rad)
    val sin4l0 = sin(4 * l0 * rad)
    val sin2m = sin(2 * mRad)
    val eTime = yVar * sin2l0 - 2 * ecc * sinm + 4 * ecc * yVar * sinm * cos2l0 -
        0.5 * yVar * yVar * sin4l0 - 1.25 * ecc * ecc * sin2m
    val eot = eTime / rad * 4.0
    val solarNoonMin = 720.0 - 4.0 * lng - eot
    val utcMin = ud.get(Calendar.HOUR_OF_DAY) * 60.0 + ud.get(Calendar.MINUTE)
    var ha = (utcMin - solarNoonMin) / 4.0
    while (ha > 180.0) ha -= 360.0
    while (ha < -180.0) ha += 360.0
    val latR = lat * rad
    val decR = decl * rad
    val hR = ha * rad
    val sinAlt = (sin(latR) * sin(decR) + cos(latR) * cos(decR) * cos(hR)).coerceIn(-1.0, 1.0)
    val altRad = asin(sinAlt)
    val altitude = altRad / rad
    val cosAlt = cos(altRad)
    val azimuth = if (abs(cosAlt) < 1e-10) {
        0.0
    } else {
        val east = -cos(decR) * sin(hR)
        val north = cos(latR) * sin(decR) - sin(latR) * cos(decR) * cos(hR)
        normDeg(atan2(east, north) / rad)
    }
    return SolarAngle(altitude, azimuth, timeText)
}

private fun formatMinutesOfDay(totalMinutes: Int): String {
    val m = ((totalMinutes % 1440) + 1440) % 1440
    return "%02d:%02d".format(Locale.US, m / 60, m % 60)
}

private fun parseHmToMinutes(text: String?): Int? {
    val parts = text?.split(":")?.mapNotNull { it.toIntOrNull() } ?: return null
    if (parts.size < 2) return null
    val h = parts[0].coerceIn(0, 23)
    val m = parts[1].coerceIn(0, 59)
    return h * 60 + m
}

private fun isValidDateText(text: String): Boolean {
    val parts = text.split("-").mapNotNull { it.toIntOrNull() }
    if (parts.size != 3 || text.length != 10 || text[4] != '-' || text[7] != '-') return false
    val y = parts[0]
    val m = parts[1]
    val d = parts[2]
    if (m !in 1..12 || d !in 1..31) return false
    val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        clear()
        setLenient(false)
        set(y, m - 1, d)
    }
    return try {
        cal.timeInMillis
        true
    } catch (_: Exception) {
        false
    }
}

private data class SunTimes(val sunrise: String, val sunset: String)

private fun sunTimesForDate(dateStr: String, lat: Double, lng: Double): SunTimes {
    var rise = ""
    var set = ""
    var prev = solarPosition(lat, lng, dateStr, 0.0).altitude
    for (minute in 1..1440) {
        val alt = solarPosition(lat, lng, dateStr, minute.toDouble()).altitude
        if (rise.isEmpty() && prev <= -0.833 && alt > -0.833) {
            rise = formatMinutesOfDay(minute)
        }
        if (set.isEmpty() && prev >= -0.833 && alt < -0.833) {
            set = formatMinutesOfDay(minute)
        }
        prev = alt
    }
    return SunTimes(rise, set)
}

private fun lightTestPhase(altitude: Double, dateStr: String, slot: Int, sunrise: String, sunset: String): String {
    if (altitude <= -12.0) return "夜间"
    if (altitude < 0.0) {
        val next = solarPosition(JINAN_LAT, JINAN_LNG, dateStr, ((slot + 1) % 288) * 5.0).altitude
        return if (next >= altitude) "凌晨" else "黄昏"
    }
    val rise = parseHmToMinutes(sunrise)
    val set = parseHmToMinutes(sunset)
    if (rise == null || set == null || rise == set) return "日间"
    val minute = slot * 5
    val end = if (set < rise) set + 1440 else set
    val clock = if (set < rise && minute <= set) minute + 1440 else minute
    val progress = ((clock - rise).toDouble() / (end - rise).toDouble()).coerceIn(0.0, 1.0)
    return when {
        progress < 0.1 -> "日出"
        progress < 0.25 -> "清晨"
        progress < 0.75 -> "日间"
        progress < 0.9 -> "傍晚"
        else -> "日落"
    }
}

private fun groundShadowPerHeight(altitude: Double): Double {
    return if (altitude > 0.0 && altitude < 90.0) 1.0 / tan(Math.toRadians(altitude)) else 0.0
}

private fun mixColor(a: Color, b: Color, t: Float): Color {
    val k = t.coerceIn(0f, 1f)
    return Color(
        red = a.red + (b.red - a.red) * k,
        green = a.green + (b.green - a.green) * k,
        blue = a.blue + (b.blue - a.blue) * k,
        alpha = a.alpha + (b.alpha - a.alpha) * k,
    )
}

private fun skyForAltitude(alt: Double): OverlaySky {
    val stops = listOf(
        Triple(-12.0, 0.0f, Color(8, 12, 28)),
        Triple(-6.0, 0.10f, Color(56, 76, 125)),
        Triple(0.0, 0.28f, Color(174, 151, 156)),
        Triple(8.0, 0.54f, Color(202, 205, 217)),
        Triple(30.0, 0.82f, Color(214, 230, 248)),
        Triple(80.0, 1.0f, Color(220, 237, 255)),
    )
    if (alt <= stops.first().first) return OverlaySky(stops.first().second, stops.first().third)
    if (alt >= stops.last().first) return OverlaySky(stops.last().second, stops.last().third)
    for (i in 0 until stops.size - 1) {
        val a = stops[i]
        val b = stops[i + 1]
        if (alt >= a.first && alt <= b.first) {
            val t = ((alt - a.first) / (b.first - a.first)).toFloat()
            return OverlaySky(a.second + (b.second - a.second) * t, mixColor(a.third, b.third, t))
        }
    }
    return OverlaySky(1f, Color(220, 237, 255))
}

private fun beamColorForAltitude(alt: Double): Color {
    val stops = listOf(
        0.0 to Color(255, 146, 77),
        6.0 to Color(255, 179, 108),
        15.0 to Color(255, 201, 143),
        30.0 to Color(255, 220, 170),
        60.0 to Color(255, 238, 205),
    )
    if (alt <= stops.first().first) return stops.first().second
    if (alt >= stops.last().first) return stops.last().second
    for (i in 0 until stops.size - 1) {
        val a = stops[i]
        val b = stops[i + 1]
        if (alt >= a.first && alt <= b.first) {
            val t = ((alt - a.first) / (b.first - a.first)).toFloat()
            return mixColor(a.second, b.second, t)
        }
    }
    return stops.last().second
}

private fun lightWeatherLabel(mode: String): String = when (mode) {
    "cloud" -> "多云"
    "overcast" -> "阴天"
    "fog" -> "雾"
    "rain" -> "下雨"
    "snow" -> "下雪"
    "thunder" -> "雷雨"
    else -> "晴天"
}

private val LIGHT_WEATHER_OPTIONS = listOf(
    "clear" to "晴天",
    "cloud" to "多云",
    "overcast" to "阴天",
    "fog" to "雾",
    "rain" to "下雨",
    "snow" to "下雪",
    "thunder" to "雷雨",
)

@Composable
private fun OverlayChipButton(
    text: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(if (active) palette.brand.copy(alpha = 0.18f) else palette.card2.copy(alpha = 0.7f))
            .border(1.dp, if (active) palette.brand else palette.border, shape)
            .epClickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (active) palette.brand else palette.text,
            fontSize = 12.5.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
        )
    }
}

@Composable
private fun OverlaySliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    output: String,
    onChange: (Float) -> Unit,
    steps: Int = 0,
) {
    val palette = LocalPalette.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            color = palette.text,
            fontSize = 12.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(112.dp),
        )
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            steps = steps,
            colors = SliderDefaults.colors(
                thumbColor = palette.brand,
                activeTrackColor = palette.brand,
                inactiveTrackColor = palette.border,
            ),
            modifier = Modifier.weight(1f),
        )
        Text(
            text = output,
            color = palette.text2,
            fontSize = 12.sp,
            maxLines = 1,
            textAlign = TextAlign.End,
            modifier = Modifier.width(52.dp),
        )
    }
}

@Composable
private fun LightTestScene(
    altitude: Double,
    azimuth: Double,
    windowAngle: Double,
    weather: String,
    precip: Int,
    prefs: LightPrefs,
    theme: String,
    winterSummerRatio: Float,
    equinoxDepth: Int,
    windowWidth: Int,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    val fx = prefs.masterEnabled
    val sky = remember(altitude) { skyForAltitude(altitude) }
    val beamColor = remember(altitude) { beamColorForAltitude(altitude) }
    val hasDirectLight = altitude > 0.0 && altitude < 90.0 && windowAngle > 0.0
    val sine = max(0.0, sin(Math.toRadians(altitude)))
    val transmission = sine / (0.12 + 0.88 * sine)
    val incidence = if (hasDirectLight) cos(Math.toRadians(altitude)) * sin(Math.toRadians(windowAngle)) else 0.0
    val lightOpacity = if (hasDirectLight) sqrt(transmission * sine) * min(1.0, incidence / 0.08) else 0.0
    val weatherDim = when (weather) {
        "cloud" -> 0.78f
        "overcast" -> 0.5f
        "fog" -> 0.55f
        "rain" -> 0.45f
        "snow" -> 0.58f
        "thunder" -> 0.38f
        else -> 1f
    }
    val lampOn = fx && (prefs.lampMode == "on" || (prefs.lampMode == "auto" && (altitude < 8.0 || weather != "clear")))
    val lampStrength = (prefs.lampBrightness / 100f) * (0.35f + 0.65f * (1f - sky.level))
    val tempColor = mixColor(Color(0xFFFFB56B), Color(0xFFBFD8FF), prefs.lampTemp / 100f)

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val wallTop = mixColor(Color(0xFF1A1512), sky.color, 0.22f + 0.5f * sky.level)
        val wallBottom = Color(0xFF2E2118)
        drawRect(brush = Brush.verticalGradient(listOf(wallTop, wallBottom)))

        // 室内墙面与地板
        val floorTop = h * 0.47f
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color(0xFF4B3525), Color(0xFF2B1D14)),
                startY = floorTop,
                endY = h,
            ),
            topLeft = Offset(0f, floorTop),
            size = Size(w, h - floorTop),
        )
        drawLine(Color.White.copy(alpha = 0.08f), Offset(0f, floorTop), Offset(w, floorTop), 1.5.dp.toPx())

        // 窗外天空
        val winLeft = w * 0.2f
        val winTop = h * 0.065f
        val winRight = w * 0.8f
        val winBottom = h * 0.39f
        val winW = winRight - winLeft
        val winH = winBottom - winTop
        drawRoundRect(
            color = mixColor(Color(0xFF09101F), sky.color, (0.55f + 0.45f * sky.level) * weatherDim.coerceAtLeast(0.55f)),
            topLeft = Offset(winLeft, winTop),
            size = Size(winW, winH),
            cornerRadius = CornerRadius(4.dp.toPx()),
        )
        // 太阳/月亮在窗外的位置
        if (altitude > -8.0) {
            val sx = winLeft + winW * (0.1f + 0.8f * (((azimuth - 90.0) / 180.0).coerceIn(0.0, 1.0)).toFloat())
            val sy = winTop + winH * (0.82f - 0.72f * ((altitude / 70.0).coerceIn(0.0, 1.0)).toFloat())
            val sunColor = if (altitude > 0) beamColor else Color(0xFFE8ECFF).copy(alpha = 0.55f)
            drawCircle(brush = Brush.radialGradient(listOf(sunColor.copy(alpha = 0.55f), Color.Transparent), center = Offset(sx, sy), radius = winH * 0.24f), radius = winH * 0.24f, center = Offset(sx, sy))
            drawCircle(color = sunColor, radius = 7.dp.toPx(), center = Offset(sx, sy))
        }

        // 窗框与窗格
        val frame = Color(0xFF3B2B1F)
        drawRoundRect(
            color = frame,
            topLeft = Offset(winLeft, winTop),
            size = Size(winW, winH),
            cornerRadius = CornerRadius(4.dp.toPx()),
            style = Stroke(width = 9.dp.toPx()),
        )
        drawLine(frame, Offset(winLeft + winW * 0.5f, winTop), Offset(winLeft + winW * 0.5f, winBottom), 7.dp.toPx())
        drawLine(frame, Offset(winLeft, winTop + winH * 0.5f), Offset(winRight, winTop + winH * 0.5f), 7.dp.toPx())
        drawLine(Color.White.copy(alpha = 0.12f), Offset(winLeft + winW * 0.12f, winTop + winH * 0.1f), Offset(winLeft + winW * 0.38f, winBottom - winH * 0.1f), 2.dp.toPx())

        // 投影到地面的光斑与窗格阴影
        if (hasDirectLight && fx) {
            val shift = (((azimuth - 180.0) / 90.0).coerceIn(-1.0, 1.0)).toFloat() * w * 0.2f
            val calibration = if (prefs.projectionStandard == "corrected") {
                (equinoxDepth / 90f).coerceIn(0.55f, 1.35f) *
                    (1f + (winterSummerRatio - 1.4f) * 0.25f)
            } else {
                1f
            }
            val widthScale = (windowWidth / 95f).coerceIn(0.55f, 1.25f)
            val depth = (h * 0.12f + h * 0.34f * (1f - (altitude / 90.0).coerceIn(0.0, 1.0)).toFloat()) * calibration
            val topY = floorTop + h * 0.015f
            val bottomY = (topY + depth).coerceAtMost(h * 0.86f)
            val leftTop = w * 0.5f - w * 0.28f * widthScale + shift
            val rightTop = w * 0.5f + w * 0.28f * widthScale + shift
            val skew = shift * 0.35f
            val leftBottom = leftTop + skew
            val rightBottom = rightTop + skew
            val alpha = (lightOpacity * 0.58 * weatherDim * (0.4f + prefs.shadowDepth / 200f)).toFloat().coerceIn(0f, 0.9f)
            val patch = Path().apply {
                moveTo(leftTop, topY)
                lineTo(rightTop, topY)
                lineTo(rightBottom, bottomY)
                lineTo(leftBottom, bottomY)
                close()
            }
            drawPath(patch, brush = Brush.verticalGradient(listOf(beamColor.copy(alpha = alpha), beamColor.copy(alpha = alpha * 0.55f), Color.Transparent), startY = topY, endY = bottomY))
            if (prefs.shadowEnabled) {
                val mullionAlpha = (alpha * 0.7f).coerceAtLeast(0f)
                drawLine(
                    color = Color(0xFF1A120C).copy(alpha = mullionAlpha),
                    start = Offset((leftTop + rightTop) / 2f, topY),
                    end = Offset((leftBottom + rightBottom) / 2f, bottomY),
                    strokeWidth = 7.dp.toPx(),
                )
                val midY = (topY + bottomY) / 2f
                drawLine(
                    color = Color(0xFF1A120C).copy(alpha = mullionAlpha * 0.8f),
                    start = Offset(leftTop + (rightTop - leftTop) * 0.06f, midY),
                    end = Offset(leftBottom + (rightBottom - leftBottom) * 0.06f, midY),
                    strokeWidth = 5.dp.toPx(),
                )
            }
        }

        // 窗边盆栽/物件阴影:阴影深度与羽化强度影响可见效果
        if (fx && prefs.shadowEnabled && prefs.shadowDepth > 0) {
            val baseX = w * 0.78f
            val baseY = floorTop + h * 0.12f
            val depthFactor = (prefs.shadowDepth / 200f).coerceIn(0f, 1f)
            val feather = (prefs.featherStrength / 100f).coerceIn(0f, 1f)
            val layers = 8
            for (i in 0 until layers) {
                val expand = 1f + feather * i * 0.16f
                val a = depthFactor * (0.2f / layers) * (1f - i / (layers + 1f))
                drawOval(
                    color = Color.Black.copy(alpha = a),
                    topLeft = Offset(baseX - 32.dp.toPx() * expand, baseY - 12.dp.toPx() * expand),
                    size = Size(64.dp.toPx() * expand, 24.dp.toPx() * expand),
                )
            }
            drawRect(color = Color(0xFF4C6B3C), topLeft = Offset(baseX - 3.dp.toPx(), baseY - 28.dp.toPx()), size = Size(6.dp.toPx(), 28.dp.toPx()))
            drawOval(color = Color(0xFF5E8A4A), topLeft = Offset(baseX - 18.dp.toPx(), baseY - 50.dp.toPx()), size = Size(36.dp.toPx(), 28.dp.toPx()))
        }

        // 天气效果
        if (weather != "clear") {
            when (weather) {
                "cloud", "overcast", "rain", "thunder", "snow" -> {
                    val cloudColor = Color.White.copy(alpha = if (weather == "overcast" || weather == "thunder") 0.3f else 0.2f)
                    drawOval(cloudColor, Offset(winLeft + winW * 0.04f, winTop + winH * 0.05f), Size(winW * 0.46f, winH * 0.24f))
                    drawOval(cloudColor, Offset(winLeft + winW * 0.38f, winTop + winH * 0.02f), Size(winW * 0.48f, winH * 0.26f))
                }
                else -> Unit
            }
            when (weather) {
                "fog" -> {
                    for (i in 0 until 4) {
                        val y = h * (0.2f + i * 0.13f)
                        drawRect(Color.White.copy(alpha = 0.07f + i * 0.02f), Offset(0f, y), Size(w, h * 0.08f))
                    }
                }
                "rain", "thunder" -> {
                    val count = 18 + precip * 7
                    for (i in 0 until count) {
                        val x = (w * ((i * 37) % 100) / 100f)
                        val y = h * (0.32f + ((i * 53) % 60) / 100f)
                        drawLine(
                            color = Color(0xFFBFD9F2).copy(alpha = 0.35f),
                            start = Offset(x, y),
                            end = Offset(x - 8.dp.toPx(), y + 24.dp.toPx()),
                            strokeWidth = 1.4.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }
                }
                "snow" -> {
                    val count = 16 + precip * 6
                    for (i in 0 until count) {
                        val x = (w * ((i * 41) % 100) / 100f)
                        val y = h * (0.28f + ((i * 29) % 65) / 100f)
                        drawCircle(Color.White.copy(alpha = 0.72f), radius = (2f + (i % 3)) * density, center = Offset(x, y))
                    }
                }
                "thunder" -> {
                    val path = Path().apply {
                        moveTo(w * 0.62f, winTop + winH * 0.08f)
                        lineTo(w * 0.56f, winTop + winH * 0.34f)
                        lineTo(w * 0.64f, winTop + winH * 0.44f)
                        lineTo(w * 0.58f, winTop + winH * 0.68f)
                    }
                    drawPath(path, color = Color(0xFFFFF2B8), style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))
                    drawRect(Color(0xFFFFF2B8).copy(alpha = 0.08f))
                }
                else -> Unit
            }
        }

        // 背景色块 / 毛玻璃
        if (theme != "warm" && fx) {
            if (prefs.blobsEnabled) {
                drawCircle(palette.brand.copy(alpha = 0.1f), radius = w * 0.35f, center = Offset(w * 0.86f, h * 0.14f))
                drawCircle(Color(0xFF6BB4D6).copy(alpha = 0.08f), radius = w * 0.28f, center = Offset(w * 0.1f, h * 0.3f))
            }
            if (prefs.glassEnabled) {
                drawRect(Color.White.copy(alpha = 0.03f))
            }
        }

        // 台灯
        if (lampOn && lampStrength > 0.01f) {
            val lampCenter = Offset(w * 0.86f, h * 0.6f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(tempColor.copy(alpha = (0.55f * lampStrength).coerceIn(0f, 0.7f)), Color.Transparent),
                    center = lampCenter,
                    radius = w * 0.6f,
                ),
                radius = w * 0.6f,
                center = lampCenter,
            )
            val shadePath = Path().apply {
                moveTo(lampCenter.x - 26.dp.toPx(), lampCenter.y - 34.dp.toPx())
                lineTo(lampCenter.x + 26.dp.toPx(), lampCenter.y - 34.dp.toPx())
                lineTo(lampCenter.x + 16.dp.toPx(), lampCenter.y)
                lineTo(lampCenter.x - 16.dp.toPx(), lampCenter.y)
                close()
            }
            drawPath(shadePath, color = tempColor.copy(alpha = 0.7f * lampStrength + 0.2f))
            drawLine(Color(0xFF2B1F17), Offset(lampCenter.x, lampCenter.y), Offset(lampCenter.x, lampCenter.y + 44.dp.toPx()), 4.dp.toPx())
            drawLine(Color(0xFF2B1F17), Offset(lampCenter.x - 24.dp.toPx(), lampCenter.y + 44.dp.toPx()), Offset(lampCenter.x + 24.dp.toPx(), lampCenter.y + 44.dp.toPx()), 4.dp.toPx())
        }
    }
}

@Composable
private fun LightTestOverlay(
    prefs: LightPrefs,
    onPrefsChange: (LightPrefs) -> Unit,
    onDismiss: () -> Unit,
) {
    val env = LocalEnvironment.current
    val theme by env.themeStore.theme.collectAsState()
    val initial = remember {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai"))
        val date = "%04d-%02d-%02d".format(
            Locale.US,
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH),
        )
        val minutes = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        val slot = (minutes / 5).coerceIn(0, 287)
        Triple(date, slot, minutes)
    }
    var dateStr by remember { mutableStateOf(initial.first) }
    var dateInput by remember { mutableStateOf(initial.first) }
    var slot by remember { mutableStateOf(initial.second) }
    var timeInput by remember { mutableStateOf(formatMinutesOfDay(initial.second * 5)) }
    var paused by remember { mutableStateOf(true) }
    var speed by remember { mutableStateOf(1f) }
    var weatherMode by remember { mutableStateOf("clear") }
    var precipLevel by remember { mutableStateOf(3) }
    var winterSummerRatio by remember { mutableStateOf(1.4f) }
    var equinoxDepth by remember { mutableStateOf(90) }
    var windowWidth by remember { mutableStateOf(95) }
    var idleText by remember { mutableStateOf("5") }

    val solar = remember(dateStr, slot) { solarPosition(JINAN_LAT, JINAN_LNG, dateStr, slot * 5.0) }
    val sunTimes = remember(dateStr) { sunTimesForDate(dateStr, JINAN_LAT, JINAN_LNG) }
    val altitude = solar.altitude
    val azimuth = solar.azimuth
    val windowAngle = 90.0 - abs(azimuth - 180.0)
    val phase = lightTestPhase(altitude, dateStr, slot, sunTimes.sunrise, sunTimes.sunset)
    val groundShadow = groundShadowPerHeight(altitude)

    LaunchedEffect(slot) {
        timeInput = formatMinutesOfDay(slot * 5)
    }

    LaunchedEffect(paused, speed) {
        if (!paused) {
            while (true) {
                delay((208f / speed).toLong().coerceAtLeast(16L))
                slot = (slot + 1) % 288
            }
        }
    }

    fun setWeather(mode: String, level: Int) {
        weatherMode = mode
        if (mode == "rain" || mode == "snow" || mode == "thunder") {
            precipLevel = level.coerceIn(1, 6)
        }
    }

    FullscreenOverlay(onDismiss = onDismiss) {
        BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
            LightTestScene(
                altitude = altitude,
                azimuth = azimuth,
                windowAngle = windowAngle,
                weather = weatherMode,
                precip = precipLevel,
                prefs = prefs,
                theme = theme,
                winterSummerRatio = winterSummerRatio,
                equinoxDepth = equinoxDepth,
                windowWidth = windowWidth,
                modifier = Modifier.fillMaxSize(),
            )

            Row(
                modifier = Modifier.align(Alignment.TopStart).fillMaxWidth().padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.Black.copy(alpha = 0.45f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text(text = "光影测试", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.weight(1f))
                OverlayPillButton(text = "重置到真实时间并关闭", onClick = onDismiss)
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .heightIn(max = maxHeight * 0.66f)
                    .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
                    .background(LocalPalette.current.card.copy(alpha = 0.97f))
                    .border(
                        1.dp,
                        LocalPalette.current.border,
                        RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
                    )
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp),
            ) {
                val palette = LocalPalette.current
                Text(
                    text = "$phase · ${lightWeatherLabel(weatherMode)}",
                    color = palette.text,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    OverlayMetric("高度 ${"%.1f".format(Locale.US, altitude)}°")
                    OverlayMetric("方位 ${"%.1f".format(Locale.US, azimuth)}°")
                    OverlayMetric("窗角 ${"%.1f".format(Locale.US, windowAngle)}°")
                    OverlayMetric("日出 ${sunTimes.sunrise.ifBlank { "--" }}")
                    OverlayMetric("日落 ${sunTimes.sunset.ifBlank { "--" }}")
                    if (altitude > 0.0) {
                        OverlayMetric("室外 1 米立杆影长 ${"%.2f".format(Locale.US, groundShadow)} 米")
                    }
                }
                Spacer(Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(palette.border),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth((slot / 288f).coerceIn(0f, 1f))
                            .fillMaxHeight()
                            .background(palette.brand),
                    )
                }
                Spacer(Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    EpInput(
                        value = dateInput,
                        onValueChange = { raw ->
                            if (!paused) paused = true
                            val cleaned = raw.filter { it in '0'..'9' || it == '-' }.take(10)
                            dateInput = cleaned
                            if (isValidDateText(cleaned)) {
                                dateStr = cleaned
                                slot = slot.coerceIn(0, 287)
                            }
                        },
                        placeholder = "日期(济南)",
                        modifier = Modifier.weight(1f),
                    )
                    EpInput(
                        value = timeInput,
                        onValueChange = { raw ->
                            if (!paused) paused = true
                            val cleaned = raw.filter { it in '0'..'9' || it == ':' }.take(5)
                            timeInput = cleaned
                            val minutes = parseHmToMinutes(cleaned)
                            if (cleaned.length == 5 && minutes != null) {
                                slot = (minutes / 5).coerceIn(0, 287)
                            }
                        },
                        placeholder = "HH:mm",
                        modifier = Modifier.width(82.dp),
                    )
                }
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    OverlayChipButton("后退 5 分钟", false, { slot = (slot - 1 + 288) % 288 })
                    OverlayChipButton(if (paused) "播放" else "暂停", !paused, { paused = !paused })
                    OverlayChipButton("前进 5 分钟", false, { slot = (slot + 1) % 288 })
                }
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf(0.5f, 1f, 2f, 4f, 8f).forEach { sp ->
                        OverlayChipButton(
                            text = if (sp == sp.toInt().toFloat()) "${sp.toInt()}x" else "${sp}x",
                            active = speed == sp,
                            onClick = { speed = sp },
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    LIGHT_WEATHER_OPTIONS.forEach { (key, label) ->
                        OverlayChipButton(
                            text = label,
                            active = weatherMode == key,
                            onClick = {
                                if (key == "rain" || key == "snow" || key == "thunder") {
                                    setWeather(key, precipLevel)
                                } else {
                                    setWeather(key, 0)
                                }
                            },
                        )
                    }
                }

                if (weatherMode == "rain" || weatherMode == "snow" || weatherMode == "thunder") {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = if (weatherMode == "snow") "雪量" else "雨量",
                            color = LocalPalette.current.text,
                            fontSize = 12.5.sp,
                            modifier = Modifier.width(112.dp),
                        )
                        SliderNumberRow(
                            value = precipLevel,
                            range = 1..6,
                            onValueChange = { precipLevel = it },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))
                OverlaySliderRow(
                    label = "色温",
                    value = prefs.lampTemp.toFloat(),
                    range = 0f..100f,
                    output = prefs.lampTemp.toString(),
                    onChange = { onPrefsChange(prefs.copy(lampTemp = it.roundToInt())) },
                )
                OverlaySliderRow(
                    label = "亮度",
                    value = prefs.lampBrightness.toFloat(),
                    range = 0f..100f,
                    output = prefs.lampBrightness.toString(),
                    onChange = { onPrefsChange(prefs.copy(lampBrightness = it.roundToInt())) },
                )
                OverlaySliderRow(
                    label = "阴影深度",
                    value = prefs.shadowDepth.toFloat(),
                    range = 0f..200f,
                    output = prefs.shadowDepth.toString(),
                    onChange = { onPrefsChange(prefs.copy(shadowDepth = it.roundToInt())) },
                )
                OverlaySliderRow(
                    label = "阴影羽化强度",
                    value = prefs.featherStrength.toFloat(),
                    range = 0f..100f,
                    output = "${prefs.featherStrength}%",
                    onChange = { onPrefsChange(prefs.copy(featherStrength = it.roundToInt())) },
                )

                Spacer(Modifier.height(12.dp))
                Text(text = "光影控制", color = LocalPalette.current.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                WebSwitchRow(
                    label = "开启光影效果",
                    checked = prefs.masterEnabled,
                    onCheckedChange = { onPrefsChange(prefs.copy(masterEnabled = it)) },
                )
                if (theme != "warm") {
                    WebSwitchRow(
                        label = "背景色块",
                        checked = prefs.blobsEnabled,
                        onCheckedChange = { onPrefsChange(prefs.copy(blobsEnabled = it)) },
                    )
                    WebSwitchRow(
                        label = "毛玻璃效果",
                        checked = prefs.glassEnabled,
                        onCheckedChange = { onPrefsChange(prefs.copy(glassEnabled = it)) },
                    )
                }
                WebSwitchRow(
                    label = "阴影效果",
                    checked = prefs.shadowEnabled,
                    onCheckedChange = { onPrefsChange(prefs.copy(shadowEnabled = it)) },
                )
                WebSwitchRow(
                    label = "天气效果",
                    checked = prefs.weatherEffectEnabled,
                    onCheckedChange = { onPrefsChange(prefs.copy(weatherEffectEnabled = it)) },
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(text = "台灯模式", color = LocalPalette.current.text, fontSize = 12.5.sp, modifier = Modifier.width(112.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        OverlayChipButton("自动", prefs.lampMode == "auto", { onPrefsChange(prefs.copy(lampMode = "auto")) })
                        OverlayChipButton("常开", prefs.lampMode == "on", { onPrefsChange(prefs.copy(lampMode = "on")) })
                        OverlayChipButton("关灯", prefs.lampMode == "off", { onPrefsChange(prefs.copy(lampMode = "off")) })
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(text = "窗影标准", color = LocalPalette.current.text, fontSize = 12.5.sp, modifier = Modifier.width(112.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        OverlayChipButton("修正", prefs.projectionStandard == "corrected", { onPrefsChange(prefs.copy(projectionStandard = "corrected")) })
                        OverlayChipButton("真实", prefs.projectionStandard == "real", { onPrefsChange(prefs.copy(projectionStandard = "real")) })
                    }
                }

                if (prefs.projectionStandard == "corrected") {
                    Spacer(Modifier.height(4.dp))
                    OverlaySliderRow(
                        label = "冬至 / 夏至正午纵深比",
                        value = winterSummerRatio,
                        range = 1f..2f,
                        output = "${"%.2f".format(Locale.US, winterSummerRatio)}×",
                        onChange = { winterSummerRatio = it },
                        steps = 99,
                    )
                    OverlaySliderRow(
                        label = "春秋分正午纵深",
                        value = equinoxDepth.toFloat(),
                        range = 40f..150f,
                        output = "$equinoxDepth%",
                        onChange = { equinoxDepth = it.roundToInt() },
                    )
                }
                OverlaySliderRow(
                    label = "窗户宽度",
                    value = windowWidth.toFloat(),
                    range = 30f..100f,
                    output = "$windowWidth%",
                    onChange = { windowWidth = it.roundToInt() },
                )
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "闲置关灯（分钟）",
                        color = LocalPalette.current.text,
                        fontSize = 12.5.sp,
                        modifier = Modifier.weight(1f),
                    )
                    EpInput(
                        value = idleText,
                        onValueChange = { raw ->
                            val digits = raw.filter { it in '0'..'9' }.take(3)
                            idleText = digits.ifEmpty { "" }
                        },
                        keyboardType = KeyboardType.Number,
                        modifier = Modifier.width(84.dp),
                    )
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun OverlayMetric(text: String) {
    val palette = LocalPalette.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(7.dp))
            .background(palette.card2.copy(alpha = 0.65f))
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Text(text = text, color = palette.text2, fontSize = 11.5.sp)
    }
}


// ---------- 3D 光影实验台(对应 web views/tools/LightLab.vue,移动端用 Canvas 投影等效呈现) ----------

private data class LabVec(val x: Float, val y: Float, val z: Float)

private operator fun LabVec.plus(o: LabVec): LabVec = LabVec(x + o.x, y + o.y, z + o.z)
private operator fun LabVec.minus(o: LabVec): LabVec = LabVec(x - o.x, y - o.y, z - o.z)
private operator fun LabVec.times(s: Float): LabVec = LabVec(x * s, y * s, z * s)

private fun labDot(a: LabVec, b: LabVec): Float = a.x * b.x + a.y * b.y + a.z * b.z
private fun labCross(a: LabVec, b: LabVec): LabVec = LabVec(
    a.y * b.z - a.z * b.y,
    a.z * b.x - a.x * b.z,
    a.x * b.y - a.y * b.x,
)
private fun labNorm(v: LabVec): LabVec {
    val len = sqrt(v.x * v.x + v.y * v.y + v.z * v.z)
    if (len < 1e-5f) return LabVec(0f, 0f, 0f)
    return LabVec(v.x / len, v.y / len, v.z / len)
}

private data class LabCamera(
    val pos: LabVec,
    val right: LabVec,
    val up: LabVec,
    val forward: LabVec,
    val focal: Float,
    val cx: Float,
    val cy: Float,
)

private fun labCamera(
    yaw: Float,
    pitch: Float,
    dist: Float,
    panX: Float,
    panY: Float,
    width: Float,
    height: Float,
): LabCamera {
    val target = LabVec(0f, 1.15f, 2.0f)
    val cp = cos(pitch)
    val sp = sin(pitch)
    val pos = LabVec(
        target.x + dist * cp * sin(yaw),
        target.y + dist * sp,
        target.z + dist * cp * cos(yaw),
    )
    val forward = labNorm(target - pos)
    val right = labNorm(labCross(forward, LabVec(0f, 1f, 0f)))
    val up = labCross(right, forward)
    val focal = min(width, height) * 1.15f
    return LabCamera(pos, right, up, forward, focal, width * 0.5f + panX, height * 0.5f + panY)
}

private fun labProject(point: LabVec, cam: LabCamera): Offset? {
    val rel = point - cam.pos
    val depth = labDot(rel, cam.forward)
    if (depth <= 0.08f) return null
    val x = labDot(rel, cam.right)
    val y = labDot(rel, cam.up)
    return Offset(cam.cx + x * cam.focal / depth, cam.cy - y * cam.focal / depth)
}

private fun labProjectRay(origin: LabVec, dir: LabVec, planeY: Float): LabVec? {
    if (abs(dir.y) < 1e-4f) return null
    val t = (planeY - origin.y) / dir.y
    if (t <= 0f) return null
    return origin + dir * t
}

private fun labClampFloor(p: LabVec): LabVec = LabVec(
    p.x.coerceIn(-2.34f, 2.34f),
    0.005f,
    p.z.coerceIn(0.02f, 4.16f),
)

@Composable
private fun LightLabOverlay(onDismiss: () -> Unit) {
    val palette = LocalPalette.current
    var mode by remember { mutableStateOf("sun") }
    var shadowMode by remember { mutableStateOf("pcss") }
    var pcssLightSize by remember { mutableStateOf(0.0015f) }
    var playing by remember { mutableStateOf(true) }
    var speed by remember { mutableStateOf(1f) }
    val nowCal = remember { Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai")) }
    val initialDate = remember {
        "%04d-%02d-%02d".format(
            Locale.US,
            nowCal.get(Calendar.YEAR),
            nowCal.get(Calendar.MONTH) + 1,
            nowCal.get(Calendar.DAY_OF_MONTH),
        )
    }
    val initialMinutes = remember {
        nowCal.get(Calendar.HOUR_OF_DAY) * 60.0 + nowCal.get(Calendar.MINUTE) + nowCal.get(Calendar.SECOND) / 60.0
    }
    var dateStr by remember { mutableStateOf(initialDate) }
    var dateInput by remember { mutableStateOf(initialDate) }
    var minutesOfDay by remember { mutableStateOf(initialMinutes) }
    var lat by remember { mutableStateOf(JINAN_LAT) }
    var lng by remember { mutableStateOf(JINAN_LNG) }
    var latInput by remember { mutableStateOf("36.6512") }
    var lngInput by remember { mutableStateOf("117.1201") }
    var windowOpen by remember { mutableStateOf(50) }
    var lampOn by remember { mutableStateOf(true) }
    var lightType by remember { mutableStateOf("directional") }
    var manualShadowOn by remember { mutableStateOf(true) }
    var lightPos by remember { mutableStateOf(LabVec(-1.3f, 2.1f, 1.4f)) }
    var cameraYaw by remember { mutableStateOf(0f) }
    var cameraPitch by remember { mutableStateOf(0.32f) }
    var camDist by remember { mutableStateOf(6.6f) }
    var camPanX by remember { mutableStateOf(0f) }
    var camPanY by remember { mutableStateOf(0f) }

    val sun = remember(lat, lng, dateStr, minutesOfDay) {
        solarPosition(lat, lng, dateStr, minutesOfDay)
    }
    val altitude = sun.altitude
    val azimuth = sun.azimuth
    val windowAngle = max(0.0, 90.0 - abs(azimuth - 180.0))
    val isNight = altitude < -0.833
    val hudTime = formatMinutesOfDay(minutesOfDay.toInt())
    val locationLabel = if (abs(lat - JINAN_LAT) <= 0.005 && abs(lng - JINAN_LNG) <= 0.005) "济南" else "自定义"
    val lightCoords = "%.2f, %.2f, %.2f".format(Locale.US, lightPos.x, lightPos.y, lightPos.z)
    val beamColor = beamColorForAltitude(altitude)
    val sky = skyForAltitude(altitude)

    LaunchedEffect(playing, speed, mode) {
        if (mode == "sun" && playing) {
            while (true) {
                delay(200)
                minutesOfDay = (minutesOfDay + 5.0 * speed) % 1440.0
            }
        }
    }

    fun stepTime(delta: Int) {
        minutesOfDay = (((minutesOfDay + delta) % 1440.0) + 1440.0) % 1440.0
    }

    fun resetToNow() {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai"))
        val date = "%04d-%02d-%02d".format(
            Locale.US,
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH),
        )
        dateStr = date
        dateInput = date
        minutesOfDay = cal.get(Calendar.HOUR_OF_DAY) * 60.0 + cal.get(Calendar.MINUTE) + cal.get(Calendar.SECOND) / 60.0
        speed = 1f
        playing = true
    }

    FullscreenOverlay(onDismiss = onDismiss) {
        BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xFF0E0D0C))) {
            val wide = maxWidth >= 840.dp
            val canvasModifier = if (wide) {
                Modifier.width(maxWidth - 360.dp).fillMaxHeight()
            } else {
                Modifier.fillMaxSize()
            }
            val panelHeight = if (wide) maxHeight else maxHeight * 0.62f

            Canvas(
                modifier = canvasModifier.pointerInput(Unit) {
                    val viewSize = size
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val vw = viewSize.width.toFloat()
                        val vh = viewSize.height.toFloat()
                        val cam0 = labCamera(cameraYaw, cameraPitch, camDist, camPanX, camPanY, vw, vh)
                        val handle = labProject(lightPos, cam0)
                        var draggingLight = mode == "manual" && handle != null &&
                            (down.position - handle).getDistance() <= 46f * density
                        var last = down.position
                        var active = true
                        var multi = false
                        while (active) {
                            val event = awaitPointerEvent()
                            val pressedCount = event.changes.count { it.pressed }
                            if (pressedCount == 0) {
                                active = false
                                continue
                            }
                            if (pressedCount >= 2) {
                                multi = true
                                val zoom = event.calculateZoom()
                                val pan = event.calculatePan()
                                if (zoom.isFinite() && zoom > 0f && zoom != 1f) {
                                    camDist = (camDist / zoom).coerceIn(2.8f, 14f)
                                }
                                if (pan.x.isFinite() && pan.y.isFinite()) {
                                    camPanX = (camPanX + pan.x).coerceIn(-vw * 0.6f, vw * 0.6f)
                                    camPanY = (camPanY + pan.y).coerceIn(-vh * 0.6f, vh * 0.6f)
                                }
                                event.changes.forEach { it.consume() }
                                continue
                            }
                            val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                            if (change == null) {
                                active = false
                                continue
                            }
                            if (multi) {
                                change.consume()
                                continue
                            }
                            val pos = change.position
                            val dx = pos.x - last.x
                            val dy = pos.y - last.y
                            last = pos
                            if (dx != 0f || dy != 0f) {
                                if (draggingLight) {
                                    val scale = camDist / max(1f, vw) * 2.4f
                                    lightPos = LabVec(
                                        x = (lightPos.x + dx * scale).coerceIn(-2.2f, 2.2f),
                                        y = (lightPos.y - dy * scale).coerceIn(0.3f, 2.75f),
                                        z = lightPos.z,
                                    )
                                } else {
                                    cameraYaw += dx * 0.008f
                                    cameraPitch = (cameraPitch + dy * 0.006f).coerceIn(0.02f, 1.3f)
                                }
                                change.consume()
                            }
                        }
                    }
                },
            ) {
                val cam = labCamera(cameraYaw, cameraPitch, camDist, camPanX, camPanY, size.width, size.height)
                fun projectAll(points: List<LabVec>): List<Offset> = points.mapNotNull { labProject(it, cam) }
                fun poly(points: List<LabVec>, color: Color, strokeColor: Color? = null, strokeW: Float = 2f) {
                    val pts = projectAll(points)
                    if (pts.size < 3) return
                    val path = Path().apply {
                        moveTo(pts[0].x, pts[0].y)
                        for (idx in 1 until pts.size) lineTo(pts[idx].x, pts[idx].y)
                        close()
                    }
                    drawPath(path, color)
                    if (strokeColor != null) drawPath(path, strokeColor, style = Stroke(strokeW))
                }
                fun line3(a: LabVec, b: LabVec, color: Color, width: Float) {
                    val pa = labProject(a, cam) ?: return
                    val pb = labProject(b, cam) ?: return
                    drawLine(color, pa, pb, width, cap = StrokeCap.Round)
                }

                val nightFactor = if (isNight) 0.55f else 1f
                val floorColor = Color(0xFF634A36).let { mixColor(it, Color(0xFF2A211A), 1f - nightFactor) }
                val wallColor = mixColor(Color(0xFFB5A692), sky.color, 0.16f).let { mixColor(it, Color(0xFF3A3836), 1f - nightFactor) }
                val sideColor = mixColor(Color(0xFF9F907C), Color(0xFF292A2D), 1f - nightFactor)

                // 地板
                poly(
                    listOf(
                        LabVec(-2.4f, 0f, 0f),
                        LabVec(2.4f, 0f, 0f),
                        LabVec(2.4f, 0f, 4.2f),
                        LabVec(-2.4f, 0f, 4.2f),
                    ),
                    floorColor,
                )
                for (gx in listOf(-1.2f, 0f, 1.2f)) {
                    line3(LabVec(gx, 0.004f, 0.02f), LabVec(gx, 0.004f, 4.18f), Color.Black.copy(alpha = 0.1f), 1f * density)
                }
                line3(LabVec(-2.38f, 0.004f, 2.1f), LabVec(2.38f, 0.004f, 2.1f), Color.Black.copy(alpha = 0.1f), 1f * density)

                // 左、右、南墙
                poly(
                    listOf(
                        LabVec(-2.4f, 0f, 0f),
                        LabVec(-2.4f, 2.8f, 0f),
                        LabVec(-2.4f, 2.8f, 4.2f),
                        LabVec(-2.4f, 0f, 4.2f),
                    ),
                    sideColor.copy(alpha = 0.9f),
                )
                poly(
                    listOf(
                        LabVec(2.4f, 0f, 0f),
                        LabVec(2.4f, 2.8f, 0f),
                        LabVec(2.4f, 2.8f, 4.2f),
                        LabVec(2.4f, 0f, 4.2f),
                    ),
                    sideColor.copy(alpha = 0.82f),
                )
                poly(
                    listOf(
                        LabVec(-2.4f, 0f, 0f),
                        LabVec(2.4f, 0f, 0f),
                        LabVec(2.4f, 2.8f, 0f),
                        LabVec(-2.4f, 2.8f, 0f),
                    ),
                    wallColor,
                    Color(0xFF53483C).copy(alpha = 0.55f),
                    1.5f * density,
                )

                // 窗洞外的天空
                val aperture = listOf(
                    LabVec(-1.2f, 0.9f, 0f),
                    LabVec(1.2f, 0.9f, 0f),
                    LabVec(1.2f, 2.5f, 0f),
                    LabVec(-1.2f, 2.5f, 0f),
                )
                poly(aperture, mixColor(Color(0xFF0A1020), sky.color, (0.35f + 0.65f * sky.level).coerceIn(0.25f, 1f)))
                val apPts = projectAll(aperture)
                if (apPts.size == 4) {
                    drawLine(Color(0xFF2E2118), apPts[0], apPts[1], 8f * density, cap = StrokeCap.Square)
                    drawLine(Color(0xFF2E2118), apPts[1], apPts[2], 8f * density, cap = StrokeCap.Square)
                    drawLine(Color(0xFF2E2118), apPts[2], apPts[3], 8f * density, cap = StrokeCap.Square)
                    drawLine(Color(0xFF2E2118), apPts[3], apPts[0], 8f * density, cap = StrokeCap.Square)
                    // 日字形窗棂(关闭状态的窗扇)
                    line3(LabVec(0f, 0.9f, 0f), LabVec(0f, 2.5f, 0f), Color(0xFF2E2118), 4f * density)
                    line3(LabVec(-1.2f, 1.7f, 0f), LabVec(1.2f, 1.7f, 0f), Color(0xFF2E2118), 4f * density)
                }

                // 平开窗扇:窗角 0 关闭,越大越向外推开
                val openRad = Math.toRadians(windowOpen.toDouble()).toFloat()
                val sashes = listOf(
                    Triple(-1.2f, 1.2f * cos(openRad), -1.2f * sin(openRad)),
                    Triple(1.2f, 1.2f - 1.2f * cos(openRad), -1.2f * sin(openRad)),
                )
                sashes.forEach { (hingeX, freeX, freeZ) ->
                    val quad = listOf(
                        LabVec(hingeX, 0.9f, 0f),
                        LabVec(freeX, 0.9f, freeZ),
                        LabVec(freeX, 2.5f, freeZ),
                        LabVec(hingeX, 2.5f, 0f),
                    )
                    poly(quad, Color(0xFF4E8AB8).copy(alpha = 0.2f), Color(0xFF35271C), 2.2f * density)
                    line3(LabVec((hingeX + freeX) / 2f, 0.9f, freeZ / 2f), LabVec((hingeX + freeX) / 2f, 2.5f, freeZ / 2f), Color(0xFF35271C), 1.8f * density)
                    line3(LabVec(hingeX, 1.7f, 0f), LabVec(freeX, 1.7f, freeZ), Color(0xFF35271C), 1.8f * density)
                }

                // 光线方向
                val rayDir: LabVec
                val directLight: Boolean
                if (mode == "sun") {
                    val altRad = Math.toRadians(altitude).toFloat()
                    val azRad = Math.toRadians(azimuth).toFloat()
                    rayDir = labNorm(
                        LabVec(
                            sin(azRad) * cos(altRad),
                            -sin(altRad),
                            -cos(azRad) * cos(altRad),
                        ),
                    )
                    directLight = altitude > 0.15 && windowAngle > 0.0 && rayDir.y < -0.01f
                } else {
                    val target = LabVec(0f, 0.55f, 1.9f)
                    rayDir = labNorm(target - lightPos)
                    directLight = rayDir.y < -0.01f
                }
                val useShadow = if (mode == "sun") true else manualShadowOn
                val shadowDepthFactor = if (mode == "sun") (0.26f + 0.5f * (1f - sky.level.coerceIn(0f, 1f))) else 0.38f
                val softness = if (shadowMode == "pcss") (4f + pcssLightSize * 3200f) else 2.5f

                // 地面投影光斑
                if (directLight) {
                    fun floorPoint(corner: LabVec): LabVec? =
                        labProjectRay(corner, rayDir, 0f)?.let { labClampFloor(it) }
                    val pBL = floorPoint(LabVec(-1.2f, 0.9f, 0f))
                    val pBR = floorPoint(LabVec(1.2f, 0.9f, 0f))
                    val pTR = floorPoint(LabVec(1.2f, 2.5f, 0f))
                    val pTL = floorPoint(LabVec(-1.2f, 2.5f, 0f))
                    if (pBL != null && pBR != null && pTR != null && pTL != null) {
                        val a = (0.34f + 0.3f * (1f - altitude.coerceIn(0.0, 60.0).toFloat() / 60f)).coerceIn(0.2f, 0.65f)
                        val lightTint = if (mode == "sun") beamColor else Color(0xFFFFD7A0)
                        poly(listOf(pBL, pBR, pTR, pTL), lightTint.copy(alpha = a))
                        // 窗棂投影
                        val midBottom = floorPoint(LabVec(0f, 0.9f, 0f))
                        val midTop = floorPoint(LabVec(0f, 2.5f, 0f))
                        if (midBottom != null && midTop != null) {
                            line3(midBottom, midTop, Color(0xFF2A1E14).copy(alpha = a * 1.4f), 5f * density)
                        }
                        val leftMid = floorPoint(LabVec(-1.2f, 1.7f, 0f))
                        val rightMid = floorPoint(LabVec(1.2f, 1.7f, 0f))
                        if (leftMid != null && rightMid != null) {
                            line3(leftMid, rightMid, Color(0xFF2A1E14).copy(alpha = a * 1.3f), 4f * density)
                        }
                    }
                }

                // 书桌投影(2D 投影等效)
                if (useShadow) {
                    val deskTop = listOf(
                        LabVec(-1.35f, 0.75f, 1.6f),
                        LabVec(1.35f, 0.75f, 1.6f),
                        LabVec(1.35f, 0.75f, 3.1f),
                        LabVec(-1.35f, 0.75f, 3.1f),
                    )
                    val projected = if (mode == "sun") {
                        deskTop.mapNotNull { labProjectRay(it, rayDir, 0f)?.let { p -> labClampFloor(LabVec(p.x, p.y, p.z)) } }
                    } else {
                        deskTop.mapNotNull { labProjectRay(it, rayDir, 0f)?.let { p -> labClampFloor(LabVec(p.x, p.y, p.z)) } }
                    }
                    if (projected.size >= 3) {
                        val layers = if (shadowMode == "pcss") 5 else 2
                        for (i in 0 until layers) {
                            val k = (i - layers / 2f) * softness * 0.35f
                            val shifted = projected.map { p -> LabVec((p.x - 0.12f * k).coerceIn(-2.3f, 2.3f), 0.008f, (p.z + 0.35f * k).coerceIn(0.03f, 4.15f)) }
                            val alpha = (shadowDepthFactor / layers) * (if (shadowMode == "pcss") (1.1f - i * 0.12f) else 1f)
                            poly(shifted, Color.Black.copy(alpha = alpha.coerceIn(0f, 0.6f)))
                        }
                    }
                }

                // 书桌
                val deskTopY = 0.75f
                val deskFront = 3.1f
                val deskBack = 1.6f
                poly(
                    listOf(
                        LabVec(-1.35f, deskTopY, deskBack),
                        LabVec(1.35f, deskTopY, deskBack),
                        LabVec(1.35f, deskTopY, deskFront),
                        LabVec(-1.35f, deskTopY, deskFront),
                    ),
                    Color(0xFF7C5A3C).let { mixColor(it, Color(0xFF2A211A), 1f - nightFactor) },
                    Color(0xFF2A1C12).copy(alpha = 0.65f),
                    1.5f * density,
                )
                poly(
                    listOf(
                        LabVec(-1.35f, deskTopY - 0.07f, deskFront),
                        LabVec(1.35f, deskTopY - 0.07f, deskFront),
                        LabVec(1.35f, deskTopY, deskFront),
                        LabVec(-1.35f, deskTopY, deskFront),
                    ),
                    Color(0xFF5B4029),
                )
                listOf(-1.25f to 1.75f, 1.25f to 1.75f, -1.25f to 2.95f, 1.25f to 2.95f).forEach { (legX, legZ) ->
                    poly(
                        listOf(
                            LabVec(legX - 0.06f, 0f, legZ),
                            LabVec(legX + 0.06f, 0f, legZ),
                            LabVec(legX + 0.06f, deskTopY - 0.07f, legZ),
                            LabVec(legX - 0.06f, deskTopY - 0.07f, legZ),
                        ),
                        Color(0xFF4C3522),
                    )
                }

                // 手动光源的照射范围
                if (mode == "manual") {
                    val tFloor = if (rayDir.y < -0.01f) -lightPos.y / rayDir.y else 0f
                    if (tFloor > 0f) {
                        val center = lightPos + rayDir * tFloor
                        val spread = when (lightType) {
                            "spot" -> 0.85f
                            "point" -> 1.7f
                            else -> 2.6f
                        }
                        val quad = listOf(
                            LabVec(center.x - spread, 0.012f, center.z - spread),
                            LabVec(center.x + spread, 0.012f, center.z - spread),
                            LabVec(center.x + spread, 0.012f, center.z + spread),
                            LabVec(center.x - spread, 0.012f, center.z + spread),
                        ).map { LabVec(it.x.coerceIn(-2.3f, 2.3f), it.y, it.z.coerceIn(0.03f, 4.15f)) }
                        val glow = when (lightType) {
                            "spot" -> Color(0xFFFFD49A).copy(alpha = 0.34f)
                            "point" -> Color(0xFFFFDEAE).copy(alpha = 0.24f)
                            else -> Color(0xFFFFD49A).copy(alpha = 0.12f)
                        }
                        poly(quad, glow)
                        line3(lightPos, LabVec(center.x, 0.02f, center.z), Color(0xFFFFE3B8).copy(alpha = 0.3f), 2f * density)
                    }
                }

                // 书桌上的台灯
                val lampBase = LabVec(0.95f, deskTopY, 2.05f)
                val lampShade = LabVec(0.95f, deskTopY + 0.42f, 2.05f)
                line3(lampBase, lampShade, Color(0xFF241B14), 5f * density)
                val lampScreen = labProject(lampShade, cam)
                if (lampScreen != null) {
                    val shadeColor = if (lampOn) Color(0xFFFFD08A) else Color(0xFF5A4C3E)
                    val shade = Path().apply {
                        moveTo(lampScreen.x - 20f * density, lampScreen.y - 24f * density)
                        lineTo(lampScreen.x + 20f * density, lampScreen.y - 24f * density)
                        lineTo(lampScreen.x + 13f * density, lampScreen.y)
                        lineTo(lampScreen.x - 13f * density, lampScreen.y)
                        close()
                    }
                    drawPath(shade, shadeColor)
                    if (lampOn) {
                        val r = size.minDimension * 0.42f
                        drawCircle(
                            brush = Brush.radialGradient(
                                listOf(Color(0xFFFFC978).copy(alpha = 0.42f), Color.Transparent),
                                center = Offset(lampScreen.x, lampScreen.y + 20f * density),
                                radius = r,
                            ),
                            radius = r,
                            center = Offset(lampScreen.x, lampScreen.y + 20f * density),
                        )
                    }
                }

                // 太阳 / 月亮方向指示与夜间暗角
                if (mode == "sun") {
                    val indicator = Offset(size.width - 34f * density, 36f * density)
                    val col = if (isNight) Color(0xFFDCE6FF) else beamColor
                    drawCircle(col.copy(alpha = 0.22f), 24f * density, indicator)
                    drawCircle(col, 10f * density, indicator)
                }
                if (isNight && mode == "sun") {
                    drawRect(Color(0xFF050912).copy(alpha = 0.18f))
                }

                // 手动模式发光小球(可拖动)
                if (mode == "manual") {
                    val hp = labProject(lightPos, cam)
                    if (hp != null) {
                        val r = 62f * density
                        drawCircle(
                            brush = Brush.radialGradient(
                                listOf(Color(0xFFFFE2B8).copy(alpha = 0.5f), Color.Transparent),
                                center = hp,
                                radius = r,
                            ),
                            radius = r,
                            center = hp,
                        )
                        drawCircle(Color(0xFFFFF2D0), 11f * density, hp)
                        drawCircle(Color(0xFFFFB05E), 11f * density, hp, style = Stroke(2f * density))
                    }
                }
            }

            // 顶部返回与标题
            Row(
                modifier = Modifier.align(Alignment.TopStart).fillMaxWidth().padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OverlayPillButton(text = "返回", onClick = onDismiss)
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.Black.copy(alpha = 0.42f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text(text = "3D 光影实验台", color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            Column(
                modifier = Modifier
                    .align(if (wide) Alignment.CenterEnd else Alignment.BottomCenter)
                    .then(
                        if (wide) {
                            Modifier.width(360.dp).fillMaxHeight()
                        } else {
                            Modifier.fillMaxWidth().heightIn(max = panelHeight)
                        },
                    )
                    .clip(if (wide) RoundedCornerShape(topStart = 16.dp, bottomStart = 16.dp) else RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
                    .background(palette.card.copy(alpha = 0.97f))
                    .border(
                        1.dp,
                        palette.border,
                        if (wide) RoundedCornerShape(topStart = 16.dp, bottomStart = 16.dp) else RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
                    )
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OverlayChipButton("太阳模拟", mode == "sun", { mode = "sun" })
                    OverlayChipButton("手动拖拽", mode == "manual", { mode = "manual" })
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(text = "阴影算法", color = palette.text, fontSize = 12.5.sp, modifier = Modifier.width(90.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        OverlayChipButton("PCF 软阴影", shadowMode == "pcf", { shadowMode = "pcf" })
                        OverlayChipButton("PCSS", shadowMode == "pcss", { shadowMode = "pcss" })
                    }
                }
                if (shadowMode == "pcss") {
                    OverlaySliderRow(
                        label = "阴影软硬",
                        value = pcssLightSize,
                        range = 0f..0.0015f,
                        output = "%.4f".format(Locale.US, pcssLightSize),
                        onChange = { pcssLightSize = it },
                        steps = 14,
                    )
                }

                if (mode == "sun") {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(text = "日期", color = palette.text, fontSize = 12.5.sp, modifier = Modifier.width(70.dp))
                        EpInput(
                            value = dateInput,
                            onValueChange = { raw ->
                                val cleaned = raw.filter { it in '0'..'9' || it == '-' }.take(10)
                                dateInput = cleaned
                                if (isValidDateText(cleaned)) dateStr = cleaned
                            },
                            placeholder = "YYYY-MM-DD",
                            modifier = Modifier.weight(1f),
                        )
                        Text(text = hudTime, color = palette.text2, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(text = "地点", color = palette.text, fontSize = 12.5.sp, modifier = Modifier.width(48.dp))
                        Text(text = locationLabel, color = palette.text2, fontSize = 12.5.sp, modifier = Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(text = "纬度", color = palette.text2, fontSize = 11.5.sp)
                            Spacer(Modifier.height(3.dp))
                            EpInput(
                                value = latInput,
                                onValueChange = { raw ->
                                    val cleaned = raw.filter { it in '0'..'9' || it == '.' || it == '-' }.take(10)
                                    latInput = cleaned
                                    cleaned.toDoubleOrNull()?.let { lat = it.coerceIn(-90.0, 90.0) }
                                },
                                keyboardType = KeyboardType.Text,
                            )
                        }
                        Column(Modifier.weight(1f)) {
                            Text(text = "经度", color = palette.text2, fontSize = 11.5.sp)
                            Spacer(Modifier.height(3.dp))
                            EpInput(
                                value = lngInput,
                                onValueChange = { raw ->
                                    val cleaned = raw.filter { it in '0'..'9' || it == '.' || it == '-' }.take(11)
                                    lngInput = cleaned
                                    cleaned.toDoubleOrNull()?.let { lng = it.coerceIn(-180.0, 180.0) }
                                },
                                keyboardType = KeyboardType.Text,
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        OverlayMetric("高度角 ${"%.1f".format(Locale.US, altitude)}°")
                        OverlayMetric("方位角 ${"%.1f".format(Locale.US, azimuth)}°")
                        OverlayMetric("窗角 ${"%.0f".format(Locale.US, windowAngle)}°")
                        if (isNight) OverlayMetric("夜间")
                    }
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        OverlayChipButton("后退 15 分钟", false, { stepTime(-15) })
                        OverlayChipButton(if (playing) "暂停" else "播放", playing, { playing = !playing })
                        OverlayChipButton("前进 15 分钟", false, { stepTime(15) })
                        OverlayChipButton("现在", false, { resetToNow() })
                    }
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf(0.5f, 1f, 2f, 4f, 8f).forEach { sp ->
                            OverlayChipButton(
                                text = if (sp == sp.toInt().toFloat()) "${sp.toInt()}×" else "${sp}×",
                                active = speed == sp,
                                onClick = { speed = sp },
                            )
                        }
                    }
                } else {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(text = "光源", color = palette.text, fontSize = 12.5.sp, modifier = Modifier.width(70.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            OverlayChipButton("平行光", lightType == "directional", { lightType = "directional" })
                            OverlayChipButton("聚光", lightType == "spot", { lightType = "spot" })
                            OverlayChipButton("点光", lightType == "point", { lightType = "point" })
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(text = "阴影", color = palette.text, fontSize = 12.5.sp, modifier = Modifier.padding(top = 7.dp))
                        OverlayChipButton("开", manualShadowOn, { manualShadowOn = true })
                        OverlayChipButton("关", !manualShadowOn, { manualShadowOn = false })
                        OverlayChipButton("重置光源", false, {
                            lightType = "directional"
                            manualShadowOn = true
                            lightPos = LabVec(-1.3f, 2.1f, 1.4f)
                        })
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(text = "光源 $lightCoords", color = palette.text2, fontSize = 12.sp)
                }

                Spacer(Modifier.height(10.dp))
                OverlaySliderRow(
                    label = "开窗",
                    value = windowOpen.toFloat(),
                    range = 0f..90f,
                    output = "$windowOpen°",
                    onChange = { windowOpen = it.roundToInt() },
                )
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    OverlayChipButton(
                        text = "台灯 ${if (lampOn) "开" else "关"}",
                        active = lampOn,
                        onClick = { lampOn = !lampOn },
                    )
                    OverlayChipButton("重置视角", false, {
                        cameraYaw = 0f
                        cameraPitch = 0.32f
                        camDist = 6.6f
                        camPanX = 0f
                        camPanY = 0f
                    })
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "左键旋转 · 右键平移 · 滚轮缩放 · 拖动发光小球移动光源",
                    color = palette.text3,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                )
                if (mode == "manual") {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "触屏:单指旋转,双指缩放/平移,拖动发光小球移动光源。",
                        color = palette.text3,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                    )
                }
            }
        }
    }
}

// ---------- 每日早安 ----------

private const val MORNING_KEY = "ihomy:morning:v1"

private val MORNING_CARD_ORDER = listOf("greeting", "date", "todo", "weather")
private val MORNING_CARD_LABELS = mapOf(
    "greeting" to "问候语",
    "date" to "时间与日期",
    "todo" to "今日待办",
    "weather" to "天气与温度",
)
private val MORNING_SIZED_CARDS = setOf("date", "weather", "todo")
private val MORNING_SIZE_OPTIONS = listOf("sm" to "小", "md" to "标准", "lg" to "大")
private val MORNING_SCENE_OPTIONS = listOf(
    "live" to "跟随实况",
    "clear" to "晴",
    "cloud" to "多云",
    "overcast" to "阴天",
    "rain" to "雨",
    "snow" to "雪",
    "fog" to "雾",
    "thunder" to "雷雨",
)
private val MORNING_PERIOD_OPTIONS = listOf(
    "live" to "实况时段",
    "day" to "白天",
    "night" to "夜间",
)

private data class MorningPrefs(
    val enabled: Boolean = true,
    val greeting: String = "",
    val animation: Boolean = true,
    val cards: Map<String, Boolean> = mapOf(
        "greeting" to true,
        "date" to true,
        "todo" to true,
        "weather" to true,
    ),
    val sizes: Map<String, String> = mapOf(
        "date" to "md",
        "weather" to "md",
        "todo" to "md",
    ),
)

private fun parseMorningPrefs(raw: String?): MorningPrefs {
    val obj = parseJsonObject(raw) ?: return MorningPrefs()
    val cardsObj = obj["cards"] as? JsonObject
    val sizesObj = obj["sizes"] as? JsonObject
    val cards = MORNING_CARD_ORDER.associateWith { key ->
        cardsObj?.boolOrNullStrict(key) ?: true
    }
    val sizes = listOf("date", "weather", "todo").associateWith { key ->
        val rawSize = sizesObj?.string(key)
        if (rawSize != null && rawSize in listOf("sm", "md", "lg")) rawSize else "md"
    }
    val greetingPrimitive = obj["greeting"] as? JsonPrimitive
    val greeting = if (greetingPrimitive != null && greetingPrimitive.isString) {
        greetingPrimitive.content.take(60)
    } else {
        ""
    }
    return MorningPrefs(
        enabled = obj.boolOrNullStrict("enabled") ?: true,
        greeting = greeting,
        animation = obj.boolOrNullStrict("animation") ?: true,
        cards = cards,
        sizes = sizes,
    )
}

private fun morningPrefsToJson(prefs: MorningPrefs): JsonObject = buildJsonObject {
    put("enabled", prefs.enabled)
    put("greeting", prefs.greeting)
    put("animation", prefs.animation)
    put("cards", buildJsonObject {
        MORNING_CARD_ORDER.forEach { key -> put(key, prefs.cards[key] ?: true) }
    })
    put("sizes", buildJsonObject {
        listOf("date", "weather", "todo").forEach { key -> put(key, prefs.sizes[key] ?: "md") }
    })
}

@Composable
private fun MorningSettingsCard(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val sp = remember(context) { settingsPrefs(context) }
    var prefs by remember { mutableStateOf(parseMorningPrefs(sp.getString(MORNING_KEY, null))) }
    var editorVisible by remember { mutableStateOf(false) }
    var sceneCondition by remember { mutableStateOf("live") }
    var scenePeriod by remember { mutableStateOf("live") }
    var previewOpen by remember { mutableStateOf(false) }
    var previewCondition by remember { mutableStateOf("live") }
    var previewPeriod by remember { mutableStateOf("live") }

    val save: (MorningPrefs) -> Unit = { next ->
        val normalized = parseMorningPrefs(morningPrefsToJson(next).toString())
        prefs = normalized
        sp.edit().putString(MORNING_KEY, morningPrefsToJson(normalized).toString()).apply()
    }

    SettingsCard(title = "每日早安", modifier = modifier) {
        WebSwitchRow(
            label = "显示每日早安",
            checked = prefs.enabled,
            onCheckedChange = { save(prefs.copy(enabled = it)) },
        )
        Spacer(Modifier.height(4.dp))
        HintText("关闭后不再自动出现,仍可在这里预览。")
        if (prefs.enabled) {
            Spacer(Modifier.height(12.dp))
            EpButton(
                text = "编辑早安页内容",
                onClick = { editorVisible = true },
            )
        }
    }

    if (editorVisible) {
        EpDialog(
            title = "编辑早安页",
            onDismiss = { editorVisible = false },
            width = 520.dp,
        ) {
            EpField("问候语") {
                EpInput(
                    value = prefs.greeting,
                    onValueChange = { raw -> save(prefs.copy(greeting = raw.take(60))) },
                    placeholder = "留空则按时间自动问候",
                    maxLength = 60,
                    clearable = true,
                )
            }
            EpField("显示内容") {
                Column(Modifier.fillMaxWidth()) {
                    MORNING_CARD_ORDER.forEachIndexed { index, card ->
                        if (index > 0) SolidDivider()
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            CheckRow(
                                label = MORNING_CARD_LABELS[card] ?: card,
                                checked = prefs.cards[card] ?: true,
                                onCheckedChange = { checked ->
                                    save(prefs.copy(cards = prefs.cards + (card to checked)))
                                },
                                modifier = Modifier.weight(1f),
                            )
                            if (card in MORNING_SIZED_CARDS) {
                                SegmentedOptions(
                                    options = MORNING_SIZE_OPTIONS,
                                    value = prefs.sizes[card] ?: "md",
                                    onSelect = { size ->
                                        save(prefs.copy(sizes = prefs.sizes + (card to size)))
                                    },
                                    enabled = prefs.cards[card] ?: true,
                                    compact = true,
                                )
                            }
                        }
                    }
                }
            }
            WebSwitchRow(
                label = "天气动效",
                checked = prefs.animation,
                onCheckedChange = { save(prefs.copy(animation = it)) },
            )
            Spacer(Modifier.height(10.dp))
            EpField("预览场景") {
                Column(Modifier.fillMaxWidth()) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SettingsSelect(
                            value = sceneCondition,
                            options = MORNING_SCENE_OPTIONS,
                            onSelect = { sceneCondition = it },
                            modifier = Modifier.width(150.dp),
                        )
                        SegmentedOptions(
                            options = MORNING_PERIOD_OPTIONS,
                            value = scenePeriod,
                            onSelect = { scenePeriod = it },
                            compact = true,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        EpButton(
                            text = "预览早安页",
                            onClick = {
                                save(prefs)
                                previewCondition = sceneCondition
                                previewPeriod = scenePeriod
                                editorVisible = false
                                previewOpen = true
                            },
                            kind = EpButtonKind.Primary,
                            plain = true,
                        )
                        Box(Modifier.weight(1f)) {
                            HintText("立即展示一次,不占用今天的首屏。")
                        }
                    }
                }
            }
        }
    }

    if (previewOpen) {
        MorningPreviewOverlay(
            env = LocalEnvironment.current,
            prefs = prefs,
            sceneCondition = previewCondition,
            scenePeriod = previewPeriod,
            onDismiss = { previewOpen = false },
        )
    }
}

// ---------- 每日早安预览(对应 web components/morning/MorningOverlay.vue) ----------

private val MORNING_WEEK_LABELS = listOf("周日", "周一", "周二", "周三", "周四", "周五", "周六")

private fun morningSceneLabel(scene: String): String = when (scene) {
    "cloud" -> "多云"
    "overcast" -> "阴天"
    "rain" -> "雨"
    "snow" -> "雪"
    "fog" -> "雾"
    "thunder" -> "雷雨"
    else -> "晴"
}

private fun morningWeatherCondition(detail: WeatherDetail?): String {
    val icon = detail?.nowFull?.icon ?: detail?.now?.iconCode ?: ""
    if (icon == "104") return "overcast"
    if (icon == "150") return "clear"
    if (icon == "302" || icon == "303" || icon == "304") return "thunder"
    val condition = (detail?.now?.condition ?: "").lowercase(Locale.US)
    if (condition in listOf("clear", "cloud", "overcast", "rain", "snow", "fog", "thunder")) return condition
    val text = detail?.now?.text ?: detail?.nowFull?.text ?: ""
    return when {
        "雷" in text -> "thunder"
        "雨" in text -> "rain"
        "雪" in text || "冰雹" in text -> "snow"
        "雾" in text || "霾" in text || "沙" in text || "尘" in text -> "fog"
        "阴" in text -> "overcast"
        "云" in text -> "cloud"
        else -> "clear"
    }
}

private suspend fun fetchWeatherDetail(env: AppEnvironment): WeatherDetail? = try {
    if (env.session.isLoggedIn) {
        env.api.get<WeatherDetail>("/public/weather/detail")
    } else {
        decodeEnvelopeData<WeatherDetail>(env.http.get("/public/weather/detail"))
    }
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    null
}

private suspend fun fetchPublicHome(env: AppEnvironment): PublicHome? = try {
    if (env.session.isLoggedIn) {
        env.api.get<PublicHome>("/public/home")
    } else {
        decodeEnvelopeData<PublicHome>(env.http.get("/public/home"))
    }
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    null
}

private data class PreviewTodoRow(
    val key: String,
    val id: Long,
    val kind: String,
    val title: String,
    val time: String,
    val overdueDays: Int,
    val undated: Boolean,
    val sourceKind: String = "",
)

private fun buildPreviewTodoRows(today: TodayResponse?): List<PreviewTodoRow> {
    val rows = ArrayList<PreviewTodoRow>()
    today?.plans?.forEach { plan ->
        rows += PreviewTodoRow(
            key = "p${plan.id}",
            id = plan.id,
            kind = "plan",
            title = plan.title,
            time = timeOf(plan.remindTime),
            overdueDays = if (plan.overdue) plan.overdueDays else 0,
            undated = false,
        )
    }
    today?.reminders?.forEach { reminder ->
        rows += PreviewTodoRow(
            key = "r${reminder.id}",
            id = reminder.id,
            kind = "reminder",
            title = reminder.title,
            time = timeOf(reminder.remindTime),
            overdueDays = 0,
            undated = false,
        )
    }
    today?.undated?.forEach { undated ->
        val task = undated.kind == "PLAN_TASK"
        rows += PreviewTodoRow(
            key = (if (task) "ut" else "up") + undated.id,
            id = undated.id,
            kind = if (task) "task" else "plan",
            title = undated.title,
            time = "",
            overdueDays = 0,
            undated = true,
            sourceKind = if (task) "PLAN_TASK" else "",
        )
    }
    rows.sortWith { a, b ->
        when {
            a.time != b.time -> {
                if (a.time.isEmpty()) 1
                else if (b.time.isEmpty()) -1
                else if (a.time < b.time) -1 else 1
            }
            a.kind != b.kind -> if (a.kind == "plan") -1 else 1
            else -> a.id.compareTo(b.id)
        }
    }
    return rows
}

@Composable
private fun FullscreenOverlay(
    onDismiss: () -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(modifier = Modifier.fillMaxSize().background(Color.Black), content = content)
    }
}

@Composable
private fun OverlayPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
) {
    val shape = RoundedCornerShape(999.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(if (primary) Color(0xFFE9A84E) else Color.White.copy(alpha = 0.14f))
            .border(1.dp, if (primary) Color.Transparent else Color.White.copy(alpha = 0.24f), shape)
            .epClickable { onClick() }
            .padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (primary) Color(0xFF221A10) else Color.White,
            fontSize = 14.sp,
            fontWeight = if (primary) FontWeight.SemiBold else FontWeight.Medium,
        )
    }
}

@Composable
private fun OverlayCloseButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.12f))
            .epClickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(text = "✕", color = Color.White.copy(alpha = 0.9f), fontSize = 16.sp)
    }
}

@Composable
private fun MorningSceneCanvas(
    condition: String,
    night: Boolean,
    animated: Boolean,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "morning-scene")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 7000, easing = LinearEasing)),
        label = "morning-phase",
    )
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val cond = condition.lowercase(Locale.US)
        val top = when {
            night && cond == "clear" -> Color(0xFF0A1530)
            night -> Color(0xFF101827)
            cond == "clear" -> Color(0xFF4D8DB9)
            cond == "cloud" -> Color(0xFF4C7694)
            cond == "overcast" -> Color(0xFF667784)
            cond == "rain" || cond == "thunder" -> Color(0xFF344A5E)
            cond == "snow" -> Color(0xFF7C8FA2)
            cond == "fog" -> Color(0xFF7F8B91)
            else -> Color(0xFF3E7395)
        }
        val bottom = when {
            night -> Color(0xFF0A1018)
            cond == "clear" -> Color(0xFF7A9B9A)
            cond == "snow" -> Color(0xFFAEBCC7)
            else -> Color(0xFF4B6260)
        }
        drawRect(Brush.verticalGradient(listOf(top, bottom)), size = size)

        // 太阳或月亮
        if (cond == "clear" || cond == "cloud" || cond == "fog") {
            val cx = if (cond == "fog") w * 0.74f else w * (0.78f - (phase - 0.5f) * 0.02f)
            val cy = h * 0.2f
            val core = if (night) Color(0xFFDCE4F2) else if (cond == "fog") Color(0x88E8E0D2) else Color(0xFFFFE9B8)
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(core.copy(alpha = 0.42f), core.copy(alpha = 0f)),
                    center = Offset(cx, cy),
                    radius = max(w, h) * 0.28f,
                ),
                radius = max(w, h) * 0.28f,
                center = Offset(cx, cy),
            )
            drawCircle(color = core, radius = if (night) 26.dp.toPx() else 34.dp.toPx(), center = Offset(cx, cy))
        }

        // 云层:几团半透明圆,按相位缓慢横移
        val cloudAlpha = when (cond) {
            "overcast" -> 0.62f
            "rain", "thunder" -> 0.5f
            "cloud" -> 0.42f
            "snow", "fog" -> 0.3f
            else -> 0.12f
        }
        if (cloudAlpha > 0.15f) {
            val drift = if (animated) phase * 40.dp.toPx() else 0f
            for (i in 0..5) {
                val bx = ((i * 0.21f + 0.05f) * w - drift) % (w * 1.2f)
                val by = h * (0.16f + (i % 3) * 0.09f)
                val r = (48 + (i % 3) * 20).dp.toPx()
                drawCircle(color = Color.White.copy(alpha = cloudAlpha), radius = r, center = Offset(bx, by))
                drawCircle(color = Color.White.copy(alpha = cloudAlpha * 0.85f), radius = r * 0.78f, center = Offset(bx + r * 0.9f, by + r * 0.12f))
                drawCircle(color = Color.White.copy(alpha = cloudAlpha * 0.7f), radius = r * 0.64f, center = Offset(bx - r * 0.8f, by + r * 0.2f))
            }
        }

        // 雨丝
        if (cond == "rain" || cond == "thunder") {
            val drop = Color(0xFFC9E4FF)
            for (i in 0..70) {
                val seed = i * 12.9898f
                val bx = (sin(seed) * 0.5f + 0.5f) * w
                val speed = 0.55f + (i % 5) * 0.08f
                val t = ((phase * speed + (i % 7) * 0.13f) % 1f)
                val y = t * h
                val len = (16 + (i % 4) * 5).dp.toPx()
                drawLine(
                    color = drop.copy(alpha = 0.38f),
                    start = Offset(bx, y),
                    end = Offset(bx - len * 0.28f, y + len),
                    strokeWidth = 1.4.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
        }

        // 雪粒
        if (cond == "snow") {
            for (i in 0..55) {
                val seed = i * 7.13f
                val bx = (sin(seed) * 0.5f + 0.5f) * w + if (animated) sin(phase * 6.28f + i) * 10.dp.toPx() else 0f
                val y = ((phase * (0.25f + (i % 4) * 0.06f) + (i % 9) * 0.11f) % 1f) * h
                drawCircle(
                    color = Color.White.copy(alpha = 0.72f),
                    radius = (1.2f + (i % 3) * 0.8f).dp.toPx(),
                    center = Offset(bx, y),
                )
            }
        }

        // 雾带
        if (cond == "fog") {
            val shift = if (animated) phase * 50.dp.toPx() else 0f
            for (i in 0..4) {
                val y = h * (0.42f + i * 0.11f)
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.12f),
                    topLeft = Offset(-shift + (i % 2) * 30.dp.toPx(), y),
                    size = Size(w * 1.15f, 34.dp.toPx()),
                    cornerRadius = CornerRadius(18.dp.toPx()),
                )
            }
        }

        // 雷雨闪白
        if (cond == "thunder") {
            val flash = planPhaseFlash(phase)
            if (flash > 0f) {
                drawRect(color = Color.White.copy(alpha = flash * 0.28f), size = size)
            }
        }
    }
}

private fun planPhaseFlash(phase: Float): Float {
    val cycle = (phase * 3f) % 1f
    return when {
        cycle < 0.06f -> (0.06f - cycle) / 0.06f * 0.9f
        cycle > 0.11f && cycle < 0.15f -> (0.15f - cycle) / 0.04f * 0.5f
        else -> 0f
    }
}

@Composable
private fun MorningPreviewOverlay(
    env: AppEnvironment,
    prefs: MorningPrefs,
    sceneCondition: String,
    scenePeriod: String,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val device = LocalDeviceLayout.current
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var detail by remember { mutableStateOf<WeatherDetail?>(null) }
    var familyName by remember { mutableStateOf("") }
    var rows by remember { mutableStateOf<List<PreviewTodoRow>>(emptyList()) }
    var doneKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    var toggling by remember { mutableStateOf(false) }
    var todoError by remember { mutableStateOf(false) }

    val loadTodos: suspend () -> Unit = {
        if (!env.session.isLoggedIn) {
            rows = emptyList()
            todoError = false
        } else {
            try {
                val today = env.api.get<TodayResponse>("/plan/today")
                rows = buildPreviewTodoRows(today)
                todoError = false
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                rows = emptyList()
                todoError = true
            }
        }
    }

    LaunchedEffect(Unit) {
        nowMs = System.currentTimeMillis()
        detail = fetchWeatherDetail(env)
        familyName = fetchPublicHome(env)?.family?.name.orEmpty()
        loadTodos()
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            nowMs = System.currentTimeMillis()
        }
    }

    val cal = remember(nowMs) {
        Calendar.getInstance().apply { timeInMillis = nowMs }
    }
    val hour = cal.get(Calendar.HOUR_OF_DAY)
    val minute = cal.get(Calendar.MINUTE)
    val timeText = "%02d:%02d".format(Locale.US, hour, minute)
    val dateText = "${cal.get(Calendar.YEAR)} 年 ${cal.get(Calendar.MONTH) + 1} 月 ${cal.get(Calendar.DAY_OF_MONTH)} 日"
    val weekText = MORNING_WEEK_LABELS.getOrElse(cal.get(Calendar.DAY_OF_WEEK) - 1) { "" }
    val todayKey = "%04d-%02d-%02d".format(
        Locale.US,
        cal.get(Calendar.YEAR),
        cal.get(Calendar.MONTH) + 1,
        cal.get(Calendar.DAY_OF_MONTH),
    )

    val condition = morningWeatherCondition(detail)
    val scene = if (sceneCondition == "live") condition else sceneCondition
    val night = when (scenePeriod) {
        "day" -> false
        "night" -> true
        else -> hour < 6 || hour >= 19
    }
    val previewing = sceneCondition != "live"

    val baseGreeting = prefs.greeting.trim().ifEmpty {
        when {
            hour < 5 -> "夜深了"
            hour < 9 -> "早上好"
            hour < 12 -> "上午好"
            hour < 14 -> "中午好"
            hour < 18 -> "下午好"
            hour < 23 -> "晚上好"
            else -> "夜深了"
        }
    }
    val user = env.session.currentUserSnapshot()
    val accountName = user?.nickname?.takeIf { it.isNotBlank() } ?: user?.username.orEmpty()
    val greeting = if (accountName.isNotBlank()) "$baseGreeting,$accountName" else baseGreeting

    val now = detail?.now
    val full = detail?.nowFull
    val tempText = now?.temp?.let { "$it°" } ?: full?.temp?.let { "${it.roundToInt()}°" } ?: "—"
    val weatherMain = now?.text ?: full?.text ?: morningSceneLabel(condition)
    val city = now?.city.orEmpty()
    val windScale = (full?.windScale ?: "").toDoubleOrNull()
    val subParts = ArrayList<String>()
    if (windScale != null && windScale > 0) subParts += "${windScale.roundToInt()} 级风"
    full?.feelsLike?.let { subParts += "体感 ${it.roundToInt()}°" }
    full?.humidity?.let { subParts += "湿度 $it%" }
    val weatherSub = subParts.joinToString(" · ")

    val scale = when (prefs.sizes["date"] ?: "md") { "sm" -> 0.72f; "lg" -> 1.25f; else -> 1f }
    val weatherScale = when (prefs.sizes["weather"] ?: "md") { "sm" -> 0.72f; "lg" -> 1.25f; else -> 1f }
    val todoScale = when (prefs.sizes["todo"] ?: "md") { "sm" -> 0.72f; "lg" -> 1.25f; else -> 1f }
    val compact = device.isPhone
    val rowsWithDone = rows.map { it to (it.key in doneKeys) }
    val visibleRows = rowsWithDone.take(6)
    val moreCount = max(0, rowsWithDone.size - 6)

    val onToggle: (PreviewTodoRow) -> Unit = { row ->
        if (!toggling) {
            val currentlyDone = row.key in doneKeys
            toggling = true
            scope.launch {
                try {
                    when {
                        row.kind == "reminder" -> env.api.post<Unit>(
                            "/reminder/${row.id}/toggle-done",
                            mapOf("date" to todayKey),
                        )
                        row.sourceKind == "PLAN_TASK" -> env.api.put<Unit, Map<String, Int>>(
                            "/plan/task/${row.id}",
                            mapOf("done" to if (currentlyDone) 0 else 1),
                        )
                        else -> env.api.put<Unit, Map<String, String>>(
                            "/plan/${row.id}",
                            mapOf("status" to if (currentlyDone) "ACTIVE" else "DONE"),
                        )
                    }
                    doneKeys = if (currentlyDone) doneKeys - row.key else doneKeys + row.key
                    loadTodos()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    context.toast("没能勾选,请稍后再试")
                } finally {
                    toggling = false
                }
            }
        }
    }

    FullscreenOverlay(onDismiss = onDismiss) {
        MorningSceneCanvas(
            condition = scene,
            night = night,
            animated = prefs.animation,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            modifier = Modifier.fillMaxSize().padding(horizontal = if (compact) 18.dp else 40.dp, vertical = 20.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth()
                    .widthIn(max = 1080.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f)) {
                        if (prefs.cards["greeting"] != false) {
                            Text(
                                text = greeting,
                                color = Color.White,
                                fontSize = if (compact) (30 * 1f).sp else 48.sp,
                                fontWeight = FontWeight.Light,
                                lineHeight = if (compact) 36.sp else 54.sp,
                            )
                            if (familyName.isNotBlank()) {
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = familyName,
                                    color = Color.White.copy(alpha = 0.78f),
                                    fontSize = 14.sp,
                                    letterSpacing = 1.sp,
                                )
                            }
                        }
                        if (previewing) {
                            Spacer(Modifier.height(10.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(Color.White.copy(alpha = 0.14f))
                                    .border(1.dp, Color.White.copy(alpha = 0.32f), RoundedCornerShape(999.dp))
                                    .padding(horizontal = 10.dp, vertical = 3.dp),
                            ) {
                                Text(
                                    text = "预览 · ${morningSceneLabel(scene)}",
                                    color = Color.White.copy(alpha = 0.92f),
                                    fontSize = 12.sp,
                                )
                            }
                        }
                    }
                    OverlayCloseButton(onClick = onDismiss, modifier = Modifier.padding(start = 8.dp))
                }

                Spacer(Modifier.height(if (compact) 26.dp else 54.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    if (prefs.cards["date"] != false) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = timeText,
                                color = Color.White,
                                fontSize = ((if (compact) 58 else 96) * scale).sp,
                                fontWeight = FontWeight.Light,
                                lineHeight = ((if (compact) 58 else 96) * scale * 0.98f).sp,
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "$dateText · $weekText",
                                color = Color.White.copy(alpha = 0.85f),
                                fontSize = ((if (compact) 14 else 19) * scale).sp,
                            )
                        }
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                    if (prefs.cards["weather"] != false) {
                        Column(
                            modifier = Modifier.padding(start = 12.dp),
                            horizontalAlignment = Alignment.End,
                        ) {
                            if (detail != null) {
                                Text(
                                    text = tempText,
                                    color = Color.White,
                                    fontSize = ((if (compact) 42 else 68) * weatherScale).sp,
                                    fontWeight = FontWeight.Light,
                                    lineHeight = ((if (compact) 44 else 72) * weatherScale).sp,
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = if (city.isNotBlank()) "$weatherMain · $city" else weatherMain,
                                    color = Color.White.copy(alpha = 0.92f),
                                    fontSize = ((if (compact) 15 else 20) * weatherScale).sp,
                                    textAlign = TextAlign.End,
                                )
                                if (weatherSub.isNotBlank()) {
                                    Spacer(Modifier.height(5.dp))
                                    Text(
                                        text = weatherSub,
                                        color = Color.White.copy(alpha = 0.72f),
                                        fontSize = ((if (compact) 12.5f else 15f) * weatherScale).sp,
                                        textAlign = TextAlign.End,
                                    )
                                }
                            } else {
                                Text(
                                    text = "天气暂不可用",
                                    color = Color.White.copy(alpha = 0.9f),
                                    fontSize = 16.sp,
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(if (compact) 22.dp else 36.dp))

                if (prefs.cards["todo"] != false) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 720.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0x57101A28))
                            .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(14.dp))
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                    ) {
                        Text(
                            text = "今日待办",
                            color = Color.White.copy(alpha = 0.72f),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 1.sp,
                        )
                        Spacer(Modifier.height(4.dp))
                        if (visibleRows.isNotEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 300.dp)
                                    .verticalScroll(rememberScrollState()),
                            ) {
                                visibleRows.forEach { (row, done) ->
                                    val canToggle = row.kind == "reminder" || row.undated
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .then(
                                                if (canToggle) Modifier.epClickable(enabled = !toggling) { onToggle(row) }
                                                else Modifier,
                                            )
                                            .padding(vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        if (canToggle) {
                                            Box(
                                                modifier = Modifier
                                                    .size(18.dp)
                                                    .clip(RoundedCornerShape(5.dp))
                                                    .background(if (done) Color(0xFFE9A84E) else Color.White.copy(alpha = 0.1f))
                                                    .border(1.dp, if (done) Color(0xFFE9A84E) else Color.White.copy(alpha = 0.55f), RoundedCornerShape(5.dp)),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                if (done) {
                                                    EpGlyphIcon(
                                                        glyph = EpGlyph.Check,
                                                        tint = Color(0xFF221A10),
                                                        size = 12.dp,
                                                    )
                                                }
                                            }
                                        } else {
                                            Box(
                                                modifier = Modifier.size(6.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.5f)),
                                            )
                                        }
                                        Text(
                                            text = row.title,
                                            color = if (done) Color.White.copy(alpha = 0.55f) else Color.White,
                                            fontSize = (15 * todoScale).sp,
                                            textDecoration = if (done) androidx.compose.ui.text.style.TextDecoration.LineThrough else null,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        val meta = when {
                                            row.time.isNotBlank() -> row.time
                                            row.kind == "plan" -> "计划"
                                            else -> ""
                                        }
                                        if (meta.isNotBlank()) {
                                            Text(
                                                text = meta,
                                                color = Color.White.copy(alpha = 0.62f),
                                                fontSize = 12.sp,
                                            )
                                        }
                                    }
                                }
                            }
                            if (moreCount > 0) {
                                Text(
                                    text = "还有 $moreCount 项",
                                    color = Color.White.copy(alpha = 0.62f),
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(top = 4.dp),
                                )
                            }
                        } else if (todoError) {
                            Text(text = "加载失败", color = Color.White.copy(alpha = 0.72f), fontSize = 14.sp)
                        } else {
                            Text(
                                text = "今天没有安排,享受清闲。",
                                color = Color.White.copy(alpha = 0.72f),
                                fontSize = 14.sp,
                                modifier = Modifier.padding(vertical = 6.dp),
                            )
                        }
                    }
                }

                Spacer(Modifier.height(28.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OverlayPillButton(text = "开始今天", onClick = onDismiss, primary = true)
                    OverlayPillButton(
                        text = "查看今日日程",
                        onClick = {
                            onDismiss()
                            context.toast("请从首页进入日程查看今日安排")
                        },
                    )
                }
                Spacer(Modifier.height(20.dp))
            }
        }
    }
}

// ---------- 屏保 ----------

private const val SCREENSAVER_KEY = "ihomy:screensaver:v1"

private val SS_BG_OPTIONS = listOf(
    "DEFAULT" to "默认",
    "BLACK" to "纯黑",
    "WEATHER" to "天气图",
    "IMAGE" to "我的图片",
)
private val SS_BG_IDS = SS_BG_OPTIONS.map { it.first }.toSet()

private val SS_BG_HINTS = mapOf(
    "DEFAULT" to "进入屏保先展示天气场景和信息卡片，半小时后关灯压暗、保留窗外天气。22:00 至次日 07:00 纯黑休息，唤醒时逐渐亮起。",
    "BLACK" to "整屏只留黑色,最省电也最不容易烧屏;勾选的卡片仍可显示。",
    "WEATHER" to "用今天的天气 AI 生图铺满全屏;还没有生成时先显示纯黑。",
    "IMAGE" to "内置氛围色或自己上传的照片,浓度可调。",
)

private val SS_CARD_ORDER = listOf("clock", "todo", "schedule", "anni", "photos")
private val SS_CARD_LABELS = mapOf(
    "clock" to "时间与天气",
    "todo" to "今日待办",
    "schedule" to "未来日程",
    "anni" to "纪念日",
    "photos" to "家庭照片",
)

private data class ScreensaverPrefs(
    val enabled: Boolean = true,
    val idleMinutes: Int = 5,
    val bg: String = "DEFAULT",
    val image: BgImagePrefs = BgImagePrefs(preset = "amber"),
    val cards: Map<String, Boolean> = SS_CARD_ORDER.associateWith { true },
)

private fun parseScreensaverPrefs(raw: String?): ScreensaverPrefs {
    val obj = parseJsonObject(raw) ?: return ScreensaverPrefs()
    val idleRaw = obj.doubleOrNull("idleMinutes")
    val idle = if (idleRaw != null && idleRaw.isFinite()) {
        idleRaw.roundToInt().coerceIn(1, 30)
    } else {
        5
    }
    val cardsObj = obj["cards"] as? JsonObject
    val boardObj = obj["board"] as? JsonObject
    val cards = SS_CARD_ORDER.associateWith { key ->
        cardsObj?.boolOrNullStrict(key) ?: boardObj?.boolOrNullStrict(key) ?: true
    }
    val bgRaw = obj.string("bg")
    val legacyMode = (obj["mode"] as? JsonPrimitive)?.takeIf { it.isString } != null && bgRaw.isNullOrEmpty()
    val bg = if (bgRaw != null && bgRaw in SS_BG_IDS) {
        bgRaw
    } else if (legacyMode) {
        "IMAGE"
    } else {
        "DEFAULT"
    }
    return ScreensaverPrefs(
        enabled = obj.boolOrNullStrict("enabled") ?: true,
        idleMinutes = idle,
        bg = bg,
        image = normalizeBgImage(obj["image"], defaultPreset = "amber"),
        cards = cards,
    )
}

private fun screensaverPrefsToJson(prefs: ScreensaverPrefs): JsonObject = buildJsonObject {
    put("enabled", prefs.enabled)
    put("idleMinutes", prefs.idleMinutes)
    put("bg", prefs.bg)
    put("image", buildJsonObject {
        put("pick", prefs.image.pick)
        put("preset", prefs.image.preset)
        put("url", prefs.image.url)
        put("opacity", prefs.image.opacity)
    })
    put("cards", buildJsonObject {
        SS_CARD_ORDER.forEach { key -> put(key, prefs.cards[key] ?: true) }
    })
}

@Composable
private fun ScreensaverSettingsCard(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    val sp = remember(context) { settingsPrefs(context) }
    var prefs by remember { mutableStateOf(parseScreensaverPrefs(sp.getString(SCREENSAVER_KEY, null))) }
    var idleText by remember { mutableStateOf(prefs.idleMinutes.toString()) }
    var previewOpen by remember { mutableStateOf(false) }

    val save: (ScreensaverPrefs) -> Unit = { next ->
        val normalized = parseScreensaverPrefs(screensaverPrefsToJson(next).toString())
        prefs = normalized
        sp.edit().putString(SCREENSAVER_KEY, screensaverPrefsToJson(normalized).toString()).apply()
    }

    SettingsCard(title = "屏保", modifier = modifier) {
        LeadText("长时间不碰屏幕时自动全屏展示:背景可选纯黑(防烧屏)、天气图或自己的照片,再叠加需要的卡片。轻点任意处即可回到原来的页面。")
        Spacer(Modifier.height(12.dp))
        WebSwitchRow(
            label = "开启屏保",
            checked = prefs.enabled,
            onCheckedChange = { save(prefs.copy(enabled = it)) },
        )
        Spacer(Modifier.height(4.dp))
        HintText("关闭后不会再自动进入屏保。")
        Spacer(Modifier.height(8.dp))
        EpField("多久不动后进入") {
            Column(Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    NumberInputBox(
                        value = idleText,
                        onValueChange = { raw ->
                            val digits = raw.filter { it in '0'..'9' }
                            if (digits.isEmpty()) {
                                idleText = ""
                            } else {
                                val number = digits.toIntOrNull()?.coerceIn(1, 30) ?: 5
                                idleText = number.toString()
                                save(prefs.copy(idleMinutes = number))
                            }
                        },
                        enabled = prefs.enabled,
                        min = 1,
                        description = "多久不动后进入",
                    )
                    Text(text = "分钟", color = palette.text2, fontSize = 13.sp)
                }
                Spacer(Modifier.height(8.dp))
                HintText("这段时间内没有任何触摸、按键或鼠标移动才会进入屏保。")
            }
        }
        EpField("背景") {
            Column(Modifier.fillMaxWidth()) {
                SegmentedOptions(
                    options = SS_BG_OPTIONS,
                    value = prefs.bg,
                    onSelect = { save(prefs.copy(bg = it)) },
                    enabled = prefs.enabled,
                    compact = true,
                )
                Spacer(Modifier.height(8.dp))
                HintText(SS_BG_HINTS[prefs.bg] ?: SS_BG_HINTS.getValue("DEFAULT"))
            }
        }
        if (prefs.bg == "IMAGE") {
            BackgroundImagePicker(
                model = prefs.image,
                onPatch = { patch ->
                    save(prefs.copy(image = applyBgPatch(prefs.image, patch)))
                },
                showOpacity = true,
                showPhoto = true,
                customTile = false,
                presetsLabel = "内置氛围",
            )
        }
        EpField("信息卡片") {
            Column(Modifier.fillMaxWidth()) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    SS_CARD_ORDER.forEach { key ->
                        CheckRow(
                            label = SS_CARD_LABELS[key] ?: key,
                            checked = prefs.cards[key] ?: true,
                            onCheckedChange = { checked ->
                                save(prefs.copy(cards = prefs.cards + (key to checked)))
                            },
                            enabled = prefs.enabled,
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                HintText("只显示勾选的卡片;没有内容的会自动隐藏,全部不勾就只剩背景。")
            }
        }
        EpButton(
            text = "预览屏保",
            onClick = {
                save(prefs)
                previewOpen = true
            },
        )
        Spacer(Modifier.height(8.dp))
        HintText("立即全屏展示一次,轻点即可退出。")
    }

    if (previewOpen) {
        ScreensaverPreviewOverlay(
            env = LocalEnvironment.current,
            prefs = prefs,
            onDismiss = { previewOpen = false },
        )
    }
}

// ---------- 屏保预览(对应 web components/screensaver/ScreensaverOverlay.vue) ----------

private data class ScreensaverPhoto(val id: Long, val url: String)
private data class ScreensaverEvent(val label: String, val date: String, val days: Int?)
private data class ScreensaverItem(
    val key: String,
    val kind: String,
    val date: String,
    val time: String,
    val title: String,
)

private var ssCacheAt = 0L
private var ssCachePhotos: List<ScreensaverPhoto> = emptyList()
private var ssCacheFamilyName = ""
private var ssCacheEvents: List<ScreensaverEvent> = emptyList()
private var ssCacheSchedule: List<ScreensaverItem> = emptyList()

private fun screensaverKindLabel(kind: String): String = when (kind.uppercase(Locale.US)) {
    "ANNIVERSARY" -> "纪念日"
    "REMINDER" -> "提醒"
    "PLAN" -> "计划"
    "PLAN_TASK" -> "计划事项"
    "LOAN" -> "还款日"
    "FINANCE" -> "理财到期"
    "ITEM_EXPIRY" -> "食材到期"
    else -> "提醒"
}

private fun parseScreensaverSchedule(element: JsonElement?): List<ScreensaverItem> {
    val array: JsonArray = when (element) {
        is JsonArray -> element
        is JsonObject -> (element["items"] as? JsonArray) ?: (element["list"] as? JsonArray) ?: JsonArray(emptyList())
        else -> JsonArray(emptyList())
    }
    return array.mapNotNull { it as? JsonObject }.map { obj ->
        val kind = obj.string("kind") ?: obj.string("type") ?: "REMINDER"
        val id = obj.longOrNull("id") ?: 0L
        val date = obj.string("date").orEmpty()
        val time = obj.string("time").orEmpty().take(5)
        val title = obj.string("title") ?: obj.string("name").orEmpty()
        val key = obj.string("itemKey")?.takeIf { it.isNotBlank() } ?: "$kind:$id:$date"
        ScreensaverItem(key = key, kind = kind, date = date, time = time, title = title)
    }
}

private suspend fun fetchScreensaverSchedule(env: AppEnvironment): List<ScreensaverItem> {
    if (!env.session.isLoggedIn) return emptyList()
    return try {
        val element = env.api.get<JsonElement>("/schedule/upcoming", mapOf("days" to "7"))
        parseScreensaverSchedule(element)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        emptyList()
    }
}

private fun parseDateParts(date: String): Triple<Int, Int, Int>? {
    val parts = date.split('-').mapNotNull { it.toIntOrNull() }
    if (parts.size < 3) return null
    return Triple(parts[0], parts[1], parts[2])
}

private fun screensaverDayLabel(date: String, today: Calendar): String {
    if (date.isBlank()) return ""
    val parts = parseDateParts(date) ?: return date
    val target = Calendar.getInstance().apply {
        set(parts.first, parts.second - 1, parts.third, 0, 0, 0)
        set(Calendar.MILLISECOND, 0)
    }
    val base = Calendar.getInstance().apply {
        timeInMillis = today.timeInMillis
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    val diff = ((target.timeInMillis - base.timeInMillis) / 86_400_000L).toDouble()
    val days = kotlin.math.round(diff).toInt()
    return when (days) {
        0 -> "今天"
        1 -> "明天"
        else -> "${parts.second}/${parts.third}"
    }
}

private fun screensaverDaysUntil(date: String, today: Calendar): Int? {
    val parts = parseDateParts(date) ?: return null
    val target = Calendar.getInstance().apply {
        set(parts.first, parts.second - 1, parts.third, 0, 0, 0)
        set(Calendar.MILLISECOND, 0)
    }
    val base = Calendar.getInstance().apply {
        timeInMillis = today.timeInMillis
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    return kotlin.math.round(((target.timeInMillis - base.timeInMillis) / 86_400_000L).toDouble()).toInt()
}

private fun screensaverDefaultPhase(startedAt: Long, now: Calendar): String {
    val hour = now.get(Calendar.HOUR_OF_DAY)
    if (hour < 7 || hour >= 22) return "black"
    val nowMs = now.timeInMillis
    val morning = Calendar.getInstance().apply {
        timeInMillis = nowMs
        set(Calendar.HOUR_OF_DAY, 7)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    if (morning.timeInMillis > nowMs) morning.add(Calendar.DAY_OF_YEAR, -1)
    val dimAt = max(startedAt, morning.timeInMillis) + 30 * 60_000L
    return if (nowMs < dimAt) "cards" else "dim"
}

@Composable
private fun ScreensaverCardBox(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0x990A1018))
            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        content = content,
    )
}

@Composable
private fun ScreensaverRow(label: String, title: String, source: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            color = Color.White.copy(alpha = 0.68f),
            fontSize = 12.sp,
            maxLines = 1,
            modifier = Modifier.width(54.dp),
        )
        Text(
            text = title,
            color = Color.White,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (source.isNotBlank()) {
            Text(
                text = source,
                color = Color.White.copy(alpha = 0.58f),
                fontSize = 11.sp,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun ScreensaverPreviewOverlay(
    env: AppEnvironment,
    prefs: ScreensaverPrefs,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    val startedAt = remember { System.currentTimeMillis() }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var shiftStep by remember { mutableStateOf(0) }
    var waking by remember { mutableStateOf(false) }
    var detail by remember { mutableStateOf<WeatherDetail?>(null) }
    var photos by remember { mutableStateOf<List<ScreensaverPhoto>>(emptyList()) }
    var familyName by remember { mutableStateOf("") }
    var events by remember { mutableStateOf<List<ScreensaverEvent>>(emptyList()) }
    var scheduleItems by remember { mutableStateOf<List<ScreensaverItem>>(emptyList()) }
    var photoIndex by remember { mutableStateOf(0) }

    LaunchedEffect(Unit) {
        nowMs = System.currentTimeMillis()
        if (!env.session.isLoggedIn) return@LaunchedEffect
        val now = System.currentTimeMillis()
        if (ssCacheAt != 0L && now - ssCacheAt < 5 * 60_000L) {
            photos = ssCachePhotos
            familyName = ssCacheFamilyName
            events = ssCacheEvents
            scheduleItems = ssCacheSchedule
            photoIndex = 0
            return@LaunchedEffect
        }
        val home = fetchPublicHome(env)
        val upcoming = fetchScreensaverSchedule(env)
        val cal = Calendar.getInstance()
        val homePhotos = home?.photos?.filter { it.url.isNotBlank() }.orEmpty().map { ScreensaverPhoto(it.id, it.url) }
        val homeEvents = home?.stats?.upcomingEvents.orEmpty()
        val mappedEvents = if (homeEvents.isNotEmpty()) {
            homeEvents.map { ScreensaverEvent(it.label, it.date.orEmpty(), it.days) }
        } else {
            upcoming.filter { it.kind.equals("ANNIVERSARY", ignoreCase = true) }.map {
                ScreensaverEvent(it.title, it.date, screensaverDaysUntil(it.date, cal))
            }
        }
        ssCacheAt = now
        ssCachePhotos = homePhotos
        ssCacheFamilyName = home?.family?.name.orEmpty()
        ssCacheEvents = mappedEvents
        ssCacheSchedule = upcoming
        photos = homePhotos
        familyName = home?.family?.name.orEmpty()
        events = mappedEvents
        scheduleItems = upcoming
        photoIndex = 0
    }

    LaunchedEffect(Unit) {
        detail = fetchWeatherDetail(env)
    }

    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            nowMs = System.currentTimeMillis()
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            shiftStep += 1
        }
    }

    LaunchedEffect(photos.size) {
        if (photos.size >= 2) {
            while (true) {
                delay(8000)
                photoIndex = (photoIndex + 1) % photos.size
            }
        }
    }

    LaunchedEffect(waking) {
        if (waking) {
            delay(2400)
            onDismiss()
        }
    }

    val wake = {
        if (!waking) {
            if (prefs.bg == "DEFAULT") waking = true else onDismiss()
        }
    }

    val now = remember(nowMs) { Calendar.getInstance().apply { timeInMillis = nowMs } }
    val timeText = "%02d:%02d".format(Locale.US, now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE))
    val dateText = "${now.get(Calendar.MONTH) + 1} 月 ${now.get(Calendar.DAY_OF_MONTH)} 日"
    val weekText = MORNING_WEEK_LABELS.getOrElse(now.get(Calendar.DAY_OF_WEEK) - 1) { "" }
    val todayKey = "%04d-%02d-%02d".format(
        Locale.US,
        now.get(Calendar.YEAR),
        now.get(Calendar.MONTH) + 1,
        now.get(Calendar.DAY_OF_MONTH),
    )
    val phase = if (prefs.bg == "DEFAULT") screensaverDefaultPhase(startedAt, now) else "classic"
    val showCards = phase == "classic" || phase == "cards"
    val condition = morningWeatherCondition(detail)
    val night = now.get(Calendar.HOUR_OF_DAY) < 6 || now.get(Calendar.HOUR_OF_DAY) >= 19

    val mappedItems = scheduleItems.filter { it.title.isNotBlank() }.map { item ->
        ScreensaverItem(
            key = item.key,
            kind = item.kind,
            date = item.date,
            time = item.time,
            title = item.title,
        )
    }
    val todayTodos = mappedItems.filter { it.date.isNotBlank() && it.date == todayKey }
    val agendaItems = mappedItems.filter { it.date != todayKey }
    val currentPhoto = photos.getOrNull(photoIndex)
    val weather = detail?.now
    val topWarning = detail?.warning?.firstOrNull()
    val warningColor = when (topWarning?.severity?.lowercase(Locale.US)) {
        "extreme" -> Color(0xFFB42318)
        "severe" -> Color(0xFFE5484D)
        "moderate" -> Color(0xFFF59E0B)
        "minor" -> Color(0xFF3B82F6)
        else -> Color(0xFFF59E0B)
    }

    val hasContent = (prefs.cards["clock"] != false && (timeText.isNotBlank() || weather != null)) ||
        (prefs.cards["todo"] != false && todayTodos.isNotEmpty()) ||
        (prefs.cards["schedule"] != false && agendaItems.isNotEmpty()) ||
        (prefs.cards["anni"] != false && events.isNotEmpty()) ||
        (prefs.cards["photos"] != false && currentPhoto != null)

    val shiftX = ((shiftStep * 7) % 17) - 8
    val shiftY = ((shiftStep * 5) % 13) - 6
    val wakeAlpha by animateFloatAsState(targetValue = if (waking) 0f else 1f, animationSpec = tween(2400), label = "ss-wake")

    FullscreenOverlay(onDismiss = { wake() }) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .alpha(wakeAlpha)
                .epClickable { wake() },
        ) {
            val isDefaultCards = prefs.bg == "DEFAULT" && phase == "cards"
            val isDefaultDim = prefs.bg == "DEFAULT" && phase == "dim"
            val imageBg = prefs.bg == "IMAGE"

            if (isDefaultCards) {
                MorningSceneCanvas(
                    condition = condition,
                    night = night,
                    animated = true,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            if (isDefaultDim) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    palette.bg.copy(alpha = 0.64f).compositeOver(Color.Black),
                                    palette.bg2.copy(alpha = 0.64f).compositeOver(Color.Black),
                                ),
                            ),
                        ),
                )
            }
            if (imageBg) {
                val photoBg = prefs.image.pick == "upload" && prefs.image.url.isNotBlank() && env.session.isLoggedIn
                if (photoBg) {
                    val photoAlpha = 0.8f + 0.2f * (prefs.image.opacity.coerceIn(20, 100) / 100f)
                    AsyncImage(
                        model = AppConfig.fileUrl(prefs.image.url),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        alpha = photoAlpha,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    PresetBackdrop(
                        preset = prefs.image.preset,
                        palette = palette,
                        modifier = Modifier
                            .fillMaxSize()
                            .alpha(prefs.image.opacity.coerceIn(20, 100) / 100f),
                    )
                }
            }

            if (showCards && hasContent && (phase == "cards" || imageBg)) {
                val photoClassic = imageBg && prefs.image.pick == "upload" && prefs.image.url.isNotBlank() && env.session.isLoggedIn
                if (photoClassic) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0f to Color(0x00000000),
                                    0.48f to Color(0x0F000000),
                                    0.7f to Color(0x0F000000),
                                    1f to Color(0x85000000),
                                ),
                            ),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0f to Color(0x70000000),
                                    0.46f to Color(0x29000000),
                                    1f to Color(0xAD000000),
                                ),
                            ),
                    )
                }
            }

            if (showCards) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .offset { IntOffset(shiftX, shiftY) }
                        .padding(horizontal = if (LocalDeviceLayout.current.isPhone) 18.dp else 48.dp, vertical = 22.dp),
                ) {
                    if (prefs.cards["clock"] != false) {
                        Text(
                            text = timeText,
                            color = Color.White,
                            fontSize = if (LocalDeviceLayout.current.isPhone) 64.sp else 104.sp,
                            fontWeight = FontWeight.Light,
                            lineHeight = if (LocalDeviceLayout.current.isPhone) 66.sp else 108.sp,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = listOf(dateText, weekText, familyName).filter { it.isNotBlank() }.joinToString(" · "),
                            color = Color.White.copy(alpha = 0.82f),
                            fontSize = if (LocalDeviceLayout.current.isPhone) 14.sp else 20.sp,
                        )
                        if (weather != null) {
                            Spacer(Modifier.height(6.dp))
                            Row(
                                verticalAlignment = Alignment.Bottom,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = "${weather.temp ?: detail?.nowFull?.temp?.roundToInt() ?: 0}°",
                                    color = Color.White,
                                    fontSize = if (LocalDeviceLayout.current.isPhone) 24.sp else 34.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = listOf(weather.text.orEmpty(), weather.city.orEmpty())
                                        .filter { it.isNotBlank() }
                                        .joinToString(" "),
                                    color = Color.White.copy(alpha = 0.86f),
                                    fontSize = if (LocalDeviceLayout.current.isPhone) 14.sp else 18.sp,
                                    modifier = Modifier.padding(bottom = 3.dp),
                                )
                            }
                        }
                        if (topWarning != null) {
                            Row(
                                modifier = Modifier
                                    .padding(top = 8.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0x5C000000))
                                    .border(4.dp, warningColor, RoundedCornerShape(8.dp))
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = topWarning.typeName ?: topWarning.title ?: "预警",
                                    color = warningColor,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = topWarning.title ?: topWarning.typeName ?: "",
                                    color = Color.White.copy(alpha = 0.9f),
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    if (hasContent) {
                        Spacer(Modifier.height(14.dp))
                        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f, fill = false)) {
                            val twoCols = maxWidth >= 720.dp
                            val cardWidth = if (twoCols) (maxWidth - 14.dp) / 2 else maxWidth
                            Column(
                                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    if (prefs.cards["todo"] != false && todayTodos.isNotEmpty()) {
                                        ScreensaverCardBox(Modifier.width(cardWidth)) {
                                            Text(
                                                text = "今日待办",
                                                color = Color.White.copy(alpha = 0.72f),
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                letterSpacing = 1.sp,
                                            )
                                            Spacer(Modifier.height(4.dp))
                                            todayTodos.take(5).forEach { item ->
                                                ScreensaverRow(
                                                    label = item.time.take(5).ifBlank { "全天" },
                                                    title = item.title,
                                                    source = screensaverKindLabel(item.kind),
                                                )
                                            }
                                        }
                                    }
                                    if (prefs.cards["schedule"] != false && agendaItems.isNotEmpty()) {
                                        ScreensaverCardBox(Modifier.width(cardWidth)) {
                                            Text(
                                                text = "未来几天",
                                                color = Color.White.copy(alpha = 0.72f),
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                letterSpacing = 1.sp,
                                            )
                                            Spacer(Modifier.height(4.dp))
                                            agendaItems.take(6).forEach { item ->
                                                ScreensaverRow(
                                                    label = screensaverDayLabel(item.date, now),
                                                    title = item.title,
                                                    source = screensaverKindLabel(item.kind),
                                                )
                                            }
                                        }
                                    }
                                    if (prefs.cards["anni"] != false && events.isNotEmpty()) {
                                        ScreensaverCardBox(Modifier.width(cardWidth)) {
                                            Text(
                                                text = "纪念日",
                                                color = Color.White.copy(alpha = 0.72f),
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                letterSpacing = 1.sp,
                                            )
                                            Spacer(Modifier.height(4.dp))
                                            events.take(4).forEach { event ->
                                                ScreensaverRow(
                                                    label = if (event.days == 0) "今天" else event.date,
                                                    title = event.label,
                                                    source = if (event.days != null && event.days != 0) "${event.days} 天后" else "",
                                                )
                                            }
                                        }
                                    }
                                    if (prefs.cards["photos"] != false && currentPhoto != null) {
                                        ScreensaverCardBox(Modifier.width(cardWidth)) {
                                            Text(
                                                text = "家庭照片",
                                                color = Color.White.copy(alpha = 0.72f),
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                letterSpacing = 1.sp,
                                            )
                                            Spacer(Modifier.height(8.dp))
                                            AsyncImage(
                                                model = AppConfig.fileUrl(currentPhoto.url),
                                                contentDescription = null,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(150.dp)
                                                    .clip(RoundedCornerShape(10.dp)),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(
                            text = "轻点任意处返回",
                            color = Color.White.copy(alpha = 0.55f),
                            fontSize = 12.sp,
                            letterSpacing = 1.sp,
                        )
                    }
                }
            }
        }
    }
}

// ---------- 显示模式(本地记录与退出密码) ----------

private const val LEGACY_DISPLAY_MODE_KEY = "ihomy:display-mode:v1"
private val DISPLAY_MODES = setOf("normal", "elder", "child")
private val HEX_DIGITS = "0123456789abcdef"

private data class DisplayRecord(
    val mode: String = "normal",
    val pin: JsonObject? = null,
)

private fun displayModeKey(userId: Long?): String =
    "ihomy:display-mode:u${userId?.toString() ?: "guest"}:v1"

private fun parseDisplayRecord(raw: String?): DisplayRecord {
    val obj = parseJsonObject(raw) ?: return DisplayRecord()
    val mode = obj.string("mode")?.takeIf { it in DISPLAY_MODES } ?: "normal"
    val pin = obj["pin"] as? JsonObject
    return DisplayRecord(mode = mode, pin = pin)
}

private fun displayRecordToJson(record: DisplayRecord): JsonObject = buildJsonObject {
    put("mode", record.mode)
    val pin = record.pin
    if (pin == null) put("pin", JsonNull) else put("pin", pin)
}

private fun readDisplayRecord(prefs: SharedPreferences, userId: Long?): DisplayRecord {
    return try {
        val raw = prefs.getString(displayModeKey(userId), null)
        if (!raw.isNullOrEmpty()) {
            return parseDisplayRecord(raw)
        }
        parseDisplayRecord(prefs.getString(LEGACY_DISPLAY_MODE_KEY, null))
    } catch (_: Exception) {
        DisplayRecord()
    }
}

private fun migrateLegacyDisplayRecord(prefs: SharedPreferences, userId: Long?) {
    try {
        val userKey = displayModeKey(userId)
        if (!prefs.getString(userKey, null).isNullOrEmpty()) return
        val legacyRaw = prefs.getString(LEGACY_DISPLAY_MODE_KEY, null)
        if (legacyRaw.isNullOrEmpty()) return
        val legacy = parseDisplayRecord(legacyRaw)
        if (legacy.mode != "normal" || legacy.pin != null) {
            prefs.edit()
                .putString(userKey, displayRecordToJson(legacy).toString())
                .remove(LEGACY_DISPLAY_MODE_KEY)
                .apply()
        }
    } catch (_: Exception) {
        // 忽略本地存储异常
    }
}

private fun isValidDisplayPin(pin: String): Boolean = Regex("^\\d{4,8}$").matches(pin)

private fun bytesToHex(bytes: ByteArray): String {
    val sb = StringBuilder(bytes.size * 2)
    for (b in bytes) {
        val value = b.toInt() and 0xFF
        sb.append(HEX_DIGITS[value ushr 4])
        sb.append(HEX_DIGITS[value and 0x0F])
    }
    return sb.toString()
}

private fun hashDisplayPin(pin: String, salt: String): String {
    val digest = MessageDigest.getInstance("SHA-256")
    val hashed = digest.digest("$salt:$pin".toByteArray(Charsets.UTF_8))
    return bytesToHex(hashed)
}

private fun makeDisplayPinRecord(pin: String): JsonObject? {
    return try {
        val saltBytes = ByteArray(16)
        SecureRandom().nextBytes(saltBytes)
        val salt = bytesToHex(saltBytes)
        buildJsonObject {
            put("salt", salt)
            put("hash", hashDisplayPin(pin, salt))
        }
    } catch (_: Exception) {
        null
    }
}

private fun verifyDisplayPin(pin: String, record: JsonObject?): Boolean {
    if (record == null) return true
    val salt = record.string("salt")
    val hash = record.string("hash")
    if (salt.isNullOrEmpty() || hash.isNullOrEmpty()) return true
    return hashDisplayPin(pin, salt) == hash
}

@Composable
private fun DisplayModeRow(
    name: String,
    desc: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (active) palette.card2 else Color.Transparent)
            .border(1.dp, if (active) palette.accent else palette.border, shape)
            .epClickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .border(1.5.dp, if (active) palette.accent else palette.border, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (active) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(palette.accent),
                    )
                }
            }
            Text(
                text = name,
                color = palette.text,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Text(
            text = desc,
            color = palette.text2,
            fontSize = 13.sp,
            lineHeight = 20.sp,
            modifier = Modifier.padding(start = 24.dp),
        )
    }
}

@Composable
private fun ModeSettingsCard(
    env: AppEnvironment,
    modeRevision: Int,
    onModeChanged: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    val sp = remember(context) { settingsPrefs(context) }
    val sessionState by env.session.state.collectAsState()
    val me = env.session.currentUserSnapshot()?.takeIf {
        sessionState is SessionState.Authenticated || sessionState is SessionState.MustChangePassword
    }
    val myId = me?.id
    val isOwner = env.session.isOwner

    var members by remember { mutableStateOf<List<Pair<Long, String>>>(emptyList()) }
    var targetId by remember { mutableStateOf<Long?>(myId) }
    var version by remember { mutableStateOf(0) }
    var exitPin by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var pinDialog by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf("") }
    var pinMsg by remember { mutableStateOf("") }

    LaunchedEffect(myId) {
        migrateLegacyDisplayRecord(sp, myId)
        if (targetId == null) targetId = myId
    }
    LaunchedEffect(isOwner) {
        if (!isOwner) {
            targetId = myId
            members = emptyList()
        }
    }
    LaunchedEffect(isOwner, myId) {
        if (!isOwner) return@LaunchedEffect
        try {
            val list = env.api.get<List<MemberItem>>("/member/list")
            val mapped = list.map { member ->
                val name = member.nickname?.takeIf { it.isNotBlank() }
                    ?: member.username.takeIf { it.isNotBlank() }
                    ?: member.id.toString()
                member.id to name
            }
            members = mapped
            val currentTarget = targetId ?: myId
            if (mapped.none { it.first == currentTarget }) targetId = myId
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            members = emptyList()
        }
    }

    val activeTargetId = targetId ?: myId
    val targetIsSelf = activeTargetId == myId
    val targetName = when {
        targetIsSelf -> me?.nickname?.takeIf { it.isNotBlank() }
            ?: me?.username?.takeIf { it.isNotBlank() }
            ?: "我"
        else -> members.firstOrNull { it.first == activeTargetId }?.second ?: "我"
    }
    val targetMode = remember(activeTargetId, targetIsSelf, version, modeRevision) {
        readDisplayRecord(sp, if (targetIsSelf) myId else activeTargetId).mode
    }

    fun saveRecord(id: Long?, record: DisplayRecord) {
        sp.edit().putString(displayModeKey(id), displayRecordToJson(record).toString()).apply()
        version += 1
        onModeChanged()
    }

    fun openPinDialog() {
        newPin = ""
        pinMsg = ""
        pinDialog = true
    }

    val onPick: (String) -> Unit = { value ->
        errorText = ""
        if (value == "child") {
            if (targetMode != "child") openPinDialog()
        } else if (targetMode == "child" && targetIsSelf) {
            errorText = "输入家长设置的密码即可回到默认模式。"
        } else {
            val current = readDisplayRecord(sp, activeTargetId)
            saveRecord(activeTargetId, current.copy(mode = value))
            errorText = ""
        }
    }

    val onSavePin: () -> Unit = {
        if (!isValidDisplayPin(newPin)) {
            pinMsg = "请输入 4–8 位数字密码"
        } else if (!busy) {
            busy = true
            val record = makeDisplayPinRecord(newPin)
            if (record == null) {
                pinMsg = "密码设置失败,请重试"
            } else {
                saveRecord(activeTargetId, DisplayRecord(mode = "child", pin = record))
                pinDialog = false
                newPin = ""
                pinMsg = ""
                context.toast("已开启未成年模式")
            }
            busy = false
        }
    }

    val onExitChild: () -> Unit = {
        if (!isValidDisplayPin(exitPin)) {
            errorText = "请输入 4–8 位数字密码"
        } else if (!busy) {
            busy = true
            val current = readDisplayRecord(sp, myId)
            if (verifyDisplayPin(exitPin, current.pin)) {
                saveRecord(myId, current.copy(mode = "normal"))
                exitPin = ""
                errorText = ""
                context.toast("已退出未成年模式")
            } else {
                errorText = "密码不对,请再试一次"
            }
            busy = false
        }
    }

    val onDisableFor: () -> Unit = {
        val current = readDisplayRecord(sp, activeTargetId)
        saveRecord(activeTargetId, current.copy(mode = "normal"))
        context.toast("已关闭未成年模式")
    }

    val modeOptions = listOf(
        Triple("normal", "默认模式", "完整功能与自由布局首页,适合日常使用。"),
        Triple("elder", "老人模式", "更大字号与对比度，首页只留常用入口。"),
        Triple("child", "未成年模式", "只保留内容与游戏页面，家长用密码退出。"),
    )

    SettingsCard(title = "显示模式", modifier = modifier) {
        LeadText("设置只保存在这台设备上。")
        Spacer(Modifier.height(12.dp))
        if (isOwner) {
            EpField("为谁设置") {
                Column(Modifier.fillMaxWidth()) {
                    SettingsSelect(
                        value = activeTargetId?.toString().orEmpty(),
                        options = members.map { it.first.toString() to it.second },
                        onSelect = { raw -> raw.toLongOrNull()?.let { targetId = it } },
                        modifier = Modifier.width(220.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    HintText("家长可以为家庭里任一成员开启,普通成员只能给自己设置。")
                }
            }
        }
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            modeOptions.forEach { (value, name, desc) ->
                DisplayModeRow(
                    name = name,
                    desc = desc,
                    active = targetMode == value,
                    onClick = { if (targetMode != value) onPick(value) },
                )
            }
        }
        if (targetMode == "child") {
            Spacer(Modifier.height(16.dp))
            DashedDivider()
            Spacer(Modifier.height(14.dp))
            if (targetIsSelf) {
                Text(
                    text = "退出未成年模式",
                    color = palette.text,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(4.dp))
                HintText("输入家长设置的密码即可回到默认模式。")
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.widthIn(max = 300.dp).fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    EpInput(
                        value = exitPin,
                        onValueChange = { raw ->
                            exitPin = raw.filter { it in '0'..'9' }.take(8)
                        },
                        modifier = Modifier.weight(1f),
                        placeholder = "4–8 位数字",
                        maxLength = 8,
                        keyboardType = KeyboardType.Number,
                        onSubmit = onExitChild,
                        password = true,
                    )
                    EpButton(
                        text = "退出",
                        onClick = onExitChild,
                        kind = EpButtonKind.Primary,
                        loading = busy,
                    )
                }
                Spacer(Modifier.height(6.dp))
                if (errorText.isNotBlank()) {
                    Text(text = errorText, color = palette.danger, fontSize = 13.sp)
                }
            } else {
                Text(
                    text = "$targetName 已开启未成年模式。",
                    color = palette.text,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    EpButton(
                        text = "关闭未成年模式",
                        onClick = onDisableFor,
                        loading = busy,
                    )
                    EpButton(
                        text = "重设退出密码",
                        onClick = { openPinDialog() },
                        kind = EpButtonKind.Primary,
                        plain = true,
                    )
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(palette.card2)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Text(
                text = "退出密码只挡在这台设备上,不改变账号权限。",
                color = palette.text2,
                fontSize = 13.sp,
                lineHeight = 20.sp,
            )
        }
    }

    if (pinDialog) {
        EpDialog(
            title = "设置退出密码",
            onDismiss = {
                if (!busy) {
                    pinDialog = false
                    newPin = ""
                    pinMsg = ""
                }
            },
            width = 420.dp,
            footer = {
                EpButton(
                    text = "取消",
                    onClick = {
                        if (!busy) {
                            pinDialog = false
                            newPin = ""
                            pinMsg = ""
                        }
                    },
                    dialog = true,
                )
                EpButton(
                    text = "开启未成年模式",
                    onClick = onSavePin,
                    kind = EpButtonKind.Primary,
                    dialog = true,
                    loading = busy,
                )
            },
        ) {
            Text(
                text = "为 $targetName 设置 4–8 位数字退出密码,只有输对才能退出未成年模式。",
                color = palette.text2,
                fontSize = 13.sp,
                lineHeight = 20.sp,
            )
            Spacer(Modifier.height(10.dp))
            EpInput(
                value = newPin,
                onValueChange = { raw -> newPin = raw.filter { it in '0'..'9' }.take(8) },
                placeholder = "4–8 位数字",
                maxLength = 8,
                keyboardType = KeyboardType.Number,
                onSubmit = onSavePin,
                password = true,
            )
            Spacer(Modifier.height(6.dp))
            if (pinMsg.isNotBlank()) {
                Text(text = pinMsg, color = palette.danger, fontSize = 13.sp)
            }
        }
    }
}

// ---------- Wallpaper Engine ----------

@Serializable
private data class WallpaperTokenResponse(
    val refreshToken: String? = null,
)

@Composable
private fun WallpaperSettingsCard(env: AppEnvironment, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    var token by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        token = try {
            env.api.post<WallpaperTokenResponse>("/auth/wallpaper-token").refreshToken.orEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            ""
        }
    }

    SettingsCard(title = "Wallpaper Engine", modifier = modifier) {
        val shape = RoundedCornerShape(10.dp)
        val fieldBorder = if (palette.isDark) Color(0xFFE8DCC8).copy(alpha = 0.12f) else Color(0xFFE4DDD0)
        val fieldBg = if (palette.isDark) Color.White.copy(alpha = 0.04f) else Color(0xFFFDFBF8)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 38.dp)
                .clip(shape)
                .background(fieldBg)
                .border(1.dp, fieldBorder, shape)
                .semantics { contentDescription = "壁纸令牌" }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                text = token.ifBlank { "当前未登录,没有可复制的令牌" },
                color = if (token.isBlank()) palette.text3 else palette.text,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            EpButton(
                text = "复制壁纸令牌",
                onClick = {
                    if (token.isBlank()) {
                        context.toast("当前未登录,没有可复制的令牌")
                    } else if (context.copyPlainText("壁纸令牌", token)) {
                        context.toast("已复制")
                    } else {
                        context.toast("复制失败,请手动选中文本复制")
                    }
                },
                kind = EpButtonKind.Primary,
            )
            EpButton(
                text = "预览壁纸页",
                onClick = {
                    val opened = runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse(AppConfig.webUrl("/wallpaper"))),
                        )
                    }.isSuccess
                    if (!opened) context.toast("无法打开壁纸页")
                },
            )
        }
    }
}

// ============================================================================
// 外观与显示面板入口
// ============================================================================

@Composable
fun AppearanceSettingsPanel(initialAnchor: String? = null) {
    val env = LocalEnvironment.current
    val device = LocalDeviceLayout.current
    val theme by env.themeStore.theme.collectAsState()
    val lightAvailable = device.isTablet || BuildConfig.DEBUG
    var modeRevision by remember { mutableStateOf(0) }

    val themeRequester = remember { BringIntoViewRequester() }
    val lightRequester = remember { BringIntoViewRequester() }
    val displayRequester = remember { BringIntoViewRequester() }

    LaunchedEffect(initialAnchor) {
        val target = when (initialAnchor) {
            "theme" -> themeRequester
            "light" -> if (lightAvailable) lightRequester else null
            "display" -> displayRequester
            else -> null
        }
        if (target != null) {
            delay(120)
            runCatching { target.bringIntoView() }
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        ThemeSettingsCard(
            env = env,
            modifier = Modifier.bringIntoViewRequester(themeRequester),
        )
        WarmBackgroundCard(
            env = env,
            modeRevision = modeRevision,
        )
        if (lightAvailable) {
            LightSettingsCard(
                env = env,
                modifier = Modifier.bringIntoViewRequester(lightRequester),
            )
        }
        MorningSettingsCard()
        ScreensaverSettingsCard()
        ModeSettingsCard(
            env = env,
            modeRevision = modeRevision,
            onModeChanged = { modeRevision += 1 },
            modifier = Modifier.bringIntoViewRequester(displayRequester),
        )
        WallpaperSettingsCard(env = env)
    }

    // 主题变化后自动刷新晨暮,和 Web 端水合时一致
    LaunchedEffect(theme) {
        env.themeStore.refreshAutoMode()
    }
}
