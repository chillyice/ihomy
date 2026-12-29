import Foundation

// MARK: - 日程聚合

/// `/schedule/events`、`/schedule/category-events`、`/schedule/upcoming` 的条目。
/// 字段随 kind 变化，全部按可选解码，避免某个 kind 多/少字段导致整页失败。
struct ScheduleItem: Decodable, Hashable, Identifiable {
    let kind: String
    let rawId: Int64?
    let title: String?
    let date: String?
    let time: String?
    let days: Int?
    let calendar: String?
    let repeatType: String?
    let done: Bool?
    let doneToday: Bool?
    let status: String?
    let planId: Int64?
    let itemKey: String?
    let link: String?
    let memberNames: [String]?
    let readOnly: Bool?
    let shared: Bool?
    let sharedFrom: SharedFromInfo?
    let source: String?
    let period: Int?
    let content: String?
    let lunarMonth: Int?
    let lunarDay: Int?
    let isLeap: Int?
    let appNotify: Bool?

    enum CodingKeys: String, CodingKey {
        case kind, title, date, time, days, calendar, done, doneToday, status, planId, itemKey, key, link
        case memberNames, members, readOnly, shared, sharedFrom, source, period, content, lunarMonth, lunarDay, isLeap, appNotify
        case rawId = "id"
        case repeatType = "repeat"
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        kind = (try? container.decode(String.self, forKey: .kind)) ?? ""
        rawId = try? container.decode(Int64.self, forKey: .rawId)
        title = try? container.decode(String.self, forKey: .title)
        date = try? container.decode(String.self, forKey: .date)
        time = try? container.decode(String.self, forKey: .time)
        days = try? container.decode(Int.self, forKey: .days)
        calendar = try? container.decode(String.self, forKey: .calendar)
        repeatType = try? container.decode(String.self, forKey: .repeatType)
        done = try? container.decode(Bool.self, forKey: .done)
        doneToday = try? container.decode(Bool.self, forKey: .doneToday)
        status = try? container.decode(String.self, forKey: .status)
        planId = try? container.decode(Int64.self, forKey: .planId)
        itemKey = (try? container.decode(String.self, forKey: .itemKey))
            ?? (try? container.decode(String.self, forKey: .key))
        link = try? container.decode(String.self, forKey: .link)
        memberNames = (try? container.decode([String].self, forKey: .memberNames))
            ?? (try? container.decode([String].self, forKey: .members))
        readOnly = try? container.decode(Bool.self, forKey: .readOnly)
        shared = try? container.decode(Bool.self, forKey: .shared)
        sharedFrom = try? container.decode(SharedFromInfo.self, forKey: .sharedFrom)
        source = try? container.decode(String.self, forKey: .source)
        period = try? container.decode(Int.self, forKey: .period)
        content = try? container.decode(String.self, forKey: .content)
        lunarMonth = try? container.decode(Int.self, forKey: .lunarMonth)
        lunarDay = try? container.decode(Int.self, forKey: .lunarDay)
        isLeap = try? container.decode(Int.self, forKey: .isLeap)
        appNotify = try? container.decode(Bool.self, forKey: .appNotify)
    }

    init(deviceID: Int64, title: String, date: String, time: String?) {
        kind = "DEVICE_CALENDAR"
        rawId = deviceID
        self.title = title
        self.date = date
        self.time = time
        source = "DEVICE_CALENDAR"
        readOnly = true
        appNotify = false
        days = nil
        calendar = nil
        repeatType = nil
        done = nil
        doneToday = nil
        status = nil
        planId = nil
        itemKey = nil
        link = nil
        memberNames = nil
        shared = nil
        sharedFrom = nil
        period = nil
        content = nil
        lunarMonth = nil
        lunarDay = nil
        isLeap = nil
    }

