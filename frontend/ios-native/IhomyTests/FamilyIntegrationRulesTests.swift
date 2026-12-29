import Foundation
import XCTest
@testable import Ihomy

/// 同一份测试也由 scripts/ios-release/verify-swift-logic.py 在离线 Linux Swift 上执行。
final class FamilyIntegrationRulesTests: XCTestCase {
    private let noon = Calendar.current.startOfDay(for: Date(timeIntervalSince1970: 1_800_000_000)).addingTimeInterval(43_200)

    func testCanonicalReminderOnly() throws {
        let day = "2026-03-16"
        for kind in ["REMINDER", "TASK"] {
            let raw = "\(kind):21:\(day)"
            XCTAssertEqual(try XCTUnwrap(FamilyReminderKey(raw, today: day)).raw, raw)
        }
        for key in ["TASK:0", "REMINDER:001", "LOAN:1", "HEALTH:1", "PLAN_TASK:4",
                    "TASK:-1", "TASK:+1", "TASK:1:2", "TASK:9223372036854775808"] {
            XCTAssertNil(FamilyReminderKey(key + ":" + day, today: day))
        }
        XCTAssertNil(FamilyReminderKey("TASK:1:2026-03-15", today: day))
    }

    func testSnoozeDoesNotCrossNightOrMidnight() {
        let midnight = Calendar.current.startOfDay(for: noon)
        func allowed(_ minute: Int) -> Bool {
            FamilyReminderKey.canSnooze(now: midnight.addingTimeInterval(Double(minute * 60)))
        }
        XCTAssertFalse(allowed(120))
        XCTAssertTrue(allowed(6 * 60))
        XCTAssertTrue(allowed(22 * 60 + 49))
        XCTAssertFalse(allowed(22 * 60 + 50))
        XCTAssertFalse(allowed(23 * 60 + 55))
    }

