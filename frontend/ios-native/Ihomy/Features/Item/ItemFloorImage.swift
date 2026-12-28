import SwiftUI
import PDFKit
import ImageIO

struct ItemFloorImage: Identifiable {
    let id = UUID()
    let data: Data
    let pages: Int
    let key: String

    static func read(_ url: URL, key: String) throws -> ItemFloorImage {
        let scoped = url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }
        let size = try url.resourceValues(forKeys: [.fileSizeKey]).fileSize ?? 0
        guard size > 0, size <= 50 * 1024 * 1024 else { throw ItemIssue("请选择不超过 50 MB 的 PDF 或图片") }
        let bytes = try Data(contentsOf: url, options: .mappedIfSafe)
        if bytes.starts(with: Data("%PDF".utf8)) {
            guard let doc = PDFDocument(data: bytes), !doc.isLocked, doc.pageCount > 0 else {
                throw ItemIssue("请先解锁 PDF，或选择其他图纸")
            }
            return ItemFloorImage(data: bytes, pages: doc.pageCount, key: key)
        }
        guard let image = CGImageSourceCreateWithData(bytes as CFData, nil), CGImageSourceGetCount(image) > 0 else {
            throw ItemIssue("图片无法解码，请选择其他文件")
        }
        return ItemFloorImage(data: bytes, pages: 0, key: key)
    }

    func render(page: Int, angle: Int, limit: Int) throws -> UIImage {
        let image: UIImage
        if pages > 0 {
            guard let sheet = PDFDocument(data: data)?.page(at: page - 1) else { throw ItemIssue("页码无效") }
            let bounds = sheet.bounds(for: .mediaBox)
            let side = max(bounds.width, bounds.height)
            guard bounds.width > 0, bounds.height > 0, side.isFinite else { throw ItemIssue("页面尺寸无效") }
            let ratio = min(2, CGFloat(limit) / side)
            let size = CGSize(width: max(1, bounds.width * ratio), height: max(1, bounds.height * ratio))
            image = sheet.thumbnail(of: size, for: .mediaBox)
        } else {
            let options: [CFString: Any] = [
                kCGImageSourceThumbnailMaxPixelSize: limit,
                kCGImageSourceCreateThumbnailFromImageAlways: true, kCGImageSourceCreateThumbnailWithTransform: true,
            ]
            guard let source = CGImageSourceCreateWithData(data as CFData, nil),
                let cg = CGImageSourceCreateThumbnailAtIndex(source, 0, options as CFDictionary)
            else {
                throw ItemIssue("图片无法解码，请重新选择")
            }
            image = UIImage(cgImage: cg)
        }
        let s = image.size
        let box = angle % 180 == 0 ? s : CGSize(width: s.height, height: s.width)
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        format.opaque = true
        return UIGraphicsImageRenderer(size: box, format: format).image { context in
            UIColor.white.setFill()
            context.fill(CGRect(origin: .zero, size: box))
            context.cgContext.translateBy(x: box.width / 2, y: box.height / 2)
            context.cgContext.rotate(by: CGFloat(angle) * .pi / 180)
            image.draw(in: CGRect(x: -s.width / 2, y: -s.height / 2, width: s.width, height: s.height))
        }
    }
}

struct ItemFloorImageReview: View {
    @Environment(\.dismiss) private var dismiss
    let store: ItemStore
    let source: ItemFloorImage
    @State private var page = "1"
    @State private var angle = 0
    @State private var preview: UIImage?
    @State private var error = ""
    @State private var busy = false
    @State private var rendered = ""
    private var key: String { "\(page)-\(angle)" }
    private var valid: Bool { source.key == store.viewKey && preview != nil && key == rendered && !busy }

    private func submit() {
        guard valid, let n = Int(page) else { return }
        busy = true
        let rotation = angle
        Task {
            defer { busy = false }
            do {
                let data = try await Task.detached(priority: .userInitiated) { [source] in
                    try source.render(page: n, angle: rotation, limit: 3200).pngData()
                }.value
                guard let data, store.viewKey == source.key else { throw ItemIssue("请重新选择楼层") }
                if await store.uploadFloorImage(data: data, filename: "floor-plan.png", mimeType: "image/png") {
                    dismiss()
                }
            } catch { store.handleItemError(error) }
        }
    }

    var body: some View {
        ItemPlanPanel(store: store, title: "预览底图", confirm: busy ? "处理中…" : "使用此页", disabled: !valid, apply: submit) {
            Text("\(store.currentHouseLabel) · \(store.currentFloor)F").font(.headline)
            Text("仅替换本层底图。轮廓、标尺与物品位置保持不变。").font(.footnote)
            if let preview {
                Image(uiImage: preview).resizable().scaledToFit().frame(maxHeight: 230).accessibilityLabel("已选底图预览")
            } else if error.isEmpty {
                ProgressView()
            } else {
                Text(error)
            }
            if source.pages > 1 {
                TextField("页码", text: $page).keyboardType(.numberPad).itemInputBox()
                Text("共 \(source.pages) 页").font(.footnote)
            }
            Button("顺时针旋转 90°") { angle = (angle + 90) % 360 }.buttonStyle(.bordered)
        }
        .task(id: key) {
            error = ""
            preview = nil
            let current = key
            let rotation = angle
            guard let n = Int(page), n >= 1, n <= max(1, source.pages) else { error = "请填写有效页码"; return }
            do {
                let next = try await Task.detached(priority: .userInitiated) { [source] in
                    try source.render(page: n, angle: rotation, limit: 900)
                }.value
                guard !Task.isCancelled, key == current else { return }
                rendered = current
                preview = next
            } catch { if !Task.isCancelled { self.error = "无法预览，请换一页或重新选择" } }
        }
        .interactiveDismissDisabled(busy)
    }
}
