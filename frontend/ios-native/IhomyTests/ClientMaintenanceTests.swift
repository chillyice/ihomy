import Foundation
import XCTest
@testable import Ihomy

final class ClientMaintenanceTests: XCTestCase {
    func testAutoCheckCooldown() {
        let now = Date(timeIntervalSince1970: 100000)
        XCTAssertTrue(NativeUpdateCenter.due(lastMilliseconds: nil, now: now))
        XCTAssertFalse(NativeUpdateCenter.due(lastMilliseconds: 99999000, now: now))
        XCTAssertTrue(NativeUpdateCenter.due(lastMilliseconds: 13600000, now: now))
        XCTAssertTrue(NativeUpdateCenter.due(lastMilliseconds: 100001000, now: now))
    }

    func testOnlyTrustedNativeBuildsAreConsidered() throws {
        let base: [String: Any] = [
            "id": 123, "head_branch": "main", "head_sha": String(repeating: "a", count: 40),
            "event": "workflow_dispatch", "status": "completed", "conclusion": "success",
            "path": ".github/workflows/ios-native-testflight.yml",
            "repository": ["full_name": "chillyice/ihomy"], "head_repository": ["full_name": "chillyice/ihomy"]
        ]
        func payload(_ overrides: [String: Any]) throws -> Data {
            try JSONSerialization.data(withJSONObject: ["workflow_runs": [base.merging(overrides) { _, rhs in rhs }]])
        }
        XCTAssertNil(try SettingsClientUpdateChecker.trustedRun(payload(["path": ".github/workflows/ios-ipa.yml"])))
        XCTAssertNil(try SettingsClientUpdateChecker.trustedRun(payload(["head_repository": ["full_name": "other/ihomy"]])))
        XCTAssertNil(try SettingsClientUpdateChecker.trustedRun(payload(["conclusion": "failure"])))
        XCTAssertNil(try SettingsClientUpdateChecker.trustedRun(payload(["head_sha": "invalid"])))
        let run = try XCTUnwrap(SettingsClientUpdateChecker.trustedRun(payload([:])))
        let data = try JSONSerialization.data(withJSONObject: [
            "encoding": "base64", "content": Data("V19.10\n".utf8).base64EncodedString() + "\n"
        ])
        let newer = try SettingsClientUpdateChecker.newerBuild(currentVersion: "19.9", candidate: run, data: data)
        XCTAssertEqual(newer?.version, "V19.10")
        XCTAssertEqual(newer?.url.absoluteString, "https://github.com/chillyice/ihomy/actions/runs/123")
        XCTAssertNil(try SettingsClientUpdateChecker.newerBuild(currentVersion: "19.10", candidate: run, data: data))
    }

    @MainActor
    func testDiagnosticsNeverRetainMessagesOrUnknownKeys() throws {
        let name = "test." + UUID().uuidString
        let defaults = try XCTUnwrap(UserDefaults(suiteName: name))
        defer { defaults.removePersistentDomain(forName: name) }
        defaults.set(["private-data": 1], forKey: "ihomy.diagnostics.counts")
        let log = ClientDiagnostics(defaults: defaults)
        log.recordAPI(.transport("private-data"))
        log.recordAPI(.business(code: 401, message: "private-data"))
        log.record(.backup)
        XCTAssertEqual(log.total, 3)
        XCTAssertFalse(log.report().contains("private-data"))
        XCTAssertEqual(ClientDiagnostics(defaults: defaults).total, 3)
        log.clear()
        XCTAssertEqual(ClientDiagnostics(defaults: defaults).total, 0)
    }
}
