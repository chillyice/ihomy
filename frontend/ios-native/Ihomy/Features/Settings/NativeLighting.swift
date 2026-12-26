import SwiftUI

private struct IhomyGlassEnabledKey: EnvironmentKey {
    static let defaultValue = true
}

extension EnvironmentValues {
    var ihomyGlassEnabled: Bool {
        get { self[IhomyGlassEnabledKey.self] }
        set { self[IhomyGlassEnabledKey.self] = newValue }
    }
}

/// 仅使用站点日表。跨过次日零点时不沿用昨日最后一个时隙。
extension WeatherSunInfo {
    func lightingSlot(at date: Date) -> WeatherSolarSlot? {
        let now = date.timeIntervalSince1970 * 1000
        guard let start = allSlots.first?.epochMillis else { return current }
        guard now >= start, now < (nextMidnight?.epochMillis ?? start + 86_400_000) else { return nil }
        return allSlots.last { ($0.epochMillis ?? .infinity) <= now } ?? current
    }
}

struct NativeLighting: View {
    @Environment(AppEnvironment.self) private var env
    let prefs: SettingsLightPrefs
    @Binding var idle: Bool
    let lastActivity: () -> ContinuousClock.Instant
    @State private var sun: WeatherSunInfo?
    @State private var sky: WarmWeather?
    @State private var sampledAt = Date()
    @State private var locationRevision = 0

    nonisolated static func visible(on path: String) -> Bool {
        let clean = path.prefix { $0 != "?" && $0 != "#" }
        let parts = clean.split(separator: "/")
        guard let first = parts.first else { return true }
        switch first {
        case "games", "cinema": return parts.count <= 1
        case "diary": return !clean.hasPrefix("/diary/book/")
        case "tools": return parts.count < 2 || !["gba", "light-lab"].contains(String(parts[1]))
        case "blog": return parts.count != 2 || parts.last == "edit" || parts.last == "new"
        case "kitchen": return parts.count != 3 || parts[1] != "recipe" || parts.last == "edit" || parts.last == "new"
        case "chat", "vault", "ops", "kada", "bit-pouch", "wallpaper": return false
        default: return true
        }
    }

    var body: some View {
        let needsSun = prefs.shadowEnabled || prefs.lampMode == "auto"
        LightingCanvas(
            prefs: prefs, slot: sun?.lightingSlot(at: sampledAt),
            noon: sun?.allSlots.compactMap(\.altitude).max() ?? DaylightProjection.equinox,
            weather: prefs.weatherEffectEnabled ? sky?.condition : nil, idle: idle
        )
        .onReceive(NotificationCenter.default.publisher(for: .ihomyWeatherLocationChanged)) { event in
            guard event.object as? String == env.session.familyScopeKey else { return }
            locationRevision += 1
            sun = nil
            sky = nil
        }
        .task(id: "\(locationRevision):\(needsSun):\(prefs.weatherEffectEnabled)") {
            guard needsSun || prefs.weatherEffectEnabled else { return }
            // 在两个时隙之间不重绘。天气十分钟、日表一小时更新；切走、锁屏或退后台即取消。
            var sunChecked = Date.distantPast
            var skyChecked = Date.distantPast
            while !Task.isCancelled {
                let now = Date()
                let checkSun = needsSun && (now.timeIntervalSince(sunChecked) >= 3600 || sun?.lightingSlot(at: now) == nil)
                let checkSky = prefs.weatherEffectEnabled && now.timeIntervalSince(skyChecked) >= 600
                async let solar: WeatherSunInfo? = fetchSun(if: checkSun)
                async let weather: WarmWeather? = fetchWeather(if: checkSky)
                let (nextSun, nextSky) = await (solar, weather)
                guard !Task.isCancelled else { return }
                if checkSun {
                    sunChecked = now
                    if let nextSun { sun = nextSun }
                }
                if checkSky {
                    skyChecked = now
                    sky = nextSky
                }
                sampledAt = now
                let wait = 300 - now.timeIntervalSince1970.truncatingRemainder(dividingBy: 300)
                try? await Task.sleep(for: .seconds(max(1, wait)))
            }
        }
        .task(id: prefs.lampMode == "auto" && !idle ? prefs.lampIdleMinutes : 0) {
            guard prefs.lampMode == "auto", !idle else { return }
            let delay = Duration.seconds(prefs.lampIdleMinutes * 60)
            while !Task.isCancelled {
                let deadline = lastActivity().advanced(by: delay)
                if deadline <= .now { idle = true; break }
                try? await ContinuousClock().sleep(until: deadline)
            }
        }
    }

