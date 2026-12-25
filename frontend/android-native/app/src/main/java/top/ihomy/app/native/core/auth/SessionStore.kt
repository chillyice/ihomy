package top.ihomy.app.nativeclient.core.auth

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

    // MARK: - 启动恢复

    suspend fun bootstrap() {
        if (_state.value != SessionState.Booting) return
        val stored = readStored()
        if (stored == null) {
            clearLocalSession()
            return
        }
        val now = clock()
        val accessExpired = stored.accessToken.isEmpty() || Jwt.isExpired(stored.accessToken, now)
        val refreshExpired = stored.refreshToken.isEmpty() || Jwt.isExpired(stored.refreshToken, now, 0L)
        if (accessExpired && refreshExpired) {
            clearLocalSession()
            return
        }
        accessToken = stored.accessToken
        refreshToken = stored.refreshToken
        user = stored.user
        shareToken = stored.shareToken
        if (user?.mustChangePassword == true) {
            _state.value = SessionState.MustChangePassword(user)
            return
        }
        _state.value = SessionState.Authenticated(user)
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
        val request = LoginRequest(
            email = email.trim(),
            password = password,
            captchaId = captchaId,
            captchaCode = captchaCode.trim(),
        )
        val element = http.postJson("/auth/login", json.encodeToString(request))
        val response = decodeEnvelopeData<TokenResponse>(element)
        applyTokenResponse(response)
        return user
    }

    // MARK: - 改密(含首登强制改密)

    suspend fun changePassword(oldPassword: String, newPassword: String): AuthUser? {
        val request = ChangePasswordRequest(oldPassword, newPassword)
        val element = http.putJson(
            "/profile/password",
            json.encodeToString(request),
            token = accessToken.takeIf { it.isNotEmpty() },
        )
        val response = decodeEnvelopeData<TokenResponse>(element)
        if (response.user == null && user != null) {
            user = user?.copy(mustChangePassword = false)
        }
        applyTokenResponse(response)
        return user
    }

    // MARK: - 登出

    suspend fun logout() {
        val token = accessToken
        val refresh = refreshToken
        clearLocalSession()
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
    suspend fun validAccessToken(): String? {
        val token = accessToken
        if (token.isNotEmpty() && !Jwt.isExpired(token, clock())) {
            return token
        }
        if (refreshToken.isNotEmpty() && !Jwt.isExpired(refreshToken, clock(), 0L)) {
            return try {
                refreshAccessToken()
            } catch (_: Exception) {
                null
            }
        }
        if (_state.value != SessionState.Booting) {
            clearLocalSession()
        }
        return null
    }

    /**
     * 业务 401 后调用:服务端已拒绝 sentToken,即便本地看未过期也必须换新令牌;
     * 单飞排队期间别的请求已换新则直接复用。refresh 不可用或失败返回 null。
     */
    suspend fun refreshAfterUnauthorized(sentToken: String): String? = refreshMutex.withLock {
        val current = accessToken
        if (current.isNotEmpty() && current != sentToken && !Jwt.isExpired(current, clock())) {
            return@withLock current
        }
        if (refreshToken.isEmpty() || Jwt.isExpired(refreshToken, clock(), 0L)) {
            return@withLock null
        }
        return@withLock try {
            performRefresh()
        } catch (_: Exception) {
            null
        }
    }

    /** 单飞续期:并发调用在互斥锁上排队,锁内发现已换新有效令牌直接复用 */
    suspend fun refreshAccessToken(): String = refreshMutex.withLock {
        val current = accessToken
        if (current.isNotEmpty() && !Jwt.isExpired(current, clock())) {
            return@withLock current
        }
        performRefresh()
    }

    private suspend fun performRefresh(): String {
        val currentRefresh = refreshToken
        if (currentRefresh.isEmpty()) {
            clearLocalSession()
            throw ApiError.Business(401, "登录状态已失效，请重新登录")
        }
        try {
            val element = http.postJson(
                "/auth/refresh",
                json.encodeToString(RefreshRequest(currentRefresh)),
            )
            val response = decodeEnvelopeData<TokenResponse>(element)
            accessToken = response.accessToken
            if (!response.refreshToken.isNullOrEmpty()) {
                refreshToken = response.refreshToken
            }
            if (response.user != null) {
                user = response.user
            }
            if (response.shareToken != null) {
                shareToken = response.shareToken
            }
            persist()
            if (user?.mustChangePassword == true) {
                _state.value = SessionState.MustChangePassword(user)
            }
            return accessToken
        } catch (e: ApiError) {
            if (e.isUnauthorized) clearLocalSession()
            throw e
        }
    }

    // MARK: - 家庭切换(返回新令牌)

    suspend fun switchFamily(familyId: Long, setDefault: Boolean): AuthUser? {
        val token = validAccessToken() ?: throw ApiError.Business(401, "登录状态已失效，请重新登录")
        val element = http.postJson(
            "/auth/family/switch",
            json.encodeToString(SwitchFamilyRequest(familyId, setDefault)),
            token = token,
        )
        val response = decodeEnvelopeData<TokenResponse>(element)
        applyTokenResponse(response)
        return user
    }

    // MARK: - WebView 容器令牌回写

    /**
     * Web 页面内续期/切家庭后把 localStorage 里的新令牌同步回原生会话。
     * 仅在令牌确实变化时覆盖,返回是否发生了同步。
     */
    fun applyFromWeb(accessToken: String, refreshToken: String, userInfoJson: String?): Boolean {
        if (accessToken.isEmpty()) return false
        val sameTokens = accessToken == this.accessToken &&
            (refreshToken.isEmpty() || refreshToken == this.refreshToken)
        if (sameTokens) return false
        this.accessToken = accessToken
        if (refreshToken.isNotEmpty()) this.refreshToken = refreshToken
        if (!userInfoJson.isNullOrBlank()) {
            try {
                val parsed = json.decodeFromString<AuthUser>(userInfoJson)
                if (parsed.id != 0L || parsed.username.isNotEmpty()) {
                    user = parsed
                }
            } catch (_: Exception) {
                // userInfo 结构不认识时保留原用户,令牌已是最新
            }
        }
        persist()
        if (_state.value is SessionState.Authenticated) {
            _state.value = SessionState.Authenticated(user)
        }
        return true
    }

    // MARK: - 本地会话

    fun clearLocalSession() {
        accessToken = ""
        refreshToken = ""
        user = null
        shareToken = null
        storage.clear()
        _state.value = SessionState.LoggedOut
    }

    private fun applyTokenResponse(response: TokenResponse) {
        accessToken = response.accessToken
        refreshToken = response.refreshToken.orEmpty()
        if (response.user != null) {
            user = response.user
        }
        if (response.shareToken != null) {
            shareToken = response.shareToken
        }
        persist()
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
