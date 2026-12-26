import Foundation
import SwiftUI

// MARK: - 指标目录(与 Web utils/healthMetrics.js 同口径)

struct HealthMetricDef: Sendable {
    let code: String
    let period: String   // DAY / POINT / SESSION
    let unit: String
    let digits: Int
    let name: String
}

enum HealthCatalog {
    static let metrics: [String: HealthMetricDef] = {
        func item(_ code: String, _ period: String, _ unit: String, _ digits: Int, _ name: String) -> (String, HealthMetricDef) {
            (code, HealthMetricDef(code: code, period: period, unit: unit, digits: digits, name: name))
        }
        let rows: [(String, HealthMetricDef)] = [
            item("SLEEP", "SESSION", "min", 0, "睡眠"),
            item("STEPS", "DAY", "", 0, "步数"),
            item("DISTANCE", "DAY", "km", 1, "距离"),
            item("ACTIVE_ENERGY", "DAY", "kcal", 0, "活动能量"),
            item("TOTAL_ENERGY", "DAY", "kcal", 0, "总能量"),
            item("FLIGHTS", "DAY", "", 0, "爬楼层数"),
            item("EXERCISE_MIN", "DAY", "min", 0, "锻炼时长"),
            item("STAND_HOUR", "DAY", "h", 1, "站立小时"),
            item("STAND_TIME_MIN", "DAY", "min", 0, "站立分钟"),
            item("MINDFUL_MIN", "DAY", "min", 0, "正念"),
            item("HEART_RATE", "POINT", "bpm", 0, "心率"),
            item("RESTING_HR", "DAY", "bpm", 0, "静息心率"),
            item("HEART_RATE_RECOVERY", "DAY", "bpm", 0, "运动后 1 分钟心率恢复"),
            item("HRV", "DAY", "ms", 0, "心率变异性"),
            item("SPO2", "POINT", "%", 0, "血氧"),
            item("RESP_RATE", "DAY", "次/分", 1, "呼吸频率"),
            item("BODY_TEMP", "POINT", "°C", 1, "体温"),
            item("BASAL_TEMP", "DAY", "°C", 2, "基础体温"),
            item("BLOOD_GLUCOSE", "POINT", "mmol/L", 1, "血糖"),
            item("BP_SYSTOLIC", "POINT", "mmHg", 0, "收缩压"),
            item("BP_DIASTOLIC", "POINT", "mmHg", 0, "舒张压"),
            item("WEIGHT", "POINT", "kg", 1, "体重"),
            item("BODY_FAT", "POINT", "%", 1, "体脂率"),
            item("BMI", "POINT", "", 1, "体质指数"),
            item("HEIGHT", "POINT", "cm", 0, "身高"),
            item("WAIST", "POINT", "cm", 1, "腰围"),
            item("WALKING_SPEED", "DAY", "km/h", 1, "步行速度"),
            item("WALKING_STEP_LENGTH", "DAY", "cm", 1, "步行步长"),
            item("WALKING_DOUBLE_SUPPORT", "DAY", "%", 1, "双脚支撑时间"),
            item("WALKING_ASYMMETRY", "DAY", "%", 1, "步行不对称"),
            item("WALKING_STEADINESS", "DAY", "%", 1, "步行稳定性"),
            item("HEADPHONE_AUDIO", "DAY", "dB", 0, "耳机音量"),
            item("AMBIENT_AUDIO", "DAY", "dB", 0, "环境音量"),
            item("VO2MAX", "DAY", "ml/kg/min", 1, "最大摄氧量"),
            item("RUNNING_SPEED", "DAY", "km/h", 2, "跑步速度"),
            item("RUNNING_POWER", "DAY", "W", 0, "跑步功率"),
            item("RUNNING_STRIDE_LENGTH", "DAY", "m", 2, "跑步步长"),
            item("RUNNING_GROUND_CONTACT_TIME", "DAY", "ms", 0, "跑步触地时间"),
            item("RUNNING_VERTICAL_OSCILLATION", "DAY", "cm", 1, "跑步垂直振幅"),
            item("RUNNING_CADENCE", "DAY", "步/分", 0, "跑步步频"),
            item("MENSTRUAL_FLOW", "DAY", "", 0, "经期")
        ]
        return Dictionary(uniqueKeysWithValues: rows)
    }()

