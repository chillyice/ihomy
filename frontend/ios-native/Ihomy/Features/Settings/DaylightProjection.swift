import CoreGraphics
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
        guard altitude > 0 else { return 0 }
        let sky = LampLighting.skyLevel(altitude)
        let alpha = min(1, max(0, depth / 70 * (0.7 - 0.4 * sky)))
        let extra = max(0, min(1, (depth - 130) / 70))
        return alpha * min(0.82, sky) * direct * (0.43 + 0.1 * extra)
    }

    static func sourceRadius(strength: Double, condition: String) -> Double {
        let softness: Double
        switch condition {
        case "cloud", "cloudy": softness = 0.25
        case "overcast": softness = 0.65
        case "fog": softness = 0.85
        default: softness = 0
        }
        let value = strength.isFinite ? max(0, min(100, strength)) : 50
        let radius = (0.266 + 2 * softness) * pow(3.0, (value - 50) / 50)
        return tan(radius * .pi / 180)
    }

    func featherRadius(strength: Double, condition: String) -> Double {
        min(24, abs(depth) * Self.sourceRadius(strength: strength, condition: condition) * 0.55)
    }
}

/// 对齐 windowProjection.js。按显示尺寸限制采样成本，保留窗棂、枝叶与随投影距离变化的半影。
struct LightingWindowMask {
    struct Request: Equatable {
        let width: Int
        let height: Int
        let altitude: Double
        let azimuth: Double
        let noon: Double
        let real: Bool
        let radius: Double

        init?(size: CGSize, altitude: Double, azimuth: Double, noon: Double,
              real: Bool, feather: Double, condition: String) {
            guard size.width.isFinite, size.height.isFinite, size.width > 0, size.height > 0 else { return nil }
            let scale = min(0.5, 512 / max(size.width, size.height))
            width = max(1, Int((size.width * scale).rounded()))
            height = max(1, Int((size.height * scale).rounded()))
            self.altitude = altitude
            self.azimuth = azimuth
            self.noon = noon.isFinite && noon > 0 ? noon : DaylightProjection.equinox
            self.real = real
            radius = DaylightProjection.sourceRadius(strength: feather, condition: condition)
            guard projection(altitude, azimuth) != nil else { return nil }
        }

        private func projection(_ altitude: Double, _ azimuth: Double) -> DaylightProjection? {
            DaylightProjection(width: Double(width), height: Double(height), altitude: altitude,
                               azimuth: azimuth, noon: noon, real: real)
        }

        /// 每条射线在光源切平面上配对采样。落到窗外的光线不透光，仍占总权重。
        func projections() -> [DaylightProjection] {
            let radians = Double.pi / 180
            let up = sin(altitude * radians), horizontal = cos(altitude * radians)
            let x = sin((180 - azimuth) * radians), y = cos((180 - azimuth) * radians)
            var rays: [DaylightProjection] = []
            for i in 0..<LightingWindowMask.pairCount {
                let angle = Double(i) * Double.pi * (3 - sqrt(5.0))
                let distance = radius * sqrt((Double(i) + 0.5) / Double(LightingWindowMask.pairCount))
                for sign in [-1.0, 1.0] {
                    let tangent = sign * distance * cos(angle)
                    let vertical = sign * distance * sin(angle)
                    let length = horizontal - vertical * up
                    let dx = x * length + y * tangent
                    let dy = y * length - x * tangent
                    let alt = atan2(up + vertical * horizontal, hypot(dx, dy)) / radians
                    let az = 180 - atan2(dx, dy) / radians
                    if let ray = projection(alt, az) { rays.append(ray) }
                }
            }
            return rays
        }
    }

    private static let pairCount = 8
    let request: Request
    let shadow: CGImage
    let litFraction: Double

    /// 输出为透明窗格、黑色遮挡。先合成透光率，再反相一次，场景强度与用户阴影深度留给画布。
    static func render(_ request: Request, aperture: CGImage) -> LightingWindowMask? {
        let width = request.width, height = request.height
        let count = width * height
        let format = CGImageAlphaInfo.premultipliedLast.rawValue | CGBitmapInfo.byteOrder32Big.rawValue
        guard let context = CGContext(data: nil, width: width, height: height, bitsPerComponent: 8,
                                      bytesPerRow: width * 4, space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: format),
              let data = context.data?.assumingMemoryBound(to: UInt8.self) else { return nil }
        let bounds = CGRect(x: 0, y: 0, width: CGFloat(width), height: CGFloat(height))
        let source = CGRect(x: 0, y: 0, width: CGFloat(aperture.width), height: CGFloat(aperture.height))
        let frame = DaylightProjection.frameHeight
        let farEdge = DaylightProjection.sill + frame
        context.interpolationQuality = .medium
        var coverage = [UInt16](repeating: 0, count: count)
        for ray in request.projections() {
            guard !Task.isCancelled else { return nil }
            context.clear(bounds)
            context.saveGState()
            // Quartz 的原点在左下。直接把 PNG 像素映到画布，近端窗台朝上，远端窗楣朝下。
            context.concatenate(CGAffineTransform(
                a: ray.paneWidth / source.width, b: 0,
                c: -ray.shear * frame / source.height, d: ray.depth * frame / source.height,
                tx: ray.left + ray.shear * farEdge, ty: Double(height) - ray.top - ray.depth * farEdge
            ))
            context.draw(aperture, in: source)
            context.restoreGState()
            for index in 0..<count {
                coverage[index] += UInt16(data[index * 4 + 3])
            }
        }
        context.clear(bounds)
        let samples = UInt16(pairCount * 2)
        for index in 0..<count {
            data[index * 4 + 3] = 255 - UInt8((coverage[index] + samples / 2) / samples)
        }
        guard let shadow = context.makeImage(), let lit = meter(shadow) else { return nil }
        return LightingWindowMask(request: request, shadow: shadow, litFraction: lit)
    }

    /// 与 Web 的 24 × 24 计光图同源。黑色遮挡覆在白底上，明度即窗格实际透光率。
    private static func meter(_ shadow: CGImage) -> Double? {
        let side = 24
        guard let context = CGContext(data: nil, width: side, height: side, bitsPerComponent: 8, bytesPerRow: side,
                                      space: CGColorSpaceCreateDeviceGray(), bitmapInfo: CGImageAlphaInfo.none.rawValue),
              let data = context.data else { return nil }
        let bounds = CGRect(x: 0, y: 0, width: CGFloat(side), height: CGFloat(side))
        context.setFillColor(gray: 1, alpha: 1)
        context.fill(bounds)
        context.interpolationQuality = .medium
        context.draw(shadow, in: bounds)
        let pixels = UnsafeBufferPointer(start: data.assumingMemoryBound(to: UInt8.self), count: side * side)
        return Double(pixels.reduce(0) { $0 + Int($1) }) / Double(255 * side * side)
    }
}
