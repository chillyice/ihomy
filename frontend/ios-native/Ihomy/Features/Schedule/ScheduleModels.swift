import Foundation

// MARK: - 日程聚合

/// `/schedule/events` 与 `/schedule/category-events` 的条目(字段随 kind 变化,全部按可选解码)。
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

    enum CodingKeys: String, CodingKey {
        case kind, title, date, time, days, calendar, done, doneToday, status, planId, itemKey, link, memberNames, readOnly, shared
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
        itemKey = try? container.decode(String.self, forKey: .itemKey)
        link = try? container.decode(String.self, forKey: .link)
        memberNames = try? container.decode([String].self, forKey: .memberNames)
        readOnly = try? container.decode(Bool.self, forKey: .readOnly)
        shared = try? container.decode(Bool.self, forKey: .shared)
    }

    var identity: String { "\(kind)-\(rawId ?? 0)-\(date ?? "")-\(time ?? "")" }
    var id: String { identity }
    var isDone: Bool { done == true || doneToday == true }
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

    var isDone: Bool { done == 1 }
    var repeatLabel: String { RepeatType.label(repeatType) }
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

    static func label(_ raw: String?) -> String {
        switch raw {
        case "DAILY": return "每天"
        case "WEEKLY": return "每周"
        case "MONTHLY": return "每月"
        case "YEARLY": return "每年"
        case "ONCE": return "一次"
        default: return raw ?? "一次"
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
}

struct PlanTaskItem: Decodable, Identifiable {
    let id: Int64
    let title: String
    let assigneeId: Int64?
    let dueDate: String?
    let done: Int?

    var isDone: Bool { done == 1 }
}

struct PlanRequest: Encodable {
    var title: String?
    var description: String?
    var targetDate: String?
    var calendar: String?
    var status: String?
    var remindTime: String?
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
    let remindDaysBefore: Int?
    let remindTime: String?
    let memberIds: [Int64]?
    let memberNames: [String]?
    let readOnly: Bool?

    var calendarLabel: String { calendar == "lunar" ? "农历" : "公历" }
    var recurringLabel: String {
        switch recurring {
        case "MONTHLY": return "每月"
        case "ONCE": return "仅一次"
        default: return "每年"
        }
    }
}

struct AnniversaryRequest: Encodable {
    var name: String?
    var calendar: String?
    var month: Int?
    var day: Int?
    var isLeap: Int?
    var memberIds: [Int64]?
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
}

struct ScheduleRecordRequest: Encodable {
    let itemKey: String
    let itemName: String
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
        default: return nil
        }
    }
}

// MARK: - 列表展示辅助

struct DayGroup: Identifiable {
    let date: String
    let items: [ScheduleItem]
    var id: String { date }
}
