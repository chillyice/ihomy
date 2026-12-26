package top.ihomy.app.nativeclient.features.book

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.ihomy.app.nativeclient.core.design.EpCard
import top.ihomy.app.nativeclient.core.design.EpGlyph
import top.ihomy.app.nativeclient.core.design.EpGlyphIcon
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.net.ApiError

internal fun showToast(context: Context, message: String) {
    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
}

internal fun apiMessage(error: Throwable): String = when (error) {
    is ApiError -> error.userMessage
    else -> error.message?.takeIf { it.isNotBlank() } ?: "操作失败"
}

/** 记账本统一「高密度卡」KPI:16×18 内边距,标签 12sp,数值 22sp(手机 18sp)加粗 */
@Composable
internal fun BookKpiCard(
    label: String,
    value: String,
    valueColor: Color = LocalPalette.current.text,
    subline: String? = null,
    subColor: Color? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    val isTablet = LocalDeviceLayout.current.isTablet
    EpCard(
        modifier = modifier,
        padding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
        radius = 12.dp,
    ) {
        Text(text = label, color = palette.text2, fontSize = 12.sp)
        Spacer(Modifier.height(6.dp))
        Text(
            text = value,
            color = valueColor,
            fontSize = if (isTablet) 22.sp else 18.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
        if (!subline.isNullOrBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = subline,
                color = subColor ?: palette.text3,
                fontSize = 11.sp,
                lineHeight = 16.sp,
            )
        }
    }
}

/** 弹窗列表行内图标按钮,对齐 Web 表格操作列的图标按钮与无障碍描述 */
@Composable
internal fun BookRowIconButton(
    glyph: EpGlyph,
    contentDescription: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    tint: Color? = null,
) {
    val palette = LocalPalette.current
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(RoundedCornerShape(7.dp))
            .epClickable(enabled = enabled, onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        EpGlyphIcon(
            glyph = glyph,
            tint = if (enabled) (tint ?: palette.text2) else palette.text3.copy(alpha = 0.5f),
            size = 15.dp,
        )
    }
}

/** 空态/提示小字,对应 Web .book-empty */
@Composable
internal fun BookEmptyText(text: String) {
    val palette = LocalPalette.current
    Text(
        text = text,
        color = palette.text3,
        fontSize = 13.sp,
        modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp),
    )
}

/** 总账范围 / 理财状态筛选 chip:对齐 Web .lg-chip / .fn-chip 的圆角与选中色 */
@Composable
internal fun BookScopeChip(text: String, active: Boolean, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(if (active) palette.leafWash else palette.card2)
            .border(1.dp, if (active) palette.brand else palette.border, shape)
            .epClickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(
            text = text,
            color = if (active) palette.brand else palette.text2,
            fontSize = 13.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
        )
    }
}
