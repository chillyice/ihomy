import XCTest
@testable import Ihomy

final class DailyReadRecoveryTests: XCTestCase {
    @MainActor
    func testOneTransientFailureRetriesOnce() async throws {
        var calls = 0
        let result: Int = try await DailyReadRecovery.read(current: { true }, pause: {}) {
            calls += 1
            if calls == 1 { throw URLError(.networkConnectionLost) }
            return 42
        }
        XCTAssertEqual(calls, 2)
        XCTAssertEqual(result, 42)
    }

    @MainActor
    func testRetryBudgetAndTerminalErrors() async {
        for error in [APIError.http(status: 503, message: nil), .transport("offline"),
                      .http(status: 401, message: nil), .http(status: 429, message: nil),
                      .business(code: 503, message: "no"), .decoding("data"), .invalidURL] {
            var calls = 0
            do {
                let _: Int = try await DailyReadRecovery.read(current: { true }, pause: {}) {
                    calls += 1
                    throw error
                }
                XCTFail("Expected failure")
            } catch {}
            XCTAssertEqual(calls, [APIError.http(status: 503, message: nil), .transport("offline")].contains(error) ? 2 : 1)
        }
    }

    @MainActor
    func testSwitchWhileWaitingOrReceivingDiscardsResult() async {
        for lostWhileWaiting in [false, true] {
            var current = true
            var calls = 0
            do {
                let _: Int = try await DailyReadRecovery.read(current: { current }, pause: { current = false }) {
                    calls += 1
                    if lostWhileWaiting { throw URLError(.timedOut) }
                    current = false
                    return 42
                }
                XCTFail("Outdated data")
            } catch {
                XCTAssertTrue(error is CancellationError)
            }
            XCTAssertEqual(calls, 1)
        }
    }
}
