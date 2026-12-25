import SwiftUI

/// 日程 Tab 根页:按 Web 端清单筛选口径分七类,近期取本月+下月聚合日程。
struct ScheduleHubView: View {
    @Environment(AppEnvironment.self) private var env

    private let filters = ["RECENT", "ANNIVERSARY", "REMINDER", "TASK", "ITEM", "PLAN", "RECORD"]

    @State private var filter = "RECENT"
    @State private var dayGroups: [DayGroup] = []
    @State private var undated: [UndatedItem] = []
    @State private var loading = false
    @State private var errorText: String?
    @State private var sheet: HubSheet?
    @State private var togglingKeys: Set<String> = []

    private enum HubSheet: String, Identifiable {
        case reminder, plan, anniversary, task, record
        var id: String { rawValue }
    }

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 16) {
                filterChips(palette: palette)
                if let errorText {
                    ErrorBanner(message: errorText) { Task { await load() } }
                }
                if loading && dayGroups.isEmpty && undated.isEmpty {
                    LoadingBlock()
                } else if dayGroups.isEmpty && undated.isEmpty && errorText == nil {
                    EmptyStateView(icon: "calendar", title: "暂无日程", message: "点右上角「+」添加提醒、计划、纪念日或记一笔。")
                } else {
                    ForEach(dayGroups) { group in
                        daySection(group, palette: palette)
                    }
                    if !undated.isEmpty {
                        undatedSection(palette: palette)
                    }
                }
            }
            .ihomyCardList()
        }
        .ihomyPageBackground(palette)
        .navigationTitle("日程")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Menu {
                    Button { sheet = .reminder } label: { Label("新建提醒", systemImage: "bell.badge") }
                    Button { sheet = .plan } label: { Label("新建计划", systemImage: "target") }
                    Button { sheet = .anniversary } label: { Label("新建纪念日", systemImage: "gift") }
                    Button { sheet = .task } label: { Label("新建家庭任务", systemImage: "checklist") }
                    Button { sheet = .record } label: { Label("记一笔", systemImage: "pencil.and.list.clipboard") }
                } label: {
                    Image(systemName: "plus")
                }
                .accessibilityLabel("新建日程")
            }
        }
        .task(id: filter) { await load() }
        .refreshable { await load() }
        .sheet(item: $sheet) { current in
            switch current {
            case .reminder:
                ReminderEditorView { Task { await load() } }
            case .plan:
                PlanEditorView { Task { await load() } }
            case .anniversary:
                AnniversaryEditorView { Task { await load() } }
            case .task:
                TaskEditorView { Task { await load() } }
            case .record:
                RecordEditorView { Task { await load() } }
            }
        }
    }

    // MARK: - 筛选条

    private func filterChips(palette: ThemePalette) -> some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(filters, id: \.self) { value in
                    let active = value == filter
                    Button {
                        filter = value
                    } label: {
                        Text(filterLabel(value))
                            .font(.footnote.weight(active ? .semibold : .regular))
                            .foregroundStyle(active ? palette.brandText : palette.textSecondary)
                            .padding(.horizontal, 13)
                            .padding(.vertical, 8)
                            .background(active ? palette.brand : palette.card, in: Capsule())
                            .overlay(Capsule().strokeBorder(palette.border, lineWidth: active ? 0 : 1))
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(.vertical, 2)
        }
    }

    private func filterLabel(_ value: String) -> String {
        switch value {
        case "RECENT": return "近期"
        case "ANNIVERSARY": return "纪念日"
        case "REMINDER": return "提醒"
        case "TASK": return "每日任务"
        case "ITEM": return "事项"
        case "PLAN": return "计划"
        case "RECORD": return "记一笔"
        default: return value
        }
    }

    // MARK: - 分组

    private func daySection(_ group: DayGroup, palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            SectionTitle(title: IhomyFormat.dayTitle(group.date), trailing: "\(group.items.count) 项")
            CardBox(padding: 12) {
                VStack(spacing: 0) {
                    ForEach(Array(group.items.enumerated()), id: \.element.identity) { index, item in
                        row(item, palette: palette)
                        if index < group.items.count - 1 {
                            Divider().overlay(palette.border).padding(.vertical, 4)
                        }
                    }
                }
            }
        }
    }

    @ViewBuilder
    private func row(_ item: ScheduleItem, palette: ThemePalette) -> some View {
        HStack(spacing: 10) {
            if let route = route(for: item) {
                NavigationLink(value: route) {
                    rowContent(item, palette: palette)
                }
                .buttonStyle(.plain)
            } else {
                rowContent(item, palette: palette)
            }
            if canToggle(item) {
                Button {
                    Task { await toggle(item) }
                } label: {
                    if togglingKeys.contains(item.identity) {
                        ProgressView().controlSize(.small)
                    } else {
                        Image(systemName: item.isDone ? "checkmark.circle.fill" : "circle")
                            .font(.title3)
                            .foregroundStyle(item.isDone ? palette.green : palette.textTertiary)
                    }
                }
                .buttonStyle(.plain)
                .disabled(togglingKeys.contains(item.identity))
                .accessibilityLabel(item.isDone ? "标记未完成" : "标记完成")
            }
        }
    }

    private func rowContent(_ item: ScheduleItem, palette: ThemePalette) -> some View {
        HStack(spacing: 12) {
            ZStack {
                Circle().fill(palette.brand.opacity(0.12))
                Image(systemName: ScheduleKind.icon(item.kind))
                    .font(.system(size: 15, weight: .medium))
                    .foregroundStyle(palette.brand)
            }
            .frame(width: 34, height: 34)
            VStack(alignment: .leading, spacing: 3) {
                Text(item.title ?? "未命名")
                    .font(.subheadline.weight(.medium))
                    .foregroundStyle(palette.text)
                    .strikethrough(item.isDone, color: palette.textTertiary)
                    .lineLimit(2)
                HStack(spacing: 6) {
                    let clock = IhomyFormat.clock(item.time)
                    if !clock.isEmpty {
                        Text(clock).font(.caption).foregroundStyle(palette.textSecondary)
                    }
                    if item.kind == "ANNIVERSARY", let days = item.days {
                        Text(days == 0 ? "就是今天" : "还有 \(days) 天")
                            .font(.caption)
                            .foregroundStyle(palette.brand)
                    }
                    if item.kind == "TASK", let repeatType = item.repeatType {
                        Text(RepeatType.label(repeatType))
                            .font(.caption)
                            .foregroundStyle(palette.textTertiary)
                    }
                    if item.kind == "PLAN", let status = item.status, status == "DONE" {
                        Text("已完成").font(.caption).foregroundStyle(palette.green)
                    }
                    if let names = item.memberNames, !names.isEmpty {
                        Text(names.joined(separator: "、"))
                            .font(.caption)
                            .foregroundStyle(palette.textTertiary)
                            .lineLimit(1)
                    }
                }
            }
            Spacer(minLength: 4)
            TagChip(text: ScheduleKind.label(item.kind))
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .contentShape(Rectangle())
    }

    private func undatedSection(palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            SectionTitle(title: "未定日期", trailing: "\(undated.count) 项")
            CardBox(padding: 12) {
                VStack(spacing: 0) {
                    ForEach(Array(undated.enumerated()), id: \.element.id) { index, item in
                        HStack(spacing: 10) {
                            Image(systemName: item.kind == "PLAN_TASK" ? "checklist" : "target")
                                .foregroundStyle(palette.brand)
                            VStack(alignment: .leading, spacing: 2) {
                                Text(item.title ?? "未命名")
                                    .font(.subheadline.weight(.medium))
                                    .foregroundStyle(palette.text)
                                if let planTitle = item.planTitle, !planTitle.isEmpty {
                                    Text(planTitle)
                                        .font(.caption)
                                        .foregroundStyle(palette.textTertiary)
                                }
                            }
                            Spacer()
                            TagChip(text: item.kind == "PLAN_TASK" ? "子任务" : "计划")
                        }
                        .padding(.vertical, 4)
                        if index < undated.count - 1 {
                            Divider().overlay(palette.border).padding(.vertical, 4)
                        }
                    }
                }
            }
        }
    }

    // MARK: - 路由与动作

    private func route(for item: ScheduleItem) -> NativeRoute? {
        switch item.kind {
        case "ANNIVERSARY": return .anniversary
        case "REMINDER": return .reminder
        case "TASK": return .task
        case "PLAN", "PLAN_TASK": return .plan
        case "LOAN", "FINANCE": return .book
        case "ITEM_EXPIRY": return .kitchen
        default: return nil
        }
    }

    private func canToggle(_ item: ScheduleItem) -> Bool {
        guard item.readOnly != true else { return false }
        switch item.kind {
        case "REMINDER", "TASK", "PLAN_TASK": return item.rawId != nil
        default: return false
        }
    }

    private func toggle(_ item: ScheduleItem) async {
        guard let id = item.rawId else { return }
        togglingKeys.insert(item.identity)
        defer { togglingKeys.remove(item.identity) }
        do {
            if item.kind == "PLAN_TASK" {
                let body = PlanTaskRequest(title: nil, assigneeId: nil, dueDate: nil, done: item.isDone ? 0 : 1)
                try await env.api.putVoid("/plan/task/\(id)", body: body)
            } else {
                var query = [URLQueryItem(name: "done", value: "true")]
                if item.kind == "TASK", let date = item.date {
                    query.append(URLQueryItem(name: "date", value: date))
                }
                try await env.api.postVoid("/reminder/\(id)/toggle-done", query: item.isDone ? [] : query, body: EmptyBody())
            }
            await load()
        } catch {
            errorText = apiMessage(error)
        }
    }

    // MARK: - 数据

    private func load() async {
        loading = true
        errorText = nil
        defer { loading = false }
        do {
            if filter == "RECENT" {
                let calendar = Calendar.current
                let now = Date()
                let start = calendar.date(from: calendar.dateComponents([.year, .month], from: now)) ?? now
                let endBase = calendar.date(byAdding: .month, value: 2, to: start) ?? now
                let end = calendar.date(byAdding: .day, value: -1, to: endBase) ?? now
                let response: ScheduleDaysResponse = try await env.api.get("/schedule/events", query: [
                    URLQueryItem(name: "from", value: IhomyDate.string(start)),
                    URLQueryItem(name: "to", value: IhomyDate.string(end))
                ])
                apply(response, onlyNonEmpty: true)
            } else {
                let response: ScheduleDaysResponse = try await env.api.get("/schedule/category-events", query: [
                    URLQueryItem(name: "type", value: filter)
                ])
                apply(response, onlyNonEmpty: true)
            }
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func apply(_ response: ScheduleDaysResponse, onlyNonEmpty: Bool) {
        let groups = response.days.keys.sorted().compactMap { key -> DayGroup? in
            let items = response.days[key] ?? []
            if onlyNonEmpty && items.isEmpty { return nil }
            return DayGroup(date: key, items: items)
        }
        dayGroups = groups
        undated = response.undated ?? []
    }
}
