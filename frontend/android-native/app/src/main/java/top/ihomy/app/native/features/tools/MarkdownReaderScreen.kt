package top.ihomy.app.nativeclient.features.tools

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpCard
import top.ihomy.app.nativeclient.core.design.EpGlyph
import top.ihomy.app.nativeclient.core.design.EpGlyphIcon
import top.ihomy.app.nativeclient.core.design.EpScaffold
import top.ihomy.app.nativeclient.core.design.EpTabletToolbarActions
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.ToolbarLeft
import top.ihomy.app.nativeclient.core.design.ToolbarRight
import top.ihomy.app.nativeclient.core.design.WebToolbar
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.theme.Palette

// ---------- Markdown AST ----------

internal data class MdRef(val href: String, val title: String?)

internal sealed interface MdInline {
    data class Text(val text: String) : MdInline
    data class Code(val text: String) : MdInline
    data class Strong(val children: List<MdInline>) : MdInline
    data class Em(val children: List<MdInline>) : MdInline
    data class Del(val children: List<MdInline>) : MdInline
    data class Link(val href: String, val children: List<MdInline>) : MdInline
    data class Image(val src: String, val alt: String) : MdInline
    data object SoftBreak : MdInline
    data object HardBreak : MdInline
}

internal data class MdListItem(val blocks: List<MdBlock>, val task: Boolean? = null)

internal sealed interface MdBlock {
    data class Heading(val level: Int, val id: String, val children: List<MdInline>) : MdBlock
    data class Paragraph(val children: List<MdInline>) : MdBlock
    data class CodeBlock(val language: String, val code: String) : MdBlock
    data class Quote(val blocks: List<MdBlock>) : MdBlock
    data class ListBlock(val ordered: Boolean, val start: Int, val items: List<MdListItem>) : MdBlock
    data class Table(
        val headers: List<List<MdInline>>,
        val aligns: List<String?>,
        val rows: List<List<List<MdInline>>>,
    ) : MdBlock
    data object Hr : MdBlock
}

// ---------- Markdown 解析与 HTML 生成 ----------

internal object MarkdownLogic {
    const val MAX_FILE_SIZE = 10 * 1024 * 1024

    data class FileResult(val name: String, val content: String?, val error: String?)

    private val BLOCK_TAGS = setOf(
        "address", "article", "aside", "base", "basefont", "blockquote", "body", "caption", "center",
        "col", "colgroup", "dd", "details", "dialog", "dir", "div", "dl", "dt", "fieldset", "figcaption",
        "figure", "footer", "form", "frame", "frameset", "h1", "h2", "h3", "h4", "h5", "h6", "head",
        "header", "hr", "html", "iframe", "legend", "li", "link", "main", "menu", "menuitem", "nav",
        "noframes", "ol", "optgroup", "option", "p", "param", "pre", "script", "search", "section",
        "style", "summary", "table", "tbody", "td", "tfoot", "th", "thead", "title", "tr", "track", "ul",
    )

    private val LANGUAGE_ALIASES = mapOf(
        "js" to "javascript", "jsx" to "javascript", "mjs" to "javascript", "cjs" to "javascript",
        "ts" to "typescript", "tsx" to "typescript", "html" to "xml", "htm" to "xml", "svg" to "xml",
        "vue" to "xml", "sh" to "bash", "zsh" to "bash", "shell" to "bash", "console" to "bash",
        "yml" to "yaml", "md" to "markdown", "py" to "python", "docker" to "dockerfile",
        "jsonc" to "json", "toml" to "ini", "text" to "plaintext", "txt" to "plaintext",
    )

    private val SUPPORTED_HIGHLIGHT = setOf(
        "bash", "css", "diff", "dockerfile", "go", "ini", "java", "javascript", "json", "kotlin",
        "less", "markdown", "nginx", "plaintext", "python", "scss", "sql", "typescript", "xml",
        "yaml",
    )

    fun normalizeLanguage(raw: String?): String {
        val lang = raw.orEmpty().trim().lowercase()
        if (lang.isEmpty()) return ""
        return LANGUAGE_ALIASES[lang] ?: lang
    }

    fun highlightLanguageSupported(normalized: String): Boolean = normalized in SUPPORTED_HIGHLIGHT

    fun resolveUrl(src: String): String? {
        val raw = src.trim()
        if (raw.isEmpty()) return null
        val lower = raw.lowercase()
        if (lower.startsWith("http://") || lower.startsWith("https://")) return raw
        if (lower.startsWith("data:image/png") || lower.startsWith("data:image/jpeg") ||
            lower.startsWith("data:image/gif") || lower.startsWith("data:image/webp")
        ) return raw
        if (lower.startsWith("javascript:") || lower.startsWith("vbscript:") || lower.startsWith("data:")) return null
        if (lower.startsWith("#")) return null
        return AppConfig.fileUrl(raw)
    }

    fun safeLinkUrl(href: String): String? {
        val raw = decodeEntities(href).trim()
        if (raw.isEmpty()) return null
        val cleaned = raw.filter { it.code >= 0x20 }
        val lower = cleaned.lowercase()
        if (lower.startsWith("javascript:") || lower.startsWith("vbscript:") || lower.startsWith("data:")) return null
        if (lower.startsWith("http://") || lower.startsWith("https://") || lower.startsWith("mailto:") ||
            lower.startsWith("tel:")
        ) return cleaned
        return if (cleaned.startsWith("#") || cleaned.startsWith("/") || cleaned.startsWith("./") ||
            cleaned.startsWith("../") || cleaned.contains("://")
        ) {
            if (cleaned.contains("://") && !lower.startsWith("http://") && !lower.startsWith("https://") &&
                !lower.startsWith("mailto:") && !lower.startsWith("tel:")
            ) null else cleaned
        } else {
            // 相对地址按站点根解析
            AppConfig.fileUrl(cleaned)
        }
    }

    // ----- 文件读取(SAF) -----

