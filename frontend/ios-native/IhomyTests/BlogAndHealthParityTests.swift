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

    func testReadOnlyReportUsesUnescapedTokenExactlyOnce() async throws {
        defer { StubURLProtocol.handler = nil }
        let http = makeStubHTTPClient()
        for token in ["qa_layout-share", "1234567890abcdef1234567890abcdef"] {
            StubURLProtocol.handler = { request in
                XCTAssertEqual(request.url?.absoluteString, "https://stub.invalid/api/public/health/share/" + token)
                XCTAssertEqual(request.httpMethod, "GET")
                XCTAssertNil(request.value(forHTTPHeaderField: "Authorization"))
                return stubJSON(#"{"code":0,"data":{"report":{"cards":[{"id":"steps_7d","total":8200}]}}}"#)
            }
            let response = try await HealthSharedResponse.fetch(token: token, http: http)
            XCTAssertEqual(response.report?.cards?.first?.total, 8200)
        }
        for invalid in ["", ".", "..", "a/b", "a%2fb", "a?b", "abc\n", String(repeating: "a", count: 257)] {
            XCTAssertFalse(WebRouteResolver.validShareToken(invalid))
        }
    }

    func testDefaultMetricRangeCoversFourteenCalendarDaysIncludingToday() {
        let range = HealthMetricRange.initialMetric(today: "2026-03-05")
        XCTAssertEqual(range.key, "d14")
        XCTAssertEqual(range.from, "2026-02-20")
        XCTAssertEqual(range.to, "2026-03-05")
        XCTAssertEqual(HealthRangeUtil.spanDays(range.from, range.to), 14)
    }
}
