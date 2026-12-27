package top.ihomy.app.nativeclient.features.music

import kotlinx.serialization.Serializable

// ---------- 与 Web i18n 对齐的固定文案 ----------
// 文案来源: frontend/src/i18n/zh-CN.js(music / common / storage)
// 原生端当前没有 i18n 框架,这里集中维护与 Web zh-CN 完全一致的字符串,避免页面内散落硬编码。
internal object MusicText {
    const val pageTitle = "背景音乐"
    const val guestEmpty = "登录后即可使用家庭音乐库"
    const val uploadBtn = "选择音乐"
    const val uploaded = "音乐上传成功，请点击保存生效"
    const val floatToggle = "悬浮播放器"
    const val floatRemoved = "悬浮播放器已隐藏，可在音乐页重新开启"
    const val allTracks = "全部曲目"
    const val byAlbum = "按专辑"
    const val byTrack = "按曲目"
    const val playlists = "歌单"
    const val searchPlaceholder = "搜索歌名/艺术家/专辑"
    const val filterSource = "来源"
    const val allSources = "全部来源"
    const val localUpload = "本地上传"
    const val externalLink = "外链"
    const val select = "多选"
    const val cancelSelect = "取消选择"
    const val deleteSelected = "删除所选"
    const val syncFromDevice = "从设备同步"
    const val refreshMap = "刷新映射"
    const val refreshStarted = "刷新任务已开始，完成后自动刷新列表"
    const val uploadSingle = "上传单曲"
    const val uploadAlbumAction = "上传专辑文件夹"
    const val addLink = "添加外链"
    const val newPlaylist = "新建歌单"
    const val emptyTracks = "曲库为空，上传第一首吧"
    const val noMatch = "没有匹配的曲目"
    const val emptyAlbums = "暂无专辑"
    const val emptyPlaylists = "暂无歌单"
    const val unknownTrack = "未知曲目"
    const val addToPlaylist = "加入歌单"
    const val wholeAlbumToPlaylist = "整张加入歌单"
    const val view = "查看"
    const val setBgm = "设为BGM"
    const val unsetBgm = "取消BGM"
    const val audioUrl = "音频链接"
    const val songName = "歌曲名"
    const val artistLabel = "艺术家"
    const val albumLabel = "专辑名"
    const val fillUrl = "请填写音频链接"
    const val added = "已添加"
    const val albumNamePlaceholder = "专辑名称"
    const val playlistNamePlaceholder = "歌单名称"
    const val createAction = "创建"
    const val playlistDetail = "歌单详情"
    const val emptyPlaylist = "歌单为空，点击下方添加曲目"
    const val addTracks = "添加曲目到歌单"
    const val playAction = "播放"
    const val playFailed = "获取播放地址失败"
    const val batchDelete = "批量删除"
    const val createPlaylistFirst = "请先创建歌单"
    const val uploadFailed = "上传失败"
    const val folderNoAudio = "文件夹中没有音频文件"
    const val playlistCreated = "歌单已创建"
    const val unsetBgmDone = "已取消BGM"
    const val playerPlaying = "正在播放"
    const val playerPaused = "已暂停"
    const val prevTrack = "上一首"
    const val nextTrack = "下一首"
    const val playToggle = "播放"
    const val pauseToggle = "暂停"

    // common
    const val cancel = "取消"
    const val delete = "删除"
    const val confirm = "确定"
    const val back = "返回"
    const val upload = "上传"
    const val add = "新增"
    const val failed = "操作失败"
    const val viewGrid = "网格视图"
    const val viewList = "列表视图"
    const val selectAll = "全选"
    const val tip = "提示"
    const val deleted = "已删除"
    const val remove = "移除"
    const val removed = "已移除"
    const val close = "关闭"
    const val selected = "已选择"
    const val loadFailed = "加载失败"
    const val retry = "重试"
    const val more = "更多"

    // storage
    const val mapHintMusic = "选择要同步的存储设备，勾选的目录下的音频将映射进曲库"
    const val mapNowPrefix = "同步"
    const val noDeviceHint = "还没有自定义设备，请先添加"
    const val browseFailed = "读取目录失败"
    const val syncInBackground = "后台运行"
    const val syncing = "同步中…"
    const val syncStarted = "同步已启动，后台执行中"
    const val syncDone = "同步完成"
    const val syncFailed = "同步失败"

