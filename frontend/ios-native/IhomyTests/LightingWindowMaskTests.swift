import UIKit
import XCTest
@testable import Ihomy

final class LightingWindowMaskTests: XCTestCase {
    private typealias Request = LightingWindowMask.Request
    private let tablet = CGSize(width: 1032, height: 1376)

    @MainActor
    private func render(_ request: Request) throws -> LightingWindowMask {
        let aperture = try XCTUnwrap(UIImage(named: "window-aperture", in: .main, compatibleWith: nil)?.cgImage)
        return try XCTUnwrap(LightingWindowMask.render(request, aperture: aperture))
    }

    private func shadow(_ mask: LightingWindowMask, x: Int, y: Int) throws -> Double {
        let image = mask.shadow
        let data = try XCTUnwrap(image.dataProvider?.data)
        let index = y * image.bytesPerRow + x * 4 + 3
        guard image.bitsPerPixel == 32, x >= 0, x < image.width,
              y >= 0, y < image.height, index < CFDataGetLength(data) else {
            XCTFail("窗影输出尺寸或像素格式不符")
            return -1
        }
        let bytes = try XCTUnwrap(CFDataGetBytePtr(data))
        return withExtendedLifetime(data) { Double(bytes[index]) / 255 }
    }

    @MainActor
    func testAfternoonTabletHasBothClearPanesAndBlockedPaper() throws {
        // NativeLayoutTests 的晴天日表，先校验形状再校验台灯使用的透光率。
        let request = try XCTUnwrap(Request(size: tablet, altitude: 22.8, azimuth: 212, noon: 30,
                                            real: false, feather: 50, condition: "clear"))
        XCTAssertEqual(request.width, 384)
        XCTAssertEqual(request.height, 512)
        XCTAssertEqual(request.projections().count, 16)
        let mask = try render(request)
        XCTAssertEqual(mask.litFraction, 0.279, accuracy: 0.035)
        XCTAssertLessThan(try shadow(mask, x: 56, y: 342), 0.05)
        XCTAssertGreaterThan(try shadow(mask, x: 335, y: 342), 0.95)
        XCTAssertGreaterThan(try shadow(mask, x: 56, y: 455), 0.95)
        let shade = DaylightProjection.shade(altitude: 22.8, depth: 130, condition: "clear")
        XCTAssertEqual(shade, 0.237694, accuracy: 0.00001)
        let meter = LampLighting.meter(altitude: 22.8, azimuth: 212, weather: "clear", shade: shade, lit: mask.litFraction)
        XCTAssertEqual(meter.level, 0.342, accuracy: 0.02)
        XCTAssertEqual(meter.power(mode: "off", idle: false, weather: "clear"), 0)
        XCTAssertEqual(meter.power(mode: "auto", idle: true, weather: "clear"), 0)
    }

    @MainActor
    func testNoonPreviewRetainsVerticalAndHorizontalRails() throws {
        let request = try XCTUnwrap(Request(size: CGSize(width: 640, height: 228), altitude: 53.35,
                                            azimuth: 180, noon: 53.35, real: false, feather: 50, condition: "clear"))
        let mask = try render(request)
        XCTAssertEqual(mask.shadow.width, 320)
        XCTAssertEqual(mask.shadow.height, 114)
        XCTAssertEqual(mask.litFraction, 0.647, accuracy: 0.05)
        XCTAssertLessThan(try shadow(mask, x: 64, y: 22), 0.05)
        XCTAssertGreaterThan(try shadow(mask, x: 160, y: 22), 0.95)
        XCTAssertGreaterThan(try shadow(mask, x: 64, y: 54), 0.95)
        XCTAssertLessThan(try shadow(mask, x: 198, y: 76), 0.05)
    }

    @MainActor
    func testMorningAndTrueScaleReprojectTheSameAperture() throws {
        let morning = try render(XCTUnwrap(Request(size: tablet, altitude: 22.8, azimuth: 148,
                                                 noon: 30, real: false, feather: 50, condition: "clear")))
        XCTAssertLessThan(try shadow(morning, x: 335, y: 342), 0.05)
        XCTAssertGreaterThan(try shadow(morning, x: 56, y: 342), 0.95)
        let real = try render(XCTUnwrap(Request(size: tablet, altitude: 22.8, azimuth: 212,
                                              noon: 30, real: true, feather: 50, condition: "clear")))
        XCTAssertEqual(real.litFraction, 0.087, accuracy: 0.03)
        XCTAssertGreaterThan(try shadow(real, x: 56, y: 231), 0.95)
        XCTAssertLessThan(try shadow(real, x: 56, y: 455), 0.05)
    }

    func testNoProjectionAtNightOrOutsideTheSouthWindow() {
        for (altitude, azimuth) in [(-12.0, 180.0), (0, 180), (90, 180), (45, 80), (45, 270)] {
            XCTAssertNil(Request(size: tablet, altitude: altitude, azimuth: azimuth,
                                 noon: 53, real: false, feather: 50, condition: "clear"))
        }
        XCTAssertNil(Request(size: .zero, altitude: 30, azimuth: 180, noon: 30,
                             real: false, feather: 50, condition: "clear"))
        let soft = DaylightProjection.sourceRadius(strength: 100, condition: "cloud")
        let base = DaylightProjection.sourceRadius(strength: 50, condition: "clear")
        XCTAssertEqual(base, tan(0.266 * .pi / 180), accuracy: 1e-10)
        XCTAssertEqual(soft, tan(0.766 * 3 * .pi / 180), accuracy: 1e-10)
        XCTAssertEqual(DaylightProjection.shade(altitude: 22.8, depth: 0, condition: "clear"), 0)
    }
}
