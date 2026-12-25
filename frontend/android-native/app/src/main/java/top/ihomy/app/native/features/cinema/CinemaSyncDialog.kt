package top.ihomy.app.nativeclient.features.cinema

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import top.ihomy.app.nativeclient.core.design.EmptyState
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpCard
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.EpTag
import top.ihomy.app.nativeclient.core.design.EpTagKind
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.WebGlyph
import top.ihomy.app.nativeclient.core.design.WebGlyphIcon
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.net.ApiClient
import top.ihomy.app.nativeclient.core.net.ApiError
import kotlin.math.roundToInt

internal fun cinemaApiMessage(error: Exception, fallback: String): String =
    (error as? ApiError)?.userMessage?.takeIf { it.isNotBlank() } ?: fallback

private fun cinemaDeviceIcon(type: String?): String = when (type.orEmpty().uppercase()) {
    "BAIDU", "NEXTCLOUD" -> "☁️"
    "WEBDAV" -> "🔗"
    "NAS" -> "🗄️"
    "MOUNT" -> "📁"
    "REMOTE" -> "🌐"
    else -> "💾"
}

private fun cinemaSyncRootPath(device: StorageDeviceOption?): String {
    val type = device?.deviceType.orEmpty().uppercase()
    return if (type == "BAIDU" || type == "NEXTCLOUD" || type == "WEBDAV") "/" else ""
}

private fun joinCinemaSyncPath(parent: String, name: String): String {
    if (parent.isEmpty() || parent == "/") return "/$name"
    return parent.trimEnd('/') + "/" + name
}

/** 勾选目录去重:后端递归整个子树,已勾选祖先覆盖的子目录不再重复提交。 */
internal fun cinemaDedupePaths(paths: Collection<String>): List<String> {
    val all = paths.toSet()
    return paths.filter { p ->
        val coveredByAncestor = all.any { parent ->
            if (parent == p) return@any false
            if (parent == "/") p != "/" && p.startsWith("/")
            else p.startsWith(parent.trimEnd('/') + "/")
        }
        !coveredByAncestor
    }
}

/**
 * 「从设备同步」向导状态:选设备 → 懒加载目录树多选 → 提交 /video/map → 每秒轮询进度。
 * 关闭弹窗只隐藏 UI,pollJob 挂在应用级 scope 上继续后台轮询,完成后照常刷新视频库。
 */
class CinemaSyncController {
    var visible by mutableStateOf(false)
    var step by mutableIntStateOf(1)
    var devices by mutableStateOf<List<StorageDeviceOption>>(emptyList())
    var loadingDevices by mutableStateOf(false)
    var selectedDevice by mutableStateOf<StorageDeviceOption?>(null)

    var children by mutableStateOf<Map<String, List<CinemaStorageNode>>>(emptyMap())
    var loadedPaths by mutableStateOf<Set<String>>(emptySet())
    var loadingPaths by mutableStateOf<Set<String>>(emptySet())
    var expanded by mutableStateOf<Set<String>>(emptySet())
    var checked by mutableStateOf<Set<String>>(emptySet())

    var syncing by mutableStateOf(false)
    var progress by mutableStateOf<SyncProgress?>(null)
    var resultMessage by mutableStateOf<String?>(null)
    var activeTaskId by mutableStateOf<Long?>(null)

    private var api: ApiClient? = null
    private var hostScope: CoroutineScope? = null
    private var notify: ((String) -> Unit)? = null
    private var onSynced: (() -> Unit)? = null
    private var pollJob: Job? = null

    val rootPath: String get() = cinemaSyncRootPath(selectedDevice)

    fun open(
        api: ApiClient,
        scope: CoroutineScope,
        toast: (String) -> Unit,
        onSynced: () -> Unit,
    ) {
        this.api = api
        this.hostScope = scope
        this.notify = toast
        this.onSynced = onSynced
        visible = true
        loadDevices()
    }

    fun close() {
        visible = false
    }

    fun visibleRows(): List<CinemaSyncRow> {
        val rows = mutableListOf<CinemaSyncRow>()
        fun append(parent: String, level: Int) {
            val nodes = children[parent] ?: return
            for (node in nodes) {
                rows.add(CinemaSyncRow(node, level))
                if (node.path in expanded) append(node.path, level + 1)
            }
        }
        append(rootPath, 0)
        return rows
    }