    // 播放器扩展(Web 目前没有独立的循环/随机/队列文案;原生端保留清晰中文,不冒充 Web i18n)
    const val repeatOff = "顺序播放"
    const val repeatAll = "列表循环"
    const val repeatOne = "单曲循环"
    const val shuffleOn = "随机播放"
    const val shuffleOff = "顺序播放"
    const val queueTitle = "播放队列"
    const val playQueue = "播放队列"
    const val noQueue = "播放队列为空"
    const val openMusic = "打开音乐"
    const val notificationChannelName = "音乐播放"
    const val notificationChannelDescription = "音乐后台播放控制"

    fun selectedTracks(n: Int): String = "已选 $n 首"
    fun selectedAlbums(n: Int): String = "已选 $n 个专辑"
    fun tracksCount(n: Int): String = "$n 首"
    fun batchDeleteConfirmTracks(n: Int): String = "确定删除选中的 $n 首曲目？"
    fun batchDeleteConfirmAlbums(n: Int): String = "确定删除选中的 $n 个专辑（含所有曲目）？"
    fun batchMixedConfirm(n: Int): String = "所选包含设备映射曲目，删除仅移除记录，设备上的文件不受影响。确认删除 $n 首？"
    fun deletedCount(n: Int): String = "已删除 $n 首"
    fun deletedAlbums(n: Int): String = "已删除 $n 个专辑"
    fun deleteTrackConfirm(title: String): String = "确定删除《$title》？"
    fun selectedFiles(n: Int): String = "已选择 $n 个音乐文件，请输入专辑名称："
    fun albumUploaded(name: String, n: Int): String = "已上传专辑《$name》共 $n 首"
    fun addedCount(n: Int): String = "已添加 $n 首曲目"
    fun albumAddedToPlaylist(album: String, n: Int): String = "已将《$album》$n 首加入歌单"
    fun setBgmDone(name: String): String = "已将《$name》设为BGM"
    fun deletePlaylistConfirm(name: String): String = "确定删除歌单《$name》？"
    fun mapTreeHint(device: String): String = "勾选要同步到「$device」的目录（含子目录）"
    fun mapNow(n: Int): String = "$mapNowPrefix $n 个目录"
}

// ---------- 接口模型(字段对应 MusicController / MusicService / 存储接口) ----------

@Serializable
internal data class MusicTrack(
    val id: Long = 0,
    val url: String? = null,
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val duration: Int? = null,
    val bitrate: Int? = null,
    val coverUrl: String? = null,
    val sourceDeviceId: Long? = null,
    val sourceDir: String? = null,
    val syncStatus: String? = null,
    val sourceDeviceName: String? = null,
    val createdAt: String? = null,
)

@Serializable
internal data class MusicAlbum(
    val album: String = "",
    val count: Int = 0,
    val coverUrl: String? = null,
    val tracks: List<MusicTrack> = emptyList(),
)

@Serializable
internal data class MusicPlaylist(
    val id: Long = 0,
    val name: String = "",
    val coverUrl: String? = null,
    val trackCount: Int? = null,
    /** 后端为 Integer 0/1,不是布尔值 */
    val isBackground: Int = 0,
    val createdAt: String? = null,
) {
    val isBgm: Boolean get() = isBackground == 1
}

@Serializable
internal data class MusicPlayUrl(val url: String = "")

/** GET /music/background 的 data 结构;没有 BGM 时后端返回 {} */
@Serializable
internal data class MusicBackground(
    val playlist: MusicPlaylist? = null,
    val tracks: List<MusicTrack>? = null,
)

@Serializable
internal data class MusicNamePayload(val name: String)

@Serializable
internal data class MusicAddPayload(
    val url: String,
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
)

@Serializable
internal data class MusicTracksPayload(val musicIds: List<Long>)

/** DELETE /music/batch 的请求体 {ids} */
@Serializable
internal data class MusicBatchPayload(val ids: List<Long>)

@Serializable
internal data class MusicMapPayload(
    val deviceId: Long,
    val paths: List<String>,
)

@Serializable
internal data class MusicTaskResult(val taskId: Long = 0)

