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
    func testRemoteReminderRequiresCurrentConfirmedLeaseAndSelectedChannel() {
        var preferences = DailyPush.Preferences()
        let old = ["lease": "previous", "link": "/chat"]
        let current = ["lease": "current", "link": "/chat"]
        @MainActor func accepts(_ info: [AnyHashable: Any], confirmed: Bool = true) -> Bool {
            DailyPush.accepts(info, lease: "current", confirmed: confirmed, preferences: preferences)
        }
        XCTAssertFalse(accepts(current))
        preferences.chat = true
        XCTAssertTrue(accepts(current))
        XCTAssertFalse(accepts(old))
        XCTAssertFalse(accepts(current, confirmed: false))
        XCTAssertFalse(accepts(["lease": "current", "link": "/notification"]))
        preferences.family = true
        XCTAssertTrue(accepts(["lease": "current", "link": "/notification"]))
        XCTAssertFalse(accepts(["lease": "current", "link": "/album"]))
    }

    func testLocalReminderRequiresTheOriginalHousehold() {
        for category in ["IHOMY_UNREAD", "IHOMY_STALE", "IHOMY_WEATHER"] {
            XCTAssertFalse(NotificationRouter.acceptsLocal([:], category: category, activeScope: "71:711"))
            XCTAssertTrue(NotificationRouter.acceptsLocal(["scope": "71:711"], category: category, activeScope: "71:711"))
        }
        for scope in ["", "72:711", "71:712"] {
            XCTAssertFalse(NotificationRouter.acceptsLocal(["scope": "71:711"], category: "", activeScope: scope))
        }
        XCTAssertFalse(NotificationRouter.acceptsLocal(["scope": 71], category: "", activeScope: "71:711"))
        XCTAssertTrue(NotificationRouter.acceptsLocal([:], category: "", activeScope: ""))
    }

    func testShareHandoffRequiresTheSameSessionFamilyAndLiveBatch() throws {
        let start = 1_800_000_000_000.0
        let payload: [String: Any] = ["accountScope": "71:711", "receivedAt": start]
        func offer(_ scope: String, _ generation: Int = 1, now: Double? = nil) -> DailyShareReceipt? {
            DailyShareReceipt(payload: payload, scope: scope, generation: generation, now: now ?? start)
        }
        let current = try XCTUnwrap(offer("71:711"))
        XCTAssertEqual(offer("71:711", now: start + 3_599_999), current)
        XCTAssertNotEqual(offer("71:711", 2), current)
        XCTAssertNil(offer("71:711", now: start - 1))
        XCTAssertNil(offer("71:711", now: start + 3_600_000))
        for scope in ["", "72:711", "71:712"] { XCTAssertNil(offer(scope)) }
        let later: [String: Any] = ["accountScope": "71:711", "receivedAt": start + 1]
        let next = try XCTUnwrap(DailyShareReceipt(payload: later, scope: "71:711", generation: 1, now: start + 1))
        XCTAssertNotEqual(next, current)
        XCTAssertNil(DailyShareReceipt(payload: ["accountScope": "", "receivedAt": start],
                                       scope: "", generation: 1, now: start))
    }

    func testPhotoReceiptSurvivesReopeningBeforeAndAfterAlbumConfirmation() throws {
        let start = 1_800_000_000_000.0
        XCTAssertTrue(sharePhotoIsCurrent(start, now: start + 3_599_999))
        XCTAssertFalse(sharePhotoIsCurrent(start, now: start + 3_600_000))
        XCTAssertFalse(sharePhotoIsCurrent(start, now: start - 1))
        var record = SharePhotoBatchRecord(owner: "711:71", receivedAt: start, albumId: nil,
                                          strip: true, batch: "fixture", done: 0)
        func reopen() throws -> SharePhotoBatchRecord {
            try JSONDecoder().decode(SharePhotoBatchRecord.self, from: JSONEncoder().encode(record))
        }
        XCTAssertTrue(try reopen().awaitingAlbum)
        XCTAssertEqual(try reopen().batchForAlbum(9), record.batch)
        record.albumId = 9
        record.done = 1
        let saved = try reopen()
        XCTAssertFalse(saved.awaitingAlbum)
        XCTAssertEqual(saved.albumId, 9)
        XCTAssertEqual(saved.done, 1)
        XCTAssertEqual(saved.batchForAlbum(9), record.batch)
        XCTAssertNotEqual(saved.batchForAlbum(10), record.batch)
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
