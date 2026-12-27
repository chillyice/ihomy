import Foundation
import XCTest
@testable import Ihomy

final class DaylightProjectionTests: XCTestCase {
    func testCorrectedNoonAndTrueBearing() throws {
        let noon = try XCTUnwrap(DaylightProjection(width: 1280, height: 800, altitude: 53.35, azimuth: 180, noon: 53.35, real: false))
        XCTAssertEqual(noon.left, 32, accuracy: 0.0001)
        XCTAssertEqual(noon.top, 40, accuracy: 0.0001)
        XCTAssertEqual(noon.depth, 720, accuracy: 0.0001)
        XCTAssertEqual(noon.paneWidth, 1216, accuracy: 0.0001)
        let afternoon = try XCTUnwrap(DaylightProjection(width: 1280, height: 800, altitude: 45, azimuth: 225, noon: 53.35, real: true))
        XCTAssertEqual(afternoon.depth, 1131.37085, accuracy: 0.0001)
        XCTAssertEqual(afternoon.shear, -afternoon.depth, accuracy: 0.0001)
        XCTAssertGreaterThan(noon.featherRadius(strength: 100, condition: "clear"), noon.featherRadius(strength: 0, condition: "clear"))
    }

    func testDirectLightAndWeather() {
        for (altitude, azimuth) in [(0.0, 180.0), (90, 180), (40, 90), (30, 270), (-10, 160), (.nan, 145)] {
            XCTAssertNil(DaylightProjection(width: 800, height: 500, altitude: altitude, azimuth: azimuth, noon: 37, real: false))
        }
        XCTAssertEqual(DaylightProjection.shade(altitude: 30, depth: 130, condition: "clear"), 0.2435962, accuracy: 0.00001)
        XCTAssertEqual(DaylightProjection.shade(altitude: 30, depth: 130, condition: "rain"), 0)
        XCTAssertEqual(DaylightProjection.shade(altitude: 45, depth: 0, condition: "clear"), 0)
    }
}
