import Foundation

/// 只在本次选择期间存活。滚动时间不改变补记的目标日，换日也保留原来的时分。
struct IhomyDateDraft {
    let bounds: ClosedRange<Date>
    private(set) var value: Date
    private var confirmed: Date?

    init(_ date: Date, earliest: Date? = nil, latest: Date? = nil) {
        let upper = latest ?? .distantFuture
        let lower = min(earliest ?? .distantPast, upper)
        bounds = lower...upper
        value = min(max(date, lower), upper)
    }

    // 时间滚轮只编辑所选日。补记历史日期时，今天的当前时刻不应限制那一天的晚间时段。
    var timeBounds: ClosedRange<Date> {
        guard let day = Calendar.current.dateInterval(of: .day, for: value) else { return bounds }
        let last = max(value, day.end.addingTimeInterval(-1))
        return max(day.start, bounds.lowerBound)...min(last, bounds.upperBound)
    }

    mutating func selectDay(_ day: Date) {
        combine(day: day, time: value)
    }

    mutating func selectTime(_ time: Date) {
        combine(day: value, time: time)
    }

    private mutating func combine(day: Date, time: Date) {
        let calendar = Calendar.current
        let clock = calendar.dateComponents([.hour, .minute, .second], from: time)
        guard let date = calendar.date(bySettingHour: clock.hour ?? 0, minute: clock.minute ?? 0,
                                       second: clock.second ?? 0, of: day) else { return }
        value = min(max(date, bounds.lowerBound), bounds.upperBound)
    }

    mutating func confirm() {
        confirmed = value
    }

    mutating func takeSelection() -> Date? {
        defer { confirmed = nil }
        return confirmed
    }
}
