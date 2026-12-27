@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package top.ihomy.app.nativeclient.features.music

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.auth.SessionState
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.EmptyState
import top.ihomy.app.nativeclient.core.design.EpAdaptiveGrid
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpCard
import top.ihomy.app.nativeclient.core.design.EpConfirmDialog
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.EpField
import top.ihomy.app.nativeclient.core.design.EpGlyph
import top.ihomy.app.nativeclient.core.design.EpGlyphIcon
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.EpProgressBar
import top.ihomy.app.nativeclient.core.design.EpScaffold
import top.ihomy.app.nativeclient.core.design.EpTabs
import top.ihomy.app.nativeclient.core.design.EpTag
import top.ihomy.app.nativeclient.core.design.EpTagKind
import top.ihomy.app.nativeclient.core.design.ErrorState
import top.ihomy.app.nativeclient.core.design.IhomySwitch
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.WebGlyph
import top.ihomy.app.nativeclient.core.design.WebGlyphIcon
import top.ihomy.app.nativeclient.core.design.WebToolbar
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.net.ApiError
import java.io.File
import java.util.UUID
import kotlin.math.roundToInt

/**
 * 音乐页(对应 Web `views/music/Music.vue`):
 * 曲库(搜索/来源筛选/多选/设备映射)+ 按专辑 + 歌单管理(设为 BGM),播放用全局 [MusicPlaybackManager]。
 * 游客不打 401 请求,直接展示登录引导空态;视图模式/悬浮播放器偏好与 Web localStorage 键对齐。
 * 保留 onOpenWeb 参数仅为调用方签名兼容,页面内不再提供 WebView 兜底入口。
 */