    fun readMarkdownFile(context: Context, uri: Uri): FileResult {
        var displayName = "未命名.md"
        var declaredSize = -1L
        try {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIndex >= 0 && !cursor.isNull(nameIndex)) {
                        displayName = cursor.getString(nameIndex) ?: displayName
                    }
                    if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                        declaredSize = cursor.getLong(sizeIndex)
                    }
                }
            }
        } catch (_: Exception) {
            // 查询失败时继续读取
        }
        if (displayName.isBlank()) {
            displayName = uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: "未命名.md"
        }

        val lowerName = displayName.lowercase()
        val extensionOk = lowerName.endsWith(".md") || lowerName.endsWith(".markdown") || lowerName.endsWith(".txt")
        if (!extensionOk) {
            val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull()?.lowercase().orEmpty()
            if (mime != "text/markdown" && mime != "text/x-markdown" && mime != "text/plain") {
                return FileResult(displayName, null, "invalidFormat")
            }
        }
        if (declaredSize > MAX_FILE_SIZE) {
            return FileResult(displayName, null, "fileTooLarge")
        }

        return try {
            val input = context.contentResolver.openInputStream(uri)
                ?: return FileResult(displayName, null, "readFailed")
            input.use { stream ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val read = stream.read(buffer)
                    if (read < 0) break
                    output.write(buffer, 0, read)
                    if (output.size() > MAX_FILE_SIZE) {
                        return FileResult(displayName, null, "fileTooLarge")
                    }
                }
                var text = output.toByteArray().toString(Charsets.UTF_8)
                if (text.startsWith("\uFEFF")) text = text.substring(1)
                FileResult(displayName, text, null)
            }
        } catch (_: Exception) {
            FileResult(displayName, null, "readFailed")
        }
    }

    // ----- 解析入口 -----

    fun parse(src: String): List<MdBlock> {
        if (src.isEmpty()) return emptyList()
        val normalized = src.replace("\r\n", "\n").replace('\r', '\n')
        val rawLines = normalized.split('\n')
        val (refs, cleanedLines) = extractReferences(rawLines)
        val ids = mutableMapOf<String, Int>()
        return parseBlocks(cleanedLines, refs, ids)
    }

    fun renderHtml(blocks: List<MdBlock>): String = blocks.joinToString("\n") { renderBlockHtml(it) }

    private data class RefDef(val href: String, val title: String?)

    private fun normalizeRefLabel(label: String): String =
        label.trim().lowercase().replace(Regex("\\s+"), " ")

    private fun extractReferences(rawLines: List<String>): Pair<Map<String, MdRef>, List<String>> {
        val refs = mutableMapOf<String, MdRef>()
        val lines = rawLines.toMutableList()
        var fenceChar: Char? = null
        var fenceLen = 0
        val defRegex = Regex("^ {0,3}\\[([^\\]]+)\\]:[ \\t]*(\\S+)(?:[ \\t]+(?:\"([^\"]*)\"|'([^']*)'|\\(([^)]*)\\)))?[ \\t]*$")
        for (index in lines.indices) {
            val line = lines[index]
            val trimmedStart = line.trimStart(' ')
            val indent = line.length - trimmedStart.length
            val fenceMatch = Regex("^(`{3,}|~{3,})").find(trimmedStart)
            if (fenceMatch != null && indent <= 3) {
                val marker = fenceMatch.groupValues[1]
                if (fenceChar == null) {
                    fenceChar = marker[0]
                    fenceLen = marker.length
                } else if (marker[0] == fenceChar && marker.length >= fenceLen && trimmedStart.substring(marker.length).isBlank()) {
                    fenceChar = null
                    fenceLen = 0
                }
                continue
            }
            if (fenceChar != null) continue
            val def = defRegex.matchEntire(line) ?: continue
            val label = normalizeRefLabel(def.groupValues[1])
            val href = def.groupValues[2].trim().removeSurrounding("<", ">")
            val title = listOf(3, 4, 5).map { def.groupValues[it] }.firstOrNull { it.isNotEmpty() }
            if (label.isNotEmpty()) {
                refs.putIfAbsent(label, MdRef(decodeEntities(href), title?.let { decodeEntities(it) }))
                lines[index] = ""
            }
        }
        return refs to lines
    }

    private fun leadingSpaces(line: String): Int {
        var count = 0
        while (count < line.length && line[count] == ' ') count++
        return count
    }

    private data class ListMarker(
        val ordered: Boolean,
        val start: Int,
        val delimiter: String,
        val leading: Int,
        val markerLength: Int,
        val contentIndent: Int,
        val content: String,
    )

    private fun matchListMarker(line: String): ListMarker? {
        val leading = leadingSpaces(line)
        val rest = line.substring(leading)
        if (rest.isEmpty()) return null
        val first = rest[0]
        if (first == '-' || first == '+' || first == '*') {
            if (rest.length > 1 && rest[1] != ' ' && rest[1] != '\t') return null
            val afterMarker = rest.substring(1)
            val spaces = afterMarker.takeWhile { it == ' ' || it == '\t' }
            val content = afterMarker.substring(spaces.length)
            if (spaces.isEmpty() && content.isNotEmpty()) return null
            val indent = leading + 1 + maxOf(1, spaces.length.coerceAtMost(4))
            return ListMarker(false, 1, first.toString(), leading, 1, indent, content)
        }
        if (first.isDigit()) {
            var pos = 0
            while (pos < rest.length && rest[pos].isDigit() && pos < 9) pos++
            if (pos == 0 || pos >= rest.length) return null
            val delim = rest[pos]
            if (delim != '.' && delim != ')') return null
            if (pos + 1 < rest.length && rest[pos + 1] != ' ' && rest[pos + 1] != '\t') return null
            val start = rest.substring(0, pos).toLongOrNull()?.coerceAtMost(Int.MAX_VALUE.toLong())?.toInt() ?: 1
            val afterMarker = rest.substring(pos + 1)
            val spaces = afterMarker.takeWhile { it == ' ' || it == '\t' }
            val content = afterMarker.substring(spaces.length)
            if (spaces.isEmpty() && content.isNotEmpty()) return null
            val markerLength = pos + 1
            val indent = leading + markerLength + maxOf(1, spaces.length.coerceAtMost(4))
            return ListMarker(true, start, delim.toString(), leading, markerLength, indent, content)
        }
        return null
    }

    private val FENCE_OPEN = Regex("^ {0,3}(`{3,}|~{3,})(.*)$")
    private val ATX_RE = Regex("^ {0,3}(#{1,6})(?:[ \\t]+(.*))?$")
    private val HR_RE = Regex("^ {0,3}([-*_])(?:[ \\t]*\\1){2,}[ \\t]*$")
    private val SETEXT_RE = Regex("^ {0,3}(=+|-+)[ \\t]*$")
    private val QUOTE_RE = Regex("^ {0,3}> ?(.*)$")
    private val HTML_BLOCK_START = Regex("^ {0,3}<(?:!--|/?([A-Za-z][A-Za-z0-9-]*)(?:[\\s/>]|$))")

    private fun isFenceClose(line: String, char: Char, minLen: Int): Boolean {
        val trimmed = line.trimStart(' ')
        if (line.length - trimmed.length > 3) return false
        if (trimmed.isEmpty() || trimmed[0] != char) return false
        val run = trimmed.takeWhile { it == char }.length
        return run >= minLen && trimmed.substring(run).isBlank()
    }

    private fun isHtmlBlockStart(line: String): Boolean {
        val match = HTML_BLOCK_START.matchEntire(line)
        if (match != null) {
            val tag = match.groupValues[1].lowercase()
            if (line.trimStart().startsWith("<!--")) return true
            if (tag.isNotEmpty() && tag in BLOCK_TAGS) return true
        }
        return false
    }

    private fun parseTableDelimiter(line: String): List<String?>? {
        if (!line.contains('|') || !line.contains('-')) return null
        val cells = splitTableRow(line)
        if (cells.isEmpty()) return null
        val aligns = mutableListOf<String?>()
        for (cell in cells) {
            val t = cell.trim()
            if (!Regex("^:?-+:?$").matches(t)) return null
            val left = t.startsWith(":")
            val right = t.endsWith(":")
            aligns.add(
                when {
                    left && right -> "center"
                    left -> "left"
                    right -> "right"
                    else -> null
                },
            )
        }
        return aligns
    }

    private fun splitTableRow(line: String): List<String> {
        var text = line.trim()
        if (text.startsWith("|")) text = text.substring(1)
        if (text.endsWith("|") && !text.endsWith("\\|")) text = text.dropLast(1)
        val cells = mutableListOf<String>()
        val current = StringBuilder()
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c == '\\' && i + 1 < text.length && text[i + 1] == '|') {
                current.append('|')
                i += 2
            } else if (c == '|') {
                cells.add(current.toString().trim())
                current.clear()
                i++
            } else {
                current.append(c)
                i++
            }
        }
        cells.add(current.toString().trim())
        return cells
    }

    private fun parseBlocks(
        lines: List<String>,
        refs: Map<String, MdRef>,
        ids: MutableMap<String, Int>,
    ): List<MdBlock> {
        val blocks = mutableListOf<MdBlock>()
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            if (line.isBlank()) {
                i++
                continue
            }

            // 围栏代码块
            val fence = FENCE_OPEN.matchEntire(line)
            if (fence != null) {
                val marker = fence.groupValues[1]
                val markerChar = marker[0]
                val info = fence.groupValues[2].trim()
                val indent = leadingSpaces(line)
                val codeLines = mutableListOf<String>()
                i++
                while (i < lines.size) {
                    if (isFenceClose(lines[i], markerChar, marker.length)) {
                        i++
                        break
                    }
                    val codeLine = lines[i]
                    codeLines.add(if (codeLine.length >= indent) codeLine.drop(indent) else codeLine.trimStart())
                    i++
                }
                val lang = normalizeLanguage(info.split(Regex("\\s+")).firstOrNull())
                blocks.add(MdBlock.CodeBlock(lang, codeLines.joinToString("\n")))
                continue
            }

            // ATX 标题
            val atx = ATX_RE.matchEntire(line)
            if (atx != null) {
                val depth = atx.groupValues[1].length
                val level = minOf(depth + if (depth == 1) 1 else 0, 4)
                var rawContent = atx.groupValues[2].trim()
                rawContent = rawContent.replace(Regex("[ \\t]+#+[ \\t]*$"), "").trim()
                val children = parseInline(rawContent, refs)
                val id = headingId(plainText(children), ids)
                blocks.add(MdBlock.Heading(level, id, children))
                i++
                continue
            }

            if (HR_RE.matches(line)) {
                blocks.add(MdBlock.Hr)
                i++
                continue
            }

            // 引用块
            if (QUOTE_RE.matches(line)) {
                val quoteLines = mutableListOf<String>()
                while (i < lines.size) {
                    val match = QUOTE_RE.matchEntire(lines[i])
                    if (match != null) {
                        quoteLines.add(match.groupValues[1])
                        i++
                    } else if (lines[i].isBlank()) {
                        break
                    } else {
                        // 惰性续行
                        quoteLines.add(lines[i].trimStart())
                        i++
                    }
                }
                val inner = parseBlocks(quoteLines, refs, ids)
                if (inner.isNotEmpty()) blocks.add(MdBlock.Quote(inner))
                continue
            }

            // 列表
            val listMarker = matchListMarker(line)
            if (listMarker != null && listMarker.leading <= 3) {
                val ordered = listMarker.ordered
                val delimiter = listMarker.delimiter
                val start = listMarker.start
                val baseIndent = listMarker.leading
                val items = mutableListOf<MdListItem>()
                while (i < lines.size) {
                    val current = lines[i]
                    if (current.isBlank()) break
                    val marker = matchListMarker(current) ?: break
                    if (marker.leading > baseIndent + 1) break
                    if (marker.ordered != ordered) break
                    if (ordered && marker.delimiter != delimiter && items.isNotEmpty()) break
                    if (!ordered && marker.delimiter != delimiter && items.isNotEmpty()) break

                    val itemLines = mutableListOf<String>()
                    val contentIndent = marker.contentIndent
                    itemLines.add(marker.content)
                    i++
                    var pendingBlank = false
                    while (i < lines.size) {
                        val raw = lines[i]
                        if (raw.isBlank()) {
                            pendingBlank = true
                            i++
                            continue
                        }
                        val indent = leadingSpaces(raw)
                        val nextMarker = matchListMarker(raw)
                        if (indent <= baseIndent + 1 && nextMarker != null) break
                        if (indent >= contentIndent) {
                            if (pendingBlank) {
                                itemLines.add("")
                                pendingBlank = false
                            }
                            itemLines.add(raw.drop(contentIndent.coerceAtMost(indent)))
                            i++
                        } else if (indent > baseIndent && nextMarker != null) {
                            // 进一步缩进的嵌套列表
                            if (pendingBlank) {
                                itemLines.add("")
                                pendingBlank = false
                            }
                            itemLines.add(raw.drop((baseIndent + 2).coerceAtMost(indent)))
                            i++
                        } else if (!pendingBlank) {
                            // 惰性续行
                            itemLines.add(raw.trimStart())
                            i++
                        } else {
                            break
                        }
                    }
                    while (itemLines.isNotEmpty() && itemLines.last().isBlank()) itemLines.removeAt(itemLines.size - 1)
                    val itemBlocks = parseBlocks(itemLines, refs, ids)
                    items.add(detectTaskItem(itemBlocks))
                    // 跳过项之间的空行,继续检查下一个同级项
                    while (i < lines.size && lines[i].isBlank()) i++
                    val nextLine = lines.getOrNull(i) ?: break
                    val peek = matchListMarker(nextLine)
                    if (peek == null || peek.ordered != ordered || peek.leading > baseIndent + 1) break
                    if (ordered && peek.delimiter != delimiter) break
                    if (!ordered && peek.delimiter != delimiter) break
                }
                if (items.isNotEmpty()) {
                    blocks.add(MdBlock.ListBlock(ordered, start, items))
                }
                continue
            }

            // 缩进代码块
            if (leadingSpaces(line) >= 4) {
                val codeLines = mutableListOf<String>()
                while (i < lines.size) {
                    val raw = lines[i]
                    if (raw.isBlank()) {
                        codeLines.add("")
                        i++
                    } else if (leadingSpaces(raw) >= 4) {
                        codeLines.add(raw.drop(4))
                        i++
                    } else {
                        break
                    }
                }
                while (codeLines.isNotEmpty() && codeLines.last().isBlank()) codeLines.removeAt(codeLines.size - 1)
                blocks.add(MdBlock.CodeBlock("", codeLines.joinToString("\n")))
                continue
            }

            // 表格
            if (line.contains('|') && i + 1 < lines.size) {
                val aligns = parseTableDelimiter(lines[i + 1])
                if (aligns != null) {
                    val headerCells = splitTableRow(line)
                    val columnCount = headerCells.size
                    val headers = List(columnCount) { index ->
                        parseInline(headerCells.getOrElse(index) { "" }, refs)
                    }
                    val normalizedAligns = List(columnCount) { index -> aligns.getOrElse(index) { null } }
                    val rows = mutableListOf<List<List<MdInline>>>()
                    i += 2
                    while (i < lines.size) {
                        val rowLine = lines[i]
                        if (rowLine.isBlank() || !rowLine.contains('|')) break
                        val cells = splitTableRow(rowLine)
                        rows.add(
                            List(columnCount) { index ->
                                parseInline(cells.getOrElse(index) { "" }, refs)
                            },
                        )
                        i++
                    }
                    blocks.add(MdBlock.Table(headers, normalizedAligns, rows))
                    continue
                }
            }

            // HTML 块
            if (isHtmlBlockStart(line)) {
                val trimmed = line.trimStart()
                val lower = trimmed.lowercase()
                if (lower.startsWith("<!--")) {
                    while (i < lines.size && !lines[i].contains("-->")) i++
                    if (i < lines.size) i++
                    continue
                }
                val htmlLines = mutableListOf<String>()
                if (lower.startsWith("<script") || lower.startsWith("<style")) {
                    val closing = if (lower.startsWith("<script")) "</script>" else "</style>"
                    while (i < lines.size) {
                        htmlLines.add(lines[i])
                        val found = lines[i].lowercase().contains(closing)
                        i++
                        if (found) break
                    }
                    // 脚本/样式内容不渲染
                    continue
                }
                while (i < lines.size && lines[i].isNotBlank()) {
                    htmlLines.add(lines[i])
                    i++
                }
                val children = parseInline(htmlLines.joinToString("\n").trim(), refs)
                if (children.isNotEmpty()) blocks.add(MdBlock.Paragraph(children))
                continue
            }

            // 段落(含 Setext 标题)
            val paraLines = mutableListOf<String>()
            var setextLevel = 0
            while (i < lines.size) {
                val current = lines[i]
                if (current.isBlank()) break
                if (paraLines.isNotEmpty()) {
                    val setext = SETEXT_RE.matchEntire(current)
                    if (setext != null) {
                        // h1 降级为 h2,setext h2 本身即 h2
                        setextLevel = 2
                        i++
                        break
                    }
                    if (FENCE_OPEN.matches(current) || ATX_RE.matches(current) || HR_RE.matches(current) ||
                        QUOTE_RE.matches(current)
                    ) break
                    val marker = matchListMarker(current)
                    if (marker != null && marker.leading <= 3) break
                    if (isHtmlBlockStart(current)) break
                    if (current.contains('|') && i + 1 < lines.size && parseTableDelimiter(lines[i + 1]) != null) break
                }
                paraLines.add(current.trim())
                i++
            }
            if (paraLines.isNotEmpty()) {
                val rawText = paraLines.joinToString("\n")
                val children = parseInline(rawText, refs)
                if (setextLevel > 0) {
                    // Setext: === 为 h1(降级 h2),--- 为 h2;最高 h4
                    val level = minOf(setextLevel, 4)
                    val id = headingId(plainText(children), ids)
                    blocks.add(MdBlock.Heading(level, id, children))
                } else if (children.isNotEmpty()) {
                    blocks.add(MdBlock.Paragraph(children))
                }
            }
        }
        return blocks
    }

    private fun detectTaskItem(blocks: List<MdBlock>): MdListItem {
        val first = blocks.firstOrNull()
        if (first is MdBlock.Paragraph) {
            val children = first.children.toMutableList()
            val firstText = children.firstOrNull() as? MdInline.Text
            if (firstText != null) {
                val match = Regex("^\\[([ xX])\\][ \\t]+(.*)$", RegexOption.DOT_MATCHES_ALL).matchEntire(firstText.text)
                if (match != null) {
                    val checked = match.groupValues[1].lowercase() == "x"
                    val rest = match.groupValues[2]
                    if (rest.isEmpty()) {
                        children.removeAt(0)
                    } else {
                        children[0] = MdInline.Text(rest)
                    }
                    val newBlocks = blocks.toMutableList()
                    newBlocks[0] = if (children.isEmpty()) MdBlock.Paragraph(emptyList()) else MdBlock.Paragraph(children)
                    return MdListItem(newBlocks.filterNot { it is MdBlock.Paragraph && it.children.isEmpty() }, checked)
                }
            }
        }
        return MdListItem(blocks, null)
    }

    private fun headingId(rawText: String, ids: MutableMap<String, Int>): String {
        val base = "h-" + rawText
            .replace(Regex("[^\\w\\u4e00-\\u9fa5]+"), "-")
            .trim('-')
            .lowercase()
            .take(50)
        val count = ids[base] ?: 0
        ids[base] = count + 1
        return if (count > 0) "$base-$count" else base
    }

    // ----- 行内解析 -----

    private val ESCAPABLE = "\\!\"#$%&'()*+,-./:;<=>?@[\\]^_`{|}~"

    private fun isAlnum(c: Char?): Boolean = c != null && (c.isLetterOrDigit() || c == '_')

    private fun plainText(inlines: List<MdInline>): String = buildString {
        fun appendAll(list: List<MdInline>) {
            for (inline in list) {
                when (inline) {
                    is MdInline.Text -> append(inline.text)
                    is MdInline.Code -> append(inline.text)
                    is MdInline.Strong -> appendAll(inline.children)
                    is MdInline.Em -> appendAll(inline.children)
                    is MdInline.Del -> appendAll(inline.children)
                    is MdInline.Link -> appendAll(inline.children)
                    is MdInline.Image -> append(inline.alt)
                    MdInline.SoftBreak -> append(" ")
                    MdInline.HardBreak -> append(" ")
                }
            }
        }
        appendAll(inlines)
    }

    private val URI_AUTOLINK = Regex("^<([A-Za-z][A-Za-z0-9+.-]{1,31}:[^<>\\s]+)>")
    private val EMAIL_AUTOLINK = Regex("^<([A-Za-z0-9.!#$%&'*+/=?^_`{|}~-]+@[A-Za-z0-9-]+(?:\\.[A-Za-z0-9-]+)*)>")
    private val HTML_TAG_RE = Regex("^<(/?)([A-Za-z][A-Za-z0-9-]*)([^<>]*)>")
    private val ATTR_RE = Regex("([A-Za-z_:][A-Za-z0-9_.:-]*)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s\"'>]+))")
    private val BARE_URL_RE = Regex("^(?:https?://|www\\.)[^\\s<>]+", RegexOption.IGNORE_CASE)
    private val BARE_EMAIL_RE = Regex("^[A-Za-z0-9._%+-]+@[A-Za-z0-9-]+(?:\\.[A-Za-z0-9-]+)+")
    private val ENTITY_RE = Regex("^&(?:#x([0-9a-fA-F]+)|#(\\d+)|([A-Za-z][A-Za-z0-9]+));")

    private fun parseInline(raw: String, refs: Map<String, MdRef>): List<MdInline> {
        val out = mutableListOf<MdInline>()
        val buffer = StringBuilder()
        fun flush() {
            if (buffer.isNotEmpty()) {
                out.add(MdInline.Text(buffer.toString()))
                buffer.clear()
            }
        }

        var i = 0
        val length = raw.length
        while (i < length) {
            val c = raw[i]

            if (c == '\\' && i + 1 < length && ESCAPABLE.contains(raw[i + 1])) {
                buffer.append(raw[i + 1])
                i += 2
                continue
            }
            if (c == '\\' && i + 1 < length && raw[i + 1] == '\n') {
                flush()
                out.add(MdInline.HardBreak)
                i += 2
                continue
            }
            if (c == '\n') {
                flush()
                out.add(MdInline.SoftBreak)
                i++
                continue
            }
            if (c == '`') {
                var run = 0
                while (i + run < length && raw[i + run] == '`') run++
                val fence = "`".repeat(run)
                val end = raw.indexOf(fence, i + run)
                if (end >= 0) {
                    var content = raw.substring(i + run, end).replace('\n', ' ')
                    if (content.length >= 2 && content.startsWith(" ") && content.endsWith(" ") &&
                        content.any { it != ' ' }
                    ) {
                        content = content.substring(1, content.length - 1)
                    }
                    flush()
                    out.add(MdInline.Code(content))
                    i = end + run
                } else {
                    buffer.append(fence)
                    i += run
                }
                continue
            }
            if (c == '!' && i + 1 < length && raw[i + 1] == '[') {
                val parsed = tryParseLink(raw, i, image = true, refs = refs)
                if (parsed != null) {
                    flush()
                    out.add(parsed.first)
                    i = parsed.second
                    continue
                }
            }
            if (c == '[') {
                val parsed = tryParseLink(raw, i, image = false, refs = refs)
                if (parsed != null) {
                    flush()
                    out.add(parsed.first)
                    i = parsed.second
                    continue
                }
            }
            if (c == '<') {
                val commentEnd = if (raw.startsWith("<!--", i)) raw.indexOf("-->", i + 4) else -1
                if (commentEnd >= 0) {
                    i = commentEnd + 3
                    continue
                }
                val uriAuto = URI_AUTOLINK.find(raw.substring(i))?.let { match ->
                    val target = match.groupValues[1]
                    val display = if (target.startsWith("mailto:")) target.removePrefix("mailto:") else target
                    match.range.last + 1 to MdInline.Link(target, listOf(MdInline.Text(display)))
                }
                if (uriAuto != null) {
                    flush()
                    out.add(uriAuto.second)
                    i += uriAuto.first
                    continue
                }
                val emailAuto = EMAIL_AUTOLINK.find(raw.substring(i))
                if (emailAuto != null) {
                    val email = emailAuto.groupValues[1]
                    flush()
                    out.add(MdInline.Link("mailto:$email", listOf(MdInline.Text(email))))
                    i += emailAuto.range.last + 1
                    continue
                }
                val tag = HTML_TAG_RE.find(raw.substring(i))
                if (tag != null && tag.range.first == 0) {
                    val consumed = handleInlineHtmlTag(raw, i, tag, refs) { inline ->
                        flush()
                        out.add(inline)
                    }
                    if (consumed > 0) {
                        i += consumed
                        continue
                    }
                }
                buffer.append(c)
                i++
                continue
            }
            if (c == '*' || c == '_') {
                val marker = c.toString()
                var run = 1
                while (i + run < length && raw[i + run] == c && run < 3) run++
                val prev = raw.getOrNull(i - 1)
                val insideWord = c == '_' && isAlnum(prev) && isAlnum(raw.getOrNull(i + run))
                val next = raw.getOrNull(i + run)
                if (!insideWord && (next == null || !next.isWhitespace())) {
                    if (run == 3) {
                        val end = raw.indexOf(marker.repeat(3), i + 3)
                        if (end > i + 3) {
                            flush()
                            out.add(MdInline.Em(listOf(MdInline.Strong(parseInline(raw.substring(i + 3, end), refs)))))
                            i = end + 3
                            continue
                        }
                    }
                    if (run >= 2) {
                        val token = marker.repeat(2)
                        val end = raw.indexOf(token, i + 2)
                        if (end > i + 2 && !raw[end - 1].isWhitespace()) {
                            flush()
                            out.add(MdInline.Strong(parseInline(raw.substring(i + 2, end), refs)))
                            i = end + 2
                            continue
                        }
                    }
                    val end = raw.indexOf(marker, i + 1)
                    if (end > i + 1 && !raw[end - 1].isWhitespace()) {
                        flush()
                        out.add(MdInline.Em(parseInline(raw.substring(i + 1, end), refs)))
                        i = end + 1
                        continue
                    }
                }
                buffer.append(c)
                i++
                continue
            }
            if (c == '~' && i + 1 < length && raw[i + 1] == '~') {
                val end = raw.indexOf("~~", i + 2)
                if (end > i + 2) {
                    flush()
                    out.add(MdInline.Del(parseInline(raw.substring(i + 2, end), refs)))
                    i = end + 2
                    continue
                }
            }
            if (c == '&') {
                val entity = ENTITY_RE.find(raw.substring(i))
                if (entity != null && entity.range.first == 0) {
                    val decoded = decodeEntityMatch(entity)
                    if (decoded != null) {
                        buffer.append(decoded)
                        i += entity.value.length
                        continue
                    }
                }
            }
            // linkify:裸链接与邮箱
            val boundary = i == 0 || raw[i - 1].isWhitespace() || raw[i - 1] in "([{\"'<>,;:"
            if (boundary && (c == 'h' || c == 'H' || c == 'w' || c == 'W')) {
                val match = BARE_URL_RE.find(raw.substring(i))
                if (match != null && match.range.first == 0) {
                    var visible = match.value
                    while (visible.isNotEmpty() && visible.last() in ".,;:!?)]}\"'") {
                        visible = visible.dropLast(1)
                    }
                    if (visible.length > 3) {
                        val href = if (visible.startsWith("www.", ignoreCase = true)) "http://$visible" else visible
                        flush()
                        out.add(MdInline.Link(href, listOf(MdInline.Text(visible))))
                        i += visible.length
                        continue
                    }
                }
            }
            if (boundary && (c.isLetterOrDigit() || c == '.' || c == '_' || c == '%' || c == '+' || c == '-')) {
                val match = BARE_EMAIL_RE.find(raw.substring(i))
                if (match != null && match.range.first == 0) {
                    val email = match.value
                    flush()
                    out.add(MdInline.Link("mailto:$email", listOf(MdInline.Text(email))))
                    i += email.length
                    continue
                }
            }
            buffer.append(c)
            i++
        }
        flush()
        return out
    }

    private fun handleInlineHtmlTag(
        raw: String,
        start: Int,
        tagMatch: MatchResult,
        refs: Map<String, MdRef>,
        emit: (MdInline) -> Unit,
    ): Int {
        val closing = tagMatch.groupValues[1] == "/"
        val tag = tagMatch.groupValues[2].lowercase()
        val attrsRaw = tagMatch.groupValues[3]
        val consumedTag = tagMatch.value.length
        if (closing) return consumedTag
        if (tag == "script" || tag == "style") {
            val closeIndex = raw.indexOf("</$tag", start + consumedTag, ignoreCase = true)
            if (closeIndex >= 0) {
                val closeEnd = raw.indexOf('>', closeIndex)
                return if (closeEnd >= 0) closeEnd - start + 1 else raw.length - start
            }
            return raw.length - start
        }
        if (tag == "br") {
            emit(MdInline.HardBreak)
            return consumedTag
        }
        if (tag == "img") {
            val attrs = parseHtmlAttrs(attrsRaw)
            val src = attrs["src"].orEmpty()
            val alt = attrs["alt"].orEmpty()
            if (src.isNotEmpty()) emit(MdInline.Image(src, alt))
            return consumedTag
        }
        val closingTag = "</$tag>"
        val closeIndex = raw.indexOf(closingTag, start + consumedTag, ignoreCase = true)
        if (closeIndex < 0) return consumedTag
        val innerRaw = raw.substring(start + consumedTag, closeIndex)
        val inner = parseInline(innerRaw, refs)
        val consumed = closeIndex + closingTag.length - start
        when (tag) {
            "strong", "b" -> emit(MdInline.Strong(inner))
            "em", "i" -> emit(MdInline.Em(inner))
            "del", "s", "strike" -> emit(MdInline.Del(inner))
            "code", "kbd", "tt" -> emit(MdInline.Code(plainText(inner)))
            "a" -> {
                val attrs = parseHtmlAttrs(attrsRaw)
                emit(MdInline.Link(attrs["href"].orEmpty(), inner))
            }
            else -> {
                // 其余白名单标签保留子内容
                if (inner.isNotEmpty()) {
                    // emit each child via parseInline result
                    inner.forEach(emit)
                }
            }
        }
        return consumed
    }

    private fun parseHtmlAttrs(raw: String): Map<String, String> {
        val result = mutableMapOf<String, String>()
        for (match in ATTR_RE.findAll(raw)) {
            val name = match.groupValues[1].lowercase()
            val value = match.groupValues[2].ifEmpty { match.groupValues[3].ifEmpty { match.groupValues[4] } }
            result[name] = decodeEntities(value)
        }
        return result
    }

    private fun tryParseLink(
        raw: String,
        start: Int,
        image: Boolean,
        refs: Map<String, MdRef>,
    ): Pair<MdInline, Int>? {
        val labelStart = start + if (image) 2 else 1
        var depth = 1
        var i = labelStart
        while (i < raw.length) {
            val c = raw[i]
            if (c == '\\' && i + 1 < raw.length) {
                i += 2
                continue
            }
            if (c == '`') {
                val close = raw.indexOf('`', i + 1)
                if (close > i) {
                    i = close + 1
                    continue
                }
            }
            if (c == '[') depth++
            if (c == ']') {
                depth--
                if (depth == 0) break
            }
            i++
        }
        if (i >= raw.length || depth != 0) return null
        val labelRaw = raw.substring(labelStart, i)
        val afterLabel = i + 1

        if (afterLabel < raw.length && raw[afterLabel] == '(') {
            var parenDepth = 1
            var j = afterLabel + 1
            while (j < raw.length && parenDepth > 0) {
                when (raw[j]) {
                    '\\' -> j += 2
                    '(' -> {
                        parenDepth++
                        j++
                    }
                    ')' -> {
                        parenDepth--
                        if (parenDepth == 0) break
                        j++
                    }
                    else -> j++
                }
            }
            if (parenDepth != 0) return null
            val inside = raw.substring(afterLabel + 1, j).trim()
            val parsed = parseLinkDestination(inside)
            if (parsed != null) {
                val href = parsed.first
                if (image) {
                    val inner = parseInline(labelRaw, refs)
                    return MdInline.Image(href, plainText(inner)) to (j + 1)
                }
                return MdInline.Link(href, parseInline(labelRaw, refs)) to (j + 1)
            }
        }

        if (afterLabel < raw.length && raw[afterLabel] == '[') {
            val close = raw.indexOf(']', afterLabel + 1)
            if (close > afterLabel) {
                var refLabel = raw.substring(afterLabel + 1, close)
                if (refLabel.isBlank()) refLabel = labelRaw
                val ref = refs[normalizeRefLabel(refLabel)]
                if (ref != null) {
                    return if (image) {
                        MdInline.Image(ref.href, plainText(parseInline(labelRaw, refs))) to (close + 1)
                    } else {
                        MdInline.Link(ref.href, parseInline(labelRaw, refs)) to (close + 1)
                    }
                }
            }
        }

        val shortcut = refs[normalizeRefLabel(labelRaw)]
        if (shortcut != null && labelRaw.isNotBlank() && !labelRaw.contains('\n')) {
            return if (image) {
                MdInline.Image(shortcut.href, plainText(parseInline(labelRaw, refs))) to afterLabel
            } else {
                MdInline.Link(shortcut.href, parseInline(labelRaw, refs)) to afterLabel
            }
        }
        return null
    }

    private fun parseLinkDestination(inside: String): Pair<String, String?>? {
        var i = 0
        val len = inside.length
        while (i < len && inside[i].isWhitespace()) i++
        if (i >= len) return "" to null
        var dest: String
        if (inside[i] == '<') {
            val close = inside.indexOf('>', i + 1)
            if (close < 0) return null
            dest = inside.substring(i + 1, close)
            i = close + 1
        } else {
            val start = i
            var parens = 0
            while (i < len) {
                val c = inside[i]
                if (c == '\\' && i + 1 < len) {
                    i += 2
                    continue
                }
                if (c == '(') parens++
                if (c == ')') {
                    if (parens == 0) break
                    parens--
                }
                if (c.isWhitespace()) break
                i++
            }
            dest = inside.substring(start, i)
        }
        var title: String? = null
        while (i < len && inside[i].isWhitespace()) i++
        if (i < len && inside[i] in "\"'(") {
            val opener = inside[i]
            val closer = if (opener == '(') ')' else opener
            val end = inside.indexOf(closer, i + 1)
            if (end > i) {
                title = inside.substring(i + 1, end)
                i = end + 1
            }
        }
        return decodeEntities(dest.replace("\\", "")) to title?.let { decodeEntities(it) }
    }

    private val NAMED_ENTITIES = mapOf(
        "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to "\u00A0",
        "copy" to "\u00A9", "reg" to "\u00AE", "hellip" to "\u2026", "mdash" to "\u2014",
        "ndash" to "\u2013", "lsquo" to "\u2018", "rsquo" to "\u2019", "ldquo" to "\u201C",
        "rdquo" to "\u201D", "times" to "\u00D7", "divide" to "\u00F7", "trade" to "\u2122",
    )

    private fun decodeEntityMatch(match: MatchResult): String? {
        val hex = match.groupValues[1]
        val dec = match.groupValues[2]
        val name = match.groupValues[3]
        if (hex.isNotEmpty()) return hex.toIntOrNull(16)?.takeIf { it in 0..0x10FFFF }?.let { String(Character.toChars(it)) }
        if (dec.isNotEmpty()) return dec.toIntOrNull()?.takeIf { it in 0..0x10FFFF }?.let { String(Character.toChars(it)) }
        return NAMED_ENTITIES[name.lowercase()]
    }

    fun decodeEntities(text: String): String {
        if (!text.contains('&')) return text
        val entity = Regex("&(?:#x([0-9a-fA-F]+)|#(\\d+)|([A-Za-z][A-Za-z0-9]+));")
        return entity.replace(text) { match ->
            decodeEntityMatch(match) ?: match.value
        }
    }

    // ----- HTML 生成(复制 HTML 用) -----

    private fun escapeHtml(text: String): String = buildString(text.length + 16) {
        for (c in text) {
            when (c) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                else -> append(c)
            }
        }
    }

    private fun escapeAttr(text: String): String = escapeHtml(text).replace("'", "&#39;")

    private fun renderBlockHtml(block: MdBlock): String = when (block) {
        is MdBlock.Heading -> "<h${block.level} id=\"${escapeAttr(block.id)}\">${renderInlineHtml(block.children)}</h${block.level}>"
        is MdBlock.Paragraph -> "<p>${renderInlineHtml(block.children)}</p>"
        is MdBlock.CodeBlock -> {
            val cls = if (block.language.isNotEmpty()) " class=\"language-${escapeAttr(block.language)}\"" else ""
            val body = escapeHtml(block.code)
            val trailing = if (block.code.isNotEmpty() && !block.code.endsWith("\n")) "\n" else ""
            "<pre><code$cls>$body$trailing</code></pre>"
        }
        is MdBlock.Quote -> "<blockquote>\n${block.blocks.joinToString("\n") { renderBlockHtml(it) }}\n</blockquote>"
        is MdBlock.ListBlock -> {
            val tag = if (block.ordered) "ol" else "ul"
            val startAttr = if (block.ordered && block.start != 1) " start=\"${block.start}\"" else ""
            val items = block.items.joinToString("\n") { item ->
                val body = item.blocks.joinToString("\n") {
                    if (it is MdBlock.Paragraph) renderInlineHtml(it.children) else renderBlockHtml(it)
                }
                if (item.task != null) {
                    val checked = if (item.task) " checked=\"\"" else ""
                    "<li class=\"task-list-item\"><input class=\"task-list-item-checkbox\" disabled=\"\" type=\"checkbox\"$checked> $body</li>"
                } else {
                    "<li>$body</li>"
                }
            }
            "<$tag$startAttr>\n$items\n</$tag>"
        }
        is MdBlock.Table -> {
            val headerCells = block.headers.mapIndexed { index, cell ->
                val align = block.aligns.getOrNull(index)
                val style = if (align != null) " style=\"text-align:$align\"" else ""
                "<th$style>${renderInlineHtml(cell)}</th>"
            }.joinToString("\n")
            val bodyRows = block.rows.joinToString("\n") { row ->
                val cells = row.mapIndexed { index, cell ->
                    val align = block.aligns.getOrNull(index)
                    val style = if (align != null) " style=\"text-align:$align\"" else ""
                    "<td$style>${renderInlineHtml(cell)}</td>"
                }.joinToString("\n")
                "<tr>\n$cells\n</tr>"
            }
            "<table>\n<thead>\n<tr>\n$headerCells\n</tr>\n</thead>\n<tbody>\n$bodyRows\n</tbody>\n</table>"
        }
        MdBlock.Hr -> "<hr>"
    }

    private fun renderInlineHtml(inlines: List<MdInline>): String = buildString {
        for (inline in inlines) {
            when (inline) {
                is MdInline.Text -> append(escapeHtml(inline.text))
                is MdInline.Code -> append("<code>${escapeHtml(inline.text)}</code>")
                is MdInline.Strong -> append("<strong>${renderInlineHtml(inline.children)}</strong>")
                is MdInline.Em -> append("<em>${renderInlineHtml(inline.children)}</em>")
                is MdInline.Del -> append("<s>${renderInlineHtml(inline.children)}</s>")
                is MdInline.Link -> {
                    val href = safeLinkUrl(inline.href)
                    if (href != null) {
                        append("<a href=\"${escapeAttr(href)}\">${renderInlineHtml(inline.children)}</a>")
                    } else {
                        append(renderInlineHtml(inline.children))
                    }
                }
                is MdInline.Image -> {
                    val src = resolveUrl(inline.src)
                    if (src != null) {
                        append("<img src=\"${escapeAttr(src)}\" alt=\"${escapeAttr(inline.alt)}\">")
                    } else {
                        append(escapeHtml(inline.alt))
                    }
                }
                MdInline.SoftBreak -> append("\n")
                MdInline.HardBreak -> append("<br>\n")
            }
        }
    }
}