    static let activityMetrics: [String] = [
        "STEPS", "DISTANCE", "ACTIVE_ENERGY", "TOTAL_ENERGY", "EXERCISE_MIN", "STAND_TIME_MIN",
        "STAND_HOUR", "MINDFUL_MIN", "FLIGHTS", "WALKING_SPEED", "WALKING_STEP_LENGTH",
        "WALKING_DOUBLE_SUPPORT", "WALKING_ASYMMETRY", "WALKING_STEADINESS", "RUNNING_SPEED",
        "RUNNING_POWER", "RUNNING_STRIDE_LENGTH", "RUNNING_CADENCE",
        "RUNNING_GROUND_CONTACT_TIME", "RUNNING_VERTICAL_OSCILLATION"
    ]

    static let vitalMetrics: [String] = [
        "HEART_RATE", "RESTING_HR", "HEART_RATE_RECOVERY", "HRV", "SPO2", "BODY_TEMP",
        "BASAL_TEMP", "BLOOD_GLUCOSE", "BP_SYSTOLIC", "BP_DIASTOLIC", "RESP_RATE", "VO2MAX",
        "HEADPHONE_AUDIO", "AMBIENT_AUDIO"
    ]

    static let bodyMetrics: [String] = ["WEIGHT", "BODY_FAT", "BMI", "HEIGHT", "WAIST"]

    static func metricDef(_ code: String?) -> HealthMetricDef? {
        guard let code else { return nil }
        return metrics[code.uppercased()]
    }

    static func metricName(_ code: String?) -> String {
        guard let code, !code.isEmpty else { return "—" }
        return metricDef(code)?.name ?? code
    }

    static func metricUnit(_ code: String?) -> String {
        metricDef(code)?.unit ?? ""
    }

    static func periodOf(_ code: String?) -> String {
        metricDef(code)?.period ?? "DAY"
    }

    static func formatMetric(_ code: String?, _ value: Double?) -> String {
        guard let value, value.isFinite else { return "—" }
        let digits = metricDef(code)?.digits ?? 0
        return String(format: "%.\(digits)f", value)
    }

    static func withUnit(_ code: String?, _ text: String) -> String {
        let unit = metricUnit(code)
        if unit.isEmpty || text == "—" { return text }
        return "\(text) \(unit)"
    }

    static func trendValue(_ code: String?, _ value: Double?) -> String {
        withUnit(code, formatMetric(code, value))
    }

    // MARK: 睡眠

    static func sleepHM(_ min: Double?) -> (h: Int, m: Int)? {
        guard let min, min.isFinite else { return nil }
        let total = max(0, Int(min.rounded()))
        var h = total / 60
        var m = total % 60
        if m == 60 { h += 1; m = 0 }
        return (h, m)
    }

    static func sleepText(_ min: Double?) -> String {
        guard let hm = sleepHM(min) else { return "—" }
        return hm.h > 0 ? "\(hm.h) 小时 \(hm.m) 分" : "\(hm.m) 分钟"
    }

    static func sleepText(_ min: Int?) -> String {
        sleepText(min.map(Double.init))
    }

    static func stackBar(_ night: HealthSleepItem) -> [(code: String, minutes: Double, pct: Double)] {
        let parts: [(String, Double)] = [
            ("DEEP", Double(night.deepMin ?? 0)),
            ("LIGHT", Double(night.lightMin ?? 0)),
            ("REM", Double(night.remMin ?? 0)),
            ("AWAKE", Double(night.awakeMin ?? 0))
        ]
        let total = parts.reduce(0) { $0 + $1.1 }
        guard total > 0 else { return [] }
        return parts.filter { $0.1 > 0 }.map { (code: $0.0, minutes: $0.1, pct: $0.1 / total * 100) }
    }

    static let stageOrder: [(code: String, name: String)] = [
        ("AWAKE", "清醒"), ("REM", "快速眼动"), ("LIGHT", "核心睡眠"), ("DEEP", "深睡"),
        ("INBED", "在床"), ("UNKNOWN", "未分期")
    ]

