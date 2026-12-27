import Foundation
import XCTest
@testable import Ihomy

final class BookEntryParityTests: XCTestCase {
    func testInputRangeAndPrecision() {
        for text in ["", " ", ".", "0", "0.00", "-1.0", "2.345", "1.2.3", "100000000", "1e2", "NaN", "1,23"] {
            XCTAssertNil(BookEntryMoney.parse(text), text)
        }
        XCTAssertEqual(BookEntryMoney.parse(" .01 "), 0.01)
        XCTAssertEqual(BookEntryMoney.parse("99999999.99"), 99_999_999.99)
        XCTAssertEqual(BookEntryMoney.parse("10。2"), 10.2)
        XCTAssertNil(bookParseNumber("NaN"))
        XCTAssertNil(bookParseNumber("-inf"))
        XCTAssertEqual(bookParseNumber("¥1,234.50"), 1234.5)
    }

    func testStepFromBlankIncludesNoExtraCent() {
        XCTAssertEqual(BookEntryMoney.step("", delta: 10), "10.00")
        XCTAssertEqual(BookEntryMoney.step("0.00", delta: 100), "100.00")
        XCTAssertEqual(BookEntryMoney.step("0.29", delta: 100), "100.29")
        XCTAssertEqual(BookEntryMoney.step("9.99", delta: -10), "0.01")
        XCTAssertNil(BookEntryMoney.step("", delta: -10))
        XCTAssertNil(BookEntryMoney.step("0.01", delta: -10))
        XCTAssertNil(BookEntryMoney.step("-10", delta: 10))
        XCTAssertNil(BookEntryMoney.step("abc", delta: 100))
        XCTAssertNil(BookEntryMoney.step("1.234", delta: 100))
        XCTAssertNil(BookEntryMoney.step("99999990.00", delta: 10))
    }

    func testOpeningBalanceAllowsDebtAndRejectsInvalidInput() {
        XCTAssertEqual(BookEntryMoney.openingBalance(""), 0)
        XCTAssertEqual(BookEntryMoney.openingBalance("－12。30"), -12.3)
        XCTAssertEqual(BookEntryMoney.openingBalance("¥1,234.50"), 1_234.50)
        XCTAssertEqual(BookEntryMoney.openingBalance("-999999999999.99"), -999_999_999_999.99)
        for text in ["-", "1,23", "1.2.3", "1000000000000", "0.005", "1e2", "NaN", "inf"] {
            XCTAssertNil(BookEntryMoney.openingBalance(text), text)
        }
    }

    func testEmptyTextClearsOnlyWhenEditing() throws {
        let empty = bookFormText("  ", editing: true)
        XCTAssertEqual(bookFormText(" 0012 ", editing: false), "0012")
        XCTAssertNil(bookFormText("", editing: false))
        let account = BookAccountRequest(institution: empty, cardTail: empty, note: empty)
        let budget = BookBudgetRequest(note: empty)
        XCTAssertEqual(try encoded(account)["cardTail"] as? String, "")
        XCTAssertEqual(try encoded(account)["institution"] as? String, "")
        XCTAssertEqual(try encoded(account)["note"] as? String, "")
        XCTAssertEqual(try encoded(budget)["note"] as? String, "")
    }

    func testRecordEditCanUnlinkAnAccountOrOneSideOfATransfer() throws {
        var form = BookRequest(type: "EXPENSE", amount: 12.35)
        let create = try encoded(form)
        XCTAssertNil(create["accountId"])
        XCTAssertNil(create["fromAccountId"])
        XCTAssertNil(create["toAccountId"])
        form.editing = true
        let unlinked = try encoded(form)
        XCTAssertTrue(unlinked["accountId"] is NSNull)
        XCTAssertNil(unlinked["editing"])
        form.type = "TRANSFER"
        form.toAccountId = 72
        let inbound = try encoded(form)
        XCTAssertTrue(inbound["fromAccountId"] is NSNull)
        XCTAssertEqual(inbound["toAccountId"] as? Int, 72)
        form.fromAccountId = 73
        form.toAccountId = nil
        let outbound = try encoded(form)
        XCTAssertEqual(outbound["fromAccountId"] as? Int, 73)
        XCTAssertTrue(outbound["toAccountId"] is NSNull)
    }

    func testRecurringEditClearsOptionalFieldsButCreationOmitsThem() throws {
        var form = BookRecurringRequest(amount: 68, startDate: "2026-02-01")
        let create = try encoded(form)
        XCTAssertNil(create["accountId"])
        XCTAssertNil(create["endDate"])
        form.editing = true
        form.remark = bookFormText(" ", editing: true)
        let edit = try encoded(form)
        XCTAssertTrue(edit["endDate"] is NSNull)
        XCTAssertTrue(edit["accountId"] is NSNull)
        XCTAssertEqual(edit["remark"] as? String, "")
        XCTAssertNil(edit["editing"])
        form.endDate = "2028-02-29"
        form.accountId = 9
        let dated = try encoded(form)
        XCTAssertEqual(dated["endDate"] as? String, "2028-02-29")
        XCTAssertEqual(dated["accountId"] as? Int, 9)
        XCTAssertEqual(dated["amount"] as? Int, 68)
    }

    private func encoded<T: Encodable>(_ value: T) throws -> [String: Any] {
        let data = try JSONEncoder().encode(value)
        return try XCTUnwrap(JSONSerialization.jsonObject(with: data) as? [String: Any])
    }

    func testTextLimitsUseSameUnitsAsBackend() {
        let category = String(repeating: "🌿", count: 15)
        let remark = String(repeating: "记", count: 200)
        XCTAssertNil(BookEntryMoney.fieldError(category: category, remark: remark))
        XCTAssertNotNil(BookEntryMoney.fieldError(category: category + "单", remark: ""))
        XCTAssertNotNil(BookEntryMoney.fieldError(category: "", remark: remark + "1"))
    }
}
