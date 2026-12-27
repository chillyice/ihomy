import Foundation
import XCTest
@testable import Ihomy

final class AlbumPhotoContractTests: XCTestCase {
    func testOrdinaryUploadNeedsOnePhotoInTargetAlbum() throws {
        let saved = try JSONDecoder().decode([AlbumUploadReceipt].self, from: Data(#"[{"id":16,"albumId":8}]"#.utf8))
        XCTAssertNoThrow(try AlbumUploadReceipt.verifyOne(saved, albumId: 8))
        XCTAssertThrowsError(try AlbumUploadReceipt.verifyOne([], albumId: 8))
        XCTAssertThrowsError(try AlbumUploadReceipt.verifyOne(saved + saved, albumId: 8))
        XCTAssertThrowsError(try AlbumUploadReceipt.verifyOne(saved, albumId: 9))
        XCTAssertThrowsError(try AlbumUploadReceipt.verifyOne([.init(id: 0, albumId: 8)], albumId: 8))
    }

    private func target(_ albumVisibility: String, _ photoVisibility: String?, shared: Bool = false,
                        albumId: Int64 = 8, url: String = "/files/photo.jpg") throws -> AlbumShareLink.Destination? {
        let albumData = Data(#"{"id":8,"visibility":"\#(albumVisibility)","shareToken":"my_token"}"#.utf8)
        let album = try JSONDecoder().decode(AlbumEntity.self, from: albumData)
        var row: [String: Any] = ["id": 16, "url": url]
        if !shared { row["albumId"] = albumId }
        if let photoVisibility { row["visibility"] = photoVisibility }
        let photo = try JSONDecoder().decode(PhotoItem.self, from: JSONSerialization.data(withJSONObject: row))
        return AlbumShareLink.destination(album: album, photo: photo, sharedLink: shared)
    }

    func testPublicLinksRequirePublicPhotosAndDiscardSignedCovers() throws {
        let path = "/album/shared/my_token?p=" + AlbumShareLink.shareId(16)
        let photo = try XCTUnwrap(target("PUBLIC", "PUBLIC"))
        XCTAssertEqual(photo.path, path)
        XCTAssertEqual(photo.cover, "/files/photo.jpg")
        XCTAssertTrue(photo.publicLink?.hasSuffix(path) == true)
        let shared = try XCTUnwrap(target("PUBLIC", nil, shared: true, url: "/api/storage/file-signed?test"))
        XCTAssertEqual(shared.path, path)
        XCTAssertEqual(shared.cover, "")
        XCTAssertNil(try target("PUBLIC", nil)?.publicLink)
        XCTAssertEqual(try target("PUBLIC", "PUBLIC", url: "/files/photo.jpg?sign=test")?.cover, "")
    }

    func testPrivateIsBlockedAndFamilyLinksUseAuthenticatedRoute() throws {
        let path = "/album/8?p=" + AlbumShareLink.shareId(16)
        for scope in ["FAMILY", "CIRCLE"] {
            for pair in [(scope, "PUBLIC"), ("PUBLIC", scope)] {
                let item = try XCTUnwrap(target(pair.0, pair.1))
                XCTAssertEqual(item.path, path)
                XCTAssertNil(item.publicLink)
                XCTAssertEqual(item.cover, "")
            }
        }
        XCTAssertNil(try target("PRIVATE", "PUBLIC"))
        XCTAssertNil(try target("PUBLIC", "PRIVATE"))
        XCTAssertNil(try target("PUBLIC", "PUBLIC", albumId: 18))
        XCTAssertEqual(AlbumShareLink.base(token: "bad/path"), "")
    }
}
