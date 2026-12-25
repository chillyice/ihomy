package top.ihomy.app.nativeclient.features.blog

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.theme.Palette

/** 原生 Markdown 块级模型:对齐 Web utils/markdown.js 的 markdown-it 常用语法。 */
sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data class Code(val lang: String, val text: String) : MdBlock
    data class Quote(val text: String) : MdBlock
    data class ListBlock(val ordered: Boolean, val items: List<MdListItem>) : MdBlock
    data class Table(val headers: List<String>, val rows: List<List<String>>) : MdBlock
    data class Image(val url: String, val alt: String) : MdBlock
    data object Rule : MdBlock
}

data class MdListItem(val level: Int, val marker: String, val text: String)

private val HEADING_RE = Regex("^(#{1,6})\\s+(.*)$")
private val HR_RE = Regex("^([-*_])(\\s*\\1){2,}\\s*$")
private val UL_RE = Regex("^(\\s*)([-*+])\\s+(.*)$")
private val OL_RE = Regex("^(\\s*)(\\d+)\\.\\s+(.*)$")
private val IMAGE_RE = Regex("^!\\[([^\\]]*)]\\(([^)\\s]+)(?:\\s+\"[^\"]*\")?\\)$")
private val TABLE_SEP_RE = Regex("^\\s*\\|?\\s*:?-{2,}:?\\s*(\\|\\s*:?-{2,}:?\\s*)*\\|?\\s*$")

/** 与 Web 相同思路的块级解析,供详情页正文与目录共用。 */
fun parseMarkdown(source: String?): List<MdBlock> {
    val text = (source ?: "").replace("\r\n", "\n").replace('\r', '\n')
    if (text.isBlank()) return emptyList()
    val lines = text.split('\n')
    val blocks = mutableListOf<MdBlock>()
    var i = 0
    while (i < lines.size) {
        val line = lines[i]
        if (line.isBlank()) {
            i++
            continue
        }
        val fence = Regex("^\\s*```(.*)$").find(line)
        if (fence != null) {
            val lang = fence.groupValues[1].trim()
            val code = mutableListOf<String>()
            i++
            while (i < lines.size && !lines[i].trimStart().startsWith("```")) {
                code.add(lines[i])
                i++
            }
            if (i < lines.size) i++
            blocks.add(MdBlock.Code(lang, code.joinToString("\n")))
            continue
        }
        val heading = HEADING_RE.find(line)
        if (heading != null) {
            blocks.add(MdBlock.Heading(heading.groupValues[1].length, heading.groupValues[2].trim()))
            i++
            continue
        }
        if (HR_RE.matches(line.trim())) {
            blocks.add(MdBlock.Rule)
            i++
            continue
        }
        val image = IMAGE_RE.find(line.trim())
        if (image != null) {
            blocks.add(MdBlock.Image(image.groupValues[2], image.groupValues[1]))
            i++
            continue
        }
        if (line.trimStart().startsWith(">")) {
            val quote = mutableListOf<String>()
            while (i < lines.size && lines[i].trimStart().startsWith(">")) {
                quote.add(lines[i].trimStart().removePrefix(">").trimStart())
                i++
            }
            blocks.add(MdBlock.Quote(quote.joinToString("\n").trim()))
            continue
        }
        if (line.contains('|') && i + 1 < lines.size && TABLE_SEP_RE.matches(lines[i + 1])) {
            val headers = splitTableRow(lines[i])
            val rows = mutableListOf<List<String>>()
            i += 2
            while (i < lines.size && lines[i].contains('|') && lines[i].isNotBlank()) {
                rows.add(splitTableRow(lines[i]))
                i++
            }
            blocks.add(MdBlock.Table(headers, rows))
            continue
        }
        if (UL_RE.find(line) != null || OL_RE.find(line) != null) {
            val ordered = OL_RE.find(line) != null
            val items = mutableListOf<MdListItem>()
            while (i < lines.size) {
                val cur = lines[i]
                val ul = UL_RE.find(cur)
                val ol = OL_RE.find(cur)
                if (ul == null && ol == null) break
                val indent = (ul ?: ol)!!.groupValues[1].length
                val level = indent / 2
                val marker = ul?.groupValues?.get(2) ?: (ol?.groupValues?.get(2) ?: "1")
                val body = ul?.groupValues?.get(3) ?: ol!!.groupValues[3]
                items.add(MdListItem(level, marker, body))
                i++
            }
            blocks.add(MdBlock.ListBlock(ordered, items))
            continue
        }
        val para = mutableListOf<String>()
        while (i < lines.size) {
            val cur = lines[i]
            if (cur.isBlank()) break
            if (para.isNotEmpty() && (HEADING_RE.matches(cur) || cur.trimStart().startsWith("```") ||
                    cur.trimStart().startsWith(">") || UL_RE.find(cur) != null || OL_RE.find(cur) != null ||
                    HR_RE.matches(cur.trim()) || IMAGE_RE.find(cur.trim()) != null)
            ) break
            para.add(cur)
            i++
        }
        blocks.add(MdBlock.Paragraph(para.joinToString("\n").trim()))
    }
    return blocks
}

