import UIKit
import XCTest
@testable import Ihomy

final class WeatherAndTreeParityTests: XCTestCase {
    func testTwilightAtMidnight() {
        let events = [WeatherSolarEvent(key: "civilDawn", time: "05:00", epochMillis: 18_600_000)]
        let before = WeatherTerminator.upcoming(events, midnight: 600_000, now: Date(timeIntervalSince1970: 599))
        XCTAssertEqual(before?.tomorrow, true)
        XCTAssertEqual(before?.remaining, 301)
        let after = WeatherTerminator.upcoming(events, midnight: 600_000, now: Date(timeIntervalSince1970: 600))
        XCTAssertEqual(after?.tomorrow, false)
        XCTAssertEqual(after?.remaining, 300)
        XCTAssertNil(WeatherTerminator.upcoming(events, midnight: 600_000, now: Date(timeIntervalSince1970: 18600)))
    }

    func testWeatherCityClockAndLand() throws {
        let date = try XCTUnwrap(ISO8601DateFormatter().date(from: "2026-12-31T06:28:00Z"))
        XCTAssertEqual(WeatherTerminator.localMinutes(date, timezone: "Asia/Shanghai"), 868)
        XCTAssertEqual(WeatherTerminator.localMinutes(date, timezone: "America/Los_Angeles"), 1348)
        XCTAssertFalse(WeatherTerminator.land.isEmpty)
    }

    @MainActor
    func testSharedForecastGlyphsAreBundledAndUnknownCodeIsStable() async throws {
        let font = try XCTUnwrap(UIFont(name: WeatherGlyph.fontName, size: 44))
        XCTAssertEqual(font.fontName, WeatherGlyph.fontName)
        XCTAssertEqual(WeatherGlyph.glyphs.count, 443)
        XCTAssertEqual(WeatherGlyph.glyph(" 100 "), "\u{F101}")
        XCTAssertEqual(WeatherGlyph.glyph("9999"), "\u{F1CB}")
        for value in [nil, "", "-1", "unknown", "987654"] as [String?] {
            XCTAssertEqual(WeatherGlyph.glyph(value), WeatherGlyph.glyph("9999"))
        }
    }

    func testTreeImportFiltersByLinkedUserIDRatherThanNodeID() throws {
        let accounts = try JSONDecoder().decode([TreeAccount].self, from: Data(
            #"[{"id":11},{"id":22},{"id":33}]"#.utf8
        ))
        let members = try JSONDecoder().decode([TreeMemberRow].self, from: Data(
            #"[{"id":11,"userId":22},{"id":33}]"#.utf8
        ))
        XCTAssertEqual(TreeSupport.unlinkedAccounts(accounts, in: members).map(\.id), [11, 33])
        XCTAssertTrue(TreeSupport.unlinkedAccounts([accounts[1]], in: members).isEmpty)
        XCTAssertEqual(TreeSupport.unlinkedAccounts(accounts, in: []), accounts)
    }
}
