//
//  IhomyWidgets.swift
//  IhomyWidgets
//
//  四张桌面卡片:今日概览 / 今日提醒 / 纪念日倒计时 / 本月记账。
//  与 Android 的 WidgetProvider 一一对应:数据只读 App Group 缓存,
//  令牌、缓存键、更新时刻全部沿用 `IhomyPrefs`(同名同键)。
//  卡片自己不拉网络,刷新由主 App 的后台任务 + `WidgetCenter.reloadAllTimelines()` 驱动。
//

import SwiftUI
import WidgetKit
import ActivityKit
import AppIntents

// MARK: - 数据整理

private func ihomySorted(_ items: [IhomyOccurrence]) -> [IhomyOccurrence] {
    items.sorted { lhs, rhs in
        if lhs.date != rhs.date { return lhs.date < rhs.date }
        let lt = lhs.time ?? "99:99"
        let rt = rhs.time ?? "99:99"
        if lt != rt { return lt < rt }
        return lhs.key < rhs.key
    }
}

private func ihomyOnDate(_ items: [IhomyOccurrence], _ date: Date) -> [IhomyOccurrence] {
    let text = IhomyDate.string(date)
    return ihomySorted(items.filter { $0.date == text && !$0.done })
}

private func ihomyDaysLeft(_ item: IhomyOccurrence) -> Int {
    if let days = item.days { return max(days, 0) }
    guard let date = IhomyDate.date(item.date) else { return 0 }
    return max(IhomyDate.daysBetween(from: Date(), to: date), 0)
}

// MARK: - 今日概览

struct IhomyTodayEntry: TimelineEntry {
    let date: Date
    let scope: String? // 只有系统示例卡片使用 nil。
    var loggedIn: Bool { scope.map(IhomyPrefs.matchesSnapshot) ?? true }
    let items: [IhomyOccurrence]
    let info: IhomyTodayInfo
    let updatedAt: Double
}

struct IhomyTodayProvider: TimelineProvider {
    func placeholder(in context: Context) -> IhomyTodayEntry {
        sample()
    }

    func getSnapshot(in context: Context, completion: @escaping (IhomyTodayEntry) -> Void) {
        completion(load())
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<IhomyTodayEntry>) -> Void) {
        // 缓存由 App 侧刷新;这里每 30 分钟只要一次新时间线,顺便让「今天」跨天重绘。
        let entry = load()
        let next = Date().addingTimeInterval(30 * 60)
        completion(Timeline(entries: [entry], policy: .after(next)))
    }

    private func load() -> IhomyTodayEntry {
        IhomyTodayEntry(
            date: Date(),
            scope: IhomyPrefs.snapshotScope,
            items: IhomyWidgetStore.readCache("today"),
            info: IhomyWidgetStore.readTodayInfo(),
            updatedAt: IhomyPrefs.updatedAt("today")
        )
    }

    private func sample() -> IhomyTodayEntry {
        var first = IhomyOccurrence()
        first.key = "REMINDER:1:2026-01-01"
        first.kind = "REMINDER"
        first.title = IhomyL10n.t("接孩子放学", "Pick up the kids")
        first.date = IhomyDate.string(Date())
        first.time = "16:30"
        var second = IhomyOccurrence()
        second.key = "PLAN:2:2026-01-01"
        second.kind = "PLAN"
        second.title = IhomyL10n.t("周末一起做饭", "Cook together this weekend")
        second.date = IhomyDate.string(Date())
        second.time = "18:00"
        var info = IhomyTodayInfo()
        info.date = IhomyDate.string(Date())
        info.lunar = IhomyL10n.t("十月廿二", "10-22")
        info.weather = "12° 晴"
        return IhomyTodayEntry(date: Date(), scope: nil, items: [first, second], info: info,
                               updatedAt: Date().timeIntervalSince1970 * 1000)
    }
}

struct IhomyTodayView: View {
    @Environment(\.colorScheme) private var scheme
    @Environment(\.widgetFamily) private var family
    let entry: IhomyTodayEntry

    private var maxRows: Int { family == .systemLarge ? 6 : 3 }

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(IhomyL10n.todayTitle(entry.date))
                .font(.system(size: 15, weight: .semibold, design: .rounded))
                .foregroundStyle(IhomyWidgetStyle.primary(scheme))
                .lineLimit(1)

