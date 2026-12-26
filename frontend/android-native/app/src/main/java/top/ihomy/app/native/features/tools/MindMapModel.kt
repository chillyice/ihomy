package top.ihomy.app.nativeclient.features.tools

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

// ---------- 接口模型 ----------

@Serializable
internal data class MmListItem(
    val id: Long = 0,
    val title: String = "",
    val thumbUrl: String? = null,
    val creatorName: String? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null,
)

@Serializable
internal data class MmTrashItem(
    val id: Long = 0,
    val title: String = "",
    val creatorName: String? = null,
    val updatedAt: String? = null,
)

@Serializable
internal data class MmDetail(
    val id: Long = 0,
    val title: String = "",
    val data: String? = null,
    val thumbUrl: String? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null,
)

@Serializable
internal data class MmPayload(
    val title: String? = null,
    val data: String? = null,
    val thumbUrl: String? = null,
    val baseUpdatedAt: String? = null,
)

@Serializable
internal data class MmSnapshotItem(
    val id: Long = 0,
    val title: String = "",
    val source: String? = null,
    val creatorName: String? = null,
    val createdAt: String? = null,
)

@Serializable
internal data class MmSnapshotDetail(
    val id: Long = 0,
    val title: String? = null,
    val data: String? = null,
    val source: String? = null,
    val createdAt: String? = null,
)

internal data class MmListResult(
    val items: List<MmListItem> = emptyList(),
    val error: String? = null,
)

internal data class MmTrashResult(
    val items: List<MmTrashItem> = emptyList(),
    val error: String? = null,
)

// ---------- 节点与整包数据 ----------

internal fun mmNewUid(): String =
    UUID.randomUUID().toString().replace("-", "").take(12)

/**
 * 与 simple-mind-map 的节点结构一一对应:data 保留未知字段,children 为子节点。
 * 运行期 uid 不覆盖已有 data.uid(关联线、外框按 uid 引用)。
 */
internal class MmNode(
    dataMap: Map<String, JsonElement> = emptyMap(),
    childList: List<MmNode> = emptyList(),
) {
    val data: MutableMap<String, JsonElement> = dataMap.toMutableMap()
    val children: MutableList<MmNode> = childList.toMutableList()

    val uid: String = dataMap.primitiveString("uid")?.takeIf { it.isNotBlank() } ?: mmNewUid()

    init {
        if (data["uid"] == null) data["uid"] = JsonPrimitive(uid)
    }

    val text: String get() = data.primitiveString("text") ?: ""
    val plainText: String get() = mmHtmlToPlain(text)
    val expand: Boolean get() = data.primitiveBoolean("expand") ?: true

    fun setText(raw: String, rich: Boolean = false) {
        data["text"] = JsonPrimitive(raw)
        if (rich) data["richText"] = JsonPrimitive(true) else data.remove("richText")
    }

    fun setExpand(value: Boolean) {
        data["expand"] = JsonPrimitive(value)
    }

    val fillColor: String? get() = data.primitiveString("fillColor")
    val color: String? get() = data.primitiveString("color")
    val fontSize: Float? get() = data.primitiveString("fontSize")?.toFloatOrNull()
    val fontWeight: String? get() = data.primitiveString("fontWeight")
    val fontStyle: String? get() = data.primitiveString("fontStyle")
    val textDecoration: String? get() = data.primitiveString("textDecoration")
    val borderColor: String? get() = data.primitiveString("borderColor")
    val borderWidth: Float? get() = data.primitiveString("borderWidth")?.toFloatOrNull()
    val borderRadius: Float? get() = data.primitiveString("borderRadius")?.toFloatOrNull()
    val borderDashRaw: String?
        get() = when (val el = data["borderDasharray"]) {
            is JsonArray -> el.joinToString(",") { it.toString().trim('"') }
            is JsonPrimitive -> if (el is JsonNull) null else el.contentOrNull
            else -> null
        }
    val note: String? get() = data.primitiveString("note")
    val hyperlink: String? get() = data.primitiveString("hyperlink")
    val hyperlinkTitle: String? get() = data.primitiveString("hyperlinkTitle")

    val tags: List<String>
        get() = stringList("tag")

    val icons: List<String>
        get() = stringList("icon")

    val associativeTargets: List<String>
        get() = stringList("associativeLineTargets")

    val hasOuterFrame: Boolean
        get() = data["outerFrame"] != null && data["outerFrame"] !is JsonNull

    val outerFrameGroupId: String
        get() = (data["outerFrame"] as? JsonObject)?.primitiveString("groupId") ?: uid

    fun setDataString(key: String, value: String?) {
        if (value == null) data.remove(key) else data[key] = JsonPrimitive(value)
    }

    fun setTagList(values: List<String>) {
        if (values.isEmpty()) data.remove("tag") else data["tag"] = buildJsonArray { values.forEach { add(JsonPrimitive(it)) } }
    }

    fun setIconList(values: List<String>) {
        if (values.isEmpty()) data.remove("icon") else data["icon"] = buildJsonArray { values.forEach { add(JsonPrimitive(it)) } }
    }

    private fun stringList(key: String): List<String> {
        val el = data[key] ?: return emptyList()
        return when (el) {
            is JsonArray -> el.mapNotNull { item ->
                if (item is JsonPrimitive && item !is JsonNull) item.contentOrNull else null
            }
            is JsonPrimitive -> if (el is JsonNull) emptyList() else listOfNotNull(el.contentOrNull)
            else -> emptyList()
        }
    }
}

