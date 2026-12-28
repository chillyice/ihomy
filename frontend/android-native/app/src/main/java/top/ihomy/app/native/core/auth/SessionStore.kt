package top.ihomy.app.nativeclient.core.auth

import top.ihomy.app.nativeclient.platform.share.ShareIntake

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import top.ihomy.app.nativeclient.core.net.ApiEnvelopeParser
import top.ihomy.app.nativeclient.core.net.ApiError
import top.ihomy.app.nativeclient.core.net.HttpClient
import top.ihomy.app.nativeclient.core.net.decodeEnvelopeData

sealed interface SessionState {
    data object Booting : SessionState
    data object LoggedOut : SessionState
    data class MustChangePassword(val user: AuthUser?) : SessionState
    data class Authenticated(val user: AuthUser?) : SessionState
}

/**
 * 登录态与令牌生命周期:access 2h / refresh 7d,轮换后整体写回加密存储。
 * 只有服务端明确返回 401 才清本地会话,网络失败保留登录态;同一时刻只跑一次续期(单飞)。
 */
class SessionStore(
    private val http: HttpClient,
    private val storage: SessionStorage,
    private val json: Json = ApiEnvelopeParser.json,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val _state = MutableStateFlow<SessionState>(SessionState.Booting)
    val state: StateFlow<SessionState> = _state.asStateFlow()

    @Volatile
    private var accessToken: String = ""

    @Volatile
    private var refreshToken: String = ""

    @Volatile
    private var user: AuthUser? = null
    private var shareToken: String? = null
    private val refreshMutex = Mutex()
    private data class RefreshOutage(val generation: Long, val error: ApiError.Transport)
    @Volatile private var lastOutage: RefreshOutage? = null
    private val mutationMutex = Mutex()

    val isLoggedIn: Boolean
        get() = _state.value is SessionState.Authenticated

    val isOwner: Boolean
        get() = user?.role == "OWNER"

    val isOps: Boolean
        get() = user?.isOps == true

    /** 图片加载(Coil 拦截器)在 IO 线程同步取令牌 */
    fun accessTokenSnapshot(): String = accessToken

    fun refreshTokenSnapshot(): String = refreshToken

    fun currentShareToken(): String? = shareToken

    fun currentUserSnapshot(): AuthUser? = user

    @Volatile
    var sessionGeneration = 0L
        private set

    // MARK: - 启动恢复

    suspend fun bootstrap() {
        if (_state.value != SessionState.Booting) return
        // 首次读取、写入和清除都可能阻塞在 Keystore 或磁盘，不能占用主线程。
        val accessExpired = mutate {
            if (_state.value != SessionState.Booting) return@mutate false
            val stored = readStored()
            if (stored == null) {
                _state.value = SessionState.LoggedOut
                return@mutate false
            }
            val now = clock()
            val expired = stored.accessToken.isEmpty() || Jwt.isExpired(stored.accessToken, now)
            if (expired && (stored.refreshToken.isEmpty() || Jwt.isExpired(stored.refreshToken, now, 0L))) {
                clearLocked()
                return@mutate false
            }
            accessToken = stored.accessToken
            refreshToken = stored.refreshToken
            user = stored.user
            shareToken = stored.shareToken
            publishState()
            expired && user?.mustChangePassword != true
        }
        if (accessExpired) {
            // 启动静默续期:有效 refresh 才能续,失败时 401 已清会话、网络错误保留登录态
            try {
                refreshAccessToken()
            } catch (_: Exception) {
                // 保持当前状态,由后续请求重试
            }
        }
    }

    // MARK: - 登录 / 验证码

    suspend fun fetchCaptcha(): CaptchaResponse {
        val element = http.get("/auth/captcha")
        return decodeEnvelopeData<CaptchaResponse>(element)
    }

    suspend fun login(
        email: String,
        password: String,
        captchaId: String,
        captchaCode: String,
    ): AuthUser? {
        val started = sessionGeneration
        val request = LoginRequest(
            email = email.trim(),
            password = password,
            captchaId = captchaId,
            captchaCode = captchaCode.trim(),
        )
        val element = http.postJson("/auth/login", json.encodeToString(request))
        val response = decodeEnvelopeData<TokenResponse>(element)
        return applyTokenResponse(response, started, newLogin = true)
    }

    // MARK: - 改密(含首登强制改密)

    suspend fun changePassword(oldPassword: String, newPassword: String): AuthUser? {
        val started = sessionGeneration
        val request = ChangePasswordRequest(oldPassword, newPassword)
        val element = http.putJson(
            "/profile/password",
            json.encodeToString(request),
            token = accessToken.takeIf { it.isNotEmpty() },
        )
        val response = decodeEnvelopeData<TokenResponse>(element)
        return applyTokenResponse(response, started, passwordChanged = true)
    }

    /** 资料保存后同步头部、我的与下次启动的缓存，迟到的旧家庭响应不得跨会话写入。 */
    suspend fun updateProfile(
        expected: AuthUser,
        nickname: String?,
        avatar: String?,
        presenceStatus: String? = expected.presenceStatus,
    ) = refreshMutex.withLock {
        mutate {
            val current = user ?: return@mutate
            if (!isLoggedIn || current.id != expected.id || current.familyId != expected.familyId) return@mutate
            user = current.copy(nickname = nickname, avatar = avatar, presenceStatus = presenceStatus)
            persist()
            publishState()
        }
    }

    // MARK: - 登出

    suspend fun logout() {
        val (token, refresh) = mutate {
            val credentials = accessToken to refreshToken
            clearLocked()
            credentials
        }
        if (token.isEmpty() && refresh.isEmpty()) return
        try {
            http.postJson(
                "/auth/logout",
                json.encodeToString(LogoutRequest(refresh)),
                token = token.takeIf { it.isNotEmpty() },
            )
        } catch (_: Exception) {
            // 本地已清,服务端拉黑失败不阻塞退出
        }
    }

    // MARK: - 令牌

    /** 发请求前调用:有效 access 直接用,过期则先续期 */
    suspend fun validAccessToken(): String? = optionalToken { accessTokenForRequest() }

    // 图片和通知可以暂时拿不到令牌。业务请求必须区分网络失败与身份真正失效。
    private suspend fun optionalToken(read: suspend () -> String?): String? = try {
        read()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    internal suspend fun accessTokenForRequest(): String? {
        val generation = sessionGeneration
        val token = accessToken
        if (token.isNotEmpty() && !Jwt.isExpired(token, clock())) {
            return token
        }
        if (refreshToken.isNotEmpty() && !Jwt.isExpired(refreshToken, clock(), 0L)) {
            return refreshAccessToken()
        }
        if (_state.value !is SessionState.Booting && _state.value !is SessionState.LoggedOut) {
            clearLocalSession(generation, token)
        }
        return null
    }

    /**
     * 业务 401 后调用:服务端已拒绝 sentToken,即便本地看未过期也必须换新令牌;
     * 单飞排队期间别的请求已换新则直接复用。refresh 不可用或失败返回 null。
     */
    suspend fun refreshAfterUnauthorized(sentToken: String): String? =
        optionalToken { refreshForRequest(sentToken) }

    internal suspend fun refreshForRequest(sentToken: String): String? {
        val generation = sessionGeneration
        val before = lastOutage
        return refreshMutex.withLock {
            checkGeneration(generation)
            val current = accessToken
            if (current.isNotEmpty() && current != sentToken && !Jwt.isExpired(current, clock())) {
                return@withLock current
            }
            if (refreshToken.isEmpty() || Jwt.isExpired(refreshToken, clock(), 0L)) {
                if (current == sentToken) clearLocalSession(generation, sentToken)
                return@withLock null
            }
            refreshOnce(before)
        }
    }

    /** 同时等待的请求共享成功或传输错误。网络恢复后的下一次调用可立即重试。 */
    suspend fun refreshAccessToken(): String {
        val generation = sessionGeneration
        val before = lastOutage
        return refreshMutex.withLock {
            checkGeneration(generation)
            val current = accessToken
            if (current.isNotEmpty() && !Jwt.isExpired(current, clock())) {
                return@withLock current
            }
            refreshOnce(before)
        }
    }

    private suspend fun refreshOnce(before: RefreshOutage?): String {
        val latest = lastOutage
        if (latest != null && latest !== before && latest.generation == sessionGeneration) throw latest.error
        val generation = sessionGeneration
        return try {
            performRefresh().also { lastOutage = null }
        } catch (e: ApiError.Transport) {
            if (generation == sessionGeneration) lastOutage = RefreshOutage(generation, e)
            throw e
        }
    }

    private suspend fun performRefresh(): String {
        val started = sessionGeneration
        val currentRefresh = refreshToken
        if (currentRefresh.isEmpty()) {
            clearLocalSession(started)
            throw ApiError.Business(401, "登录状态已失效，请重新登录")
        }
        try {
            val element = http.postJson(
                "/auth/refresh",
                json.encodeToString(RefreshRequest(currentRefresh)),
            )
            val response = decodeEnvelopeData<TokenResponse>(element)
            return mutate {
                checkGeneration(started)
                accessToken = response.accessToken
                if (!response.refreshToken.isNullOrEmpty()) refreshToken = response.refreshToken
                val nextUser = response.user
                if (nextUser != null) {
                    if (nextUser.id != user?.id || nextUser.familyId != user?.familyId || nextUser.mustChangePassword) {
                        discardPreviousShare()
                        // 原家庭成员被移除时，续期响应可能直接切入备用家庭。
                        sessionGeneration++
                        shareToken = null
                    }
                    user = nextUser
                }
                if (response.shareToken != null) shareToken = response.shareToken
                persist()
                publishState()
                accessToken
            }
        } catch (e: ApiError) {
            if (e.isUnauthorized) clearLocalSession(started)
            throw e
        }
    }

    // MARK: - 家庭切换(返回新令牌)

    suspend fun switchFamily(familyId: Long, setDefault: Boolean): AuthUser? {
        val started = sessionGeneration
        val token = accessTokenForRequest() ?: throw ApiError.Business(401, "登录状态已失效，请重新登录")
        val element = http.postJson(
            "/auth/family/switch",
            json.encodeToString(SwitchFamilyRequest(familyId, setDefault)),
            token = token,
        )
        val response = decodeEnvelopeData<TokenResponse>(element)
        return applyTokenResponse(response, started)
    }

    // MARK: - 本地会话

    // 仅本地原子修改放在不可取消区。网络等待在锁外，登出不必等待续期请求。
    private suspend fun <T> mutate(block: () -> T): T = withContext(Dispatchers.IO + NonCancellable) {
        mutationMutex.withLock { block() }
    }

    suspend fun clearLocalSession(generation: Long = sessionGeneration, rejectedToken: String? = null) {
        mutate {
            if (generation == sessionGeneration && (rejectedToken == null || accessToken == rejectedToken)) {
                clearLocked()
            }
        }
    }

    // Keep an incoming share across a first sign-in, never across an account or household switch.
    internal var onAccountLeaving: (() -> Unit)? = null

    private fun discardPreviousShare() {
        if (user != null) onAccountLeaving?.invoke()
        if (user != null) ShareIntake.peek()?.let { ShareIntake.clearIfCurrent(it.receivedAt) }
    }

    private fun clearLocked() {
        discardPreviousShare()
        sessionGeneration++
        accessToken = ""
        refreshToken = ""
        user = null
        shareToken = null
        storage.clear()
        _state.value = SessionState.LoggedOut
    }

    private fun checkGeneration(started: Long) {
        if (started != sessionGeneration) throw ApiError.Business(409, "登录状态已变化")
    }

    private suspend fun applyTokenResponse(
        response: TokenResponse,
        started: Long,
        newLogin: Boolean = false,
        passwordChanged: Boolean = false,
    ): AuthUser? = mutate {
        checkGeneration(started)
        sessionGeneration++
        accessToken = response.accessToken
        refreshToken = response.refreshToken.orEmpty()
        val next = response.user ?: when {
            newLogin -> null
            passwordChanged -> user?.copy(mustChangePassword = false)
            else -> user
        }
        if (next?.id != user?.id || next?.familyId != user?.familyId || next?.mustChangePassword == true) {
            discardPreviousShare()
        }
        user = next
        shareToken = response.shareToken ?: if (passwordChanged) shareToken else null
        persist()
        publishState()
        user
    }

    private fun publishState() {
        _state.value = if (user?.mustChangePassword == true) {
            SessionState.MustChangePassword(user)
        } else {
            SessionState.Authenticated(user)
        }
    }

    private fun readStored(): StoredSession? {
        val raw = storage.read() ?: return null
        return try {
            json.decodeFromString<StoredSession>(raw)
        } catch (_: Exception) {
            null
        }
    }

    private fun persist() {
        val stored = StoredSession(
            accessToken = accessToken,
            refreshToken = refreshToken,
            user = user,
            shareToken = shareToken,
        )
        try {
            storage.write(json.encodeToString(stored))
        } catch (_: Exception) {
            // 存储失败不阻断登录流程
        }
    }
}
