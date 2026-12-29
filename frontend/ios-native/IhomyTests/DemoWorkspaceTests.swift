import XCTest
@testable import Ihomy

final class DemoWorkspaceTests: XCTestCase {
    func testDemoOriginIsDedicatedAndExact() throws {
        let site = try XCTUnwrap(DemoWorkspaceSite.validated("https://review.example.invalid"))
        XCTAssertTrue(DemoWorkspaceSite.accepts(site.appendingPathComponent("login"), origin: site))
        for value in [nil, "", "https://ihomy.top", "http://review.example.invalid",
                      "https://review.example.invalid:443", "https://review.example.invalid@ihomy.top",
                      "https://review.example.invalid/api", "https://review.example.invalid?x=1"] {
            XCTAssertNil(DemoWorkspaceSite.validated(value))
        }
        for other in ["https://ihomy.top/login", "https://review.example.invalid.other.invalid",
                      "ihomy://login", "file:///test", "https://other.invalid"] {
            XCTAssertFalse(DemoWorkspaceSite.accepts(URL(string: other), origin: site))
        }
    }
}
