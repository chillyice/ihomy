package top.ihomy.app.nativeclient.features.recycle

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.EmptyState
import top.ihomy.app.nativeclient.core.design.EpAdaptiveGrid
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpCard
import top.ihomy.app.nativeclient.core.design.EpConfirmDialog
import top.ihomy.app.nativeclient.core.design.EpScaffold
import top.ihomy.app.nativeclient.core.design.EpTabletToolbarActions
import top.ihomy.app.nativeclient.core.design.EpTabs
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.ToolbarRight
import top.ihomy.app.nativeclient.core.design.ToolbarLeft
import top.ihomy.app.nativeclient.core.design.WebGlyph
import top.ihomy.app.nativeclient.core.design.WebGlyphIcon
import top.ihomy.app.nativeclient.core.design.WebToolbar
import top.ihomy.app.nativeclient.core.models.RecycleItem
import top.ihomy.app.nativeclient.core.net.ApiError

private val TABS = listOf(
    "photo" to "照片",
    "album" to "相册",
    "video" to "视频",
    "book" to "图书",
)

private fun formatDeletedAt(value: String?): String {
    if (value.isNullOrBlank()) return ""
    return value.replace('T', ' ').take(16)
}

/** 回收站原生页:1:1 移植 Recycle.vue。 */
@Composable
fun RecycleScreen(
    onBack: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isTablet = device.isTablet

    var tab by remember { mutableStateOf("photo") }
    var list by remember { mutableStateOf<List<RecycleItem>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var purgeTarget by remember { mutableStateOf<RecycleItem?>(null) }
    var purgeBusy by remember { mutableStateOf(false) }
    var emptyConfirm by remember { mutableStateOf(false) }
    var emptyBusy by remember { mutableStateOf(false) }
    var restoringId by remember { mutableStateOf<Long?>(null) }

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    LaunchedEffect(tab, refreshKey) {
        loading = true
        try {
            list = env.api.get<List<RecycleItem>>("/recycle/list", mapOf("type" to tab))
        } catch (e: Exception) {
            toast((e as? ApiError)?.userMessage ?: "加载失败")
        } finally {
            loading = false
        }
    }

    fun restore(item: RecycleItem) {
        if (restoringId != null) return
        restoringId = item.id
        scope.launch {
            try {
                env.api.post<Unit>("/recycle/${item.id}/restore", mapOf("type" to tab))
                toast("已恢复")
                refreshKey++
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "恢复失败")
            } finally {
                restoringId = null
            }
        }
    }

    fun doPurge() {
        val target = purgeTarget ?: return
        if (purgeBusy) return
        purgeBusy = true
        scope.launch {
            try {
                env.api.delete<Unit>("/recycle/${target.id}", mapOf("type" to tab))
                toast("已彻底删除")
                purgeTarget = null
                refreshKey++
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "删除失败")
            } finally {
                purgeBusy = false
            }
        }
    }

    fun doEmpty() {
        if (emptyBusy) return
        emptyBusy = true
        scope.launch {
            try {
                env.api.delete<Unit>("/recycle/empty", mapOf("type" to tab))
                toast("已清空")
                emptyConfirm = false
                refreshKey++
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "清空失败")
            } finally {
                emptyBusy = false
            }
        }
    }

    EpScaffold(
        title = "回收站",
        onBack = onBack,
        onOpenWeb = onOpenWeb,
        webPath = "/recycle",
        onRefresh = { refreshKey++ },
    ) {
        WebToolbar {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    EpTabletToolbarActions(
                        title = "回收站",
                        webPath = "/recycle",
                        onOpenWeb = onOpenWeb,
                        onRefresh = { refreshKey++ },
                    )
                    Text(
                        text = "回收站内容保留 7 天，超期将自动彻底删除",
                        color = palette.text2,
                        fontSize = 12.sp,
                    )
                }
                Spacer(Modifier.weight(1f))
                if (list.isNotEmpty()) {
                    EpButton(
                        text = "清空此分类",
                        onClick = { emptyConfirm = true },
                        kind = EpButtonKind.Danger,
                        plain = true,
                    )
                }
            }
        }

        EpTabs(
            tabs = TABS,
            selected = tab,
            onSelect = { tab = it },
        )

        when {
            loading && list.isEmpty() -> LoadingState()
            list.isNotEmpty() -> {
                EpAdaptiveGrid(
                    items = list,
                    minCellWidth = if (isTablet) 200.dp else 150.dp,
                    spacing = 16.dp,
                ) { item ->
                    RecycleCard(
                        item = item,
                        restoring = restoringId == item.id,
                        onRestore = { restore(item) },
                        onPurge = { purgeTarget = item },
                    )
                }
            }
            else -> EmptyState("回收站是空的")
        }
        Spacer(Modifier.height(4.dp))
    }

    val toPurge = purgeTarget
    if (toPurge != null) {
        EpConfirmDialog(
            title = "提示",
            message = "彻底删除「${toPurge.title}」？此操作不可恢复。",
            onDismiss = { if (!purgeBusy) purgeTarget = null },
            onConfirm = { doPurge() },
            busy = purgeBusy,
        )
    }
    if (emptyConfirm) {
        val label = TABS.firstOrNull { it.first == tab }?.second.orEmpty()
        EpConfirmDialog(
            title = "提示",
            message = "确定清空「$label」？此操作不可恢复。",
            onDismiss = { if (!emptyBusy) emptyConfirm = false },
            onConfirm = { doEmpty() },
            busy = emptyBusy,
        )
    }
}

@Composable
private fun RecycleCard(
    item: RecycleItem,
    restoring: Boolean,
    onRestore: () -> Unit,
    onPurge: () -> Unit,
) {
    val palette = LocalPalette.current
    EpCard(
        padding = PaddingValues(0.dp),
        radius = null,
        modifier = Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(if (palette.isWarm) 16.dp else 10.dp)),
    ) {
        val thumbBg = if (palette.isDark) palette.card2 else palette.text.copy(alpha = 0.06f)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(4f / 3f)
                .background(thumbBg),
            contentAlignment = Alignment.Center,
        ) {
            if (!item.url.isNullOrBlank()) {
                AsyncImage(
                    model = AppConfig.fileUrl(item.url),
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                WebGlyphIcon(
                    glyph = WebGlyph.Picture,
                    tint = palette.text2,
                    size = 26.dp,
                )
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(if (palette.isWarm) palette.card else palette.card)
                .padding(start = 14.dp, end = 14.dp, top = 10.dp),
        ) {
            Text(
                text = item.title,
                color = palette.text,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "删除时间：${formatDeletedAt(item.deletedAt)}",
                color = palette.text2,
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            EpButton(
                text = "恢复",
                onClick = onRestore,
                small = true,
                enabled = !restoring,
                loading = restoring,
            )
            EpButton(
                text = "彻底删除",
                onClick = onPurge,
                kind = EpButtonKind.DangerText,
                small = true,
            )
        }
    }
}