    static func stageName(_ code: String?) -> String {
        let key = (code ?? "").uppercased()
        return stageOrder.first(where: { $0.code == key })?.name ?? "未分期"
    }

    static func stageColor(_ code: String?, palette: ThemePalette) -> Color {
        let key = (code ?? "").uppercased()
        if palette.isWarmDusk {
            switch key {
            case "DEEP": return Color(hex: 0x4F86B8)
            case "LIGHT": return Color(hex: 0x8FBCDA)
            case "REM": return Color(hex: 0xA99DD0)
            case "AWAKE": return Color(hex: 0xE2A184)
            case "INBED": return Color(hex: 0x8C8779)
            default: return Color(hex: 0x7D7668)
            }
        }
        switch key {
        case "DEEP": return Color(hex: 0x2F4F6F)
        case "LIGHT": return Color(hex: 0x6F9BB8)
        case "REM": return Color(hex: 0x8A7FB0)
        case "AWAKE": return Color(hex: 0xD08A6A)
        case "INBED": return Color(hex: 0xA8A294)
        default: return Color(hex: 0xB5AC9F)
        }
    }

    // MARK: 训练

    static let workoutTypes: [(code: String, name: String)] = [
        ("WALKING", "步行"), ("RUNNING", "跑步"), ("CYCLING", "骑行"), ("HIKING", "徒步"),
        ("SWIMMING", "游泳"), ("BADMINTON", "羽毛球"), ("BASKETBALL", "篮球"), ("FOOTBALL", "足球"),
        ("STRENGTH", "力量训练"), ("YOGA", "瑜伽"), ("CARDIO", "有氧训练"), ("MIND_BODY", "身心练习"),
        ("OTHER", "其他运动")
    ]

    static func workoutLabel(_ code: String?) -> String {
        let key = (code ?? "").uppercased()
        if key.isEmpty { return "—" }
        return workoutTypes.first(where: { $0.code == key })?.name ?? key
    }

    static func providerLabel(_ provider: String?) -> String {
        switch (provider ?? "").uppercased() {
        case "SHORTCUT": return "快捷指令"
        case "HEALTH_CONNECT": return "Health Connect"
        case "IOS_NATIVE": return "iOS 原生"
        default: return provider ?? ""
        }
    }

    // MARK: 文本与时间

    private static let isoDayFormatter: DateFormatter = {
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.dateFormat = "yyyy-MM-dd"
        return f
    }()

    private static let dateTimeFormatters: [DateFormatter] = {
        let patterns = ["yyyy-MM-dd'T'HH:mm:ss.SSS", "yyyy-MM-dd'T'HH:mm:ss", "yyyy-MM-dd'T'HH:mm", "yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd HH:mm"]
        return patterns.map { pattern in
            let f = DateFormatter()
            f.locale = Locale(identifier: "en_US_POSIX")
            f.dateFormat = pattern
            return f
        }
    }()

    static func parseDay(_ value: String?) -> Date? {
        guard let raw = value, raw.count >= 10 else { return nil }
        return isoDayFormatter.date(from: String(raw.prefix(10)))
    }

    static func parseDateTime(_ value: String?) -> Date? {
        guard let value, !value.isEmpty else { return nil }
        let trimmed = value.trimmingCharacters(in: .whitespacesAndNewlines)
        for formatter in dateTimeFormatters {
            if let date = formatter.date(from: trimmed) { return date }
        }
        if trimmed.count == 10 { return isoDayFormatter.date(from: trimmed) }
        return nil
    }

    /// 入睡/时刻文本:ISO 本地时间 → HH:MM;失败返回「—」。
    static func clockText(_ value: String?) -> String {
        guard let value, !value.isEmpty else { return "—" }
        if let range = value.range(of: #"T(\d{2}):(\d{2})"#, options: .regularExpression) {
            let hit = String(value[range]).dropFirst()
            return String(hit.prefix(5))
        }
        if let date = parseDateTime(value) {
            let c = Calendar.current.dateComponents([.hour, .minute], from: date)
            return String(format: "%02d:%02d", c.hour ?? 0, c.minute ?? 0)
        }
        return "—"
    }

