import SwiftUI
import UIKit

// MARK: - 页面辅助模型(均带 Health 前缀)

struct HealthMetricRange {
    var key: String
    var from: String
    var to: String
}

struct HealthSeriesData {
    let labels: [String]
    let values: [Double?]
    let points: [HealthChartBandPoint]

    static let empty = HealthSeriesData(labels: [], values: [], points: [])
}

enum HealthTab: String, CaseIterable, Identifiable {
    case report, sleep, vitals, activity, body

    var id: String { rawValue }

    var title: String {
        switch self {
        case .report: return "报表"
        case .sleep: return "睡眠"
        case .vitals: return "体征"
        case .activity: return "活动"
        case .body: return "身体"
        }
    }
}

// MARK: - 健康页(对应 Web views/health/Health.vue)

struct HealthView: View {
    @Environment(AppEnvironment.self) private var env

    var body: some View {
        HealthContentView().id(env.session.familyScopeKey)
    }
}

private struct HealthContentView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var tab: HealthTab = .report
    @State private var loading = false
    @State private var errorText: String?
    @State private var didLoad = false

    // 报表
    @State private var report: HealthReport?
    @State private var reportLoading = true
    @State private var reportRequest = UUID()
    @State private var reportFailed = false
    @State private var reportPick = HealthRangeUtil.today
    @State private var reportCards: [String] = HealthReportCatalog.defaultCards
    @State private var cardDialog = false
    @State private var cardDraft: [String] = []
    @State private var shareVisible = false
    @State private var consentOn = false

    // 睡眠
    @State private var sleepRange = HealthMetricRange(key: "d30", from: "", to: "")
    @State private var nights: [HealthSleepItem] = []
    @State private var nightsKey = ""
    @State private var statsRows: [HealthSleepStatBucket] = []
    @State private var statsKey = ""
    @State private var sleepStatsLoading = false
    @State private var pickedNightId: Int64?
    @State private var sleepStages: [HealthSleepStage] = []
    @State private var sleepDetailLoading = false

    // 体征 / 活动 / 身体
    @State private var selectedMetric: [HealthTab: String] = [
        .vitals: "HEART_RATE", .activity: "STEPS", .body: "WEIGHT"
    ]
    @State private var metricRanges: [HealthTab: HealthMetricRange] = [:]
    @State private var seriesCache: [String: HealthSeriesData] = [:]
    @State private var metricLoading = false
    @State private var workouts: [HealthWorkout] = []
    @State private var workoutKey = ""
    @State private var workoutLoading = false

    @State private var settingsVisible = false

    private let cardPrefServer = "health.report.v1"
    private var cardPrefLocal: String { "ihomy:health:report:v1:\(env.session.familyScopeKey)" }

    private var today: String { HealthRangeUtil.today }

    private var sleepSpan: Int {
        HealthRangeUtil.spanDays(sleepRange.from, sleepRange.to)
    }

    private var sleepDayMode: Bool {
        sleepRange.key == "night" || sleepSpan == 1
    }

    private var sleepHasSessions: Bool {
        sleepSpan <= HealthRangeUtil.sessionMaxDays
    }

    private var sleepBucket: String {
        sleepSpan > HealthRangeUtil.sessionMaxDays ? "MONTH" : "DAY"
    }

    private var sleepDayNight: HealthSleepItem? {
        pickedNight
    }

    private var pickedNight: HealthSleepItem? {
        nights.first(where: { $0.id == pickedNightId })
    }

    private var reportAnchor: String {
        HealthCatalog.isoText(report?.anchorDate) == "—" ? "" : HealthCatalog.isoText(report?.anchorDate)
    }

    private var canNextDay: Bool {
        !reportAnchor.isEmpty && reportAnchor < today
    }

    // MARK: Body

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 12) {
                if let errorText {
                    ErrorBanner(message: errorText) { Task { await reloadAll() } }
                }
                tabBar(palette: palette)
                switch tab {
                case .report:
                    reportTab(palette: palette)
                case .sleep:
                    sleepTab(palette: palette)
                case .vitals, .activity, .body:
                    metricTab(tab, palette: palette)
                }
            }
            .ihomyCardList()
        }
        .ihomyPageBackground(palette)
        .navigationTitle("健康")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItemGroup(placement: .topBarTrailing) {
                Button {
                    shareVisible = true
                } label: {
                    Image(systemName: "square.and.arrow.up")
                }
                .disabled(reportLoading || reportFailed || report?.hasSyncedData != true)
                .accessibilityLabel("分享")
                Button {
                    Task { await reloadAll() }
                } label: {
                    if loading {
                        ProgressView()
                    } else {
                        Image(systemName: "arrow.clockwise")
                    }
                }
                .disabled(loading)
                .accessibilityLabel("刷新")
                Button {
                    settingsVisible = true
                } label: {
                    Image(systemName: "gearshape")
                }
                .accessibilityLabel("同步设置")
            }
        }
        .task {
            guard !didLoad else { return }
            await initialLoad()
            if !Task.isCancelled { didLoad = true }
        }
        .refreshable { await reloadAll() }
        .sheet(isPresented: $cardDialog) {
            cardDialogSheet(palette: palette)
        }
        .sheet(isPresented: $shareVisible) {
            HealthShareSheet(report: report)
        }
        .sheet(isPresented: $settingsVisible) {
            HealthSettingsSheet(onChanged: {
                Task {
                    await reloadAll()
                }
            })
        }
    }

    // MARK: 顶部标签

    private func tabBar(palette: ThemePalette) -> some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 6) {
                ForEach(HealthTab.allCases) { item in
                    let active = tab == item
                    Button {
                        guard tab != item else { return }
                        tab = item
                        Task { await onTabChange(item) }
                    } label: {
                        Text(item.title)
                            .font(.system(size: 13, weight: active ? .semibold : .regular))
                            .foregroundStyle(active ? palette.text : palette.textSecondary)
                            .padding(.horizontal, 14)
                            .padding(.vertical, 7)
                            .background(
                                (active ? palette.card : Color.clear),
                                in: RoundedRectangle(cornerRadius: 10, style: .continuous)
                            )
                            .overlay(
                                RoundedRectangle(cornerRadius: 10, style: .continuous)
                                    .strokeBorder(active ? palette.border : Color.clear, lineWidth: 1)
                            )
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(4)
            .background(palette.backgroundSecondary.opacity(0.45), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        }
    }

    // MARK: 报表

    @ViewBuilder
    private func reportTab(palette: ThemePalette) -> some View {
        if reportLoading && report == nil {
            LoadingBlock()
        } else if reportFailed {
            if errorText == nil {
                ErrorBanner(message: "健康报表加载失败") { Task { await reloadAll() } }
            }
        } else if let report, report.hasSyncedData {
            reportBar(palette: palette)
            if reportLoading {
                ProgressView().tint(palette.brand).frame(maxWidth: .infinity)
            }
            HealthReportView(report: report, onDetail: { targetTab, metric in
                goDetail(targetTab: targetTab, metric: metric)
            })
        } else {
            CardBox(padding: 20) {
                EmptyStateView(icon: "heart.text.square", title: "还没有同步过健康数据")
                Button("去配置手机同步") {
                    settingsVisible = true
                }
                .buttonStyle(WarmPrimaryButtonStyle(palette: palette))
            }
        }
    }

    private func reportBar(palette: ThemePalette) -> some View {
        HStack(spacing: 6) {
            Button {
                reportStep(-1)
            } label: {
                Image(systemName: "chevron.left")
                    .font(.system(size: 13, weight: .semibold))
                    .frame(width: 30, height: 30)
            }
            .buttonStyle(.plain)
            .foregroundStyle(palette.textSecondary)
            .disabled(reportAnchor.isEmpty)

            DatePicker(
                "",
                selection: Binding(
                    get: { HealthCatalog.parseDay(reportPick.isEmpty ? reportAnchor : reportPick) ?? Date() },
                    set: { newDate in
                        let day = newDate.isoDay
                        reportPick = day
                        Task { await loadReport(date: day) }
                    }
                ),
                displayedComponents: .date
            )
            .labelsHidden()
            .datePickerStyle(.compact)
            .disabled(reportAnchor.isEmpty)

            Button {
                reportStep(1)
            } label: {
                Image(systemName: "chevron.right")
                    .font(.system(size: 13, weight: .semibold))
                    .frame(width: 30, height: 30)
            }
            .buttonStyle(.plain)
            .foregroundStyle(palette.textSecondary)
            .disabled(!canNextDay)

            Button("最新") {
                Task { await loadReport(date: nil) }
            }
            .font(.system(size: 12))
            .foregroundStyle(palette.brand)
            .buttonStyle(.plain)
            .disabled(reportAnchor.isEmpty || reportPick == today)

            Spacer(minLength: 4)

            Button {
                cardDraft = reportCards
                cardDialog = true
            } label: {
                HStack(spacing: 4) {
                    Image(systemName: "slider.horizontal.3")
                    Text("自定义卡片")
                }
                .font(.system(size: 12))
                .foregroundStyle(palette.brand)
            }
            .buttonStyle(.plain)
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 8)
        .background(palette.card, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
    }

    private func cardDialogSheet(palette: ThemePalette) -> some View {
        let pickable = HealthReportCatalog.cards.filter { !$0.sensitive || consentOn }
        return NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 10) {
                    ForEach(pickable) { card in
                        let on = cardDraft.contains(card.id)
                        Button {
                            if on {
                                cardDraft.removeAll { $0 == card.id }
                            } else if cardDraft.count < HealthReportCatalog.cards.count {
                                cardDraft.append(card.id)
                            }
                        } label: {
                            HStack(spacing: 8) {
                                Image(systemName: on ? "checkmark.square.fill" : "square")
                                    .foregroundStyle(on ? palette.brand : palette.textSecondary)
                                Text(card.title)
                                    .font(.system(size: 14))
                                    .foregroundStyle(palette.text)
                                Spacer()
                            }
                            .padding(.vertical, 8)
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        Rectangle().fill(palette.line).frame(height: 1)
                    }
                    if !consentOn {
                        Text("要分享敏感指标，先在「同步设置」里开启「采集生殖健康类指标」")
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textSecondary)
                            .padding(.top, 6)
                    }
                }
                .padding(16)
            }
            .background(
                palette.isWarm
                    ? AnyView(WarmStudioPaperBackground(palette: palette).ignoresSafeArea())
                    : AnyView(palette.background.ignoresSafeArea())
            )
            .navigationTitle("报表卡片")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("恢复默认") {
                        cardDraft = HealthReportCatalog.defaultCards
                    }
                    .foregroundStyle(palette.brand)
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("确认") {
                        saveCards()
                    }
                    .disabled(cardDraft.isEmpty)
                    .foregroundStyle(palette.brand)
                }
            }
        }
    }

    // MARK: 睡眠

    @ViewBuilder
    private func sleepTab(palette: ThemePalette) -> some View {
        sleepChips(palette: palette)

        let statsSeries = sleepStatsSeries()
        let summary = sleepStatsSummary
        CardBox(padding: 14) {
            VStack(alignment: .leading, spacing: 8) {
                HStack(alignment: .firstTextBaseline) {
                    Text(sleepDayMode ? "睡眠节奏" : "睡眠时间统计")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(palette.text)
                    Spacer()
                    Text("\(HealthCatalog.dayLabel(sleepRange.from)) – \(HealthCatalog.dayLabel(sleepRange.to))")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                }
                if sleepDayMode {
                    if let night = sleepDayNight {
                        HStack(spacing: 12) {
                            Text("入睡 \(HealthCatalog.clockText(night.startTime))")
                            Text("起床 \(HealthCatalog.clockText(night.endTime))")
                            Text(HealthCatalog.sleepText(night.totalMin))
                        }
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textSecondary)
                        if !sleepStages.isEmpty {
                            HealthSleepNightView(stages: sleepStages, startTime: night.startTime, endTime: night.endTime, label: "睡眠节奏")
                        } else {
                            emptyHint(sleepDetailLoading ? "加载中…" : "这一晚只有总时长，没有分期", palette: palette)
                        }
                        stageLegend(palette: palette)
                    } else {
                        emptyHint("这段时间没有睡眠记录", palette: palette)
                    }
                } else {
                    if let avg = summary.avg {
                        HStack(spacing: 14) {
                            if let total = summary.total {
                                statInline("合计", HealthCatalog.sleepText(total), palette: palette)
                            }
                            statInline("平均每晚", HealthCatalog.sleepText(avg), palette: palette)
                            Text("共 \(summary.nights) 晚")
                                .font(.system(size: 13))
                                .foregroundStyle(palette.textSecondary)
                            if let bed = summary.bed {
                                statInline("平均入睡", bed, palette: palette)
                            }
                            if let wake = summary.wake {
                                statInline("平均起床", wake, palette: palette)
                            }
                        }
                    }
                    if !statsSeries.values.isEmpty {
                        HealthTrendChartView(
                            values: statsSeries.values,
                            labels: statsSeries.labels,
                            mode: "bar",
                            formatValue: { value, _ in value.map { HealthCatalog.sleepText($0) } ?? "" },
                            average: HealthChartGeometry.avgOf(statsSeries.values),
                            label: "睡眠时间统计"
                        )
                    } else {
                        emptyHint(sleepStatsLoading ? "加载中…" : "这段时间没有睡眠记录", palette: palette)
                    }
                    if !sleepHasSessions {
                        Text("明细只到最近 \(HealthRangeUtil.sessionMaxDays) 天，更早的范围只显示统计图")
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textSecondary)
                    }
                }
            }
        }

        if sleepHasSessions && !sleepDayMode {
            // 每晚时长
            CardBox(padding: 14) {
                VStack(alignment: .leading, spacing: 8) {
                    Text("每晚时长")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(palette.text)
                    if !nights.isEmpty {
                        let values = nights.map { $0.totalMin.map(Double.init) }
                        HealthTrendChartView(
                            values: values,
                            labels: nights.map { HealthCatalog.dayLabel($0.sleepDate) },
                            mode: "bar",
                            pickedIndex: nights.firstIndex(where: { $0.id == pickedNightId }) ?? -1,
                            formatValue: { value, _ in value.map { HealthCatalog.sleepText($0) } ?? "" },
                            average: HealthChartGeometry.avgOf(values),
                            label: "每晚时长",
                            onPick: { index in
                                guard index >= 0, index < nights.count else { return }
                                Task { await loadStages(night: nights[index]) }
                            }
                        )
                    } else {
                        emptyHint("这段时间没有睡眠记录", palette: palette)
                    }
                }
            }

            // 睡眠分期
            CardBox(padding: 14) {
                VStack(alignment: .leading, spacing: 8) {
                    Text("睡眠分期")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(palette.text)
                    let stageNights = nights.filter { ($0.deepMin ?? 0) > 0 || ($0.lightMin ?? 0) > 0 || ($0.remMin ?? 0) > 0 }
                    if stageNights.isEmpty {
                        emptyHint("这一晚只有总时长，没有分期", palette: palette)
                    } else {
                        ForEach(stageNights) { night in
                            HStack(spacing: 10) {
                                Text(HealthCatalog.dayLabel(night.sleepDate))
                                    .font(.system(size: 12))
                                    .foregroundStyle(palette.textSecondary)
                                    .frame(width: 44, alignment: .leading)
                                GeometryReader { geo in
                                    let segs = HealthCatalog.stackBar(night)
                                    HStack(spacing: 0) {
                                        ForEach(Array(segs.enumerated()), id: \.offset) { _, seg in
                                            Rectangle()
                                                .fill(HealthCatalog.stageColor(seg.code, palette: palette))
                                                .frame(width: max(0, geo.size.width * seg.pct / 100))
                                        }
                                    }
                                    .frame(height: 14)
                                    .clipShape(RoundedRectangle(cornerRadius: 7, style: .continuous))
                                    .background(palette.line.opacity(0.6), in: RoundedRectangle(cornerRadius: 7, style: .continuous))
                                }
                                .frame(height: 14)
                            }
                        }
                        stageLegend(palette: palette)
                    }
                }
            }

            // 入睡时刻
            CardBox(padding: 14) {
                VStack(alignment: .leading, spacing: 8) {
                    Text("入睡时刻")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(palette.text)
                    if !nights.isEmpty {
                        HealthTrendChartView(
                            values: [],
                            labels: nights.map { HealthCatalog.dayLabel($0.sleepDate) },
                            nights: nights,
                            mode: "scatter",
                            formatNight: { night in
                                "\(HealthCatalog.clockText(night.startTime)) · \(HealthCatalog.sleepText(night.totalMin))"
                            },
                            label: "入睡时刻"
                        )
                    } else {
                        emptyHint("这段时间没有睡眠记录", palette: palette)
                    }
                }
            }

            // 这一晚详情
            CardBox(padding: 14) {
                VStack(alignment: .leading, spacing: 8) {
                    Text("这一晚")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(palette.text)
                    if let night = pickedNight {
                        HStack(spacing: 12) {
                            Text("入睡 \(HealthCatalog.clockText(night.startTime))")
                            Text("起床 \(HealthCatalog.clockText(night.endTime))")
                            Text(HealthCatalog.sleepText(night.totalMin))
                            if let provider = night.provider, !provider.isEmpty {
                                TagChip(text: HealthCatalog.providerLabel(provider), tint: palette.textSecondary)
                            }
                        }
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textSecondary)
                        if !sleepStages.isEmpty {
                            HealthSleepNightView(stages: sleepStages, startTime: night.startTime, endTime: night.endTime, label: "这一晚")
                        } else {
                            emptyHint(sleepDetailLoading ? "加载中…" : "这一晚只有总时长，没有分期", palette: palette)
                        }
                    } else {
                        emptyHint("点上面的柱子，切换这一晚的进度轴", palette: palette)
                    }
                }
            }
        }
    }

    private func sleepChips(palette: ThemePalette) -> some View {
        let presets: [(key: String, title: String)] = [
            ("night", "最近一晚"), ("d7", "近 7 天"), ("d30", "近 30 天"), ("d90", "近 90 天"), ("d365", "近 365 天")
        ]
        return VStack(alignment: .leading, spacing: 8) {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(presets, id: \.key) { preset in
                        chip(preset.title, active: sleepRange.key == preset.key, palette: palette) {
                            selectSleepKey(preset.key)
                        }
                    }
                }
            }
            HStack(spacing: 8) {
                DatePicker(
                    "",
                    selection: Binding(
                        get: { HealthCatalog.parseDay(sleepRange.from) ?? Date() },
                        set: { newDate in
                            applySleepRange(from: newDate.isoDay, to: sleepRange.to)
                        }
                    ),
                    displayedComponents: .date
                )
                .labelsHidden()
                .datePickerStyle(.compact)
                Text("至").font(.system(size: 12)).foregroundStyle(palette.textSecondary)
                DatePicker(
                    "",
                    selection: Binding(
                        get: { HealthCatalog.parseDay(sleepRange.to) ?? Date() },
                        set: { newDate in
                            applySleepRange(from: sleepRange.from, to: newDate.isoDay)
                        }
                    ),
                    displayedComponents: .date
                )
                .labelsHidden()
                .datePickerStyle(.compact)
            }
        }
    }

    private var sleepStatsSummary: (total: Double?, avg: Double?, nights: Int, bed: String?, wake: String?) {
        let rows = statsRows
        let nightsCount = rows.reduce(0) { $0 + ($1.nights ?? 0) }
        let totals = rows.compactMap { $0.totalMin }
        let total: Double? = totals.isEmpty ? nil : totals.reduce(0, +)
        let avgs = rows.compactMap { $0.avgMin }
        let avg: Double? = avgs.isEmpty ? nil : avgs.reduce(0, +) / Double(avgs.count)
        let clock = HealthChartGeometry.avgClock(nights)
        return (total, avg, nightsCount, clock.bed, clock.wake)
    }

    private func sleepStatsSeries() -> HealthSeriesData {
        if sleepSpan > HealthRangeUtil.sessionMaxDays {
            let grid = monthGrid(from: sleepRange.from, to: sleepRange.to)
            var map: [String: Double?] = [:]
            for row in statsRows {
                if let month = row.month { map[String(month.prefix(7))] = row.avgMin }
            }
            return HealthSeriesData(
                labels: grid.map { monthLabel($0) },
                values: grid.map { map[$0] ?? nil },
                points: grid.map { _ in HealthChartBandPoint(min: nil, max: nil) }
            )
        }
        let grid = HealthRangeUtil.dateGrid(from: sleepRange.from, to: sleepRange.to)
        var map: [String: Double] = [:]
        for row in statsRows {
            if let date = row.date, let total = row.totalMin { map[String(date.prefix(10))] = total }
        }
        return HealthSeriesData(
            labels: grid.map { HealthCatalog.dayLabel($0) },
            values: grid.map { map[$0] },
            points: grid.map { _ in HealthChartBandPoint(min: nil, max: nil) }
        )
    }

    private func monthGrid(from: String, to: String) -> [String] {
        guard let start = HealthCatalog.parseDay(from), let end = HealthCatalog.parseDay(to), start <= end else { return [] }
        let calendar = Calendar.current
        var cursor = calendar.date(from: calendar.dateComponents([.year, .month], from: start)) ?? start
        let endMonth = calendar.date(from: calendar.dateComponents([.year, .month], from: end)) ?? end
        var out: [String] = []
        var guardCount = 0
        while cursor <= endMonth && guardCount < 36 {
            out.append(IhomyDate.monthFormatter.string(from: cursor))
            guard let next = calendar.date(byAdding: .month, value: 1, to: cursor) else { break }
            cursor = next
            guardCount += 1
        }
        return out
    }

    private func monthLabel(_ ym: String) -> String {
        let parts = ym.split(separator: "-").compactMap { Int($0) }
        if parts.count == 2 { return "\(parts[1])月" }
        return ym
    }

    // MARK: 指标页(体征 / 活动 / 身体)

    @ViewBuilder
    private func metricTab(_ pane: HealthTab, palette: ThemePalette) -> some View {
        let metric = selectedMetric[pane] ?? defaultMetric(for: pane)
        let range = metricRange(for: pane)
        let series = currentSeries(metric: metric, range: range)

        metricChips(pane, palette: palette)
        rangeChips(pane, range: range, palette: palette)

        CardBox(padding: 14) {
            VStack(alignment: .leading, spacing: 8) {
                HStack(alignment: .firstTextBaseline) {
                    Text(HealthCatalog.metricName(metric))
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(palette.text)
                    Spacer()
                    Text("\(HealthCatalog.dayLabel(range.from)) – \(HealthCatalog.dayLabel(range.to))")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                }
                let latest = series.values.reversed().compactMap { $0 }.first
                let avg = HealthChartGeometry.avgOf(series.values)
                HStack(spacing: 14) {
                    statInline("最新", HealthCatalog.trendValue(metric, latest), palette: palette)
                    statInline("平均", HealthCatalog.trendValue(metric, avg), palette: palette)
                    if metricLoading {
                        ProgressView().scaleEffect(0.7).tint(palette.brand)
                    }
                }
                if !series.values.isEmpty {
                    HealthTrendChartView(
                        values: series.values,
                        labels: series.labels,
                        points: series.points,
                        mode: pane == .activity ? "bar" : "line",
                        formatValue: { value, _ in
                            value.map { HealthCatalog.trendValue(metric, $0) } ?? ""
                        },
                        average: avg,
                        label: HealthCatalog.metricName(metric)
                    )
                } else {
                    emptyHint(metricLoading ? "加载中…" : "这段时间没有数据", palette: palette)
                }
            }
        }

        if pane == .activity {
            workoutCard(range: range, palette: palette)
        }
    }

    private func metricChips(_ pane: HealthTab, palette: ThemePalette) -> some View {
        let codes = metricsFor(pane)
        let current = selectedMetric[pane] ?? defaultMetric(for: pane)
        return ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(codes, id: \.self) { code in
                    chip(HealthCatalog.metricName(code), active: current == code, palette: palette) {
                        selectedMetric[pane] = code
                        Task { await loadMetric(pane: pane, force: false) }
                    }
                }
            }
        }
    }

    private func rangeChips(_ pane: HealthTab, range: HealthMetricRange, palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(HealthRangeUtil.rangePresets, id: \.key) { preset in
                        chip(preset.days == 1 ? "今天" : "近 \(preset.days) 天", active: range.key == preset.key, palette: palette, compact: true) {
                            selectMetricRange(pane, preset.key)
                        }
                    }
                }
            }
            HStack(spacing: 8) {
                DatePicker(
                    "",
                    selection: Binding(
                        get: { HealthCatalog.parseDay(range.from) ?? Date() },
                        set: { newDate in
                            applyMetricRange(pane, from: newDate.isoDay, to: range.to)
                        }
                    ),
                    displayedComponents: .date
                )
                .labelsHidden()
                .datePickerStyle(.compact)
                Text("至").font(.system(size: 12)).foregroundStyle(palette.textSecondary)
                DatePicker(
                    "",
                    selection: Binding(
                        get: { HealthCatalog.parseDay(range.to) ?? Date() },
                        set: { newDate in
                            applyMetricRange(pane, from: range.from, to: newDate.isoDay)
                        }
                    ),
                    displayedComponents: .date
                )
                .labelsHidden()
                .datePickerStyle(.compact)
            }
        }
    }

    private func workoutCard(range: HealthMetricRange, palette: ThemePalette) -> some View {
        CardBox(padding: 14) {
            VStack(alignment: .leading, spacing: 8) {
                HStack(alignment: .firstTextBaseline) {
                    Text("训练记录")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(palette.text)
                    Spacer()
                    Text("\(HealthCatalog.dayLabel(range.from)) – \(HealthCatalog.dayLabel(range.to))")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                }
                if workoutLoading && workouts.isEmpty {
                    LoadingBlock()
                } else if workouts.isEmpty {
                    emptyHint("这段时间没有训练记录", palette: palette)
                } else {
                    ForEach(Array(workouts.enumerated()), id: \.element.id) { index, workout in
                        HStack(alignment: .firstTextBaseline, spacing: 12) {
                            Text(HealthCatalog.workoutLabel(workout.type))
                                .font(.system(size: 13, weight: .semibold))
                                .foregroundStyle(palette.text)
                            Spacer(minLength: 6)
                            HStack(spacing: 10) {
                                Text("\(HealthCatalog.dayLabel(workout.startTime)) \(HealthCatalog.clockText(workout.startTime))")
                                Text("\(workout.durationMin ?? 0) 分钟")
                                if let distance = workout.distanceKm {
                                    Text(String(format: "%.2f 公里", distance))
                                }
                                if let energy = workout.energyKcal {
                                    Text("\(Int(energy.rounded())) 千卡")
                                }
                            }
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textSecondary)
                        }
                        .padding(.vertical, 4)
                        if index < workouts.count - 1 {
                            Rectangle().fill(palette.line).frame(height: 1)
                        }
                    }
                }
            }
        }
    }

    // MARK: 小组件

    private func chip(_ title: String, active: Bool, palette: ThemePalette, compact: Bool = false, action: @escaping () -> Void) -> some View {
        let barColor = palette.isWarm
            ? (palette.isWarmDusk ? Color(hex: 0x8FC7B4) : Color(hex: 0x4A7A6A))
            : palette.brand
        let chipBg = palette.isWarm
            ? (palette.isWarmDusk ? Color(hex: 0x8FC7B4, opacity: 0.16) : Color(hex: 0x4A7A6A, opacity: 0.1))
            : palette.brand.opacity(0.12)
        return Button(action: action) {
            Text(title)
                .font(.system(size: compact ? 12 : 13))
                .foregroundStyle(active ? palette.text : palette.textSecondary)
                .padding(.horizontal, compact ? 10 : 12)
                .padding(.vertical, compact ? 4 : 6)
                .background(active ? chipBg : palette.card, in: Capsule())
                .overlay(Capsule().strokeBorder(active ? barColor : palette.border, lineWidth: 1))
        }
        .buttonStyle(.plain)
    }

    private func statInline(_ label: String, _ value: String, palette: ThemePalette) -> some View {
        HStack(spacing: 4) {
            Text(label)
                .font(.system(size: 13))
                .foregroundStyle(palette.textSecondary)
            Text(value)
                .font(.system(size: 15, weight: .semibold).monospacedDigit())
                .foregroundStyle(palette.text)
        }
    }

    private func emptyHint(_ text: String, palette: ThemePalette) -> some View {
        Text(text)
            .font(.system(size: 13))
            .foregroundStyle(palette.textSecondary)
            .padding(.vertical, 10)
    }

    private func stageLegend(palette: ThemePalette) -> some View {
        HStack(spacing: 12) {
            ForEach(["AWAKE", "REM", "LIGHT", "DEEP"], id: \.self) { code in
                HStack(spacing: 4) {
                    Circle()
                        .fill(HealthCatalog.stageColor(code, palette: palette))
                        .frame(width: 8, height: 8)
                    Text(HealthCatalog.stageName(code))
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                }
            }
        }
        .padding(.top, 2)
    }

    private func metricsFor(_ pane: HealthTab) -> [String] {
        switch pane {
        case .vitals: return HealthCatalog.vitalMetrics
        case .activity: return HealthCatalog.activityMetrics
        case .body: return HealthCatalog.bodyMetrics
        default: return []
        }
    }

    private func defaultMetric(for pane: HealthTab) -> String {
        switch pane {
        case .vitals: return "HEART_RATE"
        case .activity: return "STEPS"
        case .body: return "WEIGHT"
        default: return "STEPS"
        }
    }

    private func metricRange(for pane: HealthTab) -> HealthMetricRange {
        if let existing = metricRanges[pane] { return existing }
        let preset = HealthRangeUtil.presetRange(days: 30)
        return HealthMetricRange(key: "d30", from: preset.from, to: preset.to)
    }

    private func currentSeries(metric: String, range: HealthMetricRange) -> HealthSeriesData {
        let bucket = HealthRangeUtil.bucketFor(period: HealthCatalog.periodOf(metric), from: range.from, to: range.to)
        return seriesCache["\(metric)|\(range.from)|\(range.to)|\(bucket)"] ?? .empty
    }

    // MARK: 操作

    private func selectSleepKey(_ key: String) {
        let days: Int
        switch key {
        case "night": days = 3
        case "d7": days = 7
        case "d30": days = 30
        case "d90": days = 90
        case "d365": days = 365
        default: days = 30
        }
        let range = HealthRangeUtil.presetRange(days: days)
        sleepRange = HealthMetricRange(key: key, from: range.from, to: range.to)
        resetSleepDetail()
        Task { await loadSleep(force: true) }
    }

    private func applySleepRange(from: String, to: String) {
        let clamped = HealthRangeUtil.clampRange(from: from, to: to)
        sleepRange = HealthMetricRange(key: "custom", from: clamped.from, to: clamped.to)
        resetSleepDetail()
        Task { await loadSleep(force: true) }
    }

    private func selectMetricRange(_ pane: HealthTab, _ key: String) {
        guard let preset = HealthRangeUtil.rangePresets.first(where: { $0.key == key }) else { return }
        let range = HealthRangeUtil.presetRange(days: preset.days)
        metricRanges[pane] = HealthMetricRange(key: key, from: range.from, to: range.to)
        Task { await loadMetric(pane: pane, force: true) }
    }

    private func applyMetricRange(_ pane: HealthTab, from: String, to: String) {
        let clamped = HealthRangeUtil.clampRange(from: from, to: to)
        metricRanges[pane] = HealthMetricRange(key: "custom", from: clamped.from, to: clamped.to)
        Task { await loadMetric(pane: pane, force: true) }
    }

    private func saveCards() {
        let sanitized = HealthReportCatalog.sanitize(cardDraft)
        reportCards = sanitized
        cardDialog = false
        let account = env.session.familyScopeKey
        let anchor = report?.anchorDate
        if let data = try? JSONEncoder().encode(sanitized), let raw = String(data: data, encoding: .utf8) {
            UserDefaults.standard.set(raw, forKey: cardPrefLocal)
            Task {
                guard env.session.isLoggedIn, env.session.familyScopeKey == account else { return }
                do {
                    try await env.api.putVoid("/user-pref", body: ["key": cardPrefServer, "value": raw])
                } catch {
                    guard env.session.familyScopeKey == account else { return }
                    env.showMobileToast("卡片已保存在本机，暂未同步到其他设备")
                }
            }
        }
        Task { await loadReport(date: anchor) }
    }

    private func loadCardPref() async {
        guard env.session.isLoggedIn else { return }
        let key = cardPrefLocal
        let remote: [String: String]? = try? await env.api.get("/user-pref")
        guard !Task.isCancelled, key == cardPrefLocal else { return }
        let local = UserDefaults.standard.string(forKey: key)
        if let raw = remote?[cardPrefServer] ?? local,
           let ids = try? JSONDecoder().decode([String].self, from: Data(raw.utf8)) {
            reportCards = HealthReportCatalog.sanitize(ids)
            if remote?[cardPrefServer] != nil {
                UserDefaults.standard.set(raw, forKey: key)
            } else if remote != nil {
                try? await env.api.putVoid("/user-pref", body: ["key": cardPrefServer, "value": raw])
            }
        }
    }

    private func reportStep(_ delta: Int) {
        guard !reportAnchor.isEmpty else { return }
        let next = HealthRangeUtil.shiftDay(reportAnchor, delta)
        if next > today { return }
        Task { await loadReport(date: next) }
    }

    private func goDetail(targetTab: String, metric: String?) {
        guard let next = HealthTab(rawValue: targetTab) else { return }
        tab = next
        if let metric, !metric.isEmpty {
            selectedMetric[next] = metric
        }
        Task { await onTabChange(next) }
    }

    // MARK: 数据加载

    private func initialLoad() async {
        let preset = HealthRangeUtil.presetRange(days: 30)
        sleepRange = HealthMetricRange(key: "d30", from: preset.from, to: preset.to)
        await loadCardPref()
        guard !Task.isCancelled else { return }
        cardDraft = reportCards
        await loadConsent()
        await loadReport(date: nil)
    }

    private func reloadAll() async {
        loading = true
        errorText = nil
        defer { loading = false }
        await loadConsent()
        await loadReport(date: reportPick.isEmpty ? nil : reportPick)
        switch tab {
        case .report:
            break
        case .sleep:
            await loadSleep(force: true)
        case .vitals, .activity, .body:
            await loadMetric(pane: tab, force: true)
        }
    }

    private func onTabChange(_ next: HealthTab) async {
        errorText = nil
        switch next {
        case .report:
            if report == nil { await loadReport(date: nil) }
        case .sleep:
            await loadSleep(force: false)
        case .vitals, .activity, .body:
            await loadMetric(pane: next, force: false)
        }
    }

    private func loadConsent() async {
        let value: HealthConsent? = try? await env.api.get("/health/consent")
        consentOn = value?.reproductive == true
    }

    private func loadReport(date: String?) async {
        guard env.session.isLoggedIn else { return }
        let account = env.session.familyScopeKey
        let request = UUID()
        reportRequest = request
        reportFailed = false
        reportLoading = true
        errorText = nil
        defer { if request == reportRequest { reportLoading = false } }
        var query: [URLQueryItem] = []
        if !reportCards.isEmpty {
            query.append(URLQueryItem(name: "cards", value: reportCards.joined(separator: ",")))
        }
        if let date, !date.isEmpty {
            query.append(URLQueryItem(name: "date", value: date))
        }
        do {
            let data: HealthReport = try await env.api.get("/health/report", query: query)
            guard !Task.isCancelled, request == reportRequest, account == env.session.familyScopeKey else { return }
            report = data
            let anchor = (data.anchorDate ?? "").prefix(10)
            reportPick = anchor.isEmpty ? today : String(anchor)
        } catch {
            guard !Task.isCancelled, request == reportRequest, account == env.session.familyScopeKey else { return }
            reportFailed = true
            report = nil
            errorText = apiMessage(error)
        }
    }

    private func loadSleep(force: Bool) async {
        guard env.session.isLoggedIn else { return }
        if force {
            nightsKey = ""
            statsKey = ""
        }
        if sleepDayMode {
            await loadNights(from: sleepRange.from, to: sleepRange.to)
            await ensurePickedDetail()
            return
        }
        if sleepHasSessions {
            await loadStats(range: sleepRange, bucket: sleepBucket)
            await loadNights(from: sleepRange.from, to: sleepRange.to)
            await ensurePickedDetail()
        } else {
            nights = []
            resetSleepDetail()
            await loadStats(range: sleepRange, bucket: "MONTH")
        }
    }

    private func loadNights(from: String, to: String) async {
        let key = "\(from)|\(to)"
        if nightsKey == key { return }
        do {
            let data: HealthSleepResponse = try await env.api.get("/health/sleep", query: [
                URLQueryItem(name: "from", value: from),
                URLQueryItem(name: "to", value: to)
            ])
            var items = data.items ?? []
            items.sort { ($0.sleepDate ?? "") < ($1.sleepDate ?? "") }
            nights = items
            nightsKey = key
            if let picked = pickedNightId, !items.contains(where: { $0.id == picked }) {
                resetSleepDetail()
            }
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func loadStats(range: HealthMetricRange, bucket: String) async {
        let key = "\(range.from)|\(range.to)|\(bucket)"
        if statsKey == key { return }
        sleepStatsLoading = true
        defer { sleepStatsLoading = false }
        do {
            let data: HealthSleepStatsResponse = try await env.api.get("/health/sleep/stats", query: [
                URLQueryItem(name: "from", value: range.from),
                URLQueryItem(name: "to", value: range.to),
                URLQueryItem(name: "bucket", value: bucket)
            ])
            statsRows = data.buckets ?? []
            statsKey = key
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func ensurePickedDetail() async {
        guard !nights.isEmpty else {
            resetSleepDetail()
            return
        }
        let night = pickedNight ?? nights[nights.count - 1]
        if pickedNight == nil { pickedNightId = night.id }
        if pickedNightId == night.id && !sleepStages.isEmpty { return }
        await loadStages(night: night)
    }

    private func resetSleepDetail() {
        pickedNightId = nil
        sleepStages = []
    }

    private func loadStages(night: HealthSleepItem) async {
        pickedNightId = night.id
        sleepDetailLoading = true
        defer { sleepDetailLoading = false }
        do {
            let data: HealthSleepStagesResponse = try await env.api.get("/health/sleep/\(night.id)/stages")
            if pickedNightId == night.id {
                sleepStages = data.stages ?? []
            }
        } catch {
            sleepStages = []
        }
    }

    private func loadMetric(pane: HealthTab, force: Bool) async {
        guard env.session.isLoggedIn else { return }
        let metric = selectedMetric[pane] ?? defaultMetric(for: pane)
        let range = metricRange(for: pane)
        let bucket = HealthRangeUtil.bucketFor(period: HealthCatalog.periodOf(metric), from: range.from, to: range.to)
        let key = "\(metric)|\(range.from)|\(range.to)|\(bucket)"
        if !force, seriesCache[key] != nil {
            if pane == .activity { await loadWorkouts(range: range, force: force) }
            return
        }
        metricLoading = true
        errorText = nil
        defer { metricLoading = false }
        var query = [
            URLQueryItem(name: "metric", value: metric),
            URLQueryItem(name: "from", value: range.from),
            URLQueryItem(name: "to", value: range.to)
        ]
        if HealthCatalog.periodOf(metric) == "POINT" && bucket == "DAY" {
            query.append(URLQueryItem(name: "bucket", value: "DAY"))
        }
        do {
            let data: HealthMetricResponse = try await env.api.get("/health/metric", query: query)
            let points = data.points ?? []
            let built: HealthSeriesData
            if HealthCatalog.periodOf(metric) == "POINT" && bucket == "POINT" {
                built = pointSeries(points, range: range)
            } else {
                built = daySeries(points, from: range.from, to: range.to)
            }
            seriesCache[key] = built
        } catch {
            errorText = apiMessage(error)
        }
        if pane == .activity {
            await loadWorkouts(range: range, force: force)
        }
    }

    private func daySeries(_ points: [HealthMetricPoint], from: String, to: String) -> HealthSeriesData {
        var map: [String: HealthMetricPoint] = [:]
        for p in points {
            let date = String((p.date ?? p.startTime ?? p.endTime ?? "").prefix(10))
            if !date.isEmpty, let value = p.value, value.isFinite {
                map[date] = p
            }
        }
        let grid = HealthRangeUtil.dateGrid(from: from, to: to)
        return HealthSeriesData(
            labels: grid.map { HealthCatalog.dayLabel($0) },
            values: grid.map { map[$0]?.value },
            points: grid.map { HealthChartBandPoint(min: map[$0]?.min, max: map[$0]?.max) }
        )
    }

    private func pointSeries(_ points: [HealthMetricPoint], range: HealthMetricRange) -> HealthSeriesData {
        let dense = HealthRangeUtil.spanDays(range.from, range.to) <= 1
        let list = points.filter { $0.value != nil && !($0.startTime ?? $0.endTime ?? $0.date ?? "").isEmpty }
            .sorted { ($0.startTime ?? $0.endTime ?? $0.date ?? "") < ($1.startTime ?? $1.endTime ?? $1.date ?? "") }
        let labels = list.map { point -> String in
            let at = point.startTime ?? point.endTime ?? point.date ?? ""
            return dense ? HealthCatalog.clockText(at) : "\(HealthCatalog.dayLabel(at)) \(HealthCatalog.clockText(at))"
        }
        return HealthSeriesData(
            labels: labels,
            values: list.map { $0.value },
            points: list.map { HealthChartBandPoint(min: $0.min, max: $0.max) }
        )
    }

    private func loadWorkouts(range: HealthMetricRange, force: Bool) async {
        let key = "\(range.from)|\(range.to)"
        if !force, workoutKey == key { return }
        workoutLoading = true
        defer { workoutLoading = false }
        do {
            let data: HealthWorkoutResponse = try await env.api.get("/health/workout", query: [
                URLQueryItem(name: "from", value: range.from),
                URLQueryItem(name: "to", value: range.to)
            ])
            workouts = data.items ?? []
            workoutKey = key
        } catch {
            workouts = []
            workoutKey = key
        }
    }
}
