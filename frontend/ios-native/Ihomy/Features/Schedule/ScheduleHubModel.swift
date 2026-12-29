import Foundation
import Observation
import SwiftUI
import UIKit

/// 日程主页的数据与交互状态:月历、清单、近期提醒、待安排、家庭明细与各类弹窗入口。
/// 数据路径对应 Web `Schedule.vue` 的三条:月历基础+月区间聚合、清单区间/分类聚合、家庭明细。
@MainActor
@Observable
final class ScheduleHubModel {
    @ObservationIgnored weak var env: AppEnvironment?

    var isLoggedIn = false
    var viewMode = "calendar"
    var filter = "RECENT"
    var categoryHistory = false

    var selectedDate: String = ScheduleLogic.todayString()
    var cursor: ScheduleMonthCursor = ScheduleLogic.cursor()
    var sourcePrefs: [String: Bool] = ScheduleLogic.loadSourcePrefs()

    var calendarDays: [String: ScheduleCalendarDay] = [:]
    private var serverDays: [String: [ScheduleItem]] = [:]
    private var phoneDays: [String: [ScheduleItem]] = [:]
    private var phoneScope = ""

    var eventsDays: [String: [ScheduleItem]] {
        guard DeviceCalendar.shared.showDevice, isLoggedIn, phoneScope == env?.session.familyScopeKey else {
            return serverDays
        }
        return serverDays.merging(phoneDays, uniquingKeysWith: +)
    }

    private func loadPhoneCalendar(from: String, to: String) {
        phoneScope = env?.session.familyScopeKey ?? ""
        phoneDays = isLoggedIn ? DeviceCalendar.shared.deviceDays(from: from, to: to) : [:]
    }
    var undated: [UndatedItem] = []

    var upcoming: [ScheduleItem] = []
    var plans: [PlanItem] = []
    var reminders: [ReminderItem] = []
    var anniversaries: [AnniversaryItem] = []
    var members: [MemberItem] = []

    var loadingPrimary = false
    var loadingDetails = false
    var errorText: String?
    var didLoad = false
    var toastText: String?
    var toastStyle: MobileToastStyle = .normal

    var editorTarget: ScheduleEditorTarget?
    var detailTarget: ScheduleDetailTarget?
    var quickTarget: ScheduleQuickTarget?
    var busyIds: Set<String> = []

    // 日历和清单写同一份日期数据，切换视图时也要丢弃上一轮请求。
    @ObservationIgnored private var primarySeq = 0
    @ObservationIgnored private var primaryScope = ""
    @ObservationIgnored private var toastTask: Task<Void, Never>?

    func attach(_ env: AppEnvironment) {
        self.env = env
        if isLoggedIn != env.session.isLoggedIn || accountScope != env.session.familyScopeKey {
            primarySeq += 1
            accountScope = env.session.familyScopeKey
            serverDays = [:]
            phoneDays = [:]
            upcoming = []
            undated = []
            members = []
            reminders = []
            plans = []
            anniversaries = []
            editorTarget = nil
            detailTarget = nil
            quickTarget = nil
            categoryHistory = false
            if filter == "RECORD" { filter = "RECENT" }
        }
        isLoggedIn = env.session.isLoggedIn
    }

    @ObservationIgnored private var accountScope: String?

    // MARK: - 读取

    var monthTitle: String { "\(cursor.year) 年 \(cursor.month) 月" }

    var monthCells: [ScheduleCalendarCell] {
        ScheduleLogic.monthGrid(year: cursor.year, month: cursor.month)
    }

    var pinnedUpcoming: [ScheduleItem] {
        upcoming.filter { sourcePrefs[ScheduleLogic.source(of: $0)] != false && !$0.isDone && $0.kind != "RECORD" }
    }

    var selectedDayItems: [ScheduleItem] {
        ScheduleLogic.sortEvents((eventsDays[selectedDate] ?? []).filter {
            sourcePrefs[ScheduleLogic.source(of: $0)] != false
        })
    }

    var selectedCalendarDay: ScheduleCalendarDay? { calendarDays[selectedDate] }

    var listGroups: [DayGroup] {
        ScheduleLogic.buildList(days: eventsDays, filter: filter, prefs: sourcePrefs)
    }

    var showUndated: Bool { isLoggedIn && !undated.isEmpty }
    var isLoading: Bool { loadingPrimary }

    func items(for date: String) -> [ScheduleItem] {
        (eventsDays[date] ?? []).filter { sourcePrefs[ScheduleLogic.source(of: $0)] != false }
    }