internal fun Map<String, JsonElement>.primitiveString(key: String): String? {
    val el = this[key] ?: return null
    if (el is JsonNull) return null
    return (el as? JsonPrimitive)?.contentOrNull
}

internal fun JsonObject.primitiveString(key: String): String? = (this as Map<String, JsonElement>).primitiveString(key)

internal fun Map<String, JsonElement>.primitiveBoolean(key: String): Boolean? {
    val raw = primitiveString(key) ?: return null
    return when (raw.lowercase()) {
        "true", "1" -> true
        "false", "0" -> false
        else -> null
    }
}

internal fun Map<String, JsonElement>.primitiveInt(key: String): Int? =
    primitiveString(key)?.toDoubleOrNull()?.toInt()

// ---------- 大脑图纯 JSON 解析/序列化 ----------

internal data class MmParsedData(
    val root: MmNode,
    val layout: String,
    val themeTemplate: String,
    val themeConfig: JsonObject,
)

internal object MmLayouts {
    const val LOGICAL = "logicalStructure"
    const val MINDMAP = "mindMap"
    const val ORGANIZATION = "organizationStructure"
    const val CATALOG = "catalogOrganization"
    const val FISHBONE = "fishbone"

    val all = listOf(LOGICAL, MINDMAP, ORGANIZATION, CATALOG, FISHBONE)

    val options = listOf(
        LOGICAL to "逻辑结构图",
        MINDMAP to "思维导图",
        ORGANIZATION to "组织结构图",
        CATALOG to "目录组织图",
        FISHBONE to "鱼骨图",
    )

    fun isValid(value: String?): Boolean = value != null && value in all

    fun label(value: String): String = options.firstOrNull { it.first == value }?.second ?: "逻辑结构图"
}

internal object MmModel {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun parseNode(el: JsonObject): MmNode {
        val data = (el["data"] as? JsonObject)?.mapValues { it.value } ?: emptyMap()
        val children = (el["children"] as? JsonArray)?.mapNotNull { child ->
            (child as? JsonObject)?.let { parseNode(it) }
        } ?: emptyList()
        return MmNode(data, children)
    }

    /** 解析完整的 mindmap data JSON;也兼容单个 {data,children} 节点。失败返回 null。 */
    fun parseData(raw: String?): MmParsedData? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null
        val obj = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return null
        val rootEl = (obj["root"] as? JsonObject) ?: if (obj["data"] is JsonObject) obj else null
        if (rootEl == null) return null
        val root = parseNode(rootEl)
        val layout = obj.primitiveString("layout")?.takeIf { MmLayouts.isValid(it) } ?: MmLayouts.LOGICAL
        val themeObj = obj["theme"] as? JsonObject
        val template = themeObj?.primitiveString("template")?.takeIf { MmThemes.isValid(it) } ?: "default"
        val config = (themeObj?.get("config") as? JsonObject) ?: JsonObject(emptyMap())
        return MmParsedData(root, layout, template, config)
    }

    fun parseNodeOnly(raw: String?): MmNode? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null
        val obj = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return null
        return when {
            obj["root"] is JsonObject -> parseNode(obj["root"] as JsonObject)
            obj["data"] is JsonObject -> parseNode(obj)
            else -> null
        }
    }

    fun nodeToJson(node: MmNode): JsonObject = buildJsonObject {
        put("data", JsonObject(node.data))
        put("children", buildJsonArray { node.children.forEach { add(nodeToJson(it)) } })
    }

    fun cloneNode(node: MmNode): MmNode = MmNode(node.data.toMap(), node.children.map { cloneNode(it) })

    /** 去除「无文本且无子节点」的空叶子,根节点永不删;返回副本,不修改画布上的树。 */
    fun stripEmptyNodes(node: MmNode): MmNode {
        val copy = MmNode(node.data.filterKeys { it != "inserting" }.toMap())
        copy.children.addAll(node.children.mapNotNull { child ->
            val stripped = stripEmptyNodes(child)
            val text = stripped.plainText.trim()
            if (text.isEmpty() && stripped.children.isEmpty()) null else stripped
        })
        return copy
    }

    fun encodeData(root: MmNode, layout: String, themeTemplate: String, themeConfig: JsonObject): String {
        val exportRoot = stripEmptyNodes(root)
        val obj = buildJsonObject {
            put("root", nodeToJson(exportRoot))
            put("layout", layout)
            put("theme", buildJsonObject {
                put("template", themeTemplate)
                put("config", themeConfig)
            })
        }
        return obj.toString()
    }

    fun defaultRoot(title: String): MmNode = MmNode(
        mapOf(
            "text" to JsonPrimitive(title),
            "expand" to JsonPrimitive(true),
        ),
    )

    fun findByUid(root: MmNode, uid: String?): MmNode? {
        if (uid == null) return null
        if (root.uid == uid) return root
        for (child in root.children) {
            findByUid(child, uid)?.let { return it }
        }
        return null
    }

    /** 返回 (父节点, 节点);找不到时 null。 */
    fun findWithParent(root: MmNode, uid: String?): Pair<MmNode?, MmNode>? {
        if (uid == null) return null
        if (root.uid == uid) return null to root
        for (child in root.children) {
            if (child.uid == uid) return root to child
            findWithParent(child, uid)?.let { return it }
        }
        return null
    }

    fun findParent(root: MmNode, uid: String?): MmNode? = findWithParent(root, uid)?.first

    fun depthOf(root: MmNode, uid: String?): Int {
        if (uid == null) return -1
        if (root.uid == uid) return 0
        for (child in root.children) {
            val d = depthOf(child, uid)
            if (d >= 0) return d + 1
        }
        return -1
    }

    fun allNodes(root: MmNode): List<MmNode> {
        val out = ArrayList<MmNode>()
        fun walk(n: MmNode) {
            out.add(n)
            n.children.forEach { walk(it) }
        }
        walk(root)
        return out
    }

    fun countVisibleDescendants(node: MmNode): Int {
        var count = 0
        fun walk(n: MmNode) {
            n.children.forEach { child ->
                count += 1
                if (child.expand) walk(child)
            }
        }
        if (node.expand) walk(node)
        return count
    }

    fun expandAll(node: MmNode, expanded: Boolean) {
        node.setExpand(expanded)
        node.children.forEach { expandAll(it, expanded) }
    }
}

