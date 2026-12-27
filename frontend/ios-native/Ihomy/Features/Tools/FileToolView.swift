import SwiftUI
import UIKit
import UniformTypeIdentifiers
import Compression
import CryptoKit

/// 文件工具:按文件头识别类型 + SHA-256、ZIP 打包、ZIP 解压。
/// 类型表与判定顺序按 Web `utils/tools/fileTool.js` 逐条移植;ZIP 使用系统 Compression 框架与原生 ZIP 结构读写。
/// 全部在本机处理,不上传。
struct FileToolView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var mode = "detect"
    @State private var selected: [ToolsSelectedFile] = []
    @State private var detected: ToolsFileEngine.FileKind?
    @State private var headHex = ""
    @State private var sha256 = ""
    @State private var zipName = "archive"
    @State private var packed: ToolsZipPacked?
    @State private var entries: [ToolsZipEntry] = []
    @State private var errorText = ""
    @State private var busy = false

    @State private var showImporter = false
    @State private var shareFile: ToolsShareFile?

    private let maxPackBytes = 200 * 1024 * 1024
    private let headBytes = 64

    private var palette: ThemePalette { env.theme.palette }
    private var webMax: String { webBytes(maxPackBytes) }

    private var acceptTypes: [UTType] {
        mode == "unpack" ? [.zip] : [.item]
    }

    private var hasInput: Bool {
        if mode == "pack" { return !selected.isEmpty }
        return !selected.isEmpty || detected != nil
    }

    private var fileLabel: String {
        if selected.isEmpty {
            return mode == "pack" ? "选择多个文件" : "选择文件"
        }
        if selected.count == 1 { return selected[0].name }
        return "已选 \(selected.count) 个文件"
    }

    private var previewNames: [String] {
        ToolsFileEngine.planZipNames(selected.map(\.name))
    }

    private var totalSelectedSize: Int {
        selected.reduce(0) { $0 + $1.size }
    }

    private var metaText: String {
        if mode == "pack" { return "合计 \(webBytes(totalSelectedSize))" }
        if mode == "unpack" { return entries.isEmpty ? "" : "\(entries.count) 个文件" }
        return selected.first.map { webBytes($0.size) } ?? ""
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
        .navigationTitle("文件工具")
        .fileImporter(
            isPresented: $showImporter,
            allowedContentTypes: acceptTypes,
            allowsMultipleSelection: mode == "pack"
        ) { result in
            switch result {
            case .success(let urls):
                handlePicked(urls)
            case .failure:
                break
            }
        }
        .onChange(of: mode) { _, newMode in
            handleModeChange(newMode)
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
        let segmented = ToolsSegmented(
            options: [
                ("detect", "类型识别"),
                ("pack", "ZIP 打包"),
                ("unpack", "ZIP 解压"),
            ],
            selection: $mode
        )
        if env.layout.isMobileLayout {
            VStack(spacing: 8) {
                HStack(spacing: 8) {
                    segmented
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
                segmented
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
            clearAll()
        } label: {
            Text("清空")
        }
        .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
        .disabled(!hasInput)
        .opacity(hasInput ? 1 : 0.45)
    }

    // MARK: 左栏

    private var inputPane: some View {
        VStack(alignment: .leading, spacing: 12) {
            Button {
                showImporter = true
            } label: {
                VStack(spacing: 6) {
                    Text(fileLabel)
                        .font(.system(size: 14))
                        .foregroundStyle(palette.text)
                        .lineLimit(1)
                        .truncationMode(.middle)
                        .frame(maxWidth: .infinity)
                    Text("文件只在本机处理，单次上限 \(webMax)")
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

            if mode == "detect" {
                detectInfo
            } else if mode == "pack" {
                packControls
            } else {
                if entries.isEmpty && errorText.isEmpty && !busy {
                    emptyHint("选择 ZIP 后自动列出其中的文件")
                }
            }

            Text("文件不会上传，打包与解压都在本机完成。")
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
                .fixedSize(horizontal: false, vertical: true)
        }
        .padding(.horizontal, 20)
        .padding(.vertical, 18)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.card, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
    }

    @ViewBuilder
    private var detectInfo: some View {
        if !headHex.isEmpty || detected != nil || !sha256.isEmpty {
            VStack(alignment: .leading, spacing: 8) {
                Text("文件头(前 64 字节)")
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(palette.text)
                Text(headHex)
                    .font(ToolsUI.mono(12))
                    .foregroundStyle(palette.text)
                    .lineSpacing(3)
                    .textSelection(.enabled)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.horizontal, 12)
                    .padding(.vertical, 10)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(palette.backgroundSecondary.opacity(0.5), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                if let detected {
                    HStack(alignment: .firstTextBaseline, spacing: 10) {
                        Text(detected.name)
                            .font(.system(size: 14, weight: .semibold))
                            .foregroundStyle(palette.text)
                        Text(detected.mime)
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textSecondary)
                    }
                } else {
                    Text("无法从文件头识别类型，可能是纯文本或专有格式")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textSecondary)
                        .multilineTextAlignment(.center)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 12)
                }
                if !sha256.isEmpty {
                    VStack(alignment: .leading, spacing: 4) {
                        Text("SHA-256")
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textSecondary)
                        Text(sha256)
                            .font(ToolsUI.mono(11.5))
                            .foregroundStyle(palette.text)
                            .textSelection(.enabled)
                            .fixedSize(horizontal: false, vertical: true)
                            .frame(maxWidth: .infinity, alignment: .leading)
                    }
                }
            }
        }
    }

    @ViewBuilder
    private var packControls: some View {
        if !selected.isEmpty {
            VStack(spacing: 0) {
                ForEach(Array(previewNames.enumerated()), id: \.offset) { idx, name in
                    HStack(spacing: 10) {
                        Text(name)
                            .font(.system(size: 12.5))
                            .foregroundStyle(palette.text)
                            .lineLimit(1)
                            .truncationMode(.middle)
                            .frame(maxWidth: .infinity, alignment: .leading)
                        Text(idx < selected.count ? webBytes(selected[idx].size) : "")
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textSecondary)
                    }
                    .padding(.horizontal, 12)
                    .padding(.vertical, 7)
                    .background(idx.isMultiple(of: 2) ? palette.backgroundSecondary.opacity(0.45) : Color.clear)
                }
            }
            .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 8, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
        }
        VStack(alignment: .leading, spacing: 6) {
            Text("压缩包名称")
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
            TextField("archive", text: $zipName)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
                .font(.system(size: 13))
                .foregroundStyle(palette.text)
                .ihomyField(palette: palette)
        }
        Button {
            packAction()
        } label: {
            HStack(spacing: 6) {
                if busy { ProgressView().controlSize(.small).tint(palette.brandText) }
                Text("打包并下载")
            }
        }
        .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
        .disabled(selected.isEmpty || busy)
        .opacity(selected.isEmpty || busy ? 0.55 : 1)
    }

    // MARK: 右栏

    private var resultPane: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text(mode == "unpack" ? "压缩包内容" : "结果")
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
            } else if mode == "unpack" {
                if entries.isEmpty {
                    emptyHint(busy ? "正在解压…" : "压缩包里没有可下载的文件")
                } else {
                    VStack(spacing: 0) {
                        ForEach(Array(entries.enumerated()), id: \.offset) { idx, entry in
                            HStack(spacing: 10) {
                                Text(entry.name)
                                    .font(.system(size: 12.5))
                                    .foregroundStyle(palette.text)
                                    .lineLimit(1)
                                    .truncationMode(.middle)
                                    .frame(maxWidth: .infinity, alignment: .leading)
                                Text(webBytes(entry.size))
                                    .font(.system(size: 12))
                                    .foregroundStyle(palette.textSecondary)
                                Button("下载") {
                                    downloadEntry(entry)
                                }
                                .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                            }
                            .padding(.horizontal, 12)
                            .padding(.vertical, 6)
                            .background(idx.isMultiple(of: 2) ? palette.backgroundSecondary.opacity(0.45) : Color.clear)
                        }
                    }
                    .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: 8, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
                }
            } else if let packed {
                VStack(alignment: .leading, spacing: 12) {
                    HStack(alignment: .firstTextBaseline, spacing: 10) {
                        Text("\(archiveName).zip")
                            .font(.system(size: 14, weight: .semibold))
                            .foregroundStyle(palette.text)
                        Text("\(packed.count) 个文件 · \(webBytes(packed.data.count))")
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textSecondary)
                    }
                    Button("下载") {
                        downloadPacked()
                    }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                }
            } else {
                emptyHint(busy ? "正在打包…" : "打包后这里显示结果")
            }
        }
        .padding(.horizontal, 20)
        .padding(.vertical, 18)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.card, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
    }

    private var archiveName: String {
        zipName.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? "archive" : zipName
    }

    private func emptyHint(_ text: String) -> some View {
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

    // MARK: 选择与模式切换

    private func handlePicked(_ urls: [URL]) {
        resetResult()
        clearSelection()
        guard !urls.isEmpty else { return }
        let picked = mode == "pack" ? urls : Array(urls.prefix(1))
        for url in picked {
            let scoped = url.startAccessingSecurityScopedResource()
            let size = (try? url.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? fileSizeFallback(url)
            selected.append(ToolsSelectedFile(url: url, name: url.lastPathComponent, size: size, scoped: scoped))
        }
        runModeActions()
    }

    private func fileSizeFallback(_ url: URL) -> Int {
        let attrs = try? FileManager.default.attributesOfItem(atPath: url.path)
        return (attrs?[.size] as? NSNumber)?.intValue ?? 0
    }

    private func stopAccess(_ file: ToolsSelectedFile) {
        if file.scoped { file.url.stopAccessingSecurityScopedResource() }
    }

    private func clearSelection() {
        for file in selected { stopAccess(file) }
        selected = []
    }

    private func resetResult() {
        errorText = ""
        detected = nil
        headHex = ""
        sha256 = ""
        packed = nil
        entries = []
    }

    private func clearAll() {
        clearSelection()
        resetResult()
        busy = false
    }

    private func handleModeChange(_ newMode: String) {
        resetResult()
        if selected.count > 1 && newMode != "pack" {
            let extras = Array(selected.dropFirst())
            for extra in extras { stopAccess(extra) }
            selected = Array(selected.prefix(1))
        }
        runModeActions()
    }

    private func runModeActions() {
        guard let first = selected.first else { return }
        if mode == "detect" {
            inspect(first)
        } else if mode == "unpack" {
            unpack(first)
        }
    }

    // MARK: 行为

    private func inspect(_ file: ToolsSelectedFile) {
        errorText = ""
        do {
            let headData = try ToolsFileEngine.readHead(file.url, count: headBytes)
            headHex = headData.map { String(format: "%02x", $0) }.joined(separator: " ")
            detected = ToolsFileEngine.detectFileType([UInt8](headData))
            sha256 = ToolsFileEngine.sha256Hex(file.url) ?? ""
        } catch {
            errorText = "文件读取失败"
        }
    }

    private func packAction() {
        guard !selected.isEmpty else { return }
        resetResult()
        if totalSelectedSize > maxPackBytes {
            errorText = "文件合计超过 \(webMax)，请分批打包"
            return
        }
        busy = true
        Task { @MainActor in
            await Task.yield()
            defer { busy = false }
            do {
                var files: [(name: String, data: Data)] = []
                let names = previewNames
                for (idx, file) in selected.enumerated() {
                    let data = try Data(contentsOf: file.url)
                    files.append((names[idx], data))
                }
                let result = try ToolsFileEngine.packZip(files: files)
                packed = result
            } catch {
                errorText = "打包失败，请检查文件"
            }
        }
    }

    private func unpack(_ file: ToolsSelectedFile) {
        resetResult()
        guard file.size <= 512 * 1024 * 1024 else {
            errorText = "解压失败，可能不是有效的 ZIP"
            return
        }
        busy = true
        Task { @MainActor in
            await Task.yield()
            defer { busy = false }
            do {
                let data = try Data(contentsOf: file.url)
                entries = try ToolsFileEngine.unpackZip(data)
            } catch {
                entries = []
                errorText = "解压失败，可能不是有效的 ZIP"
            }
        }
    }

    private func downloadPacked() {
        guard let packed else { return }
        let name = "\(archiveName).zip"
        guard let url = ToolsUI.writeTempFile(name: name, data: packed.data) else {
            env.showMobileToast("保存失败", style: .error)
            return
        }
        shareFile = ToolsShareFile(url: url)
        env.showMobileToast("已开始下载", style: .success)
    }

    private func downloadEntry(_ entry: ToolsZipEntry) {
        let name = entry.name.split(separator: "/").last.map(String.init) ?? entry.name
        guard let url = ToolsUI.writeTempFile(name: name.isEmpty ? "file" : name, data: entry.data) else {
            env.showMobileToast("保存失败", style: .error)
            return
        }
        shareFile = ToolsShareFile(url: url)
        env.showMobileToast("已开始下载", style: .success)
    }
}

// MARK: - 输入模型

private struct ToolsSelectedFile: Identifiable {
    let id = UUID()
    let url: URL
    let name: String
    let size: Int
    let scoped: Bool
}

private struct ToolsZipPacked {
    let data: Data
    let count: Int
}

private struct ToolsZipEntry {
    let name: String
    let data: Data
    var size: Int { data.count }
}

// MARK: - 文件工具引擎

private enum ToolsFileEngine {
    enum Failure: Error {
        case invalidZip
        case tooLarge
    }

    struct Signature {
        let offset: Int
        let bytes: [UInt8]
    }

    struct FileKind {
        let ext: String
        let mime: String
        let name: String
        let signatures: [Signature]
        let compound: Bool
        let textPattern: String?

        init(ext: String, mime: String, name: String, signatures: [Signature], compound: Bool = false) {
            self.ext = ext
            self.mime = mime
            self.name = name
            self.signatures = signatures
            self.compound = compound
            self.textPattern = nil
        }

        init(ext: String, mime: String, name: String, pattern: String) {
            self.ext = ext
            self.mime = mime
            self.name = name
            self.signatures = []
            self.compound = false
            self.textPattern = pattern
        }
    }

    private static func sig(_ hex: String, offset: Int = 0) -> Signature {
        var bytes: [UInt8] = []
        let clean = hex.replacingOccurrences(of: " ", with: "")
        var idx = clean.startIndex
        while idx < clean.endIndex {
            let next = clean.index(idx, offsetBy: 2, limitedBy: clean.endIndex) ?? clean.endIndex
            let pair = String(clean[idx..<next])
            if let value = UInt8(pair, radix: 16) { bytes.append(value) }
            idx = next
        }
        return Signature(offset: offset, bytes: bytes)
    }

    private static func ascii(_ text: String, offset: Int = 0) -> Signature {
        Signature(offset: offset, bytes: Array(text.utf8))
    }

    static let fileTypes: [FileKind] = [
        FileKind(ext: "png", mime: "image/png", name: "PNG 图片", signatures: [sig("89504e47 0d0a1a0a")]),
        FileKind(ext: "jpg", mime: "image/jpeg", name: "JPEG 图片", signatures: [sig("ffd8ff")]),
        FileKind(ext: "gif", mime: "image/gif", name: "GIF 图片", signatures: [sig("47494638")]),
        FileKind(ext: "webp", mime: "image/webp", name: "WebP 图片", signatures: [ascii("RIFF", offset: 0), ascii("WEBP", offset: 8)], compound: true),
        FileKind(ext: "bmp", mime: "image/bmp", name: "BMP 图片", signatures: [sig("424d")]),
        FileKind(ext: "tif", mime: "image/tiff", name: "TIFF 图片", signatures: [sig("49492a00"), sig("4d4d002a")]),
        FileKind(ext: "ico", mime: "image/x-icon", name: "ICO 图标", signatures: [sig("00000100")]),
        FileKind(ext: "pdf", mime: "application/pdf", name: "PDF 文档", signatures: [sig("25504446")]),
        FileKind(ext: "zip", mime: "application/zip", name: "ZIP 压缩包", signatures: [sig("504b0304"), sig("504b0506")]),
        FileKind(ext: "gz", mime: "application/gzip", name: "GZIP 压缩包", signatures: [sig("1f8b")]),
        FileKind(ext: "rar", mime: "application/vnd.rar", name: "RAR 压缩包", signatures: [sig("526172211a07")]),
        FileKind(ext: "7z", mime: "application/x-7z-compressed", name: "7-Zip 压缩包", signatures: [sig("377abcaf271c")]),
        FileKind(ext: "mp3", mime: "audio/mpeg", name: "MP3 音频", signatures: [sig("494433"), sig("fffb"), sig("fff3")]),
        FileKind(ext: "flac", mime: "audio/flac", name: "FLAC 音频", signatures: [sig("664c6143")]),
        FileKind(ext: "ogg", mime: "audio/ogg", name: "OGG 音频", signatures: [sig("4f676753")]),
        FileKind(ext: "wav", mime: "audio/wav", name: "WAV 音频", signatures: [ascii("RIFF", offset: 0), ascii("WAVE", offset: 8)], compound: true),
        FileKind(ext: "mp4", mime: "video/mp4", name: "MP4 视频", signatures: [ascii("ftyp", offset: 4)]),
        FileKind(ext: "mkv", mime: "video/x-matroska", name: "Matroska 视频", signatures: [sig("1a45dfa3")]),
        FileKind(ext: "avi", mime: "video/x-msvideo", name: "AVI 视频", signatures: [ascii("RIFF", offset: 0), ascii("AVI ", offset: 8)], compound: true),
        FileKind(ext: "elf", mime: "application/x-elf", name: "ELF 可执行文件", signatures: [sig("7f454c46")]),
        FileKind(ext: "exe", mime: "application/vnd.microsoft.portable-executable", name: "Windows 可执行文件", signatures: [sig("4d5a")]),
        FileKind(ext: "sqlite", mime: "application/vnd.sqlite3", name: "SQLite 数据库", signatures: [ascii("SQLite format 3\0")]),
        FileKind(ext: "ttf", mime: "font/ttf", name: "TrueType 字体", signatures: [sig("00010000")]),
        FileKind(ext: "otf", mime: "font/otf", name: "OpenType 字体", signatures: [ascii("OTTO")]),
        FileKind(ext: "woff", mime: "font/woff", name: "WOFF 字体", signatures: [ascii("wOFF")]),
        FileKind(ext: "woff2", mime: "font/woff2", name: "WOFF2 字体", signatures: [ascii("wOF2")]),
        FileKind(ext: "psd", mime: "image/vnd.adobe.photoshop", name: "Photoshop 文档", signatures: [ascii("8BPS")]),
        FileKind(ext: "wasm", mime: "application/wasm", name: "WebAssembly 模块", signatures: [sig("0061736d")]),
        FileKind(ext: "mid", mime: "audio/midi", name: "MIDI 音频", signatures: [ascii("MThd")]),
        FileKind(ext: "flv", mime: "video/x-flv", name: "FLV 视频", signatures: [ascii("FLV")]),
    ]

    static let textTypes: [FileKind] = [
        FileKind(ext: "svg", mime: "image/svg+xml", name: "SVG 图片", pattern: "<svg[\\s>]"),
        FileKind(ext: "html", mime: "text/html", name: "HTML 文档", pattern: "<!doctype html|<html[\\s>]"),
        FileKind(ext: "xml", mime: "application/xml", name: "XML 文档", pattern: "^\\s*<\\?xml"),
        FileKind(ext: "json", mime: "application/json", name: "JSON 文本", pattern: "^\\s*[{[][\\s\\S]*[}\\]]\\s*$"),
    ]

    static func startsWith(_ data: [UInt8], _ signature: Signature) -> Bool {
        for (idx, byte) in signature.bytes.enumerated() {
            let pos = signature.offset + idx
            if pos >= data.count || data[pos] != byte { return false }
        }
        return true
    }

    static func detectFileType(_ data: [UInt8]) -> FileKind? {
        guard !data.isEmpty else { return nil }
        for type in fileTypes {
            if type.compound {
                if type.signatures.allSatisfy({ startsWith(data, $0) }) { return type }
            } else {
                if type.signatures.contains(where: { startsWith(data, $0) }) { return type }
            }
        }
        let head = String(decoding: data.prefix(512), as: UTF8.self)
        for type in textTypes {
            guard let pattern = type.textPattern else { continue }
            let range = NSRange(head.startIndex..<head.endIndex, in: head)
            if let regex = try? NSRegularExpression(pattern: pattern, options: [.caseInsensitive]) {
                if regex.firstMatch(in: head, options: [], range: range) != nil { return type }
            }
        }
        return nil
    }

    static func uniqueName(_ name: String, used: inout Set<String>) -> String {
        let raw = name.isEmpty ? "file" : name
        if !used.contains(raw.lowercased()) {
            used.insert(raw.lowercased())
            return raw
        }
        let dot = raw.lastIndex(of: ".")
        let base: String
        let ext: String
        if let dot, raw.distance(from: raw.startIndex, to: dot) > 0 {
            base = String(raw[..<dot])
            ext = String(raw[dot...])
        } else {
            base = raw
            ext = ""
        }
        var index = 1
        var candidate = "\(base)(\(index))\(ext)"
        while used.contains(candidate.lowercased()) {
            index += 1
            candidate = "\(base)(\(index))\(ext)"
        }
        used.insert(candidate.lowercased())
        return candidate
    }

    static func planZipNames(_ names: [String]) -> [String] {
        var used = Set<String>()
        return names.map { uniqueName($0, used: &used) }
    }

    static func readHead(_ url: URL, count: Int) throws -> Data {
        let handle = try FileHandle(forReadingFrom: url)
        defer { try? handle.close() }
        let data = handle.readData(ofLength: count)
        return data
    }

    static func sha256Hex(_ url: URL) -> String? {
        guard let handle = try? FileHandle(forReadingFrom: url) else { return nil }
        defer { try? handle.close() }
        var hasher = SHA256()
        while true {
            let chunk = handle.readData(ofLength: 1024 * 1024)
            if chunk.isEmpty { break }
            hasher.update(data: chunk)
        }
        return hasher.finalize().map { String(format: "%02x", $0) }.joined()
    }

    // MARK: ZIP 打包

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

    private static let crcTable: [UInt32] = {
        var table = [UInt32](repeating: 0, count: 256)
        for i in 0..<256 {
            var c = UInt32(i)
            for _ in 0..<8 {
                c = (c & 1) != 0 ? (0xEDB88320 ^ (c >> 1)) : (c >> 1)
            }
            table[i] = c
        }
        return table
    }()

    static func crc32(_ data: Data) -> UInt32 {
        var c: UInt32 = 0xFFFFFFFF
        data.withUnsafeBytes { raw in
            let ptr = raw.bindMemory(to: UInt8.self)
            for i in 0..<ptr.count {
                c = crcTable[Int((c ^ UInt32(ptr[i])) & 0xFF)] ^ (c >> 8)
            }
        }
        return c ^ 0xFFFFFFFF
    }

    private static func adler32(_ data: Data) -> UInt32 {
        var a: UInt32 = 1
        var b: UInt32 = 0
        for byte in data {
            a = (a + UInt32(byte)) % 65521
            b = (b + a) % 65521
        }
        return (b << 16) | a
    }

    private static func looksLikeZlib(_ data: Data) -> Bool {
        guard data.count >= 6 else { return false }
        let b0 = Int(data[data.startIndex])
        let b1 = Int(data[data.startIndex + 1])
        return (b0 & 0x0F) == 8 && (b0 >> 4) <= 7 && (((b0 << 8) | b1) % 31 == 0)
    }

    private static func zlibWrap(_ raw: Data) -> Data {
        var out = Data()
        out.append(0x78)
        out.append(0x9C)
        out.append(raw)
        let checksum = adler32(raw)
        out.append(UInt8((checksum >> 24) & 0xFF))
        out.append(UInt8((checksum >> 16) & 0xFF))
        out.append(UInt8((checksum >> 8) & 0xFF))
        out.append(UInt8(checksum & 0xFF))
        return out
    }

    private static func compressionDecode(_ input: Data, expected: Int) -> Data? {
        guard expected > 0, !input.isEmpty else { return nil }
        var out = Data(count: expected)
        let written: Int = out.withUnsafeMutableBytes { dstRaw in
            input.withUnsafeBytes { srcRaw in
                guard let dst = dstRaw.bindMemory(to: UInt8.self).baseAddress,
                      let src = srcRaw.bindMemory(to: UInt8.self).baseAddress else { return 0 }
                return compression_decode_buffer(dst, expected, src, input.count, nil, COMPRESSION_ZLIB)
            }
        }
        guard written == expected else { return nil }
        return out
    }

    static func inflateRaw(_ input: Data, expectedSize: Int) -> Data? {
        guard expectedSize >= 0, expectedSize <= 512 * 1024 * 1024 else { return nil }
        if expectedSize == 0 { return Data() }
        guard !input.isEmpty else { return nil }
        if let decoded = compressionDecode(input, expected: expectedSize) { return decoded }
        if looksLikeZlib(input), input.count >= 6 {
            let stripped = input.subdata(in: (input.startIndex + 2)..<(input.endIndex - 4))
            if let decoded = compressionDecode(stripped, expected: expectedSize) { return decoded }
        }
        let wrapped = zlibWrap(input)
        if let decoded = compressionDecode(wrapped, expected: expectedSize) { return decoded }
        return nil
    }

    private static func deflateRaw(_ data: Data) -> Data? {
        guard !data.isEmpty, data.count <= 512 * 1024 * 1024 else { return nil }
        let cap = max(64, data.count + data.count / 4 + 256)
        var buffer = [UInt8](repeating: 0, count: cap)
        let written: Int = buffer.withUnsafeMutableBytes { dstRaw in
            data.withUnsafeBytes { srcRaw in
                guard let dst = dstRaw.bindMemory(to: UInt8.self).baseAddress,
                      let src = srcRaw.bindMemory(to: UInt8.self).baseAddress else { return 0 }
                return compression_encode_buffer(dst, cap, src, data.count, nil, COMPRESSION_ZLIB)
            }
        }
        guard written > 0, written <= cap else { return nil }
        var out = Data(buffer.prefix(written))
        if looksLikeZlib(out), out.count >= 6 {
            out = out.subdata(in: (out.startIndex + 2)..<(out.endIndex - 4))
        }
        guard !out.isEmpty else { return nil }
        // 校验输出可被还原,避免底层算法口径不同导致生成坏包
        guard let round = inflateRaw(out, expectedSize: data.count), round == data else { return nil }
        return out
    }

    private static func dosDateTime() -> (time: UInt16, date: UInt16) {
        let comps = Calendar(identifier: .gregorian).dateComponents(
            [.year, .month, .day, .hour, .minute, .second],
            from: Date()
        )
        let year = max(1980, min(2107, comps.year ?? 1980))
        let month = max(1, min(12, comps.month ?? 1))
        let day = max(1, min(31, comps.day ?? 1))
        let hour = max(0, min(23, comps.hour ?? 0))
        let minute = max(0, min(59, comps.minute ?? 0))
        let second = max(0, min(59, comps.second ?? 0))
        let time = UInt16(((hour & 0x1F) << 11) | ((minute & 0x3F) << 5) | ((second / 2) & 0x1F))
        let date = UInt16((((year - 1980) & 0x7F) << 9) | ((month & 0x0F) << 5) | (day & 0x1F))
        return (time, date)
    }

    static func packZip(files: [(name: String, data: Data)]) throws -> ToolsZipPacked {
        guard !files.isEmpty else { throw Failure.invalidZip }
        var used = Set<String>()
        let (dosTime, dosDate) = dosDateTime()
        var localPart = Data()
        var centralPart = Data()
        var count = 0
        var localOffset = 0

        for file in files {
            let name = uniqueName(file.name, used: &used)
            let nameData = Data(name.utf8)
            guard nameData.count <= 0xFFFF else { continue }
            let raw = file.data
            let crc = crc32(raw)
            var method: UInt16 = 0
            var payload = raw
            if let compressed = deflateRaw(raw), compressed.count < raw.count {
                method = 8
                payload = compressed
            }
            guard raw.count <= Int(UInt32.max), payload.count <= Int(UInt32.max), nameData.count <= Int(UInt16.max) else {
                throw Failure.tooLarge
            }
            let flags: UInt16 = 0x0800 // UTF-8 文件名
            let version: UInt16 = 20

            // Local File Header
            appendU32(&localPart, 0x04034B50)
            appendU16(&localPart, version)
            appendU16(&localPart, flags)
            appendU16(&localPart, method)
            appendU16(&localPart, dosTime)
            appendU16(&localPart, dosDate)
            appendU32(&localPart, crc)
            appendU32(&localPart, UInt32(payload.count))
            appendU32(&localPart, UInt32(raw.count))
            appendU16(&localPart, UInt16(nameData.count))
            appendU16(&localPart, 0)
            localPart.append(nameData)
            localPart.append(payload)

            // Central Directory Header
            appendU32(&centralPart, 0x02014B50)
            appendU16(&centralPart, version)
            appendU16(&centralPart, version)
            appendU16(&centralPart, flags)
            appendU16(&centralPart, method)
            appendU16(&centralPart, dosTime)
            appendU16(&centralPart, dosDate)
            appendU32(&centralPart, crc)
            appendU32(&centralPart, UInt32(payload.count))
            appendU32(&centralPart, UInt32(raw.count))
            appendU16(&centralPart, UInt16(nameData.count))
            appendU16(&centralPart, 0)
            appendU16(&centralPart, 0)
            appendU16(&centralPart, 0)
            appendU16(&centralPart, 0)
            appendU32(&centralPart, 0)
            appendU32(&centralPart, UInt32(localOffset))
            centralPart.append(nameData)

            localOffset += 30 + nameData.count + payload.count
            count += 1
        }

        guard count > 0, count <= 0xFFFF else { throw Failure.invalidZip }
        var out = Data()
        out.append(localPart)
        let cdOffset = out.count
        out.append(centralPart)
        let cdSize = centralPart.count
        appendU32(&out, 0x06054B50)
        appendU16(&out, 0)
        appendU16(&out, 0)
        appendU16(&out, UInt16(count))
        appendU16(&out, UInt16(count))
        appendU32(&out, UInt32(cdSize))
        appendU32(&out, UInt32(cdOffset))
        appendU16(&out, 0)
        return ToolsZipPacked(data: out, count: count)
    }

    // MARK: ZIP 解压

    private static func readU16(_ bytes: [UInt8], _ offset: Int) -> UInt16? {
        guard offset >= 0, offset + 2 <= bytes.count else { return nil }
        return UInt16(bytes[offset]) | (UInt16(bytes[offset + 1]) << 8)
    }

    private static func readU32(_ bytes: [UInt8], _ offset: Int) -> UInt32? {
        guard offset >= 0, offset + 4 <= bytes.count else { return nil }
        return UInt32(bytes[offset])
            | (UInt32(bytes[offset + 1]) << 8)
            | (UInt32(bytes[offset + 2]) << 16)
            | (UInt32(bytes[offset + 3]) << 24)
    }

    static func unpackZip(_ data: Data) throws -> [ToolsZipEntry] {
        let bytes = [UInt8](data)
        guard bytes.count >= 22 else { throw Failure.invalidZip }
        // 从尾部向前找 EOCD
        var eocd = -1
        let minPos = max(0, bytes.count - 65557)
        var pos = bytes.count - 22
        while pos >= minPos {
            if bytes[pos] == 0x50, bytes[pos + 1] == 0x4B, bytes[pos + 2] == 0x05, bytes[pos + 3] == 0x06 {
                eocd = pos
                break
            }
            pos -= 1
        }
        guard eocd >= 0 else { throw Failure.invalidZip }
        guard let diskEntries = readU16(bytes, eocd + 8),
              let totalEntries = readU16(bytes, eocd + 10),
              let cdSize = readU32(bytes, eocd + 12),
              let cdOffset = readU32(bytes, eocd + 16) else { throw Failure.invalidZip }
        guard diskEntries == totalEntries else { throw Failure.invalidZip }
        guard totalEntries != 0xFFFF else { throw Failure.invalidZip } // ZIP64 不支持
        let entryCount = Int(totalEntries)
        let cdStart = Int(cdOffset)
        let cdLength = Int(cdSize)
        guard cdStart >= 0, cdLength >= 0, cdStart + cdLength <= bytes.count else { throw Failure.invalidZip }
        guard entryCount <= 10000 else { throw Failure.invalidZip }

        var entries: [ToolsZipEntry] = []
        var p = cdStart
        for _ in 0..<entryCount {
            guard p + 46 <= bytes.count, readU32(bytes, p) == 0x02014B50 else { throw Failure.invalidZip }
            guard let flags = readU16(bytes, p + 8),
                  let method = readU16(bytes, p + 10),
                  let crc = readU32(bytes, p + 16),
                  let compSize = readU32(bytes, p + 20),
                  let uncompSize = readU32(bytes, p + 24),
                  let nameLen = readU16(bytes, p + 28),
                  let extraLen = readU16(bytes, p + 30),
                  let commentLen = readU16(bytes, p + 32),
                  let localOffset = readU32(bytes, p + 42) else { throw Failure.invalidZip }
            guard compSize != 0xFFFFFFFF, uncompSize != 0xFFFFFFFF, localOffset != 0xFFFFFFFF else {
                throw Failure.invalidZip // ZIP64 不支持
            }
            let nLen = Int(nameLen)
            let eLen = Int(extraLen)
            let cLen = Int(commentLen)
            guard p + 46 + nLen + eLen + cLen <= bytes.count else { throw Failure.invalidZip }
            let nameBytes = Array(bytes[(p + 46)..<(p + 46 + nLen)])
            let name = String(bytes: nameBytes, encoding: .utf8) ?? String(bytes: nameBytes, encoding: .isoLatin1) ?? ""
            p += 46 + nLen + eLen + cLen

            if name.hasSuffix("/") { continue }
            if (flags & 0x0001) != 0 { throw Failure.invalidZip } // 加密 ZIP 不支持

            let lh = Int(localOffset)
            guard lh >= 0, lh + 30 <= bytes.count, readU32(bytes, lh) == 0x04034B50 else { throw Failure.invalidZip }
            guard let lNameLen = readU16(bytes, lh + 26), let lExtraLen = readU16(bytes, lh + 28) else { throw Failure.invalidZip }
            let dataStart = lh + 30 + Int(lNameLen) + Int(lExtraLen)
            let cSize = Int(compSize)
            let uSize = Int(uncompSize)
            guard cSize >= 0, uSize >= 0, dataStart >= 0, dataStart + cSize <= bytes.count else { throw Failure.invalidZip }
            let payload = Data(bytes[dataStart..<(dataStart + cSize)])

            let out: Data
            if method == 0 {
                out = payload
                guard out.count == uSize else { throw Failure.invalidZip }
            } else if method == 8 {
                guard let inflated = inflateRaw(payload, expectedSize: uSize) else { throw Failure.invalidZip }
                out = inflated
            } else {
                throw Failure.invalidZip
            }
            guard crc32(out) == crc else { throw Failure.invalidZip }
            entries.append(ToolsZipEntry(name: name, data: out))
        }
        return entries
    }
}
