import SwiftUI

struct OpsAlertsView: View {
    @Environment(AppEnvironment.self) private var env
    let summary: OpsJSON?
    let onNavigateTrace: (_ tid: String, _ date: String) -> Void
    @State private var pendingTrace: (tid: String, date: String)?
    let onRefreshSummary: () -> Void

    @State private var status = "OPEN"
    @State private var level = ""
    @State private var records: [OpsJSON] = []
    @State private var total = 0
    @State private var page = 1
    @State private var pageSize = 20
    @State private var listRead = OpsRead()
    private var loading: Bool { listRead.loading }
    @State private var failed = false
    @State private var busy = false
    @State private var detailRow: OpsJSON?

    @State private var mailEnabled = false
    @State private var mailAvailable = false
    @State private var mailIntervalSeconds = 600
    @State private var mailSaving = false

    private var openCount: Int { summary?.int("open") ?? 0 }

    private var mailMinutes: Int {
        max(1, Int((Double(mailIntervalSeconds) / 60).rounded()))
    }

    private var mailHint: String {
        if mailAvailable {
            return "同类问题会合并成一封摘要邮件，约每 \(mailMinutes) 分钟最多发一封；关闭后只在运维页展示"
        }
        return "邮件通道未配置，暂不能发送预警邮件"
    }

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            VStack(alignment: .leading, spacing: 10) {
                CardBox(padding: 12) {
                    VStack(alignment: .leading, spacing: 10) {
                        HStack(spacing: 8) {
                            OpsSegmentedOptions(
                                options: [("待处理", "OPEN"), ("已处理", "ACKED"), ("全部", "")],
                                selection: Binding(
                                    get: { status },
                                    set: { value in
                                        status = value
                                        Task { await loadAlerts(1) }
                                    }
                                )
                            )
                            Spacer(minLength: 4)
                            IhomyMenu("预警级别") {
                                IhomyMenuButton("全部级别") { level = ""; Task { await loadAlerts(1) } }
                                IhomyMenuButton("ERROR") { level = "ERROR"; Task { await loadAlerts(1) } }
                                IhomyMenuButton("WARN") { level = "WARN"; Task { await loadAlerts(1) } }
                            } label: {
                                HStack(spacing: 4) {
                                    Text(level.isEmpty ? "级别" : level)
                                        .font(.caption)
                                    Image(systemName: "chevron.down").font(.caption2)
                                }
                                .foregroundStyle(palette.textSecondary)
                                .padding(.horizontal, 9)
                                .padding(.vertical, 6)
                                .background(palette.cardSecondary.opacity(0.7), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                            }
                        }

                        HStack(spacing: 8) {
                            OpsActionButton(title: "查询", primary: true) {
                                Task { await loadAlerts(page) }
                            }
                            OpsActionButton(
                                title: "全部标记已处理",
                                systemImage: "checkmark.circle",
                                disabled: openCount == 0 || busy
                            ) {
                                Task { await ackAll() }
                            }
                            Spacer(minLength: 0)
                        }

                        HStack(spacing: 8) {
                            Toggle("", isOn: Binding(
                                get: { mailEnabled },
                                set: { value in Task { await saveMailSwitch(value) } }
                            ))
                            .labelsHidden()
                            .disabled(!mailAvailable || mailSaving)
                            .tint(palette.brand)
                            Text("预警邮件通知")
                                .font(.caption)
                                .foregroundStyle(palette.textSecondary)
                            if mailSaving {
                                ProgressView().controlSize(.small)
                            }
                            Image(systemName: "questionmark.circle")
                                .font(.caption)
                                .foregroundStyle(palette.textTertiary)
                            Spacer(minLength: 0)
                        }
                        Text(mailHint)
                            .font(.caption2)
                            .foregroundStyle(palette.textTertiary)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                }

                HStack(spacing: 26) {
                    summaryItem(label: "待处理", value: openCount, danger: true)
                    summaryItem(label: "今日新增", value: summary?.int("today") ?? 0, danger: false)
                    summaryItem(label: "累计", value: summary?.int("total") ?? 0, danger: false)
                    Spacer(minLength: 0)
                }
                .padding(.horizontal, 4)

                if failed {
                    ErrorBanner(message: "预警加载失败") {
                        Task { await loadAlerts(page) }
                    }
                }

                if loading && records.isEmpty {
                    LoadingBlock()
                } else if records.isEmpty && !loading {
                    OpsNotice(text: "暂无异常预警;同类问题反复出现时会自动汇总在这里", style: .info)
                } else {
                    LazyVStack(spacing: 8) {
                        ForEach(Array(records.enumerated()), id: \.offset) { _, row in
                            alertRow(row)
                        }
                    }
                }

                if total > pageSize {
                    OpsPaginationBar(current: page, size: pageSize, total: total, sizes: [20, 50, 100]) { nextPage, nextSize in
                        let changed = nextSize != pageSize
                        pageSize = nextSize
                        Task { await loadAlerts(changed ? 1 : nextPage) }
                    }
                }
            }
            .ihomyCardList()
        }
        .refreshable { await loadAlerts(page) }
        .task { await loadMailSetting() }
        .task {
            await loadAlerts(1)
            if !Task.isCancelled { onRefreshSummary() }
        }
        .sheet(isPresented: Binding(
            get: { detailRow != nil },
            set: { if !$0 { detailRow = nil } }
        ), onDismiss: {
            guard let target = pendingTrace else { return }
            pendingTrace = nil
            onNavigateTrace(target.tid, target.date)
        }) {
            if let row = detailRow {
                OpsAlertDetailSheet(row: row) {
                    let tid = row.strOrEmpty("sampleTraceId")
                    guard !tid.isEmpty else { return }
                    pendingTrace = (tid, OpsFormat.dateOnly(row.str("lastSeen")))
                    detailRow = nil
                }
            }
        }
    }

