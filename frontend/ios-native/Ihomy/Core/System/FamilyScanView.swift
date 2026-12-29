import SwiftUI
import Vision
import ImageIO
import PhotosUI

struct FamilyRecognition: Sendable {
    let labels: [String]
    let tags: [String]

    /// Vision 仅在本机执行。限制缩略图与结果条数，不落盘、不调用远程模型。
    static func read(data: Data, origin: String, receipt: Bool) async throws -> Self {
        guard data.count <= 32 * 1024 * 1024,
              let source = CGImageSourceCreateWithData(data as CFData, nil),
              let image = CGImageSourceCreateThumbnailAtIndex(source, 0, [
                kCGImageSourceCreateThumbnailFromImageAlways: true,
                kCGImageSourceCreateThumbnailWithTransform: true,
                kCGImageSourceThumbnailMaxPixelSize: 2048
              ] as CFDictionary) else { throw CocoaError(.fileReadCorruptFile) }
        try Task.checkCancellation()
        let text = VNRecognizeTextRequest()
        text.recognitionLevel = .accurate
        text.recognitionLanguages = ["zh-Hans", "en-US"]
        text.usesLanguageCorrection = false
        let qr = VNDetectBarcodesRequest()
        qr.symbologies = [.qr]
        var requests: [VNRequest] = [text]
        if !receipt { requests.append(qr) }
        try VNImageRequestHandler(cgImage: image, options: [:]).perform(requests)
        try Task.checkCancellation()
        let lines = (text.results ?? []).prefix(120).compactMap { $0.topCandidates(1).first?.string }
        let codes = (qr.results ?? []).compactMap { $0.payloadStringValue }.compactMap { TouchLink.code($0, origin: origin) }
        return Self(labels: lines, tags: codes)
    }
}

/// 票据和物品共用识别器，照片只在用户点选或拍照后读取。
struct FamilyImageReader: View {
    @Environment(AppEnvironment.self) private var env
    var receipt = false
    let recognized: (FamilyRecognition) -> Void
    @State private var camera = false
    @State private var photo: PhotosPickerItem?
    @State private var operation: Task<Void, Never>?
    @State private var busy = false
    @State private var message = ""

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            ViewThatFits(in: .horizontal) {
                HStack { actions }
                VStack(alignment: .leading) { actions }
            }
            .disabled(busy)
            if busy { ProgressView("本机识别中…") }
            if !message.isEmpty { Text(message).font(.footnote).foregroundStyle(env.theme.palette.textSecondary) }
        }
        .onChange(of: photo) { _, value in
            guard let value else { return }
            photo = nil
            run { try await value.loadTransferable(type: Data.self) }
        }
        .fullScreenCover(isPresented: $camera) {
            MobileCameraPicker { image in
                camera = false
                if let image { run { image.jpegData(compressionQuality: 0.9) } }
            }.ignoresSafeArea()
        }
        .onDisappear {
            operation?.cancel()
            busy = false
        }
    }

    @ViewBuilder private var actions: some View {
        if MobileQuickCapture.isCameraAvailable {
            Button { camera = true } label: { Label(receipt ? "拍收据" : "拍标签", systemImage: "camera") }
                .buttonStyle(WarmGhostButtonStyle(palette: env.theme.palette, compact: true))
        }
        PhotosPicker(selection: $photo, matching: .images) {
            Label(receipt ? "从照片识别收据" : "选取照片", systemImage: "photo")
        }.buttonStyle(WarmGhostButtonStyle(palette: env.theme.palette, compact: true))
    }

    private func run(_ load: @escaping @MainActor () async throws -> Data?) {
        guard !busy, let context = try? FamilyActions(env) else { return }
        busy = true
        message = ""
        operation = Task { @MainActor in
            defer { if !Task.isCancelled { busy = false } }
            do {
                guard let data = try await load() else { throw CocoaError(.fileReadUnknown) }
                try context.verify()
                let result = try await FamilyRecognition.read(data: data, origin: AppConfig.serverOrigin.absoluteString,
                                                              receipt: receipt)
                try context.verify()
                recognized(result)
            } catch {
                if !Task.isCancelled { message = "无法读取，请换一张清晰的照片或手动输入。" }
            }
        }
    }
}

