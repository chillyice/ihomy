import Foundation
import XCTest
@testable import Ihomy

final class ThemeStoreTests: XCTestCase {
    private func makeDefaults() -> (defaults: UserDefaults, suite: String) {
        let suite = "ihomy.tests.theme.\(UUID().uuidString)"
        return (UserDefaults(suiteName: suite)!, suite)
    }

    @MainActor
    func testDefaultsAndPersistence() async {
        let (defaults, suite) = makeDefaults()
        defer { defaults.removePersistentDomain(forName: suite) }

        let store = ThemeStore(defaults: defaults)
        XCTAssertEqual(store.theme, .warm)
        XCTAssertEqual(store.mode, .dawn)
        XCTAssertTrue(store.autoMode)

        store.setTheme(.liquid)
        store.setMode(.dusk)

        let reloaded = ThemeStore(defaults: defaults)
        XCTAssertEqual(reloaded.theme, .liquid)
        XCTAssertEqual(reloaded.mode, .dusk)
        XCTAssertFalse(reloaded.autoMode)
    }

    @MainActor
    func testAutoModeSwitchesByDaylightHours() async {
        let (defaults, suite) = makeDefaults()
        defer { defaults.removePersistentDomain(forName: suite) }

        let store = ThemeStore(defaults: defaults)
        store.autoMode = true

        var components = DateComponents()
        components.year = 2026
        components.month = 6
        components.day = 1
        components.hour = 10
        if let morning = Calendar.current.date(from: components) {
            store.refreshAutoMode(now: morning)
            XCTAssertEqual(store.mode, .dawn)
        } else {
            XCTFail("无法构造上午时间")
        }

        components.hour = 23
        if let night = Calendar.current.date(from: components) {
            store.refreshAutoMode(now: night)
            XCTAssertEqual(store.mode, .dusk)
        } else {
            XCTFail("无法构造夜间时间")
        }
    }

    func testPalettesExistForEveryThemeAndMode() {
        for theme in IhomyThemeID.allCases {
            for mode in IhomyMode.allCases {
                let palette = ThemePalettes.palette(for: theme, mode: mode)
                XCTAssertFalse(String(describing: palette.background).isEmpty)
                XCTAssertFalse(String(describing: palette.brand).isEmpty)
            }
        }
    }
}
