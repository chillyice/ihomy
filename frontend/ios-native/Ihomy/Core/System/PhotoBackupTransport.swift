import CryptoKit
import Foundation
import Photos
import UniformTypeIdentifiers

/// 与 /album/{albumId}/photos/backup 对齐。原图只按块读写，凭证只放在系统请求头。
enum PhotoBackupFiles {
    struct Prepared {
        let body: URL
        let boundary: String
    }

    private static let maximumBytes = 30 * 1024 * 1024

    static func directory() throws -> URL {
        let manager = FileManager.default
        var root = try manager.url(for: .applicationSupportDirectory, in: .userDomainMask,
                                   appropriateFor: nil, create: true)
            .appendingPathComponent("PhotoBackup", isDirectory: true)
        try manager.createDirectory(at: root, withIntermediateDirectories: true,
                                    attributes: [.protectionKey: FileProtectionType.completeUntilFirstUserAuthentication])
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        try root.setResourceValues(values)
        return root
    }

    static func fetchRecent() async throws -> [String] {
        let options = PHFetchOptions()
        options.predicate = NSPredicate(format: "creationDate >= %@", Date(timeIntervalSinceNow: -90 * 86400) as NSDate)
        options.sortDescriptors = [NSSortDescriptor(key: "creationDate", ascending: true)]
        let result = PHAsset.fetchAssets(with: .image, options: options)
        var ids: [String] = []
        for index in 0..<result.count {
            try Task.checkCancellation()
            ids.append(result.object(at: index).localIdentifier)
        }
        return ids
    }

    static func prepare(assetID: String, requestID: UUID) async throws -> Prepared {
        guard let asset = PHAsset.fetchAssets(withLocalIdentifiers: [assetID], options: nil).firstObject,
              let resource = PHAssetResource.assetResources(for: asset).first(where: { $0.type == .photo }) else {
            throw BackupError("照片已移除或未授权，请重新选择允许访问的照片。")
        }
        let root = try directory()
        let raw = root.appendingPathComponent(requestID.uuidString + ".source")
        let body = root.appendingPathComponent(requestID.uuidString + ".multipart")
        defer { try? FileManager.default.removeItem(at: raw) }

        let options = PHAssetResourceRequestOptions()
        // 仅 Wi-Fi 模式下由调用方先核对网络，再允许下载 iCloud 原图。
        options.isNetworkAccessAllowed = true
        try await PHAssetResourceManager.default().writeData(for: resource, toFile: raw, options: options)
        try Task.checkCancellation()
        let type = UTType(resource.uniformTypeIdentifier)
        let ext = type?.preferredFilenameExtension ?? "jpg"
        let mime = type?.preferredMIMEType ?? "image/jpeg"
        let boundary = "ihomy-" + requestID.uuidString
        do {
            try writeBody(from: raw, to: body, ext: ext, mime: mime,
                          date: asset.creationDate, boundary: boundary)
            return Prepared(body: body, boundary: boundary)
        } catch {
            try? FileManager.default.removeItem(at: body)
            throw error
        }
    }

    static func writeBody(from raw: URL, to body: URL, ext: String, mime: String,
                          date: Date?, boundary: String) throws {
        let source = try FileHandle(forReadingFrom: raw)
        defer { try? source.close() }
        let count = try source.seekToEnd()
        guard count > 0, count <= UInt64(maximumBytes) else {
            throw BackupError("原图为空或超过 30 MB，请单独处理。")
        }
        try source.seek(toOffset: 0)
        let header = "--\(boundary)\r\nContent-Disposition: form-data; name=\"file\"; filename=\"photo.\(ext)\"\r\nContent-Type: \(mime)\r\n\r\n"
        try Data(header.utf8).write(to: body, options: .completeFileProtectionUntilFirstUserAuthentication)
        let target = try FileHandle(forWritingTo: body)
        defer { try? target.close() }
        try target.seekToEnd()
        var hash = SHA256()
        while let chunk = try source.read(upToCount: 256 * 1024), !chunk.isEmpty {
            try Task.checkCancellation()
            hash.update(data: chunk)
            try target.write(contentsOf: chunk)
        }
        let checksum = hash.finalize().map { String(format: "%02x", $0) }.joined()
        func field(_ key: String, _ value: String) throws {
            let item = "\r\n--\(boundary)\r\nContent-Disposition: form-data; name=\"\(key)\"\r\n\r\n\(value)"
            try target.write(contentsOf: Data(item.utf8))
        }
        try field("checksum", checksum)
        if let date { try field("takenAt", String(Int64(date.timeIntervalSince1970 * 1000))) }
        try target.write(contentsOf: Data("\r\n--\(boundary)--\r\n".utf8))
    }
}

