import Foundation
import XCTest
@testable import Ihomy

final class LampLightingTests: XCTestCase {
    func testSceneAndWebLampColors() {
        XCTAssertEqual(LampLighting.scene("/library?book=73001"), 0.35)
        XCTAssertEqual(LampLighting.scene("/diary/new"), 0.35)
        XCTAssertEqual(LampLighting.scene("/album/123#photo"), 0.58)
        XCTAssertEqual(LampLighting.scene("/settings?tab=content"), 0.58)
        XCTAssertEqual(LampLighting.scene("/album/shared/123"), 1)
        XCTAssertEqual(LampLighting.scene("/home"), 1)
        let color = LampLighting.color(30)
        XCTAssertEqual(color.red * 255, 245, accuracy: 0.001)
        XCTAssertEqual(color.green * 255, 195, accuracy: 0.001)
        XCTAssertEqual(color.blue * 255, 147, accuracy: 0.001)
        XCTAssertEqual(LampLighting.maskRadius(brightness: 50, power: 1), 0.33475, accuracy: 0.00001)
    }

    func testIdleWeatherAndShade() {
        let night = LampLighting.meter(altitude: -12, azimuth: 180, weather: "", shade: 0, lit: 1)
        let day = LampLighting.meter(altitude: 35, azimuth: 180, weather: "", shade: 0, lit: 1)
        let shadow = LampLighting.meter(altitude: 35, azimuth: 180, weather: "", shade: 0.24, lit: 0.1)
        XCTAssertEqual(night.power(mode: "auto", idle: false, weather: ""), 1)
        XCTAssertEqual(night.power(mode: "auto", idle: true, weather: ""), 0)
        XCTAssertEqual(day.power(mode: "auto", idle: false, weather: ""), 0)
        XCTAssertEqual(day.power(mode: "auto", idle: false, weather: "fog"), 1)
        XCTAssertEqual(day.power(mode: "on", idle: true, weather: ""), 1)
        XCTAssertEqual(night.power(mode: "off", idle: false, weather: "rain"), 0)
        XCTAssertTrue((0.4...0.55).contains(shadow.power(mode: "auto", idle: false, weather: "")))
        let edge = LampLighting.Meter(daylight: 0.5, level: 0.5)
        XCTAssertTrue(edge.automatic(previous: true))
        XCTAssertFalse(edge.automatic(previous: false))
        XCTAssertFalse(edge.automatic(previous: nil))
    }
}
