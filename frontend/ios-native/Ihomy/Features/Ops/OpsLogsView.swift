import SwiftUI

struct OpsLogsView: View {
    @Environment(AppEnvironment.self) private var env
    let onNavigateTrace: (_ tid: String, _ date: String) -> Void
    @State private var pendingTrace: (tid: String, date: String)?

    @State private var keyword = ""
    @State private var showFilters = false
    @State private var operatorId = ""
    @State private var selectedModules: Set<String> = []
    @State private var selectedTypes: Set<String> = []
    @State private var selectedResults: Set<String> = []
    @State private var startDate = ""
    @State private var endDate = ""

    @State private var moduleOptions: [String] = []
    @State private var typeOptions: [String] = []

    @State private var records: [OpsJSON] = []
    @State private var total = 0
    @State private var page = 1
    @State private var pageSize = 20
    @State private var listRead = OpsRead()
    private var loading: Bool { listRead.loading }
    @State private var failed = false
    @State private var detailRow: OpsJSON?

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            VStack(alignment: .leading, spacing: 10) {
                CardBox(padding: 12) {
                    HStack(spacing: 8) {
                        OpsFilterField(label: "", text: $keyword, placeholder: "关键字(描述/URL/操作人)")
                            .onSubmit { Task { await loadLogs(1) } }
                        OpsActionButton(title: "查询", primary: true) {
                            Task { await loadLogs(1) }
                        }
                        OpsActionButton(title: "筛选", systemImage: "line.3.horizontal.decrease.circle") {
                            withAnimation(.easeOut(duration: 0.18)) { showFilters.toggle() }
                        }
                    }
                    if showFilters {
                        VStack(alignment: .leading, spacing: 8) {
                            OpsFilterField(label: "操作人 ID", text: $operatorId, placeholder: "操作人 ID")
                                .keyboardType(.numberPad)
                            OpsMultiSelect(label: "模块", options: moduleOptions.map { ($0, $0) }, selection: $selectedModules, placeholder: "模块")
                                .onChange(of: selectedModules) { _, _ in Task { await loadLogs(1) } }
                            OpsMultiSelect(label: "类型", options: typeOptions.map { ($0, $0) }, selection: $selectedTypes, placeholder: "类型")
                                .onChange(of: selectedTypes) { _, _ in Task { await loadLogs(1) } }
                            OpsMultiSelect(
                                label: "结果",
                                options: [("成功", "SUCCESS"), ("失败", "FAILED")],
                                selection: $selectedResults,
                                placeholder: "结果"
                            )
                            .onChange(of: selectedResults) { _, _ in Task { await loadLogs(1) } }
                            HStack(spacing: 8) {
                                OpsDateField(label: "开始日期", value: $startDate)
                                OpsDateField(label: "结束日期", value: $endDate)
                            }
                        }
                        .padding(.top, 10)
                    }
                }

                if failed {
                    ErrorBanner(message: "操作日志加载失败") {
                        Task { await loadLogs(page) }
                    }
                }

                if loading && records.isEmpty {
                    LoadingBlock()
                } else if records.isEmpty {
                    EmptyStateView(icon: "list.bullet.rectangle", title: "暂无操作日志")
                } else {
                    ForEach(Array(records.enumerated()), id: \.offset) { _, row in
                        HStack(alignment: .top, spacing: 10) {
                            OpsIconButton(systemImage: "eye", label: "查看明细") {
                                detailRow = row
                            }
                            VStack(alignment: .leading, spacing: 4) {
                                Text(row.strOrEmpty("description").isEmpty ? "—" : row.strOrEmpty("description"))
                                    .font(.footnote)
                                    .foregroundStyle(palette.text)
                                    .lineLimit(2)
                                Text("\(row.strOrEmpty("operatorName")) · \(OpsFormat.dateTime(row.str("createdAt")))")
                                    .font(.caption2)
                                    .foregroundStyle(palette.textTertiary)
                                    .lineLimit(1)
                            }
                            Spacer(minLength: 4)
                            let success = row.str("resultStatus") == "SUCCESS"
                            TagChip(text: success ? "成功" : "失败", tint: success ? palette.green : palette.danger)
                        }
                        .padding(10)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(palette.card, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                        .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
                    }
                }

                OpsPaginationBar(current: page, size: pageSize, total: total, sizes: [20, 50, 100, 200]) { nextPage, nextSize in
                    let changed = nextSize != pageSize
                    pageSize = nextSize
                    Task { await loadLogs(changed ? 1 : nextPage) }
                }
            }
            .ihomyCardList()
        }
        .refreshable { await loadLogs(page) }
        .task { await loadOptions() }
        .task { await loadLogs(1) }
        .sheet(isPresented: Binding(
            get: { detailRow != nil },
            set: { if !$0 { detailRow = nil } }
        ), onDismiss: {
            guard let target = pendingTrace else { return }
            pendingTrace = nil
            onNavigateTrace(target.tid, target.date)
        }) {
            if let row = detailRow {
                OpsLogDetailSheet(row: row) {
                    let tid = row.strOrEmpty("traceId")
                    guard !tid.isEmpty else { return }
                    pendingTrace = (tid, OpsFormat.dateOnly(row.str("createdAt")))
                    detailRow = nil
                }
            }
        }
    }

    @MainActor
    private func loadOptions() async {
        do {
            let value: OpsJSON = try await OpsAPI(env: env).get("/ops/logs/options")
            guard !Task.isCancelled else { return }
            moduleOptions = value.arr("modules").compactMap(\.string)
            typeOptions = value.arr("operationTypes").compactMap(\.string)
        } catch {
            // 选项加载失败不阻塞列表
        }
    }

    @MainActor
    private func loadLogs(_ target: Int) async {
        guard !Task.isCancelled else { return }
        failed = false
        page = target
        var query: [String: String] = [
            "current": String(target),
            "size": String(pageSize)
        ]
        let keywordValue = keyword.trimmingCharacters(in: .whitespacesAndNewlines)
        let operatorValue = operatorId.trimmingCharacters(in: .whitespacesAndNewlines)
        if !keywordValue.isEmpty { query["keyword"] = keywordValue }
        if !operatorValue.isEmpty { query["operatorId"] = operatorValue }
        if !selectedModules.isEmpty { query["module"] = selectedModules.sorted().joined(separator: ",") }
        if !selectedTypes.isEmpty { query["operationType"] = selectedTypes.sorted().joined(separator: ",") }
        if !selectedResults.isEmpty { query["result"] = selectedResults.sorted().joined(separator: ",") }
        if !startDate.isEmpty { query["startDate"] = startDate }
        if !endDate.isEmpty { query["endDate"] = endDate }
        await listRead.run {
            try await OpsAPI(env: env).page("/ops/logs", query: query)
        } apply: { value in
            records = value.records
            total = value.total
            page = value.current
        } failure: { _ in
            failed = true
            records = []
            total = 0
        }
    }
}

