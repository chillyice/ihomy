import Foundation
import XCTest
@testable import Ihomy

final class ClientParityTests: XCTestCase {
    private let origin = URL(string: "https://home.example")!

    @MainActor
    func testPhonePageTitlesAndNotificationRoute() {
        XCTAssertEqual(NativeRoute.notifications.mobileWebPath, "/notification")
        XCTAssertEqual(MobileNavigation.mobileHeaderTitle(for: .notifications), "通知")
        XCTAssertEqual(MobileNavigation.mobileHeaderTitle(forPath: "/notifications"), "通知")
        XCTAssertEqual(MobileNavigation.mobileHeaderTitle(for: .shareInbox), "分享到家庭")
        XCTAssertEqual(MobileNavigation.mobileHeaderTitle(forPath: "/health?tab=report"), "健康数据")
        XCTAssertEqual(MobileNavigation.mobileHeaderTitle(forPath: "/reset-password"), "设置新密码")
    }

    func testPasswordLengthMatchesUTF16Limits() {
        XCTAssertFalse(AuthInputRules.validNewPassword("     \t"))
        XCTAssertTrue(AuthInputRules.validNewPassword("🙂🙂🙂"))
        XCTAssertTrue(AuthInputRules.validNewPassword(String(repeating: "🙂", count: 15)))
        XCTAssertFalse(AuthInputRules.validNewPassword("a" + String(repeating: "🙂", count: 15)))
    }

    func testResetAcceptsOneTokenFromConfiguredOriginAndDistinguishesExpiry() {
        func token(_ text: String) -> String? { AuthInputRules.pastedResetToken(text, origin: origin) }
        XCTAssertEqual(token(" code_1 "), "code_1")
        XCTAssertEqual(token("https://home.example/reset-password?token=code_1"), "code_1")
        XCTAssertNil(token("https://home.example/reset-password?token=x&token=y"))
        XCTAssertNil(token("https://home.example:8443/reset-password?token=x"))
        XCTAssertNil(token("http://home.example/reset-password?token=x"))
        XCTAssertNil(token("https://other.example/reset-password?token=x"))
        XCTAssertNil(token("https://home.example/reset-password?token="))
        XCTAssertNil(token("https://home.example/login?token=x"))
        XCTAssertTrue(AuthInputRules.expiredResetLink(APIError.business(code: 1013, message: "invalid")))
        XCTAssertFalse(AuthInputRules.expiredResetLink(APIError.business(code: 401, message: "other")))
        XCTAssertFalse(AuthInputRules.expiredResetLink(APIError.transport("offline")))
    }

    func testPendingDeletionReceiptsAreScopedAndLateResultCannotClearNewRequest() throws {
        let suite = "ClientParityTests.\(UUID().uuidString)"
        let defaults = try XCTUnwrap(UserDefaults(suiteName: suite))
        defer { defaults.removePersistentDomain(forName: suite) }
        let receipts = PrivacyReceiptStore(defaults: defaults, origin: origin)
        let other = PrivacyReceiptStore(defaults: defaults, origin: URL(string: "https://other.example")!)
        let key = receipts.key(for: 1)
        receipts.write("previous", key: key)
        receipts.write("latest", key: key)
        receipts.remove(key, matching: "previous")
        XCTAssertEqual(receipts.read(receipts.latestKey), "latest")
        XCTAssertTrue(receipts.read(receipts.key(for: 2)).isEmpty)
        XCTAssertNil(other.latestKey)
        XCTAssertFalse(PrivacyReceiptStore.rejected(APIError.transport("offline")))
        XCTAssertFalse(PrivacyReceiptStore.rejected(APIError.http(status: 503, message: nil)))
        receipts.remove(key, matching: "latest")
        XCTAssertNil(receipts.latestKey)
    }

