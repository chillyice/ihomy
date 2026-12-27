import SwiftUI
import UIKit
import AVKit

// MARK: - 格式与文件类型(对应 Web FileBrowse.vue / FilePreviewPane.vue 工具函数)

enum StorageFormat {
    static func formatSize(_ bytes: Int64?) -> String {
        guard let bytes else { return "-" }
        if bytes < 1024 { return "\(bytes) B" }
        let kb = Double(bytes) / 1024
        if kb < 1024 { return String(format: "%.1f KB", kb) }
        let mb = kb / 1024
        if mb < 1024 { return String(format: "%.1f MB", mb) }
        return String(format: "%.1f GB", mb / 1024)
    }

    static func formatTime(_ ms: Double?) -> String {
        guard let ms, ms > 0 else { return "-" }
        let date = Date(timeIntervalSince1970: ms / 1000)
        return outputFormatter.string(from: date)
    }

    static func formatIsoTime(_ iso: String?) -> String {
        guard let iso, !iso.isEmpty else { return "-" }
        if let date = parseIso(iso) {
            return outputFormatter.string(from: date)
        }
        return String(iso.prefix(10))
    }

    static func formatTokenExpiry(_ raw: String?) -> String {
        guard let raw, !raw.isEmpty else { return "-" }
        if let date = parseIso(raw) {
            return outputFormatter.string(from: date)
        }
        return raw
    }

    static func fileIcon(_ name: String) -> String {
        let lower = name.lowercased()
        if [".jpg", ".jpeg", ".png", ".gif", ".webp", ".bmp"].contains(where: { lower.hasSuffix($0) }) { return "🖼️" }
        if [".mp4", ".webm", ".ogg"].contains(where: { lower.hasSuffix($0) }) { return "🎞️" }
        if [".mp3", ".wav", ".flac"].contains(where: { lower.hasSuffix($0) }) { return "🎵" }
        if lower.hasSuffix(".pdf") { return "📄" }
        if [".doc", ".docx"].contains(where: { lower.hasSuffix($0) }) { return "📘" }
        if [".zip", ".rar", ".7z"].contains(where: { lower.hasSuffix($0) }) { return "🗜️" }
        return "📄"
    }

    static func isImage(_ name: String) -> Bool {
        let lower = name.lowercased()
        return [".jpg", ".jpeg", ".png", ".gif", ".webp", ".bmp"].contains(where: { lower.hasSuffix($0) })
    }

    static func isVideo(_ name: String) -> Bool {
        let lower = name.lowercased()
        return [".mp4", ".webm", ".ogg"].contains(where: { lower.hasSuffix($0) })
    }

    static func isPreviewable(_ name: String) -> Bool {
        isImage(name) || isVideo(name)
    }

    static func isFamilyImage(_ mimeType: String?) -> Bool {
        (mimeType ?? "").hasPrefix("image/")
    }

    static func isFamilyVideo(_ mimeType: String?) -> Bool {
        (mimeType ?? "").hasPrefix("video/")
    }

    static func isFamilyPreviewable(_ mimeType: String?) -> Bool {
        isFamilyImage(mimeType) || isFamilyVideo(mimeType)
    }

    static func mimeType(forExtension ext: String) -> String {
        switch ext.lowercased() {
        case "jpg", "jpeg": return "image/jpeg"
        case "png": return "image/png"
        case "gif": return "image/gif"
        case "webp": return "image/webp"
        case "bmp": return "image/bmp"
        case "mp4": return "video/mp4"
        case "webm": return "video/webm"
        case "ogg": return "video/ogg"
        case "mp3": return "audio/mpeg"
        case "wav": return "audio/wav"
        case "flac": return "audio/flac"
        case "pdf": return "application/pdf"
        case "zip": return "application/zip"
        case "txt": return "text/plain"
        case "json": return "application/json"
        default: return "application/octet-stream"
        }
    }

    private static let outputFormatter: DateFormatter = {
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.dateFormat = "yyyy-MM-dd HH:mm"
        return f
    }()

    private static let isoFormatter: ISO8601DateFormatter = {
        let f = ISO8601DateFormatter()
        f.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        return f
    }()

    private static let isoFormatterPlain = ISO8601DateFormatter()

    private static let plainFormatters: [DateFormatter] = {
        ["yyyy-MM-dd'T'HH:mm:ss", "yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd'T'HH:mm", "yyyy-MM-dd"].map { format in
            let f = DateFormatter()
            f.locale = Locale(identifier: "en_US_POSIX")
            f.dateFormat = format
            return f
        }
    }()

