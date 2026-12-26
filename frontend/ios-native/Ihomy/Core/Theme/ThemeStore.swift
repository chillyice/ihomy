import Foundation
import SwiftUI
import Observation

enum IhomyThemeID: String, CaseIterable, Identifiable, Sendable {
    case warm
    case guangchen
    case liquid

    var id: String { rawValue }

    var title: String {
        switch self {
        case .warm: return "暖居"
        case .guangchen: return "光尘"
        case .liquid: return "流动玻璃"
        }
    }
}

enum IhomyMode: String, CaseIterable, Sendable {
    case dawn
    case dusk
}

/// 与 Web 端 main.css 对齐的语义色板(三主题 × 晨/暮 六套)。
struct ThemePalette: Sendable {
    let background: Color
    let backgroundSecondary: Color
    let card: Color
    let cardSecondary: Color
    let text: Color
    let textSecondary: Color
    let textTertiary: Color
    let brand: Color
    let brandText: Color
    let danger: Color
    let warning: Color
    let green: Color
    let border: Color
    let leaf: Color
    let leafInk: Color
    let leafWash: Color
    // 暖居专属 token(main.css 暖居主题);其他主题保持默认值。
    var line: Color = .clear
    var accent: Color = .clear
    var blob1: Color = .clear
    var blob2: Color = .clear
    var blob3: Color = .clear
    var blob4: Color = .clear
    var blob5: Color = .clear
    var isWarm: Bool = false
    var isWarmDusk: Bool = false
}

extension Color {
    init(hex: UInt32, opacity: Double = 1) {
        let red = Double((hex >> 16) & 0xFF) / 255
        let green = Double((hex >> 8) & 0xFF) / 255
        let blue = Double(hex & 0xFF) / 255
        self.init(.sRGB, red: red, green: green, blue: blue, opacity: opacity)
    }
}

enum ThemePalettes {
    static let warmDawn = ThemePalette(
        background: Color(hex: 0xF1E7D6),
        backgroundSecondary: Color(hex: 0xE4D5BF),
        card: Color(hex: 0xFBF3E4),
        cardSecondary: Color(hex: 0xEBDCC6),
        text: Color(hex: 0x4A3A2B),
        textSecondary: Color(hex: 0x71604D),
        textTertiary: Color(hex: 0x776751),
        brand: Color(hex: 0x866448),
        brandText: Color(hex: 0xFBF3E4),
        danger: Color(hex: 0xB4544C),
        warning: Color(hex: 0x96681A),
        green: Color(hex: 0x7C8B6C),
        border: Color(hex: 0x8A6A4E, opacity: 0.14),
        leaf: Color(hex: 0x6D7F40),
        leafInk: Color(hex: 0x50622F),
        leafWash: Color(hex: 0x6D7F40, opacity: 0.12),
        line: Color(hex: 0x8A6A4E, opacity: 0.10),
        accent: Color(hex: 0xA3564E),
        blob1: Color(hex: 0xC9807A),
        blob2: Color(hex: 0xC9A16E),
        blob3: Color(hex: 0x7C8B6C),
        blob4: Color(hex: 0xE4D5BF),
        blob5: Color(hex: 0xB08C6E),
        isWarm: true,
        isWarmDusk: false
    )

    static let warmDusk = ThemePalette(
        background: Color(hex: 0x241A12),
        backgroundSecondary: Color(hex: 0x2E2217),
        card: Color(hex: 0x33241A),
        cardSecondary: Color(hex: 0x3D2C20),
        text: Color(hex: 0xEFE0C8),
        textSecondary: Color(hex: 0xC0A98C),
        textTertiary: Color(hex: 0xB19D7F),
        brand: Color(hex: 0xC9A16E),
        brandText: Color(hex: 0x33241A),
        danger: Color(hex: 0xE8908A),
        warning: Color(hex: 0xE0B476),
        green: Color(hex: 0x8FA080),
        border: Color(hex: 0xC9A16E, opacity: 0.16),
        leaf: Color(hex: 0xA6B784),
        leafInk: Color(hex: 0xC1D19E),
        leafWash: Color(hex: 0xA6B784, opacity: 0.15),
        line: Color(hex: 0xC9A16E, opacity: 0.12),
        accent: Color(hex: 0xE19A8C),
        blob1: Color(hex: 0xE19A8C),
        blob2: Color(hex: 0xC9A16E),
        blob3: Color(hex: 0x8FA080),
        blob4: Color(hex: 0x9A7A5C),
        blob5: Color(hex: 0xB08C6E),
        isWarm: true,
        isWarmDusk: true
    )

