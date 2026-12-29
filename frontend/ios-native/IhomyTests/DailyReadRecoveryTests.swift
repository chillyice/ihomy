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
    func testBackgroundTransportAndBusinessFailuresStayDistinct() async {
        let cases: [(Error, Int)] = [
            (IhomyAPIError(code: 503, message: "busy", isHTTP: true), 2),
            (IhomyAPIError(code: 503, message: "business"), 1),
            (IhomyAPIError(code: 401, message: "expired", isHTTP: true), 1),
            (IhomyAPIError(code: 429, message: "limited", isHTTP: true), 1),
            (URLError(.timedOut), 2), (URLError(.cancelled), 1), (CancellationError(), 1)
        ]
        for (failure, expected) in cases {
            var calls = 0
            do {
                let _: Int = try await DailyReadRecovery.read(current: { true }, pause: {}) {
                    calls += 1
                    throw failure
                }
                XCTFail("读取应以原始错误结束")
            } catch {}
            XCTAssertEqual(calls, expected)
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
