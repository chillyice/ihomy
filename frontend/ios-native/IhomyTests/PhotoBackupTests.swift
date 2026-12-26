import Foundation
import XCTest
@testable import Ihomy

final class PhotoBackupTests: XCTestCase {
    func testQueueRestoresLostTransfersAndIgnoresOldCompletions() throws {
        let active = UUID()
        let interrupted = UUID()
        var queue = PhotoBackupQueue()
        queue.transfers = [active: "a", interrupted: "b"]
        queue.discover(["a", "b", "c"])
        XCTAssertEqual(queue.pending, ["c"])
        let data = try JSONEncoder().encode(queue)
        queue = try JSONDecoder().decode(PhotoBackupQueue.self, from: data)
        queue.recover(active: [active])
        queue.finish(interrupted, result: .success(false))
        XCTAssertEqual(queue.pending, ["c", "b"])
        XCTAssertTrue(queue.completed.isEmpty)
        queue.finish(active, result: .failure(BackupError("断网")))
        queue.retryFailed()
        XCTAssertEqual(queue.pending, ["c", "b", "a"])
        let retry = UUID()
        queue.transfers[retry] = queue.pending.removeLast()
        queue.finish(retry, result: .success(true))
        queue.finish(retry, result: .success(true))
        queue.discover(["a", "b", "c"])
        XCTAssertEqual(queue.pending, ["c", "b"])
        XCTAssertEqual(queue.skipped, 1)
        XCTAssertEqual(queue.completed, ["a"])
    }

    func testBackupIdentifiersAndMultipartContract() throws {
        for prefix in ["android:", "ios:", "mac:"] {
            XCTAssertTrue(PhotoBackupQueue.validKey(prefix + String(repeating: "x", count: 56)))
            XCTAssertFalse(PhotoBackupQueue.validKey(prefix + String(repeating: "x", count: 57)))
        }
        XCTAssertFalse(PhotoBackupQueue.validKey("ios:"))
        XCTAssertFalse(PhotoBackupQueue.validKey("ios:abc/def"))
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: dir) }
        let source = dir.appendingPathComponent("source")
        let body = dir.appendingPathComponent("multipart")
        try Data("abc".utf8).write(to: source)
        try PhotoBackupFiles.writeBody(from: source, to: body, ext: "jpg", mime: "image/jpeg",
                                       date: Date(timeIntervalSince1970: 1234), boundary: "test")
        let text = try String(contentsOf: body, encoding: .utf8)
        XCTAssertTrue(text.contains("name=\"file\"; filename=\"photo.jpg\""))
        XCTAssertTrue(text.contains("name=\"checksum\"\r\n\r\nba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"))
        XCTAssertTrue(text.contains("name=\"takenAt\"\r\n\r\n1234000"))
        XCTAssertTrue(text.hasSuffix("--test--\r\n"))
    }
}
