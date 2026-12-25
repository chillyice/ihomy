@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package top.ihomy.app.nativeclient.features.health

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpCard
import top.ihomy.app.nativeclient.core.design.EpConfirmDialog
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.EpGlyph
import top.ihomy.app.nativeclient.core.design.EpGlyphIcon
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.EpTable
import top.ihomy.app.nativeclient.core.design.EpTag
import top.ihomy.app.nativeclient.core.design.EpTagKind
import top.ihomy.app.nativeclient.core.design.IhomySwitch
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.SectionLabel
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.net.ApiEnvelopeParser
import top.ihomy.app.nativeclient.core.net.ApiError
import top.ihomy.app.nativeclient.core.net.HttpClient
import top.ihomy.app.nativeclient.core.net.decodeEnvelopeData

/**
 * 健康数据设置(对应 Web `views/settings/HealthSettings.vue` 的「连接 → 同步 → 隐私与数据」)。
 * 供设置页直接复用:令牌管理、敏感指标同意、按来源清除、分享访问记录均走正式接口。
 */
@Composable
fun HealthSyncSettingsPanel(
    modifier: Modifier = Modifier,
    showConnectGuide: Boolean = true,
) {
    val env = LocalEnvironment.current
    val context = LocalContext.current
    val palette = LocalPalette.current
    val layout = LocalDeviceLayout.current
    val scope = rememberCoroutineScope()

    val endpoint = AppConfig.apiBase.trimEnd('/') + "/health/ingest"

    var loading by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    var clearing by remember { mutableStateOf(false) }
    var savingConsent by remember { mutableStateOf(false) }
    var loadingViewLog by remember { mutableStateOf(false) }
    var viewLogLoaded by remember { mutableStateOf(false) }

    var tokenName by remember { mutableStateOf("") }
    var tokens by remember { mutableStateOf<List<HealthTokenItem>>(emptyList()) }
    var lastResult by remember { mutableStateOf<HealthIngestResult?>(null) }
    var plainToken by remember { mutableStateOf("") }
    var reproductive by remember { mutableStateOf(false) }
    var clearSource by remember { mutableStateOf("SHORTCUT") }
    var viewLogs by remember { mutableStateOf<List<HealthViewLogItem>>(emptyList()) }

    var revokeTarget by remember { mutableStateOf<HealthTokenItem?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    var askClearConsent by remember { mutableStateOf(false) }

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    fun errorMessage(e: Exception, fallback: String = "保存失败"): String =
        (e as? ApiError)?.userMessage?.takeIf { it.isNotBlank() } ?: fallback

    fun loadTokens() {
        if (loading) return
        loading = true
        scope.launch {
            try {
                val data = env.api.get<HealthTokenListResponse>("/health/token")
                tokens = data.tokens
                lastResult = data.lastResult
            } catch (_: Exception) {
                // Web 端 load() 失败不弹窗,这里保留已有列表
            } finally {
                loading = false
            }
        }
    }

    fun loadConsent() {
        scope.launch {
            runCatching { env.api.get<HealthConsent>("/health/consent").reproductive }.onSuccess {
                reproductive = it
            }
        }
    }

    LaunchedEffect(Unit) {
        loadTokens()
        loadConsent()
    }

    fun applyConsent(enabled: Boolean, clear: Boolean) {
        savingConsent = true
        scope.launch {
            try {
                env.api.put<HealthConsentSaveResult, HealthConsentPayload>(
                    "/health/consent",
                    HealthConsentPayload(reproductive = enabled, clearData = clear),
                )
                reproductive = enabled
                toast("已保存")
            } catch (e: Exception) {
                reproductive = !enabled
                toast(errorMessage(e))
            } finally {
                savingConsent = false
            }
        }
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (showConnectGuide) {
            EpCard(
                modifier = Modifier.fillMaxWidth(),
                padding = PaddingValues(horizontal = 18.dp, vertical = 18.dp),
            ) {
                SectionLabel("连接「健康连接」")
                Text(
                    text = "这台手机还没有可用的「健康连接」,先在系统里装好并让手环把数据写进去。",
                    color = palette.text2,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                )
            }
        }

        EpCard(
            modifier = Modifier.fillMaxWidth(),
            padding = PaddingValues(horizontal = 18.dp, vertical = 18.dp),
        ) {
            SectionLabel("同步")

            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = "上传地址", color = palette.text2, fontSize = 13.sp)
                Text(
                    text = endpoint,
                    color = palette.text,
                    fontSize = 12.5.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.bg2)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }

            if (layout.isPhone) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    EpInput(
                        value = tokenName,
                        onValueChange = { tokenName = it.take(50) },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = "设备名称,例如「我的手环」",
                        maxLength = 50,
                        clearable = true,
                    )
                    EpButton(
                        text = "生成上报令牌",
                        onClick = {
                            if (creating) return@EpButton
                            creating = true
                            scope.launch {
                                try {
                                    val body = HealthTokenCreatePayload(
                                        name = tokenName.trim().takeIf { it.isNotEmpty() },
                                    )
                                    val data = env.api.post<HealthTokenCreateResponse, HealthTokenCreatePayload>("/health/token", body)
                                    plainToken = data.token
                                    tokenName = ""
                                    loadTokens()
                                } catch (e: Exception) {
                                    toast(errorMessage(e))
                                } finally {
                                    creating = false
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        kind = EpButtonKind.Primary,
                        loading = creating,
                    )
                    EpButton(
                        text = "刷新",
                        onClick = { loadTokens() },
                        modifier = Modifier.fillMaxWidth(),
                        loading = loading,
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    EpInput(
                        value = tokenName,
                        onValueChange = { tokenName = it.take(50) },
                        modifier = Modifier.width(220.dp),
                        placeholder = "设备名称,例如「我的手环」",
                        maxLength = 50,
                        clearable = true,
                    )
                    EpButton(
                        text = "生成上报令牌",
                        onClick = {
                            if (creating) return@EpButton
                            creating = true
                            scope.launch {
                                try {
                                    val body = HealthTokenCreatePayload(
                                        name = tokenName.trim().takeIf { it.isNotEmpty() },
                                    )
                                    val data = env.api.post<HealthTokenCreateResponse, HealthTokenCreatePayload>("/health/token", body)
                                    plainToken = data.token
                                    tokenName = ""
                                    loadTokens()
                                } catch (e: Exception) {
                                    toast(errorMessage(e))
                                } finally {
                                    creating = false
                                }
                            }
                        },
                        kind = EpButtonKind.Primary,
                        loading = creating,
                    )
                    EpButton(text = "刷新", onClick = { loadTokens() }, loading = loading)
                }
            }

            if (plainToken.isNotBlank()) {
                val shape = RoundedCornerShape(10.dp)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp)
                        .clip(shape)
                        .background(palette.leafWash)
                        .border(1.dp, palette.green.copy(alpha = 0.35f), shape)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "令牌已生成,请立刻复制保存(只显示这一次)",
                        color = palette.leafInk,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = plainToken,
                            color = palette.text,
                            fontSize = 12.5.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.weight(1f),
                        )
                        EpButton(
                            text = "复制",
                            onClick = {
                                if (copyTextToClipboard(context, plainToken)) toast("已复制到剪贴板")
                                else toast("复制失败,请手动选中文本复制")
                            },
                            kind = EpButtonKind.Primary,
                            plain = true,
                            small = true,
                        )
                    }
                }
            }

            if (tokens.isNotEmpty()) {
                EpTable(
                    headers = listOf(
                        "名称" to 1.25f,
                        "前缀" to 0.9f,
                        "最近使用" to 1.2f,
                        "最近上报" to 1.2f,
                        "操作" to 0.5f,
                    ),
                    rowCount = tokens.size,
                    modifier = Modifier.padding(top = 12.dp),
                ) { index ->
                    val row = tokens[index]
                    Text(
                        text = row.name.orEmpty(),
                        color = palette.text,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1.25f).padding(end = 4.dp),
                    )
                    Text(
                        text = "${row.tokenPrefix.orEmpty()}…",
                        color = palette.text2,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        modifier = Modifier.weight(0.9f).padding(end = 4.dp),
                    )
                    Text(
                        text = row.lastUsedAt?.takeIf { it.isNotBlank() }?.let(::healthDateTimeText) ?: "未使用",
                        color = palette.text2,
                        fontSize = 11.sp,
                        maxLines = 2,
                        modifier = Modifier.weight(1.2f).padding(end = 4.dp),
                    )
                    Text(
                        text = row.lastIngestAt?.takeIf { it.isNotBlank() }?.let(::healthDateTimeText) ?: "未使用",
                        color = palette.text2,
                        fontSize = 11.sp,
                        maxLines = 2,
                        modifier = Modifier.weight(1.2f).padding(end = 4.dp),
                    )
                    Box(
                        modifier = Modifier.weight(0.5f),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .epClickable { revokeTarget = row },
                            contentAlignment = Alignment.Center,
                        ) {
                            EpGlyphIcon(
                                glyph = EpGlyph.Delete,
                                tint = if (palette.isDark) palette.danger else Color(0xFFB96058),
                                size = 14.dp,
                            )
                        }
                    }
                }
            } else {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(text = "还没有上报令牌", color = palette.text3, fontSize = 13.sp)
                }
            }

            lastResult?.let { result ->
                FlowRow(
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(text = "最近一次上报", color = palette.text2, fontSize = 13.sp)
                    EpTag(text = "接收 ${result.accepted ?: 0}", kind = EpTagKind.Success)
                    EpTag(text = "覆盖 ${result.duplicated ?: 0}", kind = EpTagKind.Info)
                    EpTag(text = "拒收 ${result.rejected ?: 0}", kind = EpTagKind.Warning)
                    EpTag(text = "跳过 ${result.skipped ?: 0}", kind = EpTagKind.Info)
                    result.at?.takeIf { it.isNotBlank() }?.let { at ->
                        Text(text = healthDateTimeText(at), color = palette.text2, fontSize = 12.5.sp)
                    }
                }
                val details = result.rejectedDetail.take(5)
                if (details.isNotEmpty()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        for (detail in details) {
                            Text(
                                text = "第 ${detail.index + 1} 条 ${detail.metric.orEmpty()}:${detail.reason.orEmpty()}",
                                color = palette.text2,
                                fontSize = 12.sp,
                                lineHeight = 18.sp,
                            )
                        }
                    }
                }
            }
        }

        EpCard(
            modifier = Modifier.fillMaxWidth(),
            padding = PaddingValues(horizontal = 18.dp, vertical = 18.dp),
        ) {
            SectionLabel("隐私与数据")

            if (layout.isPhone) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Text(
                            text = "采集生殖健康类指标",
                            color = palette.text,
                            fontSize = 13.5.sp,
                            modifier = Modifier.weight(1f),
                        )
                        IhomySwitch(
                            checked = reproductive,
                            onCheckedChange = { next ->
                                if (savingConsent) return@IhomySwitch
                                reproductive = next
                                if (next) applyConsent(true, false) else askClearConsent = true
                            },
                            enabled = !savingConsent,
                        )
                    }
                    Text(text = "清除某来源的数据", color = palette.text, fontSize = 13.5.sp)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        HealthSelect(
                            value = clearSource,
                            options = SOURCE_OPTIONS,
                            onSelect = { clearSource = it },
                            modifier = Modifier.weight(1f),
                        )
                        EpButton(
                            text = "清除",
                            onClick = { confirmClear = true },
                            loading = clearing,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = "分享链接的访问记录",
                            color = palette.text,
                            fontSize = 13.5.sp,
                            modifier = Modifier.weight(1f),
                        )
                        EpButton(
                            text = "查看记录",
                            onClick = {
                                if (loadingViewLog) return@EpButton
                                loadingViewLog = true
                                scope.launch {
                                    try {
                                        viewLogs = env.api.get<List<HealthViewLogItem>>(
                                            "/health/view-log",
                                            mapOf("days" to "30"),
                                        )
                                        viewLogLoaded = true
                                    } catch (e: Exception) {
                                        toast(errorMessage(e))
                                    } finally {
                                        loadingViewLog = false
                                    }
                                }
                            },
                            small = true,
                            loading = loadingViewLog,
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Text(
                            text = "采集生殖健康类指标",
                            color = palette.text,
                            fontSize = 13.5.sp,
                            modifier = Modifier.weight(1f),
                        )
                        IhomySwitch(
                            checked = reproductive,
                            onCheckedChange = { next ->
                                if (savingConsent) return@IhomySwitch
                                reproductive = next
                                if (next) applyConsent(true, false) else askClearConsent = true
                            },
                            enabled = !savingConsent,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Text(
                            text = "清除某来源的数据",
                            color = palette.text,
                            fontSize = 13.5.sp,
                            modifier = Modifier.weight(1f),
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            HealthSelect(
                                value = clearSource,
                                options = SOURCE_OPTIONS,
                                onSelect = { clearSource = it },
                                modifier = Modifier.width(160.dp),
                            )
                            EpButton(
                                text = "清除",
                                onClick = { confirmClear = true },
                                loading = clearing,
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Text(
                            text = "分享链接的访问记录",
                            color = palette.text,
                            fontSize = 13.5.sp,
                            modifier = Modifier.weight(1f),
                        )
                        EpButton(
                            text = "查看记录",
                            onClick = {
                                if (loadingViewLog) return@EpButton
                                loadingViewLog = true
                                scope.launch {
                                    try {
                                        viewLogs = env.api.get<List<HealthViewLogItem>>(
                                            "/health/view-log",
                                            mapOf("days" to "30"),
                                        )
                                        viewLogLoaded = true
                                    } catch (e: Exception) {
                                        toast(errorMessage(e))
                                    } finally {
                                        loadingViewLog = false
                                    }
                                }
                            },
                            small = true,
                            loading = loadingViewLog,
                        )
                    }
                }
            }

            if (viewLogs.isNotEmpty()) {
                EpTable(
                    headers = listOf("查看者" to 1.15f, "范围" to 1.25f, "时间" to 1.15f),
                    rowCount = viewLogs.size,
                    modifier = Modifier.padding(top = 8.dp),
                ) { index ->
                    val row = viewLogs[index]
                    val viewer = if (row.anonymous) {
                        "链接访客(未登录)"
                    } else {
                        row.viewerName?.takeIf { it.isNotBlank() } ?: row.viewerId?.toString().orEmpty()
                    }
                    Text(
                        text = viewer,
                        color = palette.text2,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1.15f).padding(end = 4.dp),
                    )
                    Text(
                        text = healthViewLogScope(row),
                        color = palette.text2,
                        fontSize = 11.sp,
                        maxLines = 2,
                        modifier = Modifier.weight(1.25f).padding(end = 4.dp),
                    )
                    Text(
                        text = healthDateTimeText(row.createdAt),
                        color = palette.text2,
                        fontSize = 11.sp,
                        maxLines = 2,
                        modifier = Modifier.weight(1.15f),
                    )
                }
            } else if (viewLogLoaded) {
                Text(
                    text = "最近 30 天没有人打开过你的分享链接",
                    color = palette.text2,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }

    if (askClearConsent) {
        EpDialog(
            title = "提示",
            onDismiss = {
                askClearConsent = false
                applyConsent(false, false)
            },
            width = 420.dp,
            footer = {
                EpButton(
                    text = "仅关闭",
                    onClick = {
                        askClearConsent = false
                        applyConsent(false, false)
                    },
                    dialog = true,
                )
                EpButton(
                    text = "清除并关闭",
                    onClick = {
                        askClearConsent = false
                        applyConsent(false, true)
                    },
                    kind = EpButtonKind.Primary,
                    dialog = true,
                )
            },
        ) {
            Text(
                text = "关闭采集时,要不要同时清除已经采集到的敏感指标数据?",
                color = palette.text,
                fontSize = 14.sp,
                lineHeight = 22.sp,
            )
        }
    }

    if (confirmClear) {
        EpConfirmDialog(
            title = "提示",
            message = "将删除该来源上报过的全部健康数据,且不可恢复,确定吗?",
            onDismiss = { confirmClear = false },
            onConfirm = {
                confirmClear = false
                clearing = true
                scope.launch {
                    try {
                        val data = env.api.delete<HealthClearDataResult>(
                            "/health/data",
                            mapOf("source" to clearSource),
                        )
                        toast("已清除 ${data.samples + data.sleeps} 条记录")
                        loadTokens()
                    } catch (e: Exception) {
                        toast(errorMessage(e))
                    } finally {
                        clearing = false
                    }
                }
            },
            busy = clearing,
        )
    }

    revokeTarget?.let { row ->
        EpConfirmDialog(
            title = "提示",
            message = "吊销「${row.name.orEmpty()}」后,用它的手机将无法再上报,确定吗?",
            onDismiss = { revokeTarget = null },
            onConfirm = {
                revokeTarget = null
                scope.launch {
                    try {
                        env.api.delete<Unit>("/health/token/${row.id}")
                        val prefix = row.tokenPrefix
                        if (!prefix.isNullOrBlank() && plainToken.startsWith(prefix)) plainToken = ""
                        toast("已吊销")
                        loadTokens()
                    } catch (e: Exception) {
                        toast(errorMessage(e))
                    }
                }
            },
        )
    }
}

