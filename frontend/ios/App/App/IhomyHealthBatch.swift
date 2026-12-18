import Foundation

/// 一批只包含同一个人的数据。先把分期放在一起，避免服务端在半个睡眠会话上重新聚合。
struct IhomyHealthBatch {
    typealias Row = [String: Any]
    static let limit = 2000

    static func make(samples: [Row], sleep: [Row], workouts: [Row], timezone: String,
                     skipped: inout Int) -> [Row] {
        var requests: [Row] = []
        var rows: [String: [Row]] = [:]
        var count = 0
        func flush() {
            if count == 0 { return }
            requests.append(["provider": "IOS_NATIVE", "timezone": timezone,
                             "samples": rows["samples"] ?? [], "sleep": rows["sleep"] ?? [],
                             "workouts": rows["workouts"] ?? []])
            count = 0
            rows = [:]
        }
        func append(_ key: String, _ items: [Row]) {
            for item in items {
                if count == limit { flush() }
                rows[key, default: []].append(item)
                count += 1
            }
        }
        if sleep.count <= limit {
            append("sleep", sleep)
        } else {
            // 与服务端相同，按来源和间隔分场。超出单次限制的一场不能截成两次覆盖上传。
            let formatter = ISO8601DateFormatter()
            let sources = Dictionary(grouping: sleep) { $0["sourceApp"] as? String ?? "" }
            for intervals in sources.values {
                var session: [Row] = []
                var latest = Date.distantPast
                func finishSession() {
                    if session.count > limit {
                        skipped += session.count
                    } else {
                        if session.count + count > limit { flush() }
                        append("sleep", session)
                    }
                    session = []
                }
                for interval in intervals {
                    guard let from = formatter.date(from: interval["start"] as? String ?? ""),
                          let to = formatter.date(from: interval["end"] as? String ?? ""), from < to else {
                        skipped += 1
                        continue
                    }
                    if from.timeIntervalSince(latest) >= 31 * 60 { finishSession() }
                    session.append(interval)
                    latest = max(latest, to)
                }
                finishSession()
            }
        }
        append("workouts", workouts)
        append("samples", samples)
        flush()
        return requests
    }

    static func ownerMatches(_ value: Any?, _ owner: String) -> Bool {
        guard !owner.isEmpty else { return false }
        let id = (value as? NSNumber)?.stringValue ?? (value as? String)
        return id == owner
    }

    static func shouldRefresh(now: TimeInterval, lastAttempt: TimeInterval) -> Bool {
        lastAttempt <= 0 || lastAttempt > now || now - lastAttempt >= 3600
    }
}
