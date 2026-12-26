package top.ihomy.app.nativeclient.features.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpCard
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.EpScaffold
import top.ihomy.app.nativeclient.core.design.EpTabletToolbarActions
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.SectionLabel
import top.ihomy.app.nativeclient.core.design.ToolbarLeft
import top.ihomy.app.nativeclient.core.design.ToolbarRight
import top.ihomy.app.nativeclient.core.design.WebToolbar
import top.ihomy.app.nativeclient.core.design.epClickable
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.log10

// ---------- 单位换算纯逻辑(移植 frontend/src/utils/tools/unitTool.js) ----------

internal object UnitToolLogic {
    data class UnitDef(val id: String, val factor: Double)
    data class LinearGroup(val base: String, val units: List<UnitDef>)

    val LINEAR: Map<String, LinearGroup> = linkedMapOf(
        "length" to LinearGroup(
            "m",
            listOf(
                UnitDef("mm", 0.001), UnitDef("cm", 0.01), UnitDef("m", 1.0), UnitDef("km", 1000.0),
                UnitDef("in", 0.0254), UnitDef("ft", 0.3048), UnitDef("yd", 0.9144), UnitDef("mi", 1609.344),
                UnitDef("nmi", 1852.0),
            ),
        ),
        "area" to LinearGroup(
            "m2",
            listOf(
                UnitDef("cm2", 0.0001), UnitDef("m2", 1.0), UnitDef("km2", 1e6), UnitDef("ha", 10000.0),
                UnitDef("mu", 666.6667), UnitDef("acre", 4046.8564), UnitDef("ft2", 0.092903), UnitDef("in2", 0.00064516),
            ),
        ),
        "volume" to LinearGroup(
            "l",
            listOf(
                UnitDef("ml", 0.001), UnitDef("l", 1.0), UnitDef("m3", 1000.0), UnitDef("tsp", 0.00492892),
                UnitDef("tbsp", 0.0147868), UnitDef("floz", 0.0295735), UnitDef("cup", 0.236588),
                UnitDef("pt", 0.473176), UnitDef("qt", 0.946353), UnitDef("gal", 3.785412),
            ),
        ),
        "weight" to LinearGroup(
            "kg",
            listOf(
                UnitDef("mg", 1e-6), UnitDef("g", 0.001), UnitDef("kg", 1.0), UnitDef("t", 1000.0),
                UnitDef("jin", 0.5), UnitDef("oz", 0.0283495), UnitDef("lb", 0.453592),
            ),
        ),
        "speed" to LinearGroup(
            "mps",
            listOf(
                UnitDef("mps", 1.0), UnitDef("kmh", 1.0 / 3.6), UnitDef("mph", 0.44704),
                UnitDef("knot", 0.514444), UnitDef("fts", 0.3048),
            ),
        ),
        "pressure" to LinearGroup(
            "kpa",
            listOf(
                UnitDef("pa", 0.001), UnitDef("hpa", 0.1), UnitDef("kpa", 1.0), UnitDef("mpa", 1000.0),
                UnitDef("bar", 100.0), UnitDef("atm", 101.325), UnitDef("psi", 6.894757), UnitDef("mmhg", 0.133322),
            ),
        ),
        "data" to LinearGroup(
            "b",
            listOf(
                UnitDef("bit", 0.125), UnitDef("b", 1.0), UnitDef("kb", 1000.0), UnitDef("mb", 1e6),
                UnitDef("gb", 1e9), UnitDef("tb", 1e12), UnitDef("kib", 1024.0), UnitDef("mib", 1048576.0),
                UnitDef("gib", 1073741824.0), UnitDef("tib", 1099511627776.0),
            ),
        ),
        "time" to LinearGroup(
            "s",
            listOf(
                UnitDef("ms", 0.001), UnitDef("s", 1.0), UnitDef("min", 60.0), UnitDef("h", 3600.0),
                UnitDef("day", 86400.0), UnitDef("week", 604800.0), UnitDef("month", 2592000.0), UnitDef("year", 31536000.0),
            ),
        ),
    )