    private func fetchSun(if enabled: Bool) async -> WeatherSunInfo? {
        guard enabled else { return nil }
        if !env.session.isLoggedIn { return try? await env.http.get("/public/sun-info") }
        return try? await env.api.get("/public/sun-info")
    }

    private func fetchWeather(if enabled: Bool) async -> WarmWeather? {
        guard enabled else { return nil }
        if !env.session.isLoggedIn { return try? await env.http.get("/public/weather") }
        return try? await env.api.get("/public/weather")
    }
}

/// 低频采样的静态画布，不申请定位或使用逐帧计时器。测试与主界面使用同一份投影。
private struct LightingCanvas: View {
    @Environment(AppEnvironment.self) private var env
    let prefs: SettingsLightPrefs
    let slot: WeatherSolarSlot?
    let noon: Double
    let weather: String?
    let idle: Bool

    var body: some View {
        let warm = env.theme.theme == .warm
        let dark = env.theme.mode == .dusk
        let condition = weather?.lowercased() ?? ""
        let altitude = slot?.altitude ?? (dark ? -12 : 35)
        let azimuth = (slot?.azimuth ?? 180) * Double.pi / 180
        let side = CGFloat(sin(azimuth) * (prefs.projectionStandard == "real" ? 1 : 0.72))
        let dim = Self.daylight(condition)
        let power = Self.lampPower(prefs, idle: idle, altitude: altitude, dim: dim)

        Canvas { context, size in
            let width = size.width, height = size.height
            let radius = max(1, width, height)
            let full = Path(CGRect(origin: .zero, size: size))
            func glow(_ color: Color, _ alpha: Double, _ x: CGFloat, _ y: CGFloat, _ scale: CGFloat) -> GraphicsContext.Shading {
                .radialGradient(Gradient(colors: [color.opacity(alpha), color.opacity(0)]),
                                center: CGPoint(x: x * width, y: y * height), startRadius: 0, endRadius: radius * scale)
            }

            if !warm && prefs.blobsEnabled {
                context.fill(full, with: glow(Color(hex: 0x96C5AF), 0.08, 0, 0, 0.48))
                context.fill(full, with: glow(Color(hex: 0xFFB184), 0.06, 1, 0.7, 0.5))
            }
            if prefs.shadowEnabled, slot != nil {
                let daylight = min(1, max(0, altitude / 12))
                let depth = prefs.shadowDepth
                let tint = altitude < 0 ? Color(hex: 0x425584) : Color(hex: 0xFFCF84)
                context.fill(full, with: glow(tint, dark ? 0.05 : 0.08, 0.5, 0, 0.84))
                if daylight > 0 {
                    context.fill(full, with: glow(.yellow, 0.10 * daylight * dim, 0.5 + side * 0.5, 0, 0.62))
                }
                if warm && daylight > 0 && depth > 0,
                   let projection = DaylightProjection(width: width, height: height, altitude: altitude,
                                                        azimuth: slot?.azimuth ?? 180, noon: noon,
                                                        real: prefs.projectionStandard == "real") {
                    let shade = DaylightProjection.shade(altitude: altitude, depth: depth, condition: condition)
                    if shade > 0 {
                        // 只在隔离图层内挖出透光区域，不影响下面的页面和交互。
                        var shadow = context
                        shadow.opacity = shade
                        shadow.drawLayer { layer in
                            layer.fill(full, with: .color(.black))
                            layer.blendMode = .destinationOut
                            layer.addFilter(.blur(radius: projection.featherRadius(strength: prefs.featherStrength, condition: condition)))
                            layer.concatenate(CGAffineTransform(a: projection.paneWidth, b: 0, c: projection.shear,
                                                                d: projection.depth, tx: projection.left, ty: projection.top))
                            layer.draw(Image("window-aperture").renderingMode(.original),
                                       in: CGRect(x: 0, y: DaylightProjection.sill, width: 1, height: DaylightProjection.frameHeight))
                        }
                    }
                }
            }
            if dim < 1 {
                context.fill(full, with: glow(Color(hex: 0x526477), (1 - dim) * 0.19, 0.5, 0, 0.97))
            }
            if ["rain", "snow", "thunder"].contains(condition) {
                let snow = condition == "snow"
                var drops = Path()
                for n in 0..<72 {
                    let x = width * CGFloat((n * 67) % 97) / 97
                    let y = height * CGFloat((n * 43) % 83) / 83
                    drops.move(to: CGPoint(x: x, y: y))
                    drops.addLine(to: CGPoint(x: x - (snow ? 0 : 3), y: y + (snow ? 1 : 9)))
                }
                context.stroke(drops, with: .color(.white.opacity(snow ? 0.26 : 0.16)),
                               style: StrokeStyle(lineWidth: snow ? 3 : 1, lineCap: .round))
            }
            if power > 0 {
                let tint = prefs.lampTemp / 100
                let color = Color(red: 1 - tint * 0.14, green: 0.71 + tint * 0.19, blue: 0.39 + tint * 0.61)
                context.fill(full, with: glow(color, 0.19 * power, 0.382, 0, 0.72))
            }
        }
    }

