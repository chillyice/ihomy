import SwiftUI
import UIKit
import XCTest
@testable import Ihomy

final class ToolNavigationLayoutTests: XCTestCase {
    @MainActor
    func testCatalogCardsUseTheSameRouteAndTitleAsDeepLinks() async throws {
        for tool in ToolsToolCatalog.tools {
            let path = "/tools/\(tool.id)"
            XCTAssertEqual(tool.route, try XCTUnwrap(WebRouteResolver.route(for: path)), path)
            XCTAssertEqual(tool.route.mobileWebPath, path)
            XCTAssertEqual(MobileNavigation.mobileHeaderTitle(for: tool.route), tool.title, path)
            XCTAssertFalse(WebRouteResolver.isStandalone(path))
        }
        let entries = ToolsToolCatalog.entries
        XCTAssertEqual(entries.first(where: { $0.id == "bit-pouch" })?.route, .bitPouchTools)
        XCTAssertEqual(entries.first(where: { $0.id == "kada" })?.route, .kada)
        for entry in entries {
            let path = entry.route.mobileWebPath
            XCTAssertTrue(WebRouteResolver.isStandalone(path))
            XCTAssertEqual(entry.route, try XCTUnwrap(WebRouteResolver.route(for: path)))
        }
    }

    @MainActor
    func testConversionPanesFitPortraitPadAndStackForNarrowOrAccessibleLayouts() throws {
        let width = try XCTUnwrap(UnitToolLayout.entryWidth(content: 720, mobile: false, accessibility: false))
        let right = 720 - UnitToolLayout.spacing - width
        XCTAssertEqual(width / right, 5.0 / 4.0, accuracy: 0.001)
        XCTAssertGreaterThanOrEqual(right - UnitToolLayout.cardPadding * 2, 256)
        XCTAssertNotNil(UnitToolLayout.entryWidth(content: 682, mobile: false, accessibility: false))
        XCTAssertNil(UnitToolLayout.entryWidth(content: 681, mobile: false, accessibility: false))
        XCTAssertNil(UnitToolLayout.entryWidth(content: 340, mobile: false, accessibility: false))
        XCTAssertNil(UnitToolLayout.entryWidth(content: 850, mobile: true, accessibility: false))
        XCTAssertNil(UnitToolLayout.entryWidth(content: 850, mobile: false, accessibility: true))
    }

    @MainActor
    func testUnitNameValueAndCopyButtonFitPhoneAndPad() async throws {
        let unit = try XCTUnwrap(ToolsUnitEngine.length.units.first { $0.id == "km" })
        for palette in [ThemePalettes.warmDawn, ThemePalettes.warmDusk] {
            let row = UnitComparisonRow(
                unit: unit, value: "123456789012345.678901234", selected: true,
                mobile: true, palette: palette, onSelect: {}, onCopy: { _ in }
            )
            // 320pt 手机扣除页面与卡片内边距，剩 256pt。数值换行，复制按钮仍完整可点。
            let compact = measure(row, width: 256)
            let wide = measure(row, width: 664)
            XCTAssertGreaterThanOrEqual(wide.height, 44)
            XCTAssertGreaterThan(compact.height, wide.height)
            let large = measure(row.dynamicTypeSize(.accessibility2), width: 256)
            XCTAssertGreaterThan(large.height, compact.height)

            let tablet = UnitComparisonRow(
                unit: unit, value: "0.001", selected: false,
                mobile: false, palette: palette, onSelect: {}, onCopy: { _ in }
            )
            XCTAssertGreaterThanOrEqual(measure(tablet, width: 280).height, 44)
        }
    }

    @MainActor
    func testAlbumRightPaneRemeasuresLongTitleBeforePlacingActions() async {
        let header = AlbumFlowLayout(spacing: 8) {
            Text("冬日家庭旅行从海边到山谷的合影与沿途风景")
                .font(.system(size: 17, weight: .semibold))
                .lineLimit(2)
            Text("公开").frame(width: 44, height: 24)
            HStack(spacing: 2) {
                ForEach(0..<3, id: \.self) { _ in
                    Color.clear.frame(width: 44, height: 44)
                }
            }
        }
        let narrow = measure(header, width: 240)
        let wide = measure(header, width: 720)
        XCTAssertGreaterThan(narrow.height, wide.height)
        XCTAssertGreaterThanOrEqual(narrow.height, 2 * 17 + 8 + 44)
    }

    @MainActor
    func testWarmAlbumBadgeContrastInBothModes() async {
        for palette in [ThemePalettes.warmDawn, ThemePalettes.warmDusk] {
            for code in ["PUBLIC", "CIRCLE", "FAMILY", "PRIVATE"] {
                let colors = AlbumVisibilityBadge.colors(for: code, palette: palette)
                let fg = luminance(colors.foreground)
                let bg = luminance(colors.background)
                let contrast = (max(fg, bg) + 0.05) / (min(fg, bg) + 0.05)
                XCTAssertGreaterThanOrEqual(contrast, 4.5, code)
            }
        }
    }

    @MainActor
    private func luminance(_ color: Color) -> Double {
        var red: CGFloat = 0, green: CGFloat = 0, blue: CGFloat = 0, alpha: CGFloat = 0
        XCTAssertTrue(UIColor(color).getRed(&red, green: &green, blue: &blue, alpha: &alpha))
        XCTAssertEqual(alpha, 1)
        func linear(_ channel: CGFloat) -> Double {
            let value = Double(channel)
            return value <= 0.04045 ? value / 12.92 : pow((value + 0.055) / 1.055, 2.4)
        }
        return linear(red) * 0.2126 + linear(green) * 0.7152 + linear(blue) * 0.0722
    }

    @MainActor
    private func measure<Content: View>(_ view: Content, width: CGFloat) -> CGSize {
        let host = UIHostingController(rootView: view.environment(\.locale, Locale(identifier: "zh_CN")))
        let size = host.sizeThatFits(in: CGSize(width: width, height: 1400))
        XCTAssertLessThanOrEqual(size.width, width + 0.5)
        XCTAssertGreaterThan(size.height, 0)
        return size
    }
}
