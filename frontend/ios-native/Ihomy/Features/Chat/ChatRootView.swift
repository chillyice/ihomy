import SwiftUI

private enum ChatRailTarget {
    case home
    case peer
    case room
    case assistant
}

/// 聊天页(对应 Web `views/chat/Chat.vue`):
/// 桌面/横屏为「联系人 rail + 会话面板」双栏;手机竖屏先显示整页联系人,选中后进入单会话。
struct ChatRootView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.mobileChatRouteLocked) private var mobileChatRouteLocked
    @Environment(ChatStore.self) private var store
    private let compactOverlay: Bool
    @AppStorage("ihomy:float:chat") private var dockEnabled = true
    @State private var assistant = AssistantStore()
    @State private var assistantSelected = false
    @State private var mobileConversationOpen = false
    @State private var pendingCard: ChatPendingCard?
    @State private var railOpen: Bool
    @State private var railWidth: CGFloat
    @State private var railDragStart: CGFloat?

    init(compactOverlay: Bool = false) {
        self.compactOverlay = compactOverlay
        let defaults = UserDefaults.standard
        let open = defaults.string(forKey: "ihomy:chat:rail:v1") ?? "1"
        _railOpen = State(initialValue: open != "0")
        let saved = defaults.double(forKey: "ihomy:chat:rail:w:v1")
        _railWidth = State(initialValue: saved > 0 ? CGFloat(saved) : 0)
    }

    var body: some View {
        GeometryReader { geo in
            let palette = env.theme.palette
            let locked = mobileChatRouteLocked && env.layout.isMobileLayout
            let portrait = compactOverlay || (env.layout.isMobileLayout && !env.layout.isLandscape)
            let defaultRail: CGFloat = env.layout.isMobileLayout ? 132 : 168
            let rawRail = railWidth > 0 ? railWidth : defaultRail
            let maxRail = max(40, min(280, geo.size.width - 200))
            let effectiveRail = min(max(40, rawRail), maxRail)

            VStack(spacing: 0) {
                if !portrait {
                    desktopTitleBar(palette: palette)
                }
                if portrait && !mobileConversationOpen {
                    if !compactOverlay && !dockEnabled {
                        Button("显示聊天浮窗") { dockEnabled = true }
                            .font(.subheadline)
                            .foregroundStyle(palette.brand)
                            .frame(minHeight: 44)
                    }
                    ChatContactRailView(
                        store: store,
                        assistantSelected: assistantSelected,
                        assistantEligible: assistant.eligible,
                        assistantPending: assistant.pending,
                        narrow: false,
                        fill: true
                    ) { target in
                        handleRailPick(target)
                    }
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                } else if portrait {
                    chatPanel(singlePane: true, palette: palette)
                } else {
                    HStack(spacing: 0) {
                        if railOpen {
                            ChatContactRailView(
                                store: store,
                                assistantSelected: assistantSelected,
                                assistantEligible: assistant.eligible,
                                assistantPending: assistant.pending,
                                narrow: effectiveRail < 104,
                                fill: false
                            ) { target in
                                handleRailPick(target)
                            }
                            .frame(width: effectiveRail)
                            railResizer(effectiveRail: effectiveRail, maxRail: maxRail)
                        }
                        chatPanel(singlePane: false, palette: palette)
                            .frame(maxWidth: .infinity)
                    }
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background { chatBoxBackground(palette: palette) }
            .clipShape(
                RoundedRectangle(cornerRadius: locked ? 0 : (palette.isWarm ? 12 : 20), style: .continuous)
            )
            .overlay(
                RoundedRectangle(cornerRadius: locked ? 0 : (palette.isWarm ? 12 : 20), style: .continuous)
                    .strokeBorder(palette.border.opacity(locked ? 0 : 1), lineWidth: 1)
            )
            .modifier(ChatBoxShadowModifier(palette: palette, enabled: !locked))
            .padding(.horizontal, locked ? 0 : 8)
            .padding(.vertical, locked ? 0 : 8)
            .frame(maxWidth: locked ? .infinity : 1320)
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .center)
            .ihomyPageBackground(palette)
        }
        .task {
            let portrait = compactOverlay || (env.layout.isMobileLayout && !env.layout.isLandscape)
            store.setPageActive(!portrait)
            assistant.configure(env: env)
            Task { await assistant.refreshPending() }
            openTarget(env.router.pendingChatTarget)
        }
        .onChange(of: env.router.pendingChatTarget) { _, target in
            openTarget(target)
        }
        .onChange(of: env.session.sessionGeneration) { _, _ in pendingCard = nil }
        .onChange(of: store.activePeer) { _, newValue in
            if newValue != nil, mobileConversationOpen, compactOverlay || env.layout.isMobileLayout {
                store.setPageActive(true)
            }
        }
        .onChange(of: store.activeRoomId) { _, newValue in
            if newValue != nil, mobileConversationOpen, compactOverlay || env.layout.isMobileLayout {
                store.setPageActive(true)
            }
        }
        .onChange(of: env.layout.isMobileLayout) { _, _ in syncPageActive() }
        .onChange(of: env.layout.isLandscape) { _, _ in syncPageActive() }
        .onDisappear {
            assistant.leave()
            store.setPageActive(false)
        }
    }

    // MARK: 交互

    private func openTarget(_ target: String?) {
        guard let target else { return }
        if target == "assistant" {
            env.router.pendingChatTarget = nil
            openAssistant()
        } else if let card = ChatShareDraft.take(target, env: env) {
            env.router.pendingChatTarget = nil
            leaveAssistantIfNeeded()
            store.closeDM()
            mobileConversationOpen = true
            pendingCard = card
            store.setPageActive(true)
            env.showMobileToast("已加入草稿，请确认会话后发送", style: .success)
        }
    }

    private func handleRailPick(_ target: ChatRailTarget) {
        if target == .assistant {
            openAssistant()
            return
        }
        leaveAssistantIfNeeded()
        if compactOverlay || env.layout.isMobileLayout {
            mobileConversationOpen = true
            if target == .home {
                store.setPageActive(true)
            }
        } else {
            syncPageActive()
        }
    }

    /// 切换 AI 助手会话:对齐 Web `chatStore.openAssistant()`(清私聊/房间选择、隐藏联系人页)。
    private func openAssistant() {
        guard assistant.eligible else { return }
        store.closeDM()
        assistantSelected = true
        if compactOverlay || env.layout.isMobileLayout { mobileConversationOpen = true }
        store.setPageActive(false)
    }

    private func leaveAssistantIfNeeded() {
        guard assistantSelected else { return }
        assistantSelected = false
        assistant.leave()
        Task { await assistant.refreshPending() }
    }

    private func syncPageActive() {
        if assistantSelected {
            store.setPageActive(false)
            return
        }
        let portrait = compactOverlay || (env.layout.isMobileLayout && !env.layout.isLandscape)
        store.setPageActive(!portrait || mobileConversationOpen)
    }

    private func backToContacts() {
        leaveAssistantIfNeeded()
        mobileConversationOpen = false
        store.setPageActive(false)
    }

    private func toggleRail() {
        railOpen.toggle()
        UserDefaults.standard.set(railOpen ? "1" : "0", forKey: "ihomy:chat:rail:v1")
    }

    // MARK: 双栏标题(Web `.chat-title`)

    @ViewBuilder
    private func desktopTitleBar(palette: ThemePalette) -> some View {
        HStack(spacing: 8) {
            Image(systemName: "envelope.open")
                .font(.system(size: 19, weight: .medium))
                .foregroundStyle(palette.text)
            Text("聊天室")
                .font(.system(size: 16, weight: .bold))
                .foregroundStyle(palette.text)
            Text("在线成员实时接收")
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
                .lineLimit(1)
            Spacer(minLength: 0)
            Button { dockEnabled.toggle() } label: {
                Image(systemName: dockEnabled ? "bubble.left.fill" : "bubble.left")
                    .foregroundStyle(dockEnabled ? palette.brand : palette.textSecondary)
                    .frame(width: 44, height: 44)
            }.accessibilityLabel(dockEnabled ? "关闭聊天浮窗" : "显示聊天浮窗")
        }
        .padding(.horizontal, 16)
        .frame(minHeight: 48)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background {
            if palette.isWarm {
                WarmClothBackground(palette: palette)
            } else {
                palette.card
            }
        }
        .overlay(alignment: .bottom) {
            Rectangle()
                .fill(palette.isWarm ? palette.line : palette.border)
                .frame(height: 1)
        }
    }

    // MARK: 会话面板

    @ViewBuilder
    private func chatPanel(singlePane: Bool, palette: ThemePalette) -> some View {
        VStack(spacing: 0) {
            chatHeader(singlePane: singlePane, palette: palette)
            Rectangle()
                .fill(palette.isWarm ? palette.line : palette.border)
                .frame(height: 1)
            if assistantSelected {
                AssistantConversationView(store: assistant)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else {
                ChatMessageListView(store: store)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                Rectangle()
                    .fill(palette.isWarm ? palette.line : palette.border)
                    .frame(height: 1)
                    ChatComposerView(store: store, pendingCard: $pendingCard)
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }

    @ViewBuilder
    private func chatHeader(singlePane: Bool, palette: ThemePalette) -> some View {
        let hasTarget = !assistantSelected && (store.activePeer != nil || store.activeRoomId != nil)
        HStack(spacing: 8) {
            if singlePane {
                Button {
                    backToContacts()
                } label: {
                    HStack(spacing: 2) {
                        Image(systemName: "chevron.left")
                            .font(.system(size: 12, weight: .semibold))
                        Text("联系人")
                            .font(.system(size: 13, weight: .medium))
                    }
                    .foregroundStyle(palette.brand)
                }
                .buttonStyle(.plain)
            } else {
                Button {
                    toggleRail()
                } label: {
                    Image(systemName: railOpen ? "sidebar.left" : "rectangle.split.2x1")
                        .font(.system(size: 15, weight: .medium))
                        .foregroundStyle(railOpen ? palette.brand : palette.textSecondary)
                        .frame(width: 28, height: 28)
                }
                .buttonStyle(.plain)
                .accessibilityLabel(railOpen ? "收起联系人" : "展开联系人")
            }

            Text(assistantSelected ? "AI 助手" : store.conversationTitle)
                .font(.system(size: 15, weight: .semibold))
                .foregroundStyle(palette.text)
                .lineLimit(1)
                .truncationMode(.tail)
                .layoutPriority(1)

            Spacer(minLength: 4)

            if hasTarget {
                Button {
                    leaveAssistantIfNeeded()
                    Task { await store.selectHome() }
                } label: {
                    if singlePane {
                        Image(systemName: "house.fill")
                            .font(.system(size: 13, weight: .medium))
                    } else {
                        Text("回家庭房")
                    }
                }
                .modifier(ChatHeaderButtonModifier(palette: palette, compact: true))
                .accessibilityLabel("回家庭房")
            }

            connectionChip(palette: palette)
        }
        .padding(.horizontal, 12)
        .frame(minHeight: 46)
        .background {
            if palette.isWarm {
                WarmPaperSurfaceBackground(palette: palette)
            } else {
                palette.card
            }
        }
    }

    @ViewBuilder
    private func connectionChip(palette: ThemePalette) -> some View {
        let color: Color
        let label: String
        if assistantSelected {
            let ready = assistant.status?.isAvailable == true
            color = ready ? palette.green : palette.danger
            label = ready ? "已就绪" : "暂不可用"
        } else {
            switch store.socketStatus {
            case .open:
                color = palette.green
                label = "已连接"
            case .connecting, .idle:
                color = palette.warning
                label = "连接中..."
            case .closed:
                color = palette.danger
                label = "连接断开，正在重连"
            }
        }
        return HStack(spacing: 4) {
            Circle()
                .fill(color)
                .frame(width: 7, height: 7)
            Text(label)
                .font(.system(size: 11))
                .foregroundStyle(palette.textSecondary)
                .lineLimit(1)
        }
        .fixedSize(horizontal: true, vertical: false)
    }

    // MARK: 布局与外观

    private func railResizer(effectiveRail: CGFloat, maxRail: CGFloat) -> some View {
        ZStack {
            Color.clear
            Rectangle()
                .fill(env.theme.palette.isWarm ? env.theme.palette.line : env.theme.palette.border)
                .frame(width: 1)
        }
        .frame(width: 10)
        .contentShape(Rectangle())
        .gesture(
            DragGesture(minimumDistance: 1, coordinateSpace: .global)
                .onChanged { value in
                    if railDragStart == nil { railDragStart = effectiveRail }
                    let next = (railDragStart ?? effectiveRail) + value.translation.width
                    railWidth = min(max(40, next), maxRail)
                }
                .onEnded { _ in
                    railDragStart = nil
                    let saved = min(max(40, railWidth), maxRail)
                    railWidth = saved
                    UserDefaults.standard.set(Double(saved), forKey: "ihomy:chat:rail:w:v1")
                }
        )
        .accessibilityLabel("调整联系人栏宽度")
    }

    @ViewBuilder
    private func chatBoxBackground(palette: ThemePalette) -> some View {
        if palette.isWarm {
            WarmPaperSurfaceBackground(palette: palette)
        } else {
            palette.card
        }
    }
}

/// 会话头按钮:暖居走 `.gc-btn.sm`,其他主题保持轻描边。
private struct ChatHeaderButtonModifier: ViewModifier {
    let palette: ThemePalette
    var compact: Bool = true

    func body(content: Content) -> some View {
        if palette.isWarm {
            content.buttonStyle(WarmGhostButtonStyle(palette: palette, compact: compact))
        } else {
            content
                .font(.system(size: 12, weight: .medium))
                .foregroundStyle(palette.textSecondary)
                .padding(.horizontal, 9)
                .padding(.vertical, 5)
                .background(palette.backgroundSecondary, in: Capsule())
                .overlay(Capsule().strokeBorder(palette.border, lineWidth: 1))
                .buttonStyle(.plain)
        }
    }
}

private struct ChatBoxShadowModifier: ViewModifier {
    let palette: ThemePalette
    var enabled: Bool = true

    func body(content: Content) -> some View {
        if enabled && palette.isWarm {
            content.warmShadow(palette)
        } else {
            content
        }
    }
}

// MARK: - 联系人 rail

/// 对应 Web `components/chat/ChatContactRail.vue`。
/// `fill` 为手机竖屏整页联系人模式;`narrow`(宽度 < 104)只显示头像与红点。
private struct ChatContactRailView: View {
    @Environment(AppEnvironment.self) private var env
    let store: ChatStore
    let assistantSelected: Bool
    let assistantEligible: Bool
    let assistantPending: Int
    let narrow: Bool
    let fill: Bool
    let onPick: (ChatRailTarget) -> Void

    var body: some View {
        let palette = env.theme.palette
        ScrollView(showsIndicators: false) {
            LazyVStack(alignment: .leading, spacing: 2) {
                if store.contactsLoading && store.ownMembers.isEmpty && store.circles.isEmpty {
                    LoadingBlock()
                }
                if assistantEligible {
                    ChatRailRow(
                        title: "AI 助手",
                        badge: assistantPending,
                        active: assistantSelected,
                        narrow: narrow,
                        fill: fill
                    ) {
                        onPick(.assistant)
                    } leading: {
                        ZStack {
                            Circle()
                                .fill(palette.brand.opacity(0.14))
                                .frame(width: fill ? 36 : 24, height: fill ? 36 : 24)
                            Image(systemName: "sparkles")
                                .font(.system(size: fill ? 15 : 11, weight: .semibold))
                                .foregroundStyle(palette.brand)
                        }
                    }
                }
                ownSection(palette: palette)
                ForEach(store.circles) { circle in
                    circleSection(circle, palette: palette)
                }
            }
            .padding(.horizontal, fill ? 8 : 0)
            .padding(.vertical, 10)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background {
            if fill {
                Color.clear
            } else if palette.isWarm {
                WarmClothBackground(palette: palette)
            } else {
                palette.backgroundSecondary.opacity(0.35)
            }
        }
        .overlay(alignment: .trailing) {
            if !fill {
                Rectangle()
                    .fill(palette.isWarm ? palette.line : palette.border)
                    .frame(width: 1)
            }
        }
    }

    @ViewBuilder
    private func ownSection(palette: ThemePalette) -> some View {
        if !narrow {
            groupLabel(store.ownFamilyName.isEmpty ? "家庭" : store.ownFamilyName, palette: palette)
        }
        ChatRailRow(
            title: store.ownFamilyName.isEmpty ? "家庭" : store.ownFamilyName,
            badge: store.unread,
            active: !assistantSelected && store.activePeer == nil && store.activeRoomId == nil,
            narrow: narrow,
            fill: fill
        ) {
            onPick(.home)
            Task { await store.selectHome() }
        } leading: {
            ChatFamilyCoverView(path: store.ownFamilyCover, size: fill ? 36 : 24)
        }
        if store.ownMembers.isEmpty {
            if !store.contactsLoading {
                emptyHint("暂无成员", palette: palette)
            }
        } else {
            ForEach(store.ownMembers) { member in
                memberRow(member, palette: palette)
            }
        }
    }

    @ViewBuilder
    private func circleSection(_ circle: ChatCircleItem, palette: ThemePalette) -> some View {
        let families = (circle.families ?? []).filter { $0.selfFamily != true }
        if !narrow {
            groupLabel(circle.displayName, palette: palette)
        }
        ForEach(families) { family in
            ChatRailRow(
                title: family.displayName,
                badge: store.roomUnread[family.familyId] ?? 0,
                active: store.activeRoomId == family.familyId,
                narrow: narrow,
                fill: fill
            ) {
                onPick(.room)
                Task { await store.openRoom(familyId: family.familyId, name: family.displayName) }
            } leading: {
                ChatFamilyCoverView(path: family.familyCoverImage, size: fill ? 36 : 24)
            }
            let members = store.circleMembers(for: family.familyId)
            if store.isCircleMembersLoading(family.familyId) && members.isEmpty {
                if !narrow {
                    HStack(spacing: 6) {
                        ProgressView()
                            .controlSize(.mini)
                            .tint(palette.brand)
                        Text("加载中…")
                            .font(.system(size: 11))
                            .foregroundStyle(palette.textTertiary)
                    }
                    .padding(.horizontal, fill ? 14 : 10)
                    .padding(.vertical, 6)
                }
            } else if members.isEmpty {
                if !narrow {
                    emptyHint("暂无成员", palette: palette)
                }
            } else {
                ForEach(members) { member in
                    ChatRailRow(
                        title: member.displayName,
                        badge: store.dmUnread[member.id] ?? 0,
                        active: store.activePeer == member.id,
                        narrow: narrow,
                        fill: fill
                    ) {
                        onPick(.peer)
                        Task { await store.openDM(peerId: member.id, name: member.displayName) }
                    } leading: {
                        ChatAvatarView(
                            path: member.avatar,
                            name: member.displayName,
                            size: fill ? 36 : 24,
                            status: store.resolvePresence(id: member.id, online: member.online, manual: member.presenceStatus)
                        )
                    }
                }
            }
        }
    }

    @ViewBuilder
    private func memberRow(_ member: MemberItem, palette: ThemePalette) -> some View {
        ChatRailRow(
            title: member.displayName,
            badge: store.dmUnread[member.id] ?? 0,
            active: store.activePeer == member.id,
            narrow: narrow,
            fill: fill
        ) {
            onPick(.peer)
            Task { await store.openDM(peerId: member.id, name: member.displayName) }
        } leading: {
            ChatAvatarView(
                path: member.avatar,
                name: member.displayName,
                size: fill ? 36 : 24,
                status: store.resolvePresence(id: member.id, online: member.online, manual: member.presenceStatus)
            )
        }
    }

    @ViewBuilder
    private func groupLabel(_ title: String, palette: ThemePalette) -> some View {
        Text(title)
            .font(.system(size: 11, weight: .semibold))
            .foregroundStyle(palette.textTertiary)
            .lineLimit(1)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.horizontal, fill ? 12 : 8)
            .padding(.top, 10)
            .padding(.bottom, 3)
    }

    @ViewBuilder
    private func emptyHint(_ text: String, palette: ThemePalette) -> some View {
        Text(text)
            .font(.system(size: 11))
            .foregroundStyle(palette.textTertiary)
            .padding(.horizontal, fill ? 14 : 10)
            .padding(.vertical, 6)
            .frame(maxWidth: .infinity, alignment: .leading)
    }
}

private struct ChatRailRow<Leading: View>: View {
    @Environment(AppEnvironment.self) private var env
    let title: String
    let badge: Int
    let active: Bool
    let narrow: Bool
    let fill: Bool
    let action: () -> Void
    @ViewBuilder var leading: () -> Leading

    var body: some View {
        let palette = env.theme.palette
        Button(action: action) {
            ZStack(alignment: .topTrailing) {
                HStack(spacing: fill ? 12 : 7) {
                    leading()
                    if !narrow {
                        Text(title)
                            .font(.system(size: fill ? 14 : 12.5, weight: active ? .semibold : .regular))
                            .foregroundStyle(active ? palette.text : palette.textSecondary)
                            .lineLimit(1)
                            .truncationMode(.tail)
                        Spacer(minLength: 0)
                        if badge > 0 {
                            Text(badge > 99 ? "99+" : "\(badge)")
                                .font(.system(size: 10.5, weight: .semibold))
                                .foregroundStyle(.white)
                                .padding(.horizontal, 5)
                                .frame(minWidth: 18, minHeight: 18)
                                .background(palette.danger, in: Capsule())
                        }
                    }
                }
                .padding(.horizontal, narrow ? 4 : (fill ? 12 : 8))
                .padding(.vertical, fill ? 10 : 6)
                .frame(maxWidth: .infinity, alignment: narrow ? .center : .leading)

                if narrow && badge > 0 {
                    Circle()
                        .fill(palette.danger)
                        .frame(width: 8, height: 8)
                        .padding(.top, 3)
                        .padding(.trailing, 3)
                }
            }
            .background {
                if active {
                    if palette.isWarm {
                        WarmPaperSurfaceBackground(palette: palette)
                    } else {
                        palette.brand.opacity(0.14)
                    }
                }
            }
            .overlay(alignment: .leading) {
                if active {
                    Rectangle()
                        .fill(palette.isWarm ? palette.accent : palette.brand)
                        .frame(width: 3)
                }
            }
            .clipShape(
                UnevenRoundedRectangle(
                    topLeadingRadius: 0,
                    bottomLeadingRadius: 0,
                    bottomTrailingRadius: 8,
                    topTrailingRadius: 8,
                    style: .continuous
                )
            )
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(badge > 0 && !narrow ? "\(title)，\(badge) 条未读" : title)
    }
}