    val CATEGORY_LABELS = linkedMapOf(
        "length" to "长度",
        "area" to "面积",
        "volume" to "体积",
        "weight" to "重量",
        "speed" to "速度",
        "pressure" to "压力",
        "data" to "数据量",
        "time" to "时间",
        "temperature" to "温度",
    )
    val CATEGORY_IDS: List<String> = CATEGORY_LABELS.keys.toList()

    val UNIT_LABELS = mapOf(
        "mm" to "毫米", "cm" to "厘米", "m" to "米", "km" to "千米", "in" to "英寸", "ft" to "英尺", "yd" to "码", "mi" to "英里", "nmi" to "海里",
        "cm2" to "平方厘米", "m2" to "平方米", "km2" to "平方千米", "ha" to "公顷", "mu" to "亩", "acre" to "英亩", "ft2" to "平方英尺", "in2" to "平方英寸",
        "ml" to "毫升", "l" to "升", "m3" to "立方米", "tsp" to "茶匙", "tbsp" to "汤匙", "floz" to "液量盎司", "cup" to "杯", "pt" to "品脱", "qt" to "夸脱", "gal" to "加仑",
        "mg" to "毫克", "g" to "克", "kg" to "千克", "t" to "吨", "jin" to "斤", "oz" to "盎司", "lb" to "磅",
        "mps" to "米/秒", "kmh" to "千米/时", "mph" to "英里/时", "knot" to "节", "fts" to "英尺/秒",
        "pa" to "帕", "hpa" to "百帕", "kpa" to "千帕", "mpa" to "兆帕", "bar" to "巴", "atm" to "标准大气压", "psi" to "磅力/平方英寸", "mmhg" to "毫米汞柱",
        "bit" to "比特", "b" to "字节", "kb" to "KB", "mb" to "MB", "gb" to "GB", "tb" to "TB", "kib" to "KiB", "mib" to "MiB", "gib" to "GiB", "tib" to "TiB",
        "ms" to "毫秒", "s" to "秒", "min" to "分钟", "h" to "小时", "day" to "天", "week" to "周", "month" to "月", "year" to "年",
        "c" to "摄氏度", "f" to "华氏度", "k" to "开尔文",
    )

    private val TEMP_UNITS = listOf("c", "f", "k")

    fun unitLabel(id: String): String = UNIT_LABELS[id] ?: id

    fun unitsOf(category: String): List<String> {
        if (category == "temperature") return TEMP_UNITS
        return LINEAR[category]?.units?.map { it.id }.orEmpty()
    }

    private fun toCelsius(value: Double, unit: String): Double = when (unit) {
        "f" -> (value - 32.0) * 5.0 / 9.0
        "k" -> value - 273.15
        else -> value
    }

    private fun fromCelsius(value: Double, unit: String): Double = when (unit) {
        "f" -> value * 9.0 / 5.0 + 32.0
        "k" -> value + 273.15
        else -> value
    }

    private fun factorOf(category: String, unit: String): Double? {
        if (category == "temperature") return if (TEMP_UNITS.contains(unit)) 1.0 else null
        return LINEAR[category]?.units?.firstOrNull { it.id == unit }?.factor
    }

    fun convert(value: Double, category: String, from: String, to: String): Double {
        val source = factorOf(category, from) ?: throw IllegalArgumentException("unknownUnit")
        val target = factorOf(category, to) ?: throw IllegalArgumentException("unknownUnit")
        if (category == "temperature") return fromCelsius(toCelsius(value, from), to)
        return value * source / target
    }

    data class AllRow(val unit: String, val value: Double)

    fun convertAll(value: Double, category: String, from: String): List<AllRow> {
        if (category == "temperature") {
            return TEMP_UNITS.map { unit -> AllRow(unit, convert(value, category, from, unit)) }
        }
        val group = LINEAR[category] ?: return emptyList()
        return group.units.map { unit -> AllRow(unit.id, convert(value, category, from, unit.id)) }
    }