// ---------- 代码高亮(近似 highlight.js 的 20 种语言) ----------

internal enum class MdTokenKind {
    Plain, Comment, Keyword, String, Number, Title, Type, Attr, Tag, Meta, Addition, Deletion,
}

internal object MarkdownHighlighter {
    data class Token(val kind: MdTokenKind, val text: String)

    private data class Spec(
        val lineComments: List<String> = emptyList(),
        val blockComment: Pair<String, String>? = null,
        val keywords: Set<String> = emptySet(),
        val builtins: Set<String> = emptySet(),
        val strings: List<Char> = listOf('"', '\''),
        val tripleDouble: Boolean = false,
        val tripleSingle: Boolean = false,
        val backtickString: Boolean = false,
        val caseInsensitive: Boolean = false,
        val hashVars: Boolean = false,
        val decorators: Boolean = false,
        val upperType: Boolean = false,
        val directives: Boolean = false,
        val cssMode: Boolean = false,
        val sqlStrings: Boolean = false,
    )

    private val KOTLIN_KEYWORDS = setOf(
        "fun", "val", "var", "if", "else", "when", "for", "while", "do", "return", "class", "interface",
        "object", "package", "import", "is", "in", "as", "try", "catch", "finally", "throw", "null",
        "true", "false", "this", "super", "override", "open", "private", "public", "protected", "internal",
        "companion", "data", "sealed", "enum", "suspend", "lateinit", "by", "constructor", "init",
        "typealias", "where", "inline", "reified", "crossinline", "noinline", "vararg", "out", "const",
        "break", "continue", "typeof",
    )
    private val KOTLIN_BUILTINS = setOf(
        "String", "Int", "Long", "Double", "Float", "Boolean", "Char", "Unit", "Any", "Nothing", "List",
        "Map", "Set", "Array", "MutableList", "MutableMap", "MutableSet", "Pair", "Triple", "println",
        "print", "let", "run", "apply", "with", "also", "use",
    )
    private val JAVA_KEYWORDS = setOf(
        "class", "interface", "enum", "extends", "implements", "public", "private", "protected", "static",
        "final", "abstract", "synchronized", "volatile", "transient", "native", "if", "else", "for",
        "while", "do", "switch", "case", "default", "break", "continue", "return", "try", "catch",
        "finally", "throw", "throws", "new", "this", "super", "null", "true", "false", "void", "int",
        "long", "double", "float", "boolean", "char", "byte", "short", "package", "import", "instanceof",
        "record", "var", "sealed", "permits",
    )
    private val JAVA_BUILTINS = setOf(
        "String", "System", "Math", "Integer", "Long", "Double", "Float", "Boolean", "Character", "Byte",
        "List", "ArrayList", "Map", "HashMap", "Set", "HashSet", "Object", "Exception",
        "RuntimeException", "Thread", "Runnable", "Override", "StringBuilder", "Optional", "Stream",
    )
    private val JS_KEYWORDS = setOf(
        "function", "const", "let", "var", "if", "else", "return", "for", "while", "do", "switch", "case",
        "break", "continue", "new", "class", "extends", "import", "export", "default", "from", "as",
        "async", "await", "try", "catch", "finally", "throw", "typeof", "instanceof", "in", "of", "this",
        "null", "undefined", "true", "false", "static", "get", "set", "yield", "delete", "void", "super",
        "interface", "type", "enum", "implements", "public", "private", "protected", "readonly",
        "declare", "namespace", "abstract", "keyof", "infer", "satisfies",
    )
    private val JS_BUILTINS = setOf(
        "console", "window", "document", "JSON", "Math", "Object", "Array", "String", "Number", "Boolean",
        "Promise", "Map", "Set", "Date", "RegExp", "Error", "parseInt", "parseFloat", "setTimeout",
        "setInterval", "fetch", "require", "module", "exports", "process",
    )
    private val PYTHON_KEYWORDS = setOf(
        "def", "class", "return", "if", "elif", "else", "for", "while", "in", "not", "and", "or", "is",
        "None", "True", "False", "import", "from", "as", "try", "except", "finally", "raise", "with",
        "lambda", "pass", "break", "continue", "yield", "async", "await", "global", "nonlocal", "assert",
        "del", "self", "cls",
    )
    private val PYTHON_BUILTINS = setOf(
        "print", "len", "range", "str", "int", "float", "list", "dict", "set", "tuple", "bool", "open",
        "enumerate", "zip", "map", "filter", "sorted", "sum", "min", "max", "abs", "any", "all",
        "isinstance", "super", "type", "object",
    )
    private val BASH_KEYWORDS = setOf(
        "if", "then", "else", "elif", "fi", "for", "while", "until", "do", "done", "case", "esac", "in",
        "function", "return", "exit", "export", "local", "readonly", "source", "alias", "unset", "shift",
        "echo", "sudo", "cd", "ls", "cat", "grep", "awk", "sed", "curl", "docker", "git", "set",
    )
    private val SQL_KEYWORDS = setOf(
        "select", "from", "where", "insert", "into", "values", "update", "set", "delete", "create",
        "table", "alter", "drop", "index", "join", "left", "right", "inner", "outer", "on", "and", "or",
        "not", "null", "as", "order", "by", "group", "having", "limit", "offset", "distinct", "union",
        "all", "primary", "key", "foreign", "references", "default", "exists", "in", "like", "between",
        "case", "when", "then", "else", "end", "true", "false", "asc", "desc", "count", "sum", "avg",
        "min", "max", "is", "constraint", "unique", "auto_increment", "engine", "charset", "database",
    )
    private val GO_KEYWORDS = setOf(
        "package", "import", "func", "var", "const", "type", "struct", "interface", "map", "chan", "go",
        "defer", "if", "else", "for", "range", "switch", "case", "default", "break", "continue",
        "return", "fallthrough", "goto", "select", "nil", "true", "false", "iota",
    )
    private val GO_BUILTINS = setOf(
        "string", "int", "int64", "bool", "byte", "rune", "error", "make", "new", "len", "cap", "append",
        "copy", "delete", "panic", "recover", "fmt", "Println", "Printf",
    )
    private val DOCKER_KEYWORDS = setOf(
        "from", "run", "cmd", "label", "expose", "env", "add", "copy", "entrypoint", "volume", "user",
        "workdir", "arg", "onbuild", "stopsignal", "healthcheck", "shell",
    )
    private val NGINX_KEYWORDS = setOf(
        "server", "location", "listen", "server_name", "root", "index", "proxy_pass", "proxy_set_header",
        "try_files", "return", "rewrite", "add_header", "expires", "gzip", "gzip_types", "ssl_certificate",
        "ssl_certificate_key", "http", "events", "worker_processes", "upstream", "include", "if", "set",
        "access_log", "error_log", "client_max_body_size", "charset",
    )
    private val CSS_AT_KEYWORDS = setOf(
        "media", "import", "keyframes", "font-face", "supports", "charset", "page", "layer", "mixin",
        "include", "extend", "use", "forward", "function", "return", "if", "else", "each", "for", "while",
    )
    private val GENERIC_KEYWORDS = setOf(
        "true", "false", "null", "undefined", "none", "nil", "yes", "no", "on", "off",
    )