            let subtitle = entry.loggedIn ? ihomyTodaySubtitle(entry.info) : ""
            if !subtitle.isEmpty {
                Text(subtitle)
                    .font(.system(size: 10.5, weight: .medium, design: .rounded))
                    .foregroundStyle(IhomyWidgetStyle.secondary(scheme))
                    .lineLimit(1)
            }

            Spacer(minLength: 4)

            if !entry.loggedIn {
                IhomyWidgetEmpty(text: ihomySignInText())
            } else if entry.items.isEmpty {
                IhomyWidgetEmpty(text: ihomyLoadingText())
            } else {
                let today = ihomyOnDate(entry.items, entry.date)
                let rows = today.isEmpty ? Array(ihomySorted(entry.items).prefix(maxRows))
                                         : Array(today.prefix(maxRows))
                VStack(alignment: .leading, spacing: 2) {
                    ForEach(Array(rows.enumerated()), id: \.offset) { _, item in
                        IhomyOccurrenceRow(item: item)
                    }
                }
            }

            Spacer(minLength: 0)
            if family == .systemLarge && entry.loggedIn {
                HStack(spacing: 16) {
                    if let url = URL(string: "ihomy://book?new=1") {
                        Link(destination: url) {
                            Label(IhomyL10n.t("记一笔", "Record"), systemImage: "plus.circle")
                        }
                    }
                    if let url = URL(string: "ihomy://wish?shopping=1") {
                        Link(destination: url) {
                            Label(IhomyL10n.t("购物清单", "Shopping"), systemImage: "cart")
                        }
                    }
                }
                .font(.subheadline.weight(.medium))
                .foregroundStyle(IhomyWidgetStyle.primary(scheme))
                .lineLimit(1)
            }
            if entry.loggedIn { IhomyWidgetFooter(text: ihomyUpdatedText(entry.updatedAt)) }
        }
        .padding(14)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .ihomyWidgetBackground(scheme)
        .widgetURL(URL(string: "ihomy://plan"))
    }
}

struct IhomyTodayWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "IhomyToday", provider: IhomyTodayProvider()) { entry in
            IhomyTodayView(entry: entry).privacySensitive()
        }
        .configurationDisplayName(IhomyL10n.t("今日概览", "Today"))
        .description(IhomyL10n.t("农历、天气与最近的日程。", "Lunar date, weather and upcoming plans."))
        .supportedFamilies([.systemMedium, .systemLarge])
    }
}

// MARK: - 今日提醒(桌面勾选)

@available(iOS 17.0, *)
struct IhomyToggleReminderIntent: AppIntent {
    static var authenticationPolicy: IntentAuthenticationPolicy { .requiresAuthentication }
    static var title: LocalizedStringResource = "完成提醒"
    static var description = IntentDescription("在家今天的提醒")

    @Parameter(title: "Key")
    var key: String
    @Parameter(title: "Household")
    var scope: String

    init() {}

    init(key: String, scope: String) {
        self.key = key
        self.scope = scope
    }

    func perform() async throws -> some IntentResult {
        // key 形如 REMINDER:123:2026-11-11,与 Android WidgetActionReceiver 同一口径。
        let parts = key.split(separator: ":")
        let token = IhomyPrefs.token
        if !scope.isEmpty, scope == IhomyPrefs.snapshotScope, !token.isEmpty,
           parts.count == 3, ["REMINDER", "TASK"].contains(String(parts[0])),
           String(parts[2]) == IhomyDate.string(Date()), let id = Int(parts[1]),
           IhomyWidgetStore.readCache("reminder").contains(where: { $0.key == key && !$0.done }) {
            try? await IhomyWidgetStore.toggleReminderDone(
                id: id,
                date: String(parts[2]),
                token: token
            )
            guard scope == IhomyPrefs.snapshotScope else { return .result() }
            await IhomyWidgetStore.syncAll()
        }
        return .result()
    }
}


struct IhomyReminderEntry: TimelineEntry {
    let scope: String
    let date: Date
    let loggedIn: Bool
    let items: [IhomyOccurrence]
    let updatedAt: Double
}

