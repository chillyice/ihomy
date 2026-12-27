import SwiftUI
import UIKit

// MARK: - 壁纸页(/wallpaper)模型与本地偏好

/// 壁纸组件注册表(顺序与 Web `WIDGET_DEFS` 一致;默认只开照片/纪念日/待办)。
private struct WpWidgetDef: Identifiable {
    let id: String
    let label: String
}

private let wpWidgetDefs: [WpWidgetDef] = [
    WpWidgetDef(id: "photos", label: "照片轮播"),
    WpWidgetDef(id: "anni", label: "纪念日"),
    WpWidgetDef(id: "task", label: "待办"),
    WpWidgetDef(id: "feed", label: "家庭动态流"),
    WpWidgetDef(id: "plan", label: "家庭计划"),
    WpWidgetDef(id: "reminder", label: "提醒事项"),
    WpWidgetDef(id: "book", label: "本月收支"),
    WpWidgetDef(id: "points", label: "积分"),
    WpWidgetDef(id: "kitchen", label: "今日菜谱"),
    WpWidgetDef(id: "health", label: "健康"),
]

private let wpWidgetIds: Set<String> = Set(wpWidgetDefs.map(\.id))
private let wpDefaultWidgets = ["photos", "anni", "task"]
private let wpWidgetsKey = "ihomy:wallpaper:widgets:v1"
private let wpWidgetsPref = "wallpaper.widgets"
private let wpWidgetPosKey = "ihomy:wallpaper:widget-pos:v1"
let wpThemeKey = "ihomy:wallpaper:theme:v1"

/// 与 Web 壁纸对齐。竖屏按切换器、卡片、时钟分配高度，照片大小以相纸外框为准。
struct WallpaperLayout {
    let size: CGSize
    let portrait: Bool
    let controlsTop: CGFloat
    let top: CGFloat
    let bottom: CGFloat
    let photoWidth: CGFloat
    let photoCenterY: CGFloat
    let listLimit: CGFloat?

    init(size: CGSize, safeTop: CGFloat = 0, safeBottom: CGFloat = 0) {
        self.size = size
        let w = size.width
        let h = size.height
        portrait = w <= 768 && h >= w
        let short = h <= 710
        controlsTop = max(safeTop, h > w * 2 && w < 500 ? 52 : 14)
        if portrait {
            let upper = max(short ? 72 : 76, controlsTop + 50)
            let lower = max(short ? 142 : 170, safeBottom + (short ? 126 : 150))
            let space = max(0, h - upper - lower)
            let photo = max(120, min(w * 0.56, space * 0.43, 368))
            top = upper
            bottom = lower
            photoWidth = photo
            photoCenterY = upper + space / 2
            listLimit = max(84, (space - photo * 0.75 - 58) / 2)
        } else {
            top = min(max(h * 0.04, 20), 48)
            bottom = min(max(h * 0.13, 88), 150)
            photoWidth = h <= 840 ? min(w * 0.34, 460) : min(w * 0.46, h * 0.60, 640)
            photoCenterY = h * 0.45
            listLimit = nil
        }
    }

    func bounded(_ point: CGPoint, widget: CGSize) -> CGPoint {
        CGPoint(x: min(max(0, point.x), max(0, size.width - widget.width)),
                y: min(max(0, point.y), max(0, size.height - widget.height)))
    }
}

/// 独立产品页自己的主题偏好(不跟随站点 `ihomy-theme`,缺省暖居 + 自动晨暮)。
private struct WpThemePref: Codable {
    var theme: String = "warm"
    var mode: String = "dawn"
    var autoMode: Bool = true
}

private func wpLoadThemePref() -> WpThemePref {
    guard let raw = UserDefaults.standard.string(forKey: wpThemeKey),
          let data = raw.data(using: .utf8),
          let pref = try? JSONDecoder().decode(WpThemePref.self, from: data) else {
        return WpThemePref()
    }
    var next = WpThemePref()
    if IhomyThemeID(rawValue: pref.theme) != nil { next.theme = pref.theme }
    if pref.mode == "dawn" || pref.mode == "dusk" { next.mode = pref.mode }
    next.autoMode = pref.autoMode
    return next
}

private func wpLoadWidgets(_ raw: String?) -> [String] {
    guard let raw,
          let data = raw.data(using: .utf8),
          let arr = try? JSONDecoder().decode([String].self, from: data) else {
        return wpDefaultWidgets
    }
    let filtered = arr.filter { wpWidgetIds.contains($0) }
    return filtered.isEmpty ? wpDefaultWidgets : filtered
}

private func wpLoadPositions() -> [String: CGPoint] {
    guard let raw = UserDefaults.standard.string(forKey: wpWidgetPosKey),
          let data = raw.data(using: .utf8),
          let obj = try? JSONSerialization.jsonObject(with: data) as? [String: [String: Double]] else {
        return [:]
    }
    var out: [String: CGPoint] = [:]
    for (id, point) in obj {
        guard let x = point["x"], let y = point["y"] else { continue }
        out[id] = CGPoint(x: x, y: y)
    }
    return out
}

// MARK: - 壁纸页