struct BackupError: LocalizedError {
    let message: String
    init(_ message: String) { self.message = message }
    var errorDescription: String? { message }
}

/// URLSession 的串行委托队列接收响应。只有服务端确认创建或去重后才推进完成记录。
final class PhotoBackupTransport: NSObject, URLSessionDataDelegate, @unchecked Sendable {
    static let identifier = "top.ihomy.app.photo-backup"
    private var responses: [Int: Data] = [:]
    private var progress: [Int: PhotoTransferProgress] = [:]

    struct Receipt: Decodable {
        struct Outcome: Decodable { let skipped: Bool }
        let code: Int
        let data: Outcome?
        let message: String?
    }

    func makeSession() -> URLSession {
        let config = URLSessionConfiguration.background(withIdentifier: Self.identifier)
        config.sessionSendsLaunchEvents = true
        config.httpMaximumConnectionsPerHost = 2
        config.httpShouldSetCookies = false
        config.httpCookieStorage = nil
        config.timeoutIntervalForResource = 24 * 3600
        return URLSession(configuration: config, delegate: self, delegateQueue: nil)
    }

    func urlSession(_ session: URLSession, dataTask: URLSessionDataTask, didReceive data: Data) {
        let id = dataTask.taskIdentifier
        guard (responses[id]?.count ?? 0) + data.count <= 256 * 1024 else {
            dataTask.cancel()
            return
        }
        responses[id, default: Data()].append(data)
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didSendBodyData bytesSent: Int64,
                    totalBytesSent: Int64, totalBytesExpectedToSend: Int64) {
        guard let key = task.taskDescription, let requestID = UUID(uuidString: key) else { return }
        let current = PhotoTransferProgress(sent: totalBytesSent, total: totalBytesExpectedToSend)
        guard current.shouldPublish(after: progress[task.taskIdentifier]) else { return }
        progress[task.taskIdentifier] = current
        DispatchQueue.main.async {
            PhotoBackupManager.shared.updateProgress(requestID, current)
        }
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        progress.removeValue(forKey: task.taskIdentifier)
        let bytes = responses.removeValue(forKey: task.taskIdentifier) ?? Data()
        guard let key = task.taskDescription, let requestID = UUID(uuidString: key) else { return }
        let status = (task.response as? HTTPURLResponse)?.statusCode ?? 0
        let receipt = try? JSONDecoder().decode(Receipt.self, from: bytes)
        let result: Result<Bool, BackupError>
        if error == nil, (200..<300).contains(status), receipt?.code == 0, let outcome = receipt?.data {
            result = .success(outcome.skipped)
        } else {
            let message = status == 401 || receipt?.code == 401 ? "登录已过期，请回到应用重试。" :
                (receipt?.message ?? error?.localizedDescription ?? "上传未确认，请重试。")
            result = .failure(BackupError(message))
        }
        DispatchQueue.main.async {
            PhotoBackupManager.shared.completed(requestID, result: result)
        }
    }

    func urlSessionDidFinishEvents(forBackgroundURLSession session: URLSession) {
        DispatchQueue.main.async {
            PhotoBackupManager.shared.finishBackgroundEvents()
        }
    }
}