    func anniversaryRecord(for item: ScheduleItem) -> AnniversaryItem? {
        anniversaries.first { $0.id == item.rawId }
    }

    func planRecord(for item: ScheduleItem) -> PlanItem? {
        plans.first { $0.id == item.rawId }
    }

    func planRecord(id: Int64?) -> PlanItem? {
        guard let id else { return nil }
        return plans.first { $0.id == id }
    }

    func reminderRecord(for item: ScheduleItem) -> ReminderItem? {
        reminders.first { $0.id == item.rawId }
    }

    func hint(for item: ScheduleItem) -> String {
        let remindDays = item.kind == "ANNIVERSARY" ? anniversaryRecord(for: item)?.remindDaysBefore : nil
        return ScheduleLogic.hint(for: item, remindDaysBefore: remindDays)
    }

    func recordForEditor(_ target: ScheduleEditorTarget) -> ScheduleRecordBundle {
        guard let id = target.itemId else { return ScheduleRecordBundle() }
        let kind = target.kind
        if kind == "ANNIVERSARY" { return ScheduleRecordBundle(anniversary: anniversaries.first { $0.id == id }) }
        if kind == "PLAN" { return ScheduleRecordBundle(plan: plans.first { $0.id == id }) }
        if kind == "REMINDER" || kind == "TASK" { return ScheduleRecordBundle(reminder: reminders.first { $0.id == id }) }
        return ScheduleRecordBundle()
    }

    // MARK: - 加载

    func loadAll(env: AppEnvironment) async {
        attach(env)
        await withTaskGroup(of: Void.self) { group in
            group.addTask { @MainActor [weak self] in
                guard let self else { return }
                await self.loadLists()
            }
            group.addTask { @MainActor [weak self] in
                guard let self else { return }
                if self.viewMode == "calendar" { await self.loadMonth() } else { await self.loadListData() }
            }
        }
        didLoad = true
    }

    func reloadAll() async {
        guard let env else { return }
        attach(env)
        await withTaskGroup(of: Void.self) { group in
            group.addTask { @MainActor [weak self] in
                guard let self else { return }
                await self.loadLists()
            }
            group.addTask { @MainActor [weak self] in
                guard let self else { return }
                if self.viewMode == "calendar" { await self.loadMonth() } else { await self.loadListData() }
            }
        }
    }

    func reloadPrimary() async {
        if viewMode == "calendar" { await loadMonth() } else { await loadListData() }
    }

    private func startPrimary(_ scope: String) -> Int {
        primarySeq += 1
        if scope != primaryScope {
            primaryScope = scope
            serverDays = [:]
            undated = []
            calendarDays = [:]
        }
        loadingPrimary = true
        errorText = nil
        return primarySeq
    }

    func loadMonth() async {
        guard let env else { return }
        attach(env)
        let key = ScheduleLogic.monthKey(cursor.year, cursor.month)
        let seq = startPrimary("month:\(key)")
        let fromTo = ScheduleLogic.monthRange(year: cursor.year, month: cursor.month)
        loadPhoneCalendar(from: fromTo.from, to: fromTo.to)

        var calendarError: String?
        do {
            let cal: ScheduleCalendarResponse = try await env.api.get(
                "/public/calendar",
                query: [URLQueryItem(name: "month", value: key)]
            )
            guard seq == primarySeq else { return }
            calendarDays = Dictionary(cal.days.map { ($0.date, $0) }, uniquingKeysWith: { _, latest in latest })
        } catch {
            guard seq == primarySeq else { return }
            calendarError = apiMessage(error)
        }

        var eventsError: String?
        do {
            let ev: ScheduleDaysResponse = try await env.api.get(
                "/schedule/events",
                query: [
                    URLQueryItem(name: "from", value: fromTo.from),
                    URLQueryItem(name: "to", value: fromTo.to)
                ]
            )
            guard seq == primarySeq else { return }
            serverDays = ev.days
            undated = isLoggedIn ? (ev.undated ?? []) : []
        } catch {
            eventsError = apiMessage(error)
        }

        guard seq == primarySeq else { return }
        if let calendarError {
            errorText = calendarError
        } else if let eventsError, isLoggedIn {
            errorText = eventsError
        }
        loadingPrimary = false
    }

