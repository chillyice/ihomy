import XCTest
@testable import Ihomy

final class AiConsentTests: XCTestCase {
    private func option(_ status: String = "ASK", allow: Bool = true, revoke: Bool = false,
                        origin: String = "https://models.invalid") -> AiConsentOption {
        AiConsentOption(feature: "CHAT", fallback: true, purpose: "对话", purposeEn: "Chat",
                        data: "问题", dataEn: "Question", name: "Home", origin: origin, status: status,
                        canAllow: allow, canRevoke: revoke, revision: String(repeating: "a", count: 64))
    }

    func testDecisionIsLimitedToDisplayedMemberFamilyAndBinding() throws {
        let row = option()
        let page = AiConsentPage(userId: 7, familyId: 2, options: [row])
        XCTAssertTrue(page.matches(user: 7, family: 2))
        XCTAssertFalse(page.matches(user: 8, family: 2))
        XCTAssertFalse(page.matches(user: 7, family: 3))
        XCTAssertFalse(AiConsentPage(userId: 7, familyId: 2, options: [row, row]).matches(user: 7, family: 2))
        XCTAssertNil(row.change(user: 7, family: 2, allow: false))
        let allow = try XCTUnwrap(row.change(user: 7, family: 2, allow: true))
        XCTAssertTrue(allow.fallback)
        XCTAssertEqual(allow.revision, row.revision)
        XCTAssertEqual(allow.action, "ALLOW")
        let json = String(decoding: try JSONEncoder().encode(allow), as: UTF8.self)
        XCTAssertFalse(json.contains("models.invalid"))
    }

    func testOnlyWithdrawalIsAvailableAfterModelRemoval() {
        let removed = option("UNAVAILABLE", allow: false, revoke: true, origin: "")
        XCTAssertEqual(removed.change(user: 7, family: 2, allow: false)?.action, "REVOKE")
        XCTAssertNil(removed.change(user: 7, family: 2, allow: true))
        XCTAssertFalse(option("UNKNOWN").valid)
        XCTAssertFalse(option("ALLOWED").valid)
        XCTAssertFalse(option(origin: "").valid)
    }
}
