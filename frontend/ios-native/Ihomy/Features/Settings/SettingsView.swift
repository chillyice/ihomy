import SwiftUI
import UIKit

/// 设置中心:桌面侧栏 / 手机目录 + 路由内子页,逐项对应 Web `Settings.vue` 的 14 个面板。
struct SettingsView: View {
    @Environment(AppEnvironment.self) private var env

    private let initialTab: String?
    @State private var selected: SettingsPanelID?
    @State private var requestedAnchor: String?
    @State private var returnPanel: SettingsPanelID?

    init(initialTab: String? = nil) {
        self.initialTab = initialTab
        _selected = State(initialValue: SettingsPanelID.resolve(initialTab))
        _requestedAnchor = State(initialValue: SettingsPanelID.anchor(initialTab))
    }
    @State private var family: FamilyInfo?
    @State private var familyLoading = false
    @State private var showLogoutConfirm = false

    private var isMobile: Bool { env.layout.isMobileLayout }
    private var isOwner: Bool { env.session.user?.role == "OWNER" }

    private func hasPerm(_ code: String) -> Bool {
        if isOwner { return true }
        return env.session.user?.permissions?.contains(code) ?? false
    }

    private var panels: [SettingsPanelID] {
        SettingsPanelID.allCases.filter { panel in
            guard let perm = panel.requiredPermission else { return true }
            return hasPerm(perm)
        }
    }

    private func panels(in group: SettingsPanelGroup) -> [SettingsPanelID] {
        panels.filter { $0.group == group }
    }

    private var activePanel: SettingsPanelID? {
        if let selected, panels.contains(selected) { return selected }
        return isMobile ? nil : .profile
    }

    private func openPanel(_ panel: SettingsPanelID?, rememberOrigin: Bool = false) {
        returnPanel = rememberOrigin ? activePanel : nil
        requestedAnchor = nil
        selected = panel
    }

    var body: some View {
        let palette = env.theme.palette
        Group {
            if isMobile {
                mobileBody(palette: palette)
            } else {
                desktopBody(palette: palette)
            }
        }
        .ihomyPageBackground(palette)
        .navigationTitle("设置")
        .navigationBarTitleDisplayMode(.inline)
        .id(env.session.familyScopeKey)
        .onChange(of: initialTab) { _, value in
            openPanel(SettingsPanelID.resolve(value))
            requestedAnchor = SettingsPanelID.anchor(value)
        }
        .task(id: env.session.familyScopeKey) {
            family = nil
            showLogoutConfirm = false
            await loadFamily()
        }
        .refreshable { await loadFamily() }
        .confirmationDialog("确定退出登录吗?", isPresented: $showLogoutConfirm, titleVisibility: .visible) {
            Button("退出登录", role: .destructive) {
                Task { await env.signOut() }
            }
            Button("取消", role: .cancel) {}
        }
    }

    // MARK: - 手机布局