    /// 日期短标签 M/D(图表横轴)。
    static func dayLabel(_ value: String?) -> String {
        guard let value, !value.isEmpty else { return "" }
        let text = String(value.prefix(10))
        let parts = text.split(separator: "-")
        if parts.count == 3, let m = Int(parts[1]), let d = Int(parts[2]) {
            return "\(m)/\(d)"
        }
        if let date = parseDateTime(value) {
            let c = Calendar.current.dateComponents([.month, .day], from: date)
            return "\(c.month ?? 1)/\(c.day ?? 1)"
        }
        return text
    }

    static func nightLabel(_ value: String?) -> String {
        guard let value, !value.isEmpty else { return "—" }
        return dayLabel(value)
    }

    static func isoText(_ value: String?) -> String {
        guard let value, value.count >= 10 else { return "—" }
        return String(value.prefix(10))
    }
}

// MARK: - 报表卡片目录

struct HealthReportCardMeta: Sendable, Identifiable {
    let id: String
    let title: String
    let group: String
    let sensitive: Bool
    let detailTab: String?
    let detailMetric: String?
}

enum HealthReportCatalog {
    static let cards: [HealthReportCardMeta] = [
        HealthReportCardMeta(id: "sleep_last", title: "最近一晚睡眠", group: "sleep", sensitive: false, detailTab: "sleep", detailMetric: nil),
        HealthReportCardMeta(id: "steps_7d", title: "近 7 天步数", group: "activity", sensitive: false, detailTab: "activity", detailMetric: "STEPS"),
        HealthReportCardMeta(id: "energy_7d", title: "近 7 天活动消耗", group: "activity", sensitive: false, detailTab: "activity", detailMetric: "ACTIVE_ENERGY"),
        HealthReportCardMeta(id: "hr_day", title: "最近一天心率", group: "vitals", sensitive: false, detailTab: "vitals", detailMetric: "HEART_RATE"),
        HealthReportCardMeta(id: "alerts", title: "异常提醒", group: "alerts", sensitive: false, detailTab: nil, detailMetric: nil),
        HealthReportCardMeta(id: "sleep_7d", title: "近 7 天睡眠", group: "sleep", sensitive: false, detailTab: "sleep", detailMetric: nil),
        HealthReportCardMeta(id: "exercise_7d", title: "近 7 天锻炼时长", group: "activity", sensitive: false, detailTab: "activity", detailMetric: "EXERCISE_MIN"),
        HealthReportCardMeta(id: "distance_7d", title: "近 7 天距离", group: "activity", sensitive: false, detailTab: "activity", detailMetric: "DISTANCE"),
        HealthReportCardMeta(id: "resting_hr_7d", title: "近 7 天静息心率", group: "vitals", sensitive: false, detailTab: "vitals", detailMetric: "RESTING_HR"),
        HealthReportCardMeta(id: "hrv_7d", title: "近 7 天心率变异性", group: "vitals", sensitive: false, detailTab: "vitals", detailMetric: "HRV"),
        HealthReportCardMeta(id: "spo2_day", title: "最近一天血氧", group: "vitals", sensitive: false, detailTab: "vitals", detailMetric: "SPO2"),
        HealthReportCardMeta(id: "weight_trend", title: "体重趋势", group: "body", sensitive: false, detailTab: "body", detailMetric: "WEIGHT"),
        HealthReportCardMeta(id: "menstrual_7d", title: "近 7 天经期", group: "body", sensitive: true, detailTab: nil, detailMetric: nil)
    ]

    static let groupOrder = ["sleep", "activity", "vitals", "body", "alerts"]

    static let defaultCards = ["sleep_last", "steps_7d", "energy_7d", "hr_day", "alerts"]

    static let seriesCards: Set<String> = ["sleep_7d", "steps_7d", "energy_7d", "exercise_7d", "distance_7d", "resting_hr_7d", "hrv_7d", "menstrual_7d"]
    static let lineSeries: Set<String> = ["resting_hr_7d", "hrv_7d"]
    static let pointCards: Set<String> = ["hr_day", "spo2_day"]
    static let wideCards: Set<String> = ["sleep_last", "alerts"]

    static func meta(_ id: String?) -> HealthReportCardMeta? {
        guard let id else { return nil }
        return cards.first(where: { $0.id == id })
    }

