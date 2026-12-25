package top.ihomy.app.nativeclient.features.schedule

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.LocalPalette
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

private fun selectBorder(palette: top.ihomy.app.nativeclient.core.theme.Palette): Color =
    if (palette.isDark) Color(0xFFE8DCC8).copy(alpha = 0.12f) else Color(0xFFE4DDD0)

private fun selectBg(palette: top.ihomy.app.nativeclient.core.theme.Palette): Color =
    if (palette.isDark) Color.White.copy(alpha = 0.04f) else Color(0xFFFDFBF8)

private fun placeholderColor(palette: top.ihomy.app.nativeclient.core.theme.Palette): Color =
    if (palette.isDark) Color(0xFFE8DCC8).copy(alpha = 0.35f) else Color(0xFFC4B8A8).copy(alpha = 0.70f)

/** 对齐 Element Plus el-select 外观的下拉选择器。 */
@Composable
internal fun <T> ScheduleSelectField(
    value: T,
    options: List<Pair<T, String>>,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    placeholder: String = "",
) {
    val palette = LocalPalette.current
    var expanded by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    val selectedLabel = options.firstOrNull { it.first == value }?.second
    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 38.dp)
                .clip(shape)
                .background(selectBg(palette), shape)
                .border(1.dp, selectBorder(palette), shape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    enabled = enabled,
                ) { expanded = true }
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = selectedLabel ?: placeholder,
                color = if (selectedLabel != null) palette.text else placeholderColor(palette),
                fontSize = 14.sp,
                lineHeight = 22.sp,
                modifier = Modifier.weight(1f),
                maxLines = 1,
            )
            Text(
                text = "▾",
                color = palette.text3,
                fontSize = 12.sp,
                modifier = Modifier.padding(start = 6.dp),
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.heightIn(max = 300.dp),
            containerColor = if (palette.isDark) palette.card else Color(0xFFFCF8F0),
        ) {
            options.forEach { (optionValue, label) ->
                val active = optionValue == value
                DropdownMenuItem(
                    text = {
                        Text(
                            text = label,
                            color = if (active) palette.brand else palette.text,
                            fontSize = 14.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    },
                    onClick = {
                        expanded = false
                        onSelect(optionValue)
                    },
                )
            }
        }
    }
}

