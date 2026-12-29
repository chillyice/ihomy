import SwiftUI
import UniformTypeIdentifiers
import ImageIO

/// 拖入只产生待确认批次。与选片一致，上传逐张校验回执，不自动重发结果未知的普通上传。
struct AlbumDropTarget: ViewModifier {
    @Environment(AppEnvironment.self) private var env
    let albumID: Int64?
    let title: String
    let available: Bool
    let toast: AlbumToastState
    let reload: @MainActor () async -> Void
    @Binding var busy: Bool
    @State private var entered = false
    @State private var request: Batch?
    @State private var operation: Task<Void, Never>?
    @State private var revision = UUID()
    @State private var status = ""

    struct Batch: Identifiable {
        let id: UUID
        let album: Int64
        let name: String
        let files: [MultipartFile]
        let context: FamilyActions
    }

    private var allowed: Bool {
        available && !env.session.isReview && env.session.accountGate.phase == .ready && (albumID ?? 0) > 0
    }

    func body(content: Content) -> some View {
        content
            .onDrop(of: allowed && !busy ? [UTType.image] : [], isTargeted: $entered, perform: prepare)
            .overlay {
                if entered && allowed {
                    RoundedRectangle(cornerRadius: 16).strokeBorder(env.theme.palette.brand, style: StrokeStyle(lineWidth: 2, dash: [8, 6]))
                        .allowsHitTesting(false)
                }
            }
            .overlay(alignment: .bottom) {
                if busy, !status.isEmpty {
                    Text(status).font(.subheadline.monospacedDigit()).padding(12)
                        .background(env.theme.palette.card, in: Capsule())
                        .padding(.bottom, 12).allowsHitTesting(false)
                }
            }
            .alert(item: $request) { batch in
                Alert(title: Text("上传到「\(batch.name)」？"),
                      message: Text("共 \(batch.files.count) 张照片，将按相册的可见范围分享。"),
                      primaryButton: .default(Text("上传")) { upload(batch) },
                      secondaryButton: .cancel(Text("取消")) { cancel() })
            }
            .onChange(of: albumID) { _, _ in cancel() }
            .onChange(of: allowed) { _, value in if !value { cancel() } }
            .onChange(of: env.session.sessionGeneration) { _, _ in cancel() }
            .onDisappear { cancel() }
    }

    private func cancel() {
        revision = UUID()
        operation?.cancel()
        operation = nil
        request = nil
        busy = false
        status = ""
    }

    private func prepare(_ providers: [NSItemProvider]) -> Bool {
        guard allowed, let albumID, !busy, let context = try? FamilyActions(env),
              !providers.isEmpty else { return false }
        guard providers.count <= 12 else {
            toast.show("请分批拖入，每批最多 12 张。", style: .error)
            return false
        }
        let ticket = UUID()
        revision = ticket
        busy = true
        status = "正在读取照片…"
        operation = Task { @MainActor in
            var files = [MultipartFile]()
            var remaining = 48 * 1024 * 1024
            do {
                for provider in providers {
                    let file = try await Self.image(provider, remaining: remaining)
                    try context.verify()
                    guard revision == ticket else { return }
                    remaining -= file.data.count
                    files.append(file)
                }
                request = Batch(id: ticket, album: albumID, name: title, files: files, context: context)
                status = ""
            } catch {
                guard revision == ticket else { return }
                cancel()
                toast.show("请拖入普通图片，每批不超过 48 MB。也可用“上传照片”。", style: .error)
            }
        }
        return true
    }

    private func upload(_ batch: Batch) {
        guard batch.id == revision, allowed, albumID == batch.album, title == batch.name else { cancel(); return }
        operation = Task { @MainActor in
            var done = 0
            do {
                for file in batch.files {
                    guard revision == batch.id else { return }
                    try batch.context.verify()
                    status = "已确认 \(done) / \(batch.files.count)"
                    try await AlbumUploadReceipt.upload(file, albumId: batch.album, api: batch.context.api)
                    try batch.context.verify()
                    guard revision == batch.id else { return }
                    done += 1
                }
                toast.show("已上传 \(done) 张", style: .success)
            } catch {
                guard revision == batch.id else { return }
                guard (try? batch.context.verify()) != nil else { cancel(); return }
                toast.show("已确认 \(done) 张。请核对相册后再上传剩余照片。", style: .error)
            }
            if batch.id == revision {
                await reload()
                if batch.id == revision { cancel() }
            }
        }
    }

    private static func image(_ provider: NSItemProvider, remaining: Int) async throws -> MultipartFile {
        guard let identifier = provider.registeredTypeIdentifiers.first(where: { UTType($0)?.conforms(to: .image) == true }) else {
            throw CocoaError(.fileReadUnsupportedScheme)
        }
        return try await withCheckedThrowingContinuation { continuation in
            provider.loadFileRepresentation(forTypeIdentifier: identifier) { url, _ in
                // 系统临时文件只在回调期间有效。先核对真实类型与字节数，再在受限批次中保留数据。
                guard let url, url.isFileURL,
                      let size = try? url.resourceValues(forKeys: [.fileSizeKey]).fileSize,
                      size > 0, size <= remaining,
                      let source = CGImageSourceCreateWithURL(url as CFURL, nil),
                      let rawType = CGImageSourceGetType(source), let type = UTType(rawType as String),
                      type.conforms(to: .image), let ext = type.preferredFilenameExtension,
                      ["jpeg", "jpg", "png", "heic", "heif", "gif", "webp"].contains(ext.lowercased()),
                      let mime = type.preferredMIMEType, let bytes = try? Data(contentsOf: url), bytes.count == size
                else { continuation.resume(throwing: CocoaError(.fileReadCorruptFile)); return }
                continuation.resume(returning: MultipartFile(field: "files", filename: "drop-\(UUID().uuidString).\(ext)",
                                                             mimeType: mime, data: bytes))
            }
        }
    }
}
