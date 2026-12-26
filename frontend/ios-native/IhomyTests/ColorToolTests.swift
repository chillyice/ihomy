import SwiftUI
import XCTest
@testable import Ihomy

final class ColorToolTests: XCTestCase {
    func testSixHueSectorsAndCyclicDegrees() {
        let expected = ["ff0000", "ffff00", "00ff00", "00ffff", "0000ff", "ff00ff"]
        for (index, word) in expected.enumerated() {
            for turn in [-360, 0, 360] {
                let rgb = ToolsColorEngine.hslToRgb(h: Double(index * 60 + turn), s: 100, l: 50)
                XCTAssertEqual(String(format: "%02x%02x%02x", rgb.r, rgb.g, rgb.b), word)
            }
        }
        let neutral = ToolsColorEngine.hslToRgb(h: 210, s: 0, l: 50)
        XCTAssertEqual([neutral.r, neutral.g, neutral.b], [128, 128, 128])
    }

    @MainActor
    func testColorPickerMatchesWebHex() {
        let color = Color(.sRGB, red: 241.0 / 255, green: 231.0 / 255, blue: 214.0 / 255, opacity: 1)
        XCTAssertEqual(ToolsColorEngine.hex(from: color), "#f1e7d6")
    }
}
