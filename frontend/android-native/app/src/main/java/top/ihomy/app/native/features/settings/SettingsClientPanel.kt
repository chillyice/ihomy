package top.ihomy.app.nativeclient.features.settings

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpConfirmDialog
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.EpTag
import top.ihomy.app.nativeclient.core.design.EpTagKind
import top.ihomy.app.nativeclient.core.design.IhomySwitch
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.features.schedule.deviceCalendarEnabled
import top.ihomy.app.nativeclient.features.schedule.setDeviceCalendarEnabled
import top.ihomy.app.nativeclient.platform.AppUpdateManager
import top.ihomy.app.nativeclient.platform.BiometricPromptManager
import top.ihomy.app.nativeclient.platform.CalendarExportItem
import top.ihomy.app.nativeclient.platform.CalendarSyncManager
import top.ihomy.app.nativeclient.platform.DiagnosticsManager
import top.ihomy.app.nativeclient.platform.HapticsManager
import top.ihomy.app.nativeclient.platform.LocalPrefs
import top.ihomy.app.nativeclient.platform.PhotoBackupFolder
import top.ihomy.app.nativeclient.platform.PhotoBackupManager
import top.ihomy.app.nativeclient.platform.PhotoBackupOutcome
import top.ihomy.app.nativeclient.platform.UpdateCheckResult
import top.ihomy.app.nativeclient.platform.UpdaterManager
import top.ihomy.app.nativeclient.platform.WidgetBridge
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private data class ClientCacheGroup(val group: String, val bytes: Long)
private data class CalendarLastExport(val at: Long, val inserted: Int)

private val GAME_ASSET_NAME = Regex("^([a-z0-9-]+)_[a-f0-9]{24}\\.[a-z0-9]+$")
private val CALENDAR_LAST_JSON = Json { ignoreUnknownKeys = true }

private fun clientFormatBytes(bytes: Long): String {
    val value = bytes.coerceAtLeast(0L)
    if (value < 1024L) return "$value B"
    val kb = value / 1024.0
    if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024) return String.format(Locale.US, "%.1f MB", mb)
    return String.format(Locale.US, "%.2f GB", mb / 1024.0)
}

private fun clientFormatTime(at: Long): String {
    if (at <= 0L) return ""
    return Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.US))
}

private fun cacheGroupName(group: String): String = when (group) {
    "poker" -> "扑克牌面"
    "emulator" -> "模拟器资源"
    "other" -> "其他游戏资源"
    "arrow-escape" -> "箭矢逃脱"
    "garden" -> "家圃时光"
    "bubble" -> "泡泡龙"
    "space-cadet" -> "三维弹球·太空军校生"
    "trex" -> "小恐龙快跑"
    "homestead" -> "瓦舍炊烟"
    "huarong" -> "华容道"
    "mahjong" -> "麻将"
    "petlink" -> "宠物连连看-ihomy版"
    else -> group
}

private fun scanGameCache(context: Context): List<ClientCacheGroup> {
    val dir = File(context.cacheDir, "ihomy-game-assets")
    if (!dir.isDirectory) return emptyList()
    val groups = mutableMapOf<String, Long>()
    dir.listFiles()?.forEach { file ->
        if (!file.isFile) return@forEach
        val match = GAME_ASSET_NAME.matchEntire(file.name) ?: return@forEach
        val group = match.groupValues[1]
        groups[group] = (groups[group] ?: 0L) + file.length()
    }
    return groups.map { ClientCacheGroup(it.key, it.value) }.sortedByDescending { it.bytes }
}

private fun clearGameCache(context: Context, selected: Set<String>): Boolean {
    val dir = File(context.cacheDir, "ihomy-game-assets")
    if (!dir.isDirectory) return true
    var ok = true
    dir.listFiles()?.forEach { file ->
        if (!file.isFile) return@forEach
        val match = GAME_ASSET_NAME.matchEntire(file.name) ?: return@forEach
        if (match.groupValues[1] in selected) {
            if (!runCatching { file.delete() }.getOrDefault(false)) ok = false
        }
    }
    return ok
}

private fun readCalendarLast(context: Context): CalendarLastExport? {
    val raw = LocalPrefs.calendarLastExport(context) ?: return null
    return try {
        val obj = CALENDAR_LAST_JSON.parseToJsonElement(raw).jsonObject
        val at = obj["at"]?.let { (it as? JsonPrimitive)?.longOrNull } ?: return null
        val inserted = (obj["inserted"] as? JsonPrimitive)?.longOrNull?.toInt() ?: 0
        CalendarLastExport(at, inserted)
    } catch (_: Exception) {
        null
    }
}

private fun calendarKindLabel(kind: String): String = when (kind) {
    "REMINDER" -> "提醒"
    "ANNIVERSARY" -> "纪念日"
    "PLAN" -> "计划"
    "LOAN" -> "还款日"
    "FINANCE" -> "理财到期"
    else -> ""
}

