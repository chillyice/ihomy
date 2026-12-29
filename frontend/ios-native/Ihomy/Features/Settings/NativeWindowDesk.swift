import SwiftUI
import Observation

/// 仅在当前已登录且已解锁的主壳存活。家庭内容不进入 UserDefaults 或跨账号单例。
@MainActor
@Observable
final class NativeDeskFeed {
    var photos: [PhotoItem] = []
    var agenda: PlanTodayResponse?
    var notices = 0
}

/// 本机只保存开关和入口。抽样结果保留在内存，预览和实际桌面共享。
@MainActor
@Observable
final class NativeWindowDesk {
    static let shared = NativeWindowDesk()
    var state = SettingsWindowDeskState.load() {
        didSet { if oldValue != state { state.save() } }
    }
    private(set) var plan = WindowSlot.sample()
    private(set) var seed = WarmPaperMaterial.materialSeed

    func rearrange() {
        seed &+= 1
        plan = WindowSlot.sample(minimum: 1)
    }

    func isVisible(in env: AppEnvironment) -> Bool {
        let path = env.router.desktopPath.last?.mobileWebPath ?? "/home"
        return state.enabled && !plan.isEmpty && NativeLighting.visible(on: path) &&
            !path.hasSuffix("/edit") && !path.hasSuffix("/new") && !path.hasPrefix("/vault") && env.hostedPath == nil
    }

    private func allowed(_ path: String, _ env: AppEnvironment) -> Bool {
        let userID = env.session.user?.id
        let child = env.session.user?.role == "CHILD" || WarmFeatureGateVisibility.displayMode(userId: userID) == "child"
        return MobileLastDoingStore.isPathAllowed(
            path, modules: env.mobileTabs.modules, isChild: child,
            isFeatureVisible: { WarmFeatureGateVisibility.isVisible(featureId: $0, userId: userID) }
        )
    }

    func available(_ env: AppEnvironment) -> [(path: String, label: String)] {
        SettingsWindowDeskState.destinations.filter { allowed($0.path, env) }
    }

    static func photoObject(_ photo: PhotoItem, family: Int64, now: Date) -> WindowObject? {
        let calendar = Calendar.current
        guard photo.familyId == family, let album = photo.albumId, album > 0, photo.id > 0,
              let time = AlbumDate.parse(photo.createdAt), time <= now,
              let first = calendar.date(byAdding: .day, value: -6, to: calendar.startOfDay(for: now)), time >= first,
              let url = AppConfig.fileURL(photo.url)?.standardized, AppConfig.isSameOrigin(url),
              url.path.hasPrefix("/files/") || url.path.hasPrefix("/demo/") || url.path == "/api/storage/file-signed"
        else { return nil }
        return WindowObject(id: "photo:\(photo.id)", art: "photo", label: "查看家庭照片",
                            path: "/album/\(album)?p=\(AlbumShareLink.shareId(photo.id))", photo: url.absoluteString)
    }

    private func draw(_ key: String) -> Double { WarmPaperMaterial.keyedDraw(key, seed: seed) }

    func note(_ today: PlanTodayResponse) -> WindowObject? {
        let active = Set(today.plans.map(\.id).filter { $0 > 0 })
        var options: [(key: String, plan: Int64?)] = active.sorted().map { ("plan:\($0)", $0) }
        for row in today.undated where row.done != true {
            guard let raw = row.rawId, raw > 0, ["PLAN", "PLAN_TASK"].contains(row.kind) else { continue }
            let target = row.kind == "PLAN" ? raw : row.planId
            if let target, target > 0 { options.append(("\(row.kind):\(raw)", target)) }
        }
        for row in today.reminders where row.id > 0 {
            if let plan = row.planId, active.contains(plan) { continue }
            options.append(("reminder:\(row.id)", row.planId))
        }
        guard let chosen = options.min(by: { draw($0.key) < draw($1.key) }) else { return nil }
        let art = ["note", "note-grid", "note-sage"][Int(draw(chosen.key + ":art") * 3)]
        let plan = chosen.plan ?? 0
        let path = plan > 0 ? "/plan?tab=plan&focus=\(plan)" : "/plan?tab=today"
        return WindowObject(id: "note:" + chosen.key, art: art, label: "日程便签", path: path)
    }

    private func rank(_ item: WindowObject, hour: Int) -> Double {
        let weight: Double
        switch item.kind {
        case "cup": weight = 1.8
        case "journal": weight = hour >= 18 ? 2 : 1
        case "recipe": weight = [11, 12, 17, 18].contains(hour) ? 2 : 1
        case "note", "envelope", "phone": weight = 2.5
        default: weight = 1
        }
        return -log(1 - draw(item.kind == "note" ? "note" : item.id)) / weight
    }

