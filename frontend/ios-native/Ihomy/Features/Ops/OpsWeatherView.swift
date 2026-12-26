import SwiftUI

struct OpsWeatherView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var quota: OpsJSON?
    @State private var finance: OpsJSON?
    @State private var stats: OpsJSON?
    @State private var timeline: [OpsJSON] = []
    @State private var typeDist: [OpsJSON] = []
    @State private var range = "24h"
    @State private var types: Set<String> = []

    @State private var loading = false
    @State private var timelineLoading = false

    private var isOps: Bool { env.session.isOps || env.session.user?.isOps == true }

    private let apiTypes = [
        "now", "forecast", "hourly", "warning", "air", "indices",
        "minutely", "location", "quota", "finance", "metrics", "other"
    ]
    private let apiTypeLabels: [String: String] = [
        "now": "实时天气", "forecast": "预报", "hourly": "逐小时", "warning": "预警",
        "air": "空气质量", "indices": "生活指数", "minutely": "分钟降水",
        "location": "城市搜索", "quota": "配额查询", "finance": "财务",
        "metrics": "指标", "other": "其他"
    ]
    private let rangeOptions: [(label: String, value: String)] = [
        ("24小时", "24h"), ("本月", "month"), ("30天", "30d"), ("一年", "year")
    ]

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
            let code = row.str("apiType") ?? ""
            let label = code.isEmpty ? "其他" : (apiTypeLabels[code] ?? code)
            let count = row.double("count") ?? 0
            return count > 0 ? OpsPieSlice(label: label, value: count) : nil
        }
    }

    private var timelineTotal: Double { timeline.reduce(0) { $0 + ($1.double("total") ?? 0) } }
    private var timelineFailed: Double { timeline.reduce(0) { $0 + ($1.double("failed") ?? 0) } }
    private var timelineFailRate: Double {
        timelineTotal == 0 ? 0 : (timelineFailed * 1000 / timelineTotal).rounded() / 10
    }

    private struct StatRow: Identifiable {
        let id = UUID()
        let api: String
        let ok: Double
        let err: Double
        let failRate: Double
    }

    private var statRows: [StatRow] {
        guard let stats else { return [] }
        var order: [String] = []
        var map: [String: (ok: Double, err: Double)] = [:]
        for row in stats.arr("success") {
            let api = row.strOrEmpty("api")
            let ok = row.arr("hours").reduce(0) { $0 + ($1.double ?? 0) }
            let existing = map[api] ?? (0, 0)
            map[api] = (ok, existing.err)
            if !order.contains(api) { order.append(api) }
        }
        for row in stats.arr("errors") {
            let api = row.strOrEmpty("api")
            let err = row.arr("hours").reduce(0) { $0 + ($1.double ?? 0) }
            let existing = map[api] ?? (0, 0)
            map[api] = (existing.ok, err)
            if !order.contains(api) { order.append(api) }
        }
        return order.map { api in
            let values = map[api] ?? (0, 0)
            let sum = values.ok + values.err
            let rate = sum == 0 ? 0 : (values.err * 1000 / sum).rounded() / 10
            return StatRow(api: api, ok: values.ok, err: values.err, failRate: rate)
        }
    }

    private var quotaPercent: Double { quota?.double("usagePercent") ?? 0 }

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                CardBox(padding: 12) {
                    VStack(alignment: .leading, spacing: 8) {
                        OpsSegmentedOptions(
                            options: rangeOptions,
                            selection: Binding(
                                get: { range },
                                set: { value in
                                    range = value
                                    Task { await refreshTimeline() }
                                }
                            )
                        )
                        OpsMultiSelect(
                            label: "",
                            options: apiTypes.map { (apiTypeLabels[$0] ?? $0, $0) },
                            selection: $types,
                            placeholder: "API 类型"
                        )
                        .onChange(of: types) { _, _ in Task { await refreshTimeline() } }
                    }
                }

                if loading && timeline.isEmpty && typeDist.isEmpty && quota == nil && finance == nil && stats == nil {
                    LoadingBlock()
                } else {
                    if points.isEmpty && pieSlices.isEmpty {
                        if !loading {
                            EmptyStateView(icon: "cloud.sun", title: "暂无调用记录")
                        }
                    } else {
                        OpsCardBox(title: "调用趋势", subtitle: "和风天气 API", trailing: timelineLoading ? "加载中…" : nil) {
                            HStack(spacing: 16) {
                                summaryStat(label: "调用总量", value: OpsFormat.number(timelineTotal))
                                summaryStat(label: "失败请求", value: OpsFormat.number(timelineFailed), danger: timelineFailed > 0)
                                summaryStat(label: "失败率", value: "\(OpsFormat.number(timelineFailRate))%")
                                Spacer(minLength: 0)
                            }
                            .padding(.bottom, 6)
                            OpsLineChartView(points: points, totalName: "调用总量", failedName: "失败请求")
                        }

                        OpsCardBox(title: "API 类型占比", subtitle: "和风天气 API") {
                            OpsPieChartView(slices: pieSlices)
                        }
                    }
                }

                // 本月配额
                OpsCardBox(title: "本月配额(本地统计)") {
                    HStack(spacing: 8) {
                        OpsMetricCard(label: "本月已用", value: quota?.int("used").map(String.init) ?? "-")
                        OpsMetricCard(label: "配额上限", value: quota?.int("quota").map(String.init) ?? "-")
                        OpsMetricCard(label: "剩余", value: quota?.int("remaining").map(String.init) ?? "-")
                        OpsMetricCard(label: "使用率", value: quota.map { OpsFormat.pct($0.double("usagePercent")) } ?? "-")
                    }
                    VStack(alignment: .leading, spacing: 6) {
                        GeometryReader { geo in
                            ZStack(alignment: .leading) {
                                Capsule().fill(palette.line.opacity(palette.isWarm ? 0.9 : 0.4))
                                Capsule()
                                    .fill(quotaPercent >= 90 ? palette.danger : (quotaPercent >= 70 ? palette.warning : palette.brand))
                                    .frame(width: max(0, min(1, quotaPercent / 100)) * geo.size.width)
                            }
                        }
                        .frame(height: 7)
                        HStack {
                            Spacer()
                            Text("\(grouped(quota?.int("used") ?? 0)) / \(grouped(quota?.int("quota") ?? 50000))")
                                .font(.caption.monospacedDigit())
                                .foregroundStyle(palette.textSecondary)
                        }
                    }
                    .padding(.top, 10)
                }

                if isOps {
                    // 24h 请求量
                    OpsCardBox(title: "24h 请求量统计(按 API)") {
                        if statRows.isEmpty {
                            if !loading {
                                OpsNotice(text: "请求量统计获取失败(需在和风控制台开启权限)", style: .warning)
                            }
                        } else {
                            VStack(spacing: 0) {
                                HStack(spacing: 8) {
                                    Text("API").font(.caption2).foregroundStyle(palette.textTertiary).frame(maxWidth: .infinity, alignment: .leading)
                                    Text("成功").font(.caption2).foregroundStyle(palette.textTertiary).frame(width: 64, alignment: .trailing)
                                    Text("错误").font(.caption2).foregroundStyle(palette.textTertiary).frame(width: 56, alignment: .trailing)
                                    Text("失败率").font(.caption2).foregroundStyle(palette.textTertiary).frame(width: 64, alignment: .trailing)
                                }
                                .padding(.vertical, 5)
                                ForEach(statRows) { row in
                                    HStack(spacing: 8) {
                                        Text(row.api).font(.caption).foregroundStyle(palette.text).frame(maxWidth: .infinity, alignment: .leading).lineLimit(1)
                                        Text(OpsFormat.number(row.ok)).font(.caption.monospacedDigit()).foregroundStyle(palette.textSecondary).frame(width: 64, alignment: .trailing)
                                        Text(OpsFormat.number(row.err)).font(.caption.monospacedDigit()).foregroundStyle(row.err > 0 ? palette.danger : palette.textSecondary).frame(width: 56, alignment: .trailing)
                                        Text("\(OpsFormat.number(row.failRate))%").font(.caption.monospacedDigit()).foregroundStyle(palette.textSecondary).frame(width: 64, alignment: .trailing)
                                    }
                                    .padding(.vertical, 6)
                                    .overlay(alignment: .top) { Divider().overlay(palette.border.opacity(0.45)) }
                                }
                            }
                        }
                    }

                    // 财务汇总
                    OpsCardBox(title: "财务汇总") {
                        if let finance {
                            let currency = finance.str("currency") ?? "CNY"
                            HStack(spacing: 8) {
                                OpsMetricCard(label: "余额", value: "\(currency) \(finance.str("balance") ?? "-")")
                                OpsMetricCard(label: "本月消费", value: "\(currency) \(finance.str("thisMonth") ?? "0")")
                                OpsMetricCard(label: "昨日消费", value: "\(currency) \(finance.str("previousDay") ?? "0")")
                            }
                        } else if !loading {
                            OpsNotice(text: "财务数据获取失败(需在和风控制台开启权限)", style: .warning)
                        }
                    }
                }
            }
            .ihomyCardList()
        }
        .refreshable { await loadAll() }
        .task { await loadAll() }
    }

    private func summaryStat(label: String, value: String, danger: Bool = false) -> some View {
        let palette = env.theme.palette
        return HStack(spacing: 4) {
            Text(label).font(.caption2).foregroundStyle(palette.textTertiary)
            Text(value).font(.caption.weight(.semibold).monospacedDigit()).foregroundStyle(danger ? palette.danger : palette.text)
        }
    }

    private func grouped(_ value: Int) -> String {
        let formatter = NumberFormatter()
        formatter.numberStyle = .decimal
        return formatter.string(from: NSNumber(value: value)) ?? String(value)
    }

    @MainActor
    private func loadAll() async {
        loading = true
        await loadTimeline()
        if isOps {
            do {
                let value: OpsJSON = try await OpsAPI(env: env).get("/ops/weather/quota")
                quota = value
            } catch { quota = nil }
            do {
                let value: OpsJSON = try await OpsAPI(env: env).get("/ops/weather/finance")
                finance = value
            } catch { finance = nil }
            do {
                let value: OpsJSON = try await OpsAPI(env: env).get("/ops/weather/stats")
                stats = value
            } catch { stats = nil }
        } else {
            do {
                let value: OpsJSON = try await OpsAPI(env: env).get("/ops/weather/quota")
                quota = value
            } catch {
                quota = nil
                finance = nil
                stats = nil
            }
        }
        loading = false
    }

    @MainActor
    private func refreshTimeline() async {
        timelineLoading = true
        await loadTimeline()
        timelineLoading = false
    }

    @MainActor
    private func loadTimeline() async {
        let api = OpsAPI(env: env)
        var query: [String: String] = ["range": range]
        if !types.isEmpty { query["types"] = types.sorted().joined(separator: ",") }
        do {
            let value: OpsJSON = try await api.get("/ops/weather/timeline", query: query)
            timeline = value.array
        } catch {
            timeline = []
        }
        do {
            let value: OpsJSON = try await api.get("/ops/weather/type-distribution", query: ["range": range])
            typeDist = value.array
        } catch {
            typeDist = []
        }
    }
}
