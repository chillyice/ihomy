@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package top.ihomy.app.nativeclient.features.schedule

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.theme.Palette
import top.ihomy.app.nativeclient.features.book.showToast

// ---------------------------------------------------------------------------
// 日程内容轻量格式(对齐 web utils/scheduleContent.js)
// ---------------------------------------------------------------------------

internal data class ScheduleContentLine(
    val type: String,
    val checked: Boolean,
    val text: String,
)

private val SCHEDULE_TASK_RE = Regex("^\\s*[-*]\\s+\\[([ xX])]\\s?(.*)$")

internal fun parseScheduleContent(raw: String?): List<ScheduleContentLine> {
    val text = raw.orEmpty()
    if (text.isEmpty()) return emptyList()
    return text.replace(Regex("\\r\\n?"), "\n").split("\n").map { line ->
        val match = SCHEDULE_TASK_RE.matchEntire(line)
        if (match != null) {
            ScheduleContentLine("task", match.groupValues[1].equals("x", ignoreCase = true), match.groupValues[2])
        } else {
            ScheduleContentLine("text", false, line)
        }
    }
}

internal fun serializeScheduleContent(lines: List<ScheduleContentLine>): String =
    lines.joinToString("\n") { line ->
        if (line.type == "task") {
            // 与 web 一致:任务行行尾空格去掉;普通行保持原样
            ((if (line.checked) "- [x] " else "- [ ] ") + line.text).trimEnd()
        } else {
            line.text
        }
    }

internal fun toggleScheduleTask(raw: String?, index: Int, checked: Boolean?): String {
    val lines = parseScheduleContent(raw).toMutableList()
    val line = lines.getOrNull(index) ?: return raw.orEmpty()
    if (line.type != "task") return raw.orEmpty()
    lines[index] = line.copy(checked = checked ?: !line.checked)
    return serializeScheduleContent(lines)
}

internal fun isBlankScheduleContent(raw: String?): Boolean =
    parseScheduleContent(raw).none { it.text.trim().isNotEmpty() }

internal fun scheduleContentLength(raw: String?): Int = raw.orEmpty().length

// ---------------------------------------------------------------------------
// 行内 Markdown 解析与渲染(加粗 / 斜体 / 下划线 / 删除线)
// ---------------------------------------------------------------------------

private data class MdStyle(
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strike: Boolean = false,
)

private data class MdToken(
    val text: String,
    val style: MdStyle,
    val marker: Boolean = false,
)

private fun tokenizeMarkdown(input: String): List<MdToken> {
    val out = mutableListOf<MdToken>()

    fun parse(start: Int, end: Int, style: MdStyle) {
        var i = start
        val plain = StringBuilder()
        fun flush() {
            if (plain.isNotEmpty()) {
                out.add(MdToken(plain.toString(), style))
                plain.clear()
            }
        }
        while (i < end) {
            when {
                input.startsWith("**", i) -> {
                    val close = input.indexOf("**", i + 2)
                    if (close > i + 2 && close < end) {
                        flush()
                        out.add(MdToken("**", style, marker = true))
                        parse(i + 2, close, style.copy(bold = !style.bold))
                        out.add(MdToken("**", style, marker = true))
                        i = close + 2
                    } else {
                        plain.append(input[i]); i++
                    }
                }
                input.startsWith("~~", i) -> {
                    val close = input.indexOf("~~", i + 2)
                    if (close > i + 2 && close < end) {
                        flush()
                        out.add(MdToken("~~", style, marker = true))
                        parse(i + 2, close, style.copy(strike = !style.strike))
                        out.add(MdToken("~~", style, marker = true))
                        i = close + 2
                    } else {
                        plain.append(input[i]); i++
                    }
                }
                input.startsWith("<u>", i) -> {
                    val close = input.indexOf("</u>", i + 3)
                    if (close > i + 3 && close < end) {
                        flush()
                        out.add(MdToken("<u>", style, marker = true))
                        parse(i + 3, close, style.copy(underline = !style.underline))
                        out.add(MdToken("</u>", style, marker = true))
                        i = close + 4
                    } else {
                        plain.append(input[i]); i++
                    }
                }
                input[i] == '*' && !input.startsWith("**", i) -> {
                    val close = input.indexOf('*', i + 1)
                    if (close > i + 1 && close < end && !input.startsWith("**", close)) {
                        flush()
                        out.add(MdToken("*", style, marker = true))
                        parse(i + 1, close, style.copy(italic = !style.italic))
                        out.add(MdToken("*", style, marker = true))
                        i = close + 1
                    } else {
                        plain.append(input[i]); i++
                    }
                }
                else -> {
                    plain.append(input[i]); i++
                }
            }
        }
        flush()
    }

    parse(0, input.length, MdStyle())
    return out
}

