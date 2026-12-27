import SwiftUI
import UIKit
import AVFoundation

/// 手机底栏「拍摄」动作内核:对应 Web `utils/quickCapture.js`。
/// 系统相机拍一张 → 找到/创建自家可写的「随手拍」相册 → 上传到 `/album/{id}/photos`。
/// 相册 id 在会话内缓存(退出登录 / 切家庭由外壳调用 `resetCache()` 清掉)。
@MainActor
enum MobileQuickCapture {
    static let albumName = "随手拍"

    private static var cachedAlbumId: Int64?
    private static var creatingTask: Task<Int64, Error>?

    static var isCameraAvailable: Bool {
        guard UIImagePickerController.isSourceTypeAvailable(.camera) else { return false }
        switch AVCaptureDevice.authorizationStatus(for: .video) {
        case .denied, .restricted:
            return false
        default:
            return true
        }
    }

    static func resetCache() {
        cachedAlbumId = nil
        creatingTask?.cancel()
        creatingTask = nil
    }

    static func upload(_ image: UIImage, env: AppEnvironment) async throws {
        guard let jpeg = image.jpegData(compressionQuality: 0.85) else {
            throw APIError.business(code: -1, message: "没有读取到可上传的照片")
        }
        let generation = env.session.sessionGeneration
        let albumId = try await ensureQuickAlbum(env: env)
        guard generation == env.session.sessionGeneration else { throw CancellationError() }
        let file = MultipartFile(
            field: "files",
            filename: "photo-\(UUID().uuidString).jpg",
            mimeType: "image/jpeg",
            data: jpeg
        )
        try await AlbumUploadReceipt.upload(file, albumId: albumId, api: env.api)
        guard generation == env.session.sessionGeneration else { throw CancellationError() }
    }

    private static func ensureQuickAlbum(env: AppEnvironment) async throws -> Int64 {
        if let cachedAlbumId { return cachedAlbumId }
        if let creatingTask { return try await creatingTask.value }
        let generation = env.session.sessionGeneration
        let task = Task { @MainActor () -> Int64 in
            try Task.checkCancellation()
            let list: [AlbumSummary] = try await env.api.get("/album/list")
            try Task.checkCancellation()
            guard generation == env.session.sessionGeneration else { throw CancellationError() }
            if let hit = list.first(where: {
                $0.name == albumName && !$0.isMapped && $0.sharedFrom == nil && $0.readOnly != true
            }) {
                return hit.id
            }
            let created: AlbumEntity = try await env.api.post(
                "/album",
                body: AlbumRequest(name: albumName, type: "private", visibility: "FAMILY")
            )
            return created.id
        }
        creatingTask = task
        do {
            let id = try await task.value
            guard !task.isCancelled, generation == env.session.sessionGeneration else { throw CancellationError() }
            creatingTask = nil
            cachedAlbumId = id
            return id
        } catch {
            if !task.isCancelled, generation == env.session.sessionGeneration { creatingTask = nil }
            throw error
        }
    }
}

/// 系统相机拍照面板(UIImagePickerController 相机源,单张)。
struct MobileCameraPicker: UIViewControllerRepresentable {
    let onFinish: (UIImage?) -> Void

    func makeCoordinator() -> Coordinator {
        Coordinator(onFinish: onFinish)
    }

    func makeUIViewController(context: Context) -> UIImagePickerController {
        let picker = UIImagePickerController()
        picker.sourceType = .camera
        picker.cameraCaptureMode = .photo
        picker.delegate = context.coordinator
        return picker
    }

    func updateUIViewController(_ uiViewController: UIImagePickerController, context: Context) {
        context.coordinator.onFinish = onFinish
    }

    final class Coordinator: NSObject, UIImagePickerControllerDelegate, UINavigationControllerDelegate {
        var onFinish: (UIImage?) -> Void

        init(onFinish: @escaping (UIImage?) -> Void) {
            self.onFinish = onFinish
        }

        func imagePickerController(
            _ picker: UIImagePickerController,
            didFinishPickingMediaWithInfo info: [UIImagePickerController.InfoKey: Any]
        ) {
            let image = info[.originalImage] as? UIImage
            onFinish(image)
        }

        func imagePickerControllerDidCancel(_ picker: UIImagePickerController) {
            onFinish(nil)
        }
    }
}