    fun checkedPaths(): List<String> = cinemaDedupePaths(checked)

    private fun loadDevices() {
        val api = api ?: return
        val scope = hostScope ?: return
        step = 1
        selectedDevice = null
        syncing = false
        activeTaskId = null
        resultMessage = null
        progress = null
        checked = emptySet()
        loadingDevices = true
        scope.launch {
            try {
                devices = api.get<List<StorageDeviceOption>>("/storage/device/list")
                    .filter { it.id != 0L }
            } catch (e: Exception) {
                devices = emptyList()
                notify?.invoke(cinemaApiMessage(e, "加载失败"))
            } finally {
                loadingDevices = false
            }
        }
    }

    fun pickDevice(device: StorageDeviceOption) {
        selectedDevice = device
        children = emptyMap()
        loadedPaths = emptySet()
        loadingPaths = emptySet()
        expanded = emptySet()
        checked = emptySet()
        resultMessage = null
        progress = null
        step = 2
        loadChildren(cinemaSyncRootPath(device))
    }

    fun loadChildren(path: String) {
        val api = api ?: return
        val scope = hostScope ?: return
        val device = selectedDevice ?: return
        if (path in loadingPaths || path in loadedPaths) return
        loadingPaths = loadingPaths + path
        scope.launch {
            try {
                val entries = api.get<List<BrowseEntry>>(
                    "/storage/browse",
                    mapOf("deviceId" to device.id.toString(), "path" to path),
                )
                val nodes = entries.filter { it.isDir }.mapNotNull { entry ->
                    val name = entry.name.trim()
                    if (name.isEmpty()) null
                    else CinemaStorageNode(name = name, path = joinCinemaSyncPath(path, name))
                }
                children = children + (path to nodes)
                loadedPaths = loadedPaths + path
            } catch (e: Exception) {
                notify?.invoke(cinemaApiMessage(e, "读取目录失败"))
                children = children + (path to emptyList())
                loadedPaths = loadedPaths + path
            } finally {
                loadingPaths = loadingPaths - path
            }
        }
    }

    fun toggleExpand(node: CinemaStorageNode) {
        if (node.path in expanded) {
            expanded = expanded - node.path
        } else {
            expanded = expanded + node.path
            loadChildren(node.path)
        }
    }

    fun toggleChecked(path: String) {
        checked = if (path in checked) checked - path else checked + path
    }

    fun start() {
        val api = api ?: return
        val scope = hostScope ?: return
        val device = selectedDevice ?: return
        val paths = checkedPaths()
        if (paths.isEmpty() || syncing) return
        syncing = true
        resultMessage = null
        progress = null
        pollJob?.cancel()
        scope.launch {
            try {
                val res = api.post<TaskIdResponse, VideoMapPayload>(
                    "/video/map",
                    VideoMapPayload(deviceId = device.id, paths = paths),
                )
                val taskId = res.taskId
                if (taskId == 0L) {
                    syncing = false
                    notify?.invoke("同步任务创建失败")
                    return@launch
                }
                activeTaskId = taskId
                pollSyncTask(taskId)
            } catch (e: Exception) {
                syncing = false
                notify?.invoke(cinemaApiMessage(e, "同步失败"))
            }
        }
    }

    private fun pollSyncTask(taskId: Long) {
        val api = api ?: return
        val scope = hostScope ?: return
        pollJob?.cancel()
        pollJob = scope.launch {
            while (isActive) {
                delay(1000)
                val p = try {
                    api.get<SyncProgress>("/storage/sync/progress/$taskId")
                } catch (e: Exception) {
                    syncing = false
                    activeTaskId = null
                    notify?.invoke(cinemaApiMessage(e, "同步失败"))
                    return@launch
                }
                progress = p
                if (p.status == "DONE") {
                    syncing = false
                    activeTaskId = null
                    val message = p.message?.takeIf { it.isNotBlank() } ?: "同步完成"
                    resultMessage = message
                    notify?.invoke(message)
                    onSynced?.invoke()
                    delay(800)
                    if (visible) visible = false
                    return@launch
                }
                if (p.status == "FAILED") {
                    syncing = false
                    activeTaskId = null
                    val message = p.message?.takeIf { it.isNotBlank() } ?: "同步失败"
                    resultMessage = message
                    notify?.invoke(message)
                    return@launch
                }
            }
        }
    }

