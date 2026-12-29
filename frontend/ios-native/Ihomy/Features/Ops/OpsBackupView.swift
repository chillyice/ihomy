import SwiftUI

private struct BackupPolicyForm {
    var id: String?
    var name = ""
    var scheduleType = "DAILY"
    var scheduleTime = "03:30"
    var scheduleDay = 7
    var autoClean = true
    var retentionDays = 7
    var enabled = true
}

struct OpsBackupView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var overviewRead = OpsRead()
    @State private var modulesRead = OpsRead()
    private var loading: Bool { overviewRead.loading || policiesLoading || modulesRead.loading || jobsLoading }
    @State private var overview: OpsJSON?
    @State private var overviewFailed = false

    @State private var policies: [OpsJSON] = []
    @State private var policiesRead = OpsRead()
    private var policiesLoading: Bool { policiesRead.loading }
    @State private var policiesFailed = false
    @State private var moduleCatalog: [OpsJSON] = []

    @State private var jobsPage = OpsPage.empty
    @State private var jobsRead = OpsRead()
    private var jobsLoading: Bool { jobsRead.loading }
    @State private var jobsFailed = false
    @State private var pageNum = 1
    @State private var pageSize = 20
    @State private var policyFilter = ""
    @State private var kindFilter = ""
    @State private var statusFilter = ""
    @State private var pollActive = false

    @State private var editVisible = false
    @State private var policyForm = BackupPolicyForm()
    @State private var formModules: Set<String> = []
    @State private var saving = false

    @State private var confirm: OpsConfirm?
    @State private var downloadingId = ""
    @State private var shareFile: OpsShareFile?
    @State private var shareURL: URL?

    private let kindOptions: [(label: String, value: String)] = [
        ("全部类型", ""), ("基础数据", "BASIC"), ("内容数据", "CONTENT"),
        ("全量快照", "FULL"), ("迁移包", "MIGRATION"), ("策略备份", "POLICY")
    ]
    private let statusOptions: [(label: String, value: String)] = [
        ("全部状态", ""), ("执行中", "RUNNING"), ("已完成", "SUCCESS"),
        ("失败", "FAILED"), ("已清理", "PURGED")
    ]
    private let scheduleTypeOptions: [(label: String, value: String)] = [
        ("每天", "DAILY"), ("每周", "WEEKLY"), ("每月", "MONTHLY")
    ]
    private let moduleLabels: [String: String] = [
        "member": "家庭成员", "life": "家庭事务", "schedule": "日程与计划",
        "book": "记账与贷款", "content": "内容", "chat": "聊天记录",
        "health": "健康数据", "game": "游戏", "report": "统计报表",
        "config": "系统配置", "files": "上传文件"
    ]
    private let kindLabels: [String: String] = [
        "BASIC": "基础数据", "CONTENT": "内容数据", "FULL": "全量快照",
        "MIGRATION": "迁移包", "POLICY": "策略备份"
    ]
    private let statusLabels: [String: String] = [
        "RUNNING": "执行中", "SUCCESS": "已完成", "FAILED": "失败", "PURGED": "已清理"
    ]
    private let triggerLabels: [String: String] = ["manual": "手动", "scheduled": "定时"]
    private let weekdayLabels: [Int: String] = [
        1: "周一", 2: "周二", 3: "周三", 4: "周四", 5: "周五", 6: "周六", 7: "周日"
    ]

    private var running: Bool { overview?.boolOrFalse("running") == true }

    private var lastSuccessText: String {
        let map = overview?.obj("lastSuccess").object ?? [:]
        let latest = map.values
            .compactMap { $0.str("startedAt") }
            .filter { !$0.isEmpty }
            .sorted()
            .last
        return latest ?? "—"
    }

    private var policyFilterOptions: [(label: String, value: String)] {
        [("全部策略", "")] + policies.map { row in
            (row.str("name") ?? "策略 \(row.strOrEmpty("id"))", row.strOrEmpty("id"))
        }
    }

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                summaryGrid

                if overviewFailed {
                    ErrorBanner(message: "备份概览加载失败") {
                        Task { await refreshAll() }
                    }
                }

                CardBox(padding: 12) {
                    VStack(alignment: .leading, spacing: 8) {
                        HStack(spacing: 8) {
                            OpsActionButton(title: "新建策略", systemImage: "plus", primary: true) {
                                openCreate()
                            }
                            OpsActionButton(title: "生成迁移包", systemImage: "shippingbox", disabled: running) {
                                askRunMigration()
                            }
                            OpsActionButton(title: "刷新", systemImage: "arrow.clockwise", disabled: loading) {
                                Task {
                                    await refreshAll()
                                    if running { pollActive = true }
                                }
                            }
                        }
                        if running {
                            Text("同一时间只运行一个备份任务")
                                .font(.caption2)
                                .foregroundStyle(palette.warning)
                        }
                    }
                }

                policiesSection
                jobsSection
            }
            .ihomyCardList()
        }
        .refreshable {
            await refreshAll()
            if running { pollActive = true }
        }
        .task {
            await refreshAll()
            if running { pollActive = true }
        }
        .task(id: pollActive) {
            guard pollActive else { return }
            while !Task.isCancelled && pollActive {
                try? await Task.sleep(nanoseconds: 5_000_000_000)
                if Task.isCancelled { break }
                await pollOnce()
            }
        }
        .opsConfirmAlert($confirm)
        .sheet(isPresented: $editVisible) { policySheet }
        .sheet(item: $shareFile, onDismiss: cleanupShare) { file in
            OpsShareSheet(items: [file.url])
        }
    }

    // MARK: - 概览

    private var summaryGrid: some View {
        let enabledCount = overview?.int("policyEnabledCount") ?? 0
        let totalCount = overview?.int("policyCount") ?? 0
        let root = overview?.str("root") ?? "—"
        return LazyVGrid(columns: [GridItem(.flexible(), spacing: 8), GridItem(.flexible(), spacing: 8)], spacing: 8) {
            OpsMetricCard(
                label: "备份占用",
                value: OpsFormat.bytes(overview?.double("diskBytes")),
                detail: root.isEmpty ? "—" : root
            )
            OpsMetricCard(
                label: "磁盘可用",
                value: OpsFormat.bytes(overview?.double("diskFreeBytes")),
                detail: "总量 \(OpsFormat.bytes(overview?.double("diskTotalBytes")))"
            )
            OpsMetricCard(
                label: "备份策略",
                value: running ? "正在备份" : "\(enabledCount) / \(totalCount)",
                tint: running ? env.theme.palette.warning : nil,
                detail: "启用 / 总数"
            )
            OpsMetricCard(
                label: "最近一次成功",
                value: lastSuccessText,
                detail: "所有备份里最新完成的那次"
            )
        }
    }

    // MARK: - 策略

    private var policiesSection: some View {
        let palette = env.theme.palette
        return OpsCardBox(title: "备份策略") {
            if policiesLoading && policies.isEmpty && !policiesFailed {
                LoadingBlock()
            } else if policiesFailed && policies.isEmpty {
                ErrorBanner(message: "备份策略加载失败") {
                    Task { await loadPolicies() }
                }
            } else if policies.isEmpty {
                EmptyStateView(icon: "clock.badge.questionmark", title: "还没有备份策略", message: "新建一条即可开始定时备份")
            } else {
                let list = policies
                ForEach(Array(list.enumerated()), id: \.offset) { index, row in
                    if index > 0 {
                        Divider().overlay(palette.border.opacity(0.5))
                    }
                    policyRow(row)
                }
            }
        }
    }

    private func policyRow(_ row: OpsJSON) -> some View {
        let palette = env.theme.palette
        let id = row.str("id") ?? ""
        let name = row.str("name") ?? "—"
        let modules = row.arr("modules").map(\.stringValue).filter { !$0.isEmpty }
        let enabled = row.boolOrFalse("enabled")
        let lastJob = row["lastJob"]
        let nextRunAt = row.str("nextRunAt") ?? "—"
        return VStack(alignment: .leading, spacing: 7) {
            HStack(alignment: .center, spacing: 8) {
                Text(name)
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(palette.text)
                Spacer(minLength: 4)
                Text("启用")
                    .font(.caption2)
                    .foregroundStyle(palette.textTertiary)
                Toggle("", isOn: Binding(
                    get: { enabled },
                    set: { value in
                        Task { await togglePolicy(row, enabled: value) }
                    }
                ))
                .labelsHidden()
                .tint(palette.brand)
                .scaleEffect(0.82)
            }

            if !modules.isEmpty {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 4) {
                        ForEach(Array(modules.enumerated()), id: \.offset) { _, code in
                            TagChip(text: moduleText(code), tint: palette.textSecondary)
                        }
                    }
                }
            }

            infoLine("执行周期", primary: scheduleText(row)) {
                Text(enabled ? "下次执行 \(nextRunAt)" : "已停用")
                    .font(.caption2)
                    .foregroundStyle(palette.textTertiary)
            }
            infoLine("清理周期", primary: retentionText(row.int("retentionDays")))
            HStack(alignment: .top, spacing: 8) {
                Text("最近执行")
                    .font(.caption2)
                    .foregroundStyle(palette.textTertiary)
                    .frame(width: 60, alignment: .leading)
                if lastJob.exists && !lastJob.isNull {
                    VStack(alignment: .leading, spacing: 2) {
                        TagChip(text: statusLabel(lastJob.strOrEmpty("status")), tint: statusColor(lastJob.strOrEmpty("status")))
                        Text(OpsFormat.dateTime(lastJob.str("startedAt")) == "—" ? "—" : OpsFormat.dateTime(lastJob.str("startedAt")))
                            .font(.caption2)
                            .foregroundStyle(palette.textTertiary)
                    }
                } else {
                    Text("尚未执行")
                        .font(.caption)
                        .foregroundStyle(palette.textTertiary)
                }
                Spacer(minLength: 0)
            }

            HStack(spacing: 6) {
                OpsActionButton(title: "立即备份", systemImage: "play.fill", disabled: running || id.isEmpty) {
                    askRunPolicy(row)
                }
                OpsActionButton(title: "编辑", systemImage: "pencil") {
                    openEdit(row)
                }
                OpsActionButton(title: "删除", systemImage: "trash", destructive: true) {
                    askRemovePolicy(row)
                }
                Spacer(minLength: 0)
            }
            .padding(.top, 2)
        }
        .padding(.vertical, 8)
    }

    private func infoLine<Extra: View>(_ label: String, primary: String, @ViewBuilder extra: () -> Extra) -> some View {
        let palette = env.theme.palette
        return HStack(alignment: .top, spacing: 8) {
            Text(label)
                .font(.caption2)
                .foregroundStyle(palette.textTertiary)
                .frame(width: 60, alignment: .leading)
            VStack(alignment: .leading, spacing: 2) {
                Text(primary)
                    .font(.caption)
                    .foregroundStyle(palette.text)
                extra()
            }
            Spacer(minLength: 0)
        }
    }

    private func infoLine(_ label: String, primary: String) -> some View {
        let palette = env.theme.palette
        return HStack(alignment: .top, spacing: 8) {
            Text(label)
                .font(.caption2)
                .foregroundStyle(palette.textTertiary)
                .frame(width: 60, alignment: .leading)
            Text(primary)
                .font(.caption)
                .foregroundStyle(palette.text)
            Spacer(minLength: 0)
        }
    }

    // MARK: - 执行记录

    private var jobsSection: some View {
        let palette = env.theme.palette
        let records = jobsPage.records
        let total = jobsPage.total
        return OpsCardBox(title: "执行记录") {
            LazyVGrid(columns: [GridItem(.flexible(), spacing: 8), GridItem(.flexible(), spacing: 8)], spacing: 8) {
                OpsChoiceField(label: "策略", value: $policyFilter, options: policyFilterOptions)
                OpsChoiceField(label: "类型", value: $kindFilter, options: kindOptions)
                OpsChoiceField(label: "状态", value: $statusFilter, options: statusOptions)
            }
            HStack(spacing: 8) {
                OpsActionButton(title: "查询", systemImage: "magnifyingglass", primary: true) {
                    Task { _ = await loadJobs(page: 1) }
                }
                Spacer(minLength: 0)
            }
            .padding(.top, 8)
            .padding(.bottom, 4)

            if jobsFailed {
                ErrorBanner(message: "执行记录加载失败") {
                    Task { _ = await loadJobs(page: pageNum) }
                }
            } else if jobsLoading && records.isEmpty && !jobsFailed {
                LoadingBlock()
            } else if records.isEmpty {
                EmptyStateView(icon: "clock.arrow.circlepath", title: "暂无执行记录")
            } else {
                ForEach(Array(records.enumerated()), id: \.offset) { index, row in
                    if index > 0 {
                        Divider().overlay(palette.border.opacity(0.5))
                    }
                    jobRow(row)
                }
            }

            if total > pageSize {
                OpsPaginationBar(current: pageNum, size: pageSize, total: total, sizes: [10, 20, 50]) { newPage, newSize in
                    pageNum = newPage
                    pageSize = newSize
                    Task { _ = await loadJobs(page: newPage) }
                }
            }
        }
    }

    private func jobRow(_ row: OpsJSON) -> some View {
        let palette = env.theme.palette
        let id = row.str("id") ?? ""
        let status = row.strOrEmpty("status")
        let kind = row.strOrEmpty("kind")
        let trigger = row.strOrEmpty("triggerType").lowercased()
        let message = row.str("message") ?? "—"
        let fileCount = row.str("fileCount") ?? "0"
        let rowCount = row.str("dbRowCount") ?? "0"
        let downloading = downloadingId == id && !id.isEmpty
        return VStack(alignment: .leading, spacing: 7) {
            HStack(alignment: .top, spacing: 8) {
                VStack(alignment: .leading, spacing: 3) {
                    Text(policyName(row.str("policyId")))
                        .font(.footnote.weight(.semibold))
                        .foregroundStyle(palette.text)
                    HStack(spacing: 5) {
                        Text("ID \(id.isEmpty ? "—" : id)")
                            .font(.caption2.monospacedDigit())
                            .foregroundStyle(palette.textTertiary)
                        TagChip(text: kindLabel(kind), tint: kindColor(kind))
                    }
                }
                Spacer(minLength: 4)
                TagChip(text: statusLabel(status), tint: statusColor(status))
            }

            HStack(spacing: 6) {
                jobStat("耗时", OpsFormat.duration(row.double("durationMs")))
                jobStat("体积", OpsFormat.bytes(row.double("sizeBytes")))
                jobStat("文件数", fileCount)
                jobStat("数据行", rowCount)
            }

            infoLine("触发", primary: triggerLabels[trigger] ?? (trigger.isEmpty ? "—" : trigger))
            infoLine("开始时间", primary: OpsFormat.dateTime(row.str("startedAt")))
            infoLine("结果说明", primary: message)

            HStack(spacing: 6) {
                if status == "SUCCESS" {
                    if downloading {
                        ProgressView()
                            .controlSize(.small)
                            .frame(width: 30, height: 30)
                    } else {
                        OpsIconButton(systemImage: "arrow.down.circle", label: "下载") {
                            Task { await download(row) }
                        }
                    }
                    OpsIconButton(systemImage: "checkmark.seal", label: "校验", tint: palette.green) {
                        Task { await verify(row) }
                    }
                }
                if status != "RUNNING" {
                    OpsIconButton(systemImage: "trash", label: "删除", tint: palette.danger) {
                        askRemoveJob(row)
                    }
                }
                Spacer(minLength: 0)
            }
            .padding(.top, 1)
        }
        .padding(.vertical, 8)
    }

    private func jobStat(_ label: String, _ value: String) -> some View {
        let palette = env.theme.palette
        return VStack(alignment: .leading, spacing: 2) {
            Text(label)
                .font(.caption2)
                .foregroundStyle(palette.textTertiary)
                .lineLimit(1)
            Text(value)
                .font(.caption.weight(.semibold).monospacedDigit())
                .foregroundStyle(palette.text)
                .lineLimit(1)
                .minimumScaleFactor(0.65)
        }
        .padding(7)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.backgroundSecondary.opacity(palette.isWarm ? 0.32 : 0.5), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
    }

    // MARK: - 策略表单

    private var policySheet: some View {
        let palette = env.theme.palette
        return OpsDetailSheet(title: policyForm.id != nil ? "编辑策略" : "新建策略") {
            OpsFilterField(label: "策略名称", text: $policyForm.name, placeholder: "例如:每天全量备份")
                .onChange(of: policyForm.name) { _, newValue in
                    if newValue.count > 60 { policyForm.name = String(newValue.prefix(60)) }
                }

            VStack(alignment: .leading, spacing: 6) {
                Text("备份模块")
                    .font(.caption2)
                    .foregroundStyle(palette.textTertiary)
                if moduleCatalog.isEmpty {
                    Text("暂无可用备份模块")
                        .font(.caption)
                        .foregroundStyle(palette.textTertiary)
                } else {
                    LazyVGrid(columns: [GridItem(.flexible(), spacing: 8), GridItem(.flexible(), spacing: 8)], spacing: 8) {
                        ForEach(Array(moduleCatalog.enumerated()), id: \.offset) { _, module in
                            moduleToggle(module)
                        }
                    }
                }
                Text("勾选需要备份的数据域;勾选「上传文件」才会打包照片、视频等实体文件")
                    .font(.caption2)
                    .foregroundStyle(palette.textTertiary)
                    .fixedSize(horizontal: false, vertical: true)
            }

            VStack(alignment: .leading, spacing: 6) {
                Text("执行周期")
                    .font(.caption2)
                    .foregroundStyle(palette.textTertiary)
                OpsSegmentedOptions(
                    options: scheduleTypeOptions,
                    selection: Binding(
                        get: { policyForm.scheduleType },
                        set: { newType in
                            policyForm.scheduleType = newType
                            if newType == "WEEKLY" {
                                let base = policyForm.scheduleDay == 0 ? 7 : policyForm.scheduleDay
                                policyForm.scheduleDay = min(max(base, 1), 7)
                            } else if newType == "MONTHLY" {
                                let base = policyForm.scheduleDay == 0 ? 1 : policyForm.scheduleDay
                                policyForm.scheduleDay = min(max(base, 1), 28)
                            }
                        }
                    )
                )
            }

            HStack(alignment: .bottom, spacing: 8) {
                OpsFilterField(label: "执行时间", text: $policyForm.scheduleTime, placeholder: "HH:mm")
                IhomyDateField("执行时间", selection: scheduleTimeDateBinding, mode: .time, style: .icon)
                if policyForm.scheduleType != "DAILY" {
                    OpsChoiceField(
                        label: policyForm.scheduleType == "WEEKLY" ? "星期" : "每月日期",
                        value: scheduleDayBinding,
                        options: dayOptions
                    )
                }
            }

            VStack(alignment: .leading, spacing: 7) {
                Toggle(isOn: $policyForm.autoClean) {
                    Text("自动清理旧备份")
                        .font(.footnote)
                        .foregroundStyle(palette.text)
                }
                .tint(palette.brand)
                if policyForm.autoClean {
                    HStack(spacing: 8) {
                        OpsFilterField(
                            label: "保留天数",
                            text: Binding(
                                get: { String(policyForm.retentionDays) },
                                set: { text in
                                    if let value = Int(text.trimmingCharacters(in: .whitespacesAndNewlines)) {
                                        policyForm.retentionDays = value
                                    }
                                }
                            ),
                            placeholder: "1 - 3650"
                        )
                        Text("保留最近 N 天;最新一份永远保留")
                            .font(.caption2)
                            .foregroundStyle(palette.textTertiary)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                } else {
                    Text("不自动清理")
                        .font(.caption2)
                        .foregroundStyle(palette.textTertiary)
                }
            }

            VStack(alignment: .leading, spacing: 4) {
                Toggle(isOn: $policyForm.enabled) {
                    Text("启用")
                        .font(.footnote)
                        .foregroundStyle(palette.text)
                }
                .tint(palette.brand)
                Text("关闭后不再定时执行,仍可手动立即备份")
                    .font(.caption2)
                    .foregroundStyle(palette.textTertiary)
            }

            HStack(spacing: 8) {
                Spacer(minLength: 0)
                OpsActionButton(title: "取消") {
                    editVisible = false
                }
                OpsActionButton(title: saving ? "保存中…" : "保存", systemImage: "checkmark", primary: true, disabled: saving) {
                    Task { await savePolicy() }
                }
            }
            .padding(.top, 4)
        }
    }

    private func moduleToggle(_ module: OpsJSON) -> some View {
        let palette = env.theme.palette
        let code = module.strOrEmpty("code")
        let name = moduleText(code)
        let withFiles = module.boolOrFalse("withFiles")
        let tableCount = module.int("tableCount") ?? 0
        let selected = formModules.contains(code)
        return Button {
            if selected { formModules.remove(code) } else { formModules.insert(code) }
        } label: {
            HStack(alignment: .top, spacing: 7) {
                Image(systemName: selected ? "checkmark.square.fill" : "square")
                    .font(.footnote)
                    .foregroundStyle(selected ? palette.brand : palette.textTertiary)
                VStack(alignment: .leading, spacing: 2) {
                    Text(name)
                        .font(.caption.weight(selected ? .semibold : .regular))
                        .foregroundStyle(palette.text)
                        .lineLimit(1)
                    Text(withFiles ? "含上传文件" : "\(tableCount) 张表")
                        .font(.caption2)
                        .foregroundStyle(palette.textTertiary)
                }
                Spacer(minLength: 0)
            }
            .padding(8)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(selected ? palette.brand.opacity(0.10) : palette.cardSecondary.opacity(0.35), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 9, style: .continuous).strokeBorder(selected ? palette.brand.opacity(0.55) : palette.border, lineWidth: 1))
        }
        .buttonStyle(.plain)
    }

    private var dayOptions: [(label: String, value: String)] {
        if policyForm.scheduleType == "WEEKLY" {
            return (1...7).map { (weekdayLabels[$0] ?? String($0), String($0)) }
        }
        if policyForm.scheduleType == "MONTHLY" {
            return (1...28).map { (String($0), String($0)) }
        }
        return []
    }

    private var scheduleDayBinding: Binding<String> {
        Binding(
            get: { String(policyForm.scheduleDay) },
            set: { value in
                if let day = Int(value) { policyForm.scheduleDay = day }
            }
        )
    }

    private var scheduleTimeDateBinding: Binding<Date> {
        Binding(
            get: { dateFromTime(policyForm.scheduleTime) },
            set: { policyForm.scheduleTime = timeString(from: $0) }
        )
    }

    private func dateFromTime(_ text: String) -> Date {
        let parts = text.split(separator: ":")
        let hour = parts.count > 0 ? (Int(parts[0]) ?? 3) : 3
        let minute = parts.count > 1 ? (Int(parts[1]) ?? 30) : 30
        var components = Calendar.current.dateComponents([.year, .month, .day], from: Date())
        components.hour = min(max(hour, 0), 23)
        components.minute = min(max(minute, 0), 59)
        return Calendar.current.date(from: components) ?? Date()
    }

    private func timeString(from date: Date) -> String {
        let components = Calendar.current.dateComponents([.hour, .minute], from: date)
        return String(format: "%02d:%02d", components.hour ?? 3, components.minute ?? 30)
    }

    // MARK: - 文案

    private func moduleText(_ code: String) -> String {
        moduleLabels[code] ?? (code.isEmpty ? "—" : code)
    }

    private func scheduleText(_ policy: OpsJSON) -> String {
        let time = policy.str("scheduleTime").flatMap { $0.isEmpty ? nil : $0 } ?? "03:30"
        let type = policy.str("scheduleType") ?? "DAILY"
        if type == "WEEKLY" {
            let rawDay = policy.int("scheduleDay") ?? 0
            let day = rawDay == 0 ? 7 : rawDay
            return "每\(weekdayLabels[day] ?? "周日") \(time)"
        }
        if type == "MONTHLY" {
            let rawDay = policy.int("scheduleDay") ?? 0
            let day = rawDay == 0 ? 1 : rawDay
            return "每月 \(day) 日 \(time)"
        }
        return "每天 \(time)"
    }

    private func retentionText(_ days: Int?) -> String {
        guard let days, days > 0 else { return "不自动清理" }
        return "保留 \(days) 天"
    }

    private func kindLabel(_ kind: String) -> String { kindLabels[kind] ?? (kind.isEmpty ? "—" : kind) }
    private func kindColor(_ kind: String) -> Color {
        let palette = env.theme.palette
        switch kind {
        case "BASIC": return palette.brand
        case "CONTENT", "POLICY": return palette.green
        case "FULL": return palette.warning
        default: return palette.textSecondary
        }
    }
    private func statusLabel(_ status: String) -> String { statusLabels[status] ?? (status.isEmpty ? "—" : status) }
    private func statusColor(_ status: String) -> Color {
        let palette = env.theme.palette
        switch status {
        case "RUNNING": return palette.warning
        case "SUCCESS": return palette.green
        case "FAILED": return palette.danger
        default: return palette.textSecondary
        }
    }
    private func policyName(_ id: String?) -> String {
        guard let id, !id.isEmpty else { return "—" }
        return policies.first(where: { $0.str("id") == id })?.str("name") ?? "—"
    }

    // MARK: - 打开表单

    private func openCreate() {
        policyForm = BackupPolicyForm(
            id: nil,
            name: "",
            scheduleType: "DAILY",
            scheduleTime: "03:30",
            scheduleDay: 7,
            autoClean: true,
            retentionDays: 7,
            enabled: true
        )
        formModules = Set(moduleCatalog.compactMap { $0.str("code") })
        editVisible = true
    }

    private func openEdit(_ row: OpsJSON) {
        let type = row.str("scheduleType") ?? "DAILY"
        let rawDay = row.int("scheduleDay") ?? 0
        let fallbackDay = type == "WEEKLY" ? 7 : 1
        let day = rawDay == 0 ? fallbackDay : rawDay
        let hasRetention = row.has("retentionDays")
        let retention = row.int("retentionDays") ?? 7
        policyForm = BackupPolicyForm(
            id: row.str("id"),
            name: row.strOrEmpty("name"),
            scheduleType: type,
            scheduleTime: row.str("scheduleTime").flatMap { $0.isEmpty ? nil : $0 } ?? "03:30",
            scheduleDay: day,
            autoClean: hasRetention,
            retentionDays: retention,
            enabled: row.bool("enabled") ?? true
        )
        formModules = Set(row.arr("modules").map(\.stringValue).filter { !$0.isEmpty })
        editVisible = true
    }

    // MARK: - 请求

    @MainActor
    private func refreshAll() async {
        async let overview = loadOverview()
        async let policies = loadPolicies()
        async let modules: Void = loadModules()
        _ = await loadJobs(page: pageNum)
        _ = await (overview, policies, modules)
    }

    @MainActor
    @discardableResult
    private func loadOverview() async -> Bool {
        await overviewRead.run {
            try await OpsAPI(env: env).get("/ops/backup/overview")
        } apply: { value in
            overview = value
            overviewFailed = false
        } failure: { _ in
            overviewFailed = true
        }
    }

    @MainActor
    @discardableResult
    private func loadPolicies() async -> Bool {
        await policiesRead.run {
            try await OpsAPI(env: env).list("/ops/backup/policies")
        } apply: { value in
            policies = value
            policiesFailed = false
        } failure: { _ in
            policiesFailed = true
        }
    }

    @MainActor
    private func loadModules() async {
        await modulesRead.run {
            try await OpsAPI(env: env).list("/ops/backup/modules")
        } apply: { moduleCatalog = $0 }
    }

    @MainActor
    @discardableResult
    private func loadJobs(page: Int) async -> Bool {
        guard !Task.isCancelled else { return false }
        pageNum = page
        jobsFailed = false
        var query = ["current": String(page), "size": String(pageSize)]
        if !kindFilter.isEmpty { query["kind"] = kindFilter }
        if !statusFilter.isEmpty { query["status"] = statusFilter }
        if !policyFilter.isEmpty { query["policyId"] = policyFilter }
        return await jobsRead.run {
            try await OpsAPI(env: env).page("/ops/backup/jobs", query: query)
        } apply: { parsed in
            jobsPage = parsed
            pageNum = parsed.current > 0 ? parsed.current : page
        } failure: { _ in
            jobsFailed = true
        }
    }

    @MainActor
    private func pollOnce() async {
        // 切页或手动刷新时，让下一轮轮询接着检查，过期的轮询不能停止新一轮。
        guard !loading, !Task.isCancelled else { return }
        let revision = jobsRead.revision
        let jobsOK = await loadJobs(page: pageNum)
        guard !Task.isCancelled, jobsRead.revision == revision &+ 1 else { return }
        let overviewOK = await loadOverview()
        let policiesOK = await loadPolicies()
        guard !Task.isCancelled, jobsRead.revision == revision &+ 1 else { return }
        let stillRunning = jobsPage.records.contains { $0.str("status") == "RUNNING" }
        if !jobsOK || !overviewOK || !policiesOK || !stillRunning {
            pollActive = false
        }
    }

    private func selectedModulesArray() -> [String] {
        let catalogCodes = moduleCatalog.compactMap { $0.str("code") }
        var result = catalogCodes.filter { formModules.contains($0) }
        let extras = formModules.subtracting(result).sorted()
        result.append(contentsOf: extras)
        return result
    }

    @MainActor
    private func savePolicy() async {
        let name = policyForm.name.trimmingCharacters(in: .whitespacesAndNewlines)
        if name.isEmpty {
            OpsToast.warning(env, "请填写策略名称")
            return
        }
        let modules = selectedModulesArray()
        if modules.isEmpty {
            OpsToast.warning(env, "至少选择一个备份模块")
            return
        }
        saving = true
        let retention = policyForm.retentionDays <= 0 ? 7 : min(3650, policyForm.retentionDays)
        let payload: OpsJSON = .object([
            "name": .string(name),
            "modules": .strings(modules),
            "scheduleType": .string(policyForm.scheduleType),
            "scheduleTime": .string(policyForm.scheduleTime),
            "scheduleDay": policyForm.scheduleType == "DAILY" ? .null : .number(Double(policyForm.scheduleDay)),
            "retentionDays": policyForm.autoClean ? .number(Double(retention)) : .null,
            "enabled": .bool(policyForm.enabled)
        ])
        let api = OpsAPI(env: env)
        do {
            if let id = policyForm.id, !id.isEmpty {
                let _: OpsJSON = try await api.put("/ops/backup/policies/\(id)", body: payload)
            } else {
                let _: OpsJSON = try await api.post("/ops/backup/policies", body: payload)
            }
            editVisible = false
            OpsToast.success(env, "备份策略已保存")
            _ = await loadPolicies()
            _ = await loadOverview()
        } catch is CancellationError {
            saving = false
            return
        } catch {
            OpsToast.error(env, apiMessage(error))
        }
        saving = false
    }

    @MainActor
    private func togglePolicy(_ row: OpsJSON, enabled: Bool) async {
        guard let id = row.str("id"), !id.isEmpty else { return }
        let type = row.str("scheduleType") ?? "DAILY"
        let fallbackDay = type == "WEEKLY" ? 7 : 1
        let rawDay = row.int("scheduleDay") ?? 0
        let day = rawDay == 0 ? fallbackDay : rawDay
        let payload: OpsJSON = .object([
            "name": .of(row.str("name")),
            "modules": .strings(row.arr("modules").map(\.stringValue)),
            "scheduleType": .string(type),
            "scheduleTime": .string(row.str("scheduleTime").flatMap { $0.isEmpty ? nil : $0 } ?? "03:30"),
            "scheduleDay": type == "DAILY" ? .null : .number(Double(day)),
            "retentionDays": .of(row.int("retentionDays")),
            "enabled": .bool(enabled)
        ])
        do {
            let _: OpsJSON = try await OpsAPI(env: env).put("/ops/backup/policies/\(id)", body: payload)
            _ = await loadPolicies()
            _ = await loadOverview()
        } catch is CancellationError {
            return
        } catch {
            OpsToast.error(env, apiMessage(error))
            _ = await loadPolicies()
        }
    }

    private func askRunPolicy(_ row: OpsJSON) {
        let name = row.str("name") ?? ""
        confirm = OpsConfirm(
            title: "提示",
            message: "将立即按「\(name)」执行一次备份,期间不能同时跑其他任务。确定继续吗?",
            actionTitle: "确定",
            destructive: false
        ) {
            Task { await runPolicy(row) }
        }
    }

    @MainActor
    private func runPolicy(_ row: OpsJSON) async {
        guard let id = row.str("id"), !id.isEmpty else { return }
        let initialPageRequest = jobsRead.revision
        do {
            try await OpsAPI(env: env).postVoid("/ops/backup/policies/\(id)/run")
            OpsToast.success(env, "备份任务已开始,可在执行记录中查看进度")
            _ = await loadOverview()
            _ = await loadPolicies()
            _ = await loadJobs(page: jobsRead.revision == initialPageRequest ? 1 : pageNum)
            pollActive = true
        } catch is CancellationError {
            return
        } catch {
            OpsToast.error(env, apiMessage(error))
        }
    }

    private func askRunMigration() {
        confirm = OpsConfirm(
            title: "提示",
            message: "将立即执行一次「\(kindLabel("MIGRATION"))」,期间不能同时跑其他备份。确定继续吗?",
            actionTitle: "确定",
            destructive: false
        ) {
            Task { await runMigration() }
        }
    }

    @MainActor
    private func runMigration() async {
        let initialPageRequest = jobsRead.revision
        do {
            try await OpsAPI(env: env).postVoid("/ops/backup/jobs", body: .object(["kind": .string("MIGRATION")]))
            OpsToast.success(env, "备份任务已开始,可在执行记录中查看进度")
            _ = await loadOverview()
            _ = await loadJobs(page: jobsRead.revision == initialPageRequest ? 1 : pageNum)
            pollActive = true
        } catch is CancellationError {
            return
        } catch {
            OpsToast.error(env, apiMessage(error))
        }
    }

    private func askRemovePolicy(_ row: OpsJSON) {
        confirm = OpsConfirm(
            title: "提示",
            message: "删除后不再定时执行,历史执行记录与备份文件仍保留。确定删除吗?",
            actionTitle: "删除",
            destructive: true
        ) {
            Task { await removePolicy(row) }
        }
    }

    @MainActor
    private func removePolicy(_ row: OpsJSON) async {
        guard let id = row.str("id"), !id.isEmpty else { return }
        do {
            try await OpsAPI(env: env).deleteVoid("/ops/backup/policies/\(id)")
            OpsToast.success(env, "备份策略已删除")
            _ = await loadPolicies()
            _ = await loadOverview()
            _ = await loadJobs(page: pageNum)
        } catch is CancellationError {
            return
        } catch {
            OpsToast.error(env, apiMessage(error))
        }
    }

    private func askRemoveJob(_ row: OpsJSON) {
        confirm = OpsConfirm(
            title: "提示",
            message: "删除后备份文件不可恢复(仅保留审计记录),确定删除吗?",
            actionTitle: "删除",
            destructive: true
        ) {
            Task { await removeJob(row) }
        }
    }

    @MainActor
    private func removeJob(_ row: OpsJSON) async {
        guard let id = row.str("id"), !id.isEmpty else { return }
        do {
            try await OpsAPI(env: env).deleteVoid("/ops/backup/jobs/\(id)")
            OpsToast.success(env, "已删除备份文件")
            _ = await loadOverview()
            _ = await loadPolicies()
            _ = await loadJobs(page: pageNum)
        } catch is CancellationError {
            return
        } catch {
            OpsToast.error(env, apiMessage(error))
        }
    }

    @MainActor
    private func download(_ row: OpsJSON) async {
        guard let id = row.str("id"), !id.isEmpty else { return }
        downloadingId = id
        do {
            let data = try await OpsAPI(env: env).rawGet("/ops/backup/jobs/\(id)/download")
            let kind = row.strOrEmpty("kind").lowercased()
            let filename = "ihomy-\(kind.isEmpty ? "backup" : kind)-\(id).zip"
            let url = try OpsFileExport.writeTemp(name: filename, data: data)
            if let old = shareURL {
                OpsFileExport.clean(old)
            }
            shareURL = url
            shareFile = OpsShareFile(url: url)
        } catch is CancellationError {
            downloadingId = ""
            return
        } catch {
            OpsToast.error(env, apiMessage(error))
        }
        downloadingId = ""
    }

    private func cleanupShare() {
        if let url = shareURL {
            OpsFileExport.clean(url)
            shareURL = nil
        }
    }

    @MainActor
    private func verify(_ row: OpsJSON) async {
        guard let id = row.str("id"), !id.isEmpty else { return }
        do {
            let result: OpsJSON = try await OpsAPI(env: env).post("/ops/backup/jobs/\(id)/verify")
            let ok = result.boolOrFalse("ok")
            if ok {
                let files = result.str("fileCount") ?? "0"
                let dbBytes = result.str("dbBytes") ?? "0"
                OpsToast.success(env, "校验通过:\(files) 个文件齐全,数据库可正常解压(\(dbBytes) 字节)")
            } else {
                let missing = result.str("missingFiles") ?? "0"
                OpsToast.error(env, "校验未通过:\(missing) 个文件缺失或损坏,请检查备份目录")
            }
        } catch is CancellationError {
            return
        } catch {
            OpsToast.error(env, apiMessage(error))
        }
    }
}
