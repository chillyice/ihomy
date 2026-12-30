import XCTest

final class EditorTests: XCTestCase {
    @MainActor
    func testNarrowScheduleRowKeepsEachActionReachable() {
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launchArguments += ["--test-native-editors", "--schedule-editor"]
        app.launch()
        var frames: [CGRect] = []
        for action in ["open", "toggle", "edit", "delete"] {
            let prefix = "schedule-row-\(action)-TASK-73002-"
            let button = app.buttons.matching(NSPredicate(format: "identifier BEGINSWITH %@", prefix)).firstMatch
            XCTAssertTrue(button.waitForExistence(timeout: 20), prefix)
            XCTAssertTrue(button.isHittable, prefix)
            if action == "open" {
                for part in ["阅读", "19:00", "每天"] {
                    XCTAssertTrue(button.label.contains(part), button.label)
                }
            }
            let frame = button.frame
            XCTAssertGreaterThanOrEqual(frame.width, 44, prefix)
            XCTAssertGreaterThanOrEqual(frame.height, 44, prefix)
            XCTAssertTrue(app.frame.contains(frame), prefix)
            XCTAssertFalse(frames.contains { $0.intersects(frame) }, prefix)
            frames.append(frame)
            button.tap()
            XCTAssertTrue(app.staticTexts["schedule.probe." + action].waitForExistence(timeout: 5), prefix)
        }
    }

    @MainActor
    func testToolsCardOpensUnitTableAndSelectsANewTarget() {
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launchArguments += ["--test-native-editors", "--tools-editor"]
        app.launch()
        let scroll = app.scrollViews.firstMatch
        XCTAssertTrue(scroll.waitForExistence(timeout: 20))
        let card = app.descendants(matching: .any)["tools-open-unit"].firstMatch
        for _ in 0..<8 {
            if card.exists && card.isHittable { break }
            scroll.swipeUp()
        }
        XCTAssertTrue(card.isHittable)
        card.tap()
        let reset = app.buttons["重置"].firstMatch
        XCTAssertTrue(reset.waitForExistence(timeout: 15))
        let bar = app.navigationBars.firstMatch
        XCTAssertTrue(bar.exists)
        XCTAssertLessThanOrEqual(bar.frame.maxY, reset.frame.minY + 1)
        let result = app.buttons["unit-result-cm"].firstMatch
        let copy = app.buttons["unit-copy-cm"].firstMatch
        for _ in 0..<4 {
            if result.exists && result.isHittable && copy.exists && copy.isHittable { break }
            app.scrollViews.firstMatch.swipeUp()
        }
        XCTAssertTrue(copy.isHittable)
        XCTAssertTrue(result.isHittable)
        XCTAssertTrue(result.label.contains("100") && result.label.contains("厘米"))
        XCTAssertFalse(copy.frame.intersects(result.frame))
        XCTAssertGreaterThanOrEqual(copy.frame.width, 44)
        XCTAssertGreaterThanOrEqual(copy.frame.height, 44)
        result.tap()
        XCTAssertTrue(result.isSelected)
        XCTAssertFalse(app.buttons["unit-result-km"].firstMatch.isSelected)
    }

    @MainActor
    func testColorEditorKeepsHSLInputAndAlpha() {
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launchArguments += ["--test-native-editors", "--color-editor"]
        app.launch()
        let field = app.textFields["color.input"].firstMatch
        XCTAssertTrue(field.waitForExistence(timeout: 20), "颜色页应直接显示可编辑输入框")
        XCTAssertTrue(field.isHittable)
        XCTAssertEqual(field.value as? String, "#4f8cff")
        field.coordinate(withNormalizedOffset: CGVector(dx: 0.94, dy: 0.5)).tap()
        // 使用一次真实键入替换默认值，避免在输入为空、预览重排时重新查找键盘焦点。
        let input = "hsl(120 100% 50% / 0.5)"
        let erase = String(repeating: XCUIKeyboardKey.delete.rawValue, count: 8)
        field.typeText(erase + input)
        // 先核对输入，再检查重新生成的转换行。真机和繁忙的模拟器都可能延迟刷新辅助功能树。
        let typed = NSPredicate(format: "identifier == %@ AND value == %@", "color.input", input)
        XCTAssertTrue(app.textFields.matching(typed).firstMatch.waitForExistence(timeout: 20),
                      "应保留 HSL 原文，实际输入为 \(field.value as? String ?? "空")")
        let expected = "#00ff0080"
        let correct = NSPredicate(format: "identifier == %@ AND (label == %@ OR value == %@)",
                                  "color.value.HEX", expected, expected)
        let converted = app.descendants(matching: .any).matching(correct).firstMatch
        guard converted.waitForExistence(timeout: 20) else {
            let result = app.descendants(matching: .any)["color.value.HEX"].firstMatch
            guard result.exists else { return XCTFail("缺少 HEX 转换行") }
            return XCTFail("HEX 行必须保留透明度，实际为 \(result.label) / \(result.value as? String ?? "空")")
        }
        XCTAssertEqual(field.value as? String, input)
    }

    @MainActor
    func testShoppingCategoriesAndTransferFields() {
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launchArguments += ["--test-native-editors"]
        app.launch()

        @MainActor func button(_ id: String) -> XCUIElement {
            let item = app.buttons[id].firstMatch
            XCTAssertTrue(item.waitForExistence(timeout: 20), id)
            return item
        }
        @MainActor func toggleCategories() {
            // 点按右侧展开箭头，避免误碰左侧的移除标签。
            button("wish.categories").coordinate(withNormalizedOffset: CGVector(dx: 0.94, dy: 0.5)).tap()
        }

        button("editor.open.wish").tap()
        XCTAssertTrue(button("移除分类购物清单").exists)
        XCTAssertFalse(app.buttons["旅行"].exists)
        toggleCategories()
        button("旅行").tap()
        XCTAssertTrue(button("移除分类旅行").exists)
        toggleCategories()
        XCTAssertFalse(app.buttons["旅行"].exists)
        button("移除分类旅行").tap()
        XCTAssertFalse(app.buttons["移除分类旅行"].exists)
        XCTAssertTrue(button("移除分类购物清单").exists)
        button("私密").tap()
        XCTAssertTrue(button("私密").isSelected)
        button("取消").tap()

        button("editor.open.book").tap()
        button("增加10 元").tap()
        let amount = app.textFields["book.amount"].firstMatch
        XCTAssertTrue(amount.waitForExistence(timeout: 20))
        XCTAssertEqual(amount.value as? String, "10.00")
        button("减少10 元").tap()
        XCTAssertEqual(amount.value as? String, "0.01")
        button("转账").tap()
        XCTAssertTrue(app.staticTexts["转出账户"].waitForExistence(timeout: 20))
        XCTAssertTrue(app.staticTexts["转入账户"].exists)
        button("收入").tap()
        XCTAssertFalse(app.staticTexts["转入账户"].exists)
        XCTAssertTrue(app.staticTexts["账户"].exists)
        XCTAssertEqual(amount.value as? String, "0.01")
        button("取消").tap()
        XCTAssertTrue(button("editor.open.wish").exists)
    }
}
