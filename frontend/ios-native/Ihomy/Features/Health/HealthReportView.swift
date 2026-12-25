import SwiftUI

// MARK: - 健康报表(本人看 + 分享快照共用,对应 Web HealthReport.vue)

struct HealthReportView: View {
    @Environment(AppEnvironment.self) private var env
    let report: HealthReport?
    var readOnly: Bool = false
    var onDetail: ((String, String?) -> Void)?

    private var sections: [HealthReportCatalog.Section] {
        HealthReportCatalog.group(report?.cards ?? [])
    }

    var body: some View {
        let palette = env.theme.palette
        if let report {
            VStack(alignment: .leading, spacing: 14) {
                HStack(spacing: 8) {
                    Text("数据截至 \(HealthCatalog.isoText(report.anchorDate))")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                    if readOnly {
                        Text("只读快照")
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textSecondary)
                            .padding(.horizontal, 8)
                            .padding(.vertical, 1)
                            .overlay(
                                Capsule().strokeBorder(palette.border, lineWidth: 1)
                            )
                    }
                }
                ForEach(sections) { section in
                    VStack(alignment: .leading, spacing: 8) {
                        Text(HealthReportCatalog.groupTitle(section.key))
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundStyle(palette.textSecondary)
                        let wide = section.cards.filter { HealthReportCatalog.wideCards.contains($0.id) }
                        let regular = section.cards.filter { !HealthReportCatalog.wideCards.contains($0.id) }
                        ForEach(wide) { card in
                            cardView(card, palette: palette)
                        }
                        if !regular.isEmpty {
                            LazyVGrid(columns: columns, spacing: 12) {
                                ForEach(regular) { card in
                                    cardView(card, palette: palette)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private var columns: [GridItem] {
        if env.layout.isMobileLayout {
            return [GridItem(.flexible(), spacing: 12)]
        }
        return [GridItem(.adaptive(minimum: 280), spacing: 12)]
    }

    @ViewBuilder
    private func cardView(_ card: HealthReportCard, palette: ThemePalette) -> some View {
        let meta = HealthReportCatalog.meta(card.id)
        CardBox(padding: 14) {
            VStack(alignment: .leading, spacing: 6) {
                HStack(alignment: .firstTextBaseline, spacing: 8) {
                    Text(HealthReportCatalog.title(card.id))
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(palette.text)
                    Spacer(minLength: 6)
                    Text(subText(card))
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                    if !readOnly, let tab = meta?.detailTab {
                        Button("查看详情") {
                            onDetail?(tab, meta?.detailMetric)
                        }
                        .font(.system(size: 12))
                        .foregroundStyle(palette.brand)
                        .buttonStyle(.plain)
                    }
                }
                cardBody(card, palette: palette)
            }
        }
    }

    @ViewBuilder
    private func cardBody(_ card: HealthReportCard, palette: ThemePalette) -> some View {
        if card.hasData != true {
            Text("暂无数据")
                .font(.system(size: 13))
                .foregroundStyle(palette.textSecondary)
                .padding(.vertical, 10)
        } else if card.id == "sleep_last" {
            let sleep = card.sleep
            HStack(alignment: .firstTextBaseline, spacing: 10) {
                Text(HealthCatalog.sleepText(sleep?.totalMin))
                    .font(.system(size: 24, weight: .semibold))
                    .foregroundStyle(palette.text)
                Text("\(HealthCatalog.clockText(sleep?.startTime)) – \(HealthCatalog.clockText(sleep?.endTime))")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
            }
            if let stages = card.stages, !stages.isEmpty {
                HealthSleepNightView(stages: stages, startTime: sleep?.startTime, endTime: sleep?.endTime, label: HealthReportCatalog.title(card.id))
            } else {
                Text("这一晚只有总时长，没有分期")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
                    .padding(.vertical, 10)
            }
        } else if card.id == "alerts" {
            HealthAlertCardView(card: card)
        } else if HealthReportCatalog.seriesCards.contains(card.id) {
            HStack(alignment: .firstTextBaseline, spacing: 10) {
                Text(heroText(card))
                    .font(.system(size: 24, weight: .semibold))
                    .foregroundStyle(palette.text)
                Text(subStatText(card))
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
            }
            trendChart(
                card: card,
                mode: HealthReportCatalog.lineSeries.contains(card.id) ? "line" : "bar",
                values: seriesValues(card),
                labels: seriesLabels(card)
            )
        } else if HealthReportCatalog.pointCards.contains(card.id) {
            let metric = card.metric ?? ""
            HStack(alignment: .firstTextBaseline, spacing: 10) {
                Text(HealthCatalog.withUnit(metric, HealthCatalog.formatMetric(metric, card.avg)))
                    .font(.system(size: 24, weight: .semibold))
                    .foregroundStyle(palette.text)
                Text("\(HealthCatalog.withUnit(metric, HealthCatalog.formatMetric(metric, card.min))) – \(HealthCatalog.withUnit(metric, HealthCatalog.formatMetric(metric, card.max)))")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
            }
            let points = card.points ?? []
            HealthTrendChartView(
                values: points.map { $0.value },
                labels: points.map { HealthCatalog.clockText($0.startTime) },
                points: points.map { HealthChartBandPoint(min: $0.min, max: $0.max) },
                mode: "line",
                formatValue: { value, index in
                    if index < points.count {
                        let p = points[index]
                        if let low = p.min, let high = p.max, low != high {
                            return "\(HealthCatalog.withUnit(metric, HealthCatalog.formatMetric(metric, low))) – \(HealthCatalog.withUnit(metric, HealthCatalog.formatMetric(metric, high)))"
                        }
                    }
                    return value.map { HealthCatalog.withUnit(metric, HealthCatalog.formatMetric(metric, $0)) } ?? ""
                },
                average: card.avg,
                label: HealthReportCatalog.title(card.id)
            )
        } else if card.id == "weight_trend" {
            let metric = card.metric ?? "WEIGHT"
            HStack(alignment: .firstTextBaseline, spacing: 10) {
                Text(HealthCatalog.withUnit(metric, HealthCatalog.formatMetric(metric, card.latest)))
                    .font(.system(size: 24, weight: .semibold))
                    .foregroundStyle(palette.text)
                if let change = card.change, change.isFinite {
                    let sign = change > 0 ? "+" : ""
                    Text("变化 \(sign)\(HealthCatalog.formatMetric(metric, change)) \(card.unit ?? "")")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                }
            }
            let points = card.points ?? []
            HealthTrendChartView(
                values: points.map { $0.value },
                labels: points.map { HealthCatalog.dayLabel($0.startTime) },
                mode: "line",
                formatValue: { value, _ in
                    value.map { HealthCatalog.withUnit(metric, HealthCatalog.formatMetric(metric, $0)) } ?? ""
                },
                label: HealthReportCatalog.title(card.id)
            )
        } else {
            Text("暂无数据")
                .font(.system(size: 13))
                .foregroundStyle(palette.textSecondary)
        }
    }

    private func trendChart(card: HealthReportCard, mode: String, values: [Double?], labels: [String]) -> some View {
        let metric = card.metric ?? ""
        return HealthTrendChartView(
            values: values,
            labels: labels,
            mode: mode,
            formatValue: { value, _ in
                guard let value else { return "" }
                if card.id == "sleep_7d" { return HealthCatalog.sleepText(value) }
                return HealthCatalog.withUnit(metric, HealthCatalog.formatMetric(metric, value))
            },
            average: card.avg,
            label: HealthReportCatalog.title(card.id)
        )
    }

    private func subText(_ card: HealthReportCard) -> String {
        if let date = card.date, !date.isEmpty { return HealthCatalog.isoText(date) }
        if let from = card.from, let to = card.to, !from.isEmpty, !to.isEmpty {
            return "\(HealthCatalog.dayLabel(from)) – \(HealthCatalog.dayLabel(to))"
        }
        return ""
    }

    private func seriesLabels(_ card: HealthReportCard) -> [String] {
        (card.items ?? []).map { HealthCatalog.dayLabel($0.date) }
    }

    private func seriesValues(_ card: HealthReportCard) -> [Double?] {
        (card.items ?? []).map { $0.value }
    }

    private func heroText(_ card: HealthReportCard) -> String {
        let metric = card.metric ?? ""
        if card.id == "sleep_7d" { return HealthCatalog.sleepText(card.total) }
        if card.id == "resting_hr_7d" || card.id == "hrv_7d" {
            return HealthCatalog.withUnit(metric, HealthCatalog.formatMetric(metric, card.avg))
        }
        return HealthCatalog.withUnit(metric, HealthCatalog.formatMetric(metric, card.total))
    }

    private func subStatText(_ card: HealthReportCard) -> String {
        let metric = card.metric ?? ""
        if card.id == "sleep_7d" {
            return "平均每晚 \(HealthCatalog.sleepText(card.avg))"
        }
        return "日均 \(HealthCatalog.withUnit(metric, HealthCatalog.formatMetric(metric, card.avg)))"
    }
}
