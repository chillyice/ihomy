import SwiftUI

struct OpsTrafficView: View {
    @Environment(AppEnvironment.self) private var env
    let onNavigateTrace: (_ tid: String, _ date: String) -> Void

    @State private var startDate = ""
    @State private var endDate = ""
    @State private var traffic: OpsJSON?
    @State private var appliedDates: [String: String] = [:]
    @State private var pendingTrace: (tid: String, date: String)?
    @State private var trafficRead = OpsRead()
    private var trafficLoading: Bool { trafficRead.loading }
    @State private var trafficFailed = false

    @State private var productStats: OpsJSON?
    @State private var productRange = "all"
    @State private var productRead = OpsRead()
    private var productLoading: Bool { productRead.loading }
    @State private var productFailed = false

    @State private var detailVisible = false
    @State private var detailRead = OpsRead()
    private var detailLoading: Bool { detailRead.loading }
    @State private var detailMode = "entries"
    @State private var detailKind = ""
    @State private var detailTitle = ""
    @State private var detailEntries: [OpsJSON] = []
    @State private var detailRows: [OpsJSON] = []
    @State private var detailCount = 0
    @State private var detailTruncated = false
    @State private var detailHasBack = false

    private let productDefs: [(key: String, name: String)] = [
        ("kada", "咔哒"), ("bit_pouch", "比特口袋"), ("app", "安卓客户端")
    ]
    private let cardDefs: [(key: String, name: String)] = [
        ("total", "总请求"), ("failed", "失败请求"), ("slow", "慢请求(>3s)"),
        ("users", "独立用户"), ("ips", "独立 IP"), ("avgCostMs", "平均耗时(ms)")
    ]
    private let productRanges: [(label: String, value: String)] = [
        ("全部", "all"), ("日", "day"), ("周", "week"), ("月", "month"), ("年", "year")
    ]

    private var trafficTotal: Double { traffic?.double("total") ?? 0 }

    private var hourBars: [OpsHourBar] {
        let hours = traffic?.arr("hours") ?? []
        var map: [Int: (Double, Double)] = [:]
        for row in hours {
            let hour = row.int("hour") ?? 0
            map[hour] = (row.double("total") ?? 0, row.double("failed") ?? 0)
        }
        return (0..<24).map { hour in
            let values = map[hour] ?? (0, 0)
            return OpsHourBar(hour: hour, total: values.0, failed: values.1)
        }
    }

    private var productRangeHint: String {
        guard let stats = productStats else { return "" }
        let start = stats.strOrEmpty("startDate")
        let end = stats.strOrEmpty("endDate")
        return start.isEmpty ? end : "\(start) ~ \(end)"
    }

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                CardBox(padding: 12) {
                    HStack(spacing: 8) {
                        OpsDateField(label: "开始日期", value: $startDate)
                        OpsDateField(label: "结束日期", value: $endDate)
                        OpsActionButton(title: "查询", primary: true) {
                            Task { await loadTraffic() }
                        }
                    }
                    Text("访问统计,最多可查看最近 14 天;点击卡片 / 柱状图 / 接口行可查看明细")
                        .font(.caption2)
                        .foregroundStyle(palette.textTertiary)
                        .padding(.top, 8)
                }

                if trafficFailed {
                    ErrorBanner(message: "访问统计加载失败") {
                        Task { await loadTraffic() }
                    }
                }

                if trafficLoading && traffic == nil {
                    LoadingBlock()
                }

