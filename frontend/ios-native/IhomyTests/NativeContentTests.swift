import Foundation
import XCTest
@testable import Ihomy

final class NativeContentTests: XCTestCase {
    func testBlogColumnBreakAccountsForShortDrafts() {
        XCTAssertEqual(BlogColumns.split([], gap: 16), 0)
        XCTAssertEqual(BlogColumns.split([88], gap: 16), 1)
        XCTAssertEqual(BlogColumns.split([200, 200, 200, 200, 200], gap: 16), 3)
        XCTAssertEqual(BlogColumns.split([200, 200, 200, 200, 120], gap: 16), 2)
        XCTAssertEqual(BlogColumns.split([350, 110, 110, 110], gap: 12), 1)
    }

    func testDiaryUsesWebMaterialsAndInk() {
        let authors: [Int64] = [1, 2, 3, 7, 73001]
        XCTAssertEqual(authors.map { DiaryCatalog.coverVariant($0, seed: 47) }, [1, 2, 0, 1, 2])
        XCTAssertEqual(DiaryCatalog.inkColors.count, 28)
        XCTAssertEqual(DiaryCatalog.defaultInk(dusk: false), "#1A1A1A")
        XCTAssertEqual(DiaryCatalog.defaultInk(dusk: true), "#F5F2EA")
    }

    @MainActor
    func testRecentBookMergeKeepsProgressAndRequiresSameAccount() throws {
        let older = try XCTUnwrap(MobileLastDoingStore.normalize(raw: [
            "kind": "BOOK", "id": 7, "title": "前版", "at": 500, "progress": 41
        ]))
        let newer = try XCTUnwrap(MobileLastDoingStore.normalize(raw: [
            "kind": "BOOK", "id": "7", "title": "新版", "at": 900
        ]))
        let merged = RecentDoingSync.merge([newer, older], uid: 3)
        XCTAssertEqual(merged.count, 1)
        XCTAssertEqual(merged.first?.title, "新版")
        XCTAssertEqual(merged.first?.progress, 41)
        let raw = try XCTUnwrap(RecentDoingSync.encode(merged, uid: 3))
        XCTAssertEqual(MobileLastDoingStore.parse(raw: raw, uid: 3), merged)
        XCTAssertTrue(MobileLastDoingStore.parse(raw: raw, uid: 4).isEmpty)
    }

    @MainActor
    func testRecentListCapsAtEightAndRejectsBadDestinations() {
        var entries = (1...10).compactMap { index in
            MobileLastDoingStore.normalize(raw: [
                "kind": "BOOK", "id": index, "title": "书 \(index)", "at": 1000 + index
            ])
        }
        entries.append(MobileDoingEntry(kind: "CINEMA", targetId: "5", title: "无效", at: 2000,
                                        progress: nil, episodeId: "../other", episodeCode: nil, authorId: nil))
        let merged = RecentDoingSync.merge(entries, uid: 1)
        XCTAssertEqual(merged.map(\.targetId), ["10", "9", "8", "7", "6", "5", "4", "3"])
    }

    @MainActor
    func testChatCardRequiresInternalDestinationAndShareableContent() throws {
        func card(_ url: String) -> ChatObjectItem {
            ChatObjectItem(objType: "BOOK", objId: "5", title: "图书", sub: "作者", url: url,
                           cover: "/files/books/cover.jpg", kindLabel: "图书")
        }
        let payload = try XCTUnwrap(chatBuildCardPayload(card("/library?book=5")))
        XCTAssertEqual(payload["url"] as? String, "/library?book=5")
        XCTAssertEqual(payload["objId"] as? String, "5")
        XCTAssertNil(chatBuildCardPayload(card("//example.org")))
        XCTAssertNil(chatBuildCardPayload(card("/\\example.org")))
        XCTAssertNil(chatBuildCardPayload(card("https://example.org")))
        XCTAssertFalse(ChatShareDraft.canShare(" private "))
        XCTAssertTrue(ChatShareDraft.canShare("FAMILY"))
    }

    @MainActor
    func testPhotoLinksUseWebShareIdAndPreservePhotoQuery() throws {
        let photo = AlbumShareLink.shareId(1)
        XCTAssertEqual(photo, "17wdrqp")
        let path = "/album/shared/demo?p=\(photo)"
        let url = try XCTUnwrap(chatCardURL(path))
        XCTAssertEqual(url.path, "/album/shared/demo")
        XCTAssertEqual(url.query, "p=17wdrqp")
    }

    @MainActor
    func testDiaryJumpAccountsForMultiPageEntries() throws {
        let json = [["id": 1, "content": String(repeating: "日记正文\n", count: 150)] as [String: Any],
                    ["id": 2, "content": "最后一篇"]]
        let entries = try JSONDecoder().decode([DiaryItem].self, from: JSONSerialization.data(withJSONObject: json))
        let pages = DiaryLayout.bookPages(entries)
        let position = DiaryLayout.startPage(of: 1, in: entries)
        XCTAssertGreaterThan(position, 1)
        let page = try XCTUnwrap(pages.dropFirst(position).first)
        XCTAssertEqual(page.entryIndex, 1)
        XCTAssertEqual(page.pageIndex, 0)
    }

    @MainActor
    func testMappingTaskAcceptsStringOrNumber() throws {
        let decoder = JSONDecoder()
        for json in [#"{"taskId":"42"}"#, #"{"taskId":42}"#] {
            let item = try decoder.decode(CinemaStorageMapResponse.self, from: Data(json.utf8))
            XCTAssertEqual(item.taskId, "42")
        }
    }
}