    nonisolated private static func daylight(_ condition: String) -> Double {
        switch condition {
        case "overcast", "rain", "snow", "thunder", "fog": return 0.62
        case "cloudy", "cloud": return 0.82
        default: return 1
        }
    }

    nonisolated private static func lampPower(_ prefs: SettingsLightPrefs, idle: Bool, altitude: Double, dim: Double) -> Double {
        let power = prefs.lampBrightness / 100
        if prefs.lampMode == "on" { return power }
        guard prefs.lampMode == "auto", !idle else { return 0 }
        return power * (dim < 0.7 ? 1 : min(1, max(0, (15 - altitude) / 21)))
    }
}

struct NativeLightingPreview: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    @State var prefs: SettingsLightPrefs
    @State private var slots: [WeatherSolarSlot] = []
    @State private var time: Double = 0
    @State private var condition = "clear"
    @State private var loading = true

    private var slot: WeatherSolarSlot? {
        slots.indices.contains(Int(time)) ? slots[Int(time)] : nil
    }

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    ZStack {
                        palette.background
                        Image(systemName: "house.fill")
                            .font(.system(size: 66))
                            .foregroundStyle(palette.leafInk.opacity(0.45))
                        LightingCanvas(prefs: prefs, slot: slot, noon: slots.compactMap(\.altitude).max() ?? DaylightProjection.equinox,
                                       weather: condition, idle: false)
                    }
                    .frame(height: 228)
                    .clipShape(RoundedRectangle(cornerRadius: 18))
                    .accessibilityLabel("光影预览")
                    if slots.count > 1 {
                        Text("当地时间 \(slot?.time ?? "—")")
                        Slider(value: $time, in: 0...Double(slots.count - 1), step: 1)
                            .accessibilityLabel("当地时间")
                            .accessibilityValue(slot?.time ?? "—")
                    } else if loading {
                        ProgressView("读取日照时隙")
                    } else {
                        Text("日照数据暂不可用，仍可试用天气与台灯。")
                    }
                    Picker("天气", selection: $condition) {
                        Text("晴").tag("clear")
                        Text("阴").tag("overcast")
                        Text("雨").tag("rain")
                        Text("雪").tag("snow")
                    }
                    .pickerStyle(.segmented)
                    Picker("台灯", selection: $prefs.lampMode) {
                        Text("自动").tag("auto")
                        Text("常开").tag("on")
                        Text("关闭").tag("off")
                    }
                    .pickerStyle(.segmented)
                    Toggle("窗影", isOn: $prefs.shadowEnabled)
                    SettingsSliderField(label: "台灯亮度", value: $prefs.lampBrightness, range: 0...100)
                    SettingsSliderField(label: "阴影深度", value: $prefs.shadowDepth, range: 0...200)
                }
                .padding()
            }
            .foregroundStyle(palette.text)
            .tint(palette.brand)
            .ihomyPageBackground(palette)
            .navigationTitle("光影测试")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("完成") { dismiss() } } }
            .task {
                let day: WeatherSunInfo? = try? await env.api.get("/public/sun-info")
                guard !Task.isCancelled else { return }
                slots = day?.allSlots ?? []
                let now = Date().timeIntervalSince1970 * 1000
                time = Double(slots.lastIndex { ($0.epochMillis ?? .infinity) <= now } ?? 0)
                loading = false
            }
        }
    }
}