    static func title(_ id: String?) -> String {
        guard let id else { return "" }
        return meta(id)?.title ?? id
    }

    static func isSensitive(_ id: String) -> Bool {
        meta(id)?.sensitive ?? false
    }

    static func groupTitle(_ key: String) -> String {
        switch key {
        case "sleep": return "睡眠"
        case "activity": return "活动"
        case "vitals": return "体征"
        case "body": return "身体"
        case "alerts": return "提醒"
        default: return key
        }
    }

    static func sanitize(_ raw: [String]?) -> [String] {
        let out = shareableCards(raw ?? [], allowSensitive: true)
        return out.isEmpty ? defaultCards : out
    }

    // 分享没有默认指标，过滤后为空时必须等用户明确选择。
    static func shareableCards(_ raw: [String], allowSensitive: Bool) -> [String] {
        var out: [String] = []
        for id in raw {
            if let card = meta(id), (allowSensitive || !card.sensitive), !out.contains(id) {
                out.append(id)
            }
        }
        return out
    }

    struct Section: Identifiable {
        let key: String
        let cards: [HealthReportCard]
        var id: String { key }
    }

    static func group(_ cards: [HealthReportCard]) -> [Section] {
        var map: [String: [HealthReportCard]] = [:]
        for card in cards {
            guard let meta = meta(card.id) else { continue }
            map[meta.group, default: []].append(card)
        }
        return groupOrder.compactMap { key in
            guard let list = map[key], !list.isEmpty else { return nil }
            return Section(key: key, cards: list)
        }
    }
}

// MARK: - 时间范围

enum HealthRangeUtil {
    static let maxRangeDays = 366
    static let sessionMaxDays = 62
    static let pointBucketDays = 2

    static let rangePresets: [(key: String, days: Int)] = [
        ("today", 1), ("d7", 7), ("d14", 14), ("d30", 30), ("d90", 90), ("d365", 365)
    ]

    static var today: String { IhomyDate.string(Date()) }

    static func shiftDay(_ base: String, _ delta: Int) -> String {
        guard let date = HealthCatalog.parseDay(base) else { return base }
        let next = Calendar.current.date(byAdding: .day, value: delta, to: date) ?? date
        return IhomyDate.string(next)
    }

    static func spanDays(_ from: String, _ to: String) -> Int {
        guard let a = HealthCatalog.parseDay(from), let b = HealthCatalog.parseDay(to) else { return 1 }
        let diff = abs(IhomyDate.daysBetween(from: a, to: b))
        return diff + 1
    }

    static func presetRange(days: Int, today base: String? = nil) -> (from: String, to: String) {
        let to = base ?? today
        let from = shiftDay(to, -(max(1, days) - 1))
        return (from, to)
    }

    static func clampRange(from: String, to: String, today base: String? = nil) -> (from: String, to: String, clamped: Bool) {
        var a = String(from.prefix(10))
        var b = String(to.prefix(10))
        let now = base ?? today
        if a.isEmpty && b.isEmpty {
            let range = presetRange(days: 14, today: now)
            return (range.from, range.to, false)
        }
        if a.isEmpty { a = b }
        if b.isEmpty { b = a }
        if a > b { swap(&a, &b) }
        var clamped = false
        if b > now {
            b = now
            clamped = true
        }
        if a > b {
            a = b
            clamped = true
        }
        if spanDays(a, b) > maxRangeDays {
            a = shiftDay(b, -(maxRangeDays - 1))
            clamped = true
        }
        return (a, b, clamped)
    }

    static func bucketFor(period: String, from: String, to: String) -> String {
        if period != "POINT" { return "DAY" }
        return spanDays(from, to) > pointBucketDays ? "DAY" : "POINT"
    }

    static func dateGrid(from: String, to: String) -> [String] {
        guard let a = HealthCatalog.parseDay(from), let b = HealthCatalog.parseDay(to), a <= b else { return [] }
        let count = spanDays(from, to)
        return (0..<count).map { shiftDay(from, $0) }
    }
}

// MARK: - 图表几何(对应 Web healthChart.js)

struct HealthChartBar: Identifiable {
    let i: Int
    let x: Double
    let y: Double
    let w: Double
    let h: Double
    var id: Int { i }
}

