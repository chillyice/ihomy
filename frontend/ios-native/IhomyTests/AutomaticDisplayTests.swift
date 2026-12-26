import Foundation
import XCTest
@testable import Ihomy

final class AutomaticDisplayTests: XCTestCase {
    private func surface(_ route: NativeRoute? = nil, home: Bool = true, active: Bool = true,
                         loggedIn: Bool = true, role: String = "MEMBER", child: Bool = false,
                         busy: Bool = false) -> AutomaticDisplayRules.Surface {
        AutomaticDisplayRules.surface(route: route, home: home, active: active, loggedIn: loggedIn,
                                      role: role, childMode: child, busy: busy)
    }

    func testMorningOnlyOnHomeOncePerLocalDate() {
        let today = "2026-12-26"
        XCTAssertTrue(AutomaticDisplayRules.morning(surface: surface(), enabled: true, today: today, last: nil))
        XCTAssertTrue(AutomaticDisplayRules.morning(surface: surface(), enabled: true, today: today, last: "2026-12-25"))
        XCTAssertFalse(AutomaticDisplayRules.morning(surface: surface(), enabled: true, today: today, last: today))
        XCTAssertFalse(AutomaticDisplayRules.morning(surface: surface(), enabled: false, today: today, last: nil))
        XCTAssertFalse(AutomaticDisplayRules.morning(surface: surface(home: false), enabled: true, today: today, last: nil))
        XCTAssertFalse(AutomaticDisplayRules.morning(surface: surface(.schedule), enabled: true, today: today, last: nil))
    }

    func testBusyProtectedAndBackgroundContextsNeverCoverTheCurrentTask() {
        XCTAssertEqual(surface(active: false), .blocked)
        XCTAssertEqual(surface(loggedIn: false), .blocked)
        XCTAssertEqual(surface(role: "OPS"), .blocked)
        XCTAssertEqual(surface(role: "CHILD"), .blocked)
        XCTAssertEqual(surface(child: true), .blocked)
        XCTAssertEqual(surface(busy: true), .blocked)
        XCTAssertEqual(surface(.schedule), .standby)
        XCTAssertEqual(surface(home: false), .standby)
        let protected: [NativeRoute] = [
            .chat, .library, .blogDetail("12"), .blogEdit(nil), .diaryBook("13"), .music,
            .cinemaDetail("14"), .tool("gba"), .homestead, .vault, .web(path: "/games", title: "游戏"),
        ]
        for route in protected { XCTAssertEqual(surface(route), .blocked, route.title) }
    }

    func testInteractionResetsDeadlineAndDisabledSaverNeverRuns() {
        let now = ContinuousClock.now
        let touched = now.advanced(by: .seconds(23))
        var prefs = SettingsScreensaverPrefs()
        prefs.idleMinutes = 2
        XCTAssertEqual(AutomaticDisplayRules.deadline(last: now, prefs: prefs), now.advanced(by: .seconds(120)))
        XCTAssertEqual(AutomaticDisplayRules.deadline(last: touched, prefs: prefs), now.advanced(by: .seconds(143)))
        prefs.enabled = false
        XCTAssertNil(AutomaticDisplayRules.deadline(last: touched, prefs: prefs))
    }

    func testDefaultSaverGoesDarkAtNightAndRestartsAtSeven() throws {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = try XCTUnwrap(TimeZone(secondsFromGMT: 0))
        let midnight = try XCTUnwrap(calendar.date(from: DateComponents(year: 2026, month: 12, day: 26)))
        func phase(_ minute: Int) -> AutomaticDisplayRules.Phase {
            AutomaticDisplayRules.phase(entered: midnight, now: midnight.addingTimeInterval(Double(minute * 60)), calendar: calendar)
        }
        XCTAssertEqual(phase(419), .night)
        XCTAssertEqual(phase(420), .day)
        XCTAssertEqual(phase(449), .day)
        XCTAssertEqual(phase(450), .dim)
        XCTAssertEqual(phase(1320), .night)
    }
}