    fun tokenize(code: String, rawLanguage: String): List<Token> {
        val lang = MarkdownLogic.normalizeLanguage(rawLanguage)
        if (code.isEmpty()) return emptyList()
        val normalized = if (MarkdownLogic.highlightLanguageSupported(lang)) lang else "plaintext"
        if (normalized == "plaintext") return listOf(Token(MdTokenKind.Plain, code))
        return when (normalized) {
            "diff" -> tokenizeDiff(code)
            "xml" -> tokenizeXml(code)
            "json" -> tokenizeJson(code)
            "yaml", "ini" -> tokenizeKeyValue(code, ini = normalized == "ini")
            "markdown" -> tokenizeMarkdown(code)
            "css", "scss", "less" -> tokenizeGeneric(code, cssSpec(normalized))
            "kotlin" -> tokenizeGeneric(code, Spec(lineComments = listOf("//"), blockComment = "/*" to "*/", keywords = KOTLIN_KEYWORDS, builtins = KOTLIN_BUILTINS, tripleDouble = true, upperType = true))
            "java" -> tokenizeGeneric(code, Spec(lineComments = listOf("//"), blockComment = "/*" to "*/", keywords = JAVA_KEYWORDS, builtins = JAVA_BUILTINS, tripleDouble = true, upperType = true))
            "javascript", "typescript" -> tokenizeGeneric(code, Spec(lineComments = listOf("//"), blockComment = "/*" to "*/", keywords = JS_KEYWORDS, builtins = JS_BUILTINS, backtickString = true))
            "python" -> tokenizeGeneric(code, Spec(lineComments = listOf("#"), keywords = PYTHON_KEYWORDS, builtins = PYTHON_BUILTINS, tripleDouble = true, tripleSingle = true, decorators = true))
            "bash" -> tokenizeGeneric(code, Spec(lineComments = listOf("#"), keywords = BASH_KEYWORDS, hashVars = true))
            "sql" -> tokenizeGeneric(code, Spec(lineComments = listOf("--"), blockComment = "/*" to "*/", keywords = SQL_KEYWORDS, caseInsensitive = true, strings = listOf('\'', '"')))
            "go" -> tokenizeGeneric(code, Spec(lineComments = listOf("//"), blockComment = "/*" to "*/", keywords = GO_KEYWORDS, builtins = GO_BUILTINS, backtickString = true, upperType = false))
            "dockerfile" -> tokenizeGeneric(code, Spec(lineComments = listOf("#"), keywords = DOCKER_KEYWORDS, caseInsensitive = true, directives = true))
            "nginx" -> tokenizeGeneric(code, Spec(lineComments = listOf("#"), keywords = NGINX_KEYWORDS, hashVars = true))
            else -> listOf(Token(MdTokenKind.Plain, code))
        }
    }

