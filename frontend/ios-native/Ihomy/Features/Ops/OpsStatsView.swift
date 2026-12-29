import SwiftUI

private struct OpsRecordTarget: Identifiable {
    let id = UUID()
    let kind: String
    let name: String
}

struct OpsStatsView: View {
    @Environment(AppEnvironment.self) private var env
    let isOps: Bool
    let alertSummary: OpsJSON?
    let onOpenAlerts: () -> Void
    let onOpenReview: () -> Void

    @State private var stats: OpsJSON?
    @State private var listRead = OpsRead()
    private var loading: Bool { listRead.loading }
    @State private var failed = false

    @State private var showFilters = false
    @State private var draftStart = ""
    @State private var draftEnd = ""
    @State private var draftUser = ""
    @State private var draftFamily = ""
    @State private var applied: [String: String] = [:]
    @State private var requested: [String: String] = [:]

    @State private var expandedGroups: Set<String> = ["content", "interact", "family", "report"]
    @State private var recordTarget: OpsRecordTarget?

    private let groups: [(key: String, label: String, items: [String])] = [
        ("content", "内容", ["blogs", "diaries", "albums", "photos", "videos", "wishes"]),
        ("interact", "互动", ["comments", "likes"]),
        ("family", "家庭", ["checkins", "plans", "bookRecords", "reminders"]),
        ("report", "报表", ["operationLogs"])
    ]

    private let statNames: [String: String] = [
        "users": "用户数", "families": "家庭数", "blogs": "博客", "diaries": "日记",
        "albums": "相册", "photos": "照片", "videos": "视频", "wishes": "愿望单",
        "comments": "评论", "likes": "点赞", "checkins": "签到", "plans": "家庭计划",
        "bookRecords": "记账笔数", "reminders": "提醒", "operationLogs": "操作日志"
    ]

    private var scopeText: String {
        describe(applied)
    }

    private func describe(_ filter: [String: String]) -> String {
        let fields: [(String, String)] = [
            ("startDate", "开始日期"), ("endDate", "结束日期"),
            ("userId", "用户编号"), ("familyId", "家庭编号")
        ]
        return fields.compactMap { key, label in
            guard let value = filter[key], !value.isEmpty else { return nil }
            return "\(label) \(value)"
        }.joined(separator: " · ")
    }

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                if isOps {
                    alertEntry(
                        icon: "bell.badge",
                        title: "异常预警",
                        detail: alertText,
                        pending: (alertSummary?.int("open") ?? 0) > 0,
                        action: onOpenAlerts
                    )
                    alertEntry(
                        icon: "checklist",
                        title: "处理监护申请、举报与申诉",
                        detail: "家庭审核台",
                        pending: false,
                        action: onOpenReview
                    )
                }

