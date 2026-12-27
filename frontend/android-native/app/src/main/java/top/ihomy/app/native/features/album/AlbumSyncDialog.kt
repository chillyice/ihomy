package top.ihomy.app.nativeclient.features.album

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.design.EmptyState
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.EpGlyph
import top.ihomy.app.nativeclient.core.design.EpGlyphIcon
import top.ihomy.app.nativeclient.core.design.EpProgressBar
import top.ihomy.app.nativeclient.core.design.EpTag
import top.ihomy.app.nativeclient.core.design.EpTagKind
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.WebGlyph
import top.ihomy.app.nativeclient.core.design.WebGlyphIcon
import top.ihomy.app.nativeclient.core.design.epClickable

private const val SYNC_ROOT_KEY = "__root__"

/**
 * 从设备同步目录映射弹窗:1:1 移植 frontend/src/components/SyncDialog.vue。
 * 选设备 → 树形目录懒加载勾选(父目录覆盖子路径去重)→ /storage/map 启动 →
 * 每秒轮询 /storage/sync/progress/{taskId};关闭或点「后台运行」时交给 [AlbumSyncStore] 继续轮询。
 */
@Composable
internal fun AlbumSyncDialog(
    onDismiss: () -> Unit,
    onSynced: () -> Unit,
    target: String = "album",
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentOwner = albumSyncOwner(env)
    val owner = remember(env) { currentOwner }
    var attached by remember { mutableStateOf(true) }
    var treeRevision by remember { mutableIntStateOf(0) }

    var step by remember { mutableIntStateOf(1) }
    var devices by remember { mutableStateOf<List<AlbumStorageDevice>>(emptyList()) }
    var loadingDevices by remember { mutableStateOf(true) }
    var device by remember { mutableStateOf<AlbumStorageDevice?>(null) }

    var treeChildren by remember { mutableStateOf<Map<String, List<AlbumStorageEntry>>>(emptyMap()) }
    var expanded by remember { mutableStateOf<Set<String>>(emptySet()) }
    var loadingTree by remember { mutableStateOf(false) }
    var loadingNodes by remember { mutableStateOf<Set<String>>(emptySet()) }
    var selectedPaths by remember { mutableStateOf<Set<String>>(emptySet()) }

    var syncing by remember { mutableStateOf(false) }
    var finished by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<AlbumSyncProgress?>(null) }
    var resultMessage by remember { mutableStateOf<String?>(null) }
    var activeTaskId by remember { mutableStateOf<Long?>(null) }

    fun showToast(message: String) = toast(context, message)

    LaunchedEffect(currentOwner) {
        if (owner == null || owner != albumSyncOwner(env)) {
            onDismiss()
            return@LaunchedEffect
        }
        loadingDevices = true
        try {
            val available = env.api.get<List<AlbumStorageDevice>>("/storage/device/list").filter { it.id != 0L }
            if (owner == albumSyncOwner(env)) devices = available
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (owner != albumSyncOwner(env)) return@LaunchedEffect
            showToast(errorText(e, "加载失败"))
            devices = emptyList()
        } finally {
            loadingDevices = false
        }
    }

    fun resetTree() {
        treeRevision += 1
        selectedPaths = emptySet()
        treeChildren = emptyMap()
        expanded = emptySet()
        loadingNodes = emptySet()
        progress = null
        resultMessage = null
        activeTaskId = null
        finished = false
    }

    fun pickDevice(d: AlbumStorageDevice) {
        device = d
        step = 2
        resetTree()
        loadingTree = true
        val revision = treeRevision
        scope.launch {
            try {
                if (revision != treeRevision || albumSyncOwner(env) != owner) return@launch
                val items = env.api.get<List<AlbumStorageEntry>>(
                    "/storage/browse",
                    mapOf("deviceId" to d.id.toString(), "path" to syncRootPath(d.deviceType)),
                ).filter { it.isDir }
                if (revision != treeRevision || albumSyncOwner(env) != owner) return@launch
                treeChildren = mapOf(SYNC_ROOT_KEY to items)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (revision != treeRevision || albumSyncOwner(env) != owner) return@launch
                showToast(errorText(e, "读取目录失败"))
                treeChildren = mapOf(SYNC_ROOT_KEY to emptyList())
            } finally {
                if (revision == treeRevision) {
                    expanded = setOf(SYNC_ROOT_KEY)
                    loadingTree = false
                }
            }
        }
    }

    fun toggleExpand(path: String) {
        if (path in expanded) {
            expanded = expanded - path
            return
        }
        expanded = expanded + path
        if (treeChildren[path] == null && path !in loadingNodes) {
            val d = device ?: return
            val revision = treeRevision
            loadingNodes = loadingNodes + path
            scope.launch {
                try {
                    if (revision != treeRevision || albumSyncOwner(env) != owner) return@launch
                    val items = env.api.get<List<AlbumStorageEntry>>(
                        "/storage/browse",
                        mapOf("deviceId" to d.id.toString(), "path" to path),
                    ).filter { it.isDir }
                    if (revision != treeRevision || albumSyncOwner(env) != owner) return@launch
                    treeChildren = treeChildren + (path to items)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (revision != treeRevision || albumSyncOwner(env) != owner) return@launch
                    showToast(errorText(e, "读取目录失败"))
                    expanded = expanded - path
                } finally {
                    if (revision == treeRevision) loadingNodes = loadingNodes - path
                }
            }
        }
    }

    // 已加载子树下的所有目录路径(用于取消被父目录覆盖的子目录时保留同层其它目录)
    fun loadedDescendants(rootPath: String): List<String> {
        val out = mutableListOf<String>()
        fun walk(parentKey: String, parentPath: String) {
            val entries = treeChildren[parentKey] ?: return
            entries.forEach { entry ->
                val childPath = joinStoragePath(parentPath, entry.name)
                out.add(childPath)
                if (entry.name.isNotEmpty() && treeChildren.containsKey(childPath)) {
                    walk(childPath, childPath)
                }
            }
        }
        val root = syncRootPath(device?.deviceType)
        if (rootPath.isEmpty()) walk(SYNC_ROOT_KEY, root) else walk(rootPath, rootPath)
        return out
    }

    fun togglePath(path: String) {
        val covering = selectedPaths.firstOrNull { it != path && path.startsWith("$it/") }
        if (covering != null) {
            // 取消被父目录覆盖的当前目录:拆开父目录勾选,保留其它已加载的兄弟目录
            val others = loadedDescendants(covering).filter { it != path && !it.startsWith("$path/") && !path.startsWith("$it/") }
            selectedPaths = (selectedPaths - covering) + others
        } else if (path in selectedPaths) {
            selectedPaths = selectedPaths - path
        } else {
            selectedPaths = selectedPaths.filterNot { it.startsWith("$path/") }.toSet() + path
        }
    }

    // 对齐 Web checkedPaths:剔除被选中子目录覆盖的祖先路径(仅叶子路径入库,后端递归整棵子树)
    val checkedPaths = remember(selectedPaths) {
        selectedPaths.filter { p ->
            selectedPaths.none { o -> o != p && o.length > p.length && o.startsWith("$p/") }
        }
    }

    fun startSync() {
        val d = device ?: return
        val paths = checkedPaths
        if (paths.isEmpty() || syncing || owner == null || owner != albumSyncOwner(env)) return
        syncing = true
        finished = false
        resultMessage = null
        progress = AlbumSyncProgress(status = "RUNNING", totalDirs = paths.size)
        // 即使提交后立即点“后台运行”，也必须等服务端返回任务号再交接。
        env.scope.launch {
            try {
                if (owner != albumSyncOwner(env)) return@launch
                val path = when (target) {
                    "video" -> "/video/map"
                    "music" -> "/music/map"
                    else -> "/storage/map"
                }
                val res = env.api.post<AlbumSyncStart, AlbumSyncMapPayload>(
                    path,
                    AlbumSyncMapPayload(deviceId = d.id, paths = paths),
                )
                check(res.taskId > 0) { "未取得同步任务编号" }
                if (!attached || owner != albumSyncOwner(env)) {
                    AlbumSyncStore.watch(env, context, res.taskId, owner)
                } else {
                    activeTaskId = res.taskId
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (owner != albumSyncOwner(env)) return@launch
                syncing = false
                activeTaskId = null
                showToast(errorText(e, "同步失败"))
            }
        }
    }

    // 完成时 syncing 会先置为 false；只监听任务号，避免取消延迟关闭弹窗的协程。
    LaunchedEffect(activeTaskId) {
        val taskId = activeTaskId ?: return@LaunchedEffect
        if (!syncing || owner == null) return@LaunchedEffect
        while (attached) {
            delay(1000)
            if (owner != albumSyncOwner(env)) {
                onDismiss()
                return@LaunchedEffect
            }
            try {
                val p = env.api.get<AlbumSyncProgress>("/storage/sync/progress/$taskId")
                if (!attached || owner != albumSyncOwner(env)) return@LaunchedEffect
                progress = p
                if (p.status == "DONE") {
                    syncing = false
                    finished = true
                    val msg = p.message?.takeIf { it.isNotBlank() } ?: "同步完成"
                    resultMessage = msg
                    showToast(msg)
                    onSynced()
                    delay(800)
                    if (attached) onDismiss()
                    return@LaunchedEffect
                } else if (p.status == "FAILED") {
                    syncing = false
                    activeTaskId = null
                    resultMessage = p.message?.takeIf { it.isNotBlank() } ?: "同步失败，请重试"
                    return@LaunchedEffect
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (owner == albumSyncOwner(env)) showToast("暂时无法读取同步进度，已转入后台")
                onDismiss()
                return@LaunchedEffect
            }
        }
    }

    // 父级关闭、返回键或切换家庭时，只把未完成任务交还给创建时的成员和家庭。
    DisposableEffect(Unit) {
        onDispose {
            attached = false
            val taskId = activeTaskId
            if (syncing && taskId != null && owner != null) {
                AlbumSyncStore.watch(env, context, taskId, owner)
            }
        }
    }

    EpDialog(
        title = "从设备同步",
        onDismiss = onDismiss,
        width = 560.dp,
        footer = {
            if (step == 2 && !syncing && !finished) {
                EpButton(
                    text = "返回",
                    onClick = {
                        step = 1
                        resetTree()
                        loadingTree = false
                    },
                    dialog = true,
                )
            }
            if (!finished) {
                EpButton(
                    text = if (syncing) "后台运行" else "取消",
                    onClick = onDismiss,
                    dialog = true,
                )
            }
            if (step == 2 && !syncing && !finished) {
                EpButton(
                    text = "同步 ${checkedPaths.size} 个目录",
                    onClick = { startSync() },
                    kind = EpButtonKind.Primary,
                    dialog = true,
                    enabled = checkedPaths.isNotEmpty(),
                )
            }
        },
    ) {
        if (step == 1) {
            Text(
                text = when (target) {
                    "video" -> "选择要同步的存储设备，勾选的目录下的视频将映射进视频库"
                    "music" -> "选择要同步的存储设备，勾选的目录下的音频将映射进曲库"
                    else -> "选择要同步的存储设备，勾选的目录将映射为层级相册"
                },
                color = palette.text2,
                fontSize = 13.sp,
                lineHeight = 20.sp,
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            )
            when {
                loadingDevices && devices.isEmpty() -> LoadingState()
                devices.isEmpty() -> EmptyState("还没有自定义设备，请先添加")
                else -> {
                    devices.forEach { d ->
                        val active = device?.id == d.id
                        val shape = RoundedCornerShape(10.dp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 10.dp)
                                .clip(shape)
                                .background(
                                    if (palette.isDark) palette.card2.copy(alpha = 0.55f) else palette.card2.copy(alpha = 0.45f),
                                    shape,
                                )
                                .border(1.dp, if (active) palette.primary else palette.border, shape)
                                .epClickable { pickDevice(d) }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(text = syncDeviceIcon(d.deviceType), fontSize = 22.sp)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = d.name,
                                    color = palette.text,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(text = d.deviceType, color = palette.text2, fontSize = 11.sp)
                            }
                            if (active) {
                                EpTag("已选择", kind = EpTagKind.Success)
                            }
                        }
                    }
                }
            }
        } else {
            val currentDevice = device
            Text(
                text = "勾选要同步到「${currentDevice?.name.orEmpty()}」的目录（含子目录）",
                color = palette.text2,
                fontSize = 13.sp,
                lineHeight = 20.sp,
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            )
            val treeShape = RoundedCornerShape(10.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 80.dp, max = 380.dp)
                    .clip(treeShape)
                    .border(1.dp, palette.border, treeShape)
                    .verticalScroll(rememberScrollState())
                    .padding(8.dp),
            ) {
                when {
                    loadingTree -> LoadingState()
                    treeChildren[SYNC_ROOT_KEY].isNullOrEmpty() -> {
                        Text(
                            text = "这个目录下没有子目录",
                            color = palette.text3,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                    else -> AlbumSyncTreeNodes(
                        parentKey = SYNC_ROOT_KEY,
                        parentPath = syncRootPath(currentDevice?.deviceType),
                        level = 0,
                        childrenMap = treeChildren,
                        expanded = expanded,
                        loadingKeys = loadingNodes,
                        selected = selectedPaths,
                        onToggleExpanded = { path -> toggleExpand(path) },
                        onToggleSelected = { path -> togglePath(path) },
                    )
                }
            }
        }

        if (syncing) {
            val p = progress
            val fraction = if (p == null || p.totalDirs <= 0) {
                0f
            } else {
                (p.doneDirs.toFloat() / p.totalDirs.toFloat()).coerceIn(0f, 1f)
            }
            val pct = syncProgressPercent(p)
            Column(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    EpProgressBar(
                        fraction = fraction,
                        modifier = Modifier.weight(1f),
                        color = if (p?.status == "DONE") palette.green else palette.brand,
                    )
                    Text(text = "$pct%", color = palette.text2, fontSize = 12.sp)
                }
                val last = p?.lastAlbum
                Text(
                    text = if (!last.isNullOrBlank()) "同步中… · $last" else "同步中…",
                    color = palette.text2,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        } else if (resultMessage != null) {
            Text(
                text = resultMessage.orEmpty(),
                color = palette.text,
                fontSize = 13.sp,
                lineHeight = 20.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(palette.bg2)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun AlbumSyncTreeNodes(
    parentKey: String,
    parentPath: String,
    level: Int,
    childrenMap: Map<String, List<AlbumStorageEntry>>,
    expanded: Set<String>,
    loadingKeys: Set<String>,
    selected: Set<String>,
    onToggleExpanded: (String) -> Unit,
    onToggleSelected: (String) -> Unit,
) {
    val palette = LocalPalette.current
    val entries = childrenMap[parentKey]
    if (entries == null) {
        if (parentKey in loadingKeys) {
            Text(
                text = "加载中...",
                color = palette.text3,
                fontSize = 12.sp,
                modifier = Modifier.padding(start = (level * 16 + 24).dp, top = 4.dp, bottom = 4.dp),
            )
        }
        return
    }
    entries.forEach { entry ->
        val path = joinStoragePath(parentPath, entry.name)
        val isExpanded = path in expanded
        val isLoading = path in loadingKeys
        val coveredByAncestor = selected.any { it != path && path.startsWith("$it/") }
        val isChecked = path in selected || coveredByAncestor
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = (level * 16).dp)
                .clip(RoundedCornerShape(8.dp))
                .epClickable { onToggleSelected(path) }
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .epClickable { onToggleExpanded(path) },
                contentAlignment = Alignment.Center,
            ) {
                if (isLoading) {
                    Text(text = "…", color = palette.text3, fontSize = 11.sp)
                } else {
                    WebGlyphIcon(
                        glyph = if (isExpanded) WebGlyph.ChevronDown else WebGlyph.ChevronRight,
                        tint = palette.text3,
                        size = 12.dp,
                    )
                }
            }
            val boxShape = RoundedCornerShape(4.dp)
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .clip(boxShape)
                    .background(if (isChecked) palette.brand else Color.Transparent)
                    .border(1.dp, if (isChecked) palette.brand else palette.text3, boxShape),
                contentAlignment = Alignment.Center,
            ) {
                if (isChecked) {
                    EpGlyphIcon(EpGlyph.Check, palette.brandText, size = 10.dp)
                }
            }
            Text(
                text = entry.name,
                color = palette.text,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        if (isExpanded) {
            AlbumSyncTreeNodes(
                parentKey = path,
                parentPath = path,
                level = level + 1,
                childrenMap = childrenMap,
                expanded = expanded,
                loadingKeys = loadingKeys,
                selected = selected,
                onToggleExpanded = onToggleExpanded,
                onToggleSelected = onToggleSelected,
            )
        }
    }
}
