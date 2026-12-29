import Foundation

// MARK: - 概览与既有模型(保留旧名字,按 Web 接口补齐字段)

struct HealthSummaryDay: Decodable, Identifiable {
    let date: String
    let sleepMin: Int?
    let deepMin: Int?
    let stageLevel: String?
    let sleepSource: String?
    let steps: Double?
    let distance: Double?
    let activeEnergy: Double?
    let exerciseMin: Double?
    let restingHr: Double?

    var id: String { date }
}

struct HealthLatestValue: Decodable {
    let value: Double?
    let unit: String?
    let startTime: String?
    let source: String?
}

struct HealthSummary: Decodable {
    let hasData: Bool?
    let days: Int?
    let items: [HealthSummaryDay]?
    /// 后端未采集某指标时该键值为 null,用双层可选才能正常解码。
    let latest: [String: HealthLatestValue?]?
}

struct HealthSleepItem: Decodable, Identifiable {
    let id: Int64
    let sleepDate: String?
    let stageLevel: String?
    let totalMin: Int?
    let deepMin: Int?
    let lightMin: Int?
    let remMin: Int?
    let awakeMin: Int?
    let startTime: String?
    let endTime: String?
    let source: String?
    let provider: String?

    /// 与 Web `sleepText` 同口径:≥1 小时「x 小时 y 分」,否则「n 分钟」。
    var durationText: String {
        HealthCatalog.sleepText(totalMin)
    }
}

struct HealthSleepResponse: Decodable {
    let from: String?
    let to: String?
    let items: [HealthSleepItem]?
}

struct HealthSleepStage: Decodable, Identifiable {
    let stage: String?
    let startTime: String?
    let endTime: String?
    let durationMin: Int?

    var id: String { "\(stage ?? "")|\(startTime ?? "")|\(endTime ?? "")" }
}

struct HealthSleepStagesResponse: Decodable {
    let sleep: HealthSleepItem?
    let stages: [HealthSleepStage]?
}

struct HealthSleepStatBucket: Decodable, Identifiable {
    let date: String?
    let month: String?
    let nights: Int?
    let totalMin: Double?
    let avgMin: Double?

    var id: String { date ?? month ?? UUID().uuidString }
}

struct HealthSleepStatsResponse: Decodable {
    let from: String?
    let to: String?
    let bucket: String?
    let buckets: [HealthSleepStatBucket]?
}

struct HealthMetricPoint: Decodable, Identifiable {
    let date: String?
    let startTime: String?
    let endTime: String?
    let value: Double?
    let min: Double?
    let max: Double?
    let count: Int?

    var id: String { "\(date ?? startTime ?? endTime ?? "")|\(value ?? 0)" }
}

struct HealthMetricResponse: Decodable {
    let userId: Int64?
    let metric: String?
    let unit: String?
    let period: String?
    let bucket: String?
    let from: String?
    let to: String?
    let points: [HealthMetricPoint]?
}

struct HealthWorkout: Decodable, Identifiable {
    let id: Int64
    let type: String?
    let startTime: String?
    let endTime: String?
    let durationMin: Int?
    let distanceKm: Double?
    let energyKcal: Double?
    let avgHr: Double?
    let source: String?
    let provider: String?
}

struct HealthWorkoutResponse: Decodable {
    let from: String?
    let to: String?
    let items: [HealthWorkout]?
}

struct HealthShareItem: Decodable, Identifiable {
    let id: Int64
    let token: String?
    let path: String?
    let cards: [String]?
    let includeSensitive: Bool?
    let anchorDate: String?
    let createdAt: String?
    let expireAt: String?
    let remainingDays: Int?
    let viewCount: Int?
}

struct HealthShareRequest: Encodable {
    var cards: [String]?
    var includeSensitive: Bool?
    var date: String?
}

struct HealthConsent: Decodable {
    let reproductive: Bool?
}

struct HealthConsentRequest: Encodable {
    let reproductive: Bool
    let clearData: Bool?
}

struct HealthTokenItem: Decodable, Identifiable {
    let id: Int64
    let name: String?
    let tokenPrefix: String?
    let lastUsedAt: String?
    let lastIngestAt: String?
    let revoked: Bool?
    let createdAt: String?
}

struct HealthTokenList: Decodable {
    let tokens: [HealthTokenItem]?
}

