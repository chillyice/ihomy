import XCTest
@testable import Ihomy

final class DirectoryBrowseRequestsTests: XCTestCase {
    func testFailedSubdirectoryCanRetryWithoutReloadingItsSibling() throws {
        var state = DirectoryBrowseRequests()
        let a = try XCTUnwrap(state.begin(deviceId: 7, path: "/A"))
        XCTAssertNil(state.begin(deviceId: 7, path: "/A"))
        XCTAssertTrue(state.finish(a, error: "网络中断"))
        let b = try XCTUnwrap(state.begin(deviceId: 7, path: "/B"))
        XCTAssertTrue(state.finish(b))
        XCTAssertEqual(state.error("/A"), "网络中断")
        let retry = try XCTUnwrap(state.begin(deviceId: 7, path: "/A"))
        XCTAssertNil(state.error("/A"))
        XCTAssertFalse(state.finish(a))
        XCTAssertTrue(state.isLoading("/A"))
        XCTAssertTrue(state.finish(retry))
        XCTAssertFalse(state.isLoading("/A"))
        XCTAssertNil(state.begin(deviceId: 7, path: "/A"))
        XCTAssertNil(state.begin(deviceId: 7, path: "/B"))
    }

    func testDeviceRoundTripRejectsLateSuccessAndFailure() throws {
        var state = DirectoryBrowseRequests()
        let first = try XCTUnwrap(state.begin(deviceId: 1, path: "/"))
        state = DirectoryBrowseRequests()
        let second = try XCTUnwrap(state.begin(deviceId: 2, path: "/"))
        state = DirectoryBrowseRequests()
        let latest = try XCTUnwrap(state.begin(deviceId: 1, path: "/"))
        XCTAssertFalse(state.finish(first))
        XCTAssertFalse(state.finish(second, error: "设备已离线"))
        XCTAssertTrue(state.isLoading("/"))
        XCTAssertNil(state.error("/"))
        XCTAssertTrue(state.finish(latest))
    }

    func testRootRetryPreservesEmptyPathAndDevice() throws {
        var state = DirectoryBrowseRequests()
        let first = try XCTUnwrap(state.begin(deviceId: 42, path: ""))
        XCTAssertEqual(first.query.map(\.value), ["42", ""])
        XCTAssertTrue(state.finish(first, error: ""))
        XCTAssertEqual(state.error(""), "读取目录失败")
        let retry = try XCTUnwrap(state.begin(deviceId: 42, path: ""))
        XCTAssertTrue(state.finish(retry))
        XCTAssertNil(state.error(""))
    }
}
