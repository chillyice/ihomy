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
            XCTAssertTrue(item.waitForExistence(timeout: 20), name)
            // 部分露出的行也可能 isHittable。让点击中心远离顶部状态栏和底部手势区。
            let scroll = app.scrollViews.firstMatch
            let safeArea = scroll.frame.intersection(app.frame).insetBy(dx: 4, dy: 28)
            func centered() -> Bool {
                let frame = item.frame
                return safeArea.contains(CGPoint(x: frame.midX, y: frame.midY)) && item.isHittable
            }
            for _ in 0..<6 {
                if centered() { break }
                let up = item.frame.midY > safeArea.midY
                let start = scroll.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: up ? 0.7 : 0.3))
                let end = scroll.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: up ? 0.3 : 0.7))
                start.press(forDuration: 0.1, thenDragTo: end, withVelocity: .slow, thenHoldForDuration: 0.2)
            }
            XCTAssertTrue(centered(), name)
            item.tap()
            let selected = app.staticTexts["settings.selection"]
            XCTAssertTrue(selected.waitForExistence(timeout: 20), name)
            XCTAssertEqual(selected.label, name)
            let back = app.buttons["settings.back"]
            XCTAssertTrue(back.waitForExistence(timeout: 10), name)
            back.tap()
        }
        XCTAssertTrue(app.buttons["settings.open.family"].waitForExistence(timeout: 20))
    }
}
