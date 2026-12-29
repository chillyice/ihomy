package top.ihomy.app.nativeclient.features.main

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import kotlinx.coroutines.flow.collect
import top.ihomy.app.nativeclient.features.settings.isModuleEnabled

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.ihomy.app.nativeclient.core.design.EpGlyphIcon
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.paperSurface
import top.ihomy.app.nativeclient.core.models.HomeModule

/**
 * 手机端「更多」外壳页:逐条对齐 web components/MobileMoreGrid.vue。
 * - `.mobile-more` padding 16 16 80
 * - 每个分组 `.more-section paper-surface` 暖居纸卡(14 10 16),标题 14sp/600 text2 + 12dp 下距
 * - 四列网格,行距 16 / 列距 8;图标 52dp 圆角 14、品牌色 8%(深色 12%)、24dp 图标;标签 12sp 单行
 */
@Composable
internal fun MobileMoreScreen(
    modules: List<HomeModule>,
    hasOps: Boolean,
    onPickPath: (String, String) -> Unit,
    inPanel: Boolean = false,
    onDismiss: (() -> Unit)? = null,
) {
    val palette = LocalPalette.current
    val gates = LocalNavGates.current
    val entries = remember(modules, hasOps, gates) {
        NavCatalog.entries(modules, hasOps).filter { isModuleEnabled(gates, it.code) }
    }
    val scroll = rememberScrollState()
    val scrollRequests = top.ihomy.app.nativeclient.features.main.LocalRootScrollRequest.current
    LaunchedEffect(scrollRequests) {
        scrollRequests.collect { scroll.scrollTo(0) }
    }
    val columns = if (LocalConfiguration.current.fontScale >= 1.4f) 2 else 4
    var keyword by rememberSaveable { mutableStateOf("") }
    val groups = remember(entries, keyword) {
        val query = keyword.trim()
        NavCatalog.groups(entries.filter { query.isEmpty() || it.title.contains(query, true) || it.code.contains(query, true) })
    }
    LaunchedEffect(keyword) { if (keyword.isNotBlank()) scroll.scrollTo(0) }
    val iconBg = palette.brand.copy(alpha = if (palette.isDark) 0.12f else 0.08f)
    val iconTint = if (palette.isDark) palette.brand else palette.primary
    val labelColor = if (palette.isDark) Color(0xFFE8DCC8) else palette.text
    val titleColor = palette.text2

    Column(
        modifier = Modifier
            .fillMaxSize()
            .then(if (inPanel) Modifier else Modifier.statusBarsPadding())
            .verticalScroll(scroll)
            .padding(start = 12.dp, top = 12.dp, end = 12.dp, bottom = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = keyword,
                onValueChange = { keyword = it },
                label = { Text("搜索功能") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f),
            )
            if (onDismiss != null) TextButton(onClick = onDismiss) { Text("关闭") }
        }
        Spacer(Modifier.height(16.dp))
        if (keyword.isNotBlank() && groups.isEmpty()) Text("没有匹配的功能", color = palette.text2)
        groups.forEach { (category, items) ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 24.dp)
                    .paperSurface(palette, 14)
                    .padding(start = 10.dp, top = 14.dp, end = 10.dp, bottom = 16.dp),
            ) {
                Text(
                    text = NavCatalog.GROUP_LABELS[category] ?: "功能",
                    color = titleColor,
                    fontSize = 14.sp,
                    fontWeight = FontWeight(600),
                    modifier = Modifier.padding(start = 4.dp, bottom = 12.dp),
                )
                items.chunked(columns).forEachIndexed { rowIndex, rowItems ->
                    if (rowIndex > 0) Spacer(Modifier.height(16.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        rowItems.forEach { entry ->
                            val interaction = remember(entry.code) { MutableInteractionSource() }
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable(
                                        interactionSource = interaction,
                                        indication = null,
                                    ) { onPickPath(entry.path, entry.title) },
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(52.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(iconBg),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (entry.code == "settings") {
                                        EpGlyphIcon(
                                            glyph = top.ihomy.app.nativeclient.core.design.EpGlyph.Setting,
                                            tint = iconTint,
                                            size = 24.dp,
                                        )
                                    } else {
                                        EpGlyphIcon(
                                            glyph = mobileTabGlyph(entry.code),
                                            tint = iconTint,
                                            size = 24.dp,
                                        )
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = entry.title,
                                    color = labelColor,
                                    fontSize = 12.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                        repeat(columns - rowItems.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}
