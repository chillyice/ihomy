import SwiftUI
import UIKit

/// 日历按选中日归拢安排、只读来源和个人记录，清单默认在本月和下月内筛选。
struct ScheduleHubView: View {
    @Environment(\.chatDockInset) private var chatDockInset
    @Environment(AppEnvironment.self) private var env
    @State private var model = ScheduleHubModel()
    @State private var pendingDelete: ScheduleHubDeleteTarget?
    @State private var didConfigure = false
    @State private var didApplyAction = false
    @State private var highlightedRow: String?
    @State private var showAlmanac = false
    @State private var createAfterAlmanac = false
    @State private var showUpcoming = false
    @State private var showUndated = false
    @State private var lastToday = ScheduleLogic.todayString()
    @AppStorage("ihomy.schedule.showMonth") private var showMonth = false
    private let initialFilter: String?
    private let initialViewMode: String
    private let initialDate: String?
    private let initialCreate: Bool
    private let initialFocus: String?
    private let pageTitle: String

    /// 无参初始化供日程 Tab / 路由直接使用;独立分类页传入预设清单筛选与标题,
    /// 与 Web `/plan?tab=anniversary`、`?tab=plan&type=REMINDER` 展示同一页面口径。
    init(initialFilter: String? = nil, initialViewMode: String = "calendar", pageTitle: String = "日程提醒",
         initialDate: String? = nil, initialCreate: Bool = false, initialFocus: String? = nil) {
        self.initialFilter = initialFilter?.uppercased()
        self.initialViewMode = initialViewMode
        self.pageTitle = pageTitle
        self.initialDate = initialDate
        self.initialCreate = initialCreate
        self.initialFocus = initialFocus
    }

    var body: some View {
        ScrollViewReader { reader in
            pageContent
                .onChange(of: highlightedRow) { _, target in
                    if let target { reader.scrollTo(target, anchor: .center) }
                }
                .task(id: highlightedRow) {
                    guard let target = highlightedRow else { return }
                    try? await Task.sleep(nanoseconds: 3_000_000_000)
                    if !Task.isCancelled, highlightedRow == target { highlightedRow = nil }
                }
        }
    }

