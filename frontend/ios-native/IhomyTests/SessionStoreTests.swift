import Foundation
import XCTest
@testable import Ihomy

final class SessionStoreTests: XCTestCase {
    private func scopedToken(_ type: String, familyId: Int, lifetime: Int = 7200) -> String {
        let exp = Int(Date().timeIntervalSince1970) + lifetime
        let json = #"{"sub":"1","familyId":\#(familyId),"type":"\#(type)","exp":\#(exp)}"#
        return "e30.\(Data(json.utf8).base64EncodedString()).sig"
    }

    @MainActor
    func testWidgetRejectsMainExpiredAndForeignTokensAndClearsCacheOnLogout() {
        defer { WidgetCredentials.clear() }
        WidgetCredentials.clear()
        for token in [scopedToken("ACCESS", familyId: 7), scopedToken("WIDGET", familyId: 2),
                      scopedToken("WIDGET", familyId: 7, lifetime: -60)] {
            IhomyPrefs.setWidgetToken(token, scope: "7:1")
            XCTAssertTrue(IhomyPrefs.token.isEmpty)
        }
        let grant = scopedToken("WIDGET", familyId: 7)
        IhomyPrefs.setWidgetToken(grant, scope: "7:1")
        IhomyPrefs.putCache("book", "summary")
        XCTAssertEqual(IhomyPrefs.cache("book"), "summary")
        let oldOwner = IhomyPrefs.snapshotScope
        XCTAssertTrue(IhomyPrefs.matchesSnapshot(oldOwner))
        IhomyPrefs.setWidgetToken(scopedToken("WIDGET", familyId: 7, lifetime: 9000), scope: "7:1")
        XCTAssertTrue(IhomyPrefs.matchesSnapshot(oldOwner))
        let session = SessionStore(http: makeStubHTTPClient(), storage: MemorySessionStorage())
        session.clearLocalSession()
        XCTAssertTrue(IhomyPrefs.token.isEmpty)
        IhomyPrefs.setWidgetToken(grant, scope: "7:1")
        XCTAssertTrue(IhomyPrefs.cache("book").isEmpty)
        XCTAssertFalse(IhomyPrefs.matchesSnapshot(oldOwner))
        let previous = #"{"_snapshot":"\#(oldOwner)","count":7}"#
        IhomyPrefs.putCache("book", previous)
        XCTAssertEqual(IhomyWidgetStore.readBook().count, 0)
        let current = #"{"_snapshot":"\#(IhomyPrefs.snapshotScope)","count":3}"#
        IhomyPrefs.putCache("book", current)
        XCTAssertEqual(IhomyWidgetStore.readBook().count, 3)
        IhomyPrefs.setWidgetToken(scopedToken("WIDGET", familyId: 2), scope: "2:1")
        IhomyPrefs.putCache("book", current)
        XCTAssertEqual(IhomyWidgetStore.readBook().count, 0)
    }