    private static func parseIso(_ raw: String) -> Date? {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        if let d = isoFormatter.date(from: trimmed) { return d }
        if let d = isoFormatterPlain.date(from: trimmed) { return d }
        for f in plainFormatters {
            if let d = f.date(from: trimmed) { return d }
        }
        return nil
    }
}

// MARK: - URL 构造(对齐 Web storageApi.fileUrl / Baidu callback 地址)

enum StorageURLs {
    static func resolve(_ raw: String) -> URL? {
        let text = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !text.isEmpty else { return nil }
        if let url = URL(string: text), let scheme = url.scheme?.lowercased(), scheme == "http" || scheme == "https" {
            return url
        }
        if text.hasPrefix("/") {
            return URL(string: text, relativeTo: AppConfig.serverOrigin)?.absoluteURL
        }
        return URL(string: text, relativeTo: AppConfig.serverOrigin)?.absoluteURL
    }

    static func fileURL(deviceId: Int64, path: String, download: Bool) -> URL? {
        guard var components = URLComponents(url: AppConfig.apiBaseURL.appendingPathComponent("storage/file"), resolvingAgainstBaseURL: false) else {
            return nil
        }
        var items = [
            URLQueryItem(name: "deviceId", value: String(deviceId)),
            URLQueryItem(name: "path", value: path),
        ]
        if download { items.append(URLQueryItem(name: "download", value: "true")) }
        components.queryItems = items
        return components.url
    }

    static func downloadURL(row: StorageEntry, deviceId: Int64, directory: String) -> String {
        if let signed = row.signedUrl, !signed.isEmpty { return signed + "&download=true" }
        let path = entryPath(row: row, directory: directory)
        return fileURL(deviceId: deviceId, path: path, download: true)?.absoluteString ?? ""
    }

    static func entryPath(row: StorageEntry, directory: String) -> String {
        directory.isEmpty ? row.name : "\(directory)/\(row.name)"
    }

    static var baiduCallbackURLString: String {
        AppConfig.webURL("/storage/baidu/callback")?.absoluteString ?? "\(AppConfig.serverOrigin.absoluteString)/storage/baidu/callback"
    }
}

// MARK: - 受保护字节下载与带 JSON body 的 DELETE

@MainActor
enum StorageNetwork {
    static func fetchData(env: AppEnvironment, urlString: String) async throws -> Data {
        let trimmed = urlString.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed.lowercased().hasPrefix("data:"), let comma = trimmed.firstIndex(of: ",") {
            let b64 = String(trimmed[trimmed.index(after: comma)...])
            if let data = Data(base64Encoded: b64) { return data }
            throw APIError.invalidURL
        }
        guard let url = StorageURLs.resolve(trimmed) else { throw APIError.invalidURL }
        let isSite = AppConfig.isSameOrigin(url)
        if isSite {
            if env.session.isLoggedIn {
                return try await env.api.rawFileData(url: url)
            }
            return try await env.http.rawData(url)
        }
        // 外部签名地址不带站内 Bearer,避免令牌外泄。
        return try await env.http.rawData(url)
    }

    static func downloadToTemp(env: AppEnvironment, urlString: String, fileName: String) async throws -> URL {
        let generation = env.session.sessionGeneration
        let data = try await fetchData(env: env, urlString: urlString)
        guard !Task.isCancelled, generation == env.session.sessionGeneration else { throw CancellationError() }
        let dir = FileManager.default.temporaryDirectory
            .appendingPathComponent("ihomy-storage", isDirectory: true)
            .appendingPathComponent(UUID().uuidString, isDirectory: true)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        var safe = fileName.trimmingCharacters(in: .whitespacesAndNewlines)
        safe = safe.replacingOccurrences(of: "/", with: "_").replacingOccurrences(of: "\\", with: "_")
        safe = safe.replacingOccurrences(of: ":", with: "_")
        if safe.isEmpty || safe == "." || safe == ".." { safe = "download" }
        let target = dir.appendingPathComponent(safe)
        do {
            try data.write(to: target, options: [.atomic, .completeFileProtection])
        } catch {
            removeTemp(target)
            throw error
        }
        return target
    }

    static func removeTemp(_ file: URL) {
        let dir = file.deletingLastPathComponent()
        let root = FileManager.default.temporaryDirectory.appendingPathComponent("ihomy-storage", isDirectory: true)
        guard file.isFileURL, UUID(uuidString: dir.lastPathComponent) != nil,
              dir.deletingLastPathComponent().standardizedFileURL == root.standardizedFileURL else { return }
        try? FileManager.default.removeItem(at: dir)
    }

