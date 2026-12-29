import XCTest
@testable import Ihomy

final class AdaptiveNavigationTests: XCTestCase {
    @MainActor
    func testSplitViewKeepsWarmPathAndRoot() {
        let routes = RoutingStore()
        routes.mobileRoot = "more"
        routes.pushMobile(.album)
        routes.albumPanel = 17
        routes.albumPhotoAnchor = 29
        routes.adaptLayout(mobile: false, warm: true)
        XCTAssertEqual(routes.desktopPath, [.album])
        routes.desktopPath.append(.albumDetail(34))
        routes.adaptLayout(mobile: true, warm: true)
        XCTAssertEqual(routes.mobilePath, [.album, .albumDetail(34)])
        XCTAssertEqual(routes.albumPanel, 17)
        XCTAssertEqual(routes.albumPhotoAnchor, 29)
        routes.popMobile()
        XCTAssertEqual(routes.mobileRoot, "more")
        routes.popMobile()
        XCTAssertNil(routes.albumPanel)
        XCTAssertNil(routes.albumPhotoAnchor)
        XCTAssertEqual(routes.mobileRoot, "more")
        routes.goHome()
        XCTAssertEqual(routes.mobileRoot, "home")
    }

    @MainActor
    func testResetClearsScopedNavigation() {
        let routes = RoutingStore()
        routes.mobileRoot = "me"
        routes.open(.album)
        routes.albumPanel = 17
        routes.albumPhotoAnchor = 29
        routes.reset()
        XCTAssertTrue(routes.mobilePath.isEmpty)
        XCTAssertTrue(routes.desktopPath.isEmpty)
        XCTAssertEqual(routes.mobileRoot, "home")
        XCTAssertNil(routes.albumPanel)
        XCTAssertNil(routes.albumPhotoAnchor)
    }

    @MainActor
    func testLegacyAlbumAndScheduleTransfer() {
        let routes = RoutingStore()
        routes.tab = .album
        routes.albumPath = [.albumDetail(3)]
        routes.adaptLayout(mobile: true, warm: false)
        XCTAssertEqual(routes.mobilePath, [.album, .albumDetail(3)])
        routes.openMobile(.schedule)
        routes.adaptLayout(mobile: false, warm: false)
        XCTAssertEqual(routes.tab, .schedule)
        XCTAssertTrue(routes.schedulePath.isEmpty)
    }
}
