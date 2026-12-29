import UserNotifications
import SwiftUI

enum ReminderNotice {
    static let category = "IHOMY_FAMILY_REMINDER"
    static let done = "ihomy.reminder.complete"
    static let snooze = "ihomy.reminder.later"

    struct Confirmation: Identifiable {
        let id = UUID()
        let key: String
        let scope: String
        let generation: Int
        let title: String
        let start: FamilyActions.Start
    }

    static func makeCategory() -> UNNotificationCategory {
        let options: UNNotificationActionOptions = [.authenticationRequired, .foreground]
        return UNNotificationCategory(identifier: category, actions: [
            UNNotificationAction(identifier: done, title: IhomyL10n.t("完成", "Complete"), options: options),
            UNNotificationAction(identifier: snooze, title: IhomyL10n.t("10 分钟后提醒", "In 10 minutes"), options: options)
        ], intentIdentifiers: [], options: [])
    }

    @MainActor
    static func handle(_ action: String, info: [AnyHashable: Any]) async {
        guard action == done || action == snooze, let key = info["key"] as? String,
              let scope = info["scope"] as? String, let start = info["start"] as? Double,
              let env = try? await FamilyShortcut.ready(), let context = try? FamilyActions(env),
              context.scope == scope, LocalSchedules.activeScope == scope else { return }
        do {
            let item = try await context.currentReminder(key)
            try context.verify()
            guard LocalSchedules.shared.notificationsEnabled,
                  let local = LocalOccurrence(item), local.actionable,
                  local.start.timeIntervalSince1970 == start else { throw FamilyActions.Failure.outdated }
            if action == snooze {
                guard FamilyReminderKey.canSnooze(now: Date()) else {
                    env.showMobileToast("临近夜间免打扰时段，请在日程中调整。", style: .warning)
                    return
                }
                try await LocalSchedules.shared.snooze(item, operation: context)
                env.showMobileToast("10 分钟后再次提醒", style: .success)
            } else {
                // 锁屏只展示通用文案。解锁后让用户核对具体事项再确认。
                env.reminderConfirmation = Confirmation(key: key, scope: scope, generation: context.generation,
                                                        title: item.displayTitle,
                                                        start: local.allDay ? .allDay : .timed(local.start))
            }
        } catch {
            if (try? context.verify()) != nil { env.showMobileToast("请打开日程核对最新提醒", style: .warning) }
        }
    }
}

struct ReminderConfirmationModifier: ViewModifier {
    @Environment(AppEnvironment.self) private var env
    func body(content: Content) -> some View {
        let confirmation = Binding<ReminderNotice.Confirmation?>(
            get: {
                guard let item = env.reminderConfirmation, let context = try? FamilyActions(env),
                      context.scope == item.scope, context.generation == item.generation,
                      LocalSchedules.activeScope == item.scope, LocalSchedules.shared.notificationsEnabled
                else { return nil }
                return item
            },
            set: { if $0 == nil { env.reminderConfirmation = nil } }
        )
        content.alert(item: confirmation) { item in
            Alert(title: Text("确认完成提醒？"), message: Text(item.title),
                  primaryButton: .default(Text("完成")) {
                      guard let context = try? FamilyActions(env), context.scope == item.scope,
                            context.generation == item.generation, LocalSchedules.activeScope == item.scope,
                             LocalSchedules.shared.notificationsEnabled else { return }
                      Task {
                          do {
                              try await context.complete(item.key, expectedTitle: item.title, expectedStart: item.start)
                              env.showMobileToast("提醒已完成", style: .success)
                          } catch {
                              if (try? context.verify()) != nil { env.showMobileToast("请检查日程中的完成状态", style: .warning) }
                          }
                      }
                  }, secondaryButton: .cancel(Text("取消")))
        }
        .onDisappear { env.reminderConfirmation = nil }
    }
}