    /// 删除条目:后端要求 DELETE + JSON body,通用 APIClient/HTTPClient 只支持无 body DELETE。
    static func deleteBatch(env: AppEnvironment, deviceId: Int64, paths: [String]) async throws {
        guard let token = await env.session.validAccessToken() else {
            throw APIError.business(code: 401, message: "登录状态已失效，请重新登录")
        }
        let payload = StorageDeleteBatchPayload(deviceId: deviceId, paths: paths)
        do {
            try await sendDeleteBatch(env: env, payload: payload, token: token)
        } catch let error as APIError where error.isUnauthorized {
            guard let renewed = await env.session.refreshAfterUnauthorized(sentToken: token) else { throw error }
            try await sendDeleteBatch(env: env, payload: payload, token: renewed)
        }
    }

    private static func sendDeleteBatch(env: AppEnvironment, payload: StorageDeleteBatchPayload, token: String) async throws {
        let url = AppConfig.apiBaseURL.appendingPathComponent("storage/entry/batch")
        var request = URLRequest(url: url)
        request.httpMethod = "DELETE"
        request.timeoutInterval = 30
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        request.httpBody = try JSONEncoder().encode(payload)
        let data: Data
        let response: URLResponse
        do {
            (data, response) = try await env.http.urlSession.data(for: request)
        } catch let error as URLError where error.code == .cancelled {
            throw CancellationError()
        } catch {
            throw APIError.transport(error.localizedDescription)
        }
        guard let http = response as? HTTPURLResponse else { throw APIError.invalidURL }
        if let envelope = try? JSONDecoder().decode(APIEnvelope<EmptyData>.self, from: data), envelope.code != 0 {
            throw APIError.business(code: envelope.code, message: envelope.message?.isEmpty == false ? envelope.message! : "请求失败(\(envelope.code))")
        }
        if !(200..<300).contains(http.statusCode) {
            if http.statusCode == 401 {
                throw APIError.business(code: 401, message: "登录状态已失效，请重新登录")
            }
            throw APIError.http(status: http.statusCode, message: nil)
        }
    }
}

// MARK: - 预览与分享载荷

struct StoragePreviewSelection: Identifiable, Equatable {
    let id = UUID()
    let urlString: String
    let name: String
    var meta: String = ""
    var isImage: Bool = false
    var isVideo: Bool = false
}

struct StorageSharePayload: Identifiable {
    let id = UUID()
    let url: URL
    let download: Bool
}

/// 下载直接调用“存储到文件”，保留系统分享面板供另一入口使用。
struct StorageSaveSheet: UIViewControllerRepresentable {
    let file: URL

    func makeUIViewController(context: Context) -> UIDocumentPickerViewController {
        UIDocumentPickerViewController(forExporting: [file], asCopy: true)
    }

    func updateUIViewController(_ controller: UIDocumentPickerViewController, context: Context) {}
}

struct StorageShareSheet: UIViewControllerRepresentable {
    let items: [Any]

    func makeUIViewController(context: Context) -> UIActivityViewController {
        let controller = UIActivityViewController(activityItems: items, applicationActivities: nil)
        controller.popoverPresentationController?.permittedArrowDirections = []
        return controller
    }

    func updateUIViewController(_ uiViewController: UIActivityViewController, context: Context) {}
}

// MARK: - 预览面板(对应 Web FilePreviewPane.vue)

struct StoragePreviewPane: View {
    @Environment(AppEnvironment.self) private var env
    let selection: StoragePreviewSelection
    var onClose: (() -> Void)? = nil

    var body: some View {
        let palette = env.theme.palette
        VStack(alignment: .leading, spacing: 10) {
            HStack(alignment: .center, spacing: 8) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(selection.name)
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(palette.text)
                        .lineLimit(1)
                    if !selection.meta.isEmpty {
                        Text(selection.meta)
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textSecondary)
                            .lineLimit(1)
                    }
                }
                Spacer(minLength: 0)
                if let onClose {
                    Button {
                        onClose()
                    } label: {
                        Image(systemName: "xmark")
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundStyle(palette.textSecondary)
                            .frame(width: 30, height: 30)
                            .background(palette.cardSecondary.opacity(0.6), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("关闭")
                }
            }
            .padding(.bottom, 8)
            .overlay(alignment: .bottom) {
                Rectangle().fill(palette.border).frame(height: 1)
            }
            Group {
                if selection.isImage {
                    StorageProtectedImage(urlString: selection.urlString, alt: selection.name)
                } else if selection.isVideo {
                    StorageVideoPlayer(urlString: selection.urlString, name: selection.name)
                } else {
                    Text("此文件不支持预览")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textSecondary)
                        .padding(.vertical, 40)
                        .padding(.horizontal, 16)
                }
            }
            .frame(maxWidth: .infinity)
            .frame(minHeight: 160)
        }
    }
}

