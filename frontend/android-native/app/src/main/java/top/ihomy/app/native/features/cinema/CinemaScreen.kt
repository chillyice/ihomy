@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package top.ihomy.app.nativeclient.features.cinema

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import top.ihomy.app.nativeclient.LocalEnvironment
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
import top.ihomy.app.nativeclient.core.design.EpRadio
import top.ihomy.app.nativeclient.core.design.EpScaffold
import top.ihomy.app.nativeclient.core.design.EpTabs
import top.ihomy.app.nativeclient.core.design.EpTag
import top.ihomy.app.nativeclient.core.design.EpTagKind
import top.ihomy.app.nativeclient.core.design.ErrorState
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.WebGlyph
import top.ihomy.app.nativeclient.core.design.WebGlyphIcon
import top.ihomy.app.nativeclient.core.design.WebToolbar
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.models.AudiencePayload
import top.ihomy.app.nativeclient.core.models.AudienceResponse
import top.ihomy.app.nativeclient.core.models.AudienceSaveResponse
import top.ihomy.app.nativeclient.core.models.ShareDefaultsResponse
import top.ihomy.app.nativeclient.core.models.ShareFamily
import top.ihomy.app.nativeclient.core.models.SharedFrom
import top.ihomy.app.nativeclient.core.models.UploadResult
import top.ihomy.app.nativeclient.core.net.ApiError
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt

// ---------- 接口模型(字段对应后端 VideoService / VideoWish / 存储接口) ----------

@Serializable
data class VideoItem(
    val id: Long = 0,
    val title: String = "",
    val originalTitle: String? = null,
    val mediaType: String = "movie",
    val genres: String? = null,
    val region: String? = null,
    val year: Int? = null,
    val language: String? = null,
    val duration: Int? = null,
    val episodes: Int? = null,
    val director: String? = null,
    val actors: String? = null,
    val rating: Double? = null,
    val intro: String? = null,
    val poster: String? = null,
    val videoUrl: String? = null,
    val uploaderId: Long? = null,
    val uploaderName: String? = null,
    val sourceDeviceId: Long? = null,
    val sourceDir: String? = null,
    val syncStatus: String? = null,
    val sourceDeviceName: String? = null,
    val createdAt: String? = null,
    val familyId: Long? = null,
    val visibility: String? = null,
    val readOnly: Boolean = false,
    val sharedFrom: SharedFrom? = null,
)

@Serializable
data class VideoWishItem(
    val id: Long = 0,
    val title: String = "",
    val genres: String? = null,
    val reason: String? = null,
    val status: String = "PENDING",
    val requesterId: Long? = null,
    val requesterName: String? = null,
    val createdAt: String? = null,
)

@Serializable
data class VideoPayload(
    val title: String,
    val originalTitle: String? = null,
    val mediaType: String = "movie",
    val genres: String? = null,
    val region: String? = null,
    val year: Int? = null,
    val language: String? = null,
    val duration: Int? = null,
    val episodes: Int? = null,
    val director: String? = null,
    val actors: String? = null,
    val rating: Double? = null,
    val intro: String? = null,
    val poster: String? = null,
    val videoUrl: String? = null,
    val visibility: String = "FAMILY",
)

@Serializable
data class VideoWishPayload(
    val title: String,
    val genres: String? = null,
    val reason: String? = null,
)

@Serializable
data class PlayUrlResponse(val url: String = "")

@Serializable
data class TaskIdResponse(val taskId: Long = 0)

@Serializable
data class VideoMapPayload(
    val deviceId: Long,
    val paths: List<String>,
)

@Serializable
data class StorageDeviceOption(
    val id: Long = 0,
    val name: String = "",
    val deviceType: String = "",
    val rootPath: String? = null,
    val status: String? = null,
)

@Serializable
data class BrowseEntry(
    val name: String = "",
    val isDir: Boolean = false,
    val size: Long? = null,
    val modified: Long? = null,
)

@Serializable
data class SyncProgress(
    val status: String = "",
    val totalDirs: Int = 0,
    val doneDirs: Int = 0,
    val message: String? = null,
    val lastAlbum: String? = null,
    val videos: Int? = null,
)

// ---------- 文案与常量(与 Web cinema 块保持一致) ----------

internal val CINEMA_GENRES = listOf(
    "剧情", "喜剧", "动作", "爱情", "科幻", "动画", "悬疑", "惊悚", "恐怖", "纪录片",
    "音乐", "犯罪", "冒险", "奇幻", "家庭", "历史", "战争", "武侠", "灾难", "运动",
    "歌舞", "西部", "儿童", "短片", "经典", "文艺", "枪战", "写实", "实验", "戏曲",
)

internal val CINEMA_REGIONS = listOf(
    "中国大陆", "香港", "台湾", "美国", "英国", "日本", "韩国", "法国", "德国", "意大利",
    "西班牙", "印度", "泰国", "俄罗斯", "加拿大", "澳大利亚", "巴西", "瑞典", "丹麦", "其他",
)

internal val CINEMA_VISIBILITY_OPTIONS = listOf(
    "PUBLIC" to "公开",
    "CIRCLE" to "亲友圈",
    "FAMILY" to "家庭",
    "PRIVATE" to "私密",
)

internal fun cinemaTypeLabel(mediaType: String?): String = when (mediaType) {
    "movie" -> "电影"
    "series" -> "剧集"
    else -> "视频"
}

internal fun cinemaVisibilityLabel(value: String?): String {
    val key = value?.takeIf { it.isNotBlank() } ?: "FAMILY"
    return CINEMA_VISIBILITY_OPTIONS.firstOrNull { it.first == key }?.second ?: "家庭"
}

internal fun splitGenres(value: String?): List<String> =
    value.orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }

internal fun formatCinemaRating(value: Double?): String {
    if (value == null) return ""
    return if (value == value.toLong().toDouble()) {
        value.toLong().toString()
    } else {
        String.format(Locale.US, "%.1f", value)
    }
}

/** Web formatDate:本地化日期(中文环境即 2026/12/25) */
internal fun formatCinemaDate(value: String?): String {
    val raw = value?.trim().orEmpty()
    if (raw.isEmpty()) return ""
    val datePart = raw.take(10)
    if (datePart.length == 10 && datePart[4] == '-' && datePart[7] == '-') {
        val y = datePart.substring(0, 4).toIntOrNull() ?: return datePart
        val m = datePart.substring(5, 7).toIntOrNull() ?: return datePart
        val d = datePart.substring(8, 10).toIntOrNull() ?: return datePart
        return "$y/$m/$d"
    }
    return raw
}

internal fun sharedFromLabel(shared: SharedFrom?): String? {
    if (shared == null) return null
    val name = shared.alias?.takeIf { it.isNotBlank() } ?: shared.familyName?.takeIf { it.isNotBlank() }
    return name?.let { "来自 $it" }
}

// ---------- 页面 ----------

