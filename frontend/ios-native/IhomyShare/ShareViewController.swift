//
//  ShareViewController.swift
//  IhomyShare
//
//  分享扩展:微信/相册/Safari/文件管理器 → 分享 → ihomy。
//  与 Android `ShareInboxPlugin` 落同一种 payload(`share-in/pending.json`):
//  文字/链接直接透传,文件在扩展里**立即**复制进 App Group(分享方给的临时 URL 在扩展退出后失效),
//  图片另生成 720px JPEG 缩略图。保存后由用户打开 ihomy，在日常家庭工作区继续导入。
//

import UIKit
import UniformTypeIdentifiers
import ImageIO

final class ShareViewController: UIViewController {
    private let capturedScope = IhomyShareStore.scope

    private static let maxImages = 9
    private static let maxImageBytes = 10 * 1024 * 1024
    private static let maxDocBytes = 500 * 1024 * 1024
    private static let maxTextChars = 20000
    private static let thumbSide = 720

    private let statusLabel = UILabel()
    private lazy var doneButton = UIButton(configuration: .borderedProminent(), primaryAction: UIAction(
        title: IhomyL10n.t("完成", "Done")) { [weak self] _ in
            self?.finish(empty: false)
        })
    private let receivedAt = Int(Date().timeIntervalSince1970 * 1000)

    private let lock = NSLock()
    private var files: [[String: Any]] = []
    private var textParts: [String] = []
    private var subject = ""
    private var firstMime = ""
    private var skippedImages = 0
    private var skippedDocs = 0
    private var fileIndex = 0