    @ViewBuilder
    private func mobileBody(palette: ThemePalette) -> some View {
        if let panel = activePanel {
            panelScroll {
                LazyVStack(alignment: .leading, spacing: 12) {
                    SettingsPanelBar(title: panel.title) {
                        withAnimation(.easeOut(duration: 0.18)) { openPanel(returnPanel) }
                    }
                    panelContent(panel)
                }
                .padding(.horizontal, 14)
                .padding(.top, 10)
                .padding(.bottom, 32)
                .frame(maxWidth: 760)
                .frame(maxWidth: .infinity)
            }
        } else {
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 22) {
                    SettingsDirectoryView(
                        family: family,
                        loading: familyLoading,
                        panels: panels,
                        isMobile: true,
                        onOpen: { panel in
                            withAnimation(.easeOut(duration: 0.18)) { openPanel(panel) }
                        },
                        onOpenFamilySettings: { openPanel(.family) }
                    )
                    logoutCard(palette: palette)
                }
                .padding(.horizontal, 14)
                .padding(.top, 10)
                .padding(.bottom, 32)
                .frame(maxWidth: 760)
                .frame(maxWidth: .infinity)
            }
        }
    }

    // MARK: - 桌面布局

    private func desktopBody(palette: ThemePalette) -> some View {
        HStack(alignment: .top, spacing: 16) {
            ScrollView {
                VStack(alignment: .leading, spacing: 2) {
                    ForEach(SettingsPanelGroup.allCases, id: \.self) { group in
                        let items = panels(in: group)
                        if !items.isEmpty {
                            if group != SettingsPanelGroup.allCases.first {
                                Rectangle()
                                    .fill(palette.line)
                                    .frame(height: 1)
                                    .padding(.horizontal, 8)
                                    .padding(.vertical, 8)
                            }
                            Text(group.title)
                                .font(.system(size: 11, weight: .semibold))
                                .foregroundStyle(palette.textTertiary)
                                .padding(.horizontal, 10)
                                .padding(.top, 6)
                                .padding(.bottom, 4)
                            ForEach(items) { panel in
                                sidebarItem(panel, palette: palette)
                            }
                        }
                    }
                    Rectangle().fill(palette.line).frame(height: 1).padding(.horizontal, 8).padding(.vertical, 8)
                    Button {
                        showLogoutConfirm = true
                    } label: {
                        HStack(spacing: 8) {
                            Image(systemName: "rectangle.portrait.and.arrow.right")
                                .font(.system(size: 13, weight: .medium))
                                .frame(width: 26, height: 26)
                            Text("退出登录")
                                .font(.system(size: 13))
                            Spacer()
                        }
                        .foregroundStyle(palette.danger)
                        .padding(.horizontal, 10)
                        .frame(height: 40)
                    }
                    .buttonStyle(.plain)
                }
                .padding(8)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(palette.card, in: RoundedRectangle(cornerRadius: palette.isWarm ? 16 : 18, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: palette.isWarm ? 16 : 18, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
                .warmShadow(palette)
            }
            .frame(width: 190)
            .frame(maxHeight: .infinity, alignment: .top)

            panelScroll {
                LazyVStack(alignment: .leading, spacing: 16) {
                    if let panel = activePanel {
                        panelContent(panel)
                    } else {
                        SettingsDirectoryView(
                            family: family,
                            loading: familyLoading,
                            panels: panels,
                            isMobile: false,
                            onOpen: { openPanel($0) },
                            onOpenFamilySettings: { openPanel(.family) }
                        )
                    }
                }
                .padding(.horizontal, 4)
                .padding(.top, 6)
                .padding(.bottom, 36)
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .frame(maxWidth: .infinity)
        }
        .padding(.leading, 20)
        .padding(.trailing, 24)
        .padding(.top, 12)
        .frame(maxWidth: 1120)
        .frame(maxWidth: .infinity)
    }

    private func sidebarItem(_ panel: SettingsPanelID, palette: ThemePalette) -> some View {
        let active = activePanel == panel
        return Button {
            openPanel(panel)
        } label: {
            HStack(spacing: 8) {
                ZStack {
                    RoundedRectangle(cornerRadius: 8, style: .continuous)
                        .fill((active ? palette.brand : palette.textSecondary).opacity(active ? 0.16 : 0.08))
                    Image(systemName: panel.icon)
                        .font(.system(size: 13, weight: .medium))
                        .foregroundStyle(active ? palette.brand : palette.textSecondary)
                }
                .frame(width: 26, height: 26)
                Text(panel.title)
                    .font(.system(size: 13, weight: active ? .semibold : .regular))
                    .foregroundStyle(active ? palette.brand : palette.text)
                    .lineLimit(1)
                Spacer(minLength: 0)
            }
            .padding(.horizontal, 10)
            .frame(height: 40)
            .background(active ? palette.brand.opacity(0.1) : Color.clear, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    private func panelScroll<Content: View>(@ViewBuilder content: @escaping () -> Content) -> some View {
        ScrollViewReader { reader in
            ScrollView { content() }
                .id(activePanel)
                .task(id: requestedAnchor) {
                    guard let anchor = requestedAnchor,
                          SettingsPanelID.resolve(anchor) == activePanel else { return }
                    await Task.yield()
                    guard !Task.isCancelled else { return }
                    reader.scrollTo(anchor, anchor: .top)
                }
        }
    }

    // MARK: - 面板内容

    @ViewBuilder
    private func panelContent(_ panel: SettingsPanelID) -> some View {
        switch panel {
        case .profile:
            SettingsProfilePanel(onOpenPrivacy: { openPanel(.privacy, rememberOrigin: true) })
        case .privacy:
            StoreAccountContent()
        case .health:
            SettingsHealthPanel()
        case .family:
            SettingsFamilyPanel()
        case .pointsRule:
            SettingsPointsRulePanel()
        case .ai:
            SettingsAiPanel()
        case .backup:
            SettingsBackupPanel()
        case .content:
            SettingsContentPanel()
        case .media:
            SettingsMediaPanel()
        case .storage:
            SettingsStoragePanel()
        case .appearance:
            SettingsAppearancePanel()
        case .features:
            SettingsFeaturesPanel()
        case .capabilities:
            SettingsDevicePanel(onOpenHealth: { openPanel(.health, rememberOrigin: true) })
        case .client:
            SettingsClientPanel()
        }
    }

    private func logoutCard(palette: ThemePalette) -> some View {
        Button {
            showLogoutConfirm = true
        } label: {
            HStack(spacing: 10) {
                Image(systemName: "rectangle.portrait.and.arrow.right")
                Text("退出登录")
                    .font(.system(size: 14, weight: .semibold))
            }
            .foregroundStyle(palette.danger)
            .frame(maxWidth: .infinity)
            .padding(.vertical, 13)
            .background(palette.card, in: RoundedRectangle(cornerRadius: palette.isWarm ? 14 : 16, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: palette.isWarm ? 14 : 16, style: .continuous).strokeBorder(palette.danger.opacity(0.25), lineWidth: 1))
        }
        .buttonStyle(.plain)
    }

    private func loadFamily() async {
        guard env.session.state == .authenticated else { return }
        let scope = env.session.familyScopeKey
        familyLoading = true
        let result: FamilyInfo? = try? await env.api.get("/family")
        guard !Task.isCancelled, env.session.familyScopeKey == scope else { return }
        familyLoading = false
        if let result { family = result }
    }
}

// MARK: - 面板/分组定义

enum SettingsPanelGroup: CaseIterable, Hashable {
    case account
    case family
    case content
    case device

    var title: String {
        switch self {
        case .account: return "账号"
        case .family: return "家庭"
        case .content: return "内容与媒体"
        case .device: return "外观与设备"
        }
    }
}

enum SettingsPanelID: String, CaseIterable, Identifiable, Hashable {
    case profile
    case health
    case privacy
    case family
    case pointsRule
    case ai
    case backup
    case content
    case media
    case storage
    case appearance
    case features
    case capabilities
    case client

    var id: String { rawValue }

    private static let aliases: [String: SettingsPanelID] = [
        "daily": .content, "weather": .content, "theme": .appearance,
        "light": .appearance, "display": .appearance, "screensaver": .appearance,
    ]

    static func resolve(_ tab: String?) -> SettingsPanelID? {
        guard let tab else { return nil }
        return aliases[tab] ?? SettingsPanelID(rawValue: tab)
    }

    static func anchor(_ tab: String?) -> String? {
        guard let tab, aliases[tab] != nil else { return nil }
        return tab
    }

    var title: String {
        switch self {
        case .profile: return "个人资料"
        case .privacy: return "账号与家庭安全"
        case .health: return "健康数据"
        case .family: return "家庭设置"
        case .pointsRule: return "积分规则"
        case .ai: return "AI 配置"
        case .backup: return "数据导出"
        case .content: return "首页内容"
        case .media: return "放映厅"
        case .storage: return "存储管理"
        case .appearance: return "外观与显示"
        case .features: return "功能开关"
        case .capabilities: return "权限与设备"
        case .client: return "手机客户端"
        }
    }

    var icon: String {
        switch self {
        case .profile: return "person.crop.circle"
        case .privacy: return "hand.raised"
        case .health: return "heart.text.square"
        case .family: return "house"
        case .pointsRule: return "star.circle"
        case .ai: return "sparkles"
        case .backup: return "square.and.arrow.up.on.square"
        case .content: return "rectangle.grid.2x2"
        case .media: return "play.rectangle"
        case .storage: return "externaldrive"
        case .appearance: return "paintbrush"
        case .features: return "switch.2"
        case .capabilities: return "checkmark.shield"
        case .client: return "iphone"
        }
    }

    var group: SettingsPanelGroup {
        switch self {
        case .profile, .health, .privacy: return .account
        case .family, .pointsRule, .ai, .backup: return .family
        case .content, .media, .storage: return .content
        case .appearance, .features, .capabilities, .client: return .device
        }
    }

    var requiredPermission: String? {
        switch self {
        case .pointsRule: return "points:manage"
        case .ai, .backup: return "family:manage"
        default: return nil
        }
    }

    var directorySummary: String {
        switch self {
        case .profile: return "昵称、头像、身份标签与登录密码"
        case .privacy: return "查看隐私协议、管理监护授权与个人数据"
        case .health: return "隐私与数据"
        case .family: return "家庭信息、亲友圈与分享管理"
        case .pointsRule: return "各功能积分开关与分值"
        case .ai: return "模型池与功能绑定"
        case .backup: return "导出家庭数据迁移包"
        case .content: return "每日内容、画面布局与天气"
        case .media: return "我的播放档案与媒体服务器"
        case .storage: return "存储设备与文件浏览"
        case .appearance: return "主题、光影、屏保与显示模式"
        case .features: return "按成员控制首页与模块开关"
        case .capabilities: return "系统权限与原生能力状态"
        case .client: return "更新、提醒、应用锁与缓存"
        }
    }
}

// MARK: - 目录(手机列表 / 桌面概览)

struct SettingsDirectoryView: View {
    @Environment(AppEnvironment.self) private var env
    let family: FamilyInfo?
    let loading: Bool
    let panels: [SettingsPanelID]
    let isMobile: Bool
    let onOpen: (SettingsPanelID) -> Void
    let onOpenFamilySettings: () -> Void

    private func panels(in group: SettingsPanelGroup) -> [SettingsPanelID] {
        panels.filter { $0.group == group }
    }

    var body: some View {
        let palette = env.theme.palette
        let orderedGroups: [SettingsPanelGroup] = isMobile
            ? [.family, .account, .content, .device]
            : [.account, .family, .content, .device]
        VStack(alignment: .leading, spacing: 22) {
            ForEach(orderedGroups, id: \.self) { group in
                let items = panels(in: group)
                if !items.isEmpty {
                    VStack(alignment: .leading, spacing: 10) {
                        HStack(spacing: 8) {
                            Text(group.title)
                                .font(.system(size: 13, weight: .semibold))
                                .foregroundStyle(palette.textSecondary)
                            Rectangle()
                                .fill(palette.line)
                                .frame(height: 1)
                        }
                        if group == .family {
                            familyEntries(items, palette: palette)
                        } else if group == .account {
                            accountEntries(items, palette: palette)
                        } else {
                            VStack(spacing: 0) {
                                ForEach(Array(items.enumerated()), id: \.element) { index, item in
                                    directoryRow(item, palette: palette)
                                    if index < items.count - 1 {
                                        Rectangle().fill(palette.line).frame(height: 1).padding(.leading, 48)
                                    }
                                }
                            }
                            .background(palette.card, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
                            .warmPaperSurfaceIfWarm(palette)
                        }
                    }
                }
            }
        }
    }

    @ViewBuilder
    private func familyEntries(_ items: [SettingsPanelID], palette: ThemePalette) -> some View {
        VStack(spacing: 8) {
            familyCoverCard(palette: palette)
            let otherItems = items.filter { $0 != .family }
            if !otherItems.isEmpty {
                HStack(spacing: 8) {
                    ForEach(otherItems) { item in
                        Button {
                            onOpen(item)
                        } label: {
                            VStack(spacing: 6) {
                                Image(systemName: item.icon)
                                    .font(.system(size: 20, weight: .medium))
                                    .foregroundStyle(palette.brand)
                                Text(item.title)
                                    .font(.system(size: 13, weight: .medium))
                                    .foregroundStyle(palette.text)
                                    .lineLimit(1)
                            }
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 12)
                            .background(palette.card, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
        }
    }

    private func familyCoverCard(palette: ThemePalette) -> some View {
        Button {
            onOpenFamilySettings()
        } label: {
            HStack(spacing: 12) {
                VStack(alignment: .leading, spacing: 4) {
                    Text(family?.name?.isEmpty == false ? (family?.name ?? "我的家庭") : (loading ? "加载中…" : "我的家庭"))
                        .font(.system(size: 21, weight: .bold))
                        .foregroundStyle(palette.text)
                        .lineLimit(1)
                        .minimumScaleFactor(0.75)
                    if let description = family?.description, !description.isEmpty {
                        Text(description)
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textSecondary)
                            .lineLimit(1)
                    }
                    Text("家庭设置 →")
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundStyle(palette.leafInk)
                        .padding(.top, 2)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                coverArt(palette: palette)
            }
            .padding(14)
            .frame(minHeight: 106)
            .background {
                ZStack {
                    palette.card
                    if palette.isWarm {
                        palette.green.opacity(0.22)
                        Image("AlbumBookcloth")
                            .resizable(resizingMode: .tile)
                            .blendMode(.softLight)
                        LinearGradient(colors: [palette.green.opacity(0.15), .clear], startPoint: .leading, endPoint: .trailing)
                    }
                }
            }
            .clipShape(RoundedRectangle(cornerRadius: palette.isWarm ? 16 : 18, style: .continuous))
            .overlay(alignment: .leading) {
                Rectangle()
                    .fill(palette.green.opacity(0.55))
                    .frame(width: 7)
            }
            .overlay(RoundedRectangle(cornerRadius: palette.isWarm ? 16 : 18, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
            .warmShadow(palette)
        }
        .buttonStyle(.plain)
    }

    private func coverArt(palette: ThemePalette) -> some View {
        ZStack {
            Circle().fill(palette.card.opacity(0.9))
            if let cover = family?.coverImage, !cover.isEmpty {
                RemoteImage(path: cover, contentMode: .fill)
                    .frame(width: 72, height: 72)
                    .clipShape(Circle())
            } else {
                Text(String((family?.name?.prefix(1)).map(String.init) ?? "家"))
                    .font(.system(size: 26, weight: .bold))
                    .foregroundStyle(palette.brand)
            }
        }
        .frame(width: 72, height: 72)
        .overlay(Circle().strokeBorder(palette.border, lineWidth: 1))
    }

    @ViewBuilder
    private func accountEntries(_ items: [SettingsPanelID], palette: ThemePalette) -> some View {
        let primary = items.filter { $0 != .privacy }
        let privacy = items.filter { $0 == .privacy }
        VStack(spacing: 8) {
            if !primary.isEmpty {
                LazyVGrid(columns: [GridItem(.flexible(), spacing: 8), GridItem(.flexible(), spacing: 8)], spacing: 8) {
                    ForEach(primary) { item in
                        Button {
                            onOpen(item)
                        } label: {
                            HStack(alignment: .top, spacing: 8) {
                                VStack(alignment: .leading, spacing: 4) {
                                    Image(systemName: item.icon)
                                        .font(.system(size: 18, weight: .medium))
                                        .foregroundStyle(palette.brand)
                                    Text(item.title)
                                        .font(.system(size: 13, weight: .semibold))
                                        .foregroundStyle(palette.text)
                                    Text(item == .profile ? (env.session.user?.displayName ?? item.directorySummary) : item.directorySummary)
                                        .font(.system(size: 11))
                                        .foregroundStyle(palette.textTertiary)
                                        .lineLimit(2)
                                        .multilineTextAlignment(.leading)
                                }
                                Spacer(minLength: 0)
                                Image(systemName: "chevron.right")
                                    .font(.system(size: 10, weight: .semibold))
                                    .foregroundStyle(palette.textTertiary)
                            }
                            .padding(12)
                            .frame(maxWidth: .infinity, minHeight: 92, alignment: .topLeading)
                            .background(palette.card, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
            ForEach(privacy) { item in
                Button {
                    onOpen(item)
                } label: {
                    directoryRow(item, palette: palette)
                        .background(palette.card, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                        .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
                }
                .buttonStyle(.plain)
            }
        }
    }

    private func directoryRow(_ item: SettingsPanelID, palette: ThemePalette) -> some View {
        HStack(spacing: 12) {
            ZStack {
                RoundedRectangle(cornerRadius: 10, style: .continuous)
                    .fill(palette.brand.opacity(0.1))
                Image(systemName: item.icon)
                    .font(.system(size: 15, weight: .medium))
                    .foregroundStyle(palette.brand)
            }
            .frame(width: 32, height: 32)
            VStack(alignment: .leading, spacing: 2) {
                Text(item.title)
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundStyle(palette.text)
                Text(item.directorySummary)
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textTertiary)
                    .lineLimit(1)
            }
            Spacer(minLength: 8)
            Image(systemName: "chevron.right")
                .font(.system(size: 11, weight: .semibold))
                .foregroundStyle(palette.textTertiary)
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 11)
        .contentShape(Rectangle())
    }
}

private extension View {
    @ViewBuilder
    func warmPaperSurfaceIfWarm(_ palette: ThemePalette) -> some View {
        if palette.isWarm {
            self.background(WarmPaperSurfaceBackground(palette: palette).clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous)))
        } else {
            self
        }
    }
}
