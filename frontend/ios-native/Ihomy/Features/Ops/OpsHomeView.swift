import SwiftUI

struct OpsTracePreset: Equatable {
    let tid: String
    let date: String
    let nonce: Int
}

struct OpsHomeView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var selectedTab: String = ""
    @State private var alertSummary: OpsJSON?
    @State private var summaryRead = OpsRead()
    @State private var tracePreset: OpsTracePreset?

    private struct TabItem: Identifiable {
        let key: String
        let label: String
        let icon: String
        var id: String { key }
    }

    private struct TabGroup: Identifiable {
        let key: String
        let label: String
        let icon: String
        let items: [TabItem]
        var id: String { key }
    }

    private let catalog: [TabGroup] = [
        TabGroup(key: "monitor", label: "运行监控", icon: "waveform.path.ecg", items: [
            TabItem(key: "stats", label: "资源总览", icon: "chart.bar.doc.horizontal"),
            TabItem(key: "server", label: "服务器状态", icon: "server.rack"),
            TabItem(key: "traffic", label: "访问统计", icon: "arrow.left.arrow.right")
        ]),
        TabGroup(key: "diagnose", label: "日志与预警", icon: "ladybug", items: [
            TabItem(key: "alerts", label: "异常预警", icon: "bell.badge"),
            TabItem(key: "logs", label: "操作日志", icon: "list.bullet.rectangle"),
            TabItem(key: "trace", label: "详细日志", icon: "text.magnifyingglass"),
            TabItem(key: "review", label: "家庭审核台", icon: "checklist")
        ]),
        TabGroup(key: "services", label: "服务用量", icon: "link", items: [
            TabItem(key: "ai", label: "AI 统计", icon: "sparkles"),
            TabItem(key: "weather", label: "和风天气 API", icon: "cloud.sun")
        ]),
        TabGroup(key: "maintain", label: "维护管理", icon: "wrench.and.screwdriver", items: [
            TabItem(key: "backup", label: "备份与迁移", icon: "externaldrive.badge.timemachine"),
            TabItem(key: "oss", label: "开源组件", icon: "shippingbox"),
            TabItem(key: "kada", label: "咔哒卡带", icon: "keyboard"),
            TabItem(key: "privacy", label: "账号与家庭安全", icon: "lock.shield")
        ])
    ]

    private var isOps: Bool { env.session.isOps || env.session.user?.isOps == true }
    private var isPureOps: Bool { env.session.user?.role == "OPS" }

    private var visibleGroups: [TabGroup] {
        catalog.filter { group in isOps || group.key == "services" }
    }

    private var availableTabs: [TabItem] {
        visibleGroups.flatMap(\.items)
    }

    private var currentTab: TabItem {
        availableTabs.first(where: { $0.key == selectedTab }) ?? availableTabs.first ?? TabItem(key: "ai", label: "AI 统计", icon: "sparkles")
    }

    private var currentGroup: TabGroup? {
        visibleGroups.first(where: { group in group.items.contains(where: { $0.key == currentTab.key }) })
    }

    var body: some View {
        let palette = env.theme.palette
        VStack(spacing: 0) {
            if isPureOps {
                consoleHeader(palette)
            }
            directoryBar(palette)
            Divider().overlay(palette.border)
            content
                .frame(maxWidth: .infinity, maxHeight: .infinity)
        }
        .ihomyPageBackground(palette)
        .navigationTitle(isPureOps ? "运维" : "运维管理")
        .navigationBarTitleDisplayMode(.inline)
        .task(id: env.session.isOps) {
            guard isOps else {
                summaryRead.invalidate()
                alertSummary = nil
                return
            }
            await loadSummary()
        }
    }

    @ViewBuilder
    private var content: some View {
        switch currentTab.key {
        case "stats":
            OpsStatsView(
                isOps: isOps,
                alertSummary: alertSummary,
                onOpenAlerts: { selectedTab = "alerts" },
                onOpenReview: { selectedTab = "review" }
            )
        case "server":
            OpsServerView()
        case "traffic":
            OpsTrafficView(onNavigateTrace: navigateTrace)
        case "alerts":
            OpsAlertsView(
                summary: alertSummary,
                onNavigateTrace: navigateTrace,
                onRefreshSummary: { Task { await loadSummary() } }
            )
        case "logs":
            OpsLogsView(onNavigateTrace: navigateTrace)
        case "trace":
            OpsTraceView(preset: tracePreset)
        case "review":
            OpsReviewView()
        case "ai":
            OpsAiView()
        case "weather":
            OpsWeatherView()
        case "backup":
            OpsBackupView()
        case "oss":
            OpsOssView()
        case "kada":
            OpsKadaView()
        case "privacy":
            OpsPrivacyView()
        default:
            EmptyStateView(icon: "wrench.and.screwdriver", title: "未知页面")
        }
    }

    private func consoleHeader(_ palette: ThemePalette) -> some View {
        HStack(spacing: 10) {
            Image(systemName: "terminal")
                .foregroundStyle(palette.brand)
            Text("运维")
                .font(.headline.weight(.semibold))
                .foregroundStyle(palette.text)
            Spacer()
            Button("退出登录") {
                Task { await env.signOut() }
            }
            .font(.footnote.weight(.semibold))
            .foregroundStyle(palette.danger)
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 10)
        .background(palette.card.opacity(0.72))
    }

    private func directoryBar(_ palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            if visibleGroups.count > 1 {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 6) {
                        ForEach(visibleGroups) { group in
                            let active = group.key == currentGroup?.key
                            Button {
                                if active {
                                    if let first = group.items.first, first.key != currentTab.key {
                                        selectTab(first.key)
                                    }
                                } else if let first = group.items.first {
                                    selectTab(first.key)
                                }
                            } label: {
                                HStack(spacing: 5) {
                                    Image(systemName: group.icon).font(.caption.weight(.semibold))
                                    Text(group.label).font(.caption.weight(active ? .semibold : .regular))
                                }
                                .foregroundStyle(active ? palette.brandText : palette.textSecondary)
                                .padding(.horizontal, 11)
                                .padding(.vertical, 7)
                                .background(active ? palette.brand : palette.card.opacity(0.72), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                                .overlay(RoundedRectangle(cornerRadius: 9, style: .continuous).strokeBorder(active ? Color.clear : palette.border, lineWidth: 1))
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
            }
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 6) {
                    ForEach(currentGroup?.items ?? []) { item in
                        let active = item.key == currentTab.key
                        Button {
                            selectTab(item.key)
                        } label: {
                            HStack(spacing: 4) {
                                Image(systemName: item.icon).font(.caption2.weight(.medium))
                                Text(item.label).font(.caption.weight(active ? .semibold : .regular))
                                if item.key == "alerts", let open = alertSummary?.int("open"), open > 0 {
                                    Text("\(open)")
                                        .font(.caption2.weight(.bold))
                                        .foregroundStyle(Color.white)
                                        .padding(.horizontal, 5)
                                        .padding(.vertical, 1)
                                        .background(palette.danger, in: Capsule())
                                }
                            }
                            .foregroundStyle(active ? palette.brand : palette.textSecondary)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 6)
                            .background(active ? palette.brand.opacity(0.12) : Color.clear, in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: 8, style: .continuous).strokeBorder(active ? palette.brand.opacity(0.35) : palette.border.opacity(0.7), lineWidth: 1))
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 10)
        .background(WarmClothBackground(palette: palette))
    }

    private func selectTab(_ key: String) {
        tracePreset = nil
        if currentTab.key != key {
            selectedTab = key
        }
        if key == "alerts" {
            Task { await loadSummary() }
        }
    }

    private func navigateTrace(tid: String, date: String) {
        let trimmed = tid.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }
        let nonce = (tracePreset?.nonce ?? 0) + 1
        tracePreset = OpsTracePreset(tid: trimmed, date: date, nonce: nonce)
        selectedTab = "trace"
    }

    @MainActor
    private func loadSummary() async {
        guard isOps else { return }
        await summaryRead.run {
            try await OpsAPI(env: env).get("/ops/alerts/summary")
        } apply: { alertSummary = $0 } failure: { _ in alertSummary = nil }
    }
}
