package top.ihomy.app.nativeclient.core

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import top.ihomy.app.nativeclient.features.auth.AccountGate
import top.ihomy.app.nativeclient.core.auth.AuthUser
import top.ihomy.app.nativeclient.core.auth.InMemorySessionStorage
import top.ihomy.app.nativeclient.core.auth.SessionState
import top.ihomy.app.nativeclient.core.auth.SessionStore
import top.ihomy.app.nativeclient.core.auth.StoredSession
import top.ihomy.app.nativeclient.core.net.ApiClient
import top.ihomy.app.nativeclient.core.net.ApiEnvelopeParser
import top.ihomy.app.nativeclient.core.net.ApiError
import top.ihomy.app.nativeclient.core.net.HttpClient
import java.io.IOException
import java.util.Base64
import java.util.concurrent.TimeUnit

class SessionStoreTest {
    private lateinit var server: MockWebServer
    private lateinit var storage: InMemorySessionStorage
    private lateinit var http: HttpClient
    private var now = 1_700_000_000_000L

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        storage = InMemorySessionStorage()
        val okHttp = OkHttpClient.Builder()
            .retryOnConnectionFailure(false)
            .connectTimeout(2, TimeUnit.SECONDS)
            .readTimeout(2, TimeUnit.SECONDS)
            .build()
        http = HttpClient(baseUrl = server.url("/api").toString(), okHttp = okHttp)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun newSession() = SessionStore(http, storage, ApiEnvelopeParser.json) { now }

    private fun jwt(expSeconds: Long): String {
        val encoder = Base64.getUrlEncoder().withoutPadding()
        val header = encoder.encodeToString("""{"alg":"HS256","typ":"JWT"}""".toByteArray())
        val payload = encoder.encodeToString("""{"exp":$expSeconds,"sub":"test"}""".toByteArray())
        return "$header.$payload.sig"
    }

    private fun validToken(): String = jwt(now / 1000 + 3600)

    private fun expiredToken(): String = jwt(now / 1000 - 60)

    private fun json(body: String, code: Int = 200): MockResponse =
        MockResponse()
            .setResponseCode(code)
            .setHeader("Content-Type", "application/json")
            .setBody(body)

    private fun seed(access: String, refresh: String, user: AuthUser? = AuthUser(1, "u", "昵称", role = "OWNER")) {
        val stored = StoredSession(accessToken = access, refreshToken = refresh, user = user)
        storage.write(ApiEnvelopeParser.json.encodeToString(stored))
    }

    private fun agreement(version: String, accepted: Boolean, id: Long = 1): MockResponse {
        val sections = """[{"title":"测试","paragraphs":["正文"]}]"""
        val document = """{"version":"$version","edition":"1","sections":{"zh-CN":$sections,"en":$sections}}"""
        return json("""{"code":0,"data":{"userId":$id,"accepted":$accepted,"policy":{"agreement":$document}}}""")
    }

    @Test
    fun interruptedRefreshKeepsSessionAndRecoversToAgreement() = runTest {
        // 这里只模拟两次明确的断网，不让主机 TCP FIN/RST 的先后顺序改变下一次重试。
        // 真正的 401 后复用连接和服务端中途断开由下一个测试独立覆盖。
        val paths = mutableListOf<String>()
        val client = OkHttpClient.Builder().retryOnConnectionFailure(false).addInterceptor { chain ->
            val request = chain.request()
            paths.add(request.url.encodedPath)
            if (paths.size == 1 || paths.size == 4) throw IOException("offline")
            chain.proceed(request)
        }.build()
        http = HttpClient(baseUrl = server.url("/api").toString(), okHttp = client)
        seed(validToken(), jwt(now / 1000 + 86_400))
        val session = newSession()
        session.bootstrap()
        val gate = AccountGate(ApiClient(http, session), session)
        now += 3_700_000
        gate.reload(allowOffline = true)
        assertTrue(session.isLoggedIn)
        assertEquals(AccountGate.Phase.Offline, gate.phase)
        server.enqueue(json("""{"code":0,"data":{"accessToken":"${validToken()}"}}"""))
        server.enqueue(agreement("updated", accepted = false))
        gate.reload(allowOffline = true)
        assertEquals(AccountGate.Phase.Review, gate.phase)
        assertFalse(gate.showPages)
        gate.reload(allowOffline = true)
        assertFalse(gate.showPages)
        assertEquals(AccountGate.Phase.Failed, gate.phase)
        assertEquals(
            listOf("/api/auth/refresh", "/api/auth/refresh", "/api/store/agreement", "/api/store/agreement"),
            paths,
        )
        assertTrue(session.isLoggedIn)
    }