struct IhomyReminderProvider: TimelineProvider {
    func placeholder(in context: Context) -> IhomyReminderEntry {
        IhomyReminderEntry(scope: "", date: Date(), loggedIn: true,
                            items: IhomyTodayProvider().placeholder(in: context).items,
                            updatedAt: Date().timeIntervalSince1970 * 1000)
    }

    func getSnapshot(in context: Context, completion: @escaping (IhomyReminderEntry) -> Void) {
        completion(load())
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<IhomyReminderEntry>) -> Void) {
        completion(Timeline(entries: [load()], policy: .after(Date().addingTimeInterval(30 * 60))))
    }

    private func load() -> IhomyReminderEntry {
        let scope = IhomyPrefs.snapshotScope
        let rows = IhomyWidgetStore.readCache("reminder")
        let visible = !scope.isEmpty && scope == IhomyPrefs.snapshotScope && IhomyWidgetStore.storeSnapshotVisible
        return IhomyReminderEntry(
            scope: scope,
            date: Date(),
            loggedIn: visible,
            items: visible ? rows : [],
            updatedAt: IhomyPrefs.updatedAt("reminder")
        )
    }
}

struct IhomyReminderView: View {
    @Environment(\.colorScheme) private var scheme
    @Environment(\.widgetFamily) private var family
    let entry: IhomyReminderEntry

    private var maxRows: Int { family == .systemLarge ? 6 : 4 }

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(IhomyL10n.t("今日提醒 · \(IhomyL10n.monthDay(entry.date))",
                             "Reminders · \(IhomyL10n.monthDay(entry.date))"))
                .font(.system(size: 15, weight: .semibold, design: .rounded))
                .foregroundStyle(IhomyWidgetStyle.primary(scheme))
                .lineLimit(1)

            Spacer(minLength: 4)

            if !entry.loggedIn || (!entry.scope.isEmpty && entry.scope != IhomyPrefs.snapshotScope) {
                IhomyWidgetEmpty(text: ihomySignInText())
            } else if entry.items.isEmpty {
                IhomyWidgetEmpty(text: ihomyLoadingText())
            } else {
                let today = ihomyOnDate(entry.items, entry.date)
                    .filter { $0.kind == "REMINDER" || $0.kind == "TASK" }
                if today.isEmpty {
                    IhomyWidgetEmpty(text: IhomyL10n.t("今天没有提醒", "No reminders today"))
                } else {
                    VStack(alignment: .leading, spacing: 2) {
                        ForEach(Array(today.prefix(maxRows).enumerated()), id: \.offset) { _, item in
                            HStack(spacing: 6) {
                                IhomyOccurrenceRow(item: item)
                                if #available(iOSApplicationExtension 17.0, *) {
                                    Button(intent: IhomyToggleReminderIntent(key: item.key, scope: entry.scope)) {
                                        Image(systemName: "circle")
                                            .font(.system(size: 12, weight: .regular))
                                            .foregroundStyle(IhomyWidgetStyle.secondary(scheme).opacity(0.7))
                                    }
                                    .buttonStyle(.plain)
                                    .accessibilityLabel(Text(IhomyL10n.t("完成提醒", "Complete reminder") + " " + item.title))
                                }
                            }
                        }
                    }
                }
            }

            Spacer(minLength: 0)

            if entry.loggedIn && (entry.scope.isEmpty || entry.scope == IhomyPrefs.snapshotScope) {
                IhomyWidgetFooter(text: ihomyUpdatedText(entry.updatedAt))
            }
        }
        .padding(14)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .ihomyWidgetBackground(scheme)
        .widgetURL(URL(string: "ihomy://plan?date=\(IhomyDate.string(entry.date))"))
    }
}

struct IhomyReminderWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "IhomyReminder", provider: IhomyReminderProvider()) { entry in
            IhomyReminderView(entry: entry).privacySensitive()
        }
        .configurationDisplayName(IhomyL10n.t("今日提醒", "Reminders"))
        .description(IhomyL10n.t("今天的提醒与待办,可直接勾选。", "Today's reminders and tasks, checkable from the home screen."))
        .supportedFamilies([.systemMedium, .systemLarge])
    }
}

// MARK: - 纪念日倒计时

struct IhomyCountdownEntry: TimelineEntry {
    let date: Date
    let scope: String? // 只有系统示例卡片使用 nil。
    var loggedIn: Bool { scope.map(IhomyPrefs.matchesSnapshot) ?? true }
    let next: IhomyOccurrence?
    let days: Int
    let updatedAt: Double
}