/** 表单/详情通用复选框(对齐 el-checkbox)。 */
@Composable
internal fun ScheduleCheckbox(
    label: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    compact: Boolean = false,
) {
    val palette = LocalPalette.current
    val boxSize = if (compact) 15.dp else 16.dp
    Row(
        modifier = modifier
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled,
            ) { onCheckedChange(!checked) }
            .padding(vertical = if (compact) 2.dp else 5.dp, horizontal = if (label == null) 2.dp else 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        val shape = RoundedCornerShape(4.dp)
        Box(
            modifier = Modifier
                .width(boxSize)
                .height(boxSize)
                .clip(shape)
                .background(
                    if (checked) palette.brand.copy(alpha = if (enabled) 1f else 0.45f) else Color.Transparent,
                    shape,
                )
                .border(
                    1.dp,
                    if (checked) palette.brand.copy(alpha = if (enabled) 1f else 0.45f)
                    else (if (palette.isDark) Color(0xFFE8DCC8).copy(alpha = 0.35f) else Color(0xFFDCDFE6)),
                    shape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                Text(
                    text = "✓",
                    color = palette.brandText,
                    fontSize = if (compact) 10.sp else 11.sp,
                    lineHeight = if (compact) 10.sp else 11.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        if (label != null) {
            Text(
                text = label,
                color = if (enabled) palette.text else palette.text3,
                fontSize = if (compact) 12.sp else 14.sp,
                maxLines = 1,
            )
        }
    }
}

/** 日期/时间等弹窗选择器的只读触发框,外观与下拉框一致。 */
@Composable
internal fun ScheduleFormFieldButton(
    value: String,
    placeholder: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 38.dp)
            .clip(shape)
            .background(selectBg(palette), shape)
            .border(1.dp, selectBorder(palette), shape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = value.ifBlank { placeholder },
            color = if (value.isNotBlank()) palette.text else placeholderColor(palette),
            fontSize = 14.sp,
            lineHeight = 22.sp,
            modifier = Modifier.weight(1f),
            maxLines = 1,
        )
        Text(text = "▾", color = palette.text3, fontSize = 12.sp, modifier = Modifier.padding(start = 6.dp))
    }
}

/** 对齐 el-date-picker(type=date),支持可选清空与最大日期限制。 */
@Composable
internal fun ScheduleDatePickerDialog(
    title: String,
    value: String,
    onDismiss: () -> Unit,
    onConfirm: (String?) -> Unit,
    allowClear: Boolean = true,
    maxDate: String? = null,
) {
    val palette = LocalPalette.current
    val initial = runCatching {
        if (value.length >= 10) LocalDate.parse(value.take(10)) else LocalDate.now()
    }.getOrDefault(LocalDate.now())
    var cursor by remember { mutableStateOf(YearMonth.from(initial)) }
    var selected by remember { mutableStateOf(if (isDateString(value.take(10))) value.take(10) else "") }
    val today = LocalDate.now()
    val gridStart = cursor.atDay(1).let { first ->
        val offset = first.dayOfWeek.value - 1
        first.minusDays(offset.toLong())
    }
    val cells = (0 until 42).map { gridStart.plusDays(it.toLong()) }
    val weekLabels = listOf("一", "二", "三", "四", "五", "六", "日")
    EpDialog(
        title = title,
        onDismiss = onDismiss,
        width = 350.dp,
        footer = {
            if (allowClear) {
                EpButton(
                    text = "清空",
                    onClick = { onConfirm(null) },
                    kind = EpButtonKind.Text,
                    dialog = true,
                )
            }
            Spacer(Modifier.weight(1f))
            EpButton(text = "取消", onClick = onDismiss, kind = EpButtonKind.Default, dialog = true)
            EpButton(
                text = "确定",
                onClick = { onConfirm(selected.takeIf { it.isNotBlank() }) },
                kind = EpButtonKind.Primary,
                enabled = selected.isNotBlank(),
                dialog = true,
            )
        },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            NavArrow("«", enabled = true) { cursor = cursor.minusYears(1) }
            NavArrow("‹", enabled = true) { cursor = cursor.minusMonths(1) }
            Text(
                text = "${cursor.year} 年 ${cursor.monthValue} 月",
                color = palette.text,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.Center,
            )
            NavArrow("›", enabled = true) { cursor = cursor.plusMonths(1) }
            NavArrow("»", enabled = true) { cursor = cursor.plusYears(1) }
        }
        Row(modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
            weekLabels.forEach { label ->
                Text(
                    text = label,
                    color = palette.text3,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        for (row in 0 until 6) {
            Row(modifier = Modifier.fillMaxWidth()) {
                for (col in 0 until 7) {
                    val date = cells[row * 7 + col]
                    val dateStr = date.toString()
                    val inMonth = date.year == cursor.year && date.monthValue == cursor.monthValue
                    val disabled = maxDate != null && dateStr > maxDate
                    val isSelected = dateStr == selected
                    val isToday = date == today
                    val shape = RoundedCornerShape(8.dp)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                            .padding(2.dp)
                            .clip(shape)
                            .background(
                                if (isSelected) palette.brand else if (isToday) palette.leafWash else Color.Transparent,
                                shape,
                            )
                            .then(
                                if (!disabled) Modifier.clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                ) {
                                    selected = dateStr
                                    if (!inMonth) cursor = YearMonth.from(date)
                                } else Modifier,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = date.dayOfMonth.toString(),
                            color = when {
                                disabled -> palette.text3.copy(alpha = 0.45f)
                                isSelected -> palette.brandText
                                !inMonth -> palette.text3.copy(alpha = 0.55f)
                                isToday -> palette.leafInk
                                else -> palette.text
                            },
                            fontSize = 13.sp,
                            fontWeight = if (isSelected || isToday) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NavArrow(text: String, enabled: Boolean, onClick: () -> Unit) {
    val palette = LocalPalette.current
    Box(
        modifier = Modifier
            .width(32.dp)
            .height(32.dp)
            .clip(RoundedCornerShape(8.dp))
            .then(
                if (enabled) Modifier.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClick,
                ) else Modifier,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text, color = if (enabled) palette.text2 else palette.text3, fontSize = 16.sp)
    }
}

@Composable
private fun TimeColumn(
    values: List<Int>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    val state = rememberLazyListState()
    LaunchedEffect(Unit) {
        val idx = values.indexOf(selected)
        if (idx > 1) state.scrollToItem(idx - 1)
    }
    LazyColumn(
        state = state,
        modifier = modifier.height(220.dp),
    ) {
        items(values, key = { it }) { v ->
            val active = v == selected
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(34.dp)
                    .background(if (active) palette.leafWash else Color.Transparent)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { onSelect(v) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = pad2(v),
                    color = if (active) palette.leafInk else palette.text,
                    fontSize = 14.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
        }
    }
}

/** 对齐 el-time-picker(value-format=HH:mm,24 小时制)。 */
@Composable
internal fun ScheduleTimePickerDialog(
    value: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
    title: String = "选择时间",
) {
    val parts = value.split(":")
    val initialHour = parts.getOrNull(0)?.toIntOrNull()?.coerceIn(0, 23) ?: 8
    val initialMinute = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 59) ?: 0
    var hour by remember { mutableStateOf(initialHour) }
    var minute by remember { mutableStateOf(initialMinute) }
    EpDialog(
        title = title,
        onDismiss = onDismiss,
        width = 330.dp,
        footer = {
            EpButton(text = "取消", onClick = onDismiss, kind = EpButtonKind.Default, dialog = true)
            EpButton(
                text = "确定",
                onClick = { onConfirm("${pad2(hour)}:${pad2(minute)}") },
                kind = EpButtonKind.Primary,
                dialog = true,
            )
        },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(modifier = Modifier.weight(1f)) {
                TimeColumn((0..23).toList(), hour, { hour = it })
            }
            Text(text = ":", color = LocalPalette.current.text2, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Box(modifier = Modifier.weight(1f)) {
                TimeColumn((0..59).toList(), minute, { minute = it })
            }
        }
    }
}

/** 报表里修改记录时间:日期不可晚于今天,时间选到分钟。 */
@Composable
internal fun ScheduleDateTimePickerDialog(
    value: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val palette = LocalPalette.current
    val today = LocalDate.now()
    val datePart = value.take(10).takeIf { isDateString(it) } ?: today.toString()
    val timePart = if (value.length >= 16) value.substring(11, 16) else "00:00"
    val timeParts = timePart.split(":")
    var cursor by remember { mutableStateOf(YearMonth.from(LocalDate.parse(datePart))) }
    var selectedDate by remember { mutableStateOf(datePart) }
    var hour by remember { mutableIntStateOf(timeParts.getOrNull(0)?.toIntOrNull()?.coerceIn(0, 23) ?: 0) }
    var minute by remember { mutableIntStateOf(timeParts.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 59) ?: 0) }
    val gridStart = cursor.atDay(1).let { first -> first.minusDays((first.dayOfWeek.value - 1).toLong()) }
    val cells = (0 until 42).map { gridStart.plusDays(it.toLong()) }
    val weekLabels = listOf("一", "二", "三", "四", "五", "六", "日")
    val todayStr = today.toString()
    EpDialog(
        title = "选择时间",
        onDismiss = onDismiss,
        width = 430.dp,
        footer = {
            EpButton(text = "取消", onClick = onDismiss, kind = EpButtonKind.Default, dialog = true)
            EpButton(
                text = "确定",
                onClick = { onConfirm("$selectedDate ${pad2(hour)}:${pad2(minute)}:00") },
                kind = EpButtonKind.Primary,
                dialog = true,
            )
        },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(modifier = Modifier.weight(1.25f)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    NavArrow("«", true) { cursor = cursor.minusYears(1) }
                    NavArrow("‹", true) { cursor = cursor.minusMonths(1) }
                    Text(
                        text = "${cursor.year} 年 ${cursor.monthValue} 月",
                        color = palette.text,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                    )
                    NavArrow("›", true) { cursor = cursor.plusMonths(1) }
                    NavArrow("»", true) { cursor = cursor.plusYears(1) }
                }
                Row(modifier = Modifier.fillMaxWidth().padding(bottom = 2.dp)) {
                    weekLabels.forEach { label ->
                        Text(
                            text = label,
                            color = palette.text3,
                            fontSize = 11.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                for (row in 0 until 6) {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        for (col in 0 until 7) {
                            val date = cells[row * 7 + col]
                            val dateStr = date.toString()
                            val inMonth = date.year == cursor.year && date.monthValue == cursor.monthValue
                            val disabled = dateStr > todayStr
                            val isSelected = dateStr == selectedDate
                            val shape = RoundedCornerShape(7.dp)
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(34.dp)
                                    .padding(1.5.dp)
                                    .clip(shape)
                                    .background(if (isSelected) palette.brand else Color.Transparent, shape)
                                    .then(
                                        if (!disabled) Modifier.clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                        ) {
                                            selectedDate = dateStr
                                            if (!inMonth) cursor = YearMonth.from(date)
                                        } else Modifier,
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = date.dayOfMonth.toString(),
                                    color = when {
                                        disabled -> palette.text3.copy(alpha = 0.4f)
                                        isSelected -> palette.brandText
                                        !inMonth -> palette.text3.copy(alpha = 0.55f)
                                        else -> palette.text
                                    },
                                    fontSize = 12.sp,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                )
                            }
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.weight(0.75f),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    TimeColumn((0..23).toList(), hour, { hour = it })
                }
                Text(text = ":", color = palette.text2, fontSize = 16.sp)
                Box(modifier = Modifier.weight(1f)) {
                    TimeColumn((0..59).toList(), minute, { minute = it })
                }
            }
        }
    }
}