    func testOnlyPendingFamilyShopping() throws {
        let data = Data(#"[{"id":1,"familyId":7,"title":"米","status":"PENDING","visibility":"FAMILY","category":"吃饭, 购物清单"}]"#.utf8)
        let item = try XCTUnwrap(JSONDecoder().decode([FamilyShoppingItem].self, from: data).first)
        XCTAssertTrue(item.available(in: 7))
        XCTAssertFalse(item.available(in: 8))
        for (old, new) in [("PENDING", "ACHIEVED"), ("PENDING", "ABANDONED"), ("FAMILY", "PRIVATE"),
                           ("FAMILY", "PUBLIC"), ("FAMILY", "CIRCLE"), ("购物清单", "非购物清单"),
                           ("\"id\":1", "\"id\":1,\"readOnly\":true")] {
            let bytes = Data(String(decoding: data, as: UTF8.self).replacingOccurrences(of: old, with: new).utf8)
            let other = try XCTUnwrap(JSONDecoder().decode([FamilyShoppingItem].self, from: bytes).first)
            XCTAssertFalse(other.available(in: 7))
        }
        XCTAssertEqual(FamilyActionInput.label("  牛奶 \n"), "牛奶")
        XCTAssertNil(FamilyActionInput.label(" \n "))
        XCTAssertNil(FamilyActionInput.label("牛奶\n鸡蛋"))
        XCTAssertNil(FamilyActionInput.label(String(repeating: "米", count: 101)))
    }

    func testReceiptIgnoresCodesAndConflicts() {
        XCTAssertEqual(ReceiptAmount.suggest(["小计 ¥22", "优惠 2元", "实付：20.00"]), "20.00")
        XCTAssertEqual(ReceiptAmount.suggest(["合计 1,234.50元", "找零 ¥2.00"]), "1234.50")
        XCTAssertEqual(ReceiptAmount.suggest(["TOTAL 35", "实付 ￥３３.５０"]), "33.50")
        for lines in [["2026-04-03", "编号 100520"], ["流水 12345678元"], ["合计 0.00"],
                      ["实付 21.01", "实付 18.00"], ["退回 ¥-1.10"], ["合计 1.226"], ["合计 12 30"],
                      ["日期 2026年4月5日", "优惠 ¥60.00"], ["合计 12:45"], ["总计 22元 33元"]] {
            XCTAssertNil(ReceiptAmount.suggest(lines), "\(lines)")
        }
    }

    func testOnlyCanonicalTagOrigin() {
        let origin = "https://home.invalid"
        let code = String(repeating: "a", count: 22)
        let raw = origin + "/n/" + code
        XCTAssertEqual(TouchLink.code(raw, origin: origin), code)
        for link in [raw + "?next=1", raw + "#jump", "https://other.invalid/n/" + code,
                     "http://home.invalid/n/" + code, origin + "/n/" + code + "/"] {
            XCTAssertNil(TouchLink.code(link, origin: origin))
        }
    }

    func testProgressHonorsUnknownTotalAndNewAttempts() {
        let start = PhotoTransferProgress(sent: -1, total: -1)
        XCTAssertNil(start.percent)
        XCTAssertEqual(start.sent, 0)
        XCTAssertFalse(PhotoTransferProgress(sent: 100, total: -1).shouldPublish(after: start))
        XCTAssertTrue(PhotoTransferProgress(sent: 262_144, total: -1).shouldPublish(after: start))
        let middle = PhotoTransferProgress(sent: 501, total: 1000)
        XCTAssertEqual(middle.percent, 50)
        XCTAssertFalse(PhotoTransferProgress(sent: 505, total: 1000).shouldPublish(after: middle))
        XCTAssertTrue(PhotoTransferProgress(sent: 0, total: 1000).shouldPublish(after: middle))
        XCTAssertEqual(PhotoTransferProgress(sent: 5001, total: 5000).percent, 100)
    }

    func testCallOnlyUsesConnectedState() throws {
        let now = noon.timeIntervalSince1970 * 1000
        let live: [String: Any] = ["startedAt": now - 5_000, "video": true, "muted": false]
        XCTAssertEqual(HostedCallSignal(live, at: noon), .connected(noon.addingTimeInterval(-5), video: true, muted: false))
        XCTAssertEqual(HostedCallSignal(["startedAt": 0.0], at: noon), .ended)
        for value in [now + 5, now - 28_800_000, -10, .nan, .infinity] {
            XCTAssertNil(HostedCallSignal(["startedAt": value, "video": false, "muted": true], at: noon))
        }
        XCTAssertNil(HostedCallSignal(["startedAt": now, "video": true], at: noon))
    }

    func testWristRequestMustMatchVisibleRowPageAndTicket() {
        let row = WristItem(id: UUID(), title: "鸡蛋", time: nil, actionable: true)
        let view = WristSnapshot(ticket: UUID(), issued: noon, page: .shopping, family: "示例", rows: [row])
        let command = WristRequest(id: UUID(), sent: noon, page: .shopping, action: .purchase,
                                   ticket: view.ticket, row: row.id)
        XCTAssertTrue(view.permits(command, at: noon))
        XCTAssertFalse(view.permits(command, at: noon.addingTimeInterval(16)))
        var copy = command
        copy.ticket = UUID()
        XCTAssertFalse(view.permits(copy, at: noon))
        copy = command
        copy.row = UUID()
        XCTAssertFalse(view.permits(copy, at: noon))
        copy = command
        copy.text = "替换标题"
        XCTAssertFalse(view.permits(copy, at: noon))
        let stale = WristRequest(id: UUID(), sent: noon.addingTimeInterval(91), page: .shopping, action: .purchase,
                                 ticket: view.ticket, row: row.id)
        XCTAssertFalse(view.permits(stale, at: stale.sent))
        let wrong = WristRequest(id: UUID(), sent: noon, page: .today, action: .purchase, ticket: view.ticket, row: row.id)
        XCTAssertFalse(wrong.valid(at: noon))
    }

    func testWristOnlyOffersExplicitActions() {
        let row = WristItem(id: UUID(), title: "纪念日", time: nil, actionable: false)
        let today = WristSnapshot(ticket: UUID(), issued: noon, page: .today, family: "示例", rows: [row])
        let done = WristRequest(id: UUID(), sent: noon, page: .today, action: .complete, ticket: today.ticket, row: row.id)
        XCTAssertFalse(today.permits(done, at: noon))
        let shop = WristSnapshot(ticket: UUID(), issued: noon, page: .shopping, family: "示例")
        let add = WristRequest(id: UUID(), sent: noon, page: .shopping, action: .add, ticket: shop.ticket, text: "青菜")
        XCTAssertTrue(shop.permits(add, at: noon))
        XCTAssertFalse(today.permits(add, at: noon))
        let nearMidnight = Calendar.current.dateInterval(of: .day, for: noon)!.end.addingTimeInterval(-10)
        let late = WristSnapshot(ticket: UUID(), issued: nearMidnight, page: .today, family: "示例")
        XCTAssertFalse(late.current(at: nearMidnight.addingTimeInterval(12)))
    }

    func testKitchenLimitsAndStaleDeadline() {
        let dish = WristKitchen(name: "午餐", step: 1, total: 2, end: noon.addingTimeInterval(60))
        XCTAssertTrue(dish.accepts(.next, now: noon))
        XCTAssertFalse(dish.accepts(.previous, now: noon))
        XCTAssertTrue(dish.accepts(.cancel, now: noon))
        XCTAssertFalse(dish.accepts(.extend, now: noon.addingTimeInterval(61)))
        let paused = WristKitchen(name: "午餐", step: 2, total: 2, paused: 15)
        XCTAssertTrue(paused.accepts(.extend, now: noon))
        XCTAssertFalse(paused.accepts(.next, now: noon))
        XCTAssertFalse(paused.accepts(.purchase, now: noon))
    }

    func testLateReadCannotInheritAnotherSessionEvenWithClockSkew() throws {
        let switched = noon.addingTimeInterval(1)
        let old = WristRequest(id: UUID(), sent: noon, page: .today, action: .read, access: noon)
        let received = try JSONDecoder().decode(WristRequest.self, from: JSONEncoder().encode(old))
        XCTAssertTrue(received.valid(at: switched, since: noon))
        XCTAssertFalse(received.valid(at: switched, since: switched))
        let fast = WristRequest(id: UUID(), sent: switched.addingTimeInterval(2), page: .shopping,
                                action: .read, access: noon)
        XCTAssertFalse(fast.valid(at: switched, since: switched))
        let unbound = WristRequest(id: UUID(), sent: switched, page: .kitchen, action: .read)
        XCTAssertFalse(unbound.valid(at: switched, since: switched))
    }

    func testRepliesCannotResurrectOldScreens() throws {
        let command = WristRequest(id: UUID(), sent: noon, page: .today, action: .read)
        let view = WristSnapshot(ticket: UUID(), issued: noon, page: .today, family: "示例")
        let reply = WristReply(id: command.id, status: .ready, snapshot: view)
        let decoded = try JSONDecoder().decode(WristReply.self, from: JSONEncoder().encode(reply))
        XCTAssertTrue(decoded.matches(command, at: noon))
        XCTAssertFalse(decoded.matches(command, at: noon.addingTimeInterval(26)))
        XCTAssertFalse(WristReply(id: UUID(), status: .ready, snapshot: view).matches(command, at: noon))
        XCTAssertFalse(WristReply(id: command.id, status: .saved).matches(command, at: noon))
        XCTAssertFalse(WristReply(id: command.id, status: .stale, snapshot: view).matches(command, at: noon))
    }

    func testGlanceSelectionExpiryAndRevocation() throws {
        let next = noon.addingTimeInterval(500)
        XCTAssertNil(WristGlance(issued: noon, count: nil, next: nil).visible(at: noon))
        let timeOnly = WristGlance(issued: noon, count: nil, next: next)
        XCTAssertNil(timeOnly.visible(at: noon)?.count)
        XCTAssertNil(timeOnly.visible(at: next))
        let count = WristGlance(issued: noon, count: 0, next: nil)
        XCTAssertEqual(count.visible(at: noon)?.count, 0)
        XCTAssertNil(count.visible(at: count.expiry))
        let first = WristUpdate(sent: noon, invalidBefore: noon, glance: count)
        let clear = WristUpdate(sent: next, invalidBefore: next, glance: nil)
        XCTAssertTrue(clear.supersedes(first, at: next))
        XCTAssertFalse(first.supersedes(clear, at: next))
        XCTAssertFalse(WristUpdate(sent: next, invalidBefore: next, glance: count).supersedes(first, at: next))
        let object = try XCTUnwrap(JSONSerialization.jsonObject(with: JSONEncoder().encode(first)) as? [String: Any])
        XCTAssertEqual(Set(object.keys), ["sent", "invalidBefore", "glance"])
        XCTAssertEqual(Set(try XCTUnwrap(object["glance"] as? [String: Any]).keys), ["issued", "count"])
    }
}
