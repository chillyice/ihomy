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

    @MainActor
    func testSceneFinderKeepsTheManualPointOnReturn() {
        sceneFinder(forceFallback: false)
    }

    @MainActor
    func testSceneFinderWhenGraphicsAreUnavailable() {
        sceneFinder(forceFallback: true)
    }

    @MainActor
    private func sceneFinder(forceFallback: Bool) {
        continueAfterFailure = false
        let device = XCUIDevice.shared
        let initial = device.orientation
        defer { device.orientation = initial }
        device.orientation = .portrait

        let app = XCUIApplication()
        app.launchArguments += ["--test-item-map", "--sample-item-scene"]
        if forceFallback { app.launchArguments.append("--test-scene-fault") }
        app.launch()

        let scene = app.buttons["实景 3D"].firstMatch
        XCTAssertTrue(scene.waitForExistence(timeout: 30))
        XCTAssertTrue(scene.isHittable)
        scene.tap()
        let find = app.buttons["本层寻物"].firstMatch
        XCTAssertTrue(find.waitForExistence(timeout: 12))
        let retry = app.buttons["item.scene.retry"].firstMatch
        let canvas = app.descendants(matching: .any).matching(identifier: "item.scene.sketch").firstMatch
        if forceFallback {
            XCTAssertTrue(retry.waitForExistence(timeout: 8))
            XCTAssertTrue(canvas.waitForExistence(timeout: 5))
        }
        let lock = app.buttons["锁定视角"].firstMatch
        XCTAssertTrue(lock.isHittable)
        XCTAssertGreaterThanOrEqual(lock.frame.height, 44)
        lock.tap()
        let unlock = app.buttons["解锁视角"].firstMatch
        XCTAssertTrue(unlock.waitForExistence(timeout: 12))
        XCTAssertFalse(app.buttons["复位"].firstMatch.exists)
        let start = app.coordinate(withNormalizedOffset: CGVector(dx: 0.36, dy: 0.52))
        if forceFallback {
            let before = canvas.value as? String
            XCTAssertNotNil(before)
            start.press(forDuration: 0.1, thenDragTo: start.withOffset(CGVector(dx: 88, dy: -32)))
            XCTAssertEqual(canvas.value as? String, before)
        }
        unlock.tap()
        app.buttons["夜景"].firstMatch.tap()
        XCTAssertTrue(app.buttons["日景"].firstMatch.waitForExistence(timeout: 5))

        let before = forceFallback ? (canvas.value as? String) : nil
        start.press(forDuration: 0.1, thenDragTo: start.withOffset(CGVector(dx: 88, dy: -32)))
        if forceFallback {
            XCTAssertNotEqual(canvas.value as? String, before)
            retry.tap()
            XCTAssertTrue(retry.waitForExistence(timeout: 8))
            XCTAssertTrue(app.buttons["日景"].firstMatch.exists)
        }
        print("ItemScene fallback requested=\(forceFallback) shown=\(retry.exists)")
        find.tap()
        let key = app.buttons["item.scene.result.19"].firstMatch
        XCTAssertTrue(key.waitForExistence(timeout: 15))
        XCTAssertTrue(key.label.contains("备用钥匙"))
        XCTAssertTrue(key.label.contains("测试餐柜"))
        XCTAssertTrue(key.isHittable)
        // 点击两行文案右侧的留白，整行均应选中，并实际关闭寻物面板。
        key.coordinate(withNormalizedOffset: CGVector(dx: 0.9, dy: 0.5)).tap()
        let closed = XCTNSPredicateExpectation(predicate: NSPredicate(format: "exists == false"), object: key)
        XCTAssertEqual(XCTWaiter.wait(for: [closed], timeout: 15), .completed, "选择物品后应回到实景")

        let path = "备用钥匙 › 厨房 › 测试餐柜 › 第二格 › 手动标点"
        let detail = app.staticTexts["item.scene.location"].firstMatch
        XCTAssertTrue(detail.waitForExistence(timeout: 15))
        XCTAssertEqual(detail.label, path)
        XCTAssertTrue(app.buttons["清除定位"].firstMatch.exists)
        XCTAssertFalse(app.buttons["设备标记"].firstMatch.exists)
        XCTAssertFalse(app.buttons["关联设备"].firstMatch.exists)
        XCTAssertTrue(app.buttons["锁定视角"].firstMatch.isHittable)
        if forceFallback { XCTAssertTrue(canvas.exists) }
        let snapshot = app.screenshot()
        #if targetEnvironment(simulator)
        // 仅留上述固定样本。文件写入 UI 测试进程的缓存，不读取应用沙箱或用户资料。
        let filename = forceFallback ? "item-scene-fallback.png" : "item-scene-automatic.png"
        if let cache = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask).first {
            XCTAssertNoThrow(try snapshot.pngRepresentation.write(to: cache.appendingPathComponent(filename), options: .atomic))
        }
        #endif
        let evidence = XCTAttachment(screenshot: snapshot)
        evidence.name = "ItemSceneFinder-\(forceFallback ? "fallback" : "automatic")"
        evidence.lifetime = .keepAlways
        add(evidence)
        let back = app.buttons["返回平面"].firstMatch
        back.tap()
        XCTAssertTrue(scene.waitForExistence(timeout: 10))
        XCTAssertTrue(app.buttons["显示完整户型"].firstMatch.exists)

        // 重建实景从平面选区读入标点，不复用上一个弹层的局部状态。
        scene.tap()
        XCTAssertTrue(detail.waitForExistence(timeout: 15))
        XCTAssertEqual(detail.label, path)
        XCTAssertFalse(find.exists)
        XCTAssertTrue(app.buttons["夜景"].firstMatch.exists)
        back.tap()
        XCTAssertTrue(scene.waitForExistence(timeout: 10))
    }
}