    private fun cssSpec(lang: String): Spec = Spec(
        lineComments = if (lang == "css") emptyList() else listOf("//"),
        blockComment = "/*" to "*/",
        keywords = CSS_AT_KEYWORDS + GENERIC_KEYWORDS,
        cssMode = true,
    )

    private fun tokenizeGeneric(code: String, spec: Spec): List<Token> {
        val tokens = mutableListOf<Token>()
        val plain = StringBuilder()
        fun flushPlain() {
            if (plain.isNotEmpty()) {
                tokens.add(Token(MdTokenKind.Plain, plain.toString()))
                plain.clear()
            }
        }
        fun emit(kind: MdTokenKind, text: String) {
            flushPlain()
            tokens.add(Token(kind, text))
        }

        var i = 0
        val len = code.length
        var atLineStart = true
        while (i < len) {
            val c = code[i]
            if (c == '\n') {
                plain.append(c)
                i++
                atLineStart = true
                continue
            }
            if (atLineStart && spec.directives) {
                val trimmedStart = (i until len).firstOrNull { code[it] != ' ' && code[it] != '\t' } ?: len
                if (trimmedStart == i) {
                    var end = i
                    while (end < len && (code[end].isLetter() || code[end] == '-')) end++
                    if (end > i) {
                        emit(MdTokenKind.Keyword, code.substring(i, end))
                        i = end
                        atLineStart = false
                        continue
                    }
                }
            }

            // 行注释
            var matchedLineComment = false
            for (marker in spec.lineComments) {
                if (code.startsWith(marker, i)) {
                    val prevIsWord = i > 0 && (code[i - 1].isLetterOrDigit() || code[i - 1] == '_')
                    if (marker == "#" && prevIsWord) continue
                    val end = code.indexOf('\n', i).let { if (it < 0) len else it }
                    emit(MdTokenKind.Comment, code.substring(i, end))
                    i = end
                    atLineStart = false
                    matchedLineComment = true
                    break
                }
            }
            if (matchedLineComment) continue

            // 块注释
            val block = spec.blockComment
            if (block != null && code.startsWith(block.first, i)) {
                val endIndex = code.indexOf(block.second, i + block.first.length)
                val end = if (endIndex < 0) len else endIndex + block.second.length
                emit(MdTokenKind.Comment, code.substring(i, end))
                i = end
                atLineStart = false
                continue
            }

            // CSS 特殊:属性名、at 规则、选择器
            if (spec.cssMode) {
                if (c == '@') {
                    var end = i + 1
                    while (end < len && (code[end].isLetterOrDigit() || code[end] == '-')) end++
                    emit(MdTokenKind.Keyword, code.substring(i, end))
                    i = end
                    atLineStart = false
                    continue
                }
                if (c == '#' && i + 1 < len && code[i + 1].isLetterOrDigit()) {
                    var end = i + 1
                    while (end < len && (code[end].isLetterOrDigit() || code[end] == '-' || code[end] == '_')) end++
                    emit(MdTokenKind.Number, code.substring(i, end))
                    i = end
                    atLineStart = false
                    continue
                }
                if (c == '.' && i + 1 < len && (code[i + 1].isLetter() || code[i + 1] == '_' || code[i + 1] == '-')) {
                    var end = i + 1
                    while (end < len && (code[end].isLetterOrDigit() || code[end] == '-' || code[end] == '_')) end++
                    emit(MdTokenKind.Tag, code.substring(i, end))
                    i = end
                    atLineStart = false
                    continue
                }
                if (c == '-' || c.isLetter() || c == '_') {
                    var end = i
                    while (end < len && (code[end].isLetterOrDigit() || code[end] == '-' || code[end] == '_')) end++
                    var probe = end
                    while (probe < len && (code[probe] == ' ' || code[probe] == '\t')) probe++
                    if (probe < len && code[probe] == ':') {
                        emit(MdTokenKind.Attr, code.substring(i, end))
                        i = end
                        atLineStart = false
                        continue
                    }
                }
            }

            // 字符串
            val isTripleDouble = spec.tripleDouble && code.startsWith("\"\"\"", i)
            val isTripleSingle = spec.tripleSingle && code.startsWith("'''", i)
            if (isTripleDouble || isTripleSingle) {
                val quote = if (isTripleDouble) "\"\"\"" else "'''"
                val close = code.indexOf(quote, i + 3)
                val end = if (close < 0) len else close + 3
                emit(MdTokenKind.String, code.substring(i, end))
                i = end
                atLineStart = false
                continue
            }
            val isString = c in spec.strings || (c == '`' && spec.backtickString)
            if (isString) {
                val quote = c
                var j = i + 1
                while (j < len) {
                    val ch = code[j]
                    if (ch == '\\' && j + 1 < len) {
                        j += 2
                        continue
                    }
                    if (ch == quote) {
                        j++
                        break
                    }
                    if (ch == '\n' && quote != '`' && !spec.sqlStrings) {
                        // 未闭合字符串在行尾结束
                        break
                    }
                    j++
                }
                emit(MdTokenKind.String, code.substring(i, j))
                i = j
                atLineStart = false
                continue
            }

            // 数字
            if (c.isDigit() || (c == '.' && i + 1 < len && code[i + 1].isDigit() && (i == 0 || !code[i - 1].isLetterOrDigit()))) {
                var j = i
                if (c == '0' && i + 1 < len && (code[i + 1] == 'x' || code[i + 1] == 'X' || code[i + 1] == 'b' || code[i + 1] == 'B' || code[i + 1] == 'o' || code[i + 1] == 'O')) {
                    j += 2
                    while (j < len && (code[j].isLetterOrDigit() || code[j] == '_')) j++
                } else {
                    while (j < len && (code[j].isDigit() || code[j] == '_')) j++
                    if (j < len && code[j] == '.') {
                        j++
                        while (j < len && (code[j].isDigit() || code[j] == '_')) j++
                    }
                    if (j < len && (code[j] == 'e' || code[j] == 'E')) {
                        var k = j + 1
                        if (k < len && (code[k] == '+' || code[k] == '-')) k++
                        val digitsStart = k
                        while (k < len && code[k].isDigit()) k++
                        if (k > digitsStart) j = k
                    }
                    while (j < len && (code[j] == 'f' || code[j] == 'F' || code[j] == 'd' || code[j] == 'D' || code[j] == 'L' || code[j] == 'l' || code[j] == 'u' || code[j] == 'U')) j++
                }
                emit(MdTokenKind.Number, code.substring(i, j))
                i = j
                atLineStart = false
                continue
            }

            // shell 变量
            if (spec.hashVars && c == '$') {
                var j = i + 1
                if (j < len && code[j] == '{') {
                    val close = code.indexOf('}', j)
                    j = if (close < 0) j else close + 1
                } else {
                    while (j < len && (code[j].isLetterOrDigit() || code[j] == '_' || code[j] == '?' || code[j] == '#' || code[j] == '@' || code[j] == '*')) j++
                }
                emit(MdTokenKind.Attr, code.substring(i, j))
                i = j
                atLineStart = false
                continue
            }

            if (spec.decorators && c == '@') {
                var j = i + 1
                while (j < len && (code[j].isLetterOrDigit() || code[j] == '_' || code[j] == '.')) j++
                emit(MdTokenKind.Meta, code.substring(i, j))
                i = j
                atLineStart = false
                continue
            }

            // 标识符 / 关键字
            if (c.isLetter() || c == '_' || c == '$') {
                var j = i + 1
                while (j < len && (code[j].isLetterOrDigit() || code[j] == '_' || code[j] == '$')) j++
                val word = code.substring(i, j)
                val keywordHit = if (spec.caseInsensitive) {
                    spec.keywords.any { it.equals(word, ignoreCase = true) }
                } else {
                    word in spec.keywords
                }
                val builtinHit = if (spec.caseInsensitive) {
                    spec.builtins.any { it.equals(word, ignoreCase = true) }
                } else {
                    word in spec.builtins
                }
                var probe = j
                while (probe < len && (code[probe] == ' ' || code[probe] == '\t')) probe++
                val followedByParen = probe < len && code[probe] == '('
                when {
                    keywordHit -> emit(MdTokenKind.Keyword, word)
                    builtinHit -> emit(MdTokenKind.Type, word)
                    followedByParen && !word.equals("if", true) && !word.equals("for", true) && !word.equals("while", true) && !word.equals("switch", true) && !word.equals("catch", true) -> emit(MdTokenKind.Title, word)
                    spec.upperType && word.firstOrNull()?.isUpperCase() == true && word.any { it.isLowerCase() } -> emit(MdTokenKind.Type, word)
                    else -> {
                        plain.append(word)
                        flushPlain()
                    }
                }
                i = j
                atLineStart = false
                continue
            }

            plain.append(c)
            if (!c.isWhitespace()) atLineStart = false
            i++
        }
        flushPlain()
        return tokens
    }

