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
        XCTAssertNil(BookEntryMoney.step("99999990.00", delta: 10))
    }

    func testTextLimitsUseSameUnitsAsBackend() {
        let category = String(repeating: "🌿", count: 15)
        let remark = String(repeating: "记", count: 200)
        XCTAssertNil(BookEntryMoney.fieldError(category: category, remark: remark))
        XCTAssertNotNil(BookEntryMoney.fieldError(category: category + "单", remark: ""))
        XCTAssertNotNil(BookEntryMoney.fieldError(category: "", remark: remark + "1"))
    }
}