private val SOURCE_OPTIONS = listOf(
    "SHORTCUT" to "iOS 快捷指令",
    "HEALTH_CONNECT" to "Android 健康连接",
    "IOS_NATIVE" to "手机应用直连",
)

private fun healthViewLogScope(row: HealthViewLogItem): String {
    val base = when (row.scope) {
        "SHARE" -> "分享报表"
        "OVERVIEW" -> "单日概况"
        "SLEEP" -> "睡眠记录"
        "METRIC" -> "指标趋势"
        "EXPORT" -> "导出数据"
        else -> row.scope.orEmpty()
    }
    val metric = row.metric
    return if (metric.isNullOrBlank()) base else "$base · $metric"
}

@Composable
private fun HealthSelect(
    value: String,
    options: List<Pair<String, String>>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    var expanded by remember { mutableStateOf(false) }
    val label = options.firstOrNull { it.first == value }?.second ?: value
    val shape = RoundedCornerShape(10.dp)
    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(if (palette.isDark) palette.card2 else palette.card)
                .border(1.dp, palette.border, shape)
                .epClickable { expanded = true }
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = label,
                color = palette.text,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            EpGlyphIcon(glyph = EpGlyph.ArrowDown, tint = palette.text2, size = 12.dp)
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = palette.card,
        ) {
            options.forEach { (key, text) ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = text,
                            color = if (key == value) palette.brand else palette.text,
                            fontSize = 13.sp,
                            fontWeight = if (key == value) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    },
                    onClick = {
                        expanded = false
                        onSelect(key)
                    },
                )
            }
        }
    }
}

// ===================== 上报令牌自测 / 脚本辅助(模块内复用) =====================

/** 用上报令牌测试连通性:`GET /health/ping`(Bearer 令牌,不依赖登录态)。 */
internal suspend fun healthPing(http: HttpClient, token: String): HealthPingResult =
    decodeEnvelopeData(http.get("/health/ping", token = token))

/** 用上报令牌上报健康数据:`POST /health/ingest`(Bearer 令牌,不依赖登录态)。 */
internal suspend fun healthIngest(
    http: HttpClient,
    token: String,
    payload: HealthIngestPayload,
): HealthIngestResult =
    decodeEnvelopeData(
        http.postJson(
            "/health/ingest",
            ApiEnvelopeParser.json.encodeToString(payload),
            token = token,
        ),
    )