    private var started = false
    private var finished = false
    private var previous: Int?

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = .systemBackground
        statusLabel.text = IhomyL10n.t("正在暂存分享…", "Saving this share…")
        statusLabel.font = .preferredFont(forTextStyle: .callout)
        statusLabel.adjustsFontForContentSizeCategory = true
        statusLabel.numberOfLines = 0
        statusLabel.textColor = .secondaryLabel
        statusLabel.textAlignment = .center
        doneButton.isHidden = true
        let stack = UIStackView(arrangedSubviews: [statusLabel, doneButton])
        stack.axis = .vertical
        stack.alignment = .center
        stack.spacing = 18
        stack.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(stack)
        NSLayoutConstraint.activate([
            stack.centerXAnchor.constraint(equalTo: view.centerXAnchor),
            stack.centerYAnchor.constraint(equalTo: view.safeAreaLayoutGuide.centerYAnchor),
            stack.leadingAnchor.constraint(equalTo: view.leadingAnchor, constant: 24),
            statusLabel.widthAnchor.constraint(equalTo: stack.widthAnchor),
            doneButton.heightAnchor.constraint(greaterThanOrEqualToConstant: 44)
        ])
    }

    override func viewDidAppear(_ animated: Bool) {
        super.viewDidAppear(animated)
        guard !started else { return }
        started = true
        ingest()
    }

    // MARK: - 收内容

    private func ingest() {
        // 扩展自己的 Caches 对主应用不可见，无法使用 App Group 时不能报告保存成功。
        guard FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: IhomyAppGroup.identifier) != nil,
              capturedScope == IhomyShareStore.scope else {
            showResult(saved: false)
            return
        }
        guard let items = extensionContext?.inputItems as? [NSExtensionItem], !items.isEmpty else {
            finish(empty: true)
            return
        }

        previous = pendingTime()
        guard let previous else {
            collect(items)
            return
        }
        guard previous != receivedAt else {
            showResult(saved: false)
            return
        }
        let prompt = UIAlertController(
            title: IhomyL10n.t("替换待导入的分享？", "Replace the pending share?"),
            message: IhomyL10n.t("收件箱只保留一份分享。也可以先打开 ihomy 导入上一份。",
                                  "The inbox holds one share. You can open ihomy to import the previous one first."),
            preferredStyle: .alert)
        prompt.addAction(UIAlertAction(title: IhomyL10n.t("保留上一份", "Keep previous"), style: .cancel) { [weak self] _ in
            self?.finish(empty: false)
        })
        prompt.addAction(UIAlertAction(title: IhomyL10n.t("确认替换", "Replace"), style: .destructive) { [weak self] _ in
            self?.collect(items)
        })
        present(prompt, animated: true)
    }

    private func pendingTime() -> Int? {
        (IhomyShareStore.read()?["receivedAt"] as? NSNumber)?.intValue
    }

    private func collect(_ items: [NSExtensionItem]) {
        guard capturedScope == IhomyShareStore.scope, pendingTime() == previous else {
            showResult(saved: false)
            return
        }
        let group = DispatchGroup()
        for item in items {
            if let title = item.attributedTitle?.string, !title.isEmpty {
                lock.lock()
                if subject.isEmpty { subject = title }
                lock.unlock()
            }
            if let content = item.attributedContentText?.string, !content.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                appendText(content)
            }
            for provider in item.attachments ?? [] {
                if provider.hasItemConformingToTypeIdentifier(UTType.image.identifier) {
                    let type = self.typeIdentifier(for: provider, conformingTo: .image)
                    loadFile(provider: provider, typeIdentifier: type, isImage: true, group: group)
                } else if provider.hasItemConformingToTypeIdentifier(UTType.movie.identifier) {
                    let type = self.typeIdentifier(for: provider, conformingTo: .movie)
                    loadFile(provider: provider, typeIdentifier: type, isImage: false, group: group)
                } else if provider.hasItemConformingToTypeIdentifier(UTType.url.identifier) {
                    loadText(provider: provider, typeIdentifier: UTType.url.identifier, group: group)
                } else if provider.hasItemConformingToTypeIdentifier(UTType.plainText.identifier) {
                    loadText(provider: provider, typeIdentifier: UTType.plainText.identifier, group: group)
                } else if provider.hasItemConformingToTypeIdentifier(UTType.data.identifier) {
                    let type = self.typeIdentifier(for: provider, conformingTo: .data)
                    loadFile(provider: provider, typeIdentifier: type, isImage: false, group: group)
                }
            }
        }

        group.notify(queue: .main) { [weak self] in
            self?.persistAndFinish()
        }
    }

    private func appendText(_ raw: String) {
        let text = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !text.isEmpty else { return }
        lock.lock()
        if !textParts.contains(text) { textParts.append(text) }
        lock.unlock()
    }

    private func typeIdentifier(for provider: NSItemProvider, conformingTo type: UTType) -> String {
        for identifier in provider.registeredTypeIdentifiers {
            if let candidate = UTType(identifier), candidate.conforms(to: type) {
                return identifier
            }
        }
        return type.identifier
    }

    private func loadText(provider: NSItemProvider, typeIdentifier: String, group: DispatchGroup) {
        group.enter()
        provider.loadItem(forTypeIdentifier: typeIdentifier, options: nil) { [weak self] item, _ in
            defer { group.leave() }
            guard let self else { return }
            if let string = item as? String {
                self.appendText(string)
            } else if let url = item as? URL {
                self.appendText(url.absoluteString)
            } else if let data = item as? Data, let string = String(data: data, encoding: .utf8) {
                self.appendText(string)
            } else if let url = item as? NSURL, let string = url.absoluteString {
                self.appendText(string)
            }
        }
    }

    private func loadFile(provider: NSItemProvider, typeIdentifier: String, isImage: Bool, group: DispatchGroup) {
        if isImage {
            lock.lock()
            let overLimit = files.filter { ($0["kind"] as? String) == "image" }.count >= Self.maxImages
            lock.unlock()
            if overLimit {
                lock.lock(); skippedImages += 1; lock.unlock()
                return
            }
        }
        group.enter()
        provider.loadFileRepresentation(forTypeIdentifier: typeIdentifier) { [weak self] url, _ in
            defer { group.leave() }
            guard let self, let url else {
                self?.countSkipped(isImage: isImage)
                return
            }
            self.copyFile(from: url, provider: provider, typeIdentifier: typeIdentifier, isImage: isImage)
        }
    }

    /// 文件只在回调期间可读:立刻复制进 App Group,后续都读自己那份。
    private func copyFile(from source: URL, provider: NSItemProvider, typeIdentifier: String, isImage: Bool) {
        guard let dir = IhomyShareStore.directory else {
            countSkipped(isImage: isImage)
            return
        }
        let mime = UTType(typeIdentifier)?.preferredMIMEType
            ?? provider.registeredTypeIdentifiers.compactMap { UTType($0)?.preferredMIMEType }.first
            ?? "application/octet-stream"
        let name = displayName(for: source, provider: provider, mime: mime)
        let index = nextIndex()
        let dest = dir.appendingPathComponent("\(receivedAt)-\(index)-\(name)")

        do {
            try FileManager.default.copyItem(at: source, to: dest)
        } catch {
            // 个别 provider 只给 data 不给可复制文件:退回读取字节。
            guard let data = try? Data(contentsOf: source), !data.isEmpty else {
                countSkipped(isImage: isImage)
                return
            }
            do {
                try data.write(to: dest, options: .atomic)
            } catch {
                countSkipped(isImage: isImage)
                return
            }
        }

        let size = (try? FileManager.default.attributesOfItem(atPath: dest.path)[.size] as? NSNumber)?.intValue ?? 0
        let limit = isImage ? Self.maxImageBytes : Self.maxDocBytes
        guard size > 0, size <= limit else {
            try? FileManager.default.removeItem(at: dest)
            countSkipped(isImage: isImage)
            return
        }

        var file: [String: Any] = [
            "index": index,
            "kind": isImage ? "image" : "doc",
            "name": name,
            "mime": mime,
            "size": size,
            "path": dest.path
        ]
        if isImage, let thumb = thumbnailDataURL(dest) {
            file["thumb"] = thumb
        }
        lock.lock()
        files.append(file)
        if firstMime.isEmpty { firstMime = mime }
        lock.unlock()
    }

    private func nextIndex() -> Int {
        lock.lock()
        defer { lock.unlock() }
        let value = fileIndex
        fileIndex += 1
        return value
    }

    private func countSkipped(isImage: Bool) {
        lock.lock()
        if isImage { skippedImages += 1 } else { skippedDocs += 1 }
        lock.unlock()
    }

    /// 文件名参与路径拼接:去掉分隔符/控制字符,没有名字就按扩展名兜底。
    private func displayName(for source: URL, provider: NSItemProvider, mime: String) -> String {
        var name = provider.suggestedName ?? source.lastPathComponent
        if name.isEmpty || name == "tmp" || name.hasSuffix(".tmp") {
            let ext = UTType(tag: mime, tagClass: .mimeType, conformingTo: nil)?.preferredFilenameExtension ?? ""
            name = "share-\(nextIndexFallback())" + (ext.isEmpty ? "" : ".\(ext)")
        }
        let cleaned = name.replacingOccurrences(of: "[\\\\/:*?\"<>|\\r\\n\\t]",
                                                with: "_",
                                                options: .regularExpression)
        return cleaned.isEmpty ? "share" : cleaned
    }

    private func nextIndexFallback() -> Int {
        lock.lock()
        defer { lock.unlock() }
        return fileIndex
    }

    /// 720px JPEG data URL;CIImage/CGImageSource 直接降采样,不会把原图整张读进内存。
    private func thumbnailDataURL(_ url: URL) -> String? {
        guard let source = CGImageSourceCreateWithURL(url as CFURL, nil) else { return nil }
        let options: [CFString: Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceThumbnailMaxPixelSize: Self.thumbSide
        ]
        guard let cgImage = CGImageSourceCreateThumbnailAtIndex(source, 0, options as CFDictionary) else {
            return nil
        }
        guard let data = UIImage(cgImage: cgImage).jpegData(compressionQuality: 0.7) else { return nil }
        return "data:image/jpeg;base64," + data.base64EncodedString()
    }

    // MARK: - 暂存并返回分享来源

    private func persistAndFinish() {
        lock.lock()
        let collected = files
        let text = clip(textParts.joined(separator: "\n"))
        let subjectText = subject
        let mime = firstMime
        let images = skippedImages
        let docs = skippedDocs
        lock.unlock()

        guard !collected.isEmpty || !text.isEmpty else {
            finish(empty: true)
            return
        }

        let payload: [String: Any] = [
            "accountScope": capturedScope,
            "mode": "share",
            "text": text,
            "subject": subjectText,
            "mime": mime,
            "receivedAt": receivedAt,
            "files": collected,
            "skipped": images + docs,
            "skippedImages": images,
            "skippedDocs": docs
        ]
        // 旧批次保持可读，只有新回执原子写入成功后才能清理旧附件。
        guard capturedScope == IhomyShareStore.scope, pendingTime() == previous,
              collected.allSatisfy({ file in
                  guard let path = file["path"] as? String else { return false }
                  return FileManager.default.fileExists(atPath: path)
              }), IhomyShareStore.save(payload) else {
            removeCopies(for: receivedAt)
            showResult(saved: false)
            return
        }
        if let previous { removeCopies(for: previous) }
        showResult(saved: true)
    }

    private func clip(_ text: String) -> String {
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed.count <= Self.maxTextChars { return trimmed }
        return String(trimmed.prefix(Self.maxTextChars))
    }

    private func removeCopies(for stamp: Int) {
        guard let dir = IhomyShareStore.directory,
              let urls = try? FileManager.default.contentsOfDirectory(at: dir, includingPropertiesForKeys: [.isRegularFileKey]) else { return }
        for file in urls where file.lastPathComponent.hasPrefix("\(stamp)-") {
            guard (try? file.resourceValues(forKeys: [.isRegularFileKey]).isRegularFile) == true else { continue }
            try? FileManager.default.removeItem(at: file)
        }
    }

    private func showResult(saved: Bool) {
        let title = saved ? IhomyL10n.t("已暂存到分享收件箱", "Saved to the share inbox")
                          : IhomyL10n.t("未能暂存分享", "Couldn’t save this share")
        let message = saved
            ? IhomyL10n.t("请在 1 小时内打开 ihomy，进入日常家庭工作区继续导入。内容还没有上传。",
                         "Open ihomy in your daily family workspace within an hour to finish importing. Nothing has been uploaded.")
            : IhomyL10n.t("请打开 ihomy 核对当前账号和家庭，再从原应用重新分享。",
                         "Check your account and family in ihomy, then share again from the original app.")
        statusLabel.text = title + "\n" + message
        doneButton.isHidden = false
        UIAccessibility.post(notification: .screenChanged, argument: statusLabel)
    }

    private func finish(empty: Bool) {
        guard !finished else { return }
        finished = true
        if empty, statusLabel.superview != nil {
            statusLabel.text = IhomyL10n.t("没有可分享的内容", "Nothing to share")
        }
        extensionContext?.completeRequest(returningItems: nil, completionHandler: nil)
    }
}