    @MainActor
    func testLateRefreshCannotReplaceSwitchedFamily() async throws {
        let refreshStarted = expectation(description: "正在续期")
        let allowResponse = DispatchSemaphore(value: 0)
        StubURLProtocol.handler = { _ in
            refreshStarted.fulfill()
            _ = allowResponse.wait(timeout: .now() + 3)
            return stubJSON(#"{"code":0,"data":{"accessToken":"stale","user":{"id":1,"familyId":7}}}"#)
        }
        let storage = MemorySessionStorage()
        let session = SessionStore(http: makeStubHTTPClient(), storage: storage)
        session.accessToken = "old"
        session.refreshToken = makeTestToken(expOffset: 7200)
        let request = Task { try? await session.refreshAccessToken() }
        await fulfillment(of: [refreshStarted], timeout: 3)
        let data = Data(#"{"accessToken":"current","refreshToken":"new","user":{"id":1,"familyId":2}}"#.utf8)
        let switched = try JSONDecoder().decode(TokenResponse.self, from: data)
        allowResponse.signal()
        session.applySessionResponse(switched)
        let staleResult = await request.value
        XCTAssertNil(staleResult)
        let replay = await session.refreshAfterUnauthorized(sentToken: "old")
        XCTAssertNil(replay)
        XCTAssertEqual(session.familyScopeKey, "2:1")
        XCTAssertEqual(session.accessToken, "current")
    }

    @MainActor
    func testLateUnauthorizedCannotSignOutSameAccountAfterRelogin() async throws {
        let started = expectation(description: "首次登录的请求已发出")
        let response = DispatchSemaphore(value: 0)
        StubURLProtocol.handler = { _ in
            started.fulfill()
            _ = response.wait(timeout: .now() + 3)
            return stubJSON(#"{"code":401,"message":"旧登录过期"}"#)
        }
        let http = makeStubHTTPClient()
        let session = SessionStore(http: http, storage: MemorySessionStorage())
        let value = makeTestToken(expOffset: 7200)
        let data = Data(#"{"accessToken":"\#(value)","user":{"id":711,"familyId":71}}"#.utf8)
        let login = try JSONDecoder().decode(TokenResponse.self, from: data)
        session.applySessionResponse(login)
        let api = APIClient(http: http, session: session)
        let request = Task { () async throws -> String in
            try await api.get("/home/overview")
        }
        await fulfillment(of: [started], timeout: 3)
        session.clearLocalSession()
        session.applySessionResponse(login) // 数字 ID 和测试凭据均相同，只有会话代次不同。
        response.signal()
        do {
            _ = try await request.value
            XCTFail("旧请求不应在新登录中重放")
        } catch is CancellationError {
            XCTAssertTrue(session.isLoggedIn)
            XCTAssertEqual(session.familyScopeKey, "71:711")
            XCTAssertEqual(session.accessToken, value)
        }
    }

    @MainActor
    func testLateSuccessIsDiscardedAfterSessionChange() async throws {
        let started = expectation(description: "正在读取旧家庭")
        let response = DispatchSemaphore(value: 0)
        StubURLProtocol.handler = { _ in
            started.fulfill()
            _ = response.wait(timeout: .now() + 3)
            return stubJSON(#"{"code":0,"data":"旧家庭内容"}"#)
        }
        let http = makeStubHTTPClient()
        let session = SessionStore(http: http, storage: MemorySessionStorage())
        session.accessToken = makeTestToken(expOffset: 7200)
        let api = APIClient(http: http, session: session)
        let request = Task { () async throws -> String in
            try await api.get("/home/overview")
        }
        await fulfillment(of: [started], timeout: 3)
        session.clearLocalSession()
        response.signal()
        do {
            _ = try await request.value
            XCTFail("不应返回旧家庭数据")
        } catch is CancellationError {
            XCTAssertEqual(session.state, .loggedOut)
        }
    }

    override func tearDown() {
        StubURLProtocol.handler = nil
        super.tearDown()
    }

    @MainActor
    func testLoginStoresSessionAndAuthenticates() async throws {
        let access = makeTestToken(expOffset: 3600)
        let refresh = makeTestToken(expOffset: 7200)
        StubURLProtocol.handler = { request in
            XCTAssertEqual(request.url?.path, "/api/auth/login")
            XCTAssertEqual(request.httpMethod, "POST")
            return stubJSON("""
            {"code":0,"message":"ok","data":{
                "accessToken":"\(access)",
                "refreshToken":"\(refresh)",
                "expiresIn":7200,
                "user":{"id":1,"username":"owner","nickname":"爸爸","role":"OWNER","familyId":7}
            }}
            """)
        }

        let storage = MemorySessionStorage()
        let session = SessionStore(http: makeStubHTTPClient(), storage: storage)
        session.bootstrap()
        XCTAssertEqual(session.state, .loggedOut)

        let user = try await session.login(email: "owner@example.com", password: "secret", captchaId: "c1", captchaCode: "abcd")

        XCTAssertEqual(session.state, .authenticated)
        XCTAssertEqual(user?.displayName, "爸爸")
        XCTAssertEqual(session.accessToken, access)
        XCTAssertEqual(session.refreshToken, refresh)
        let stored = try JSONDecoder().decode(StoredSession.self, from: try XCTUnwrap(storage.data))
        XCTAssertEqual(stored.user?.id, 1)
        XCTAssertEqual(stored.refreshToken, refresh)
    }

    @MainActor
    func testLoginWithMustChangePasswordHasNoRefreshToken() async throws {
        StubURLProtocol.handler = { _ in
            stubJSON("""
            {"code":0,"message":"ok","data":{
                "accessToken":"\(makeTestToken(expOffset: 600))",
                "refreshToken":null,
                "user":{"id":2,"username":"member","role":"MEMBER","mustChangePassword":true}
            }}
            """)
        }
        let session = SessionStore(http: makeStubHTTPClient(), storage: MemorySessionStorage())
        session.bootstrap()

        try await session.login(email: "m@example.com", password: "x", captchaId: "c", captchaCode: "1")

        XCTAssertEqual(session.state, .mustChangePassword)
        XCTAssertEqual(session.refreshToken, "")
    }

    @MainActor
    func testFailedLoginSurfacesBusinessMessageAndStaysLoggedOut() async {
        StubURLProtocol.handler = { _ in
            stubJSON(#"{"code":400,"message":"验证码错误","data":null}"#)
        }
        let session = SessionStore(http: makeStubHTTPClient(), storage: MemorySessionStorage())
        session.bootstrap()

        do {
            try await session.login(email: "a@b.c", password: "x", captchaId: "c", captchaCode: "bad")
            XCTFail("应抛出业务错误")
        } catch let error as APIError {
            XCTAssertEqual(error, .business(code: 400, message: "验证码错误"))
            XCTAssertEqual(error.localizedDescription, "验证码错误")
        } catch {
            XCTFail("错误类型不符: \(error)")
        }
        XCTAssertEqual(session.state, .loggedOut)
    }

    @MainActor
    func testExpiredAccessTokenRefreshesAndRotatesRefreshToken() async throws {
        let oldAccess = makeTestToken(expOffset: -600)
        let oldRefresh = makeTestToken(expOffset: 3600)
        let newAccess = makeTestToken(expOffset: 3600)
        let newRefresh = makeTestToken(expOffset: 7200)

        let storage = MemorySessionStorage()
        let initial = StoredSession(
            accessToken: oldAccess,
            refreshToken: oldRefresh,
            user: AuthUser(
                id: 1,
                username: "u",
                nickname: nil,
                avatar: nil,
                role: "MEMBER",
                familyId: 1,
                presenceStatus: nil,
                mustChangePassword: false,
                isOps: nil,
                permissions: nil,
                bookLevel: nil
            )
        )
        storage.data = try JSONEncoder().encode(initial)

        StubURLProtocol.handler = { request in
            XCTAssertEqual(request.url?.path, "/api/auth/refresh")
            XCTAssertEqual(request.httpMethod, "POST")
            return stubJSON("""
            {"code":0,"message":"ok","data":{"accessToken":"\(newAccess)","refreshToken":"\(newRefresh)","expiresIn":7200}}
            """)
        }

        let session = SessionStore(http: makeStubHTTPClient(), storage: storage)
        session.bootstrap()
        XCTAssertEqual(session.state, .authenticated)

        let token = await session.validAccessToken()
        XCTAssertEqual(token, newAccess)
        XCTAssertEqual(session.accessToken, newAccess)
        XCTAssertEqual(session.refreshToken, newRefresh)
        let stored = try JSONDecoder().decode(StoredSession.self, from: try XCTUnwrap(storage.data))
        XCTAssertEqual(stored.refreshToken, newRefresh)
        XCTAssertEqual(stored.user?.id, 1)
    }

    @MainActor
    func testRefreshUnauthorizedClearsLocalSession() async throws {
        let storage = MemorySessionStorage()
        let initial = StoredSession(
            accessToken: makeTestToken(expOffset: -600),
            refreshToken: makeTestToken(expOffset: 3600),
            user: nil
        )
        storage.data = try JSONEncoder().encode(initial)
        StubURLProtocol.handler = { _ in
            stubJSON(#"{"code":401,"message":"登录已失效","data":null}"#)
        }

        let session = SessionStore(http: makeStubHTTPClient(), storage: storage)
        session.bootstrap()
        XCTAssertEqual(session.state, .authenticated)

        let token = await session.validAccessToken()
        XCTAssertNil(token)
        XCTAssertEqual(session.state, .loggedOut)
        XCTAssertNil(storage.data)
    }

    @MainActor
    func testAPIClientRetriesOnceAfterUnauthorized() async throws {
        let initialAccess = makeTestToken(expOffset: 3600)
        let renewedAccess = makeTestToken(expOffset: 3600)
        let renewedRefresh = makeTestToken(expOffset: 7200)

        final class Counter {
            var value = 0
        }
        let counter = Counter()
        StubURLProtocol.handler = { request in
            counter.value += 1
            let path = request.url?.path ?? ""
            if path == "/api/auth/refresh" {
                return stubJSON("""
                {"code":0,"message":"ok","data":{"accessToken":"\(renewedAccess)","refreshToken":"\(renewedRefresh)"}}
                """)
            }
            if path == "/api/home/overview" {
                if counter.value == 1 {
                    return stubJSON(#"{"code":401,"message":"令牌已过期","data":null}"#)
                }
                XCTAssertEqual(request.value(forHTTPHeaderField: "Authorization"), "Bearer \(renewedAccess)")
                return stubJSON(#"{"code":0,"message":"ok","data":{"title":"今日"}}"#)
            }
            XCTFail("未知路径: \(path)")
            return stubJSON(#"{"code":404,"message":"not found","data":null}"#)
        }

        let storage = MemorySessionStorage()
        storage.data = try JSONEncoder().encode(StoredSession(accessToken: initialAccess, refreshToken: makeTestToken(expOffset: 7200), user: nil))
        let http = makeStubHTTPClient()
        let session = SessionStore(http: http, storage: storage)
        session.bootstrap()
        let api = APIClient(http: http, session: session)

        struct Overview: Decodable { let title: String }
        let result: Overview = try await api.get("/home/overview")
        XCTAssertEqual(result.title, "今日")
        XCTAssertEqual(counter.value, 3)
    }

    @MainActor
    func testChangePasswordClearsMustChangeFlag() async throws {
        let initialAccess = makeTestToken(expOffset: 900)
        let newAccess = makeTestToken(expOffset: 3600)
        let newRefresh = makeTestToken(expOffset: 7200)
        let storage = MemorySessionStorage()
        let user = AuthUser(
            id: 3,
            username: "kid",
            nickname: "小宝",
            avatar: nil,
            role: "CHILD",
            familyId: 9,
            presenceStatus: nil,
            mustChangePassword: true,
            isOps: nil,
            permissions: nil,
            bookLevel: nil
        )
        storage.data = try JSONEncoder().encode(StoredSession(accessToken: initialAccess, refreshToken: "", user: user))

        StubURLProtocol.handler = { request in
            XCTAssertEqual(request.url?.path, "/api/profile/password")
            XCTAssertEqual(request.httpMethod, "PUT")
            return stubJSON("""
            {"code":0,"message":"ok","data":{
                "accessToken":"\(newAccess)",
                "refreshToken":"\(newRefresh)",
                "user":{"id":3,"username":"kid","nickname":"小宝","role":"CHILD","familyId":9,"mustChangePassword":false}
            }}
            """)
        }

        let session = SessionStore(http: makeStubHTTPClient(), storage: storage)
        session.bootstrap()
        XCTAssertEqual(session.state, .mustChangePassword)

        try await session.changePassword(oldPassword: "old123", newPassword: "new123")

        XCTAssertEqual(session.state, .authenticated)
        XCTAssertEqual(session.user?.mustChangePassword, false)
        XCTAssertEqual(session.accessToken, newAccess)
        XCTAssertEqual(session.refreshToken, newRefresh)
    }

    @MainActor
    func testChangePasswordWithoutUserInResponseClearsFlagLocally() async throws {
        let newAccess = makeTestToken(expOffset: 3600)
        let storage = MemorySessionStorage()
        let user = AuthUser(
            id: 4,
            username: "member",
            nickname: nil,
            avatar: nil,
            role: "MEMBER",
            familyId: 9,
            presenceStatus: nil,
            mustChangePassword: true,
            isOps: nil,
            permissions: nil,
            bookLevel: nil
        )
        storage.data = try JSONEncoder().encode(StoredSession(accessToken: makeTestToken(expOffset: 600), refreshToken: "", user: user))
        StubURLProtocol.handler = { _ in
            stubJSON("""
            {"code":0,"message":"ok","data":{"accessToken":"\(newAccess)","refreshToken":"\(makeTestToken(expOffset: 7200))"}}
            """)
        }

        let session = SessionStore(http: makeStubHTTPClient(), storage: storage)
        session.bootstrap()
        XCTAssertEqual(session.state, .mustChangePassword)

        try await session.changePassword(oldPassword: "old123", newPassword: "new123")

        XCTAssertEqual(session.state, .authenticated)
        XCTAssertEqual(session.user?.mustChangePassword, false)
        XCTAssertEqual(session.user?.id, 4)
    }

    @MainActor
    func testLogoutClearsLocalSessionAndNotifiesServer() async {
        let access = makeTestToken(expOffset: 3600)
        let refresh = makeTestToken(expOffset: 7200)
        final class Flag {
            var called = false
        }
        let flag = Flag()
        StubURLProtocol.handler = { request in
            if request.url?.path == "/api/auth/logout" {
                flag.called = true
                XCTAssertEqual(request.value(forHTTPHeaderField: "Authorization"), "Bearer \(access)")
                return stubJSON(#"{"code":0,"message":"ok","data":null}"#)
            }
            return stubJSON(#"{"code":404,"message":"not found","data":null}"#)
        }

        let storage = MemorySessionStorage()
        storage.data = try? JSONEncoder().encode(StoredSession(accessToken: access, refreshToken: refresh, user: nil))
        let session = SessionStore(http: makeStubHTTPClient(), storage: storage)
        session.bootstrap()
        XCTAssertEqual(session.state, .authenticated)

        await session.logout()

        XCTAssertEqual(session.state, .loggedOut)
        XCTAssertNil(storage.data)
        XCTAssertTrue(flag.called)
    }

    @MainActor
    func testBootstrapDropsSessionWhenBothTokensExpired() async {
        let storage = MemorySessionStorage()
        let stored = StoredSession(
            accessToken: makeTestToken(expOffset: -7200),
            refreshToken: makeTestToken(expOffset: -3600),
            user: nil
        )
        storage.data = try? JSONEncoder().encode(stored)
        let session = SessionStore(http: makeStubHTTPClient(), storage: storage)

        session.bootstrap()

        XCTAssertEqual(session.state, .loggedOut)
        XCTAssertNil(storage.data)
    }

    @MainActor
    func testBootstrapKeepsSessionWhenAccessExpiredButRefreshValid() async {
        let storage = MemorySessionStorage()
        let stored = StoredSession(
            accessToken: makeTestToken(expOffset: -600),
            refreshToken: makeTestToken(expOffset: 3600),
            user: nil
        )
        storage.data = try? JSONEncoder().encode(stored)
        let session = SessionStore(http: makeStubHTTPClient(), storage: storage)

        session.bootstrap()

        XCTAssertEqual(session.state, .authenticated)
        XCTAssertNotNil(storage.data)
    }
}