private fun splitTableRow(line: String): List<String> {
    var s = line.trim()
    if (s.startsWith("|")) s = s.drop(1)
    if (s.endsWith("|")) s = s.dropLast(1)
    return s.split('|').map { it.trim() }
}

/** 对齐 Web markdown.js:h1 降级为 h2,最高到 h4。 */
fun renderedHeadingLevel(level: Int): Int = minOf(level + if (level == 1) 1 else 0, 4)

fun markdownHeadings(blocks: List<MdBlock>): List<Pair<Int, String>> =
    blocks.filterIsInstance<MdBlock.Heading>().map { renderedHeadingLevel(it.level) to it.text }

/** 行内解析:粗体/斜体/删除线/行内代码/链接,并返回样式片段。 */
fun inlineMarkdown(text: String, palette: Palette): AnnotatedString = buildAnnotatedString {
    appendInline(this, text, palette, baseWeight = null, baseItalic = false, baseStrike = false)
}

private fun appendInline(
    builder: AnnotatedString.Builder,
    text: String,
    palette: Palette,
    baseWeight: FontWeight?,
    baseItalic: Boolean,
    baseStrike: Boolean,
) {
    var i = 0
    val buffer = StringBuilder()
    fun flush() {
        if (buffer.isEmpty()) return
        var start = builder.length
        builder.append(buffer.toString())
        if (start < builder.length) {
            val style = SpanStyle(
                fontWeight = baseWeight,
                fontStyle = if (baseItalic) FontStyle.Italic else null,
                textDecoration = if (baseStrike) TextDecoration.LineThrough else null,
            )
            if (style != SpanStyle()) builder.addStyle(style, start, builder.length)
        }
        buffer.clear()
    }
    while (i < text.length) {
        val c = text[i]
        if (c == '\\' && i + 1 < text.length) {
            buffer.append(text[i + 1])
            i += 2
            continue
        }
        if (c == '`') {
            val end = text.indexOf('`', i + 1)
            if (end > i) {
                flush()
                val start = builder.length
                builder.append(text.substring(i + 1, end))
                builder.addStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                        background = palette.text.copy(alpha = 0.08f),
                        color = palette.accent,
                    ),
                    start,
                    builder.length,
                )
                i = end + 1
                continue
            }
        }
        if (c == '!' && i + 1 < text.length && text[i + 1] == '[') {
            val close = text.indexOf("](", i + 2)
            if (close > 0) {
                val end = text.indexOf(')', close + 2)
                if (end > close) {
                    val alt = text.substring(i + 2, close)
                    flush()
                    builder.append("@$alt")
                    i = end + 1
                    continue
                }
            }
        }
        if (c == '[') {
            val close = text.indexOf("](", i + 1)
            if (close > 0) {
                val end = text.indexOf(')', close + 2)
                if (end > close) {
                    flush()
                    val label = text.substring(i + 1, close)
                    val start = builder.length
                    appendInline(builder, label, palette, baseWeight, baseItalic, baseStrike)
                    builder.addStyle(
                        SpanStyle(color = palette.accent, textDecoration = TextDecoration.Underline),
                        start,
                        builder.length,
                    )
                    i = end + 1
                    continue
                }
            }
        }
        if (c == '~' && i + 1 < text.length && text[i + 1] == '~') {
            val end = text.indexOf("~~", i + 2)
            if (end > i) {
                flush()
                appendInline(builder, text.substring(i + 2, end), palette, baseWeight, baseItalic, true)
                i = end + 2
                continue
            }
        }
        if (c == '*' || c == '_') {
            val double = i + 1 < text.length && text[i + 1] == c
            if (double) {
                val end = text.indexOf("$c$c", i + 2)
                if (end > i) {
                    flush()
                    appendInline(builder, text.substring(i + 2, end), palette, FontWeight.Bold, baseItalic, baseStrike)
                    i = end + 2
                    continue
                }
            }
            val end = text.indexOf(c, i + 1)
            if (end > i && end > i + 1) {
                flush()
                appendInline(builder, text.substring(i + 1, end), palette, baseWeight, true, baseStrike)
                i = end + 1
                continue
            }
        }
        buffer.append(c)
        i++
    }
    flush()
}

