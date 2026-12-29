import SwiftUI

/// 只挂在本人受保护的健康页。复用已选七日卡片，展开后才补取缺少的卡片，不改变分享清单。
struct PersonalWeekReview: View {
    @Environment(AppEnvironment.self) private var env
    let report: HealthReport
    @State private var expanded = false
    @State private var extra: [HealthReportCard] = []
    @State private var failed = false
    @State private var retry = 0
    private let wanted = ["steps_7d", "sleep_7d"]

    private var cards: [HealthReportCard] {
        let combined = (report.cards ?? []) + extra
        return wanted.compactMap { id in combined.first { $0.id == id } }
    }

    var body: some View {
        let palette = env.theme.palette
        CardBox(padding: 14) {
            DisclosureGroup("本人七日回顾", isExpanded: $expanded) {
                if failed {
                    ErrorBanner(message: "七日数据暂不可用") { retry += 1 }
                } else if cards.count < wanted.count {
                    ProgressView().tint(palette.brand)
                } else {
                    VStack(alignment: .leading, spacing: 12) {
                        ForEach(cards) { card in
                            summary(card)
                        }
                        if cards.contains(where: { ($0.items ?? []).contains { ($0.sourceCount ?? 0) > 1 } }) {
                            Text("多来源不相加。步数采用最后新增的日汇总，睡眠采用当日合计最长的来源。")
                                .font(.footnote).foregroundStyle(palette.textSecondary)
                        }
                    }.frame(maxWidth: .infinity, alignment: .leading).padding(.top, 8)
                }
            }
            .privacySensitive()
            .task(id: "\(expanded)-\(retry)") {
                if expanded { await completeWeek() }
            }
        }
    }

    private func completeWeek() async {
        let missing = wanted.filter { id in !cards.contains { $0.id == id } }
        guard !missing.isEmpty, let context = try? FamilyActions(env),
              let date = report.anchorDate, !date.isEmpty else { failed = !missing.isEmpty; return }
        failed = false
        do {
            let more: HealthReport = try await env.api.get("/health/report", query: [
                URLQueryItem(name: "date", value: date),
                URLQueryItem(name: "cards", value: missing.joined(separator: ","))
            ])
            try context.verify()
            guard expanded, report.anchorDate == more.anchorDate else { failed = true; return }
            extra = (more.cards ?? []).filter { missing.contains($0.id) }
            failed = cards.count != wanted.count
        } catch {
            if !Task.isCancelled { failed = true }
        }
    }

    private func summary(_ card: HealthReportCard) -> some View {
        let rows = card.items ?? []
        let actual = rows.filter { $0.value?.isFinite == true }
        let count = Set(actual.compactMap(\.date)).count
        let sleep = card.id == "sleep_7d"
        let label = sleep ? "睡眠" : "步数"
        let mean = card.avg.map { sleep ? HealthCatalog.sleepText($0) : HealthCatalog.formatMetric("STEPS", $0) + " 步" }
        return VStack(alignment: .leading, spacing: 4) {
            Text("\(label) · \(count) 天有记录 · \(max(0, 7 - count)) 天缺失")
                .font(.subheadline.weight(.medium))
            if let mean { Text("有记录日平均 \(mean)").font(.footnote) }
            if let first = actual.first, let last = actual.last,
               let a = first.value, let b = last.value, let from = first.date, let to = last.date, from != to {
                let difference = sleep ? HealthCatalog.sleepText(abs(b - a)) :
                    HealthCatalog.formatMetric("STEPS", abs(b - a)) + " 步"
                let change = a == b ? "持平" : (b > a ? "增加 " : "减少 ") + difference
                Text("\(HealthCatalog.dayLabel(to)) 较 \(HealthCatalog.dayLabel(from)) \(change)")
                    .font(.footnote)
            }
            ForEach(rows) { row in
                let value = row.value.map { sleep ? HealthCatalog.sleepText($0) : HealthCatalog.formatMetric("STEPS", $0) + " 步" }
                let source = row.selectedSource.map { code in
                    switch code {
                    case "APPLE": return "Apple 健康"
                    case "HUAWEI": return "华为"
                    case "XIAOMI": return "小米"
                    case "GARMIN": return "佳明"
                    case "SAMSUNG": return "三星"
                    case "HONOR": return "荣耀"
                    case "VIVO", "OPPO", "ZEPP": return code
                    default: return "其他"
                    }
                }
                let sources = row.sourceCount ?? 0
                let chosen = sources > 1 ? "\(sources) 个来源 · 取 \(source ?? "一组")" : source
                LabeledContent(HealthCatalog.dayLabel(row.date)) {
                    VStack(alignment: .trailing) {
                        Text(value ?? "无记录")
                        if let chosen, value != nil { Text(chosen).foregroundStyle(env.theme.palette.textSecondary) }
                    }
                }
                .font(.footnote.monospacedDigit())
                .accessibilityElement(children: .combine)
            }
        }
    }
}
