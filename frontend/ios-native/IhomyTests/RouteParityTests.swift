import Foundation
import XCTest
@testable import Ihomy

final class RouteParityTests: XCTestCase {
    func testKitchenAndTagPagesLeaveRoomForControls() {
        for path in ["/kitchen", "/kitchen/recipe/7/edit", "/kitchen/meal?day=2026-12-29", "/touch?new=1", "/n/Qwerty1234567890_ab-CD"] {
            XCTAssertTrue(WebRouteResolver.isKitchenOrTouch(path), path)
        }
        for path in ["/kitchens", "/touchscreen", "/notification", "/tools?path=/kitchen", "/album"] {
            XCTAssertFalse(WebRouteResolver.isKitchenOrTouch(path), path)
        }
    }

    func testPublicEntryPointsKeepTheirNativeDestinations() {
        XCTAssertEqual(WebRouteResolver.route(for: "/album"), .album)
        XCTAssertEqual(WebRouteResolver.route(for: "/chat"), .chat)
        XCTAssertEqual(WebRouteResolver.route(for: "/kitchen"), .kitchen)
        XCTAssertEqual(WebRouteResolver.route(for: "/notification"), .notifications)
    }

    func testDownloadsUseCountedRouteAndEncodeFileName() throws {
        for page in ["app", "bit_pouch", "kada"] {
            let file = "发布包 1.0+2&x.apk"
            let url = try XCTUnwrap(AppConfig.productDownloadURL(page: page, file: file))
            XCTAssertTrue(AppConfig.isSameOrigin(url))
            XCTAssertTrue(url.path.hasSuffix("/public/product/download"))
            XCTAssertFalse(url.absoluteString.contains("+"))
            let parts = try XCTUnwrap(URLComponents(url: url, resolvingAgainstBaseURL: false))
            XCTAssertEqual(parts.queryItems, [URLQueryItem(name: "page", value: page), URLQueryItem(name: "file", value: file)])
        }
        XCTAssertNil(AppConfig.productDownloadURL(page: "app", file: ""))
    }

    func testMediaUsesTheSelectedResource() {
        XCTAssertEqual(WebRouteResolver.route(for: "/album/3?p=3R"), .albumDetail(3, photo: "3r"))
        XCTAssertEqual(WebRouteResolver.route(for: "/album/shared/share_1?p=abc"), .albumShared("share_1", photo: "abc"))
        XCTAssertEqual(WebRouteResolver.route(for: "/album?cascade=1"), .photoCascade)
        XCTAssertEqual(WebRouteResolver.route(for: "/cascade"), .photoCascade)
        XCTAssertEqual(WebRouteResolver.route(for: "/library?book=46"), .libraryBook(46))
        XCTAssertEqual(WebRouteResolver.route(for: "/cinema/827?ep=160"), .cinemaDetail("827", episode: "160"))
        XCTAssertEqual(WebRouteResolver.route(for: "/diary/book/4?entry=52"), .diaryBook("4", entry: "52"))
        XCTAssertEqual(WebRouteResolver.route(for: "/health/shared/abc-23"), .healthShared("abc-23"))
    }

    func testInvalidSelectionDoesNotSelectAnotherResource() {
        XCTAssertEqual(WebRouteResolver.route(for: "/album/3?p=verylong"), .albumDetail(3))
        XCTAssertEqual(WebRouteResolver.route(for: "/library?book=0"), .library)
        XCTAssertEqual(WebRouteResolver.route(for: "/library?book=-1"), .library)
        XCTAssertEqual(WebRouteResolver.route(for: "/cinema/44?ep=oops"), .cinemaDetail("44"))
        XCTAssertEqual(WebRouteResolver.route(for: "/diary/book/4?entry=x"), .diaryBook("4"))
        XCTAssertEqual(WebRouteResolver.route(for: "/health/shared/.."), .health)
    }

    func testInternalOriginAndScheme() throws {
        let origin = try XCTUnwrap(URL(string: "https://example.invalid"))
        let pairs = [
            ("ihomy://album/shared/abc-1?p=12", "/album/shared/abc-1"),
            ("ihomy:///kitchen/recipe/8/edit", "/kitchen/recipe/8/edit"),
            ("ihomy://settings?tab=theme", "/settings"),
            ("https://example.invalid:443/album/3", "/album/3")
        ]
        for (raw, expected) in pairs {
            let url = try XCTUnwrap(URL(string: raw))
            XCTAssertEqual(WebRouteResolver.internalPath(for: url, origin: origin), expected)
        }
        for raw in ["https://other.invalid/album", "http://example.invalid/album", "https://example.invalid:8443/album",
                    "https://user@example.invalid/album", "ihomy://other.invalid/album", "//other.invalid/album"] {
            let url = try XCTUnwrap(URL(string: raw))
            XCTAssertNil(WebRouteResolver.internalPath(for: url, origin: origin))
        }
        let url = try XCTUnwrap(URL(string: pairs[0].0))
        XCTAssertEqual(WebRouteResolver.route(for: pairs[0].1, query: url), .albumShared("abc-1", photo: "12"))
    }