struct HealthChartDot: Identifiable {
    let i: Int
    let x: Double
    let y: Double
    var id: Int { i }
}

struct HealthChartTick: Identifiable {
    let x: Double
    let label: String
    var id: String { "\(label)@\(Int(x.rounded()))" }
}

struct HealthChartGridLine: Identifiable {
    let y: Double
    let label: String
    var id: String { "\(label)@\(Int(y.rounded()))" }
}

struct HealthChartBandPoint {
    let min: Double?
    let max: Double?
}

struct HealthSleepAxis {
    let from: Double
    let to: Double
    let span: Double
}

struct HealthSleepLaneBar: Identifiable {
    let id = UUID()
    let code: String
    let x: Double
    let y: Double
    let w: Double
    let h: Double
    let from: Double
    let to: Double
    let minutes: Int?
}

struct HealthBedtimeDot: Identifiable {
    let i: Int
    let x: Double
    let y: Double
    var id: Int { i }
}

enum HealthChartGeometry {
    static let w = 360.0
    static let h = 150.0
    static let padL = 34.0
    static let padR = 10.0
    static let padT = 12.0
    static let padB = 24.0
    static var innerW: Double { w - padL - padR }
    static var innerH: Double { h - padT - padB }
    static let bedMax = 720.0

    static let laneW = 360.0
    static let laneH = 160.0
    static let lanePadL = 48.0
    static let lanePadR = 10.0
    static let lanePadT = 8.0
    static let lanePadB = 22.0
    static let laneRowH = 30.0
    static let laneRowGap = 2.0
    static let laneRows = ["AWAKE", "REM", "LIGHT", "DEEP"]
    static var laneInnerW: Double { laneW - lanePadL - lanePadR }

    static func axisMax(_ values: [Double], floor: Double = 1) -> Double {
        let maxValue = max(floor, values.filter { $0.isFinite }.max() ?? floor)
        guard maxValue > 0 else { return floor }
        let pow10 = pow(10, log10(maxValue).rounded(.down))
        let n = maxValue / pow10
        let step: Double = n <= 1 ? 1 : (n <= 2 ? 2 : (n <= 5 ? 5 : 10))
        return (step * pow10 * 100).rounded() / 100
    }

    static func xAt(_ i: Int, _ n: Int) -> Double {
        if n <= 1 { return padL + innerW / 2 }
        return padL + innerW * Double(i) / Double(n - 1)
    }

    static func yAt(_ value: Double, _ maxValue: Double) -> Double {
        let clamped = max(0, min(value, maxValue))
        return h - padB - innerH * clamped / (maxValue == 0 ? 1 : maxValue)
    }

    static func gridLines(_ maxValue: Double) -> [HealthChartGridLine] {
        [0, 0.25, 0.5, 0.75, 1].map { r in
            let v = maxValue * r
            let label: String
            if maxValue >= 100 { label = String(Int(v.rounded())) }
            else if maxValue >= 10 { label = String(format: "%.0f", v) }
            else { label = String(format: "%.1f", v) }
            return HealthChartGridLine(y: yAt(v, maxValue), label: label)
        }
    }

    static func xTicks(_ labels: [String], count: Int = 7) -> [HealthChartTick] {
        let n = labels.count
        guard n > 0 else { return [] }
        let step = max(1, Int(ceil(Double(n) / Double(count))))
        var idx: [Int] = []
        var i = 0
        while i < n {
            idx.append(i)
            i += step
        }
        if idx.last != n - 1 { idx.append(n - 1) }
        return idx.map { HealthChartTick(x: xAt($0, n), label: labels[$0]) }
    }

    static func indexAtX(_ x: Double, _ n: Int, mode: String = "line") -> Int {
        guard n > 0 else { return -1 }
        if n == 1 { return 0 }
        if mode == "bar" {
            let slot = innerW / Double(n)
            let i = Int(floor((x - padL) / slot))
            return max(0, min(n - 1, i))
        }
        let ratio = (x - padL) / innerW
        let i = Int((ratio * Double(n - 1)).rounded())
        return max(0, min(n - 1, i))
    }

    static func slotCenterX(_ i: Int, _ n: Int) -> Double {
        guard n > 0 else { return padL }
        let slot = innerW / Double(n)
        return padL + slot * Double(i) + slot / 2
    }

