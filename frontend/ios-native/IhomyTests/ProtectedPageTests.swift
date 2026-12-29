import XCTest
@testable import Ihomy

final class ProtectedPageTests: XCTestCase {
    @MainActor
    func testDefaultsOffAndRebindingDoesNotInheritProtection() throws {
        let suite = UUID().uuidString
        let defaults = try XCTUnwrap(UserDefaults(suiteName: suite))
        defer { defaults.removePersistentDomain(forName: suite) }
        let lock = DeviceAppLock(defaults: defaults)
        lock.bind(user: 1)
        XCTAssertFalse(lock.protects(.book, user: 1))
        XCTAssertFalse(lock.protects(.health, user: 1))
        defaults.set(true, forKey: PrivateSection.health.key(for: 2))
        XCTAssertTrue(lock.protects(.health, user: 2))
        lock.bind(user: 2)
        XCTAssertTrue(lock.protects(.health, user: 2))
        XCTAssertFalse(lock.protects(.book, user: 2))
        XCTAssertFalse(lock.enabled)
        let revision = lock.pageRevision
        lock.bind(user: nil)
        XCTAssertTrue(lock.protectedSections.isEmpty)
        lock.bind(user: 1)
        XCTAssertFalse(lock.protects(.health, user: 1))
        XCTAssertGreaterThan(lock.pageRevision, revision)
    }

    func testPageGrantCannotMoveBetweenContexts() {
        let grant = PageIdentity(section: .book, scope: "1:2", generation: 1, configuration: 2)
        XCTAssertNotEqual(grant, PageIdentity(section: .book, scope: "3:2", generation: 1, configuration: 2))
        XCTAssertNotEqual(grant, PageIdentity(section: .book, scope: "1:3", generation: 1, configuration: 2))
        XCTAssertNotEqual(grant, PageIdentity(section: .book, scope: "1:2", generation: 2, configuration: 2))
        XCTAssertNotEqual(grant, PageIdentity(section: .book, scope: "1:2", generation: 1, configuration: 3))
        XCTAssertNotEqual(grant, PageIdentity(section: .health, scope: "1:2", generation: 1, configuration: 2))
    }
}
