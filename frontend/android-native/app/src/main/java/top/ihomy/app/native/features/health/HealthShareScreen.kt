package top.ihomy.app.nativeclient.features.health

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpConfirmDialog
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.IhomySwitch
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.SectionLabel
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.net.ApiError

internal fun copyTextToClipboard(context: Context, text: String): Boolean {
    if (text.isEmpty()) return false
    return try {
        val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
        manager.setPrimaryClip(ClipData.newPlainText("ihomy", text))
        true
    } catch (_: Exception) {
        false
    }
}

private fun shareLinkOf(share: HealthShareItem): String =
    AppConfig.webOrigin + "/health/shared/${share.token}"

private fun shareCardsText(ids: List<String>): String = ids.joinToString(" · ") { cardTitle(it) }

/** 健康报表分享弹窗(对应 Web HealthShareDialog.vue) */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HealthShareDialog(
    visible: Boolean,
    report: HealthReport?,
    onDismiss: () -> Unit,
    onToast: (String) -> Unit,
) {
    if (!visible) return
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()

    var shares by remember { mutableStateOf<List<HealthShareItem>>(emptyList()) }
    var picked by remember { mutableStateOf<List<String>>(emptyList()) }
    var includeSensitive by remember { mutableStateOf(false) }
    var consentOn by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    var latestLink by remember { mutableStateOf("") }
    var pendingDelete by remember { mutableStateOf<HealthShareItem?>(null) }
    var deleting by remember { mutableStateOf(false) }

    LaunchedEffect(visible) {
        if (!visible) return@LaunchedEffect
        picked = shareableCards(report?.cards?.map { it.id }.orEmpty(), allowSensitive = false)
        includeSensitive = false
        latestLink = ""
        shares = runCatching { env.api.get<List<HealthShareItem>>("/health/share") }.getOrDefault(emptyList())
        consentOn = runCatching {
            env.api.get<HealthConsent>("/health/consent").reproductive
        }.getOrDefault(false)
    }

    val pickable = remember(consentOn, includeSensitive) {
        HEALTH_REPORT_CARDS.filter { !it.sensitive || (consentOn && includeSensitive) }
    }
    val selected = shareableCards(picked, consentOn && includeSensitive)

    fun copyLink(link: String) {
        if (link.isEmpty()) return
        val ok = copyTextToClipboard(context, link)
        onToast(if (ok) "链接已复制" else "复制失败,请手动选中文本复制")
    }

    fun createShare() {
        if (selected.isEmpty() || creating) return
        val containsSensitive = selected.any { isSensitiveCard(it) }
        creating = true
        scope.launch {
            try {
                if (containsSensitive && !env.api.get<HealthConsent>("/health/consent").reproductive) {
                    consentOn = false
                    includeSensitive = false
                    picked = shareableCards(picked, allowSensitive = false)
                    onToast("敏感指标授权已变更，请重新选择")
                    return@launch
                }
                val anchor = report?.anchorDate?.take(10)?.takeIf { it.isNotBlank() }
                val created = env.api.post<HealthShareItem, HealthSharePayload>(
                    "/health/share",
                    HealthSharePayload(
                        cards = selected,
                        includeSensitive = containsSensitive,
                        date = anchor,
                    ),
                )
                val path = created.path?.takeIf { it.isNotBlank() }
                latestLink = if (path != null) AppConfig.webOrigin + path else ""
                onToast("已生成，7 天内有效")
                shares = runCatching { env.api.get<List<HealthShareItem>>("/health/share") }.getOrDefault(emptyList())
            } catch (e: Exception) {
                onToast((e as? ApiError)?.userMessage ?: "操作失败")
            } finally {
                creating = false
            }
        }
    }

    EpDialog(
        title = "分享健康报表",
        onDismiss = { if (!deleting && !creating) onDismiss() },
        width = 480.dp,
    ) {
        Text(
            text = "生成一条链接，对方只能看到这份报告的快照，看不到你的其他健康数据；链接 7 天后自动删除，你也可以随时删掉。",
            color = palette.text2,
            fontSize = 13.sp,
            modifier = Modifier.padding(bottom = 12.dp),
        )

        if (report == null) {
            Text(
                text = "还没有数据可以分享",
                color = palette.text2,
                fontSize = 13.sp,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        } else {
            // 包含的卡片
            Text(text = "包含的卡片", color = palette.text, fontSize = 13.sp, modifier = Modifier.padding(bottom = 6.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                for (meta in pickable) {
                    val checked = meta.id in picked
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .epClickable {
                                if (!creating) picked = if (checked) picked - meta.id else picked + meta.id
                            }
                            .padding(horizontal = 2.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        HealthCheckBox(checked = checked)
                        Text(text = meta.title, color = palette.text, fontSize = 13.sp)
                    }
                }
            }
            if (!consentOn) {
                Text(
                    text = "要分享敏感指标，先在「同步设置」里开启「采集生殖健康类指标」",
                    color = palette.text2,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
                )
            } else {
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = "包含敏感指标", color = palette.text, fontSize = 13.sp)
                        Text(
                            text = "月经类指标只有本次勾选才会进快照",
                            color = palette.text2,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                    IhomySwitch(
                        checked = includeSensitive,
                        enabled = !creating,
                        onCheckedChange = {
                            includeSensitive = it
                            if (!it) picked = shareableCards(picked, allowSensitive = false)
                        },
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(bottom = 12.dp),
            ) {
                EpButton(
                    text = "生成分享链接",
                    onClick = { createShare() },
                    kind = EpButtonKind.Primary,
                    loading = creating,
                    enabled = selected.isNotEmpty() && !creating,
                )
                Text(text = "有效期 7 天", color = palette.text2, fontSize = 12.sp)
            }

            val linkShape = RoundedCornerShape(10.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(38.dp)
                    .clip(linkShape)
                    .background(palette.card2)
                    .border(1.dp, palette.border, linkShape),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(
                        text = latestLink,
                        color = if (latestLink.isEmpty()) palette.text3 else palette.text,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .fillMaxHeight()
                        .background(palette.border),
                )
                Text(
                    text = "复制链接",
                    color = if (latestLink.isEmpty()) palette.text3 else palette.primary,
                    fontSize = 13.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .epClickable(enabled = latestLink.isNotEmpty()) { copyLink(latestLink) }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }

        Spacer(Modifier.height(16.dp))
        SectionLabel(text = "我分享过的报告")
        if (shares.isEmpty()) {
            Text(
                text = "还没有分享过",
                color = palette.text2,
                fontSize = 13.sp,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        } else {
            shares.forEachIndexed { index, share ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = shareCardsText(share.cards),
                            color = palette.text,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(
                            modifier = Modifier.padding(top = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = "还剩 ${share.remainingDays} 天 · ${share.viewCount} 次查看",
                                color = palette.text2,
                                fontSize = 12.sp,
                            )
                            if (share.includeSensitive) {
                                val shape = RoundedCornerShape(999.dp)
                                Text(
                                    text = "含敏感指标",
                                    color = palette.text2,
                                    fontSize = 12.sp,
                                    modifier = Modifier
                                        .border(1.dp, palette.border, shape)
                                        .padding(horizontal = 6.dp),
                                )
                            }
                        }
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        EpButton(
                            text = "复制链接",
                            onClick = { copyLink(shareLinkOf(share)) },
                            small = true,
                        )
                        EpButton(
                            text = "删除",
                            onClick = { pendingDelete = share },
                            kind = EpButtonKind.Danger,
                            small = true,
                            plain = true,
                        )
                    }
                }
                if (index != shares.lastIndex) {
                    Canvas(modifier = Modifier.fillMaxWidth().height(1.dp)) {
                        val dash = 4.dp.toPx()
                        drawLine(
                            color = palette.border,
                            start = Offset(0f, size.height / 2f),
                            end = Offset(size.width, size.height / 2f),
                            strokeWidth = size.height,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash), 0f),
                        )
                    }
                }
            }
        }
    }

    pendingDelete?.let { share ->
        EpConfirmDialog(
            title = "删除",
            message = "删除后这条链接立刻失效，已经打开的人也会看不到，确定吗？",
            onDismiss = { if (!deleting) pendingDelete = null },
            onConfirm = {
                if (!deleting) {
                    deleting = true
                    scope.launch {
                        try {
                            env.api.delete<Unit>("/health/share/${share.id}")
                            onToast("已删除")
                            if (latestLink == shareLinkOf(share)) latestLink = ""
                            shares = runCatching {
                                env.api.get<List<HealthShareItem>>("/health/share")
                            }.getOrDefault(emptyList())
                        } catch (e: Exception) {
                            onToast((e as? ApiError)?.userMessage ?: "操作失败")
                        } finally {
                            deleting = false
                            pendingDelete = null
                        }
                    }
                }
            },
            busy = deleting,
        )
    }
}

/** 自定义日期区间弹窗:对应 Web 的 el-date-picker daterange */
@Composable
internal fun CustomRangeDialog(
    visible: Boolean,
    initialFrom: String,
    initialTo: String,
    onDismiss: () -> Unit,
    onApply: (String, String) -> Unit,
) {
    if (!visible) return
    HealthDateRangePickerDialog(
        initialFrom = initialFrom,
        initialTo = initialTo,
        onDismiss = onDismiss,
        onApply = onApply,
    )
}
