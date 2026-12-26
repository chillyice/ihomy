import Foundation
import XCTest
@testable import Ihomy

final class CinemaSourceTests: XCTestCase {
    func testMediaGuidAndFamilyVideoUseSeparatePlayers() {
        let guid = "12345678901234567890123456789012"
        XCTAssertEqual(CinemaItemSource(guid), .media(guid))
        let dashed = "01234567-89ab-cdef-0123-456789ABCDEF"
        XCTAssertEqual(CinemaItemSource(dashed), .media(dashed))
        XCTAssertEqual(CinemaItemSource("73001"), .video(73001))
        for value in ["", "0", "01", "-1", "99/a", "+4", "9223372036854775808"] {
            XCTAssertNil(CinemaItemSource(value))
        }
    }

    func testFamilySeriesCardDoesNotPretendToHaveMediaSeasons() throws {
        let raw = #"{"id":7,"title":"散步","mediaType":"series","episodes":3,"actors":"甲, 乙","genres":"日常，家庭","poster":"/files/automation/demo.png"}"#
        let video = try JSONDecoder().decode(CinemaVideo.self, from: Data(raw.utf8))
        let card = CinemaMediaWork(video: video)
        XCTAssertEqual(card.displayName, "散步")
        XCTAssertEqual(card.genres, ["日常", "家庭"])
        XCTAssertEqual(card.actors?.map(\.displayText), ["甲", "乙"])
        XCTAssertEqual(card.imageUrl, video.poster)
        XCTAssertFalse(card.isSeries)
        XCTAssertNil(card.episodes)
    }
}
