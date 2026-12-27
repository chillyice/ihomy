import Foundation
import XCTest
@testable import Ihomy

final class ProfileEditTests: XCTestCase {
    private let saved = UserLabelRequest(label: "家人", color: "#cc1122")

    func testEncodingIncludesExplicitClearsWithoutChangingFamilyOrStatus() throws {
        let edit = try ProfileEdit(nickname: "  小禾 ", avatar: "", birthday: "", gender: 0,
                                  label: saved, savedLabel: saved)
        let data = try JSONEncoder().encode(edit.profile)
        let body = try XCTUnwrap(try JSONSerialization.jsonObject(with: data) as? [String: Any])
        XCTAssertEqual(Set(body.keys), ["nickname", "avatar", "birthday", "gender"])
        XCTAssertTrue(body["birthday"] is NSNull)
        XCTAssertEqual(body["avatar"] as? String, "")
        XCTAssertEqual(body["nickname"] as? String, "小禾")
        XCTAssertEqual(edit.labelChange, .unchanged)
    }

    func testFamilyLabelClearsOnlyWhenPreviouslySaved() {
        let none = UserLabelRequest(label: " ", color: nil)
        XCTAssertEqual(none.change(from: nil), .unchanged)
        XCTAssertEqual(none.change(from: none), .unchanged)
        XCTAssertEqual(none.change(from: saved), .remove)
        XCTAssertEqual(saved.change(from: nil), .unchanged)
        XCTAssertEqual(saved.change(from: none), .save(saved))
    }

    func testColorNormalizesWithoutWritingTheSameValueTwice() {
        let new = UserLabelRequest(label: " 家人 ", color: "invalid")
        XCTAssertEqual(new.color, "#C9807A")
        XCTAssertEqual(new.change(from: saved), .save(new))
        XCTAssertEqual(saved.change(from: UserLabelRequest(label: "家人", color: "#CC1122")), .unchanged)
    }

    func testNoSilentTruncationAtServerLengthLimits() {
        func edit(_ nickname: String, _ label: String) throws -> ProfileEdit {
            try ProfileEdit(nickname: nickname, avatar: "", birthday: "2000-02-29", gender: 2,
                            label: UserLabelRequest(label: label, color: nil), savedLabel: saved)
        }
        XCTAssertThrowsError(try edit("  ", "小禾"))
        XCTAssertThrowsError(try edit(String(repeating: "名", count: 51), "小禾"))
        XCTAssertThrowsError(try edit("家人", String(repeating: "🌻", count: 11)))
        XCTAssertEqual(try edit(String(repeating: "名", count: 50), String(repeating: "🌻", count: 10)).profile.birthday, "2000-02-29")
    }
}
