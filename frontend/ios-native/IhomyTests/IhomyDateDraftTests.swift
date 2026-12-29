import Foundation
import XCTest
@testable import Ihomy

final class IhomyDateDraftTests: XCTestCase {
    private func date(_ day: Int, _ hour: Int = 0, _ minute: Int = 0) -> Date {
        Calendar.current.date(from: DateComponents(year: 2028, month: 2, day: day, hour: hour, minute: minute))!
    }

    func testCalendarAllowsFutureDatesAndRepeatSelections() {
        var picker = IhomyDateDraft(date(20))
        for day in [29, 28, 29] {
            picker.selectDay(date(day))
            XCTAssertEqual(picker.value, date(day))
        }
    }

    func testFinanceMaturityCannotPrecedeStart() {
        var picker = IhomyDateDraft(date(2), earliest: date(9))
        XCTAssertEqual(picker.value, date(9))
        picker.selectDay(date(8))
        XCTAssertEqual(picker.value, date(9))
        picker.selectDay(date(10))
        XCTAssertEqual(picker.value, date(10))
    }

    func testTimeWheelKeepsHistoricalRecordOnItsOwnDay() {
        var picker = IhomyDateDraft(date(6, 8), latest: date(8, 11))
        XCTAssertTrue(picker.timeBounds.contains(date(6, 23, 55)))
        XCTAssertFalse(picker.timeBounds.contains(date(7)))
        picker.selectTime(date(8, 23, 55))
        XCTAssertEqual(picker.value, date(6, 23, 55))
    }

    func testRecordCannotMovePastNow() {
        var picker = IhomyDateDraft(date(6, 20), latest: date(8, 11))
        picker.selectDay(date(8))
        XCTAssertEqual(picker.timeBounds.upperBound, date(8, 11))
        XCTAssertEqual(picker.value, date(8, 11))
        picker.selectTime(date(8, 18))
        XCTAssertEqual(picker.value, date(8, 11))
    }

    func testChangingStorageDayKeepsTimeAndCommitsOnlyOnce() {
        var picker = IhomyDateDraft(date(12, 17, 15))
        picker.selectDay(date(15))
        XCTAssertEqual(picker.value, date(15, 17, 15))
        picker.selectTime(date(17, 9, 45))
        picker.confirm()
        XCTAssertEqual(picker.takeSelection(), date(15, 9, 45))
        XCTAssertNil(picker.takeSelection())
    }

    func testCancelDiscardsBothCalendarAndWheelChanges() {
        var picker = IhomyDateDraft(date(6))
        picker.selectDay(date(7))
        picker.selectTime(date(7, 12))
        XCTAssertNil(picker.takeSelection())
    }

    func testEmptyFieldCanAcceptPreselectedDay() {
        var picker = IhomyDateDraft(date(17))
        picker.confirm()
        XCTAssertEqual(picker.takeSelection(), date(17))
    }
}