    static let guangchenDawn = ThemePalette(
        background: Color(hex: 0xEDE4D3),
        backgroundSecondary: Color(hex: 0xE2D5BC),
        card: Color(hex: 0xFAF6EC),
        cardSecondary: Color(hex: 0xE8DEC8),
        text: Color(hex: 0x3A2E22),
        textSecondary: Color(hex: 0x7A6B5A),
        textTertiary: Color(hex: 0x776751),
        brand: Color(hex: 0x906244),
        brandText: Color(hex: 0xFFFFFF),
        danger: Color(hex: 0xC45656),
        warning: Color(hex: 0x9C6F1A),
        green: Color(hex: 0x6F8060),
        border: Color(hex: 0x3A2E22, opacity: 0.12),
        leaf: Color(hex: 0x6D7F40),
        leafInk: Color(hex: 0x50622F),
        leafWash: Color(hex: 0x6D7F40, opacity: 0.12),
        line: Color(hex: 0x3A2E22, opacity: 0.12),
        accent: Color(hex: 0xA8483A)
    )

    static let guangchenDusk = ThemePalette(
        background: Color(hex: 0x0F1A2E),
        backgroundSecondary: Color(hex: 0x162238),
        card: Color(hex: 0x1E2A48),
        cardSecondary: Color(hex: 0x213152),
        text: Color(hex: 0xE8DCC8),
        textSecondary: Color(hex: 0xB0A898),
        textTertiary: Color(hex: 0xB19D7F),
        brand: Color(hex: 0xD4B298),
        brandText: Color(hex: 0x2A2018),
        danger: Color(hex: 0xF78989),
        warning: Color(hex: 0xE8C07A),
        green: Color(hex: 0x8FA080),
        border: Color(hex: 0xE8DCC8, opacity: 0.10),
        leaf: Color(hex: 0xA6B784),
        leafInk: Color(hex: 0xC1D19E),
        leafWash: Color(hex: 0xA6B784, opacity: 0.15),
        line: Color(hex: 0xE8DCC8, opacity: 0.10),
        accent: Color(hex: 0xE0958A)
    )

    static let liquidDawn = ThemePalette(
        background: Color(hex: 0xDCE8FA),
        backgroundSecondary: Color(hex: 0xCADBF2),
        card: Color(hex: 0xF4F8FF),
        cardSecondary: Color(hex: 0xE6EFFC),
        text: Color(hex: 0x16263C),
        textSecondary: Color(hex: 0x4F6280),
        textTertiary: Color(hex: 0x6A7C96),
        brand: Color(hex: 0x2F6FED),
        brandText: Color(hex: 0xFFFFFF),
        danger: Color(hex: 0xD1495B),
        warning: Color(hex: 0xA86A12),
        green: Color(hex: 0x2F8F72),
        border: Color(hex: 0x16263C, opacity: 0.12),
        leaf: Color(hex: 0x1F8A78),
        leafInk: Color(hex: 0x1B6F61),
        leafWash: Color(hex: 0x1F8A78, opacity: 0.14),
        line: Color(hex: 0x16263C, opacity: 0.10),
        accent: Color(hex: 0x2F6FED)
    )

    static let liquidDusk = ThemePalette(
        background: Color(hex: 0x0B1424),
        backgroundSecondary: Color(hex: 0x111D33),
        card: Color(hex: 0x16233A),
        cardSecondary: Color(hex: 0x1C2C48),
        text: Color(hex: 0xE6EFFF),
        textSecondary: Color(hex: 0xA8BCD9),
        textTertiary: Color(hex: 0x8296B3),
        brand: Color(hex: 0x6EA2FF),
        brandText: Color(hex: 0x081426),
        danger: Color(hex: 0xFF8A95),
        warning: Color(hex: 0xF0C07A),
        green: Color(hex: 0x7FD1B0),
        border: Color(hex: 0xAAC8FF, opacity: 0.14),
        leaf: Color(hex: 0x8AD3BF),
        leafInk: Color(hex: 0x8AD3BF),
        leafWash: Color(hex: 0x8AD3BF, opacity: 0.16),
        line: Color(hex: 0xAAC8FF, opacity: 0.10),
        accent: Color(hex: 0x8AB4FF)
    )

    static func palette(for theme: IhomyThemeID, mode: IhomyMode) -> ThemePalette {
        switch (theme, mode) {
        case (.warm, .dawn): return warmDawn
        case (.warm, .dusk): return warmDusk
        case (.guangchen, .dawn): return guangchenDawn
        case (.guangchen, .dusk): return guangchenDusk
        case (.liquid, .dawn): return liquidDawn
        case (.liquid, .dusk): return liquidDusk
        }
    }
}

/// 和 Web solarSamples.js 使用同一条五分钟时间轴，夏令时切换日以真实分钟数索引。
struct HomeSunDay: Decodable {
    struct Slot: Decodable {
        let altitude: Double
        let azimuth: Double
    }

