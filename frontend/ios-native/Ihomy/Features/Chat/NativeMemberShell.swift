import SwiftUI

private struct ChatDockInsetKey: EnvironmentKey {
    static let defaultValue: CGFloat = 0
}

extension EnvironmentValues {
    /// 仅供带末行操作的滚动内容使用，路由切换和关闭浮标时自动还原。
    var chatDockInset: CGFloat {
        get { self[ChatDockInsetKey.self] }
        set { self[ChatDockInsetKey.self] = newValue }
    }
}

/// 由已解锁的会话持有。主页面、浮球、桌面上的手机共用同一个连接和同一组未读数。
struct NativeMemberShell: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.scenePhase) private var phase
    @State private var chat = ChatStore()
    @State private var desk = NativeDeskFeed()
    @State private var gateRevision = 0
    @AppStorage("ihomy:float:chat") private var dockEnabled = true

    private var canChat: Bool {
        _ = gateRevision
        let user = env.session.user
        guard env.session.isLoggedIn, env.session.accountGate.phase == .ready,
              user?.role != "OPS", user?.role != "CHILD",
              WarmFeatureGateVisibility.displayMode(userId: user?.id) != "child",
              WarmFeatureGateVisibility.isVisible(featureId: "chat", userId: user?.id) else { return false }
        return env.mobileTabs.modules.first { $0.code == "chat" }?.enabled != 0
    }

    private var onChat: Bool {
        if env.layout.isMobileLayout { return env.router.mobilePath.last == .chat }
        if env.theme.theme == .warm { return env.router.desktopPath.last == .chat }
        return env.router.tab == .chat
    }

    private var allowsDock: Bool {
        guard env.hostedPath == nil, !onChat, !env.mobileTabs.editorOpen else { return false }
        let router = env.router
        let route: NativeRoute?
        if env.layout.isMobileLayout { route = router.mobilePath.last }
        else if env.theme.theme == .warm { route = router.desktopPath.last }
        else {
            switch router.tab {
            case .home: route = router.homePath.last
            case .album: route = router.albumPath.last
            case .schedule: route = router.schedulePath.last
            case .chat: route = router.chatPath.last
            case .me: route = router.mePath.last
            }
        }
        if case .some(.kitchenRecipeEdit(_)) = route { return false }
        if route == .tool("ai-playground") { return false }
        guard let path = route?.mobileWebPath else { return true }
        return !WebRouteResolver.isStandalone(path)
            && !WebRouteResolver.isKitchenOrTouch(path)
            && !MobileNavigation.isMobileGamePath(path)
            && path != "/tools/light-lab"
    }

    var body: some View {
        let enabled = canChat
        let showDock = enabled && allowsDock
        let reserve = showDock && dockEnabled && env.layout.isMobileLayout
        MainTabView()
            .environment(\.chatDockInset, reserve ? ChatDockPosition.mobileBottom - 56 + 8 : 0)
            .overlay {
                if showDock {
                    NativeChatDock(enabled: $dockEnabled)
                }
            }
            .environment(chat)
            .environment(desk)
            .onChange(of: enabled && phase == .active, initial: true) { _, visible in
                if visible {
                    chat.resume(api: env.api, session: env.session)
                } else {
                    chat.pauseForBackground()
                }
            }
            .onReceive(NotificationCenter.default.publisher(for: UserDefaults.didChangeNotification)) { _ in
                gateRevision &+= 1
            }
            .onDisappear { chat.shutdown() }
    }
}

/// 与 Web ChatFloat 的书布和两张纸签共用配色。浮球只占据自己的触控区。
private struct ChatPaperIcon: View {
    let palette: ThemePalette
    var body: some View {
        let dark = palette.isWarmDusk
        let corners = RoundedRectangle(cornerRadius: palette.isWarm ? 13 : 24)
        ZStack {
            if palette.isWarm {
                Color(hex: dark ? 0x33392E : 0x514D37)
                palette.green.opacity(dark ? 0.52 : 0.75)
                Image("AlbumBookcloth").resizable(resizingMode: .tile).blendMode(.softLight)
                ZStack {
                    ReplyPaper()
                        .fill(Color(hex: 0xD3B88F))
                        .frame(width: 25, height: 21)
                        .rotationEffect(.degrees(-8))
                        .scaleEffect(x: -1, y: 1)
                        .offset(x: 5, y: -3.5)
                    ReplyPaper()
                        .fill(Color(hex: 0xFBEFD4))
                        .frame(width: 25, height: 21)
                        .overlay {
                            HStack(spacing: 2.5) {
                                ForEach(0..<3, id: \.self) { _ in
                                    Circle().fill(Color(hex: 0x625643)).frame(width: 3, height: 3)
                                }
                            }.offset(y: -2)
                        }
                        .rotationEffect(.degrees(-6))
                        .offset(x: -5, y: 4.5)
                }
                .shadow(color: Color(hex: 0x2B271B, opacity: 0.45), radius: 1, y: 1)
            } else {
                palette.brand.opacity(0.92)
                Image(systemName: "bubble.left.and.bubble.right.fill")
                    .font(.system(size: 21, weight: .medium))
                    .foregroundStyle(palette.brandText)
            }
        }
        .frame(width: 48, height: 48)
        .compositingGroup()
        .clipShape(corners)
        .overlay {
            if palette.isWarm { corners.strokeBorder(Color(hex: 0x43412F, opacity: 0.35)) }
        }
        .shadow(color: Color.black.opacity(0.16), radius: 6, y: 4)
    }
}

