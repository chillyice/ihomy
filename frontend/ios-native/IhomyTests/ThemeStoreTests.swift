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
    func testSolarModeUsesHomeTimeAndKeepsLastModeOffline() {
        let (defaults, suite) = makeDefaults()
        defer { defaults.removePersistentDomain(forName: suite) }
        let store = ThemeStore(defaults: defaults)
        let midnight = Date(timeIntervalSince1970: 0)
        store.refreshAutoMode(now: midnight)
        XCTAssertEqual(store.mode, .dawn)

        let night = HomeSunDay.Slot(altitude: -2, azimuth: 0)
        let day = HomeSunDay.Slot(altitude: 2, azimuth: 0)
        let sun = HomeSunDay(date: "1970-01-01", timezone: "UTC", slots: [day],
                             timeline: [night, day], nextMidnight: night)
        XCTAssertEqual(sun.mode(at: midnight), .dusk)
        XCTAssertEqual(sun.mode(at: midnight.addingTimeInterval(150)), .dawn)
        XCTAssertNil(sun.mode(at: midnight.addingTimeInterval(86400)))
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