    @Test
    fun networkLossDuring401RecoveryDoesNotBecomeLogout() = runTest {
        seed(validToken(), jwt(now / 1000 + 86_400))
        val session = newSession()
        session.bootstrap()
        server.enqueue(json("""{"code":401,"message":"登录已过期"}"""))
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST))
        val error = runCatching { ApiClient(http, session).get<String>("/test") }.exceptionOrNull()
        assertTrue("expected a transport failure, got ${error?.javaClass?.simpleName}", error is ApiError.Transport)
        assertTrue(session.isLoggedIn)
        assertEquals(2, server.requestCount)
        // 401 和续期会复用同一条连接。服务端收到续期请求后断开才能稳定复现此分支。
        assertEquals("/api/test", server.takeRequest().path)
        assertEquals("/api/auth/refresh", server.takeRequest().path)
    }

    @Test
    fun rejectsAnotherAccountOrIncompleteAgreement() = runTest {
        seed(validToken(), "refresh")
        val session = newSession()
        session.bootstrap()
        val gate = AccountGate(ApiClient(http, session), session)
        server.enqueue(agreement("a", accepted = true, id = 2))
        server.enqueue(agreement("", accepted = true))
        repeat(2) {
            gate.reload()
            assertEquals(AccountGate.Phase.Failed, gate.phase)
            assertFalse(gate.showPages)
        }
    }

    @Test
    fun confirmsOnlyAfterCheckingAndReloadsChangedVersions() = runTest {
        seed(validToken(), "refresh")
        val session = newSession()
        session.bootstrap()
        val gate = AccountGate(ApiClient(http, session), session)
        server.enqueue(agreement("a", false))
        server.enqueue(json("""{"code":409,"message":"已换版"}"""))
        server.enqueue(agreement("b", false))
        server.enqueue(json("""{"code":0}"""))
        gate.reload()
        assertEquals(AccountGate.Phase.Review, gate.phase)
        gate.accept(false, "a")
        gate.accept(true, "b")
        assertEquals(1, server.requestCount)
        gate.accept(true, "a")
        assertEquals("b", gate.policy?.agreement?.version)
        assertFalse(gate.showPages)
        gate.accept(true, "a")
        assertEquals(3, server.requestCount)
        gate.accept(true, "b")
        assertEquals(AccountGate.Phase.Ready, gate.phase)
        assertEquals("GET", server.takeRequest().method)
        assertEquals("""{"accepted":true,"version":"a"}""", server.takeRequest().body.readUtf8())
        assertEquals("GET", server.takeRequest().method)
        assertEquals("""{"accepted":true,"version":"b"}""", server.takeRequest().body.readUtf8())
    }

    @Test
    fun accountBoundaryAfterReauthenticationAndRestrictedRecheck() = runTest {
        seed(validToken(), "refresh")
        val session = newSession()
        session.bootstrap()
        val api = ApiClient(http, session)
        val gate = AccountGate(api, session)
        server.enqueue(json("""{"code":401}""", 401))
        server.enqueue(json("""{"code":0,"data":{"accessToken":"${validToken()}"}}"""))
        server.enqueue(json("""{"code":40322}""", 403))
        assertTrue(runCatching { api.get<Unit>("/blocked") }.isFailure)
        assertEquals(session.sessionGeneration to 40322, api.accountBoundary.value)
        server.enqueue(agreement("c", true))
        gate.reload()
        assertNull(api.accountBoundary.value)
        gate.restrict()
        server.enqueue(agreement("c", true))
        server.enqueue(json("""{"code":40321}""", 403))
        gate.reload()
        assertEquals(AccountGate.Phase.Restricted, gate.phase)
        assertEquals(session.sessionGeneration to 40321, api.accountBoundary.value)
        server.enqueue(agreement("c", true))
        server.enqueue(json("""{"code":0}"""))
        gate.reload()
        assertEquals(AccountGate.Phase.Ready, gate.phase)
        assertNull(api.accountBoundary.value)
    }

    @Test
    fun dropsLateSuccessOrBoundaryAfterLogout() = runTest {
        for (blocked in listOf(false, true)) {
            seed(validToken(), "refresh")
            val session = newSession()
            session.bootstrap()
            val api = ApiClient(http, session)
            val error = runCatching {
                api.sessionRequest {
                    session.clearLocalSession()
                    if (blocked) throw ApiError.Business(40322, "已换版")
                    null
                }
            }.exceptionOrNull()
            assertTrue(error is ApiError.Business)
            assertNull(api.accountBoundary.value)
        }
    }

    @Test
    fun loginStoresTokensAndAuthenticates() = runTest {
        val access = validToken()
        server.enqueue(
            json(
                """{"code":0,"message":"ok","data":{"accessToken":"$access","refreshToken":"r1","expiresIn":7200,"user":{"id":1,"username":"u","nickname":"昵称","role":"OWNER","familyId":3,"mustChangePassword":false,"isOps":false}}}""",
            ),
        )
        val session = newSession()
        val user = session.login("a@b.c", "secret", "cap-1", "1234")

        assertEquals("u", user?.username)
        assertTrue(session.state.value is SessionState.Authenticated)
        assertTrue(session.isLoggedIn)
        assertTrue(session.isOwner)
        assertEquals(access, session.accessTokenSnapshot())
        assertEquals("r1", session.refreshTokenSnapshot())
        val stored = storage.read()
        assertNotNull(stored)
        assertTrue(stored!!.contains(access))
        assertTrue(stored.contains("r1"))

        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/api/auth/login", request.path)
        val body = request.body.readUtf8()
        assertTrue(body.contains("\"email\":\"a@b.c\""))
        assertTrue(body.contains("\"captchaCode\":\"1234\""))
    }

    @Test
    fun loginWithMustChangePasswordHasNoRefreshTokenAndEntersForcedState() = runTest {
        val access = validToken()
        server.enqueue(
            json(
                """{"code":0,"message":"ok","data":{"accessToken":"$access","user":{"id":5,"username":"newbie","mustChangePassword":true}}}""",
            ),
        )
        val session = newSession()
        session.login("new@b.c", "init123", "cap-2", "abcd")

        assertTrue(session.state.value is SessionState.MustChangePassword)
        assertFalse(session.isLoggedIn)
        assertEquals("", session.refreshTokenSnapshot())
        assertEquals("newbie", session.currentUserSnapshot()?.username)
    }

    @Test
    fun loginFailureSurfacesBusinessErrorAndKeepsLoggedOut() = runTest {
        server.enqueue(json("""{"code":400,"message":"验证码错误"}"""))
        val session = newSession()
        var error: ApiError? = null
        try {
            session.login("a@b.c", "x", "cap", "0000")
        } catch (e: ApiError) {
            error = e
        }
        assertEquals(400, (error as? ApiError.Business)?.code)
        assertEquals("验证码错误", error?.message)
        assertFalse(session.isLoggedIn)
        assertNull(storage.read())
    }

    @Test
    fun bootstrapWithExpiredAccessRefreshesSilently() = runTest {
        val newAccess = validToken()
        seed(expiredToken(), jwt(now / 1000 + 86_400))
        server.enqueue(
            json(
                """{"code":0,"message":"ok","data":{"accessToken":"$newAccess","refreshToken":"r2","user":{"id":1,"username":"u","role":"OWNER"}}}""",
            ),
        )
        val session = newSession()
        session.bootstrap()

        assertTrue(session.state.value is SessionState.Authenticated)
        assertEquals(newAccess, session.accessTokenSnapshot())
        assertEquals("r2", session.refreshTokenSnapshot())
        assertTrue(storage.read()!!.contains(newAccess))
        val request = server.takeRequest()
        assertEquals("/api/auth/refresh", request.path)
    }

    @Test
    fun bootstrapRefreshWithoutNewRefreshTokenKeepsOld() = runTest {
        val newAccess = validToken()
        seed(expiredToken(), "old-refresh")
        server.enqueue(
            json(
                """{"code":0,"message":"ok","data":{"accessToken":"$newAccess"}}""",
            ),
        )
        val session = newSession()
        session.bootstrap()
        assertEquals(newAccess, session.accessTokenSnapshot())
        assertEquals("old-refresh", session.refreshTokenSnapshot())
    }

    @Test
    fun bootstrapWithBothTokensExpiredClearsSessionWithoutNetwork() = runTest {
        seed(expiredToken(), expiredToken())
        val session = newSession()
        session.bootstrap()
        assertEquals(SessionState.LoggedOut, session.state.value)
        assertNull(storage.read())
        assertEquals(0, server.requestCount)
    }

    @Test
    fun bootstrapWithoutStoredSessionIsLoggedOut() = runTest {
        val session = newSession()
        session.bootstrap()
        assertEquals(SessionState.LoggedOut, session.state.value)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun refreshSelectingFallbackFamilyNeverReplaysTheOldWrite() = runTest {
        seed(validToken(), jwt(now / 1000 + 86_400), AuthUser(1, "u", role = "MEMBER", familyId = 3))
        val session = newSession()
        session.bootstrap()
        val previous = session.sessionGeneration
        server.enqueue(json("""{"code":401}""", 401))
        server.enqueue(json(
            """{"code":0,"data":{"accessToken":"${validToken()}","user":{"id":1,"username":"u","familyId":4}}}""",
        ))
        val error = runCatching { ApiClient(http, session).post<Unit>("/old-family/operation") }.exceptionOrNull()
        assertTrue(error is ApiError.Business)
        assertTrue(session.sessionGeneration > previous)
        assertEquals(4L, session.currentUserSnapshot()?.familyId)
        assertEquals(2, server.requestCount)
        assertEquals("/api/old-family/operation", server.takeRequest().path)
        assertEquals("/api/auth/refresh", server.takeRequest().path)
    }

    @Test
    fun apiClientReplaysOnceAfterBusiness401WithRefreshedToken() = runTest {
        val oldAccess = validToken()
        val newAccess = validToken()
        seed(oldAccess, jwt(now / 1000 + 86_400))
        val session = newSession()
        session.bootstrap()

        server.enqueue(json("""{"code":401,"message":"登录已过期"}"""))
        server.enqueue(
            json(
                """{"code":0,"message":"ok","data":{"accessToken":"$newAccess","refreshToken":"r-new"}}""",
            ),
        )
        server.enqueue(json("""{"code":0,"message":"ok","data":"ok"}"""))

        val api = ApiClient(http, session)
        val result = api.get<String>("/test")
        assertEquals("ok", result)
        assertEquals(newAccess, session.accessTokenSnapshot())

        val first = server.takeRequest()
        assertEquals("/api/test", first.path)
        assertEquals("Bearer $oldAccess", first.getHeader("Authorization"))
        val second = server.takeRequest()
        assertEquals("/api/auth/refresh", second.path)
        val third = server.takeRequest()
        assertEquals("/api/test", third.path)
        assertEquals("Bearer $newAccess", third.getHeader("Authorization"))
    }

    @Test
    fun apiClientClearsSessionWhenRefreshIsRejected() = runTest {
        seed(validToken(), jwt(now / 1000 + 86_400))
        val session = newSession()
        session.bootstrap()

        server.enqueue(json("""{"code":401,"message":"登录已过期"}"""))
        server.enqueue(json("""{"code":401,"message":"refresh 已失效"}"""))

        val api = ApiClient(http, session)
        var caught: Throwable? = null
        try {
            api.get<String>("/test")
        } catch (e: Throwable) {
            caught = e
        }
        assertTrue(caught is ApiError.Business)
        assertEquals(SessionState.LoggedOut, session.state.value)
        assertNull(storage.read())
        assertEquals("", session.accessTokenSnapshot())
    }

    @Test
    fun apiClientKeepsSessionWhenRefreshFailsNon401() = runTest {
        val access = validToken()
        seed(access, jwt(now / 1000 + 86_400))
        val session = newSession()
        session.bootstrap()

        server.enqueue(json("""{"code":401,"message":"登录已过期"}"""))
        server.enqueue(json("""{"code":500,"message":"服务暂时不可用"}"""))

        val api = ApiClient(http, session)
        var caught: Throwable? = null
        try {
            api.get<String>("/test")
        } catch (e: Throwable) {
            caught = e
        }
        assertTrue(caught is ApiError)
        assertTrue(session.state.value is SessionState.Authenticated)
        assertEquals(access, session.accessTokenSnapshot())
        assertNotNull(storage.read())
    }

    @Test
    fun refreshAccessTokenIsSingleFlightUnderConcurrency() = runTest {
        val newAccess = validToken()
        server.enqueue(
            json(
                """{"code":0,"message":"ok","data":{"accessToken":"${expiredToken()}","refreshToken":"${jwt(now / 1000 + 86_400)}","user":{"id":1,"username":"u","role":"OWNER"}}}""",
            ),
        )
        server.enqueue(
            json(
                """{"code":0,"message":"ok","data":{"accessToken":"$newAccess","refreshToken":"r-single"}}""",
            ).setBodyDelay(80, TimeUnit.MILLISECONDS),
        )
        val session = newSession()
        session.login("a@b.c", "x", "cap", "1234")
        assertEquals(1, server.requestCount)

        val results = listOf(
            async { session.refreshAccessToken() },
            async { session.refreshAccessToken() },
        ).awaitAll()

        assertEquals(listOf(newAccess, newAccess), results)
        assertEquals(newAccess, session.accessTokenSnapshot())
        assertEquals("r-single", session.refreshTokenSnapshot())
        // 只多了一次 refresh 请求
        assertEquals(2, server.requestCount)
        server.takeRequest()
        val refreshRequest = server.takeRequest()
        assertEquals("/api/auth/refresh", refreshRequest.path)
    }

    @Test
    fun profileChangesPersistOnlyForTheActiveFamily() = runTest {
        val expected = AuthUser(8, "member", "旧昵称", role = "MEMBER", familyId = 12, avatar = "/files/old")
        seed(validToken(), jwt(now / 1000 + 86_400), expected)
        val session = newSession()
        session.bootstrap()
        session.updateProfile(expected, "新昵称", null, "AWAY")
        session.updateProfile(expected.copy(familyId = 13), "其他家庭", "/files/stale")
        session.updateProfile(expected.copy(id = 9), "其他成员", "/files/another")
        val changed = expected.copy(nickname = "新昵称", avatar = null, presenceStatus = "AWAY")
        assertEquals(SessionState.Authenticated(changed), session.state.value)
        val restored = newSession()
        restored.bootstrap()
        assertEquals(changed, restored.currentUserSnapshot())
        restored.clearLocalSession()
        restored.updateProfile(expected, "已登出", null)
        assertNull(storage.read())
        assertEquals(SessionState.LoggedOut, restored.state.value)
    }

    @Test
    fun staleUnauthorizedCannotClearANewerToken() = runTest {
        val token = validToken()
        seed(token, jwt(now / 1000 + 86_400))
        val session = newSession()
        session.bootstrap()
        session.clearLocalSession(session.sessionGeneration, "old")
        session.clearLocalSession(session.sessionGeneration - 1, token)
        assertEquals(token, session.accessTokenSnapshot())
        assertNotNull(storage.read())
    }

    @Test
    fun lateRefreshCannotRestoreLoggedOutSession() = runTest {
        val token = validToken()
        seed(token, jwt(now / 1000 + 86_400))
        val session = newSession()
        session.bootstrap()
        server.enqueue(
            json("""{"code":0,"data":{"accessToken":"late","refreshToken":"r-late"}}""")
                .setBodyDelay(200, TimeUnit.MILLISECONDS),
        )
        val pending = async(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
            session.refreshAfterUnauthorized(token)
        }
        assertNotNull(server.takeRequest(3, TimeUnit.SECONDS))
        session.clearLocalSession()
        assertNull(pending.await())
        assertNull(storage.read())
        assertEquals("", session.accessTokenSnapshot())
        assertEquals(SessionState.LoggedOut, session.state.value)
    }

    @Test
    fun changePasswordUpdatesTokensAndClearsForcedFlag() = runTest {
        seed(
            validToken(),
            "",
            AuthUser(1, "newbie", "新人", role = "MEMBER", mustChangePassword = true),
        )
        val newAccess = validToken()
        server.enqueue(
            json(
                """{"code":0,"message":"ok","data":{"accessToken":"$newAccess","refreshToken":"r-after","user":{"id":1,"username":"newbie","mustChangePassword":false}}}""",
            ),
        )
        val session = newSession()
        session.bootstrap()
        assertTrue(session.state.value is SessionState.MustChangePassword)

        session.changePassword("init123", "newpass123")

        assertTrue(session.state.value is SessionState.Authenticated)
        assertEquals(newAccess, session.accessTokenSnapshot())
        assertEquals("r-after", session.refreshTokenSnapshot())
        assertEquals(false, session.currentUserSnapshot()?.mustChangePassword)
        val request = server.takeRequest()
        assertEquals("PUT", request.method)
        assertEquals("/api/profile/password", request.path)
        val body = request.body.readUtf8()
        assertTrue(body.contains("init123"))
        assertTrue(body.contains("newpass123"))
    }

    @Test
    fun switchFamilyStoresRotatedTokensAndNewUser() = runTest {
        val oldAccess = validToken()
        val newAccess = validToken()
        seed(oldAccess, "r-old")
        server.enqueue(
            json(
                """{"code":0,"message":"ok","data":{"accessToken":"$newAccess","refreshToken":"r-new","user":{"id":1,"username":"u","role":"MEMBER","familyId":22}}}""",
            ),
        )
        val session = newSession()
        session.bootstrap()

        session.switchFamily(22, setDefault = true)

        assertEquals(newAccess, session.accessTokenSnapshot())
        assertEquals("r-new", session.refreshTokenSnapshot())
        assertEquals(22L, session.currentUserSnapshot()?.familyId)
        assertEquals("MEMBER", session.currentUserSnapshot()?.role)
        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/api/auth/family/switch", request.path)
        val body = request.body.readUtf8()
        assertTrue(body.contains("\"familyId\":22"))
        assertTrue(body.contains("\"setDefault\":true"))
    }

    @Test
    fun logoutClearsLocalSessionAndNotifiesServer() = runTest {
        seed(validToken(), "r-logout")
        server.enqueue(json("""{"code":0,"message":"ok","data":null}"""))
        val session = newSession()
        session.bootstrap()

        session.logout()

        assertEquals(SessionState.LoggedOut, session.state.value)
        assertNull(storage.read())
        val request = server.takeRequest()
        assertEquals("/api/auth/logout", request.path)
        assertTrue(request.body.readUtf8().contains("r-logout"))
    }

    @Test
    fun logoutIgnoresServerFailure() = runTest {
        seed(validToken(), "r-logout")
        server.enqueue(json("""{"code":500,"message":"boom"}"""))
        val session = newSession()
        session.bootstrap()

        session.logout()

        assertEquals(SessionState.LoggedOut, session.state.value)
        assertNull(storage.read())
    }

    @Test
    fun validAccessTokenPreselectReturnsStoredValidToken() = runTest {
        val access = validToken()
        seed(access, jwt(now / 1000 + 86_400))
        val session = newSession()
        session.bootstrap()
        assertEquals(access, session.validAccessToken())
        assertEquals(0, server.requestCount)
    }
}
