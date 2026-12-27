import Foundation

/// 与 Web 的 windowLight 和 useSunLight 对齐。计光与绘制解耦，手动预览只取当前时隙。
enum LampLighting {
    private static let workspaces: Set<String> = [
        "/album", "/cinema", "/plan", "/chat", "/book", "/health", "/item", "/ops", "/settings", "/storage/files"
    ]

    static func scene(_ path: String) -> Double {
        let clean = path.prefix { $0 != "?" && $0 != "#" }
        let parts = clean.split(separator: "/")
        switch parts.first {
        case "blog", "diary", "library": return 0.35
        case "login", "reset-password", "vault", "loan", "tools", "task", "member", "iot": return 0.58
        default:
            if parts.count == 2, parts[0] == "album", parts[1].allSatisfy({ $0.isASCII && $0.isNumber }) { return 0.58 }
            return workspaces.contains(String(clean)) ? 0.58 : 1
        }
    }

    static func color(_ temperature: Double) -> (red: Double, green: Double, blue: Double) {
        let t = min(100, max(0, temperature)) / 100
        return ((255 - 35 * t).rounded() / 255, (180 + 50 * t).rounded() / 255, (100 + 155 * t).rounded() / 255)
    }

    static func skyLevel(_ altitude: Double) -> Double {
        switch altitude {
        case ...(-12): return 0
        case ..<(-6): return 0.1 * (altitude + 12) / 6
        case ..<0: return 0.1 + 0.18 * (altitude + 6) / 6
        case ..<8: return 0.28 + 0.26 * altitude / 8
        case ..<30: return 0.54 + 0.28 * (altitude - 8) / 22
        default: return min(1, 0.82 + 0.18 * (altitude - 30) / 50)
        }
    }

    static func maskRadius(brightness: Double, power: Double) -> Double {
        (0.03 + 0.97 * min(100, max(0, brightness)) / 100) * 0.65 * power
    }

    struct Meter {
        let daylight: Double
        let level: Double

        func automatic(previous: Bool?) -> Bool {
            if level <= 0.44 { return true }
            if level >= 0.56 { return false }
            return previous ?? (level < 0.5)
        }

        func power(mode: String, idle: Bool, weather: String, automatic: Bool = true) -> Double {
            if mode == "on" { return 1 }
            guard mode == "auto", !idle else { return 0 }
            if ["overcast", "fog", "rain", "snow", "thunder"].contains(weather) { return 1 }
            guard automatic else { return 0 }
            let t = min(1, max(0, (0.56 - level) / 0.36))
            let ceiling = 1 - 0.55 * min(1, max(0, (daylight - 0.15) / 0.85))
            return min(t * t * (3 - 2 * t), ceiling)
        }
    }

    static func meter(altitude: Double, azimuth: Double, weather: String, shade: Double, lit: Double) -> Meter {
        let rad = Double.pi / 180
        let angle = 90 - abs(azimuth - 180)
        let direct = altitude > 0 && altitude < 90 && angle > 0
        let sine = max(0, sin(altitude * rad))
        let transmission = sine / (0.12 + 0.88 * sine)
        let flux = direct ? transmission * cos(altitude * rad) * sin(angle * rad) : 0
        let cloud = weather == "cloud" || weather == "cloudy"
        let diffuse = skyLevel(altitude) * (cloud ? 0.89 : 1)
        let daylight = min(1, max(0, diffuse + 0.14 * flux * (cloud ? 0.78 : 1)))
        let coverage = direct ? 1 - min(1, max(0, lit)) : 1
        let level = shade <= 0 ? daylight : max(0, min(daylight, 0.65 - 1.8 * shade * coverage))
        return Meter(daylight: daylight, level: level)
    }
}
