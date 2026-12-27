import Foundation
import XCTest
@testable import Ihomy

final class DiaryPageParityTests: XCTestCase {
    @MainActor
    func testOlderPercentagesAndWebFractionsDrawIdentically() throws {
        for a in ["0.35", "35"] {
            let encoded = ##"{"v":1,"strokes":[{"t":"gel","c":"#5B8C5A","s":10,"w":4,"a":\##(a),"pts":[[485,3],[490,525]]}]}"##
            let input = DiaryDoodleData.parse(encoded)
            let stroke = try XCTUnwrap(input.strokes.first)
            XCTAssertEqual(stroke.a, 0.35, accuracy: 0.00001)
            XCTAssertEqual(stroke.pts.first, [485, 3])
            let saved = try XCTUnwrap(DiaryDoodleData.serialize(input.strokes))
            let output = try JSONDecoder().decode(DiaryDoodleData.self, from: Data(saved.utf8))
            XCTAssertEqual(output.strokes, input.strokes)
        }
        let clear = try XCTUnwrap(DiaryDoodleData.serialize([]))
        XCTAssertTrue(try JSONDecoder().decode(DiaryDoodleData.self, from: Data(clear.utf8)).strokes.isEmpty)
    }

    func testSharedPhotoFormatAndExplicitRemoval() throws {
        let paths = ["/files/files/202612/a.jpg", "/files/files/202612/b.PNG"]
        XCTAssertEqual(DiaryPhotos.decode(#"["\/files\/files\/202612\/a.jpg","\/files\/files\/202612\/b.PNG"]"#), paths)
        XCTAssertEqual(DiaryPhotos.decode(paths.joined(separator: ", ")), paths)
        XCTAssertEqual(DiaryPhotos.normalized(["https://outside.invalid/a.png", "/files/../a.jpg",
            "/files/a.svg", "/files/%2e%2e/a.jpg"]), [])
        XCTAssertNil(DiaryPhotos.changes(paths, from: paths))
        XCTAssertEqual(DiaryPhotos.changes([], from: paths), "[]")
        XCTAssertEqual(DiaryPhotos.decode(DiaryPhotos.changes(paths, from: [])), paths)
    }

    @MainActor
    func testPhotoPagesFollowWritingWithoutExtraBlankPages() throws {
        let photo = #"["/files/example.jpg"]"#
        let strokes = #"{"v":1,"strokes":[{"t":"gel","a":1,"pts":[[5,520]]}]}"#
        let source = ["id": 7, "content": "日记", "images": photo, "doodle": strokes] as [String: Any]
        let entry = try JSONDecoder().decode(DiaryItem.self, from: JSONSerialization.data(withJSONObject: source))
        XCTAssertEqual(DiaryLayout.paperCount(for: entry), 2)
        XCTAssertEqual(DiaryLayout.pageCount(for: entry), 3)
        XCTAssertEqual(DiaryLayout.bookPages([entry]).map(\.pageIndex), [0, 1, 2])
        let first = Array(repeating: "一行", count: 18).joined(separator: "\n")
        XCTAssertEqual(DiaryLayout.paperCount(content: first, strokes: []), 1)
        XCTAssertEqual(DiaryLayout.paperCount(content: first + "\n下一页", strokes: []), 2)
    }

    @MainActor
    func testBrushRecoversWidthWhenSlowingDown() {
        let fast = DiaryDoodleDrawing.brushWidth(previous: 12, base: 10, distance: 64)
        let slow = DiaryDoodleDrawing.brushWidth(previous: fast, base: 10, distance: 0)
        XCTAssertEqual(fast, 9.48, accuracy: 0.001)
        XCTAssertEqual(slow, 12.396, accuracy: 0.001)
    }
}
