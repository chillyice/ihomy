import SwiftUI
import UIKit
import XCTest
@testable import Ihomy

final class ScheduleLayoutTests: XCTestCase {
    func testPortraitSidebarReservesRoomForBothCards() {
        let layout = ScheduleWideColumnsLayout(spacing: 16, leftRatio: 0.62)
        // 1032pt 的 iPad 竖屏，在暖居侧栏与页面内边距之外实际约剩 728pt。
        let frames = layout.frames(for: 728) { index, width in
            CGSize(width: width, height: index == 0 ? 544 : 290)
        }
        XCTAssertEqual(frames.calendar, CGRect(x: 0, y: 0, width: 412, height: 544))
        XCTAssertEqual(frames.details, CGRect(x: 428, y: 0, width: 300, height: 290))
        XCTAssertEqual(frames.size, CGSize(width: 728, height: 544))
        XCTAssertGreaterThanOrEqual((frames.calendar.width - 32 - 6 * 4) / 7, 44)
    }

    func testWideWindowPreservesPreferredRatioAndTallerDetails() {
        let layout = ScheduleWideColumnsLayout(spacing: 16, leftRatio: 0.62)
        let frames = layout.frames(for: 1016) { index, width in
            CGSize(width: width, height: index == 0 ? 500 : 820)
        }
        XCTAssertEqual(frames.calendar.width, 620, accuracy: 0.01)
        XCTAssertEqual(frames.details.width, 380, accuracy: 0.01)
        XCTAssertEqual(frames.details.maxX, 1016, accuracy: 0.01)
        XCTAssertEqual(frames.size.height, 820)
    }

    func testNarrowSplitAndContentThatRefusesProposedWidthStackAndRemeasure() {
        let layout = ScheduleWideColumnsLayout(spacing: 16, leftRatio: 0.62)
        for width in [CGFloat(600), 679, 728] {
            let frames = layout.frames(for: width) { index, proposed in
                let minimum: CGFloat = index == 1 ? 325 : 360
                return CGSize(width: max(minimum, proposed), height: proposed < 500 ? 480 : 240)
            }
            XCTAssertEqual(frames.calendar, CGRect(x: 0, y: 0, width: width, height: 240))
            XCTAssertEqual(frames.details, CGRect(x: 0, y: 256, width: width, height: 240))
            XCTAssertEqual(frames.size, CGSize(width: width, height: 496))
        }
    }

    func testColumnThresholdAndNonfiniteLayoutProbes() {
        let layout = ScheduleWideColumnsLayout(spacing: 16, leftRatio: 0.62)
        for width in [CGFloat.zero, 320, 679, 680, 728, 1100, .infinity] {
            let frames = layout.frames(for: width) { _, available in
                XCTAssertTrue(available.isFinite)
                XCTAssertGreaterThanOrEqual(available, 0)
                return CGSize(width: available, height: 130)
            }
            XCTAssertEqual(frames.size.width, width.isFinite ? width : 1100, accuracy: 0.01)
            XCTAssertEqual(frames.details.minY > 0, width < 680)
            XCTAssertFalse(frames.calendar.intersects(frames.details))
        }
    }

    @MainActor
    func testActualTaskRowWrapsActionsOnPadAndPhoneInBothThemes() async throws {
        let suite = "ScheduleLayoutTests.\(UUID().uuidString)"
        defer { UserDefaults.standard.removePersistentDomain(forName: suite) }
        let theme = ThemeStore(defaults: try XCTUnwrap(UserDefaults(suiteName: suite)))
        let env = AppEnvironment(http: makeStubHTTPClient(), storage: MemorySessionStorage(), theme: theme)
        let item = try JSONDecoder().decode(ScheduleItem.self, from: Data(
            #"{"kind":"TASK","id":73002,"title":"阅读","date":"2026-12-27","time":"19:00","repeat":"DAILY"}"#.utf8
        ))
        for mode in [IhomyMode.dawn, .dusk] {
            theme.setMode(mode)
            env.layout.update(size: CGSize(width: 1032, height: 1376), idiom: .pad)
            let row = ScheduleRowView(item: item, hint: "每天", onOpen: {}, onEdit: {}, onDelete: {}, onToggle: {})
            // 当日卡 300pt，去掉 CardBox 的左右内边距后交给行的宽度是 268pt。
            let compact = measure(row, width: 268, env: env)
            let regular = measure(row, width: 720, env: env)
            XCTAssertGreaterThanOrEqual(compact.height, 2 * 44)
            XCTAssertLessThan(regular.height, compact.height)
            let shared = ScheduleRowView(item: item, hint: "每天", recordReadOnly: true, onOpen: {})
            XCTAssertLessThan(measure(shared, width: 268, env: env).height, compact.height)
            env.layout.update(size: CGSize(width: 320, height: 568), idiom: .phone)
            XCTAssertGreaterThanOrEqual(measure(row, width: 264, env: env).height, 2 * 44)
        }
    }

    @MainActor
    func testUndatedTitleAndMetadataLeaveActionsTheirOwnLine() async {
        let env = AppEnvironment(http: makeStubHTTPClient(), storage: MemorySessionStorage())
        env.layout.update(size: CGSize(width: 1032, height: 1376), idiom: .pad)
        let item = UndatedItem(kind: "PLAN", rawId: 7, title: "确认家庭旅行计划", createdAt: "2026-12-27",
                               planId: nil, planTitle: nil, done: false)
        let card = ScheduleUndatedView(items: [item], onArrange: { _ in }, onEdit: { _ in },
                                       onDelete: { _ in }, onToggle: { _ in }, onOpenPlan: { _ in })
        let compact = measure(card, width: 300, env: env)
        let regular = measure(card, width: 720, env: env)
        XCTAssertGreaterThanOrEqual(compact.height - regular.height, 44)
    }

    @MainActor
    private func measure<Content: View>(_ view: Content, width: CGFloat, env: AppEnvironment) -> CGSize {
        let host = UIHostingController(rootView: view.environment(env).environment(\.locale, Locale(identifier: "zh_CN")))
        let size = host.sizeThatFits(in: CGSize(width: width, height: 1400))
        XCTAssertLessThanOrEqual(size.width, width + 0.5)
        XCTAssertGreaterThan(size.height, 0)
        return size
    }
}
