import SwiftUI
import UIKit
import PhotosUI
import UniformTypeIdentifiers
import ImageIO

/// 图片工具:压缩(最大宽度 / 质量 / 输出格式)、ICO 图标打包、JPEG EXIF 查看。
/// 压缩与图标走系统 UIKit/CoreGraphics;EXIF 解析按 Web `utils/tools/imageTool.js` 逐条移植。
/// 所有处理在本机完成,不上传。
struct ImageToolView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var mode = "compress"
    @State private var fileName = ""
    @State private var originalSize = 0
    @State private var originalIsPNG = false
    @State private var originalData: Data?
    @State private var originalImage: UIImage?

    @State private var maxWidth = 1920
    @State private var quality = 82.0
    @State private var outputFormat = "auto"
    @State private var selectedSizes: Set<Int> = [16, 32, 48, 256]

    @State private var busy = false
    @State private var errorText = ""
    @State private var compressed: ToolsImageCompressedResult?
    @State private var icoResult: ToolsImageIcoResult?
    @State private var exifResult: ToolsImageExifResult?

    @State private var showSourceDialog = false
    @State private var showPhotosPicker = false
    @State private var showFileImporter = false
    @State private var photoItem: PhotosPickerItem?
    @State private var shareFile: ToolsShareFile?

    private let icoSizes = [16, 32, 48, 64, 128, 256]
    private let maxImageBytes = 30 * 1024 * 1024
    private let formats: [(value: String, title: String)] = [
        ("auto", "跟随原图"),
        ("jpeg", "JPEG"),
        ("webp", "WebP"),
        ("png", "PNG"),
    ]

    private var palette: ThemePalette { env.theme.palette }

    private var fileImporterTypes: [UTType] {
        mode == "exif" ? [.jpeg] : [.image]
    }

    private var metaText: String {
        guard originalData != nil else { return "" }
        return "\(webBytes(originalSize)) · 上限 \(webBytes(maxImageBytes))"
    }

    private var dropTitle: String {
        originalData != nil ? fileName : "选择图片"
    }

    private var dropSubtitle: String {
        originalData != nil ? webBytes(originalSize) : "点击选择，图片只在本机处理"
    }

    private var deltaText: String {
        guard let compressed, originalSize > 0 else { return "" }
        let ratio = Int(floor((1 - Double(compressed.data.count) / Double(originalSize)) * 100 + 0.5))
        if ratio >= 0 { return "比原图小 \(ratio)%" }
        return "比原图大 \(abs(ratio))%"
    }

    var body: some View {
        GeometryReader { geo in
            let twoColumn = !env.layout.isMobileLayout && geo.size.width > 900
            ScrollView {
                VStack(spacing: 16) {
                    toolbar
                    if twoColumn {
                        HStack(alignment: .top, spacing: 16) {
                            inputPane
                                .frame(maxWidth: .infinity, alignment: .top)
                            resultPane
                                .frame(maxWidth: .infinity, alignment: .top)
                        }
                    } else {
                        VStack(spacing: 16) {
                            inputPane
                            resultPane
                        }
                    }
                }
                .padding(.horizontal, env.layout.isMobileLayout ? 14 : 22)
                .padding(.top, 10)
                .padding(.bottom, 30)
                .frame(maxWidth: 1200)
                .frame(maxWidth: .infinity)
            }
            .scrollDismissesKeyboard(.interactively)
        }
        .background { pageBackground }
        .navigationTitle("图片工具")
        .ihomyActionSheet("选择图片", isPresented: $showSourceDialog) {
            IhomyMenuButton("照片图库") { showPhotosPicker = true }
            IhomyMenuButton("文件") { showFileImporter = true }
        }
        .photosPicker(isPresented: $showPhotosPicker, selection: $photoItem, matching: .images)
        .onChange(of: photoItem) { _, newItem in
            guard let newItem else { return }
            // 文件导入不会更新图库的选择。取到本次图片就清空，失败重试或切回同一张也能收到变化。
            photoItem = nil
            Task { await loadPhoto(newItem) }
        }
        .fileImporter(isPresented: $showFileImporter, allowedContentTypes: fileImporterTypes, allowsMultipleSelection: false) { result in
            switch result {
            case .success(let urls):
                if let url = urls.first { loadFile(url) }
            case .failure:
                break
            }
        }
        .onChange(of: mode) { _, newMode in
            resetResult()
            if newMode == "exif", originalData != nil {
                readExif()
            }
        }
        .sheet(item: $shareFile) { file in
            ToolsShareSheet(items: [file.url])
        }
    }

    @ViewBuilder
    private var pageBackground: some View {
        if palette.isWarm {
            if env.layout.isMobileLayout {
                WarmStudioPaperBackground(palette: palette).ignoresSafeArea()
            } else {
                WarmPaperBackground(palette: palette)
            }
        } else {
            palette.background.ignoresSafeArea()
        }
    }

    // MARK: 工具栏

    @ViewBuilder
    private var toolbar: some View {
        if env.layout.isMobileLayout {
            VStack(spacing: 8) {
                HStack(spacing: 8) {
                    ToolsSegmented(
                        options: [
                            ("compress", "压缩"),
                            ("favicon", "ICO 图标"),
                            ("exif", "EXIF"),
                        ],
                        selection: $mode
                    )
                    Spacer(minLength: 4)
                    clearButton
                }
                if !metaText.isEmpty {
                    Text(metaText)
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                        .frame(maxWidth: .infinity, alignment: .leading)
                }
            }
            .padding(.horizontal, 10)
            .padding(.vertical, 9)
            .background(toolbarBackground)
            .overlay(toolbarBorder)
        } else {
            HStack(spacing: 10) {
                ToolsSegmented(
                    options: [
                        ("compress", "压缩"),
                        ("favicon", "ICO 图标"),
                        ("exif", "EXIF"),
                    ],
                    selection: $mode
                )
                Text(metaText)
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                    .lineLimit(1)
                Spacer(minLength: 8)
                clearButton
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 10)
            .background(toolbarBackground)
            .overlay(toolbarBorder)
        }
    }

    @ViewBuilder
    private var toolbarBackground: some View {
        if palette.isWarm {
            WarmPaperHeaderBackground(palette: palette)
        } else {
            RoundedRectangle(cornerRadius: 16, style: .continuous).fill(palette.card)
        }
    }

    private var toolbarBorder: some View {
        RoundedRectangle(cornerRadius: palette.isWarm ? 5 : 16, style: .continuous)
            .strokeBorder(palette.border.opacity(0.6), lineWidth: 1)
    }

    private var clearButton: some View {
        Button {
            resetAll()
        } label: {
            Text("清空")
        }
        .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
        .disabled(originalData == nil || busy)
        .opacity(originalData == nil ? 0.45 : 1)
    }

    // MARK: 左栏:输入

    private var inputPane: some View {
        VStack(alignment: .leading, spacing: 12) {
            Button {
                showSourceDialog = true
            } label: {
                VStack(spacing: 6) {
                    Text(dropTitle)
                        .font(.system(size: 14))
                        .foregroundStyle(palette.text)
                        .lineLimit(1)
                        .truncationMode(.middle)
                        .frame(maxWidth: .infinity)
                    Text(dropSubtitle)
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                }
                .padding(18)
                .frame(maxWidth: .infinity, minHeight: 120)
                .background(palette.cardSecondary.opacity(palette.isWarm ? 0.35 : 0.25), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 10, style: .continuous)
                        .strokeBorder(style: StrokeStyle(lineWidth: 1, dash: [5, 4]))
                        .foregroundStyle(palette.border)
                )
            }
            .buttonStyle(.plain)
            .disabled(busy)

            if mode == "compress" {
                compressControls
            } else if mode == "favicon" {
                faviconControls
            } else {
                Text("请选择 JPEG")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
            }

            Text(mode == "compress" ? "将清除 EXIF 和位置" : "图片不会上传，全部在本机处理。")
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
                .fixedSize(horizontal: false, vertical: true)
            if mode == "compress" {
                Text("图片不会上传，全部在本机处理。")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
        .padding(.horizontal, 20)
        .padding(.vertical, 18)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.card, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
    }

    @ViewBuilder
    private var compressControls: some View {
        VStack(alignment: .leading, spacing: 12) {
            VStack(alignment: .leading, spacing: 6) {
                Text("最大宽度(px)")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                ToolsImageIntField(value: $maxWidth, range: 64...8192, step: 128)
                    .frame(maxWidth: 180, alignment: .leading)
            }
            VStack(alignment: .leading, spacing: 6) {
                Text("质量 \(Int(quality.rounded()))%")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                Slider(value: $quality, in: 40...100, step: 1)
                    .tint(palette.brand)
            }
            VStack(alignment: .leading, spacing: 6) {
                Text("输出格式")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                IhomyMenu("图片格式") {
                    ForEach(formats, id: \.value) { item in
                        IhomyMenuButton {
                            outputFormat = item.value
                        } label: {
                            if outputFormat == item.value {
                                Label(item.title, systemImage: "checkmark")
                            } else {
                                Text(item.title)
                            }
                        }
                    }
                } label: {
                    HStack {
                        Text(formats.first(where: { $0.value == outputFormat })?.title ?? "跟随原图")
                            .font(.system(size: 13))
                            .foregroundStyle(palette.text)
                        Spacer(minLength: 4)
                        Image(systemName: "chevron.down")
                            .font(.system(size: 10, weight: .semibold))
                            .foregroundStyle(palette.textTertiary)
                    }
                    .padding(.horizontal, 10)
                    .frame(width: 160, height: 34)
                    .background(palette.backgroundSecondary.opacity(0.45), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: 8, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
                }
            }
            Button {
                compressAction()
            } label: {
                HStack(spacing: 6) {
                    if busy { ProgressView().controlSize(.small).tint(palette.brandText) }
                    Text("压缩并预览")
                }
            }
            .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
            .disabled(originalData == nil || busy)
            .opacity(originalData == nil || busy ? 0.55 : 1)
        }
    }

    @ViewBuilder
    private var faviconControls: some View {
        VStack(alignment: .leading, spacing: 12) {
            VStack(alignment: .leading, spacing: 6) {
                Text("图标尺寸")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                HStack(spacing: 6) {
                    ForEach(icoSizes, id: \.self) { size in
                        let on = selectedSizes.contains(size)
                        Button {
                            if on {
                                selectedSizes.remove(size)
                            } else {
                                selectedSizes.insert(size)
                            }
                        } label: {
                            Text("\(size)")
                                .font(.system(size: 12, weight: on ? .semibold : .regular))
                                .foregroundStyle(on ? palette.brandText : palette.textSecondary)
                                .frame(minWidth: 32)
                                .padding(.horizontal, 5)
                                .frame(height: 28)
                                .background(on ? palette.brand : Color.clear, in: RoundedRectangle(cornerRadius: 7, style: .continuous))
                                .overlay(RoundedRectangle(cornerRadius: 7, style: .continuous).strokeBorder(on ? palette.brand : palette.border, lineWidth: 1))
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
            Button {
                faviconAction()
            } label: {
                HStack(spacing: 6) {
                    if busy { ProgressView().controlSize(.small).tint(palette.brandText) }
                    Text("生成 ICO")
                }
            }
            .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
            .disabled(originalData == nil || selectedSizes.isEmpty || busy)
            .opacity(originalData == nil || selectedSizes.isEmpty || busy ? 0.55 : 1)
        }
    }

    // MARK: 右栏:结果

    private var resultPane: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("结果")
                .font(.system(size: 14, weight: .semibold))
                .foregroundStyle(palette.text)

            if !errorText.isEmpty {
                Text(errorText)
                    .font(.system(size: 13))
                    .foregroundStyle(palette.danger)
                    .padding(.horizontal, 12)
                    .padding(.vertical, 10)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(palette.danger.opacity(0.12), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
            } else if mode == "compress" {
                compressResult
            } else if mode == "favicon" {
                faviconResult
            } else {
                exifResultView
            }
        }
        .padding(.horizontal, 20)
        .padding(.vertical, 18)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.card, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
    }

    @ViewBuilder
    private var compressResult: some View {
        if let compressed {
            VStack(alignment: .leading, spacing: 12) {
                Image(uiImage: compressed.image)
                    .resizable()
                    .scaledToFit()
                    .frame(maxWidth: .infinity, maxHeight: 320)
                    .background(palette.backgroundSecondary.opacity(0.35), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                    .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                    .accessibilityLabel("压缩后的图片预览")
                HStack(spacing: 6) {
                    Text("\(compressed.width) × \(compressed.height) · \(webBytes(compressed.data.count))")
                        .font(.system(size: 12.5))
                        .foregroundStyle(palette.textSecondary)
                    Text("(\(deltaText))")
                        .font(.system(size: 12.5))
                        .foregroundStyle(palette.textSecondary)
                }
                HStack(spacing: 8) {
                    Button("下载图片") {
                        downloadCompressed()
                    }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                    Button("复制 Data URI") {
                        copyDataUri()
                    }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                }
            }
        } else {
            emptyResultText("暂无预览")
        }
    }

    @ViewBuilder
    private var faviconResult: some View {
        if let icoResult {
            VStack(alignment: .leading, spacing: 12) {
                Text("\(icoResult.entries.count) 个尺寸 · \(webBytes(icoResult.data.count))")
                    .font(.system(size: 12.5))
                    .foregroundStyle(palette.textSecondary)
                Button("下载 ICO") {
                    downloadIco()
                }
                .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
            }
        } else {
            emptyResultText("暂无图标")
        }
    }

    @ViewBuilder
    private var exifResultView: some View {
        if let exif = exifResult {
            if !exif.hasExif {
                emptyResultText("无拍摄信息")
            } else if exif.tags.isEmpty {
                emptyResultText("无拍摄信息")
            } else {
                VStack(spacing: 0) {
                    ForEach(Array(exif.tags.enumerated()), id: \.offset) { idx, tag in
                        HStack(alignment: .top, spacing: 10) {
                            Text(tag.name)
                                .font(.system(size: 12.5))
                                .foregroundStyle(palette.textSecondary)
                                .frame(maxWidth: .infinity, alignment: .leading)
                            Text(tag.value)
                                .font(.system(size: 12.5))
                                .foregroundStyle(palette.text)
                                .multilineTextAlignment(.leading)
                                .frame(maxWidth: .infinity, alignment: .leading)
                        }
                        .padding(.horizontal, 12)
                        .padding(.vertical, 6)
                        .background(idx.isMultiple(of: 2) ? palette.backgroundSecondary.opacity(0.45) : Color.clear)
                    }
                }
                .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 8, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
            }
        } else {
            emptyResultText("请选择图片")
        }
    }

    private func emptyResultText(_ text: String) -> some View {
        Text(text)
            .font(.system(size: 13))
            .foregroundStyle(palette.textSecondary)
            .multilineTextAlignment(.center)
            .frame(maxWidth: .infinity)
            .padding(.vertical, 24)
    }

    private func webBytes(_ bytes: Int) -> String {
        if bytes < 1024 { return "\(bytes) B" }
        if bytes < 1024 * 1024 { return String(format: "%.1f KB", Double(bytes) / 1024) }
        return String(format: "%.1f MB", Double(bytes) / 1024 / 1024)
    }

    // MARK: 文件载入

    private func loadFile(_ url: URL) {
        resetResult()
        let scoped = url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }
        do {
            let values = try? url.resourceValues(forKeys: [.fileSizeKey])
            let size = values?.fileSize ?? 0
            if size > maxImageBytes {
                clearSelection()
                errorText = "图片超过 \(webBytes(maxImageBytes))，请先缩小"
                return
            }
            let data = try Data(contentsOf: url)
            if data.count > maxImageBytes {
                clearSelection()
                errorText = "图片超过 \(webBytes(maxImageBytes))，请先缩小"
                return
            }
            guard let image = UIImage(data: data) else {
                clearSelection()
                errorText = "图片读取失败，请换一张试试"
                return
            }
            applySelection(name: url.lastPathComponent, data: data, image: image)
        } catch {
            clearSelection()
            errorText = "图片读取失败，请换一张试试"
        }
    }

    private func loadPhoto(_ item: PhotosPickerItem) async {
        resetResult()
        busy = true
        defer { busy = false }
        do {
            guard let data = try await item.loadTransferable(type: Data.self) else {
                errorText = "图片读取失败，请换一张试试"
                return
            }
            if data.count > maxImageBytes {
                clearSelection()
                errorText = "图片超过 \(webBytes(maxImageBytes))，请先缩小"
                return
            }
            guard let image = UIImage(data: data) else {
                clearSelection()
                errorText = "图片读取失败，请换一张试试"
                return
            }
            let ext = item.supportedContentTypes.first?.preferredFilenameExtension ?? "jpg"
            applySelection(name: "photo.\(ext)", data: data, image: image)
        } catch {
            errorText = "图片读取失败，请换一张试试"
        }
    }

    private func applySelection(name: String, data: Data, image: UIImage) {
        fileName = name
        originalSize = data.count
        originalData = data
        originalImage = image
        originalIsPNG = isPNGData(data) || name.lowercased().hasSuffix(".png")
        if mode == "exif" {
            readExif()
        }
    }

    private func isPNGData(_ data: Data) -> Bool {
        let bytes = [UInt8](data.prefix(8))
        return bytes == [0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A]
    }

    // MARK: 行为

    private func resetResult() {
        errorText = ""
        compressed = nil
        icoResult = nil
        exifResult = nil
    }

    private func clearSelection() {
        originalData = nil
        originalImage = nil
        fileName = ""
        originalSize = 0
        originalIsPNG = false
        photoItem = nil
    }

    private func resetAll() {
        resetResult()
        clearSelection()
    }

    private func compressAction() {
        guard let image = originalImage else { return }
        resetResult()
        busy = true
        Task { @MainActor in
            await Task.yield()
            defer { busy = false }
            do {
                let result = try ToolsImageEngine.compress(
                    image: image,
                    originalIsPNG: originalIsPNG,
                    maxWidth: maxWidth,
                    quality: quality,
                    format: outputFormat
                )
                compressed = result
            } catch ToolsImageEngine.Failure.unsupportedWebP {
                errorText = "当前系统无法导出 WebP，请改用 JPEG 或 PNG"
            } catch {
                errorText = "图片读取失败，请换一张试试"
            }
        }
    }

    private func faviconAction() {
        guard let image = originalImage else { return }
        resetResult()
        busy = true
        Task { @MainActor in
            await Task.yield()
            defer { busy = false }
            do {
                let sizes = selectedSizes.sorted()
                let result = try ToolsImageEngine.buildFavicon(image: image, sizes: sizes)
                icoResult = result
            } catch ToolsImageEngine.Failure.empty {
                errorText = "先选择图片"
            } catch ToolsImageEngine.Failure.tooMany {
                errorText = "一次最多打包 16 个尺寸"
            } catch ToolsImageEngine.Failure.invalidSize {
                errorText = "图标尺寸必须是 1–256 的正方形"
            } catch {
                errorText = "图片读取失败，请换一张试试"
            }
        }
    }

    private func readExif() {
        guard let data = originalData else { return }
        resetResult()
        do {
            exifResult = try ToolsImageEngine.parseJpegExif([UInt8](data))
        } catch ToolsImageEngine.Failure.notJpeg {
            errorText = "请选择 JPEG 图片"
        } catch {
            errorText = "请选择 JPEG 图片"
        }
    }

    private func downloadCompressed() {
        guard let compressed else { return }
        let name = "compressed.\(compressed.ext)"
        guard let url = ToolsUI.writeTempFile(name: name, data: compressed.data) else {
            env.showMobileToast("保存失败", style: .error)
            return
        }
        shareFile = ToolsShareFile(url: url)
        env.showMobileToast("已开始下载", style: .success)
    }

    private func downloadIco() {
        guard let icoResult else { return }
        guard let url = ToolsUI.writeTempFile(name: "favicon.ico", data: icoResult.data) else {
            env.showMobileToast("保存失败", style: .error)
            return
        }
        shareFile = ToolsShareFile(url: url)
        env.showMobileToast("已开始下载", style: .success)
    }

    private func copyDataUri() {
        guard let compressed else { return }
        let uri = "data:\(compressed.mime);base64,\(compressed.data.base64EncodedString())"
        UIPasteboard.general.string = uri
        env.showMobileToast("已复制", style: .success)
    }
}

// MARK: - 数字输入

private struct ToolsImageIntField: View {
    @Environment(AppEnvironment.self) private var env
    @Binding var value: Int
    let range: ClosedRange<Int>
    let step: Int

    var body: some View {
        let palette = env.theme.palette
        HStack(spacing: 0) {
            TextField(
                "",
                value: Binding(
                    get: { min(range.upperBound, max(range.lowerBound, value)) },
                    set: { newValue in
                        value = min(range.upperBound, max(range.lowerBound, newValue))
                    }
                ),
                format: .number
            )
            .keyboardType(.numberPad)
            .font(.system(size: 13, weight: .medium))
            .foregroundStyle(palette.text)
            .padding(.horizontal, 10)
            .frame(height: 34)
            VStack(spacing: 0) {
                Button {
                    value = min(range.upperBound, value + step)
                } label: {
                    Image(systemName: "chevron.up")
                        .font(.system(size: 8, weight: .semibold))
                        .frame(width: 24, height: 17)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                Rectangle().fill(palette.border).frame(width: 24, height: 1)
                Button {
                    value = max(range.lowerBound, value - step)
                } label: {
                    Image(systemName: "chevron.down")
                        .font(.system(size: 8, weight: .semibold))
                        .frame(width: 24, height: 17)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
            }
            .foregroundStyle(palette.textSecondary)
        }
        .background(palette.backgroundSecondary.opacity(0.4), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 8, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
    }
}

// MARK: - 图片处理引擎

private enum ToolsImageEngine {
    enum Failure: Error {
        case empty
        case tooMany
        case invalidImage
        case invalidSize
        case notJpeg
        case decode
        case encode
        case unsupportedWebP
    }

    static func pixelSize(of image: UIImage) -> (width: Int, height: Int) {
        if let cg = image.cgImage {
            return (cg.width, cg.height)
        }
        return (
            max(1, Int((image.size.width * image.scale).rounded())),
            max(1, Int((image.size.height * image.scale).rounded()))
        )
    }

    static func render(_ image: UIImage, width: Int, height: Int, opaque: Bool) -> UIImage {
        let format = UIGraphicsImageRendererFormat.default()
        format.scale = 1
        format.opaque = opaque
        let renderer = UIGraphicsImageRenderer(size: CGSize(width: width, height: height), format: format)
        return renderer.image { _ in
            image.draw(in: CGRect(x: 0, y: 0, width: width, height: height))
        }
    }

    static func compress(image: UIImage, originalIsPNG: Bool, maxWidth: Int, quality: Double, format: String) throws -> ToolsImageCompressedResult {
        let (nw, nh) = pixelSize(of: image)
        guard nw > 0, nh > 0 else { throw Failure.decode }
        let scale = min(1, Double(maxWidth) / Double(nw))
        let width = max(1, Int((Double(nw) * scale).rounded()))
        let height = max(1, Int((Double(nh) * scale).rounded()))

        let type: String
        switch format {
        case "jpeg", "png", "webp":
            type = format
        default:
            type = originalIsPNG ? "png" : "jpeg"
        }

        let normalized = render(image, width: width, height: height, opaque: type == "jpeg")
        let q = CGFloat(min(1, max(0, quality / 100)))

        let data: Data
        let mime: String
        let ext: String
        switch type {
        case "png":
            guard let encoded = normalized.pngData() else { throw Failure.encode }
            data = encoded
            mime = "image/png"
            ext = "png"
        case "webp":
            guard let encoded = encodeWebP(normalized, quality: quality / 100) else { throw Failure.unsupportedWebP }
            data = encoded
            mime = "image/webp"
            ext = "webp"
        default:
            guard let encoded = normalized.jpegData(compressionQuality: q) else { throw Failure.encode }
            data = encoded
            mime = "image/jpeg"
            ext = "jpg"
        }

        guard let preview = UIImage(data: data) else { throw Failure.encode }
        return ToolsImageCompressedResult(image: preview, data: data, width: width, height: height, mime: mime, ext: ext)
    }

    static func encodeWebP(_ image: UIImage, quality: Double) -> Data? {
        guard let cg = image.cgImage else { return nil }
        let data = NSMutableData()
        let type = UTType.webP.identifier as CFString
        guard let dest = CGImageDestinationCreateWithData(data as CFMutableData, type, 1, nil) else { return nil }
        let options = [kCGImageDestinationLossyCompressionQuality: quality] as CFDictionary
        CGImageDestinationAddImage(dest, cg, options)
        guard CGImageDestinationFinalize(dest), data.length > 0 else { return nil }
        return data as Data
    }

    static func buildFavicon(image: UIImage, sizes: [Int]) throws -> ToolsImageIcoResult {
        guard !sizes.isEmpty else { throw Failure.empty }
        guard sizes.count <= 16 else { throw Failure.tooMany }
        let (nw, nh) = pixelSize(of: image)
        guard nw > 0, nh > 0 else { throw Failure.invalidImage }

        let sorted = sizes.sorted()
        var frames: [(width: Int, height: Int, data: Data)] = []
        for size in sorted {
            guard size >= 1, size <= 256 else { throw Failure.invalidSize }
            let format = UIGraphicsImageRendererFormat.default()
            format.scale = 1
            format.opaque = false
            let renderer = UIGraphicsImageRenderer(size: CGSize(width: size, height: size), format: format)
            let frameImage = renderer.image { _ in
                let scale = max(Double(size) / Double(nw), Double(size) / Double(nh))
                let w = Double(nw) * scale
                let h = Double(nh) * scale
                image.draw(in: CGRect(x: (Double(size) - w) / 2, y: (Double(size) - h) / 2, width: w, height: h))
            }
            guard let png = frameImage.pngData(), !png.isEmpty else { throw Failure.invalidImage }
            frames.append((size, size, png))
        }

        let headerSize = 6 + frames.count * 16
        let total = frames.reduce(headerSize) { $0 + $1.data.count }
        var out = Data(capacity: total)
        appendU16(&out, 0)
        appendU16(&out, 1)
        appendU16(&out, UInt16(frames.count))
        var dataOffset = headerSize
        for frame in frames {
            out.append(UInt8(frame.width == 256 ? 0 : frame.width))
            out.append(UInt8(frame.height == 256 ? 0 : frame.height))
            out.append(0)
            out.append(0)
            appendU16(&out, 1)
            appendU16(&out, 32)
            appendU32(&out, UInt32(frame.data.count))
            appendU32(&out, UInt32(dataOffset))
            dataOffset += frame.data.count
        }
        for frame in frames {
            out.append(frame.data)
        }
        let entries = frames.map { ToolsImageIcoEntry(width: $0.width, height: $0.height) }
        return ToolsImageIcoResult(data: out, entries: entries)
    }

    private static func appendU16(_ data: inout Data, _ value: UInt16) {
        data.append(UInt8(value & 0xFF))
        data.append(UInt8((value >> 8) & 0xFF))
    }

    private static func appendU32(_ data: inout Data, _ value: UInt32) {
        data.append(UInt8(value & 0xFF))
        data.append(UInt8((value >> 8) & 0xFF))
        data.append(UInt8((value >> 16) & 0xFF))
        data.append(UInt8((value >> 24) & 0xFF))
    }

    // MARK: JPEG EXIF 解析(逐条对齐 imageTool.js)

    private static let exifTags: [Int: String] = [
        0x010E: "ImageDescription",
        0x010F: "Make",
        0x0110: "Model",
        0x0112: "Orientation",
        0x011A: "XResolution",
        0x011B: "YResolution",
        0x0128: "ResolutionUnit",
        0x0131: "Software",
        0x0132: "DateTime",
        0x829A: "ExposureTime",
        0x829D: "FNumber",
        0x8827: "ISO",
        0x9003: "DateTimeOriginal",
        0x9004: "DateTimeDigitized",
        0x9209: "Flash",
        0x920A: "FocalLength",
        0xA002: "PixelXDimension",
        0xA003: "PixelYDimension",
        0xA434: "LensModel",
    ]

    private static let typeSizes: [Int: Int] = [
        1: 1, 2: 1, 3: 2, 4: 4, 5: 8, 6: 1, 7: 1, 8: 2, 9: 4, 10: 8, 11: 4, 12: 8,
    ]

    static func parseJpegExif(_ bytes: [UInt8]) throws -> ToolsImageExifResult {
        guard bytes.count >= 2, bytes[0] == 0xFF, bytes[1] == 0xD8 else {
            throw Failure.notJpeg
        }
        var offset = 2
        while offset + 4 <= bytes.count {
            if bytes[offset] != 0xFF {
                offset += 1
                continue
            }
            let marker = bytes[offset + 1]
            if marker == 0xD8 || marker == 0x01 || (marker >= 0xD0 && marker <= 0xD7) {
                offset += 2
                continue
            }
            if marker == 0xDA || marker == 0xD9 { break }
            let length = (Int(bytes[offset + 2]) << 8) | Int(bytes[offset + 3])
            if length < 2 { break }
            if marker == 0xE1, offset + 5 < bytes.count, bytes[offset + 4] == 0x45, bytes[offset + 5] == 0x78 {
                let tiffStart = offset + 10
                if tiffStart + 8 > bytes.count { break }
                let viewLen = min(length - 8, bytes.count - tiffStart)
                guard viewLen >= 8 else { break }
                let little = bytes[tiffStart] == 0x49
                guard let magic = readU16(bytes, base: tiffStart, limit: viewLen, at: 2, little: little), magic == 42 else { break }
                guard let ifdOffset = readU32(bytes, base: tiffStart, limit: viewLen, at: 4, little: little) else { break }
                var tags: [ToolsImageExifTag] = []
                var visited = Set<Int>()
                readIfd(bytes, base: tiffStart, limit: viewLen, ifdOffset: Int(ifdOffset), tags: &tags, visited: &visited, little: little)
                return ToolsImageExifResult(hasExif: true, tags: tags)
            }
            offset += 2 + length
        }
        return ToolsImageExifResult(hasExif: false, tags: [])
    }

    private static func readU8(_ bytes: [UInt8], base: Int, limit: Int, at offset: Int) -> UInt8? {
        guard offset >= 0, offset < limit, base + offset < bytes.count else { return nil }
        return bytes[base + offset]
    }

    private static func readU16(_ bytes: [UInt8], base: Int, limit: Int, at offset: Int, little: Bool) -> UInt16? {
        guard offset >= 0, offset + 2 <= limit, base + offset + 2 <= bytes.count else { return nil }
        let a = UInt16(bytes[base + offset])
        let b = UInt16(bytes[base + offset + 1])
        return little ? (a | (b << 8)) : ((a << 8) | b)
    }

    private static func readU32(_ bytes: [UInt8], base: Int, limit: Int, at offset: Int, little: Bool) -> UInt32? {
        guard offset >= 0, offset + 4 <= limit, base + offset + 4 <= bytes.count else { return nil }
        let a = UInt32(bytes[base + offset])
        let b = UInt32(bytes[base + offset + 1])
        let c = UInt32(bytes[base + offset + 2])
        let d = UInt32(bytes[base + offset + 3])
        if little {
            return a | (b << 8) | (c << 16) | (d << 24)
        }
        return (a << 24) | (b << 16) | (c << 8) | d
    }

    private static func readTagValue(
        _ bytes: [UInt8],
        base: Int,
        limit: Int,
        type: Int,
        count: Int,
        valueOffset: Int,
        little: Bool
    ) -> String {
        let unit = typeSizes[type] ?? 1
        let size = unit * count
        guard size >= 0 else { return "" }
        let start: Int
        if size <= 4 {
            start = valueOffset
        } else {
            guard let ptr = readU32(bytes, base: base, limit: limit, at: valueOffset, little: little) else { return "" }
            start = Int(ptr)
        }
        guard start >= 0, start + size <= limit else { return "" }
        var values: [String] = []
        if type == 2 {
            var raw = ""
            for i in 0..<count {
                if let b = readU8(bytes, base: base, limit: limit, at: start + i) {
                    raw.unicodeScalars.append(UnicodeScalar(b))
                }
            }
            while raw.hasSuffix("\0") { raw.removeLast() }
            return raw.trimmingCharacters(in: .whitespacesAndNewlines)
        }
        for i in 0..<count {
            let at = start + i * unit
            switch type {
            case 1, 7:
                if let v = readU8(bytes, base: base, limit: limit, at: at) {
                    values.append(String(v))
                } else {
                    values.append("")
                }
            case 3:
                if let v = readU16(bytes, base: base, limit: limit, at: at, little: little) {
                    values.append(String(v))
                } else {
                    values.append("")
                }
            case 4, 9:
                if let v = readU32(bytes, base: base, limit: limit, at: at, little: little) {
                    values.append(String(v))
                } else {
                    values.append("")
                }
            case 5, 10:
                if let num = readU32(bytes, base: base, limit: limit, at: at, little: little),
                   let den = readU32(bytes, base: base, limit: limit, at: at + 4, little: little) {
                    values.append(den != 0 ? "\(num)/\(den)" : String(num))
                } else {
                    values.append("")
                }
            default:
                values.append("")
            }
        }
        if values.count == 1 { return values[0] }
        return values.joined(separator: ", ")
    }

    private static func findTag(_ bytes: [UInt8], base: Int, limit: Int, ifdOffset: Int, count: Int, wanted: Int, little: Bool) -> Int? {
        for i in 0..<count {
            let entry = ifdOffset + 2 + i * 12
            guard entry + 12 <= limit else { return nil }
            guard let tag = readU16(bytes, base: base, limit: limit, at: entry, little: little) else { return nil }
            if Int(tag) == wanted {
                guard let ptr = readU32(bytes, base: base, limit: limit, at: entry + 8, little: little) else { return nil }
                return Int(ptr)
            }
        }
        return nil
    }

    private static func readIfd(
        _ bytes: [UInt8],
        base: Int,
        limit: Int,
        ifdOffset: Int,
        tags: inout [ToolsImageExifTag],
        visited: inout Set<Int>,
        little: Bool
    ) {
        guard !visited.contains(ifdOffset), ifdOffset >= 8 else { return }
        visited.insert(ifdOffset)
        guard ifdOffset + 2 <= limit else { return }
        guard let countU = readU16(bytes, base: base, limit: limit, at: ifdOffset, little: little) else { return }
        let count = Int(countU)
        for i in 0..<count {
            let entry = ifdOffset + 2 + i * 12
            guard entry + 12 <= limit else { return }
            guard let tagU = readU16(bytes, base: base, limit: limit, at: entry, little: little),
                  let typeU = readU16(bytes, base: base, limit: limit, at: entry + 2, little: little),
                  let lengthU = readU32(bytes, base: base, limit: limit, at: entry + 4, little: little) else { return }
            let tag = Int(tagU)
            if tag == 0x8769 || tag == 0x8825 { continue }
            let value = readTagValue(bytes, base: base, limit: limit, type: Int(typeU), count: Int(lengthU), valueOffset: entry + 8, little: little)
            if !value.isEmpty, let name = exifTags[tag] {
                tags.append(ToolsImageExifTag(tag: String(format: "0x%04x", tag), name: name, value: value))
            }
        }
        let pointerAt = ifdOffset + 2 + count * 12
        if pointerAt + 4 <= limit, let nextU = readU32(bytes, base: base, limit: limit, at: pointerAt, little: little), nextU != 0 {
            readIfd(bytes, base: base, limit: limit, ifdOffset: Int(nextU), tags: &tags, visited: &visited, little: little)
        }
        if let exifPointer = findTag(bytes, base: base, limit: limit, ifdOffset: ifdOffset, count: count, wanted: 0x8769, little: little), exifPointer != 0 {
            readIfd(bytes, base: base, limit: limit, ifdOffset: exifPointer, tags: &tags, visited: &visited, little: little)
        }
    }
}

// MARK: - 结果模型

private struct ToolsImageCompressedResult {
    let image: UIImage
    let data: Data
    let width: Int
    let height: Int
    let mime: String
    let ext: String
}

private struct ToolsImageIcoEntry {
    let width: Int
    let height: Int
}

private struct ToolsImageIcoResult {
    let data: Data
    let entries: [ToolsImageIcoEntry]
}

private struct ToolsImageExifTag {
    let tag: String
    let name: String
    let value: String
}

private struct ToolsImageExifResult {
    let hasExif: Bool
    let tags: [ToolsImageExifTag]
}
