@file:OptIn(
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)

package top.ihomy.app.nativeclient.features.album

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.design.AudiencePicker
import top.ihomy.app.nativeclient.core.design.EpAdaptiveGrid
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpConfirmDialog
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.EpField
import top.ihomy.app.nativeclient.core.design.EpGlyph
import top.ihomy.app.nativeclient.core.design.EpGlyphIcon
import top.ihomy.app.nativeclient.core.design.EpHeaderIconAction
import top.ihomy.app.nativeclient.core.design.EpHeaderTextAction
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.EmptyState
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.PageHeader
import top.ihomy.app.nativeclient.core.design.ToolbarRight
import top.ihomy.app.nativeclient.core.design.VisibilityPickerButton
import top.ihomy.app.nativeclient.core.design.WebGlyph
import top.ihomy.app.nativeclient.core.design.WebGlyphIcon
import top.ihomy.app.nativeclient.core.design.WebToolbar
import top.ihomy.app.nativeclient.core.net.decodeEnvelopeData
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.design.needsAudience
import top.ihomy.app.nativeclient.core.design.paperGround
import top.ihomy.app.nativeclient.core.models.AlbumItem
import top.ihomy.app.nativeclient.core.models.AudiencePayload
import top.ihomy.app.nativeclient.core.models.AudienceResponse
import top.ihomy.app.nativeclient.core.models.AudienceSaveResponse
import top.ihomy.app.nativeclient.core.models.ShareDefaultsResponse
import top.ihomy.app.nativeclient.core.models.ShareFamily
import top.ihomy.app.nativeclient.features.chat.ChatNavState

// 状态存放在两套外壳共同的路由层。宽度变化时，旧外壳的保存回调晚于新外壳第一次读取。
internal data class AlbumBrowseState(
    val search: MutableState<String>,
    val source: MutableState<String>,
    val visibility: MutableState<String>,
    val opened: MutableState<Boolean>,
    val activeId: MutableState<Long>,
    val closed: MutableState<Boolean>,
    val photo: MutableState<AlbumPhotoAnchor?>,
)

internal val LocalAlbumBrowse = staticCompositionLocalOf<AlbumBrowseState?> { null }

@Composable
internal fun rememberAlbumBrowseState() = AlbumBrowseState(
    search = rememberSaveable { mutableStateOf("") },
    source = rememberSaveable { mutableStateOf("") },
    visibility = rememberSaveable { mutableStateOf("") },
    opened = rememberSaveable { mutableStateOf(false) },
    activeId = rememberSaveable { mutableStateOf(0L) },
    closed = rememberSaveable { mutableStateOf(false) },
    photo = remember { mutableStateOf(null) },
)

/**
 * 相册列表页:1:1 对照 frontend/src/views/album/Album.vue。
 *
 * 覆盖:搜索/来源/可见范围筛选、网格/列表视图(本机记忆)、手机长按多选、
 * 批量删除(含映射相册解除映射确认)、编辑/新建(含亲友圈受众与默认分享家庭)、
 * 单个删除、宽屏双栏(左相册行 + 右内嵌详情、上次相册记忆、返回键先收起右栏)、
 * 从设备同步弹窗、照片瀑布、手机备份/回收站入口。
 *
 * 公开签名与 MainShell / Navigation 的调用保持兼容。
 */
