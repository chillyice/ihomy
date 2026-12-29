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
        XCTAssertEqual(page.batchRows(.allow).map(\.feature), ["CHAT"])
        let body = try XCTUnwrap(page.batch(.allow, user: 7, family: 2))
        XCTAssertEqual(body.entries.count, 1)
        XCTAssertTrue(body.entries[0].fallback)
        XCTAssertEqual(body.entries[0].revision, chat.revision)
        let json = String(decoding: try JSONEncoder().encode(body), as: UTF8.self)
        XCTAssertFalse(json.contains("models.invalid"))
        XCTAssertFalse(json.contains("ASSISTANT_CONTEXT"))
        XCTAssertNil(page.batch(.allow, user: 8, family: 2))
        XCTAssertNil(page.batch(.allow, user: 7, family: 3))
        XCTAssertNil(AiConsentPage(userId: 7, familyId: 2, options: [option(), context]).batch(.allow, user: 7, family: 2))
        XCTAssertNil(AiConsentPage(userId: 7, familyId: 2, options: [chat, chat]).batch(.allow, user: 7, family: 2))
    }

    func testRevokeAllOnlyIncludesRevocableRowsEvenIfSensitiveOrUnavailable() throws {
        let granted = option("ALLOWED", allow: false, revoke: true)
        let context = option("ALLOWED", allow: false, revoke: true, feature: "ASSISTANT_CONTEXT")
        let missing = option("UNAVAILABLE", allow: false, revoke: true, origin: "", feature: "IMAGE")
        let changed = option("CHANGED", revoke: true, feature: "ASR", batchable: true)
        let withdrawn = option("REVOKED", feature: "ITEM_PUT", batchable: true)
        let ask = option(feature: "ITEM_FIND", batchable: true)
        let page = AiConsentPage(userId: 7, familyId: 2, options: [granted, withdrawn, context, missing, changed, ask])
        XCTAssertEqual(AiConsentBatch.allow.rawValue, "/store/ai-consent/all")
        XCTAssertEqual(AiConsentBatch.revoke.rawValue, "/store/ai-consent/revoke-all")
        XCTAssertEqual(page.batchRows(.allow).map(\.feature), ["ITEM_PUT", "ASR", "ITEM_FIND"])
        let body = try XCTUnwrap(page.batch(.revoke, user: 7, family: 2))
        XCTAssertEqual(body.entries.map(\.feature), ["CHAT", "ASSISTANT_CONTEXT", "IMAGE", "ASR"])
        XCTAssertTrue(body.entries.allSatisfy(\.fallback))
        let json = String(decoding: try JSONEncoder().encode(body), as: UTF8.self)
        XCTAssertFalse(json.contains("models.invalid"))
        XCTAssertNil(page.batch(.revoke, user: 8, family: 2))
        XCTAssertNil(page.batch(.revoke, user: 7, family: 3))
        let empty = AiConsentPage(userId: 7, familyId: 2, options: [withdrawn, ask])
        XCTAssertNil(empty.batch(.revoke, user: 7, family: 2))
        let duplicate = AiConsentPage(userId: 7, familyId: 2, options: [granted, granted])
        XCTAssertNil(duplicate.batch(.revoke, user: 7, family: 2))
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