struct IhomyCountdownProvider: TimelineProvider {
    func placeholder(in context: Context) -> IhomyCountdownEntry {
        var item = IhomyOccurrence()
        item.key = "ANNIVERSARY:1:2026-12-24"
        item.kind = "ANNIVERSARY"
        item.title = IhomyL10n.t("结婚纪念日", "Anniversary")
        item.date = IhomyDate.string(Calendar.current.date(byAdding: .day, value: 43, to: Date()) ?? Date())
        item.days = 43
        return IhomyCountdownEntry(date: Date(), scope: nil, next: item, days: 43, updatedAt: 0)
    }

    func getSnapshot(in context: Context, completion: @escaping (IhomyCountdownEntry) -> Void) {
        completion(load())
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<IhomyCountdownEntry>) -> Void) {
        completion(Timeline(entries: [load()], policy: .after(Date().addingTimeInterval(30 * 60))))
    }

    private func load() -> IhomyCountdownEntry {
        let scope = IhomyPrefs.snapshotScope
        let items = IhomyWidgetStore.readCache("countdown").filter { $0.kind == "ANNIVERSARY" }
        let next = items.min { lhs, rhs in
            if lhs.date != rhs.date { return lhs.date < rhs.date }
            return lhs.key < rhs.key
        }
        return IhomyCountdownEntry(
            date: Date(),
            scope: scope,
            next: next,
            days: next.map { ihomyDaysLeft($0) } ?? 0,
            updatedAt: IhomyPrefs.updatedAt("countdown")
        )
    }
}

struct IhomyCountdownView: View {
    @Environment(\.colorScheme) private var scheme
    let entry: IhomyCountdownEntry

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            if !entry.loggedIn {
                IhomyWidgetEmpty(text: ihomySignInText())
            } else if entry.next == nil {
                IhomyWidgetEmpty(text: ihomyLoadingText())
            } else {
                HStack(alignment: .firstTextBaseline, spacing: 4) {
                    Text("\(entry.days)")
                        .font(.system(size: 40, weight: .bold, design: .rounded))
                        .foregroundStyle(IhomyWidgetStyle.accentColor(scheme))
                        .minimumScaleFactor(0.6)
                        .lineLimit(1)
                    Text(IhomyL10n.t("天", "d"))
                        .font(.system(size: 13, weight: .semibold, design: .rounded))
                        .foregroundStyle(IhomyWidgetStyle.secondary(scheme))
                    Spacer(minLength: 0)
                }
                Text(entry.next?.title ?? "")
                    .font(.system(size: 13, weight: .semibold, design: .rounded))
                    .foregroundStyle(IhomyWidgetStyle.primary(scheme))
                    .lineLimit(1)
            }
            Spacer(minLength: 0)
            if entry.loggedIn, let next = entry.next {
                IhomyWidgetFooter(text: "\(IhomyL10n.monthDay(IhomyDate.date(next.date) ?? entry.date)) · \(ihomyUpdatedText(entry.updatedAt))")
            } else if entry.loggedIn {
                IhomyWidgetFooter(text: ihomyUpdatedText(entry.updatedAt))
            }
        }
        .padding(14)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .ihomyWidgetBackground(scheme)
        .widgetURL(URL(string: "ihomy://anniversary"))
    }
}

struct IhomyCountdownWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "IhomyCountdown", provider: IhomyCountdownProvider()) { entry in
            IhomyCountdownView(entry: entry).privacySensitive()
        }
        .configurationDisplayName(IhomyL10n.t("纪念日倒计时", "Countdown"))
        .description(IhomyL10n.t("离下一个纪念日还有几天。", "Days until the next anniversary."))
        .supportedFamilies([.systemSmall, .systemMedium])
    }
}

// MARK: - 记账本月

struct IhomyBookEntry: TimelineEntry {
    let date: Date
    let scope: String? // 只有系统示例卡片使用 nil。
    var loggedIn: Bool { scope.map(IhomyPrefs.matchesSnapshot) ?? true }
    let hasCache: Bool
    let summary: IhomyBookSummary
    let updatedAt: Double
}