    var identity: String { "\(kind)-\(rawId ?? 0)-\(date ?? "")-\(time ?? "")" }
    var blocksWrite: Bool { isReadOnlySource || readOnly == true || shared == true || sharedFrom != nil }
    var id: String { identity }
    var isDone: Bool { done == true || doneToday == true }
    var isReadOnlySource: Bool { ScheduleLogic.isReadOnlySource(source ?? (ScheduleLogic.sourceOptions.contains(kind) ? kind : nil)) }
    var sourceKey: String { source ?? (ScheduleLogic.sourceOptions.contains(kind) ? kind : "") }
    var displayTitle: String { (title?.isEmpty == false ? title : nil) ?? ScheduleKind.label(kind) }
    var isFromPlan: Bool { kind == "PLAN_TASK" }
    var isEditableKind: Bool { ["REMINDER", "TASK", "ANNIVERSARY", "PLAN"].contains(kind) }
    var isCheckableKind: Bool { ["REMINDER", "TASK", "PLAN_TASK"].contains(kind) }
}

struct ScheduleDaysResponse: Decodable {
    let days: [String: [ScheduleItem]]
    let undated: [UndatedItem]?
}

struct UndatedItem: Decodable, Identifiable {
    let kind: String
    let rawId: Int64?
    let title: String?
    let createdAt: String?
    let planId: Int64?
    let planTitle: String?
    let done: Bool?

    enum CodingKeys: String, CodingKey {
        case kind, title, createdAt, planId, planTitle, done
        case rawId = "id"
    }

    var id: String { "\(kind)-\(rawId ?? 0)" }
}

struct CategoryEventsPayload {
    var dated: [(date: String, items: [ScheduleItem])]
    var undated: [UndatedItem]
}

// MARK: - 日历 / 农历

struct ScheduleCalendarHoliday: Decodable, Hashable {
    let type: String?
    let name: String?
}

struct ScheduleCalendarDay: Decodable, Hashable {
    let date: String
    let lunarMonth: Int?
    let lunarDay: Int?
    let lunarText: String?
    let lunarMonthText: String?
    let leapMonth: Bool?
    let term: String?
    let festivals: [String]?
    let holiday: ScheduleCalendarHoliday?
    let weekend: Bool?
}

struct ScheduleCalendarResponse: Decodable {
    let month: String?
    let days: [ScheduleCalendarDay]
}

struct ScheduleConvertResult: Decodable {
    let date: String?
    let lunarYear: Int?
    let lunarMonth: Int?
    let lunarDay: Int?
    let isLeap: Int?
}

struct ScheduleMonthCursor: Equatable {
    var year: Int
    var month: Int
}

struct ScheduleCalendarCell: Identifiable, Hashable {
    let date: String
    let day: Int
    let inMonth: Bool
    let weekday: Int
    var id: String { date }
}

// MARK: - 今日(/plan/today)

struct PlanTodayResponse: Decodable {
    let plans: [TodayPlan]
    let reminders: [TodayReminder]
    let undated: [UndatedItem]
    let events: [TodayEvent]
}

struct TodayPlan: Decodable, Identifiable {
    let id: Int64
    let title: String
    let targetDate: String?
    let remindTime: String?
    let overdue: Bool?
    let overdueDays: Int?
    let doneCount: Int?
    let totalCount: Int?
    let assigneeName: String?
}

struct TodayReminder: Decodable, Identifiable {
    let id: Int64
    let title: String
    let content: String?
    let remindTime: String?
    let repeatType: String?
    let planId: Int64?
    let fromPlan: Bool?
}

struct TodayEvent: Decodable, Identifiable {
    let id: Int64
    let type: String
    let label: String
    let calendar: String?
    let date: String
    let days: Int
    let readOnly: Bool?

    var identity: String { "\(type)-\(id)-\(date)" }
    var ident: String { identity }
}

// MARK: - 提醒

struct ReminderItem: Decodable, Identifiable {
    let id: Int64
    let title: String
    let content: String?
    let remindDate: String
    let remindTime: String?
    let repeatType: String?
    let calendar: String?
    let lunarMonth: Int?
    let lunarDay: Int?
    let isLeap: Int?
    let done: Int?
    let notifyChannels: [String]?
    let planId: Int64?
    let createdBy: Int64?
    let readOnly: Bool?
    let sharedFrom: SharedFromInfo?

