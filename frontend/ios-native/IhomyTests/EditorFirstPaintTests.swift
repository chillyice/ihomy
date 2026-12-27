import UIKit
import WebKit
import XCTest
@testable import Ihomy

@MainActor
final class EditorFirstPaintTests: XCTestCase {
    func testChecksOnlyTheLocalEditor() throws {
        XCTAssertTrue(EditorFirstPaint.applies(to: try XCTUnwrap(AppConfig.webURL("/tools/mindmap/73001"))))
        for path in ["/tools/mindmap", "/tools/mindmap/new", "/tools/mindmap/1/export", "/settings/health/import", "/games/2048"] {
            XCTAssertFalse(EditorFirstPaint.applies(to: try XCTUnwrap(AppConfig.webURL(path))))
        }
        let external = try XCTUnwrap(URL(string: "https://foreign.invalid/tools/mindmap/1"))
        XCTAssertFalse(EditorFirstPaint.applies(to: external))
    }

    func testBlankAndVisibleIconsInBothAppearances() throws {
        for dark in [false, true] {
            for drawn in [false, true] {
                let image = UIGraphicsImageRenderer(size: CGSize(width: 32, height: 32)).image { canvas in
                    (dark ? UIColor.black : UIColor.white).setFill()
                    canvas.fill(CGRect(x: 0, y: 0, width: 32, height: 32))
                    if drawn {
                        (dark ? UIColor.white : UIColor.black).setFill()
                        canvas.fill(CGRect(x: 7, y: 14, width: 18, height: 3))
                    }
                }
                XCTAssertEqual(EditorFirstPaint.isUniform(try XCTUnwrap(image.cgImage)), !drawn)
            }
        }
    }
}