struct IhomyBookProvider: TimelineProvider {
    func placeholder(in context: Context) -> IhomyBookEntry {
        var summary = IhomyBookSummary()
        summary.month = IhomyDate.monthFormatter.string(from: Date())
        summary.expense = 3280
        summary.income = 12000
        summary.balance = 8720
        summary.count = 24
        return IhomyBookEntry(date: Date(), scope: nil, hasCache: true, summary: summary,
                              updatedAt: Date().timeIntervalSince1970 * 1000)
    }

    func getSnapshot(in context: Context, completion: @escaping (IhomyBookEntry) -> Void) {
        completion(load())
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<IhomyBookEntry>) -> Void) {
        completion(Timeline(entries: [load()], policy: .after(Date().addingTimeInterval(30 * 60))))
    }

    private func load() -> IhomyBookEntry {
        IhomyBookEntry(
            date: Date(),
            scope: IhomyPrefs.snapshotScope,
            hasCache: !IhomyPrefs.cache("book").isEmpty,
            summary: IhomyWidgetStore.readBook(),
            updatedAt: IhomyPrefs.updatedAt("book")
        )
    }
}

struct IhomyBookView: View {
    @Environment(\.colorScheme) private var scheme
    let entry: IhomyBookEntry

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack(alignment: .firstTextBaseline) {
                Text(IhomyL10n.t("本月收支", "This month"))
                    .font(.system(size: 15, weight: .semibold, design: .rounded))
                    .foregroundStyle(IhomyWidgetStyle.primary(scheme))
                Spacer(minLength: 0)
                Image(systemName: "yensign.circle")
                    .font(.system(size: 13, weight: .medium))
                    .foregroundStyle(IhomyWidgetStyle.accentColor(scheme))
            }

            if !entry.loggedIn {
                IhomyWidgetEmpty(text: ihomySignInText())
            } else if !entry.hasCache {
                IhomyWidgetEmpty(text: ihomyLoadingText())
            } else {
                Text(entry.summary.count == 0
                     ? IhomyL10n.t("本月还没有记录", "Nothing recorded yet")
                     : IhomyL10n.t("共 \(entry.summary.count) 笔", "\(entry.summary.count) entries"))
                    .font(.system(size: 10.5, weight: .medium, design: .rounded))
                    .foregroundStyle(IhomyWidgetStyle.secondary(scheme))
                    .lineLimit(1)

                Spacer(minLength: 2)

                let money = entry.summary.money
                HStack(spacing: 0) {
                    amount(IhomyL10n.t("支出", "Spent"), money.0, IhomyWidgetStyle.expense)
                    amount(IhomyL10n.t("收入", "Income"), money.1, IhomyWidgetStyle.income)
                    amount(IhomyL10n.t("结余", "Balance"), money.2, IhomyWidgetStyle.primary(scheme))
                }
            }

            Spacer(minLength: 0)

            if entry.loggedIn { IhomyWidgetFooter(text: footer) }
        }
        .padding(14)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .ihomyWidgetBackground(scheme)
        .widgetURL(URL(string: "ihomy://book"))
    }

    private func amount(_ label: String, _ value: String, _ color: Color) -> some View {
        VStack(alignment: .leading, spacing: 1) {
            Text(label)
                .font(.system(size: 10, weight: .medium, design: .rounded))
                .foregroundStyle(IhomyWidgetStyle.secondary(scheme))
            Text(value)
                .font(.system(size: 14, weight: .semibold, design: .rounded))
                .foregroundStyle(color)
                .lineLimit(1)
                .minimumScaleFactor(0.7)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private var footer: String {
        let updated = ihomyUpdatedText(entry.updatedAt)
        let month = entry.summary.month
        guard month.count >= 7, let value = Int(month.suffix(2)), value > 0 else { return updated }
        let head = IhomyL10n.t("\(value)月", "\(IhomyL10n.monthDay(entry.date))")
        return updated.isEmpty ? head : "\(head) · \(updated)"
    }
}

struct IhomyBookWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "IhomyBook", provider: IhomyBookProvider()) { entry in
            IhomyBookView(entry: entry).privacySensitive()
        }
        .configurationDisplayName(IhomyL10n.t("记账本月", "Monthly budget"))
        .description(IhomyL10n.t("本月支出、收入与结余。", "This month's spending, income and balance."))
        .supportedFamilies([.systemMedium, .systemLarge])
    }
}

