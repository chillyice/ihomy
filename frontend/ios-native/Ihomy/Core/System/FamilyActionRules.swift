import Foundation

/// 仅能对今天、当前家庭的本地提醒做单向完成。通知和手表都要重新核对服务端当日快照。
struct FamilyReminderKey: Equatable, Sendable {
    let id: Int64
    let day: String
    let kind: String
    var raw: String { "\(kind):\(id):\(day)" }

    init?(_ key: String, today: String) {
        let parts = key.split(separator: ":", omittingEmptySubsequences: false)
        guard parts.count == 3, parts[0] == "REMINDER" || parts[0] == "TASK",
              let number = Int64(parts[1]), number > 0, String(number) == parts[1],
              parts[2] == today, today.utf8.count == 10 else { return nil }
        id = number
        day = today
        kind = String(parts[0])
    }

    static func canSnooze(now: Date, calendar: Calendar = .current) -> Bool {
        let later = now.addingTimeInterval(600)
        return calendar.isDate(now, inSameDayAs: later) && (6..<23).contains(calendar.component(.hour, from: later))
    }
}

/// 购物清单只是愿望单的一个分类。手表不显示私密、公开、亲友圈或其他家庭的条目。
struct FamilyShoppingItem: Decodable, Equatable, Sendable {
    let id: Int64
    let title: String
    let familyId: Int64?
    let visibility: String?
    let status: String?
    let category: String?
    let readOnly: Bool?

    func available(in family: Int64) -> Bool {
        guard id > 0, family > 0, familyId == family, visibility == "FAMILY",
              status == "PENDING", readOnly != true, FamilyActionInput.label(title) != nil else { return false }
        return category?.split(separator: ",").contains { $0.trimmingCharacters(in: .whitespaces) == "购物清单" } == true
    }

}

enum FamilyActionInput {
    static func label(_ raw: String) -> String? {
        let value = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !value.isEmpty, value.utf16.count <= 100,
              value.rangeOfCharacter(from: .controlCharacters) == nil else { return nil }
        return value
    }
}