    private var pageContent: some View {
        let palette = env.theme.palette
        let mobile = env.layout.isMobileLayout
        let wide = env.layout.isWide
        return ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                topBar(palette: palette)
                if let errorText = model.errorText, !errorText.isEmpty {
                    ErrorBanner(message: errorText) {
                        Task { await model.reloadPrimary() }
                    }
                }
                if model.viewMode == "calendar" {
                    calendarContent(palette: palette)
                } else {
                    listContent(palette: palette)
                }
            }
            .padding(.horizontal, mobile ? 12 : 16)
            .padding(.top, 10)
            .padding(.bottom, max(28, chatDockInset))
            .frame(maxWidth: wide ? 1100 : 760)
            .frame(maxWidth: .infinity)
        }
        .ihomyPageBackground(palette)
        .navigationTitle(pageTitle)
        .navigationBarTitleDisplayMode(.inline)
        .refreshable {
            await model.reloadAll()
            consumePendingDate()
            consumePendingDetail()
        }
        .task {
            if !didConfigure {
                didConfigure = true
                model.attach(env)
                if let initialDate, ScheduleLogic.isDateString(initialDate),
                   let year = Int(initialDate.prefix(4)), let month = Int(initialDate.dropFirst(5).prefix(2)) {
                    model.selectedDate = initialDate
                    model.cursor = ScheduleMonthCursor(year: year, month: month)
                    model.viewMode = "calendar"
                } else if initialViewMode == "list" {
                    model.viewMode = "list"
                    if let initialFilter, ScheduleTypeName.allFilters.contains(initialFilter),
                       initialFilter != "RECORD" || model.isLoggedIn {
                        model.filter = initialFilter
                        model.categoryHistory = initialFilter != "RECENT"
                    }
                }
            }
            await model.loadAll(env: env)
            guard !Task.isCancelled else { return }
            consumePendingDate()
            consumePendingDetail()
            applyInitialAction()
        }
        .onChange(of: env.session.familyScopeKey) { _, _ in
            pendingDelete = nil
            model.attach(env)
            Task { await model.reloadAll() }
        }
        .onReceive(NotificationCenter.default.publisher(for: .familyQuickChange)) { notice in
            guard !env.session.isReview, notice.object as? String == env.session.familyScopeKey else { return }
            Task { await model.reloadAll() }
        }
        .onReceive(NotificationCenter.default.publisher(for: .NSCalendarDayChanged)) { _ in refreshDay() }
        .onReceive(NotificationCenter.default.publisher(for: UIApplication.didBecomeActiveNotification)) { _ in refreshDay() }
        .modifier(ScheduleToastOverlay(text: model.toastText, style: model.toastStyle))
        .sheet(item: editorBinding) { target in
            ScheduleDialogView(
                target: target,
                bundle: model.recordForEditor(target),
                members: model.members
            ) {
                await model.reloadAll()
            }
            .environment(env)
        }
        .sheet(item: detailBinding, onDismiss: {
            Task { await model.reloadAll() }
        }) { target in
            ScheduleDetailView(model: model, target: target)
                .environment(env)
        }
        .sheet(item: quickBinding) { target in
            QuickRecordView(model: model, target: target)
                .environment(env)
        }
        .sheet(isPresented: $showAlmanac, onDismiss: {
            if createAfterAlmanac {
                createAfterAlmanac = false
                model.openCreate(date: model.selectedDate)
            }
        }) {
            NavigationStack {
                AlmanacToolView(initialDate: model.selectedDate) { date, create in
                    model.selectDate(date)
                    createAfterAlmanac = create
                    showAlmanac = false
                }
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) {
                        Button("关闭") { showAlmanac = false }
                    }
                }
            }
            .environment(env)
        }
        .confirmationDialog(
            "删除确认",
            isPresented: deleteDialogBinding,
            titleVisibility: .visible,
            presenting: pendingDelete
        ) { target in
            Button("删除", role: .destructive) {
                Task { await confirmDelete(target) }
            }
            Button("取消", role: .cancel) {}
        } message: { target in
            Text("确定删除「\(target.title)」吗？")
        }
    }

    // MARK: - 绑定

    private var editorBinding: Binding<ScheduleEditorTarget?> {
        Binding(get: { model.editorTarget }, set: { model.editorTarget = $0 })
    }

    private var detailBinding: Binding<ScheduleDetailTarget?> {
        Binding(get: { model.detailTarget }, set: { model.detailTarget = $0 })
    }

    private var quickBinding: Binding<ScheduleQuickTarget?> {
        Binding(get: { model.quickTarget }, set: { model.quickTarget = $0 })
    }

    private var deleteDialogBinding: Binding<Bool> {
        Binding(get: { pendingDelete != nil }, set: { if !$0 { pendingDelete = nil } })
    }

    // MARK: - 顶部工具栏

    private func topBar(palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 8) {
                viewSwitcher(palette)
                Spacer(minLength: 0)
                if model.isLoggedIn { scheduleActions(palette) }
            }
            if model.viewMode == "list" {
                HStack {
                    filterMenu(palette)
                    if model.filter != "RECENT" {
                        IhomyMenu("查询范围") {
                            IhomyMenuButton("本月和下月") { model.setFilter(model.filter) }
                            IhomyMenuButton("分类历史") { model.setFilter(model.filter, history: true) }
                        } label: {
                            Label(model.categoryHistory ? "分类历史" : "本月和下月", systemImage: "chevron.down")
                                .font(.subheadline)
                                .foregroundStyle(palette.leafInk)
                        }
                        .accessibilityHint("切换查询范围")
                    }
                }
            }
        }
        .warmPageToolbar(palette)
    }

    private func scheduleActions(_ palette: ThemePalette) -> some View {
        HStack(spacing: 8) {
            sourceMenu(palette)
            Button {
                model.openCreate(date: model.selectedDate)
            } label: {
                Label("新建日程", systemImage: "plus")
            }
            .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
            .accessibilityLabel("新建日程")
        }
    }

    private func viewSwitcher(_ palette: ThemePalette) -> some View {
        HStack(spacing: 0) {
            switchButton("日历", value: "calendar", selected: model.viewMode == "calendar", palette: palette)
            switchButton("清单", value: "list", selected: model.viewMode == "list", palette: palette)
        }
        .padding(2)
        .background(palette.backgroundSecondary.opacity(0.55), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 9, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
    }

    private func switchButton(_ title: String, value: String, selected: Bool, palette: ThemePalette) -> some View {
        Button {
            model.setViewMode(value)
        } label: {
            Text(title)
                .font(.system(size: 12, weight: selected ? .semibold : .regular))
                .foregroundStyle(selected ? palette.leafInk : palette.textSecondary)
                .padding(.horizontal, 12)
                .frame(minHeight: env.layout.isMobileLayout ? 44 : 30)
                .background(selected ? palette.leafWash : Color.clear, in: RoundedRectangle(cornerRadius: 7, style: .continuous))
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(selected ? .isSelected : [])
    }

    private func filterMenu(_ palette: ThemePalette) -> some View {
        IhomyMenu("清单分类") {
            ForEach(ScheduleTypeName.allFilters.filter { model.isLoggedIn || $0 != "RECORD" }, id: \.self) { value in
                IhomyMenuButton {
                    model.setFilter(value)
                } label: {
                    HStack {
                        Text(ScheduleTypeName.label(value))
                        if model.filter == value {
                            Image(systemName: "checkmark")
                        }
                    }
                }
            }
        } label: {
            HStack(spacing: 6) {
                Text(model.filter == "RECENT" ? "本月和下月" : ScheduleTypeName.label(model.filter))
                    .font(.system(size: 12, weight: .medium))
                    .foregroundStyle(palette.text)
                Spacer(minLength: 2)
                Image(systemName: "chevron.down")
                    .font(.system(size: 9, weight: .semibold))
                    .foregroundStyle(palette.textSecondary)
            }
            .padding(.horizontal, 10)
            .frame(maxWidth: env.layout.isMobileLayout ? .infinity : 180, minHeight: env.layout.isMobileLayout ? 44 : 32)
            .background(palette.card, in: RoundedRectangle(cornerRadius: 8, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 8, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
        }
        .accessibilityLabel("清单分类：\(ScheduleTypeName.label(model.filter))")
    }

    private func sourceMenu(_ palette: ThemePalette) -> some View {
        IhomyMenu("来源筛选") {
            ForEach(ScheduleLogic.sourceOptions, id: \.self) { source in
                let enabled = model.sourcePrefs[source] ?? true
                IhomyMenuButton {
                    model.setSource(source, enabled: !enabled)
                } label: {
                    HStack {
                        Text(ScheduleLogic.sourceLabel(source))
                        if enabled {
                            Image(systemName: "checkmark")
                        }
                    }
                }
            }
        } label: {
            Image(systemName: "line.3.horizontal.decrease.circle")
                .font(.system(size: 16, weight: .medium))
                .foregroundStyle(palette.textSecondary)
                .frame(width: env.layout.isMobileLayout ? 44 : 32, height: env.layout.isMobileLayout ? 44 : 32)
                .background(palette.card, in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 8, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
        }
        .accessibilityLabel("来源筛选")
    }

    // MARK: - 日历视图

    @ViewBuilder
    private func calendarContent(palette: ThemePalette) -> some View {
        if model.loadingPrimary && model.calendarDays.isEmpty && model.eventsDays.isEmpty {
            LoadingBlock()
        } else if env.layout.isWide {
            ScheduleWideColumnsLayout(spacing: 16, leftRatio: 0.58) {
                datePicker(palette)
                dayPanel(palette: palette)
            }
        } else {
            datePicker(palette)
            dayPanel(palette: palette)
        }
    }

    private func datePicker(_ palette: ThemePalette) -> some View {
        let compact = env.layout.isMobileLayout && !showMonth
        return VStack(alignment: .leading, spacing: 6) {
            ScheduleCalendarView(
                cells: compact ? ScheduleLogic.weekCells(model.monthCells, selected: model.selectedDate) : model.monthCells,
                calendarDays: model.calendarDays,
                eventsDays: model.eventsDays,
                sourcePrefs: model.sourcePrefs,
                selected: model.selectedDate,
                title: model.monthTitle,
                onShift: { delta in
                    if compact { model.selectDate(ScheduleLogic.addDays(model.selectedDate, 7 * delta)) }
                    else { model.shiftMonth(delta) }
                },
                onToday: { model.goToday() },
                onSelect: { model.selectDate($0) }
            )
            if env.layout.isMobileLayout || model.showUndated || !model.pinnedUpcoming.isEmpty {
                calendarFooter(palette)
            }
            if showUpcoming && model.isLoggedIn {
                ScheduleUpcomingView(items: model.pinnedUpcoming) { model.openUpcoming($0) }
            }
            if showUndated && model.showUndated { undatedView() }
        }
    }

    private func calendarFooter(_ palette: ThemePalette) -> some View {
        HStack(spacing: 10) {
            if model.isLoggedIn && !model.pinnedUpcoming.isEmpty {
                Button("未来 7 天") { showUpcoming.toggle() }
                    .accessibilityValue(showUpcoming ? "已展开" : "已收起")
            }
            if !env.layout.isMobileLayout, let next = model.pinnedUpcoming.first(where: { $0.time?.isEmpty == false }) {
                Text("\(String((next.time ?? "").prefix(5))) \(next.displayTitle)")
                    .foregroundStyle(palette.textSecondary)
                    .lineLimit(1)
            }
            Spacer(minLength: 0)
            if env.layout.isMobileLayout {
                Button(showMonth ? "收起月历" : "展开月历") { showMonth.toggle() }
            }
            if model.showUndated {
                Button("待安排 · \(model.undated.count)") { showUndated.toggle() }
                    .accessibilityValue(showUndated ? "已展开" : "已收起")
            }
        }
        .font(.subheadline)
        .foregroundStyle(palette.leafInk)
        .padding(.horizontal, 6)
        .frame(minHeight: 40)
    }

    private func dayPanel(palette: ThemePalette) -> some View {
        ScheduleDayPanelView(
            date: model.selectedDate,
            items: model.selectedDayItems,
            info: model.selectedCalendarDay,
            isLoggedIn: model.isLoggedIn,
            canShowEmpty: !model.loadingPrimary && model.errorText == nil,
            onAlmanac: { showAlmanac = true },
            onCreate: { model.openCreate(date: model.selectedDate) },
            onRecord: { model.openQuickRecord() },
            hintProvider: { item in model.hint(for: item) },
            recordReadOnlyProvider: { item in recordReadOnly(item) },
            busyIds: model.busyIds,
            onOpen: { item in model.openDetail(item) },
            onEdit: { item in model.openEdit(item) },
            onDelete: { item in queueDelete(item) },
            onToggle: { item in Task { await model.toggle(item) } }
        )
    }

    private func undatedView() -> some View {
        ScheduleUndatedView(
            items: model.undated,
            highlightedRow: highlightedRow,
            onArrange: { item in model.openPlanEditor(undated: item) },
            onEdit: { item in model.openPlanEditor(undated: item) },
            onDelete: { item in queueDeleteUndated(item) },
            onToggle: { item in Task { await model.toggleUndated(item) } },
            onOpenPlan: { item in model.openUndatedPlan(item) }
        )
    }

    // MARK: - 清单视图

    @ViewBuilder
    private func listContent(palette: ThemePalette) -> some View {
        if model.loadingPrimary && model.listGroups.isEmpty && !model.showUndated {
            LoadingBlock()
        } else {
            VStack(alignment: .leading, spacing: 12) {
                if model.loadingPrimary && !model.listGroups.isEmpty {
                    HStack(spacing: 6) {
                        Spacer()
                        ProgressView().controlSize(.small)
                        Text("加载中…")
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textTertiary)
                    }
                }
                ScheduleListModeView(
                    groups: model.listGroups,
                    highlightedRow: highlightedRow,
                    loading: model.loadingPrimary || model.errorText != nil,
                    isLoggedIn: model.isLoggedIn,
                    hintProvider: { item in model.hint(for: item) },
                    recordReadOnlyProvider: { item in recordReadOnly(item) },
                    busyIds: model.busyIds,
                    onOpen: { item in model.openDetail(item) },
                    onEdit: { item in model.openEdit(item) },
                    onDelete: { item in queueDelete(item) },
                    onToggle: { item in Task { await model.toggle(item) } }
                )
                if model.showUndated {
                    undatedView()
                }
            }
        }
    }

    // MARK: - 辅助逻辑

    private func refreshDay() {
        let today = ScheduleLogic.todayString()
        guard today != lastToday else { return }
        if model.selectedDate == lastToday { model.selectDate(today) }
        lastToday = today
        Task { await model.reloadAll() }
    }

    private func recordReadOnly(_ item: ScheduleItem) -> Bool {
        switch item.kind {
        case "ANNIVERSARY":
            return model.anniversaryRecord(for: item)?.readOnly == true
        case "REMINDER", "TASK":
            return model.reminderRecord(for: item)?.readOnly == true
        case "PLAN":
            return model.planRecord(for: item)?.readOnly == true
        case "PLAN_TASK":
            return model.planRecord(id: item.planId)?.readOnly == true
        case "RECORD":
            return true
        default:
            return false
        }
    }

    private func queueDelete(_ item: ScheduleItem) {
        guard !item.blocksWrite, !recordReadOnly(item), let id = item.rawId else { return }
        let title: String
        if item.kind == "ANNIVERSARY" {
            title = model.anniversaryRecord(for: item)?.name ?? item.displayTitle
        } else {
            title = item.displayTitle
        }
        pendingDelete = ScheduleHubDeleteTarget(
            uid: item.identity,
            title: title,
            kind: item.kind,
            rawId: id,
            undated: nil
        )
    }

    private func queueDeleteUndated(_ item: UndatedItem) {
        guard let id = item.rawId else { return }
        pendingDelete = ScheduleHubDeleteTarget(
            uid: "undated-\(item.id)",
            title: item.title ?? "",
            kind: item.kind,
            rawId: id,
            undated: item
        )
    }

    private func confirmDelete(_ target: ScheduleHubDeleteTarget) async {
        pendingDelete = nil
        if let undated = target.undated {
            _ = await model.deleteUndated(undated)
        } else {
            _ = await model.deleteItem(kind: target.kind, id: target.rawId, title: target.title)
        }
    }

    private func applyInitialAction() {
        guard !didApplyAction, model.detailTarget == nil else { return }
        if initialCreate {
            guard env.session.isLoggedIn else { return }
            didApplyAction = true
            model.openCreate(date: model.selectedDate)
        } else if model.viewMode == "list", let raw = initialFocus, let id = Int64(raw), id > 0 {
            didApplyAction = true
            let scheduled = model.listGroups.flatMap { $0.items }.first { $0.kind == "PLAN" && $0.rawId == id }
            highlightedRow = scheduled?.id ?? model.undated.first { $0.kind == "PLAN" && $0.rawId == id }?.id
        }
    }

    private func consumePendingDate() {
        guard let date = env.router.pendingScheduleDate else { return }
        env.router.pendingScheduleDate = nil
        guard ScheduleLogic.isDateString(date) else { return }
        model.viewMode = "calendar"
        model.selectDate(date)
        Task { await model.reloadPrimary() }
    }

    /// 处理通知/聊天里的 `/plan?kind=ANNIVERSARY&id=` 详情深链,
    /// 等列表加载完成后按 id 打开对应纪念日/计划/提醒详情。
    private func consumePendingDetail() {
        guard let kind = env.router.pendingScheduleDetailKind,
              let raw = env.router.pendingScheduleDetailId else { return }
        env.router.pendingScheduleDetailKind = nil
        env.router.pendingScheduleDetailId = nil
        guard let id = Int64(raw) else { return }
        let normalized = kind == "REMINDER" || kind == "TASK" ? "REMINDER" : kind
        switch normalized {
        case "ANNIVERSARY":
            guard model.anniversaries.contains(where: { $0.id == id }) else { return }
        case "PLAN":
            guard model.plans.contains(where: { $0.id == id }) else { return }
        case "REMINDER":
            guard model.reminders.contains(where: { $0.id == id }) else { return }
        default:
            return
        }
        model.detailTarget = ScheduleDetailTarget(kind: normalized, itemId: id, event: nil)
    }
}

// MARK: - 删除确认目标

private struct ScheduleHubDeleteTarget: Identifiable {
    let uid: String
    let title: String
    let kind: String
    let rawId: Int64
    let undated: UndatedItem?
    var id: String { uid }
}

// MARK: - 宽屏双栏

struct ScheduleWideColumnsLayout: Layout {
    let spacing: CGFloat
    let leftRatio: CGFloat

    struct Frames {
        let calendar: CGRect
        let details: CGRect

        var size: CGSize {
            CGSize(width: max(calendar.maxX, details.maxX), height: max(calendar.maxY, details.maxY))
        }
    }

    /// isWide 判断的是整个窗口。暖居侧栏、页边距、分屏会进一步占用日程的实际可用宽度。
    /// 保留七列日期的触控空间和右栏的中文标题，任一子视图实测放不下时整行上下排。
    func frames(for proposedWidth: CGFloat?, measure: (Int, CGFloat) -> CGSize) -> Frames {
        let proposed = proposedWidth ?? 760
        let width = proposed.isFinite ? max(0, proposed) : 1100
        let usable = width - spacing
        let minimumCalendar: CGFloat = 2 * 16 + 6 * 4 + 7 * 44
        let minimumDetails: CGFloat = 300
        if usable >= minimumCalendar + minimumDetails {
            let left = min(usable - minimumDetails, max(minimumCalendar, usable * leftRatio))
            let right = usable - left
            let calendar = measure(0, left)
            let details = measure(1, right)
            if calendar.width <= left + 0.5, details.width <= right + 0.5 {
                return Frames(calendar: CGRect(x: 0, y: 0, width: left, height: calendar.height),
                              details: CGRect(x: left + spacing, y: 0, width: right, height: details.height))
            }
        }
        let calendarHeight = measure(0, width).height
        let detailsHeight = measure(1, width).height
        return Frames(calendar: CGRect(x: 0, y: 0, width: width, height: calendarHeight),
                      details: CGRect(x: 0, y: calendarHeight + spacing, width: width, height: detailsHeight))
    }

    private func measured(_ width: CGFloat?, subviews: Subviews) -> Frames {
        frames(for: width) { index, proposed in
            subviews[index].sizeThatFits(ProposedViewSize(width: proposed, height: nil))
        }
    }

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        guard subviews.count == 2 else { return subviews.first?.sizeThatFits(proposal) ?? .zero }
        return measured(proposal.width, subviews: subviews).size
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        guard subviews.count == 2 else {
            subviews.first?.place(at: bounds.origin, anchor: .topLeading, proposal: proposal)
            return
        }
        let result = measured(bounds.width, subviews: subviews)
        for (index, frame) in [result.calendar, result.details].enumerated() {
            subviews[index].place(at: CGPoint(x: bounds.minX + frame.minX, y: bounds.minY + frame.minY),
                                  anchor: .topLeading, proposal: ProposedViewSize(width: frame.width, height: nil))
        }
    }
}