    private fun jsNumberString(value: Double): String {
        if (value == 0.0) return "0"
        val absValue = abs(value)
        if (absValue >= 1e21 || absValue < 1e-6) {
            val formatted = String.format(Locale.US, "%.6e", value)
            val mantissa = formatted.substringBefore('e').trimEnd('0').trimEnd('.')
            val rawExp = formatted.substringAfter('e')
            val sign = if (rawExp.startsWith("-")) "-" else "+"
            val exp = rawExp.trimStart('+', '-').toIntOrNull() ?: 0
            return "${mantissa}e$sign$exp"
        }
        val text = BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()
        return text
    }

    /** 对齐 JS `formatNumber`:保留 6 位有效数字,整数不加小数点 */
    fun formatNumber(value: Double): String {
        if (value.isNaN() || value.isInfinite()) return ""
        if (value == 0.0) return "0"
        val absolute = abs(value)
        if (absolute >= 1e15 || absolute < 1e-9) {
            val formatted = String.format(Locale.US, "%.6e", value)
            val mantissa = formatted.substringBefore('e').trimEnd('0').trimEnd('.')
            val rawExp = formatted.substringAfter('e')
            val sign = if (rawExp.startsWith("-")) "-" else "+"
            val exp = rawExp.trimStart('+', '-').toIntOrNull() ?: 0
            return "${mantissa}e$sign$exp"
        }
        val digits = maxOf(0, 6 - floor(log10(absolute)).toInt() - 1).coerceAtMost(10)
        val rounded = BigDecimal.valueOf(value).setScale(digits, RoundingMode.HALF_UP).stripTrailingZeros()
        return jsNumberString(rounded.toDouble())
    }

    /** 对齐 JS `Number(value)`:空串按 0,非法数字返回 null */
    fun parseInput(raw: String): Double? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return 0.0
        val number = trimmed.toDoubleOrNull() ?: return null
        return if (number.isFinite()) number else null
    }
}

// ---------- 页面(移植 frontend/src/views/tools/UnitTool.vue) ----------

