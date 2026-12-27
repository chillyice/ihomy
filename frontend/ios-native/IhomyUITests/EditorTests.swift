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
        field.typeText(String(repeating: XCUIKeyboardKey.delete.rawValue, count: 8))
        let input = "hsl(120 100% 50% / 0.5)"
        field.typeText(input)
        let result = app.descendants(matching: .any)["color.value.HEX"].firstMatch
        XCTAssertTrue(result.waitForExistence(timeout: 20))
        let correct = NSPredicate(format: "label == %@ OR value == %@", "#00ff0080", "#00ff0080")
        let converted = XCTNSPredicateExpectation(predicate: correct, object: result)
        XCTAssertEqual(XCTWaiter.wait(for: [converted], timeout: 5), .completed, "HEX 行必须保留透明度")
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
