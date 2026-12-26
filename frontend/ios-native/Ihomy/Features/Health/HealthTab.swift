import Foundation

/// 报表点击和站内链接使用同一份分组，指标顺序与 Web TAB_METRICS 保持一致。
enum HealthTab: String, CaseIterable, Identifiable {
    case report, sleep, vitals, activity, body

    var id: String { rawValue }

    var title: String {
        switch self {
        case .report: return "报表"
        case .sleep: return "睡眠"
        case .vitals: return "体征"
        case .activity: return "活动"
        case .body: return "身体"
        }
    }

    private static let activityMetrics: [String] = [
        "STEPS", "DISTANCE", "ACTIVE_ENERGY", "TOTAL_ENERGY", "EXERCISE_MIN", "STAND_TIME_MIN",
        "STAND_HOUR", "MINDFUL_MIN", "FLIGHTS", "WALKING_SPEED", "WALKING_STEP_LENGTH",
        "WALKING_DOUBLE_SUPPORT", "WALKING_ASYMMETRY", "WALKING_STEADINESS", "RUNNING_SPEED",
        "RUNNING_POWER", "RUNNING_STRIDE_LENGTH", "RUNNING_CADENCE",
        "RUNNING_GROUND_CONTACT_TIME", "RUNNING_VERTICAL_OSCILLATION"
    ]

    private static let vitalMetrics: [String] = [
        "HEART_RATE", "RESTING_HR", "HEART_RATE_RECOVERY", "HRV", "SPO2", "BODY_TEMP",
        "BASAL_TEMP", "BLOOD_GLUCOSE", "BP_SYSTOLIC", "BP_DIASTOLIC", "RESP_RATE", "VO2MAX",
        "HEADPHONE_AUDIO", "AMBIENT_AUDIO"
    ]

    private static let bodyMetrics: [String] = ["WEIGHT", "BODY_FAT", "BMI", "HEIGHT", "WAIST"]

    var metrics: [String] {
        switch self {
        case .activity: return Self.activityMetrics
        case .vitals: return Self.vitalMetrics
        case .body: return Self.bodyMetrics
        case .sleep, .report: return []
        }
    }

    var defaultMetric: String { metrics.first ?? "" }

    func validMetric(_ candidate: String?) -> String? {
        guard let code = candidate?.uppercased(), metrics.contains(code) else { return nil }
        return code
    }
}