@Composable
fun AlbumListScreen(
    onBack: () -> Unit,
    onOpenAlbum: (AlbumItem) -> Unit,
    onOpenWeb: (String, String) -> Unit,
    initialCascade: Boolean = false,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val scope = rememberCoroutineScope()

    val loggedIn = env.session.isLoggedIn
    val isOwner = env.session.isOwner
    val user = env.session.currentUserSnapshot()

    // ---------- 列表与筛选 ----------
    var albums by remember { mutableStateOf<List<AlbumRow>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf(false) }
    var reloadKey by remember { mutableIntStateOf(0) }

    val browse = LocalAlbumBrowse.current ?: rememberAlbumBrowseState()
    var searchKeyword by browse.search
    var sourceFilter by browse.source
    var visibilityFilter by browse.visibility
    var viewMode by remember { mutableStateOf(readAlbumViewMode(context)) }

    // ---------- 多选 / 批量删除 ----------
    var selectMode by remember { mutableStateOf(false) }
    val selectedIds = remember { mutableStateListOf<Long>() }
    var batchDeleting by remember { mutableStateOf(false) }
    var batchConfirmVisible by remember { mutableStateOf(false) }
    var batchConfirmMessage by remember { mutableStateOf("") }

    // ---------- 单个删除 ----------
    var pendingDelete by remember { mutableStateOf<AlbumRow?>(null) }
    var deletingAlbum by remember { mutableStateOf(false) }

    // ---------- 编辑/新建弹窗 + 受众 ----------
    var editorVisible by remember { mutableStateOf(false) }
    var editorId by remember { mutableStateOf<Long?>(null) }
    var editorName by remember { mutableStateOf("") }
    var editorVisibility by remember { mutableStateOf("PUBLIC") }
    var editorSaving by remember { mutableStateOf(false) }
    var audLoading by remember { mutableStateOf(false) }
    var audLoaded by remember { mutableStateOf(false) }
    var audCanShare by remember { mutableStateOf(true) }
    var audSelected by remember { mutableStateOf<List<Long>>(emptyList()) }
    var audFamilies by remember { mutableStateOf<List<ShareFamily>>(emptyList()) }
    var shareDefaults by remember(user?.familyId) { mutableStateOf<ShareDefaultsResponse?>(null) }

    // ---------- 弹层 ----------
    var syncVisible by remember { mutableStateOf(false) }
    var cascadeVisible by remember { mutableStateOf(initialCascade) }

    // ---------- 宽屏双栏 ----------
    val wideCapable = device.isTablet &&
        configuration.screenWidthDp >= 900 &&
        configuration.smallestScreenWidthDp >= 600
    val wideList = wideCapable && !selectMode
    var panelOpened by browse.opened
    var activeAlbumIdRaw by browse.activeId
    val activeAlbumId = activeAlbumIdRaw.takeIf { it > 0L }
    val showPanel = wideList || (!selectMode && panelOpened && activeAlbumId != null)
    var panelClosed by browse.closed
    var detailRefresh by remember { mutableIntStateOf(0) }
    val memoryKey = albumMemoryKey(user?.id, user?.familyId)
    val activeAlbum = albums.firstOrNull { it.id == activeAlbumId }

    fun reload() {
        reloadKey += 1
    }

    fun selectAlbum(id: Long) {
        panelOpened = true
        panelClosed = false
        if (activeAlbumIdRaw == id) return
        browse.photo.value = null
        activeAlbumIdRaw = id
    }

    fun clearActive() {
        panelOpened = false
        panelClosed = true
        browse.photo.value = null
        activeAlbumIdRaw = 0L
    }

    // 记住上次打开的相册(对齐 Web localStorage lastAlbum)
    LaunchedEffect(activeAlbumId, memoryKey) {
        if (activeAlbumId != null) writeLastAlbumId(context, memoryKey, activeAlbumId)
    }

    // ---------- 加载 ----------
    LaunchedEffect(reloadKey) {
        loading = true
        loadError = false
        try {
            albums = if (loggedIn) env.api.get<List<AlbumRow>>("/album/list")
            else decodeEnvelopeData<List<AlbumRow>>(env.http.get("/album/list"))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            loadError = true
        } finally {
            loading = false
        }
    }

    // 后台同步完成后自动刷新列表(对齐 Web watch(syncStore.doneCount))
    var lastSyncDone by remember { mutableIntStateOf(AlbumSyncStore.doneCount) }
    LaunchedEffect(AlbumSyncStore.doneCount) {
        if (AlbumSyncStore.doneCount != lastSyncDone) {
            lastSyncDone = AlbumSyncStore.doneCount
            reloadKey += 1
        }
    }
    LaunchedEffect(Unit) {
        AlbumSyncStore.restore(env, context)
    }

    // ---------- 派生:顶层相册 / 来源选项 ----------
    val topAlbums = remember(albums, searchKeyword, sourceFilter, visibilityFilter) {
        albums.filter { a ->
            if (a.parentId != null) return@filter false
            if (searchKeyword.isNotEmpty() && !a.name.contains(searchKeyword, ignoreCase = true)) {
                return@filter false
            }
            if (visibilityFilter.isNotEmpty() && albumVisibility(a) != visibilityFilter) {
                return@filter false
            }
            if (sourceFilter == "LOCAL" && a.sourceDeviceId != null) return@filter false
            if (sourceFilter.isNotEmpty() && sourceFilter != "LOCAL" &&
                a.sourceDeviceId?.toString() != sourceFilter
            ) {
                return@filter false
            }
            true
        }
    }
    val sourceOptions = remember(albums) {
        val map = LinkedHashMap<String, String>()
        albums.forEach { a ->
            val id = a.sourceDeviceId
            val name = a.sourceDeviceName
            if (id != null && id != 0L && !name.isNullOrBlank()) {
                map.putIfAbsent(id.toString(), name)
            }
        }
        map.map { it.key to it.value }
    }
    val sourceDropdownOptions = remember(sourceOptions) {
        listOf("" to AlbumText.ALL_SOURCES, "LOCAL" to AlbumText.LOCAL_UPLOAD) + sourceOptions
    }
    val visibilityDropdownOptions = remember {
        listOf("" to AlbumText.ALL_TYPES) + ALBUM_VISIBILITY_OPTIONS
    }

    fun canManage(a: AlbumRow): Boolean =
        loggedIn && !a.readOnly && (isOwner || a.createdBy == user?.id)

    // ---------- 多选操作 ----------
    fun exitSelect() {
        selectMode = false
        selectedIds.clear()
    }

    fun toggleSelect() {
        if (selectMode) {
            exitSelect()
        } else {
            selectMode = true
            selectedIds.clear()
        }
    }

    fun togglePick(a: AlbumRow) {
        if (a.readOnly) return
        val index = selectedIds.indexOf(a.id)
        if (index >= 0) selectedIds.removeAt(index) else selectedIds.add(a.id)
    }

    fun selectAllVisible() {
        selectedIds.clear()
        topAlbums.filter { !it.readOnly }.forEach { selectedIds.add(it.id) }
    }

    fun enterSelectWith(id: Long) {
        if (!device.isPhone || selectMode) return
        selectedIds.clear()
        selectedIds.add(id)
        selectMode = true
    }

    fun onAlbumClick(a: AlbumRow) {
        if (selectMode) {
            togglePick(a)
        } else {
            writeLastAlbumId(context, memoryKey, a.id)
            onOpenAlbum(a.toAlbumItem())
        }
    }

    // ---------- 批量删除 ----------
    fun askBatchDelete() {
        val targets = topAlbums.filter { selectedIds.contains(it.id) }
        val mapped = targets.any { it.sourceDeviceId != null }
        batchConfirmMessage = if (mapped) {
            albumFormat(AlbumText.BATCH_UNMAP_CONFIRM, selectedIds.size)
        } else {
            albumFormat(AlbumText.BATCH_DELETE_CONFIRM, selectedIds.size)
        }
        batchConfirmVisible = true
    }

    fun confirmBatchDelete() {
        if (batchDeleting) return
        batchDeleting = true
        scope.launch {
            try {
                val ids = selectedIds.toList()
                ids.forEach { id -> env.api.delete<Unit>("/album/$id") }
                toast(context, AlbumText.DELETED)
                exitSelect()
                reload()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // 失败保留当前选择,方便重试
                toast(context, errorText(e))
            } finally {
                batchDeleting = false
                batchConfirmVisible = false
            }
        }
    }

    // ---------- 单个删除(映射相册=解除映射) ----------
    fun confirmDeleteAlbum() {
        val a = pendingDelete ?: return
        if (deletingAlbum) return
        deletingAlbum = true
        scope.launch {
            try {
                env.api.delete<Unit>("/album/${a.id}")
                toast(context, AlbumText.DELETED)
                if (activeAlbumId == a.id) clearActive()
                reload()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast(context, errorText(e))
            } finally {
                deletingAlbum = false
                pendingDelete = null
            }
        }
    }

    // 异步相册尚未载入时保留已选 id，窄屏只恢复用户显式打开的详情。
    LaunchedEffect(wideList, topAlbums, loading, loadError) {
        if (panelClosed || loading || loadError) return@LaunchedEffect
        if (!wideList) {
            if (panelOpened && activeAlbum == null) clearActive()
            return@LaunchedEffect
        }
        val saved = activeAlbumId ?: readLastAlbumId(context, memoryKey)
        activeAlbumIdRaw = preferredAlbumId(albums, topAlbums, saved) ?: 0L
    }
    // 返回键:宽屏先收起右栏;多选时先退出多选
    BackHandler(enabled = showPanel && activeAlbumId != null) {
        clearActive()
    }
    BackHandler(enabled = selectMode) {
        toggleSelect()
    }

    // ---------- 编辑 / 新建 + 分享范围 ----------
    fun openEditor(a: AlbumRow?) {
        if (a != null) {
            editorId = a.id
            editorName = a.name
            editorVisibility = albumVisibility(a)
        } else {
            editorId = null
            editorName = ""
            editorVisibility = "PUBLIC"
        }
        editorVisible = true

        // 对齐 useAudience.load:重置后按登录态/新建或编辑加载
        audLoaded = false
        audCanShare = true
        audSelected = emptyList()
        audFamilies = emptyList()
        audLoading = false
        if (!loggedIn) {
            audLoaded = true
            return
        }
        audLoading = true
        scope.launch {
            try {
                val defaults = shareDefaults
                    ?: env.api.get<ShareDefaultsResponse>("/family/share-default").also { shareDefaults = it }
                audFamilies = defaults.families
                if (a != null) {
                    val data = env.api.get<AudienceResponse>("/album/${a.id}/audience")
                    audSelected = data.selectedFamilyIds
                    audCanShare = data.canShare
                } else {
                    // 新建套用家庭默认分享家庭
                    audSelected = defaults.targetFamilyIds
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // 面板加载失败按「不能分享」处理,不阻断内容本身保存
                audCanShare = false
            } finally {
                audLoading = false
                audLoaded = true
            }
        }
    }

    fun saveEditor() {
        if (editorSaving) return
        if (editorName.isEmpty()) {
            toast(context, AlbumText.NAME_REQUIRED)
            return
        }
        editorSaving = true
        val payload = AlbumUpsertPayload(
            name = editorName,
            visibility = editorVisibility,
            type = if (editorVisibility == "PUBLIC") "public" else "private",
        )
        val editingId = editorId
        scope.launch {
            try {
                var albumId: Long? = editingId
                if (editingId != null) {
                    env.api.put<Unit, AlbumUpsertPayload>("/album/$editingId", payload)
                } else {
                    val created = env.api.post<CreatedAlbumResponse, AlbumUpsertPayload>("/album", payload)
                    albumId = created.id.takeIf { it > 0L }
                }
                // 亲友圈保存勾选家庭;其余档位清空受众;失败不影响相册本身已保存
                val picked: List<Long>? = if (audLoaded && audCanShare) {
                    if (needsAudience(editorVisibility)) audSelected.toList() else emptyList()
                } else {
                    null
                }
                val targetId = albumId
                if (targetId != null && picked != null) {
                    try {
                        val res = env.api.put<AudienceSaveResponse, AudiencePayload>(
                            "/album/$targetId/audience",
                            AudiencePayload(picked),
                        )
                        if (picked.isNotEmpty() && res.targetCount == 0) {
                            toast(context, AlbumText.AUDIENCE_NO_TARGET)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        toast(context, AlbumText.AUDIENCE_SAVE_FAILED)
                    }
                }
                toast(context, AlbumText.SAVED)
                editorVisible = false
                reload()
                detailRefresh += 1
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast(context, errorText(e))
            } finally {
                editorSaving = false
            }
        }
    }

    // ---------- 工具栏动作 ----------
    val compactActions: @Composable RowScope.() -> Unit = {
        var moreOpen by remember { mutableStateOf(false) }
        if (loggedIn || !wideList) Box {
            EpButton(
                text = AlbumText.MORE,
                onClick = { moreOpen = true },
                small = true,
                modifier = Modifier.heightIn(min = 48.dp),
            )
            DropdownMenu(
                expanded = moreOpen,
                onDismissRequest = { moreOpen = false },
            ) {
                if (loggedIn) DropdownMenuItem(
                    text = { Text(AlbumText.CASCADE_TITLE, fontSize = 13.sp) },
                    onClick = {
                        moreOpen = false
                        cascadeVisible = true
                    },
                )
                if (loggedIn && topAlbums.isNotEmpty()) {
                    DropdownMenuItem(
                        text = { Text(AlbumText.SELECT, fontSize = 13.sp) },
                        onClick = {
                            moreOpen = false
                            toggleSelect()
                        },
                    )
                }
                if (!wideList) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                if (viewMode == "grid") AlbumText.VIEW_LIST else AlbumText.VIEW_GRID,
                                fontSize = 13.sp,
                            )
                        },
                        onClick = {
                            moreOpen = false
                            val next = if (viewMode == "grid") "list" else "grid"
                            viewMode = next
                            writeAlbumViewMode(context, next)
                        },
                    )
                }
                if (isOwner) {
                    DropdownMenuItem(
                        text = { Text(AlbumText.SYNC_FROM_DEVICE, fontSize = 13.sp) },
                        onClick = {
                            moreOpen = false
                            syncVisible = true
                        },
                    )
                }
                if (loggedIn) {
                    DropdownMenuItem(
                        text = { Text(AlbumText.BACKUP_TOOLBAR, fontSize = 13.sp) },
                        onClick = {
                            moreOpen = false
                            onOpenWeb("/settings?tab=client", AlbumText.BACKUP_TOOLBAR)
                        },
                    )
                }
            }
        }
        if (loggedIn) {
            EpButton(
                text = AlbumText.NEW_ALBUM,
                onClick = { openEditor(null) },
                kind = EpButtonKind.Primary,
                small = true,
                modifier = Modifier.heightIn(min = 48.dp),
            )
        }
    }

    val desktopActions: @Composable RowScope.() -> Unit = {
        if (!wideList) {
            AlbumViewToggle(
                mode = viewMode,
                onChange = {
                    viewMode = it
                    writeAlbumViewMode(context, it)
                },
            )
        }
        if (loggedIn) {
            EpButton(modifier = Modifier.heightIn(min = 48.dp), text = AlbumText.CASCADE_TITLE, onClick = { cascadeVisible = true })
        }
        if (loggedIn && topAlbums.isNotEmpty()) {
            EpButton(modifier = Modifier.heightIn(min = 48.dp), text = AlbumText.SELECT, onClick = { toggleSelect() })
        }
        if (isOwner) {
            EpButton(modifier = Modifier.heightIn(min = 48.dp), text = AlbumText.SYNC_FROM_DEVICE, onClick = { syncVisible = true })
        }
        if (loggedIn) {
            EpButton(
                modifier = Modifier.heightIn(min = 48.dp),
                text = AlbumText.BACKUP_TOOLBAR,
                onClick = { onOpenWeb("/settings?tab=client", AlbumText.BACKUP_TOOLBAR) },
            )
        }
        if (loggedIn) {
            EpButton(
                modifier = Modifier.heightIn(min = 48.dp),
                text = AlbumText.NEW_ALBUM,
                onClick = { openEditor(null) },
                kind = EpButtonKind.Primary,
            )
        }
    }

    val toolbar: @Composable () -> Unit = {
        WebToolbar {
            if (selectMode) {
                if (device.isPhone) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = albumFormat(AlbumText.SELECTED_ALBUMS, selectedIds.size),
                                color = palette.text2,
                                fontSize = 13.sp,
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ToolbarRight {
                                EpButton(
                                    modifier = Modifier.heightIn(min = 48.dp),
                                    text = AlbumText.SELECT_ALL,
                                    onClick = { selectAllVisible() },
                                    small = true,
                                    enabled = !batchDeleting,
                                )
                                EpButton(
                                    modifier = Modifier.heightIn(min = 48.dp),
                                    text = AlbumText.CANCEL_SELECT,
                                    onClick = { toggleSelect() },
                                    small = true,
                                    enabled = !batchDeleting,
                                )
                                EpButton(
                                    modifier = Modifier.heightIn(min = 48.dp),
                                    text = AlbumText.DELETE_SELECTED,
                                    onClick = { askBatchDelete() },
                                    kind = EpButtonKind.Danger,
                                    small = true,
                                    enabled = selectedIds.isNotEmpty() && !batchDeleting,
                                    loading = batchDeleting,
                                )
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = albumFormat(AlbumText.SELECTED_ALBUMS, selectedIds.size),
                            color = palette.text2,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(end = 8.dp),
                        )
                        ToolbarRight {
                            EpButton(
                                modifier = Modifier.heightIn(min = 48.dp),
                                text = AlbumText.SELECT_ALL,
                                onClick = { selectAllVisible() },
                                enabled = !batchDeleting,
                            )
                            EpButton(
                                modifier = Modifier.heightIn(min = 48.dp),
                                text = AlbumText.CANCEL_SELECT,
                                onClick = { toggleSelect() },
                                enabled = !batchDeleting,
                            )
                            EpButton(
                                modifier = Modifier.heightIn(min = 48.dp),
                                text = AlbumText.DELETE_SELECTED,
                                onClick = { askBatchDelete() },
                                kind = EpButtonKind.Danger,
                                enabled = selectedIds.isNotEmpty() && !batchDeleting,
                                loading = batchDeleting,
                            )
                        }
                    }
                }
            } else if (device.isPhone) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    EpInput(
                        value = searchKeyword,
                        onValueChange = { searchKeyword = it },
                        placeholder = AlbumText.SEARCH_PLACEHOLDER,
                        singleLine = true,
                        minHeight = 48.dp,
                        clearable = true,
                        leading = { WebGlyphIcon(WebGlyph.Search, palette.text3, size = 14.dp) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AlbumFilterDropdown(
                            value = sourceFilter,
                            placeholder = AlbumText.FILTER_SOURCE,
                            options = sourceDropdownOptions,
                            onSelect = { sourceFilter = it },
                            modifier = Modifier.weight(1f),
                        )
                        AlbumFilterDropdown(
                            value = visibilityFilter,
                            placeholder = AlbumText.FILTER_TYPE,
                            options = visibilityDropdownOptions,
                            onSelect = { visibilityFilter = it },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        compactActions()
                    }
                }
            } else {
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val full = maxWidth >= 1120.dp && configuration.fontScale <= 1.1f
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            EpInput(
                                value = searchKeyword,
                                onValueChange = { searchKeyword = it },
                                placeholder = AlbumText.SEARCH_PLACEHOLDER,
                                singleLine = true,
                                minHeight = 48.dp,
                                clearable = true,
                                leading = { WebGlyphIcon(WebGlyph.Search, palette.text3, size = 14.dp) },
                                modifier = Modifier.weight(1.6f, fill = false).width(200.dp),
                            )
                            AlbumFilterDropdown(
                                value = sourceFilter,
                                placeholder = AlbumText.FILTER_SOURCE,
                                options = sourceDropdownOptions,
                                onSelect = { sourceFilter = it },
                                modifier = Modifier.weight(1.2f, fill = false).width(150.dp),
                            )
                            AlbumFilterDropdown(
                                value = visibilityFilter,
                                placeholder = AlbumText.FILTER_TYPE,
                                options = visibilityDropdownOptions,
                                onSelect = { visibilityFilter = it },
                                modifier = Modifier.weight(1f, fill = false).width(120.dp),
                            )
                        }
                        ToolbarRight(content = if (full) desktopActions else compactActions)
                    }
                }
            }
        }
    }

    // ---------- 页面骨架 ----------
    Column(
        modifier = Modifier
            .fillMaxSize()
            .then(if (!device.isTablet) Modifier.paperGround(palette) else Modifier),
    ) {
        if (!device.isTablet) {
            PageHeader(
                title = AlbumText.TITLE,
                onBack = { if (selectMode) toggleSelect() else onBack() },
                actions = {
                    EpHeaderTextAction(
                        text = AlbumText.RECYCLE,
                        color = palette.text2,
                        onClick = { onOpenWeb("/recycle", AlbumText.RECYCLE) },
                    )
                    EpHeaderIconAction(onClick = { reload() })
                },
            )
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (showPanel) {
                // 宽屏双栏:左栏紧凑相册行 + 右栏内嵌详情,两列各自滚动
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = if (wideList) 24.dp else 12.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 1560.dp)
                            .fillMaxWidth()
                            .weight(1f),
                    ) {
                        if (wideList) toolbar() else {
                            Row(
                                modifier = Modifier.epClickable { clearActive() }.height(48.dp).padding(horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                EpGlyphIcon(glyph = EpGlyph.ArrowLeft, tint = palette.text2, size = 16.dp)
                                Text("全部相册", color = palette.text, fontSize = 15.sp)
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            // 左:相册列表(只负责选择)
                            if (wideList) Column(
                                modifier = Modifier
                                    .width((configuration.screenWidthDp * 0.19f).coerceIn(180f, 280f).dp)
                                    .fillMaxHeight()
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                when {
                                    topAlbums.isNotEmpty() -> {
                                        topAlbums.forEach { album ->
                                            AlbumPaneRow(
                                                album = album,
                                                active = album.id == activeAlbumId,
                                                onClick = { selectAlbum(album.id) },
                                            )
                                        }
                                        Spacer(Modifier.height(12.dp))
                                    }
                                    loadError -> {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
                                            horizontalArrangement = Arrangement.Center,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = AlbumText.LOAD_FAILED,
                                                color = palette.text2,
                                                fontSize = 13.sp,
                                            )
                                            Spacer(Modifier.width(4.dp))
                                            Text(
                                                text = AlbumText.RETRY,
                                                color = palette.brand,
                                                fontSize = 13.sp,
                                                modifier = Modifier.epClickable { reload() }.padding(4.dp),
                                            )
                                        }
                                    }
                                    !loading -> {
                                        EmptyState(
                                            text = if (loggedIn) {
                                                AlbumText.EMPTY_ALBUM_HINT
                                            } else {
                                                AlbumText.NO_PUBLIC_ALBUM
                                            },
                                            modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                                        )
                                    }
                                    else -> {
                                        LoadingState(
                                            modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                                        )
                                    }
                                }
                            }
                            // 右:内嵌详情(受控 id,不走路由)
                            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                val currentId = activeAlbumId
                                if (currentId != null) {
                                    key(currentId) {
                                        AlbumDetailContent(
                                            albumId = currentId,
                                            initialName = activeAlbum?.name.orEmpty(),
                                            inline = true,
                                            onOpenChild = { id, _ -> selectAlbum(id) },
                                            onBack = { clearActive() },
                                            paneActions = {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                                ) {
                                                    val act = activeAlbum
                                                    if (act != null && canManage(act)) {
                                                        PaneActionButton(
                                                            glyph = EpGlyph.Edit,
                                                            tint = palette.text2,
                                                            onClick = { openEditor(act) },
                                                        )
                                                        PaneActionButton(
                                                            glyph = EpGlyph.Delete,
                                                            tint = palette.danger,
                                                            onClick = { pendingDelete = act },
                                                        )
                                                    }
                                                    PaneActionButton(
                                                        text = "✕",
                                                        tint = palette.text2,
                                                        onClick = { clearActive() },
                                                    )
                                                }
                                            },
                                            refreshSignal = detailRefresh,
                                            onAlbumChanged = { reload() },
                                        )
                                    }
                                } else {
                                    val shape = RoundedCornerShape(if (palette.isWarm) 16.dp else 10.dp)
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 240.dp)
                                            .clip(shape)
                                            .background(palette.card, shape)
                                            .border(1.dp, palette.border, shape),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = AlbumText.PICK_ALBUM_HINT,
                                            color = palette.text2,
                                            fontSize = 13.sp,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                // 窄屏 / 手机 / 平板多选:整宽列表或卡片网格
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .then(
                            if (device.isTablet) {
                                Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 16.dp)
                            } else {
                                Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 12.dp)
                            },
                        ),
                    horizontalAlignment = if (device.isTablet) Alignment.CenterHorizontally else Alignment.Start,
                ) {
                    Column(
                        modifier = if (device.isTablet) {
                            Modifier.widthIn(max = 1100.dp).fillMaxWidth()
                        } else {
                            Modifier.fillMaxWidth()
                        },
                    ) {
                        toolbar()
                        when {
                            loading && albums.isEmpty() && !loadError -> {
                                LoadingState(modifier = Modifier.fillMaxWidth().padding(vertical = 40.dp))
                            }
                            topAlbums.isNotEmpty() && viewMode == "list" -> {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    topAlbums.forEach { album ->
                                        AlbumListRow(
                                            album = album,
                                            selected = selectMode && selectedIds.contains(album.id),
                                            selectMode = selectMode,
                                            canLongPress = device.isPhone && !selectMode,
                                            onClick = { onAlbumClick(album) },
                                            onLongClick = { enterSelectWith(album.id) },
                                            onTogglePick = { togglePick(album) },
                                        )
                                    }
                                }
                            }
                            topAlbums.isNotEmpty() -> {
                                val card: @Composable (AlbumRow) -> Unit = { album ->
                                    AlbumGridCard(
                                        album = album,
                                        selected = selectMode && selectedIds.contains(album.id),
                                        selectMode = selectMode,
                                        manage = canManage(album),
                                        phone = device.isPhone,
                                        canLongPress = device.isPhone && !selectMode,
                                        onClick = { onAlbumClick(album) },
                                        onLongClick = { enterSelectWith(album.id) },
                                        onEdit = { openEditor(album) },
                                        onDelete = { pendingDelete = album },
                                    )
                                }
                                if (device.isPhone) {
                                    AlbumTwoColumnGrid(
                                        items = topAlbums,
                                        spacing = if (palette.isWarm) 18.dp else 10.dp,
                                    ) { album -> card(album) }
                                } else {
                                    EpAdaptiveGrid(
                                        items = topAlbums,
                                        minCellWidth = 220.dp,
                                        spacing = if (palette.isWarm) 18.dp else 16.dp,
                                    ) { album -> card(album) }
                                }
                            }
                            loadError -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = AlbumText.LOAD_FAILED,
                                        color = palette.text2,
                                        fontSize = 13.sp,
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = AlbumText.RETRY,
                                        color = palette.brand,
                                        fontSize = 13.sp,
                                        modifier = Modifier.epClickable { reload() }.padding(4.dp),
                                    )
                                }
                            }
                            else -> {
                                EmptyState(
                                    text = if (loggedIn) {
                                        AlbumText.EMPTY_ALBUM_HINT
                                    } else {
                                        AlbumText.NO_PUBLIC_ALBUM
                                    },
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                                )
                            }
                        }
                        // 双列末卡的删除按钮要能滚到聊天浮标上方，不挪动用户自己摆放的浮标。
                        val clearDock = device.isPhone && viewMode == "grid" && !selectMode &&
                            topAlbums.size % 2 == 0 &&
                            topAlbums.lastOrNull()?.let { canManage(it) } == true
                        Spacer(Modifier.height(if (clearDock) 12.dp + ChatNavState.actionInset else 12.dp))
                    }
                }
            }
        }
    }

    // ---------- 新建 / 编辑相册弹窗 ----------
    if (editorVisible) {
        EpDialog(
            title = if (editorId != null) AlbumText.EDIT_ALBUM else AlbumText.NEW_ALBUM,
            onDismiss = { if (!editorSaving) editorVisible = false },
            width = 420.dp,
            footer = {
                EpButton(
                    text = AlbumText.CANCEL,
                    onClick = { if (!editorSaving) editorVisible = false },
                    dialog = true,
                    enabled = !editorSaving,
                )
                EpButton(
                    text = AlbumText.SAVE,
                    onClick = { saveEditor() },
                    kind = EpButtonKind.Primary,
                    dialog = true,
                    loading = editorSaving,
                )
            },
        ) {
            EpField(label = AlbumText.ALBUM_NAME) {
                EpInput(
                    value = editorName,
                    onValueChange = { editorName = it },
                    placeholder = AlbumText.NAME_PLACEHOLDER,
                    singleLine = true,
                )
            }
            EpField(label = AlbumText.VISIBILITY) {
                VisibilityPickerButton(
                    value = editorVisibility,
                    onChange = { editorVisibility = it },
                    enabled = !editorSaving,
                )
            }
            if (needsAudience(editorVisibility)) {
                if (audLoading) {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(
                            color = palette.brand,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                } else if (audCanShare) {
                    AudiencePicker(
                        selected = audSelected,
                        families = audFamilies,
                        onToggle = { id ->
                            audSelected = if (id in audSelected) {
                                audSelected.filter { it != id }
                            } else {
                                audSelected + id
                            }
                        },
                    )
                } else {
                    Text(
                        text = AlbumText.CAN_SHARE_FALSE,
                        color = palette.text2,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                    )
                }
            }
        }
    }

    // ---------- 删除相册确认 ----------
    val deleteTarget = pendingDelete
    if (deleteTarget != null) {
        val message = if (deleteTarget.sourceDeviceId != null) {
            albumFormat(
                AlbumText.UNMAP_CONFIRM,
                deleteTarget.name,
                deleteTarget.sourceDeviceName.orEmpty(),
            )
        } else {
            albumFormat(AlbumText.DELETE_CONFIRM, deleteTarget.name)
        }
        EpConfirmDialog(
            title = AlbumText.TIP,
            message = message,
            onDismiss = { if (!deletingAlbum) pendingDelete = null },
            onConfirm = { confirmDeleteAlbum() },
            busy = deletingAlbum,
        )
    }

    // ---------- 批量删除确认 ----------
    if (batchConfirmVisible) {
        EpConfirmDialog(
            title = AlbumText.TIP,
            message = batchConfirmMessage,
            onDismiss = { if (!batchDeleting) batchConfirmVisible = false },
            onConfirm = { confirmBatchDelete() },
            busy = batchDeleting,
        )
    }

    // ---------- 从设备同步 / 照片瀑布 ----------
    if (syncVisible) {
        AlbumSyncDialog(
            onDismiss = { syncVisible = false },
            onSynced = { reload() },
            target = "album",
        )
    }
    if (cascadeVisible) {
        AlbumPhotoCascade(
            loggedIn = loggedIn,
            onClose = { cascadeVisible = false },
        )
    }
}