                CardBox(padding: 14) {
                    HStack(spacing: 8) {
                        Text("资源总览")
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(palette.text)
                        Spacer()
                        OpsActionButton(title: "筛选", systemImage: "line.3.horizontal.decrease.circle", primary: false) {
                            withAnimation(.easeOut(duration: 0.18)) { showFilters.toggle() }
                        }
                    }

                    if showFilters {
                        VStack(alignment: .leading, spacing: 8) {
                            HStack(spacing: 8) {
                                OpsDateField(label: "开始日期", value: $draftStart)
                                OpsDateField(label: "结束日期", value: $draftEnd)
                            }
                            HStack(spacing: 8) {
                                OpsFilterField(label: "用户 ID(可选)", text: $draftUser, placeholder: "用户 ID")
                                OpsFilterField(label: "家庭 ID(可选)", text: $draftFamily, placeholder: "家庭 ID")
                            }
                            HStack(spacing: 8) {
                                OpsActionButton(title: "查询", primary: true) { applyFilters() }
                                OpsActionButton(title: "重置") { resetFilters() }
                            }
                        }
                        .padding(.top, 10)
                    }

                    if !scopeText.isEmpty {
                        Text(scopeText)
                            .font(.caption)
                            .foregroundStyle(palette.textSecondary)
                            .padding(.top, showFilters ? 8 : 10)
                    }

                    if failed {
                        ErrorBanner(message: "加载失败") {
                            Task { await loadStats() }
                        }
                        .padding(.top, 10)
                    }

                    if loading && stats == nil {
                        LoadingBlock()
                    }

                    if let stats {
                        let userCount = stats.int("users") ?? 0
                        let familyCount = stats.int("families") ?? 0
                        HStack(spacing: 8) {
                            metricButton(name: "用户数", value: userCount, key: "users")
                            metricButton(name: "家庭数", value: familyCount, key: "families")
                        }
                        .padding(.top, 12)

                        ForEach(Array(groups.enumerated()), id: \.offset) { _, group in
                            let groupTotal = group.items.reduce(0) { $0 + (stats.int($1) ?? 0) }
                            let isExpanded = expandedGroups.contains(group.key)
                            VStack(spacing: 0) {
                                Button {
                                    if isExpanded { expandedGroups.remove(group.key) } else { expandedGroups.insert(group.key) }
                                } label: {
                                    HStack(spacing: 7) {
                                        Image(systemName: isExpanded ? "chevron.down" : "chevron.right")
                                            .font(.caption2.weight(.semibold))
                                            .foregroundStyle(palette.textTertiary)
                                        Text(group.label)
                                            .font(.footnote.weight(.semibold))
                                            .foregroundStyle(palette.text)
                                        Spacer()
                                        Text("\(groupTotal)")
                                            .font(.footnote.weight(.semibold).monospacedDigit())
                                            .foregroundStyle(palette.brand)
                                    }
                                    .padding(.vertical, 9)
                                    .contentShape(Rectangle())
                                }
                                .buttonStyle(.plain)

                                if isExpanded {
                                    VStack(spacing: 0) {
                                        ForEach(group.items, id: \.self) { key in
                                            Button {
                                                recordTarget = OpsRecordTarget(kind: key, name: statNames[key] ?? key)
                                            } label: {
                                                HStack(spacing: 8) {
                                                    Text(statNames[key] ?? key)
                                                        .font(.footnote)
                                                        .foregroundStyle(palette.textSecondary)
                                                    Spacer()
                                                    Text("\(stats.int(key) ?? 0)")
                                                        .font(.footnote.monospacedDigit().weight(.medium))
                                                        .foregroundStyle(palette.text)
                                                    Image(systemName: "chevron.right")
                                                        .font(.caption2)
                                                        .foregroundStyle(palette.textTertiary)
                                                }
                                                .padding(.horizontal, 10)
                                                .padding(.vertical, 8)
                                                .contentShape(Rectangle())
                                            }
                                            .buttonStyle(.plain)
                                            .background(palette.cardSecondary.opacity(palette.isWarm ? 0.28 : 0.45), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                                        }
                                    }
                                    .padding(.bottom, 6)
                                }
                            }
                            .padding(.top, 4)
                            if group.key != groups.last?.key {
                                Divider().overlay(palette.border.opacity(0.7))
                            }
                        }
                    }
                }
            }
            .ihomyCardList()
        }
        .refreshable { await loadStats() }
        .task { await loadStats() }
        .sheet(item: $recordTarget) { target in
            OpsStatsRecordsSheet(kind: target.kind, name: target.name, applied: applied)
        }
    }

    private var alertText: String {
        guard let summary = alertSummary else { return "查看预警列表" }
        let open = summary.int("open") ?? 0
        return open > 0 ? "\(open) 条预警待处理" : "暂无待处理预警"
    }

    private func alertEntry(icon: String, title: String, detail: String, pending: Bool, action: @escaping () -> Void) -> some View {
        let palette = env.theme.palette
        let tint = pending ? palette.warning : palette.brand
        return Button(action: action) {
            HStack(spacing: 10) {
                Image(systemName: icon)
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(tint)
                VStack(alignment: .leading, spacing: 2) {
                    Text(title)
                        .font(.caption)
                        .foregroundStyle(palette.textSecondary)
                    Text(detail)
                        .font(.footnote.weight(.semibold))
                        .foregroundStyle(pending ? palette.warning : palette.text)
                }
                Spacer(minLength: 6)
                Image(systemName: "chevron.right")
                    .font(.caption2)
                    .foregroundStyle(palette.textTertiary)
            }
            .padding(12)
            .background(palette.card, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).strokeBorder(pending ? palette.warning.opacity(0.4) : palette.border, lineWidth: 1))
        }
        .buttonStyle(.plain)
    }

    private func metricButton(name: String, value: Int, key: String) -> some View {
        let palette = env.theme.palette
        return Button {
            recordTarget = OpsRecordTarget(kind: key, name: name)
        } label: {
            VStack(alignment: .leading, spacing: 4) {
                Text(name)
                    .font(.caption)
                    .foregroundStyle(palette.textTertiary)
                HStack(spacing: 4) {
                    Text("\(value)")
                        .font(.title3.weight(.semibold).monospacedDigit())
                        .foregroundStyle(palette.text)
                    Spacer(minLength: 0)
                    Image(systemName: "chevron.right")
                        .font(.caption2)
                        .foregroundStyle(palette.textTertiary)
                }
            }
            .padding(12)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(palette.backgroundSecondary.opacity(palette.isWarm ? 0.36 : 0.55), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).strokeBorder(palette.border.opacity(0.7), lineWidth: 1))
        }
        .buttonStyle(.plain)
    }

    private func applyFilters() {
        var next: [String: String] = [:]
        let start = draftStart.trimmingCharacters(in: .whitespacesAndNewlines)
        let end = draftEnd.trimmingCharacters(in: .whitespacesAndNewlines)
        let user = draftUser.trimmingCharacters(in: .whitespacesAndNewlines)
        let family = draftFamily.trimmingCharacters(in: .whitespacesAndNewlines)
        if !start.isEmpty { next["startDate"] = start }
        if !end.isEmpty { next["endDate"] = end }
        if !user.isEmpty { next["userId"] = user }
        if !family.isEmpty { next["familyId"] = family }
        Task { await loadStats(next) }
    }

    private func resetFilters() {
        draftStart = ""
        draftEnd = ""
        draftUser = ""
        draftFamily = ""
        Task { await loadStats([:]) }
    }

    @MainActor
    private func loadStats(_ override: [String: String]? = nil) async {
        guard !Task.isCancelled else { return }
        let params = override ?? requested
        requested = params
        failed = false
        await listRead.run {
            try await OpsAPI(env: env).get("/ops/stats", query: params)
        } apply: { value in
            stats = value
            applied = params
        } failure: { _ in
            failed = true
            stats = nil
        }
    }
}

