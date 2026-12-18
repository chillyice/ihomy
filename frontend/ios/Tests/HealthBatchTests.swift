import Foundation

@main
struct HealthBatchTests {
    static func main() throws {
        typealias Batch = IhomyHealthBatch
        var skipped = 0
        func make(_ samples: [Batch.Row], _ sleep: [Batch.Row], _ workouts: [Batch.Row]) -> [Batch.Row] {
            Batch.make(samples: samples, sleep: sleep, workouts: workouts, timezone: "+08:00", skipped: &skipped)
        }
        let row: Batch.Row = ["metric": "STEPS", "value": 100]
        let training: Batch.Row = ["type": "RUNNING"]
        let first = ["start": "2026-01-01T22:00:00+08:00", "end": "2026-01-01T22:01:00+08:00"]
        let next = ["start": "2026-01-02T22:00:00+08:00", "end": "2026-01-02T22:01:00+08:00"]
        precondition(make([], [], []).isEmpty)
        let mixed = make(Array(repeating: row, count: 3999), [first], [training])
        precondition(mixed.count == 3)
        for (index, request) in mixed.enumerated() {
            precondition(request["provider"] as? String == "IOS_NATIVE")
            precondition(request["timezone"] as? String == "+08:00")
            let count = ["samples", "sleep", "workouts"].reduce(0) { $0 + (request[$1] as! [Batch.Row]).count }
            precondition(count == (index < 2 ? 2000 : 1))
            _ = try JSONSerialization.data(withJSONObject: request)
        }
        let nights = make([], Array(repeating: first, count: 1999) + [next, next], [])
        precondition(nights.map { ($0["sleep"] as! [Batch.Row]).count } == [1999, 2])
        precondition(skipped == 0)
        let oversized = make([row], Array(repeating: first, count: 2001), [])
        precondition(oversized.count == 1 && skipped == 2001)
        precondition(Batch.ownerMatches(NSNumber(value: 42), "42") && Batch.ownerMatches("42", "42"))
        precondition(!Batch.ownerMatches("41", "42") && !Batch.ownerMatches(nil, ""))
        precondition(!Batch.shouldRefresh(now: 4500, lastAttempt: 1000))
        precondition(Batch.shouldRefresh(now: 4600, lastAttempt: 1000))
        precondition(Batch.shouldRefresh(now: 1, lastAttempt: 0))
        print("Health batch, account and refresh tests passed")
    }
}
