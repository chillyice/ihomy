import SwiftUI
import Observation

/// 本机只保存开关和入口。排列留在内存，切换家庭后按当前模块和使用模式重新筛选。
@MainActor
@Observable
final class NativeWindowDesk {
    static let shared = NativeWindowDesk()
    var state = SettingsWindowDeskState.load() {
        didSet { if oldValue != state { state.save() } }
    }
    private var order = SettingsWindowDeskState.objectOrder.shuffled()

    func rearrange(_ env: AppEnvironment) {
        guard let first = items(env).first?.id else { return }
        order = order.filter { $0 != first } + [first]
    }

    func available(_ env: AppEnvironment) -> [(path: String, label: String)] {
        let userID = env.session.user?.id
        let child = env.session.user?.role == "CHILD" || WarmFeatureGateVisibility.displayMode(userId: userID) == "child"
        return SettingsWindowDeskState.destinations.filter { destination in
            MobileLastDoingStore.isPathAllowed(
                destination.path, modules: env.mobileTabs.modules, isChild: child,
                isFeatureVisible: { WarmFeatureGateVisibility.isVisible(featureId: $0, userId: userID) }
            )
        }
    }

    struct Item: Identifiable {
        let id: String
        let label: String
        let symbol: String
        let route: NativeRoute
    }

    func items(_ env: AppEnvironment) -> [Item] {
        guard state.enabled, env.session.isLoggedIn, env.session.user?.role != "OPS" else { return [] }
        let choices = available(env)
        let symbols = ["cup": "cup.and.saucer.fill", "fruit": "carrot.fill", "journal": "book.closed.fill",
                       "leaf": "leaf.fill", "bookmark": "bookmark.fill", "record": "opticaldisc", "recipe": "fork.knife"]
        return order.compactMap { kind -> Item? in
            let selected = state.destinations[kind] ?? ""
            let fallback = SettingsWindowDeskState.defaultPaths[kind] ?? ""
            guard let target = choices.first(where: { $0.path == selected }) ?? choices.first(where: { $0.path == fallback }) else {
                return nil
            }
            let path = target.path == "/plan" ? "/plan?date=" + IhomyFormat.todayISO() : target.path
            guard let route = WebRouteResolver.route(for: path) else { return nil }
            return Item(id: kind, label: target.label, symbol: symbols[kind] ?? "circle", route: route)
        }
    }
}

struct NativeWindowShelf: View {
    @Environment(AppEnvironment.self) private var env
    private let desk = NativeWindowDesk.shared

    var body: some View {
        let palette = env.theme.palette
        let items = desk.items(env)
        if !items.isEmpty {
            HStack(spacing: 4) {
                ForEach(items.prefix(3)) { item in
                    Button {
                        guard let current = desk.items(env).first(where: { $0.id == item.id }) else { return }
                        if env.layout.isMobileLayout {
                            env.router.pushMobile(current.route)
                        } else if env.theme.theme == .warm {
                            env.router.desktopPath.append(current.route)
                        } else {
                            env.router.open(current.route)
                        }
                    } label: {
                        VStack(spacing: 4) {
                            Image(systemName: item.symbol)
                                .font(.system(size: 20, weight: .medium))
                                .foregroundStyle(palette.leafInk)
                            Text(item.label)
                                .font(.caption2)
                                .lineLimit(1)
                                .minimumScaleFactor(0.8)
                                .foregroundStyle(palette.textSecondary)
                        }
                        .frame(maxWidth: .infinity, minHeight: 48)
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(SettingsWindowDeskState.objectLabel(item.id) + "，打开" + item.label)
                }
            }
            .padding(.vertical, 6)
            .background(palette.card.opacity(0.55), in: RoundedRectangle(cornerRadius: 12))
        }
    }
}

/// 触碰坐标仅供当前窗口显示一次短暂反馈，不落盘。
@MainActor
@Observable
final class NativePawSignal {
    private(set) var point = CGPoint.zero
    private(set) var revision = 0

    func show(_ point: CGPoint) {
        self.point = point
        revision += 1
    }
}

struct NativePawOverlay: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    let signal: NativePawSignal
    @State private var opacity: Double = 0

    var body: some View {
        if !reduceMotion && signal.revision > 0 {
            Image(systemName: "pawprint.fill")
                .font(.system(size: 19))
                .foregroundStyle(env.theme.palette.leafInk)
                .rotationEffect(.degrees(signal.revision.isMultiple(of: 2) ? 18 : -18))
                .opacity(opacity)
                .position(x: signal.point.x, y: signal.point.y)
                .task(id: signal.revision) {
                    opacity = 0.5
                    try? await Task.sleep(for: .milliseconds(90))
                    guard !Task.isCancelled else { return }
                    withAnimation(.easeOut(duration: 0.55)) { opacity = 0 }
                }
        }
    }
}
