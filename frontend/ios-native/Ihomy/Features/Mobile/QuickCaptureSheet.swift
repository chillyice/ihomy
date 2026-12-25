import SwiftUI
import PhotosUI
import UIKit

/// 手机底部中心「拍摄」键的快捷上传面板:对齐 Web `quickCapture.js`
/// (自动寻找 / 创建「随手拍」相册并把选中的照片上传进去)。
struct QuickCaptureSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    @State private var picked: [PhotosPickerItem] = []
    @State private var uploading = false
    @State private var doneCount = 0
    @State private var errorText: String?

    private let albumName = "随手拍"

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            VStack(spacing: 18) {
                ZStack {
                    Circle()
                        .fill(palette.brand.opacity(0.12))
                    Image(systemName: "camera.fill")
                        .font(.system(size: 28, weight: .semibold))
                        .foregroundStyle(palette.brand)
                }
                .frame(width: 72, height: 72)

                Text("随手拍")
                    .font(.system(size: 19, weight: .semibold))
                    .foregroundStyle(palette.text)

                Text("选择照片后自动上传到「\(albumName)」相册，随时记录此刻。")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
                    .multilineTextAlignment(.center)
                    .padding(.horizontal, 24)

                if uploading {
                    HStack(spacing: 8) {
                        ProgressView().controlSize(.small)
                        Text("正在上传照片…")
                            .font(.system(size: 13))
                            .foregroundStyle(palette.textSecondary)
                    }
                } else if doneCount > 0 {
                    Label("已上传 \(doneCount) 张到「\(albumName)」", systemImage: "checkmark.circle.fill")
                        .font(.system(size: 13, weight: .medium))
                        .foregroundStyle(palette.leaf)
                }

                if let errorText {
                    Text(errorText)
                        .font(.system(size: 13))
                        .foregroundStyle(palette.danger)
                        .multilineTextAlignment(.center)
                        .padding(.horizontal, 24)
                }

                PhotosPicker(
                    selection: $picked,
                    maxSelectionCount: 9,
                    matching: .images,
                    photoLibrary: .shared()
                ) {
                    Label("从相册选择照片", systemImage: "photo.on.rectangle")
                        .font(.system(size: 15, weight: .semibold))
                        .foregroundStyle(palette.brandText)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 13)
                        .background(
                            palette.brand,
                            in: RoundedRectangle(cornerRadius: 12, style: .continuous)
                        )
                }
                .disabled(uploading)
                .padding(.horizontal, 24)

                Button("完成") { dismiss() }
                    .font(.system(size: 14, weight: .medium))
                    .foregroundStyle(palette.textSecondary)
                    .padding(.top, 4)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .padding(.top, 20)
            .background {
                if palette.isWarm {
                    WarmPaperBackground(palette: palette)
                } else {
                    palette.background.ignoresSafeArea()
                }
            }
            .navigationTitle("随手拍")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("关闭") { dismiss() }
                }
            }
            .onChange(of: picked) { _, items in
                guard !items.isEmpty else { return }
                Task { await upload(items) }
            }
        }
    }

    private func upload(_ items: [PhotosPickerItem]) async {
        uploading = true
        errorText = nil
        doneCount = 0
        defer {
            uploading = false
            picked = []
        }
        var files: [MultipartFile] = []
        for item in items {
            guard let raw = try? await item.loadTransferable(type: Data.self) else { continue }
            if let image = UIImage(data: raw), let jpeg = image.jpegData(compressionQuality: 0.85) {
                files.append(MultipartFile(field: "files", filename: "photo-\(UUID().uuidString).jpg", mimeType: "image/jpeg", data: jpeg))
            } else {
                files.append(MultipartFile(field: "files", filename: "photo-\(UUID().uuidString).jpg", mimeType: "image/jpeg", data: raw))
            }
        }
        guard !files.isEmpty else {
            errorText = "没有读取到可上传的照片"
            return
        }
        do {
            let albumId = try await ensureQuickAlbum()
            try await env.api.uploadVoid("/album/\(albumId)/photos", files: files)
            doneCount = files.count
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func ensureQuickAlbum() async throws -> Int64 {
        var list: [AlbumSummary] = try await env.api.get("/album/list")
        if let hit = list.first(where: { $0.name == albumName && $0.readOnly != true }) {
            return hit.id
        }
        try await env.api.postVoid("/album", body: AlbumRequest(name: albumName, type: "private", visibility: "FAMILY"))
        list = try await env.api.get("/album/list")
        if let hit = list.first(where: { $0.name == albumName && $0.readOnly != true }) {
            return hit.id
        }
        throw APIError.business(code: -1, message: "创建「\(albumName)」相册失败")
    }
}