    func loadListData() async {
        guard let env else { return }
        attach(env)
        let history = categoryHistory && !["RECENT", "ALL"].contains(filter)
        let seq = startPrimary(history ? "history:\(filter)" : "two-months")
        phoneDays = [:]
        do {
            let ev: ScheduleDaysResponse
            if !history {
                let today = ScheduleLogic.todayString()
                let year = Int(today.prefix(4)) ?? cursor.year
                let month = Int(today.dropFirst(5).prefix(2)) ?? cursor.month
                let range = ScheduleLogic.monthSpanRange(year: year, month: month, span: 2)
                loadPhoneCalendar(from: range.from, to: range.to)
                ev = try await env.api.get(
                    "/schedule/events",
                    query: [
                        URLQueryItem(name: "from", value: range.from),
                        URLQueryItem(name: "to", value: range.to)
                    ]
                )
            } else {
                ev = try await env.api.get(
                    "/schedule/category-events",
                    query: [URLQueryItem(name: "type", value: filter)]
                )
            }
            guard seq == primarySeq else { return }
            serverDays = ev.days
            undated = isLoggedIn ? (ev.undated ?? []) : []
        } catch {
            guard seq == primarySeq else { return }
            errorText = apiMessage(error)
        }
        if seq == primarySeq { loadingPrimary = false }
    }

    func loadUpcoming() async {
        guard let env, isLoggedIn else {
            upcoming = []
            return
        }
        if let list: [ScheduleItem] = try? await env.api.get(
            "/schedule/upcoming",
            query: [URLQueryItem(name: "days", value: "7")]
        ) {
            upcoming = list
        }
    }

    func loadLists() async {
        guard let env else { return }
        attach(env)
        let scope = env.session.familyScopeKey
        loadingDetails = true
        async let anniTask: [AnniversaryItem]? = try? await env.api.get("/anniversary/list")
        async let memberTask: [MemberItem]? = isLoggedIn ? (try? await env.api.get("/member/list")) : nil
        async let planTask: [PlanItem]? = isLoggedIn ? (try? await env.api.get("/plan/list")) : nil
        async let reminderTask: [ReminderItem]? = isLoggedIn ? (try? await env.api.get("/reminder/list")) : nil
        async let upcomingTask: [ScheduleItem]? = isLoggedIn
            ? (try? await env.api.get("/schedule/upcoming", query: [URLQueryItem(name: "days", value: "7")]))
            : nil
        let (anni, mem, pl, rem, up) = await (anniTask, memberTask, planTask, reminderTask, upcomingTask)
        guard scope == env.session.familyScopeKey else { return }
        if let anni { anniversaries = anni }
        if let mem { members = mem }
        if let pl { plans = pl }
        if let rem { reminders = rem }
        if let up { upcoming = up }
        loadingDetails = false
    }

    // MARK: - 导航 / 视图切换

    func setViewMode(_ mode: String) {
        guard viewMode != mode else { return }
        viewMode = mode
        Task { await reloadPrimary() }
    }

    func setFilter(_ value: String, history: Bool = false) {
        guard value != "RECORD" || isLoggedIn else { return }
        guard filter != value || history != categoryHistory else { return }
        let reload = categoryHistory || history
        filter = value
        categoryHistory = history
        if viewMode == "list" && reload {
            Task { await loadListData() }
        }
    }

    func selectDate(_ date: String) {
        guard ScheduleLogic.isDateString(date) else { return }
        selectedDate = date
        let parts = date.split(separator: "-")
        if parts.count >= 2, let y = Int(parts[0]), let m = Int(parts[1]), y != cursor.year || m != cursor.month {
            cursor = ScheduleMonthCursor(year: y, month: m)
            if viewMode == "calendar" { Task { await loadMonth() } }
        }
    }

    func shiftMonth(_ delta: Int) {
        let next = ScheduleLogic.shiftMonth(year: cursor.year, month: cursor.month, delta: delta)
        cursor = next
        if viewMode == "calendar" {
            let parts = selectedDate.split(separator: "-")
            let selYear = parts.count > 0 ? (Int(parts[0]) ?? next.year) : next.year
            let selMonth = parts.count > 1 ? (Int(parts[1]) ?? next.month) : next.month
            if selYear != next.year || selMonth != next.month {
                let firstDay = ScheduleLogic.ymd(next.year, next.month, 1)
                selectedDate = firstDay
            }
            Task { await loadMonth() }
        } else if viewMode == "list" && (filter == "RECENT" || filter == "ALL") {
            // 清单近期按本月+下月，翻月仅切换「本月」参考日
        }
    }

    func goToday() {
        let today = ScheduleLogic.todayString()
        selectDate(today)
        if cursor != ScheduleLogic.cursor() {
            cursor = ScheduleLogic.cursor()
            if viewMode == "calendar" { Task { await loadMonth() } }
        }
        if viewMode == "list" { Task { await reloadPrimary() } }
    }

