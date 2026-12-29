import Foundation
import SwiftUI
import UIKit
import XCTest
@testable import Ihomy

final class ThemeStoreTests: XCTestCase {
    @MainActor
    func testMobileTabSlots() {
        let defaults = ["home", "more", "capture", "album", "me"]
        let valid = defaults + ["plan", "blog"]
        XCTAssertEqual(MobileNavigation.defaultTabs, defaults)
        let legacy = ["home", "album", "capture", "plan", "me"]
        XCTAssertEqual(MobileNavigation.parseMobileTabs(#"["home","album","capture","plan","me"]"#), defaults)
        XCTAssertEqual(MobileNavigation.parseMobileTabs(MobileNavigation.serializeMobileTabs(legacy)), legacy)
        XCTAssertEqual(MobileNavigation.normalizeMobileTabs(legacy, validCodes: valid), legacy)
        XCTAssertEqual(MobileNavigation.normalizeMobileTabs(["album", "me", "more", "home", "capture"], validCodes: valid), ["home", "capture", "more", "album", "me"])
        XCTAssertEqual(
            MobileNavigation.normalizeMobileTabs(["blog", "album", "blog", "plan", "capture"], validCodes: valid),
            ["home", "album", "blog", "plan", "me"]
        )
    }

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

        store.setTheme(.guangchen)
        store.setMode(.dusk)

        let reloaded = ThemeStore(defaults: defaults)
        XCTAssertEqual(reloaded.theme, .guangchen)
        XCTAssertEqual(reloaded.mode, .dusk)
        XCTAssertFalse(reloaded.autoMode)
    }

    @MainActor
    func testNativeGlassAvailabilityAndPersistence() {
        let (defaults, suite) = makeDefaults()
        defer { defaults.removePersistentDomain(forName: suite) }
        defaults.set("liquid", forKey: "ihomy.theme")
        defaults.set("dusk", forKey: "ihomy.mode")
        defaults.set(false, forKey: "ihomy.autoMode")
        let store = ThemeStore(defaults: defaults)
        XCTAssertEqual(store.mode, .dusk)
        XCTAssertFalse(store.autoMode)
        XCTAssertEqual(IhomyThemeID.resolve("unknown"), .warm)
        XCTAssertEqual(IhomyThemeID.liquid.webTheme, .warm)
        XCTAssertEqual(IhomyThemeID.guangchen.webTheme, .guangchen)
        if #available(iOS 26.0, *) {
            XCTAssertEqual(IhomyThemeID.available, [.warm, .guangchen, .liquid])
            XCTAssertEqual(store.theme, .liquid)
            XCTAssertTrue(store.palette.isLiquid)
            store.setTheme(.warm)
            XCTAssertFalse(store.palette.isLiquid)
            store.setTheme(.liquid)
            XCTAssertEqual(ThemeStore(defaults: defaults).theme, .liquid)
        } else {
            XCTAssertEqual(IhomyThemeID.available, [.warm, .guangchen])
            XCTAssertEqual(store.theme, .warm)
            XCTAssertEqual(defaults.string(forKey: "ihomy.theme"), "warm")
            XCTAssertTrue(ThemePalettes.palette(for: .liquid, mode: .dusk).isWarmDusk)
            store.setTheme(.guangchen)
            store.setTheme(.liquid)
            XCTAssertEqual(store.theme, .guangchen)
            XCTAssertEqual(defaults.string(forKey: "ihomy.theme"), "guangchen")
        }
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

    @MainActor
    func testGlassBarKeepsTheSameInsetWithAndWithoutTransparency() throws {
        guard #available(iOS 26.0, *) else { throw XCTSkip("流动玻璃需要 iOS 26") }
        let (defaults, suite) = makeDefaults()
        defer { defaults.removePersistentDomain(forName: suite) }
        let theme = ThemeStore(defaults: defaults)
        theme.setTheme(.liquid)
        let env = AppEnvironment(http: makeStubHTTPClient(), storage: MemorySessionStorage(), theme: theme)
        let tabs = MobileNavigation.defaultTabs.map { code in
            ResolvedMobileTab(code: code, title: code, titleKey: nil, path: "", shellTab: nil)
        }
        for width: CGFloat in [320, 390, 744] {
            for glass in [true, false] {
                let bar = MobileTabBarView(items: tabs, activeCode: "home", capturing: !glass, pull: MobileMorePull(),
                                           onPick: { _ in }, onEdit: {})
                    .environment(env)
                    .environment(\.ihomyGlassEnabled, glass)
                    .environment(\.colorScheme, glass ? .light : .dark)
                let host = UIHostingController(rootView: bar)
                let size = host.sizeThatFits(in: CGSize(width: width, height: 200))
                XCTAssertEqual(size.width, width, accuracy: 1)
                XCTAssertEqual(size.height, MobileChromeMetrics.tabBarHeight, accuracy: 1)
            }
        }
    }

    func testPalettesExistForEveryThemeAndMode() {
        for theme in IhomyThemeID.available {
            for mode in IhomyMode.allCases {
                let palette = ThemePalettes.palette(for: theme, mode: mode)
                XCTAssertFalse(String(describing: palette.background).isEmpty)
                XCTAssertFalse(String(describing: palette.brand).isEmpty)
            }
        }
    }
}