/// 独立产品页 `/wallpaper`:家庭私有「只读氛围屏」,对应 Web `views/Wallpaper.vue`。
/// 时钟、天气、家人照片轮播、纪念日、待办、动态流、计划、提醒、本月收支、积分签到、今日菜谱与健康摘要;
/// 除首次登录与积分签到外不含写操作。主题偏好独立存 `ihomy:wallpaper:theme:v1`,缺省暖居。
struct WallpaperView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    // 主题与晨暮(本页独立偏好,不改站点主题)
    @State private var pref = wpLoadThemePref()

    // 小组件启停与位置
    @State private var enabledWidgets: [String] = wpDefaultWidgets
    @State private var widgetPositions: [String: CGPoint] = wpLoadPositions()
    @State private var widgetHeights: [String: CGFloat] = [:]
    @State private var prefSync = WarmPrefSync()

    // 拖拽态
    @State private var dragId = ""
    @State private var dragDelta: CGSize = .zero
    @State private var dragBase: CGPoint = .zero

    // 角落控件
    @State private var controlsVisible = false
    @State private var panelOpen = false
    @State private var controlsTask: Task<Void, Never>?

    // 照片轮播
    @State private var photos: [PhotoItem] = []
    @State private var photoIndex = 0
    @State private var photoDirection = 1
    @State private var familyName = ""

    // 环境与小组件数据
    @State private var weatherDetail: WeatherDetail?
    @State private var weatherBg = WeatherBackgroundStore()
    @State private var anniEvents: [WarmUpcomingEvent] = []
    @State private var todoTasks: [TaskItem] = []
    @State private var feedItems: [FeedItem] = []
    @State private var plans: [PlanItem] = []
    @State private var reminders: [ReminderItem] = []
    @State private var bookSummary: WarmBookSummary?
    @State private var pointsStats: PointsStats?
    @State private var checkingIn = false
    @State private var recipes: [KitchenRecipeBrief] = []
    @State private var healthSummary: HealthSummary?

    // 登录卡
    @State private var email = ""
    @State private var password = ""
    @State private var captchaCode = ""
    @State private var captcha: CaptchaResponse?
    @State private var captchaImage: UIImage?
    @State private var loggingIn = false
    @State private var loginError = ""

    private var activeTheme: IhomyThemeID {
        IhomyThemeID(rawValue: pref.theme) ?? .warm
    }

    private var activeMode: IhomyMode {
        if pref.autoMode, let solarMode = env.theme.sunlightMode { return solarMode }
        return pref.mode == "dusk" ? .dusk : .dawn
    }

    private var palette: ThemePalette {
        ThemePalettes.palette(for: activeTheme, mode: activeMode)
    }

    private var topPhoto: PhotoItem? {
        guard photos.indices.contains(photoIndex) else { return nil }
        return photos[photoIndex]
    }

    var body: some View {
        GeometryReader { geo in
            let pal = palette
            let hasBg = !weatherBg.imageURL.isEmpty
            ZStack {
                backgroundLayer(pal: pal)

                if hasBg {
                    WeatherBgImageView(urlString: weatherBg.imageURL, contentMode: .fill)
                        .frame(width: geo.size.width, height: geo.size.height)
                        .clipped()
                        .overlay(
                            LinearGradient(
                                stops: [
                                    .init(color: Color.black.opacity(0.16), location: 0),
                                    .init(color: Color.black.opacity(0), location: 0.30),
                                    .init(color: Color.black.opacity(0.02), location: 0.55),
                                    .init(color: Color.black.opacity(0.42), location: 1),
                                ],
                                startPoint: .top,
                                endPoint: .bottom
                            )
                        )
                        .transition(.opacity)
                        .animation(.easeInOut(duration: 1.0), value: weatherBg.imageURL)
                }

                ambientLayer(geo: geo, pal: pal, hasBg: hasBg)

                ZStack(alignment: .topLeading) {
                    widgetLayers(geo: geo, pal: pal)
                }
                .frame(width: geo.size.width, height: geo.size.height, alignment: .topLeading)

                controlsLayer(geo: geo, pal: pal)

                if !env.session.isLoggedIn {
                    loginCard(pal: pal)
                }
            }
            .frame(width: geo.size.width, height: geo.size.height)
            .clipped()
        }
        .ignoresSafeArea()
        .statusBarHidden(true)
        .toolbar(.hidden, for: .navigationBar)
        .task(id: env.session.familyScopeKey) {
            resetSessionData()
            await loadWeather()
            guard !Task.isCancelled else { return }
            if env.session.isLoggedIn {
                await enterLoggedIn()
            } else {
                await loadCaptcha()
            }
        }
        .task(id: photos.count) {
            guard photos.count > 1 else { return }
            while !Task.isCancelled {
                do {
                    try await Task.sleep(nanoseconds: 6_000_000_000)
                } catch {
                    break
                }
                nextPhoto()
            }
        }
        .task {
            while !Task.isCancelled {
                do {
                    try await Task.sleep(nanoseconds: 600_000_000_000)
                } catch {
                    break
                }
                guard env.session.isLoggedIn else { continue }
                await loadPhotos()
                await loadTodos()
                await loadWidgetData()
            }
        }
        .task {
            showControls()
        }
        .simultaneousGesture(
            DragGesture(minimumDistance: 0)
                .onChanged { _ in showControls() }
        )
        .onDisappear {
            controlsTask?.cancel()
            controlsTask = nil
        }
    }

    // MARK: - 背景与环境层

    @ViewBuilder
    private func backgroundLayer(pal: ThemePalette) -> some View {
        if pal.isWarm {
            WarmPaperBackground(palette: pal)
                .overlay(
                    ZStack {
                        RadialGradient(
                            colors: [Color(hex: 0xFFEEC8, opacity: 0.30), .clear],
                            center: UnitPoint(x: 0.72, y: 0.16),
                            startRadius: 0,
                            endRadius: 560
                        )
                        RadialGradient(
                            colors: [Color(hex: 0x5A402A, opacity: 0.16), .clear],
                            center: UnitPoint(x: 0.14, y: 0.92),
                            startRadius: 0,
                            endRadius: 520
                        )
                    }
                    .ignoresSafeArea()
                )
        } else {
            LinearGradient(
                colors: [pal.background, pal.backgroundSecondary],
                startPoint: .topLeading,
                endPoint: .bottomTrailing
            )
            .ignoresSafeArea()
        }
    }

    private func ambientLayer(geo: GeometryProxy, pal: ThemePalette, hasBg: Bool) -> some View {
        TimelineView(.periodic(from: .now, by: 1)) { context in
            let now = context.date
            let hour = Calendar.current.component(.hour, from: now)
            let minute = Calendar.current.component(.minute, from: now)
            let timeText = String(format: "%02d:%02d", hour, minute)
            let metaParts: [String] = [
                wpEventDate(now),
                wpWeekday(now),
                familyName.isEmpty ? "" : familyName,
            ].filter { !$0.isEmpty }
            VStack(alignment: .leading, spacing: 2) {
                Spacer()
                Text(timeText)
                    .font(.system(size: min(max(52, geo.size.width * 0.085), 118), weight: .light))
                    .monospacedDigit()
                    .foregroundStyle(hasBg ? Color.white : pal.text)
                    .shadow(color: hasBg ? Color.black.opacity(0.4) : .clear, radius: 20, x: 0, y: 2)
                Text(metaParts.joined(separator: " · "))
                    .lineLimit(1)
                    .font(.system(size: 13.5))
                    .kerning(1.0)
                    .foregroundStyle(hasBg ? Color.white.opacity(0.85) : pal.textSecondary)
                    .shadow(color: hasBg ? Color.black.opacity(0.35) : .clear, radius: 12, x: 0, y: 1)
                    .padding(.top, 6)
                if let nowWeather = weatherDetail?.now {
                    HStack(alignment: .firstTextBaseline, spacing: 10) {
                        Text("\(nowWeather.temp ?? 0)°")
                            .font(.system(size: 26, weight: .medium))
                            .monospacedDigit()
                            .foregroundStyle(hasBg ? Color.white : pal.text)
                            .shadow(color: hasBg ? Color.black.opacity(0.4) : .clear, radius: 20, x: 0, y: 2)
                        Text(nowWeather.text ?? "")
                            .font(.system(size: 15))
                            .foregroundStyle(hasBg ? Color.white : pal.text)
                            .shadow(color: hasBg ? Color.black.opacity(0.4) : .clear, radius: 20, x: 0, y: 2)
                        Text(nowWeather.city ?? "")
                            .font(.system(size: 13))
                            .foregroundStyle(hasBg ? Color.white.opacity(0.85) : pal.textSecondary)
                            .shadow(color: hasBg ? Color.black.opacity(0.35) : .clear, radius: 12, x: 0, y: 1)
                    }
                    .padding(.top, 14)
                }
            }
            .padding(geo.size.width <= 768 ? 20 : wpClamp(geo.size.width * 0.045, 28, 72))
            .frame(width: geo.size.width, height: geo.size.height, alignment: .bottomLeading)
            .allowsHitTesting(false)
        }
    }

    // MARK: - 小组件

    @ViewBuilder
    private func widgetLayers(geo: GeometryProxy, pal: ThemePalette) -> some View {
        let narrow = geo.size.width <= 768
        let leftPad = narrow ? 16.0 : wpClamp(geo.size.width * 0.04, 24, 64)
        let rightPad = leftPad
        let layout = WallpaperLayout(size: geo.size, safeTop: geo.safeAreaInsets.top, safeBottom: geo.safeAreaInsets.bottom)
        let topPad = layout.top

        if isOn("photos"), !photos.isEmpty {
            let stageWidth = layout.photoWidth - (pal.isWarm ? 40 : 0)
            let stageHeight = widgetHeights["photos"] ?? layout.photoWidth * 0.75
            let cx = geo.size.width / 2
            let cy = layout.photoCenterY
            wpPlaced(
                id: "photos",
                width: stageWidth + (pal.isWarm ? 40 : 0),
                defaultOrigin: CGPoint(
                    x: cx - (stageWidth + (pal.isWarm ? 40 : 0)) / 2,
                    y: cy - stageHeight / 2
                ),
                geo: geo
            ) {
                photosWidget(stageWidth: stageWidth, pal: pal)
            }
        }

        if isOn("anni"), env.session.isLoggedIn, !anniEvents.isEmpty {
            let w = min(264.0, geo.size.width - 32)
            wpPlaced(
                id: "anni",
                width: w,
                defaultOrigin: CGPoint(
                    x: geo.size.width - rightPad - w,
                    y: topPad
                ),
                geo: geo
            ) {
                WpCard(title: "纪念日", chip: pal.blob1, palette: pal, limit: layout.listLimit) {
                    let rows = Array(anniEvents.prefix(5))
                    VStack(spacing: 0) {
                        ForEach(rows, id: \.identity) { ev in
                            if ev.identity != rows.first?.identity {
                                Rectangle().fill(pal.isWarm ? pal.line : pal.border).frame(height: 1)
                            }
                            HStack(alignment: .firstTextBaseline, spacing: 12) {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(ev.label)
                                        .font(.system(size: 13.5, weight: .semibold))
                                        .foregroundStyle(pal.text)
                                        .lineLimit(1)
                                    Text(wpFmtEventDate(ev.date))
                                        .font(.system(size: 11))
                                        .foregroundStyle(pal.textSecondary)
                                        .monospacedDigit()
                                }
                                Spacer(minLength: 0)
                                if ev.days == 0 {
                                    Text("今天")
                                        .font(.system(size: 13, weight: .bold))
                                        .foregroundStyle(pal.accent)
                                } else {
                                    HStack(alignment: .firstTextBaseline, spacing: 2) {
                                        Text("\(ev.days)")
                                            .font(.system(size: 17, weight: .semibold))
                                            .monospacedDigit()
                                            .foregroundStyle(pal.text)
                                        Text("天")
                                            .font(.system(size: 11, weight: .medium))
                                            .foregroundStyle(pal.textSecondary)
                                    }
                                }
                            }
                            .padding(.vertical, 7)
                        }
                    }
                }
            }
        }

        if isOn("task"), env.session.isLoggedIn, !todoTasks.isEmpty {
            let w = min(264.0, geo.size.width - 32)
            let taskHeight = widgetHeights["task"] ?? 92
            wpPlaced(
                id: "task",
                width: w,
                defaultOrigin: CGPoint(
                    x: geo.size.width - rightPad - w,
                    y: geo.size.height - layout.bottom - taskHeight
                ),
                geo: geo
            ) {
                WpCard(title: "待办", chip: pal.blob5, palette: pal, limit: layout.listLimit) {
                    let rows = Array(todoTasks.prefix(5))
                    VStack(spacing: 0) {
                        ForEach(rows, id: \.id) { tk in
                            if tk.id != rows.first?.id {
                                Rectangle().fill(pal.isWarm ? pal.line : pal.border).frame(height: 1)
                            }
                            HStack(alignment: .firstTextBaseline, spacing: 12) {
                                Text(tk.title)
                                    .font(.system(size: 13.5, weight: .semibold))
                                    .foregroundStyle(pal.text)
                                    .lineLimit(1)
                                Spacer(minLength: 0)
                                if tk.rewardType == "POINTS" {
                                    Text("奖励 \(tk.rewardPoints ?? 0) 积分")
                                        .font(.system(size: 11.5, weight: .semibold))
                                        .monospacedDigit()
                                        .foregroundStyle(pal.brand)
                                } else if tk.rewardType == "ITEM", let item = tk.rewardItem, !item.isEmpty {
                                    Text(item)
                                        .font(.system(size: 11.5, weight: .semibold))
                                        .foregroundStyle(pal.brand)
                                }
                            }
                            .padding(.vertical, 7)
                        }
                    }
                }
            }
        }

        if isOn("feed"), !feedItems.isEmpty {
            let w = min(288.0, geo.size.width - 32)
            wpPlaced(
                id: "feed",
                width: w,
                defaultOrigin: CGPoint(x: leftPad, y: narrow ? topPad : wpClamp(geo.size.height * 0.05, 20, 56)),
                geo: geo
            ) {
                WpCard(title: "家庭动态流", chip: pal.blob3, palette: pal) {
                    let rows = Array(feedItems.prefix(4))
                    VStack(spacing: 0) {
                        ForEach(rows, id: \.id) { item in
                            if item.id != rows.first?.id {
                                Rectangle().fill(pal.isWarm ? pal.line : pal.border).frame(height: 1)
                            }
                            VStack(alignment: .leading, spacing: 2) {
                                Text(wpFeedText(item))
                                    .font(.system(size: 13.5, weight: .semibold))
                                    .foregroundStyle(pal.text)
                                    .lineLimit(1)
                                Text(wpFeedTypeLabel(item.type))
                                    .font(.system(size: 11))
                                    .foregroundStyle(pal.textSecondary)
                            }
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .padding(.vertical, 7)
                        }
                    }
                }
            }
        }

        if isOn("plan"), !plans.isEmpty {
            let w = min(288.0, geo.size.width - 32)
            wpPlaced(
                id: "plan",
                width: w,
                defaultOrigin: CGPoint(x: leftPad, y: wpClamp(geo.size.height * 0.34, 190, 360)),
                geo: geo
            ) {
                WpCard(title: "家庭计划", chip: pal.blob5, palette: pal) {
                    let rows = Array(plans.prefix(4))
                    VStack(spacing: 0) {
                        ForEach(rows, id: \.id) { plan in
                            if plan.id != rows.first?.id {
                                Rectangle().fill(pal.isWarm ? pal.line : pal.border).frame(height: 1)
                            }
                            VStack(alignment: .leading, spacing: 2) {
                                Text(plan.title)
                                    .font(.system(size: 13.5, weight: .semibold))
                                    .foregroundStyle(pal.text)
                                    .lineLimit(1)
                                Text(wpPlanSub(plan))
                                    .font(.system(size: 11))
                                    .foregroundStyle(pal.textSecondary)
                                    .monospacedDigit()
                            }
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .padding(.vertical, 7)
                        }
                    }
                }
            }
        }

        if isOn("reminder"), !reminders.isEmpty {
            let w = min(288.0, geo.size.width - 32)
            wpPlaced(
                id: "reminder",
                width: w,
                defaultOrigin: CGPoint(
                    x: geo.size.width - rightPad - w,
                    y: wpClamp(geo.size.height * 0.27, 150, 290)
                ),
                geo: geo
            ) {
                WpCard(title: "提醒事项", chip: pal.blob1, palette: pal) {
                    let rows = Array(reminders.prefix(4))
                    VStack(spacing: 0) {
                        ForEach(rows, id: \.id) { item in
                            if item.id != rows.first?.id {
                                Rectangle().fill(pal.isWarm ? pal.line : pal.border).frame(height: 1)
                            }
                            VStack(alignment: .leading, spacing: 2) {
                                Text(item.title)
                                    .font(.system(size: 13.5, weight: .semibold))
                                    .foregroundStyle(pal.text)
                                    .lineLimit(1)
                                Text(wpRemindSub(item))
                                    .font(.system(size: 11))
                                    .foregroundStyle(pal.textSecondary)
                                    .monospacedDigit()
                            }
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .padding(.vertical, 7)
                        }
                    }
                }
            }
        }

        if isOn("book"), WarmHomeVisibility.canReadBook(env.session.user, isLoggedIn: env.session.isLoggedIn) {
            let w = min(306.0, geo.size.width - 32)
            wpPlaced(
                id: "book",
                width: w,
                defaultOrigin: CGPoint(
                    x: geo.size.width / 2 - 6 - w,
                    y: wpClamp(geo.size.height * 0.03, 20, 34)
                ),
                geo: geo
            ) {
                WpCard(title: "本月收支", chip: pal.blob4, palette: pal) {
                    if let summary = bookSummary, (summary.count ?? 0) > 0 {
                        HStack(alignment: .top, spacing: 12) {
                            bookNum(value: "+\(wpMoney(summary.income))", label: "收入", color: pal.brand, pal: pal)
                            bookNum(value: "−\(wpMoney(summary.expense))", label: "支出", color: pal.accent, pal: pal)
                            bookNum(value: wpMoney(summary.balance), label: "结余", color: pal.text, pal: pal)
                            Spacer(minLength: 0)
                        }
                    } else {
                        Text("本月还没有记账")
                            .font(.system(size: 11))
                            .foregroundStyle(pal.textSecondary)
                            .padding(.top, 2)
                    }
                }
            }
        }

        if isOn("points") {
            let w = min(306.0, geo.size.width - 32)
            wpPlaced(
                id: "points",
                width: w,
                defaultOrigin: CGPoint(
                    x: geo.size.width / 2 + 6,
                    y: wpClamp(geo.size.height * 0.03, 20, 34)
                ),
                geo: geo
            ) {
                WpCard(title: "积分", chip: pal.blob2, palette: pal) {
                    if let stats = pointsStats {
                        HStack(alignment: .firstTextBaseline, spacing: 10) {
                            Text("\(stats.balance ?? 0)")
                                .font(.system(size: 30, weight: .semibold))
                                .monospacedDigit()
                                .foregroundStyle(pal.text)
                            if let streak = stats.streak, streak > 0 {
                                Text("连续 \(streak) 天")
                                    .font(.system(size: 11.5))
                                    .foregroundStyle(pal.textSecondary)
                            }
                        }
                        if stats.checkedToday == true {
                            Text("今日已签")
                                .font(.system(size: 11))
                                .foregroundStyle(pal.textSecondary)
                                .padding(.top, 2)
                        } else {
                            Button {
                                Task { await doCheckin() }
                            } label: {
                                Text(checkingIn ? "签到中…" : "签到可领 \(stats.todayPoints ?? 5)")
                                    .font(.system(size: 11, weight: .semibold))
                                    .monospacedDigit()
                                    .foregroundStyle(pal.brand)
                                    .padding(.horizontal, 10)
                                    .padding(.vertical, 2)
                                    .background(pal.brand.opacity(0.12), in: Capsule())
                                    .overlay(Capsule().stroke(pal.border, lineWidth: 1))
                            }
                            .buttonStyle(.plain)
                            .disabled(checkingIn)
                            .opacity(checkingIn ? 0.6 : 1)
                            .padding(.top, 4)
                            .simultaneousGesture(DragGesture(minimumDistance: 0).onEnded { _ in showControls() })
                        }
                    } else {
                        Text("积分暂时读不到")
                            .font(.system(size: 11))
                            .foregroundStyle(pal.textSecondary)
                            .padding(.top, 2)
                    }
                }
            }
        }

        if isOn("kitchen") {
            let w = min(288.0, geo.size.width - 32)
            let originY: CGFloat = narrow
                ? min(geo.size.height - 180, max(190, geo.size.height * 0.56))
                : min(geo.size.height - 160, wpClamp(geo.size.height * 0.56, 590, 660))
            wpPlaced(
                id: "kitchen",
                width: w,
                defaultOrigin: CGPoint(x: leftPad, y: max(24, originY)),
                geo: geo
            ) {
                WpCard(title: "今日菜谱", chip: pal.blob3, palette: pal) {
                    if recipes.isEmpty {
                        Text("还没有菜谱")
                            .font(.system(size: 11))
                            .foregroundStyle(pal.textSecondary)
                            .padding(.top, 2)
                    } else {
                        let rows = Array(recipes.prefix(3))
                        VStack(spacing: 0) {
                            ForEach(rows, id: \.id) { recipe in
                                if recipe.id != rows.first?.id {
                                    Rectangle().fill(pal.isWarm ? pal.line : pal.border).frame(height: 1)
                                }
                                Text(recipe.name)
                                    .font(.system(size: 13.5, weight: .semibold))
                                    .foregroundStyle(pal.text)
                                    .lineLimit(1)
                                    .frame(maxWidth: .infinity, alignment: .leading)
                                    .padding(.vertical, 7)
                            }
                        }
                    }
                }
            }
        }

        if isOn("health"), env.session.isLoggedIn {
            let w = min(264.0, geo.size.width - 32)
            wpPlaced(
                id: "health",
                width: w,
                defaultOrigin: CGPoint(
                    x: geo.size.width - rightPad - w,
                    y: wpClamp(geo.size.height * 0.45, 468, 520)
                ),
                geo: geo
            ) {
                WpCard(title: "健康", chip: pal.blob1, palette: pal) {
                    if healthSummary?.hasData == true {
                        VStack(spacing: 0) {
                            healthRow(label: "昨晚睡眠", value: healthSleepText, pal: pal)
                            Rectangle().fill(pal.isWarm ? pal.line : pal.border).frame(height: 1)
                            healthRow(label: "今日步数", value: healthStepsText, pal: pal)
                        }
                    } else {
                        Text("还没有健康数据")
                            .font(.system(size: 11))
                            .foregroundStyle(pal.textSecondary)
                            .padding(.top, 2)
                    }
                }
            }
        }
    }

    private func bookNum(value: String, label: String, color: Color, pal: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(value)
                .font(.system(size: 17, weight: .semibold))
                .monospacedDigit()
                .foregroundStyle(color)
                .lineLimit(1)
                .minimumScaleFactor(0.7)
            Text(label)
                .font(.system(size: 10.5))
                .kerning(1.2)
                .foregroundStyle(pal.textSecondary)
        }
        .frame(minWidth: 0, alignment: .leading)
    }

    private func healthRow(label: String, value: String, pal: ThemePalette) -> some View {
        HStack(alignment: .firstTextBaseline, spacing: 12) {
            Text(label)
                .font(.system(size: 13.5, weight: .semibold))
                .foregroundStyle(pal.text)
            Spacer(minLength: 0)
            Text(value)
                .font(.system(size: 13, weight: .semibold))
                .monospacedDigit()
                .foregroundStyle(pal.text)
        }
        .padding(.vertical, 7)
    }

    private var healthToday: HealthSummaryDay? {
        healthSummary?.items?.last
    }

    private var healthSleepRow: HealthSummaryDay? {
        guard let items = healthSummary?.items else { return nil }
        for item in items.reversed() where item.sleepMin != nil { return item }
        return nil
    }

    private var healthSleepText: String {
        guard let row = healthSleepRow else { return "—" }
        return HealthCatalog.sleepText(row.sleepMin)
    }

    private var healthStepsText: String {
        guard let steps = healthToday?.steps else { return "—" }
        return "\(HealthCatalog.formatMetric("STEPS", steps)) 步"
    }

    // MARK: - 照片轮播

    private func photosWidget(stageWidth: CGFloat, pal: ThemePalette) -> some View {
        VStack(spacing: pal.isWarm ? 10 : 20) {
            ZStack {
                if pal.isWarm {
                    RoundedRectangle(cornerRadius: 6)
                        .fill(pal.cardSecondary)
                        .overlay(
                            Image("PaperGrain")
                                .resizable(resizingMode: .tile)
                                .opacity(0.9)
                                .clipShape(RoundedRectangle(cornerRadius: 6))
                        )
                        .overlay(
                            RoundedRectangle(cornerRadius: 6)
                                .stroke(pal.border, lineWidth: 1)
                        )
                        .shadow(color: Color(hex: 0x4A3520, opacity: 0.26), radius: 24, x: 0, y: 16)
                }

                ZStack {
                    if let photo = topPhoto {
                        RemoteImage(path: photo.url, contentMode: .fill, thumbnail: false)
                            .frame(width: stageWidth, height: stageWidth * 0.75)
                            .clipped()
                            .id(photo.id)
                            .transition(
                                .asymmetric(
                                    insertion: .move(edge: photoDirection > 0 ? .trailing : .leading)
                                        .combined(with: .opacity),
                                    removal: .move(edge: photoDirection > 0 ? .leading : .trailing)
                                        .combined(with: .opacity)
                                )
                            )
                    }
                    if photos.count > 1 {
                        HStack {
                            photoNavButton(system: "chevron.left") { prevPhoto() }
                            Spacer()
                            photoNavButton(system: "chevron.right") { nextPhoto() }
                        }
                        .padding(.horizontal, 10)
                        if photos.count <= 12 {
                            VStack {
                                Spacer()
                                HStack(spacing: 6) {
                                    ForEach(photos.indices, id: \.self) { idx in
                                        Button {
                                            goPhoto(idx)
                                        } label: {
                                            Circle()
                                                .fill(idx == photoIndex ? Color.white : Color.white.opacity(0.5))
                                                .frame(width: 7, height: 7)
                                                .shadow(color: Color.black.opacity(0.35), radius: 2, x: 0, y: 1)
                                                .scaleEffect(idx == photoIndex ? 1.25 : 1)
                                        }
                                        .buttonStyle(.plain)
                                    }
                                }
                                .padding(.bottom, 12)
                            }
                        } else {
                            VStack {
                                Spacer()
                                HStack {
                                    Spacer()
                                    Text("\(photoIndex + 1) / \(photos.count)")
                                        .font(.system(size: 11))
                                        .monospacedDigit()
                                        .foregroundStyle(Color.white)
                                        .padding(.horizontal, 8)
                                        .padding(.vertical, 2)
                                        .background(Color.black.opacity(0.38), in: Capsule())
                                }
                                .padding(.trailing, 12)
                                .padding(.bottom, 10)
                            }
                        }
                    }
                }
                .frame(width: stageWidth, height: stageWidth * 0.75)
                .clipShape(RoundedRectangle(cornerRadius: pal.isWarm ? 3 : 14))
                .background(pal.isWarm ? pal.card : pal.border.opacity(0.5))
                .overlay(
                    RoundedRectangle(cornerRadius: pal.isWarm ? 3 : 14)
                        .stroke(pal.isWarm ? Color.clear : Color.white.opacity(0.12), lineWidth: 1)
                )
                .shadow(
                    color: pal.isWarm ? Color(hex: 0x4A3520, opacity: 0.26) : Color.black.opacity(0.24),
                    radius: pal.isWarm ? 15 : 23,
                    x: 0,
                    y: pal.isWarm ? 14 : 18
                )
                .padding(pal.isWarm ? EdgeInsets(top: 16, leading: 24, bottom: 13, trailing: 16) : EdgeInsets())
            }
            // 纸纹底的弹性矩形必须同时约束高度，否则会把照片拉到屏幕底部。
            .frame(width: pal.isWarm ? stageWidth + 40 : stageWidth,
                   height: stageWidth * 0.75 + (pal.isWarm ? 29 : 0))
            .overlay(alignment: .leading) {
                if pal.isWarm {
                    Rectangle()
                        .fill(pal.cardSecondary)
                        .frame(width: 11)
                        .overlay(
                            Image("AlbumBookcloth")
                                .resizable(resizingMode: .tile)
                                .blendMode(.softLight)
                                .opacity(1)
                        )
                        .clipped()
                        .padding(.vertical, 0)
                }
            }

            if let caption = topPhoto?.description, !caption.isEmpty {
                if pal.isWarm {
                    VStack(spacing: 6) {
                        Rectangle().fill(pal.line).frame(width: 20, height: 1)
                        Text(caption)
                            .font(.system(size: 12.5))
                            .kerning(1.0)
                            .foregroundStyle(pal.textSecondary)
                            .lineLimit(1)
                            .truncationMode(.tail)
                    }
                    .frame(maxWidth: stageWidth)
                } else {
                    Text(caption)
                        .font(.system(size: 13))
                        .foregroundStyle(Color.white)
                        .lineLimit(1)
                        .truncationMode(.tail)
                        .padding(.horizontal, 18)
                        .padding(.vertical, 7)
                        .background(Color.black.opacity(0.38), in: Capsule())
                        .frame(maxWidth: stageWidth)
                }
            }
        }
        .animation(.easeInOut(duration: 0.45), value: photoIndex)
    }

    private func photoNavButton(system: String, action: @escaping () -> Void) -> some View {
        Button {
            action()
        } label: {
            Image(systemName: system)
                .font(.system(size: 13, weight: .semibold))
                .foregroundStyle(Color.white)
                .frame(width: 28, height: 28)
                .background(Color.black.opacity(0.35), in: Circle())
                .opacity(0.7)
        }
        .buttonStyle(.plain)
        .accessibilityLabel(system == "chevron.left" ? "上一张" : "下一张")
    }

    private func nextPhoto() {
        let n = photos.count
        guard n >= 2 else { return }
        photoDirection = 1
        photoIndex = (photoIndex + 1) % n
    }

    private func prevPhoto() {
        let n = photos.count
        guard n >= 2 else { return }
        photoDirection = -1
        photoIndex = (photoIndex - 1 + n) % n
    }

    private func goPhoto(_ index: Int) {
        guard index != photoIndex, photos.indices.contains(index) else { return }
        photoDirection = index > photoIndex ? 1 : -1
        photoIndex = index
    }

    // MARK: - 小组件定位与拖拽

    private func wpPlaced<Content: View>(
        id: String,
        width: CGFloat,
        defaultOrigin: CGPoint,
        geo: GeometryProxy,
        @ViewBuilder content: () -> Content
    ) -> some View {
        let stored = widgetPositions[id]
        let layout = WallpaperLayout(size: geo.size)
        let widget = CGSize(width: width, height: widgetHeights[id] ?? 48)
        let origin = layout.bounded(stored ?? defaultOrigin, widget: widget)
        let active = dragId == id
        let offsetX = active ? dragDelta.width : 0
        let offsetY = active ? dragDelta.height : 0
        let location = layout.bounded(CGPoint(x: origin.x + offsetX, y: origin.y + offsetY), widget: widget)
        return content()
            .frame(width: width, alignment: .leading)
            .background {
                GeometryReader { proxy in
                    Color.clear.onChange(of: proxy.size.height, initial: true) { _, height in
                        if height > 0 { widgetHeights[id] = height }
                    }
                }
            }
            .contentShape(Rectangle())
            .gesture(
                DragGesture(minimumDistance: 6)
                    .onChanged { value in
                        if dragId != id {
                            dragId = id
                            dragBase = origin
                        }
                        dragDelta = value.translation
                    }
                    .onEnded { value in
                        let next = CGPoint(x: dragBase.x + value.translation.width, y: dragBase.y + value.translation.height)
                        widgetPositions[id] = layout.bounded(next, widget: widget)
                        savePositions()
                        dragId = ""
                        dragDelta = .zero
                    }
            )
            .scaleEffect(active ? 1.02 : 1, anchor: .topLeading)
            .offset(x: location.x, y: location.y)
            .zIndex(active ? 60 : 30)
    }

    private func savePositions() {
        var obj: [String: [String: Double]] = [:]
        for (id, point) in widgetPositions {
            obj[id] = ["x": point.x, "y": point.y]
        }
        if let data = try? JSONSerialization.data(withJSONObject: obj),
           let raw = String(data: data, encoding: .utf8) {
            UserDefaults.standard.set(raw, forKey: wpWidgetPosKey)
        }
    }

    // MARK: - 角落控件与组件面板

    private func controlsLayer(geo: GeometryProxy, pal: ThemePalette) -> some View {
        let narrow = geo.size.width <= 768
        let pad: CGFloat = narrow ? 12 : wpClamp(geo.size.width * 0.04, 24, 64)
        let layout = WallpaperLayout(size: geo.size, safeTop: geo.safeAreaInsets.top)
        return VStack(alignment: .trailing, spacing: 10) {
            if panelOpen {
                widgetPanel(pal: pal)
            }
            HStack(spacing: narrow ? 5 : 10) {
                if canGoBack {
                    Button {
                        dismiss()
                    } label: {
                        Image(systemName: "chevron.left")
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundStyle(pal.textSecondary)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 7)
                            .background(segmentBackground(pal: pal), in: RoundedRectangle(cornerRadius: 12))
                            .overlay(RoundedRectangle(cornerRadius: 12).stroke(pal.border, lineWidth: 1))
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("返回")
                }
                HStack(spacing: 2) {
                    ForEach(IhomyThemeID.allCases) { theme in
                        segButton(theme.title, on: activeTheme == theme) {
                            pref.theme = theme.rawValue
                            saveThemePref()
                        }
                    }
                }
                .padding(3)
                .background(segmentBackground(pal: pal), in: RoundedRectangle(cornerRadius: 12))
                .overlay(RoundedRectangle(cornerRadius: 12).stroke(pal.border, lineWidth: 1))

                HStack(spacing: 2) {
                    segButton("自动", on: pref.autoMode) {
                        pref.autoMode = true
                        saveThemePref()
                    }
                    segButton("晨", on: !pref.autoMode && pref.mode == "dawn") {
                        pref.autoMode = false
                        pref.mode = "dawn"
                        saveThemePref()
                    }
                    segButton("暮", on: !pref.autoMode && pref.mode == "dusk") {
                        pref.autoMode = false
                        pref.mode = "dusk"
                        saveThemePref()
                    }
                }
                .padding(3)
                .background(segmentBackground(pal: pal), in: RoundedRectangle(cornerRadius: 12))
                .overlay(RoundedRectangle(cornerRadius: 12).stroke(pal.border, lineWidth: 1))

                Button {
                    panelOpen.toggle()
                    showControls()
                } label: {
                    Text("组件")
                        .font(.system(size: 12.5, weight: .semibold))
                        .foregroundStyle(panelOpen ? pal.brandText : pal.textSecondary)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 6)
                        .background(panelOpen ? pal.brand : Color.clear, in: RoundedRectangle(cornerRadius: 9))
                }
                .buttonStyle(.plain)
                .padding(3)
                .background(segmentBackground(pal: pal), in: RoundedRectangle(cornerRadius: 12))
                .overlay(RoundedRectangle(cornerRadius: 12).stroke(pal.border, lineWidth: 1))
            }
        }
        .padding(narrow ? EdgeInsets(top: layout.controlsTop, leading: pad, bottom: 0, trailing: pad) : EdgeInsets(top: 0, leading: pad, bottom: pad, trailing: pad))
        .frame(
            width: geo.size.width,
            height: geo.size.height,
            alignment: narrow ? .topTrailing : .bottomTrailing
        )
        .opacity(controlsVisible ? 1 : 0)
        .offset(y: controlsVisible ? 0 : 6)
        .animation(.easeInOut(duration: 0.45), value: controlsVisible)
        .allowsHitTesting(controlsVisible)
    }

    private func segmentBackground(pal: ThemePalette) -> AnyShapeStyle {
        if pal.isWarm {
            return AnyShapeStyle(pal.cardSecondary)
        }
        return AnyShapeStyle(pal.card.opacity(0.74))
    }

    private func segButton(_ label: String, on: Bool, action: @escaping () -> Void) -> some View {
        let pal = palette
        return Button(action: action) {
            Text(label)
                .font(.system(size: 12.5, weight: .semibold))
                .foregroundStyle(on ? pal.brandText : pal.textSecondary)
                .lineLimit(1)
                .minimumScaleFactor(0.82)
                .padding(.horizontal, 6)
                .padding(.vertical, 6)
                .background(on ? pal.brand : Color.clear, in: RoundedRectangle(cornerRadius: 9))
        }
        .buttonStyle(.plain)
    }

    private func widgetPanel(pal: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            Text("壁纸组件")
                .font(.system(size: 11, weight: .semibold))
                .kerning(1.4)
                .foregroundStyle(pal.textSecondary)
                .padding(.horizontal, 6)
                .padding(.top, 2)
                .padding(.bottom, 6)
            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    ForEach(wpWidgetDefs) { widget in
                        let on = isOn(widget.id)
                        Button {
                            toggleWidget(widget.id)
                        } label: {
                            HStack(spacing: 8) {
                                Text(on ? "✓" : "＋")
                                    .font(.system(size: 12, weight: .bold))
                                    .foregroundStyle(on ? pal.leafInk : pal.textSecondary)
                                    .frame(width: 14)
                                Text(widget.label)
                                    .font(.system(size: 12.5))
                                    .foregroundStyle(on ? pal.text : pal.textSecondary)
                            }
                            .padding(.horizontal, 8)
                            .padding(.vertical, 7)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
            .frame(maxHeight: 460)
        }
        .padding(8)
        .frame(minWidth: 140)
        .background(
            Group {
                if pal.isWarm {
                    WarmPaperSurfaceBackground(palette: pal)
                } else {
                    pal.card.opacity(0.86)
                }
            }
            .clipShape(RoundedRectangle(cornerRadius: pal.isWarm ? 8 : 12))
        )
        .overlay(
            RoundedRectangle(cornerRadius: pal.isWarm ? 8 : 12)
                .stroke(pal.border, lineWidth: 1)
        )
        .shadow(color: Color.black.opacity(0.18), radius: 20, x: 0, y: 14)
    }

    private func showControls() {
        controlsVisible = true
        controlsTask?.cancel()
        let delay: UInt64 = panelOpen ? 15_000_000_000 : 2_200_000_000
        controlsTask = Task { @MainActor in
            do {
                try await Task.sleep(nanoseconds: delay)
            } catch {
                return
            }
            guard !Task.isCancelled else { return }
            if panelOpen { panelOpen = false }
            controlsVisible = false
        }
    }

    private var canGoBack: Bool {
        !env.router.mobilePath.isEmpty || !env.router.desktopPath.isEmpty
    }

    private func saveThemePref() {
        let prefValue = WpThemePref(theme: pref.theme, mode: pref.mode, autoMode: pref.autoMode)
        if let data = try? JSONEncoder().encode(prefValue),
           let raw = String(data: data, encoding: .utf8) {
            UserDefaults.standard.set(raw, forKey: wpThemeKey)
        }
    }

    // MARK: - 未登录登录卡

    private func loginCard(pal: ThemePalette) -> some View {
        ZStack {
            Color.black.opacity(0.3).ignoresSafeArea()
            VStack(alignment: .leading, spacing: 12) {
                Text("ihomy")
                    .font(.system(size: 22, weight: .semibold))
                    .kerning(0.9)
                    .foregroundStyle(pal.text)
                Text("登录后显示家人照片、纪念日与待办(本页只读)")
                    .font(.system(size: 12.5))
                    .foregroundStyle(pal.textSecondary)
                    .padding(.bottom, 4)
                wpInputField("邮箱", text: $email, secure: false)
                    .keyboardType(.emailAddress)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                wpInputField("密码", text: $password, secure: true)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                HStack(spacing: 10) {
                    wpInputField("验证码", text: $captchaCode, secure: false)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                    Button {
                        Task { await loadCaptcha() }
                    } label: {
                        Group {
                            if let image = captchaImage {
                                Image(uiImage: image)
                                    .resizable()
                                    .aspectRatio(contentMode: .fill)
                            } else {
                                Text("点击刷新")
                                    .font(.system(size: 11))
                                    .foregroundStyle(pal.textSecondary)
                            }
                        }
                        .frame(width: 108, height: 40)
                        .clipShape(RoundedRectangle(cornerRadius: 8))
                        .overlay(RoundedRectangle(cornerRadius: 8).stroke(pal.border, lineWidth: 1))
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("点击刷新")
                }
                if !loginError.isEmpty {
                    Text(loginError)
                        .font(.system(size: 12.5))
                        .foregroundStyle(pal.accent)
                }
                Button {
                    Task { await doLogin() }
                } label: {
                    Text(loggingIn ? "登录中…" : "登录")
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(pal.brandText)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 11)
                        .background(pal.brand, in: RoundedRectangle(cornerRadius: 12))
                }
                .buttonStyle(.plain)
                .disabled(loggingIn)
                .opacity(loggingIn ? 0.6 : 1)
            }
            .padding(.horizontal, 26)
            .padding(.top, 30)
            .padding(.bottom, 24)
            .frame(width: min(360, UIScreen.main.bounds.width * 0.92), alignment: .leading)
            .background(
                Group {
                    if pal.isWarm {
                        WarmPaperSurfaceBackground(palette: pal)
                    } else {
                        pal.card
                    }
                }
                .clipShape(RoundedRectangle(cornerRadius: pal.isWarm ? 18 : 16))
            )
            .overlay(
                RoundedRectangle(cornerRadius: pal.isWarm ? 18 : 16)
                    .stroke(pal.border, lineWidth: 1)
            )
            .shadow(color: Color.black.opacity(0.24), radius: 26, x: 0, y: 18)
        }
        .zIndex(90)
    }

    private func wpInputField(_ placeholder: String, text: Binding<String>, secure: Bool) -> some View {
        let pal = palette
        return Group {
            if secure {
                SecureField("", text: text, prompt: Text(placeholder).foregroundStyle(pal.textTertiary))
            } else {
                TextField("", text: text, prompt: Text(placeholder).foregroundStyle(pal.textTertiary))
            }
        }
        .font(.system(size: 14))
        .foregroundStyle(pal.text)
        .padding(.horizontal, 12)
        .padding(.vertical, 10)
        .background(pal.cardSecondary, in: RoundedRectangle(cornerRadius: 10))
        .overlay(RoundedRectangle(cornerRadius: 10).stroke(pal.border, lineWidth: 1))
    }

    // MARK: - 数据加载

    private func isOn(_ id: String) -> Bool {
        enabledWidgets.contains(id)
    }

    private func loadWeather() async {
        let detail: WeatherDetail?
        if env.session.isLoggedIn {
            detail = try? await env.api.get("/public/weather/detail")
        } else {
            detail = try? await env.http.get("/public/weather/detail")
        }
        weatherDetail = detail
        await weatherBg.load(env: env, detail: detail)
    }

    private func enterLoggedIn() async {
        await loadPhotos()
        await loadTodos()
        await syncWidgets()
        await loadWidgetData()
    }

    private func resetSessionData() {
        photos = []
        photoIndex = 0
        familyName = ""
        anniEvents = []
        todoTasks = []
        feedItems = []
        plans = []
        reminders = []
        bookSummary = nil
        pointsStats = nil
        recipes = []
        healthSummary = nil
    }

    private func loadPhotos() async {
        guard env.session.isLoggedIn else { return }
        let scope = env.session.familyScopeKey
        guard let home: WarmPublicHome = try? await env.api.get("/public/home"),
              !Task.isCancelled, env.session.familyScopeKey == scope else { return }
        photos = (home.photos ?? []).filter { !$0.url.isEmpty }
        if photoIndex >= photos.count { photoIndex = 0 }
        familyName = home.family?.name ?? ""
        anniEvents = Array((home.stats?.upcomingEvents ?? []).prefix(5))
    }

    private func loadTodos() async {
        guard env.session.isLoggedIn else { return }
        let scope = env.session.familyScopeKey
        guard let list: WarmTaskList = try? await env.api.get("/task/list"),
              !Task.isCancelled, env.session.familyScopeKey == scope else { return }
        let filtered = list.items
            .filter { $0.status == "IN_PROGRESS" || $0.status == "OPEN" }
            .enumerated()
            .sorted { a, b in
                let sa = a.element.status == "IN_PROGRESS" ? 0 : 1
                let sb = b.element.status == "IN_PROGRESS" ? 0 : 1
                if sa != sb { return sa < sb }
                return a.offset < b.offset
            }
            .prefix(5)
            .map(\.element)
        todoTasks = Array(filtered)
    }

    private func syncWidgets() async {
        prefSync.environment = env
        enabledWidgets = wpLoadWidgets(prefSync.readPref(wpWidgetsKey))
        guard let remote = await prefSync.syncPref(localKey: wpWidgetsKey, serverKey: wpWidgetsPref, env: env),
              let data = remote.data(using: .utf8),
              let arr = try? JSONDecoder().decode([String].self, from: data) else { return }
        enabledWidgets = arr.filter { wpWidgetIds.contains($0) }
    }

    private func saveWidgets() {
        if let data = try? JSONEncoder().encode(enabledWidgets),
           let raw = String(data: data, encoding: .utf8) {
            prefSync.writePref(localKey: wpWidgetsKey, serverKey: wpWidgetsPref, value: raw)
        }
    }

    private func toggleWidget(_ id: String) {
        if let idx = enabledWidgets.firstIndex(of: id) {
            enabledWidgets.remove(at: idx)
        } else {
            enabledWidgets.append(id)
            Task { await loadWidgetData(only: id) }
        }
        saveWidgets()
    }

    private func loadWidgetData(only: String? = nil) async {
        guard env.session.isLoggedIn else { return }
        if (only == nil || only == "feed"), isOn("feed") {
            let list: [FeedItem]? = try? await env.api.get(
                "/home/feed",
                query: [URLQueryItem(name: "limit", value: "8")]
            )
            feedItems = Array((list ?? []).prefix(4))
        }
        if (only == nil || only == "plan"), isOn("plan") {
            let list: [PlanItem]? = try? await env.api.get("/plan/list")
            plans = Array(
                (list ?? [])
                    .filter { $0.status == "ACTIVE" }
                    .sorted { ($0.targetDate ?? "9999") < ($1.targetDate ?? "9999") }
                    .prefix(4)
            )
        }
        if (only == nil || only == "reminder"), isOn("reminder") {
            let list: [ReminderItem]? = try? await env.api.get("/reminder/list")
            reminders = Array(
                (list ?? [])
                    .filter { ($0.done ?? 0) != 1 && !($0.readOnly ?? false) }
                    .sorted { a, b in
                        wpRemindSortKey(a) < wpRemindSortKey(b)
                    }
                    .prefix(4)
            )
        }
        if (only == nil || only == "book"), isOn("book"),
           WarmHomeVisibility.canReadBook(env.session.user, isLoggedIn: env.session.isLoggedIn) {
            bookSummary = try? await env.api.get("/book/summary")
        }
        if (only == nil || only == "points"), isOn("points") {
            pointsStats = try? await env.api.get("/points/stats")
        }
        if (only == nil || only == "kitchen"), isOn("kitchen") {
            let menu: KitchenMenuResponse? = try? await env.api.get("/kitchen/menu")
            recipes = Array((menu?.todayRecommend ?? []).prefix(3))
        }
        if (only == nil || only == "health"), isOn("health") {
            healthSummary = try? await env.api.get(
                "/health/summary",
                query: [URLQueryItem(name: "days", value: "7")]
            )
        }
    }

    private func doCheckin() async {
        if checkingIn || pointsStats?.checkedToday == true { return }
        checkingIn = true
        defer { checkingIn = false }
        do {
            let res: PointsCheckinResult = try await env.api.post("/points/checkin", body: EmptyBody())
            var next = pointsStats ?? PointsStats.empty
            next.balance = res.balance ?? next.balance ?? 0
            next.streak = res.streak ?? next.streak ?? 0
            next.checkedToday = true
            next.todayPoints = 0
            pointsStats = next
        } catch {
            if let stats: PointsStats = try? await env.api.get("/points/stats") {
                pointsStats = stats
            }
        }
    }

    // MARK: - 登录

    private func loadCaptcha() async {
        do {
            let response = try await env.session.fetchCaptcha()
            captcha = response
            captchaImage = wpDecodeImage(response.image)
            if !loginError.isEmpty { loginError = "" }
        } catch {
            captcha = nil
            captchaImage = nil
            loginError = "验证码加载失败,点击图片重试"
        }
    }

    private func doLogin() async {
        if loggingIn { return }
        loginError = ""
        let trimmedEmail = email.trimmingCharacters(in: .whitespacesAndNewlines)
        let trimmedCaptcha = captchaCode.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmedEmail.isEmpty, !password.isEmpty, !trimmedCaptcha.isEmpty else {
            loginError = "请填写邮箱、密码与验证码"
            return
        }
        loggingIn = true
        defer { loggingIn = false }
        do {
            _ = try await env.session.login(
                email: trimmedEmail,
                password: password,
                captchaId: captcha?.captchaId ?? "",
                captchaCode: trimmedCaptcha
            )
            password = ""
            captchaCode = ""
            await enterLoggedIn()
        } catch {
            loginError = "登录失败,请检查邮箱密码与验证码"
            captchaCode = ""
            await loadCaptcha()
        }
    }
}

