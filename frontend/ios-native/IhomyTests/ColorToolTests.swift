import SwiftUI
import XCTest
@testable import Ihomy

final class ColorToolTests: XCTestCase {
    func testWebHSLAndSeparateOpaquePickerValue() throws {
        for input in [
            "hsla(120, 100%, 50%, 0.5)", "hsl(120 100% 50% / 0.5)",
            "hsl(120deg 100% 50% / 0.5)", "hsl(-240 100% 50% / .5)"
        ] {
            let color = try XCTUnwrap(ToolsColorEngine.parse(input))
            XCTAssertEqual(ToolsColorEngine.rgbToHex(color), "#00ff0080")
            XCTAssertEqual(ToolsColorEngine.hex(from: color), "#00ff00")
        }
        XCTAssertNil(ToolsColorEngine.parse("hsl(90 20%% 10%)"))
        XCTAssertNil(ToolsColorEngine.parse("hsl(inf 90% 50%)"))
        XCTAssertNil(ToolsColorEngine.parse("hsl(90 50% nan%)"))
    }

    func testCSSGradientUsesProjectedSizeAndDirection() {
        let size = CGSize(width: 320, height: 64)
        let up = ToolsGradientParams(angle: 0).line(in: size)
        XCTAssertEqual(up.start.y, 1, accuracy: 0.0001)
        XCTAssertEqual(up.end.y, 0, accuracy: 0.0001)
        let right = ToolsGradientParams(angle: 90).line(in: size)
        XCTAssertEqual(right.start.x, 0, accuracy: 0.0001)
        XCTAssertEqual(right.end.x, 1, accuracy: 0.0001)
        let diagonal = ToolsGradientParams(angle: 135).line(in: size)
        XCTAssertEqual(diagonal.start.x, 0.2, accuracy: 0.0001)
        XCTAssertEqual(diagonal.end.x, 0.8, accuracy: 0.0001)
        XCTAssertEqual(diagonal.start.y, -1, accuracy: 0.0001)
        XCTAssertEqual(diagonal.end.y, 2, accuracy: 0.0001)
        let reverse = ToolsGradientParams(angle: 315).line(in: size)
        XCTAssertEqual(reverse.start.x, diagonal.end.x, accuracy: 0.0001)
        XCTAssertEqual(reverse.end.y, diagonal.start.y, accuracy: 0.0001)
    }

    func testPartialNumberEntryKeepsOnlyFinitePreviewValues() {
        let offsets = -64.0...64.0
        XCTAssertNil(ToolsColorEngine.numericInput("-", range: offsets, digits: 0))
        XCTAssertNil(ToolsColorEngine.numericInput("nan", range: offsets, digits: 0))
        XCTAssertEqual(ToolsColorEngine.numericInput("−13", range: offsets, digits: 0), -13)
        XCTAssertEqual(ToolsColorEngine.numericInput("-126", range: offsets, digits: 0), -64)
        XCTAssertEqual(ToolsColorEngine.numericInput("0,35", range: 0...1, digits: 2), 0.35)
    }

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
