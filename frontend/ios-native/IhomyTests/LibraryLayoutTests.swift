import XCTest
@testable import Ihomy

final class LibraryLayoutTests: XCTestCase {
    func testSplitReservesListAndDetailInsideTheAvailableColumn() {
        XCTAssertTrue(LibraryColumnLayout.canSplit(width: 784, wideWindow: true, accessibility: false))
        for width: CGFloat in [0, 620, 783, .nan, .infinity] {
            XCTAssertFalse(LibraryColumnLayout.canSplit(width: width, wideWindow: true, accessibility: false))
        }
    }

    func testRespectCompactWindowAndAccessibilitySizes() {
        XCTAssertFalse(LibraryColumnLayout.canSplit(width: 1024, wideWindow: false, accessibility: false))
        XCTAssertFalse(LibraryColumnLayout.canSplit(width: 1024, wideWindow: true, accessibility: true))
    }
}