struct FamilyScanView: View {
    @Environment(AppEnvironment.self) private var env
    @State private var code: String?
    @State private var keyword = ""
    @State private var labels: [String] = []
    @State private var results: [ItemRow] = []
    @State private var hint = ""
    @State private var searching = false
    @State private var revision = 0

    var body: some View {
        let palette = env.theme.palette
        VStack(alignment: .leading, spacing: 14) {
            Text("识别家庭标签或物品名称").font(.headline)
            FamilyImageReader { result in
                results = []
                revision += 1
                searching = false
                code = result.tags.count == 1 ? result.tags.first : nil
                labels = Array(result.labels.filter { !$0.contains("://") && $0.utf16.count <= 100 }.prefix(5))
                keyword = labels.first ?? ""
                hint = result.tags.count > 1 ? "请一次拍一个家庭标签。" :
                    (labels.isEmpty && code == nil ? "未识别到家庭标签或物品名称，可手动输入。" : "")
            }
            if let code {
                Button("打开家庭标签") {
                    guard (try? FamilyActions(env)) != nil,
                          let url = TouchLink.url(code, origin: AppConfig.serverOrigin.absoluteString) else { return }
                    env.quickTool = nil
                    env.handle(url: url)
                }.buttonStyle(.borderedProminent)
            }
            Button("一碰即达与 NFC") {
                guard (try? FamilyActions(env)) != nil else { return }
                env.quickTool = nil
                env.handle(link: "/touch")
            }
            Divider()
            TextField("核对物品名或位置", text: $keyword)
                .textFieldStyle(.roundedBorder)
                .submitLabel(.search)
                .onSubmit { search() }
                .onChange(of: keyword) { _, _ in
                    revision += 1
                    searching = false
                    results = []
                }
            if labels.count > 1 {
                IhomyMenu("选择识别文字") {
                    ForEach(Array(labels.enumerated()), id: \.offset) { _, text in IhomyMenuButton(text) { keyword = text } }
                }
            }
            Text("仅发送你确认的搜索词到日常家庭，不上传照片。")
                .font(.footnote).foregroundStyle(palette.textSecondary)
            Button("查找物品") { search() }.buttonStyle(.borderedProminent)
                .disabled(searching || FamilyActionInput.label(keyword) == nil)
            if searching { ProgressView() }
            if !hint.isEmpty { Text(hint).font(.subheadline) }
            ForEach(results) { item in
                Button {
                    guard (try? FamilyActions(env)) != nil else { return }
                    env.quickTool = nil
                    env.router.open(.itemAction(search: true, map: false, itemId: item.id))
                } label: {
                    VStack(alignment: .leading) {
                        Text(item.displayName)
                        Text(item.locationText).font(.footnote).foregroundStyle(palette.textSecondary)
                    }.frame(maxWidth: .infinity, alignment: .leading).padding(.vertical, 6)
                }
            }
        }.frame(maxWidth: .infinity, alignment: .leading)
        .onDisappear { revision += 1 }
    }

    private func search() {
        guard let text = FamilyActionInput.label(keyword), !searching, let context = try? FamilyActions(env) else { return }
        let current = revision
        searching = true
        hint = ""
        results = []
        Task {
            defer { if revision == current { searching = false } }
            do {
                try context.verify()
                let rows: [ItemRow] = try await context.api.get("/item/list", query: [URLQueryItem(name: "keyword", value: text)])
                try context.verify()
                guard revision == current else { return }
                results = Array(rows.prefix(20))
                hint = rows.isEmpty ? "没有找到，可修改搜索词。" : (rows.count > 20 ? "仅显示前 20 项，请缩小范围。" : "")
            } catch {
                if revision == current { hint = "查询未完成，请稍后重试。" }
            }
        }
    }
}