    static func bars(_ values: [Double?], maxValue: Double, ratio: Double = 0.55) -> [HealthChartBar] {
        let n = values.count
        let slot = n > 0 ? innerW / Double(n) : innerW
        let width = max(4, slot * ratio)
        var out: [HealthChartBar] = []
        for (i, value) in values.enumerated() {
            guard let value, value.isFinite else { continue }
            let y = yAt(value, maxValue)
            out.append(HealthChartBar(
                i: i,
                x: padL + slot * Double(i) + (slot - width) / 2,
                y: y,
                w: width,
                h: h - padB - y
            ))
        }
        return out
    }

    /// 折线分段(缺数据处断开,不连成假直线)。
    static func lineRuns(_ values: [Double?], maxValue: Double) -> [[CGPoint]] {
        let n = values.count
        var runs: [[CGPoint]] = []
        var current: [CGPoint] = []
        for (i, value) in values.enumerated() {
            guard let value, value.isFinite else {
                if current.count > 1 { runs.append(current) }
                current = []
                continue
            }
            current.append(CGPoint(x: xAt(i, n), y: yAt(value, maxValue)))
        }
        if current.count > 1 { runs.append(current) }
        return runs
    }

    static func dots(_ values: [Double?], maxValue: Double) -> [HealthChartDot] {
        let n = values.count
        var out: [HealthChartDot] = []
        for (i, value) in values.enumerated() {
            guard let value, value.isFinite else { continue }
            out.append(HealthChartDot(i: i, x: xAt(i, n), y: yAt(value, maxValue)))
        }
        return out
    }

    static func bandRuns(_ points: [HealthChartBandPoint], maxValue: Double) -> [[CGPoint]] {
        let n = points.count
        var runs: [[Int]] = []
        var cur: [Int] = []
        for (i, p) in points.enumerated() {
            guard p.min != nil, p.max != nil else {
                if cur.count > 1 { runs.append(cur) }
                cur = []
                continue
            }
            cur.append(i)
        }
        if cur.count > 1 { runs.append(cur) }
        return runs.map { idx in
            let top = idx.map { CGPoint(x: xAt($0, n), y: yAt(points[$0].max ?? 0, maxValue)) }
            let bottom = idx.reversed().map { CGPoint(x: xAt($0, n), y: yAt(points[$0].min ?? 0, maxValue)) }
            return top + bottom
        }
    }

    static func avgOf(_ values: [Double?]) -> Double? {
        let list = values.compactMap { $0 }.filter { $0.isFinite }
        guard !list.isEmpty else { return nil }
        return list.reduce(0, +) / Double(list.count)
    }

    // MARK: 入睡时刻

    static func bedtimeOffset(_ startTime: String?) -> Double? {
        let clock = HealthCatalog.clockText(startTime)
        guard clock != "—" else { return nil }
        let parts = clock.split(separator: ":").compactMap { Int($0) }
        guard parts.count == 2 else { return nil }
        let mins = parts[0] * 60 + parts[1]
        if mins >= 18 * 60 { return Double(mins - 18 * 60) }
        if mins <= 6 * 60 { return Double(mins + 6 * 60) }
        return nil
    }

    static func endOffset(_ endTime: String?) -> Double? {
        let clock = HealthCatalog.clockText(endTime)
        guard clock != "—" else { return nil }
        let parts = clock.split(separator: ":").compactMap { Int($0) }
        guard parts.count == 2 else { return nil }
        var mins = parts[0] * 60 + parts[1]
        if mins < 18 * 60 { mins += 24 * 60 }
        return Double(mins - 18 * 60)
    }

    static func bedtimeTicks() -> [(v: Double, label: String)] {
        stride(from: 0, through: Int(bedMax), by: 120).map { v in
            let mins = (18 * 60 + v) % (24 * 60)
            return (Double(v), String(format: "%02d:%02d", mins / 60, mins % 60))
        }
    }

    static func bedtimeDots(_ nights: [HealthSleepItem]) -> [HealthBedtimeDot] {
        let n = nights.count
        return nights.enumerated().compactMap { (i, night) in
            guard let v = bedtimeOffset(night.startTime) else { return nil }
            return HealthBedtimeDot(i: i, x: xAt(i, n), y: yAt(v, bedMax))
        }
    }

