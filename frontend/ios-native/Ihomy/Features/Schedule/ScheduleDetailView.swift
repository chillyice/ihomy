import SwiftUI

/// 日程详情:纪念日看历法 / 成员 / 提前提醒并送祝福、许愿;计划看说明 / 进度 / 子任务;
/// 提醒看日期 / 农历 / 时间 / 可勾选的说明。对应 Web `ScheduleDetail.vue`。
struct ScheduleDetailView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    let model: ScheduleHubModel
    let target: ScheduleDetailTarget

    @State private var contentOverride: String?
    @State private var blessed = false
    @State private var blessCount = 0
    @State private var blessLoading = false
    @State private var blessers: [ScheduleLikeUser] = []
    @State private var blessersLoading = false
    @State private var showBlessers = false

    @State private var newTask = ""
    @State private var taskSaving = false
    @State private var busyTaskIds: Set<Int64> = []

    @State private var wishOpen = false
    @State private var confirmDelete = false
    @State private var deleting = false

    // MARK: - 记录读取

    private var anniversary: AnniversaryItem? {
        guard target.kind == "ANNIVERSARY" else { return nil }
        return model.anniversaries.first { $0.id == target.itemId }
    }

    private var plan: PlanItem? {
        guard target.kind == "PLAN" else { return nil }
        return model.plans.first { $0.id == target.itemId }
    }

    private var reminder: ReminderItem? {
        guard target.kind == "REMINDER" || target.kind == "TASK" else { return nil }
        return model.reminders.first { $0.id == target.itemId }
    }

    private var hasRecord: Bool { anniversary != nil || plan != nil || reminder != nil }

    private var displayKind: String {
        if target.kind == "ANNIVERSARY" { return "ANNIVERSARY" }
        if target.kind == "REMINDER" || target.kind == "TASK" { return "REMINDER" }
        if let plan {
            return ScheduleLogic.classify(hasDate: !(plan.targetDate ?? "").isEmpty, repeatType: "NONE", remind: "NONE")
        }
        return target.kind
    }

    private var typeText: String { ScheduleTypeName.label(displayKind) }

    private var title: String {
        if let anniversary { return anniversary.name }
        if let plan { return plan.title }
        if let reminder { return reminder.title }
        return target.event?.displayTitle ?? ""
    }

    private var sharedInfo: SharedFromInfo? {
        anniversary?.sharedFrom ?? reminder?.sharedFrom ?? target.event?.sharedFrom
    }

    private var readOnly: Bool {
        anniversary?.readOnly == true || plan?.readOnly == true || reminder?.readOnly == true || target.event?.readOnly == true || sharedInfo != nil
    }

    private var sharedFromText: String {
        guard let sharedInfo else { return "" }
        let name = (sharedInfo.alias?.isEmpty == false ? sharedInfo.alias : nil) ?? sharedInfo.familyName ?? ""
        return "来自 \(name)"
    }

    private var isLoggedIn: Bool { env.session.isLoggedIn }

    private var anniversaryDate: String {
        guard let anniversary else { return "" }
        let calendarText = anniversary.calendar == "lunar" ? "农历" : "公历"
        let date: String
        if anniversary.isMonthly {
            date = "\(anniversary.day) 日"
        } else {
            let leap = (anniversary.isLeap == 1 && anniversary.calendar == "lunar") ? "闰" : ""
            date = "\(leap)\(anniversary.month) 月 \(anniversary.day) 日"
        }
        return "\(calendarText) · \(date)"
    }

    private var memberText: String {
        guard let anniversary else { return "" }
        if let names = anniversary.memberNames, !names.isEmpty { return names.joined(separator: "、") }
        if readOnly { return "" }
        if let names = target.event?.memberNames, !names.isEmpty { return names.joined(separator: "、") }
        return "家庭纪念日"
    }

    private var detailDate: String {
        if let plan { return plan.targetDate ?? "" }
        if let reminder { return reminder.remindDate }
        return target.event?.date ?? ""
    }

    private var lunarDetailText: String {
        let calendar: String?
        let day: Int?
        let month: Int?
        let leap: Bool
        let repeatType: String?
        if let reminder {
            calendar = reminder.calendar
            day = reminder.lunarDay ?? ScheduleLogic.dayOfMonth(reminder.remindDate)
            month = reminder.lunarMonth ?? ScheduleLogic.monthOf(reminder.remindDate)
            leap = (reminder.isLeap ?? 0) != 0
            repeatType = reminder.repeatType
        } else if let plan {
            calendar = plan.calendar
            day = plan.lunarDay
            month = plan.lunarMonth
            leap = (plan.isLeap ?? 0) != 0
            repeatType = nil
        } else {
            return ""
        }
        guard calendar == "lunar" else { return "" }
        guard let day, day > 0 else { return "" }
        if repeatType == "MONTHLY" { return "\(day) 日" }
        guard let month, month > 0 else { return "" }
        return "\(leap ? "闰" : "")\(month) 月 \(day) 日"
    }

    private var reminderTimeText: String {
        guard displayKind == "REMINDER", let reminder, let raw = reminder.remindTime, !raw.isEmpty else { return "" }
        return String(raw.prefix(5))
    }

    private var baseContent: String {
        plan?.description ?? reminder?.content ?? ""
    }

    private var detailDescription: String { contentOverride ?? baseContent }

    private var canToggleContent: Bool {
        isLoggedIn && !readOnly && (displayKind == "REMINDER" || target.kind == "PLAN")
    }

    private var planTasks: [PlanTaskItem] { plan?.tasks ?? [] }

    private var planDoneCount: Int {
        plan?.doneCount ?? planTasks.filter { $0.isDone }.count
    }

    private var planTotalCount: Int {
        plan?.totalCount ?? planTasks.count
    }

    // MARK: - 视图

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    if !hasRecord {
                        EmptyStateView(icon: "calendar.badge.exclamationmark", title: "这条日程已不存在")
                    } else {
                        header
                        if !sharedFromText.isEmpty {
                            Text(sharedFromText)
                                .font(.system(size: 12))
                                .foregroundStyle(palette.brand)
                                .padding(.horizontal, 10)
                                .padding(.vertical, 5)
                                .background(palette.brand.opacity(0.09), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                        }
                        if displayKind == "ANNIVERSARY" {
                            anniversaryBody
                        } else {
                            otherBody
                        }
                    }
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 14)
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .background(palette.background.ignoresSafeArea())
            .safeAreaInset(edge: .bottom) { footer }
            .navigationTitle("详情")
            .navigationBarTitleDisplayMode(.inline)
        }
        .task(id: "\(target.kind)-\(target.itemId)") {
            contentOverride = nil
            await loadBless()
        }
        .onChange(of: baseContent) { _, _ in
            contentOverride = nil
        }
        .sheet(isPresented: $wishOpen) {
            if let anniversary {
                ScheduleAddWishView(
                    anniversaryId: anniversary.id,
                    anniversaryName: anniversary.name
                ) {
                    Task { @MainActor in
                        await model.reloadAll()
                        model.toast("已加入愿望单", style: .success)
                    }
                }
                .environment(env)
            }
        }
        .confirmationDialog("删除确认", isPresented: $confirmDelete, titleVisibility: .visible) {
            Button("删除", role: .destructive) {
                Task { await performDelete() }
            }
            Button("取消", role: .cancel) {}
        } message: {
            Text("确定删除「\(title)」吗？")
        }
    }

    private var header: some View {
        let palette = env.theme.palette
        return HStack(alignment: .top, spacing: 8) {
            TagChip(text: typeText, tint: ScheduleLogic.badgeColor(displayKind, sourceKey: "", palette: palette))
            Text(title)
                .font(.system(size: 16, weight: .semibold))
                .foregroundStyle(palette.text)
                .lineLimit(2)
                .fixedSize(horizontal: false, vertical: true)
            Spacer(minLength: 0)
        }
    }

    // MARK: - 纪念日

    @ViewBuilder
    private var anniversaryBody: some View {
        detailLine("日期", anniversaryDate)
        if !memberText.isEmpty {
            detailLine("成员", memberText)
        }
        if let anniversary, (anniversary.remindDaysBefore ?? 0) > 0 {
            detailLine("提前 \(anniversary.remindDaysBefore ?? 0) 天提醒", String((anniversary.remindTime ?? "").prefix(5)))
        }
        if isLoggedIn {
            anniversaryActions
            if showBlessers && !readOnly {
                blessersPanel
            }
        }
    }

    private var anniversaryActions: some View {
        let palette = env.theme.palette
        return VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 8) {
                Button {
                    Task { await toggleBless() }
                } label: {
                    HStack(spacing: 5) {
                        if blessLoading { ProgressView().controlSize(.small) }
                        Text(blessed ? "已送祝福" : "送祝福")
                            .font(.system(size: 13, weight: .medium))
                    }
                    .foregroundStyle(blessed ? palette.brandText : palette.brand)
                    .padding(.horizontal, 12)
                    .padding(.vertical, 6)
                    .background(blessed ? palette.brand : palette.brand.opacity(0.08), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: 9, style: .continuous).strokeBorder(palette.brand.opacity(0.35), lineWidth: 1))
                }
                .buttonStyle(.plain)
                .disabled(blessLoading)

                if blessCount > 0 {
                    if readOnly {
                        Text("共 \(blessCount) 条祝福")
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textSecondary)
                    } else {
                        Button {
                            Task { await toggleBlessers() }
                        } label: {
                            HStack(spacing: 3) {
                                Text("共 \(blessCount) 条祝福")
                                Image(systemName: showBlessers ? "chevron.up" : "chevron.down")
                                    .font(.system(size: 10))
                            }
                            .font(.system(size: 12, weight: .medium))
                            .foregroundStyle(palette.brand)
                        }
                        .buttonStyle(.plain)
                    }
                }
                Spacer(minLength: 0)
                if !readOnly {
                    Button {
                        wishOpen = true
                    } label: {
                        Text("许个愿")
                            .font(.system(size: 13, weight: .medium))
                            .foregroundStyle(palette.text)
                            .padding(.horizontal, 12)
                            .padding(.vertical, 6)
                            .background(palette.backgroundSecondary.opacity(0.7), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: 9, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(.top, 4)
        }
    }

    private var blessersPanel: some View {
        let palette = env.theme.palette
        return VStack(alignment: .leading, spacing: 8) {
            if blessersLoading {
                HStack(spacing: 8) {
                    ProgressView().controlSize(.small)
                    Text("加载中…")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textTertiary)
                }
            } else if blessers.isEmpty {
                Text("还没有人送祝福")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textTertiary)
            } else {
                ForEach(blessers) { user in
                    HStack(spacing: 8) {
                        Text(user.label)
                            .font(.system(size: 13, weight: .medium))
                            .foregroundStyle(palette.text)
                        Spacer(minLength: 0)
                        Text(Self.relativeTime(user.createdAt))
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textTertiary)
                    }
                }
            }
        }
        .padding(10)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.backgroundSecondary.opacity(0.55), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 10, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
    }

    // MARK: - 提醒 / 计划

    @ViewBuilder
    private var otherBody: some View {
        detailLine("日期", detailDate.isEmpty ? "待安排" : detailDate)
        if !lunarDetailText.isEmpty {
            detailLine("农历", lunarDetailText)
        }
        if !reminderTimeText.isEmpty {
            detailLine("时间", reminderTimeText)
        }
        if !detailDescription.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            VStack(alignment: .leading, spacing: 5) {
                Text("说明")
                    .font(.system(size: 13))
                    .foregroundStyle(env.theme.palette.textSecondary)
                ScheduleContentTextView(content: detailDescription, interactive: canToggleContent) { _, newContent in
                    Task { await toggleContentLine(newContent) }
                }
            }
        }
        if target.kind == "PLAN", plan != nil {
            planBody
        }
    }

    @ViewBuilder
    private var planBody: some View {
        let palette = env.theme.palette
        detailLine("已完成 \(planDoneCount)/\(planTotalCount)", "")

        Text("子任务")
            .font(.system(size: 13, weight: .semibold))
            .foregroundStyle(palette.text)
            .padding(.top, 2)

        if planTasks.isEmpty {
            Text("还没有子任务")
                .font(.system(size: 12))
                .foregroundStyle(palette.textTertiary)
        } else {
            VStack(alignment: .leading, spacing: 8) {
                ForEach(planTasks) { task in
                    let busy = busyTaskIds.contains(task.id)
                    HStack(spacing: 8) {
                        Button {
                            Task { await toggleTask(task) }
                        } label: {
                            Image(systemName: task.isDone ? "checkmark.square.fill" : "square")
                                .font(.system(size: 16))
                                .foregroundStyle(task.isDone ? palette.brand : palette.textSecondary)
                        }
                        .buttonStyle(.plain)
                        .disabled(busy || readOnly)

                        Text(task.title)
                            .font(.system(size: 13))
                            .foregroundStyle(task.isDone ? palette.textTertiary : palette.text)
                            .strikethrough(task.isDone, color: palette.textTertiary)
                            .frame(maxWidth: .infinity, alignment: .leading)

                        if let due = task.dueDate, !due.isEmpty {
                            Text(due)
                                .font(.system(size: 11))
                                .foregroundStyle(palette.textTertiary)
                        }
                        if !readOnly {
                            Button {
                                Task { await removeTask(task) }
                            } label: {
                                Image(systemName: "trash")
                                    .font(.system(size: 12))
                                    .foregroundStyle(palette.danger)
                                    .padding(5)
                            }
                            .buttonStyle(.plain)
                            .disabled(busy)
                        }
                    }
                }
            }
        }

        if !readOnly {
            HStack(spacing: 8) {
                TextField("添加子任务…", text: $newTask)
                    .font(.system(size: 13))
                    .foregroundStyle(palette.text)
                    .padding(.horizontal, 10)
                    .padding(.vertical, 7)
                    .background(palette.backgroundSecondary.opacity(0.55), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: 9, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
                    .onSubmit { Task { await addTask() } }
                    .onChange(of: newTask) { _, value in
                        if value.count > 100 { newTask = String(value.prefix(100)) }
                    }
                Button {
                    Task { await addTask() }
                } label: {
                    HStack(spacing: 4) {
                        if taskSaving { ProgressView().controlSize(.small) }
                        Text("添加")
                            .font(.system(size: 13, weight: .medium))
                    }
                    .foregroundStyle(palette.brand)
                    .padding(.horizontal, 12)
                    .padding(.vertical, 7)
                    .background(palette.brand.opacity(0.08), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: 9, style: .continuous).strokeBorder(palette.brand.opacity(0.3), lineWidth: 1))
                }
                .buttonStyle(.plain)
                .disabled(taskSaving || newTask.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
            }
        }
    }

    private func detailLine(_ key: String, _ value: String) -> some View {
        let palette = env.theme.palette
        return HStack(alignment: .top, spacing: 10) {
            Text(key)
                .font(.system(size: 13))
                .foregroundStyle(palette.textSecondary)
                .fixedSize(horizontal: true, vertical: false)
            if !value.isEmpty {
                Text(value)
                    .font(.system(size: 13))
                    .foregroundStyle(palette.text)
                    .fixedSize(horizontal: false, vertical: true)
            }
            Spacer(minLength: 0)
        }
    }

    // MARK: - 底栏

    private var footer: some View {
        let palette = env.theme.palette
        return HStack(spacing: 8) {
            if hasRecord && isLoggedIn && !readOnly {
                Button {
                    confirmDelete = true
                } label: {
                    Text("删除")
                        .font(.system(size: 14, weight: .medium))
                        .foregroundStyle(palette.danger)
                        .padding(.horizontal, 14)
                        .padding(.vertical, 9)
                        .background(palette.danger.opacity(0.07), in: RoundedRectangle(cornerRadius: 11, style: .continuous))
                        .overlay(RoundedRectangle(cornerRadius: 11, style: .continuous).strokeBorder(palette.danger.opacity(0.3), lineWidth: 1))
                }
                .buttonStyle(.plain)
                .disabled(deleting)

                Button {
                    Task { await goEdit() }
                } label: {
                    Text("编辑")
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 9)
                }
                .buttonStyle(WarmPrimaryButtonStyle(palette: palette))
            }
            Button {
                dismiss()
            } label: {
                Text("关闭")
                    .font(.system(size: 14, weight: .medium))
                    .frame(maxWidth: hasRecord && isLoggedIn && !readOnly ? nil : .infinity)
                    .padding(.vertical, 9)
            }
            .buttonStyle(WarmGhostButtonStyle(palette: palette, ghost: hasRecord && isLoggedIn && !readOnly))
        }
        .padding(.horizontal, 16)
        .padding(.top, 10)
        .padding(.bottom, max(10, env.layout.isMobileLayout ? 8 : 12))
        .background(palette.card.opacity(0.98))
        .overlay(alignment: .top) {
            Rectangle().fill(palette.border).frame(height: 1)
        }
    }

    // MARK: - 行为

    private func goEdit() async {
        let kind: String
        switch target.kind {
        case "ANNIVERSARY": kind = "ANNIVERSARY"
        case "PLAN": kind = "PLAN"
        case "REMINDER", "TASK": kind = target.kind == "TASK" ? "TASK" : "REMINDER"
        default: return
        }
        dismiss()
        try? await Task.sleep(nanoseconds: 320_000_000)
        model.editorTarget = ScheduleEditorTarget(kind: kind, itemId: target.itemId, date: nil, lockedType: true)
    }

    private func performDelete() async {
        guard !deleting else { return }
        deleting = true
        defer { deleting = false }
        let ok = await model.deleteItem(kind: target.kind, id: target.itemId, title: title)
        if ok { dismiss() }
    }

    private func toggleContentLine(_ newContent: String) async {
        guard let envRef = Optional(env), hasRecord, canToggleContent else { return }
        let previous = detailDescription
        contentOverride = newContent
        do {
            if target.kind == "PLAN" {
                try await envRef.api.putVoid("/plan/\(target.itemId)", body: PlanRequest(
                    title: nil, description: newContent, targetDate: nil, calendar: nil, status: nil,
                    remindTime: nil, lunarMonth: nil, lunarDay: nil, isLeap: nil
                ))
            } else {
                try await envRef.api.putVoid("/reminder/\(target.itemId)", body: ReminderRequest(
                    title: nil, content: newContent, remindDate: nil, remindTime: nil, repeatType: nil,
                    calendar: nil, lunarMonth: nil, lunarDay: nil, isLeap: nil, notifyChannels: nil
                ))
            }
            await model.reloadAll()
        } catch {
            contentOverride = previous
            model.toast(apiMessage(error), style: .error)
        }
    }

    // MARK: - 送祝福

    private func loadBless() async {
        blessed = false
        blessCount = 0
        blessers = []
        showBlessers = false
        guard isLoggedIn, target.kind == "ANNIVERSARY", hasRecord else { return }
        do {
            let data: ScheduleLikeState = try await env.api.get(
                "/like/state",
                query: [
                    URLQueryItem(name: "contentType", value: "anniversary"),
                    URLQueryItem(name: "contentId", value: String(target.itemId))
                ]
            )
            blessed = data.liked
            blessCount = data.likeCount
        } catch {
            // 状态取不到不影响查看详情,按钮仍可点
        }
    }

    private func toggleBless() async {
        guard !blessLoading, target.kind == "ANNIVERSARY" else { return }
        blessLoading = true
        defer { blessLoading = false }
        do {
            let data: ScheduleLikeState = try await env.api.post(
                "/like/toggle",
                body: ScheduleLikeTogglePayload(contentType: "anniversary", contentId: target.itemId)
            )
            blessed = data.liked
            blessCount = data.likeCount
            if blessCount == 0 {
                showBlessers = false
                blessers = []
            } else if showBlessers {
                await loadBlessers()
            }
        } catch {
            model.toast(apiMessage(error), style: .error)
        }
    }

    private func toggleBlessers() async {
        if showBlessers {
            showBlessers = false
            return
        }
        showBlessers = true
        await loadBlessers()
    }

    private func loadBlessers() async {
        guard target.kind == "ANNIVERSARY", hasRecord else { return }
        blessersLoading = true
        defer { blessersLoading = false }
        do {
            let list: [ScheduleLikeUser] = try await env.api.get(
                "/like/list",
                query: [
                    URLQueryItem(name: "contentType", value: "anniversary"),
                    URLQueryItem(name: "contentId", value: String(target.itemId))
                ]
            )
            blessers = list
        } catch {
            blessers = []
        }
    }

    // MARK: - 子任务

    private func addTask() async {
        let trimmed = newTask.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty, !taskSaving, target.kind == "PLAN", let plan, !readOnly else { return }
        taskSaving = true
        defer { taskSaving = false }
        do {
            try await env.api.postVoid("/plan/\(plan.id)/task", body: PlanTaskRequest(title: trimmed, assigneeId: nil, dueDate: nil, done: nil))
            newTask = ""
            await model.reloadAll()
        } catch {
            model.toast(apiMessage(error), style: .error)
        }
    }

    private func toggleTask(_ task: PlanTaskItem) async {
        guard !busyTaskIds.contains(task.id), !readOnly else { return }
        busyTaskIds.insert(task.id)
        defer { busyTaskIds.remove(task.id) }
        do {
            try await env.api.putVoid("/plan/task/\(task.id)", body: PlanTaskRequest(title: nil, assigneeId: nil, dueDate: nil, done: task.isDone ? 0 : 1))
            await model.reloadAll()
        } catch {
            model.toast(apiMessage(error), style: .error)
        }
    }

    private func removeTask(_ task: PlanTaskItem) async {
        guard !busyTaskIds.contains(task.id), !readOnly else { return }
        busyTaskIds.insert(task.id)
        defer { busyTaskIds.remove(task.id) }
        do {
            try await env.api.deleteVoid("/plan/task/\(task.id)")
            model.toast("已删除", style: .success)
            await model.reloadAll()
        } catch {
            model.toast(apiMessage(error), style: .error)
        }
    }

    // MARK: - 相对时间

    private static func relativeTime(_ raw: String?) -> String {
        guard let raw, !raw.isEmpty, let date = parseDate(raw) else { return "" }
        let diff = Date().timeIntervalSince(date)
        if diff < 60 { return "刚才" }
        if diff < 3600 { return "\(Int(diff / 60)) 分钟前" }
        if diff < 86400 { return "\(Int(diff / 3600)) 小时前" }
        return "\(Int(diff / 86400)) 天前"
    }

    private static func parseDate(_ raw: String) -> Date? {
        let iso = ISO8601DateFormatter()
        if let date = iso.date(from: raw) { return date }
        iso.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        if let date = iso.date(from: raw) { return date }
        let normalized = String(raw.replacingOccurrences(of: "T", with: " ").prefix(19))
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.dateFormat = "yyyy-MM-dd HH:mm:ss"
        if let date = formatter.date(from: normalized) { return date }
        formatter.dateFormat = "yyyy-MM-dd HH:mm"
        if let date = formatter.date(from: normalized) { return date }
        formatter.dateFormat = "yyyy-MM-dd"
        return formatter.date(from: normalized)
    }
}