// MARK: - 辅助视图

/// 壁纸小组件卡片:暖居走纸面承托,其余主题走半透明卡。
private struct WpCard<Content: View>: View {
    let title: String
    let chip: Color
    let palette: ThemePalette
    let content: () -> Content
    let limit: CGFloat?
    @State private var contentHeight: CGFloat = 0

    init(title: String, chip: Color, palette: ThemePalette, limit: CGFloat? = nil, @ViewBuilder content: @escaping () -> Content) {
        self.limit = limit
        self.title = title
        self.chip = chip
        self.palette = palette
        self.content = content
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack(spacing: 8) {
                if palette.isWarm {
                    RoundedRectangle(cornerRadius: 2)
                        .fill(chip.opacity(0.9))
                        .frame(width: 3, height: 11)
                }
                Text(title)
                    .font(.system(size: palette.isWarm ? 12.5 : 11.5, weight: .semibold))
                    .kerning(palette.isWarm ? 0.2 : 1.4)
                    .foregroundStyle(palette.isWarm ? palette.text : palette.textSecondary)
            }
            .padding(.bottom, palette.isWarm ? 6 : 4)
            if let limit {
                let cap = max(32, limit - (palette.isWarm ? 52 : 42))
                ScrollView {
                    content()
                        .background {
                            GeometryReader { proxy in
                                Color.clear.onChange(of: proxy.size.height, initial: true) { _, height in
                                    contentHeight = height
                                }
                            }
                        }
                }
                .frame(height: contentHeight > 0 ? min(contentHeight, cap) : cap)
                .scrollDisabled(contentHeight <= cap)
            } else {
                content()
            }
        }
        .padding(.horizontal, palette.isWarm ? 18 : 16)
        .padding(.top, palette.isWarm ? 16 : 12)
        .padding(.bottom, palette.isWarm ? 14 : 10)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background {
            if palette.isWarm {
                WarmPaperSurfaceBackground(palette: palette)
                    .clipShape(RoundedRectangle(cornerRadius: 5))
                    .overlay(RoundedRectangle(cornerRadius: 5).stroke(palette.border, lineWidth: 1))
                    .shadow(color: Color.black.opacity(0.16), radius: 16, x: 0, y: 10)
            } else {
                RoundedRectangle(cornerRadius: 16)
                    .fill(palette.card.opacity(0.82))
                    .overlay(RoundedRectangle(cornerRadius: 16).stroke(palette.border, lineWidth: 1))
                    .shadow(color: Color.black.opacity(0.16), radius: 20, x: 0, y: 14)
            }
        }
    }
}