    let date: String
    let timezone: String
    let slots: [Slot]
    let timeline: [Slot]?
    let nextMidnight: Slot

    func mode(at now: Date) -> IhomyMode? {
        guard let zone = TimeZone(identifier: timezone) else { return nil }
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = zone
        let parts = calendar.dateComponents([.year, .month, .day], from: now)
        guard String(format: "%04d-%02d-%02d", parts.year ?? 0, parts.month ?? 0, parts.day ?? 0) == date else { return nil }
        let position = now.timeIntervalSince(calendar.startOfDay(for: now)) / 300
        let index = Int(position)
        let samples = timeline ?? slots
        guard samples.indices.contains(index) else { return nil }
        func direction(_ sample: Slot) -> SIMD3<Double> {
            let altitude = sample.altitude * .pi / 180
            let azimuth = sample.azimuth * .pi / 180
            return SIMD3(cos(altitude) * sin(azimuth), cos(altitude) * cos(azimuth), sin(altitude))
        }
        let start = direction(samples[index])
        let end = direction(index + 1 < samples.count ? samples[index + 1] : nextMidnight)
        let point = start + (end - start) * (position - Double(index))
        let altitude = atan2(point.z, hypot(point.x, point.y)) * 180 / Double.pi
        return altitude < -0.833 ? .dusk : .dawn
    }
}

@MainActor
@Observable
final class ThemeStore {
    var theme: IhomyThemeID
    var mode: IhomyMode
    var autoMode: Bool

    private let defaults: UserDefaults

    private enum Keys {
        static let theme = "ihomy.theme"
        static let mode = "ihomy.mode"
        static let autoMode = "ihomy.autoMode"
    }

    init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
        self.theme = defaults.string(forKey: Keys.theme).flatMap(IhomyThemeID.init(rawValue:)) ?? .warm
        self.mode = defaults.string(forKey: Keys.mode).flatMap(IhomyMode.init(rawValue:)) ?? .dawn
        self.autoMode = (defaults.object(forKey: Keys.autoMode) as? Bool) ?? true
    }

    var palette: ThemePalette { ThemePalettes.palette(for: theme, mode: mode) }
    var preferredColorScheme: ColorScheme { mode == .dusk ? .dark : .light }

    /// Web `--color-primary`:与 `--color-brand` 不同(暖居晨更亮、暖居暮偏白,流动玻璃另有蓝白)。
    var primaryColor: Color {
        switch (theme, mode) {
        case (.warm, .dawn): return Color(hex: 0x8A6A4E)
        case (.warm, .dusk): return Color(hex: 0xEFE0C8)
        case (.guangchen, .dawn): return Color(hex: 0x3A2E22)
        case (.guangchen, .dusk): return Color(hex: 0xE8DCC8)
        case (.liquid, .dawn): return Color(hex: 0x16304F)
        case (.liquid, .dusk): return Color(hex: 0xE9F1FF)
        }
    }

    func setTheme(_ newTheme: IhomyThemeID) {
        theme = newTheme
        defaults.set(newTheme.rawValue, forKey: Keys.theme)
    }

    func setMode(_ newMode: IhomyMode) {
        autoMode = false
        defaults.set(false, forKey: Keys.autoMode)
        mode = newMode
        defaults.set(newMode.rawValue, forKey: Keys.mode)
    }

    func setAutoMode(_ enabled: Bool) {
        autoMode = enabled
        defaults.set(enabled, forKey: Keys.autoMode)
        if enabled { refreshAutoMode() }
    }

    private(set) var sunlightMode: IhomyMode?
    private var sunDay: HomeSunDay?
    private var sunScope: String?

    func followSun(http: HTTPClient, session: SessionStore) async {
        let scope = session.familyScopeKey
        if sunScope != scope {
            sunScope = scope
            sunDay = nil
            sunlightMode = nil
        }
        while !Task.isCancelled {
            if sunDay?.mode(at: Date()) == nil {
                let token = session.isLoggedIn ? await session.validAccessToken() : nil
                if !session.isLoggedIn || token != nil {
                    let result: HomeSunDay? = try? await http.get("/public/sun-info", token: token)
                    guard !Task.isCancelled, session.familyScopeKey == scope else { return }
                    sunDay = result
                }
            }
            refreshAutoMode()
            do { try await Task.sleep(for: .seconds(30)) } catch { return }
        }
    }

    func refreshAutoMode(now: Date = Date()) {
        sunlightMode = sunDay?.mode(at: now)
        guard autoMode, let target = sunlightMode else { return }
        if mode != target {
            mode = target
            defaults.set(target.rawValue, forKey: Keys.mode)
        }
    }
}
