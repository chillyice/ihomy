@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package top.ihomy.app.nativeclient.features.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.health.connect.client.PermissionController
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import top.ihomy.app.nativeclient.features.health.HealthConnectReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpConfirmDialog
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.EpGlyph
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.EpTable
import top.ihomy.app.nativeclient.core.design.EpTag
import top.ihomy.app.nativeclient.core.design.EpTagKind
import top.ihomy.app.nativeclient.core.design.IhomySwitch
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.net.ApiError
import top.ihomy.app.nativeclient.features.health.HealthAvailability
import top.ihomy.app.nativeclient.features.health.HealthDataManager
import top.ihomy.app.nativeclient.features.health.HealthLastSync
import top.ihomy.app.nativeclient.features.health.HealthPrefs
import top.ihomy.app.nativeclient.features.health.HealthTokenCreatePayload
import top.ihomy.app.nativeclient.features.health.HealthTokenCreateResponse
import top.ihomy.app.nativeclient.findActivity
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
internal fun SettingsHealthPanel() {
    val env = LocalEnvironment.current
    val context = LocalContext.current
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()

    val endpoint = AppConfig.apiBase.trimEnd('/') + "/health/ingest"

    var loading by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    var clearing by remember { mutableStateOf(false) }
    var savingConsent by remember { mutableStateOf(false) }
    var loadingViewLog by remember { mutableStateOf(false) }
    var viewLogLoaded by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }

    var tokenName by remember { mutableStateOf("") }
    var tokens by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var lastResult by remember { mutableStateOf<JsonObject?>(null) }
    var plainToken by remember { mutableStateOf("") }
    var reproductive by remember { mutableStateOf(false) }
    var clearSource by remember { mutableStateOf("SHORTCUT") }
    var viewLogs by remember { mutableStateOf<List<JsonObject>>(emptyList()) }

    var revokeTarget by remember { mutableStateOf<JsonObject?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    var askClearConsent by remember { mutableStateOf(false) }

    // 手机直连(与 Web HealthSettings.vue + native/health.js 同口径)
    val healthGroups = HealthDataManager.GROUPS
    var nativeLoaded by remember { mutableStateOf(false) }
    var nativeAvailable by remember { mutableStateOf(false) }
    var nativeProvider by remember { mutableStateOf("") }
    var huaweiStatus by remember { mutableStateOf("") }
    var nativeLastSync by remember { mutableStateOf<HealthLastSync?>(null) }
    var autoSync by remember { mutableStateOf(false) }
    var authorizing by remember { mutableStateOf(false) }
    var syncing by remember { mutableStateOf(false) }
    var savingAuto by remember { mutableStateOf(false) }
    val owner = remember { env.session.currentUserSnapshot()?.id?.toString().orEmpty() }
    var showTokens by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<HealthAction?>(null) }
    fun sameAccount() = owner.isNotBlank() && owner == env.session.currentUserSnapshot()?.id?.toString()

    fun loadNative() {
        scope.launch {
            val avail: HealthAvailability = withContext(Dispatchers.IO) { HealthDataManager.availability(context) }
            nativeAvailable = avail.available
            nativeProvider = avail.provider
            huaweiStatus = avail.huaweiStatus
            nativeLoaded = true
            if (avail.available) {
                val last = HealthDataManager.lastSync(context)
                nativeLastSync = last
                autoSync = last.auto
            } else {
                nativeLastSync = null
                autoSync = HealthPrefs.autoSync(context)
            }
        }
    }

    fun syncHealthNow() {
        if (syncing) return
        syncing = true
        scope.launch {
            try {
                val token = env.session.validAccessToken() ?: throw IllegalStateException("请先登录")
                if (!sameAccount()) return@launch
                val outcome = HealthDataManager.syncNow(context, token, 7, healthGroups)
                if (!sameAccount()) return@launch
                context.toast(when {
                    outcome.rejected > 0 -> "部分数据未同步"
                    outcome.requests == 0 -> "暂无可读数据"
                    else -> "同步完成"
                })
                loadNative()
            } catch (e: Exception) {
                val message = (e as? ApiError)?.userMessage?.takeIf { it.isNotBlank() } ?: e.message.orEmpty()
                context.toast(message.ifBlank { "同步失败" })
            } finally {
                syncing = false
            }
        }
    }

    fun loadTokens() {
        loading = true
        scope.launch {
            try {
                val data = env.api.get<JsonElement>("/health/token").asObject
                if (!sameAccount()) return@launch
                tokens = data?.objects("tokens") ?: emptyList()
                val key = HealthPrefs.autoTokenId(context)
                if (key > 0 && tokens.any { it.long("id") == key && it.bool("revoked") }) {
                    HealthDataManager.clearAutoSync(context)
                    HealthPrefs.takeAutoTokenId(context)
                    autoSync = false
                }
                lastResult = data?.get("lastResult")?.asObject
            } catch (e: Exception) {
                context.toast((e as? ApiError)?.userMessage ?: "加载失败")
            } finally {
                loading = false
            }
        }
    }

    fun loadConsent() {
        scope.launch {
            runCatching { env.api.get<JsonElement>("/health/consent").asObject }.onSuccess {
                reproductive = it?.bool("reproductive") == true
            }
        }
    }

    fun onAutoSyncChange(on: Boolean) {
        if (savingAuto) return
        savingAuto = true
        autoSync = on
        scope.launch {
            try {
                if (!sameAccount()) return@launch
                if (on) {
                    val granted = HealthDataManager.grantedGroups(context, healthGroups)
                    if (granted.isEmpty() || !sameAccount()) {
                        autoSync = false
                        context.toast("请先授权")
                        return@launch
                    }
                    val created = env.api.post<HealthTokenCreateResponse, HealthTokenCreatePayload>(
                        "/health/token",
                        HealthTokenCreatePayload(name = "手机自动同步"),
                    )
                    if (!sameAccount()) return@launch
                    try {
                        HealthPrefs.bindAccount(context, owner)
                        HealthDataManager.setAutoSync(context, true, created.token, granted)
                        HealthPrefs.setAutoTokenId(context, created.id)
                    } catch (e: Exception) {
                        HealthDataManager.clearAutoSync(context)
                        runCatching { env.api.delete<Unit>("/health/token/" + created.id) }
                        throw e
                    }
                    HealthDataManager.refreshIfNeeded(context, owner)
                    loadTokens()
                } else {
                    HealthDataManager.setAutoSync(context, false, null, emptyList())
                    val id = HealthPrefs.takeAutoTokenId(context)
                    if (id != null) runCatching { env.api.delete<Unit>("/health/token/$id") }
                        .onFailure { context.toast("已关闭，令牌未撤销") }
                    loadTokens()
                }
                loadNative()
            } catch (e: Exception) {
                autoSync = !on
                context.toast((e as? ApiError)?.userMessage ?: "保存失败")
            } finally {
                savingAuto = false
            }
        }
    }

    fun afterAuthorization() {
        val action = pending ?: return
        pending = null
        scope.launch {
            val granted = runCatching { HealthDataManager.grantedGroups(context, healthGroups) }.getOrDefault(emptyList())
            authorizing = false
            if (!sameAccount()) return@launch
            if (granted.isEmpty()) {
                context.toast("未授权")
                return@launch
            }
            when (action) {
                HealthAction.AUTO -> onAutoSyncChange(true)
                HealthAction.MANUAL -> syncHealthNow()
                HealthAction.ACCESS -> {
                    HealthPrefs.setGroups(context, granted)
                    context.toast("授权已更新")
                }
            }
        }
    }

    val launcher = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) {
        afterAuthorization()
    }

    fun request(action: HealthAction) {
        if (authorizing || syncing || savingAuto || !sameAccount()) return
        pending = action
        authorizing = true
        scope.launch {
            try {
                val huawei = nativeProvider == "HUAWEI_HEALTH"
                val hasData = HealthDataManager.grantedGroups(context, healthGroups).isNotEmpty()
                val needBackground = !huawei && action == HealthAction.AUTO && withContext(Dispatchers.IO) {
                    HealthConnectReader.supportsBackground(context) && !HealthConnectReader.canReadInBackground(context)
                }
                if (!sameAccount()) return@launch
                if (action != HealthAction.ACCESS && hasData && !needBackground) {
                    afterAuthorization()
                } else if (huawei) {
                    HealthDataManager.requestHuaweiAuthorization(
                        activity = checkNotNull(context.findActivity()),
                        groups = healthGroups,
                        onDone = { afterAuthorization() },
                        onError = {
                            pending = null
                            authorizing = false
                            context.toast("授权失败")
                        },
                    )
                } else {
                    val groups = if (hasData && needBackground) emptyList() else healthGroups
                    launcher.launch(HealthDataManager.permissionsFor(groups, needBackground))
                }
            } catch (_: Exception) {
                pending = null
                authorizing = false
                context.toast("授权失败")
            }
        }
    }

    LaunchedEffect(Unit) {
        if (sameAccount()) HealthPrefs.bindAccount(context, owner)
        loadTokens()
        loadConsent()
        loadNative()
    }

    fun saveConsent(enabled: Boolean, clear: Boolean) {
        savingConsent = true
        scope.launch {
            try {
                env.api.put<JsonElement, JsonElement>(
                    "/health/consent",
                    buildJsonObject {
                        put("reproductive", enabled)
                        put("clearData", clear)
                    },
                )
                reproductive = enabled
                context.toast("已保存")
            } catch (e: Exception) {
                context.toast((e as? ApiError)?.userMessage ?: "保存失败")
            } finally {
                savingConsent = false
            }
        }
    }

    Column(Modifier.fillMaxWidth()) {
        SettingsCard(title = if (nativeProvider == "HUAWEI_HEALTH") "华为运动健康" else "Health Connect") {
            if (nativeLoaded && (nativeAvailable || autoSync)) {
                SettingsSwitchRow(
                    title = "自动同步",
                    checked = autoSync,
                    onCheckedChange = { if (it) request(HealthAction.AUTO) else onAutoSyncChange(false) },
                    enabled = !savingAuto && !authorizing && !syncing,
                )
                if (nativeAvailable) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        EpButton(text = "授权", onClick = { request(HealthAction.ACCESS) }, small = true, loading = authorizing)
                        EpButton(text = "立即同步", onClick = { request(HealthAction.MANUAL) }, small = true,
                            kind = EpButtonKind.Primary, loading = syncing || savingAuto)
                    }
                    nativeLastSync?.let { last ->
                        if (!last.ok && last.message.isNotBlank()) HintText("上次同步失败")
                        else if (last.at > 0L) HintText("上次同步 " + formatEpochMillis(last.at))
                    }
                }
            }
            if (nativeLoaded && !nativeAvailable) {
                HintText(when (huaweiStatus) {
                    "NO_APPID" -> "华为健康暂不可用"
                    "NO_HEALTH_APP" -> "请安装华为运动健康"
                    else -> "Health Connect 暂不可用"
                })
            }
        }

        SettingsCard {
            SettingsActionRow(title = "上报令牌") {
                EpButton(text = if (showTokens) "收起" else "管理", small = true, onClick = { showTokens = !showTokens })
            }
            if (showTokens) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("上传地址", color = palette.text2, fontSize = 13.sp)
                    Text(
                        endpoint,
                        color = palette.text,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier
                            .weight(1f)
                            .clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
                            .background(palette.bg2)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
                Spacer(Modifier.height(10.dp))
                SettingsActionLayout { textModifier, buttonModifier ->
                    EpInput(
                        value = tokenName,
                        onValueChange = { tokenName = it.take(50) },
                        modifier = textModifier,
                        placeholder = "设备名称,例如「我的手环」",
                        maxLength = 50,
                        clearable = true,
                    )
                    EpButton(
                        text = "生成上报令牌",
                        modifier = buttonModifier,
                        onClick = {
                            if (creating) return@EpButton
                            creating = true
                            scope.launch {
                                try {
                                    val body = if (tokenName.isBlank()) buildJsonObject {} else buildJsonObject { put("name", tokenName) }
                                    val data = env.api.post<JsonElement, JsonElement>("/health/token", body).asObject
                                    plainToken = data?.string("token") ?: ""
                                    tokenName = ""
                                    loadTokens()
                                } catch (e: Exception) {
                                    context.toast((e as? ApiError)?.userMessage ?: "保存失败")
                                } finally {
                                    creating = false
                                }
                            }
                        },
                        kind = EpButtonKind.Primary,
                        loading = creating,
                    )
                    EpButton(text = "刷新", modifier = buttonModifier, onClick = { loadTokens() }, loading = loading)
                }
                if (plainToken.isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    val shape = androidx.compose.foundation.shape.RoundedCornerShape(10.dp)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .background(palette.leafWash)
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        var revealed by remember(plainToken) { mutableStateOf(false) }
                    Text("令牌已生成，请立即复制保存。离开后无法再次查看。", color = palette.leafInk, fontSize = 12.sp)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                if (revealed) plainToken else "••••••••",
                                color = palette.text,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.weight(1f),
                            )
                            EpButton(
                                text = if (revealed) "隐藏" else "显示",
                                onClick = { revealed = !revealed },
                                kind = EpButtonKind.Text, small = true,
                            )
                            EpButton(
                                text = "复制",
                                onClick = {
                                    if (context.copyPlainText("健康上报令牌", plainToken)) context.toast("已复制到剪贴板")
                                    else context.toast("复制失败，请重试或显示后手动记录")
                                },
                                kind = EpButtonKind.Primary, plain = true, small = true,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                if (tokens.isEmpty()) {
                    SettingsEmpty("还没有上报令牌")
                } else {
                    EpTable(
                        headers = listOf(
                            "名称" to 1.1f,
                            "前缀" to 0.9f,
                            "最近使用" to 1.1f,
                            "最近上报" to 1.1f,
                            "操作" to 0.5f,
                        ),
                        rowCount = tokens.size,
                    ) { index ->
                        val row = tokens[index]
                        Text(row.string("name") ?: "", color = LocalPalette.current.text, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1.1f).padding(end = 4.dp))
                        Text("${row.string("tokenPrefix") ?: ""}…", color = LocalPalette.current.text2, fontSize = 11.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(0.9f).padding(end = 4.dp))
                        Text(formatDateTime(row.string("lastUsedAt")).ifBlank { "未使用" }, color = LocalPalette.current.text2, fontSize = 11.sp, modifier = Modifier.weight(1.1f).padding(end = 4.dp))
                        Text(formatDateTime(row.string("lastIngestAt")).ifBlank { "未使用" }, color = LocalPalette.current.text2, fontSize = 11.sp, modifier = Modifier.weight(1.1f).padding(end = 4.dp))
                        androidx.compose.foundation.layout.Box(modifier = Modifier.weight(0.5f)) {
                            BoxIconButton(glyph = EpGlyph.Delete, danger = true, onClick = { revokeTarget = row })
                        }
                    }
                }
                lastResult?.let { result ->
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("最近一次上报", color = palette.text2, fontSize = 12.sp)
                        EpTag("接收 ${result.int("accepted")}", EpTagKind.Success)
                        EpTag("覆盖 ${result.int("duplicated")}", EpTagKind.Info)
                        EpTag("拒收 ${result.int("rejected")}", EpTagKind.Warning)
                        EpTag("跳过 ${result.int("skipped")}", EpTagKind.Info)
                        Text(formatDateTime(result.string("at")), color = palette.text2, fontSize = 11.sp)
                    }
                    val details = result.objects("rejectedDetail").take(5)
                    if (details.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        details.forEach { d ->
                            HintText("第 ${d.int("index") + 1} 条 ${d.string("metric") ?: ""}:${d.string("reason") ?: ""}")
                        }
                    }
                }
            }
        }

        SettingsCard(title = "导出") {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EpButton(
                    text = "导出 CSV(近 90 天)",
                    onClick = {
                        if (exporting) return@EpButton
                        exporting = true
                        scope.launch {
                            val from = todayIso(-89)
                            val to = todayIso(0)
                            val result = downloadApiFile(
                                context,
                                env,
                                "/health/export",
                                query = mapOf("from" to from, "to" to to),
                                filename = "health-${from}_${to}.csv",
                                mime = "text/csv",
                            )
                            exporting = false
                            if (result.ok) context.toast("已导出 $from 至 $to 的数据")
                            else context.toast(result.error.ifBlank { "导出失败" })
                        }
                    },
                    loading = exporting,
                )
            }
        }

        SettingsCard(title = "隐私与数据") {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("采集生殖健康类指标", color = palette.text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                IhomySwitch(
                    checked = reproductive,
                    onCheckedChange = { next ->
                        if (savingConsent) return@IhomySwitch
                        if (!next) askClearConsent = true else saveConsent(true, false)
                    },
                    enabled = !savingConsent,
                )
            }
            Spacer(Modifier.height(10.dp))
            Text("清除某来源的数据", color = palette.text, fontSize = 14.sp)
            Spacer(Modifier.height(4.dp))
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingsSelect(
                    value = clearSource,
                    options = listOf(
                        "SHORTCUT" to "iOS 快捷指令",
                        "HEALTH_CONNECT" to "Android 健康连接",
                        "IOS_NATIVE" to "手机应用直连",
                    ),
                    onSelect = { clearSource = it },
                    modifier = Modifier.weight(1f),
                )
                EpButton(text = "清除", onClick = { confirmClear = true }, loading = clearing)
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("分享链接的访问记录", color = palette.text, fontSize = 14.sp)
                }
                EpButton(
                    text = "查看记录",
                    onClick = {
                        if (loadingViewLog) return@EpButton
                        loadingViewLog = true
                        scope.launch {
                            try {
                                viewLogs = env.api.get<JsonElement>("/health/view-log", mapOf("days" to "30")).asArray.mapNotNull { it as? JsonObject }
                                viewLogLoaded = true
                            } catch (e: Exception) {
                                context.toast((e as? ApiError)?.userMessage ?: "加载失败")
                            } finally {
                                loadingViewLog = false
                            }
                        }
                    },
                    small = true,
                    loading = loadingViewLog,
                )
            }
            if (viewLogs.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                EpTable(
                    headers = listOf("查看者" to 1.2f, "范围" to 1.2f, "时间" to 1.1f),
                    rowCount = viewLogs.size,
                ) { index ->
                    val row = viewLogs[index]
                    val viewer = if (row.bool("anonymous")) "链接访客(未登录)" else (row.string("viewerName")?.takeIf { it.isNotBlank() } ?: row.long("viewerId").toString())
                    Text(viewer, color = LocalPalette.current.text2, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1.2f).padding(end = 4.dp))
                    Text(viewLogScope(row), color = LocalPalette.current.text2, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1.2f).padding(end = 4.dp))
                    Text(formatDateTime(row.string("createdAt")), color = LocalPalette.current.text2, fontSize = 11.sp, modifier = Modifier.weight(1.1f))
                }
            } else if (viewLogLoaded) {
                Spacer(Modifier.height(6.dp))
                HintText("最近 30 天没有人打开过你的分享链接")
            }
        }
    }

    if (askClearConsent) {
        EpDialog(
            title = "提示",
            onDismiss = { askClearConsent = false },
            width = 420.dp,
            footer = {
                EpButton(
                    text = "仅关闭",
                    onClick = {
                        askClearConsent = false
                        saveConsent(false, false)
                    },
                    dialog = true,
                )
                EpButton(
                    text = "清除并关闭",
                    onClick = {
                        askClearConsent = false
                        saveConsent(false, true)
                    },
                    kind = EpButtonKind.Primary,
                    dialog = true,
                )
            },
        ) {
            Text("关闭采集时,要不要同时清除已经采集到的敏感指标数据?", color = palette.text, fontSize = 14.sp, lineHeight = 22.sp)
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
                        val data = env.api.delete<JsonElement>("/health/data", mapOf("source" to clearSource)).asObject
                        context.toast("已清除 ${(data?.int("samples") ?: 0) + (data?.int("sleeps") ?: 0)} 条记录")
                        loadTokens()
                    } catch (e: Exception) {
                        context.toast((e as? ApiError)?.userMessage ?: "保存失败")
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
            message = "吊销「${row.string("name") ?: ""}」后,用它的手机将无法再上报,确定吗?",
            onDismiss = { revokeTarget = null },
            onConfirm = {
                revokeTarget = null
                scope.launch {
                    try {
                        env.api.delete<Unit>("/health/token/${row.long("id")}")
                        if (row.long("id") == HealthPrefs.autoTokenId(context)) {
                            HealthDataManager.clearAutoSync(context)
                            HealthPrefs.takeAutoTokenId(context)
                            loadNative()
                        }
                        val prefix = row.string("tokenPrefix")
                        if (!prefix.isNullOrBlank() && plainToken.startsWith(prefix)) plainToken = ""
                        context.toast("已吊销")
                        loadTokens()
                    } catch (e: Exception) {
                        context.toast((e as? ApiError)?.userMessage ?: "保存失败")
                    }
                }
            },
        )
    }
}

private fun viewLogScope(row: JsonObject): String {
    val base = when (row.string("scope")) {
        "SHARE" -> "分享报表"
        "OVERVIEW" -> "单日概况"
        "SLEEP" -> "睡眠记录"
        "METRIC" -> "指标趋势"
        "EXPORT" -> "导出数据"
        else -> row.string("scope") ?: ""
    }
    val metric = row.string("metric")
    return if (metric.isNullOrBlank()) base else "$base · $metric"
}

private enum class HealthAction { ACCESS, AUTO, MANUAL }

private fun formatEpochMillis(ms: Long): String =
    Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.US))
