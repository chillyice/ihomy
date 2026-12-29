import XCTest
@testable import Ihomy

final class PanelHandoffTests: XCTestCase {
    func testChoiceRunsAfterDismissAndOnlyOnce() {
        var handoff = PanelHandoff()
        var seen: [String] = []
        for value in ["A", "B", "A"] {
            let before = seen
            handoff.enqueue(generation: 1) { seen.append(value) }
            handoff.enqueue(generation: 1) { XCTFail("一次选择不能执行两次") }
            XCTAssertEqual(seen, before)
            handoff.take(generation: 1)?()
            XCTAssertNil(handoff.take(generation: 1))
        }
        XCTAssertEqual(seen, ["A", "B", "A"])
    }

    func testCancelAndFamilyChangeDoNotApplyOldSelection() {
        var handoff = PanelHandoff()
        XCTAssertNil(handoff.take(generation: 1))
        handoff.enqueue(generation: 1) { XCTFail("不可将旧家庭操作带到新家庭") }
        XCTAssertNil(handoff.take(generation: 2))
        handoff.enqueue(generation: 2) {}
        XCTAssertNotNil(handoff.take(generation: 2))
    }
}