    static func avgClock(_ nights: [HealthSleepItem]) -> (bed: String?, wake: String?) {
        let beds = nights.compactMap { bedtimeOffset($0.startTime) }
        let wakes = nights.compactMap { endOffset($0.endTime) }
        func mean(_ list: [Double]) -> Double? {
            guard !list.isEmpty else { return nil }
            return (list.reduce(0, +) / Double(list.count)).rounded()
        }
        func clock(_ offset: Double?) -> String? {
            guard let offset else { return nil }
            let mins = (18 * 60 + Int(offset)) % (24 * 60)
            return String(format: "%02d:%02d", mins / 60, mins % 60)
        }
        return (clock(mean(beds)), clock(mean(wakes)))
    }

    // MARK: 睡眠节奏轴

    static func timeMs(_ value: String?) -> Double? {
        HealthCatalog.parseDateTime(value)?.timeIntervalSince1970
    }

    static func floorHour(_ ms: Double) -> Double {
        let date = Date(timeIntervalSince1970: ms)
        var comps = Calendar.current.dateComponents([.year, .month, .day, .hour], from: date)
        comps.minute = 0
        comps.second = 0
        return Calendar.current.date(from: comps)?.timeIntervalSince1970 ?? ms
    }

    static func ceilHour(_ ms: Double) -> Double {
        let floorMs = floorHour(ms)
        return floorMs < ms ? floorMs + 3600 : floorMs
    }

    static func sleepAxis(startTime: String?, endTime: String?, stages: [HealthSleepStage]) -> HealthSleepAxis? {
        let stageStarts = stages.compactMap { timeMs($0.startTime) }
        let stageEnds = stages.compactMap { timeMs($0.endTime) }
        let t0 = timeMs(startTime) ?? stageStarts.min()
        let t1 = timeMs(endTime) ?? stageEnds.max()
        guard let t0, let t1, t1 > t0 else { return nil }
        let from = floorHour(t0 - 30 * 60)
        let to = ceilHour(t1 + 30 * 60)
        return HealthSleepAxis(from: from, to: to, span: to - from)
    }

    static func sleepAxisTicks(_ axis: HealthSleepAxis?) -> [(x: Double, label: String)] {
        guard let axis, axis.span > 0 else { return [] }
        let step: Double = axis.span > 12 * 3600 ? 2 * 3600 : 3600
        var out: [(Double, String)] = []
        var t = axis.from
        while t <= axis.to + 1 {
            let date = Date(timeIntervalSince1970: t)
            let hour = Calendar.current.component(.hour, from: date)
            out.append((lanePadL + laneInnerW * ((t - axis.from) / axis.span), String(format: "%02d:00", hour)))
            t += step
        }
        return out
    }

    static func sleepLaneBars(stages: [HealthSleepStage], axis: HealthSleepAxis?) -> [HealthSleepLaneBar] {
        guard let axis, axis.span > 0 else { return [] }
        var out: [HealthSleepLaneBar] = []
        for stage in stages {
            let code = (stage.stage ?? "").uppercased()
            guard let row = laneRows.firstIndex(of: code) else { continue }
            guard let a = timeMs(stage.startTime), let b = timeMs(stage.endTime), b > a else { continue }
            let x0 = lanePadL + laneInnerW * max(0, min(1, (a - axis.from) / axis.span))
            let x1 = lanePadL + laneInnerW * max(0, min(1, (b - axis.from) / axis.span))
            guard x1 > x0 else { continue }
            out.append(HealthSleepLaneBar(
                code: code,
                x: x0,
                y: lanePadT + Double(row) * (laneRowH + laneRowGap),
                w: max(1.2, x1 - x0),
                h: laneRowH,
                from: a,
                to: b,
                minutes: stage.durationMin
            ))
        }
        return out
    }

    static func timeAtX(_ x: Double, axis: HealthSleepAxis?) -> Double? {
        guard let axis, axis.span > 0 else { return nil }
        let ratio = max(0, min(1, (x - lanePadL) / laneInnerW))
        return axis.from + ratio * axis.span
    }
}
