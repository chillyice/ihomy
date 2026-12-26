import Foundation
import XCTest
@testable import Ihomy

final class LocalScheduleTests: XCTestCase {
    private func item(_ overrides: [String: Any]) throws -> ScheduleItem {
        let base: [String: Any] = [
            "key": "REMINDER:12:2028-08-03", "title": "晚饭", "date": "2028-08-03",
            "kind": "REMINDER", "id": 12, "link": "/plan?date=2028-08-03"
        ]
        let data = try JSONSerialization.data(withJSONObject: base.merging(overrides) { _, value in value })
        return try JSONDecoder().decode(ScheduleItem.self, from: data)
    }

    func testCalendarAndNotificationUseServerKeyAndLocalQuietHours() throws {
        let late = try XCTUnwrap(LocalOccurrence(item(["time": "23:00"])))
        XCTAssertEqual(late.key, "REMINDER:12:2028-08-03")
        XCTAssertEqual(IhomyDate.string(late.fireDate), "2028-08-04")
        XCTAssertEqual(Calendar.current.component(.hour, from: late.fireDate), 6)
        let early = try XCTUnwrap(LocalOccurrence(item(["time": "05:59"])))
        XCTAssertEqual(IhomyDate.string(early.fireDate), "2028-08-03")
        XCTAssertEqual(Calendar.current.component(.hour, from: early.fireDate), 6)
        let allDay = try XCTUnwrap(LocalOccurrence(item([:])))
        XCTAssertTrue(allDay.allDay)
        XCTAssertEqual(Calendar.current.component(.hour, from: allDay.fireDate), 9)
        XCTAssertNotEqual(late.notification(scope: "1:2").identifier, late.notification(scope: "2:2").identifier)
    }

    func testConsentAndReadOnlySources() throws {
        XCTAssertNil(try LocalOccurrence(item(["shared": true])))
        XCTAssertNil(try LocalOccurrence(item(["done": true])))
        XCTAssertNil(try LocalOccurrence(item(["readOnly": true])))
        XCTAssertEqual(try LocalOccurrence(item(["appNotify": false]))?.appNotify, false)
        XCTAssertEqual(try LocalOccurrence(item(["readOnly": true, "kind": "LOAN"]))?.exportable, true)
        XCTAssertEqual(try LocalOccurrence(item(["kind": "ITEM_EXPIRY"]))?.exportable, false)
        let overlay = ScheduleItem(deviceID: 1, title: "设备日历", date: "2028-08-03", time: "13:25")
        XCTAssertTrue(overlay.isReadOnlySource)
        XCTAssertFalse(overlay.isEditableKind)
        XCTAssertNil(LocalOccurrence(overlay))
    }
}
