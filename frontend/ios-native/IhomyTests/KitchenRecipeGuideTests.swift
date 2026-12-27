import Foundation
import XCTest
@testable import Ihomy

final class KitchenRecipeGuideTests: XCTestCase {
    #if canImport(UIKit)
    @MainActor
    func testRotatingDuringCookingKeepsNavigationUntilDismissal() {
        let layout = DeviceLayoutStore()
        layout.update(size: CGSize(width: 744, height: 1133), idiom: .pad)
        let editor = UUID()
        layout.holdRecipeShell(editor)
        layout.update(size: CGSize(width: 1133, height: 744))
        XCTAssertTrue(layout.isMobileLayout)
        XCTAssertTrue(layout.isWide)
        let guide = UUID()
        layout.holdRecipeShell(guide)
        layout.releaseRecipeShell(editor)
        XCTAssertTrue(layout.isMobileLayout)
        layout.releaseRecipeShell(guide)
        XCTAssertFalse(layout.isMobileLayout)
    }
    #endif

    func testReadsLegacyAndRichSteps() throws {
        let raw = #"[{"content":"切段","image_url":"/files/old.jpg"},{"audio_url":"/files/recipes/8/1_abc.wav"},{"heat":"LOW","timer_seconds":90,"ingredients":[{"name":"生抽","quantity":0.5,"unit":"勺"}]}]"#
        let steps = kitchenParseJSONArray(raw, as: [KitchenRecipeStep].self)
        XCTAssertEqual(steps.count, 3)
        XCTAssertEqual(steps.filter(\.hasContent).count, 3)
        XCTAssertEqual(steps.first?.image_url, "/files/old.jpg")
        XCTAssertEqual(steps.last?.ingredients.first?.quantity, "0.5")
        XCTAssertEqual(steps.last?.timer_seconds, 90)
        XCTAssertEqual(steps.last?.heat, "LOW")
        XCTAssertEqual(kitchenParseJSONArray(kitchenEncodeJSONArray(steps), as: [KitchenRecipeStep].self), steps)
    }

    func testStandaloneContentAndInvalidTimer() throws {
        XCTAssertFalse(KitchenRecipeStep(content: "  \n").hasContent)
        XCTAssertTrue(KitchenRecipeStep(audio_url: "/files/recipes/8/1_abc.wav").hasContent)
        XCTAssertTrue(KitchenRecipeStep(heat: "OFF").hasContent)
        XCTAssertTrue(KitchenRecipeStep(timer_seconds: 10).hasContent)
        XCTAssertTrue(KitchenRecipeStep(ingredients: [KitchenRecipeIngredient(name: "盐")]).hasContent)
        XCTAssertTrue(KitchenRecipeStep(video_url: "/files/recipes/8/2_abc.mp4", timer_seconds: 30).visualOnly)
        XCTAssertTrue(KitchenRecipeStep(image_url: "/files/old.jpg").visualOnly)
        XCTAssertFalse(KitchenRecipeStep(content: "切段", image_url: "/files/old.jpg").visualOnly)
        XCTAssertFalse(KitchenRecipeStep(image_url: "/files/old.jpg", audio_url: "/files/recipes/8/1_abc.wav").visualOnly)
        let raw = #"[{"heat":"INVALID","timer_seconds":86400,"ingredients":[{"name":" "}]}]"#
        let invalid = try XCTUnwrap(kitchenParseJSONArray(raw, as: [KitchenRecipeStep].self).first)
        XCTAssertFalse(invalid.hasContent)
    }

    func testPayloadPreservesVoiceAndVersion() throws {
        let step = KitchenRecipeStep(audio_url: "/files/recipes/8/1_abc.wav")
        let draft = KitchenRecipeDraft(name: "番茄炒蛋", coverImage: "", cuisine: "", category: "HOT",
                                       flavor: "", description: "", ingredients: [], equipment: [], steps: [step])
        let request = draft.request
        let json = try XCTUnwrap(JSONSerialization.jsonObject(with: JSONEncoder().encode(request)) as? [String: Any])
        XCTAssertEqual(json["stepVersion"] as? Int, 2)
        XCTAssertEqual(kitchenParseJSONArray(json["steps"] as? String, as: [KitchenRecipeStep].self), [step])
    }

    func testClockAndDeadline() {
        let end = Date(timeIntervalSince1970: 12345)
        XCTAssertEqual(kitchenStepTimeLeft(end, now: end.addingTimeInterval(-12.2)), 13)
        XCTAssertEqual(kitchenStepTimeLeft(end, now: end.addingTimeInterval(1)), 0)
        XCTAssertEqual(kitchenStepClock(5), "00:05")
        XCTAssertEqual(kitchenStepClock(3599), "59:59")
        XCTAssertEqual(kitchenStepClock(86399), "23:59:59")
    }
}