@Serializable
internal data class MusicSyncProgress(
    val status: String = "RUNNING",
    val totalDirs: Int = 0,
    val doneDirs: Int = 0,
    val message: String? = null,
    val musics: Int? = null,
    val lastAlbum: String? = null,
)

@Serializable
internal data class MusicStorageDevice(
    val id: Long = 0,
    val name: String = "",
    val deviceType: String = "",
)

@Serializable
internal data class MusicBrowseItem(
    val name: String = "",
    val isDir: Boolean = false,
)

/** 同步弹窗懒加载树节点(对应 Web SyncDialog el-tree 的懒加载数据) */
internal data class MusicSyncTreeNode(
    val name: String,
    val path: String,
    val children: List<MusicSyncTreeNode>? = null,
    val loading: Boolean = false,
    val error: String? = null,
)

// ---------- 纯函数辅助 ----------

internal fun MusicTrack.displayTitle(): String =
    title?.takeIf { it.isNotBlank() } ?: MusicText.unknownTrack

/** 设备映射曲目:sourceDeviceId 为 0/null 都视为未映射(对齐 Web 的真值判断) */
internal fun mappedDeviceId(track: MusicTrack): Long? = track.sourceDeviceId?.takeIf { it != 0L }

/** 需要现签播放地址:设备映射曲目或 storage:// 逻辑地址(对齐 Web Music.vue / MusicPlayer.vue) */
internal fun requiresPlayUrl(track: MusicTrack): Boolean =
    mappedDeviceId(track) != null || track.url?.startsWith("storage://", ignoreCase = true) == true

internal fun isExternalTrack(track: MusicTrack): Boolean =
    Regex("^https?://", RegexOption.IGNORE_CASE).containsMatchIn(track.url.orEmpty())

/** 秒 → m:ss;0 或空返回空串(对齐 Web formatDuration) */
internal fun formatMusicDuration(seconds: Int?): String {
    if (seconds == null || seconds <= 0) return ""
    val m = seconds / 60
    val sec = seconds % 60
    return "$m:${sec.toString().padStart(2, '0')}"
}

/** 毫秒 → m:ss(播放器进度),0 输出 0:00(对齐 Web formatTime) */
internal fun formatMusicTime(ms: Long): String {
    val total = (ms.coerceAtLeast(0L) / 1000L).toInt()
    val m = total / 60
    val sec = total % 60
    return "$m:${sec.toString().padStart(2, '0')}"
}

/** Web 搜索 + 来源筛选口径:关键字匹配 标题/艺术家/专辑,不区分大小写 */
internal fun filterMusicTracks(
    tracks: List<MusicTrack>,
    keyword: String,
    sourceFilter: String,
): List<MusicTrack> {
    return tracks.filter { t ->
        if (keyword.isNotEmpty()) {
            val k = keyword.lowercase()
            val hay = "${t.title.orEmpty()} ${t.artist.orEmpty()} ${t.album.orEmpty()}".lowercase()
            if (!hay.contains(k)) return@filter false
        }
        if (sourceFilter == "LOCAL") return@filter mappedDeviceId(t) == null && !isExternalTrack(t)
        if (sourceFilter == "EXTERNAL") return@filter mappedDeviceId(t) == null && isExternalTrack(t)
        if (sourceFilter.isNotEmpty()) return@filter mappedDeviceId(t)?.toString() == sourceFilter
        true
    }
}

/** 来源下拉选项:曲库中出现的映射设备,按首次出现顺序去重 */
internal fun musicSourceOptions(tracks: List<MusicTrack>): List<Pair<String, String>> {
    val map = LinkedHashMap<String, String>()
    for (t in tracks) {
        val deviceId = mappedDeviceId(t) ?: continue
        val name = t.sourceDeviceName?.takeIf { it.isNotBlank() } ?: continue
        map.putIfAbsent(deviceId.toString(), name)
    }
    return map.map { (value, label) -> value to label }
}

/** 按专辑分组:保留曲目顺序,跳过空专辑,首张非空封面 */
internal fun groupMusicAlbums(tracks: List<MusicTrack>): List<MusicAlbum> {
    val map = LinkedHashMap<String, MusicAlbum>()
    for (t in tracks) {
        val album = t.album?.takeIf { it.isNotBlank() } ?: continue
        val existing = map[album]
        val cover = t.coverUrl?.takeIf { it.isNotBlank() }
        if (existing == null) {
            map[album] = MusicAlbum(
                album = album,
                count = 1,
                coverUrl = cover,
                tracks = listOf(t),
            )
        } else {
            map[album] = existing.copy(
                count = existing.count + 1,
                coverUrl = existing.coverUrl ?: cover,
                tracks = existing.tracks + t,
            )
        }
    }
    return map.values.toList()
}