struct StorageProtectedImage: View {
    @Environment(AppEnvironment.self) private var env
    let urlString: String
    var alt: String = ""

    @State private var image: UIImage?
    @State private var failed = false
    @State private var loading = true

    var body: some View {
        let palette = env.theme.palette
        Group {
            if let image {
                Image(uiImage: image)
                    .resizable()
                    .scaledToFit()
                    .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                    .frame(maxWidth: .infinity)
                    .frame(maxHeight: 440)
                    .accessibilityLabel(alt)
            } else if loading {
                ProgressView()
                    .tint(palette.brand)
                    .frame(maxWidth: .infinity, minHeight: 160)
            } else {
                VStack(spacing: 8) {
                    Image(systemName: "photo")
                        .font(.system(size: 26))
                        .foregroundStyle(palette.textTertiary)
                    Text(failed ? "图片加载失败" : "暂无可预览内容")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textSecondary)
                }
                .frame(maxWidth: .infinity, minHeight: 160)
            }
        }
        .task(id: urlString) { await load() }
    }

    @MainActor
    private func load() async {
        loading = true
        failed = false
        image = nil
        do {
            let data = try await StorageNetwork.fetchData(env: env, urlString: urlString)
            guard !Task.isCancelled else { return }
            if let decoded = UIImage(data: data) {
                image = decoded
            } else {
                failed = true
            }
        } catch is CancellationError {
        } catch {
            failed = true
        }
        loading = false
    }
}

struct StorageVideoPlayer: View {
    @Environment(AppEnvironment.self) private var env
    let urlString: String
    var name: String = ""

    @State private var player: AVPlayer?
    @State private var temporaryVideo: URL?
    @State private var loading = true
    @State private var failed = false

    var body: some View {
        let palette = env.theme.palette
        Group {
            if let player {
                VideoPlayer(player: player)
                    .frame(maxWidth: .infinity)
                    .frame(height: 340)
                    .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
            } else if loading {
                ProgressView()
                    .tint(palette.brand)
                    .frame(maxWidth: .infinity, minHeight: 180)
            } else {
                VStack(spacing: 8) {
                    Image(systemName: "video.slash")
                        .font(.system(size: 26))
                        .foregroundStyle(palette.textTertiary)
                    Text(failed ? "视频加载失败" : "暂无可预览内容")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textSecondary)
                }
                .frame(maxWidth: .infinity, minHeight: 180)
            }
        }
        .task(id: "\(env.session.sessionGeneration)|\(urlString)") { await prepare() }
        .onDisappear {
            releasePlayer()
        }
    }

    private func releasePlayer() {
        player?.pause()
        player = nil
        if let temporaryVideo { StorageNetwork.removeTemp(temporaryVideo) }
        temporaryVideo = nil
    }

    @MainActor
    private func prepare() async {
        let generation = env.session.sessionGeneration
        loading = true
        failed = false
        releasePlayer()
        guard let url = StorageURLs.resolve(urlString) else {
            loading = false
            failed = true
            return
        }
        let isSite = AppConfig.isSameOrigin(url)
        if isSite {
            let token = await env.session.validAccessToken()
            guard !Task.isCancelled, env.session.sessionGeneration == generation else { return }
            if let token {
                let asset = AVURLAsset(url: url, options: ["AVURLAssetHTTPHeaderFieldsKey": ["Authorization": "Bearer \(token)"]])
                let item = AVPlayerItem(asset: asset)
                let created = AVPlayer(playerItem: item)
                player = created
                loading = false
                created.play()
                return
            }
            // 游客但文件在受保护站内路径:退回整段下载到临时文件再播。
            do {
                let local = try await StorageNetwork.downloadToTemp(
                    env: env,
                    urlString: url.absoluteString,
                    fileName: name.isEmpty ? "video.mp4" : name
                )
                guard !Task.isCancelled else {
                    StorageNetwork.removeTemp(local)
                    return
                }
                temporaryVideo = local
                let created = AVPlayer(url: local)
                player = created
                loading = false
                created.play()
            } catch is CancellationError {
            } catch {
                failed = true
                loading = false
            }
            return
        }
        let created = AVPlayer(url: url)
        player = created
        loading = false
        created.play()
    }
}
