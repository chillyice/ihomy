import XCTest
@testable import Ihomy

final class NativeReviewTests: XCTestCase {
    func testEphemeralConfiguration() {
        let config = NativeReviewConnection.configuration()
        XCTAssertNil(config.urlCache)
        XCTAssertNil(config.httpCookieStorage)
        XCTAssertNil(config.urlCredentialStorage)
        XCTAssertFalse(config.httpShouldSetCookies)
        XCTAssertNil(config.identifier)
    }

    func testMarkerAndRouteBoundary() {
        let cycle = "review/00000000-0000-4000-8000-000000000001"
        XCTAssertTrue(NativeReviewConnection.validCycle(cycle))
        for bad in ["", "probe", cycle + " ", cycle + "\n", cycle.uppercased(), cycle + "," + cycle] {
            XCTAssertFalse(NativeReviewConnection.validCycle(bad))
        }
        XCTAssertTrue(NativeReviewConnection.permits("PUT", "/api/plan/1"))
        XCTAssertTrue(NativeReviewConnection.permits("POST", "/api/auth/refresh"))
        for path in ["/api/plan/0", "/api/plan/-1", "/api/plan/01", "/api/plan/1/../2",
                     "/api/auth/widget-token", "/api/auth/family/switch", "/files/a", "/ws/chat"] {
            XCTAssertFalse(NativeReviewConnection.permits("PUT", path))
            XCTAssertFalse(NativeReviewConnection.permits("POST", path))
        }
    }

    func testOnlyRelativeImagePathsUseReviewHost() throws {
        let origin = try XCTUnwrap(DemoWorkspaceSite.validated("https://review.example.invalid"))
        XCTAssertEqual(NativeReviewConnection.thumbnail("/files/photo/a.jpg", origin: origin)?.absoluteString,
                       "https://review.example.invalid/files/photo/a.jpg?thumb=1")
        for value in ["/files/../a.jpg", "/files/x/%2e.jpg", "//ihomy.top/files/a.jpg",
                      "https://ihomy.top/files/a.jpg", "/files/x/a.jpg?q=1", "/files/x/a.html"] {
            XCTAssertNil(NativeReviewConnection.thumbnail(value, origin: origin))
        }
    }

    func testSensitiveReviewRoutes() {
        for path in ["/api/store/deletion", "/api/store/actions", "/api/album/17/photos"] {
            XCTAssertTrue(NativeReviewConnection.permits("POST", path))
            XCTAssertFalse(NativeReviewConnection.permits("GET", path))
        }
        for path in ["/api/store/export", "/api/album/0/photos", "/api/album/01/photos",
                     "/api/album/17/cover", "/api/photo/batch/move", "/api/album/17/../photos",
                     "/api/auth/widget-token", "/api/health/sync", "/api/chat/unfurl"] {
            XCTAssertFalse(NativeReviewConnection.permits("POST", path))
        }
        XCTAssertTrue(NativeReviewConnection.permits("GET", "/api/chat/history"))
        XCTAssertTrue(NativeReviewConnection.permits("GET", "/api/chat/dm/history"))
        XCTAssertFalse(NativeReviewConnection.permits("GET", "/api/store/inbox"))
    }

    func testArchiveEnvelope() {
        let sample = Data([80, 75, 3, 4, 80, 75, 5, 6]) + Data(repeating: 0, count: 18)
        XCTAssertTrue(NativeReviewWorkspace.hasArchiveEnvelope(sample))
        XCTAssertFalse(NativeReviewWorkspace.hasArchiveEnvelope(Data(sample.dropLast())))
        XCTAssertFalse(NativeReviewWorkspace.hasArchiveEnvelope(Data("error".utf8)))
    }

    func testProductionNeverAdmitted() async {
        do {
            _ = try await NativeReviewConnection.open(URL(string: "https://ihomy.top")!)
            XCTFail("Unexpected admission")
        } catch { XCTAssertTrue(error is APIError) }
    }
}