// MARK: - 纪念日许愿弹窗

private struct ScheduleAddWishView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    let anniversaryId: Int64
    let anniversaryName: String
    let onSaved: () -> Void

    @State private var title = ""
    @State private var reason = ""
    @State private var categories: Set<String> = []
    @State private var saving = false
    @State private var errorText: String?

    private let categoryOptions = ["生日礼物", "家庭用品", "旅行", "数码设备", "美食", "影视", "其他"]

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    if let errorText {
                        ErrorBanner(message: errorText)
                    }
                    VStack(alignment: .leading, spacing: 6) {
                        Text("来源")
                            .font(.system(size: 13, weight: .medium))
                            .foregroundStyle(palette.textSecondary)
                        HStack(spacing: 8) {
                            TagChip(text: "纪念日")
                            Text(anniversaryName)
                                .font(.system(size: 13))
                                .foregroundStyle(palette.textSecondary)
                                .lineLimit(1)
                        }
                    }
                    VStack(alignment: .leading, spacing: 5) {
                        Text("愿望")
                            .font(.system(size: 13, weight: .medium))
                            .foregroundStyle(palette.textSecondary)
                        TextField("想为 \(anniversaryName) 准备什么", text: $title)
                            .font(.system(size: 14))
                            .foregroundStyle(palette.text)
                            .padding(.horizontal, 11)
                            .padding(.vertical, 9)
                            .background(palette.backgroundSecondary.opacity(0.55), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: 10, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
                            .onChange(of: title) { _, value in
                                if value.count > 100 { title = String(value.prefix(100)) }
                            }
                    }
                    VStack(alignment: .leading, spacing: 5) {
                        Text("理由")
                            .font(.system(size: 13, weight: .medium))
                            .foregroundStyle(palette.textSecondary)
                        TextEditor(text: $reason)
                            .font(.system(size: 14))
                            .foregroundStyle(palette.text)
                            .frame(minHeight: 72)
                            .scrollContentBackground(.hidden)
                            .padding(6)
                            .background(palette.backgroundSecondary.opacity(0.55), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: 10, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
                            .onChange(of: reason) { _, value in
                                if value.count > 500 { reason = String(value.prefix(500)) }
                            }
                    }
                    VStack(alignment: .leading, spacing: 7) {
                        Text("分类")
                            .font(.system(size: 13, weight: .medium))
                            .foregroundStyle(palette.textSecondary)
                        LazyVGrid(columns: [GridItem(.adaptive(minimum: 78), spacing: 8)], alignment: .leading, spacing: 8) {
                            ForEach(categoryOptions, id: \.self) { category in
                                let selected = categories.contains(category)
                                Button {
                                    if selected { categories.remove(category) } else { categories.insert(category) }
                                } label: {
                                    Text(category)
                                        .font(.system(size: 12, weight: selected ? .semibold : .regular))
                                        .foregroundStyle(selected ? palette.brandText : palette.textSecondary)
                                        .frame(maxWidth: .infinity)
                                        .padding(.vertical, 7)
                                        .background(selected ? palette.brand : palette.backgroundSecondary.opacity(0.5), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                                        .overlay(RoundedRectangle(cornerRadius: 8, style: .continuous).strokeBorder(selected ? palette.brand : palette.border, lineWidth: 1))
                                }
                                .buttonStyle(.plain)
                            }
                        }
                    }
                }
                .padding(16)
            }
            .background(palette.background.ignoresSafeArea())
            .safeAreaInset(edge: .bottom) {
                HStack(spacing: 10) {
                    Button {
                        dismiss()
                    } label: {
                        Text("取消")
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 10)
                    }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette))
                    .disabled(saving)

                    Button {
                        Task { await save() }
                    } label: {
                        HStack(spacing: 6) {
                            if saving { ProgressView().controlSize(.small).tint(.white) }
                            Text("保存")
                                .font(.system(size: 15, weight: .semibold))
                        }
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 10)
                    }
                    .buttonStyle(WarmPrimaryButtonStyle(palette: palette))
                    .disabled(saving)
                }
                .padding(.horizontal, 16)
                .padding(.top, 10)
                .padding(.bottom, max(10, env.layout.isMobileLayout ? 8 : 12))
                .background(palette.card.opacity(0.98))
                .overlay(alignment: .top) {
                    Rectangle().fill(palette.border).frame(height: 1)
                }
            }
            .navigationTitle("添加愿望")
            .navigationBarTitleDisplayMode(.inline)
        }
    }

    private func save() async {
        let trimmed = title.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else {
            errorText = "请填写愿望内容"
            return
        }
        guard !saving else { return }
        saving = true
        defer { saving = false }
        errorText = nil
        let ordered = categoryOptions.filter { categories.contains($0) }
        do {
            let payload = ScheduleWishPayload(
                title: trimmed,
                reason: reason.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? nil : reason.trimmingCharacters(in: .whitespacesAndNewlines),
                category: ordered.joined(separator: ","),
                sourceType: "ANNIVERSARY",
                sourceId: String(anniversaryId),
                sourceTitle: anniversaryName
            )
            let _: EmptyData = try await env.api.post("/wish", body: payload)
            dismiss()
            onSaved()
        } catch {
            errorText = apiMessage(error)
        }
    }
}
