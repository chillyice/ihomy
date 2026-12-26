import SwiftUI

struct OpsAiView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var summary: OpsJSON?
    @State private var timeline: [OpsJSON] = []
    @State private var typeDist: [OpsJSON] = []
    @State private var range = "24h"
    @State private var features: Set<String> = []
    @State private var loading = false

    private let aiFeatures = ["ITEM_FIND", "ITEM_PUT", "CHAT", "IMAGE", "WEATHER_IMAGE", "ASR", "OSS_UPGRADE_EVAL"]
    private let featureLabels: [String: String] = [
        "ITEM_FIND": "找物", "ITEM_PUT": "放物", "CHAT": "对话", "IMAGE": "图片生成",
        "WEATHER_IMAGE": "天气生图", "ASR": "语音识别", "OSS_UPGRADE_EVAL": "升级评估",
        "ASSISTANT": "AI 助手"
    ]
    private let rangeOptions: [(label: String, value: String)] = [
        ("24小时", "24h"), ("本月", "month"), ("30天", "30d"), ("一年", "year")
    ]

    private var featureOptions: [(label: String, value: String)] {
        aiFeatures.map { (featureLabels[$0] ?? $0, $0) }
    }

    private var points: [OpsLinePoint] {
        timeline.map { row in
            OpsLinePoint(
                label: row.str("time_bucket") ?? "",
                total: row.double("total") ?? 0,
                failed: row.double("failed") ?? 0
            )
        }
    }

    private var pieSlices: [OpsPieSlice] {
        typeDist.compactMap { row in
            let code = row.str("featureCode") ?? ""
            let label = code.isEmpty ? "其他" : (featureLabels[code] ?? code)
            let count = row.double("count") ?? 0
            return count > 0 ? OpsPieSlice(label: label, value: count) : nil
        }
    }

    private var timelineTotal: Double { timeline.reduce(0) { $0 + ($1.double("total") ?? 0) } }
    private var timelineFailed: Double { timeline.reduce(0) { $0 + ($1.double("failed") ?? 0) } }
    private var timelineFailRate: Double {
        timelineTotal == 0 ? 0 : (timelineFailed * 1000 / timelineTotal).rounded() / 10
    }

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                HStack(spacing: 8) {
                    OpsMetricCard(
                        label: "总调用",
                        value: summary.map { $0.str("total") ?? "-" } ?? "-"
                    )
                    OpsMetricCard(
                        label: "失败",
                        value: summary.map { $0.str("failed") ?? "0" } ?? "-"
                    )
                    OpsMetricCard(
                        label: "成功率",
                        value: summary.map { "\($0.double("successRate").map(OpsFormat.number) ?? "0")%" } ?? "-"
                    )
                }

                CardBox(padding: 12) {
                    VStack(alignment: .leading, spacing: 8) {
                        OpsSegmentedOptions(
                            options: rangeOptions,
                            selection: Binding(
                                get: { range },
                                set: { value in
                                    range = value
                                    Task { await loadTimeline() }
                                }
                            )
                        )
                        OpsMultiSelect(
                            label: "",
                            options: featureOptions,
                            selection: $features,
                            placeholder: "功能(全部)"
                        )
                        .onChange(of: features) { _, _ in Task { await loadTimeline() } }
                    }
                }

                if loading && summary == nil && timeline.isEmpty && typeDist.isEmpty {
                    LoadingBlock()
                } else if points.isEmpty && pieSlices.isEmpty {
                    EmptyStateView(icon: "sparkles", title: "暂无调用记录")
                } else {
                    OpsCardBox(title: "调用趋势", subtitle: "AI 统计", trailing: loading ? "加载中…" : nil) {
                        HStack(spacing: 16) {
                            summaryStat(label: "总调用", value: OpsFormat.number(timelineTotal))
                            summaryStat(label: "失败", value: OpsFormat.number(timelineFailed), danger: timelineFailed > 0)
                            summaryStat(label: "失败率", value: "\(OpsFormat.number(timelineFailRate))%")
                            Spacer(minLength: 0)
                        }
                        .padding(.bottom, 6)
                        OpsLineChartView(points: points, totalName: "总调用", failedName: "失败")
                    }

                    OpsCardBox(title: "功能占比", subtitle: "AI 统计") {
                        OpsPieChartView(slices: pieSlices)
                    }
                }
            }
            .ihomyCardList()
        }
        .refreshable {
            await loadSummary()
            await loadTimeline()
        }
        .task { await loadAll() }
    }

    private func summaryStat(label: String, value: String, danger: Bool = false) -> some View {
        let palette = env.theme.palette
        return HStack(spacing: 4) {
            Text(label)
                .font(.caption2)
                .foregroundStyle(palette.textTertiary)
            Text(value)
                .font(.caption.weight(.semibold).monospacedDigit())
                .foregroundStyle(danger ? palette.danger : palette.text)
        }
    }

    @MainActor
    private func loadAll() async {
        loading = true
        await loadSummary()
        await loadTimeline()
        loading = false
    }

    @MainActor
    private func loadSummary() async {
        do {
            let value: OpsJSON = try await OpsAPI(env: env).get("/ops/ai/summary")
            summary = value
        } catch {
            summary = nil
        }
    }

    @MainActor
    private func loadTimeline() async {
        loading = true
        let api = OpsAPI(env: env)
        var query: [String: String] = ["range": range]
        if !features.isEmpty { query["features"] = features.sorted().joined(separator: ",") }
        do {
            let value: OpsJSON = try await api.get("/ops/ai/timeline", query: query)
            timeline = value.array
        } catch {
            timeline = []
        }
        do {
            let value: OpsJSON = try await api.get("/ops/ai/type-distribution", query: ["range": range])
            typeDist = value.array
        } catch {
            typeDist = []
        }
        loading = false
    }
}