/** 放映厅原生页:1:1 移植 cinema/Cinema.vue 的媒体库 + 视频库 + 想看列表。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CinemaScreen(
    onBack: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
    onOpenVideo: (Long) -> Unit = {},
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val loggedIn = env.session.isLoggedIn
    val isOwner = env.session.isOwner

    var tab by remember { mutableStateOf(if (env.session.isLoggedIn) "media" else "library") }
    var viewMode by remember { mutableStateOf("grid") }
    var refreshKey by remember { mutableIntStateOf(0) }
    var wishRefreshKey by remember { mutableIntStateOf(0) }

    val mediaState = remember { CinemaMediaState() }
    val syncController = remember { CinemaSyncController() }
    var mediaDetailId by remember { mutableStateOf<String?>(null) }
    var mediaPlayingItem by remember { mutableStateOf<CinemaPlaybackItem?>(null) }
    var playingVideo by remember { mutableStateOf<VideoItem?>(null) }

    var videos by remember { mutableStateOf<List<VideoItem>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf(false) }
    var wishes by remember { mutableStateOf<List<VideoWishItem>>(emptyList()) }
    var wishLoading by remember { mutableStateOf(false) }
    var wishError by remember { mutableStateOf(false) }

    var keyword by remember { mutableStateOf("") }
    var sourceFilter by remember { mutableStateOf("") }
    var typeFilter by remember { mutableStateOf("") }
    var genreFilter by remember { mutableStateOf("") }

    var selectMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var batchDeleting by remember { mutableStateOf(false) }
    var batchConfirm by remember { mutableStateOf(false) }
    var refreshBusy by remember { mutableStateOf(false) }

    // 删除 / 编辑 / 想看 / 分享
    var deleteTarget by remember { mutableStateOf<VideoItem?>(null) }
    var deleting by remember { mutableStateOf(false) }
    var editorVisible by remember { mutableStateOf(false) }
    var editTarget by remember { mutableStateOf<VideoItem?>(null) }
    var saving by remember { mutableStateOf(false) }
    var posterUploading by remember { mutableStateOf(false) }
    var videoUploading by remember { mutableStateOf(false) }

    var fTitle by remember { mutableStateOf("") }
    var fOriginalTitle by remember { mutableStateOf("") }
    var fMediaType by remember { mutableStateOf("movie") }
    var fGenres by remember { mutableStateOf<List<String>>(emptyList()) }
    var fGenreInput by remember { mutableStateOf("") }
    var fRegion by remember { mutableStateOf("") }
    var regionMenuOpen by remember { mutableStateOf(false) }
    var fYear by remember { mutableStateOf("") }
    var fLanguage by remember { mutableStateOf("") }
    var fDuration by remember { mutableStateOf("") }
    var fDirector by remember { mutableStateOf("") }
    var fActors by remember { mutableStateOf("") }
    var fRating by remember { mutableStateOf("") }
    var fIntro by remember { mutableStateOf("") }
    var fPoster by remember { mutableStateOf("") }
    var fVideoUrl by remember { mutableStateOf("") }
    var fSourceDeviceId by remember { mutableStateOf<Long?>(null) }
    var fVisibility by remember { mutableStateOf("FAMILY") }

    var edFamilies by remember { mutableStateOf<List<ShareFamily>>(emptyList()) }
    var edSelected by remember { mutableStateOf<List<Long>>(emptyList()) }
    var edCanShare by remember { mutableStateOf(true) }
    var edLoaded by remember { mutableStateOf(false) }
    var edLoading by remember { mutableStateOf(false) }

    var wishDialogVisible by remember { mutableStateOf(false) }
    var wTitle by remember { mutableStateOf("") }
    var wGenres by remember { mutableStateOf<List<String>>(emptyList()) }
    var wGenreInput by remember { mutableStateOf("") }
    var wReason by remember { mutableStateOf("") }
    var wishSaving by remember { mutableStateOf(false) }
    var wishDeleteTarget by remember { mutableStateOf<VideoWishItem?>(null) }
    var wishDeleting by remember { mutableStateOf(false) }
    var wishBusyId by remember { mutableStateOf<Long?>(null) }

    var shareTarget by remember { mutableStateOf<VideoItem?>(null) }
    var shareLoading by remember { mutableStateOf(false) }
    var shareFamilies by remember { mutableStateOf<List<ShareFamily>>(emptyList()) }
    var shareSelected by remember { mutableStateOf<List<Long>>(emptyList()) }
    var shareCanShare by remember { mutableStateOf(true) }

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    fun safeDeviceId(value: Long?): Boolean = value != null && value != 0L

    fun toggleSelected(id: Long) {
        selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
    }

    fun exitSelect() {
        selectMode = false
        selectedIds = emptySet()
    }

    // 拉取视频库(筛选在前端做,全量拉取)
    LaunchedEffect(refreshKey, loggedIn) {
        if (!loggedIn) {
            videos = emptyList()
            loading = false
            loadError = false
            return@LaunchedEffect
        }
        loading = true
        loadError = false
        try {
            videos = env.api.get<List<VideoItem>>("/video/list")
        } catch (_: Exception) {
            loadError = true
            videos = emptyList()
        } finally {
            loading = false
        }
    }

    // 拉取想看列表
    LaunchedEffect(wishRefreshKey, loggedIn) {
        if (!loggedIn) {
            wishes = emptyList()
            wishLoading = false
            wishError = false
            return@LaunchedEffect
        }
        wishLoading = true
        wishError = false
        try {
            wishes = env.api.get<List<VideoWishItem>>("/video/wish/list")
        } catch (_: Exception) {
            wishes = emptyList()
            wishError = true
        } finally {
            wishLoading = false
        }
    }

    // 媒体库按需加载;退出登录或从媒体库切走不丢已拉取内容,退出登录时清空。
    LaunchedEffect(tab, loggedIn) {
        if (!loggedIn) {
            mediaState.reset()
            if (tab == "media") tab = "library"
            return@LaunchedEffect
        }
        if (tab == "media" && !mediaState.loaded && !mediaState.loading) {
            mediaState.load(env.api, scope, true)
        }
    }

    val filtered = videos.filter { v ->
        if (keyword.isNotBlank()) {
            val k = keyword.trim().lowercase()
            val hay = "${v.title} ${v.originalTitle.orEmpty()}".lowercase()
            if (!hay.contains(k)) return@filter false
        }
        if (sourceFilter == "LOCAL" && safeDeviceId(v.sourceDeviceId)) return@filter false
        if (sourceFilter.isNotEmpty() && sourceFilter != "LOCAL" && v.sourceDeviceId?.toString() != sourceFilter) {
            return@filter false
        }
        if (typeFilter.isNotEmpty() && v.mediaType != typeFilter) return@filter false
        if (genreFilter.isNotEmpty() && genreFilter !in splitGenres(v.genres)) return@filter false
        true
    }

    val sourceOptions = buildList {
        val seen = linkedMapOf<String, String>()
        videos.forEach { v ->
            if (safeDeviceId(v.sourceDeviceId) && !v.sourceDeviceName.isNullOrBlank()) {
                seen[v.sourceDeviceId.toString()] = v.sourceDeviceName
            }
        }
        seen.forEach { (value, label) -> add(value to label) }
    }

    val genreOptions = (CINEMA_GENRES + videos.flatMap { splitGenres(it.genres) }).distinct()

    val hasMapped = videos.any { safeDeviceId(it.sourceDeviceId) }

    fun loadEditorAudience(videoId: Long?) {
        edFamilies = emptyList()
        edSelected = emptyList()
        edCanShare = true
        edLoaded = false
        edLoading = true
        scope.launch {
            try {
                val defaults = env.api.get<ShareDefaultsResponse>("/family/share-default")
                edFamilies = defaults.families
                if (videoId != null) {
                    val audience = env.api.get<AudienceResponse>("/video/$videoId/audience")
                    edSelected = audience.selectedFamilyIds
                    edCanShare = audience.canShare
                } else {
                    edSelected = defaults.targetFamilyIds
                }
            } catch (_: Exception) {
                edCanShare = false
            } finally {
                edLoaded = true
                edLoading = false
            }
        }
    }

    fun openEditor(v: VideoItem?) {
        editTarget = v
        fTitle = v?.title.orEmpty()
        fOriginalTitle = v?.originalTitle.orEmpty()
        fMediaType = v?.mediaType?.takeIf { it.isNotBlank() } ?: "movie"
        fGenres = splitGenres(v?.genres)
        fGenreInput = ""
        fRegion = v?.region.orEmpty()
        fYear = v?.year?.toString().orEmpty()
        fLanguage = v?.language.orEmpty()
        fDuration = (if (fMediaType == "series") v?.episodes else v?.duration)?.toString().orEmpty()
        fDirector = v?.director.orEmpty()
        fActors = v?.actors.orEmpty()
        fRating = v?.rating?.let { formatCinemaRating(it) }.orEmpty()
        fIntro = v?.intro.orEmpty()
        fPoster = v?.poster.orEmpty()
        fVideoUrl = v?.videoUrl.orEmpty()
        fSourceDeviceId = v?.sourceDeviceId
        fVisibility = v?.visibility?.takeIf { it.isNotBlank() } ?: "FAMILY"
        editorVisible = true
        loadEditorAudience(v?.id)
    }

    fun addEditorGenre() {
        val g = fGenreInput.trim()
        if (g.isNotEmpty() && g !in fGenres) fGenres = fGenres + g
        fGenreInput = ""
    }

    fun saveVideo() {
        if (saving) return
        val cleanTitle = fTitle.trim()
        if (cleanTitle.isEmpty()) {
            toast("请输入片名")
            return
        }
        val mapped = safeDeviceId(fSourceDeviceId)
        if (!mapped && fVideoUrl.isBlank()) {
            toast("请上传视频文件")
            return
        }
        saving = true
        scope.launch {
            try {
                val allGenres = (fGenres + fGenreInput.trim().split(',').map { it.trim() }.filter { it.isNotEmpty() })
                    .distinct()
                val mediaType = fMediaType.ifBlank { "movie" }
                val parsedYear = fYear.trim().toIntOrNull()?.coerceIn(1900, 2100)
                val parsedDuration = fDuration.trim().toIntOrNull()?.coerceIn(0, 99999)
                val parsedRating = fRating.trim().toDoubleOrNull()
                    ?.coerceIn(0.0, 10.0)
                    ?.let { (it * 10).roundToInt() / 10.0 }
                val payload = VideoPayload(
                    title = cleanTitle,
                    originalTitle = fOriginalTitle.trim().ifBlank { null },
                    mediaType = mediaType,
                    genres = allGenres.takeIf { it.isNotEmpty() }?.joinToString(","),
                    region = fRegion.trim().ifBlank { null },
                    year = parsedYear,
                    language = fLanguage.trim().ifBlank { null },
                    duration = if (mediaType == "series") null else parsedDuration,
                    episodes = if (mediaType == "series") parsedDuration else null,
                    director = fDirector.trim().ifBlank { null },
                    actors = fActors.trim().ifBlank { null },
                    rating = parsedRating,
                    intro = fIntro.trim().ifBlank { null },
                    poster = fPoster.trim().ifBlank { null },
                    videoUrl = if (mapped) null else fVideoUrl.trim().ifBlank { null },
                    visibility = fVisibility,
                )
                val videoId: Long? = if (editTarget != null) {
                    env.api.put<VideoItem, VideoPayload>("/video/${editTarget!!.id}", payload).id
                } else {
                    env.api.post<VideoItem, VideoPayload>("/video", payload).id
                }
                // 亲友圈:保存勾选的家庭;其余档位清空受众(取消分享)
                val picked: List<Long>? = if (edLoaded && edCanShare) {
                    if (fVisibility == "CIRCLE") edSelected else emptyList()
                } else {
                    null
                }
                if (videoId != null && videoId != 0L && picked != null) {
                    try {
                        val res = env.api.put<AudienceSaveResponse, AudiencePayload>(
                            "/video/$videoId/audience",
                            AudiencePayload(picked),
                        )
                        if (picked.isNotEmpty() && res.targetCount == 0) {
                            toast("还没有勾选具体家庭，保存后仍然只有自家人能看到。")
                        }
                    } catch (_: Exception) {
                        toast("内容已保存，但分享没有设置成功")
                    }
                }
                toast("操作成功")
                editorVisible = false
                refreshKey++
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "保存失败")
            } finally {
                saving = false
            }
        }
    }

    fun deleteVideo() {
        val target = deleteTarget ?: return
        if (deleting) return
        deleting = true
        scope.launch {
            try {
                env.api.delete<Unit>("/video/${target.id}")
                toast("已删除")
                deleteTarget = null
                refreshKey++
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "删除失败")
            } finally {
                deleting = false
            }
        }
    }

    fun batchDelete() {
        if (batchDeleting) return
        batchDeleting = true
        scope.launch {
            try {
                for (id in selectedIds.toList()) {
                    env.api.delete<Unit>("/video/$id")
                }
                toast("已删除")
                batchConfirm = false
                exitSelect()
                refreshKey++
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "删除失败")
            } finally {
                batchDeleting = false
            }
        }
    }

    fun refreshMap() {
        if (refreshBusy) return
        refreshBusy = true
        startCinemaRefreshMap(
            api = env.api,
            scope = scope,
            toast = ::toast,
            onDone = {
                refreshKey++
                if (tab == "media") mediaState.load(env.api, scope, loggedIn)
            },
            onSettled = { refreshBusy = false },
        )
    }

    fun addWishGenre() {
        val g = wGenreInput.trim()
        if (g.isNotEmpty() && g !in wGenres) wGenres = wGenres + g
        wGenreInput = ""
    }

    fun submitWish() {
        if (wishSaving) return
        val cleanTitle = wTitle.trim()
        if (cleanTitle.isEmpty()) {
            toast("请输入想看的片名")
            return
        }
        wishSaving = true
        scope.launch {
            try {
                val allGenres = (wGenres + wGenreInput.trim().split(',').map { it.trim() }.filter { it.isNotEmpty() })
                    .distinct()
                env.api.post<VideoWishItem, VideoWishPayload>(
                    "/video/wish",
                    VideoWishPayload(
                        title = cleanTitle,
                        genres = allGenres.takeIf { it.isNotEmpty() }?.joinToString(","),
                        reason = wReason.trim().ifBlank { null },
                    ),
                )
                toast("想看请求已提交")
                wishDialogVisible = false
                wishRefreshKey++
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "提交失败")
            } finally {
                wishSaving = false
            }
        }
    }

    fun markWishDone(w: VideoWishItem) {
        if (wishBusyId != null) return
        wishBusyId = w.id
        scope.launch {
            try {
                env.api.put<Unit>("/video/wish/${w.id}/done")
                toast("已标记入库")
                wishRefreshKey++
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "操作失败")
            } finally {
                wishBusyId = null
            }
        }
    }

    fun deleteWish() {
        val target = wishDeleteTarget ?: return
        if (wishDeleting) return
        wishDeleting = true
        scope.launch {
            try {
                env.api.delete<Unit>("/video/wish/${target.id}")
                toast("已删除")
                wishDeleteTarget = null
                wishRefreshKey++
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "删除失败")
            } finally {
                wishDeleting = false
            }
        }
    }

    fun openShare(v: VideoItem) {
        shareTarget = v
        shareLoading = true
        shareFamilies = emptyList()
        shareSelected = emptyList()
        shareCanShare = true
        scope.launch {
            try {
                val defaults = env.api.get<ShareDefaultsResponse>("/family/share-default")
                val audience = env.api.get<AudienceResponse>("/video/${v.id}/audience")
                shareFamilies = defaults.families
                shareSelected = audience.selectedFamilyIds
                shareCanShare = audience.canShare
            } catch (_: Exception) {
                shareCanShare = false
            } finally {
                shareLoading = false
            }
        }
    }

    fun saveShare() {
        val target = shareTarget ?: return
        val picked = shareSelected
        shareTarget = null
        scope.launch {
            try {
                val res = env.api.put<AudienceSaveResponse, AudiencePayload>(
                    "/video/${target.id}/audience",
                    AudiencePayload(picked),
                )
                if (picked.isNotEmpty() && res.targetCount == 0) {
                    toast("还没有勾选具体家庭，保存后仍然只有自家人能看到。")
                } else {
                    toast("已保存")
                }
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "保存失败")
            }
        }
    }

    // ---------- 图片/视频上传 ----------

    val posterPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null || posterUploading) return@rememberLauncherForActivityResult
        posterUploading = true
        scope.launch {
            var temp: File? = null
            try {
                val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
                val ext = when {
                    mime.contains("png") -> "png"
                    mime.contains("webp") -> "webp"
                    mime.contains("gif") -> "gif"
                    else -> "jpg"
                }
                val part = withContext(Dispatchers.IO) {
                    val file = File(context.cacheDir, "cinema_poster_${UUID.randomUUID()}.$ext")
                    temp = file
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        file.outputStream().use { output -> input.copyTo(output) }
                    }
                    MultipartBody.Part.createFormData(
                        "file",
                        "poster.$ext",
                        file.asRequestBody(mime.toMediaTypeOrNull()),
                    )
                }
                val uploaded = env.api.postMultipart<UploadResult>("/video/upload", listOf(part))
                fPoster = uploaded.url
                toast("海报上传成功")
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "上传失败")
            } finally {
                withContext(Dispatchers.IO) { runCatching { temp?.delete() } }
                posterUploading = false
            }
        }
    }

    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null || videoUploading) return@rememberLauncherForActivityResult
        videoUploading = true
        scope.launch {
            var temp: File? = null
            try {
                val mime = context.contentResolver.getType(uri) ?: "video/mp4"
                val ext = mime.substringAfter('/', "mp4").substringBefore(';').ifBlank { "mp4" }
                val part = withContext(Dispatchers.IO) {
                    val file = File(context.cacheDir, "cinema_video_${UUID.randomUUID()}.$ext")
                    temp = file
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        file.outputStream().use { output -> input.copyTo(output) }
                    }
                    MultipartBody.Part.createFormData(
                        "file",
                        "video.$ext",
                        file.asRequestBody(mime.toMediaTypeOrNull()),
                    )
                }
                val uploaded = env.api.postMultipart<UploadResult>("/video/upload", listOf(part))
                fVideoUrl = uploaded.url
                toast("视频上传成功")
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "上传失败")
            } finally {
                withContext(Dispatchers.IO) { runCatching { temp?.delete() } }
                videoUploading = false
            }
        }
    }

    // ---------- 页面骨架 ----------

    EpScaffold(
        title = "放映厅",
        onBack = onBack,
        onOpenWeb = onOpenWeb,
        webPath = "/cinema",
        onRefresh = {
            if (tab == "media") {
                mediaState.load(env.api, scope, loggedIn)
            } else {
                refreshKey++
                wishRefreshKey++
            }
        },
    ) {
        WebToolbar {
            if (tab == "media" && !selectMode) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        EpInput(
                            value = mediaState.keyword,
                            onValueChange = { mediaState.keyword = it },
                            modifier = Modifier.width(180.dp),
                            placeholder = "搜索片名",
                            minHeight = 32.dp,
                            clearable = true,
                            leading = { EpGlyphIcon(EpGlyph.Search, palette.text3, size = 14.dp) },
                        )
                        CinemaDropdown(
                            value = mediaState.typeFilter,
                            placeholder = "类型",
                            options = listOf("" to "全部类型", "Movie" to "电影", "Series" to "剧集"),
                            onSelect = { mediaState.typeFilter = it },
                            modifier = Modifier.width(110.dp),
                        )
                        CinemaDropdown(
                            value = mediaState.genreFilter,
                            placeholder = "题材",
                            options = mediaState.genreOptions.map { it to it },
                            onSelect = { mediaState.genreFilter = it },
                            modifier = Modifier.width(130.dp),
                            clearable = true,
                        )
                        CinemaDropdown(
                            value = mediaState.countryFilter,
                            placeholder = "地区",
                            options = mediaState.countryOptions.map { it to it },
                            onSelect = { mediaState.countryFilter = it },
                            modifier = Modifier.width(130.dp),
                            clearable = true,
                        )
                        CinemaDropdown(
                            value = mediaState.yearFilter,
                            placeholder = "年代",
                            options = mediaState.yearOptions.map { it to it },
                            onSelect = { mediaState.yearFilter = it },
                            modifier = Modifier.width(120.dp),
                            clearable = true,
                        )
                    }
                    if (loggedIn && mediaState.status?.connected == true) {
                        Spacer(Modifier.height(8.dp))
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            EpButton(
                                text = "刷新",
                                onClick = { mediaState.load(env.api, scope, loggedIn) },
                                small = true,
                                loading = mediaState.loading,
                            )
                        }
                    }
                }
            } else if (selectMode) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                ) {
                    Text(
                        text = "已选 ${selectedIds.size} 个视频",
                        color = palette.text2,
                        fontSize = 13.sp,
                    )
                    EpButton(
                        text = "全选",
                        onClick = { selectedIds = filtered.filter { !it.readOnly }.map { it.id }.toSet() },
                        small = true,
                    )
                    EpButton(text = "取消选择", onClick = { exitSelect() }, small = true)
                    EpButton(
                        text = "删除所选",
                        onClick = { batchConfirm = true },
                        kind = EpButtonKind.Danger,
                        small = true,
                        enabled = selectedIds.isNotEmpty(),
                        loading = batchDeleting,
                    )
                }
            } else {
                Column(modifier = Modifier.fillMaxWidth()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        EpInput(
                            value = keyword,
                            onValueChange = { keyword = it },
                            modifier = Modifier.width(200.dp),
                            placeholder = "搜索片名",
                            minHeight = 32.dp,
                            clearable = true,
                            leading = { EpGlyphIcon(EpGlyph.Search, palette.text3, size = 14.dp) },
                        )
                        CinemaDropdown(
                            value = sourceFilter,
                            placeholder = "全部来源",
                            options = listOf("" to "全部来源", "LOCAL" to "本地上传") + sourceOptions,
                            onSelect = { sourceFilter = it },
                            modifier = Modifier.width(150.dp),
                        )
                        CinemaDropdown(
                            value = typeFilter,
                            placeholder = "全部类型",
                            options = listOf(
                                "" to "全部类型",
                                "movie" to "电影",
                                "series" to "剧集",
                                "other" to "视频",
                            ),
                            onSelect = { typeFilter = it },
                            modifier = Modifier.width(120.dp),
                        )
                        CinemaDropdown(
                            value = genreFilter,
                            placeholder = "题材",
                            options = genreOptions.map { it to it },
                            onSelect = { genreFilter = it },
                            modifier = Modifier.width(140.dp),
                            clearable = true,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (palette.isDark) Color.White.copy(alpha = 0.06f) else Color(0x0F3A2E22))
                                .padding(2.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            ViewToggleButton(
                                active = viewMode == "grid",
                                description = "网格视图",
                                onClick = { viewMode = "grid" },
                            ) { tint ->
                                EpGlyphIcon(EpGlyph.Picture, tint, size = 14.dp)
                            }
                            ViewToggleButton(
                                active = viewMode == "list",
                                description = "列表视图",
                                onClick = { viewMode = "list" },
                            ) { tint ->
                                EpGlyphIcon(EpGlyph.List, tint, size = 14.dp)
                            }
                        }
                        if (loggedIn && tab == "library" && filtered.any { !it.readOnly }) {
                            EpButton(
                                text = "选择",
                                onClick = { if (selectMode) exitSelect() else selectMode = true },
                                small = true,
                            )
                        }
                        if (loggedIn) {
                            EpButton(
                                text = "想看",
                                onClick = {
                                    wTitle = ""
                                    wGenres = emptyList()
                                    wGenreInput = ""
                                    wReason = ""
                                    wishDialogVisible = true
                                },
                                small = true,
                            )
                        }
                        if (isOwner && hasMapped) {
                            EpButton(
                                text = "刷新映射",
                                onClick = { refreshMap() },
                                small = true,
                                loading = refreshBusy,
                            )
                        }
                        if (isOwner) {
                            EpButton(
                                text = "从设备同步",
                                onClick = {
                                    syncController.open(env.api, env.scope, ::toast) {
                                        refreshKey++
                                        if (tab == "media") mediaState.load(env.api, scope, loggedIn)
                                    }
                                },
                                small = true,
                            )
                        }
                        if (loggedIn) {
                            EpButton(
                                text = "上传视频",
                                onClick = { openEditor(null) },
                                kind = EpButtonKind.Primary,
                                small = true,
                            )
                        }
                    }
                }
            }
        }

        EpTabs(
            tabs = listOf("media" to "媒体库", "library" to "视频库", "wish" to "想看列表"),
            selected = tab,
            onSelect = {
                tab = it
                if (it != "library") exitSelect()
            },
        )

        if (tab == "media") {
            CinemaMediaSection(
                state = mediaState,
                loggedIn = loggedIn,
                isOwner = isOwner,
                onRefresh = { mediaState.load(env.api, scope, loggedIn) },
                onOpenEngineSettings = { onOpenWeb("/settings?tab=media", "放映厅设置") },
                onOpenDetail = { mediaDetailId = it.id },
                onPlay = { mediaPlayingItem = it },
            )
        } else if (tab == "library") {
            when {
                loading && videos.isEmpty() -> LoadingState()
                filtered.isNotEmpty() && viewMode == "list" -> {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        filtered.forEach { v ->
                            VideoListRow(
                                video = v,
                                selected = v.id in selectedIds,
                                selectMode = selectMode,
                                onClick = {
                                    if (selectMode) {
                                        if (!v.readOnly) toggleSelected(v.id)
                                    } else {
                                        playingVideo = v
                                    }
                                },
                                onLongPress = if (loggedIn && !selectMode && !v.readOnly) {
                                    {
                                        selectMode = true
                                        selectedIds = setOf(v.id)
                                    }
                                } else {
                                    null
                                },
                            )
                        }
                    }
                }
                filtered.isNotEmpty() -> {
                    EpAdaptiveGrid(
                        items = filtered,
                        minCellWidth = 260.dp,
                        spacing = 16.dp,
                    ) { v ->
                        VideoGridCard(
                            video = v,
                            selected = v.id in selectedIds,
                            selectMode = selectMode,
                            loggedIn = loggedIn,
                            onCardClick = {
                                if (selectMode) {
                                    if (!v.readOnly) toggleSelected(v.id)
                                } else {
                                    playingVideo = v
                                }
                            },
                            onLongPress = if (loggedIn && !selectMode && !v.readOnly) {
                                {
                                    selectMode = true
                                    selectedIds = setOf(v.id)
                                }
                            } else {
                                null
                            },
                            onShare = { openShare(v) },
                            onEdit = { openEditor(v) },
                            onDelete = { deleteTarget = v },
                        )
                    }
                }
                loadError -> ErrorState(message = "加载失败", onRetry = { refreshKey++ })
                else -> EmptyState(if (!loggedIn) "登录后可以浏览家里的放映厅" else "库存还没有影片，上传第一部吧")
            }
        } else {
            when {
                wishLoading && wishes.isEmpty() -> LoadingState()
                wishes.isNotEmpty() -> {
                    Column(
                        modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        wishes.forEach { w ->
                            WishCard(
                                wish = w,
                                loggedIn = loggedIn,
                                busy = wishBusyId == w.id,
                                onDone = { markWishDone(w) },
                                onDelete = { wishDeleteTarget = w },
                            )
                        }
                    }
                }
                wishError -> ErrorState(message = "加载失败", onRetry = { wishRefreshKey++ })
                else -> EmptyState(if (!loggedIn) "登录后可以浏览家里的放映厅" else "还没有想看请求，点右上角「想看」提交")
            }
        }
        Spacer(Modifier.height(4.dp))
    }

    // ---------- 提交想看弹窗 ----------

    if (wishDialogVisible) {
        EpDialog(
            title = "提交想看",
            onDismiss = { if (!wishSaving) wishDialogVisible = false },
            width = 460.dp,
            footer = {
                EpButton(
                    text = "取消",
                    onClick = { wishDialogVisible = false },
                    kind = EpButtonKind.Default,
                    enabled = !wishSaving,
                    dialog = true,
                )
                EpButton(
                    text = "提交",
                    onClick = { submitWish() },
                    kind = EpButtonKind.Primary,
                    enabled = !wishSaving,
                    loading = wishSaving,
                    dialog = true,
                )
            },
        ) {
            EpField("片名") {
                EpInput(
                    value = wTitle,
                    onValueChange = { wTitle = it },
                    placeholder = "想看的电影/剧集名称",
                    clearable = true,
                )
            }
            EpField("题材") {
                TagPicker(
                    selected = wGenres,
                    options = genreOptions,
                    placeholder = "选择或输入题材",
                    input = wGenreInput,
                    onInputChange = { wGenreInput = it },
                    onToggle = { g ->
                        wGenres = if (g in wGenres) wGenres - g else wGenres + g
                    },
                    onRemove = { g -> wGenres = wGenres - g },
                    onAdd = { addWishGenre() },
                )
            }
            EpField("备注") {
                EpInput(
                    value = wReason,
                    onValueChange = { wReason = it },
                    placeholder = "为什么想看？在哪里看到过？",
                    singleLine = false,
                    minHeight = 78.dp,
                    maxLines = 4,
                    clearable = true,
                )
            }
        }
    }

    // ---------- 上传/编辑影片弹窗 ----------

    if (editorVisible) {
        val isSeries = fMediaType == "series"
        EpDialog(
            title = if (editTarget != null) "编辑影片" else "上传视频",
            onDismiss = { if (!saving) editorVisible = false },
            width = 640.dp,
            footer = {
                EpButton(
                    text = "取消",
                    onClick = { editorVisible = false },
                    kind = EpButtonKind.Default,
                    enabled = !saving,
                    dialog = true,
                )
                EpButton(
                    text = "保存",
                    onClick = { saveVideo() },
                    kind = EpButtonKind.Primary,
                    enabled = !saving,
                    loading = saving,
                    dialog = true,
                )
            },
        ) {
            EditorFormRow(
            twoColumns = LocalDeviceLayout.current.isTablet,
            first = {
                EpField("片名") {
                    EpInput(
                        value = fTitle,
                        onValueChange = { fTitle = it },
                        placeholder = "必填",
                        clearable = true,
                    )
                }
            },
            second = {
                EpField("原名") {
                    EpInput(
                        value = fOriginalTitle,
                        onValueChange = { fOriginalTitle = it },
                        placeholder = "外语片原名",
                        clearable = true,
                    )
                }
            },
            )

            EditorFormRow(
            twoColumns = LocalDeviceLayout.current.isTablet,
            first = {
                EpField("类型") {
                    CinemaDropdown(
                        value = fMediaType,
                        placeholder = "类型",
                        options = listOf("movie" to "电影", "series" to "剧集", "other" to "视频"),
                        onSelect = { fMediaType = it },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            second = {
                EpField("题材分类（豆瓣）") {
                    TagPicker(
                        selected = fGenres,
                        options = genreOptions,
                        placeholder = "选择或输入",
                        input = fGenreInput,
                        onInputChange = { fGenreInput = it },
                        onToggle = { g ->
                            fGenres = if (g in fGenres) fGenres - g else fGenres + g
                        },
                        onRemove = { g -> fGenres = fGenres - g },
                        onAdd = { addEditorGenre() },
                    )
                }
            },
            )

            EditorFormRow(
            twoColumns = LocalDeviceLayout.current.isTablet,
            first = {
                EpField("地区") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            EpInput(
                                value = fRegion,
                                onValueChange = { fRegion = it },
                                placeholder = "选择或输入",
                                clearable = true,
                            )
                        }
                        Box {
                            EpButton(
                                text = "选择",
                                onClick = { regionMenuOpen = true },
                                small = true,
                            )
                            DropdownMenu(
                                expanded = regionMenuOpen,
                                onDismissRequest = { regionMenuOpen = false },
                            ) {
                                CINEMA_REGIONS.forEach { r ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = r,
                                                color = if (r == fRegion) palette.brand else palette.text,
                                                fontSize = 13.sp,
                                            )
                                        },
                                        onClick = {
                                            fRegion = r
                                            regionMenuOpen = false
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            },
            second = {
                EpField("年份") {
                    EpInput(
                        value = fYear,
                        onValueChange = { next -> fYear = next.filter { it.isDigit() }.take(4) },
                        placeholder = "1900 - 2100",
                        keyboardType = KeyboardType.Number,
                        clearable = true,
                    )
                }
            },
            )

            EditorFormRow(
            twoColumns = LocalDeviceLayout.current.isTablet,
            first = {
                EpField("语言") {
                    EpInput(
                        value = fLanguage,
                        onValueChange = { fLanguage = it },
                        placeholder = "如：国语、粤语、英语",
                        clearable = true,
                    )
                }
            },
            second = {
                EpField(if (isSeries) "总集数" else "片长（分钟）") {
                    EpInput(
                        value = fDuration,
                        onValueChange = { next ->
                            fDuration = next.filter { it.isDigit() }.take(5)
                        },
                        keyboardType = KeyboardType.Number,
                        clearable = true,
                    )
                }
            },
            )

            EditorFormRow(
            twoColumns = LocalDeviceLayout.current.isTablet,
            first = {
                EpField("导演") {
                    EpInput(
                        value = fDirector,
                        onValueChange = { fDirector = it },
                        clearable = true,
                    )
                }
            },
            second = {
                EpField("豆瓣评分") {
                    EpInput(
                        value = fRating,
                        onValueChange = { next ->
                            var seenDot = false
                            fRating = next.filter { ch ->
                                if (ch.isDigit()) true else if (ch == '.' && !seenDot) {
                                    seenDot = true
                                    true
                                } else {
                                    false
                                }
                            }.take(4)
                        },
                        placeholder = "0 - 10",
                        keyboardType = KeyboardType.Decimal,
                        clearable = true,
                    )
                }
            },
            )

            EpField("主演") {
                EpInput(
                    value = fActors,
                    onValueChange = { fActors = it },
                    placeholder = "多个主演用逗号分隔",
                    clearable = true,
                )
            }
            EpField("剧情简介") {
                EpInput(
                    value = fIntro,
                    onValueChange = { fIntro = it },
                    singleLine = false,
                    minHeight = 78.dp,
                    maxLines = 4,
                    clearable = true,
                )
            }
            EpField("可见范围") {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    CINEMA_VISIBILITY_OPTIONS.forEach { (value, label) ->
                        EpRadio(
                            label = label,
                            selected = fVisibility == value,
                            onClick = { fVisibility = value },
                        )
                    }
                }
            }
            if (fVisibility == "CIRCLE") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .border(1.dp, palette.border, RoundedCornerShape(12.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    if (edLoading) {
                        Text(text = "加载中…", color = palette.text2, fontSize = 12.sp)
                    } else if (edCanShare) {
                        AudiencePickerView(
                            selected = edSelected,
                            families = edFamilies,
                            onToggle = { id ->
                                edSelected = if (id in edSelected) edSelected - id else edSelected + id
                            },
                            onClear = { edSelected = emptyList() },
                        )
                    } else {
                        Text(
                            text = "当前设置下，你不能再把这条内容分享到圈外。",
                            color = palette.text2,
                            fontSize = 12.sp,
                        )
                    }
                }
            }
            EpField("海报") {
                val posterPreview = AppConfig.fileUrl(fPoster)
                if (posterPreview != null) {
                    AsyncImage(
                        model = posterPreview,
                        contentDescription = "海报",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(width = 120.dp, height = 170.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .border(1.dp, palette.border, RoundedCornerShape(8.dp))
                            .epClickable(enabled = !posterUploading) { posterPicker.launch("image/*") },
                    )
                } else {
                    EpButton(
                        text = "上传海报图片",
                        onClick = { posterPicker.launch("image/*") },
                        enabled = !posterUploading,
                        loading = posterUploading,
                    )
                }
            }
            if (safeDeviceId(fSourceDeviceId)) {
                EpField("视频文件") {
                    Text(text = "设备映射视频，文件保存在设备上", color = palette.text2, fontSize = 12.sp)
                }
            } else {
                EpField("视频文件") {
                    Column {
                        EpButton(
                            text = if (fVideoUrl.isNotBlank()) "重新上传" else "上传视频文件",
                            onClick = { videoPicker.launch("video/*") },
                            kind = EpButtonKind.Primary,
                            plain = true,
                            enabled = !videoUploading,
                            loading = videoUploading,
                        )
                        if (fVideoUrl.isNotBlank()) {
                            Text(
                                text = "已上传:$fVideoUrl",
                                color = palette.text2,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    // ---------- 分享范围弹窗 ----------

    shareTarget?.let { target ->
        EpDialog(
            title = "分享给哪些家庭",
            onDismiss = { if (!shareLoading) shareTarget = null },
            width = 420.dp,
            footer = {
                EpButton(
                    text = "取消",
                    onClick = { shareTarget = null },
                    kind = EpButtonKind.Default,
                    dialog = true,
                )
                EpButton(
                    text = "保存",
                    onClick = { saveShare() },
                    kind = EpButtonKind.Primary,
                    enabled = shareCanShare && !shareLoading,
                    dialog = true,
                )
            },
        ) {
            if (shareLoading) {
                Text(text = "加载中…", color = palette.text2, fontSize = 12.sp)
            } else if (shareCanShare) {
                AudiencePickerView(
                    selected = shareSelected,
                    families = shareFamilies,
                    onToggle = { id ->
                        shareSelected = if (id in shareSelected) shareSelected - id else shareSelected + id
                    },
                    onClear = { shareSelected = emptyList() },
                )
            } else {
                Text(text = "当前设置下，你不能再把这条内容分享到圈外。", color = palette.text2, fontSize = 12.sp)
            }
        }
    }

    // ---------- 删除确认 ----------

    deleteTarget?.let { target ->
        EpConfirmDialog(
            title = "提示",
            message = "确认删除「${target.title}」？",
            onDismiss = { if (!deleting) deleteTarget = null },
            onConfirm = { deleteVideo() },
            busy = deleting,
        )
    }

    if (batchConfirm) {
        val targets = filtered.filter { it.id in selectedIds }
        val mixed = targets.any { safeDeviceId(it.sourceDeviceId) }
        val message = if (mixed) {
            "所选包含设备映射视频，删除仅移除记录，设备上的文件不受影响。确认删除 ${selectedIds.size} 个？"
        } else {
            "确认删除所选 ${selectedIds.size} 个视频？将连同视频文件一起删除"
        }
        EpConfirmDialog(
            title = "提示",
            message = message,
            onDismiss = { if (!batchDeleting) batchConfirm = false },
            onConfirm = { batchDelete() },
            busy = batchDeleting,
        )
    }

    wishDeleteTarget?.let { target ->
        EpConfirmDialog(
            title = "提示",
            message = "确认删除想看「${target.title}」？",
            onDismiss = { if (!wishDeleting) wishDeleteTarget = null },
            onConfirm = { deleteWish() },
            busy = wishDeleting,
        )
    }

    // ---------- 从设备同步 / 媒体库详情 / 播放器 ----------

    CinemaSyncDialog(syncController)

    mediaDetailId?.let { id ->
        CinemaMediaDetailDialog(
            itemId = id,
            onBack = { mediaDetailId = null },
            onOpenWeb = onOpenWeb,
            onChanged = {
                if (tab == "media") mediaState.load(env.api, scope, loggedIn)
                refreshKey++
            },
        )
    }

    mediaPlayingItem?.let { item ->
        CinemaMediaPlayerDialog(
            item = item,
            workId = null,
            onDismiss = { mediaPlayingItem = null },
            onPlayed = {
                if (tab == "media") mediaState.load(env.api, scope, loggedIn)
                refreshKey++
            },
        )
    }

    playingVideo?.let { v ->
        CinemaVideoPlayerDialog(
            video = v,
            onDismiss = { playingVideo = null },
        )
    }
}

// ---------- 工具栏辅助 ----------

@Composable
private fun ViewToggleButton(
    active: Boolean,
    description: String,
    onClick: () -> Unit,
    content: @Composable (Color) -> Unit,
) {
    val palette = LocalPalette.current
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (active) palette.leafWash else Color.Transparent)
            .semantics { contentDescription = description }
            .epClickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        content(if (active) palette.leafInk else palette.text2)
    }
}

@Composable
private fun CinemaDropdown(
    value: String,
    placeholder: String,
    options: List<Pair<String, String>>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    clearable: Boolean = false,
) {
    val palette = LocalPalette.current
    var open by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(8.dp)
    val label = options.firstOrNull { it.first == value }?.second ?: if (value.isNotBlank()) value else placeholder
    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(32.dp)
                .clip(shape)
                .background(if (palette.isDark) palette.card2.copy(alpha = 0.6f) else palette.card)
                .border(1.dp, palette.border, shape)
                .epClickable { open = true }
                .padding(horizontal = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                color = if (value.isBlank()) palette.text3 else palette.text,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (clearable && value.isNotBlank()) {
                Text(
                    text = "✕",
                    color = palette.text3,
                    fontSize = 11.sp,
                    modifier = Modifier
                        .padding(start = 6.dp)
                        .epClickable { onSelect("") },
                )
            }
            WebGlyphIcon(glyph = WebGlyph.ChevronDown, tint = palette.text3, size = 12.dp)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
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

// ---------- 影片网格卡片 / 列表行 ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VideoGridCard(
    video: VideoItem,
    selected: Boolean,
    selectMode: Boolean,
    loggedIn: Boolean,
    onCardClick: () -> Unit,
    onLongPress: (() -> Unit)? = null,
    onShare: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val palette = LocalPalette.current
    val radius = if (palette.isWarm) 16.dp else 10.dp
    val shape = RoundedCornerShape(radius)
    val genres = splitGenres(video.genres)
    val poster = AppConfig.fileUrl(video.poster)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (selected) {
                    Modifier.border(2.dp, palette.leaf, shape)
                } else {
                    Modifier
                },
            ),
    ) {
        EpCard(
            modifier = Modifier.fillMaxWidth(),
            padding = PaddingValues(0.dp),
            radius = radius,
        ) {
            // 海报(170px 高;点击海报进入播放/多选,与 Web 一致)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(170.dp)
                    .background(Color(0xFF1C2B3A))
                    .then(
                        if (onLongPress != null) {
                            Modifier.combinedClickable(onClick = onCardClick, onLongClick = onLongPress)
                        } else {
                            Modifier.epClickable { onCardClick() }
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (poster != null) {
                    AsyncImage(
                        model = poster,
                        contentDescription = "海报",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth().height(170.dp),
                    )
                } else {
                    Text(
                        text = "🎬",
                        color = Color.White.copy(alpha = 0.25f),
                        fontSize = 48.sp,
                    )
                }
                if (!selectMode) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(170.dp)
                            .background(Color.Black.copy(alpha = 0.35f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(text = "▶ 播放", color = Color.White, fontSize = 15.sp)
                    }
                }
                sharedFromLabel(video.sharedFrom)?.takeIf { !selectMode }?.let { label ->
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(10.dp)
                            .widthIn(max = 160.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.brand.copy(alpha = 0.85f))
                            .padding(horizontal = 10.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = label,
                            color = Color.White,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (!video.sourceDeviceName.isNullOrBlank() && !selectMode) {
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
                        val dotColor = when (video.syncStatus) {
                            "VALID" -> Color(0xFF67B26B)
                            "MISSING" -> Color(0xFFB96058)
                            else -> Color(0xFF9A9A9A)
                        }
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(dotColor),
                        )
                        Text(
                            text = video.sourceDeviceName.orEmpty(),
                            color = Color.White,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (selectMode) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp)
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(if (selected) palette.leaf else palette.card.copy(alpha = 0.85f))
                            .border(
                                2.dp,
                                if (selected) palette.leaf else palette.text2.copy(alpha = 0.66f),
                                CircleShape,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (selected) {
                            Text(text = "✓", color = Color.White, fontSize = 11.sp, lineHeight = 11.sp)
                        }
                    }
                }
            }

            // 信息区:padding 14 16 12, gap 6
            Column(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = video.title,
                    color = palette.text,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!video.originalTitle.isNullOrBlank()) {
                    Text(
                        text = video.originalTitle,
                        color = palette.text2,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (genres.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        genres.forEach { g ->
                            CinemaGenreTag("#$g")
                        }
                    }
                }
                if (video.year != null || !video.region.isNullOrBlank() || video.rating != null ||
                    video.mediaType == "series" || (video.duration ?: 0) > 0
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        val parts = buildList {
                            video.year?.let { add(it.toString()) }
                            video.region?.takeIf { it.isNotBlank() }?.let { add("· $it") }
                            video.rating?.let { add("· ⭐ ${formatCinemaRating(it)}") }
                            if (video.mediaType == "series") {
                                add("· ${video.episodes ?: "?"}集")
                            } else if ((video.duration ?: 0) > 0) {
                                add("· ${video.duration}分钟")
                            }
                        }
                        parts.forEach { part ->
                            Text(text = part, color = palette.text2, fontSize = 12.sp)
                        }
                    }
                }
                if (!video.director.isNullOrBlank()) {
                    Text(
                        text = "导演:${video.director}",
                        color = palette.text2,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!video.actors.isNullOrBlank()) {
                    Text(
                        text = "主演:${video.actors}",
                        color = palette.text2,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .height(1.dp)
                        .background(palette.border.copy(alpha = 0.5f)),
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = video.uploaderName.orEmpty(),
                        color = palette.text2,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (loggedIn && !video.readOnly && !selectMode) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (video.visibility == "CIRCLE") {
                                EpButton(
                                    text = "分享",
                                    onClick = onShare,
                                    kind = EpButtonKind.Text,
                                    small = true,
                                )
                            }
                            EpButton(
                                text = "编辑",
                                onClick = onEdit,
                                kind = EpButtonKind.Text,
                                small = true,
                            )
                            EpButton(
                                text = "删除",
                                onClick = onDelete,
                                kind = EpButtonKind.DangerText,
                                small = true,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VideoListRow(
    video: VideoItem,
    selected: Boolean,
    selectMode: Boolean,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)? = null,
) {
    val palette = LocalPalette.current
    val radius = 12.dp
    val shape = RoundedCornerShape(radius)
    val poster = AppConfig.fileUrl(video.poster)
    val metaParts = buildList {
        video.year?.let { add(it.toString()) }
        val gs = splitGenres(video.genres).take(3)
        if (gs.isNotEmpty()) add(gs.joinToString(" / "))
        if (!video.uploaderName.isNullOrBlank()) add(video.uploaderName)
        if (!video.sourceDeviceName.isNullOrBlank()) add(video.sourceDeviceName)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (selected) Modifier.border(1.5.dp, palette.leaf, shape) else Modifier,
            ),
    ) {
        EpCard(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (onLongPress != null) {
                        Modifier.combinedClickable(onClick = onClick, onLongClick = onLongPress)
                    } else {
                        Modifier.epClickable { onClick() }
                    },
                ),
            padding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            radius = radius,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (selectMode) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(if (selected) palette.leaf else palette.card.copy(alpha = 0.85f))
                            .border(
                                2.dp,
                                if (selected) palette.leaf else palette.text2.copy(alpha = 0.66f),
                                CircleShape,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (selected) {
                            Text(text = "✓", color = Color.White, fontSize = 11.sp, lineHeight = 11.sp)
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF1C2B3A)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (poster != null) {
                        AsyncImage(
                            model = poster,
                            contentDescription = "海报",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(56.dp),
                        )
                    } else {
                        Text(text = "🎬", color = Color.White.copy(alpha = 0.45f), fontSize = 22.sp)
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = video.title,
                        color = palette.text,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (metaParts.isNotEmpty()) {
                        Text(
                            text = metaParts.joinToString(" · "),
                            color = palette.text2,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CinemaGenreTag(text: String) {
    val palette = LocalPalette.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(palette.accent.copy(alpha = 0.08f))
            .padding(horizontal = 8.dp, vertical = 1.dp),
    ) {
        Text(text = text, color = palette.accent, fontSize = 12.sp)
    }
}

// ---------- 想看卡片 ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WishCard(
    wish: VideoWishItem,
    loggedIn: Boolean,
    busy: Boolean,
    onDone: () -> Unit,
    onDelete: () -> Unit,
) {
    val palette = LocalPalette.current
    val genres = splitGenres(wish.genres)
    EpCard(
        padding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        radius = 12.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = wish.title,
                        color = palette.text,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (wish.status == "IMPORTED") {
                        EpTag(text = "已入库", kind = EpTagKind.Success)
                    } else {
                        EpTag(text = "待入库", kind = EpTagKind.Info)
                    }
                }
                if (genres.isNotEmpty()) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        genres.forEach { g -> CinemaGenreTag("#$g") }
                    }
                }
                if (!wish.reason.isNullOrBlank()) {
                    Text(
                        text = wish.reason,
                        color = palette.text,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
                Text(
                    text = "${wish.requesterName.orEmpty()} · ${formatCinemaDate(wish.createdAt)}",
                    color = palette.text2,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (loggedIn && wish.status == "PENDING") {
                    EpButton(
                        text = "标记已入库",
                        onClick = onDone,
                        kind = EpButtonKind.Primary,
                        small = true,
                        plain = true,
                        enabled = !busy,
                    )
                }
                if (loggedIn) {
                    EpButton(
                        text = "删除",
                        onClick = onDelete,
                        kind = EpButtonKind.DangerText,
                        small = true,
                    )
                }
            }
        }
    }
}

// ---------- 编辑表单辅助 ----------

@Composable
private fun EditorFormRow(
    twoColumns: Boolean,
    first: @Composable () -> Unit,
    second: @Composable () -> Unit,
) {
    if (twoColumns) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(modifier = Modifier.weight(1f)) { first() }
            Box(modifier = Modifier.weight(1f)) { second() }
        }
    } else {
        Column(modifier = Modifier.fillMaxWidth()) {
            first()
            second()
        }
    }
}

/** 选择或输入题材:已选标签可移除;下方常用题材可点选,也可在输入框里自填。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TagPicker(
    selected: List<String>,
    options: List<String>,
    placeholder: String,
    input: String,
    onInputChange: (String) -> Unit,
    onToggle: (String) -> Unit,
    onRemove: (String) -> Unit,
    onAdd: () -> Unit,
) {
    val palette = LocalPalette.current
    Column(modifier = Modifier.fillMaxWidth()) {
        if (selected.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(bottom = 8.dp),
            ) {
                selected.forEach { g ->
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.brand.copy(alpha = 0.10f))
                            .border(1.dp, palette.brand.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                            .epClickable { onRemove(g) }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(text = g, color = palette.brand, fontSize = 12.sp)
                        Text(text = "✕", color = palette.brand, fontSize = 10.sp)
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(modifier = Modifier.weight(1f)) {
                EpInput(
                    value = input,
                    onValueChange = onInputChange,
                    placeholder = placeholder,
                    clearable = true,
                    onSubmit = { onAdd() },
                )
            }
            EpButton(
                text = "添加",
                onClick = onAdd,
                small = true,
                enabled = input.isNotBlank(),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
                .heightIn(max = 112.dp)
                .clip(RoundedCornerShape(10.dp))
                .border(1.dp, palette.border, RoundedCornerShape(10.dp))
                .verticalScroll(rememberScrollState())
                .padding(8.dp),
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                options.forEach { g ->
                    val active = g in selected
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (active) palette.brand.copy(alpha = 0.10f) else palette.card2)
                            .border(
                                1.dp,
                                if (active) palette.brand.copy(alpha = 0.55f) else palette.border,
                                RoundedCornerShape(10.dp),
                            )
                            .epClickable { onToggle(g) }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = g,
                            color = if (active) palette.brand else palette.text2,
                            fontSize = 12.sp,
                        )
                    }
                }
            }
        }
    }
}

// ---------- 分享家庭选择器(移植 common/AudiencePicker.vue) ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AudiencePickerView(
    selected: List<Long>,
    families: List<ShareFamily>,
    onToggle: (Long) -> Unit,
    onClear: (() -> Unit)? = null,
) {
    val palette = LocalPalette.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "分享给哪些家庭",
            color = palette.text2,
            fontSize = 13.sp,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        val onlyFamily = selected.isEmpty()
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(palette.card2, RoundedCornerShape(10.dp))
                .border(
                    1.dp,
                    if (onlyFamily) palette.brand.copy(alpha = 0.35f) else palette.border,
                    RoundedCornerShape(10.dp),
                )
                .epClickable(enabled = onClear != null) { onClear?.invoke() }
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(text = "🔒", fontSize = 12.sp)
            Text(
                text = "只给自家人",
                color = if (onlyFamily) palette.text else palette.text2,
                fontSize = 13.sp,
            )
            Text(
                text = "不勾选家庭时，只有本家庭成员能看到。",
                color = palette.text2,
                fontSize = 12.sp,
            )
        }
        if (families.isNotEmpty()) {
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                families.forEach { f ->
                    val checked = f.familyId in selected
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (checked) palette.brand.copy(alpha = 0.10f) else palette.card,
                                RoundedCornerShape(10.dp),
                            )
                            .border(
                                1.dp,
                                if (checked) palette.brand else palette.border,
                                RoundedCornerShape(10.dp),
                            )
                            .epClickable { onToggle(f.familyId) }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(14.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(if (checked) palette.brand else palette.card)
                                .border(
                                    1.dp,
                                    if (checked) palette.brand else palette.text2.copy(alpha = 0.4f),
                                    RoundedCornerShape(3.dp),
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (checked) {
                                Text(text = "✓", color = palette.brandText, fontSize = 10.sp, lineHeight = 10.sp)
                            }
                        }
                        Text(
                            text = f.displayName,
                            color = palette.text,
                            fontSize = 13.sp,
                        )
                        val label = f.circleLabel
                        if (label.isNotEmpty()) {
                            Text(
                                text = label,
                                color = palette.text2,
                                fontSize = 12.sp,
                            )
                        }
                    }
                }
            }
        }
        Text(
            text = if (families.isNotEmpty()) {
                "勾选的家庭也能看到这条内容；加入亲友圈本身不会共享任何内容。"
            } else {
                "还没有可分享的亲友圈家庭，可到「设置 → 家庭设置」里创建或加入亲友圈。"
            },
            color = palette.text2,
            fontSize = 12.sp,
            lineHeight = 18.sp,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}