    fun cancelPolling() {
        pollJob?.cancel()
        pollJob = null
    }
}

@Composable
fun CinemaSyncDialog(controller: CinemaSyncController) {
    if (!controller.visible) return
    val palette = LocalPalette.current

    EpDialog(
        title = "从设备同步",
        onDismiss = { controller.close() },
        width = 560.dp,
        footer = {
            if (controller.step == 2 && !controller.syncing) {
                EpButton(
                    text = "返回",
                    onClick = { controller.step = 1 },
                    kind = EpButtonKind.Default,
                    dialog = true,
                )
            }
            EpButton(
                text = if (controller.syncing) "后台运行" else "取消",
                onClick = { controller.close() },
                kind = EpButtonKind.Default,
                dialog = true,
            )
            if (controller.step == 2 && !controller.syncing) {
                val count = controller.checkedPaths().size
                EpButton(
                    text = "同步 $count 个目录",
                    onClick = { controller.start() },
                    kind = EpButtonKind.Primary,
                    enabled = count > 0,
                    dialog = true,
                )
            }
        },
    ) {
        if (controller.step == 1) {
            DeviceStep(controller)
        } else {
            TreeStep(controller)
        }
        SyncProgressView(controller)
    }
}

@Composable
private fun DeviceStep(controller: CinemaSyncController) {
    val palette = LocalPalette.current
    Text(
        text = "选择要同步的存储设备，勾选的目录下的视频将映射进视频库",
        color = palette.text2,
        fontSize = 13.sp,
        modifier = Modifier.padding(bottom = 12.dp),
    )
    when {
        controller.loadingDevices && controller.devices.isEmpty() -> LoadingState()
        controller.loadingDevices -> LoadingState()
        controller.devices.isEmpty() -> EmptyState("还没有自定义设备，请先添加")
        else -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            controller.devices.forEach { device ->
                val active = controller.selectedDevice?.id == device.id
                EpCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            if (active) 1.dp else 0.dp,
                            if (active) palette.brand else Color.Transparent,
                            RoundedCornerShape(10.dp),
                        )
                        .epClickable { controller.pickDevice(device) },
                    padding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    radius = 10.dp,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(text = cinemaDeviceIcon(device.deviceType), fontSize = 22.sp)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = device.name.trim().ifEmpty { "未命名设备" },
                                color = palette.text,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = device.deviceType,
                                color = palette.text2,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (active) EpTag(text = "已选择", kind = EpTagKind.Success)
                    }
                }
            }
        }
    }
}

