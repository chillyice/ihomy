package top.ihomy.app.nativeclient.core.design

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 对齐 main.css 的单选组。工具栏以叶色标识当前视图，表单选项沿用品牌底色。 */
@Composable
internal fun EpSegmented(
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    toolbar: Boolean = false,
    equalWidth: Boolean = false,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(6.dp)
    // 手机设置的三档等宽，标签允许折行。其余控件只由本层横滚。
    Row(if (equalWidth) modifier.fillMaxWidth() else modifier.horizontalScroll(rememberScrollState())) {
        Row(
            Modifier.then(if (equalWidth) Modifier.fillMaxWidth() else Modifier).clip(shape).background(palette.card).border(1.dp, palette.border, shape).selectableGroup(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            options.forEachIndexed { index, (id, label) ->
                val active = id == selected
                val fill = when {
                    !enabled || !active -> Color.Transparent
                    toolbar -> palette.leafWash
                    else -> palette.brand
                }
                val textColor = when {
                    !enabled -> palette.text3
                    !active -> palette.text
                    toolbar -> palette.leafInk
                    else -> palette.brandText
                }
                Box(
                    modifier = Modifier
                        .then(if (equalWidth) Modifier.weight(1f) else Modifier)
                        .background(fill)
                        .then(
                            when {
                                active && enabled && toolbar -> Modifier.border(1.dp, palette.leaf)
                                index > 0 && !active -> Modifier.border(0.5.dp, palette.border)
                                else -> Modifier
                            },
                        )
                        .selectable(
                            selected = active,
                            enabled = enabled,
                            role = if (toolbar) Role.Tab else Role.RadioButton,
                            onClick = { if (!active) onSelect(id) },
                        )
                        .heightIn(min = if (toolbar || LocalWebToolbar.current) 44.dp else 26.dp)
                    .then(if (toolbar && !equalWidth) Modifier.widthIn(min = 44.dp) else Modifier)
                        .padding(horizontal = if (equalWidth) 6.dp else 9.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(label, color = textColor, fontSize = 12.sp, lineHeight = 16.sp,
                        fontWeight = if (active) FontWeight.Medium else FontWeight.Normal, maxLines = if (equalWidth) Int.MAX_VALUE else 1)
                }
            }
        }
    }
}
