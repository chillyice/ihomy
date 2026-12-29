import XCTest
@testable import Ihomy

final class FamilySystemTests: XCTestCase {
    func testKitchenDeadlineLimits() {
        let start = 1_800_000_000_000.0
        XCTAssertTrue(KitchenCountdown.valid(start + 21_600_000, now: start))
        for value in [start, start - 1, start + 21_600_001, .infinity, .nan] {
            XCTAssertFalse(KitchenCountdown.valid(value, now: start))
        }
    }

    func testShortcutAndWidgetRoutesAgree() throws {
        for (link, expected) in [("/book?new=1", NativeRoute.bookAction(tab: nil, intent: "new")),
                                 ("/wish?shopping=1", .shopping), ("/reminder", .reminder)] {
            let url = try XCTUnwrap(URL(string: "ihomy:/" + link))
            let path = try XCTUnwrap(WebRouteResolver.internalPath(for: url))
            XCTAssertEqual(WebRouteResolver.route(for: path, query: url), expected)
        }
    }

    @MainActor
    func testNoExportWhenUnbound() async {
        let suite = UUID().uuidString
        let defaults = UserDefaults(suiteName: suite)!
        defer { defaults.removePersistentDomain(forName: suite) }
        let lock = DeviceAppLock(defaults: defaults)
        let unbound = await lock.confirmExport(user: 1)
        XCTAssertFalse(unbound)
        lock.bind(user: 1)
        let other = await lock.confirmExport(user: 2)
        XCTAssertFalse(other)
        let active = await lock.confirmExport(user: 1)
        XCTAssertTrue(active)
    }
}
