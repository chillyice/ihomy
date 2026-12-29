import Foundation
import XCTest
@testable import Ihomy

final class GameDirectoryTests: XCTestCase {
    func testNativeDirectoryAndExplicitWebActions() {
        XCTAssertEqual(MobileNavigation.route(forPath: "/games"), .games)
        XCTAssertEqual(WebRouteResolver.route(for: "/games/?category=PUZZLE"), .games)
        XCTAssertEqual(WebRouteResolver.route(for: "/games?manage=1"), .web(path: "/games?manage=1", title: ""))
        XCTAssertEqual(WebRouteResolver.route(for: "/games/2048?room=91"), .web(path: "/games/2048?room=91", title: ""))
        XCTAssertEqual(WebRouteResolver.route(for: "/games/homestead"), .homestead)
    }

    func testCatalogMatchesSettingsAndHonorsBothLevelsOfGates() {
        let entries = GameDirectoryEntry.builtins { _ in true }
        XCTAssertEqual(Set(entries.map(\.path)).count, SettingsFeatureCatalog.games.count)
        XCTAssertTrue(entries.allSatisfy { MobileLastDoingStore.isGameDestination($0.path) })
        XCTAssertTrue(entries.allSatisfy { $0.category != .other })
        XCTAssertTrue(entries.contains { $0.path == "/games/cards/klondike" })
        XCTAssertTrue(entries.contains { $0.path == "/games/embed/space-cadet" })
        XCTAssertTrue(entries.contains { $0.path == "/games/eight-ball" })
        XCTAssertTrue(entries.contains { $0.path == "/games/embermoon" })
        XCTAssertTrue(MobileNavigation.isMobileGamePath("/games/embermoon"))
        XCTAssertTrue(GameDirectoryEntry.builtins { $0 != "games" }.isEmpty)
        let filtered = GameDirectoryEntry.builtins { $0 != "game:homestead" }
        XCTAssertEqual(filtered.count, entries.count - 1)
        XCTAssertFalse(filtered.contains { $0.path == "/games/homestead" })
    }

    func testImportedLinksOnlyOpenTheirSitePlayer() throws {
        let json = #"{"id":7,"name":"示例","type":"LINK","linkUrl":"https://example.invalid","category":" puzzle "}"#
        let link = try JSONDecoder().decode(ImportedGame.self, from: Data(json.utf8))
        XCTAssertEqual(link.entry?.path, "/games/web/7?category=PUZZLE")
        let desktop = ImportedGame(id: 8, name: "桌面游戏", type: "DESKTOP", category: "INVALID")
        XCTAssertEqual(desktop.entry?.path, "/games/play/8?category=OTHER")
        XCTAssertNil(ImportedGame(id: 0, name: "无效", type: "GBA", category: nil).entry)
        XCTAssertTrue(GameRoomSummary(id: 1, gameName: "2048", status: "WAITING").active)
        XCTAssertTrue(GameRoomSummary(id: 2, gameName: "2048", status: "PLAYING").active)
        XCTAssertFalse(GameRoomSummary(id: 3, gameName: "2048", status: "FINISHED").active)
    }

    func testOnlyTrustedGamePagesAndLabCanDismissTheHost() throws {
        for path in ["/games/2048?room=9", "/games/homestead", "/games/room/7", "/tools/light-lab"] {
            XCTAssertTrue(WebStartupPolicy.canReturnToHost(try XCTUnwrap(AppConfig.webURL(path))))
        }
        for path in ["/games", "/games?manage=1", "/games-other/2048", "/settings"] {
            XCTAssertFalse(WebStartupPolicy.canReturnToHost(try XCTUnwrap(AppConfig.webURL(path))))
        }
        XCTAssertFalse(WebStartupPolicy.canReturnToHost(try XCTUnwrap(URL(string: "https://example.invalid/games/2048"))))
    }
}
