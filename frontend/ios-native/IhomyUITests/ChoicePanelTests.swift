import XCTest

final class ChoicePanelTests: XCTestCase {
    @MainActor
    func testRepeatSelectionCancellationAndFollowUpSheet() {
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launchArguments += ["--test-native-editors", "--choice-panels"]
        app.launch()

        @MainActor func tap(_ name: String) {
            let button = app.buttons[name].firstMatch
            XCTAssertTrue(button.waitForExistence(timeout: 10), name)
            button.tap()
        }
        @MainActor func expect(_ id: String, _ label: String) {
            let match = NSPredicate(format: "identifier == %@ AND label == %@", id, label)
            XCTAssertTrue(app.staticTexts.matching(match).firstMatch.waitForExistence(timeout: 5), label)
        }

        for (option, code) in [("关闭对外分享", "OFF"), ("每位家人只能分享自己的内容", "SELF_ONLY"), ("关闭对外分享", "OFF")] {
            tap("分享策略")
            tap(option)
            expect("choice.selection", code)
        }
        tap("分享策略")
        tap("choice.cancel")
        expect("choice.selection", "OFF")
        tap("选择筛选项")
        tap("甲")
        tap("乙")
        tap("确定")
        expect("choice.filters", "AB")
        tap("选择筛选项")
        tap("清空")
        tap("取消")
        expect("choice.filters", "AB")
        for _ in 0..<2 {
            tap("更多操作")
            tap("打开详情")
            tap("关闭详情")
        }
    }
}
