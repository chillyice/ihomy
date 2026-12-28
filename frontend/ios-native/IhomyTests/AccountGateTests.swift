import XCTest
@testable import Ihomy

final class AccountGateTests: XCTestCase {
    func testSharedInboxCannotMoveAcrossHouseholdsOrAccounts() {
        let item = ["accountScope": "30:10"]
        XCTAssertTrue(IhomyShareStore.belongs(item, to: "30:10"))
        XCTAssertFalse(IhomyShareStore.belongs(item, to: "31:10"))
        XCTAssertFalse(IhomyShareStore.belongs(item, to: "30:11"))
        XCTAssertFalse(IhomyShareStore.belongs(item, to: ""))
        XCTAssertFalse(IhomyShareStore.belongs([:], to: "30:10"))
        XCTAssertTrue(IhomyShareStore.belongs(["accountScope": ""], to: ""))
    }

    func testAgreementFollowsSelectedAppLanguage() throws {
        let json = #"{"agreement":{"version":"1","edition":"test","sections":{"zh-CN":[{"title":"正文"}],"en":[{"title":"Terms"}]}}}"#
        let policy = try JSONDecoder().decode(AuthStorePolicy.self, from: Data(json.utf8))
        XCTAssertEqual(AuthPolicyValidator.sections(policy, locale: "zh-CN").first?.title, "正文")
        XCTAssertEqual(AuthPolicyValidator.sections(policy, locale: "en").first?.title, "Terms")
    }

    @MainActor private func makeEnvironment() async throws -> AppEnvironment {
        let env = AppEnvironment(http: makeStubHTTPClient(), storage: MemorySessionStorage())
        let token = makeTestToken(expOffset: 7200)
        StubURLProtocol.handler = { _ in
            stubJSON(#"{"code":0,"data":{"accessToken":"\#(token)","user":{"id":1,"familyId":7}}}"#)
        }
        try await env.session.login(email: "review@example.invalid", password: "fixture",
                                    captchaId: "test", captchaCode: "1234")
        return env
    }

    private static func response(_ version: String, _ accepted: Bool, user: Int = 1) -> StubURLProtocol.Stub {
        let body = #"[{"title":"测试","paragraphs":["正文"]}]"#
        let doc = #"{"version":"\#(version)","edition":"1","sections":{"zh-CN":\#(body),"en":\#(body)}}"#
        return stubJSON(#"{"code":0,"data":{"userId":\#(user),"accepted":\#(accepted),"policy":{"agreement":\#(doc)}}}"#)
    }

    @MainActor
    func testNetworkFailureDuringRefreshResumesAtRequiredAgreement() async throws {
        defer { StubURLProtocol.handler = nil }
        let env = AppEnvironment(http: makeStubHTTPClient(), storage: MemorySessionStorage())
        let old = makeTestToken(expOffset: -600)
        let refresh = makeTestToken(expOffset: 7200)
        StubURLProtocol.handler = { _ in
            stubJSON(#"{"code":0,"data":{"accessToken":"\#(old)","refreshToken":"\#(refresh)","user":{"id":1,"familyId":7}}}"#)
        }
        try await env.session.login(email: "review@example.invalid", password: "fixture",
                                    captchaId: "test", captchaCode: "1234")
        let gate = env.session.accountGate
        StubURLProtocol.handler = { request in
            XCTAssertEqual(request.url?.path, "/api/auth/refresh")
            throw URLError(.timedOut)
        }
        await gate.reload(in: env, allowOffline: true)
        XCTAssertEqual(gate.phase, .offline)
        XCTAssertTrue(env.session.isLoggedIn)
        let next = makeTestToken(expOffset: 1800)
        StubURLProtocol.handler = { request in
            if request.url?.path == "/api/auth/refresh" {
                return stubJSON(#"{"code":0,"data":{"accessToken":"\#(next)"}}"#)
            }
            return Self.response("new", false)
        }
        await gate.reload(in: env, allowOffline: true)
        XCTAssertEqual(gate.phase, .review)
        StubURLProtocol.handler = { _ in throw URLError(.notConnectedToInternet) }
        await gate.reload(in: env, allowOffline: true)
        XCTAssertEqual(gate.phase, .failed)
    }

    @MainActor
    func testInvalidPolicyOrWrongAccountNeverUnlocks() async throws {
        defer { StubURLProtocol.handler = nil }
        let env = try await makeEnvironment()
        let gate = env.session.accountGate
        StubURLProtocol.handler = { _ in Self.response("a", true, user: 2) }
        await gate.reload(in: env)
        XCTAssertEqual(gate.phase, .failed)
        StubURLProtocol.handler = { _ in Self.response("", true) }
        await gate.reload(in: env)
        XCTAssertEqual(gate.phase, .failed)
        XCTAssertNil(gate.policy)
    }

    @MainActor
    func testVersionChangeRequiresExplicitNewConsent() async throws {
        defer { StubURLProtocol.handler = nil }
        let env = try await makeEnvironment()
        let gate = env.session.accountGate
        StubURLProtocol.handler = { _ in Self.response("a", false) }
        await gate.reload(in: env)
        XCTAssertEqual(gate.phase, .review)
        StubURLProtocol.handler = { _ in
            XCTFail("未勾选或版本不一致时不应提交")
            throw URLError(.badURL)
        }
        await gate.accept(in: env, checked: false, version: "a")
        await gate.accept(in: env, checked: true, version: "b")
        StubURLProtocol.handler = { request in
            XCTAssertEqual(request.url?.path, "/api/store/agreement")
            return request.httpMethod == "POST" ? stubJSON(#"{"code":409}"#) : Self.response("b", false)
        }
        await gate.accept(in: env, checked: true, version: "a")
        XCTAssertEqual(gate.phase, .review)
        XCTAssertEqual(gate.policy?.agreement?.version, "b")
        StubURLProtocol.handler = { request in
            XCTAssertEqual(request.httpMethod, "POST")
            return stubJSON(#"{"code":0}"#)
        }
        await gate.accept(in: env, checked: true, version: "b")
        XCTAssertEqual(gate.phase, .ready)
        env.session.clearLocalSession()
        XCTAssertEqual(gate.phase, .checking)
        XCTAssertNil(gate.policy)
    }

    @MainActor
    func testBoundariesDistinguishReviewAndRestrictedAccount() async throws {
        defer { StubURLProtocol.handler = nil }
        let env = try await makeEnvironment()
        let gate = env.session.accountGate
        StubURLProtocol.handler = { _ in Self.response("a", true) }
        await gate.reload(in: env)
        XCTAssertEqual(gate.phase, .ready)
        StubURLProtocol.handler = { _ in stubJSON(#"{"code":40322}"#, status: 403) }
        let _: EmptyData? = try? await env.api.get("/auth/me")
        XCTAssertEqual(gate.phase, .checking)
        XCTAssertTrue(gate.requested)
        StubURLProtocol.handler = { _ in stubJSON(#"{"code":40321}"#, status: 403) }
        let _: EmptyData? = try? await env.api.get("/auth/me")
        XCTAssertEqual(gate.phase, .restricted)
        StubURLProtocol.handler = { _ in Self.response("a", true) }
        await gate.reload(in: env)
        XCTAssertEqual(gate.phase, .ready)
    }
}
