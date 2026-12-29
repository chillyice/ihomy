import UIKit
import XCTest
@testable import Ihomy

final class WindowDeskLayoutTests: XCTestCase {
    func testRearrangeAvoidsEmptyDrawAndAlternatesSides() {
        XCTAssertTrue(WindowSlot.sample(draw: { 0.1 }).isEmpty)
        XCTAssertEqual(WindowSlot.sample(minimum: 1, draw: { 0.1 }).count, 1)
        let plan = WindowSlot.sample(draw: { 0.91 })
        XCTAssertEqual(plan.map(\.left), [false, true, false])
        XCTAssertTrue(plan.allSatisfy { abs($0.angle) <= 30 })
    }

    func testAlbumEdgesLeavePhotosAndTitlesClear() {
        let bounds = CGSize(width: 820, height: 980)
        let items = ["cup", "journal"].map { WindowObject(id: $0, art: $0, label: $0, path: "/home") }
        let plan = WindowSlot.sample(draw: { 0.93 })
        let seats = WindowSeat.arrange(items, plan: plan, bounds: bounds, margin: 44, withinMargin: true)
        XCTAssertFalse(seats.isEmpty)
        for seat in seats {
            XCTAssertGreaterThanOrEqual(seat.hitWidth, 44)
            XCTAssertTrue(seat.center.x + seat.hitWidth / 2 <= 44 || seat.center.x - seat.hitWidth / 2 >= 776)
        }
        XCTAssertTrue(WindowSeat.arrange(items, plan: plan, bounds: bounds, margin: 20, withinMargin: true).isEmpty)
    }

    func testPhoneLeavesControlsClearAndNeverCoversEditors() throws {
        let items = ["bookmark", "phone"].map { WindowObject(id: $0, art: $0, label: $0, path: "/home") }
        let plan = WindowSlot.sample(draw: { 0.93 })
        let bounds = CGSize(width: 393, height: 560)
        XCTAssertTrue(WindowSeat.allowsMobileShelf("/plan?date=2026-12-20"))
        for path in ["/blog/edit/2", "/chat", "/games/play/1", "/vault", "/item", "/ops"] {
            XCTAssertFalse(WindowSeat.allowsMobileShelf(path))
        }
        XCTAssertTrue(WindowSeat.mobile(items, plan: plan, bounds: CGSize(width: 750, height: 320)).isEmpty)
        let seat = try XCTUnwrap(WindowSeat.mobile(items, plan: plan, bounds: bounds).first)
        XCTAssertEqual(seat.hitWidth, 28)
        XCTAssertEqual(seat.center.x, seat.left ? 14 : bounds.width - 14)
        let moved = seat.moved(to: CGPoint(x: seat.left ? bounds.width : 0, y: 210), in: bounds)
        XCTAssertNotEqual(seat.left, moved.left)
        XCTAssertTrue(moved.shift.isFinite)
    }

    func testShelfKeepsTargetsApartAndDragInsideEdges() throws {
        let bounds = CGSize(width: 1024, height: 768)
        let items = ["journal", "phone", "note"].map {
            WindowObject(id: $0, art: $0, label: $0, path: "/home")
        }
        let plan = WindowSlot.sample(draw: { 0.93 })
        let seats = WindowSeat.arrange(items, plan: plan, bounds: bounds, margin: 0)
        XCTAssertTrue(WindowSeat.arrange(items, plan: plan, bounds: .zero, margin: 0).isEmpty)
        XCTAssertEqual(seats.count, 3)
        for (index, seat) in seats.enumerated() {
            XCTAssertTrue(seat.cropped)
            XCTAssertGreaterThanOrEqual(seat.hitWidth, 44)
            for other in seats.dropFirst(index + 1) {
                XCTAssertTrue(abs(seat.center.x - other.center.x) >= (seat.hitWidth + other.hitWidth) / 2 ||
                              abs(seat.center.y - other.center.y) >= (seat.size + other.size) / 2)
            }
        }
        let first = try XCTUnwrap(seats.first)
        let end = first.moved(to: CGPoint(x: -100, y: 1200), in: bounds)
        XCTAssertTrue(end.left)
        XCTAssertEqual(end.center.x, end.hitWidth / 2)
        XCTAssertEqual(end.center.y, bounds.height - end.size / 2)
        XCTAssertEqual(end.id, first.id)
    }

    func testDeskAssetsAreInApplicationBundle() throws {
        for name in ["phone", "journal", "note", "leaf-spring", "coffee"] {
            let path = try XCTUnwrap(Bundle.main.url(forResource: name, withExtension: "webp",
                                                     subdirectory: "windowdesk/hd"), name)
            XCTAssertNotNil(UIImage(contentsOfFile: path.path), name)
        }
    }

    @MainActor
    func testDeskPhotoRequiresRecentLocalFamilyFile() throws {
        let input = """
        {"id":5,"albumId":7,"familyId":42,"createdAt":"2026-03-08 10:00:00","url":"/files/automation/family.png"}
        """
        let decoder = JSONDecoder()
        let current = try XCTUnwrap(AlbumDate.parse("2026-03-09 12:00:00"))
        let old = try XCTUnwrap(AlbumDate.parse("2026-03-15 12:00:00"))
        let photo = try decoder.decode(PhotoItem.self, from: Data(input.utf8))
        let item = try XCTUnwrap(NativeWindowDesk.photoObject(photo, family: 42, now: current))
        XCTAssertEqual(item.kind, "photo")
        XCTAssertEqual(item.path, "/album/7?p=" + AlbumShareLink.shareId(5))
        XCTAssertNil(NativeWindowDesk.photoObject(photo, family: 43, now: current))
        XCTAssertNil(NativeWindowDesk.photoObject(photo, family: 42, now: old))
        let external = input.replacingOccurrences(of: "/files/", with: "https://example.invalid/files/")
        let other = try decoder.decode(PhotoItem.self, from: Data(external.utf8))
        XCTAssertNil(NativeWindowDesk.photoObject(other, family: 42, now: current))
    }

    func testDockFollowsWebOffsetsAndAvoidsMobileTabs() {
        let phone = CGSize(width: 390, height: 844)
        XCTAssertEqual(ChatDockPosition.center(in: phone, mobile: true, warm: true, normalized: nil),
                       CGPoint(x: 358, y: 736))
        XCTAssertEqual(ChatDockPosition.center(in: phone, mobile: true, warm: true, normalized: CGPoint(x: -1, y: 2)),
                       CGPoint(x: 28, y: 756))
        let tablet = CGSize(width: 1194, height: 834)
        XCTAssertEqual(ChatDockPosition.center(in: tablet, mobile: false, warm: true, normalized: nil),
                       CGPoint(x: 1158, y: 658))
    }

    @MainActor
    func testUnreadBadgeIncludesFamilyDirectMessagesAndRooms() {
        let chat = ChatStore()
        chat.unread = 2
        chat.dmUnread = [42: 3, 43: 0]
        chat.roomUnread = [51: 4]
        XCTAssertEqual(chat.totalUnread, 9)
        chat.pauseForBackground()
        XCTAssertEqual(chat.totalUnread, 9)
        chat.shutdown()
    }
}
