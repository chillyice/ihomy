import UIKit
import XCTest
@testable import Ihomy

final class IhomyAppIconTests: XCTestCase {
    @MainActor
    func testEveryLauncherIconHasABundledLogo() {
        for icon in IhomyAppIcon.allCases {
            XCTAssertEqual(IhomyAppIcon(alternateName: icon.alternateName), icon)
            XCTAssertNotNil(UIImage(named: icon.imageName), icon.imageName)
        }
    }

    func testMissingOrUnknownIconFallsBackToDefault() {
        XCTAssertNil(IhomyAppIcon.windowDark.alternateName)
        XCTAssertEqual(IhomyAppIcon(alternateName: nil), .windowDark)
        XCTAssertEqual(IhomyAppIcon(alternateName: "unknown"), .windowDark)
    }
}
