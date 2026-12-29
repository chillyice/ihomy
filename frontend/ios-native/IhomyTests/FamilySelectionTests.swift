import Foundation
import XCTest
@testable import Ihomy

final class FamilySelectionTests: XCTestCase {
    private func family(_ code: String, id: Int = 7) throws -> FamilyInfo {
        let json = #"{"id":\#(id),"circleEnabled":1,"sharePolicy":"\#(code)","weatherCity":"杭州","weatherLat":30.25,"weatherLng":120.17}"#
        return try JSONDecoder().decode(FamilyInfo.self, from: Data(json.utf8))
    }

    func testPolicyLabelsMatchChoices() {
        XCTAssertEqual(CircleCatalog.policies.map(\.code), ["SELF_ONLY", "OWNER_ONLY", "OFF"])
        for option in CircleCatalog.policies {
            XCTAssertEqual(CircleCatalog.policyLabel(option.code.lowercased()), option.label)
        }
        XCTAssertTrue(CircleCatalog.policyLabel("SELF_ONLY").contains("自己的内容"))
        XCTAssertTrue(CircleCatalog.policyLabel("OWNER_ONLY").contains("家长还可分享其他家人的内容"))
        XCTAssertEqual(CircleCatalog.policy(nil).code, "SELF_ONLY")
    }

    @MainActor
    func testPolicyRetainsConfirmedSelectionOnFailureAndCanSwitchBack() async throws {
        let store = CirclePolicyStore()
        let initial = try family("SELF_ONLY")
        let other = try family("OWNER_ONLY")
        store.receive(initial, generation: 1, revision: store.revision)
        do {
            _ = try await store.save(code: "OFF", generation: 1) { _ in throw URLError(.notConnectedToInternet) }
            XCTFail("离线时应提示保存失败")
        } catch let error as URLError {
            XCTAssertEqual(error.code, .notConnectedToInternet)
        }
        XCTAssertFalse(store.saving)
        XCTAssertEqual(store.current(for: 1)?.sharePolicy, "SELF_ONLY")
        let oldRead = store.revision
        let saved = try await store.save(code: "OWNER_ONLY", generation: 1) { request in
            XCTAssertEqual(request.sharePolicy, "OWNER_ONLY")
            XCTAssertNil(request.circleEnabled)
            XCTAssertEqual(request.weatherCity, "杭州")
            XCTAssertEqual(request.weatherLat, 30.25)
            XCTAssertEqual(request.weatherLng, 120.17)
            let competing = try await store.save(enabled: false, generation: 1) { _ in
                XCTFail("不能同时提交开关和策略")
                return initial
            }
            XCTAssertFalse(competing)
            return other
        }
        XCTAssertTrue(saved)
        store.receive(initial, generation: 1, revision: oldRead)
        XCTAssertEqual(store.current(for: 1)?.sharePolicy, "OWNER_ONLY")
        let returned = try await store.save(code: "SELF_ONLY", generation: 1) { _ in initial }
        XCTAssertTrue(returned)
        XCTAssertEqual(store.current(for: 1)?.sharePolicy, "SELF_ONLY")
        XCTAssertNil(store.current(for: 2))
    }

    @MainActor
    func testOldFamilyCannotReplaceNewPolicy() async throws {
        let store = CirclePolicyStore()
        let previous = try family("SELF_ONLY")
        let next = try family("OFF", id: 8)
        store.receive(previous, generation: 1, revision: store.revision)
        let saved = try await store.save(enabled: false, generation: 1) { request in
            XCTAssertEqual(request.circleEnabled, 0)
            XCTAssertNil(request.sharePolicy)
            store.receive(next, generation: 2, revision: store.revision)
            return previous
        }
        XCTAssertFalse(saved)
        XCTAssertEqual(store.current(for: 2)?.id, 8)
        XCTAssertEqual(store.current(for: 2)?.sharePolicy, "OFF")
        XCTAssertFalse(store.saving)
    }

    func testPrimaryAndFallbackSelectionsUseLatestPair() throws {
        let json = #"{"featureCode":"CHAT","modelId":1,"fallbackModelId":2}"#
        let initial = try JSONDecoder().decode(SettingsAiFeature.self, from: Data(json.utf8))
        let changed = initial.selecting(.primary(3)).selecting(.fallback(4)).selecting(.primary(1))
        XCTAssertEqual(changed.modelId, 1)
        XCTAssertEqual(changed.fallbackModelId, 4)
        XCTAssertNil(changed.selecting(.primary(4)).fallbackModelId)
        XCTAssertEqual(changed.selecting(.fallback(1)).fallbackModelId, 4)
        XCTAssertNil(changed.selecting(.fallback(nil)).fallbackModelId)
    }

    @MainActor
    func testFamilySwitchAcceptsOnlyOneRequestAtATime() async throws {
        defer { StubURLProtocol.handler = nil }
        let env = AppEnvironment(http: makeStubHTTPClient(), storage: MemorySessionStorage())
        let token = makeTestToken(expOffset: 7200)
        let initial = #"{"accessToken":"\#(token)","user":{"id":1,"familyId":7}}"#
        env.session.applySessionResponse(try JSONDecoder().decode(TokenResponse.self, from: Data(initial.utf8)))
        let started = expectation(description: "第一个家庭切换已发出")
        started.assertForOverFulfill = true
        let release = DispatchSemaphore(value: 0)
        StubURLProtocol.handler = { request in
            XCTAssertEqual(request.url?.path, "/api/auth/family/switch")
            started.fulfill()
            _ = release.wait(timeout: .now() + 5)
            return stubJSON(#"{"code":0,"data":{"accessToken":"\#(token)","user":{"id":1,"familyId":8}}}"#)
        }
        let first = Task { try await env.switchFamily(to: 8, setDefault: false) }
        await fulfillment(of: [started], timeout: 3)
        XCTAssertEqual(env.switchingFamilyId, 8)
        let ignored = try await env.switchFamily(to: 9, setDefault: false)
        release.signal()
        let switched = try await first.value
        XCTAssertFalse(ignored)
        XCTAssertTrue(switched)
        XCTAssertNil(env.switchingFamilyId)
        XCTAssertEqual(env.session.user?.familyId, 8)
    }
}