// ---------- 相册 DTO → 对外 AlbumItem ----------

private fun AlbumRow.toAlbumItem(): AlbumItem = AlbumItem(
    id = id,
    name = name,
    type = type,
    visibility = visibility,
    coverPhotoUrl = coverPhotoUrl,
    cover = cover,
    photoCount = photoCount,
    totalPhotoCount = totalPhotoCount,
    childCount = childCount,
    parentId = parentId,
    readOnly = readOnly,
    sharedFrom = sharedFrom?.let { sharedFromText(it) },
    createdAt = createdAt,
)

// ---------- 工具栏筛选下拉 ----------

@Composable
private fun AlbumFilterDropdown(
    value: String,
    placeholder: String,
    options: List<Pair<String, String>>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    var open by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(8.dp)
    val label = if (value.isBlank()) placeholder else options.firstOrNull { it.first == value }?.second ?: placeholder
    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(shape)
                .background(if (palette.isDark) palette.card2.copy(alpha = 0.6f) else palette.card, shape)
                .border(1.dp, palette.border, shape)
                .epClickable { open = true }
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = label,
                color = if (value.isBlank()) palette.text2 else palette.text,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            WebGlyphIcon(WebGlyph.ChevronDown, palette.text3, size = 12.dp)
        }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
        ) {
            options.forEach { (v, l) ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = l,
                            color = if (v == value) palette.brand else palette.text,
                            fontSize = 13.sp,
                            fontWeight = if (v == value) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    },
                    onClick = {
                        onSelect(v)
                        open = false
                    },
                )
            }
        }
    }
}