    private fun tokenizeDiff(code: String): List<Token> {
        val tokens = mutableListOf<Token>()
        val lines = code.split('\n')
        lines.forEachIndexed { index, line ->
            val kind = when {
                line.startsWith("@@") -> MdTokenKind.Meta
                line.startsWith("+++") || line.startsWith("---") || line.startsWith("diff ") || line.startsWith("index ") -> MdTokenKind.Meta
                line.startsWith("+") -> MdTokenKind.Addition
                line.startsWith("-") -> MdTokenKind.Deletion
                line.startsWith("!") -> MdTokenKind.Keyword
                else -> MdTokenKind.Plain
            }
            tokens.add(Token(kind, line))
            if (index != lines.lastIndex) tokens.add(Token(MdTokenKind.Plain, "\n"))
        }
        return tokens
    }

    private fun tokenizeXml(code: String): List<Token> {
        val tokens = mutableListOf<Token>()
        val plain = StringBuilder()
        fun flush() {
            if (plain.isNotEmpty()) {
                tokens.add(Token(MdTokenKind.Plain, plain.toString()))
                plain.clear()
            }
        }
        var i = 0
        val len = code.length
        while (i < len) {
            if (code.startsWith("<!--", i)) {
                val end = code.indexOf("-->", i + 4).let { if (it < 0) len else it + 3 }
                flush()
                tokens.add(Token(MdTokenKind.Comment, code.substring(i, end)))
                i = end
                continue
            }
            if (code.startsWith("<![CDATA[", i)) {
                val end = code.indexOf("]]>", i + 9).let { if (it < 0) len else it + 3 }
                flush()
                tokens.add(Token(MdTokenKind.String, code.substring(i, end)))
                i = end
                continue
            }
            if (code[i] == '<') {
                // 完整标签直到 '>' (考虑引号)
                var end = i + 1
                var quote: Char? = null
                while (end < len) {
                    val ch = code[end]
                    if (quote != null) {
                        if (ch == quote) quote = null
                    } else if (ch == '"' || ch == '\'') {
                        quote = ch
                    } else if (ch == '>') {
                        end++
                        break
                    }
                    end++
                }
                flush()
                tokenizeXmlTag(code.substring(i, end), tokens)
                i = end
                continue
            }
            plain.append(code[i])
            i++
        }
        flush()
        return tokens
    }

    private fun tokenizeXmlTag(tagText: String, tokens: MutableList<Token>) {
        var i = 0
        val len = tagText.length
        val plain = StringBuilder()
        fun flush() {
            if (plain.isNotEmpty()) {
                tokens.add(Token(MdTokenKind.Plain, plain.toString()))
                plain.clear()
            }
        }
        // 开头的 <, </, <?
        var prefixEnd = 1
        if (prefixEnd < len && (tagText[prefixEnd] == '/' || tagText[prefixEnd] == '?' || tagText[prefixEnd] == '!')) prefixEnd++
        tokens.add(Token(MdTokenKind.Tag, tagText.substring(0, prefixEnd)))
        i = prefixEnd
        var expectingName = true
        while (i < len) {
            val c = tagText[i]
            if (c.isWhitespace()) {
                plain.append(c)
                i++
                continue
            }
            if (!expectingName && (c == '"' || c == '\'')) {
                val quote = c
                var j = i + 1
                while (j < len && tagText[j] != quote) j++
                if (j < len) j++
                flush()
                tokens.add(Token(MdTokenKind.String, tagText.substring(i, j)))
                i = j
                continue
            }
            if (c == '>' || c == '/' || c == '?' || c == '=') {
                plain.append(c)
                i++
                continue
            }
            var j = i
            while (j < len && (tagText[j].isLetterOrDigit() || tagText[j] == '-' || tagText[j] == '_' || tagText[j] == ':' || tagText[j] == '.')) j++
            if (j == i) {
                plain.append(c)
                i++
                continue
            }
            val word = tagText.substring(i, j)
            flush()
            if (expectingName) {
                tokens.add(Token(MdTokenKind.Tag, word))
                expectingName = false
            } else {
                tokens.add(Token(MdTokenKind.Attr, word))
            }
            i = j
        }
        flush()
    }

    private fun tokenizeJson(code: String): List<Token> {
        val tokens = mutableListOf<Token>()
        val plain = StringBuilder()
        fun flush() {
            if (plain.isNotEmpty()) {
                tokens.add(Token(MdTokenKind.Plain, plain.toString()))
                plain.clear()
            }
        }
        var i = 0
        val len = code.length
        while (i < len) {
            val c = code[i]
            if (c == '"') {
                var j = i + 1
                while (j < len) {
                    val ch = code[j]
                    if (ch == '\\' && j + 1 < len) {
                        j += 2
                        continue
                    }
                    if (ch == '"') {
                        j++
                        break
                    }
                    j++
                }
                var probe = j
                while (probe < len && code[probe].isWhitespace()) probe++
                flush()
                val kind = if (probe < len && code[probe] == ':') MdTokenKind.Attr else MdTokenKind.String
                tokens.add(Token(kind, code.substring(i, j)))
                i = j
                continue
            }
            if (c.isDigit() || (c == '-' && i + 1 < len && code[i + 1].isDigit())) {
                var j = i + 1
                while (j < len && (code[j].isDigit() || code[j] == '.' || code[j] == 'e' || code[j] == 'E' || code[j] == '+' || code[j] == '-')) j++
                flush()
                tokens.add(Token(MdTokenKind.Number, code.substring(i, j)))
                i = j
                continue
            }
            if (c.isLetter()) {
                var j = i + 1
                while (j < len && code[j].isLetter()) j++
                val word = code.substring(i, j)
                flush()
                val kind = if (word == "true" || word == "false" || word == "null") MdTokenKind.Keyword else MdTokenKind.Plain
                tokens.add(Token(kind, word))
                i = j
                continue
            }
            plain.append(c)
            i++
        }
        flush()
        return tokens
    }

