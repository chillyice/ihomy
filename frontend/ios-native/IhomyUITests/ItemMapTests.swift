import XCTest

final class ItemMapTests: XCTestCase {
    @MainActor
    func testNotchAreaUnitsAndRotationKeepTheUnsavedRoom() {
        continueAfterFailure = false
        let device = XCUIDevice.shared
        let initial = device.orientation
        defer { device.orientation = initial }
        device.orientation = .portrait
        let app = XCUIApplication()
        app.launchArguments += ["--test-item-map"]
        app.launch()
        let edit = app.buttons["item.floor.edit"]
        XCTAssertTrue(edit.waitForExistence(timeout: 20))
        edit.tap()
        let tools = app.buttons["item.floor.closeTools"]
        if tools.waitForExistence(timeout: 3) { tools.tap() }
        let sizes = app.buttons["按尺寸"]
        XCTAssertTrue(sizes.waitForExistence(timeout: 5))
        sizes.tap()
        let shape = app.segmentedControls["item.template.shape"]
        XCTAssertTrue(shape.waitForExistence(timeout: 5))
        shape.buttons.element(boundBy: 1).tap()
        let area = app.staticTexts["item.template.area"]
        XCTAssertTrue(area.waitForExistence(timeout: 4))
        XCTAssertTrue(area.label.contains("10.50"))
        let units = app.segmentedControls["item.template.unit"]
        units.buttons.element(boundBy: 1).tap()
        let width = app.textFields["外宽"]
        XCTAssertEqual(width.value as? String, "400")
        let corners = app.segmentedControls["item.template.corner"]
        for index in 0..<4 {
            let option = corners.buttons.element(boundBy: index)
            if !option.isHittable { app.swipeUp() }
            option.tap()
            XCTAssertTrue(option.isSelected)
            XCTAssertTrue(area.label.contains("10.50"))
        }
        device.orientation = .landscapeLeft
        XCTAssertTrue(width.waitForExistence(timeout: 5))
        XCTAssertEqual(width.value as? String, "400")
        XCTAssertTrue(corners.buttons.element(boundBy: 3).isSelected)
        XCTAssertTrue(area.label.contains("10.50"))
        app.buttons["取消"].firstMatch.tap()
        XCTAssertTrue(app.buttons["item.floor.done"].waitForExistence(timeout: 5))
    }

    @MainActor
    func testPortraitSearchAndFurnitureDirectory() {
        continueAfterFailure = false
        let device = XCUIDevice.shared
        let initial = device.orientation
        defer { device.orientation = initial }
        device.orientation = .portrait
        let app = XCUIApplication()
        app.launchArguments += ["--test-item-map"]
        app.launch()
        let list = app.buttons["列表"].firstMatch
        XCTAssertTrue(list.waitForExistence(timeout: 20))
        let search = app.textFields["搜物品名、别名或位置"]
        XCTAssertTrue(search.waitForExistence(timeout: 5))
        XCTAssertGreaterThan(search.frame.width, 120)
        XCTAssertGreaterThanOrEqual(list.frame.height, 44)
        list.tap()
        let cabinets = app.buttons["家具"].firstMatch
        XCTAssertTrue(cabinets.waitForExistence(timeout: 5))
        cabinets.tap()
        XCTAssertTrue(app.staticTexts["测试餐柜"].waitForExistence(timeout: 5))
        let location = NSPredicate(format: "label CONTAINS %@", "测试住宅 › 1F › 厨房")
        XCTAssertTrue(app.staticTexts.matching(location).firstMatch.exists)
        let edit = app.buttons["编辑家具"].firstMatch
        XCTAssertTrue(edit.isHittable)
        XCTAssertGreaterThanOrEqual(edit.frame.height, 44)
        app.buttons["完成"].firstMatch.tap()
        XCTAssertTrue(search.waitForExistence(timeout: 5))
    }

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
