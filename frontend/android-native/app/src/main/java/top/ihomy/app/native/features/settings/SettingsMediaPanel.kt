package top.ihomy.app.nativeclient.features.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpConfirmDialog
import top.ihomy.app.nativeclient.core.design.EpField
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.EpTag
import top.ihomy.app.nativeclient.core.design.EpTagKind
import top.ihomy.app.nativeclient.core.design.IhomySwitch
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.net.ApiError

@Composable
internal fun SettingsMediaPanel() {
    val env = LocalEnvironment.current
    val context = LocalContext.current
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val user = env.session.currentUserSnapshot()
    val canManage = user?.permissions?.contains("storage:manage") == true

    var mineEngineReady by remember { mutableStateOf(false) }
    var mineConfigured by remember { mutableStateOf(false) }
    var mineUsable by remember { mutableStateOf(false) }
    var mineUsername by remember { mutableStateOf("") }
    var mineMessage by remember { mutableStateOf<String?>(null) }
    var mineFormUsername by remember { mutableStateOf("") }
    var mineFormPassword by remember { mutableStateOf("") }
    var mineSaving by remember { mutableStateOf(false) }

    var cfgConfigured by remember { mutableStateOf(false) }
    var cfgEnabled by remember { mutableStateOf(true) }
    var cfgHasPassword by remember { mutableStateOf(false) }
    var cfgLastConnectedAt by remember { mutableStateOf<String?>(null) }
    var formServerType by remember { mutableStateOf("JELLYFIN") }
    var formServerUrl by remember { mutableStateOf("") }
    var formPublicUrl by remember { mutableStateOf("") }
    var formUsername by remember { mutableStateOf("") }
    var formPassword by remember { mutableStateOf("") }
    var formEnabled by remember { mutableStateOf(true) }

    var statusConnected by remember { mutableStateOf(false) }
    var statusLibraries by remember { mutableStateOf<List<String>>(emptyList()) }
    var statusMovies by remember { mutableStateOf(0) }
    var statusSeries by remember { mutableStateOf(0) }
    var statusEpisodes by remember { mutableStateOf(0) }
    var loading by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var confirmRemoveConfig by remember { mutableStateOf(false) }
    var confirmRemoveMine by remember { mutableStateOf(false) }

    suspend fun loadMedia() {
        loading = true
        try {
            val mine = runCatching { env.api.get<JsonElement>("/media/my-account").asObject }.getOrNull()
            if (mine != null) {
                mineConfigured = mine.bool("configured")
                mineUsable = mine.bool("usable")
                mineEngineReady = mine.bool("engineReady")
                mineUsername = mine.string("username") ?: ""
                mineMessage = mine.string("message")
                if (mineFormUsername.isBlank()) mineFormUsername = mineUsername
            }
            if (canManage) {
                val cfg = runCatching { env.api.get<JsonElement>("/media/config").asObject }.getOrNull()
                if (cfg != null) {
                    cfgConfigured = cfg.bool("configured")
                    cfgHasPassword = cfg.bool("hasPassword")
                    cfgEnabled = cfg.bool("enabled", true)
                    cfgLastConnectedAt = cfg.string("lastConnectedAt")
                    formServerType = cfg.string("serverType") ?: "JELLYFIN"
                    formServerUrl = cfg.string("serverUrl") ?: ""
                    formPublicUrl = cfg.string("publicUrl") ?: ""
                    formUsername = cfg.string("username") ?: ""
                    formPassword = ""
                    formEnabled = cfg.bool("enabled", true)
                }
                val status = runCatching { env.api.get<JsonElement>("/media/status").asObject }.getOrNull()
                if (status != null) {
                    statusConnected = status.bool("connected")
                    statusLibraries = status.objects("libraries").mapNotNull { it.string("name") }
                    val counts = status["counts"]?.asObject
                    statusMovies = counts?.int("movies") ?: 0
                    statusSeries = counts?.int("series") ?: 0
                    statusEpisodes = counts?.int("episodes") ?: 0
                }
            }
        } finally {
            loading = false
        }
    }

    LaunchedEffect(user?.id) { loadMedia() }

    val insecure = AppConfig.apiBase.startsWith("https://", ignoreCase = true) &&
        listOf(formServerUrl, formPublicUrl).any { it.trim().startsWith("http://", ignoreCase = true) }

    Column(Modifier.fillMaxWidth()) {
        if (mineEngineReady) {
            SettingsCard(title = "我的播放档案") {
                HintText("每位家人各用一个账号，「继续观看」互不打扰。")
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    EpTag(
                        if (!mineConfigured) "未设置" else if (mineUsable) "使用中" else "连接失败",
                        if (!mineConfigured) EpTagKind.Info else if (mineUsable) EpTagKind.Success else EpTagKind.Warning,
                    )
                    if (mineConfigured) Text(mineUsername, color = palette.text2, fontSize = 12.sp)
                    mineMessage?.takeIf { it.isNotBlank() }?.let { Text(it, color = palette.text2, fontSize = 12.sp) }
                }
                Spacer(Modifier.height(10.dp))
                EpField(label = "我的账号") {
                    EpInput(value = mineFormUsername, onValueChange = { mineFormUsername = it })
                }
                EpField(label = "密码") {
                    EpInput(
                        value = mineFormPassword,
                        onValueChange = { mineFormPassword = it },
                        placeholder = if (mineConfigured) "留空表示不修改" else "该账号没有密码就留空",
                        password = true,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    EpButton(
                        text = "保存",
                        onClick = {
                            if (mineFormUsername.isBlank()) {
                                context.toast("请填写账号")
                            } else if (!mineSaving) {
                                mineSaving = true
                                scope.launch {
                                    try {
                                        val r = env.api.put<JsonElement, JsonElement>(
                                            "/media/my-account",
                                            buildJsonObject {
                                                put("username", mineFormUsername)
                                                put("password", mineFormPassword)
                                            },
                                        ).asObject
                                        if (r?.bool("usable") == true) context.toast("已保存,之后用这个账号记录观看进度")
                                        else context.toast(r?.string("message")?.ifBlank { null } ?: "已保存,但这个账号连不上,先按家人共用进度播放")
                                        mineFormPassword = ""
                                        loadMedia()
                                    } catch (e: Exception) {
                                        context.toast((e as? ApiError)?.userMessage ?: "保存失败")
                                    } finally {
                                        mineSaving = false
                                    }
                                }
                            }
                        },
                        kind = EpButtonKind.Primary,
                        loading = mineSaving,
                    )
                    if (mineConfigured) {
                        EpButton(text = "清除我的档案", onClick = { confirmRemoveMine = true }, kind = EpButtonKind.Danger, plain = true)
                    }
                }
            }
        } else if (!canManage) {
            SettingsCard {
                HintText("引擎由家长配置；这里可以设置你自己的播放档案。")
            }
        }

        if (canManage) {
            SettingsCard(title = "放映厅引擎") {
                HintText("填好服务器地址与账号后，家里的影片就会出现在放映厅。")
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val statusText = when {
                        !cfgConfigured -> "未配置"
                        !cfgEnabled -> "已停用"
                        statusConnected -> "已连接"
                        else -> "连接失败"
                    }
                    val statusKind = when {
                        !cfgConfigured || !cfgEnabled -> EpTagKind.Info
                        statusConnected -> EpTagKind.Success
                        else -> EpTagKind.Warning
                    }
                    EpTag(statusText, statusKind)
                    if (!cfgLastConnectedAt.isNullOrBlank()) {
                        Text("最近连接：${formatDateTime(cfgLastConnectedAt)}", color = palette.text2, fontSize = 12.sp)
                    }
                    if (statusConnected) {
                        Text("影片 $statusMovies 部 · 剧集 $statusSeries 部 · 分集 $statusEpisodes 集", color = palette.text2, fontSize = 12.sp)
                    }
                }
                if (statusConnected && statusLibraries.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        statusLibraries.forEach { lib -> EpTag(lib, EpTagKind.Info) }
                    }
                }
                Spacer(Modifier.height(12.dp))
                EpField(label = "引擎类型") {
                    SettingsSelect(
                        value = formServerType,
                        options = listOf("JELLYFIN" to "Jellyfin", "EMBY" to "Emby"),
                        onSelect = { formServerType = it },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                EpField(label = "服务器地址") {
                    Column {
                        EpInput(value = formServerUrl, onValueChange = { formServerUrl = it }, placeholder = "http://192.168.1.10:8096")
                        Spacer(Modifier.height(4.dp))
                        HintText("家里能访问到的地址,例如 http://192.168.1.10:8096")
                    }
                }
                EpField(label = "播放地址") {
                    Column {
                        EpInput(value = formPublicUrl, onValueChange = { formPublicUrl = it }, placeholder = "http://192.168.1.10:8096")
                        Spacer(Modifier.height(4.dp))
                        HintText("手机/平板不在家里时用的地址;留空则与上面的地址相同")
                    }
                }
                if (insecure) {
                    Spacer(Modifier.height(8.dp))
                    NoticeWarn("你现在用 HTTPS 打开本站,填 HTTP 地址的作品会播不出来(浏览器会拦下这类请求)。请改用 HTTPS 地址,或让媒体服务器也走同一站点的加密入口。")
                    Spacer(Modifier.height(8.dp))
                }
                EpField(label = "账号") {
                    EpInput(value = formUsername, onValueChange = { formUsername = it })
                }
                EpField(label = "密码") {
                    EpInput(
                        value = formPassword,
                        onValueChange = { formPassword = it },
                        placeholder = if (cfgHasPassword) "留空表示不修改" else "",
                        password = true,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    IhomySwitch(checked = formEnabled, onCheckedChange = { formEnabled = it })
                    Text("启用放映厅", color = palette.text, fontSize = 14.sp)
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    EpButton(
                        text = "保存",
                        onClick = {
                            when {
                                formServerUrl.isBlank() -> context.toast("请填写服务器地址")
                                formUsername.isBlank() -> context.toast("请填写账号")
                                !cfgConfigured && formPassword.isBlank() -> context.toast("请填写密码")
                                saving -> Unit
                                else -> {
                                    saving = true
                                    scope.launch {
                                        try {
                                            val r = env.api.put<JsonElement, JsonElement>(
                                                "/media/config",
                                                buildJsonObject {
                                                    put("serverType", formServerType)
                                                    put("serverUrl", formServerUrl)
                                                    put("publicUrl", formPublicUrl)
                                                    put("username", formUsername)
                                                    put("password", formPassword)
                                                    put("enabled", formEnabled)
                                                },
                                            ).asObject
                                            context.toast(if (r?.bool("connected") == true) "已保存并连接成功" else "已保存,但暂时连不上,请检查地址与账号")
                                            loadMedia()
                                        } catch (e: Exception) {
                                            context.toast((e as? ApiError)?.userMessage ?: "保存失败")
                                        } finally {
                                            saving = false
                                        }
                                    }
                                }
                            }
                        },
                        kind = EpButtonKind.Primary,
                        loading = saving,
                    )
                    EpButton(
                        text = "测试连接",
                        onClick = {
                            if (testing) return@EpButton
                            testing = true
                            scope.launch {
                                try {
                                    val r = env.api.post<JsonElement, JsonElement>(
                                        "/media/test",
                                        buildJsonObject {
                                            put("serverType", formServerType)
                                            put("serverUrl", formServerUrl)
                                            put("publicUrl", formPublicUrl)
                                            put("username", formUsername)
                                            put("password", formPassword)
                                            put("enabled", formEnabled)
                                        },
                                    ).asObject
                                    if (r?.bool("ok") == true) {
                                        context.toast("连接成功：${r.string("serverName") ?: ""} ${r.string("version") ?: ""}")
                                    } else {
                                        context.toast(r?.string("message")?.ifBlank { null } ?: "连接失败")
                                    }
                                } catch (e: Exception) {
                                    context.toast((e as? ApiError)?.userMessage ?: "连接失败")
                                } finally {
                                    testing = false
                                }
                            }
                        },
                        loading = testing,
                    )
                    if (cfgConfigured) {
                        EpButton(text = "移除配置", onClick = { confirmRemoveConfig = true }, kind = EpButtonKind.Danger, plain = true)
                    }
                }
            }
        }
    }

    if (confirmRemoveConfig) {
        EpConfirmDialog(
            title = "提示",
            message = "确认移除放映厅配置？媒体服务器上的影片不受影响,只是 ihomy 不再连接它。",
            onDismiss = { confirmRemoveConfig = false },
            onConfirm = {
                confirmRemoveConfig = false
                scope.launch {
                    try {
                        env.api.delete<JsonElement>("/media/config")
                        context.toast("已删除")
                        loadMedia()
                    } catch (e: Exception) {
                        context.toast((e as? ApiError)?.userMessage ?: "删除失败")
                    }
                }
            },
        )
    }

    if (confirmRemoveMine) {
        EpConfirmDialog(
            title = "提示",
            message = "确认清除我的播放档案?之后会回到与家人共用一份观看进度。",
            onDismiss = { confirmRemoveMine = false },
            onConfirm = {
                confirmRemoveMine = false
                scope.launch {
                    try {
                        env.api.delete<JsonElement>("/media/my-account")
                        context.toast("已删除")
                        mineFormPassword = ""
                        loadMedia()
                    } catch (e: Exception) {
                        context.toast((e as? ApiError)?.userMessage ?: "删除失败")
                    }
                }
            },
        )
    }
}

@Composable
private fun NoticeWarn(text: String) {
    val palette = LocalPalette.current
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(10.dp)
    androidx.compose.foundation.layout.Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.warning.copy(alpha = 0.12f))
            .border(1.dp, palette.warning.copy(alpha = 0.3f), shape)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(text, color = palette.warning, fontSize = 12.sp, lineHeight = 18.sp)
    }
}