// MARK: - 通话实时活动

@available(iOSApplicationExtension 16.2, *)
struct IhomyCallWidget: Widget {
    private var logo: some View {
        Image("icon-96").resizable().frame(width: 20, height: 20)
            .clipShape(RoundedRectangle(cornerRadius: 5)).accessibilityHidden(true)
    }

    private var brand: some View {
        HStack(spacing: 4) {
            logo
            Text("ihomy").font(.system(size: 12, weight: .semibold, design: .rounded))
                .lineLimit(1).minimumScaleFactor(0.75)
        }
    }

    private func status(_ context: ActivityViewContext<IhomyCallAttributes>) -> some View {
        let video = context.attributes.video
        let title = video ? IhomyL10n.t("视频通话", "Video call") : IhomyL10n.t("语音通话", "Voice call")
        return HStack {
            Label(title, systemImage: video ? "video.fill" : "phone.fill")
            if context.state.muted {
                Image(systemName: "mic.slash.fill").foregroundStyle(.orange)
                    .accessibilityLabel(Text(IhomyL10n.t("已静音", "Muted")))
            }
            Spacer()
            Text(context.attributes.startedAt, style: .timer).monospacedDigit().multilineTextAlignment(.trailing)
        }
        .font(.subheadline)
    }

    var body: some WidgetConfiguration {
        ActivityConfiguration(for: IhomyCallAttributes.self) { context in
            VStack(alignment: .leading, spacing: 10) {
                brand
                status(context)
            }
            .padding()
        } dynamicIsland: { context in
            DynamicIsland {
                DynamicIslandExpandedRegion(.leading) { brand }
                DynamicIslandExpandedRegion(.bottom) { status(context) }
            } compactLeading: {
                Image(systemName: context.state.muted ? "mic.slash.fill" : (context.attributes.video ? "video.fill" : "phone.fill"))
                    .foregroundStyle(context.state.muted ? Color.orange : Color.green)
            } compactTrailing: {
                brand
            } minimal: {
                logo.accessibilityHidden(false).accessibilityLabel(Text("ihomy"))
            }
        }
    }
}

@available(iOSApplicationExtension 16.2, *)
struct IhomyTimerWidget: Widget {
    private let destination = URL(string: "ihomy://kitchen")
    private func badge(_ ctx: ActivityViewContext<IhomyTimerAttributes>) -> some View {
        Image(systemName: ctx.isStale ? "checkmark.circle.fill" : "timer")
            .foregroundStyle(ctx.isStale ? Color.green : Color.orange)
    }

    private func remaining(_ ctx: ActivityViewContext<IhomyTimerAttributes>) -> some View {
        Group {
            if ctx.isStale { Text("00:00") }
            else { Text(timerInterval: ctx.attributes.start...ctx.attributes.end, countsDown: true) }
        }.monospacedDigit().multilineTextAlignment(.trailing)
    }

    private var brand: some View {
        HStack(spacing: 4) {
            Image("icon-96").resizable().frame(width: 16, height: 16).clipShape(RoundedRectangle(cornerRadius: 4))
            Text("ihomy").font(.system(size: 12, weight: .semibold, design: .rounded)).lineLimit(1).minimumScaleFactor(0.75)
        }
    }

    var body: some WidgetConfiguration {
        if #available(iOSApplicationExtension 18.0, *) {
            return timerConfiguration.supplementalActivityFamilies([.small, .medium])
        }
        return timerConfiguration
    }

    private var timerConfiguration: some WidgetConfiguration {
        ActivityConfiguration(for: IhomyTimerAttributes.self) { ctx in
            if #available(iOSApplicationExtension 18.0, *) {
                AdaptiveTimerFace(context: ctx, standard: standard(ctx))
            } else {
                standard(ctx)
            }
        } dynamicIsland: { ctx in
            DynamicIsland {
                DynamicIslandExpandedRegion(.leading) { badge(ctx) }
                DynamicIslandExpandedRegion(.trailing) { brand }
                DynamicIslandExpandedRegion(.bottom) {
                    HStack {
                        Text(ctx.attributes.mealTitle ?? (ctx.isStale ? IhomyL10n.t("已到时", "Time’s up") : IhomyL10n.t("厨房计时", "Kitchen timer"))).lineLimit(2)
                        Spacer()
                        remaining(ctx).font(.title2)
                    }
                }
            } compactLeading: {
                remaining(ctx).font(.caption).frame(width: 55)
            } compactTrailing: {
                brand
            } minimal: {
                badge(ctx)
            }
            .widgetURL(destination)
        }
    }

    private func standard(_ ctx: ActivityViewContext<IhomyTimerAttributes>) -> some View {
        HStack {
            brand
            badge(ctx)
            Text(ctx.attributes.mealTitle ?? (ctx.isStale ? IhomyL10n.t("已到时", "Time’s up") : IhomyL10n.t("厨房计时", "Kitchen timer"))).lineLimit(2)
            Spacer()
            remaining(ctx)
        }.padding().widgetURL(destination)
    }
}

