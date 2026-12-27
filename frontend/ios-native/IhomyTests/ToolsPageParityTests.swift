import Foundation
import XCTest
@testable import Ihomy

final class ToolsPageParityTests: XCTestCase {
    func testLengthDefaultsAndReturningToSameCategory() throws {
        var selection = ToolsUnitSelection()
        XCTAssertEqual(selection.from, "m")
        XCTAssertEqual(selection.to, "km")
        let result = ToolsUnitEngine.convertAll(input: "1", category: selection.category.id, from: selection.from)
        XCTAssertEqual(result.values[selection.to], "0.001")
        selection.swap()
        selection.choose(ToolsUnitEngine.length)
        XCTAssertEqual(selection.from, "km")
        XCTAssertEqual(selection.to, "m")
        selection.choose(try XCTUnwrap(ToolsUnitEngine.categories.first { $0.id == "temperature" }))
        XCTAssertEqual(selection.from, "c")
        XCTAssertEqual(selection.to, "f")
        XCTAssertEqual(ToolsUnitEngine.convertAll(input: "-40", category: "temperature", from: "c").values["f"], "-40")
    }

    func testVolumeAndDataFactors() throws {
        let volume = try XCTUnwrap(ToolsUnitEngine.convert(value: 1, category: "volume", from: "floz", to: "ml"))
        XCTAssertEqual(volume, 29.5735, accuracy: 1e-10)
        XCTAssertEqual(ToolsUnitEngine.convert(value: 1, category: "data", from: "mib", to: "b"), 1_048_576)
        XCTAssertEqual(ToolsUnitEngine.convert(value: 1, category: "data", from: "mb", to: "b"), 1_000_000)
        XCTAssertEqual(ToolsUnitEngine.convert(value: 1, category: "time", from: "month", to: "day"), 30)
    }

    func testPrecisionAndInvalidInput() {
        XCTAssertEqual(ToolsUnitEngine.parse("  "), 0)
        XCTAssertNil(ToolsUnitEngine.parse("NaN"))
        XCTAssertNil(ToolsUnitEngine.parse("1kg"))
        XCTAssertEqual(ToolsUnitEngine.formatNumber(1e-7), "1e-7")
        XCTAssertEqual(ToolsUnitEngine.formatNumber(1e-6), "0.000001")
        XCTAssertEqual(ToolsUnitEngine.formatNumber(1e-12), "1e-12")
        XCTAssertEqual(ToolsUnitEngine.formatNumber(1e16), "1e+16")
        XCTAssertEqual(ToolsUnitEngine.formatNumber(123456.5), "123457")
        XCTAssertEqual(ToolsUnitEngine.formatNumber(-123456.5), "-123457")
    }

    func testCityCatalogAndSearch() {
        let regions = ToolsWorldTimeEngine.regions
        let all = regions.flatMap(\.cities)
        XCTAssertEqual(all.count, 33)
        XCTAssertEqual(Set(all.map(\.id)).count, all.count)
        XCTAssertTrue(all.allSatisfy { TimeZone(identifier: $0.tz) != nil })
        XCTAssertEqual(ToolsWorldTimeEngine.cities(regions: regions, query: "  ASIA/SHANGHAI ").first?.cities.first?.name, "北京")
        XCTAssertEqual(ToolsWorldTimeEngine.cities(regions: regions, query: "非洲").first?.cities.count, 4)
        XCTAssertTrue(ToolsWorldTimeEngine.cities(regions: regions, query: "no-such-location").isEmpty)
    }

    func testCivilDayAndSeasonalOffset() throws {
        let utc = try XCTUnwrap(TimeZone(secondsFromGMT: 0))
        let ny = try XCTUnwrap(TimeZone(identifier: "America/New_York"))
        let shanghai = try XCTUnwrap(TimeZone(identifier: "Asia/Shanghai"))
        let epoch = Date(timeIntervalSince1970: 0)
        XCTAssertEqual(ToolsWorldTimeEngine.dayDiff(epoch, target: ny, local: utc), -1)
        XCTAssertEqual(ToolsWorldTimeEngine.dayDiff(epoch, target: shanghai, local: ny), 1)
        XCTAssertEqual(ToolsWorldTimeEngine.timeString(epoch, timeZone: utc), "00:00:00")
        XCTAssertEqual(ToolsWorldTimeEngine.dateString(epoch, timeZone: utc), "1970-01-01 星期四")
        let summer = try XCTUnwrap(ISO8601DateFormatter().date(from: "2026-07-12T12:00:00Z"))
        XCTAssertEqual(ToolsWorldTimeEngine.offsetLabel(for: ny, at: summer), "UTC-04:00")
        XCTAssertEqual(ToolsWorldTimeEngine.offsetLabel(for: ny, at: epoch), "UTC-05:00")
        XCTAssertEqual(ToolsWorldTimeEngine.offsetLabel(for: utc, at: epoch), "UTC")
    }
}