// MARK: - 文案与格式化辅助

private func wpClamp(_ value: CGFloat, _ low: CGFloat, _ high: CGFloat) -> CGFloat {
    min(max(value, low), max(low, high))
}

private func wpDecodeImage(_ dataURL: String) -> UIImage? {
    let base64: String
    if let comma = dataURL.firstIndex(of: ",") {
        base64 = String(dataURL[dataURL.index(after: comma)...])
    } else {
        base64 = dataURL
    }
    guard let data = Data(base64Encoded: base64) else { return nil }
    return UIImage(data: data)
}

private func wpEventDate(_ date: Date) -> String {
    let comps = Calendar.current.dateComponents([.month, .day], from: date)
    return "\(comps.month ?? 1)月\(comps.day ?? 1)日"
}

private func wpWeekday(_ date: Date) -> String {
    let names = ["周日", "周一", "周二", "周三", "周四", "周五", "周六"]
    let weekday = Calendar.current.component(.weekday, from: date)
    let index = max(0, min(6, weekday - 1))
    return names[index]
}

private func wpFmtEventDate(_ iso: String) -> String {
    let parts = iso.prefix(10).split(separator: "-")
    guard parts.count >= 3, let month = Int(parts[1]), let day = Int(parts[2]) else { return iso }
    return "\(month)月\(day)日"
}