@Composable
fun UnitToolScreen(
    onBack: () -> Unit,
    onOpenWeb: ((String, String) -> Unit)? = null,
) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    var category by remember { mutableStateOf("length") }
    var value by remember { mutableStateOf("1") }
    var from by remember { mutableStateOf("m") }
    var to by remember { mutableStateOf("km") }

    val units = remember(category) { UnitToolLogic.unitsOf(category) }
    val parsed = UnitToolLogic.parseInput(value)
    val resultText = remember(parsed, category, from, to) {
        if (parsed == null) {
            ""
        } else {
            runCatching {
                val converted = UnitToolLogic.convert(parsed, category, from, to)
                "${UnitToolLogic.formatNumber(parsed)} ${UnitToolLogic.unitLabel(from)} = " +
                    "${UnitToolLogic.formatNumber(converted)} ${UnitToolLogic.unitLabel(to)}"
            }.getOrElse { "" }
        }
    }
    val errorText = if (parsed == null && value.isNotEmpty()) "请输入数字" else ""
    val rows = remember(parsed, category, from) {
        if (parsed == null) {
            emptyList()
        } else {
            UnitToolLogic.convertAll(parsed, category, from).map { row ->
                row.unit to "${UnitToolLogic.formatNumber(row.value)} ${UnitToolLogic.unitLabel(row.unit)}"
            }
        }
    }

    EpScaffold(
        title = "单位换算",
        subtitle = "长度 / 重量 / 温度 / 数据量等",
        onBack = onBack,
        onOpenWeb = onOpenWeb,
        webPath = "/tools/unit",
    ) {
        WebToolbar {
            ToolbarLeft {
                ToolSelect(
                    value = category,
                    options = UnitToolLogic.CATEGORY_IDS.map { it to UnitToolLogic.CATEGORY_LABELS.getValue(it) },
                    onSelect = { next ->
                        category = next
                        val list = UnitToolLogic.unitsOf(next)
                        from = list.firstOrNull().orEmpty()
                        to = list.getOrNull(1) ?: list.firstOrNull().orEmpty()
                    },
                    modifier = Modifier.width(150.dp),
                    height = 32.dp,
                    fontSize = 12,
                )
            }
            ToolbarRight {
                Text("换算只在本机完成", color = palette.text2, fontSize = 12.sp)
                EpTabletToolbarActions(
                    title = "单位换算",
                    webPath = "/tools/unit",
                    onOpenWeb = onOpenWeb,
                    onRefresh = null,
                )
            }
        }

        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val wide = maxWidth > 900.dp
            val leftPane: @Composable () -> Unit = {
                EpCard(
                    modifier = Modifier.fillMaxWidth(),
                    padding = PaddingValues(18.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SectionLabel("数值")
                        EpInput(
                            value = value,
                            onValueChange = { value = it },
                            placeholder = "输入数字",
                            minHeight = 32.dp,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("从", color = palette.text2, fontSize = 12.sp)
                                val fromOptions = remember(units) { units.map { it to UnitToolLogic.unitLabel(it) } }
                                ToolSelect(
                                    value = from,
                                    options = fromOptions,
                                    onSelect = { from = it },
                                    modifier = Modifier.fillMaxWidth(),
                                    height = 32.dp,
                                    fontSize = 12,
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .border(1.dp, palette.border, CircleShape)
                                    .epClickable {
                                        val previous = from
                                        from = to
                                        to = previous
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                ToolGlyphIcon(ToolGlyph.Switch, palette.text, size = 16.dp)
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("到", color = palette.text2, fontSize = 12.sp)
                                val toOptions = remember(units) { units.map { it to UnitToolLogic.unitLabel(it) } }
                                ToolSelect(
                                    value = to,
                                    options = toOptions,
                                    onSelect = { to = it },
                                    modifier = Modifier.fillMaxWidth(),
                                    height = 32.dp,
                                    fontSize = 12,
                                )
                            }
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.bg2)
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (resultText.isNotEmpty()) {
                                Text(
                                    text = resultText,
                                    color = palette.text,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    lineHeight = 25.sp,
                                )
                            }
                            if (errorText.isNotEmpty()) {
                                Text(errorText, color = palette.danger, fontSize = 12.sp)
                            }
                        }
                        Text(
                            text = "数据量同时提供十进制（KB/MB）与二进制（KiB/MiB）单位；月按 30 天、年按 365 天。",
                            color = palette.text2,
                            fontSize = 12.sp,
                            lineHeight = 19.sp,
                        )
                    }
                }
            }
            val rightPane: @Composable () -> Unit = {
                EpCard(
                    modifier = Modifier.fillMaxWidth(),
                    padding = PaddingValues(18.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SectionLabel("换算对照")
                        if (rows.isNotEmpty()) {
                            val tableShape = RoundedCornerShape(8.dp)
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(tableShape)
                                    .border(1.dp, palette.border, tableShape),
                            ) {
                                rows.forEachIndexed { index, (unit, text) ->
                                    val current = unit == to
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(if (index % 2 == 0) palette.bg2 else palette.card)
                                            .drawBehind {
                                                if (current) {
                                                    drawRect(
                                                        color = palette.accent,
                                                        topLeft = Offset.Zero,
                                                        size = Size(3.dp.toPx(), size.height),
                                                    )
                                                }
                                            }
                                            .padding(horizontal = 12.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Text(
                                            text = UnitToolLogic.unitLabel(unit),
                                            color = palette.text2,
                                            fontSize = 12.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.width(110.dp),
                                        )
                                        Text(
                                            text = text,
                                            color = palette.text,
                                            fontSize = 12.5.sp,
                                            fontFamily = FontFamily.Monospace,
                                            modifier = Modifier.weight(1f),
                                        )
                                        EpButton(
                                            text = "复制",
                                            onClick = { copyToolText(context, text) },
                                            kind = EpButtonKind.Text,
                                            small = true,
                                        )
                                    }
                                }
                            }
                        } else {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("输入数字后这里显示全部单位的结果", color = palette.text2, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }

            if (wide) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Box(modifier = Modifier.weight(5f)) { leftPane() }
                    Box(modifier = Modifier.weight(4f)) { rightPane() }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    leftPane()
                    rightPane()
                }
            }
        }
    }
}
