import Foundation

// MARK: - 成就墙接口模型

/// 概览里的等级/成就分汇总。字段保持可选,缺失时按 Web 默认值兜底。
struct AchievementSummary: Decodable, Equatable {
    var level: Int?
    var score: Int?
    var unlocked: Int?
    var total: Int?
    var nextLevelScore: Int?

    static let empty = AchievementSummary(
        level: 1,
        score: 0,
        unlocked: 0,
        total: 0,
        nextLevelScore: -1
    )
}

/// 单条成就目录项 + 当前账号实时进度。
struct AchievementItem: Decodable, Identifiable, Equatable {
    let code: String
    let category: String?
    let icon: String?
    let threshold: Int?
    let score: Int?
    let progress: Int?
    let unlocked: Bool?
    let unlockedAt: String?

    var id: String { code }

    var isUnlocked: Bool { unlocked == true }

    var categoryValue: String { category ?? "" }
}

/// 家庭成就榜条目。
struct AchievementRankingRow: Decodable, Equatable {
    let userId: Int64?
    let name: String?
    let avatar: String?
    let unlocked: Int?
    let score: Int?
}

/// 进场结算时新解锁的轻量条目。
struct AchievementUnlocked: Decodable, Equatable {
    let code: String
    let icon: String?
    let score: Int?
}

/// `GET /achievements` 响应。
struct AchievementsOverview: Decodable {
    let summary: AchievementSummary?
    let items: [AchievementItem]?
    let ranking: [AchievementRankingRow]?
    let newlyUnlocked: [AchievementUnlocked]?
}

/// 分类筛选选项。
struct AchievementFilterOption: Identifiable, Equatable {
    let value: String
    let label: String

    var id: String { value }
}

// MARK: - 展示纯逻辑(对应 Web utils/achievements.js)

enum AchievementMath {

    static func levelOf(score: Int) -> Int {
        var result = 1
        for level in AchievementCatalog.levels where score >= level.minScore {
            result = level.level
        }
        return result
    }

    static func levelFloor(_ level: Int) -> Int {
        AchievementCatalog.levels.first { $0.level == level }?.minScore ?? 0
    }

    /// 单条成就进度百分比(0–100,达标封顶;阈值为 0 视为满进度)。
    static func progressPercent(_ item: AchievementItem) -> Int {
        let threshold = item.threshold ?? 0
        let progress = item.progress ?? 0
        if threshold <= 0 { return 100 }
        let raw = Double(progress) / Double(threshold) * 100
        return min(100, max(0, Int(raw.rounded())))
    }

    /// 当前分到下一档之间的百分比(满级返回 100)。
    static func levelProgress(score: Int, level: Int) -> Int {
        let next = AchievementCatalog.nextLevelScore(score)
        if next < 0 { return 100 }
        let floor = levelFloor(level)
        let span = next - floor
        if span <= 0 { return 100 }
        let raw = Double(score - floor) / Double(span) * 100
        return min(100, max(0, Int(raw.rounded())))
    }

    /// 解锁时间只留日期部分:"2026-12-26T12:34:56" → "2026-12-26"。
    static func unlockDate(_ raw: String?) -> String {
        guard let raw, !raw.isEmpty else { return "" }
        let normalized = raw.replacingOccurrences(of: "T", with: " ")
        return String(normalized.prefix(10))
    }
}