    func items(_ env: AppEnvironment, feed: NativeDeskFeed, unread: Int, now: Date) -> [WindowObject] {
        guard state.enabled, env.session.isLoggedIn, env.session.user?.role != "OPS",
              !env.session.mustChangePassword else { return [] }
        let choices = available(env)
        let calendar = Calendar.current
        let hour = calendar.component(.hour, from: now)
        let season = ["winter", "spring", "summer", "autumn"][(calendar.component(.month, from: now) % 12) / 3]
        var objects: [WindowObject] = []
        for kind in SettingsWindowDeskState.objectOrder {
            let selected = state.destinations[kind] ?? ""
            let fallback = SettingsWindowDeskState.defaultPaths[kind] ?? ""
            guard let target = choices.first(where: { $0.path == selected }) ?? choices.first(where: { $0.path == fallback }) else {
                continue
            }
            let art: String
            switch kind {
            case "cup": art = hour < 12 ? "coffee" : "tea"
            case "fruit": art = ["spring": "fruit-pear", "summer": "fruit-peach"][season] ?? "fruit"
            case "leaf": art = "leaf-" + season
            case "journal": art = ["journal", "journal-linen", "journal-floral"][Int(draw("journal:desk") * 3)]
            default: art = kind
            }
            let path = kind == "leaf" && target.path == "/plan" ? "/plan?date=" + IhomyFormat.todayISO() : target.path
            let label = SettingsWindowDeskState.objectLabel(kind) + "，打开" + target.label
            objects.append(WindowObject(id: kind, art: art, label: label, path: path))
        }
        if let family = env.session.user?.familyId {
            if allowed("/album", env) {
                var seen = Set<String>()
                let candidates = feed.photos.compactMap { Self.photoObject($0, family: family, now: now) }.filter { item in
                    guard let photo = item.photo, !seen.contains(photo), !seen.contains(item.id) else { return false }
                    seen.insert(photo)
                    seen.insert(item.id)
                    return true
                }
                objects.append(contentsOf: candidates.sorted { draw($0.id) < draw($1.id) }.prefix(3))
            }
            if allowed("/plan", env), let agenda = feed.agenda, let memo = note(agenda) { objects.append(memo) }
            if feed.notices > 0 && allowed("/notification", env) {
                objects.append(WindowObject(id: "envelope", art: "envelope",
                                            label: "\(feed.notices) 条未读通知", path: "/notification"))
            }
            if unread > 0 && allowed("/chat", env) {
                objects.append(WindowObject(id: "phone", art: "phone", label: "\(unread) 条未读消息", path: "/chat"))
            }
        }
        return objects.sorted { rank($0, hour: hour) < rank($1, hour: hour) }
    }

    func open(_ item: WindowObject, env: AppEnvironment, feed: NativeDeskFeed, unread: Int) {
        guard let current = items(env, feed: feed, unread: unread, now: .now).first(where: { $0.id == item.id }),
              let route = WebRouteResolver.route(for: current.path) else { return }
        if env.layout.isMobileLayout {
            env.router.pushMobile(route)
        } else if env.theme.theme == .warm {
            if env.router.desktopPath.last != route { env.router.desktopPath.append(route) }
        } else {
            env.router.open(route)
        }
    }
}

private struct WindowIllustration: View {
    @Environment(AppEnvironment.self) private var env
    let item: WindowObject
    let size: CGFloat

    private static let artwork: NSCache<NSString, UIImage> = {
        let cache = NSCache<NSString, UIImage>()
        cache.countLimit = 8
        cache.totalCostLimit = 16 * 1024 * 1024
        return cache
    }()

    private static func image(for art: String) -> UIImage? {
        if let existing = artwork.object(forKey: art as NSString) { return existing }
        guard let url = url(for: art), let image = UIImage(contentsOfFile: url.path) else { return nil }
        let cost = image.cgImage.map { $0.height * $0.bytesPerRow } ?? 0
        artwork.setObject(image, forKey: art as NSString, cost: cost)
        return image
    }

    private static func url(for art: String) -> URL? {
        Bundle.main.url(forResource: art, withExtension: "webp", subdirectory: "windowdesk/hd")
    }

    var body: some View {
        let dark = env.theme.mode == .dusk
        Group {
            if let photo = item.photo {
                RemoteImage(path: photo, thumbnail: false)
                    .frame(width: size * 0.74, height: size * 0.74)
                    .clipped()
                    .padding(.bottom, size * 0.09)
                    .frame(width: size * 0.84, height: size * 0.93)
                    .background(Color(hex: 0xF0E9DA), in: RoundedRectangle(cornerRadius: size * 0.015))
            } else if let image = Self.image(for: item.art) {
                Image(uiImage: image).resizable().scaledToFit()
            }
        }
        .frame(width: size, height: size)
        .colorMultiply(dark ? Color(white: 0.92) : .white)
        .saturation(dark ? 0.92 : 1)
    }
}