    var isDone: Bool { done == 1 }
    var repeatLabel: String { RepeatType.label(repeatType) }
    var isFromPlan: Bool { planId != nil }
}

struct ReminderRequest: Encodable {
    var title: String?
    var content: String?
    var remindDate: String?
    var remindTime: String?
    var repeatType: String?
    var calendar: String?
    var lunarMonth: Int?
    var lunarDay: Int?
    var isLeap: Int?
    var notifyChannels: [String]?
}

enum RepeatType {
    static let all = ["ONCE", "DAILY", "WEEKLY", "MONTHLY", "YEARLY"]
    static let createOrder = ["DAILY", "WEEKLY", "MONTHLY", "YEARLY", "ONCE"]
    static let options = ["NONE", "DAILY", "WEEKLY", "MONTHLY", "YEARLY"]

    static func label(_ raw: String?) -> String {
        switch raw {
        case "DAILY": return "每天"
        case "WEEKLY": return "每周"
        case "MONTHLY": return "每月"
        case "YEARLY": return "每年"
        case "ONCE": return "一次"
        default: return raw == nil || raw == "NONE" ? "不重复" : (raw ?? "一次")
        }
    }

    static func shortLabel(_ raw: String?) -> String {
        switch raw {
        case "DAILY": return "每天"
        case "WEEKLY": return "每周"
        case "MONTHLY": return "每月"
        case "YEARLY": return "每年"
        case "ONCE": return "一次"
        default: return ""
        }
    }
}

enum ScheduleRemind {
    static let none = "NONE"
    static let onTime = "ON_TIME"
    static let advance = "ADVANCE"

    static func label(_ raw: String?) -> String {
        switch raw {
        case "ON_TIME": return "当天提醒"
        case "ADVANCE": return "提前提醒"
        default: return "不提醒"
        }
    }
}

// MARK: - 计划 / 子任务

struct PlanItem: Decodable, Identifiable {
    let id: Int64
    let title: String
    let description: String?
    let targetDate: String?
    let calendar: String?
    let status: String
    let createdBy: Int64?
    let remindTime: String?
    let assigneeName: String?
    let doneCount: Int?
    let totalCount: Int?
    let tasks: [PlanTaskItem]?
    let lunarMonth: Int?
    let lunarDay: Int?
    let isLeap: Int?
    let readOnly: Bool?

    var progress: Double {
        let total = totalCount ?? tasks?.count ?? 0
        guard total > 0 else { return 0 }
        return Double(doneCount ?? 0) / Double(total)
    }

    var statusLabel: String {
        switch status {
        case "DONE": return "已完成"
        case "CANCELLED": return "已取消"
        default: return "进行中"
        }
    }

    var isActive: Bool { status == "ACTIVE" }
}

struct PlanTaskItem: Decodable, Identifiable {
    let id: Int64
    let title: String
    let assigneeId: Int64?
    let dueDate: String?
    let done: Int?
    let assigneeName: String?

    var isDone: Bool { done == 1 }
}

struct PlanRequest: Encodable {
    var title: String?
    var description: String?
    var targetDate: String?
    var calendar: String?
    var status: String?
    var remindTime: String?
    var lunarMonth: Int?
    var lunarDay: Int?
    var isLeap: Int?
}

struct PlanTaskRequest: Encodable {
    var title: String?
    var assigneeId: Int64?
    var dueDate: String?
    var done: Int?
}

// MARK: - 纪念日

struct AnniversaryItem: Decodable, Identifiable {
    let id: Int64
    let name: String
    let calendar: String?
    let month: Int
    let day: Int
    let isLeap: Int?
    let recurring: String?
    let repeatType: String?
    let remindDaysBefore: Int?
    let remindTime: String?
    let memberIds: [Int64]?
    let memberNames: [String]?
    let readOnly: Bool?
    let sharedFrom: SharedFromInfo?

    var calendarLabel: String { calendar == "lunar" ? "农历" : "公历" }
    var recurringLabel: String {
        switch recurring ?? repeatType {
        case "MONTHLY": return "每月"
        case "ONCE": return "仅一次"
        default: return "每年"
        }
    }
    var isMonthly: Bool { (recurring ?? repeatType) == "MONTHLY" }
}