    func setSource(_ source: String, enabled: Bool) {
        sourcePrefs[source] = enabled
        ScheduleLogic.saveSourcePrefs(sourcePrefs)
    }

    func openUpcoming(_ item: ScheduleItem) {
        guard let date = item.date, ScheduleLogic.isDateString(date) else { return }
        viewMode = "calendar"
        selectDate(date)
        if viewMode == "calendar" { Task { await reloadPrimary() } }
    }

    // MARK: - 弹窗入口

    func openCreate(date: String? = nil) {
        guard isLoggedIn else { return }
        editorTarget = ScheduleEditorTarget(kind: "ITEM", itemId: nil, date: date, lockedType: false)
    }

    func openPlanEditor(undated: UndatedItem? = nil) {
        guard isLoggedIn else { return }
        if let undated, undated.kind == "PLAN", let id = undated.rawId {
            editorTarget = ScheduleEditorTarget(kind: "PLAN", itemId: id, date: nil, lockedType: true)
        } else {
            editorTarget = ScheduleEditorTarget(kind: "PLAN", itemId: nil, date: nil, lockedType: false)
        }
    }

    func openQuickRecord(tab: String = "record", itemKey: String? = nil, itemName: String? = nil,
                         date: String? = nil, recordID: Int64? = nil) {
        guard isLoggedIn else { return }
        let day = date ?? selectedDate
        guard ScheduleLogic.isDateString(day), day <= ScheduleLogic.todayString() else { return }
        if tab == "report" {
            quickTarget = .report(itemKey: itemKey, itemName: itemName, date: day, recordID: recordID)
        } else {
            quickTarget = .record(date: day)
        }
    }

    func openEdit(_ item: ScheduleItem) {
        guard isLoggedIn, !item.blocksWrite else { return }
        guard let id = item.rawId else { return }
        let kind = item.kind == "PLAN_TASK" ? "PLAN" : item.kind
        if kind == "PLAN", item.isFromPlan, let planId = item.planId {
            editorTarget = ScheduleEditorTarget(kind: "PLAN", itemId: planId, date: nil, lockedType: true)
            return
        }
        guard ["REMINDER", "TASK", "ANNIVERSARY", "PLAN"].contains(kind) else { return }
        if item.kind == "ANNIVERSARY" && anniversaryRecord(for: item) == nil {
            toast("数据还在加载，请稍后重试", style: .warning)
            Task { await loadLists() }
            return
        }
        if item.kind == "PLAN" && planRecord(for: item) == nil {
            toast("数据还在加载，请稍后重试", style: .warning)
            Task { await loadLists() }
            return
        }
        if (item.kind == "REMINDER" || item.kind == "TASK") && reminderRecord(for: item) == nil {
            toast("数据还在加载，请稍后重试", style: .warning)
            Task { await loadLists() }
            return
        }
        editorTarget = ScheduleEditorTarget(kind: kind, itemId: id, date: item.date, lockedType: true)
    }

    func openDetail(_ item: ScheduleItem) {
        if item.kind == "RECORD" {
            openQuickRecord(tab: "report", itemKey: item.itemKey, itemName: item.title, date: item.date, recordID: item.rawId)
            return
        }
        if item.isReadOnlySource {
            if let link = item.link, !link.isEmpty {
                if link.hasPrefix("http://") || link.hasPrefix("https://") {
                    if let url = URL(string: link) { UIApplication.shared.open(url) }
                } else {
                    env?.handle(link: link)
                }
            }
            return
        }
        guard let id = item.rawId else { return }
        if item.blocksWrite {
            detailTarget = ScheduleDetailTarget(kind: item.kind == "TASK" ? "TASK" : item.kind, itemId: id, event: item)
            return
        }
        if item.kind == "REMINDER" || item.kind == "TASK" {
            openEdit(item)
            return
        }
        if item.kind == "PLAN_TASK" {
            if let planId = item.planId {
                detailTarget = ScheduleDetailTarget(kind: "PLAN", itemId: planId, event: nil)
            }
            return
        }
        if ["PLAN", "ANNIVERSARY"].contains(item.kind) {
            detailTarget = ScheduleDetailTarget(kind: item.kind, itemId: id, event: item)
        }
    }

    func openUndatedPlan(_ item: UndatedItem) {
        guard let planId = item.planId else { return }
        detailTarget = ScheduleDetailTarget(kind: "PLAN", itemId: planId, event: nil)
    }