    private fun tokenizeKeyValue(code: String, ini: Boolean): List<Token> {
        val tokens = mutableListOf<Token>()
        val lines = code.split('\n')
        val valueSpec = Spec(
            strings = listOf('"', '\''),
            keywords = setOf("true", "false", "null", "yes", "no", "on", "off", "~"),
        )
        lines.forEachIndexed { lineIndex, line ->
            val trimmed = line.trimStart()
            val indent = line.substring(0, line.length - trimmed.length)
            if (indent.isNotEmpty()) tokens.add(Token(MdTokenKind.Plain, indent))
            if (trimmed.isEmpty()) {
                // nothing
            } else if ((!ini && trimmed.startsWith("#")) || (ini && (trimmed.startsWith(";") || trimmed.startsWith("#")))) {
                tokens.add(Token(MdTokenKind.Comment, trimmed))
            } else if (!ini && (trimmed == "---" || trimmed == "...")) {
                tokens.add(Token(MdTokenKind.Meta, trimmed))
            } else {
                val sepIndex = findKeyValueSeparator(trimmed, ini)
                if (sepIndex >= 0) {
                    var keyPart = trimmed.substring(0, sepIndex)
                    val sep = trimmed[sepIndex].toString()
                    val valuePart = trimmed.substring(sepIndex + 1)
                    // yaml 列表项目前缀
                    if (!ini && keyPart.startsWith("- ")) {
                        tokens.add(Token(MdTokenKind.Number, "-"))
                        tokens.add(Token(MdTokenKind.Plain, " "))
                        keyPart = keyPart.substring(2)
                    }
                    tokens.add(Token(MdTokenKind.Attr, keyPart.trim()))
                    tokens.add(Token(MdTokenKind.Plain, sep))
                    if (valuePart.isNotEmpty()) {
                        tokens.add(Token(MdTokenKind.Plain, " "))
                        tokens.addAll(tokenizeGeneric(valuePart.trimStart(), valueSpec))
                    }
                } else {
                    tokens.addAll(tokenizeGeneric(trimmed, valueSpec))
                }
            }
            if (lineIndex != lines.lastIndex) tokens.add(Token(MdTokenKind.Plain, "\n"))
        }
        return tokens
    }

    private fun findKeyValueSeparator(line: String, ini: Boolean): Int {
        var i = 0
        var quote: Char? = null
        while (i < line.length) {
            val c = line[i]
            if (quote != null) {
                if (c == quote) quote = null
            } else if (c == '"' || c == '\'') {
                quote = c
            } else if (!ini && c == '#' && (i == 0 || line[i - 1].isWhitespace())) {
                return -1
            } else if (!ini && c == ':') {
                if (i + 1 == line.length || line[i + 1].isWhitespace()) {
                    return i
                }
            } else if (ini && (c == '=' || c == ':')) {
                return i
            }
            i++
        }
        return -1
    }

    private fun tokenizeMarkdown(code: String): List<Token> {
        val tokens = mutableListOf<Token>()
        val lines = code.split('\n')
        lines.forEachIndexed { lineIndex, line ->
            val trimmed = line.trimStart()
            when {
                trimmed.startsWith("```") || trimmed.startsWith("~~~") -> tokens.add(Token(MdTokenKind.Meta, line))
                Regex("^#{1,6} ").containsMatchIn(trimmed) -> tokens.add(Token(MdTokenKind.Title, line))
                trimmed.startsWith(">") -> tokens.add(Token(MdTokenKind.Comment, line))
                Regex("^([-*+]|\\d+\\.) ").containsMatchIn(trimmed) -> {
                    val match = Regex("^([-*+]|\\d+\\.)").find(trimmed)
                    if (match != null) {
                        tokens.add(Token(MdTokenKind.Plain, line.substring(0, line.length - trimmed.length)))
                        tokens.add(Token(MdTokenKind.Number, match.value))
                        tokens.addAll(tokenizeGeneric(trimmed.substring(match.value.length), Spec(strings = listOf('`', '"'))))
                    } else {
                        tokens.add(Token(MdTokenKind.Plain, line))
                    }
                }
                else -> tokens.addAll(tokenizeGeneric(line, Spec(strings = listOf('`', '"'), keywords = emptySet())))
            }
            if (lineIndex != lines.lastIndex) tokens.add(Token(MdTokenKind.Plain, "\n"))
        }
        return tokens
    }
}

// ---------- 原生渲染 ----------