struct HealthTokenCreated: Decodable {
    let id: Int64?
    let name: String?
    let token: String?
    let tokenPrefix: String?
}

struct HealthTokenRequest: Encodable {
    let name: String?
}

struct HealthOverviewResponse: Decodable {
    let userId: Int64?
    let date: String?
    let sleep: HealthSleepItem?
    let metrics: [HealthOverviewMetric]?
    let hasData: Bool?
}

struct HealthOverviewMetric: Decodable, Identifiable {
    let metric: String?
    let value: Double?
    let unit: String?
    let startTime: String?
    let source: String?

    var id: String { metric ?? UUID().uuidString }
}

// MARK: - 报表

/// 序列项与异常提醒项共用后端 `items` 键,这里合并成一个宽松结构:
/// 序列项带 date/value;提醒项带 metric/level/value/unit/refLow/refHigh/baseline/reason。
struct HealthReportItem: Decodable, Identifiable {
    let date: String?
    let selectedSource: String?
    let sourceCount: Int?
    let value: Double?
    let metric: String?
    let level: String?
    let unit: String?
    let refLow: Double?
    let refHigh: Double?
    let baseline: Double?
    let reason: String?

    var id: String {
        if let date, let metric { return "\(metric)|\(date)" }
        if let date { return date }
        return "\(metric ?? "")|\(level ?? "")|\(value ?? 0)"
    }
}

struct HealthReportPoint: Decodable, Identifiable {
    let startTime: String?
    let value: Double?
    let min: Double?
    let max: Double?

    var id: String { "\(startTime ?? "")|\(value ?? 0)" }
}

struct HealthReportCard: Decodable, Identifiable {
    let id: String
    let hasData: Bool?
    let ok: Bool?
    let date: String?
    let from: String?
    let to: String?
    let metric: String?
    let unit: String?
    let total: Double?
    let avg: Double?
    let min: Double?
    let max: Double?
    let latest: Double?
    let change: Double?
    let items: [HealthReportItem]?
    let points: [HealthReportPoint]?
    let sleep: HealthSleepItem?
    let stages: [HealthSleepStage]?
}

struct HealthReport: Decodable {
    let anchorDate: String?
    let latestDate: String?
    let cards: [HealthReportCard]?

    var hasSyncedData: Bool {
        !(latestDate ?? "").isEmpty || (cards ?? []).contains { $0.hasData == true }
    }
}

struct HealthSharedShare: Decodable {
    let ownerName: String?
    let expireAt: String?
    let anchorDate: String?
}

struct HealthSharedResponse: Decodable {
    let share: HealthSharedShare?
    let report: HealthReport?
}

struct HealthViewLogItem: Decodable, Identifiable {
    private let recordID: Int64?
    let viewerId: Int64?
    let viewerName: String?
    let viewedAt: String?
    let action: String?

    private enum CodingKeys: String, CodingKey {
        case recordID = "id"
        case viewerId, viewerName, viewedAt, action
    }

    var id: String { "\(recordID ?? 0)|\(viewedAt ?? "")|\(viewerId ?? 0)" }
}

struct HealthViewLogResponse: Decodable {
    let items: [HealthViewLogItem]?
}

// MARK: - 导入导出

/// `/health/ingest` 请求体(Apple Health XML 导入用)。
struct HealthIngestSample: Encodable {
    var metric: String
    var period: String?
    var date: String?
    var at: String?
    var start: String?
    var end: String?
    var value: Double
    var source: String?
    var sourceApp: String?
}

struct HealthIngestSleep: Encodable {
    var start: String
    var end: String
    var stage: String
    var source: String?
    var sourceApp: String?
}

struct HealthIngestWorkout: Encodable {
    var type: String
    var start: String
    var end: String
    var durationMin: Double?
    var distanceKm: Double?
    var energyKcal: Double?
    var avgHr: Double?
    var source: String?
    var sourceApp: String?
}

struct HealthIngestRequest: Encodable {
    var provider: String
    var timezone: String
    var samples: [HealthIngestSample]?
    var sleep: [HealthIngestSleep]?
    var workouts: [HealthIngestWorkout]?
}

struct HealthIngestResult: Decodable {
    let accepted: Int?
    let duplicated: Int?
    let rejected: Int?
    let skipped: Int?
}
