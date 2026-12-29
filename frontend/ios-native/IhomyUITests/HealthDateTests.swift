import XCTest

final class HealthDateTests: XCTestCase {
    @MainActor
    func testCalendarReturnsTouchesToRepeatedReportButtons() {
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launchArguments += ["--test-native-editors", "--health-dates"]
        app.launch()

        let date = app.buttons["报表日期"]
        let previous = app.buttons["前一天"]
        let next = app.buttons["后一天"]
        XCTAssertTrue(date.waitForExistence(timeout: 20))
        XCTAssertFalse(next.isEnabled)

        @MainActor func expectDay(_ day: String) {
            let expected = NSPredicate(format: "label == %@ AND value == %@", "报表日期", day)
            XCTAssertTrue(app.buttons.matching(expected).firstMatch.waitForExistence(timeout: 5), day)
        }

        date.tap()
        let tenth = app.buttons.matching(NSPredicate(
            format: "label == '10' OR label CONTAINS '10日' OR label CONTAINS 'March 10'"
        )).firstMatch
        XCTAssertTrue(tenth.waitForExistence(timeout: 5))
        tenth.tap()
        expectDay("2026-03-10")
        for (button, day) in [(previous, "09"), (next, "10"), (previous, "09")] {
            XCTAssertTrue(button.isHittable)
            button.tap()
            expectDay("2026-03-" + day)
        }

        let customize = app.buttons["自定义卡片"]
        customize.tap()
        XCTAssertEqual(app.staticTexts["health.customize.count"].label, "customize: 1")
        next.tap()
        expectDay("2026-03-10")
        customize.tap()
        XCTAssertEqual(app.staticTexts["health.customize.count"].label, "customize: 2")

        date.tap()
        let cancel = app.buttons["calendar.cancel"].firstMatch
        XCTAssertTrue(cancel.waitForExistence(timeout: 5))
        cancel.tap()
        expectDay("2026-03-10")
        app.buttons["最新"].tap()
        expectDay("2026-03-20")
        previous.tap()
        expectDay("2026-03-19")
        app.buttons["最新"].tap()
        expectDay("2026-03-20")
    }
}