/** 代码块基础高亮:注释/字符串/数字/常见关键字,贴近 highlight.js 深色面板配色。 */
private fun highlightCode(code: String, lang: String): AnnotatedString = buildAnnotatedString {
    val keyword = Color(0xFFFF7B72)
    val string = Color(0xFFA5D6FF)
    val number = Color(0xFF79C0FF)
    val comment = Color(0xFF8B9BB0)
    val title = Color(0xFFD2A8FF)
    val typeColor = Color(0xFFFFA657)
    val tagColor = Color(0xFF7EE787)
    val keywords = setOf(
        "fun", "val", "var", "class", "object", "interface", "if", "else", "when", "for", "while", "return",
        "import", "package", "try", "catch", "finally", "throw", "true", "false", "null", "const", "let",
        "function", "async", "await", "export", "default", "public", "private", "void", "new", "this",
        "def", "lambda", "from", "with", "SELECT", "FROM", "WHERE", "INSERT", "UPDATE", "DELETE",
    )
    val isMarkup = lang.lowercase() in setOf("html", "xml", "vue", "svg")
    var i = 0
    while (i < code.length) {
        val ch = code[i]
        if (ch == '/' && i + 1 < code.length && code[i + 1] == '/' || ch == '#' && !isMarkup &&
            (i == 0 || code[i - 1] == '\n' || code[i - 1] == ' ' || code[i - 1] == '\t')
        ) {
            val end = code.indexOf('\n', i).let { if (it < 0) code.length else it }
            pushStyle(SpanStyle(color = comment, fontStyle = FontStyle.Italic))
            append(code.substring(i, end))
            pop()
            i = end
            continue
        }
        if (ch == '"' || ch == '\'' || ch == '`') {
            var j = i + 1
            while (j < code.length && code[j] != ch) {
                if (code[j] == '\\') j++
                j++
            }
            val end = (j + 1).coerceAtMost(code.length)
            pushStyle(SpanStyle(color = string))
            append(code.substring(i, end))
            pop()
            i = end
            continue
        }
        if (isMarkup && ch == '<') {
            val end = code.indexOf('>', i).let { if (it < 0) code.length else it + 1 }
            pushStyle(SpanStyle(color = tagColor))
            append(code.substring(i, end))
            pop()
            i = end
            continue
        }
        if (ch.isDigit() && (i == 0 || !code[i - 1].isLetterOrDigit())) {
            var j = i
            while (j < code.length && (code[j].isLetterOrDigit() || code[j] == '.' || code[j] == 'x')) j++
            pushStyle(SpanStyle(color = number))
            append(code.substring(i, j))
            pop()
            i = j
            continue
        }
        if (ch.isLetter() || ch == '_') {
            var j = i
            while (j < code.length && (code[j].isLetterOrDigit() || code[j] == '_')) j++
            val word = code.substring(i, j)
            val next = code.getOrNull(j)
            val prev = code.getOrNull(i - 1)
            val color = when {
                word in keywords -> keyword
                next == '(' -> title
                word.firstOrNull()?.isUpperCase() == true && prev != '.' -> typeColor
                else -> null
            }
            if (color != null) {
                pushStyle(SpanStyle(color = color))
                append(word)
                pop()
            } else {
                append(word)
            }
            i = j
            continue
        }
        append(ch)
        i++
    }
}

