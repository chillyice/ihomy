import XCTest
@testable import Ihomy

final class OpsReadTests: XCTestCase {
    private enum SampleError: Error { case failed }

    @MainActor
    func testReturningToFirstFilterRejectsBothOldResults() async {
        let read = OpsRead()
        var updates: [String] = []
        await read.run {
            await read.run {
                await read.run { "A2" } apply: { updates.append($0) }
                throw SampleError.failed
            } apply: { (_: String) in XCTFail() } failure: { _ in updates.append("B error") }
            return "A1"
        } apply: { updates.append($0) }
        XCTAssertEqual(updates, ["A2"])
        XCTAssertFalse(read.loading)
    }

    @MainActor
    func testOldCompletionCannotClearNewSpinner() async {
        let read = OpsRead()
        let started = expectation(description: "first read")
        var release: CheckedContinuation<String, Never>?
        let old = Task { @MainActor in
            await read.run {
                await withCheckedContinuation { continuation in
                    release = continuation
                    started.fulfill()
                }
            } apply: { _ in XCTFail("旧页不应回填") }
        }
        await fulfillment(of: [started], timeout: 2)
        await read.run {
            release?.resume(returning: "old")
            _ = await old.value
            XCTAssertTrue(read.loading)
            return "new"
        } apply: { XCTAssertEqual($0, "new") }
        XCTAssertFalse(read.loading)
    }

    @MainActor
    func testCancelledFailedAndDismissedReadsCanRetry() async {
        let read = OpsRead()
        var failures = 0
        await read.run { throw CancellationError() } apply: { (_: Int) in XCTFail() } failure: { _ in failures += 1 }
        XCTAssertFalse(read.loading)
        await read.run { throw SampleError.failed } apply: { (_: Int) in XCTFail() } failure: { _ in failures += 1 }
        XCTAssertEqual(failures, 1)
        XCTAssertFalse(read.loading)
        await read.run {
            read.invalidate()
            return 1
        } apply: { _ in XCTFail("已关闭的详情不能重开") }
        await read.run { 2 } apply: { XCTAssertEqual($0, 2) }
        XCTAssertFalse(read.loading)
    }

    @MainActor
    func testCancellationAfterFetchDoesNotPublishEvenWhenTransportReturnsData() async {
        let read = OpsRead()
        let task = Task { @MainActor in
            await read.run {
                withUnsafeCurrentTask { $0?.cancel() }
                return "late"
            } apply: { _ in XCTFail() } failure: { _ in XCTFail() }
        }
        _ = await task.value
        XCTAssertFalse(read.loading)
    }
}
