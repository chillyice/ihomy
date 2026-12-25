package top.ihomy.app.nativeclient.features.book

import android.app.DatePickerDialog
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.epClickable
import java.time.YearMonth
import java.util.Calendar
import java.util.Locale

/**
 * 原生日历选择器(与 App 其他模块一致,使用系统 DatePickerDialog)。
 * 记账本所有日期字段都走真实选择器,不再让用户手输 YYYY-MM-DD。
 */
internal fun openBookDatePicker(
    context: Context,
    initialIso: String?,
    minIso: String? = null,
    maxIso: String? = null,
    onPick: (String) -> Unit,
) {
    val initial = parseDate(initialIso?.take(10))
    val cal = Calendar.getInstance()
    if (initial != null) {
        cal.set(initial.year, initial.monthValue - 1, initial.dayOfMonth)
    }
    val dialog = DatePickerDialog(
        context,
        { _, year, month, day ->
            onPick(String.format(Locale.US, "%04d-%02d-%02d", year, month + 1, day))
        },
        cal.get(Calendar.YEAR),
        cal.get(Calendar.MONTH),
        cal.get(Calendar.DAY_OF_MONTH),
    )
    parseDate(minIso?.take(10))?.let { d ->
        val c = Calendar.getInstance().apply { set(d.year, d.monthValue - 1, d.dayOfMonth, 0, 0, 0) }
        dialog.datePicker.minDate = c.timeInMillis
    }
    parseDate(maxIso?.take(10))?.let { d ->
        val c = Calendar.getInstance().apply { set(d.year, d.monthValue - 1, d.dayOfMonth, 23, 59, 59) }
        dialog.datePicker.maxDate = c.timeInMillis
    }
    dialog.show()
}

/** 可点击的原生日期字段:显示当前值 + 右侧「选择」,可选时带清除按钮 */
@Composable
internal fun BookDateField(
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "请选择日期",
    optional: Boolean = false,
    minIso: String? = null,
    maxIso: String? = null,
) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    val shape = RoundedCornerShape(10.dp)
    val inputBg = if (palette.isDark) androidx.compose.ui.graphics.Color.White.copy(alpha = 0.04f) else androidx.compose.ui.graphics.Color(0xFFFDFBF8)
    val borderColor = if (palette.isDark) {
        androidx.compose.ui.graphics.Color(0xFFE8DCC8).copy(alpha = 0.12f)
    } else {
        androidx.compose.ui.graphics.Color(0xFFE4DDD0)
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(38.dp)
            .clip(shape)
            .background(inputBg, shape)
            .border(1.dp, borderColor, shape)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = value.takeIf { it.isNotBlank() } ?: placeholder,
            color = if (value.isNotBlank()) palette.text else palette.text3,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (optional && value.isNotBlank()) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .epClickable { onChange("") }
                    .padding(horizontal = 6.dp, vertical = 4.dp),
            ) {
                Text(text = "清除", color = palette.text3, fontSize = 12.sp)
            }
            Spacer(Modifier.width(4.dp))
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .epClickable {
                    openBookDatePicker(context, value.ifBlank { todayStr() }, minIso, maxIso, onChange)
                }
                .padding(horizontal = 6.dp, vertical = 4.dp),
        ) {
            Text(text = "选择", color = palette.primary, fontSize = 13.sp)
        }
    }
}

/**
 * 原生月份选择器:对应 Web 记账本的 el-date-picker type="month"。
 * 年份可前后翻,点月份即选中并关闭。
 */
@Composable
internal fun BookMonthPickerDialog(
    initialMonth: String,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
) {
    val palette = LocalPalette.current
    val initial = remember(initialMonth) {
        runCatching { YearMonth.parse(initialMonth) }.getOrNull() ?: YearMonth.now()
    }
    var year by remember(initialMonth) { mutableIntStateOf(initial.year) }
    val shape = RoundedCornerShape(10.dp)
    EpDialog(
        title = "选择月份",
        onDismiss = onDismiss,
        width = 360.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
        ) {
            EpButton("‹", onClick = { year -= 1 }, small = true, kind = EpButtonKind.Text)
            Text(
                text = "$year 年",
                color = palette.text,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
            )
            EpButton("›", onClick = { year += 1 }, small = true, kind = EpButtonKind.Text)
        }
        Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
            for (rowMonths in (1..12).toList().chunked(4)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                ) {
                    rowMonths.forEach { m ->
                        val value = String.format(Locale.US, "%04d-%02d", year, m)
                        val active = initial.year == year && initial.monthValue == m
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(shape)
                                .background(if (active) palette.brand else palette.card2)
                                .border(1.dp, if (active) palette.brand else palette.border, shape)
                                .epClickable {
                                    onPick(value)
                                    onDismiss()
                                }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "$m 月",
                                color = if (active) palette.brandText else palette.text,
                                fontSize = 13.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

/** 日期字段 + EpField 标签组合 */
@Composable
internal fun BookDateFormField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "请选择日期",
    optional: Boolean = false,
    minIso: String? = null,
    maxIso: String? = null,
    labelExtra: (@Composable () -> Unit)? = null,
) {
    Box(modifier = modifier) {
        top.ihomy.app.nativeclient.core.design.EpField(label) {
            BookDateField(
                value = value,
                onChange = onChange,
                placeholder = placeholder,
                optional = optional,
                minIso = minIso,
                maxIso = maxIso,
            )
            if (labelExtra != null) labelExtra()
        }
    }
}