/** 正文渲染:对齐 styles/markdown.css 的排版(字号/行高/间距/深色代码面板)。 */
@Composable
fun MarkdownView(
    blocks: List<MdBlock>,
    modifier: Modifier = Modifier,
    headingModifiers: ((Int) -> Modifier)? = null,
) {
    val palette = LocalPalette.current
    var headingIndex = 0
    Column(modifier = modifier) {
        blocks.forEach { block ->
            when (block) {
                is MdBlock.Heading -> {
                    val idx = headingIndex++
                    val level = renderedHeadingLevel(block.level)
                    val size = when (level) {
                        1 -> 24
                        2 -> 20
                        3 -> 17
                        4 -> 15
                        else -> 14
                    }
                    val top = when (level) {
                        1 -> 18
                        2 -> 24
                        3 -> 20
                        else -> 16
                    }
                    Text(
                        text = inlineMarkdown(block.text, palette),
                        color = palette.primary,
                        fontSize = size.sp,
                        lineHeight = (size * 1.5f).sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = top.dp, bottom = 8.dp)
                            .then(headingModifiers?.invoke(idx) ?: Modifier),
                    )
                }
                is MdBlock.Paragraph -> Text(
                    text = inlineMarkdown(block.text, palette),
                    color = palette.text,
                    fontSize = 15.sp,
                    lineHeight = 27.sp,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                )
                is MdBlock.Code -> Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF1E2A3A))
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                ) {
                    Text(
                        text = highlightCode(block.text, block.lang),
                        color = Color(0xFFE8DCC8),
                        fontSize = 13.sp,
                        lineHeight = 21.sp,
                        fontFamily = FontFamily.Monospace,
                        softWrap = false,
                    )
                }
                is MdBlock.Quote -> Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp)
                        .height(IntrinsicSize.Min)
                        .clip(RoundedCornerShape(topEnd = 8.dp, bottomEnd = 8.dp))
                        .background(palette.accent.copy(alpha = 0.05f)),
                ) {
                    Box(modifier = Modifier.width(4.dp).fillMaxHeight().background(palette.accent))
                    Text(
                        text = inlineMarkdown(block.text, palette),
                        color = palette.text,
                        fontSize = 15.sp,
                        lineHeight = 27.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
                is MdBlock.ListBlock -> Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    block.items.forEachIndexed { index, item ->
                        Row(modifier = Modifier.fillMaxWidth().padding(start = (24 + item.level * 22).dp)) {
                            Text(
                                text = if (block.ordered) "${item.marker}." else listBullet(item.level),
                                color = palette.text,
                                fontSize = 15.sp,
                                lineHeight = 27.sp,
                                modifier = Modifier.width(24.dp),
                            )
                            Text(
                                text = inlineMarkdown(item.text, palette),
                                color = palette.text,
                                fontSize = 15.sp,
                                lineHeight = 27.sp,
                            )
                        }
                    }
                }
                is MdBlock.Table -> Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp)
                        .horizontalScroll(rememberScrollState()),
                ) {
                    Column(
                        modifier = Modifier
                            .border(1.dp, palette.border, RoundedCornerShape(6.dp))
                            .clip(RoundedCornerShape(6.dp)),
                    ) {
                        TableRow(headers = block.headers, isHeader = true)
                        block.rows.forEach { row ->
                            TableRow(headers = row, isHeader = false, fallbackCount = block.headers.size)
                        }
                    }
                }
                is MdBlock.Image -> AsyncImage(
                    model = AppConfig.fileUrl(block.url),
                    contentDescription = block.alt,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.dp)
                        .clip(RoundedCornerShape(8.dp)),
                )
                MdBlock.Rule -> Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 20.dp)
                        .height(1.dp)
                        .background(palette.border),
                )
            }
        }
    }
}

private fun listBullet(level: Int): String = when (level) {
    0 -> "•"
    1 -> "◦"
    else -> "▪"
}

@Composable
private fun TableRow(headers: List<String>, isHeader: Boolean, fallbackCount: Int = headers.size) {
    val palette = LocalPalette.current
    Row(
        modifier = Modifier.background(if (isHeader) palette.bg2.copy(alpha = 0.6f) else Color.Transparent),
    ) {
        for (idx in 0 until maxOf(headers.size, fallbackCount)) {
            val cell = headers.getOrNull(idx).orEmpty()
            Box(
                modifier = Modifier
                    .width(140.dp)
                    .border(0.5.dp, palette.border)
                    .padding(horizontal = 13.dp, vertical = 8.dp),
            ) {
                Text(
                    text = inlineMarkdown(cell, palette),
                    color = if (isHeader) palette.primary else palette.text,
                    fontSize = 14.sp,
                    lineHeight = 22.sp,
                    fontWeight = if (isHeader) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
        }
    }
}
