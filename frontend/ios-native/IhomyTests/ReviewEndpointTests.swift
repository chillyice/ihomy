import XCTest
@testable import Ihomy

final class ReviewEndpointTests: XCTestCase {
    func testInvalidSettingsNeverResolveToTheRealSite() throws {
        let live = "https://ihomy.top/api"
        let review = "https://review.example.invalid/api"
        let group = "group.top.ihomy.review"
        for id in ["top.ihomy.review", "top.ihomy.review.widgets", "top.ihomy.review.share"] {
            for raw in [nil, "", live, "https://", "https://review.example.invalid/api?test",
                        "http://review.example.invalid/api", "https://review.example.invalid@ihomy.top/api"] {
                XCTAssertNil(IhomyEndpoint.resolve(raw, group: group, identifier: id))
            }
            XCTAssertEqual(IhomyEndpoint.resolve(review, group: group, identifier: id)?.absoluteString, review)
            XCTAssertNil(IhomyEndpoint.resolve(review, group: "group.top.ihomy.app", identifier: id))
        }
        XCTAssertEqual(IhomyEndpoint.resolve(live, group: "group.top.ihomy.app", identifier: "top.ihomy.app")?.absoluteString, live)
        XCTAssertNil(IhomyEndpoint.resolve(review, group: "group.top.ihomy.app", identifier: "top.ihomy.app"))
        let a = try XCTUnwrap(URL(string: live))
        let b = try XCTUnwrap(URL(string: review))
        XCTAssertFalse(IhomyRedirectPolicy.allows(from: a, to: b))
        XCTAssertFalse(IhomyRedirectPolicy.allows(from: b, to: a))
        XCTAssertTrue(IhomyRedirectPolicy.allows(from: b, to: b.appendingPathComponent("file")))
    }
}