// ---------- 富文本(HTML 子集)与纯文本 ----------

private val MM_TAG_REGEX = Regex("<[a-zA-Z/][^>]*>")

internal fun mmLooksLikeHtml(raw: String): Boolean = MM_TAG_REGEX.containsMatchIn(raw)

private fun mmDecodeEntities(input: String): String {
    if (!input.contains('&')) return input
    var out = input
        .replace("&nbsp;", " ")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&apos;", "'")
        .replace("&#39;", "'")
    out = Regex("&#(\\d+);").replace(out) { m ->
        val code = m.groupValues[1].toIntOrNull()
        if (code != null && code in 1..0x10FFFF) String(Character.toChars(code)) else m.value
    }
    out = Regex("&#x([0-9a-fA-F]+);").replace(out) { m ->
        val code = m.groupValues[1].toIntOrNull(16)
        if (code != null && code in 1..0x10FFFF) String(Character.toChars(code)) else m.value
    }
    return out.replace("&amp;", "&")
}

internal fun mmEscapeHtml(input: String): String =
    input.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

private fun mmTagName(tag: String): String {
    val inner = tag.trim().removePrefix("<").removePrefix("/").trimStart()
    return inner.takeWhile { it.isLetterOrDigit() }.lowercase(Locale.US)
}

private fun mmIsClosingTag(tag: String): Boolean = tag.trim().startsWith("</")

internal fun mmHtmlToPlain(raw: String): String {
    if (raw.isEmpty()) return ""
    if (!mmLooksLikeHtml(raw)) return mmDecodeEntities(raw)
    val sb = StringBuilder()
    val tokens = Regex("<[^>]*>|[^<]+").findAll(raw)
    for (token in tokens) {
        val part = token.value
        if (part.startsWith("<")) {
            val name = mmTagName(part)
            when {
                part.startsWith("</") && (name == "p" || name == "div" || name == "li") -> appendNewline(sb)
                name == "br" -> appendNewline(sb)
                !part.startsWith("</") && (name == "p" || name == "div") && sb.isNotEmpty() && sb.last() != '\n' -> {
                    // 块级开始标签前不强制空行,块结束已处理
                }
            }
        } else {
            sb.append(mmDecodeEntities(part))
        }
    }
    return sb.toString().trimEnd('\n')
}

private fun appendNewline(sb: StringBuilder) {
    if (sb.isNotEmpty() && sb.last() != '\n') sb.append('\n')
}

private fun mmParseCssDeclarations(style: String): Map<String, String> {
    val out = LinkedHashMap<String, String>()
    style.split(';').forEach { decl ->
        val idx = decl.indexOf(':')
        if (idx > 0) {
            val key = decl.substring(0, idx).trim().lowercase(Locale.US)
            val value = decl.substring(idx + 1).trim()
            if (key.isNotEmpty() && value.isNotEmpty()) out[key] = value
        }
    }
    return out
}

