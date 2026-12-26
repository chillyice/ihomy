package top.ihomy.app.nativeclient.core.design

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.ihomy.app.nativeclient.core.models.ShareFamily

/** 可见范围四档(顺序固定:公开 > 亲友圈 > 家庭 > 私密),对齐 utils/visibility.js。 */
val VISIBILITY_OPTIONS = listOf(
    "PUBLIC" to "公开",
    "CIRCLE" to "亲友圈",
    "FAMILY" to "家庭",
    "PRIVATE" to "私密",
)

fun needsAudience(visibility: String?): Boolean = visibility == "CIRCLE"

/** 分享家庭选择器:1:1 移植 common/AudiencePicker.vue。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AudiencePicker(
    selected: List<Long>,
    families: List<ShareFamily>,
    onToggle: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = "分享给哪些家庭",
            color = palette.text2,
            fontSize = 13.sp,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        val onlyFamily = selected.isEmpty()
        val pillShape = RoundedCornerShape(10.dp)
        Row(
            modifier = Modifier
                .clip(pillShape)
                .background(palette.card2, pillShape)
                .border(
                    1.dp,
                    if (onlyFamily) palette.brand.copy(alpha = 0.35f) else palette.border,
                    pillShape,
                )
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(text = "🔒", fontSize = 12.sp)
            Text(
                text = "只给自家人",
                color = if (onlyFamily) palette.text else palette.text2,
                fontSize = 13.sp,
            )
            Text(
                text = "不勾选家庭时，只有本家庭成员能看到。",
                color = palette.text2,
                fontSize = 12.sp,
            )
        }
        if (families.isNotEmpty()) {
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                families.forEach { f ->
                    val checked = f.familyId in selected
                    val itemShape = RoundedCornerShape(10.dp)
                    Row(
                        modifier = Modifier
                            .clip(itemShape)
                            .background(
                                if (checked) palette.brand.copy(alpha = 0.10f) else palette.card,
                                itemShape,
                            )
                            .border(
                                1.dp,
                                if (checked) palette.brand else palette.border,
                                itemShape,
                            )
                            .epClickable { onToggle(f.familyId) }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .width(14.dp)
                                .height(14.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(if (checked) palette.brand else palette.card)
                                .border(
                                    1.dp,
                                    if (checked) palette.brand else palette.text2.copy(alpha = 0.4f),
                                    RoundedCornerShape(3.dp),
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (checked) {
                                Text(text = "✓", color = palette.brandText, fontSize = 10.sp, lineHeight = 10.sp)
                            }
                        }
                        Text(
                            text = f.displayName,
                            color = palette.text,
                            fontSize = 13.5.sp,
                        )
                        val label = f.circleLabel
                        if (label.isNotEmpty()) {
                            Text(
                                text = label,
                                color = palette.text2,
                                fontSize = 12.sp,
                            )
                        }
                    }
                }
            }
        }
        Text(
            text = if (families.isNotEmpty()) {
                "勾选的家庭也能看到这条内容；加入亲友圈本身不会共享任何内容。"
            } else {
                "还没有可分享的亲友圈家庭，可到「设置 → 家庭设置」里创建或加入亲友圈。"
            },
            color = palette.text2,
            fontSize = 12.sp,
            lineHeight = 18.sp,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

/** 紧凑按钮组可见范围选择器:对齐 VisibilityPicker(button 模式)。 */
@Composable
fun VisibilityPickerButton(
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    options: List<Pair<String, String>> = VISIBILITY_OPTIONS,
    enabled: Boolean = true,
    compact: Boolean = false,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = modifier
            .clip(shape)
            .border(1.dp, palette.border, shape),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEachIndexed { index, (key, label) ->
            val active = key == value
            Box(
                modifier = Modifier
                    .background(if (active) palette.brand else Color.Transparent)
                    .then(if (enabled) Modifier.epClickable { onChange(key) } else Modifier)
                    .padding(horizontal = if (compact) 6.dp else 12.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    color = if (active) palette.brandText else palette.text2,
                    fontSize = 12.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                )
            }
            if (index < options.lastIndex) {
                Box(modifier = Modifier.width(1.dp).height(18.dp).background(palette.border))
            }
        }
    }
}
