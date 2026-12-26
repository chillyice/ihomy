import XCTest
@testable import Ihomy

final class ClientContinuityTests: XCTestCase {
    func testHostedLinksKeepQueryAndCannotReplaceOrigin() throws {
        let url = try XCTUnwrap(AppConfig.webURL("/games/play/23?room=5&tab=1#board",
                                                  query: [URLQueryItem(name: "tab", value: "2")]))
        XCTAssertEqual(url.host, AppConfig.serverOrigin.host)
        XCTAssertEqual(url.path, "/games/play/23")
        XCTAssertEqual(url.query, "room=5&tab=2")
        XCTAssertEqual(url.fragment, "board")
        XCTAssertNil(AppConfig.webURL("//other.invalid/path"))
    }

    func testEpubPositionKeepsNativeOffsetAndReadsWebSpine() {
        let pages = [
            LibraryTextPage(chapterIndex: 0, text: "序言"),
            LibraryTextPage(chapterIndex: 1, text: "家🌱"),
            LibraryTextPage(chapterIndex: 1, text: "下一页")
        ]
        let cfi = LibraryEpubPosition.encode(pages: pages, page: 2)
        XCTAssertEqual(cfi, "epubcfi(/6/4!/4/1:3)")
        XCTAssertEqual(LibraryEpubPosition.restore(cfi, progress: nil, pages: pages), 2)
        XCTAssertEqual(LibraryEpubPosition.restore("epubcfi(/6/4[ch]!/4/2/6/1:10)", progress: nil, pages: pages), 1)
        XCTAssertEqual(LibraryEpubPosition.restore("epub:2", progress: nil, pages: pages), 2)
        XCTAssertEqual(LibraryEpubPosition.restore("1", progress: nil, pages: pages), 1)
        XCTAssertEqual(LibraryEpubPosition.restore("bad", progress: 50, pages: pages), 1)
        XCTAssertNil(LibraryEpubPosition.restore("epub:1000", progress: nil, pages: pages))
    }

    @MainActor
    func testColdStartLockNeverCarriesToAnotherAccount() async {
        let suite = "appLock.test." + UUID().uuidString
        let defaults = UserDefaults(suiteName: suite)!
        defer { defaults.removePersistentDomain(forName: suite) }
        defaults.set(true, forKey: "ihomy:appLock:2")
        let lock = DeviceAppLock(defaults: defaults)
        XCTAssertTrue(lock.requiresLock(for: 2))
        lock.bind(user: 2)
        XCTAssertTrue(lock.locked)
        lock.bind(user: 3)
        XCTAssertFalse(lock.enabled)
        XCTAssertFalse(lock.locked)
        lock.bind(user: nil)
        XCTAssertTrue(lock.requiresLock(for: 2))
    }

    func testTimeoutBoundaryAndClockRollback() {
        XCTAssertFalse(DeviceAppLock.expired(after: 299.9))
        XCTAssertTrue(DeviceAppLock.expired(after: 300))
        XCTAssertTrue(DeviceAppLock.expired(after: -1))
    }
}
