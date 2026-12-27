import AVFoundation
import PhotosUI
import SwiftUI
import UniformTypeIdentifiers

/// 各工具只修改副本，完成后一次回填当前步骤，取消不会覆盖已保存的媒体。
struct KitchenRecipeStepTools: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let index: Int
    let step: KitchenRecipeStep
    let ingredients: [KitchenRecipeIngredient]
    let onSave: (KitchenRecipeStep) -> Void

    private enum Panel: String { case tools = "添加内容", voice = "录语音", amounts = "本步用料", heat = "火候", timer = "计时" }
    private enum Camera: String, Identifiable {
        case photo, video
        var id: String { rawValue }
    }
    @State private var panel = Panel.tools
    @State private var camera: Camera?
    @State private var item: PhotosPickerItem?
    @State private var chooseFile = false
    @State private var busy = false
    @State private var error: String?
    @State private var pending: KitchenMediaSource?
    private var palette: ThemePalette { env.theme.palette }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 16) {
                    if busy { ProgressView("处理中…").padding(.top, 8) }
                    if let error {
                        Text(error).font(.callout).foregroundStyle(palette.danger)
                        if let pending, panel != .voice {
                            Button("重新上传") { Task { await upload(pending) } }
                                .buttonStyle(WarmGhostButtonStyle(palette: palette))
                        }
                    }
                    Group {
                        switch panel {
                        case .tools: choices
                        case .voice:
                            KitchenVoiceCapture(busy: busy, retry: error != nil, onReset: {
                                error = nil
                                pending = nil
                            }) { data in
                                Task { await upload(.data(data, "wav")) }
                            }
                        case .amounts:
                            KitchenStepAmounts(available: ingredients, selected: step.ingredients) { amounts in
                                var next = step
                                next.ingredients = amounts
                                finish(next)
                            }
                        case .heat: heatChoices
                        case .timer:
                            KitchenStepTime(seconds: step.timer_seconds) { seconds in
                                var next = step
                                next.timer_seconds = seconds
                                finish(next)
                            }
                        }
                    }
                    .disabled(busy)
                }
                .padding(18)
                .frame(maxWidth: 620)
                .frame(maxWidth: .infinity)
            }
            .background(palette.card)
            .foregroundStyle(palette.text)
            .navigationTitle("第 \(index + 1) 步 · \(panel.rawValue)")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(panel == .tools ? "取消" : "返回") {
                        if panel == .tools { dismiss() } else { open(.tools) }
                    }
                    .disabled(busy)
                }
            }
        }
        .interactiveDismissDisabled(busy || panel == .voice)
        .presentationDetents([.medium, .large])
        .onChange(of: item) { _, value in
            if let value { Task { await importItem(value) } }
        }
        .fileImporter(isPresented: $chooseFile, allowedContentTypes: [.image, .movie, .audio]) { result in
            switch result {
            case .success(let url): Task { await importFile(url) }
            case .failure(let issue): error = apiMessage(issue)
            }
        }
        .fullScreenCover(item: $camera) { mode in
            if mode == .photo {
                MobileCameraPicker { image in
                    camera = nil
                    guard let image else { return }
                    Task { await importPhoto(image) }
                }
                .ignoresSafeArea()
            } else {
                KitchenMovieCamera { result in
                    camera = nil
                    switch result {
                    case .success(let movie): if let movie { Task { await upload(.file(movie)) } }
                    case .failure: error = "未能读取录像，请重新录制"
                    }
                }
                .ignoresSafeArea()
            }
        }
        .onDisappear {
            if !busy { pending?.removeTemporaryFile() }
        }
    }

    private func open(_ destination: Panel) {
        pending?.removeTemporaryFile()
        pending = nil
        error = nil
        panel = destination
    }

    private func finish(_ next: KitchenRecipeStep) {
        onSave(next)
        dismiss()
    }

    private var choices: some View {
        VStack(spacing: 10) {
            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 10), count: 3), spacing: 10) {
                Button { Task { await startCamera(.photo) } } label: { tile("拍照", "camera") }
                Button { Task { await startCamera(.video) } } label: { tile("录视频", "video") }
                Button { open(.voice) } label: { tile("录语音", "mic") }
                PhotosPicker(selection: $item, matching: .any(of: [.images, .videos]), preferredItemEncoding: .compatible) {
                    tile("从相册选", "photo.on.rectangle")
                }
                Button { open(.amounts) } label: { tile("本步用料", "carrot") }
                Button { open(.heat) } label: { tile("火候", "flame") }
            }
            .buttonStyle(.plain)
            HStack(spacing: 10) {
                Button { open(.timer) } label: { Label("计时", systemImage: "timer").frame(maxWidth: .infinity, minHeight: 52) }
                Button { chooseFile = true } label: { Label("选文件", systemImage: "folder").frame(maxWidth: .infinity, minHeight: 52) }
            }
            .font(.subheadline.weight(.medium))
            .buttonStyle(.bordered)
            .tint(palette.brand)
            Text("录制内容仅当前家庭可见").font(.footnote).foregroundStyle(palette.textSecondary)
        }
    }

    private func tile(_ title: String, _ symbol: String) -> some View {
        VStack(spacing: 8) {
            Image(systemName: symbol).font(.title2).foregroundStyle(palette.brand)
            Text(title).font(.subheadline.weight(.medium)).minimumScaleFactor(0.82)
        }
        .frame(maxWidth: .infinity, minHeight: 82)
        .background(palette.backgroundSecondary, in: RoundedRectangle(cornerRadius: 14))
        .contentShape(Rectangle())
    }

    private var heatChoices: some View {
        ForEach(KitchenRecipeStep.heatOptions + [""], id: \.self) { value in
            Button {
                var next = step
                next.heat = value
                finish(next)
            } label: {
                HStack {
                    Text(KitchenRecipeStep.heatNames[value] ?? "不设火候")
                    Spacer()
                    if value == step.heat { Image(systemName: "checkmark") }
                }
                .frame(minHeight: 48)
                .padding(.horizontal)
                .background(palette.backgroundSecondary, in: RoundedRectangle(cornerRadius: 12))
            }
        }
    }

    @MainActor private func startCamera(_ mode: Camera) async {
        guard !busy else { return }
        busy = true
        defer { busy = false }
        let type = mode == .video ? UTType.movie.identifier : UTType.image.identifier
        guard UIImagePickerController.isSourceTypeAvailable(.camera),
              UIImagePickerController.availableMediaTypes(for: .camera)?.contains(type) == true else {
            error = "当前设备无法拍摄，请从相册选择"
            return
        }
        guard await AVCaptureDevice.requestAccess(for: .video) else {
            error = "请在设置中允许相机访问，或从相册选择"
            return
        }
        if mode == .video {
            guard await AVCaptureDevice.requestAccess(for: .audio) else {
                error = "录视频需要麦克风权限，也可以从相册选择"
                return
            }
        }
        error = nil
        camera = mode
    }

    @MainActor private func importPhoto(_ image: UIImage) async {
        guard let data = image.jpegData(compressionQuality: 0.88) else {
            error = "无法读取照片，请重新选择"
            return
        }
        await upload(.data(data, "jpg"))
    }

    @MainActor private func importItem(_ selected: PhotosPickerItem) async {
        busy = true
        defer { busy = false; item = nil }
        do {
            if selected.supportedContentTypes.contains(where: { $0.conforms(to: .movie) }) {
                guard let movie = try await selected.loadTransferable(type: KitchenMovie.self) else {
                    error = "视频读取失败，请重新选择"
                    return
                }
                await upload(.file(movie.url))
            } else if let data = try await selected.loadTransferable(type: Data.self), let image = UIImage(data: data) {
                await importPhoto(image)
            } else { error = "照片读取失败，请重新选择" }
        } catch { self.error = apiMessage(error) }
    }

    @MainActor private func importFile(_ url: URL) async {
        busy = true
        defer { busy = false }
        let scoped = url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }
        do {
            if UTType(filenameExtension: url.pathExtension)?.conforms(to: .image) == true {
                guard let image = UIImage(contentsOfFile: url.path) else {
                    error = "照片读取失败，请重新选择"
                    return
                }
                await importPhoto(image)
            } else {
                let copy = try await Task.detached { try KitchenMediaSource.copy(url) }.value
                await upload(.file(copy))
            }
        } catch { self.error = apiMessage(error) }
    }

    @MainActor private func upload(_ source: KitchenMediaSource) async {
        busy = true
        error = nil
        defer { busy = false }
        if pending?.url != source.url { pending?.removeTemporaryFile() }
        pending = source
        let ext = source.ext
        guard let type = UTType(filenameExtension: ext), let mime = type.preferredMIMEType,
              type.conforms(to: .image) || type.conforms(to: .movie) || type.conforms(to: .audio) else {
            error = "请选择照片、视频或语音文件"
            return
        }
        do {
            let response: KitchenUploadResponse
            switch source {
            case .data(let data, _):
                let file = MultipartFile(field: "file", filename: "step.\(ext)", mimeType: mime, data: data)
                response = try await env.api.upload("/kitchen/media", files: [file])
            case .file(let url):
                response = try await env.api.uploadFile("/kitchen/media", source: url, filename: "step.\(ext)", mimeType: mime)
            }
            guard let url = response.url, !url.isEmpty else { error = "上传失败，请重试"; return }
            var next = step
            if type.conforms(to: .image) { next.image_url = url }
            else if type.conforms(to: .movie) { next.video_url = url }
            else { next.audio_url = url }
            source.removeTemporaryFile()
            pending = nil
            finish(next)
        } catch { self.error = apiMessage(error) }
    }
}

