import Foundation

// MARK: - 积分商城接口模型

/// `GET /points/stats` 响应:当前账号的积分余额与签到状态。
struct PointsStats: Decodable, Equatable {
    var balance: Int?
    var checkedToday: Bool?
    var streak: Int?
    var todayPoints: Int?

    static let empty = PointsStats(
        balance: nil,
        checkedToday: nil,
        streak: nil,
        todayPoints: nil
    )
}

/// `POST /points/checkin` 响应:本次签到所得、连续天数与当场结算的新成就。
struct PointsCheckinResult: Decodable {
    let points: Int?
    let streak: Int?
    let balance: Int?
    let achievements: [PointsUnlockedAchievement]?
}

/// 成就结算后被塞进返回值的轻量条目(完整成就信息仍以成就墙接口为准)。
struct PointsUnlockedAchievement: Decodable {
    let code: String
    let icon: String?
    let score: Int?
}

/// 积分商品。`stock == -1` 表示不限量;`perLimit == 0` 表示不限兑;
/// `redeemedCount` 由列表接口聚合返回,和 `perLimit` 一起判断是否已达限兑次数。
struct PointsProduct: Decodable, Identifiable, Equatable {
    let id: Int64
    let name: String
    let icon: String?
    let points: Int
    let stock: Int?
    let perLimit: Int?
    let enabled: Int?
    let redeemedCount: Int?

    var displayIcon: String {
        if let icon, !icon.isEmpty { return icon }
        return "🎁"
    }

    var isEnabled: Bool { (enabled ?? 1) == 1 }

    var perLimitValue: Int { perLimit ?? 0 }

    var redeemedValue: Int { redeemedCount ?? 0 }

    /// 与 Web `soldOut(p)` 一致:已下架 / 已兑完 / 已达每人限兑次数。
    var isSoldOut: Bool {
        !isEnabled || stock == 0 || (perLimitValue > 0 && redeemedValue >= perLimitValue)
    }

    var isRedeemDisabled: Bool {
        !isEnabled || isSoldOut
    }

    func canRedeem(balance: Int?) -> Bool {
        guard let balance else { return false }
        return !isRedeemDisabled && balance >= points
    }
}

/// 兑换记录。`familyOrders()` 带兑换人昵称,`myOrders()` 不带。
struct PointsOrder: Decodable, Identifiable, Equatable {
    let id: Int64
    let productName: String?
    let nickname: String?
    let pointsSpent: Int?
    let status: String?
    let createdAt: String?

    var isRedeemed: Bool { status == "REDEEMED" }
}

/// 新增 / 编辑商品提交体,字段与 Web `editor.form` 去掉 `id` 后的一致。
struct PointsProductPayload: Encodable {
    let name: String
    let icon: String
    let points: Int
    let stock: Int
    let perLimit: Int
    let enabled: Int
}

enum PointsFormat {
    /// 与 Web `row.createdAt?.replace('T', ' ').slice(0, 16)` 一致:"2026-12-26T12:34:56" → "2026-12-26 12:34"。
    static func orderTime(_ raw: String?) -> String {
        guard let raw, !raw.isEmpty else { return "" }
        let normalized = raw.replacingOccurrences(of: "T", with: " ")
        return String(normalized.prefix(16))
    }
}