// ---------- 设备同步路径 ----------

/** 百度/WebDAV 系路径以 / 开头,本地设备根层传空串 */
internal fun musicSyncRoot(deviceType: String?): String =
    if (deviceType == "BAIDU" || deviceType == "NEXTCLOUD" || deviceType == "WEBDAV") "/" else ""

/** 与 Web SyncDialog.joinPath 一致:根层拼成 /name,其余 parent 去尾斜杠再拼 */
internal fun joinSyncDirPath(parent: String, name: String): String {
    if (parent.isEmpty() || parent == "/") return "/$name"
    return parent.trimEnd('/') + "/" + name
}

/** 上级目录;已在根层返回 null */
internal fun parentSyncDirPath(deviceType: String?, path: String): String? {
    val root = musicSyncRoot(deviceType)
    if (path.isEmpty() || path == "/") return null
    val trimmed = path.trimEnd('/')
    val idx = trimmed.lastIndexOf('/')
    if (idx <= 0) return root
    val parent = trimmed.substring(0, idx)
    return parent.ifEmpty { root }
}

/** 剔除已被勾选祖先覆盖的子目录(后端递归整个子树) */
internal fun pruneSyncPaths(paths: List<String>): List<String> {
    val selected = paths.distinct()
    return selected.filter { p ->
        val prefix = if (p == "/") "/" else "$p/"
        selected.none { o -> o != p && o.length > p.length && o.startsWith(prefix) }
    }
}

/** 专辑名放进路径段时按 Web encodeURIComponent 口径编码(保留 A-Z a-z 0-9 - _ . ! ~ * ' ( )) */
internal fun encodePathSegment(value: String): String {
    val unreserved = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_.!~*'()"
    val bytes = value.toByteArray(Charsets.UTF_8)
    val sb = StringBuilder(bytes.size)
    for (b in bytes) {
        val c = b.toInt() and 0xFF
        val ch = c.toChar()
        if (c < 0x80 && ch in unreserved) {
            sb.append(ch)
        } else {
            sb.append('%')
            sb.append("0123456789ABCDEF"[c shr 4])
            sb.append("0123456789ABCDEF"[c and 0x0F])
        }
    }
    return sb.toString()
}

// ---------- 同步树不可变更新 ----------

internal fun findSyncTreeNode(
    nodes: List<MusicSyncTreeNode>,
    path: String,
): MusicSyncTreeNode? {
    for (node in nodes) {
        if (node.path == path) return node
        val found = node.children?.let { findSyncTreeNode(it, path) }
        if (found != null) return found
    }
    return null
}

internal fun collectSyncSubtreePaths(node: MusicSyncTreeNode): List<String> {
    val out = mutableListOf(node.path)
    node.children?.forEach { child -> out.addAll(collectSyncSubtreePaths(child)) }
    return out
}

/** /a/b/c → [/a, /a/b];a/b/c → [a, a/b];根层返回空 */
internal fun syncAncestorPaths(path: String): List<String> {
    val trimmed = path.trimEnd('/')
    val rooted = trimmed.startsWith("/")
    val parts = trimmed.split('/').filter { it.isNotEmpty() }
    if (parts.size <= 1) return emptyList()
    val out = mutableListOf<String>()
    val prefix = StringBuilder(if (rooted) "/" else "")
    for (i in 0 until parts.size - 1) {
        if (i > 0) prefix.append('/')
        prefix.append(parts[i])
        out.add(prefix.toString())
    }
    return out
}

internal fun updateSyncTreeNode(
    nodes: List<MusicSyncTreeNode>,
    path: String,
    transform: (MusicSyncTreeNode) -> MusicSyncTreeNode,
): List<MusicSyncTreeNode> = nodes.map { node ->
    if (node.path == path) {
        transform(node)
    } else if (node.children != null) {
        node.copy(children = updateSyncTreeNode(node.children, path, transform))
    } else {
        node
    }
}