private fun decorationOf(underline: Boolean, strike: Boolean): TextDecoration = when {
    underline && strike -> TextDecoration.Underline + TextDecoration.LineThrough
    underline -> TextDecoration.Underline
    strike -> TextDecoration.LineThrough
    else -> TextDecoration.None
}

private class MarkdownVisualTransformation(
    private val palette: Palette,
    private val done: Boolean,
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val tokens = tokenizeMarkdown(text.text)
        val builder = AnnotatedString.Builder()
        tokens.forEach { token ->
            val chunk = if (token.marker) "\u200B".repeat(token.text.length) else token.text
            val start = builder.length
            builder.append(chunk)
            if (!token.marker) {
                builder.addStyle(
                    SpanStyle(
                        color = if (done) palette.text2 else palette.text,
                        fontWeight = if (token.style.bold) FontWeight.Bold else FontWeight.Normal,
                        fontStyle = if (token.style.italic) FontStyle.Italic else FontStyle.Normal,
                        textDecoration = decorationOf(token.style.underline, token.style.strike || done),
                    ),
                    start,
                    builder.length,
                )
            }
        }
        return TransformedText(builder.toAnnotatedString(), OffsetMapping.Identity)
    }
}

private fun buildDisplayAnnotatedString(text: String): AnnotatedString {
    val builder = AnnotatedString.Builder()
    tokenizeMarkdown(text).forEach { token ->
        if (token.marker) return@forEach
        val start = builder.length
        builder.append(token.text)
        if (token.text.isNotEmpty()) {
            builder.addStyle(
                SpanStyle(
                    fontWeight = if (token.style.bold) FontWeight.Bold else null,
                    fontStyle = if (token.style.italic) FontStyle.Italic else null,
                    textDecoration = decorationOf(token.style.underline, token.style.strike)
                        .takeIf { it != TextDecoration.None },
                ),
                start,
                builder.length,
            )
        }
    }
    return builder.toAnnotatedString()
}