    private func summaryItem(label: String, value: Int, danger: Bool) -> some View {
        let palette = env.theme.palette
        return VStack(alignment: .leading, spacing: 2) {
            Text("\(value)")
                .font(.title3.weight(.semibold).monospacedDigit())
                .foregroundStyle(danger && value > 0 ? palette.danger : palette.text)
            Text(label)
                .font(.caption2)
                .foregroundStyle(palette.textSecondary)
        }
    }

    private func alertRow(_ row: OpsJSON) -> some View {
        let palette = env.theme.palette
        let level = row.strOrEmpty("level")
        let levelColor: Color = level == "ERROR" ? palette.danger : (level == "WARN" ? palette.warning : palette.textSecondary)
        let isOpen = row.strOrEmpty("status") == "OPEN"
        return VStack(alignment: .leading, spacing: 6) {
            HStack(alignment: .top, spacing: 8) {
                OpsIconButton(systemImage: "eye", label: "查看明细") {
                    detailRow = row
                }
                VStack(alignment: .leading, spacing: 3) {
                    Text(row.str("title") ?? "—")
                        .font(.footnote.weight(.medium))
                        .foregroundStyle(palette.text)
                        .lineLimit(3)
                    HStack(spacing: 6) {
                        TagChip(text: level.isEmpty ? "—" : level, tint: levelColor)
                        TagChip(text: isOpen ? "待处理" : "已处理", tint: isOpen ? palette.danger : palette.green)
                        Text("\(row.int("occurrenceCount") ?? 0) 次 / \(row.int("windowSeconds") ?? 0) 秒")
                            .font(.caption2)
                            .foregroundStyle(palette.textTertiary)
                    }
                    Text("最近出现 \(OpsFormat.dateTime(row.str("lastSeen")))")
                        .font(.caption2)
                        .foregroundStyle(palette.textTertiary)
                }
                Spacer(minLength: 4)
                if isOpen {
                    OpsIconButton(systemImage: "checkmark", label: "标记已处理", disabled: busy) {
                        Task { await ackAlert(row) }
                    }
                }
            }
        }
        .padding(10)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.card, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
    }

    @MainActor
    private func loadMailSetting() async {
        do {
            let value: OpsJSON = try await OpsAPI(env: env).get("/ops/alerts/mail-setting")
            guard !Task.isCancelled else { return }
            mailEnabled = value.boolOrFalse("enabled")
            mailAvailable = value.boolOrFalse("available")
            mailIntervalSeconds = value.int("intervalSeconds") ?? 600
        } catch {
            guard !Task.isCancelled else { return }
            mailAvailable = false
        }
    }

