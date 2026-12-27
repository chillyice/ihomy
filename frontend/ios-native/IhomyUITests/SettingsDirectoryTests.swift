import XCTest

final class SettingsDirectoryTests: XCTestCase {
    @MainActor
    func testEveryEntryCanOpenAndReturn() {
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launchArguments += ["--test-settings-directory"]
        app.launch()
        let scroll = app.scrollViews.firstMatch
        XCTAssertTrue(scroll.waitForExistence(timeout: 20))
        let bounds = app.frame
        let safeArea = scroll.frame.intersection(bounds).insetBy(dx: 4, dy: 28)
        XCTAssertFalse(safeArea.isEmpty)
        for name in ["family", "pointsRule", "ai", "backup", "profile", "health", "privacy",
                     "content", "media", "storage", "appearance", "features", "capabilities", "client"] {
            let item = app.buttons["settings.open." + name].firstMatch
            XCTAssertTrue(item.waitForExistence(timeout: 20), name)
            // 同一次布局快照决定是否滚动和点击坐标，避免边缘处的按钮触发系统手势。
            var frame = item.frame
            for _ in 0..<6 {
                if safeArea.contains(CGPoint(x: frame.midX, y: frame.midY)) { break }
                let up = frame.midY > safeArea.midY
                let start = scroll.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: up ? 0.7 : 0.3))
                let end = scroll.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: up ? 0.3 : 0.7))
                start.press(forDuration: 0.1, thenDragTo: end, withVelocity: .slow, thenHoldForDuration: 0.2)
                frame = item.frame
            }
            XCTAssertFalse(frame.isEmpty, name)
            XCTAssertTrue(safeArea.contains(CGPoint(x: frame.midX, y: frame.midY)), name)
            app.coordinate(withNormalizedOffset: CGVector(
                dx: (frame.midX - bounds.minX) / bounds.width,
                dy: (frame.midY - bounds.minY) / bounds.height
            )).tap()
            let selected = app.staticTexts["settings.selection"]
            XCTAssertTrue(selected.waitForExistence(timeout: 20), name)
            XCTAssertEqual(selected.label, name)
            let back = app.buttons["settings.back"]
            XCTAssertTrue(back.waitForExistence(timeout: 10), name)
            back.tap()
            XCTAssertTrue(item.waitForExistence(timeout: 20), name)
            XCTAssertEqual(item.frame.midY, frame.midY, accuracy: 3, "返回目录后位置改变 " + name)
        }
        XCTAssertTrue(scroll.exists)
    }
}