/** 详情页/内容区只读渲染;interactive=true 时勾选任务行会回调新内容。 */
@Composable
internal fun ScheduleContent(
    content: String,
    interactive: Boolean,
    onToggle: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    val lines = parseScheduleContent(content)
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        lines.forEachIndexed { index, line ->
            if (line.type == "task") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    TaskCheckBox(
                        checked = line.checked,
                        enabled = interactive,
                        onClick = { onToggle(toggleScheduleTask(content, index, !line.checked)) },
                    )
                    Text(
                        text = buildDisplayAnnotatedString(line.text),
                        color = if (line.checked) palette.text2 else palette.text,
                        fontSize = 13.sp,
                        lineHeight = 21.sp,
                        textDecoration = if (line.checked) TextDecoration.LineThrough else null,
                        modifier = Modifier.weight(1f),
                    )
                }
            } else if (line.text.isNotEmpty()) {
                Text(
                    text = buildDisplayAnnotatedString(line.text),
                    color = palette.text,
                    fontSize = 13.sp,
                    lineHeight = 21.sp,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun TaskCheckBox(
    checked: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(4.dp)
    Box(
        modifier = modifier
            .padding(top = 2.dp)
            .size(18.dp)
            .clip(shape)
            .background(if (checked) palette.primary else Color.Transparent, shape)
            .border(
                if (checked) 0.dp else 1.5.dp,
                if (checked) palette.primary else palette.text2,
                shape,
            )
            .then(
                if (enabled) Modifier.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClick,
                ) else Modifier,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) {
            Text(
                text = "✓",
                color = palette.brandText,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 11.sp,
            )
        }
    }
}

// ---------------------------------------------------------------------------
// 表单内容编辑器:紧凑输入 + 展开行编辑(加粗/斜体/下划线/删除线/勾选条目)
// ---------------------------------------------------------------------------

private data class EditorLine(
    val id: Long,
    val type: String = "text",
    val checked: Boolean = false,
    val value: TextFieldValue = TextFieldValue(""),
)

/** 1:1 对齐 ScheduleContentEditor.vue 的交互与 Markdown 存储;编辑器采用原生行内编辑近似 contenteditable。 */
@Composable
internal fun ScheduleContentEditor(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    maxLength: Int = 500,
    placeholder: String = "补充说明（可选）",
    onExpandedChange: (Boolean) -> Unit = {},
) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    var expanded by remember { mutableStateOf(false) }
    var lines by remember { mutableStateOf<List<EditorLine>>(emptyList()) }
    var focusedId by remember { mutableStateOf<Long?>(null) }
    var focusTargetId by remember { mutableStateOf<Long?>(null) }
    var nextId by remember { mutableStateOf(1L) }

    fun allocId(): Long {
        val id = nextId
        nextId += 1
        return id
    }

    fun editorText(list: List<EditorLine>): String = serializeScheduleContent(
        list.map {
            ScheduleContentLine(
                type = it.type,
                checked = it.checked,
                text = it.value.text,
            )
        },
    )

    fun emit(list: List<EditorLine>) {
        lines = list
        onValueChange(editorText(list))
    }

    fun openExpanded() {
        if (expanded) return
        val parsed = parseScheduleContent(value)
        val seeded = if (parsed.isEmpty()) {
            listOf(EditorLine(id = allocId(), value = TextFieldValue("")))
        } else {
            parsed.map { EditorLine(id = allocId(), type = it.type, checked = it.checked, value = TextFieldValue(it.text)) }
        }
        lines = seeded
        expanded = true
        onExpandedChange(true)
        focusedId = seeded.last().id
        focusTargetId = seeded.last().id
    }

    fun closeExpanded() {
        if (!expanded) return
        val content = editorText(lines)
        if (scheduleContentLength(content) > maxLength) {
            showToast(context, "内容不能超过 $maxLength 个字")
            return
        }
        onValueChange(content)
        expanded = false
        onExpandedChange(false)
        focusedId = null
        focusTargetId = null
    }

    fun updateLine(index: Int, line: EditorLine, emitNow: Boolean = true) {
        if (index !in lines.indices) return
        val next = lines.toMutableList()
        next[index] = line
        if (emitNow) emit(next) else lines = next
    }

    fun insertNewLine(index: Int, newValue: TextFieldValue) {
        val parts = newValue.text.split("\n")
        val current = lines.getOrNull(index) ?: return
        val firstText = parts.firstOrNull().orEmpty()
        val firstSelection = if (parts.size == 1) {
            newValue.selection
        } else {
            TextRange(firstText.length.coerceAtMost(newValue.selection.start))
        }
        val next = lines.toMutableList()
        next[index] = current.copy(value = TextFieldValue(firstText, firstSelection))
        val added = mutableListOf<EditorLine>()
        parts.drop(1).forEach { part ->
            added.add(
                EditorLine(
                    id = allocId(),
                    type = "text",
                    checked = false,
                    value = TextFieldValue(part, TextRange(part.length)),
                ),
            )
        }
        next.addAll(index + 1, added)
        emit(next)
        val lastAdded = added.lastOrNull()
        if (lastAdded != null) {
            focusedId = lastAdded.id
            focusTargetId = lastAdded.id
        }
    }

    fun onLineValueChange(index: Int, newValue: TextFieldValue) {
        if (newValue.text.contains('\n')) {
            insertNewLine(index, newValue)
            return
        }
        val current = lines.getOrNull(index) ?: return
        updateLine(index, current.copy(value = newValue))
    }

    fun toggleTaskAt(index: Int) {
        val current = lines.getOrNull(index) ?: return
        updateLine(index, current.copy(type = if (current.type == "task") "text" else "task", checked = false))
    }

    fun handleBackspace(index: Int): Boolean {
        val current = lines.getOrNull(index) ?: return false
        val sel = current.value.selection
        if (!sel.collapsed || sel.start != 0) return false
        if (current.type == "task") {
            updateLine(index, current.copy(type = "text", checked = false))
            return true
        }
        if (index <= 0) return false
        val prev = lines.getOrNull(index - 1) ?: return false
        val next = lines.toMutableList()
        val currentText = current.value.text
        if (currentText.trim().isEmpty()) {
            next.removeAt(index)
        } else if (prev.type == "task") {
            val merged = prev.copy(
                value = TextFieldValue(prev.value.text + currentText, TextRange(prev.value.text.length + currentText.length)),
            )
            next[index - 1] = merged
            next.removeAt(index)
            focusTargetId = prev.id
        } else {
            val merged = prev.copy(
                value = TextFieldValue(prev.value.text + currentText, TextRange(prev.value.text.length + currentText.length)),
            )
            next[index - 1] = merged
            next.removeAt(index)
            focusTargetId = prev.id
        }
        lines = next
        onValueChange(editorText(next))
        if (focusTargetId == null) focusTargetId = prev.id
        return true
    }

    fun applyFormat(index: Int, mode: String) {
        val current = lines.getOrNull(index) ?: return
        val text = current.value.text
        val sel = current.value.selection
        val open: String
        val close: String
        when (mode) {
            "bold" -> { open = "**"; close = "**" }
            "italic" -> { open = "*"; close = "*" }
            "underline" -> { open = "<u>"; close = "</u>" }
            else -> { open = "~~"; close = "~~" }
        }
        val start = sel.min.coerceIn(0, text.length)
        val end = sel.max.coerceIn(0, text.length)
        if (start == end) {
            val newText = text.substring(0, start) + open + close + text.substring(start)
            val cursor = start + open.length
            updateLine(index, current.copy(value = TextFieldValue(newText, TextRange(cursor))))
            focusTargetId = current.id
            return
        }
        val selected = text.substring(start, end)
        val wrappedOutside = start >= open.length && end + close.length <= text.length &&
            text.regionMatches(start - open.length, open, 0, open.length) &&
            text.regionMatches(end, close, 0, close.length)
        val wrappedInside = selected.length >= open.length + close.length &&
            selected.startsWith(open) && selected.endsWith(close)
        if (wrappedOutside) {
            val newText = text.substring(0, start - open.length) + selected + text.substring(end + close.length)
            val newStart = start - open.length
            updateLine(index, current.copy(value = TextFieldValue(newText, TextRange(newStart, newStart + selected.length))))
        } else if (wrappedInside) {
            val inner = selected.substring(open.length, selected.length - close.length)
            val newText = text.substring(0, start) + inner + text.substring(end)
            updateLine(index, current.copy(value = TextFieldValue(newText, TextRange(start, start + inner.length))))
        } else {
            val newText = text.substring(0, start) + open + selected + close + text.substring(end)
            updateLine(
                index,
                current.copy(value = TextFieldValue(newText, TextRange(start + open.length, end + open.length))),
            )
        }
    }

    Box(modifier = modifier.fillMaxWidth()) {
        if (!expanded) {
            Box(modifier = Modifier.fillMaxWidth()) {
                EpInput(
                    value = value,
                    onValueChange = { next ->
                        onValueChange(if (next.length > maxLength) next.take(maxLength) else next)
                    },
                    modifier = Modifier.fillMaxWidth().padding(end = 32.dp),
                    placeholder = placeholder,
                    singleLine = false,
                    minHeight = 60.dp,
                    maxLines = 2,
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 4.dp, end = 4.dp)
                        .size(26.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { openExpanded() },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(text = "⤢", color = palette.text2, fontSize = 15.sp)
                }
            }
        } else {
            val shape = RoundedCornerShape(10.dp)
            val serialized = editorText(lines)
            val charCount = scheduleContentLength(serialized)
            val overLimit = charCount > maxLength
            val focusedIndex = lines.indexOfFirst { it.id == focusedId }.let { if (it < 0) lines.lastIndex else it }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(if (palette.isDark) palette.card else palette.card)
                    .border(1.dp, palette.border, shape),
            ) {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FormatTool("B", active = false, bold = true) { applyFormat(focusedIndex, "bold") }
                    FormatTool("I", active = false, italic = true) { applyFormat(focusedIndex, "italic") }
                    FormatTool("U", active = false, underline = true) { applyFormat(focusedIndex, "underline") }
                    FormatTool("S", active = false, strike = true) { applyFormat(focusedIndex, "strike") }
                    Box(modifier = Modifier.width(1.dp).height(20.dp).background(palette.border))
                    FormatTool(
                        text = "✓ 勾选条目",
                        active = lines.getOrNull(focusedIndex)?.type == "task",
                        wide = true,
                        onClick = { toggleTaskAt(focusedIndex) },
                    )
                    Text(
                        text = "$charCount/$maxLength",
                        color = if (overLimit) palette.danger else palette.text3,
                        fontSize = 12.sp,
                        fontWeight = if (overLimit) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.padding(start = 2.dp),
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .border(1.dp, palette.border, RoundedCornerShape(8.dp))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = { closeExpanded() },
                            )
                            .padding(horizontal = 9.dp, vertical = 6.dp),
                    ) {
                        Text(text = "收起", color = palette.text, fontSize = 12.sp)
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(palette.border),
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 144.dp, max = 240.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        lines.forEachIndexed { index, line ->
                            key(line.id) {
                                val focusRequester = remember { FocusRequester() }
                                LaunchedEffect(focusTargetId, line.id) {
                                    if (focusTargetId == line.id) {
                                        runCatching { focusRequester.requestFocus() }
                                        focusTargetId = null
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp),
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    if (line.type == "task") {
                                        TaskCheckBox(
                                            checked = line.checked,
                                            enabled = true,
                                            onClick = {
                                                updateLine(
                                                    index,
                                                    line.copy(checked = !line.checked, value = line.value.copy(selection = TextRange(line.value.text.length))),
                                                )
                                            },
                                            modifier = Modifier.padding(top = 3.dp),
                                        )
                                    }
                                    Box(modifier = Modifier.weight(1f)) {
                                        BasicTextField(
                                            value = line.value,
                                            onValueChange = { next -> onLineValueChange(index, next) },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .focusRequester(focusRequester)
                                                .onFocusChanged { state ->
                                                    if (state.isFocused) {
                                                        focusedId = line.id
                                                    } else if (focusedId == line.id) {
                                                        focusedId = null
                                                    }
                                                }
                                                .onPreviewKeyEvent { event ->
                                                    if (event.type == KeyEventType.KeyDown && event.key == Key.Backspace) {
                                                        handleBackspace(index)
                                                    } else {
                                                        false
                                                    }
                                                },
                                            textStyle = TextStyle(
                                                color = if (line.checked) palette.text2 else palette.text,
                                                fontSize = 15.sp,
                                                lineHeight = 26.sp,
                                            ),
                                            cursorBrush = SolidColor(palette.brand),
                                            visualTransformation = MarkdownVisualTransformation(palette, line.checked),
                                        )
                                        if (serialized.isBlank() && index == lines.lastIndex && line.value.text.isEmpty()) {
                                            Text(
                                                text = "写点补充说明…",
                                                color = palette.text3,
                                                fontSize = 15.sp,
                                                lineHeight = 26.sp,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                Text(
                    text = "点击行首方框可勾选并划掉该行，再点一次取消",
                    color = palette.text2,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun FormatTool(
    text: String,
    active: Boolean,
    bold: Boolean = false,
    italic: Boolean = false,
    underline: Boolean = false,
    strike: Boolean = false,
    wide: Boolean = false,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = Modifier
            .heightIn(min = 30.dp)
            .widthIn(min = if (wide) 0.dp else 32.dp)
            .clip(shape)
            .background(if (active) palette.leafWash else palette.card2, shape)
            .border(1.dp, if (active) palette.leaf else palette.border, shape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = if (wide) 10.dp else 9.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (active) palette.leafInk else palette.text,
            fontSize = 13.sp,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium,
            fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal,
            textDecoration = decorationOf(underline, strike).takeIf { it != TextDecoration.None },
            maxLines = 1,
        )
    }
}
