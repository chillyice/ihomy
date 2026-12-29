import XCTest
@testable import Ihomy

final class AiConsentTests: XCTestCase {
    private func option(_ status: String = "ASK", allow: Bool = true, revoke: Bool = false,
                        origin: String = "https://models.invalid", feature: String = "CHAT",
                        batchable: Bool? = nil) -> AiConsentOption {
        AiConsentOption(feature: feature, fallback: true, purpose: "对话", purposeEn: "Chat",
                        data: "问题", dataEn: "Question", name: "Home", origin: origin, status: status,
                        canAllow: allow, canRevoke: revoke, revision: String(repeating: "a", count: 64),
                        batchable: batchable)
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

    func testAllowAllOmitsContextUnavailableAndAlreadyAllowedItems() throws {
        let chat = option(batchable: true)
        let context = option(feature: "ASSISTANT_CONTEXT", batchable: true)
        let allowed = option("ALLOWED", allow: false, revoke: true, feature: "IMAGE", batchable: true)
        let missing = option("UNAVAILABLE", allow: false, feature: "ASR")
        let page = AiConsentPage(userId: 7, familyId: 2, options: [chat, context, allowed, missing])
        XCTAssertEqual(page.batchRows.map(\.feature), ["CHAT"])
        let body = try XCTUnwrap(page.allowAll(user: 7, family: 2))
        XCTAssertEqual(body.entries.count, 1)
        XCTAssertTrue(body.entries[0].fallback)
        XCTAssertEqual(body.entries[0].revision, chat.revision)
        let json = String(decoding: try JSONEncoder().encode(body), as: UTF8.self)
        XCTAssertFalse(json.contains("models.invalid"))
        XCTAssertFalse(json.contains("ASSISTANT_CONTEXT"))
        XCTAssertNil(page.allowAll(user: 8, family: 2))
        XCTAssertNil(page.allowAll(user: 7, family: 3))
        XCTAssertNil(AiConsentPage(userId: 7, familyId: 2, options: [option(), context]).allowAll(user: 7, family: 2))
        XCTAssertNil(AiConsentPage(userId: 7, familyId: 2, options: [chat, chat]).allowAll(user: 7, family: 2))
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