// ---------- 宽屏左栏相册行 ----------

@Composable
private fun AlbumPaneRow(
    album: AlbumRow,
    active: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (active) palette.leafWash else Color.Transparent, shape)
            .border(1.dp, if (active) palette.leaf else Color.Transparent, shape)
            .epClickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(palette.card2),
        ) {
            AlbumPhotoThumb(
                url = albumCoverRaw(album),
                alt = album.name,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = album.name,
                color = palette.text,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            album.sharedFrom?.let { s ->
                Text(
                    text = sharedFromText(s),
                    color = palette.accent,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = albumFormat(AlbumText.PHOTO_COUNT, album.totalPhotoCount ?: album.photoCount ?: 0),
                color = palette.text2,
                fontSize = 12.sp,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun PaneActionButton(
    tint: Color,
    onClick: () -> Unit,
    glyph: EpGlyph? = null,
    text: String? = null,
) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(8.dp))
            .semantics {
                contentDescription = when (glyph) {
                    EpGlyph.Edit -> AlbumText.EDIT_ALBUM
                    EpGlyph.Delete -> "删除相册"
                    else -> AlbumText.CLOSE
                }
            }
            .epClickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (glyph != null) {
            EpGlyphIcon(glyph = glyph, tint = tint, size = 15.dp)
        } else if (text != null) {
            Text(
                text = text,
                color = tint,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

// ---------- 列表视图相册行 ----------

@Composable
private fun AlbumListRow(
    album: AlbumRow,
    selected: Boolean,
    selectMode: Boolean,
    canLongPress: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onTogglePick: () -> Unit,
) {
    val palette = LocalPalette.current
    val haptic = LocalHapticFeedback.current
    val shape = RoundedCornerShape(12.dp)
    val total = album.totalPhotoCount ?: album.photoCount ?: 0
    val meta = buildString {
        append(albumFormat(AlbumText.PHOTO_COUNT, total))
        val date = albumDate(album.createdAt)
        if (date.isNotBlank()) append(" · $date")
        album.sourceDeviceName?.takeIf { it.isNotBlank() }?.let { append(" · $it") }
    }
    val edgeColor = if (selectMode && selected) palette.leaf else palette.border
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selectMode && selected) palette.leafWash else palette.card, shape)
            .border(if (selectMode && selected) 1.5.dp else 1.dp, edgeColor, shape)
            .then(
                if (canLongPress) {
                    Modifier.combinedClickable(
                        onClick = onClick,
                        onLongClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onLongClick()
                        },
                    )
                } else {
                    Modifier.epClickable(onClick = onClick)
                },
            )
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (selectMode) {
            AlbumPickBadge(
                selected = selected,
                modifier = Modifier.epClickable { onTogglePick() },
            )
        }
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(palette.card2),
        ) {
            AlbumPhotoThumb(
                url = albumCoverRaw(album),
                alt = album.name,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = album.name,
                color = palette.text,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = meta,
                color = palette.text2,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (!selectMode) {
            AlbumVisBadge(visibility = albumVisibility(album))
        }
    }
}

// ---------- 网格视图相册卡片 ----------

@Composable
private fun AlbumGridCard(
    album: AlbumRow,
    selected: Boolean,
    selectMode: Boolean,
    manage: Boolean,
    phone: Boolean,
    canLongPress: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val palette = LocalPalette.current
    val haptic = LocalHapticFeedback.current
    val shape = RoundedCornerShape(if (palette.isWarm) 16.dp else 10.dp)
    val total = album.totalPhotoCount ?: album.photoCount ?: 0
    val childCount = album.childCount ?: 0
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (palette.isWarm) Modifier.shadow(5.dp, shape) else Modifier)
            .clip(shape)
            .background(palette.card, shape)
            .border(
                if (selectMode && selected) 2.dp else 1.dp,
                if (selectMode && selected) palette.leaf else palette.border,
                shape,
            )
            .then(
                if (canLongPress) {
                    Modifier.combinedClickable(
                        onClick = onClick,
                        onLongClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onLongClick()
                        },
                    )
                } else {
                    Modifier.epClickable(onClick = onClick)
                },
            )
            .then(if (palette.isWarm) Modifier.padding(if (phone) 12.dp else 20.dp) else Modifier),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(if (palette.isWarm) 1f else 4f / 3f)
                .background(palette.card2),
        ) {
            AlbumPhotoThumb(
                url = albumCoverRaw(album),
                alt = album.name,
                modifier = Modifier.fillMaxSize(),
            )
            if (!selectMode) {
                AlbumVisBadge(
                    visibility = albumVisibility(album),
                    modifier = Modifier.align(Alignment.TopStart).padding(10.dp),
                )
            }
            album.sharedFrom?.let { s ->
                AlbumPill(
                    text = sharedFromText(s),
                    tint = Color.White,
                    bg = palette.brand.copy(alpha = 0.85f),
                    modifier = Modifier.align(Alignment.BottomStart).padding(10.dp),
                )
            }
            album.sourceDeviceName?.takeIf { it.isNotBlank() }?.let { deviceName ->
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.Black.copy(alpha = 0.5f))
                        .padding(horizontal = 10.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    SyncStatusDot(status = album.syncStatus ?: "OFFLINE")
                    Text(
                        text = deviceName,
                        color = Color.White,
                        fontSize = 11.sp,
                        maxLines = 1,
                    )
                }
            }
            AlbumPill(
                text = albumFormat(AlbumText.PHOTO_COUNT, total),
                modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp),
            )
            if (childCount > 0) {
                AlbumPill(
                    text = albumFormat(AlbumText.SUB_ALBUM_COUNT, childCount),
                    modifier = Modifier.align(Alignment.BottomStart).padding(10.dp),
                )
            }
            if (selectMode) {
                AlbumPickBadge(
                    selected = selected,
                    modifier = Modifier.align(Alignment.TopStart).padding(10.dp),
                )
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (palette.isWarm) 4.dp else 14.dp)
                .padding(top = 12.dp, bottom = 4.dp),
        ) {
            Text(
                text = album.name,
                color = palette.text,
                fontSize = if (phone) 14.sp else 15.sp,
                lineHeight = 19.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val date = albumDate(album.createdAt)
            if (date.isNotBlank()) {
                Text(
                    text = date,
                    color = palette.text2,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    modifier = Modifier.padding(top = 4.dp),
                    maxLines = 1,
                )
            }
        }
        if (!selectMode && manage) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = if (palette.isWarm) 0.dp else 8.dp, vertical = 2.dp),
                horizontalArrangement = if (phone) Arrangement.Center else Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .semantics { contentDescription = AlbumText.EDIT_ALBUM }
                        .epClickable { onEdit() },
                    contentAlignment = Alignment.Center,
                ) {
                    EpGlyphIcon(glyph = EpGlyph.Edit, tint = palette.text2, size = 15.dp)
                }
                Spacer(Modifier.width(4.dp))
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .semantics { contentDescription = "删除相册" }
                        .epClickable { onDelete() },
                    contentAlignment = Alignment.Center,
                ) {
                    EpGlyphIcon(glyph = EpGlyph.Delete, tint = palette.danger, size = 15.dp)
                }
            }
        }
    }
}
