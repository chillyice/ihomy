import Foundation
import XCTest
@testable import Ihomy

final class WallpaperLayoutTests: XCTestCase {
    func testWallpaperGlassPreferenceIsIndependentAndUsesAvailableThemes() {
        let suite = "ihomy.tests.wallpaper.\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suite)!
        defer { defaults.removePersistentDomain(forName: suite) }
        defaults.set("guangchen", forKey: "ihomy.theme")
        WpThemePref(theme: "liquid", mode: "dusk", autoMode: false).save(defaults: defaults)
        let pref = WpThemePref.load(defaults: defaults)
        XCTAssertEqual(pref.theme, IhomyThemeID.resolve("liquid").rawValue)
        XCTAssertEqual(pref.mode, "dusk")
        XCTAssertFalse(pref.autoMode)
        XCTAssertEqual(defaults.string(forKey: "ihomy.theme"), "guangchen")
        let raw = defaults.string(forKey: wpThemeKey) ?? ""
        let persisted = try? JSONDecoder().decode(WpThemePref.self, from: Data(raw.utf8))
        XCTAssertEqual(persisted?.theme, pref.theme)
    }

    func testPortraitWidgetsLeaveSpaceForClockAndControls() {
        for size in [
            CGSize(width: 320, height: 568), CGSize(width: 375, height: 667),
            CGSize(width: 390, height: 844), CGSize(width: 430, height: 932),
            CGSize(width: 744, height: 1133)
        ] {
            let layout = WallpaperLayout(size: size)
            let limit = layout.listLimit ?? 0
            let halfPhoto = (layout.photoWidth * 0.75 + 48) / 2
            XCTAssertTrue(layout.portrait)
            XCTAssertGreaterThanOrEqual(limit, 84)
            XCTAssertLessThanOrEqual(layout.top + limit, layout.photoCenterY - halfPhoto)
            XCTAssertLessThanOrEqual(layout.photoCenterY + halfPhoto, size.height - layout.bottom - limit)
            XCTAssertGreaterThanOrEqual(layout.bottom, size.height <= 710 ? 142 : 170)
            XCTAssertGreaterThanOrEqual(layout.top - layout.controlsTop, 48)
        }
    }

    func testLandscapeAndRotationConstrainTheWholeWidget() {
        let layout = WallpaperLayout(size: CGSize(width: 1180, height: 820))
        XCTAssertFalse(layout.portrait)
        XCTAssertNil(layout.listLimit)
        XCTAssertEqual(layout.photoWidth, 401.2, accuracy: 0.01)
        let wide = WallpaperLayout(size: CGSize(width: 1440, height: 900))
        XCTAssertEqual(wide.photoWidth, 540, accuracy: 0.01)
        let card = CGSize(width: 264, height: 104)
        XCTAssertEqual(layout.bounded(CGPoint(x: -10, y: 1200), widget: card), CGPoint(x: 0, y: 716))
        XCTAssertEqual(layout.bounded(CGPoint(x: 1150, y: -7), widget: card), CGPoint(x: 916, y: 0))
    }
}
