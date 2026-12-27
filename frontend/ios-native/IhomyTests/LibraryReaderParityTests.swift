import XCTest
@testable import Ihomy

final class LibraryReaderParityTests: XCTestCase {
    func testEPUBKeepsWhitespaceAndChapterText() throws {
        let raw = "<html><head><title>忽略</title></head><body><h1>第一章</h1><p>甲\t&nbsp;\u{00A0}乙</p><p>下一段</p></body></html>"
        let text = LibraryHTMLText.extract(raw)
        XCTAssertEqual(text, "第一章\n甲 乙\n下一段")
        let page = LibraryReadingPage(text: text, chapterTitle: "第一章")
        XCTAssertEqual(page.heading, "第一章")
        XCTAssertEqual(page.body, "\u{3000}\u{3000}甲 乙\n\u{3000}\u{3000}下一段")
        XCTAssertEqual(LibraryReadingPage(text: text, chapterTitle: nil).body, text)
        XCTAssertEqual(LibraryReadingPage(text: text, chapterTitle: "第一").body, text)
        let url = try XCTUnwrap(Bundle(for: Self.self).url(forResource: "home-kitchen", withExtension: "epub"))
        let book = try LibraryEpubParser.parse(data: Data(contentsOf: url))
        XCTAssertEqual(book.chapters.map(\.title), ["番茄炒蛋", "红烧肉", "皮蛋瘦肉粥"])
        for chapter in book.chapters {
            let layout = LibraryReadingPage(text: chapter.text, chapterTitle: chapter.title)
            XCTAssertEqual(layout.heading, chapter.title)
            XCTAssertGreaterThan(layout.body.count, 100)
        }
    }

    func testReaderUsesTheSamePageTurnZonesAsWeb() {
        for width in [CGFloat(390), 1024] {
            XCTAssertEqual(LibraryReadingPage.turn(x: width * 0.29, width: width), -1)
            XCTAssertEqual(LibraryReadingPage.turn(x: width * 0.30, width: width), 0)
            XCTAssertEqual(LibraryReadingPage.turn(x: width * 0.70, width: width), 0)
            XCTAssertEqual(LibraryReadingPage.turn(x: width * 0.71, width: width), 1)
        }
        XCTAssertEqual(LibraryReadingPage.turn(x: 0, width: 0), 0)
    }
}
