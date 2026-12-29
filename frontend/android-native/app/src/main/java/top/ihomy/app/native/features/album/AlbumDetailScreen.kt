@file:OptIn(
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)

package top.ihomy.app.nativeclient.features.album

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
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
import top.ihomy.app.nativeclient.core.design.EpCard
import top.ihomy.app.nativeclient.core.design.EpConfirmDialog
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.EpGlyph
import top.ihomy.app.nativeclient.core.design.EpGlyphIcon
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.EpTag
import top.ihomy.app.nativeclient.core.design.EpTagKind
import top.ihomy.app.nativeclient.core.design.EmptyState
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.PageHeader
import top.ihomy.app.nativeclient.features.chat.ChatPickItem
import top.ihomy.app.nativeclient.features.chat.shareChatObject
import top.ihomy.app.nativeclient.core.net.decodeEnvelopeData
import top.ihomy.app.nativeclient.core.design.WebGlyph
import top.ihomy.app.nativeclient.core.design.WebGlyphIcon
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.design.paperGround
import top.ihomy.app.nativeclient.core.design.paperSurface
import top.ihomy.app.nativeclient.core.models.AudiencePayload
import top.ihomy.app.nativeclient.core.models.AudienceResponse
import top.ihomy.app.nativeclient.core.models.AudienceSaveResponse
import top.ihomy.app.nativeclient.core.models.ShareDefaultsResponse
import top.ihomy.app.nativeclient.core.models.ShareFamily
import top.ihomy.app.nativeclient.core.models.SharedFrom
import top.ihomy.app.nativeclient.core.theme.Palette
import androidx.compose.ui.unit.Dp

/**
 * 相册详情页(整页):1:1 对照 frontend/src/views/album/AlbumDetail.vue。
 * 公开签名与 MainShell / Navigation 的调用保持兼容;内部可继续下钻子相册并支持返回栈。
 */
@Composable
fun AlbumDetailScreen(
    albumId: Long,
    initialName: String,
    onBack: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
    photoKey: String? = null,
) {
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    val path = remember(albumId, photoKey) { mutableStateListOf(albumId to initialName) }
    val pendingPhoto = remember(albumId, photoKey) { mutableStateOf(photoKey) }
    val activeId = path.last().first
    val activeName = path.last().second.ifBlank { AlbumText.TITLE }

    fun handleBack() {
        if (path.size > 1) {
            path.removeAt(path.lastIndex)
        } else {
            onBack()
        }
    }

    fun openAlbum(id: Long, name: String) {
        if (id == activeId) return
        val existing = path.indexOfFirst { it.first == id }
        if (existing >= 0) {
            while (path.size > existing + 1) path.removeAt(path.lastIndex)
        } else {
            path.add(id to name)
        }
    }

    fun updateTitle(id: Long, name: String) {
        val index = path.indexOfFirst { it.first == id }
        if (index >= 0 && name.isNotBlank()) path[index] = id to name
    }

    BackHandler { handleBack() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .then(if (!device.isTablet) Modifier.paperGround(palette) else Modifier),
    ) {
        if (!device.isTablet) {
            PageHeader(
                title = "相册详情",
                onBack = { handleBack() },
            )
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            key(activeId) {
                AlbumDetailContent(
                    albumId = activeId,
                    initialName = activeName,
                    photoKey = if (path.size == 1) pendingPhoto.value else null,
                    onPhotoKeyHandled = { pendingPhoto.value = null },
                    inline = false,
                    onOpenChild = { id, name -> openAlbum(id, name) },
                    onBack = { onBack() },
                    onTitleChange = { updateTitle(activeId, it) },
                )
            }
        }
    }
}

/**
 * 详情内容本体:整页(AlbumDetailScreen 内)与宽屏右栏(inline = true)共用。
 * 所有照片/子相册/备注/AI/分享范围/移动/删除交互都在这里,状态随 albumId 重建(调用方以 key(albumId) 包裹)。
 */