    func testSettingsAliasesAndAnchors() {
        XCTAssertEqual(SettingsPanelID.resolve("weather"), .content)
        XCTAssertEqual(SettingsPanelID.resolve("daily"), .content)
        for tab in ["theme", "display", "light", "screensaver"] {
            XCTAssertEqual(SettingsPanelID.resolve(tab), .appearance)
            XCTAssertEqual(SettingsPanelID.anchor(tab), tab)
        }
        XCTAssertEqual(SettingsPanelID.resolve("privacy"), .privacy)
        XCTAssertNil(SettingsPanelID.anchor("privacy"))
        XCTAssertNil(SettingsPanelID.resolve("unknown"))
    }

    func testResumeRoutesCarryBookAndEpisodeWithoutPendingGlobalState() {
        func entry(_ kind: String) -> MobileDoingEntry {
            MobileDoingEntry(kind: kind, targetId: "28", title: "", at: 1000, progress: nil,
                             episodeId: "19", episodeCode: nil, authorId: nil)
        }
        XCTAssertEqual(MobileLastDoingStore.route(for: entry("BOOK")), .libraryBook(28))
        XCTAssertEqual(MobileLastDoingStore.route(for: entry("CINEMA")), .cinemaDetail("28", episode: "19"))
        XCTAssertEqual(MobileLastDoingStore.route(for: entry("BLOG_READ")), .blogDetail("28"))
        XCTAssertEqual(MobileLastDoingStore.route(for: entry("DIARY")), .diaryEdit("28"))
    }

    func testWeatherCacheIsScopedAndUnexpectedTemperatureIsMissing() throws {
        let cache = WeatherBackgroundStore.cacheKey(scope: "1:2", origin: origin)
        XCTAssertNotEqual(cache, WeatherBackgroundStore.cacheKey(scope: "2:2", origin: origin))
        XCTAssertNotEqual(cache, WeatherBackgroundStore.cacheKey(scope: "1:1", origin: origin))
        let invalid = try JSONDecoder().decode(WeatherNow.self, from: Data(#"{"temp":"NaN"}"#.utf8))
        XCTAssertNil(invalid.temp)
        let now = try JSONDecoder().decode(WeatherNow.self, from: Data(#"{"temp":"-3.6"}"#.utf8))
        XCTAssertEqual(now.temp, -4)
        let request = SettingsWeatherRegionRequest(weatherCity: nil, weatherLat: nil, weatherLng: nil)
        let body = try JSONSerialization.jsonObject(with: JSONEncoder().encode(request)) as? [String: Any]
        for field in ["weatherCity", "weatherLat", "weatherLng"] { XCTAssertTrue(body?[field] is NSNull) }
    }

    func testLightingQuietRoutesAndLocalPreferences() {
        for path in ["/games/abc", "/cinema/18?ep=12", "/diary/book/1", "/tools/gba", "/tools/color", "/tools/color/?value=red", "/blog/2", "/kitchen/recipe/9"] {
            XCTAssertFalse(NativeLighting.visible(on: path), path)
        }
        for path in ["/", "/blog", "/weather", "/settings?tab=light", "/tools/unit", "/kitchen/recipe/new"] {
            XCTAssertTrue(NativeLighting.visible(on: path), path)
        }
        let prefs = SettingsLightPrefs(dictionary: ["lampIdleMinutes": 500, "lampBrightness": -10, "glassEnabled": false])
        XCTAssertEqual(prefs.lampIdleMinutes, 120)
        XCTAssertEqual(prefs.lampBrightness, 0)
        XCTAssertFalse(prefs.glassEnabled)
        XCTAssertEqual(SettingsLightPrefs(dictionary: prefs.dictionary), prefs)
    }

    func testLightingUsesLatestSlotUntilNextMidnight() throws {
        let json = #"{"timeline":[{"epochMillis":1000,"altitude":1},{"epochMillis":2000,"altitude":2}],"nextMidnight":{"epochMillis":4000}}"#
        let day = try JSONDecoder().decode(WeatherSunInfo.self, from: Data(json.utf8))
        XCTAssertEqual(day.lightingSlot(at: Date(timeIntervalSince1970: 1.99))?.altitude, 1)
        XCTAssertEqual(day.lightingSlot(at: Date(timeIntervalSince1970: 2))?.altitude, 2)
        XCTAssertNil(day.lightingSlot(at: Date(timeIntervalSince1970: 4)))
    }
}
