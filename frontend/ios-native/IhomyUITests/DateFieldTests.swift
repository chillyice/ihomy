import XCTest

final class DateFieldTests: XCTestCase {
    @MainActor
    func testBookCanSwitchTypesRepeatedlyAfterCalendarSelection() {
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launchArguments += ["--test-native-editors"]
        app.launch()
        let open = app.buttons["editor.open.book"]
        XCTAssertTrue(open.waitForExistence(timeout: 20))
        open.tap()
        let date = app.buttons["记账日期"].firstMatch
        XCTAssertTrue(date.waitForExistence(timeout: 10))
        for _ in 0..<4 where !date.isHittable { app.swipeUp() }
        let day = (date.value as? String)?.hasSuffix("-10") == true ? "11" : "10"
        date.tap()
        let calendarDay = app.buttons.matching(NSPredicate(
            format: "label == %@ OR label CONTAINS %@ OR label CONTAINS %@", day, day + "日", " " + day + ","
        )).firstMatch
        XCTAssertTrue(calendarDay.waitForExistence(timeout: 5))
        calendarDay.tap()
        let selected = NSPredicate(format: "label == %@ AND value ENDSWITH %@", "记账日期", "-" + day)
        XCTAssertTrue(app.buttons.matching(selected).firstMatch.waitForExistence(timeout: 5))
        for _ in 0..<4 where !app.buttons["转账"].firstMatch.isHittable { app.swipeDown() }
        for type in ["转账", "收入", "转账"] {
            app.buttons[type].firstMatch.tap()
            XCTAssertEqual(app.staticTexts["转入账户"].exists, type == "转账")
        }
    }

    @MainActor
    func testReminderCommitsTimeOnlyAfterConfirmation() {
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launchArguments += ["--test-native-editors", "--reminder-editor"]
        app.launch()
        let time = app.buttons["提醒时刻"].firstMatch
        XCTAssertTrue(app.scrollViews.firstMatch.waitForExistence(timeout: 20))
        for _ in 0..<4 where !time.exists || !time.isHittable { app.swipeUp() }
        XCTAssertEqual(time.value as? String, "08:00")
        for action in ["calendar.cancel", "calendar.confirm"] {
            time.tap()
            let wheel = app.pickerWheels.firstMatch
            XCTAssertTrue(wheel.waitForExistence(timeout: 5))
            let original = wheel.value as? String
            wheel.swipeUp()
            XCTAssertNotEqual(wheel.value as? String, original)
            app.buttons[action].tap()
            let dismissed = XCTNSPredicateExpectation(predicate: NSPredicate(format: "exists == false"), object: wheel)
            XCTAssertEqual(XCTWaiter.wait(for: [dismissed], timeout: 5), .completed)
            XCTAssertTrue(time.waitForExistence(timeout: 5))
            let result = time.value as? String
            XCTAssertNotNil(result)
            XCTAssertEqual(result == "08:00", action == "calendar.cancel")
        }
    }
}