private func wpMoney(_ value: Double?) -> String {
    let number = value ?? 0
    let formatter = NumberFormatter()
    formatter.locale = Locale(identifier: "zh_CN")
    formatter.numberStyle = .decimal
    let hasFraction = abs(number.truncatingRemainder(dividingBy: 1)) > 0.0001
    formatter.minimumFractionDigits = hasFraction ? 2 : 0
    formatter.maximumFractionDigits = hasFraction ? 2 : 0
    return formatter.string(from: NSNumber(value: number)) ?? String(format: "%.2f", number)
}

private func wpFeedTypeLabel(_ type: String) -> String {
    switch type {
    case "blog": return "博客"
    case "diary": return "日记"
    case "photo": return "照片"
    case "video": return "放映厅"
    case "wish": return "愿望"
    case "task": return "任务"
    case "recipe": return "菜谱"
    case "book": return "书架"
    default: return ""
    }
}

private func wpFeedText(_ item: FeedItem) -> String {
    if item.type == "photo" { return "\(item.count ?? 0) 张照片" }
    if item.type == "diary" { return String((item.content ?? "").prefix(40)) }
    if let title = item.title, !title.isEmpty { return title }
    return item.summary ?? ""
}

private func wpPlanSub(_ plan: PlanItem) -> String {
    var parts: [String] = []
    if let date = plan.targetDate, !date.isEmpty { parts.append(wpFmtEventDate(date)) }
    if let total = plan.totalCount, total > 0 {
        parts.append("\(plan.doneCount ?? 0)/\(total)")
    }
    return parts.joined(separator: " · ")
}

private func wpRemindSortKey(_ item: ReminderItem) -> String {
    item.remindDate + (item.remindTime ?? "")
}

private func wpRemindSub(_ item: ReminderItem) -> String {
    let when: String
    switch item.repeatType {
    case "DAILY": when = "每日"
    case "WEEKLY": when = "每周"
    case "MONTHLY": when = "每月"
    default: when = wpFmtEventDate(item.remindDate)
    }
    let time = String((item.remindTime ?? "").prefix(5))
    return [when, time].filter { !$0.isEmpty }.joined(separator: " ")
}
