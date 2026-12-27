package top.ihomy.app.nativeclient.features.book

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.WebGlyph
import top.ihomy.app.nativeclient.core.design.WebGlyphIcon
import top.ihomy.app.nativeclient.core.design.epClickable
import java.math.BigDecimal

/** 单笔与周期金额均对应 DECIMAL(10,2)。不把粘贴的负数悄悄变成正数。 */
internal object BookEntryMoney {
    private val syntax = Regex("""(?:[0-9]{1,8}(?:\.[0-9]{0,2})?|\.[0-9]{1,2})""")
    private val limit = BigDecimal("99999999.99")
    private val cent = BigDecimal("0.01")

    private fun amount(input: String): BigDecimal? {
        val text = input.trim()
        if (!syntax.matches(text)) return null
        return text.toBigDecimalOrNull()?.takeIf { it <= limit }
    }

    fun parse(input: String): BigDecimal? = amount(input)?.takeIf { it.signum() > 0 }

    fun step(input: String, delta: Int): String? {
        val current = if (input.isBlank()) BigDecimal.ZERO else amount(input) ?: return null
        val next = current.add(BigDecimal.valueOf(delta.toLong()))
        if (next > limit || (next <= BigDecimal.ZERO && current <= cent)) return null
        return next.max(cent).setScale(2).toPlainString()
    }
}

@Composable
internal fun BookAmountInput(value: String, step: Int, onChange: (String) -> Unit) {
    EpInput(
        value = value,
        onValueChange = { onChange(it.replace('。', '.').replace('．', '.')) },
        placeholder = "0.00",
        keyboardType = KeyboardType.Decimal,
        minHeight = 44.dp,
        isError = value.isNotBlank() && value != "." && value != "0" && BookEntryMoney.parse(value) == null,
        textAlign = TextAlign.Center,
        leading = { MoneyStep(value, -step, onChange) },
        trailing = { MoneyStep(value, step, onChange) },
    )
}

@Composable
private fun MoneyStep(value: String, delta: Int, onChange: (String) -> Unit) {
    val palette = LocalPalette.current
    val next = BookEntryMoney.step(value, delta)
    val label = if (delta < 0) "减少" else "增加"
    Box(
        modifier = Modifier
            .size(44.dp)
            .background(palette.text.copy(alpha = 0.055f))
            .semantics {
                role = Role.Button
                contentDescription = label + kotlin.math.abs(delta) + " 元"
            }
            .epClickable(enabled = next != null) { if (next != null) onChange(next) },
        contentAlignment = Alignment.Center,
    ) {
        Text(if (delta < 0) "−" else "+", color = if (next != null) palette.text else palette.text3, fontSize = 18.sp)
    }
}

@Composable
internal fun BookAccountChoice(
    accounts: List<BookAccount>,
    value: Long?,
    empty: String,
    onChange: (Long?) -> Unit,
) {
    val palette = LocalPalette.current
    var expanded by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    val label = accounts.firstOrNull { it.id == value }?.name ?: if (value == null) empty else "账户已不可用"
    Box {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(shape).background(palette.card)
                .border(1.dp, palette.border, shape)
                .semantics { role = Role.Button }
                .epClickable { expanded = true }.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, color = if (value == null) palette.text3 else palette.text,
                fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            WebGlyphIcon(WebGlyph.ChevronDown, palette.text3, size = 16.dp)
        }
        DropdownMenu(
            expanded = expanded, onDismissRequest = { expanded = false },
            modifier = Modifier.widthIn(min = 170.dp, max = 310.dp).heightIn(max = 320.dp),
            containerColor = palette.card,
        ) {
            BookMenuRow(empty, value == null) { expanded = false; onChange(null) }
            accounts.forEach { account ->
                BookMenuRow(account.name, value == account.id) { expanded = false; onChange(account.id) }
            }
        }
    }
}

@Composable
internal fun BookCategoryChoice(value: String, onChange: (String) -> Unit) {
    val palette = LocalPalette.current
    var expanded by remember { mutableStateOf(false) }
    EpInput(
        value = value,
        onValueChange = onChange,
        maxLength = 30,
        placeholder = "选择或输入",
        minHeight = 44.dp,
        clearable = true,
        selectStyle = true,
        trailing = {
            Box {
                Box(
                    Modifier.size(44.dp).semantics {
                        role = Role.Button
                        contentDescription = "选择分类"
                    }.epClickable { expanded = true },
                    contentAlignment = Alignment.Center,
                ) { WebGlyphIcon(WebGlyph.ChevronDown, palette.text3, size = 16.dp) }
                DropdownMenu(
                    expanded = expanded, onDismissRequest = { expanded = false },
                    modifier = Modifier.widthIn(min = 170.dp).heightIn(max = 320.dp),
                    containerColor = palette.card,
                ) {
                    BOOK_CATEGORIES.forEach { name ->
                        BookMenuRow(name, value == name) { expanded = false; onChange(name) }
                    }
                }
            }
        },
    )
}

@Composable
private fun BookMenuRow(label: String, active: Boolean, onClick: () -> Unit) {
    val palette = LocalPalette.current
    DropdownMenuItem(
        text = { Text(label, color = if (active) palette.leafInk else palette.text, fontSize = 14.sp) },
        onClick = onClick,
        modifier = Modifier.semantics { selected = active }.background(if (active) palette.leafWash else palette.card),
    )
}