                if let traffic {
                    LazyVGrid(columns: [GridItem(.flexible(), spacing: 8), GridItem(.flexible(), spacing: 8)], spacing: 8) {
                        ForEach(Array(cardDefs.enumerated()), id: \.offset) { _, card in
                            Button {
                                openCard(card.key)
                            } label: {
                                VStack(alignment: .leading, spacing: 4) {
                                    HStack(spacing: 4) {
                                        Text(card.name)
                                            .font(.caption)
                                            .foregroundStyle(palette.textTertiary)
                                        Spacer(minLength: 0)
                                        Image(systemName: "chevron.right")
                                            .font(.caption2)
                                            .foregroundStyle(palette.textTertiary)
                                    }
                                    Text(traffic.str(card.key) ?? "0")
                                        .font(.title3.weight(.semibold).monospacedDigit())
                                        .foregroundStyle(card.key == "failed" && (traffic.double("failed") ?? 0) > 0 ? palette.danger : palette.text)
                                        .lineLimit(1)
                                        .minimumScaleFactor(0.7)
                                }
                                .padding(11)
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .background(palette.card, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                                .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
                            }
                            .buttonStyle(.plain)
                        }
                    }

                    if (traffic.double("total") ?? 0) <= 0 {
                        EmptyStateView(icon: "chart.bar", title: "暂无访问数据")
                    } else {
                        OpsCardBox(title: "24 小时分布") {
                            OpsTrafficBarChart(bars: hourBars) { hour in
                                Task { await openEntries(["hour": String(hour)], "\(hour):00 请求明细") }
                            }
                        }

                        OpsCardBox(title: "接口 Top 15") {
                            let paths = traffic.arr("topPaths")
                            if paths.isEmpty {
                                EmptyStateView(icon: "list.bullet", title: "暂无接口统计")
                            } else {
                                VStack(spacing: 0) {
                                    HStack(spacing: 6) {
                                        Text("接口").font(.caption2).foregroundStyle(palette.textTertiary).frame(maxWidth: .infinity, alignment: .leading)
                                        Text("请求数").font(.caption2).foregroundStyle(palette.textTertiary).frame(width: 46, alignment: .trailing)
                                        Text("失败").font(.caption2).foregroundStyle(palette.textTertiary).frame(width: 40, alignment: .trailing)
                                        Text("平均(ms)").font(.caption2).foregroundStyle(palette.textTertiary).frame(width: 58, alignment: .trailing)
                                    }
                                    .padding(.vertical, 4)
                                    ForEach(Array(paths.enumerated()), id: \.offset) { _, row in
                                        Button {
                                            let path = row.strOrEmpty("path")
                                            Task { await openEntries(["path": path], "接口明细 · \(path)") }
                                        } label: {
                                            HStack(spacing: 6) {
                                                Text(row.strOrEmpty("path"))
                                                    .font(.caption2.monospaced())
                                                    .foregroundStyle(palette.brand)
                                                    .lineLimit(1)
                                                    .truncationMode(.middle)
                                                    .frame(maxWidth: .infinity, alignment: .leading)
                                                Text("\(row.int("count") ?? 0)")
                                                    .font(.caption2.monospacedDigit())
                                                    .foregroundStyle(palette.text)
                                                    .frame(width: 46, alignment: .trailing)
                                                Text("\(row.int("failed") ?? 0)")
                                                    .font(.caption2.monospacedDigit())
                                                    .foregroundStyle((row.int("failed") ?? 0) > 0 ? palette.danger : palette.textSecondary)
                                                    .frame(width: 40, alignment: .trailing)
                                                Text(row.str("avgCostMs") ?? "0")
                                                    .font(.caption2.monospacedDigit())
                                                    .foregroundStyle(palette.textSecondary)
                                                    .frame(width: 58, alignment: .trailing)
                                            }
                                            .padding(.vertical, 8)
                                            .contentShape(Rectangle())
                                        }
                                        .buttonStyle(.plain)
                                        .overlay(alignment: .top) { Divider().overlay(palette.border.opacity(0.45)) }
                                    }
                                }
                            }
                        }
                    }
                }

                // 产品统计
                OpsCardBox(title: "咔哒 / 比特口袋 / 安卓客户端") {
                    OpsSegmentedOptions(
                        options: productRanges,
                        selection: Binding(
                            get: { productRange },
                            set: { value in
                                productRange = value
                                Task { await loadProducts() }
                            }
                        )
                    )
                    if !productRangeHint.isEmpty {
                        Text(productRangeHint)
                            .font(.caption2)
                            .foregroundStyle(palette.textTertiary)
                            .padding(.top, 6)
                    }
                    if productFailed {
                        ErrorBanner(message: "产品统计加载失败") {
                            Task { await loadProducts() }
                        }
                        .padding(.top, 8)
                    }
                    if productLoading && productStats == nil {
                        LoadingBlock()
                    }
                    LazyVGrid(columns: [GridItem(.flexible(), spacing: 8), GridItem(.flexible(), spacing: 8)], spacing: 8) {
                        ForEach(Array(productCards.enumerated()), id: \.offset) { _, card in
                            OpsMetricCard(label: card.name, value: card.value)
                        }
                    }
                    .padding(.top, 10)

                    let buckets = productStats?.arr("buckets") ?? []
                    if buckets.isEmpty && !productLoading {
                        EmptyStateView(icon: "tray", title: "暂无访问数据")
                    } else if !buckets.isEmpty {
                        VStack(spacing: 0) {
                            HStack(spacing: 6) {
                                Text("周期").font(.caption2).foregroundStyle(palette.textTertiary).frame(width: 74, alignment: .leading)
                                ForEach(Array(productDefs.enumerated()), id: \.offset) { _, product in
                                    Text(product.name)
                                        .font(.caption2.weight(.medium))
                                        .foregroundStyle(palette.textSecondary)
                                        .frame(maxWidth: .infinity, alignment: .center)
                                }
                            }
                            .padding(.vertical, 5)
                            ForEach(Array(buckets.enumerated()), id: \.offset) { _, row in
                                HStack(spacing: 6) {
                                    Text(row.strOrEmpty("period"))
                                        .font(.caption2.monospacedDigit())
                                        .foregroundStyle(palette.textSecondary)
                                        .frame(width: 74, alignment: .leading)
                                    ForEach(Array(productDefs.enumerated()), id: \.offset) { _, product in
                                        let item = row.obj("items")[product.key]
                                        VStack(spacing: 2) {
                                            Text("访 \(item.int("views") ?? 0)")
                                                .font(.caption2.monospacedDigit())
                                                .foregroundStyle(palette.text)
                                            Text("下 \(item.int("downloads") ?? 0)")
                                                .font(.caption2.monospacedDigit())
                                                .foregroundStyle(palette.textSecondary)
                                        }
                                        .frame(maxWidth: .infinity)
                                    }
                                }
                                .padding(.vertical, 7)
                                .overlay(alignment: .top) { Divider().overlay(palette.border.opacity(0.45)) }
                            }
                        }
                        .padding(.top, 8)
                    }
                }
            }
            .ihomyCardList()
        }
        .refreshable {
            await loadTraffic()
            await loadProducts()
        }
        .task { await loadTraffic() }
        .task { await loadProducts() }
        .sheet(isPresented: $detailVisible, onDismiss: {
            detailRead.invalidate()
            guard let target = pendingTrace else { return }
            pendingTrace = nil
            onNavigateTrace(target.tid, target.date)
        }) {
            detailSheet
        }
    }

    private var productCards: [(key: String, name: String, value: String)] {
        let products = productStats?.arr("products") ?? []
        return productDefs.flatMap { product in
            let stat = products.first(where: { $0.str("key") == product.key })
            return [
                (product.key + "-views", "\(product.name) · 访问", stat?.str("views") ?? "0"),
                (product.key + "-downloads", "\(product.name) · 下载", stat?.str("downloads") ?? "0")
            ]
        }
    }

    private var detailSheet: some View {
        let palette = env.theme.palette
        return OpsDetailSheet(title: detailTitle.isEmpty ? "访问明细" : detailTitle) {
            VStack(alignment: .leading, spacing: 10) {
                if detailHasBack {
                    OpsActionButton(title: "← 返回列表") {
                        openRows(detailKind)
                    }
                }
                if detailMode == "entries" && detailTruncated {
                    OpsNotice(text: "匹配 \(detailCount) 条,仅显示 200 条", style: .warning)
                }
                if detailLoading {
                    LoadingBlock()
                } else if detailMode == "rows" {
                    if detailRows.isEmpty {
                        EmptyStateView(icon: "tray", title: "暂无数据")
                    } else {
                        VStack(spacing: 0) {
                            HStack(spacing: 8) {
                                Text(detailKind == "user" ? "用户" : "IP")
                                    .font(.caption2).foregroundStyle(palette.textTertiary).frame(maxWidth: .infinity, alignment: .leading)
                                Text("请求数").font(.caption2).foregroundStyle(palette.textTertiary).frame(width: 66, alignment: .trailing)
                                Text("失败").font(.caption2).foregroundStyle(palette.textTertiary).frame(width: 56, alignment: .trailing)
                            }
                            .padding(.vertical, 5)
                            ForEach(Array(detailRows.enumerated()), id: \.offset) { _, row in
                                Button {
                                    let key = row.strOrEmpty("key")
                                    let title = "\(detailTitle) · \(key)"
                                    Task { await openEntries([detailKind == "user" ? "user" : "ip": key], title, back: true) }
                                } label: {
                                    HStack(spacing: 8) {
                                        Text(row.strOrEmpty("key"))
                                            .font(.caption.monospaced())
                                            .foregroundStyle(palette.brand)
                                            .lineLimit(1)
                                            .truncationMode(.middle)
                                            .frame(maxWidth: .infinity, alignment: .leading)
                                        Text("\(row.int("count") ?? 0)")
                                            .font(.caption.monospacedDigit())
                                            .foregroundStyle(palette.text)
                                            .frame(width: 66, alignment: .trailing)
                                        Text("\(row.int("failed") ?? 0)")
                                            .font(.caption.monospacedDigit())
                                            .foregroundStyle((row.int("failed") ?? 0) > 0 ? palette.danger : palette.textSecondary)
                                            .frame(width: 56, alignment: .trailing)
                                    }
                                    .padding(.vertical, 8)
                                    .contentShape(Rectangle())
                                }
                                .buttonStyle(.plain)
                                .overlay(alignment: .top) { Divider().overlay(palette.border.opacity(0.45)) }
                            }
                        }
                    }
                } else if detailEntries.isEmpty {
                    EmptyStateView(icon: "tray", title: "暂无访问记录")
                } else {
                    LazyVStack(spacing: 8) {
                        ForEach(Array(detailEntries.enumerated()), id: \.offset) { _, row in
                            entryCard(row)
                        }
                    }
                }
            }
        }
    }

    private func entryCard(_ row: OpsJSON) -> some View {
        let palette = env.theme.palette
        let failed = row.boolOrFalse("failed")
        let status = row.str("status") ?? "—"
        let code = row.str("code") ?? "-"
        let statusText = (code == "-" || code == "0") ? status : "\(status)/\(code)"
        let tid = row.strOrEmpty("tid")
        return VStack(alignment: .leading, spacing: 5) {
            HStack(spacing: 6) {
                Text(row.strOrEmpty("time"))
                    .font(.caption2.monospaced())
                    .foregroundStyle(palette.textSecondary)
                Spacer(minLength: 4)
                Text(statusText)
                    .font(.caption2.weight(.semibold).monospacedDigit())
                    .foregroundStyle(failed ? palette.danger : palette.green)
                Text("\(row.str("costMs") ?? "0") ms")
                    .font(.caption2.monospacedDigit())
                    .foregroundStyle(palette.textSecondary)
            }
            Text("\(row.strOrEmpty("method")) \(row.strOrEmpty("uri"))")
                .font(.caption.monospaced())
                .foregroundStyle(palette.text)
                .textSelection(.enabled)
                .fixedSize(horizontal: false, vertical: true)
            HStack(spacing: 10) {
                Text("用户 \(row.str("user") ?? "—")")
                    .font(.caption2)
                    .foregroundStyle(palette.textSecondary)
                Text("IP \(row.str("ip") ?? "—")")
                    .font(.caption2)
                    .foregroundStyle(palette.textSecondary)
            }
            if !tid.isEmpty {
                HStack(spacing: 5) {
                    Text("TID")
                        .font(.caption2)
                        .foregroundStyle(palette.textTertiary)
                    OpsTraceLink(tid: tid) {
                        jumpToTrace(row)
                    }
                    .accessibilityHint("点击查看该操作的详细日志")
                }
            }
        }
        .padding(10)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.backgroundSecondary.opacity(palette.isWarm ? 0.3 : 0.5), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
    }

    @MainActor
    private func loadTraffic() async {
        guard !Task.isCancelled else { return }
        trafficFailed = false
        var query: [String: String] = [:]
        let start = startDate.trimmingCharacters(in: .whitespacesAndNewlines)
        let end = endDate.trimmingCharacters(in: .whitespacesAndNewlines)
        if !start.isEmpty { query["startDate"] = start }
        if !end.isEmpty { query["endDate"] = end }
        await trafficRead.run {
            try await OpsAPI(env: env).get("/ops/traffic/stats", query: query)
        } apply: { value in
            traffic = value
            appliedDates = query
        } failure: { _ in
            trafficFailed = true
            traffic = nil
        }
    }

    @MainActor
    private func loadProducts() async {
        guard !Task.isCancelled else { return }
        productFailed = false
        let query = ["range": productRange]
        await productRead.run {
            try await OpsAPI(env: env).get("/ops/product/stats", query: query)
        } apply: { productStats = $0 } failure: { _ in
            productFailed = true
            productStats = nil
        }
    }

    private func openCard(_ key: String) {
        switch key {
        case "users": openRows("user")
        case "ips": openRows("ip")
        case "total": Task { await openEntries([:], "总请求") }
        case "failed": Task { await openEntries(["type": "failed"], "失败请求") }
        case "slow": Task { await openEntries(["type": "slow"], "慢请求(>3s)") }
        case "avgCostMs": Task { await openEntries(["type": "slow", "sort": "cost"], "最慢请求") }
        default: break
        }
    }

    private func openRows(_ kind: String) {
        detailMode = "rows"
        detailKind = kind
        detailTitle = kind == "user" ? "独立用户" : "独立 IP"
        detailRows = kind == "user" ? (traffic?.arr("userList") ?? []) : (traffic?.arr("ipList") ?? [])
        detailEntries = []
        detailRead.invalidate()
        detailHasBack = false
        detailCount = 0
        detailTruncated = false
        detailVisible = true
    }

    @MainActor
    private func openEntries(_ filters: [String: String], _ title: String, back: Bool = false) async {
        guard !Task.isCancelled else { return }
        detailMode = "entries"
        detailTitle = title
        detailEntries = []
        detailCount = 0
        detailTruncated = false
        detailHasBack = back
        detailVisible = true
        // 明细跟随所点卡片已查询的日期，不使用尚未提交的筛选输入。
        let query = appliedDates.merging(filters) { _, value in value }
        await detailRead.run {
            try await OpsAPI(env: env).get("/ops/traffic/entries", query: query)
        } apply: { value in
            guard detailVisible else { return }
            detailEntries = value.arr("entries")
            detailCount = value.int("count") ?? 0
            detailTruncated = value.boolOrFalse("truncated")
        } failure: { error in
            guard detailVisible else { return }
            OpsToast.error(env, apiMessage(error))
            detailEntries = []
        }
    }

    private func jumpToTrace(_ row: OpsJSON) {
        let tid = row.strOrEmpty("tid")
        let date = OpsFormat.dateOnly(row.str("time"))
        guard !tid.isEmpty else { return }
        pendingTrace = (tid, date)
        detailVisible = false
    }
}