/// 预览和桌面共用图片、排序与目标，不保存位置。
struct NativeWindowShelf: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(NativeDeskFeed.self) private var feed
    @Environment(ChatStore.self) private var chat
    private let desk = NativeWindowDesk.shared
    var body: some View {
        TimelineView(.everyMinute) { context in
            let items = Array(desk.items(env, feed: feed, unread: chat.totalUnread, now: context.date).prefix(desk.plan.count))
            GeometryReader { geo in
                let size = max(1, min(88, geo.size.width / CGFloat(max(1, items.count)) - 8))
                HStack(spacing: 0) {
                    if items.isEmpty {
                        Text("这一批没有桌面小物").font(.caption).foregroundStyle(env.theme.palette.textTertiary)
                    }
                    ForEach(items) { item in
                        Button {
                            desk.open(item, env: env, feed: feed, unread: chat.totalUnread)
                        } label: {
                            WindowIllustration(item: item, size: size)
                                .frame(maxWidth: .infinity)
                                .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel(item.label)
                    }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            }
        }
        .frame(height: 116)
        .background(env.theme.palette.card, in: RoundedRectangle(cornerRadius: 12))
        .overlay(RoundedRectangle(cornerRadius: 12).strokeBorder(env.theme.palette.border))
    }
}

struct NativeWindowDeskOverlay: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(NativeDeskFeed.self) private var feed
    @Environment(ChatStore.self) private var chat
    private let desk = NativeWindowDesk.shared
    let maxContentWidth: CGFloat
    let inset: CGFloat

    var body: some View {
        let path = env.router.desktopPath.last?.mobileWebPath ?? "/home"
        if desk.isVisible(in: env) {
            TimelineView(.everyMinute) { context in
                GeometryReader { geo in
                    let margin = inset + max(0, (geo.size.width - maxContentWidth) / 2)
                    let objects = desk.items(env, feed: feed, unread: chat.totalUnread, now: context.date)
                    let seats = WindowSeat.arrange(objects, plan: desk.plan, bounds: geo.size,
                                                   margin: margin, withinMargin: !env.router.desktopPath.isEmpty)
                    ForEach(seats) { seat in
                        WindowDeskButton(seat: seat, bounds: geo.size) {
                            desk.open(seat.item, env: env, feed: feed, unread: chat.totalUnread)
                        }
                    }
                    .id("\(path):\(desk.seed):\(geo.size.width):\(geo.size.height)")
                }
            }
            .clipped()
            .padding(.top, 62)
        }
    }
}

/// 与桌面共用插画、权限、拖动与打开方式，窄屏仅露出 Web edgePeek 的可见部分。
struct MobileWindowDesk: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(NativeDeskFeed.self) private var feed
    @Environment(ChatStore.self) private var chat
    private let desk = NativeWindowDesk.shared
    let path: String

    var body: some View {
        if desk.state.enabled && !desk.plan.isEmpty {
            TimelineView(.everyMinute) { context in
                GeometryReader { geo in
                    let objects = desk.items(env, feed: feed, unread: chat.totalUnread, now: context.date)
                    let seats = WindowSeat.mobile(objects, plan: desk.plan, bounds: geo.size)
                    ForEach(seats) { seat in
                        WindowDeskButton(seat: seat, bounds: geo.size) {
                            desk.open(seat.item, env: env, feed: feed, unread: chat.totalUnread)
                        }
                    }
                    .id("\(path):\(desk.seed):\(geo.size.width):\(geo.size.height)")
                }
            }
            .clipped()
        }
    }
}

private struct WindowDeskButton: View {
    let seat: WindowSeat
    let bounds: CGSize
    let open: () -> Void
    @State private var placement: CGPoint?
    @GestureState private var translation: CGSize = .zero

    private func adjusted(_ offset: CGSize) -> WindowSeat {
        let start = placement ?? seat.center
        let point = CGPoint(x: start.x + offset.width, y: start.y + offset.height)
        return seat.moved(to: point, in: bounds)
    }

    var body: some View {
        let current = adjusted(translation)
        WindowIllustration(item: current.item, size: current.size)
            .rotationEffect(.degrees(Double(current.angle)))
            .offset(x: current.shift)
            .frame(width: current.hitWidth, height: current.size)
            .clipped()
            .contentShape(Rectangle())
            .gesture(
                DragGesture(minimumDistance: 6, coordinateSpace: .global)
                    .updating($translation) { value, state, _ in state = value.translation }
                    .onEnded { value in placement = adjusted(value.translation).center }
                    .exclusively(before: TapGesture().onEnded { _ in open() })
            )
            .accessibilityElement(children: .ignore)
            .accessibilityLabel(current.item.label)
            .accessibilityAddTraits(.isButton)
            .accessibilityAction { open() }
            .position(current.center)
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