private struct OpsLogDetailSheet: View {
    @Environment(AppEnvironment.self) private var env
    let row: OpsJSON
    let onJumpTrace: () -> Void

    var body: some View {
        let palette = env.theme.palette
        OpsDetailSheet(title: "操作日志") {
            VStack(alignment: .leading, spacing: 9) {
                OpsKeyValueRow(label: "时间", value: OpsFormat.dateTime(row.str("createdAt")))
                OpsKeyValueRow(label: "操作人", value: row.strOrEmpty("operatorName"))
                OpsKeyValueRow(label: "模块", value: row.strOrEmpty("module"))
                OpsKeyValueRow(label: "类型", value: row.strOrEmpty("operationType"))
                OpsKeyValueRow(label: "描述", value: row.strOrEmpty("description"))
                OpsKeyValueRow(label: "URL", value: row.strOrEmpty("requestUrl"))
                OpsKeyValueRow(label: "耗时(ms)", value: row.str("costTime") ?? "—")
                HStack(alignment: .top, spacing: 12) {
                    Text("TID")
                        .font(.caption)
                        .foregroundStyle(palette.textTertiary)
                        .frame(width: 92, alignment: .leading)
                    if let tid = row.str("traceId"), !tid.isEmpty {
                        OpsTraceLink(tid: tid, onTap: onJumpTrace)
                            .accessibilityHint("点击查看该操作的详细日志")
                        Spacer(minLength: 0)
                    } else {
                        Text("-")
                            .font(.footnote)
                            .foregroundStyle(palette.textSecondary)
                    }
                }
                if let errorMsg = row.str("errorMsg"), !errorMsg.isEmpty {
                    Divider().overlay(palette.border.opacity(0.6))
                    Text("错误信息")
                        .font(.caption)
                        .foregroundStyle(palette.textTertiary)
                    Text(errorMsg)
                        .font(.caption.monospaced())
                        .foregroundStyle(palette.danger)
                        .textSelection(.enabled)
                }
            }
        }
    }
}
