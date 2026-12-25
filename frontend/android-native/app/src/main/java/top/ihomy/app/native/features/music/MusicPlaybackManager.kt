package top.ihomy.app.nativeclient.features.music

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.MediaPlayer
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.PowerManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.ihomy.app.nativeclient.AppEnvironment
import top.ihomy.app.nativeclient.core.auth.SessionState
import top.ihomy.app.nativeclient.core.config.AppConfig
import kotlin.random.Random

internal enum class MusicPlaybackSource { LIBRARY, BACKGROUND }

internal enum class MusicRepeatMode { OFF, ALL, ONE }

/**
 * 全局音乐播放管理器(单例):
 * - 应用进程内唯一持有 MediaPlayer 与 framework MediaSession,页面离开后继续播放;
 * - 使用前台服务 [MusicPlaybackService] 提供通知栏/锁屏/耳机控制(需在 Manifest 登记服务与权限,缺失时页内仍可播放);
 * - 设备映射曲目每次播放先请求 `/music/{id}/play-url`,站内 URL 带 Bearer;
 * - 统一管理曲库队列与 BGM 歌单(`GET /music/background`)两种来源,并维护循环/随机/队列;
 * - 对齐 Web:先解析失败给 `music.playFailed`;后台播放/锁屏控制为原生新增能力。
 */
internal object MusicPlaybackManager {
    private const val FALLBACK_MESSAGE = MusicText.playFailed

    var current by mutableStateOf<MusicTrack?>(null)
        private set
    var queue by mutableStateOf<List<MusicTrack>>(emptyList())
        private set
    var source by mutableStateOf(MusicPlaybackSource.LIBRARY)
        private set
    var isPlaying by mutableStateOf(false)
        private set
    var isLoading by mutableStateOf(false)
        private set
    var durationMs by mutableStateOf(0L)
        private set
    var positionMs by mutableStateOf(0L)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set
    var repeatMode by mutableStateOf(MusicRepeatMode.OFF)
        private set
    var shuffle by mutableStateOf(false)
        private set
    var backgroundPlaylist by mutableStateOf<MusicPlaylist?>(null)
        private set
    var backgroundTracks by mutableStateOf<List<MusicTrack>>(emptyList())
        private set
    var backgroundIndex by mutableIntStateOf(0)
        private set
    var backgroundRevision by mutableIntStateOf(0)
        private set
    var musicPageActive by mutableIntStateOf(0)
        private set
    var errorHandler: ((String) -> Unit)? = null

    val mediaSessionToken: MediaSession.Token?
        get() = runCatching { mediaSession?.sessionToken }.getOrNull()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var appContext: Context? = null
    private var env: AppEnvironment? = null
    private var player: MediaPlayer? = null
    private var prepared = false
    private var queueIndex = 0
    private var requestSeq = 0
    private var loadJob: Job? = null
    private var backgroundJob: Job? = null
    private var backgroundReqSeq = 0
    private var mediaSession: MediaSession? = null
    private var audioManager: AudioManager? = null
    private var focusRequest: AudioFocusRequest? = null
    private var noisyReceiver: BroadcastReceiver? = null
    private var resumeOnFocusGain = false
    private var metadataKey = ""
    private var currentScopeKey = ""
    private var initialized = false
    private var tickerJob: Job? = null