private enum KitchenMediaSource {
    case data(Data, String), file(URL)
    var ext: String {
        switch self {
        case .file(let url): return url.pathExtension.lowercased()
        case .data(_, let ext): return ext
        }
    }
    var url: URL? {
        if case .file(let url) = self { return url }
        return nil
    }
    func removeTemporaryFile() {
        if let url { try? FileManager.default.removeItem(at: url) }
    }
    static func copy(_ source: URL) throws -> URL {
        let target = FileManager.default.temporaryDirectory
            .appendingPathComponent("kitchen-media-\(UUID().uuidString)").appendingPathExtension(source.pathExtension)
        try FileManager.default.copyItem(at: source, to: target)
        return target
    }
}

private struct KitchenMovie: Transferable {
    let url: URL
    static var transferRepresentation: some TransferRepresentation {
        FileRepresentation(importedContentType: .movie) { file in
            KitchenMovie(url: try KitchenMediaSource.copy(file.file))
        }
    }
}

private struct KitchenMovieCamera: UIViewControllerRepresentable {
    let onFinish: (Result<URL?, Error>) -> Void

    func makeCoordinator() -> Coordinator { Coordinator(onFinish: onFinish) }
    func makeUIViewController(context: Context) -> UIImagePickerController {
        let picker = UIImagePickerController()
        picker.sourceType = .camera
        picker.mediaTypes = [UTType.movie.identifier]
        picker.cameraCaptureMode = .video
        picker.videoMaximumDuration = 120
        picker.videoQuality = .typeMedium
        picker.delegate = context.coordinator
        return picker
    }
    func updateUIViewController(_ controller: UIImagePickerController, context: Context) {}

    final class Coordinator: NSObject, UIImagePickerControllerDelegate, UINavigationControllerDelegate {
        let onFinish: (Result<URL?, Error>) -> Void
        init(onFinish: @escaping (Result<URL?, Error>) -> Void) { self.onFinish = onFinish }
        func imagePickerControllerDidCancel(_ picker: UIImagePickerController) { onFinish(.success(nil)) }
        func imagePickerController(_ picker: UIImagePickerController, didFinishPickingMediaWithInfo info: [UIImagePickerController.InfoKey: Any]) {
            guard let url = info[.mediaURL] as? URL else { onFinish(.failure(APIError.invalidURL)); return }
            onFinish(Result { try KitchenMediaSource.copy(url) })
        }
    }
}