private fun mmAttrValue(tag: String, attr: String): String? {
    val regex = Regex("""$attr\s*=\s*"([^"]*)"""", RegexOption.IGNORE_CASE)
    val m = regex.find(tag) ?: Regex("""$attr\s*=\s*'([^']*)'""", RegexOption.IGNORE_CASE).find(tag)
    return m?.groupValues?.get(1)
}

private data class MmRichState(
    val bold: Boolean,
    val italic: Boolean,
    val underline: Boolean,
    val strike: Boolean,
    val color: Color? = null,
    val background: Color? = null,
)

internal fun mmParseColor(raw: String?): Color? {
    val v = raw?.trim()?.lowercase(Locale.US) ?: return null
    if (v.isEmpty() || v == "transparent" || v == "none" || v == "inherit" || v == "initial") return null
    if (v.startsWith("#")) {
        val hex = v.substring(1)
        val expanded = when (hex.length) {
            3, 4 -> hex.map { "$it$it" }.joinToString("")
            else -> hex
        }
        return when (expanded.length) {
            6 -> runCatching {
                Color(
                    android.graphics.Color.parseColor("#$expanded"),
                )
            }.getOrNull()
            8 -> runCatching {
                val r = expanded.substring(0, 2).toInt(16)
                val g = expanded.substring(2, 4).toInt(16)
                val b = expanded.substring(4, 6).toInt(16)
                val a = expanded.substring(6, 8).toInt(16)
                Color(r, g, b, a)
            }.getOrNull()
            else -> null
        }
    }
    val fn = Regex("""(rgba?|hsla?)\s*\(([^)]+)\)""").find(v)
    if (fn != null) {
        val kind = fn.groupValues[1]
        val parts = fn.groupValues[2].split(Regex("[,\\s/]+")).filter { it.isNotBlank() }.map { it.trim() }
        if (parts.size >= 3) {
            if (kind.startsWith("rgb")) {
                fun channel(s: String): Float = if (s.endsWith("%")) {
                    (s.dropLast(1).toFloatOrNull() ?: 0f) / 100f
                } else {
                    (s.toFloatOrNull() ?: 0f) / 255f
                }
                val r = channel(parts[0]).coerceIn(0f, 1f)
                val g = channel(parts[1]).coerceIn(0f, 1f)
                val b = channel(parts[2]).coerceIn(0f, 1f)
                val a = parts.getOrNull(3)?.let { alphaValue(it) } ?: 1f
                return Color(r, g, b, a.coerceIn(0f, 1f))
            } else {
                val h = (parts[0].toFloatOrNull() ?: 0f)
                val s = (parts[1].removeSuffix("%").toFloatOrNull() ?: 0f) / 100f
                val l = (parts[2].removeSuffix("%").toFloatOrNull() ?: 0f) / 100f
                val a = parts.getOrNull(3)?.let { alphaValue(it) } ?: 1f
                return mmHslToColor(h.toDouble(), s.toDouble(), l.toDouble(), a.coerceIn(0f, 1f))
            }
        }
    }
    val named = mapOf(
        "white" to Color.White, "black" to Color.Black, "red" to Color(0xFFF44336),
        "green" to Color(0xFF4CAF50), "blue" to Color(0xFF2196F3), "yellow" to Color(0xFFFFEB3B),
        "orange" to Color(0xFFFF9800), "purple" to Color(0xFF9C27B0), "gray" to Color.Gray,
        "grey" to Color.Gray, "pink" to Color(0xFFE91E63), "cyan" to Color(0xFF00BCD4),
        "brown" to Color(0xFF795548), "silver" to Color(0xFFC0C0C0), "navy" to Color(0xFF001F3F),
        "teal" to Color(0xFF009688), "lime" to Color(0xFFCDDC39), "gold" to Color(0xFFFFD700),
    )
    return named[v]
}

private fun alphaValue(raw: String): Float =
    if (raw.endsWith("%")) (raw.dropLast(1).toFloatOrNull() ?: 100f) / 100f else raw.toFloatOrNull() ?: 1f

private fun mmHslToColor(hDeg: Double, sIn: Double, lIn: Double, alpha: Float): Color {
    val h = ((hDeg % 360.0) + 360.0) % 360.0
    val s = sIn.coerceIn(0.0, 1.0)
    val l = lIn.coerceIn(0.0, 1.0)
    val c = (1.0 - abs(2.0 * l - 1.0)) * s
    val x = c * (1.0 - abs((h / 60.0) % 2.0 - 1.0))
    val m = l - c / 2.0
    val (r1, g1, b1) = when {
        h < 60.0 -> Triple(c, x, 0.0)
        h < 120.0 -> Triple(x, c, 0.0)
        h < 180.0 -> Triple(0.0, c, x)
        h < 240.0 -> Triple(0.0, x, c)
        h < 300.0 -> Triple(x, 0.0, c)
        else -> Triple(c, 0.0, x)
    }
    return Color((r1 + m).toFloat(), (g1 + m).toFloat(), (b1 + m).toFloat(), alpha)
}

internal fun mmAnnotatedRichText(
    raw: String,
    baseColor: Color,
    baseFontSize: Float,
    baseBold: Boolean,
    baseItalic: Boolean,
    baseUnderline: Boolean,
    baseStrike: Boolean,
): AnnotatedString {
    if (!mmLooksLikeHtml(raw)) return AnnotatedString(raw)
    val base = MmRichState(baseBold, baseItalic, baseUnderline, baseStrike)
    val stack = ArrayDeque<MmRichState>()
    stack.addLast(base)
    var state = base
    return buildAnnotatedString {
        val tokens = Regex("<[^>]*>|[^<]+").findAll(raw)
        for (token in tokens) {
            val part = token.value
            if (part.startsWith("<")) {
                val closing = mmIsClosingTag(part)
                val name = mmTagName(part)
                if (closing) {
                    when (name) {
                        "p", "div", "li" -> append('\n')
                    }
                    if (stack.size > 1) stack.removeLast()
                    state = stack.last()
                    continue
                }
                if (name == "br") {
                    append('\n')
                    continue
                }
                val styles = if (name == "span" || name == "font") {
                    mmParseCssDeclarations(mmAttrValue(part, "style") ?: "")
                } else emptyMap()
                val color = styles["color"]?.let { mmParseColor(it) } ?: if (name == "font") mmAttrValue(part, "color")?.let { mmParseColor(it) } else null
                val bg = styles["background-color"]?.let { mmParseColor(it) } ?: styles["background"]?.let { mmParseColor(it) }
                val next = when (name) {
                    "b", "strong" -> state.copy(bold = true)
                    "i", "em" -> state.copy(italic = true)
                    "u", "ins" -> state.copy(underline = true)
                    "s", "del", "strike" -> state.copy(strike = true)
                    "mark" -> state.copy(background = bg ?: Color(0xFFFFF59D))
                    else -> state.copy(
                        color = color ?: state.color,
                        background = bg ?: state.background,
                    )
                }
                state = next
                stack.addLast(next)
                continue
            }
            val text = mmDecodeEntities(part)
            if (text.isEmpty()) continue
            val span = SpanStyle(
                color = state.color ?: baseColor,
                background = state.background ?: Color.Transparent,
                fontWeight = if (state.bold) FontWeight.Bold else FontWeight.Normal,
                fontStyle = if (state.italic) FontStyle.Italic else FontStyle.Normal,
                textDecoration = when {
                    state.underline && state.strike -> TextDecoration.combine(listOf(TextDecoration.Underline, TextDecoration.LineThrough))
                    state.underline -> TextDecoration.Underline
                    state.strike -> TextDecoration.LineThrough
                    else -> null
                },
            )
            withStyle(span) { append(text) }
        }
    }.let { built ->
        // 去掉末尾多余换行
        var end = built.text.length
        while (end > 0 && built.text[end - 1] == '\n') end--
        if (end < built.text.length) built.subSequence(0, end) else built
    }
}

/** 将整段文字按给定样式包装为 HTML(节点编辑器工具栏用)。 */
internal fun mmWrapHtml(
    plain: String,
    bold: Boolean,
    italic: Boolean,
    underline: Boolean,
    strike: Boolean,
    colorHex: String?,
    bgHex: String?,
): String {
    val inner = mmEscapeHtml(plain).replace("\n", "<br>")
    val styles = ArrayList<String>()
    if (colorHex != null) styles.add("color: $colorHex")
    if (bgHex != null) styles.add("background-color: $bgHex")
    var body = inner
    if (styles.isNotEmpty()) body = "<span style=\"${styles.joinToString("; ")}\">$body</span>"
    if (strike) body = "<s>$body</s>"
    if (underline) body = "<u>$body</u>"
    if (italic) body = "<em>$body</em>"
    if (bold) body = "<strong>$body</strong>"
    return body
}

internal fun mmPlainToHtml(plain: String): String = mmEscapeHtml(plain).replace("\n", "<br>")

// ---------- 主题 ----------

internal data class MmTierStyle(
    val fillColor: String?,
    val color: String?,
    val fontSize: Float,
    val fontWeight: String,
    val fontStyle: String,
    val textDecoration: String,
    val borderColor: String?,
    val borderWidth: Float,
    val borderDasharray: String?,
    val borderRadius: Float,
    val marginX: Float,
    val marginY: Float,
    val lineColor: String?,
)

internal data class MmTheme(
    val backgroundColor: String,
    val lineColor: String,
    val lineWidth: Float,
    val lineStyle: String,
    val lineRadius: Float,
    val paddingX: Float,
    val paddingY: Float,
    val iconSize: Float,
    val associativeLineColor: String,
    val associativeLineWidth: Float,
    val associativeLineDasharray: String,
    val root: MmTierStyle,
    val second: MmTierStyle,
    val node: MmTierStyle,
)

internal data class MmNodeVisual(
    val fill: Color?,
    val border: Color?,
    val borderWidth: Float,
    val radius: Float,
    val dash: FloatArray?,
    val textColor: Color,
    val fontSize: Float,
    val bold: Boolean,
    val italic: Boolean,
    val underline: Boolean,
    val strike: Boolean,
    val lineColor: Color?,
    val paddingX: Float,
    val paddingY: Float,
    val marginX: Float,
    val marginY: Float,
    val borderDashKey: String,
)

internal fun mmDashArray(raw: String?): FloatArray? {
    val v = raw?.trim()?.lowercase(Locale.US) ?: return null
    if (v.isEmpty() || v == "none" || v == "solid") return null
    val nums = v.split(Regex("[,\\s]+")).mapNotNull { it.toFloatOrNull() }.filter { it > 0f }
    return if (nums.isEmpty()) null else nums.toFloatArray()
}

internal object MmThemes {
    val options = listOf(
        "default" to "默认",
        "classic" to "经典",
        "dark" to "深色",
        "blackGold" to "黑金",
        "avocado" to "牛油果",
        "mintGreen" to "薄荷绿",
        "blueSky" to "蓝天",
        "colored" to "多彩",
    )

    fun isValid(value: String?): Boolean = value != null && options.any { it.first == value }

    fun label(value: String): String = options.firstOrNull { it.first == value }?.second ?: "默认"

    private val defaultJson: JsonObject = Json.parseToJsonElement(
        """
        {
          "paddingX": 15, "paddingY": 5, "imgMaxWidth": 200, "imgMaxHeight": 100, "iconSize": 20,
          "lineWidth": 1, "lineColor": "#549688", "lineDasharray": "none", "lineStyle": "straight",
          "lineRadius": 5, "associativeLineWidth": 2, "associativeLineColor": "rgb(51, 51, 51)",
          "associativeLineDasharray": "6,4", "associativeLineTextColor": "rgb(51, 51, 51)",
          "associativeLineTextFontSize": 14, "backgroundColor": "#fafafa", "nodeUseLineStyle": false,
          "root": {
            "fillColor": "#549688", "color": "#fff", "fontSize": 16, "fontWeight": "bold",
            "fontStyle": "normal", "borderColor": "transparent", "borderWidth": 0,
            "borderDasharray": "none", "borderRadius": 5, "textDecoration": "none",
            "startColor": "#549688"
          },
          "second": {
            "marginX": 100, "marginY": 40, "fillColor": "#fff", "color": "#565656",
            "fontSize": 16, "fontWeight": "normal", "fontStyle": "normal", "borderColor": "#549688",
            "borderWidth": 1, "borderDasharray": "none", "borderRadius": 5, "textDecoration": "none"
          },
          "node": {
            "marginX": 50, "marginY": 0, "fillColor": "transparent", "color": "#6a6d6c",
            "fontSize": 14, "fontWeight": "normal", "fontStyle": "normal", "borderColor": "transparent",
            "borderWidth": 0, "borderDasharray": "none", "borderRadius": 5, "textDecoration": "none"
          }
        }
        """.trimIndent(),
    ).jsonObject

    private val presets: Map<String, JsonObject> = mapOf(
        "classic" to Json.parseToJsonElement(
            """{"lineColor":"#87ad7f","root":{"fillColor":"#47b262","color":"#fff","startColor":"#47b262"},"second":{"fillColor":"#ffffff","color":"#565656","borderColor":"#daech1"},"node":{"fillColor":"#a2d08f","color":"#ffffff","borderColor":"#a2d08f"}}""",
        ).jsonObject,
        "dark" to Json.parseToJsonElement(
            """{"lineColor":"#54494c","root":{"fillColor":"#3d3242","color":"#c8c0c3","startColor":"#3d3242"},"second":{"fillColor":"#54494c","color":"#c8c0c3","borderColor":"#54494c"},"node":{"fillColor":"#585062","color":"#c8c0c3","borderColor":"#585062"}}""",
        ).jsonObject,
        "blackGold" to Json.parseToJsonElement(
            """{"lineColor":"#d6b25c","root":{"fillColor":"#242018","color":"#d6b25c","startColor":"#242018"},"second":{"fillColor":"#33302c","color":"#d6b25c","borderColor":"#33302c"},"node":{"fillColor":"#33302c","color":"#ded9cd","borderColor":"#d6b25c"}}""",
        ).jsonObject,
        "avocado" to Json.parseToJsonElement(
            """{"lineColor":"#94bf8b","root":{"fillColor":"#94bf8b","color":"#ffffff","startColor":"#94bf8b"},"second":{"fillColor":"#f5f9ec","color":"#565656","borderColor":"#f5f9ec"},"node":{"fillColor":"#f5f9ec","color":"#565656","borderColor":"#f5f9ec"}}""",
        ).jsonObject,
        "mintGreen" to Json.parseToJsonElement(
            """{"lineColor":"#42b883","root":{"fillColor":"#42b883","color":"#fff","startColor":"#42b883"},"second":{"fillColor":"#f2fff9","color":"#424242","borderColor":"#f2fff9"},"node":{"fillColor":"#f2fff9","color":"#424242","borderColor":"#f2fff9"}}""",
        ).jsonObject,
        "blueSky" to Json.parseToJsonElement(
            """{"lineColor":"#67a7e0","root":{"fillColor":"#2d71c8","color":"#fff","startColor":"#2d71c8"},"second":{"fillColor":"#eef5fd","color":"#424242","borderColor":"#eef5fd"},"node":{"fillColor":"#eef5fd","color":"#424242","borderColor":"#eef5fd"}}""",
        ).jsonObject,
        "colored" to Json.parseToJsonElement(
            """{"lineColor":"#597ef7","root":{"fillColor":"#597ef7","color":"#fff","startColor":"#597ef7"},"second":{"fillColor":"#85a5ff","color":"#fff","borderColor":"#85a5ff"},"node":{"fillColor":"#d6e4ff","color":"#31465f","borderColor":"#d6e4ff"}}""",
        ).jsonObject,
        "default" to JsonObject(emptyMap()),
    )

    private fun deepMerge(base: JsonObject, override: JsonObject): JsonObject {
        val out = LinkedHashMap<String, JsonElement>()
        base.forEach { (k, v) -> out[k] = v }
        override.forEach { (key, value) ->
            val existing = out[key]
            out[key] = if (existing is JsonObject && value is JsonObject) deepMerge(existing, value) else value
        }
        return JsonObject(out)
    }

    fun darkOverlay(warm: Boolean): JsonObject = Json.parseToJsonElement(
        """
        {
          "backgroundColor": "${if (warm) "#241a12" else "#0f1a2e"}",
          "lineColor": "rgba(255, 255, 255, 0.3)",
          "root": {"fillColor": "#4a5568", "color": "#f2f5f9", "startColor": "#4a5568"},
          "second": {"fillColor": "#2a303c", "color": "#e2e8f0", "borderColor": "#4a5364"},
          "node": {"color": "#c3cbd8"}
        }
        """.trimIndent(),
    ).jsonObject

    fun mergedConfig(template: String, userConfig: JsonObject?, darkEdit: Boolean, warm: Boolean): JsonObject {
        var merged = defaultJson
        presets[template]?.let { merged = deepMerge(merged, it) }
        if (userConfig != null && userConfig.isNotEmpty()) merged = deepMerge(merged, userConfig)
        if (darkEdit) merged = deepMerge(merged, darkOverlay(warm))
        return merged
    }

    private fun tier(obj: JsonObject, fallbackMarginX: Float, fallbackMarginY: Float, fallbackFontWeight: String): MmTierStyle {
        fun s(key: String): String? = obj.primitiveString(key)
        fun f(key: String, def: Float): Float = s(key)?.toFloatOrNull() ?: def
        return MmTierStyle(
            fillColor = s("fillColor"),
            color = s("color"),
            fontSize = f("fontSize", 14f),
            fontWeight = s("fontWeight") ?: fallbackFontWeight,
            fontStyle = s("fontStyle") ?: "normal",
            textDecoration = s("textDecoration") ?: "none",
            borderColor = s("borderColor"),
            borderWidth = f("borderWidth", 0f),
            borderDasharray = s("borderDasharray"),
            borderRadius = f("borderRadius", 5f),
            marginX = f("marginX", fallbackMarginX),
            marginY = f("marginY", fallbackMarginY),
            lineColor = s("lineColor"),
        )
    }

    fun resolve(template: String, userConfig: JsonObject?, darkEdit: Boolean, warm: Boolean): MmTheme {
        val merged = mergedConfig(template, userConfig, darkEdit, warm)
        fun s(key: String): String? = merged.primitiveString(key)
        fun f(key: String, def: Float): Float = s(key)?.toFloatOrNull() ?: def
        return MmTheme(
            backgroundColor = s("backgroundColor") ?: "#fafafa",
            lineColor = s("lineColor") ?: "#549688",
            lineWidth = f("lineWidth", 1f),
            lineStyle = s("lineStyle") ?: "straight",
            lineRadius = f("lineRadius", 5f),
            paddingX = f("paddingX", 15f),
            paddingY = f("paddingY", 5f),
            iconSize = f("iconSize", 20f),
            associativeLineColor = s("associativeLineColor") ?: "rgb(51, 51, 51)",
            associativeLineWidth = f("associativeLineWidth", 2f),
            associativeLineDasharray = s("associativeLineDasharray") ?: "6,4",
            root = tier((merged["root"] as? JsonObject) ?: JsonObject(emptyMap()), 0f, 0f, "bold"),
            second = tier((merged["second"] as? JsonObject) ?: JsonObject(emptyMap()), 100f, 40f, "normal"),
            node = tier((merged["node"] as? JsonObject) ?: JsonObject(emptyMap()), 50f, 0f, "normal"),
        )
    }

    fun resolveNodeVisual(node: MmNode, depth: Int, theme: MmTheme): MmNodeVisual {
        val tier = when {
            depth <= 0 -> theme.root
            depth == 1 -> theme.second
            else -> theme.node
        }
        fun pick(key: String, base: String?): String? = node.data.primitiveString(key) ?: base
        val fillRaw = pick("fillColor", tier.fillColor)
        val colorRaw = pick("color", tier.color) ?: "#333333"
        val borderRaw = pick("borderColor", tier.borderColor)
        val fontWeight = pick("fontWeight", tier.fontWeight) ?: "normal"
        val fontStyle = pick("fontStyle", tier.fontStyle) ?: "normal"
        val decoration = pick("textDecoration", tier.textDecoration) ?: "none"
        val borderWidth = node.borderWidth ?: tier.borderWidth
        val radius = node.borderRadius ?: tier.borderRadius
        val fontSize = node.fontSize ?: tier.fontSize
        val dashRaw = node.data.primitiveString("borderDasharray") ?: tier.borderDasharray
        val padX = node.data.primitiveString("paddingX")?.toFloatOrNull() ?: theme.paddingX
        val padY = node.data.primitiveString("paddingY")?.toFloatOrNull() ?: theme.paddingY
        val borderParsed = mmParseColor(borderRaw)
        return MmNodeVisual(
            fill = mmParseColor(fillRaw),
            border = borderParsed,
            borderWidth = if (borderParsed == null) 0f else borderWidth.coerceAtLeast(0f),
            radius = radius.coerceAtLeast(0f),
            dash = mmDashArray(dashRaw),
            textColor = mmParseColor(colorRaw) ?: Color(0xFF333333),
            fontSize = fontSize.coerceIn(8f, 100f),
            bold = fontWeight == "bold" || fontWeight == "700" || fontWeight == "600",
            italic = fontStyle == "italic" || fontStyle == "oblique",
            underline = decoration.contains("underline"),
            strike = decoration.contains("line-through"),
            lineColor = mmParseColor(node.data.primitiveString("lineColor")),
            paddingX = padX,
            paddingY = padY,
            marginX = tier.marginX,
            marginY = tier.marginY,
            borderDashKey = dashRaw ?: "none",
        )
    }
}

// ---------- 节点图标(与 simple-mind-map nodeIconList 分组一致) ----------

internal data class MmIconGroup(
    val type: String,
    val name: String,
    val count: Int,
)

internal val MM_ICON_GROUPS = listOf(
    MmIconGroup("priority", "优先级图标", 10),
    MmIconGroup("progress", "进度图标", 10),
    MmIconGroup("expression", "表情图标", 20),
    MmIconGroup("sign", "标记图标", 23),
)

internal fun mmIconId(type: String, index: Int): String = "${type}_$index"

// ---------- 模板与新建 ----------

internal data class MmTemplate(
    val key: String,
    val label: String,
    val desc: String,
    val layout: String,
    val accent: Long,
    val tree: (() -> MmNode)?,
)

private fun tplNode(text: String, vararg children: MmNode): MmNode {
    val n = MmNode(
        mapOf(
            "text" to JsonPrimitive(text),
            "expand" to JsonPrimitive(true),
        ),
    )
    n.children.addAll(children)
    return n
}

internal object MmTemplates {
    val all: List<MmTemplate> = listOf(
        MmTemplate("blank", "空白脑图", "从空白开始自由创作", MmLayouts.LOGICAL, 0xFF8B95A5, null),
        MmTemplate("project", "项目计划", "目标 / 里程碑 / 任务 / 风险", MmLayouts.LOGICAL, 0xFF4F8CFF) {
            tplNode(
                "项目计划",
                tplNode("目标", tplNode("核心目标"), tplNode("成功标准")),
                tplNode("里程碑", tplNode("第一阶段"), tplNode("第二阶段")),
                tplNode("任务分解", tplNode("任务一"), tplNode("任务二")),
                tplNode("风险与依赖", tplNode("风险项"), tplNode("依赖项")),
            )
        },
        MmTemplate("weekly", "每周计划", "工作 / 家庭 / 个人", MmLayouts.LOGICAL, 0xFF4CAF7A) {
            tplNode(
                "本周计划",
                tplNode("工作", tplNode("重点工作"), tplNode("例行事务")),
                tplNode("家庭", tplNode("家庭事务"), tplNode("陪伴安排")),
                tplNode("个人", tplNode("学习提升"), tplNode("运动健康")),
            )
        },
        MmTemplate("reading", "读书笔记", "观点 / 金句 / 行动清单", MmLayouts.LOGICAL, 0xFFE09A3E) {
            tplNode(
                "读书笔记",
                tplNode("基本信息", tplNode("书名"), tplNode("作者")),
                tplNode("核心观点", tplNode("观点一"), tplNode("观点二")),
                tplNode("金句摘录", tplNode("摘录一")),
                tplNode("行动清单", tplNode("实践一")),
            )
        },
        MmTemplate("meeting", "会议记录", "议题 / 结论 / 待办", MmLayouts.LOGICAL, 0xFF8E6CE0) {
            tplNode(
                "会议记录",
                tplNode("会议信息", tplNode("时间与地点"), tplNode("参与人")),
                tplNode("讨论议题", tplNode("议题一"), tplNode("议题二")),
                tplNode("结论", tplNode("结论一")),
                tplNode("待办事项", tplNode("事项一（负责人 / 截止）")),
            )
        },
        MmTemplate("problem", "问题分析", "鱼骨图：现象 / 原因 / 对策", MmLayouts.FISHBONE, 0xFFE05C5C) {
            tplNode(
                "问题分析",
                tplNode("现象", tplNode("现象一"), tplNode("现象二")),
                tplNode("原因", tplNode("原因一"), tplNode("原因二")),
                tplNode("对策", tplNode("对策一")),
                tplNode("验证", tplNode("验证标准")),
            )
        },
        MmTemplate("trip", "家庭旅行", "目的地 / 行程 / 预算 / 装备", MmLayouts.LOGICAL, 0xFF38A8B8) {
            tplNode(
                "家庭旅行",
                tplNode("目的地", tplNode("候选一"), tplNode("候选二")),
                tplNode("行程安排", tplNode("第一天"), tplNode("第二天")),
                tplNode("预算", tplNode("交通住宿"), tplNode("餐饮门票")),
                tplNode("装备清单", tplNode("证件文件"), tplNode("生活用品")),
            )
        },
    )

    fun build(key: String): MmTemplate = all.firstOrNull { it.key == key } ?: all.first()
}

// ---------- 时间格式化 ----------

internal fun mmFormatListTime(raw: String?): String {
    if (raw.isNullOrBlank()) return "-"
    val normalized = raw.replace('T', ' ')
    return normalized.take(16)
}

internal fun mmTimeHHmm(raw: String?): String {
    if (raw.isNullOrBlank()) return if (raw == null) "" else "-"
    val timePart = raw.substringAfter('T', raw)
    return timePart.take(5)
}

// ---------- Canvas 辅助:文字折行估算(供 SVG/PNG/PDF 导出) ----------

internal fun mmEstimateCharWidth(ch: Char, fontSize: Float): Float {
    return when {
        ch == '\t' -> fontSize * 2f
        ch.code > 0x2E80 -> fontSize
        ch == ' ' -> fontSize * 0.3f
        ch in "ilI.,:;'|!()[]{}" -> fontSize * 0.3f
        ch in "mwMW@" -> fontSize * 0.85f
        ch.isUpperCase() -> fontSize * 0.68f
        else -> fontSize * 0.55f
    }
}

internal fun mmWrapLines(text: String, fontSize: Float, maxWidth: Float): List<String> {
    if (text.isEmpty()) return listOf("")
    val out = ArrayList<String>()
    val limit = max(maxWidth, fontSize)
    rawParagraphs(text).forEach { paragraph ->
        if (paragraph.isEmpty()) {
            out.add("")
            return@forEach
        }
        val sb = StringBuilder()
        var width = 0f
        for (ch in paragraph) {
            val w = mmEstimateCharWidth(ch, fontSize)
            if (width + w > limit && sb.isNotEmpty()) {
                out.add(sb.toString())
                sb.setLength(0)
                width = 0f
            }
            sb.append(ch)
            width += w
        }
        out.add(sb.toString())
    }
    return if (out.isEmpty()) listOf("") else out
}

private fun rawParagraphs(text: String): List<String> = text.replace("\r\n", "\n").replace('\r', '\n').split('\n')

internal fun mmColorHex(color: Color?): String? {
    if (color == null) return null
    return String.format(
        Locale.US,
        "#%02x%02x%02x",
        (color.red * 255f + 0.5f).toInt().coerceIn(0, 255),
        (color.green * 255f + 0.5f).toInt().coerceIn(0, 255),
        (color.blue * 255f + 0.5f).toInt().coerceIn(0, 255),
    )
}

/** 图形学近似:返回某方向单位向量(供鱼骨图等简单绘制)。 */
@Suppress("unused")
internal fun mmDirVector(angleDeg: Float): Pair<Float, Float> {
    val rad = Math.toRadians(angleDeg.toDouble())
    return sin(rad).toFloat() to -cos(rad).toFloat()
}
