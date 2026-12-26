import Foundation

/// Web windowProjection.js 的固定窗型。窗框和枝叶由 export_window_mask.py 从 Web 画布导出。
struct DaylightProjection {
    static let equinox = 53.35
    static let sill = -0.03875
    static let frameHeight = 1.0775
    let paneWidth: Double
    let shear: Double
    let depth: Double
    let left: Double
    let top: Double

    init?(width: Double, height: Double, altitude: Double, azimuth: Double, noon: Double, real: Bool) {
        guard width > 0, height > 0, altitude > 0, altitude < 90, azimuth > 90, azimuth < 270 else { return nil }
        let peak = noon.isFinite && noon > 0 ? min(noon, Self.equinox + 23.44) : Self.equinox
        let phase = (Self.equinox - peak) / 23.44
        let reference = height * 0.9 * (1 + phase / 6)
        let opening = real ? height * 2 : reference * tan(peak * .pi / 180)
        let reach = opening / tan(altitude * .pi / 180)
        let bearing = (180 - azimuth) * .pi / 180
        depth = real ? cos(bearing) * reach : reach
        shear = real ? sin(bearing) * reach : tan(bearing) * reach
        paneWidth = width * 0.95
        let wall = real ? 0 : height * (0.05 + 0.04 * phase) - 0.15 * reference
        left = (width - paneWidth) / 2 + 0.15 * shear
        top = wall + 0.15 * depth
        guard left.isFinite, top.isFinite, top + Self.sill * depth < height else { return nil }
    }

    static func shade(altitude: Double, depth: Double, condition: String) -> Double {
        let direct: Double
        switch condition {
        case "cloudy", "cloud": direct = 0.78
        case "overcast": direct = 0.04
        case "fog": direct = 0.1
        case "rain", "snow", "thunder": direct = 0
        default: direct = 1
        }
        let sky: Double
        switch altitude {
        case ...0: return 0
        case ..<8: sky = 0.28 + 0.26 * altitude / 8
        case ..<30: sky = 0.54 + 0.28 * (altitude - 8) / 22
        default: sky = min(1, 0.82 + 0.18 * (altitude - 30) / 50)
        }
        let alpha = min(1, max(0, depth / 70 * (0.7 - 0.4 * sky)))
        let extra = max(0, min(1, (depth - 130) / 70))
        return alpha * min(0.82, sky) * direct * (0.43 + 0.1 * extra)
    }

    func featherRadius(strength: Double, condition: String) -> Double {
        let softness: Double
        switch condition {
        case "cloud", "cloudy": softness = 0.25
        case "overcast": softness = 0.65
        case "fog": softness = 0.85
        default: softness = 0
        }
        let radius = (0.266 + 2 * softness) * pow(3.0, (max(0, min(100, strength)) - 50) / 50)
        return min(24, abs(depth) * tan(radius * .pi / 180) * 0.55)
    }
}