@OptIn(ExperimentalLayoutApi::class)
@Suppress("UNUSED_PARAMETER")
@Composable
fun MusicScreen(
    onBack: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
) {
    val context = LocalContext.current
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val prefs = remember(context) { context.getSharedPreferences(MUSIC_PREFS_NAME, Context.MODE_PRIVATE) }

    val sessionState by env.session.state.collectAsState()
    val user = (sessionState as? SessionState.Authenticated)?.user
    val loggedIn = sessionState is SessionState.Authenticated
    val isOwner = loggedIn && user?.role == "OWNER"
    val scopeKey = user?.let { "${it.id}/${it.familyId ?: 0}" } ?: ""

    // ---------- 列表与筛选 ----------
    var tab by remember { mutableStateOf("all") }
    var keyword by remember { mutableStateOf("") }
    var sourceFilter by remember { mutableStateOf("") }
    var viewMode by remember { mutableStateOf(readMusicViewMode(prefs)) }
    var floatOn by remember { mutableStateOf(readMusicFloat(prefs)) }
    // 全局悬浮播放器拖到底部隐藏时同步页内开关状态(共用同一偏好键)
    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { shared, key ->
            if (key == PREF_FLOAT || key == "float_on") {
                floatOn = readMusicFloat(shared)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    var refreshKey by remember { mutableIntStateOf(0) }
    var refreshBusy by remember { mutableStateOf(false) }

    var tracks by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var tracksError by remember { mutableStateOf<String?>(null) }
    var tracksLoadSeq by remember { mutableIntStateOf(0) }

    var playlists by remember { mutableStateOf<List<MusicPlaylist>>(emptyList()) }
    var playlistLoading by remember { mutableStateOf(true) }
    var playlistsError by remember { mutableStateOf<String?>(null) }
    var playlistsLoadSeq by remember { mutableIntStateOf(0) }
    var serverAlbums by remember { mutableStateOf<List<MusicAlbum>>(emptyList()) }
    var albumsLoadSeq by remember { mutableIntStateOf(0) }

    // ---------- 多选 ----------
    var selectMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<List<Long>>(emptyList()) }
    var selectedAlbums by remember { mutableStateOf<List<String>>(emptyList()) }

    // ---------- 上传 / 外链 / 新建歌单 ----------
    var uploadMenuOpen by remember { mutableStateOf(false) }
    var singleUploading by remember { mutableStateOf(false) }
    var albumUploading by remember { mutableStateOf(false) }
    var albumScanning by remember { mutableStateOf(false) }
    var albumDialogVisible by remember { mutableStateOf(false) }
    var albumDialogName by remember { mutableStateOf("") }
    var albumDialogUris by remember { mutableStateOf<List<Uri>>(emptyList()) }

    var linkVisible by remember { mutableStateOf(false) }
    var linkUrl by remember { mutableStateOf("") }
    var linkTitle by remember { mutableStateOf("") }
    var linkArtist by remember { mutableStateOf("") }
    var linkAlbum by remember { mutableStateOf("") }
    var linkBusy by remember { mutableStateOf(false) }

    var newPlaylistVisible by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }
    var newPlaylistBusy by remember { mutableStateOf(false) }

    // ---------- 歌单详情 / 添加曲目 ----------
    var plDetailVisible by remember { mutableStateOf(false) }
    var plDetailPlaylist by remember { mutableStateOf<MusicPlaylist?>(null) }
    var plDetailTracks by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var plDetailLoading by remember { mutableStateOf(false) }
    var plDetailError by remember { mutableStateOf<String?>(null) }
    var plDetailLoadSeq by remember { mutableIntStateOf(0) }
    var plDetailBusy by remember { mutableStateOf(false) }

    var addTracksVisible by remember { mutableStateOf(false) }
    var addTracksTargetId by remember { mutableStateOf(0L) }
    var addTracksSubTab by remember { mutableStateOf("track") }
    var addTracksLoading by remember { mutableStateOf(false) }
    var addTracksCandidates by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var addAlbumCandidates by remember { mutableStateOf<List<MusicAlbum>>(emptyList()) }
    var addTracksSelected by remember { mutableStateOf<List<Long>>(emptyList()) }
    var addTracksSelectedAlbums by remember { mutableStateOf<List<String>>(emptyList()) }
    var addTracksLoadSeq by remember { mutableIntStateOf(0) }
    var addTracksBusy by remember { mutableStateOf(false) }

    // ---------- 删除确认 ----------
    var deleteTrackTarget by remember { mutableStateOf<MusicTrack?>(null) }
    var deletePlaylistTarget by remember { mutableStateOf<MusicPlaylist?>(null) }
    var batchConfirmVisible by remember { mutableStateOf(false) }

    // ---------- 播放(全局单例,离开页面/退后台继续播放) ----------
    val controller = remember(env, context) { MusicPlaybackManager.init(context, env) }
    val errorToast: (String) -> Unit = remember(context) {
        { message -> Toast.makeText(context, message, Toast.LENGTH_SHORT).show() }
    }
    var playerVisible by remember { mutableStateOf(false) }
    DisposableEffect(controller, errorToast) {
        controller.errorHandler = errorToast
        controller.setMusicPageActive(true)
        onDispose {
            controller.setMusicPageActive(false)
            if (controller.errorHandler === errorToast) controller.errorHandler = null
        }
    }

    // ---------- 设备同步 ----------
    var syncVisible by remember { mutableStateOf(false) }
    var syncStep by remember { mutableIntStateOf(1) }
    var syncDevices by remember { mutableStateOf<List<MusicStorageDevice>>(emptyList()) }
    var syncDevicesLoading by remember { mutableStateOf(false) }
    var syncDevicesError by remember { mutableStateOf<String?>(null) }
    var syncDevicesSeq by remember { mutableIntStateOf(0) }
    var syncDevice by remember { mutableStateOf<MusicStorageDevice?>(null) }
    var syncRootNodes by remember { mutableStateOf<List<MusicSyncTreeNode>>(emptyList()) }
    var syncRootLoading by remember { mutableStateOf(false) }
    var syncRootError by remember { mutableStateOf<String?>(null) }
    var syncTreeGen by remember { mutableIntStateOf(0) }
    var syncExpandedPaths by remember { mutableStateOf<List<String>>(emptyList()) }
    var syncCheckedPaths by remember { mutableStateOf<List<String>>(emptyList()) }
    var syncRunning by remember { mutableStateOf(false) }
    var syncProgress by remember { mutableStateOf<MusicSyncProgress?>(null) }
    var syncResult by remember { mutableStateOf<String?>(null) }
    var syncFailure by remember { mutableStateOf<String?>(null) }
    var syncPollToken by remember { mutableIntStateOf(0) }
    var browseSeq by remember { mutableIntStateOf(0) }

    // ---------- 派生数据 ----------
    val filteredTracks = remember(tracks, keyword, sourceFilter) {
        filterMusicTracks(tracks, keyword, sourceFilter)
    }
    val hasTrackFilter = keyword.isNotEmpty() || sourceFilter.isNotEmpty()
    val albums = remember(filteredTracks, serverAlbums, hasTrackFilter) {
        // 无搜索/筛选时优先使用 GET /music/albums;有筛选时按 Web 口径从可见曲目重新分组
        if (!hasTrackFilter && serverAlbums.isNotEmpty()) serverAlbums else groupMusicAlbums(filteredTracks)
    }
    val sourceOptions = remember(tracks) { musicSourceOptions(tracks) }
    val hasMapped = remember(tracks) { tracks.any { mappedDeviceId(it) != null } }

    val toast: (String) -> Unit = remember(context) {
        { message -> Toast.makeText(context, message, Toast.LENGTH_SHORT).show() }
    }

    // ---------- 加载 ----------
    suspend fun reloadAlbums() {
        if (scopeKey.isEmpty()) {
            albumsLoadSeq++
            serverAlbums = emptyList()
            return
        }
        val seq = ++albumsLoadSeq
        try {
            val data = env.api.get<List<MusicAlbum>>("/music/albums")
            if (seq == albumsLoadSeq) serverAlbums = data
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // 接口失败时 albums 计算自动退回按曲目分组,不阻塞主列表
            if (seq == albumsLoadSeq) serverAlbums = emptyList()
        }
    }

    suspend fun reloadTracks() {
        if (scopeKey.isEmpty()) {
            tracksLoadSeq++
            albumsLoadSeq++
            tracks = emptyList()
            serverAlbums = emptyList()
            tracksError = null
            loading = false
            return
        }
        val seq = ++tracksLoadSeq
        loading = true
        tracksError = null
        try {
            val data = env.api.get<List<MusicTrack>>("/music/list")
            if (seq == tracksLoadSeq) {
                tracks = data
                tracksError = null
                reloadAlbums()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (seq == tracksLoadSeq) {
                tracksError = (e as? ApiError)?.userMessage ?: MusicText.loadFailed
            }
        } finally {
            if (seq == tracksLoadSeq) loading = false
        }
    }

    suspend fun reloadPlaylists() {
        if (scopeKey.isEmpty()) {
            playlistsLoadSeq++
            playlists = emptyList()
            playlistsError = null
            playlistLoading = false
            return
        }
        val seq = ++playlistsLoadSeq
        playlistLoading = true
        playlistsError = null
        try {
            val data = env.api.get<List<MusicPlaylist>>("/music/playlist/list")
            if (seq == playlistsLoadSeq) {
                playlists = data
                playlistsError = null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (seq == playlistsLoadSeq) {
                playlistsError = (e as? ApiError)?.userMessage ?: MusicText.loadFailed
            }
        } finally {
            if (seq == playlistsLoadSeq) playlistLoading = false
        }
    }

    // ---------- 上传 ----------
    suspend fun uploadSingleUri(uri: Uri) {
        if (singleUploading) return
        singleUploading = true
        var temp: File? = null
        try {
            val mime = context.contentResolver.getType(uri) ?: "audio/mpeg"
            val copied = withContext(Dispatchers.IO) { copyAudioToCache(context, uri, "music_single", mime) }
            if (copied == null) {
                toast(MusicText.uploadFailed)
                return
            }
            temp = copied.first
            val part = MultipartBody.Part.createFormData(
                "file",
                copied.second,
                copied.first.asRequestBody(mime.toMediaTypeOrNull()),
            )
            env.api.postMultipart<Unit>("/music/upload", listOf(part))
            toast(MusicText.uploaded)
            reloadTracks()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            toast((e as? ApiError)?.userMessage ?: MusicText.uploadFailed)
        } finally {
            withContext(Dispatchers.IO) { runCatching { temp?.delete() } }
            singleUploading = false
        }
    }

    fun confirmAlbumUpload() {
        val name = albumDialogName.trim()
        val uris = albumDialogUris
        if (name.isEmpty() || uris.isEmpty() || albumUploading) return
        albumUploading = true
        scope.launch {
            val tempFiles = mutableListOf<File>()
            try {
                val parts = withContext(Dispatchers.IO) {
                    uris.mapNotNull { uri ->
                        val mime = context.contentResolver.getType(uri) ?: "audio/mpeg"
                        val copied = copyAudioToCache(context, uri, "music_album", mime)
                        if (copied != null) {
                            tempFiles.add(copied.first)
                            MultipartBody.Part.createFormData(
                                "files",
                                copied.second,
                                copied.first.asRequestBody(mime.toMediaTypeOrNull()),
                            )
                        } else {
                            null
                        }
                    }
                }
                if (parts.isEmpty()) {
                    toast(MusicText.uploadFailed)
                    return@launch
                }
                val allParts = parts + MultipartBody.Part.createFormData("album", name)
                env.api.postMultipart<Unit>("/music/upload-album", allParts)
                toast(MusicText.albumUploaded(name, parts.size))
                albumDialogVisible = false
                albumDialogName = ""
                albumDialogUris = emptyList()
                reloadTracks()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: MusicText.uploadFailed)
            } finally {
                withContext(Dispatchers.IO) { tempFiles.forEach { runCatching { it.delete() } } }
                albumUploading = false
            }
        }
    }

    val singlePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch { uploadSingleUri(uri) }
        }
    }
    // 对齐 Web `webkitdirectory` 文件夹选择:用 SAF 目录选择器递归扫描目录内的音频
    val albumPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { treeUri ->
        if (treeUri == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
        albumScanning = true
        scope.launch {
            val folder = try {
                withContext(Dispatchers.IO) { scanSafAudioFolder(context, treeUri) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            } finally {
                albumScanning = false
            }
            val audioUris = folder?.audioUris.orEmpty()
            if (audioUris.isEmpty()) {
                toast(MusicText.folderNoAudio)
                return@launch
            }
            albumDialogUris = audioUris
            albumDialogName = folder?.name.orEmpty()
            albumDialogVisible = true
        }
    }

    // ---------- 播放与选择 ----------
    fun enterSelect() {
        selectMode = true
        selectedIds = emptyList()
        selectedAlbums = emptyList()
    }

    fun enterSelectWithTrack(id: Long) {
        selectMode = true
        selectedIds = listOf(id)
        selectedAlbums = emptyList()
    }

    fun enterSelectWithAlbum(name: String) {
        selectMode = true
        selectedIds = emptyList()
        selectedAlbums = listOf(name)
    }

    fun exitSelect() {
        selectMode = false
        selectedIds = emptyList()
        selectedAlbums = emptyList()
    }

    fun toggleTrackSelection(id: Long) {
        selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
    }

    fun toggleAlbumSelection(name: String) {
        selectedAlbums = if (name in selectedAlbums) selectedAlbums - name else selectedAlbums + name
    }

    fun updateFloatOn(value: Boolean) {
        floatOn = value
        writeMusicFloat(prefs, value)
        if (!value && controller.source == MusicPlaybackSource.BACKGROUND) controller.stop()
    }

    fun closePlayer() {
        playerVisible = false
    }

    fun playTrack(track: MusicTrack, queue: List<MusicTrack>) {
        playerVisible = true
        controller.play(track, queue)
    }

    fun playAlbum(album: MusicAlbum) {
        val first = album.tracks.firstOrNull() ?: return
        playTrack(first, album.tracks)
    }

    fun onTrackClick(track: MusicTrack) {
        if (selectMode) {
            toggleTrackSelection(track.id)
        } else {
            playTrack(track, filteredTracks)
        }
    }

    // ---------- 歌单 ----------
    fun loadPlaylistDetail(p: MusicPlaylist) {
        val seq = ++plDetailLoadSeq
        plDetailLoading = true
        plDetailError = null
        scope.launch {
            try {
                val data = env.api.get<List<MusicTrack>>("/music/playlist/${p.id}/tracks")
                if (seq == plDetailLoadSeq && plDetailPlaylist?.id == p.id) {
                    plDetailTracks = data
                    plDetailError = null
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (seq == plDetailLoadSeq && plDetailPlaylist?.id == p.id) {
                    plDetailError = (e as? ApiError)?.userMessage ?: MusicText.loadFailed
                }
            } finally {
                if (seq == plDetailLoadSeq) plDetailLoading = false
            }
        }
    }

    fun openPlaylist(p: MusicPlaylist) {
        plDetailPlaylist = p
        plDetailTracks = emptyList()
        plDetailError = null
        plDetailVisible = true
        loadPlaylistDetail(p)
    }

    fun closePlaylistDetail() {
        plDetailVisible = false
        plDetailLoadSeq++
        plDetailLoading = false
    }

    fun playFromPlaylist(track: MusicTrack) {
        val queue = plDetailTracks.ifEmpty { listOf(track) }
        playerVisible = true
        controller.play(track, queue)
        closePlaylistDetail()
    }

    fun removeTrackFromPlaylist(track: MusicTrack) {
        val playlist = plDetailPlaylist ?: return
        if (plDetailBusy) return
        plDetailBusy = true
        scope.launch {
            try {
                env.api.delete<Unit>("/music/playlist/${playlist.id}/tracks/${track.id}")
                toast(MusicText.removed)
                plDetailTracks = plDetailTracks.filterNot { it.id == track.id }
                if (plDetailPlaylist?.id == playlist.id) loadPlaylistDetail(playlist)
                reloadPlaylists()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: MusicText.failed)
            } finally {
                plDetailBusy = false
            }
        }
    }

    fun openAddTracksDialog() {
        val target = plDetailPlaylist ?: return
        addTracksVisible = true
        addTracksTargetId = target.id
        addTracksSubTab = "track"
        addTracksSelected = emptyList()
        addTracksSelectedAlbums = emptyList()
        addTracksCandidates = emptyList()
        addAlbumCandidates = emptyList()
        addTracksLoading = true
        val seq = ++addTracksLoadSeq
        scope.launch {
            try {
                val allTracks = env.api.get<List<MusicTrack>>("/music/list")
                val existing = try {
                    env.api.get<List<MusicTrack>>("/music/playlist/${target.id}/tracks")
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    if (plDetailPlaylist?.id == target.id) plDetailTracks else emptyList()
                }
                if (seq != addTracksLoadSeq) return@launch
                val existingIds = existing.map { it.id }.toSet()
                val candidates = allTracks.filter { it.id !in existingIds }
                addTracksCandidates = candidates
                addAlbumCandidates = groupMusicAlbums(candidates)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (seq == addTracksLoadSeq) {
                    addTracksCandidates = emptyList()
                    addAlbumCandidates = emptyList()
                }
            } finally {
                if (seq == addTracksLoadSeq) addTracksLoading = false
            }
        }
    }

    fun closeAddTracksDialog() {
        addTracksVisible = false
        addTracksLoadSeq++
        addTracksLoading = false
    }

    fun confirmAddTracks() {
        if (addTracksBusy) return
        val ids = if (addTracksSubTab == "track") {
            addTracksSelected
        } else {
            addTracksCandidates.filter { track ->
                track.album?.let { it in addTracksSelectedAlbums } == true
            }.map { it.id }
        }
        if (ids.isEmpty()) return
        val playlistId = addTracksTargetId
        addTracksBusy = true
        scope.launch {
            try {
                env.api.post<Unit, MusicTracksPayload>(
                    "/music/playlist/$playlistId/tracks",
                    MusicTracksPayload(ids),
                )
                toast(MusicText.addedCount(ids.size))
                closeAddTracksDialog()
                addTracksSelected = emptyList()
                addTracksSelectedAlbums = emptyList()
                plDetailPlaylist?.takeIf { it.id == playlistId }?.let { loadPlaylistDetail(it) }
                reloadPlaylists()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: MusicText.failed)
            } finally {
                addTracksBusy = false
            }
        }
    }

    fun openAddToPlaylistFlow() {
        if (playlists.isEmpty()) {
            toast(MusicText.createPlaylistFirst)
            return
        }
        val first = playlists.first()
        openPlaylist(first)
        openAddTracksDialog()
    }

    fun openPlaylistDialog() {
        newPlaylistName = ""
        newPlaylistVisible = true
    }

    fun createPlaylist() {
        val name = newPlaylistName.trim()
        if (name.isEmpty() || newPlaylistBusy) return
        newPlaylistBusy = true
        scope.launch {
            try {
                env.api.post<Unit, MusicNamePayload>("/music/playlist", MusicNamePayload(name))
                toast(MusicText.playlistCreated)
                newPlaylistVisible = false
                newPlaylistName = ""
                reloadPlaylists()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: MusicText.failed)
            } finally {
                newPlaylistBusy = false
            }
        }
    }

    fun deletePlaylist(p: MusicPlaylist) {
        scope.launch {
            try {
                env.api.delete<Unit>("/music/playlist/${p.id}")
                toast(MusicText.deleted)
                reloadPlaylists()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: MusicText.failed)
            }
        }
    }

    fun setPlaylistBgm(p: MusicPlaylist) {
        scope.launch {
            try {
                env.api.put<Unit>("/music/playlist/${p.id}/set-background")
                toast(MusicText.setBgmDone(p.name))
                controller.bumpBackground()
                reloadPlaylists()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: MusicText.failed)
            }
        }
    }

    fun unsetPlaylistBgm() {
        scope.launch {
            try {
                env.api.delete<Unit>("/music/playlist/unset-background")
                toast(MusicText.unsetBgmDone)
                controller.bumpBackground()
                reloadPlaylists()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: MusicText.failed)
            }
        }
    }

    // ---------- 外链 / 删除 / 刷新映射 ----------
    fun openLinkDialog() {
        linkUrl = ""
        linkTitle = ""
        linkArtist = ""
        linkAlbum = ""
        linkVisible = true
    }

    fun addExternalLink() {
        val url = linkUrl.trim()
        if (url.isEmpty()) {
            toast(MusicText.fillUrl)
            return
        }
        if (linkBusy) return
        linkBusy = true
        scope.launch {
            try {
                env.api.post<Unit, MusicAddPayload>(
                    "/music",
                    MusicAddPayload(
                        url = url,
                        title = linkTitle.trim().takeIf { it.isNotEmpty() },
                        artist = linkArtist.trim().takeIf { it.isNotEmpty() },
                        album = linkAlbum.trim().takeIf { it.isNotEmpty() },
                    ),
                )
                toast(MusicText.added)
                linkVisible = false
                linkUrl = ""
                linkTitle = ""
                linkArtist = ""
                linkAlbum = ""
                reloadTracks()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: MusicText.failed)
            } finally {
                linkBusy = false
            }
        }
    }

    fun deleteTrack(track: MusicTrack) {
        scope.launch {
            try {
                env.api.delete<Unit>("/music/${track.id}")
                toast(MusicText.deleted)
                reloadTracks()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: MusicText.failed)
            }
        }
    }

    fun batchDeleteSelected() {
        if (tab == "all") {
            val ids = selectedIds.toList()
            if (ids.isEmpty()) return
            scope.launch {
                try {
                    // DELETE /music/batch,请求体 {ids},对齐 Web musicApi.batchRemove
                    env.api.deleteJson<Unit, MusicBatchPayload>("/music/batch", MusicBatchPayload(ids))
                    toast(MusicText.deletedCount(ids.size))
                    exitSelect()
                    reloadTracks()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    toast((e as? ApiError)?.userMessage ?: MusicText.failed)
                    exitSelect()
                    reloadTracks()
                }
            }
        } else {
            val names = selectedAlbums.toList()
            if (names.isEmpty()) return
            scope.launch {
                try {
                    for (album in names) {
                        env.api.delete<Unit>("/music/album/${encodePathSegment(album)}")
                    }
                    toast(MusicText.deletedAlbums(names.size))
                    exitSelect()
                    reloadTracks()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    toast((e as? ApiError)?.userMessage ?: MusicText.failed)
                    exitSelect()
                    reloadTracks()
                }
            }
        }
    }

    fun refreshMap() {
        if (refreshBusy) return
        refreshBusy = true
        scope.launch {
            try {
                val taskId = env.api.post<MusicTaskResult>("/music/refresh").taskId
                toast(MusicText.refreshStarted)
                scope.launch {
                    while (true) {
                        delay(1000)
                        val progress = try {
                            env.api.get<MusicSyncProgress>("/storage/sync/progress/$taskId")
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            break
                        }
                        if (progress.status == "DONE") {
                            reloadTracks()
                            break
                        }
                        if (progress.status == "FAILED") {
                            toast(progress.message ?: MusicText.failed)
                            break
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: MusicText.failed)
            } finally {
                refreshBusy = false
            }
        }
    }

    // ---------- 从设备同步 ----------
    fun loadSyncDevices() {
        syncStep = 1
        syncDevice = null
        syncCheckedPaths = emptyList()
        syncResult = null
        syncFailure = null
        syncProgress = null
        syncRunning = false
        syncDevices = emptyList()
        syncDevicesError = null
        syncDevicesLoading = true
        syncRootNodes = emptyList()
        syncRootLoading = false
        syncRootError = null
        syncExpandedPaths = emptyList()
        syncTreeGen++
        val seq = ++syncDevicesSeq
        browseSeq++
        scope.launch {
            try {
                val all = env.api.get<List<MusicStorageDevice>>("/storage/device/list")
                if (seq == syncDevicesSeq) syncDevices = all.filter { it.id != 0L }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (seq == syncDevicesSeq) {
                    syncDevicesError = (e as? ApiError)?.userMessage ?: MusicText.loadFailed
                }
            } finally {
                if (seq == syncDevicesSeq) syncDevicesLoading = false
            }
        }
    }

    fun openSync() {
        syncVisible = true
        syncPollToken++
        loadSyncDevices()
    }

    fun hideSync() {
        // 同步中关闭弹窗 = Web 的“后台运行”:轮询继续,完成后自动刷新曲库
        syncVisible = false
    }

    fun loadSyncRoot(device: MusicStorageDevice) {
        val gen = ++syncTreeGen
        val root = musicSyncRoot(device.deviceType)
        syncRootNodes = emptyList()
        syncRootLoading = true
        syncRootError = null
        syncExpandedPaths = emptyList()
        browseSeq++
        scope.launch {
            try {
                val items = env.api.get<List<MusicBrowseItem>>(
                    "/storage/browse",
                    mapOf<String, String?>("deviceId" to device.id.toString(), "path" to root),
                )
                if (gen == syncTreeGen && syncDevice?.id == device.id) {
                    syncRootNodes = items.filter { it.isDir }.map {
                        MusicSyncTreeNode(name = it.name, path = joinSyncDirPath(root, it.name))
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (gen == syncTreeGen && syncDevice?.id == device.id) {
                    syncRootError = (e as? ApiError)?.userMessage ?: MusicText.browseFailed
                    toast((e as? ApiError)?.userMessage ?: MusicText.browseFailed)
                }
            } finally {
                if (gen == syncTreeGen && syncDevice?.id == device.id) syncRootLoading = false
            }
        }
    }

    // 懒加载节点子目录:对齐 Web SyncDialog el-tree 的 lazy loadNode
    fun loadSyncNode(node: MusicSyncTreeNode, device: MusicStorageDevice) {
        if (node.loading || node.children != null) return
        val gen = syncTreeGen
        syncRootNodes = updateSyncTreeNode(syncRootNodes, node.path) {
            it.copy(loading = true, error = null)
        }
        scope.launch {
            try {
                val items = env.api.get<List<MusicBrowseItem>>(
                    "/storage/browse",
                    mapOf<String, String?>("deviceId" to device.id.toString(), "path" to node.path),
                )
                if (gen == syncTreeGen && syncDevice?.id == device.id) {
                    val children = items.filter { it.isDir }.map {
                        MusicSyncTreeNode(name = it.name, path = joinSyncDirPath(node.path, it.name))
                    }
                    syncRootNodes = updateSyncTreeNode(syncRootNodes, node.path) {
                        it.copy(children = children, loading = false, error = null)
                    }
                    // 对齐 el-tree:父目录已勾选时,懒加载出的子目录继承勾选态
                    if (node.path in syncCheckedPaths && children.isNotEmpty()) {
                        syncCheckedPaths = (syncCheckedPaths + children.map { it.path }).distinct()
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (gen == syncTreeGen && syncDevice?.id == device.id) {
                    syncRootNodes = updateSyncTreeNode(syncRootNodes, node.path) {
                        it.copy(loading = false, error = MusicText.browseFailed)
                    }
                    toast((e as? ApiError)?.userMessage ?: MusicText.browseFailed)
                }
            }
        }
    }

    fun toggleSyncExpand(node: MusicSyncTreeNode, device: MusicStorageDevice) {
        if (node.path in syncExpandedPaths) {
            syncExpandedPaths = syncExpandedPaths - node.path
        } else {
            syncExpandedPaths = syncExpandedPaths + node.path
            if (node.children == null) loadSyncNode(node, device)
        }
    }

    fun pickSyncDevice(device: MusicStorageDevice) {
        syncDevice = device
        syncStep = 2
        syncCheckedPaths = emptyList()
        syncResult = null
        syncFailure = null
        syncProgress = null
        syncRunning = false
        browseSeq++
        loadSyncRoot(device)
    }

    fun backToSyncDevices() {
        syncStep = 1
        syncDevice = null
        syncCheckedPaths = emptyList()
        syncRootNodes = emptyList()
        syncRootLoading = false
        syncRootError = null
        syncExpandedPaths = emptyList()
        syncTreeGen++
        browseSeq++
        syncProgress = null
        syncResult = null
        syncFailure = null
    }

    fun toggleSyncPath(path: String) {
        val node = findSyncTreeNode(syncRootNodes, path) ?: return
        val subtree = collectSyncSubtreePaths(node).toSet()
        val ancestors = syncAncestorPaths(path)
        if (path in syncCheckedPaths) {
            // 取消子目录时,已勾选的祖先变为半选:移除祖先本身,但恢复其已加载的其它子树
            val removedAncestors = ancestors.filter { it in syncCheckedPaths }
            val restored = removedAncestors
                .flatMap { ancestor ->
                    findSyncTreeNode(syncRootNodes, ancestor)?.let { collectSyncSubtreePaths(it) }.orEmpty()
                }
                .filter { it !in subtree && it !in ancestors }
            val drop = subtree + ancestors
            syncCheckedPaths = (syncCheckedPaths.filterNot { it in drop } + restored).distinct()
        } else {
            syncCheckedPaths = (syncCheckedPaths + subtree).distinct()
        }
    }

    suspend fun pollSyncTask(taskId: Long, gen: Int) {
        while (true) {
            delay(1000)
            val progress = try {
                env.api.get<MusicSyncProgress>("/storage/sync/progress/$taskId")
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (gen == syncPollToken) {
                    if (syncVisible) syncRunning = false
                    toast(MusicText.syncFailed)
                }
                return
            }
            if (gen == syncPollToken) {
                syncProgress = progress
            }
            if (progress.status == "DONE") {
                toast(progress.message ?: MusicText.syncDone)
                reloadTracks()
                if (gen == syncPollToken && syncVisible) {
                    syncResult = progress.message ?: MusicText.syncDone
                    syncRunning = false
                    delay(800)
                    if (gen == syncPollToken && syncVisible) syncVisible = false
                }
                return
            }
            if (progress.status == "FAILED") {
                toast(progress.message ?: MusicText.syncFailed)
                if (gen == syncPollToken && syncVisible) {
                    syncRunning = false
                    syncFailure = progress.message ?: MusicText.syncFailed
                }
                return
            }
        }
    }

    fun startSync() {
        val device = syncDevice ?: return
        val paths = pruneSyncPaths(syncCheckedPaths)
        if (paths.isEmpty() || syncRunning) return
        val gen = ++syncPollToken
        syncRunning = true
        syncResult = null
        syncFailure = null
        syncProgress = MusicSyncProgress(status = "RUNNING", totalDirs = paths.size, doneDirs = 0)
        scope.launch {
            val taskId = try {
                env.api.post<MusicTaskResult, MusicMapPayload>("/music/map", MusicMapPayload(device.id, paths)).taskId
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (gen == syncPollToken && syncVisible) {
                    syncRunning = false
                    toast((e as? ApiError)?.userMessage ?: MusicText.syncFailed)
                }
                return@launch
            }
            pollSyncTask(taskId, gen)
        }
    }

    // ---------- 登录态切换:清理页面状态(对齐 Web scope watch) ----------
    LaunchedEffect(scopeKey) {
        tracksLoadSeq++
        playlistsLoadSeq++
        tracks = emptyList()
        playlists = emptyList()
        tracksError = null
        playlistsError = null
        loading = scopeKey.isNotEmpty()
        playlistLoading = scopeKey.isNotEmpty()
        exitSelect()
        batchConfirmVisible = false
        deleteTrackTarget = null
        deletePlaylistTarget = null
        linkVisible = false
        linkUrl = ""
        linkTitle = ""
        linkArtist = ""
        linkAlbum = ""
        albumDialogVisible = false
        albumDialogUris = emptyList()
        albumDialogName = ""
        newPlaylistVisible = false
        newPlaylistName = ""
        plDetailLoadSeq++
        plDetailVisible = false
        plDetailPlaylist = null
        plDetailTracks = emptyList()
        plDetailError = null
        plDetailLoading = false
        addTracksLoadSeq++
        addTracksVisible = false
        addTracksCandidates = emptyList()
        addAlbumCandidates = emptyList()
        addTracksSelected = emptyList()
        addTracksSelectedAlbums = emptyList()
        addTracksLoading = false
        playerVisible = false
        controller.syncSession()
        albumsLoadSeq++
        serverAlbums = emptyList()
        syncPollToken++
        syncVisible = false
        syncRunning = false
        syncStep = 1
        syncDevice = null
        syncCheckedPaths = emptyList()
        syncRootNodes = emptyList()
        syncRootLoading = false
        syncRootError = null
        syncExpandedPaths = emptyList()
        syncTreeGen++
        syncProgress = null
        syncResult = null
        syncFailure = null
        syncDevicesError = null
        browseSeq++
        deleteTrackTarget = null
        deletePlaylistTarget = null
        batchConfirmVisible = false
        uploadMenuOpen = false
    }

    LaunchedEffect(refreshKey, scopeKey) {
        if (scopeKey.isEmpty()) {
            reloadTracks()
            reloadPlaylists()
        } else {
            coroutineScope {
                launch { reloadTracks() }
                launch { reloadPlaylists() }
            }
        }
    }

    // ---------- 工具栏 ----------
    val toolbarLeft: @Composable () -> Unit = {
        EpInput(
            value = keyword,
            onValueChange = { keyword = it },
            modifier = Modifier.width(200.dp),
            placeholder = MusicText.searchPlaceholder,
            minHeight = 32.dp,
            clearable = true,
            leading = { WebGlyphIcon(WebGlyph.Search, palette.text3, size = 14.dp) },
        )
        MusicDropdown(
            selected = sourceFilter,
            options = listOf("" to MusicText.allSources, "LOCAL" to MusicText.localUpload, "EXTERNAL" to MusicText.externalLink) + sourceOptions,
            onSelect = { sourceFilter = it },
            modifier = Modifier.width(150.dp),
            placeholder = MusicText.filterSource,
            minHeight = 32.dp,
            fontSize = 13,
        )
    }

    val toolbarRight: @Composable () -> Unit = {
        if (loggedIn) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(MusicText.floatToggle, color = palette.text2, fontSize = 12.sp, maxLines = 1)
                IhomySwitch(checked = floatOn, onCheckedChange = { updateFloatOn(it) })
            }
        }
        if (tab != "playlist") {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (palette.isDark) Color.White.copy(alpha = 0.06f) else Color(0x0F3A2E22))
                    .padding(2.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MusicViewToggleButton(
                    active = viewMode == "grid",
                    description = MusicText.viewGrid,
                    onClick = {
                        viewMode = "grid"
                        writeMusicViewMode(prefs, "grid")
                    },
                ) { ViewGridIcon(if (viewMode == "grid") palette.leafInk else palette.text2, 14.dp) }
                MusicViewToggleButton(
                    active = viewMode == "list",
                    description = MusicText.viewList,
                    onClick = {
                        viewMode = "list"
                        writeMusicViewMode(prefs, "list")
                    },
                ) { ViewListIcon(if (viewMode == "list") palette.leafInk else palette.text2, 14.dp) }
            }
        }
        if (loggedIn && tab != "playlist" && filteredTracks.isNotEmpty()) {
            EpButton(MusicText.select, { enterSelect() })
        }
        if (tab == "playlist" && loggedIn) {
            EpButton(MusicText.newPlaylist, { openPlaylistDialog() })
        }
        if (isOwner && hasMapped) {
            EpButton(MusicText.refreshMap, { refreshMap() }, loading = refreshBusy)
        }
        if (isOwner) {
            EpButton(MusicText.syncFromDevice, { openSync() })
        }
        if (loggedIn) {
            Box {
                EpButton(
                    MusicText.uploadBtn,
                    { uploadMenuOpen = true },
                    kind = EpButtonKind.Primary,
                    loading = singleUploading || albumUploading || albumScanning,
                )
                DropdownMenu(expanded = uploadMenuOpen, onDismissRequest = { uploadMenuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(MusicText.uploadSingle, color = palette.text, fontSize = 13.sp) },
                        onClick = {
                            uploadMenuOpen = false
                            singlePicker.launch("audio/*")
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(MusicText.uploadAlbumAction, color = palette.text, fontSize = 13.sp) },
                        onClick = {
                            uploadMenuOpen = false
                            albumPicker.launch(null)
                        },
                    )
                    HorizontalDivider(color = palette.border.copy(alpha = 0.6f))
                    DropdownMenuItem(
                        text = { Text(MusicText.addLink, color = palette.text, fontSize = 13.sp) },
                        onClick = {
                            uploadMenuOpen = false
                            openLinkDialog()
                        },
                    )
                }
            }
        }
    }

    val batchCount = if (tab == "all") selectedIds.size else selectedAlbums.size
    val batchHasMapped = tab == "all" && selectedIds.any { id ->
        tracks.firstOrNull { it.id == id }?.let { mappedDeviceId(it) != null } == true
    }
    val batchMessage = when {
        tab == "all" && batchHasMapped -> MusicText.batchMixedConfirm(batchCount)
        tab == "all" -> MusicText.batchDeleteConfirmTracks(batchCount)
        else -> MusicText.batchDeleteConfirmAlbums(batchCount)
    }

    // ---------- 页面骨架 ----------
    Column(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            EpScaffold(
                title = MusicText.pageTitle,
                onBack = onBack,
                onRefresh = { refreshKey++ },
            ) {
                WebToolbar {
                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                        val wide = maxWidth >= 900.dp
                        if (selectMode) {
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                itemVerticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = if (tab == "all") MusicText.selectedTracks(selectedIds.size) else MusicText.selectedAlbums(selectedAlbums.size),
                                    color = palette.text2,
                                    fontSize = 13.sp,
                                )
                                EpButton(
                                    MusicText.selectAll,
                                    {
                                        if (tab == "all") {
                                            selectedIds = filteredTracks.map { it.id }
                                        } else {
                                            selectedAlbums = albums.map { it.album }
                                        }
                                    },
                                )
                                EpButton(MusicText.cancelSelect, { exitSelect() })
                                EpButton(
                                    MusicText.deleteSelected,
                                    { batchConfirmVisible = true },
                                    kind = EpButtonKind.Danger,
                                    enabled = batchCount > 0,
                                )
                            }
                        } else if (wide) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    itemVerticalAlignment = Alignment.CenterVertically,
                                ) { toolbarLeft() }
                                FlowRow(
                                    modifier = Modifier.padding(start = 12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    itemVerticalAlignment = Alignment.CenterVertically,
                                ) { toolbarRight() }
                            }
                        } else {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    itemVerticalAlignment = Alignment.CenterVertically,
                                ) { toolbarLeft() }
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    itemVerticalAlignment = Alignment.CenterVertically,
                                ) { toolbarRight() }
                            }
                        }
                    }
                }

                EpTabs(
                    tabs = listOf("all" to MusicText.allTracks, "album" to MusicText.byAlbum, "playlist" to MusicText.playlists),
                    selected = tab,
                    onSelect = {
                        tab = it
                        exitSelect()
                    },
                )

                when (tab) {
                    "all" -> {
                        if (loading && tracks.isEmpty()) {
                            LoadingState()
                        } else if (tracksError != null && tracks.isEmpty()) {
                            ErrorState(tracksError ?: MusicText.loadFailed, onRetry = { refreshKey++ })
                        } else {
                            if (loading) MusicInlineLoading()
                            if (tracksError != null && tracks.isNotEmpty()) {
                                MusicInlineError(tracksError ?: MusicText.loadFailed) { refreshKey++ }
                            }
                            if (filteredTracks.isNotEmpty()) {
                                if (viewMode == "list") {
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        filteredTracks.forEach { track ->
                                            val selected = selectMode && track.id in selectedIds
                                            MusicTrackListRow(
                                                track = track,
                                                controller = controller,
                                                selectMode = selectMode,
                                                selected = selected,
                                                onToggleSelect = { toggleTrackSelection(track.id) },
                                                onClick = { onTrackClick(track) },
                                                onLongPress = if (loggedIn && !selectMode) {
                                                    { enterSelectWithTrack(track.id) }
                                                } else {
                                                    null
                                                },
                                            )
                                        }
                                    }
                                } else {
                                    EpAdaptiveGrid(filteredTracks, 220.dp, spacing = 24.dp) { track ->
                                        val selected = selectMode && track.id in selectedIds
                                        MusicTrackGridCard(
                                            track = track,
                                            controller = controller,
                                            loggedIn = loggedIn,
                                            selectMode = selectMode,
                                            selected = selected,
                                            playlists = playlists,
                                            onToggleSelect = { toggleTrackSelection(track.id) },
                                            onClick = { onTrackClick(track) },
                                            onAddToPlaylist = { openAddToPlaylistFlow() },
                                            onDelete = { deleteTrackTarget = track },
                                            onLongPress = if (loggedIn && !selectMode) {
                                                { enterSelectWithTrack(track.id) }
                                            } else {
                                                null
                                            },
                                        )
                                    }
                                }
                            } else {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    EmptyState(
                                        text = if (tracks.isEmpty()) {
                                            if (loggedIn) MusicText.emptyTracks else MusicText.guestEmpty
                                        } else {
                                            MusicText.noMatch
                                        },
                                    )
                                    if (tracks.isEmpty() && loggedIn) {
                                        EpButton(
                                            MusicText.uploadBtn,
                                            { singlePicker.launch("audio/*") },
                                            kind = EpButtonKind.Primary,
                                            loading = singleUploading,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    "album" -> {
                        if (loading && tracks.isEmpty()) {
                            LoadingState()
                        } else if (tracksError != null && tracks.isEmpty()) {
                            ErrorState(tracksError ?: MusicText.loadFailed, onRetry = { refreshKey++ })
                        } else {
                            if (loading) MusicInlineLoading()
                            if (tracksError != null && tracks.isNotEmpty()) {
                                MusicInlineError(tracksError ?: MusicText.loadFailed) { refreshKey++ }
                            }
                            if (albums.isNotEmpty()) {
                                if (viewMode == "list") {
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        albums.forEach { album ->
                                            val selected = selectMode && album.album in selectedAlbums
                                            MusicAlbumListRow(
                                                album = album,
                                                selectMode = selectMode,
                                                selected = selected,
                                                onToggleSelect = { toggleAlbumSelection(album.album) },
                                                onClick = {
                                                    if (selectMode) toggleAlbumSelection(album.album) else playAlbum(album)
                                                },
                                                onLongPress = if (loggedIn && !selectMode) {
                                                    { enterSelectWithAlbum(album.album) }
                                                } else {
                                                    null
                                                },
                                            )
                                        }
                                    }
                                } else {
                                    EpAdaptiveGrid(albums, 280.dp, spacing = 24.dp) { album ->
                                        val selected = selectMode && album.album in selectedAlbums
                                        MusicAlbumGridCard(
                                            album = album,
                                            loggedIn = loggedIn,
                                            selectMode = selectMode,
                                            selected = selected,
                                            playlists = playlists,
                                            onCoverClick = {
                                                if (selectMode) toggleAlbumSelection(album.album) else playAlbum(album)
                                            },
                                            onToggleSelect = { toggleAlbumSelection(album.album) },
                                            onLongPress = if (loggedIn && !selectMode) {
                                                { enterSelectWithAlbum(album.album) }
                                            } else {
                                                null
                                            },
                                            onPlayTrack = { track -> playTrack(track, album.tracks) },
                                            onAddToPlaylist = { playlistId ->
                                                scope.launch {
                                                    try {
                                                        val ids = album.tracks.map { it.id }.filter { it != 0L }
                                                        if (ids.isEmpty()) return@launch
                                                        env.api.post<Unit, MusicTracksPayload>(
                                                            "/music/playlist/$playlistId/tracks",
                                                            MusicTracksPayload(ids),
                                                        )
                                                        toast(MusicText.albumAddedToPlaylist(album.album, ids.size))
                                                        reloadPlaylists()
                                                    } catch (e: CancellationException) {
                                                        throw e
                                                    } catch (e: Exception) {
                                                        toast((e as? ApiError)?.userMessage ?: MusicText.failed)
                                                    }
                                                }
                                            },
                                        )
                                    }
                                }
                            } else {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    EmptyState(if (!loggedIn) MusicText.guestEmpty else MusicText.emptyAlbums)
                                }
                            }
                        }
                    }

                    else -> {
                        if (playlistLoading && playlists.isEmpty()) {
                            LoadingState()
                        } else if (playlistsError != null && playlists.isEmpty()) {
                            ErrorState(playlistsError ?: MusicText.loadFailed, onRetry = { refreshKey++ })
                        } else {
                            if (playlistLoading) MusicInlineLoading()
                            if (playlistsError != null && playlists.isNotEmpty()) {
                                MusicInlineError(playlistsError ?: MusicText.loadFailed) { refreshKey++ }
                            }
                            if (playlists.isNotEmpty()) {
                                EpAdaptiveGrid(playlists, 260.dp, spacing = 24.dp) { playlist ->
                                    MusicPlaylistCard(
                                        playlist = playlist,
                                        loggedIn = loggedIn,
                                        onView = { openPlaylist(playlist) },
                                        onSetBgm = { setPlaylistBgm(playlist) },
                                        onUnsetBgm = { unsetPlaylistBgm() },
                                        onDelete = { deletePlaylistTarget = playlist },
                                    )
                                }
                            } else {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 60.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    PlaylistEmptyIcon(64.dp)
                                    Text(
                                        text = if (!loggedIn) MusicText.guestEmpty else MusicText.emptyPlaylists,
                                        color = palette.text2.copy(alpha = 0.6f),
                                        fontSize = 14.sp,
                                    )
                                    if (loggedIn) {
                                        EpButton(MusicText.newPlaylist, { openPlaylistDialog() })
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (!playerVisible && controller.current != null && controller.source != MusicPlaybackSource.BACKGROUND) {
            MusicMiniPlayer(
                controller = controller,
                onOpen = { playerVisible = true },
                onClose = { controller.stop() },
            )
        }
    }

    // ---------- 弹窗:添加外链 ----------
    if (linkVisible) {
        EpDialog(
            title = MusicText.addLink,
            onDismiss = { if (!linkBusy) linkVisible = false },
            width = 420.dp,
            footer = {
                EpButton(MusicText.cancel, { linkVisible = false }, dialog = true, enabled = !linkBusy)
                EpButton(
                    MusicText.add,
                    { addExternalLink() },
                    kind = EpButtonKind.Primary,
                    dialog = true,
                    loading = linkBusy,
                    enabled = !linkBusy,
                )
            },
        ) {
            EpField(MusicText.audioUrl) {
                EpInput(
                    value = linkUrl,
                    onValueChange = { if (!linkBusy) linkUrl = it },
                    placeholder = "https://...",
                )
            }
            EpField(MusicText.songName) {
                EpInput(
                    value = linkTitle,
                    onValueChange = { if (!linkBusy) linkTitle = it },
                    placeholder = MusicText.songName,
                )
            }
            EpField(MusicText.artistLabel) {
                EpInput(
                    value = linkArtist,
                    onValueChange = { if (!linkBusy) linkArtist = it },
                    placeholder = MusicText.artistLabel,
                )
            }
            EpField(MusicText.albumLabel) {
                EpInput(
                    value = linkAlbum,
                    onValueChange = { if (!linkBusy) linkAlbum = it },
                    placeholder = MusicText.albumLabel,
                )
            }
        }
    }

    // ---------- 弹窗:上传专辑 ----------
    if (albumDialogVisible) {
        EpDialog(
            title = MusicText.uploadAlbumAction,
            onDismiss = { if (!albumUploading) albumDialogVisible = false },
            width = 420.dp,
            footer = {
                EpButton(MusicText.cancel, { albumDialogVisible = false }, dialog = true, enabled = !albumUploading)
                EpButton(
                    MusicText.upload,
                    { confirmAlbumUpload() },
                    kind = EpButtonKind.Primary,
                    dialog = true,
                    loading = albumUploading,
                    enabled = albumDialogName.trim().isNotEmpty() && !albumUploading,
                )
            },
        ) {
            Text(
                text = MusicText.selectedFiles(albumDialogUris.size),
                color = if (palette.isDark) palette.text2 else Color(0xFF776E62),
                fontSize = 12.sp,
                lineHeight = 17.sp,
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            )
            EpInput(
                value = albumDialogName,
                onValueChange = { if (!albumUploading) albumDialogName = it },
                placeholder = MusicText.albumNamePlaceholder,
                onSubmit = { confirmAlbumUpload() },
            )
        }
    }

    // ---------- 弹窗:新建歌单 ----------
    if (newPlaylistVisible) {
        EpDialog(
            title = MusicText.newPlaylist,
            onDismiss = { if (!newPlaylistBusy) newPlaylistVisible = false },
            width = 420.dp,
            footer = {
                EpButton(MusicText.cancel, { newPlaylistVisible = false }, dialog = true, enabled = !newPlaylistBusy)
                EpButton(
                    MusicText.createAction,
                    { createPlaylist() },
                    kind = EpButtonKind.Primary,
                    dialog = true,
                    loading = newPlaylistBusy,
                    enabled = !newPlaylistBusy,
                )
            },
        ) {
            EpInput(
                value = newPlaylistName,
                onValueChange = { if (!newPlaylistBusy) newPlaylistName = it },
                placeholder = MusicText.playlistNamePlaceholder,
                onSubmit = { createPlaylist() },
            )
        }
    }

    // ---------- 弹窗:歌单详情 ----------
    if (plDetailVisible) {
        val target = plDetailPlaylist
        EpDialog(
            title = target?.name?.takeIf { it.isNotBlank() } ?: MusicText.playlistDetail,
            onDismiss = { closePlaylistDetail() },
            width = 520.dp,
            footer = {
                if (loggedIn) {
                    EpButton(MusicText.addTracks, { openAddTracksDialog() }, dialog = true)
                }
                EpButton(MusicText.close, { closePlaylistDetail() }, dialog = true)
            },
        ) {
            when {
                plDetailLoading && plDetailTracks.isEmpty() -> LoadingState()
                plDetailError != null && plDetailTracks.isEmpty() -> {
                    ErrorState(
                        plDetailError ?: MusicText.loadFailed,
                        onRetry = { target?.let { loadPlaylistDetail(it) } },
                    )
                }
                plDetailTracks.isEmpty() -> EmptyState(MusicText.emptyPlaylist)
                else -> {
                    if (plDetailLoading) MusicInlineLoading()
                    if (plDetailError != null) {
                        MusicInlineError(plDetailError ?: MusicText.loadFailed) {
                            target?.let { loadPlaylistDetail(it) }
                        }
                    }
                    Column(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 400.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        plDetailTracks.forEach { track ->
                            Row(
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                MusicCover(
                                    url = track.coverUrl,
                                    placeholder = "🎵",
                                    placeholderSize = 18,
                                    modifier = Modifier.size(40.dp).clip(RoundedCornerShape(6.dp)),
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        track.displayTitle(),
                                        color = palette.text,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (!track.artist.isNullOrBlank()) {
                                        Text(
                                            track.artist ?: "",
                                            color = palette.text2,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                val duration = formatMusicDuration(track.duration)
                                if (duration.isNotEmpty()) {
                                    Text(duration, color = palette.text2, fontSize = 11.sp)
                                }
                                EpButton(
                                    MusicText.playAction,
                                    { playFromPlaylist(track) },
                                    kind = EpButtonKind.Text,
                                    small = true,
                                )
                                if (loggedIn) {
                                    EpButton(
                                        MusicText.remove,
                                        { removeTrackFromPlaylist(track) },
                                        kind = EpButtonKind.DangerText,
                                        small = true,
                                        enabled = !plDetailBusy,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // ---------- 弹窗:添加曲目到歌单 ----------
    if (addTracksVisible) {
        val addCount = if (addTracksSubTab == "track") {
            addTracksSelected.size
        } else {
            addTracksCandidates.count { track ->
                track.album?.let { it in addTracksSelectedAlbums } == true
            }
        }
        EpDialog(
            title = MusicText.addTracks,
            onDismiss = { if (!addTracksBusy) closeAddTracksDialog() },
            width = 520.dp,
            footer = {
                EpButton(MusicText.cancel, { closeAddTracksDialog() }, dialog = true, enabled = !addTracksBusy)
                EpButton(
                    "${MusicText.add} ($addCount)",
                    { confirmAddTracks() },
                    kind = EpButtonKind.Primary,
                    dialog = true,
                    loading = addTracksBusy,
                    enabled = addCount > 0 && !addTracksBusy,
                )
            },
        ) {
            EpTabs(
                tabs = listOf("track" to MusicText.byTrack, "album" to MusicText.byAlbum),
                selected = addTracksSubTab,
                onSelect = { addTracksSubTab = it },
            )
            when (addTracksSubTab) {
                "track" -> {
                    when {
                        addTracksLoading -> LoadingState()
                        addTracksCandidates.isEmpty() -> EmptyState(MusicText.emptyTracks)
                        else -> {
                            Column(
                                modifier = Modifier.fillMaxWidth().heightIn(max = 300.dp).verticalScroll(rememberScrollState()),
                            ) {
                                addTracksCandidates.forEachIndexed { index, track ->
                                    val checked = track.id in addTracksSelected
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .epClickable {
                                                addTracksSelected = if (checked) {
                                                    addTracksSelected - track.id
                                                } else {
                                                    addTracksSelected + track.id
                                                }
                                            }
                                            .padding(vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        MusicSquareCheckbox(checked)
                                        MusicCover(
                                            url = track.coverUrl,
                                            placeholder = "🎵",
                                            placeholderSize = 20,
                                            modifier = Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)),
                                        )
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                        ) {
                                            Text(
                                                track.displayTitle(),
                                                color = palette.text,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            if (!track.artist.isNullOrBlank()) {
                                                Text(
                                                    track.artist ?: "",
                                                    color = palette.text2,
                                                    fontSize = 11.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                            if (!track.album.isNullOrBlank()) {
                                                Text(
                                                    track.album ?: "",
                                                    color = palette.text2.copy(alpha = 0.6f),
                                                    fontSize = 11.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                    }
                                    if (index < addTracksCandidates.lastIndex) {
                                        HorizontalDivider(color = palette.border.copy(alpha = 0.35f))
                                    }
                                }
                            }
                        }
                    }
                }

                else -> {
                    when {
                        addTracksLoading -> LoadingState()
                        addAlbumCandidates.isEmpty() -> EmptyState(MusicText.emptyAlbums)
                        else -> {
                            Column(
                                modifier = Modifier.fillMaxWidth().heightIn(max = 300.dp).verticalScroll(rememberScrollState()),
                            ) {
                                addAlbumCandidates.forEach { album ->
                                    val checked = album.album in addTracksSelectedAlbums
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 4.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .epClickable {
                                                addTracksSelectedAlbums = if (checked) {
                                                    addTracksSelectedAlbums - album.album
                                                } else {
                                                    addTracksSelectedAlbums + album.album
                                                }
                                            }
                                            .padding(horizontal = 8.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        MusicSquareCheckbox(checked)
                                        MusicCover(
                                            url = album.coverUrl,
                                            placeholder = "💿",
                                            placeholderSize = 20,
                                            modifier = Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)),
                                        )
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                        ) {
                                            Text(
                                                album.album,
                                                color = palette.text,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(MusicText.tracksCount(album.count), color = palette.text2, fontSize = 11.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // ---------- 弹窗:播放器 ----------
    if (playerVisible) {
        val track = controller.current
        EpDialog(
            title = track?.title?.takeIf { it.isNotBlank() } ?: MusicText.playAction,
            onDismiss = { closePlayer() },
            width = 520.dp,
        ) {
            if (track == null) {
                EmptyState(MusicText.unknownTrack)
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (!track.coverUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = AppConfig.fileUrl(track.coverUrl),
                            contentDescription = null,
                            modifier = Modifier.size(160.dp).clip(RoundedCornerShape(12.dp)),
                            contentScale = ContentScale.Crop,
                        )
                    }
                    if (!track.artist.isNullOrBlank()) {
                        Text(
                            track.artist ?: "",
                            color = palette.text2,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    val playing = controller.isPlaying
                    val loading = controller.isLoading
                    val error = controller.errorMessage
                    val duration = controller.durationMs
                    val position = controller.positionMs
                    if (loading) {
                        CircularProgressIndicator(
                            color = palette.brand,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.padding(vertical = 8.dp),
                        )
                    } else if (error != null) {
                        Text(error, color = palette.danger, fontSize = 13.sp)
                        EpButton(MusicText.retry, { controller.retry() }, small = true)
                    }
                    var dragValue by remember(track.id) { mutableStateOf<Float?>(null) }
                    val sliderMax = duration.coerceAtLeast(1L).toFloat()
                    val sliderValue = (dragValue ?: position.coerceIn(0L, duration.coerceAtLeast(0L)).toFloat())
                        .coerceIn(0f, sliderMax)
                    Slider(
                        value = sliderValue,
                        onValueChange = { dragValue = it },
                        onValueChangeFinished = {
                            dragValue?.let { controller.seekTo(it.toLong()) }
                            dragValue = null
                        },
                        valueRange = 0f..sliderMax,
                        enabled = duration > 0 && !loading && error == null,
                        modifier = Modifier.fillMaxWidth(),
                        colors = SliderDefaults.colors(
                            thumbColor = palette.brand,
                            activeTrackColor = palette.brand,
                            inactiveTrackColor = palette.line,
                        ),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            formatMusicTime(dragValue?.toLong() ?: position),
                            color = palette.text2,
                            fontSize = 11.sp,
                        )
                        Text(formatMusicTime(duration), color = palette.text2, fontSize = 11.sp)
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MusicIconButton(
                            control = MusicControl.Prev,
                            description = MusicText.prevTrack,
                            dimension = 40.dp,
                            onClick = { controller.prev() },
                        )
                        MusicIconButton(
                            control = if (playing) MusicControl.Pause else MusicControl.Play,
                            description = if (playing) MusicText.pauseToggle else MusicText.playAction,
                            dimension = 52.dp,
                            onClick = { controller.toggle() },
                            primary = true,
                        )
                        MusicIconButton(
                            control = MusicControl.Next,
                            description = MusicText.nextTrack,
                            dimension = 40.dp,
                            onClick = { controller.next() },
                        )
                    }
                    val repeatLabel = when (controller.repeatMode) {
                        MusicRepeatMode.OFF -> MusicText.repeatOff
                        MusicRepeatMode.ALL -> MusicText.repeatAll
                        MusicRepeatMode.ONE -> MusicText.repeatOne
                    }
                    var queueOpen by remember(track.id) { mutableStateOf(false) }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        EpButton(repeatLabel, { controller.cycleRepeat() }, small = true)
                        EpButton(
                            if (controller.shuffle) MusicText.shuffleOn else MusicText.shuffleOff,
                            { controller.toggleShuffle() },
                            small = true,
                        )
                        EpButton(MusicText.queueTitle, { queueOpen = !queueOpen }, small = true)
                    }
                    if (queueOpen) {
                        val queue = controller.queue
                        if (queue.isEmpty()) {
                            Text(MusicText.noQueue, color = palette.text2, fontSize = 12.sp)
                        } else {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 180.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .border(1.dp, palette.border, RoundedCornerShape(10.dp))
                                    .verticalScroll(rememberScrollState())
                                    .padding(6.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                queue.forEachIndexed { index, item ->
                                    val active = item.id == track.id
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (active) palette.leafWash else Color.Transparent)
                                            .epClickable { controller.selectQueueIndex(index) }
                                            .padding(horizontal = 8.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            text = "${index + 1}",
                                            color = palette.text.copy(alpha = 0.4f),
                                            fontSize = 11.sp,
                                            modifier = Modifier.width(20.dp),
                                            textAlign = TextAlign.Center,
                                        )
                                        Text(
                                            text = item.displayTitle(),
                                            color = if (active) palette.brand else palette.text,
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        val itemDuration = formatMusicDuration(item.duration)
                                        if (itemDuration.isNotEmpty()) {
                                            Text(itemDuration, color = palette.text2, fontSize = 11.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // ---------- 弹窗:从设备同步 ----------
    if (syncVisible) {
        val prunedPaths = pruneSyncPaths(syncCheckedPaths)
        EpDialog(
            title = MusicText.syncFromDevice,
            onDismiss = { hideSync() },
            width = 560.dp,
            footer = {
                if (syncStep == 2 && !syncRunning) {
                    EpButton(MusicText.back, { backToSyncDevices() }, dialog = true)
                }
                EpButton(
                    if (syncRunning) MusicText.syncInBackground else MusicText.cancel,
                    { hideSync() },
                    dialog = true,
                )
                if (syncStep == 2 && !syncRunning) {
                    EpButton(
                        MusicText.mapNow(prunedPaths.size),
                        { startSync() },
                        kind = EpButtonKind.Primary,
                        dialog = true,
                        enabled = prunedPaths.isNotEmpty(),
                    )
                }
            },
        ) {
            if (syncStep == 1) {
                Text(
                    text = MusicText.mapHintMusic,
                    color = palette.text2,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                )
                when {
                    syncDevicesLoading -> LoadingState()
                    syncDevicesError != null -> {
                        ErrorState(
                            syncDevicesError ?: MusicText.loadFailed,
                            onRetry = { loadSyncDevices() },
                        )
                    }
                    syncDevices.isEmpty() -> EmptyState(MusicText.noDeviceHint)
                    else -> {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            syncDevices.forEach { device ->
                                val active = syncDevice?.id == device.id
                                Box(modifier = Modifier.fillMaxWidth()) {
                                    EpCard(
                                        modifier = Modifier.fillMaxWidth().epClickable { pickSyncDevice(device) },
                                        padding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                                        radius = 10.dp,
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            Text(syncDeviceIcon(device.deviceType), fontSize = 22.sp)
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    device.name,
                                                    color = palette.text,
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Text(device.deviceType, color = palette.text2, fontSize = 11.sp)
                                            }
                                            if (active) {
                                                EpTag(MusicText.selected, kind = EpTagKind.Success)
                                            }
                                        }
                                    }
                                    if (active) {
                                        Box(
                                            modifier = Modifier.matchParentSize().border(
                                                1.5.dp,
                                                palette.brand,
                                                RoundedCornerShape(10.dp),
                                            ),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                val device = syncDevice
                Text(
                    text = MusicText.mapTreeHint(device?.name.orEmpty()),
                    color = palette.text2,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 280.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .border(1.dp, palette.border, RoundedCornerShape(10.dp))
                        .background(palette.bg2.copy(alpha = 0.5f)),
                ) {
                    when {
                        syncRootLoading -> LoadingState()
                        syncRootError != null -> Column(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = syncRootError ?: MusicText.browseFailed,
                                color = palette.danger,
                                fontSize = 12.sp,
                            )
                            if (device != null) {
                                EpButton(MusicText.retry, { loadSyncRoot(device) }, small = true)
                            }
                        }
                        syncRootNodes.isEmpty() -> Box(
                            modifier = Modifier.fillMaxWidth().padding(20.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(MusicText.emptyAlbums, color = palette.text3, fontSize = 12.sp)
                        }
                        else -> Column(
                            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            SyncTreeNodes(
                                nodes = syncRootNodes,
                                depth = 0,
                                expandedPaths = syncExpandedPaths,
                                checkedPaths = syncCheckedPaths,
                                enabled = !syncRunning,
                                onToggleExpand = { node -> device?.let { toggleSyncExpand(node, it) } },
                                onToggleCheck = { path -> if (!syncRunning) toggleSyncPath(path) },
                                onRetryNode = { node -> device?.let { loadSyncNode(node, it) } },
                            )
                        }
                    }
                }
            }

            if (syncRunning) {
                val progress = syncProgress
                val total = progress?.totalDirs ?: 0
                val done = progress?.doneDirs ?: 0
                val fraction = if (total > 0) (done.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        EpProgressBar(fraction = fraction, modifier = Modifier.weight(1f), height = 8.dp)
                        Text("${(fraction * 100).roundToInt()}%", color = palette.text2, fontSize = 12.sp)
                    }
                    val message = progress?.lastAlbum?.takeIf { it.isNotBlank() }?.let { "${MusicText.syncing} · $it" } ?: MusicText.syncing
                    Text(message, color = palette.text2, fontSize = 12.sp)
                }
            } else if (!syncResult.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(palette.bg2)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text(syncResult ?: "", color = palette.text, fontSize = 13.sp)
                }
            }
            if (!syncFailure.isNullOrBlank() && !syncRunning) {
                Text(
                    text = syncFailure ?: "",
                    color = palette.danger,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }

    // ---------- 确认弹窗 ----------
    deleteTrackTarget?.let { target ->
        EpConfirmDialog(
            title = MusicText.tip,
            message = MusicText.deleteTrackConfirm(target.displayTitle()),
            onDismiss = { deleteTrackTarget = null },
            onConfirm = {
                deleteTrackTarget = null
                deleteTrack(target)
            },
        )
    }
    deletePlaylistTarget?.let { target ->
        EpConfirmDialog(
            title = MusicText.tip,
            message = MusicText.deletePlaylistConfirm(target.name),
            onDismiss = { deletePlaylistTarget = null },
            onConfirm = {
                deletePlaylistTarget = null
                deletePlaylist(target)
            },
        )
    }
    if (batchConfirmVisible) {
        EpConfirmDialog(
            title = MusicText.batchDelete,
            message = batchMessage,
            onDismiss = { batchConfirmVisible = false },
            onConfirm = {
                batchConfirmVisible = false
                batchDeleteSelected()
            },
        )
    }
}

// =====================================================================
//  可复用小组件
// =====================================================================

@Composable
private fun SyncTreeNodes(
    nodes: List<MusicSyncTreeNode>,
    depth: Int,
    expandedPaths: List<String>,
    checkedPaths: List<String>,
    enabled: Boolean,
    onToggleExpand: (MusicSyncTreeNode) -> Unit,
    onToggleCheck: (String) -> Unit,
    onRetryNode: (MusicSyncTreeNode) -> Unit,
) {
    val palette = LocalPalette.current
    nodes.forEach { node ->
        val expanded = node.path in expandedPaths
        val checked = node.path in checkedPaths
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (checked) palette.leafWash else Color.Transparent)
                    .padding(start = (4 + depth.coerceAtMost(8) * 16).dp, end = 6.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .epClickable(enabled = enabled) { onToggleExpand(node) },
                    contentAlignment = Alignment.Center,
                ) {
                    if (node.loading) {
                        CircularProgressIndicator(
                            color = palette.brand,
                            strokeWidth = 1.5.dp,
                            modifier = Modifier.size(12.dp),
                        )
                    } else {
                        Text(
                            text = if (expanded) "▾" else "▸",
                            color = palette.text2,
                            fontSize = 13.sp,
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .epClickable(enabled = enabled) { onToggleCheck(node.path) }
                        .padding(vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    MusicSquareCheckbox(checked)
                }
                Text(
                    text = "📁 ${node.name}",
                    color = palette.text,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(6.dp))
                        .epClickable(enabled = enabled) { onToggleExpand(node) }
                        .padding(vertical = 6.dp),
                )
            }
            if (expanded && node.children == null) {
                if (node.error != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = (36 + depth.coerceAtMost(8) * 16).dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = node.error ?: MusicText.browseFailed,
                            color = palette.danger,
                            fontSize = 12.sp,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = MusicText.retry,
                            color = palette.brand,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .epClickable(enabled = enabled) { onRetryNode(node) }
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            } else if (expanded) {
                val children = node.children
                if (children != null && children.isNotEmpty()) {
                    SyncTreeNodes(
                        nodes = children,
                        depth = depth + 1,
                        expandedPaths = expandedPaths,
                        checkedPaths = checkedPaths,
                        enabled = enabled,
                        onToggleExpand = onToggleExpand,
                        onToggleCheck = onToggleCheck,
                        onRetryNode = onRetryNode,
                    )
                }
            }
        }
    }
}

@Composable
private fun MusicInlineLoading() {
    val palette = LocalPalette.current
    Box(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator(color = palette.brand, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun MusicInlineError(message: String, onRetry: () -> Unit) {
    val palette = LocalPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(palette.danger.copy(alpha = if (palette.isDark) 0.12f else 0.06f))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = message,
            modifier = Modifier.weight(1f),
            color = palette.danger,
            fontSize = 12.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = MusicText.retry,
            color = palette.brand,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .epClickable { onRetry() }
                .padding(horizontal = 4.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun MusicDropdown(
    selected: String,
    options: List<Pair<String, String>>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    minHeight: Dp = 32.dp,
    fontSize: Int = 13,
) {
    val palette = LocalPalette.current
    var open by remember { mutableStateOf(false) }
    val label = if (selected.isBlank()) placeholder else options.firstOrNull { it.first == selected }?.second ?: placeholder
    val shape = RoundedCornerShape(10.dp)
    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = minHeight)
                .clip(shape)
                .background(palette.card)
                .border(1.dp, palette.border, shape)
                .epClickable { open = true }
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = label,
                modifier = Modifier.weight(1f),
                color = if (selected.isBlank()) palette.text3 else palette.text,
                fontSize = fontSize.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            WebGlyphIcon(WebGlyph.ChevronDown, palette.text3, size = 12.dp)
        }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            modifier = Modifier.widthIn(min = 150.dp),
        ) {
            options.forEach { (value, text) ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = text,
                            color = if (value == selected) palette.brand else palette.text,
                            fontSize = 13.sp,
                            fontWeight = if (value == selected) FontWeight.Medium else FontWeight.Normal,
                        )
                    },
                    onClick = {
                        open = false
                        onSelect(value)
                    },
                )
            }
        }
    }
}

@Composable
private fun MusicViewToggleButton(
    active: Boolean,
    description: String,
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
) {
    val palette = LocalPalette.current
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (active) palette.leafWash else Color.Transparent)
            .epClickable { onClick() }
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        icon()
    }
}

@Composable
private fun MusicCover(
    url: String?,
    placeholder: String,
    placeholderSize: Int,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    val bg = if (palette.isDark) Color(0xFFE8DCC8).copy(alpha = 0.06f) else Color(0xFFE9E2D7)
    val resolved = AppConfig.fileUrl(url)
    Box(modifier = modifier.background(bg), contentAlignment = Alignment.Center) {
        Text(
            text = placeholder,
            color = if (palette.isDark) Color(0xFFE8DCC8) else Color(0xFFB8A890),
            fontSize = placeholderSize.sp,
            modifier = Modifier.alpha(
                if (palette.isDark) {
                    if (placeholderSize >= 40) 0.2f else 0.35f
                } else {
                    0.5f
                },
            ),
        )
        if (!resolved.isNullOrBlank()) {
            AsyncImage(
                model = resolved,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }
    }
}

@Composable
private fun MusicPickBadge(
    selected: Boolean,
    modifier: Modifier = Modifier,
    dimension: Dp = 22.dp,
) {
    val palette = LocalPalette.current
    Box(
        modifier = modifier
            .size(dimension)
            .clip(CircleShape)
            .background(
                if (selected) {
                    palette.leaf
                } else if (palette.isDark) {
                    palette.card.copy(alpha = 0.85f)
                } else {
                    Color.White.copy(alpha = 0.85f)
                },
            )
            .border(2.dp, if (selected) palette.leaf else palette.text2.copy(alpha = 0.66f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Canvas(modifier = Modifier.size(dimension * 0.56f)) {
                val w = size.width
                val h = size.height
                val path = Path().apply {
                    moveTo(w * 0.12f, h * 0.52f)
                    lineTo(w * 0.40f, h * 0.80f)
                    lineTo(w * 0.90f, h * 0.20f)
                }
                drawPath(
                    path = path,
                    color = palette.card,
                    style = Stroke(width = w * 0.17f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }
        }
    }
}

@Composable
private fun MusicSquareCheckbox(checked: Boolean) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(4.dp)
    Box(
        modifier = Modifier
            .size(18.dp)
            .clip(shape)
            .background(if (checked) palette.brand else Color.Transparent)
            .border(
                1.5.dp,
                if (checked) palette.brand else palette.text3.copy(alpha = 0.7f),
                shape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) {
            Canvas(modifier = Modifier.size(11.dp)) {
                val w = size.width
                val h = size.height
                val path = Path().apply {
                    moveTo(w * 0.10f, h * 0.52f)
                    lineTo(w * 0.40f, h * 0.82f)
                    lineTo(w * 0.92f, h * 0.18f)
                }
                drawPath(
                    path = path,
                    color = palette.brandText,
                    style = Stroke(width = w * 0.2f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }
        }
    }
}

@Composable
private fun trackStatusMark(controller: MusicPlaybackManager, trackId: Long): String? {
    val current = controller.current
    if (current?.id != trackId) return null
    return if (controller.isPlaying) MusicText.playerPlaying else MusicText.playerPaused
}

private fun musicStatusColor(status: String?): Color = when (status?.uppercase()) {
    "VALID" -> Color(0xFF67B26B)
    "MISSING" -> Color(0xFFB96058)
    else -> Color(0xFF9A9A9A)
}

@Composable
private fun MusicTrackListRow(
    track: MusicTrack,
    controller: MusicPlaybackManager,
    selectMode: Boolean,
    selected: Boolean,
    onToggleSelect: () -> Unit,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)? = null,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(12.dp)
    val rowBg = if (selected) palette.leafWash else palette.card
    val borderColor = if (selected) palette.leaf else palette.border
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(
                elevation = if (palette.isWarm) 2.dp else 1.dp,
                shape = shape,
                clip = false,
                ambientColor = Color(0x1A3A2E22),
                spotColor = Color(0x1A3A2E22),
            )
            .clip(shape)
            .background(rowBg, shape)
            .border(if (selected) 1.5.dp else 1.dp, borderColor, shape)
            .then(
                if (onLongPress != null) {
                    Modifier.combinedClickable(onClick = onClick, onLongClick = onLongPress)
                } else {
                    Modifier.epClickable { onClick() }
                },
            )
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (selectMode) {
            MusicPickBadge(
                selected = selected,
                modifier = Modifier.epClickable { onToggleSelect() },
            )
        }
        MusicCover(
            url = track.coverUrl,
            placeholder = "🎵",
            placeholderSize = 24,
            modifier = Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)),
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val mark = trackStatusMark(controller, track.id)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = track.displayTitle(),
                    color = palette.text,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (mark != null) {
                    Text(text = mark, color = palette.text2, fontSize = 11.sp, maxLines = 1)
                }
            }
            val meta = listOfNotNull(
                track.artist?.takeIf { it.isNotBlank() },
                track.album?.takeIf { it.isNotBlank() },
                track.sourceDeviceName?.takeIf { it.isNotBlank() },
            ).joinToString(" · ")
            if (meta.isNotEmpty()) {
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
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MusicTrackGridCard(
    track: MusicTrack,
    controller: MusicPlaybackManager,
    loggedIn: Boolean,
    selectMode: Boolean,
    selected: Boolean,
    playlists: List<MusicPlaylist>,
    onToggleSelect: () -> Unit,
    onClick: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onDelete: () -> Unit,
    onLongPress: (() -> Unit)? = null,
) {
    val palette = LocalPalette.current
    var menuOpen by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(16.dp)
    Box(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (selected) Modifier.border(2.dp, palette.leaf, shape) else Modifier),
        ) {
            EpCard(modifier = Modifier.fillMaxWidth(), padding = PaddingValues(if (palette.isWarm) 20.dp else 0.dp), radius = 16.dp) {
                Box(modifier = Modifier.fillMaxWidth().height(160.dp)) {
                    MusicCover(
                        url = track.coverUrl,
                        placeholder = "🎵",
                        placeholderSize = 42,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(160.dp)
                            .then(
                                if (onLongPress != null) {
                                    Modifier.combinedClickable(onClick = onClick, onLongClick = onLongPress)
                                } else {
                                    Modifier.epClickable { onClick() }
                                },
                            ),
                    )
                    if (!track.sourceDeviceName.isNullOrBlank() && !selectMode) {
                        Row(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(8.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(
                                    if (palette.isDark) palette.card.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.85f),
                                )
                                .border(
                                    1.dp,
                                    palette.brand.copy(alpha = if (palette.isDark) 0.2f else 0.15f),
                                    RoundedCornerShape(6.dp),
                                )
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(musicStatusColor(track.syncStatus)),
                            )
                            Text(
                                text = track.sourceDeviceName.orEmpty(),
                                color = if (palette.isDark) Color(0xFFC9B8A0) else Color(0xFF6B5D4C),
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 110.dp),
                            )
                        }
                    }
                    if (selectMode) {
                        MusicPickBadge(
                            selected = selected,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(8.dp)
                                .epClickable { onToggleSelect() },
                        )
                    }
                }
                Column(
                    modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val mark = trackStatusMark(controller, track.id)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = track.displayTitle(),
                            color = palette.text,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (mark != null) {
                            Text(text = mark, color = palette.text2, fontSize = 11.sp, maxLines = 1)
                        }
                    }
                    if (!track.artist.isNullOrBlank() || !track.album.isNullOrBlank()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            if (!track.artist.isNullOrBlank()) {
                                Text(
                                    text = track.artist ?: "",
                                    color = palette.text2,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.widthIn(max = 160.dp),
                                )
                            }
                            if (!track.album.isNullOrBlank()) {
                                Text(
                                    text = track.album ?: "",
                                    color = palette.text2.copy(alpha = 0.7f),
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.widthIn(max = 160.dp),
                                )
                            }
                        }
                    }
                    val duration = formatMusicDuration(track.duration)
                    val bitrate = track.bitrate?.takeIf { it > 0 }
                    if (duration.isNotEmpty() || bitrate != null) {
                        Row(
                            modifier = Modifier.padding(top = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            if (duration.isNotEmpty()) {
                                Text(
                                    text = duration,
                                    color = palette.text2.copy(alpha = 0.6f),
                                    fontSize = 11.sp,
                                )
                            }
                            if (bitrate != null) {
                                Text(
                                    text = "· ${bitrate}kbps",
                                    color = palette.text2.copy(alpha = 0.6f),
                                    fontSize = 11.sp,
                                )
                            }
                        }
                    }
                }
            }
        }
        if (loggedIn && !selectMode) {
            Box(modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp)) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(
                            if (palette.isDark) palette.card.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.8f),
                        )
                        .epClickable { menuOpen = true }
                        .semantics { contentDescription = MusicText.more },
                    contentAlignment = Alignment.Center,
                ) {
                    MoreDotsIcon(if (palette.isDark) Color(0xFFE8DCC8) else Color(0xFF5C4C3D), 16.dp)
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = MusicText.addToPlaylist,
                                color = if (playlists.isEmpty()) palette.text3 else palette.text,
                                fontSize = 13.sp,
                            )
                        },
                        enabled = playlists.isNotEmpty(),
                        onClick = {
                            menuOpen = false
                            onAddToPlaylist()
                        },
                    )
                    HorizontalDivider(color = palette.border.copy(alpha = 0.6f))
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = MusicText.delete,
                                color = if (palette.isDark) Color(0xFFD9665A) else Color(0xFFB96058),
                                fontSize = 13.sp,
                            )
                        },
                        onClick = {
                            menuOpen = false
                            onDelete()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun MusicAlbumListRow(
    album: MusicAlbum,
    selectMode: Boolean,
    selected: Boolean,
    onToggleSelect: () -> Unit,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)? = null,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(12.dp)
    val rowBg = if (selected) palette.leafWash else palette.card
    val borderColor = if (selected) palette.leaf else palette.border
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(
                elevation = if (palette.isWarm) 2.dp else 1.dp,
                shape = shape,
                clip = false,
                ambientColor = Color(0x1A3A2E22),
                spotColor = Color(0x1A3A2E22),
            )
            .clip(shape)
            .background(rowBg, shape)
            .border(if (selected) 1.5.dp else 1.dp, borderColor, shape)
            .then(
                if (onLongPress != null) {
                    Modifier.combinedClickable(onClick = onClick, onLongClick = onLongPress)
                } else {
                    Modifier.epClickable { onClick() }
                },
            )
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (selectMode) {
            MusicPickBadge(
                selected = selected,
                modifier = Modifier.epClickable { onToggleSelect() },
            )
        }
        MusicCover(
            url = album.coverUrl,
            placeholder = "💿",
            placeholderSize = 24,
            modifier = Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)),
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = album.album,
                color = palette.text,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(text = MusicText.tracksCount(album.count), color = palette.text2, fontSize = 12.sp)
        }
    }
}

@Composable
private fun MusicAlbumGridCard(
    album: MusicAlbum,
    loggedIn: Boolean,
    selectMode: Boolean,
    selected: Boolean,
    playlists: List<MusicPlaylist>,
    onCoverClick: () -> Unit,
    onToggleSelect: () -> Unit,
    onPlayTrack: (MusicTrack) -> Unit,
    onAddToPlaylist: (Long) -> Unit,
    onLongPress: (() -> Unit)? = null,
) {
    val palette = LocalPalette.current
    var menuOpen by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (selected) Modifier.border(2.dp, palette.leaf, shape) else Modifier),
    ) {
        EpCard(modifier = Modifier.fillMaxWidth(), padding = PaddingValues(if (palette.isWarm) 20.dp else 0.dp), radius = 16.dp) {
            Box(modifier = Modifier.fillMaxWidth().height(140.dp)) {
                MusicCover(
                    url = album.coverUrl,
                    placeholder = "💿",
                    placeholderSize = 42,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                        .then(
                            if (onLongPress != null) {
                                Modifier.combinedClickable(onClick = onCoverClick, onLongClick = onLongPress)
                            } else {
                                Modifier.epClickable { onCoverClick() }
                            },
                        ),
                )
                if (selectMode) {
                    MusicPickBadge(
                        selected = selected,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp)
                            .epClickable { onToggleSelect() },
                    )
                }
            }
            Column(
                modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = album.album,
                    color = palette.text,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(text = MusicText.tracksCount(album.count), color = palette.text2, fontSize = 12.sp)
                if (album.tracks.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp)
                            .heightIn(max = 120.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        album.tracks.forEachIndexed { index, track ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = "${index + 1}",
                                    modifier = Modifier.width(18.dp),
                                    color = palette.text.copy(alpha = 0.4f),
                                    fontSize = 11.sp,
                                    textAlign = TextAlign.Center,
                                )
                                Text(
                                    text = track.displayTitle(),
                                    modifier = Modifier
                                        .weight(1f)
                                        .epClickable { onPlayTrack(track) },
                                    color = palette.text,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val duration = formatMusicDuration(track.duration)
                                if (duration.isNotEmpty()) {
                                    Text(duration, color = palette.text2, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
                if (loggedIn && playlists.isNotEmpty() && !selectMode) {
                    Box(modifier = Modifier.padding(top = 8.dp)) {
                        EpButton(MusicText.wholeAlbumToPlaylist, { menuOpen = true }, small = true)
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            playlists.forEach { playlist ->
                                DropdownMenuItem(
                                    text = { Text(playlist.name, color = palette.text, fontSize = 13.sp) },
                                    onClick = {
                                        menuOpen = false
                                        onAddToPlaylist(playlist.id)
                                    },
                                )
                            }
                        }
                    }
                } else {
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MusicPlaylistCard(
    playlist: MusicPlaylist,
    loggedIn: Boolean,
    onView: () -> Unit,
    onSetBgm: () -> Unit,
    onUnsetBgm: () -> Unit,
    onDelete: () -> Unit,
) {
    val palette = LocalPalette.current
    EpCard(modifier = Modifier.fillMaxWidth(), padding = PaddingValues(0.dp), radius = 16.dp) {
        Box(modifier = Modifier.fillMaxWidth().height(160.dp)) {
            val cover = AppConfig.fileUrl(playlist.coverUrl)
            if (!cover.isNullOrBlank()) {
                AsyncImage(
                    model = cover,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize().epClickable { onView() },
                    contentScale = ContentScale.Crop,
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Brush.linearGradient(listOf(palette.card2, palette.bg2)))
                        .epClickable { onView() },
                    contentAlignment = Alignment.Center,
                ) {
                    PlaylistPlaceholderIcon(48.dp)
                }
            }
            if (playlist.isBgm) {
                Text(
                    text = "BGM",
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (palette.isDark) palette.card.copy(alpha = 0.82f) else Color.White.copy(alpha = 0.82f),
                        )
                        .border(
                            1.dp,
                            palette.brand.copy(alpha = if (palette.isDark) 0.2f else 0.15f),
                            RoundedCornerShape(8.dp),
                        )
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                    color = if (palette.isDark) Color(0xFFC9B8A0) else Color(0xFF8A6D4F),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
        Column(
            modifier = Modifier.fillMaxWidth().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = playlist.name,
                color = palette.text,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = MusicText.tracksCount(playlist.trackCount ?: 0),
                color = palette.text2.copy(alpha = 0.7f),
                fontSize = 12.sp,
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FlowRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    EpButton(MusicText.view, { onView() }, small = true)
                    if (loggedIn && !playlist.isBgm) {
                        EpButton(MusicText.setBgm, { onSetBgm() }, kind = EpButtonKind.Primary, small = true)
                    }
                    if (loggedIn && playlist.isBgm) {
                        EpButton(MusicText.unsetBgm, { onUnsetBgm() }, small = true)
                    }
                }
                if (loggedIn) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .epClickable { onDelete() }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                            .semantics { contentDescription = MusicText.delete },
                        contentAlignment = Alignment.Center,
                    ) {
                        EpGlyphIcon(
                            EpGlyph.Delete,
                            if (palette.isDark) Color(0xFFD9665A) else Color(0xFFB96058),
                            size = 14.dp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MusicMiniPlayer(
    controller: MusicPlaybackManager,
    onOpen: () -> Unit,
    onClose: () -> Unit,
) {
    val palette = LocalPalette.current
    val track = controller.current ?: return
    val playing = controller.isPlaying
    val loading = controller.isLoading
    val error = controller.errorMessage
    val duration = controller.durationMs
    val position = controller.positionMs
    val shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(8.dp, shape, clip = false, ambientColor = Color(0x333A2E22), spotColor = Color(0x333A2E22))
            .clip(shape)
            .background(palette.card)
            .border(1.dp, palette.border, shape),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MusicCover(
                url = track.coverUrl,
                placeholder = "🎵",
                placeholderSize = 20,
                modifier = Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)).epClickable { onOpen() },
            )
            Column(
                modifier = Modifier.weight(1f).epClickable { onOpen() },
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Text(
                    text = track.displayTitle(),
                    color = palette.text,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val sub = buildString {
                    track.artist?.takeIf { it.isNotBlank() }?.let { append(it) }
                    if (error != null) {
                        if (isNotEmpty()) append(" · ")
                        append(error)
                    } else if (!playing && !loading) {
                        if (isNotEmpty()) append(" · ")
                        append(MusicText.playerPaused)
                    }
                }
                if (sub.isNotEmpty()) {
                    Text(
                        text = sub,
                        color = if (error != null) palette.danger else palette.text2,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (loading) {
                CircularProgressIndicator(
                    color = palette.brand,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(24.dp),
                )
            } else {
                MusicIconButton(
                    control = MusicControl.Prev,
                    description = MusicText.prevTrack,
                    dimension = 32.dp,
                    onClick = { controller.prev() },
                )
                MusicIconButton(
                    control = if (playing) MusicControl.Pause else MusicControl.Play,
                    description = if (playing) MusicText.pauseToggle else MusicText.playAction,
                    dimension = 36.dp,
                    onClick = { controller.toggle() },
                    primary = true,
                )
                MusicIconButton(
                    control = MusicControl.Next,
                    description = MusicText.nextTrack,
                    dimension = 32.dp,
                    onClick = { controller.next() },
                )
            }
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .epClickable { onClose() }
                    .semantics { contentDescription = MusicText.close },
                contentAlignment = Alignment.Center,
            ) {
                Text("✕", color = palette.text3, fontSize = 13.sp)
            }
        }
        val fraction = if (duration > 0) (position.toFloat() / duration.toFloat()).coerceIn(0f, 1f) else 0f
        Box(modifier = Modifier.fillMaxWidth().height(2.dp).background(palette.line)) {
            Box(modifier = Modifier.fillMaxWidth(fraction).height(2.dp).background(palette.brand))
        }
    }
}

// =====================================================================
//  播放器图标 / 装饰图标
// =====================================================================

private enum class MusicControl { Play, Pause, Prev, Next }

@Composable
private fun MusicIconButton(
    control: MusicControl,
    description: String,
    dimension: Dp,
    onClick: () -> Unit,
    primary: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    Box(
        modifier = modifier
            .size(dimension)
            .clip(CircleShape)
            .background(if (primary) palette.brand else palette.card2)
            .border(1.dp, if (primary) palette.brand else palette.border, CircleShape)
            .epClickable { onClick() }
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        MusicControlIcon(
            control = control,
            tint = if (primary) palette.brandText else palette.text,
            modifier = Modifier.size(dimension * 0.42f),
        )
    }
}

@Composable
private fun MusicControlIcon(
    control: MusicControl,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        when (control) {
            MusicControl.Play -> {
                val path = Path().apply {
                    moveTo(w * 0.26f, h * 0.14f)
                    lineTo(w * 0.88f, h * 0.5f)
                    lineTo(w * 0.26f, h * 0.86f)
                    close()
                }
                drawPath(path, tint)
            }
            MusicControl.Pause -> {
                val barW = w * 0.26f
                val corner = CornerRadius(barW * 0.25f, barW * 0.25f)
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.2f, h * 0.16f),
                    size = Size(barW, h * 0.68f),
                    cornerRadius = corner,
                )
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.54f, h * 0.16f),
                    size = Size(barW, h * 0.68f),
                    cornerRadius = corner,
                )
            }
            MusicControl.Next -> {
                val corner = CornerRadius(w * 0.04f, w * 0.04f)
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.78f, h * 0.18f),
                    size = Size(w * 0.12f, h * 0.64f),
                    cornerRadius = corner,
                )
                val path = Path().apply {
                    moveTo(w * 0.22f, h * 0.18f)
                    lineTo(w * 0.74f, h * 0.5f)
                    lineTo(w * 0.22f, h * 0.82f)
                    close()
                }
                drawPath(path, tint)
            }
            MusicControl.Prev -> {
                val corner = CornerRadius(w * 0.04f, w * 0.04f)
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.1f, h * 0.18f),
                    size = Size(w * 0.12f, h * 0.64f),
                    cornerRadius = corner,
                )
                val path = Path().apply {
                    moveTo(w * 0.78f, h * 0.18f)
                    lineTo(w * 0.26f, h * 0.5f)
                    lineTo(w * 0.78f, h * 0.82f)
                    close()
                }
                drawPath(path, tint)
            }
        }
    }
}

@Composable
private fun MoreDotsIcon(tint: Color, dimension: Dp = 16.dp) {
    Canvas(modifier = Modifier.size(dimension)) {
        val radius = size.width * 0.11f
        drawCircle(tint, radius, Offset(size.width * 0.5f, size.height * 0.2f))
        drawCircle(tint, radius, Offset(size.width * 0.5f, size.height * 0.5f))
        drawCircle(tint, radius, Offset(size.width * 0.5f, size.height * 0.8f))
    }
}

@Composable
private fun ViewGridIcon(tint: Color, dimension: Dp = 14.dp) {
    Canvas(modifier = Modifier.size(dimension)) {
        val s = size.width / 16f
        val corner = CornerRadius(1f * s, 1f * s)
        listOf(1.5f to 1.5f, 9.5f to 1.5f, 1.5f to 9.5f, 9.5f to 9.5f).forEach { (x, y) ->
            drawRoundRect(
                color = tint,
                topLeft = Offset(x * s, y * s),
                size = Size(5f * s, 5f * s),
                cornerRadius = corner,
            )
        }
    }
}

@Composable
private fun ViewListIcon(tint: Color, dimension: Dp = 14.dp) {
    Canvas(modifier = Modifier.size(dimension)) {
        val s = size.width / 16f
        val corner = CornerRadius(1f * s, 1f * s)
        listOf(2.5f, 6.5f, 10.5f).forEach { y ->
            drawRoundRect(
                color = tint,
                topLeft = Offset(1.5f * s, y * s),
                size = Size(13f * s, 3f * s),
                cornerRadius = corner,
            )
        }
    }
}

@Composable
private fun PlaylistPlaceholderIcon(dimension: Dp = 48.dp) {
    Canvas(modifier = Modifier.size(dimension)) {
        val s = size.width / 48f
        drawRoundRect(
            color = Color(0xFFC9B8A0).copy(alpha = 0.5f),
            topLeft = Offset(8f * s, 12f * s),
            size = Size(32f * s, 24f * s),
            cornerRadius = CornerRadius(3f * s, 3f * s),
        )
        drawCircle(
            color = Color(0xFFB88C6E).copy(alpha = 0.6f),
            radius = 2.5f * s,
            center = Offset(16f * s, 20f * s),
        )
        val stroke = Color(0xFFB88C6E).copy(alpha = 0.4f)
        val strokeWidth = 1.5f * s
        drawLine(stroke, Offset(22f * s, 18f * s), Offset(34f * s, 18f * s), strokeWidth, StrokeCap.Round)
        drawLine(stroke, Offset(22f * s, 24f * s), Offset(32f * s, 24f * s), strokeWidth, StrokeCap.Round)
        drawLine(stroke, Offset(22f * s, 30f * s), Offset(30f * s, 30f * s), strokeWidth, StrokeCap.Round)
    }
}

@Composable
private fun PlaylistEmptyIcon(dimension: Dp = 64.dp) {
    Canvas(modifier = Modifier.size(dimension)) {
        val s = size.width / 64f
        drawRoundRect(
            color = Color(0xFFE9E2D7),
            topLeft = Offset(10f * s, 14f * s),
            size = Size(44f * s, 36f * s),
            cornerRadius = CornerRadius(4f * s, 4f * s),
        )
        drawRoundRect(
            color = Color(0xFFD4C5B0),
            topLeft = Offset(10f * s, 14f * s),
            size = Size(44f * s, 36f * s),
            cornerRadius = CornerRadius(4f * s, 4f * s),
            style = Stroke(width = 1.5f * s),
        )
        drawCircle(
            color = Color(0xFFC9B8A0),
            radius = 3f * s,
            center = Offset(20f * s, 24f * s),
        )
        val stroke = Color(0xFFC9B8A0)
        val strokeWidth = 2f * s
        drawLine(stroke, Offset(28f * s, 22f * s), Offset(46f * s, 22f * s), strokeWidth, StrokeCap.Round)
        drawLine(stroke, Offset(28f * s, 30f * s), Offset(44f * s, 30f * s), strokeWidth, StrokeCap.Round)
        drawLine(stroke, Offset(28f * s, 38f * s), Offset(40f * s, 38f * s), strokeWidth, StrokeCap.Round)
    }
}

// =====================================================================
//  本地音频读取辅助
// =====================================================================

private val AUDIO_EXTENSIONS = listOf(
    "mp3", "flac", "wav", "m4a", "aac", "ogg", "oga", "opus", "wma", "ape", "aiff", "aif", "mka", "mp4",
)

private fun queryDisplayName(context: Context, uri: Uri): String? {
    return try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) cursor.getString(index) else null
            } else {
                null
            }
        }
    } catch (_: Exception) {
        null
    }
}

private fun guessAudioExtension(mime: String?): String = when {
    mime == null -> ".mp3"
    mime.contains("mpeg", ignoreCase = true) || mime.contains("mp3", ignoreCase = true) -> ".mp3"
    mime.contains("flac", ignoreCase = true) -> ".flac"
    mime.contains("wav", ignoreCase = true) -> ".wav"
    mime.contains("mp4", ignoreCase = true) || mime.contains("m4a", ignoreCase = true) -> ".m4a"
    mime.contains("aac", ignoreCase = true) -> ".aac"
    mime.contains("ogg", ignoreCase = true) -> ".ogg"
    mime.contains("opus", ignoreCase = true) -> ".opus"
    else -> ".mp3"
}

private fun isAudioUri(context: Context, uri: Uri): Boolean {
    val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull()
    if (!mime.isNullOrBlank()) {
        if (mime.startsWith("audio/", ignoreCase = true)) return true
        // 部分文件管理器对音频返回 application/octet-stream,继续看扩展名
        if (!mime.equals("application/octet-stream", ignoreCase = true)) return false
    }
    val name = queryDisplayName(context, uri) ?: uri.lastPathSegment ?: return false
    val ext = name.substringAfterLast('.', "").lowercase()
    return ext.isNotEmpty() && ext in AUDIO_EXTENSIONS
}

/**
 * 复制到缓存并返回 (文件, 上传文件名)。上传文件名保留原显示名与扩展名,
 * 后端据此解析音频元数据;显示名缺失时按 MIME 补扩展名。
 */
private fun copyAudioToCache(context: Context, uri: Uri, prefix: String, mime: String): Pair<File, String>? {
    val rawName = queryDisplayName(context, uri)?.takeIf { it.isNotBlank() } ?: "audio${guessAudioExtension(mime)}"
    val cleaned = rawName.replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001F]"), "_").trim().ifEmpty { "audio.mp3" }
    val uploadName = if (cleaned.contains('.')) cleaned else "$cleaned${guessAudioExtension(mime)}"
    val ext = uploadName.substringAfterLast('.', "").takeIf { it.isNotEmpty() }?.let { ".$it" } ?: ".mp3"
    val file = File(context.cacheDir, "${prefix}_${UUID.randomUUID()}$ext")
    return try {
        val stream = context.contentResolver.openInputStream(uri)
        if (stream == null) {
            null
        } else {
            stream.use { input ->
                file.outputStream().use { output -> input.copyTo(output) }
            }
            if (file.exists() && file.length() > 0) {
                file to uploadName
            } else {
                runCatching { file.delete() }
                null
            }
        }
    } catch (_: Exception) {
        runCatching { file.delete() }
        null
    }
}

private fun syncDeviceIcon(type: String?): String = when (type?.uppercase()) {
    "BAIDU", "NEXTCLOUD" -> "☁️"
    "WEBDAV" -> "🔗"
    "NAS" -> "🗄️"
    "MOUNT" -> "📁"
    "REMOTE" -> "🌐"
    else -> "💾"
}