@Composable
internal fun AlbumDetailContent(
    albumId: Long,
    initialName: String,
    shareToken: String? = null,
    inline: Boolean = false,
    onOpenChild: (Long, String) -> Unit = { _, _ -> },
    onBack: () -> Unit = {},
    paneActions: (@Composable () -> Unit)? = null,
    refreshSignal: Int = 0,
    onAlbumChanged: () -> Unit = {},
    onTitleChange: ((String) -> Unit)? = null,
    sharedView: Boolean = false,
    photoKey: String? = null,
    onPhotoKeyHandled: () -> Unit = {},
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val loggedIn = env.session.isLoggedIn
    val isOwner = env.session.isOwner
    val user = env.session.currentUserSnapshot()

    var detail by remember { mutableStateOf<AlbumDetailDto?>(null) }
    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf(false) }
    var reloadKey by remember { mutableIntStateOf(0) }

    val album = detail?.album
    val photos = detail?.photos.orEmpty()
    val children = detail?.children.orEmpty()
    val parents = detail?.parents.orEmpty()
    val sharedFrom = detail?.sharedFrom ?: album?.sharedFrom
    val isMapped = album?.sourceDeviceId != null
    val readOnly = sharedView || !shareToken.isNullOrBlank() ||
        detail?.readOnly == true || album?.readOnly == true || sharedFrom != null
    val albumVis = album?.let { albumVisibility(it) } ?: "PUBLIC"
    val canManageAlbum = album != null && !readOnly && loggedIn && (isOwner || album.createdBy == user?.id)
    val canSharePhotos = albumVis == "CIRCLE"
    val shareBase = album?.let { albumShareBase(it) }.orEmpty()

    fun canManagePhoto(p: PhotoRow): Boolean =
        !isMapped && !readOnly && loggedIn && (isOwner || p.authorId == user?.id)

    // ---------- 视图模式(本机记忆) ----------
    var photoView by remember { mutableStateOf(readPhotoViewMode(context)) }
    var childView by remember { mutableStateOf(readChildViewMode(context)) }

    // ---------- 多选 ----------
    var selectMode by remember { mutableStateOf(false) }
    val selectedPhotoIds = remember { mutableStateListOf<Long>() }
    val selectedChildIds = remember { mutableStateListOf<Long>() }

    fun exitSelect() {
        selectMode = false
        selectedPhotoIds.clear()
    }

    fun toggleSelect() {
        if (selectMode) {
            selectMode = false
            selectedPhotoIds.clear()
        } else {
            selectMode = true
            selectedPhotoIds.clear()
        }
        selectedChildIds.clear()
    }

    fun togglePickPhoto(id: Long) {
        val index = selectedPhotoIds.indexOf(id)
        if (index >= 0) selectedPhotoIds.removeAt(index) else selectedPhotoIds.add(id)
    }

    fun togglePickChild(id: Long) {
        val index = selectedChildIds.indexOf(id)
        if (index >= 0) selectedChildIds.removeAt(index) else selectedChildIds.add(id)
    }

    fun selectAllPhotos() {
        selectedPhotoIds.clear()
        photos.forEach { selectedPhotoIds.add(it.id) }
    }

    fun enterSelectWithPhoto(p: PhotoRow) {
        if (!loggedIn || readOnly || selectMode) return
        selectedPhotoIds.clear()
        selectedPhotoIds.add(p.id)
        selectedChildIds.clear()
        selectMode = true
    }

    val selectSummary = when {
        selectedChildIds.isNotEmpty() && selectedPhotoIds.isNotEmpty() ->
            albumFormat(AlbumText.SELECTED_MIXED, selectedChildIds.size, selectedPhotoIds.size)
        selectedChildIds.isNotEmpty() ->
            albumFormat(AlbumText.SELECTED_ALBUMS, selectedChildIds.size)
        else -> albumFormat(AlbumText.SELECTED_COUNT, selectedPhotoIds.size)
    }

    // ---------- 上传 / 拍照 / 封面 ----------
    var uploading by remember { mutableStateOf(false) }
    var capturing by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }

    fun reload() {
        reloadKey += 1
    }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty() || uploading) return@rememberLauncherForActivityResult
        uploading = true
        scope.launch {
            try {
                uploadAlbumUris(env, context, albumId, uris)
                toast(context, AlbumText.UPLOAD_SUCCESS)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast(context, errorText(e))
            } finally {
                uploading = false
                reload()
                onAlbumChanged()
            }
        }
    }

    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    uploadAlbumCover(env, context, albumId, uri)
                    toast(context, AlbumText.SAVED)
                    reload()
                    onAlbumChanged()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    toast(context, errorText(e))
                }
            }
        }
    }

    val canCapture = remember(context) { hasCameraApp(context) }
    val launchCapture = rememberCameraCapture { file ->
        capturing = true
        try {
            uploadCameraPhoto(env, albumId, file)
            toast(context, AlbumText.UPLOAD_SUCCESS)
            reload()
            onAlbumChanged()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            toast(context, errorText(e, AlbumText.CAPTURE_FAILED))
        } finally {
            capturing = false
        }
    }

    fun refreshMapped() {
        val owner = albumSyncOwner(env) ?: return
        if (refreshing || readOnly || !isOwner || !isMapped) return
        refreshing = true
        env.scope.launch {
            try {
                if (owner != albumSyncOwner(env)) return@launch
                val task = env.api.post<AlbumSyncStart>("/album/$albumId/refresh")
                check(task.taskId > 0L) { "未取得刷新任务编号" }
                AlbumSyncStore.watch(env, context, task.taskId, owner)
                if (owner == albumSyncOwner(env)) toast(context, AlbumText.REFRESH_STARTED)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (owner == albumSyncOwner(env)) toast(context, errorText(e))
            } finally {
                refreshing = false
            }
        }
    }

    fun copyAlbumShare() {
        if (shareBase.isBlank()) return
        val ok = copyToClipboard(context, shareBase)
        toast(context, if (ok) AlbumText.LINK_COPIED else AlbumText.COPY_FAILED)
    }

    // ---------- AI 标题描述状态 ----------
    var aiAvailable by remember { mutableStateOf(false) }
    var aiEnabled by remember { mutableStateOf(false) }
    var aiBatchRunning by remember { mutableStateOf(false) }
    var aiStateLoaded by remember { mutableStateOf(false) }

    // ---------- 查看器 ----------
    var viewerIndex by remember { mutableStateOf<Int?>(null) }

    // ---------- 备注 / AI 编辑 ----------
    var descVisible by remember { mutableStateOf(false) }
    var descPhotoId by remember { mutableStateOf<Long?>(null) }
    var descTitle by remember { mutableStateOf("") }
    var descValue by remember { mutableStateOf("") }
    var descGenerating by remember { mutableStateOf(false) }
    var descSaving by remember { mutableStateOf(false) }

    fun openDesc(p: PhotoRow) {
        descPhotoId = p.id
        descTitle = p.title.orEmpty()
        descValue = p.description.orEmpty()
        descVisible = true
    }

    fun generateIntoEditor() {
        val pid = descPhotoId ?: return
        if (descGenerating) return
        descGenerating = true
        scope.launch {
            try {
                val query: Map<String, String?> = mapOf("preview" to "true")
                val r = env.api.post<AiCaptionPreview>("/photo/$pid/ai-caption", query)
                if (!r.title.isNullOrEmpty()) descTitle = r.title
                if (!r.description.isNullOrEmpty()) descValue = r.description
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast(context, errorText(e))
            } finally {
                descGenerating = false
            }
        }
    }

    fun openAiCaption(p: PhotoRow) {
        openDesc(p)
        generateIntoEditor()
    }

    fun saveDesc() {
        val pid = descPhotoId ?: return
        if (descSaving) return
        descSaving = true
        scope.launch {
            try {
                env.api.put<Unit, PhotoUpdatePayload>(
                    "/photo/$pid",
                    PhotoUpdatePayload(title = descTitle, description = descValue),
                )
                toast(context, AlbumText.SAVED)
                descVisible = false
                reload()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast(context, errorText(e))
            } finally {
                descSaving = false
            }
        }
    }

    // ---------- 单张照片分享范围(亲友圈) ----------
    var audVisible by remember { mutableStateOf(false) }
    var audLoading by remember { mutableStateOf(false) }
    var audPhotoId by remember { mutableStateOf<Long?>(null) }
    var audFamilies by remember { mutableStateOf<List<ShareFamily>>(emptyList()) }
    var audSelected by remember { mutableStateOf<List<Long>>(emptyList()) }
    var audCanShare by remember { mutableStateOf(false) }
    var audSaving by remember { mutableStateOf(false) }
    var shareDefaults by remember(user?.familyId) { mutableStateOf<ShareDefaultsResponse?>(null) }

    fun openPhotoAudience(p: PhotoRow) {
        audVisible = true
        audLoading = true
        audPhotoId = p.id
        audSelected = emptyList()
        audCanShare = false
        audFamilies = emptyList()
        scope.launch {
            try {
                val defaults = shareDefaults
                    ?: env.api.get<ShareDefaultsResponse>("/family/share-default").also { shareDefaults = it }
                audFamilies = defaults.families
                val data = env.api.get<AudienceResponse>("/photo/${p.id}/audience")
                audSelected = data.selectedFamilyIds
                audCanShare = data.canShare
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                audCanShare = false
            } finally {
                audLoading = false
            }
        }
    }

    fun savePhotoAudience() {
        val pid = audPhotoId ?: return
        if (audSaving) return
        audSaving = true
        scope.launch {
            try {
                val picked = audSelected.toList()
                val res = env.api.put<AudienceSaveResponse, AudiencePayload>(
                    "/photo/$pid/audience",
                    AudiencePayload(picked),
                )
                audVisible = false
                reload()
                if (picked.isNotEmpty() && res.targetCount == 0) {
                    toast(context, AlbumText.AUDIENCE_NO_TARGET)
                } else {
                    toast(context, AlbumText.SAVED)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast(context, errorText(e))
            } finally {
                audSaving = false
            }
        }
    }

    // ---------- 单张 / 批量删除 ----------
    var pendingPhotoDelete by remember { mutableStateOf<PhotoRow?>(null) }
    var deleteFromViewer by remember { mutableStateOf(false) }
    var deletingPhoto by remember { mutableStateOf(false) }

    var batchConfirmVisible by remember { mutableStateOf(false) }
    var batchDeleting by remember { mutableStateOf(false) }

    fun askDeletePhoto(p: PhotoRow, fromViewer: Boolean = false) {
        deleteFromViewer = fromViewer
        pendingPhotoDelete = p
    }

    fun confirmDeletePhoto() {
        val p = pendingPhotoDelete ?: return
        if (deletingPhoto) return
        deletingPhoto = true
        scope.launch {
            try {
                env.api.delete<Unit>("/photo/${p.id}")
                toast(context, AlbumText.DELETED)
                if (deleteFromViewer) viewerIndex = null
                reload()
                onAlbumChanged()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast(context, errorText(e))
            } finally {
                deletingPhoto = false
                pendingPhotoDelete = null
            }
        }
    }

    fun confirmBatchDelete() {
        if (batchDeleting) return
        val childIds = selectedChildIds.toList()
        val photoIds = selectedPhotoIds.toList()
        batchDeleting = true
        scope.launch {
            try {
                childIds.forEach { id -> env.api.delete<Unit>("/album/$id") }
                photoIds.forEach { id -> env.api.delete<Unit>("/photo/$id") }
                toast(context, AlbumText.DELETED)
                selectedPhotoIds.clear()
                selectedChildIds.clear()
                selectMode = false
                reload()
                onAlbumChanged()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast(context, errorText(e))
            } finally {
                batchDeleting = false
                batchConfirmVisible = false
            }
        }
    }

    // ---------- 批量移动 ----------
    var moveVisible by remember { mutableStateOf(false) }
    var moveLoading by remember { mutableStateOf(false) }
    var moveAlbums by remember { mutableStateOf<List<AlbumRow>>(emptyList()) }
    var moveTargetId by remember { mutableStateOf<Long?>(null) }
    var moveSearch by remember { mutableStateOf("") }
    var moveMoving by remember { mutableStateOf(false) }

    fun openMoveDialog() {
        moveVisible = true
        moveTargetId = null
        moveSearch = ""
        moveLoading = true
        scope.launch {
            try {
                val list = env.api.get<List<AlbumRow>>("/album/list")
                moveAlbums = list.filter { it.id != albumId }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                moveAlbums = emptyList()
            } finally {
                moveLoading = false
            }
        }
    }

    fun confirmMove() {
        val target = moveTargetId ?: return
        if (moveMoving) return
        val ids = selectedPhotoIds.toList()
        if (ids.isEmpty()) return
        moveMoving = true
        scope.launch {
            try {
                val moved = env.api.put<Int, PhotoBatchMovePayload>(
                    "/photo/batch/move",
                    PhotoBatchMovePayload(photoIds = ids, albumId = target),
                )
                toast(context, albumFormat(AlbumText.MOVE_DONE, moved))
                moveVisible = false
                exitSelect()
                selectedChildIds.clear()
                reload()
                onAlbumChanged()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast(context, errorText(e))
            } finally {
                moveMoving = false
            }
        }
    }

    // ---------- 批量 AI 生成 ----------
    fun runAiCaptionBatch() {
        if (selectedPhotoIds.isEmpty() || aiBatchRunning) return
        if (selectedPhotoIds.size > 20) {
            toast(context, albumFormat(AlbumText.AI_CAPTION_TOO_MANY, 20))
            return
        }
        val ids = selectedPhotoIds.toList()
        aiBatchRunning = true
        scope.launch {
            try {
                val r = env.api.post<AiCaptionBatchResult, AiCaptionBatchPayload>(
                    "/photo/batch/ai-caption",
                    AiCaptionBatchPayload(photoIds = ids),
                )
                if (r.failed > 0) {
                    toast(context, albumFormat(AlbumText.AI_CAPTION_PARTIAL, r.updated, r.failed))
                } else {
                    toast(context, albumFormat(AlbumText.AI_CAPTION_DONE, r.updated))
                }
                exitSelect()
                selectedChildIds.clear()
                reload()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast(context, errorText(e))
            } finally {
                aiBatchRunning = false
            }
        }
    }

    // ---------- 加载 ----------
    val sharedMode = !shareToken.isNullOrBlank()
    LaunchedEffect(albumId, shareToken, reloadKey, refreshSignal) {
        loading = true
        loadError = false
        try {
            val path = if (sharedMode) "/album/shared/" + android.net.Uri.encode(shareToken!!) else "/album/$albumId"
            val data = if (loggedIn) env.api.get<AlbumDetailDto>(path)
            else decodeEnvelopeData<AlbumDetailDto>(env.http.get(path))
            detail = data
            if (data.album.id > 0L) {
                if (!sharedMode && !sharedView) {
                    writeLastAlbumId(context, albumMemoryKey(user?.id, user?.familyId), data.album.id)
                }
                onTitleChange?.invoke(data.album.name)
            }
            val dataReadOnly = sharedMode || sharedView || data.readOnly || data.album.readOnly ||
                (data.sharedFrom ?: data.album.sharedFrom) != null
            if (!aiStateLoaded) {
                aiStateLoaded = true
                if (!loggedIn || dataReadOnly) {
                    aiAvailable = false
                    aiEnabled = false
                } else {
                    try {
                        val s = env.api.get<AiCaptionStatus>("/photo/ai-caption")
                        aiAvailable = s.available
                        aiEnabled = s.enabled
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        aiAvailable = false
                        aiEnabled = false
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            loadError = true
        } finally {
            loading = false
        }
    }

    // 后台同步完成时自动刷新
    var lastSyncDone by remember { mutableIntStateOf(AlbumSyncStore.doneCount) }
    LaunchedEffect(AlbumSyncStore.doneCount) {
        if (AlbumSyncStore.doneCount != lastSyncDone) {
            lastSyncDone = AlbumSyncStore.doneCount
            reload()
        }
    }
    LaunchedEffect(Unit) {
        if (loggedIn && !sharedView && !sharedMode) AlbumSyncStore.restore(env, context)
    }

    val displayName = album?.name?.takeIf { it.isNotBlank() } ?: initialName.ifBlank { AlbumText.TITLE }
    val breadcrumbItems: List<Pair<String, (() -> Unit)?>> = buildList {
        add(AlbumText.FAMILY_TITLE to onBack)
        parents.forEach { p ->
            add(p.name to ({ onOpenChild(p.id, p.name) }))
        }
        add(displayName to null)
    }

    var moreMenuOpen by remember { mutableStateOf(false) }

    val openPhoto: (PhotoRow) -> Unit = { p ->
        if (selectMode) {
            togglePickPhoto(p.id)
        } else {
            val idx = photos.indexOfFirst { it.id == p.id }
            viewerIndex = if (idx >= 0) idx else 0
        }
    }

    val shareOwner = remember(detail) { albumSyncOwner(env) }
    val shareToChat: (PhotoRow) -> Unit = { p ->
        val destination = photoShareDestination(shareBase, p)
        if (shareOwner == null || shareOwner != albumSyncOwner(env)) {
            toast(context, "账号或家庭已切换，请重新打开相册")
        } else if (destination == null) {
            toast(context, AlbumText.PRIVATE_BLOCKED)
        } else if (loggedIn) {
            val ok = shareChatObject(
                ChatPickItem(
                    objType = "PHOTO", objId = p.id.toString(),
                    title = p.description?.takeIf { it.isNotBlank() } ?: p.title ?: "照片",
                    sub = "", cover = destination.cover,
                    url = destination.path,
                ),
            )
            if (ok) viewerIndex = null
            toast(context, if (ok) "已放入聊天草稿" else AlbumText.SHARE_FAILED)
        }
    }

    LaunchedEffect(photoKey, loading, detail) {
        if (photoKey == null || loading || detail == null) return@LaunchedEffect
        val index = photos.indexOfFirst { shareId(it.id) == photoKey }
        if (index >= 0) viewerIndex = index
        onPhotoKeyHandled()
    }

    val scroll = rememberScrollState()
    val positions = rememberPhotoPositions(
        albumId, photos, photoView, scroll,
        if (inline && !sharedView && !sharedMode) LocalAlbumBrowse.current?.photo else null,
    )
    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .then(
                    when {
                        inline -> Modifier
                        device.isTablet -> Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 16.dp)
                        else -> Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 12.dp)
                    },
                ),
            horizontalAlignment = if (!inline && device.isTablet) Alignment.CenterHorizontally else Alignment.Start,
        ) {
            Column(
                modifier = if (!inline && device.isTablet) {
                    Modifier.widthIn(max = 1100.dp).fillMaxWidth()
                } else {
                    Modifier.fillMaxWidth().then(positions?.content ?: Modifier)
                },
            ) {
                if (!inline && !device.isPhone && !palette.isWarm) {
                    AlbumBreadcrumb(items = breadcrumbItems)
                }

                // ---------- 相册头部卡片 ----------
                if (album != null && album.id > 0L) {
                    val headerInfo: @Composable () -> Unit = {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(if (device.isPhone) 10.dp else 16.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = displayName,
                                    color = palette.text,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                EpTag(
                                    text = visibilityLabel(albumVis),
                                    kind = if (albumVis == "PUBLIC") EpTagKind.Info else EpTagKind.Warning,
                                )
                                if (sharedFrom != null) {
                                    AlbumPill(
                                        text = sharedFromText(sharedFrom),
                                        tint = Color.White,
                                        bg = palette.brand.copy(alpha = 0.85f),
                                    )
                                }
                                if (isMapped) {
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(palette.bg2)
                                            .padding(horizontal = 10.dp, vertical = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        SyncStatusDot(status = album.syncStatus ?: "OFFLINE")
                                        Text(
                                            text = "${AlbumText.MAPPED_READ_ONLY} · ${album.sourceDeviceName.orEmpty()}",
                                            color = palette.text2,
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                        )
                                        if (!album.lastSyncedAt.isNullOrBlank()) {
                                            Text(
                                                text = "· ${AlbumText.LAST_SYNCED} ${albumTimeAgo(album.lastSyncedAt)}",
                                                color = palette.text2.copy(alpha = 0.7f),
                                                fontSize = 12.sp,
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = albumFormat(AlbumText.PHOTO_COUNT_LABEL, photos.size),
                                    color = palette.text2,
                                    fontSize = 13.sp,
                                )
                            }
                            album.description?.takeIf { it.isNotBlank() }?.let { desc ->
                                Text(
                                    text = desc,
                                    color = palette.text2,
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp,
                                    modifier = Modifier.padding(top = 8.dp),
                                )
                            }
                        }
                    }

                    val headerActions: @Composable (Dp) -> Unit = { available ->
                        val compact = device.isPhone || available < 680.dp
                        val canCopyLink = albumVis == "PUBLIC" && !album.shareToken.isNullOrBlank()
                        val captureAllowed = canCapture && loggedIn && !isMapped && !readOnly
                        val cameraInMenu = captureAllowed && available < (if (paneActions != null) 560.dp else 354.dp)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(if (device.isPhone) 6.dp else 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (!selectMode && !readOnly) {
                                top.ihomy.app.nativeclient.features.touch.TouchBind("ALBUM", albumId.toString())
                            }
                            if (selectMode) {
                                Text(
                                    text = selectSummary,
                                    color = palette.text2,
                                    fontSize = 13.sp,
                                    modifier = Modifier.padding(end = 4.dp, top = 4.dp),
                                )
                                EpButton(
                                    modifier = Modifier.heightIn(min = 48.dp),
                                    text = AlbumText.SELECT_ALL,
                                    onClick = { selectAllPhotos() },
                                    small = device.isPhone,
                                    enabled = !batchDeleting && !moveMoving,
                                )
                                EpButton(
                                    modifier = Modifier.heightIn(min = 48.dp),
                                    text = AlbumText.CANCEL_SELECT,
                                    onClick = { toggleSelect() },
                                    small = device.isPhone,
                                    enabled = !batchDeleting && !moveMoving,
                                )
                                if (!isMapped && !readOnly) {
                                    EpButton(
                                        modifier = Modifier.heightIn(min = 48.dp),
                                        text = AlbumText.MOVE_SELECTED,
                                        onClick = { openMoveDialog() },
                                        small = device.isPhone,
                                        enabled = selectedPhotoIds.isNotEmpty(),
                                        loading = moveMoving,
                                    )
                                }
                                if (aiAvailable && !isMapped && !readOnly) {
                                    EpButton(
                                        modifier = Modifier.heightIn(min = 48.dp),
                                        text = AlbumText.AI_CAPTION_SELECTED,
                                        onClick = { runAiCaptionBatch() },
                                        small = device.isPhone,
                                        enabled = selectedPhotoIds.isNotEmpty(),
                                        loading = aiBatchRunning,
                                    )
                                }
                                EpButton(
                                    modifier = Modifier.heightIn(min = 48.dp),
                                    text = AlbumText.DELETE_SELECTED,
                                    onClick = { batchConfirmVisible = true },
                                    kind = EpButtonKind.Danger,
                                    small = device.isPhone,
                                    enabled = selectedChildIds.isNotEmpty() || selectedPhotoIds.isNotEmpty(),
                                    loading = batchDeleting,
                                )
                            } else {
                                if (photos.isNotEmpty()) {
                                    AlbumViewToggle(
                                        mode = photoView,
                                        onChange = {
                                            photoView = it
                                            writePhotoViewMode(context, it)
                                        },
                                        gridTitle = AlbumText.VIEW_GRID,
                                        listTitle = AlbumText.VIEW_LIST,
                                    )
                                }
                                if (children.isNotEmpty()) {
                                    AlbumViewToggle(
                                        mode = childView,
                                        onChange = {
                                            childView = it
                                            writeChildViewMode(context, it)
                                        },
                                        gridTitle = AlbumText.GRID_VIEW,
                                        listTitle = AlbumText.LIST_VIEW,
                                    )
                                }
                                if (isMapped && isOwner && !sharedView && !sharedMode) {
                                    EpButton(
                                        modifier = Modifier.heightIn(min = 48.dp),
                                        text = AlbumText.REFRESH,
                                        onClick = { refreshMapped() },
                                        small = device.isPhone,
                                        loading = refreshing,
                                    )
                                }
                                if (!compact) {
                                    if (canManageAlbum) {
                                        EpButton(
                                            modifier = Modifier.heightIn(min = 48.dp),
                                            text = AlbumText.SET_COVER,
                                            onClick = { coverPicker.launch("image/*") },
                                        )
                                    }
                                    if (canManageAlbum && ((photos.isNotEmpty() && !isMapped) || children.isNotEmpty())) {
                                        EpButton(
                                            modifier = Modifier.heightIn(min = 48.dp),
                                            text = AlbumText.SELECT,
                                            onClick = { toggleSelect() },
                                        )
                                    }
                                    if (canCopyLink) {
                                        EpButton(
                                            modifier = Modifier.heightIn(min = 48.dp),
                                            text = AlbumText.SHARE,
                                            onClick = { copyAlbumShare() },
                                        )
                                    }
                                } else if (canManageAlbum || canCopyLink || cameraInMenu) {
                                    Box {
                                        EpButton(
                                            modifier = Modifier.heightIn(min = 48.dp),
                                            text = AlbumText.MORE,
                                            onClick = { moreMenuOpen = true },
                                            small = true,
                                        )
                                        DropdownMenu(
                                            expanded = moreMenuOpen,
                                            onDismissRequest = { moreMenuOpen = false },
                                        ) {
                                            if (canManageAlbum) {
                                                DropdownMenuItem(
                                                    text = { Text(AlbumText.SET_COVER, fontSize = 13.sp) },
                                                    onClick = {
                                                        moreMenuOpen = false
                                                        coverPicker.launch("image/*")
                                                    },
                                                )
                                            }
                                            if (canManageAlbum && ((photos.isNotEmpty() && !isMapped) || children.isNotEmpty())) {
                                                DropdownMenuItem(
                                                    text = { Text(AlbumText.SELECT, fontSize = 13.sp) },
                                                    onClick = {
                                                        moreMenuOpen = false
                                                        toggleSelect()
                                                    },
                                                )
                                            }
                                            if (cameraInMenu) {
                                                DropdownMenuItem(
                                                    text = { Text(AlbumText.TAKE_PHOTO, fontSize = 13.sp) },
                                                    enabled = !capturing,
                                                    onClick = {
                                                        moreMenuOpen = false
                                                        launchCapture()
                                                    },
                                                )
                                            }
                                            if (canCopyLink) {
                                                DropdownMenuItem(
                                                    text = { Text(AlbumText.SHARE, fontSize = 13.sp) },
                                                    onClick = {
                                                        moreMenuOpen = false
                                                        copyAlbumShare()
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }
                                if (loggedIn && !isMapped && !readOnly) {
                                    EpButton(
                                        modifier = Modifier.heightIn(min = 48.dp),
                                        text = AlbumText.UPLOAD_PHOTOS,
                                        onClick = { photoPicker.launch(arrayOf("image/*", "video/*")) },
                                        kind = EpButtonKind.Primary,
                                        small = device.isPhone,
                                        loading = uploading,
                                    )
                                }
                                if (captureAllowed && !cameraInMenu) {
                                    EpButton(
                                        modifier = Modifier.heightIn(min = 48.dp),
                                        text = AlbumText.TAKE_PHOTO,
                                        onClick = { launchCapture() },
                                        small = device.isPhone,
                                        loading = capturing,
                                    )
                                }
                            }
                            paneActions?.invoke()
                        }
                    }

                    EpCard(
                        modifier = Modifier.padding(bottom = 16.dp),
                        padding = PaddingValues(
                            horizontal = if (device.isPhone) 12.dp else 16.dp,
                            vertical = if (device.isPhone) 12.dp else 10.dp,
                        ),
                    ) {
                        BoxWithConstraints(Modifier.fillMaxWidth()) {
                            val panelWidth = maxWidth
                            if (device.isPhone || panelWidth < 740.dp || selectMode) {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    headerInfo()
                                    headerActions(panelWidth)
                                }
                            } else {
                                val actionWidth = panelWidth - 180.dp
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                                ) {
                                    Box(modifier = Modifier.weight(1f)) { headerInfo() }
                                    Box(Modifier.widthIn(max = actionWidth)) { headerActions(actionWidth) }
                                }
                            }
                        }
                    }
                }

                // ---------- 子相册 ----------
                if (children.isNotEmpty()) {
                    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 20.dp)) {
                        if (childView == "grid") {
                            EpAdaptiveGrid(
                                items = children,
                                minCellWidth = 150.dp,
                                spacing = 14.dp,
                            ) { child ->
                                DetailChildGridTile(
                                    child = child,
                                    selected = selectMode && child.id in selectedChildIds,
                                    selectMode = selectMode,
                                    onClick = {
                                        if (selectMode) togglePickChild(child.id) else onOpenChild(child.id, child.name)
                                    },
                                )
                            }
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                children.forEach { child ->
                                    DetailChildListRow(
                                        child = child,
                                        selected = selectMode && child.id in selectedChildIds,
                                        selectMode = selectMode,
                                        onClick = {
                                            if (selectMode) togglePickChild(child.id) else onOpenChild(child.id, child.name)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                // ---------- 照片区 ----------
                Column(modifier = Modifier.fillMaxWidth().padding(top = 20.dp)) {
                    if (loading && detail == null) {
                        LoadingState(modifier = Modifier.fillMaxWidth().padding(vertical = 40.dp))
                    } else {
                        if (photos.isNotEmpty() && photoView == "list") {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                photos.forEach { p ->
                                    DetailPhotoListRow(
                                        modifier = positions?.item(p.id) ?: Modifier,
                                        photo = p,
                                        selected = selectMode && p.id in selectedPhotoIds,
                                        selectMode = selectMode,
                                        canManage = !selectMode && canManagePhoto(p),
                                        aiAvailable = aiAvailable,
                                        canSharePhotos = canSharePhotos,
                                        canLongPress = loggedIn && !readOnly,
                                        onClick = { openPhoto(p) },
                                        onLongClick = { enterSelectWithPhoto(p) },
                                        onTogglePick = { togglePickPhoto(p.id) },
                                        onEditNote = { openDesc(p) },
                                        onAiCaption = { openAiCaption(p) },
                                        onShare = { openPhotoAudience(p) },
                                        onDelete = { askDeletePhoto(p) },
                                    )
                                }
                            }
                        } else if (photos.isNotEmpty()) {
                            val cardContent: @Composable (PhotoRow) -> Unit = { p ->
                                DetailPhotoGridCard(
                                    modifier = positions?.item(p.id) ?: Modifier,
                                    photo = p,
                                    albumName = displayName,
                                    selected = selectMode && p.id in selectedPhotoIds,
                                    selectMode = selectMode,
                                    canManage = canManagePhoto(p),
                                    aiAvailable = aiAvailable,
                                    canSharePhotos = canSharePhotos,
                                    canLongPress = loggedIn && !readOnly,
                                    onClick = { openPhoto(p) },
                                    onLongClick = { enterSelectWithPhoto(p) },
                                    onEditNote = { openDesc(p) },
                                    onAiCaption = { openAiCaption(p) },
                                    onShare = { openPhotoAudience(p) },
                                    onDelete = { askDeletePhoto(p) },
                                )
                            }
                            if (device.isPhone) {
                                AlbumTwoColumnGrid(
                                    items = photos,
                                    spacing = 6.dp,
                                ) { p -> cardContent(p) }
                            } else {
                                EpAdaptiveGrid(
                                    items = photos,
                                    minCellWidth = 200.dp,
                                    spacing = 14.dp,
                                ) { p -> cardContent(p) }
                            }
                        }

                        if (loadError) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(text = AlbumText.LOAD_FAILED, color = palette.text2, fontSize = 13.sp)
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = AlbumText.RETRY,
                                    color = palette.brand,
                                    fontSize = 13.sp,
                                    modifier = Modifier.epClickable { reload() }.padding(4.dp),
                                )
                            }
                        } else if (!loading && photos.isEmpty() && children.isEmpty()) {
                            EmptyState(
                                text = if (loggedIn) AlbumText.EMPTY_PHOTO_HINT else AlbumText.NO_PUBLIC_PHOTOS,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                            )
                        }
                    }
                    if (inline) Spacer(Modifier.height(24.dp))
                }
            }
        }

        // ---------- 查看器(删除确认弹窗挂在其后,保证盖在查看器之上) ----------
        val viewerIdx = viewerIndex
        if (viewerIdx != null && photos.isNotEmpty()) {
            AlbumPhotoViewer(
                photos = photos,
                initialIndex = viewerIdx.coerceIn(0, photos.lastIndex),
                shareBase = shareBase,
                loggedIn = loggedIn,
                canDeleteOf = { p -> canManagePhoto(p) },
                onClose = { viewerIndex = null },
                onDelete = { p -> askDeletePhoto(p, fromViewer = true) },
                onShareToChat = { p -> shareToChat(p) },
            )
        }

        // ---------- 移动到相册 ----------
        if (moveVisible) {
            EpDialog(
                title = AlbumText.MOVE_SELECTED,
                onDismiss = { if (!moveMoving) moveVisible = false },
                width = 420.dp,
                footer = {
                    EpButton(
                        text = AlbumText.CANCEL,
                        onClick = { if (!moveMoving) moveVisible = false },
                        dialog = true,
                        enabled = !moveMoving,
                    )
                    EpButton(
                        text = AlbumText.CONFIRM,
                        onClick = { confirmMove() },
                        kind = EpButtonKind.Primary,
                        dialog = true,
                        enabled = moveTargetId != null && !moveLoading,
                        loading = moveMoving,
                    )
                },
            ) {
                if (moveLoading) {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(72.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(color = palette.brand, strokeWidth = 2.5.dp, modifier = Modifier.size(24.dp))
                    }
                } else {
                    EpInput(
                        value = moveSearch,
                        onValueChange = { moveSearch = it },
                        placeholder = AlbumText.MOVE_TARGET_PLACEHOLDER,
                        singleLine = true,
                        clearable = true,
                        leading = {
                            WebGlyphIcon(WebGlyph.Search, palette.text3, size = 14.dp)
                        },
                    )
                    val filtered = if (moveSearch.isBlank()) {
                        moveAlbums
                    } else {
                        moveAlbums.filter { it.name.contains(moveSearch, ignoreCase = true) }
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .heightIn(max = 220.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        filtered.forEach { a ->
                            val picked = moveTargetId == a.id
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (picked) palette.leafWash else Color.Transparent)
                                    .epClickable { moveTargetId = a.id }
                                    .padding(horizontal = 10.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = a.name,
                                    color = if (picked) palette.leafInk else palette.text,
                                    fontSize = 13.sp,
                                    fontWeight = if (picked) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (picked) {
                                    EpGlyphIcon(EpGlyph.Check, tint = palette.leaf, size = 14.dp)
                                }
                            }
                        }
                    }
                }
            }
        }

        // ---------- 编辑照片备注(标题 + 描述 + AI 生成预览) ----------
        if (descVisible) {
            EpDialog(
                title = AlbumText.NOTE_TITLE,
                onDismiss = { if (!descSaving) descVisible = false },
                width = 480.dp,
                footer = {
                    if (aiAvailable) {
                        EpButton(
                            text = AlbumText.AI_CAPTION,
                            onClick = { generateIntoEditor() },
                            dialog = true,
                            loading = descGenerating,
                        )
                        Spacer(Modifier.weight(1f))
                    }
                    EpButton(
                        text = AlbumText.CANCEL,
                        onClick = { if (!descSaving) descVisible = false },
                        dialog = true,
                        enabled = !descSaving,
                    )
                    EpButton(
                        text = AlbumText.SAVE,
                        onClick = { saveDesc() },
                        kind = EpButtonKind.Primary,
                        dialog = true,
                        loading = descSaving,
                    )
                },
            ) {
                EpInput(
                    value = descTitle,
                    onValueChange = { descTitle = it },
                    placeholder = AlbumText.TITLE_PLACEHOLDER,
                    singleLine = true,
                    maxLength = 100,
                )
                Text(
                    text = "${descTitle.length}/100",
                    color = palette.text3,
                    fontSize = 11.sp,
                    modifier = Modifier.align(Alignment.End).padding(top = 2.dp, bottom = 10.dp),
                )
                EpInput(
                    value = descValue,
                    onValueChange = { descValue = it },
                    placeholder = AlbumText.NOTE_PLACEHOLDER,
                    singleLine = false,
                    minHeight = 84.dp,
                    maxLines = 4,
                )
            }
        }

        // ---------- 单张照片分享范围(亲友圈) ----------
        if (audVisible) {
            EpDialog(
                title = AlbumText.AUDIENCE_LABEL,
                onDismiss = { if (!audSaving) audVisible = false },
                width = 420.dp,
                footer = {
                    EpButton(
                        text = AlbumText.CANCEL,
                        onClick = { if (!audSaving) audVisible = false },
                        dialog = true,
                        enabled = !audSaving,
                    )
                    EpButton(
                        text = AlbumText.SAVE,
                        onClick = { savePhotoAudience() },
                        kind = EpButtonKind.Primary,
                        dialog = true,
                        enabled = !audLoading && audCanShare,
                        loading = audSaving,
                    )
                },
            ) {
                if (audLoading) {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(color = palette.brand, strokeWidth = 2.5.dp, modifier = Modifier.size(24.dp))
                    }
                } else if (audCanShare) {
                    AudiencePicker(
                        selected = audSelected,
                        families = audFamilies,
                        onToggle = { id ->
                            audSelected = if (id in audSelected) audSelected.filter { it != id } else audSelected + id
                        },
                    )
                } else {
                    Text(
                        text = AlbumText.CAN_SHARE_FALSE,
                        color = palette.text2,
                        fontSize = 13.sp,
                        lineHeight = 20.sp,
                    )
                }
            }
        }

        // ---------- 单张照片删除确认 ----------
        val deleteTarget = pendingPhotoDelete
        if (deleteTarget != null) {
            EpConfirmDialog(
                title = AlbumText.TIP,
                message = AlbumText.PHOTO_DELETE_CONFIRM,
                onDismiss = { if (!deletingPhoto) pendingPhotoDelete = null },
                onConfirm = { confirmDeletePhoto() },
                busy = deletingPhoto,
            )
        }

        // ---------- 批量删除确认(始终使用相册+照片混合文案,对齐 Web) ----------
        if (batchConfirmVisible) {
            EpConfirmDialog(
                title = AlbumText.TIP,
                message = albumFormat(
                    AlbumText.BATCH_MIXED_CONFIRM,
                    selectedChildIds.size,
                    selectedPhotoIds.size,
                ),
                onDismiss = { if (!batchDeleting) batchConfirmVisible = false },
                onConfirm = { confirmBatchDelete() },
                busy = batchDeleting,
            )
        }
    }
}

// ---------- 子相册卡片 / 行 ----------

@Composable
private fun DetailChildGridTile(
    child: AlbumChildRow,
    selected: Boolean,
    selectMode: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(if (palette.isWarm) 16.dp else 10.dp)
    val meta = buildString {
        append(albumFormat(AlbumText.PHOTO_COUNT, child.photoCount ?: 0))
        val sub = child.childCount ?: 0
        if (sub > 0) append(" · ${albumFormat(AlbumText.SUB_ALBUM_COUNT, sub)}")
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.card, shape)
            .border(if (selected) 2.dp else 1.dp, if (selected) palette.leaf else palette.border, shape)
            .epClickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(4f / 3f)
                .background(palette.card2),
        ) {
            AlbumPhotoThumb(
                url = child.cover ?: child.coverPhotoUrl ?: child.coverUrl,
                alt = child.name,
                modifier = Modifier.fillMaxSize(),
            )
            SyncStatusDot(
                status = child.syncStatus ?: "OFFLINE",
                modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
                withBorder = true,
            )
            if (selectMode) {
                AlbumPickBadge(
                    selected = selected,
                    modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
                )
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .paperSurface(palette, radius = 0)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = child.name,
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
    }
}

@Composable
private fun DetailChildListRow(
    child: AlbumChildRow,
    selected: Boolean,
    selectMode: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(if (palette.isWarm) 16.dp else 10.dp)
    val meta = buildString {
        append(albumFormat(AlbumText.PHOTO_COUNT, child.photoCount ?: 0))
        val sub = child.childCount ?: 0
        if (sub > 0) append(" · ${albumFormat(AlbumText.SUB_ALBUM_COUNT, sub)}")
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.card, shape)
            .border(if (selected) 2.dp else 1.dp, if (selected) palette.leaf else palette.border, shape)
            .epClickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(palette.card2),
        ) {
            AlbumPhotoThumb(
                url = child.cover ?: child.coverPhotoUrl ?: child.coverUrl,
                alt = child.name,
                modifier = Modifier.fillMaxSize(),
            )
            SyncStatusDot(
                status = child.syncStatus ?: "OFFLINE",
                modifier = Modifier.align(Alignment.BottomEnd),
                withBorder = true,
            )
            if (selectMode) {
                AlbumPickBadge(
                    selected = selected,
                    modifier = Modifier.align(Alignment.TopStart).padding(2.dp),
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = child.name,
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
    }
}

// ---------- 照片行(list 视图) ----------

@Composable
private fun DetailPhotoListRow(
    modifier: Modifier,
    photo: PhotoRow,
    selected: Boolean,
    selectMode: Boolean,
    canManage: Boolean,
    aiAvailable: Boolean,
    canSharePhotos: Boolean,
    onEditNote: () -> Unit,
    onAiCaption: () -> Unit,
    onShare: () -> Unit,
    canLongPress: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onTogglePick: () -> Unit,
    onDelete: () -> Unit,
) {
    val palette = LocalPalette.current
    val haptic = LocalHapticFeedback.current
    val shape = RoundedCornerShape(12.dp)
    val name = photo.title?.takeIf { it.isNotBlank() }
        ?: photo.description?.takeIf { it.isNotBlank() }
        ?: AlbumText.PHOTO_FALLBACK_NAME
    val meta = buildString {
        val uploader = photo.uploaderName?.takeIf { it.isNotBlank() }
        if (uploader != null) append("$uploader · ")
        val taken = albumDateTime(photo.takenAt)
        append(if (taken.isNotBlank()) taken else photo.location.orEmpty())
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) palette.leafWash else palette.card, shape)
            .border(if (selected) 1.5.dp else 1.dp, if (selected) palette.leaf else palette.border, shape)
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
                url = photo.url,
                alt = photo.description ?: "",
                modifier = Modifier.fillMaxSize(),
            )
            if (!photo.liveVideoUrl.isNullOrBlank()) {
                AlbumPill(
                    text = "LIVE",
                    modifier = Modifier.align(Alignment.TopEnd).padding(3.dp),
                    tint = Color.White,
                    bg = Color.Black.copy(alpha = 0.45f),
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = name,
                color = palette.text,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (meta.isNotBlank()) {
                Text(
                    text = meta,
                    color = palette.text2,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (canManage) {
            PhotoActions(aiAvailable, canSharePhotos, onEditNote, onAiCaption, onShare, onDelete)
        }
    }
}

@Composable
private fun PhotoActions(
    aiAvailable: Boolean,
    canSharePhotos: Boolean,
    onEditNote: () -> Unit,
    onAiCaption: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    overPhoto: Boolean = false,
) {
    val palette = LocalPalette.current
    var menuOpen by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        Box(
            modifier = Modifier.size(48.dp)
                .semantics { contentDescription = "更多操作" }
                .epClickable { menuOpen = true },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier.size(28.dp).clip(CircleShape)
                    .background(if (overPhoto) Color.Black.copy(alpha = 0.6f) else palette.card),
                contentAlignment = Alignment.Center,
            ) {
                Text("⋯", color = if (overPhoto) Color.White else palette.text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }
        DropdownMenu(
            expanded = menuOpen,
            onDismissRequest = { menuOpen = false },
        ) {
            DropdownMenuItem(
                text = { Text(AlbumText.EDIT_NOTE, fontSize = 15.sp) },
                onClick = {
                    menuOpen = false
                    onEditNote()
                },
            )
            if (aiAvailable) {
                DropdownMenuItem(
                    text = { Text(AlbumText.AI_CAPTION, fontSize = 15.sp) },
                    onClick = {
                        menuOpen = false
                        onAiCaption()
                    },
                )
            }
            if (canSharePhotos) {
                DropdownMenuItem(
                    text = { Text(AlbumText.SHARE, fontSize = 15.sp) },
                    onClick = {
                        menuOpen = false
                        onShare()
                    },
                )
            }
            DropdownMenuItem(
                text = { Text(AlbumText.DELETE, color = palette.danger, fontSize = 15.sp) },
                onClick = {
                    menuOpen = false
                    onDelete()
                },
            )
        }
    }
}

// ---------- 照片卡片(grid 视图) ----------

@Composable
private fun DetailPhotoGridCard(
    modifier: Modifier,
    photo: PhotoRow,
    albumName: String,
    selected: Boolean,
    selectMode: Boolean,
    canManage: Boolean,
    aiAvailable: Boolean,
    canSharePhotos: Boolean,
    canLongPress: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onEditNote: () -> Unit,
    onAiCaption: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    val palette = LocalPalette.current
    val haptic = LocalHapticFeedback.current
    val shape = RoundedCornerShape(10.dp)
    val alt = photo.title?.takeIf { it.isNotBlank() }
        ?: photo.description?.takeIf { it.isNotBlank() }
        ?: albumName
    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(shape)
                .background(palette.line)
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
                ),
        ) {
            AlbumPhotoThumb(
                url = photo.url,
                alt = alt,
                modifier = Modifier.fillMaxSize(),
            )
            if (selected) {
                Box(modifier = Modifier.matchParentSize().border(2.dp, palette.leaf, shape))
            }
            if (!photo.liveVideoUrl.isNullOrBlank()) {
                AlbumPill(
                    text = "LIVE",
                    modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
                    tint = Color.White,
                    bg = Color.Black.copy(alpha = 0.45f),
                )
            }
            if (selectMode) {
                AlbumPickBadge(
                    selected = selected,
                    modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
                )
            } else if (canManage) {
                PhotoActions(
                    aiAvailable, canSharePhotos, onEditNote, onAiCaption, onShare, onDelete,
                    modifier = Modifier.align(Alignment.TopStart), overPhoto = true,
                )
            }
        }
        photo.title?.takeIf { it.isNotBlank() }?.let { title ->
            Text(
                text = title,
                color = palette.text,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 18.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        photo.description?.takeIf { it.isNotBlank() }?.let { desc ->
            Text(
                text = desc,
                color = palette.text2,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        val location = photo.location?.takeIf { it.isNotBlank() }
        val taken = albumDateTime(photo.takenAt)
        if (location != null || taken.isNotBlank()) {
            Row(
                modifier = Modifier.padding(top = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (location != null) {
                    Text(
                        text = location,
                        color = palette.text2,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
                if (taken.isNotBlank()) {
                    Text(
                        text = taken,
                        color = palette.text2,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
            }
        }
    }
}

/** 手机照片墙固定两列(对齐 Web @media max-width:768px .photo-wall repeat(2,1fr) gap6) */
@Composable
internal fun <T> AlbumTwoColumnGrid(
    items: List<T>,
    spacing: Dp,
    modifier: Modifier = Modifier,
    content: @Composable (T) -> Unit,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing),
    ) {
        items.chunked(2).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing),
            ) {
                rowItems.forEach { item ->
                    Box(modifier = Modifier.weight(1f)) { content(item) }
                }
                if (rowItems.size == 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}