    private val audioAttributes: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                resumeOnFocusGain = false
                if (isPlaying) pauseInternal(fromFocusLoss = true)
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                resumeOnFocusGain = isPlaying
                if (isPlaying) pauseInternal(fromFocusLoss = true)
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                player?.let { runCatching { it.setVolume(0.25f, 0.25f) } }
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                player?.let { runCatching { it.setVolume(1f, 1f) } }
                if (resumeOnFocusGain && !isPlaying && prepared && current != null) {
                    resumeOnFocusGain = false
                    resumeInternal()
                }
            }
        }
    }

    private val sessionCallback = object : MediaSession.Callback() {
        override fun onPlay() {
            when {
                current == null && source == MusicPlaybackSource.BACKGROUND && backgroundTracks.isNotEmpty() -> {
                    playBackground(backgroundIndex)
                }
                current == null && queue.isNotEmpty() -> {
                    playIndex(queue, queueIndex.coerceIn(0, queue.lastIndex), source)
                }
                player == null || !prepared -> retry()
                else -> resumeInternal()
            }
        }

        override fun onPause() {
            pause()
        }

        override fun onStop() {
            stop()
        }

        override fun onSkipToNext() {
            next()
        }

        override fun onSkipToPrevious() {
            prev()
        }

        override fun onSeekTo(pos: Long) {
            seekTo(pos)
        }

        override fun onFastForward() {
            seekTo(positionMs + 10_000L)
        }

        override fun onRewind() {
            seekTo(positionMs - 10_000L)
        }
    }

    fun init(context: Context, environment: AppEnvironment): MusicPlaybackManager {
        val app = context.applicationContext
        appContext = app
        env = environment
        if (!initialized) {
            initialized = true
            audioManager = runCatching { app.getSystemService(AudioManager::class.java) }.getOrNull()
            setupSession()
            setupNoisyReceiver()
            tickerJob = scope.launch {
                while (true) {
                    delay(500)
                    if (isPlaying) syncPosition()
                }
            }
        }
        syncSession()
        return this
    }

    /** 进入/离开音乐页:全局迷你条据此避免与页内迷你播放器重复 */
    fun setMusicPageActive(active: Boolean) {
        musicPageActive = if (active) musicPageActive + 1 else (musicPageActive - 1).coerceAtLeast(0)
    }

    private fun setupSession() {
        val app = appContext ?: return
        val session = runCatching { MediaSession(app, "ihomy-music") }.getOrNull() ?: return
        mediaSession = session
        runCatching { session.setCallback(sessionCallback) }
        app.packageManager.getLaunchIntentForPackage(app.packageName)?.let { launch ->
            val pending = PendingIntent.getActivity(
                app,
                0,
                launch,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            runCatching { session.setSessionActivity(pending) }
        }
        runCatching { session.isActive = true }
    }

    private fun setupNoisyReceiver() {
        val app = appContext ?: return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY && isPlaying) {
                    pause()
                }
            }
        }
        noisyReceiver = receiver
        runCatching {
            app.registerReceiver(receiver, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
        }
    }

    private fun scopeKeyOf(environment: AppEnvironment?): String {
        val e = environment ?: return ""
        val user = (e.session.state.value as? SessionState.Authenticated)?.user ?: return ""
        return "${user.id}/${user.familyId ?: 0}"
    }

    /** 登录账号/家庭切换:停止并重拉 BGM,与 Web Music.vue / MusicPlayer.vue 的 scope watch 对齐 */
    fun syncSession() {
        val key = scopeKeyOf(env)
        if (key == currentScopeKey) return
        currentScopeKey = key
        backgroundReqSeq++
        backgroundJob?.cancel()
        stopInternal(fromNotification = false)
        backgroundPlaylist = null
        backgroundTracks = emptyList()
        backgroundIndex = 0
        backgroundRevision++
        if (key.isNotEmpty()) refreshBackground()
    }

    fun bumpBackground() {
        backgroundRevision++
        refreshBackground()
    }

    fun refreshBackground() {
        val e = env ?: return
        val user = (e.session.state.value as? SessionState.Authenticated)?.user
        if (user == null || user.familyId == null) {
            applyBackground(null, emptyList())
            return
        }
        val seq = ++backgroundReqSeq
        backgroundJob?.cancel()
        backgroundJob = scope.launch {
            try {
                val data = e.api.get<MusicBackground>("/music/background")
                if (seq != backgroundReqSeq) return@launch
                val tracks = data.tracks.orEmpty().filter {
                    !it.url.isNullOrBlank() || requiresPlayUrl(it)
                }
                applyBackground(data.playlist, tracks)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // 与 Web MusicPlayer.vue 一致:后台歌单拉取失败时清空浮窗队列
                if (seq == backgroundReqSeq) applyBackground(null, emptyList())
            }
        }
    }

    private fun applyBackground(playlist: MusicPlaylist?, tracks: List<MusicTrack>) {
        backgroundPlaylist = playlist
        backgroundTracks = tracks
        if (backgroundIndex !in tracks.indices) backgroundIndex = 0
        if (source != MusicPlaybackSource.BACKGROUND) return
        val active = current
        if (active == null) return
        val found = tracks.indexOfFirst { it.id == active.id }
        if (found >= 0) {
            queue = tracks
            queueIndex = found
            backgroundIndex = found
            current = tracks[found]
            updatePlaybackSession()
        } else {
            // 当前 BGM 歌单被取消/替换:停止旧曲,保留空播放态
            stopInternal(fromNotification = false)
        }
    }

    // MARK: - 播放控制

    fun play(track: MusicTrack, queue: List<MusicTrack> = emptyList()) {
        val sourceList = queue.ifEmpty { listOf(track) }
        val found = sourceList.indexOfFirst { it.id == track.id }
        if (found >= 0) {
            playIndex(sourceList, found, MusicPlaybackSource.LIBRARY)
        } else {
            playIndex(listOf(track), 0, MusicPlaybackSource.LIBRARY)
        }
    }

    fun playBackground(index: Int = backgroundIndex) {
        if (backgroundTracks.isEmpty()) {
            refreshBackground()
            return
        }
        val safeIndex = index.coerceIn(0, backgroundTracks.lastIndex)
        playIndex(backgroundTracks, safeIndex, MusicPlaybackSource.BACKGROUND)
    }

    fun playFromBackground(track: MusicTrack) {
        val idx = backgroundTracks.indexOfFirst { it.id == track.id }
        if (idx >= 0) playBackground(idx) else playIndex(listOf(track), 0, MusicPlaybackSource.BACKGROUND)
    }

    private fun playIndex(list: List<MusicTrack>, index: Int, playbackSource: MusicPlaybackSource) {
        if (list.isEmpty()) return
        val safeIndex = index.coerceIn(0, list.lastIndex)
        val seq = ++requestSeq
        loadJob?.cancel()
        releasePlayer()

        val track = list[safeIndex]
        queue = list
        queueIndex = safeIndex
        source = playbackSource
        if (playbackSource == MusicPlaybackSource.BACKGROUND) backgroundIndex = safeIndex
        current = track
        positionMs = 0L
        durationMs = ((track.duration ?: 0).coerceAtLeast(0)).toLong() * 1000L
        errorMessage = null
        isPlaying = false
        isLoading = true
        resumeOnFocusGain = false
        updatePlaybackSession()
        notifyNotification()

        loadJob = scope.launch {
            val url = resolveUrl(track)
            if (seq != requestSeq) return@launch
            if (url.isNullOrBlank()) {
                fail(FALLBACK_MESSAGE)
                return@launch
            }
            val token = if (isSameOrigin(url)) {
                runCatching { env?.session?.validAccessToken() }.getOrNull()
                    ?: env?.session?.accessTokenSnapshot().orEmpty()
            } else {
                ""
            }
            if (seq != requestSeq) return@launch
            startPlayer(seq, url, token)
        }
    }

    private suspend fun resolveUrl(track: MusicTrack): String? {
        val raw: String? = if (requiresPlayUrl(track)) {
            try {
                env?.api?.get<MusicPlayUrl>("/music/${track.id}/play-url")?.url
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        } else {
            track.url
        }
        if (raw.isNullOrBlank()) return null
        return AppConfig.fileUrl(raw)
    }

    private fun isSameOrigin(url: String): Boolean {
        val origin = AppConfig.webOrigin
        return origin.isNotEmpty() && (url == origin || url.startsWith("$origin/"))
    }

    private fun startPlayer(seq: Int, url: String, token: String) {
        if (seq != requestSeq) return
        val app = appContext
        if (app == null) {
            fail(FALLBACK_MESSAGE)
            return
        }
        val mp = MediaPlayer()
        player = mp
        prepared = false
        try {
            mp.setAudioAttributes(audioAttributes)
            // 锁屏/后台播放时保持 CPU 唤醒(需 Manifest WAKE_LOCK;缺失时降级不崩溃)
            if (app.checkSelfPermission(android.Manifest.permission.WAKE_LOCK) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
            ) {
                runCatching { mp.setWakeMode(app, PowerManager.PARTIAL_WAKE_LOCK) }
            }
            val uri = Uri.parse(url)
            if (token.isNotBlank() && isSameOrigin(url)) {
                mp.setDataSource(app, uri, mapOf("Authorization" to "Bearer $token"))
            } else {
                mp.setDataSource(app, uri)
            }
            mp.setOnPreparedListener { p ->
                if (player === p && seq == requestSeq) {
                    prepared = true
                    isLoading = false
                    errorMessage = null
                    durationMs = runCatching { p.duration }.getOrDefault(0).coerceAtLeast(0).toLong()
                    positionMs = 0L
                    requestAudioFocus()
                    val started = runCatching { p.start() }.isSuccess
                    isPlaying = started
                    if (!started) {
                        fail(FALLBACK_MESSAGE)
                    } else {
                        resumeOnFocusGain = false
                        updatePlaybackSession()
                        notifyNotification()
                    }
                } else {
                    runCatching { p.release() }
                }
            }
            mp.setOnCompletionListener { p ->
                if (player === p && seq == requestSeq) {
                    isPlaying = false
                    onCompleted()
                }
            }
            mp.setOnErrorListener { p, _, _ ->
                if (player === p && seq == requestSeq) fail(FALLBACK_MESSAGE)
                true
            }
            mp.prepareAsync()
        } catch (_: Exception) {
            if (player === mp) {
                runCatching { mp.release() }
                player = null
                prepared = false
            }
            if (seq == requestSeq) fail(FALLBACK_MESSAGE)
        }
    }

    private fun onCompleted() {
        val list = queue
        if (list.isEmpty()) {
            stopInternal(fromNotification = false)
            return
        }
        if (repeatMode == MusicRepeatMode.ONE) {
            seekTo(0L)
            resumeInternal()
            return
        }
        if (shuffle && list.size > 1) {
            playIndex(list, randomOtherIndex(list.size), source)
            return
        }
        if (queueIndex < list.lastIndex) {
            playIndex(list, queueIndex + 1, source)
            return
        }
        if (repeatMode == MusicRepeatMode.ALL) {
            playIndex(list, 0, source)
            return
        }
        // 顺序播放到队尾:停在结尾,不自动重播
        positionMs = durationMs
        isPlaying = false
        resumeOnFocusGain = false
        updatePlaybackSession()
        notifyNotification()
    }

    private fun randomOtherIndex(size: Int): Int {
        if (size <= 1) return 0
        val picked = Random.nextInt(size - 1)
        return if (picked >= queueIndex.coerceIn(0, size - 1)) picked + 1 else picked
    }

    private fun requestAudioFocus() {
        val am = audioManager ?: return
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(audioAttributes)
            .setAcceptsDelayedFocusGain(false)
            .setOnAudioFocusChangeListener(focusListener)
            .build()
        focusRequest = request
        runCatching { am.requestAudioFocus(request) }
    }

    private fun abandonAudioFocus() {
        val am = audioManager ?: return
        val request = focusRequest
        focusRequest = null
        runCatching {
            if (request != null) am.abandonAudioFocusRequest(request) else am.abandonAudioFocus(focusListener)
        }
    }

    fun toggle() {
        val mp = player
        if (mp == null || !prepared) {
            if (current != null && !isLoading) retry()
            else if (current == null && source == MusicPlaybackSource.BACKGROUND) playBackground(backgroundIndex)
            return
        }
        if (isPlaying) {
            pause()
        } else {
            resumeInternal()
        }
    }

    private fun pauseInternal(fromFocusLoss: Boolean) {
        val mp = player ?: return
        if (!prepared) return
        syncPosition()
        runCatching { mp.pause() }
        isPlaying = false
        resumeOnFocusGain = false
        if (!fromFocusLoss) abandonAudioFocus()
        updatePlaybackSession()
        notifyNotification()
    }

    fun pause() {
        pauseInternal(fromFocusLoss = false)
    }

    private fun resumeInternal() {
        val mp = player
        if (mp == null || !prepared) {
            if (current != null && !isLoading) retry()
            return
        }
        if (current == null) return
        if (durationMs > 0L && positionMs >= durationMs) {
            runCatching { mp.seekTo(0L, MediaPlayer.SEEK_CLOSEST) }
            positionMs = 0L
        }
        requestAudioFocus()
        runCatching { mp.start() }.onSuccess {
            isPlaying = true
            errorMessage = null
            resumeOnFocusGain = false
            updatePlaybackSession()
            notifyNotification()
        }.onFailure {
            fail(FALLBACK_MESSAGE)
        }
    }

    fun seekTo(ms: Long) {
        val duration = durationMs
        val target = if (duration > 0L) ms.coerceIn(0L, duration) else ms.coerceAtLeast(0L)
        positionMs = target
        val mp = player
        if (mp != null && prepared) {
            runCatching { mp.seekTo(target, MediaPlayer.SEEK_CLOSEST) }
        }
        updatePlaybackSession()
    }

    fun next() {
        val list = queue
        if (list.isEmpty()) return
        val idx = if (shuffle && list.size > 1) {
            randomOtherIndex(list.size)
        } else {
            (queueIndex.coerceIn(0, list.lastIndex) + 1) % list.size
        }
        playIndex(list, idx, source)
    }

    fun prev() {
        val mp = player
        if (mp != null && prepared && positionMs > 3000L) {
            seekTo(0L)
            return
        }
        val list = queue
        if (list.isEmpty()) return
        val idx = if (shuffle && list.size > 1) {
            randomOtherIndex(list.size)
        } else {
            (queueIndex.coerceIn(0, list.lastIndex) - 1 + list.size) % list.size
        }
        playIndex(list, idx, source)
    }

    fun selectQueueIndex(index: Int) {
        val list = queue
        if (index !in list.indices) return
        playIndex(list, index, source)
    }

    fun cycleRepeat() {
        repeatMode = when (repeatMode) {
            MusicRepeatMode.OFF -> MusicRepeatMode.ALL
            MusicRepeatMode.ALL -> MusicRepeatMode.ONE
            MusicRepeatMode.ONE -> MusicRepeatMode.OFF
        }
    }

    fun toggleShuffle() {
        shuffle = !shuffle
    }

    fun retry() {
        val track = current
        if (track == null) {
            if (source == MusicPlaybackSource.BACKGROUND && backgroundTracks.isNotEmpty()) {
                playBackground(backgroundIndex)
            }
            return
        }
        val list = queue.ifEmpty { listOf(track) }
        val safeList = if (list.none { it.id == track.id }) listOf(track) else list
        val idx = safeList.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        playIndex(safeList, idx, source)
    }

    /** 由管理器定时器驱动,刷新进度并把播放状态同步给 MediaSession */
    fun syncPosition() {
        val mp = player ?: return
        if (!prepared) return
        runCatching {
            if (mp.isPlaying) {
                positionMs = mp.currentPosition.coerceAtLeast(0).toLong()
            }
            val d = mp.duration
            if (d > 0) durationMs = d.toLong()
        }
        updatePlaybackSession()
    }

    fun stop() {
        stopInternal(fromNotification = false)
    }

    fun stopFromNotification() {
        stopInternal(fromNotification = true)
    }

    private fun stopInternal(fromNotification: Boolean) {
        requestSeq++
        loadJob?.cancel()
        loadJob = null
        releasePlayer()
        current = null
        queue = emptyList()
        queueIndex = 0
        source = MusicPlaybackSource.LIBRARY
        isPlaying = false
        isLoading = false
        durationMs = 0L
        positionMs = 0L
        errorMessage = null
        resumeOnFocusGain = false
        abandonAudioFocus()
        updatePlaybackSession()
        if (!fromNotification) {
            appContext?.let { MusicPlaybackService.shutdown(it) }
        }
    }

    private fun releasePlayer() {
        val mp = player
        player = null
        prepared = false
        if (mp != null) {
            runCatching { if (mp.isPlaying) mp.pause() }
            runCatching { mp.reset() }
            runCatching { mp.release() }
        }
    }

    private fun fail(message: String) {
        releasePlayer()
        isPlaying = false
        isLoading = false
        errorMessage = message
        updatePlaybackSession()
        notifyNotification()
        errorHandler?.invoke(message)
    }

    private fun notifyNotification() {
        appContext?.let { MusicPlaybackService.update(it) }
    }

    private fun updatePlaybackSession() {
        val session = mediaSession ?: return
        val track = current
        if (track == null) {
            runCatching {
                session.setPlaybackState(
                    PlaybackState.Builder()
                        .setState(PlaybackState.STATE_STOPPED, 0L, 0f)
                        .build(),
                )
            }
            metadataKey = ""
            return
        }
        val key = "${track.id}|${track.title}|${track.artist}|${track.album}|${track.coverUrl}"
        if (key != metadataKey) {
            metadataKey = key
            val builder = MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, track.displayTitle())
                .putString(MediaMetadata.METADATA_KEY_ARTIST, track.artist.orEmpty())
                .putString(MediaMetadata.METADATA_KEY_ALBUM, track.album.orEmpty())
            AppConfig.fileUrl(track.coverUrl)?.let { cover ->
                builder.putString(MediaMetadata.METADATA_KEY_ART_URI, cover)
                builder.putString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI, cover)
            }
            runCatching { session.setMetadata(builder.build()) }
        }
        val state = when {
            isLoading -> PlaybackState.STATE_BUFFERING
            isPlaying -> PlaybackState.STATE_PLAYING
            errorMessage != null -> PlaybackState.STATE_ERROR
            else -> PlaybackState.STATE_PAUSED
        }
        val actions = PlaybackState.ACTION_PLAY or
            PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_SKIP_TO_NEXT or
            PlaybackState.ACTION_SKIP_TO_PREVIOUS or
            PlaybackState.ACTION_SEEK_TO or
            PlaybackState.ACTION_STOP or
            PlaybackState.ACTION_FAST_FORWARD or
            PlaybackState.ACTION_REWIND
        val playbackState = PlaybackState.Builder()
            .setActions(actions)
            .setState(state, positionMs.coerceAtLeast(0L), if (isPlaying) 1f else 0f)
            .build()
        runCatching { session.setPlaybackState(playbackState) }
    }
}