private fun buildCalendarItems(data: JsonObject): List<CalendarExportItem> {
    val timeZone = data["timeZone"]?.let { (it as? JsonPrimitive)?.content } ?: ""
    val items = data["items"] as? kotlinx.serialization.json.JsonArray ?: return emptyList()
    val allowed = setOf("REMINDER", "ANNIVERSARY", "PLAN", "LOAN", "FINANCE")
    val seen = mutableSetOf<String>()
    val out = mutableListOf<CalendarExportItem>()
    for (el in items) {
        val obj = el as? JsonObject ?: continue
        val key = (obj["key"] as? JsonPrimitive)?.content.orEmpty()
        if (key.isBlank()) continue
        val done = (obj["done"] as? JsonPrimitive)?.booleanOrNull == true
        if (done) continue
        val kind = (obj["kind"] as? JsonPrimitive)?.content.orEmpty()
        if (kind !in allowed) continue
        if (!seen.add(key)) continue
        val repeat = (obj["repeat"] as? JsonPrimitive)?.content.orEmpty()
        val descParts = mutableListOf("来自 ihomy")
        calendarKindLabel(kind).takeIf { it.isNotEmpty() }?.let { descParts.add(it) }
        if (repeat.isNotEmpty() && repeat != "NONE") descParts.add("循环")
        val rawLink = (obj["link"] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }
            ?: if (kind == "ANNIVERSARY") "/anniversary" else "/plan?date=" + ((obj["date"] as? JsonPrimitive)?.content.orEmpty())
        out.add(
            CalendarExportItem(
                key = key,
                title = (obj["title"] as? JsonPrimitive)?.content.orEmpty(),
                description = descParts.joinToString(" · "),
                date = (obj["date"] as? JsonPrimitive)?.content.orEmpty(),
                time = (obj["time"] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() },
                timeZone = (obj["timeZone"] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() } ?: timeZone,
                link = "ihomy://" + rawLink.replace(Regex("^/+"), ""),
            ),
        )
    }
    return out
}

private fun photoOutcomeText(out: PhotoBackupOutcome): String? = when (out.reason) {
    "idle" -> null
    "permission" -> null
    "network" -> "当前不是 Wi-Fi，按你的设置没有开始。想用移动网络备份，先把「仅 Wi-Fi」关掉。"
    "charging" -> "当前没有在充电，按你的设置没有开始。想现在备份，先把「仅充电时」关掉。"
    "error" -> "这次没有传完（已新增 ${PhotoBackupManager.state.value.created} 张），检查网络后再试一次"
    else -> if (PhotoBackupManager.state.value.phase == "stopped") {
        "已停止：本次新增 ${out.created} 张，下次会接着传"
    } else {
        "备份完成：新增 ${out.created} 张，跳过 ${out.skipped} 张"
    }
}