struct AnniversaryRequest: Encodable {
    var name: String?
    var calendar: String?
    var month: Int?
    var day: Int?
    var isLeap: Int?
    var memberIds: [Int64]?
    var recurring: Int?
    var repeatType: String?
    var remindDaysBefore: Int?
    var remindTime: String?
}

// MARK: - 家庭任务

struct TaskItem: Decodable, Identifiable {
    let id: Int64
    let title: String
    let description: String?
    let rewardType: String?
    let rewardPoints: Int?
    let rewardItem: String?
    let status: String
    let createdBy: Int64?
    let creatorName: String?
    let assigneeId: Int64?
    let assigneeName: String?
    let createdAt: String?

    var statusLabel: String {
        switch status {
        case "OPEN": return "待领取"
        case "IN_PROGRESS": return "进行中"
        case "REVIEW": return "待确认"
        case "DONE": return "已完成"
        case "CANCELLED": return "已取消"
        default: return status
        }
    }

    var rewardText: String? {
        switch rewardType {
        case "POINTS":
            let points = rewardPoints ?? 0
            return points > 0 ? "\(points) 积分" : nil
        case "ITEM":
            return (rewardItem?.isEmpty == false) ? rewardItem : nil
        default:
            return nil
        }
    }
}

struct TaskRequest: Encodable {
    var title: String?
    var description: String?
    var rewardType: String?
    var rewardPoints: Int?
    var rewardItem: String?
}

// MARK: - 记一笔

struct ScheduleRecordItem: Decodable, Identifiable {
    let id: Int64
    let itemKey: String
    let itemName: String
    let recordedAt: String
    let created: Bool?

    var canUndo: Bool { created == true }
}

struct ScheduleRecordRequest: Encodable {
    let itemKey: String
    let itemName: String
    var recordedAt: String? = nil
}

struct ScheduleRecordUpdateRequest: Encodable {
    let recordedAt: String
}

struct RecordReport: Decodable {
    let from: String
    let to: String
    let total: Int
    let activeDays: Int
    let lastRecordedAt: String?
    let days: [RecordDayBucket]?
    let items: [RecordItemStat]?
    let records: [ScheduleRecordItem]?
}

struct RecordDayBucket: Decodable, Identifiable {
    let date: String
    let count: Int
    var id: String { date }
}

struct RecordItemStat: Decodable, Identifiable {
    let itemKey: String
    let itemName: String
    let count: Int
    let lastRecordedAt: String?
    var id: String { itemKey }
}

// MARK: - 跨家庭分享 / 祝福 / 许愿

struct ScheduleShareFamily: Decodable, Identifiable, Hashable {
    let familyId: Int64
    let familyName: String?
    let alias: String?
    let circleName: String?
    var id: Int64 { familyId }
    var label: String {
        if let alias, !alias.isEmpty { return alias }
        return familyName ?? "家庭 \(familyId)"
    }
}

struct ScheduleShareDefaults: Decodable {
    let targetFamilyIds: [Int64]
    let families: [ScheduleShareFamily]
}

struct ScheduleAudienceState: Decodable {
    let selectedFamilyIds: [Int64]?
    let canShare: Bool?
}

struct ScheduleAudiencePayload: Encodable {
    let targetFamilyIds: [Int64]
}

struct ScheduleLikeState: Decodable {
    let liked: Bool
    let likeCount: Int
}

struct ScheduleLikeTogglePayload: Encodable {
    let contentType: String
    let contentId: Int64
}

struct ScheduleLikeUser: Decodable, Identifiable {
    let memberName: String?
    let alias: String?
    let familyName: String?
    let createdAt: String?
    var id: String { "\(memberName ?? "")-\(alias ?? "")-\(familyName ?? "")-\(createdAt ?? "")" }
    var label: String {
        if let memberName, !memberName.isEmpty { return memberName }
        if let alias, !alias.isEmpty { return alias }
        return familyName ?? "亲友"
    }
}

struct ScheduleWishPayload: Encodable {
    let title: String
    let reason: String?
    let category: String?
    let sourceType: String?
    let sourceId: String?
    let sourceTitle: String?
}

