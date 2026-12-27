import UIKit
import XCTest
@testable import Ihomy

final class WeatherAndTreeParityTests: XCTestCase {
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