@Composable
private fun ClientCheck(checked: Boolean) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(4.dp)
    Box(
        modifier = Modifier
            .size(17.dp)
            .clip(shape)
            .background(if (checked) palette.brand else palette.card)
            .border(1.dp, if (checked) palette.brand else palette.border, shape),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) {
            Text("✓", color = palette.brandText, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
internal fun SettingsClientPanel() {
    val env = LocalEnvironment.current
    val context = LocalContext.current
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()

    // ---------- 应用与更新 ----------
    var appVersion by remember {
        mutableStateOf(
            UpdaterManager.currentVersion(context).let { raw ->
                if (Regex("^\\d+\\.\\d+$").matches(raw)) "V$raw" else raw.ifBlank { AppConfig.appVersion }
            },
        )
    }
    val pageVersion = AppConfig.appVersion
    val updateState by AppUpdateManager.state.collectAsState()
    var updateTarget by remember { mutableStateOf<UpdateCheckResult?>(null) }
    var updateChecking by remember { mutableStateOf(false) }
    var updateLatest by remember { mutableStateOf(false) }
    var updateErrorStatus by remember { mutableStateOf<String?>(null) }
    var autoUpdate by remember { mutableStateOf(UpdaterManager.autoUpdateEnabled(context)) }

    val updateBusy = updateChecking || updateState.visible && updateState.phase == "downloading"
    val canDownloadUpdate = updateTarget != null && updateTarget?.kind != "none" && updateTarget?.kind != "error"
    val updateButtonText = if (canDownloadUpdate) "下载更新" else "检查更新"
    val updateStatusText = when {
        updateErrorStatus != null -> updateErrorStatus!!
        updateState.visible && updateState.phase == "available" && updateState.downloaded -> "更新已下载，重新打开应用后生效。"
        updateState.visible && updateState.phase in setOf("available", "downloading", "installer", "permission") && updateState.version.isNotBlank() ->
            "发现新版本 ${updateState.version}，点击下载安装包。"
        updateLatest -> "当前已是最新版本。"
        else -> "有新内容时优先热更新，热更新满足不了再下载安装包。"
    }

    fun refreshVersion() {
        val raw = UpdaterManager.currentVersion(context)
        if (raw.isNotBlank()) appVersion = if (Regex("^\\d+\\.\\d+$").matches(raw)) "V$raw" else raw
    }

    // ---------- 游戏缓存 ----------
    var cacheEntries by remember { mutableStateOf<List<ClientCacheGroup>>(emptyList()) }
    var cacheSelected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var cacheLoading by remember { mutableStateOf(true) }
    var cacheFailed by remember { mutableStateOf(false) }
    var cacheClearing by remember { mutableStateOf(false) }
    var showCacheConfirm by remember { mutableStateOf(false) }

    fun loadCache() {
        cacheLoading = true
        cacheFailed = false
        try {
            cacheEntries = scanGameCache(context)
            cacheSelected = cacheSelected.filter { id -> cacheEntries.any { it.group == id } }.toSet()
        } catch (_: Exception) {
            cacheFailed = true
        } finally {
            cacheLoading = false
        }
    }

    // ---------- 提醒 ----------
    var unreadNotify by remember { mutableStateOf(WidgetBridge.unreadNotifyEnabled(context)) }
    var dailyWeather by remember { mutableStateOf(WidgetBridge.dailyWeatherEnabled(context)) }
    var dailyWeatherMinute by remember { mutableStateOf(WidgetBridge.dailyWeatherMinute(context)) }
    var calendarGranted by remember { mutableStateOf(false) }
    var calendarCount by remember { mutableStateOf(0) }
    var calendarBusy by remember { mutableStateOf(false) }
    var calendarLast by remember { mutableStateOf<CalendarLastExport?>(readCalendarLast(context)) }
    var deviceCalendar by remember { mutableStateOf(deviceCalendarEnabled(context)) }
    var showCalendarPermission by remember { mutableStateOf(false) }
    var pendingDeviceCalendarEnable by remember { mutableStateOf(false) }
    var timeMenuOpen by remember { mutableStateOf(false) }

    fun refreshCalendar() {
        val st = CalendarSyncManager.status(context)
        calendarGranted = st.granted
        calendarCount = if (st.granted) st.count else 0
        calendarLast = readCalendarLast(context)
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) {
            context.toast("通知权限未开启，后台提醒不会显示：请到系统设置里允许 ihomy 发送通知。")
        }
    }
    val dailyWeatherPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) {
            context.toast("系统还没允许 ihomy 发通知，请先在系统设置里打开通知权限")
        }
    }
    // 权限回调里不能直接挂起，用独立开关触发导出
    var exportSignal by remember { mutableStateOf(0) }
    val calendarPermissionLauncher2 = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        val ok = (result[Manifest.permission.READ_CALENDAR] == true) && (result[Manifest.permission.WRITE_CALENDAR] == true)
        refreshCalendar()
        if (pendingDeviceCalendarEnable) {
            pendingDeviceCalendarEnable = false
            if (!ok) {
                deviceCalendar = false
                setDeviceCalendarEnabled(context, false)
                context.toast("没有拿到日历权限，暂时不能显示手机日历")
            } else {
                setDeviceCalendarEnabled(context, true)
                context.toast("已更新，日程页会按新设置显示")
            }
            return@rememberLauncherForActivityResult
        }
        if (ok) exportSignal++ else showCalendarPermission = true
    }

    // ---------- 相册备份 ----------
    val pbState by PhotoBackupManager.state.collectAsState()
    var backupOn by remember(env.session.sessionGeneration) { mutableStateOf(PhotoBackupManager.enabled(context)) }
    var backupWifi by remember { mutableStateOf(PhotoBackupManager.wifiOnly(context)) }
    var backupCharge by remember { mutableStateOf(PhotoBackupManager.chargeOnly(context)) }
    var backupPending by remember { mutableStateOf(0) }
    var backupBusy by remember { mutableStateOf(false) }
    var backupLast by remember { mutableStateOf(PhotoBackupManager.last(context)) }
    var excludeFolders by remember { mutableStateOf(PhotoBackupManager.excludedFolders(context)) }
    var confirmAuto by remember(env.session.sessionGeneration) { mutableStateOf(false) }
    var showFullBackupConfirm by remember { mutableStateOf(false) }
    var showFolderDialog by remember { mutableStateOf(false) }
    var folderLoading by remember { mutableStateOf(false) }
    var folderList by remember { mutableStateOf<List<PhotoBackupFolder>>(emptyList()) }
    var folderSelected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var folderError by remember { mutableStateOf("") }
    var pendingBackupFull by remember { mutableStateOf(false) }

    fun refreshBackupPending() {
        scope.launch {
            backupPending = withContext(Dispatchers.IO) { runCatching { PhotoBackupManager.pending(context) }.getOrDefault(0) }
        }
    }

    fun refreshBackupAll() {
        backupOn = PhotoBackupManager.enabled(context)
        backupWifi = PhotoBackupManager.wifiOnly(context)
        backupCharge = PhotoBackupManager.chargeOnly(context)
        backupLast = PhotoBackupManager.last(context)
        excludeFolders = PhotoBackupManager.excludedFolders(context)
        refreshBackupPending()
    }

    fun runBackup(full: Boolean) {
        if (backupBusy) return
        scope.launch {
            backupBusy = true
            val out = try {
                PhotoBackupManager.run(context, full)
            } catch (_: Exception) {
                PhotoBackupOutcome(reason = "error")
            }
            if (out.reason == "permission") {
                // 缺权限时拉起系统权限请求，结果回来后用户可再点一次；此处按 Web 文案提示
                context.toast("需要允许读取手机照片，才能把照片备份到家庭相册。")
            } else {
                photoOutcomeText(out)?.let { message ->
                    if (out.reason == "network" || out.reason == "charging" || out.reason == "error" || out.reason.isNotBlank()) {
                        context.toast(message)
                    } else if (pbState.phase == "stopped") {
                        context.toast(message)
                    } else {
                        context.toast(message)
                    }
                }
            }
            backupBusy = false
            refreshBackupAll()
        }
    }

    val photoPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        val granted = PhotoBackupManager.hasPhotoAccess(context) || result.values.any { it }
        refreshBackupPending()
        if (!granted) {
            context.toast("需要允许读取手机照片，才能把照片备份到家庭相册。")
        } else if (pendingBackupFull) {
            pendingBackupFull = false
            runBackup(full = true)
        } else {
            runBackup(full = false)
        }
    }
    val folderPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (!PhotoBackupManager.hasPhotoAccess(context) && result.values.none { it }) {
            folderError = "还没有授权读取照片，请在系统设置里允许 ihomy 访问照片后重试"
            folderList = emptyList()
            folderLoading = false
        } else {
            scope.launch {
                val list = withContext(Dispatchers.IO) { runCatching { PhotoBackupManager.folders(context) }.getOrElse { emptyList() } }
                folderList = list
                folderLoading = false
                if (list.isEmpty()) folderError = "没有读到可选择的相册目录"
            }
        }
    }

    // ---------- 安全与诊断 ----------
    val bioAvailable = remember { BiometricPromptManager.available(context).available }
    var vaultLock by remember { mutableStateOf(LocalPrefs.vaultLockEnabled(context)) }
    var appLockOn by remember { mutableStateOf(LocalPrefs.appLockEnabled(context)) }
    var hapticsOn by remember { mutableStateOf(LocalPrefs.hapticsEnabled(context)) }
    var diagBusy by remember { mutableStateOf(false) }
    var diagCrashes by remember { mutableStateOf(0) }
    var diagErrors by remember { mutableStateOf(0) }
    var showClearDiagConfirm by remember { mutableStateOf(false) }

    fun loadDiagnostics() {
        diagCrashes = runCatching { DiagnosticsManager.crashes(context).size }.getOrDefault(0)
        diagErrors = runCatching { DiagnosticsManager.frontErrorCount(context) }.getOrDefault(0)
    }

    fun doExportCalendar() {
        if (calendarBusy) return
        if (!env.session.isLoggedIn) {
            context.toast("登录后才能导出提醒")
            return
        }
        calendarBusy = true
        scope.launch {
            try {
                if (!CalendarSyncManager.granted(context)) {
                    showCalendarPermission = true
                    return@launch
                }
                val from = LocalDate.now()
                val to = from.plusDays(89)
                val data = env.api.get<JsonObject>(
                    "/schedule/occurrences",
                    mapOf("from" to from.toString(), "to" to to.toString()),
                )
                val items = buildCalendarItems(data)
                val truncated = (data["truncated"] as? JsonPrimitive)?.booleanOrNull == true
                val result = withContext(Dispatchers.IO) {
                    CalendarSyncManager.export(context, "ihomy 提醒", items)
                }
                LocalPrefs.setCalendarLastExport(
                    context,
                    buildJsonObject {
                        put("at", System.currentTimeMillis())
                        put("inserted", result.inserted)
                        put("days", 90)
                        put("truncated", truncated)
                    }.toString(),
                )
                refreshCalendar()
                context.toast("已写入 ${result.inserted} 条到系统日历")
                if (truncated) context.toast("日程太多，本次只导出了前 500 条，稍后可以再导一次")
            } catch (e: SecurityException) {
                showCalendarPermission = true
            } catch (_: Exception) {
                context.toast("操作没有成功，请稍后再试")
            } finally {
                calendarBusy = false
            }
        }
    }

    LaunchedEffect(exportSignal) {
        if (exportSignal > 0) doExportCalendar()
    }

    LaunchedEffect(Unit) {
        loadCache()
        refreshCalendar()
        refreshBackupPending()
        loadDiagnostics()
        appVersion = UpdaterManager.currentVersion(context).let { raw ->
            if (Regex("^\\d+\\.\\d+$").matches(raw)) "V$raw" else raw.ifBlank { AppConfig.appVersion }
        }
        if (!bioAvailable) {
            if (LocalPrefs.vaultLockEnabled(context)) LocalPrefs.setVaultLockEnabled(context, false)
            if (LocalPrefs.appLockEnabled(context)) LocalPrefs.setAppLockEnabled(context, false)
            vaultLock = false
            appLockOn = false
        }
    }

    LaunchedEffect(pbState.running, pbState.phase, pbState.lastAt) {
        if (!pbState.running) {
            backupLast = PhotoBackupManager.last(context)
            refreshBackupPending()
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        // ---------- 应用与更新 ----------
        SettingsCard(title = "应用与更新") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("应用安装包", color = palette.text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    HintText("客户端版本 $appVersion · 页面版本 $pageVersion")
                    HintText(updateStatusText)
                }
                EpButton(
                    text = updateButtonText,
                    onClick = {
                        val target = updateTarget
                        if (target != null && target.kind != "none" && target.kind != "error") {
                            val ok = AppUpdateManager.beginDownload(context, target)
                            if (!ok) {
                                context.toast("页面未更新，当前版本仍可用。")
                                return@EpButton
                            }
                            refreshVersion()
                            return@EpButton
                        }
                        if (updateChecking) return@EpButton
                        updateChecking = true
                        updateErrorStatus = null
                        updateLatest = false
                        scope.launch {
                            val res = runCatching { AppUpdateManager.manualCheck(context) }.getOrNull()
                            updateChecking = false
                            if (res == null || !res.ok || res.kind == "error" || res.kind == "unknown") {
                                updateTarget = null
                                updateErrorStatus = "检查失败，请确认网络后重试。"
                                context.toast("检查更新失败，请稍后再试")
                            } else if (res.kind == "none") {
                                updateTarget = null
                                updateLatest = true
                                context.toast("当前已是最新版本。")
                            } else {
                                updateTarget = res
                                updateErrorStatus = null
                                context.toast("发现新版本 ${res.latest}，点击下载安装包。")
                            }
                            refreshVersion()
                        }
                    },
                    kind = EpButtonKind.Primary,
                    plain = true,
                    enabled = !updateBusy,
                    loading = updateBusy,
                )
            }
            SettingsSwitchRow(
                title = "Wi-Fi 自动下载更新",
                checked = autoUpdate,
                onCheckedChange = { checked ->
                    autoUpdate = checked
                    try {
                        UpdaterManager.setAutoUpdate(context, checked)
                        if (checked) {
                            scope.launch { runCatching { AppUpdateManager.autoCheckUpdate(context, force = true) } }
                        }
                    } catch (_: Exception) {
                        autoUpdate = !checked
                        context.toast("操作没有成功，请稍后再试")
                    }
                },
            )
        }

        // ---------- 游戏缓存 ----------
        SettingsCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "游戏缓存",
                    color = palette.text,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                if (!cacheLoading && !cacheFailed) {
                    Text(clientFormatBytes(cacheEntries.sumOf { it.bytes }), color = palette.text2, fontSize = 13.sp)
                }
            }
            Spacer(Modifier.height(8.dp))
            when {
                cacheLoading -> HintText("加载中…")
                cacheFailed -> Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("无法读取游戏缓存。", color = palette.text2, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    EpButton(text = "重试", onClick = { loadCache() })
                }
                cacheEntries.isEmpty() -> HintText("本机暂无游戏缓存。玩游戏时会按需下载资源。")
                else -> {
                    HintText("选择要清理的游戏资源。存档和进度会保留，下次玩时会按需重新下载。")
                    Spacer(Modifier.height(6.dp))
                    cacheEntries.forEach { entry ->
                        val checked = entry.group in cacheSelected
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .epClickable(enabled = !cacheClearing) {
                                    cacheSelected = if (checked) cacheSelected - entry.group else cacheSelected + entry.group
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            ClientCheck(checked)
                            Text(cacheGroupName(entry.group), color = palette.text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                            Text(clientFormatBytes(entry.bytes), color = palette.text2, fontSize = 13.sp)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Box(Modifier.fillMaxWidth().height(1.dp).background(palette.border))
                    Spacer(Modifier.height(8.dp))
                    val allSelected = cacheEntries.isNotEmpty() && cacheSelected.size == cacheEntries.size
                    val selectedBytes = cacheEntries.filter { it.group in cacheSelected }.sumOf { it.bytes }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .epClickable(enabled = !cacheClearing) {
                                    cacheSelected = if (allSelected) emptySet() else cacheEntries.map { it.group }.toSet()
                                }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ClientCheck(allSelected)
                            Text("全选", color = palette.text2, fontSize = 13.sp)
                        }
                        Spacer(Modifier.weight(1f))
                        EpButton(
                            text = if (cacheSelected.isNotEmpty()) "清理 ${clientFormatBytes(selectedBytes)}" else "清理缓存",
                            onClick = { if (cacheSelected.isNotEmpty()) showCacheConfirm = true },
                            kind = EpButtonKind.Primary,
                            plain = true,
                            enabled = cacheSelected.isNotEmpty() && !cacheClearing,
                            loading = cacheClearing,
                        )
                    }
                }
            }
        }

        // ---------- 提醒 ----------
        SettingsCard(title = "提醒") {
            SettingsSwitchRow(
                title = "后台消息提醒",
                checked = unreadNotify,
                onCheckedChange = { checked ->
                    unreadNotify = checked
                    WidgetBridge.setUnreadNotify(context, checked, env.session.isLoggedIn)
                    if (checked && Build.VERSION.SDK_INT >= 33 &&
                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    ) {
                        runCatching { notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
                    }
                },
            )

            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("每日天气", color = palette.text, fontSize = 14.sp, lineHeight = 20.sp)
                        Text(
                            "每天在设定时间推送当天天气和一句出行建议，不弹横幅也不响铃。",
                            color = palette.text2,
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                        )
                    }
                    IhomySwitch(checked = dailyWeather, onCheckedChange = { checked ->
                        dailyWeather = checked
                        WidgetBridge.setDailyWeatherEnabled(context, checked)
                        if (checked && Build.VERSION.SDK_INT >= 33 &&
                            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                        ) {
                            runCatching { dailyWeatherPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
                        }
                    })
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(modifier = Modifier.width(110.dp)) {
                        val hh = (dailyWeatherMinute / 60).toString().padStart(2, '0')
                        val mm = (dailyWeatherMinute % 60).toString().padStart(2, '0')
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (palette.isDark) palette.card2 else palette.card)
                                .border(1.dp, palette.border, RoundedCornerShape(8.dp))
                                .epClickable(enabled = dailyWeather) { if (dailyWeather) timeMenuOpen = true }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (dailyWeather) "$hh:$mm" else "推送时间",
                                color = if (dailyWeather) palette.text else palette.text3,
                                fontSize = 13.sp,
                                modifier = Modifier.weight(1f),
                            )
                            Text("▾", color = palette.text2, fontSize = 12.sp)
                        }
                        androidx.compose.material3.DropdownMenu(
                            expanded = timeMenuOpen,
                            onDismissRequest = { timeMenuOpen = false },
                            containerColor = palette.card,
                        ) {
                            for (minute in 0 until 1440 step 30) {
                                val label = "${(minute / 60).toString().padStart(2, '0')}:${(minute % 60).toString().padStart(2, '0')}"
                                androidx.compose.material3.DropdownMenuItem(
                                    text = {
                                        Text(
                                            label,
                                            color = if (minute == dailyWeatherMinute) palette.brand else palette.text,
                                            fontSize = 13.sp,
                                        )
                                    },
                                    onClick = {
                                        timeMenuOpen = false
                                        if (WidgetBridge.setDailyWeatherMinute(context, minute)) {
                                            dailyWeatherMinute = minute
                                        }
                                    },
                                )
                            }
                        }
                    }
                    EpButton(
                        text = "发一条预览",
                        onClick = {
                            when (WidgetBridge.previewDailyWeather(context)) {
                                "permission" -> context.toast("系统还没允许 ihomy 发通知，请先在系统设置里打开通知权限")
                                "network" -> context.toast("当前没有网络，等联网后再试")
                                "ok" -> context.toast("预览已发出，稍后看通知栏")
                                else -> context.toast("操作没有成功，请稍后再试")
                            }
                        },
                        kind = EpButtonKind.Default,
                        plain = true,
                        enabled = dailyWeather,
                    )
                }
            }

            // 导出到系统日历
            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("导出到系统日历", color = palette.text, fontSize = 14.sp, lineHeight = 20.sp)
                    EpTag(
                        text = if (calendarGranted) "已授权" else "未授权",
                        kind = if (calendarGranted) EpTagKind.Success else EpTagKind.Default,
                    )
                }
                Text("写进手机系统日历，应用被清掉也能准点响。", color = palette.text2, fontSize = 12.sp, lineHeight = 18.sp)
                val lastText = calendarLast?.let { "上次导出：${clientFormatTime(it.at)} · ${it.inserted} 条" } ?: "上次导出：还没有导出过"
                HintText("日历里现有 $calendarCount 条 ihomy 事项 · $lastText")
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    EpButton(
                        text = "导出未来 90 天",
                        onClick = {
                            if (calendarBusy) return@EpButton
                            if (!env.session.isLoggedIn) {
                                context.toast("登录后才能导出提醒")
                                return@EpButton
                            }
                            if (!CalendarSyncManager.granted(context)) {
                                runCatching {
                                    calendarPermissionLauncher2.launch(
                                        arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR),
                                    )
                                }.onFailure { showCalendarPermission = true }
                            } else {
                                doExportCalendar()
                            }
                        },
                        kind = EpButtonKind.Primary,
                        plain = true,
                        loading = calendarBusy || (calendarBusy && !calendarGranted),
                        enabled = !calendarBusy,
                    )
                    EpButton(
                        text = "清空已导出",
                        onClick = {
                            if (calendarBusy) return@EpButton
                            calendarBusy = true
                            scope.launch {
                                try {
                                    if (!CalendarSyncManager.granted(context)) {
                                        showCalendarPermission = true
                                        return@launch
                                    }
                                    val removed = withContext(Dispatchers.IO) { CalendarSyncManager.clear(context) }
                                    LocalPrefs.setCalendarLastExport(context, null)
                                    refreshCalendar()
                                    context.toast("已清空 $removed 条")
                                } catch (_: SecurityException) {
                                    showCalendarPermission = true
                                } catch (_: Exception) {
                                    context.toast("操作没有成功，请稍后再试")
                                } finally {
                                    calendarBusy = false
                                }
                            }
                        },
                        enabled = !calendarBusy && calendarCount > 0,
                    )
                    EpButton(
                        text = "刷新状态",
                        onClick = { refreshCalendar() },
                        kind = EpButtonKind.Default,
                        plain = true,
                        enabled = !calendarBusy,
                    )
                }
            }

            SettingsSwitchRow(
                title = "在日程里显示手机日历",
                checked = deviceCalendar,
                onCheckedChange = { checked ->
                    if (checked) {
                        val hasRead = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
                        if (!hasRead) {
                            pendingDeviceCalendarEnable = true
                            runCatching { calendarPermissionLauncher2.launch(arrayOf(Manifest.permission.READ_CALENDAR)) }
                                .onFailure {
                                    pendingDeviceCalendarEnable = false
                                    deviceCalendar = false
                                    context.toast("没有拿到日历权限，暂时不能显示手机日历")
                                }
                        } else {
                            deviceCalendar = true
                            setDeviceCalendarEnabled(context, true)
                            context.toast("已更新，日程页会按新设置显示")
                        }
                    } else {
                        deviceCalendar = false
                        setDeviceCalendarEnabled(context, false)
                        context.toast("已更新，日程页会按新设置显示")
                    }
                },
            )

            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("通知设置", color = palette.text, fontSize = 14.sp, lineHeight = 20.sp)
                Text("这四类通知各是一条独立通道，可以只关掉其中一类。", color = palette.text2, fontSize = 12.sp, lineHeight = 18.sp)
                HintText("提醒 · 家庭动态 · 每日天气 · 应用更新")
                Spacer(Modifier.height(4.dp))
                EpButton(
                    text = "打开系统通知设置",
                    onClick = {
                        runCatching { WidgetBridge.openNotificationSettings(context) }
                            .onFailure { context.toast("操作没有成功，请稍后再试") }
                    },
                )
            }
        }

        // ---------- 备份与安全 ----------
        SettingsCard(title = "备份与安全") {
            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("相册自动备份", color = palette.text, fontSize = 14.sp, lineHeight = 20.sp)
                    EpTag(text = "待备份 $backupPending 张", kind = EpTagKind.Default)
                    Spacer(Modifier.weight(1f))
                    IhomySwitch(
                        checked = backupOn,
                        onCheckedChange = { checked ->
                            if (checked) confirmAuto = true else {
                                backupOn = false
                                PhotoBackupManager.setEnabled(context, false)
                            }
                        },
                        enabled = !backupBusy,
                    )
                }
                Text("手机里的新照片自动存进家庭相册「手机备份」，只备份最近 90 天。", color = palette.text2, fontSize = 12.sp, lineHeight = 18.sp)
                Text("系统只允许访问部分照片时，只备份这些照片。", color = palette.text2, fontSize = 12.sp, lineHeight = 18.sp)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        IhomySwitch(checked = backupWifi, onCheckedChange = {
                            backupWifi = it
                            PhotoBackupManager.setWifiOnly(context, it)
                        }, enabled = true)
                        Text("仅 Wi-Fi", color = palette.text2, fontSize = 12.sp)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        IhomySwitch(checked = backupCharge, onCheckedChange = {
                            backupCharge = it
                            PhotoBackupManager.setChargeOnly(context, it)
                        }, enabled = true)
                        Text("仅充电时", color = palette.text2, fontSize = 12.sp)
                    }
                }
                val lastAt = backupLast.first.takeIf { it > 0L } ?: pbState.lastAt
                val lastCreated = if (backupLast.first > 0L) backupLast.second else pbState.lastCreated
                HintText(
                    if (lastAt > 0L) "上次备份：${clientFormatTime(lastAt)} 新增 $lastCreated 张"
                    else "上次备份：还没有备份过",
                )
                if (pbState.running) {
                    HintText("正在备份：已处理 ${pbState.scanned} 张")
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    EpButton(
                        text = "立即备份",
                        onClick = {
                            if (backupBusy) return@EpButton
                            if (!PhotoBackupManager.hasPhotoAccess(context)) {
                                pendingBackupFull = false
                                runCatching { photoPermissionLauncher.launch(PhotoBackupManager.requestPermissions()) }
                            } else {
                                runBackup(false)
                            }
                        },
                        kind = EpButtonKind.Primary,
                        plain = true,
                        loading = pbState.running || backupBusy,
                    )
                    EpButton(
                        text = "全部备份",
                        onClick = { showFullBackupConfirm = true },
                        enabled = !pbState.running && !backupBusy,
                    )
                    EpButton(
                        text = "选择不同步的相册",
                        onClick = {
                            showFolderDialog = true
                            folderLoading = true
                            folderError = ""
                            folderSelected = excludeFolders.toSet()
                            folderList = emptyList()
                            if (!PhotoBackupManager.hasPhotoAccess(context)) {
                                runCatching { folderPermissionLauncher.launch(PhotoBackupManager.requestPermissions()) }
                                    .onFailure {
                                        folderLoading = false
                                        folderError = "还没有授权读取照片，请在系统设置里允许 ihomy 访问照片后重试"
                                    }
                            } else {
                                scope.launch {
                                    val list = withContext(Dispatchers.IO) { runCatching { PhotoBackupManager.folders(context) }.getOrElse { emptyList() } }
                                    folderList = list
                                    folderLoading = false
                                    if (list.isEmpty()) folderError = "没有读到可选择的相册目录"
                                }
                            }
                        },
                        enabled = !pbState.running,
                    )
                    if (excludeFolders.isNotEmpty()) {
                        EpTag(text = "已跳过 ${excludeFolders.size} 个目录", kind = EpTagKind.Default)
                    }
                    if (pbState.running) {
                        EpButton(text = "停止", onClick = { PhotoBackupManager.stop() })
                    }
                    EpButton(
                        text = "刷新状态",
                        onClick = { refreshBackupAll() },
                        kind = EpButtonKind.Default,
                        plain = true,
                        enabled = !pbState.running,
                    )
                }
            }
        }

        SettingsCard {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("保险箱指纹解锁", color = palette.text, fontSize = 14.sp, lineHeight = 20.sp)
                        EpTag(
                            text = if (bioAvailable) "本机可用" else "本机不可用",
                            kind = if (bioAvailable) EpTagKind.Success else EpTagKind.Default,
                        )
                    }
                    Text("进入保险箱前验证指纹或人脸，5 分钟内不再重复。", color = palette.text2, fontSize = 12.sp, lineHeight = 18.sp)
                }
                IhomySwitch(
                    checked = vaultLock,
                    onCheckedChange = { checked ->
                        vaultLock = checked
                        LocalPrefs.setVaultLockEnabled(context, checked)
                    },
                    enabled = bioAvailable,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("应用锁", color = palette.text, fontSize = 14.sp, lineHeight = 20.sp)
                        EpTag(
                            text = if (bioAvailable) "本机可用" else "本机不可用",
                            kind = if (bioAvailable) EpTagKind.Success else EpTagKind.Default,
                        )
                    }
                    Text("离开 5 分钟后回来先验证指纹或人脸。", color = palette.text2, fontSize = 12.sp, lineHeight = 18.sp)
                }
                IhomySwitch(
                    checked = appLockOn,
                    onCheckedChange = { checked ->
                        appLockOn = checked
                        LocalPrefs.setAppLockEnabled(context, checked)
                    },
                    enabled = bioAvailable,
                )
            }
        }

        SettingsCard(title = "设备与诊断") {
            SettingsSwitchRow(
                title = "触觉反馈",
                checked = hapticsOn,
                onCheckedChange = { checked ->
                    hapticsOn = checked
                    LocalPrefs.setHapticsEnabled(context, checked)
                    if (checked) HapticsManager.play(context, "tap")
                },
            )
            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("诊断信息", color = palette.text, fontSize = 14.sp, lineHeight = 20.sp)
                Text("崩溃与页面报错只留在本机，可导出后发给开发者。", color = palette.text2, fontSize = 12.sp, lineHeight = 18.sp)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EpTag(text = "崩溃 $diagCrashes 份", kind = if (diagCrashes > 0) EpTagKind.Warning else EpTagKind.Default)
                    EpTag(text = "前端错误 $diagErrors 条", kind = if (diagErrors > 0) EpTagKind.Warning else EpTagKind.Default)
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val noDiag = diagCrashes == 0 && diagErrors == 0
                    EpButton(
                        text = "导出诊断信息",
                        onClick = {
                            if (diagBusy) return@EpButton
                            diagBusy = true
                            scope.launch {
                                try {
                                    val text = withContext(Dispatchers.IO) { DiagnosticsManager.exportText(context) }
                                    val send = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_SUBJECT, "ihomy 诊断信息")
                                        putExtra(Intent.EXTRA_TEXT, text)
                                    }
                                    context.startActivity(Intent.createChooser(send, "ihomy 诊断信息"))
                                } catch (_: Exception) {
                                    context.toast("操作没有成功，请稍后再试")
                                } finally {
                                    diagBusy = false
                                    loadDiagnostics()
                                }
                            }
                        },
                        kind = EpButtonKind.Primary,
                        plain = true,
                        enabled = !diagBusy && !noDiag,
                        loading = diagBusy,
                    )
                    EpButton(
                        text = "清空",
                        onClick = { if (!diagBusy && !noDiag) showClearDiagConfirm = true },
                        enabled = !diagBusy && !noDiag,
                    )
                    EpButton(
                        text = "刷新状态",
                        onClick = { loadDiagnostics() },
                        kind = EpButtonKind.Default,
                        plain = true,
                        enabled = !diagBusy,
                    )
                }
            }
        }
    }

    // ---------- 弹窗 ----------
    if (showCacheConfirm) {
        val selectedBytes = cacheEntries.filter { it.group in cacheSelected }.sumOf { it.bytes }
        EpConfirmDialog(
            title = "游戏缓存",
            message = "清理所选的 ${clientFormatBytes(selectedBytes)} 游戏资源？存档和进度会保留，下次玩时需要联网下载。",
            onDismiss = { showCacheConfirm = false },
            onConfirm = {
                val groups = cacheSelected.toSet()
                showCacheConfirm = false
                cacheClearing = true
                scope.launch {
                    val ok = withContext(Dispatchers.IO) { clearGameCache(context, groups) }
                    cacheClearing = false
                    loadCache()
                    if (ok) context.toast("已清理所选缓存") else context.toast("未能清理全部所选缓存，请重试。")
                }
            },
            busy = cacheClearing,
            confirmText = "清理",
            cancelText = "取消",
        )
    }

    if (showCalendarPermission) {
        EpDialog(
            title = "需要日历权限",
            onDismiss = { showCalendarPermission = false },
            width = 420.dp,
            footer = {
                EpButton(text = "取消", onClick = { showCalendarPermission = false }, kind = EpButtonKind.Default, dialog = true)
                EpButton(
                    text = "去设置",
                    onClick = {
                        showCalendarPermission = false
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:${context.packageName}")),
                            )
                        }.onFailure { context.toast("操作没有成功，请稍后再试") }
                    },
                    kind = EpButtonKind.Primary,
                    dialog = true,
                )
            },
        ) {
            Text(
                "请在系统设置里允许 ihomy 使用日历：设置 → 应用 → ihomy → 权限 → 日历（部分机型在「应用管理」里）。授权后再点一次导出即可。",
                color = palette.text2,
                fontSize = 13.5.sp,
                lineHeight = 21.6.sp,
            )
        }
    }

    if (confirmAuto) {
        EpConfirmDialog(
            title = "开启相册自动备份",
            message = "同意将最近 90 天内可访问且未排除的照片自动上传到当前家庭的「手机备份」相册？关闭后停止自动上传，已上传的照片仍保留。旧版设备开关需要为当前家庭重新确认。",
            onDismiss = { confirmAuto = false },
            onConfirm = {
                confirmAuto = false
                PhotoBackupManager.setEnabled(context, true)
                backupOn = PhotoBackupManager.enabled(context)
                scope.launch {
                    delay(1200)
                    refreshBackupAll()
                }
            },
            busy = backupBusy,
            confirmText = "同意并开启",
            cancelText = "取消",
        )
    }

    if (showFullBackupConfirm) {
        EpConfirmDialog(
            title = "相册自动备份",
            message = "会把手机里所有照片（不只是最近 90 天）都过一遍，重复的会自动跳过。照片很多时耗时会比较长，确定开始吗？",
            onDismiss = { showFullBackupConfirm = false },
            onConfirm = {
                showFullBackupConfirm = false
                if (!PhotoBackupManager.hasPhotoAccess(context)) {
                    pendingBackupFull = true
                    runCatching { photoPermissionLauncher.launch(PhotoBackupManager.requestPermissions()) }
                } else {
                    runBackup(true)
                }
            },
            busy = backupBusy,
            confirmText = "全部备份",
            cancelText = "取消",
        )
    }

    if (showFolderDialog) {
        EpDialog(
            title = "选择不同步的相册",
            onDismiss = { showFolderDialog = false },
            width = 440.dp,
            footer = {
                EpButton(text = "取消", onClick = { showFolderDialog = false }, kind = EpButtonKind.Default, dialog = true)
                EpButton(
                    text = "保存",
                    onClick = {
                        try {
                            PhotoBackupManager.setExcludedFolders(context, folderSelected.toList())
                            excludeFolders = folderSelected.toList()
                            showFolderDialog = false
                            refreshBackupPending()
                            context.toast("已保存")
                        } catch (_: Exception) {
                            context.toast("保存失败")
                        }
                    },
                    kind = EpButtonKind.Primary,
                    dialog = true,
                )
            },
        ) {
            HintText("勾选的相册目录不会备份；不勾选就是备份所有照片目录。")
            Spacer(Modifier.height(10.dp))
            if (folderLoading) {
                HintText("加载中…")
            } else if (folderError.isNotBlank()) {
                Text(folderError, color = palette.text2, fontSize = 13.sp, lineHeight = 20.sp)
            } else if (folderList.isEmpty()) {
                Text("没有读到可选择的相册目录", color = palette.text2, fontSize = 13.sp)
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    folderList.forEach { folder ->
                        val checked = folder.id in folderSelected
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .epClickable {
                                    folderSelected = if (checked) folderSelected - folder.id else folderSelected + folder.id
                                }
                                .padding(vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            ClientCheck(checked)
                            Text(folder.name, color = palette.text, fontSize = 13.5.sp, modifier = Modifier.weight(1f))
                            Text("共 ${folder.count} 张", color = palette.text2, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }

    if (showClearDiagConfirm) {
        EpConfirmDialog(
            title = "诊断信息",
            message = "清空后无法恢复，确定删除本机保存的崩溃与错误记录吗？",
            onDismiss = { showClearDiagConfirm = false },
            onConfirm = {
                showClearDiagConfirm = false
                diagBusy = true
                scope.launch {
                    try {
                        val removed = withContext(Dispatchers.IO) { DiagnosticsManager.clear(context) }
                        context.toast("已清空 $removed 份记录")
                    } catch (_: Exception) {
                        context.toast("操作没有成功，请稍后再试")
                    } finally {
                        diagBusy = false
                        loadDiagnostics()
                    }
                }
            },
            busy = diagBusy,
            confirmText = "清空",
            cancelText = "取消",
        )
    }
}