// MARK: - 分类标签

enum ScheduleKind {
    static func label(_ kind: String?) -> String {
        switch kind {
        case "ANNIVERSARY": return "纪念日"
        case "REMINDER": return "提醒"
        case "TASK": return "每日任务"
        case "PLAN": return "事项"
        case "PLAN_TASK": return "计划"
        case "RECORD": return "记一笔"
        case "LOAN": return "贷款"
        case "FINANCE": return "理财"
        case "ITEM_EXPIRY": return "食材到期"
        case "DEVICE_CALENDAR": return "手机日历"
        default: return "日程"
        }
    }

    static func icon(_ kind: String?) -> String {
        switch kind {
        case "ANNIVERSARY": return "gift"
        case "REMINDER": return "bell"
        case "TASK": return "repeat"
        case "PLAN": return "target"
        case "PLAN_TASK": return "checklist"
        case "RECORD": return "pencil.and.list.clipboard"
        case "LOAN": return "banknote"
        case "FINANCE": return "chart.line.uptrend.xyaxis"
        case "ITEM_EXPIRY": return "refrigerator"
        default: return "calendar"
        }
    }

    static func filterType(for kind: String?) -> String? {
        switch kind {
        case "ANNIVERSARY": return "ANNIVERSARY"
        case "REMINDER": return "REMINDER"
        case "TASK": return "TASK"
        case "PLAN": return "ITEM"
        case "PLAN_TASK": return "PLAN"
        case "RECORD": return "RECORD"
        default: return "ITEM"
        }
    }
}

enum ScheduleTypeName {
    static let allFilters = ["RECENT", "ANNIVERSARY", "REMINDER", "TASK", "ITEM", "PLAN", "RECORD"]

    static func label(_ type: String) -> String {
        switch type {
        case "RECENT": return "近期"
        case "ANNIVERSARY": return "纪念日"
        case "REMINDER": return "提醒"
        case "TASK": return "每日任务"
        case "ITEM": return "事项"
        case "PLAN": return "计划"
        case "RECORD": return "记一笔"
        default: return "日程"
        }
    }
}

// MARK: - 列表展示辅助

struct DayGroup: Identifiable {
    let date: String
    let items: [ScheduleItem]
    var id: String { date }
}

// MARK: - 具体编辑模式

enum ScheduleEditMode: String {
    case item = "ITEM"
    case reminder = "REMINDER"
    case task = "TASK"
    case anniversary = "ANNIVERSARY"
    case plan = "PLAN"

    var label: String { ScheduleTypeName.label(rawValue) }
}

struct ScheduleEditorTarget: Identifiable, Hashable {
    var kind: String
    var itemId: Int64?
    var date: String?
    var lockedType: Bool = false

    var id: String { "\(kind)-\(itemId ?? 0)-\(date ?? "")-\(lockedType)" }

    /// 对应 `/schedule/events` 行的编辑入口。
    static func row(kind: String, itemId: Int64) -> ScheduleEditorTarget {
        ScheduleEditorTarget(kind: kind, itemId: itemId, date: nil, lockedType: true)
    }
}

struct ScheduleDetailTarget: Identifiable, Hashable {
    var kind: String
    var itemId: Int64
    var event: ScheduleItem?

    var id: String { "\(kind)-\(itemId)" }
}

struct ScheduleQuickTarget: Identifiable, Hashable {
    var uid: String = UUID().uuidString
    var initialTab: String = "today"
    var itemKey: String?
    var itemName: String?
    var date: String = ScheduleLogic.todayString()
    var recordID: Int64?

    var id: String { uid }

    static func record(date: String = ScheduleLogic.todayString()) -> ScheduleQuickTarget {
        ScheduleQuickTarget(initialTab: "record", date: date)
    }

    static func report(itemKey: String?, itemName: String?, date: String, recordID: Int64?) -> ScheduleQuickTarget {
        ScheduleQuickTarget(initialTab: "report", itemKey: itemKey, itemName: itemName, date: date, recordID: recordID)
    }
}