private struct ReplyPaper: Shape {
    func path(in rect: CGRect) -> Path {
        var path = Path(roundedRect: CGRect(x: 0, y: 0, width: rect.width, height: rect.height * 0.78),
                        cornerRadius: 5)
        path.move(to: CGPoint(x: 0.19 * rect.width, y: 0.73 * rect.height))
        path.addLine(to: CGPoint(x: 0.19 * rect.width, y: rect.height))
        path.addLine(to: CGPoint(x: 0.44 * rect.width, y: 0.73 * rect.height))
        path.closeSubpath()
        return path
    }
}

enum ChatDockPosition {
    static let mobileBottom: CGFloat = 132
    static func center(in size: CGSize, mobile: Bool, warm: Bool, normalized: CGPoint?) -> CGPoint {
        let right: CGFloat = mobile ? 8 : (warm ? 12 : 36)
        let bottom: CGFloat = mobile ? mobileBottom : 200
        let x = normalized.map { $0.x * size.width } ?? (size.width - right - 24)
        let y = normalized.map { $0.y * size.height } ?? (size.height - bottom + 24)
        return CGPoint(x: min(max(28, x), max(28, size.width - 28)),
                       y: min(max(28, y), max(28, size.height - (mobile ? 88 : 28))))
    }
}

private struct NativeChatDock: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(ChatStore.self) private var chat
    @Binding var enabled: Bool
    @AppStorage("ihomy:float:chat:x") private var x = -1.0
    @AppStorage("ihomy:float:chat:y") private var y = -1.0
    @GestureState private var drag: CGSize? = nil
    @State private var expanded = false
    @State private var fullScreen = PanelHandoff()

    private var storedPoint: CGPoint? {
        guard (0...1).contains(x), (0...1).contains(y) else { return nil }
        return CGPoint(x: x, y: y)
    }

    private func closing(_ point: CGPoint, _ size: CGSize) -> Bool {
        point.y > size.height - 80 && abs(point.x - size.width / 2) < 70
    }

    var body: some View {
        if enabled {
            GeometryReader { geo in
                let size = geo.size
                let mobile = env.layout.isMobileLayout
                let warm = env.theme.palette.isWarm
                let start = ChatDockPosition.center(in: size, mobile: mobile, warm: warm, normalized: storedPoint)
                let point = CGPoint(x: start.x + (drag?.width ?? 0), y: start.y + (drag?.height ?? 0))
                if drag != nil {
                    Label("关闭浮窗", systemImage: "trash")
                        .font(.callout.weight(.medium))
                        .foregroundStyle(.white)
                        .padding(.horizontal, 18)
                        .padding(.vertical, 12)
                        .background(env.theme.palette.danger.opacity(closing(point, size) ? 1 : 0.7), in: Capsule())
                        .position(x: size.width / 2, y: max(30, size.height - 45))
                        .allowsHitTesting(false)
                }
                ball
                    .gesture(
                        DragGesture(minimumDistance: 6, coordinateSpace: .global)
                            .updating($drag) { value, state, _ in state = value.translation }
                            .onEnded { value in
                                let end = CGPoint(x: start.x + value.translation.width, y: start.y + value.translation.height)
                                guard !closing(end, size) else { enabled = false; return }
                                x = min(1, max(0, Double(end.x / max(1, size.width))))
                                y = min(1, max(0, Double(end.y / max(1, size.height))))
                            }
                            .exclusively(before: TapGesture().onEnded { _ in expanded = true })
                    )
                    .accessibilityElement(children: .ignore)
                    .accessibilityLabel("聊天室，\(chat.totalUnread) 条未读")
                    .accessibilityAddTraits(.isButton)
                    .accessibilityAction { expanded = true }
                    .accessibilityAction(named: "关闭浮窗") { enabled = false }
                    .popover(isPresented: $expanded) {
                        NavigationStack {
                            ChatRootView(compactOverlay: true)
                                .navigationTitle("聊天室")
                                .navigationBarTitleDisplayMode(.inline)
                                .toolbar {
                                    ToolbarItem(placement: .cancellationAction) {
                                        Button("收起") { expanded = false }
                                    }
                                    ToolbarItem(placement: .primaryAction) {
                                        Button("全屏") {
                                            // 进入聊天路由会移除浮球，先让它承载的弹窗退出。
                                            fullScreen.enqueue(generation: env.session.sessionGeneration) { [router = env.router] in
                                                if mobile { router.pushMobile(.chat) }
                                                else if warm { router.desktopPath.append(.chat) }
                                                else { router.open(.chat) }
                                            }
                                            expanded = false
                                        }
                                    }
                                }
                        }
                        .frame(width: mobile ? nil : 360, height: mobile ? nil : 520)
                        .presentationDetents([.large])
                        .onDisappear {
                            let open = fullScreen.take(generation: env.session.sessionGeneration)
                            open?()
                        }
                    }
                    .position(point)
            }
        }
    }

    private var ball: some View {
        ChatPaperIcon(palette: env.theme.palette)
            .overlay(alignment: .topTrailing) {
                if chat.totalUnread > 0 {
                    Text(chat.totalUnread > 99 ? "99+" : String(chat.totalUnread))
                        .font(.system(size: 11, weight: .semibold))
                        .foregroundStyle(.white)
                        .padding(.horizontal, 5)
                        .frame(minWidth: 18, minHeight: 18)
                        .background(env.theme.palette.danger, in: Capsule())
                        .overlay(Capsule().strokeBorder(env.theme.palette.card))
                        .offset(x: 5, y: -4)
                }
            }
            .contentShape(Rectangle())
    }
}