    func openReadOnlyDetail(_ item: ScheduleItem) {
        guard let id = item.rawId else { return }
        detailTarget = ScheduleDetailTarget(kind: item.kind, itemId: id, event: item)
    }

    // MARK: - 勾选 / 完成

    func toggle(_ item: ScheduleItem) async {
        guard let env, isLoggedIn, !item.blocksWrite else { return }
        guard let id = item.rawId else { return }
        let busyKey = "toggle-\(item.identity)"
        guard !busyIds.contains(busyKey) else { return }
        busyIds.insert(busyKey)
        defer { busyIds.remove(busyKey) }
        do {
            if item.kind == "PLAN_TASK" {
                try await env.api.putVoid("/plan/task/\(id)", body: PlanTaskRequest(title: nil, assigneeId: nil, dueDate: nil, done: item.done == true ? 0 : 1))
                await reloadAll()
            } else if item.kind == "REMINDER" || item.kind == "TASK" {
                var query: [URLQueryItem] = []
                if item.kind == "TASK", let date = item.date {
                    query.append(URLQueryItem(name: "date", value: date))
                }
                try await env.api.postVoid("/reminder/\(id)/toggle-done", query: query, body: EmptyBody())
                await reloadPrimary()
                await loadUpcoming()
            }
        } catch {
            toast(apiMessage(error), style: .error)
        }
    }

    func toggleUndated(_ item: UndatedItem) async {
        guard let env, isLoggedIn, let id = item.rawId else { return }
        do {
            if item.kind == "PLAN_TASK" {
                try await env.api.putVoid("/plan/task/\(id)", body: PlanTaskRequest(title: nil, assigneeId: nil, dueDate: nil, done: item.done == true ? 0 : 1))
            } else {
                try await env.api.putVoid("/plan/\(id)", body: PlanRequest(title: nil, description: nil, targetDate: nil, calendar: nil, status: item.done == true ? "ACTIVE" : "DONE", remindTime: nil, lunarMonth: nil, lunarDay: nil, isLeap: nil))
            }
            await reloadAll()
        } catch {
            toast(apiMessage(error), style: .error)
        }
    }

    func deleteUndated(_ item: UndatedItem) async -> Bool {
        guard let env, isLoggedIn, let id = item.rawId else { return false }
        do {
            if item.kind == "PLAN_TASK" {
                try await env.api.deleteVoid("/plan/task/\(id)")
            } else {
                try await env.api.deleteVoid("/plan/\(id)")
            }
            toast("已删除", style: .success)
            await reloadAll()
            return true
        } catch {
            toast(apiMessage(error), style: .error)
            return false
        }
    }

    func deleteItem(kind: String, id: Int64, title: String?) async -> Bool {
        guard let env, isLoggedIn else { return false }
        do {
            switch kind {
            case "RECORD":
                try await env.api.deleteVoid("/schedule/record/\(id)")
            case "ANNIVERSARY":
                try await env.api.deleteVoid("/anniversary/\(id)")
            case "REMINDER", "TASK":
                try await env.api.deleteVoid("/reminder/\(id)")
            case "PLAN":
                try await env.api.deleteVoid("/plan/\(id)")
            default:
                return false
            }
            toast("已删除", style: .success)
            detailTarget = nil
            await reloadAll()
            return true
        } catch {
            toast(apiMessage(error), style: .error)
            return false
        }
    }

    // MARK: - 轻提示(手机壳走全局 toast，桌面在本页浮层展示)

    func toast(_ text: String, style: MobileToastStyle = .normal) {
        if let env, env.layout.isMobileLayout {
            env.showMobileToast(text, style: style)
            return
        }
        toastTask?.cancel()
        toastStyle = style
        withAnimation(.easeOut(duration: 0.18)) { toastText = text }
        toastTask = Task { [weak self] in
            try? await Task.sleep(nanoseconds: 2_400_000_000)
            guard !Task.isCancelled else { return }
            guard let self, self.toastText == text else { return }
            withAnimation(.easeIn(duration: 0.2)) { self.toastText = nil }
        }
    }

    func onQuickChanged() async {
        try? await Task.sleep(nanoseconds: 250_000_000)
        await reloadAll()
    }
}

struct ScheduleRecordBundle {
    var anniversary: AnniversaryItem?
    var plan: PlanItem?
    var reminder: ReminderItem?

    init(anniversary: AnniversaryItem? = nil, plan: PlanItem? = nil, reminder: ReminderItem? = nil) {
        self.anniversary = anniversary
        self.plan = plan
        self.reminder = reminder
    }

    var isEmpty: Bool { anniversary == nil && plan == nil && reminder == nil }
}