    func testMediaCredentialsStayAtTheConfiguredOrigin() throws {
        let source = try XCTUnwrap(URL(string: "https://example.invalid"))
        let explicit = try XCTUnwrap(URL(string: "https://example.invalid:443/files/1"))
        XCTAssertTrue(AppConfig.isSameOrigin(explicit, origin: source))
        for raw in ["https://example.invalid:8443/files/1", "http://example.invalid/files/1",
                    "https://user@example.invalid/files/1", "https://cdn.invalid/files/1", "//example.invalid/files/1"] {
            XCTAssertFalse(AppConfig.isSameOrigin(try XCTUnwrap(URL(string: raw)), origin: source))
        }
        XCTAssertNil(AppConfig.fileURL("//example.invalid/files/1"))
        XCTAssertNotNil(AppConfig.fileURL("/files/1"))
    }

    func testHealthLinksSelectOnlyTheRequestedMetricGroup() {
        XCTAssertEqual(WebRouteResolver.route(for: "/health?tab=activity&metric=distance"),
                       .healthPane(.activity, metric: "DISTANCE"))
        XCTAssertEqual(WebRouteResolver.route(for: "/health?tab=vitals&metric=RESTING_HR"),
                       .healthPane(.vitals, metric: "RESTING_HR"))
        XCTAssertEqual(WebRouteResolver.route(for: "/health?tab=body&metric=STEPS"),
                       .healthPane(.body, metric: nil))
        XCTAssertEqual(WebRouteResolver.route(for: "/health?tab=sleep&metric=HEART_RATE"),
                       .healthPane(.sleep, metric: nil))
        XCTAssertEqual(WebRouteResolver.route(for: "/health?tab=overview"), .health)
        XCTAssertEqual(WebRouteResolver.route(for: "/health?tab=unknown"), .health)
        XCTAssertEqual(HealthTab.activity.defaultMetric, "STEPS")
        XCTAssertEqual(HealthTab.vitals.defaultMetric, "HEART_RATE")
        XCTAssertEqual(HealthTab.body.defaultMetric, "WEIGHT")
    }

    func testHomeShortcutsAndLists() {
        XCTAssertEqual(WebRouteResolver.route(for: "/book?tab=book&new=1&voice=1"), .bookAction(tab: "book", intent: "new"))
        XCTAssertEqual(WebRouteResolver.route(for: "/book?voice=1"), .bookAction(tab: nil, intent: "voice"))
        XCTAssertEqual(WebRouteResolver.route(for: "/wish?shopping=1"), .shopping)
        XCTAssertEqual(WebRouteResolver.route(for: "/item?view=map"), .itemAction(search: false, map: true))
        XCTAssertEqual(WebRouteResolver.route(for: "/settings?tab=daily"), .settingsSection("daily"))
        XCTAssertEqual(WebRouteResolver.route(for: "/member?tab=tree"), .tree)
        XCTAssertEqual(WebRouteResolver.route(for: "/plan?tab=plan&date=2026-10-19&focus=15&new=1"),
                       .schedulePage(filter: "RECENT", viewMode: "list", date: "2026-10-19", create: true, focus: "15"))
    }

    func testStandaloneMatchesWebWithoutHidingOtherPages() {
        for path in ["/kada", "/bit-pouch/", "/bit-pouch/tools/format?lang=json", "/wallpaper#today", "/games/homestead"] {
            XCTAssertTrue(WebRouteResolver.isStandalone(path), path)
        }
        for path in ["/bit-pouch-other", "/app", "/games", "/games/room/7", "/home", "/tools/markdown"] {
            XCTAssertFalse(WebRouteResolver.isStandalone(path), path)
        }
    }

    func testProductAndToolDirectoryOpenDifferentScreens() {
        XCTAssertEqual(WebRouteResolver.route(for: "/bit-pouch"), .bitPouch)
        for link in ["/bit-pouch/tools", "/tools/bit-pouch", "/bit-pouch/tools/markdown"] {
            XCTAssertEqual(WebRouteResolver.route(for: link), .bitPouchTools, link)
        }
        XCTAssertEqual(WebRouteResolver.route(for: "/bit-pouch/tools/format?lang=json#value"),
                       .web(path: "/bit-pouch/tools/format?lang=json#value", title: ""))
    }

    func testEditRoutesAndHostedQuery() {
        XCTAssertEqual(WebRouteResolver.route(for: "/kitchen/recipe/17/edit"), .kitchenRecipeEdit("17"))
        XCTAssertEqual(WebRouteResolver.route(for: "/blog/edit"), .blogEdit(nil))
        XCTAssertEqual(WebRouteResolver.route(for: "/blog/17"), .blogDetail("17"))
        XCTAssertEqual(WebRouteResolver.route(for: "/library/edit/1"), .libraryEdit("1"))
        XCTAssertEqual(WebRouteResolver.route(for: "/diary/edit/2"), .diaryEdit("2"))
        XCTAssertEqual(WebRouteResolver.route(for: "/games/room/5?from=a%26b#chat"),
                       .web(path: "/games/room/5?from=a%26b#chat", title: ""))
        XCTAssertEqual(WebRouteResolver.route(for: "/tools/json?view=source"),
                       .web(path: "/bit-pouch/tools/json?view=source", title: ""))
        XCTAssertNil(WebRouteResolver.route(for: "//other.invalid/home"))
    }
}
