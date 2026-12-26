import XCTest
@testable import Ihomy

final class WarmPreferenceTests: XCTestCase {
    @MainActor
    func testPrefKeysIncludeBothAccountAndInstance() {
        let first = WarmPrefSync.localKey("bg", userID: 1)
        XCTAssertNotEqual(first, WarmPrefSync.localKey("bg", userID: 2))
        XCTAssertNotEqual(first, WarmPrefSync.localKey("bg", userID: nil))
        XCTAssertNotEqual(first, WarmPrefSync.localKey("bg", userID: 1, origin: URL(string: "https://example.invalid")!))
    }

    @MainActor
    func testOldTimerCannotUploadOrRestoreAnotherAccountLayout() async throws {
        let domain = "ihomy.pref.test." + UUID().uuidString
        let defaults = try XCTUnwrap(UserDefaults(suiteName: domain))
        defer {
            defaults.removePersistentDomain(forName: domain)
            StubURLProtocol.handler = nil
        }
        let env = AppEnvironment(http: makeStubHTTPClient(), storage: MemorySessionStorage())
        let sync = WarmPrefSync(defaults: defaults)
        let token = makeTestToken(expOffset: 7200)
        @MainActor func login(_ id: Int) throws {
            let json = #"{"accessToken":"\#(token)","user":{"id":\#(id),"familyId":42}}"#
            env.session.applySessionResponse(try JSONDecoder().decode(TokenResponse.self, from: Data(json.utf8)))
        }
        StubURLProtocol.handler = { _ in
            XCTFail("不应把旧账号的本机偏好转交给新账号")
            throw URLError(.badURL)
        }
        defaults.set("legacy", forKey: "layout")
        try login(1)
        sync.environment = env
        XCTAssertNil(sync.readPref("layout"))
        sync.writePref(localKey: "layout", serverKey: "home.warm.v1", value: "first")
        XCTAssertEqual(sync.readPref("layout"), "first")
        try login(2)
        sync.flushPref()
        sync.environment = env
        XCTAssertNil(sync.readPref("layout"))
        try await Task.sleep(for: .milliseconds(500))
        XCTAssertNil(sync.readPref("layout"))
        try login(1)
        sync.environment = env
        XCTAssertEqual(sync.readPref("layout"), "first")
    }

    func testWarmBackgroundUsesWebPresetsAndOpacityLimits() {
        let linen = SettingsWarmBg(rawString: nil)
        XCTAssertEqual(linen.image.preset, "linen")
        XCTAssertEqual(linen.image.opacity, 60)
        let custom = SettingsWarmBg(rawString: #"{"pick":"upload","url":"/files/paper.png","opacity":130}"#)
        XCTAssertEqual(custom.image.opacity, 100)
        XCTAssertEqual(custom, SettingsWarmBg(rawString: custom.jsonString))
        let invalid = SettingsWarmBg(rawString: #"{"url":"data:image/png,invalid","preset":"?","opacity":0}"#)
        XCTAssertEqual(invalid.image.url, "")
        XCTAssertEqual(invalid.image.preset, "linen")
        XCTAssertEqual(invalid.image.opacity, 20)
    }
}
