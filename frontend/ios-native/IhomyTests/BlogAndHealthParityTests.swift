import Foundation
import XCTest
@testable import Ihomy

final class BlogAndHealthParityTests: XCTestCase {
    func testClearedCoverAndTagsAreExplicitInUpdate() throws {
        let form = BlogRequest(title: "周记", content: "", coverImage: "", tags: "", category: "",
                               status: "DRAFT", visibility: "PRIVATE")
        let data = try JSONEncoder().encode(form)
        let values = try XCTUnwrap(JSONSerialization.jsonObject(with: data) as? [String: String])
        XCTAssertEqual(values["coverImage"], "")
        XCTAssertEqual(values["tags"], "")
        XCTAssertEqual(values["category"], "")
        XCTAssertEqual(values["status"], "DRAFT")
        XCTAssertEqual(values["visibility"], "PRIVATE")
    }

    func testDefaultMetricRangeCoversFourteenCalendarDaysIncludingToday() {
        let range = HealthMetricRange.initialMetric(today: "2026-03-05")
        XCTAssertEqual(range.key, "d14")
        XCTAssertEqual(range.from, "2026-02-20")
        XCTAssertEqual(range.to, "2026-03-05")
        XCTAssertEqual(HealthRangeUtil.spanDays(range.from, range.to), 14)
    }
}