@Composable
fun MarkdownReaderScreen(
    onBack: () -> Unit,
    onOpenWeb: ((String, String) -> Unit)? = null,
) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    val compact = LocalConfiguration.current.screenWidthDp <= 768
    var fileName by remember { mutableStateOf("") }
    var rawMarkdown by remember { mutableStateOf("") }
    val blocks = remember(rawMarkdown) { MarkdownLogic.parse(rawMarkdown) }
    val htmlContent = remember(blocks) { if (blocks.isEmpty()) "" else MarkdownLogic.renderHtml(blocks) }
    val scope = rememberCoroutineScope()

    val fileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching { MarkdownLogic.readMarkdownFile(context, uri) }
                        .getOrElse { MarkdownLogic.FileResult("未命名.md", null, "readFailed") }
                }
                when (result.error) {
                    null -> {
                        fileName = result.name
                        rawMarkdown = result.content.orEmpty()
                        showToolToast(context, "文件加载成功")
                    }
                    "invalidFormat" -> {
                        showToolToast(context, "无法识别的文件格式，请选择 .md、.markdown 或 .txt 文件")
                    }
                    "fileTooLarge" -> {
                        fileName = result.name
                        rawMarkdown = ""
                        showToolToast(context, "文件过大，最大支持 10MB")
                    }
                    else -> {
                        fileName = result.name
                        rawMarkdown = ""
                        showToolToast(context, "文件读取失败")
                    }
                }
            }
        }
    }

    EpScaffold(
        title = "Markdown 阅读器",
        subtitle = "本地阅读 .md 文件，支持标题 / 代码块 / 列表 / 链接等语法",
        onBack = onBack,
        onOpenWeb = onOpenWeb,
        webPath = "/tools/markdown",
    ) {
        WebToolbar {
            ToolbarLeft {
                // 只读文件名输入框
                Box(
                    modifier = Modifier
                        .width(240.dp)
                        .height(32.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (palette.isDark) Color.White.copy(alpha = 0.04f) else Color(0xFFFDFBF8))
                        .border(1.dp, if (palette.isDark) Color(0xFFE8DCC8).copy(alpha = 0.12f) else Color(0xFFE4DDD0), RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        EpGlyphIcon(EpGlyph.Document, palette.text2, size = 15.dp)
                        Text(
                            text = if (fileName.isEmpty()) "文件名" else fileName,
                            color = if (fileName.isEmpty()) palette.text3 else palette.text,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                EpButton(
                    text = "打开文件",
                    onClick = { fileLauncher.launch(arrayOf("*/*")) },
                    small = true,
                )
                EpButton(
                    text = "清空",
                    onClick = {
                        rawMarkdown = ""
                        fileName = ""
                        showToolToast(context, "已清空")
                    },
                    small = true,
                )
            }
            ToolbarRight {
                EpButton(
                    text = "复制 HTML",
                    onClick = {
                        if (htmlContent.isNotEmpty()) {
                            copyToolText(context, htmlContent, "已复制", "复制失败，请手动选择文本")
                        }
                    },
                    small = true,
                    enabled = htmlContent.isNotEmpty(),
                )
                EpTabletToolbarActions(
                    title = "Markdown 阅读器",
                    webPath = "/tools/markdown",
                    onOpenWeb = onOpenWeb,
                    onRefresh = null,
                )
            }
        }

        if (htmlContent.isEmpty()) {
            EpCard(
                modifier = Modifier.fillMaxWidth(),
                padding = PaddingValues(vertical = 60.dp),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    EpGlyphIcon(EpGlyph.Document, palette.text2, size = 48.dp)
                    Text("暂无内容", color = palette.text, fontSize = 16.sp)
                    Text(
                        text = "点击「打开文件」选择 .md 或 .txt 文件，或粘贴 Markdown 文本",
                        color = palette.text2,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        } else {
            val baseFont = if (compact) 14.sp else 15.sp
            val lineHeight = if (compact) 25.sp else 27.sp
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.bg2)
                    .border(1.dp, palette.border, RoundedCornerShape(12.dp))
                    .padding(if (compact) 12.dp else 16.dp),
            ) {
                SelectionContainer {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        MarkdownBlocksView(
                            blocks = blocks,
                            palette = palette,
                            fontSize = baseFont,
                            lineHeight = lineHeight,
                            compact = false,
                            quote = false,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MarkdownBlocksView(
    blocks: List<MdBlock>,
    palette: Palette,
    fontSize: TextUnit,
    lineHeight: TextUnit,
    compact: Boolean,
    quote: Boolean,
) {
    blocks.forEach { block ->
        MarkdownBlockView(block, palette, fontSize, lineHeight, compact, quote)
    }
}

@Composable
private fun MarkdownBlockView(
    block: MdBlock,
    palette: Palette,
    fontSize: TextUnit,
    lineHeight: TextUnit,
    compact: Boolean,
    quote: Boolean,
) {
    when (block) {
        is MdBlock.Heading -> {
            val headingSize = when (block.level) {
                2 -> 20.sp
                3 -> 17.sp
                else -> 15.sp
            }
            val headingLine = when (block.level) {
                2 -> 30.sp
                3 -> 26.sp
                else -> 23.sp
            }
            val top = when (block.level) {
                2 -> if (compact) 14.dp else 28.dp
                3 -> if (compact) 12.dp else 24.dp
                else -> if (compact) 10.dp else 20.dp
            }
            val bottom = when (block.level) {
                2 -> if (compact) 7.dp else 14.dp
                3 -> if (compact) 6.dp else 12.dp
                else -> if (compact) 5.dp else 10.dp
            }
            val annotated = remember(block.children, palette) { buildMdInline(block.children, palette, headingSize) }
            Text(
                text = annotated,
                color = palette.primary,
                fontSize = headingSize,
                lineHeight = headingLine,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = if (quote) top * 0.5f else top, bottom = if (quote) bottom * 0.5f else bottom),
            )
        }
        is MdBlock.Paragraph -> {
            val vertical = when {
                quote -> 6.dp
                compact -> 4.dp
                else -> 14.dp
            }
            MarkdownParagraphView(
                children = block.children,
                palette = palette,
                fontSize = fontSize,
                lineHeight = lineHeight,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = vertical),
            )
        }
        is MdBlock.CodeBlock -> {
            val vertical = when {
                compact -> 8.dp
                quote -> 10.dp
                else -> 16.dp
            }
            MarkdownCodeView(block, palette, Modifier.fillMaxWidth().padding(vertical = vertical))
        }
        is MdBlock.Quote -> {
            val vertical = if (compact) 8.dp else 16.dp
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = vertical)
                    .clip(RoundedCornerShape(topStart = 0.dp, topEnd = 8.dp, bottomEnd = 8.dp, bottomStart = 0.dp))
                    .background(palette.accent.copy(alpha = 0.05f)),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                ) {
                    Box(
                        modifier = Modifier
                            .width(4.dp)
                            .fillMaxHeight()
                            .background(palette.accent),
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        MarkdownBlocksView(block.blocks, palette, fontSize, lineHeight, compact = false, quote = true)
                    }
                }
            }
        }
        is MdBlock.ListBlock -> {
            MarkdownListView(block, palette, fontSize, lineHeight, compact, quote)
        }
        is MdBlock.Table -> {
            val vertical = if (compact) 8.dp else 16.dp
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = vertical),
            ) {
                MarkdownTableRow(block.headers, block.aligns, header = true, striped = false, palette = palette, fontSize = fontSize)
                block.rows.forEachIndexed { index, row ->
                    MarkdownTableRow(row, block.aligns, header = false, striped = index % 2 == 1, palette = palette, fontSize = fontSize)
                }
            }
        }
        MdBlock.Hr -> {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = if (compact) 14.dp else 28.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(palette.border),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MarkdownParagraphView(
    children: List<MdInline>,
    palette: Palette,
    fontSize: TextUnit,
    lineHeight: TextUnit,
    modifier: Modifier = Modifier,
) {
    val standaloneImage = when (val only = children.singleOrNull()) {
        is MdInline.Image -> only
        is MdInline.Link -> (only.children.singleOrNull() as? MdInline.Image)?.let { image ->
            image to MarkdownLogic.safeLinkUrl(only.href)
        }
        else -> null
    }
    if (standaloneImage is MdInline.Image) {
        MarkdownImageNode(
            image = standaloneImage,
            href = null,
            modifier = modifier.fillMaxWidth(),
            fillWidth = true,
            palette = palette,
        )
        return
    }
    if (standaloneImage is Pair<*, *>) {
        @Suppress("UNCHECKED_CAST")
        val pair = standaloneImage as Pair<MdInline.Image, String?>
        MarkdownImageNode(
            image = pair.first,
            href = pair.second,
            modifier = modifier.fillMaxWidth(),
            fillWidth = true,
            palette = palette,
        )
        return
    }
    if (children.none { it is MdInline.Image }) {
        val annotated = remember(children, palette, fontSize) { buildMdInline(children, palette, fontSize) }
        Text(
            text = annotated,
            color = palette.text,
            fontSize = fontSize,
            lineHeight = lineHeight,
            modifier = modifier,
        )
        return
    }

    // 图片与文字混排:FlowRow 分段布局
    val segments = remember(children) {
        val result = mutableListOf<Any>()
        val textRun = mutableListOf<MdInline>()
        for (inline in children) {
            if (inline is MdInline.Image) {
                if (textRun.isNotEmpty()) {
                    result.add(textRun.toList())
                    textRun.clear()
                }
                result.add(inline)
            } else {
                textRun.add(inline)
            }
        }
        if (textRun.isNotEmpty()) result.add(textRun.toList())
        result
    }
    FlowRow(modifier = modifier) {
        segments.forEach { segment ->
            when (segment) {
                is MdInline.Image -> MarkdownImageNode(
                    image = segment,
                    href = null,
                    modifier = Modifier.heightIn(max = 240.dp),
                    fillWidth = false,
                    palette = palette,
                )
                is List<*> -> {
                    val inlines = segment as List<MdInline>
                    val annotated = buildMdInline(inlines, palette, fontSize)
                    Text(
                        text = annotated,
                        color = palette.text,
                        fontSize = fontSize,
                        lineHeight = lineHeight,
                    )
                }
            }
        }
    }
}

@Composable
private fun MarkdownImageNode(
    image: MdInline.Image,
    href: String?,
    modifier: Modifier,
    fillWidth: Boolean,
    palette: Palette,
) {
    val uriHandler = LocalUriHandler.current
    val url = MarkdownLogic.resolveUrl(image.src)
    val alt = image.alt.ifBlank { "图片" }
    if (url == null) {
        Text(
            text = if (image.alt.isNotEmpty()) image.alt else "[图片]",
            color = palette.text2,
            fontSize = 13.sp,
            modifier = Modifier.padding(vertical = 4.dp),
        )
        return
    }
    val clickable = if (href != null && !href.startsWith("#")) {
        Modifier.epClickable { runCatching { uriHandler.openUri(href) } }
    } else {
        Modifier
    }
    val shape = RoundedCornerShape(8.dp)
    val sizeModifier = if (fillWidth) Modifier.fillMaxWidth().heightIn(max = 420.dp) else Modifier.heightIn(max = 240.dp)
    AsyncImage(
        model = url,
        contentDescription = alt,
        contentScale = ContentScale.Fit,
        modifier = modifier
            .then(sizeModifier)
            .clip(shape)
            .background(palette.bg2)
            .then(clickable),
    )
}

@Composable
private fun MarkdownCodeView(block: MdBlock.CodeBlock, palette: Palette, modifier: Modifier = Modifier) {
    val tokens = remember(block.code, block.language) { MarkdownHighlighter.tokenize(block.code, block.language) }
    val annotated = remember(tokens) { buildHighlighted(tokens) }
    val scrollState = rememberScrollState()
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF1E2A3A))
            .horizontalScroll(scrollState)
            .padding(horizontal = 18.dp, vertical = 14.dp),
    ) {
        Text(
            text = annotated,
            color = Color(0xFFE8DCC8),
            fontSize = 13.sp,
            lineHeight = 21.5.sp,
            fontFamily = FontFamily.Monospace,
            softWrap = false,
        )
    }
}

@Composable
private fun MarkdownListView(
    block: MdBlock.ListBlock,
    palette: Palette,
    fontSize: TextUnit,
    lineHeight: TextUnit,
    compact: Boolean,
    quote: Boolean,
) {
    val vertical = when {
        quote -> 6.dp
        compact -> 6.dp
        else -> 14.dp
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = vertical),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        block.items.forEachIndexed { index, item ->
            Row(modifier = Modifier.fillMaxWidth()) {
                if (item.task != null) {
                    Box(
                        modifier = Modifier
                            .width(24.dp)
                            .padding(top = 5.dp),
                    ) {
                        MarkdownTaskCheckbox(checked = item.task, palette = palette)
                    }
                } else {
                    val marker = if (block.ordered) "${block.start + index}." else "\u2022"
                    Text(
                        text = marker,
                        color = palette.text,
                        fontSize = fontSize,
                        lineHeight = lineHeight,
                        fontWeight = if (block.ordered) FontWeight.Normal else FontWeight.Normal,
                        textAlign = TextAlign.End,
                        modifier = Modifier
                            .width(if (block.ordered) 30.dp else 22.dp)
                            .padding(end = 7.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    MarkdownBlocksView(
                        blocks = item.blocks,
                        palette = palette,
                        fontSize = fontSize,
                        lineHeight = lineHeight,
                        compact = true,
                        quote = quote,
                    )
                }
            }
        }
    }
}

@Composable
private fun MarkdownTaskCheckbox(checked: Boolean, palette: Palette) {
    val shape = RoundedCornerShape(3.dp)
    if (checked) {
        Box(
            modifier = Modifier
                .size(15.dp)
                .clip(shape)
                .background(palette.brand),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.size(10.dp)) {
                val path = Path().apply {
                    moveTo(size.width * 0.12f, size.height * 0.52f)
                    lineTo(size.width * 0.42f, size.height * 0.82f)
                    lineTo(size.width * 0.9f, size.height * 0.2f)
                }
                drawPath(
                    path = path,
                    color = palette.brandText,
                    style = Stroke(width = size.width * 0.16f, cap = StrokeCap.Round),
                )
            }
        }
    } else {
        Box(
            modifier = Modifier
                .size(15.dp)
                .clip(shape)
                .background(palette.card)
                .border(1.dp, palette.border, shape),
        )
    }
}

@Composable
private fun MarkdownTableRow(
    cells: List<List<MdInline>>,
    aligns: List<String?>,
    header: Boolean,
    striped: Boolean,
    palette: Palette,
    fontSize: TextUnit,
) {
    val rowBg = if (striped) palette.bg2 else Color.Transparent
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
    ) {
        cells.forEachIndexed { index, cell ->
            val align = when (aligns.getOrNull(index)) {
                "center" -> TextAlign.Center
                "right" -> TextAlign.End
                else -> TextAlign.Start
            }
            val annotated = remember(cell, palette) { buildMdInline(cell, palette, fontSize) }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(rowBg)
                    .border(0.5.dp, palette.border)
                    .padding(horizontal = 13.dp, vertical = 8.dp),
            ) {
                Text(
                    text = annotated,
                    color = palette.text,
                    fontSize = fontSize,
                    lineHeight = (fontSize.value * 1.7f).sp,
                    fontWeight = if (header) FontWeight.SemiBold else FontWeight.Normal,
                    textAlign = align,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

private fun buildMdInline(inlines: List<MdInline>, palette: Palette, fontSize: TextUnit): AnnotatedString =
    buildAnnotatedString {
        appendMdInlineList(inlines, palette, fontSize)
    }

private fun AnnotatedString.Builder.appendMdInlineList(
    inlines: List<MdInline>,
    palette: Palette,
    fontSize: TextUnit,
) {
    for (inline in inlines) {
        when (inline) {
            is MdInline.Text -> append(inline.text)
            is MdInline.Code -> {
                withStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = (fontSize.value - 2f).coerceAtLeast(10f).sp,
                        color = palette.text,
                        background = palette.bg2,
                    ),
                ) {
                    append(inline.text)
                }
            }
            is MdInline.Strong -> {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                    appendMdInlineList(inline.children, palette, fontSize)
                }
            }
            is MdInline.Em -> {
                withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                    appendMdInlineList(inline.children, palette, fontSize)
                }
            }
            is MdInline.Del -> {
                withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                    appendMdInlineList(inline.children, palette, fontSize)
                }
            }
            is MdInline.Link -> {
                val safe = MarkdownLogic.safeLinkUrl(inline.href)
                val linkStyle = SpanStyle(color = palette.accent, textDecoration = TextDecoration.Underline)
                if (safe != null && !safe.startsWith("#")) {
                    withLink(
                        LinkAnnotation.Url(
                            url = safe,
                            styles = TextLinkStyles(style = linkStyle),
                        ),
                    ) {
                        appendMdInlineList(inline.children, palette, fontSize)
                    }
                } else {
                    withStyle(linkStyle) {
                        appendMdInlineList(inline.children, palette, fontSize)
                    }
                }
            }
            is MdInline.Image -> append(inline.alt)
            MdInline.SoftBreak -> append(" ")
            MdInline.HardBreak -> append("\n")
        }
    }
}

private fun buildHighlighted(tokens: List<MarkdownHighlighter.Token>): AnnotatedString =
    buildAnnotatedString {
        for (token in tokens) {
            val color = when (token.kind) {
                MdTokenKind.Plain -> null
                MdTokenKind.Comment -> Color(0xFF8B9BB0)
                MdTokenKind.Keyword -> Color(0xFFFF7B72)
                MdTokenKind.String -> Color(0xFFA5D6FF)
                MdTokenKind.Number -> Color(0xFF79C0FF)
                MdTokenKind.Title -> Color(0xFFD2A8FF)
                MdTokenKind.Type -> Color(0xFFFFA657)
                MdTokenKind.Attr -> Color(0xFF79C0FF)
                MdTokenKind.Tag -> Color(0xFF7EE787)
                MdTokenKind.Meta -> Color(0xFF8B9BB0)
                MdTokenKind.Addition -> Color(0xFFAFF5B4)
                MdTokenKind.Deletion -> Color(0xFFFFDCD7)
            }
            val background = when (token.kind) {
                MdTokenKind.Addition -> Color(0xFF3FB950).copy(alpha = 0.16f)
                MdTokenKind.Deletion -> Color(0xFFF85149).copy(alpha = 0.16f)
                else -> null
            }
            if (color == null) {
                append(token.text)
            } else {
                withStyle(
                    SpanStyle(
                        color = color,
                        fontStyle = if (token.kind == MdTokenKind.Comment) FontStyle.Italic else FontStyle.Normal,
                        background = background ?: Color.Transparent,
                    ),
                ) {
                    append(token.text)
                }
            }
        }
    }
