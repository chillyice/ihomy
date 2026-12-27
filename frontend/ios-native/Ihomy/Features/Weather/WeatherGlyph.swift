import SwiftUI
import UIKit

/// 与 Web 的 qi-* 和安卓共用 qweather-icons。数字码并不等于字体内的 Unicode 码位。
struct WeatherGlyph: View {
    let code: String?
    let size: CGFloat

    static let fontName = "qweather-icons"

    // 与 Web 字体清单逐项比较见 scripts/check-native-tools.mjs。
    private static let ranges: [(first: Int, last: Int, scalar: Int)] = [
        (100, 104, 61697),
        (150, 153, 61702),
        (300, 318, 61706),
        (350, 351, 61725),
        (399, 410, 61727),
        (456, 457, 61739),
        (499, 504, 61741),
        (507, 515, 61747),
        (800, 807, 61756),
        (900, 901, 61764),
        (999, 999, 61766),
        (1001, 1069, 61767),
        (1071, 1082, 61836),
        (1084, 1089, 61848),
        (1201, 1219, 62149),
        (1221, 1221, 62168),
        (1241, 1251, 62169),
        (1271, 1274, 62198),
        (1601, 1607, 61857),
        (1608, 1610, 61964),
        (1701, 1703, 61864),
        (1704, 1710, 62221),
        (1801, 1805, 61967),
        (2001, 2007, 61867),
        (2029, 2033, 61972),
        (2050, 2051, 61977),
        (2052, 2054, 61895),
        (2070, 2085, 61979),
        (2100, 2109, 61995),
        (2111, 2111, 62005),
        (2120, 2135, 62006),
        (2150, 2166, 62022),
        (2167, 2167, 62228),
        (2190, 2193, 62039),
        (2200, 2205, 62180),
        (2207, 2218, 62186),
        (2300, 2309, 62043),
        (2311, 2328, 62053),
        (2330, 2333, 62071),
        (2341, 2341, 62075),
        (2343, 2343, 62076),
        (2345, 2346, 62077),
        (2348, 2400, 62079),
        (2409, 2409, 62132),
        (2411, 2426, 62133),
        (2501, 2502, 62202),
        (2521, 2532, 62204),
        (2550, 2554, 62216),
        (9999, 9999, 61899),
    ]

    static let glyphs: [Int: String] = {
        var result: [Int: String] = [:]
        for range in ranges {
            for id in range.first...range.last {
                if let scalar = Unicode.Scalar(range.scalar + id - range.first) {
                    result[id] = String(scalar)
                }
            }
        }
        return result
    }()

    static func glyph(_ code: String?) -> String {
        let id = Int(code?.trimmingCharacters(in: .whitespacesAndNewlines) ?? "") ?? 9999
        return glyphs[id] ?? glyphs[9999] ?? "?"
    }

    var body: some View {
        Group {
            if UIFont(name: Self.fontName, size: size) != nil {
                Text(verbatim: Self.glyph(code))
                    .font(.custom(Self.fontName, fixedSize: size))
            } else {
                Image(systemName: WeatherIcon.symbol(code))
                    .symbolRenderingMode(.monochrome)
                    .font(.system(size: size))
            }
        }
        .accessibilityHidden(true)
    }
}
