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

    func testCalendarMarksAndPrivateDetails() throws {
        let record = try item(["kind": "RECORD"])
        let completed = try item(["done": true])
        let loan = try item(["kind": "LOAN"])
        let anniversary = try item(["kind": "ANNIVERSARY"])
        let device = ScheduleItem(deviceID: 1, title: "设备", date: "2028-08-03", time: "15:30")
        for quiet in [record, completed, loan] {
            XCTAssertFalse(ScheduleLogic.marksCalendar(quiet, prefs: [:]))
        }
        XCTAssertTrue(ScheduleLogic.marksCalendar(anniversary, prefs: [:]))
        XCTAssertTrue(ScheduleLogic.marksCalendar(device, prefs: [:]))
        XCTAssertFalse(ScheduleLogic.marksCalendar(device, prefs: ["DEVICE_CALENDAR": false]))
        let items = [record, completed, loan, anniversary, device]
        XCTAssertTrue(ScheduleLogic.sections(items, signedIn: false).records.isEmpty)
        let groups = ScheduleLogic.sections(items, signedIn: true)
        XCTAssertEqual(groups.records, [record])
        XCTAssertEqual(groups.scheduled, [device])
        XCTAssertEqual(groups.anniversaries, [anniversary])
        XCTAssertEqual(groups.completed, [completed])
        XCTAssertEqual(groups.expiring, [loan])
        let days = ["2028-08-03": [record]]
        XCTAssertTrue(ScheduleLogic.buildList(days: days, filter: "RECENT", prefs: [:]).isEmpty)
        XCTAssertEqual(ScheduleLogic.buildList(days: days, filter: "RECORD", prefs: [:]).first?.items, [record])
    }

    func testSelectedWeekAcrossYearBoundary() {
        let grid = ScheduleLogic.monthGrid(year: 2027, month: 1)
        let week = ScheduleLogic.weekCells(grid, selected: "2027-01-01")
        XCTAssertEqual(grid.count, 42)
        XCTAssertEqual(week.count, 7)
        XCTAssertEqual(week.first?.date, "2026-12-28")
        XCTAssertEqual(week.last?.date, "2027-01-03")
    }

    func testRecordTimeAndDuplicateProtection() throws {
        let quick = ScheduleRecordRequest(itemKey: "water", itemName: "喝水")
        var historical = quick
        historical.recordedAt = "2026-12-25 12:34:00"
        let realtime = try JSONSerialization.jsonObject(with: JSONEncoder().encode(quick)) as? [String: String]
        let backfill = try JSONSerialization.jsonObject(with: JSONEncoder().encode(historical)) as? [String: String]
        XCTAssertNil(realtime?["recordedAt"])
        XCTAssertEqual(backfill?["recordedAt"], historical.recordedAt)
        for created in [true, false] {
            let data = try JSONSerialization.data(withJSONObject: [
                "id": 4, "itemKey": "water", "itemName": "喝水", "recordedAt": "2026-12-25 12:34:00", "created": created
            ] as [String: Any])
            XCTAssertEqual(try JSONDecoder().decode(ScheduleRecordItem.self, from: data).canUndo, created)
        }
        let legacy = Data(#"{"id":4,"itemKey":"water","itemName":"喝水","recordedAt":"2026-12-25 12:34:00"}"#.utf8)
        XCTAssertFalse(try JSONDecoder().decode(ScheduleRecordItem.self, from: legacy).canUndo)
        let target = ScheduleQuickTarget.report(itemKey: "water", itemName: "喝水", date: "2026-12-25", recordID: 4)
        XCTAssertEqual(target.date, "2026-12-25")
        XCTAssertEqual(target.recordID, 4)
    }

    func testAlmanacDayAndHourDeitiesMatchWeb() throws {
        XCTAssertFalse(ToolsAlmanacEngine.supports("1899-12-31"))
        XCTAssertTrue(ToolsAlmanacEngine.supports("1900-01-01"))
        XCTAssertTrue(ToolsAlmanacEngine.supports("2100-12-31"))
        XCTAssertFalse(ToolsAlmanacEngine.supports("2101-01-01"))
        let day = try XCTUnwrap(ToolsAlmanacEngine.build("2026-12-26"))
        XCTAssertEqual(day.dayGodName, "天刑")
        XCTAssertEqual(day.yi.count, 12)
        XCTAssertEqual(day.ji.count, 1)
        XCTAssertEqual(day.hours[ToolsAlmanacEngine.hourIndex(9)].god, "明堂")
        XCTAssertEqual(ToolsAlmanacEngine.hourIndex(23), 0)
        XCTAssertEqual(ToolsAlmanacEngine.hourIndex(0), 0)
        XCTAssertEqual(ToolsAlmanacEngine.hourIndex(1), 1)
        XCTAssertEqual(ToolsAlmanacEngine.build("2025-07-25")?.lunar.leap, true)
        XCTAssertEqual(ToolsAlmanacEngine.build("2026-02-10")?.lunar.yearGanZhi, "乙巳")
        XCTAssertEqual(ToolsAlmanacEngine.build("2026-02-10")?.pillars.year, "丙午")
    }
}