private struct OpsStatsRecordsSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    let kind: String
    let name: String
    let applied: [String: String]

    @State private var records: [OpsJSON] = []
    @State private var total = 0
    @State private var page = 1
    @State private var listRead = OpsRead()
    private var loading: Bool { listRead.loading }
    @State private var failed = false
    private let size = 20

    private var hasOwner: Bool { !["users", "families"].contains(kind) }

    private var recordFilter: [String: String] {
        var params = applied
        if !hasOwner { params.removeValue(forKey: "userId") }
        if !hasOwner || kind == "operationLogs" { params.removeValue(forKey: "familyId") }
        return params
    }

    private var recordScope: String {
        let fields: [(String, String)] = [
            ("startDate", "开始日期"), ("endDate", "结束日期"),
            ("userId", "用户编号"), ("familyId", "家庭编号")
        ]
        return fields.compactMap { key, label in
            guard let value = recordFilter[key], !value.isEmpty else { return nil }
            return "\(label) \(value)"
        }.joined(separator: " · ")
    }

    var body: some View {
        let palette = env.theme.palette
        OpsDetailSheet(title: "\(name)明细") {
            VStack(alignment: .leading, spacing: 10) {
                Text(recordScope.isEmpty ? "全部记录" : recordScope)
                    .font(.caption)
                    .foregroundStyle(palette.textSecondary)

                if failed {
                    ErrorBanner(message: "加载失败") {
                        Task { await loadPage(page) }
                    }
                } else if loading && records.isEmpty {
                    LoadingBlock()
                } else if records.isEmpty {
                    EmptyStateView(icon: "tray", title: "当前范围内没有记录")
                } else {
                    ForEach(Array(records.enumerated()), id: \.offset) { _, row in
                        VStack(alignment: .leading, spacing: 5) {
                            if !hasOwner {
                                HStack(spacing: 6) {
                                    Text(kind == "families" ? "家庭名称" : "用户名")
                                        .font(.caption2)
                                        .foregroundStyle(palette.textTertiary)
                                    Text(row.str("name") ?? "—")
                                        .font(.footnote.weight(.semibold))
                                        .foregroundStyle(palette.text)
                                    Spacer()
                                    Text("记录编号 \(row.int("id") ?? 0)")
                                        .font(.caption2.monospacedDigit())
                                        .foregroundStyle(palette.textSecondary)
                                }
                            } else {
                                HStack(spacing: 6) {
                                    Text("记录编号")
                                        .font(.caption2)
                                        .foregroundStyle(palette.textTertiary)
                                    Text("\(row.int("id") ?? 0)")
                                        .font(.footnote.weight(.semibold).monospacedDigit())
                                        .foregroundStyle(palette.text)
                                }
                            }
                            HStack(spacing: 10) {
                                Text("创建时间 \(OpsFormat.dateTime(row.str("createdAt")))")
                                    .font(.caption)
                                    .foregroundStyle(palette.textSecondary)
                                if hasOwner {
                                    Text("用户 \(row.int("userId").map(String.init) ?? "—")")
                                        .font(.caption)
                                        .foregroundStyle(palette.textSecondary)
                                }
                                if hasOwner && kind != "operationLogs" {
                                    Text("家庭 \(row.int("familyId").map(String.init) ?? "—")")
                                        .font(.caption)
                                        .foregroundStyle(palette.textSecondary)
                                }
                            }
                        }
                        .padding(10)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(palette.backgroundSecondary.opacity(palette.isWarm ? 0.3 : 0.5), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                    }

                    if total > size {
                        OpsPaginationBar(current: page, size: size, total: total, sizes: [size]) { next, _ in
                            Task { await loadPage(next) }
                        }
                    }
                }
            }
        }
        .task { await loadPage(1) }
    }

    @MainActor
    private func loadPage(_ target: Int) async {
        guard !Task.isCancelled else { return }
        failed = false
        page = target
        var query = recordFilter
        query["kind"] = kind
        query["current"] = String(target)
        query["size"] = String(size)
        await listRead.run {
            try await OpsAPI(env: env).get("/ops/stats/records", query: query)
        } apply: { value in
            total = value.int("total") ?? 0
            records = value.arr("records")
        } failure: { _ in
            failed = true
            records = []
            total = 0
        }
    }
}
