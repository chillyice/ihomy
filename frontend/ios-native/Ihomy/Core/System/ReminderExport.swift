import EventKit
import SwiftUI

/// User-initiated one-way copy. Never enumerate existing reminders or schedule automatic exports.
@MainActor
struct ReminderExport: View {
    @Environment(AppEnvironment.self) private var env
    @State private var store = EKEventStore()
    @State private var items: [LocalOccurrence] = []
    @State private var lists: [EKCalendar] = []
    @State private var selected = ""
    @State private var target = ""
    @State private var busy = false
    @State private var status = ""
    @State private var confirm = false
    @State private var scope = ""
    @State private var generation = -1
    @State private var visible = false
    @State private var copied = Set<String>()

    private var valid: Bool {
        let session = env.session
        return visible && !session.isReview && session.isLoggedIn &&
            session.sessionGeneration == generation && session.familyScopeKey == scope &&
            LocalSchedules.activeScope == scope && session.accountGate.phase == .ready &&
            !env.appLock.requiresLock(for: session.user?.id)
    }

    private var item: LocalOccurrence? { items.first { $0.key == selected } }
    private var list: EKCalendar? { lists.first { $0.calendarIdentifier == target } }

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("复制到系统提醒事项").font(.subheadline.weight(.medium))
            SettingsTipText(text: "仅复制所选提醒的标题与时间。系统列表可能共享或同步到其他设备，之后两边的修改互不影响。")
            if valid && !items.isEmpty {
                Picker("未来七天", selection: $selected) {
                    ForEach(items, id: \.key) { value in
                        Text(label(value)).tag(value.key)
                    }
                }
                if !lists.isEmpty {
                    Picker("保存到", selection: $target) {
                        Text("请选择列表").tag("")
                        ForEach(lists, id: \.calendarIdentifier) { value in
                            Text("\(value.source.title) · \(value.title)").tag(value.calendarIdentifier)
                        }
                    }
                }
            }
            Button(actionTitle) { Task { await advance() } }
                .buttonStyle(WarmGhostButtonStyle(palette: env.theme.palette, compact: true))
                .disabled(busy || (!lists.isEmpty && (list == nil || copied.contains(selected))))
            if !status.isEmpty { SettingsTipText(text: status) }
        }
        .onAppear {
            visible = true
            generation = env.session.sessionGeneration
            scope = env.session.familyScopeKey
        }
        .onDisappear { visible = false }
        .alert("复制这条提醒？", isPresented: $confirm) {
            Button("取消", role: .cancel) {}
            Button("确认复制") { Task { await save() } }
        } message: {
            if let item, let list {
                Text("\(label(item))\n保存到「\(list.source.title) · \(list.title)」。请确认列表成员，重复复制会创建多条提醒。")
            }
        }
    }

    private var actionTitle: String {
        if busy { return "正在处理…" }
        if items.isEmpty { return "选择家庭提醒" }
        if lists.isEmpty { return "授权并选择系统列表" }
        return copied.contains(selected) ? "本次已复制" : "复制所选提醒"
    }

    private func label(_ value: LocalOccurrence) -> String {
        let date = value.start.formatted(date: .abbreviated, time: value.allDay ? .omitted : .shortened)
        return "\(date) · \(value.title)"
    }

    private func advance() async {
        guard !busy, valid else { status = "请先联网并解锁当前家庭。"; return }
        busy = true
        defer { busy = false }
        status = ""
        do {
            if items.isEmpty {
                let now = Date()
                guard let end = Calendar.current.date(byAdding: .day, value: 6, to: now),
                      let token = await env.session.validAccessToken(), valid else {
                    status = "请检查登录状态后重试。"
                    return
                }
                let batch: LocalSchedules.Batch = try await env.http.get("/schedule/occurrences", query: [
                    URLQueryItem(name: "from", value: IhomyDate.string(now)),
                    URLQueryItem(name: "to", value: IhomyDate.string(end))
                ], token: token)
                guard valid else { return }
                var seen = Set<String>()
                items = batch.items.compactMap(LocalOccurrence.init).filter {
                    ["REMINDER", "TASK"].contains($0.kind) && ($0.allDay || $0.start > now) && seen.insert($0.key).inserted
                }.sorted { $0.start < $1.start }
                selected = items.first?.key ?? ""
                if items.isEmpty { status = "未来七天没有可复制的未完成提醒。" }
                if batch.truncated == true { status = "提醒较多，仅列出本次返回的部分。" }
            } else if lists.isEmpty {
                let granted = try await store.requestFullAccessToReminders()
                guard valid else { return }
                guard granted else { status = "请在系统设置中允许提醒事项访问。"; return }
                lists = store.calendars(for: .reminder).filter { $0.allowsContentModifications }
                if lists.isEmpty { status = "请先在系统提醒事项中新建可写列表。" }
            } else {
                confirm = true
            }
        } catch {
            if valid { status = "未能读取，请检查网络和系统权限后重试。" }
        }
    }

    private func save() async {
        guard valid, !busy, let item, let list, !copied.contains(item.key) else { return }
        busy = true
        defer { busy = false }
        guard await env.appLock.confirmExport(user: env.session.user?.id), valid,
              item.key == selected, list.calendarIdentifier == target else {
            status = "未完成身份验证，没有复制。"
            return
        }
        guard EKEventStore.authorizationStatus(for: .reminder) == .fullAccess,
              let destination = store.calendar(withIdentifier: target),
              destination.allowsContentModifications, destination.title == list.title else {
            lists = []
            target = ""
            status = "列表或权限已变更，请重新选择。"
            return
        }
        let reminder = EKReminder(eventStore: store)
        reminder.calendar = destination
        reminder.title = item.title
        reminder.dueDateComponents = Calendar.current.dateComponents(
            item.allDay ? [.year, .month, .day] : [.year, .month, .day, .hour, .minute], from: item.start)
        if !item.allDay { reminder.addAlarm(EKAlarm(absoluteDate: item.start)) }
        do {
            try store.save(reminder, commit: true)
            copied.insert(item.key)
            status = "已复制到「\(destination.title)」。可在系统提醒事项中修改或删除。"
        } catch {
            status = "保存未确认，请先检查系统列表，避免重复复制。"
        }
    }
}
