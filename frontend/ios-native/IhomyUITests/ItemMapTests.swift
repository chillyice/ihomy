import XCTest

final class ItemMapTests: XCTestCase {
    @MainActor
    func testViewportMinimapAndEditingStayReachable() throws {
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launchArguments += ["--test-item-map"]
        app.launch()
        let reset = app.buttons["显示完整户型"]
        XCTAssertTrue(reset.waitForExistence(timeout: 20))
        let edit = app.buttons["item.floor.edit"]
        let handle = app.descendants(matching: .any)["item.minimap.toggle"].firstMatch
        let map = app.descendants(matching: .any)["item.minimap.map"].firstMatch
        XCTAssertTrue(edit.waitForExistence(timeout: 5))
        XCTAssertTrue(handle.waitForExistence(timeout: 5))
        XCTAssertTrue(map.waitForExistence(timeout: 5))
        XCTAssertTrue(edit.isHittable)
        XCTAssertGreaterThanOrEqual(edit.frame.height, 44)
        XCTAssertFalse(map.frame.intersects(edit.frame))
        XCTAssertFalse(handle.frame.intersects(reset.frame))
        XCTAssertGreaterThan(handle.frame.midX, app.frame.midX)

        let fitted = try XCTUnwrap(reset.value as? String)
        app.buttons["放大户型图"].tap()
        XCTAssertNotEqual(reset.value as? String, fitted)
        map.tap()
        app.buttons["缩小户型图"].tap()
        reset.tap()
        XCTAssertEqual(reset.value as? String, fitted)

        handle.tap()
        XCTAssertFalse(map.exists)
        handle.tap()
        XCTAssertTrue(map.waitForExistence(timeout: 5))
        let top = handle.frame.minY
        let start = handle.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5))
        let target = start.withOffset(CGVector(dx: -35, dy: 86))
        start.press(forDuration: 0.15, thenDragTo: target)
        XCTAssertGreaterThan(handle.frame.minY, top + 20)
        XCTAssertTrue(map.exists)

        edit.tap()
        let sheet = app.buttons["item.floor.closeTools"]
        if sheet.waitForExistence(timeout: 3) { sheet.tap() }
        let done = app.buttons["item.floor.done"]
        XCTAssertTrue(done.waitForExistence(timeout: 5))
        XCTAssertGreaterThanOrEqual(done.frame.height, 44)
        XCTAssertTrue(app.buttons["撤销编辑"].exists)
        done.tap()
        XCTAssertTrue(edit.waitForExistence(timeout: 5))
    }
}