    @MainActor
    private func saveMailSwitch(_ enabled: Bool) async {
        guard !mailSaving else { return }
        let previous = mailEnabled
        mailEnabled = enabled
        mailSaving = true
        do {
            let value: OpsJSON = try await OpsAPI(env: env).put("/ops/alerts/mail-setting", body: .object(["enabled": .bool(enabled)]))
            mailEnabled = value.boolOrFalse("enabled")
            mailAvailable = value.boolOrFalse("available")
            mailIntervalSeconds = value.int("intervalSeconds") ?? mailIntervalSeconds
            OpsToast.success(env, enabled ? "已开启预警邮件通知" : "已关闭预警邮件通知")
        } catch is CancellationError {
            mailEnabled = previous
            mailSaving = false
            return
        } catch {
            mailEnabled = previous
            OpsToast.error(env, apiMessage(error))
        }
        mailSaving = false
    }

    @MainActor
    private func ackAlert(_ row: OpsJSON) async {
        guard let id = row.int("id") else { return }
        busy = true
        do {
            try await OpsAPI(env: env).postVoid("/ops/alerts/\(id)/ack")
            OpsToast.success(env, "已标记为已处理")
            onRefreshSummary()
            await loadAlerts(page)
        } catch is CancellationError {
            busy = false
            return
        } catch {
            OpsToast.error(env, apiMessage(error))
        }
        busy = false
    }

    @MainActor
    private func ackAll() async {
        guard openCount > 0 else { return }
        let start = listRead.revision
        busy = true
        do {
            let value: OpsJSON = try await OpsAPI(env: env).post("/ops/alerts/ack-all")
            let count = value.int ?? 0
            OpsToast.success(env, "已处理 \(count) 条")
            onRefreshSummary()
            await loadAlerts(start == listRead.revision ? 1 : page)
        } catch is CancellationError {
            busy = false
            return
        } catch {
            OpsToast.error(env, apiMessage(error))
        }
        busy = false
    }

    @MainActor
    private func loadAlerts(_ target: Int) async {
        guard !Task.isCancelled else { return }
        failed = false
        page = target
        var query = ["current": String(target), "size": String(pageSize)]
        if !status.isEmpty { query["status"] = status }
        if !level.isEmpty { query["level"] = level }
        await listRead.run {
            try await OpsAPI(env: env).page("/ops/alerts", query: query)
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

private struct OpsAlertDetailSheet: View {
    @Environment(AppEnvironment.self) private var env
    let row: OpsJSON
    let onJumpTrace: () -> Void

    var body: some View {
        let palette = env.theme.palette
        let level = row.strOrEmpty("level")
        let levelColor: Color = level == "ERROR" ? palette.danger : (level == "WARN" ? palette.warning : palette.textSecondary)
        OpsDetailSheet(title: "异常预警") {
            VStack(alignment: .leading, spacing: 9) {
                OpsKeyValueRow(label: "最近出现", value: OpsFormat.dateTime(row.str("lastSeen")))
                HStack(alignment: .top, spacing: 12) {
                    Text("级别").font(.caption).foregroundStyle(palette.textTertiary).frame(width: 92, alignment: .leading)
                    TagChip(text: level.isEmpty ? "—" : level, tint: levelColor)
                    Spacer(minLength: 0)
                }
                OpsKeyValueRow(label: "问题", value: row.strOrEmpty("title"))
                OpsKeyValueRow(label: "来源", value: row.strOrEmpty("logger"))
                OpsKeyValueRow(label: "次数 / 窗口", value: "\(row.int("occurrenceCount") ?? 0) 次 / \(row.int("windowSeconds") ?? 0) 秒")
                Divider().overlay(palette.border.opacity(0.6))
                Text("日志摘录")
                    .font(.caption)
                    .foregroundStyle(palette.textTertiary)
                Text(row.strOrEmpty("sampleMessage"))
                    .font(.caption.monospaced())
                    .foregroundStyle(palette.text)
                    .textSelection(.enabled)
                    .fixedSize(horizontal: false, vertical: true)
                if let tid = row.str("sampleTraceId"), !tid.isEmpty {
                    HStack(spacing: 10) {
                        Text("TID")
                            .font(.caption)
                            .foregroundStyle(palette.textTertiary)
                        OpsTraceLink(tid: tid, onTap: onJumpTrace)
                            .accessibilityHint("点击查看该操作的详细日志")
                    }
                }
            }
        }
    }
}