@Composable
private fun TreeStep(controller: CinemaSyncController) {
    val palette = LocalPalette.current
    val root = controller.rootPath
    val rootLoaded = root in controller.loadedPaths
    val rootLoading = root in controller.loadingPaths
    val rootChildren = controller.children[root]

    Text(
        text = "勾选要同步到「${controller.selectedDevice?.name.orEmpty()}」的目录（含子目录）",
        color = palette.text2,
        fontSize = 13.sp,
        modifier = Modifier.padding(bottom = 12.dp),
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (palette.isDark) palette.card2.copy(alpha = 0.35f)
                else Color(0x0A3A2E22),
            )
            .border(1.dp, palette.border, RoundedCornerShape(10.dp))
            .heightIn(min = 220.dp, max = 380.dp)
            .verticalScroll(rememberScrollState())
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        when {
            rootLoading -> {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(text = "加载中…", color = palette.text2, fontSize = 12.sp)
                }
            }
            rootLoaded && rootChildren.isNullOrEmpty() -> {
                Text(
                    text = "空目录",
                    color = palette.text3,
                    fontSize = 12.sp,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                )
            }
            !rootLoaded -> {
                Text(
                    text = "加载中…",
                    color = palette.text3,
                    fontSize = 12.sp,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                )
            }
            else -> {
                val rows = controller.visibleRows()
                rows.forEach { row ->
                    SyncTreeNodeRow(controller, row)
                    if (row.node.path in controller.expanded) {
                        when {
                            row.node.path in controller.loadingPaths -> {
                                Text(
                                    text = "加载中…",
                                    color = palette.text2,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(
                                        start = ((row.level + 1) * 18 + 30).dp,
                                        top = 5.dp,
                                        bottom = 5.dp,
                                    ),
                                )
                            }
                            row.node.path in controller.loadedPaths &&
                                controller.children[row.node.path].isNullOrEmpty() -> {
                                Text(
                                    text = "空目录",
                                    color = palette.text3,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(
                                        start = ((row.level + 1) * 18 + 30).dp,
                                        top = 5.dp,
                                        bottom = 5.dp,
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (controller.checked.isNotEmpty()) {
        Text(
            text = "已勾选 ${controller.checkedPaths().size} 个目录",
            color = palette.text2,
            fontSize = 12.sp,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

@Composable
private fun SyncTreeNodeRow(controller: CinemaSyncController, row: CinemaSyncRow) {
    val palette = LocalPalette.current
    val node = row.node
    val isExpanded = node.path in controller.expanded
    val isChecked = node.path in controller.checked
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = (row.level * 18).dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(RoundedCornerShape(6.dp))
                .epClickable { controller.toggleExpand(node) },
            contentAlignment = Alignment.Center,
        ) {
            WebGlyphIcon(
                glyph = if (isExpanded) WebGlyph.ChevronDown else WebGlyph.ChevronRight,
                tint = palette.text2,
                size = 13.dp,
            )
        }
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(RoundedCornerShape(6.dp))
                .epClickable { controller.toggleChecked(node.path) },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (isChecked) palette.brand else Color.Transparent)
                    .border(
                        1.dp,
                        if (isChecked) palette.brand else palette.border,
                        RoundedCornerShape(4.dp),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (isChecked) {
                    WebGlyphIcon(glyph = WebGlyph.Check, tint = palette.brandText, size = 11.dp, strokeWidth = 2.6f)
                }
            }
        }
        Row(
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(text = "📁", fontSize = 12.sp)
            Text(
                text = node.name,
                color = palette.text,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(1.dp))
    }
}

@Composable
private fun SyncProgressView(controller: CinemaSyncController) {
    val palette = LocalPalette.current
    val p = controller.progress
    if (controller.syncing) {
        val pct = if (p != null && p.totalDirs > 0) {
            ((p.doneDirs.toDouble() / p.totalDirs.toDouble()) * 100.0).roundToInt().coerceIn(0, 100)
        } else {
            0
        }
        val phase = p?.lastAlbum?.takeIf { it.isNotBlank() }?.let { "同步中… · $it" } ?: "同步中…"
        Column(modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(palette.line),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(pct / 100f)
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (p?.status == "DONE") palette.green else palette.brand),
                    )
                }
                Text(text = "$pct%", color = palette.text2, fontSize = 12.sp)
            }
            Text(
                text = phase,
                color = palette.text2,
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    } else if (!controller.resultMessage.isNullOrBlank()) {
        Text(
            text = controller.resultMessage.orEmpty(),
            color = palette.text,
            fontSize = 13.sp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(palette.card2.copy(alpha = 0.55f))
                .padding(horizontal = 10.dp, vertical = 8.dp),
        )
    }
}

/**
 * 刷新设备映射:/video/refresh 返回 taskId 后轮询到完成再刷新列表(与同步弹窗一致)。
 */
internal fun startCinemaRefreshMap(
    api: ApiClient,
    scope: CoroutineScope,
    toast: (String) -> Unit,
    onDone: () -> Unit,
    onSettled: () -> Unit,
) {
    scope.launch {
        var taskId: Long? = null
        try {
            taskId = api.post<TaskIdResponse>("/video/refresh").taskId.takeIf { it != 0L }
        } catch (e: Exception) {
            toast(cinemaApiMessage(e, "刷新失败"))
            onSettled()
            return@launch
        }
        if (taskId == null) {
            toast("刷新任务已开始，完成后自动刷新列表")
            onSettled()
            return@launch
        }
        while (isActive) {
            delay(1000)
            val p = try {
                api.get<SyncProgress>("/storage/sync/progress/$taskId")
            } catch (e: Exception) {
                toast(cinemaApiMessage(e, "刷新失败"))
                break
            }
            if (p.status == "DONE") {
                toast(p.message?.takeIf { it.isNotBlank() } ?: "刷新完成")
                onDone()
                break
            }
            if (p.status == "FAILED") {
                toast(p.message?.takeIf { it.isNotBlank() } ?: "刷新失败")
                break
            }
        }
        onSettled()
    }
}
