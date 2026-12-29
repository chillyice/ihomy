import XCTest
@testable import Ihomy

final class HealthImportLifecycleTests: XCTestCase {
    private let plan = HealthImportPlan(
        samples: Array(repeating: HealthIngestSample(metric: "STEPS", value: 1), count: 1001),
        sleep: [HealthIngestSleep(start: "01:00", end: "02:00", stage: "LIGHT")],
        workouts: [HealthIngestWorkout(type: "WALKING", start: "07:00", end: "07:15")],
        from: "2026-03-01", to: "2026-03-01"
    )
    private let result = HealthIngestResult(accepted: 1, duplicated: 0, rejected: 0, skipped: 0)

    @MainActor
    func testImportReportsSamplesThenSleepAndWorkouts() async throws {
        var counts: [Int] = []
        var progress: [Int] = []
        try await plan.upload(timezone: "+08:00", isCurrent: { true }, send: { request in
            counts.append(request.samples?.count ?? 0)
            XCTAssertEqual(request.sleep != nil, counts.count == 3)
            XCTAssertEqual(request.workouts != nil, counts.count == 4)
            return self.result
        }) { _, done, total in
            XCTAssertEqual(total, 4)
            progress.append(done)
        }
        XCTAssertEqual(counts, [1000, 1, 0, 0])
        XCTAssertEqual(progress, [1, 2, 3, 4])
    }

    @MainActor
    func testCloseDuringRequestIgnoresLateResultAndStopsFollowingBatches() async {
        var sent = 0
        let task = Task { @MainActor in
            try await self.plan.upload(timezone: "+08:00", isCurrent: { true }, send: { _ in
                sent += 1
                withUnsafeCurrentTask { $0?.cancel() }
                return self.result
            }) { _, _, _ in XCTFail("关窗后不能再写入进度") }
        }
        do {
            try await task.value
            XCTFail("关窗后仍完成了导入")
        } catch {
            XCTAssertTrue(error is CancellationError)
        }
        XCTAssertEqual(sent, 1)
    }

    @MainActor
    func testSessionChangeBetweenBatchesPreventsNextRequest() async {
        var current = true
        var sent = 0
        do {
            try await plan.upload(timezone: "+08:00", isCurrent: { current }, send: { _ in
                sent += 1
                return self.result
            }) { _, _, _ in current = false }
            XCTFail("会话变化后仍完成了导入")
        } catch {
            XCTAssertTrue(error is CancellationError)
        }
        XCTAssertEqual(sent, 1)
    }
}