// 锁屏只提供时间和计数；家庭内容需进入应用查看。
@available(iOSApplicationExtension 16.0, *)
struct IhomyLockSummary: View {
    @Environment(\.widgetFamily) private var family
    let entry: IhomyTodayEntry

    var body: some View {
        let today = ihomyOnDate(entry.items, entry.date)
        let now = Calendar.current.component(.hour, from: entry.date) * 60 + Calendar.current.component(.minute, from: entry.date)
        let next = today.first { $0.time != nil && IhomyDate.minutes($0.time) >= now }
        let count = today.filter { $0.kind == "TASK" || $0.kind == "REMINDER" }.count
        let date = IhomyDate.string(entry.date)
        let anniversary = ihomySorted(entry.items.filter { $0.kind == "ANNIVERSARY" && $0.date >= date }).first
        let days = anniversary.flatMap { IhomyDate.date($0.date) }.map { IhomyDate.daysBetween(from: entry.date, to: $0) }
        let pending = IhomyL10n.t("待办 ", "To do ") + String(count)
        let upcoming = IhomyL10n.t("下一项 ", "Next ") + (next?.time ?? "—")
        let countdown = IhomyL10n.t("纪念日 ", "Anniv. ") + (days.map { String($0) + IhomyL10n.t(" 天", "d") } ?? "—")
        Group {
            if !entry.loggedIn || entry.updatedAt <= 0 || entry.date.timeIntervalSince1970 * 1000 - entry.updatedAt >= 86400000 {
                Text("ihomy")
            } else if family == .accessoryCircular {
                VStack { Image(systemName: "checklist"); Text(String(count)).monospacedDigit() }
                    .accessibilityElement(children: .ignore).accessibilityLabel(Text(pending))
            } else if family == .accessoryInline {
                Text(upcoming + " · " + pending)
            } else {
                VStack(alignment: .leading) { Text(upcoming); Text(pending); Text(countdown) }
                    .font(.caption).lineLimit(1).minimumScaleFactor(0.75)
            }
        }.privacySensitive().widgetURL(URL(string: "ihomy://plan?tab=today"))
    }
}

@available(iOSApplicationExtension 16.0, *)
struct IhomyLockWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "ihomy.lock.summary", provider: IhomyTodayProvider()) { entry in
            if #available(iOSApplicationExtension 17.0, *) {
                IhomyLockSummary(entry: entry).containerBackground(.clear, for: .widget)
            } else { IhomyLockSummary(entry: entry) }
        }
        .configurationDisplayName(IhomyL10n.t("今日速览", "Today at a glance"))
        .description(IhomyL10n.t("下一项时间、待办数量与纪念日倒数", "Next time, to-dos and anniversary countdown"))
        .supportedFamilies([.accessoryCircular, .accessoryInline, .accessoryRectangular])
    }
}

// MARK: - 卡片包

@main
struct IhomyWidgetsBundle: WidgetBundle {
    @WidgetBundleBuilder
    var body: some Widget {
        IhomyTodayWidget()
        IhomyReminderWidget()
        IhomyCountdownWidget()
        if #available(iOSApplicationExtension 16.0, *) { IhomyLockWidget() }
        IhomyBookWidget()
        if #available(iOSApplicationExtension 16.2, *) {
            IhomyCallWidget()
        }
        if #available(iOSApplicationExtension 16.2, *) { IhomyTimerWidget() }
        if #available(iOSApplicationExtension 18.0, *) {
            FamilyBookControl()
            FamilyScanControl()
            FamilyTimerControl()
        }
    }
}
