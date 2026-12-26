import XCTest

final class SettingsDirectoryTests: XCTestCase {
    @MainActor
    func testEveryEntryCanOpenAndReturn() {
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launchArguments += ["--test-settings-directory"]
        app.launch()
        for name in ["family", "pointsRule", "ai", "backup", "profile", "health", "privacy",
                     "content", "media", "storage", "appearance", "features", "capabilities", "client"] {
            let item = app.buttons["settings.open." + name]
            XCTAssertTrue(item.waitForExistence(timeout: 10), name)
            for _ in 0..<4 {
                if item.isHittable { break }
                app.scrollViews.firstMatch.swipeUp()
            }
            XCTAssertTrue(item.isHittable, name)
            item.tap()
            let selected = app.staticTexts["settings.selection"]
            XCTAssertTrue(selected.waitForExistence(timeout: 5), name)
            XCTAssertEqual(selected.label, name)
            app.buttons["settings.back"].tap()
        }
        XCTAssertTrue(app.buttons["settings.open.family"].waitForExistence(timeout: 5))
    }
}
